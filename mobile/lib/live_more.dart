import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'dart:isolate';

import 'package:flutter/material.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'livetv.dart';
import 'sports.dart';
import 'sports_brain.dart';
import 'store.dart';
import 'ui.dart';

Color get _lime => Ink2.accent;

/// What the owner did to the channels, as on the TV: favourites, hidden channels and folders, the order moved to.
/// By the channel's exact name ("n:espn hd"), so every copy of it counts and it syncs between devices.
class ChannelPrefs extends ChangeNotifier {
  ChannelPrefs._();
  static final ChannelPrefs i = ChannelPrefs._();
  SharedPreferences? _p;
  Set<String> favs = {}, hidden = {}, hiddenGroups = {};
  /// The channels played lately, newest first, by name (Live TV → Recent; the owner, 2026-12-03). On this device.
  List<String> recent = [];
  /// The countries in the owner's order (Edit channels: dragged, or held → to the top / bottom).
  List<String> countryOrder = [];
  final Map<String, List<String>> orders = {};

  /// Read from the phone's settings once: until then nothing here is compared or sent (LiveShare).
  bool loaded = false;

  Future<void> load() async {
    final p = _p = await SharedPreferences.getInstance();
    favs = (p.getStringList('live_favs') ?? []).toSet();
    recent = p.getStringList('live_recent') ?? [];
    hidden = (p.getStringList('live_hidden') ?? []).toSet();
    hiddenGroups = (p.getStringList('live_hidden_groups') ?? []).toSet();
    countryOrder = p.getStringList('live_country_order') ?? [];
    try {
      countryRenames = Map<String, String>.from(jsonDecode(p.getString('live_country_names') ?? '{}') as Map);
    } catch (_) {}
    orders.clear();
    for (final k in p.getKeys()) {
      if (k.startsWith('live_order:')) orders[k.substring(11)] = p.getStringList(k) ?? [];
    }
    loaded = true;
    notifyListeners();
  }

  static String key(Channel c) => c.key;
  bool fav(Channel c) => favs.contains(key(c));
  bool shown(Channel c) => (hidden.isEmpty || !hidden.contains(key(c))) && !hiddenGroups.contains(c.group);

  Future<void> _save() async {
    final p = _p ?? await SharedPreferences.getInstance();
    await p.setStringList('live_favs', favs.toList());
    await p.setStringList('live_hidden', hidden.toList());
    await p.setStringList('live_hidden_groups', hiddenGroups.toList());
    await p.setStringList('live_country_order', countryOrder);
    for (final e in orders.entries) {
      await p.setStringList('live_order:${e.key}', e.value);
    }
    notifyListeners();
    Live.i.refilter();
  }

  /// Another device's changes (LiveShare): favourites, hidden channels and folders, the countries' order and names.
  Future<void> takeShared({required Set<String> favs, required Set<String> hidden, required Set<String> groups, required List<String> order, required Map<String, String> names}) async {
    this.favs = favs;
    this.hidden = hidden;
    hiddenGroups = groups;
    countryOrder = order;
    countryRenames = names;
    final p = _p ?? await SharedPreferences.getInstance();
    await p.setString('live_country_names', jsonEncode(countryRenames));
    await _save();
  }

  /// A channel opened: first in Recent, thirty kept.
  Future<void> played(Channel c) async {
    final k = key(c);
    recent.remove(k);
    recent.insert(0, k);
    if (recent.length > 30) recent = recent.sublist(0, 30);
    final p = _p ?? await SharedPreferences.getInstance();
    await p.setStringList('live_recent', recent);
  }

  Future<void> setFav(Channel c, bool on) {
    on ? favs.add(key(c)) : favs.remove(key(c));
    return _save();
  }

  Future<void> hide(Channel c, bool on) {
    on ? hidden.add(key(c)) : hidden.remove(key(c));
    return _save();
  }

