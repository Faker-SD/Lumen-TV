import 'dart:convert';
import 'dart:async';
import 'dart:io';
import 'dart:math' show max;
import 'dart:ui' show ImageFilter;
import 'dart:ui' as ui show Clip;

import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'game_facts.dart';
import 'game_menu.dart';
import 'package:flutter/rendering.dart' show ScrollDirection;
import 'package:flutter/services.dart';
import 'package:http/http.dart' as http;
import 'package:media_kit/media_kit.dart';
import 'package:media_kit_video/media_kit_video.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'menu_look.dart';
import 'mini_player.dart';
import 'multi.dart';
import 'addon_events.dart';
import 'addons.dart';
import 'details.dart';
import 'game_phone.dart';
import 'livetv.dart';
import 'loading_face.dart';
import 'highlights.dart';
import 'league_page.dart';
import 'lineups.dart';
import 'match_more.dart';
import 'match_stats.dart';
import 'match_info.dart';
import 'sports_board.dart';
import 'sports_brain.dart';
import 'sports_list.dart';
import 'stall.dart';
import 'tsdb_scores.dart';
import 'prefs.dart';
import 'store.dart';
import 'sync.dart';
import 'team_page.dart';
import 'tv_send.dart';
import 'ui.dart';
import 'lane.dart';
import 'net_image.dart';
import 'player.dart' show PlayerPage;
import 'zoom_route.dart';
import 'tab_seen.dart';

Color get _lime => Ink2.accent;

/// [leagues], in his order, as they're asked: those with a game on first, then those with one that day as last seen in
/// [had], then the rest.
List<League> scoreTurns(List<League> leagues, List<Game> had, int now) {
  final live = <String>{}, some = <String>{};
  for (final g in had) {
    some.add(g.league);
    if (g.live || g.state == 'pre' && g.startMs > 0 && g.startMs <= now) live.add(g.league);
  }
  return [
    ...leagues.where((l) => live.contains(l.name)),
    ...leagues.where((l) => !live.contains(l.name) && some.contains(l.name)),
    ...leagues.where((l) => !some.contains(l.name)),
  ];
}

/// A game still "to come" hours after its start: ESPN stopped following it (a friendly at 1 pm still "Scheduled" at 8, the
/// owner, 2026-12-28). It isn't shown. One called delayed stays, and tennis, golf and the like longer. As on the TV.
bool lostGame(Game g, int now) {
  if (g.state != 'pre' || g.startMs <= 0 || g.clock.toLowerCase().contains('delay')) return false;
  final clocked = const {'Soccer', 'Basketball', 'Hockey', 'Football'}.contains(g.sport);
  return now - g.startMs > (clocked ? 3 : 10) * 3600000;
}

final _boards = Lane(2);

/// The day's games as kept on the phone, and back: hundreds of them, off the screen's thread.
String _dayText(List<Game> l) => jsonEncode({'at': DateTime.now().millisecondsSinceEpoch, 'games': [for (final g in l) g.toJson()]});
(DateTime, List<Game>) _dayBack(String raw) {
  final j = jsonDecode(raw) as Map;
  return (DateTime.fromMillisecondsSinceEpoch((j['at'] as num).toInt()), [for (final x in j['games'] as List) Game.fromJson(x as Map)]);
}

/// A league's answer read into its games: a long one off the screen's thread, two at a time.
Future<List<Game>> _readBoard(League l, String body) async =>
    body.length > 25000 ? _boards.run(() => compute(parseBoard, boardFor(l, body))) : parseBoard(boardFor(l, body));

/// Today's and tomorrow's games from ESPN's scoreboards, every league asked at once.
League? firstLeague(String name) {
  for (final l in leagues) {
    if (l.name == name) return l;
  }
  return null;
}

class Sports extends ChangeNotifier {
  Sports._();
  static final Sports i = Sports._();

  List<Game> today = [], tomorrow = [];

  /// The competitions the owner took out of Sports (Edit): not asked for, not shown.
  Set<String> hidden = {};
  bool _hiddenRead = false;
  bool loading = false;
  String? error;
  DateTime? at;
  Timer? _tick;

  /// Read again from the moment the app opens, on every page (the owner, 2026-12-18: on Home the scores stayed as
  /// they were): every 30 seconds while a game is on or one should have started, every 5 minutes otherwise.
  void keepFresh() {
    _tick ??= Timer.periodic(const Duration(seconds: 30), (_) {
      final now = DateTime.now().millisecondsSinceEpoch;
      final on = today.any((g) => g.live) || today.any((g) => g.state == 'pre' && g.startMs < now);
      if (on) _readLive();
      load(every: 290);
    });
  }

  @visibleForTesting
  Future<void> readAgainForTest() {
    _hiddenRead = false;
    return _readHidden();
  }

  @visibleForTesting
  void stopFresh() {
    _tick?.cancel();
    _tick = null;
  }

  /// Between readings of the whole day, only the leagues with a game on are asked: a few answers, not all of them.
  bool _liveReading = false;
  Future<void> _readLive() async {
    if (loading || _liveReading || at == null) return;
    _liveReading = true;
    try {
      final now = DateTime.now().millisecondsSinceEpoch;
      final names = {for (final g in today) if (g.live || g.state == 'pre' && g.startMs < now) g.league};
      final seen = today;
      final t = await _day(0, had: seen, only: names);
      // a whole reading that finished meanwhile is newer
      if (t.isNotEmpty && identical(seen, today)) {
        today = t;
        notifyListeners();
      }
    } finally {
      _liveReading = false;
    }
  }

  /// [every]: not read again within that many seconds of the last time, unless [force].
  Future<void> load({bool force = false, int every = 60}) async {
    if (loading) return;
    if (!force && at != null && DateTime.now().difference(at!).inSeconds < every) return;
    loading = true;
    error = null;
    notifyListeners();
    await _readHidden();
    // the day as it was last seen, shown at once while it's read again (the owner, 2026-12-12: Sports slow)
    if (today.isEmpty) await _readKept();
    // shown as they come in, those with a game on first, over the games there were (the owner, 2026-12-26)
    final t = await _day(0, had: today, onPart: (part) {
      today = part;
      notifyListeners();
    });
    if (t.isNotEmpty) unawaited(_keep(t));
    if (t.isEmpty && today.isEmpty) error = 'The scores didn\'t come. Check the phone\'s connection and pull to try again.';
    if (t.isNotEmpty || force) today = t;
    at = DateTime.now();
    loading = false;
    notifyListeners();
    loadNext(force: force);
    if (tomorrow.isEmpty || force) {
      tomorrow = [];
      final n = await _day(1, had: tomorrow);
      if (n.isNotEmpty) tomorrow = n.where((g) => g.state == 'pre').toList();
      notifyListeners();
    }
  }

  static const _keptKey = 'sports_today_kept';

  /// Today's games as last read, when they're from today and under six hours old.
  Future<void> _readKept() async {
    try {
      final raw = (await SharedPreferences.getInstance()).getString(_keptKey);
      if (raw == null) return;
      final (kept, l) = await compute(_dayBack, raw);
      final now = DateTime.now();
      if (now.difference(kept).inHours >= 6 || kept.day != now.day) return;
      if (l.isNotEmpty && today.isEmpty) {
        today = l;
        notifyListeners();
      }
    } catch (_) {}
  }

  Future<void> _keep(List<Game> l) async {
    try {
      await (await SharedPreferences.getInstance())
          .setString(_keptKey, await compute(_dayText, l));
    } catch (_) {}
  }

  Future<void> _readHidden() async {
    if (_hiddenRead) return;
    _hiddenRead = true;
    final p = await SharedPreferences.getInstance();
    hidden = (p.getStringList('sports_hidden') ?? []).toSet();
    _readAdded(p.getStringList('leagues_added') ?? const []);
    // someone new, or who never chose: on a phone the Scores list, with the game's page that goes with it (the owner,
    // 2027-01-02: everyone should get what he has)
    style = p.getString('sports_style') ?? (isPhone ? 'list' : 'cards');
    leagueOrder = p.getStringList('league_order') ?? [];
    try {
      logos = Map<String, String>.from(jsonDecode(p.getString('league_logos') ?? '{}') as Map);
    } catch (_) {}
    for (final t in p.getStringList('sports_teams') ?? <String>[]) {
      final f = t.split('\t');
      if (f.length >= 3) teams[f[0]] = [f[1], f[2]];
    }
  }

  /// Each competition's badge (its name → the picture made for dark backgrounds), kept on the phone.
  Map<String, String> logos = {};
  final Set<String> _asking = {};
  bool _logosDirty = false;

  /// The badge from a scoreboard's answer, when there isn't one yet.
  void keepLogo(String name, String body) {
    if (logos.containsKey(name)) return;
    try {
      final j = jsonDecode(body);
      final lg = (j is Map && j['leagues'] is List && (j['leagues'] as List).isNotEmpty) ? (j['leagues'] as List).first : null;
      final l = lg is Map && lg['logos'] is List ? lg['logos'] as List : const [];
      String pick = '';
      for (final x in l) {
        if (x is! Map) continue;
        final rel = x['rel'] is List ? x['rel'] as List : const [];
        if (pick.isEmpty || rel.contains('dark')) pick = '${x['href'] ?? ''}';
      }
      logos[name] = pick;
      _logosDirty = true;
    } catch (_) {}
  }

  Future<void> saveLogos() async {
    if (!_logosDirty) return;
    _logosDirty = false;
    await (await SharedPreferences.getInstance()).setString('league_logos', jsonEncode(logos));
    notifyListeners();
  }

  /// A competition's badge asked for once (Sports and leagues shows them all, the turned-off ones too).
  Future<void> logoFor(League l) async {
    if (logos.containsKey(l.name) || isTsdb(l.path) || !_asking.add(l.name)) return;
    try {
      final r = await http.get(Uri.parse('https://site.api.espn.com/apis/site/v2/sports/${l.path}/scoreboard')).timeout(const Duration(seconds: 12));
      if (r.statusCode == 200) {
        keepLogo(l.name, r.body);
        await saveLogos();
      }
    } catch (_) {}
  }

  /// The competitions in the owner's order (Sports and leagues, dragged), the rest after as Lumen has them.
  List<String> leagueOrder = [];

  List<League> get ordered {
    final out = <League>[];
    for (final n in leagueOrder) {
      final l = firstLeague(n);
      if (l != null) out.add(l);
    }
    for (final l in leagues) {
      if (!out.contains(l)) out.add(l);
    }
    return out;
  }

  Future<void> setOrder(List<String> names) async {
    leagueOrder = names;
    await (await SharedPreferences.getInstance()).setStringList('league_order', names);
    notifyListeners();
  }

  /// The teams followed: ESPN's id → [name, badge].
  final Map<String, List<String>> teams = {};

  bool follows(Game g) => teams.containsKey(g.homeId) || teams.containsKey(g.awayId);

  /// Each followed team's next game, from its own schedule (Home shows one per team, even a week away).
  final Map<String, Game> nextOf = {};

  /// The competitions each followed team plays in (ESPN paths, "soccer/esp.1"), found once and kept.
  Map<String, List<String>> _teamPaths = {};
  bool _pathsRead = false;
  DateTime? _nextAt;

  Future<String?> _schedule(String path, String team, {bool coming = false}) async {
    try {
      // fixture=true: the games still to come (without it a soccer team's schedule is its results only)
      final r = await http
          .get(Uri.parse('https://site.api.espn.com/apis/site/v2/sports/$path/teams/$team/schedule${coming ? '?fixture=true' : ''}'))
          .timeout(const Duration(seconds: 12));
      if (r.statusCode != 200 || !r.body.contains('"events"')) return null;
      return r.body;
    } catch (_) {
      return null;
    }
  }

  List<Game> _read(String path, String body) {
    final k = leagues.indexWhere((l) => l.path == path);
    if (k >= 0) return parseBoard(boardFor(leagues[k], body));
    // a competition Lumen doesn't list: its sport named as the listed ones of the same kind are
    final kind = path.split('/').first;
    final like = leagues.where((l) => l.path.startsWith('$kind/')).firstOrNull;
    return parseBoard([path, body, path.split('/').last.toUpperCase(), like?.sport ?? kind]);
  }

  /// The followed teams' next games: their competitions found the first time (each league asked, six at a
  /// time), then only those, at most every three hours.
  Future<void> loadNext({bool force = false}) async {
    if (teams.isEmpty) return;
    if (!force && _nextAt != null && DateTime.now().difference(_nextAt!).inHours < 3) return;
    _nextAt = DateTime.now();
    final p = await SharedPreferences.getInstance();
    if (!_pathsRead) {
      _pathsRead = true;
      try {
        final kept = (jsonDecode(p.getString('team_paths') ?? '{}') as Map).map((k, v) => MapEntry('$k', (v as List).map((e) => '$e').toList()));
        for (final e in kept.entries) {
          _teamPaths.putIfAbsent(e.key, () => e.value);
        }
      } catch (_) {}
    }
    final now = DateTime.now().millisecondsSinceEpoch;
    for (final id in teams.keys.toList()) {
      var ps = _teamPaths[id];
      if (ps == null || ps.isEmpty) {
        final found = <String>{};
        var next = 0;
        Future<void> worker() async {
          while (next < leagues.length) {
            final l = leagues[next++];
            final b = await _schedule(l.path, id);
            if (b != null && _read(l.path, b).any((g) => g.homeId == id || g.awayId == id)) found.add(l.path);
          }
        }

        await Future.wait([for (var w = 0; w < 6; w++) worker()]);
        ps = found.toList();
        _teamPaths[id] = ps;
      }
      Game? best;
      for (final path in ps) {
        final b = await _schedule(path, id, coming: true);
        if (b == null) continue;
        for (final g in _read(path, b)) {
          if (g.homeId != id && g.awayId != id) continue;
          if (g.state == 'post' || g.startMs < now - 4 * 3600000) continue;
          if (best == null || g.startMs < best.startMs) best = g;
        }
      }
      if (best != null) {
        if (best.state == 'pre') best.homeScore = best.awayScore = '';
        nextOf[id] = best;
      } else {
        nextOf.remove(id);
      }
      notifyListeners();
    }
    await p.setString('team_paths', jsonEncode(_teamPaths));
  }

  /// Each followed team's game: today's or tomorrow's, else its next one from its schedule; live first, then soonest.
  List<Game> get mine {
    final soon = [...today.where((g) => g.state != 'post'), ...tomorrow].where(follows).toList();
    final out = <Game>[...soon];
    for (final id in teams.keys) {
      if (soon.any((g) => g.homeId == id || g.awayId == id)) continue;
      final n = nextOf[id];
      if (n != null && !out.any((g) => g.eventId == n.eventId)) out.add(n);
    }
    out.sort((a, b) => a.live != b.live ? (a.live ? -1 : 1) : a.startMs.compareTo(b.startMs));
    return out;
  }

  Future<void> follow(String id, String name, String logo, bool on, {String path = ''}) async {
    if (id.isEmpty) return;
    if (on) {
      teams[id] = [name, logo];
      if (path.isNotEmpty) _teamPaths[id] = {...?_teamPaths[id], path}.toList();
      _nextAt = null;
      Future.delayed(const Duration(seconds: 1), loadNext);
    } else {
      teams.remove(id);
    }
    await (await SharedPreferences.getInstance())
        .setStringList('sports_teams', [for (final e in teams.entries) '${e.key}\t${e.value[0]}\t${e.value[1]}']);
    notifyListeners();
  }

  /// How Sports shows the games: "cards" (large, by competition) or "list" (scores in rows, day by day).
  String style = 'cards';

  /// A phone's game page with no picture at the top: as chosen in Settings, else with the Scores list.
  bool get plainGame => AppPrefs.i.gamePlain ?? style == 'list';

  Future<void> setStyle(String s) async {
    style = s;
    await (await SharedPreferences.getInstance()).setString('sports_style', s);
    notifyListeners();
  }

  /// Read the setting as the app opens, before Sports is first shown.
  Future<void> start() => _readHidden();

  /// Read again after a sync brought another device's choices.
  Future<void> reread() async {
    _hiddenRead = false;
    // a team followed on the TV comes with its competitions too
    _pathsRead = false;
    teams.clear();
    nextOf.clear();
    _teamPaths = {};
    _days.clear();
    _daysAt.clear();
    await _readHidden();
    notifyListeners();
  }

  final Map<int, List<Game>> _days = {};
  final Map<int, DateTime> _daysAt = {};

  /// Any day's games, [offset] days from today: yesterday's, a week ahead.
  Future<List<Game>> dayOf(int offset, {bool force = false}) async {
    await _readHidden();
    if (offset == 0) {
      await load(force: force);
      return today;
    }
    final at = _daysAt[offset];
    if (!force && at != null && DateTime.now().difference(at).inSeconds < 90) return _days[offset]!;
    final g = await _day(offset);
    _days[offset] = g;
    _daysAt[offset] = DateTime.now();
    return g;
  }

  /// Competitions the owner added himself from a team's game ("path\tname\tsport"), after Lumen's own.
  void _readAdded(List<String> kept) {
    leagues
      ..clear()
      ..addAll(builtInLeagues);
    for (final x in kept) {
      final f = x.split('\t');
      if (f.length >= 3 && !leagues.any((l) => l.path == f[0])) leagues.add(League(f[0], f[1], f[2]));
    }
  }

  /// Whether a competition is on Sports: Lumen's own or added, and not taken out.
  bool inSports(League l) {
    final k = leagues.indexWhere((x) => x.path == l.path);
    return k >= 0 && !hidden.contains(leagues[k].name);
  }

  /// A competition put on Sports (the owner, 2026-12-16: one a followed team plays in, without following it): one
  /// Lumen doesn't list is added at the end of the list, one taken out is brought back. Off takes it out again.
  Future<void> putInSports(League l, bool on) async {
    await _readHidden();
    final k = leagues.indexWhere((x) => x.path == l.path);
    final name = k >= 0 ? leagues[k].name : l.name;
    if (on && k < 0) {
      leagues.add(l);
      final p = await SharedPreferences.getInstance();
      await p.setStringList('leagues_added', [
        for (final x in leagues.skip(builtInLeagues.length)) '${x.path}\t${x.name}\t${x.sport}',
      ]);
    }
    final h = {...hidden};
    on ? h.remove(name) : h.add(name);
    await setHidden(h);
    if (on) load(force: true);
  }

  Future<void> setHidden(Set<String> h) async {
    final back = hidden.difference(h).isNotEmpty;
    hidden = h;
    _days.clear();
    _daysAt.clear();
    await (await SharedPreferences.getInstance()).setStringList('sports_hidden', h.toList());
    today = today.where((g) => !h.contains(g.league)).toList();
    tomorrow = tomorrow.where((g) => !h.contains(g.league)).toList();
    notifyListeners();
    // one brought back: its games asked for
    if (back) load(force: true);
  }

