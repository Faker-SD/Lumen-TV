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
    // the sound comes apart from a video-only picture: the best M4A, for the speaker
    _sound[ytId] = only.isEmpty ? null : (m.audioOnly.where((s) => s.container == StreamContainer.mp4).toList()..sort((a, b) => b.bitrate.bitsPerSecond.compareTo(a.bitrate.bitsPerSecond))).firstOrNull?.url.toString();
    if (link != null) _found[ytId] = (link, DateTime.now());
    return link;
  } catch (_) {
    return null;
  } finally {
    yt.close();
  }
}

final _found = <String, (String, DateTime)>{};

/// Pages pushed over others: a trailer stops under the player and starts again on the way back.
final routeWatch = RouteObserver<ModalRoute<void>>();
final _sound = <String, String?>{};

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

class _TrailerBackState extends State<TrailerBack> with RouteAware {
  Player? _player;
  VideoController? _video;
  bool _on = false, _loud = false;
  Timer? _wait;
  final _subs = <StreamSubscription>[];

  @override
  void initState() {
    super.initState();
    _start();
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    final r = ModalRoute.of(context);
    if (r != null) routeWatch.subscribe(this, r);
  }

  /// A film opened over the page: the trailer goes (its picture had gone blank on the way back, and it took
  /// the film's bandwidth: the owner, 2026-12-22), the title's picture shows.
  @override
  void didPushNext() => _stop();

  /// Back on the page: the trailer again, a moment later, over the picture.
  @override
  void didPopNext() => _start();

  void _stop() {
    _wait?.cancel();
    for (final s in _subs) {
      s.cancel();
    }
    _subs.clear();
    _player?.dispose();
    _player = null;
    _video = null;
    _loud = false;
    if (mounted) setState(() => _on = false);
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
      if (!mounted || link == null || _player != null || !(ModalRoute.of(context)?.isCurrent ?? true)) return;
      final p = Player();
      _player = p;
      _video = VideoController(p);
      await p.setVolume(0);
      _subs.add(p.stream.width.listen((w) {
        if ((w ?? 0) > 0 && mounted && !_on) setState(() => _on = true);
      }));
      // played once: at its end the title's picture comes back (the owner, 2026-12-26; it started over before)
      _subs.add(p.stream.completed.listen((over) {
        if (!over || !mounted || _player != p || !_on) return;
        setState(() => _on = false);
        _wait = Timer(const Duration(milliseconds: 600), () {
          if (mounted && _player == p) _stop();
        });
      }));
      await p.open(Media(link));
      // its sound beside it, muted until the speaker is pressed (the owner, 2026-12-03)
      final snd = _sound[id];
      if (snd != null) await p.setAudioTrack(AudioTrack.uri(snd));
      if (mounted) setState(() {});
    });
  }

  @override
  void dispose() {
    routeWatch.unsubscribe(this);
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
        // the speaker: the trailer's sound on and off
        if (_video != null && _on)
          Positioned(
            right: 16,
            bottom: 16,
            child: Material(
              color: const Color(0x99000000),
              shape: const CircleBorder(),
              child: IconButton(
                icon: Icon(_loud ? Icons.volume_up_rounded : Icons.volume_off_rounded, color: Colors.white),
                tooltip: _loud ? 'Mute' : 'Sound on',
                onPressed: () {
                  setState(() => _loud = !_loud);
                  _player?.setVolume(_loud ? 100 : 0);
                },
              ),
            ),
          ),
      ]);
}
