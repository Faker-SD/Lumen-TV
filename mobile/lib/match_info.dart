import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;

import 'box_score.dart';
import 'sports_board.dart' show ColorTable, teamColor;
import 'match_more.dart';
import 'match_stats.dart';
import 'red_card.dart';
import 'sports_brain.dart';

/// What happened in a game, its line-ups and its league table: ESPN's summary of the game.

class Ev {
  /// goal, own, pen, yellow, red, sub
  final String kind, minute, teamId, name, second;
  final int order;

  /// A red card that was a second yellow.
  final bool twice;
  Ev(this.kind, this.minute, this.teamId, this.name, this.second, this.order, {this.twice = false});
}

class Squad {
  final String id, name, short, jersey, position, photo;
  final bool starter;

  /// Where the formation puts them (1 the keeper); 99 when not said.
  final int place;
  Squad(this.id, this.name, this.short, this.jersey, this.position, this.photo, this.starter, [this.place = 99]);
}

class Lineup {
  final String teamId, team, logo, formation;
  final List<Squad> players;
  Lineup(this.teamId, this.team, this.logo, this.formation, this.players);
}

class TableRow {
  final String id, team, logo, rank, played, diff, points, wins, losses, pct;

  /// Draws, goals for and against (soccer), and the place's zone colour ('81D6AC'), '' when not said.
  final String ties, goalsFor, goalsAgainst, zone;
  TableRow(this.id, this.team, this.logo, this.rank, this.played, this.diff, this.points, this.wins, this.losses, this.pct,
      {this.ties = '', this.goalsFor = '', this.goalsAgainst = '', this.zone = ''});
}

class MatchInfo {
  final List<Ev> events;
  final List<Lineup> lineups;
  final List<TableRow> table;
  final String tableName, venue;
  /// Each player's numbers (basketball and the like), each side; empty when ESPN gives none.
  final List<BoxTeam> box;
  /// The sides' numbers, and what pushed each forward, for momentum (match_stats.dart).
  final List<SideStat> stats;
  final List<Beat> beats;

  /// The sides' last games, the best of each, where it's played and who referees (match_more.dart).
  final MatchMore more;
  MatchInfo(this.events, this.lineups, this.table, this.tableName, this.venue, {this.box = const [], this.stats = const [], this.beats = const [], this.more = const MatchMore()});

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
    // the line says which it was; when it doesn't, one who had a yellow already
    final said = '$type $text'.toLowerCase();
    final twice = kind == 'red' && (said.contains('second yellow') || (!said.contains('shown the red card') && evs.any((x) => x.kind == 'yellow' && x.name == name && x.teamId == team)));
    evs.add(Ev(kind, minute, team, name, second, n++, twice: twice));
  }
  final events = evs.reversed.toList();
  // the line-ups
  final lineups = <Lineup>[];
  for (final x in _l(root['rosters'])) {
    final r = _m(x);
    final t = _m(r['team']);
    final players = <Squad>[];
    for (final y in _l(r['roster'])) {
      final p = _m(y);
      final a = _m(p['athlete']);
      final id = _s(a['id']);
      var photo = _s(_m(a['headshot'])['href']);
      if (photo.isEmpty && id.isNotEmpty && g.sport == 'Soccer') photo = 'https://a.espncdn.com/i/headshots/soccer/players/full/$id.png';
      final pos = _m(p['position']);
      players.add(Squad(id, _s(a['displayName']), _s(a['shortName'] ?? a['lastName'] ?? a['displayName']), _s(p['jersey']),
          _s(pos['abbreviation']).toUpperCase(), photo, p['starter'] == true, int.tryParse(_s(p['formationPlace'])) ?? 99));
    }
    if (players.isEmpty) continue;
    final logos = _l(t['logos']);
    lineups.add(Lineup(_s(t['id']), _s(t['displayName']), logos.isEmpty ? '' : _s(_m(logos.first)['href']), _s(r['formation']), players));
  }
  final (table, tableName) = _tableOf(root['standings'], g);
  final venue = _s(_m(_m(root['gameInfo'])['venue'])['fullName']);
  return MatchInfo(events, lineups, table, tableName, venue, box: parseBox(root), stats: parseStats(root, g), beats: g.sport == 'Soccer' ? parseBeats(root, g) : const [], more: parseMore(root, g));
}

