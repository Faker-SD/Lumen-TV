import 'dart:convert';
import 'dart:math';

import 'package:cryptography/cryptography.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:http/http.dart' as http;
import 'package:shared_preferences/shared_preferences.dart';

import 'early.dart';
import 'live_more.dart';
import 'livetv.dart';
import 'looks.dart';
import 'play_prefs.dart';
import 'collections.dart';
import 'prefs.dart';
import 'profiles.dart';
import 'sports.dart';
import 'seen.dart';
import 'store.dart';
import 'sub_look.dart';

/// Lumen's own account (Supabase): the same lists, Continue watching, My list, keys and Sports on the phone and the TV.
/// The provider logins go locked with the owner's sync code, so the server never reads them.
const lumenServer = 'https://npykamabzkusungzcsbr.supabase.co';
const lumenKey = 'sb_publishable_gACX6Pq2vMChACXQleOkkg_6F54ty5u';

/// The settings each part carries (the rest of the phone's settings stay its own; Continue watching's cards are each
/// device's, the owner, 2026-12-22).
const _prefKeys = [
  'live_scores', 'clock12', 'adult', 'show_movies', 'guide', 'resume_at_once', 'iptv_movies', 'youtube_key', 'mdblist_key', 'tmdb_key', 'debrid', 'sports_style', 'live_country',
  'movies_layout', 'movies_off', 'movies_row_names', 'row_shapes', 'home_row_names', 'collections', 'guides', 'home_off', 'addons_off', 'no_resume_addons', 'home_order', 'auto_next', 'audio_lang', 'sub_lang', 'audio_lang2', 'audio_lang3', 'sub_forced', 'sub_only_pref', 'sub_hidden_langs', 'sub_shown_langs', 'sub_per_lang', 'night_button', 'pp_stream', 'pp_next', 'pp_seek', 'pp_skips', 'pp_logo', 'pp_cover', 'pp_hidden', 'pp_maxgb', 'pp_res', 'pp_first', 'pp_per_res', 'pp_small_first', 'pp_skip', 'look_black', 'look_glass', 'look_corners', 'look_trailers', 'look_cast', 'look_like', 'look_recent', 'look_poster', 'look_names', 'look_stars',
  'sub_bg', 'sub_bold', 'sub_colour', 'sub_font', 'sub_offset', 'sub_outline', 'sub_outline_blur', 'sub_outline_colour', 'sub_px', 'sub_shadow', 'sub_size',
];

/// What "The same on all my devices" off keeps to this device: how it is arranged and how it looks (owner,
/// 2026-12-03). Everything else goes on sharing: Continue watching, My list, add-ons, Live TV, keys,
/// subtitles and audio, playback.
const _layoutKeys = {
  'home_order', 'home_off', 'home_row_names', 'home_rows_split', 'movies_layout', 'movies_off', 'movies_row_names', 'row_shapes', 'collections',
  'sports_style', 'league_order', 'sports_hidden',
};
// always the same on every device (the owner, 2026-12-22: no switch for it, as other apps)
bool _mirror(SharedPreferences p) => true;
bool _layoutKey(String part, String k) =>
    (part == 'prefs' || part == 'sports') && (_layoutKeys.contains(k) || k.startsWith('look_') || k.startsWith('sports_order:') || k.startsWith('live_order:'));
const _sportKeys = ['sports_hidden', 'league_order', 'sports_teams', 'sports_blocked', 'sports_pins', 'feed_lang_over', 'feed_lang', 'team_paths'];

/// The key the Live TV lists are locked with, from the account's email and password: the same as the PC's and the
/// TV's (the owner, 2026-12-22).
Future<String> listCodeFor(String login, String pass) async {
  final h = await Sha256().hash(utf8.encode('lumen-lists|${login.trim().toLowerCase()}|$pass'));
  return h.bytes.map((b) => b.toRadixString(16).padLeft(2, '0')).join();
}

/// A username as the server keeps it: Supabase signs in by email, so "faker" is "faker@users.lumentv.app"
/// inside (never shown, never written to: confirming by email is off for this project).
const _domain = 'users.lumentv.app';
String? usernameError(String u) =>
    RegExp(r'^[a-z0-9._-]{3,30}$').hasMatch(u.trim().toLowerCase()) ? null : 'A username is 3 to 30 letters, numbers, dots, dashes or underscores.';
