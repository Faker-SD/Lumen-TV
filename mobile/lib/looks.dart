import 'package:flutter/material.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'ui.dart';
import 'look_preview.dart';

/// How the app looks (Settings → The app → Appearance, and Movies → Layout), as Nuvio offers it:
/// pure black, the glass bar, poster corners, what a film's page shows, recent searches.
class Looks extends ChangeNotifier {
  Looks._();
  static final Looks i = Looks._();

  bool pureBlack = false, glass = true;
  /// Poster corners: 4 square, 10 rounded, 18 round.
  double corners = 10;
  bool showTrailers = true, showCast = true, showLike = true, recent = true;
  List<String> searches = [];
  /// As on the TV (owner, 2026-12-01): the rows' poster size and Continue watching's own (0 small, 1 medium,
  /// 2 large), Continue watching wide or as posters, the name under each poster.
  int posterSize = 1, cwSize = 1;
  bool cwWide = true, names = true;

  /// The ★ rating on each poster's corner: the catalog's score, from IMDb or TMDB (owner, 2026-12-03: can be off).
  bool stars = true;

  double get posterW => const [100.0, 120.0, 145.0][posterSize.clamp(0, 2)];
  double get posterH => posterW * 1.5;
  /// A row of posters' height: the poster, and its name and line under it when shown.
  double get rowH => posterH + (names ? 50 : 14);
  double get cwPosterW => const [100.0, 120.0, 145.0][cwSize.clamp(0, 2)];
  double get cwW => const [210.0, 270.0, 320.0][cwSize.clamp(0, 2)];
  double get cwRowH => cwWide ? cwW * 9 / 16 : cwPosterW * 1.5 + (names ? 50 : 14);

  Future<void> load() async {
    final p = await SharedPreferences.getInstance();
    pureBlack = p.getBool('look_black') ?? false;
    glass = p.getBool('look_glass') ?? true;
    corners = (p.getInt('look_corners') ?? 10).toDouble();
    showTrailers = p.getBool('look_trailers') ?? true;
    showCast = p.getBool('look_cast') ?? true;
    showLike = p.getBool('look_like') ?? true;
    recent = p.getBool('look_recent') ?? true;
    posterSize = p.getInt('look_poster') ?? 1;
    cwSize = p.getInt('look_cw_size') ?? posterSize;
    cwWide = p.getBool('look_cw_wide') ?? true;
    names = p.getBool('look_names') ?? true;
    stars = p.getBool('look_stars') ?? true;
    searches = p.getStringList('recent_searches') ?? [];
    Ink2.bg = pureBlack ? const Color(0xFF000000) : const Color(0xFF0B0B0D);
    notifyListeners();
  }

  Future<void> put(String key, Object v) async {
    final p = await SharedPreferences.getInstance();
    if (v is bool) await p.setBool(key, v);
    if (v is int) await p.setInt(key, v);
    await load();
  }

  Future<void> searched(String q) async {
    if (!recent || q.trim().length < 2) return;
    searches = [q.trim(), ...searches.where((x) => x.toLowerCase() != q.trim().toLowerCase())].take(10).toList();
    (await SharedPreferences.getInstance()).setStringList('recent_searches', searches);
    notifyListeners();
  }

  Future<void> forgetSearches() async {
    searches = [];
    (await SharedPreferences.getInstance()).remove('recent_searches');
    notifyListeners();
  }
}

const _gold = Color(0xFFFF6A3D);

/// Settings → The app → Appearance and layout.
class LooksPage extends StatelessWidget {
  const LooksPage({super.key});

