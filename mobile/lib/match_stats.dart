import 'dart:math' as math;

import 'package:flutter/material.dart';

import 'sports_brain.dart';
import 'ui.dart';

/// What each side did in a game (possession, shots…) and who was pressing, minute by minute: ESPN's summary of the
/// game, by the same rules as the PC's (match_parse.dart, match_momentum.dart there).

/// Something that pushed one side forward: a goal, a shot on target, another shot or a corner.
class Beat {
  final double minute;
  final bool home;
  final String kind;
  const Beat(this.minute, this.home, this.kind);
}

/// A number for both sides; [lead] 1 the home side has the better one, -1 the other, 0 neither.
class SideStat {
  final String label, home, away;
  final double homeShare;
  final int lead;

  /// The two make a whole, drawn as one bar in two.
  final bool share;
  const SideStat(this.label, this.home, this.away, this.homeShare, this.lead, {this.share = false});
}

/// ESPN's stat names, in this order. `a|b`: whichever the game has.
const _names = <String, Map<String, String>>{
  'Soccer': {
    'possessionPct': 'Ball possession', 'expectedGoals': 'Expected goals (xG)', 'totalShots': 'Total shots', 'shotsOnTarget': 'Shots on target', 'wonCorners': 'Corners',
    'foulsCommitted': 'Fouls', 'yellowCards': 'Yellow cards', 'redCards': 'Red cards', 'offsides': 'Offsides', 'saves': 'Saves', 'totalPasses': 'Passes', //
  },
  'Basketball': {
    'fieldGoalPct': 'Field goal %', 'threePointFieldGoalPct': 'Three point %', 'freeThrowPct': 'Free throw %', 'totalRebounds': 'Rebounds', 'assists': 'Assists',
    'totalTurnovers|turnovers': 'Turnovers', 'steals': 'Steals', 'blocks': 'Blocks', 'pointsInPaint': 'Points in the paint', 'fastBreakPoints': 'Fast break points', //
  },
  'Football': {
    'totalYards': 'Total yards', 'netPassingYards': 'Passing yards', 'rushingYards': 'Rushing yards', 'turnovers': 'Turnovers', 'possessionTime': 'Time of possession',
    'firstDowns': 'First downs', 'thirdDownEff': 'Third downs', 'totalPenaltiesYards': 'Penalties', //
  },
  'Hockey': {'shotsTotal': 'Shots', 'hits': 'Hits', 'faceoffsWon': 'Faceoffs won', 'blockedShots': 'Blocked shots', 'takeaways': 'Takeaways', 'giveaways': 'Giveaways', 'penaltyMinutes': 'Penalty minutes'},
  'Baseball': {'batting.hits': 'Hits', 'batting.homeRuns': 'Home runs', 'batting.walks': 'Walks', 'batting.strikeouts': 'Strikeouts', 'fielding.errors': 'Errors'},
};
const _fewer = {'totalTurnovers|turnovers', 'turnovers', 'totalPenaltiesYards', 'giveaways', 'penaltyMinutes', 'batting.strikeouts', 'fielding.errors'};

Map _m(Object? x) => x is Map ? x : const {};
List _l(Object? x) => x is List ? x : const [];
String _s(Object? x) => x == null ? '' : '$x';

/// "23/32" is 23, "27:50" counted in seconds.
double? _number(String s) {
  final t = RegExp(r'^(\d+):(\d+)$').firstMatch(s);
  if (t != null) return int.parse(t[1]!) * 60.0 + int.parse(t[2]!);
  final n = RegExp(r'^[+-]?\d*\.?\d+').firstMatch(s);
  return n == null ? null : double.tryParse(n[0]!);
}

