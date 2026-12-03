import 'dart:convert';
import 'dart:async';

import 'package:flutter/material.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'addons.dart';
import 'collections.dart';
import 'details.dart';
import 'iptv_vod.dart';
import 'looks.dart';
import 'prefs.dart';
import 'seen.dart';
import 'store.dart';
import 'ui.dart';

/// Movies: a title large at the top, Continue watching, then every add-on's catalogs as rows.
class MoviesPage extends StatefulWidget {
  const MoviesPage({super.key});
  @override
  State<MoviesPage> createState() => _MoviesPageState();
}

class _Row {
  final String name;
  Future<List<Preview>> items;
  /// Asked again (Tap to ask again).
  final Future<List<Preview>> Function() ask;
  /// Its answer, kept once it came: a row scrolled out of sight and back is drawn at once, the same height
  /// (made again from its future it showed a spinner a moment, then shrank, and the page jumped).
  List<Preview>? list;
  Object? error;
  /// Asked again by hand: an empty answer is said, not hidden.
  bool asked = false;
  /// The owner's name for it.
  String? rename;
  String get title => rename ?? name;
  _Row(this.name, this.items, this.ask) {
    _keep();
  }

  void _keep() {
    final f = items;
    f.then((l) {
      if (identical(f, items)) list = l;
    }, onError: (Object e) {
      if (identical(f, items)) error = e;
    });
  }

  void again() {
    list = null;
    error = null;
    asked = true;
    items = ask();
    _keep();
  }
}

/// Settings → Movies → Movie rows: the same Customize the Movies tab has (set while that tab is there).
VoidCallback? customizeMovies;

class _MoviesPageState extends State<MoviesPage> {
  List<_Row> rows = [];
  Map<String, _Row> byId = {};
  String forAddons = '';
  /// The page's rows in the owner's order ("hero", "continue", "mylist", "genres", "cat:…"), and those taken off.
  List<String> layout = [];
  Set<String> off = {};
  /// Rows given another name by the owner (Customize → the pencil).
  Map<String, String> names = {};

  @override
  void dispose() {
    if (customizeMovies == _customize) customizeMovies = null;
    super.dispose();
  }

  @override
  void initState() {
    super.initState();
    customizeMovies = _customize;
    SharedPreferences.getInstance().then((p) {
      if (!mounted) return;
      setState(() {
        layout = p.getStringList('movies_layout') ?? [];
        off = (p.getStringList('movies_off') ?? []).toSet();
        try {
          names = Map<String, String>.from(jsonDecode(p.getString('movies_row_names') ?? '{}') as Map);
        } catch (_) {}
        _named();
      });
    });
  }

  void _rows() {
    // the catalogs too: an add-on read again with new catalogs (Bingecat's 21) makes the rows again
    final key = Store.i.addons.map((a) => '${a.url}#${a.catalogs.map((c) => '${c.type}/${c.id}').join(',')}').join('|');
    if (key == forAddons) return;
    forAddons = key;
    rows = [];
    byId = {};
    for (final a in Store.i.addons) {
      for (final c in a.catalogs) {
        Future<List<Preview>> ask() => catalogOrFail(a, c);
        final r = _Row(_rowName(c), ask(), ask);
        rows.add(r);
        byId['cat:${a.url}|${c.type}|${c.id}'] = r;
      }
    }
    _named();
  }

  void _named() {
    for (final e in byId.entries) {
      e.value.rename = names[e.key];
    }
  }

  /// Every row there can be, in the owner's order, new ones after.
  List<String> get order {
    final all = ['hero', 'continue', 'mylist', 'genres', if (AppPrefs.i.iptvMovies) ...['iptv:movies', 'iptv:series'], for (final c in Collections.i.all) 'col:${c['id']}', ...byId.keys];
    return [...layout.where(all.contains), ...all.where((k) => !layout.contains(k))];
  }

  String _label(String k) => names[k] ?? _plain(k);

  String _plain(String k) => switch (k) {
        'hero' => 'Featured',
        'continue' => 'Continue watching',
        'mylist' => 'My list',
        'genres' => 'Genres',
        'iptv:movies' => 'Your IPTV · movies',
        'iptv:series' => 'Your IPTV · series',
        _ when k.startsWith('col:') => 'Collection · ${_colName(k)}',
        _ => byId[k]?.name ?? k,
      };

  String _colName(String k) {
    final c = firstOr(Collections.i.all, (c) => 'col:${c['id']}' == k);
    final t = '${c?['title'] ?? ''}'.replaceAll('\u200e', '').trim();
    return t.isEmpty ? '(no name)' : t;
  }

  /// A row's own name, typed; empty gives its first name back.
  Future<void> _rename(String k, void Function(void Function()) set) async {
    final box = TextEditingController(text: _label(k));
    final v = await showDialog<String>(
      context: context,
      builder: (c) => AlertDialog(
        title: const Text('Row name'),
        content: Column(mainAxisSize: MainAxisSize.min, children: [
          TextField(controller: box, autofocus: true, decoration: InputDecoration(hintText: _plain(k))),
          const SizedBox(height: 8),
          const Text('Leave it empty for no name over the row.', style: TextStyle(color: Ink2.faint, fontSize: 13)),
        ]),
        actions: [
          TextButton(onPressed: () => Navigator.pop(c, '\u0000'), child: const Text('Its own name')),
          TextButton(onPressed: () => Navigator.pop(c, box.text.trim()), child: const Text('Save')),
        ],
      ),
    );
    if (v == null) return;
    // empty: the row shows with no name over it
    set(() => v == '\u0000' || v == _plain(k) ? names.remove(k) : names[k] = v);
    _named();
    final p = await SharedPreferences.getInstance();
    await p.setString('movies_row_names', jsonEncode(names));
    if (mounted) setState(() {});
  }

