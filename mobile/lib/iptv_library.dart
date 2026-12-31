import 'package:flutter/material.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'home.dart' show PosterCard, continueCard;
import 'iptv_link.dart';
import 'iptv_vod.dart';
import 'looks.dart';
import 'net_image.dart';
import 'seen.dart';
import 'store.dart';
import 'ui.dart';
import 'vod_lang.dart';
import 'tab_seen.dart';

/// The IPTV's own movies and series together, in one place (the owner, 2026-12-23: not two tabs, the bar has no
/// room): All, Movies or Series on top, a category to choose, and rows by category, a grid or a list.
class IptvLibrary extends StatefulWidget {
  /// 'all', 'movie' or 'series' to start on.
  final String kind;
  /// Opened as a page (See all), with a way back; else it is the Movies tab itself.
  final bool page;
  /// Opened from the search key with add-ons off: the search box open at once (the owner, 2026-12-23).
  final bool searchFirst;
  const IptvLibrary({super.key, this.kind = 'all', this.page = false, this.searchFirst = false});
  @override
  State<IptvLibrary> createState() => _IptvLibraryState();
}

class _IptvLibraryState extends State<IptvLibrary> {
  late String kind = widget.kind;
  String cat = '', q = '';
  /// 'rows', 'grid' or 'list', kept on the phone.
  String view = 'grid';
  late bool searching = widget.searchFirst;
  final typing = TextEditingController();
  /// The languages kept (empty: all), chosen in Settings → Movies (the owner, 2026-12-23: not on this page).
  Set<String> get langs => IptvLangs.i.kept;
  /// How they're ordered: 'added', 'az', 'rating' or 'year'.
  String sort = 'added';
  /// Only the titles in My list (the heart).
  bool mine = false;
  /// Filters (the owner's reference app's): at least this rating, these decades, watched or not, 4K or HD.
  int minRating = 0;
  Set<String> decades = {}, quality = {};
  String status = 'any';
  /// Choosing several titles at once (the checklist key): their ids.
  Set<IptvItem>? picked;
  Set<String> hidden = {};
  /// One tile per film or series, its copies (languages, qualities) under Versions on its page.
  bool one = true;

  // the titles by category, made again only when the lists, the kind or the language change
  int _madeFor = -1;
  final Map<String, List<IptvItem>> _byCat = {};
  List<IptvItem> _items = [];
  /// A tile's other copies, by the one shown.
  final Map<IptvItem, List<IptvItem>> _copies = {};

  @override
  void initState() {
    super.initState();
    SharedPreferences.getInstance().then((p) {
      if (mounted) {
        setState(() {
          view = p.getString('iptv_view') ?? 'grid';
          sort = p.getString('iptv_sort') ?? 'provider';
          hidden = (p.getStringList('iptv_hidden') ?? const <String>[]).toSet();
          one = p.getBool('iptv_one') ?? true;
          _madeFor = -1;
        });
      }
    });
    Future.microtask(IptvVod.i.load);
  }

  @override
  void dispose() {
    typing.dispose();
    super.dispose();
  }

  void _setView(String v) {
    setState(() => view = v);
    SharedPreferences.getInstance().then((p) => p.setString('iptv_view', v));
  }

  void _setSort(String v) {
    setState(() {
      sort = v;
      _madeFor = -1;
    });
    SharedPreferences.getInstance().then((p) => p.setString('iptv_sort', v));
  }

  void _setOne(bool v) {
    setState(() {
      one = v;
      _madeFor = -1;
    });
    SharedPreferences.getInstance().then((p) => p.setBool('iptv_one', v));
  }

  List<IptvItem> get _all {
    final v = IptvVod.i;
    return switch (kind) { 'movie' => v.movies, 'series' => v.series, _ => [...v.movies, ...v.series]..sort((a, b) => b.added - a.added) };
  }

  /// Category ids to names, movies' and series' (the same id can be both: kept apart by kind).
  Map<String, String> get _cats {
    final v = IptvVod.i;
    return {
      if (kind != 'series') for (final e in v.movieCats.entries) 'm:${e.key}': e.value,
      if (kind != 'movie') for (final e in v.seriesCats.entries) 's:${e.key}': e.value,
    };
  }

  static String _key(IptvItem t) => '${t.kind == 'series' ? 's' : 'm'}:${t.cat}';

