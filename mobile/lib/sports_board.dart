import 'package:flutter/material.dart' hide TableRow;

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
  /// 0 My Sports, 1 All Events, 2 Tables.
  int mode = 1;
  int day = 0;
  String sport = 'All';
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
  }

  void _day(int d) {
    setState(() => day = d);
    if (d != 0 && !days.containsKey(d)) {
      Sports.i.dayOf(d).then((g) {
        if (mounted) setState(() => days[d] = g);
      });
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
    final edge = today && on ? Ink2.accent : (on && !plain ? Colors.white : Colors.white24);
    return Padding(
      padding: const EdgeInsets.only(right: 8),
      child: GestureDetector(
        onTap: tap,
        child: Container(
          padding: EdgeInsets.symmetric(horizontal: plain ? 12 : 14, vertical: 7),
          decoration: BoxDecoration(
            color: on && !plain ? Colors.white : Colors.transparent,
            borderRadius: BorderRadius.circular(20),
            border: Border.all(color: plain && !(today && on) ? Colors.transparent : edge, width: today && on ? 2 : 1),
          ),
          child: Row(mainAxisSize: MainAxisSize.min, children: [
            if (icon != null) ...[Icon(icon, size: 16, color: on && !plain ? Colors.black87 : Colors.white70), const SizedBox(width: 6)],
            Text(text,
                style: TextStyle(
                    fontSize: 13.5,
                    fontWeight: on ? FontWeight.w800 : FontWeight.w600,
                    color: on && !plain ? Colors.black : (plain && !on ? Colors.white60 : Colors.white))),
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
        final all = day == 0 ? s.today : days[day] ?? <Game>[];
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
        final live = games.where((g) => g.live).toList()..sort(byOrder);
        final later = games.where((g) => g.state == 'pre').toList()..sort(byOrder);
        final over = games.where((g) => g.state == 'post').toList()..sort(byOrder);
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
                    IconButton(
                        tooltip: 'Find a team or a competition',
                        onPressed: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const SportsSearchPage())),
                        icon: const Icon(Icons.search_rounded)),
                    // back to the old look, to compare
                    IconButton(tooltip: 'The old look', onPressed: () => s.setStyle('cards'), icon: const Text('⇄', style: TextStyle(fontSize: 20))),
                  ]),
                ),
                _row([
                  _chip('My Sports', mode == 0, () => setState(() => mode = 0), icon: Icons.star_outline_rounded),
                  _chip('All Events', mode == 1, () => setState(() => mode = 1), icon: Icons.calendar_today_rounded, count: nLive),
                  _chip('Tables', mode == 2, () => setState(() => mode = 2), icon: Icons.emoji_events_outlined),
                ]),
                const SizedBox(height: 4),
                _row([for (var d = -1; d <= 5; d++) _chip(_dayName(d), day == d, () => _day(d), plain: true, today: true)]),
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
                if ((day == 0 ? s.today.isEmpty && s.loading : !days.containsKey(day)))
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
    final colors = <String, String>{};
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
        for (final r in _around(info.table, g)) _tableRow(r, colors[r.id], r.id == g.homeId || r.id == g.awayId),
      ],
    ]);
  }

  /// The top two and the places round the two sides, about eight rows.
  List<TableRow> _around(List<TableRow> t, Game g) {
    final keep = <int>{0, 1};
    for (var i = 0; i < t.length; i++) {
      if (t[i].id == g.homeId || t[i].id == g.awayId) {
        for (var k = i - 1; k <= i + 1; k++) {
          if (k >= 0 && k < t.length) keep.add(k);
        }
      }
    }
    final l = keep.toList()..sort();
    return [for (final i in l) t[i]];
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
    // each team's colour from the day's games
    final colors = <String, String>{};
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
        Padding(
          padding: const EdgeInsets.fromLTRB(26, 4, 26, 4),
          child: Row(children: const [
            SizedBox(width: 26, child: Text('#', style: _headStyle)),
            Expanded(child: Text('TEAM', style: _headStyle)),
            SizedBox(width: 30, child: Text('P', textAlign: TextAlign.end, style: _headStyle)),
            SizedBox(width: 40, child: Text('GD', textAlign: TextAlign.end, style: _headStyle)),
            SizedBox(width: 40, child: Text('PTS', textAlign: TextAlign.end, style: _headStyle)),
          ]),
        ),
        for (final r in info.table) _tableRow(r, colors[r.id], games.any((g) => g.homeId == r.id || g.awayId == r.id)),
      ],
    ];
  }

  static const _headStyle = TextStyle(fontSize: 11, color: Ink2.faint, fontWeight: FontWeight.w700);

  Widget _tableRow(TableRow r, String? hex, bool playing) {
    final c = hex == null ? null : teamColor(hex, _navy);
    return Container(
      margin: const EdgeInsets.fromLTRB(14, 2, 14, 2),
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
      decoration: BoxDecoration(
        gradient: c == null ? null : fadeOf(c),
        color: c == null ? Colors.white.withValues(alpha: 0.05) : null,
        borderRadius: BorderRadius.circular(12),
        border: playing ? Border.all(color: Colors.white, width: 1.5) : null,
      ),
      child: Row(children: [
        SizedBox(width: 26, child: Text(r.rank, style: const TextStyle(fontWeight: FontWeight.w800))),
        TeamBadge(r.logo, size: 20),
        const SizedBox(width: 8),
        Expanded(child: Text(r.team, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w800))),
        SizedBox(width: 30, child: Text(r.played, textAlign: TextAlign.end, style: const TextStyle(color: Colors.white70))),
        SizedBox(width: 40, child: Text(r.diff, textAlign: TextAlign.end, style: const TextStyle(color: Colors.white70))),
        SizedBox(width: 40, child: Text(r.points, textAlign: TextAlign.end, style: const TextStyle(fontWeight: FontWeight.w900))),
      ]),
    );
  }
}
