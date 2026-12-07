import 'package:flutter/material.dart' hide TableRow;
import 'package:shared_preferences/shared_preferences.dart';

import 'vpn_key.dart';
import 'multi.dart';
import 'match_info.dart';
import 'sports.dart';
import 'sports_brain.dart';
import 'team_page.dart';
import 'ui.dart';

/// Sports as the TV's board (the owner, 2026-12-05, to try on the phone): My Sports, All Events and Tables; the
/// days; the sports; each game a card with both sides in their colours fading across, their records, the score
/// and the minute. Tap: the game's page. The old look stays one tap away (⇄).
class SportsBoard extends StatefulWidget {
  const SportsBoard({super.key});
  @override
  State<SportsBoard> createState() => _SportsBoardState();
}

const _navy = Color(0xFF161A2E);
const _blue = Color(0xFF5CC8FF);
const _red = Color(0xFFE5304A);

Color teamColor(String hex, Color fallback) {
  final v = int.tryParse(hex, radix: 16);
  if (hex.length != 6 || v == null) return fallback;
  final c = Color(0xFF000000 | v);
  // near-black or near-white teams: a little lifted, so the band still reads
  final l = c.computeLuminance();
  if (l < 0.03) return Color.lerp(c, const Color(0xFF3A4060), 0.5)!;
  if (l > 0.85) return Color.lerp(c, const Color(0xFF8890A8), 0.45)!;
  return c;
}

/// A colour fading across into the card: full at the start, half by the middle, almost gone at the end.
LinearGradient fadeOf(Color c) => LinearGradient(colors: [
      Color.lerp(c, _navy, 0.08)!,
      Color.lerp(c, _navy, 0.5)!,
      Color.lerp(c, _navy, 0.88)!,
    ]);

class _SportsBoardState extends State<SportsBoard> {
  /// Each competition's team colours by team id, for its table (match_info.dart).
  final _leagueColors = <String, Map<String, String>>{};

  void _wantColors(String path) {
    if (path.isEmpty || _leagueColors.containsKey(path)) return;
    _leagueColors[path] = const {};
    teamColorsOf(path).then((m) {
      if (mounted && m.isNotEmpty) setState(() => _leagueColors[path] = m);
    });
  }

  /// 0 My Sports, 1 All Events, 2 Tables.
  int mode = 1;
  int day = 0;
  String sport = 'All';

  /// How the games are put (the owner, 2026-12-07): yours (your sports and leagues' order), by time, latest first,
  /// by competition, your teams first. Kept.
  String sortBy = 'mine';
  static const _sorts = {
    'mine': ('Your order', 'Your sports, then your leagues, as in Edit League List', Icons.star_outline_rounded),
    'time': ('By time', 'Earliest first, whatever the sport', Icons.schedule_rounded),
    'late': ('Latest first', 'The last to start at the top', Icons.history_rounded),
    'league': ('By competition', 'Competitions A to Z, each by time', Icons.sort_by_alpha_rounded),
    'teams': ('Your teams first', 'The teams you follow at the top, then your order', Icons.favorite_border_rounded),
  };