  Future<void> _save() async {
    final p = await SharedPreferences.getInstance();
    await p.setStringList('movies_layout', layout);
    await p.setStringList('movies_off', off.toList());
  }

  /// Customize: drag the rows into place, take one off, add it back, or start again.
  Future<void> _customize() async {
    var o = order;
    final gone = Set.of(off);
    await showModalBottomSheet(
      context: context,
      isScrollControlled: true,
      backgroundColor: const Color(0xFF16181F),
      builder: (c) => StatefulBuilder(
        builder: (c, set) => DraggableScrollableSheet(
          expand: false,
          initialChildSize: 0.85,
          builder: (c, sc) => Column(children: [
            const Padding(padding: EdgeInsets.all(18), child: Text('Customize Movies', style: TextStyle(fontSize: 21, fontWeight: FontWeight.w800))),
            Expanded(
              child: ReorderableListView(
                scrollController: sc,
                onReorder: (a, b) => set(() {
                  if (b > a) b--;
                  o.insert(b, o.removeAt(a));
                }),
                footer: Padding(
                  padding: const EdgeInsets.all(18),
                  child: Column(children: [
                    // the rows taken off, together at the end, each put back with +
                    if (gone.isNotEmpty)
                      Card(
                        color: const Color(0xFF1E2129),
                        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14)),
                        child: ExpansionTile(
                          leading: const Icon(Icons.folder_off_outlined),
                          title: Text('Removed (${gone.length})', style: const TextStyle(fontWeight: FontWeight.w700)),
                          shape: const Border(),
                          children: [
                            for (final k in o.where(gone.contains))
                              ListTile(
                                title: Text(_label(k).isEmpty ? _plain(k) : _label(k), style: const TextStyle(color: Colors.white60)),
                                trailing: IconButton(icon: const Icon(Icons.add_circle_outline_rounded), tooltip: 'Put it back', onPressed: () => set(() => gone.remove(k))),
                              ),
                          ],
                        ),
                      ),
                    const SizedBox(height: 10),
                    const Text('Hold ☰ and drag to move a row. The pencil renames it, the bin removes it to Removed, at the end.', style: TextStyle(color: Ink2.soft)),
                    TextButton(
                        onPressed: () => set(() {
                              o = ['hero', 'continue', 'mylist', 'genres', for (final c in Collections.i.all) 'col:${c['id']}', ...byId.keys];
                              gone.clear();
                            }),
                        child: const Text('Restore default layout')),
                  ]),
                ),
                children: [
                  for (var k = 0; k < o.length; k++)
                    if (!gone.contains(o[k]))
                      ListTile(
                        key: ValueKey(o[k]),
                        leading: ReorderableDragStartListener(index: k, child: const Icon(Icons.drag_handle_rounded)),
                        title: Text(_label(o[k]).isEmpty ? '(no name) · ${_plain(o[k])}' : _label(o[k]), style: const TextStyle(fontSize: 17)),
                        trailing: Row(mainAxisSize: MainAxisSize.min, children: [
                          IconButton(icon: const Icon(Icons.edit_outlined), tooltip: 'Rename', onPressed: () => _rename(o[k], set)),
                          IconButton(icon: const Icon(Icons.delete_outline_rounded), tooltip: 'Remove', onPressed: () => set(() => gone.add(o[k]))),
                        ]),
                      )
                    else
                      SizedBox.shrink(key: ValueKey(o[k])),
                ],
              ),
            ),
          ]),
        ),
      ),
    );
    setState(() {
      layout = o;
      off = gone;
    });
    _save();
  }

  Widget _part(String k, List<Progress> going) {
    switch (k) {
      case 'hero':
        return rows.isEmpty ? const SizedBox.shrink() : _Hero(rows.first.items);
      case 'genres':
        return _Genres(names['genres'] ?? 'Genres');
      case 'mylist':
        if (Store.i.library.isEmpty) return const SizedBox.shrink();
        return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          _heading(names['mylist'] ?? 'My list'),
          SizedBox(
            height: Looks.i.rowH,
            child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 16), children: [
              for (final r in Store.i.library)
                PosterCard(Preview(r), sub: '${r['releaseInfo'] ?? ''}', onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => DetailsPage(Preview(r))))),
            ]),
          ),
        ]);
      case 'continue':
        if (going.isEmpty) return const SizedBox.shrink();
        return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          _heading(names['continue'] ?? 'Continue watching'),
          SizedBox(
            height: Looks.i.cwRowH,
            child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 15), children: [
              for (final p in going) continueCard(context, p, () => _resume(p)),
            ]),
          ),
        ]);
      case 'iptv:movies':
      case 'iptv:series':
        Future.microtask(IptvVod.i.load);
        return IptvRow(k == 'iptv:series' ? 'series' : 'movie', names[k] ?? _plain(k));
      default:
        if (k.startsWith('col:')) {
          final c = firstOr(Collections.i.all, (c) => 'col:${c['id']}' == k);
          return c == null ? const SizedBox.shrink() : CollectionRow(c, name: names[k]);
        }
        final r = byId[k];
        return r == null ? const SizedBox.shrink() : _CatalogRow(r);
    }
  }

  String _rowName(Catalog c) => catalogLabel(c);


  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: Listenable.merge([Store.i, Collections.i, AppPrefs.i, Looks.i]),
      builder: (context, _) {
        _rows();
        final going = Store.i.going;
        return Scaffold(
          backgroundColor: Ink2.bg,
          body: Stack(children: [
            RefreshIndicator(
              onRefresh: () async => setState(() => forAddons = ''),
              child: ListView(controller: tabScrolls[3], padding: EdgeInsets.zero, children: [
                if (off.contains('hero') || !order.contains('hero') || order.first != 'hero') SizedBox(height: MediaQuery.of(context).padding.top + 56),
                for (final k in order)
                  if (!off.contains(k)) _part(k, going),
                const SizedBox(height: 40),
              ]),
            ),
            Positioned(
              top: MediaQuery.of(context).padding.top + 8,
              right: 14,
              child: RoundIcon(Icons.tune_rounded, _customize, tip: 'Customize', dark: true),
            ),
          ]),
        );
      },
    );
  }

  void _resume(Progress p) => resumeTitle(context, p);
}

