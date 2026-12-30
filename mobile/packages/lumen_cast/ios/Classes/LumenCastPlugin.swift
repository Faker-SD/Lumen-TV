import AVFoundation
import AVKit
import Flutter
import GoogleCast
import UIKit

/// AirPlay and Chromecast for Lumen on the iPhone and iPad (the owner, 2026-12-08). AirPlay: the link plays in
/// iOS's own player, its AirPlay list opened at once to pick the TV. Chromecast: the TVs found on the Wi-Fi, and the
/// one picked plays the link in Google's own player on it. The links hold the person's logins: never logged.
public class LumenCastPlugin: NSObject, FlutterPlugin, GCKSessionManagerListener, GCKRequestDelegate {
  static var channel: FlutterMethodChannel?
  private var started = false
  /// The Chromecast last played on, to join it again when the link to it was lost.
  private var lastDevice = ""

  /// Joins the Chromecast again when the phone lost its link to it (what plays there goes on, not started over).
  private func rejoin() {
    guard started, !lastDevice.isEmpty else { return }
    let sm = GCKCastContext.sharedInstance().sessionManager
    if sm.currentCastSession != nil || sm.connectionState == .connecting { return }
    if let dev = GCKCastContext.sharedInstance().discoveryManager.device(withUniqueID: lastDevice) {
      sm.startSession(with: dev)
    }
  }
  private var pendingLoad: (() -> Void)?
  private var pendingResult: FlutterResult?

