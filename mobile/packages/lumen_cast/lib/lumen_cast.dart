import 'dart:io';

import 'package:flutter/services.dart';

/// AirPlay and Chromecast on the iPhone and iPad (the owner, 2026-12-08), done by iOS's own player and Google's
/// own Cast SDK. Nothing on other systems.
class LumenCast {
  static const _ch = MethodChannel('lumen/cast');

  /// Told when iOS's AirPlay player closes, so the page under it can set how it turns again.
  static void Function()? onClosed;

  /// iOS's small window's ↗ pressed, at [pos] seconds: Lumen's player again there.
  static void Function(double pos)? onPipBack;
  static void Function()? onPipFailed;

  /// Plays [url] in iOS's own picture in picture, from [start] seconds: false when it can't.
  static Future<bool> pip(String url, {Map<String, String> headers = const {}, double start = 0}) async {
    if (!Platform.isIOS) return false;
    _listen();
    try {
      return await _ch.invokeMethod<bool>('pip', {'url': url, 'headers': headers, 'start': start}) ?? false;
    } catch (_) {
      return false;
    }
  }

  /// iOS went into the small window by itself (swiped home): Lumen's own player stops.
  static void Function()? onPipAuto;

  /// Ready, silent, so leaving Lumen puts [url] in iOS's small window by itself.
  static Future<bool> pipArm(String url, {Map<String, String> headers = const {}}) async {
    if (!Platform.isIOS) return false;
    _listen();
    try {
      return await _ch.invokeMethod<bool>('pipArm', {'url': url, 'headers': headers}) ?? false;
    } catch (_) {
      return false;
    }
  }

  /// Paused ([on]): leaving Lumen opens no small window till it plays again.
  static Future<void> pipHold(bool on) async {
    if (!Platform.isIOS) return;
    try {
      await _ch.invokeMethod('pipHold', {'on': on});
    } catch (_) {}
  }

  static Future<void> pipDisarm() async {
    if (!Platform.isIOS) return;
    try {
      await _ch.invokeMethod('pipDisarm');
    } catch (_) {}
  }

  /// Closes iOS's small window; where it was, in seconds.
  static Future<double> pipStop() async {
    try {
      return (await _ch.invokeMethod<num>('pipStop'))?.toDouble() ?? 0;
    } catch (_) {
      return 0;
    }
  }
  static bool _heard = false;

  static void _listen() {
    if (_heard) return;
    _heard = true;
    _ch.setMethodCallHandler((call) async {
      if (call.method == 'airplayClosed') onClosed?.call();
      if (call.method == 'pipBack') onPipBack?.call(((call.arguments as Map?)?['pos'] as num?)?.toDouble() ?? 0);
      if (call.method == 'pipFailed') onPipFailed?.call();
      if (call.method == 'pipAuto') onPipAuto?.call();
      return null;
    });
  }

  /// Plays [url] in iOS's player with its AirPlay list open, to pick the TV.
  static Future<bool> airplay(String url, {Map<String, String> headers = const {}}) async {
    if (!Platform.isIOS) return false;
    _listen();
    try {
      return await _ch.invokeMethod<bool>('airplay', {'url': url, 'headers': headers}) ?? false;
    } catch (_) {
      return false;
    }
  }

  /// The Chromecasts on the Wi-Fi after looking [wait] seconds: (id, name).
  static Future<List<({String id, String name, String ip})>> find({double wait = 3}) async {
    if (!Platform.isIOS) return const [];
    try {
      final l = await _ch.invokeMethod<List<dynamic>>('castFind', {'wait': wait}) ?? const [];
      return [for (final x in l) if (x is Map) (id: '${x['id']}', name: '${x['name']}', ip: '${x['ip'] ?? ''}')];
    } catch (_) {
      return const [];
    }
  }

  /// Plays [url] on Chromecast [id] from [start] seconds, with [subs] ({vtt, lang, name}: WebVTT, a data: link or
  /// an address) and the [subOn]th of them on (-1 none): true when it took it.
  static Future<bool> play(String id, String url,
      {String title = 'Lumen', bool live = true, String type = 'application/x-mpegURL', double start = 0, List<Map<String, String>> subs = const [], int subOn = -1}) async {
    if (!Platform.isIOS) return false;
    try {
      return await _ch
              .invokeMethod<bool>('castPlay', {'id': id, 'url': url, 'title': title, 'live': live, 'type': type, 'start': start, 'subs': subs, 'subOn': subOn})
              .timeout(const Duration(seconds: 25), onTimeout: () => false) ??
          false;
    } catch (_) {
      return false;
    }
  }

  /// The phone as the remote: 'play', 'pause', 'seek' ([to] seconds), 'subs' ([track], 0 off).
  /// False when the link to the TV was lost (it's being joined again).
  static Future<bool> control(String what, {double to = 0, int track = 0}) async {
    try {
      return await _ch.invokeMethod<bool>('castControl', {'do': what, 'to': to, 'track': track}) ?? false;
    } catch (_) {
      return false;
    }
  }

  /// Where it is on the Chromecast, or null when nothing is cast.
  static Future<({double pos, double dur, bool playing, int track, bool idle, bool waiting})?> status() async {
    try {
      final m = await _ch.invokeMethod<Map<dynamic, dynamic>>('castStatus');
      if (m == null) return null;
      return (
        pos: (m['pos'] as num?)?.toDouble() ?? 0,
        dur: (m['dur'] as num?)?.toDouble() ?? 0,
        playing: m['playing'] == true,
        track: (m['track'] as num?)?.toInt() ?? 0,
        idle: m['idle'] == true,
        waiting: m['waiting'] == true,
      );
    } catch (_) {
      return null;
    }
  }

  static Future<void> stop() async {
    try {
      await _ch.invokeMethod('castStop');
    } catch (_) {}
  }
}
