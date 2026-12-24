import Tattempo
import XCTest

final class PatternTests: XCTestCase {
  typealias Event = HapticPattern.Event
  typealias Point = HapticPattern.Point
  func testTimeline() throws {
    let event = try Event.continuous(
      100, sharpness: 0.8, points: [Point(0, 0), Point(40, 1), Point(180, 0)])
    XCTAssertEqual(try event.intensity(at: 20), 0.5)
    XCTAssertEqual(try event.intensity(at: 75), 0.75)
    XCTAssertEqual(try event.intensity(at: 180), 0)
    XCTAssertEqual(
      try HapticPattern([event, .pulse(280, intensity: 1, sharpness: 1)]).durationMs, 300)
    XCTAssertEqual(try HapticPattern([.pulse(29980, intensity: 1, sharpness: 1)]).durationMs, 30000)
  }
  func testInvalidInputs() {
    func reject<T>(_ code: HapticPattern.Invalid, _ value: @autoclosure () throws -> T) {
      XCTAssertThrowsError(try value()) { XCTAssertEqual($0 as? HapticPattern.Invalid, code) }
    }
    reject(.eventCount, try HapticPattern([]))
    reject(.pointCount, try Event.continuous(0, sharpness: 1, points: [Point(0, 1)]))
    reject(
      .curveOrigin, try Event.continuous(0, sharpness: 1, points: [Point(1, 1), Point(50, 1)]))
    reject(
      .pointSpacing, try Event.continuous(0, sharpness: 1, points: [Point(0, 1), Point(0, 1)]))
    reject(
      .overlap,
      try HapticPattern([
        .pulse(0, intensity: 1, sharpness: 1), .pulse(19, intensity: 1, sharpness: 1),
      ]))
    reject(.startMs, try Event.pulse(.max, intensity: 1, sharpness: 1))
    reject(.durationMs, try Event.pulse(29981, intensity: 1, sharpness: 1))
    reject(.intensity, try Event.pulse(0, intensity: .nan, sharpness: 0))
    reject(.sharpness, try Event.pulse(0, intensity: 1, sharpness: .infinity))
    reject(.silentEvent, try Event.pulse(0, intensity: 0, sharpness: 0))
    reject(.elapsedMs, try Event.pulse(0, intensity: 1, sharpness: 1).intensity(at: 21))
  }
  func testCatalog() {
    XCTAssertEqual(
      Preset.allCases.map { $0.pattern.durationMs },
      [20, 165, 940, 500, 500, 700, 880, 535, 860, 560, 880, 540, 300, 500])
  }
}
