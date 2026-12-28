import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:http/http.dart' as http;
import 'package:lumen_cast/lumen_cast.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'addons.dart' show firstOr;
import 'cast_remote.dart';
import 'ui.dart';

/// One thing to play on the TV: its link, the headers it needs, and how to name it there.
/// [type] and [id]: the add-on's title or game it's from, so the TV asks its own add-ons for a link of its own.
typedef TvItem = ({String url, Map<String, String> headers, String label, String name, String type, String id});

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
  Future<void> find(void Function(TvFound) heard, {Duration wait = const Duration(milliseconds: 900)}) async {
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
        final t = await hello(ip, wait: wait);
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
  Future<String> play(String ip, String key, {required String title, required List<TvItem> items, bool live = true, bool multi = false, int startMs = 0}) async {
    try {
      final r = await http
          .post(Uri.parse('http://$ip:$port/lumen/play'),
              headers: {'Content-Type': 'application/json', 'X-Lumen-Key': key},
              body: jsonEncode({
                'title': title,
                'live': live,
                'multi': multi,
                'startMs': startMs,
                'items': [for (final x in items) {'url': x.url, 'headers': x.headers, 'label': x.label, 'name': x.name, if (x.id.isNotEmpty) 'type': x.type, if (x.id.isNotEmpty) 'id': x.id}],
              }))
          .timeout(const Duration(seconds: 25));
      if (r.statusCode == 200) return 'ok';
      if (r.statusCode == 401) return 'key';
      return 'off';
    } catch (_) {
      return 'off';
    }
  }
}

/// The phone's Alexa (Settings → Lights) on Lumen on the TV, so its token is pasted once (the owner, 2026-12-28). The TV
/// chosen, its code typed the first time; the token goes over the home's own Wi-Fi, to that TV only.
Future<void> sendAlexaToTv(BuildContext context, Map<String, String> what) async {
  final found = ValueNotifier<List<TvFound>>([]), looking = ValueNotifier(true);
  var open = true;
  void add(TvFound? t) {
    if (open && t != null && !found.value.any((x) => x.ip == t.ip)) found.value = [...found.value, t];
  }

  unawaited(() async {
    await Future.wait([for (final t in await TvSend.i.remembered()) TvSend.i.hello(t.ip, wait: const Duration(milliseconds: 1500)).then(add)]);
    await TvSend.i.find(add);
    if (open) looking.value = false;
  }());
  final tv = await showModalBottomSheet<TvFound>(
    context: context,
    backgroundColor: const Color(0xFF141416),
    builder: (c) => SafeArea(
      child: ListenableBuilder(
        listenable: Listenable.merge([found, looking]),
        builder: (c, _) => ListView(shrinkWrap: true, children: [
          const Padding(padding: EdgeInsets.all(16), child: Text('Which TV?', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w700))),
          for (final t in found.value) ListTile(leading: Icon(Icons.tv_rounded, color: Ink2.accent), title: Text(t.name), onTap: () => Navigator.pop(c, t)),
          if (looking.value)
            const Padding(padding: EdgeInsets.all(16), child: Text('Finding the TVs on this Wi-Fi…', style: TextStyle(color: Ink2.soft)))
          else if (found.value.isEmpty)
            const Padding(
              padding: EdgeInsets.all(16),
              child: Text('No TV answered. Open Lumen on the TV, check that "Play from phones & PCs" is on in its Settings, and that the phone is on the same Wi-Fi.', style: TextStyle(color: Ink2.soft)),
            ),
        ]),
      ),
    ),
  );
  open = false;
  if (tv == null || !context.mounted) return;
  final m = ScaffoldMessenger.of(context);
  var key = await TvSend.i.keyFor(tv.ip);
  for (var round = 0; round < 2; round++) {
    if (key == null) {
      if (!context.mounted) return;
      key = await _pairSheet(context, tv);
      if (key == null) return;
    }
    var code = 0;
    try {
      code = (await http
              .post(Uri.parse('http://${tv.ip}:${TvSend.port}/lumen/alexa'), headers: {'Content-Type': 'application/json', 'X-Lumen-Key': key}, body: jsonEncode(what))
              .timeout(const Duration(seconds: 25)))
          .statusCode;
    } catch (_) {
      // said below
    }
    if (code == 401) {
      key = null;
      continue;
    }
    m.showSnackBar(SnackBar(
        content: Text(switch (code) {
      200 => 'Alexa connected on ${tv.name}.',
      404 => 'Update Lumen on ${tv.name} first.',
      502 => '${tv.name} couldn\'t reach Voice Monkey. Try again in a moment.',
      _ => '${tv.name} didn\'t answer. Check that Lumen is open on it.',
    })));
    return;
  }
}

