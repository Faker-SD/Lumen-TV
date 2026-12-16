import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;

import 'sports.dart';
import 'team_page.dart';
import 'sports_brain.dart';
import 'sports_list.dart';
import 'ui.dart';
import 'net_image.dart';

const _lime = Color(0xFFFF6A3D);

class _Row {
  final String id, name, logo, note;
  final Map<String, String> st;
  _Row(this.id, this.name, this.logo, this.note, this.st);
}

Map _m(Object? x) => x is Map ? x : const {};
List _l(Object? x) => x is List ? x : const [];

/// A competition: its table (short, full, form) and its games before and after today.
class LeaguePage extends StatefulWidget {
  final League l;
  const LeaguePage(this.l, {super.key});
  @override
  State<LeaguePage> createState() => _LeaguePageState();
}

class _LeaguePageState extends State<LeaguePage> {
  int tab = 0, view = 0;
  List<_Row>? table;
  List<String> groups = [];
  Map<String, List<_Row>> byGroup = {};
  String group = '';
  List<Game>? games;
  String logo = '';

  @override
  void initState() {
    super.initState();
    _table();
    _games();
  }

  Future<void> _table() async {
    try {
      final r = await http.get(Uri.parse('https://site.api.espn.com/apis/v2/sports/${widget.l.path}/standings')).timeout(const Duration(seconds: 15));
      final j = jsonDecode(utf8.decode(r.bodyBytes));
      final out = <String, List<_Row>>{};
      void read(Map g, String name) {
        final rows = <_Row>[];
        for (final e0 in _l(_m(g['standings'])['entries'])) {
          final e = _m(e0);
          final t = _m(e['team']);
          final st = <String, String>{};
          for (final s0 in _l(e['stats'])) {
            final s = _m(s0);
            st['${s['name']}'] = '${s['displayValue'] ?? s['value'] ?? ''}';
          }
          final logos = _l(t['logos']);
          rows.add(_Row('${t['id'] ?? ''}', '${t['shortDisplayName'] ?? t['displayName'] ?? ''}', logos.isEmpty ? '' : '${_m(logos.first)['href']}',
              '${_m(e['note'])['color'] ?? ''}', st));
        }
        if (rows.isNotEmpty) {
          int rank(_Row x) => int.tryParse(x.st['rank'] ?? '') ?? 999;
          rows.sort((a, b) => rank(a) - rank(b));
          out[name] = rows;
        }
      }

      final root = _m(j);
      if (_m(root['standings']).isNotEmpty) read(root, widget.l.name);
      for (final c in _l(root['children'])) {
        read(_m(c), '${_m(c)['name'] ?? ''}');
      }
      if (!mounted) return;
      setState(() {
        byGroup = out;
        groups = out.keys.toList();
        group = groups.isEmpty ? '' : groups.first;
        table = out[group] ?? [];
      });
    } catch (_) {
      if (mounted) setState(() => table = []);
    }
  }

  static String _d(DateTime d) => '${d.year}${'${d.month}'.padLeft(2, '0')}${'${d.day}'.padLeft(2, '0')}';

