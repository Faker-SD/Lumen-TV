import 'dart:async';

import 'package:flutter/material.dart';

import 'game_menu.dart';
import 'addons.dart';
import 'details.dart';
import 'home.dart';
import 'live_more.dart';
import 'livetv.dart';
import 'prefs.dart' hide timeOf;
import 'profiles.dart';
import 'sports.dart' hide clockOf;
import 'sports_board.dart' show teamColor;
import 'sports_board_look.dart' show clockOf, timeOf, leagueMark;
import 'sports_brain.dart';
import 'game_row_look.dart';
import 'home_cine.dart';
import 'home_stadium.dart';
import 'shelf_data.dart';
import 'store.dart';
import 'ui.dart';
import 'net_image.dart';
import 'zoom_route.dart';
import 'wide_pick.dart';

// Home's "Hub" look, as the owner's picture (2026-12-08) and at its sizes: a greeting with only the profile at the
// top (Settings is in its sheet; Search stays in the bar below); a spotlight turning between a game and a film, a
// game and a film; Continue watching; Live sports now; Browse by country in Live TV's order; Trending movies.
// The "Classic" Home stays, chosen in Settings → Home.

const _orange = Color(0xFFFF6A2C);
const _red = Color(0xFFE5304A);
const _tile = Color(0xFF15161C);

class HomeHub extends StatelessWidget {
  final Future<List<Preview>>? movies, series;
  final List<Progress> going;
  final List<Game> today;
  final VoidCallback openSettings;
  final void Function(int) openTab;
  /// The rows from Settings → Home the Hub has no look of its own for (My list, Top 10, collections, catalogs).
  final List<Widget> Function(String row) rowOf;
  const HomeHub(
      {super.key,
      required this.movies,
      required this.series,
      required this.going,
      required this.today,
      required this.openSettings,
      required this.openTab,
      required this.rowOf});

  void _game(BuildContext context, Game g) => Navigator.of(context).push(MaterialPageRoute(builder: (_) => GamePage(g)));

  /// The games for the spotlight (the owner, 2026-12-15): a followed team's first, then the sport that comes first
  /// in his order of competitions, its games as they start (the one on now, else the earliest still to come); a
  /// sport with nothing left today gives way to the next one.
  List<Game> _spotGames() => spotGames(today, Sports.i.follows, Sports.i.ordered.map((l) => l.sport));

  static List<Game> spotGames(List<Game> today, bool Function(Game) follows, Iterable<String> sportsInOrder) {
    final rank = <String, int>{};
    for (final s in sportsInOrder) {
      rank.putIfAbsent(s, () => rank.length);
    }
    final left = today.where((g) => g.state != 'post').toList();
    final mine = left.where(follows).toList()..sort((a, b) => a.startMs - b.startMs);
    final rest = left.where((g) => !mine.contains(g)).toList()
      ..sort((a, b) {
        final r = (rank[a.sport] ?? 999) - (rank[b.sport] ?? 999);
        return r != 0 ? r : a.startMs - b.startMs;
      });
    return [...mine, ...rest].take(4).toList();
  }

