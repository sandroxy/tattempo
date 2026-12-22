/// A description of the requested Core Haptics commands, never a physical feedback receipt.
public struct HapticPlan: Sendable {
  public enum Route: String, Sendable { case coreHaptics }
  public enum Loss: String, Sendable { case deviceTimedPulse }
  public let route: Route = .coreHaptics
  public let losses: Set<Loss>
  struct Knot: Equatable, Sendable {
    let ms: Int
    let intensity, sharpness: Float
  }
  struct Command: Equatable, Sendable {
    let startMs: Int
    let knots: [Knot]
    var pulse: Bool { knots.count == 1 }
  }
  let commands: [Command]
  init(_ pattern: HapticPattern) {
    losses = pattern.events.contains(where: { $0.isPulse }) ? [.deviceTimedPulse] : []
    commands = pattern.events.map { event in
      Command(
        startMs: event.startMs,
        knots: event.points.map {
          Knot(
            ms: $0.timeMs, intensity: Float($0.intensity),
            sharpness: Float($0.sharpness ?? event.sharpness))
        })
    }
  }

  /// The system chooses transient durations. Width differences alone do not change an impulse.
  public func sameCommands(as other: HapticPlan) -> Bool { commands == other.commands }
}
