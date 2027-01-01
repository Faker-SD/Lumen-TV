import 'dart:async';

import 'package:flutter/material.dart';

import 'addons.dart';
import 'details.dart';
import 'home_tab.dart' show HomeCarouselSlide;
import 'net_image.dart';
import 'profiles.dart';
import 'sports.dart' show TeamBadge;
import 'sports_board.dart' show teamColor;
import 'sports_board_look.dart' show clockOf, timeOf;
import 'sports_brain.dart';
import 'shelf_data.dart';
import 'store.dart';
import 'tmdb_more.dart';
import 'ui.dart';
import 'zoom_route.dart';

/// Home's "Cine" look (the owner chose it, 2026-12-18, option A of four): a film large at the top, almost the whole
/// screen, its clean picture with its logo, kind, genres, year and runtime, Watch now and My list, turning by itself;
/// "Lumen" and the profile over it. The rows under it are the Hub's (Continue watching, Live now, Trending, Top 10…).
class CineHero extends StatefulWidget {
  final Future<List<Preview>>? movies;

  /// The word at its top left, and the profile at its right (Movies has its Customize key there instead).
  final String title;
  final bool profile;
  const CineHero({required this.movies, this.title = 'Lumen', this.profile = true, super.key});
  @override
  State<CineHero> createState() => _CineHeroState();
}

class _CineHeroState extends State<CineHero> {
  final page = PageController();
  late final AutoTurn turner;
  int at = 0;
  int count = 0;

  @override
  void initState() {
    super.initState();
    // on by itself every 8 seconds from the last move, not while the finger is on it
    turner = AutoTurn(page, () => count);
  }

  @override
  void dispose() {
    turner.dispose();
    page.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final h = (MediaQuery.sizeOf(context).height * 0.66).clamp(460.0, 720.0);
    final top = MediaQuery.paddingOf(context).top;
    return FutureBuilder<List<Preview>>(
      future: widget.movies,
      builder: (context, s) {
        final films = (s.data ?? const <Preview>[]).where((p) => p.id.isNotEmpty).take(10).toList();
        count = films.length;
        return SizedBox(
          height: h,
          child: Stack(children: [
            if (films.isEmpty)
              const Positioned.fill(child: ColoredBox(color: Color(0xFF15161C)))
            else
              NotificationListener<ScrollNotification>(
                onNotification: turner.onScroll,
                child: PageView.builder(
                controller: page,
                // no end: past the last comes the first again (the owner, 2026-12-18)
                onPageChanged: (k) => setState(() => at = k % films.length),
                itemBuilder: (c, k) => FilmBig(films[k % films.length]),
              )),
            // Lumen and the profile, over the picture
            Positioned(
              top: top + 8,
              left: 20,
              right: 20,
              child: Row(children: [
                Text(widget.title, style: const TextStyle(fontSize: 22, fontWeight: FontWeight.w700, letterSpacing: -0.5, shadows: [Shadow(blurRadius: 12, color: Colors.black54)])),
                const Spacer(),
                if (widget.profile) GestureDetector(onTap: () => showProfiles(context), child: ProfileFace(Profiles.i.me, size: 38)),
              ]),
            ),
            // which one of how many
            if (films.length > 1)
              Positioned(
                left: 0,
                right: 0,
                bottom: 8,
                child: Row(mainAxisAlignment: MainAxisAlignment.center, children: [
                  for (var k = 0; k < films.length; k++)
                    AnimatedContainer(
                      duration: const Duration(milliseconds: 250),
                      margin: const EdgeInsets.symmetric(horizontal: 3),
                      width: k == at ? 18 : 6,
                      height: 4,
                      decoration: BoxDecoration(color: Colors.white.withValues(alpha: k == at ? 1 : 0.35), borderRadius: BorderRadius.circular(2)),
                    ),
                ]),
              ),
          ]),
        );
      },
    );
  }
}

/// A film the spotlight's whole height: Movies' own, and the Mix look's.
class FilmBig extends StatefulWidget {
  final Preview p;
  const FilmBig(this.p, {super.key});
  @override
  State<FilmBig> createState() => _FilmBigState();
}

class _FilmBigState extends State<FilmBig> {
  String pic = '', logo = '';
  bool shown = false;

  @override
  void initState() {
    super.initState();
    final p = widget.p;
    // its clean picture (TMDB's poster with no words, else its still) and its logo, as a film's own page has them
    Ready.pictureFor(p).then((u) {
      if (mounted) setState(() => pic = u);
    });
    tmdbMore(p.id, p.type, name: p.name, year: p.year).then((m) {
      if (mounted) setState(() => logo = (m?.logo ?? '').isNotEmpty ? m!.logo : p.logo);
    });
  }

