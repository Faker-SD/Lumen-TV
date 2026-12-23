import 'dart:convert';
import 'dart:io';

import 'package:flutter/foundation.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;
import 'package:path_provider/path_provider.dart';

import 'addons.dart';
import 'home.dart' show PosterCard;
import 'iptv_library.dart';
import 'livetv.dart' show liveAgent;
import 'looks.dart';
import 'player.dart';
import 'prefs.dart';
import 'store.dart';
import 'ui.dart';
import 'net_image.dart';
import 'vod_lang.dart';

/// The IPTV list's own movies and series (an Xtream list's VOD), as rows in Movies (owner, 2026-12-01).
/// Read once a day and kept on the phone; a title's address (it holds the password) is made only to play it.
class IptvItem {
  final int list;
  final String kind, id, name, poster, cat, ext, rating, year, plot;
  final int added;
  /// Its place in the provider's own list (Provider order).
  final int order;
  /// What its name says, read once in the list's isolate (readVod), and the key its copies share.
  (String, String, List<String>)? pre;
  String? key0;
  IptvItem(this.list, this.kind, this.id, this.name, this.poster, this.cat, this.ext, this.rating, this.year, this.plot, this.added, [this.order = 0]);

  /// The id Continue watching keeps: no address, no login.
  String get metaId => 'iptv:${kind == 'series' ? 's' : 'm'}:$id';

  Preview get preview => Preview({'id': metaId, 'type': kind == 'series' ? 'series' : 'movie', 'name': name, 'poster': poster, 'releaseInfo': year, 'description': plot});
}

class IptvVod extends ChangeNotifier {
  IptvVod._();
  static final i = IptvVod._();

  List<IptvItem> movies = [], series = [];
  Map<String, String> movieCats = {}, seriesCats = {};
  bool loading = false;
  String? trouble;
  String _for = '';

  static bool isIptv(String metaId) => metaId.startsWith('iptv:');

  List<Map<String, dynamic>> get _lists => Store.i.lists.where((l) => '${l['kind']}' == 'xtream').toList();

  String _api(Map l) => '${l['url']}/player_api.php?username=${Uri.encodeComponent('${l['user']}')}&password=${Uri.encodeComponent('${l['pass']}')}';

  static String _hash(String s) {
    var h = 0x811c9dc5;
    for (final c in utf8.encode(s)) {
      h = ((h ^ c) * 0x01000193) & 0xffffffff;
    }
    return h.toRadixString(16);
  }

  Future<File> _file(Map l, String part) async {
    final d = Directory('${(await getApplicationSupportDirectory()).path}/vod');
    await d.create(recursive: true);
    return File('${d.path}/${_hash('${l['url']}|${l['user']}')}.$part');
  }

  Future<List<int>?> _get(Uri u) async {
    try {
      final r = await http.get(u, headers: const {'User-Agent': liveAgent}).timeout(const Duration(seconds: 60));
      return r.statusCode == 200 ? r.bodyBytes : null;
    } catch (_) {
      return null;
    }
  }

  /// One part of a list (vod_categories, vod_streams, series_categories, series): the copy kept here when it's
  /// under a day old, else asked again (one at a time: gentle on the server).
  Future<List<int>?> _part(Map l, String action, bool again) async {
    final f = await _file(l, action);
    if (!again && await f.exists() && DateTime.now().difference(await f.lastModified()) < const Duration(hours: 24)) return f.readAsBytes();
    final b = await _get(Uri.parse('${_api(l)}&action=get_$action'));
    if (b != null && b.length > 2) {
      await f.writeAsBytes(b, flush: true);
      return b;
    }
    return await f.exists() ? f.readAsBytes() : null;
  }

