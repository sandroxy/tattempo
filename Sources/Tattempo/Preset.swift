/// Ready-to-play patterns with no application-specific meaning.
public enum Preset: String, CaseIterable, Sendable {
  case tap, doubleTap, heartbeat, rise, fall, swell, accelerate, echo
  case bounce, charge, decelerate, accent, flutter, sustain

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
    case .bounce:
      // Each impact loses energy and spends less time in flight.
      events = [
        pulse(0, 1, 0.38), pulse(300, 0.83, 0.38), pulse(510, 0.68, 0.38),
        pulse(660, 0.54, 0.38), pulse(765, 0.41, 0.38), pulse(840, 0.3, 0.38),
      ]
    case .charge:
      // Preserve a silent gap before the release even on on/off actuators.
      events = [shape(0.3, 400, 0.82, 430), pulse(540, 1, 0.95)]
    case .decelerate:
      events = [0, 100, 260, 500, 860].map { pulse($0, 0.8, 0.6) }
    case .accent:
      events = [
        pulse(0, 0.65, 0.8), pulse(125, 0.65, 0.8),
        try! .continuous(
          280, sharpness: 0.45,
          points: [Point(0, 0), Point(20, 0.9), Point(240, 0.9), Point(260, 0)]),
      ]
    case .flutter:
      return try! .pulseTrain(count: 7, intervalMs: 48, widthMs: 12, intensity: 0.62, sharpness: 0.6)
    case .sustain:
      events = [
        try! .continuous(
          0, sharpness: 0.55,
          points: [Point(0, 0), Point(20, 0.72), Point(480, 0.72), Point(500, 0)])
      ]
    }
    return try! HapticPattern(events)
  }
}
