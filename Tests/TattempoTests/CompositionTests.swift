import XCTest

@testable import Tattempo

final class CompositionTests: XCTestCase {
  typealias Event = HapticPattern.Event
  typealias Point = HapticPattern.Point

  func testPresetCommandsAreDistinct() {
    for (index, a) in Preset.allCases.enumerated() {
      let plan = HapticPlan(a.pattern)
      for b in Preset.allCases.dropFirst(index + 1) {
        XCTAssertFalse(plan.sameCommands(as: HapticPlan(b.pattern)), "\(a) and \(b)")
      }
    }
  }

  func testDenseTrainAndScaling() throws {
    let train = try HapticPattern.pulseTrain(
      count: 24, intervalMs: 20, widthMs: 7, intensity: 0.9, sharpness: 0.2)
    XCTAssertEqual(train.durationMs, 467)
    let plan = HapticPlan(train)
    XCTAssertTrue(plan.losses.contains(.deviceTimedPulse))
    let wider = try HapticPattern.pulseTrain(
      count: 24, intervalMs: 20, widthMs: 9, intensity: 0.9, sharpness: 0.2)
    XCTAssertTrue(plan.sameCommands(as: HapticPlan(wider)))
    XCTAssertFalse(plan.sameCommands(as: HapticPlan(try train.scaled(gain: 0.4))))
    XCTAssertThrowsError(
      try HapticPattern.pulseTrain(
        count: 2, intervalMs: 20, widthMs: 20, intensity: 1, sharpness: 1))
    XCTAssertThrowsError(try Event.pulse(10, intensity: 1, sharpness: 1, widthMs: .max))
  }

  func testCurvesAndInvalidTimeTransforms() throws {
    let curve = try Event.continuous(
      4, sharpness: 0.2,
      points: [Point(0, 0), Point(1, 1, sharpness: 0.8), Point(3, 0, sharpness: 0.4)])
    let pattern = try HapticPattern([curve])
    XCTAssertEqual(try curve.sharpness(at: 2), 0.6, accuracy: 1e-9)
    XCTAssertEqual(try curve.intensity(at: 2), 0.5, accuracy: 1e-9)
    XCTAssertEqual(try pattern.scaled(speed: 2, gain: 0.5).events[0].startMs, 2)
    XCTAssertThrowsError(try pattern.scaled(speed: 12))
    XCTAssertThrowsError(try pattern.scaled(speed: .leastNonzeroMagnitude))
    XCTAssertThrowsError(try pattern.scaled(gain: .nan))
    XCTAssertThrowsError(try Point(1, 1, sharpness: .infinity))
  }

  func testGeneratedTimelinesRespectAbsoluteRounding() throws {
    for i in 0..<5000 {
      let count = 1 + i % 32
      let period = 31 + i * 31 % 770
      let width = 5 + i % 23
      let original = try HapticPattern.pulseTrain(
        count: count, intervalMs: period, widthMs: width, intensity: 0.6, sharpness: 0.8)
      let p = try original.scaled(speed: 1.25, gain: 2)
      let duration = Double((count - 1) * period + width) / 1.25
      XCTAssertEqual(p.durationMs, Int(duration.rounded()))
      XCTAssertEqual(try p.events[0].intensity(at: 0), 1)
      XCTAssertEqual(HapticPlan(p).commands.count, count)
      XCTAssertThrowsError(
        try HapticPattern.pulseTrain(
          count: count, intervalMs: period, widthMs: period, intensity: 0.6, sharpness: 0.8))
    }
  }

  #if os(iOS)
    func testNativeDenseAndModulatedPatterns() throws {
      let pattern = try HapticPattern([
        .continuous(
          0, sharpness: 0.25,
          points: [
            Point(0, 0), Point(1, 0.8, sharpness: 1), Point(149, 0.8),
            Point(150, 0, sharpness: 0.7),
          ]),
        .pulse(150, intensity: 0.4, sharpness: 0.8, widthMs: 1),
        .pulse(170, intensity: 0.3, sharpness: 0.5),
      ])
      XCTAssertEqual(try pattern.coreHapticsPattern().duration, 0.17, accuracy: 0.001)
      let train = try HapticPattern.pulseTrain(
        count: 32, intervalMs: 20, widthMs: 8, intensity: 0.9, sharpness: 0.1)
      XCTAssertEqual(try train.coreHapticsPattern().duration, 0.62, accuracy: 0.001)
    }
  #endif
}