/// A catalog's row name, as the Movies page shows it.
String catalogLabel(Catalog c) {
  final kind = c.type == 'movie' ? 'movies' : c.type == 'series' ? 'series' : c.type;
  final n = c.name.toLowerCase();
  if (n.contains('popular') || n == 'top') return 'Popular $kind';
  if (n.contains('new')) return 'New $kind';
  if (n.contains('featured')) return 'Featured $kind';
  return '${c.name} · $kind';
}

/// An add-on's catalog as a row anywhere (Home: one brought over from Movies), its key "cat:url|type|id".
class CatalogRowFor extends StatefulWidget {
  final String k;
  const CatalogRowFor(this.k, {super.key});
  @override
  State<CatalogRowFor> createState() => _CatalogRowForState();
}

class _CatalogRowForState extends State<CatalogRowFor> {
  _Row? r;
  @override
  Widget build(BuildContext context) {
    if (r == null) {
      final parts = widget.k.substring(4).split('|');
      if (parts.length < 3) return const SizedBox.shrink();
      final a = firstOr(Store.i.addons, (x) => x.url == parts[0]);
      final c = a == null ? null : firstOr(a.catalogs, (x) => x.type == parts[1] && x.id == parts.sublist(2).join('|'));
      if (a == null || c == null) return const SizedBox.shrink();
      Future<List<Preview>> ask() => catalogOrFail(a, c);
      r = _Row(catalogLabel(c), ask(), ask);
    }
    return _CatalogRow(r!);
  }
}

/// Held in Continue watching: what to do with it, as Nuvio and the TV offer (owner, 2026-12-01): its page, a
/// source picked by hand, from the start, watched, or off the row.
Future<void> forgetTitle(BuildContext context, Progress p) async {
  final iptv = IptvVod.isIptv(p.metaId);
  Widget row(BuildContext c, String label, IconData icon, String value) => Padding(
        padding: const EdgeInsets.only(bottom: 8),
        child: Material(
          color: Colors.white.withValues(alpha: 0.07),
          borderRadius: BorderRadius.circular(24),
          child: InkWell(
            borderRadius: BorderRadius.circular(24),
            onTap: () => Navigator.pop(c, value),
            child: Padding(
              padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 14),
              child: Row(children: [
                Icon(icon, size: 20, color: Colors.white70),
                const SizedBox(width: 14),
                Text(label, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700)),
              ]),
            ),
          ),
        ),
      );
  final what = p.what.split(' ·').first.trim();
  final choice = await showModalBottomSheet<String>(
    context: context,
    backgroundColor: const Color(0xF21A1F27),
    shape: const RoundedRectangleBorder(borderRadius: BorderRadius.vertical(top: Radius.circular(26))),
    builder: (c) => SafeArea(
      child: Padding(
        padding: const EdgeInsets.fromLTRB(20, 22, 20, 12),
        child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          Text(what.isEmpty ? p.name : '${p.name}  ·  $what', maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 21, fontWeight: FontWeight.w900)),
          const SizedBox(height: 4),
          const Text('Choose what to do with it.', style: TextStyle(color: Ink2.soft, fontSize: 13)),
          const SizedBox(height: 16),
          if (!iptv) row(c, 'Go to details', Icons.info_outline_rounded, 'details'),
          if (!iptv) row(c, 'Choose the source', Icons.cloud_queue_rounded, 'pick'),
          if (!iptv) row(c, 'Start from the beginning', Icons.replay_rounded, 'start'),
          row(c, 'Mark as watched', Icons.check_circle_outline_rounded, 'watched'),
          row(c, 'Remove from Continue watching', Icons.remove_circle_outline_rounded, 'remove'),
        ]),
      ),
    ),
  );
  if (choice == null || !context.mounted) return;
  final t = Preview({'id': p.metaId, 'type': p.type, 'name': p.name, 'poster': p.poster});
  switch (choice) {
    case 'details':
      Navigator.of(context).push(MaterialPageRoute(builder: (_) => DetailsPage(t)));
    case 'pick':
      await watch(context, t, p.videoId, what: p.what, startMs: p.posMs, pick: true);
    case 'start':
      await watch(context, t, p.videoId, what: p.what, fromStart: true);
    case 'watched':
      await Seen.i.mark(p.videoId, true);
      await Store.i.forget(p.metaId);
    case 'remove':
      await Store.i.forget(p.metaId);
  }
}

