import Flutter
import UIKit
import UniformTypeIdentifiers

/// The folder the owner picks once (a USB drive's, say), kept as a security-scoped bookmark and opened again by
/// itself whenever it's there, so downloads go to it without asking each time.
public class LumenFolderPlugin: NSObject, FlutterPlugin, UIDocumentPickerDelegate {
  private static let key = "lumen_download_folder"
  private var pending: FlutterResult?
  private var open: URL?

  public static func register(with registrar: FlutterPluginRegistrar) {
    let channel = FlutterMethodChannel(name: "lumen/folder", binaryMessenger: registrar.messenger())
    let me = LumenFolderPlugin()
    registrar.addMethodCallDelegate(me, channel: channel)
  }

  public func handle(_ call: FlutterMethodCall, result: @escaping FlutterResult) {
    switch call.method {
    case "pick":
      pick(result)
    case "export":
      let paths = (call.arguments as? [String]) ?? []
      export(paths, result)
    case "resolveFile":
      result(resolveFile((call.arguments as? String) ?? ""))
    case "openVideo":
      openVideo((call.arguments as? Bool) ?? false, result)
    case "path":
      result(resolve())
    case "room":
      // what the system would let Lumen fill, its own clearing up counted
      let home = URL(fileURLWithPath: NSHomeDirectory())
      let v = try? home.resourceValues(forKeys: [.volumeAvailableCapacityForImportantUsageKey, .volumeTotalCapacityKey])
      if let free = v?.volumeAvailableCapacityForImportantUsage, let total = v?.volumeTotalCapacity {
        result([NSNumber(value: free), NSNumber(value: total)])
      } else {
        result(nil)
      }
    case "awake":
      UIApplication.shared.isIdleTimerDisabled = (call.arguments as? Bool) ?? false
      result(nil)
    case "name":
      result(UserDefaults.standard.string(forKey: LumenFolderPlugin.key + "_name"))
    case "clear":
      open?.stopAccessingSecurityScopedResource()
      open = nil
      UserDefaults.standard.removeObject(forKey: LumenFolderPlugin.key)
      UserDefaults.standard.removeObject(forKey: LumenFolderPlugin.key + "_name")
      result(nil)
    default:
      result(FlutterMethodNotImplemented)
    }
  }

  private func pick(_ result: @escaping FlutterResult) {
    guard let top = LumenFolderPlugin.topController() else {
      result(nil)
      return
    }
    let picker = UIDocumentPickerViewController(forOpeningContentTypes: [UTType.folder], asCopy: false)
    picker.delegate = self
    picker.allowsMultipleSelection = false
    // the whole screen, and the picker kept here till it answers (Open did nothing in the sheet on an iPad: the
    // owner, 2026-12-05)
    picker.modalPresentationStyle = .fullScreen
    current = picker
    pending = result
    top.present(picker, animated: true)
  }

  private var current: UIDocumentPickerViewController?
  /// Copying files out (to a drive): true once the picker put them there.
  private var exporting = false
  private var findingVideo = false
  /// Films on a drive opened for playing, by their bookmark.
  private var files: [String: URL] = [:]

  /// A film kept on a drive, by its bookmark: its path, opened for reading; nil when the drive isn't there.
  private func resolveFile(_ b64: String) -> String? {
    if let u = files[b64], FileManager.default.fileExists(atPath: u.path) { return u.path }
    guard let data = Data(base64Encoded: b64) else { return nil }
    var stale = false
    guard let url = try? URL(resolvingBookmarkData: data, options: [], relativeTo: nil, bookmarkDataIsStale: &stale) else { return nil }
    _ = url.startAccessingSecurityScopedResource()
    guard FileManager.default.fileExists(atPath: url.path) else { return nil }
    files[b64] = url
    return url.path
  }

  /// A film picked on a drive to play there (not copied in).
  private func openVideo(_ copy: Bool, _ result: @escaping FlutterResult) {
    guard let top = LumenFolderPlugin.topController() else {
      result(nil)
      return
    }
    var types: [UTType] = [.movie, .video, .audiovisualContent]
    for e in ["mkv", "mp4", "m4v", "avi", "ts", "webm"] { if let t = UTType(filenameExtension: e) { types.append(t) } }
    // copy: the picker hands Lumen its own copy (what an app signed on the device is given; reading in place did
    // nothing there: the owner, 2026-12-05)
    let picker = UIDocumentPickerViewController(forOpeningContentTypes: types, asCopy: copy)
    picker.delegate = self
    picker.allowsMultipleSelection = false
    current = picker
    findingVideo = true
    pending = result
    top.present(picker, animated: true)
  }

