import 'dart:async';

import 'package:http/http.dart' as http;

import 'addons.dart' show Source;

/// Play quicker (the owner, 2026-12-14, from a page that starts at once): the best few sources are asked at the same
/// time and the first to answer plays; one that refuses goes to the end. What each answered is kept for this run
/// only (never saved, never logged: a link can hold a password), for the dots in Sources.
class SourceRace {
  /// true: answered; false: refused or never answered. In memory only, by the source's place in the list it came in.
  static final Map<Source, bool> checked = {};

  /// [list] with the quickest of its first [few] playable ones first. Waits at most [wait].
  /// [oneAddon]: only among the first one's add-on, so a quicker add-on below it in the list never takes its place.
  static Future<List<Source>> fastest(List<Source> list, {bool oneAddon = false, int few = 3, Duration wait = const Duration(milliseconds: 1500)}) async {
    // only ones ready now: asking an uncached debrid one would start fetching it on his account
    final lead = list.where((s) => !s.unplayable).firstOrNull?.addon;
    final top = list.where((s) => !s.unplayable && s.cachedOn('') && (!oneAddon || s.addon == lead)).take(few).toList();
    if (top.length < 2) return list;
    checked.clear(); // only the film being opened
    final won = Completer<Source?>();
    var left = top.length;
    Timer? grace;
    void pickBest() {
      if (won.isCompleted) return;
      grace?.cancel();
      Source? best;
      for (final s in top) {
        if (checked[s] == true) {
          best = s;
          break;
        }
      }
      won.complete(best);
    }

    final client = http.Client();
    for (final s in top) {
      () async {
        var ok = false;
        try {
          // one byte: enough to know it answers, and it warms the link for the player
          final r = http.Request('GET', Uri.parse(s.url))
            ..headers.addAll(s.headers)
            ..headers['Range'] = 'bytes=0-0'
            ..followRedirects = true
            ..maxRedirects = 6;
          final res = await client.send(r).timeout(wait);
          ok = res.statusCode < 400;
          res.stream.listen((_) {}, onError: (_) {}, cancelOnError: true).cancel();
        } catch (_) {
          ok = false; // the reason is never shown or kept: it can quote the link
        }
        checked[s] = ok;
        left--;
        // the first to answer starts a short grace, so a better one higher in the list that answers just after
        // still wins: the list's order is the owner's quality order
        if (ok && grace == null) grace = Timer(const Duration(milliseconds: 300), pickBest);
        if (left == 0) pickBest();
      }();
    }
    final w = await won.future.timeout(wait, onTimeout: () => null);
    // the others keep going a moment for the dots, then stop
    Timer(const Duration(seconds: 4), client.close);
    final out = List.of(list);
    // ones that refused: to the end
    for (final s in top) {
      if (checked[s] == false) {
        out
          ..remove(s)
          ..add(s);
      }
    }
    if (w != null) {
      out
        ..remove(w)
        ..insert(0, w);
    }
    return out;
  }

  /// The one Play will open asked for its first byte, so its link is worked out by then (the owner, 2026-12-28: the best
  /// quality took longer to open). Only one that's ready, never one the debrid service would have to fetch.
  static Future<void> wake(Source s) async {
    if (s.unplayable || !s.cachedOn('')) return;
    final client = http.Client();
    try {
      final r = http.Request('GET', Uri.parse(s.url))
        ..headers.addAll(s.headers)
        ..headers['Range'] = 'bytes=0-0'
        ..maxRedirects = 6;
      final res = await client.send(r).timeout(const Duration(seconds: 6));
      unawaited(res.stream.listen((_) {}, onError: (_) {}, cancelOnError: true).cancel());
    } catch (_) {
      // the player says it, when it's opened
    } finally {
      client.close();
    }
  }

  /// Found on the title's page before Play: by what it plays, the quickest and the ones that refused, and when.
  static final Map<String, (int, Source?, Set<Source>)> _early = {};
  static final Map<String, Future<void>> _going = {};

  /// Races [list] now, kept for Play (3 minutes).
  static Future<void> prepare(String videoId, List<Source> list, {bool oneAddon = false}) => _going[videoId] ??= () async {
        final out = await fastest(list, oneAddon: oneAddon);
        final won = out.isNotEmpty && checked[out.first] == true ? out.first : null;
        _early[videoId] = (DateTime.now().millisecondsSinceEpoch, won, {for (final e in checked.entries) if (!e.value) e.key});
        _going.remove(videoId);
      }();

  /// A race already going for it on the title's page: waited for (1.5 s at most) instead of a second one.
  static Future<void> waitFor(String videoId) async {
    final g = _going[videoId];
    if (g == null) return;
    try {
      await g.timeout(const Duration(milliseconds: 1500));
    } catch (_) {}
  }

  /// [list] put as found before, or null when nothing was found yet (or it's old).
  static List<Source>? readied(String videoId, List<Source> list) {
    final e = _early[videoId];
    if (e == null || DateTime.now().millisecondsSinceEpoch - e.$1 > 3 * 60000) return null;
    final out = [...list.where((s) => !e.$3.contains(s)), ...list.where(e.$3.contains)];
    final w = e.$2;
    if (w != null && out.remove(w)) out.insert(0, w);
    for (final s in e.$3) {
      checked[s] = false;
    }
    if (w != null) checked[w] = true;
    return out;
  }
}
