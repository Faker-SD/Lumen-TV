import 'dart:convert';

import 'package:shared_preferences/shared_preferences.dart';

/// Where a download was left, kept on the phone alone (the owner, 2026-12-10: offline, it didn't remember where
/// a film stopped). Not Continue watching, which keeps downloads out (the owner, 2026-12-05).
class DlPos {
  static const _key = 'dl_pos';
  static Map<String, int>? _all;

  static Future<Map<String, int>> _load() async {
    if (_all != null) return _all!;
    try {
      final raw = (await SharedPreferences.getInstance()).getString(_key);
      final m = raw == null ? const {} : jsonDecode(raw) as Map;
      _all = {for (final e in m.entries) '${e.key}': (e.value as num).toInt()};
    } catch (_) {
      _all = {};
    }
    return _all!;
  }

  /// Where [id] was left, in ms; 0 when never, or watched to its end.
  static Future<int> at(String id) async => (await _load())[id] ?? 0;

  /// [id] at [posMs] of [durMs]: kept past its first half-minute, forgotten near its end.
  static Future<void> keep(String id, int posMs, int durMs) async {
    if (id.isEmpty || durMs <= 0) return;
    final m = await _load();
    if (posMs > durMs * 0.92) {
      m.remove(id);
    } else if (posMs >= 30000) {
      m[id] = posMs;
    } else {
      return;
    }
    // the last 300 at most
    while (m.length > 300) {
      m.remove(m.keys.first);
    }
    await (await SharedPreferences.getInstance()).setString(_key, jsonEncode(m));
  }
}
