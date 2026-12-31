import 'multi.dart' show Multi;
import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'dart:typed_data' show Uint8List;

import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;
import 'package:media_kit/media_kit.dart';
import 'package:media_kit_video/media_kit_video.dart';
import 'package:path_provider/path_provider.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'addons.dart';
import 'lists_page.dart';
import 'live_edit.dart';
import 'live_player.dart';
import 'live_more.dart';
import 'prefs.dart';
import 'store.dart';
import 'ui.dart';
import 'live_look.dart';
import 'net_image.dart';
import 'mini_player.dart';
import 'sports_brain.dart' show byName;
import 'tab_seen.dart';

/// A Live TV channel, from an Xtream server or an M3U list. Its address with the login is made only to play.
final _adultWords = RegExp(r'(adult|xxx|18\+|\+18|porn|for adults|adultos|erotic)', caseSensitive: false);

class Channel {
  final String name, logo, group, epgId;
  final int list;
  final String streamId, url;
  Channel(this.name, this.logo, this.group, this.epgId, this.list, this.streamId, this.url);

  String? _base, _qual, _key;
  bool? _adult;

  /// Its name as the owner's favourites and hidden ones know it (ChannelPrefs.key), worked out once.
  String get key => _key ??= byName(name);
  bool get adult => _adult ??= _adultWords.hasMatch(group) || _adultWords.hasMatch(name);

  /// What the page asks of every channel, worked out where the list is read, off the screen's thread.
  void prepare() {
    adult;
    base;
    qual;
  }
  /// The name without its quality words at the end: "Bein Sport 01 FHD" → "Bein Sport 01".
  String get base => _base ??= baseName(name);
  /// What its name says of its quality ("FHD", "4K"), or "" for none.
  String get qual => _qual ??= qualityOf(name);
}

const _qualWords = {
  'raw', 'sd', 'hd', 'fhd', 'uhd', '4k', '8k', 'hevc', 'h265', 'h.265', '1080', '1080p', '720', '720p', '2160', '2160p', '50fps', '60fps', 'backup', 'ᴴᴰ', 'ᶠᴴᴰ'
};

bool _sep(String ch) => ch.trim().isEmpty || '|:-_[]()'.contains(ch);

/// As on the TV: the quality words taken off the end, each after a separator ("ESPNHD" stays).
String baseName(String name) {
  final n = name.trim();
  var end = n.length;
  while (true) {
    var e = end;
    while (e > 0 && (n[e - 1] == ']' || n[e - 1] == ')' || n[e - 1].trim().isEmpty)) {
      e--;
    }
    var b = e;
    while (b > 0 && !_sep(n[b - 1])) {
      b--;
    }
    if (b == e) break;
    final w = n.substring(b, e).toLowerCase();
    var cut = b;
    if (w == 'fps') {
      var pe = b;
      while (pe > 0 && n[pe - 1].trim().isEmpty) {
        pe--;
      }
      var pb = pe;
      while (pb > 0 && !_sep(n[pb - 1])) {
        pb--;
      }
      final p = n.substring(pb, pe);
      if (p != '50' && p != '60') break;
      cut = pb;
    } else if (!_qualWords.contains(w)) {
      break;
    }
    while (cut > 0 && _sep(n[cut - 1])) {
      cut--;
    }
    if (cut == 0) break;
    end = cut;
  }
  final out = n.substring(0, end).trim();
  return out.isEmpty ? n : out;
}

String qualityOf(String name) {
  final n = name.trim();
  final b = baseName(n);
  return n.substring(b.length.clamp(0, n.length)).replaceAll(RegExp(r'[\[\]()|:_\-]'), ' ').trim().toUpperCase().replaceAll(RegExp(r'\s+'), ' ');
}

/// Best first, as on the TV: 4K, FHD, HD, the plain one, SD; 8K and RAW last.
int qualRank(String q) {
  const order = ['4K', 'UHD', 'FHD', 'HD', '', 'SD', '8K', 'RAW'];
  final w = q.split(' ').first;
  final i = order.indexOf(w == '2160P' ? '4K' : w == '1080P' ? 'FHD' : w == '720P' ? 'HD' : w);
  return i < 0 ? 4 : i;
}

/// One channel's copies (Bein Sport 01 FHD, HD, SD) together, in a folder, best first; the order kept.
List<List<Channel>> copiesOf(List<Channel> list) {
  final by = <String, List<Channel>>{};
  for (final c in list) {
    (by['${c.group}\n${c.base.toLowerCase()}'] ??= []).add(c);
  }
  for (final l in by.values) {
    if (l.length > 1) l.sort((a, b) => qualRank(a.qual) - qualRank(b.qual));
  }
  return by.values.toList();
}

class Group {
  final String name;
  final String code;
  final List<Channel> channels = [];
  Group(this.name, this.code);
}

/// "US| SPORTS", "UK: News", "MX - Deportes": the country's code at the front, as Lumen on the TV reads it.
/// Latin America's countries by name, for a "LAT| COLOMBIA" folder: each country on its own (owner, 2026-12-01).
const _latin = {
  'MEXICO': 'MX', 'MÉXICO': 'MX', 'COLOMBIA': 'CO', 'ARGENTINA': 'AR', 'CHILE': 'CL', 'PERU': 'PE', 'PERÚ': 'PE', 'VENEZUELA': 'VE',
  'ECUADOR': 'EC', 'DOMINICAN': 'DO', 'DOMINICANA': 'DO', 'PUERTO RICO': 'PR', 'COSTA RICA': 'CR', 'HONDURAS': 'HN', 'GUATEMALA': 'GT',
  'EL SALVADOR': 'SV', 'SALVADOR': 'SV', 'NICARAGUA': 'NI', 'PANAMA': 'PA', 'PANAMÁ': 'PA', 'BOLIVIA': 'BO', 'PARAGUAY': 'PY', 'URUGUAY': 'UY',
  'CUBA': 'CU', 'BRASIL': 'BR', 'BRAZIL': 'BR',
};

String countryOf(String group) {
  final m = RegExp(r'^\s*(LATAM|[A-Za-z]{2,4})\s*[|:\-–]', caseSensitive: false).firstMatch(group);
  if (m != null) {
    final code = m.group(1)!.toUpperCase();
    // "LAT| COLOMBIA", "LATAM| MX SPORTS": the country after it, not all of Latin America in one
    if (const {'LAT', 'LATAM', 'LATI', 'LATIN', 'LA'}.contains(code)) {
      final rest = group.substring(m.end).trim().toUpperCase();
      for (final e in _latin.entries) {
        if (rest.contains(e.key)) return e.value;
      }
      final c = RegExp(r'^([A-Z]{2})\b').firstMatch(rest);
      if (c != null && _latin.containsValue(c.group(1))) return c.group(1)!;
    }
    return code;
  }
  final words = {
    'USA': 'US', 'UNITED STATES': 'US', 'MEXICO': 'MX', 'MÉXICO': 'MX', 'SPAIN': 'ES', 'ESPAÑA': 'ES', 'UNITED KINGDOM': 'UK', 'ENGLAND': 'UK',
    'CANADA': 'CA', 'FRANCE': 'FR', 'GERMANY': 'DE', 'ITALY': 'IT', 'PORTUGAL': 'PT', 'BRAZIL': 'BR', 'BRASIL': 'BR', 'ARGENTINA': 'AR',
    'NETHERLANDS': 'NL', 'BELGIUM': 'BE', 'SWITZERLAND': 'CH', 'AUSTRIA': 'AT', 'POLAND': 'PL', 'GREECE': 'GR', 'TURKEY': 'TR', 'ARABIC': 'ARAB',
  };
  final up = group.toUpperCase();
  for (final e in words.entries) {
    if (up.contains(e.key)) return e.value;
  }
  return '';
}

