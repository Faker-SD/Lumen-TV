import 'package:flutter/material.dart' hide TableRow;
import 'package:url_launcher/url_launcher.dart';

import 'face.dart';
import 'match_info.dart' show TableRow;
import 'sports.dart' show TeamBadge;
import 'sports_brain.dart';
import 'sports_list.dart' show nickFor;
import 'ui.dart';

/// The rest of a game's Facts, down the page (the owner, 2027-01-02): the best of each side, their last games and what
/// those say, where to watch, the stadium, the referee, and the two in the table. All from ESPN's summary of the game;
/// what it doesn't give isn't shown, and nothing is made up (it has no player ratings).

/// A game one of them played before; [own] and [theirs] the goals.
class PastGame {
  final String result, own, theirs, otherId, otherLogo;
  final bool home;
  final int at;
  const PastGame(this.result, this.own, this.theirs, this.otherId, this.otherLogo, this.home, this.at);
}

/// The one on top in something: "Shots", "4".
class Best {
  final String what, value, name, photo, position;
  const Best(this.what, this.value, this.name, this.photo, this.position);
}

class MatchMore {
  final List<PastGame> homeForm, awayForm;
  final List<Best> homeBest, awayBest;
  final String stadium, city, capacity, crowd, referee, weather, degrees;
  const MatchMore({
    this.homeForm = const [], this.awayForm = const [], this.homeBest = const [], this.awayBest = const [], this.stadium = '', this.city = '', this.capacity = '',
    this.crowd = '', this.referee = '', this.weather = '', this.degrees = '', //
  });
}

Map _m(Object? x) => x is Map ? x : const {};
List _l(Object? x) => x is List ? x : const [];
String _s(Object? x) => x == null ? '' : '$x';

String _thousands(Object? x) {
  final n = (num.tryParse(_s(x)) ?? 0).round();
  return n <= 0 ? '' : '$n'.replaceAllMapped(RegExp(r'(\d)(?=(\d{3})+$)'), (m) => '${m[1]},');
}

MatchMore parseMore(Map root, Game g) {
  final soccer = g.sport == 'Soccer';
  List<PastGame> form(String id) {
    final out = <PastGame>[];
    for (final x in _l(root['lastFiveGames'])) {
      if (id.isEmpty || _s(_m(_m(x)['team'])['id']) != id) continue;
      for (final y in _l(_m(x)['events'])) {
        final e = _m(y), other = _m(e['opponent']);
        final home = _s(e['homeTeamId']) == id;
        final own = _s(e[home ? 'homeTeamScore' : 'awayTeamScore']), theirs = _s(e[home ? 'awayTeamScore' : 'homeTeamScore']);
        final result = _s(e['gameResult']).toUpperCase();
        if (result.isEmpty || own.isEmpty || theirs.isEmpty) continue;
        final oid = _s(other['id']).isNotEmpty ? _s(other['id']) : _s(e[home ? 'awayTeamId' : 'homeTeamId']);
        var logo = _s(e['opponentLogo']).isNotEmpty ? _s(e['opponentLogo']) : _s(other['logo']);
        if (logo.isEmpty && soccer && oid.isNotEmpty) logo = 'https://a.espncdn.com/i/teamlogos/soccer/500/$oid.png';
        out.add(PastGame(result[0], own, theirs, oid, logo, home, DateTime.tryParse(_s(e['gameDate']))?.millisecondsSinceEpoch ?? 0));
      }
    }
    return (out..sort((a, b) => b.at - a.at)).take(5).toList();
  }

  List<Best> best(String id) {
    final out = <Best>[];
    // once the game is on: before it, they're the season's
    if (g.state == 'pre') return out;
    for (final x in _l(root['leaders'])) {
      if (id.isEmpty || _s(_m(_m(x)['team'])['id']) != id) continue;
      for (final y in _l(_m(x)['leaders'])) {
        final k = _m(y), t = _m(_l(k['leaders']).firstOrNull), a = _m(t['athlete']);
        final name = _s(a['displayName']), value = _s(t['displayValue']);
        if (name.isEmpty || value.isEmpty || value == '0') continue;
        final aid = _s(a['id']);
        var photo = _s(_m(a['headshot'])['href']);
        if (photo.isEmpty && soccer && aid.isNotEmpty) photo = 'https://a.espncdn.com/i/headshots/soccer/players/full/$aid.png';
        out.add(Best(_s(k['displayName']), value, name, photo, _s(_m(a['position'])['abbreviation'])));
        if (out.length == 3) return out;
      }
    }
    return out;
  }

  final gi = _m(root['gameInfo']), v = _m(gi['venue']), where = _m(v['address']), sky = _m(gi['weather']);
  final refs = [for (final o in _l(gi['officials'])) _m(o)];
  final ref = refs.where((o) => _s(_m(o['position'])['name'] ?? _m(o['position'])['displayName']).toLowerCase() == 'referee').firstOrNull ?? refs.firstOrNull ?? const {};
  return MatchMore(
    homeForm: form(g.homeId),
    awayForm: form(g.awayId),
    homeBest: best(g.homeId),
    awayBest: best(g.awayId),
    stadium: _s(v['fullName']),
    city: [_s(where['city']), _s(where['country'] ?? where['state'])].where((x) => x.isNotEmpty).toSet().join(', '),
    capacity: _thousands(v['capacity']),
    crowd: _thousands(gi['attendance']),
    referee: _s(ref['fullName'] ?? ref['displayName']),
    weather: _s(sky['displayValue'] ?? sky['conditionText']),
    degrees: _s(sky['temperature']),
  );
}

