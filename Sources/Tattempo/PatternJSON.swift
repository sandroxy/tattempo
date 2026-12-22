import CoreFoundation
import Foundation

/// Portable UTF-8 effect documents. Output commands and engine state are deliberately excluded.
public enum PatternJSON {
  public static let version = 1
  public enum Invalid: String, Error { case size, version, document, event, point, integer, number }

  public static func decode(_ text: String) throws -> HapticPattern {
    guard text.utf8.count <= 128 * 1024 else { throw Invalid.size }
    let input = try JSONSerialization.jsonObject(with: Data(text.utf8))
    guard let root = input as? [String: Any], root.count == 2, let events = root["events"] as? [Any]
    else { throw Invalid.document }
    guard try integer(root["version"]) == version else { throw Invalid.version }
    guard events.count <= HapticPattern.maxEvents else { throw HapticPattern.Invalid.eventCount }
    var fieldCount = root.count
    let pattern = try HapticPattern(
      events.map { item in
        guard let event = item as? [String: Any] else { throw Invalid.event }
        fieldCount += event.count
        let start = try integer(event["startMs"])
        let sharpness = try number(event["sharpness"])
        if let points = event["points"] as? [Any] {
          guard event.count == 3 else { throw Invalid.event }
          guard points.count <= HapticPattern.maxPoints else {
            throw HapticPattern.Invalid.pointCount
          }
          return try .continuous(
            start, sharpness: sharpness,
            points: points.map { item in
              guard let point = item as? [Any], (2...3).contains(point.count) else {
                throw Invalid.point
              }
              return try .init(
                integer(point[0]), number(point[1]),
                sharpness: point.count == 3 ? number(point[2]) : nil)
            })
        }
        guard event.count == 4 else { throw Invalid.event }
        return try .pulse(
          start, intensity: number(event["intensity"]), sharpness: sharpness,
          widthMs: integer(event["widthMs"]))
      })
    try validateSeparators(text, fieldCount: fieldCount)
    return pattern
  }

  // Foundation collapses duplicate fields and accepts trailing commas. After schema validation
  // only known field names can be strings, so every literal colon must name one retained field.
  private static func validateSeparators(_ text: String, fieldCount: Int) throws {
    var separators = 0
    var afterComma = false
    for byte in text.utf8 {
      switch byte {
      case 9, 10, 13, 32: continue
      case UInt8(ascii: ":"): separators += 1
      case UInt8(ascii: "]"), UInt8(ascii: "}"):
        if afterComma { throw Invalid.document }
      case 0: throw Invalid.document
      default: break
      }
      afterComma = byte == UInt8(ascii: ",")
    }
    guard separators == fieldCount else { throw Invalid.document }
  }
  private static func number(_ input: Any?) throws -> Double {
    guard let value = input as? NSNumber, CFGetTypeID(value) != CFBooleanGetTypeID(),
      value.doubleValue.isFinite
    else { throw Invalid.number }
    return value.doubleValue
  }
  private static func integer(_ input: Any?) throws -> Int {
    guard let n = Int(exactly: try number(input)) else { throw Invalid.integer }
    return n
  }

  public static func encode(_ pattern: HapticPattern) throws -> String {
    let events = pattern.events.map { e in
      var doc: [String: Any] = ["startMs": e.startMs, "sharpness": e.sharpness]
      if e.isPulse {
        doc["widthMs"] = e.durationMs
        doc["intensity"] = e.points[0].intensity
      } else {
        doc["points"] = e.points.map { p -> [Any] in
          var point: [Any] = [p.timeMs, p.intensity]
          if let value = p.sharpness { point.append(value) }
          return point
        }
      }
      return doc
    }
    let data = try JSONSerialization.data(
      withJSONObject: ["version": version, "events": events], options: .sortedKeys)
    return String(decoding: data, as: UTF8.self)
  }
}