/// A username, or a real email as it is (the owner, 2026-12-23: sign in with the email or the username).
String _asEmail(String u) => u.contains('@') ? u.trim().toLowerCase() : '${u.trim().toLowerCase()}@$_domain';
String? _loginError(String u) => u.contains('@')
    ? (RegExp(r'^[^@\s]+@[^@\s]+\.[^@\s]+$').hasMatch(u.trim()) ? null : 'That email doesn\'t look right.')
    : usernameError(u);

class Account extends ChangeNotifier {
  Account._();
  /// "iPhone" or "iPad", set as the app opens.
  static String deviceName = 'iPhone';
  static final Account i = Account._();
  static const _vault = FlutterSecureStorage();

  String email = '', _access = '', _refresh = '';
  int _expires = 0;
  bool busy = false;
  /// The other devices on the account, as the last sync saw them: [name, kind].
  List<List<String>> devices = [];
  String? said;
  DateTime? lastSync;

  bool get signedIn => _refresh.isNotEmpty;

  /// The username signed in ("faker").
  String get username => email.endsWith('@$_domain') ? email.substring(0, email.length - _domain.length - 1) : email;

  Future<void> load() async {
    try {
      final s = await _vault.read(key: 'lumen_session');
      if (s != null) {
        final j = jsonDecode(s) as Map;
        email = '${j['email'] ?? ''}';
        _access = '${j['access'] ?? ''}';
        _refresh = '${j['refresh'] ?? ''}';
        _expires = (j['expires'] as num?)?.toInt() ?? 0;
      }
    } catch (_) {}
    notifyListeners();
  }

  Future<void> _keep(Map j) async {
    _access = '${j['access_token'] ?? ''}';
    _refresh = '${j['refresh_token'] ?? _refresh}';
    _expires = DateTime.now().millisecondsSinceEpoch + ((j['expires_in'] as num?)?.toInt() ?? 3600) * 1000 - 60000;
    final u = j['user'];
    if (u is Map && u['email'] != null) email = '${u['email']}';
    await _vault.write(key: 'lumen_session', value: jsonEncode({'email': email, 'access': _access, 'refresh': _refresh, 'expires': _expires}));
  }

  Map<String, String> get _base => {'apikey': lumenKey, 'Content-Type': 'application/json'};

  /// In plain words, never the server's text.
  String _why(http.Response r) {
    final b = r.body.toLowerCase();
    if (b.contains('invalid login') || b.contains('invalid_credentials')) return 'That username and password don\'t match an account.';
    if (b.contains('not confirmed')) return 'The Lumen server still asks to confirm by email. In Supabase: Authentication → Sign In / Providers → turn off Confirm email.';
    if (b.contains('already registered') || b.contains('already been registered') || b.contains('already exists')) return 'That username is taken. Pick another, or sign in.';
    if (b.contains('password') && b.contains('6')) return 'The password needs at least 6 characters.';
    if (r.statusCode == 429) return 'Too many tries. Wait a minute and try again.';
    return 'The Lumen server didn\'t take that (${r.statusCode}). Try again.';
  }

  /// A new account; null when it's made (and signed in if the server allows at once).
  Future<String?> signUp(String user, String pass) async {
    final bad = _loginError(user);
    if (bad != null) return bad;
    final mail = _asEmail(user);
    try {
      final r = await http.post(Uri.parse('$lumenServer/auth/v1/signup'), headers: _base, body: jsonEncode({'email': mail.trim(), 'password': pass}));
      if (r.statusCode >= 300) return _why(r);
      final j = jsonDecode(r.body) as Map;
      if (j['access_token'] != null) {
        await _keep(j);
        await _vault.write(key: 'lumen_pass', value: pass);
        notifyListeners();
        return null;
      }
      email = mail;
      return 'The account was made, but the server still asks to confirm by email. In Supabase: Authentication → Sign In / Providers → turn off Confirm email, then sign in.';
    } catch (_) {
      return 'Couldn\'t reach the Lumen server. Check the connection.';
    }
  }

  Future<String?> signIn(String user, String pass) async {
    final bad = _loginError(user);
    if (bad != null) return bad;
    final mail = _asEmail(user);
    try {
      final r = await http.post(Uri.parse('$lumenServer/auth/v1/token?grant_type=password'), headers: _base, body: jsonEncode({'email': mail.trim(), 'password': pass}));
      if (r.statusCode >= 300) return _why(r);
      await _keep(jsonDecode(r.body) as Map);
      // kept in the Keychain, to sign the TV in by its QR code
      await _vault.write(key: 'lumen_pass', value: pass);
      notifyListeners();
      return null;
    } catch (_) {
      return 'Couldn\'t reach the Lumen server. Check the connection.';
    }
  }