  Future<void> load({bool again = false}) async {
    if (!AppPrefs.i.iptvMovies && !AppPrefs.i.moviesAddonsOff) return;
    final key = _lists.map((l) => '${l['url']}|${l['user']}').join(',');
    if (loading || (!again && key == _for && (movies.isNotEmpty || series.isNotEmpty))) return;
    _for = key;
    loading = true;
    trouble = null;
    notifyListeners();
    final m = <IptvItem>[], s = <IptvItem>[];
    final mc = <String, String>{}, sc = <String, String>{};
    final ls = _lists;
    for (var n = 0; n < ls.length; n++) {
      final l = ls[n];
      final k = Store.i.lists.indexOf(l);
      final got = <List<int>?>[];
      for (final a in ['vod_categories', 'vod_streams', 'series_categories', 'series']) {
        got.add(await _part(l, a, again));
      }
      final r = await compute(_parse, <Object?>[k, ...got]);
      m.addAll(r.$1);
      s.addAll(r.$2);
      mc.addAll(r.$3);
      sc.addAll(r.$4);
    }
    // the categories left out when the list was added (Choose categories): not loaded into Movies
    final off = ((await SharedPreferences.getInstance()).getStringList('iptv_cats_off') ?? const <String>[]).toSet();
    if (off.isNotEmpty) {
      m.removeWhere((x) => off.contains('m:${mc[x.cat] ?? ''}'));
      s.removeWhere((x) => off.contains('s:${sc[x.cat] ?? ''}'));
    }
    m.sort((a, b) => b.added - a.added);
    s.sort((a, b) => b.added - a.added);
    movies = m;
    series = s;
    movieCats = mc;
    seriesCats = sc;
    loading = false;
    if (ls.isEmpty) {
      trouble = 'Movies from your IPTV need a list with a server, user and password (Xtream).';
    } else if (m.isEmpty && s.isEmpty) {
      trouble = 'Your IPTV list answered with no movies or series.';
    }
    notifyListeners();
  }

  IptvItem? find(String metaId) {
    final p = metaId.split(':');
    if (p.length < 3) return null;
    final l = p[1] == 's' ? series : movies;
    for (final x in l) {
      if (x.id == p[2]) return x;
    }
    return null;
  }

  Map? _list(IptvItem t) => t.list >= 0 && t.list < Store.i.lists.length ? Store.i.lists[t.list] : null;

  /// A movie's or an episode's address, made now to play it (never kept or shown).
  String? address(IptvItem t, {String? episodeId, String? ext}) {
    final l = _list(t);
    if (l == null) return null;
    final u = Uri.encodeComponent('${l['user']}'), pw = Uri.encodeComponent('${l['pass']}');
    return t.kind == 'series' ? '${l['url']}/series/$u/$pw/$episodeId.${ext ?? 'mp4'}' : '${l['url']}/movie/$u/$pw/${t.id}.${t.ext.isEmpty ? 'mp4' : t.ext}';
  }

  /// A title's details: a movie's plot, picture and length; a series' seasons and episodes.
  Future<Map<String, dynamic>> info(IptvItem t) async {
    final l = _list(t);
    if (l == null) return {};
    final b = await _get(Uri.parse(t.kind == 'series' ? '${_api(l)}&action=get_series_info&series_id=${t.id}' : '${_api(l)}&action=get_vod_info&vod_id=${t.id}'));
    if (b == null) return {};
    try {
      final j = jsonDecode(utf8.decode(b, allowMalformed: true));
      return j is Map<String, dynamic> ? j : {};
    } catch (_) {
      return {};
    }
  }
}

