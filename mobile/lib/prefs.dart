import 'dart:convert';
import 'package:flutter/foundation.dart';
import 'package:shared_preferences/shared_preferences.dart';

/// The app's own switches (Settings): kept on the phone.
class AppPrefs extends ChangeNotifier {
  AppPrefs._();
  static final AppPrefs i = AppPrefs._();
  SharedPreferences? _p;

  /// The owner's own YouTube Data API key, for a finished game's highlights; '' for none.
  String youtubeKey = '';
  /// The owner's own MDBList key, for a film's ratings (TMDB, Rotten Tomatoes, Metacritic…); '' for none.
  String mdblistKey = '';
  /// Where downloads come from: 'any' debrid service's cache, or one ('rd', 'tb', 'ad', 'pm', 'dl').
  String debrid = 'any';
  /// Home's rows turned off (Settings → Home).
  Set<String> homeOff = {};
  bool liveScores = true, clock12 = true, adult = false, showMovies = true, guide = true;
  /// Continue watching: straight back into the film (true), or its page with Resume first (false, the default).
  bool resumeAtOnce = false;
  /// Movies and series from the IPTV list itself, as rows in Movies (owner, 2026-12-01).
  bool iptvMovies = false;
  /// Settings → Movies: add-ons off for Movies, to see it with the IPTV's own films only (the owner, 2026-12-23).
  bool moviesAddonsOff = false;
  /// Add-ons off: Lumen's own rows and spotlight, the IPTV playing them (on), or the IPTV's own library (off).
  bool moviesLumenRows = true;
  /// Movies' sagas: a round key at the top ('top'), a row of their own ('row'), or neither ('off') (the owner, 2027-01-01).
  String sagasAt = 'top';

  Future<void> setSagasAt(String v) async {
    sagasAt = v;
    notifyListeners();
    await (_p ?? await SharedPreferences.getInstance()).setString('sagas_at', v);
  }

  /// OpenSubtitles' free subtitles, built in, when no add-on gives subtitles (the owner, 2026-12-23).
  bool builtinSubs = true;
  /// The next episode plays by itself when one ends.
  bool autoNext = true;
  /// Settings → Live TV: the lists switched off, to see Lumen with add-ons only; kept and synced (the owner, 2026-12-21).
  bool listsOff = false;
  /// Settings → Sports: a game being played opens its first add-on at once instead of its page; and Back from it goes
  /// straight to where the game was pressed, not to its page (the owner, 2026-12-27).
  bool gameAddonAuto = false, gameBackSports = false;

  /// A phone's game page with no picture at the top: the score, the goals and the tabs (the owner, 2027-01-02). Null:
  /// not chosen, it goes with the Scores list.
  bool? gamePlain;

  /// Watch on a game's page opens the first add-on that has it; off: the best channel (the owner, 2027-01-02).
  bool watchAddon = true;

  /// After how many episodes started by themselves, nothing touched, it stops and asks "Are you still watching?"
  /// (someone asleep: the owner, 2026-12-07); 0 never. On by default, after one.
  int stillAfter = 2;
  /// The bottom bar's buttons in the owner's order, by tab number (0 Home, 1 Sports, 2 Live, 3 Movies, 5 Downloads);
  /// dragged in Settings → The app → Bottom bar, or with a long press on the bar (the owner, 2026-12-06).
  static const defaultTabOrder = [0, 1, 3, 2, 5];
  List<int> tabOrder = defaultTabOrder;

  Future<void> setTabOrder(List<int> order) async {
    tabOrder = [...order];
    await (_p ?? await SharedPreferences.getInstance()).setStringList('tab_order', [for (final i in tabOrder) '$i']);
    notifyListeners();
  }

  /// Home's rows in the owner's order (Settings → Home, dragged).
  /// To start: Continue watching, then Sports (always something: on now, else today's results), then the rest
  /// (the owner, 2026-12-21).
  List<String> homeOrder = const ['continue', 'sports_today', 'top_movies', 'mylist', 'games', 'top_series', 'countries', 'trending'];
  /// The film's sound and subtitles chosen by themselves when they're there ("Spanish"; '' as the file has it / off).
  String audioLang = '', subLang = '', audioLang2 = '', audioLang3 = '';