/// A flag picture for a country code; empty when there's no one country (Latino, Arabic…).
String flagUrl(String code) {
  final c = {'UK': 'gb', 'USA': 'us', 'MEX': 'mx', 'ESP': 'es', 'ARG': 'ar', 'GER': 'de', 'FRA': 'fr', 'ITA': 'it', 'POR': 'pt', 'BRA': 'br'}[code] ??
      (code.length == 2 ? code.toLowerCase() : '');
  return c.isEmpty ? '' : 'https://flagcdn.com/w80/$c.png';
}

/// The provider sees a TV's browser, as Lumen on the TV sends: some servers answer nothing to an app's own name.
const liveAgent = 'Mozilla/5.0 (Linux; Android 9; Android TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Safari/537.36';

List<Channel> _parseXtream(List<Object> args) {
  final list = args[0] as int;
  final cats = <String, String>{};
  final cj = jsonDecode(utf8.decode(args[1] as Uint8List, allowMalformed: true));
  if (cj is List) {
    for (final c in cj) {
      if (c is Map) cats['${c['category_id']}'] = '${c['category_name'] ?? ''}';
    }
  }
  final sj = jsonDecode(utf8.decode(args[2] as Uint8List, allowMalformed: true));
  final out = <Channel>[];
  if (sj is! List) return out;
  for (final s in sj) {
    if (s is! Map || s['stream_id'] == null) continue;
    out.add(Channel('${s['name'] ?? ''}'.trim(), '${s['stream_icon'] ?? ''}', cats['${s['category_id']}'] ?? '', '${s['epg_channel_id'] ?? ''}', list, '${s['stream_id']}', '')..prepare());
  }
  return out;
}

List<Channel> _parseM3u(List<Object> args) {
  final list = args[0] as int;
  final out = <Channel>[];
  String name = '', logo = '', group = '', id = '';
  final attrs = RegExp(r'([a-z-]+)="([^"]*)"');
  for (final raw in const LineSplitter().convert(utf8.decode(args[1] as Uint8List, allowMalformed: true))) {
    final line = raw.trim();
    if (line.startsWith('#EXTINF')) {
      logo = group = id = '';
      for (final m in attrs.allMatches(line)) {
        switch (m.group(1)) {
          case 'tvg-logo':
            logo = m.group(2)!;
          case 'group-title':
            group = m.group(2)!;
          case 'tvg-id':
            id = m.group(2)!;
        }
      }
      final comma = line.lastIndexOf(',');
      name = comma >= 0 ? line.substring(comma + 1).trim() : '';
    } else if (line.isNotEmpty && !line.startsWith('#')) {
      out.add(Channel(name, logo, group, id, list, '', line)..prepare());
      name = logo = group = id = '';
    }
  }
  return out;
}

/// Why a list didn't come, in plain words (never the error: it can quote the address with the login).
class _NoList implements Exception {
  final String why;
  _NoList(this.why);
}

/// Every list's channels, by group. Kept on the phone after the first time, so Live TV opens at once;
/// read again from the provider every 12 hours, or when pulled down. The parsing off the screen's thread.
class Live extends ChangeNotifier {
  Live._();
  static final Live i = Live._();

  /// A country asked for from somewhere else (Home's countries): Live TV opens on it, then forgets it.
  String? want;
  void openCountry(String code) {
    want = code;
    notifyListeners();
  }

  /// The tab left: the preview stops (set by Live TV's page).
  static VoidCallback leftTab = () {};

  List<Group> groups = [];
  List<Channel> all = [];
  bool loading = false;
  String? error;
  String _for = '';

  static String get keyNow => _keyOf();
  static String _keyOf() => Store.i.lists.map((l) => '${l['url']}|${l['user']}|${l['kind']}').join('\n');

  /// The lists changed (added, taken off, a sync brought them): their channels read at once, not when Live TV opens.
  void follow() {
    Store.i.addListener(() {
      if (_keyOf() != _for) load(again: true);
    });
  }

  /// What's happening, for the screens: "Loading channels from … 12 MB".
  String step = '';

  Future<void>? _running;
  bool _more = false, _moreAgain = false;

  /// One reading at a time: asked again while one runs, it runs once more after.
  Future<void> load({bool again = false}) {
    if (_running != null) {
      _more = true;
      _moreAgain |= again;
      return _running!;
    }
    final f = _running = _load(again);
    f.whenComplete(() {
      _running = null;
      if (_more) {
        final a = _moreAgain;
        _more = _moreAgain = false;
        if (a || _keyOf() != _for) load(again: a);
      }
    });
    return f;
  }

  static String _hash(String s) {
    var h = 0x811c9dc5;
    for (final c in utf8.encode(s)) {
      h = ((h ^ c) * 0x01000193) & 0xffffffff;
    }
    return h.toRadixString(16);
  }

  /// The list's file on this phone: named by its address and user only (no password in it).
  static Future<File> _file(Map l, String part) async {
    final d = Directory('${(await getApplicationSupportDirectory()).path}/live');
    await d.create(recursive: true);
    return File('${d.path}/${_hash('${l['url']}|${l['user']}')}.$part');
  }

  /// The list's answer as it comes, the size on screen; gives up after 40 seconds with nothing coming, not before.
  Future<Uint8List> _fetch(Uri u, String label) async {
    final client = http.Client();
    try {
      final rq = http.Request('GET', u)..headers['User-Agent'] = liveAgent;
      final r = await client.send(rq).timeout(const Duration(seconds: 40));
      if (r.statusCode == 401 || r.statusCode == 403) throw _NoList('The list\'s server turned the login away. Check the user and password in Your lists.');
      if (r.statusCode >= 300) throw _NoList('The list\'s server answered with an error (${r.statusCode}). Try again later.');
      final b = BytesBuilder(copy: false);
      var shown = 0;
      await for (final chunk in r.stream.timeout(const Duration(seconds: 40))) {
        b.add(chunk);
        final mb = b.length ~/ (1 << 20);
        if (mb > shown) {
          shown = mb;
          step = '$label $mb MB…';
          notifyListeners();
        }
      }
      return b.takeBytes();
    } on _NoList {
      rethrow;
    } on TimeoutException {
      throw _NoList('The list\'s server stopped answering. Check the phone\'s connection and pull down to try again.');
    } catch (_) {
      throw _NoList('Couldn\'t reach the list\'s server. Check the phone\'s connection and pull down to try again.');
    } finally {
      client.close();
    }
  }

  Future<List<Channel>> _read(int n, Map l, {required bool net}) async {
    final xt = '${l['kind']}' == 'xtream';
    final a = await _file(l, xt ? 'cats' : 'm3u'), b = await _file(l, 'streams');
    if (!net) {
      if (!await a.exists() || (xt && !await b.exists())) return [];
      return xt ? compute(_parseXtream, <Object>[n, await a.readAsBytes(), await b.readAsBytes()]) : compute(_parseM3u, <Object>[n, await a.readAsBytes()]);
    }
    final label = 'Loading channels from ${l['name'] ?? 'your list'}${Store.i.lists.length > 1 ? ' (${n + 1} of ${Store.i.lists.length})' : ''}…';
    step = label;
    notifyListeners();
    List<Channel> got;
    if (xt) {
      final api = '${l['url']}/player_api.php?username=${Uri.encodeComponent('${l['user']}')}&password=${Uri.encodeComponent('${l['pass']}')}';
      final cats = await _fetch(Uri.parse('$api&action=get_live_categories'), label);
      final streams = await _fetch(Uri.parse('$api&action=get_live_streams'), label);
      step = 'Sorting ${l['name'] ?? 'your list'}\'s channels…';
      notifyListeners();
      got = await compute(_parseXtream, <Object>[n, cats, streams]);
      if (got.isNotEmpty) {
        await a.writeAsBytes(cats, flush: true);
        await b.writeAsBytes(streams, flush: true);
      }
    } else {
      final body = await _fetch(Uri.parse('${l['url']}'), label);
      step = 'Sorting ${l['name'] ?? 'your list'}\'s channels…';
      notifyListeners();
      got = await compute(_parseM3u, <Object>[n, body]);
      if (got.isNotEmpty) await a.writeAsBytes(body, flush: true);
    }
    if (got.isEmpty) throw _NoList('${l['name'] ?? 'A list'} answered, but with no live channels.');
    return got;
  }

