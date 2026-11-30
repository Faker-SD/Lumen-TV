import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;

import 'addons.dart';
import 'player.dart';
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
    final byName = <String, Group>{};
    for (final c in got) {
      byName.putIfAbsent(c.group, () => Group(c.group.isEmpty ? 'Other' : c.group, countryOf(c.group))).channels.add(c);
    }
    all = got;
    groups = byName.values.toList();
    loading = false;
    notifyListeners();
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

String _hm(int ms) {
  final d = DateTime.fromMillisecondsSinceEpoch(ms);
  final h = d.hour % 12 == 0 ? 12 : d.hour % 12;
  return '$h:${'${d.minute}'.padLeft(2, '0')} ${d.hour < 12 ? 'AM' : 'PM'}';
}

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
    if (c.streamId.isEmpty) return const [];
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

class _LivePageState extends State<LivePage> {
  String q = '';

  @override
  void initState() {
    super.initState();
    if (Store.i.lists.isNotEmpty) Live.i.load();
  }

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: Listenable.merge([Live.i, Store.i]),
      builder: (context, _) {
        if (Store.i.lists.isEmpty) {
          return const _Empty('No Live TV list here yet. In Settings → Bring from your TV, scan the code your TV shows.');
        }
        if (Live.i.all.isEmpty && !Live.i.loading && Live.i.error == null) Live.i.load();
        final found = q.length < 2 ? <Channel>[] : Live.i.all.where((c) => c.name.toLowerCase().contains(q)).take(300).toList();
        return Scaffold(
          backgroundColor: Ink2.bg,
          body: SafeArea(
            child: RefreshIndicator(
              onRefresh: () => Live.i.load(again: true),
              child: CustomScrollView(slivers: [
                SliverToBoxAdapter(
                  child: Padding(
                    padding: const EdgeInsets.fromLTRB(20, 16, 20, 8),
                    child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      Text('Live TV', style: const TextStyle(fontSize: 30, fontWeight: FontWeight.w800)),
                      Text(Live.i.loading ? 'Reading your channels…' : '${Live.i.all.length} channels', style: const TextStyle(color: Ink2.soft)),
                      if (Live.i.error != null) Text(Live.i.error!, style: const TextStyle(color: Colors.orangeAccent)),
                      const SizedBox(height: 10),
                      TextField(
                        decoration: InputDecoration(hintText: 'Search channels', filled: true, prefixIcon: const Icon(Icons.search), border: OutlineInputBorder(borderRadius: BorderRadius.circular(30))),
                        onChanged: (v) => setState(() => q = v.trim().toLowerCase()),
                      ),
                    ]),
                  ),
                ),
                if (Live.i.loading && Live.i.all.isEmpty) const SliverFillRemaining(child: Center(child: CircularProgressIndicator())),
                if (q.length >= 2)
                  SliverList.builder(itemCount: found.length, itemBuilder: (c, k) => ChannelRow(found[k]))
                else
                  SliverList.builder(
                    itemCount: Live.i.groups.length,
                    itemBuilder: (c, k) {
                      final g = Live.i.groups[k];
                      final f = flagUrl(g.code);
                      return ListTile(
                        leading: f.isEmpty ? const Icon(Icons.folder_outlined) : ClipRRect(borderRadius: BorderRadius.circular(3), child: Image.network(f, width: 30, height: 20, fit: BoxFit.cover)),
                        title: Text(g.name),
                        trailing: Text('${g.channels.length}', style: const TextStyle(color: Ink2.faint)),
                        onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => GroupPage(g))),
                      );
                    },
                  ),
              ]),
            ),
          ),
        );
      },
    );
  }
}

class _Empty extends StatelessWidget {
  final String text;
  const _Empty(this.text);
  @override
  Widget build(BuildContext context) => Scaffold(
        backgroundColor: Ink2.bg,
        body: SafeArea(
          child: Padding(
            padding: const EdgeInsets.all(24),
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              const Text('Live TV', style: TextStyle(fontSize: 30, fontWeight: FontWeight.w800)),
              const SizedBox(height: 12),
              Text(text, style: const TextStyle(color: Ink2.soft)),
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
          // the other groups from here, as a list at the top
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
        body: ListView.builder(key: ValueKey(g.name), itemCount: g.channels.length, itemBuilder: (c, k) => ChannelRow(g.channels[k])),
      );
}

class ChannelRow extends StatelessWidget {
  final Channel c;
  const ChannelRow(this.c, {super.key});
  @override
  Widget build(BuildContext context) {
    final f = flagUrl(countryOf(c.group));
    return ListTile(
      leading: SizedBox(
        width: 56,
        height: 40,
        child: Stack(children: [
          Positioned.fill(
            child: Container(
              decoration: BoxDecoration(color: Ink2.card, borderRadius: BorderRadius.circular(8)),
              padding: const EdgeInsets.all(4),
              child: c.logo.isEmpty ? const Icon(Icons.tv_rounded, color: Ink2.faint) : Image.network(c.logo, fit: BoxFit.contain, errorBuilder: (_, __, ___) => const Icon(Icons.tv_rounded, color: Ink2.faint)),
            ),
          ),
          if (f.isNotEmpty) Positioned(right: 0, bottom: 0, child: ClipRRect(borderRadius: BorderRadius.circular(2), child: Image.network(f, width: 18, height: 12, fit: BoxFit.cover))),
        ]),
      ),
      title: Text(c.name, maxLines: 1, overflow: TextOverflow.ellipsis),
      subtitle: ListenableBuilder(
        listenable: Epg.i,
        builder: (context, _) {
          final s = Epg.i.now(c);
          if (s == null) {
            final none = Epg.i.of(c)?.isEmpty == true;
            return Text(none ? 'No programme information' : c.group, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Ink2.faint, fontSize: 12));
          }
          final n = DateTime.now().millisecondsSinceEpoch;
          return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text(s.title, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Colors.white70, fontSize: 13)),
            const SizedBox(height: 3),
            Row(children: [
              Text('${_hm(s.start)} – ${_hm(s.end)}', style: const TextStyle(color: Ink2.faint, fontSize: 11)),
              const SizedBox(width: 8),
              Expanded(
                child: ClipRRect(
                  borderRadius: BorderRadius.circular(2),
                  child: LinearProgressIndicator(value: ((n - s.start) / (s.end - s.start)).clamp(0.0, 1.0), minHeight: 3, color: Ink2.accent, backgroundColor: Colors.white12),
                ),
              ),
            ]),
          ]);
        },
      ),
      onTap: () => playChannel(context, c),
    );
  }
}