  static String _date(DateTime d) => '${d.year}${'${d.month}'.padLeft(2, '0')}${'${d.day}'.padLeft(2, '0')}';

  /// Every game on now, the leagues left off the board too (the owner, 2026-12-08: Multi's Add a game should list
  /// them all, with their crests): the board's own, then the other leagues asked now, none waited on past 8 s.
  Future<List<Game>> liveEverywhere() async {
    final date = _date(DateTime.now());
    final got = <Game>[...today.where((g) => g.live)];
    final ks = [
      for (var k = 0; k < leagues.length; k++)
        if (hidden.contains(leagues[k].name)) k
    ];
    var next = 0;
    Future<void> worker() async {
      while (next < ks.length) {
        final k = ks[next++];
        try {
          final r = await scoreboardGet(leagues[k].path, date, const Duration(seconds: 8));
          if (r.statusCode != 200) continue;
          final l = await _readBoard(leagues[k], r.body);
          got.addAll(l.where((g) => g.live));
        } catch (_) {}
      }
    }

    await Future.wait(List.generate(8, (_) => worker()));
    final one = <String, Game>{};
    for (final g in got) {
      one['${norm(g.home)}|${norm(g.away)}'] ??= g;
    }
    return one.values.toList();
  }

  /// The day read, [had] being its games as last seen: a league still to answer, or that didn't, keeps those.
  /// [onPart]: told as they come in, at most twice a second. [only]: those leagues alone.
  Future<List<Game>> _day(int offset, {List<Game> had = const [], Set<String>? only, void Function(List<Game>)? onPart}) async {
    final day = DateTime.now().add(Duration(days: offset));
    final date = _date(day);
    final all = <Game>[];
    final wanted = scoreTurns([
      for (final l in ordered)
        if (!hidden.contains(l.name) && (only == null || only.contains(l.name))) l
    ], had, DateTime.now().millisecondsSinceEpoch);
    final answered = <String>{};
    // by the league as the games name it
    List<Game> now() => _sorted([...all, for (final g in had) if (!answered.contains(g.league)) g], day, offset);
    final watch = Stopwatch()..start();
    var told = -1, next = 0;
    // one client for them all, its connections used again: a new one each was a handshake each
    final client = http.Client();
    Future<void> worker() async {
      while (next < wanted.length) {
        final l = wanted[next++];
        try {
          final r = await scoreboardGet(l.path, date, const Duration(seconds: 12), client: client);
          if (r.statusCode != 200) continue;
          final body = r.body;
          if (!logos.containsKey(l.name)) keepLogo(l.name, body);
          all.addAll(await _readBoard(l, body));
          answered.add(l.name);
          // the first six in, so a page isn't shown with one game; then every half second
          if (onPart != null && answered.length >= 6 && (told < 0 || watch.elapsedMilliseconds - told > 500)) {
            final some = now();
            if (some.isEmpty) continue;
            told = watch.elapsedMilliseconds;
            onPart(some);
          }
        } catch (_) {
          // that league stays as it was this time
        }
      }
    }

    // twelve asked at a time, not eight (the owner, 2026-12-12)
    await Future.wait(List.generate(12, (_) => worker()));
    client.close();
    unawaited(saveLogos());
    return answered.isEmpty ? [] : now();
  }

  List<Game> _sorted(List<Game> all, DateTime day, int offset) {
    // one game in two competitions' feeds once
    final one = <String, Game>{};
    for (final g in all) {
      one['${g.startMs}|${norm(g.home)}|${norm(g.away)}'] ??= g;
    }
    final midnight = DateTime(day.year, day.month, day.day).millisecondsSinceEpoch;
    final out = one.values.where((g) => !(offset == 0 && g.state == 'post' && g.startMs > 0 && g.startMs < midnight)).where((g) => !lostGame(g, DateTime.now().millisecondsSinceEpoch)).toList();
    int rank(Game g) => g.live ? 0 : (g.state == 'pre' ? 1 : 2);
    out.sort((a, b) {
      final ra = rank(a), rb = rank(b);
      if (ra != rb) return ra - rb;
      return ra == 2 ? b.startMs - a.startMs : a.startMs - b.startMs;
    });
    return out;
  }
}

/// The channel list read for matching, once per list loaded; and the owner's order and removals.
class Finder {
  Finder._();
  static final Finder i = Finder._();
  List<Channel>? _for;
  Future<ChannelIndex>? _index;
  final Map<String, List<Feed>> _found = {};

  /// The feeds found are read again (a channel pinned in Live TV).
  void forget() => _found.clear();

  /// The channels the index was read from (its numbers point into this list).
  List<Channel> get channels => _for ?? const [];

  Future<ChannelIndex> index() {
    final all = Live.i.all;
    if (!identical(all, _for) || _index == null) {
      _for = all;
      _found.clear();
      final raw = [for (final c in all) c.name], groups = [for (final c in all) c.group];
      _index = compute(buildIndex, [raw, groups]);
    }
    return _index!;
  }

  static const _orderKey = 'sports_order:', _offKey = 'sports_blocked';

  Future<List<String>> order(String league) async => (await SharedPreferences.getInstance()).getStringList('$_orderKey$league') ?? [];
  Future<Set<String>> off() async => ((await SharedPreferences.getInstance()).getStringList(_offKey) ?? []).toSet();

  static final _cards = Lane(1);

  /// The same for a card on a page: in line, one game at a time, so a page of live games doesn't stop the screen. A
  /// game opened doesn't wait for them ([feeds]).
  Future<List<Feed>> cardFeeds(Game g) async => _found[g.id] ?? await _cards.run(() => feeds(g));

  Future<List<Feed>> feeds(Game g, {bool again = false}) async {
    if (!again && _found.containsKey(g.id)) return _found[g.id]!;
    if (Live.i.all.isEmpty) await Live.i.load();
    final x = await index();
    final moved = await order(g.league), gone = await off();
    final pins = <String, Set<String>>{};
    for (final e in (await SharedPreferences.getInstance()).getStringList('sports_pins') ?? <String>[]) {
      final t = e.indexOf('\t');
      if (t > 0) (pins[e.substring(0, t)] ??= {}).add(e.substring(t + 1));
    }
    // the channels pinned to this competition and not yet moved: first, above the ones moved (the owner,
    // 2026-12-03: pinned from Live TV, they came far down)
    final lead = [
      for (final e in pins.entries)
        if (e.value.contains('league:${g.league}') && !moved.contains(e.key)) e.key
    ];
    final job = FindJob(g, x, [...lead, ...moved], gone, pins);
    final got = await compute(findFeeds, job);
    _found[g.id] = got;
    return got;
  }

  /// Put first in this competition's games (the star), or taken back out of first.
  Future<void> star(Game g, Feed f, ChannelIndex x, bool on) async {
    final p = await SharedPreferences.getInstance();
    final keys = List.of(p.getStringList('$_orderKey${g.league}') ?? <String>[]);
    final mine = f.keys(x);
    keys.removeWhere(mine.contains);
    if (on) keys.insertAll(0, mine);
    await p.setStringList('$_orderKey${g.league}', keys);
    // taken out of first: a pin for this competition goes too, or its star stays lit
    if (!on) {
      final pins = p.getStringList('sports_pins') ?? <String>[];
      final left = [
        for (final e in pins)
          if (!mine.any((k) => e == '$k\tleague:${g.league}')) e
      ];
      if (left.length != pins.length) await p.setStringList('sports_pins', left);
    }
    _found.removeWhere((k, _) => k.startsWith('${g.league}:'));
  }

  /// The channels dragged into place: [top] in this order first in this competition's games, then the rest as before.
  Future<void> setOrder(Game g, List<Feed> top, ChannelIndex x) async {
    final p = await SharedPreferences.getInstance();
    final mine = [for (final f in top) ...f.keys(x)];
    final rest = (p.getStringList('$_orderKey${g.league}') ?? <String>[]).where((k) => !mine.contains(k));
    await p.setStringList('$_orderKey${g.league}', [...mine, ...rest]);
    _found.removeWhere((k, _) => k.startsWith('${g.league}:'));
  }

  Future<bool> starred(Game g, Feed f, ChannelIndex x) async {
    final o = await order(g.league);
    return f.keys(x).any(o.contains);
  }

  /// Taken off, in this competition's games or in every game.
  Future<void> remove(Game g, Feed f, ChannelIndex x, {bool everywhere = false}) async {
    final p = await SharedPreferences.getInstance();
    final s = (p.getStringList(_offKey) ?? <String>[]).toSet();
    for (final i in f.index) {
      final n = byName(x.raw[i]), k = byCard(x.raw[i], x.country[i]);
      s.add('${everywhere ? '*' : g.league}\t$n');
      if (k != null) s.add('${everywhere ? '*' : g.league}\t$k');
    }
    await p.setStringList(_offKey, s.toList());
    _found.clear();
  }

  Future<int> clearRemoved() async {
    final p = await SharedPreferences.getInstance();
    final n = (p.getStringList(_offKey) ?? []).length;
    await p.remove(_offKey);
    _found.clear();
    return n;
  }
}

Color _team(String hex, Color fallback) {
  if (hex.length != 6) return fallback;
  final c = Color(0xFF000000 | int.parse(hex, radix: 16));
  // a black or near-white side reads badly behind white type: a bit lifted or dimmed
  final l = c.computeLuminance();
  if (l < 0.02) return const Color(0xFF2A2F3E);
  if (l > 0.8) return const Color(0xFF8C93A6);
  return c;
}

const _days = ['MON', 'TUE', 'WED', 'THU', 'FRI', 'SAT', 'SUN'];

String clockOf(int ms) => timeOf(ms);

/// "2–1", or "–" with Live scores off (nothing spoils a replay).
String scoreOf(Game g, {String sep = '–'}) => AppPrefs.i.liveScores ? '${g.homeScore}$sep${g.awayScore}' : '–';

String whenOf(Game g) {
  if (g.live) return 'LIVE · ${g.clock}';
  if (g.state == 'post') return g.clock.isEmpty ? 'FINAL' : g.clock.toUpperCase();
  if (g.startMs <= 0) return g.clock;
  final d = DateTime.fromMillisecondsSinceEpoch(g.startMs), now = DateTime.now();
  final same = d.year == now.year && d.month == now.month && d.day == now.day;
  return same ? clockOf(g.startMs) : '${_days[d.weekday - 1]} ${clockOf(g.startMs)}';
}

class TeamBadge extends StatelessWidget {
  final String url;
  final double size;
  const TeamBadge(this.url, {super.key, this.size = 64});
  @override
  Widget build(BuildContext context) => SizedBox(
        width: size,
        height: size,
        child: url.isEmpty
            ? Icon(Icons.shield_outlined, size: size * 0.7, color: Colors.white38)
            : netImage(url,
                fit: BoxFit.contain, errorBuilder: (_, __, ___) => Icon(Icons.shield_outlined, size: size * 0.7, color: Colors.white38)),
      );
}

/// Two sides' colours split on a slant, as a game card's back.
class _Split extends CustomPainter {
  final Color a, b;
  _Split(this.a, this.b);
  @override
  void paint(Canvas c, Size s) {
    c.drawRect(Offset.zero & s, Paint()..color = a);
    final p = Path()
      ..moveTo(s.width * 0.6, 0)
      ..lineTo(s.width, 0)
      ..lineTo(s.width, s.height)
      ..lineTo(s.width * 0.42, s.height)
      ..close();
    c.drawPath(p, Paint()..color = b);
    c.drawRect(
        Offset.zero & s,
        Paint()
          ..shader = const LinearGradient(begin: Alignment.topCenter, end: Alignment.bottomCenter, colors: [Color(0x22000000), Color(0xCC0B0B0D)])
              .createShader(Offset.zero & s));
  }

  @override
  bool shouldRepaint(_Split o) => o.a != a || o.b != b;
}

class SportsPage extends StatefulWidget {
  const SportsPage({super.key});
  @override
  State<SportsPage> createState() => _SportsPageState();
}

const sportIcons = <String, IconData>{
  'Soccer': Icons.sports_soccer_rounded,
  'Basketball': Icons.sports_basketball_rounded,
  'Football': Icons.sports_football_rounded,
  'Baseball': Icons.sports_baseball_rounded,
  'Hockey': Icons.sports_hockey_rounded,
  'Fighting': Icons.sports_mma_rounded,
  'Rugby': Icons.sports_rugby_rounded,
  'Aussie rules': Icons.sports_rugby_outlined,
  'Racing': Icons.sports_motorsports_rounded,
  'Golf': Icons.sports_golf_rounded,
  'Tennis': Icons.sports_tennis_rounded,
  'Cricket': Icons.sports_cricket_rounded,
  'Volleyball': Icons.sports_volleyball_rounded,
  'Lacrosse': Icons.sports_hockey_outlined,
  'Field hockey': Icons.sports_hockey_outlined,
};

const sportNames = <String, String>{'Soccer': 'Football', 'Football': 'American football', 'Fighting': 'Boxing & MMA'};

class _SportsPageState extends State<SportsPage> {
  String league = 'All', sport = 'All';

  /// The day shown: 0 today, -1 yesterday, 1 tomorrow…
  int day = 0;
  final Map<int, List<Game>> days = {};

  void _day(int d) {
    setState(() {
      day = d;
      league = 'All';
    });
    if (d != 0 && !days.containsKey(d)) {
      Sports.i.dayOf(d).then((g) {
        if (mounted) setState(() => days[d] = g);
      });
    }
  }

  static String dayName(int d) {
    if (d == 0) return 'Today';
    if (d == -1) return 'Yesterday';
    if (d == 1) return 'Tomorrow';
    final t = DateTime.now().add(Duration(days: d));
    const wd = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'],
        mo = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
    return '${wd[t.weekday - 1]} ${mo[t.month - 1]} ${t.day}';
  }

  Timer? _ahead;

  @override
  void initState() {
    super.initState();
    Sports.i.load();
    Sports.i.keepFresh();
    // the add-ons' games read ahead while this is on screen, so one pressed starts at once (the owner, 2026-12-27)
    AddonEvents.i.warm();
    _ahead = Timer.periodic(const Duration(seconds: 60), (_) {
      if (mounted && TickerMode.valuesOf(context).enabled && (ModalRoute.of(context)?.isCurrent ?? true)) AddonEvents.i.warm();
    });
  }

  @override
  void dispose() {
    _ahead?.cancel();
    super.dispose();
  }

  void _open(Game g) => Navigator.of(context).push(MaterialPageRoute(builder: (_) => GamePage(g)));

  @override
  Widget build(BuildContext context) {
    return SeenBuilder(
      listenable: Sports.i,
      builder: (context, _) {
        final s = Sports.i;
        if (s.style == 'list') return const ScoresPage();
        // the TV's board, to try on the phone (the owner, 2026-12-05)
        if (s.style == 'board') return const SportsBoard();
        final sports = <String>[];
        for (final l in s.ordered) {
          if (!sports.contains(l.sport) && s.today.any((g) => g.sport == l.sport)) sports.add(l.sport);
        }
        if (sport != 'All' && sport != 'Live' && !sports.contains(sport)) sport = 'All';
        if (sport == 'Live' && !s.today.any((g) => g.live)) sport = 'All';
        final liveOnly = sport == 'Live';
        bool sportOk(Game g) => sport == 'All' || (liveOnly ? g.live : g.sport == sport);
        final names = <String>[];
        for (final l in s.ordered) {
          if (s.today.any((g) => g.league == l.name && sportOk(g))) names.add(l.name);
        }
        if (!names.contains(league)) league = 'All';
        bool pick(Game g) => sportOk(g) && (league == 'All' || g.league == league);
        final shownDay = liveOnly ? 0 : day;
        final games = (shownDay == 0 ? s.today : days[shownDay] ?? <Game>[]).where(pick).toList();
        final next = liveOnly || shownDay != 0 ? <Game>[] : s.tomorrow.where(pick).toList();
        final live = games.where((g) => g.live).toList(), later = games.where((g) => g.state == 'pre').toList();
        // the spotlight: the competition highest in the owner's order first (Serie A over the Süper Lig)
        final rank = {for (final e in s.ordered.asMap().entries) e.value.name: e.key};
        int byOrder(Game a, Game b) => (rank[a.league] ?? 999) - (rank[b.league] ?? 999);
        final top = [...live]..sort(byOrder), soon = [...later]..sort(byOrder);
        // several to slide through: the live ones, then what comes next (owner, 2026-11-30)
        final heroes = [...top, ...soon].take(8).toList();
        final hero = heroes.isEmpty ? null : heroes.first;
        final nLive = s.today.where((g) => g.live).length;
        // each competition its own row, as on the TV: live, then to come, then finished
        List<Widget> byLeague(List<Game> gs) {
          final out = <Widget>[];
          for (final l in s.ordered) {
            final mine = gs.where((g) => g.league == l.name).toList();
            if (mine.isEmpty) continue;
            int rank(Game g) => g.live ? 0 : (g.state == 'pre' ? 1 : 2);
            mine.sort((a, b) => rank(a) != rank(b) ? rank(a) - rank(b) : a.startMs - b.startMs);
            out.add(_Row(l.name, mine, _open, live: mine.where((g) => g.live).length));
          }
          return out;
        }

        return Scaffold(
          backgroundColor: Ink2.page,
          body: SafeArea(
            bottom: false,
            child: RefreshIndicator(
              onRefresh: () => s.load(force: true),
              child: ListView(controller: tabScrolls[1], padding: const EdgeInsets.only(bottom: 30), children: [
                Padding(
                  padding: const EdgeInsets.fromLTRB(20, 14, 12, 8),
                  child: Row(children: [
                    const Expanded(child: Text('Sports', style: TextStyle(fontSize: 30, fontWeight: FontWeight.w700))),
                    if (s.loading) const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2)),
                    // Multi straight from Sports: two places to fill, + Add a game in each (the owner, 2026-12-06)
                    const MultiCircle(),
                    IconButton(
                        tooltip: 'Find a team or a competition',
                        onPressed: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const SportsSearchPage())),
                        icon: const Icon(Icons.search_rounded)),
                    IconButton(onPressed: () => s.load(force: true), icon: const Icon(Icons.refresh_rounded)),
                    IconButton(
                        tooltip: 'Choose sports and leagues',
                        onPressed: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const ChoosePage())),
                        icon: const Icon(Icons.tune_rounded)),
                  ]),
                ),
                SizedBox(
                  height: 46,
                  child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.fromLTRB(16, 0, 16, 6), children: [
                    for (final sp in ['All', if (nLive > 0) 'Live', ...sports])
                      Padding(
                        padding: const EdgeInsets.only(right: 8),
                        child: GestureDetector(
                          onTap: () => setState(() {
                            sport = sp;
                            league = 'All';
                          }),
                          child: Container(
                            padding: const EdgeInsets.symmetric(horizontal: 14),
                            decoration: BoxDecoration(
                                color: sport == sp ? const Color(0xFF2A2F3E) : Colors.transparent, borderRadius: BorderRadius.circular(20)),
                            // the sports by their picture only, so more fit (owner, 2026-11-30)
                            child: Tooltip(
                              message: sp == 'Live'
                                  ? 'Live'
                                  : sp == 'All'
                                      ? 'All'
                                      : sportNames[sp] ?? sp,
                              child: Row(children: [
                                if (sp == 'Live') ...[
                                  const Icon(Icons.circle, size: 10, color: Color(0xFFE5262B)),
                                  const SizedBox(width: 6),
                                  Text('Live $nLive',
                                      style: TextStyle(fontWeight: FontWeight.w600, color: sport == sp ? Colors.white : Colors.white60)),
                                ] else if (sp == 'All')
                                  Text('All', style: TextStyle(fontWeight: FontWeight.w600, color: sport == sp ? Colors.white : Colors.white60))
                                else
                                  Icon(sportIcons[sp] ?? Icons.sports_rounded, size: 22, color: sport == sp ? _lime : Colors.white60),
                              ]),
                            ),
                          ),
                        ),
                      ),
                  ]),
                ),
                // the days, where the competitions were: yesterday, today, tomorrow and the week ahead; the one chosen in the middle
                if (!liveOnly) DayStrip(from: -1, to: 6, day: day, name: dayName, pick: _day),
                const SizedBox(height: 10),
                if (s.error != null)
                  Padding(padding: const EdgeInsets.all(20), child: Text(s.error!, style: const TextStyle(color: Colors.orangeAccent))),
                if (s.today.isEmpty && s.loading) const Padding(padding: EdgeInsets.all(60), child: Center(child: CircularProgressIndicator())),
                if (shownDay != 0 && !days.containsKey(shownDay))
                  const Padding(padding: EdgeInsets.all(60), child: Center(child: CircularProgressIndicator())),
                if (hero != null && shownDay == 0) _Heroes(heroes, _open),
                // your teams' next games: all of them under All, only that sport's under a sport
                if (!liveOnly && shownDay == 0 && s.mine.where(sportOk).isNotEmpty) _Row('Your teams', s.mine.where(sportOk).toList(), _open),
                ...byLeague(games),
                if (next.isNotEmpty) ...[
                  const Padding(
                      padding: EdgeInsets.fromLTRB(20, 34, 20, 0),
                      child: Text('Tomorrow', style: TextStyle(fontSize: 28, fontWeight: FontWeight.w700))),
                  ...byLeague(next),
                ],
                if (!s.loading && games.isEmpty && next.isEmpty && s.error == null)
                  const Padding(padding: EdgeInsets.all(30), child: Text('No games here.', style: TextStyle(color: Ink2.soft))),
              ]),
            ),
          ),
        );
      },
    );
  }
}