  Future<void> _load(bool again) async {
    try {
      await _loadNow(again);
    } catch (_) {
      error ??= 'Live TV couldn\'t read the channels. Pull down to try again.';
    } finally {
      if (loading) {
        loading = false;
        step = '';
        notifyListeners();
      }
    }
  }

  /// Read once by itself for these lists; after that only when asked (pulled down, a list changed).
  String triedFor = '';

  Future<void> _loadNow(bool again) async {
    final key = _keyOf();
    triedFor = key;
    if (!again && key == _for && all.isNotEmpty) return;
    _for = key;
    loading = true;
    error = null;
    step = 'Loading channels…';
    notifyListeners();
    final lists = [...Store.i.lists];
    final got = List<List<Channel>>.filled(lists.length, const []);
    final p = await SharedPreferences.getInstance();
    // what's kept here first: the channels show at once
    for (var n = 0; n < lists.length; n++) {
      try {
        got[n] = await _read(n, lists[n], net: false);
      } catch (_) {}
    }
    _raw = [for (final g in got) ...g];
    _sort();
    notifyListeners();
    // then the provider, when it's been 12 hours or asked
    var fresh = false;
    for (var n = 0; n < lists.length; n++) {
      final at = p.getInt('live_read:${_hash('${lists[n]['url']}|${lists[n]['user']}')}') ?? 0;
      if (!again && got[n].isNotEmpty && DateTime.now().millisecondsSinceEpoch - at < 12 * 3600000) continue;
      try {
        got[n] = await _read(n, lists[n], net: true);
        fresh = true;
        await p.setInt('live_read:${_hash('${lists[n]['url']}|${lists[n]['user']}')}', DateTime.now().millisecondsSinceEpoch);
      } on _NoList catch (e) {
        if (got[n].isEmpty) error = e.why;
      } catch (_) {
        if (got[n].isEmpty) error = 'A list didn\'t come. Pull down to try again.';
      }
      if (_keyOf() != key) break; // the lists changed meanwhile: read again after
    }
    // nothing newer read: already sorted
    if (fresh) {
      _raw = [for (final g in got) ...g];
      _sort();
    }
    if (error == null && all.isEmpty) {
      error = _raw.isEmpty ? 'Your list answered with no live channels.' : 'Every channel is hidden (Adult categories off, or hidden folders in Settings → Live TV → Hidden).';
    }
    step = '';
    loading = false;
    notifyListeners();
  }

  List<Channel> _raw = [];

  /// The lists as shown: adult groups only with Adult categories on (Settings).
  void refilter() {
    _sort();
    notifyListeners();
  }

  /// Every channel the search looks in: the hidden ones too (a game on a country turned off still comes up).
  List<Channel> searchable = [];

  /// Every folder and how many channels it has, the hidden ones too (Edit channels).
  Map<String, int> folders = {};

  void _sort() {
    final cp = ChannelPrefs.i;
    // the lists switched off in Settings: nothing from them anywhere (the owner, 2026-12-21)
    final allowed = AppPrefs.i.listsOff ? <Channel>[] : (AppPrefs.i.adult ? _raw : _raw.where((c) => !c.adult)).toList();
    folders = {};
    for (final c in allowed) {
      folders[c.group] = (folders[c.group] ?? 0) + 1;
    }
    searchable = allowed;
    final got = allowed.where(cp.shown).toList();
    final byName = <String, Group>{};
    for (final c in got) {
      byName.putIfAbsent(c.group, () => Group(c.group.isEmpty ? 'Other' : c.group, countryOf(c.group))).channels.add(c);
    }
    // each folder in the order the owner moved its channels to
    for (final e in byName.entries) {
      // a copy: with no order moved, ordered() gives back the same list, and clearing it emptied every folder
      final o = List.of(cp.ordered(e.key, e.value.channels));
      e.value.channels
        ..clear()
        ..addAll(o);
    }
    groups = byName.values.toList();
    all = [for (final g in groups) ...g.channels];
  }

  /// The address to play, the login in it, made now.
  String urlOf(Channel c, {bool hls = false}) {
    if (c.url.isNotEmpty) return c.url;
    final l = Store.i.lists[c.list];
    return '${l['url']}/live/${Uri.encodeComponent('${l['user']}')}/${Uri.encodeComponent('${l['pass']}')}/${c.streamId}.${hls ? 'm3u8' : 'ts'}';
  }
}

/// One programme of a channel's guide.
class Show {
  final String title;
  final int start, end;
  Show(this.title, this.start, this.end);
  bool get on {
    final n = DateTime.now().millisecondsSinceEpoch;
    return start <= n && n < end;
  }
}

String _hm(int ms) => timeOf(ms);

/// A programme's hour, for the channel cards.
String hm(int ms) => _hm(ms);

/// What's on, for the channels on screen only: asked of the server one at a time (gently), kept 20 minutes.
class Epg extends ChangeNotifier {
  Epg._();
  static final Epg i = Epg._();
  final Map<String, List<Show>> _got = {};
  final Map<String, int> _asked = {};
  final List<Channel> _queue = [];
  bool _busy = false;

  static String _key(Channel c) => '${c.list}:${c.streamId}';

  List<Show>? of(Channel c) {
    if (c.streamId.isEmpty || !AppPrefs.i.guide) return const [];
    final k = _key(c), now = DateTime.now().millisecondsSinceEpoch;
    final at = _asked[k];
    if (at == null || now - at > 20 * 60000) {
      _asked[k] = now;
      _queue.add(c);
      // scrolled past: the ones no longer on screen let go
      if (_queue.length > 30) _queue.removeAt(0);
      _run();
    }
    return _got[k];
  }

  /// A channel's programmes for the Guide: the guides' when they have it, else the list's own.
  List<Show> shows(Channel c) {
    final g = Guides.i.shows(c);
    if (g.isNotEmpty) return g;
    return of(c) ?? const <Show>[];
  }

  Show? now(Channel c) {
    final fromGuide = Guides.i.now(c);
    if (fromGuide != null) return fromGuide;
    for (final s in of(c) ?? const <Show>[]) {
      if (s.on) return s;
    }
    return null;
  }

  Future<void> _run() async {
    if (_busy) return;
    _busy = true;
    while (_queue.isNotEmpty) {
      final c = _queue.removeLast();
      final l = c.list < Store.i.lists.length ? Store.i.lists[c.list] : null;
      if (l == null || '${l['kind']}' != 'xtream') continue;
      final shows = <Show>[];
      try {
        final api = '${l['url']}/player_api.php?username=${Uri.encodeComponent('${l['user']}')}&password=${Uri.encodeComponent('${l['pass']}')}';
        final r = await http.get(Uri.parse('$api&action=get_short_epg&stream_id=${c.streamId}&limit=4'), headers: const {'User-Agent': liveAgent}).timeout(const Duration(seconds: 12));
        final j = jsonDecode(utf8.decode(r.bodyBytes, allowMalformed: true));
        for (final e in (j is Map ? (j['epg_listings'] ?? []) : []) as List) {
          String t = '${e['title'] ?? ''}';
          try {
            t = utf8.decode(base64.decode(t), allowMalformed: true);
          } catch (_) {}
          final st = int.tryParse('${e['start_timestamp'] ?? ''}'), en = int.tryParse('${e['stop_timestamp'] ?? ''}');
          if (t.trim().isEmpty || st == null || en == null) continue;
          shows.add(Show(t.trim(), st * 1000, en * 1000));
        }
      } catch (_) {
        // no guide for it this time; asked again in 20 minutes
      }
      _got[_key(c)] = shows;
      notifyListeners();
      await Future.delayed(const Duration(milliseconds: 120));
    }
    _busy = false;
  }
}

