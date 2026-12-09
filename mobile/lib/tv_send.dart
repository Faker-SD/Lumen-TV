import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:flutter/material.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:http/http.dart' as http;
import 'package:lumen_cast/lumen_cast.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'ui.dart';

/// One thing to play on the TV: its link, the headers it needs, and how to name it there.
typedef TvItem = ({String url, Map<String, String> headers, String label, String name});

/// A Lumen TV on this Wi-Fi.
typedef TvFound = ({String ip, String name});

/// Sends what the phone or iPad plays to Lumen on the TV (the owner, 2026-12-08: "share screen" to the TV). The TV
/// is found on the Wi-Fi by asking each address on it, as iOS allows without a special permission; the first time
/// the TV shows a code to type in, and its key is kept in the Keychain. The TV plays it itself, in its own player.
/// The links hold the person's logins: they go only to his own TV, and are never logged or kept.
class TvSend {
  TvSend._();
  static final TvSend i = TvSend._();
  static const port = 49494;
  static const _keys = FlutterSecureStorage();

  /// The TVs last seen, so the list starts with them while the Wi-Fi is asked again.
  Future<List<TvFound>> remembered() async {
    final l = (await SharedPreferences.getInstance()).getStringList('tv_send_seen') ?? const [];
    return [
      for (final x in l)
        if (x.contains('|')) (ip: x.substring(0, x.indexOf('|')), name: x.substring(x.indexOf('|') + 1)),
    ];
  }

  Future<void> _remember(TvFound t) async {
    final p = await SharedPreferences.getInstance();
    final l = (p.getStringList('tv_send_seen') ?? const []).where((x) => !x.startsWith('${t.ip}|')).toList();
    await p.setStringList('tv_send_seen', ['${t.ip}|${t.name}', ...l].take(6).toList());
  }

  /// Whether a Lumen TV answers at [ip], and its name.
  Future<TvFound?> hello(String ip, {Duration wait = const Duration(milliseconds: 900)}) async {
    try {
      final r = await http.get(Uri.parse('http://$ip:$port/lumen/hello')).timeout(wait);
      if (r.statusCode != 200) return null;
      final j = jsonDecode(r.body);
      if (j is! Map || j['lumen'] == null) return null;
      return (ip: ip, name: '${j['name'] ?? 'Lumen TV'}');
    } catch (_) {
      return null;
    }
  }

  /// Every Lumen TV on the phone's Wi-Fi, [heard] told of each as it answers.
  Future<void> find(void Function(TvFound) heard) async {
    final bases = <String>{};
    try {
      for (final n in await NetworkInterface.list(type: InternetAddressType.IPv4)) {
        for (final a in n.addresses) {
          final p = a.address.split('.');
          if (p.length == 4 && !a.isLoopback && !a.address.startsWith('169.254')) bases.add('${p[0]}.${p[1]}.${p[2]}');
        }
      }
    } catch (_) {}
    final all = [for (final b in bases) for (var k = 1; k < 255; k++) '$b.$k'];
    var next = 0;
    Future<void> worker() async {
      while (next < all.length) {
        final ip = all[next++];
        final t = await hello(ip, wait: const Duration(milliseconds: 700));
        if (t != null) {
          await _remember(t);
          heard(t);
        }
      }
    }

    await Future.wait(List.generate(48, (_) => worker()));
  }

  Future<String?> keyFor(String ip) => _keys.read(key: 'tv_send_key_$ip');

  /// Asks the TV to show its code.
  Future<bool> askCode(String ip) async {
    try {
      final r = await http.post(Uri.parse('http://$ip:$port/lumen/pair')).timeout(const Duration(seconds: 5));
      return r.statusCode == 200;
    } catch (_) {
      return false;
    }
  }

  /// The code typed in: the TV's key, kept; false when the code was wrong or late.
  Future<bool> pair(String ip, String code) async {
    try {
      final r = await http
          .post(Uri.parse('http://$ip:$port/lumen/pair/done'), headers: {'Content-Type': 'application/json'}, body: jsonEncode({'code': code.trim()}))
          .timeout(const Duration(seconds: 6));
      if (r.statusCode != 200) return false;
      final k = '${(jsonDecode(r.body) as Map)['key'] ?? ''}';
      if (k.isEmpty) return false;
      await _keys.write(key: 'tv_send_key_$ip', value: k);
      return true;
    } catch (_) {
      return false;
    }
  }