/// Continue watching: its page first, then it plays, so Back lands on the page (as on the TV).
void resumeTitle(BuildContext context, Progress p) {
  // the IPTV's own movies and series: their own page (and straight in when Resume at once is on)
  if (IptvVod.isIptv(p.metaId)) {
    final t = IptvVod.i.find(p.metaId);
    if (t == null) {
      IptvVod.i.load();
      toast(context, 'Your IPTV\'s movies are still loading. Try again in a moment.');
      return;
    }
    openIptv(context, t);
    return;
  }
  final t = Preview({'id': p.metaId, 'type': p.type, 'name': p.name, 'poster': p.poster});
  // its page first, Resume on it (owner, 2026-11-30); straight into the film when set so in Settings → Home
  if (!AppPrefs.i.resumeAtOnce) {
    Navigator.of(context).push(MaterialPageRoute(builder: (_) => DetailsPage(t)));
    return;
  }
  watch(context, t, p.videoId, what: p.what, startMs: p.posMs);
}

Widget _heading(String s) => s.isEmpty ? const SizedBox(height: 14) : Padding(padding: const EdgeInsets.fromLTRB(20, 20, 20, 10), child: Text(s, style: const TextStyle(fontSize: 19, fontWeight: FontWeight.w800)));

/// The spotlight: the first row's titles, one after another (swiped, or by itself every 7 seconds, as on Home).
class _Hero extends StatefulWidget {
  final Future<List<Preview>> items;
  const _Hero(this.items);
  @override
  State<_Hero> createState() => _HeroState();
}

class _HeroState extends State<_Hero> {
  final page = PageController();
  int at = 0;
  Timer? turn;
  List<Preview> list = [];

  @override
  void initState() {
    super.initState();
    widget.items.then((l) {
      if (mounted) setState(() => list = l.where((t) => t.backdrop.isNotEmpty).take(8).toList());
    }, onError: (_) {});
    turn = Timer.periodic(const Duration(seconds: 7), (_) {
      if (list.length > 1 && page.hasClients) page.animateToPage((at + 1) % list.length, duration: const Duration(milliseconds: 600), curve: Curves.easeInOut);
    });
  }

  @override
  void dispose() {
    turn?.cancel();
    page.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final size = MediaQuery.of(context).size;
    final wide = size.width > 700;
    final h = size.width / (wide ? 16 / 7 : 4 / 3.4);
    if (list.isEmpty) return SizedBox(height: h);
    return SizedBox(
      height: h,
      child: Stack(children: [
        PageView.builder(
          controller: page,
          itemCount: list.length,
          onPageChanged: (i) => setState(() => at = i),
          itemBuilder: (c, i) => _slide(list[i], wide),
        ),
        Positioned(
          right: 20,
          bottom: 22,
          child: Row(children: [
            for (var i = 0; i < list.length; i++)
              AnimatedContainer(
                duration: const Duration(milliseconds: 250),
                margin: const EdgeInsets.symmetric(horizontal: 2.5),
                width: i == at ? 16 : 6,
                height: 6,
                decoration: BoxDecoration(color: i == at ? Colors.white : Colors.white38, borderRadius: BorderRadius.circular(3)),
              ),
          ]),
        ),
      ]),
    );
  }

  Widget _slide(Preview t, bool wide) => GestureDetector(
        onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => DetailsPage(t))),
        child: Stack(fit: StackFit.expand, children: [
          Image.network(sharp(t.backdrop), fit: BoxFit.cover, filterQuality: FilterQuality.high, errorBuilder: (_, __, ___) => Container(color: Ink2.card)),
          DecoratedBox(
              decoration: BoxDecoration(
                  gradient: LinearGradient(begin: Alignment.bottomCenter, end: Alignment.topCenter, colors: [Ink2.bg, const Color(0x000B0B0D)], stops: const [0, 0.7]))),
          Positioned(
            left: 20,
            right: 20,
            bottom: 12,
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              if (t.logo.isNotEmpty)
                Image.network(t.logo, height: wide ? 100 : 64, errorBuilder: (_, __, ___) => Text(t.name, style: const TextStyle(fontSize: 28, fontWeight: FontWeight.w800)))
              else
                Text(t.name, style: const TextStyle(fontSize: 28, fontWeight: FontWeight.w800)),
              const SizedBox(height: 8),
              Wrap(spacing: 10, crossAxisAlignment: WrapCrossAlignment.center, children: [
                Text([t.type == 'series' ? 'Series' : 'Movie', ...t.genres.take(1), t.year].where((x) => x.isNotEmpty).join(' · '), style: const TextStyle(color: Ink2.soft)),
                Rating(t.rating),
              ]),
              const SizedBox(height: 6),
              Text(t.description, maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Color(0xD9FFFFFF))),
              const SizedBox(height: 12),
              SingleChildScrollView(
                scrollDirection: Axis.horizontal,
                child: Row(children: [
                  PillButton(Icons.play_arrow_rounded, 'Play', () => watch(context, t, t.id), primary: true),
                  const SizedBox(width: 10),
                  PillButton(Icons.info_outline_rounded, 'More info', () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => DetailsPage(t)))),
                  const SizedBox(width: 10),
                  PillButton(Icons.video_library_rounded, 'Library', () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const LibraryPage()))),
                ]),
              ),
              const SizedBox(height: 14),
            ]),
          ),
        ]),
      );
}

