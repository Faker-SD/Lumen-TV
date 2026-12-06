import 'dart:io';

import 'package:http/http.dart' as http;
import 'package:path_provider/path_provider.dart';

/// Pictures kept on the device for what's downloaded, so they show offline too (the owner, 2026-12-05).
class PosterCache {
  static String? _dir;

  static Future<void> start() async {
    try {
      final d = Directory('${(await getApplicationSupportDirectory()).path}/posters');
      if (!d.existsSync()) d.createSync(recursive: true);
      _dir = d.path;
    } catch (_) {}
  }

  static String _name(String url) {
    var h = 0;
    for (final c in url.codeUnits) {
      h = (h * 31 + c) & 0x7fffffff;
    }
    return '$h-${url.length}.img';
  }

  /// The kept copy's path, or null (and then it's fetched for next time).
  static String? local(String url) {
    final d = _dir;
    if (d == null || !url.startsWith('http')) return null;
    final f = File('$d/${_name(url)}');
    if (f.existsSync() && f.lengthSync() > 0) return f.path;
    _fetch(url, f);
    return null;
  }

  static final Set<String> _going = {};

  static Future<void> _fetch(String url, File f) async {
    if (!_going.add(url)) return;
    try {
      final r = await http.get(Uri.parse(url)).timeout(const Duration(seconds: 20));
      if (r.statusCode == 200 && r.bodyBytes.isNotEmpty) await f.writeAsBytes(r.bodyBytes);
    } catch (_) {
    } finally {
      _going.remove(url);
    }
  }
}
