import 'package:flutter/material.dart';

import 'sports.dart';
import 'sports_board.dart' show teamColor;
import 'sports_brain.dart';
import 'ui.dart';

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

/// The large game's choices: a game of a team followed, alone (live first, then the next); else the live games
/// by weight, by turns; else the next ones by weight.
List<Game> featuredChoices(List<Game> games, bool Function(Game) follows) {
  final mine = games.where(follows).toList()
    ..sort((a, b) => a.live != b.live ? (a.live ? -1 : 1) : (a.state == 'post') != (b.state == 'post') ? (a.state == 'post' ? 1 : -1) : a.startMs - b.startMs);
  if (mine.isNotEmpty) return [mine.first];
  final live = games.where((g) => g.live && g.homeId.isNotEmpty).toList()..sort((a, b) => gameWeight(b) - gameWeight(a));
  if (live.isNotEmpty) return live.take(6).toList();
  final next = games.where((g) => g.state == 'pre' && g.homeId.isNotEmpty).toList()..sort((a, b) => gameWeight(b) - gameWeight(a));
  return next.take(3).toList();
}

String timeOf(Game g) {
  if (g.startMs == 0) return g.clock;
  final t = DateTime.fromMillisecondsSinceEpoch(g.startMs);
  final h = t.hour % 12 == 0 ? 12 : t.hour % 12;
  return '$h:${'${t.minute}'.padLeft(2, '0')} ${t.hour < 12 ? 'AM' : 'PM'}';
}

Widget liveBadge({double size = 11}) => Container(
      padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 2),
      decoration: BoxDecoration(color: _red, borderRadius: BorderRadius.circular(7)),
      child: Text('LIVE', style: TextStyle(fontSize: size, fontWeight: FontWeight.w900, letterSpacing: 0.4)),
    );

Widget _network(Game g, {double size = 13}) => g.networks.isEmpty
    ? const SizedBox()
    : Row(mainAxisSize: MainAxisSize.min, children: [
        Icon(Icons.tv_rounded, size: size + 2, color: Colors.white54),
        const SizedBox(width: 5),
        Flexible(child: Text(g.networks.first, maxLines: 1, overflow: TextOverflow.ellipsis, style: TextStyle(fontSize: size, color: Colors.white70, fontWeight: FontWeight.w600))),
      ]);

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

/// The large game: both crests, the score large between them, and Watch.
class FeaturedCard extends StatelessWidget {
  final Game g;
  final VoidCallback open;
  final bool mine;
  const FeaturedCard(this.g, {required this.open, this.mine = false, super.key});