  Future<String?> password() => _vault.read(key: 'lumen_pass');

  /// A session the server gave another way (Google, Apple: sign_in.dart), kept as a password sign-in's.
  Future<void> keepSession(Map j) async {
    await _keep(j);
    notifyListeners();
  }

  /// The username, or the email for an account with a real one.
  String get shown => username;

  Future<void> signOut() async {
    _access = _refresh = '';
    email = '';
    devices = [];
    await _vault.delete(key: 'lumen_session');
    await _vault.delete(key: 'lumen_pass');
    await _vault.delete(key: 'lists_plain');
    // the account's copy kept here goes too (another account may sign in next)
    final p = await SharedPreferences.getInstance();
    for (final k in p.getKeys().toList()) {
      if (k.startsWith('rc:') || k.startsWith('rcat:')) await p.remove(k);
    }
    notifyListeners();
  }

  Future<bool> _fresh() async {
    if (!signedIn) return false;
    if (_access.isNotEmpty && DateTime.now().millisecondsSinceEpoch < _expires) return true;
    try {
      final r = await http.post(Uri.parse('$lumenServer/auth/v1/token?grant_type=refresh_token'), headers: _base, body: jsonEncode({'refresh_token': _refresh}));
      if (r.statusCode >= 300) return false;
      await _keep(jsonDecode(r.body) as Map);
      return true;
    } catch (_) {
      return false;
    }
  }

  /// The signed-in session's token, for the server's live channel (a watch party); empty when signed out.
  Future<String> liveToken() async => await _fresh() ? _access : '';

  /// Whether the account answers with this phone signed in to it (Check Lumen).
  Future<bool> answers() async {
    if (!await _fresh()) return false;
    try {
      return (await http.get(Uri.parse('$lumenServer/auth/v1/user'), headers: _auth).timeout(const Duration(seconds: 15))).statusCode < 300;
    } catch (_) {
      return false;
    }
  }

  /// New versions some days before everyone (early.dart).
  Future<bool> early() => earlyOn(_access);

  /// A problem report sent as it is, nothing to open or sign (the owner, 2026-12-25): the account's server makes the
  /// public issue with a key only it holds. False when it didn't take it.
  Future<bool> sendReport(String title, String body) async {
    if (!await _fresh()) return false;
    try {
      final r = await http
          .post(Uri.parse('$lumenServer/rest/v1/rpc/lumen_report'), headers: _auth, body: jsonEncode({'app': 'Phone', 'title': title, 'body': body}))
          .timeout(const Duration(seconds: 25));
      return r.statusCode >= 200 && r.statusCode < 300;
    } catch (_) {
      return false;
    }
  }

  Map<String, String> get _auth => {..._base, 'Authorization': 'Bearer $_access'};

  // ---- the sync code, for the lists -------------------------------------------------------

  /// The Live TV lists' key, from the account's password (the owner, 2026-12-22: no sync code to type), the same on
  /// the PC and the TV; the server never has the password. Without one kept here, the sync code used before.
  Future<String> code() async {
    final pass = await _vault.read(key: 'lumen_pass');
    if (pass != null && pass.isNotEmpty && email.isNotEmpty) return listCodeFor(email, pass);
    return oldCode();
  }

  /// The sync code typed before the password's key, to open lists still locked with it and lock them again.
  Future<String> oldCode() async => (await _vault.read(key: 'sync_code') ?? '').trim();

  static final _gcm = AesGcm.with256bits();

  Future<SecretKey> _keyFor(String code, List<int> salt) =>
      Pbkdf2(macAlgorithm: Hmac.sha256(), iterations: 120000, bits: 256).deriveKeyFromPassword(password: code, nonce: salt);

  Future<Map<String, String>> _lock(String plain, String code) async {
    final rnd = Random.secure();
    final salt = List<int>.generate(16, (_) => rnd.nextInt(256));
    final box = await _gcm.encrypt(utf8.encode(plain), secretKey: await _keyFor(code, salt));
    // the tag after the text, as Java's AES/GCM keeps it
    return {'v': '1', 'salt': base64.encode(salt), 'iv': base64.encode(box.nonce), 'data': base64.encode([...box.cipherText, ...box.mac.bytes])};
  }