/// What a side's last games say, newest first; only what stands out.
List<String> insightsOf(String name, List<PastGame> l, {required bool soccer}) {
  if (l.length < 3) return const [];
  const words = ['', 'one', 'two', 'three', 'four', 'five'];
  int run(bool Function(PastGame) t) => l.takeWhile(t).length;
  final goal = soccer ? 'goals' : 'points';
  final out = <String>[];
  final won = run((x) => x.result == 'W'), lost = run((x) => x.result == 'L'), none = run((x) => x.result != 'W'), safe = run((x) => x.result != 'L');
  if (won >= 3) {
    out.add('$name won their last ${words[won]} games');
  } else if (lost >= 3) {
    out.add('$name lost their last ${words[lost]} games');
  } else if (none >= 3) {
    out.add('$name are winless in their last ${words[none]} games');
  } else if (safe >= 4) {
    out.add('$name are unbeaten in their last ${words[safe]} games');
  }
  if (soccer) {
    final n = l.length;
    final scored = [for (final x in l) int.tryParse(x.own) ?? 0], let = [for (final x in l) int.tryParse(x.theirs) ?? 0];
    final sum = scored.fold(0, (a, b) => a + b), against = let.fold(0, (a, b) => a + b);
    final dry = run((x) => x.own == '0'), shut = run((x) => x.theirs == '0');
    if (dry >= 2) {
      out.add("$name haven't scored in their last ${words[dry]} games");
    } else if (sum >= n * 2) {
      out.add('$name scored $sum $goal in their last ${words[n]} games');
    }
    if (shut >= 2) {
      out.add("$name haven't let in a goal in their last ${words[shut]} games");
    } else if (against >= n * 2) {
      out.add('$name let in $against $goal in their last ${words[n]} games');
    }
  }
  return out;
}

/// The boxes, each only when there's something for it.
class MoreFacts extends StatelessWidget {
  final MatchMore m;
  final List<TableRow> table;
  final Game g;
  final VoidCallback onTable;

  /// Each in the page's dark box.
  final Widget Function(Widget) box;
  const MoreFacts(this.m, this.table, this.g, {required this.onTable, required this.box, super.key});

  static Widget _title(String t) => Padding(padding: const EdgeInsets.fromLTRB(12, 6, 12, 10), child: Text(t, style: const TextStyle(fontSize: 16.5, fontWeight: FontWeight.w700)));
  static Widget _icon(IconData i) => Container(width: 34, height: 34, decoration: const BoxDecoration(color: Color(0xFF2C2C2F), shape: BoxShape.circle), child: Icon(i, size: 18, color: Colors.white));
  static const _line = Divider(height: 1, indent: 12, endIndent: 12, color: Color(0x14FFFFFF));