/// The sides' numbers; none before the game (the same place then holds the season's averages).
List<SideStat> parseStats(Map root, Game g) {
  final names = _names[g.sport];
  if (names == null || g.state == 'pre') return const [];
  Map<String, String> of(String id) {
    final out = <String, String>{};
    for (final x in _l(_m(root['boxscore'])['teams'])) {
      if (id.isEmpty || _s(_m(_m(x)['team'])['id']) != id) continue;
      for (final y in _l(_m(x)['statistics'])) {
        final st = _m(y), inner = _l(st['stats']);
        if (inner.isEmpty) out[_s(st['name'])] = _s(st['displayValue']);
        for (final z in inner) {
          out['${_s(st['name'])}.${_s(_m(z)['name'])}'] = _s(_m(z)['displayValue']);
        }
      }
    }
    return out;
  }

  final h = of(g.homeId), a = of(g.awayId);
  final out = <SideStat>[];
  for (final e in names.entries) {
    String? pick(Map<String, String> m) => e.key.split('|').map((k) => m[k]).where((v) => v != null && v.isNotEmpty).firstOrNull;
    var hv = pick(h), av = pick(a);
    if (hv == null || av == null) continue;
    var x = _number(hv), y = _number(av);
    if (x == null || y == null) continue;
    final part = e.key == 'possessionPct';
    if (part) {
      // nothing counted yet
      if (x + y == 0) continue;
      // given as 0.57 by some
      if (x <= 1 && y <= 1) {
        x *= 100;
        y *= 100;
      }
      hv = '${x.round()}%';
      av = '${100 - x.round()}%';
    }
    final by = _fewer.contains(e.key) ? y.compareTo(x) : x.compareTo(y);
    out.add(SideStat(e.value, hv, av, x + y <= 0 ? 0.5 : x / (x + y), by.sign, share: part));
  }
  return out;
}

const _kinds = {
  'goal': 'goal', 'penalty---scored': 'goal', 'shot-on-target': 'onTarget', 'shot-off-target': 'shot', 'shot-blocked': 'shot', 'shot-hit-woodwork': 'shot', 'corner-awarded': 'corner', //
};

/// Football: each side's shots, corners and goals, from the commentary (its clock is in seconds).
List<Beat> parseBeats(Map root, Game g) {
  final ids = <String, String>{
    for (final c in _l(_m(_l(_m(root['header'])['competitions']).firstOrNull)['competitors'])) _s(_m(_m(c)['team'])['displayName']): _s(_m(_m(c)['team'])['id']),
  };
  final out = <Beat>[];
  for (final x in _l(root['commentary'])) {
    final p = _m(_m(x)['play']), team = _m(p['team']);
    final type = _s(_m(p['type'])['type']);
    // "goal---header" and the like too
    final kind = type.startsWith('goal---') ? 'goal' : _kinds[type];
    final id = _s(team['id']).isNotEmpty ? _s(team['id']) : ids[_s(team['displayName'])] ?? '';
    final sec = num.tryParse(_s(_m(p['clock'])['value'] ?? _m(_m(x)['time'])['value']));
    if (kind == null || sec == null || id.isEmpty || (id != g.homeId && id != g.awayId)) continue;
    out.add(Beat(sec / 60, id == g.homeId, kind));
  }
  return out..sort((a, b) => a.minute.compareTo(b.minute));
}

const _weight = {'goal': 4.0, 'onTarget': 3.0, 'shot': 2.0, 'corner': 1.0};

/// From 1 (the home side pressing) to -1 (the other), a point every half minute up to [end] of [full] minutes.
List<double> momentumOf(List<Beat> beats, double end) {
  final out = <double>[];
  for (var t = 0.0; t <= end; t += 0.5) {
    var v = 0.0;
    for (final b in beats) {
      final d = (t - b.minute) / 2.5;
      if (d.abs() > 3) continue;
      final w = math.exp(-d * d / 2) * (_weight[b.kind] ?? 1);
      v += b.home ? w : -w;
    }
    out.add(v);
  }
  final top = out.fold(0.0, (m, v) => math.max(m, v.abs()));
  return top == 0 ? out : [for (final v in out) v / top];
}

/// The two sides' own colours, told apart: too dark for the page is lifted, and two too alike give the second its other
/// colour, or white.
(Color, Color) sideColors(Game g) {
  Color? of(String hex) {
    final v = hex.length == 6 ? int.tryParse(hex, radix: 16) : null;
    if (v == null) return null;
    final c = Color(0xFF000000 | v);
    return c.computeLuminance() < 0.05 ? Color.lerp(c, Colors.white, 0.3)! : c;
  }

  double gap(Color x, Color y) => (x.r - y.r).abs() + (x.g - y.g).abs() + (x.b - y.b).abs();
  final h = of(g.homeColor) ?? of(g.homeAlt) ?? const Color(0xFF4C8DFF);
  final tries = [of(g.awayColor), of(g.awayAlt), Colors.white, const Color(0xFF8A8F98)].whereType<Color>();
  return (h, tries.firstWhere((c) => gap(h, c) >= 0.5, orElse: () => Colors.white));
}

