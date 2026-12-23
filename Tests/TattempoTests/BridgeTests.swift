import XCTest

@testable import Tattempo
@testable import TattempoBridge

final class BridgeTests: XCTestCase {
  @MainActor func testSessionReceipts() async throws {
    let clock = Clock()
    let player = HapticPlayer(driver: clock)
    let c = Commands(player)
    @MainActor func call(_ op: String, _ fields: Fields = [:]) throws -> Fields {
      try c.execute(op, Request(data: fields.merging(["session": c.session]) { $1 }))
    }
    XCTAssertEqual(
      try c.execute("stop", Request(data: ["session": "old", "id": "1"]))["code"] as? String,
      "stale")
    for p in Preset.allCases {
      let result = try call("preset", ["name": p.rawValue])
      let doc = try XCTUnwrap(result["document"] as? String)
      XCTAssertEqual(try PatternJSON.decode(doc), p.pattern)
      XCTAssertEqual(try call("compare", ["document": doc, "other": doc])["same"] as? Bool, true)
    }
    let train = try call(
      "pulseTrain",
      ["count": 8, "intervalMs": 40, "widthMs": 12, "intensity": 0.8, "sharpness": 0.5])
    let doc = try XCTUnwrap(train["document"] as? String)
    XCTAssertEqual(try call("inspect", ["document": doc, "speed": 2])["durationMs"] as? Int, 146)
    XCTAssertThrowsError(try call("inspect", ["document": doc, "speed": true]))
    let r: Fields = ["intervalMs": 20, "intensity": 0.8, "sharpness": 0.4]
    XCTAssertEqual(try call("startRhythm", r)["status"] as? String, "running")
    clock.advance(20)
    XCTAssertEqual(try call("pause", ["id": "1"])["submissions"] as? Int, 2)
    XCTAssertEqual(try call("resume", ["id": "1"])["status"] as? String, "running")
    _ = try call("startLoop", ["document": doc, "priority": "important"])
    XCTAssertThrowsError(try call("play", ["document": doc]))
    XCTAssertEqual(try call("status", ["id": "1"])["status"] as? String, "replaced")
    XCTAssertEqual(try call("stop", ["id": "1"])["code"] as? String, "stale")
    XCTAssertEqual(
      try call("updateLoop", ["id": "2", "document": doc])["status"] as? String, "running")
    player.setActive(false)
    XCTAssertEqual(try call("status", ["id": "2"])["status"] as? String, "inactive")
    _ = try call("close")
    XCTAssertNil(clock.tick)
  }
  #if os(iOS)
    @MainActor func testRuntimeLifecycle() async throws {
      let client = TattempoBinding()
      @MainActor func send(_ fields: Fields) throws -> Fields {
        let text = String(
          decoding: try JSONSerialization.data(withJSONObject: fields), as: UTF8.self)
        return try XCTUnwrap(
          JSONSerialization.jsonObject(with: Data(client.dispatch(text).utf8)) as? Fields)
      }
      let first = try send(["op": "open"])
      let token = try XCTUnwrap(first["session"] as? String)
      let next = try send(["op": "open"])
      XCTAssertEqual(try send(["op": "close", "session": token])["code"] as? String, "stale")
      let id = try XCTUnwrap(next["session"] as? String)
      XCTAssertEqual(
        try send(["op": "preset", "name": "tap", "session": id])["code"] as? String, "ok")
      XCTAssertEqual(try send(["op": "close", "session": id])["code"] as? String, "ok")
    }
  #endif
}