  @override
  Widget build(BuildContext context) {
    final p = widget.p;
    final src = pic.isNotEmpty ? pic : (p.backdrop.isNotEmpty ? hiRes(p.backdrop, across: true) : hiRes(p.poster));
    final facts = [
      p.type == 'series' ? 'Series' : 'Movie',
      ...p.genres.take(2),
      if (p.year.isNotEmpty) p.year,
    ].join(' · ');
    return GestureDetector(
      onTap: () => Navigator.of(context).push(ZoomRoute(builder: (_) => DetailsPage(p))),
      child: Stack(fit: StackFit.expand, children: [
        const ColoredBox(color: Color(0xFF15161C)),
        if (src.isNotEmpty)
          netImage(src,
              key: ValueKey(src),
              fit: BoxFit.cover,
              alignment: Alignment.topCenter,
              errorBuilder: (_, __, ___) => const SizedBox.shrink(),
              frameBuilder: (c, w, frame, sync) => sync ? w : AnimatedOpacity(opacity: frame == null ? 0 : 1, duration: const Duration(milliseconds: 300), child: w)),
        // dark at the top for Lumen and the profile, and at the foot for the words
        const DecoratedBox(
          decoration: BoxDecoration(
            gradient: LinearGradient(
              begin: Alignment.topCenter,
              end: Alignment.bottomCenter,
              stops: [0, 0.18, 0.5, 1],
              colors: [Color(0x99000000), Color(0x00000000), Color(0x00000000), Color(0xFF0B0B0F)],
            ),
          ),
        ),
        Positioned(
          left: 24,
          right: 24,
          bottom: 30,
          child: Column(mainAxisSize: MainAxisSize.min, children: [
            SizedBox(
              height: 92,
              child: logo.startsWith('http')
                  ? netImage(logo, fit: BoxFit.contain, errorBuilder: (_, __, ___) => _name(p))
                  : _name(p),
            ),
            const SizedBox(height: 12),
            Text(facts, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 13.5, color: Colors.white70, fontWeight: FontWeight.w600)),
            const SizedBox(height: 14),
            ListenableBuilder(
              listenable: Store.i,
              builder: (context, _) {
                final kept = Store.i.kept(p.id);
                return Row(mainAxisSize: MainAxisSize.min, children: [
                  FilledButton.icon(
                    style: FilledButton.styleFrom(
                      backgroundColor: Colors.white,
                      foregroundColor: Colors.black,
                      minimumSize: const Size(0, 48),
                      padding: const EdgeInsets.symmetric(horizontal: 26),
                      shape: const StadiumBorder(),
                      textStyle: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700),
                    ),
                    onPressed: () => Navigator.of(context).push(ZoomRoute(builder: (_) => DetailsPage(p))),
                    icon: const Icon(Icons.play_arrow_rounded, size: 26),
                    label: const Text('Watch now'),
                  ),
                  const SizedBox(width: 10),
                  SizedBox(
                    width: 48,
                    height: 48,
                    child: IconButton(
                      tooltip: kept ? 'In My list' : 'My list',
                      style: IconButton.styleFrom(backgroundColor: Colors.white.withValues(alpha: 0.12), side: const BorderSide(color: Colors.white38)),
                      onPressed: () {
                        Store.i.keep(p.raw, !kept);
                        ShelfData.i.bookmark(p.id, !kept);
                      },
                      icon: Icon(kept ? Icons.check_rounded : Icons.add_rounded, color: Colors.white),
                    ),
                  ),
                ]);
              },
            ),
          ]),
        ),
      ]),
    );
  }

  Widget _name(Preview p) => Center(
        child: Text(p.name,
            maxLines: 2,
            textAlign: TextAlign.center,
            overflow: TextOverflow.ellipsis,
            style: const TextStyle(fontSize: 34, height: 1.05, fontWeight: FontWeight.w800, letterSpacing: 1)),
      );
}


/// Home's spotlight (the owner, 2026-12-18): tall, a game and a film by turns. A followed team's game first, then a
/// film, then today's games as they come (on now, then the ones still to start, then the ones over, with their
/// result), each with a film between.
class HomeSpot extends StatefulWidget {
  final Future<List<Preview>>? movies, series;
  final List<Game> today;
  final bool Function(Game) follows;
  final void Function(Game) open;
  const HomeSpot({required this.movies, required this.series, required this.today, required this.follows, required this.open, super.key});