  static Widget _heading(String t, {String? more, VoidCallback? onMore, String? mark}) => Padding(
        padding: const EdgeInsets.fromLTRB(15, 20, 12, 8),
        child: Row(children: [
          if (mark != null) ...[Text(mark, style: const TextStyle(fontSize: 15)), const SizedBox(width: 6)],
          Expanded(child: Text(t, style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w600, letterSpacing: -0.2))),
          if (more != null)
            GestureDetector(
              onTap: onMore,
              behavior: HitTestBehavior.opaque,
              child: Row(children: [
                Text(more, style: const TextStyle(fontSize: 13, color: _orange, fontWeight: FontWeight.w600)),
                const Icon(Icons.chevron_right_rounded, size: 18, color: _orange),
              ]),
            ),
        ]),
      );

  /// Live TV's countries, most channels first, then the owner's own order: in the Hub and in Classic (the owner,
  /// 2026-12-13: Classic had no countries nor trending films).
  static List<Widget> countriesRow(void Function(int) openTab, String? name) {
    final byCountry = <String, int>{};
    for (final g in Live.i.groups) {
      byCountry[g.code] = (byCountry[g.code] ?? 0) + g.channels.length;
    }
    final countries = ChannelPrefs.i.sortCountries(byCountry.keys.toList()..sort((a, b) => byCountry[b]! - byCountry[a]!));
    if (countries.isEmpty) return const [];
    return [
      _heading(name ?? 'Browse by Country', more: 'See ${countries.length} Countries', onMore: () => openTab(2)),
      SizedBox(
        height: 60,
        child: ListView.separated(
          scrollDirection: Axis.horizontal,
          padding: const EdgeInsets.symmetric(horizontal: 14),
          itemCount: countries.length,
          separatorBuilder: (_, __) => const SizedBox(width: 8),
          itemBuilder: (c, k) {
            final code = countries[k];
            return _Country(code, byCountry[code] ?? 0, () {
              Live.i.openCountry(code);
              openTab(2);
            });
          },
        ),
      ),
    ];
  }

  /// The trending films: in the Hub and in Classic.
  static List<Widget> trendingRow(Future<List<Preview>>? movies, void Function(int) openTab, String? name) => [
        if (movies != null) ...[
          _heading(name ?? 'Trending Movies', more: 'See More', onMore: () => openTab(3)),
          SizedBox(
            height: 162,
            child: FutureBuilder<List<Preview>>(
              future: movies,
              builder: (context, s) {
                final l = s.data ?? const <Preview>[];
                if (l.isEmpty) return s.connectionState == ConnectionState.done ? const SizedBox() : const Center(child: CircularProgressIndicator());
                return ListView.separated(
                  scrollDirection: Axis.horizontal,
                  padding: const EdgeInsets.symmetric(horizontal: 14),
                  itemCount: l.length > 20 ? 20 : l.length,
                  separatorBuilder: (_, __) => const SizedBox(width: 8),
                  itemBuilder: (c, k) => _Poster(l[k]),
                );
              },
            ),
          ),
        ],
      ];

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: Listenable.merge([Profiles.i, Live.i, ChannelPrefs.i]),
      builder: (context, _) {
        final me = Profiles.i.me;
        final films = AppPrefs.i.showMovies;
        // by the owner's league order (Premier League's games together, then LaLiga's…: the owner, 2026-12-12),
        // in each a team he follows first, then as they started
        final rank = {for (final (i, l) in Sports.i.ordered.indexed) l.name: i};
        int byLeague(Game a, Game b) {
          final r = (rank[a.league] ?? 999) - (rank[b.league] ?? 999);
          if (r != 0) return r;
          if (Sports.i.follows(a) != Sports.i.follows(b)) return Sports.i.follows(a) ? -1 : 1;
          return a.startMs - b.startMs;
        }

        final live = today.where((g) => g.live).toList()..sort(byLeague);
        final soon = today.where((g) => g.state == 'pre').toList()..sort((a, b) => a.startMs != b.startMs ? a.startMs - b.startMs : byLeague(a, b));
        final games = live.isNotEmpty ? live : soon;
        final name = me['name'] ?? '';
        final names = AppPrefs.i.homeNames;
        final mine = Sports.i.mine;
        List<Widget> gamesRow(String title, List<Game> l) => [
              if (l.isNotEmpty) ...[
                // no "Schedule" on the right (the owner, 2026-12-23)
                _heading(title, mark: '⚽'),
                SizedBox(
                  height: 118,
                  child: ListView.separated(
                    scrollDirection: Axis.horizontal,
                    padding: const EdgeInsets.symmetric(horizontal: 14),
                    itemCount: l.length > 30 ? 30 : l.length,
                    separatorBuilder: (_, __) => const SizedBox(width: 7),
                    itemBuilder: (c, k) => rowLook && l[k].home.isNotEmpty && l[k].away.isNotEmpty
                        ? Center(child: DarkGameCard(l[k], scale: 0.82, width: 270, onTap: () => _game(context, l[k])))
                        : _LiveCard(l[k], open: () => _game(context, l[k])),
                  ),
                ),
              ],
            ];
        final mix = AppPrefs.i.homeLook == 'mix', stadium = mix || AppPrefs.i.homeLook == 'stadium';
        // the tall looks: no greeting, a large spotlight under Lumen's name and the profile
        final cine = stadium || AppPrefs.i.homeLook == 'cine';
        return Scaffold(
          backgroundColor: Ink2.page,
          body: ListView(controller: tabScrolls[0], padding: EdgeInsets.only(top: cine ? 0 : MediaQuery.of(context).padding.top + 10, bottom: 110), children: [
            // Cine: a film large at the top in place of the greeting and the spotlight (the owner, 2026-12-18)
            if (cine) ...[
              Stack(children: [
                if (stadium)
                  StadiumSpot(today: today, films: films ? movies : null, follows: Sports.i.follows, leagues: [for (final l in Sports.i.ordered) l.name], mix: mix, open: (g) => _game(context, g))
                else
                HomeSpot(movies: films ? movies : null, series: films ? series : null, today: today, follows: Sports.i.follows, open: (g) => _game(context, g)),
                // Lumen and the profile over it
                Positioned(
                  top: MediaQuery.of(context).padding.top + 8,
                  left: 20,
                  right: 20,
                  child: Row(children: [
                    // its name, small (the owner, 2026-12-18: not the icon, not large)
                    const Text('Lumen',
                        style: TextStyle(fontSize: 14, fontWeight: FontWeight.w600, letterSpacing: 0.3, color: Colors.white70, shadows: [Shadow(blurRadius: 10, color: Colors.black54)])),
                    const Spacer(),
                    // Settings beside the profile, as the other looks have it (the owner, 2026-12-21: it was gone here)
                    // the profile, then Settings at the far right (the owner, 2026-12-21)
                    GestureDetector(onTap: () => showProfiles(context), child: ProfileFace(me, size: 38)),
                  ]),
                ),
              ]),
              const SizedBox(height: 6),
            ],
            // the greeting, Settings and the profile
            if (!cine)
            Padding(
              padding: const EdgeInsets.fromLTRB(15, 4, 15, 10),
              child: Row(children: [
                Expanded(
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    const Text('Home', style: TextStyle(fontSize: 30, fontWeight: FontWeight.w700, letterSpacing: -0.5, height: 1.1)),
                    const SizedBox(height: 2),
                    Text(name.isEmpty || name == 'Me' ? 'Welcome back' : 'Hi, $name! Welcome back',
                        maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 14, color: Colors.white60)),
                  ]),
                ),
                // the profile, then Settings at the far right (the owner, 2026-12-21)
                GestureDetector(
                  onTap: () => showProfiles(context),
                  child: Container(
                    padding: const EdgeInsets.all(2.5),
                    decoration: BoxDecoration(
                      shape: BoxShape.circle,
                      border: Border.all(color: _orange, width: 2),
                      boxShadow: [BoxShadow(color: _orange.withValues(alpha: 0.45), blurRadius: 10)],
                    ),
                    child: ProfileFace(me, size: 30),
                  ),
                ),
              ]),
            ),
            // the spotlight: a game, a film, a game, a film (Settings → Home → Featured)
            if (!cine && !AppPrefs.i.homeOff.contains('featured'))
            Padding(
              padding: const EdgeInsets.symmetric(horizontal: 14),
              child: FutureBuilder<List<Preview>>(
                future: films ? movies : null,
                builder: (context, s) {
                  final gs = _spotGames();
                  final fs = (s.data ?? const <Preview>[]).where((p) => p.backdrop.isNotEmpty).take(4).toList();
                  final slides = <Widget>[];
                  for (var k = 0; k < (gs.length > fs.length ? gs.length : fs.length); k++) {
                    if (k < gs.length) slides.add(_GameSlide(gs[k], open: () => _game(context, gs[k])));
                    if (k < fs.length) slides.add(_FilmSlide(fs[k]));
                  }
                  if (slides.isEmpty) return const SizedBox(height: 8);
                  return _Spot(slides);
                },
              ),
            ),
            // the rows in the owner's order, on or off, as Settings → Home sets them (the owner, 2026-12-13)
            for (final row in AppPrefs.i.homeOrder)
              if (!AppPrefs.i.homeOff.contains(row) || AppPrefs.isAddedRow(row)) ...switch (row) {
                'continue' => [
                    if (going.isNotEmpty) ...[
                      _heading(names['continue'] ?? 'Continue Watching', more: 'See All (${going.length})', onMore: () => openTab(3)),
                      SizedBox(
                        height: 150,
                        child: ListView.separated(
                          scrollDirection: Axis.horizontal,
                          padding: const EdgeInsets.symmetric(horizontal: 14),
                          itemCount: going.length,
                          separatorBuilder: (_, __) => const SizedBox(width: 8),
                          itemBuilder: (c, k) => _Going(going[k]),
                        ),
                      ),
                    ],
                  ],
                'live' => gamesRow(names['live'] ?? (live.isNotEmpty ? 'Live Sports Now' : 'Sports Today'), games),
                'teams' => gamesRow(names['teams'] ?? 'Your Teams', mine),
                // his teams; the games on now too only when "Sports today" isn't on Home, never the same row twice
                // (the owner, 2026-12-23: Live Sports Now showed two times)
                'games' => AppPrefs.i.homeOrder.contains('sports_today') && !AppPrefs.i.homeOff.contains('sports_today')
                    ? gamesRow(names['games'] ?? 'Your Teams', mine)
                    : gamesRow(names['games'] ?? (mine.isNotEmpty ? 'Your Teams' : 'Live Sports Now'), [...mine, ...live.where((g) => !mine.contains(g))]),
                // on now (and what's next); none on: today's results; none yet: what's next (the owner, 2026-12-21)
                'sports_today' => () {
                    final done = today.where((g) => g.state == 'post').toList();
                    return gamesRow(names['sports_today'] ?? (live.isNotEmpty ? 'Live Sports Now' : done.isNotEmpty ? 'Today\'s Results' : 'Sports Today'),
                        live.isNotEmpty ? [...live, ...soon] : done.isNotEmpty ? done : soon);
                  }(),
                'countries' => countriesRow(openTab, names['countries']),
                'trending' => [if (films) ...trendingRow(movies, openTab, names['trending'])],
                _ => rowOf(row),
              },
          ]),
        );
      },
    );
  }
}

