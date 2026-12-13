import 'dart:async';
import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;
import 'package:shared_preferences/shared_preferences.dart';
import 'net_image.dart';

/// A footballer's photo when ESPN has none (the owner, 2026-12-12: most of a line-up showed only numbers), from
/// TheSportsDB, asked by the player's name alone. Each name asked once and kept on the phone, its answer or that
/// there's none; two asked at a time, as its free use allows.
class PlayerPhotos {
  static final i = PlayerPhotos._();
  PlayerPhotos._();

  static const _key = 'player_photos';
  Map<String, String>? _kept;
  final Map<String, Future<String>> _asking = {};
  int _running = 0;
  final List<Completer<void>> _waiting = [];

  Future<Map<String, String>> _load() async {
    if (_kept != null) return _kept!;
    try {
      final raw = (await SharedPreferences.getInstance()).getString(_key);
      _kept = raw == null ? {} : Map<String, String>.from(jsonDecode(raw) as Map);
    } catch (_) {
      _kept = {};
    }
    return _kept!;
  }

  Timer? _saveSoon;
  void _save() {
    _saveSoon?.cancel();
    _saveSoon = Timer(const Duration(seconds: 2), () async {
      final m = _kept;
      if (m == null) return;
      while (m.length > 3000) {
        m.remove(m.keys.first);
      }
      await (await SharedPreferences.getInstance()).setString(_key, jsonEncode(m));
    });
  }

  /// The photo's address, '' when there's none.
  Future<String> of(String name) {
    final n = name.trim();
    if (n.isEmpty) return Future.value('');
    return _asking[n] ??= _ask(n);
  }

  Future<String> _ask(String n) async {
    final kept = await _load();
    if (kept.containsKey(n)) return kept[n]!;
    if (_running >= 2) {
      final c = Completer<void>();
      _waiting.add(c);
      await c.future;
    }
    _running++;
    var found = '';
    var answered = false;
    try {
      final r = await http
          .get(Uri.parse('https://www.thesportsdb.com/api/v1/json/123/searchplayers.php?p=${Uri.encodeQueryComponent(n)}'))
          .timeout(const Duration(seconds: 8));
      if (r.statusCode == 200) {
        answered = true;
        final j = jsonDecode(r.body);
        final l = j is Map && j['player'] is List ? j['player'] as List : const [];
        for (final p in l) {
          if (p is! Map || '${p['strSport'] ?? ''}' != 'Soccer') continue;
          for (final k in const ['strCutout', 'strThumb', 'strRender']) {
            final v = '${p[k] ?? ''}';
            if (v.startsWith('http')) {
              found = v;
              break;
            }
          }
          if (found.isNotEmpty) break;
        }
      }
    } catch (_) {
      // not kept: asked again next time
    } finally {
      _running--;
      if (_waiting.isNotEmpty) _waiting.removeAt(0).complete();
    }
    if (answered) {
      kept[n] = found;
      _save();
    }
    return found;
  }
}

/// A player's photo from [PlayerPhotos], [fallback] (the shirt number) until and unless one comes.
class PlayerPhoto extends StatelessWidget {
  final String name;
  final Widget fallback;
  const PlayerPhoto(this.name, this.fallback, {super.key});
  @override
  Widget build(BuildContext context) => FutureBuilder<String>(
        future: PlayerPhotos.i.of(name),
        builder: (c, s) {
          final u = s.data ?? '';
          if (u.isEmpty) return fallback;
          return netImage(u, fit: BoxFit.cover, alignment: Alignment.topCenter, errorBuilder: (_, __, ___) => fallback);
        },
      );
}
