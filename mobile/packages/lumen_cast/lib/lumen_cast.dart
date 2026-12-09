import 'dart:io';

import 'package:flutter/services.dart';

/// AirPlay and Chromecast on the iPhone and iPad (the owner, 2026-12-08), done by iOS's own player and Google's
/// own Cast SDK. Nothing on other systems.
class LumenCast {
  static const _ch = MethodChannel('lumen/cast');

  /// Told when iOS's AirPlay player closes, so the page under it can set how it turns again.
  static void Function()? onClosed;
  static bool _heard = false;

  static void _listen() {
    if (_heard) return;
    _heard = true;
    _ch.setMethodCallHandler((call) async {
      if (call.method == 'airplayClosed') onClosed?.call();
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
  static Future<List<({String id, String name})>> find({double wait = 3}) async {
    if (!Platform.isIOS) return const [];
    try {
      final l = await _ch.invokeMethod<List<dynamic>>('castFind', {'wait': wait}) ?? const [];
      return [for (final x in l) if (x is Map) (id: '${x['id']}', name: '${x['name']}')];
    } catch (_) {
      return const [];
    }
  }

  /// Plays [url] on Chromecast [id]: true when it took it.
  static Future<bool> play(String id, String url, {String title = 'Lumen', bool live = true, String type = 'application/x-mpegURL'}) async {
    if (!Platform.isIOS) return false;
    try {
      return await _ch
              .invokeMethod<bool>('castPlay', {'id': id, 'url': url, 'title': title, 'live': live, 'type': type})
              .timeout(const Duration(seconds: 25), onTimeout: () => false) ??
          false;
    } catch (_) {
      return false;
    }
  }
}
