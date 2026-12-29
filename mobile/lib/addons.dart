import 'dart:async';
import 'dart:io';
import 'dart:convert';
import 'dart:typed_data';

import 'prefs.dart';
import 'package:flutter/foundation.dart' show compute, visibleForTesting;

import 'package:http/http.dart' as http;
import 'package:path_provider/path_provider.dart';
import 'package:shared_preferences/shared_preferences.dart';

/// Stremio-style add-ons: catalogs, a title's details and its sources, as Lumen on the TV reads them.
const String cinemeta = 'https://v3-cinemeta.strem.io/manifest.json';

/// The first that matches, or null.
T? firstOr<T>(Iterable<T> l, bool Function(T) test) {
  for (final x in l) {
    if (test(x)) return x;
  }
  return null;
}

class Catalog {
  final String type, id, name;
  /// The genres it can be narrowed to (its "genre" extra), if any.
  final List<String> genres;
  /// The genre it must be asked with (its first), when it can't be asked without one.
  final String mustGenre;
  Catalog(this.type, this.id, this.name, [this.genres = const [], this.mustGenre = '']);
}

class Addon {
  final String url, name;
  /// Its manifest's own id ("aio-metadata"), which Nuvio's collections name it by.
  final String ident;
  final List<Catalog> catalogs;
  final List<String> resources, types;
  /// From its manifest: its version, picture, what it says of itself, and whether it has a settings page.
  final String version, logo, description;
  final bool configurable;
  /// The ids each resource answers for ("tt", "jellyfin:", "trakt:"…), as its manifest says; none: every id.
  final Map<String, List<String>> prefixes;
  Addon(this.url, this.name, this.catalogs, this.resources, this.types,
      {this.version = '', this.logo = '', this.description = '', this.configurable = false, this.prefixes = const {}, this.ident = ''});

  /// Whether it says it knows this id for that resource (a Jellyfin or Trakt add-on's own ids, IMDb's "tt…").
  bool knows(String resource, String id) {
    final l = prefixes[resource];
    return l == null || l.isEmpty || l.any(id.startsWith);
  }

  /// It named this id's kind itself, so it's asked first.
  bool claims(String resource, String id) => (prefixes[resource] ?? const []).any((p) => id.startsWith(p));

  /// Kept by its address while it doesn't answer: no rows, no sources, till "Read again" or the next start.
  bool get quietNow => resources.isEmpty && catalogs.isEmpty && name == url;
  factory Addon.quiet(String url) => Addon(url, url, const [], const [], const []);

  /// Its own settings page ("…/configure"), when it has one.
  String get configure => '$base/configure';

  String get base => url.replaceAll(RegExp(r'/manifest\.json$'), '');

  /// One of its addresses ("/catalog/movie/top.json"), the link's own ?… kept (some personal add-ons carry
  /// their key there, after manifest.json).
  String at(String rest) {
    final u = Uri.tryParse(url);
    if (u == null || u.query.isEmpty) return '$base$rest';
    final path = u.path.replaceAll(RegExp(r'/manifest\.json$'), '');
    return '${u.scheme}://${u.authority}$path$rest?${u.query}';
  }

  bool serves(String resource, String type) => resources.contains(resource) && (types.isEmpty || types.contains(type));

  Map<String, dynamic> toJson() => {'url': url, 'name': name};
}

class Preview {
  final String id, type, name, poster, background, logo, description, year, rating, runtime;
  final List<String> genres;
  final Map<String, dynamic> raw;
  Preview(this.raw)
      : id = '${raw['id'] ?? ''}',
        type = '${raw['type'] ?? 'movie'}',
        name = '${raw['name'] ?? ''}',
        poster = '${raw['poster'] ?? ''}',
        background = '${raw['background'] ?? ''}',
        logo = '${raw['logo'] ?? ''}',
        description = '${raw['description'] ?? ''}',
        year = '${raw['releaseInfo'] ?? raw['year'] ?? ''}',
        rating = '${raw['imdbRating'] ?? ''}',
        runtime = '${raw['runtime'] ?? ''}',
        genres = ((raw['genres'] ?? raw['genre'] ?? []) as List).map((e) => '$e').toList();

  /// The largest picture there is for it: its own background, else Metahub's for an IMDb id.
  String get backdrop {
    if (background.isNotEmpty) return background;
    if (id.startsWith('tt')) return 'https://images.metahub.space/background/large/$id/img';
    return poster;
  }