  /// Six weeks back (for the results and each side's form) and three ahead, a week per ask, all at once.
  Future<void> _games() async {
    final now = DateTime.now();
    // the competition by its address: the page may hold another copy of it (Fixtures and Form came up empty)
    var k = leagues.indexWhere((x) => x.path == widget.l.path && x.name == widget.l.name);
    if (k < 0) k = leagues.indexWhere((x) => x.path == widget.l.path);
    // one Lumen doesn't list (opened from a team's game, the owner 2026-12-16) is read by its own address
    final lg0 = k >= 0 ? leagues[k] : widget.l;
    try {
      final asks = <Future<http.Response?>>[];
      for (var d = -45; d <= 21; d += 7) {
        final a = now.add(Duration(days: d)), b = now.add(Duration(days: d + 6));
        final u = 'https://site.api.espn.com/apis/site/v2/sports/${widget.l.path}/scoreboard?limit=500&dates=${_d(a)}-${_d(b)}';
        asks.add(http.get(Uri.parse(u)).timeout(const Duration(seconds: 20)).then<http.Response?>((r) => r).catchError((_) => null));
      }
      final got = <Game>[];
      final seen = <String>{};
      Map lg = const {};
      for (final r in await Future.wait(asks)) {
        if (r == null || r.statusCode != 200) continue;
        final body = utf8.decode(r.bodyBytes);
        for (final g in parseBoard(boardFor(lg0, body))) {
          if (seen.add(g.eventId.isEmpty ? '${g.home}|${g.away}|${g.startMs}' : g.eventId)) got.add(g);
        }
        if (lg.isEmpty) {
          final ls = _l(_m(jsonDecode(body))['leagues']);
          if (ls.isNotEmpty) lg = _m(ls.first);
        }
      }
      // nothing by the week: day by day, as Sports asks (a few at a time)
      if (got.isEmpty) {
        final days = [for (var d = -35; d <= 14; d++) now.add(Duration(days: d))];
        var next = 0;
        Future<void> worker() async {
          while (next < days.length) {
            final day = days[next++];
            try {
              final r = await http.get(Uri.parse('https://site.api.espn.com/apis/site/v2/sports/${widget.l.path}/scoreboard?dates=${_d(day)}')).timeout(const Duration(seconds: 15));
              if (r.statusCode != 200) continue;
              final body = utf8.decode(r.bodyBytes);
              for (final g in parseBoard(boardFor(lg0, body))) {
                if (seen.add(g.eventId.isEmpty ? '${g.home}|${g.away}|${g.startMs}' : g.eventId)) got.add(g);
              }
              if (lg.isEmpty) {
                final ls = _l(_m(jsonDecode(body))['leagues']);
                if (ls.isNotEmpty) lg = _m(ls.first);
              }
            } catch (_) {}
          }
        }

        await Future.wait([for (var w = 0; w < 8; w++) worker()]);
      }
      got.sort((a, b) => a.startMs - b.startMs);
      if (!mounted) return;
      setState(() {
        games = got;
        logo = _logoOf(lg);
      });
      if (logo.isEmpty) {
        final r2 = await http.get(Uri.parse('https://site.api.espn.com/apis/site/v2/sports/${widget.l.path}/scoreboard')).timeout(const Duration(seconds: 12));
        final ls2 = _l(_m(jsonDecode(utf8.decode(r2.bodyBytes)))['leagues']);
        final lg2 = ls2.isEmpty ? const {} : _m(ls2.first);
        var u = _logoOf(lg2);
        // ESPN's own address for a league's badge, by its number
        if (u.isEmpty && '${lg2['id'] ?? ''}'.isNotEmpty && widget.l.path.startsWith('soccer/')) u = 'https://a.espncdn.com/i/leaguelogos/soccer/500-dark/${lg2['id']}.png';
        if (mounted && u.isNotEmpty) setState(() => logo = u);
      }
    } catch (_) {
      if (mounted) setState(() => games = []);
    }
  }

  /// The badge for a dark page ("dark" among its uses), else the first.
  String _logoOf(Map lg) {
    final logos = _l(lg['logos']);
    for (final x in logos) {
      if (_l(_m(x)['rel']).contains('dark')) return '${_m(x)['href']}';
    }
    return logos.isEmpty ? '' : '${_m(logos.first)['href']}';
  }

  /// A side's last four, oldest first: W, D or L, each with its game (tapped, it opens).
  List<MapEntry<String, Game>> _form(String id) {
    final played = (games ?? []).where((g) => g.state == 'post' && (g.homeId == id || g.awayId == id)).toList()..sort((a, b) => b.startMs - a.startMs);
    final out = <MapEntry<String, Game>>[];
    for (final g in played.take(4)) {
      final h = int.tryParse(g.homeScore) ?? 0, a = int.tryParse(g.awayScore) ?? 0;
      final mine = g.homeId == id ? h : a, theirs = g.homeId == id ? a : h;
      out.add(MapEntry(mine > theirs ? 'W' : mine == theirs ? 'D' : 'L', g));
    }
    return out.reversed.toList();
  }

