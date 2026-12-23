import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;
import 'package:url_launcher/url_launcher.dart';

import 'prefs.dart';
import 'sports_brain.dart';
import 'net_image.dart';

class Clip {
  final String id, title, channel, thumb;
  Clip(this.id, this.title, this.channel, this.thumb);
}

final Map<String, List<Clip>> _kept = {};

/// A finished game's highlights from YouTube, with the owner's own key; null when there's no key, [] when none found.
Future<List<Clip>?> highlightsOf(Game g) async {
  final key = AppPrefs.i.youtubeKey;
  if (key.isEmpty) return null;
  if (_kept.containsKey(g.id)) return _kept[g.id];
  final after = DateTime.fromMillisecondsSinceEpoch(g.startMs > 0 ? g.startMs : DateTime.now().millisecondsSinceEpoch - 86400000).toUtc().toIso8601String();
  final q = '${g.home} vs ${g.away} highlights';
  final u = Uri.https('www.googleapis.com', '/youtube/v3/search',
      {'part': 'snippet', 'type': 'video', 'maxResults': '8', 'order': 'relevance', 'q': q, 'publishedAfter': after, 'key': key});
  final r = await http.get(u).timeout(const Duration(seconds: 15));
  if (r.statusCode != 200) throw Exception('youtube');
  final j = jsonDecode(utf8.decode(r.bodyBytes));
  final out = <Clip>[];
  for (final it in (j is Map ? (j['items'] ?? []) : []) as List) {
    final id = '${it['id']?['videoId'] ?? ''}';
    final sn = it['snippet'] ?? {};
    if (id.isEmpty) continue;
    final title = '${sn['title'] ?? ''}'.replaceAll('&amp;', '&').replaceAll('&#39;', "'").replaceAll('&quot;', '"');
    out.add(Clip(id, title, '${sn['channelTitle'] ?? ''}', '${sn['thumbnails']?['high']?['url'] ?? sn['thumbnails']?['medium']?['url'] ?? ''}'));
  }
  _kept[g.id] = out;
  return out;
}

/// The highlights row of a finished game; a word on the key when there's none.
class Highlights extends StatefulWidget {
  final Game g;
  const Highlights(this.g, {super.key});
  @override
  State<Highlights> createState() => _HighlightsState();
}

class _HighlightsState extends State<Highlights> {
  late Future<List<Clip>?> clips = highlightsOf(widget.g);

  @override
  Widget build(BuildContext context) {
    return FutureBuilder<List<Clip>?>(
      future: clips,
      builder: (context, s) {
        Widget note(String t) => Padding(padding: const EdgeInsets.fromLTRB(20, 4, 20, 14), child: Text(t, style: const TextStyle(color: Colors.white54)));
        if (s.connectionState != ConnectionState.done) {
          return const Padding(padding: EdgeInsets.all(16), child: Center(child: CircularProgressIndicator()));
        }
        if (s.hasError) return note('YouTube didn\'t answer. Check your key in Settings → Sports → Highlights.');
        final l = s.data;
        if (l == null) return note('Highlights: add your own YouTube key in Settings → Sports → Highlights.');
        if (l.isEmpty) return note('No highlights on YouTube yet.');
        return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          const Padding(padding: EdgeInsets.fromLTRB(20, 4, 20, 10), child: Text('Highlights', style: TextStyle(fontSize: 21, fontWeight: FontWeight.w700))),
          SizedBox(
            height: 196,
            child: ListView.separated(
              scrollDirection: Axis.horizontal,
              padding: const EdgeInsets.symmetric(horizontal: 16),
              itemCount: l.length,
              separatorBuilder: (_, __) => const SizedBox(width: 12),
              itemBuilder: (c, k) => GestureDetector(
                onTap: () => launchUrl(Uri.parse('https://www.youtube.com/watch?v=${l[k].id}'), mode: LaunchMode.inAppBrowserView),
                child: SizedBox(
                  width: 240,
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    ClipRRect(
                      borderRadius: BorderRadius.circular(12),
                      child: Stack(alignment: Alignment.center, children: [
                        netImage(l[k].thumb, width: 240, height: 135, fit: BoxFit.cover, errorBuilder: (_, __, ___) => Container(width: 240, height: 135, color: Colors.white10)),
                        const Icon(Icons.play_circle_fill_rounded, size: 44, color: Colors.white),
                      ]),
                    ),
                    const SizedBox(height: 6),
                    Text(l[k].title, maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w600, fontSize: 13.5)),
                  ]),
                ),
              ),
            ),
          ),
          const SizedBox(height: 10),
        ]);
      },
    );
  }
}


/// Where a finished game's picture would be: its best highlight, "Tap to watch the highlights"; a word on the key without one.
class HighlightBox extends StatefulWidget {
  final Game g;
  const HighlightBox(this.g, {super.key});
  @override
  State<HighlightBox> createState() => _HighlightBoxState();
}

class _HighlightBoxState extends State<HighlightBox> {
  late Future<List<Clip>?> clips = highlightsOf(widget.g);
  @override
  Widget build(BuildContext context) => FutureBuilder<List<Clip>?>(
        future: clips,
        builder: (context, s) {
          Widget word(String t) => Center(
                  child: Padding(
                padding: const EdgeInsets.all(24),
                child: Column(mainAxisSize: MainAxisSize.min, children: [
                  const Icon(Icons.smart_display_rounded, size: 44, color: Colors.white38),
                  const SizedBox(height: 10),
                  Text(t, textAlign: TextAlign.center, style: const TextStyle(color: Colors.white70)),
                ]),
              ));
          if (s.connectionState != ConnectionState.done) return const Center(child: CircularProgressIndicator());
          if (s.hasError) return word('YouTube didn\'t answer. Check your key in Settings → Sports → Highlights.');
          final l = s.data;
          if (l == null) return word('Full time. For the highlights here, add your YouTube key in Settings → Sports → Highlights.');
          if (l.isEmpty) return word('Full time. No highlights on YouTube yet.');
          final c = l.first;
          return GestureDetector(
            onTap: () => launchUrl(Uri.parse('https://www.youtube.com/watch?v=${c.id}'), mode: LaunchMode.inAppBrowserView),
            child: Stack(fit: StackFit.expand, children: [
              netImage(c.thumb, fit: BoxFit.cover, errorBuilder: (_, __, ___) => Container(color: Colors.black)),
              Container(color: Colors.black45),
              Center(
                child: Column(mainAxisSize: MainAxisSize.min, children: [
                  const Icon(Icons.play_circle_fill_rounded, size: 64, color: Colors.white),
                  const SizedBox(height: 8),
                  const Text('Tap to watch the highlights', style: TextStyle(fontWeight: FontWeight.w700, fontSize: 17)),
                  Padding(
                    padding: const EdgeInsets.fromLTRB(24, 4, 24, 0),
                    child: Text(c.title, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Colors.white70, fontSize: 13)),
                  ),
                ]),
              ),
            ]),
          );
        },
      );
}
