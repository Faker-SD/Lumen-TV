import 'dart:async';

import 'package:flutter/material.dart';
import 'package:media_kit/media_kit.dart';
import 'package:media_kit_video/media_kit_video.dart';
import 'package:youtube_explode_dart/youtube_explode_dart.dart' hide Video;

/// A title's YouTube trailer as a link Lumen's own player plays, as Nuvio's (the owner, 2026-12-03): only
/// the picture (it plays muted), the sharpest MP4 up to 1080p, else one with sound. Null when YouTube gives none.
Future<String?> trailerLink(String ytId) async {
  final had = _found[ytId];
  if (had != null && DateTime.now().difference(had.$2).inMinutes < 60) return had.$1;
  final yt = YoutubeExplode();
  try {
    final m = await yt.videos.streams.getManifest(ytId).timeout(const Duration(seconds: 15));
    final only = m.videoOnly.where((s) => s.container == StreamContainer.mp4 && s.videoResolution.height <= 1080).toList()
      ..sort((a, b) => b.videoResolution.height - a.videoResolution.height);
    final link = only.isNotEmpty ? only.first.url.toString() : m.muxed.isNotEmpty ? m.muxed.withHighestBitrate().url.toString() : null;
    if (link != null) _found[ytId] = (link, DateTime.now());
    return link;
  } catch (_) {
    return null;
  } finally {
    yt.close();
  }
}

final _found = <String, (String, DateTime)>{};

/// The trailer over [child] (the title's picture), muted, a moment after the page opens; the picture stays
/// when there's none, and comes back when it ends.
class TrailerBack extends StatefulWidget {
  const TrailerBack({super.key, required this.ytId, required this.child, this.after = const Duration(milliseconds: 1600)});
  final String? ytId;
  final Widget child;
  final Duration after;

  @override
  State<TrailerBack> createState() => _TrailerBackState();
}

class _TrailerBackState extends State<TrailerBack> {
  Player? _player;
  VideoController? _video;
  bool _on = false;
  Timer? _wait;
  final _subs = <StreamSubscription>[];

  @override
  void initState() {
    super.initState();
    _start();
  }

  @override
  void didUpdateWidget(TrailerBack old) {
    super.didUpdateWidget(old);
    if (old.ytId != widget.ytId) _start();
  }

  void _start() {
    _wait?.cancel();
    final id = widget.ytId;
    if (id == null || id.isEmpty || _player != null) return;
    _wait = Timer(widget.after, () async {
      final link = await trailerLink(id);
      if (!mounted || link == null) return;
      final p = Player();
      _player = p;
      _video = VideoController(p);
      await p.setVolume(0);
      _subs.add(p.stream.width.listen((w) {
        if ((w ?? 0) > 0 && mounted && !_on) setState(() => _on = true);
      }));
      _subs.add(p.stream.completed.listen((done) {
        if (done && mounted) setState(() => _on = false);
      }));
      await p.open(Media(link));
      if (mounted) setState(() {});
    });
  }

  @override
  void dispose() {
    _wait?.cancel();
    for (final s in _subs) {
      s.cancel();
    }
    _player?.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => Stack(fit: StackFit.expand, children: [
        widget.child,
        if (_video != null)
          AnimatedOpacity(
            opacity: _on ? 1 : 0,
            duration: const Duration(milliseconds: 500),
            child: IgnorePointer(child: Video(controller: _video!, controls: NoVideoControls, fit: BoxFit.cover)),
          ),
      ]);
}
