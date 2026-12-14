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
  static Future<List<Source>> fastest(List<Source> list, {int few = 3, Duration wait = const Duration(milliseconds: 1500)}) async {
    // only ones ready now: asking an uncached debrid one would start fetching it on his account
    final top = list.where((s) => !s.unplayable && s.cachedOn('')).take(few).toList();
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
}
