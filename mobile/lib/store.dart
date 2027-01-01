import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:http/http.dart' as http;
import 'package:shared_preferences/shared_preferences.dart';

import 'addons.dart';
import 'profiles.dart';

/// What the app keeps on the phone: its add-ons and Continue watching.
class Store extends ChangeNotifier {
  Store._();
  static final Store i = Store._();

  late SharedPreferences _p;
  /// Every add-on, in the owner's order; [addons] the ones on (Add-ons: a switch each).
  List<Addon> every = [];
  Set<String> off = {};
  List<Addon> get addons => every.where((a) => !off.contains(a.url)).toList();
  /** The Live TV lists, logins and all: in the Keychain, never in the plain settings. */
  List<Map<String, dynamic>> lists = [];
  static const _keys = FlutterSecureStorage();
  final Map<String, Progress> progress = {};
  /// My list: titles kept to watch later, newest first (as the add-on gave them).
  List<Map<String, dynamic>> library = [];

  Future<void> load() async {
    _p = await SharedPreferences.getInstance();
    final urls = _p.getStringList('addons') ?? [cinemeta];
    // each kept by its address at once, read below as it answers: everything waited on the slowest add-on before
    // (the owner's phone, 2026-12-07: nothing in Home, Live TV or Movies while they took their time)
    await AddonsKept.start();
    AddonsKept.only(urls);
    every = [for (final u in urls) AddonsKept.of(u) ?? Addon.quiet(u)];
    off = (_p.getStringList('addons_off') ?? []).toSet();
    try {
      final raw = await _keys.read(key: 'lists');
      if (raw != null) lists = (jsonDecode(raw) as List).map((e) => Map<String, dynamic>.from(e as Map)).toList();
    } catch (_) {}
    library = [];
    for (final s in _p.getStringList('library') ?? <String>[]) {
      try {
        library.add(Map<String, dynamic>.from(jsonDecode(s) as Map));
      } catch (_) {}
    }
    progress.clear(); // as kept now: one taken off on another device is gone here too
    for (final s in _p.getStringList('progress') ?? <String>[]) {
      try {
        final pr = Progress.fromJson(jsonDecode(s) as Map<String, dynamic>);
        progress[pr.metaId] = pr;
      } catch (_) {}
    }
    notifyListeners();
    // one that doesn't answer now stays (it went missing at the next start, and the sync took it off
    // everywhere); it's asked once more, then kept by its address till it answers. Read again each time Lumen
    // opens; with every one kept from last time, not waited on.
    final again = Future.wait(urls.map((u) async {
      final a = await readAddon(u) ?? await readAddon(u);
      if (a == null) return;
      final k = every.indexWhere((x) => x.url == u);
      if (k < 0) return;
      every[k] = a;
      notifyListeners();
    }));
    // a quiet one waits a moment at most: one add-on that never answers kept the screen black for four seconds at
    // every start (the owner, 2026-12-14); the rest of it fills in when it answers
    if (every.any((a) => a.quietNow)) {
      try {
        await again.timeout(const Duration(milliseconds: 600));
      } catch (_) {}
    }
  }

  /// The add-ons that didn't answer (opened with no internet) read again: with them, sources come again without
  /// closing the app (the owner, 2026-12-05).
  Future<void> readQuietAgain() async {
    var any = false;
    for (var k = 0; k < every.length; k++) {
      if (!every[k].quietNow) continue;
      final a = await readAddon(every[k].url);
      if (a != null && k < every.length) {
        every[k] = a;
        any = true;
      }
    }
    if (any) notifyListeners();
  }

  Future<String?> addAddon(String url) async {
    final a = await readAddon(url);
    if (a == null) return 'That address didn\'t answer as an add-on.';
    if (every.any((x) => x.url == a.url)) return 'It\'s here already.';
    every.add(a);
    await _p.setStringList('addons', every.map((x) => x.url).toList());
    notifyListeners();
    return null;
  }