  void _group() {
    final v = IptvVod.i;
    final stamp = Object.hash(v.movies.length, v.series.length, kind, langs.join(','), one, sort, hidden.length);
    if (stamp == _madeFor) return;
    _madeFor = stamp;
    final all = _all;
    // the languages kept (Settings → Movies): theirs, and the ones in several (MULTI) with them
    final base = (langs.isEmpty ? all : all.where((t) => langs.contains(t.lang) || t.lang == 'MULTI')).where((t) => !hidden.contains(t.metaId)).toList();
    switch (sort) {
      case 'provider':
        base.sort((a, b) => a.order - b.order);
      case 'az':
        base.sort((a, b) => a.clean.toLowerCase().compareTo(b.clean.toLowerCase()));
      case 'rating':
        base.sort((a, b) => (double.tryParse(b.rating) ?? 0).compareTo(double.tryParse(a.rating) ?? 0));
      case 'year':
        base.sort((a, b) => b.year.compareTo(a.year));
    }
    _copies.clear();
    if (one) {
      _items = [];
      for (final g in oneTile(base, langs.length == 1 ? langs.first : '')) {
        _items.add(g.first);
        if (g.length > 1) _copies[g.first] = g;
      }
    } else {
      _items = base;
    }
    _byCat.clear();
    for (final t in _items) {
      (_byCat[_key(t)] ??= []).add(t);
    }
  }

  List<IptvItem> get _shown {
    final words = q.toLowerCase().split(' ').where((w) => w.isNotEmpty).toList();
    var base = cat.isEmpty ? _items : (_byCat[cat] ?? const <IptvItem>[]);
    if (mine) base = base.where((t) => Store.i.kept(t.metaId)).toList();
    if (minRating > 0) base = base.where((t) => (double.tryParse(t.rating) ?? 0) >= minRating).toList();
    if (decades.isNotEmpty) {
      base = base.where((t) {
        final y = int.tryParse(t.year.length >= 4 ? t.year.substring(0, 4) : '') ?? 0;
        return decades.contains(y == 0 ? '' : y < 1990 ? 'old' : '${y ~/ 10 * 10}s');
      }).toList();
    }
    if (quality.isNotEmpty) {
      base = base.where((t) {
        final tags = t.tags;
        final uhd = tags.contains('4K') || tags.contains('UHD');
        return (quality.contains('4K') && uhd) || (quality.contains('HD') && !uhd);
      }).toList();
    }
    if (status != 'any') {
      final going = {for (final p in Store.i.going) p.metaId};
      base = base.where((t) {
        final on = going.contains(t.metaId), done = Seen.i.done(t.metaId);
        return switch (status) { 'in' => on, 'seen' => done, _ => !on && !done };
      }).toList();
    }
    if (words.isEmpty) return base;
    return base.where((t) {
      final n = t.name.toLowerCase();
      return words.every(n.contains);
    }).toList();
  }

  // Movies' own page, with the big picture, the scores and the story (the owner, 2026-12-23)
  void _open(IptvItem t) => openIptvTitle(context, t, copies: _copies[t] ?? const []);

  Future<void> _pickCat() async {
    final cats = _cats;
    final used = [for (final k in cats.keys) if ((_byCat[k] ?? const []).isNotEmpty) k];
    final got = await showModalBottomSheet<String>(
      context: context,
      isScrollControlled: true,
      backgroundColor: const Color(0xFF141416),
      shape: const RoundedRectangleBorder(borderRadius: BorderRadius.vertical(top: Radius.circular(24))),
      builder: (c) => _CatSheet(cats: cats, used: used, counts: {for (final k in used) k: _byCat[k]!.length}, total: _items.length, now: cat),
    );
    if (got != null && mounted) setState(() => cat = got);
  }

