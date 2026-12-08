import 'package:flutter/material.dart';

import 'addons.dart';
import 'details.dart';
import 'home.dart';
import 'home_tab.dart' show HomeCarousel;
import 'livetv.dart';
import 'looks.dart';
import 'prefs.dart' hide timeOf;
import 'profiles.dart';
import 'sports.dart' hide clockOf;
import 'sports_board.dart' show teamColor;
import 'sports_board_look.dart' show clockOf, timeOf, leagueMark;
import 'sports_brain.dart';
import 'store.dart';
import 'ui.dart';

// Home's "Hub" look (the owner, 2026-12-08, from his picture): a greeting with only the profile and Settings at
// the top; the game of a team he follows large when it plays that day (else the films turning, as before);
// shortcuts; Continue watching; the live games; popular movies. The "Classic" Home stays, chosen in Settings → Home.

const _orange = Color(0xFFFF6A2C);
const _red = Color(0xFFE5304A);
const _tile = Color(0xFF14151B);

class HomeHub extends StatelessWidget {
  final Future<List<Preview>>? movies, series;
  final List<Progress> going;
  final List<Game> today;
  final VoidCallback openSettings;
  final void Function(int) openTab;
  const HomeHub({super.key, required this.movies, required this.series, required this.going, required this.today, required this.openSettings, required this.openTab});

  void _game(BuildContext context, Game g) => Navigator.of(context).push(MaterialPageRoute(builder: (_) => GamePage(g)));

  /// The followed team's game of the day: the one on now, else the next to start, else the one just over.
  static Game? yourGame(List<Game> today) {
    final l = today.where(Sports.i.follows).toList();
    if (l.isEmpty) return null;
    Game? pick(bool Function(Game) f) {
      final m = l.where(f).toList()..sort((a, b) => a.startMs - b.startMs);
      return m.isEmpty ? null : m.first;
    }

    return pick((g) => g.live) ?? pick((g) => g.state == 'pre') ?? (l..sort((a, b) => b.startMs - a.startMs)).first;
  }