  @override
  Widget build(BuildContext context) {
    final soccer = g.sport == 'Soccer';
    final hi = insightsOf(nickFor(g, true), m.homeForm, soccer: soccer), ai = insightsOf(nickFor(g, false), m.awayForm, soccer: soccer);
    final two = [for (final r in table) if (r.id.isNotEmpty && (r.id == g.homeId || r.id == g.awayId)) r];
    return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
      if (m.homeBest.isNotEmpty || m.awayBest.isNotEmpty) box(_best()),
      if (m.homeForm.isNotEmpty || m.awayForm.isNotEmpty) box(_form()),
      if (hi.isNotEmpty || ai.isNotEmpty)
        box(Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [_title('Insights'), for (final (home, l) in [(true, hi), (false, ai)]) if (l.isNotEmpty) _said(home, l)])),
      if (g.networks.isNotEmpty)
        box(Padding(
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
          child: Row(children: [
            _icon(Icons.tv_rounded),
            const SizedBox(width: 14),
            Expanded(
              child: Wrap(spacing: 8, runSpacing: 8, children: [
                for (final n in g.networks.toSet().take(10))
                  Container(
                    padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
                    decoration: BoxDecoration(borderRadius: BorderRadius.circular(16), border: Border.all(color: Colors.white12)),
                    child: Text(n, style: const TextStyle(fontSize: 14)),
                  ),
              ]),
            ),
          ]),
        )),
      if (m.stadium.isNotEmpty) box(_stadium()),
      if (m.referee.isNotEmpty)
        box(Padding(
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
          child: Row(children: [
            _icon(Icons.sports_rounded),
            const SizedBox(width: 14),
            Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [const Text('Referee', style: TextStyle(color: Ink2.soft, fontSize: 13)), const SizedBox(height: 2), Text(m.referee, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w600))])),
          ]),
        )),
      if (two.length == 2) box(_two(two, soccer)),
    ]);
  }

  Widget _best() {
    Widget one(Best b, bool home) {
      final face = SizedBox(
        width: 46,
        height: 46,
        child: Stack(clipBehavior: Clip.none, children: [
          Container(
            decoration: const BoxDecoration(shape: BoxShape.circle, color: Color(0xFF47474A)),
            child: Face(b.photo, b.name, const Center(child: Icon(Icons.person_rounded, color: Colors.white38))),
          ),
          Positioned(left: home ? -4 : null, right: home ? null : -4, bottom: -3, child: TeamBadge(home ? g.homeLogo : g.awayLogo, size: 18)),
        ]),
      );
      final words = Expanded(
        child: Column(crossAxisAlignment: home ? CrossAxisAlignment.start : CrossAxisAlignment.end, children: [
          Text(b.name.split(' ').length > 1 ? b.name.split(' ').sublist(1).join(' ') : b.name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 15.5)),
          Text('${b.value} · ${b.what}', maxLines: 2, overflow: TextOverflow.ellipsis, textAlign: home ? TextAlign.left : TextAlign.right, style: const TextStyle(color: Ink2.soft, fontSize: 12.5)),
        ]),
      );
      return Row(children: home ? [face, const SizedBox(width: 12), words] : [words, const SizedBox(width: 12), face]);
    }

    final n = m.homeBest.length > m.awayBest.length ? m.homeBest.length : m.awayBest.length;
    return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
      _title('Top players'),
      for (var i = 0; i < n; i++) ...[
        if (i > 0) _line,
        Padding(
          padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 12),
          child: Row(children: [
            Expanded(child: i < m.homeBest.length ? one(m.homeBest[i], true) : const SizedBox()),
            const SizedBox(width: 10),
            Expanded(child: i < m.awayBest.length ? one(m.awayBest[i], false) : const SizedBox()),
          ]),
        ),
      ],
    ]);
  }

  Widget _form() {
    Widget one(PastGame p, bool home, bool newest) {
      final color = switch (p.result) { 'W' => const Color(0xFF3F9163), 'L' => const Color(0xFFC9443F), _ => const Color(0xFF7A7E83) };
      final own = TeamBadge(home ? g.homeLogo : g.awayLogo, size: 24), other = TeamBadge(p.otherLogo, size: 24);
      return Padding(
        padding: const EdgeInsets.symmetric(vertical: 7),
        child: Row(mainAxisSize: MainAxisSize.min, children: [
          p.home ? own : other,
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: 10),
            child: Column(mainAxisSize: MainAxisSize.min, children: [
              Container(
                constraints: const BoxConstraints(minWidth: 44),
                padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 3),
                alignment: Alignment.center,
                width: p.own.length + p.theirs.length > 3 ? 70 : 44,
                decoration: BoxDecoration(color: color, borderRadius: BorderRadius.circular(5)),
                child: Text(p.home ? '${p.own} - ${p.theirs}' : '${p.theirs} - ${p.own}', maxLines: 1, style: const TextStyle(fontSize: 14, fontWeight: FontWeight.w700)),
              ),
              // the last one
              Container(margin: const EdgeInsets.only(top: 3), width: 20, height: 2, color: newest ? color : Colors.transparent),
            ]),
          ),
          p.home ? other : own,
        ]),
      );
    }

    return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
      _title('Team form'),
      Padding(
        padding: const EdgeInsets.symmetric(horizontal: 12),
        child: Row(crossAxisAlignment: CrossAxisAlignment.start, mainAxisAlignment: MainAxisAlignment.spaceBetween, children: [
          for (final (home, l) in [(true, m.homeForm), (false, m.awayForm)]) Flexible(child: FittedBox(fit: BoxFit.scaleDown, child: Column(children: [for (final (i, p) in l.indexed) one(p, home, i == 0)]))),
        ]),
      ),
    ]);
  }

  Widget _said(bool home, List<String> l) {
    final hex = int.tryParse(home ? g.homeColor : g.awayColor, radix: 16);
    final c = hex == null ? Colors.white38 : Color(0xFF000000 | hex);
    return Padding(
      padding: const EdgeInsets.fromLTRB(12, 0, 12, 4),
      child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Padding(padding: const EdgeInsets.only(top: 8), child: TeamBadge(home ? g.homeLogo : g.awayLogo, size: 24)),
        const SizedBox(width: 14),
        Expanded(
          child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
            for (final t in l)
              Container(
                margin: const EdgeInsets.only(bottom: 8),
                clipBehavior: Clip.antiAlias,
                decoration: BoxDecoration(color: const Color(0xFF262629), borderRadius: BorderRadius.circular(8)),
                child: Container(
                  padding: const EdgeInsets.fromLTRB(12, 11, 10, 11),
                  decoration: BoxDecoration(border: Border(left: BorderSide(color: c.computeLuminance() < 0.03 ? Colors.white38 : c, width: 5))),
                  child: Text(t, style: const TextStyle(fontSize: 14.5, height: 1.25)),
                ),
              ),
          ]),
        ),
      ]),
    );
  }

  Widget _stadium() {
    final sky = [if (m.degrees.isNotEmpty) '${m.degrees}°', if (m.weather.isNotEmpty) m.weather].join(' · ');
    return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
      Padding(
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
        child: Row(children: [
          _icon(Icons.stadium_rounded),
          const SizedBox(width: 14),
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(m.stadium, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w600)),
              if (m.city.isNotEmpty) Text(m.city, style: const TextStyle(color: Ink2.soft, fontSize: 14)),
            ]),
          ),
          RoundIcon(Icons.place_rounded, () => launchUrl(Uri.https('maps.apple.com', '/', {'q': [m.stadium, m.city].where((x) => x.isNotEmpty).join(', ')}), mode: LaunchMode.externalApplication), tip: 'On the map', size: 36),
        ]),
      ),
      for (final (k, v) in [('Capacity', m.capacity), ('Attendance', m.crowd), ('Weather', sky)])
        if (v.isNotEmpty) ...[
          _line,
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
            child: Row(children: [Text(k, style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w600)), const SizedBox(width: 10), Expanded(child: Text(v, style: const TextStyle(fontSize: 15, color: Ink2.soft)))]),
          ),
        ],
    ]);
  }

  Widget _two(List<TableRow> l, bool soccer) {
    final heads = soccer ? const ['PL', 'W', 'D', 'L', 'GD', 'PTS'] : const ['W', 'L', 'PCT'];
    List<String> of(TableRow r) => soccer ? [r.played, r.wins, r.ties, r.losses, r.diff, r.points] : [r.wins, r.losses, r.pct];
    Widget cells(List<String> v, {bool head = false}) => Row(mainAxisSize: MainAxisSize.min, children: [
          for (final (i, x) in v.indexed)
            SizedBox(
              width: i >= v.length - 2 ? 38 : 28,
              child: FittedBox(fit: BoxFit.scaleDown, child: Text(x, style: TextStyle(fontSize: head ? 12.5 : 15, fontWeight: head || i == v.length - 1 ? FontWeight.w700 : FontWeight.w400))),
            ),
        ]);
    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onTap: onTable,
      child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(12, 6, 12, 10),
          child: Row(children: [
            if (g.leagueLogo.isNotEmpty) ...[TeamBadge(g.leagueLogo, size: 22), const SizedBox(width: 10)],
            Expanded(child: Text(g.league, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 16.5, fontWeight: FontWeight.w700))),
            const Icon(Icons.chevron_right_rounded, color: Ink2.soft),
          ]),
        ),
        Padding(padding: const EdgeInsets.fromLTRB(12, 0, 12, 4), child: Align(alignment: Alignment.centerRight, child: cells(heads, head: true))),
        for (final (i, r) in l.indexed) ...[
          if (i > 0) _line,
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 9),
            child: Row(children: [
              SizedBox(width: 26, child: Text(r.rank, style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700))),
              TeamBadge(r.logo.isNotEmpty ? r.logo : (r.id == g.homeId ? g.homeLogo : g.awayLogo), size: 24),
              const SizedBox(width: 10),
              Expanded(child: Text(nickFor(g, r.id == g.homeId), maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 15))),
              cells(of(r)),
            ]),
          ),
        ],
      ]),
    );
  }
}
