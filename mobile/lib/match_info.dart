import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;

import 'sports_brain.dart';

/// What happened in a game, its line-ups and its league table: ESPN's summary of the game.

class Ev {
  /// goal, own, pen, yellow, red, sub
  final String kind, minute, teamId, name, second;
  final int order;
  Ev(this.kind, this.minute, this.teamId, this.name, this.second, this.order);
}

class Player {
  final String id, name, short, jersey, position, photo;
  final bool starter;
  Player(this.id, this.name, this.short, this.jersey, this.position, this.photo, this.starter);
}

class Lineup {
  final String teamId, team, logo, formation;
  final List<Player> players;
  Lineup(this.teamId, this.team, this.logo, this.formation, this.players);
}

class TableRow {
  final String id, team, logo, rank, played, diff, points, wins, losses, pct;
  TableRow(this.id, this.team, this.logo, this.rank, this.played, this.diff, this.points, this.wins, this.losses, this.pct);
}

class MatchInfo {
  final List<Ev> events;
  final List<Lineup> lineups;
  final List<TableRow> table;
  final String tableName, venue;
  MatchInfo(this.events, this.lineups, this.table, this.tableName, this.venue);

  List<Ev> goals(String teamId) => events.where((e) => (e.kind == 'goal' || e.kind == 'pen' || e.kind == 'own') && e.teamId == teamId).toList().reversed.toList();
}

Map _m(Object? x) => x is Map ? x : const {};
List _l(Object? x) => x is List ? x : const [];
String _s(Object? x) => x == null ? '' : '$x';

final _replaces = RegExp(r'([^.,]+?) replaces ([^.,]+?)(?:[.,]|$)');
final _assist = RegExp(r'Assisted by ([^.]+?)(?: with | following |\.|$)');