/// The TV key's sheet: the Lumen TVs on the Wi-Fi; one tapped gets [items] (pairing first, once). True when it
/// plays there, so the phone's own player can stop.
/// Besides Lumen TVs, the sheet offers AirPlay and the Chromecasts on the Wi-Fi (the owner, 2026-12-08): those
/// play one link, [airUrl] when given (a channel's HLS ending, which both take), else the first item's.
/// [startMs]: where the phone was, so the TV starts there. [castSubs]: the add-ons' subtitles a Chromecast can be
/// given, and which is on (-1 none).
Future<bool> sendToTv(BuildContext context,
    {required String title,
    required List<TvItem> items,
    bool live = true,
    bool multi = false,
    String? airUrl,
    int startMs = 0,
    (List<CastSub>, int) Function()? castSubs}) async {
  final usable = [for (final x in items) if (x.url.startsWith('http')) x];
  if (usable.isEmpty) {
    ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('This one plays from the phone itself, so it can\'t go to the TV.')));
    return false;
  }
  final tvs = ValueNotifier<List<TvFound>>([]);
  final casts = ValueNotifier<List<({String id, String name, String ip})>>([]);
  final looking = ValueNotifier<bool>(true);
  var open = true;
  void add(TvFound t) {
    if (!open) return;
    tvs.value = [for (final x in tvs.value) if (x.ip != t.ip) x, t];
  }

  // the TVs seen before, checked at once; then the whole Wi-Fi; again with the refresh key (the owner, 2026-12-08)
  var round = 0;
  Future<void> look() async {
    final me = ++round;
    looking.value = true;
    for (final t in await TvSend.i.remembered()) {
      final ok = await TvSend.i.hello(t.ip, wait: const Duration(milliseconds: 1500));
      if (ok != null) add(ok);
    }
    // a Google TV or an Onn with Lumen on it is a Chromecast too: Lumen asked for at its address as well (the
    // owner, 2026-12-08: his second Lumen TV wasn't found)
    Future<void> castLook() async {
      for (final w in const [1.5, 3.0, 5.0]) {
        final l = await LumenCast.find(wait: w);
        if (!open || me != round) return;
        if (l.length >= casts.value.length) casts.value = l;
        await Future.wait([
          for (final c in l)
            if (c.ip.isNotEmpty && !tvs.value.any((t) => t.ip == c.ip))
              TvSend.i.hello(c.ip, wait: const Duration(milliseconds: 2500)).then((t) {
                if (t != null) add(t);
              }),
        ]);
      }
    }

    await Future.wait([
      () async {
        await TvSend.i.find(add);
        if (open && tvs.value.length < 2) await TvSend.i.find(add, wait: const Duration(milliseconds: 1800));
      }(),
      castLook(),
    ]);
    if (open && me == round) looking.value = false;
  }

  unawaited(look());
  // in the middle of the screen, the list scrolling inside it (the owner, 2026-12-08: a sheet at the bottom hid
  // the TVs found after the first ones, sideways)
  final got = await showDialog<({TvFound? tv, String? cast, String castName, bool air})>(
    context: context,
    barrierColor: const Color(0xB3000000),
    builder: (c) {
      Widget row(IconData icon, String name, String kind, Color tint, VoidCallback tap) => Padding(
            padding: const EdgeInsets.only(bottom: 8),
            child: Material(
              color: Colors.white.withValues(alpha: 0.05),
              borderRadius: BorderRadius.circular(16),
              child: InkWell(
                borderRadius: BorderRadius.circular(16),
                onTap: tap,
                child: Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
                  child: Row(children: [
                    Container(
                      width: 42,
                      height: 42,
                      decoration: BoxDecoration(color: tint.withValues(alpha: 0.16), borderRadius: BorderRadius.circular(12)),
                      child: Icon(icon, color: tint, size: 22),
                    ),
                    const SizedBox(width: 14),
                    Expanded(
                      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                        Text(name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w600)),
                        const SizedBox(height: 2),
                        Text(kind, style: const TextStyle(color: Ink2.soft, fontSize: 12.5)),
                      ]),
                    ),
                    const Icon(Icons.chevron_right_rounded, color: Ink2.faint),
                  ]),
                ),
              ),
            ),
          );
      return Dialog(
        backgroundColor: const Color(0xFF17181D),
        insetPadding: const EdgeInsets.symmetric(horizontal: 24, vertical: 20),
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(26)),
        child: ConstrainedBox(
          constraints: BoxConstraints(maxWidth: 460, maxHeight: MediaQuery.sizeOf(c).height * 0.86),
          child: ListenableBuilder(
            listenable: Listenable.merge([tvs, casts, looking]),
            builder: (c, _) => Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.stretch, children: [
              Padding(
                padding: const EdgeInsets.fromLTRB(20, 18, 12, 8),
                child: Row(children: [
                  Icon(Icons.cast_rounded, color: Ink2.accent),
                  const SizedBox(width: 10),
                  const Expanded(child: Text('Play on the TV', style: TextStyle(fontSize: 19, fontWeight: FontWeight.w700))),
                  // looking: its wheel; done: a key to look again
                  if (looking.value)
                    Padding(padding: EdgeInsets.all(12), child: SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2.2, color: Ink2.accent)))
                  else
                    IconButton(tooltip: 'Look again', onPressed: () => unawaited(look()), icon: Icon(Icons.refresh_rounded, color: Ink2.accent)),
                  IconButton(onPressed: () => Navigator.pop(c), icon: const Icon(Icons.close_rounded, color: Ink2.soft)),
                ]),
              ),
              Flexible(
                child: ListView(shrinkWrap: true, padding: const EdgeInsets.fromLTRB(16, 4, 16, 8), children: [
                  for (final t in tvs.value)
                    row(Icons.tv_rounded, t.name, 'Lumen · plays everything, Multi too', Ink2.accent, () => Navigator.pop(c, (tv: t, cast: null, castName: '', air: false))),
                  for (final t in casts.value)
                    row(Icons.cast_rounded, t.name, 'Chromecast', const Color(0xFF6EA8FF), () => Navigator.pop(c, (tv: null, cast: t.id, castName: t.name, air: false))),
                  if (Platform.isIOS && !multi)
                    row(Icons.airplay_rounded, 'AirPlay', 'Apple TV or a TV with AirPlay', Colors.white, () => Navigator.pop(c, (tv: null, cast: null, castName: '', air: true))),
                  if (looking.value)
                    const Padding(
                      padding: EdgeInsets.fromLTRB(6, 6, 6, 4),
                      child: Text('Finding the TVs on this Wi-Fi…', style: TextStyle(color: Ink2.soft)),
                    ),
                  if (!looking.value && (tvs.value.isNotEmpty || casts.value.isNotEmpty))
                    const Padding(
                      padding: EdgeInsets.fromLTRB(6, 6, 6, 4),
                      child: Text(
                        'A TV with Lumen missing? It shows up when Lumen on it is 4.09 or newer, with "Play from phones & PCs" on in its Settings. Then tap ↻.',
                        style: TextStyle(color: Ink2.soft, fontSize: 12.5),
                      ),
                    ),
                  if (!looking.value && tvs.value.isEmpty && casts.value.isEmpty)
                    const Padding(
                      padding: EdgeInsets.fromLTRB(6, 6, 6, 4),
                      child: Text(
                        'No TV answered. For Lumen on the TV: open it, check that "Play from phones & PCs" is on in its Settings, and that the phone is on the same Wi-Fi.',
                        style: TextStyle(color: Ink2.soft),
                      ),
                    ),
                ]),
              ),
              const Padding(
                padding: EdgeInsets.fromLTRB(22, 2, 22, 18),
                child: Text('AirPlay and Chromecast play one link in their own player; Lumen on the TV plays it in Lumen.',
                    style: TextStyle(color: Ink2.faint, fontSize: 12)),
              ),
            ]),
          ),
        ),
      );
    },
  ).whenComplete(() => open = false);
  if (got == null || !context.mounted) return false;
  final m = ScaffoldMessenger.of(context);
  var one = airUrl ?? usable.first.url;
  if (got.air) {
    // AirPlay's TV plays MP4 and HLS only: a film in MKV sat black there (the owner, 2026-12-13). The first source
    // in a kind it plays is sent; with none, it's told, not tried
    var pick = usable.first;
    if (airUrl == null) {
      final fits = firstOr(usable, (x) => _airKind(x) == 1 && !x.headers.keys.any((k) => k.toLowerCase() != 'user-agent')) ??
          firstOr(usable, (x) => _airKind(x) == 0 && !x.headers.keys.any((k) => k.toLowerCase() != 'user-agent'));
      if (fits == null && usable.every((x) => _airKind(x) == -1)) {
        await _airCant(context, mkv: true);
        return false;
      }
      if (fits != null) {
        pick = fits;
        one = fits.url;
      }
    }
    // back from iOS's player: the player page sideways again, so leaving it later turns the app upright as usual
    LumenCast.onClosed = () => SystemChrome.setPreferredOrientations(DeviceOrientation.values)
        .then((_) => SystemChrome.setPreferredOrientations([DeviceOrientation.landscapeLeft, DeviceOrientation.landscapeRight]));
    // AirPlay gives the TV the link alone: one that needs more sent with it (a Referer, a key) never starts there,
    // and the TV sat loading (the owner, 2026-12-13); told, not tried
    final heads = airUrl != null ? const <String, String>{} : pick.headers;
    if (heads.keys.any((k) => k.toLowerCase() != 'user-agent')) {
      await _airCant(context);
      return false;
    }
    final ok = await LumenCast.airplay(one, headers: heads);
    if (!ok) m.showSnackBar(const SnackBar(content: Text('AirPlay couldn\'t open this one.')));
    return ok;
  }
  if (got.cast != null) {
    // Google's player on a Chromecast opens only secure (https) links: an http one is told, not tried
    if (!one.startsWith('https://')) {
      await _castCant(context, got.castName);
      return false;
    }
    m.showSnackBar(SnackBar(content: Text('Sending to ${got.castName}…'), duration: const Duration(seconds: 30)));
    final (opts, wantOn) = castSubs?.call() ?? (const <CastSub>[], -1);
    // the one on the phone given with it; the others chosen on the remote (one at a time, as a Chromecast takes)
    var on = -1;
    final subs = <Map<String, String>>[];
    if (wantOn >= 0 && wantOn < opts.length) {
      final v = await vttData(opts[wantOn].url);
      if (v != null) {
        subs.add({'vtt': v, 'lang': '', 'name': opts[wantOn].label});
        on = wantOn;
      }
    }
    final type = _typeOf(one, live);
    final ok = await LumenCast.play(got.cast!, one, title: title, live: live, type: type, start: live ? 0 : startMs / 1000, subs: subs, subOn: subs.isEmpty ? -1 : 0);
    m.hideCurrentSnackBar();
    if (ok) {
      // the phone as its remote, kept while it plays (the owner, 2026-12-08)
      CastNow.i.start((device: got.cast!, tv: got.castName, title: title, url: one, type: type, live: live, subs: opts), on);
      CastNow.i.open();
    } else if (context.mounted) {
      await _castCant(context, got.castName, tried: true);
    }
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
    m.showSnackBar(SnackBar(content: Text('Sending to ${pick.name}…'), duration: const Duration(seconds: 25)));
    final r = await TvSend.i.play(pick.ip, key, title: title, items: usable, live: live, multi: multi, startMs: live ? 0 : startMs);
    m.hideCurrentSnackBar();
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
            style: const TextStyle(fontSize: 28, letterSpacing: 10, fontWeight: FontWeight.w700),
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

/// Why a Chromecast won't play this one, and what will: Lumen on that TV, which plays every link.
/// Whether AirPlay's TV plays a source, by what its link and name say: 1 surely (MP4, HLS), -1 surely not (MKV,
/// AVI…), 0 can't tell.
int _airKind(TvItem x) {
  final t = '${x.url.toLowerCase().split('?').first} ${x.name.toLowerCase()}';
  if (RegExp(r'\.(mkv|avi|wmv|flv|webm)\b|\bmkv\b').hasMatch(t)) return -1;
  if (RegExp(r'\.(mp4|m4v|mov|m3u8)\b|\bmp4\b').hasMatch(t)) return 1;
  return 0;
}

Future<void> _airCant(BuildContext context, {bool mkv = false}) => showDialog<void>(
      context: context,
      builder: (c) => AlertDialog(
        backgroundColor: const Color(0xFF1B1C22),
        title: const Text('AirPlay can\'t play this one'),
        content: Text(
          mkv
              ? 'This film comes only in MKV files, and a TV over AirPlay plays only MP4 and HLS, so it would sit black. '
                  'Choose a source marked MP4 for it, or Lumen on the TV plays it: on an Android TV, Google TV or Fire TV, install Lumen TV and it shows up here as Lumen.'
              : 'AirPlay gives the TV only the link, and this source needs more sent with it, which only an app can send, so the TV would sit loading. '
                  'Choose another source for it, or Lumen on the TV plays it: on an Android TV, Google TV or Fire TV, install Lumen TV and it shows up here as Lumen.',
          style: const TextStyle(color: Ink2.soft),
        ),
        actions: [TextButton(onPressed: () => Navigator.pop(c), child: const Text('OK'))],
      ),
    );

Future<void> _castCant(BuildContext context, String tv, {bool tried = false}) => showDialog<void>(
      context: context,
      builder: (c) => AlertDialog(
        backgroundColor: const Color(0xFF1B1C22),
        title: Text(tried ? '$tv couldn\'t open it' : 'Chromecast can\'t play this one'),
        content: Text(
          tried
              ? 'Google\'s player on the TV turned this link down: the server it comes from doesn\'t let a Chromecast in, or needs what only an app can send. '
                  'Lumen on that TV plays it: if it\'s an Android TV or Google TV, install Lumen TV on it and it shows up here as Lumen.'
              : 'This link isn\'t a secure (https) one, and Google\'s player on a Chromecast opens only those. '
                  'Lumen on that TV plays it: if it\'s an Android TV or Google TV, install Lumen TV on it and it shows up here as Lumen.',
          style: const TextStyle(color: Ink2.soft),
        ),
        actions: [TextButton(onPressed: () => Navigator.pop(c), child: const Text('OK'))],
      ),
    );
