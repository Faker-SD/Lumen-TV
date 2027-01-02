import 'dart:convert';

import 'package:shared_preferences/shared_preferences.dart';

import 'addons.dart';

/// Each episode's place (how far, how long) on this phone, for the ✓ and the line under it in Episodes
/// (as the TV marks them). Kept here only.
class Seen {
  Seen._();
  static final Seen i = Seen._();

  Map<String, List<int>> _eps = {};
  bool _read = false;

  Future<void> load() async {
    if (_read) return;
    _read = true;
    try {
      final raw = (await SharedPreferences.getInstance()).getString('seen_eps');
      if (raw != null) {
        _eps = (jsonDecode(raw) as Map).map((k, v) => MapEntry('$k', [for (final x in v as List) (x as num).toInt()]));
      }
    } catch (_) {}
  }

  /// Read again from the phone (signed out: nothing).
  Future<void> reread() async {
    _eps = {};
    _read = false;
    await load();
  }

  Future<void> _keep() async {
    // the newest 4000
    if (_eps.length > 4000) _eps = Map.fromEntries(_eps.entries.skip(_eps.length - 4000));
    (await SharedPreferences.getInstance()).setString('seen_eps', jsonEncode(_eps));
  }

  /// Where [videoId] is now: pos and length in ms.
  Future<void> note(String videoId, int pos, int dur) async {
    if (videoId.isEmpty || dur <= 0) return;
    await load();
    _eps.remove(videoId);
    _eps[videoId] = [pos, dur, DateTime.now().millisecondsSinceEpoch];
    await _keep();
  }

  Future<void> mark(String videoId, bool watched) async {
    await load();
    _eps.remove(videoId);
    if (watched) _eps[videoId] = [1, 1, DateTime.now().millisecondsSinceEpoch];
    await _keep();
  }

  /// Several at once: a season seen by hand. What was already as asked keeps its day.
  Future<void> markAll(List<String> ids, bool watched) async {
    await load();
    final now = DateTime.now().millisecondsSinceEpoch;
    for (final (n, id) in ids.indexed) {
      if (done(id) == watched) continue;
      _eps.remove(id);
      if (watched) _eps[id] = [1, 1, now - ids.length + n];
    }
    await _keep();
  }

  /// How far it went, 0 to 1 (null: never begun).
  double? of(String videoId) {
    final w = _eps[videoId];
    if (w == null || w[1] <= 0) return null;
    return (w[0] / w[1]).clamp(0.0, 1.0).toDouble();
  }

  /// Every title with something finished: its kind and when that was last. Only ids an add-on can say the name of: a
  /// live event or a channel played isn't a film that was watched.
  Map<String, (String, int)> titles() {
    final out = <String, (String, int)>{};
    final film = RegExp(r'^(tt\d+|tmdb:\d+)$');
    for (final e in _eps.entries) {
      if (!done(e.key)) continue;
      final (id, kind) = titleOf(e.key);
      if (id.startsWith('iptv:') || (kind == 'movie' && !film.hasMatch(id))) continue;
      final at = e.value.length > 2 ? e.value[2] : 0;
      if (out[id] == null || out[id]!.$2 < at) out[id] = (kind, at);
    }
    return out;
  }

  /// Every film and episode finished.
  Iterable<String> get allDone => _eps.keys.where(done);

  bool done(String videoId) => (of(videoId) ?? 0) >= 0.92;

  /// Watched: only an episode really finished (the owner, 2026-12-03: the ones before the episode he is on were
  /// marked as seen too, and he hadn't seen them). [metaId] and [all] are kept for the callers.
  bool watched(String metaId, Episode e, List<Episode> all) => done(e.id);

  /// The account's row "seen" put here and this phone's added (the owner, 2026-12-22: watched on the TV, nothing
  /// watched elsewhere): {"v": {video id: [title id, "movie" or "series", when]}}, shared with the TV and the PC.
  /// The row to send, or null when the account has them all.
  Future<Map<String, dynamic>?> share(Object? remote) async {
    await load();
    final theirs = <String, List>{};
    if (remote is Map && remote['v'] is Map) {
      for (final e in (remote['v'] as Map).entries) {
        if (e.value is List && (e.value as List).length >= 3) theirs['${e.key}'] = e.value as List;
      }
    }
    var changed = false;
    for (final e in theirs.entries) {
      if (done(e.key)) continue;
      _eps.remove(e.key);
      _eps[e.key] = [1, 1, (e.value[2] as num?)?.toInt() ?? 0];
      changed = true;
    }
    if (changed) await _keep();
    final all = <String, dynamic>{...theirs};
    var more = false;
    for (final e in _eps.entries) {
      if (all.containsKey(e.key) || !done(e.key)) continue;
      final (title, kind) = titleOf(e.key);
      all[e.key] = [title, kind, e.value.length > 2 ? e.value[2] : 0];
      more = true;
    }
    return more ? {'v': all} : null;
  }

  /// An episode's title and kind from its id ("tt0108778:6:8" is tt0108778's, a series'); a film's is its own.
  static (String, String) titleOf(String id) {
    final p = id.split(':');
    final n = p.length;
    final num = RegExp(r'^\d+$');
    if (n >= 3 && num.hasMatch(p[n - 1]) && num.hasMatch(p[n - 2])) return (p.sublist(0, n - 2).join(':'), 'series');
    return (id, 'movie');
  }
}
