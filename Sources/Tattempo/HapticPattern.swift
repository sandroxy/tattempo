/// An ordered, monophonic timeline in milliseconds. All normalized values must be finite.
public struct HapticPattern: Sendable, Equatable {
  public static let maxDurationMs = 30_000
  public static let pulseMs = 20

  public enum Invalid: String, Error, Sendable {
    case timeMs, intensity, sharpness, startMs, pointCount, curveOrigin, pointSpacing
    case silentEvent, durationMs, elapsedMs, eventCount, overlap
  }

  /// Time is relative to the event. An intensity of zero means silence.
  public struct Point: Sendable, Equatable {
    public let timeMs: Int
    public let intensity: Double
    public init(_ timeMs: Int, _ intensity: Double) throws {
      guard (0...maxDurationMs).contains(timeMs) else { throw Invalid.timeMs }
      guard (0...1).contains(intensity) else { throw Invalid.intensity }
      self.timeMs = timeMs
      self.intensity = intensity
    }
  }

  /// A pulse reserves 20 ms. Its physical duration depends on the device.
  public struct Event: Sendable, Equatable {
    public let startMs: Int
    public let sharpness: Double
    public let points: [Point]
    public var isPulse: Bool { points.count == 1 }
    public var durationMs: Int { isPulse ? pulseMs : points[points.count - 1].timeMs }
    public var endMs: Int { startMs + durationMs }

    private init(_ startMs: Int, _ sharpness: Double, _ points: [Point]) throws {
      guard (0...maxDurationMs).contains(startMs) else { throw Invalid.startMs }
      guard (0...1).contains(sharpness) else { throw Invalid.sharpness }
      guard points.first?.timeMs == 0 else { throw Invalid.curveOrigin }
      for (a, b) in zip(points, points.dropFirst()) where b.timeMs - a.timeMs < pulseMs {
        throw Invalid.pointSpacing
      }
      guard points.contains(where: { $0.intensity > 0 }) else { throw Invalid.silentEvent }
      self.startMs = startMs
      self.sharpness = sharpness
      self.points = points
      guard endMs <= maxDurationMs else { throw Invalid.durationMs }
    }
    public static func pulse(_ startMs: Int, intensity: Double, sharpness: Double) throws -> Event {
      try Event(startMs, sharpness, [Point(0, intensity)])
    }
    /// Piecewise linear intensity. The last point determines the duration.
    public static func continuous(_ startMs: Int, sharpness: Double, points: [Point]) throws
      -> Event
    {
      guard (2...16).contains(points.count) else { throw Invalid.pointCount }
      return try Event(startMs, sharpness, points)
    }
    /// Interpolate within this event, including its last control point.
    public func intensity(at elapsedMs: Int) throws -> Double {
      guard (0...durationMs).contains(elapsedMs) else { throw Invalid.elapsedMs }
      var a = points[0]
      for b in points.dropFirst() {
        if elapsedMs == b.timeMs { return b.intensity }
        if elapsedMs < b.timeMs {
          return a.intensity + (b.intensity - a.intensity) * Double(elapsedMs - a.timeMs)
            / Double(b.timeMs - a.timeMs)
        }
        a = b
      }
      return a.intensity
    }
  }
  public let events: [Event]
  public var durationMs: Int { events[events.count - 1].endMs }

  /// Input order is preserved. Overlapping events are rejected.
  public init(_ events: [Event]) throws {
    guard (1...32).contains(events.count) else { throw Invalid.eventCount }
    var previousEnd = 0
    for event in events {
      guard event.startMs >= previousEnd else { throw Invalid.overlap }
      previousEnd = event.endMs
    }
    self.events = events
  }
}