/// Live TV's page, while it's open: a channel tapped there plays in its preview (see [ChannelRow]).
bool Function(Channel c, List<Channel>? copies)? liveTap;
ModalRoute? liveTapRoute;

/// Plays [c] in Live TV's player; with its [copies] (FHD, HD, SD…), the resolution changes between them.
void playChannel(BuildContext context, Channel c, [List<Channel>? copies]) {
  Navigator.of(context).push(MaterialPageRoute(builder: (_) => LivePlayerPage(c, copies: copies)));
}

class LivePage extends StatefulWidget {
  const LivePage({super.key});
  @override
  State<LivePage> createState() => _LivePageState();
}

/// What a channel is about, from its group and name: the topics along the top of Live TV.
const topics = ['All topics', 'General', 'Sports', 'Movies & Series', 'Kids', 'Documentary & Science', 'News', 'Music', 'Radio', 'Lifestyle', 'Religion'];

const _topicWords = <String, List<String>>{
  'News': ['news', 'noticias', 'noticia', 'info', 'cnn', 'msnbc', 'bloomberg', 'cnbc', 'euronews', 'france 24', 'al jazeera', 'milenio', 'n+', 'foro tv', 'telediario'],
  'Sports': ['sport', 'deporte', 'espn', 'tudn', 'bein', 'dazn', 'nba', 'nfl', 'nhl', 'mlb', 'ppv', 'futbol', 'football', 'golf', 'f1', 'tsn', 'eventos', 'events', 'fanatiz', 'tyc', 'vix', 'premier', 'laliga', 'liga', 'ufc', 'wwe', 'racing', 'tennis', 'match', 'fubo'],
  'Kids': ['kids', 'kid', 'infantil', 'enfant', 'cartoon', 'nick', 'disney jr', 'disney junior', 'baby', 'junior', 'ninos', 'niños', 'boomerang', 'discovery kids', 'pbs kids', 'toon'],
  'Documentary & Science': ['docu', 'discovery', 'nat geo', 'national geographic', 'history', 'historia', 'science', 'ciencia', 'animal planet', 'smithsonian', 'investigation', 'id ', 'travel', 'viajes'],
  'Movies & Series': ['movie', 'movies', 'cine', 'cinema', 'film', 'hbo', 'cinemax', 'series', 'amc', 'starz', 'showtime', 'paramount', 'fx', 'tnt series', 'universal', 'warner', 'sony', 'golden', 'studio', 'axn', 'syfy', 'max'],
  // radio before music: a radio station's group often says music too (2026-12-23, the genres as cards)
  'Radio': ['radio', ' fm ', 'fm|', ' am '],
  'Music': ['music', 'musica', 'música', 'mtv', 'vh1', 'hits', 'concert'],
  'Religion': ['relig', 'church', 'iglesia', 'christian', 'cristian', 'catholic', 'catolic', 'islam', 'quran', 'coran', 'gospel', 'evangel', 'tbn', 'ewtn', 'bible', 'biblia', 'god tv', 'daystar'],
  'Lifestyle': ['lifestyle', 'food', 'cocina', 'cooking', 'hgtv', 'fashion', 'moda', 'tlc', 'diy', 'home &', 'garden', 'shopping', 'qvc', 'hsn'],
};

final Expando<String> _topicOf = Expando();

String topicOf(Channel c) {
  final had = _topicOf[c];
  if (had != null) return had;
  final g = ' ${c.group.toLowerCase()} ', n = ' ${c.name.toLowerCase()} ';
  var t = 'General';
  // the group says it first ("US| SPORTS"), the name after
  for (final hay in [g, n]) {
    for (final e in _topicWords.entries) {
      if (e.value.any((w) => hay.contains(w))) {
        t = e.key;
        break;
      }
    }
    if (t != 'General') break;
  }
  _topicOf[c] = t;
  return t;
}

const countryNames = {
  'US': 'United States', 'MX': 'Mexico', 'ES': 'Spain', 'UK': 'United Kingdom', 'GB': 'United Kingdom', 'CA': 'Canada', 'FR': 'France',
  'DE': 'Germany', 'IT': 'Italy', 'PT': 'Portugal', 'BR': 'Brazil', 'AR': 'Argentina', 'NL': 'Netherlands', 'BE': 'Belgium', 'CH': 'Switzerland',
  'AT': 'Austria', 'PL': 'Poland', 'GR': 'Greece', 'TR': 'Turkey', 'ARAB': 'Arabic', 'AR|': 'Arabic', 'CO': 'Colombia', 'CL': 'Chile', 'PE': 'Peru',
  'LAT': 'Latino', 'LATAM': 'Latino', 'LATI': 'Latino', 'IE': 'Ireland', 'SE': 'Sweden', 'NO': 'Norway', 'DK': 'Denmark', 'FI': 'Finland',
  'RO': 'Romania', 'AL': 'Albania', 'IN': 'India', 'PK': 'Pakistan', 'AU': 'Australia', 'NZ': 'New Zealand', 'RU': 'Russia', 'UA': 'Ukraine',
  'VE': 'Venezuela', 'EC': 'Ecuador', 'DO': 'Dominican Republic', 'PR': 'Puerto Rico', 'CR': 'Costa Rica', 'HN': 'Honduras', 'GT': 'Guatemala',
  'CRB': 'Caribbean', 'CARIB': 'Caribbean', 'ID': 'Indonesia', 'CG': 'Congo', 'CD': 'Congo (DR)', 'HU': 'Hungary', 'HR': 'Croatia', 'KU': 'Kurdistan', 'KUR': 'Kurdistan',
  'NA': 'North America', 'KO': 'Korea', 'KR': 'South Korea', 'PH': 'Philippines', 'MK': 'North Macedonia', 'EU': 'Europe', 'EX': 'Ex-Yugoslavia', 'EXYU': 'Ex-Yugoslavia',
  'RS': 'Serbia', 'BA': 'Bosnia', 'SI': 'Slovenia', 'SK': 'Slovakia', 'CZ': 'Czechia', 'BG': 'Bulgaria', 'LT': 'Lithuania', 'LV': 'Latvia', 'EE': 'Estonia',
  'IL': 'Israel', 'IR': 'Iran', 'IQ': 'Iraq', 'SA': 'Saudi Arabia', 'AE': 'Emirates', 'EG': 'Egypt', 'MA': 'Morocco', 'DZ': 'Algeria', 'TN': 'Tunisia',
  'NG': 'Nigeria', 'GH': 'Ghana', 'KE': 'Kenya', 'ZA': 'South Africa', 'AF': 'Africa', 'AFR': 'Africa', 'CN': 'China', 'JP': 'Japan', 'TH': 'Thailand',
  'VN': 'Vietnam', 'MY': 'Malaysia', 'SG': 'Singapore', 'BD': 'Bangladesh', 'LK': 'Sri Lanka', 'NP': 'Nepal', 'AM': 'Armenia', 'GE': 'Georgia', 'AZ': 'Azerbaijan',
  'KZ': 'Kazakhstan', 'CY': 'Cyprus', 'MT': 'Malta', 'IS': 'Iceland', 'LU': 'Luxembourg', 'ME': 'Montenegro', 'MD': 'Moldova', 'BY': 'Belarus',
  'SV': 'El Salvador', 'NI': 'Nicaragua', 'PA': 'Panama', 'BO': 'Bolivia', 'PY': 'Paraguay', 'UY': 'Uruguay', 'CU': 'Cuba', 'JM': 'Jamaica', 'HT': 'Haiti',
  'TT': 'Trinidad and Tobago', 'SO': 'Somalia', 'ET': 'Ethiopia', 'SN': 'Senegal', 'CM': 'Cameroon', 'CI': 'Ivory Coast', 'TW': 'Taiwan', 'HK': 'Hong Kong',
  'ASIA': 'Asia', 'INT': 'International', 'WW': 'Worldwide',
};