  Future<void> _pickSort() async {
    final v = await showModalBottomSheet<String>(
      context: context,
      backgroundColor: const Color(0xFF141416),
      builder: (c) => SafeArea(
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          const ListTile(title: Text('Sort games', style: TextStyle(fontWeight: FontWeight.w800))),
          for (final e in _sorts.entries)
            ListTile(
              leading: Icon(e.value.$3, color: sortBy == e.key ? Ink2.accent : Colors.white70),
              title: Text(e.value.$1, style: TextStyle(fontWeight: FontWeight.w700, color: sortBy == e.key ? Ink2.accent : Colors.white)),
              subtitle: Text(e.value.$2, style: const TextStyle(color: Ink2.soft)),
              trailing: sortBy == e.key ? const Icon(Icons.check_rounded, color: Ink2.accent) : null,
              onTap: () => Navigator.pop(c, e.key),
            ),
        ]),
      ),
    );
    if (v == null || !mounted) return;
    setState(() => sortBy = v);
    (await SharedPreferences.getInstance()).setString('board_sort', v);
  }
  final Map<int, List<Game>> days = {};
  String? tableLeague;
  final Map<String, MatchInfo?> infos = {};
  /// The game shown at the right on a wide screen.
  Game? picked;
  bool _wide = false;

  @override
  void initState() {
    super.initState();
    Sports.i.load();
    Sports.i.keepFresh();
    SharedPreferences.getInstance().then((p) {
      final v = p.getString('board_sort');
      if (mounted && v != null && _sorts.containsKey(v)) setState(() => sortBy = v);
    });
  }

  void _day(int d) {
    setState(() => day = d);
    if (d != 0 && !days.containsKey(d)) {
      Sports.i.dayOf(d).then((g) {
        if (mounted) setState(() => days[d] = g);
      });
    }
  }

  void _tablesMode() {
    setState(() => mode = 2);
    for (final d in [-1, 1]) {
      if (!days.containsKey(d)) {
        Sports.i.dayOf(d).then((g) {
          if (mounted) setState(() => days[d] = g);
        });
      }
    }
  }

  Future<void> _refresh() async {
    infos.clear();
    if (day == 0) {
      await Sports.i.load(force: true);
    } else {
      final g = await Sports.i.dayOf(day, force: true);
      if (mounted) setState(() => days[day] = g);
    }
  }

  void _open(Game g) => Navigator.of(context).push(MaterialPageRoute(builder: (_) => GamePage(g)));

  static String _dayName(int d) {
    if (d == 0) return 'Today';
    if (d == -1) return 'Yesterday';
    if (d == 1) return 'Tomorrow';
    final t = DateTime.now().add(Duration(days: d));
    const wd = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'];
    return '${wd[t.weekday - 1]} ${t.day}';
  }

  Widget _chip(String text, bool on, VoidCallback tap, {IconData? icon, int count = 0, bool plain = false, bool today = false}) {
    final edge = today && on ? Ink2.accent : (on && !plain ? Ink2.accent : Colors.white24);
    return Padding(
      padding: const EdgeInsets.only(right: 8),
      child: GestureDetector(
        onTap: tap,
        child: Container(
          padding: EdgeInsets.symmetric(horizontal: plain ? 12 : 14, vertical: 7),
          decoration: BoxDecoration(
            color: on && !plain ? Ink2.accent : Colors.transparent,
            borderRadius: BorderRadius.circular(20),
            border: Border.all(color: plain && !(today && on) ? Colors.transparent : edge, width: today && on ? 2 : 1),
          ),
          child: Row(mainAxisSize: MainAxisSize.min, children: [
            if (icon != null) ...[Icon(icon, size: 16, color: Colors.white), const SizedBox(width: 6)],
            Text(text,
                style: TextStyle(
                    fontSize: 13.5,
                    fontWeight: on ? FontWeight.w800 : FontWeight.w600,
                    color: plain && !on ? Colors.white60 : Colors.white)),
            if (count > 0) ...[
              const SizedBox(width: 6),
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 1),
                decoration: BoxDecoration(color: _red, borderRadius: BorderRadius.circular(10)),
                child: Text('$count', style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w800, color: Colors.white)),
              ),
            ],
          ]),
        ),
      ),
    );
  }

  Widget _row(List<Widget> kids) => SizedBox(
        height: 42,
        child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 14), children: kids),
      );

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: Sports.i,
      builder: (context, _) {
        final s = Sports.i;
        // Tables: no day (a table doesn't change with it), the competitions of yesterday, today and tomorrow
        // together (the owner, 2026-12-06)
        final all = mode == 2 ? [...s.today, ...?days[-1], ...?days[1]] : day == 0 ? s.today : days[day] ?? <Game>[];
        final rank = {for (final e in s.ordered.asMap().entries) e.value.name: e.key};
        final sports = <String>[];
        for (final l in s.ordered) {
          if (!sports.contains(l.sport) && all.any((g) => g.sport == l.sport)) sports.add(l.sport);
        }
        if (sport != 'All' && !sports.contains(sport)) sport = 'All';
        var games = all.where((g) => sport == 'All' || g.sport == sport).toList();
        if (mode == 0) games = games.where(s.follows).toList();
        // by the sports' order first (Football, then American football…), then the leagues' (the owner, 2026-12-05:
        // football, then the NBA, then football again)
        int byOrder(Game a, Game b) {
          final sa = sports.indexOf(a.sport), sb = sports.indexOf(b.sport);
          if (sa != sb) return (sa < 0 ? 999 : sa) - (sb < 0 ? 999 : sb);
          final r = (rank[a.league] ?? 999) - (rank[b.league] ?? 999);
          return r != 0 ? r : a.startMs - b.startMs;
        }
        int bySort(Game a, Game b) => switch (sortBy) {
              'time' => a.startMs != b.startMs ? a.startMs - b.startMs : byOrder(a, b),
              'late' => a.startMs != b.startMs ? b.startMs - a.startMs : byOrder(a, b),
              'league' => a.league != b.league ? a.league.toLowerCase().compareTo(b.league.toLowerCase()) : a.startMs - b.startMs,
              'teams' => s.follows(a) != s.follows(b) ? (s.follows(a) ? -1 : 1) : byOrder(a, b),
              _ => byOrder(a, b),
            };
        // a team followed: its games first, whatever the sort (the owner, 2026-12-07: My Sports taken off)
        int sorter(Game a, Game b) => s.follows(a) != s.follows(b) ? (s.follows(a) ? -1 : 1) : bySort(a, b);
        final live = games.where((g) => g.live).toList()..sort(sorter);
        final later = games.where((g) => g.state == 'pre').toList()..sort(sorter);
        final over = games.where((g) => g.state == 'post').toList()..sort(sorter);
        final leaguesShown = {for (final g in all) g.league}.length;
        final nLive = all.where((g) => g.live).length;
        // an iPad on its side: the list at the left, the game picked at the right, as on the TV (the owner,
        // 2026-12-05); a phone keeps the list alone
        final wide = MediaQuery.of(context).size.width >= 1000;
        _wide = wide;
        if (wide && (picked == null || !games.contains(picked))) picked = [...live, ...later, ...over].firstOrNull;
        Widget listView(List<Widget> kids) => RefreshIndicator(
              onRefresh: _refresh,
              child: ListView(controller: tabScrolls[1], padding: const EdgeInsets.only(bottom: 30), children: kids),
            );
        return Scaffold(
          backgroundColor: Ink2.bg,
          body: SafeArea(
            bottom: false,
            child: (List<Widget> kids) {
              if (!wide) return listView(kids);
              return Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Expanded(flex: 11, child: listView(kids)),
                Expanded(flex: 9, child: picked == null ? const SizedBox() : _side2(picked!)),
              ]);
            }([
                Padding(
                  padding: const EdgeInsets.fromLTRB(20, 12, 8, 6),
                  child: Row(children: [
                    const Expanded(child: Text('Sports', style: TextStyle(fontSize: 30, fontWeight: FontWeight.w800))),
                    if (s.loading) const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2)),
                    // Multi straight from Sports: two places to fill, + Add a game in each (the owner, 2026-12-06)
                    // whether a VPN looks on, and a press runs the person's own shortcut; to try (the owner, 2026-12-07)
                    const VpnKey(),
                    const MultiCircle(),
                    IconButton(
                        tooltip: 'Find a team or a competition',
                        onPressed: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const SportsSearchPage())),
                        icon: const Icon(Icons.search_rounded)),
                    // back to the old look, to compare
                    IconButton(tooltip: 'The old look', onPressed: () => s.setStyle('cards'), icon: const Text('⇄', style: TextStyle(fontSize: 20))),
                  ]),
                ),
                _row([
                  _chip('All Events', mode == 1, () => setState(() => mode = 1), icon: Icons.calendar_today_rounded, count: nLive),
                  _chip('Tables', mode == 2, _tablesMode, icon: Icons.emoji_events_outlined),
                ]),
                const SizedBox(height: 4),
                if (mode != 2) _row([for (var d = -1; d <= 5; d++) _chip(_dayName(d), day == d, () => _day(d), plain: true, today: true)]),
                const SizedBox(height: 4),
                _row([
                  _chip('All', sport == 'All', () => setState(() => sport = 'All')),
                  for (final sp in sports) _chip(sportNames[sp] ?? sp, sport == sp, () => setState(() => sport = sp), icon: sportIcons[sp] ?? Icons.sports_rounded),
                ]),
                Padding(
                  padding: const EdgeInsets.fromLTRB(14, 8, 14, 4),
                  child: Row(children: [
                    Expanded(
                      child: GestureDetector(
                        onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const ChoosePage())),
                        child: Container(
                          padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 11),
                          decoration: BoxDecoration(color: Colors.white.withValues(alpha: 0.06), borderRadius: BorderRadius.circular(14), border: Border.all(color: Colors.white24)),
                          child: Row(children: [
                            Expanded(child: Text('Showing $leaguesShown leagues', style: const TextStyle(color: Ink2.soft, fontSize: 13))),
                            const Text('Edit League List ›', style: TextStyle(color: _blue, fontWeight: FontWeight.w800, fontSize: 13)),
                          ]),
                        ),
                      ),
                    ),
                    const SizedBox(width: 8),
                    // how they're put: orange when not your own order
                    GestureDetector(
                      onTap: _pickSort,
                      child: Container(
                        width: 44,
                        height: 44,
                        decoration: BoxDecoration(
                          color: sortBy == 'mine' ? Colors.white.withValues(alpha: 0.06) : Ink2.accent.withValues(alpha: 0.18),
                          borderRadius: BorderRadius.circular(14),
                          border: Border.all(color: sortBy == 'mine' ? Colors.white24 : Ink2.accent),
                        ),
                        child: Icon(sortBy == 'mine' ? Icons.sort_rounded : _sorts[sortBy]!.$3, size: 22, color: sortBy == 'mine' ? Colors.white : Ink2.accent),
                      ),
                    ),
                    const SizedBox(width: 8),
                    // read the scores again now
                    GestureDetector(
                      onTap: _refresh,
                      child: Container(
                        width: 44,
                        height: 44,
                        decoration: BoxDecoration(color: Colors.white.withValues(alpha: 0.06), borderRadius: BorderRadius.circular(14), border: Border.all(color: Colors.white24)),
                        child: const Icon(Icons.refresh_rounded, size: 22),
                      ),
                    ),
                  ]),
                ),
                if (s.error != null && day == 0) Padding(padding: const EdgeInsets.all(20), child: Text(s.error!, style: const TextStyle(color: Colors.orangeAccent))),
                if (mode != 2 && (day == 0 ? s.today.isEmpty && s.loading : !days.containsKey(day)))
                  const Padding(padding: EdgeInsets.all(60), child: Center(child: CircularProgressIndicator())),
                if (mode == 2)
                  ..._tables(games, rank)
                else ...[
                  if (live.isNotEmpty) _head('LIVE NOW', live.length, dot: true),
                  for (final g in live) _card(g),
                  if (later.isNotEmpty) _head(day == 0 ? 'LATER' : 'GAMES', later.length),
                  for (final g in later) _card(g),
                  if (over.isNotEmpty) _head('FINISHED', over.length),
                  for (final g in over) _card(g),
                  if (games.isEmpty && !s.loading)
                    Padding(
                        padding: const EdgeInsets.all(30),
                        child: Text(mode == 0 ? 'None of your teams plays this day. Follow a team from one of its games.' : 'No games here.',
                            style: const TextStyle(color: Ink2.soft))),
                ],
              ]),
          ),
        );
      },
    );
  }

  Widget _head(String t, int n, {bool dot = false}) => Padding(
        padding: const EdgeInsets.fromLTRB(18, 16, 18, 8),
        child: Row(children: [
          if (dot) ...[const Icon(Icons.circle, size: 9, color: _red), const SizedBox(width: 8)],
          Expanded(child: Text(t, style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w800, letterSpacing: 0.6))),
          Text('$n ${n == 1 ? 'game' : 'games'}', style: const TextStyle(color: Ink2.soft, fontSize: 12.5)),
        ]),
      );

  /// How far a live game is, 0–1 (football by its minute; the rest half way when it can't be told).
  static double _pct(Game g) {
    final m = RegExp(r"^(\d+)'").firstMatch(g.clock);
    if (m != null) return (int.parse(m.group(1)!) / 90).clamp(0.04, 1.0);
    if (g.clock.toUpperCase().contains('HT') || g.clock.toLowerCase().contains('half')) return 0.5;
    final q = RegExp(r'(\d)(st|nd|rd|th)').firstMatch(g.clock);
    if (q != null) return (int.parse(q.group(1)!) / 4).clamp(0.1, 1.0);
    return 0.5;
  }

  String _when(Game g) {
    if (g.state == 'post') return g.clock.isEmpty ? 'Final' : g.clock;
    if (g.startMs == 0) return g.clock;
    final t = DateTime.fromMillisecondsSinceEpoch(g.startMs);
    final h = t.hour % 12 == 0 ? 12 : t.hour % 12;
    return '$h:${'${t.minute}'.padLeft(2, '0')} ${t.hour < 12 ? 'AM' : 'PM'}';
  }

  Widget _side(String name, String logo, String hex, String record, String score, Color fallback) {
    return Container(
      height: 50,
      padding: const EdgeInsets.only(left: 10, right: 12),
      decoration: BoxDecoration(gradient: fadeOf(teamColor(hex, fallback))),
      child: Row(children: [
        TeamBadge(logo, size: 28),
        const SizedBox(width: 10),
        Expanded(
          child: Column(mainAxisAlignment: MainAxisAlignment.center, crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text(name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w800)),
            if (record.isNotEmpty) Text(record, style: const TextStyle(fontSize: 11, color: Colors.white70, fontWeight: FontWeight.w600)),
          ]),
        ),
        Text(score, style: const TextStyle(fontSize: 22, fontWeight: FontWeight.w900)),
      ]),
    );
  }

  /// A race or a golf week: one line, the competition's badge and the event's name (not two "sides").
  bool _field(Game g) => g.homeId.isEmpty && g.awayId.isEmpty;

  Widget _eventCard(Game g) {
    final on = _wide && picked == g;
    return Padding(
      padding: const EdgeInsets.fromLTRB(14, 0, 14, 10),
      child: GestureDetector(
        onTap: () => _tap(g),
        child: Container(
          padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 14),
          decoration: BoxDecoration(
            gradient: fadeOf(const Color(0xFF3A3F6A)),
            borderRadius: BorderRadius.circular(18),
            border: Border.all(color: on ? Ink2.accent : Colors.white.withValues(alpha: 0.12), width: on ? 2 : 1),
          ),
          child: Row(children: [
            if (g.leagueLogo.isNotEmpty) ...[
              SizedBox(width: 34, height: 34, child: Image.network(g.leagueLogo, fit: BoxFit.contain, errorBuilder: (_, __, ___) => const SizedBox())),
              const SizedBox(width: 12),
            ],
            Expanded(
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Text(g.league, style: const TextStyle(fontSize: 11, color: Ink2.soft, fontWeight: FontWeight.w700)),
                const SizedBox(height: 2),
                Text(g.away, maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w800)),
              ]),
            ),
            const SizedBox(width: 10),
            if (g.live)
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 2),
                decoration: BoxDecoration(color: _red, borderRadius: BorderRadius.circular(8)),
                child: const Text('● LIVE', style: TextStyle(fontSize: 10, fontWeight: FontWeight.w800)),
              )
            else
              Text(_when(g), style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w800)),
          ]),
        ),
      ),
    );
  }

  /// A card tapped: on a wide screen it shows at the right (tapped again: its page); else its page.
  void _tap(Game g) {
    if (_wide && picked != g) {
      setState(() => picked = g);
      return;
    }
    _open(g);
  }

  /// The right side on a wide screen: the game large, where it's shown, its competition's table, and its page.
  Widget _side2(Game g) {
    final scores = g.state != 'pre' && g.homeScore.isNotEmpty;
    final field = _field(g);
    if (!field && !infos.containsKey('g:${g.id}')) {
      infos['g:${g.id}'] = null;
      matchInfo(g).then((m) {
        if (mounted) setState(() => infos['g:${g.id}'] = m);
      });
    }
    final info = infos['g:${g.id}'];
    final colors = <String, String>{...?_leagueColors[g.path]};
    _wantColors(g.path);
    for (final x in Sports.i.today) {
      if (x.homeColor.isNotEmpty) colors[x.homeId] = x.homeColor;
      if (x.awayColor.isNotEmpty) colors[x.awayId] = x.awayColor;
    }
    return ListView(padding: const EdgeInsets.fromLTRB(4, 14, 16, 30), children: [
      if (field)
        _eventCard(g)
      else
        ClipRRect(
          borderRadius: BorderRadius.circular(22),
          child: Container(
            color: _navy,
            child: Column(children: [
              Container(height: 64, decoration: BoxDecoration(gradient: fadeOf(teamColor(g.homeColor, const Color(0xFF2A3350)))),
                  child: _bigSide(g.home, g.homeLogo, g.homeRecord, scores ? g.homeScore : '')),
              Container(height: 64, decoration: BoxDecoration(gradient: fadeOf(teamColor(g.awayColor, const Color(0xFF4A2440)))),
                  child: _bigSide(g.away, g.awayLogo, g.awayRecord, scores ? g.awayScore : '')),
              Padding(
                padding: const EdgeInsets.all(12),
                child: Row(children: [
                  if (g.leagueLogo.isNotEmpty) ...[SizedBox(width: 22, height: 22, child: Image.network(g.leagueLogo, errorBuilder: (_, __, ___) => const SizedBox())), const SizedBox(width: 8)],
                  Expanded(child: Text(g.league, style: const TextStyle(color: Ink2.soft, fontWeight: FontWeight.w700))),
                  Text(g.live ? g.clock : _when(g), style: const TextStyle(fontWeight: FontWeight.w800)),
                ]),
              ),
            ]),
          ),
        ),
      if (g.networks.isNotEmpty)
        Padding(padding: const EdgeInsets.fromLTRB(6, 10, 6, 0), child: Text('On ${g.networks.join(', ')}', style: const TextStyle(color: Ink2.soft))),
      const SizedBox(height: 12),
      FilledButton.icon(
        onPressed: () => _open(g),
        icon: const Icon(Icons.play_arrow_rounded),
        label: Text(field ? 'Open the event' : 'Watch · its channels and details'),
        style: FilledButton.styleFrom(backgroundColor: Ink2.accent, padding: const EdgeInsets.symmetric(vertical: 14)),
      ),
      if (info != null && info.table.isNotEmpty) ...[
        const SizedBox(height: 18),
        Padding(padding: const EdgeInsets.fromLTRB(6, 0, 6, 6), child: Text(info.tableName.isEmpty ? g.league : info.tableName, style: const TextStyle(fontWeight: FontWeight.w800))),
        // the whole table, as the PC's (the owner, 2026-12-06)
        _tableHead(info.table, inset: 0),
        for (final r in info.table) tableLine(r, colors[r.id], r.id == g.homeId || r.id == g.awayId, _narrow, soccerTable(info.table), inset: 0),
      ],
    ]);
  }

  Widget _bigSide(String name, String logo, String record, String score) => Padding(
        padding: const EdgeInsets.symmetric(horizontal: 14),
        child: Row(children: [
          TeamBadge(logo, size: 36),
          const SizedBox(width: 12),
          Expanded(
            child: Column(mainAxisAlignment: MainAxisAlignment.center, crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w800)),
              if (record.isNotEmpty) Text(record, style: const TextStyle(fontSize: 12, color: Colors.white70)),
            ]),
          ),
          Text(score, style: const TextStyle(fontSize: 28, fontWeight: FontWeight.w900)),
        ]),
      );

  Widget _card(Game g) {
    if (_field(g)) return _eventCard(g);
    final scores = g.state != 'pre' && g.homeScore.isNotEmpty;
    final on = _wide && picked == g;
    return Padding(
      padding: const EdgeInsets.fromLTRB(14, 0, 14, 10),
      child: GestureDetector(
        onTap: () => _tap(g),
        child: ClipRRect(
          borderRadius: BorderRadius.circular(18),
          child: Container(
            decoration: BoxDecoration(color: _navy, borderRadius: BorderRadius.circular(18), border: Border.all(color: on ? Ink2.accent : Colors.white.withValues(alpha: 0.12), width: on ? 2 : 1)),
            child: IntrinsicHeight(
              child: Row(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                Expanded(
                  child: Column(children: [
                    _side(g.home, g.homeLogo, g.homeColor, g.homeRecord, scores ? g.homeScore : '', const Color(0xFF2A3350)),
                    _side(g.away, g.awayLogo, g.awayColor, g.awayRecord, scores ? g.awayScore : '', const Color(0xFF4A2440)),
                  ]),
                ),
                SizedBox(
                  width: 112,
                  child: Padding(
                    padding: const EdgeInsets.fromLTRB(10, 8, 6, 8),
                    child: Column(mainAxisAlignment: MainAxisAlignment.center, crossAxisAlignment: CrossAxisAlignment.start, children: [
                      // the competition: its badge, its name small beside it (the owner, 2026-12-05)
                      Row(children: [
                        if (g.leagueLogo.isNotEmpty) ...[
                          SizedBox(width: 22, height: 22, child: Image.network(g.leagueLogo, fit: BoxFit.contain, errorBuilder: (_, __, ___) => const SizedBox())),
                          const SizedBox(width: 5),
                        ],
                        Expanded(
                            child: Text(g.league, maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 9, height: 1.1, color: Ink2.faint, fontWeight: FontWeight.w700))),
                      ]),
                      const SizedBox(height: 8),
                      if (g.live) ...[
                        // LIVE beside the minute, on one line
                        Row(children: [
                          Container(
                            padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2),
                            decoration: BoxDecoration(color: _red, borderRadius: BorderRadius.circular(8)),
                            child: const Text('● LIVE', style: TextStyle(fontSize: 9.5, fontWeight: FontWeight.w800)),
                          ),
                          const SizedBox(width: 6),
                          Expanded(child: Text(g.clock, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w800))),
                        ]),
                        const SizedBox(height: 8),
                        ClipRRect(
                          borderRadius: BorderRadius.circular(2),
                          child: LinearProgressIndicator(
                              value: _pct(g), minHeight: 3, backgroundColor: Colors.white24, valueColor: const AlwaysStoppedAnimation(Color(0xFFFF5A6E))),
                        ),
                      ] else
                        Text(_when(g), maxLines: 2, style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w800)),
                    ]),
                  ),
                ),
              ]),
            ),
          ),
        ),
      ),
    );
  }

  // ---- Tables: a competition's table in the teams' colours -----------------------------------

  List<Widget> _tables(List<Game> games, Map<String, int> rank) {
    final leagues = <String>[];
    for (final g in [...games]..sort((a, b) => (rank[a.league] ?? 999) - (rank[b.league] ?? 999))) {
      if (!leagues.contains(g.league)) leagues.add(g.league);
    }
    if (leagues.isEmpty) return [const Padding(padding: EdgeInsets.all(30), child: Text('No games here.', style: TextStyle(color: Ink2.soft)))];
    final pick = leagues.contains(tableLeague) ? tableLeague! : leagues.first;
    final first = games.firstWhere((g) => g.league == pick);
    if (!infos.containsKey(pick)) {
      infos[pick] = null;
      matchInfo(first).then((m) {
        if (mounted) setState(() => infos[pick] = m);
      });
    }
    final info = infos[pick];
    // each team's colour: the competition's team list, the day's games over it
    final colors = <String, String>{...?_leagueColors[first.path]};
    _wantColors(first.path);
    for (final g in games) {
      if (g.homeColor.isNotEmpty) colors[g.homeId] = g.homeColor;
      if (g.awayColor.isNotEmpty) colors[g.awayId] = g.awayColor;
    }
    return [
      const SizedBox(height: 6),
      _row([for (final l in leagues) _chip(l, l == pick, () => setState(() => tableLeague = l), plain: true)]),
      const SizedBox(height: 6),
      if (info == null)
        const Padding(padding: EdgeInsets.all(40), child: Center(child: CircularProgressIndicator()))
      else if (info.table.isEmpty)
        const Padding(padding: EdgeInsets.all(30), child: Text('No table for this competition.', style: TextStyle(color: Ink2.soft)))
      else ...[
        _tableHead(info.table),
        for (final r in info.table) tableLine(r, colors[r.id], Sports.i.today.any((g) => g.homeId == r.id || g.awayId == r.id), _narrow, soccerTable(info.table)),
      ],
    ];
  }

  // a phone's narrow column
  bool get _narrow => MediaQuery.sizeOf(context).width < 600;

  Widget _tableHead(List<TableRow> t, {double inset = 14}) => tableHead(t, _narrow, inset: inset);

}

