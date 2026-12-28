import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:http/http.dart' as http;
import 'package:url_launcher/url_launcher.dart';

import 'loading_face.dart';
import 'actor_page.dart';
import 'addons.dart';
import 'downloads.dart';
import 'iptv_link.dart';
import 'looks.dart';
import 'play_prefs.dart';
import 'trailer.dart';
import 'player.dart';
import 'player_panels.dart' show LastPlayedTag;
import 'prefs.dart';
import 'ratings.dart';
import 'seen.dart';
import 'source_race.dart';
import 'play_log.dart';
import 'store.dart';
import 'ui.dart';
import 'net_image.dart';
import 'tmdb_more.dart';
import 'zoom_route.dart';

/// Plays {@code videoId} of {@code title}: its sources asked, the first one opened (the rest to change to). [ready]: its
/// sources, already found under a Loading that's up, the screen turned (a game pressed: sports.dart).
Future<void> watch(BuildContext context, Preview title, String videoId,
    {String what = '', Episode? ep, int startMs = 0, bool pick = false, bool fromStart = false, bool replace = false, List<Source>? ready}) async {
  // opened from anywhere (Movies, Search), not Continue watching: still from where it was left (owner, 2026-12-01)
  final kept = Store.i.progress[title.id];
  if (startMs == 0 && !fromStart && kept != null && kept.videoId == videoId && kept.posMs > 0 && !kept.finished) startMs = kept.posMs;
  final dl = Downloads.i.of(title.id, videoId);
  if (dl != null && dl.done) {
    await Downloads.i.play(context, dl);
    return;
  }
  // sideways at the tap, the screen black with Loading, while its sources are asked (owner, 2026-12-01: it
  // loaded upright first, then turned and loaded again)
  final turn = isPhone && !turnedByHand;
  void back() {
    if (!turn) return;
    SystemChrome.setEnabledSystemUIMode(SystemUiMode.edgeToEdge);
    uprightOutsidePlayer();
  }

  if (turn && ready == null) {
    SystemChrome.setPreferredOrientations([DeviceOrientation.landscapeLeft, DeviceOrientation.landscapeRight]);
    SystemChrome.setEnabledSystemUIMode(SystemUiMode.immersiveSticky);
  }
  // the same screen the player shows while it opens, the title's picture dimmed and Loading, so finding the source
  // and opening it look like one wait (the owner, 2026-12-14: a black Loading, then another Loading)
  final cover = PlayPrefs.i.loadingCover ? title.backdrop : '';
  if (ready == null) showGeneralDialog(
    context: context,
    barrierDismissible: false,
    barrierColor: Colors.black,
    transitionDuration: Duration.zero,
    pageBuilder: (_, __, ___) => LoadingFace(cover: cover, logo: title.logo, name: title.name, rating: title.rating),
  );
  // one of the IPTV's titles opened on this page: its own copy plays (the owner, 2026-12-23), first, alone when
  // add-ons are off
  final mine = ready != null ? const <Source>[] : await IptvLinks.i.sourcesFor(title, videoId);
  final own = mine.isEmpty ? null : mine.first;
  final picked = <Source>[
    ...mine,
    if (ready != null) ...ready else if (own == null || !AppPrefs.i.moviesAddonsOff) ...PlayPrefs.i.pick(await sources(Store.i.addons, title.type, videoId, quick: PlayPrefs.i.byAddon || PlayPrefs.i.streamMode != 'sharp', order: PlayPrefs.i.byAddon)),
  ];
  // a source the add-on says is locked (🔒, "Premium") last: it doesn't play (the owner, 2026-12-05: the live
  // sports add-on's first was always one)
  bool locked(Source s) => s.unplayable;
  final list = [...picked.where((s) => !locked(s)), ...picked.where(locked)];
  // the best few asked at once, the first to answer plays, still under Loading (the owner, 2026-12-14: as quick as
  // a page he showed); not when resuming (the same source as last time) or when he picks from the list
  // an episode: the release the last one played from (its season pack, or the same group's file), first, and no
  // race to put another before it (the owner, 2026-12-24: the next episode took another source)
  var sameRelease = false;
  if (own == null && !pick && (title.type == 'series' || title.type == 'anime') && list.isNotEmpty) {
    // the latest from any device (Continue watching's "src"), else what this phone kept
    var k = PlayPrefs.fromSrc(Store.i.progress[title.id]?.src ?? '', list);
    if (k < 0) k = await PlayPrefs.lastIndex(title.id, videoId, list);
    if (k >= 0 && !locked(list[k])) {
      list.insert(0, list.removeAt(k));
      sameRelease = true;
    }
  }
  if (own == null && ready == null && !pick && !sameRelease && PlayPrefs.i.streamMode == 'auto' && startMs == 0 && Store.i.progress[title.id]?.videoId != videoId) {
    // a server that keeps failing on this phone after the rest; never over an add-on put first (the owner, 2026-12-25)
    if (!PlayPrefs.i.byAddon) {
      final good = PlayLog.i.badLast(list.where((s) => !locked(s)).toList(), (s) => s.addon, (s) => s.url);
      final shut = list.where(locked).toList();
      list
        ..clear()
        ..addAll([...good, ...shut]);
    }
    await SourceRace.waitFor(videoId);
    final quick = SourceRace.readied(videoId, list) ?? await SourceRace.fastest(list, oneAddon: PlayPrefs.i.byAddon);
    list
      ..clear()
      ..addAll(quick);
  }
  // the Loading screen stays up till the player is in its place
  var up = true;
  void down() {
    if (up && context.mounted) Navigator.of(context).pop();
    up = false;
  }

  if (!context.mounted) return back();
  // Resume: the same source as last time first, when it's still there
  final resumed = startMs > 0 || Store.i.progress[title.id]?.videoId == videoId;
  if (own == null && resumed && list.isNotEmpty) {
    // a copy first: when it isn't found the same list comes back, and clearing it emptied both
    final again = List.of(await PlayPrefs.sameAsLast(videoId, list));
    // last time's a locked one: it isn't put first again (it stayed stuck on it)
    list
      ..clear()
      ..addAll(again.isNotEmpty && locked(again.first) ? [...again.where((s) => !locked(s)), ...again.where(locked)] : again);
    if (!context.mounted) return back();
  }
  if (list.isEmpty) {
    down();
    back();
    ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('No source plays this. Add a sources add-on in Settings.')));
    return;
  }
  // as set in Settings → Movies → Player: the best, as last time, or the list
  // [pick]: the list this once (Continue watching → Choose the source)
  final mode = pick ? 'ask' : ready != null ? 'auto' : PlayPrefs.i.streamMode;
  if (mode == 'last' && !resumed) {
    final last = await PlayPrefs.lastAddon(title.id);
    if (last.isNotEmpty) list.sort((a, b) => (a.addon == last ? 0 : 1) - (b.addon == last ? 0 : 1));
  }
  if (mode == 'ask' && list.length > 1 && context.mounted) {
    down();
    final lastK = await PlayPrefs.lastIndex(title.id, videoId, list);
    if (!context.mounted) return back();
    final k = await showModalBottomSheet<int>(
      context: context,
      backgroundColor: const Color(0xF2161A24),
      isScrollControlled: true,
      builder: (c) => SafeArea(
        child: SizedBox(
          height: MediaQuery.sizeOf(c).height * 0.7,
          child: ListView(children: [
            const Padding(padding: EdgeInsets.all(16), child: Text('Sources', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w600))),
            for (var i = 0; i < list.length; i++)
              ListTile(
                tileColor: i == lastK ? const Color(0x26FF6A3D) : null,
                title: Row(children: [
                  Flexible(child: Text([list[i].qualityLabel, list[i].size].where((x) => x.isNotEmpty).join(' · '))),
                  if (i == lastK) const LastPlayedTag(),
                ]),
                subtitle: Text('${list[i].addon} · ${list[i].title.replaceAll('\n', ' ')}', maxLines: 2, overflow: TextOverflow.ellipsis),
                // something live: + Multi by each source (the owner, 2026-12-06)

                onTap: () => Navigator.pop(c, i),
              ),
          ]),
        ),
      ),
    );
    if (k == null || !context.mounted) return back();
    list.insert(0, list.removeAt(k));
  }
  if (!context.mounted) return back();
  down();
  // no slide: the player comes up over the same picture and Loading
  final route = PageRouteBuilder(
    transitionDuration: Duration.zero,
    reverseTransitionDuration: const Duration(milliseconds: 200),
    pageBuilder: (_, __, ___) => PlayerPage(title: title, videoId: videoId, what: what, sources: list, startMs: startMs, ep: ep),
  );
  // [replace]: in place of the page it was started from (an add-on's live event: its page never wanted)
  if (replace) {
    Navigator.of(context).pushReplacement(route);
  } else {
    Navigator.of(context).push(route);
  }
}