  /**
   * Everything from Lumen on the TV, on the same Wi-Fi: "192.168.50.136:8686/abc123" as the TV shows
   * it (Settings → To your phone or iPad). Null when it came, else why not.
   */
  Future<String?> bringFromTv(String typed) async {
    var t = typed.trim().replaceFirst(RegExp(r'^https?://'), '').replaceAll(RegExp(r'/+$'), '');
    if (!RegExp(r'^[0-9.]+:\d+/[a-z0-9]{6}$').hasMatch(t)) return 'Type it as the TV shows it, like 192.168.1.20:8686/abc123.';
    Map<String, dynamic> j;
    try {
      final r = await http.get(Uri.parse('http://$t/phone.json')).timeout(const Duration(seconds: 15));
      if (r.statusCode == 404) return 'The TV didn\'t know that code. Open the page on the TV again and type the new one.';
      if (r.statusCode != 200) return 'The TV answered, but not with your setup.';
      j = Map<String, dynamic>.from(jsonDecode(utf8.decode(r.bodyBytes)) as Map);
    } catch (_) {
      return 'Couldn\'t reach the TV. Is the phone on the same Wi-Fi, and the page open on the TV?';
    }
    if (j['lumen'] != 1) return 'The TV answered, but not with your setup.';
    // the lists: replaced by the TV's (it's the one they're kept on)
    lists = ((j['lists'] ?? []) as List).map((e) => Map<String, dynamic>.from(e as Map)).toList();
    await _keys.write(key: 'lists', value: jsonEncode(lists));
    // the add-ons: the TV's added to these
    for (final u in ((j['addons'] ?? []) as List).map((e) => '$e')) {
      if (every.any((a) => a.url == u)) continue;
      final a = await readAddon(u);
      if (a != null) every.add(a);
    }
    await _p.setStringList('addons', every.map((x) => x.url).toList());
    // Continue watching: the later of the two for each title
    for (final e in (j['progress'] ?? []) as List) {
      final m = Map<String, dynamic>.from(e as Map);
      final pr = Progress.fromJson(m);
      final had = progress[pr.metaId];
      if (had == null || had.at < pr.at) progress[pr.metaId] = pr;
    }
    await _p.setStringList('progress', progress.values.map((x) => jsonEncode(x.toJson())).toList());
    // Sports: the channels put first in each competition, and the ones taken off, as on the TV
    final sp = j['sports'];
    if (sp is Map) {
      final orders = sp['orders'];
      if (orders is Map) {
        for (final e in orders.entries) {
          final mine = _p.getStringList('sports_order:${e.key}') ?? <String>[];
          final tv = (e.value as List).map((v) => '$v').toList();
          await _p.setStringList('sports_order:${e.key}', [...tv, ...mine.where((k) => !tv.contains(k))]);
        }
      }
      // the TV's pinned channels: its list is the one kept, so it replaces the phone's
      final pins = sp['pins'];
      if (pins is List) {
        final out = <String>[];
        for (final x in pins) {
          if (x is! Map) continue;
          for (final t in (x['tags'] ?? []) as List) {
            for (final k in [x['n'], x['k']]) {
              if (k != null && '$k'.isNotEmpty) out.add('$k\t$t');
            }
          }
        }
        await _p.setStringList('sports_pins', out);
      }
      final off = sp['blocked'];
      if (off is List) {
        final had = (_p.getStringList('sports_blocked') ?? <String>[]).toSet()..addAll(off.map((v) => '$v'));
        await _p.setStringList('sports_blocked', had.toList());
      }
    }
    notifyListeners();
    return null;
  }

  Future<void> removeAddon(Addon a) async {
    every.removeWhere((x) => x.url == a.url);
    off.remove(a.url);
    await _p.setStringList('addons', every.map((x) => x.url).toList());
    await _p.setStringList('addons_off', off.toList());
    notifyListeners();
  }

  /// On or off: an add-on off gives no rows, details or sources, and stays to turn on again.
  Future<void> setAddonOn(Addon a, bool on) async {
    on ? off.remove(a.url) : off.add(a.url);
    await _p.setStringList('addons_off', off.toList());
    notifyListeners();
  }

  /// Up or down one place (the first ones are asked first).
  Future<void> moveAddon(Addon a, int by) async {
    final i = every.indexWhere((x) => x.url == a.url);
    final j = i + by;
    if (i < 0 || j < 0 || j >= every.length) return;
    every.insert(j, every.removeAt(i));
    await _p.setStringList('addons', every.map((x) => x.url).toList());
    notifyListeners();
  }

  /// Read again from its address (a new version, a new setting).
  Future<bool> refreshAddon(Addon a) async {
    final n = await readAddon(a.url);
    if (n == null) return false;
    final i = every.indexWhere((x) => x.url == a.url);
    if (i >= 0) every[i] = n;
    notifyListeners();
    return true;
  }

  /// Continue watching (the few taken off here before syncing removals stay off till watched again).
  List<Progress> get going {
    final off = <String, int>{};
    for (final x in _p.getStringList('cw_hidden') ?? <String>[]) {
      final i = x.lastIndexOf('|');
      if (i > 0) off[x.substring(0, i)] = int.tryParse(x.substring(i + 1)) ?? 0;
    }
    // another profile than the first: only what was watched on it, so a new profile starts with none (the
    // owner, 2026-12-21); everything else (add-ons, lists, settings) is the same for every profile
    final mine = Profiles.i.at > 0 ? (_p.getStringList('cw_profile:${Profiles.i.me['name']}') ?? const <String>[]).toSet() : null;
    final l = progress.values.where((p) => !p.gone && !(off.containsKey(p.metaId) && p.at <= off[p.metaId]!) && (mine == null || mine.contains(p.metaId))).toList()..sort((a, b) => b.at.compareTo(a.at));
    return l;
  }

  /// Told of every save (Jellyfin sends how far you got back to its server).
  static void Function(Progress)? onSave;

