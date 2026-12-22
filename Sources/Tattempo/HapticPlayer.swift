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
    case running, paused, timelineEnded, stopped, replaced, inactive, failed, closed, interrupted
  }
  public enum Rejection: String, Error {
    case closed, inactive, busy, unsupported, notCurrentRhythm, notCurrentLoop, widthMs, intervalMs,
      count, gapMs
  }
  public enum Interruption: Equatable, Sendable {
    case engineStopped(Int)
    case engineReset
  }

  /// Target spacing between consecutive pulse starts, in milliseconds.
  public struct Rhythm: Sendable {
    public let intervalMs: Int
    public let pulse: HapticPattern
    public init(intervalMs: Int, intensity: Double, sharpness: Double, widthMs: Int? = nil) throws {
      guard (20...3000).contains(intervalMs) else { throw Rejection.intervalMs }
      let width = widthMs ?? min(HapticPattern.pulseMs, intervalMs / 2)
      guard width > 0, width < intervalMs else { throw Rejection.widthMs }
      self.intervalMs = intervalMs
      pulse = try HapticPattern([
        .pulse(0, intensity: intensity, sharpness: sharpness, widthMs: width)
      ])
    }
  }

  fileprivate enum Mode { case finite, loop, rhythm }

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
    /// Maximum submission delay after the first request. No value before a successful call.
    public fileprivate(set) var maxLatenessMs: Int?
    fileprivate let mode: Mode
    fileprivate var due = 0, pausedAt = 0, roundEnd = 0, lastWidth = 0
    fileprivate var scheduled = false
    fileprivate var inFlight: HapticPattern?
    fileprivate var tail: HapticPattern?
    fileprivate var pattern: HapticPattern
    fileprivate var remaining: Int
    fileprivate var spacing: Int
    fileprivate var first = 0, last = 0

    fileprivate init(
      _ pattern: HapticPattern, _ priority: Priority, _ mode: Mode, _ count: Int, _ spacing: Int
    ) {
      self.mode = mode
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
    return try begin(Playback(pattern, priority, .finite, count, gapMs))
  }

  /// Starts immediately and runs until stopped or interrupted.
  public func startRhythm(_ rhythm: Rhythm, priority: Priority = .normal) throws -> Playback {
    try begin(Playback(rhythm.pulse, priority, .rhythm, 0, rhythm.intervalMs))
  }

  /// Repeat until stopped or interrupted. Delay follows the last event of a cycle.
  public func startLoop(_ pattern: HapticPattern, gapMs: Int = 0, priority: Priority = .normal)
    throws -> Playback
  {
    try checkLoop(pattern, gapMs)
    return try begin(Playback(pattern, priority, .loop, 0, gapMs))
  }
  private func checkLoop(_ pattern: HapticPattern, _ gapMs: Int) throws {
    guard (0...10000).contains(gapMs) else { throw Rejection.gapMs }
    guard pattern.durationMs + gapMs >= 20 else { throw Rejection.intervalMs }
  }
  /// Replace the next cycle, allowing the active one to finish.
  public func updateLoop(_ owner: Playback, pattern: HapticPattern, gapMs: Int = 0) throws {
    guard current === owner, owner.mode == .loop, owner.status == .running else {
      throw Rejection.notCurrentLoop
    }
    try checkLoop(pattern, gapMs)
    owner.pattern = pattern
    owner.spacing = gapMs
    arm(owner, at: owner.roundEnd + max(gapMs, 20 - owner.lastWidth))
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
    send(next, pattern: next.pattern, target: driver.now)
    return next
  }

  /// Retime from the previous submission. Never emits a pulse inline.
  public func update(_ owner: Playback, rhythm: Rhythm) throws {
    guard current === owner, owner.mode == .rhythm, owner.status == .running else {
      throw Rejection.notCurrentRhythm
    }
    if owner.spacing == rhythm.intervalMs && owner.pattern == rhythm.pulse { return }
    owner.pattern = rhythm.pulse
    if owner.spacing != rhythm.intervalMs {
      owner.spacing = rhythm.intervalMs
      let origin = owner.roundEnd - owner.lastWidth
      arm(owner, at: max(owner.roundEnd + 1, origin + owner.spacing))
    }
  }
  private func finalRound(_ p: Playback) -> Bool { p.mode == .finite && p.remaining == 0 }
  private func send(_ p: Playback, pattern: HapticPattern, target: Int, resuming: Bool = false) {
    do {
      try driver.submit(pattern)
      p.last = driver.now
      if p.submissions == 0 { p.first = p.last }
      let planned = p.submissions == 0 ? p.first : target
      p.lastTargetMs = planned - p.first
      p.lastSubmittedMs = p.last - p.first
      p.maxLatenessMs = max(p.maxLatenessMs ?? 0, p.last - planned)
      p.submissions += 1
      p.inFlight = pattern
      if resuming {
        restoreDeadline(p, now: p.last)
        return
      }
      if p.remaining > 0 { p.remaining -= 1 }
      p.roundEnd = p.last + pattern.durationMs
      p.lastWidth = pattern.durationMs
      if p.mode == .rhythm {
        arm(
          p,
          at: PlaybackTimeline.nextBeat(
            planned: planned, actual: p.last, interval: p.spacing, width: pattern.durationMs))
      } else {
        arm(p, at: p.roundEnd + (finalRound(p) ? 0 : p.spacing))
      }
    } catch {
      p.failure = error
      finish(.failed, cancel: true)
    }
  }
  private func arm(_ p: Playback, at target: Int) {
    if p.scheduled && p.due == target { return }
    if p.scheduled && p.due <= driver.now && target <= driver.now {
      p.due = target
      return
    }
    revision += 1
    let token = revision
    driver.unschedule()
    p.due = target
    p.scheduled = true
    driver.schedule(at: target) { [weak self] in
      guard let self, self.current === p, self.revision == token, p.status == .running else {
        return
      }
      p.scheduled = false
      if self.driver.now < p.due {
        self.arm(p, at: p.due)
      } else if self.finalRound(p) {
        self.finish(.timelineEnded, cancel: false)
      } else {
        self.send(p, pattern: p.pattern, target: p.due)
      }
    }
  }
  /// Freeze the active timeline, including pending silence. Ownership and priority remain in effect.
  public func pause(_ owner: Playback) {
    guard current === owner, owner.status == .running else { return }
    let now = driver.now
    if finalRound(owner) && now >= owner.due {
      finish(.timelineEnded, cancel: false)
      return
    }
    revision += 1
    driver.unschedule()
    owner.scheduled = false
    owner.pausedAt = now
    do {
      owner.tail = try PlaybackTimeline.tail(owner.inFlight, after: now - owner.last)
    } catch {
      owner.failure = error
      finish(.failed, cancel: true)
      return
    }
    owner.status = .paused
    do { try driver.cancel() } catch {
      owner.failure = error
      finish(.failed, cancel: false)
    }
  }
  /// Resume only the current paused handle. Past impulses never replay.
  public func resume(_ owner: Playback) {
    guard current === owner, owner.status == .paused else { return }
    owner.status = .running
    let rest = owner.tail
    owner.tail = nil
    owner.inFlight = nil
    if let rest {
      send(owner, pattern: rest, target: driver.now, resuming: true)
    } else {
      restoreDeadline(owner, now: driver.now)
    }
  }
  private func restoreDeadline(_ p: Playback, now: Int) {
    p.roundEnd += now - p.pausedAt
    arm(p, at: now + max(0, p.due - p.pausedAt))
  }

  public func stop(_ owner: Playback) {
    if current === owner { finish(.stopped, cancel: true) }
  }
  private func finish(_ status: Status, cancel: Bool) {
    guard let p = current else { return }
    current = nil
    revision += 1
    driver.unschedule()
    let needsCancel = cancel && p.status != .paused
    p.inFlight = nil
    p.tail = nil
    p.status = status
    if needsCancel {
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