  /// Countries as the owner put them: the ones he moved first, in his order; the rest as given (most channels first).
  List<String> sortCountries(Iterable<String> codes) {
    final l = codes.toList();
    int at(String c) {
      var i = countryOrder.indexOf(c);
      // the TV and the PC name some countries otherwise (this phone's USA is their US): found by either name
      if (i < 0 && _sameCountry[c] != null) i = countryOrder.indexOf(_sameCountry[c]!);
      return i < 0 ? 1 << 30 : i;
    }

    final was = List.of(l);
    return l..sort((a, b) => at(a) != at(b) ? at(a) - at(b) : was.indexOf(a) - was.indexOf(b));
  }

  /// The whole order, as it now stands on screen.
  /// A country's own name for it ("NA" → "North America"); empty gives the first name back.
  Future<void> renameCountry(String code, String name) async {
    final p = await SharedPreferences.getInstance();
    if (name.trim().isEmpty) {
      countryRenames.remove(code);
    } else {
      countryRenames[code] = name.trim();
    }
    await p.setString('live_country_names', jsonEncode(countryRenames));
    notifyListeners();
  }

  Future<void> setCountryOrder(List<String> codes) {
    countryOrder = List.of(codes);
    return _save();
  }

  /// A whole country's folders at once.
  Future<void> hideGroups(Iterable<String> gs, bool on) {
    on ? hiddenGroups.addAll(gs) : hiddenGroups.removeAll(gs);
    return _save();
  }

  Future<void> hideGroup(String g, bool on) {
    on ? hiddenGroups.add(g) : hiddenGroups.remove(g);
    return _save();
  }

  /// A folder's channels in the owner's order: those moved first, as placed; the rest as the list has them.
  List<Channel> ordered(String group, List<Channel> l) {
    final o = orders[group];
    if (o == null || o.isEmpty) return l;
    int at(Channel c) {
      final i = o.indexOf(key(c));
      return i < 0 ? 1 << 30 : i;
    }

    final was = List.of(l);
    return List.of(l)..sort((a, b) => at(a) != at(b) ? at(a) - at(b) : was.indexOf(a) - was.indexOf(b));
  }

  /// Moved within its folder: to the top, up one, down one or to the bottom.
  Future<void> move(Channel c, List<Channel> folder, String how) {
    final l = ordered(c.group, folder).map(key).toList();
    final k = key(c);
    final i = l.indexOf(k);
    if (i < 0) return Future.value();
    l.removeAt(i);
    final to = switch (how) { 'top' => 0, 'up' => (i - 1).clamp(0, l.length), 'down' => (i + 1).clamp(0, l.length), _ => l.length };
    l.insert(to, k);
    orders[c.group] = l;
    return _save();
  }
}