  /// An add-on's live event, whatever type it gives it (a live football game sent as a "movie").
  bool get looksLive =>
      RegExp(r'\blive\b', caseSensitive: false).hasMatch(year) ||
      RegExp(r'\blive now\b|\bon now\b', caseSensitive: false).hasMatch(description) ||
      genres.any((g) => g.toLowerCase() == 'live');

  String? get trailer {
    for (final t in (raw['trailerStreams'] ?? []) as List) {
      final y = '${t['ytId'] ?? ''}';
      if (y.isNotEmpty) return y;
    }
    for (final t in (raw['trailers'] ?? []) as List) {
      final y = '${t['source'] ?? ''}';
      if (y.isNotEmpty) return y;
    }
    return null;
  }
}

class Episode {
  final String id, title, thumbnail, overview, released;
  final int season, episode;
  Episode(Map<String, dynamic> o)
      : id = '${o['id'] ?? ''}',
        title = '${o['title'] ?? o['name'] ?? ''}',
        thumbnail = '${o['thumbnail'] ?? ''}',
        overview = '${o['overview'] ?? o['description'] ?? ''}',
        released = '${o['released'] ?? o['firstAired'] ?? ''}',
        season = (o['season'] as num?)?.toInt() ?? 0,
        episode = (o['episode'] as num?)?.toInt() ?? (o['number'] as num?)?.toInt() ?? 0;
}

class Meta extends Preview {
  final List<Episode> episodes;
  Meta(Map<String, dynamic> raw)
      : episodes = ((raw['videos'] ?? []) as List).map((v) => Episode(Map<String, dynamic>.from(v as Map))).toList(),
        super(raw);

  List<int> get seasons {
    final s = episodes.map((e) => e.season).toSet().toList()..sort();
    // the specials (season 0) last, as the TV shows them
    if (s.remove(0)) s.add(0);
    return s;
  }
}

class Source {
  final String addon, name, title, url, filename;
  final Map<String, String> headers;
  /// The file's own size as the add-on gives it (a season pack's episode, not the pack), 0 when not said.
  final int bytes;
  /// The add-on's group for one release across episodes (a season pack), '' when not said.
  final String binge;
  Source(this.addon, Map<String, dynamic> o)
      : name = '${o['name'] ?? ''}',
        binge = '${(o['behaviorHints'] ?? const {})['bingeGroup'] ?? ''}',
        bytes = (((o['behaviorHints'] ?? const {})['videoSize']) is num) ? (((o['behaviorHints'] as Map)['videoSize']) as num).toInt() : 0,
        title = '${o['title'] ?? o['description'] ?? ''}',
        url = '${o['url'] ?? ''}',
        filename = '${(o['behaviorHints'] ?? const {})['filename'] ?? ''}',
        headers = _headers(o);

  static Map<String, String> _headers(Map<String, dynamic> o) {
    final h = ((o['behaviorHints'] ?? const {})['proxyHeaders'] ?? const {})['request'];
    if (h is Map) return h.map((k, v) => MapEntry('$k', '$v'));
    return {};
  }

  String get text => '$name $title $filename';

  /// Can't play: locked (🔒, "Premium") or an add-on's note dressed as a source ("Tip: use an external
  /// player"): never chosen by itself, always last (the owner, 2026-12-05).
  bool get unplayable =>
      url.isEmpty ||
      text.contains('🔒') ||
      RegExp(r'\bpremium\b|\bupgrade\b|vip only|members only|^\s*tip\b|\btip:|external player|disable this tip', caseSensitive: false).hasMatch(text.trim());

  /// 2160, 1080, 720, 480 or 0 when it doesn't say.
  int get quality {
    final t = text.toLowerCase();
    if (RegExp(r'2160|\b4k\b|uhd').hasMatch(t)) return 2160;
    if (RegExp(r'1440|\b2k\b|qhd').hasMatch(t)) return 1440;
    if (t.contains('1080')) return 1080;
    if (t.contains('720')) return 720;
    if (t.contains('480')) return 480;
    return 0;
  }

  /// Says it's ready at once on a debrid service ("[TB ⚡]", "[RD+]", "Cached").
  bool get markedReady => RegExp(r'\+\]|\+ |⚡|CACHED|INSTANT').hasMatch(text.toUpperCase()) && !RegExp(r'UNCACHED|NOT CACHED').hasMatch(text.toUpperCase());