  @override
  Widget build(BuildContext context) {
    final f = leagueFlag(widget.l.path);
    return Scaffold(
      backgroundColor: Colors.black,
      appBar: AppBar(backgroundColor: Colors.black, actions: [
        // on Sports or not, without following it first (the owner, 2026-12-16: a competition his team plays in)
        ListenableBuilder(
          listenable: Sports.i,
          builder: (context, _) {
            final on = Sports.i.inSports(widget.l);
            return Padding(
              padding: const EdgeInsets.only(right: 8),
              child: FilledButton.tonalIcon(
                style: FilledButton.styleFrom(backgroundColor: const Color(0xFF22252B), foregroundColor: Colors.white),
                onPressed: () {
                  Sports.i.putInSports(widget.l, !on);
                  toast(context, on ? '${widget.l.name} taken off Sports' : '${widget.l.name} is on Sports',
                      icon: on ? Icons.remove_circle_outline_rounded : Icons.check_circle_rounded);
                },
                icon: Icon(on ? Icons.check_rounded : Icons.add_rounded, size: 18),
                label: Text(on ? 'In Sports' : 'Add to Sports', style: const TextStyle(fontWeight: FontWeight.w800)),
              ),
            );
          },
        ),
        ListenableBuilder(
          listenable: Sports.i,
          builder: (context, _) {
            final on = Sports.i.leagueOrder.isNotEmpty && Sports.i.leagueOrder.first == widget.l.name;
            return Padding(
              padding: const EdgeInsets.only(right: 12),
              child: FilledButton.tonal(
                style: FilledButton.styleFrom(backgroundColor: on ? Ink2.accent : const Color(0xFF22252B), foregroundColor: Colors.white),
                onPressed: () {
                  final names = [for (final l in Sports.i.ordered) l.name]..remove(widget.l.name);
                  // following puts it first everywhere; letting go puts it back with the rest
                  Sports.i.setOrder(on ? [...names] : [widget.l.name, ...names]);
                },
                child: Text(on ? 'Following' : 'Follow', style: const TextStyle(fontWeight: FontWeight.w800)),
              ),
            );
          },
        ),
      ]),
      body: ListView(padding: const EdgeInsets.only(bottom: 40), children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(20, 6, 20, 16),
          child: Row(children: [
            SizedBox(
              width: 64,
              height: 64,
              child: logo.isEmpty ? Icon(sportIcons[widget.l.sport] ?? Icons.emoji_events_rounded, size: 44) : netImage(logo, fit: BoxFit.contain, errorBuilder: (_, __, ___) => const Icon(Icons.emoji_events_rounded, size: 44)),
            ),
            const SizedBox(width: 16),
            Expanded(
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Text(widget.l.name, style: const TextStyle(fontSize: 28, fontWeight: FontWeight.w900)),
                if (countryOfFlag(f).isNotEmpty) Text(countryOfFlag(f), style: const TextStyle(color: Colors.white60, fontSize: 17)),
              ]),
            ),
          ]),
        ),
        Padding(
          padding: const EdgeInsets.symmetric(horizontal: 16),
          child: Row(children: [
            for (final t in [table != null && table!.isEmpty ? 'Knockout' : 'Table', 'Fixtures'])
              GestureDetector(
                onTap: () => setState(() => tab = t == 'Fixtures' ? 1 : 0),
                child: Padding(
                  padding: const EdgeInsets.fromLTRB(4, 6, 26, 10),
                  child: Text(t, style: TextStyle(fontSize: 21, fontWeight: FontWeight.w800, color: (tab == 0) == (t != 'Fixtures') ? Colors.white : Colors.white38)),
                ),
              ),
          ]),
        ),
        if (tab == 0) ..._tableView() else ..._fixtures(),
      ]),
    );
  }

  /// A cup with no table: its ties as small boxes (both badges, short names, the day), soonest round first.
  List<Widget> _knockout() {
    final g = games;
    if (g == null) return [const Padding(padding: EdgeInsets.all(40), child: Center(child: CircularProgressIndicator()))];
    if (g.isEmpty) return [const Padding(padding: EdgeInsets.all(24), child: Text('No ties for this competition yet.', style: TextStyle(color: Colors.white60)))];
    const m = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
    final now = DateTime.now().millisecondsSinceEpoch;
    final l = [...g]..sort((a, b) => a.startMs - b.startMs);
    final next = l.where((x) => x.startMs > now - 3 * 86400000).toList();
    Widget box(Game x) {
      final d = DateTime.fromMillisecondsSinceEpoch(x.startMs);
      String short(String s, String full) => s.isNotEmpty ? s : (full.length > 3 ? full.substring(0, 3).toUpperCase() : full);
      return GestureDetector(
        onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => GamePage(x))),
        child: Container(
          width: 150,
          padding: const EdgeInsets.symmetric(vertical: 12, horizontal: 8),
          decoration: BoxDecoration(color: const Color(0xFF1C1D21), borderRadius: BorderRadius.circular(16)),
          child: Column(children: [
            Row(mainAxisAlignment: MainAxisAlignment.spaceEvenly, children: [TeamBadge(x.homeLogo, size: 34), TeamBadge(x.awayLogo, size: 34)]),
            const SizedBox(height: 6),
            Row(mainAxisAlignment: MainAxisAlignment.spaceEvenly, children: [
              Text(short(x.homeShort, x.home), style: const TextStyle(fontWeight: FontWeight.w800)),
              Text(short(x.awayShort, x.away), style: const TextStyle(fontWeight: FontWeight.w800)),
            ]),
            Text(x.state == 'pre' ? '${m[d.month - 1]} ${d.day}' : scoreOf(x, sep: ' - '), style: const TextStyle(color: Colors.white60)),
          ]),
        ),
      );
    }

    return [
      Padding(
        padding: const EdgeInsets.fromLTRB(16, 8, 16, 0),
        child: Wrap(spacing: 10, runSpacing: 10, children: [for (final x in (next.isEmpty ? l.reversed.take(16).toList().reversed : next.take(24))) box(x)]),
      ),
    ];
  }

  List<Widget> _tableView() {
    final t = table;
    if (t == null) return [const Padding(padding: EdgeInsets.all(40), child: Center(child: CircularProgressIndicator()))];
    if (t.isEmpty) return _knockout();
    final soccer = t.any((r) => (r.st['points'] ?? '').isNotEmpty);
    const head = TextStyle(color: Colors.white70, fontWeight: FontWeight.w800, fontSize: 14);
    Widget c(String s, {double w = 40, bool bold = false, TextStyle? style}) =>
        SizedBox(width: w, child: Text(s, textAlign: TextAlign.center, style: style ?? TextStyle(fontSize: 15.5, fontWeight: bold ? FontWeight.w900 : FontWeight.w500)));
    final cols = view == 1
        ? (soccer ? ['PL', 'W', 'D', 'L', '+/-', 'GD', 'PTS'] : ['GP', 'W', 'L', 'PCT', 'GB'])
        : (soccer ? ['PL', 'GD', 'PTS'] : ['W', 'L', 'PCT']);
    String val(_Row r, String k) {
      final s = r.st;
      switch (k) {
        case 'PL':
        case 'GP':
          return s['gamesPlayed'] ?? '';
        case 'W':
          return s['wins'] ?? '';
        case 'D':
          return s['ties'] ?? '';
        case 'L':
          return s['losses'] ?? '';
        case '+/-':
          return '${s['pointsFor'] ?? ''}-${s['pointsAgainst'] ?? ''}';
        case 'GD':
          return s['pointDifferential'] ?? '';
        case 'PTS':
          return s['points'] ?? '';
        case 'PCT':
          return s['winPercent'] ?? '';
        case 'GB':
          return s['gamesBehind'] ?? '';
      }
      return '';
    }

    double w(String k) => k == '+/-' ? 58 : (view == 1 ? 32 : 46);
    return [
      Padding(
        padding: const EdgeInsets.symmetric(horizontal: 12),
        child: Row(children: [
          Expanded(
            child: SegmentedButton<int>(
              segments: const [ButtonSegment(value: 0, label: Text('Short')), ButtonSegment(value: 1, label: Text('Full')), ButtonSegment(value: 2, label: Text('Form'))],
              selected: {view},
              showSelectedIcon: false,
              onSelectionChanged: (v) => setState(() => view = v.first),
            ),
          ),
          if (groups.length > 1) ...[
            const SizedBox(width: 8),
            PopupMenuButton<String>(
              initialValue: group,
              onSelected: (g) => setState(() {
                group = g;
                table = byGroup[g];
              }),
              itemBuilder: (c) => [for (final g in groups) PopupMenuItem(value: g, child: Text(g))],
              child: Container(
                padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
                decoration: BoxDecoration(color: const Color(0xFF1A1C20), borderRadius: BorderRadius.circular(20)),
                child: const Row(children: [Text('Group', style: TextStyle(fontWeight: FontWeight.w700)), Icon(Icons.keyboard_arrow_down_rounded)]),
              ),
            ),
          ],
        ]),
      ),
      const SizedBox(height: 12),
      Container(
        margin: const EdgeInsets.symmetric(horizontal: 12),
        decoration: BoxDecoration(color: const Color(0xFF1A1C20), borderRadius: BorderRadius.circular(20)),
        clipBehavior: Clip.antiAlias,
        child: Column(children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(16, 16, 12, 12),
            child: Row(children: [
              const SizedBox(width: 28, child: Text('#', style: head)),
              const Expanded(child: Text('Team', style: head)),
              if (view == 2) const Text('LAST MATCHES', style: head) else for (final k in cols) c(k, w: w(k), style: head),
            ]),
          ),
          for (final r in t)
            // a team tapped: its own page, to follow or not
            GestureDetector(
              behavior: HitTestBehavior.opaque,
              onTap: () => Navigator.of(context).push(MaterialPageRoute(
                  builder: (_) => TeamPage(id: r.id, name: r.name, logo: r.logo, path: widget.l.path, league: widget.l.name))),
              child: Container(
              decoration: BoxDecoration(
                border: Border(
                  top: const BorderSide(color: Colors.white10),
                  left: BorderSide(color: r.note.length == 6 ? Color(0xFF000000 | int.parse(r.note, radix: 16)) : Colors.transparent, width: 4),
                ),
              ),
              padding: const EdgeInsets.fromLTRB(12, 12, 12, 12),
              child: Row(children: [
                SizedBox(width: 28, child: Text(r.st['rank'] ?? '', style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w600))),
                TeamBadge(r.logo, size: 28),
                const SizedBox(width: 10),
                Expanded(child: Text(r.name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 16.5))),
                if (view == 2)
                  Row(children: [
                    for (final e in _form(r.id))
                      GestureDetector(
                        // the game it was, and how it ended
                        onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => GamePage(e.value))),
                        child: Tooltip(
                          message: '${e.value.home} ${e.value.homeScore}–${e.value.awayScore} ${e.value.away}',
                          child: Container(
                            width: 28,
                            height: 28,
                            margin: const EdgeInsets.only(left: 5),
                            alignment: Alignment.center,
                            decoration: BoxDecoration(
                                color: e.key == 'W' ? const Color(0xFF2E9B4E) : e.key == 'L' ? const Color(0xFFD33A33) : const Color(0xFF6B6F78),
                                borderRadius: BorderRadius.circular(6)),
                            child: Text(e.key, style: const TextStyle(fontWeight: FontWeight.w900)),
                          ),
                        ),
                      ),
                  ])
                else
                  for (final k in cols) c(val(r, k), w: w(k), bold: k == 'PTS' || k == 'PCT'),
              ]),
            ),
            ),
        ]),
      ),
    ];
  }

  List<Widget> _fixtures() {
    final g = games;
    if (g == null) return [const Padding(padding: EdgeInsets.all(40), child: Center(child: CircularProgressIndicator()))];
    if (g.isEmpty) return [const Padding(padding: EdgeInsets.all(24), child: Text('No games around now.', style: TextStyle(color: Colors.white60)))];
    final now = DateTime.now();
    final today = DateTime(now.year, now.month, now.day);
    final days = <DateTime, List<Game>>{};
    for (final x in g) {
      final d = DateTime.fromMillisecondsSinceEpoch(x.startMs);
      (days[DateTime(d.year, d.month, d.day)] ??= []).add(x);
    }
    final ahead = days.keys.where((d) => !d.isBefore(today)).toList()..sort();
    final back = days.keys.where((d) => d.isBefore(today)).toList()..sort((a, b) => b.compareTo(a));
    const wd = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday'];
    const mo = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'];
    String name(DateTime d) => d == today
        ? 'Today'
        : d == today.add(const Duration(days: 1))
            ? 'Tomorrow'
            : d == today.subtract(const Duration(days: 1))
                ? 'Yesterday'
                : '${wd[d.weekday - 1]}, ${mo[d.month - 1]} ${d.day}';
    Widget box(DateTime d) => Container(
          margin: const EdgeInsets.fromLTRB(12, 0, 12, 14),
          decoration: BoxDecoration(color: const Color(0xFF1A1C20), borderRadius: BorderRadius.circular(20)),
          clipBehavior: Clip.antiAlias,
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Padding(padding: const EdgeInsets.fromLTRB(20, 16, 20, 8), child: Text(name(d), style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w800))),
            const Divider(height: 1, color: Colors.white10),
            for (final x in days[d]!) ScoreLine(x),
          ]),
        );
    return [
      for (final d in ahead) box(d),
      if (back.isNotEmpty) const Padding(padding: EdgeInsets.fromLTRB(22, 12, 20, 12), child: Text('Results', style: TextStyle(fontSize: 22, fontWeight: FontWeight.w800, color: _lime))),
      for (final d in back) box(d),
    ];
  }
}
