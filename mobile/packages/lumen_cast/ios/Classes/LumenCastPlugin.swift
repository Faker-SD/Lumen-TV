import AVFoundation
import AVKit
import Flutter
import GoogleCast
import UIKit

/// AirPlay and Chromecast for Lumen on the iPhone and iPad (the owner, 2026-12-08). AirPlay: the link plays in
/// iOS's own player, its AirPlay list opened at once to pick the TV. Chromecast: the TVs found on the Wi-Fi, and the
/// one picked plays the link in Google's own player on it. The links hold the person's logins: never logged.
public class LumenCastPlugin: NSObject, FlutterPlugin, GCKSessionManagerListener, GCKRequestDelegate {
  private var started = false
  private var pendingLoad: (() -> Void)?
  private var pendingResult: FlutterResult?

  public static func register(with registrar: FlutterPluginRegistrar) {
    let channel = FlutterMethodChannel(name: "lumen/cast", binaryMessenger: registrar.messenger())
    let me = LumenCastPlugin()
    registrar.addMethodCallDelegate(me, channel: channel)
    // iOS's player closed: Lumen sets again how its page turns
    NotificationCenter.default.addObserver(forName: Notification.Name("LumenAirPlayClosed"), object: nil, queue: .main) { _ in
      channel.invokeMethod("airplayClosed", arguments: nil)
    }
  }

  public func handle(_ call: FlutterMethodCall, result: @escaping FlutterResult) {
    let a = (call.arguments as? [String: Any]) ?? [:]
    switch call.method {
    case "airplay":
      airplay(a, result)
    case "castFind":
      castFind((a["wait"] as? Double) ?? 3.0, result)
    case "castPlay":
      castPlay(a, result)
    case "castStop":
      if started { GCKCastContext.sharedInstance().sessionManager.endSessionAndStopCasting(true) }
      result(nil)
    default:
      result(FlutterMethodNotImplemented)
    }
  }

  // MARK: AirPlay

  private func top() -> UIViewController? {
    let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
    var vc = scenes.flatMap { $0.windows }.first { $0.isKeyWindow }?.rootViewController
    while let p = vc?.presentedViewController { vc = p }
    return vc
  }

  private func airplay(_ a: [String: Any], _ result: @escaping FlutterResult) {
    guard let s = a["url"] as? String, let url = URL(string: s), let host = top() else {
      result(false)
      return
    }
    // the one left playing on the TV makes way
    SidewaysPlayer.onTv?.pause()
    SidewaysPlayer.onTv = nil
    try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
    try? AVAudioSession.sharedInstance().setActive(true)
    let headers = (a["headers"] as? [String: String]) ?? [:]
    let asset = AVURLAsset(url: url, options: headers.isEmpty ? nil : ["AVURLAssetHTTPHeaderFieldsKey": headers])
    let player = AVPlayer(playerItem: AVPlayerItem(asset: asset))
    player.allowsExternalPlayback = true
    player.usesExternalPlaybackWhileExternalScreenIsActive = true
    let vc = SidewaysPlayer()
    vc.player = player
    vc.modalPresentationStyle = .fullScreen
    host.present(vc, animated: true) {
      player.play()
      // the AirPlay list opened at once, so the TV is one tap away
      let picker = AVRoutePickerView(frame: CGRect(x: 0, y: 0, width: 1, height: 1))
      picker.alpha = 0.01
      vc.view.addSubview(picker)
      for v in picker.subviews {
        if let b = v as? UIButton { b.sendActions(for: .touchUpInside) }
      }
    }
    result(true)
  }

  // MARK: Chromecast

  private func ensureCast() {
    if started { return }
    started = true
    let criteria = GCKDiscoveryCriteria(applicationID: kGCKDefaultMediaReceiverApplicationID)
    let options = GCKCastOptions(discoveryCriteria: criteria)
    options.physicalVolumeButtonsWillControlDeviceVolume = true
    GCKCastContext.setSharedInstanceWith(options)
    GCKCastContext.sharedInstance().sessionManager.add(self)
    let dm = GCKCastContext.sharedInstance().discoveryManager
    dm.passiveScan = false
    dm.startDiscovery()
  }

