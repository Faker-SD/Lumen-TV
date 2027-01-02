import 'dart:async';

import 'package:flutter/material.dart';

import 'game_menu.dart';
import 'sports.dart';
import 'sports_board.dart' show teamColor;
import 'sports_brain.dart';
import 'ui.dart';
import 'net_image.dart';

// Sports' new look on the phone and the iPad (the owner, 2026-12-07, from his picture): the game that matters most
// large at the top, the other live ones as cards with a Watch key, the rest after, the finished ones folded.

const _card = Color(0xFF15171F);
const _red = Color(0xFFE5304A);

/// How much a competition matters, for the large game: the big leagues first, a close live game a little more.
int gameWeight(Game g) {
  final l = g.league.toLowerCase();
  var w = 40;
  const top = {
    'nfl': 100,
    'champions league': 96,
    'nba': 92,
    'premier league': 90,
    'laliga': 86,
    'la liga': 86,
    'world cup': 99,
    'mlb': 82,
    'nhl': 76,
    'serie a': 78,
    'bundesliga': 77,
    'ligue 1': 74,
    'liga mx': 74,
    'mls': 72,
    'europa league': 80,
    'ufc': 70,
    'formula 1': 70,
    'college football': 68,
    'ncaa': 60,
  };
  for (final e in top.entries) {
    if (l.contains(e.key)) w = w < e.value ? e.value : w;
  }
  if (g.live) {
    w += 20;
    final a = int.tryParse(g.homeScore), b = int.tryParse(g.awayScore);
    if (a != null && b != null) {
      final gap = (a - b).abs();
      final close = g.sport == 'Basketball' ? gap <= 8 : gap <= 1;
      if (close) w += 8;
    }
  }
  return w;
}

/// The large game's choices: a game of a team followed that isn't over, alone (live first, then the next); else the live games
/// by weight, by turns; else the next ones by weight.
/// [order]: the owner's order of leagues and sports, as the list under it (the owner, 2026-12-13: after Madrid,
/// only NFL games came up top); by weight without it.
List<Game> featuredChoices(List<Game> games, bool Function(Game) follows, [int Function(Game, Game)? order]) {
  // a followed team's game stays up top only while it is on or still to come (the owner, 2026-12-12)
  // games on now turn up here one after another, a followed team's first; a followed team's game still to come
  // waits till they're over (the owner, 2026-12-13: Madrid at 2 PM stood alone while 14 were on)
  final live = games.where((g) => g.live && g.homeId.isNotEmpty).toList()
    ..sort((a, b) => follows(a) != follows(b) ? (follows(a) ? -1 : 1) : (order != null ? order(a, b) : gameWeight(b) - gameWeight(a)));
  // then every game still to come, in the owner's league order (time when no order), live ones always first; none
  // live, all of them (the owner, 2026-12-14: one game alone there when 20 were coming)
  int byOrder(Game a, Game b) {
    final o = order != null ? order(a, b) : gameWeight(b) - gameWeight(a);
    return o != 0 ? o : a.startMs - b.startMs;
  }
  final next = games.where((g) => g.state == 'pre' && g.homeId.isNotEmpty).toList()
    ..sort((a, b) => follows(a) != follows(b) ? (follows(a) ? -1 : 1) : byOrder(a, b));
  if (live.isNotEmpty || next.isNotEmpty) return [...live, ...next].take(12).toList();
  // the day over: every result, the big competitions first (the owner, 2026-12-07)
  return games.where((g) => g.state == 'post' && g.homeId.isNotEmpty).toList()..sort((a, b) => gameWeight(b) - gameWeight(a));
}

/// The clock as the picture has it: "4th • 5:19" rather than "5:19 - 4th".
String clockOf(Game g) {
  final p = g.clock.split(' - ');
  return p.length == 2 ? '${p[1]} • ${p[0]}' : g.clock;
}

String timeOf(Game g) {
  if (g.startMs == 0) return g.clock;
  final t = DateTime.fromMillisecondsSinceEpoch(g.startMs);
  final h = t.hour % 12 == 0 ? 12 : t.hour % 12;
  return '$h:${'${t.minute}'.padLeft(2, '0')} ${t.hour < 12 ? 'AM' : 'PM'}';
}

