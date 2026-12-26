import 'dart:async';
import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:http/http.dart' as http;
import 'package:shared_preferences/shared_preferences.dart';

import 'addons.dart';
import 'details.dart';
import 'home.dart';
import 'looks.dart';
import 'prefs.dart';
import 'start_collections.dart';
import 'store.dart';
import 'ui.dart';
import 'menu_look.dart';
import 'net_image.dart';
import 'zoom_route.dart';

/// Collections, as Nuvio makes them: each a row of folders (a cover, maybe a title picture), each folder
/// a mix of sources: an add-on's catalog, or a TMDB "discover" (genres, years, languages, ratings…).
/// Kept in Nuvio's own form, so the text Nuvio copies (Collections → copy) pastes in here as it is, and
/// what Lumen copies pastes back into Nuvio. Synced with the other settings.
class Collections extends ChangeNotifier {
  Collections._();
  static final Collections i = Collections._();
  /// This person's own, or the ones Lumen starts with while none were ever chosen (StartCollections).
  List<Map<String, dynamic>> get all => _own ?? StartCollections.list;

  /// Null: never chosen, here or on the account. Empty: all of them taken off, and it stays so.
  List<Map<String, dynamic>>? _own;
  bool _read = false;

  bool get starting => _own == null;

  /// Someone new, with no TMDB key: the one card about the starting ones.
  bool get offersStart => _read && _own == null && AppPrefs.i.tmdbKey.isEmpty && !StartCollections.noteOff;

  void touch() => notifyListeners();

  /// The starting ones become this person's own the moment one is changed.
  List<Map<String, dynamic>> get _mine => _own ??= [...StartCollections.list];

  /// Which of the starting ones aren't in the list, by their ids.
  Future<List<Map<String, dynamic>>> missingStart() async {
    final have = {for (final c in all) '${c['id']}'};
    return [for (final c in await StartCollections.read()) if (!have.contains('${c['id']}')) c];
  }

  Future<void> addStart() async {
    final more = await missingStart();
    _mine.addAll(more);
    await save();
  }

  Future<void> load() async {
    final p = await SharedPreferences.getInstance();
    await StartCollections.load().catchError((_) {});
    _read = true;
    final raw = p.getString('collections')?.trim() ?? '';
    if (raw.isEmpty) {
      _own = null;
      notifyListeners();
      return;
    }
    try {
      var j = jsonDecode(raw);
      // the PC's own keeping ({"v":1,"list":[…]}, its own field names), read as ours (owner, 2026-12-03: it emptied them here)
      if (j is Map && j['list'] is List) j = [for (final c in j['list'] as List) if (c is Map) fromPc(c)];
      _own = (j as List).map((e) => Map<String, dynamic>.from(e as Map)).toList();
    } catch (_) {
      _own = [];
    }
    notifyListeners();
  }

  Future<void> save() async {
    final p = await SharedPreferences.getInstance();
    await p.setString('collections', jsonEncode(_mine));
    notifyListeners();
  }

  /// A collection as Lumen on a PC keeps it, in Nuvio's form as this app reads it.
  static Map<String, dynamic> fromPc(Map c) => {
        'id': c['id'],
        'title': c['title'] ?? '',
        if (c['hidden'] == true) 'hidden': true,
        'folders': [
          for (final f in (c['folders'] is List ? c['folders'] as List : const []))
            if (f is Map)
              {
                'id': f['id'],
                'title': f['title'] ?? '',
                'tileShape': '${f['shape'] ?? f['tileShape'] ?? 'landscape'}'.toUpperCase(),
                'coverImageUrl': f['cover'] ?? f['coverImageUrl'] ?? '',
                if ((f['logo'] ?? f['titleLogoUrl']) != null) 'titleLogoUrl': f['logo'] ?? f['titleLogoUrl'],
                if ((f['gif'] ?? f['focusGifUrl']) != null) 'focusGifUrl': f['gif'] ?? f['focusGifUrl'],
                'hideTitle': f['hideName'] == true || f['hideTitle'] == true,
                'sources': [
                  for (final x in (f['sources'] is List ? f['sources'] as List : const []))
                    if (x is Map) _pcSource(x),
                ],
              },
        ],
      };

  static Map<String, dynamic> _pcSource(Map x) {
    if (x['provider'] != null) return Map<String, dynamic>.from(x);
    final tv = x['type'] == 'series';
    if (x['addon'] != 'vesper.catalog') {
      return {'provider': 'addon', 'addonId': x['addon'], 'addonName': '', 'type': x['type'], 'catalogId': x['catalog'], 'catalogName': '', 'genre': x['genre']};
    }
    final q = x['catalog'] == 'vc.discover' ? Uri.splitQueryString('${x['query'] ?? ''}'.replaceAll('{region}', 'US')) : <String, String>{'sort_by': '${x['catalog']}'.contains('top') ? 'vote_average.desc' : 'popularity.desc'};
    const names = {
      'with_genres': 'withGenres', 'without_genres': 'withoutGenres', 'primary_release_date.gte': 'releaseDateGte', 'first_air_date.gte': 'releaseDateGte',
      'primary_release_date.lte': 'releaseDateLte', 'first_air_date.lte': 'releaseDateLte', 'vote_average.gte': 'voteAverageGte', 'vote_average.lte': 'voteAverageLte',
      'vote_count.gte': 'voteCountGte', 'with_original_language': 'withOriginalLanguage', 'with_origin_country': 'withOriginCountry', 'with_keywords': 'withKeywords',
      'without_keywords': 'withoutKeywords', 'with_companies': 'withCompanies', 'without_companies': 'withoutCompanies', 'with_networks': 'withNetworks',
      'primary_release_year': 'year', 'first_air_date_year': 'year', 'watch_region': 'watchRegion', 'with_watch_providers': 'withWatchProviders',
    };
    return {
      'provider': 'tmdb',
      'mediaType': tv ? 'TV' : 'MOVIE',
      'sortBy': (q['sort_by'] ?? 'popularity.desc').replaceAll('first_air_date', 'primary_release_date'),
      'filters': {for (final e in q.entries) if (names[e.key] != null) names[e.key]!: e.value},
    };
  }