/// Hold a channel: the same choices as on the TV.
Future<void> channelMenu(BuildContext context, Channel c) async {
  final cp = ChannelPrefs.i;
  final folder = Live.i.groups.firstWhere((g) => g.channels.contains(c), orElse: () => Group(c.group, '')).channels;
  final pick = await showModalBottomSheet<String>(
    context: context,
    backgroundColor: const Color(0xFF141416),
    isScrollControlled: true,
    builder: (s) => SafeArea(
      child: SingleChildScrollView(
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          ListTile(title: Text(c.name, style: const TextStyle(fontWeight: FontWeight.w700)), subtitle: Text(c.group, style: const TextStyle(color: Ink2.faint))),
          ListTile(
              leading: Icon(cp.fav(c) ? Icons.star_rounded : Icons.star_border_rounded, color: _lime),
              title: Text(cp.fav(c) ? 'Remove from Favorites' : 'Add to Favorites'),
              onTap: () => Navigator.pop(s, 'fav')),
          ListTile(leading: const Icon(Icons.vertical_align_top_rounded), title: const Text('Move to the top'), onTap: () => Navigator.pop(s, 'top')),
          ListTile(leading: const Icon(Icons.arrow_upward_rounded), title: const Text('Move up'), onTap: () => Navigator.pop(s, 'up')),
          ListTile(leading: const Icon(Icons.arrow_downward_rounded), title: const Text('Move down'), onTap: () => Navigator.pop(s, 'down')),
          ListTile(leading: const Icon(Icons.vertical_align_bottom_rounded), title: const Text('Move to the bottom'), onTap: () => Navigator.pop(s, 'bottom')),
          ListTile(leading: const Icon(Icons.sports_rounded), title: const Text('Add to a sport or competition'), onTap: () => Navigator.pop(s, 'pin')),
          ListTile(leading: const Icon(Icons.visibility_off_rounded), title: const Text('Hide this channel'), onTap: () => Navigator.pop(s, 'hide')),
          ListTile(leading: const Icon(Icons.folder_off_rounded), title: Text('Hide the folder "${c.group}"'), onTap: () => Navigator.pop(s, 'folder')),
        ]),
      ),
    ),
  );
  if (pick == null || !context.mounted) return;
  void say(String t) => ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(t)));
  switch (pick) {
    case 'fav':
      final on = !cp.fav(c);
      await cp.setFav(c, on);
      say(on ? 'In Favorites' : 'Taken off Favorites');
    case 'top':
    case 'up':
    case 'down':
    case 'bottom':
      await cp.move(c, folder, pick);
    case 'hide':
      await cp.hide(c, true);
      say('${c.name} is hidden. Settings → Live TV → Hidden brings it back.');
    case 'folder':
      await cp.hideGroup(c.group, true);
      say('"${c.group}" is hidden. Settings → Live TV → Hidden brings it back.');
    case 'pin':
      if (context.mounted) await _pin(context, c);
  }
}

/// A sport, then the whole sport or one competition: the channel offered high up on those games.
Future<void> _pin(BuildContext context, Channel c) async {
  final sports = <String>[];
  for (final l in leagues) {
    if (!sports.contains(l.sport)) sports.add(l.sport);
  }
  final sp = await showModalBottomSheet<String>(
    context: context,
    backgroundColor: const Color(0xFF141416),
    builder: (s) => SafeArea(
      child: ListView(shrinkWrap: true, children: [
        const ListTile(title: Text('Which sport?', style: TextStyle(fontWeight: FontWeight.w700))),
        for (final x in sports) ListTile(leading: Icon(sportIcons[x] ?? Icons.sports_rounded), title: Text(sportNames[x] ?? x), onTap: () => Navigator.pop(s, x)),
      ]),
    ),
  );
  if (sp == null || !context.mounted) return;
  final tag = await showModalBottomSheet<String>(
    context: context,
    backgroundColor: const Color(0xFF141416),
    isScrollControlled: true,
    builder: (s) => DraggableScrollableSheet(
      expand: false,
      initialChildSize: 0.7,
      builder: (s, sc) => ListView(controller: sc, children: [
        ListTile(title: Text('All of ${sportNames[sp] ?? sp}', style: const TextStyle(fontWeight: FontWeight.w700)), onTap: () => Navigator.pop(s, 'sport:$sp')),
        for (final l in leagues.where((l) => l.sport == sp)) ListTile(title: Text(l.name), onTap: () => Navigator.pop(s, 'league:${l.name}')),
      ]),
    ),
  );
  if (tag == null) return;
  final p = await SharedPreferences.getInstance();
  final pins = p.getStringList('sports_pins') ?? <String>[];
  final k = byCard(c.name, countryOf(c.name).isNotEmpty ? countryOf(c.name) : countryOf(c.group));
  for (final key in [byName(c.name), if (k != null) k]) {
    if (!pins.contains('$key\t$tag')) pins.add('$key\t$tag');
  }
  await p.setStringList('sports_pins', pins);
  // pinned to a competition: no longer taken off its games (the owner, 2026-12-03: pinned back, it stayed away)
  final keys = [byName(c.name), if (k != null) k];
  final lg = tag.startsWith('league:') ? tag.substring(7) : null;
  final off = p.getStringList('sports_blocked') ?? <String>[];
  final left = [for (final e in off) if (!keys.any((x) => e == '$lg\t$x')) e];
  if (lg != null && left.length != off.length) await p.setStringList('sports_blocked', left);
  if (lg != null) {
    // and first in its games, above the ones moved
    final o = p.getStringList('sports_order:$lg') ?? <String>[];
    o.removeWhere(keys.contains);
    o.insertAll(0, keys);
    await p.setStringList('sports_order:$lg', o);
  }
  Finder.i.forget();
  if (context.mounted) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text('${c.name} comes up first in ${tag.substring(tag.indexOf(':') + 1)} games.')));
}