Widget liveBadge({double size = 10}) => Container(
      padding: const EdgeInsets.symmetric(horizontal: 5, vertical: 1.5),
      decoration: BoxDecoration(color: _red, borderRadius: BorderRadius.circular(5)),
      child: Text('LIVE', style: TextStyle(fontSize: size, fontWeight: FontWeight.w700, letterSpacing: 0.3)),
    );

/// How far a live game is, 0–1.
double progressOf(Game g) {
  final m = RegExp(r"^(\d+)'").firstMatch(g.clock);
  if (m != null) return (int.parse(m.group(1)!) / 90).clamp(0.04, 1.0);
  final c = g.clock.toLowerCase();
  if (c.contains('ht') || c.contains('half')) return 0.5;
  final q = RegExp(r'(\d)(st|nd|rd|th)').firstMatch(c);
  if (q != null) return (int.parse(q.group(1)!) / 4).clamp(0.1, 1.0);
  return 0.5;
}

/// The competition's badge (Champions League, Premier League…); its sport's mark when the scoreboard has none.
Widget leagueMark(Game g, {double size = 16}) {
  final mark = Icon(sportIcons[g.sport] ?? Icons.sports_rounded, size: size * 0.8, color: Ink2.accent);
  return SizedBox(
    width: size,
    height: size,
    child: g.leagueLogo.isEmpty ? Center(child: mark) : netImage(g.leagueLogo, fit: BoxFit.contain, errorBuilder: (_, __, ___) => Center(child: mark)),
  );
}

/// The large games, one at a time: dragged sideways to see the next, and moving on by itself every 8 s until a
/// finger moves them (the owner, 2026-12-07). The games stay in the lists under it too.
class Spotlight extends StatefulWidget {
  final List<Game> games;
  final void Function(Game) open;
  final bool Function(Game) mine;
  const Spotlight(this.games, {required this.open, required this.mine, super.key});
  @override
  State<Spotlight> createState() => _SpotlightState();
}

class _SpotlightState extends State<Spotlight> {
  final _pages = PageController();
  Timer? _turn;
  int _at = 0;
  bool _held = false;