  static List<Map<String, dynamic>> folders(Map c) => ((c['folders'] ?? []) as List).map((e) => Map<String, dynamic>.from(e as Map)).toList();

  /// Nuvio's copied text: added (one with the same id replaced). Null when it went in, else why not.
  Future<String?> paste(String text) async {
    dynamic j;
    try {
      j = jsonDecode(text.trim());
    } catch (_) {
      return 'That isn\'t a collections text. In Nuvio: Profile → Collections → the copy button, then paste here.';
    }
    if (j is Map && j['collections'] is List) j = j['collections'];
    if (j is Map && j['folders'] is List) j = [j];
    if (j is! List || j.isEmpty || j.any((c) => c is! Map || c['folders'] is! List)) {
      return 'That text has no collections in it.';
    }
    for (final c in j.cast<Map>()) {
      final m = Map<String, dynamic>.from(c);
      m['id'] ??= 'c-${DateTime.now().microsecondsSinceEpoch}';
      final at = _mine.indexWhere((x) => x['id'] == m['id']);
      at >= 0 ? _mine[at] = m : _mine.add(m);
    }
    await save();
    return null;
  }

  String copy() => jsonEncode(all);

  Future<void> add(String title) async {
    _mine.add({'id': 'c-${DateTime.now().microsecondsSinceEpoch}', 'title': title, 'folders': <Map>[], 'viewMode': 'FOLLOW_LAYOUT', 'showAllTab': true});
    await save();
  }

  /// What to call a collection: its title, else its first folders (the owner, 2026-12-13: not "(no name)").
  static String nameOf(Map? c) {
    final t = '${c?['title'] ?? ''}'.replaceAll('\u200e', '').trim();
    if (t.isNotEmpty) return t;
    final fs = c == null ? const <Map>[] : folders(c);
    final first = fs.map((f) => '${f['title'] ?? ''}'.trim()).where((x) => x.isNotEmpty).take(2).join(', ');
    return first.isEmpty ? 'A collection' : 'Collection: $first${fs.length > 2 ? '…' : ''}';
  }

  Future<void> rename(Map c, String title) async {
    c['title'] = title;
    await save();
  }

  Future<void> remove(Map c) async {
    _mine.remove(c);
    await save();
  }

  Future<void> move(int from, int to) async {
    if (to > from) to--;
    _mine.insert(to, _mine.removeAt(from));
    await save();
  }

  /// A folder from one of your add-ons' catalogs.
  Future<void> addFolder(Map c, String title, Addon a, Catalog cat) async {
    final f = ((c['folders'] ??= <dynamic>[]) as List);
    f.add({
      'id': 'f-${DateTime.now().microsecondsSinceEpoch}',
      'title': title,
      'hideTitle': false,
      'tileShape': 'LANDSCAPE',
      'coverImageUrl': '',
      'titleLogoUrl': '',
      'sources': [
        {'type': cat.type, 'addonId': a.ident, 'addonName': a.name, 'provider': 'addon', 'catalogId': cat.id, 'catalogName': cat.name, 'genre': null}
      ],
      'catalogSources': [
        {'type': cat.type, 'addonId': a.ident, 'catalogId': cat.id, 'genre': null}
      ],
    });
    await save();
  }

  /// A folder's source made another of the owner's catalogs (the owner, 2026-12-13: two folders showed the same
  /// films); [k] past the end adds one. Kept in Nuvio's form, its catalogSources made again to match.
  Future<void> setSource(Map f, int k, Addon a, Catalog cat) async {
    final l = ((f['sources'] ??= <dynamic>[]) as List);
    final one = {'type': cat.type, 'addonId': a.ident, 'addonName': a.name, 'provider': 'addon', 'catalogId': cat.id, 'catalogName': cat.name, 'genre': null};
    if (k < l.length) {
      l[k] = one;
    } else {
      l.add(one);
    }
    _matchSources(f);
    await save();
  }

  Future<void> removeSource(Map f, int k) async {
    final l = ((f['sources'] ?? []) as List);
    if (k < l.length) l.removeAt(k);
    _matchSources(f);
    await save();
  }

  void _matchSources(Map f) {
    f['catalogSources'] = [
      for (final s in ((f['sources'] ?? []) as List).whereType<Map>())
        if (s['provider'] != 'tmdb') {'type': s['type'], 'addonId': s['addonId'], 'catalogId': s['catalogId'], 'genre': s['genre']}
    ];
  }

  Future<void> removeFolder(Map c, int k) async {
    (c['folders'] as List).removeAt(k);
    await save();
  }