/// The game on now (or next), big, with its best channel.
/// The spotlight: one game large, the others by sliding; dots under it.
class _Heroes extends StatefulWidget {
  final List<Game> games;
  final void Function(Game) open;
  const _Heroes(this.games, this.open);
  @override
  State<_Heroes> createState() => _HeroesState();
}

class _HeroesState extends State<_Heroes> {
  int at = 0;
  double h = 250;

  @override
  Widget build(BuildContext context) {
    final gs = widget.games;
    if (at >= gs.length) at = 0;
    if (gs.length == 1) return _Hero(gs.first, () => widget.open(gs.first));
    return Column(children: [
      SizedBox(
        height: h,
        child: PageView.builder(
          itemCount: gs.length,
          onPageChanged: (k) => setState(() => at = k),
          itemBuilder: (context, k) => SingleChildScrollView(
            physics: const NeverScrollableScrollPhysics(),
            child: _Measured(
              onHeight: k == at
                  ? (v) {
                      if ((v - h).abs() > 1) setState(() => h = v);
                    }
                  : null,
              child: _Hero(gs[k], () => widget.open(gs[k])),
            ),
          ),
        ),
      ),
      const SizedBox(height: 6),
      Row(mainAxisAlignment: MainAxisAlignment.center, children: [
        for (var k = 0; k < gs.length; k++)
          AnimatedContainer(
            duration: const Duration(milliseconds: 200),
            margin: const EdgeInsets.symmetric(horizontal: 3),
            width: k == at ? 18 : 6,
            height: 6,
            decoration: BoxDecoration(color: k == at ? _lime : Colors.white24, borderRadius: BorderRadius.circular(3)),
          ),
      ]),
    ]);
  }
}

/// Tells its height once laid out (the spotlight takes the height of the game shown).
class _Measured extends StatefulWidget {
  final Widget child;
  final void Function(double)? onHeight;
  const _Measured({required this.child, this.onHeight});
  @override
  State<_Measured> createState() => _MeasuredState();
}

class _MeasuredState extends State<_Measured> {
  final k = GlobalKey();
  @override
  Widget build(BuildContext context) {
    void measure() => WidgetsBinding.instance.addPostFrameCallback((_) {
          final b = k.currentContext?.findRenderObject();
          if (b is RenderBox && b.hasSize && widget.onHeight != null) widget.onHeight!(b.size.height);
        });
    measure();
    // measured again when the card grows (its best stream line comes a moment later: it was cut off)
    return NotificationListener<SizeChangedLayoutNotification>(
      onNotification: (_) {
        measure();
        return true;
      },
      child: SizeChangedLayoutNotifier(child: KeyedSubtree(key: k, child: widget.child)),
    );
  }
}

class _Hero extends StatefulWidget {
  final Game g;
  final VoidCallback onTap;
  const _Hero(this.g, this.onTap);
  @override
  State<_Hero> createState() => _HeroState();
}

class _HeroState extends State<_Hero> {
  List<Feed>? feeds;
  String gameId = '';

  void _find() {
    if (gameId == widget.g.id || Store.i.lists.isEmpty) return;
    gameId = widget.g.id;
    feeds = null;
    Finder.i.cardFeeds(widget.g).then((f) {
      if (mounted && gameId == widget.g.id) setState(() => feeds = f);
    });
  }

  @override
  Widget build(BuildContext context) {
    _find();
    final g = widget.g;
    final best = feeds != null && feeds!.isNotEmpty ? feeds!.first : null;
    return GestureDetector(
      onTap: widget.onTap,
      child: CustomPaint(
        painter: _Split(_team(g.homeColor, const Color(0xFF1B3A8A)), _team(g.awayColor, const Color(0xFF14532D))),
        child: Padding(
          padding: const EdgeInsets.fromLTRB(20, 26, 20, 22),
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Row(children: [
              _When(g),
              const SizedBox(width: 12),
              Expanded(
                  child: Text(g.league,
                      style: const TextStyle(color: Colors.white70, fontSize: 16, fontWeight: FontWeight.w600), overflow: TextOverflow.ellipsis)),
            ]),
            const SizedBox(height: 22),
            Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Expanded(child: _Side(g.homeLogo, g.home)),
              Padding(
                padding: const EdgeInsets.only(top: 18),
                child: Text(g.state == 'pre' ? 'vs' : scoreOf(g),
                    style: TextStyle(
                        fontSize: g.state == 'pre' ? 26 : 46, fontWeight: FontWeight.w800, color: g.state == 'pre' ? Colors.white70 : Colors.white)),
              ),
              Expanded(child: _Side(g.awayLogo, g.away)),
            ]),
            const SizedBox(height: 22),
            Row(children: [
              FilledButton.icon(
                style: FilledButton.styleFrom(
                    backgroundColor: _lime, foregroundColor: Colors.black, padding: const EdgeInsets.symmetric(horizontal: 22, vertical: 14)),
                onPressed: widget.onTap,
                icon: const Icon(Icons.play_arrow_rounded),
                label: Text(g.live ? 'Watch live' : 'Open', style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 16)),
              ),
              const SizedBox(width: 14),
              if (feeds != null)
                Text('${feeds!.length} stream${feeds!.length == 1 ? '' : 's'}', style: const TextStyle(color: Colors.white70, fontSize: 16)),
            ]),
            // its room kept even before the best stream is known, so every card is the same height
            const SizedBox(height: 12),
            SizedBox(
              height: 24,
              child: best == null
                  ? null
                  : Row(children: [
                      const Text('Best stream: ', style: TextStyle(color: Colors.white60)),
                      Flexible(
                          child: Text(best.name, maxLines: 1, style: const TextStyle(fontWeight: FontWeight.w600), overflow: TextOverflow.ellipsis)),
                      if (best.country.isNotEmpty) _Chip(best.country),
                      if (best.quality.first.isNotEmpty) _Chip(best.quality.first, lime: true),
                    ]),
            ),
          ]),
        ),
      ),
    );
  }
}

class _When extends StatelessWidget {
  final Game g;
  const _When(this.g);
  @override
  Widget build(BuildContext context) => Container(
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
        decoration: BoxDecoration(color: g.live ? const Color(0xFFE5262B) : Colors.black54, borderRadius: BorderRadius.circular(20)),
        child: Row(mainAxisSize: MainAxisSize.min, children: [
          if (g.live) ...[const Icon(Icons.circle, size: 9, color: Colors.white), const SizedBox(width: 6)],
          Text(whenOf(g), style: const TextStyle(fontWeight: FontWeight.w700, letterSpacing: 0.8, fontSize: 13)),
        ]),
      );
}

class _Side extends StatelessWidget {
  final String logo, name;
  const _Side(this.logo, this.name);
  @override
  Widget build(BuildContext context) => Column(children: [
        TeamBadge(logo, size: 76),
        const SizedBox(height: 10),
        // always two lines' room: a long name (Portland Trail Blazers) no longer makes the card taller (owner, 2026-12-01)
        SizedBox(
          height: 46,
          child: Text(name,
              textAlign: TextAlign.center,
              maxLines: 2,
              overflow: TextOverflow.ellipsis,
              style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w700, height: 1.25)),
        ),
      ]);
}

class _Chip extends StatelessWidget {
  final String text;
  final bool lime;
  const _Chip(this.text, {this.lime = false});
  @override
  Widget build(BuildContext context) => Container(
        margin: const EdgeInsets.only(left: 6),
        padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 2),
        decoration: BoxDecoration(color: lime ? const Color(0x33E6B450) : Colors.white12, borderRadius: BorderRadius.circular(5)),
        child: Text(text, style: TextStyle(fontSize: 11.5, fontWeight: FontWeight.w700, color: lime ? _lime : Colors.white70)),
      );
}

class _Row extends StatelessWidget {
  final String title;
  final List<Game> games;
  final void Function(Game) open;
  final int live;
  const _Row(this.title, this.games, this.open, {this.live = 0});
  @override
  Widget build(BuildContext context) => Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(20, 26, 20, 12),
          child: GestureDetector(
            // a competition's name opens its page (table, games)
            onTap: firstLeague(title) == null
                ? null
                : () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => LeaguePage(firstLeague(title)!))),
            child: Row(children: [
              Flexible(child: Text(title, style: const TextStyle(fontSize: 21, fontWeight: FontWeight.w700), overflow: TextOverflow.ellipsis)),
              if (live > 0) ...[
                const SizedBox(width: 10),
                const Icon(Icons.circle, size: 8, color: Color(0xFFE5262B)),
                Text(' $live live', style: const TextStyle(color: Colors.white60, fontWeight: FontWeight.w600)),
              ],
              const SizedBox(width: 8),
              Text('${games.length}', style: const TextStyle(color: Colors.white38)),
              if (firstLeague(title) != null) const Icon(Icons.chevron_right_rounded, color: Colors.white38),
            ]),
          ),
        ),
        SizedBox(
          height: 196,
          child: ListView.separated(
            scrollDirection: Axis.horizontal,
            padding: const EdgeInsets.symmetric(horizontal: 20),
            itemCount: games.length,
            separatorBuilder: (_, __) => const SizedBox(width: 12),
            itemBuilder: (c, k) => GameCard(games[k], () => open(games[k])),
          ),
        ),
      ]);
}

class GameCard extends StatelessWidget {
  final Game g;
  final VoidCallback onTap;
  const GameCard(this.g, this.onTap, {super.key});
  @override
  Widget build(BuildContext context) {
    return GestureDetector(
      onTap: onTap,
      onLongPress: () => gameMenu(context, g, onTap),
      child: ClipRRect(
        borderRadius: BorderRadius.circular(18),
        child: Container(
          width: 290,
          color: const Color(0xFF141416),
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            SizedBox(
              height: 104,
              child: CustomPaint(
                painter: _Split(_team(g.homeColor, const Color(0xFF1B3A8A)), _team(g.awayColor, const Color(0xFF3A3F55))),
                child: Stack(children: [
                  Positioned(left: 10, top: 10, child: _When(g)),
                  Positioned(left: 40, bottom: 8, child: TeamBadge(g.homeLogo, size: 52)),
                  Positioned(right: 40, bottom: 8, child: TeamBadge(g.awayLogo, size: 52)),
                  if (g.state != 'pre')
                    Center(
                      child: Padding(
                        padding: const EdgeInsets.only(top: 30),
                        child: Text(scoreOf(g), style: const TextStyle(fontSize: 26, fontWeight: FontWeight.w800)),
                      ),
                    ),
                ]),
              ),
            ),
            Padding(
              padding: const EdgeInsets.fromLTRB(14, 12, 14, 0),
              child: Text.rich(
                TextSpan(children: [
                  TextSpan(text: g.home, style: const TextStyle(fontWeight: FontWeight.w700)),
                  const TextSpan(text: ' vs ', style: TextStyle(color: Colors.white54)),
                  TextSpan(text: g.away, style: const TextStyle(fontWeight: FontWeight.w700)),
                ]),
                maxLines: 2,
                overflow: TextOverflow.ellipsis,
                style: const TextStyle(fontSize: 16),
              ),
            ),
            Padding(
              padding: const EdgeInsets.fromLTRB(14, 4, 14, 0),
              child: Text(g.league, style: const TextStyle(color: Ink2.soft, fontSize: 13), maxLines: 1, overflow: TextOverflow.ellipsis),
            ),
          ]),
        ),
      ),
    );
  }
}

// ---- a game's page --------------------------------------------------------------------------

class GamePage extends StatefulWidget {
  final Game g;

  /// Opened from another game's full screen: its best channel goes full screen at once, the same way up.
  final bool full;
  const GamePage(this.g, {super.key, this.full = false});
  @override
  State<GamePage> createState() => _GamePageState();
}

class _GamePageState extends State<GamePage> {
  late Game g = widget.g;
  List<Feed>? feeds;
  ChannelIndex? x;
  final starred = <Feed>{};
  Player? player;
  VideoController? video;
  int feedAt = -1, versionAt = 0;
  bool hls = false, muted = true, open = true, failed = false;

  /// The preview waiting for its picture (a channel tapped, started again).
  bool waiting = false;
  StreamSubscription? shows;
  StreamSubscription? err;

  /// A picture that stopped with no "loading" opens the channel again by itself (the reload button's way).
  StallWatch? stall;
  MatchInfo? info;
  bool infoLoaded = false;

  /// This game in the add-ons' live events (a "Live Sports" add-on), offered beside the channels.
  List<(Addon, Preview)> fromAddons = const [];
  int tab = 0;
  Timer? fresh;

  /// The language chosen last ("" every one), and the channels' languages the owner set ("key\tlang").
  String want = '';
  Map<String, String> langOver = {};

  Future<void> _langs() async {
    final p = await SharedPreferences.getInstance();
    final m = <String, String>{};
    for (final e in p.getStringList('feed_lang_over') ?? const <String>[]) {
      final t = e.lastIndexOf('\t');
      if (t > 0) m[e.substring(0, t)] = e.substring(t + 1);
    }
    if (mounted) {
      setState(() {
        langOver = m;
        // every game opens on All channels (owner, 2026-11-30); a language is picked on the page
      });
    }
  }

  String _lang(Feed f) => x == null ? '' : feedLanguage(f, x!, langOver);

  /// The languages the feeds come in, with how many of each.
  Map<String, int> get _counts {
    final m = <String, int>{};
    for (final f in feeds ?? const <Feed>[]) {
      final l = _lang(f);
      if (l.isNotEmpty) m[l] = (m[l] ?? 0) + 1;
    }
    return m;
  }

  /// [want] when some feed is in it, else every language.
  String get _wanted => want.isNotEmpty && _counts.containsKey(want) ? want : '';

  Future<void> _want(String l) async {
    // the channels in it shown, open
    setState(() {
      want = l;
      open = true;
    });
    (await SharedPreferences.getInstance()).setString('feed_lang', l);
  }