  @override
  void initState() {
    super.initState();
    _turn = Timer.periodic(const Duration(seconds: 8), (_) {
      final n = widget.games.length;
      if (_held || n < 2 || !_pages.hasClients || !mounted) return;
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
    final l = widget.games;
    if (_at >= l.length) _at = 0;
    return Column(children: [
      SizedBox(
        height: 190,
        child: NotificationListener<ScrollStartNotification>(
          onNotification: (n) {
            if (n.dragDetails != null) _held = true;
            return false;
          },
          child: PageView.builder(
            controller: _pages,
            itemCount: l.length,
            onPageChanged: (i) => setState(() => _at = i),
            itemBuilder: (_, i) => Padding(
              padding: const EdgeInsets.symmetric(horizontal: 14),
              child: Align(alignment: Alignment.topCenter, child: FeaturedCard(l[i], mine: widget.mine(l[i]), open: () => widget.open(l[i]))),
            ),
          ),
        ),
      ),
      if (l.length > 1)
        Padding(
          padding: const EdgeInsets.only(top: 6),
          // always the little orange dashes, never "1 / 12" (the owner, 2026-12-14)
          child: Row(mainAxisAlignment: MainAxisAlignment.center, children: [
                  for (var i = 0; i < l.length; i++)
                    AnimatedContainer(
                      duration: const Duration(milliseconds: 200),
                      width: i == _at ? 16 : 6,
                      height: 6,
                      margin: const EdgeInsets.symmetric(horizontal: 2.5),
                      decoration: BoxDecoration(color: i == _at ? Ink2.accent : Colors.white24, borderRadius: BorderRadius.circular(3)),
                    ),
                ]),
        ),
    ]);
  }
}

/// The large game: both crests, the score large between them, and Watch.
class FeaturedCard extends StatelessWidget {
  final Game g;
  final VoidCallback open;
  final bool mine;
  const FeaturedCard(this.g, {required this.open, this.mine = false, super.key});

  Widget _team(String name, String short, String logo, String record) => Column(mainAxisSize: MainAxisSize.min, children: [
        TeamBadge(logo, size: 44),
        const SizedBox(height: 5),
        Text(name.split(' ').last,
            maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w600, letterSpacing: -0.1)),
        if (record.isNotEmpty) Text(record, style: const TextStyle(fontSize: 11, color: Colors.white54, fontWeight: FontWeight.w500)),
      ]);

  @override
  Widget build(BuildContext context) {
    final scores = g.state != 'pre' && g.homeScore.isNotEmpty;
    final h = int.tryParse(g.homeScore) ?? 0, a = int.tryParse(g.awayScore) ?? 0;
    final hc = teamColor(g.homeColor, const Color(0xFF1F6F8B)), ac = teamColor(g.awayColor, const Color(0xFF8B1F3A));
    final top = [
      g.league,
      if (g.live && g.clock.isNotEmpty) clockOf(g),
      if (g.state == 'pre') timeOf(g),
      if (g.state == 'post') 'Final',
    ].join(' • ');
    return GestureDetector(
      onTap: open, onLongPress: () => gameMenu(context, g, open),
      child: Container(
        padding: const EdgeInsets.fromLTRB(12, 10, 12, 12),
        decoration: BoxDecoration(
          borderRadius: BorderRadius.circular(18),
          border: Border.all(color: Colors.white.withValues(alpha: 0.10)),
          boxShadow: [BoxShadow(color: Colors.black.withValues(alpha: 0.4), blurRadius: 12)],
          // each side's colour from its edge, as in the picture
          gradient: LinearGradient(colors: [
            Color.lerp(hc, const Color(0xFF14151C), 0.45)!,
            const Color(0xFF17181F),
            Color.lerp(ac, const Color(0xFF14151C), 0.45)!,
          ], stops: const [
            0,
            0.5,
            1
          ]),
        ),
        child: Column(children: [
          Row(children: [
            leagueMark(g, size: 28),
            const SizedBox(width: 6),
            Flexible(
                child: Text(top,
                    maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 11.5, fontWeight: FontWeight.w600, color: Colors.white70))),
            if (g.live) ...[const SizedBox(width: 6), liveBadge(size: 9.5)],
            if (mine) ...[const SizedBox(width: 6), Icon(Icons.star_rounded, size: 14, color: Ink2.accent)],
          ]),
          const SizedBox(height: 8),
          Row(children: [
            Expanded(child: _team(g.home, g.homeShort, g.homeLogo, g.homeRecord)),
            Text(scores ? g.homeScore : '',
                style: TextStyle(fontSize: 32, fontWeight: FontWeight.w600, letterSpacing: -0.5, color: scores && h < a ? Colors.white60 : Colors.white)),
            Padding(
              padding: const EdgeInsets.symmetric(horizontal: 12),
              child: Column(children: [
                Container(
                  width: 26,
                  height: 26,
                  alignment: Alignment.center,
                  decoration: BoxDecoration(shape: BoxShape.circle, border: Border.all(color: Colors.white24)),
                  child: const Text('VS', style: TextStyle(fontSize: 8.5, fontWeight: FontWeight.w600, color: Colors.white54)),
                ),
                if (g.live) ...[
                  const SizedBox(height: 6),
                  SizedBox(
                    width: 34,
                    child: ClipRRect(
                      borderRadius: BorderRadius.circular(2),
                      child: LinearProgressIndicator(
                          value: progressOf(g), minHeight: 3, backgroundColor: Colors.white24, valueColor: AlwaysStoppedAnimation(Ink2.accent)),
                    ),
                  ),
                ],
              ]),
            ),
            Text(scores ? g.awayScore : '',
                style: TextStyle(fontSize: 32, fontWeight: FontWeight.w600, letterSpacing: -0.5, color: scores && a < h ? Colors.white60 : Colors.white)),
            Expanded(child: _team(g.away, g.awayShort, g.awayLogo, g.awayRecord)),
          ]),
          const SizedBox(height: 12),
          Container(
            decoration: BoxDecoration(
              borderRadius: BorderRadius.circular(11),
              gradient: const LinearGradient(colors: [Color(0xFFFF7A3D), Color(0xFFFF5A1F)]),
              boxShadow: [BoxShadow(color: Ink2.accent.withValues(alpha: 0.35), blurRadius: 10)],
            ),
            child: Material(
              color: Colors.transparent,
              borderRadius: BorderRadius.circular(11),
              child: InkWell(
                borderRadius: BorderRadius.circular(11),
                onTap: open,
                child: Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
                  child: Row(children: [
                    Icon(g.live ? Icons.desktop_windows_outlined : Icons.play_arrow_rounded, size: 16),
                    const SizedBox(width: 8),
                    Expanded(
                      child: Text(
                          g.live
                              ? 'WATCH LIVE NOW'
                              : g.state == 'pre'
                                  ? 'STARTS ${timeOf(g)}'
                                  : 'SEE THE GAME',
                          style: const TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700, letterSpacing: 0.3)),
                    ),
                    Container(
                      padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 3),
                      decoration: BoxDecoration(
                          color: Colors.white.withValues(alpha: 0.12),
                          borderRadius: BorderRadius.circular(6),
                          border: Border.all(color: Colors.white.withValues(alpha: 0.3))),
                      child: const Row(mainAxisSize: MainAxisSize.min, children: [
                        Icon(Icons.bar_chart_rounded, size: 12),
                        SizedBox(width: 3),
                        Text('Stats', style: TextStyle(fontSize: 11, fontWeight: FontWeight.w600)),
                      ]),
                    ),
                  ]),
                ),
              ),
            ),
          ),
        ]),
      ),
    );
  }
}

