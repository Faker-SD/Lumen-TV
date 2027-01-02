import 'dart:convert';
import 'dart:async';

import 'package:flutter/material.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'addons.dart';
import 'collections.dart';
import 'start_collections.dart';
import 'details.dart';
import 'jellyfin.dart';
import 'jellyfin_page.dart';
import 'iptv_library.dart';
import 'iptv_vod.dart';
import 'looks.dart';
import 'menu_look.dart';
import 'prefs.dart';
import 'seen.dart';
import 'store.dart';
import 'sync.dart' show Account;
import 'ui.dart';
import 'net_image.dart';
import 'home_cine.dart' show CineHero;
import 'zoom_route.dart';
import 'calendar_page.dart';
import 'library_page.dart';
import 'saga_page.dart';
import 'tab_seen.dart';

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
  /// Its key ("cat:url|type|id"), for the shape chosen for it.
  String key = '';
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

  /// When it was last asked.
  DateTime at = DateTime.now();

  /// A row of live things (events, channels: not films or series), whose games come and go: asked again by
  /// itself every few minutes (the owner, 2026-12-04, had to tap Read again on its add-on).
  /// Its add-on's catalog is live (liveCatalogOf: its kind, or its name when its games are listed as films).
  bool live = false;

  /// Its next titles after the ones it has (its add-on's catalog from there), null for a row that has no more;
  /// scrolled to its end, the row asks for them (the owner, 2026-12-18: as on the TV).
  Future<List<Preview>> Function(int skip)? next;

  /// No more to ask for; asking now.
  bool end = false, growing = false;

  /// Its next titles added at its end; false when none came (its end).
  Future<bool> grow() async {
    final have = list;
    if (next == null || end || growing || have == null || have.isEmpty) return false;
    growing = true;
    try {
      final got = await next!(have.length);
      final ids = have.map((e) => e.id).toSet();
      final fresh = got.where((e) => ids.add(e.id)).toList();
      if (fresh.isEmpty) {
        end = true;
        return false;
      }
      list = [...have, ...fresh];
      items = Future.value(list!);
      return true;
    } catch (_) {
      end = true;
      return false;
    } finally {
      growing = false;
    }
  }

  /// Asked again without emptying the row (what's on it stays till the new answer comes).
  Future<bool> quietly() async {
    at = DateTime.now();
    try {
      final l = await ask();
      if (l.isEmpty && (list ?? const []).isNotEmpty) return false;
      list = l;
      error = null;
      items = Future.value(l);
      return true;
    } catch (_) {
      return false;
    }
  }

  void again() {
    at = DateTime.now();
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
    Account.i.removeListener(_synced);
    if (customizeMovies == _customize) customizeMovies = null;
    super.dispose();
  }

  @override
  void initState() {
    super.initState();
    customizeMovies = _customize;
    _load();
    // a sync that brought another device's arrangement shows here at once, not only when the app opens again (the
    // owner, 2026-12-21: Sync from the PC changed nothing on the phone)
    Account.i.addListener(_synced);
  }

  bool _wasBusy = false;
  bool _wasIn = Account.i.signedIn;

  void _synced() {
    if (!mounted) return;
    final b = Account.i.busy, inNow = Account.i.signedIn;
    // signed out: Movies as Lumen starts, its own rows in their own order (the owner, 2026-12-22: the account's
    // arrangement stayed); a sync done or a sign-in: the account's
    if ((_wasBusy && !b) || inNow != _wasIn) {
      if (!inNow) {
        // not read again: the clean start is taking the account's arrangement off this phone just now
        setState(() {
          layout = [];
          off = {};
          names = {};
          _remake = true;
        });
      } else {
        _load();
      }
    }
    _wasBusy = b;
    _wasIn = inNow;
  }

  void _load() {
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

  /// An add-on's row key read loosely: the PC and the TV write its link with or without https://, ?… and
  /// /manifest.json, so the same row had another key and the PC's order and names matched nothing here.
  static String _loose(String k) {
    if (!k.startsWith('cat:')) return k;
    final bar = k.indexOf('|');
    if (bar < 0) return k;
    var u = k.substring(4, bar).trim().toLowerCase();
    final sch = u.indexOf('://');
    if (sch > 0) u = u.substring(sch + 3);
    final q = u.indexOf('?');
    if (q >= 0) u = u.substring(0, q);
    for (var again = true; again;) {
      again = false;
      if (u.endsWith('/')) {
        u = u.substring(0, u.length - 1);
        again = true;
      }
      if (u.endsWith('/manifest.json')) {
        u = u.substring(0, u.length - 14);
        again = true;
      }
    }
    return 'cat:$u${k.substring(bar)}';
  }

  /// Another device's keys in the order, the ones off and the names, as this phone's own.
  void _adopt() {
    if (byId.isEmpty) return;
    final mine = {for (final k in byId.keys) _loose(k): k};
    String own(String k) => byId.containsKey(k) ? k : mine[_loose(k)] ?? k;
    layout = [for (final k in layout) own(k)];
    off = {for (final k in off) own(k)};
    names = {for (final e in names.entries) own(e.key): e.value};
  }

  /// Remade from scratch (pulled down at the top), not only when the add-ons changed.
  bool _remake = false;
  Addon? _lumenAddon;
  bool _askingLumen = false;

  void _rows() {
    // the catalogs too: an add-on read again with new catalogs (Bingecat's 21) makes the rows again
    // add-ons off with Lumen's rows: Lumen's own catalog only (Cinemeta's), none of the owner's add-ons or
    // collections (the owner, 2026-12-23: his sports add-ons and collections showed)
    final lumen = AppPrefs.i.moviesAddonsOff && AppPrefs.i.moviesLumenRows;
    if (lumen && _lumenAddon == null && !_askingLumen) {
      final had = Store.i.addons.where((a) => a.url == cinemeta).toList();
      if (had.isNotEmpty) {
        _lumenAddon = had.first;
      } else {
        _askingLumen = true;
        readAddon(cinemeta).then((a) {
          _askingLumen = false;
          if (a != null && mounted) setState(() => _lumenAddon = a);
        });
      }
    }
    final from = lumen ? [if (_lumenAddon != null) _lumenAddon!] : Store.i.addons;
    final key = '${lumen ? 'lumen:' : ''}${from.map((a) => '${a.url}#${a.catalogs.map((c) => '${c.type}/${c.id}').join(',')}').join('|')}';
    if (key == forAddons && !_remake) return;
    forAddons = key;
    // a row already there is kept with what it shows: the add-ons read again (at a sync, at each start) made every
    // row again, empty till its add-on answered, and a live one could stay away (the owner, 2026-12-15: Live Now came
    // and went); one whose add-on didn't answer this time keeps its rows till it does
    final was = _remake ? <String, _Row>{} : byId;
    _remake = false;
    rows = [];
    byId = {};
    for (final a in from) {
      if (a.quietNow) {
        for (final e in was.entries) {
          if (e.key.startsWith('cat:${a.url}|')) {
            rows.add(e.value);
            byId[e.key] = e.value;
          }
        }
        continue;
      }
      for (final c in a.catalogs) {
        final k = 'cat:${a.url}|${c.type}|${c.id}';
        final kept = was[k];
        if (kept != null) {
          rows.add(kept);
          byId[k] = kept;
          continue;
        }
        Future<List<Preview>> ask() => liveCatalogOf(a, c) ? catalogOrFail(a, c).then(notCalledOff) : catalogOrFail(a, c);
        final r = _Row(_rowName(c), catalogKept(a, c), ask)..live = liveCatalogOf(a, c);
        if (!r.live) r.next = (skip) => catalogOrFail(a, c, skip: skip);
        r.key = k;
        rows.add(r);
        byId[k] = r;
      }
    }
    _named();
  }

  void _named() {
    _adopt();
    for (final e in byId.entries) {
      e.value.rename = names[e.key];
    }
  }

  /// Every row there can be, in the owner's order, new ones after.
  List<String> get order {
    // add-ons off for Movies: what the IPTV list has, and only that (the owner, 2026-12-23)
    if (AppPrefs.i.moviesAddonsOff && !AppPrefs.i.moviesLumenRows) return ['continue', 'iptv:movies', 'iptv:series'];
    // Lumen's rows: the spotlight, Continue watching, My list and Lumen's catalog, nothing of the add-ons'
    if (AppPrefs.i.moviesAddonsOff) return ['hero', 'continue', 'mylist', ...byId.keys];
    // the starting collections bring a Genres of their own: this one steps aside while they show
    final cols = Collections.i.starting && Collections.i.all.isNotEmpty;
    final row = AppPrefs.i.sagasAt == 'row';
    final all = ['hero', 'continue', 'mylist', if (row) 'sagas', if (!cols) 'genres', if (AppPrefs.i.iptvMovies) ...['iptv:movies', 'iptv:series'], for (final c in Collections.i.all) 'col:${c['id']}', ...byId.keys];
    final o = [...layout.where(all.contains), ...all.where((k) => !layout.contains(k))];
    // new to an order already made: after My list, where it's found, not under everything (2027-01-01)
    if (row && layout.isNotEmpty && !layout.contains('sagas')) {
      o.remove('sagas');
      o.insert([o.indexOf('mylist'), o.indexOf('continue')].reduce((a, b) => a > b ? a : b) + 1, 'sagas');
    }
    // the large titles always on top when on: moved down they never showed, and Movies opened on Continue watching
    // with no spotlight (the owner, 2026-12-13)
    return ['hero', ...o.where((k) => k != 'hero')];
  }

  String _label(String k) => names[k] ?? _plain(k);

  String _plain(String k) => switch (k) {
        'hero' => 'Featured',
        'continue' => 'Continue watching',
        'mylist' => 'My list',
        'sagas' => 'Sagas',
        'genres' => 'Genres',
        'iptv:movies' => 'Your IPTV · movies',
        'iptv:series' => 'Your IPTV · series',
        _ when k.startsWith('col:') => _colName(k),
        _ => byId[k]?.name ?? k,
      };

  String _colName(String k) {
    final c = firstOr(Collections.i.all, (c) => 'col:${c['id']}' == k);
    final t = '${c?['title'] ?? ''}'.replaceAll('\u200e', '').trim();
    if (t.isNotEmpty) return t;
    final fs = c == null ? const <Map>[] : Collections.folders(c);
    final first = fs.map((f) => '${f['title'] ?? ''}'.trim()).where((x) => x.isNotEmpty).take(2).join(', ');
    return first.isEmpty ? 'A collection' : 'Collection: $first${fs.length > 2 ? '…' : ''}';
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

  /// The Movies page small, its rows in order: the large titles, then each row's name over its posters.
  Widget _pagePreview(List<String> shown) {
    Widget poster(Color c) => Container(
        width: 70, height: 104, margin: const EdgeInsets.only(right: 8), decoration: BoxDecoration(color: c.withValues(alpha: 0.35), borderRadius: BorderRadius.circular(Looks.i.corners)));
    return Container(
      width: 112,
      height: 210,
      padding: const EdgeInsets.all(3),
      decoration: BoxDecoration(borderRadius: BorderRadius.circular(18), border: Border.all(color: Colors.white24)),
      child: ClipRRect(
        borderRadius: BorderRadius.circular(15),
        child: IgnorePointer(
          child: FittedBox(
            fit: BoxFit.cover,
            alignment: Alignment.topCenter,
            child: Container(
              width: 360,
              height: 680,
              color: Ink2.bg,
              child: ClipRect(
                child: OverflowBox(
                  alignment: Alignment.topCenter,
                  maxHeight: double.infinity,
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    if (shown.contains('hero'))
                      Container(
                        height: 230,
                        decoration: const BoxDecoration(gradient: LinearGradient(begin: Alignment.topCenter, end: Alignment.bottomCenter, colors: [Color(0xFF3A2A22), Color(0xFF0E0E10)])),
                        alignment: Alignment.bottomLeft,
                        padding: const EdgeInsets.all(18),
                        child: Container(
                            padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 9),
                            decoration: BoxDecoration(color: Ink2.accent, borderRadius: BorderRadius.circular(20)),
                            child: const Text('Play', style: TextStyle(fontWeight: FontWeight.w700))),
                      ),
                    for (final k in shown.where((k) => k != 'hero').take(7)) ...[
                      Padding(
                        padding: const EdgeInsets.fromLTRB(16, 16, 16, 8),
                        child: Text(_label(k).isEmpty ? (k.startsWith('col:') ? _colName(k) : _plain(k)) : _label(k),
                            maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 20, fontWeight: FontWeight.w700)),
                      ),
                      Padding(
                        padding: const EdgeInsets.only(left: 16),
                        child: Row(children: [for (var n = 0; n < 5; n++) poster(_kind(k).$2)]),
                      ),
                    ],
                  ]),
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }

  /// A row's kind, its icon and colour, for Customize.
  (IconData, Color, String) _kind(String k) {
    if (k == 'hero') return (Icons.auto_awesome_rounded, Ink2.accent, 'The large titles on top');
    if (k == 'continue') return (Icons.history_rounded, const Color(0xFF0A84FF), 'What you were watching');
    if (k == 'sagas') return (Icons.route_rounded, const Color(0xFFBF5AF2), 'Films and series in order');
    if (k == 'mylist') return (Icons.bookmark_rounded, const Color(0xFFFF9F0A), 'What you saved');
    if (k == 'genres') return (Icons.category_rounded, const Color(0xFFBF5AF2), 'Browse by genre');
    if (k.startsWith('iptv:')) return (Icons.live_tv_rounded, const Color(0xFFFF453A), 'From your IPTV');
    if (k.startsWith('col:')) return (Icons.collections_bookmark_rounded, const Color(0xFFFF9F0A), 'Collection');
    final p = k.startsWith('cat:') ? k.substring(4).split('|') : const <String>[];
    final a = p.isEmpty ? null : firstOr(Store.i.addons, (x) => x.url == p.first);
    final type = p.length > 1 ? p[1] : '';
    final who = a == null ? 'Catalog' : 'Catalog · ${a.name}';
    if (type == 'series') return (Icons.tv_rounded, const Color(0xFF64D2FF), who);
    if (type == 'movie') return (Icons.movie_rounded, const Color(0xFF5E5CE6), who);
    return (Icons.sports_rounded, const Color(0xFF30D158), who);
  }

  /// Customize: drag the rows into place, turn one off or on, rename it, or start again. A newer look (the owner,
  /// 2026-12-13): a coloured icon for each kind of row, and a switch in place of the bin.
  Future<void> _customize() async {
    var o = order;
    final gone = Set.of(off);
    var showGone = false;
    Widget row(String k, void Function(void Function()) set, {Widget? handle}) {
      final (icon, color, sub) = _kind(k);
      final on = !gone.contains(k);
      return MenuRow(
        dim: !on,
        lead: [if (handle != null) handle, MenuIcon(icon, color)],
        // shown with no title over it: called by what it is here, not "(no name)" (the owner, 2026-12-13)
        title: _label(k).isEmpty ? (k.startsWith('col:') ? _colName(k) : _plain(k)) : _label(k),
        sub: _label(k).isEmpty ? '$sub · no title over it' : sub,
        trail: [
          if (on) MenuKey(Icons.edit_rounded, 'Rename', () => _rename(k, set)),
          const SizedBox(width: 4),
          Switch(value: on, activeTrackColor: Ink2.accent, onChanged: (v) => set(() => v ? gone.remove(k) : gone.add(k))),
        ],
      );
    }

    await showModalBottomSheet(
      context: context,
      isScrollControlled: true,
      showDragHandle: true,
      backgroundColor: const Color(0xFF121215),
      builder: (c) => StatefulBuilder(
        builder: (c, set) => DraggableScrollableSheet(
          expand: false,
          initialChildSize: 0.88,
          builder: (c, sc) => Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
            const Padding(
              padding: EdgeInsets.fromLTRB(20, 0, 20, 4),
              child: Text('Customize Movies', style: TextStyle(fontSize: 24, fontWeight: FontWeight.w700)),
            ),
            // the page as it'll be, changing as rows move or turn off (the owner, 2026-12-13)
            Padding(
              padding: const EdgeInsets.fromLTRB(16, 0, 16, 8),
              child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
                _pagePreview([for (final k in o) if (!gone.contains(k)) k]),
                const SizedBox(width: 14),
                const Expanded(
                  child: Padding(
                    padding: EdgeInsets.only(top: 6),
                    child: Text('Your Movies page as it\'ll be.\n\nDrag ⠿ to move a row, the switch hides or shows it, the pencil renames it.',
                        style: TextStyle(color: Ink2.soft, fontSize: 13, height: 1.35)),
                  ),
                ),
              ]),
            ),
            Expanded(
              child: ReorderableListView(
                scrollController: sc,
                buildDefaultDragHandles: false,
                padding: const EdgeInsets.symmetric(horizontal: 14),
                onReorder: (a, b) => set(() {
                  if (b > a) b--;
                  o.insert(b, o.removeAt(a));
                }),
                header: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                  // the sagas' key at the top, or their row, as each one likes (the owner, 2027-01-01)
                  SagasPlace(onChanged: (v) => set(() {
                    o.remove('sagas');
                    gone.remove('sagas');
                    if (v == 'row') o.insert(o.length < 3 ? o.length : 3, 'sagas');
                  })),
                  menuHead('Shown · ${o.where((k) => !gone.contains(k)).length}'),
                ]),
                footer: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                  if (gone.isNotEmpty) ...[
                    const SizedBox(height: 8),
                    MenuGroup([
                      MenuRow(
                        lead: const [MenuIcon(Icons.visibility_off_rounded, Color(0xFF8E8E93))],
                        title: 'Hidden · ${gone.length}',
                        sub: showGone ? 'Turn one on to show it again' : 'Rows you turned off',
                        trail: [Icon(showGone ? Icons.expand_less_rounded : Icons.expand_more_rounded, color: Colors.white54), const SizedBox(width: 8)],
                        onTap: () => set(() => showGone = !showGone),
                      ),
                      if (showGone)
                        for (final k in o.where(gone.contains)) row(k, set),
                    ]),
                  ],
                  const SizedBox(height: 12),
                  TextButton.icon(
                      onPressed: () => set(() {
                            o = ['hero', 'continue', 'mylist', if (AppPrefs.i.sagasAt == 'row') 'sagas', 'genres', for (final c in Collections.i.all) 'col:${c['id']}', ...byId.keys];
                            gone.clear();
                          }),
                      icon: const Icon(Icons.restart_alt_rounded),
                      label: const Text('Restore default layout')),
                  const SizedBox(height: 24),
                ]),
                children: [
                  for (var k = 0; k < o.length; k++)
                    if (!gone.contains(o[k]))
                      Padding(
                        key: ValueKey(o[k]),
                        padding: const EdgeInsets.only(bottom: 8),
                        child: MenuGroup([
                          row(o[k], set,
                              handle: ReorderableDragStartListener(index: k, child: const Icon(Icons.drag_indicator_rounded, color: Colors.white38))),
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
        // the same big spotlight as Home's (owner, 2026-12-03: Movies' was smaller)
        // Home's Cine film large at the top (the owner, 2026-12-18: that one for Movies, Movies' old one for Home)
        // the newest films most watched, as on the TV and the PC (the owner, 2026-12-22); the first row with no TMDB key
        final spot = spotlightFilms();
        if (spot == null && rows.isEmpty) return const SizedBox.shrink();
        return CineHero(movies: spot ?? rows.first.items, title: 'Movies', profile: false);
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
                PosterCard(Preview(r), sub: '${r['releaseInfo'] ?? ''}', onTap: () => Navigator.of(context).push(ZoomRoute(builder: (_) => DetailsPage(Preview(r))))),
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
      case 'sagas':
        return SagaRow(heading: _heading(names['sagas'] ?? 'Sagas'));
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
    return SeenBuilder(
      listenable: Listenable.merge([Store.i, Collections.i, AppPrefs.i, Looks.i]),
      builder: (context, _) {
        // add-ons off: the IPTV's movies and series together, as their own page (the owner, 2026-12-23)
        // or Lumen's rows and spotlight, the IPTV playing them (the owner, 2026-12-23), as chosen in Settings
        if (AppPrefs.i.moviesAddonsOff && !AppPrefs.i.moviesLumenRows) return const IptvLibrary();
        _rows();
        final going = AppPrefs.i.moviesAddonsOff && !AppPrefs.i.moviesLumenRows ? Store.i.going.where((p) => IptvVod.isIptv(p.metaId)).toList() : Store.i.going;
        return Scaffold(
          backgroundColor: Ink2.page,
          body: Stack(children: [
            RefreshIndicator(
              onRefresh: () async => setState(() => _remake = true),
              child: ListView(controller: tabScrolls[3], padding: EdgeInsets.zero, children: [
                if (off.contains('hero') || !order.contains('hero') || order.first != 'hero') SizedBox(height: MediaQuery.of(context).padding.top + 56),
                for (var n = 0; n < order.length; n++) ...[
                  // Lumen's rows with add-ons off: every one, whatever was turned off among the add-ons' rows (the
                  // owner, 2026-12-23: Cinemeta's rows were off, and nothing came under Continue watching)
                  if (!off.contains(order[n]) || (AppPrefs.i.moviesAddonsOff && order[n].startsWith('cat:'))) _part(order[n], going),
                  if (n == (order.length > 4 ? 4 : order.length - 1) && !AppPrefs.i.moviesAddonsOff && Collections.i.offersStart) const StartNote(),
                  // your Jellyfin's rows under the first part (the spotlight) when signed in (the owner, 2026-12-08)
                  if (n == 0) const JellyfinRows(),
                ],
                const SizedBox(height: 40),
              ]),
            ),
            Positioned(
              top: MediaQuery.of(context).padding.top + 8,
              right: 14,
              // at the page's top, and up with it: they don't follow you down over the rows (the owner, 2027-01-01)
              child: StayUp(scroll: tabScrolls[3]!, child: Row(children: [
                // Search at the top of Movies, Settings in the bar's round key (the owner, 2026-12-23)
                RoundIcon(Icons.search_rounded, () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const SearchPage())), tip: 'Search', dark: true),
                const SizedBox(width: 8),
                RoundIcon(Icons.calendar_month_rounded, () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const CalendarPage())), tip: 'Calendar', dark: true),
                const SizedBox(width: 8),
                RoundIcon(Icons.video_library_rounded, () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const LibraryPage())), tip: 'Library', dark: true),
                const SizedBox(width: 8),
                if (AppPrefs.i.sagasAt == 'top' && !AppPrefs.i.moviesAddonsOff) ...[
                  RoundIcon(Icons.route_rounded, () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const AllSagas())), tip: 'Sagas', dark: true),
                  const SizedBox(width: 8),
                ],
                RoundIcon(Icons.tune_rounded, _customize, tip: 'Customize', dark: true),
              ])),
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

  /// Its own name from Customize Home, when given; empty shows no name over it (owner, 2026-12-03).
  final String? name;
  const CatalogRowFor(this.k, {super.key, this.name});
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
      Future<List<Preview>> ask() => liveCatalogOf(a, c) ? catalogOrFail(a, c).then(notCalledOff) : catalogOrFail(a, c);
      r = _Row(widget.name ?? catalogLabel(c), catalogKept(a, c), ask)
        ..next = liveCatalogOf(a, c) ? null : ((skip) => catalogOrFail(a, c, skip: skip))
        ..key = widget.k
        ..live = liveCatalogOf(a, c);
    }
    return _CatalogRow(r!);
  }
}

/// Held in Continue watching: what to do with it, as Nuvio and the TV offer (owner, 2026-12-01): its page, a
/// source picked by hand, from the start, watched, or off the row.
Future<void> forgetTitle(BuildContext context, Progress p) async {
  final iptv = IptvVod.isIptv(p.metaId);
  // a newer look (the owner, 2026-12-13): the title with its picture and how far it is, Resume large, the rest in
  // one rounded group, taking it off in red at the end
  // newer still (the owner, 2026-12-14): a coloured square behind each icon, as in Settings
  Widget item(BuildContext c, String label, IconData icon, String value, {Color tint = const Color(0xFF3B82F6), bool red = false, bool last = false}) => InkWell(
        onTap: () => Navigator.pop(c, value),
        child: Container(
          padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 11),
          decoration: BoxDecoration(border: last ? null : Border(bottom: BorderSide(color: Colors.white.withValues(alpha: 0.07)))),
          child: Row(children: [
            Container(
              width: 34,
              height: 34,
              decoration: BoxDecoration(color: red ? const Color(0xFFFF453A) : tint, borderRadius: BorderRadius.circular(10)),
              child: Icon(icon, size: 19, color: Colors.white),
            ),
            const SizedBox(width: 14),
            Expanded(
                child: Text(label,
                    style: TextStyle(fontSize: 16, fontWeight: FontWeight.w600, color: red ? const Color(0xFFFF6961) : Colors.white))),
            if (!red) const Icon(Icons.chevron_right_rounded, color: Ink2.faint, size: 20),
          ]),
        ),
      );
  final what = p.what.split(' ·').first.trim();
  final left = p.left;
  // the whole sheet, its own height: held to half the screen it cut off the red row at the bottom, under the
  // iPhone's home bar, where a tap is taken by the phone (the owner, 2026-12-14: three tries to take one off)
  final choice = await showModalBottomSheet<String>(
    context: context,
    backgroundColor: const Color(0xFF121215),
    showDragHandle: true,
    isScrollControlled: true,
    useSafeArea: true,
    shape: const RoundedRectangleBorder(borderRadius: BorderRadius.vertical(top: Radius.circular(28))),
    builder: (c) => SafeArea(
      minimum: const EdgeInsets.only(bottom: 12),
      child: SingleChildScrollView(
        child: Padding(
        padding: const EdgeInsets.fromLTRB(18, 0, 18, 12),
        child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          Row(children: [
            Container(
              decoration: BoxDecoration(borderRadius: BorderRadius.circular(12), boxShadow: const [BoxShadow(color: Colors.black54, blurRadius: 14, offset: Offset(0, 6))]),
              child: Pic(p.poster, width: 64, height: 94, radius: 12),
            ),
            const SizedBox(width: 14),
            Expanded(
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Text(p.name, maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 19, fontWeight: FontWeight.w700, height: 1.15)),
                if (what.isNotEmpty) ...[
                  const SizedBox(height: 3),
                  Text(what, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Ink2.soft, fontSize: 13)),
                ],
                if (p.done > 0) ...[
                  const SizedBox(height: 10),
                  Row(children: [
                    Expanded(
                      child: ClipRRect(
                        borderRadius: BorderRadius.circular(3),
                        child: LinearProgressIndicator(value: p.done, minHeight: 4, backgroundColor: Colors.white12, color: Ink2.accent),
                      ),
                    ),
                    if (left.isNotEmpty) ...[
                      const SizedBox(width: 10),
                      Text(left, style: const TextStyle(color: Ink2.faint, fontSize: 12, fontWeight: FontWeight.w600)),
                    ],
                  ]),
                ],
              ]),
            ),
          ]),
          const SizedBox(height: 18),
          FilledButton.icon(
            style: FilledButton.styleFrom(
                backgroundColor: Ink2.accent,
                foregroundColor: Colors.white,
                padding: const EdgeInsets.symmetric(vertical: 15),
                shape: const StadiumBorder()),
            onPressed: () => Navigator.pop(c, 'resume'),
            icon: const Icon(Icons.play_arrow_rounded),
            label: Text(p.done > 0 ? 'Resume' : 'Play', style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700)),
          ),
          const SizedBox(height: 12),
          ClipRRect(
            borderRadius: BorderRadius.circular(16),
            child: Material(
              color: const Color(0xFF1E1E23),
              child: Column(children: [
                if (!iptv) item(c, 'Go to details', Icons.info_rounded, 'details', tint: const Color(0xFF0A84FF)),
                if (!iptv) item(c, 'Choose the source', Icons.cloud_rounded, 'pick', tint: const Color(0xFF8B5CF6)),
                if (!iptv) item(c, 'Start from the beginning', Icons.replay_rounded, 'start', tint: const Color(0xFFFF9F0A)),
                item(c, 'Mark as watched', Icons.check_rounded, 'watched', tint: const Color(0xFF30D158), last: true),
              ]),
            ),
          ),
          const SizedBox(height: 12),
          ClipRRect(
            borderRadius: BorderRadius.circular(16),
            child: Material(
              color: const Color(0xFF1E1E23),
              child: item(c, 'Remove from Continue watching', Icons.delete_outline_rounded, 'remove', red: true, last: true),
            ),
          ),
        ]),
      ),
    ),
    ),
  );
  if (choice == null) return;
  // taken off whether or not the card that opened this is still there: the row redrawn meanwhile (a sync, a
  // reading) dropped the choice, and it took three tries (the owner, 2026-12-14)
  if (choice == 'remove' || choice == 'watched') {
    if (choice == 'watched') await Seen.i.mark(p.videoId, true);
    await Store.i.forget(p.metaId);
    return;
  }
  // the card gone meanwhile: the app's own page carries it out
  final ctx = context.mounted ? context : lumenNav.currentContext;
  if (ctx == null || !ctx.mounted) return;
  context = ctx;
  final t = Preview({'id': p.metaId, 'type': p.type, 'name': p.name, 'poster': p.poster});
  switch (choice) {
    case 'resume':
      resumeTitle(context, p);
    case 'details':
      Navigator.of(context).push(ZoomRoute(builder: (_) => DetailsPage(t)));
    case 'pick':
      await watch(context, t, p.videoId, what: p.what, startMs: p.posMs, pick: true);
    case 'start':
      await watch(context, t, p.videoId, what: p.what, fromStart: true);
  }
}