/// Library: the films and series saved (My list), as Nuvio has it: films, then series; newest saved first.
class LibraryPage extends StatelessWidget {
  const LibraryPage({super.key});
  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: Ink2.bg,
      appBar: AppBar(backgroundColor: Ink2.bg, title: const Text('Library', style: TextStyle(fontWeight: FontWeight.w800))),
      body: ListenableBuilder(
        listenable: Store.i,
        builder: (context, _) {
          final all = Store.i.library.map(Preview.new).toList();
          final films = all.where((t) => t.type != 'series').toList(), shows = all.where((t) => t.type == 'series').toList();
          if (all.isEmpty) {
            return const Center(
              child: Padding(
                padding: EdgeInsets.all(30),
                child: Text('Nothing saved yet. On a film\'s page, + My list puts it here.', textAlign: TextAlign.center, style: TextStyle(color: Ink2.soft)),
              ),
            );
          }
          Widget part(String name, List<Preview> l) => Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                _heading(name),
                SizedBox(
                  height: Looks.i.rowH,
                  child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 16), children: [
                    for (final t in l) PosterCard(t, sub: t.year, onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => DetailsPage(t)))),
                  ]),
                ),
              ]);
          return ListView(padding: const EdgeInsets.only(bottom: 40), children: [
            if (films.isNotEmpty) part('Movies', films),
            if (shows.isNotEmpty) part('Series', shows),
          ]);
        },
      ),
    );
  }
}

/// A row whose add-on didn't answer (an AI one can take long): said why, with a way to ask again.
class _CatalogRow extends StatefulWidget {
  final _Row r;
  const _CatalogRow(this.r);
  @override
  State<_CatalogRow> createState() => _CatalogRowState();
}

class _CatalogRowState extends State<_CatalogRow> {
  @override
  Widget build(BuildContext context) {
    final r = widget.r;
    if (r.error != null) return _trouble(r.error is AddonTrouble ? (r.error as AddonTrouble).why : 'Its add-on didn\'t answer in time. Tap to ask again.');
    final l = r.list;
    if (l != null) return _shown(l);
    return FutureBuilder<List<Preview>>(
      future: r.items,
      builder: (context, s) {
        if (s.connectionState != ConnectionState.done) return _shown(const []);
        if (s.hasError) {
          final e = s.error;
          return _trouble(e is AddonTrouble ? e.why : 'Its add-on didn\'t answer in time. Tap to ask again.');
        }
        return _shown(s.data ?? const [], done: true);
      },
    );
  }

  Widget _trouble(String why) => ListTile(
        contentPadding: const EdgeInsets.symmetric(horizontal: 20),
        title: Text(widget.r.title, style: const TextStyle(fontWeight: FontWeight.w800)),
        subtitle: Text(why, style: const TextStyle(color: Ink2.faint)),
        trailing: const Icon(Icons.refresh_rounded),
        onTap: () => setState(widget.r.again),
      );

  Widget _shown(List<Preview> list, {bool done = false}) {
    final r = widget.r;
    if (list.isEmpty && (done || r.list != null)) {
      return r.asked ? _trouble('Its add-on answered, but the row is empty right now. Tap to ask again.') : const SizedBox.shrink();
    }
    return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
      if (r.title.isNotEmpty) _heading(r.title) else const SizedBox(height: 14),
      SizedBox(
        height: Looks.i.rowH,
        child: list.isEmpty
            ? const Center(child: CircularProgressIndicator())
            : ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 16), children: [
                for (final t in list.take(30))
                  PosterCard(t, sub: t.year, onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => DetailsPage(t)))),
              ]),
      ),
    ]);
  }
}