/// A game as a card: a colour strip for each side at the left, crest, name, record, score; where it stands and
/// Watch at the right.
class GameRowCard extends StatelessWidget {
  final Game g;
  final VoidCallback open;
  const GameRowCard(this.g, {required this.open, super.key});

  Widget _side(String name, String logo, String record, String score, bool dim) => Padding(
        padding: const EdgeInsets.symmetric(vertical: 4),
        child: Row(children: [
          TeamBadge(logo, size: 24),
          const SizedBox(width: 9),
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w600, letterSpacing: -0.1)),
              if (record.isNotEmpty) Text(record, style: const TextStyle(fontSize: 10.5, color: Colors.white54, fontWeight: FontWeight.w500)),
            ]),
          ),
          Text(score,
              style: TextStyle(
                  fontSize: 19, fontWeight: FontWeight.w600, color: dim ? Colors.white60 : Colors.white, fontFeatures: const [FontFeature.tabularFigures()])),
        ]),
      );

  @override
  Widget build(BuildContext context) {
    final scores = g.state != 'pre' && g.homeScore.isNotEmpty;
    final h = int.tryParse(g.homeScore) ?? 0, a = int.tryParse(g.awayScore) ?? 0;
    final post = g.state == 'post';
    return Padding(
      padding: const EdgeInsets.fromLTRB(14, 0, 14, 9),
      child: GestureDetector(
        onTap: open, onLongPress: () => gameMenu(context, g, open),
        child: ClipRRect(
          borderRadius: BorderRadius.circular(14),
          child: Container(
            decoration: BoxDecoration(color: _card, borderRadius: BorderRadius.circular(14), border: Border.all(color: Colors.white.withValues(alpha: 0.08))),
            child: IntrinsicHeight(
              child: Row(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                Column(children: [
                  Expanded(child: Container(width: 3, color: teamColor(g.homeColor, const Color(0xFF2A3350)))),
                  Expanded(child: Container(width: 3, color: teamColor(g.awayColor, const Color(0xFF4A2440)))),
                ]),
                Expanded(
                  child: Padding(
                    padding: const EdgeInsets.fromLTRB(10, 7, 10, 7),
                    child: Column(mainAxisAlignment: MainAxisAlignment.center, children: [
                      _side(g.home, g.homeLogo, g.homeRecord, scores ? g.homeScore : '', post && h < a),
                      _side(g.away, g.awayLogo, g.awayRecord, scores ? g.awayScore : '', post && a < h),
                    ]),
                  ),
                ),
                Container(width: 1, margin: const EdgeInsets.symmetric(vertical: 10), color: Colors.white12),
                SizedBox(
                  width: 112,
                  child: Padding(
                    padding: const EdgeInsets.fromLTRB(10, 9, 10, 9),
                    child: Column(mainAxisAlignment: MainAxisAlignment.spaceBetween, crossAxisAlignment: CrossAxisAlignment.end, children: [
                      Row(mainAxisAlignment: MainAxisAlignment.end, children: [
                        Flexible(
                          child: Text(
                              g.live
                                  ? clockOf(g)
                                  : post
                                      ? 'Final'
                                      : timeOf(g),
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              textAlign: TextAlign.end,
                              style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w600)),
                        ),
                        if (g.live) ...[const SizedBox(width: 5), liveBadge(size: 8.5)],
                      ]),
                      const SizedBox(height: 3),
                      Row(mainAxisAlignment: MainAxisAlignment.end, children: [
                        leagueMark(g, size: 24),
                        const SizedBox(width: 5),
                        Flexible(
                          child: Text(g.league,
                              maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 10.5, color: Colors.white60, fontWeight: FontWeight.w600)),
                        ),
                      ]),
                      const SizedBox(height: 6),
                      OutlinedButton.icon(
                        onPressed: open,
                        icon: Icon(post ? Icons.bar_chart_rounded : Icons.play_arrow_rounded, size: 14),
                        label: Text(
                            post
                                ? 'Details'
                                : g.live
                                    ? 'Watch'
                                    : 'Open',
                            style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w600)),
                        style: OutlinedButton.styleFrom(
                          foregroundColor: Colors.white,
                          backgroundColor: Colors.white.withValues(alpha: 0.04),
                          side: const BorderSide(color: Colors.white24),
                          minimumSize: const Size(double.infinity, 27),
                          tapTargetSize: MaterialTapTargetSize.shrinkWrap,
                          padding: EdgeInsets.zero,
                          shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(8)),
                        ),
                      ),
                    ]),
                  ),
                ),
              ]),
            ),
          ),
        ),
      ),
    );
  }
}