MatchInfo? parseSummary(String body, Game g) {
  Object? root;
  try {
    root = jsonDecode(body);
  } catch (_) {
    return null;
  }
  if (root is! Map) return null;
  // what happened, newest first
  final evs = <Ev>[];
  var n = 0;
  for (final x in _l(root['keyEvents'])) {
    final e = _m(x);
    final type = '${_s(_m(e['type'])['text'])} ${_s(_m(e['type'])['type'])}'.toLowerCase();
    final text = _s(e['text']);
    final minute = _s(_m(e['clock'])['displayValue']);
    final team = _s(_m(e['team'])['id']);
    final who = [for (final p in _l(e['participants'])) _s(_m(_m(p)['athlete'])['displayName'])].where((w) => w.isNotEmpty).toList();
    String kind;
    if (type.contains('substitution')) {
      kind = 'sub';
    } else if (type.contains('own')) {
      kind = 'own';
    } else if (type.contains('penalty') && (type.contains('scored') || e['scoringPlay'] == true)) {
      kind = 'pen';
    } else if (type.contains('goal') || e['scoringPlay'] == true) {
      kind = 'goal';
    } else if (type.contains('red')) {
      kind = 'red';
    } else if (type.contains('yellow')) {
      kind = 'yellow';
    } else {
      continue;
    }
    if (type.contains('missed') || type.contains('saved')) continue;
    var name = who.isNotEmpty ? who.first : '', second = '';
    if (kind == 'sub') {
      final r = _replaces.firstMatch(text);
      if (r != null) {
        name = r.group(1)!.trim().replaceFirst(RegExp(r'^Substitution\s*,?\s*[^.]*\.\s*'), '');
        second = r.group(2)!.trim();
      } else if (who.length > 1) {
        second = who[1];
      }
    } else if (kind == 'goal' || kind == 'pen') {
      final a = _assist.firstMatch(text);
      if (a != null) {
        second = 'Assist: ${a.group(1)!.trim()}';
      } else if (who.length > 1) {
        second = 'Assist: ${who[1]}';
      }
      if (kind == 'pen') second = second.isEmpty ? 'Penalty' : 'Penalty · $second';
    } else if (kind == 'own') {
      second = 'Own goal';
    }
    if (name.isEmpty) continue;
    evs.add(Ev(kind, minute, team, name, second, n++));
  }
  final events = evs.reversed.toList();
  // the line-ups
  final lineups = <Lineup>[];
  for (final x in _l(root['rosters'])) {
    final r = _m(x);
    final t = _m(r['team']);
    final players = <Player>[];
    for (final y in _l(r['roster'])) {
      final p = _m(y);
      final a = _m(p['athlete']);
      final id = _s(a['id']);
      var photo = _s(_m(a['headshot'])['href']);
      if (photo.isEmpty && id.isNotEmpty && g.sport == 'Soccer') photo = 'https://a.espncdn.com/i/headshots/soccer/players/full/$id.png';
      final pos = _m(p['position']);
      players.add(Player(id, _s(a['displayName']), _s(a['shortName'] ?? a['lastName'] ?? a['displayName']), _s(p['jersey']),
          _s(pos['abbreviation']).toUpperCase(), photo, p['starter'] == true));
    }
    if (players.isEmpty) continue;
    final logos = _l(t['logos']);
    lineups.add(Lineup(_s(t['id']), _s(t['displayName']), logos.isEmpty ? '' : _s(_m(logos.first)['href']), _s(r['formation']), players));
  }
  // the table: the group with one of the two sides
  final groups = <Map>[];
  void walk(Object? o) {
    final m = _m(o);
    if (_l(_m(m['standings'])['entries']).isNotEmpty) groups.add(m);
    for (final c in _l(m['groups'])) {
      walk(c);
    }
    for (final c in _l(m['children'])) {
      walk(c);
    }
  }

  walk(root['standings']);
  Map? group;
  for (final gr in groups) {
    final ids = _l(_m(gr['standings'])['entries']).map((e) => _s(_m(e)['id'])).toSet();
    if (ids.contains(g.homeId) || ids.contains(g.awayId)) {
      group = gr;
      break;
    }
  }
  group ??= groups.isEmpty ? null : groups.first;
  final table = <TableRow>[];
  var k = 0;
  for (final x in _l(_m(group?['standings'])['entries'])) {
    final e = _m(x);
    k++;
    final st = <String, String>{};
    for (final y in _l(e['stats'])) {
      final s = _m(y);
      st[_s(s['name'])] = _s(s['displayValue']);
    }
    final logos = _l(e['logo']);
    final team = e['team'] is Map ? _s(_m(e['team'])['displayName']) : _s(e['team']);
    table.add(TableRow(_s(e['id']), team, logos.isEmpty ? '' : _s(_m(logos.first)['href']), st['rank']?.isNotEmpty == true ? st['rank']! : '$k',
        st['gamesPlayed'] ?? '', st['pointDifferential'] ?? '', st['points'] ?? '', st['wins'] ?? '', st['losses'] ?? '', st['winPercent'] ?? ''));
  }
  final venue = _s(_m(_m(root['gameInfo'])['venue'])['fullName']);
  return MatchInfo(events, lineups, table, _s(group?['header'] ?? group?['name']), venue);
}

Future<MatchInfo?> matchInfo(Game g) async {
  if (g.eventId.isEmpty || g.path.isEmpty) return null;
  try {
    final r = await http.get(Uri.parse('https://site.api.espn.com/apis/site/v2/sports/${g.path}/summary?event=${g.eventId}')).timeout(const Duration(seconds: 15));
    if (r.statusCode != 200) return null;
    return parseSummary(utf8.decode(r.bodyBytes), g);
  } catch (_) {
    return null;
  }
}

// ---- the tabs -----------------------------------------------------------------------------

const _lime = Color(0xFFD4FF3A);

Widget _evIcon(String kind) {
  switch (kind) {
    case 'yellow':
      return Container(width: 12, height: 16, decoration: BoxDecoration(color: const Color(0xFFFFD21F), borderRadius: BorderRadius.circular(2)));
    case 'red':
      return Container(width: 12, height: 16, decoration: BoxDecoration(color: const Color(0xFFE5262B), borderRadius: BorderRadius.circular(2)));
    case 'sub':
      return const Icon(Icons.swap_horiz_rounded, size: 22);
    default:
      return Icon(Icons.sports_soccer_rounded, size: 22, color: kind == 'own' ? Colors.redAccent : Colors.white);
  }
}