  /// The games in the spotlight's order, at most four.
  static List<Game> order(List<Game> today, bool Function(Game) follows) {
    final mine = today.where(follows).toList()..sort((a, b) => a.startMs - b.startMs);
    final rest = today.where((g) => !follows(g)).toList();
    final live = rest.where((g) => g.live).toList()..sort((a, b) => a.startMs - b.startMs);
    final soon = rest.where((g) => g.state == 'pre').toList()..sort((a, b) => a.startMs - b.startMs);
    final over = rest.where((g) => g.state == 'post').toList()..sort((a, b) => b.startMs - a.startMs);
    return [...mine, ...live, ...soon, ...over].take(4).toList();
  }

  @override
  State<HomeSpot> createState() => _HomeSpotState();
}

class _HomeSpotState extends State<HomeSpot> {
  final page = PageController();
  List<Preview> films = [];
  int at = 0, count = 0;
  late final AutoTurn turner;
  Object? forLists;

  Future<void> _load() async {
    final m = await (widget.movies ?? Future.value(<Preview>[])), s = await (widget.series ?? Future.value(<Preview>[]));
    final out = <Preview>[];
    for (var k = 0; k < 4; k++) {
      if (k < m.length) out.add(m[k]);
      if (k < s.length) out.add(s[k]);
    }
    if (mounted) setState(() => films = out);
  }

