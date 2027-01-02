import 'package:flutter/material.dart';

import 'game_menu.dart';
import 'sports.dart' hide clockOf;
import 'sports_board.dart' show teamColor;
import 'sports_board_look.dart' show clockOf, timeOf, progressOf;
import 'sports_brain.dart';

// Sports' "Live cards" look (the owner, 2026-12-07, from his second picture): every game a card, each side's
// colour across the top with the crests, the names and the score either side of a little court; under it where
// it's on and Watch Live. The "Featured" look stays beside it (sports_board_look.dart), chosen in the settings key.

const _bottom = Color(0xFF15161C);
const _red = Color(0xFFE5304A);
const _orange = Color(0xFFFF6A2C);

/// A little picture of where the game is played: wood for basketball, grass with lines for football, ice for
/// hockey; a dot along it as the game goes.
class CourtMark extends StatelessWidget {
  final Game g;
  final Color tint;
  const CourtMark(this.g, this.tint, {super.key});
  @override
  Widget build(BuildContext context) => SizedBox(width: 68, height: 34, child: CustomPaint(painter: _Court(g.sport, g.live ? progressOf(g) : null, tint)));
}

class _Court extends CustomPainter {
  final String sport;
  final double? at;
  final Color tint;
  _Court(this.sport, this.at, this.tint);

  @override
  void paint(Canvas c, Size s) {
    final r = RRect.fromRectAndRadius(Offset.zero & s, const Radius.circular(3));
    final line = Paint()
      ..color = Colors.white.withValues(alpha: 0.75)
      ..style = PaintingStyle.stroke
      ..strokeWidth = 0.8;
    switch (sport) {
      case 'Basketball':
        c.drawRRect(r, Paint()..color = const Color(0xFFD9A86A));
        c.drawRRect(r, line);
        c.drawLine(Offset(s.width / 2, 0), Offset(s.width / 2, s.height), line);
        c.drawCircle(Offset(s.width / 2, s.height / 2), s.height * 0.18, line);
        for (final x in [0.0, s.width]) {
          final k = Paint()..color = tint.withValues(alpha: 0.85);
          final w = s.width * 0.13;
          c.drawRect(Rect.fromLTWH(x == 0 ? 0 : s.width - w, s.height * 0.32, w, s.height * 0.36), k);
          c.drawCircle(Offset(x == 0 ? w : s.width - w, s.height / 2), s.height * 0.2, line);
        }
      case 'Football':
        c.drawRRect(r, Paint()..color = const Color(0xFF3C8A3A));
        for (var i = 1; i < 10; i++) {
          c.drawLine(Offset(s.width * i / 10, 2), Offset(s.width * i / 10, s.height - 2), line..strokeWidth = 0.5);
        }
        c.drawRect(Rect.fromLTWH(0, 0, s.width * 0.08, s.height), Paint()..color = tint.withValues(alpha: 0.8));
        c.drawRect(Rect.fromLTWH(s.width * 0.92, 0, s.width * 0.08, s.height), Paint()..color = tint.withValues(alpha: 0.8));
      case 'Hockey':
        c.drawRRect(RRect.fromRectAndRadius(Offset.zero & s, const Radius.circular(9)), Paint()..color = const Color(0xFFE8EEF4));
        final red = Paint()
          ..color = const Color(0xFFD03030)
          ..strokeWidth = 1;
        c.drawLine(Offset(s.width / 2, 0), Offset(s.width / 2, s.height), red);
        final blue = Paint()
          ..color = const Color(0xFF3060D0)
          ..strokeWidth = 1;
        c.drawLine(Offset(s.width * 0.33, 0), Offset(s.width * 0.33, s.height), blue);
        c.drawLine(Offset(s.width * 0.67, 0), Offset(s.width * 0.67, s.height), blue);
      case 'Baseball':
        c.drawRRect(r, Paint()..color = const Color(0xFF3C8A3A));
        final p = Path()
          ..moveTo(s.width / 2, s.height * 0.15)
          ..lineTo(s.width * 0.68, s.height / 2)
          ..lineTo(s.width / 2, s.height * 0.85)
          ..lineTo(s.width * 0.32, s.height / 2)
          ..close();
        c.drawPath(p, Paint()..color = const Color(0xFFC08A55));
      default:
        // football (soccer) and the rest: a pitch seen from the stands, in depth (the owner, 2026-12-14)
        _pitch(c, s);
    }
    final a = at;
    if (a != null) {
      final y = s.height * 0.78;
      final p = Paint()
        ..color = tint
        ..strokeWidth = 2
        ..strokeCap = StrokeCap.round;
      c.drawLine(Offset(s.width * 0.3, y), Offset(s.width * (0.3 + 0.4 * a), y), p);
      c.drawCircle(Offset(s.width * (0.3 + 0.4 * a), y), 2.4, Paint()..color = tint);
    }
  }

