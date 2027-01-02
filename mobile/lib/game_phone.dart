import 'package:flutter/material.dart';

import 'game_menu.dart';
import 'game_row_look.dart';
import 'match_info.dart' show MatchInfo;
import 'prefs.dart';
import 'team_page.dart';
import 'sports.dart';
import 'sports_board.dart';
import 'sports_brain.dart';

/// The game's score as on the TV and the PC, for a phone's game page: the two sides one over the other, each in its
/// colour fading right, its crest, name and score; the competition's badge and the minute at the right. Hold a
/// crest to follow its team (the owner, 2026-12-06).
class GameScoreCard extends StatelessWidget {
  final Game g;
  final VoidCallback? onLeague;

  /// What happened in it: who scored shows under each side.
  final MatchInfo? info;
  const GameScoreCard(this.g, {this.onLeague, this.info, super.key});

  @override
  Widget build(BuildContext context) {
    final scores = g.state != 'pre' && g.homeScore.isNotEmpty && AppPrefs.i.liveScores;
    final goals = scores ? scorersOf(info, g) : ('', '');
    final when = g.live
        ? (g.clock.isEmpty ? 'LIVE' : g.clock)
        : g.state == 'post'
            ? (g.clock.isEmpty ? 'FT' : g.clock)
            : (g.startMs > 0 ? clockOf(g.startMs) : g.clock);
    if (rowLook) {
      return ListenableBuilder(
        listenable: Sports.i,
        builder: (context, _) => DarkGameCard(
          g,
          margin: const EdgeInsets.fromLTRB(12, 10, 12, 4),
          onHold: (home) => _follow(context, home ? g.homeId : g.awayId, home ? g.home : g.away, home ? g.homeLogo : g.awayLogo),
          // a team's name: its page, its games to come and all (the owner, 2026-12-12)
          onSide: (home) => _team(context, home),
          under: (home) => (home ? goals.$1 : goals.$2).isEmpty ? null : GoalsLine(home ? goals.$1 : goals.$2),
          extra: (home) {
            final id = home ? g.homeId : g.awayId;
            return id.isNotEmpty && Sports.i.teams.containsKey(id)
                ? const Padding(padding: EdgeInsets.only(left: 6), child: Icon(Icons.star_rounded, size: 16, color: Color(0xFFE6B450)))
                : null;
          },
        ),
      );
    }
    return ListenableBuilder(
      listenable: Sports.i,
      builder: (context, _) => Container(
        margin: const EdgeInsets.fromLTRB(12, 10, 12, 4),
        clipBehavior: Clip.antiAlias,
        decoration: BoxDecoration(
          color: const Color(0xFF161A2E),
          borderRadius: BorderRadius.circular(14),
          border: Border.all(color: const Color(0x8CFFFFFF), width: 1.2),
        ),
        child: IntrinsicHeight(
          child: Row(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
            Expanded(
              child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                _side(context, g.homeId, g.home, g.homeLogo, g.homeColor, scores ? g.homeScore : '', const Color(0xFF2A3350), goals.$1),
                _side(context, g.awayId, g.away, g.awayLogo, g.awayColor, scores ? g.awayScore : '', const Color(0xFF4A2440), goals.$2),
              ]),
            ),
            GestureDetector(
              onTap: onLeague,
              child: Container(
                width: 92,
                color: const Color(0xFF10131F),
                padding: const EdgeInsets.symmetric(horizontal: 6),
                child: Column(mainAxisAlignment: MainAxisAlignment.center, children: [
                  if (g.leagueLogo.isNotEmpty) TeamBadge(g.leagueLogo, size: 26) else const Icon(Icons.emoji_events_outlined, size: 22, color: Colors.white54),
                  const SizedBox(height: 4),
                  Text(when,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: TextStyle(fontSize: 15, fontWeight: FontWeight.w800, color: g.live ? const Color(0xFFFF5A5F) : Colors.white)),
                  if (g.live) const Text('LIVE', style: TextStyle(fontSize: 10, letterSpacing: 1.2, fontWeight: FontWeight.w700, color: Color(0xFFFF5A5F))),
                ]),
              ),
            ),
          ]),
        ),
      ),
    );
  }

  void _team(BuildContext context, bool home) {
    final id = home ? g.homeId : g.awayId;
    if (id.isEmpty || g.path.isEmpty) return;
    Navigator.of(context).push(MaterialPageRoute(
        builder: (_) => TeamPage(id: id, name: home ? g.home : g.away, logo: home ? g.homeLogo : g.awayLogo, path: g.path, league: g.league)));
  }

  void _follow(BuildContext context, String id, String name, String logo) {
    if (id.isEmpty) return;
    final followed = Sports.i.teams.containsKey(id);
    Sports.i.follow(id, name, logo, !followed, path: g.path);
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(followed ? 'Not following $name.' : 'Following $name: its games come first.')));
  }

  Widget _side(BuildContext context, String id, String name, String logo, String hex, String score, Color fallback, String goals) {
    final followed = id.isNotEmpty && Sports.i.teams.containsKey(id);
    return GestureDetector(
      onTap: id.isEmpty ? null : () => _team(context, id == g.homeId),
      onLongPress: id.isEmpty ? null : () => _follow(context, id, name, logo),
      child: Container(
        constraints: const BoxConstraints(minHeight: 46),
        padding: EdgeInsets.fromLTRB(10, goals.isEmpty ? 0 : 6, 8, goals.isEmpty ? 0 : 6),
        decoration: BoxDecoration(gradient: fadeOf(teamColor(hex, fallback))),
        child: Row(children: [
          TeamBadge(logo, size: 28),
          const SizedBox(width: 10),
          Expanded(
            child: Column(mainAxisSize: MainAxisSize.min, children: [
              Row(children: [
                Flexible(child: Text(name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700))),
                if (followed) const Padding(padding: EdgeInsets.only(left: 6), child: Icon(Icons.star_rounded, size: 16, color: Color(0xFFE6B450))),
              ]),
              if (goals.isNotEmpty) GoalsLine(goals),
            ]),
          ),
          // the same width and figures for both sides, so the two scores sit one over the other
          // room for a basketball score (112) on one line, smaller if it must (the owner, 2026-12-15: it broke in two)
          SizedBox(
            width: 58,
            child: FittedBox(
              fit: BoxFit.scaleDown,
              child: Text(score, maxLines: 1, textAlign: TextAlign.center, style: const TextStyle(fontSize: 24, fontWeight: FontWeight.w800, fontFeatures: [FontFeature.tabularFigures()])),
            ),
          ),
        ]),
      ),
    );
  }
}