  @override
  void initState() {
    super.initState();
    turner = AutoTurn(page, () => count);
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
    final h = MediaQuery.sizeOf(context).height * 0.62;
    final games = HomeSpot.order(widget.today, widget.follows);
    final slides = <Widget>[];
    for (var k = 0; k < (games.length > films.length ? games.length : films.length); k++) {
      if (k < games.length) slides.add(_GameBig(games[k], mine: widget.follows(games[k]), open: () => widget.open(games[k])));
      if (k < films.length) slides.add(HomeCarouselSlide(films[k]));
    }
    count = slides.length;
    if (slides.isEmpty) return SizedBox(height: h, child: const Center(child: CircularProgressIndicator()));
    if (at >= slides.length) at = 0;
    return SizedBox(
      height: h,
      child: Stack(children: [
        NotificationListener<ScrollNotification>(
          onNotification: turner.onScroll,
          // no end: past the last comes the first again (the owner, 2026-12-18)
          child: PageView.builder(controller: page, onPageChanged: (i) => setState(() => at = i % slides.length), itemBuilder: (c, i) => slides[i % slides.length]),
        ),
        Positioned(
          left: 0,
          right: 0,
          bottom: 10,
          child: Row(mainAxisAlignment: MainAxisAlignment.center, children: [
            for (var i = 0; i < slides.length; i++)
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

/// A game, the spotlight's whole height: its two teams' colours behind, their crests large, the score (or the time
/// it starts, or Final with the result), the competition, and Watch live / Open the game / See the result.
class _GameBig extends StatelessWidget {
  final Game g;
  final bool mine;
  final VoidCallback open;
  const _GameBig(this.g, {required this.mine, required this.open});

  static const _red = Color(0xFFE5304A);

  @override
  Widget build(BuildContext context) {
    final hc = teamColor(g.homeColor, const Color(0xFF24345E)), ac = teamColor(g.awayColor, const Color(0xFF5E2434));
    final over = g.state == 'post', on = g.live;
    final scores = g.state != 'pre' && g.homeScore.isNotEmpty;
    final status = on ? clockOf(g).replaceAll(' • ', ' · ') : over ? 'Final' : timeOf(g);
    Widget side(String logo, String name) => Expanded(
          child: Column(mainAxisSize: MainAxisSize.min, children: [
            Container(
              width: 92,
              height: 92,
              padding: const EdgeInsets.all(13),
              decoration: BoxDecoration(color: Colors.white.withValues(alpha: 0.10), shape: BoxShape.circle, border: Border.all(color: Colors.white24)),
              child: TeamBadge(logo, size: 66),
            ),
            const SizedBox(height: 12),
            Text(name, maxLines: 2, textAlign: TextAlign.center, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w700, height: 1.15)),
          ]),
        );
    return GestureDetector(
      onTap: open,
      child: Stack(fit: StackFit.expand, children: [
        DecoratedBox(
          decoration: BoxDecoration(
            gradient: LinearGradient(
              begin: Alignment.topLeft,
              end: Alignment.bottomRight,
              colors: [Color.lerp(hc, Colors.black, 0.25)!, Color.lerp(hc, ac, 0.5)!.withValues(alpha: 0.9), Color.lerp(ac, Colors.black, 0.25)!],
            ),
          ),
        ),
        // the two crests, faint and large, behind
        Positioned(left: -60, top: 40, child: Opacity(opacity: 0.12, child: TeamBadge(g.homeLogo, size: 260))),
        Positioned(right: -60, bottom: 90, child: Opacity(opacity: 0.12, child: TeamBadge(g.awayLogo, size: 260))),
        DecoratedBox(
          decoration: BoxDecoration(
            gradient: LinearGradient(
              begin: Alignment.topCenter,
              end: Alignment.bottomCenter,
              stops: const [0, 0.2, 0.62, 1],
              colors: [const Color(0x99000000), const Color(0x22000000), const Color(0x22000000), Ink2.bg],
            ),
          ),
        ),
        Positioned(
          left: 20,
          right: 20,
          bottom: 34,
          child: Column(mainAxisSize: MainAxisSize.min, children: [
            // where it stands, and the competition
            Wrap(alignment: WrapAlignment.center, spacing: 8, runSpacing: 8, children: [
              if (mine) _chip('YOUR TEAM', Ink2.accent, Colors.white),
              _chip(on ? '● LIVE' : over ? 'FINAL' : 'TODAY', on ? _red : Colors.white.withValues(alpha: 0.16), Colors.white),
              _chip(g.league.toUpperCase(), Colors.black.withValues(alpha: 0.35), Colors.white70),
            ]),
            const SizedBox(height: 26),
            Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
              side(g.homeLogo, g.home),
              SizedBox(
                width: 132,
                child: Padding(
                  padding: const EdgeInsets.only(top: 22),
                  child: Column(children: [
                    // the whole score, made smaller where it's long (26 – 24, 112 – 108: the second was cut off)
                    FittedBox(
                      fit: BoxFit.scaleDown,
                      child: Text(scores ? '${g.homeScore} – ${g.awayScore}' : 'vs',
                          maxLines: 1,
                          softWrap: false,
                          style: TextStyle(fontSize: scores ? 40 : 30, fontWeight: FontWeight.w800, letterSpacing: -1, color: scores ? Colors.white : Colors.white70)),
                    ),
                    const SizedBox(height: 6),
                    Text(status,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: TextStyle(fontSize: 14, fontWeight: FontWeight.w700, color: on ? const Color(0xFFFF8A96) : Colors.white70)),
                  ]),
                ),
              ),
              side(g.awayLogo, g.away),
            ]),
            const SizedBox(height: 26),
            FilledButton.icon(
              style: FilledButton.styleFrom(
                backgroundColor: Colors.white,
                foregroundColor: Colors.black,
                minimumSize: const Size(220, 50),
                shape: const StadiumBorder(),
                textStyle: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700),
              ),
              onPressed: open,
              icon: Icon(over ? Icons.scoreboard_rounded : Icons.play_arrow_rounded, size: 24),
              label: Text(on ? 'Watch live' : over ? 'See the result' : 'Open the game'),
            ),
          ]),
        ),
      ]),
    );
  }

  Widget _chip(String t, Color bg, Color fg) => Container(
        padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 6),
        decoration: BoxDecoration(color: bg, borderRadius: BorderRadius.circular(14)),
        child: Text(t, style: TextStyle(color: fg, fontSize: 11.5, fontWeight: FontWeight.w700, letterSpacing: 0.6)),
      );
}


/// A spotlight's own turning (the owner, 2026-12-18): every few seconds, counted again from the last time it moved,
/// by itself or by the finger, and never while the finger holds it (it went on turning, and jumped fast, after he
/// moved it by hand).
class AutoTurn {
  final PageController page;
  final int Function() count;
  final Duration every;
  AutoTurn(this.page, this.count, {this.every = const Duration(seconds: 8)}) {
    _t = Timer.periodic(const Duration(milliseconds: 500), (_) => _tick());
  }

  Timer? _t;
  DateTime _last = DateTime.now();
  bool _held = false;

  void _tick() {
    if (_held || !page.hasClients || count() < 2 || DateTime.now().difference(_last) < every) return;
    _last = DateTime.now();
    // on to the next, the first again after the last (the spotlights have no end)
    page.nextPage(duration: const Duration(milliseconds: 600), curve: Curves.easeInOutCubic);
  }

  /// For a NotificationListener around the PageView.
  bool onScroll(ScrollNotification n) {
    if (n is ScrollStartNotification && n.dragDetails != null) _held = true;
    if (n is ScrollEndNotification) {
      _held = false;
      _last = DateTime.now();
    }
    return false;
  }

  void dispose() => _t?.cancel();
}