  /// The pitch in perspective: narrower at the far side, mown stripes, a lip of earth under it.
  static void _pitch(Canvas c, Size s) {
    const inset = 0.17; // how much the far side narrows, each end
    final h = s.height - 3; // room for the lip
    Offset at(double u, double v) {
      // v: 0 far, 1 near; far is drawn smaller
      final d = 1 - v;
      final x0 = s.width * inset * d, x1 = s.width - s.width * inset * d;
      final y = h * (v * (0.82 + 0.18 * v)); // nearer rows a little taller
      return Offset(x0 + (x1 - x0) * u, y);
    }

    Path quad(double u0, double v0, double u1, double v1) => Path()
      ..moveTo(at(u0, v0).dx, at(u0, v0).dy)
      ..lineTo(at(u1, v0).dx, at(u1, v0).dy)
      ..lineTo(at(u1, v1).dx, at(u1, v1).dy)
      ..lineTo(at(u0, v1).dx, at(u0, v1).dy)
      ..close();
    final whole = quad(0, 0, 1, 1);
    // the lip, the pitch's edge seen from above
    c.drawPath(whole.shift(const Offset(0, 3)), Paint()..color = const Color(0xFF1B4A22));
    c.drawPath(whole, Paint()..shader = const LinearGradient(begin: Alignment.topCenter, end: Alignment.bottomCenter, colors: [Color(0xFF2E7A38), Color(0xFF3F9A48)]).createShader(Offset.zero & s));
    // mown stripes across
    final stripe = Paint()..color = Colors.white.withValues(alpha: 0.07);
    for (var i = 0; i < 8; i += 2) {
      c.drawPath(quad(i / 8, 0, (i + 1) / 8, 1), stripe);
    }
    final line = Paint()
      ..color = Colors.white.withValues(alpha: 0.85)
      ..style = PaintingStyle.stroke
      ..strokeWidth = 0.8
      ..strokeJoin = StrokeJoin.round;
    c.drawPath(whole, line);
    c.drawLine(at(0.5, 0), at(0.5, 1), line);
    // the centre circle, flattened
    final mid = at(0.5, 0.5);
    c.drawOval(Rect.fromCenter(center: mid, width: s.width * 0.2, height: h * 0.36), line);
    c.drawCircle(mid, 0.9, Paint()..color = Colors.white);
    // the boxes and the goals
    c.drawPath(quad(0, 0.24, 0.13, 0.76), line);
    c.drawPath(quad(0.87, 0.24, 1, 0.76), line);
    c.drawPath(quad(0, 0.38, 0.05, 0.62), line);
    c.drawPath(quad(0.95, 0.38, 1, 0.62), line);
    // a soft light from above
    c.drawPath(whole, Paint()..shader = RadialGradient(center: const Alignment(0, -0.6), radius: 0.9, colors: [Colors.white.withValues(alpha: 0.10), Colors.transparent]).createShader(Offset.zero & s));
  }

  @override
  bool shouldRepaint(covariant _Court o) => o.sport != sport || o.at != at || o.tint != tint;
}

class LiveCard extends StatelessWidget {
  final Game g;
  final VoidCallback open;
  const LiveCard(this.g, {required this.open, super.key});

  static String _nick(String name) {
    final w = name.trim().split(' ');
    return w.length > 1 && name.length > 12 ? w.last : name;
  }