class PosterCard extends StatelessWidget {
  final Preview t;
  final String sub;
  final double? done;
  final VoidCallback onTap;
  final VoidCallback? onHold;
  /// Its width, when not the rows' own (Continue watching's size).
  final double? w;
  const PosterCard(this.t, {required this.sub, required this.onTap, this.done, this.onHold, this.w});
  @override
  Widget build(BuildContext context) {
    return GestureDetector(
      onTap: onTap,
      onLongPress: onHold,
      child: Container(
        width: (w ?? Looks.i.posterW),
        margin: const EdgeInsets.symmetric(horizontal: 4),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Stack(children: [
            Pic(t.poster, width: w ?? Looks.i.posterW, height: (w ?? Looks.i.posterW) * 1.5, label: t.name, radius: Looks.i.corners),
            // the rating on every poster: the catalog's, else asked once of the add-on's details
            ListenableBuilder(
              listenable: Ratings.i,
              builder: (context, _) {
                final r = t.rating.isNotEmpty ? t.rating : Ratings.i.of(t);
                if (r.isEmpty) return const SizedBox.shrink();
                return Positioned(
                  right: 6,
                  top: 6,
                  child: Container(
                    padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2),
                    decoration: BoxDecoration(color: Colors.black.withValues(alpha: 0.65), borderRadius: BorderRadius.circular(8)),
                    child: Text('★ $r', style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 11.5)),
                  ),
                );
              },
            ),
          ]),
          if (done != null) ...[
            const SizedBox(height: 5),
            LinearProgressIndicator(value: done, minHeight: 3, color: Ink2.accent, backgroundColor: Colors.white12),
          ],
          const SizedBox(height: 6),
          if (Looks.i.names) Text(t.name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w600, fontSize: 12.5)),
          if (Looks.i.names) Text(sub, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Ink2.faint, fontSize: 11)),
        ]),
      ),
    );
  }
}

/// Search across the add-ons' catalogs.
class SearchPage extends StatefulWidget {
  const SearchPage({super.key});
  @override
  State<SearchPage> createState() => _SearchPageState();
}

class _SearchPageState extends State<SearchPage> {
  Future<List<Preview>>? found;
  /// Before anything is typed: the first add-on's popular movies or series to browse (as Nuvio's Discover).
  String kind = 'movie';
  final Map<String, Future<List<Preview>>> _discover = {};
  Future<List<Preview>> _browse(String k) => _discover[k] ??= () async {
        for (final a in Store.i.addons) {
          for (final c in a.catalogs) {
            if (c.type != k) continue;
            try {
              final l = await catalogOrFail(a, c);
              if (l.isNotEmpty) return l;
            } catch (_) {}
          }
        }
        return <Preview>[];
      }();
  Timer? wait;
  final box = TextEditingController();

  /// As it's typed: asked once the typing pauses (a third of a second), from two letters.
  void _typed(String q) {
    wait?.cancel();
    final t = q.trim();
    if (t.length < 2) {
      setState(() => found = null);
      return;
    }
    wait = Timer(const Duration(milliseconds: 320), () {
      if (mounted) setState(() => found = search(Store.i.addons, t));
    });
    // kept once the typing has stopped a while
    Timer(const Duration(seconds: 2), () {
      if (mounted && box.text.trim() == t) Looks.i.searched(t);
    });
  }

  @override
  void dispose() {
    wait?.cancel();
    super.dispose();
  }
  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: Ink2.bg,
      body: SafeArea(
        child: Column(children: [
          Padding(
            padding: const EdgeInsets.all(16),
            child: TextField(
              autofocus: true,
              textInputAction: TextInputAction.search,
              decoration: InputDecoration(hintText: 'Search movies and series', filled: true, prefixIcon: const Icon(Icons.search), border: OutlineInputBorder(borderRadius: BorderRadius.circular(30))),
              controller: box,
              onChanged: _typed,
              onSubmitted: (q) {
                Looks.i.searched(q);
                setState(() => found = q.trim().isEmpty ? null : search(Store.i.addons, q.trim()));
              },
            ),
          ),
          Expanded(
            child: found == null
                // the recent searches, when kept (Settings → The app → Appearance)
                ? CustomScrollView(slivers: [
                    if (Looks.i.recent && Looks.i.searches.isNotEmpty)
                      const SliverToBoxAdapter(
                          child: Padding(padding: EdgeInsets.fromLTRB(20, 4, 20, 6), child: Text('Recent', style: TextStyle(color: Ink2.soft, fontWeight: FontWeight.w800)))),
                    if (Looks.i.recent)
                      SliverList.list(children: [
                        for (final q in Looks.i.searches.take(5))
                          ListTile(
                            dense: true,
                            leading: const Icon(Icons.history_rounded, color: Ink2.faint),
                            title: Text(q),
                            onTap: () {
                              box.text = q;
                              setState(() => found = search(Store.i.addons, q));
                            },
                          ),
                      ]),
                    SliverToBoxAdapter(
                      child: Padding(
                        padding: const EdgeInsets.fromLTRB(16, 10, 16, 10),
                        child: Row(children: [
                          for (final k in const [('movie', 'Movies'), ('series', 'Series')])
                            Padding(
                              padding: const EdgeInsets.only(right: 8),
                              child: ChoiceChip(label: Text(k.$2), selected: kind == k.$1, onSelected: (_) => setState(() => kind = k.$1)),
                            ),
                        ]),
                      ),
                    ),
                    FutureBuilder<List<Preview>>(
                      future: _browse(kind),
                      builder: (context, s) {
                        if (!s.hasData) return const SliverToBoxAdapter(child: Padding(padding: EdgeInsets.all(30), child: Center(child: CircularProgressIndicator())));
                        return SliverPadding(
                          padding: const EdgeInsets.fromLTRB(12, 0, 12, 120),
                          sliver: SliverGrid.count(
                            crossAxisCount: (MediaQuery.of(context).size.width / 130).floor().clamp(2, 10),
                            childAspectRatio: 120 / 230,
                            children: [
                              for (final t in s.data!) PosterCard(t, sub: t.year, onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => DetailsPage(t)))),
                            ],
                          ),
                        );
                      },
                    ),
                  ])
                : FutureBuilder<List<Preview>>(
                    future: found,
                    builder: (context, s) {
                      if (!s.hasData) return const Center(child: CircularProgressIndicator());
                      final l = s.data!;
                      if (l.isEmpty) return const Center(child: Text('Nothing found.'));
                      // movies first, then series, each under its name
                      final movies = l.where((t) => t.type != 'series').toList(), series = l.where((t) => t.type == 'series').toList();
                      Widget grid(List<Preview> part) => SliverPadding(
                            padding: const EdgeInsets.symmetric(horizontal: 12),
                            sliver: SliverGrid.count(
                              crossAxisCount: (MediaQuery.of(context).size.width / 130).floor().clamp(2, 10),
                              childAspectRatio: 120 / 230,
                              children: [for (final t in part) PosterCard(t, sub: t.year, onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => DetailsPage(t))))],
                            ),
                          );
                      return CustomScrollView(slivers: [
                        if (movies.isNotEmpty) ...[SliverToBoxAdapter(child: _heading('Movies · ${movies.length}')), grid(movies)],
                        if (series.isNotEmpty) ...[SliverToBoxAdapter(child: _heading('Series · ${series.length}')), grid(series)],
                        const SliverToBoxAdapter(child: SizedBox(height: 110)),
                      ]);
                    },
                  ),
          ),
        ]),
      ),
    );
  }
}


