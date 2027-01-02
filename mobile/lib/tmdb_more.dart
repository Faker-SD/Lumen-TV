import 'dart:async';
import 'dart:convert';
import 'dart:ui' as ui;

import 'package:flutter/painting.dart';
import 'dart:ui' show PlatformDispatcher;

import 'package:shared_preferences/shared_preferences.dart';

import 'collections.dart' show tmdbGet;
import 'prefs.dart';

/// A film's or series' page filled in from TMDB with the owner's own key (Settings), as the app he showed
/// (the owner, 2026-12-16): its poster at full size, where else it streams, and its details.
class TmdbMore {
  /// The poster at TMDB's full size ('' when it has none): the one with no words on it first, as the app the owner
  /// showed uses (2026-12-17), the title being the logo under it.
  String poster = '';

  /// The title's logo (English), '' when TMDB has none.
  String logo = '';

  /// Where it streams in the owner's country (or the US): name and logo.
  final providers = <(String, String)>[];

  /// The details, in order: (label, value).
  final info = <(String, String)>[];

  /// The director (films) or creators (series), first in Cast & crew.
  final crew = <(String, String)>[];
}

final Map<String, Future<TmdbMore?>> _asked = {};

/// TMDB's details of an IMDb (tt…) or TMDB (tmdb:…) title; null without a key or when TMDB doesn't know it.
/// A title with neither id TMDB knows is looked up by its name and year.
Future<TmdbMore?> tmdbMore(String id, String type, {String name = '', String year = ''}) {
  final k = '$type|$id';
  final f = _asked[k] ??= _more(id, type, name, year);
  // nothing found (no key yet, TMDB not answering) is asked again next time (the owner, 2026-12-17: his key was put in
  // and the pages stayed as before)
  f.then((x) {
    if (x == null && identical(_asked[k], f)) _asked.remove(k);
  });
  return f;
}

/// TMDB's own number for a title, found once (kept on the phone).
final Map<String, Future<String>> _ids = {};

/// The same, for who only has the id.
Future<String> tmdbNumber(String id, String type) => _tmdbId(id, type, '', '');

Future<String> _tmdbId(String id, String type, String name, String year) {
  final k = '$type|$id';
  final f = _ids[k] ??= _findId(id, type, name, year);
  f.then((x) {
    if (x.isEmpty && identical(_ids[k], f)) _ids.remove(k);
  });
  return f;
}

Future<String> _findId(String id, String type, String name, String year) async {
  if (id.startsWith('tmdb:')) return id.substring(5).split(':').first;
  final p = await SharedPreferences.getInstance();
  final kept = p.getString('tmdbid|$type|$id') ?? '';
  if (kept.isNotEmpty) return kept;
  final tv = type == 'series';
  var tmdb = '';
  try {
    if (RegExp(r'^tt\d+$').hasMatch(id)) {
      final r = await tmdbGet('/find/$id', {'external_source': 'imdb_id'});
      if (r.statusCode == 200) {
        final j = jsonDecode(utf8.decode(r.bodyBytes)) as Map;
        final l = (j[tv ? 'tv_results' : 'movie_results'] as List?) ?? const [];
        if (l.isNotEmpty) tmdb = '${(l.first as Map)['id']}';
      }
    }
    if (tmdb.isEmpty && name.isNotEmpty) {
      final y = RegExp(r'\d{4}').firstMatch(year)?.group(0) ?? '';
      final r = await tmdbGet('/search/${tv ? 'tv' : 'movie'}', {'query': name, if (y.isNotEmpty) (tv ? 'first_air_date_year' : 'year'): y});
      if (r.statusCode == 200) {
        final l = ((jsonDecode(utf8.decode(r.bodyBytes)) as Map)['results'] as List?) ?? const [];
        if (l.isNotEmpty) tmdb = '${(l.first as Map)['id']}';
      }
    }
  } catch (_) {}
  if (tmdb.isNotEmpty) p.setString('tmdbid|$type|$id', tmdb);
  return tmdb;
}

/// The page's picture alone, asked by itself (a small answer, not the whole of its details) and kept on the phone:
/// TMDB's poster with no words at w780, '' when there's none (the owner, 2026-12-18: the dark moment was too long).
final Map<String, Future<String>> _pics = {};

Future<String> tmdbPicture(String id, String type, {String name = '', String year = ''}) {
  if (AppPrefs.i.tmdbKey.isEmpty || id.isEmpty) return Future.value('');
  final k = '$type|$id';
  final f = _pics[k] ??= _picture(id, type, name, year);
  f.then((x) {
    if (x.isEmpty && identical(_pics[k], f)) _pics.remove(k);
  });
  return f;
}

