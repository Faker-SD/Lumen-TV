import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;

import 'league_page.dart';
import 'sports.dart';
import 'sports_brain.dart';
import 'ui.dart';

/// A team's page: follow it, its next game, its last five, every game to come, its competition's table.
/// From ESPN's team schedule (results, and fixture=true for the games to come), as Sports uses.
class TeamPage extends StatefulWidget {
  final String id, name, logo, path;

  /// The competition's name, when it came with the team (search shows it).
  final String league;
  const TeamPage({super.key, required this.id, required this.name, required this.logo, required this.path, this.league = ''});
  @override
  State<TeamPage> createState() => _TeamPageState();
}

class _TeamPageState extends State<TeamPage> {
  List<Game>? past, coming;
  int tab = 0;

  League get _league {
    for (final l in leagues) {
      if (l.path == widget.path) return l;
    }
    return League(widget.path, widget.league.isEmpty ? widget.path.split('/').last.toUpperCase() : widget.league, widget.path.split('/').first);
  }

  @override
  void initState() {
    super.initState();
    _load();
  }

  /// A soccer team's games in every competition it plays (ESPN's "soccer/all"), each with its own competition (the
  /// owner, 2026-12-16: PSG on in the Intercontinental Cup didn't show, only Ligue 1); its own league's alone if that
  /// gives nothing.
  Future<List<Game>> _ask(bool fixture) async {
    if (widget.path.startsWith('soccer/')) {
      final all = await _askAt('soccer/all', fixture);
      if (all.isNotEmpty) return all;
    }
    return _askAt(widget.path, fixture);
  }

  Future<List<Game>> _askAt(String path, bool fixture) async {
    try {
      final r = await http
          .get(Uri.parse('https://site.api.espn.com/apis/site/v2/sports/$path/teams/${widget.id}/schedule${fixture ? '?fixture=true' : ''}'))
          .timeout(const Duration(seconds: 15));
      if (r.statusCode != 200) return [];
      final l = _league;
      final body = utf8.decode(r.bodyBytes);
      final games = parseBoard(boardFor(l, body));
      if (path == widget.path) return games;
      // each game's own competition, from the event
      final of = <String, Map>{};
      try {
        final j = jsonDecode(body);
        for (final e in (j is Map && j['events'] is List ? j['events'] as List : const [])) {
          if (e is Map && e['league'] is Map) of['${e['id']}'] = e['league'] as Map;
        }
      } catch (_) {}
      for (final g in games) {
        final lg = of[g.eventId];
        final slug = '${lg?['slug'] ?? ''}';
        if (slug.isEmpty) continue;
        g.path = 'soccer/$slug';
        final known = leagues.where((x) => x.path == g.path).firstOrNull;
        g.league = known?.name ?? '${lg?['name'] ?? lg?['abbreviation'] ?? slug}';
      }
      return games;
    } catch (_) {
      return [];
    }
  }

  /// A game's competition as a League, to open it and put it on Sports.
  League _leagueOf(Game g) => leagues.where((x) => x.path == g.path).firstOrNull ?? League(g.path, g.league, _league.sport);

  Future<void> _load() async {
    final got = await Future.wait([_ask(false), _ask(true)]);
    if (!mounted) return;
    final now = DateTime.now().millisecondsSinceEpoch;
    setState(() {
      past = got[0].where((g) => g.state == 'post').toList()..sort((a, b) => b.startMs - a.startMs);
      final seen = <String>{};
      coming = [...got[1], ...got[0]].where((g) => g.state != 'post' && g.startMs > now - 4 * 3600000 && seen.add(g.eventId)).toList()
        ..sort((a, b) => a.startMs - b.startMs);
    });
  }

