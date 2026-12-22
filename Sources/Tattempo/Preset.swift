/// Ready-to-play patterns with no application-specific meaning.
public enum Preset: String, CaseIterable, Sendable {
  case tap, doubleTap, heartbeat, rise, fall, swell, accelerate, echo

  public var pattern: HapticPattern {
    // The catalog consists exclusively of compile-time constants checked in the catalog tests.
    let events: [HapticPattern.Event]
    typealias Point = HapticPattern.Point
    func pulse(_ ms: Int, _ intensity: Double, _ sharpness: Double) -> HapticPattern.Event {
      try! .pulse(ms, intensity: intensity, sharpness: sharpness)
    }
    func shape(_ sharpness: Double, _ peakMs: Int, _ intensity: Double, _ endMs: Int)
      -> HapticPattern.Event
    {
      try! .continuous(
        0, sharpness: sharpness, points: [Point(0, 0), Point(peakMs, intensity), Point(endMs, 0)])
    }
    switch self {
    case .tap: events = [pulse(0, 0.8, 0.85)]
    case .doubleTap: events = [pulse(0, 0.8, 0.85), pulse(145, 0.8, 0.85)]
    case .heartbeat:
      events = [
        pulse(0, 1, 0.25), pulse(160, 0.55, 0.25), pulse(760, 1, 0.25), pulse(920, 0.55, 0.25),
      ]
    case .rise: events = [shape(0.55, 460, 1, 500)]
    case .fall: events = [shape(0.55, 40, 1, 500)]
    case .swell: events = [shape(0.3, 350, 0.95, 700)]
    case .accelerate:
      events = [
        pulse(0, 0.5, 0.55), pulse(360, 0.6, 0.6), pulse(600, 0.7, 0.7), pulse(760, 0.8, 0.8),
        pulse(860, 1, 0.9),
      ]
    case .echo: events = [shape(0.4, 40, 0.95, 230), pulse(355, 0.75, 0.8), pulse(515, 0.35, 0.6)]
    }
    return try! HapticPattern(events)
  }
}