  /// The owner's word for this channel's language, kept for every game to come ("" back to Lumen's guess).
  Future<void> _setLang(Feed f) async {
    final ix = x;
    if (ix == null) return;
    final now = _lang(f);
    final pick = await showModalBottomSheet<String>(
      context: context,
      backgroundColor: const Color(0xFF141416),
      builder: (c) => SafeArea(
        child: ListView(shrinkWrap: true, children: [
          ListTile(title: Text('${f.name} is in…', style: const TextStyle(fontWeight: FontWeight.w700))),
          ListTile(
            leading: const Icon(Icons.auto_awesome_rounded),
            title: const Text('Let Lumen tell'),
            onTap: () => Navigator.pop(c, ''),
          ),
          for (final e in feedLangs.entries)
            ListTile(title: Text(e.value), trailing: e.key == now ? const Icon(Icons.check_rounded) : null, onTap: () => Navigator.pop(c, e.key)),
        ]),
      ),
    );
    if (pick == null) return;
    final keys = f.keys(ix);
    final p = await SharedPreferences.getInstance();
    final l = (p.getStringList('feed_lang_over') ?? <String>[]).where((e) => !keys.any((k) => e.startsWith('$k\t'))).toList();
    if (pick.isNotEmpty) l.addAll(keys.map((k) => '$k\t$pick'));
    await p.setStringList('feed_lang_over', l);
    await _langs();
    if (mounted) {
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(
          content:
              Text(pick.isEmpty ? 'Lumen tells ${f.name}\'s language again.' : '${f.name} is in ${feedLangs[pick]} from now on, in every game.')));
    }
  }

  bool wentFull = false;

  /// No picture at the top: the score, the goals and the tabs, and what's chosen plays full screen (the owner,
  /// 2027-01-02). Nothing plays on the page itself.
  late final bool plain = isPhone && Sports.i.plainGame && (widget.g.homeId.isNotEmpty || widget.g.awayId.isNotEmpty);

  /// Watch: the first add-on when that's how games open or there's no channel, else the best channel, full screen.
  Future<void> _watchNow() async {
    if (_turning) return;
    // an add-on with live events may have it even before it's found here
    final can = fromAddons.isNotEmpty || Store.i.addons.any((a) => a.catalogs.any((c) => liveCatalogOf(a, c)));
    final f = feeds ?? const <Feed>[];
    if (can && (AppPrefs.i.watchAddon || f.isEmpty)) {
      await _sideways();
      // none of them has it, and he didn't back out: the channel
      if (await _firstAddon(opening: false) || !mounted || (feeds ?? const []).isEmpty) return;
    }
    if ((feeds ?? const []).isEmpty) return setState(() => tab = 0);
    final k = _wanted.isEmpty ? 0 : feeds!.indexWhere((e) => _lang(e) == _wanted);
    return _playFull(k < 0 ? 0 : k, 0);
  }

  /// Turned on its side before what's watched opens, and kept so (the owner, 2027-01-02: Watch opens it lying down); it
  /// stands up again on the way back. Black meanwhile.
  bool _turning = false;
  Future<void> _sideways() async {
    if (!isPhone) return;
    setState(() => _turning = true);
    turnedByHand = true;
    SystemChrome.setEnabledSystemUIMode(SystemUiMode.immersiveSticky);
    await SystemChrome.setPreferredOrientations([DeviceOrientation.landscapeLeft, DeviceOrientation.landscapeRight]);
    for (var i = 0; i < 20 && mounted && MediaQuery.orientationOf(context) == Orientation.portrait; i++) {
      await Future<void>.delayed(const Duration(milliseconds: 50));
    }
    if (mounted) setState(() => _turning = false);
  }

  Future<void> _playFull(int k, int v) async {
    if (_turning) return;
    _play(k, v);
    await _sideways();
    if (!mounted) return;
    await _full();
    if (!mounted || !plain) return;
    // back on the page: it stops there
    stall?.userPaused = true;
    autoPip.disarm();
    await player?.stop();
    if (mounted) {
      setState(() {
        feedAt = -1;
        waiting = false;
      });
    }
  }

  @override
  void initState() {
    super.initState();
    // a finished game opens on its Actions (the owner, 2026-12-08: Details went to the channels); without the picture,
    // one being played too
    if (g.state == 'post' || (plain && g.live)) tab = 1;
    playersOpen++;
    // another player: the small window stops
    MiniPlay.i.close();
    _langs();
    // the add-ons first: the owner watches them more than the channels now (2026-12-20)
    if (g.live && AppPrefs.i.gameAddonAuto && !Multi.i.showing) {
      // the channels and the list of add-ons once the game has settled, or on Back: they'd slow its start
      _rest = Timer(const Duration(seconds: 15), _restNow);
      unawaited(_firstAddon());
    } else {
      _addonEvents();
      _find();
    }
    _info();
    Sports.i.addListener(_scores);
    Multi.i.addListener(_multi);
    // what happens in a game on: read again every minute
    // and the add-ons' events every 30 seconds while none came, else as they're kept (3 minutes): a slow add-on
    // joins once it answers (the owner, 2026-12-16)
    var ticks = 0;
    fresh = Timer.periodic(const Duration(seconds: 30), (_) {
      ticks++;
      if (g.live && ticks.isEven) _info();
      if (g.state != 'post' && _rest == null) _addonEvents();
    });
  }

  Timer? _rest;
  void _restNow() {
    if (_rest == null || !mounted || straight) return;
    _rest!.cancel();
    _rest = null;
    _addonEvents();
    _find();
  }

  /// The add-ons' events for this game; [top]: in place of the channels (Add-ons pressed).
  Widget _addonsBox({bool top = false}) {
    return Container(
      margin: top ? const EdgeInsets.fromLTRB(12, 4, 12, 8) : const EdgeInsets.fromLTRB(16, 14, 16, 0),
      decoration: BoxDecoration(color: const Color(0xFF141416), borderRadius: BorderRadius.circular(18), border: Border.all(color: Colors.white10)),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        const Padding(
          padding: EdgeInsets.fromLTRB(18, 14, 18, 6),
          child: Text('FROM YOUR ADD-ONS', style: TextStyle(color: Colors.white54, fontSize: 12, letterSpacing: 1.6, fontWeight: FontWeight.w700)),
        ),
        for (final e in fromAddons)
          ListTile(
            contentPadding: const EdgeInsets.symmetric(horizontal: 18),
            leading: ClipRRect(
              borderRadius: BorderRadius.circular(8),
              child: SizedBox(
                width: 64,
                height: 36,
                child: (e.$2.poster.isNotEmpty ? e.$2.poster : e.$1.logo).startsWith('http')
                    ? netImage(e.$2.poster.isNotEmpty ? e.$2.poster : e.$1.logo,
                        fit: BoxFit.cover, errorBuilder: (_, __, ___) => const Icon(Icons.live_tv_rounded))
                    : const Icon(Icons.live_tv_rounded),
              ),
            ),
            title: Text(e.$2.name, maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w600)),
            subtitle: Text(e.$1.name, style: const TextStyle(color: Ink2.soft)),
            // no Multi key by each one: Multi is opened inside the game or at the top (the owner, 2026-12-16)
            trailing: const Icon(Icons.play_arrow_rounded),
            onTap: () => _openEvent(e.$2),
          ),
        const SizedBox(height: 6),
      ]),
    );
  }

  /// Add-ons pressed: their events in place of the channels.
  bool addonsOnly = false;
  bool rechecking = false;

  /// The channels found again (and the add-ons asked again).
  Future<void> _recheck() async {
    setState(() => rechecking = true);
    try {
      await Future.wait([_find(again: true), _addonEvents()]);
    } finally {
      if (mounted) setState(() => rechecking = false);
    }
  }

  Widget _pill(String text, bool on, VoidCallback? tap, {IconData? icon}) => Padding(
        padding: const EdgeInsets.only(right: 8),
        child: GestureDetector(
          onTap: tap,
          child: Container(
            padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 8),
            decoration: BoxDecoration(
              color: on ? Ink2.accent.withValues(alpha: 0.18) : Colors.white.withValues(alpha: 0.08),
              borderRadius: BorderRadius.circular(18),
              border: Border.all(color: on ? Ink2.accent : Colors.white24, width: on ? 1.5 : 1),
            ),
            child: Row(mainAxisSize: MainAxisSize.min, children: [
              if (icon != null) ...[Icon(icon, size: 16, color: Colors.white), const SizedBox(width: 6)],
              Text(text, style: TextStyle(fontWeight: FontWeight.w600, color: tap == null ? Colors.white54 : Colors.white)),
            ]),
          ),
        ),
      );

  /// The languages the channels come in, to pick one (All: every channel).
  Future<void> _pickLang(int total) async {
    final pick = await showModalBottomSheet<String>(
      context: context,
      backgroundColor: const Color(0xFF17171A),
      builder: (c) => SafeArea(
        child: ListView(shrinkWrap: true, children: [
          const Padding(
              padding: EdgeInsets.fromLTRB(20, 16, 20, 6), child: Text('Language', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w700))),
          ListTile(
            title: const Text('All languages'),
            trailing: Text('$total', style: const TextStyle(color: Ink2.soft)),
            leading: Icon(_wanted.isEmpty ? Icons.check_rounded : null),
            onTap: () => Navigator.of(c).pop(''),
          ),
          for (final e in _counts.entries)
            ListTile(
              title: Text(feedLangs[e.key] ?? e.key),
              trailing: Text('${e.value}', style: const TextStyle(color: Ink2.soft)),
              leading: Icon(_wanted == e.key ? Icons.check_rounded : null),
              onTap: () => Navigator.of(c).pop(e.key),
            ),
        ]),
      ),
    );
    if (pick != null) _want(pick);
  }

  Future<void> _addonEvents() async {
    final l = await AddonEvents.i.forGame(g);
    // the same ones again change nothing; none for a moment keeps what was found
    String ids(List<(Addon, Preview)> x) => x.map((e) => '${e.$1.url}|${e.$2.id}').join(',');
    if (!mounted || ids(l) == ids(fromAddons) || (l.isEmpty && fromAddons.isNotEmpty)) return;
    // the add-on picked last time first (the owner, 2026-12-21: Sports Streams, the quickest, is his first)
    final fav = (await SharedPreferences.getInstance()).getString('game_addon_last') ?? '';
    final sorted = [...l.where((e) => e.$1.name == fav), ...l.where((e) => e.$1.name != fav)];
    if (!mounted) return;
    setState(() => fromAddons = sorted);
  }

  /// Pressing a game goes straight into it when Settings → Sports says so (the owner, 2026-12-27, first on the TV: "me
  /// encantó"): Loading from the press itself, then the first add-on, in his order, that has it. Back shows
  /// this page, the game going on in the preview, or goes straight to where he pressed it when he set that. Back while it
  /// loads, or none in 12 seconds: this page.
  ///
  /// [opening]: by itself as the page opens; else Watch pressed. True when it opened, or he backed out of it.
  Future<bool> _firstAddon({bool opening = true}) async {
    // nothing plays on this page meanwhile
    away = true;
    await WidgetsBinding.instance.endOfFrame;
    if (!mounted) return true;
    final turn = isPhone && (!turnedByHand || !opening);
    if (turn) {
      SystemChrome.setPreferredOrientations([DeviceOrientation.landscapeLeft, DeviceOrientation.landscapeRight]);
      SystemChrome.setEnabledSystemUIMode(SystemUiMode.immersiveSticky);
    }
    var up = true;
    final found = ValueNotifier(false);
    unawaited(showGeneralDialog<void>(
      context: context,
      barrierDismissible: false,
      barrierColor: Colors.black,
      transitionDuration: Duration.zero,
      pageBuilder: (c, _, __) => ValueListenableBuilder<bool>(
        valueListenable: found,
        builder: (_, on, __) => PopScope(
          canPop: !on,
          child: Stack(fit: StackFit.expand, children: [
            LoadingFace(name: '${g.home} v ${g.away}'),
            if (!on) Positioned(left: 16, top: 16, child: SafeArea(child: RoundIcon(Icons.arrow_back_ios_new_rounded, () => Navigator.pop(c), dark: true))),
          ]),
        ),
      ),
    ).whenComplete(() => up = false));
    (Addon, Preview, List<Source>)? e;
    try {
      e = await AddonEvents.i.first(g).timeout(const Duration(seconds: 12));
    } catch (_) {}
    if (!mounted) return true;
    if (!up || e == null) {
      final backed = !up;
      if (up) Navigator.of(context).pop();
      if (turn) {
        SystemChrome.setEnabledSystemUIMode(SystemUiMode.edgeToEdge);
        uprightOutsidePlayer();
      }
      away = false;
      _restNow();
      return backed;
    }
    found.value = true;
    final (a, p, list) = e;
    AddonEvents.i.playing = (game: g, events: [if (!fromAddons.any((x) => x.$2.id == p.id)) (a, p), ...fromAddons]);
    PlayerPage.lastLive = null;
    if (AppPrefs.i.gameBackSports && opening) setState(() => straight = true);
    await watch(context, p, p.id, ready: list);
    if (!mounted) return true;
    if (straight) {
      _whenBack(() => Navigator.of(context).pop(), every: 60);
    } else {
      _goOn(p, feedAt, versionAt);
    }
    return true;
  }

  /// Opened straight into its add-on, and Back to skip this page: black, not the page for a moment.
  bool straight = false;

  /// What this page would have played by itself while something was in front.
  VoidCallback? _onBack;

  /// Multi up: the picture here stops (two streams for nothing); Multi closed: it plays again.
  int _beforeMulti = -1, _beforeMultiV = 0;
  void _multi() {
    if (!mounted) return;
    if (Multi.i.showing && feedAt >= 0 && _beforeMulti < 0) {
      _beforeMulti = feedAt;
      _beforeMultiV = versionAt;
      away = true;
      stall?.userPaused = true;
      player?.stop();
    } else if (!Multi.i.showing && _beforeMulti >= 0) {
      final k = _beforeMulti;
      _beforeMulti = -1;
      _whenBack(() {
        away = false;
        if (feeds != null && k < feeds!.length) _play(k, _beforeMultiV);
      });
    }
  }

  /// An add-on's event: its page, where its links are (the preview at the top stops first).
  Future<void> _openEvent(Preview p) async {
    AddonEvents.i.playing = (game: g, events: List.of(fromAddons));
    final picked = firstOr(fromAddons, (e) => e.$2.id == p.id);
    if (picked != null) unawaited(SharedPreferences.getInstance().then((sp) => sp.setString('game_addon_last', picked.$1.name)));
    // stopped, not paused (the owner's iPad, 2026-12-06: the channel kept playing behind the add-on's game, two
    // streams at once, and the add-on's stalled): it closes its link; back here, it opens again
    // and the page's stall watch told it was the owner's: it opened it again after 3 s, behind the add-on's game
    final at = feedAt, v = versionAt;
    away = true;
    stall?.userPaused = true;
    await player?.stop();
    if (!mounted) return;
    PlayerPage.lastLive = null;
    await Navigator.of(context).push(ZoomRoute(builder: (_) => DetailsPage(p)));
    _goOn(p, at, v);
  }

  /// After an add-on's event was opened from here.
  void _goOn(Preview p, int at, int v) {
    // the event's page hands over to its player (in its place): that ends the wait above while the add-on's game
    // still plays (the owner, 2026-12-06: the channel came back on behind it); it plays again only once this page
    // is the one in front again
    _whenBack(() {
      if (Multi.i.showing) return;
      away = false;
      _restNow();
      // the add-on's game played: it goes on here in the preview, with its sound (the owner, 2026-12-21)
      final l = PlayerPage.lastLive;
      PlayerPage.lastLive = null;
      if (plain) {
        uprightOutsidePlayer();
        return;
      }
      if (l != null) return _playAddon(p.name, l.url, l.headers);
      final then = _onBack;
      _onBack = null;
      if (at < 0 && then != null) return then();
      if (at >= 0 && feeds != null && at < feeds!.length) _play(at, v);
    });
  }

  Timer? _back;

  /// An add-on's game or Multi is in front: this page's picture stays stopped till it's shown again.
  bool away = false;

  /// [then] once this page is the one shown again.
  void _whenBack(void Function() then, {int every = 400}) {
    _back?.cancel();
    _back = Timer.periodic(Duration(milliseconds: every), (t) {
      if (!mounted) return t.cancel();
      if (ModalRoute.of(context)?.isCurrent ?? false) {
        t.cancel();
        then();
      }
    });
  }

  Future<void> _info() async {
    final i = await matchInfo(g);
    if (!mounted) return;
    setState(() {
      if (i != null) info = i;
      infoLoaded = true;
    });
  }

  /// The scoreboard read again: this game's score and clock with it.
  void _scores() {
    for (final o in [...Sports.i.today, ...Sports.i.tomorrow]) {
      if (o.id == g.id) {
        if (mounted) setState(() => g = o);
        return;
      }
    }
  }

  /// No lists here, or switched off in Settings: the add-ons take the channels' place (the owner, 2026-12-21).
  bool get _noLists => Store.i.lists.isEmpty || AppPrefs.i.listsOff;

  Future<void> _find({bool again = false}) async {
    if (_noLists) {
      setState(() => feeds = []);
      return;
    }
    final f = await Finder.i.feeds(g, again: again);
    final ix = await Finder.i.index();
    final st = <Feed>{};
    for (final e in f) {
      if (await Finder.i.starred(g, e, ix)) st.add(e);
    }
    if (!mounted) return;
    setState(() {
      feeds = f;
      x = ix;
      starred
        ..clear()
        ..addAll(st);
    });
    // opened from another game's full screen, sideways, and nothing to play: the phone stands up again
    if (widget.full && !wentFull && (f.isEmpty || g.state == 'post')) uprightOutsidePlayer();
    if (plain) {
      // from another game's full screen, this one's best goes full screen too
      if (widget.full && !wentFull && !away && f.isNotEmpty && g.state != 'post') {
        wentFull = true;
        unawaited(_playFull(0, 0));
      }
      return;
    }
    // the best one previewed by itself, muted, while the game's on (the game hasn't begun: on a tap)
    if (away) {
      if (f.isNotEmpty && g.state != 'post' && feedAt < 0) {
        _onBack = () => _play(max(0, _wanted.isEmpty ? 0 : f.indexWhere((e) => _lang(e) == _wanted)), 0);
      }
      return;
    }
    if (f.isNotEmpty && g.state != 'post' && feedAt < 0 && addonLink == null) {
      // the first in the language chosen
      final w = _wanted;
      final k = w.isEmpty ? 0 : f.indexWhere((e) => _lang(e) == w);
      _play(k < 0 ? 0 : k, 0);
      if (widget.full && !wentFull) {
        wentFull = true;
        _full();
      }
    }
  }

  Channel _channel(int index) => Finder.i.channels[index];

  /// A stream of this game itself (its name says the two sides, or "vs"), not a channel.
  bool _isGameFeed(Feed f) {
    final n = ' ${f.name.toLowerCase()} ';
    if (RegExp(r' (vs\.?|v|x|at|@|-) ').hasMatch(n)) return true;
    bool has(String team) {
      final w = team
          .toLowerCase()
          .split(RegExp(r'\s+'))
          .where((e) => e.length >= 4 && !const {'city', 'united', 'real', 'club', 'sporting', 'atlético', 'atletico'}.contains(e));
      return w.any(n.contains);
    }

    return has(g.home) && has(g.away);
  }

  /// A feed's category in the list.
  String _groupOf(Feed f) {
    for (final i in f.index) {
      if (i < Finder.i.channels.length && Finder.i.channels[i].group.isNotEmpty) return Finder.i.channels[i].group;
    }
    return '';
  }

  /// A feed's logo: the first of its copies that has one.
  String _logoOf(Feed f) {
    for (final i in f.index) {
      if (i < Finder.i.channels.length && Finder.i.channels[i].logo.isNotEmpty) return Finder.i.channels[i].logo;
    }
    return '';
  }

  /// The iPad's tab under the picture: Actions, Line-ups or Table.
  int side = 1;

  Widget _sideTabs() => Padding(
        padding: const EdgeInsets.fromLTRB(16, 12, 16, 10),
        child: Container(
          padding: const EdgeInsets.all(4),
          decoration: BoxDecoration(color: const Color(0xFF1C1C1F), borderRadius: BorderRadius.circular(16)),
          child: Row(children: [
            for (final t in const [(1, 'Actions'), (2, 'Line-ups'), (3, 'Table')])
              Expanded(
                child: GestureDetector(
                  onTap: () => setState(() => side = t.$1),
                  child: AnimatedContainer(
                    duration: const Duration(milliseconds: 180),
                    padding: const EdgeInsets.symmetric(vertical: 10),
                    decoration: BoxDecoration(color: side == t.$1 ? Ink2.accent : Colors.transparent, borderRadius: BorderRadius.circular(12)),
                    child: Text(t.$2,
                        textAlign: TextAlign.center,
                        style: TextStyle(fontWeight: FontWeight.w700, fontSize: 15, color: side == t.$1 ? Colors.white : Colors.white54)),
                  ),
                ),
              ),
          ]),
        ),
      );

  Widget _infoPart(int t) => info == null
      ? Padding(
          padding: const EdgeInsets.all(30),
          child: Center(
              child: infoLoaded
                  ? const Text('ESPN has nothing more for this game yet.', style: TextStyle(color: Ink2.soft))
                  : const CircularProgressIndicator()),
        )
      : t == 1
          ? ActionsTab(info!, g)
          : t == 2
              ? LineupsTab(info!, g)
              : TableTab(info!, g);

  /// The playing channel's other qualities, to pick from (only when it has more than one).
  Future<void> _pickQuality() async {
    final f = feeds;
    if (f == null || feedAt < 0 || f[feedAt].quality.length < 2) return;
    final cur = f[feedAt];
    final v = await showModalBottomSheet<int>(
      context: context,
      backgroundColor: const Color(0xFF141416),
      builder: (c) => SafeArea(
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          const ListTile(title: Text('Quality', style: TextStyle(fontWeight: FontWeight.w700))),
          for (var k = 0; k < cur.quality.length; k++)
            ListTile(
              title: Text(cur.quality[k].replaceAll('·', '').isEmpty ? 'Standard' : cur.quality[k].replaceAll('·', '')),
              trailing: k == versionAt ? const Icon(Icons.check_rounded) : null,
              onTap: () => Navigator.pop(c, k),
            ),
        ]),
      ),
    );
    if (v != null && mounted) _play(feedAt, v);
  }

  /// An add-on's game playing in the preview (back from it full screen): its name and link; null for a channel.
  String? addonName;
  ({String url, Map<String, String> headers})? addonLink;

  void _playAddon(String name, String url, Map<String, String> headers) {
    if (away) return;
    player ??= quickLive(Player());
    video ??= VideoController(player!);
    (stall ??= StallWatch(player!, _reset)..start()).opened();
    err?.cancel();
    shows?.cancel();
    shows = player!.stream.buffering.listen((b) {
      if (mounted && b != waiting) setState(() => waiting = b);
    });
    waiting = true;
    muted = false;
    player!.setVolume(100);
    player!.open(Media(url, httpHeaders: headers));
    setState(() {
      addonName = name;
      addonLink = (url: url, headers: headers);
      feedAt = -1;
      failed = false;
    });
  }

  void _play(int feed, int version, {bool asHls = false}) {
    // nothing plays here while an add-on's game or Multi is in front (its stall watch, a retry, a refresh)
    if (away) return;
    addonName = null;
    addonLink = null;
    final f = feeds![feed];
    final c = _channel(f.index[version]);
    player ??= quickLive(Player());
    video ??= VideoController(player!);
    (stall ??= StallWatch(player!, _reset)..start()).opened();
    err?.cancel();
    err = player!.stream.error.listen((_) => _failed());
    shows?.cancel();
    shows = player!.stream.buffering.listen((b) {
      if (mounted && b != waiting) setState(() => waiting = b);
    });
    waiting = true;
    player!.setVolume(muted ? 0 : 100);
    player!.open(Media(Live.i.urlOf(c, hls: asHls), httpHeaders: const {'User-Agent': liveAgent}));
    _armPip(c);
    setState(() {
      feedAt = feed;
      versionAt = version;
      hls = asHls;
      failed = false;
    });
  }

  // swiping home: the game goes on in iOS's small window (the owner, 2026-12-13)
  // Lumen's own player goes on silent meanwhile, so coming back is at once, not loaded again (the owner, 2026-12-13)
  late final autoPip = AutoPip(away: () {
    player?.setVolume(0);
  }, back: (_) {
    if (!mounted || player == null) return;
    player!.setVolume(muted ? 0 : 100);
    soundBack(player!);
  });

  void _armPip(Channel c) => autoPip.arm(Live.i.urlOf(c, hls: true), headers: const {'User-Agent': liveAgent}, player: player);

  /// This one wouldn't play: its other ending, then its next version, then the next channel.
  void _failed() {
    if (!mounted || feeds == null || feedAt < 0) return;
    final f = feeds![feedAt];
    final c = _channel(f.index[versionAt]);
    if (!hls && c.url.isEmpty) return _play(feedAt, versionAt, asHls: true);
    if (versionAt + 1 < f.index.length) return _play(feedAt, versionAt + 1);
    if (feedAt + 1 < feeds!.length) return _play(feedAt + 1, 0);
    setState(() => failed = true);
  }

  /// The channel opened again from its start (stuck or behind).
  void _reset() {
    final a = addonLink;
    if (a != null && feedAt < 0) return _playAddon(addonName ?? '', a.url, a.headers);
    if (feeds == null || feedAt < 0) return;
    _play(feedAt, versionAt, asHls: hls);
  }

  /// Dragged: the channels shown, in their new order, first in this competition.
  Future<void> _moved(List<int> shownIdx, int from, int to) async {
    final ix = x;
    final f = feeds;
    if (ix == null || f == null) return;
    if (to > from) to--;
    final l = [for (final k in shownIdx) f[k]];
    l.insert(to, l.removeAt(from));
    final was = feedAt >= 0 ? f[feedAt] : null;
    await Finder.i.setOrder(g, l.sublist(0, (from > to ? from : to) + 1), ix);
    await _find(again: true);
    if (was != null && feeds != null && mounted) {
      final k = feeds!.indexWhere((e) => e.name == was.name && e.country == was.country);
      if (k >= 0) setState(() => feedAt = k);
    }
  }

  void _sound() {
    muted = !muted;
    player?.setVolume(muted ? 0 : 100);
    setState(() {});
  }

  /// The other games on now: this competition's first, then the rest in the owner's order of competitions.
  List<Game> get _onNow {
    final rank = {for (final e in Sports.i.ordered.asMap().entries) e.value.name: e.key};
    return Sports.i.today.where((o) => o.live && o.id != g.id).toList()
      ..sort((a, b) {
        final sa = a.league == g.league ? -1 : rank[a.league] ?? 999, sb = b.league == g.league ? -1 : rank[b.league] ?? 999;
        return sa - sb;
      });
  }

  Future<void> _full() async {
    if (player == null || video == null) return;
    if (feedAt < 0 && addonName == null) return;
    muted = false;
    player!.setVolume(100);
    final name = feedAt >= 0 ? feeds![feedAt].name : addonName!;
    await Navigator.of(context).push(MaterialPageRoute(builder: (_) => _FullScreen(this, name)));
    // back: the same channel, still playing, with its sound
    if (mounted) setState(() {});
  }

  Future<void> _menu(Feed f) async {
    final ix = x;
    if (ix == null) return;
    final pick = await showModalBottomSheet<String>(
      context: context,
      backgroundColor: const Color(0xFF141416),
      builder: (c) => SafeArea(
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          ListTile(title: Text(f.name, style: const TextStyle(fontWeight: FontWeight.w700))),
          ListTile(
            leading: const Icon(Icons.translate_rounded),
            title: const Text('Language'),
            subtitle: Text(_lang(f).isEmpty
                ? 'Not known: set it'
                : '${feedLangs[_lang(f)] ?? _lang(f)}${langOver.keys.any((k) => f.keys(ix).contains(k)) ? ' (set by you)' : ' (as Lumen tells)'}'),
            onTap: () => Navigator.pop(c, 'lang'),
          ),
          ListTile(
              leading: const Icon(Icons.remove_circle_outline),
              title: Text('Remove from ${g.league} games'),
              onTap: () => Navigator.pop(c, 'league')),
          ListTile(leading: const Icon(Icons.block), title: const Text('Remove from every game'), onTap: () => Navigator.pop(c, 'all')),
        ]),
      ),
    );
    if (pick == null) return;
    if (pick == 'lang') return _setLang(f);
    await Finder.i.remove(g, f, ix, everywhere: pick == 'all');
    if (!mounted) return;
    ScaffoldMessenger.of(context)
        .showSnackBar(SnackBar(content: Text('${f.name} won\'t come up ${pick == 'all' ? 'in any game' : 'in ${g.league} games'}.')));
    final playing = feedAt >= 0 && feeds![feedAt] == f;
    if (playing) {
      player?.stop();
      feedAt = -1;
    }
    _find(again: true);
  }

  Future<void> _star(Feed f) async {
    final ix = x;
    if (ix == null) return;
    final on = !starred.contains(f);
    await Finder.i.star(g, f, ix, on);
    if (!mounted) return;
    ScaffoldMessenger.of(context)
        .showSnackBar(SnackBar(content: Text(on ? '${f.name} comes first in ${g.league} games.' : '${f.name} is no longer first.')));
    final was = feedAt >= 0 ? feeds![feedAt] : null;
    await _find(again: true);
    if (was != null && feeds != null) {
      final k = feeds!.indexWhere((e) => e.name == was.name && e.country == was.country);
      if (k >= 0) setState(() => feedAt = k);
    }
  }

  @override
  void dispose() {
    _rest?.cancel();
    // the sound stops with the page
    fresh?.cancel();
    autoPip.dispose();
    playersOpen--;
    playerClosed();
    Sports.i.removeListener(_scores);
    Multi.i.removeListener(_multi);
    _back?.cancel();
    stall?.stop();
    err?.cancel();
    shows?.cancel();
    player?.setVolume(0);
    player?.dispose();
    // opened sideways from another game: upright again on the way out (its full screen does it when it opened)
    if (widget.full && !wentFull) {
      SystemChrome.setEnabledSystemUIMode(SystemUiMode.edgeToEdge);
      uprightOutsidePlayer();
    }
    super.dispose();
  }

  /// The page scrolled down: its head in one line.
  bool _small = false;

  Widget _factsBox(Widget child) => Container(
        margin: const EdgeInsets.fromLTRB(8, 0, 8, 10),
        padding: const EdgeInsets.symmetric(horizontal: 4, vertical: 10),
        decoration: BoxDecoration(color: scoresBox, borderRadius: BorderRadius.circular(18)),
        child: child,
      );

  /// The first kept at the top with the rest scrolling under it, or all of it scrolling where there's little height.
  Widget _tallOr(bool tall, List<Widget> l) => tall
      ? Column(children: [
          l.first,
          Expanded(
            child: NotificationListener<ScrollUpdateNotification>(
              onNotification: (n) {
                final m = n.metrics;
                if (n.depth != 0 || m.axis != Axis.vertical) return false;
                // small only with enough below that it stays scrolled once there's more room; large again at the top
                final small = _small ? m.pixels > 6 : m.pixels > 70 && m.maxScrollExtent > 330;
                if (small != _small) setState(() => _small = small);
                return false;
              },
              child: ListView(key: ValueKey(tab), padding: EdgeInsets.zero, children: l.sublist(1)),
            ),
          ),
        ])
      : ListView(padding: EdgeInsets.zero, children: l);

  @override
  Widget build(BuildContext context) {
    if (straight || _turning) return const ColoredBox(color: Colors.black);
    final f = feeds;
    final cur = f != null && feedAt >= 0 && feedAt < f.length ? f[feedAt] : null;
    final others = Sports.i.today.where((o) => o.league == g.league && o.id != g.id && o.live).toList();
    final size = MediaQuery.sizeOf(context);
    // an iPad on its side: the picture and the game at the left, the channels and the tabs beside it at the right,
    // as on the PC and the TV, so the picture no longer fills the screen (the owner, 2026-12-06)
    final wide = size.width >= 900 && size.width > size.height;
    // a phone: the score as on the TV under the picture, the tabs kept under it, one line a channel, the other
    // games on now as small cards (the owner, 2026-12-06)
    final compact = !wide && size.width < 600;
    // an iPad on its side: the channels always at the right, the game's tabs under the picture at the left
    // (the owner, 2026-12-06)
    final shown = wide ? 0 : tab;
    final teams = g.homeId.isNotEmpty || g.awayId.isNotEmpty;
    final picture = AspectRatio(
      aspectRatio: 16 / 9,
      child: Container(
        color: Colors.black,
        child: video == null && g.state == 'post'
            ? HighlightBox(g)
            : video == null
                ? Center(
                    child: f == null
                        ? const Column(mainAxisSize: MainAxisSize.min, children: [
                            CircularProgressIndicator(),
                            SizedBox(height: 12),
                            Text('Finding channels…', style: TextStyle(color: Ink2.soft)),
                          ])
                        : Text(f.isEmpty ? 'No channel found for this game.' : 'Pick a channel below.', style: const TextStyle(color: Ink2.soft)),
                  )
                : Stack(children: [
                    Positioned.fill(child: GestureDetector(onTap: _full, child: TurnedVideo(Video(controller: video!, controls: NoVideoControls)))),
                    if (failed) const Center(child: Text('None of these channels would play right now.', style: TextStyle(color: Ink2.soft))),
                    if (waiting && !failed)
                      IgnorePointer(
                        child: Center(
                          child: Column(mainAxisSize: MainAxisSize.min, children: [
                            const CircularProgressIndicator(color: Colors.white),
                            const SizedBox(height: 10),
                            Text('Loading ${feedAt >= 0 && feeds != null ? feeds![feedAt].name : addonName ?? ''}…',
                                style: const TextStyle(shadows: [Shadow(blurRadius: 6)])),
                          ]),
                        ),
                      ),
                    Positioned(
                      right: 10,
                      bottom: 10,
                      child: Row(children: [
                        if (cur != null && cur.quality.length > 1) ...[
                          RoundIcon(Icons.hd_outlined, _pickQuality, size: 40, tip: 'Quality', dark: true),
                          const SizedBox(width: 8),
                        ],
                        RoundIcon(muted ? Icons.volume_off_rounded : Icons.volume_up_rounded, _sound,
                            size: 40, tip: muted ? 'Sound on' : 'Sound off', dark: true),
                        const SizedBox(width: 8),
                        RoundIcon(Icons.refresh_rounded, _reset, size: 40, tip: 'Start the channel again', dark: true),
                        const SizedBox(width: 8),
                        RoundIcon(Icons.fullscreen_rounded, _full, size: 40, tip: 'Full screen', dark: true),
                      ]),
                    ),
                  ]),
      ),
    );
    final head = <Widget>[
      Padding(
        padding: const EdgeInsets.fromLTRB(20, 18, 20, 4),
        child: Text('${g.home} v ${g.away}', style: const TextStyle(fontSize: 26, fontWeight: FontWeight.w700)),
      ),
      Padding(
        padding: const EdgeInsets.fromLTRB(20, 8, 20, 6),
        child: Row(children: [
          TeamBadge(g.homeLogo, size: 40),
          TeamBadge(g.awayLogo, size: 40),
          const SizedBox(width: 12),
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              // the competition's page (its table, Form, Fixtures) from its name
              GestureDetector(
                onTap: firstLeague(g.league) == null
                    ? null
                    : () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => LeaguePage(firstLeague(g.league)!))),
                child: Row(mainAxisSize: MainAxisSize.min, children: [
                  Flexible(child: Text(g.league, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w600))),
                  if (firstLeague(g.league) != null) const Icon(Icons.chevron_right_rounded, color: Ink2.soft),
                ]),
              ),
              Text(
                  [
                    if (g.state != 'pre') scoreOf(g),
                    whenOf(g),
                    if (g.startMs > 0) 'Kick-off ${clockOf(g.startMs)}',
                  ].join(' · '),
                  style: TextStyle(color: g.live ? const Color(0xFFFF5A5F) : Ink2.soft)),
            ]),
          ),
        ]),
      ),
      // follow either side: its games first in Sports and on Home
      Padding(
        padding: const EdgeInsets.fromLTRB(16, 4, 16, 0),
        child: ListenableBuilder(
          listenable: Sports.i,
          builder: (context, _) => Wrap(spacing: 8, children: [
            for (final t in [
              [g.homeId, g.home, g.homeLogo],
              [g.awayId, g.away, g.awayLogo],
            ])
              if (t[0].isNotEmpty)
                ActionChip(
                  avatar: Icon(Sports.i.teams.containsKey(t[0]) ? Icons.star_rounded : Icons.star_border_rounded,
                      size: 18, color: Sports.i.teams.containsKey(t[0]) ? _lime : Colors.white70),
                  label: Text(t[1]),
                  shape: const StadiumBorder(side: BorderSide(color: Colors.white24)),
                  backgroundColor: Colors.transparent,
                  onPressed: () => Sports.i.follow(t[0], t[1], t[2], !Sports.i.teams.containsKey(t[0]), path: g.path),
                ),
          ]),
        ),
      ),
    ];
    final rest = <Widget>[
      Padding(
        padding: EdgeInsets.fromLTRB(16, compact ? 8 : 14, 16, compact ? 6 : 12),
        child: Container(
          padding: const EdgeInsets.all(4),
          decoration: BoxDecoration(color: const Color(0xFF1C1C1F), borderRadius: BorderRadius.circular(16)),
          child: Row(children: [
            for (final t in [
              [0, 'Channels'],
              [1, 'Actions'],
              [2, 'Line-ups'],
              [3, 'Table'],
            ])
              Expanded(
                child: GestureDetector(
                  onTap: () => setState(() => tab = t[0] as int),
                  child: AnimatedContainer(
                    duration: const Duration(milliseconds: 180),
                    padding: const EdgeInsets.symmetric(vertical: 10),
                    decoration: BoxDecoration(color: tab == t[0] ? Ink2.accent : Colors.transparent, borderRadius: BorderRadius.circular(12)),
                    child: Text(t[1] as String,
                        textAlign: TextAlign.center,
                        style: TextStyle(fontWeight: FontWeight.w700, fontSize: 15, color: tab == t[0] ? Colors.white : Colors.white54)),
                  ),
                ),
              ),
          ]),
        ),
      ),
      if (shown != 0)
        Padding(
          padding: const EdgeInsets.symmetric(horizontal: 16),
          child: info == null
              ? Padding(
                  padding: const EdgeInsets.all(30),
                  child: Center(
                      child: infoLoaded
                          ? const Text('ESPN has nothing more for this game yet.', style: TextStyle(color: Ink2.soft))
                          : const CircularProgressIndicator()),
                )
              : shown == 1
                  ? ActionsTab(info!, g)
                  : shown == 2
                      ? LineupsTab(info!, g)
                      : TableTab(info!, g),
        ),
      if (shown == 0) ...[
        if (g.state == 'post' && AppPrefs.i.youtubeKey.isNotEmpty) Highlights(g),
        if (Store.i.lists.isEmpty && fromAddons.isEmpty)
          const Padding(
            padding: EdgeInsets.all(20),
            child: Text('No Live TV list here yet. Add one in Settings → Live TV → Your lists, or sign in to your Lumen account.',
                style: TextStyle(color: Ink2.soft)),
          ),
        if (Store.i.lists.isNotEmpty && AppPrefs.i.listsOff && fromAddons.isEmpty)
          const Padding(
            padding: EdgeInsets.all(20),
            child: Text('Looking for this game in your add-ons…', style: TextStyle(color: Ink2.soft)),
          ),
        if (f != null && f.isNotEmpty)
          Container(
            margin: const EdgeInsets.symmetric(horizontal: 16),
            decoration:
                BoxDecoration(color: const Color(0xFF141416), borderRadius: BorderRadius.circular(18), border: Border.all(color: Colors.white10)),
            child: Column(children: [
              if (!compact)
                InkWell(
                  onTap: () => setState(() => open = !open),
                  child: Padding(
                    padding: const EdgeInsets.fromLTRB(18, 14, 14, 14),
                    child: Row(children: [
                      Expanded(
                        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                          const Text('WATCHING ON',
                              style: TextStyle(color: Colors.white54, fontSize: 12, letterSpacing: 1.6, fontWeight: FontWeight.w700)),
                          const SizedBox(height: 4),
                          Row(children: [
                            Flexible(
                                child: Text(cur?.name ?? '—',
                                    style: const TextStyle(fontSize: 19, fontWeight: FontWeight.w700), overflow: TextOverflow.ellipsis)),
                            if (cur != null && cur.country.isNotEmpty) _Chip(cur.country),
                          ]),
                          if (cur != null) Text(cur.likely, style: const TextStyle(color: Ink2.soft)),
                        ]),
                      ),
                      Text('${feedAt + 1} of ${f.length}', style: const TextStyle(color: Ink2.soft)),
                      Icon(open ? Icons.expand_less_rounded : Icons.expand_more_rounded),
                    ]),
                  ),
                ),
              if (open && !compact) const Divider(height: 1, color: Colors.white10),
              if (open || compact)
                // one button for the language (a list to pick from), Recheck, and Add-ons when they have this game
                // (the owner, 2026-12-05, as on the TV)
                SizedBox(
                  height: 52,
                  child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 7), children: [
                    if (_counts.length > 1)
                      _pill('${_wanted.isEmpty ? 'All languages' : feedLangs[_wanted] ?? _wanted}  ▾', _wanted.isNotEmpty, () => _pickLang(f.length)),
                    _pill(rechecking ? 'Checking…' : 'Recheck', false, rechecking ? null : _recheck, icon: Icons.refresh_rounded),
                    if (fromAddons.isNotEmpty)
                      _pill(addonsOnly ? 'Channels' : 'Add-ons  ${fromAddons.length}', addonsOnly, () => setState(() => addonsOnly = !addonsOnly),
                          icon: Icons.extension_rounded),
                  ]),
                ),
              if ((open || compact) && addonsOnly) _addonsBox(top: true),
              if ((open || compact) && !addonsOnly)
                (() {
                  final shownIdx = [
                    for (var k = 0; k < f.length; k++)
                      if (_wanted.isEmpty || _lang(f[k]) == _wanted || k == feedAt) k
                  ];
                  // two groups (the owner, 2026-12-06): the game's own streams, then the channels
                  final game = [
                    for (final k in shownIdx)
                      if (_isGameFeed(f[k])) k
                  ];
                  final chans = [
                    for (final k in shownIdx)
                      if (!_isGameFeed(f[k])) k
                  ];
                  Widget list(List<int> idx) => ReorderableListView(
                        shrinkWrap: true,
                        physics: const NeverScrollableScrollPhysics(),
                        buildDefaultDragHandles: false,
                        padding: const EdgeInsets.only(bottom: 4),
                        onReorder: (a, b) => _moved(idx, a, b),
                        proxyDecorator: (child, _, __) => Material(color: Colors.transparent, child: child),
                        children: [
                          for (var j = 0; j < idx.length; j++)
                            _FeedRow(
                              f[idx[j]],
                              idx[j] == feedAt,
                              idx[j] == feedAt ? versionAt : -1,
                              starred.contains(f[idx[j]]) || f[idx[j]].score >= 1500,
                              // a channel chosen by hand plays in the picture at the top (full screen from there)
                              (v) => plain ? _playFull(idx[j], v) : _play(idx[j], v),
                              () => _star(f[idx[j]]),
                              () => _menu(f[idx[j]]),
                              j,
                              // one line a channel everywhere, its logo, no HD / SD (the owner, 2026-12-06)
                              compact: true,
                              logo: _logoOf(f[idx[j]]),
                              group: _groupOf(f[idx[j]]),
                              key: ValueKey('${f[idx[j]].name}|${f[idx[j]].country}'),
                            ),
                        ],
                      );
                  Widget head(String t, int n) => Padding(
                        padding: const EdgeInsets.fromLTRB(18, 10, 18, 4),
                        child: Row(children: [
                          Text(t, style: TextStyle(color: Ink2.accent, fontSize: 11.5, letterSpacing: 1.6, fontWeight: FontWeight.w800)),
                          const SizedBox(width: 8),
                          Text('$n', style: const TextStyle(color: Colors.white38, fontSize: 11.5, fontWeight: FontWeight.w700)),
                        ]),
                      );
                  return Column(children: [
                    if (game.isNotEmpty) ...[head('THIS GAME', game.length), list(game)],
                    if (chans.isNotEmpty) ...[head('CHANNELS', chans.length), list(chans)],
                    const SizedBox(height: 4),
                  ]);
                })(),
            ]),
          ),
        if (f != null && f.isNotEmpty)
          const Padding(
            padding: EdgeInsets.fromLTRB(22, 10, 22, 0),
            child: Text(
                '★ marks your channels for this competition; tap it to put one first, hold it to set its language or remove it. Hold a channel and drag it to put them in your order.',
                style: TextStyle(color: Ink2.faint, fontSize: 12.5)),
          ),
        if (fromAddons.isNotEmpty && !addonsOnly) _addonsBox(),
      ],
      if (shown == 0 && compact && _onNow.isNotEmpty)
        MiniGameStrip(_onNow, (o) => Navigator.of(context).pushReplacement(MaterialPageRoute(builder: (_) => GamePage(o)))),
      if (shown == 0 && !compact && others.isNotEmpty)
        _Row('Live in ${g.league}', others, (o) => Navigator.of(context).pushReplacement(MaterialPageRoute(builder: (_) => GamePage(o)))),
    ];
    final back = Padding(
      padding: const EdgeInsets.fromLTRB(12, 6, 12, 8),
      child: Row(children: [RoundIcon(Icons.arrow_back_ios_new_rounded, () => Navigator.pop(context)), const Spacer()]),
    );
    final tabBar = rest.removeAt(0);
    if (plain) {
      return Scaffold(
        backgroundColor: Colors.black,
        // lying down a moment on the way to the player and back: all of it scrolls
        body: _tallOr(size.height > 480, [
          Container(
            color: const Color(0xFF171719),
            child: SafeArea(
              bottom: false,
              child: Column(children: [
                GameHead(g, info: info, small: _small && size.height > 480, watch: g.state == 'post' ? null : _watchNow, watchHold: () async {
                  final v = await pickWatch(context, AppPrefs.i.watchAddon);
                  if (v != null) await AppPrefs.i.set('watch_addon', v);
                }),
                WordTabs(const [(1, 'Facts'), (0, 'Channels'), (2, 'Line-ups'), (3, 'Table')], tab, (t) => setState(() {
                  tab = t;
                  _small = false;
                })),
              ]),
            ),
          ),
          ...[
              const SizedBox(height: 12),
              if (tab == 1) ...[
                if (g.state == 'post' && AppPrefs.i.youtubeKey.isNotEmpty)
                  Padding(
                    padding: const EdgeInsets.fromLTRB(8, 0, 8, 10),
                    child: ClipRRect(borderRadius: BorderRadius.circular(18), child: AspectRatio(aspectRatio: 16 / 9, child: ColoredBox(color: scoresBox, child: HighlightBox(g)))),
                  ),
                // what happened first; the numbers under it, or alone while nothing has (the owner, 2027-01-02)
                if (info == null)
                  _factsBox(_infoPart(1))
                else ...[
                  if (info!.events.isNotEmpty) _factsBox(ActionsTab(info!, g, plain: true)),
                  if (info!.stats.isNotEmpty || info!.beats.isNotEmpty) _factsBox(StatsCard(info!.stats, info!.beats, g)),
                  if (info!.events.isEmpty && (info!.box.isNotEmpty || (info!.stats.isEmpty && info!.beats.isEmpty))) _factsBox(ActionsTab(info!, g, plain: true)),
                  MoreFacts(info!.more, info!.table, g, onTable: () => setState(() {
                    tab = 3;
                    _small = false;
                  }), box: _factsBox),
                ],
              ] else
                ...rest,
              SizedBox(height: 40 + MediaQuery.paddingOf(context).bottom),
          ],
        ]),
      );
    }
    return Scaffold(
      backgroundColor: Ink2.page,
      body: SafeArea(
        bottom: false,
        child: wide
            ? Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Expanded(
                  flex: 3,
                  child: Column(children: [
                    back,
                    Padding(padding: const EdgeInsets.only(left: 12), child: ClipRRect(borderRadius: BorderRadius.circular(14), child: picture)),
                    Expanded(
                      child: ListView(padding: const EdgeInsets.only(left: 12, bottom: 30), children: [
                        if (teams)
                          GameScoreCard(g, info: info,
                              onLeague: firstLeague(g.league) == null
                                  ? null
                                  : () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => LeaguePage(firstLeague(g.league)!))))
                        else
                          ...head,
                        _sideTabs(),
                        Padding(padding: const EdgeInsets.symmetric(horizontal: 16), child: _infoPart(side)),
                      ]),
                    ),
                  ]),
                ),
                Expanded(
                  flex: 2,
                  child: ListView(padding: const EdgeInsets.only(top: 50, bottom: 40), children: rest),
                ),
              ])
            : compact && teams
                ? Column(children: [
                    // the picture at the top with back on it, the score and the tabs kept under it; the rest scrolls
                    Stack(children: [
                      picture,
                      Positioned(
                          left: 8, top: 8, child: RoundIcon(Icons.arrow_back_ios_new_rounded, () => Navigator.pop(context), size: 40, dark: true)),
                    ]),
                    GameScoreCard(g, info: info,
                        onLeague: firstLeague(g.league) == null
                            ? null
                            : () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => LeaguePage(firstLeague(g.league)!)))),
                    tabBar,
                    Expanded(child: ListView(padding: const EdgeInsets.only(bottom: 40), children: rest)),
                  ])
                // the picture stays at the top; only the channels and the rest scroll under it
                : Column(children: [
                    back,
                    picture,
                    Expanded(child: ListView(padding: const EdgeInsets.only(bottom: 40), children: [...head, tabBar, ...rest])),
                  ]),
      ),
    );
  }
}