  void _open(Game g) => Navigator.of(context).push(MaterialPageRoute(builder: (_) => GamePage(g)));

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: Colors.black,
      appBar: AppBar(backgroundColor: Colors.black, actions: [
        ListenableBuilder(
          listenable: Sports.i,
          builder: (context, _) {
            final on = Sports.i.teams.containsKey(widget.id);
            return Padding(
              padding: const EdgeInsets.only(right: 12),
              child: FilledButton.icon(
                style: FilledButton.styleFrom(backgroundColor: on ? Ink2.accent : const Color(0xFF22252B), foregroundColor: Colors.white),
                onPressed: () {
                  Sports.i.follow(widget.id, widget.name, widget.logo, !on, path: widget.path);
                  toast(context, on ? 'Not following ${widget.name}' : 'Following ${widget.name}', icon: on ? Icons.star_border_rounded : Icons.star_rounded);
                },
                icon: Icon(on ? Icons.star_rounded : Icons.star_border_rounded),
                label: Text(on ? 'Following' : 'Follow'),
              ),
            );
          },
        ),
      ]),
      body: ListView(padding: const EdgeInsets.only(bottom: 120), children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(20, 4, 20, 16),
          child: Row(children: [
            TeamBadge(widget.logo, size: 70),
            const SizedBox(width: 16),
            Expanded(
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Text(widget.name, style: const TextStyle(fontSize: 28, fontWeight: FontWeight.w900)),
                Text(_league.name, style: const TextStyle(color: Colors.white60, fontSize: 16)),
              ]),
            ),
          ]),
        ),
        Padding(
          padding: const EdgeInsets.symmetric(horizontal: 16),
          child: Row(children: [
            for (final t in const ['Overview', 'Matches', 'Table'])
              GestureDetector(
                onTap: () {
                  if (t == 'Table') {
                    Navigator.of(context).push(MaterialPageRoute(builder: (_) => LeaguePage(_league)));
                    return;
                  }
                  setState(() => tab = t == 'Overview' ? 0 : 1);
                },
                child: Padding(
                  padding: const EdgeInsets.fromLTRB(4, 6, 26, 10),
                  child: Text(t,
                      style: TextStyle(
                          fontSize: 20,
                          fontWeight: FontWeight.w800,
                          color: (t == 'Overview' && tab == 0) || (t == 'Matches' && tab == 1) ? Colors.white : Colors.white38)),
                ),
              ),
          ]),
        ),
        if (past == null)
          const Padding(padding: EdgeInsets.all(40), child: Center(child: CircularProgressIndicator()))
        else if (tab == 0) ...[
          if (coming!.isNotEmpty) _card(coming!.first.live ? 'Playing now' : 'Next match', [_line(coming!.first, big: true)]),
          if (past!.isNotEmpty)
            _card('Team form', [
              Row(mainAxisAlignment: MainAxisAlignment.spaceAround, children: [
                for (final g in past!.take(5).toList().reversed) _form(g),
              ]),
            ]),
          if (coming!.length > 1) _card('Coming up', [for (final g in coming!.skip(1).take(3)) _line(g)]),
          if (coming!.isEmpty && past!.isEmpty)
            const Padding(padding: EdgeInsets.all(30), child: Text('No games found for this team.', style: TextStyle(color: Colors.white60))),
        ] else ...[
          if (coming!.isNotEmpty) _card('Upcoming matches', [for (final g in coming!) _line(g)]),
          if (past!.isNotEmpty) _card('Results', [for (final g in past!.take(20)) _line(g)]),
        ],
      ]),
    );
  }

  Widget _card(String title, List<Widget> kids) => Container(
        margin: const EdgeInsets.fromLTRB(12, 0, 12, 12),
        padding: const EdgeInsets.fromLTRB(16, 14, 16, 10),
        decoration: BoxDecoration(color: const Color(0xFF1C1D21), borderRadius: BorderRadius.circular(22)),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text(title, style: const TextStyle(fontSize: 19, fontWeight: FontWeight.w800)),
          const SizedBox(height: 10),
          ...kids,
        ]),
      );

  String _date(Game g) {
    final d = DateTime.fromMillisecondsSinceEpoch(g.startMs);
    const m = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
    const w = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'];
    return '${w[d.weekday - 1]}, ${m[d.month - 1]} ${d.day}${d.year != DateTime.now().year ? ', ${d.year}' : ''}';
  }

  Widget _line(Game g, {bool big = false}) => InkWell(
        onTap: () => _open(g),
        child: Padding(
          padding: const EdgeInsets.symmetric(vertical: 10),
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Row(children: [
              Text(_date(g), style: const TextStyle(color: Colors.white54, fontSize: 13)),
              const Spacer(),
              if (g.league.isNotEmpty && g.league != _league.name)
                GestureDetector(
                  onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => LeaguePage(_leagueOf(g)))),
                  child: Container(
                    padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 3),
                    decoration: BoxDecoration(color: Colors.white10, borderRadius: BorderRadius.circular(12)),
                    child: Row(mainAxisSize: MainAxisSize.min, children: [
                      Text(g.league.toUpperCase(), style: const TextStyle(color: Colors.white70, fontSize: 11, fontWeight: FontWeight.w700)),
                      const Icon(Icons.chevron_right_rounded, size: 14, color: Colors.white54),
                    ]),
                  ),
                ),
            ]),
            const SizedBox(height: 8),
            Row(children: [
              Expanded(child: Text(g.home, textAlign: TextAlign.right, maxLines: 2, style: TextStyle(fontSize: big ? 17 : 15.5))),
              const SizedBox(width: 8),
              TeamBadge(g.homeLogo, size: big ? 34 : 28),
              SizedBox(
                width: 76,
                child: Text(g.state == 'pre' ? clockOf(g.startMs) : scoreOf(g, sep: ' - '),
                    textAlign: TextAlign.center,
                    style: TextStyle(fontSize: big ? 17 : 15, fontWeight: FontWeight.w700, color: g.live ? const Color(0xFFFF5A5F) : Colors.white)),
              ),
              TeamBadge(g.awayLogo, size: big ? 34 : 28),
              const SizedBox(width: 8),
              Expanded(child: Text(g.away, maxLines: 2, style: TextStyle(fontSize: big ? 17 : 15.5))),
            ]),
          ]),
        ),
      );

  Widget _form(Game g) {
    final h = int.tryParse(g.homeScore) ?? 0, a = int.tryParse(g.awayScore) ?? 0;
    final home = g.homeId == widget.id;
    final mine = home ? h : a, theirs = home ? a : h;
    final c = mine > theirs
        ? const Color(0xFF2E9E5B)
        : mine == theirs
            ? const Color(0xFF6B6F78)
            : const Color(0xFFD9443F);
    return GestureDetector(
      onTap: () => _open(g),
      child: Column(children: [
        Container(
          padding: const EdgeInsets.symmetric(horizontal: 9, vertical: 4),
          decoration: BoxDecoration(color: c, borderRadius: BorderRadius.circular(8)),
          child: Text('${g.homeScore} - ${g.awayScore}', style: const TextStyle(fontWeight: FontWeight.w800)),
        ),
        const SizedBox(height: 8),
        TeamBadge(home ? g.awayLogo : g.homeLogo, size: 34),
      ]),
    );
  }
}