  private func castFind(_ wait: Double, _ result: @escaping FlutterResult) {
    ensureCast()
    let dm = GCKCastContext.sharedInstance().discoveryManager
    dm.passiveScan = false
    dm.startDiscovery()
    DispatchQueue.main.asyncAfter(deadline: .now() + wait) {
      var out: [[String: String]] = []
      let n = Int(dm.deviceCount)
      for i in 0..<n {
        let d = dm.device(at: UInt(i))
        out.append(["id": d.uniqueID, "name": d.friendlyName ?? "Chromecast"])
      }
      result(out)
    }
  }

  private func castPlay(_ a: [String: Any], _ result: @escaping FlutterResult) {
    ensureCast()
    guard let id = a["id"] as? String, let s = a["url"] as? String, let url = URL(string: s),
          let dev = GCKCastContext.sharedInstance().discoveryManager.device(withUniqueID: id) else {
      result(false)
      return
    }
    let b = GCKMediaInformationBuilder(contentURL: url)
    b.streamType = (a["live"] as? Bool ?? true) ? .live : .buffered
    b.contentType = (a["type"] as? String) ?? "application/x-mpegURL"
    let md = GCKMediaMetadata(metadataType: .generic)
    md.setString((a["title"] as? String) ?? "Lumen", forKey: kGCKMetadataKeyTitle)
    b.metadata = md
    let info = b.build()
    pendingResult?(false)
    pendingResult = result
    let load: () -> Void = { [weak self] in
      guard let client = GCKCastContext.sharedInstance().sessionManager.currentCastSession?.remoteMediaClient else {
        self?.finish(false)
        return
      }
      // its answer waited for: the TV's player says whether it could open the link (the owner, 2026-12-08: the
      // phone said it played while the TV showed only the Cast sign)
      let req = client.loadMedia(info)
      req.delegate = self
    }
    let sm = GCKCastContext.sharedInstance().sessionManager
    if let cur = sm.currentCastSession, cur.device.uniqueID == id {
      load()
    } else {
      pendingLoad = load
      if sm.hasConnectedCastSession() { sm.endSession() }
      if !sm.startSession(with: dev) { finish(false) }
    }
  }

  private func finish(_ ok: Bool) {
    pendingLoad = nil
    let r = pendingResult
    pendingResult = nil
    r?(ok)
  }

  public func requestDidComplete(_ request: GCKRequest) {
    finish(true)
  }

  public func request(_ request: GCKRequest, didFailWithError error: GCKError) {
    finish(false)
  }

  public func request(_ request: GCKRequest, didAbortWith abortReason: GCKRequestAbortReason) {
    finish(false)
  }

  public func sessionManager(_ sessionManager: GCKSessionManager, didStart session: GCKCastSession) {
    let l = pendingLoad
    pendingLoad = nil
    l?()
  }

  public func sessionManager(_ sessionManager: GCKSessionManager, didFailToStart session: GCKCastSession, withError error: Error) {
    finish(false)
  }
}

/// iOS's player kept sideways while it's up (the owner, 2026-12-08: it turned the phone upright), and on its way
/// out it has the app ask again how it may turn, so Lumen isn't left stuck sideways after.
final class SidewaysPlayer: AVPlayerViewController {
  override var supportedInterfaceOrientations: UIInterfaceOrientationMask { .landscape }
  override var preferredInterfaceOrientationForPresentation: UIInterfaceOrientation {
    let now = view.window?.windowScene?.interfaceOrientation ?? .landscapeRight
    return now.isLandscape ? now : .landscapeRight
  }

  /// The one still playing on the TV after its screen closed (the owner, 2026-12-08: it should go on there).
  static var onTv: AVPlayer?

  override func viewDidDisappear(_ animated: Bool) {
    super.viewDidDisappear(animated)
    if let p = player, p.isExternalPlaybackActive {
      // on the TV: it plays on, closed here; the next one sent takes its place
      SidewaysPlayer.onTv = p
    } else {
      // not on a TV: stopped, and the AirPlay link let go, so the Apple TV isn't left showing its volume
      player?.pause()
      player?.replaceCurrentItem(with: nil)
      try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }
    let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
    for w in scenes.flatMap({ $0.windows }) {
      if #available(iOS 16.0, *) {
        w.rootViewController?.setNeedsUpdateOfSupportedInterfaceOrientations()
      }
    }
    UIViewController.attemptRotationToDeviceOrientation()
    NotificationCenter.default.post(name: Notification.Name("LumenAirPlayClosed"), object: nil)
  }
}
