import 'package:flutter/material.dart';

import 'face.dart';
import 'game_facts.dart' show scoresBox;
import 'match_info.dart';
import 'net_image.dart';
import 'sports_brain.dart';

double _depth(String position) => switch (position.toUpperCase().split('-').first) {
      'G' || 'GK' => 0,
      'D' || 'CD' || 'CB' || 'LB' || 'RB' || 'SW' => 1,
      'LWB' || 'RWB' || 'WB' => 1.5,
      'DM' || 'CDM' => 2,
      'AM' || 'CAM' || 'LAM' || 'RAM' => 4,
      'LW' || 'RW' || 'W' => 4.5,
      'F' || 'CF' || 'ST' || 'S' || 'SS' || 'LF' || 'RF' => 5,
      _ => 3,
    };

/// Left of the player's own side is negative: LB and LM wide, CD-L inside.
double _lateral(String position) {
  final p = position.toUpperCase().split('-');
  if (p.first.length > 1 && p.first.startsWith('L')) return -2;
  if (p.first.length > 1 && p.first.startsWith('R')) return 2;
  if (p.length > 1 && p[1] == 'L') return -1;
  if (p.length > 1 && p[1] == 'R') return 1;
  return 0;
}

/// The eleven in their lines, keeper first, each from their own left to right: by the formation ("4-3-3"), as the PC
/// does; by where each plays when it doesn't add up.
List<List<Squad>> pitchLines(Lineup l) {
  final xi = [for (final p in l.players) if (p.starter) p];
  if (xi.isEmpty) return const [];
  int across(Squad a, Squad b) => _lateral(a.position).compareTo(_lateral(b.position));
  final shape = [for (final n in l.formation.split('-')) int.tryParse(n.trim()) ?? 0];
  if (xi.length == 11 && !shape.contains(0) && shape.fold(0, (a, b) => a + b) == 10) {
    final keeper = firstWhere(xi, (p) => _depth(p.position) == 0) ?? firstWhere(xi, (p) => p.place == 1) ?? xi.first;
    final rest = [...xi.where((p) => p != keeper)]..sort((a, b) {
        final d = _depth(a.position).compareTo(_depth(b.position));
        return d != 0 ? d : a.place.compareTo(b.place);
      });
    final out = [
      [keeper],
    ];
    var at = 0;
    for (final n in shape) {
      out.add(rest.sublist(at, at + n)..sort(across));
      at += n;
    }
    return out;
  }
  final by = <int, List<Squad>>{};
  for (final p in xi) {
    (by[_depth(p.position).floor()] ??= []).add(p);
  }
  // no line of more than five: they'd sit on each other
  return [
    for (final k in by.keys.toList()..sort())
      for (var i = 0, all = by[k]!..sort(across); i < all.length; i += 5) all.sublist(i, i + 5 > all.length ? all.length : i + 5),
  ];
}

/// Both elevens on one pitch, this side at the top attacking down and the other at the bottom, as the game is seen from
/// behind it (so the top side's right is at the left); the two benches after, side by side (the owner's picture,
/// 2027-01-02).
class LineupsTab extends StatelessWidget {
  final MatchInfo info;
  final Game g;
  const LineupsTab(this.info, this.g, {super.key});

  @override
  Widget build(BuildContext context) {
    if (info.lineups.isEmpty) return const EmptyNote('The line-ups come about an hour before kick-off.');
    Lineup? of(String id) => firstWhere(info.lineups, (l) => l.teamId == id);
    final home = of(g.homeId) ?? info.lineups.first;
    final away = of(g.awayId) ?? (info.lineups.length > 1 ? info.lineups.firstWhere((l) => l != home, orElse: () => home) : null);

    Widget row(List<Squad> ps, Lineup l) => SizedBox(
          height: 92,
          child: Row(mainAxisAlignment: MainAxisAlignment.spaceEvenly, children: [for (final p in ps) Flexible(child: _OnPitch(p, info, l.teamId))]),
        );
    Widget title(Lineup l) => Container(
          color: const Color(0xFF27272A),
          padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 11),
          child: Row(children: [
            if (l.logo.isNotEmpty) ...[netImage(l.logo, width: 22, height: 22, errorBuilder: (_, __, ___) => const SizedBox(width: 22)), const SizedBox(width: 10)],
            Flexible(child: Text(l.team, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700))),
            const SizedBox(width: 10),
            Text(l.formation, style: const TextStyle(color: Colors.white60, fontWeight: FontWeight.w600, fontSize: 15)),
          ]),
        );

    final top = pitchLines(home), bottom = away == null ? const <List<Squad>>[] : pitchLines(away);
    return Column(children: [
      if (top.isNotEmpty || bottom.isNotEmpty)
        Container(
          clipBehavior: Clip.antiAlias,
          decoration: BoxDecoration(color: scoresBox, borderRadius: BorderRadius.circular(18)),
          child: Column(children: [
            title(home),
            CustomPaint(
              painter: _Pitch(top.length, bottom.length),
              child: Column(children: [
                const SizedBox(height: 8),
                for (final l in top) row(l.reversed.toList(), home),
                const SizedBox(height: 26),
                if (away != null)
                  for (final l in bottom.reversed) row(l, away),
                const SizedBox(height: 8),
              ]),
            ),
            if (away != null) title(away),
          ]),
        ),
      const SizedBox(height: 10),
      _Bench(home, away, info),
    ]);
  }
}

