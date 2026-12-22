#if os(iOS)
  import CoreHaptics
  import Foundation

  extension HapticPlayer {
    public convenience init() { self.init(driver: CoreHapticsDriver()) }
  }

  extension HapticPattern {
    /// Build a fresh native pattern without starting an engine.
    public func coreHapticsPattern() throws -> CHHapticPattern {
      try HapticPlan(self).nativePattern()
    }
  }

  extension HapticPlan {
    func nativePattern() throws -> CHHapticPattern {
      var native = [CHHapticEvent]()
      var curves = [CHHapticParameterCurve]()
      var resetIntensity = false
      var resetSharpness = false
      for command in commands {
        let onset = Double(command.startMs) / 1000
        let first = command.knots[0]
        let last = command.knots[command.knots.count - 1]
        let parameters = [
          CHHapticEventParameter(
            parameterID: .hapticIntensity, value: command.pulse ? first.intensity : 1),
          CHHapticEventParameter(parameterID: .hapticSharpness, value: first.sharpness),
        ]
        if command.pulse {
          native.append(
            CHHapticEvent(eventType: .hapticTransient, parameters: parameters, relativeTime: onset))
        } else {
          native.append(
            CHHapticEvent(
              eventType: .hapticContinuous, parameters: parameters,
              relativeTime: onset, duration: Double(last.ms) / 1000))
        }
        // Controls persist across event boundaries. Reset a prior offset at the next onset.
        func curve(_ id: CHHapticDynamicParameter.ID, _ value: (Knot) -> Float) {
          let points = command.knots.map {
            CHHapticParameterCurve.ControlPoint(
              relativeTime: Double($0.ms) / 1000, value: value($0))
          }
          curves.append(
            CHHapticParameterCurve(parameterID: id, controlPoints: points, relativeTime: onset))
        }
        if !command.pulse || resetIntensity {
          curve(.hapticIntensityControl) { command.pulse ? 1 : $0.intensity }
        }
        let changes = command.knots.contains { $0.sharpness != first.sharpness }
        if changes || resetSharpness {
          curve(.hapticSharpnessControl) { $0.sharpness - first.sharpness }
        }
        resetIntensity = !command.pulse && last.intensity != 1
        resetSharpness = last.sharpness != first.sharpness
      }
      return try CHHapticPattern(events: native, parameterCurves: curves)
    }
  }

  @MainActor final class CoreHapticsDriver: HapticDriver {
    let available = CHHapticEngine.capabilitiesForHardware().supportsHaptics
    var interruption: ((HapticPlayer.Interruption) -> Void)?
    private var engine: CHHapticEngine?
    private var player: CHHapticPatternPlayer?
    private var prepared: HapticPattern?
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

    func engineStopped(_ reason: CHHapticEngine.StoppedReason, generation: Int) {
      // Automatic power saving keeps the player reusable. The next start wakes the engine.
      guard reason != .idleTimeout else { return }
      invalidate(.engineStopped(reason.rawValue), generation: generation)
    }

    private func runningEngine() throws -> CHHapticEngine {
      if let engine { return engine }
      let fresh = try CHHapticEngine()
      fresh.playsHapticsOnly = true
      fresh.isAutoShutdownEnabled = true
      generation += 1
      let token = generation
      fresh.stoppedHandler = { [weak self] reason in
        Task { @MainActor in self?.engineStopped(reason, generation: token) }
      }
      fresh.resetHandler = { [weak self] in
        Task { @MainActor in self?.invalidate(.engineReset, generation: token) }
      }
      try fresh.start()
      engine = fresh
      return fresh
    }

    func submit(_ pattern: HapticPattern) throws {
      if let player, prepared == pattern {
        try player.start(atTime: CHHapticTimeImmediate)
        return
      }
      let native = try pattern.coreHapticsPattern()
      let next = try runningEngine().makePlayer(with: native)
      prepared = pattern
      player = next
      try next.start(atTime: CHHapticTimeImmediate)
    }
    func cancel() throws {
      defer {
        player = nil
        prepared = nil
      }
      try player?.stop(atTime: CHHapticTimeImmediate)
    }
    func shutdown() {
      generation += 1
      unschedule()
      player = nil
      prepared = nil
      engine?.stop(completionHandler: nil)
      engine = nil
    }
  }
#endif