Color _ink(Color c) => c.computeLuminance() > 0.4 ? const Color(0xFF1B1B1D) : Colors.white;

/// The minute a game is at, from its clock ("45'+2" is 47); null when it says none.
double? _minuteOf(Game g) {
  final m = RegExp(r"^(\d+)'?(?:\s*\+\s*(\d+))?").firstMatch(g.clock);
  return m == null ? (g.clock.toUpperCase().startsWith('HT') ? 45 : null) : double.parse(m[1]!) + (double.tryParse(m[2] ?? '') ?? 0);
}

/// Momentum, possession as one bar in two, and the rest as lines, the better one in its side's colour (the owner,
/// 2027-01-02: what Facts shows while nothing has happened yet; what happens goes above it).
class StatsCard extends StatelessWidget {
  final List<SideStat> stats;
  final List<Beat> beats;
  final Game g;
  const StatsCard(this.stats, this.beats, this.g, {super.key});

  @override
  Widget build(BuildContext context) {
    final (h, a) = sideColors(g);
    Widget title(String t) => Text(t, textAlign: TextAlign.center, style: const TextStyle(fontSize: 15.5, color: Colors.white70));
    Widget value(String v, bool on, Color c) => Container(
          padding: const EdgeInsets.symmetric(horizontal: 9, vertical: 3),
          decoration: on ? BoxDecoration(color: c, borderRadius: BorderRadius.circular(14)) : null,
          child: Text(v, maxLines: 1, style: TextStyle(fontSize: 16, color: on ? _ink(c) : Colors.white, fontFeatures: const [FontFeature.tabularFigures()])),
        );
    return Padding(
      padding: const EdgeInsets.fromLTRB(12, 8, 12, 4),
      child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
        if (beats.isNotEmpty) ...[
          title('Momentum'),
          const SizedBox(height: 12),
          _Momentum(beats, g, h, a),
          const SizedBox(height: 22),
        ],
        for (final s in stats)
          if (s.share) ...[
            title(s.label),
            const SizedBox(height: 12),
            ClipRRect(
              borderRadius: BorderRadius.circular(17),
              child: SizedBox(
                height: 34,
                child: Row(children: [
                  for (final (v, part, c, at) in [(s.home, s.homeShare, h, Alignment.centerLeft), (s.away, 1 - s.homeShare, a, Alignment.centerRight)]) ...[
                    if (at == Alignment.centerRight) const SizedBox(width: 4),
                    Expanded(
                      // room for its number even at nearly nothing
                      flex: (part.clamp(0.18, 0.82) * 1000).round(),
                      child: Container(color: c, alignment: at, padding: const EdgeInsets.symmetric(horizontal: 11), child: Text(v, maxLines: 1, style: TextStyle(fontSize: 16.5, fontWeight: FontWeight.w600, color: _ink(c)))),
                    ),
                  ],
                ]),
              ),
            ),
            const SizedBox(height: 14),
          ] else
            Padding(
              padding: const EdgeInsets.symmetric(vertical: 7),
              child: Row(children: [
                SizedBox(width: 84, child: Align(alignment: Alignment.centerLeft, child: FittedBox(child: value(s.home, s.lead > 0, h)))),
                Expanded(child: Text(s.label, textAlign: TextAlign.center, maxLines: 2, style: const TextStyle(fontSize: 15.5))),
                SizedBox(width: 84, child: Align(alignment: Alignment.centerRight, child: FittedBox(child: value(s.away, s.lead < 0, a)))),
              ]),
            ),
      ]),
    );
  }
}

class _Momentum extends StatelessWidget {
  final List<Beat> beats;
  final Game g;
  final Color h, a;
  const _Momentum(this.beats, this.g, this.h, this.a);
  static const _tall = 140.0;

