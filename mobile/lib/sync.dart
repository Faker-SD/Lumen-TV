import 'dart:convert';
import 'dart:math';

import 'package:cryptography/cryptography.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:http/http.dart' as http;
import 'package:shared_preferences/shared_preferences.dart';

import 'live_more.dart';
import 'livetv.dart';
import 'prefs.dart';
import 'sports.dart';
import 'store.dart';

/// Lumen's own account (Supabase): the same lists, Continue watching, My list, keys and Sports on the phone and the TV.
/// The provider logins go locked with the owner's sync code, so the server never reads them.
const lumenServer = 'https://npykamabzkusungzcsbr.supabase.co';
const lumenKey = 'sb_publishable_gACX6Pq2vMChACXQleOkkg_6F54ty5u';

/// The settings each part carries (the rest of the phone's settings stay its own).
const _prefKeys = [
  'live_scores', 'clock12', 'adult', 'show_movies', 'guide', 'youtube_key', 'mdblist_key', 'debrid', 'sports_style', 'live_country',
  'movies_layout', 'movies_off', 'guides', 'home_off', 'live_favs', 'live_hidden', 'live_hidden_groups',
];
const _sportKeys = ['sports_hidden', 'league_order', 'sports_teams', 'sports_blocked', 'sports_pins'];

/// A username as the server keeps it: Supabase signs in by email, so "faker" is "faker@users.lumentv.app"
/// inside (never shown, never written to: confirming by email is off for this project).
const _domain = 'users.lumentv.app';
String? usernameError(String u) =>
    RegExp(r'^[a-z0-9._-]{3,30}$').hasMatch(u.trim().toLowerCase()) ? null : 'A username is 3 to 30 letters, numbers, dots, dashes or underscores.';
