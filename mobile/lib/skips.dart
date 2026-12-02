import 'dart:convert';

import 'package:http/http.dart' as http;

/// One stretch to skip: intro, recap or outro, and where.
class SkipPart {
  final String kind;
  final Duration from, to;
  const SkipPart(this.kind, this.from, this.to);
  String get label => switch (kind) { 'intro' => 'Skip intro', 'recap' => 'Skip recap', _ => 'Skip outro' };
}

/// An episode's (or film's) intro, recap and outro from IntroDB (introdb.app), the community list Nuvio reads,
/// as on the TV. Only the IMDb number with the season and episode are sent; no key, no account.
class Skips {
  static final Map<String, List<SkipPart>> _kept = {};

  /// For "tt0108778:5:10" or "tt0108778"; empty when none are known or it couldn't ask.
  static Future<List<SkipPart>> of(String videoId) async {
    if (!videoId.startsWith('tt')) return const [];
    final k = _kept[videoId];
    if (k != null) return k;
    final b = videoId.split(':');
    final Uri url;
    if (b.length >= 3) {
      if (int.tryParse(b[1]) == null || int.tryParse(b[2]) == null) return const [];
      url = Uri.https('api.introdb.app', '/segments', {'imdb_id': b[0], 'season': b[1], 'episode': b[2]});
    } else {
      url = Uri.https('api.introdb.app', '/segments', {'imdb_id': b[0], 'is_movie': 'true'});
    }
    try {
      final r = await http.get(url).timeout(const Duration(seconds: 8));
      if (r.statusCode != 200) return const [];
      final o = jsonDecode(r.body);
      if (o is! Map) return const [];
      final out = <SkipPart>[];
      for (final kind in const ['recap', 'intro', 'outro']) {
        final s = o[kind];
        if (s is! Map) continue;
        int ms(String a, String sec) => s[a] is num ? (s[a] as num).toInt() : s[sec] is num ? ((s[sec] as num) * 1000).round() : -1;
        final a = ms('start_ms', 'start_sec'), z = ms('end_ms', 'end_sec');
        if (a >= 0 && z > a + 2000) out.add(SkipPart(kind, Duration(milliseconds: a), Duration(milliseconds: z)));
      }
      _kept[videoId] = out;
      return out;
    } catch (_) {
      return const [];
    }
  }
}
