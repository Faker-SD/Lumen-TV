import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;
import 'package:shared_preferences/shared_preferences.dart';

import 'addons.dart';
import 'lists_page.dart';
import 'live_more.dart';
import 'player.dart';
import 'prefs.dart';
import 'store.dart';
import 'ui.dart';

/// A Live TV channel, from an Xtream server or an M3U list. Its address with the login is made only to play.
class Channel {
  final String name, logo, group, epgId;
  final int list;
  final String streamId, url;
  Channel(this.name, this.logo, this.group, this.epgId, this.list, this.streamId, this.url);
}

class Group {
  final String name;
  final String code;
  final List<Channel> channels = [];
  Group(this.name, this.code);
}

/// "US| SPORTS", "UK: News", "MX - Deportes": the country's code at the front, as Lumen on the TV reads it.
String countryOf(String group) {
  final m = RegExp(r'^\s*([A-Za-z]{2,4})\s*[|:\-–]').firstMatch(group);
  if (m != null) return m.group(1)!.toUpperCase();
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

List<Channel> _parseXtream(List<String> args) {
  final list = int.parse(args[0]);
  final cats = <String, String>{};
  for (final c in jsonDecode(args[1]) as List) {
    cats['${c['category_id']}'] = '${c['category_name'] ?? ''}';
  }
  final out = <Channel>[];
  for (final s in jsonDecode(args[2]) as List) {
    out.add(Channel('${s['name'] ?? ''}'.trim(), '${s['stream_icon'] ?? ''}', cats['${s['category_id']}'] ?? '', '${s['epg_channel_id'] ?? ''}', list, '${s['stream_id']}', ''));
  }
  return out;
}

List<Channel> _parseM3u(List<String> args) {
  final list = int.parse(args[0]);
  final out = <Channel>[];
  String name = '', logo = '', group = '', id = '';
  for (final raw in const LineSplitter().convert(args[1])) {
    final line = raw.trim();
    if (line.startsWith('#EXTINF')) {
      String attr(String k) => RegExp('$k="([^"]*)"').firstMatch(line)?.group(1) ?? '';
      logo = attr('tvg-logo');
      group = attr('group-title');
      id = attr('tvg-id');
      final comma = line.lastIndexOf(',');
      name = comma >= 0 ? line.substring(comma + 1).trim() : '';
    } else if (line.isNotEmpty && !line.startsWith('#')) {
      out.add(Channel(name, logo, group, id, list, '', line));
      name = logo = group = id = '';
    }
  }
  return out;
}

/// Every list's channels, read once a session (the parsing off the screen's thread), by group.
class Live extends ChangeNotifier {
  Live._();
  static final Live i = Live._();

  List<Group> groups = [];
  List<Channel> all = [];
  bool loading = false;
  String? error;
  String _for = '';

  /// The lists changed (added, taken off, a sync brought them): their channels read at once, not when Live TV opens.
  void follow() {
    Store.i.addListener(() {
      final key = Store.i.lists.map((l) => '${l['url']}${l['user']}').join('|');
      if (key != _for && !loading) load();
    });
  }

  /// What's happening, for the screens: "Reading your channels…" and from which list.
  String step = '';

  Future<void> load({bool again = false}) async {
    final key = Store.i.lists.map((l) => '${l['url']}${l['user']}').join('|');
    if (!again && key == _for && all.isNotEmpty) return;
    _for = key;
    loading = true;
    error = null;
    notifyListeners();
    final got = <Channel>[];
    for (var n = 0; n < Store.i.lists.length; n++) {
      final l = Store.i.lists[n];
      step = 'Loading channels from ${l['name'] ?? 'your list'}${Store.i.lists.length > 1 ? ' (${n + 1} of ${Store.i.lists.length})' : ''}…';
      notifyListeners();
      try {
        if ('${l['kind']}' == 'xtream') {
          final api = '${l['url']}/player_api.php?username=${Uri.encodeComponent('${l['user']}')}&password=${Uri.encodeComponent('${l['pass']}')}';
          final cats = await http.get(Uri.parse('$api&action=get_live_categories')).timeout(const Duration(seconds: 40));
          final streams = await http.get(Uri.parse('$api&action=get_live_streams')).timeout(const Duration(seconds: 90));
          got.addAll(await compute(_parseXtream, ['$n', utf8.decode(cats.bodyBytes), utf8.decode(streams.bodyBytes)]));
        } else {
          final r = await http.get(Uri.parse('${l['url']}')).timeout(const Duration(seconds: 90));
          got.addAll(await compute(_parseM3u, ['$n', utf8.decode(r.bodyBytes, allowMalformed: true)]));
        }
      } catch (_) {
        // the reason in plain words, never the error (it can quote the address with the login)
        error = 'A list didn\'t answer. Check the phone\'s connection and try again.';
      }
    }
    _raw = got;
    _sort();
    loading = false;
    notifyListeners();
  }

  List<Channel> _raw = [];

  static final _adultWords = RegExp(r'(adult|xxx|18\+|\+18|porn|for adults|adultos|erotic)', caseSensitive: false);

  /// The lists as shown: adult groups only with Adult categories on (Settings).
  void refilter() {
    _sort();
    notifyListeners();
  }

  void _sort() {
    final cp = ChannelPrefs.i;
    final got = (AppPrefs.i.adult ? _raw : _raw.where((c) => !_adultWords.hasMatch(c.group) && !_adultWords.hasMatch(c.name))).where(cp.shown).toList();
    final byName = <String, Group>{};
    for (final c in got) {
      byName.putIfAbsent(c.group, () => Group(c.group.isEmpty ? 'Other' : c.group, countryOf(c.group))).channels.add(c);
    }
    // each folder in the order the owner moved its channels to
    for (final e in byName.entries) {
      final o = cp.ordered(e.key, e.value.channels);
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
        final r = await http.get(Uri.parse('$api&action=get_short_epg&stream_id=${c.streamId}&limit=4')).timeout(const Duration(seconds: 12));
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

void playChannel(BuildContext context, Channel c) {
  final t = Preview({'id': 'live:${c.list}:${c.streamId}${c.url}', 'type': 'tv', 'name': c.name, 'poster': c.logo});
  Navigator.of(context).push(MaterialPageRoute(
      builder: (_) => PlayerPage(
            title: t,
            videoId: t.id,
            live: true,
            what: c.group,
            // the server's two endings: TS first, HLS if that one won't play
            sources: [
              Source(c.group, {'name': 'Live', 'url': Live.i.urlOf(c)}),
              if (c.url.isEmpty) Source(c.group, {'name': 'Live', 'url': Live.i.urlOf(c, hls: true)}),
            ],
          )));
}

class LivePage extends StatefulWidget {
  const LivePage({super.key});
  @override
  State<LivePage> createState() => _LivePageState();
}

/// What a channel is about, from its group and name: the topics along the top of Live TV.
const topics = ['All topics', 'General', 'News', 'Sports', 'Kids', 'Documentary & Science', 'Movies & Series', 'Music'];

const _topicWords = <String, List<String>>{
  'News': ['news', 'noticias', 'noticia', 'info', 'cnn', 'msnbc', 'bloomberg', 'cnbc', 'euronews', 'france 24', 'al jazeera', 'milenio', 'n+', 'foro tv', 'telediario'],
  'Sports': ['sport', 'deporte', 'espn', 'tudn', 'bein', 'dazn', 'nba', 'nfl', 'nhl', 'mlb', 'ppv', 'futbol', 'football', 'golf', 'f1', 'tsn', 'eventos', 'events', 'fanatiz', 'tyc', 'vix', 'premier', 'laliga', 'liga', 'ufc', 'wwe', 'racing', 'tennis', 'match', 'fubo'],
  'Kids': ['kids', 'kid', 'infantil', 'enfant', 'cartoon', 'nick', 'disney jr', 'disney junior', 'baby', 'junior', 'ninos', 'niños', 'boomerang', 'discovery kids', 'pbs kids', 'toon'],
  'Documentary & Science': ['docu', 'discovery', 'nat geo', 'national geographic', 'history', 'historia', 'science', 'ciencia', 'animal planet', 'smithsonian', 'investigation', 'id ', 'travel', 'viajes'],
  'Movies & Series': ['movie', 'movies', 'cine', 'cinema', 'film', 'hbo', 'cinemax', 'series', 'amc', 'starz', 'showtime', 'paramount', 'fx', 'tnt series', 'universal', 'warner', 'sony', 'golden', 'studio', 'axn', 'syfy', 'max'],
  'Music': ['music', 'musica', 'música', 'mtv', 'vh1', 'radio', 'hits', 'concert'],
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
};

String countryName(String code) => code.isEmpty ? 'Other' : countryNames[code] ?? code;

class _LivePageState extends State<LivePage> {
  String q = '', country = '', topic = 'All topics';
  List<Channel>? _for;
  Map<String, List<Channel>> byCountry = {};

  @override
  void initState() {
    super.initState();
    if (Store.i.lists.isNotEmpty) Live.i.load();
    SharedPreferences.getInstance().then((p) {
      if (mounted) setState(() => country = p.getString('live_country') ?? '');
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
    return k;
  }

  Future<void> _pickCountry() async {
    final got = await showModalBottomSheet<String>(
      context: context,
      backgroundColor: const Color(0xFF16181F),
      isScrollControlled: true,
      builder: (c) => DraggableScrollableSheet(
        expand: false,
        initialChildSize: 0.7,
        builder: (c, sc) => ListView(controller: sc, children: [
          const Padding(padding: EdgeInsets.all(18), child: Text('Country', style: TextStyle(fontSize: 20, fontWeight: FontWeight.w800))),
          for (final k in _countries)
            ListTile(
              leading: _Flag(k),
              title: Text(countryName(k)),
              trailing: Text('${byCountry[k]!.length}', style: const TextStyle(color: Ink2.faint)),
              selected: k == country,
              onTap: () => Navigator.pop(c, k),
            ),
        ]),
      ),
    );
    if (got == null) return;
    setState(() {
      country = got;
      topic = 'All topics';
    });
    (await SharedPreferences.getInstance()).setString('live_country', got);
  }

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: Listenable.merge([Live.i, Store.i]),
      builder: (context, _) {
        if (Store.i.lists.isEmpty) {
          return _Empty('No Live TV list here yet. Add one here, or sign in to your Lumen account to bring your TV\'s.', add: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const AddListPage())));
        }
        if (Live.i.all.isEmpty && !Live.i.loading && Live.i.error == null) Live.i.load();
        _index();
        final cs = _countries;
        if (cs.isNotEmpty && !byCountry.containsKey(country)) country = cs.contains('MX') ? 'MX' : cs.first;
        final mine = byCountry[country] ?? const <Channel>[];
        final favs = Live.i.all.where(ChannelPrefs.i.fav).toList();
        final here = [if (favs.isNotEmpty) '★ Favorites', ...topics.where((t) => t == 'All topics' || mine.any((c) => topicOf(c) == t))];
        if (!here.contains(topic)) topic = 'All topics';
        final list = q.length >= 2
            ? Live.i.all.where((c) => c.name.toLowerCase().contains(q)).take(300).toList()
            : topic == '★ Favorites'
                ? favs
                : topic == 'All topics'
                    ? mine
                    : mine.where((c) => topicOf(c) == topic).toList();
        return Scaffold(
          backgroundColor: Ink2.bg,
          body: SafeArea(
            bottom: false,
            child: RefreshIndicator(
              onRefresh: () => Live.i.load(again: true),
              child: CustomScrollView(slivers: [
                SliverToBoxAdapter(
                  child: Padding(
                    padding: const EdgeInsets.fromLTRB(20, 14, 20, 6),
                    child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      Row(children: [
                        const Expanded(child: Text('Channels', style: TextStyle(fontSize: 30, fontWeight: FontWeight.w800))),
                        Text(Live.i.loading ? 'Loading…' : '${list.length} channels', style: const TextStyle(color: Ink2.soft)),
                      ]),
                      if (Live.i.loading) ...[
                        const SizedBox(height: 8),
                        const LinearProgressIndicator(minHeight: 3, color: Color(0xFFD4FF3A), backgroundColor: Colors.white12),
                        const SizedBox(height: 6),
                        Text('${Live.i.step} A big list can take a minute the first time.', style: const TextStyle(color: Ink2.soft, fontSize: 13)),
                      ],
                      if (Live.i.error != null) Text(Live.i.error!, style: const TextStyle(color: Colors.orangeAccent)),
                      const SizedBox(height: 10),
                      TextField(
                        decoration: InputDecoration(
                            hintText: 'Search every channel', isDense: true, filled: true, prefixIcon: const Icon(Icons.search), border: OutlineInputBorder(borderRadius: BorderRadius.circular(30))),
                        onChanged: (v) => setState(() => q = v.trim().toLowerCase()),
                      ),
                    ]),
                  ),
                ),
                if (q.length < 2 && cs.isNotEmpty)
                  SliverToBoxAdapter(
                    child: SizedBox(
                      height: 48,
                      child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 6), children: [
                        // the country first, then what the channels are about
                        GestureDetector(
                          onTap: _pickCountry,
                          child: Container(
                            padding: const EdgeInsets.symmetric(horizontal: 12),
                            decoration: BoxDecoration(color: const Color(0xFF22252F), borderRadius: BorderRadius.circular(20)),
                            child: Row(children: [
                              _Flag(country, size: 18),
                              const SizedBox(width: 8),
                              Text(countryName(country), style: const TextStyle(fontWeight: FontWeight.w800)),
                              const Icon(Icons.chevron_right_rounded, size: 20),
                            ]),
                          ),
                        ),
                        Container(width: 1, margin: const EdgeInsets.symmetric(horizontal: 10, vertical: 6), color: Colors.white24),
                        for (final t in here)
                          GestureDetector(
                            onTap: () => setState(() => topic = t),
                            child: Container(
                              margin: const EdgeInsets.only(right: 6),
                              padding: const EdgeInsets.symmetric(horizontal: 14),
                              alignment: Alignment.center,
                              decoration: BoxDecoration(color: t == topic ? Colors.white : Colors.transparent, borderRadius: BorderRadius.circular(20)),
                              child: Text(t, style: TextStyle(fontWeight: FontWeight.w700, color: t == topic ? Colors.black : Colors.white60)),
                            ),
                          ),
                      ]),
                    ),
                  ),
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
                SliverList.builder(itemCount: list.length, itemBuilder: (c, k) => ChannelRow(list[k], number: q.length >= 2 ? null : k + 1)),
                const SliverToBoxAdapter(child: SizedBox(height: 30)),
              ]),
            ),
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
    return ClipRRect(borderRadius: BorderRadius.circular(3), child: Image.network(f, width: size * 1.4, height: size, fit: BoxFit.cover));
  }
}

class _Empty extends StatelessWidget {
  final String text;
  final VoidCallback? add;
  const _Empty(this.text, {this.add});
  @override
  Widget build(BuildContext context) => Scaffold(
        backgroundColor: Ink2.bg,
        body: SafeArea(
          child: Padding(
            padding: const EdgeInsets.all(24),
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              const Text('Channels', style: TextStyle(fontSize: 30, fontWeight: FontWeight.w800)),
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
        backgroundColor: Ink2.bg,
        appBar: AppBar(
          backgroundColor: Ink2.bg,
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
  const ChannelRow(this.c, {super.key, this.number});
  @override
  Widget build(BuildContext context) {
    final f = flagUrl(countryOf(c.group));
    return InkWell(
      onTap: () => playChannel(context, c),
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
                  child: c.logo.isEmpty ? const Icon(Icons.tv_rounded, color: Ink2.faint) : Image.network(c.logo, fit: BoxFit.contain, errorBuilder: (_, __, ___) => const Icon(Icons.tv_rounded, color: Ink2.faint)),
                ),
              ),
              if (f.isNotEmpty && number == null) Positioned(right: 0, bottom: 0, child: ClipRRect(borderRadius: BorderRadius.circular(2), child: Image.network(f, width: 18, height: 12, fit: BoxFit.cover))),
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
                        Flexible(child: Text(c.name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700))),
                        if (ChannelPrefs.i.fav(c)) const Padding(padding: EdgeInsets.only(left: 6), child: Icon(Icons.star_rounded, size: 16, color: Color(0xFFFFC83D))),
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
