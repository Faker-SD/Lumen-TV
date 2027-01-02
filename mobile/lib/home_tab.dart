import 'dart:async';

import 'package:flutter/material.dart';

import 'collections.dart';

import 'addons.dart';
import 'details.dart';
import 'home.dart';
import 'home_cine.dart' show AutoTurn;
import 'home_hub.dart';
import 'game_row_look.dart';
import 'looks.dart';
import 'prefs.dart';
import 'sports.dart';
import 'sports_brain.dart';
import 'store.dart';
import 'ui.dart';
import 'net_image.dart';
import 'zoom_route.dart';
import 'tab_seen.dart';
import 'wide_pick.dart';

/// Home: what's popular large and turning by itself, Continue watching, today's games, the top ten.
class HomeTab extends StatefulWidget {
  final VoidCallback openSettings, openSports;
  /// Opens a tab by its number (1 Sports, 2 Live TV, 3 Movies), for the Hub's shortcuts.
  final void Function(int) openTab;
  const HomeTab({super.key, required this.openSettings, required this.openSports, required this.openTab});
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
    return SeenBuilder(
      listenable: Listenable.merge([Store.i, Sports.i, AppPrefs.i, Collections.i, Looks.i]),
      builder: (context, _) {
        _lists();
        final going = Store.i.going;
        final off = AppPrefs.i.homeOff;
        // your teams' games first (today's and tomorrow's), then what's on now
        final mine = Sports.i.mine;
        final rank = {for (final e in Sports.i.ordered.asMap().entries) e.value.name: e.key};
        final liveNow = Sports.i.today.where((g) => g.live && !mine.contains(g)).toList()..sort((a, b) => (rank[a.league] ?? 999) - (rank[b.league] ?? 999));
        final games = [...mine, ...liveNow];
        // every game of the day: live first, then the next to start, then the finished, the big leagues first in each
        int stateRank(Game g) => g.live ? 0 : g.state == 'pre' ? 1 : 2;
        final today = Sports.i.today.where((g) => g.homeId.isNotEmpty).toList()
          ..sort((a, b) => stateRank(a) != stateRank(b)
              ? stateRank(a) - stateRank(b)
              : (rank[a.league] ?? 999) != (rank[b.league] ?? 999)
                  ? (rank[a.league] ?? 999) - (rank[b.league] ?? 999)
                  : a.startMs - b.startMs);
        final names = AppPrefs.i.homeNames;
        Widget gameRow(String title, List<Game> l, {int max = 20}) => Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              _heading(title, onMore: widget.openSports),
              SizedBox(
                // the dark cards are shorter: no gap above and below them (the owner, 2026-12-13)
                height: rowLook ? 128 : 196,
                child: ListView.separated(
                  scrollDirection: Axis.horizontal,
                  padding: const EdgeInsets.symmetric(horizontal: 20),
                  itemCount: l.length > max ? max : l.length,
                  separatorBuilder: (_, __) => const SizedBox(width: 12),
                  itemBuilder: (c, k) {
                    void open() => Navigator.of(context).push(MaterialPageRoute(builder: (_) => GamePage(l[k])));
                    final g = l[k];
                    return rowLook && g.home.isNotEmpty && g.away.isNotEmpty ? Center(child: DarkGameCard(g, scale: 0.95, width: 310, onTap: open)) : GameCard(g, open);
                  },
                ),
              ),
            ]);
        List<Widget> rowOf(String row) => switch (row) {
                'continue' => [
                  if (going.isNotEmpty && !off.contains('continue')) ...[
                _heading(names['continue'] ?? 'Continue watching'),
                SizedBox(
                  height: Looks.i.cwRowH,
                  child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 15), children: [
                    for (final p in going) continueCard(context, p, () => resumeTitle(context, p)),
                  ]),
                ),
              ],
                ],
                'mylist' => [
                  if (Store.i.library.isNotEmpty && !off.contains('mylist')) ...[
                _heading(names['mylist'] ?? 'My list'),
                SizedBox(
                  height: Looks.i.rowH,
                  child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 16), children: [
                    for (final r in Store.i.library)
                      PosterCard(Preview(r), sub: '${r['releaseInfo'] ?? ''}', onTap: () => Navigator.of(context).push(ZoomRoute(builder: (_) => DetailsPage(Preview(r))))),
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
                'sports_today' => [if (today.isNotEmpty && !off.contains('sports_today')) gameRow(names['sports_today'] ?? 'Sports · Today', today, max: 999)],
                'top_movies' => [
                  if (movies != null && !off.contains('top_movies')) _TopTen(names['top_movies'] ?? 'Top 10 movies', movies!),
                ],
                'top_series' => [
                  if (series != null && !off.contains('top_series')) _TopTen(names['top_series'] ?? 'Top 10 series', series!),
                ],
                // brought over from Movies (Settings → Home → Add a row from Movies)
                'countries' => [if (!off.contains('countries')) ...HomeHub.countriesRow(widget.openTab, names['countries'])],
                'trending' => [if (!off.contains('trending') && AppPrefs.i.showMovies) ...HomeHub.trendingRow(movies, widget.openTab, names['trending'])],
                _ when row.startsWith('col:') && !off.contains(row) => [
                    if (firstOr(Collections.i.all, (c) => 'col:${c['id']}' == row) case final c?) CollectionRow(c, name: names[row]),
                  ],
                _ when row.startsWith('cat:') && !off.contains(row) => [CatalogRowFor(row, key: ValueKey('$row ${names[row]}'), name: names[row])],
                _ => const <Widget>[],
              };
        // the Hub look follows the same rows, in the same order, on or off (the owner, 2026-12-13: rows set in
        // Settings → Home never showed on it)
        if (const ['hub', 'cine', 'stadium', 'mix'].contains(AppPrefs.i.homeLook)) {
          return HomeHub(movies: movies, series: series, going: going, today: today, openSettings: widget.openSettings, openTab: widget.openTab, rowOf: rowOf);
        }
        return Scaffold(
          backgroundColor: Ink2.page,
          body: RefreshIndicator(
            onRefresh: () async {
              setState(() => forAddons = '');
              await Sports.i.load(force: true);
            },
            child: ListView(controller: tabScrolls[0], padding: EdgeInsets.zero, children: [
              Stack(children: [
                if (off.contains('featured')) SizedBox(height: MediaQuery.of(context).padding.top + 64) else HomeCarousel(movies, series, compact: true),
              ]),
              // the rows in the owner's order (Settings → Home)
              for (final row in AppPrefs.i.homeOrder) ...rowOf(row),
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
          Text(s, style: const TextStyle(fontSize: 21, fontWeight: FontWeight.w700)),
          if (onMore != null) const Icon(Icons.chevron_right_rounded, size: 26),
        ]),
      ),
    );

/// Popular movies and series in turn, large, moving on every seven seconds.
class HomeCarousel extends StatefulWidget {
  final Future<List<Preview>>? movies, series;
  /// Home's: about half as tall, the wide picture, the title, a line and the keys (the owner, 2026-12-08: Home's
  /// spotlight looked like Movies'). Movies keeps the tall one.
  final bool compact;
  const HomeCarousel(this.movies, this.series, {this.compact = false});
  @override
  State<HomeCarousel> createState() => _HomeCarouselState();
}

class _HomeCarouselState extends State<HomeCarousel> {
  final page = PageController();
  List<Preview> items = [];
  int at = 0;
  late final AutoTurn turner;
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
    turner = AutoTurn(page, () => items.length, every: const Duration(seconds: 7));
  }

  @override
  void dispose() {
    turner.dispose();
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
    final h = MediaQuery.of(context).size.height * (widget.compact ? 0.36 : 0.62);
    if (items.isEmpty) return SizedBox(height: h, child: const Center(child: CircularProgressIndicator()));
    return SizedBox(
      height: h,
      child: Stack(children: [
        NotificationListener<ScrollNotification>(
          onNotification: turner.onScroll,
          child: PageView.builder(
            controller: page,
            onPageChanged: (i) => setState(() => at = i % items.length),
            itemBuilder: (c, i) => HomeCarouselSlide(items[i % items.length], compact: widget.compact),
          ),
        ),
        Positioned(
          left: 0,
          right: 0,
          bottom: widget.compact ? 4 : 10,
          child: Row(mainAxisAlignment: MainAxisAlignment.center, children: [
            for (var i = 0; i < items.length; i++)
              AnimatedContainer(
                duration: const Duration(milliseconds: 250),
                margin: const EdgeInsets.symmetric(horizontal: 3),
                width: i == at ? 22 : 7,
                height: 7,
                decoration: BoxDecoration(color: i == at ? Ink2.accent : Colors.white38, borderRadius: BorderRadius.circular(4)),
              ),
          ]),
        ),
      ]),
    );
  }
}

/// One title of the tall spotlight (Home's now, with games between: home_cine.dart).
class HomeCarouselSlide extends StatelessWidget {
  final Preview t;
  final bool compact;
  const HomeCarouselSlide(this.t, {super.key, this.compact = false});
  @override
  Widget build(BuildContext context) {
    final open = () => Navigator.of(context).push(ZoomRoute(builder: (_) => DetailsPage(t)));
    if (compact) return _small(context, open);
    final poster = MediaQuery.of(context).size.width < 700 && t.poster.isNotEmpty;
    return GestureDetector(
      onTap: open,
      child: Stack(fit: StackFit.expand, children: [
        poster ? netImage(sharp(t.poster), fit: BoxFit.cover, filterQuality: FilterQuality.high, errorBuilder: (_, __, ___) => Container(color: Ink2.card)) : WideArt(id: t.id, type: t.type, year: t.year, own: sharp(t.backdrop), build: (u) => netImage(u, fit: BoxFit.cover, filterQuality: FilterQuality.high, errorBuilder: (_, __, ___) => Container(color: Ink2.card))),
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
              netImage(t.logo, height: 80, errorBuilder: (_, __, ___) => _name(t))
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

  /// Home's short one: the wide picture (a poster cut this short only shows a face), the title, year and genres
  /// with the rating, Play and More info.
  Widget _small(BuildContext context, VoidCallback open) {
    final pic = t.backdrop.isNotEmpty ? t.backdrop : t.poster;
    return GestureDetector(
      onTap: open,
      child: Stack(fit: StackFit.expand, children: [
        WideArt(id: t.id, type: t.type, year: t.year, own: sharp(pic), build: (u) => netImage(u, fit: BoxFit.cover, filterQuality: FilterQuality.high, errorBuilder: (_, __, ___) => Container(color: Ink2.card))),
        DecoratedBox(
          decoration: BoxDecoration(
            gradient: LinearGradient(begin: Alignment.bottomCenter, end: Alignment.topCenter, colors: [Ink2.bg, const Color(0xB30B0B0D), const Color(0x000B0B0D)], stops: const [0, 0.45, 0.85]),
          ),
        ),
        Positioned(
          left: 20,
          right: 20,
          bottom: 18,
          child: Column(children: [
            if (t.logo.isNotEmpty)
              netImage(t.logo, height: 46, errorBuilder: (_, __, ___) => _name(t, size: 24))
            else
              _name(t, size: 24),
            const SizedBox(height: 6),
            Row(mainAxisAlignment: MainAxisAlignment.center, children: [
              Flexible(
                child: Text([t.year, ...t.genres.take(2)].where((x) => x.isNotEmpty).join('  ·  '),
                    maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Colors.white70, fontSize: 13)),
              ),
              if (t.rating.isNotEmpty) ...[const SizedBox(width: 10), Rating(t.rating)],
            ]),
            const SizedBox(height: 10),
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

  Widget _name(Preview t, {double size = 32}) => Text(t.name, maxLines: 2, overflow: TextOverflow.ellipsis, textAlign: TextAlign.center, style: TextStyle(fontSize: size, fontWeight: FontWeight.w800));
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
                  onTap: () => Navigator.of(context).push(ZoomRoute(builder: (_) => DetailsPage(l[k]))),
                  child: SizedBox(
                    width: 170,
                    child: Stack(children: [
                      Positioned(
                        left: 0,
                        bottom: -14,
                        child: Text('${k + 1}',
                            style: TextStyle(
                                fontSize: 120,
                                fontWeight: FontWeight.w800,
                                height: 1,
                                foreground: Paint()
                                  ..style = PaintingStyle.stroke
                                  ..strokeWidth = 3
                                  ..color = Colors.white54)),
                      ),
                      Positioned(right: 4, top: 0, child: Pic(l[k].poster, width: 118, height: 177)),
                      if (l[k].rating.isNotEmpty && Looks.i.stars)
                        Positioned(
                          right: 10,
                          top: 6,
                          child: Container(
                            padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2),
                            decoration: BoxDecoration(color: Colors.black54, borderRadius: BorderRadius.circular(8)),
                            child: Text('★ ${l[k].rating}', style: const TextStyle(fontWeight: FontWeight.w600, fontSize: 12)),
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
