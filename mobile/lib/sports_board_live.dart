import 'package:flutter/material.dart';

import 'game_menu.dart';
import 'sports.dart' hide clockOf;
import 'sports_board.dart' show teamColor;
import 'sports_board_look.dart' show clockOf, timeOf;
import 'sports_brain.dart';
import 'store.dart';
import 'net_image.dart';

// Sports' "Live hub" look (the owner, 2026-12-07, from his picture): the live games as circles at the top, each split
// in its two teams' colours; then every game a big card in its teams' colours, the score either side of VS with a
// little bar for who leads, each side's best player so far and Watch Live. The other three looks stay beside it.

const _red = Color(0xFFE5304A);
const orangeHub = Color(0xFFFF6A2C);
const _card = Color(0xFF12131A);

/// The little picture before a sport's name, as in his picture.
const sportEmoji = <String, String>{
  'Basketball': '🏀',
  'Soccer': '⚽',
  'Football': '🏈',
  'Tennis': '🎾',
  'Racing': '🏎️',
  'Fighting': '🥊',
  'Hockey': '🏒',
  'Baseball': '⚾',
  'Golf': '⛳',
  'Rugby': '🏉',
  'Aussie rules': '🏉',
  'Cricket': '🏏',
  'Volleyball': '🏐',
  'Lacrosse': '🥍',
  'Field hockey': '🏑',
};

/// "TOR" from a game's side: its short name, else the first three letters.
String _abbr(String short, String name) => short.isNotEmpty ? short : name.replaceAll(' ', '').substring(0, name.replaceAll(' ', '').length.clamp(0, 3)).toUpperCase();

/// "Raptors" from "Toronto Raptors".
String nickOf(String name) {
  final w = name.trim().split(' ');
  return w.length > 1 && name.length > 12 ? w.last : name;
}

/// One live game as a circle: split corner to corner in both sides' colours with their crests, a red ring that
/// glows, LIVE on the ring; under it "TOR @ CHA" and the names.
class LiveBubble extends StatelessWidget {
  final Game g;
  final bool mark;
  final VoidCallback open;
  const LiveBubble(this.g, {required this.open, this.mark = false, super.key});

  @override
  Widget build(BuildContext context) {
    final a = teamColor(g.homeColor, const Color(0xFF7A1F3A)), b = teamColor(g.awayColor, const Color(0xFF1F5F7A));
    final ring = g.live ? _red : Colors.white24;
    return GestureDetector(
      onTap: open, onLongPress: () => gameMenu(context, g, open),
      child: SizedBox(
        width: 82,
        child: Column(children: [
          SizedBox(
            height: 74,
            child: Stack(clipBehavior: Clip.none, alignment: Alignment.topCenter, children: [
              Container(
                width: 66,
                height: 66,
                padding: const EdgeInsets.all(3),
                decoration: BoxDecoration(
                  shape: BoxShape.circle,
                  border: Border.all(color: ring, width: 2.5),
                  boxShadow: g.live ? [BoxShadow(color: _red.withValues(alpha: 0.55), blurRadius: 12, spreadRadius: 1)] : null,
                ),
                child: ClipOval(
                  child: CustomPaint(
                    painter: _Diagonal(a, b),
                    child: Row(children: [
                      Expanded(child: Center(child: Padding(padding: const EdgeInsets.only(left: 6, bottom: 4), child: TeamBadge(g.homeLogo, size: 20)))),
                      Expanded(child: Center(child: Padding(padding: const EdgeInsets.only(right: 6, top: 4), child: TeamBadge(g.awayLogo, size: 20)))),
                    ]),
                  ),
                ),
              ),
              Positioned(
                bottom: 0,
                child: Container(
                  padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 1.5),
                  decoration: BoxDecoration(color: g.live ? _red : const Color(0xFF2A2B33), borderRadius: BorderRadius.circular(5), border: Border.all(color: Colors.black, width: 1.5)),
                  child: Text(g.live ? '● LIVE' : timeOf(g), style: const TextStyle(fontSize: 9, fontWeight: FontWeight.w700, letterSpacing: 0.3)),
                ),
              ),
            ]),
          ),
          const SizedBox(height: 4),
          Text.rich(
            TextSpan(children: [
              if (mark && sportEmoji[g.sport] != null) TextSpan(text: '${sportEmoji[g.sport]} '),
              TextSpan(text: '${_abbr(g.homeShort, g.home)} @ ${_abbr(g.awayShort, g.away)}'),
            ]),
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            textAlign: TextAlign.center,
            style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w700),
          ),
          SizedBox(
            height: 28,
            child: Text('${nickOf(g.home)} @ ${nickOf(g.away)}',
                maxLines: 2, textAlign: TextAlign.center, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 10.5, color: Colors.white60, height: 1.25)),
          ),
        ]),
      ),
    );
  }
}