/// The spotlight's slides one at a time, dragged sideways or moving on by themselves every 7 s.
class _Spot extends StatefulWidget {
  final List<Widget> slides;
  const _Spot(this.slides);
  @override
  State<_Spot> createState() => _SpotState();
}

class _SpotState extends State<_Spot> {
  final _pages = PageController();
  Timer? _turn;
  int _at = 0;

  @override
  void initState() {
    super.initState();
    _turn = Timer.periodic(const Duration(seconds: 7), (_) {
      final n = widget.slides.length;
      if (n < 2 || !_pages.hasClients || !mounted) return;
      final next = (_at + 1) % n;
      if (next == 0) {
        _pages.jumpToPage(0);
      } else {
        _pages.animateToPage(next, duration: const Duration(milliseconds: 450), curve: Curves.easeInOut);
      }
    });
  }

  @override
  void dispose() {
    _turn?.cancel();
    _pages.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final n = widget.slides.length;
    if (_at >= n) _at = 0;
    return Column(children: [
      SizedBox(
        height: 144,
        child: ClipRRect(
          borderRadius: BorderRadius.circular(18),
          child: PageView(controller: _pages, onPageChanged: (i) => setState(() => _at = i), children: widget.slides),
        ),
      ),
      if (n > 1)
        Padding(
          padding: const EdgeInsets.only(top: 6),
          child: Row(mainAxisAlignment: MainAxisAlignment.center, children: [
            for (var i = 0; i < n; i++)
              AnimatedContainer(
                duration: const Duration(milliseconds: 200),
                width: i == _at ? 14 : 5,
                height: 5,
                margin: const EdgeInsets.symmetric(horizontal: 2),
                decoration: BoxDecoration(color: i == _at ? _orange : Colors.white24, borderRadius: BorderRadius.circular(3)),
              ),
          ]),
        ),
    ]);
  }
}