/// Continue watching: its page first, then it plays, so Back lands on the page (as on the TV).
void resumeTitle(BuildContext context, Progress p) {
  // your Jellyfin's films and series: their own page
  if (Jellyfin.isJf(p.metaId)) {
    openJfFromProgress(context, p);
    return;
  }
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
  // an episode finished, the next not known when it was left: its page, which offers the next one
  if (!AppPrefs.i.resumeAtOnce || p.finished) {
    Navigator.of(context).push(ZoomRoute(builder: (_) => DetailsPage(t)));
    return;
  }
  watch(context, t, p.videoId, what: p.what, startMs: p.posMs);
}

Widget _heading(String s) => s.isEmpty ? const SizedBox(height: 14) : Padding(padding: const EdgeInsets.fromLTRB(20, 20, 20, 10), child: Text(s, style: const TextStyle(fontSize: 19, fontWeight: FontWeight.w700)));

/// A row whose add-on didn't answer (an AI one can take long): said why, with a way to ask again.
class _CatalogRow extends StatefulWidget {
  final _Row r;
  const _CatalogRow(this.r);
  @override
  State<_CatalogRow> createState() => _CatalogRowState();
}

class _CatalogRowState extends State<_CatalogRow> with WidgetsBindingObserver {
  Timer? _fresh;