  Widget _heading(String t, {String? more, VoidCallback? onMore}) => Padding(
        padding: const EdgeInsets.fromLTRB(18, 22, 12, 10),
        child: Row(children: [
          Expanded(child: Text(t, style: const TextStyle(fontSize: 19, fontWeight: FontWeight.w700, letterSpacing: -0.2))),
          if (more != null)
            GestureDetector(
              onTap: onMore,
              child: Row(children: [
                Text(more, style: const TextStyle(fontSize: 13.5, color: Colors.white60, fontWeight: FontWeight.w500)),
                const Icon(Icons.chevron_right_rounded, size: 20, color: Colors.white60),
              ]),
            ),
        ]),
      );

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: Listenable.merge([Profiles.i, Live.i]),
      builder: (context, _) {
        final me = Profiles.i.me;
        final mine = yourGame(today);
        final live = today.where((g) => g.live).toList()..sort((a, b) => Sports.i.follows(a) != Sports.i.follows(b) ? (Sports.i.follows(a) ? -1 : 1) : 0);
        final soon = today.where((g) => g.state == 'pre').toList()..sort((a, b) => a.startMs - b.startMs);
        final games = live.isNotEmpty ? live : soon;
        final n = Live.i.all.length;
        final count = n >= 1000 ? ' (${(n / 1000).toStringAsFixed(n >= 10000 ? 0 : 1)}K)' : n > 0 ? ' ($n)' : '';
        final films = AppPrefs.i.showMovies;
        return Scaffold(
          backgroundColor: Ink2.bg,
          body: ListView(controller: tabScrolls[0], padding: EdgeInsets.only(top: MediaQuery.of(context).padding.top + 8, bottom: 110), children: [
            // the greeting, Settings and the profile
            Padding(
              padding: const EdgeInsets.fromLTRB(18, 4, 14, 12),
              child: Row(children: [
                Expanded(
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    const Text('Home', style: TextStyle(fontSize: 28, fontWeight: FontWeight.w800, letterSpacing: -0.4)),
                    Text(me['name'] == null || me['name'] == 'Me' ? 'Welcome back' : 'Welcome back, ${me['name']}',
                        maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 14, color: Colors.white60)),
                  ]),
                ),
                RoundIcon(Icons.settings_rounded, openSettings, tip: 'Settings', size: 40),
                const SizedBox(width: 10),
                GestureDetector(
                  onTap: () => showProfiles(context),
                  child: Container(
                    decoration: BoxDecoration(shape: BoxShape.circle, border: Border.all(color: Colors.white24, width: 1.5)),
                    child: ProfileFace(me, size: 42),
                  ),
                ),
              ]),
            ),
            // your team's game large when it plays today; else the films, as before
            Padding(
              padding: const EdgeInsets.symmetric(horizontal: 14),
              child: mine != null
                  ? TeamSpotlight(mine, open: () => _game(context, mine))
                  : ClipRRect(borderRadius: BorderRadius.circular(18), child: HomeCarousel(movies, series, compact: true)),
            ),
            // shortcuts
            Padding(
              padding: const EdgeInsets.fromLTRB(14, 16, 14, 0),
              child: LayoutBuilder(builder: (context, c) {
                final w = (c.maxWidth - 16) / 3;
                Widget tile(IconData i, String t, int tab) => SizedBox(
                      width: w,
                      child: Material(
                        color: _tile,
                        borderRadius: BorderRadius.circular(12),
                        child: InkWell(
                          borderRadius: BorderRadius.circular(12),
                          onTap: () => openTab(tab),
                          child: Container(
                            height: 46,
                            padding: const EdgeInsets.symmetric(horizontal: 10),
                            decoration: BoxDecoration(borderRadius: BorderRadius.circular(12), border: Border.all(color: Colors.white12)),
                            child: Row(children: [
                              Icon(i, size: 19, color: Colors.white70),
                              const SizedBox(width: 8),
                              Expanded(child: Text(t, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 13.5, fontWeight: FontWeight.w600))),
                            ]),
                          ),
                        ),
                      ),
                    );
                return Wrap(spacing: 8, runSpacing: 8, children: [
                  tile(Icons.live_tv_rounded, 'Channels$count', 2),
                  tile(Icons.sports_soccer_rounded, 'Sports', 1),
                  if (films) tile(Icons.movie_creation_outlined, 'Movies', 3),
                  if (films) tile(Icons.tv_rounded, 'Series', 3),
                  tile(Icons.public_rounded, 'Countries', 2),
                  tile(Icons.star_rounded, 'Favorites', 2),
                ]);
              }),
            ),
            if (going.isNotEmpty) ...[
              _heading('Continue Watching'),
              SizedBox(
                height: Looks.i.cwRowH,
                child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 13), children: [
                  for (final p in going) continueCard(context, p, () => resumeTitle(context, p)),
                ]),
              ),
            ],
            if (games.isNotEmpty) ...[
              _heading(live.isNotEmpty ? 'Live Sports Now' : 'Sports Today', more: 'Full Schedule', onMore: () => openTab(1)),
              SizedBox(
                height: 142,
                child: ListView.separated(
                  scrollDirection: Axis.horizontal,
                  padding: const EdgeInsets.symmetric(horizontal: 14),
                  itemCount: games.length,
                  separatorBuilder: (_, __) => const SizedBox(width: 10),
                  itemBuilder: (c, k) => LiveSportCard(games[k], open: () => _game(context, games[k])),
                ),
              ),
            ],
            if (films && movies != null) ...[
              _heading('Popular Movies', more: 'See More', onMore: () => openTab(3)),
              SizedBox(
                height: 200,
                child: FutureBuilder<List<Preview>>(
                  future: movies,
                  builder: (context, s) {
                    final l = s.data ?? const <Preview>[];
                    if (l.isEmpty) return s.connectionState == ConnectionState.done ? const SizedBox() : const Center(child: CircularProgressIndicator());
                    return ListView.separated(
                      scrollDirection: Axis.horizontal,
                      padding: const EdgeInsets.symmetric(horizontal: 14),
                      itemCount: l.length > 20 ? 20 : l.length,
                      separatorBuilder: (_, __) => const SizedBox(width: 10),
                      itemBuilder: (c, k) => _Poster(l[k]),
                    );
                  },
                ),
              ),
            ],
          ]),
        );
      },
    );
  }
}

/// A film's poster with its rating in the corner.
class _Poster extends StatelessWidget {
  final Preview t;
  const _Poster(this.t);
  @override
  Widget build(BuildContext context) => GestureDetector(
        onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => DetailsPage(t))),
        child: Stack(children: [
          Pic(t.poster, width: 128, height: 192, radius: 12, label: t.name),
          if (t.rating.isNotEmpty)
            Positioned(
              top: 6,
              right: 6,
              child: Container(
                padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2),
                decoration: BoxDecoration(color: Colors.black.withValues(alpha: 0.7), borderRadius: BorderRadius.circular(8)),
                child: Row(mainAxisSize: MainAxisSize.min, children: [
                  Text(t.rating, style: const TextStyle(fontSize: 11.5, fontWeight: FontWeight.w700)),
                  const SizedBox(width: 2),
                  const Icon(Icons.star_rounded, size: 13, color: _orange),
                ]),
              ),
            ),
        ]),
      );
}