(List<IptvItem>, List<IptvItem>, Map<String, String>, Map<String, String>) _parse(List<Object?> a) {
  final k = a[0] as int;
  List arr(Object? b) {
    if (b == null) return const [];
    try {
      final j = jsonDecode(utf8.decode(b as List<int>, allowMalformed: true));
      return j is List ? j : const [];
    } catch (_) {
      return const [];
    }
  }

  Map<String, String> cats(Object? b) => {
        for (final c in arr(b))
          if (c is Map) '${c['category_id']}': '${c['category_name'] ?? ''}'.trim(),
      };
  int whole(Object? v) => int.tryParse('${v ?? ''}') ?? 0;
  String year(Map x) {
    final y = '${x['year'] ?? ''}';
    if (RegExp(r'^\d{4}$').hasMatch(y)) return y;
    final r = RegExp(r'(19|20)\d\d').firstMatch('${x['releaseDate'] ?? x['release_date'] ?? ''}');
    return r?.group(0) ?? '';
  }

  final mc = cats(a[1]), sc = cats(a[3]);
  final m = <IptvItem>[
    for (final (i, x) in arr(a[2]).indexed)
      if (x is Map && '${x['stream_id'] ?? ''}'.isNotEmpty)
        IptvItem(k, 'movie', '${x['stream_id']}', '${x['name'] ?? ''}'.trim(), '${x['stream_icon'] ?? ''}', '${x['category_id'] ?? ''}',
            '${x['container_extension'] ?? ''}', '${x['rating'] ?? ''}', year(x), '', whole(x['added']), k * 10000000 + i),
  ];
  final s = <IptvItem>[
    for (final (i, x) in arr(a[4]).indexed)
      if (x is Map && '${x['series_id'] ?? ''}'.isNotEmpty)
        IptvItem(k, 'series', '${x['series_id']}', '${x['name'] ?? ''}'.trim(), '${x['cover'] ?? ''}', '${x['category_id'] ?? ''}', '',
            '${x['rating'] ?? ''}', year(x), '${x['plot'] ?? ''}', whole(x['last_modified']), k * 10000000 + i),
  ];
  // every name read here, off the screen: the language, clean name and marks, and the copies' key
  for (final t in m) {
    t.pre = readVod(t.name, mc[t.cat] ?? '');
    t.key0 = vodKey(t.kind, t.pre!.$2, t.year);
  }
  for (final t in s) {
    t.pre = readVod(t.name, sc[t.cat] ?? '');
    t.key0 = vodKey(t.kind, t.pre!.$2, t.year);
  }
  return (m, s, mc, sc);
}

/// Movies' row of the IPTV's movies or series: the newest first, See all for every one by category.
class IptvRow extends StatelessWidget {
  final String kind;
  final String title;
  const IptvRow(this.kind, this.title, {super.key});

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: IptvVod.i,
        builder: (context, _) {
          final v = IptvVod.i;
          final l = kind == 'series' ? v.series : v.movies;
          if (l.isEmpty && !v.loading) return const SizedBox.shrink();
          return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(20, 20, 8, 6),
              child: Row(children: [
                Expanded(child: Text(title, style: const TextStyle(fontSize: 19, fontWeight: FontWeight.w700))),
                if (l.isNotEmpty)
                  TextButton(
                    onPressed: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => IptvLibrary(kind: kind, page: true))),
                    child: const Text('See all'),
                  ),
              ]),
            ),
            SizedBox(
              height: Looks.i.rowH,
              child: l.isEmpty
                  ? const Center(child: CircularProgressIndicator())
                  : ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 16), children: [
                      for (final t in l.take(40)) PosterCard(t.preview, sub: t.year, onTap: () => openIptv(context, t)),
                    ]),
            ),
          ]);
        },
      );
}

void openIptv(BuildContext context, IptvItem t) => Navigator.of(context).push(MaterialPageRoute(builder: (_) => IptvTitlePage(t)));

/// Every IPTV movie or series: search, a category to choose, a grid.
class IptvBrowsePage extends StatefulWidget {
  final String kind;
  const IptvBrowsePage(this.kind, {super.key});
  @override
  State<IptvBrowsePage> createState() => _IptvBrowsePageState();
}

class _IptvBrowsePageState extends State<IptvBrowsePage> {
  String cat = '', q = '';

  @override
  Widget build(BuildContext context) {
    final v = IptvVod.i;
    final all = widget.kind == 'series' ? v.series : v.movies;
    final cats = widget.kind == 'series' ? v.seriesCats : v.movieCats;
    final used = all.map((t) => t.cat).toSet();
    final shown = all.where((t) => (cat.isEmpty || t.cat == cat) && (q.isEmpty || t.name.toLowerCase().contains(q))).toList();
    return Scaffold(
      backgroundColor: Colors.black,
      appBar: AppBar(
        backgroundColor: Colors.black,
        title: TextField(
          decoration: InputDecoration(hintText: widget.kind == 'series' ? 'Search your IPTV\'s series' : 'Search your IPTV\'s movies', border: InputBorder.none),
          onChanged: (s) => setState(() => q = s.trim().toLowerCase()),
        ),
      ),
      body: Column(children: [
        SizedBox(
          height: 48,
          child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 12), children: [
            for (final e in [const MapEntry('', 'All'), ...cats.entries.where((e) => used.contains(e.key))])
              Padding(
                padding: const EdgeInsets.symmetric(horizontal: 4, vertical: 6),
                child: ChoiceChip(label: Text(e.value), selected: cat == e.key, onSelected: (_) => setState(() => cat = e.key)),
              ),
          ]),
        ),
        Expanded(
          child: shown.isEmpty
              ? const Center(child: Text('Nothing here.', style: TextStyle(color: Ink2.soft)))
              : GridView.builder(
                  padding: const EdgeInsets.fromLTRB(12, 8, 12, 60),
                  gridDelegate: const SliverGridDelegateWithMaxCrossAxisExtent(maxCrossAxisExtent: 140, childAspectRatio: 0.52, mainAxisSpacing: 4, crossAxisSpacing: 4),
                  itemCount: shown.length,
                  itemBuilder: (context, n) => PosterCard(shown[n].preview, sub: shown[n].year, onTap: () => openIptv(context, shown[n])),
                ),
        ),
      ]),
    );
  }
}

