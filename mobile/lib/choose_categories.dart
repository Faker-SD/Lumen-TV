import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;
import 'package:shared_preferences/shared_preferences.dart';

import 'iptv_vod.dart';
import 'live_more.dart' show ChannelPrefs;
import 'livetv.dart';
import 'prefs.dart';
import 'setup_steps.dart';
import 'ui.dart';
import 'vod_lang.dart';

// Choose categories (the owner, 2026-12-23, from his reference app): right after a list is added, its provider is
// asked for its Live TV, Movies and Series categories; the ones left unticked are not loaded on this phone. Live
// TV's are hidden folders (Edit channels shows them again); Movies' and Series' are kept in iptv_cats_off.

const _tabs = ['live', 'movie', 'series'];
const _tabNames = {'live': 'Live TV', 'movie': 'Movies', 'series': 'Series'};

class ChooseCategoriesPage extends StatefulWidget {
  final Map<String, dynamic> list;
  const ChooseCategoriesPage(this.list, {super.key});
  @override
  State<ChooseCategoriesPage> createState() => _ChooseCategoriesPageState();
}

class _ChooseCategoriesPageState extends State<ChooseCategoriesPage> {
  /// Each tab's categories, as the provider names them.
  Map<String, List<String>>? cats;
  bool failed = false;
  String tab = 'live', q = '';

  /// Left out: "live:NAME", "movie:NAME", "series:NAME".
  final off = <String>{};

  @override
  void initState() {
    super.initState();
    _ask();
  }

  Future<void> _ask() async {
    setState(() {
      cats = null;
      failed = false;
    });
    final l = widget.list;
    final api = '${l['url']}/player_api.php?username=${Uri.encodeComponent('${l['user']}')}&password=${Uri.encodeComponent('${l['pass']}')}';
    final got = <String, List<String>>{};
    try {
      for (final (t, action) in const [('live', 'get_live_categories'), ('movie', 'get_vod_categories'), ('series', 'get_series_categories')]) {
        final r = await http.get(Uri.parse('$api&action=$action'), headers: const {'User-Agent': liveAgent}).timeout(const Duration(seconds: 40));
        final j = jsonDecode(utf8.decode(r.bodyBytes, allowMalformed: true));
        got[t] = [
          if (j is List)
            for (final c in j)
              if (c is Map && '${c['category_name'] ?? ''}'.trim().isNotEmpty) '${c['category_name']}'.trim(),
        ];
      }
    } catch (_) {
      // in plain words only: the error could quote the address with the login
      if (mounted) setState(() => failed = true);
      return;
    }
    // what was left out before stays left out
    final p = await SharedPreferences.getInstance();
    for (final k in p.getStringList('iptv_cats_off') ?? const <String>[]) {
      off.add(k.startsWith('m:') ? 'movie:${k.substring(2)}' : 'series:${k.substring(2)}');
    }
    for (final g in ChannelPrefs.i.hiddenGroups) {
      off.add('live:$g');
    }
    if (mounted) setState(() => cats = got);
  }

  int _total(String t) => cats?[t]?.length ?? 0;
  int _on(String t) => (cats?[t] ?? const <String>[]).where((c) => !off.contains('$t:$c')).length;
  int get _allOn => _tabs.fold(0, (n, t) => n + _on(t));
  int get _all => _tabs.fold(0, (n, t) => n + _total(t));

  void _setTab(String t, bool on) => setState(() {
        for (final c in cats?[t] ?? const <String>[]) {
          on ? off.remove('$t:$c') : off.add('$t:$c');
        }
      });

  /// Where a category is from: its country for Live TV, its language for Movies and Series.
  static String _place(String t, String c) => t == 'live' ? countryOf(c) : catLang(c);