/// Where a game is on, as found in the owner's lists ("beIN SPORTS 1 · FHD"), kept per game.
final Map<String, String> _onKept = {};

mixin _Channel<T extends StatefulWidget> on State<T> {
  String _asked = '';
  String channelOf(Game g) {
    if (!_onKept.containsKey(g.id) && _asked != g.id && g.state != 'post' && Store.i.lists.isNotEmpty) {
      _asked = g.id;
      Finder.i.feeds(g).then((f) {
        if (f.isEmpty) return;
        final q = f.first.quality.isEmpty ? '' : f.first.quality.first.replaceAll('·', '').trim();
        _onKept[g.id] = q.isEmpty ? f.first.name : '${f.first.name} · $q';
        if (mounted) setState(() {});
      }).catchError((_) {});
    }
    return _onKept[g.id] ?? (g.networks.isEmpty ? '' : g.networks.first);
  }
}

/// A followed team's game, large: both sides' colours with their crests faded at the edges, the competition at the
/// top, the score in the middle and the minute under it in orange, where it's on, Watch now.
class TeamSpotlight extends StatefulWidget {
  final Game g;
  final VoidCallback open;
  const TeamSpotlight(this.g, {required this.open, super.key});
  @override
  State<TeamSpotlight> createState() => _TeamSpotlightState();
}

class _TeamSpotlightState extends State<TeamSpotlight> with _Channel<TeamSpotlight> {
  @override
  Widget build(BuildContext context) {
    final g = widget.g;
    final on = channelOf(g);
    final hc = teamColor(g.homeColor, const Color(0xFF2A3A6A)), ac = teamColor(g.awayColor, const Color(0xFF6A2A3A));
    final scores = g.state != 'pre' && g.homeScore.isNotEmpty;
    final post = g.state == 'post';
    Widget side(String name, String logo) => Expanded(
          child: Column(mainAxisSize: MainAxisSize.min, children: [
            TeamBadge(logo, size: 58),
            const SizedBox(height: 6),
            Text(name, maxLines: 1, overflow: TextOverflow.ellipsis, textAlign: TextAlign.center, style: const TextStyle(fontSize: 15.5, fontWeight: FontWeight.w700)),
          ]),
        );
    return GestureDetector(
      onTap: widget.open,
      child: Container(
        height: 250,
        clipBehavior: Clip.antiAlias,
        decoration: BoxDecoration(
          borderRadius: BorderRadius.circular(18),
          border: Border.all(color: Colors.white.withValues(alpha: 0.12)),
          gradient: LinearGradient(colors: [
            Color.lerp(hc, Ink2.bg, 0.35)!,
            Color.lerp(hc, Ink2.bg, 0.8)!,
            Color.lerp(ac, Ink2.bg, 0.8)!,
            Color.lerp(ac, Ink2.bg, 0.35)!,
          ], stops: const [0, 0.38, 0.62, 1]),
        ),
        child: Stack(children: [
          // each crest large and faded at its own edge, like a flag
          Positioned(left: -46, top: 52, child: Opacity(opacity: 0.18, child: TeamBadge(g.homeLogo, size: 150))),
          Positioned(right: -46, top: 52, child: Opacity(opacity: 0.18, child: TeamBadge(g.awayLogo, size: 150))),
          Padding(
            padding: const EdgeInsets.fromLTRB(14, 12, 14, 14),
            child: Column(children: [
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 5),
                decoration: BoxDecoration(color: Colors.black.withValues(alpha: 0.35), borderRadius: BorderRadius.circular(20), border: Border.all(color: Colors.white24)),
                child: Row(mainAxisSize: MainAxisSize.min, children: [
                  leagueMark(g, size: 16),
                  const SizedBox(width: 7),
                  Flexible(
                    child: Text(g.league.toUpperCase(),
                        maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w700, letterSpacing: 0.4)),
                  ),
                  const SizedBox(width: 7),
                  Text(g.live ? '● LIVE' : post ? 'FINAL' : 'TODAY',
                      style: TextStyle(fontSize: 12, fontWeight: FontWeight.w800, color: g.live ? _red : Colors.white70)),
                ]),
              ),
              const SizedBox(height: 12),
              Row(crossAxisAlignment: CrossAxisAlignment.center, children: [
                side(g.home, g.homeLogo),
                Column(mainAxisSize: MainAxisSize.min, children: [
                  Text(scores ? '${g.homeScore} — ${g.awayScore}' : 'VS',
                      style: TextStyle(fontSize: scores ? 42 : 30, fontWeight: FontWeight.w800, letterSpacing: -0.5, color: scores ? Colors.white : Colors.white70)),
                  Text(g.live ? clockOf(g).replaceAll(' • ', ' · ') : post ? 'Final' : timeOf(g),
                      style: const TextStyle(fontSize: 14, fontWeight: FontWeight.w600, color: _orange)),
                ]),
                side(g.away, g.awayLogo),
              ]),
              const Spacer(),
              if (on.isNotEmpty)
                Padding(
                  padding: const EdgeInsets.only(bottom: 10),
                  child: Text(g.live ? '$on  |  Live now' : on, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 13, color: Colors.white70)),
                ),
              Row(mainAxisAlignment: MainAxisAlignment.center, children: [
                Material(
                  color: _orange,
                  borderRadius: BorderRadius.circular(22),
                  child: InkWell(
                    borderRadius: BorderRadius.circular(22),
                    onTap: widget.open,
                    child: Padding(
                      padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 9),
                      child: Row(mainAxisSize: MainAxisSize.min, children: [
                        Icon(post ? Icons.bar_chart_rounded : Icons.play_arrow_rounded, size: 19),
                        const SizedBox(width: 6),
                        Text(g.live ? 'Watch now' : post ? 'See the game' : 'Open the game', style: const TextStyle(fontSize: 14.5, fontWeight: FontWeight.w700)),
                      ]),
                    ),
                  ),
                ),
              ]),
            ]),
          ),
        ]),
      ),
    );
  }
}