/// The hidden channels and folders, to bring back.
class HiddenPage extends StatelessWidget {
  const HiddenPage({super.key});
  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: ChannelPrefs.i,
        builder: (context, _) {
          final cp = ChannelPrefs.i;
          return Scaffold(
            backgroundColor: Ink2.page,
            appBar: AppBar(backgroundColor: Ink2.bar, title: const Text('Hidden')),
            body: cp.hidden.isEmpty && cp.hiddenGroups.isEmpty
                ? const Padding(padding: EdgeInsets.all(24), child: Text('Nothing hidden. Hold a channel in Live TV to hide it or its folder.', style: TextStyle(color: Ink2.soft)))
                : ListView(children: [
                    for (final g in cp.hiddenGroups)
                      ListTile(
                          leading: const Icon(Icons.folder_off_rounded),
                          title: Text(g),
                          trailing: TextButton(onPressed: () => cp.hideGroup(g, false), child: const Text('Show'))),
                    for (final k in cp.hidden)
                      ListTile(
                          leading: const Icon(Icons.visibility_off_rounded),
                          title: Text(k.substring(2)),
                          trailing: TextButton(
                              onPressed: () {
                                cp.hidden.remove(k);
                                cp._save();
                              },
                              child: const Text('Show'))),
                  ]),
          );
        },
      );
}

// ---- guides (XMLTV) ---------------------------------------------------------------------------

/// The guides: each list's own (from the TV) and up to five more added here. What's on now and next,
/// read off the screen's thread, again every six hours.
class Guides extends ChangeNotifier {
  Guides._();
  static final Guides i = Guides._();
  static const most = 5;
  List<String> added = [];
  final Map<String, List<Show>> _by = {};
  DateTime? _at;
  bool loading = false;
  String? said;

  Future<void> load() async {
    added = (await SharedPreferences.getInstance()).getStringList('guides') ?? [];
    notifyListeners();
  }

  List<String> get fromLists => [
        for (final l in Store.i.lists)
          if ('${l['epg'] ?? ''}'.isNotEmpty) '${l['epg']}',
      ];

  Future<String?> add(String url) async {
    final u = url.trim();
    if (!u.startsWith('http')) return 'A guide is a web address (http… ending in .xml or .xml.gz).';
    if (added.length >= most) return 'Five guides at most. Remove one first.';
    if (added.contains(u) || fromLists.contains(u)) return 'That guide is here already.';
    added.add(u);
    await (await SharedPreferences.getInstance()).setStringList('guides', added);
    _at = null;
    notifyListeners();
    read();
    return null;
  }

  Future<void> remove(String u) async {
    added.remove(u);
    await (await SharedPreferences.getInstance()).setStringList('guides', added);
    _at = null;
    notifyListeners();
    read();
  }

  /// Everything the guides have for a channel (the hours kept: three back, twelve ahead).
  List<Show> shows(Channel c) {
    final id = c.epgId.toLowerCase();
    return id.isEmpty ? const <Show>[] : _by[id] ?? const <Show>[];
  }

  /// What's on now on a channel, by its guide id; null when the guides don't have it.
  Show? now(Channel c) {
    if (_at == null || DateTime.now().difference(_at!).inHours >= 6) read();
    final id = c.epgId.toLowerCase();
    if (id.isEmpty) return null;
    for (final s in _by[id] ?? const <Show>[]) {
      if (s.on) return s;
    }
    return null;
  }