  Future<void> _places() async {
    final t = tab;
    final counts = <String, int>{};
    for (final c in cats?[t] ?? const <String>[]) {
      final k = _place(t, c);
      counts[k] = (counts[k] ?? 0) + 1;
    }
    final order = counts.keys.toList()..sort((a, b) => counts[b]! - counts[a]!);
    final picked = <String>{};
    final keep = await showModalBottomSheet<Set<String>>(
      context: context,
      backgroundColor: Ink2.bg,
      isScrollControlled: true,
      shape: const RoundedRectangleBorder(borderRadius: BorderRadius.vertical(top: Radius.circular(22))),
      builder: (c) => StatefulBuilder(
        builder: (c, set) => SafeArea(
          child: SizedBox(
            height: MediaQuery.of(c).size.height * 0.7,
            child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
              Padding(
                padding: const EdgeInsets.fromLTRB(20, 18, 20, 4),
                child: Text(t == 'live' ? 'Regions' : 'Languages', style: const TextStyle(fontSize: 19, fontWeight: FontWeight.w800)),
              ),
              Padding(
                padding: const EdgeInsets.fromLTRB(20, 0, 20, 8),
                child: Text('Keep only the ${_tabNames[t]} categories of the ones you tick. You can still tick single categories after.',
                    style: const TextStyle(color: Ink2.soft, fontSize: 13)),
              ),
              Expanded(
                child: ListView(children: [
                  for (final k in order)
                    CheckboxListTile(
                      value: picked.contains(k),
                      onChanged: (v) => set(() => v == true ? picked.add(k) : picked.remove(k)),
                      activeColor: Ink2.accent,
                      checkColor: Colors.black,
                      secondary: t == 'live' && flagUrl(k).isNotEmpty
                          ? ClipRRect(borderRadius: BorderRadius.circular(3), child: Image.network(flagUrl(k), width: 26, height: 18, fit: BoxFit.cover, errorBuilder: (c, e, st) => const SizedBox(width: 26)))
                          : null,
                      title: Text(t == 'live' ? countryName(k) : (k.isEmpty ? 'No language mark' : langNames[k] ?? k), style: const TextStyle(fontWeight: FontWeight.w600)),
                      subtitle: Text('${counts[k]} categor${counts[k] == 1 ? 'y' : 'ies'}', style: const TextStyle(color: Ink2.faint, fontSize: 12)),
                    ),
                ]),
              ),
              Padding(padding: const EdgeInsets.fromLTRB(20, 4, 20, 12), child: SetupButton(picked.isEmpty ? 'Close' : 'Keep these', () => Navigator.pop(c, picked))),
            ]),
          ),
        ),
      ),
    );
    if (keep == null || keep.isEmpty) return;
    setState(() {
      for (final c in cats?[t] ?? const <String>[]) {
        keep.contains(_place(t, c)) ? off.remove('$t:$c') : off.add('$t:$c');
      }
    });
  }

  Future<void> _load({bool everything = false}) async {
    if (everything) off.clear();
    final live = cats?['live'] ?? const <String>[];
    final cp = ChannelPrefs.i;
    await cp.hideGroups(live.where((c) => off.contains('live:$c')), true);
    await cp.hideGroups(live.where((c) => !off.contains('live:$c')), false);
    final p = await SharedPreferences.getInstance();
    await p.setStringList('iptv_cats_off', [
      for (final k in off)
        if (k.startsWith('movie:')) 'm:${k.substring(6)}' else if (k.startsWith('series:')) 's:${k.substring(7)}',
    ]);
    // Live TV only, or Movies and series only, follow what was left
    final vod = _on('movie') + _on('series') > 0, tv = _on('live') > 0;
    await AppPrefs.i.set('iptv_movies', vod);
    await AppPrefs.i.set('lists_off', !tv && vod);
    if (!mounted) return;
    await Navigator.of(context).pushReplacement(MaterialPageRoute(builder: (_) => const SettingUpPage()));
  }

  Widget _tabButton(String t) {
    final on = tab == t;
    return Expanded(
      child: GestureDetector(
        onTap: () => setState(() => tab = t),
        child: AnimatedContainer(
          duration: const Duration(milliseconds: 180),
          padding: const EdgeInsets.symmetric(vertical: 8),
          decoration: BoxDecoration(color: on ? Ink2.accent : Colors.transparent, borderRadius: BorderRadius.circular(24)),
          child: Column(children: [
            Text(_tabNames[t]!, style: TextStyle(fontWeight: FontWeight.w700, fontSize: 14, color: on ? Colors.black : Colors.white70)),
            Text('${_on(t)}/${_total(t)}', style: TextStyle(fontWeight: FontWeight.w600, fontSize: 12, color: on ? Colors.black87 : Colors.white38)),
          ]),
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final c = cats;
    final title = Row(children: [
      IconButton(onPressed: () => Navigator.of(context).maybePop(), icon: const Icon(Icons.arrow_back_ios_new_rounded, size: 20)),
      Expanded(
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          const Text('Choose categories', style: TextStyle(fontSize: 26, fontWeight: FontWeight.w800, letterSpacing: -0.6)),
          Text('${widget.list['name'] ?? ''}', style: const TextStyle(color: Ink2.soft, fontSize: 13)),
        ]),
      ),
    ]);
    if (c == null) {
      return Scaffold(
        backgroundColor: Ink2.page,
        body: SafeArea(
          child: Center(
            child: Padding(
              padding: const EdgeInsets.all(28),
              child: Column(mainAxisSize: MainAxisSize.min, children: [
                if (!failed) ...[
                  CircularProgressIndicator(color: Ink2.accent),
                  const SizedBox(height: 18),
                  const Text('Checking your provider', style: TextStyle(fontSize: 17, fontWeight: FontWeight.w700)),
                  const SizedBox(height: 4),
                  const Text('Asking for its categories…', style: TextStyle(color: Ink2.soft, fontSize: 13)),
                ] else ...[
                  const Text('Your provider didn\'t answer with its categories.', textAlign: TextAlign.center, style: TextStyle(fontSize: 16, fontWeight: FontWeight.w600)),
                  SetupButton('Try again', _ask),
                  SetupButton('Load everything', () => _load(everything: true), main: false),
                ],
              ]),
            ),
          ),
        ),
      );
    }
    final shown = (c[tab] ?? const <String>[]).where((x) => q.isEmpty || x.toLowerCase().contains(q.toLowerCase())).toList();
    final vodOnly = _on('live') == 0 && _on('movie') + _on('series') > 0, liveOnly = _on('live') > 0 && _on('movie') + _on('series') == 0;
    return Scaffold(
      backgroundColor: Ink2.page,
      body: SafeArea(
        child: Column(children: [
          Expanded(
            child: CustomScrollView(slivers: [
              SliverToBoxAdapter(
                child: Padding(
                  padding: const EdgeInsets.fromLTRB(6, 6, 16, 0),
                  child: title,
                ),
              ),
              SliverPadding(
                padding: const EdgeInsets.fromLTRB(16, 10, 16, 0),
                sliver: SliverList.list(children: [
                  Container(
                    padding: const EdgeInsets.all(14),
                    decoration: BoxDecoration(color: Ink2.card, borderRadius: BorderRadius.circular(18), border: Border.all(color: Colors.white10)),
                    child: const Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      Icon(Icons.save_outlined, color: Ink2.soft, size: 22),
                      SizedBox(width: 12),
                      Expanded(
                        child: Text('Untick the categories you don\'t watch: they won\'t be loaded, and Lumen opens faster. You can change this later in Settings.',
                            style: TextStyle(color: Ink2.soft, fontSize: 13, height: 1.3)),
                      ),
                    ]),
                  ),
                  const SizedBox(height: 12),
                  Container(
                    padding: const EdgeInsets.all(5),
                    decoration: BoxDecoration(color: Ink2.card, borderRadius: BorderRadius.circular(28), border: Border.all(color: Colors.white10)),
                    child: Row(children: [for (final t in _tabs) _tabButton(t)]),
                  ),
                  const SizedBox(height: 10),
                  SetupGroup([
                    CheckboxListTile(
                      value: liveOnly,
                      onChanged: (v) => setState(() {
                        _setTab('live', true);
                        _setTab('movie', v != true);
                        _setTab('series', v != true);
                      }),
                      activeColor: Ink2.accent,
                      checkColor: Colors.black,
                      controlAffinity: ListTileControlAffinity.leading,
                      title: const Text('Live TV only', style: TextStyle(fontWeight: FontWeight.w600)),
                      subtitle: const Text('Leaves out Movies and Series', style: TextStyle(color: Ink2.faint, fontSize: 12)),
                    ),
                    CheckboxListTile(
                      value: vodOnly,
                      onChanged: (v) => setState(() {
                        _setTab('movie', true);
                        _setTab('series', true);
                        _setTab('live', v != true);
                      }),
                      activeColor: Ink2.accent,
                      checkColor: Colors.black,
                      controlAffinity: ListTileControlAffinity.leading,
                      title: const Text('Movies and series only', style: TextStyle(fontWeight: FontWeight.w600)),
                      subtitle: const Text('Leaves out Live TV', style: TextStyle(color: Ink2.faint, fontSize: 12)),
                    ),
                  ]),
                  const SizedBox(height: 10),
                  TextField(
                    onChanged: (v) => setState(() => q = v.trim()),
                    style: const TextStyle(fontSize: 15),
                    decoration: InputDecoration(
                      hintText: 'Search categories…',
                      prefixIcon: const Icon(Icons.search_rounded, color: Ink2.soft),
                      filled: true,
                      fillColor: Ink2.card,
                      contentPadding: const EdgeInsets.symmetric(vertical: 12),
                      border: OutlineInputBorder(borderRadius: BorderRadius.circular(24), borderSide: BorderSide.none),
                    ),
                  ),
                  const SizedBox(height: 8),
                  Wrap(spacing: 8, children: [
                    ActionChip(label: const Text('Select all'), onPressed: () => _setTab(tab, true)),
                    ActionChip(label: const Text('Unselect all'), onPressed: () => _setTab(tab, false)),
                  ]),
                  const SizedBox(height: 8),
                  Material(
                    color: Ink2.card,
                    borderRadius: BorderRadius.circular(18),
                    child: InkWell(
                      borderRadius: BorderRadius.circular(18),
                      onTap: _places,
                      child: Padding(
                        padding: const EdgeInsets.all(14),
                        child: Row(children: [
                          Expanded(
                            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                              Text(tab == 'live' ? 'Region' : 'Language', style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 15.5)),
                              Text(tab == 'live' ? 'Keep only some countries\' channels' : 'Keep only some languages\' films', style: const TextStyle(color: Ink2.soft, fontSize: 13)),
                            ]),
                          ),
                          const Icon(Icons.chevron_right_rounded, color: Ink2.soft),
                        ]),
                      ),
                    ),
                  ),
                  const Padding(
                    padding: EdgeInsets.fromLTRB(4, 8, 4, 4),
                    child: Text('Numbers count categories. Your provider says how many channels or films each has only when they load.',
                        style: TextStyle(color: Ink2.faint, fontSize: 12)),
                  ),
                ]),
              ),
              SliverList.builder(
                itemCount: shown.length,
                itemBuilder: (_, k) {
                  final name = shown[k], on = !off.contains('$tab:$name');
                  return CheckboxListTile(
                    value: on,
                    onChanged: (v) => setState(() => v == true ? off.remove('$tab:$name') : off.add('$tab:$name')),
                    activeColor: Ink2.accent,
                    checkColor: Colors.black,
                    controlAffinity: ListTileControlAffinity.leading,
                    contentPadding: const EdgeInsets.symmetric(horizontal: 18),
                    title: Text(name, style: TextStyle(fontWeight: FontWeight.w600, fontSize: 14.5, color: on ? Colors.white : Colors.white54)),
                  );
                },
              ),
              const SliverToBoxAdapter(child: SizedBox(height: 12)),
            ]),
          ),
          Padding(
            padding: const EdgeInsets.fromLTRB(16, 4, 16, 8),
            child: Column(children: [
              SetupButton('Load selected ($_allOn/$_all)', _allOn == 0 ? () {} : _load),
              SetupButton('Load everything', () => _load(everything: true), main: false),
            ]),
          ),
        ]),
      ),
    );
  }
}

