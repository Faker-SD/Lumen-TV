import 'dart:async';

import 'package:flutter/material.dart';

import 'collections.dart';

import 'addons.dart';
import 'details.dart';
import 'home.dart';
import 'prefs.dart';
import 'sports.dart';
import 'sports_brain.dart';
import 'store.dart';
import 'ui.dart';

/// Home: what's popular large and turning by itself, Continue watching, today's games, the top ten.
class HomeTab extends StatefulWidget {
  final VoidCallback openSettings, openSports;
  const HomeTab({super.key, required this.openSettings, required this.openSports});
  @override
  State<HomeTab> createState() => _HomeTabState();
}

class _HomeTabState extends State<HomeTab> {
  Future<List<Preview>>? movies, series;
  String forAddons = '';

  void _lists() {
    final key = Store.i.addons.map((a) => a.url).join('|');
    if (key == forAddons) return;
    forAddons = key;
    Future<List<Preview>>? first(String type) {
      for (final a in Store.i.addons) {
        for (final c in a.catalogs) {
          if (c.type == type) return catalog(a, c);
        }
      }
      return null;
    }

    movies = first('movie');
    series = first('series');
  }

  @override
  void initState() {
    super.initState();
    Sports.i.load();
  }

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: Listenable.merge([Store.i, Sports.i, AppPrefs.i, Collections.i]),
      builder: (context, _) {
        _lists();
        final going = Store.i.going;
        final off = AppPrefs.i.homeOff;
        // your teams' games first (today's and tomorrow's), then what's on now
        final mine = Sports.i.mine;
        final rank = {for (final e in Sports.i.ordered.asMap().entries) e.value.name: e.key};
        final liveNow = Sports.i.today.where((g) => g.live && !mine.contains(g)).toList()..sort((a, b) => (rank[a.league] ?? 999) - (rank[b.league] ?? 999));
        final games = [...mine, ...liveNow];
        final names = AppPrefs.i.homeNames;
        Widget gameRow(String title, List<Game> l) => Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              _heading(title, onMore: widget.openSports),
              SizedBox(
                height: 196,
                child: ListView.separated(
                  scrollDirection: Axis.horizontal,
                  padding: const EdgeInsets.symmetric(horizontal: 20),
                  itemCount: l.length > 20 ? 20 : l.length,
                  separatorBuilder: (_, __) => const SizedBox(width: 12),
                  itemBuilder: (c, k) => GameCard(l[k], () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => GamePage(l[k])))),
                ),
              ),
            ]);
        return Scaffold(
          backgroundColor: Ink2.bg,
          body: RefreshIndicator(
            onRefresh: () async {
              setState(() => forAddons = '');
              await Sports.i.load(force: true);
            },
            child: ListView(controller: tabScrolls[0], padding: EdgeInsets.zero, children: [
              Stack(children: [
                if (off.contains('featured')) SizedBox(height: MediaQuery.of(context).padding.top + 64) else _Carousel(movies, series),
                Positioned(
                  top: MediaQuery.of(context).padding.top + 8,
                  right: 14,
                  child: RoundIcon(Icons.settings_rounded, widget.openSettings, tip: 'Settings', dark: true),
                ),
              ]),
              // the rows in the owner's order (Settings → Home)
              for (final row in AppPrefs.i.homeOrder) ...switch (row) {
                'continue' => [
                  if (going.isNotEmpty && !off.contains('continue')) ...[
                _heading(names['continue'] ?? 'Continue watching'),
                SizedBox(
                  height: 230,
                  child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 16), children: [
                    for (final p in going)
                      PosterCard(
                        Preview({'id': p.metaId, 'type': p.type, 'name': p.name, 'poster': p.poster}),
                        sub: p.left,
                        done: p.done,
                        onTap: () => resumeTitle(context, p),
                        onHold: () => forgetTitle(context, p),
                      ),
                  ]),
                ),
              ],
                ],
                'mylist' => [
                  if (Store.i.library.isNotEmpty && !off.contains('mylist')) ...[
                _heading(names['mylist'] ?? 'My list'),
                SizedBox(
                  height: 230,
                  child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 16), children: [
                    for (final r in Store.i.library)
                      PosterCard(Preview(r), sub: '${r['releaseInfo'] ?? ''}', onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => DetailsPage(Preview(r))))),
                  ]),
                ),
              ],
                ],
                // your teams alone, live games alone, or both in one row (Settings → Home)
                'teams' => [if (mine.isNotEmpty && !off.contains('teams')) gameRow(names['teams'] ?? 'Your teams', mine)],
                'live' => [if (liveNow.isNotEmpty && !off.contains('live')) gameRow(names['live'] ?? 'Live now', liveNow)],
                'games' => [
                  if (games.isNotEmpty && !off.contains('games')) ...[
                _heading(names['games'] ?? (mine.isNotEmpty ? 'Your teams' : 'Live now'), onMore: widget.openSports),
                SizedBox(
                  height: 196,
                  child: ListView.separated(
                    scrollDirection: Axis.horizontal,
                    padding: const EdgeInsets.symmetric(horizontal: 20),
                    itemCount: games.length > 20 ? 20 : games.length,
                    separatorBuilder: (_, __) => const SizedBox(width: 12),
                    itemBuilder: (c, k) => GameCard(games[k], () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => GamePage(games[k])))),
                  ),
                ),
              ],
                ],
                'top_movies' => [
                  if (movies != null && !off.contains('top_movies')) _TopTen(names['top_movies'] ?? 'Top 10 movies', movies!),
                ],
                'top_series' => [
                  if (series != null && !off.contains('top_series')) _TopTen(names['top_series'] ?? 'Top 10 series', series!),
                ],
                // brought over from Movies (Settings → Home → Add a row from Movies)
                _ when row.startsWith('col:') && !off.contains(row) => [
                    if (firstOr(Collections.i.all, (c) => 'col:${c['id']}' == row) case final c?) CollectionRow(c),
                  ],
                _ when row.startsWith('cat:') && !off.contains(row) => [CatalogRowFor(row, key: ValueKey(row))],
                _ => const <Widget>[],
              },
              const SizedBox(height: 40),
            ]),
          ),
        );
      },
    );
  }
}