  Future<void> read() async {
    if (loading) return;
    final urls = [...fromLists, ...added];
    _at = DateTime.now();
    if (urls.isEmpty) return;
    loading = true;
    said = null;
    notifyListeners();
    final got = <String, List<List<Object>>>{};
    for (final u in urls) {
      try {
        final part = await Isolate.run(() => _readGuide(u));
        for (final e in part.entries) {
          (got[e.key] ??= []).addAll(e.value);
        }
      } catch (_) {
        said = 'A guide didn\'t answer. The others still show.';
      }
    }
    _by
      ..clear()
      ..addAll({for (final e in got.entries) e.key: [for (final x in e.value) Show(x[0] as String, x[1] as int, x[2] as int)]});
    loading = false;
    notifyListeners();
  }
}

final _prog = RegExp(r'<programme\b([^>]*)>([\s\S]*?)</programme>');
final _attr = RegExp(r'(start|stop|channel)="([^"]*)"');
final _title = RegExp(r'<title[^>]*>([\s\S]*?)</title>');

int _when(String s) {
  // 20261129200000 +0000
  final m = RegExp(r'^(\d{4})(\d\d)(\d\d)(\d\d)(\d\d)(\d\d)\s*([+-]\d{4})?').firstMatch(s.trim());
  if (m == null) return 0;
  final t = DateTime.utc(int.parse(m.group(1)!), int.parse(m.group(2)!), int.parse(m.group(3)!), int.parse(m.group(4)!), int.parse(m.group(5)!), int.parse(m.group(6)!));
  var off = 0;
  final z = m.group(7);
  if (z != null) off = (int.parse(z.substring(1, 3)) * 60 + int.parse(z.substring(3))) * (z.startsWith('-') ? -1 : 1);
  return t.subtract(Duration(minutes: off)).millisecondsSinceEpoch;
}

String _unesc(String s) => s.replaceAll('&amp;', '&').replaceAll('&lt;', '<').replaceAll('&gt;', '>').replaceAll('&quot;', '"').replaceAll('&#39;', "'").replaceAll('&apos;', "'").trim();

/// One guide read as it streams in, only the hours around now kept: channel id → [title, start, stop].
Future<Map<String, List<List<Object>>>> _readGuide(String url) async {
  final now = DateTime.now().millisecondsSinceEpoch, from = now - 3 * 3600000, to = now + 12 * 3600000;
  final client = HttpClient()..connectionTimeout = const Duration(seconds: 20);
  final rq = await client.getUrl(Uri.parse(url));
  final rs = await rq.close().timeout(const Duration(seconds: 40));
  Stream<List<int>> bytes = rs;
  final gz = url.toLowerCase().endsWith('.gz') || (rs.headers.value('content-type') ?? '').contains('gzip');
  if (gz) bytes = bytes.transform(gzip.decoder);
  final out = <String, List<List<Object>>>{};
  var buf = '';
  await for (final chunk in bytes.transform(const Utf8Decoder(allowMalformed: true))) {
    buf += chunk;
    var last = 0;
    for (final m in _prog.allMatches(buf)) {
      last = m.end;
      final at = {for (final a in _attr.allMatches(m.group(1)!)) a.group(1)!: a.group(2)!};
      final st = _when(at['start'] ?? ''), en = _when(at['stop'] ?? '');
      if (en < from || st > to) continue;
      final t = _title.firstMatch(m.group(2)!)?.group(1);
      if (t == null) continue;
      (out[(at['channel'] ?? '').toLowerCase()] ??= []).add([_unesc(t), st, en]);
    }
    buf = last > 0 ? buf.substring(last) : (buf.length > 2000000 ? buf.substring(buf.length - 200000) : buf);
  }
  client.close();
  return out;
}

/// Settings → Live TV → Guides: the ones there, and up to five more.
class GuidesPage extends StatefulWidget {
  const GuidesPage({super.key});
  @override
  State<GuidesPage> createState() => _GuidesPageState();
}