/// Goals, cards and changes, home side at the left, the other at the right, a line down the middle.
class ActionsTab extends StatelessWidget {
  final MatchInfo info;
  final Game g;
  const ActionsTab(this.info, this.g, {super.key});
  @override
  Widget build(BuildContext context) {
    if (info.events.isEmpty) return const _Empty('Nothing yet: goals, cards and changes show here as they happen.');
    return Column(children: [
      for (final e in info.events) _EvRow(e, e.teamId == g.homeId || (e.teamId != g.awayId && e.teamId.isEmpty)),
    ]);
  }
}

class _EvRow extends StatelessWidget {
  final Ev e;
  final bool left;
  const _EvRow(this.e, this.left);
  @override
  Widget build(BuildContext context) {
    final sub = e.kind == 'sub';
    final who = Column(crossAxisAlignment: left ? CrossAxisAlignment.end : CrossAxisAlignment.start, children: [
      Text(e.name, textAlign: left ? TextAlign.right : TextAlign.left, style: TextStyle(fontSize: 16, fontWeight: FontWeight.w700, color: sub ? const Color(0xFF4ADE80) : Colors.white)),
      if (e.second.isNotEmpty)
        Text(e.second, textAlign: left ? TextAlign.right : TextAlign.left, style: TextStyle(color: sub ? const Color(0xFFF87171) : Colors.white60, fontSize: 13.5)),
    ]);
    final minute = Text(e.minute, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w800));
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 8),
      child: Row(children: [
        Expanded(child: Align(alignment: Alignment.centerRight, child: left ? who : minute)),
        Container(
          width: 46,
          height: 46,
          margin: const EdgeInsets.symmetric(horizontal: 12),
          decoration: const BoxDecoration(color: Color(0xFF1E2230), shape: BoxShape.circle),
          child: Center(child: _evIcon(e.kind)),
        ),
        Expanded(child: Align(alignment: Alignment.centerLeft, child: left ? minute : who)),
      ]),
    );
  }
}

class _Empty extends StatelessWidget {
  final String text;
  const _Empty(this.text);
  @override
  Widget build(BuildContext context) => Padding(padding: const EdgeInsets.all(24), child: Text(text, style: const TextStyle(color: Colors.white60)));
}

/// Each side's eleven on a pitch, with their pictures, goals, cards and who came on; then the bench.
class LineupsTab extends StatelessWidget {
  final MatchInfo info;
  final Game g;
  const LineupsTab(this.info, this.g, {super.key});
  @override
  Widget build(BuildContext context) {
    if (info.lineups.isEmpty) return const _Empty('The line-ups come about an hour before kick-off.');
    final order = List.of(info.lineups)..sort((a, b) => (a.teamId == g.homeId ? 0 : 1) - (b.teamId == g.homeId ? 0 : 1));
    return Column(children: [for (final l in order) _Team(l, info, l.teamId == g.homeId ? g.homeColor : g.awayColor)]);
  }
}

int _line(String pos) {
  final p = pos.toUpperCase();
  if (p == 'G' || p == 'GK') return 0;
  if (p.startsWith('AM') || p == 'CF' || p.startsWith('F') || (p.contains('W') && !p.contains('WB')) || p == 'ST' || p == 'SS') return p.startsWith('AM') ? 3 : 4;
  if (p.startsWith('DM')) return 2;
  if (p.contains('B') || p.startsWith('D') || p.startsWith('CD') || p == 'SW') return 1;
  if (p.contains('M')) return 2;
  return 2;
}

int _side(String pos) {
  final p = pos.toUpperCase();
  if (p.endsWith('-L') || p.startsWith('L')) return 0;
  if (p.endsWith('-R') || p.startsWith('R')) return 2;
  return 1;
}

class _Team extends StatelessWidget {
  final Lineup l;
  final MatchInfo info;
  final String color;
  const _Team(this.l, this.info, this.color);