/// Countries given another name by the owner (Edit channels → hold a country → Rename); synced.
Map<String, String> countryRenames = {};

String countryName(String code) => code.isEmpty ? 'Other' : countryRenames[code] ?? countryNames[code] ?? code;

class _LivePageState extends State<LivePage> {
  String q = '', country = '', topic = 'All topics';
  // the preview: the channel tapped, its copies, its player
  Channel? pc;
  List<Channel> pcs = const [];
  int pat = 0;
  bool phls = false, pmuted = false, pwait = false, pfailed = false;
  Player? pv;
  VideoController? pvc;
  final psubs = <StreamSubscription>[];
  ModalRoute? _route;
  List<List<Channel>> _around = const [];

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    _route = ModalRoute.of(context);
    liveTap = _tap;
    liveTapRoute = _route;
  }

  @override
  void dispose() {
    if (liveTap == _tap) liveTap = null;
    Live.leftTab = () {};
    for (final x in psubs) {
      x.cancel();
    }
    pv?.dispose();
    super.dispose();
  }

  /// A channel tapped: it plays in the picture at the top; the same one tapped again: full screen.
  bool _tap(Channel c, List<Channel>? copies) {
    final again = pc != null && (pc == c || pcs.contains(c));
    if (again) {
      _fullLive();
      return true;
    }
    pcs = copies == null || copies.length < 2 ? [c] : copies;
    pc = c;
    pat = pcs.indexOf(c).clamp(0, pcs.length - 1);
    phls = false;
    _popen();
    return true;
  }

  void _popen() {
    final c = pcs[pat];
    if (pv == null) {
      pv = quickLive(Player(configuration: const PlayerConfiguration(bufferSize: 32 * 1024 * 1024)));
      pvc = VideoController(pv!);
      psubs.add(pv!.stream.buffering.listen((b) {
        if (mounted && b != pwait) setState(() => pwait = b);
      }));
      psubs.add(pv!.stream.error.listen((_) => _pfailed()));
    }
    Live.leftTab = () => pv?.pause();
    pv!.setVolume(pmuted ? 0 : 100);
    pv!.open(Media(Live.i.urlOf(c, hls: phls), httpHeaders: const {'User-Agent': liveAgent}));
    setState(() {
      pwait = true;
      pfailed = false;
    });
  }

  void _pfailed() {
    if (!mounted || pc == null) return;
    if (!phls && pcs[pat].url.isEmpty) {
      phls = true;
      return _popen();
    }
    if (pat + 1 < pcs.length) {
      pat++;
      phls = false;
      return _popen();
    }
    setState(() => pfailed = true);
  }

  /// Full screen: the preview lets go of the channel (a list may allow one at a time), and takes it again after.
  Future<void> _fullLive() async {
    final c = pcs[pat];
    await pv?.stop();
    if (!mounted) return;
    await Navigator.of(context).push(MaterialPageRoute(builder: (_) => LivePlayerPage(c, copies: pcs, around: _around)));
    if (mounted && pc != null) _popen();
  }

  Widget _preview() {
    final c = pc!;
    final show = Epg.i.now(c);
    return Column(children: [
      AspectRatio(
        aspectRatio: 16 / 9,
        child: Container(
          color: Colors.black,
          child: Stack(children: [
            if (pvc != null) Positioned.fill(child: GestureDetector(onTap: _fullLive, child: TurnedVideo(Video(controller: pvc!, controls: NoVideoControls)))),
            if (pwait && !pfailed)
              IgnorePointer(
                child: Center(
                  child: Column(mainAxisSize: MainAxisSize.min, children: [
                    const CircularProgressIndicator(color: Colors.white),
                    const SizedBox(height: 10),
                    Text('Loading ${pcs.length > 1 ? c.base : c.name}…', style: const TextStyle(shadows: [Shadow(blurRadius: 6)])),
                  ]),
                ),
              ),
            if (pfailed) const Center(child: Text('This channel won\'t play right now.', style: TextStyle(color: Ink2.soft))),
            Positioned(
              left: 8,
              top: 8,
              child: RoundIcon(Icons.close_rounded, () {
                pv?.stop();
                setState(() => pc = null);
              }, size: 36, tip: 'Close', dark: true),
            ),
            // as a game's preview: sound, start again, full screen
            Positioned(
              right: 10,
              bottom: 10,
              child: Row(children: [
                RoundIcon(pmuted ? Icons.volume_off_rounded : Icons.volume_up_rounded, () {
                  pmuted = !pmuted;
                  pv?.setVolume(pmuted ? 0 : 100);
                  setState(() {});
                }, size: 40, tip: pmuted ? 'Sound on' : 'Sound off', dark: true),
                const SizedBox(width: 8),
                RoundIcon(Icons.refresh_rounded, _popen, size: 40, tip: 'Start the channel again', dark: true),
                const SizedBox(width: 8),
                RoundIcon(Icons.fullscreen_rounded, _fullLive, size: 40, tip: 'Full screen', dark: true),
              ]),
            ),
          ]),
        ),
      ),
      Padding(
        padding: const EdgeInsets.fromLTRB(16, 8, 16, 6),
        child: Row(children: [
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(pcs.length > 1 ? c.base : c.name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 16)),
              Text(show?.title ?? folderLabel(c.group), maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Ink2.soft, fontSize: 13)),
            ]),
          ),
          if (pcs.length > 1)
            for (var k = 0; k < pcs.length && k < 4; k++)
              Padding(
                padding: const EdgeInsets.only(left: 6),
                child: GestureDetector(
                  onTap: () {
                    pat = k;
                    phls = false;
                    _popen();
                  },
                  child: Container(
                    padding: const EdgeInsets.symmetric(horizontal: 9, vertical: 4),
                    decoration: BoxDecoration(
                      color: k == pat ? Ink2.accent : Colors.transparent,
                      borderRadius: BorderRadius.circular(14),
                      border: Border.all(color: k == pat ? Ink2.accent : Colors.white30),
                    ),
                    child: Text(pcs[k].qual.isEmpty ? 'SD' : pcs[k].qual,
                        style: TextStyle(fontSize: 11, fontWeight: FontWeight.w700, color: k == pat ? Colors.black : Colors.white)),
                  ),
                ),
              ),
        ]),
      ),
      const Divider(height: 1, color: Colors.white12),
    ]);
  }
  List<Channel>? _for;
  Map<String, List<Channel>> byCountry = {};

  /// The channels as cards (the owner's picture, 2026-12-07) or as lines; kept.
  // set here or in Settings → Live TV, with its preview (the owner, 2026-12-13)
  bool get grid => AppPrefs.i.liveGrid;

  /// The country before Categories, to come back to.
  String _back = '';

  /// The tab at the top: 0 Countries, 1 Categories (every country), 2 Favorites.
  int seg = 0;

  /// Sorted by quality (4K, FHD, HD…) rather than the list's own order.
  bool byQuality = false;

  /// Every country, to pick from (See all).
  Future<void> _allCountries(List<String> cs) async {
    final got = await showModalBottomSheet<String>(
      context: context,
      backgroundColor: const Color(0xFF141416),
      isScrollControlled: true,
      builder: (c) => DraggableScrollableSheet(
        expand: false,
        initialChildSize: 0.7,
        builder: (c, sc) => ListView(controller: sc, children: [
          const Padding(padding: EdgeInsets.all(18), child: Text('Countries', style: TextStyle(fontSize: 20, fontWeight: FontWeight.w700))),
          ListTile(
            leading: const SizedBox(width: 30, child: Icon(Icons.public_rounded)),
            title: const Text('All countries'),
            trailing: Text(thousands(Live.i.all.length), style: const TextStyle(color: Ink2.faint)),
            selected: country == _all,
            onTap: () => Navigator.pop(c, _all),
          ),
          if (ChannelPrefs.i.recent.isNotEmpty)
            ListTile(
              leading: const SizedBox(width: 30, child: Icon(Icons.history_rounded)),
              title: const Text('Recent'),
              trailing: Text('${ChannelPrefs.i.recent.length}', style: const TextStyle(color: Ink2.faint)),
              selected: country == _recent,
              onTap: () => Navigator.pop(c, _recent),
            ),
          for (final k in cs)
            ListTile(
              leading: SizedBox(width: 30, child: _Flag(k)),
              title: Text(_name(k)),
              trailing: Text(thousands(byCountry[k]!.length), style: const TextStyle(color: Ink2.faint)),
              selected: country == k,
              onTap: () => Navigator.pop(c, k),
            ),
        ]),
      ),
    );
    if (got != null) {
      setState(() => seg = 0);
      _setCountry(got);
    }
  }

  Future<void> _setCountry(String v) async {
    setState(() {
      country = v;
      topic = 'All topics';
    });
    (await SharedPreferences.getInstance()).setString('live_country', v);
  }

  @override
  void initState() {
    super.initState();
    if (Store.i.lists.isNotEmpty) Live.i.load();
    SharedPreferences.getInstance().then((p) {
      if (mounted) {
        setState(() {
          country = p.getString('live_country') ?? '';
          seg = country == _favs ? 2 : country == _all ? 1 : 0;
        });
      }
    });
  }

  void _index() {
    if (identical(_for, Live.i.all)) return;
    _for = Live.i.all;
    byCountry = {};
    for (final g in Live.i.groups) {
      (byCountry[g.code] ??= []).addAll(g.channels);
    }
  }

  List<String> get _countries {
    final k = byCountry.keys.toList()..sort((a, b) => byCountry[b]!.length - byCountry[a]!.length);
    return ChannelPrefs.i.sortCountries(k);
  }

  List<Channel>? _mineWas, _topicsFor;
  String _topicWas = '';
  List<String> _topicsHere = const [];

  List<String> _topicsIn(List<Channel> mine) {
    if (!identical(mine, _topicsFor)) {
      final has = {for (final c in mine) topicOf(c)};
      _topicsHere = [for (final t in topics) if (t == 'All topics' || has.contains(t)) t];
      _topicsFor = mine;
    }
    return _topicsHere;
  }

  static const _all = '*', _favs = '★', _recent = '⟲';

  String _name(String c) => c == _all ? 'All channels' : c == _favs ? 'Favorites' : c == _recent ? 'Recent' : countryName(c);

  /// The channels played lately, newest first, one copy each.
  List<Channel> get _recents {
    final by = <String, Channel>{};
    for (final c in Live.i.all) {
      by.putIfAbsent(ChannelPrefs.key(c), () => c);
    }
    return [for (final k in ChannelPrefs.i.recent) if (by[k] != null) by[k]!];
  }



  @override
  Widget build(BuildContext context) {
    return SeenBuilder(
      listenable: Listenable.merge([Live.i, Store.i, AppPrefs.i]),
      builder: (context, _) {
        if (Store.i.lists.isEmpty) {
          return _Empty('No Live TV list here yet. Add one here, or sign in to your Lumen account to bring your TV\'s.', add: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const AddListPage())));
        }
        if (Live.i.all.isEmpty && !Live.i.loading && Live.i.error == null && Live.i.triedFor != Live.keyNow) Live.i.load();
        _index();
        final cs = _countries;
        final asked = Live.i.want;
        if (asked != null) {
          Live.i.want = null;
          country = asked;
          topic = 'All topics';
          seg = 0;
          SharedPreferences.getInstance().then((p) => p.setString('live_country', asked));
        }
        if (cs.isNotEmpty && country != _all && country != _favs && country != _recent && !byCountry.containsKey(country)) {
          country = ChannelPrefs.i.countryOrder.isEmpty && cs.contains('MX') ? 'MX' : cs.first;
        }
        final favs = ChannelPrefs.i.favs.isEmpty ? <Channel>[] : Live.i.all.where(ChannelPrefs.i.fav).toList();
        // Categories: every country's channels, a genre from all of them (the owner, 2026-12-23)
        final mine = seg == 1 || country == _all ? Live.i.all : country == _favs ? favs : country == _recent ? _recents : byCountry[country] ?? const <Channel>[];
        final here = [if (favs.isNotEmpty) '★ Favorites', ..._topicsIn(mine)];
        if (!here.contains(topic) || topic == '★ Favorites') topic = 'All topics';
        final list = q.length >= 2
            ? Live.i.searchable.where((c) => c.name.toLowerCase().contains(q)).take(300).toList()
            : topic == '★ Favorites'
                ? favs
                : topic == 'All topics'
                    ? mine
                    : mine.where((c) => topicOf(c) == topic).toList();
        final flat = q.length >= 2 || topic == '★ Favorites' ? copiesOf(list) : const <List<Channel>>[];
        // what's being looked at (a country, a topic, a search): the guide in the player shows these
        // (the same channels as last time: as they were)
        if (q.length >= 2 || topic == '★ Favorites') {
          _around = flat;
          _mineWas = null;
        } else if (!identical(_mineWas, mine) || _topicWas != topic) {
          _around = copiesOf(list);
          _mineWas = mine;
          _topicWas = topic;
        }
        return Scaffold(
          backgroundColor: Ink2.page,
          body: SafeArea(
            bottom: false,
            child: Column(children: [
              // a channel tapped plays here; the list scrolls under it (owner, 2026-11-30)
              if (pc != null) _preview(),
              Expanded(
                child: RefreshIndicator(
              onRefresh: () => Live.i.load(again: true),
              child: CustomScrollView(physics: const AlwaysScrollableScrollPhysics(), slivers: [
                SliverToBoxAdapter(
                  child: Padding(
                    padding: const EdgeInsets.fromLTRB(16, 12, 8, 6),
                    child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      Row(children: [
                        const Text('Channels', style: TextStyle(fontSize: 26, fontWeight: FontWeight.w700, letterSpacing: -0.4)),
                        const Spacer(),
                        Container(
                          padding: const EdgeInsets.symmetric(horizontal: 9, vertical: 4),
                          decoration: BoxDecoration(color: Ink2.accent.withValues(alpha: 0.15), borderRadius: BorderRadius.circular(10)),
                          child: Text(Live.i.loading ? 'Loading…' : '${thousands(Live.i.all.length)} channels',
                              style: TextStyle(fontSize: 12, color: Ink2.accent, fontWeight: FontWeight.w600)),
                        ),
                        const Spacer(),
                        // Live TV's own Multi: channels side by side (the owner, 2026-12-21)
                        IconButton(
                          tooltip: 'Multi',
                          icon: const Icon(Icons.grid_view_rounded, color: Colors.white70),
                          onPressed: () => Multi.i.open(live: true),
                        ),
                        IconButton(
                          tooltip: 'Edit channels',
                          icon: const Icon(Icons.tune_rounded, color: Colors.white70),
                          onPressed: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const EditChannelsPage())),
                        ),
                      ]),
                      if (Live.i.loading) ...[
                        const SizedBox(height: 8),
                        LinearProgressIndicator(minHeight: 3, color: Ink2.accent, backgroundColor: Colors.white12),
                        const SizedBox(height: 6),
                        Text('${Live.i.step} A big list can take a minute the first time.', style: const TextStyle(color: Ink2.soft, fontSize: 13)),
                      ],
                      if (Live.i.error != null) Text(Live.i.error!, style: const TextStyle(color: Colors.orangeAccent)),
                      const SizedBox(height: 8),
                      Padding(
                        padding: const EdgeInsets.only(right: 8),
                        child: TextField(
                          style: const TextStyle(fontSize: 14),
                          decoration: InputDecoration(
                            hintText: 'Search channel, country or category…',
                            hintStyle: const TextStyle(color: Colors.white38, fontSize: 14),
                            isDense: true,
                            filled: true,
                            fillColor: Colors.white.withValues(alpha: 0.04),
                            prefixIcon: const Icon(Icons.search_rounded, size: 20, color: Colors.white60),
                            enabledBorder: OutlineInputBorder(borderRadius: BorderRadius.circular(22), borderSide: const BorderSide(color: Colors.white24)),
                            focusedBorder: OutlineInputBorder(borderRadius: BorderRadius.circular(22), borderSide: BorderSide(color: Ink2.accent)),
                          ),
                          onChanged: (v) => setState(() => q = v.trim().toLowerCase()),
                        ),
                      ),
                    ]),
                  ),
                ),
                if (q.length < 2 && cs.isNotEmpty) ...[
                  // Countries, Categories, Favorites (the owner's picture, 2026-12-07)
                  SliverToBoxAdapter(
                    child: Padding(
                      padding: const EdgeInsets.fromLTRB(14, 6, 14, 4),
                      child: LiveTabs(seg, (k) {
                        setState(() => seg = k);
                        if (k == 1) {
                          if (country != _all && country != _favs && country != _recent) _back = country;
                          _setCountry(_all);
                        }
                        if (k == 2) _setCountry(_favs);
                        // back to the country he was on before Categories
                        if (k == 0 && (country == _favs || country == _all)) _setCountry(cs.contains(_back) ? _back : cs.first);
                      }),
                    ),
                  ),
                  if (seg == 0) ...[
                    SliverToBoxAdapter(
                      child: Padding(
                        padding: const EdgeInsets.fromLTRB(16, 10, 12, 6),
                        child: Row(children: [
                          const Expanded(child: Text('Select a country', style: TextStyle(fontSize: 15, fontWeight: FontWeight.w600))),
                          GestureDetector(
                            onTap: () => _allCountries(cs),
                            child: Text('See all (${cs.length})  →', style: const TextStyle(fontSize: 12.5, color: Colors.white60)),
                          ),
                        ]),
                      ),
                    ),
                    // tiles, pills in two rows, or round flags (Settings → Live TV → Look)
                    SliverToBoxAdapter(
                      child: switch (AppPrefs.i.liveCountries) {
                        'chips' => SizedBox(
                            height: 86,
                            child: SingleChildScrollView(
                              scrollDirection: Axis.horizontal,
                              padding: const EdgeInsets.symmetric(horizontal: 14),
                              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                                for (final half in [0, 1]) ...[
                                  Row(children: [
                                    for (var n = half; n < cs.length; n += 2)
                                      CountryChip(flag: flagUrl(cs[n]), name: _name(cs[n]), count: byCountry[cs[n]]!.length, on: country == cs[n], tap: () => _setCountry(cs[n])),
                                  ]),
                                  if (half == 0) const SizedBox(height: 8),
                                ],
                              ]),
                            ),
                          ),
                        'circles' => SizedBox(
                            height: 96,
                            child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 14), children: [
                              for (final k in cs) CountryCircle(flag: flagUrl(k), name: _name(k), on: country == k, tap: () => _setCountry(k)),
                            ]),
                          ),
                        _ => SizedBox(
                            height: 92,
                            child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 14), children: [
                              for (final k in cs) CountryCard(flag: flagUrl(k), name: _name(k), count: byCountry[k]!.length, on: country == k, tap: () => _setCountry(k)),
                            ]),
                          ),
                      },
                    ),
                  ],
                  // Categories: the genres as cards, each with how many channels it has (the owner, 2026-12-23)
                  if (seg == 1 && q.length < 2)
                    SliverToBoxAdapter(
                      child: GenreGrid(
                        [for (final t in here.where((t) => t != '★ Favorites' && t != 'All topics')) (t, mine.where((c) => topicOf(c) == t).length)],
                        topic,
                        (t) => setState(() => topic = topic == t ? 'All topics' : t),
                        all: mine.length,
                      ),
                    )
                  else
                    SliverToBoxAdapter(
                      child: SizedBox(
                        height: 46,
                        child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.fromLTRB(14, 8, 14, 6), children: [
                          for (final t in here.where((t) => t != '★ Favorites'))
                            topicPill(t == 'All topics' ? 'All' : t == 'General' ? 'Entertainment' : t, topicEmoji[t] ?? '', t == topic, () => setState(() => topic = t)),
                        ]),
                      ),
                    ),
                  SliverToBoxAdapter(
                    child: Padding(
                      padding: const EdgeInsets.fromLTRB(16, 8, 14, 10),
                      child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
                        Expanded(
                          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                            Row(children: [
                              Flexible(
                                child: Text(
                                    '${topic == 'All topics' ? 'ALL CHANNELS' : 'LIVE ${(topic == 'General' ? 'Entertainment' : topic).toUpperCase()}'} • ${_name(country).toUpperCase()}',
                                    maxLines: 1,
                                    overflow: TextOverflow.ellipsis,
                                    style: const TextStyle(fontSize: 13.5, fontWeight: FontWeight.w700, letterSpacing: 0.2)),
                              ),
                              if (country != _all && country != _favs && country != _recent) ...[const SizedBox(width: 6), _Flag(country, size: 11)],
                            ]),
                            Text('${thousands(list.length)} channels • ${list.where((c) => Epg.i.now(c) != null).length} live now', style: const TextStyle(fontSize: 11.5, color: Colors.white54)),
                          ]),
                        ),
                        Column(crossAxisAlignment: CrossAxisAlignment.end, children: [
                          Container(
                            padding: const EdgeInsets.all(2),
                            decoration: BoxDecoration(color: Colors.white.withValues(alpha: 0.05), borderRadius: BorderRadius.circular(10), border: Border.all(color: Colors.white12)),
                            child: Row(mainAxisSize: MainAxisSize.min, children: [
                              for (final g in [false, true])
                                GestureDetector(
                                  onTap: () async {
                                    AppPrefs.i.setLiveGrid(g);
                                  },
                                  child: Container(
                                    padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
                                    decoration: BoxDecoration(color: grid == g ? Colors.white.withValues(alpha: 0.14) : Colors.transparent, borderRadius: BorderRadius.circular(8)),
                                    child: Row(mainAxisSize: MainAxisSize.min, children: [
                                      Icon(g ? Icons.grid_view_rounded : Icons.format_list_bulleted_rounded, size: 13, color: grid == g ? Colors.white : Colors.white60),
                                      const SizedBox(width: 4),
                                      Text(g ? 'Grid' : 'List', style: TextStyle(fontSize: 11.5, fontWeight: FontWeight.w600, color: grid == g ? Colors.white : Colors.white60)),
                                    ]),
                                  ),
                                ),
                            ]),
                          ),
                          const SizedBox(height: 6),
                          GestureDetector(
                            onTap: () => setState(() => byQuality = !byQuality),
                            child: Row(mainAxisSize: MainAxisSize.min, children: [
                              Icon(Icons.swap_vert_rounded, size: 15, color: byQuality ? Ink2.accent : Colors.white60),
                              const SizedBox(width: 3),
                              Text('Quality', style: TextStyle(fontSize: 12, color: byQuality ? Ink2.accent : Colors.white60)),
                            ]),
                          ),
                        ]),
                      ]),
                    ),
                  ),
                ],
                if (Live.i.loading && Live.i.all.isEmpty)
                  SliverFillRemaining(
                    child: Center(
                      child: Column(mainAxisSize: MainAxisSize.min, children: [
                        const CircularProgressIndicator(),
                        const SizedBox(height: 14),
                        Text(Live.i.step.isEmpty ? 'Loading channels…' : Live.i.step, textAlign: TextAlign.center, style: const TextStyle(color: Ink2.soft)),
                      ]),
                    ),
                  ),
                if (q.length >= 2)
                  SliverList.builder(itemCount: flat.length, itemBuilder: (c, k) => ChannelRow(flat[k].first, copies: flat[k]))
                else
                  (() {
                    final cards = copiesOf(list);
                    if (byQuality) {
                      final at = {for (final e in cards.asMap().entries) e.value: e.key};
                      cards.sort((a, b) {
                        final r = qualityRank(a) - qualityRank(b);
                        return r != 0 ? r : at[a]! - at[b]!;
                      });
                    }
                    if (!grid) {
                      // the lines, as the owner's picture (2026-12-07)
                      return SliverList.builder(
                          itemCount: cards.length,
                          itemBuilder: (c, k) => ChannelLine(cards[k].first, cards[k], tap: () => _tap(cards[k].first, cards[k]), hold: () => channelMenu(context, cards[k].first)));
                    }
                    // the cards, two across (more on an iPad)
                    final w = MediaQuery.sizeOf(context).width;
                    return SliverPadding(
                      padding: const EdgeInsets.symmetric(horizontal: 14),
                      sliver: SliverGrid.builder(
                        gridDelegate: SliverGridDelegateWithFixedCrossAxisCount(
                            crossAxisCount: w >= 1000 ? 4 : w >= 700 ? 3 : 2, mainAxisSpacing: 10, crossAxisSpacing: 10, childAspectRatio: 0.98),
                        itemCount: cards.length,
                        itemBuilder: (c, k) => ChannelCard(cards[k].first, cards[k], tap: () => _tap(cards[k].first, cards[k]), hold: () => channelMenu(context, cards[k].first)),
                      ),
                    );
                  })(),
                const SliverToBoxAdapter(child: SizedBox(height: 30)),
              ]),
            ),
              ),
            ]),
          ),
        );
      },
    );
  }
}