/// A slide's frame: its picture or colours behind, dark from the left, the words on the left.
Widget _frame({required Widget back, required List<Widget> words}) => Container(
      decoration: BoxDecoration(border: Border.all(color: Colors.white12), borderRadius: BorderRadius.circular(18)),
      child: Stack(fit: StackFit.expand, children: [
        back,
        const DecoratedBox(
          decoration: BoxDecoration(
            gradient: LinearGradient(colors: [Color(0xF20B0B0F), Color(0xB30B0B0F), Color(0x000B0B0F)], stops: [0, 0.5, 0.95]),
          ),
        ),
        Padding(
          padding: const EdgeInsets.fromLTRB(14, 12, 14, 12),
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisAlignment: MainAxisAlignment.spaceBetween, children: words),
        ),
      ]),
    );

Widget _pill(List<InlineSpan> t, {Color edge = _red}) => Container(
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 2.5),
      decoration: BoxDecoration(color: Colors.black.withValues(alpha: 0.4), borderRadius: BorderRadius.circular(12), border: Border.all(color: edge.withValues(alpha: 0.8))),
      child: Text.rich(TextSpan(children: t), maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 10, fontWeight: FontWeight.w700, letterSpacing: 0.3)),
    );

Widget _button(IconData i, String t, VoidCallback tap, {bool main = false}) => Material(
      color: main ? _orange : Colors.black.withValues(alpha: 0.35),
      shape: StadiumBorder(side: main ? BorderSide.none : const BorderSide(color: Colors.white24)),
      child: InkWell(
        customBorder: const StadiumBorder(),
        onTap: tap,
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 5),
          child: Row(mainAxisSize: MainAxisSize.min, children: [
            Icon(i, size: 15),
            const SizedBox(width: 5),
            Text(t, style: const TextStyle(fontSize: 12.5, fontWeight: FontWeight.w600)),
          ]),
        ),
      ),
    );