  /// Can be downloaded now: a web address that doesn't say it still has to be fetched ("[RD download]", "⏳"),
  /// and, when [service] is set ('rd', 'tb'…), not one that names another service. Many add-ons give a
  /// debrid link with no mark at all; those count (owner, 2026-11-30: none were found before).
  bool cachedOn(String service) {
    if (!url.startsWith('http')) return false;
    final t = text.toUpperCase();
    if (RegExp(r'DOWNLOAD|UNCACHED|⏳|NOT CACHED|⬇').hasMatch(t)) return false;
    const tags = {
      'rd': r'\bRD\b|REAL-?DEBRID',
      'tb': r'\bTB\b|TORBOX',
      'ad': r'\bAD\b|ALL-?DEBRID',
      'pm': r'\bPM\b|PREMIUMIZE',
      'dl': r'\bDL\b|DEBRID-?LINK',
    };
    final named = {for (final e in tags.entries) if (RegExp(e.value).hasMatch(t)) e.key};
    if (service.isNotEmpty && named.isNotEmpty && !named.contains(service)) return false;
    return true;
  }

  String get qualityLabel => quality == 2160 ? '4K' : quality == 1440 ? '2K' : quality == 0 ? '' : '${quality}p';

  /// The release this source belongs to, the same for every episode of a season pack: the add-on's binge
  /// group, else the torrent's name (its first line), when that line isn't one episode's own.
  String get pack {
    if (binge.isNotEmpty) return '$addon|b:$binge';
    final first = title.split('\n').first.trim();
    if (first.isEmpty || filename.isEmpty || first == filename) return '';
    if (RegExp(r'\bS\d{1,2}E\d{1,3}\b', caseSensitive: false).hasMatch(first)) return '';
    return '$addon|t:$first';
  }

  /// Its size in GB when the add-on says it, else 0.
  /// The smallest size named: "183 MB / 29 GB" is the episode, then its whole season's pack (owner, 2026-12-01).
  RegExpMatch? get _least {
    RegExpMatch? best;
    var least = -1.0;
    for (final m in RegExp(r'(\d+(?:[.,]\d+)?)\s*(GB|MB|TB)\b', caseSensitive: false).allMatches(text)) {
      final v = double.tryParse(m.group(1)!.replaceAll(',', '.')) ?? 0;
      final unit = m.group(2)!.toUpperCase();
      final g = unit == 'MB' ? v / 1024 : unit == 'TB' ? v * 1024 : v;
      if (g > 0 && (least < 0 || g < least)) {
        least = g;
        best = m;
      }
    }
    return best;
  }

  double get gb {
    if (bytes > 0) return bytes / 1073741824;
    final m = _least;
    if (m == null) return 0;
    final v = double.tryParse(m.group(1)!.replaceAll(',', '.')) ?? 0;
    final unit = m.group(2)!.toUpperCase();
    return unit == 'MB' ? v / 1024 : unit == 'TB' ? v * 1024 : v;
  }

  /// "18.2 GB" when the add-on says it.
  String get size {
    if (bytes > 0) return bytes >= 1073741824 ? '${(bytes / 1073741824).toStringAsFixed(2)} GB' : '${(bytes / 1048576).round()} MB';
    final m = _least;
    return m == null ? '' : '${m.group(1)} ${m.group(2)!.toUpperCase()}';
  }
}

final _client = http.Client();

/// Said to the add-ons: some (behind Cloudflare and the like) turn away an app that names no one.
const _agent = {'User-Agent': 'Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) LumenMobile', 'Accept': 'application/json'};

/// Four asks at a time to one add-on, the rest wait their turn: a personal add-on (Bingecat) asked for
/// 21 rows at once says "too many".
final Map<String, int> _busy = {};
final Map<String, List<Completer<void>>> _queue = {};

Future<T> _turn<T>(String host, Future<T> Function() f) async {
  if ((_busy[host] ?? 0) >= 4) {
    final c = Completer<void>();
    (_queue[host] ??= []).add(c);
    await c.future;
  }
  _busy[host] = (_busy[host] ?? 0) + 1;
  try {
    return await f();
  } finally {
    _busy[host] = (_busy[host] ?? 1) - 1;
    final q = _queue[host];
    if (q != null && q.isNotEmpty) q.removeAt(0).complete();
  }
}