/// A film's or a series' page: its picture across, its logo, IMDb, what it's about, Play and the round buttons.
class DetailsPage extends StatefulWidget {
  final Preview p;
  const DetailsPage(this.p, {super.key});
  @override
  State<DetailsPage> createState() => _DetailsPageState();
}

class _DetailsPageState extends State<DetailsPage> {
  Meta? m;
  int season = -1;
  String? _art;

  @override
  void initState() {
    super.initState();
    // an add-on's live event or channel (not a film or a series): played at once, the player in this page's place;
    // the page itself stays only when nothing plays (the owner, 2026-12-05)
    final t = widget.p.type;
    if (t.isNotEmpty && !const {'movie', 'series', 'anime'}.contains(t) || widget.p.looksLive) {
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (mounted) watch(context, widget.p, widget.p.id, replace: true);
      });
    }
    // the page's picture asked by itself at once (not after its details), loaded, then shown; its colour from it
    Ready.pictureFor(widget.p).then((u) async {
      if (!mounted) return;
      setState(() => picUrl = u);
      if (u.isEmpty) {
        setState(() => picReady = true);
        return;
      }
      tintOf(u).then((c) {
        if (mounted && c != null) setState(() => tint = c);
      });
      await precacheImage(KeptNetImage(u), context).catchError((_) {});
      if (mounted) setState(() => picReady = true);
    });
    Future.delayed(const Duration(milliseconds: 2000), () {
      if (mounted && !_isWhole) setState(() => waitedEnough = true);
    });
    Seen.i.load().then((_) {
      if (mounted) setState(() {});
    });
    // the film's sources asked as its page opens, so Play has them (a series: the episode it's at)
    // and the quickest of them found already, so Play starts with no asking (the owner, 2026-12-14)
    if (widget.p.type == 'movie') {
      _warm(widget.p.id);
    } else {
      final was = Store.i.progress[widget.p.id];
      if (was != null && was.videoId.isNotEmpty) _warm(was.videoId);
    }
    Ready.metaOf(widget.p).then((got) {
      if (!mounted) return;
      setState(() {
        m = got;
        final was = Store.i.progress[widget.p.id];
        // a series not started: its first episode readied too
        if (got != null && got.episodes.isNotEmpty && (was == null || was.videoId.isEmpty) && widget.p.type != 'movie') {
          final first = got.episodes.firstWhere((e) => e.season > 0, orElse: () => got.episodes.first);
          _warm(first.id);
        }
        if (got != null && got.seasons.isNotEmpty) {
          final ep = was == null ? null : firstOr(got.episodes, (Episode e) => e.id == was.videoId);
          season = ep?.season ?? got.seasons.first;
        }
      });
    });
  }

  /// The sources of what Play will open asked now, then the best few tried, as watch() would.
  Future<void> _warm(String videoId) async {
    final type = widget.p.type == 'movie' ? 'movie' : 'series';
    final got = PlayPrefs.i.pick(await sources(Store.i.addons, type, videoId));
    if (!mounted) return;
    final can = got.where((s) => !s.unplayable).toList();
    if (PlayPrefs.i.streamMode == 'sharp' && can.isNotEmpty) {
      final again = Store.i.progress[widget.p.id]?.videoId == videoId ? await PlayPrefs.sameAsLast(videoId, can) : can;
      if (again.isNotEmpty) await SourceRace.wake(again.first);
    }
    if (!mounted || PlayPrefs.i.streamMode != 'auto') return;
    await SourceRace.prepare(videoId, PlayPrefs.i.byAddon ? can : PlayLog.i.badLast(can, (s) => s.addon, (s) => s.url), oneAddon: PlayPrefs.i.byAddon);
  }

  Map<String, String> omdb = {};
  final Map<String, String> faces = {};

  /// An actor's picture from Wikipedia (free, no key), when the add-on gave none; one at a time.
  Future<void> _faces(List<List<String>> cast) async {
    for (final c in cast.take(14)) {
      if (c[2].isNotEmpty || faces.containsKey(c[0]) || c[0].isEmpty) continue;
      faces[c[0]] = '';
      try {
        final r = await http
            .get(Uri.parse('https://en.wikipedia.org/api/rest_v1/page/summary/${Uri.encodeComponent(c[0].replaceAll(' ', '_'))}'))
            .timeout(const Duration(seconds: 8));
        final j = jsonDecode(utf8.decode(r.bodyBytes));
        final u = j is Map ? '${(j['thumbnail'] ?? const {})['source'] ?? ''}' : '';
        // only a person's page (not a film's or a place's of the same name)
        final what = j is Map ? '${j['description'] ?? ''}'.toLowerCase() : '';
        if (u.isNotEmpty && RegExp(r'actor|actress|comedian|singer|director|model|presenter|player|musician|rapper|wrestler|personality').hasMatch(what)) {
          if (mounted) setState(() => faces[c[0]] = u);
        }
      } catch (_) {}
    }
  }

  bool more = false;

  /// More of the cast, from Wikidata, when the add-on gave a few.
  List<String>? moreCast;
  Future<List<Preview>>? like;

  /// The same series' other films (Rocky: II, III…, Creed).
  Future<List<Preview>>? saga;

  /// TMDB's poster at full size, where else it streams and its details (with the owner's TMDB key).
  TmdbMore? more2;
  bool tmdbDone = false;

  /// The page's colour, from its picture; black till it's known.
  Color? tint;

  /// Its ratings asked (or no key to ask with); its clean picture loaded (or none); waited long enough.
  bool scoresDone = AppPrefs.i.mdblistKey.isEmpty, picReady = false, waitedEnough = false;

  /// The page's own picture (Ready.pictureFor), '' till it's known.
  String picUrl = '';

  /// All of the page's first things here: they show together, once (the owner, 2026-12-17: the page opens at once
  /// now, and fills in in one go, not one thing after another).
  bool get _isWhole => waitedEnough || (m != null && tmdbDone && scoresDone);

  Widget _whole(Widget w) => AnimatedOpacity(opacity: _isWhole ? 1 : 0, duration: const Duration(milliseconds: 220), child: w);

  /// TMDB, Rotten Tomatoes, Metacritic and more, the age rating and the country, with the owner's own MDBList key (Settings).
  Future<void> _omdb(String id) async {
    final got = await Ready.scoresOf(widget.p);
    if (!mounted) return;
    setState(() {
      if (got.isNotEmpty) omdb = got;
      scoresDone = true;
    });
  }

  /// Related: the titles of its genres that share the most of them with it, the best rated first.
  Future<List<Preview>> _like(Preview t) async {
    if (t.genres.isEmpty) return [];
    final seen = <String, Preview>{};
    for (final a in Store.i.addons) {
      for (final c in a.catalogs) {
        if (c.type != t.type || c.genres.isEmpty) continue;
        final asks = [
          for (final g in t.genres.take(3))
            if (c.genres.contains(g)) catalog(a, c, genre: g)
        ];
        for (final l in await Future.wait(asks)) {
          for (final x in l) {
            if (x.id != t.id) seen[x.id] = x;
          }
        }
        if (seen.isNotEmpty) break;
      }
      if (seen.isNotEmpty) break;
    }
    final year = int.tryParse(t.year.length >= 4 ? t.year.substring(0, 4) : '') ?? 0;
    double score(Preview x) {
      final shared = x.genres.where(t.genres.contains).length;
      final y = int.tryParse(x.year.length >= 4 ? x.year.substring(0, 4) : '') ?? 0;
      final near = year == 0 || y == 0 ? 0 : (10 - (year - y).abs()).clamp(0, 10) / 10;
      return shared * 3 + near + (double.tryParse(x.rating) ?? 0) / 10;
    }

    final out = seen.values.toList()..sort((a, b) => score(b).compareTo(score(a)));
    // the same series' other films have their own row (In the same collection, the owner 2026-12-16)
    final ids = (await (saga ?? Future.value(const <Preview>[]))).map((x) => x.id).toSet();
    return out.where((x) => !ids.contains(x.id)).take(20).toList();
  }

  @override
  Widget build(BuildContext context) {
    final Preview t = m ?? widget.p;
    final series = t.type == 'series';
    final size = MediaQuery.of(context).size;
    final wide = size.width > 700;
    if (m != null && like == null) {
      saga = t.type == 'movie' ? sequelsOf(t.id) : Future.value(const <Preview>[]);
      like = _like(t);
      tmdbMore(t.id, t.type, name: t.name, year: t.year).then((x) {
        if (!mounted) return;
        setState(() {
          more2 = x;
          tmdbDone = true;
        });
      });
      _omdb(t.id);
    }
    final raw = t.raw;
    final trailers = <List<String>>[
      for (final x in (raw['trailerStreams'] ?? []) as List)
        if ('${x['ytId'] ?? ''}'.isNotEmpty) ['${x['ytId']}', '${x['title'] ?? 'Trailer'}'],
    ];
    if (trailers.isEmpty && t.trailer != null) trailers.add([t.trailer!, 'Trailer']);
    final extras = raw['app_extras'] is Map ? raw['app_extras'] as Map : const {};
    final cast = <List<String>>[
      for (final x in (extras['cast'] ?? []) as List)
        if (x is Map) ['${x['name'] ?? ''}', '${x['character'] ?? ''}', '${x['photo'] ?? ''}'],
    ];
    if (cast.isEmpty) {
      for (final n in (raw['cast'] ?? []) as List) {
        cast.add(['$n', '', '']);
      }
    }
    // the add-on named only a few: the rest from Wikidata, once
    if (cast.length < 8 && moreCast == null && t.id.startsWith('tt')) {
      moreCast = [];
      castOf(t.id).then((l) {
        if (mounted && l.isNotEmpty) setState(() => moreCast = l);
      });
    }
    // the director (or creators) first, as Cast & crew (TMDB, with the owner's key)
    for (final d in (more2?.crew ?? const <(String, String)>[]).reversed) {
      cast.removeWhere((c) => c[0] == d.$1);
      cast.insert(0, [d.$1, t.type == 'series' ? 'Creator' : 'Director', d.$2]);
    }
    final named = cast.map((c) => c[0].toLowerCase()).toSet();
    for (final n in moreCast ?? const <String>[]) {
      if (named.add(n.toLowerCase())) cast.add([n, '', '']);
    }
    for (final c in cast) {
      if (c[2].isEmpty && (faces[c[0]] ?? '').isNotEmpty) c[2] = faces[c[0]]!;
    }
    if (m != null && cast.isNotEmpty && faces.length < cast.length.clamp(0, 14)) Future.microtask(() => _faces(cast));
    String runtime() {
      final m = RegExp(r'(\d+)').firstMatch(t.runtime);
      if (m == null) return t.runtime;
      final n = int.parse(m.group(1)!);
      return n >= 60 ? '${n ~/ 60}h ${n % 60}m' : '${n}m';
    }

    return ListenableBuilder(
      listenable: Listenable.merge([Store.i, Downloads.i]),
      builder: (context, _) {
        final was = Store.i.progress[t.id];
        // the picture the page opened with stays: changing to the film's own details' picture flashed black
        // (the owner, 2026-12-14)
        final art = _art ??= (wide || t.poster.isEmpty ? t.backdrop : t.poster).isEmpty ? null : (wide || t.poster.isEmpty ? t.backdrop : t.poster);
        final bg = tint ?? Colors.black;
        // the page's own picture (the owner, 2026-12-17): never the row's poster, which some add-ons print the
        // title and ratings on (then ours came over them again): TMDB's with no words (his key), else the film's
        // clean poster at its largest; the row's poster only while that comes, so it flies up whole
        // on a phone the page's picture is always its own clean one: the row's poster (art) is only shown under it
        // while it comes (the film's details came with another poster address, and the row's, words printed on it,
        // stayed: the owner, 2026-12-17)
        final phonePic = !wide && (art ?? '').isNotEmpty && (art == t.poster || art == widget.p.poster);
        final clean = phonePic ? picUrl : '';
        final pictures = Stack(fit: StackFit.expand, children: [
          // on a phone nothing under it: the page's colour a moment, then its best picture once, never the row's
          // poster first and another after (the owner, 2026-12-17)
          if (!phonePic)
            sharpImage(art ?? '', alignment: Alignment.topCenter, across: art == t.backdrop, errorBuilder: (_, __, ___) => Container(color: Ink2.card)),
          if (clean.isNotEmpty && (picReady || waitedEnough))
            netImage(clean,
                key: ValueKey(clean),
                fit: BoxFit.cover,
                alignment: clean.contains('/background/') || clean.contains('/w1280/') ? Alignment.center : Alignment.topCenter,
                filterQuality: FilterQuality.high,
                errorBuilder: (_, __, ___) => const SizedBox.shrink(),
                frameBuilder: (c, w, frame, sync) => TweenAnimationBuilder<double>(
                    tween: Tween(begin: 0, end: frame == null && !sync ? 0 : 1),
                    duration: const Duration(milliseconds: 280),
                    builder: (c, v, _) => Opacity(opacity: v, child: w))),
        ]);
        final logo = (more2?.logo ?? '').isNotEmpty ? more2!.logo : t.logo;
        return Scaffold(
          backgroundColor: bg,
          extendBodyBehindAppBar: true,
          appBar: AppBar(backgroundColor: Colors.transparent, elevation: 0),
          body: ListView(padding: EdgeInsets.zero, children: [
            Stack(children: [
              SizedBox(
                height: wide ? size.height * 0.62 : size.height * 0.74,
                width: double.infinity,
                // the trailer over the picture, muted, as Nuvio's (the owner, 2026-12-03)
                child: TrailerBack(
                  ytId: Looks.i.showTrailers && trailers.isNotEmpty ? trailers.first[0] : null,
                  child: pictures,
                ),
              ),
              Positioned.fill(
                child: Container(
                    decoration: BoxDecoration(
                        gradient: LinearGradient(
                            begin: Alignment.bottomCenter,
                            end: Alignment.topCenter,
                            colors: [bg, bg.withValues(alpha: 0.7), bg.withValues(alpha: 0)],
                            stops: [0, 0.3, 0.6]))),
              ),
              Positioned(
                left: 24,
                right: 24,
                bottom: 14,
                child: Column(children: [
                  // a place of its own size from the start: the name, then the logo, then the name again made the
                  // page jump while it filled in (the owner, 2026-12-17)
                  _whole(SizedBox(
                    height: wide ? 120 : 96,
                    child: AnimatedSwitcher(
                      duration: const Duration(milliseconds: 250),
                      // shown once the film's details and TMDB's have come: one logo, not one and then another
                      child: m == null || (!tmdbDone && AppPrefs.i.tmdbKey.isNotEmpty)
                          ? const SizedBox.shrink()
                          : logo.isNotEmpty
                              ? netImage(logo,
                                  key: ValueKey(logo), height: wide ? 120 : 96, fit: BoxFit.contain, errorBuilder: (_, __, ___) => Center(child: _name(t)))
                              : Center(key: const ValueKey('name'), child: FittedBox(fit: BoxFit.scaleDown, child: _name(t))),
                    ),
                  )),
                  const SizedBox(height: 12),
                  Row(mainAxisAlignment: MainAxisAlignment.center, children: [
                    Flexible(
                      child: Text([series ? 'Series' : 'Movie', ...t.genres.take(2)].join(' · '),
                          textAlign: TextAlign.center, style: const TextStyle(color: Colors.white70, fontSize: 16, fontWeight: FontWeight.w600)),
                    ),
                    if (omdb['Rated'] != null)
                      Container(
                        margin: const EdgeInsets.only(left: 8),
                        padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 1),
                        decoration: BoxDecoration(border: Border.all(color: Colors.white60), borderRadius: BorderRadius.circular(5)),
                        child: Text(omdb['Rated']!, style: const TextStyle(fontSize: 12.5, fontWeight: FontWeight.w600)),
                      ),
                  ]),
                ]),
              ),
            ]),
            Padding(
              padding: const EdgeInsets.fromLTRB(20, 6, 20, 0),
              child: Column(children: [
                Row(mainAxisAlignment: MainAxisAlignment.center, children: [
                  if (!series)
                    _downloadButton(t, t.id, null, size: 54)
                  else
                    RoundIcon(Icons.smart_display_rounded, () => _trailer(trailers), tip: 'Trailer', size: 54),
                  const SizedBox(width: 14),
                  Expanded(
                    child: Material(
                      color: Colors.white,
                      borderRadius: BorderRadius.circular(32),
                      child: InkWell(
                        borderRadius: BorderRadius.circular(32),
                        onTap: () => _play(t, was),
                        onLongPress: series ? null : () => _chooseSource(t, t.id),
                        child: Padding(
                          padding: const EdgeInsets.symmetric(vertical: 16),
                          child: Row(mainAxisAlignment: MainAxisAlignment.center, children: [
                            const Icon(Icons.play_arrow_rounded, color: Colors.black, size: 30),
                            const SizedBox(width: 6),
                            Flexible(
                                child: Text(was == null && !series ? 'Watch now' : _playLabel(t, was),
                                    style: const TextStyle(color: Colors.black, fontSize: 19, fontWeight: FontWeight.w700))),
                          ]),
                        ),
                      ),
                    ),
                  ),
                  const SizedBox(width: 14),
                  // into My list, to watch later (the sources: hold Watch now)
                  RoundIcon(Store.i.kept(t.id) ? Icons.bookmark_rounded : Icons.bookmark_border_rounded, () {
                    final on = !Store.i.kept(t.id);
                    Store.i.keep(t.raw, on);
                    toast(context, on ? 'Saved to My list' : 'Taken off My list', icon: on ? Icons.bookmark_added_rounded : Icons.bookmark_remove_rounded);
                  }, tip: 'My list', size: 54),
                ]),
                const SizedBox(height: 18),
                // one line: the first four that it has (the owner, 2026-12-16), in a place of its own height
                _whole(SizedBox(
                  height: 36,
                  child: AnimatedSwitcher(
                    duration: const Duration(milliseconds: 250),
                    child: FittedBox(
                      key: ValueKey('${omdb.length}'),
                      fit: BoxFit.scaleDown,
                      child: Row(mainAxisSize: MainAxisSize.min, children: [
                        for (final x in [
                          if (omdb['TMDB'] != null) _Score('TMDB', omdb['TMDB']!, const Color(0xFF4DB6E8)),
                          if ((omdb['IMDb'] ?? t.rating).isNotEmpty) _Score('IMDb', omdb['IMDb'] ?? t.rating, const Color(0xFFF5C518)),
                          if (omdb['RT'] != null) _Score('RT', omdb['RT']!, const Color(0xFFFA320A)),
                          if (omdb['Metacritic'] != null) _Score('Metacritic', omdb['Metacritic']!, const Color(0xFFFFCC33)),
                          if (omdb['Popcorn'] != null) _Score('🍿', omdb['Popcorn']!, const Color(0xFFFA320A)),
                          if (omdb['Letterboxd'] != null) _Score('Letterboxd', omdb['Letterboxd']!, const Color(0xFF40BCF4)),
                        ].take(4))
                          Padding(padding: const EdgeInsets.symmetric(horizontal: 4), child: x),
                      ]),
                    ),
                  ),
                )),
                if ((widget.p.description.isNotEmpty ? widget.p.description : t.description).isNotEmpty)
                  (GestureDetector(
                    onTap: () => setState(() => more = !more),
                    child: Padding(
                      padding: const EdgeInsets.only(top: 14),
                      // the text it opened with stays (another one came in a moment later)
                      child: Text(widget.p.description.isNotEmpty ? widget.p.description : t.description,
                          textAlign: TextAlign.center,
                          maxLines: more ? 40 : 3,
                          overflow: TextOverflow.ellipsis,
                          style: const TextStyle(height: 1.4, color: Color(0xCCFFFFFF), fontSize: 15.5)),
                    ),
                  )),
                const SizedBox(height: 12),
                (Text(
                    [
                      if (t.year.isNotEmpty) t.year,
                      if (t.runtime.isNotEmpty) runtime(),
                      if (omdb['Country'] != null) omdb['Country']!.split(',').first,
                    ].join('  ·  '),
                    textAlign: TextAlign.center,
                    style: const TextStyle(color: Colors.white60, fontSize: 15))),
                if (was != null)
                  TextButton.icon(
                    onPressed: () => Store.i.forget(t.id),
                    icon: const Icon(Icons.check_circle_outline_rounded, size: 18),
                    label: const Text('Take off Continue watching'),
                  ),
                if (series && m != null) ..._episodes(m!),
              ]),
            ),
            if (cast.isNotEmpty && Looks.i.showCast) ...[
              _heading('Cast & crew'),
              SizedBox(
                height: 170,
                child: ListView.separated(
                  scrollDirection: Axis.horizontal,
                  padding: const EdgeInsets.symmetric(horizontal: 20),
                  itemCount: cast.length > 25 ? 25 : cast.length,
                  separatorBuilder: (_, __) => const SizedBox(width: 14),
                  itemBuilder: (c, k) => GestureDetector(
                    // their films and series
                    onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => ActorPage(cast[k][0], cast[k][2]))),
                    child: SizedBox(
                      width: 96,
                      child: Column(children: [
                        ClipOval(
                          child: Container(
                            width: 88,
                            height: 88,
                            color: Colors.white10,
                            child: cast[k][2].isEmpty
                                ? const Icon(Icons.person_rounded, size: 44, color: Colors.white38)
                                : netImage(cast[k][2],
                                    fit: BoxFit.cover, errorBuilder: (_, __, ___) => const Icon(Icons.person_rounded, size: 44, color: Colors.white38)),
                          ),
                        ),
                        const SizedBox(height: 8),
                        Text(cast[k][0],
                            maxLines: 2, textAlign: TextAlign.center, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w600)),
                        if (cast[k][1].isNotEmpty)
                          Text(cast[k][1], maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Colors.white54, fontSize: 12.5)),
                      ]),
                    ),
                  ),
                ),
              ),
            ],
            if (trailers.isNotEmpty && Looks.i.showTrailers) ...[
              _heading('Trailers & Videos'),
              SizedBox(
                height: 200,
                child: ListView.separated(
                  scrollDirection: Axis.horizontal,
                  padding: const EdgeInsets.symmetric(horizontal: 20),
                  itemCount: trailers.length,
                  separatorBuilder: (_, __) => const SizedBox(width: 12),
                  itemBuilder: (c, k) => GestureDetector(
                    onTap: () => launchUrl(Uri.parse('https://www.youtube.com/watch?v=${trailers[k][0]}'), mode: LaunchMode.externalApplication),
                    child: SizedBox(
                      width: 270,
                      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                        ClipRRect(
                          borderRadius: BorderRadius.circular(14),
                          child: Stack(alignment: Alignment.center, children: [
                            netImage('https://img.youtube.com/vi/${trailers[k][0]}/hqdefault.jpg',
                                width: 270,
                                height: 152,
                                fit: BoxFit.cover,
                                errorBuilder: (_, __, ___) => Container(width: 270, height: 152, color: Colors.white10)),
                            Container(
                              padding: const EdgeInsets.all(8),
                              decoration: const BoxDecoration(color: Colors.black54, shape: BoxShape.circle),
                              child: const Icon(Icons.play_arrow_rounded, size: 30),
                            ),
                          ]),
                        ),
                        const SizedBox(height: 8),
                        Text(trailers[k][1], maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Colors.white70)),
                      ]),
                    ),
                  ),
                ),
              ),
            ],
            if (saga != null)
              FutureBuilder<List<Preview>>(
                future: saga,
                builder: (c, s) {
                  final l = s.data ?? [];
                  if (l.isEmpty) return const SizedBox.shrink();
                  return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    _heading('In the same collection'),
                    _posters(l),
                  ]);
                },
              ),
            // (no "Also available on": the owner took it off, 2026-12-18)
            if (Looks.i.showLike)
              FutureBuilder<List<Preview>>(
                future: like,
                builder: (c, s) {
                  final l = s.data ?? [];
                  if (l.isEmpty) return const SizedBox.shrink();
                  return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    _heading('You might like'),
                    _posters(l),
                  ]);
                },
              ),
            // its details, as the app the owner showed (2026-12-16): TMDB's with his key, else what the add-on gave
            ..._information(t),
            const SizedBox(height: 50),
          ]),
        );
      },
    );
  }

  /// A row of posters that open their page.
  Widget _posters(List<Preview> l) => SizedBox(
        height: Looks.i.rowH,
        child: ListView.separated(
          scrollDirection: Axis.horizontal,
          padding: const EdgeInsets.symmetric(horizontal: 20),
          itemCount: l.length,
          separatorBuilder: (_, __) => const SizedBox(width: 12),
          itemBuilder: (c, k) => GestureDetector(
            onTap: () => Navigator.of(context).push(ZoomRoute(builder: (_) => DetailsPage(l[k]))),
            child: SizedBox(
              width: 128,
              child: Column(children: [
                Pic(l[k].poster, width: 128, height: 190, radius: 14),
                const SizedBox(height: 6),
                Text(l[k].name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Colors.white70)),
              ]),
            ),
          ),
        ),
      );

  /// Information: label over value, one under the other.
  List<Widget> _information(Preview t) {
    final raw = t.raw;
    String list(Object? v) => v is List ? v.map((e) => '$e').where((e) => e.isNotEmpty).take(4).join(', ') : '${v ?? ''}';
    final rows = <(String, String)>[
      ...?more2?.info,
    ];
    if (rows.isEmpty) {
      void add(String k, String v) {
        if (v.trim().isNotEmpty && v != 'null') rows.add((k, v.trim()));
      }

      add(t.type == 'series' ? 'Created by' : 'Director', list(raw['director']));
      add('Writers', list(raw['writer']));
      add('Starring', list(raw['cast']));
      add('Genres', t.genres.join(', '));
      add('Released', '${raw['released'] ?? ''}'.split('T').first);
      add('Runtime', t.runtime);
      add('Country', '${raw['country'] ?? omdb['Country'] ?? ''}');
      add('Language', '${raw['language'] ?? ''}');
      add('Awards', '${raw['awards'] ?? ''}');
    }
    if (rows.isEmpty) return const [];
    return [
      _heading('Information'),
      Padding(
        padding: const EdgeInsets.symmetric(horizontal: 20),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          for (final r in rows)
            Padding(
              padding: const EdgeInsets.only(bottom: 14),
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Text(r.$1, style: const TextStyle(color: Colors.white54, fontSize: 13)),
                const SizedBox(height: 2),
                Text(r.$2, style: const TextStyle(fontSize: 15.5, fontWeight: FontWeight.w600)),
              ]),
            ),
        ]),
      ),
    ];
  }

  void _trailer(List<List<String>> trailers) {
    if (trailers.isEmpty) return;
    launchUrl(Uri.parse('https://www.youtube.com/watch?v=${trailers.first[0]}'), mode: LaunchMode.externalApplication);
  }

  Widget _heading(String s) =>
      Padding(padding: const EdgeInsets.fromLTRB(20, 30, 20, 12), child: Text(s, style: const TextStyle(fontSize: 24, fontWeight: FontWeight.w700)));

  Widget _name(Preview t) => Text(t.name, textAlign: TextAlign.center, style: const TextStyle(fontSize: 34, fontWeight: FontWeight.w800));

  /// The episode after a finished one, from the series' list.
  Episode? _after(Progress was) {
    final l = m?.episodes ?? const <Episode>[];
    final k = l.indexWhere((e) => e.id == was.videoId);
    return k < 0 ? null : l.skip(k + 1).where((e) => e.season > 0).firstOrNull;
  }

  String _playLabel(Preview t, Progress? was) {
    if (was != null && was.finished && t.type != 'movie') {
      final n = _after(was);
      if (n != null) return 'Play S${n.season} E${n.episode}';
    }
    if (was != null) return was.what.isEmpty ? 'Resume' : 'Resume ${was.what.split(' ·').first}';
    return t.type == 'series' ? 'Play S1 E1' : 'Play';
  }

  void _play(Preview t, Progress? was) {
    // finished: the next episode, from its start
    final n = was != null && was.finished && t.type != 'movie' ? _after(was) : null;
    if (n != null) {
      watch(context, t, n.id, what: 'S${n.season} E${n.episode}', ep: n);
      return;
    }
    if (was != null) {
      final mm = m;
      final ep = mm == null ? null : firstOr(mm.episodes, (Episode e) => e.id == was.videoId);
      watch(context, t, was.videoId, what: was.what, ep: ep, startMs: was.posMs);
      return;
    }
    if (t.type == 'series') {
      final mm = m;
      if (mm == null || mm.episodes.isEmpty) return;
      final first = mm.episodes.firstWhere((e) => e.season > 0, orElse: () => mm.episodes.first);
      watch(context, t, first.id, what: 'S${first.season} E${first.episode}', ep: first);
      return;
    }
    watch(context, t, t.id);
  }

  Future<void> _chooseSource(Preview t, String videoId, {Episode? ep}) async {
    final list = PlayPrefs.i.pick(await sources(Store.i.addons, t.type, videoId));
    final lastK = await PlayPrefs.lastIndex(t.id, videoId, list);
    if (!mounted) return;
    final i = await showModalBottomSheet<int>(
      context: context,
      backgroundColor: const Color(0xF2161A24),
      isScrollControlled: true,
      builder: (c) => DraggableScrollableSheet(
        expand: false,
        builder: (c, sc) => ListView(controller: sc, children: [
          const Padding(padding: EdgeInsets.all(16), child: Text('Sources', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w600))),
          if (list.isEmpty) const Padding(padding: EdgeInsets.all(16), child: Text('No sources.')),
          for (var k = 0; k < list.length; k++)
            ListTile(
              tileColor: k == lastK ? const Color(0x26FF6A3D) : null,
              title: Row(children: [
                Flexible(child: Text([list[k].qualityLabel, list[k].size].where((x) => x.isNotEmpty).join(' · '))),
                if (k == lastK) const LastPlayedTag(),
              ]),
              subtitle: Text('${list[k].addon} · ${list[k].title.replaceAll('\n', ' ')}', maxLines: 2, overflow: TextOverflow.ellipsis),
              onTap: () => Navigator.pop(c, k),
            ),
        ]),
      ),
    );
    if (i == null || !mounted) return;
    final chosen = [list[i], ...list.where((x) => x != list[i])];
    Navigator.of(context).push(MaterialPageRoute(
        builder: (_) => PlayerPage(title: t, videoId: videoId, sources: chosen, ep: ep, what: ep == null ? '' : 'S${ep.season} E${ep.episode}')));
  }

  /// The copies ready to download, to pick from: quality, size and where it's from (the owner, 2026-12-03).
  Future<Source?> _pickCopy(List<Source> ready) async {
    if (!mounted) return null;
    return showModalBottomSheet<Source>(
      context: context,
      backgroundColor: const Color(0xFF141416),
      isScrollControlled: true,
      shape: const RoundedRectangleBorder(borderRadius: BorderRadius.vertical(top: Radius.circular(22))),
      builder: (c) => SafeArea(
        child: ConstrainedBox(
          constraints: BoxConstraints(maxHeight: MediaQuery.of(c).size.height * 0.7),
          child: ListView(shrinkWrap: true, padding: const EdgeInsets.fromLTRB(0, 14, 0, 10), children: [
            const Padding(
              padding: EdgeInsets.fromLTRB(20, 0, 20, 8),
              child: Text('Download which copy?', style: TextStyle(fontSize: 17, fontWeight: FontWeight.w700)),
            ),
            for (final x in ready)
              ListTile(
                leading: Container(
                  width: 52,
                  padding: const EdgeInsets.symmetric(vertical: 4),
                  alignment: Alignment.center,
                  decoration:
                      BoxDecoration(color: x.quality >= 2160 ? Ink2.accent : const Color(0x26FFFFFF), borderRadius: BorderRadius.circular(8)),
                  child: Text(x.qualityLabel.isEmpty ? '?' : x.qualityLabel, style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 13)),
                ),
                title: Text(x.size.isEmpty ? 'Size not said' : x.size, style: const TextStyle(fontWeight: FontWeight.w600)),
                subtitle: Text(x.filename.isNotEmpty ? x.filename : x.title.split('\n').first,
                    maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Colors.white54, fontSize: 12)),
                trailing: Text(x.addon, style: const TextStyle(color: Colors.white38, fontSize: 11)),
                onTap: () => Navigator.pop(c, x),
              ),
          ]),
        ),
      ),
    );
  }

  Widget _downloadButton(Preview t, String videoId, Episode? ep, {double size = 44}) {
    final d = Downloads.i.of(t.id, videoId);
    final icon = d == null
        ? Icons.download_rounded
        : d.done
            ? Icons.download_done_rounded
            : Icons.downloading_rounded;
    return RoundIcon(icon, () async {
      if (d != null) {
        if (d.done) Downloads.i.play(context, d);
        return;
      }
      final err = await Downloads.i.get(title: t, videoId: videoId, ep: ep, choose: _pickCopy);
      if (err == Downloads.cancelled) return;
      if (mounted) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(err ?? 'Downloading — see Downloads')));
    }, tip: 'Download', size: size);
  }

  List<Widget> _episodes(Meta mm) {
    final ss = mm.seasons;
    if (!ss.contains(season) && ss.isNotEmpty) season = ss.first;
    final list = mm.episodes.where((e) => e.season == season).toList()..sort((a, b) => a.episode - b.episode);
    return [
      const SizedBox(height: 24),
      // the season as a menu: a tap, then pick it (owner, 2026-12-01: the row of every season took too much room)
      Row(children: [
        const Text('Episodes', style: TextStyle(fontSize: 20, fontWeight: FontWeight.w700)),
        const Spacer(),
        PopupMenuButton<int>(
          initialValue: season,
          color: const Color(0xFF1C1C1F),
          shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14)),
          onSelected: (v) => setState(() => season = v),
          itemBuilder: (_) => [
            for (final x in ss)
              PopupMenuItem<int>(
                value: x,
                child: Text(x == 0 ? 'Specials' : 'Season $x',
                    style: TextStyle(fontWeight: x == season ? FontWeight.w800 : FontWeight.w600, color: x == season ? Ink2.blue : Colors.white)),
              ),
          ],
          child: Container(
            padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 9),
            decoration: BoxDecoration(color: Ink2.blue, borderRadius: BorderRadius.circular(22)),
            child: Row(mainAxisSize: MainAxisSize.min, children: [
              Text(season == 0 ? 'Specials' : 'Season $season', style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 15)),
              const SizedBox(width: 6),
              const Icon(Icons.keyboard_arrow_down_rounded, size: 20),
            ]),
          ),
        ),
      ]),
      const SizedBox(height: 12),
      for (final e in list)
        InkWell(
          onTap: () => watch(context, mm, e.id, what: 'S${e.season} E${e.episode} · ${e.title}', ep: e),
          child: Padding(
            padding: const EdgeInsets.symmetric(vertical: 7),
            child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
              // watched: ✓; begun: the line as far as it went (as on the TV)
              ClipRRect(
                borderRadius: BorderRadius.circular(8),
                child: SizedBox(
                  width: 150,
                  height: 85,
                  child: Stack(fit: StackFit.expand, children: [
                    Pic(e.thumbnail, width: 150, height: 85),
                    if (Seen.i.watched(mm.id, e, mm.episodes))
                      Positioned(
                          top: 6,
                          right: 6,
                          child: CircleAvatar(radius: 10, backgroundColor: Ink2.blue, child: Icon(Icons.check_rounded, size: 14, color: Colors.white))),
                    if (Seen.i.of(e.id) != null)
                      Positioned(
                        left: 0,
                        right: 0,
                        bottom: 0,
                        child: LinearProgressIndicator(
                            value: Seen.i.of(e.id)!.clamp(0.04, 1.0).toDouble(), minHeight: 3, color: Ink2.blue, backgroundColor: Colors.black45),
                      ),
                  ]),
                ),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Text('${e.episode}. ${e.title}', style: const TextStyle(fontWeight: FontWeight.w600)),
                  const SizedBox(height: 3),
                  Text(e.overview, maxLines: 3, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Ink2.soft, fontSize: 12.5)),
                ]),
              ),
              const SizedBox(width: 8),
              _downloadButton(mm, e.id, e),
            ]),
          ),
        ),
    ];
  }
}