/// A live game, small: the competition and LIVE, both crests either side of the score, the minute, where it's
/// on and Watch.
class LiveSportCard extends StatefulWidget {
  final Game g;
  final VoidCallback open;
  const LiveSportCard(this.g, {required this.open, super.key});
  @override
  State<LiveSportCard> createState() => _LiveSportCardState();
}

class _LiveSportCardState extends State<LiveSportCard> with _Channel<LiveSportCard> {
  @override
  Widget build(BuildContext context) {
    final g = widget.g;
    final on = channelOf(g);
    final scores = g.state != 'pre' && g.homeScore.isNotEmpty;
    Widget side(String name, String logo) => SizedBox(
          width: 66,
          child: Column(children: [
            TeamBadge(logo, size: 30),
            const SizedBox(height: 4),
            Text(name.split(' ').last, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 11.5, color: Colors.white70)),
          ]),
        );
    return GestureDetector(
      onTap: widget.open,
      child: Container(
        width: 250,
        padding: const EdgeInsets.fromLTRB(12, 10, 12, 8),
        decoration: BoxDecoration(color: _tile, borderRadius: BorderRadius.circular(14), border: Border.all(color: Colors.white12)),
        child: Column(children: [
          Row(children: [
            leagueMark(g, size: 16),
            const SizedBox(width: 6),
            Expanded(child: Text(g.league, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 12.5, color: Colors.white70, fontWeight: FontWeight.w600))),
            if (g.live)
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 1.5),
                decoration: BoxDecoration(color: _red, borderRadius: BorderRadius.circular(5)),
                child: const Text('● LIVE', style: TextStyle(fontSize: 9.5, fontWeight: FontWeight.w800)),
              ),
          ]),
          const SizedBox(height: 8),
          Row(children: [
            side(g.home, g.homeLogo),
            Expanded(
              child: Column(children: [
                Text(scores ? '${g.homeScore} — ${g.awayScore}' : 'VS', maxLines: 1, style: const TextStyle(fontSize: 20, fontWeight: FontWeight.w800)),
                Text(g.live ? clockOf(g).replaceAll(' • ', ' · ') : timeOf(g),
                    maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 11, color: Colors.white60)),
              ]),
            ),
            side(g.away, g.awayLogo),
          ]),
          const Spacer(),
          Container(height: 1, color: Colors.white10),
          const SizedBox(height: 6),
          Row(children: [
            Expanded(child: Text(on, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 11.5, fontWeight: FontWeight.w700))),
            Material(
              color: Colors.white.withValues(alpha: 0.08),
              borderRadius: BorderRadius.circular(8),
              child: InkWell(
                borderRadius: BorderRadius.circular(8),
                onTap: widget.open,
                child: const Padding(
                  padding: EdgeInsets.symmetric(horizontal: 9, vertical: 4),
                  child: Row(mainAxisSize: MainAxisSize.min, children: [
                    Icon(Icons.play_arrow_rounded, size: 15),
                    SizedBox(width: 3),
                    Text('Watch', style: TextStyle(fontSize: 12, fontWeight: FontWeight.w600)),
                  ]),
                ),
              ),
            ),
          ]),
        ]),
      ),
    );
  }
}