/// The genres to browse by, as chips under the large title.
class _Genres extends StatelessWidget {
  final String title;
  const _Genres([this.title = 'Genres']);
  @override
  Widget build(BuildContext context) {
    final names = <String>[];
    for (final a in Store.i.addons) {
      for (final c in a.catalogs) {
        for (final g in c.genres) {
          if (!names.contains(g)) names.add(g);
        }
      }
    }
    if (names.isEmpty) return const SizedBox.shrink();
    return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
      _heading(title),
      SizedBox(
        height: 44,
        child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 16), children: [
          for (final g in names)
            Padding(
              padding: const EdgeInsets.only(right: 8),
              child: ActionChip(
                label: Text(g, style: const TextStyle(fontWeight: FontWeight.w600)),
                shape: const StadiumBorder(side: BorderSide(color: Colors.white24)),
                backgroundColor: const Color(0xFF1C1F29),
                onPressed: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => GenrePage(g))),
              ),
            ),
        ]),
      ),
    ]);
  }
}

/// One genre's movies or series, in a grid, more as you scroll down.
class GenrePage extends StatefulWidget {
  final String genre;
  const GenrePage(this.genre, {super.key});
  @override
  State<GenrePage> createState() => _GenrePageState();
}

class _GenrePageState extends State<GenrePage> {
  String type = 'movie';
  final items = <Preview>[];
  bool busy = false, done = false;

  (Addon, Catalog)? _source() {
    for (final a in Store.i.addons) {
      for (final c in a.catalogs) {
        if (c.type == type && c.genres.contains(widget.genre)) return (a, c);
      }
    }
    return null;
  }

  Future<void> _more() async {
    if (busy || done) return;
    final s = _source();
    if (s == null) {
      setState(() => done = true);
      return;
    }
    busy = true;
    final got = await catalog(s.$1, s.$2, genre: widget.genre, skip: items.length);
    if (!mounted) return;
    setState(() {
      busy = false;
      final have = items.map((e) => e.id).toSet();
      final fresh = got.where((e) => !have.contains(e.id)).toList();
      if (fresh.isEmpty) done = true;
      items.addAll(fresh);
    });
  }

  void _type(String t) {
    setState(() {
      type = t;
      items.clear();
      done = false;
      busy = false;
    });
    _more();
  }

  @override
  void initState() {
    super.initState();
    _more();
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: Ink2.bg,
      appBar: AppBar(backgroundColor: Ink2.bg, title: Text(widget.genre)),
      body: Column(children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(16, 4, 16, 8),
          child: SegmentedButton<String>(
            segments: const [ButtonSegment(value: 'movie', label: Text('Movies')), ButtonSegment(value: 'series', label: Text('Series'))],
            selected: {type},
            onSelectionChanged: (v) => _type(v.first),
          ),
        ),
        Expanded(
          child: items.isEmpty
              ? Center(child: done ? const Text('Nothing here.', style: TextStyle(color: Ink2.soft)) : const CircularProgressIndicator())
              : NotificationListener<ScrollNotification>(
                  onNotification: (n) {
                    if (n.metrics.pixels > n.metrics.maxScrollExtent - 600) _more();
                    return false;
                  },
                  child: GridView.count(
                    crossAxisCount: (MediaQuery.of(context).size.width / 130).floor().clamp(2, 10),
                    childAspectRatio: 120 / 230,
                    padding: const EdgeInsets.all(12),
                    children: [
                      for (final t in items) PosterCard(t, sub: t.year, onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => DetailsPage(t)))),
                    ],
                  ),
                ),
        ),
      ]),
    );
  }
}