class _Flag extends StatelessWidget {
  final String code;
  final double size;
  const _Flag(this.code, {this.size = 22});
  @override
  Widget build(BuildContext context) {
    final f = flagUrl(code);
    if (f.isEmpty) return Icon(Icons.public_rounded, size: size, color: Colors.white60);
    return ClipRRect(borderRadius: BorderRadius.circular(3), child: netImage(f, width: size * 1.4, height: size, fit: BoxFit.cover));
  }
}

class _Empty extends StatelessWidget {
  final String text;
  final VoidCallback? add;
  const _Empty(this.text, {this.add});
  @override
  Widget build(BuildContext context) => Scaffold(
        backgroundColor: Ink2.page,
        body: SafeArea(
          child: Padding(
            padding: const EdgeInsets.all(24),
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              const Text('Channels', style: TextStyle(fontSize: 30, fontWeight: FontWeight.w700)),
              const SizedBox(height: 12),
              Text(text, style: const TextStyle(color: Ink2.soft)),
              if (add != null) ...[const SizedBox(height: 16), FilledButton.icon(onPressed: add, icon: const Icon(Icons.add_rounded), label: const Text('Add a list'))],
            ]),
          ),
        ),
      );
}

class GroupPage extends StatefulWidget {
  final Group g;
  const GroupPage(this.g, {super.key});
  @override
  State<GroupPage> createState() => _GroupPageState();
}

