import CoreFoundation
import Foundation

#if SWIFT_PACKAGE
  import Tattempo
#endif

typealias Fields = [String: Any]

struct Request {
  let data: Fields
  enum Invalid: Error { case field(String) }
  func text(_ key: String) throws -> String {
    guard let value = data[key] as? String else { throw Invalid.field(key) }
    return value
  }
  func number(_ key: String, _ fallback: Double? = nil) throws -> Double {
    if data[key] == nil, let fallback { return fallback }
    guard let n = data[key] as? NSNumber, CFGetTypeID(n) != CFBooleanGetTypeID(),
      n.doubleValue.isFinite
    else { throw Invalid.field(key) }
    return n.doubleValue
  }
  func int(_ key: String, _ fallback: Int? = nil) throws -> Int {
    if data[key] == nil, let fallback { return fallback }
    guard let n = Int32(exactly: try number(key)) else { throw Invalid.field(key) }
    return Int(n)
  }
  func priority() throws -> HapticPlayer.Priority {
    if data["priority"] == nil { return .normal }
    switch try text("priority") {
    case "normal": return .normal
    case "important": return .important
    default: throw Invalid.field("priority")
    }
  }
  func pattern(_ key: String = "document") throws -> HapticPattern {
    try PatternJSON.decode(text(key))
  }
  func rhythm() throws -> HapticPlayer.Rhythm {
    try .init(
      intervalMs: int("intervalMs"), intensity: number("intensity"), sharpness: number("sharpness"),
      widthMs: data["widthMs"] == nil ? nil : int("widthMs"))
  }
}

/// Session identity protects playback across runtime and page recreation.
@MainActor final class Commands {
  let player: HapticPlayer
  let session = UUID().uuidString
  private var last, previous: HapticPlayer.Playback?
  private var serial = 0
  init(_ player: HapticPlayer) { self.player = player }
  private func describe(_ pattern: HapticPattern) throws -> Fields {
    return [
      "document": try PatternJSON.encode(pattern), "durationMs": pattern.durationMs,
      "eventCount": pattern.events.count,
    ]
  }
  private func receipt(_ p: HapticPlayer.Playback, _ id: Int) -> Fields {
    var result: Fields = [
      "id": String(id), "priority": p.priority == .important ? "important" : "normal",
      "status": p.status.rawValue, "submissions": p.submissions,
      "route": p.submissions > 0 ? "coreHaptics" as Any : NSNull(),
      "lastTargetMs": p.lastTargetMs as Any, "lastSubmittedMs": p.lastSubmittedMs as Any,
      "maxLatenessMs": p.maxLatenessMs as Any,
    ]
    if let failure = p.failure { result["failure"] = String(describing: failure as NSError) }
    if let failure = p.cancellationFailure {
      result["cancellationFailure"] = String(describing: failure as NSError)
    }
    if let reason = p.interruption { result["interruption"] = String(describing: reason) }
    return result
  }
  private func started(_ p: HapticPlayer.Playback) -> Fields {
    previous = last
    last = p
    serial += 1
    return receipt(p, serial)
  }
  func execute(_ op: String, _ q: Request) throws -> Fields {
    if op != "open" && q.data["session"] as? String != session {
      return ["code": "stale", "message": "Session replaced"]
    }
    switch op {
    case "open", "capabilities":
      return ["platform": "ios", "available": player.available, "session": session]
    case "close":
      player.close()
      return last.map { receipt($0, serial) } ?? [:]
    case "preset":
      guard let item = try Preset(rawValue: q.text("name")) else {
        throw Request.Invalid.field("name")
      }
      return try describe(item.pattern)
    case "pulseTrain":
      return try describe(
        .pulseTrain(
          count: q.int("count"), intervalMs: q.int("intervalMs"), widthMs: q.int("widthMs"),
          intensity: q.number("intensity"), sharpness: q.number("sharpness")))
    case "inspect":
      return try describe(
        q.pattern().scaled(speed: q.number("speed", 1), gain: q.number("gain", 1)))
    case "plan":
      let plan = try player.plan(q.pattern())
      return ["route": plan.route.rawValue, "losses": plan.losses.map { $0.rawValue }.sorted()]
    case "compare":
      return [
        "same": try player.plan(q.pattern()).sameCommands(as: player.plan(q.pattern("other")))
      ]
    case "play":
      return try started(
        player.play(
          q.pattern(), count: q.int("count", 1), gapMs: q.int("gapMs", 0), priority: q.priority()))
    case "startRhythm": return try started(player.startRhythm(q.rhythm(), priority: q.priority()))
    case "startLoop":
      return try started(
        player.startLoop(q.pattern(), gapMs: q.int("gapMs", 0), priority: q.priority()))
    case "status", "pause", "resume", "stop", "update", "updateLoop": break
    default: throw Request.Invalid.field("op")
    }
    let id = try q.text("id")
    if op == "status", let previous, id == String(serial - 1) {
      return receipt(previous, serial - 1)
    }
    guard let last, id == String(serial) else {
      return ["code": "stale", "message": "Playback replaced"]
    }
    switch op {
    case "pause": player.pause(last)
    case "resume": player.resume(last)
    case "stop": player.stop(last)
    case "update": try player.update(last, rhythm: q.rhythm())
    case "updateLoop": try player.updateLoop(last, pattern: q.pattern(), gapMs: q.int("gapMs", 0))
    default: break
    }
    return receipt(last, serial)
  }
}