const _headStyle = TextStyle(fontSize: 11, color: Ink2.faint, fontWeight: FontWeight.w700);

/// Soccer's table has points (and goals); the NBA's, the NFL's: won, lost and the share won.
bool soccerTable(List<TableRow> t) => t.any((r) => r.points.isNotEmpty);

List<String> _cols(TableRow? r, bool soccer, bool narrow) => soccer
    ? (narrow
        ? (r == null ? ['P', 'GD', 'PTS'] : [r.played, r.diff, r.points])
        : (r == null ? ['P', 'W', 'D', 'L', '+/-', 'GD', 'PTS'] : [r.played, r.wins, r.ties, r.losses, r.goalsFor.isEmpty ? '' : '${r.goalsFor}-${r.goalsAgainst}', r.diff, r.points]))
    : (narrow ? (r == null ? ['W', 'L', 'PCT'] : [r.wins, r.losses, r.pct]) : (r == null ? ['P', 'W', 'L', 'PCT'] : [r.played, r.wins, r.losses, r.pct]));

const _widths = [30.0, 30.0, 30.0, 30.0, 52.0, 40.0, 40.0];

double _w(int i, int n, bool soccer, bool narrow) => narrow ? (!soccer && i == n - 1 ? 52 : 40) : (soccer ? _widths[i] : (i == 3 ? 52 : 34));