/// Where a game is on, as found in the owner's lists ("beIN SPORTS 1 · FHD"), kept per game.
final Map<String, String> _onKept = {};

mixin GameChannel<T extends StatefulWidget> on State<T> {
  String _asked = '';
  String channelOf(Game g) {
    if (!_onKept.containsKey(g.id) && _asked != g.id && g.state != 'post' && Store.i.lists.isNotEmpty) {
      _asked = g.id;
      Finder.i.cardFeeds(g).then((f) {
        if (f.isEmpty) return;
        final q = f.first.quality.isEmpty ? '' : f.first.quality.first.replaceAll('·', '').trim();
        _onKept[g.id] = q.isEmpty ? f.first.name : '${f.first.name} · $q';
        if (mounted) setState(() {});
      }).catchError((_) {});
    }
    return _onKept[g.id] ?? (g.networks.isEmpty ? '' : g.networks.first);
  }
}

/// A game in the spotlight: LIVE and the competition, "City vs Arsenal", the crests either side of the score and
/// the minute, where it's on, Watch live.
class _GameSlide extends StatefulWidget {
  final Game g;
  final VoidCallback open;
  const _GameSlide(this.g, {required this.open});
  @override
  State<_GameSlide> createState() => _GameSlideState();
}

class _GameSlideState extends State<_GameSlide> with GameChannel<_GameSlide> {
  @override
  Widget build(BuildContext context) {
    final g = widget.g;
    final hc = teamColor(g.homeColor, const Color(0xFF2A3A6A)), ac = teamColor(g.awayColor, const Color(0xFF6A2A3A));
    final scores = g.state != 'pre' && g.homeScore.isNotEmpty;
    final when = g.live ? clockOf(g).replaceAll(' • ', ' · ') : timeOf(g);
    return GestureDetector(
      onTap: widget.open,
      child: _frame(
        back: Container(
          decoration: BoxDecoration(gradient: LinearGradient(colors: [Color.lerp(hc, Ink2.bg, 0.55)!, Color.lerp(ac, Ink2.bg, 0.2)!])),
          child: Stack(children: [
            Positioned(right: 70, top: -12, child: Opacity(opacity: 0.22, child: TeamBadge(g.homeLogo, size: 120))),
            Positioned(right: -24, top: 30, child: Opacity(opacity: 0.32, child: TeamBadge(g.awayLogo, size: 130))),
          ]),
        ),
        words: [
          _pill([
            if (g.live) const TextSpan(text: '● LIVE  •  ', style: TextStyle(color: _red)),
            TextSpan(text: g.league.toUpperCase()),
          ], edge: g.live ? _red : Colors.white38),
          Text('${g.home} vs ${g.away}', maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 19, fontWeight: FontWeight.w700, letterSpacing: -0.3)),
          Row(children: [
            TeamBadge(g.homeLogo, size: 20),
            const SizedBox(width: 8),
            Flexible(
              child: Text(scores ? '${g.homeScore} — ${g.awayScore}  •  $when' : when,
                  maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 14, fontWeight: FontWeight.w600)),
            ),
            const SizedBox(width: 8),
            TeamBadge(g.awayLogo, size: 20),
          ]),
          Row(children: [
            _button(Icons.play_arrow_rounded, g.live ? 'Watch live' : 'Open the game', widget.open, main: true),
            const SizedBox(width: 8),
            _button(Icons.bar_chart_rounded, 'Details', widget.open),
          ]),
        ],
      ),
    );
  }
}