/// An IPTV title: its picture and story, Play (or Resume) for a movie, seasons and episodes for a series.
class IptvTitlePage extends StatefulWidget {
  final IptvItem t;
  /// Its other copies (other languages, other qualities), this one among them: Versions (2026-12-23).
  final List<IptvItem> copies;
  const IptvTitlePage(this.t, {super.key, this.copies = const []});
  @override
  State<IptvTitlePage> createState() => _IptvTitlePageState();
}

class _IptvTitlePageState extends State<IptvTitlePage> {
  Map<String, dynamic>? info;
  String season = '';

  @override
  void initState() {
    super.initState();
    IptvVod.i.info(widget.t).then((j) {
      if (!mounted) return;
      setState(() {
        info = j;
        final eps = j['episodes'];
        if (eps is Map && eps.isNotEmpty) season = '${eps.keys.first}';
      });
    });
  }

  Progress? _left(String videoId) {
    for (final p in Store.i.going) {
      if (p.videoId == videoId) return p;
    }
    return null;
  }

  void _play(String videoId, String url, {String what = '', int startMs = 0}) {
    final t = widget.t;
    Navigator.of(context).push(MaterialPageRoute(
        builder: (_) => PlayerPage(
              title: t.preview,
              videoId: videoId,
              what: what,
              startMs: startMs,
              sources: [Source('Your IPTV', {'name': 'Your IPTV', 'title': t.name, 'url': url})],
            )));
  }