  Future<String?> _unlock(Map j, String code) async {
    try {
      final all = base64.decode('${j['data']}');
      final box = SecretBox(all.sublist(0, all.length - 16), nonce: base64.decode('${j['iv']}'), mac: Mac(all.sublist(all.length - 16)));
      return utf8.decode(await _gcm.decrypt(box, secretKey: await _keyFor(code, base64.decode('${j['salt']}'))));
    } catch (_) {
      return null;
    }
  }

  // ---- the parts ----------------------------------------------------------------------------

  Future<Map<String, dynamic>> _parts() async {
    final p = await SharedPreferences.getInstance();
    Object? v(String k) => p.get(k);
    final prefs = {
      for (final k in _prefKeys) if (v(k) != null) k: v(k),
      for (final k in p.getKeys()) if (k.startsWith('live_order:')) k: v(k),
    };
    final sports = {
      for (final k in _sportKeys) if (v(k) != null) k: v(k),
      for (final k in p.getKeys()) if (k.startsWith('sports_order:')) k: v(k),
    };
    return {
      'prefs': prefs,
      'sports': sports,
      'library': p.getStringList('library') ?? [],
      'addons': p.getStringList('addons') ?? [],
      'progress': p.getStringList('progress') ?? [],
    };
  }

  /// The keys a part carries on this device (to take off the ones another device took off).
  bool _owns(String part, String k, [SharedPreferences? p]) => (p != null && !_mirror(p) && _layoutKey(part, k)) ? false : part == 'prefs'
      ? _prefKeys.contains(k) || k.startsWith('live_order:')
      : _sportKeys.contains(k) || k.startsWith('sports_order:');

  Future<void> _apply(String key, Object? value) async {
    final p = await SharedPreferences.getInstance();
    if (value is Map && (key == 'prefs' || key == 'sports')) {
      for (final k in p.getKeys().toList()) {
        if (_owns(key, k, p) && !value.containsKey(k)) await p.remove(k);
      }
      for (final e in value.entries) {
        if (!_mirror(p) && _layoutKey(key, '${e.key}')) continue;
        final x = e.value;
        if (x is bool) {
          await p.setBool(e.key, x);
        } else if (x is String) {
          await p.setString(e.key, x);
        } else if (x is List) {
          await p.setStringList(e.key, x.map((y) => '$y').toList());
        } else if (x is double) {
          await p.setDouble(e.key, x);
        } else if (x is num) {
          if (p.get(e.key) is double) {
            await p.setDouble(e.key, x.toDouble());
          } else {
            await p.setInt(e.key, x.toInt());
          }
        }
      }
    } else if (value is List && (key == 'library' || key == 'addons' || key == 'progress')) {
      // the TV keeps Library's titles as objects, the phone as JSON text: either way, JSON text here
      await p.setStringList(key, value.map((y) => y is String ? y : jsonEncode(y)).toList());
    }
  }

  static bool _same(Object? a, Object? b) => jsonEncode(a) == jsonEncode(b);

  /// Three ways, for a set: what the account had at this device's last sync ([b]), what this device has ([m]),
  /// what the account has ([t]). Added on either side stays; taken off on either side goes.
  static List<String> _set3(List? b, List m, List t) {
    final bs = (b ?? const []).map((x) => '$x').toSet(), ms = m.map((x) => '$x').toSet(), ts = t.map((x) => '$x').toSet();
    return [
      for (final x in ms) if (ts.contains(x) || !bs.contains(x)) x,
      for (final x in ts) if (!ms.contains(x) && !bs.contains(x)) x,
    ];
  }

  /// The same for a set of settings, key by key: a changed one wins over an unchanged one; changed on both,
  /// a set is put together and anything else is this device's.
  static Map<String, dynamic> _map3(Map? b, Map m, Map t) {
    final out = <String, dynamic>{};
    for (final k in {...m.keys, ...t.keys, ...?b?.keys}.map((x) => '$x')) {
      final bv = b?[k], mv = m[k], tv = t[k];
      Object? r;
      if (_same(mv, bv)) {
        r = tv;
      } else if (_same(tv, bv)) {
        r = mv;
      } else if (mv is List && tv is List && !k.contains('order')) {
        r = _set3(bv is List ? bv : null, mv, tv);
      } else {
        r = mv;
      }
      if (r != null) out[k] = r;
    }
    return out;
  }

