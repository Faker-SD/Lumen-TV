import 'dart:io';

import 'package:flutter/services.dart';

/// A folder the owner picked once (on a USB drive plugged into the iPad, say): downloads go there while it's
/// plugged in, with no question each time (the owner, 2026-12-05). iOS gives an app a folder outside its own
/// only through its picker; the choice is kept as a bookmark and opened again by itself.
class LumenFolder {
  static const _ch = MethodChannel('lumen/folder');

  /// The picker: the folder's name, or null when none was picked.
  static Future<String?> pick() async {
    if (!Platform.isIOS) return null;
    lastError = null;
    try {
      return await _ch.invokeMethod<String>('pick');
    } on PlatformException catch (e) {
      lastError = e.message;
      return null;
    } catch (_) {
      return null;
    }
  }

  /// Files copied to where the owner chooses (a drive), by the picker itself; true once they're there.
  static Future<bool> export(List<String> paths) async {
    if (!Platform.isIOS || paths.isEmpty) return false;
    try {
      return await _ch.invokeMethod<bool>('export', paths) ?? false;
    } catch (_) {
      return false;
    }
  }

  /// Why the last pick kept no folder, in plain words; null when it was only cancelled.
  static String? lastError;

  /// The folder picked, by its name; null when none is set.
  static Future<String?> name() async {
    if (!Platform.isIOS) return null;
    try {
      return await _ch.invokeMethod<String>('name');
    } catch (_) {
      return null;
    }
  }

  /// Where it is now, ready to write in; null when none is set or it isn't there (the drive unplugged).
  static Future<String?> path() async {
    if (!Platform.isIOS) return null;
    try {
      return await _ch.invokeMethod<String>('path');
    } catch (_) {
      return null;
    }
  }

  /// Back to this device's own storage.
  static Future<void> clear() async {
    if (!Platform.isIOS) return;
    try {
      await _ch.invokeMethod<void>('clear');
    } catch (_) {}
  }
}