  @override
  Widget build(BuildContext context) {
    final t = widget.t;
    final j = info ?? const {};
    final m = j['info'] is Map ? j['info'] as Map : const {};
    final plot = '${m['plot'] ?? m['description'] ?? t.plot}'.trim();
    final back = m['backdrop_path'] is List && (m['backdrop_path'] as List).isNotEmpty ? '${(m['backdrop_path'] as List).first}' : '${m['cover_big'] ?? m['movie_image'] ?? t.poster}';
    final eps = j['episodes'] is Map ? j['episodes'] as Map : const {};
    final ext = j['movie_data'] is Map ? '${(j['movie_data'] as Map)['container_extension'] ?? ''}' : '';
    final left = t.kind == 'movie' ? _left(t.metaId) : null;
    return Scaffold(
      backgroundColor: Colors.black,
      appBar: AppBar(backgroundColor: Colors.transparent),
      extendBodyBehindAppBar: true,
      body: ListView(padding: EdgeInsets.zero, children: [
        AspectRatio(
          aspectRatio: 16 / 9,
          child: Stack(fit: StackFit.expand, children: [
            if (back.isNotEmpty) netImage(sharp(back), fit: BoxFit.cover, errorBuilder: (_, __, ___) => const SizedBox.shrink()),
            const DecoratedBox(decoration: BoxDecoration(gradient: LinearGradient(begin: Alignment.topCenter, end: Alignment.bottomCenter, colors: [Colors.transparent, Colors.black]))),
          ]),
        ),
        Padding(
          padding: const EdgeInsets.fromLTRB(20, 0, 20, 8),
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            // its language and what the name says (MULTI, 4K…), then its clean name, the provider's own under it
            if (t.lang.isNotEmpty || t.tags.isNotEmpty)
              Padding(
                padding: const EdgeInsets.only(bottom: 8),
                child: Wrap(spacing: 6, children: [
                  for (final x in [if (t.lang.isNotEmpty) t.lang, ...t.tags.where((x) => x != t.lang)])
                    Container(
                      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
                      decoration: BoxDecoration(border: Border.all(color: Colors.white38), borderRadius: BorderRadius.circular(6)),
                      child: Text(x, style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 12)),
                    ),
                ]),
              ),
            Text(t.clean, style: const TextStyle(fontSize: 28, fontWeight: FontWeight.w800, letterSpacing: -0.5)),
            if (t.clean != t.name.trim()) Padding(padding: const EdgeInsets.only(top: 4), child: Text(t.name, style: TextStyle(color: Ink2.accent, fontWeight: FontWeight.w600))),
            const SizedBox(height: 6),
            Text([if (t.year.isNotEmpty) t.year, if ('${m['genre'] ?? ''}'.isNotEmpty) '${m['genre']}', if ('${m['duration'] ?? ''}'.isNotEmpty) '${m['duration']}', 'From your IPTV'].join('  ·  '),
                style: const TextStyle(color: Ink2.soft)),
            if (t.kind == 'movie') ...[
              const SizedBox(height: 16),
              Row(children: [
                Expanded(
                  child: FilledButton.icon(
                    style: FilledButton.styleFrom(backgroundColor: Ink2.accent, foregroundColor: Colors.white, minimumSize: const Size(0, 50)),
                    onPressed: () {
                      final url = IptvVod.i.address(t, ext: ext.isEmpty ? null : ext);
                      if (url != null) _play(t.metaId, url, startMs: left?.posMs ?? 0);
                    },
                    icon: const Icon(Icons.play_arrow_rounded),
                    label: Text(left != null && left.posMs > 0 ? 'Resume' : 'Play', style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 16)),
                  ),
                ),
              ]),
            ],
            if (widget.copies.length > 1)
              Padding(
                padding: const EdgeInsets.only(top: 12),
                child: OutlinedButton.icon(
                  style: OutlinedButton.styleFrom(foregroundColor: Colors.white, side: const BorderSide(color: Colors.white24), minimumSize: const Size(0, 46), shape: const StadiumBorder()),
                  onPressed: () => versionsSheet(context, t, widget.copies),
                  icon: const Icon(Icons.layers_rounded),
                  label: Text('Versions (${widget.copies.length})', style: const TextStyle(fontWeight: FontWeight.w700)),
                ),
              ),
            if (plot.isNotEmpty) Padding(padding: const EdgeInsets.only(top: 16), child: Text(plot, style: const TextStyle(fontSize: 15, height: 1.4))),
            if ('${m['cast'] ?? ''}'.isNotEmpty) Padding(padding: const EdgeInsets.only(top: 12), child: Text('Cast: ${m['cast']}', style: const TextStyle(color: Ink2.soft))),
            if (info == null) const Padding(padding: EdgeInsets.all(30), child: Center(child: CircularProgressIndicator())),
          ]),
        ),
        if (t.kind == 'series' && eps.isNotEmpty) ...[
          SizedBox(
            height: 48,
            child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 16), children: [
              for (final s in eps.keys)
                Padding(
                  padding: const EdgeInsets.only(right: 8, top: 6, bottom: 6),
                  child: ChoiceChip(label: Text('Season $s'), selected: season == '$s', onSelected: (_) => setState(() => season = '$s')),
                ),
            ]),
          ),
          for (final e in (eps[season] is List ? eps[season] as List : const []))
            if (e is Map)
              Builder(builder: (context) {
                final id = '${e['id'] ?? ''}';
                final vid = '${t.metaId}:$id';
                final p = _left(vid);
                final what = 'S$season E${e['episode_num'] ?? ''}';
                return ListTile(
                  contentPadding: const EdgeInsets.symmetric(horizontal: 20, vertical: 2),
                  leading: Text('${e['episode_num'] ?? ''}', style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w700, color: Ink2.soft)),
                  title: Text('${e['title'] ?? what}', maxLines: 2),
                  subtitle: p != null ? Text(p.left, style: TextStyle(color: Ink2.accent)) : null,
                  trailing: const Icon(Icons.play_circle_outline_rounded),
                  onTap: () {
                    final url = IptvVod.i.address(t, episodeId: id, ext: '${e['container_extension'] ?? 'mp4'}');
                    if (url != null) _play(vid, url, what: '$what · ${e['title'] ?? ''}', startMs: p?.posMs ?? 0);
                  },
                );
              }),
        ],
        const SizedBox(height: 60),
      ]),
    );
  }
}