  @override
  Widget build(BuildContext context) {
    final last = beats.last.minute;
    final now = g.state == 'post' ? math.max(90.0, last) : math.max(last, _minuteOf(g) ?? last);
    final full = math.max(90.0, now);
    const small = TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700);
    return LayoutBuilder(builder: (context, box) {
      final w = box.maxWidth;
      return Column(children: [
        SizedBox(
          height: _tall,
          child: Stack(clipBehavior: Clip.none, children: [
            Positioned.fill(child: CustomPaint(painter: _Curve(momentumOf(beats, now), now / full, 45 / full, h, a, g.live))),
            for (final b in beats)
              if (b.kind == 'goal')
                Positioned(left: (w * b.minute / full - 7).clamp(0, w - 14), top: b.home ? 0 : _tall - 14, child: const Icon(Icons.sports_soccer_rounded, size: 14, color: Colors.white)),
          ]),
        ),
        const SizedBox(height: 6),
        SizedBox(
          height: 18,
          child: Stack(children: [
            const Positioned(left: 0, child: Text("0'", style: small)),
            Positioned(left: w * 45 / full - 20, width: 40, child: const Text('HT', textAlign: TextAlign.center, style: small)),
            const Positioned(right: 0, child: Text('FT', style: small)),
          ]),
        ),
      ]);
    });
  }
}

class _Curve extends CustomPainter {
  final List<double> v;
  final double at, half;
  final Color h, a;
  final bool live;
  const _Curve(this.v, this.at, this.half, this.h, this.a, this.live);

  @override
  void paint(Canvas c, Size s) {
    final mid = s.height / 2, reach = mid - 18, w = s.width * at;
    final dot = Paint()..color = Colors.white24;
    for (var y = 2.0; y < s.height; y += 9) {
      c.drawCircle(Offset(s.width * half, y), 1, dot);
    }
    if (v.length > 1) {
      for (final up in [true, false]) {
        final p = Path()..moveTo(0, mid);
        for (var i = 0; i < v.length; i++) {
          p.lineTo(w * i / (v.length - 1), mid - (up ? math.max(v[i], 0.0) : math.min(v[i], 0.0)) * reach);
        }
        p
          ..lineTo(w, mid)
          ..close();
        final col = up ? h : a;
        c.drawPath(p, Paint()..color = col.withValues(alpha: 0.75));
        c.drawPath(p, Paint()
          ..color = col
          ..style = PaintingStyle.stroke
          ..strokeWidth = 1.2);
      }
    }
    if (live) {
      c.drawLine(Offset(w, 4), Offset(w, s.height - 4), Paint()
        ..color = Colors.white24
        ..strokeWidth = 1.5);
      c.drawCircle(Offset(w, mid), 3.5, Paint()..color = const Color(0xFF5CC97B));
    }
  }

  @override
  bool shouldRepaint(_Curve o) => o.v.length != v.length || o.at != at || o.h != h || o.a != a || !_same(o.v, v);
  static bool _same(List<double> x, List<double> y) {
    for (var i = 0; i < x.length; i++) {
      if (x[i] != y[i]) return false;
    }
    return true;
  }
}

/// Settings → Sports, and Watch held: what Watch opens (the owner, 2027-01-02: his is the add-on).
Future<bool?> pickWatch(BuildContext context, bool addon) => showModalBottomSheet<bool>(
      context: context,
      backgroundColor: const Color(0xFF121215),
      showDragHandle: true,
      builder: (c) => SafeArea(
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          const ListTile(title: Text('Watch opens', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w700)), subtitle: Text('With none of the one you choose, the other.', style: TextStyle(color: Ink2.soft))),
          for (final (v, i, t, n) in const [(true, Icons.extension_rounded, 'The add-on', 'The first of yours that has the game'), (false, Icons.live_tv_rounded, 'The channel', 'The best one in your Live TV list')])
            ListTile(
              leading: Icon(i, color: v == addon ? Ink2.accent : Ink2.soft),
              title: Text(t, style: const TextStyle(fontWeight: FontWeight.w600)),
              subtitle: Text(n, style: const TextStyle(color: Ink2.soft, fontSize: 12.5)),
              trailing: v == addon ? Icon(Icons.check_rounded, color: Ink2.accent) : null,
              onTap: () => Navigator.pop(c, v),
            ),
          const SizedBox(height: 8),
        ]),
      ),
    );
