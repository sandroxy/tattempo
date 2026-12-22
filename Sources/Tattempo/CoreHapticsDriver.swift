#if os(iOS)
  import CoreHaptics
  import Foundation

  extension HapticPlayer {
    public convenience init() { self.init(driver: CoreHapticsDriver()) }
  }

  extension HapticPattern {
    /// Build a fresh native pattern without starting an engine.
    public func coreHapticsPattern() throws -> CHHapticPattern {
      var native = [CHHapticEvent]()
      var curves = [CHHapticParameterCurve]()
      var needsUnity = false
      for event in events {
        let onset = Double(event.startMs) / 1000
        let parameters = [
          CHHapticEventParameter(
            parameterID: .hapticIntensity,
            value: event.isPulse ? Float(event.points[0].intensity) : 1),
          CHHapticEventParameter(parameterID: .hapticSharpness, value: Float(event.sharpness)),
        ]
        native.append(
          CHHapticEvent(
            eventType: event.isPulse ? .hapticTransient : .hapticContinuous, parameters: parameters,
            relativeTime: onset, duration: Double(event.durationMs) / 1000))
        // Intensity control is multiplicative and holds its final value for later events.
        if !event.isPulse || needsUnity {
          let points: [CHHapticParameterCurve.ControlPoint] =
            event.isPulse
            ? [.init(relativeTime: 0, value: 1), .init(relativeTime: 0.001, value: 1)]
            : event.points.map {
              .init(relativeTime: Double($0.timeMs) / 1000, value: Float($0.intensity))
            }
          curves.append(
            CHHapticParameterCurve(
              parameterID: .hapticIntensityControl, controlPoints: points, relativeTime: onset))
          needsUnity = !event.isPulse && event.points.last?.intensity != 1
        }
      }
      return try CHHapticPattern(events: native, parameterCurves: curves)
    }
  }

  @MainActor final class CoreHapticsDriver: HapticDriver {
    let available = CHHapticEngine.capabilitiesForHardware().supportsHaptics
    var interruption: ((HapticPlayer.Interruption) -> Void)?
    private var engine: CHHapticEngine?
    private var player: CHHapticPatternPlayer?
    private var timer: DispatchSourceTimer?
    private var generation = 0
    var now: Int { Int(DispatchTime.now().uptimeNanoseconds / 1_000_000) }

    func schedule(at timeMs: Int, _ action: @escaping @MainActor () -> Void) {
      let source = DispatchSource.makeTimerSource(queue: .main)
      source.setEventHandler { action() }
      source.schedule(
        deadline: .now() + .milliseconds(max(0, timeMs - now)), leeway: .milliseconds(1))
      timer = source
      source.resume()
    }
    func unschedule() {
      timer?.cancel()
      timer = nil
    }

    private func invalidate(_ reason: HapticPlayer.Interruption, generation: Int) {
      guard generation == self.generation else { return }
      shutdown()
      interruption?(reason)
    }

    private func runningEngine() throws -> CHHapticEngine {
      if let engine { return engine }
      let fresh = try CHHapticEngine()
      fresh.playsHapticsOnly = true
      fresh.isAutoShutdownEnabled = true
      generation += 1
      let token = generation
      fresh.stoppedHandler = { [weak self] reason in
        Task { @MainActor in self?.invalidate(.engineStopped(reason.rawValue), generation: token) }
      }
      fresh.resetHandler = { [weak self] in
        Task { @MainActor in self?.invalidate(.engineReset, generation: token) }
      }
      try fresh.start()
      engine = fresh
      return fresh
    }

    func submit(_ pattern: HapticPattern) throws {
      let native = try pattern.coreHapticsPattern()
      let next = try runningEngine().makePlayer(with: native)
      player = next
      try next.start(atTime: CHHapticTimeImmediate)
    }
    func cancel() throws {
      defer { player = nil }
      try player?.stop(atTime: CHHapticTimeImmediate)
    }
    func shutdown() {
      generation += 1
      unschedule()
      player = nil
      engine?.stop(completionHandler: nil)
      engine = nil
    }
  }
#endif