class _Diagonal extends CustomPainter {
  final Color a, b;
  _Diagonal(this.a, this.b);
  @override
  void paint(Canvas c, Size s) {
    c.drawRect(Offset.zero & s, Paint()..color = Color.lerp(a, Colors.black, 0.15)!);
    final p = Path()
      ..moveTo(s.width * 0.62, 0)
      ..lineTo(s.width, 0)
      ..lineTo(s.width, s.height)
      ..lineTo(s.width * 0.38, s.height)
      ..close();
    c.drawPath(p, Paint()..color = Color.lerp(b, Colors.black, 0.15)!);
  }

  @override
  bool shouldRepaint(covariant _Diagonal o) => o.a != a || o.b != b;
}

/// The last circle: highlights, a play key in an orange ring.
class HighlightsBubble extends StatelessWidget {
  final VoidCallback open;
  const HighlightsBubble({required this.open, super.key});
  @override
  Widget build(BuildContext context) => GestureDetector(
        onTap: open,
        child: SizedBox(
          width: 86,
          child: Column(children: [
            SizedBox(
              height: 74,
              child: Align(
                alignment: Alignment.topCenter,
                child: Container(
                  width: 66,
                  height: 66,
                  decoration: BoxDecoration(
                    shape: BoxShape.circle,
                    color: const Color(0xFF1C1D22),
                    border: Border.all(color: orangeHub, width: 2.5),
                    boxShadow: [BoxShadow(color: orangeHub.withValues(alpha: 0.35), blurRadius: 10)],
                  ),
                  child: const Icon(Icons.play_arrow_rounded, size: 36),
                ),
              ),
            ),
            const SizedBox(height: 4),
            const Text('📺 Highlights', maxLines: 1, style: TextStyle(fontSize: 12, fontWeight: FontWeight.w700)),
            const SizedBox(height: 28, child: Text('Top Plays', style: TextStyle(fontSize: 10.5, color: Colors.white60, height: 1.25))),
          ]),
        ),
      );
}

/// Where a game is on: the best channel found in the owner's lists with its quality ("beIN SPORTS 1 · FHD"), kept
/// per game; else the broadcaster the scoreboard names.
final Map<String, String> _onKept = {};

/// One game as a big card, as in his picture.
class HubCard extends StatefulWidget {
  final Game g;
  final VoidCallback open;
  const HubCard(this.g, {required this.open, super.key});
  @override
  State<HubCard> createState() => _HubCardState();
}

class _HubCardState extends State<HubCard> {
  String _asked = '';

  void _find() {
    final g = widget.g;
    if (!g.live || _asked == g.id || _onKept.containsKey(g.id) || Store.i.lists.isEmpty) return;
    _asked = g.id;
    Finder.i.cardFeeds(g).then((f) {
      if (f.isEmpty) return;
      final q = f.first.quality.isEmpty ? '' : f.first.quality.first.replaceAll('·', '').trim();
      _onKept[g.id] = q.isEmpty ? f.first.name : '${f.first.name} · $q';
      if (mounted) setState(() {});
    }).catchError((_) {});
  }