bool _realCountry(String c) => c.isNotEmpty && (c.length <= 3 || c == 'ARAB');

/// A channel's short name and where it comes from: "US (ESPN+ 132) | Soccer: Atlético Madrid vs. Real Betis" is
/// "Atlético Madrid vs. Real Betis" from "US (ESPN+ 132)"; a channel's own name stays, its category under it.
(String, String) _feedTitle(String name, String group) {
  final cat = group.replaceFirst(RegExp(r'^\s*[A-Za-z]{2,5}\s*[|:\-–]\s*'), '').trim();
  final parts = name.split('|').map((e) => e.trim()).where((e) => e.isNotEmpty).toList();
  if (parts.length < 2) return (name.trim(), cat);
  // the longest part is the game; the others say where it's from
  // the part that says the two sides ("vs", "x", "at"), else the longest
  final vs = RegExp(r' (vs\.?|v|x|at|@|-) ', caseSensitive: false);
  var at = parts.indexWhere((e) => vs.hasMatch(' $e '));
  if (at < 0) {
    at = 0;
    for (var k = 1; k < parts.length; k++) {
      if (parts[k].length > parts[at].length) at = k;
    }
  }
  final title = parts[at].replaceFirst(RegExp(r'^[A-Za-z ]{2,14}:\s*'), '');
  final rest = [
    for (var k = 0; k < parts.length; k++)
      if (k != at && !RegExp(r'^[\d\-./: ]+$').hasMatch(parts[k])) parts[k]
  ];
  return (title, [...rest, if (cat.isNotEmpty && !rest.contains(cat)) cat].join(' · '));
}