  @override
  void initState() {
    super.initState();
    // a live row: its games read again every 3 minutes while it's on screen, and at once when it was long ago;
    // every 45 seconds while it came back empty or unanswered, and again when Lumen is opened after a while (the
    // owner, 2026-12-15: a Live Now row came and went, and came back only when he turned it off and on)
    if (widget.r.live) {
      WidgetsBinding.instance.addObserver(this);
      if (DateTime.now().difference(widget.r.at).inMinutes >= 3) _again();
      _fresh = Timer.periodic(const Duration(seconds: 45), (_) {
        final r = widget.r;
        final bare = r.error != null || (r.list?.isEmpty ?? false);
        if (bare || DateTime.now().difference(r.at).inSeconds >= 170) _again();
      });
    }
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState s) {
    if (s == AppLifecycleState.resumed && DateTime.now().difference(widget.r.at).inSeconds >= 60) _again();
  }

  bool _asking = false;

  Future<void> _again() async {
    if (_asking) return;
    _asking = true;
    try {
      if (await widget.r.quietly() && mounted) setState(() {});
    } finally {
      _asking = false;
    }
  }

  @override
  void dispose() {
    _fresh?.cancel();
    if (widget.r.live) WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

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
        title: Text(widget.r.title, style: const TextStyle(fontWeight: FontWeight.w700)),
        subtitle: Text(why, style: const TextStyle(color: Ink2.faint)),
        trailing: const Icon(Icons.refresh_rounded),
        onTap: () => setState(widget.r.again),
      );