/// IMDb ratings the catalogs left out, asked of the add-on's details one title at a time, kept for the session.
class Ratings extends ChangeNotifier {
  Ratings._();
  static final Ratings i = Ratings._();
  final Map<String, String> _got = {};
  final List<Preview> _queue = [];
  bool _busy = false;

  String of(Preview t) {
    final had = _got[t.id];
    if (had != null) return had;
    if (!t.id.startsWith('tt')) return '';
    _got[t.id] = '';
    _queue.add(t);
    if (_queue.length > 40) _queue.removeAt(0);
    _run();
    return '';
  }

  Future<void> _run() async {
    if (_busy) return;
    _busy = true;
    while (_queue.isNotEmpty) {
      final t = _queue.removeLast();
      final m = await meta(Store.i.addons, t.type, t.id);
      final r = m?.rating ?? '';
      if (r.isNotEmpty) {
        _got[t.id] = r;
        notifyListeners();
      }
    }
    _busy = false;
  }
}

/// Continue watching as wide cards (owner, 2026-12-01, as Nuvio's): the episode's own picture, how long is left
/// at the top right, the episode, the series and the episode's name, and a blue line as far as it went.
class ContinueCard extends StatelessWidget {
  final Progress p;
  final VoidCallback onTap;
  final VoidCallback? onHold;
  const ContinueCard(this.p, {super.key, required this.onTap, this.onHold});

  static final Map<String, Future<Meta?>> _metas = {};

  @override
  Widget build(BuildContext context) {
    final ep = p.type == 'series' && p.videoId.contains(':') && !p.metaId.startsWith('iptv:');
    final m = ep ? _metas.putIfAbsent(p.metaId, () => meta(Store.i.addons, p.type, p.metaId)) : null;
    final back = p.metaId.startsWith('tt') ? 'https://images.metahub.space/background/medium/${p.metaId}/img' : p.poster;
    final what = p.what.split(' ·').first.trim();
    return GestureDetector(
      onTap: onTap,
      onLongPress: onHold,
      child: Container(
        width: Looks.i.cwW,
        margin: const EdgeInsets.symmetric(horizontal: 5),
        child: ClipRRect(
          borderRadius: BorderRadius.circular(Looks.i.corners),
          child: AspectRatio(
            aspectRatio: 16 / 9,
            child: FutureBuilder<Meta?>(
              future: m,
              builder: (context, snap) {
                Episode? e;
                for (final x in snap.data?.episodes ?? const <Episode>[]) {
                  if (x.id == p.videoId) e = x;
                }
                final pic = (e?.thumbnail ?? '').isNotEmpty ? e!.thumbnail : back;
                return Stack(fit: StackFit.expand, children: [
                  Container(color: const Color(0xFF1C1F26)),
                  if (pic.isNotEmpty) Image.network(sharp(pic), fit: BoxFit.cover, errorBuilder: (_, __, ___) => const SizedBox.shrink()),
                  const DecoratedBox(
                    decoration: BoxDecoration(
                        gradient: LinearGradient(begin: Alignment.topCenter, end: Alignment.bottomCenter, colors: [Colors.transparent, Color(0x33000000), Color(0xE6000000)])),
                  ),
                  Positioned(
                    top: 8,
                    right: 8,
                    child: Container(
                      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
                      decoration: BoxDecoration(color: Colors.black.withValues(alpha: 0.7), borderRadius: BorderRadius.circular(8)),
                      child: Text(p.left, style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 12)),
                    ),
                  ),
                  Positioned(
                    left: 12,
                    right: 12,
                    bottom: 12,
                    child: Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisSize: MainAxisSize.min, children: [
                      if (what.isNotEmpty) Text(what, style: const TextStyle(fontSize: 11.5, fontWeight: FontWeight.w800, color: Colors.white70)),
                      Text(p.name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w900)),
                      if ((e?.title ?? '').isNotEmpty)
                        Text(e!.title, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w600, color: Colors.white70)),
                    ]),
                  ),
                  Positioned(
                    left: 0,
                    right: 0,
                    bottom: 0,
                    child: LinearProgressIndicator(value: p.done.clamp(0.03, 1.0).toDouble(), minHeight: 4, color: const Color(0xFFFF6A3D), backgroundColor: Colors.white24),
                  ),
                ]);
              },
            ),
          ),
        ),
      ),
    );
  }
}


/// Continue watching's card as set in Look: wide (the episode's picture) or a poster with its line.
Widget continueCard(BuildContext context, Progress p, VoidCallback onTap) => Looks.i.cwWide
    ? ContinueCard(p, onTap: onTap, onHold: () => forgetTitle(context, p))
    : PosterCard(
        Preview({'id': p.metaId, 'type': p.type, 'name': p.name, 'poster': p.poster}),
        sub: '${p.what.isEmpty ? '' : '${p.what.split(' ·').first} · '}${p.left}',
        done: p.done,
        w: Looks.i.cwPosterW,
        onTap: onTap,
        onHold: () => forgetTitle(context, p),
      );