  Widget _side(String name, String logo, String record, {required bool right}) {
    final text = Column(crossAxisAlignment: right ? CrossAxisAlignment.end : CrossAxisAlignment.start, mainAxisSize: MainAxisSize.min, children: [
      Text(nickOf(name), maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700, letterSpacing: -0.2)),
      if (record.isNotEmpty) Text(record, style: const TextStyle(fontSize: 11.5, color: Colors.white60, fontWeight: FontWeight.w500)),
    ]);
    final crest = TeamBadge(logo, size: 32);
    return Row(mainAxisSize: MainAxisSize.min, children: right ? [Flexible(child: text), const SizedBox(width: 8), crest] : [crest, const SizedBox(width: 8), Flexible(child: text)]);
  }

  /// The words at the bottom: each side's best player so far, with a mark for how the game goes.
  String _note(Game g, int h, int a) {
    final parts = [g.homeLead, g.awayLead].where((x) => x.isNotEmpty).toList();
    if (parts.isEmpty) return '';
    final gap = (h - a).abs();
    final mark = g.live && gap >= 10 ? '🔥' : g.live && gap <= 3 ? '⚡' : sportEmoji[g.sport] ?? '🎯';
    return '$mark  ${parts.join('  •  ')}';
  }

  @override
  Widget build(BuildContext context) {
    _find();
    final g = widget.g;
    final scores = g.state != 'pre' && g.homeScore.isNotEmpty;
    final post = g.state == 'post';
    final h = int.tryParse(g.homeScore) ?? 0, a = int.tryParse(g.awayScore) ?? 0;
    final hc = teamColor(g.homeColor, const Color(0xFF1F5F7A)), ac = teamColor(g.awayColor, const Color(0xFF7A1F3A));
    final on = _onKept[g.id] ?? (g.networks.isEmpty ? '' : g.networks.first);
    final note = _note(g, h, a);
    final when = g.live ? clockOf(g).replaceAll(' • ', ' · ') : post ? 'Final' : timeOf(g);
    const big = TextStyle(fontSize: 28, fontWeight: FontWeight.w700, letterSpacing: -0.5, height: 1.1);
    const small = TextStyle(fontSize: 11, color: Colors.white70, fontWeight: FontWeight.w500);
    return Padding(
      padding: const EdgeInsets.fromLTRB(14, 0, 14, 10),
      child: GestureDetector(
        onTap: widget.open,
        onLongPress: () => gameMenu(context, g, widget.open),
        child: Container(
          clipBehavior: Clip.antiAlias,
          decoration: BoxDecoration(
            color: _card,
            borderRadius: BorderRadius.circular(16),
            border: Border.all(color: Colors.white.withValues(alpha: 0.10)),
            gradient: LinearGradient(colors: [
              Color.lerp(hc, _card, 0.45)!,
              Color.lerp(hc, _card, 0.82)!,
              Color.lerp(ac, _card, 0.82)!,
              Color.lerp(ac, _card, 0.45)!,
            ], stops: const [0, 0.4, 0.6, 1]),
          ),
          child: Column(children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(12, 10, 12, 0),
              child: Row(children: [
                SizedBox(
                  width: 26,
                  height: 26,
                  child: g.leagueLogo.isEmpty
                      ? Center(child: Text(sportEmoji[g.sport] ?? '', style: const TextStyle(fontSize: 12)))
                      : netImage(g.leagueLogo, fit: BoxFit.contain, errorBuilder: (_, __, ___) => Center(child: Text(sportEmoji[g.sport] ?? '', style: const TextStyle(fontSize: 12)))),
                ),
                const SizedBox(width: 6),
                Expanded(child: Text(g.stage.isEmpty ? g.league : '${g.league} • ${g.stage}', maxLines: 1, overflow: TextOverflow.ellipsis, style: small)),
                const SizedBox(width: 8),
                Text(when, style: small),
                if (g.live) ...[
                  const SizedBox(width: 6),
                  Container(
                    padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 1.5),
                    decoration: BoxDecoration(color: _red, borderRadius: BorderRadius.circular(10)),
                    child: const Text('● LIVE', style: TextStyle(fontSize: 9.5, fontWeight: FontWeight.w700)),
                  ),
                ],
                if (on.isNotEmpty) ...[
                  const SizedBox(width: 7),
                  const Icon(Icons.desktop_windows_outlined, size: 12, color: Colors.white60),
                  const SizedBox(width: 4),
                  ConstrainedBox(constraints: const BoxConstraints(maxWidth: 120), child: Text(on, maxLines: 1, overflow: TextOverflow.ellipsis, style: small)),
                ],
              ]),
            ),
            Padding(
              padding: const EdgeInsets.fromLTRB(12, 12, 12, 12),
              child: Row(children: [
                Expanded(child: Align(alignment: Alignment.centerLeft, child: _side(g.home, g.homeLogo, g.homeRecord, right: false))),
                if (scores) SizedBox(width: 46, child: Text(g.homeScore, textAlign: TextAlign.right, style: big)),
                const SizedBox(width: 10),
                _Versus(scores ? h : 0, scores ? a : 0, hc, ac),
                const SizedBox(width: 10),
                if (scores) SizedBox(width: 46, child: Text(g.awayScore, style: big)),
                Expanded(child: Align(alignment: Alignment.centerRight, child: _side(g.away, g.awayLogo, g.awayRecord, right: true))),
              ]),
            ),
            Container(
              decoration: BoxDecoration(color: Colors.black.withValues(alpha: 0.22), border: Border(top: BorderSide(color: Colors.white.withValues(alpha: 0.08)))),
              padding: const EdgeInsets.fromLTRB(12, 7, 10, 7),
              child: Row(children: [
                Expanded(child: Text(note, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w500))),
                const SizedBox(width: 8),
                Material(
                  color: g.live ? orangeHub : Colors.white.withValues(alpha: 0.10),
                  borderRadius: BorderRadius.circular(20),
                  child: InkWell(
                    borderRadius: BorderRadius.circular(20),
                    onTap: widget.open,
                    child: Padding(
                      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 5),
                      child: Row(mainAxisSize: MainAxisSize.min, children: [
                        Icon(post ? Icons.bar_chart_rounded : Icons.play_arrow_rounded, size: 15),
                        const SizedBox(width: 4),
                        Text(g.live ? 'WATCH LIVE' : post ? 'DETAILS' : 'OPEN', style: const TextStyle(fontSize: 11.5, fontWeight: FontWeight.w700, letterSpacing: 0.3)),
                      ]),
                    ),
                  ),
                ),
              ]),
            ),
          ]),
        ),
      ),
    );
  }
}