/// The moving bars by the channel playing.
class _Playing extends StatefulWidget {
  const _Playing();
  @override
  State<_Playing> createState() => _PlayingState();
}

class _PlayingState extends State<_Playing> with SingleTickerProviderStateMixin {
  late final AnimationController c = AnimationController(vsync: this, duration: const Duration(milliseconds: 900))..repeat(reverse: true);
  @override
  void dispose() {
    c.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => AnimatedBuilder(
        animation: c,
        builder: (_, __) => Row(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.end, children: [
          for (final (k, ph) in const [(0, 0.0), (1, 0.45), (2, 0.8)].indexed)
            Container(
              width: 3,
              height: 4 + 10 * ((c.value + ph.$2) % 1.0),
              margin: EdgeInsets.only(left: k == 0 ? 0 : 2),
              decoration: BoxDecoration(color: Ink2.accent, borderRadius: BorderRadius.circular(1.5)),
            ),
        ]),
      );
}

class _FeedRow extends StatelessWidget {
  final Feed f;
  final bool on, star;
  final int version, at;
  final void Function(int) play;
  final VoidCallback onStar, onHold;

  /// A phone: one line, the name, its country, its qualities and ★ (the owner, 2026-12-06).
  final bool compact;
  final String logo;

  /// The channel's category in the list ("US| ESPN+"), said under its name.
  final String group;
  const _FeedRow(this.f, this.on, this.version, this.star, this.play, this.onStar, this.onHold, this.at,
      {this.compact = false, this.logo = '', this.group = '', super.key});

  Widget _quality(int v) => GestureDetector(
        onTap: () => play(v),
        child: Container(
          padding: EdgeInsets.symmetric(horizontal: compact ? 8 : 10, vertical: compact ? 3 : 4),
          decoration: BoxDecoration(
            color: v == version ? _lime : Colors.transparent,
            borderRadius: BorderRadius.circular(16),
            border: Border.all(color: v == version ? _lime : Colors.white30),
          ),
          child: Row(mainAxisSize: MainAxisSize.min, children: [
            Icon(v == version ? Icons.equalizer_rounded : Icons.play_arrow_rounded, size: 14, color: v == version ? Colors.black : Colors.white),
            const SizedBox(width: 4),
            Text(f.quality[v].replaceAll('·', '').isEmpty ? (compact ? 'SD' : 'Standard') : f.quality[v].replaceAll('·', ''),
                style: TextStyle(fontWeight: FontWeight.w700, fontSize: 12, color: v == version ? Colors.black : Colors.white)),
          ]),
        ),
      );

  @override
  Widget build(BuildContext context) {
    if (compact) {
      final (title, from) = _feedTitle(f.name, group);
      // hold and drag to put it in your order; the star: tap to put first, hold for its language or to remove it
      return ReorderableDelayedDragStartListener(
        index: at,
        child: Padding(
          padding: const EdgeInsets.fromLTRB(8, 4, 8, 0),
          child: ClipRRect(
            borderRadius: BorderRadius.circular(12),
            child: Material(
              // the one playing: a soft orange, a bar at its edge and moving bars (the owner, 2026-12-06)
              color: on ? const Color(0x24FF6A3D) : const Color(0xFF1A1A1D),
              shape: RoundedRectangleBorder(
                  borderRadius: BorderRadius.circular(12), side: BorderSide(color: on ? const Color(0x66FF6A3D) : Colors.transparent)),
              child: InkWell(
                onTap: () => play(0),
                child: Container(
                  height: 60,
                  decoration: BoxDecoration(border: Border(left: BorderSide(color: on ? Ink2.accent : Colors.transparent, width: 4))),
                  padding: const EdgeInsets.only(left: 8),
                  child: Row(children: [
                    // the channel's logo in a dark rounded square, all the same size
                    Container(
                      width: 42,
                      height: 42,
                      margin: const EdgeInsets.only(right: 12),
                      padding: const EdgeInsets.all(5),
                      decoration: BoxDecoration(
                          color: const Color(0xFF0E0E10), borderRadius: BorderRadius.circular(10), border: Border.all(color: Colors.white10)),
                      child: logo.isEmpty
                          ? const Icon(Icons.tv_rounded, size: 18, color: Colors.white38)
                          : netImage(logo,
                              fit: BoxFit.contain, errorBuilder: (_, __, ___) => const Icon(Icons.tv_rounded, size: 18, color: Colors.white38)),
                    ),
                    Expanded(
                      child: Column(mainAxisAlignment: MainAxisAlignment.center, crossAxisAlignment: CrossAxisAlignment.start, children: [
                        Row(children: [
                          Flexible(
                            child: Text(title,
                                style: TextStyle(fontSize: 15, fontWeight: FontWeight.w700, color: on ? Ink2.accent : Colors.white),
                                maxLines: 1,
                                overflow: TextOverflow.ellipsis),
                          ),
                          if (on) const Padding(padding: EdgeInsets.only(left: 8), child: _Playing()),
                        ]),
                        if (from.isNotEmpty)
                          Padding(
                            padding: const EdgeInsets.only(top: 2),
                            child: Text(from,
                                maxLines: 1,
                                overflow: TextOverflow.ellipsis,
                                style: const TextStyle(fontSize: 12.5, color: Colors.white54, fontWeight: FontWeight.w600)),
                          ),
                      ]),
                    ),
                    // the country in its own column by the star, the same place on every line (the owner, 2026-12-06);
                    // a group's own word ("NEXT |") isn't a country and isn't shown
                    SizedBox(width: 50, child: Center(child: _realCountry(f.country) ? _Chip(f.country) : null)),
                    GestureDetector(
                      onLongPress: onHold,
                      child: SizedBox(
                        width: 44,
                        child: IconButton(
                          tooltip: star ? 'One of your channels here' : 'Put first in this competition',
                          onPressed: onStar,
                          icon: Icon(star ? Icons.star_rounded : Icons.star_border_rounded, size: 22, color: star ? Ink2.accent : Colors.white54),
                        ),
                      ),
                    ),
                  ]),
                ),
              ),
            ),
          ),
        ),
      );
    }
    return Padding(
      padding: const EdgeInsets.fromLTRB(10, 6, 10, 0),
      child: Material(
        color: on ? const Color(0xFF2A2418) : const Color(0xFF1C1C1F),
        shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(12), side: BorderSide(color: on ? const Color(0x99E6B450) : Colors.transparent)),
        child: InkWell(
          borderRadius: BorderRadius.circular(12),
          onTap: () => play(0),
          onLongPress: onHold,
          child: Padding(
            padding: const EdgeInsets.fromLTRB(4, 6, 2, 8),
            child: Row(children: [
              ReorderableDragStartListener(
                index: at,
                child: const Padding(
                    padding: EdgeInsets.symmetric(horizontal: 8, vertical: 10),
                    child: Icon(Icons.drag_handle_rounded, color: Colors.white38, size: 20)),
              ),
              Expanded(
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Row(children: [
                    Flexible(
                        child: Text(f.name,
                            style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w600), maxLines: 1, overflow: TextOverflow.ellipsis)),
                    if (f.country.isNotEmpty) _Chip(f.country),
                  ]),
                  Text(f.likely, style: const TextStyle(color: Ink2.soft, fontSize: 12)),
                  const SizedBox(height: 5),
                  Wrap(spacing: 6, runSpacing: 4, children: [
                    for (var v = 0; v < f.quality.length; v++) _quality(v),
                  ]),
                ]),
              ),
              // always at the right edge, the same place on every row
              SizedBox(
                width: 44,
                child: IconButton(
                  tooltip: star ? 'One of your channels here' : 'Put first in this competition',
                  onPressed: onStar,
                  icon: Icon(star ? Icons.star_rounded : Icons.star_border_rounded, color: star ? _lime : Colors.white54),
                ),
              ),
            ]),
          ),
        ),
      ),
    );
  }
}