/// Why an add-on's answer didn't come, in plain words.
class AddonTrouble implements Exception {
  final String why;
  AddonTrouble(this.why);
  @override
  String toString() => why;
}

String _said(int code) => switch (code) {
      401 || 403 => 'Its add-on turned the phone away (it answered $code). Open its settings page and save it again.',
      404 => 'Its add-on doesn\'t have this row any more (404). Read the add-on again in Settings → Add-ons.',
      429 => 'Its add-on said too many asks at once. Tap to ask again in a moment.',
      >= 500 => 'Its add-on had a problem of its own ($code). Tap to ask again later.',
      _ => 'Its add-on answered $code instead of the row.',
    };

/// The answer, or why not (thrown as [AddonTrouble]).
Future<Map<String, dynamic>> _getOrWhy(String url, {int seconds = 20}) async {
  final u = Uri.parse(url);
  return _turn(u.host, () async {
    for (var round = 0;; round++) {
      http.Response r;
      try {
        r = await _client.get(u, headers: _agent).timeout(Duration(seconds: seconds));
      } on TimeoutException {
        throw AddonTrouble('Its add-on didn\'t answer in $seconds seconds. Tap to ask again.');
      } catch (_) {
        throw AddonTrouble('Couldn\'t reach its add-on. Check the connection and tap to ask again.');
      }
      // too many: waited as it asks (a few seconds), three times
      if (r.statusCode == 429 && round < 3) {
        final wait = int.tryParse(r.headers['retry-after'] ?? '') ?? (2 + round * 3);
        await Future.delayed(Duration(seconds: wait.clamp(1, 15)));
        continue;
      }
      if (r.statusCode != 200) throw AddonTrouble(_said(r.statusCode));
      try {
        final j = await decodeJson(r.bodyBytes);
        if (j is Map<String, dynamic>) return j;
      } catch (_) {}
      throw AddonTrouble('Its add-on answered with a page, not the row. Open its settings page and save it again.');
    }
  });
}

Object? _decodeBytes(Uint8List b) => jsonDecode(utf8.decode(b));

String _encode(Object? o) => jsonEncode(o);

/// JSON read off the screen's own thread when it's big (a catalog of 100 titles with their texts): read on it,
/// the app stuttered while it started and filled its rows (the owner, 2026-12-18).
Future<Object?> decodeJson(Uint8List b) => b.length > 30000 ? compute(_decodeBytes, b) : Future.value(_decodeBytes(b));

Future<Map<String, dynamic>?> _get(String url, {int seconds = 20}) async {
  try {
    return await _getOrWhy(url, seconds: seconds);
  } catch (_) {
    return null;
  }
}

Future<Addon?> readAddon(String url) async {
  var u = url.trim();
  if (u.startsWith('stremio://')) u = 'https://${u.substring(10)}';
  // a link copied from an add-on's own page (Trakt's, Jellyfin's…): its settings page, or with words around it
  final found = RegExp(r'(https?://\S+)').firstMatch(u);
  if (found != null) u = found.group(1)!;
  u = u.replaceAll(RegExp(r'/configure/?$'), '');
  final parsed = Uri.tryParse(u);
  if (parsed != null && !parsed.path.endsWith('manifest.json')) {
    final path = '${parsed.path.replaceAll(RegExp(r'/+$'), '')}/manifest.json';
    u = '${parsed.scheme}://${parsed.authority}$path${parsed.query.isEmpty ? '' : '?${parsed.query}'}';
  }
  final m = await _get(u);
  if (m == null) return null;
  final a = addonFrom(u, m);
  AddonsKept.keep(a.url, m);
  return a;
}

/// Each add-on's manifest as last read, kept on the phone: Lumen opens with every add-on's name and catalogs at
/// once, then reads them again (the owner, 2026-12-13: on 4G an add-on that answered late left a folder saying
/// it wasn't installed, and Movies without its rows).
class AddonsKept {
  static Map<String, dynamic> _all = {};
  static SharedPreferences? _p;

  static Future<void> start() async {
    try {
      _p = await SharedPreferences.getInstance();
      final raw = _p!.getString('addons_kept');
      if (raw != null) _all = Map<String, dynamic>.from(jsonDecode(raw) as Map);
    } catch (_) {}
  }

