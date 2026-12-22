import XCTest

@testable import Tattempo

@MainActor private final class Clock: HapticDriver {
  var available = true
  var interruption: ((HapticPlayer.Interruption) -> Void)?
  var now = 0, due = 0, stops = 0
  var tick: (@MainActor () -> Void)?
  var pattern: HapticPattern?
  var error: Error?, stopError: Error?
  func submit(_ pattern: HapticPattern) throws {
    if let error { throw error }
    self.pattern = pattern
  }
  func cancel() throws {
    stops += 1
    if let stopError { throw stopError }
  }
  func shutdown() {}
  func schedule(at timeMs: Int, _ action: @escaping @MainActor () -> Void) {
    due = timeMs
    tick = action
  }
  func unschedule() { tick = nil }
  func advance(_ by: Int) {
    now += by
    if due <= now { tick?() }
  }
}

final class PlayerTests: XCTestCase {
  typealias Rhythm = HapticPlayer.Rhythm
  let tap = Preset.tap.pattern

  @MainActor func testFinitePatternHasNoTrailingGap() async throws {
    let clock = Clock()
    let player = HapticPlayer(driver: clock)
    let p = try player.play(tap, count: 2, gapMs: 80)
    clock.advance(99)
    XCTAssertEqual(p.submissions, 1)
    clock.advance(1)
    XCTAssertEqual(p.submissions, 2)
    clock.advance(20)
    XCTAssertEqual(p.status, .timelineEnded)
    XCTAssertNil(clock.tick)
    XCTAssertNil(player.current)
  }
  @MainActor func testRapidChangesKeepPhaseAndDiscardLateWork() async throws {
    let clock = Clock()
    let player = HapticPlayer(driver: clock)
    let p = try player.startRhythm(Rhythm(intervalMs: 600, intensity: 0.2, sharpness: 1))
    let stale = clock.tick
    for i in 0..<10000 {
      try player.update(p, rhythm: Rhythm(intervalMs: 100 + i % 2, intensity: 0.7, sharpness: 0.5))
    }
    stale?()
    clock.advance(100)
    XCTAssertEqual(p.submissions, 1)
    clock.advance(51)
    XCTAssertEqual(p.submissions, 2)
    XCTAssertEqual(clock.pattern?.events.first?.points.first?.intensity, 0.7)
    XCTAssertEqual(p.lastTargetMs, 101)
    XCTAssertEqual(p.lastSubmittedMs, 151)
    clock.advance(5000)
    XCTAssertEqual(p.submissions, 3)
    XCTAssertEqual(clock.due, 5252)
    let late = clock.tick
    player.stop(p)
    player.stop(p)
    late?()
    XCTAssertEqual(clock.stops, 1)
    XCTAssertNil(clock.tick)
  }
  @MainActor func testReplacementAndLifecycle() async throws {
    let clock = Clock()
    let player = HapticPlayer(driver: clock)
    let first = try player.play(tap)
    let stale = clock.tick
    let important = try player.play(tap, priority: .important)
    XCTAssertEqual(first.status, .replaced)
    XCTAssertThrowsError(try player.play(tap)) {
      XCTAssertEqual($0 as? HapticPlayer.Rejection, .busy)
    }
    player.stop(first)
    stale?()
    XCTAssertTrue(player.current === important)
    player.setActive(false)
    XCTAssertEqual(important.status, .inactive)
    XCTAssertThrowsError(try player.play(tap))
    player.setActive(true)
    XCTAssertNil(player.current)
    let last = try player.play(tap)
    player.close()
    player.close()
    XCTAssertEqual(last.status, .closed)
    XCTAssertThrowsError(try player.play(tap))
  }
  @MainActor func testInterruptDoesNotReplay() async throws {
    let clock = Clock()
    let player = HapticPlayer(driver: clock)
    let p = try player.startRhythm(Rhythm(intervalMs: 100, intensity: 1, sharpness: 1))
    let stale = clock.tick
    clock.interruption?(.engineReset)
    XCTAssertEqual(p.status, .interrupted)
    XCTAssertEqual(p.interruption, .engineReset)
    let q = try player.play(tap)
    stale?()
    XCTAssertTrue(player.current === q)
    clock.interruption?(.engineStopped(3))
    XCTAssertEqual(q.interruption, .engineStopped(3))
    XCTAssertNil(player.current)
  }
  @MainActor func testFailureAndInvalidRequests() async throws {
    let clock = Clock()
    let player = HapticPlayer(driver: clock)
    clock.available = false
    XCTAssertThrowsError(try player.play(tap)) {
      XCTAssertEqual($0 as? HapticPlayer.Rejection, .unsupported)
    }
    clock.available = true
    let old = try player.play(tap)
    XCTAssertThrowsError(try player.play(tap, count: 0))
    XCTAssertThrowsError(try Rhythm(intervalMs: 59, intensity: 1, sharpness: 1))
    XCTAssertThrowsError(try Rhythm(intervalMs: 3001, intensity: 1, sharpness: 1))
    XCTAssertThrowsError(
      try player.update(old, rhythm: Rhythm(intervalMs: 60, intensity: 1, sharpness: 1)))
    XCTAssertTrue(player.current === old)
    player.stop(old)
    clock.error = NSError(domain: "submission", code: 5)
    clock.stopError = NSError(domain: "cancel", code: 2)
    let p = try player.play(tap)
    XCTAssertEqual((p.failure as NSError?)?.code, 5)
    XCTAssertEqual((p.cancellationFailure as NSError?)?.code, 2)
    XCTAssertNil(p.lastSubmittedMs)
    XCTAssertEqual(p.status, .failed)
    XCTAssertNil(clock.tick)
  }
  #if os(iOS)
    @MainActor func testNativeConversionAndUnavailableHardware() async throws {
      for value in Preset.allCases {
        let native = try value.pattern.coreHapticsPattern()
        let last = try XCTUnwrap(value.pattern.events.last)
        let end = last.isPulse ? last.startMs : last.endMs
        XCTAssertEqual(native.duration, Double(end) / 1000, accuracy: 0.001)
      }
      let player = HapticPlayer()
      if !player.available {
        XCTAssertThrowsError(try player.play(tap)) {
          XCTAssertEqual($0 as? HapticPlayer.Rejection, .unsupported)
        }
      }
      player.close()
    }
  #endif
}