  Widget _head(String s) => Padding(padding: const EdgeInsets.fromLTRB(8, 22, 8, 8), child: Text(s.toUpperCase(), style: const TextStyle(color: Ink2.soft, fontSize: 12, fontWeight: FontWeight.w800, letterSpacing: 1.2)));
  Widget _card(List<Widget> rows) => Container(decoration: BoxDecoration(color: const Color(0xFF17191F), borderRadius: BorderRadius.circular(18)), child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: rows));
  Widget _choice(String t, String sub, List<String> opts, int at, void Function(int) f) => Padding(
        padding: const EdgeInsets.fromLTRB(16, 14, 16, 10),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text(t, style: const TextStyle(fontSize: 16)),
          Text(sub, style: const TextStyle(color: Ink2.faint)),
          const SizedBox(height: 8),
          Wrap(spacing: 8, children: [for (var k = 0; k < opts.length; k++) ChoiceChip(label: Text(opts[k]), selected: at == k, onSelected: (_) => f(k))]),
        ]),
      );
  Widget _sw(String t, String sub, bool on, void Function(bool) f) => SwitchListTile(title: Text(t), subtitle: Text(sub, style: const TextStyle(color: Ink2.faint)), value: on, activeColor: _gold, onChanged: f);

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: Looks.i,
        builder: (context, _) {
          final s = Looks.i;
          return Scaffold(
            backgroundColor: Ink2.bg,
            appBar: AppBar(backgroundColor: Ink2.bg, title: const Text('Appearance and layout')),
            body: ListView(padding: const EdgeInsets.fromLTRB(16, 0, 16, 60), children: [
              _head('Display'),
              _card([
                _sw('Pure black', 'Black backgrounds, for OLED screens', s.pureBlack, (v) => s.put('look_black', v)),
                _sw('Glass bar', 'The bottom bar frosted over what\'s behind; off: solid', s.glass, (v) => s.put('look_glass', v)),
              ]),
              _head('Posters and rows'),
              // as they'll be, at their real size, changing as they're set (the owner, 2026-12-13)
              const PostersLive(),
              const SizedBox(height: 10),
              _card([
                Padding(
                  padding: const EdgeInsets.all(16),
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    const Text('Corners', style: TextStyle(fontSize: 16)),
                    const SizedBox(height: 8),
                    Wrap(spacing: 8, children: [
                      for (final e in const {4: 'Square', 10: 'Rounded', 18: 'Round'}.entries)
                        ChoiceChip(label: Text(e.value), selected: s.corners.round() == e.key, onSelected: (_) => s.put('look_corners', e.key)),
                    ]),
                  ]),
                ),
              ]),
              const SizedBox(height: 10),
              _card([
                _choice('Poster size', 'The rows of posters', const ['Small', 'Medium', 'Large'], s.posterSize, (k) => s.put('look_poster', k)),
                _choice('Continue watching size', 'Its own size, apart from the rows', const ['Small', 'Medium', 'Large'], s.cwSize, (k) => s.put('look_cw_size', k)),
                _sw('Continue watching wide', 'The episode\'s picture, time left and a line; off: posters', s.cwWide, (v) => s.put('look_cw_wide', v)),
                _sw('Names under posters', 'The title and its year under each one', s.names, (v) => s.put('look_names', v)),
                _sw('Ratings on posters', 'The ★ score on each poster\'s corner, from IMDb or TMDB', s.stars, (v) => s.put('look_stars', v)),
              ]),
              _head('A film\'s page'),
              _card([
                _sw('Trailers & videos', 'The row of trailers', s.showTrailers, (v) => s.put('look_trailers', v)),
                _sw('Cast', 'The actors with their pictures', s.showCast, (v) => s.put('look_cast', v)),
                _sw('You might like', 'Related titles at the end', s.showLike, (v) => s.put('look_like', v)),
              ]),
              _head('Search'),
              _card([
                _sw('Recent searches', 'Kept, and shown when the search opens', s.recent, (v) => s.put('look_recent', v)),
                if (s.searches.isNotEmpty) ListTile(title: const Text('Forget the recent searches'), trailing: const Icon(Icons.delete_outline_rounded), onTap: s.forgetSearches),
              ]),
            ]),
          );
        },
      );
}