  static Addon? of(String url) {
    final m = _all[url];
    if (m is! Map) return null;
    try {
      return addonFrom(url, Map<String, dynamic>.from(m));
    } catch (_) {
      return null;
    }
  }

  static void keep(String url, Map<String, dynamic> m) {
    _all[url] = m;
    _p?.setString('addons_kept', jsonEncode(_all)).catchError((_) => false);
  }

  /// Only those still installed kept.
  static void only(Iterable<String> urls) {
    final keep = urls.toSet();
    final before = _all.length;
    _all.removeWhere((k, _) => !keep.contains(k));
    if (_all.length != before) _p?.setString('addons_kept', jsonEncode(_all)).catchError((_) => false);
  }
}

/// An add-on from its manifest.
Addon addonFrom(String u, Map<String, dynamic> m) {
  final cats = <Catalog>[];
  for (final c in (m['catalogs'] ?? []) as List) {
    // a catalog that needs something typed (search) isn't a row
    final extra = (c is Map && c['extra'] is List ? c['extra'] : const []) as List;
    final need = [
      for (final e in extra.whereType<Map>()) if (e['isRequired'] == true) '${e['name']}',
      for (final e in (c is Map && c['extraRequired'] is List ? c['extraRequired'] as List : const [])) '$e',
    ];
    final genre = firstOr(extra.whereType<Map>(), (e) => e['name'] == 'genre');
    final genres = ((genre?['options'] ?? c['genres'] ?? []) as List).map((e) => '$e').toList();
    // a catalog that needs something typed (search) isn't a row; one that needs a genre shows its first
    if (need.any((n) => n != 'genre') || (need.contains('genre') && genres.isEmpty)) continue;
    cats.add(Catalog('${c['type']}', '${c['id']}', '${c['name'] ?? c['id']}', genres, need.contains('genre') ? genres.first : ''));
  }
  final res = <String>[];
  final top = ((m['idPrefixes'] ?? []) as List).map((e) => '$e').toList();
  final prefixes = <String, List<String>>{};
  for (final r in (m['resources'] ?? []) as List) {
    final name = r is String ? r : '${(r as Map)['name']}';
    res.add(name);
    final own = r is Map && r['idPrefixes'] is List ? (r['idPrefixes'] as List).map((e) => '$e').toList() : top;
    if (own.isNotEmpty) prefixes[name] = own;
  }
  final types = ((m['types'] ?? []) as List).map((e) => '$e').toList();
  final hints = m['behaviorHints'] is Map ? m['behaviorHints'] as Map : const {};
  return Addon(u, '${m['name'] ?? u}', cats, res, types,
      ident: '${m['id'] ?? ''}',
      version: '${m['version'] ?? ''}',
      logo: '${m['logo'] ?? m['icon'] ?? ''}',
      description: '${m['description'] ?? ''}',
      configurable: hints['configurable'] == true || hints['configurationRequired'] == true,
      prefixes: prefixes);
}

Future<List<Preview>> catalog(Addon a, Catalog c, {String genre = '', int skip = 0}) async {
  try {
    return await catalogOrFail(a, c, genre: genre, skip: skip);
  } catch (_) {
    return [];
  }
}

/// A live event its add-on says won't be played (postponed, cancelled, suspended): left off the rows and game pages
/// (the owner, 2026-12-15: a postponed game stayed in Live Now).
bool calledOff(Preview p) {
  final r = p.raw;
  // its name, its time line and its status only: not its description, which some add-ons fill with the same
  // words for every game ("if the match is postponed…"), and a whole row went away (the owner, 2026-12-18)
  final t = [p.name, r['title'], p.year, r['status'], r['state']].map((e) => '${e ?? ''}').join(' ').toLowerCase();
  return RegExp(r'\b(postponed|postpone|cancell?ed|suspended|abandoned|aplazado|pospuesto|suspendido|cancelado)\b').hasMatch(t);
}

/// Without the ones called off; a row they'd all go from is kept whole (that's how the add-on words its games,
/// not every game called off at once).
List<Preview> notCalledOff(List<Preview> l) {
  if (!l.any(calledOff)) return l;
  final left = l.where((p) => !calledOff(p)).toList();
  return left.isEmpty && l.length > 2 ? l : left;
}