  bool get needsTmdb => all.any((c) => folders(c).any((f) => ((f['sources'] ?? []) as List).any((s) => s is Map && s['provider'] == 'tmdb')));
}

/// A folder's titles, its sources mixed one by one (one source's first, the next's first…), page by page.
/// [had]: how many each of its sources has given so far, so an add-on is asked from there (its pages are of its
/// own size, often not 100: asked at 100 a time, titles were skipped and the folder ended early).
Future<(List<Preview>, String)> folderTitles(Map f, int page, {Map<int, int>? had}) async {
  final asks = <Future<List<Preview>>>[];
  var why = '';
  final sources = ((f['sources'] ?? []) as List).whereType<Map>().toList();
  for (var i = 0; i < sources.length; i++) {
    final s = sources[i];
    if (s['provider'] == 'tmdb') {
      if (AppPrefs.i.tmdbKey.isEmpty) {
        why = 'Part of this folder comes from TMDB: put your TMDB key in Settings → Movies → Collections.';
        continue;
      }
      asks.add(_tmdb(s, page).catchError((_) => <Preview>[]));
    } else {
      final id = '${s['addonId'] ?? ''}', name = '${s['addonName'] ?? ''}';
      final a = firstOr(Store.i.addons, (x) => x.ident == id) ?? firstOr(Store.i.addons, (x) => name.isNotEmpty && x.name.trim() == name.trim());
      if (a == null) {
        why = 'Part of this folder comes from ${name.isEmpty ? id : name.trim()}, which isn\'t installed in Lumen.';
        continue;
      }
      final cat = Catalog('${s['type'] ?? 'movie'}', '${s['catalogId'] ?? ''}', '${s['catalogName'] ?? ''}');
      final skip = had == null ? (page - 1) * 100 : (had[i] ?? 0);
      asks.add(catalogOrFail(a, cat, genre: '${s['genre'] ?? ''}', skip: skip).then((l) {
        if (had != null) had[i] = skip + l.length;
        return l;
      }).catchError((_) => <Preview>[]));
    }
  }
  final got = await Future.wait(asks);
  final out = <Preview>[], seen = <String>{};
  for (var k = 0; got.any((l) => k < l.length); k++) {
    for (final l in got) {
      if (k < l.length && seen.add(l[k].id)) out.add(l[k]);
    }
  }
  return (out, why);
}

/// TMDB asked with the owner's own key (Settings), for a film's page too.
Future<http.Response> tmdbGet(String path, Map<String, String> q) => _tmdbGet(path, q);

Future<http.Response> _tmdbGet(String path, Map<String, String> q) {
  final key = AppPrefs.i.tmdbKey;
  final bearer = key.startsWith('eyJ');
  return http
      .get(Uri.https('api.themoviedb.org', '/3$path', {...q, if (!bearer) 'api_key': key}), headers: {if (bearer) 'Authorization': 'Bearer $key', 'Accept': 'application/json'})
      .timeout(const Duration(seconds: 20));
}

/// Movies' spotlight, the same on the phone, the TV and the PC (the owner, 2026-12-22): the most watched films
/// that came out in the last 60 days, 10 of them; null with no TMDB key. Asked again after 3 hours.
Future<List<Preview>>? spotlightFilms() {
  if (AppPrefs.i.tmdbKey.isEmpty) return null;
  final now = DateTime.now();
  if (_spot == null || now.difference(_spotAt) > const Duration(hours: 3)) {
    String day(DateTime d) => '${d.year.toString().padLeft(4, '0')}-${d.month.toString().padLeft(2, '0')}-${d.day.toString().padLeft(2, '0')}';
    _spotAt = now;
    _spot = _tmdb({
      'mediaType': 'MOVIE',
      'sortBy': 'popularity.desc',
      'filters': {'releaseDateGte': day(now.subtract(const Duration(days: 60))), 'releaseDateLte': day(now), 'voteCountGte': '20'},
    }, 1).then((l) => l.where((p) => '${p.raw['background'] ?? ''}'.isNotEmpty).take(10).toList()).catchError((_) {
      _spot = null;
      return <Preview>[];
    });
  }
  return _spot;
}

Future<List<Preview>>? _spot;
var _spotAt = DateTime(2000);