  Widget _shown(List<Preview> list, {bool done = false}) {
    final r = widget.r;
    if (list.isEmpty && (done || r.list != null)) {
      return r.asked ? _trouble('Its add-on answered, but the row is empty right now. Tap to ask again.') : const SizedBox.shrink();
    }
    // wide cards when chosen for this row, or when its add-on asks for them (live events, channels)
    final chosen = AppPrefs.i.rowShapes[r.key];
    final asked = list.isNotEmpty && list.where((t) => '${t.raw['posterShape'] ?? ''}' == 'landscape').length * 2 >= list.length;
    final wide = chosen == 'wide' || (chosen == null && asked);
    return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
      if (r.title.isNotEmpty) _heading(r.title) else const SizedBox(height: 14),
      SizedBox(
        height: Looks.i.rowH,
        child: list.isEmpty
            ? const Center(child: CircularProgressIndicator())
            : r.next == null
                ? ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 16), children: [
                    for (final t in list.take(30))
                      PosterCard(t, sub: t.year, wide: wide, onTap: () => Navigator.of(context).push(ZoomRoute(builder: (_) => DetailsPage(t)))),
                  ])
                // more as it's scrolled to its end, as on the TV (the owner, 2026-12-18)
                : ListView.builder(
                    scrollDirection: Axis.horizontal,
                    padding: const EdgeInsets.symmetric(horizontal: 16),
                    itemCount: list.length + (r.end ? 0 : 1),
                    itemBuilder: (c, k) {
                      if (k >= list.length - 8 && !r.end && !r.growing) {
                        Future.microtask(() async {
                          if (await r.grow() || r.end) {
                            if (mounted) setState(() {});
                          }
                        });
                      }
                      if (k >= list.length) {
                        return SizedBox(width: 60, child: Center(child: SizedBox(width: 22, height: 22, child: CircularProgressIndicator(strokeWidth: 2.5, color: Colors.white.withValues(alpha: 0.5)))));
                      }
                      final t = list[k];
                      return PosterCard(t, sub: t.year, wide: wide, onTap: () => Navigator.of(context).push(ZoomRoute(builder: (_) => DetailsPage(t))));
                    },
                  ),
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
  /// A wide picture (16:9) in the poster's place, as Nuvio shows live events and channels.
  final bool wide;
  const PosterCard(this.t, {required this.sub, required this.onTap, this.done, this.onHold, this.w, this.wide = false});
  @override
  Widget build(BuildContext context) {
    final pw = w ?? Looks.i.posterW;
    // wide: as tall as three quarters of a poster, so the row keeps its height
    final ph = wide ? pw * 1.5 * 0.75 : pw * 1.5;
    final cw = wide ? ph * 16 / 9 : pw;
    final art = wide && t.background.isNotEmpty ? t.background : t.poster;
    // this card's picture's own place (stable while it's on screen): the page grows out of it and goes back into it
    final tag = GlobalObjectKey(context);
    // its page's picture readied while it's on screen
    Ready.warm(context, t);
    return GestureDetector(
      // its page's things asked from the moment the finger touches it
      onTapDown: (_) => Ready.prepare(context, t),
      onTap: () async {
        if (PosterHero.busy) return;
        PosterHero.busy = true;
        // opens at once (a third of a second at most for what's not here yet); the page fills in in one go
        // (the owner, 2026-12-17: waiting for all of it took a second or two)
        try {
          // opens at once; the page shows its picture the moment it's here (the owner, 2026-12-17)
          Ready.prepare(context, t);
        } finally {
          PosterHero.busy = false;
        }
        if (!context.mounted) return;
        PosterHero.next = tag;
        onTap();
        // not a page that took it (a live event plays at once): forgotten
        Future.delayed(const Duration(seconds: 2), () {
          if (PosterHero.next == tag) PosterHero.next = null;
        });
      },
      onLongPress: onHold ?? (hasTitleMenu(t) ? () => titleMenu(context, t) : null),
      child: Container(
        width: cw,
        margin: const EdgeInsets.symmetric(horizontal: 4),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Stack(children: [
            KeyedSubtree(
              key: tag,
              child: ValueListenableBuilder<Object?>(
                valueListenable: PosterHero.open,
                builder: (c, open, _) => open == tag
                    ? SizedBox(width: cw, height: ph)
                    : Pic(art, width: cw, height: ph, label: t.name, radius: Looks.i.corners),
              ),
            ),
            // the rating on every poster: the catalog's, else asked once of the add-on's details
            ListenableBuilder(
              listenable: Listenable.merge([Ratings.i, Looks.i]),
              builder: (context, _) {
                final r = !Looks.i.stars ? '' : t.rating.isNotEmpty ? t.rating : Ratings.i.of(t);
                if (r.isEmpty) return const SizedBox.shrink();
                return Positioned(
                  right: 6,
                  top: 6,
                  child: Container(
                    padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2),
                    decoration: BoxDecoration(color: Colors.black.withValues(alpha: 0.65), borderRadius: BorderRadius.circular(8)),
                    child: Text('★ $r', style: const TextStyle(fontWeight: FontWeight.w600, fontSize: 11.5)),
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
  Future<List<Preview>> _browse(String k) => _discover[k] ??= _newest(k);

  /// The newest films (the owner, 2026-12-18): an add-on's "new" or "latest" catalog; else this year's (and last
  /// year's) from a catalog by year; else the first catalog, newest first.
  Future<List<Preview>> _newest(String k) async {
    final cats = [for (final a in Store.i.addons) for (final c in a.catalogs) if (c.type == k && !liveCatalogOf(a, c)) (a, c)];
    final fresh = RegExp(r'\b(new|newest|latest|recent|estrenos?|nuevas?|now ?playing|in ?theaters)\b');
    for (final (a, c) in cats) {
      if (!fresh.hasMatch('${c.name} ${c.id}'.toLowerCase().replaceAll(RegExp(r'[_\-.]'), ' '))) continue;
      try {
        final l = await catalogOrFail(a, c);
        if (l.isNotEmpty) return l;
      } catch (_) {}
    }
    final y = DateTime.now().year;
    for (final (a, c) in cats) {
      if (!c.genres.contains('$y')) continue;
      try {
        final got = [...await catalogOrFail(a, c, genre: '$y'), if (c.genres.contains('${y - 1}')) ...await catalogOrFail(a, c, genre: '${y - 1}')];
        if (got.isNotEmpty) return got;
      } catch (_) {}
    }
    for (final (a, c) in cats) {
      try {
        final l = await catalogOrFail(a, c);
        if (l.isEmpty) continue;
        int year(Preview p) => int.tryParse(RegExp(r'\d{4}').firstMatch(p.year)?.group(0) ?? '') ?? 0;
        return [...l]..sort((p, q) => year(q).compareTo(year(p)));
      } catch (_) {}
    }
    return <Preview>[];
  }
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

  // the keyboard put away: a key beside the box, a tap outside it, or scrolling the results (the owner,
  // 2026-12-13: nothing took it away)
  final typing = FocusNode();

  @override
  void dispose() {
    wait?.cancel();
    typing.dispose();
    super.dispose();
  }
  @override
  Widget build(BuildContext context) {
    // add-ons off: the search key looks in the IPTV's own movies and series (the owner, 2026-12-23)
    if (AppPrefs.i.moviesAddonsOff) return IptvLibrary(searchFirst: true, page: hasBack(context));
    return Scaffold(
      backgroundColor: Ink2.page,
      body: GestureDetector(
        behavior: HitTestBehavior.translucent,
        onTap: () => typing.unfocus(),
        child: NotificationListener<ScrollStartNotification>(
        onNotification: (n) {
          if (n.dragDetails != null) typing.unfocus();
          return false;
        },
        child: SafeArea(
        child: Column(children: [
          Padding(
            padding: const EdgeInsets.all(16),
            child: Row(children: [
              Expanded(
            child: TextField(
              focusNode: typing,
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
              ListenableBuilder(
                listenable: typing,
                builder: (_, __) => typing.hasFocus
                    ? Padding(
                        padding: const EdgeInsets.only(left: 8),
                        child: IconButton.filledTonal(
                          tooltip: 'Hide the keyboard',
                          onPressed: () => typing.unfocus(),
                          icon: const Icon(Icons.keyboard_hide_rounded),
                        ),
                      )
                    : const SizedBox.shrink(),
              ),
            ]),
          ),
          Expanded(
            child: found == null
                // the recent searches, when kept (Settings → The app → Appearance)
                ? CustomScrollView(slivers: [
                    // no recent searches, no Movies/Series keys: the search box, then the newest films (the owner,
                    // 2026-12-18)
                    const SliverToBoxAdapter(child: SizedBox(height: 6)),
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
                              for (final t in s.data!) PosterCard(t, sub: t.year, onTap: () => Navigator.of(context).push(ZoomRoute(builder: (_) => DetailsPage(t)))),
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
                              children: [for (final t in part) PosterCard(t, sub: t.year, onTap: () => Navigator.of(context).push(ZoomRoute(builder: (_) => DetailsPage(t))))],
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
        ),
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
                backgroundColor: const Color(0xFF1C1C1F),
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
      backgroundColor: Ink2.page,
      appBar: AppBar(backgroundColor: Ink2.bar, title: Text(widget.genre)),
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
                      for (final t in items) PosterCard(t, sub: t.year, onTap: () => Navigator.of(context).push(ZoomRoute(builder: (_) => DetailsPage(t)))),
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
                  if (pic.isNotEmpty) netImage(sharp(pic), fit: BoxFit.cover, errorBuilder: (_, __, ___) => const SizedBox.shrink()),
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
                      child: Text(p.left, style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 12)),
                    ),
                  ),
                  Positioned(
                    left: 12,
                    right: 12,
                    bottom: 12,
                    child: Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisSize: MainAxisSize.min, children: [
                      if (what.isNotEmpty) Text(what, style: const TextStyle(fontSize: 11.5, fontWeight: FontWeight.w700, color: Colors.white70)),
                      Text(p.name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w800)),
                      if ((e?.title ?? '').isNotEmpty)
                        Text(e!.title, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w600, color: Colors.white70)),
                    ]),
                  ),
                  Positioned(
                    left: 0,
                    right: 0,
                    bottom: 0,
                    child: LinearProgressIndicator(value: p.done.clamp(0.03, 1.0).toDouble(), minHeight: 4, color: Ink2.accent, backgroundColor: Colors.white24),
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