  Future<void> load() async {
    final p = _p = await SharedPreferences.getInstance();
    liveScores = p.getBool('live_scores') ?? true;
    clock12 = p.getBool('clock12') ?? true;
    adult = p.getBool('adult') ?? false;
    showMovies = p.getBool('show_movies') ?? true;
    guide = p.getBool('guide') ?? true;
    resumeAtOnce = p.getBool('resume_at_once') ?? false;
    iptvMovies = p.getBool('iptv_movies') ?? false;
    moviesAddonsOff = p.getBool('movies_addons_off') ?? false;
    moviesLumenRows = p.getBool('movies_lumen_rows') ?? true;
    sagasAt = p.getString('sagas_at') ?? 'top';
    builtinSubs = p.getBool('builtin_subs') ?? true;
    autoNext = p.getBool('auto_next') ?? true;
    listsOff = p.getBool('lists_off') ?? false;
    gameAddonAuto = p.getBool('game_addon_auto') ?? false;
    gameBackSports = p.getBool('game_back_sports') ?? false;
    gamePlain = p.getBool('game_plain');
    watchAddon = p.getBool('watch_addon') ?? true;
    stillAfter = p.getInt('still_after') ?? 2;
    audioLang = p.getString('audio_lang') ?? '';
    subLang = p.getString('sub_lang') ?? '';
    audioLang2 = p.getString('audio_lang2') ?? '';
    audioLang3 = p.getString('audio_lang3') ?? '';
    final to = [for (final x in p.getStringList('tab_order') ?? const <String>[]) int.tryParse(x) ?? -1].where(defaultTabOrder.contains).toList();
    tabOrder = [...to, ...defaultTabOrder.where((i) => !to.contains(i))];
    final ho = p.getStringList('home_order');
    if (ho != null) {
      final kept = [...ho.where((r) => homeRows.contains(r) || isAddedRow(r))];
      // "Sports today" (the owner, 2026-12-08) comes in under the games row, not at the bottom
      if (!kept.contains('sports_today')) {
        final at = kept.indexOf('games');
        kept.insert(at < 0 ? (kept.length < 2 ? kept.length : 2) : at + 1, 'sports_today');
      }
      homeOrder = [...kept, ...homeRows.where((r) => !kept.contains(r))];
    }
    youtubeKey = p.getString('youtube_key') ?? '';
    mdblistKey = p.getString('mdblist_key') ?? '';
    tmdbKey = p.getString('tmdb_key') ?? '';
    debrid = p.getString('debrid') ?? 'any';
    homeOff = (p.getStringList('home_off') ?? []).toSet();
    homeLook = p.getString('home_look') ?? 'hub';
    boardLook = p.getString('board_look') ?? 'hub';
    liveGrid = p.getBool('live_grid') ?? true;
    liveCountries = p.getString('live_countries') ?? 'tiles';
    // the new Home shown once on its arrival; the owner's own choice after that is kept
    if (p.getBool('home_hub_shown') != true) {
      homeLook = 'hub';
      await p.setString('home_look', 'hub');
      await p.setBool('home_hub_shown', true);
    }
    // the Cine look shown once on its arrival (the owner chose it, 2026-12-18); his own choice after that is kept
    if (p.getBool('home_cine_shown') != true) {
      homeLook = 'cine';
      await p.setString('home_look', 'cine');
      await p.setBool('home_cine_shown', true);
    }
    // Sports first as Home starts (the owner, 2026-12-23: the games on now at the top, live sports, then films), and
    // the bar always Home, Sports, Movies, Live TV, Downloads, Settings; once, then his own choice is kept
    if (p.getBool('home_sports_default2') != true) {
      homeLook = 'hub';
      await p.setString('home_look', 'hub');
      tabOrder = [...defaultTabOrder];
      await p.setStringList('tab_order', [for (final i in tabOrder) '$i']);
      // Live Sports Now under the spotlight, on (the owner, 2026-12-23: it didn't show), then films and the rest
      homeOff.remove('sports_today');
      await p.setStringList('home_off', homeOff.toList());
      homeOrder = ['sports_today', ...homeOrder.where((r) => r != 'sports_today')];
      await p.setStringList('home_order', homeOrder);
      await p.setBool('home_sports_default2', true);
    }
    // "Your teams" and "Live now" on their own (2026-12-01): off at first, the mixed row stays as it was
    if (p.getBool('home_rows_split') != true) {
      homeOff.addAll(['teams', 'live']);
      await p.setStringList('home_off', homeOff.toList());
      await p.setBool('home_rows_split', true);
    }
    // the first start (3.55, 3.56) turned "Your Teams" back on after he had taken it off: off again, once
    if (p.getString('setup_home') != null && p.getBool('home_teams_back_off') != true) {
      homeOff.add('games');
      await p.setStringList('home_off', homeOff.toList());
      await p.setBool('home_teams_back_off', true);
    }
    try {
      homeNames = Map<String, String>.from(jsonDecode(p.getString('home_row_names') ?? '{}') as Map);
    } catch (_) {}
    try {
      rowShapes = Map<String, String>.from(jsonDecode(p.getString('row_shapes') ?? '{}') as Map);
    } catch (_) {}
    noResume = (p.getStringList('no_resume_addons') ?? []).toSet();
  }