/// The other games on now as small cards across, as the strip on the PC's game page.
class MiniGameStrip extends StatelessWidget {
  final List<Game> games;
  final void Function(Game) open;
  const MiniGameStrip(this.games, this.open, {super.key});

  @override
  Widget build(BuildContext context) => Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        const Padding(
          padding: EdgeInsets.fromLTRB(20, 18, 20, 8),
          child: Text('ALSO ON NOW', style: TextStyle(color: Colors.white54, fontSize: 12, letterSpacing: 1.6, fontWeight: FontWeight.w700)),
        ),
        SizedBox(
          height: rowLook ? 84 : 70,
          child: ListView.separated(
            scrollDirection: Axis.horizontal,
            padding: const EdgeInsets.symmetric(horizontal: 12),
            itemCount: games.length,
            separatorBuilder: (_, __) => const SizedBox(width: 8),
            itemBuilder: (c, k) => rowLook && games[k].home.isNotEmpty ? DarkGameCard(games[k], scale: 0.72, width: 250, onTap: () => open(games[k])) : _mini(games[k]),
          ),
        ),
      ]);

  Widget _mini(Game g) {
    final scores = g.state != 'pre' && g.homeScore.isNotEmpty && AppPrefs.i.liveScores;
    Widget side(String name, String logo, String hex, String score, Color fb) => Expanded(
          child: Container(
            padding: const EdgeInsets.symmetric(horizontal: 8),
            decoration: BoxDecoration(gradient: fadeOf(teamColor(hex, fb))),
            child: Row(children: [
              TeamBadge(logo, size: 18),
              const SizedBox(width: 6),
              Expanded(child: Text(name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w700))),
              SizedBox(width: 26, child: FittedBox(fit: BoxFit.scaleDown, child: Text(score, maxLines: 1, style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w800, fontFeatures: [FontFeature.tabularFigures()])))),
            ]),
          ),
        );
    return GestureDetector(
      onTap: () => open(g),
      child: Container(
        width: 220,
        clipBehavior: Clip.antiAlias,
        decoration: BoxDecoration(
          color: const Color(0xFF161A2E),
          borderRadius: BorderRadius.circular(10),
          border: Border.all(color: const Color(0x8CFFFFFF), width: 1),
        ),
        child: Row(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
              side(g.home, g.homeLogo, g.homeColor, scores ? g.homeScore : '', const Color(0xFF2A3350)),
              side(g.away, g.awayLogo, g.awayColor, scores ? g.awayScore : '', const Color(0xFF4A2440)),
            ]),
          ),
          Container(
            width: 52,
            color: const Color(0xFF10131F),
            alignment: Alignment.center,
            child: Text(g.clock, maxLines: 2, textAlign: TextAlign.center, style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w800, color: Color(0xFFFF5A5F))),
          ),
        ]),
      ),
    );
  }
}
