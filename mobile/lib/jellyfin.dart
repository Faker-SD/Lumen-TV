import 'dart:async';
import 'dart:convert';
import 'dart:math';

import 'package:flutter/foundation.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:http/http.dart' as http;
import 'package:shared_preferences/shared_preferences.dart';

import 'store.dart';

// Jellyfin (the owner, 2026-12-08: "as other apps offer it"): your own server of films and series, signed in with
// its username and password once. The password is never kept: only the key Jellyfin hands back, in the Keychain.
// Films and series show in Movies, play in Lumen's player, and how far you got goes back to the server.

class JfItem {
  final Map<String, dynamic> j;
  JfItem(this.j);
  String get id => '${j['Id'] ?? ''}';
  String get name => '${j['Name'] ?? ''}';
  String get type => '${j['Type'] ?? ''}';
  bool get isSeries => type == 'Series';
  bool get isEpisode => type == 'Episode';
  bool get isFolder => j['IsFolder'] == true && !isSeries;
  String get year => j['ProductionYear'] == null ? '' : '${j['ProductionYear']}';
  String get overview => '${j['Overview'] ?? ''}';
  String get rating => j['CommunityRating'] is num ? (j['CommunityRating'] as num).toStringAsFixed(1) : '';
  List<String> get genres => ((j['Genres'] ?? const []) as List).map((e) => '$e').toList();
  String get seriesId => '${j['SeriesId'] ?? ''}';
  String get seriesName => '${j['SeriesName'] ?? ''}';
  int get season => (j['ParentIndexNumber'] as num?)?.toInt() ?? 0;
  int get episode => (j['IndexNumber'] as num?)?.toInt() ?? 0;
  int get runMs => ((j['RunTimeTicks'] as num?) ?? 0) ~/ 10000;
  Map get _user => (j['UserData'] as Map?) ?? const {};
  int get posMs => ((_user['PlaybackPositionTicks'] as num?) ?? 0) ~/ 10000;
  bool get played => _user['Played'] == true;
  String get minutes {
    final m = runMs ~/ 60000;
    return m <= 0 ? '' : m >= 60 ? '${m ~/ 60}h ${m % 60}m' : '${m}m';
  }

  /// "S2 E5" for an episode.
  String get se => isEpisode ? 'S$season E$episode' : '';
}

class Jellyfin extends ChangeNotifier {
  Jellyfin._();
  static final Jellyfin i = Jellyfin._();
  static const _keys = FlutterSecureStorage();

  /// The server's address, its name, who signed in; the key is only in memory and the Keychain.
  String server = '', serverName = '', user = '', userId = '';
  String _token = '';
  String _device = '';
  bool get on => server.isNotEmpty && _token.isNotEmpty && userId.isNotEmpty;

  Future<void> load() async {
    try {
      final s = await _keys.read(key: 'jellyfin');
      if (s != null) {
        final j = jsonDecode(s) as Map;
        server = '${j['server'] ?? ''}';
        serverName = '${j['name'] ?? ''}';
        user = '${j['user'] ?? ''}';
        userId = '${j['userId'] ?? ''}';
        _token = '${j['token'] ?? ''}';
      }
    } catch (_) {}
    final p = await SharedPreferences.getInstance();
    _device = p.getString('jf_device') ?? '';
    if (_device.isEmpty) {
      final r = Random.secure();
      _device = List.generate(16, (_) => r.nextInt(256).toRadixString(16).padLeft(2, '0')).join();
      await p.setString('jf_device', _device);
    }
    // what's watched in Lumen goes back to the server
    Store.onSave = _report;
    notifyListeners();
  }

  Map<String, String> get _head => {
        'Accept': 'application/json',
        'Content-Type': 'application/json',
        'Authorization': _auth,
        // Emby reads the same line under its own name (the owner, 2026-12-23: Jellyfin or Emby)
        'X-Emby-Authorization': _auth,
      };
  String get _auth => 'MediaBrowser Client="Lumen", Device="Lumen Mobile", DeviceId="$_device", Version="2.0"${_token.isEmpty ? '' : ', Token="$_token"'}';

  /// The ways an address can be meant: as written, with http://, and with Jellyfin's usual port 8096.
  static List<String> _tries(String typed) {
    var t = typed.trim();
    while (t.endsWith('/')) {
      t = t.substring(0, t.length - 1);
    }
    if (t.isEmpty) return const [];
    if (t.startsWith('http://') || t.startsWith('https://')) {
      final u = Uri.tryParse(t);
      return [t, if (u != null && !u.hasPort && u.scheme == 'http') '$t:8096'];
    }
    final hasPort = RegExp(r':\d+$').hasMatch(t.split('/').first);
    return ['http://$t', if (!hasPort) 'http://$t:8096', 'https://$t'];
  }