  Color get ring {
    if (color.length != 6) return Colors.white54;
    return Color(0xFF000000 | int.parse(color, radix: 16));
  }

  @override
  Widget build(BuildContext context) {
    final xi = l.players.where((p) => p.starter).toList(), bench = l.players.where((p) => !p.starter).toList();
    final lines = <int, List<Player>>{};
    for (final p in xi) {
      (lines[_line(p.position)] ??= []).add(p);
    }
    for (final v in lines.values) {
      v.sort((a, b) => _side(a.position) - _side(b.position));
    }
    // the events by player, matched by name
    String? cameOn(Player p) {
      for (final e in info.events) {
        if (e.kind == 'sub' && e.teamId == l.teamId && _same(e.second, p)) return '${e.name.split(' ').last} ${e.minute}';
      }
      return null;
    }

    String? onAt(Player p) {
      for (final e in info.events) {
        if (e.kind == 'sub' && e.teamId == l.teamId && _same(e.name, p)) return e.minute;
      }
      return null;
    }

    int goals(Player p) => info.events.where((e) => (e.kind == 'goal' || e.kind == 'pen') && _same(e.name, p)).length;
    String card(Player p) {
      if (info.events.any((e) => e.kind == 'red' && _same(e.name, p))) return 'red';
      if (info.events.any((e) => e.kind == 'yellow' && _same(e.name, p))) return 'yellow';
      return '';
    }

    Widget dot(Player p, {double size = 58}) => _PlayerDot(p, ring, goals(p), card(p), cameOn(p), size: size);
    return Container(
      margin: const EdgeInsets.only(bottom: 16),
      padding: const EdgeInsets.all(14),
      decoration: BoxDecoration(color: const Color(0xFF151821), borderRadius: BorderRadius.circular(18)),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Row(children: [
          if (l.logo.isNotEmpty) Image.network(l.logo, width: 30, height: 30, errorBuilder: (_, __, ___) => const SizedBox(width: 30)),
          const SizedBox(width: 10),
          Expanded(child: Text(l.team, style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w800))),
          if (l.formation.isNotEmpty) Text(l.formation, style: const TextStyle(color: Colors.white60, fontWeight: FontWeight.w700)),
        ]),
        const SizedBox(height: 12),
        Container(
          padding: const EdgeInsets.symmetric(vertical: 14),
          decoration: BoxDecoration(
            borderRadius: BorderRadius.circular(14),
            border: Border.all(color: Colors.white12),
            gradient: const LinearGradient(begin: Alignment.topCenter, end: Alignment.bottomCenter, colors: [Color(0xFF1F3B2A), Color(0xFF16291E)]),
          ),
          child: Column(children: [
            for (final k in [0, 1, 2, 3, 4])
              if (lines[k] != null)
                Padding(
                  padding: const EdgeInsets.symmetric(vertical: 8),
                  child: Row(mainAxisAlignment: MainAxisAlignment.spaceEvenly, children: [for (final p in lines[k]!) Flexible(child: dot(p))]),
                ),
          ]),
        ),
        if (bench.isNotEmpty) ...[
          const SizedBox(height: 14),
          const Text('SUBSTITUTES', style: TextStyle(color: Colors.white54, fontSize: 12, letterSpacing: 1.4, fontWeight: FontWeight.w800)),
          const SizedBox(height: 6),
          for (final p in bench)
            Padding(
              padding: const EdgeInsets.symmetric(vertical: 5),
              child: Row(children: [
                _Face(p, ring, 38),
                const SizedBox(width: 10),
                SizedBox(width: 26, child: Text(p.jersey, style: const TextStyle(color: Colors.white54))),
                Expanded(child: Text(p.name, style: const TextStyle(fontWeight: FontWeight.w600))),
                if (onAt(p) != null) ...[
                  const Icon(Icons.arrow_upward_rounded, size: 15, color: Color(0xFF4ADE80)),
                  Text(' ${onAt(p)}', style: const TextStyle(color: Color(0xFF4ADE80))),
                ],
                if (goals(p) > 0) const Padding(padding: EdgeInsets.only(left: 6), child: Icon(Icons.sports_soccer_rounded, size: 16)),
                if (card(p).isNotEmpty) Padding(padding: const EdgeInsets.only(left: 6), child: _evIcon(card(p))),
              ]),
            ),
        ],
      ]),
    );
  }
}