/// A TMDB "discover" folder source, as Nuvio stores it, asked of TMDB with your key.
Future<List<Preview>> _tmdb(Map s, int page) async {
  final tv = '${s['mediaType']}'.toUpperCase() == 'TV';
  final f = s['filters'] is Map ? s['filters'] as Map : const {};
  String? v(String k) => f[k] == null ? null : '${f[k]}';
  var sort = '${s['sortBy'] ?? 'popularity.desc'}';
  if (tv) sort = sort.replaceAll('primary_release_date', 'first_air_date');
  final q = <String, String>{
    'sort_by': sort,
    'page': '$page',
    'include_adult': 'false',
    if (v('withGenres') != null) 'with_genres': v('withGenres')!,
    if (v('withoutGenres') != null) 'without_genres': v('withoutGenres')!,
    if (v('releaseDateGte') != null) (tv ? 'first_air_date.gte' : 'primary_release_date.gte'): v('releaseDateGte')!,
    if (v('releaseDateLte') != null) (tv ? 'first_air_date.lte' : 'primary_release_date.lte'): v('releaseDateLte')!,
    if (v('voteAverageGte') != null) 'vote_average.gte': v('voteAverageGte')!,
    if (v('voteAverageLte') != null) 'vote_average.lte': v('voteAverageLte')!,
    if (v('voteCountGte') != null) 'vote_count.gte': v('voteCountGte')!,
    if (v('withOriginalLanguage') != null) 'with_original_language': v('withOriginalLanguage')!,
    if (v('withOriginCountry') != null) 'with_origin_country': v('withOriginCountry')!,
    if (v('withKeywords') != null) 'with_keywords': v('withKeywords')!,
    if (v('withoutKeywords') != null) 'without_keywords': v('withoutKeywords')!,
    if (v('withCompanies') != null) 'with_companies': v('withCompanies')!,
    if (v('withoutCompanies') != null) 'without_companies': v('withoutCompanies')!,
    if (v('withNetworks') != null) 'with_networks': v('withNetworks')!,
    if (v('year') != null) (tv ? 'first_air_date_year' : 'primary_release_year'): v('year')!,
    // {region}: where this phone is (the starting Netflix, Prime Video…)
    if (v('watchRegion') != null) 'watch_region': v('watchRegion')!.replaceAll('{region}', WidgetsBinding.instance.platformDispatcher.locale.countryCode ?? 'US'),
    if (v('withWatchProviders') != null) 'with_watch_providers': v('withWatchProviders')!,
    if (v('withoutWatchProviders') != null) 'without_watch_providers': v('withoutWatchProviders')!,
  };
  final r = await _tmdbGet(tv ? '/discover/tv' : '/discover/movie', q);
  if (r.statusCode != 200) return [];
  final res = ((jsonDecode(utf8.decode(r.bodyBytes)) as Map)['results'] ?? []) as List;
  return [
    for (final m in res.whereType<Map>())
      if (m['poster_path'] != null)
        Preview({
          'id': 'tmdb:${m['id']}',
          'type': tv ? 'series' : 'movie',
          'name': '${m[tv ? 'name' : 'title'] ?? ''}',
          'poster': 'https://image.tmdb.org/t/p/w342${m['poster_path']}',
          if (m['backdrop_path'] != null) 'background': 'https://image.tmdb.org/t/p/w1280${m['backdrop_path']}',
          'releaseInfo': '${m[tv ? 'first_air_date' : 'release_date'] ?? ''}'.split('-').first,
          if (m['vote_average'] is num && (m['vote_average'] as num) > 0) 'imdbRating': (m['vote_average'] as num).toStringAsFixed(1),
          'description': '${m['overview'] ?? ''}',
        }),
  ];
}

/// Whether TMDB takes this key.
Future<bool> tmdbWorks(String key) async {
  final old = AppPrefs.i.tmdbKey;
  AppPrefs.i.tmdbKey = key.trim();
  try {
    final r = await _tmdbGet('/configuration', {});
    return r.statusCode == 200;
  } catch (_) {
    return false;
  } finally {
    AppPrefs.i.tmdbKey = old;
  }
}

/// A title tapped in a folder: one from TMDB gets its IMDb id first, so your add-ons find its sources.
Future<void> openTitle(BuildContext context, Preview t) async {
  var go = t;
  if (t.id.startsWith('tmdb:')) {
    try {
      final r = await _tmdbGet('/${t.type == 'series' ? 'tv' : 'movie'}/${t.id.substring(5)}/external_ids', {});
      final imdb = '${(jsonDecode(utf8.decode(r.bodyBytes)) as Map)['imdb_id'] ?? ''}';
      if (imdb.startsWith('tt')) go = Preview({...t.raw, 'id': imdb});
    } catch (_) {}
  }
  if (context.mounted) Navigator.of(context).push(ZoomRoute(builder: (_) => DetailsPage(go)));
}

/// A collection on the Movies page: its title, then its folders as covers to tap.
class CollectionRow extends StatelessWidget {
  final Map<String, dynamic> c;
  const CollectionRow(this.c, {super.key, this.name});

  /// The row's own name from Customize, when given: empty shows no name over it (owner, 2026-12-02).
  final String? name;
  @override
  Widget build(BuildContext context) {
    final fs = Collections.folders(c);
    if (fs.isEmpty) return const SizedBox.shrink();
    final title = (name ?? '${c['title'] ?? ''}').replaceAll('‎', '').trim();
    final poster = fs.any((f) => '${f['tileShape']}'.toUpperCase() == 'POSTER');
    // wide ones as big as Continue watching's cards (owner, 2026-12-03)
    final w = poster ? 120.0 : Looks.i.cwW, h = poster ? 180.0 : Looks.i.cwW * 9 / 16;
    return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
      if (title.isNotEmpty) Padding(padding: const EdgeInsets.fromLTRB(20, 20, 20, 10), child: Text(title, style: const TextStyle(fontSize: 19, fontWeight: FontWeight.w700))),
      if (title.isEmpty) const SizedBox(height: 18),
      SizedBox(
        height: h,
        child: ListView.separated(
          scrollDirection: Axis.horizontal,
          padding: const EdgeInsets.symmetric(horizontal: 16),
          itemCount: fs.length,
          separatorBuilder: (_, __) => const SizedBox(width: 12),
          itemBuilder: (context, k) => _FolderTile(fs[k], w, h),
        ),
      ),
    ]);
  }
}

