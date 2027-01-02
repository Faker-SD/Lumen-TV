import 'dart:convert';

import 'package:flutter/material.dart' hide TableRow;
import 'package:http/http.dart' as http;

import 'game_facts.dart' show WordTabs;
import 'match_info.dart' show TableRow;
import 'plain_table.dart';
import 'shrink_head.dart';
import 'sports.dart';
import 'sports_brain.dart';
import 'sports_list.dart';
import 'ui.dart';
import 'net_image.dart';

Color get _lime => Ink2.accent;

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
  int tab = 0, view = 1;
  List<TableRow>? table;
  List<String> groups = [];
  Map<String, List<TableRow>> byGroup = {};
  String group = '';
  List<Game>? games;
  // kept from the boards, so it's there at once (the owner, 2027-01-02: a ball showed for a while in its place)
  late String logo = Sports.i.logos[widget.l.name] ?? '';

  @override
  void initState() {
    super.initState();
    if (logo.isEmpty) {
      Sports.i.logoFor(widget.l).then((_) {
        final u = Sports.i.logos[widget.l.name] ?? '';
        if (mounted && logo.isEmpty && u.isNotEmpty) setState(() => logo = u);
      });
    }
    _table();
    _games();
  }

  Future<void> _table() async {
    try {
      final r = await http.get(Uri.parse('https://site.api.espn.com/apis/v2/sports/${widget.l.path}/standings')).timeout(const Duration(seconds: 15));
      final j = jsonDecode(utf8.decode(r.bodyBytes));
      final out = <String, List<TableRow>>{};
      void read(Map g, String name) {
        final rows = <TableRow>[];
        for (final e0 in _l(_m(g['standings'])['entries'])) {
          final e = _m(e0);
          final t = _m(e['team']);
          final st = <String, String>{};
          for (final s0 in _l(e['stats'])) {
            final s = _m(s0);
            st['${s['name']}'] = '${s['displayValue'] ?? s['value'] ?? ''}';
          }
          // the crest for a dark page when there's one (Juventus' black one wasn't seen)
          final logos = _l(t['logos']);
          final dark = logos.where((x) => _l(_m(x)['rel']).contains('dark')).firstOrNull ?? logos.firstOrNull;
          rows.add(TableRow('${t['id'] ?? ''}', '${t['shortDisplayName'] ?? t['displayName'] ?? ''}', dark == null ? '' : '${_m(dark)['href']}', st['rank'] ?? '', st['gamesPlayed'] ?? '',
              st['pointDifferential'] ?? '', st['points'] ?? '', st['wins'] ?? '', st['losses'] ?? '', st['winPercent'] ?? '',
              ties: st['ties'] ?? '', goalsFor: st['pointsFor'] ?? '', goalsAgainst: st['pointsAgainst'] ?? '', zone: '${_m(e['note'])['color'] ?? ''}'.replaceFirst('#', '')));
        }
        if (rows.isNotEmpty) {
          int rank(TableRow x) => int.tryParse(x.rank) ?? 999;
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
        if (logo.isEmpty) logo = _logoOf(lg);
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
    Widget badge(double size) => SizedBox(
          width: size,
          height: size,
          child: logo.isEmpty
              ? Icon(sportIcons[widget.l.sport] ?? Icons.emoji_events_rounded, size: size * 0.7, color: Colors.white24)
              : netImage(logo, fit: BoxFit.contain, errorBuilder: (_, __, ___) => Icon(Icons.emoji_events_rounded, size: size * 0.7, color: Colors.white24)),
        );
    final country = countryOfFlag(f), text = MediaQuery.textScalerOf(context);
    return Scaffold(
      backgroundColor: Colors.black,
      body: ShrinkScroll(
        tab: tab,
        tall: 8 + (text.scale(25) * 1.25 + text.scale(15) * 1.4).clamp(58.0, 200.0) + 10,
        bar: (t) => _bar(t, badge(28)),
        large: Padding(
          padding: const EdgeInsets.fromLTRB(20, 8, 20, 10),
          child: Row(children: [
            badge(56),
            const SizedBox(width: 16),
            Expanded(
              child: Column(mainAxisAlignment: MainAxisAlignment.center, crossAxisAlignment: CrossAxisAlignment.start, children: [
                Text(widget.l.name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 25, height: 1.2, fontWeight: FontWeight.w800)),
                if (country.isNotEmpty) Text(country, maxLines: 1, style: const TextStyle(color: Ink2.soft, fontSize: 15)),
              ]),
            ),
          ]),
        ),
        tabs: WordTabs([(0, table != null && table!.isEmpty ? 'Knockout' : 'Table'), (1, 'Fixtures')], tab, (i) => setState(() => tab = i), spread: false),
        children: [
          const SizedBox(height: 12),
          if (tab == 0) ..._tableView() else ..._fixtures(),
          SizedBox(height: 40 + MediaQuery.paddingOf(context).bottom),
        ],
      ),
    );
  }

  Widget _bar(double t, Widget badge) {
    final gone = (1 - t * 2.2).clamp(0.0, 1.0), come = ((t - 0.55) / 0.45).clamp(0.0, 1.0);
    ButtonStyle look(bool on) => FilledButton.styleFrom(
        backgroundColor: on ? Ink2.accent : const Color(0xFF333336), foregroundColor: Colors.white, minimumSize: const Size(0, 44), padding: const EdgeInsets.symmetric(horizontal: 16), visualDensity: VisualDensity.standard, tapTargetSize: MaterialTapTargetSize.shrinkWrap);
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 7),
      child: ListenableBuilder(
        listenable: Sports.i,
        builder: (context, _) {
          final inSports = Sports.i.inSports(widget.l), first = Sports.i.leagueOrder.isNotEmpty && Sports.i.leagueOrder.first == widget.l.name;
          return Row(children: [
            RoundIcon(Icons.arrow_back_ios_new_rounded, () => Navigator.pop(context), tip: 'Back'),
            Expanded(
              child: LayoutBuilder(
                builder: (context, box) => Row(children: [
            Expanded(
              child: come == 0
                  ? const SizedBox()
                  : Opacity(
                      opacity: come,
                      child: Padding(
                        padding: const EdgeInsets.symmetric(horizontal: 12),
                        child: Row(children: [badge, const SizedBox(width: 10), Flexible(child: Text(widget.l.name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w700)))]),
                      ),
                    ),
            ),
            // both keys a little smaller where there isn't the room
            ConstrainedBox(
              constraints: BoxConstraints(maxWidth: box.maxWidth),
              child: FittedBox(
                fit: BoxFit.scaleDown,
                child: Row(mainAxisSize: MainAxisSize.min, children: [
            // on Sports or not, without following it first (the owner, 2026-12-16: a competition his team plays in)
            ClipRect(
              child: Align(
                alignment: Alignment.centerLeft,
                widthFactor: 1 - t,
                child: Opacity(
                  opacity: gone,
                  child: Padding(
                    padding: const EdgeInsets.only(right: 8),
                    child: FilledButton.icon(
                      style: look(false),
                      onPressed: () {
                        Sports.i.putInSports(widget.l, !inSports);
                        toast(context, inSports ? '${widget.l.name} taken off Sports' : '${widget.l.name} is on Sports', icon: inSports ? Icons.remove_circle_outline_rounded : Icons.check_circle_rounded);
                      },
                      icon: Icon(inSports ? Icons.check_rounded : Icons.add_rounded, size: 18),
                      label: Text(inSports ? 'In Sports' : 'Add to Sports', maxLines: 1, style: const TextStyle(fontWeight: FontWeight.w700)),
                    ),
                  ),
                ),
              ),
            ),
            FilledButton(
              style: look(first),
              onPressed: () {
                final names = [for (final l in Sports.i.ordered) l.name]..remove(widget.l.name);
                // following puts it first everywhere; letting go puts it back with the rest
                Sports.i.setOrder(first ? [...names] : [widget.l.name, ...names]);
              },
              child: Text(first ? 'Following' : 'Follow', maxLines: 1, style: const TextStyle(fontWeight: FontWeight.w700)),
            ),
                ]),
              ),
            ),
                ]),
              ),
            ),
          ]);
        },
      ),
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
              Text(short(x.homeShort, x.home), style: const TextStyle(fontWeight: FontWeight.w700)),
              Text(short(x.awayShort, x.away), style: const TextStyle(fontWeight: FontWeight.w700)),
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
    return [
      Padding(
        padding: const EdgeInsets.symmetric(horizontal: 8),
        child: Row(children: [
          Expanded(child: PillChoice(const ['Short', 'Full', 'Form'], view, (v) => setState(() => view = v))),
          if (groups.length > 1) ...[
            const SizedBox(width: 8),
            PopupMenuButton<String>(
              initialValue: group,
              color: const Color(0xFF27272A),
              onSelected: (g) => setState(() {
                group = g;
                table = byGroup[g];
              }),
              itemBuilder: (c) => [for (final g in groups) PopupMenuItem(value: g, child: Text(g))],
              child: Container(
                height: 38,
                padding: const EdgeInsets.only(left: 14, right: 8),
                decoration: BoxDecoration(color: const Color(0xFF1D1D1F), borderRadius: BorderRadius.circular(19)),
                child: Row(children: [
                  ConstrainedBox(constraints: const BoxConstraints(maxWidth: 110), child: Text(group.isEmpty ? 'Group' : group, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 14, fontWeight: FontWeight.w600))),
                  const Icon(Icons.keyboard_arrow_down_rounded, size: 20),
                ]),
              ),
            ),
          ],
        ]),
      ),
      const SizedBox(height: 10),
      Padding(
        padding: const EdgeInsets.symmetric(horizontal: 8),
        child: PlainTable(t, path: widget.l.path, league: widget.l.name, short: view == 0, insteadTitle: 'Last games', instead: view != 2 ? null : (r) => Row(mainAxisSize: MainAxisSize.min, children: [
          for (final e in _form(r.id))
            GestureDetector(
              // the game it was, and how it ended
              onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => GamePage(e.value))),
              child: Tooltip(
                message: '${e.value.home} ${e.value.homeScore}\u2013${e.value.awayScore} ${e.value.away}',
                child: Container(
                  width: 25,
                  height: 25,
                  margin: const EdgeInsets.only(left: 5),
                  alignment: Alignment.center,
                  decoration: BoxDecoration(
                      color: e.key == 'W' ? const Color(0xFF3F9163) : e.key == 'L' ? const Color(0xFFC9443F) : const Color(0xFF7A7E83), borderRadius: BorderRadius.circular(6)),
                  child: Text(e.key, style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 13)),
                ),
              ),
            ),
        ])),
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
          margin: const EdgeInsets.fromLTRB(8, 0, 8, 10),
          decoration: BoxDecoration(color: const Color(0xFF1D1D1F), borderRadius: BorderRadius.circular(18)),
          clipBehavior: Clip.antiAlias,
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Padding(padding: const EdgeInsets.fromLTRB(20, 16, 20, 8), child: Text(name(d), style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w700))),
            const Divider(height: 1, color: Colors.white10),
            for (final x in days[d]!) ScoreLine(x),
          ]),
        );
    return [
      for (final d in ahead) box(d),
      if (back.isNotEmpty) Padding(padding: EdgeInsets.fromLTRB(22, 12, 20, 12), child: Text('Results', style: TextStyle(fontSize: 22, fontWeight: FontWeight.w700, color: _lime))),
      for (final d in back) box(d),
    ];
  }
}
