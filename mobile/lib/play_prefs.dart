import 'package:flutter/material.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'addons.dart';
import 'subs_settings.dart';
import 'prefs.dart';
import 'store.dart';
import 'ui.dart';

/// The film player's own settings (Settings → Movies → Player), as Nuvio offers them: how a source is chosen,
/// the next-episode card, the skip buttons and their step, the title's logo, the loading picture, and which
/// buttons the bar shows.
class PlayPrefs extends ChangeNotifier {
  PlayPrefs._();
  static final PlayPrefs i = PlayPrefs._();

  /// 'auto' the first of the best few to answer, 'sharp' the sharpest however long it takes, 'last' the add-on used last time first, 'ask' the list each time.
  String streamMode = 'auto';
  /// Seconds before the end the next-episode card shows (0: not shown).
  int nextPrompt = 30;
  int seekStep = 10;
  bool showSkips = true, showLogo = true, loadingCover = true;
  /// Buttons taken off the bar.
  Set<String> hidden = {};
  /// Sources: none bigger than this (GB, 0 no limit), only these resolutions (empty: all), this one first.
  int maxGb = 0;
  Set<String> resolutions = {};
  String firstRes = 'best';
  /// How many sources of each resolution at most (0 all), the add-ons' first ones kept.
  int perRes = 0;
  /// Of the best resolution, the smallest file first: it starts sooner (owner, 2026-11-30).
  bool smallFirst = true;
  /// An episode's intro, recap and outro (IntroDB, as on the TV): 0 a Skip button, 1 skipped by itself, 2 nothing.
  int skipMode = 0;
  /// The add-on whose sources come first (its name as it calls itself); empty: the first in his list that has any, as
  /// on the TV and the PC (the owner, 2026-12-26); [bestOfAll]: none before another.
  String favAddon = '';
  static const bestOfAll = '*';
  bool get byAddon => favAddon != bestOfAll;

  static const buttons = {
    'speed': 'Speed',
    'fit': 'Picture size',
    'subs': 'Subtitles',
    'audio': 'Audio',
    'sources': 'Sources',
    'episodes': 'Episodes',
    'download': 'Download',
    'party': 'Watch party',
  };

  Future<void> load() async {
    final p = await SharedPreferences.getInstance();
    streamMode = p.getString('pp_stream') ?? 'auto';
    nextPrompt = p.getInt('pp_next') ?? 30;
    seekStep = p.getInt('pp_seek') ?? 10;
    showSkips = p.getBool('pp_skips') ?? true;
    showLogo = p.getBool('pp_logo') ?? true;
    loadingCover = p.getBool('pp_cover') ?? true;
    hidden = (p.getStringList('pp_hidden') ?? []).toSet();
    maxGb = p.getInt('pp_maxgb') ?? 0;
    resolutions = (p.getStringList('pp_res') ?? []).toSet();
    firstRes = p.getString('pp_first') ?? 'best';
    perRes = p.getInt('pp_per_res') ?? 0;
    smallFirst = p.getBool('pp_small_first') ?? true;
    skipMode = p.getInt('pp_skip') ?? 0;
    favAddon = p.getString('pp_fav_addon') ?? '';
    notifyListeners();
  }

  Future<void> put(String key, Object v) async {
    final p = await SharedPreferences.getInstance();
    if (v is bool) await p.setBool(key, v);
    if (v is int) await p.setInt(key, v);
    if (v is String) await p.setString(key, v);
    if (v is Set<String>) await p.setStringList(key, v.toList());
    await load();
  }

  bool shows(String b) => !hidden.contains(b);

  static String resOf(Source s) => switch (s.quality) { 2160 => '4k', 1440 || 1080 => '1080p', 720 => '720p', 0 => '', _ => 'sd' };