/// A film in the spotlight: its picture, MOVIE and its year, its name, rating and genres, Play and My list.
class _FilmSlide extends StatelessWidget {
  final Preview t;
  const _FilmSlide(this.t);
  @override
  Widget build(BuildContext context) {
    void open() => Navigator.of(context).push(ZoomRoute(builder: (_) => DetailsPage(t)));
    return ListenableBuilder(
      listenable: Store.i,
      builder: (context, _) {
        final kept = Store.i.kept(t.id);
        return GestureDetector(
          onTap: open,
          child: _frame(
            back: WideArt(id: t.id, type: t.type, year: t.year, own: sharp(t.backdrop), build: (u) => netImage(u, fit: BoxFit.cover, alignment: Alignment.centerRight, errorBuilder: (_, __, ___) => Container(color: Ink2.card))),
            words: [
              _pill([
                const TextSpan(text: 'MOVIE', style: TextStyle(color: _orange)),
                if (t.year.isNotEmpty) TextSpan(text: '  •  ${t.year}'),
              ], edge: _orange),
              // the film's own logo, large, in place of its name (the owner, 2026-12-08); the name when it has none
              if (t.logo.startsWith('http'))
                netImage(t.logo, height: 50, width: 210, fit: BoxFit.contain, alignment: Alignment.centerLeft,
                    errorBuilder: (_, __, ___) => Text(t.name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 19, fontWeight: FontWeight.w700, letterSpacing: -0.3)))
              else
                Text(t.name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 19, fontWeight: FontWeight.w700, letterSpacing: -0.3)),
              Row(children: [
                _button(Icons.play_arrow_rounded, 'Play', () => watch(context, t, t.id), main: true),
                const SizedBox(width: 8),
                _button(kept ? Icons.check_rounded : Icons.add_rounded, 'My list', () {
                  Store.i.keep(t.raw, !kept);
                  ShelfData.i.bookmark(t.id, !kept);
                  toast(context, kept ? 'Taken off My list' : 'Saved to My list', icon: kept ? Icons.bookmark_remove_rounded : Icons.bookmark_added_rounded);
                }),
              ]),
            ],
          ),
        );
      },
    );
  }
}