  Future<void> save(Progress p) async {
    // the source named before stays, till another plays
    final had = progress[p.metaId];
    if (p.src.isEmpty && had != null && had.src.isNotEmpty) {
      p = Progress(metaId: p.metaId, type: p.type, videoId: p.videoId, name: p.name, poster: p.poster, what: p.what, posMs: p.posMs, durMs: p.durMs, at: p.at, src: had.src);
    }
    progress[p.metaId] = p;
    if (Profiles.i.at > 0) {
      final k = 'cw_profile:${Profiles.i.me['name']}';
      final had = _p.getStringList(k) ?? <String>[];
      if (!had.contains(p.metaId)) await _p.setStringList(k, [...had, p.metaId]);
    }
    onSave?.call(p);
    await _p.setStringList('progress', progress.values.map((x) => jsonEncode(x.toJson())).toList());
    notifyListeners();
  }

  /// The Live TV lists changed here (added, taken off): kept in the Keychain, the old ones one step back.
  Future<void> setLists(List<Map<String, dynamic>> l) async {
    final was = await _keys.read(key: 'lists');
    if (was != null) await _keys.write(key: 'lists_before', value: was);
    lists = l;
    await _keys.write(key: 'lists', value: jsonEncode(lists));
    notifyListeners();
  }

  /// The lists as they were before the last change (a sync that took them, a removal).
  Future<bool> listsBack() async {
    final was = await _keys.read(key: 'lists_before');
    if (was == null) return false;
    final l = (jsonDecode(was) as List).map((e) => Map<String, dynamic>.from(e as Map)).toList();
    if (l.isEmpty) return false;
    await setLists(l);
    return true;
  }

  bool kept(String id) => library.any((m) => '${m['id']}' == id);

  /// Into My list, or out of it.
  /// What was watched changed elsewhere (a saga's title marked by hand): told to whoever listens, the account too.
  void touched() => notifyListeners();

  Future<void> keep(Map<String, dynamic> raw, bool on) async {
    library.removeWhere((m) => '${m['id']}' == '${raw['id']}');
    if (on) {
      // the little a row needs, not the whole page
      library.insert(0, {for (final k in ['id', 'type', 'name', 'poster', 'background', 'logo', 'releaseInfo', 'imdbRating', 'genres']) if (raw[k] != null) k: raw[k]});
    }
    await _p.setStringList('library', library.map(jsonEncode).toList());
    notifyListeners();
  }

  /// Off Continue watching, on every device at their next sync (owner, 2026-11-29).
  Future<void> forget(String metaId) async {
    progress.remove(metaId);
    await _p.setStringList('progress', progress.values.map((x) => jsonEncode(x.toJson())).toList());
    notifyListeners();
  }

  /// A list changed in place (edited): the same place, the new details.
  Future<void> editList(int k, Map<String, dynamic> l) async {
    final all = [...lists];
    if (k < 0 || k >= all.length) return;
    all[k] = l;
    await setLists(all);
  }
}

/// Where a title was left: the film, or which episode of a series.
class Progress {
  final String metaId, type, videoId, name, poster, what;
  /// The source it played from, by name only, carried to the other devices (the owner, 2026-12-24): its add-on, its
  /// release ("b:" binge group or "t:" pack name) and its group ("qxr"), a line each; never its link.
  final String src;
  final int posMs, durMs, at;
  Progress({required this.metaId, required this.type, required this.videoId, required this.name, this.poster = '', this.what = '', this.posMs = 0, this.durMs = 0, int? at, this.src = ''})
      : at = at ?? DateTime.now().millisecondsSinceEpoch;

  bool get finished => durMs > 0 && posMs > durMs * 0.92;

  /// Done, and off Continue watching: a film. A series stays, its page offering the next episode: one finished with
  /// no next episode known yet (left in the credits) had gone from the row (the owner, 2026-12-07: Friends, Boy
  /// Meets World).
  bool get gone => finished && type != 'series' && type != 'anime';
  double get done => durMs > 0 ? (posMs / durMs).clamp(0, 1).toDouble() : 0;

  String get left {
    if (durMs <= 0 || finished) return 'Up next';
    final m = ((durMs - posMs) / 60000).round();
    return m >= 60 ? '${m ~/ 60}h ${m % 60}m left' : '${m}m left';
  }


  Map<String, dynamic> toJson() => {'meta': metaId, 'type': type, 'video': videoId, 'name': name, 'poster': poster, 'what': what, 'pos': posMs, 'dur': durMs, 'at': at, if (src.isNotEmpty) 'src': src};

  factory Progress.fromJson(Map<String, dynamic> j) => Progress(
      metaId: '${j['meta']}', type: '${j['type']}', videoId: '${j['video']}', name: '${j['name']}', poster: '${j['poster'] ?? ''}', what: '${j['what'] ?? ''}',
      posMs: (j['pos'] as num?)?.toInt() ?? 0, durMs: (j['dur'] as num?)?.toInt() ?? 0, at: (j['at'] as num?)?.toInt(), src: '${j['src'] ?? ''}');
}