(List<TableRow>, String) _tableOf(Object? standings, Game g) {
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

  walk(standings);
  Map? group;
  for (final gr in groups) {
    final ids = _l(_m(gr['standings'])['entries']).map((e) => _s(_m(e)['id'] ?? _m(_m(e)['team'])['id'])).toSet();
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
    // the game's summary gives id and logo by the line; the standings list gives them in its team
    final tm = _m(e['team']);
    final logos = e['logo'] != null ? _l(e['logo']) : _l(tm['logos']);
    final team = e['team'] is Map ? _s(tm['displayName']) : _s(e['team']);
    table.add(TableRow(_s(e['id'] ?? tm['id']), team, _s(_m(logos.where((x) => _l(_m(x)['rel']).contains('dark')).firstOrNull ?? logos.firstOrNull)['href']), st['rank']?.isNotEmpty == true ? st['rank']! : '$k',
        st['gamesPlayed'] ?? '', st['pointDifferential'] ?? '', st['points'] ?? '', st['wins'] ?? '', st['losses'] ?? '', st['winPercent'] ?? '',
        ties: st['ties'] ?? '', goalsFor: st['pointsFor'] ?? '', goalsAgainst: st['pointsAgainst'] ?? '', zone: _s(_m(e['note'])['color']).replaceFirst('#', '')));
  }
  return (table, _s(group?['header'] ?? group?['name']));
}

Future<MatchInfo?> matchInfo(Game g) async {
  if (g.eventId.isEmpty || g.path.isEmpty) return null;
  try {
    final r = await http.get(Uri.parse('https://site.api.espn.com/apis/site/v2/sports/${g.path}/summary?event=${g.eventId}')).timeout(const Duration(seconds: 15));
    if (r.statusCode != 200) return null;
    final m = parseSummary(utf8.decode(r.bodyBytes), g);
    if (m == null || m.table.isNotEmpty) return m;
    // no table in the game's summary (the MLS's play-offs): the competition's own standings (the owner, 2026-12-06)
    try {
      final t = await http.get(Uri.parse('https://site.api.espn.com/apis/v2/sports/${g.path}/standings')).timeout(const Duration(seconds: 15));
      if (t.statusCode != 200) return m;
      final (table, name) = _tableOf(jsonDecode(utf8.decode(t.bodyBytes)), g);
      return table.isEmpty ? m : MatchInfo(m.events, m.lineups, table, name, m.venue, box: m.box, stats: m.stats, beats: m.beats, more: m.more);
    } catch (_) {
      return m;
    }
  } catch (_) {
    return null;
  }
}

/// A competition's table with no game of it at hand: its own standings (Tables shows every competition switched on,
/// not only the day's: the owner, 2026-12-21).
Future<MatchInfo?> leagueTable(String path, String name) async {
  try {
    final t = await http.get(Uri.parse('https://site.api.espn.com/apis/v2/sports/$path/standings')).timeout(const Duration(seconds: 15));
    if (t.statusCode != 200) return null;
    final g = Game()
      ..path = path
      ..league = name;
    final (table, tableName) = _tableOf(jsonDecode(utf8.decode(t.bodyBytes)), g);
    return MatchInfo(const [], const [], table, tableName, '');
  } catch (_) {
    return null;
  }
}

// ---- the tabs -----------------------------------------------------------------------------


Widget evIcon(String kind) {
  switch (kind) {
    case 'yellow':
      return Container(width: 12, height: 16, decoration: BoxDecoration(color: const Color(0xFFFFD21F), borderRadius: BorderRadius.circular(2)));
    case 'red':
      return Container(width: 12, height: 16, decoration: BoxDecoration(color: const Color(0xFFE5262B), borderRadius: BorderRadius.circular(2)));
    case 'twice':
      return const TwoCards();
    case 'sub':
      return const Icon(Icons.swap_horiz_rounded, size: 22);
    default:
      return Icon(Icons.sports_soccer_rounded, size: 22, color: kind == 'own' ? Colors.redAccent : Colors.white);
  }
}

/// Goals, cards and changes as FotMob's (the owner, 2026-12-06): the home side's at the left (minute, sign, player),
/// the other side's mirrored at the right, each line washed softly from its edge in its team's colour; a goal with
/// the score it made, a change with who came on (green) and off (red); a line at half time with its score.
class ActionsTab extends StatelessWidget {
  final MatchInfo info;
  final Game g;

