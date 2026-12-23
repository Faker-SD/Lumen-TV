import 'package:flutter/material.dart';

import 'net_image.dart';
import 'sports_board.dart' show teamColor;
import 'sports_brain.dart';

/// Each player's numbers in a game (points, rebounds, assists… as ESPN gives them), for basketball and the other
/// sports whose games have no goals list (the owner, 2026-12-15: the team at the top first, then the other).

class BoxPlayer {
  final String name, short, jersey, position, photo;
  final bool starter, played;
  final List<String> stats;
  BoxPlayer(this.name, this.short, this.jersey, this.position, this.photo, this.starter, this.played, this.stats);
}

class BoxGroup {
  /// '' for basketball's one table; "Passing", "Rushing"… for the others.
  final String name;
  final List<String> labels, totals;
  final List<BoxPlayer> players;
  BoxGroup(this.name, this.labels, this.totals, this.players);
}

class BoxTeam {
  final String teamId, team, logo, color;
  final List<BoxGroup> groups;
  BoxTeam(this.teamId, this.team, this.logo, this.color, this.groups);
}

Map _m(Object? x) => x is Map ? x : const {};
List _l(Object? x) => x is List ? x : const [];
String _s(Object? x) => x == null ? '' : '$x';

/// ESPN's summary → each side's players and their numbers; empty when it has none.
List<BoxTeam> parseBox(Map root) {
  final out = <BoxTeam>[];
  for (final x in _l(_m(root['boxscore'])['players'])) {
    final t = _m(x), team = _m(t['team']);
    final groups = <BoxGroup>[];
    for (final y in _l(t['statistics'])) {
      final st = _m(y);
      final labels = [for (final l in _l(st['labels'])) _s(l)];
      if (labels.isEmpty) continue;
      final players = <BoxPlayer>[];
      for (final z in _l(st['athletes'])) {
        final a = _m(z), who = _m(a['athlete']);
        final stats = [for (final v in _l(a['stats'])) _s(v)];
        players.add(BoxPlayer(_s(who['displayName']), _s(who['shortName']), _s(who['jersey']), _s(_m(who['position'])['abbreviation']),
            _s(_m(who['headshot'])['href']), a['starter'] == true, a['didNotPlay'] != true && stats.isNotEmpty, stats));
      }
      if (players.isEmpty) continue;
      groups.add(BoxGroup(_s(st['text'] ?? st['name']).replaceAll(RegExp(r'(?<=[a-z])(?=[A-Z])'), ' '), labels,
          [for (final v in _l(st['totals'])) _s(v)], players));
    }
    if (groups.isEmpty) continue;
    final logos = _l(team['logos']);
    out.add(BoxTeam(_s(team['id']), _s(team['displayName']), _s(team['logo']).isNotEmpty ? _s(team['logo']) : logos.isEmpty ? '' : _s(_m(logos.first)['href']),
        _s(team['color']), groups));
  }
  return out;
}

/// The two sides' tables, the one at the top of the score first: the name fixed at the left, the numbers sliding
/// across; starters, then the bench, then the team's totals.
class BoxScoreTab extends StatelessWidget {
  final List<BoxTeam> box;
  final Game g;
  const BoxScoreTab(this.box, this.g, {super.key});

  @override
  Widget build(BuildContext context) {
    final sides = [...box]..sort((a, b) => (a.teamId == g.homeId ? 0 : 1) - (b.teamId == g.homeId ? 0 : 1));
    return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
      for (final t in sides) _Team(t, t.teamId == g.homeId ? g.homeColor : t.teamId == g.awayId ? g.awayColor : t.color),
    ]);
  }
}

class _Team extends StatelessWidget {
  final BoxTeam t;
  final String hex;
  const _Team(this.t, this.hex);

  static const _nameW = 150.0, _cellW = 46.0, _rowH = 40.0;

