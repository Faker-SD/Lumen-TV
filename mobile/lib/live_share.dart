import 'dart:async';
import 'dart:convert';

import 'package:flutter/foundation.dart' show ValueNotifier;
import 'package:http/http.dart' as http;
import 'package:shared_preferences/shared_preferences.dart';

import 'live_more.dart';
import 'livetv.dart' show countryRenames;
import 'sync.dart';

/// Live TV the same on every device, as a professional app keeps it (the owner, 2026-12-21: "como Netflix"): each
/// thing on its own with the time it was changed: a favourite, a hidden channel or folder, the countries' order, a
/// country's name. A change here goes to the account two seconds later; the account's are read every 30 seconds
/// while Lumen is open and when it comes back. The newer change wins, thing by thing, so two devices never undo each
/// other, and one that missed a round sends its changes again on the next. The row "live", shared with the TV and
/// the PC (LiveShare.java, live_share.dart on the PC).
///
/// Things: "fav:" + name key, "hid:" + name key, "grp:" + folder, "order", "cname:" + country code; each
/// {"v": value or null (taken off), "at": ms}. The TV's "co:" (a country switched off) is kept as it comes and
/// not touched here: the TV hides a country's folders with it, and those come here as "grp:".
class LiveShare {
  LiveShare._();
  static final LiveShare i = LiveShare._();

  static const _state = 'live_share_state';
  Timer? _soon, _every;
  bool _running = false, _applying = false;

  /// Started once, as the app opens.
  void start() {
    ChannelPrefs.i.addListener(() {
      if (_applying) return;
      _soon?.cancel();
      _soon = Timer(const Duration(seconds: 2), run);
    });
    resumed();
  }

  /// The app is in front: read now, then every 30 seconds.
  void resumed() {
    _every?.cancel();
    _every = Timer.periodic(const Duration(seconds: 30), (_) => run());
    _soon?.cancel();
    _soon = Timer(const Duration(milliseconds: 600), run);
  }

  /// The app went to the background: no reading meanwhile (what changed was sent already).
  void paused() => _every?.cancel();

  static bool _mine(String k) => k.startsWith('fav:') || k.startsWith('hid:') || k.startsWith('grp:') || k == 'order' || k.startsWith('cname:');

  Map<String, Object> _here() {
    final c = ChannelPrefs.i;
    return {
      for (final k in c.favs) 'fav:$k': true,
      for (final k in c.hidden) 'hid:$k': true,
      for (final g in c.hiddenGroups) if (g.isNotEmpty) 'grp:$g': true,
      if (c.countryOrder.isNotEmpty) 'order': List.of(c.countryOrder),
      for (final e in countryRenames.entries) if (e.value.isNotEmpty) 'cname:${e.key}': e.value,
    };
  }

  static Map<String, Object> _values(Map<String, dynamic> state) => {
        for (final e in state.entries)
          if (e.value is Map && (e.value as Map)['v'] != null && (e.value as Map)['v'] != false) e.key: (e.value as Map)['v'] as Object,
      };

  static String _same(Object? v) => jsonEncode(v);

  /// How the last round went, with its time, for Account (the owner, 2026-12-22: the phone's countries never
  /// matched the others, and nothing said why).
  final status = ValueNotifier<String>('');

  void _said(String what) {
    final n = DateTime.now();
    status.value = '${n.hour.toString().padLeft(2, '0')}:${n.minute.toString().padLeft(2, '0')} · $what';
  }

  Future<void> run() async {
    if (_running) return;
    if (!Account.i.signedIn) return _said('not signed in');
    if (!ChannelPrefs.i.loaded) {
      _said('waiting for Live TV to be read');
      await ChannelPrefs.i.load();
      if (!ChannelPrefs.i.loaded) return;
    }
    _running = true;
    try {
      await _once();
    } catch (e) {
      // tried again in 30 seconds
      _said('stopped (${e.runtimeType})');
    } finally {
      _running = false;
    }
  }