  /// In one dark box, with no colour behind each line (the game page without video).
  final bool plain;
  const ActionsTab(this.info, this.g, {this.plain = false, super.key});

  static int _base(String minute) => int.tryParse(RegExp(r'\d+').firstMatch(minute)?.group(0) ?? '') ?? 0;

  // first half: up to 45, its added time ("45'+2") too
  static bool _firstHalf(String minute) => _base(minute) <= 45;

  @override
  Widget build(BuildContext context) {
    // no goals list but each player's numbers (basketball and the like): those (the owner, 2026-12-15)
    if (info.events.isEmpty && info.box.isNotEmpty) return BoxScoreTab(info.box, g);
    if (info.events.isEmpty) return const EmptyNote('Nothing yet: goals, cards and changes show here as they happen.');
    bool home(Ev e) => e.teamId == g.homeId || (e.teamId != g.awayId && e.teamId.isEmpty);
    // the score each goal made, oldest first; an own goal counted for the side its line names, or the other if
    // that doesn't come to the score now
    final oldest = info.events.reversed.toList();
    Map<Ev, String> run(bool ownForOther) {
      var h = 0, a = 0;
      final out = <Ev, String>{};
      for (final e in oldest) {
        if (e.kind != 'goal' && e.kind != 'pen' && e.kind != 'own') continue;
        final forHome = e.kind == 'own' && ownForOther ? !home(e) : home(e);
        if (forHome) {
          h++;
        } else {
          a++;
        }
        out[e] = '$h - $a';
      }
      out[Ev('', '', '', '', '', -1)] = '$h - $a';
      return out;
    }

    final now = '${g.homeScore} - ${g.awayScore}';
    var scores = run(false);
    if (scores.values.last != now && run(true).values.last == now) scores = run(true);
    // half time: once the game is past it
    final past = g.state == 'post' || oldest.any((e) => !_firstHalf(e.minute)) || g.clock.toUpperCase().contains('HT');
    var ht = '';
    if (past) {
      String last = '0 - 0';
      for (final e in oldest) {
        if (!_firstHalf(e.minute)) break;
        if (scores[e] != null) last = scores[e]!;
      }
      ht = last;
    }
    final hc = teamColor(g.homeColor, const Color(0xFF2A3350)), ac = teamColor(g.awayColor, const Color(0xFF4A2440));
    final rows = <Widget>[];
    var htShown = false;
    for (final e in info.events) {
      if (past && !htShown && _firstHalf(e.minute)) {
        rows.add(_HalfLine(ht));
        htShown = true;
      }
      final h = home(e);
      rows.add(_EvRow(e, h, h ? hc : ac, scores[e], plain));
    }
    if (past && !htShown) rows.add(_HalfLine(ht));
    return Column(children: rows);
  }
}

class _HalfLine extends StatelessWidget {
  final String score;
  const _HalfLine(this.score);
  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.symmetric(vertical: 12),
        child: Row(children: [
          const Expanded(child: Divider(color: Colors.white24)),
          Container(
            margin: const EdgeInsets.symmetric(horizontal: 10),
            padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
            decoration: BoxDecoration(borderRadius: BorderRadius.circular(20), border: Border.all(color: Colors.white38, width: 1.5)),
            child: Text('HT  $score', style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 14)),
          ),
          const Expanded(child: Divider(color: Colors.white24)),
        ]),
      );
}

class _EvRow extends StatelessWidget {
  final Ev e;
  final bool left;
  final Color color;
  final String? score;
  final bool plain;
  const _EvRow(this.e, this.left, this.color, this.score, this.plain);

  static const _on = Color(0xFF4ADE80), _off = Color(0xFFF87171);

  Widget _arrow(bool on) => Container(
        width: 18,
        height: 18,
        decoration: BoxDecoration(color: on ? _on : _off, shape: BoxShape.circle),
        child: Icon(on == left ? Icons.arrow_forward_rounded : Icons.arrow_back_rounded, size: 13, color: Colors.white),
      );