  @override
  Widget build(BuildContext context) {
    final c = teamColor(hex, const Color(0xFF2A3350));
    return Container(
      margin: const EdgeInsets.fromLTRB(16, 6, 16, 14),
      decoration: BoxDecoration(color: const Color(0xFF16171C), borderRadius: BorderRadius.circular(18), border: Border.all(color: Colors.white12)),
      clipBehavior: Clip.antiAlias,
      child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
        Container(
          padding: const EdgeInsets.fromLTRB(14, 12, 14, 12),
          decoration: BoxDecoration(gradient: LinearGradient(colors: [c.withValues(alpha: 0.55), Colors.transparent])),
          child: Row(children: [
            if (t.logo.isNotEmpty) SizedBox(width: 28, height: 28, child: netImage(t.logo, fit: BoxFit.contain, errorBuilder: (_, __, ___) => const SizedBox())),
            const SizedBox(width: 10),
            Expanded(child: Text(t.team, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w700))),
          ]),
        ),
        for (final gr in t.groups) ..._group(gr),
      ]),
    );
  }

  List<Widget> _group(BoxGroup gr) {
    final played = gr.players.where((p) => p.played).toList();
    final starters = played.where((p) => p.starter).toList(), bench = played.where((p) => !p.starter).toList();
    final out = starters.isEmpty ? played : null;
    // the names fixed at the left, the numbers sliding across as one
    final names = <Widget>[], cells = <Widget>[];
    void head(String text) {
      names.add(Container(height: 30, alignment: Alignment.centerLeft, padding: const EdgeInsets.only(left: 14),
          child: Text(text, style: const TextStyle(fontSize: 11, color: Colors.white54, fontWeight: FontWeight.w700, letterSpacing: 1.1))));
      cells.add(SizedBox(height: 30, child: Row(children: [
        for (final l in gr.labels) SizedBox(width: _cellW, child: Text(l, textAlign: TextAlign.center, style: const TextStyle(fontSize: 11, color: Colors.white54, fontWeight: FontWeight.w700))),
      ])));
    }

    void line(BoxPlayer p, int k) {
      final shade = k.isOdd ? Colors.white.withValues(alpha: 0.03) : Colors.transparent;
      names.add(Container(
        height: _rowH,
        color: shade,
        padding: const EdgeInsets.only(left: 14, right: 6),
        alignment: Alignment.centerLeft,
        child: Row(children: [
          Flexible(child: Text(p.short.isNotEmpty ? p.short : p.name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 14, fontWeight: FontWeight.w600))),
          if (p.position.isNotEmpty) Text('  ${p.position}', style: const TextStyle(fontSize: 11, color: Colors.white38)),
        ]),
      ));
      cells.add(Container(
        height: _rowH,
        color: shade,
        child: Row(children: [
          for (var i = 0; i < gr.labels.length; i++)
            SizedBox(
              width: _cellW,
              child: Text(i < p.stats.length ? p.stats[i] : '', textAlign: TextAlign.center,
                  style: TextStyle(fontSize: 13.5, fontWeight: gr.labels[i] == 'PTS' ? FontWeight.w800 : FontWeight.w500,
                      fontFeatures: const [FontFeature.tabularFigures()])),
            ),
        ]),
      ));
    }

    if (out != null) {
      head(gr.name.isEmpty ? 'PLAYERS' : gr.name.toUpperCase());
      for (var k = 0; k < out.length; k++) {
        line(out[k], k);
      }
    } else {
      head(gr.name.isEmpty ? 'STARTERS' : '${gr.name.toUpperCase()} · STARTERS');
      for (var k = 0; k < starters.length; k++) {
        line(starters[k], k);
      }
      if (bench.isNotEmpty) {
        head('BENCH');
        for (var k = 0; k < bench.length; k++) {
          line(bench[k], k);
        }
      }
    }
    if (gr.totals.any((v) => v.isNotEmpty)) {
      names.add(Container(height: _rowH, alignment: Alignment.centerLeft, padding: const EdgeInsets.only(left: 14),
          decoration: const BoxDecoration(border: Border(top: BorderSide(color: Colors.white24))),
          child: const Text('TEAM', style: TextStyle(fontSize: 13, fontWeight: FontWeight.w800))));
      cells.add(Container(
        height: _rowH,
        decoration: const BoxDecoration(border: Border(top: BorderSide(color: Colors.white24))),
        child: Row(children: [
          for (var i = 0; i < gr.labels.length; i++)
            SizedBox(width: _cellW, child: Text(i < gr.totals.length ? gr.totals[i] : '', textAlign: TextAlign.center, style: const TextStyle(fontSize: 13.5, fontWeight: FontWeight.w700))),
        ]),
      ));
    }
    return [
      Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
        SizedBox(width: _nameW, child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: names)),
        Expanded(
          child: SingleChildScrollView(
            scrollDirection: Axis.horizontal,
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: cells),
          ),
        ),
      ]),
      const SizedBox(height: 6),
    ];
  }
}