/// "IMDb 8.3" as Vesper-like badges: the source in its colour, the score after.
class _Score extends StatelessWidget {
  final String source, value;
  final Color color;
  const _Score(this.source, this.value, this.color);
  @override
  Widget build(BuildContext context) => Container(
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 7),
        decoration: BoxDecoration(color: const Color(0xFF2A303B), borderRadius: BorderRadius.circular(10)),
        child: Row(mainAxisSize: MainAxisSize.min, children: [
          Text(source, style: TextStyle(color: color, fontWeight: FontWeight.w800, fontSize: 15)),
          const SizedBox(width: 8),
          Text(value, style: const TextStyle(fontWeight: FontWeight.w600, fontSize: 16)),
        ]),
      );
}

/// Everything a title's page shows at first, asked before it opens, so it opens whole: its picture, logo, ratings
/// and text at once, and nothing changes or moves after (the owner, 2026-12-17: they came one after another).
class Ready {
  static final Map<String, Future<Meta?>> _metas = {};
  static final Map<String, Future<Map<String, String>>> _scores = {};

  static Future<Meta?> metaOf(Preview p) {
    final k = '${p.type}|${p.id}';
    final f = _metas[k] ??= meta(Store.i.addons, p.type, p.id);
    f.then((x) {
      if (x == null && identical(_metas[k], f)) _metas.remove(k);
    });
    return f;
  }