/// A title being watched: its wide picture with a play key and how far in, its name and time left.
class _Going extends StatelessWidget {
  final Progress p;
  const _Going(this.p);
  @override
  Widget build(BuildContext context) {
    final pic = p.metaId.startsWith('tt') ? 'https://images.metahub.space/background/medium/${p.metaId}/img' : p.poster;
    final pct = (p.done * 100).round();
    return GestureDetector(
      onTap: () => resumeTitle(context, p),
      onLongPress: () => forgetTitle(context, p),
      child: SizedBox(
        width: 160,
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          ClipRRect(
            borderRadius: BorderRadius.circular(11),
            child: SizedBox(
              height: 92,
              child: Stack(fit: StackFit.expand, children: [
                pic.isEmpty ? Container(color: Ink2.card) : netImage(sharp(pic), fit: BoxFit.cover, errorBuilder: (_, __, ___) => Container(color: Ink2.card)),
                Center(
                  child: Container(
                    width: 30,
                    height: 30,
                    decoration: BoxDecoration(color: Colors.black.withValues(alpha: 0.5), shape: BoxShape.circle),
                    child: const Icon(Icons.play_arrow_rounded, size: 21),
                  ),
                ),
                Positioned(
                  left: 5,
                  right: 5,
                  bottom: 4,
                  child: Row(children: [
                    Expanded(
                      child: ClipRRect(
                        borderRadius: BorderRadius.circular(2),
                        child: LinearProgressIndicator(value: p.done, minHeight: 3, color: _orange, backgroundColor: Colors.white24),
                      ),
                    ),
                    const SizedBox(width: 4),
                    Text('$pct%', style: const TextStyle(fontSize: 9.5, fontWeight: FontWeight.w600)),
                  ]),
                ),
              ]),
            ),
          ),
          const SizedBox(height: 5),
          Text(p.name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 14, fontWeight: FontWeight.w600)),
          Text(p.left.contains('left') ? p.left : '${p.left} left', maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 12, color: Colors.white54)),
        ]),
      ),
    );
  }
}

/// A live game, small: the competition and LIVE, "Lakers 112 — 108 Celtics", the clock and where it's on, Watch Live.
class _LiveCard extends StatefulWidget {
  final Game g;
  final VoidCallback open;
  const _LiveCard(this.g, {required this.open});
  @override
  State<_LiveCard> createState() => _LiveCardState();
}

class _LiveCardState extends State<_LiveCard> with GameChannel<_LiveCard> {
  @override
  Widget build(BuildContext context) {
    final g = widget.g;
    channelOf(g);
    final scores = g.state != 'pre' && g.homeScore.isNotEmpty;
    // "Viking FK" → "Viking", "Blackburn Rovers" stays whole (cut with … if long)
    String short(String n) {
      const drop = {'FC', 'FK', 'CF', 'SC', 'AFC', 'AC', 'SK', 'BK', 'IF', 'SV', 'CD', 'UD', 'RC', 'CA', 'FBC', 'SSC', 'AS'};
      final w = n.split(' ').where((x) => !drop.contains(x.replaceAll('.', ''))).toList();
      return w.isEmpty ? n : w.join(' ');
    }

    // each side: its crest and its name under it (the owner, 2026-12-08)
    Widget side(String name, String logo) => Expanded(
          child: Column(mainAxisSize: MainAxisSize.min, children: [
            TeamBadge(logo, size: 28),
            const SizedBox(height: 3),
            Text(short(name), maxLines: 1, overflow: TextOverflow.ellipsis, textAlign: TextAlign.center, style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w600)),
          ]),
        );
    // in the middle: the time it starts; once on, the score and the minute; over, the score and Final
    final middle = Column(mainAxisSize: MainAxisSize.min, children: [
      Text(scores ? '${g.homeScore} – ${g.awayScore}' : timeOf(g), maxLines: 1, style: TextStyle(fontSize: scores ? 17 : 13.5, fontWeight: FontWeight.w700)),
      const SizedBox(height: 2),
      Text(g.live ? clockOf(g).replaceAll(' • ', ' · ') : scores ? 'Final' : 'Today',
          maxLines: 1, overflow: TextOverflow.ellipsis, style: TextStyle(fontSize: 10, fontWeight: FontWeight.w600, color: g.live ? _orange : Colors.white54)),
    ]);
    return GestureDetector(
      onTap: widget.open,
      onLongPress: () => gameMenu(context, g, widget.open),
      child: Container(
        width: 188,
        padding: const EdgeInsets.fromLTRB(10, 7, 10, 5),
        decoration: BoxDecoration(color: _tile, borderRadius: BorderRadius.circular(10), border: Border.all(color: Colors.white12)),
        child: Column(children: [
          Row(children: [
            leagueMark(g, size: 20),
            const SizedBox(width: 5),
            Expanded(child: Text(g.league, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 11, color: Colors.white70))),
            if (g.live)
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 4, vertical: 1),
                decoration: BoxDecoration(color: _red, borderRadius: BorderRadius.circular(4)),
                child: const Text('● LIVE', style: TextStyle(fontSize: 8, fontWeight: FontWeight.w700)),
              ),
          ]),
          const SizedBox(height: 5),
          Row(crossAxisAlignment: CrossAxisAlignment.center, children: [
            side(g.home, g.homeLogo),
            SizedBox(width: 64, child: middle),
            side(g.away, g.awayLogo),
          ]),
          const Spacer(),
          Container(height: 0.6, color: Colors.white12),
          const SizedBox(height: 3),
          Row(mainAxisSize: MainAxisSize.min, children: [
            const Icon(Icons.play_arrow_rounded, size: 14, color: _orange),
            const SizedBox(width: 2),
            Text(g.live ? 'Watch Live' : 'Open', style: const TextStyle(fontSize: 11, color: _orange, fontWeight: FontWeight.w600)),
          ]),
        ]),
      ),
    );
  }
}