/// "VS" in a little pill, and under it a bar: grey both ways from the middle, the side ahead in its colour, longer
/// the more it leads.
class _Versus extends StatelessWidget {
  final int h, a;
  final Color hc, ac;
  const _Versus(this.h, this.a, this.hc, this.ac);
  @override
  Widget build(BuildContext context) {
    final gap = (h - a).abs();
    final share = gap == 0 ? 0.0 : (0.15 + gap / 25).clamp(0.15, 1.0);
    Color lift(Color c) => c.computeLuminance() < 0.08 ? Color.lerp(c, Colors.white, 0.35)! : c;
    Widget half(bool left) {
      final lead = left ? h > a : a > h;
      return SizedBox(
        width: 26,
        height: 4,
        child: Stack(children: [
          Container(decoration: BoxDecoration(color: Colors.white.withValues(alpha: 0.35), borderRadius: BorderRadius.circular(2))),
          if (lead)
            Align(
              alignment: left ? Alignment.centerRight : Alignment.centerLeft,
              child: FractionallySizedBox(
                widthFactor: share,
                child: Container(decoration: BoxDecoration(color: lift(left ? hc : ac), borderRadius: BorderRadius.circular(2))),
              ),
            ),
        ]),
      );
    }

    return Column(mainAxisSize: MainAxisSize.min, children: [
      Container(
        padding: const EdgeInsets.symmetric(horizontal: 9, vertical: 2),
        decoration: BoxDecoration(color: Colors.white.withValues(alpha: 0.06), borderRadius: BorderRadius.circular(10), border: Border.all(color: Colors.white24)),
        child: const Text('VS', style: TextStyle(fontSize: 11, fontWeight: FontWeight.w600, color: Colors.white70)),
      ),
      const SizedBox(height: 7),
      Row(mainAxisSize: MainAxisSize.min, children: [
        half(true),
        Container(width: 1.5, height: 9, margin: const EdgeInsets.symmetric(horizontal: 2), color: Colors.white70),
        half(false),
      ]),
    ]);
  }
}