  /// Signs in. Null when it worked; else what went wrong, in plain words (never the server's own text).
  Future<String?> signIn(String address, String name, String password) async {
    String? found, title;
    for (final a in _tries(address)) {
      try {
        final r = await http.get(Uri.parse('$a/System/Info/Public'), headers: _head).timeout(const Duration(seconds: 8));
        if (r.statusCode != 200) continue;
        final j = jsonDecode(r.body);
        if (j is Map && j['Id'] != null) {
          found = a;
          title = '${j['ServerName'] ?? 'Jellyfin'}';
          break;
        }
      } catch (_) {}
    }
    if (found == null) {
      return 'Lumen couldn\'t reach a Jellyfin server at that address. Check the address, and that this phone is on the same Wi-Fi as the server (or that it can be reached from outside).';
    }
    try {
      final r = await http
          .post(Uri.parse('$found/Users/AuthenticateByName'), headers: _head, body: jsonEncode({'Username': name.trim(), 'Pw': password}))
          .timeout(const Duration(seconds: 15));
      if (r.statusCode == 401 || r.statusCode == 403) return 'The username or password is wrong.';
      if (r.statusCode != 200) return 'The server didn\'t let Lumen sign in. Try again in a moment.';
      final j = jsonDecode(r.body) as Map;
      final u = (j['User'] as Map?) ?? const {};
      _token = '${j['AccessToken'] ?? ''}';
      if (_token.isEmpty) return 'The server didn\'t let Lumen sign in. Try again in a moment.';
      server = found;
      serverName = title ?? 'Jellyfin';
      user = '${u['Name'] ?? name}';
      userId = '${u['Id'] ?? ''}';
      await _keys.write(key: 'jellyfin', value: jsonEncode({'server': server, 'name': serverName, 'user': user, 'userId': userId, 'token': _token}));
      notifyListeners();
      return null;
    } catch (_) {
      return 'The server stopped answering while signing in. Try again.';
    }
  }

  Future<void> signOut() async {
    if (on) {
      try {
        await http.post(Uri.parse('$server/Sessions/Logout'), headers: _head).timeout(const Duration(seconds: 6));
      } catch (_) {}
    }
    server = serverName = user = userId = _token = '';
    await _keys.delete(key: 'jellyfin');
    notifyListeners();
  }

  Future<dynamic> _get(String path, [Map<String, String>? q]) async {
    if (!on) return null;
    try {
      final r = await http.get(Uri.parse('$server$path').replace(queryParameters: q), headers: _head).timeout(const Duration(seconds: 15));
      if (r.statusCode == 401) return null;
      if (r.statusCode != 200) return null;
      return jsonDecode(r.body);
    } catch (_) {
      return null;
    }
  }

  static const _fields = 'Overview,Genres,ProductionYear,CommunityRating,RunTimeTicks,UserData,SeriesName,ParentIndexNumber,IndexNumber';

  List<JfItem> _items(dynamic j) {
    final l = j is Map ? j['Items'] : j;
    return l is List ? [for (final x in l) if (x is Map) JfItem(Map<String, dynamic>.from(x))] : const [];
  }

  /// Started and not finished, on the server (from any app).
  Future<List<JfItem>> resume() async =>
      _items(await _get('/Users/$userId/Items/Resume', {'Limit': '20', 'MediaTypes': 'Video', 'Fields': _fields, 'EnableUserData': 'true'}));

  /// The newest films or series added.
  Future<List<JfItem>> latest(String type) async =>
      _items(await _get('/Users/$userId/Items/Latest', {'IncludeItemTypes': type, 'Limit': '24', 'Fields': _fields, 'EnableUserData': 'true'}));

  /// The libraries (Movies, Shows, a home videos folder…).
  Future<List<JfItem>> views() async => _items(await _get('/Users/$userId/Views'));

  /// What's in a library, by name; a page at a time.
  Future<List<JfItem>> inside(String parentId, {int from = 0}) async => _items(await _get('/Users/$userId/Items', {
        'ParentId': parentId,
        'Recursive': 'true',
        'IncludeItemTypes': 'Movie,Series,Video',
        'SortBy': 'SortName',
        'SortOrder': 'Ascending',
        'StartIndex': '$from',
        'Limit': '60',
        'Fields': _fields,
        'EnableUserData': 'true',
      }));

  Future<List<JfItem>> seasons(String seriesId) async => _items(await _get('/Shows/$seriesId/Seasons', {'userId': userId}));

  Future<List<JfItem>> episodes(String seriesId, String seasonId) async =>
      _items(await _get('/Shows/$seriesId/Episodes', {'userId': userId, 'seasonId': seasonId, 'Fields': _fields, 'EnableUserData': 'true'}));

  Future<JfItem?> item(String id) async {
    final j = await _get('/Users/$userId/Items/$id', {'Fields': _fields});
    return j is Map ? JfItem(Map<String, dynamic>.from(j)) : null;
  }

  /// A picture of it (no key needed for pictures).
  String poster(JfItem t) => on ? '$server/Items/${t.isEpisode && t.j['ImageTags']?['Primary'] == null ? t.seriesId : t.id}/Images/Primary?maxHeight=450&quality=85' : '';
  String backdrop(JfItem t) => on ? '$server/Items/${t.isEpisode ? t.seriesId : t.id}/Images/Backdrop?maxWidth=1280&quality=80' : '';
  String still(JfItem t) => on ? '$server/Items/${t.id}/Images/Primary?maxWidth=640&quality=80' : '';

  /// The file to play, as it is (no converting on the server). It holds the key, so it's made only as it plays and
  /// never kept or written anywhere.
  String streamOf(String itemId) => '$server/Videos/$itemId/stream?static=true&api_key=$_token';

  static bool isJf(String metaId) => metaId.startsWith('jf:');

  // ---- how far you got, back to the server ----
  int _lastSent = 0;
  void _report(Progress p) {
    if (!on || !isJf(p.metaId) || p.videoId.isEmpty) return;
    final now = DateTime.now().millisecondsSinceEpoch;
    if (now - _lastSent < 10000 && !p.finished) return;
    _lastSent = now;
    // the episode's own id is the video; the next one waiting (from 0) isn't sent
    if (p.posMs <= 0 && p.durMs <= 0) return;
    final body = jsonEncode({'ItemId': p.videoId, 'PositionTicks': p.posMs * 10000, 'CanSeek': true, 'PlayMethod': 'DirectStream'});
    unawaited(http.post(Uri.parse('$server/Sessions/Playing/Stopped'), headers: _head, body: body).timeout(const Duration(seconds: 8)).then((_) {}, onError: (_) {}));
  }
}
