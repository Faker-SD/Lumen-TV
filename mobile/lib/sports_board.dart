import 'package:flutter/material.dart' hide TableRow;
import 'package:shared_preferences/shared_preferences.dart';

import 'vpn_key.dart';
import 'multi.dart';
import 'prefs.dart' show AppPrefs;
import 'match_info.dart';
import 'sports.dart';
import 'sports_board_cards.dart';
import 'sports_board_classic.dart';
import 'sports_board_live.dart';
import 'sports_board_look.dart';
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

  final Map<int, List<Game>> days = {};
  String? tableLeague;
  final Map<String, MatchInfo?> infos = {};

  /// The other games as cards (false) or small tiles (true), kept; and the finished ones unfolded.
  bool grid = false;
  bool showOver = true; // finished games open on arrival (owner, 2026-12-07)

  /// Which look (the owner, 2026-12-07): 'cards', every game a card in its teams' colours (his second picture),
  /// or 'featured', the game that matters large at the top (his first). Both kept, chosen in the settings key.
  String look = 'hub';

  @override
  void initState() {
    super.initState();
    Sports.i.load();
    Sports.i.keepFresh();
    SharedPreferences.getInstance().then((p) {
      final v = p.getString('board_sort');
      if (mounted && v != null && _sorts.containsKey(v)) setState(() => sortBy = v);
      if (mounted) {
        setState(() {
          grid = p.getBool('board_grid') ?? false;
          look = p.getString('board_look') ?? 'hub';
          // the Live hub shown once to everyone on its arrival (the owner, 2026-12-07: "ponme este ahora"); their
          // own choice after that is kept
          if (p.getBool('board_hub_shown') != true) {
            look = 'hub';
            p.setBool('board_hub_shown', true);
            p.setString('board_look', 'hub');
            AppPrefs.i.setBoardLook('hub');
          }
        });
      }
    });
  }

  Future<void> _setGrid(bool v) async {
    setState(() => grid = v);
    (await SharedPreferences.getInstance()).setBool('board_grid', v);
  }

  /// The round key at the top: how the games are put, the league list, read again, the old look.
  Future<void> _options() async {
    final v = await showModalBottomSheet<String>(
      context: context,
      backgroundColor: const Color(0xFF141416),
      isScrollControlled: true,
      // clear of the clock and the island (the owner, 2026-12-08: Edit League List sat under them)
      useSafeArea: true,
      constraints: BoxConstraints(maxHeight: MediaQuery.of(context).size.height * 0.86),
      shape: const RoundedRectangleBorder(borderRadius: BorderRadius.vertical(top: Radius.circular(24))),
      builder: (c) => SafeArea(
        child: SingleChildScrollView(
          child: Column(mainAxisSize: MainAxisSize.min, children: [
            ListTile(
                leading: const Icon(Icons.format_list_bulleted_rounded),
                title: const Text('Edit League List', style: TextStyle(fontWeight: FontWeight.w700)),
                subtitle: Text('Showing ${{for (final g in Sports.i.today) g.league}.length} leagues', style: const TextStyle(color: Ink2.soft)),
                onTap: () => Navigator.pop(c, '_leagues')),
            ListTile(leading: const Icon(Icons.refresh_rounded), title: const Text('Read the scores again', style: TextStyle(fontWeight: FontWeight.w700)), onTap: () => Navigator.pop(c, '_refresh')),
            const Divider(color: Colors.white12),
            const ListTile(title: Text('Look', style: TextStyle(fontWeight: FontWeight.w800))),
            for (final l in const [
              ('hub', 'Live hub', 'The live games as circles at the top, big cards with the score and who leads'),
              ('cards', 'Live cards', 'Every game a card in its teams\' colours'),
              ('featured', 'Featured', 'The game that matters most large at the top'),
              ('board', 'Board', 'Each game\'s sides in their colours, the score and the minute at the right'),
            ])
              ListTile(
                leading: Icon(l.$1 == 'hub' ? Icons.radio_button_checked_rounded : l.$1 == 'cards' ? Icons.view_day_rounded : l.$1 == 'board' ? Icons.view_list_rounded : Icons.star_rounded, color: look == l.$1 ? Ink2.accent : Colors.white70),
                title: Text(l.$2, style: TextStyle(fontWeight: FontWeight.w700, color: look == l.$1 ? Ink2.accent : Colors.white)),
                subtitle: Text(l.$3, style: const TextStyle(color: Ink2.soft)),
                trailing: look == l.$1 ? const Icon(Icons.check_rounded, color: Ink2.accent) : null,
                onTap: () => Navigator.pop(c, '_look:${l.$1}'),
              ),
            const Divider(color: Colors.white12),
            const ListTile(title: Text('Sort games', style: TextStyle(fontWeight: FontWeight.w800))),
            for (final e in _sorts.entries)
              ListTile(
                leading: Icon(e.value.$3, color: sortBy == e.key ? Ink2.accent : Colors.white70),
                title: Text(e.value.$1, style: TextStyle(fontWeight: FontWeight.w700, color: sortBy == e.key ? Ink2.accent : Colors.white)),
                subtitle: Text(e.value.$2, style: const TextStyle(color: Ink2.soft)),
                trailing: sortBy == e.key ? const Icon(Icons.check_rounded, color: Ink2.accent) : null,
                onTap: () => Navigator.pop(c, e.key),
              ),
            const Divider(color: Colors.white12),
            ListTile(leading: const Text('⇄', style: TextStyle(fontSize: 20)), title: const Text('The old look'), onTap: () => Navigator.pop(c, '_old')),
          ]),
        ),
      ),
    );
    if (v == null || !mounted) return;
    if (v == '_leagues') {
      Navigator.of(context).push(MaterialPageRoute(builder: (_) => const ChoosePage()));
    } else if (v == '_refresh') {
      _refresh();
    } else if (v.startsWith('_look:')) {
      setState(() => look = v.substring(6));
      (await SharedPreferences.getInstance()).setString('board_look', look);
      AppPrefs.i.setBoardLook(look);
    } else if (v == '_old') {
      Sports.i.setStyle('cards');
    } else {
      setState(() => sortBy = v);
      (await SharedPreferences.getInstance()).setString('board_sort', v);
    }
  }

  static const _months = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];

  /// The games as cards, or small tiles; on a wide screen two (cards) or three (tiles) side by side.
  List<Widget> _games(List<Game> l, bool wide) {
    final teams = l.where((g) => !_field(g)).toList();
    final out = <Widget>[for (final g in l.where(_field)) _eventCard(g)];
    if (teams.isEmpty) return out;
    final cols = grid ? (wide ? 3 : 2) : (wide ? 2 : 1);
    if (cols == 1) return [...out, for (final g in teams) GameRowCard(g, open: () => _open(g))];
    return [
      ...out,
      LayoutBuilder(builder: (context, c) {
        final w = (c.maxWidth - 28 - (cols - 1) * 12) / cols;
        return Padding(
          padding: EdgeInsets.fromLTRB(grid ? 14 : 0, 0, grid ? 14 : 0, 12),
          child: Wrap(spacing: grid ? 12 : 0, runSpacing: 12, children: [
            for (final g in teams)
              SizedBox(width: grid ? w : c.maxWidth / cols, child: grid ? GameTile(g, open: () => _open(g)) : GameRowCard(g, open: () => _open(g))),
          ]),
        );
      }),
    ];
  }

  Widget _pill(String text, bool on, VoidCallback tap, {IconData? icon, bool hot = false}) => Padding(
        padding: const EdgeInsets.only(right: 6),
        child: GestureDetector(
          onTap: tap,
          child: AnimatedContainer(
            duration: const Duration(milliseconds: 160),
            padding: EdgeInsets.symmetric(horizontal: icon == null ? 11 : 10, vertical: 5),
            decoration: BoxDecoration(
              color: on ? (hot ? Colors.transparent : Ink2.accent) : Colors.white.withValues(alpha: 0.04),
              borderRadius: BorderRadius.circular(22),
              border: Border.all(color: on ? Ink2.accent : Colors.white24, width: on && hot ? 2 : 1),
              boxShadow: on && hot ? [BoxShadow(color: Ink2.accent.withValues(alpha: 0.3), blurRadius: 8)] : null,
            ),
            child: Row(mainAxisSize: MainAxisSize.min, children: [
              if (icon != null) ...[Icon(icon, size: 13, color: Colors.white), const SizedBox(width: 5)],
              // "Today · Live (4)": the live part orange, as in the picture
              if (text.contains(' · '))
                Text.rich(TextSpan(children: [
                  TextSpan(text: text.split(' · ').first),
                  TextSpan(text: ' · ${text.split(' · ').last}', style: const TextStyle(color: Ink2.accent)),
                ]), style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w600, letterSpacing: -0.1))
              else
                Text(text, style: TextStyle(fontSize: 12, fontWeight: FontWeight.w600, letterSpacing: -0.1, color: on && !hot ? Colors.white : Colors.white.withValues(alpha: on ? 1 : 0.8))),
            ]),
          ),
        ),
      );

  Widget _round(IconData i, VoidCallback tap, {String? tip}) => Padding(
        padding: const EdgeInsets.only(left: 6),
        child: Tooltip(
          message: tip ?? '',
          child: InkWell(
            customBorder: const CircleBorder(),
            onTap: tap,
            child: Container(
              width: 34,
              height: 34,
              decoration: BoxDecoration(shape: BoxShape.circle, color: Colors.white.withValues(alpha: 0.05), border: Border.all(color: Colors.white24)),
              child: Icon(i, size: 17),
            ),
          ),
        ),
      );

  Widget _section(String t) => Padding(
        padding: const EdgeInsets.fromLTRB(16, 16, 16, 9),
        child: Text(t, style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w700, letterSpacing: 1.3, color: Colors.white54)),
      );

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
        final games = all.where((g) => sport == 'All' || g.sport == sport).toList();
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
        // the large game: a team followed, else the ones that matter most by turns (the owner, 2026-12-07)
        if (look == 'board') return ClassicBoard(options: _options);
        if (look == 'cards') return _cardsLook(s, games, all, sports, rank, sorter);
        if (look == 'hub') return _hubLook(s, games, all, sports, rank, sorter);
        final choices = mode == 2 ? <Game>[] : featuredChoices(games, s.follows);
        // the large games stay in the lists too (the owner, 2026-12-07)
        final feat = choices.isEmpty ? null : choices.first;
        final mine = feat != null && s.follows(feat);
        final results = feat != null && choices.every((g) => g.state == 'post');
        final live = games.where((g) => g.live).toList()..sort(sorter);
        final later = games.where((g) => g.state == 'pre').toList()..sort(sorter);
        final over = games.where((g) => g.state == 'post').toList()..sort(sorter);
        final nLive = all.where((g) => g.live).length;
        final wide = MediaQuery.of(context).size.width >= 700;
        final when = DateTime.now().add(Duration(days: day));
        final sub = mode == 2
            ? 'Tables'
            : [if (nLive > 0) '$nLive Live ${nLive == 1 ? 'Game' : 'Games'}', '${_months[when.month - 1]} ${when.day}'].join(' • ');
        return Scaffold(
          backgroundColor: Ink2.bg,
          body: SafeArea(
            bottom: false,
            child: GestureDetector(
              behavior: HitTestBehavior.translucent,
              onHorizontalDragEnd: (d) {
                final v = d.primaryVelocity ?? 0;
                if (mode == 2 || v.abs() < 300) return;
                final to = (day + (v < 0 ? 1 : -1)).clamp(-1, 5);
                if (to != day) _day(to);
              },
              child: RefreshIndicator(
              onRefresh: _refresh,
              child: ListView(controller: tabScrolls[1], padding: const EdgeInsets.only(bottom: 30), children: [
                Padding(
                  padding: const EdgeInsets.fromLTRB(16, 10, 12, 10),
                  child: Row(children: [
                    Expanded(
                      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                        const Text('Sports', style: TextStyle(fontSize: 23, fontWeight: FontWeight.w800, letterSpacing: -0.3)),
                        Text(sub, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 12, color: Ink2.accent, fontWeight: FontWeight.w500)),
                      ]),
                    ),
                    const VpnKey(),
                    const MultiCircle(size: 34),
                    // read the scores again; turning while they come
                    s.loading
                        ? const Padding(padding: EdgeInsets.only(left: 6), child: SizedBox(width: 34, height: 34, child: Padding(padding: EdgeInsets.all(8), child: CircularProgressIndicator(strokeWidth: 2))))
                        : _round(Icons.refresh_rounded, _refresh, tip: 'Read the scores again'),
                    _round(Icons.search_rounded, () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const SportsSearchPage())), tip: 'Find a team or a competition'),
                  ]),
                ),
                _row([
                  _pill('All', sport == 'All', () => setState(() => sport = 'All')),
                  for (final sp in sports) _pill(sportNames[sp] ?? sp, sport == sp, () => setState(() => sport = sp), icon: sportIcons[sp] ?? Icons.sports_rounded),
                ]),
                const SizedBox(height: 8),
                _row([
                  if (mode != 2)
                    for (var d = -1; d <= 5; d++) _pill(d == 0 && nLive > 0 && day == 0 ? 'Today · Live ($nLive)' : _dayName(d), day == d, () => _day(d), hot: true),
                  if (mode != 2) Container(width: 1, height: 26, margin: const EdgeInsets.only(right: 10, left: 2), color: Colors.white24),
                  _pill(mode == 2 ? 'Games' : 'Tables  ▾', mode == 2, () => mode == 2 ? setState(() => mode = 1) : _tablesMode(), icon: mode == 2 ? Icons.calendar_today_rounded : Icons.emoji_events_outlined),
                ]),
                const SizedBox(height: 6),
                const Divider(color: Colors.white10, height: 1),
                if (s.error != null && day == 0) Padding(padding: const EdgeInsets.all(20), child: Text(s.error!, style: const TextStyle(color: Colors.orangeAccent))),
                if (mode != 2 && (day == 0 ? s.today.isEmpty && s.loading : !days.containsKey(day)))
                  const Padding(padding: EdgeInsets.all(60), child: Center(child: CircularProgressIndicator())),
                if (mode == 2)
                  ..._tables(games, rank)
                else ...[
                  if (feat != null) ...[
                    _section(mine
                        ? 'YOUR TEAM'
                        : results
                            ? 'THE DAY\'S RESULTS'
                            : feat.live
                                ? 'FEATURED LIVE GAMES'
                                : 'FEATURED GAMES'),
                    Spotlight(choices, key: ValueKey('$day:$sport'), open: _open, mine: s.follows),
                  ],
                  if (live.isNotEmpty) ...[
                    _section('LIVE GAMES'),
                    Padding(
                      padding: const EdgeInsets.fromLTRB(16, 0, 14, 10),
                      child: Row(children: [
                        const Icon(Icons.circle, size: 9, color: Ink2.accent),
                        const SizedBox(width: 8),
                        Expanded(child: Text('Live Games Now (${live.length})', style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700, letterSpacing: -0.2))),
                        _layoutKeys(),
                      ]),
                    ),
                    ..._games(live, wide),
                  ],
                  if (later.isNotEmpty) ...[
                    Padding(
                      padding: const EdgeInsets.fromLTRB(18, 16, 14, 10),
                      child: Row(children: [
                        Expanded(child: Text(day == 0 ? 'LATER (${later.length})' : 'GAMES (${later.length})', style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w700, letterSpacing: 1.3, color: Colors.white54))),
                        if (live.isEmpty) _layoutKeys(),
                      ]),
                    ),
                    ..._games(later, wide),
                  ],
                  if (over.isNotEmpty) ...[
                    InkWell(
                      onTap: () => setState(() => showOver = !showOver),
                      child: Padding(
                        padding: const EdgeInsets.fromLTRB(18, 16, 18, 12),
                        child: Row(children: [
                          const Icon(Icons.check_rounded, size: 15, color: Colors.white54),
                          const SizedBox(width: 6),
                          Expanded(child: Text('FINISHED GAMES (${over.length})', style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w700, letterSpacing: 1.3, color: Colors.white54))),
                          Icon(showOver ? Icons.expand_less_rounded : Icons.expand_more_rounded, color: Colors.white60),
                        ]),
                      ),
                    ),
                    if (showOver) ..._games(over, wide),
                  ],
                  if (games.isEmpty && !s.loading)
                    const Padding(padding: EdgeInsets.all(30), child: Text('No games here.', style: TextStyle(color: Ink2.soft))),
                ],
              ]),
            ),
            ),
          ),
        );
      },
    );
  }

  /// The finished games of the day (else yesterday's), to pick one and see its highlights on its page.
  Future<void> _highlights(List<Game> today) async {
    final over = today.where((g) => g.state == 'post').toList();
    if (over.isEmpty && !days.containsKey(-1)) days[-1] = await Sports.i.dayOf(-1);
    if (!mounted) return;
    final pick = over.isNotEmpty ? over : (days[-1] ?? const <Game>[]).where((g) => g.state == 'post').toList();
    showModalBottomSheet<void>(
      context: context,
      backgroundColor: const Color(0xFF141416),
      isScrollControlled: true,
      builder: (c) => SafeArea(
        child: ConstrainedBox(
          constraints: BoxConstraints(maxHeight: MediaQuery.of(c).size.height * 0.75),
          child: ListView(shrinkWrap: true, children: [
            const ListTile(
              title: Text('Highlights', style: TextStyle(fontWeight: FontWeight.w800, fontSize: 18)),
              subtitle: Text('Pick a finished game to see its best plays', style: TextStyle(color: Ink2.soft)),
            ),
            if (pick.isEmpty) const Padding(padding: EdgeInsets.all(20), child: Text('No finished games yet today.', style: TextStyle(color: Ink2.soft))),
            for (final g in pick)
              ListTile(
                leading: TeamBadge(g.homeLogo, size: 28),
                title: Text('${g.home} ${g.homeScore} – ${g.awayScore} ${g.away}', maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w700)),
                subtitle: Text(g.league, style: const TextStyle(color: Ink2.soft)),
                trailing: const Icon(Icons.play_circle_outline_rounded),
                onTap: () {
                  Navigator.pop(c);
                  _open(g);
                },
              ),
          ]),
        ),
      ),
    );
  }

  /// The "Live hub" look, as the owner's picture (2026-12-07), with the keys the others have kept.
  Widget _hubLook(Sports s, List<Game> games, List<Game> all, List<String> sports, Map<String, int> rank, int Function(Game, Game) sorter) {
    final live = games.where((g) => g.live).toList()..sort(sorter);
    final later = games.where((g) => g.state == 'pre').toList()..sort(sorter);
    final over = games.where((g) => g.state == 'post').toList()..sort(sorter);
    // the circles: every live game of the day whatever the sport; none live, the next ones to start
    final ring = all.where((g) => g.live && !_field(g)).toList()..sort(sorter);
    if (ring.isEmpty) ring.addAll((all.where((g) => g.state == 'pre' && !_field(g)).toList()..sort((a, b) => a.startMs - b.startMs)).take(8));
    final nLive = all.where((g) => g.live).length;
    final when = DateTime.now().add(Duration(days: day));
    final badge = mode == 2 ? 'Tables' : [if (nLive > 0) '$nLive Live ${nLive == 1 ? 'Game' : 'Games'}', '${_months[when.month - 1]} ${when.day}'].join(' · ');
    Widget circle(IconData i, VoidCallback tap, String tip) => Padding(
          padding: const EdgeInsets.only(left: 8),
          child: Tooltip(
            message: tip,
            child: InkWell(
              customBorder: const CircleBorder(),
              onTap: tap,
              child: Container(
                width: 34,
                height: 34,
                decoration: BoxDecoration(shape: BoxShape.circle, color: Colors.white.withValues(alpha: 0.06), border: Border.all(color: Colors.white24)),
                child: Icon(i, size: 18),
              ),
            ),
          ),
        );
    Widget chip(String text, bool on, VoidCallback tap, {String? emoji}) => Padding(
          padding: const EdgeInsets.only(right: 8),
          child: GestureDetector(
            onTap: tap,
            child: Container(
              alignment: Alignment.center,
              padding: const EdgeInsets.symmetric(horizontal: 12),
              decoration: BoxDecoration(
                color: on ? orangeHub : Colors.transparent,
                borderRadius: BorderRadius.circular(20),
                border: Border.all(color: on ? orangeHub : Colors.white24),
                boxShadow: on ? [BoxShadow(color: orangeHub.withValues(alpha: 0.35), blurRadius: 8)] : null,
              ),
              child: Text(emoji == null ? text : '$emoji $text', style: TextStyle(fontSize: 13.5, height: 1.0, fontWeight: FontWeight.w600, color: on ? Colors.white : Colors.white.withValues(alpha: 0.9))),
            ),
          ),
        );
    Widget hubRow(List<Widget> kids) => SizedBox(
          height: 32,
          child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 14), children: kids),
        );
    Widget box(Widget child, VoidCallback tap, {EdgeInsets pad = const EdgeInsets.symmetric(horizontal: 12, vertical: 7)}) => GestureDetector(
          onTap: tap,
          child: Container(
            padding: pad,
            decoration: BoxDecoration(color: Colors.white.withValues(alpha: 0.03), borderRadius: BorderRadius.circular(10), border: Border.all(color: Colors.white24)),
            child: child,
          ),
        );
    Widget head(String t, int n, {bool dot = false, bool fold = false}) => InkWell(
          onTap: fold ? () => setState(() => showOver = !showOver) : null,
          child: Padding(
            padding: const EdgeInsets.fromLTRB(16, 16, 16, 10),
            child: Row(children: [
              if (dot) ...[
                Container(width: 11, height: 11, decoration: BoxDecoration(color: _red, shape: BoxShape.circle, boxShadow: [BoxShadow(color: _red.withValues(alpha: 0.7), blurRadius: 7)])),
                const SizedBox(width: 10),
              ],
              Expanded(child: Text(t, style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w800, letterSpacing: 0.6))),
              Text('$n ${n == 1 ? 'game' : 'games'}', style: const TextStyle(fontSize: 13, color: Colors.white54)),
              if (fold) ...[const SizedBox(width: 6), Icon(showOver ? Icons.expand_less_rounded : Icons.expand_more_rounded, color: Colors.white60)],
            ]),
          ),
        );
    Widget card(Game g) => _field(g) ? _eventCard(g) : HubCard(g, open: () => _open(g));
    return Scaffold(
      backgroundColor: const Color(0xFF09090C),
      body: SafeArea(
        bottom: false,
        child: RefreshIndicator(
          onRefresh: _refresh,
          child: ListView(controller: tabScrolls[1], padding: const EdgeInsets.only(bottom: 30), children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(18, 10, 12, 6),
              child: Row(children: [
                Expanded(
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    const Text('Sports', style: TextStyle(fontSize: 27, fontWeight: FontWeight.w800, letterSpacing: -0.5)),
                    const SizedBox(height: 2),
                    Container(
                      padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 1),
                      decoration: BoxDecoration(color: orangeHub, borderRadius: BorderRadius.circular(5)),
                      child: Text(badge, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 12.5, fontWeight: FontWeight.w600)),
                    ),
                  ]),
                ),
                const VpnKey(),
                const MultiCircle(size: 34),
                circle(Icons.tune_rounded, _options, 'Sort, look and more'),
                circle(Icons.search_rounded, () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const SportsSearchPage())), 'Find a team or a competition'),
              ]),
            ),
            if (mode != 2 && ring.isNotEmpty)
              SizedBox(
                height: 128,
                child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.fromLTRB(10, 10, 10, 0), children: [
                  for (var k = 0; k < ring.length; k++)
                    Padding(padding: const EdgeInsets.symmetric(horizontal: 4), child: LiveBubble(ring[k], mark: k == 0, open: () => _open(ring[k]))),
                  Padding(padding: const EdgeInsets.symmetric(horizontal: 4), child: HighlightsBubble(open: () => _highlights(all))),
                ]),
              ),
            const SizedBox(height: 6),
            hubRow([
              chip('All', sport == 'All', () => setState(() => sport = 'All')),
              for (final sp in sports) chip(sportNames[sp] == 'American football' ? 'American Football' : sportNames[sp] ?? sp, sport == sp, () => setState(() => sport = sp), emoji: sportEmoji[sp] ?? '🏅'),
            ]),
            const SizedBox(height: 8),
            hubRow([
              for (var d = -1; d <= 5; d++)
                chip(d == 0 && nLive > 0 ? 'Today · Live ($nLive)' : _dayName(d), day == d && mode != 2, () {
                  if (mode == 2) setState(() => mode = 1);
                  _day(d);
                }),
            ]),
            Padding(
              padding: const EdgeInsets.fromLTRB(14, 12, 14, 2),
              child: Row(mainAxisAlignment: MainAxisAlignment.spaceBetween, children: [
                Flexible(
                  child: box(
                    Row(mainAxisSize: MainAxisSize.min, children: [
                      Flexible(child: Text('Showing ${{for (final g in all) g.league}.length} leagues  ·  ', maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 12.5, color: Colors.white60))),
                      const Text('Edit', style: TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700)),
                      const SizedBox(width: 5),
                      const Icon(Icons.edit_outlined, size: 13),
                    ]),
                    () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const ChoosePage())),
                  ),
                ),
                const SizedBox(width: 10),
                Row(mainAxisSize: MainAxisSize.min, children: [
                box(
                  Row(mainAxisSize: MainAxisSize.min, children: [
                    Icon(mode == 2 ? Icons.calendar_today_rounded : Icons.emoji_events_outlined, size: 15, color: mode == 2 ? orangeHub : Colors.white),
                    const SizedBox(width: 6),
                    Text(mode == 2 ? 'Games' : 'Tables', style: const TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700)),
                  ]),
                  () => mode == 2 ? setState(() => mode = 1) : _tablesMode(),
                ),
                const SizedBox(width: 8),
                box(
                  s.loading ? const SizedBox(width: 16, height: 16, child: CircularProgressIndicator(strokeWidth: 2)) : const Icon(Icons.refresh_rounded, size: 16),
                  _refresh,
                  pad: const EdgeInsets.all(8),
                ),
                ]),
              ]),
            ),
            if (s.error != null && day == 0) Padding(padding: const EdgeInsets.all(20), child: Text(s.error!, style: const TextStyle(color: Colors.orangeAccent))),
            if (mode != 2 && (day == 0 ? s.today.isEmpty && s.loading : !days.containsKey(day)))
              const Padding(padding: EdgeInsets.all(60), child: Center(child: CircularProgressIndicator())),
            if (mode == 2)
              ..._tables(games, rank)
            else ...[
              if (live.isNotEmpty) head('LIVE NOW', live.length, dot: true),
              for (final g in live) card(g),
              if (later.isNotEmpty) head(day == 0 ? 'LATER' : 'GAMES', later.length),
              for (final g in later) card(g),
              if (over.isNotEmpty) head('FINISHED', over.length, fold: true),
              if (showOver)
                for (final g in over) card(g),
              if (games.isEmpty && !s.loading) const Padding(padding: EdgeInsets.all(30), child: Text('No games here.', style: TextStyle(color: Ink2.soft))),
            ],
          ]),
        ),
      ),
    );
  }

  /// The "Live cards" look, as the owner's second picture (2026-12-07).
  Widget _cardsLook(Sports s, List<Game> games, List<Game> all, List<String> sports, Map<String, int> rank, int Function(Game, Game) sorter) {
    final live = games.where((g) => g.live).toList()..sort(sorter);
    final later = games.where((g) => g.state == 'pre').toList()..sort(sorter);
    final over = games.where((g) => g.state == 'post').toList()..sort(sorter);
    final nLive = all.where((g) => g.live).length;
    final when = DateTime.now().add(Duration(days: day));
    final dayWord = day == 0 ? 'Today, ' : day == -1 ? 'Yesterday, ' : day == 1 ? 'Tomorrow, ' : '';
    final sub = mode == 2 ? 'Tables' : [if (nLive > 0) '$nLive Live ${nLive == 1 ? 'Game' : 'Games'}', '$dayWord${_months[when.month - 1]} ${when.day}'].join(' • ');
    Widget plainKey(IconData i, VoidCallback tap, String tip) => IconButton(tooltip: tip, onPressed: tap, icon: Icon(i, size: 22), visualDensity: VisualDensity.compact);
    Widget box(Widget child, VoidCallback tap, {EdgeInsets pad = const EdgeInsets.symmetric(horizontal: 12, vertical: 8)}) => GestureDetector(
          onTap: tap,
          child: Container(
            padding: pad,
            decoration: BoxDecoration(color: Colors.white.withValues(alpha: 0.03), borderRadius: BorderRadius.circular(10), border: Border.all(color: Colors.white24)),
            child: child,
          ),
        );
    Widget head(String t, int n, {bool dot = false}) => Padding(
          padding: const EdgeInsets.fromLTRB(16, 14, 16, 9),
          child: Row(children: [
            if (dot) ...[
              Container(width: 10, height: 10, decoration: BoxDecoration(color: _red, shape: BoxShape.circle, boxShadow: [BoxShadow(color: _red.withValues(alpha: 0.6), blurRadius: 6)])),
              const SizedBox(width: 10),
            ],
            Expanded(child: Text(t, style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w800, letterSpacing: 1.2))),
            Text('$n ${n == 1 ? 'game' : 'games'}', style: const TextStyle(fontSize: 12.5, color: Colors.white54)),
          ]),
        );
    return Scaffold(
      backgroundColor: const Color(0xFF0B0B0E),
      body: SafeArea(
        bottom: false,
        child: RefreshIndicator(
          onRefresh: _refresh,
          child: ListView(controller: tabScrolls[1], padding: const EdgeInsets.only(bottom: 30), children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(16, 10, 8, 8),
              child: Row(children: [
                Expanded(
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    const Text('Sports', style: TextStyle(fontSize: 27, fontWeight: FontWeight.w800, letterSpacing: -0.4)),
                    Text(sub, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 12.5, color: Colors.white60)),
                  ]),
                ),
                const VpnKey(),
                const MultiCircle(size: 32),
                plainKey(Icons.tune_rounded, _options, 'Sort, look and more'),
                plainKey(Icons.search_rounded, () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const SportsSearchPage())), 'Find a team or a competition'),
              ]),
            ),
            _row([
              _pill('All', sport == 'All', () => setState(() => sport = 'All')),
              for (final sp in sports) _pill(sportNames[sp] ?? sp, sport == sp, () => setState(() => sport = sp), icon: sportIcons[sp] ?? Icons.sports_rounded),
            ]),
            const SizedBox(height: 8),
            // the days in a band, today filled orange
            Container(
              color: const Color(0xFF131419),
              padding: const EdgeInsets.symmetric(vertical: 7),
              child: _row([
                for (var d = -1; d <= 5; d++)
                  GestureDetector(
                    onTap: () {
                      if (mode == 2) setState(() => mode = 1);
                      _day(d);
                    },
                    child: Container(
                      margin: const EdgeInsets.only(right: 6),
                      padding: const EdgeInsets.symmetric(horizontal: 9, vertical: 5),
                      decoration: BoxDecoration(
                        color: day == d && mode != 2 ? const Color(0xFFFF6A2C) : Colors.transparent,
                        borderRadius: BorderRadius.circular(16),
                        boxShadow: day == d && mode != 2 ? [BoxShadow(color: const Color(0xFFFF6A2C).withValues(alpha: 0.35), blurRadius: 8)] : null,
                      ),
                      child: Text(d == 0 && nLive > 0 ? 'Today · Live ($nLive)' : _dayName(d),
                          style: TextStyle(fontSize: 13.5, fontWeight: FontWeight.w600, color: day == d && mode != 2 ? Colors.white : Colors.white60)),
                    ),
                  ),
              ]),
            ),
            Padding(
              padding: const EdgeInsets.fromLTRB(14, 10, 14, 2),
              child: Row(children: [
                box(
                  Row(mainAxisSize: MainAxisSize.min, children: [
                    Text('Showing ${{for (final g in all) g.league}.length} leagues  ·  ', style: const TextStyle(fontSize: 12.5, color: Colors.white60)),
                    const Text('Edit', style: TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700)),
                    const SizedBox(width: 4),
                    const Icon(Icons.edit_outlined, size: 13),
                  ]),
                  () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const ChoosePage())),
                ),
                const Spacer(),
                box(
                  Row(mainAxisSize: MainAxisSize.min, children: [
                    Icon(mode == 2 ? Icons.calendar_today_rounded : Icons.emoji_events_outlined, size: 15, color: mode == 2 ? Ink2.accent : Colors.white),
                    const SizedBox(width: 6),
                    Text(mode == 2 ? 'Games' : 'Tables', style: const TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700)),
                  ]),
                  () => mode == 2 ? setState(() => mode = 1) : _tablesMode(),
                ),
                const SizedBox(width: 8),
                box(
                  s.loading
                      ? const SizedBox(width: 16, height: 16, child: CircularProgressIndicator(strokeWidth: 2))
                      : const Icon(Icons.refresh_rounded, size: 16),
                  _refresh,
                  pad: const EdgeInsets.all(8),
                ),
              ]),
            ),
            if (s.error != null && day == 0) Padding(padding: const EdgeInsets.all(20), child: Text(s.error!, style: const TextStyle(color: Colors.orangeAccent))),
            if (mode != 2 && (day == 0 ? s.today.isEmpty && s.loading : !days.containsKey(day)))
              const Padding(padding: EdgeInsets.all(60), child: Center(child: CircularProgressIndicator())),
            if (mode == 2)
              ..._tables(games, rank)
            else ...[
              if (live.isNotEmpty) head('LIVE NOW', live.length, dot: true),
              for (final g in live) _field(g) ? _eventCard(g) : LiveCard(g, open: () => _open(g)),
              if (later.isNotEmpty) head(day == 0 ? 'LATER' : 'GAMES', later.length),
              for (final g in later) _field(g) ? _eventCard(g) : LiveCard(g, open: () => _open(g)),
              if (over.isNotEmpty)
                InkWell(
                  onTap: () => setState(() => showOver = !showOver),
                  child: Padding(
                    padding: const EdgeInsets.fromLTRB(16, 14, 16, 9),
                    child: Row(children: [
                      Expanded(child: Text('FINISHED (${over.length})', style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w800, letterSpacing: 1.2, color: Colors.white60))),
                      Icon(showOver ? Icons.expand_less_rounded : Icons.expand_more_rounded, color: Colors.white60),
                    ]),
                  ),
                ),
              if (showOver)
                for (final g in over) _field(g) ? _eventCard(g) : LiveCard(g, open: () => _open(g)),
              if (games.isEmpty && !s.loading) const Padding(padding: EdgeInsets.all(30), child: Text('No games here.', style: TextStyle(color: Ink2.soft))),
            ],
          ]),
        ),
      ),
    );
  }

  /// List or grid, for the games' cards.
  Widget _layoutKeys() => Container(
        padding: const EdgeInsets.all(2),
        decoration: BoxDecoration(color: Colors.white.withValues(alpha: 0.05), borderRadius: BorderRadius.circular(10)),
        child: Row(mainAxisSize: MainAxisSize.min, children: [
          for (final g in [false, true])
            GestureDetector(
              onTap: () => _setGrid(g),
              child: Container(
                padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
                decoration: BoxDecoration(color: grid == g ? Colors.white.withValues(alpha: 0.14) : Colors.transparent, borderRadius: BorderRadius.circular(8)),
                child: Icon(g ? Icons.grid_view_rounded : Icons.format_list_bulleted_rounded, size: 16, color: grid == g ? Colors.white : Colors.white54),
              ),
            ),
          // sort, leagues and look, beside list and grid (the owner, 2026-12-12)
          Tooltip(
            message: 'Sort, leagues and more',
            child: GestureDetector(
              onTap: _options,
              child: const Padding(padding: EdgeInsets.symmetric(horizontal: 8, vertical: 4), child: Icon(Icons.tune_rounded, size: 16, color: Colors.white70)),
            ),
          ),
        ]),
      );

  String _when(Game g) {
    if (g.state == 'post') return g.clock.isEmpty ? 'Final' : g.clock;
    if (g.startMs == 0) return g.clock;
    final t = DateTime.fromMillisecondsSinceEpoch(g.startMs);
    final h = t.hour % 12 == 0 ? 12 : t.hour % 12;
    return '$h:${'${t.minute}'.padLeft(2, '0')} ${t.hour < 12 ? 'AM' : 'PM'}';
  }

  /// A race or a golf week: one line, the competition's badge and the event's name (not two "sides").
  bool _field(Game g) => g.homeId.isEmpty && g.awayId.isEmpty;

  Widget _eventCard(Game g) {
    return Padding(
      padding: const EdgeInsets.fromLTRB(14, 0, 14, 10),
      child: GestureDetector(
        onTap: () => _open(g),
        child: Container(
          padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 14),
          decoration: BoxDecoration(
            gradient: fadeOf(const Color(0xFF3A3F6A)),
            borderRadius: BorderRadius.circular(18),
            border: Border.all(color: Colors.white.withValues(alpha: 0.12)),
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
        for (final r in info.table) tableLine(r, colors[r.id], Sports.i.today.any((g) => g.homeId == r.id || g.awayId == r.id), _narrow, soccerTable(info.table), path: first.path),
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
/// [path]: the competition's, so a tap on a team opens its page, its games to come and all (the owner, 2026-12-12).
Widget tableLine(TableRow r, String? hex, bool playing, bool narrow, bool soccer, {double inset = 14, String path = ''}) {
  final line = _tableLine(r, hex, playing, narrow, soccer, inset);
  if (path.isEmpty || r.id.isEmpty) return line;
  return Builder(
    builder: (context) => GestureDetector(
      behavior: HitTestBehavior.opaque,
      onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => TeamPage(id: r.id, name: r.team, logo: r.logo, path: path))),
      child: line,
    ),
  );
}

Widget _tableLine(TableRow r, String? hex, bool playing, bool narrow, bool soccer, double inset) {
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
      for (final r in widget.table) tableLine(r, c[r.id], widget.playing.contains(r.id), narrow, soccer, inset: 0, path: widget.path),
    ]);
  }
}
