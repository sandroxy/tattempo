#if os(iOS)
  import UIKit
  #if SWIFT_PACKAGE
    import Tattempo
  #endif

  @objc(TattempoBinding) public final class TattempoBinding: NSObject {
    @objc public static let shared = TattempoBinding()
    @MainActor private var channel: Commands?
    @MainActor private var invalidated = false
    @objc public func request(_ input: String, completion: @escaping (String) -> Void) {
      DispatchQueue.main.async { completion(self.dispatch(input)) }
    }
    @objc public func invalidate() {
      DispatchQueue.main.async {
        self.invalidated = true
        self.releaseChannel()
      }
    }
    @MainActor private func releaseChannel() {
      NotificationCenter.default.removeObserver(self)
      channel?.player.close()
      channel = nil
    }
    @MainActor @objc private func resign() { channel?.player.setActive(false) }
    @MainActor @objc private func activate() { channel?.player.setActive(true) }

    @MainActor private func handle(_ input: String) throws -> Fields {
      guard !invalidated else { return ["code": "closed", "message": "Runtime disposed"] }
      guard input.utf16.count <= 320 * 1024,
        let data = try JSONSerialization.jsonObject(with: Data(input.utf8)) as? Fields
      else { throw Request.Invalid.field("request") }
      let q = Request(data: data)
      let op = try q.text("op")
      if op == "open" {
        releaseChannel()
        let player = HapticPlayer()
        player.setActive(UIApplication.shared.applicationState == .active)
        channel = Commands(player)
        let center = NotificationCenter.default
        center.addObserver(
          self, selector: #selector(resign), name: UIApplication.willResignActiveNotification,
          object: nil)
        center.addObserver(
          self, selector: #selector(activate), name: UIApplication.didBecomeActiveNotification,
          object: nil)
      }
      guard let channel else { return ["code": "stale", "message": "No live session"] }
      var result = try channel.execute(op, q)
      if result["code"] == nil {
        result["code"] = "ok"
        if op == "close" { releaseChannel() }
      }
      return result
    }
    @MainActor func dispatch(_ input: String) -> String {
      let data: Fields
      do { data = try handle(input) } catch let e as HapticPlayer.Rejection {
        let code: String
        switch e {
        case .count, .gapMs, .widthMs, .intervalMs: code = "invalid"
        default: code = e.rawValue
        }
        data = ["code": code, "message": String(describing: e)]
      } catch { data = ["code": "invalid", "message": String(describing: error)] }
      do {
        return String(decoding: try JSONSerialization.data(withJSONObject: data), as: UTF8.self)
      } catch { return #"{"code":"native","message":"Could not serialize native result"}"# }
    }
  }
#endif