  /// Continue watching three ways, by title: taken off on one device goes (unless it was watched since),
  /// else the later of the two.
  static List<String> _progress3(List? b, List m, List t) {
    Map<String, Map> by(List? l) {
      final o = <String, Map>{};
      for (final s in l ?? const []) {
        try {
          final x = jsonDecode('$s') as Map;
          o['${x['meta']}'] = x;
        } catch (_) {}
      }
      return o;
    }

    final bm = b == null ? null : by(b), mm = by(m), tm = by(t);
    int at(Map? x) => ((x?['at'] as num?) ?? 0).toInt();
    final out = <String>[];
    for (final k in {...mm.keys, ...tm.keys}) {
      final mi = mm[k], ti = tm[k], bi = bm?[k];
      if (bi != null) {
        if (mi == null && at(ti) <= at(bi)) continue;
        if (ti == null && at(mi) <= at(bi)) continue;
      }
      out.add(jsonEncode(mi == null ? ti : ti == null ? mi : at(mi) >= at(ti) ? mi : ti));
    }
    return out;
  }

  /// The lists three ways, by address and user: added or taken off on either device; edited, the edit.
  static List<Map<String, dynamic>> _lists3(List? b, List m, List t) {
    String id(Object? l) => l is Map ? '${l['url']}|${l['user']}' : '';
    Map<String, Map> by(List? l) => {for (final x in l ?? const []) if (x is Map) id(x): x};
    final bm = b == null ? null : by(b), mm = by(m), tm = by(t);
    final out = <Map<String, dynamic>>[];
    for (final k in {...mm.keys, ...tm.keys}) {
      final mi = mm[k], ti = tm[k], bi = bm?[k];
      Map? r;
      if (bm == null) {
        r = mi ?? ti; // the first time: none taken away
      } else if (_same(mi, bi)) {
        r = ti;
      } else if (_same(ti, bi)) {
        r = mi;
      } else {
        r = mi ?? ti;
      }
      if (r != null) out.add(Map<String, dynamic>.from(r));
    }
    return out;
  }

  /// Both ways: what's added or taken off on any device reaches the others at their next sync. Null when done, else why not.
  /// The other devices' copies of their things (for "Bring everything from…"): [id, name, kind, at].
  List<List<String>> copies = [];