  Future<void> _once() async {
    final p = await SharedPreferences.getInstance();
    Map<String, dynamic> state;
    try {
      state = Map<String, dynamic>.from(jsonDecode(p.getString(_state) ?? '{}') as Map);
    } catch (_) {
      state = {};
    }
    final first = state.isEmpty && !(p.getBool('${_state}_done') ?? false);
    final now = DateTime.now().millisecondsSinceEpoch;
    // what changed here since the last round, stamped now (the first round as old as can be: the account's lead)
    final mine = _here(), was = _values(state);
    for (final k in {...mine.keys, ...was.keys}) {
      if (!_mine(k) || _same(mine[k]) == _same(was[k])) continue;
      state[k] = {'v': mine[k], 'at': first ? 1 : now};
    }
    final token = await Account.i.liveToken();
    if (token.isEmpty) return _said('the account wasn\'t reached (sign-in)');
    final head = {'apikey': lumenKey, 'Content-Type': 'application/json', 'Authorization': 'Bearer $token'};
    final r = await http.get(Uri.parse('$lumenServer/rest/v1/lumen_state?select=value&key=eq.live'), headers: head).timeout(const Duration(seconds: 15));
    if (r.statusCode >= 300) {
      await p.setString(_state, jsonEncode(state));
      return _said('the account wasn\'t reached (${r.statusCode})');
    }
    final rows = jsonDecode(utf8.decode(r.bodyBytes)) as List;
    final theirs = rows.isEmpty ? <String, dynamic>{} : Map<String, dynamic>.from(((rows.first as Map)['value'] as Map?)?['items'] as Map? ?? const {});
    // thing by thing, the newer wins (a tie: the account's)
    final merged = <String, dynamic>{};
    var send = false;
    for (final k in {...state.keys, ...theirs.keys}) {
      final m = state[k] as Map?, t = theirs[k] as Map?;
      final win = m == null ? t : t == null ? m : ((m['at'] as num?) ?? 0) > ((t['at'] as num?) ?? 0) ? m : t;
      if (win == null) continue;
      merged[k] = win;
      if (t == null || _same(t) != _same(win)) send = true;
    }
    final shown = _values(merged);
    String only(Map<String, Object> x) => _same({for (final k in (x.keys.where(_mine).toList()..sort())) k: x[k]});
    if (only(shown) != only(mine)) {
      _applying = true;
      try {
        await ChannelPrefs.i.takeShared(
          favs: {for (final k in shown.keys) if (k.startsWith('fav:')) k.substring(4)},
          hidden: {for (final k in shown.keys) if (k.startsWith('hid:')) k.substring(4)},
          groups: {for (final k in shown.keys) if (k.startsWith('grp:')) k.substring(4)},
          order: [for (final x in (shown['order'] as List?) ?? const []) '$x'],
          names: {for (final e in shown.entries) if (e.key.startsWith('cname:')) e.key.substring(6): '${e.value}'},
        );
      } finally {
        Timer(const Duration(milliseconds: 100), () => _applying = false);
      }
    }
    if (send) {
      final w = await http
          .post(Uri.parse('$lumenServer/rest/v1/lumen_state?on_conflict=user_id,key'),
              headers: {...head, 'Prefer': 'resolution=merge-duplicates,return=minimal'},
              body: jsonEncode([
                {'key': 'live', 'value': {'items': merged}, 'updated_at': DateTime.now().toUtc().toIso8601String()}
              ]))
          .timeout(const Duration(seconds: 15));
      if (w.statusCode >= 300) {
        await p.setString(_state, jsonEncode(merged));
        return _said('the account didn\'t keep it (${w.statusCode})');
      }
    }
    await p.setString(_state, jsonEncode(merged));
    await p.setBool('${_state}_done', true);
    final order = (shown['order'] as List?)?.take(3).join(', ') ?? '';
    _said('${send ? 'sent' : 'up to date'}${order.isEmpty ? '' : ' · countries $order'}');
  }
}