  Widget _team(String name, String short, String logo, String record) => Column(mainAxisSize: MainAxisSize.min, children: [
        TeamBadge(logo, size: 64),
        const SizedBox(height: 8),
        Text(short.isNotEmpty && name.length > 14 ? short : name.split(' ').last,
            maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w800)),
        if (record.isNotEmpty) Text(record, style: const TextStyle(fontSize: 13, color: Colors.white60, fontWeight: FontWeight.w600)),
      ]);

  @override
  Widget build(BuildContext context) {
    final scores = g.state != 'pre' && g.homeScore.isNotEmpty;
    final h = int.tryParse(g.homeScore) ?? 0, a = int.tryParse(g.awayScore) ?? 0;
    final hc = teamColor(g.homeColor, const Color(0xFF1F6F8B)), ac = teamColor(g.awayColor, const Color(0xFF8B1F3A));
    final top = [
      g.league,
      if (g.live && g.clock.isNotEmpty) g.clock,
      if (g.state == 'pre') timeOf(g),
      if (g.state == 'post') 'Final',
    ].join(' • ');
    return GestureDetector(
      onTap: open,
      child: Container(
        padding: const EdgeInsets.fromLTRB(16, 14, 16, 16),
        decoration: BoxDecoration(
          borderRadius: BorderRadius.circular(24),
          border: Border.all(color: Colors.white.withValues(alpha: 0.10)),
          gradient: LinearGradient(colors: [
            Color.lerp(hc, Colors.black, 0.55)!,
            const Color(0xFF14151C),
            Color.lerp(ac, Colors.black, 0.55)!,
          ], stops: const [0, 0.5, 1]),
        ),
        child: Column(children: [
          Row(children: [
            Icon(sportIcons[g.sport] ?? Icons.sports_rounded, size: 18, color: Ink2.accent),
            const SizedBox(width: 6),
            Flexible(child: Text(top, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 14, fontWeight: FontWeight.w700, color: Colors.white70))),
            if (g.live) ...[const SizedBox(width: 8), liveBadge()],
            if (mine) ...[const SizedBox(width: 8), const Icon(Icons.star_rounded, size: 18, color: Ink2.accent)],
            const Spacer(),
            if (g.networks.isNotEmpty)
              Container(
                constraints: const BoxConstraints(maxWidth: 150),
                padding: const EdgeInsets.symmetric(horizontal: 9, vertical: 4),
                decoration: BoxDecoration(borderRadius: BorderRadius.circular(10), border: Border.all(color: Colors.white24)),
                child: _network(g, size: 12),
              ),
          ]),
          const SizedBox(height: 14),
          Row(children: [
            Expanded(child: _team(g.home, g.homeShort, g.homeLogo, g.homeRecord)),
            Text(scores ? g.homeScore : '', style: TextStyle(fontSize: 42, fontWeight: FontWeight.w900, color: scores && h < a ? Colors.white60 : Colors.white)),
            Padding(
              padding: const EdgeInsets.symmetric(horizontal: 10),
              child: Column(children: [
                Container(
                  width: 38,
                  height: 38,
                  alignment: Alignment.center,
                  decoration: BoxDecoration(shape: BoxShape.circle, border: Border.all(color: Colors.white24)),
                  child: const Text('VS', style: TextStyle(fontSize: 12, fontWeight: FontWeight.w800, color: Colors.white60)),
                ),
                if (g.live) ...[
                  const SizedBox(height: 8),
                  SizedBox(
                    width: 50,
                    child: ClipRRect(
                      borderRadius: BorderRadius.circular(3),
                      child: LinearProgressIndicator(value: progressOf(g), minHeight: 5, backgroundColor: Colors.white24, valueColor: const AlwaysStoppedAnimation(Ink2.accent)),
                    ),
                  ),
                ],
              ]),
            ),
            Text(scores ? g.awayScore : '', style: TextStyle(fontSize: 42, fontWeight: FontWeight.w900, color: scores && a < h ? Colors.white60 : Colors.white)),
            Expanded(child: _team(g.away, g.awayShort, g.awayLogo, g.awayRecord)),
          ]),
          const SizedBox(height: 16),
          Material(
            color: Ink2.accent,
            borderRadius: BorderRadius.circular(16),
            child: InkWell(
              borderRadius: BorderRadius.circular(16),
              onTap: open,
              child: Padding(
                padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 14),
                child: Row(children: [
                  Icon(g.live ? Icons.live_tv_rounded : Icons.play_arrow_rounded, size: 22),
                  const SizedBox(width: 10),
                  Expanded(
                    child: Text(g.live ? 'WATCH LIVE NOW' : g.state == 'pre' ? 'STARTS ${timeOf(g)}' : 'SEE THE GAME',
                        style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w900, letterSpacing: 0.4)),
                  ),
                  Container(
                    padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
                    decoration: BoxDecoration(color: Colors.white.withValues(alpha: 0.16), borderRadius: BorderRadius.circular(10)),
                    child: const Row(mainAxisSize: MainAxisSize.min, children: [
                      Icon(Icons.bar_chart_rounded, size: 16),
                      SizedBox(width: 4),
                      Text('Stats', style: TextStyle(fontSize: 13, fontWeight: FontWeight.w700)),
                    ]),
                  ),
                ]),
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
        padding: const EdgeInsets.symmetric(vertical: 6),
        child: Row(children: [
          TeamBadge(logo, size: 34),
          const SizedBox(width: 12),
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w800)),
              if (record.isNotEmpty) Text(record, style: const TextStyle(fontSize: 12.5, color: Colors.white54, fontWeight: FontWeight.w600)),
            ]),
          ),
          Text(score, style: TextStyle(fontSize: 26, fontWeight: FontWeight.w900, color: dim ? Colors.white60 : Colors.white, fontFeatures: const [FontFeature.tabularFigures()])),
        ]),
      );

  @override
  Widget build(BuildContext context) {
    final scores = g.state != 'pre' && g.homeScore.isNotEmpty;
    final h = int.tryParse(g.homeScore) ?? 0, a = int.tryParse(g.awayScore) ?? 0;
    final post = g.state == 'post';
    return Padding(
      padding: const EdgeInsets.fromLTRB(14, 0, 14, 12),
      child: GestureDetector(
        onTap: open,
        child: ClipRRect(
          borderRadius: BorderRadius.circular(20),
          child: Container(
            decoration: BoxDecoration(color: _card, borderRadius: BorderRadius.circular(20), border: Border.all(color: Colors.white.withValues(alpha: 0.08))),
            child: IntrinsicHeight(
              child: Row(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                Column(children: [
                  Expanded(child: Container(width: 5, color: teamColor(g.homeColor, const Color(0xFF2A3350)))),
                  Expanded(child: Container(width: 5, color: teamColor(g.awayColor, const Color(0xFF4A2440)))),
                ]),
                Expanded(
                  child: Padding(
                    padding: const EdgeInsets.fromLTRB(12, 10, 10, 10),
                    child: Column(mainAxisAlignment: MainAxisAlignment.center, children: [
                      _side(g.home, g.homeLogo, g.homeRecord, scores ? g.homeScore : '', post && h < a),
                      _side(g.away, g.awayLogo, g.awayRecord, scores ? g.awayScore : '', post && a < h),
                    ]),
                  ),
                ),
                Container(width: 1, margin: const EdgeInsets.symmetric(vertical: 14), color: Colors.white12),
                SizedBox(
                  width: 128,
                  child: Padding(
                    padding: const EdgeInsets.fromLTRB(10, 12, 12, 12),
                    child: Column(mainAxisAlignment: MainAxisAlignment.spaceBetween, crossAxisAlignment: CrossAxisAlignment.end, children: [
                      Row(mainAxisAlignment: MainAxisAlignment.end, children: [
                        Flexible(
                          child: Text(g.live ? g.clock : post ? 'Final' : timeOf(g),
                              maxLines: 1, overflow: TextOverflow.ellipsis, textAlign: TextAlign.end, style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w800)),
                        ),
                        if (g.live) ...[const SizedBox(width: 6), liveBadge(size: 10)],
                      ]),
                      const SizedBox(height: 4),
                      Text(g.league, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 11, color: Colors.white38, fontWeight: FontWeight.w700)),
                      const SizedBox(height: 4),
                      _network(g, size: 12),
                      const SizedBox(height: 8),
                      OutlinedButton.icon(
                        onPressed: open,
                        icon: Icon(post ? Icons.bar_chart_rounded : Icons.play_arrow_rounded, size: 18),
                        label: Text(post ? 'Details' : g.live ? 'Watch' : 'Open', style: const TextStyle(fontWeight: FontWeight.w800)),
                        style: OutlinedButton.styleFrom(
                          foregroundColor: Colors.white,
                          backgroundColor: Colors.white.withValues(alpha: 0.04),
                          side: const BorderSide(color: Colors.white24),
                          minimumSize: const Size(double.infinity, 38),
                          padding: EdgeInsets.zero,
                          shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12)),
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
        Container(width: 4, height: 26, decoration: BoxDecoration(color: c, borderRadius: BorderRadius.circular(2))),
        const SizedBox(width: 8),
        TeamBadge(logo, size: 24),
        const SizedBox(width: 8),
        Expanded(child: Text(name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 14, fontWeight: FontWeight.w800))),
        Text(score, style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w900)),
      ]);

  @override
  Widget build(BuildContext context) {
    final scores = g.state != 'pre' && g.homeScore.isNotEmpty;
    return GestureDetector(
      onTap: open,
      child: Container(
        padding: const EdgeInsets.all(12),
        decoration: BoxDecoration(color: _card, borderRadius: BorderRadius.circular(18), border: Border.all(color: Colors.white.withValues(alpha: 0.08))),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          _line(g.homeShort.isNotEmpty ? g.homeShort : g.home, g.homeLogo, scores ? g.homeScore : '', teamColor(g.homeColor, const Color(0xFF2A3350))),
          const SizedBox(height: 8),
          _line(g.awayShort.isNotEmpty ? g.awayShort : g.away, g.awayLogo, scores ? g.awayScore : '', teamColor(g.awayColor, const Color(0xFF4A2440))),
          const SizedBox(height: 10),
          Row(children: [
            if (g.live) ...[liveBadge(size: 9.5), const SizedBox(width: 6)],
            Expanded(
              child: Text(g.live ? g.clock : g.state == 'post' ? 'Final' : timeOf(g),
                  maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w700, color: Colors.white70)),
            ),
          ]),
        ]),
      ),
    );
  }
}
