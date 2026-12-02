import 'dart:convert';

import 'package:shared_preferences/shared_preferences.dart';

import 'addons.dart';
import 'store.dart';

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
    _eps[videoId] = [pos, dur];
    await _keep();
  }

  Future<void> mark(String videoId, bool watched) async {
    await load();
    _eps.remove(videoId);
    if (watched) _eps[videoId] = [1, 1];
    await _keep();
  }

  /// How far it went, 0 to 1 (null: never begun).
  double? of(String videoId) {
    final w = _eps[videoId];
    if (w == null || w[1] <= 0) return null;
    return (w[0] / w[1]).clamp(0.0, 1.0).toDouble();
  }

  bool done(String videoId) => (of(videoId) ?? 0) >= 0.92;

  /// Watched: finished here, or before the episode the series is at in Continue watching (watched on the TV or
  /// before this phone kept them: owner, 2026-12-01, Friends showed none marked).
  bool watched(String metaId, Episode e, List<Episode> all) {
    if (done(e.id)) return true;
    final at = Store.i.progress[metaId];
    if (at == null || e.season <= 0) return false;
    Episode? now;
    for (final x in all) {
      if (x.id == at.videoId) now = x;
    }
    if (now == null || now.season <= 0) return false;
    return e.season < now.season || (e.season == now.season && e.episode < now.episode);
  }
}