Future<String> _picture(String id, String type, String name, String year) async {
  final p = await SharedPreferences.getInstance();
  final kept = p.getString('tmdbpic|$type|$id') ?? '';
  if (kept.isNotEmpty) return kept;
  try {
    final tmdb = await _tmdbId(id, type, name, year);
    if (tmdb.isEmpty) return '';
    final r = await tmdbGet('/${type == 'series' ? 'tv' : 'movie'}/$tmdb/images', {'include_image_language': 'null,en'});
    if (r.statusCode != 200) return '';
    final im = jsonDecode(utf8.decode(r.bodyBytes)) as Map;
    final out = _bestPoster(im);
    if (out.isNotEmpty) p.setString('tmdbpic|$type|$id', out);
    return out;
  } catch (_) {
    return '';
  }
}

String _bestPoster(Map im) {
  List<Map> best(Object? l, String? lang) => [for (final e in (l as List?) ?? const []) if (e is Map && e['iso_639_1'] == lang) e]
    ..sort((a, b) => ((b['vote_average'] as num?) ?? 0).compareTo((a['vote_average'] as num?) ?? 0));
  final bare = best(im['posters'], null);
  // the largest there is (the owner, 2026-12-22: the best resolution in the spotlight)
  if (bare.isNotEmpty) return 'https://image.tmdb.org/t/p/original${bare.first['file_path']}';
  final en = best(im['posters'], 'en');
  if (en.isNotEmpty) return 'https://image.tmdb.org/t/p/original${en.first['file_path']}';
  return '';
}

Future<TmdbMore?> _more(String id, String type, String name, String year) async {
  if (AppPrefs.i.tmdbKey.isEmpty) return null;
  final tv = type == 'series';
  try {
    var tmdb = await _tmdbId(id, type, name, year);
    if (tmdb.isEmpty) return null;
    final r = await tmdbGet('/${tv ? 'tv' : 'movie'}/$tmdb', {'append_to_response': 'credits,watch/providers,images', 'include_image_language': 'null,en'});
    if (r.statusCode != 200) return null;
    final j = jsonDecode(utf8.decode(r.bodyBytes)) as Map;
    final out = TmdbMore();
    final pp = '${j['poster_path'] ?? ''}';
    if (pp.isNotEmpty) out.poster = 'https://image.tmdb.org/t/p/w780$pp';
    final im = (j['images'] as Map?) ?? const {};
    List<Map> best(Object? l, String? lang) {
      final x = [for (final e in (l as List?) ?? const []) if (e is Map && e['iso_639_1'] == lang) e]
        ..sort((a, b) => ((b['vote_average'] as num?) ?? 0).compareTo((a['vote_average'] as num?) ?? 0));
      return x;
    }

    final bare = best(im['posters'], null);
    if (bare.isNotEmpty) out.poster = 'https://image.tmdb.org/t/p/w780${bare.first['file_path']}';
    final logos = best(im['logos'], 'en');
    if (logos.isNotEmpty) out.logo = 'https://image.tmdb.org/t/p/original${logos.first['file_path']}';

    // where it streams: the owner's country first, else the US
    final all = ((j['watch/providers'] as Map?)?['results'] as Map?) ?? const {};
    final here = PlatformDispatcher.instance.locale.countryCode ?? '';
    final at = (all[here] ?? all['US']) as Map?;
    final seen = <String>{};
    for (final k in const ['flatrate', 'free', 'ads']) {
      for (final p in (at?[k] as List?) ?? const []) {
        if (p is Map && seen.add('${p['provider_name']}')) {
          out.providers.add(('${p['provider_name']}', p['logo_path'] == null ? '' : 'https://image.tmdb.org/t/p/w154${p['logo_path']}'));
        }
      }
    }

    String names(List? l, {bool Function(Map)? where}) =>
        [for (final x in l ?? const []) if (x is Map && (where == null || where(x))) '${x['name']}'].toSet().take(4).join(', ');
    final crew = ((j['credits'] as Map?)?['crew'] as List?) ?? const [];
    final cast = ((j['credits'] as Map?)?['cast'] as List?) ?? const [];
    String face(Map x) => x['profile_path'] == null ? '' : 'https://image.tmdb.org/t/p/w185${x['profile_path']}';
    if (tv) {
      for (final x in (j['created_by'] as List?) ?? const []) {
        if (x is Map) out.crew.add(('${x['name']}', face(x)));
      }
    } else {
      for (final x in crew) {
        if (x is Map && x['job'] == 'Director') out.crew.add(('${x['name']}', face(x)));
      }
    }
    final directors = tv ? names(j['created_by'] as List?) : names(crew, where: (x) => x['job'] == 'Director');
    final writers = names(crew, where: (x) => x['department'] == 'Writing');
    final producers = names(crew, where: (x) => x['job'] == 'Producer');
    final released = '${j[tv ? 'first_air_date' : 'release_date'] ?? ''}';
    final mins = tv ? (((j['episode_run_time'] as List?) ?? const []).firstOrNull as num?)?.toInt() ?? 0 : (j['runtime'] as num?)?.toInt() ?? 0;
    final revenue = (j['revenue'] as num?)?.toInt() ?? 0;
    final budget = (j['budget'] as num?)?.toInt() ?? 0;
    void add(String k, String v) {
      if (v.trim().isNotEmpty && v != 'null') out.info.add((k, v.trim()));
    }

    add('Original title', '${j[tv ? 'original_name' : 'original_title'] ?? ''}' == '${j[tv ? 'name' : 'title'] ?? ''}' ? '' : '${j[tv ? 'original_name' : 'original_title'] ?? ''}');
    add(tv ? 'Created by' : 'Director', directors);
    add('Writers', writers);
    add('Producers', producers);
    add('Starring', names(cast.take(4).toList()));
    add('Genres', names(j['genres'] as List?));
    add(tv ? 'First aired' : 'Release date', _date(released));
    if (tv) {
      add('Seasons', '${j['number_of_seasons'] ?? ''}');
      add('Episodes', '${j['number_of_episodes'] ?? ''}');
      add('Status', '${j['status'] ?? ''}');
      add('Network', names(j['networks'] as List?));
    }
    if (mins > 0) add('Runtime', mins >= 60 ? '${mins ~/ 60}h ${mins % 60}m' : '${mins}m');
    add('Original language', _language('${j['original_language'] ?? ''}', j['spoken_languages'] as List?));
    add('Production countries', names(j['production_countries'] as List?));
    add('Studios', names(j['production_companies'] as List?));
    if (budget > 0) add('Budget', _money(budget));
    if (revenue > 0) add('Revenue', _money(revenue));
    return out;
  } catch (_) {
    return null;
  }
}