/// A folder's animation as one still picture, else its logo, else its name.
Widget _stand(Map<String, dynamic> f, String name) {
  final gif = '${f['focusGifUrl'] ?? ''}', logo = '${f['titleLogoUrl'] ?? ''}';
  final plain = Container(color: Ink2.card, alignment: Alignment.center, padding: const EdgeInsets.all(12),
      child: Text(name, maxLines: 2, textAlign: TextAlign.center, style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w700)));
  if (gif.isNotEmpty) return TickerMode(enabled: false, child: netImage(gif, fit: BoxFit.cover, errorBuilder: (_, __, ___) => plain));
  if (logo.isNotEmpty) return Container(color: Ink2.card, padding: const EdgeInsets.all(16), child: netImage(logo.replaceFirst('/blob/', '/raw/'), fit: BoxFit.contain, errorBuilder: (_, __, ___) => plain));
  return plain;
}

class _FolderTile extends StatelessWidget {
  final Map<String, dynamic> f;
  final double w, h;
  const _FolderTile(this.f, this.w, this.h);
  @override
  Widget build(BuildContext context) {
    final cover = '${f['coverImageUrl'] ?? ''}', logo = '${f['titleLogoUrl'] ?? ''}', name = '${f['title'] ?? ''}';
    final emoji = '${f['coverEmoji'] ?? ''}';
    final showName = f['hideTitle'] != true || cover.isEmpty;
    return GestureDetector(
      onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => FolderPage(f))),
      child: ClipRRect(
        borderRadius: BorderRadius.circular(14),
        child: SizedBox(
          width: w,
          height: h,
          child: Stack(fit: StackFit.expand, children: [
            if (cover.isNotEmpty)
              // a cover gone at its site: the animation's first picture, standing still, else the logo (the owner, 2026-12-22)
              netImage(cover, fit: BoxFit.cover, errorBuilder: (_, __, ___) => _stand(f, name))
            else
              Container(
                decoration: const BoxDecoration(gradient: LinearGradient(colors: [Color(0xFF2A2E3A), Color(0xFF15171E)], begin: Alignment.topLeft, end: Alignment.bottomRight)),
                alignment: Alignment.center,
                child: emoji.isNotEmpty ? Text(emoji, style: const TextStyle(fontSize: 40)) : null,
              ),
            if (logo.isNotEmpty && cover.isEmpty)
              Padding(padding: const EdgeInsets.all(16), child: netImage(logo.replaceFirst('/blob/', '/raw/'), fit: BoxFit.contain, errorBuilder: (_, __, ___) => const SizedBox())),
            if (showName && logo.isEmpty)
              Container(
                alignment: Alignment.bottomLeft,
                padding: const EdgeInsets.all(12),
                decoration: const BoxDecoration(gradient: LinearGradient(begin: Alignment.bottomCenter, end: Alignment.topCenter, colors: [Color(0xCC000000), Color(0x00000000)])),
                child: Text(name, maxLines: 2, style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w700)),
              ),
          ]),
        ),
      ),
    );
  }
}

/// Where a folder's source takes its films from, in words: "Bingecat · Trending · movies", or TMDB's.
String sourceLabel(Map s) {
  if (s['provider'] == 'tmdb') {
    final tv = '${s['mediaType']}'.toUpperCase() == 'TV';
    return 'TMDB · ${'${s['title'] ?? ''}'.trim().isNotEmpty ? '${s['title']}'.trim() : 'discover'} · ${tv ? 'series' : 'movies'}';
  }
  final id = '${s['addonId'] ?? ''}', name = '${s['addonName'] ?? ''}'.trim();
  final a = firstOr(Store.i.addons, (x) => x.ident == id) ?? firstOr(Store.i.addons, (x) => name.isNotEmpty && x.name.trim() == name);
  final cid = '${s['catalogId'] ?? ''}';
  final cat = a == null ? null : firstOr(a.catalogs, (c) => c.id == cid && c.type == '${s['type']}');
  var cname = '${s['catalogName'] ?? ''}'.trim();
  if (cname.isEmpty) cname = cat?.name ?? cid;
  final genre = '${s['genre'] ?? ''}';
  final who = a?.name ?? (name.isEmpty ? id : name);
  return '$who · $cname${genre.isEmpty || genre == 'null' ? '' : ' ($genre)'} · ${s['type'] ?? ''}${a == null ? ' · not installed' : ''}';
}

/// One of the owner's catalogs, picked from every add-on in Lumen.
Future<(Addon, Catalog)?> pickCatalog(BuildContext context, String title) => showModalBottomSheet<(Addon, Catalog)>(
      context: context,
      isScrollControlled: true,
      backgroundColor: const Color(0xFF141416),
      builder: (s) => SafeArea(
        child: SizedBox(
          height: MediaQuery.sizeOf(s).height * 0.75,
          child: ListView(children: [
            Padding(padding: const EdgeInsets.all(16), child: Text(title, style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w700))),
            for (final a in Store.i.addons)
              for (final cat in a.catalogs)
                ListTile(
                    title: Text(cat.name.isEmpty ? cat.id : cat.name),
                    subtitle: Text('${a.name} · ${cat.type}', style: const TextStyle(color: Ink2.faint)),
                    onTap: () => Navigator.pop(s, (a, cat))),
          ]),
        ),
      ),
    );