  /// The account's parts: first only each one's time (a few bytes), then only those changed since the last sync
  /// are downloaded; the rest from the copy kept here (owner, 2026-12-01: the free plan's 5 GB of downloads a month).
  Future<Map<String, Map>?> _remote(SharedPreferences p) async {
    final r = await http
        .get(Uri.parse('$lumenServer/rest/v1/lumen_state?select=key,updated_at&key=not.like.snap:*'), headers: _auth)
        .timeout(const Duration(seconds: 20));
    if (r.statusCode >= 300) return null;
    final times = {for (final x in jsonDecode(r.body) as List) '${x['key']}': '${x['updated_at']}'};
    final fresh = [for (final e in times.entries) if (p.getString('rcat:${e.key}') != e.value || p.getString('rc:${e.key}') == null) e.key];
    final got = <String, Object?>{};
    for (var i = 0; i < fresh.length; i += 40) {
      final part = fresh.sublist(i, i + 40 > fresh.length ? fresh.length : i + 40);
      final list = part.map((k) => '"${k.replaceAll('"', '')}"').join(',');
      final g = await http
          .get(Uri.parse('$lumenServer/rest/v1/lumen_state?select=key,value,updated_at&key=in.(${Uri.encodeComponent(list)})'), headers: _auth)
          .timeout(const Duration(seconds: 20));
      if (g.statusCode >= 300) return null;
      for (final x in jsonDecode(g.body) as List) {
        final k = '${x['key']}';
        got[k] = x['value'];
        await p.setString('rc:$k', jsonEncode(x['value']));
        await p.setString('rcat:$k', '${x['updated_at']}');
      }
    }
    // gone from the account: gone from the copy here too
    for (final k in p.getKeys().toList()) {
      if (k.startsWith('rc:') && !times.containsKey(k.substring(3))) await p.remove(k);
      if (k.startsWith('rcat:') && !times.containsKey(k.substring(5))) await p.remove(k);
    }
    final out = <String, Map>{};
    for (final e in times.entries) {
      Object? v;
      if (got.containsKey(e.key)) {
        v = got[e.key];
      } else {
        try {
          v = jsonDecode(p.getString('rc:${e.key}') ?? 'null');
        } catch (_) {
          v = null;
        }
      }
      out[e.key] = {'key': e.key, 'value': v, 'updated_at': e.value};
    }
    return out;
  }

  /// "Bring everything from…": another device's things (its copy from its last sync) put on the account as they
  /// are, then taken here whole: what's only on this device goes; the others take it at their next sync.
  Future<String?> takeFrom(String id) async {
    if (busy) return null;
    if (!await _fresh()) return 'Sign in again: the session ended.';
    try {
      final r = await http
          .get(Uri.parse('$lumenServer/rest/v1/lumen_state?select=value&key=eq.snap:${Uri.encodeComponent(id)}'), headers: _auth)
          .timeout(const Duration(seconds: 20));
      if (r.statusCode >= 300) return 'The Lumen server didn\'t answer (${r.statusCode}).';
      final rows = jsonDecode(r.body) as List;
      final snap = rows.isEmpty ? null : rows.first['value'];
      final parts = snap is Map ? snap['parts'] : null;
      if (parts is! Map) return 'That device hasn\'t kept a copy yet: sync it once, then try again.';
      final now = DateTime.now().toUtc().toIso8601String();
      final up = [
        for (final e in parts.entries) {'key': '${e.key}', 'value': e.value, 'updated_at': now},
        if (snap['lists'] is Map) {'key': 'lists', 'value': snap['lists'], 'updated_at': now},
      ];
      final w = await http
          .post(Uri.parse('$lumenServer/rest/v1/lumen_state?on_conflict=user_id,key'),
              headers: {..._auth, 'Prefer': 'resolution=merge-duplicates,return=minimal'}, body: jsonEncode(up))
          .timeout(const Duration(seconds: 20));
      if (w.statusCode >= 300) return 'The Lumen server didn\'t keep the changes (${w.statusCode}).';
    } catch (_) {
      return 'Couldn\'t reach the Lumen server. Check the connection.';
    }
    return sync(takeAll: true);
  }

  Future<String?> sync({bool takeAll = false}) async {
    if (busy) return null;
    if (!await _fresh()) return signedIn ? 'Sign in again: the session ended.' : null;
    busy = true;
    said = null;
    notifyListeners();
    try {
      final p = await SharedPreferences.getInstance();
      final remote = await _remote(p);
      if (remote == null) return said = 'The Lumen server didn\'t answer.';
      // this device on the account, and the others as they were last seen
      var id = p.getString('device_id') ?? '';
      if (id.isEmpty) {
        id = '${DateTime.now().microsecondsSinceEpoch}${Random.secure().nextInt(1 << 30)}';
        await p.setString('device_id', id);
      }
      devices = [
        for (final e in remote.entries)
          if (e.key.startsWith('device:') && e.key != 'device:$id' && e.value['value'] is Map) ['${e.value['value']['name']}', '${e.value['value']['kind']}'],
      ];
      // each device's copy isn't read with the rest (it would be downloaded at every sync): only when chosen
      copies = [
        for (final e in remote.entries)
          if (e.key.startsWith('device:') && e.key != 'device:$id' && e.value['value'] is Map)
            [e.key.substring(7), '${e.value['value']['name']}', '${e.value['value']['kind']}', '${e.value['value']['at']}'],
      ];
      final local = await _parts();
      final up = <Map<String, dynamic>>[
        {'key': 'device:$id', 'value': {'name': deviceName, 'kind': 'phone', 'at': DateTime.now().millisecondsSinceEpoch}},
      ];
      var changed = false;
      // the profiles, the same on the PC and the TV (owner, 2026-12-03): the account's taken when they changed
      // there, this phone's sent when changed here; the first time only remembered, so a PC's lead
      {
        final theirs = remote['profiles']?['value'];
        final theirText = theirs is List ? jsonEncode(theirs) : null;
        var mine = Profiles.i.forSync();
        if (theirs is List && theirText != p.getString('prof_seen') && theirText != mine) {
          await Profiles.i.take(theirs);
          mine = Profiles.i.forSync();
          await p.setString('prof_seen', theirText!);
          await p.setString('prof_sent', mine);
        } else if (mine != p.getString('prof_sent')) {
          if (p.containsKey('prof_sent')) up.add({'key': 'profiles', 'value': jsonDecode(mine)});
          await p.setString('prof_sent', mine);
          await p.setString('prof_seen', theirText ?? mine);
        }
      }
      // every film and episode finished, on every device: a ✓ everywhere (seen.dart)
      {
        final seenUp = await Seen.i.share(remote['seen']?['value']);
        if (seenUp != null) up.add({'key': 'seen', 'value': seenUp});
      }
      // What the account held at this device's last sync ("base2:"): from it, what was added and what was
      // taken off here or on the other devices. Without one yet, the account's comes here as it is
      // (the TV started it, owner 2026-11-29).
      // once after this update: every base forgotten, so this sync puts this device's and the account's together
      // and what the empty first sync took off comes back from here
      if (!(p.getBool('bases_v2') ?? false)) {
        for (final k in p.getKeys().toList()) {
          if (k.startsWith('base2:')) await p.remove(k);
        }
        await _vault.delete(key: 'base2_lists');
        await p.setBool('bases_v2', true);
      }
      final bases = <String, String>{};
      String? listsBase;
      Object? listsBox = remote['lists']?['value'];
      for (final e in local.entries) {
        final k = e.key;
        var mine = e.value;
        // apart: the account's own arrangement and looks kept as they are, only what's yours from here
        if (!_mirror(p) && mine is Map && (k == 'prefs' || k == 'sports')) {
          final t = remote[k]?['value'];
          mine = {
            if (t is Map) for (final x in t.entries) if (_layoutKey(k, '${x.key}')) '${x.key}': x.value,
            for (final x in mine.entries) if (!_layoutKey(k, '${x.key}')) x.key: x.value,
          };
        }
        final theirs = remote[k]?['value'];
        final bs = p.getString('base2:$k');
        final base = bs == null ? null : jsonDecode(bs);
        Object? result;
        if (theirs == null) {
          result = mine;
        } else if (takeAll) {
          result = theirs;
        } else if (base == null) {
          // the first sync here: both put together, nothing taken away (owner, 2026-12-01: a new TV's empty first
          // sync emptied the phone); a setting set on both, the account's
          if (theirs is Map && mine is Map) {
            result = {
              ...mine,
              ...theirs,
              for (final e in mine.entries)
                if (e.value is List && theirs[e.key] is List) '${e.key}': _set3(null, e.value as List, theirs[e.key] as List),
            };
          } else if (k == 'progress' && mine is List && theirs is List) {
            result = _progress3(null, mine, theirs);
          } else if (mine is List && theirs is List) {
            result = _set3(null, mine, theirs);
          } else {
            result = theirs;
          }
        } else if (k == 'progress' && mine is List && theirs is List) {
          result = _progress3(base is List ? base : null, mine, theirs);
        } else if (mine is Map && theirs is Map) {
          result = _map3(base is Map ? base : null, mine, theirs);
        } else if (mine is List && theirs is List) {
          result = _set3(base is List ? base : null, mine, theirs);
        } else {
          result = mine;
        }
        if (!_same(result, mine)) {
          await _apply(k, result);
          changed = true;
        }
        if (theirs == null || !_same(result, theirs)) up.add({'key': k, 'value': result});
        bases[k] = jsonEncode(result);
      }
      // the Live TV lists, locked with the sync code
      final c = await code();
      if (c.length < 6 && remote['lists'] != null && Store.i.lists.isEmpty) {
        said = 'Your Live TV lists are on the server, locked: sign out of Lumen and in again, then Sync now.';
      }
      if (c.length >= 6) {
        final locked = remote['lists']?['value'];
        List? theirs;
        var readable = true, relock = false;
        if (locked is Map) {
          // opened once per change: the code's key takes a moment to work out
          final seen = '${locked['iv']}${locked['data']}';
          var plain = seen == p.getString('lists_seen') ? await _vault.read(key: 'lists_plain') : null;
          if (plain == null) {
            plain = await _unlock(locked, c);
            // still locked with the sync code used before: opened with it, locked again with the key below
            final was = await oldCode();
            if (plain == null && was.length >= 6 && was != c) {
              plain = await _unlock(locked, was);
              relock = plain != null;
            }
            if (plain != null) {
              await p.setString('lists_seen', seen);
              await _vault.write(key: 'lists_plain', value: plain);
            }
          }
          if (plain == null) {
            readable = false;
            said = 'Your Live TV lists on the server are still locked with a sync code. Open Lumen on your TV or PC, signed in, to unlock them.';
          } else {
            theirs = jsonDecode(plain) as List;
          }
        }
        if (readable) {
          final mine = Store.i.lists;
          // the lists' base holds the logins: in the Keychain, never in the settings
          await p.remove('base2:lists');
          await p.remove('sync_sent:lists');
          final bs = await _vault.read(key: 'base2_lists');
          final result = theirs == null ? mine : takeAll ? theirs.map((e) => Map<String, dynamic>.from(e as Map)).toList() : _lists3(bs == null ? null : jsonDecode(bs) as List, mine, theirs);
          if (!_same(result, mine)) {
            await Store.i.setLists(result);
            changed = true;
          }
          if (relock || (theirs == null ? mine.isNotEmpty : !_same(result, theirs))) {
            final box = await _lock(jsonEncode(result), c);
            listsBox = box;
            up.add({'key': 'lists', 'value': box});
            await p.setString('lists_seen', '${box['iv']}${box['data']}');
            await _vault.write(key: 'lists_plain', value: jsonEncode(result));
          }
          if (theirs != null || mine.isNotEmpty) listsBase = jsonEncode(result);
        }
      }
      // this device's things as they are now, for "Bring everything from…" on another device (owner, 2026-12-01)
      up.add({
        'key': 'snap:$id',
        'value': {
          'name': deviceName,
          'kind': 'phone',
          'at': DateTime.now().millisecondsSinceEpoch,
          // this device's own arrangement in it, even kept apart from the account: "Sync from" this phone on
          // another device brought the account's old one, every catalog back (the owner, 2026-12-03)
          'parts': {
            for (final e in bases.entries)
              e.key: () {
                final v = jsonDecode(e.value);
                final own = local[e.key];
                if (v is! Map || own is! Map || (e.key != 'prefs' && e.key != 'sports')) return v;
                return {
                  for (final x in v.entries) if (!_layoutKey(e.key, '${x.key}')) x.key: x.value,
                  for (final x in own.entries) if (_layoutKey(e.key, '${x.key}')) x.key: x.value,
                };
              }(),
          },
          if (listsBox != null) 'lists': listsBox,
        },
      });
      if (up.isNotEmpty) {
        final w = await http
            .post(Uri.parse('$lumenServer/rest/v1/lumen_state?on_conflict=user_id,key&select=key,updated_at'),
                headers: {..._auth, 'Prefer': 'resolution=merge-duplicates,return=representation'},
                body: jsonEncode([for (final x in up) {...x, 'updated_at': DateTime.now().toUtc().toIso8601String()}]))
            .timeout(const Duration(seconds: 20));
        if (w.statusCode >= 300) return said = 'The Lumen server didn\'t keep the changes (${w.statusCode}).';
        // what was just put there, kept here with the server's time, so the next sync doesn't download it again
        try {
          final at = {for (final x in jsonDecode(w.body) as List) '${x['key']}': '${x['updated_at']}'};
          for (final x in up) {
            final k = '${x['key']}';
            if (k.startsWith('snap:')) continue;
            await p.setString('rc:$k', jsonEncode(x['value']));
            if (at[k] != null) {
              await p.setString('rcat:$k', at[k]!);
            } else {
              await p.remove('rcat:$k');
            }
          }
        } catch (_) {}
      }
      // only once the account has them
      for (final e in bases.entries) {
        await p.setString('base2:${e.key}', e.value);
      }
      if (listsBase != null) await _vault.write(key: 'base2_lists', value: listsBase);
      if (changed) {
        await Store.i.load();
        await AppPrefs.i.load();
        AppPrefs.i.touch();
        await Sports.i.reread();
        await ChannelPrefs.i.load();
        await Guides.i.load();
        // what the TV chose for subtitles and films, here at once (not only after the app opens again)
        await SubLook.i.load();
        await PlayPrefs.i.load();
        await Looks.i.load();
        // the collections too, here at once (the owner, 2026-12-23: signed in again, none showed)
        await Collections.i.load();
        Live.i.refilter();
      }
      lastSync = DateTime.now();
      return said;
    } catch (_) {
      return said = 'Couldn\'t reach the Lumen server. Check the connection.';
    } finally {
      busy = false;
      notifyListeners();
    }
  }
}
