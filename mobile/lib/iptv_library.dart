import 'package:flutter/material.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'home.dart' show PosterCard, continueCard;
import 'iptv_vod.dart';
import 'looks.dart';
import 'net_image.dart';
import 'store.dart';
import 'ui.dart';
import 'vod_lang.dart';

/// The IPTV's own movies and series together, in one place (the owner, 2026-12-23: not two tabs, the bar has no
/// room): All, Movies or Series on top, a category to choose, and rows by category, a grid or a list.
class IptvLibrary extends StatefulWidget {
  /// 'all', 'movie' or 'series' to start on.
  final String kind;
  /// Opened as a page (See all), with a way back; else it is the Movies tab itself.
  final bool page;
  const IptvLibrary({super.key, this.kind = 'all', this.page = false});
  @override
  State<IptvLibrary> createState() => _IptvLibraryState();
}

class _IptvLibraryState extends State<IptvLibrary> {
  late String kind = widget.kind;
  String cat = '', q = '';
  /// 'rows', 'grid' or 'list', kept on the phone.
  String view = 'rows';
  bool searching = false;
  final typing = TextEditingController();
  /// The language kept to ('' any), kept on the phone: the provider's EN, AR… (the owner, 2026-12-23).
  String lang = '';
  /// One tile per film or series, its copies (languages, qualities) under Versions on its page.
  bool one = true;

  // the titles by category, made again only when the lists, the kind or the language change
  int _madeFor = -1;
  final Map<String, List<IptvItem>> _byCat = {};
  List<IptvItem> _items = [];
  List<(String, int)> _langs = [];
  /// A tile's other copies, by the one shown.
  final Map<IptvItem, List<IptvItem>> _copies = {};