  @override
  Widget build(BuildContext context) {
    return SeenBuilder(
      listenable: Listenable.merge([IptvVod.i, Store.i, Looks.i, IptvLangs.i]),
      builder: (context, _) {
        _group();
        final v = IptvVod.i;
        final shown = _shown;
        final catName = cat.isEmpty ? (kind == 'movie' ? 'All movies' : kind == 'series' ? 'All series' : 'All titles') : (_cats[cat] ?? 'A category');
        final top = MediaQuery.of(context).padding.top;
        return Scaffold(
          backgroundColor: Ink2.page,
          body: Stack(children: [
            Column(children: [
            SizedBox(height: top + 8),
            // the title and its round buttons: what and in which order, how it's shown, one tile per film, search
            // (the owner, 2026-12-23: as his reference app's Movies)
            Padding(
              padding: const EdgeInsets.fromLTRB(18, 4, 14, 6),
              child: Row(children: [
                if (widget.page) IconButton(onPressed: () => Navigator.of(context).pop(), icon: const Icon(Icons.arrow_back_ios_new_rounded, size: 20)),
                Expanded(
                  child: picked != null
                      ? Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                          Text('${picked!.length} selected', style: const TextStyle(fontSize: 28, fontWeight: FontWeight.w700, letterSpacing: -0.6)),
                          const Text('Tap titles to select', style: TextStyle(color: Ink2.soft, fontSize: 13)),
                        ])
                      : searching
                      ? TextField(
                          controller: typing,
                          autofocus: true,
                          style: const TextStyle(fontSize: 18),
                          decoration: InputDecoration(hintText: kind == 'series' ? 'Search series' : kind == 'movie' ? 'Search movies' : 'Search movies and series', border: InputBorder.none),
                          onChanged: (s) => setState(() => q = s.trim()),
                        )
                      : FittedBox(
                          fit: BoxFit.scaleDown,
                          alignment: Alignment.centerLeft,
                          child: Text(kind == 'movie' ? 'Movies' : kind == 'series' ? 'Series' : 'Movies & Series',
                              style: const TextStyle(fontSize: 25, fontWeight: FontWeight.w700, letterSpacing: -0.6)),
                        ),
                ),
                if (picked != null) ...[
                  _Round(Icons.done_all_rounded, () => setState(() => picked = {...picked!, ..._shown})),
                  const SizedBox(width: 8),
                  _Round(Icons.close_rounded, () => setState(() => picked = null), on: true),
                ] else if (!searching) ...[
                  _Round(Icons.tune_rounded, _filterSheet),
                  const SizedBox(width: 6),
                  Builder(builder: (b) => _Round(view == 'rows' ? Icons.view_agenda_outlined : view == 'grid' ? Icons.grid_view_rounded : Icons.view_list_rounded, () => _viewSheet(b))),
                  const SizedBox(width: 8),
                  _Round(Icons.checklist_rounded, () => setState(() {
                        picked = {};
                        if (view == 'rows') view = 'grid';
                      })),
                  const SizedBox(width: 8),
                ],
                if (picked == null) _Round(searching ? Icons.close_rounded : Icons.search_rounded, () => setState(() {
                      searching = !searching;
                      if (!searching) {
                        typing.clear();
                        q = '';
                      }
                    })),
              ]),
            ),
            // the category, how many and in which order; the heart: My list only
            Padding(
              padding: const EdgeInsets.fromLTRB(14, 4, 14, 8),
              child: Row(children: [
                Expanded(
                  child: Material(
                    color: Ink2.card,
                    shape: const StadiumBorder(side: BorderSide(color: Colors.white10)),
                    child: InkWell(
                      customBorder: const StadiumBorder(),
                      onTap: _pickCat,
                      child: Padding(
                        padding: const EdgeInsets.fromLTRB(14, 10, 8, 10),
                        child: Row(children: [
                          const Icon(Icons.layers_outlined, size: 19, color: Ink2.soft),
                          const SizedBox(width: 8),
                          Flexible(child: Text(catName, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w600, fontSize: 15))),
                          const SizedBox(width: 8),
                          Expanded(
                            child: Text('${_count(shown.length)} titles · ${_sortNames[sort]}',
                                maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Ink2.soft, fontSize: 13.5)),
                          ),
                          if (cat.isNotEmpty) GestureDetector(onTap: () => setState(() => cat = ''), child: const Icon(Icons.close_rounded, size: 19, color: Ink2.soft)),
                          const Icon(Icons.expand_more_rounded, color: Ink2.soft),
                        ]),
                      ),
                    ),
                  ),
                ),
                const SizedBox(width: 8),
                _Round(mine ? Icons.favorite_rounded : Icons.favorite_border_rounded, () => setState(() => mine = !mine), on: mine),
              ]),
            ),
            Expanded(
              // loading, said in words: a big catalog takes a while the first time (the owner, 2026-12-23)
              child: _all.isEmpty && (v.loading || v.trouble == null)
                  ? const Center(
                      child: Column(mainAxisSize: MainAxisSize.min, children: [
                        CircularProgressIndicator(),
                        SizedBox(height: 16),
                        Text('Loading your IPTV\'s movies and series…', style: TextStyle(fontWeight: FontWeight.w600)),
                        SizedBox(height: 4),
                        Text('The first time takes a little while.', style: TextStyle(color: Ink2.soft, fontSize: 13)),
                      ]),
                    )
                  : _all.isEmpty
                      ? Center(
                          child: Padding(
                            padding: const EdgeInsets.all(30),
                            child: Text(v.trouble ?? 'Your IPTV\'s movies and series will show here.', textAlign: TextAlign.center, style: const TextStyle(color: Ink2.soft)),
                          ),
                        )
                      : view == 'grid' || (view == 'rows' && (cat.isNotEmpty || q.isNotEmpty))
                          ? _grid(shown)
                          : view == 'list'
                              ? _list(shown)
                              : _rows(),
            ),
          ]),
            // choosing several: a short bar above the app's own, at the foot (the owner, 2026-12-23: it took the
            // whole screen)
            if (picked != null) Positioned(left: 0, right: 0, bottom: 96, child: _pickBar()),
          ]),
        );
      },
    );
  }

  static String _count(int n) {
    final s = '$n';
    final b = StringBuffer();
    for (var i = 0; i < s.length; i++) {
      if (i > 0 && (s.length - i) % 3 == 0) b.write(',');
      b.write(s[i]);
    }
    return b.toString();
  }

  static const _sortNames = {'provider': 'Provider order', 'added': 'Recently added', 'az': 'A–Z', 'year': 'Year', 'rating': 'Rating'};

  /// Filters, as the owner's reference app has them: the order, a rating, decades, watched or not, quality, and the
  /// languages kept (the same as Settings → Movies).
  void _filterSheet() => showModalBottomSheet<void>(
        context: context,
        isScrollControlled: true,
        backgroundColor: const Color(0xFF1C1C1F),
        shape: const RoundedRectangleBorder(borderRadius: BorderRadius.vertical(top: Radius.circular(26))),
        builder: (c) => _Filters(this),
      );

  /// Rows, Grid or List, in a small menu under its key.
  Future<void> _viewSheet(BuildContext from) async {
    final box = from.findRenderObject() as RenderBox;
    final at = box.localToGlobal(Offset(0, box.size.height + 6));
    final got = await showMenu<String>(
      context: context,
      color: const Color(0xFF26262A),
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(20)),
      position: RelativeRect.fromLTRB(at.dx - 200, at.dy, 16, 0),
      items: [
        for (final (id, icon, name, text) in const [
          ('rows', Icons.view_agenda_outlined, 'Rows', 'Categories as rows'),
          ('grid', Icons.grid_view_rounded, 'Grid', 'All titles as posters'),
          ('list', Icons.view_list_rounded, 'List', 'All titles with descriptions'),
        ])
          PopupMenuItem<String>(
            value: id,
            child: SizedBox(
              width: 240,
              child: Row(children: [
                Icon(icon, color: view == id ? Ink2.accent : Colors.white70, size: 22),
                const SizedBox(width: 14),
                Expanded(
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    Text(name, style: const TextStyle(fontWeight: FontWeight.w600, fontSize: 15)),
                    Text(text, style: const TextStyle(color: Ink2.soft, fontSize: 12.5)),
                  ]),
                ),
                if (view == id) Icon(Icons.check_rounded, color: Ink2.accent, size: 20),
              ]),
            ),
          ),
      ],
    );
    if (got != null) _setView(got);
  }

  // ---- choosing several at once ----

  Future<void> _keepPicked() async {
    final l = picked ?? const <IptvItem>{};
    for (final t in l) {
      if (!Store.i.kept(t.metaId)) await Store.i.keep(t.cleanPreview.raw, true);
    }
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text('${l.length} added to My list')));
    setState(() => picked = null);
  }

  Future<void> _hidePicked() async {
    final l = picked ?? const <IptvItem>{};
    final p = await SharedPreferences.getInstance();
    hidden = {...hidden, for (final t in l) t.metaId};
    await p.setStringList('iptv_hidden', hidden.toList());
    if (!mounted) return;
    setState(() {
      picked = null;
      _madeFor = -1;
    });
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(
      content: Text('${l.length} hidden'),
      action: SnackBarAction(
        label: 'Undo',
        onPressed: () async {
          hidden = hidden.difference({for (final t in l) t.metaId});
          await p.setStringList('iptv_hidden', hidden.toList());
          if (mounted) setState(() => _madeFor = -1);
        },
      ),
    ));
  }

  Widget _pickBar() => Material(
        color: Colors.transparent,
        child: Container(
          margin: const EdgeInsets.fromLTRB(16, 0, 16, 10),
          padding: const EdgeInsets.symmetric(vertical: 8),
          decoration: BoxDecoration(color: const Color(0xF21C1C1F), borderRadius: BorderRadius.circular(34), border: Border.all(color: Colors.white10)),
          child: Row(children: [
            for (final (icon, name, go) in [
              (Icons.favorite_border_rounded, 'My list', _keepPicked),
              (Icons.visibility_off_outlined, 'Hide', _hidePicked),
              (Icons.close_rounded, 'Cancel', () async => setState(() => picked = null)),
            ])
              Expanded(
                child: InkWell(
                  borderRadius: BorderRadius.circular(20),
                  onTap: (picked?.isEmpty ?? true) && name != 'Cancel' ? null : go,
                  child: Padding(
                    padding: const EdgeInsets.symmetric(vertical: 6),
                    child: Column(mainAxisSize: MainAxisSize.min, children: [
                      Icon(icon, color: (picked?.isEmpty ?? true) && name != 'Cancel' ? Colors.white30 : Colors.white),
                      const SizedBox(height: 3),
                      Text(name, style: TextStyle(fontSize: 12, fontWeight: FontWeight.w600, color: (picked?.isEmpty ?? true) && name != 'Cancel' ? Colors.white30 : Colors.white70)),
                    ]),
                  ),
                ),
              ),
          ]),
        ),
      );

  Widget _poster(IptvItem t) => PosterCard(t.cleanPreview,
      sub: [t.badgeLine, if (kind == 'all') t.kind == 'series' ? 'Series' : 'Movie', if ((_copies[t]?.length ?? 0) > 1) '${_copies[t]!.length} versions'].where((x) => x.isNotEmpty).join(' · '),
      onTap: () => _open(t));

  /// A poster with its rating on it, its name, its category and its marks (EN, the year) in small boxes.
  Widget _tile(IptvItem t) {
    final r = double.tryParse(t.rating) ?? 0;
    final catName = (t.kind == 'series' ? IptvVod.i.seriesCats : IptvVod.i.movieCats)[t.cat] ?? '';
    Widget mark(String x) => Container(
          margin: const EdgeInsets.only(left: 4),
          padding: const EdgeInsets.symmetric(horizontal: 4, vertical: 1),
          decoration: BoxDecoration(borderRadius: BorderRadius.circular(4), border: Border.all(color: Colors.white38)),
          child: Text(x, style: const TextStyle(fontSize: 9.5, fontWeight: FontWeight.w600, color: Colors.white70)),
        );
    final on = picked?.contains(t) ?? false;
    return GestureDetector(
      onTap: () => picked != null ? setState(() => on ? picked!.remove(t) : picked!.add(t)) : _open(t),
      onLongPress: () => setState(() => picked = {...?picked, t}),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        AspectRatio(
          aspectRatio: 2 / 3,
          child: ClipRRect(
            borderRadius: BorderRadius.circular(Looks.i.corners),
            child: Stack(fit: StackFit.expand, children: [
              t.poster.isEmpty
                  ? Container(color: Ink2.card, alignment: Alignment.center, child: Text(t.clean.isEmpty ? '?' : t.clean[0], style: const TextStyle(fontSize: 30, color: Colors.white38)))
                  : netImage(t.poster, fit: BoxFit.cover, errorBuilder: (_, __, ___) => Container(color: Ink2.card)),
              if (r > 0 && Looks.i.stars)
                Positioned(
                  right: 6,
                  bottom: 6,
                  child: Container(
                    padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 3),
                    decoration: BoxDecoration(color: Colors.black.withValues(alpha: 0.7), borderRadius: BorderRadius.circular(12)),
                    child: Row(mainAxisSize: MainAxisSize.min, children: [
                      const Icon(Icons.star_rounded, size: 13, color: Color(0xFFF5C518)),
                      const SizedBox(width: 2),
                      Text(r.toStringAsFixed(1), style: const TextStyle(fontSize: 11.5, fontWeight: FontWeight.w700)),
                    ]),
                  ),
                ),
              if (picked != null)
                Positioned(
                  right: 6,
                  top: 6,
                  child: Container(
                    width: 24,
                    height: 24,
                    decoration: BoxDecoration(
                      color: on ? Ink2.accent : Colors.black45,
                      borderRadius: BorderRadius.circular(7),
                      border: Border.all(color: on ? Ink2.accent : Colors.white54),
                    ),
                    child: on ? const Icon(Icons.check_rounded, size: 18, color: Colors.black) : null,
                  ),
                ),
              if ((_copies[t]?.length ?? 0) > 1)
                Positioned(
                  left: 6,
                  top: 6,
                  child: Container(
                    padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2),
                    decoration: BoxDecoration(color: Colors.black.withValues(alpha: 0.7), borderRadius: BorderRadius.circular(8)),
                    child: Text('${_copies[t]!.length}', style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w700)),
                  ),
                ),
            ]),
          ),
        ),
        const SizedBox(height: 5),
        Text(t.clean, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w600)),
        const SizedBox(height: 2),
        Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Expanded(child: Text(catName, maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 10.5, color: Ink2.soft, height: 1.2))),
          if (t.lang.isNotEmpty) mark(t.lang),
          if (t.year.length >= 4) mark(t.year.substring(0, 4)),
        ]),
      ]),
    );
  }

  Widget _grid(List<IptvItem> l) => l.isEmpty
      ? Center(child: Text(mine ? 'Nothing in My list here yet.' : 'Nothing here.', style: const TextStyle(color: Ink2.soft)))
      : GridView.builder(
          padding: const EdgeInsets.fromLTRB(14, 6, 14, 120),
          gridDelegate: const SliverGridDelegateWithFixedCrossAxisCount(crossAxisCount: 3, childAspectRatio: 0.5, mainAxisSpacing: 14, crossAxisSpacing: 10),
          itemCount: l.length,
          itemBuilder: (c, n) => _tile(l[n]),
        );

  Widget _list(List<IptvItem> l) => l.isEmpty
      ? const Center(child: Text('Nothing here.', style: TextStyle(color: Ink2.soft)))
      : ListView.builder(
          padding: const EdgeInsets.fromLTRB(12, 4, 12, 120),
          itemCount: l.length,
          itemExtent: 112,
          itemBuilder: (c, n) {
            final t = l[n];
            final catName = (t.kind == 'series' ? IptvVod.i.seriesCats : IptvVod.i.movieCats)[t.cat] ?? '';
            return InkWell(
              borderRadius: BorderRadius.circular(14),
              onTap: () => _open(t),
              child: Padding(
                padding: const EdgeInsets.symmetric(vertical: 6, horizontal: 4),
                child: Row(children: [
                  ClipRRect(
                    borderRadius: BorderRadius.circular(10),
                    child: SizedBox(
                      width: 66,
                      height: 100,
                      child: t.poster.isEmpty ? Container(color: Ink2.card) : netImage(t.poster, fit: BoxFit.cover, errorBuilder: (_, __, ___) => Container(color: Ink2.card)),
                    ),
                  ),
                  const SizedBox(width: 14),
                  Expanded(
                    child: Column(mainAxisAlignment: MainAxisAlignment.center, crossAxisAlignment: CrossAxisAlignment.start, children: [
                      Text(t.clean, maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700)),
                      const SizedBox(height: 4),
                      Text([if (t.lang.isNotEmpty) t.lang, if (t.year.isNotEmpty) t.year, t.kind == 'series' ? 'Series' : 'Movie', if (catName.isNotEmpty) catName, if ((_copies[t]?.length ?? 0) > 1) '${_copies[t]!.length} versions'].join(' · '),
                          maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Ink2.soft)),
                      if ((double.tryParse(t.rating) ?? 0) > 0)
                        Padding(
                          padding: const EdgeInsets.only(top: 4),
                          child: Row(children: [
                            const Icon(Icons.star_rounded, size: 16, color: Color(0xFFF5C518)),
                            const SizedBox(width: 3),
                            Text((double.tryParse(t.rating) ?? 0).toStringAsFixed(1), style: const TextStyle(fontWeight: FontWeight.w600)),
                          ]),
                        ),
                    ]),
                  ),
                ]),
              ),
            );
          },
        );

  /// Continue watching, the newest, then a row for each of the provider's categories in its own order; built as
  /// they scroll into view (thousands of titles, a few dozen on screen).
  Widget _rows() {
    final going = Store.i.going.where((p) => IptvVod.isIptv(p.metaId) && (kind == 'all' || (kind == 'series') == p.metaId.startsWith('iptv:s:'))).toList();
    final cats = [for (final k in _cats.keys) if ((_byCat[k] ?? const []).isNotEmpty) k];
    final newest = _items.take(40).toList();
    final count = (going.isNotEmpty ? 1 : 0) + 1 + cats.length;
    return ListView.builder(
      padding: const EdgeInsets.only(bottom: 120),
      itemCount: count,
      itemBuilder: (c, n) {
        if (going.isNotEmpty) {
          if (n == 0) {
            return _row('Continue watching', null, SizedBox(
              height: Looks.i.cwRowH,
              child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 15), children: [
                for (final p in going)
                  continueCard(context, p, () {
                    final t = IptvVod.i.find(p.metaId);
                    if (t != null) openIptv(context, t);
                  }),
              ]),
            ));
          }
          n--;
        }
        if (n == 0) return _row('Recently added', null, _strip(newest));
        final k = cats[n - 1];
        final l = _byCat[k]!;
        return _row(_cats[k] ?? '', () => setState(() => cat = k), _strip(l.take(30).toList()));
      },
    );
  }

  Widget _strip(List<IptvItem> l) => SizedBox(
        height: Looks.i.rowH,
        child: ListView.builder(
          scrollDirection: Axis.horizontal,
          padding: const EdgeInsets.symmetric(horizontal: 14),
          itemCount: l.length,
          itemBuilder: (c, n) => _poster(l[n]),
        ),
      );

  Widget _row(String title, VoidCallback? all, Widget body) => Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(18, 18, 8, 6),
          child: Row(children: [
            Expanded(child: Text(title, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 19, fontWeight: FontWeight.w700))),
            if (all != null) TextButton(onPressed: all, child: Text('See all', style: TextStyle(color: Ink2.accent))),
          ]),
        ),
        body,
      ]);
}