/// The days across, the one chosen kept in the middle of the screen (owner, 2026-11-30).
class DayStrip extends StatefulWidget {
  final int from, to, day;
  final String Function(int) name;
  final void Function(int) pick;
  const DayStrip({super.key, required this.from, required this.to, required this.day, required this.name, required this.pick});
  @override
  State<DayStrip> createState() => _DayStripState();
}

class _DayStripState extends State<DayStrip> {
  static const w = 116.0;
  final sc = ScrollController();
  Timer? back;

  /// The chosen day under the middle of the screen (the list has half a screen of room at each end).
  void _center({bool jump = false}) {
    if (!sc.hasClients) return;
    final to = ((widget.day - widget.from) * w).clamp(0.0, sc.position.maxScrollExtent);
    jump ? sc.jumpTo(to) : sc.animateTo(to, duration: const Duration(milliseconds: 250), curve: Curves.easeOut);
  }

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addPostFrameCallback((_) => _center(jump: true));
  }

  @override
  void didUpdateWidget(DayStrip old) {
    super.didUpdateWidget(old);
    if (old.day != widget.day) WidgetsBinding.instance.addPostFrameCallback((_) => _center());
  }

  @override
  void dispose() {
    back?.cancel();
    sc.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final screen = MediaQuery.sizeOf(context).width;
    return SizedBox(
      height: 46,
      // slid by hand: a second after it stops, back to the day chosen (owner, 2026-11-30)
      child: NotificationListener<UserScrollNotification>(
        onNotification: (n) {
          back?.cancel();
          if (n.direction == ScrollDirection.idle) back = Timer(const Duration(seconds: 1), _center);
          return false;
        },
        child: ListView(
          controller: sc,
          scrollDirection: Axis.horizontal,
          padding: EdgeInsets.symmetric(horizontal: (screen - w) / 2),
          children: [
            for (var d = widget.from; d <= widget.to; d++)
              GestureDetector(
                onTap: () => widget.pick(d),
                child: SizedBox(
                  width: w,
                  child: Center(
                    child: Text(widget.name(d),
                        maxLines: 1,
                        style: TextStyle(
                            fontSize: d == widget.day ? 19 : 17.5,
                            fontWeight: FontWeight.w700,
                            color: d == widget.day ? Colors.white : Colors.white38)),
                  ),
                ),
              ),
          ],
        ),
      ),
    );
  }
}

/// The same picture, sideways and full screen: nothing reloads, and back keeps it playing on the page.
class _FullScreen extends StatefulWidget {
  final _GamePageState page;
  final String name;
  const _FullScreen(this.page, this.name);
  @override
  State<_FullScreen> createState() => _FullScreenState();
}

/// Full screen, as Vesper's bar: icons only. Pause, start again, the channel and LIVE at the left;
/// the language, every channel and ★ at the right; back at the top left, turn at the top right.
class _FullScreenState extends State<_FullScreen> {
  bool shown = true;
  Timer? hide;
  StreamSubscription? playing;

  _GamePageState get p => widget.page;

  @override
  void initState() {
    super.initState();
    SystemChrome.setEnabledSystemUIMode(SystemUiMode.immersiveSticky);
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted) keepTurnThenFollow(context);
    });
    playing = p.player?.stream.playing.listen((_) {
      if (mounted) setState(() {});
    });
    _later();
  }

  void _later() {
    hide?.cancel();
    hide = Timer(const Duration(seconds: 4), () {
      if (mounted) setState(() {
        shown = false;
        more = false;
      });
    });
  }

  @override
  void dispose() {
    hide?.cancel();
    playing?.cancel();
    if (!onward) {
      SystemChrome.setEnabledSystemUIMode(SystemUiMode.edgeToEdge);
      // upright again on a phone, and kept so; an iPad turns as it's held
      uprightOutsidePlayer();
    }
    super.dispose();
  }

  List<Feed> get _feeds => p.feeds ?? const <Feed>[];

  /// The channel playing, its other versions after it, then the game's other channels: for the TV.
  List<Channel> get _sendable {
    final out = <Channel>[];
    final f = _now;
    if (f != null) {
      for (var k = 0; k < f.index.length; k++) {
        out.add(p._channel(f.index[(p.versionAt + k) % f.index.length]));
      }
    }
    for (final o in _feeds) {
      if (o == f) continue;
      for (final i in o.index) {
        out.add(p._channel(i));
      }
    }
    return out;
  }

  /// This game's picture stopped here, so a link of its own isn't left open beside the TV's or iOS's.
  void _stopHere() {
    p.stall?.userPaused = true;
    p.player?.stop();
  }

  Future<void> _pick(String v) async {
    setState(() => more = false);
    switch (v) {
      case 'tv':
        await _toTv();
      case 'pip':
        await _toPip();
      case 'lock':
        setState(() => locked = true);
    }
  }

  Future<void> _toTv() async {
    final l = _sendable;
    if (l.isEmpty) return;
    hide?.cancel();
    final name = '${p.g.home} v ${p.g.away}';
    final ok = await sendToTv(context,
        title: name,
        airUrl: Live.i.urlOf(l.first, hls: true),
        items: [for (final c in l.take(8)) (url: Live.i.urlOf(c, hls: p.hls), headers: const {'User-Agent': liveAgent}, label: name, name: c.name, type: '', id: '')]);
    if (ok && mounted) _stopHere();
    _later();
  }

  Future<void> _toPip() async {
    final l = _sendable;
    if (l.isEmpty) return;
    final g = p.g;
    final ok = await toSystemPip(context,
        url: Live.i.urlOf(l.first, hls: true), headers: const {'User-Agent': liveAgent}, again: (_) => GamePage(g, full: true));
    if (!ok || !mounted) return;
    _stopHere();
    if (mounted) Navigator.pop(context);
  }
  Feed? get _now => p.feedAt >= 0 && p.feedAt < _feeds.length ? _feeds[p.feedAt] : null;

  Future<T?> _sheet<T>(String title, List<Widget> Function(BuildContext c) rows) {
    hide?.cancel();
    final upright = MediaQuery.orientationOf(context) == Orientation.portrait;
    // on its side: a panel in from the right, the picture still seen at the left, as the TV's (the owner, 2026-12-06)
    if (!upright) {
      return showGeneralDialog<T>(
        context: context,
        barrierDismissible: true,
        barrierLabel: title,
        barrierColor: Colors.black26,
        transitionDuration: const Duration(milliseconds: 200),
        transitionBuilder: (c, a, _, child) => SlideTransition(
            position: Tween(begin: const Offset(1, 0), end: Offset.zero).animate(CurvedAnimation(parent: a, curve: Curves.easeOutCubic)),
            child: child),
        pageBuilder: (c, _, __) => Align(
          alignment: Alignment.centerRight,
          child: Material(
            color: const Color(0xF0151821),
            child: SizedBox(
              width: (MediaQuery.sizeOf(c).width * 0.42).clamp(300.0, 420.0),
              height: double.infinity,
              child: SafeArea(
                left: false,
                child: Column(children: [
                  ListTile(dense: true, title: Text(title, style: const TextStyle(fontWeight: FontWeight.w700))),
                  Expanded(child: ListView(padding: const EdgeInsets.only(bottom: 16), children: rows(c))),
                ]),
              ),
            ),
          ),
        ),
      );
    }
    // a fixed size, the picture still seen: three or so rows; scrolling moves the rows, not the sheet
    return showModalBottomSheet<T>(
      context: context,
      backgroundColor: const Color(0xF0151821),
      isScrollControlled: true,
      shape: const RoundedRectangleBorder(borderRadius: BorderRadius.vertical(top: Radius.circular(20))),
      builder: (c) => SizedBox(
        height: MediaQuery.sizeOf(c).height * (upright ? 0.3 : 0.5),
        child: Column(children: [
          Center(
              child: Container(
                  margin: const EdgeInsets.only(top: 8),
                  width: 36,
                  height: 4,
                  decoration: BoxDecoration(color: Colors.white24, borderRadius: BorderRadius.circular(2)))),
          ListTile(dense: true, title: Text(title, style: const TextStyle(fontWeight: FontWeight.w700))),
          Expanded(child: ListView(padding: const EdgeInsets.only(bottom: 16), children: rows(c))),
        ]),
      ),
    );
  }

  Future<void> _language() async {
    final l = p._counts;
    final w = p._wanted;
    final pick = await _sheet<String>(
        'Language of the broadcast',
        (c) => [
              ListTile(title: const Text('Any'), trailing: w.isEmpty ? const Icon(Icons.check_rounded) : null, onTap: () => Navigator.pop(c, '')),
              for (final e in l.entries)
                ListTile(
                  title: Text(feedLangs[e.key] ?? e.key),
                  subtitle: Text('${e.value} channel${e.value == 1 ? '' : 's'}'),
                  trailing: w == e.key ? const Icon(Icons.check_rounded) : null,
                  onTap: () => Navigator.pop(c, e.key),
                ),
            ]);
    if (pick != null) {
      // the language kept; its channels offered, and the picture stays till one is tapped (owner, 2026-11-30)
      p._want(pick);
      if (mounted) setState(() {});
      return _channels(only: pick);
    }
    if (mounted) setState(() {});
    _later();
  }

  /// The games on now: this competition's first, then the rest in the owner's order of competitions.
  List<Game> get _onNow {
    final g = p.g;
    final rank = {for (final e in Sports.i.ordered.asMap().entries) e.value.name: e.key};
    return Sports.i.today.where((o) => o.live && o.id != g.id).toList()
      ..sort((a, b) {
        final sa = a.league == g.league ? -1 : rank[a.league] ?? 999, sb = b.league == g.league ? -1 : rank[b.league] ?? 999;
        return sa - sb;
      });
  }

  /// Swiped up: the other games across the bottom, as cards to slide through (as YouTube's).
  bool others = false;

  /// Another game: straight into its full screen, the screen kept as it is (it doesn't stand up between).
  bool onward = false;

  void _go(Game o) {
    final nav = Navigator.of(p.context);
    onward = true;
    Navigator.pop(context);
    nav.pushReplacement(MaterialPageRoute(builder: (_) => GamePage(o, full: true)));
  }

  /// How far the strip of other games is pulled up (0 hidden … its height open): it follows the finger.
  double pulled = 0;
  static const stripH = 168.0;

  void _drag(DragUpdateDetails d) {
    hide?.cancel();
    setState(() {
      others = true;
      pulled = (pulled - d.delta.dy).clamp(0.0, stripH);
    });
  }

  void _let(DragEndDetails d) {
    final v = d.primaryVelocity ?? 0;
    final open = v < -200 || (v <= 200 && pulled > stripH / 2);
    setState(() {
      pulled = open ? stripH : 0;
      others = open;
    });
    if (!open) _later();
  }

  /// As YouTube's More videos: the games on now across the bottom, small, the game still seen above.
  Widget _strip() {
    final l = _onNow;
    return AnimatedPositioned(
      duration: const Duration(milliseconds: 60),
      left: 0,
      right: 0,
      bottom: pulled - stripH,
      height: stripH,
      child: GestureDetector(
        onVerticalDragUpdate: _drag,
        onVerticalDragEnd: _let,
        child: Container(
          decoration: const BoxDecoration(
              gradient: LinearGradient(begin: Alignment.bottomCenter, end: Alignment.topCenter, colors: [Color(0xEE000000), Color(0x00000000)])),
          child: SafeArea(
            top: false,
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Center(
                  child: Container(
                      margin: const EdgeInsets.only(top: 6, bottom: 6),
                      width: 38,
                      height: 4,
                      decoration: BoxDecoration(color: Colors.white38, borderRadius: BorderRadius.circular(2)))),
              Padding(
                padding: const EdgeInsets.fromLTRB(24, 0, 24, 6),
                child: Text(l.isEmpty ? 'No other game on now' : 'More games', style: const TextStyle(fontWeight: FontWeight.w600)),
              ),
              if (l.isNotEmpty)
                Expanded(
                  child: ListView.separated(
                    scrollDirection: Axis.horizontal,
                    padding: const EdgeInsets.symmetric(horizontal: 24),
                    itemCount: l.length,
                    separatorBuilder: (_, __) => const SizedBox(width: 10),
                    itemBuilder: (context, k) => _card(l[k], 80),
                  ),
                ),
            ]),
          ),
        ),
      ),
    );
  }

  /// A game as a picture: its two colours, the badges and the score, the minute and the competition under.
  Widget _card(Game x, double h) => GestureDetector(
        onTap: () => _go(x),
        child: SizedBox(
          width: h * 16 / 9,
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            ClipRRect(
              borderRadius: BorderRadius.circular(16),
              child: SizedBox(
                height: h,
                child: CustomPaint(
                  painter: _Split(_team(x.homeColor, const Color(0xFF1B3A8A)), _team(x.awayColor, const Color(0xFF14532D))),
                  child: Stack(children: [
                    Center(
                      child: Row(mainAxisAlignment: MainAxisAlignment.center, children: [
                        TeamBadge(x.homeLogo, size: h * 0.36),
                        Padding(
                          padding: const EdgeInsets.symmetric(horizontal: 16),
                          child: Text(scoreOf(x), style: TextStyle(fontSize: h * 0.2, fontWeight: FontWeight.w800, shadows: [Shadow(blurRadius: 6)])),
                        ),
                        TeamBadge(x.awayLogo, size: h * 0.36),
                      ]),
                    ),
                    Positioned(
                      right: 8,
                      bottom: 8,
                      child: Container(
                        padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 2),
                        decoration: BoxDecoration(color: const Color(0xFFE5262B), borderRadius: BorderRadius.circular(6)),
                        child: Text(whenOf(x), style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w700)),
                      ),
                    ),
                  ]),
                ),
              ),
            ),
            const SizedBox(height: 4),
            Text('${x.home} v ${x.away}',
                maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w600, fontSize: 11)),
          ]),
        ),
      );

  /// Every channel for the game; after a language is chosen, only those in it.
  Future<void> _channels({String only = ''}) async {
    final f = _feeds;
    final w = only;
    final k = await _sheet<int>(
        w.isEmpty ? 'Channels for this game' : 'Channels in ${feedLangs[w] ?? w}',
        (c) => [
              for (var i = 0; i < f.length; i++)
                if (w.isEmpty || p._lang(f[i]) == w)
                  ListTile(
                    dense: true,
                    leading: Icon(i == p.feedAt ? Icons.equalizer_rounded : Icons.play_arrow_rounded, color: i == p.feedAt ? _lime : Colors.white54),
                    title: Text(f[i].name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w600)),
                    subtitle: Text([f[i].country, feedLangs[p._lang(f[i])] ?? '', f[i].likely].where((x) => x.isNotEmpty).join(' · ')),
                    trailing: (p.starred.contains(f[i]) || f[i].score >= 1500) ? Icon(Icons.star_rounded, color: _lime, size: 18) : null,
                    onTap: () => Navigator.pop(c, i),
                  ),
            ]);
    if (k != null) p._play(k, 0);
    if (mounted) setState(() {});
    _later();
  }

  Widget _i(IconData i, String tip, VoidCallback tap, {Color? color}) => IconButton(
        tooltip: tip,
        icon: Icon(i, color: color ?? Colors.white),
        iconSize: 24,
        onPressed: () {
          tap();
          if (mounted) setState(() {});
          _later();
        },
      );

  /// A glass pill holding a few buttons, or one round button.
  Widget _glass(Widget child, {bool round = false}) => ClipRRect(
        borderRadius: BorderRadius.circular(40),
        child: BackdropFilter(
          filter: ImageFilter.blur(sigmaX: 16, sigmaY: 16),
          child: Container(
            padding: EdgeInsets.symmetric(horizontal: round ? 0 : 6, vertical: round ? 0 : 2),
            decoration:
                BoxDecoration(color: const Color(0x66262A36), borderRadius: BorderRadius.circular(40), border: Border.all(color: Colors.white24)),
            child: child,
          ),
        ),
      );

  bool locked = false;
  // the ⋯ key opens the TV, the small window and the lock in the same row (the owner, 2026-12-12: not a sheet)
  bool more = false;

  Future<void> _quality() async {
    final f = _now;
    if (f == null || f.quality.length < 2) return;
    final v = await _sheet<int>(
        'Quality',
        (c) => [
              for (var k = 0; k < f.quality.length; k++)
                ListTile(
                  title: Text(f.quality[k].replaceAll('·', '').isEmpty ? 'Standard' : f.quality[k].replaceAll('·', '')),
                  trailing: k == p.versionAt ? const Icon(Icons.check_rounded) : null,
                  onTap: () => Navigator.pop(c, k),
                ),
            ]);
    if (v != null) p._play(p.feedAt, v);
    if (mounted) setState(() {});
    _later();
  }

  @override
  Widget build(BuildContext context) => IpadTurn(child: Builder(builder: _page));

  Widget _page(BuildContext context) {
    final on = p.player?.state.playing ?? false;
    final f = _now;
    final star = f != null && (p.starred.contains(f) || f.score >= 1500);
    final g = p.g;
    final q = f == null || p.versionAt >= f.quality.length ? '' : f.quality[p.versionAt].replaceAll('·', '');
    // the game's time along the line: from kick-off to about two hours on
    final now = DateTime.now().millisecondsSinceEpoch;
    final end = g.startMs > 0 ? g.startMs + 2 * 3600000 : 0;
    final part = g.startMs > 0 && end > g.startMs ? ((now - g.startMs) / (end - g.startMs)).clamp(0.0, 1.0) : 0.0;
    return Scaffold(
      backgroundColor: Colors.black,
      body: GestureDetector(
        behavior: HitTestBehavior.opaque,
        onTap: () {
          // the strip open: a tap on the game closes it
          if (others || pulled > 0) {
            setState(() {
              others = false;
              pulled = 0;
            });
            _later();
            return;
          }
          setState(() => shown = !shown);
          if (shown) _later();
        },
        // pulled up: the other games come up with the finger
        onVerticalDragUpdate: locked ? null : _drag,
        onVerticalDragEnd: locked ? null : _let,
        child: Stack(children: [
          if (p.video != null) Positioned.fill(child: TurnedVideo(Video(controller: p.video!, controls: NoVideoControls))),
          if (p.waiting && !p.failed) const IgnorePointer(child: Center(child: CircularProgressIndicator(color: Colors.white))),
          if (shown && locked)
            Positioned(
              right: 16,
              top: 12,
              child: SafeArea(child: _glass(_i(Icons.lock_rounded, 'Unlock', () => setState(() => locked = false)), round: true)),
            ),
          if (others || pulled > 0) _strip(),
          if (shown && !locked && !others && pulled == 0) ...[
            const Positioned.fill(
              child: IgnorePointer(
                child: DecoratedBox(
                    decoration: BoxDecoration(
                        gradient: LinearGradient(
                            begin: Alignment.topCenter,
                            end: Alignment.bottomCenter,
                            colors: [Color(0x99000000), Color(0x00000000), Color(0x00000000), Color(0xCC000000)],
                            stops: [0, 0.25, 0.55, 1]))),
              ),
            ),
            // the top: close at the left; quality, lock, sound, turn at the right
            Positioned(
              left: 16,
              right: 16,
              top: 10,
              child: SafeArea(
                bottom: false,
                child: Row(children: [
                  _glass(_i(Icons.close_rounded, 'Close', () => Navigator.pop(context)), round: true),
                  const Spacer(),
                  if (q.isNotEmpty || (f != null && f.quality.length > 1))
                    _glass(TextButton(
                      onPressed: _quality,
                      child: Text(q.isEmpty ? 'Standard' : q, style: const TextStyle(color: Colors.white, fontWeight: FontWeight.w700, fontSize: 15)),
                    )),
                  const SizedBox(width: 8),
                  _glass(_i(p.muted ? Icons.volume_off_rounded : Icons.volume_up_rounded, p.muted ? 'Sound on' : 'Sound off', p._sound), round: true),
                  const SizedBox(width: 8),
                  _glass(_i(Icons.screen_rotation_rounded, 'Turn the screen', () => turnScreen(context)), round: true),
                  // lock, the TV and the small window under one key (the owner, 2026-12-12: too many keys up here)
                  const SizedBox(width: 8),
                  AnimatedSize(
                    duration: const Duration(milliseconds: 220),
                    curve: Curves.easeOutCubic,
                    child: more
                        ? Row(mainAxisSize: MainAxisSize.min, children: [
                            _glass(_i(Icons.cast_rounded, 'Play on the TV', () => _pick('tv')), round: true),
                            if (Platform.isIOS) ...[
                              const SizedBox(width: 8),
                              _glass(_i(Icons.picture_in_picture_alt_rounded, 'Picture in picture', () => _pick('pip')), round: true),
                            ],
                            const SizedBox(width: 8),
                            _glass(_i(Icons.lock_open_rounded, 'Lock the screen', () => _pick('lock')), round: true),
                            const SizedBox(width: 8),
                          ])
                        : const SizedBox.shrink(),
                  ),
                  _glass(_i(more ? Icons.close_rounded : Icons.more_horiz_rounded, more ? 'Fewer' : 'More', () {
                    setState(() => more = !more);
                    _later();
                  }), round: true),
                ]),
              ),
            ),
            // the bottom: the channel and the game at the left; pause and our buttons at the right; the line under
            Positioned(
              left: 24,
              right: 24,
              bottom: 6,
              child: SafeArea(
                top: false,
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisSize: MainAxisSize.min, children: [
                  Row(crossAxisAlignment: CrossAxisAlignment.end, children: [
                    Expanded(
                      child: Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisSize: MainAxisSize.min, children: [
                        Text((f?.name ?? widget.name).toUpperCase(),
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            style: const TextStyle(color: Colors.white70, fontSize: 13, letterSpacing: 0.6)),
                        Text('${g.home} v ${g.away}',
                            maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 26, fontWeight: FontWeight.w700)),
                        Text([if (g.state != 'pre') scoreOf(g), g.league].join(' · '), style: const TextStyle(color: Colors.white60, fontSize: 13)),
                      ]),
                    ),
                    _glass(
                        _i(on ? Icons.pause_rounded : Icons.play_arrow_rounded, on ? 'Pause' : 'Play',
                            () => p.stall != null ? p.stall!.toggle() : p.player?.playOrPause()),
                        round: true),
                    const SizedBox(width: 10),
                    _glass(Row(mainAxisSize: MainAxisSize.min, children: [
                      _i(Icons.refresh_rounded, 'Start the channel again', p._reset),
                      if (p._counts.length > 1) _i(Icons.translate_rounded, 'Language', _language),
                      _i(Icons.format_list_bulleted_rounded, 'Channels', _channels),
                      if (f != null)
                        _i(star ? Icons.star_rounded : Icons.star_border_rounded, 'Put first in this competition', () => p._star(f),
                            color: star ? _lime : null),
                    ])),
                  ]),
                  const SizedBox(height: 12),
                  ClipRRect(
                    borderRadius: BorderRadius.circular(3),
                    child: LinearProgressIndicator(value: part, minHeight: 4, color: const Color(0xFFE5262B), backgroundColor: Colors.white24),
                  ),
                  const SizedBox(height: 8),
                  Row(children: [
                    if (g.startMs > 0) Text(clockOf(g.startMs), style: const TextStyle(fontSize: 13)),
                    const SizedBox(width: 10),
                    if (g.live)
                      Container(
                        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 3),
                        decoration: BoxDecoration(color: const Color(0xFFE5262B), borderRadius: BorderRadius.circular(20)),
                        child: const Text('● LIVE', style: TextStyle(fontSize: 12, fontWeight: FontWeight.w700)),
                      ),
                    const Spacer(),
                    const Text('⌃  Swipe up for the other games  ⌃', style: TextStyle(color: Colors.white60, fontSize: 12)),
                    const Spacer(),
                    // the time now, small
                    Text(clockOf(now), style: const TextStyle(color: Colors.white60, fontSize: 12)),
                  ]),
                ]),
              ),
            ),
          ],
        ]),
      ),
    );
  }
}