/// A country of the owner's lists: its flag, its name and how many channels.
class _Country extends StatelessWidget {
  final String code;
  final int n;
  final VoidCallback tap;
  const _Country(this.code, this.n, this.tap);
  @override
  Widget build(BuildContext context) {
    final flag = flagUrl(code);
    return GestureDetector(
      onTap: tap,
      child: Container(
        width: 72,
        padding: const EdgeInsets.symmetric(horizontal: 4, vertical: 6),
        decoration: BoxDecoration(color: _tile, borderRadius: BorderRadius.circular(9), border: Border.all(color: Colors.white12)),
        child: Column(mainAxisAlignment: MainAxisAlignment.center, children: [
          SizedBox(
            width: 25,
            height: 18,
            child: flag.isEmpty
                ? const Icon(Icons.public_rounded, size: 17, color: Colors.white60)
                : ClipRRect(borderRadius: BorderRadius.circular(2), child: netImage(flag, fit: BoxFit.cover, errorBuilder: (_, __, ___) => const Icon(Icons.public_rounded, size: 17))),
          ),
          const SizedBox(height: 5),
          Text(countryName(code), maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 10, fontWeight: FontWeight.w600)),
          Text('$n channels', maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 8.5, color: Colors.white54)),
        ]),
      ),
    );
  }
}

/// A trending film: its poster with the rating in the corner, its name, rating and genre under it.
class _Poster extends StatelessWidget {
  final Preview t;
  const _Poster(this.t);
  @override
  Widget build(BuildContext context) => GestureDetector(
        onTap: () => Navigator.of(context).push(ZoomRoute(builder: (_) => DetailsPage(t))),
        child: SizedBox(
          width: 84,
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Stack(children: [
              Pic(t.poster, width: 84, height: 124, radius: 9, label: t.name),
              if (t.rating.isNotEmpty)
                Positioned(
                  top: 4,
                  left: 4,
                  child: Container(
                    padding: const EdgeInsets.symmetric(horizontal: 4, vertical: 1),
                    decoration: BoxDecoration(color: Colors.black.withValues(alpha: 0.65), borderRadius: BorderRadius.circular(5)),
                    child: Row(mainAxisSize: MainAxisSize.min, children: [
                      const Icon(Icons.star_rounded, size: 9, color: Color(0xFFFFC53D)),
                      const SizedBox(width: 1),
                      Text(t.rating, style: const TextStyle(fontSize: 8.5, fontWeight: FontWeight.w600)),
                    ]),
                  ),
                ),
            ]),
            const SizedBox(height: 4),
            Text(t.name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 10.5, fontWeight: FontWeight.w600)),
            Text([if (t.rating.isNotEmpty) '${t.rating} ★', if (t.genres.isNotEmpty) t.genres.first].join(' · '),
                maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 9, color: Colors.white54)),
          ]),
        ),
      );
}