String _date(String d) {
  final p = d.split('-');
  if (p.length != 3) return d;
  const m = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
  final k = (int.tryParse(p[1]) ?? 0) - 1;
  if (k < 0 || k > 11) return d;
  return '${m[k]} ${int.tryParse(p[2]) ?? p[2]}, ${p[0]}';
}

String _language(String code, List? spoken) {
  for (final x in spoken ?? const []) {
    if (x is Map && x['iso_639_1'] == code) return '${x['english_name'] ?? x['name'] ?? code}';
  }
  return code.toUpperCase();
}

/// $16,500,000
String _money(int n) {
  final s = '$n';
  final b = StringBuffer(r'$');
  for (var k = 0; k < s.length; k++) {
    if (k > 0 && (s.length - k) % 3 == 0) b.write(',');
    b.write(s[k]);
  }
  return b.toString();
}

/// A picture's colour, dark, for the page behind it (the app the owner showed is blue behind a blue poster).
final Map<String, Future<Color?>> _tints = {};
Future<Color?> tintOf(String url) => _tints[url] ??= _tint(url);

Future<Color?> _tint(String url) async {
  try {
    final c = Completer<ui.Image>();
    final s = ResizeImage(NetworkImage(url), width: 12).resolve(ImageConfiguration.empty);
    late ImageStreamListener l;
    l = ImageStreamListener((i, _) {
      if (!c.isCompleted) c.complete(i.image);
      s.removeListener(l);
    }, onError: (e, _) {
      if (!c.isCompleted) c.completeError(e);
      s.removeListener(l);
    });
    s.addListener(l);
    final img = await c.future.timeout(const Duration(seconds: 8));
    final d = await img.toByteData(format: ui.ImageByteFormat.rawRgba);
    if (d == null) return null;
    var r = 0, g = 0, b = 0, n = 0;
    // the lower half: where the page goes on from the picture
    for (var k = d.lengthInBytes ~/ 2; k + 3 < d.lengthInBytes; k += 4) {
      r += d.getUint8(k);
      g += d.getUint8(k + 1);
      b += d.getUint8(k + 2);
      n++;
    }
    if (n == 0) return null;
    final h = HSLColor.fromColor(Color.fromARGB(255, r ~/ n, g ~/ n, b ~/ n));
    return h.withLightness(0.14).withSaturation((h.saturation * 0.7).clamp(0.0, 0.5)).toColor();
  } catch (_) {
    return null;
  }
}