bool _same(String said, Player p) {
  if (said.isEmpty) return false;
  final a = norm(said), b = norm(p.name);
  if (a == b) return true;
  final s = norm(p.short);
  return s.isNotEmpty && (a == s || b.endsWith(' $a') || a.endsWith(' ${b.split(' ').last}') && a.split(' ').first.startsWith(b.substring(0, 1)));
}

class _Face extends StatelessWidget {
  final Player p;
  final Color ring;
  final double size;
  const _Face(this.p, this.ring, this.size);
  @override
  Widget build(BuildContext context) {
    final number = Center(child: Text(p.jersey, style: TextStyle(fontWeight: FontWeight.w900, fontSize: size * 0.36)));
    return Container(
      width: size,
      height: size,
      decoration: BoxDecoration(shape: BoxShape.circle, color: const Color(0xFF2A2F3E), border: Border.all(color: ring, width: 2.5)),
      child: ClipOval(
        child: p.photo.isEmpty
            ? number
            : Image.network(p.photo, fit: BoxFit.cover, alignment: Alignment.topCenter, errorBuilder: (_, __, ___) => number),
      ),
    );
  }
}

class _PlayerDot extends StatelessWidget {
  final Player p;
  final Color ring;
  final int goals;
  final String card;
  final String? replaced;
  final double size;
  const _PlayerDot(this.p, this.ring, this.goals, this.card, this.replaced, {this.size = 58});
  @override
  Widget build(BuildContext context) {
    return Column(mainAxisSize: MainAxisSize.min, children: [
      SizedBox(
        width: size + 14,
        height: size + 6,
        child: Stack(clipBehavior: Clip.none, children: [
          Positioned(left: 7, top: 0, child: _Face(p, ring, size)),
          if (goals > 0)
            Positioned(
              left: 0,
              top: -2,
              child: Container(
                  padding: const EdgeInsets.all(1),
                  decoration: const BoxDecoration(color: Colors.white, shape: BoxShape.circle),
                  child: Icon(Icons.sports_soccer_rounded, size: 16, color: Colors.black87)),
            ),
          if (card.isNotEmpty) Positioned(left: 2, bottom: 0, child: _evIcon(card)),
          if (replaced != null)
            Positioned(
              right: 0,
              bottom: 0,
              child: Container(
                  decoration: const BoxDecoration(color: Colors.white, shape: BoxShape.circle),
                  child: const Icon(Icons.swap_horiz_rounded, size: 17, color: Color(0xFFE5262B))),
            ),
        ]),
      ),
      const SizedBox(height: 4),
      Text('${p.jersey} ${p.short.isEmpty ? p.name : p.short}',
          maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 12.5, fontWeight: FontWeight.w600)),
      if (replaced != null)
        Text('↑ $replaced', maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 11, color: Color(0xFF4ADE80))),
    ]);
  }
}