/// Whether a catalog lists live things (games, events, channels) that come and go, so it's asked again often and
/// matched to games: any kind but films and series, and also a film or series kind when its own name, id or its
/// add-on's name says live, sports, events or channels (the owner, 2026-12-15: two Live Sports add-ons weren't
/// read again; some list their games as films).
bool liveCatalogOf(Addon a, Catalog c) {
  if (!const {'movie', 'series', 'anime'}.contains(c.type)) return true;
  final words = ' ${'${a.name} ${c.name} ${c.id}'.toLowerCase().replaceAll(RegExp(r'[^a-z0-9]+'), ' ')} ';
  return RegExp(r' (live|sports?|events?|channels?|tv|ppv|deportes|vivo|matches|games) ').hasMatch(words);
}

/// A film or series catalog's titles as last seen, at once, while a fresh answer is asked and kept for next time
/// (the owner, 2026-12-13: make everything load faster). Kept a day; a live catalog (games, channels) is always
/// asked, since what's on changes.
Future<List<Preview>> catalogKept(Addon a, Catalog c) async {
  if (liveCatalogOf(a, c)) return catalogOrFail(a, c).then(notCalledOff);
  final f = await _keptFile('${a.url}|${c.type}|${c.id}|${c.mustGenre}');
  Future<List<Preview>> fresh() async {
    final l = await catalogOrFail(a, c);
    if (l.isNotEmpty && f != null) {
      // written off the screen's thread too
      compute(_encode, [for (final p in l) p.raw]).then((t) => f.writeAsString(t)).catchError((_) => f);
    }
    return l;
  }

  if (f != null && f.existsSync() && DateTime.now().difference(f.lastModifiedSync()).inHours < 24) {
    try {
      final l = (await decodeJson(await f.readAsBytes()) as List).whereType<Map>().map((e) => Preview(Map<String, dynamic>.from(e))).toList();
      if (l.isNotEmpty) {
        fresh().catchError((_) => <Preview>[]);
        return l;
      }
    } catch (_) {}
  }
  return fresh();
}

String? _keptDir;
Future<File?> _keptFile(String key) async {
  try {
    if (_keptDir == null) {
      final d = Directory('${(await getApplicationSupportDirectory()).path}/catalogs');
      if (!d.existsSync()) d.createSync(recursive: true);
      _keptDir = d.path;
    }
    var h = 0;
    for (final c in key.codeUnits) {
      h = (h * 31 + c) & 0x7fffffff;
    }
    return File('$_keptDir/$h-${key.length}.json');
  } catch (_) {
    return null;
  }
}

/// A catalog's titles; throws when the add-on didn't answer (twice, a minute in all), so a row can say so.
Future<List<Preview>> catalogOrFail(Addon a, Catalog c, {String genre = '', int skip = 0}) async {
  final got = await _catalogTries(a, c, genre: genre, skip: skip);
  return got.$1;
}

/// How a catalog was asked, the ways tried when the first came back empty: its id as written (not
/// encoded), with skip=0, and under another name for the list ("items", "results").
Future<(List<Preview>, String)> _catalogTries(Addon a, Catalog c, {String genre = '', int skip = 0}) async {
  if (genre.isEmpty) genre = c.mustGenre;
  String address({bool encode = true, bool zero = false}) {
    final extra = [if (genre.isNotEmpty) 'genre=${Uri.encodeComponent(genre)}', if (skip > 0 || zero) 'skip=$skip'].join('&');
    return a.at('/catalog/${c.type}/${encode ? Uri.encodeComponent(c.id) : c.id}${extra.isEmpty ? '' : '/$extra'}.json');
  }

  Future<Map<String, dynamic>> ask(String u) async {
    try {
      return await _getOrWhy(u, seconds: 30);
    } on AddonTrouble catch (e) {
      // asked once more when it only took too long or the line dropped
      if (!e.why.contains('seconds') && !e.why.contains('reach')) rethrow;
      return await _getOrWhy(u, seconds: 30);
    }
  }

  List<Preview> read(Map<String, dynamic> j) {
    for (final k in ['metas', 'items', 'results', 'metasDetailed']) {
      final l = j[k];
      if (l is List && l.isNotEmpty) return l.whereType<Map>().map((e) => Preview(Map<String, dynamic>.from(e))).toList();
    }
    return [];
  }

  final first = await ask(address());
  var l = read(first);
  if (l.isNotEmpty) return (l, 'asked as usual');
  final keys = first.keys.map((k) => first[k] is List ? '$k (${(first[k] as List).length})' : k).join(', ');
  final tries = <(String, String)>[
    if (Uri.encodeComponent(c.id) != c.id) (address(encode: false), 'its id as written'),
    if (skip == 0) (address(zero: true), 'with skip=0'),
  ];
  for (final t in tries) {
    try {
      l = read(await ask(t.$1));
      if (l.isNotEmpty) return (l, t.$2);
    } catch (_) {}
  }
  return (<Preview>[], keys.isEmpty ? 'it sent nothing' : 'it sent: $keys');
}