  /// The sources as set in Settings → Movies → Player → Sources: too big and other resolutions left out
  /// (one that doesn't say its size or resolution stays), the resolution wanted first, then the best.
  /// When nothing is left, all of them, so something still plays.
  List<Source> pick(List<Source> all) {
    final l = all.where((s) {
      if (maxGb > 0 && s.gb > maxGb) return false;
      final r = resOf(s);
      if (resolutions.isNotEmpty && r.isNotEmpty && !resolutions.contains(r)) return false;
      return true;
    }).toList();
    var out = l.isEmpty ? List.of(all) : l;
    if (perRes > 0) {
      final n = <String, int>{};
      out = [for (final s in out) if ((n[resOf(s)] = (n[resOf(s)] ?? 0) + 1) <= perRes) s];
    }
    if (smallFirst) {
      // in each add-on's run of one resolution, the smallest file first; the add-ons' own order otherwise
      // kept (it puts the ready ones first: sorted across them, a slower one came first)
      double size(Source s) => s.gb > 0 ? s.gb : 9999;
      final groups = <String, List<int>>{};
      for (var i = 0; i < out.length; i++) {
        (groups['${out[i].addon}|${resOf(out[i])}|${out[i].markedReady}'] ??= []).add(i);
      }
      final next = List.of(out);
      for (final g in groups.values) {
        final sorted = [for (final i in g) out[i]]..sort((a, b) => size(a).compareTo(size(b)));
        for (var k = 0; k < g.length; k++) {
          next[g[k]] = sorted[k];
        }
      }
      out = next;
    }
    if (streamMode == 'sharp') {
      // the sharpest ready one, not the quickest (the owner, 2026-12-26: his first add-on had a 4K and its 1080p
      // played); a cinema copy, or one the debrid service has still to fetch, after the rest whatever it says
      int late(Source s) => s.unplayable ? 3 : !s.cachedOn('') ? 2 : _cam.hasMatch(s.text) ? 1 : 0;
      final at = {for (var i = 0; i < out.length; i++) out[i]: i};
      out = List.of(out)
        ..sort((a, b) {
          final l = late(a) - late(b);
          if (l != 0) return l;
          return a.quality != b.quality ? b.quality - a.quality : at[a]! - at[b]!;
        });
    } else if (firstRes != 'best') {
      // a stable sort: the add-ons' own order kept inside each group
      final first = [for (final s in out) if (resOf(s) == firstRes) s];
      out = [...first, ...out.where((s) => resOf(s) != firstRes)];
    }
    // your add-on's first, the quickest of them playing (the owner, 2026-12-14: his TorBox one, not another's);
    // the others after, for when none of yours plays
    if (byAddon) {
      // the add-ons in his list's order, as they came, each one's sources as put in order above
      final names = <String>{for (final s in all) s.addon};
      out = [for (final n in names) ...out.where((s) => s.addon == n)];
    }
    if (favAddon.isNotEmpty && out.any((s) => s.addon == favAddon)) {
      out = [...out.where((s) => s.addon == favAddon), ...out.where((s) => s.addon != favAddon)];
    }
    return out;
  }

  static final _cam = RegExp(r'\b(cam|camrip|hdcam|telesync|hdts|telecine|hdtc|screener|dvdscr)\b', caseSensitive: false);

  /// The add-on that played this title last (and any title, after).
  static Future<String> lastAddon(String metaId) async {
    final p = await SharedPreferences.getInstance();
    return p.getString('last_src:$metaId') ?? p.getString('last_src') ?? '';
  }

  static Future<void> played(String metaId, String addon, {String video = '', Source? source}) async {
    final p = await SharedPreferences.getInstance();
    await p.setString('last_src:$metaId', addon);
    await p.setString('last_src', addon);
    // the very source, by its add-on and its name (never its link, which holds a key), for Resume
    if (video.isNotEmpty && source != null) await p.setString('last_file:$video', '${source.addon}\n${source.title}');
    // and for the whole film or show, so the next episode's list can say which one it was
    if (source != null) await p.setString('last_show:$metaId', '${source.addon}\n${source.title}');
  }

  /// Which of [l] played last (the owner, 2026-12-06: "LAST PLAYED" on it in the list): this very film or
  /// episode's source; for a new episode, last episode's add-on and release ("Silence", "QxR"); -1 when none.
  static Future<int> lastIndex(String metaId, String video, List<Source> l) async {
    final p = await SharedPreferences.getInstance();
    final was = p.getString('last_file:$video');
    if (was != null) {
      final k = l.indexWhere((s) => '${s.addon}\n${s.title}' == was);
      if (k >= 0) return k;
    }
    final show = p.getString('last_show:$metaId');
    if (show == null) return -1;
    final parts = show.split('\n');
    final addon = parts.first;
    final title = parts.skip(1).join('\n');
    final tag = _release(title);
    if (tag.isNotEmpty) {
      final k = l.indexWhere((s) => s.addon == addon && _release(s.title) == tag);
      if (k >= 0) return k;
    }
    // no group's word ("Yu Yu Hakusho E56 ❖ 1.04 / 107 GB ✓ EN · JA"): the same title once its numbers are taken
    // out (the owner, 2026-12-07: no LAST PLAYED on the next episode)
    final shape = _shape(title);
    if (shape.length < 6) return -1;
    return l.indexWhere((s) => s.addon == addon && _shape(s.title) == shape);
  }

