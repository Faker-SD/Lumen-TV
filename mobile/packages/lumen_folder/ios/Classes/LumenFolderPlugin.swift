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
    case "path":
      result(resolve())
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
    let picker = UIDocumentPickerViewController(forOpeningContentTypes: [UTType.folder])
    picker.delegate = self
    picker.allowsMultipleSelection = false
    pending = result
    top.present(picker, animated: true)
  }

  public func documentPicker(_ controller: UIDocumentPickerViewController, didPickDocumentsAt urls: [URL]) {
    guard let url = urls.first else {
      pending?(nil)
      pending = nil
      return
    }
    let ok = url.startAccessingSecurityScopedResource()
    defer { if ok { url.stopAccessingSecurityScopedResource() } }
    do {
      let data = try url.bookmarkData(options: [], includingResourceValuesForKeys: nil, relativeTo: nil)
      UserDefaults.standard.set(data, forKey: LumenFolderPlugin.key)
      UserDefaults.standard.set(url.lastPathComponent, forKey: LumenFolderPlugin.key + "_name")
      open?.stopAccessingSecurityScopedResource()
      open = nil
      pending?(url.lastPathComponent)
    } catch {
      pending?(nil)
    }
    pending = nil
  }

  public func documentPickerWasCancelled(_ controller: UIDocumentPickerViewController) {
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