/// Where a folder takes its films from: each source said, tapped to take it from another catalog instead, taken
/// off, or one more added (the owner, 2026-12-13).
class FolderSources extends StatelessWidget {
  final Map<String, dynamic> f;
  const FolderSources(this.f, {super.key});

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: Collections.i,
      builder: (context, _) {
        final l = ((f['sources'] ?? []) as List).whereType<Map>().toList();
        return Scaffold(
          backgroundColor: Ink2.page,
          appBar: AppBar(backgroundColor: Ink2.bar, title: Text('${f['title'] ?? ''}'.trim().isEmpty ? 'Where it comes from' : '${f['title']}')),
          floatingActionButton: FloatingActionButton.extended(
            backgroundColor: Ink2.accent,
            foregroundColor: Colors.black,
            onPressed: () async {
              final p = await pickCatalog(context, 'Add a catalog to this folder');
              if (p != null) await Collections.i.setSource(f, l.length, p.$1, p.$2);
            },
            icon: const Icon(Icons.add_rounded),
            label: const Text('Add a catalog'),
          ),
          body: ListView(padding: const EdgeInsets.fromLTRB(16, 4, 16, 100), children: [
            const Padding(
              padding: EdgeInsets.fromLTRB(4, 4, 4, 12),
              child: Text('Where this folder takes its titles from. Tap one to take them from another of your catalogs instead.',
                  style: TextStyle(color: Ink2.soft)),
            ),
            if (l.isEmpty) const Padding(padding: EdgeInsets.all(4), child: Text('Nothing yet: add a catalog.', style: TextStyle(color: Ink2.faint))),
            if (l.isNotEmpty)
              MenuGroup([
                for (var k = 0; k < l.length; k++)
                  MenuRow(
                    lead: [
                      MenuIcon(l[k]['provider'] == 'tmdb' ? Icons.travel_explore_rounded : Icons.extension_rounded,
                          l[k]['provider'] == 'tmdb' ? const Color(0xFF30D158) : const Color(0xFF0A84FF)),
                    ],
                    title: sourceLabel(l[k]),
                    sub: 'Tap to take its titles from another catalog',
                    onTap: () async {
                      final p = await pickCatalog(context, 'Take its titles from');
                      if (p != null) await Collections.i.setSource(f, k, p.$1, p.$2);
                    },
                    trail: [MenuKey(Icons.delete_outline_rounded, 'Take off', () => Collections.i.removeSource(f, k), red: true)],
                  ),
              ]),
          ]),
        );
      },
    );
  }
}

/// A folder opened: its titles in a grid, more as it's scrolled to the end.
class FolderPage extends StatefulWidget {
  final Map<String, dynamic> f;
  const FolderPage(this.f, {super.key});
  @override
  State<FolderPage> createState() => _FolderPageState();
}

class _FolderPageState extends State<FolderPage> {
  final items = <Preview>[];
  final seen = <String>{};
  int page = 0;
  bool busy = false, end = false;

  /// How many each source has given so far.
  final had = <int, int>{};
  String why = '';

  @override
  void initState() {
    super.initState();
    _more();
  }

  Future<void> _more() async {
    if (busy || end) return;
    setState(() => busy = true);
    page++;
    final (l, w) = await folderTitles(widget.f, page, had: had);
    if (!mounted) return;
    setState(() {
      busy = false;
      why = w;
      final fresh = l.where((t) => seen.add(t.id)).toList();
      if (fresh.isEmpty || page >= 60) end = true;
      items.addAll(fresh);
    });
    // too few to scroll: the next ones at once (scrolling is what asks for more)
    if (!end && items.length < 30) _more();
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: Ink2.page,
      appBar: AppBar(backgroundColor: Ink2.bar, title: Text('${widget.f['title'] ?? ''}', style: const TextStyle(fontWeight: FontWeight.w700)), actions: [
        IconButton(
          icon: const Icon(Icons.tune_rounded),
          tooltip: 'Where it comes from',
          onPressed: () async {
            final was = jsonEncode(widget.f['sources'] ?? []);
            await Navigator.of(context).push(MaterialPageRoute(builder: (_) => FolderSources(widget.f)));
            if (!mounted || jsonEncode(widget.f['sources'] ?? []) == was) return;
            // read again from its new sources
            setState(() {
              items.clear();
              seen.clear();
              page = 0;
              had.clear();
              end = false;
              busy = false;
            });
            _more();
          },
        ),
      ]),
      body: NotificationListener<ScrollNotification>(
        onNotification: (n) {
          if (n.metrics.pixels > n.metrics.maxScrollExtent - 600) _more();
          return false;
        },
        child: CustomScrollView(slivers: [
          if (why.isNotEmpty)
            SliverToBoxAdapter(child: Padding(padding: const EdgeInsets.fromLTRB(20, 4, 20, 10), child: Text(why, style: const TextStyle(color: Ink2.soft)))),
          SliverPadding(
            padding: const EdgeInsets.symmetric(horizontal: 12),
            sliver: SliverGrid.count(
              crossAxisCount: (MediaQuery.of(context).size.width / 130).floor().clamp(2, 10),
              childAspectRatio: 120 / 230,
              children: [for (final t in items) PosterCard(t, sub: t.year, onTap: () => openTitle(context, t))],
            ),
          ),
          SliverToBoxAdapter(
            child: Padding(
              padding: const EdgeInsets.all(30),
              child: Center(
                child: busy
                    ? const CircularProgressIndicator()
                    : items.isEmpty
                        ? const Text('Nothing in this folder right now.', style: TextStyle(color: Ink2.soft))
                        : const SizedBox(),
              ),
            ),
          ),
        ]),
      ),
    );
  }
}