class _Round extends StatelessWidget {
  final IconData icon;
  final VoidCallback go;
  final bool on;
  const _Round(this.icon, this.go, {this.on = false});
  @override
  Widget build(BuildContext context) => Material(
        color: on ? Ink2.accent.withValues(alpha: 0.25) : Ink2.card,
        shape: const CircleBorder(side: BorderSide(color: Colors.white10)),
        child: InkWell(customBorder: const CircleBorder(), onTap: go, child: SizedBox(width: 38, height: 38, child: Icon(icon, size: 19, color: on ? Ink2.accent : null))),
      );
}

/// The categories to pick from: searchable, each with how many titles it holds.
class _CatSheet extends StatefulWidget {
  final Map<String, String> cats;
  final List<String> used;
  final Map<String, int> counts;
  final int total;
  final String now;
  const _CatSheet({required this.cats, required this.used, required this.counts, required this.total, required this.now});
  @override
  State<_CatSheet> createState() => _CatSheetState();
}

class _CatSheetState extends State<_CatSheet> {
  String q = '';
  @override
  Widget build(BuildContext context) {
    final l = widget.used.where((k) => q.isEmpty || (widget.cats[k] ?? '').toLowerCase().contains(q)).toList();
    return SafeArea(
      child: SizedBox(
        height: MediaQuery.of(context).size.height * 0.8,
        child: Column(children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(16, 16, 16, 8),
            child: TextField(
              autofocus: false,
              decoration: InputDecoration(
                hintText: 'Search categories',
                prefixIcon: const Icon(Icons.search_rounded),
                filled: true,
                fillColor: Ink2.card,
                border: OutlineInputBorder(borderRadius: BorderRadius.circular(30), borderSide: BorderSide.none),
              ),
              onChanged: (s) => setState(() => q = s.trim().toLowerCase()),
            ),
          ),
          Expanded(
            child: ListView.builder(
              itemCount: l.length + 1,
              itemBuilder: (c, n) {
                final k = n == 0 ? '' : l[n - 1];
                final on = k == widget.now;
                return ListTile(
                  title: Text(n == 0 ? 'Everything' : widget.cats[k] ?? '', style: TextStyle(fontWeight: FontWeight.w600, color: on ? Ink2.accent : Colors.white)),
                  trailing: Text('${n == 0 ? widget.total : widget.counts[k] ?? 0}', style: const TextStyle(color: Ink2.soft)),
                  onTap: () => Navigator.of(context).pop(k),
                );
              },
            ),
          ),
        ]),
      ),
    );
  }
}