class _GuidesPageState extends State<GuidesPage> {
  final field = TextEditingController();
  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: Guides.i,
        builder: (context, _) {
          final g = Guides.i;
          return Scaffold(
            backgroundColor: Ink2.page,
            appBar: AppBar(backgroundColor: Ink2.bar, title: const Text('Guides')),
            body: ListView(padding: const EdgeInsets.all(16), children: [
              const Text('What\'s on now under each channel comes from these. Your server\'s own guide is always used too.', style: TextStyle(color: Ink2.soft)),
              const SizedBox(height: 16),
              if (g.fromLists.isNotEmpty) ...[
                const Text('FROM YOUR LISTS', style: TextStyle(color: Colors.white54, letterSpacing: 1.4, fontWeight: FontWeight.w700, fontSize: 12)),
                for (final u in g.fromLists) ListTile(contentPadding: EdgeInsets.zero, leading: const Icon(Icons.event_note_rounded), title: Text(Uri.tryParse(u)?.host ?? 'Guide', maxLines: 1)),
                const SizedBox(height: 10),
              ],
              Text('ADDED HERE · ${g.added.length} OF ${Guides.most}', style: const TextStyle(color: Colors.white54, letterSpacing: 1.4, fontWeight: FontWeight.w700, fontSize: 12)),
              for (final u in g.added)
                ListTile(
                  contentPadding: EdgeInsets.zero,
                  leading: Icon(Icons.event_note_rounded, color: _lime),
                  title: Text(Uri.tryParse(u)?.host ?? u, maxLines: 1),
                  subtitle: Text(Uri.tryParse(u)?.path ?? '', maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Ink2.faint)),
                  trailing: IconButton(icon: const Icon(Icons.delete_outline_rounded), onPressed: () => g.remove(u)),
                ),
              if (g.added.length < Guides.most) ...[
                const SizedBox(height: 10),
                TextField(controller: field, autocorrect: false, keyboardType: TextInputType.url, decoration: const InputDecoration(labelText: 'Guide address (XMLTV, .xml or .xml.gz)')),
                const SizedBox(height: 10),
                FilledButton.icon(
                  onPressed: () async {
                    final err = await g.add(field.text);
                    if (!context.mounted) return;
                    if (err == null) field.clear();
                    ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(err ?? 'Guide added. Reading it…')));
                  },
                  icon: const Icon(Icons.add_rounded),
                  label: const Text('Add guide'),
                ),
              ],
              if (g.loading) const Padding(padding: EdgeInsets.all(16), child: Row(children: [CircularProgressIndicator(), SizedBox(width: 14), Text('Reading the guides…')])),
              if (g.said != null) Text(g.said!, style: const TextStyle(color: Colors.orangeAccent)),
            ]),
          );
        },
      );
}

/// This phone's tag for a country, as the TV and the PC name it (the owner, 2026-12-22: the phone's order differed).
const _sameCountry = {
  'GB': 'UK', 'EN': 'UK', 'USA': 'US', 'SP': 'ES', 'GER': 'DE', 'ITA': 'IT', 'POR': 'PT', 'BRA': 'BR', 'NED': 'NL', 'TUR': 'TR',
  'ARA': 'AR', 'ARAB': 'AR', 'KSA': 'SA', 'CARIB': 'CRB', 'CAR': 'CRB', 'MENA': 'AR', 'AFR': 'AF', 'YU': 'EXYU', 'LA': 'LAT', 'LATAM': 'LAT',
  'LATI': 'LAT', 'COL': 'CO', 'CHI': 'CL', 'PER': 'PE', 'VEN': 'VE', 'ECU': 'EC', 'URU': 'UY', 'PAR': 'PY', 'BOL': 'BO', 'CRC': 'CR',
  'DOM': 'DO', 'MEX': 'MX', 'FRA': 'FR', 'ESP': 'ES', 'JPN': 'JP', 'KOR': 'KR',
};