/// The pitch's own lines: the halfway one between the two elevens, its circle, and the two areas.
class _Pitch extends CustomPainter {
  final int top, bottom;
  const _Pitch(this.top, this.bottom);
  @override
  void paint(Canvas c, Size s) {
    final p = Paint()
      ..color = const Color(0x12FFFFFF)
      ..style = PaintingStyle.stroke
      ..strokeWidth = 3.5;
    final half = bottom == 0 ? s.height : 8 + top * 92.0 + 13, mid = s.width / 2;
    c.save();
    c.clipRect(Offset.zero & s);
    c.drawLine(Offset(0, half), Offset(s.width, half), p);
    c.drawCircle(Offset(mid, half), s.width * 0.115, p);
    for (final up in [true, if (bottom > 0) false]) {
      for (final (w, h) in [(0.49, 102.0), (0.23, 42.0)]) {
        final r = up ? Rect.fromLTRB(mid - s.width * w / 2, -10, mid + s.width * w / 2, h) : Rect.fromLTRB(mid - s.width * w / 2, s.height - h, mid + s.width * w / 2, s.height + 10);
        c.drawRRect(RRect.fromRectAndRadius(r, const Radius.circular(5)), p);
      }
    }
    c.restore();
  }

  @override
  bool shouldRepaint(_Pitch o) => o.top != top || o.bottom != bottom;
}

T? firstWhere<T>(Iterable<T> l, bool Function(T) test) {
  for (final x in l) {
    if (test(x)) return x;
  }
  return null;
}

int _line(String pos) {
  final p = pos.toUpperCase();
  if (p == 'G' || p == 'GK') return 0;
  if (p.startsWith('AM')) return 3;
  if (p == 'CF' || p.startsWith('F') || (p.contains('W') && !p.contains('WB')) || p == 'ST' || p == 'SS') return 4;
  if (p.startsWith('DM')) return 2;
  if (p.contains('B') || p.startsWith('D') || p.startsWith('CD') || p == 'SW') return 1;
  return 2;
}

String _role(String pos) {
  switch (_line(pos)) {
    case 0:
      return 'Keeper';
    case 1:
      return 'Defender';
    case 4:
      return 'Attacker';
    default:
      return 'Midfielder';
  }
}

/// When a player came on, went off, scored or was booked: from the game's events, by name.
String? _offAt(MatchInfo i, Squad p, String team) => firstWhere(i.events, (e) => e.kind == 'sub' && (e.teamId == team || e.teamId.isEmpty) && _same(e.second, p))?.minute;
String? _onAt(MatchInfo i, Squad p, String team) => firstWhere(i.events, (e) => e.kind == 'sub' && (e.teamId == team || e.teamId.isEmpty) && _same(e.name, p))?.minute;
int _goals(MatchInfo i, Squad p) => i.events.where((e) => (e.kind == 'goal' || e.kind == 'pen') && _same(e.name, p)).length;
String _card(MatchInfo i, Squad p) {
  final red = i.events.where((e) => e.kind == 'red' && _same(e.name, p)).firstOrNull;
  if (red != null) return red.twice ? 'twice' : 'red';
  if (i.events.any((e) => e.kind == 'yellow' && _same(e.name, p))) return 'yellow';
  return '';
}

class _Bench extends StatelessWidget {
  final Lineup home;
  final Lineup? away;
  final MatchInfo info;
  const _Bench(this.home, this.away, this.info);