/// "Setting things up": the list's channels, then its movies and series, loading, with what is being read.
class SettingUpPage extends StatefulWidget {
  const SettingUpPage({super.key});
  @override
  State<SettingUpPage> createState() => _SettingUpPageState();
}

class _SettingUpPageState extends State<SettingUpPage> {
  String now = 'Loading Live TV (1/2)';

  @override
  void initState() {
    super.initState();
    _run();
  }

  Future<void> _run() async {
    await Live.i.load(again: true);
    if (!mounted) return;
    setState(() => now = 'Loading movies and series (2/2) · Live TV: ${Live.i.all.length} channels');
    await IptvVod.i.load(again: true);
    if (mounted) Navigator.of(context).pop(true);
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        backgroundColor: Ink2.page,
        body: Center(
          child: Padding(
            padding: const EdgeInsets.all(28),
            child: Column(mainAxisSize: MainAxisSize.min, children: [
              CircularProgressIndicator(color: Ink2.accent),
              const SizedBox(height: 18),
              const Text('Setting things up', style: TextStyle(fontSize: 17, fontWeight: FontWeight.w700)),
              const SizedBox(height: 4),
              Text(now, textAlign: TextAlign.center, style: const TextStyle(color: Ink2.soft, fontSize: 13)),
            ]),
          ),
        ),
      );
}