/// Settings → Movies → Collections: paste Nuvio's, copy them back out, make, rename, order, take off.
class CollectionsPage extends StatelessWidget {
  const CollectionsPage({super.key});

  Future<String?> _ask(BuildContext context, String title, [String now = '']) {
    final box = TextEditingController(text: now);
    return showDialog<String>(
      context: context,
      builder: (c) => AlertDialog(
        title: Text(title),
        content: TextField(controller: box, autofocus: true),
        actions: [
          TextButton(onPressed: () => Navigator.pop(c), child: const Text('Cancel')),
          TextButton(onPressed: () => Navigator.pop(c, box.text.trim()), child: const Text('Save')),
        ],
      ),
    );
  }

  Future<void> _tmdbKey(BuildContext context) async {
    final k = await _ask(context, 'TMDB key (API key or read token)', AppPrefs.i.tmdbKey);
    if (k == null || !context.mounted) return;
    if (k.isNotEmpty && !await tmdbWorks(k)) {
      if (context.mounted) toast(context, 'TMDB didn\'t take that key', icon: Icons.error_outline_rounded);
      return;
    }
    await AppPrefs.i.setTmdbKey(k);
    if (context.mounted) toast(context, k.isEmpty ? 'TMDB key taken off' : 'TMDB key works');
  }

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: Listenable.merge([Collections.i, AppPrefs.i]),
      builder: (context, _) {
        final cs = Collections.i.all;
        final n = cs.fold<int>(0, (s, c) => s + Collections.folders(c).length);
        return Scaffold(
          backgroundColor: Ink2.page,
          appBar: AppBar(backgroundColor: Ink2.bar, title: const Text('Collections'), actions: [
            IconButton(
              tooltip: 'Copy (for Nuvio or another phone)',
              icon: const Icon(Icons.copy_rounded),
              onPressed: () {
                Clipboard.setData(ClipboardData(text: Collections.i.copy()));
                toast(context, 'Collections copied');
              },
            ),
            IconButton(
              tooltip: 'Paste from Nuvio',
              icon: const Icon(Icons.content_paste_rounded),
              onPressed: () async {
                final t = (await Clipboard.getData('text/plain'))?.text ?? '';
                final why = await Collections.i.paste(t);
                if (context.mounted) toast(context, why ?? 'Collections added', icon: why == null ? Icons.check_circle_rounded : Icons.error_outline_rounded);
              },
            ),
          ]),
          body: ListView(padding: const EdgeInsets.fromLTRB(16, 4, 16, 60), children: [
            const Padding(
              padding: EdgeInsets.fromLTRB(4, 0, 4, 4),
              child: Text('From Nuvio: Profile → Collections → copy, then paste up here. They show on the Movies page; move them with Customize.',
                  style: TextStyle(color: Ink2.faint, fontSize: 13)),
            ),
            menuHead('Setup'),
            MenuGroup([
              MenuRow(
                lead: const [MenuIcon(Icons.key_rounded, Color(0xFF30D158))],
                title: 'TMDB key',
                sub: AppPrefs.i.tmdbKey.isEmpty
                    ? (Collections.i.needsTmdb ? 'Needed: some of your folders come from TMDB. Free at themoviedb.org → Settings → API.' : 'For folders built on TMDB. Free at themoviedb.org → Settings → API.')
                    : 'Set · goes to your TV with sync',
                trail: [
                  Icon(AppPrefs.i.tmdbKey.isEmpty ? Icons.error_outline_rounded : Icons.check_circle_rounded,
                      color: AppPrefs.i.tmdbKey.isEmpty ? const Color(0xFFFF9F0A) : const Color(0xFF30D158), size: 20),
                  const SizedBox(width: 6),
                  const Icon(Icons.chevron_right_rounded, color: Colors.white38),
                ],
                onTap: () => _tmdbKey(context),
              ),
              MenuRow(
                lead: [MenuIcon(Icons.add_rounded, Ink2.accent)],
                title: 'New collection',
                sub: 'A row of folders of your own on the Movies page',
                trail: const [Icon(Icons.chevron_right_rounded, color: Colors.white38)],
                onTap: () async {
                  final t = await _ask(context, 'New collection');
                  if (t != null && t.isNotEmpty) await Collections.i.add(t);
                },
              ),
            ]),
            // the starting ones, for a list of one's own that lacks some (the owner, 2026-12-26)
            FutureBuilder(
              future: Collections.i.missingStart(),
              builder: (context, got) => got.data == null || got.data!.isEmpty || AppPrefs.i.tmdbKey.isEmpty
                  ? const SizedBox.shrink()
                  : Padding(
                      padding: const EdgeInsets.only(top: 8),
                      child: MenuGroup([
                        MenuRow(
                          lead: const [MenuIcon(Icons.auto_awesome_rounded, Color(0xFFBF5AF2))],
                          title: 'Add Lumen\'s collections',
                          sub: [for (final c in got.data!) Collections.nameOf(c)].join(', '),
                          trail: const [Icon(Icons.add_rounded, color: Colors.white38)],
                          onTap: Collections.i.addStart,
                        ),
                      ]),
                    ),
            ),
            menuHead('Your collections · ${cs.length} · $n folders'),
            ReorderableListView(
              shrinkWrap: true,
              physics: const NeverScrollableScrollPhysics(),
              buildDefaultDragHandles: false,
              onReorder: Collections.i.move,
              children: [
                for (var k = 0; k < cs.length; k++)
                  Padding(
                    key: ValueKey(cs[k]['id']),
                    padding: const EdgeInsets.only(bottom: 8),
                    child: MenuGroup([
                      MenuRow(
                        lead: [
                          ReorderableDragStartListener(index: k, child: const Icon(Icons.drag_indicator_rounded, color: Colors.white38)),
                          const MenuIcon(Icons.collections_bookmark_rounded, Color(0xFFFF9F0A)),
                        ],
                        title: Collections.nameOf(cs[k]),
                        sub: '${Collections.folders(cs[k]).length} folders',
                        // into the collection, its name and its folders (the owner, 2026-12-13: the pencil only renamed
                        // it, and nobody would know to tap the row)
                        onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => _CollectionEdit(cs[k]))),
                        trail: [
                          MenuKey(Icons.edit_rounded, 'Edit', () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => _CollectionEdit(cs[k])))),
                          MenuKey(Icons.delete_outline_rounded, 'Delete', () => Collections.i.remove(cs[k]), red: true),
                        ],
                      ),
                    ]),
                  ),
              ],
            ),
          ]),
        );
      },
    );
  }
}