/// The league table, the two sides of this game marked.
class TableTab extends StatelessWidget {
  final MatchInfo info;
  final Game g;
  const TableTab(this.info, this.g, {super.key});
  @override
  Widget build(BuildContext context) {
    if (info.table.isEmpty) return const _Empty('No table for this competition.');
    final soccer = info.table.any((r) => r.points.isNotEmpty);
    const head = TextStyle(color: Colors.white54, fontWeight: FontWeight.w700, fontSize: 13);
    Widget cell(String t, {bool bold = false, TextStyle? style}) =>
        SizedBox(width: 44, child: Text(t, textAlign: TextAlign.right, style: style ?? TextStyle(fontWeight: bold ? FontWeight.w900 : FontWeight.w500)));
    return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
      if (info.tableName.isNotEmpty)
        Padding(padding: const EdgeInsets.fromLTRB(8, 0, 8, 8), child: Text(info.tableName.toUpperCase(), style: const TextStyle(color: Colors.white54, letterSpacing: 1.3, fontSize: 12, fontWeight: FontWeight.w800))),
      Padding(
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
        child: Row(children: [
          const SizedBox(width: 30, child: Text('#', style: head)),
          const SizedBox(width: 34),
          const Expanded(child: Text('Club', style: head)),
          if (soccer) ...[cell('P', style: head), cell('GD', style: head), cell('Pts', style: head)] else ...[cell('W', style: head), cell('L', style: head), cell('PCT', style: head)],
        ]),
      ),
      for (final r in info.table)
        Builder(builder: (context) {
          final on = r.id.isNotEmpty && (r.id == g.homeId || r.id == g.awayId);
          return Container(
            margin: const EdgeInsets.symmetric(vertical: 2),
            padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 9),
            decoration: BoxDecoration(color: on ? const Color(0xFF23271C) : Colors.transparent, borderRadius: BorderRadius.circular(12)),
            child: Row(children: [
              SizedBox(width: 30, child: Text(r.rank, style: const TextStyle(color: Colors.white70))),
              SizedBox(
                  width: 34,
                  child: r.logo.isEmpty ? null : Image.network(r.logo, width: 24, height: 24, errorBuilder: (_, __, ___) => const SizedBox(width: 24))),
              Expanded(
                child: Row(children: [
                  Flexible(child: Text(r.team, maxLines: 1, overflow: TextOverflow.ellipsis, style: TextStyle(fontWeight: on ? FontWeight.w800 : FontWeight.w500, fontSize: 15.5))),
                  if (on)
                    Container(
                      margin: const EdgeInsets.only(left: 6),
                      padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 1),
                      decoration: BoxDecoration(color: _lime, borderRadius: BorderRadius.circular(5)),
                      child: const Text('ON', style: TextStyle(color: Colors.black, fontWeight: FontWeight.w900, fontSize: 11)),
                    ),
                ]),
              ),
              if (soccer) ...[cell(r.played), cell(r.diff), cell(r.points, bold: true)] else ...[cell(r.wins), cell(r.losses), cell(r.pct, bold: true)],
            ]),
          );
        }),
    ]);
  }
}

/// The goals under the score: each side's scorers, with the minute.
class Scorers extends StatelessWidget {
  final MatchInfo info;
  final Game g;
  const Scorers(this.info, this.g, {super.key});
  @override
  Widget build(BuildContext context) {
    final goals = info.events.where((e) => e.kind == 'goal' || e.kind == 'pen' || e.kind == 'own').toList().reversed.toList();
    if (goals.isEmpty) return const SizedBox.shrink();
    return Padding(
      padding: const EdgeInsets.only(top: 12),
      child: Column(children: [
        for (final e in goals)
          Padding(
            padding: const EdgeInsets.symmetric(vertical: 3),
            child: Row(children: [
              Expanded(
                child: e.teamId == g.homeId
                    ? Text('${e.name.split(' ').length > 1 ? '${e.name[0]}. ${e.name.split(' ').sublist(1).join(' ')}' : e.name}  ${e.minute}${e.kind == 'pen' ? ' (P)' : e.kind == 'own' ? ' (OG)' : ''}',
                        textAlign: TextAlign.right, style: const TextStyle(fontSize: 14.5))
                    : const SizedBox(),
              ),
              const Padding(padding: EdgeInsets.symmetric(horizontal: 8), child: Icon(Icons.sports_soccer_rounded, size: 15, color: Colors.white70)),
              Expanded(
                child: e.teamId != g.homeId
                    ? Text('${e.name.split(' ').length > 1 ? '${e.name[0]}. ${e.name.split(' ').sublist(1).join(' ')}' : e.name}  ${e.minute}${e.kind == 'pen' ? ' (P)' : e.kind == 'own' ? ' (OG)' : ''}',
                        style: const TextStyle(fontSize: 14.5))
                    : const SizedBox(),
              ),
            ]),
          ),
      ]),
    );
  }
}
