import Foundation

@MainActor
protocol HapticDriver: AnyObject {
  var available: Bool { get }
  var interruption: ((HapticPlayer.Interruption) -> Void)? { get set }
  var now: Int { get }
  func schedule(at timeMs: Int, _ action: @escaping @MainActor () -> Void)
  func unschedule()
  func submit(_ pattern: HapticPattern) throws
  func cancel() throws
  func shutdown()
}

/// One foreground playback channel. Keep a single owner and call setActive(false) on deactivation.
@MainActor public final class HapticPlayer {
  public enum Priority { case normal, important }
  public enum Status: String {
    case running, timelineEnded, stopped, replaced, inactive, failed, closed, interrupted
  }
  public enum Rejection: String, Error {
    case closed, inactive, busy, unsupported, notCurrentRhythm, intervalMs, count, gapMs
  }
  public enum Interruption: Equatable, Sendable {
    case engineStopped(Int)
    case engineReset
  }

  /// Target spacing between consecutive pulse starts, in milliseconds.
  public struct Rhythm: Sendable {
    public let intervalMs: Int
    public let pulse: HapticPattern
    public init(intervalMs: Int, intensity: Double, sharpness: Double) throws {
      guard (60...3000).contains(intervalMs) else { throw Rejection.intervalMs }
      self.intervalMs = intervalMs
      pulse = try HapticPattern([.pulse(0, intensity: intensity, sharpness: sharpness)])
    }
  }

  /// Identity protects later requests from stale updates and cancellation. Times are relative
  /// to the first software submission. No state asserts that the actuator moved.
  @MainActor public final class Playback {
    public let priority: Priority
    public fileprivate(set) var status: Status = .running
    public fileprivate(set) var submissions = 0
    public fileprivate(set) var failure: Error?
    public fileprivate(set) var cancellationFailure: Error?
    public fileprivate(set) var interruption: Interruption?
    public fileprivate(set) var lastSubmittedMs: Int?
    public fileprivate(set) var lastTargetMs: Int?
    fileprivate var pattern: HapticPattern
    fileprivate var remaining: Int
    fileprivate var spacing: Int
    fileprivate var first = 0, last = 0

    fileprivate init(_ pattern: HapticPattern, _ priority: Priority, _ count: Int, _ spacing: Int) {
      self.pattern = pattern
      self.priority = priority
      self.remaining = count
      self.spacing = spacing
    }
  }

  private let driver: HapticDriver
  private var active = true, closed = false
  private var revision = 0
  public private(set) var current: Playback?
  public var available: Bool { driver.available }

  /// Check hardware availability and inspect commands without starting an engine.
  public func plan(_ pattern: HapticPattern) throws -> HapticPlan {
    guard available else { throw Rejection.unsupported }
    return HapticPlan(pattern)
  }

  init(driver: HapticDriver) {
    self.driver = driver
    driver.interruption = { [weak self] reason in
      guard let self else { return }
      self.current?.interruption = reason
      self.finish(.interrupted, cancel: false)
    }
  }

  /// Count includes the first pass. The gap follows each nonfinal pass.
  public func play(
    _ pattern: HapticPattern, count: Int = 1, gapMs: Int = 0, priority: Priority = .normal
  ) throws -> Playback {
    guard (1...100).contains(count) else { throw Rejection.count }
    guard (0...10000).contains(gapMs) else { throw Rejection.gapMs }
    return try begin(Playback(pattern, priority, count, pattern.durationMs + gapMs))
  }

  /// Starts immediately and runs until stopped or interrupted.
  public func startRhythm(_ rhythm: Rhythm, priority: Priority = .normal) throws -> Playback {
    try begin(Playback(rhythm.pulse, priority, -1, rhythm.intervalMs))
  }

  private func begin(_ next: Playback) throws -> Playback {
    guard !closed else { throw Rejection.closed }
    guard active else { throw Rejection.inactive }
    guard available else { throw Rejection.unsupported }
    if let old = current {
      if old.priority == .important && next.priority == .normal { throw Rejection.busy }
      finish(.replaced, cancel: true)
      if let error = old.failure { throw error }
    }
    current = next
    send(next, target: driver.now)
    return next
  }

  /// The next pulse is timed from the last submission. Changes never trigger a pulse inline.
  public func update(_ owner: Playback, rhythm: Rhythm) throws {
    guard current === owner, owner.remaining == -1 else { throw Rejection.notCurrentRhythm }
    owner.pattern = rhythm.pulse
    if owner.spacing != rhythm.intervalMs {
      owner.spacing = rhythm.intervalMs
      arm(owner)
    }
  }

  private func send(_ p: Playback, target: Int) {
    do {
      try driver.submit(p.pattern)
      p.last = driver.now
      if p.submissions == 0 { p.first = p.last }
      p.lastTargetMs = p.submissions == 0 ? 0 : target - p.first
      p.lastSubmittedMs = p.last - p.first
      p.submissions += 1
      if p.remaining > 0 { p.remaining -= 1 }
      arm(p)
    } catch {
      p.failure = error
      finish(.failed, cancel: true)
    }
  }
  private func arm(_ p: Playback) {
    revision += 1
    let token = revision
    driver.unschedule()
    let target = p.last + (p.remaining == 0 ? p.pattern.durationMs : p.spacing)
    driver.schedule(at: target) { [weak self] in
      guard let self, self.current === p, self.revision == token else { return }
      if p.remaining == 0 {
        self.finish(.timelineEnded, cancel: false)
      } else {
        self.send(p, target: target)
      }
    }
  }

  public func stop(_ owner: Playback) {
    if current === owner { finish(.stopped, cancel: true) }
  }
  private func finish(_ status: Status, cancel: Bool) {
    guard let p = current else { return }
    current = nil
    revision += 1
    driver.unschedule()
    p.status = status
    if cancel {
      do { try driver.cancel() } catch {
        if p.failure == nil { p.failure = error } else { p.cancellationFailure = error }
        p.status = .failed
      }
    }
  }

  /// Deactivation discards pending playback. Reactivation never replays an old effect.
  public func setActive(_ value: Bool) {
    active = value
    if !value { finish(.inactive, cancel: true) }
  }
  public func close() {
    guard !closed else { return }
    closed = true
    finish(.closed, cancel: true)
    driver.shutdown()
  }
}
