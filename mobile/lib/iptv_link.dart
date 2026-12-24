import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'addons.dart';
import 'collections.dart' show tmdbGet;
import 'details.dart';
import 'iptv_vod.dart';
import 'prefs.dart';
import 'vod_lang.dart';
import 'zoom_route.dart';

/// An IPTV film or series opened on Movies' own page (the owner, 2026-12-23: the big picture, the scores, the
/// story and the cast, as add-ons' titles have it): its IMDb id found once on TMDB by its clean name and year, and
/// kept; Play on that page then plays the IPTV's own copy (Lumen's catalog, the IPTV as the source).
class IptvLinks {
  IptvLinks._();
  static final i = IptvLinks._();

  /// IMDb id → the IPTV's id ("iptv:m:123"); and the IPTV's id → the IMDb id ('' when none was found).
  Map<String, String> _byImdb = {}, _found = {};
  bool _loaded = false;

  Future<void> _load() async {
    if (_loaded) return;
    _loaded = true;
    final p = await SharedPreferences.getInstance();
    try {
      _byImdb = Map<String, String>.from(jsonDecode(p.getString('iptv_by_imdb') ?? '{}') as Map);
      _found = Map<String, String>.from(jsonDecode(p.getString('iptv_imdb') ?? '{}') as Map);
    } catch (_) {}
  }

  Future<void> _save() async {
    final p = await SharedPreferences.getInstance();
    await p.setString('iptv_by_imdb', jsonEncode(_byImdb));
    await p.setString('iptv_imdb', jsonEncode(_found));
  }

  /// Its IMDb id ("tt…"), asked of TMDB once; null when TMDB has no such title or can't be asked.
  Future<String?> imdbFor(IptvItem t) async {
    await _load();
    final had = _found[t.metaId];
    if (had != null) return had.isEmpty ? null : had;
    if (AppPrefs.i.tmdbKey.isEmpty) return null;
    final tv = t.kind == 'series';
    try {
      final r = await tmdbGet(tv ? '/search/tv' : '/search/movie', {
        'query': t.clean,
        if (t.year.length >= 4) (tv ? 'first_air_date_year' : 'year'): t.year.substring(0, 4),
      });
      if (r.statusCode != 200) return null;
      final res = (jsonDecode(r.body) as Map)['results'];
      if (res is! List || res.isEmpty) {
        _found[t.metaId] = '';
        await _save();
        return null;
      }
      final x = await tmdbGet('/${tv ? 'tv' : 'movie'}/${(res.first as Map)['id']}/external_ids', {});
      final imdb = x.statusCode == 200 ? '${(jsonDecode(x.body) as Map)['imdb_id'] ?? ''}' : '';
      _found[t.metaId] = imdb.startsWith('tt') ? imdb : '';
      if (imdb.startsWith('tt')) _byImdb[imdb] = t.metaId;
      await _save();
      return imdb.startsWith('tt') ? imdb : null;
    } catch (_) {
      return null;
    }
  }

  /// The IPTV's own copies of what Play opens on a title's page, their addresses made now (never kept): the
  /// one in a kept language first, then the other versions, each its own source so the player's Sources lists
  /// them all (the owner, 2026-12-23: the other languages too); empty when the title isn't one of the IPTV's.
  Future<List<Source>> sourcesFor(Preview title, String videoId) async {
    await _load();
    final meta = _byImdb[title.id];
    if (meta == null && !AppPrefs.i.moviesAddonsOff) return const [];
    if (IptvVod.i.movies.isEmpty && IptvVod.i.series.isEmpty) await IptvVod.i.load();
    final series = title.type == 'series';
    final first = meta != null ? IptvVod.i.find(meta) : null;
    final all = <IptvItem>[if (first != null) first, ...copiesByName(title.name, series).where((x) => x != first)];
    final out = <Source>[];
    var asked = 0;
    for (final t in all.take(12)) {
      String? url;
      if (t.kind == 'movie') {
        url = IptvVod.i.address(t);
      } else {
        // "tt…:2:5": season 2, episode 5, found among the IPTV's own episodes of it (a few copies at most)
        if (asked++ >= 3) continue;
        final p = videoId.split(':');
        if (p.length < 3) continue;
        final season = p[p.length - 2], number = int.tryParse(p.last) ?? -1;
        final eps = (await IptvVod.i.info(t))['episodes'];
        final list = eps is Map ? eps['$season'] ?? eps[int.tryParse(season)] : null;
        if (list is! List) continue;
        for (final e in list) {
          if (e is Map && int.tryParse('${e['episode_num'] ?? ''}') == number) {
            url = IptvVod.i.address(t, episodeId: '${e['id']}', ext: '${e['container_extension'] ?? 'mp4'}');
            break;
          }
        }
      }
      if (url == null) continue;
      final lang = langNames[t.lang] ?? t.lang;
      out.add(Source('Your IPTV', {'name': 'Your IPTV', 'title': [if (lang.isNotEmpty) lang, t.name].join('\n'), 'url': url}));
    }
    return out;
  }
}