/// A title's copies: language, what its name says (4K, MULTI…), year and category; recommended first (the preferred
/// language, then the clearest), or by language, or the newest (the owner's picture, 2026-12-23).
Future<void> versionsSheet(BuildContext context, IptvItem now, List<IptvItem> copies) => showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      backgroundColor: const Color(0xFF141416),
      shape: const RoundedRectangleBorder(borderRadius: BorderRadius.vertical(top: Radius.circular(24))),
      builder: (c) => _Versions(now, copies),
    );

class _Versions extends StatefulWidget {
  final IptvItem now;
  final List<IptvItem> copies;
  const _Versions(this.now, this.copies);
  @override
  State<_Versions> createState() => _VersionsState();
}

class _VersionsState extends State<_Versions> {
  String by = 'rec';

  static int _sharp(IptvItem t) => t.tags.contains('4K') || t.tags.contains('UHD') ? 3 : t.tags.contains('FHD') || t.tags.contains('1080P') ? 2 : 1;

  @override
  Widget build(BuildContext context) {
    final l = [...widget.copies];
    switch (by) {
      case 'lang':
        l.sort((a, b) => a.lang.compareTo(b.lang));
      case 'new':
        l.sort((a, b) => b.added - a.added);
      case 'sharp':
        l.sort((a, b) => _sharp(b) - _sharp(a));
    }
    return SafeArea(
      child: SizedBox(
        height: MediaQuery.of(context).size.height * 0.75,
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(20, 18, 20, 10),
            child: Text('Versions of ${widget.now.clean}', style: const TextStyle(fontSize: 22, fontWeight: FontWeight.w800)),
          ),
          SizedBox(
            height: 44,
            child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 16), children: [
              for (final (id, name) in const [('rec', 'Recommended'), ('sharp', 'Best quality'), ('lang', 'By language'), ('new', 'Newest')])
                Padding(
                  padding: const EdgeInsets.only(right: 8),
                  child: ChoiceChip(
                    label: Text(name),
                    selected: by == id,
                    showCheckmark: false,
                    selectedColor: Ink2.accent,
                    labelStyle: TextStyle(fontWeight: FontWeight.w600, color: by == id ? Colors.black : Colors.white),
                    onSelected: (_) => setState(() => by = id),
                  ),
                ),
            ]),
          ),
          const Divider(color: Colors.white10),
          Expanded(
            child: ListView.separated(
              itemCount: l.length,
              separatorBuilder: (_, __) => const Divider(height: 1, color: Colors.white10),
              itemBuilder: (c, n) {
                final t = l[n];
                final cat = (t.kind == 'series' ? IptvVod.i.seriesCats : IptvVod.i.movieCats)[t.cat] ?? '';
                return ListTile(
                  leading: ClipRRect(
                    borderRadius: BorderRadius.circular(6),
                    child: SizedBox(width: 40, height: 58, child: t.poster.isEmpty ? Container(color: Ink2.card) : netImage(t.poster, fit: BoxFit.cover, errorBuilder: (_, __, ___) => Container(color: Ink2.card))),
                  ),
                  title: Text(t.name, maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w600)),
                  subtitle: Text([if (t.lang.isNotEmpty) t.lang, ...t.tags.where((x) => x != t.lang), if (t.year.isNotEmpty) t.year, if (cat.isNotEmpty) cat].join(' · '),
                      style: const TextStyle(color: Ink2.soft)),
                  trailing: identical(t, widget.now) ? const Text('This one', style: TextStyle(color: Ink2.soft)) : null,
                  onTap: identical(t, widget.now)
                      ? null
                      : () {
                          Navigator.of(context).pop();
                          Navigator.of(context).pushReplacement(MaterialPageRoute(builder: (_) => IptvTitlePage(t, copies: widget.copies)));
                        },
                );
              },
            ),
          ),
        ]),
      ),
    );
  }
}