  @override
  Widget build(BuildContext context) {
    final sub = e.kind == 'sub';
    final align = left ? CrossAxisAlignment.start : CrossAxisAlignment.end;
    final ta = left ? TextAlign.left : TextAlign.right;
    final second = sub ? e.second.replaceAll(RegExp(r'\s*because of an injury', caseSensitive: false), ' (injury)') : e.second;
    final who = Column(crossAxisAlignment: align, mainAxisSize: MainAxisSize.min, children: [
      Text.rich(
        TextSpan(text: e.name, children: [
          if (score != null) TextSpan(text: '  ($score)', style: const TextStyle(fontWeight: FontWeight.w600, color: Colors.white70)),
        ]),
        textAlign: ta,
        style: TextStyle(fontSize: plain ? 16 : 15.5, fontWeight: plain ? FontWeight.w400 : FontWeight.w600, color: sub ? _on : Colors.white),
      ),
      if (second.isNotEmpty) Text(second, textAlign: ta, style: TextStyle(color: sub ? _off : Colors.white60, fontSize: plain && sub ? 16 : 13, height: plain && sub ? 1.3 : null)),
    ]);
    final sign = SizedBox(
      width: 30,
      child: Center(
        child: sub ? Column(mainAxisSize: MainAxisSize.min, children: [_arrow(true), const SizedBox(height: 4), _arrow(false)]) : evIcon(e.twice ? 'twice' : e.kind),
      ),
    );
    final minute = SizedBox(
      width: 44,
      child: Text(e.minute, textAlign: left ? TextAlign.left : TextAlign.right, style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700)),
    );
    final parts = <Widget>[minute, sign, const SizedBox(width: 10), Expanded(child: Align(alignment: left ? Alignment.centerLeft : Alignment.centerRight, child: who))];
    return Container(
      margin: EdgeInsets.symmetric(vertical: plain ? 0 : 3),
      padding: EdgeInsets.symmetric(horizontal: 12, vertical: plain ? 10 : 11),
      decoration: plain ? null : BoxDecoration(
        borderRadius: BorderRadius.circular(12),
        // the side's colour, soft, from its own edge
        gradient: LinearGradient(
          begin: left ? Alignment.centerLeft : Alignment.centerRight,
          end: left ? Alignment.centerRight : Alignment.centerLeft,
          colors: [color.withValues(alpha: 0.38), color.withValues(alpha: 0.12), color.withValues(alpha: 0)],
          stops: const [0, 0.35, 0.75],
        ),
      ),
      child: Row(children: left ? parts : parts.reversed.toList()),
    );
  }
}

class EmptyNote extends StatelessWidget {
  final String text;
  const EmptyNote(this.text);
  @override
  Widget build(BuildContext context) => Padding(padding: const EdgeInsets.all(24), child: Text(text, style: const TextStyle(color: Colors.white60)));
}

/// The league table, the two sides of this game marked.
class TableTab extends StatelessWidget {
  final MatchInfo info;
  final Game g;
  const TableTab(this.info, this.g, {super.key});
  @override
  Widget build(BuildContext context) {
    if (info.table.isEmpty) return const EmptyNote('No table for this competition.');
    // in the teams' colours, as the board's and the PC's (the owner, 2026-12-06)
    return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
      if (info.tableName.isNotEmpty)
        Padding(padding: const EdgeInsets.fromLTRB(8, 0, 8, 8), child: Text(info.tableName.toUpperCase(), style: const TextStyle(color: Colors.white54, letterSpacing: 1.3, fontSize: 12, fontWeight: FontWeight.w700))),
      ColorTable(info.table, g.path, {g.homeId, g.awayId}..remove('')),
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

/// Every team's colour in a competition, by its id, from ESPN's team list: kept for the app's life, one ask per
/// competition (the table's lines in their colours, the owner, 2026-12-06).
final _teamColors = <String, Future<Map<String, String>>>{};

Future<Map<String, String>> teamColorsOf(String path) => _teamColors[path] ??= () async {
      try {
        final r = await http.get(Uri.parse('https://site.api.espn.com/apis/site/v2/sports/$path/teams')).timeout(const Duration(seconds: 15));
        if (r.statusCode != 200) return <String, String>{};
        final out = <String, String>{};
        for (final sp in _l(_m(jsonDecode(utf8.decode(r.bodyBytes)))['sports'])) {
          for (final lg in _l(_m(sp)['leagues'])) {
            for (final t in _l(_m(lg)['teams'])) {
              final team = _m(_m(t)['team']);
              final c = _s(team['color']);
              if (c.length == 6) out[_s(team['id'])] = c;
            }
          }
        }
        return out;
      } catch (_) {
        _teamColors.remove(path);
        return <String, String>{};
      }
    }();
