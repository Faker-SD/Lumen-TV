/// The best wide picture of a title for a whole screen, the same on the phone, the PC and the TV (the owner,
/// 2027-01-02: an old show's was very small, drawn large).
library;

import 'dart:convert';

import 'package:flutter/widgets.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'collections.dart' show tmdbGet;
import 'prefs.dart';
import 'tmdb_more.dart' show tmdbNumber;

/// Wide enough to look sharp across a screen.
const wideEnough = 1920;

/// From TMDB's list of a title's backdrops: with no words on them, 16:9 or near, the best liked of those [wideEnough],
/// else the widest. Null when there's none.
({String path, int width})? bestWide(Object? backdrops) {
  ({String path, int width, double liked})? best;
  for (final b in backdrops is List ? backdrops : const []) {
    if (b is! Map || b['iso_639_1'] != null) continue;
    final path = b['file_path'], w = b['width'], h = b['height'];
    if (path is! String || !RegExp(r'^/[A-Za-z0-9._-]+$').hasMatch(path) || w is! num || h is! num || h <= 0) continue;
    final shape = w / h;
    if (shape < 1.6 || shape > 2.0) continue;
    // one or two votes say little
    final votes = (b['vote_count'] as num?)?.toDouble() ?? 0, mean = (b['vote_average'] as num?)?.toDouble() ?? 0;
    final x = (path: path, width: w.toInt(), liked: votes < 2 ? 0.0 : mean);
    final old = best;
    if (old == null) {
      best = x;
      continue;
    }
    final a = x.width >= wideEnough, o = old.width >= wideEnough;
    if (a != o ? a : (a ? x.liked > old.liked || (x.liked == old.liked && x.width > old.width) : x.width > old.width)) best = x;
  }
  return best == null ? null : (path: best.path, width: best.width);
}

/// Whether [background] is worth asking about: an older title's, or one that isn't TMDB's. A new one's is large already.
bool mayBeSmall(String background, String year) {
  final y = int.tryParse(RegExp(r'\d{4}').firstMatch(year)?.group(0) ?? '') ?? 0;
  return !background.contains('image.tmdb.org/') || (y > 0 && y < 2012);
}

typedef WideTitle = ({String id, String type});

final Map<String, String> _got = {};
final Map<String, Future<String>> _asking = {};

/// The first of [titles] with a picture wide enough, else the widest of theirs, '' when TMDB has none or there's no
/// key. Kept on the phone under [key].
Future<String> widePicture(String key, List<WideTitle> titles) => _asking[key] ??= _ask(key, titles).then((u) {
      _asking.remove(key);
      if (u.isNotEmpty) _got[key] = u;
      return u;
    });

Future<String> _ask(String key, List<WideTitle> titles) async {
  final p = await SharedPreferences.getInstance();
  final kept = p.getString('tmdbwide|$key') ?? '';
  if (kept.isNotEmpty || AppPrefs.i.tmdbKey.isEmpty) return kept;
  ({String path, int width})? best;
  for (final t in titles.take(4)) {
    try {
      final n = await tmdbNumber(t.id, t.type);
      if (n.isEmpty) continue;
      final r = await tmdbGet('/${t.type == 'series' ? 'tv' : 'movie'}/$n/images', {'include_image_language': 'null'});
      if (r.statusCode != 200) continue;
      final got = bestWide((jsonDecode(utf8.decode(r.bodyBytes)) as Map)['backdrops']);
      if (got != null && got.width > (best?.width ?? 0)) best = got;
    } catch (_) {}
    if ((best?.width ?? 0) >= wideEnough) break;
  }
  if (best == null) return '';
  final u = 'https://image.tmdb.org/t/p/w1280${best.path}';
  p.setString('tmdbwide|$key', u);
  return u;
}

/// A large picture by [build] with [own]'s address, then the larger one's once it's known, fading into it.
class WideArt extends StatefulWidget {
  final String id, type, year, own;

  /// Other titles whose picture would do as well, a saga's.
  final List<WideTitle> also;
  final Widget Function(String url) build;
  const WideArt({super.key, required this.id, required this.type, this.year = '', required this.own, this.also = const [], required this.build});
  @override
  State<WideArt> createState() => _WideArtState();
}

class _WideArtState extends State<WideArt> {
  // a saga's may be another title's: never that one's own page
  String get _key => '${widget.also.isEmpty ? '' : 'saga|'}${widget.type}|${widget.id}';
  late String url = _start();

  String _start() {
    final w = widget, now = _got[_key];
    if (now != null) return now;
    if (RegExp(r'^(tt|tmdb:)\d+$').hasMatch(w.id) && mayBeSmall(w.own, w.year)) {
      final k = _key;
      widePicture(k, [(id: w.id, type: w.type), ...w.also]).then((u) {
        if (mounted && u.isNotEmpty && k == _key) setState(() => url = u);
      });
    }
    return w.own;
  }

  @override
  void didUpdateWidget(WideArt old) {
    super.didUpdateWidget(old);
    if (old.id != widget.id || old.own != widget.own) url = _start();
  }

  @override
  Widget build(BuildContext context) => AnimatedSwitcher(
        duration: const Duration(milliseconds: 350),
        layoutBuilder: (now, old) => Stack(fit: StackFit.expand, children: [...old, if (now != null) now]),
        child: KeyedSubtree(key: ValueKey(url), child: widget.build(url)),
      );
}