  Widget _side(String name, String logo, String record, {required bool right}) {
    final text = Column(crossAxisAlignment: right ? CrossAxisAlignment.end : CrossAxisAlignment.start, mainAxisSize: MainAxisSize.min, children: [
      Text(_nick(name), maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 14.5, fontWeight: FontWeight.w600, letterSpacing: -0.1)),
      if (record.isNotEmpty) Text(record, style: const TextStyle(fontSize: 11, color: Colors.white60, fontWeight: FontWeight.w500)),
    ]);
    final crest = TeamBadge(logo, size: 30);
    return Row(mainAxisSize: MainAxisSize.min, children: right ? [Flexible(child: text), const SizedBox(width: 8), crest] : [crest, const SizedBox(width: 8), Flexible(child: text)]);
  }

  @override
  Widget build(BuildContext context) {
    final scores = g.state != 'pre' && g.homeScore.isNotEmpty;
    final h = int.tryParse(g.homeScore) ?? 0, a = int.tryParse(g.awayScore) ?? 0;
    final hc = teamColor(g.homeColor, const Color(0xFF1F5F7A)), ac = teamColor(g.awayColor, const Color(0xFF7A1F3A));
    final lead = scores && h != a ? (h > a ? 0 : 1) : -1;
    final post = g.state == 'post';
    TextStyle score(bool on) => TextStyle(fontSize: 26, fontWeight: FontWeight.w700, letterSpacing: -0.5, color: on && !post ? _orange : Colors.white);
    return Padding(
      padding: const EdgeInsets.fromLTRB(14, 0, 14, 10),
      child: GestureDetector(
        onTap: open, onLongPress: () => gameMenu(context, g, open),
        child: ClipRRect(
          borderRadius: BorderRadius.circular(16),
          child: Container(
            decoration: BoxDecoration(borderRadius: BorderRadius.circular(16), border: Border.all(color: Colors.white.withValues(alpha: 0.10))),
            child: Column(children: [
              // the top: each side's colour from its edge
              Container(
                padding: const EdgeInsets.fromLTRB(11, 9, 11, 10),
                decoration: BoxDecoration(
                  gradient: LinearGradient(colors: [
                    Color.lerp(hc, Colors.black, 0.25)!,
                    Color.lerp(hc, const Color(0xFF15161C), 0.75)!,
                    Color.lerp(ac, const Color(0xFF15161C), 0.75)!,
                    Color.lerp(ac, Colors.black, 0.25)!,
                  ], stops: const [0, 0.42, 0.58, 1]),
                ),
                child: Column(children: [
                  Row(children: [
                    Icon(sportIcons[g.sport] ?? Icons.sports_rounded, size: 12, color: Colors.white60),
                    const SizedBox(width: 5),
                    Expanded(
                      child: Text(g.league.toUpperCase(),
                          maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 10, fontWeight: FontWeight.w600, letterSpacing: 0.6, color: Colors.white70)),
                    ),
                    if (g.live) ...[
                      Container(
                        padding: const EdgeInsets.symmetric(horizontal: 5, vertical: 1.5),
                        decoration: BoxDecoration(color: _red, borderRadius: BorderRadius.circular(5)),
                        child: const Text('● LIVE', style: TextStyle(fontSize: 9, fontWeight: FontWeight.w700)),
                      ),
                      const SizedBox(width: 6),
                    ],
                    Text(g.live ? clockOf(g).replaceAll(' • ', ' · ') : post ? 'Final' : timeOf(g), style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w600)),
                  ]),
                  const SizedBox(height: 8),
                  Row(children: [
                    Expanded(child: Align(alignment: Alignment.centerLeft, child: _side(g.home, g.homeLogo, g.homeRecord, right: false))),
                    SizedBox(width: 38, child: Text(scores ? g.homeScore : '', textAlign: TextAlign.right, style: score(lead == 0))),
                    const SizedBox(width: 8),
                    CourtMark(g, lead == 1 ? ac : hc),
                    const SizedBox(width: 8),
                    SizedBox(width: 38, child: Text(scores ? g.awayScore : '', style: score(lead == 1))),
                    Expanded(child: Align(alignment: Alignment.centerRight, child: _side(g.away, g.awayLogo, g.awayRecord, right: true))),
                  ]),
                ]),
              ),
              // the bottom: where it's on, and Watch
              Container(
                color: _bottom,
                padding: const EdgeInsets.fromLTRB(11, 8, 11, 8),
                child: Row(children: [
                  Expanded(
                    child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      Row(children: [
                        const Icon(Icons.desktop_windows_outlined, size: 12, color: Colors.white60),
                        const SizedBox(width: 5),
                        Flexible(
                          child: Text(g.networks.isEmpty ? g.league : g.networks.join(' · '),
                              maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 11.5, fontWeight: FontWeight.w600)),
                        ),
                      ]),
                    ]),
                  ),
                  const SizedBox(width: 8),
                  Material(
                    color: g.live ? _orange : Colors.white.withValues(alpha: 0.08),
                    borderRadius: BorderRadius.circular(8),
                    child: InkWell(
                      borderRadius: BorderRadius.circular(8),
                      onTap: open,
                      child: Padding(
                        padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 6),
                        child: Row(mainAxisSize: MainAxisSize.min, children: [
                          Icon(post ? Icons.bar_chart_rounded : Icons.play_arrow_rounded, size: 14),
                          const SizedBox(width: 4),
                          Text(g.live ? 'WATCH LIVE' : post ? 'DETAILS' : 'OPEN', style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w700, letterSpacing: 0.3)),
                        ]),
                      ),
                    ),
                  ),
                ]),
              ),
            ]),
          ),
        ),
      ),
    );
  }
}