  /// Plays [items] on the TV: 'ok', 'key' (it wants pairing again) or 'off' (no answer).
  Future<String> play(String ip, String key, {required String title, required List<TvItem> items, bool live = true, bool multi = false}) async {
    try {
      final r = await http
          .post(Uri.parse('http://$ip:$port/lumen/play'),
              headers: {'Content-Type': 'application/json', 'X-Lumen-Key': key},
              body: jsonEncode({
                'title': title,
                'live': live,
                'multi': multi,
                'items': [for (final x in items) {'url': x.url, 'headers': x.headers, 'label': x.label, 'name': x.name}],
              }))
          .timeout(const Duration(seconds: 8));
      if (r.statusCode == 200) return 'ok';
      if (r.statusCode == 401) return 'key';
      return 'off';
    } catch (_) {
      return 'off';
    }
  }
}

/// The TV key's sheet: the Lumen TVs on the Wi-Fi; one tapped gets [items] (pairing first, once). True when it
/// plays there, so the phone's own player can stop.
/// Besides Lumen TVs, the sheet offers AirPlay and the Chromecasts on the Wi-Fi (the owner, 2026-12-08): those
/// play one link, [airUrl] when given (a channel's HLS ending, which both take), else the first item's.
Future<bool> sendToTv(BuildContext context, {required String title, required List<TvItem> items, bool live = true, bool multi = false, String? airUrl}) async {
  final usable = [for (final x in items) if (x.url.startsWith('http')) x];
  if (usable.isEmpty) {
    ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('This one plays from the phone itself, so it can\'t go to the TV.')));
    return false;
  }
  final tvs = ValueNotifier<List<TvFound>>([]);
  final casts = ValueNotifier<List<({String id, String name})>>([]);
  final looking = ValueNotifier<bool>(true);
  var open = true;
  void add(TvFound t) {
    if (!open) return;
    tvs.value = [for (final x in tvs.value) if (x.ip != t.ip) x, t];
  }

  // the TVs seen before, checked at once; then the whole Wi-Fi
  unawaited(() async {
    for (final t in await TvSend.i.remembered()) {
      final ok = await TvSend.i.hello(t.ip);
      if (ok != null) add(ok);
    }
    await Future.wait([
      TvSend.i.find(add),
      () async {
        final l = await LumenCast.find(wait: 4);
        if (open) casts.value = l;
      }(),
    ]);
    if (open) looking.value = false;
  }());
  final got = await showModalBottomSheet<({TvFound? tv, String? cast, String castName, bool air})>(
    context: context,
    backgroundColor: const Color(0xFF141416),
    useSafeArea: true,
    builder: (c) => ListenableBuilder(
      listenable: Listenable.merge([tvs, casts, looking]),
      builder: (c, _) => Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.stretch, children: [
        ListTile(
          title: const Text('Play on the TV', style: TextStyle(fontWeight: FontWeight.w800)),
          subtitle: Text(looking.value ? 'Finding Lumen on your TVs on this Wi-Fi…' : (tvs.value.isEmpty ? '' : 'The TV plays it itself.'), style: const TextStyle(color: Ink2.soft)),
          trailing: looking.value ? const SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2.2, color: Ink2.accent)) : null,
        ),
        for (final t in tvs.value)
          ListTile(
            leading: const Icon(Icons.tv_rounded, color: Ink2.accent),
            title: Text(t.name, maxLines: 1, overflow: TextOverflow.ellipsis),
            trailing: const Icon(Icons.chevron_right_rounded),
            subtitle: const Text('Lumen', style: TextStyle(color: Ink2.soft)),
            onTap: () => Navigator.pop(c, (tv: t, cast: null, castName: '', air: false)),
          ),
        for (final t in casts.value)
          ListTile(
            leading: const Icon(Icons.cast_rounded, color: Colors.white),
            title: Text(t.name, maxLines: 1, overflow: TextOverflow.ellipsis),
            subtitle: const Text('Chromecast', style: TextStyle(color: Ink2.soft)),
            trailing: const Icon(Icons.chevron_right_rounded),
            onTap: () => Navigator.pop(c, (tv: null, cast: t.id, castName: t.name, air: false)),
          ),
        if (Platform.isIOS && !multi)
          ListTile(
            leading: const Icon(Icons.airplay_rounded, color: Colors.white),
            title: const Text('AirPlay'),
            subtitle: const Text('Apple TV or a TV with AirPlay', style: TextStyle(color: Ink2.soft)),
            trailing: const Icon(Icons.chevron_right_rounded),
            onTap: () => Navigator.pop(c, (tv: null, cast: null, castName: '', air: true)),
          ),
        if (!looking.value && tvs.value.isEmpty && casts.value.isEmpty)
          const Padding(
            padding: EdgeInsets.fromLTRB(20, 6, 20, 10),
            child: Text(
              'No Lumen TV answered. Open Lumen on the TV, check that "Play from phones & PCs" is on in its Settings, and that the phone is on the same Wi-Fi.',
              style: TextStyle(color: Ink2.soft),
            ),
          ),
        const Padding(
          padding: EdgeInsets.fromLTRB(20, 4, 20, 16),
          child: Text('Lumen on the TV plays everything, Multi too. AirPlay and Chromecast play one link, in their own player.',
              style: TextStyle(color: Ink2.faint, fontSize: 12.5)),
        ),
      ]),
    ),
  ).whenComplete(() => open = false);
  if (got == null || !context.mounted) return false;
  final m = ScaffoldMessenger.of(context);
  final one = airUrl ?? usable.first.url;
  if (got.air) {
    final ok = await LumenCast.airplay(one, headers: airUrl != null ? const {} : usable.first.headers);
    if (!ok) m.showSnackBar(const SnackBar(content: Text('AirPlay couldn\'t open this one.')));
    return ok;
  }
  if (got.cast != null) {
    final ok = await LumenCast.play(got.cast!, one, title: title, live: live, type: _typeOf(one, live));
    m.showSnackBar(SnackBar(content: Text(ok ? 'Playing on ${got.castName}.' : '${got.castName} didn\'t take it.')));
    return ok;
  }
  final pick = got.tv!;
  var key = await TvSend.i.keyFor(pick.ip);
  for (var round = 0; round < 2; round++) {
    if (key == null) {
      if (!context.mounted) return false;
      key = await _pairSheet(context, pick);
      if (key == null) return false;
    }
    final r = await TvSend.i.play(pick.ip, key, title: title, items: usable, live: live, multi: multi);
    if (r == 'ok') {
      m.showSnackBar(SnackBar(content: Text('Playing on ${pick.name}.')));
      return true;
    }
    if (r == 'key') {
      key = null;
      continue;
    }
    m.showSnackBar(SnackBar(content: Text('${pick.name} didn\'t answer. Check that Lumen is open on it.')));
    return false;
  }
  return false;
}