Widget _heading(String s, {VoidCallback? onMore}) => s.isEmpty ? const SizedBox(height: 16) : Padding(
      padding: const EdgeInsets.fromLTRB(20, 24, 12, 10),
      child: GestureDetector(
        onTap: onMore,
        child: Row(children: [
          Text(s, style: const TextStyle(fontSize: 21, fontWeight: FontWeight.w800)),
          if (onMore != null) const Icon(Icons.chevron_right_rounded, size: 26),
        ]),
      ),
    );

/// Popular movies and series in turn, large, moving on every seven seconds.
class _Carousel extends StatefulWidget {
  final Future<List<Preview>>? movies, series;
  const _Carousel(this.movies, this.series);
  @override
  State<_Carousel> createState() => _CarouselState();
}

class _CarouselState extends State<_Carousel> {
  final page = PageController();
  List<Preview> items = [];
  int at = 0;
  Timer? turn;
  Object? forLists;

  Future<void> _load() async {
    final m = await (widget.movies ?? Future.value(<Preview>[])), s = await (widget.series ?? Future.value(<Preview>[]));
    final out = <Preview>[];
    for (var k = 0; k < 6; k++) {
      if (k < m.length) out.add(m[k]);
      if (k < s.length) out.add(s[k]);
    }
    if (mounted) setState(() => items = out);
  }

  @override
  void initState() {
    super.initState();
    turn = Timer.periodic(const Duration(seconds: 7), (_) {
      if (items.length > 1 && page.hasClients) page.animateToPage((at + 1) % items.length, duration: const Duration(milliseconds: 600), curve: Curves.easeInOut);
    });
  }

  @override
  void dispose() {
    turn?.cancel();
    page.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final key = Object.hash(widget.movies, widget.series);
    if (key != forLists) {
      forLists = key;
      _load();
    }
    final h = MediaQuery.of(context).size.height * 0.62;
    if (items.isEmpty) return SizedBox(height: h, child: const Center(child: CircularProgressIndicator()));
    return SizedBox(
      height: h,
      child: Stack(children: [
        PageView.builder(
          controller: page,
          itemCount: items.length,
          onPageChanged: (i) => setState(() => at = i),
          itemBuilder: (c, i) => _Slide(items[i]),
        ),
        Positioned(
          left: 0,
          right: 0,
          bottom: 10,
          child: Row(mainAxisAlignment: MainAxisAlignment.center, children: [
            for (var i = 0; i < items.length; i++)
              AnimatedContainer(
                duration: const Duration(milliseconds: 250),
                margin: const EdgeInsets.symmetric(horizontal: 3),
                width: i == at ? 22 : 7,
                height: 7,
                decoration: BoxDecoration(color: i == at ? Colors.white : Colors.white38, borderRadius: BorderRadius.circular(4)),
              ),
          ]),
        ),
      ]),
    );
  }
}