String _asEmail(String u) => '${u.trim().toLowerCase()}@$_domain';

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
    final bad = usernameError(user);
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
    final bad = usernameError(user);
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

  Future<void> signOut() async {
    _access = _refresh = '';
    email = '';
    devices = [];
    await _vault.delete(key: 'lumen_session');
    await _vault.delete(key: 'lumen_pass');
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

  Map<String, String> get _auth => {..._base, 'Authorization': 'Bearer $_access'};

  // ---- the sync code, for the lists -------------------------------------------------------

  Future<String> code() async => await _vault.read(key: 'sync_code') ?? '';
  Future<void> setCode(String c) => _vault.write(key: 'sync_code', value: c.trim());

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

  Future<void> _apply(String key, Object? value) async {
    final p = await SharedPreferences.getInstance();
    if (value is Map && (key == 'prefs' || key == 'sports')) {
      for (final e in value.entries) {
        final x = e.value;
        if (x is bool) {
          await p.setBool(e.key, x);
        } else if (x is String) {
          await p.setString(e.key, x);
        } else if (x is List) {
          await p.setStringList(e.key, x.map((y) => '$y').toList());
        } else if (x is num) {
          await p.setInt(e.key, x.toInt());
        }
      }
    } else if (value is List && (key == 'library' || key == 'addons')) {
      await p.setStringList(key, value.map((y) => '$y').toList());
    }
  }

  /// Continue watching from both: the later of the two for each title.
  List<String> _merge(List a, List b) {
    final by = <String, Map>{};
    for (final s in [...a, ...b]) {
      try {
        final m = jsonDecode('$s') as Map;
        final had = by['${m['meta']}'];
        if (had == null || ((had['at'] as num?) ?? 0) < ((m['at'] as num?) ?? 0)) by['${m['meta']}'] = m;
      } catch (_) {}
    }
    return by.values.map(jsonEncode).toList();
  }

  /// Both ways: what changed here goes up, what changed on the other device comes down (the later wins);
  /// Continue watching is put together from both. Null when done, else why not.
  Future<String?> sync() async {
    if (busy) return null;
    if (!await _fresh()) return signedIn ? 'Sign in again: the session ended.' : null;
    busy = true;
    said = null;
    notifyListeners();
    try {
      final p = await SharedPreferences.getInstance();
      final r = await http.get(Uri.parse('$lumenServer/rest/v1/lumen_state?select=key,value,updated_at'), headers: _auth).timeout(const Duration(seconds: 20));
      if (r.statusCode >= 300) return said = 'The Lumen server didn\'t answer (${r.statusCode}).';
      final remote = <String, Map>{for (final x in jsonDecode(r.body) as List) '${x['key']}': x as Map};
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
      final local = await _parts();
      final up = <Map<String, dynamic>>[
        {'key': 'device:$id', 'value': {'name': deviceName, 'kind': 'phone', 'at': DateTime.now().millisecondsSinceEpoch}},
      ];
      var changed = false;
      for (final e in local.entries) {
        final mine = jsonEncode(e.value);
        final last = p.getString('sync_sent:${e.key}');
        final theirs = remote[e.key];
        if (e.key == 'progress') {
          final merged = _merge(e.value as List, (theirs?['value'] as List?) ?? []);
          if (jsonEncode(merged) != mine) {
            await p.setStringList('progress', merged);
            changed = true;
          }
          if (theirs == null || jsonEncode(merged) != jsonEncode(theirs['value'])) up.add({'key': 'progress', 'value': merged});
          await p.setString('sync_sent:progress', jsonEncode(merged));
          continue;
        }
        final iChanged = last != mine;
        final theyChanged = theirs != null && jsonEncode(theirs['value']) != last;
        if (theirs != null && theyChanged && !iChanged) {
          await _apply(e.key, theirs['value']);
          await p.setString('sync_sent:${e.key}', jsonEncode(theirs['value']));
          changed = true;
        } else if (iChanged || theirs == null) {
          up.add({'key': e.key, 'value': e.value});
          await p.setString('sync_sent:${e.key}', mine);
        }
      }
      // the Live TV lists, locked with the sync code
      final c = await code();
      if (c.length < 6 && remote['lists'] != null && Store.i.lists.isEmpty) {
        said = 'Your lists are on the server, locked: type your sync code in Lumen account, then Sync now.';
      }
      if (c.length >= 6) {
        final theirs = remote['lists'];
        final mine = jsonEncode(Store.i.lists);
        final last = p.getString('sync_sent:lists');
        if (theirs != null && ((jsonEncode(theirs['value']) != p.getString('sync_got:lists') && last == mine) || Store.i.lists.isEmpty)) {
          final plain = await _unlock(theirs['value'] as Map, c);
          final none = plain != null && (jsonDecode(plain) as List).isEmpty;
          if (none) {
            // an empty list from the other device never takes these away
            await p.setString('sync_got:lists', jsonEncode(theirs['value']));
          } else if (plain == null) {
            said = 'Your lists on the server are locked with another sync code. Type the same code as on your other device.';
          } else {
            await Store.i.setLists((jsonDecode(plain) as List).map((e) => Map<String, dynamic>.from(e as Map)).toList());
            await p.setString('sync_sent:lists', plain);
            await p.setString('sync_got:lists', jsonEncode(theirs['value']));
            changed = true;
          }
        } else if (last != mine && Store.i.lists.isNotEmpty) {
          // what's taken off here stays on the account for the other devices: theirs and these together,
          // these winning where they're the same list (an edit goes up)
          var both = Store.i.lists;
          if (theirs != null) {
            final plain = await _unlock(theirs['value'] as Map, c);
            if (plain != null) {
              String id(Map l) => '${l['url']}|${l['user']}';
              final mineIds = both.map(id).toSet();
              final removed = ((jsonDecode(last ?? '[]') as List).cast<Map>()).map(id).toSet().difference(mineIds);
              both = [
                ...both,
                for (final l in (jsonDecode(plain) as List).cast<Map>())
                  if (!mineIds.contains(id(l)) && !removed.contains(id(l)) || removed.contains(id(l))) Map<String, dynamic>.from(l),
              ];
              // (a list taken off here is kept for the others too)
              final seen = <String>{};
              both = [for (final l in both) if (seen.add(id(l))) l];
            }
          }
          final locked = await _lock(jsonEncode(both), c);
          up.add({'key': 'lists', 'value': locked});
          await p.setString('sync_sent:lists', mine);
          await p.setString('sync_got:lists', jsonEncode(locked));
        }
      }
      if (up.isNotEmpty) {
        final w = await http
            .post(Uri.parse('$lumenServer/rest/v1/lumen_state?on_conflict=user_id,key'),
                headers: {..._auth, 'Prefer': 'resolution=merge-duplicates,return=minimal'},
                body: jsonEncode([for (final x in up) {...x, 'updated_at': DateTime.now().toUtc().toIso8601String()}]))
            .timeout(const Duration(seconds: 20));
        if (w.statusCode >= 300) return said = 'The Lumen server didn\'t keep the changes (${w.statusCode}).';
      }
      if (changed) {
        await Store.i.load();
        await AppPrefs.i.load();
        AppPrefs.i.touch();
        await Sports.i.reread();
        await ChannelPrefs.i.load();
        await Guides.i.load();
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