/// For Settings → Add-ons → check: how many came, and how, or what it sent instead.
Future<String> checkCatalog(Addon a, Catalog c) async {
  final r = await _catalogTries(a, c);
  return r.$1.isEmpty ? 'Answered, but empty · ${r.$2}' : '${r.$1.length} titles · ${r.$2}';
}

Future<List<Preview>> search(List<Addon> addons, String q) async {
  final out = <Preview>[];
  for (final a in addons) {
    for (final type in ['movie', 'series']) {
      if (!a.types.contains(type) && a.types.isNotEmpty) continue;
      final j = await _get(a.at('/catalog/$type/top/search=${Uri.encodeComponent(q)}.json'));
      out.addAll(((j?['metas'] ?? []) as List).map((e) => Preview(Map<String, dynamic>.from(e as Map))));
    }
    if (out.isNotEmpty) break;
  }
  return out;
}

Future<Meta?> meta(List<Addon> addons, String type, String id) async {
  // the add-on whose own ids these are first (a Jellyfin or Trakt title), then the rest that know them
  final ask = [...addons.where((a) => a.claims('meta', id)), ...addons.where((a) => !a.claims('meta', id))];
  for (final a in ask) {
    if (!a.serves('meta', type) || !a.knows('meta', id)) continue;
    final j = await _get(a.at('/meta/$type/${Uri.encodeComponent(id)}.json'));
    final m = j?['meta'];
    if (m is Map) return Meta(Map<String, dynamic>.from(m));
  }
  return null;
}

/// Every add-on's sources for a film or an episode ({@code id}: the episode's), each asked at once.
/// OpenSubtitles' own free subtitles add-on (no account), used when no add-on of the person's gives subtitles.
const openSubtitlesAddon = 'https://opensubtitles-v3.strem.io/manifest.json';
Addon? _openSubs;

/// A subtitle file an add-on offers (OpenSubtitles and the like).
class SubFile {
  final String addon, url, lang;
  SubFile(this.addon, this.url, this.lang);
}

/// Every subtitles add-on's files for this film or episode, asked at once.
Future<List<SubFile>> subtitlesFor(List<Addon> addons, String type, String id) async {
  var givers = addons.where((a) => a.serves('subtitles', type)).toList();
  // none of the person's add-ons gives subtitles: OpenSubtitles' own free one, built in, so the IPTV's films have
  // them too (the owner, 2026-12-23: the same film had them on the phone and none on the TV); Settings can turn it off
  if (givers.isEmpty && AppPrefs.i.builtinSubs) {
    final b = _openSubs ??= await readAddon(openSubtitlesAddon);
    if (b != null) givers = [b];
  }
  final asks = givers.map((a) async {
    final j = await _get(a.at('/subtitles/$type/${Uri.encodeComponent(id)}.json'));
    return ((j?['subtitles'] ?? []) as List).whereType<Map>().map((x) => SubFile(a.name, '${x['url'] ?? ''}', '${x['lang'] ?? ''}')).where((x) => x.url.startsWith('http')).toList();
  });
  return (await Future.wait(asks)).expand((l) => l).toList();
}

/// Sources found in the last ten minutes, so opening the same film again doesn't ask again.
final Map<String, (int, List<Source>)> _found = {};

/// A film's sources being asked: each add-on's answer kept in its slot as it comes.
class _Asking {
  final List<List<Source>?> got;
  final done = Completer<void>(), ready = Completer<void>();
  /// As [ready], but an add-on above in the list still to answer is waited for (10 s at most past the first answer).
  final inOrder = Completer<void>();
  bool counting = false;
  /// Told each time one more add-on has answered.
  final listeners = <void Function()>[];
  _Asking(int n) : got = List.filled(n, null);
  List<Source> get now => [for (final l in got) ...?l];
}