/// One collection's folders: open, take off, or add one from an add-on's catalog.
class _CollectionEdit extends StatelessWidget {
  final Map<String, dynamic> c;
  const _CollectionEdit(this.c);

  Future<void> _add(BuildContext context) async {
    final picked = await pickCatalog(context, 'Add a folder from a catalog');
    if (picked == null) return;
    await Collections.i.addFolder(c, picked.$2.name.isEmpty ? picked.$2.id : picked.$2.name, picked.$1, picked.$2);
  }

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: Collections.i,
      builder: (context, _) {
        final fs = Collections.folders(c);
        return Scaffold(
          backgroundColor: Ink2.page,
          // its name up top is where it's written (the owner, 2026-12-13: it showed twice)
          appBar: AppBar(backgroundColor: Ink2.bar, titleSpacing: 0, title: _NameBox(c)),
          floatingActionButton: FloatingActionButton.extended(
            backgroundColor: Ink2.accent,
            foregroundColor: Colors.black,
            onPressed: () => _add(context),
            icon: const Icon(Icons.add_rounded),
            label: const Text('Add folder'),
          ),
          body: ListView(padding: const EdgeInsets.fromLTRB(16, 4, 16, 100), children: [
            menuHead('Folders · ${fs.length}'),
            if (fs.isNotEmpty)
              MenuGroup(indent: 108, [
                for (var k = 0; k < fs.length; k++)
                  MenuRow(
                    lead: [
                      ClipRRect(
                        borderRadius: BorderRadius.circular(8),
                        child: SizedBox(
                          width: 82,
                          height: 46,
                          child: '${fs[k]['coverImageUrl'] ?? ''}'.isEmpty
                              ? Container(color: const Color(0xFF2A2A30), child: const Icon(Icons.folder_rounded, color: Colors.white38))
                              : netImage('${fs[k]['coverImageUrl']}', fit: BoxFit.cover, errorBuilder: (_, __, ___) => Container(color: const Color(0xFF2A2A30))),
                        ),
                      ),
                    ],
                    title: '${fs[k]['title'] ?? ''}'.trim().isEmpty ? '(no name)' : '${fs[k]['title']}',
                    sub: ((fs[k]['sources'] ?? []) as List).whereType<Map>().map(sourceLabel).join('\n'),
                    onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => FolderPage(fs[k]))),
                    trail: [
                      MenuKey(Icons.tune_rounded, 'Where it comes from', () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => FolderSources(fs[k])))),
                      MenuKey(Icons.delete_outline_rounded, 'Delete', () => Collections.i.removeFolder(c, k), red: true),
                    ],
                  ),
              ]),
          ]),
        );
      },
    );
  }
}

/// A collection's name, written right where it's edited, kept as it's typed.
class _NameBox extends StatefulWidget {
  final Map<String, dynamic> c;
  const _NameBox(this.c);
  @override
  State<_NameBox> createState() => _NameBoxState();
}

class _NameBoxState extends State<_NameBox> {
  late final box = TextEditingController(text: '${widget.c['title'] ?? ''}'.replaceAll('\u200e', ''));
  Timer? wait;

  void _keep() {
    wait?.cancel();
    if (box.text.trim() != '${widget.c['title'] ?? ''}'.trim()) Collections.i.rename(widget.c, box.text.trim());
  }

  @override
  void dispose() {
    _keep();
    box.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => TextField(
        controller: box,
        textCapitalization: TextCapitalization.words,
        style: const TextStyle(fontSize: 20, fontWeight: FontWeight.w700),
        decoration: const InputDecoration(
          hintText: 'Collection name',
          suffixIcon: Icon(Icons.edit_rounded, size: 20, color: Colors.white54),
          border: InputBorder.none,
          isDense: true,
        ),
        onChanged: (_) {
          wait?.cancel();
          wait = Timer(const Duration(milliseconds: 700), _keep);
        },
        onSubmitted: (_) => _keep(),
      );
}
