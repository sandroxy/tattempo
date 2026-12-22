/// An ordered, monophonic timeline in integer milliseconds.
public struct HapticPattern: Sendable, Equatable {
  public static let maxDurationMs = 30_000
  public static let pulseMs = 20
  public static let maxEvents = 32
  public static let maxPoints = 16

  public enum Invalid: String, Error, Sendable {
    case timeMs, intensity, sharpness, startMs, pointCount, curveOrigin, pointSpacing
    case silentEvent, durationMs, elapsedMs, eventCount, overlap, intervalMs, speed, gain
  }

  /// Time is relative to the event. Missing sharpness uses the event default at this point.
  public struct Point: Sendable, Equatable {
    public let timeMs: Int
    public let intensity: Double
    public let sharpness: Double?
    public init(_ timeMs: Int, _ intensity: Double, sharpness: Double? = nil) throws {
      guard (0...maxDurationMs).contains(timeMs) else { throw Invalid.timeMs }
      guard (0...1).contains(intensity) else { throw Invalid.intensity }
      if let sharpness, !(0...1).contains(sharpness) { throw Invalid.sharpness }
      self.timeMs = timeMs
      self.intensity = intensity
      self.sharpness = sharpness
    }
  }

  public struct Event: Sendable, Equatable {
    public let startMs: Int
    public let sharpness: Double
    public let points: [Point]
    public let durationMs: Int
    public var isPulse: Bool { points.count == 1 }
    public var endMs: Int { startMs + durationMs }

    private init(_ startMs: Int, _ sharpness: Double, _ points: [Point], _ durationMs: Int) throws {
      guard (0...maxDurationMs).contains(startMs) else { throw Invalid.startMs }
      guard (0...1).contains(sharpness) else { throw Invalid.sharpness }
      guard points.first?.timeMs == 0 else { throw Invalid.curveOrigin }
      for (a, b) in zip(points, points.dropFirst()) where b.timeMs <= a.timeMs {
        throw Invalid.pointSpacing
      }
      guard points.contains(where: { $0.intensity > 0 }) else { throw Invalid.silentEvent }
      guard durationMs > 0, durationMs <= maxDurationMs - startMs else { throw Invalid.durationMs }
      self.startMs = startMs
      self.sharpness = sharpness
      self.points = points
      self.durationMs = durationMs
    }
    /// Width reserves timeline space. Core Haptics determines the physical length of a transient.
    public static func pulse(
      _ startMs: Int, intensity: Double, sharpness: Double, widthMs: Int = pulseMs
    ) throws -> Event {
      try Event(startMs, sharpness, [Point(0, intensity)], widthMs)
    }
    /// Linear interpolation. The last point defines event duration.
    public static func continuous(_ startMs: Int, sharpness: Double, points: [Point]) throws
      -> Event
    {
      guard (2...maxPoints).contains(points.count) else { throw Invalid.pointCount }
      return try Event(startMs, sharpness, points, points[points.count - 1].timeMs)
    }
    public func intensity(at elapsedMs: Int) throws -> Double {
      try interpolate(elapsedMs) { $0.intensity }
    }
    public func sharpness(at elapsedMs: Int) throws -> Double {
      try interpolate(elapsedMs) { $0.sharpness ?? sharpness }
    }
    private func interpolate(_ ms: Int, _ value: (Point) -> Double) throws -> Double {
      guard (0...durationMs).contains(ms) else { throw Invalid.elapsedMs }
      var a = points[0]
      for b in points.dropFirst() {
        if ms == b.timeMs { return value(b) }
        if ms < b.timeMs {
          let t = Double(ms - a.timeMs) / Double(b.timeMs - a.timeMs)
          return value(a) * (1 - t) + value(b) * t
        }
        a = b
      }
      return value(a)
    }
  }
  public let events: [Event]
  public var durationMs: Int { events[events.count - 1].endMs }
  /// Input order is preserved. Overlapping events are rejected.
  public init(_ events: [Event]) throws {
    guard (1...Self.maxEvents).contains(events.count) else { throw Invalid.eventCount }
    var previousEnd = 0
    for event in events {
      guard event.startMs >= previousEnd else { throw Invalid.overlap }
      previousEnd = event.endMs
    }
    self.events = events
  }

  /// A finite train with a positive rest between successive pulses.
  public static func pulseTrain(
    count: Int, intervalMs: Int, widthMs: Int, intensity: Double, sharpness: Double
  ) throws -> Self {
    guard (1...Self.maxEvents).contains(count) else { throw Invalid.eventCount }
    guard widthMs > 0, widthMs < intervalMs, intervalMs <= maxDurationMs else {
      throw Invalid.intervalMs
    }
    return try Self(
      (0..<count).map {
        try .pulse($0 * intervalMs, intensity: intensity, sharpness: sharpness, widthMs: widthMs)
      })
  }

  /// Scale absolute time anchors once to avoid cumulative rounding. Gain saturates at unity.
  public func scaled(speed: Double = 1, gain: Double = 1) throws -> Self {
    guard speed.isFinite, speed > 0 else { throw Invalid.speed }
    guard gain.isFinite, gain > 0 else { throw Invalid.gain }
    if speed == 1 && gain == 1 { return self }
    func time(_ ms: Int) throws -> Int {
      let result = (Double(ms) / speed).rounded()
      guard result <= Double(Self.maxDurationMs) else { throw Invalid.durationMs }
      return Int(result)
    }
    return try Self(
      events.map { e in
        let start = try time(e.startMs)
        if e.isPulse {
          return try .pulse(
            start, intensity: min(1, e.points[0].intensity * gain), sharpness: e.sharpness,
            widthMs: time(e.endMs) - start)
        }
        let points = try e.points.map { p in
          try Point(
            time(e.startMs + p.timeMs) - start, min(1, p.intensity * gain), sharpness: p.sharpness)
        }
        return try .continuous(start, sharpness: e.sharpness, points: points)
      })
  }
}