final Map<String, _Asking> _asking = {};

/// Whether the first add-on with sources is known: every one above it has answered (null: not yet) with none.
bool firstAnswered<T>(List<List<T>?> got) {
  for (final l in got) {
    if (l == null) return false;
    if (l.isNotEmpty) return true;
  }
  return false;
}

/// For the tests: a title's sources as if they had been asked for.
@visibleForTesting
void seedSources(String type, String id, List<Source> l) => _found['$type|$id'] = (DateTime.now().millisecondsSinceEpoch, l);

/// Every add-on's sources for a film or an episode, each asked at once. [quick]: once some have come, the
/// slower add-ons get 0.8 seconds more, not their full 20; [order]: only once those above it in the list have answered
/// (the owner, 2026-12-26: the second in his list always played, the first being slower). A film's page asks ahead as it opens, so Play
/// finds them already there (or joins the asking under way instead of asking again).
Future<List<Source>> sources(List<Addon> addons, String type, String id, {bool quick = false, bool order = false}) async {
  final key = '$type|$id';
  final had = _found[key];
  if (had != null && DateTime.now().millisecondsSinceEpoch - had.$1 < 10 * 60000 && had.$2.isNotEmpty) return had.$2;
  final a = _asking[key] ??= _start(addons, type, id, key);
  await (quick ? Future.any([a.done.future, order ? a.inOrder.future : a.ready.future]) : a.done.future);
  return a.now;
}

/// The sources as they come in, [heard] told each time an add-on answers (the owner, 2026-12-08: Multi's Add a
/// game showed nothing while it waited for the slowest add-on).
Future<void> sourcesLive(List<Addon> addons, String type, String id, void Function(List<Source> now) heard) async {
  final key = '$type|$id';
  final had = _found[key];
  if (had != null && DateTime.now().millisecondsSinceEpoch - had.$1 < 10 * 60000 && had.$2.isNotEmpty) return heard(had.$2);
  final a = _asking[key] ??= _start(addons, type, id, key);
  void tell() => heard(a.now);
  a.listeners.add(tell);
  if (a.now.isNotEmpty) tell();
  try {
    await a.done.future.timeout(const Duration(seconds: 22));
  } catch (_) {
  } finally {
    a.listeners.remove(tell);
  }
}

_Asking _start(List<Addon> addons, String type, String id, String key) {
  final ask = addons.where((a) => a.serves('stream', type) && a.knows('stream', id)).toList();
  final a = _Asking(ask.length);
  var left = ask.length;
  if (left == 0) {
    a.done.complete();
    _asking.remove(key);
    return a;
  }
  for (var k = 0; k < ask.length; k++) {
    final ad = ask[k];
    () async {
      // an add-on's odd answer can't leave the asking waiting for ever (the owner, 2026-12-08: Multi stuck)
      try {
        final j = await _get(ad.at('/stream/$type/${Uri.encodeComponent(id)}.json'));
        a.got[k] = ((j?['streams'] ?? []) as List).map((s) => Source(ad.name, Map<String, dynamic>.from(s as Map))).where((s) => s.url.isNotEmpty).toList();
      } catch (_) {
        a.got[k] = const [];
      }
      left--;
      for (final f in List.of(a.listeners)) {
        f();
      }
      if (a.got[k]!.isNotEmpty && !a.ready.isCompleted) {
        // the slower ones get 0.8 s more once one has answered (1.5 s till 2026-12-13: Play quicker)
        Timer(const Duration(milliseconds: 800), () {
          if (!a.ready.isCompleted) a.ready.complete();
        });
      }
      void go() {
        if (!a.inOrder.isCompleted) a.inOrder.complete();
      }
      if (a.got[k]!.isNotEmpty) Timer(const Duration(seconds: 10), go);
      if (!a.counting && firstAnswered(a.got)) {
        a.counting = true;
        Timer(const Duration(milliseconds: 800), go);
      }
      if (left == 0) {
        go();
        if (!a.ready.isCompleted) a.ready.complete();
        a.done.complete();
        _asking.remove(key);
        _found[key] = (DateTime.now().millisecondsSinceEpoch, a.now);
      }
    }();
  }
  return a;
}