/// Which sports and competitions Sports shows, and in what order: on or off, and dragged into place.
class ChoosePage extends StatefulWidget {
  const ChoosePage({super.key});
  @override
  State<ChoosePage> createState() => _ChoosePageState();
}

// Sports and leagues, in the look of the rest of the app (the owner, 2026-12-08): a search at the top to find a
// competition and turn it on or off, the sports in a card, each league with its badge.
class _ChoosePageState extends State<ChoosePage> {
  late Set<String> hidden = Set.of(Sports.i.hidden);
  late List<League> order = Sports.i.ordered;
  bool moved = false;
  String q = '';
  final _find = TextEditingController();

  static const _card = Color(0xFF1C1D22);

  @override
  void dispose() {
    _find.dispose();
    // saved, then sent at once, so the TV takes the same (the owner, 2026-12-05)
    Future.wait([
      Sports.i.setHidden(hidden),
      if (moved) Sports.i.setOrder([for (final l in order) l.name])
    ]).then((_) => Account.i.sync());
    super.dispose();
  }

  Widget _badge(League l, {double size = 28}) {
    final url = Sports.i.logos[l.name];
    if (url == null) Sports.i.logoFor(l);
    final mark = Icon(sportIcons[l.sport] ?? Icons.sports_rounded, size: size * 0.75, color: Colors.white54);
    return SizedBox(
      width: size,
      height: size,
      child: url == null || url.isEmpty ? Center(child: mark) : netImage(url, fit: BoxFit.contain, errorBuilder: (_, __, ___) => Center(child: mark)),
    );
  }

  Widget _heading(String t) => Padding(
        padding: const EdgeInsets.fromLTRB(20, 20, 20, 8),
        child: Text(t.toUpperCase(), style: const TextStyle(color: Colors.white54, letterSpacing: 0.8, fontWeight: FontWeight.w600, fontSize: 12.5)),
      );

  static const _sportTint = {
    'Soccer': Color(0xFF30D158),
    'Football': Color(0xFFB4772F),
    'Basketball': Color(0xFFFF9F0A),
    'Baseball': Color(0xFFFF453A),
    'Hockey': Color(0xFF64D2FF),
    'Fighting': Color(0xFFBF5AF2),
    'Rugby': Color(0xFF5E5CE6),
    'Aussie rules': Color(0xFFE5B800),
    'Racing': Color(0xFFFF375F),
    'Golf': Color(0xFF34C759),
    'Tennis': Color(0xFF9CC23A),
    'Cricket': Color(0xFF8FD14F),
    'Volleyball': Color(0xFFFFD60A),
    'Lacrosse': Color(0xFF0A84FF),
    'Field hockey': Color(0xFF40C8E0),
  };

  Widget _row(League l, int k, {required bool drag}) {
    final on = !hidden.contains(l.name);
    return Padding(
      key: ValueKey(l.name),
      padding: const EdgeInsets.fromLTRB(14, 0, 14, 6),
      child: Material(
        color: _card,
        borderRadius: BorderRadius.circular(16),
        child: InkWell(
          borderRadius: BorderRadius.circular(16),
          onTap: () => setState(() => on ? hidden.add(l.name) : hidden.remove(l.name)),
          child: Padding(
            padding: const EdgeInsets.fromLTRB(6, 8, 6, 8),
            child: Row(children: [
              if (drag)
                ReorderableDragStartListener(index: k, child: const Padding(padding: EdgeInsets.all(8), child: Icon(Icons.drag_indicator_rounded, color: Colors.white38)))
              else
                const SizedBox(width: 8),
              Opacity(
                opacity: on ? 1 : 0.4,
                child: Container(
                  width: 38,
                  height: 38,
                  padding: const EdgeInsets.all(5),
                  // dark, as the badges are the ones made for dark backgrounds: white ones vanished on the white plate
                  // (the owner, 2026-12-21)
                  decoration: BoxDecoration(color: const Color(0xFF2C2E35), borderRadius: BorderRadius.circular(10)),
                  child: _badge(l),
                ),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Text(l.name, maxLines: 1, overflow: TextOverflow.ellipsis, style: TextStyle(fontSize: 16, fontWeight: FontWeight.w600, color: on ? Colors.white : Colors.white38)),
                  Text(sportNames[l.sport] ?? l.sport, style: const TextStyle(fontSize: 12.5, color: Colors.white38)),
                ]),
              ),
              Switch(value: on, activeTrackColor: _lime, onChanged: (v) => setState(() => v ? hidden.remove(l.name) : hidden.add(l.name))),
              const SizedBox(width: 4),
            ]),
          ),
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final sports = <String>[];
    for (final l in order) {
      if (!sports.contains(l.sport)) sports.add(l.sport);
    }
    final words = q.trim().toLowerCase();
    final found = words.isEmpty ? order : order.where((l) => l.name.toLowerCase().contains(words) || (sportNames[l.sport] ?? l.sport).toLowerCase().contains(words)).toList();
    final onCount = order.where((l) => !hidden.contains(l.name)).length;
    final header = Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
      // the search, first
      Padding(
        padding: const EdgeInsets.fromLTRB(14, 6, 14, 4),
        child: TextField(
          controller: _find,
          onChanged: (v) => setState(() => q = v),
          autocorrect: false,
          decoration: InputDecoration(
            hintText: 'Find a league or a cup',
            prefixIcon: const Icon(Icons.search_rounded),
            suffixIcon: q.isEmpty
                ? null
                : IconButton(
                    icon: const Icon(Icons.close_rounded),
                    onPressed: () => setState(() {
                      q = '';
                      _find.clear();
                    })),
            filled: true,
            fillColor: _card,
            contentPadding: const EdgeInsets.symmetric(vertical: 12),
            border: OutlineInputBorder(borderRadius: BorderRadius.circular(16), borderSide: BorderSide.none),
          ),
        ),
      ),
      if (words.isEmpty) ...[
        _heading('Sports'),
        // rounded by a Material (this file has its own Clip, a highlight's)
        Padding(
          padding: const EdgeInsets.symmetric(horizontal: 14),
          child: Material(
          color: _card,
          borderRadius: BorderRadius.circular(22),
          clipBehavior: ui.Clip.antiAlias,
          child: Column(children: [
            // a newer look (the owner, 2026-12-13): each sport on its own coloured square, how many of its leagues
            // are on under its name
            for (var k = 0; k < sports.length; k++) ...[
              if (k > 0) const Divider(height: 1, thickness: 0.5, indent: 62, color: Colors.white12),
              Builder(builder: (_) {
                final all = order.where((l) => l.sport == sports[k]).toList();
                final n = all.where((l) => !hidden.contains(l.name)).length;
                // a sport one place up or down: its leagues move with it (the owner, 2026-12-21)
                void move(int by) {
                  final to = k + by;
                  if (to < 0 || to >= sports.length) return;
                  final now = [...sports];
                  now.insert(to, now.removeAt(k));
                  setState(() {
                    order = [for (final sp in now) ...order.where((l) => l.sport == sp)];
                    moved = true;
                  });
                }
                return MenuRow(
                  dim: n == 0,
                  lead: [MenuIcon(sportIcons[sports[k]] ?? Icons.sports_rounded, _sportTint[sports[k]] ?? Ink2.accent)],
                  title: sportNames[sports[k]] ?? sports[k],
                  sub: n == 0 ? 'Off' : '$n of ${all.length} leagues on',
                  trail: [
                    IconButton(visualDensity: VisualDensity.compact, onPressed: k == 0 ? null : () => move(-1), icon: const Icon(Icons.keyboard_arrow_up_rounded, color: Colors.white70)),
                    IconButton(visualDensity: VisualDensity.compact, onPressed: k == sports.length - 1 ? null : () => move(1), icon: const Icon(Icons.keyboard_arrow_down_rounded, color: Colors.white70)),
                    Switch(
                      value: n > 0,
                      activeTrackColor: _lime,
                      onChanged: (on) => setState(() {
                        for (final l in all) {
                          on ? hidden.remove(l.name) : hidden.add(l.name);
                        }
                      }),
                    ),
                  ],
                );
              }),
            ],
          ]),
        ),
        ),
        Padding(
          padding: const EdgeInsets.fromLTRB(20, 20, 20, 2),
          child: Row(crossAxisAlignment: CrossAxisAlignment.end, children: [
            const Expanded(child: Text('LEAGUES', style: TextStyle(color: Colors.white54, letterSpacing: 0.8, fontWeight: FontWeight.w600, fontSize: 12.5))),
            Text('$onCount of ${order.length} on', style: const TextStyle(color: Colors.white38, fontSize: 13)),
          ]),
        ),
        const Padding(
          padding: EdgeInsets.fromLTRB(20, 2, 20, 10),
          child: Text('Turned off, their games don\'t show and Sports loads quicker. Hold ⠿ and drag to change the order.',
              style: TextStyle(color: Colors.white38, fontSize: 12.5)),
        ),
      ] else
        Padding(
          padding: const EdgeInsets.fromLTRB(20, 12, 20, 8),
          child: Text(found.isEmpty ? 'No league or cup by that name.' : '${found.length} found', style: const TextStyle(color: Colors.white54)),
        ),
    ]);
    return ListenableBuilder(
      listenable: Sports.i,
      builder: (context, _) => Scaffold(
        backgroundColor: Ink2.page,
        appBar: AppBar(
          backgroundColor: Ink2.bar,
          title: const Text('Sports and leagues', style: TextStyle(fontWeight: FontWeight.w700)),
          actions: [TextButton(onPressed: () => setState(() => hidden.clear()), child: const Text('All on'))],
        ),
        body: words.isEmpty
            ? ReorderableListView.builder(
                padding: const EdgeInsets.only(bottom: 40),
                buildDefaultDragHandles: false,
                header: header,
                itemCount: order.length,
                onReorder: (from, to) => setState(() {
                  if (to > from) to--;
                  order.insert(to, order.removeAt(from));
                  moved = true;
                }),
                itemBuilder: (c, k) => _row(order[k], k, drag: true),
              )
            : ListView(padding: const EdgeInsets.only(bottom: 40), children: [
                header,
                for (var k = 0; k < found.length; k++) _row(found[k], k, drag: false),
              ]),
      ),
    );
  }
}

/// The teams followed, to let one go.
class TeamsPage extends StatelessWidget {
  const TeamsPage({super.key});
  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: Sports.i,
        builder: (context, _) => Scaffold(
          backgroundColor: Ink2.page,
          appBar: AppBar(backgroundColor: Ink2.bar, title: const Text('Your teams')),
          body: Sports.i.teams.isEmpty
              ? const Padding(
                  padding: EdgeInsets.all(24),
                  child: Text('None yet. In a game, tap ☆ beside a team to follow it: its games come first in Sports and on Home.',
                      style: TextStyle(color: Ink2.soft)),
                )
              : ListView(children: [
                  for (final e in Sports.i.teams.entries)
                    ListTile(
                      leading: TeamBadge(e.value[1], size: 34),
                      title: Text(e.value[0]),
                      trailing: IconButton(
                          icon: Icon(Icons.star_rounded, color: _lime), onPressed: () => Sports.i.follow(e.key, e.value[0], e.value[1], false)),
                    ),
                ]),
        ),
      );
}