/// Every copy of a title the IPTV has, by its name with the year aside: a language kept first, then English, then the rest.
List<IptvItem> copiesByName(String name, bool series) {
  final want = vodKey(series ? 'series' : 'movie', name, '').split('|')[1];
  if (want.isEmpty) return const [];
  final kept = IptvLangs.i.kept;
  int rank(IptvItem t) {
    final l = t.lang;
    return kept.contains(l) ? 0 : (kept.isEmpty && l == 'EN') ? 0 : l == 'EN' ? 1 : l.isEmpty ? 2 : 3;
  }

  final got = [
    for (final t in series ? IptvVod.i.series : IptvVod.i.movies)
      if ((t.key0 ?? vodKey(t.kind, t.clean, t.year)).split('|').elementAtOrNull(1) == want) t,
  ];
  got.sort((a, b) => rank(a) - rank(b));
  return got;
}

/// The IPTV's copy of a title by its name, the year aside; a language kept first, then English, then any.
IptvItem? byName(String name, bool series) {
  final want = vodKey(series ? 'series' : 'movie', name, '').split('|')[1];
  if (want.isEmpty) return null;
  final kept = IptvLangs.i.kept;
  IptvItem? best;
  var bestRank = 9;
  for (final t in series ? IptvVod.i.series : IptvVod.i.movies) {
    final k = t.key0 ?? vodKey(t.kind, t.clean, t.year);
    final p = k.split('|');
    if (p.length < 2 || p[1] != want) continue;
    final l = t.lang;
    final r = kept.contains(l) ? 0 : (kept.isEmpty && l == 'EN') ? 0 : l == 'EN' ? 1 : l.isEmpty ? 2 : 3;
    if (r < bestRank) {
      best = t;
      bestRank = r;
      if (r == 0) break;
    }
  }
  return best;
}

/// An IPTV title opened: on Movies' own page when TMDB knows it, else on its own IPTV page.
Future<void> openIptvTitle(BuildContext context, IptvItem t, {List<IptvItem> copies = const []}) async {
  if (AppPrefs.i.tmdbKey.isEmpty) {
    await Navigator.of(context).push(MaterialPageRoute(builder: (_) => IptvTitlePage(t, copies: copies)));
    return;
  }
  showDialog<void>(context: context, barrierDismissible: false, builder: (_) => const Center(child: CircularProgressIndicator()));
  final imdb = await IptvLinks.i.imdbFor(t).timeout(const Duration(seconds: 8), onTimeout: () => null);
  if (!context.mounted) return;
  Navigator.of(context).pop();
  if (imdb == null) {
    await Navigator.of(context).push(MaterialPageRoute(builder: (_) => IptvTitlePage(t, copies: copies)));
    return;
  }
  await Navigator.of(context).push(ZoomRoute(
      builder: (_) => DetailsPage(Preview({'id': imdb, 'type': t.kind == 'series' ? 'series' : 'movie', 'name': t.clean, 'poster': t.poster, 'releaseInfo': t.year}))));
}