  Future<void> setHome(String row, bool on) async {
    on ? homeOff.remove(row) : homeOff.add(row);
    await (_p ?? await SharedPreferences.getInstance()).setStringList('home_off', homeOff.toList());
    notifyListeners();
  }

  /// Home's look (the owner, 2026-12-08): 'hub', his picture (greeting, your team's game large, shortcuts, live
  /// games, popular movies), or 'classic', the rows in his order. Both kept, chosen in Settings → Home.
  String homeLook = 'hub';

  /// Sports' look, kept here too: with 'featured' every scoreboard in the app, the game's page, the games under it
  /// and Home's, takes its dark cards with each side's colour strip (the owner, 2026-12-08).
  String boardLook = 'hub';
  bool get rowLook => boardLook == 'featured';

  bool liveGrid = true;
  /// How Live TV shows its countries: 'tiles', 'chips' or 'circles' (the owner's pictures, 2026-12-13).
  String liveCountries = 'tiles';
  void setLiveCountries(String v) {
    liveCountries = v;
    _p?.setString('live_countries', v);
    notifyListeners();
  }

  void setLiveGrid(bool v) {
    liveGrid = v;
    _p?.setBool('live_grid', v);
    notifyListeners();
  }

  void setBoardLook(String v) {
    boardLook = v;
    _p?.setString('board_look', v);
    notifyListeners();
  }

  Future<void> setHomeLook(String v) async {
    homeLook = v;
    await (_p ?? await SharedPreferences.getInstance()).setString('home_look', v);
    notifyListeners();
  }

  // Browse by Country and Trending Movies: rows to move and turn off too (the owner, 2026-12-13)
  static const homeRows = ['continue', 'mylist', 'games', 'teams', 'live', 'sports_today', 'top_movies', 'top_series', 'countries', 'trending'];

  /// Home rows given another name by the owner (Settings → Home → the pencil).
  Map<String, String> homeNames = {};

  Future<void> setHomeName(String k, String? v) async {
    v == null ? homeNames.remove(k) : homeNames[k] = v;
    await (_p ?? await SharedPreferences.getInstance()).setString('home_row_names', jsonEncode(homeNames));
    notifyListeners();
  }

  /// Add-ons (by address) whose things don't go to Continue watching (the owner, 2026-12-03: live sports).
  Set<String> noResume = {};

  Future<void> setNoResume(String addonUrl, bool off) async {
    off ? noResume.add(addonUrl) : noResume.remove(addonUrl);
    await (_p ?? await SharedPreferences.getInstance()).setStringList('no_resume_addons', noResume.toList());
    notifyListeners();
  }

  /// A row's cards chosen by hand (the owner, 2026-12-03): 'wide' or 'poster'; not set: as its add-on says
  /// (a catalog of live events or channels asks for wide pictures, as Nuvio shows them).
  Map<String, String> rowShapes = {};

  Future<void> setRowShape(String k, String? v) async {
    v == null ? rowShapes.remove(k) : rowShapes[k] = v;
    await (_p ?? await SharedPreferences.getInstance()).setString('row_shapes', jsonEncode(rowShapes));
    notifyListeners();
  }