Widget tableHead(List<TableRow> t, bool narrow, {double inset = 14}) {
  final soccer = soccerTable(t);
  final cols = _cols(null, soccer, narrow);
  return Padding(
    padding: EdgeInsets.fromLTRB(inset + 15, 4, inset + 12, 4),
    child: Row(children: [
      const SizedBox(width: 26, child: Text('#', style: _headStyle)),
      const Expanded(child: Text('TEAM', style: _headStyle)),
      for (final (i, c) in cols.indexed) SizedBox(width: _w(i, cols.length, soccer, narrow), child: Text(c, textAlign: TextAlign.center, style: _headStyle)),
    ]),
  );
}

/// A line of the table in its team's colour, strong at the left and fading out to the right, its zone a bar at
/// its edge, the two sides playing outlined (the owner, 2026-12-06: as the PC's table).
Widget tableLine(TableRow r, String? hex, bool playing, bool narrow, bool soccer, {double inset = 14}) {
  final c = hex == null ? null : teamColor(hex, _navy);
  final zone = int.tryParse(r.zone, radix: 16);
  final cols = _cols(r, soccer, narrow);
  return Container(
    margin: EdgeInsets.fromLTRB(inset, 2, inset, 2),
    decoration: BoxDecoration(
      color: Colors.white.withValues(alpha: 0.05),
      borderRadius: BorderRadius.circular(8),
      border: playing ? Border.all(color: Colors.white, width: 1.5) : null,
    ),
    foregroundDecoration: zone == null || r.zone.length != 6 ? null : BoxDecoration(border: Border(left: BorderSide(color: Color(0xFF000000 | zone), width: 3))),
    child: Container(
      padding: const EdgeInsets.fromLTRB(12, 9, 12, 9),
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(8),
        gradient: c == null
            ? null
            : LinearGradient(colors: [c, c.withValues(alpha: 0.75), c.withValues(alpha: 0.25), c.withValues(alpha: 0)], stops: const [0, 0.25, 0.6, 1]),
      ),
      child: Row(children: [
        SizedBox(width: 26, child: Text(r.rank, style: const TextStyle(fontWeight: FontWeight.w800))),
        TeamBadge(r.logo, size: 22),
        const SizedBox(width: 8),
        Expanded(child: Text(r.team, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w800))),
        for (final (i, v) in cols.indexed)
          SizedBox(
            width: _w(i, cols.length, soccer, narrow),
            child: Text(v, textAlign: TextAlign.center, style: TextStyle(fontWeight: i == cols.length - 1 ? FontWeight.w900 : FontWeight.w600, color: i == cols.length - 1 ? Colors.white : Colors.white70)),
          ),
      ]),
    ),
  );
}

/// A whole table in its teams' colours (the competition's team list, the day's games over it), as the board's: for
/// a game's Table tab (the owner, 2026-12-06).
class ColorTable extends StatefulWidget {
  final List<TableRow> table;
  final String path;
  final Set<String> playing;
  const ColorTable(this.table, this.path, this.playing, {super.key});
  @override
  State<ColorTable> createState() => _ColorTableState();
}

class _ColorTableState extends State<ColorTable> {
  Map<String, String> colors = const {};

  @override
  void initState() {
    super.initState();
    if (widget.path.isNotEmpty) {
      teamColorsOf(widget.path).then((m) {
        if (mounted) setState(() => colors = m);
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    final narrow = MediaQuery.sizeOf(context).width < 600;
    final soccer = soccerTable(widget.table);
    final c = <String, String>{...colors};
    for (final x in Sports.i.today) {
      if (x.homeColor.isNotEmpty) c[x.homeId] = x.homeColor;
      if (x.awayColor.isNotEmpty) c[x.awayId] = x.awayColor;
    }
    return Column(children: [
      tableHead(widget.table, narrow, inset: 0),
      for (final r in widget.table) tableLine(r, c[r.id], widget.playing.contains(r.id), narrow, soccer, inset: 0),
    ]);
  }
}