/// The TV shows a code; the owner types it here once. The TV's key, or null.
Future<String?> _pairSheet(BuildContext context, TvFound tv) async {
  if (!await TvSend.i.askCode(tv.ip)) {
    if (context.mounted) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text('${tv.name} didn\'t answer.')));
    return null;
  }
  if (!context.mounted) return null;
  final text = TextEditingController();
  var wrong = false;
  final ok = await showDialog<bool>(
    context: context,
    builder: (c) => StatefulBuilder(
      builder: (c, set) => AlertDialog(
        backgroundColor: const Color(0xFF1B1C22),
        title: Text('The code on ${tv.name}'),
        content: Column(mainAxisSize: MainAxisSize.min, children: [
          const Text('Your TV shows four numbers now. Type them here; it\'s asked only once.', style: TextStyle(color: Ink2.soft)),
          const SizedBox(height: 12),
          TextField(
            controller: text,
            autofocus: true,
            keyboardType: TextInputType.number,
            maxLength: 4,
            textAlign: TextAlign.center,
            style: const TextStyle(fontSize: 28, letterSpacing: 10, fontWeight: FontWeight.w800),
            decoration: InputDecoration(counterText: '', errorText: wrong ? 'That isn\'t the code on the TV.' : null),
          ),
        ]),
        actions: [
          TextButton(onPressed: () => Navigator.pop(c, false), child: const Text('Cancel')),
          FilledButton(
            onPressed: () async {
              if (await TvSend.i.pair(tv.ip, text.text)) {
                if (c.mounted) Navigator.pop(c, true);
              } else {
                set(() => wrong = true);
              }
            },
            child: const Text('Done'),
          ),
        ],
      ),
    ),
  );
  return ok == true ? TvSend.i.keyFor(tv.ip) : null;
}

/// What a link is, for Chromecast's player: by its ending, else HLS for something live.
String _typeOf(String url, bool live) {
  final u = url.toLowerCase().split('?').first;
  if (u.endsWith('.m3u8')) return 'application/x-mpegURL';
  if (u.endsWith('.mp4') || u.endsWith('.m4v')) return 'video/mp4';
  if (u.endsWith('.mkv')) return 'video/x-matroska';
  if (u.endsWith('.webm')) return 'video/webm';
  if (u.endsWith('.ts')) return 'video/mp2t';
  return live ? 'application/x-mpegURL' : 'video/mp4';
}