/// The Filters sheet: each choice takes at once; Done closes it.
class _Filters extends StatefulWidget {
  final _IptvLibraryState lib;
  const _Filters(this.lib);
  @override
  State<_Filters> createState() => _FiltersState();
}

class _FiltersState extends State<_Filters> {
  bool more = false;
  /// Counted once as the sheet opens, not at each tap (two hundred thousand titles).
  late final List<(String, int)> _langs = langCounts([...IptvVod.i.movies, ...IptvVod.i.series]).where((x) => x.$1.isNotEmpty && x.$1 != 'MULTI').toList();

  _IptvLibraryState get l => widget.lib;

  void _do(VoidCallback f) {
    l.setState(f);
    setState(() {});
  }

  Widget _head(String t) => Padding(
        padding: const EdgeInsets.fromLTRB(2, 20, 2, 10),
        child: Text(t.toUpperCase(), style: const TextStyle(color: Ink2.soft, fontSize: 12, fontWeight: FontWeight.w600, letterSpacing: 2)),
      );

  Widget _chip(String label, bool on, VoidCallback tap) => Padding(
        padding: const EdgeInsets.only(right: 8, bottom: 8),
        child: GestureDetector(
          onTap: tap,
          child: AnimatedContainer(
            duration: const Duration(milliseconds: 140),
            padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 9),
            decoration: BoxDecoration(
              color: on ? Ink2.accent : Colors.transparent,
              borderRadius: BorderRadius.circular(22),
              border: Border.all(color: on ? Ink2.accent : Colors.white24),
            ),
            child: Text(label, style: TextStyle(fontSize: 14.5, fontWeight: FontWeight.w600, color: on ? Colors.black : Colors.white70)),
          ),
        ),
      );

  @override
  Widget build(BuildContext context) {
    final langs = _langs;
    final kept = IptvLangs.i.kept;
    return SafeArea(
      child: SizedBox(
        height: MediaQuery.of(context).size.height * 0.82,
        child: Column(children: [
          const SizedBox(height: 10),
          Container(width: 40, height: 5, decoration: BoxDecoration(color: Colors.white24, borderRadius: BorderRadius.circular(3))),
          Padding(
            padding: const EdgeInsets.fromLTRB(20, 12, 10, 0),
            child: Row(children: [
              const Expanded(child: Text('Filters', style: TextStyle(fontSize: 21, fontWeight: FontWeight.w600))),
              TextButton(onPressed: () => Navigator.of(context).pop(), child: Text('Done', style: TextStyle(color: Ink2.accent, fontWeight: FontWeight.w600, fontSize: 16))),
            ]),
          ),
          Expanded(
            child: ListView(padding: const EdgeInsets.fromLTRB(20, 0, 20, 24), children: [
              _head('Show'),
              Wrap(children: [
                for (final (id, name) in const [('all', 'Movies and series'), ('movie', 'Movies'), ('series', 'Series')])
                  _chip(name, l.kind == id, () => _do(() {
                        l.kind = id;
                        l.cat = '';
                      })),
              ]),
              Wrap(children: [_chip('One tile per film (versions together)', l.one, () => _do(() => l._setOne(!l.one)))]),
              _head('Sort by'),
              Wrap(children: [for (final e in _IptvLibraryState._sortNames.entries) _chip(e.value, l.sort == e.key, () => _do(() => l._setSort(e.key)))]),
              _head('Rating'),
              Wrap(children: [for (final r in const [0, 6, 7, 8, 9]) _chip(r == 0 ? 'Any' : '★ $r+', l.minRating == r, () => _do(() => l.minRating = r))]),
              _head('Year'),
              Wrap(children: [
                for (final (id, name) in const [('2020s', '2020s'), ('2010s', '2010s'), ('2000s', '2000s'), ('1990s', '1990s'), ('old', 'Before 1990')])
                  _chip(name, l.decades.contains(id), () => _do(() => l.decades.contains(id) ? l.decades.remove(id) : l.decades.add(id))),
              ]),
              _head('Watch status'),
              Wrap(children: [
                for (final (id, name) in const [('any', 'Any'), ('new', 'Unwatched'), ('in', 'In progress'), ('seen', 'Watched')])
                  _chip(name, l.status == id, () => _do(() => l.status = id)),
              ]),
              _head('Quality'),
              Wrap(children: [for (final q in const ['4K', 'HD']) _chip(q, l.quality.contains(q), () => _do(() => l.quality.contains(q) ? l.quality.remove(q) : l.quality.add(q)))]),
              _head('Film and series languages'),
              Wrap(children: [
                _chip('Every language', kept.isEmpty, () async {
                  await IptvLangs.i.set({});
                  _do(() {});
                }),
                for (final (code, _) in more ? langs : langs.take(8))
                  _chip(langNames[code] ?? code, kept.contains(code), () async {
                    await IptvLangs.i.set(kept.contains(code) ? (kept.toSet()..remove(code)) : {...kept, code});
                    _do(() {});
                  }),
                if (langs.length > 8) _chip(more ? 'Show less' : 'Show more', false, () => setState(() => more = !more)),
              ]),
              const SizedBox(height: 8),
              const Text(
                'Shows only the films and series in the languages you pick, in Movies, Search and Home. A title counts when your provider names the language in its name or its category. The same as Settings → Movies → Languages.',
                style: TextStyle(color: Ink2.soft, fontSize: 13, height: 1.35),
              ),
            ]),
          ),
        ]),
      ),
    );
  }
}