/// Sports → the magnifier: competitions by name (Lumen's own list) and teams (ESPN's search).
class SportsSearchPage extends StatefulWidget {
  const SportsSearchPage({super.key});
  @override
  State<SportsSearchPage> createState() => _SportsSearchPageState();
}

class _SportsSearchPageState extends State<SportsSearchPage> {
  final box = TextEditingController();
  List<Map>? teams;
  String asked = '';

  Future<void> _find(String q) async {
    final t = q.trim();
    asked = t;
    if (t.length < 2) {
      setState(() => teams = null);
      return;
    }
    await Future.delayed(const Duration(milliseconds: 350));
    if (asked != t) return;
    try {
      final r = await http
          .get(Uri.https('site.web.api.espn.com', '/apis/search/v2', {'query': t, 'limit': '12', 'type': 'team'}))
          .timeout(const Duration(seconds: 12));
      final j = jsonDecode(utf8.decode(r.bodyBytes));
      final out = <Map>[];
      for (final g in (j is Map ? j['results'] ?? [] : []) as List) {
        for (final x in ((g is Map ? g['contents'] ?? g['items'] ?? [] : []) as List)) {
          if (x is Map && x['type'] == 'team') out.add(x);
        }
      }
      if (mounted && asked == t) setState(() => teams = out);
    } catch (_) {
      if (mounted && asked == t) setState(() => teams = []);
    }
  }

  @override
  Widget build(BuildContext context) {
    final q = box.text.trim().toLowerCase();
    final comps = q.length < 2 ? <League>[] : leagues.where((l) => l.name.toLowerCase().contains(q)).toList();
    return Scaffold(
      backgroundColor: Colors.black,
      appBar: AppBar(
        backgroundColor: Colors.black,
        title: TextField(
          controller: box,
          autofocus: true,
          onChanged: (v) {
            setState(() {});
            _find(v);
          },
          decoration: const InputDecoration(hintText: 'A team or a competition', border: InputBorder.none),
        ),
      ),
      body: ListView(padding: const EdgeInsets.only(bottom: 60), children: [
        if (comps.isNotEmpty)
          const Padding(
              padding: EdgeInsets.fromLTRB(16, 8, 16, 4),
              child: Text('COMPETITIONS', style: TextStyle(color: Colors.white54, fontSize: 12, fontWeight: FontWeight.w800))),
        for (final l in comps)
          ListTile(
            leading: const Icon(Icons.emoji_events_rounded),
            title: Text(l.name),
            subtitle: Text(l.sport, style: const TextStyle(color: Colors.white54)),
            onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => LeaguePage(l))),
          ),
        if (teams != null && teams!.isNotEmpty)
          const Padding(
              padding: EdgeInsets.fromLTRB(16, 12, 16, 4),
              child: Text('TEAMS', style: TextStyle(color: Colors.white54, fontSize: 12, fontWeight: FontWeight.w800))),
        for (final t in teams ?? const <Map>[])
          Builder(builder: (context) {
            final id = RegExp(r't:(\d+)').firstMatch('${t['uid'] ?? ''}')?.group(1) ?? '';
            final logo = '${(t['image'] is Map ? (t['image'] as Map)['default'] : '') ?? ''}';
            final path = '${t['sport'] ?? ''}/${t['defaultLeagueSlug'] ?? ''}';
            if (id.isEmpty) return const SizedBox.shrink();
            return ListTile(
              leading: TeamBadge(logo, size: 36),
              title: Text('${t['displayName'] ?? ''}'),
              subtitle: Text('${t['subtitle'] ?? ''}', style: const TextStyle(color: Colors.white54)),
              trailing: Sports.i.teams.containsKey(id) ? const Icon(Icons.star_rounded, color: Ink2.accent) : null,
              onTap: () => Navigator.of(context).push(MaterialPageRoute(
                  builder: (_) => TeamPage(id: id, name: '${t['displayName'] ?? ''}', logo: logo, path: path, league: '${t['subtitle'] ?? ''}'))),
            );
          }),
        if (teams != null && teams!.isEmpty && comps.isEmpty)
          const Padding(padding: EdgeInsets.all(30), child: Center(child: Text('Nothing found.', style: TextStyle(color: Colors.white54)))),
      ]),
    );
  }
}