class _Slide extends StatelessWidget {
  final Preview t;
  const _Slide(this.t);
  @override
  Widget build(BuildContext context) {
    final open = () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => DetailsPage(t)));
    final poster = MediaQuery.of(context).size.width < 700 && t.poster.isNotEmpty;
    return GestureDetector(
      onTap: open,
      child: Stack(fit: StackFit.expand, children: [
        Image.network(sharp(poster ? t.poster : t.backdrop), fit: BoxFit.cover, filterQuality: FilterQuality.high, errorBuilder: (_, __, ___) => Container(color: Ink2.card)),
        DecoratedBox(
          decoration: BoxDecoration(
            gradient: LinearGradient(begin: Alignment.bottomCenter, end: Alignment.topCenter, colors: [Ink2.bg, const Color(0xCC0B0B0D), const Color(0x000B0B0D)], stops: const [0, 0.35, 0.75]),
          ),
        ),
        Positioned(
          left: 22,
          right: 22,
          bottom: 30,
          child: Column(children: [
            if (t.logo.isNotEmpty)
              Image.network(t.logo, height: 80, errorBuilder: (_, __, ___) => _name(t))
            else
              _name(t),
            const SizedBox(height: 10),
            Text([t.year, ...t.genres.take(2), if (t.runtime.isNotEmpty) t.runtime].where((x) => x.isNotEmpty).join('  ·  '),
                textAlign: TextAlign.center, style: const TextStyle(color: Colors.white70, fontSize: 15)),
            const SizedBox(height: 8),
            Rating(t.rating),
            const SizedBox(height: 8),
            Text(t.description, maxLines: 2, overflow: TextOverflow.ellipsis, textAlign: TextAlign.center, style: const TextStyle(color: Colors.white70)),
            const SizedBox(height: 12),
            Row(mainAxisAlignment: MainAxisAlignment.center, children: [
              PillButton(Icons.play_arrow_rounded, 'Play', () => watch(context, t, t.id), primary: true),
              const SizedBox(width: 10),
              PillButton(Icons.info_outline_rounded, 'More info', open),
            ]),
          ]),
        ),
      ]),
    );
  }

  Widget _name(Preview t) => Text(t.name, textAlign: TextAlign.center, style: const TextStyle(fontSize: 32, fontWeight: FontWeight.w900));
}

/// The first ten, with their place large beside them.
class _TopTen extends StatelessWidget {
  final String title;
  final Future<List<Preview>> items;
  const _TopTen(this.title, this.items);
  @override
  Widget build(BuildContext context) => FutureBuilder<List<Preview>>(
        future: items,
        builder: (context, s) {
          final l = (s.data ?? []).take(10).toList();
          if (l.isEmpty) return const SizedBox.shrink();
          return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            _heading(title),
            SizedBox(
              height: 200,
              child: ListView.builder(
                scrollDirection: Axis.horizontal,
                padding: const EdgeInsets.symmetric(horizontal: 12),
                itemCount: l.length,
                itemBuilder: (c, k) => GestureDetector(
                  onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => DetailsPage(l[k]))),
                  child: SizedBox(
                    width: 170,
                    child: Stack(children: [
                      Positioned(
                        left: 0,
                        bottom: -14,
                        child: Text('${k + 1}',
                            style: TextStyle(
                                fontSize: 120,
                                fontWeight: FontWeight.w900,
                                height: 1,
                                foreground: Paint()
                                  ..style = PaintingStyle.stroke
                                  ..strokeWidth = 3
                                  ..color = Colors.white54)),
                      ),
                      Positioned(right: 4, top: 0, child: Pic(l[k].poster, width: 118, height: 177)),
                      if (l[k].rating.isNotEmpty)
                        Positioned(
                          right: 10,
                          top: 6,
                          child: Container(
                            padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2),
                            decoration: BoxDecoration(color: Colors.black54, borderRadius: BorderRadius.circular(8)),
                            child: Text('★ ${l[k].rating}', style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 12)),
                          ),
                        ),
                    ]),
                  ),
                ),
              ),
            ),
          ]);
        },
      );
}
