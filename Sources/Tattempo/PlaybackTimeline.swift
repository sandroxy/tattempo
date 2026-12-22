/// Timing calculations independent of the device and run loop.
enum PlaybackTimeline {
  static func nextBeat(planned: Int, actual: Int, interval: Int, width: Int) -> Int {
    let minimum = max(width + 1, (interval + 1) / 2)
    let aligned = planned + interval
    return aligned >= actual + minimum ? aligned : actual + max(interval, minimum)
  }

  /// Keep the remainder of a curve without replaying an earlier transient.
  static func tail(_ pattern: HapticPattern?, after offset: Int) throws -> HapticPattern? {
    guard let pattern, offset < pattern.durationMs else { return nil }
    var events = [HapticPattern.Event]()
    for e in pattern.events where e.endMs > offset {
      let start = e.startMs - offset
      if e.isPulse {
        if start > 0 {
          events.append(
            try .pulse(
              start, intensity: e.points[0].intensity, sharpness: e.sharpness, widthMs: e.durationMs
            ))
        }
      } else if start >= 0 {
        events.append(try .continuous(start, sharpness: e.sharpness, points: e.points))
      } else {
        let cut = -start
        var points = [
          try HapticPattern.Point(0, e.intensity(at: cut), sharpness: e.sharpness(at: cut))
        ]
        for p in e.points where p.timeMs > cut {
          points.append(try .init(p.timeMs - cut, p.intensity, sharpness: p.sharpness))
        }
        if points.contains(where: { $0.intensity > 0 }) {
          events.append(try .continuous(0, sharpness: e.sharpness, points: points))
        }
      }
    }
    return events.isEmpty ? nil : try HapticPattern(events)
  }
}
