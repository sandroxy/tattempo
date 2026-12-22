import Tattempo
import XCTest

final class DocumentTests: XCTestCase {
  private func read(_ name: String) throws -> String {
    let url = try XCTUnwrap(
      Bundle.module.url(forResource: name, withExtension: nil, subdirectory: "Fixtures"))
    return try String(contentsOf: url, encoding: .utf8)
  }

  func testPortableDocument() throws {
    let p = try PatternJSON.decode(read("pattern.json"))
    XCTAssertEqual(p.durationMs, 304)
    XCTAssertEqual(p.events[0].durationMs, 11)
    XCTAssertEqual(try p.events[1].sharpness(at: 48), 0.6, accuracy: 1e-9)
    for pattern in [p] + Preset.allCases.map({ $0.pattern }) {
      XCTAssertEqual(try PatternJSON.decode(PatternJSON.encode(pattern)), pattern)
    }
  }
  func testMalformedDocuments() throws {
    let bad = try read("invalid-patterns.jsonl").split(separator: "\n")
    XCTAssertEqual(bad.count, 14)
    for input in bad { XCTAssertThrowsError(try PatternJSON.decode(String(input)), "\(input)") }
    XCTAssertThrowsError(try PatternJSON.decode(String(repeating: " ", count: 131073)))
  }
}