  /// Files copied where the owner chooses (a USB drive): the picker itself writes them, which works where an app
  /// signed on the device can't be given a folder of its own (the owner, 2026-12-05: Open did nothing).
  private func export(_ paths: [String], _ result: @escaping FlutterResult) {
    guard let top = LumenFolderPlugin.topController(), !paths.isEmpty else {
      result(false)
      return
    }
    let urls = paths.map { URL(fileURLWithPath: $0) }
    let picker = UIDocumentPickerViewController(forExporting: urls, asCopy: true)
    // opens where the last move went (the drive's folder), so it's one tap on Move (the owner, 2026-12-06)
    if let last = UserDefaults.standard.string(forKey: LumenFolderPlugin.key + "_lastExport") {
      picker.directoryURL = URL(fileURLWithPath: last, isDirectory: true)
    }
    picker.delegate = self
    current = picker
    exporting = true
    pending = result
    top.present(picker, animated: true)
  }

  /// The older answer, which some iPadOS versions still send for a folder.
  public func documentPicker(_ controller: UIDocumentPickerViewController, didPickDocumentAt url: URL) {
    documentPicker(controller, didPickDocumentsAt: [url])
  }

  public func documentPicker(_ controller: UIDocumentPickerViewController, didPickDocumentsAt urls: [URL]) {
    current = nil
    if pending == nil { return }
    if exporting || findingVideo {
      // where each copy went (or the film found), kept so Lumen can play it from there later
      let finding = findingVideo
      exporting = false
      findingVideo = false
      var out: [[String: String]] = []
      for u in urls {
        let ok = u.startAccessingSecurityScopedResource()
        var bm = ""
        if let d = (try? u.bookmarkData(options: [], includingResourceValuesForKeys: nil, relativeTo: nil))
            ?? (try? u.bookmarkData(options: [.minimalBookmark], includingResourceValuesForKeys: nil, relativeTo: nil)) {
          bm = d.base64EncodedString()
        }
        if finding && ok { files[bm] = u } else if ok { u.stopAccessingSecurityScopedResource() }
        out.append(["bookmark": bm, "path": u.path, "name": u.lastPathComponent])
      }
      if !finding, let first = urls.first {
        UserDefaults.standard.set(first.deletingLastPathComponent().path, forKey: LumenFolderPlugin.key + "_lastExport")
      }
      pending?(out)
      pending = nil
      return
    }
    controller.dismiss(animated: true)
    guard let url = urls.first else {
      pending?(nil)
      pending = nil
      return
    }
    let ok = url.startAccessingSecurityScopedResource()
    defer { if ok { url.stopAccessingSecurityScopedResource() } }
    do {
      // a drive's own format (exFAT) can refuse the usual kind of bookmark: the smallest one then
      var data: Data
      do {
        data = try url.bookmarkData(options: [], includingResourceValuesForKeys: nil, relativeTo: nil)
      } catch {
        data = try url.bookmarkData(options: [.minimalBookmark], includingResourceValuesForKeys: nil, relativeTo: nil)
      }
      UserDefaults.standard.set(data, forKey: LumenFolderPlugin.key)
      UserDefaults.standard.set(url.lastPathComponent, forKey: LumenFolderPlugin.key + "_name")
      open?.stopAccessingSecurityScopedResource()
      open = nil
      pending?(url.lastPathComponent)
    } catch {
      pending?(FlutterError(code: "bookmark", message: "The iPad wouldn't let Lumen keep this folder.", details: nil))
    }
    pending = nil
  }

  public func documentPickerWasCancelled(_ controller: UIDocumentPickerViewController) {
    current = nil
    if exporting || findingVideo {
      exporting = false
      findingVideo = false
      pending?(nil)
      pending = nil
      return
    }
    pending?(nil)
    pending = nil
  }

  /// The folder's path, opened for writing; nil when none is set or it isn't plugged in.
  private func resolve() -> String? {
    guard let data = UserDefaults.standard.data(forKey: LumenFolderPlugin.key) else { return nil }
    var stale = false
    guard let url = try? URL(resolvingBookmarkData: data, options: [], relativeTo: nil, bookmarkDataIsStale: &stale) else { return nil }
    if open?.path != url.path {
      open?.stopAccessingSecurityScopedResource()
      open = url.startAccessingSecurityScopedResource() ? url : nil
    }
    guard open != nil, FileManager.default.fileExists(atPath: url.path), FileManager.default.isWritableFile(atPath: url.path) else { return nil }
    if stale, let fresh = try? url.bookmarkData(options: [], includingResourceValuesForKeys: nil, relativeTo: nil) {
      UserDefaults.standard.set(fresh, forKey: LumenFolderPlugin.key)
    }
    return url.path
  }

  private static func topController() -> UIViewController? {
    let windows = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.flatMap { $0.windows }
    var c = (windows.first { $0.isKeyWindow } ?? windows.first)?.rootViewController
    while let shown = c?.presentedViewController { c = shown }
    return c
  }
}