  /// A source by name for Continue watching's "src" (never its link): add-on, release, group.
  static String srcOf(Source s) {
    final pk = s.pack;
    return '${s.addon}\n${pk.startsWith('${s.addon}|') ? pk.substring(s.addon.length + 1) : pk}\n${_release(s.title)}';
  }

  /// Which of [l] is the release another device said played last ([src] from Continue watching); -1 when none.
  static int fromSrc(String src, List<Source> l) {
    final p = src.split('\n');
    if (p.length != 3 || p[0].isEmpty) return -1;
    for (final pass in [1, 2]) {
      if (p[pass].isEmpty) continue;
      final k = l.indexWhere((s) => s.addon == p[0] && (pass == 1 ? srcOf(s).split('\n')[1] == p[1] : _release(s.title) == p[2]));
      if (k >= 0) return k;
    }
    return -1;
  }

  static String _shape(String title) => title.split('\n').first.toLowerCase().replaceAll(RegExp(r'[\d.,/]+|\b[gmk]b\b'), '').replaceAll(RegExp(r'\s+'), ' ').trim();

  // A release's group: the word after its last dash ("...H265-RIPBatista"), or its last [bracketed] word.
  static String _release(String title) {
    final first = title.split('\n').first.trim();
    final b = RegExp(r'\[([^\]]+)\]\s*$').firstMatch(first);
    if (b != null) return b.group(1)!.toLowerCase();
    final d = RegExp(r'-([A-Za-z0-9]+)(\.[a-z0-9]{2,4})?\s*$').firstMatch(first);
    return d?.group(1)?.toLowerCase() ?? '';
  }

  /// The source this film or episode played from last, put first, when it's still among them.
  static Future<List<Source>> sameAsLast(String video, List<Source> l) async {
    final p = await SharedPreferences.getInstance();
    final was = p.getString('last_file:$video');
    if (was == null) return l;
    final k = l.indexWhere((s) => '${s.addon}\n${s.title}' == was);
    if (k <= 0) return l;
    return [l[k], ...l.take(k), ...l.skip(k + 1)];
  }

  IconData get back => switch (seekStep) { 5 => Icons.replay_5_rounded, 10 => Icons.replay_10_rounded, 30 => Icons.replay_30_rounded, _ => Icons.replay_rounded };
  IconData get ahead => switch (seekStep) { 5 => Icons.forward_5_rounded, 10 => Icons.forward_10_rounded, 30 => Icons.forward_30_rounded, _ => Icons.forward_rounded };
}

Color get _gold => Ink2.accent;

/// Settings → Movies → Player.
class PlayerSettingsPage extends StatelessWidget {
  const PlayerSettingsPage({super.key});