  @override
  void initState() {
    super.initState();
    SharedPreferences.getInstance().then((p) {
      if (mounted) {
        setState(() {
          view = p.getString('iptv_view') ?? 'rows';
          lang = p.getString('iptv_lang') ?? '';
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

  void _setLang(String v) {
    setState(() {
      lang = v;
      cat = '';
      _madeFor = -1;
    });
    SharedPreferences.getInstance().then((p) => p.setString('iptv_lang', v));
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
    final stamp = Object.hash(v.movies.length, v.series.length, kind, lang, one);
    if (stamp == _madeFor) return;
    _madeFor = stamp;
    final all = _all;
    _langs = langCounts(all);
    // a language kept to: its own, and the ones in several (MULTI) with it
    final base = lang.isEmpty ? all : all.where((t) => t.lang == lang || t.lang == 'MULTI').toList();
    _copies.clear();
    if (one) {
      _items = [];
      for (final g in oneTile(base, lang)) {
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
    final base = cat.isEmpty ? _items : (_byCat[cat] ?? const <IptvItem>[]);
    if (words.isEmpty) return base;
    return base.where((t) {
      final n = t.name.toLowerCase();
      return words.every(n.contains);
    }).toList();
  }

  void _open(IptvItem t) => Navigator.of(context).push(MaterialPageRoute(builder: (_) => IptvTitlePage(t, copies: _copies[t] ?? const [])));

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
    return ListenableBuilder(
      listenable: Listenable.merge([IptvVod.i, Store.i, Looks.i]),
      builder: (context, _) {
        _group();
        final v = IptvVod.i;
        final shown = _shown;
        final catName = cat.isEmpty ? (kind == 'movie' ? 'All movies' : kind == 'series' ? 'All series' : 'Everything') : (_cats[cat] ?? 'A category');
        final top = MediaQuery.of(context).padding.top;
        return Scaffold(
          backgroundColor: Ink2.page,
          body: Column(children: [
            SizedBox(height: top + 8),
            // the title and its buttons: how it's shown, and search
            Padding(
              padding: const EdgeInsets.fromLTRB(16, 4, 12, 4),
              child: Row(children: [
                if (widget.page) IconButton(onPressed: () => Navigator.of(context).pop(), icon: const Icon(Icons.arrow_back_ios_new_rounded, size: 20)),
                Expanded(
                  child: searching
                      ? TextField(
                          controller: typing,
                          autofocus: true,
                          style: const TextStyle(fontSize: 18),
                          decoration: const InputDecoration(hintText: 'Search movies and series', border: InputBorder.none),
                          onChanged: (s) => setState(() => q = s.trim()),
                        )
                      : const Text('Movies & Series', style: TextStyle(fontSize: 32, fontWeight: FontWeight.w900, letterSpacing: -0.8)),
                ),
                _Round(view == 'rows' ? Icons.view_agenda_rounded : view == 'grid' ? Icons.grid_view_rounded : Icons.view_list_rounded, () => _viewSheet()),
                const SizedBox(width: 8),
                _Round(searching ? Icons.close_rounded : Icons.search_rounded, () => setState(() {
                      searching = !searching;
                      if (!searching) {
                        typing.clear();
                        q = '';
                      }
                    })),
              ]),
            ),
            // All, Movies or Series
            SizedBox(
              height: 46,
              child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 14), children: [
                for (final (id, name) in const [('all', 'All'), ('movie', 'Movies'), ('series', 'Series')])
                  Padding(
                    padding: const EdgeInsets.only(right: 8, top: 4, bottom: 4),
                    child: ChoiceChip(
                      label: Text(name),
                      selected: kind == id,
                      showCheckmark: false,
                      selectedColor: Ink2.accent,
                      backgroundColor: Ink2.card,
                      side: BorderSide.none,
                      shape: const StadiumBorder(),
                      labelStyle: TextStyle(fontWeight: FontWeight.w800, color: kind == id ? Colors.black : Colors.white),
                      onSelected: (_) => setState(() {
                        kind = id;
                        cat = '';
                      }),
                    ),
                  ),
              ]),
            ),
            // the language: any, or one the provider marks its titles with (EN, AR…), most first
            if (_langs.isNotEmpty)
              SizedBox(
                height: 42,
                child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 14), children: [
                  for (final (id, n) in [('', 0), ..._langs.where((l) => l.$1 != 'MULTI').take(14)])
                    Padding(
                      padding: const EdgeInsets.only(right: 6, top: 3, bottom: 3),
                      child: GestureDetector(
                        onTap: () => _setLang(lang == id ? '' : id),
                        child: AnimatedContainer(
                          duration: const Duration(milliseconds: 150),
                          padding: const EdgeInsets.symmetric(horizontal: 12),
                          alignment: Alignment.center,
                          decoration: BoxDecoration(
                            borderRadius: BorderRadius.circular(18),
                            border: Border.all(color: lang == id ? Ink2.accent : Colors.white24, width: lang == id ? 1.8 : 1),
                            color: lang == id ? Ink2.accent.withValues(alpha: 0.14) : Colors.transparent,
                          ),
                          child: Text(id.isEmpty ? 'Any language' : '${langNames[id] ?? id}  ${_count(n)}',
                              style: TextStyle(fontWeight: FontWeight.w700, fontSize: 13.5, color: lang == id ? Colors.white : Colors.white70)),
                        ),
                      ),
                    ),
                ]),
              ),
            // the category: everything, or one of the provider's
            Padding(
              padding: const EdgeInsets.fromLTRB(14, 6, 14, 6),
              child: Material(
                color: Ink2.card,
                shape: const StadiumBorder(side: BorderSide(color: Colors.white10)),
                child: InkWell(
                  customBorder: const StadiumBorder(),
                  onTap: _pickCat,
                  child: Padding(
                    padding: const EdgeInsets.fromLTRB(16, 11, 10, 11),
                    child: Row(children: [
                      Icon(Icons.layers_rounded, size: 20, color: Ink2.accent),
                      const SizedBox(width: 10),
                      Flexible(child: Text(catName, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 16))),
                      const SizedBox(width: 8),
                      Text('${_count(shown.length)} titles', style: const TextStyle(color: Ink2.soft)),
                      const Spacer(),
                      if (cat.isNotEmpty) GestureDetector(onTap: () => setState(() => cat = ''), child: const Icon(Icons.close_rounded, size: 20, color: Ink2.soft)),
                      const Icon(Icons.expand_more_rounded, color: Ink2.soft),
                    ]),
                  ),
                ),
              ),
            ),
            Expanded(
              child: v.loading && _all.isEmpty
                  ? const Center(child: CircularProgressIndicator())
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

  void _viewSheet() => showModalBottomSheet<void>(
        context: context,
        backgroundColor: const Color(0xFF141416),
        shape: const RoundedRectangleBorder(borderRadius: BorderRadius.vertical(top: Radius.circular(24))),
        builder: (c) => SafeArea(
          child: Column(mainAxisSize: MainAxisSize.min, children: [
            const SizedBox(height: 10),
            for (final (id, icon, name, text) in const [
              ('rows', Icons.view_agenda_rounded, 'Rows', 'A row for each category, scrolled sideways'),
              ('grid', Icons.grid_view_rounded, 'Grid', 'All of them as posters'),
              ('list', Icons.view_list_rounded, 'List', 'One under another, with its details'),
            ])
              ListTile(
                leading: Icon(icon, color: view == id ? Ink2.accent : Colors.white70),
                title: Text(name, style: const TextStyle(fontWeight: FontWeight.w800)),
                subtitle: Text(text, style: const TextStyle(color: Ink2.soft)),
                trailing: view == id ? Icon(Icons.check_rounded, color: Ink2.accent) : null,
                onTap: () {
                  Navigator.of(c).pop();
                  _setView(id);
                },
              ),
            const Divider(color: Colors.white10),
            StatefulBuilder(
              builder: (c, set) => SwitchListTile(
                value: one,
                activeThumbColor: Colors.white,
                activeTrackColor: Ink2.accent,
                title: const Text('One tile per film or series', style: TextStyle(fontWeight: FontWeight.w800)),
                subtitle: const Text('Its copies in other languages and qualities are under Versions on its page', style: TextStyle(color: Ink2.soft)),
                onChanged: (v) {
                  _setOne(v);
                  set(() {});
                },
              ),
            ),
            const SizedBox(height: 10),
          ]),
        ),
      );

  Widget _poster(IptvItem t) => PosterCard(t.cleanPreview,
      sub: [t.badgeLine, if (kind == 'all') t.kind == 'series' ? 'Series' : 'Movie', if ((_copies[t]?.length ?? 0) > 1) '${_copies[t]!.length} versions'].where((x) => x.isNotEmpty).join(' · '),
      onTap: () => _open(t));

  Widget _grid(List<IptvItem> l) => l.isEmpty
      ? const Center(child: Text('Nothing here.', style: TextStyle(color: Ink2.soft)))
      : GridView.builder(
          padding: const EdgeInsets.fromLTRB(12, 6, 12, 120),
          gridDelegate: SliverGridDelegateWithMaxCrossAxisExtent(
              maxCrossAxisExtent: Looks.i.posterW + 16, childAspectRatio: (Looks.i.posterW + 8) / (Looks.i.rowH + 14), mainAxisSpacing: 6, crossAxisSpacing: 4),
          itemCount: l.length,
          itemBuilder: (c, n) => _poster(l[n]),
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
                      Text(t.clean, maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w800)),
                      const SizedBox(height: 4),
                      Text([if (t.lang.isNotEmpty) t.lang, if (t.year.isNotEmpty) t.year, t.kind == 'series' ? 'Series' : 'Movie', if (catName.isNotEmpty) catName, if ((_copies[t]?.length ?? 0) > 1) '${_copies[t]!.length} versions'].join(' · '),
                          maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Ink2.soft)),
                      if ((double.tryParse(t.rating) ?? 0) > 0)
                        Padding(
                          padding: const EdgeInsets.only(top: 4),
                          child: Row(children: [
                            const Icon(Icons.star_rounded, size: 16, color: Color(0xFFF5C518)),
                            const SizedBox(width: 3),
                            Text((double.tryParse(t.rating) ?? 0).toStringAsFixed(1), style: const TextStyle(fontWeight: FontWeight.w700)),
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
            Expanded(child: Text(title, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 19, fontWeight: FontWeight.w800))),
            if (all != null) TextButton(onPressed: all, child: Text('See all', style: TextStyle(color: Ink2.accent))),
          ]),
        ),
        body,
      ]);
}

class _Round extends StatelessWidget {
  final IconData icon;
  final VoidCallback go;
  const _Round(this.icon, this.go);
  @override
  Widget build(BuildContext context) => Material(
        color: Ink2.card,
        shape: const CircleBorder(side: BorderSide(color: Colors.white10)),
        child: InkWell(customBorder: const CircleBorder(), onTap: go, child: SizedBox(width: 46, height: 46, child: Icon(icon, size: 22))),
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
                  title: Text(n == 0 ? 'Everything' : widget.cats[k] ?? '', style: TextStyle(fontWeight: FontWeight.w700, color: on ? Ink2.accent : Colors.white)),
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