  Widget _one(Squad p, Lineup l) {
    final on = _onAt(info, p, l.teamId);
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 10),
      child: Column(children: [
        SizedBox(
          width: 96,
          height: 66,
          child: Stack(clipBehavior: Clip.none, alignment: Alignment.center, children: [
            _Dot(p, 52),
            if (on != null)
              Positioned(
                left: 0,
                top: -4,
                child: Row(children: [
                  Text("$on ", style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w600)),
                  const _Arrow(true),
                ]),
              ),
            if (_goals(info, p) > 0) const Positioned(right: 14, bottom: 0, child: _Ball()),
            if (_card(info, p).isNotEmpty) Positioned(left: 14, bottom: 2, child: evIcon(_card(info, p))),
          ]),
        ),
        const SizedBox(height: 6),
        Text('${p.jersey} ${_shirt(p)}', maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w600)),
        Text(_role(p.position), style: const TextStyle(color: Colors.white54, fontSize: 12.5)),
      ]),
    );
  }

  @override
  Widget build(BuildContext context) {
    final a = home.players.where((p) => !p.starter).toList(), b = away?.players.where((p) => !p.starter).toList() ?? <Squad>[];
    if (a.isEmpty && b.isEmpty) return const SizedBox.shrink();
    // those who came on first
    int on(Squad p, Lineup l) => _onAt(info, p, l.teamId) == null ? 1 : 0;
    a.sort((x, y) => on(x, home) - on(y, home));
    if (away != null) b.sort((x, y) => on(x, away!) - on(y, away!));
    return Container(
      padding: const EdgeInsets.fromLTRB(12, 16, 12, 8),
      decoration: BoxDecoration(color: scoresBox, borderRadius: BorderRadius.circular(18)),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        const Padding(padding: EdgeInsets.only(left: 8, bottom: 4), child: Text('Bench', style: TextStyle(fontSize: 19, fontWeight: FontWeight.w700))),
        Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Expanded(child: Column(children: [for (final p in a) _one(p, home)])),
          Expanded(child: Column(children: [if (away != null) for (final p in b) _one(p, away!)])),
        ]),
      ]),
    );
  }
}

class _Arrow extends StatelessWidget {
  final bool on;
  const _Arrow(this.on);
  @override
  Widget build(BuildContext context) => Container(
        width: 20,
        height: 20,
        decoration: BoxDecoration(color: Colors.white, shape: BoxShape.circle, border: Border.all(color: on ? const Color(0xFF22A35A) : const Color(0xFFE5262B), width: 2)),
        child: Icon(on ? Icons.arrow_forward_rounded : Icons.arrow_back_rounded, size: 13, color: on ? const Color(0xFF22A35A) : const Color(0xFFE5262B)),
      );
}

class _Ball extends StatelessWidget {
  const _Ball();
  @override
  Widget build(BuildContext context) => Container(
        padding: const EdgeInsets.all(1),
        decoration: const BoxDecoration(color: Colors.white, shape: BoxShape.circle),
        child: const Icon(Icons.sports_soccer_rounded, size: 17, color: Colors.black87),
      );
}

bool _same(String said, Squad p) {
  if (said.isEmpty) return false;
  final a = norm(said), b = norm(p.name);
  if (a == b) return true;
  final last = b.split(' ').last;
  return a.endsWith(' $last') && a.isNotEmpty && b.isNotEmpty && a[0] == b[0];
}

/// "J. Lira" → "Lira": the name a shirt has.
String _shirt(Squad p) {
  final s = (p.short.isEmpty ? p.name : p.short).replaceFirst(RegExp(r'^\S{1,3}\.\s*'), '');
  return s.isEmpty ? p.name : s;
}

/// A player's face in a grey circle; the shirt's number until, and unless, a photo comes.
class _Dot extends StatelessWidget {
  final Squad p;
  final double size;
  const _Dot(this.p, this.size);
  @override
  Widget build(BuildContext context) => Container(
        width: size,
        height: size,
        decoration: const BoxDecoration(shape: BoxShape.circle, color: Color(0xFF47474A)),
        child: Face(p.photo, p.name, Center(child: Text(p.jersey, style: TextStyle(fontWeight: FontWeight.w700, fontSize: size * 0.36)))),
      );
}

class _OnPitch extends StatelessWidget {
  final Squad p;
  final MatchInfo info;
  final String team;
  const _OnPitch(this.p, this.info, this.team);
  @override
  Widget build(BuildContext context) {
    final off = _offAt(info, p, team), goals = _goals(info, p), card = _card(info, p);
    return Column(mainAxisAlignment: MainAxisAlignment.center, mainAxisSize: MainAxisSize.min, children: [
      SizedBox(
        width: 52,
        height: 52,
        child: Stack(clipBehavior: Clip.none, children: [
          _Dot(p, 52),
          if (off != null)
            Positioned(
              left: -9,
              top: -6,
              child: Row(mainAxisSize: MainAxisSize.min, children: [
                const _Arrow(false),
                Container(
                  margin: const EdgeInsets.only(left: 2),
                  padding: const EdgeInsets.symmetric(horizontal: 4, vertical: 1),
                  decoration: BoxDecoration(color: const Color(0xCC1D1D1F), borderRadius: BorderRadius.circular(8)),
                  child: Text(off, style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w700)),
                ),
              ]),
            ),
          if (goals > 0) Positioned(right: -6, bottom: -2, child: Row(children: [for (var k = 0; k < (goals > 3 ? 3 : goals); k++) const _Ball()])),
          if (card.isNotEmpty) Positioned(left: -4, bottom: 0, child: evIcon(card)),
        ]),
      ),
      const SizedBox(height: 6),
      Text.rich(
        TextSpan(children: [TextSpan(text: '${p.jersey} ', style: const TextStyle(color: Colors.white60)), TextSpan(text: _shirt(p))]),
        maxLines: 1,
        overflow: TextOverflow.ellipsis,
        style: const TextStyle(fontSize: 13),
      ),
    ]);
  }
}