  Widget _head(String s) => Padding(padding: const EdgeInsets.fromLTRB(8, 22, 8, 8), child: Text(s.toUpperCase(), style: const TextStyle(color: Ink2.soft, fontSize: 12, fontWeight: FontWeight.w700, letterSpacing: 1.2)));
  Widget _card(List<Widget> rows) => Container(decoration: BoxDecoration(color: const Color(0xFF17191F), borderRadius: BorderRadius.circular(18)), child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: rows));
  Widget _sw(String t, String sub, bool on, void Function(bool) f) => SwitchListTile(title: Text(t), subtitle: Text(sub, style: const TextStyle(color: Ink2.faint)), value: on, activeColor: _gold, onChanged: f);
  Widget _chips<T>(String t, String sub, List<T> vals, T now, String Function(T) label, void Function(T) pick) => Padding(
        padding: const EdgeInsets.fromLTRB(16, 12, 16, 12),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text(t, style: const TextStyle(fontSize: 16)),
          Text(sub, style: const TextStyle(color: Ink2.faint, fontSize: 13)),
          const SizedBox(height: 8),
          Wrap(spacing: 8, runSpacing: 6, children: [for (final v in vals) ChoiceChip(label: Text(label(v)), selected: v == now, onSelected: (_) => pick(v))]),
        ]),
      );

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: Listenable.merge([PlayPrefs.i, AppPrefs.i]),
        builder: (context, _) {
          final s = PlayPrefs.i;
          return Scaffold(
            backgroundColor: Ink2.page,
            appBar: AppBar(backgroundColor: Ink2.bar, title: const Text('Player')),
            body: ListView(padding: const EdgeInsets.fromLTRB(16, 0, 16, 60), children: [
              // moved here from Settings → Movies (the owner, 2026-12-13: fewer lines there)
              _head('Episodes'),
              ListenableBuilder(
                listenable: AppPrefs.i,
                builder: (context, _) {
                  final p = AppPrefs.i;
                  return Container(
                    decoration: BoxDecoration(color: const Color(0xFF17191F), borderRadius: BorderRadius.circular(18)),
                    child: Column(children: [
                      SwitchListTile(
                        title: const Text('Next episode by itself'),
                        subtitle: const Text('When an episode ends, the next one starts', style: TextStyle(color: Ink2.faint)),
                        value: p.autoNext,
                        activeTrackColor: Ink2.accent,
                        onChanged: (v) => p.set('auto_next', v),
                      ),
                      ListTile(
                        title: const Text('Are you still watching?'),
                        subtitle: const Text('Episodes on their own, nothing touched: it stops and asks, for when someone falls asleep',
                            style: TextStyle(color: Ink2.faint)),
                        trailing: Text(p.stillAfter == 0 ? 'Off' : 'After ${p.stillAfter}', style: TextStyle(color: Ink2.accent, fontWeight: FontWeight.w700)),
                        onTap: () => p.setStill((p.stillAfter + 1) % 4),
                      ),
                    ]),
                  );
                },
              ),
              _head('Stream selection'),
              _card([
                _chips<String>('Which source plays', 'The quickest to open, the best resolution even if it takes longer, the add-on you used last time, or the list each time', const ['auto', 'sharp', 'last', 'ask'], s.streamMode,
                    (v) => const {'auto': 'The quickest', 'sharp': 'Best resolution', 'last': 'As last time', 'ask': 'Ask me'}[v]!, (v) => s.put('pp_stream', v)),
                // one add-on's sources first, the quickest of them playing (the owner, 2026-12-14)
                ListTile(
                  title: const Text('Your add-on first'),
                  subtitle: Text(s.favAddon.isEmpty ? 'The first in your list that has it' : !s.byAddon ? 'None: the best of all of them' :'${s.favAddon}: its sources first'),
                  trailing: const Icon(Icons.chevron_right_rounded),
                  onTap: () async {
                    final names = [
                      for (final a in Store.i.addons)
                        if (a.serves('stream', 'movie') || a.serves('stream', 'series')) a.name
                    ];
                    final v = await showModalBottomSheet<String>(
                      context: context,
                      backgroundColor: const Color(0xFF141416),
                      showDragHandle: true,
                      isScrollControlled: true,
                      useSafeArea: true,
                      builder: (c) => SafeArea(
                        minimum: const EdgeInsets.only(bottom: 12),
                        child: SingleChildScrollView(
                          child: Column(mainAxisSize: MainAxisSize.min, children: [
                            const Padding(
                              padding: EdgeInsets.fromLTRB(20, 0, 20, 12),
                              child: Text('Which add-on plays first?', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w700)),
                            ),
                            for (final n in ['', PlayPrefs.bestOfAll, ...names])
                              ListTile(
                                leading: Icon(n == s.favAddon ? Icons.radio_button_checked_rounded : Icons.radio_button_off_rounded,
                                    color: n == s.favAddon ? Ink2.accent : Colors.white38),
                                title: Text(n.isEmpty ? 'First in my list' : n == PlayPrefs.bestOfAll ? 'None' : n),
                                subtitle: n.isEmpty ? const Text('In the order of your add-ons, from the top') : n == PlayPrefs.bestOfAll ? const Text('The best of all of them') : null,
                                onTap: () => Navigator.pop(c, n),
                              ),
                          ]),
                        ),
                      ),
                    );
                    if (v != null) s.put('pp_fav_addon', v);
                  },
                ),
              ]),
              _head('Language'),
              _card([
                ListTile(
                  title: const Text('Preferred audio languages'),
                  subtitle: Text(
                      [AppPrefs.i.audioLang, AppPrefs.i.audioLang2, AppPrefs.i.audioLang3].where((x) => x.isNotEmpty).join(', then ').isEmpty
                          ? 'Up to three; a film plays in the first it has'
                          : [AppPrefs.i.audioLang, AppPrefs.i.audioLang2, AppPrefs.i.audioLang3].where((x) => x.isNotEmpty).join(', then '),
                      style: const TextStyle(color: Ink2.faint)),
                  trailing: const Icon(Icons.chevron_right_rounded),
                  onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const AudioSettingsPage())),
                ),
              ]),
              _head('Sources'),
              _card([
                _chips<int>('Largest file', 'Sources bigger than this aren\'t shown or played', const [0, 5, 10, 20, 30, 50, 80], s.maxGb, (v) => v == 0 ? 'No limit' : '$v GB',
                    (v) => s.put('pp_maxgb', v)),
                Padding(
                  padding: const EdgeInsets.fromLTRB(16, 12, 16, 12),
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    const Text('Resolutions', style: TextStyle(fontSize: 16)),
                    const Text('Only these are shown (none picked: all). One that doesn\'t say its resolution stays.', style: TextStyle(color: Ink2.faint, fontSize: 13)),
                    const SizedBox(height: 8),
                    Wrap(spacing: 8, runSpacing: 6, children: [
                      for (final e in const {'4k': '4K', '1080p': '1080p', '720p': '720p', 'sd': 'SD'}.entries)
                        FilterChip(
                          label: Text(e.value),
                          selected: s.resolutions.contains(e.key),
                          onSelected: (on) => s.put('pp_res', on ? (Set.of(s.resolutions)..add(e.key)) : (Set.of(s.resolutions)..remove(e.key))),
                        ),
                    ]),
                  ]),
                ),
                _sw('Smallest file first', 'Of the best resolution there is, the smallest file plays first: it starts sooner', s.smallFirst, (v) => s.put('pp_small_first', v)),
                _chips<int>('Most per resolution', 'Each resolution (4K, 1080p…) shows this many sources at most', const [0, 1, 2, 3, 5, 10], s.perRes,
                    (v) => v == 0 ? 'All' : '$v', (v) => s.put('pp_per_res', v)),
                _chips<String>('First', 'The resolution that plays first when there is one', const ['best', '4k', '1080p', '720p'], s.firstRes,
                    (v) => const {'best': 'The best', '4k': '4K', '1080p': '1080p', '720p': '720p'}[v]!, (v) => s.put('pp_first', v)),
                const Padding(
                  padding: EdgeInsets.fromLTRB(16, 0, 16, 14),
                  child: Text('If nothing is left after these, every source shows, so something still plays.', style: TextStyle(color: Ink2.faint, fontSize: 13)),
                ),
              ]),
              _head('Up next'),
              _card([
                _chips<int>('Next episode card', 'Shown this long before an episode ends, with Play now', const [0, 10, 20, 30, 60], s.nextPrompt, (v) => v == 0 ? 'Off' : '${v}s',
                    (v) => s.put('pp_next', v)),
              ]),
              _head('Skip'),
              _card([
                _chips<int>('Intro and outro', 'When an episode\'s song, recap or credits are known (IntroDB): a button to skip them, skipped by itself, or nothing',
                    const [0, 1, 2], s.skipMode, (v) => const ['Skip button', 'Skip by itself', 'Off'][v], (v) => s.put('pp_skip', v)),
                _chips<int>('Double tap', 'A double tap on the left goes back this far, on the right this far on', const [5, 10, 15, 30], s.seekStep, (v) => '${v}s', (v) => s.put('pp_seek', v)),
              ]),
              _head('Player interface'),
              _card([
                _sw('Show the title\'s logo', 'Its picture-name in place of the written one, when the add-on has it', s.showLogo, (v) => s.put('pp_logo', v)),
                _sw('Loading picture', 'The title\'s picture till the film comes', s.loadingCover, (v) => s.put('pp_cover', v)),
              ]),
              _head('Player buttons'),
              _card([
                for (final e in PlayPrefs.buttons.entries)
                  _sw(e.value, 'Shown in the player (the bar or More)', s.shows(e.key), (v) => s.put('pp_hidden', v ? (Set.of(s.hidden)..remove(e.key)) : (Set.of(s.hidden)..add(e.key)))),
              ]),
            ]),
          );
        },
      );
}