/// A game small, for the grid: both sides on two lines, where it stands under.
class GameTile extends StatelessWidget {
  final Game g;
  final VoidCallback open;
  const GameTile(this.g, {required this.open, super.key});

  Widget _line(String name, String logo, String score, Color c) => Row(children: [
        Container(width: 3, height: 20, decoration: BoxDecoration(color: c, borderRadius: BorderRadius.circular(2))),
        const SizedBox(width: 7),
        TeamBadge(logo, size: 20),
        const SizedBox(width: 7),
        Expanded(child: Text(name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 12.5, fontWeight: FontWeight.w600))),
        Text(score, style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w600)),
      ]);

  @override
  Widget build(BuildContext context) {
    final scores = g.state != 'pre' && g.homeScore.isNotEmpty;
    return GestureDetector(
      onTap: open, onLongPress: () => gameMenu(context, g, open),
      child: Container(
        padding: const EdgeInsets.all(10),
        decoration: BoxDecoration(color: _card, borderRadius: BorderRadius.circular(14), border: Border.all(color: Colors.white.withValues(alpha: 0.08))),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          _line(g.homeShort.isNotEmpty ? g.homeShort : g.home, g.homeLogo, scores ? g.homeScore : '', teamColor(g.homeColor, const Color(0xFF2A3350))),
          const SizedBox(height: 8),
          _line(g.awayShort.isNotEmpty ? g.awayShort : g.away, g.awayLogo, scores ? g.awayScore : '', teamColor(g.awayColor, const Color(0xFF4A2440))),
          const SizedBox(height: 10),
          Row(children: [
            leagueMark(g, size: 22),
            const SizedBox(width: 6),
            if (g.live) ...[liveBadge(size: 9.5), const SizedBox(width: 6)],
            Expanded(
              child: Text(
                  g.live
                      ? clockOf(g)
                      : g.state == 'post'
                          ? 'Final'
                          : timeOf(g),
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w600, color: Colors.white70)),
            ),
          ]),
        ]),
      ),
    );
  }
}