  static Future<Map<String, String>> scoresOf(Preview p) {
    final k = '${p.type}|${p.id}|${AppPrefs.i.mdblistKey}';
    final f = _scores[k] ??= mdblist(AppPrefs.i.mdblistKey, p.id, p.type);
    f.then((x) {
      if (x.isEmpty && identical(_scores[k], f)) _scores.remove(k);
    });
    return f;
  }

  /// The page's picture on a phone: TMDB's poster with no words, else the film's still; '' when it has neither.
  static String pictureOf(Preview t, TmdbMore? more) {
    if ((more?.poster ?? '').isNotEmpty) return more!.poster;
    if (RegExp(r'^tt\d+$').hasMatch(t.id)) return 'https://images.metahub.space/background/large/${t.id}/img';
    if (t.backdrop.isNotEmpty) return hiRes(t.backdrop, across: true);
    return '';
  }

  /// The page's picture on a phone, by itself: TMDB's poster with no words (kept on the phone once found), else the
  /// film's still.
  static Future<String> pictureFor(Preview p) async {
    final u = await tmdbPicture(p.id, p.type, name: p.name, year: p.year);
    return u.isNotEmpty ? u : pictureOf(p, null);
  }

  static int _warming = 0;
  static final Set<String> _warmed = {};

  /// A poster that stayed on screen a moment: its page's picture found and loaded already, a few at a time, so its
  /// page opens with it (the owner, 2026-12-18).
  static void warm(BuildContext c, Preview p) {
    if (p.id.isEmpty || !const {'movie', 'series'}.contains(p.type) || AppPrefs.i.tmdbKey.isEmpty) return;
    final k = '${p.type}|${p.id}';
    if (_warmed.contains(k)) return;
    Future.delayed(const Duration(milliseconds: 700), () async {
      if (!c.mounted || _warmed.contains(k) || _warming >= 3) return;
      _warmed.add(k);
      _warming++;
      try {
        final u = await pictureFor(p);
        if (u.isNotEmpty && c.mounted) await precacheImage(KeptNetImage(u), c).catchError((_) {});
      } catch (_) {
        _warmed.remove(k);
      } finally {
        _warming--;
      }
    });
  }

  /// All of it asked, the picture loaded and its colour found: at most about a second and a half, then the page
  /// opens with what came.
  static Future<void> prepare(BuildContext c, Preview p) async {
    if (p.id.isEmpty || !const {'movie', 'series', 'anime'}.contains(p.type)) return;
    Future<void> picture() async {
      tmdbMore(p.id, p.type, name: p.name, year: p.year);
      final pic = await pictureFor(p);
      if (pic.isEmpty || !c.mounted) return;
      await Future.wait([precacheImage(KeptNetImage(pic), c), tintOf(pic)]);
    }

    await Future.wait([metaOf(p), scoresOf(p), picture()].map((f) => f.catchError((_) => null)))
        .timeout(const Duration(milliseconds: 1600), onTimeout: () => const []);
  }
}