class _GroupPageState extends State<GroupPage> {
  late Group g = widget.g;
  @override
  Widget build(BuildContext context) => Scaffold(
        backgroundColor: Ink2.page,
        appBar: AppBar(
          backgroundColor: Ink2.bar,
          title: PopupMenuButton<Group>(
            color: const Color(0xFF22252F),
            initialValue: g,
            onSelected: (x) => setState(() => g = x),
            itemBuilder: (c) => [for (final x in Live.i.groups) CheckedPopupMenuItem(value: x, checked: x == g, child: Text(x.name, maxLines: 1, overflow: TextOverflow.ellipsis))],
            child: Row(mainAxisSize: MainAxisSize.min, children: [
              Flexible(child: Text(g.name, maxLines: 1, overflow: TextOverflow.ellipsis)),
              const Icon(Icons.keyboard_arrow_down_rounded),
            ]),
          ),
        ),
        body: ListView.builder(key: ValueKey(g.name), itemCount: g.channels.length, itemBuilder: (c, k) => ChannelRow(g.channels[k], number: k + 1)),
      );
}

/// A channel: its number, logo and name, what's on now, and until when with a line that fills.
class ChannelRow extends StatelessWidget {
  final Channel c;
  final int? number;
  /// Its copies in other qualities (itself first), shown as one row.
  final List<Channel>? copies;
  const ChannelRow(this.c, {super.key, this.number, this.copies});
  @override
  Widget build(BuildContext context) {
    final f = flagUrl(countryOf(c.group));
    final many = copies != null && copies!.length > 1;
    return InkWell(
      onTap: () {
        // on Live TV's own page: into the preview at the top; elsewhere straight to the player
        final t = liveTap;
        if (t != null && ModalRoute.of(context) == liveTapRoute && t(c, copies)) return;
        playChannel(context, c, copies);
      },
      onLongPress: () => channelMenu(context, c),
      child: Padding(
        padding: const EdgeInsets.fromLTRB(12, 8, 16, 8),
        child: Row(children: [
          if (number != null) SizedBox(width: 34, child: Text('$number', style: const TextStyle(color: Colors.white54, fontSize: 15))),
          SizedBox(
            width: 70,
            height: 44,
            child: Stack(children: [
              Positioned.fill(
                child: Container(
                  decoration: BoxDecoration(color: const Color(0xFF181B22), borderRadius: BorderRadius.circular(8)),
                  padding: const EdgeInsets.all(5),
                  child: c.logo.isEmpty ? const Icon(Icons.tv_rounded, color: Ink2.faint) : netImage(c.logo, fit: BoxFit.contain, errorBuilder: (_, __, ___) => const Icon(Icons.tv_rounded, color: Ink2.faint)),
                ),
              ),
              if (f.isNotEmpty && number == null) Positioned(right: 0, bottom: 0, child: ClipRRect(borderRadius: BorderRadius.circular(2), child: netImage(f, width: 18, height: 12, fit: BoxFit.cover))),
            ]),
          ),
          const SizedBox(width: 12),
          Expanded(
            child: ListenableBuilder(
              listenable: Listenable.merge([Epg.i, Guides.i, ChannelPrefs.i]),
              builder: (context, _) {
                final s = Epg.i.now(c);
                final n = DateTime.now().millisecondsSinceEpoch;
                return Row(children: [
                  Expanded(
                    child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      Row(children: [
                        Flexible(child: Text(many ? c.base : c.name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w600))),
                        if (many)
                          Padding(
                            padding: const EdgeInsets.only(left: 6),
                            child: Text(copies!.map((x) => x.qual.isEmpty ? '•' : x.qual).join(' · '),
                                maxLines: 1, style: TextStyle(color: Ink2.accent, fontSize: 11, fontWeight: FontWeight.w700)),
                          ),
                        if (ChannelPrefs.i.fav(c)) Padding(padding: EdgeInsets.only(left: 6), child: Icon(Icons.star_rounded, size: 16, color: Ink2.accent)),
                      ]),
                      const SizedBox(height: 2),
                      Text(s?.title ?? (AppPrefs.i.guide && Epg.i.of(c)?.isEmpty == true ? 'No programme information' : c.group),
                          maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Colors.white54, fontSize: 13)),
                    ]),
                  ),
                  if (s != null) ...[
                    const SizedBox(width: 10),
                    SizedBox(
                      width: 78,
                      child: Column(crossAxisAlignment: CrossAxisAlignment.end, children: [
                        Text('until ${_hm(s.end).replaceAll(' ', ' ')}', style: const TextStyle(color: Colors.white70, fontSize: 12)),
                        const SizedBox(height: 6),
                        ClipRRect(
                          borderRadius: BorderRadius.circular(2),
                          child: LinearProgressIndicator(value: ((n - s.start) / (s.end - s.start)).clamp(0.0, 1.0), minHeight: 3, color: Colors.white, backgroundColor: Colors.white12),
                        ),
                      ]),
                    ),
                  ],
                ]);
              },
            ),
          ),
        ]),
      ),
    );
  }
}
