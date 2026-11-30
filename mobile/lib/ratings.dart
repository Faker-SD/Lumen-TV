import 'dart:convert';

import 'package:http/http.dart' as http;

/// Ratings from MDBList with the owner's own key: IMDb, TMDB, Rotten Tomatoes, Metacritic, Popcorn, Letterboxd.
Future<Map<String, String>> mdblist(String key, String imdbId, String type) async {
  if (key.isEmpty || !imdbId.startsWith('tt')) return {};
  final kind = type == 'series' ? 'show' : 'movie';
  Map? j;
  for (final u in [
    Uri.https('api.mdblist.com', '/imdb/$kind/$imdbId', {'apikey': key}),
    Uri.https('mdblist.com', '/api/', {'apikey': key, 'i': imdbId}),
  ]) {
    try {
      final r = await http.get(u).timeout(const Duration(seconds: 12));
      if (r.statusCode != 200) continue;
      final x = jsonDecode(utf8.decode(r.bodyBytes));
      if (x is Map && x['ratings'] is List) {
        j = x;
        break;
      }
    } catch (_) {}
  }
  if (j == null) return {};
  final out = <String, String>{};
  String n(Object? v) {
    final d = v is num ? v.toDouble() : double.tryParse('$v');
    if (d == null || d <= 0) return '';
    return d == d.roundToDouble() ? '${d.toInt()}' : d.toStringAsFixed(1);
  }

  for (final x in j['ratings'] as List) {
    if (x is! Map) continue;
    final v = n(x['value']);
    if (v.isEmpty) continue;
    switch ('${x['source']}') {
      case 'imdb':
        out['IMDb'] = v;
      case 'tmdb':
        final d = double.tryParse(v) ?? 0;
        out['TMDB'] = d > 10 ? (d / 10).toStringAsFixed(1) : v;
      case 'tomatoes':
        out['RT'] = '$v%';
      case 'popcorn':
        out['Popcorn'] = '$v%';
      case 'metacritic':
        out['Metacritic'] = v;
      case 'letterboxd':
        out['Letterboxd'] = v;
    }
  }
  final cert = '${j['certification'] ?? ''}';
  if (cert.isNotEmpty && cert != 'null') out['Rated'] = cert;
  final country = '${j['country'] ?? ''}';
  if (country.isNotEmpty && country != 'null') out['Country'] = country.toUpperCase();
  return out;
}

/// Whether MDBList takes this key.
Future<bool> mdblistWorks(String key) async {
  try {
    final r = await http.get(Uri.https('api.mdblist.com', '/user', {'apikey': key})).timeout(const Duration(seconds: 12));
    if (r.statusCode == 200) {
      final j = jsonDecode(utf8.decode(r.bodyBytes));
      if (j is Map && j['error'] == null) return true;
    }
  } catch (_) {}
  return (await mdblist(key, 'tt0111161', 'movie')).isNotEmpty;
}

/// Whether YouTube takes this key (the cheapest ask there is).
Future<bool> youtubeWorks(String key) async {
  try {
    final r = await http
        .get(Uri.https('www.googleapis.com', '/youtube/v3/videos', {'part': 'id', 'id': 'dQw4w9WgXcQ', 'key': key}))
        .timeout(const Duration(seconds: 12));
    return r.statusCode == 200;
  } catch (_) {
    return false;
  }
}