  /// A row brought over from Movies: a collection ("col:…") or an add-on's catalog ("cat:url|type|id").
  static bool isAddedRow(String r) => r.startsWith('col:') || r.startsWith('cat:');

  Future<void> addHomeRow(String k) async {
    if (homeOrder.contains(k)) return;
    await setHomeOrder([...homeOrder, k]);
  }

  Future<void> removeHomeRow(String k) => setHomeOrder(homeOrder.where((r) => r != k).toList());

  Future<void> setHomeOrder(List<String> o) async {
    homeOrder = o;
    await (_p ?? await SharedPreferences.getInstance()).setStringList('home_order', o);
    notifyListeners();
  }

  Future<void> setLang(String key, String v) async {
    if (key == 'audio_lang') {
      audioLang = v;
    } else if (key == 'audio_lang2') {
      audioLang2 = v;
    } else if (key == 'audio_lang3') {
      audioLang3 = v;
    } else {
      subLang = v;
    }
    await (_p ?? await SharedPreferences.getInstance()).setString(key, v);
    notifyListeners();
  }

  Future<void> setDebrid(String d) async {
    debrid = d;
    await (_p ?? await SharedPreferences.getInstance()).setString('debrid', d);
    notifyListeners();
  }

  /// The owner's own TMDB key, for collections built on TMDB (Nuvio's "TMDB Discover" folders).
  String tmdbKey = '';
  Future<void> setTmdbKey(String k) async {
    tmdbKey = k.trim();
    await (_p ?? await SharedPreferences.getInstance()).setString('tmdb_key', tmdbKey);
    notifyListeners();
  }

  Future<void> setMdblistKey(String k) async {
    mdblistKey = k.trim();
    await (_p ?? await SharedPreferences.getInstance()).setString('mdblist_key', mdblistKey);
    notifyListeners();
  }

  Future<void> setYoutubeKey(String k) async {
    youtubeKey = k.trim();
    await (_p ?? await SharedPreferences.getInstance()).setString('youtube_key', youtubeKey);
    notifyListeners();
  }

  /// Everything shown again (a sync brought new values).
  void touch() => notifyListeners();

  Future<void> set(String key, bool v) async {
    switch (key) {
      case 'live_scores':
        liveScores = v;
      case 'clock12':
        clock12 = v;
      case 'adult':
        adult = v;
      case 'show_movies':
        showMovies = v;
      case 'guide':
        guide = v;
      case 'resume_at_once':
        resumeAtOnce = v;
      case 'iptv_movies':
        iptvMovies = v;
      case 'movies_addons_off':
        moviesAddonsOff = v;
      case 'movies_lumen_rows':
        moviesLumenRows = v;
      case 'builtin_subs':
        builtinSubs = v;
      case 'auto_next':
        autoNext = v;
      case 'lists_off':
        listsOff = v;
      case 'game_addon_auto':
        gameAddonAuto = v;
      case 'game_back_sports':
        gameBackSports = v;
      case 'game_plain':
        gamePlain = v;
      case 'watch_addon':
        watchAddon = v;
    }
    await (_p ?? await SharedPreferences.getInstance()).setBool(key, v);
    notifyListeners();
  }
  Future<void> setStill(int n) async {
    stillAfter = n;
    await (_p ?? await SharedPreferences.getInstance()).setInt('still_after', n);
    notifyListeners();
  }

}

/// "9:00 PM", or "21:00" with the 24-hour clock.
String timeOf(int ms) {
  final d = DateTime.fromMillisecondsSinceEpoch(ms);
  final m = '${d.minute}'.padLeft(2, '0');
  if (!AppPrefs.i.clock12) return '${'${d.hour}'.padLeft(2, '0')}:$m';
  final h = d.hour % 12 == 0 ? 12 : d.hour % 12;
  return '$h:$m ${d.hour < 12 ? 'AM' : 'PM'}';
}

const debridNames = {'any': 'any debrid service', 'rd': 'Real-Debrid', 'tb': 'TorBox', 'ad': 'AllDebrid', 'pm': 'Premiumize', 'dl': 'Debrid-Link'};