  public static func register(with registrar: FlutterPluginRegistrar) {
    let channel = FlutterMethodChannel(name: "lumen/cast", binaryMessenger: registrar.messenger())
    LumenCastPlugin.channel = channel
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
    case "pip":
      PipHost.start(a, channel: LumenCastPlugin.channel, result)
    case "pipArm":
      PipHost.start(a, channel: LumenCastPlugin.channel, result, armed: true)
    case "pipHold":
      PipHost.now?.hold((a["on"] as? Bool) ?? false)
      result(nil)
    case "pipDisarm":
      if PipHost.now?.armed == true { PipHost.stop() }
      result(nil)
    case "pipStop":
      let t = PipHost.now?.player.currentTime().seconds ?? 0
      PipHost.stop()
      result(t.isFinite ? t : 0)
    case "castFind":
      castFind((a["wait"] as? Double) ?? 3.0, result)
    case "castPlay":
      castPlay(a, result)
    case "castStop":
      if started { GCKCastContext.sharedInstance().sessionManager.endSessionAndStopCasting(true) }
      result(nil)
    case "castControl":
      castControl(a, result)
    case "castStatus":
      castStatus(result)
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
    // the silent copy waiting for the small window took the TV too, and the picture went back and forth (the
    // owner, 2026-12-13): it goes, AirPlay's player alone sends to the TV
    PipHost.stop()
    // the one left playing on the TV makes way
    SidewaysPlayer.onTv?.pause()
    SidewaysPlayer.onTv = nil
    try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
    try? AVAudioSession.sharedInstance().setActive(true)
    // the link alone, nothing sent with it: with anything (even its own name for the player) iOS can't hand the
    // link to the TV, keeps the picture on the phone and sends the TV only the sound (the owner, 2026-12-13)
    let player = AVPlayer(url: url)
    player.allowsExternalPlayback = true
    player.usesExternalPlaybackWhileExternalScreenIsActive = true
    let vc = SidewaysPlayer()
    vc.player = player
    // on the TV, not a small window on the phone
    vc.allowsPictureInPicturePlayback = false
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
    // the phone locked or Lumen in the background: the link to the TV kept, so the remote still works after
    // (the owner, 2026-12-08: back on the remote, nothing answered)
    options.suspendSessionsWhenBackgrounded = false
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
        out.append(["id": d.uniqueID, "name": d.friendlyName ?? "Chromecast", "ip": d.networkAddress.ipAddress ?? ""])
      }
      result(out)
    }
  }

  private func castPlay(_ a: [String: Any], _ result: @escaping FlutterResult) {
    ensureCast()
    if let id = a["id"] as? String { lastDevice = id }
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
    // the subtitles the phone had, as WebVTT the TV's player reads (the owner, 2026-12-08)
    var tracks: [GCKMediaTrack] = []
    for (i, sub) in ((a["subs"] as? [[String: String]]) ?? []).enumerated() {
      guard let src = sub["vtt"], !src.isEmpty else { continue }
      let t = GCKMediaTrack(identifier: i + 1, contentIdentifier: src, contentType: "text/vtt", type: .text, textSubtype: .subtitles,
                            name: sub["name"] ?? "Subtitles", languageCode: sub["lang"], customData: nil)
      if let t = t { tracks.append(t) }
    }
    if !tracks.isEmpty { b.mediaTracks = tracks }
    // plain white letters with a shadow, no black box behind them (the owner, 2026-12-08)
    if let st = GCKMediaTextTrackStyle.createDefault() as GCKMediaTextTrackStyle? {
      st.backgroundColor = GCKColor(red: 0, green: 0, blue: 0, alpha: 0)
      st.windowColor = GCKColor(red: 0, green: 0, blue: 0, alpha: 0)
      st.foregroundColor = GCKColor(red: 1, green: 1, blue: 1, alpha: 1)
      st.edgeType = .dropShadow
      st.edgeColor = GCKColor(red: 0, green: 0, blue: 0, alpha: 1)
      st.fontGenericFamily = .sansSerif
      b.textTrackStyle = st
    }
    let info = b.build()
    let opts = GCKMediaLoadOptions()
    opts.autoplay = true
    // where the phone was (the owner, 2026-12-08: it started the episode from its beginning)
    opts.playPosition = (a["start"] as? Double) ?? 0
    if let on = a["subOn"] as? Int, on >= 0, on < tracks.count { opts.activeTrackIDs = [NSNumber(value: on + 1)] }
    pendingResult?(false)
    pendingResult = result
    let load: () -> Void = { [weak self] in
      guard let client = GCKCastContext.sharedInstance().sessionManager.currentCastSession?.remoteMediaClient else {
        self?.finish(false)
        return
      }
      // its answer waited for: the TV's player says whether it could open the link (the owner, 2026-12-08: the
      // phone said it played while the TV showed only the Cast sign)
      let req = client.loadMedia(info, with: opts)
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

  private var client: GCKRemoteMediaClient? {
    started ? GCKCastContext.sharedInstance().sessionManager.currentCastSession?.remoteMediaClient : nil
  }

  /// The phone as the remote: play, pause, jump, subtitles on (a track) or off.
  private func castControl(_ a: [String: Any], _ result: @escaping FlutterResult) {
    guard let c = client else {
      rejoin()
      result(false)
      return
    }
    switch (a["do"] as? String) ?? "" {
    case "play": c.play()
    case "pause": c.pause()
    case "seek":
      let o = GCKMediaSeekOptions()
      o.interval = (a["to"] as? Double) ?? 0
      o.resumeState = .unchanged
      c.seek(with: o)
    case "subs":
      let id = (a["track"] as? Int) ?? 0
      c.setActiveTrackIDs(id > 0 ? [NSNumber(value: id)] : [])
    default: break
    }
    result(true)
  }

  /// Where it is on the TV: seconds in, its length, playing or not, the subtitle track on (0 none); nil when not casting.
  private func castStatus(_ result: @escaping FlutterResult) {
    guard let c = client else {
      rejoin()
      result(nil)
      return
    }
    guard let st = c.mediaStatus else {
      c.requestStatus()
      result(["pos": 0, "dur": 0, "playing": false, "track": 0, "idle": false, "waiting": true])
      return
    }
    let on = (st.activeTrackIDs?.first as? NSNumber)?.intValue ?? 0
    result([
      "pos": c.approximateStreamPosition(),
      "dur": st.mediaInformation?.streamDuration ?? 0,
      "playing": st.playerState == .playing || st.playerState == .buffering,
      "track": on,
      "idle": st.playerState == .idle,
    ])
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

/// iOS's own picture in picture (the owner, 2026-12-12): the link plays in iOS's player in a small window over
/// everything, Lumen closed or not. Its ↗ key brings Lumen's player back where it was; its ✕ stops it.
final class PipHost: NSObject, AVPictureInPictureControllerDelegate {
  static var now: PipHost?
  let player: AVPlayer
  let layer: AVPlayerLayer
  let holder: UIView
  var pip: AVPictureInPictureController?
  var watch: NSKeyValueObservation?
  weak var channel: FlutterMethodChannel?
  var back = false
  /// Ready beside Lumen's own player, silent, so swiping home puts the game in the small window (the owner,
  /// 2026-12-13); it takes over only then.
  var armed = false
  var url: URL?

  init(player: AVPlayer, holder: UIView, channel: FlutterMethodChannel?) {
    self.player = player
    self.layer = AVPlayerLayer(player: player)
    self.holder = holder
    self.channel = channel
    super.init()
  }

  static func start(_ a: [String: Any], channel: FlutterMethodChannel?, _ result: @escaping FlutterResult, armed: Bool = false) {
    guard AVPictureInPictureController.isPictureInPictureSupported(), let s = a["url"] as? String, let url = URL(string: s) else {
      result(false)
      return
    }
    if armed, let h = now, h.armed, h.url == url {
      result(true)
      return
    }
    stop()
    try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
    try? AVAudioSession.sharedInstance().setActive(true)
    let headers = (a["headers"] as? [String: String]) ?? [:]
    let asset = AVURLAsset(url: url, options: headers.isEmpty ? nil : ["AVURLAssetHTTPHeaderFieldsKey": headers])
    let item = AVPlayerItem(asset: asset)
    // quicker into the window: a few seconds buffered, then it plays (the owner, 2026-12-12); iOS still waits
    // when it runs short, so it doesn't stop for good (it froze with nothing to press)
    item.preferredForwardBufferDuration = 4
    let player = AVPlayer(playerItem: item)
    player.allowsExternalPlayback = false
    let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
    guard let window = scenes.flatMap({ $0.windows }).first(where: { $0.isKeyWindow }) else {
      result(false)
      return
    }
    // a small view for its picture, in a corner, till the window takes it
    // behind Lumen's own picture, the size of the screen and not see-through: iOS only goes into the small
    // window by itself from a picture that is showing (the owner, 2026-12-13: swiping home did nothing)
    let holder = UIView(frame: window.bounds)
    holder.isUserInteractionEnabled = false
    holder.backgroundColor = .black
    window.insertSubview(holder, at: 0)
    let h = PipHost(player: player, holder: holder, channel: channel)
    h.layer.frame = holder.bounds
    h.layer.videoGravity = .resizeAspect
    holder.layer.addSublayer(h.layer)
    let pip = AVPictureInPictureController(playerLayer: h.layer)
    pip?.delegate = h
    if #available(iOS 14.2, *) { pip?.canStartPictureInPictureAutomaticallyFromInline = true }
    // the window plain, without the big play and ten-second keys over the picture (the owner, 2026-12-12): no
    // jumping, and iOS's own setting for no keys where it has it; ✕ and ↗ stay
    pip?.requiresLinearPlayback = true
    if let p = pip, p.responds(to: NSSelectorFromString("setControlsStyle:")) { p.setValue(1, forKey: "controlsStyle") }
    h.pip = pip
    h.armed = armed
    h.url = url
    now = h
    if armed {
      player.volume = 0
      player.play()
      h.keepGoing(url: url, headers: headers)
      result(pip != nil)
      return
    }
    let start = (a["start"] as? Double) ?? 0
    if start > 0 { player.seek(to: CMTime(seconds: start, preferredTimescale: 600)) }
    player.play()
    // into its small window as soon as iOS says it can
    h.watch = pip?.observe(\.isPictureInPicturePossible, options: [.initial, .new]) { c, _ in
      if c.isPictureInPicturePossible && !c.isPictureInPictureActive {
        DispatchQueue.main.async { c.startPictureInPicture() }
      }
    }
    h.keepGoing(url: url, headers: headers)
    result(pip != nil)
  }

  /// Lumen's own player is paused: the silent copy waits stopped too, and iOS doesn't open the small window by itself
  /// (the owner, 2026-12-30). Nothing once the window is open.
  var held = false

  func hold(_ on: Bool) {
    guard armed, held != on else { return }
    held = on
    if #available(iOS 14.2, *) { pip?.canStartPictureInPictureAutomaticallyFromInline = !on }
    if on {
      player.pause()
    } else {
      stillSince = nil
      // live again, not from where it was stopped
      player.seek(to: .positiveInfinity)
      player.play()
    }
  }

  var tick: Timer?
  var stillSince: Date?
  var lastTime: Double = -1

  /// The window has no keys: a picture that stops is set going again, and one stuck long opened again (the
  /// owner, 2026-12-12: it froze, and nothing could start it).
  func keepGoing(url: URL, headers: [String: String]) {
    tick = Timer.scheduledTimer(withTimeInterval: 2, repeats: true) { [weak self] _ in
      guard let self = self, PipHost.now === self, !self.held else { return }
      let t = self.player.currentTime().seconds
      if self.player.timeControlStatus == .paused { self.player.play() }
      if t.isFinite && t != self.lastTime {
        self.lastTime = t
        self.stillSince = nil
        return
      }
      if self.stillSince == nil { self.stillSince = Date() }
      let failed = self.player.currentItem?.status == .failed
      if failed || Date().timeIntervalSince(self.stillSince!) > 10 {
        self.stillSince = nil
        let asset = AVURLAsset(url: url, options: headers.isEmpty ? nil : ["AVURLAssetHTTPHeaderFieldsKey": headers])
        let item = AVPlayerItem(asset: asset)
        item.preferredForwardBufferDuration = 4
        self.player.replaceCurrentItem(with: item)
        self.player.play()
      }
    }
  }

  static func stop() {
    guard let h = now else { return }
    now = nil
    h.watch = nil
    h.tick?.invalidate()
    h.pip?.stopPictureInPicture()
    h.player.pause()
    h.player.replaceCurrentItem(with: nil)
    h.holder.removeFromSuperview()
  }

  func pictureInPictureControllerWillStartPictureInPicture(_ c: AVPictureInPictureController) {
    guard armed else { return }
    armed = false
    player.volume = 1
    channel?.invokeMethod("pipAuto", arguments: nil)
  }

  func pictureInPictureControllerDidStartPictureInPicture(_ c: AVPictureInPictureController) {
    holder.isHidden = true
  }

  // ↗: Lumen's own player again where it was
  func pictureInPictureController(_ c: AVPictureInPictureController, restoreUserInterfaceForPictureInPictureStopWithCompletionHandler done: @escaping (Bool) -> Void) {
    back = true
    channel?.invokeMethod("pipBack", arguments: ["pos": player.currentTime().seconds.isFinite ? player.currentTime().seconds : 0])
    done(true)
  }

  func pictureInPictureControllerDidStopPictureInPicture(_ c: AVPictureInPictureController) {
    if PipHost.now === self { PipHost.stop() }
  }

  func pictureInPictureController(_ c: AVPictureInPictureController, failedToStartPictureInPictureWithError error: Error) {
    channel?.invokeMethod("pipFailed", arguments: nil)
    if PipHost.now === self { PipHost.stop() }
  }
}
