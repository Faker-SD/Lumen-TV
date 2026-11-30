import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:media_kit/media_kit.dart';
import 'package:media_kit_video/media_kit_video.dart';

import 'addons.dart';
import 'downloads.dart';
import 'store.dart';
import 'ui.dart';

/// The film player, as Vesper's: the title at the bottom left, the time over the line at the right,
/// a large Play, then subtitles, audio, the sources and the rest under "…".
class PlayerPage extends StatefulWidget {
  final Preview title;
  final String videoId, what;
  final List<Source> sources;
  final int startMs;
  final Episode? ep;
  /** A Live TV channel: no time line, nothing kept for Continue watching. */
  final bool live;
  const PlayerPage({super.key, required this.title, required this.videoId, required this.sources, this.what = '', this.startMs = 0, this.ep, this.live = false});
  @override
  State<PlayerPage> createState() => _PlayerPageState();
}

class _PlayerPageState extends State<PlayerPage> {
  late final Player player = Player(configuration: const PlayerConfiguration(bufferSize: 64 * 1024 * 1024));
  late final VideoController video = VideoController(player);
  int at = 0;
  bool shown = true, ready = false;
  Timer? hide;
  Duration pos = Duration.zero, dur = Duration.zero;
  bool playing = false;
  BoxFit fit = BoxFit.contain;
  final subs = <StreamSubscription>[];
  DateTime lastSave = DateTime.now();

  @override
  void initState() {
    super.initState();
    SystemChrome.setEnabledSystemUIMode(SystemUiMode.immersiveSticky);
    // films and channels sideways, as a TV
    SystemChrome.setPreferredOrientations([DeviceOrientation.landscapeLeft, DeviceOrientation.landscapeRight]);
    subs.add(player.stream.position.listen((p) {
      pos = p;
      if (mounted && shown) setState(() {});
      if (DateTime.now().difference(lastSave).inSeconds >= 10) _save();
    }));
    subs.add(player.stream.duration.listen((d) => setState(() => dur = d)));
    subs.add(player.stream.playing.listen((p) => setState(() => playing = p)));
    subs.add(player.stream.buffering.listen((b) {
      if (!b && !ready && mounted) setState(() => ready = true);
    }));
    subs.add(player.stream.error.listen((e) => _next()));
    _open(widget.startMs);
    _later();
  }

  void _open(int startMs) {
    final s = widget.sources[at];
    player.open(Media(s.url, httpHeaders: s.headers, start: Duration(milliseconds: startMs)));
  }

  /// This source failed: the next one, from where it was.
  void _next() {
    if (at + 1 >= widget.sources.length) return;
    at++;
    _open(pos.inMilliseconds);
  }

  void _save() {
    lastSave = DateTime.now();
    if (widget.live || dur.inMilliseconds <= 0) return;
    final t = widget.title;
    Store.i.save(Progress(
        metaId: t.id, type: t.type, videoId: widget.videoId, name: t.name, poster: t.poster, what: widget.what, posMs: pos.inMilliseconds, durMs: dur.inMilliseconds));
  }

  void _later() {
    hide?.cancel();
    hide = Timer(const Duration(seconds: 4), () {
      if (mounted && playing) setState(() => shown = false);
    });
  }

  void _tap() {
    setState(() => shown = !shown);
    if (shown) _later();
  }

  @override
  void dispose() {
    _save();
    hide?.cancel();
    for (final s in subs) {
      s.cancel();
    }
    player.dispose();
    SystemChrome.setEnabledSystemUIMode(SystemUiMode.edgeToEdge);
    SystemChrome.setPreferredOrientations([DeviceOrientation.portraitUp]);
    Future.delayed(const Duration(milliseconds: 800), () => SystemChrome.setPreferredOrientations(DeviceOrientation.values));
    super.dispose();
  }

  String _t(Duration d) {
    final h = d.inHours, m = d.inMinutes % 60, s = d.inSeconds % 60;
    String two(int v) => v.toString().padLeft(2, '0');
    return h > 0 ? '$h:${two(m)}:${two(s)}' : '${two(m)}:${two(s)}';
  }

  Future<void> _pick<T>(String title, List<T> items, String Function(T) label, T? chosen, void Function(T) use) async {
    final got = await showModalBottomSheet<T>(
      context: context,
      backgroundColor: const Color(0xF2161A24),
      builder: (c) => SafeArea(
        child: ListView(shrinkWrap: true, children: [
          Padding(padding: const EdgeInsets.all(16), child: Text(title, style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w700))),
          for (final it in items)
            ListTile(
              title: Text(label(it)),
              trailing: it == chosen ? const Icon(Icons.check_rounded) : null,
              onTap: () => Navigator.pop(c, it),
            ),
        ]),
      ),
    );
    if (got != null) use(got);
    _later();
  }

  void _subtitles() {
    final tracks = player.state.tracks.subtitle;
    _pick<SubtitleTrack>('Subtitles', tracks, (t) => t.id == 'no' ? 'Off' : t.id == 'auto' ? 'Automatic' : [t.title, t.language].whereType<String>().where((s) => s.isNotEmpty).join(' · '),
        player.state.track.subtitle, player.setSubtitleTrack);
  }

  void _audio() {
    final tracks = player.state.tracks.audio.where((t) => t.id != 'no').toList();
    _pick<AudioTrack>('Audio', tracks, (t) => t.id == 'auto' ? 'Automatic' : [t.title, t.language].whereType<String>().where((s) => s.isNotEmpty).join(' · '),
        player.state.track.audio, player.setAudioTrack);
  }

  void _sources() {
    _pick<int>('Sources', List.generate(widget.sources.length, (i) => i), (i) {
      final s = widget.sources[i];
      return [s.qualityLabel, s.size, s.addon].where((x) => x.isNotEmpty).join(' · ');
    }, at, (i) {
      at = i;
      _open(pos.inMilliseconds);
    });
  }

  void _more() {
    _pick<String>('More', const ['Download', 'Picture size', 'Speed'], (x) => x, null, (x) {
      if (x == 'Download') {
        Downloads.i.get(title: widget.title, videoId: widget.videoId, ep: widget.ep).then((err) {
          if (mounted) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(err ?? 'Downloading ${widget.title.name}')));
        });
      } else if (x == 'Picture size') {
        setState(() => fit = fit == BoxFit.contain ? BoxFit.cover : fit == BoxFit.cover ? BoxFit.fill : BoxFit.contain);
      } else {
        _pick<double>('Speed', const [0.5, 0.75, 1.0, 1.25, 1.5, 2.0], (r) => '${r}x', player.state.rate, player.setRate);
      }
    });
  }

  @override
  Widget build(BuildContext context) {
    final t = widget.title;
    final s = widget.sources[at];
    final cover = t.backdrop;
    return Scaffold(
      backgroundColor: Colors.black,
      body: GestureDetector(
        behavior: HitTestBehavior.opaque,
        onTap: _tap,
        onDoubleTapDown: widget.live ? null : (d) {
          final w = MediaQuery.of(context).size.width;
          player.seek(pos + Duration(seconds: d.localPosition.dx < w / 2 ? -10 : 10));
        },
        child: Stack(children: [
          Positioned.fill(child: Video(controller: video, controls: NoVideoControls, fit: fit)),
          // the title's picture and Loading till the film comes
          if (!ready)
            Positioned.fill(
              child: Stack(fit: StackFit.expand, children: [
                if (cover.isNotEmpty) Image.network(cover, fit: BoxFit.cover, errorBuilder: (_, __, ___) => const SizedBox()),
                Container(color: Colors.black54),
                const Center(child: Column(mainAxisSize: MainAxisSize.min, children: [CircularProgressIndicator(color: Colors.white), SizedBox(height: 12), Text('Loading')])),
              ]),
            ),
          if (shown) ...[
            Positioned(
              top: 0,
              left: 0,
              right: 0,
              child: SafeArea(
                child: Row(children: [
                  IconButton(icon: const Icon(Icons.arrow_back_rounded), onPressed: () => Navigator.pop(context)),
                  const Spacer(),
                  IconButton(icon: const Icon(Icons.close_rounded), onPressed: () => Navigator.pop(context)),
                ]),
              ),
            ),
            Positioned(
              left: 0,
              right: 0,
              bottom: 0,
              child: Container(
                decoration: const BoxDecoration(gradient: LinearGradient(begin: Alignment.bottomCenter, end: Alignment.topCenter, colors: [Color(0xE6000000), Color(0x00000000)])),
                padding: const EdgeInsets.fromLTRB(20, 60, 20, 12),
                child: SafeArea(
                  top: false,
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    Text(widget.what.isEmpty ? t.name : '${t.name}  ·  ${widget.what}', maxLines: 1, overflow: TextOverflow.ellipsis,
                        style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w700)),
                    Text([s.qualityLabel, s.addon].where((x) => x.isNotEmpty).join(' · '), style: const TextStyle(color: Ink2.soft, fontSize: 12)),
                    if (!widget.live) Align(alignment: Alignment.centerRight, child: Text('${_t(pos)} / ${_t(dur)}', style: const TextStyle(fontSize: 12))),
                    if (!widget.live) SliderTheme(
                      data: SliderTheme.of(context).copyWith(trackHeight: 3, thumbShape: const RoundSliderThumbShape(enabledThumbRadius: 6), overlayShape: SliderComponentShape.noOverlay),
                      child: Slider(
                        activeColor: Ink2.accent,
                        inactiveColor: Colors.white24,
                        value: dur.inMilliseconds > 0 ? pos.inMilliseconds.clamp(0, dur.inMilliseconds).toDouble() : 0,
                        max: dur.inMilliseconds > 0 ? dur.inMilliseconds.toDouble() : 1,
                        onChanged: (v) {
                          player.seek(Duration(milliseconds: v.round()));
                          _later();
                        },
                      ),
                    ),
                    const SizedBox(height: 8),
                    Row(children: [
                      Material(
                        color: Ink2.accent,
                        shape: const CircleBorder(),
                        child: InkWell(
                          customBorder: const CircleBorder(),
                          onTap: () {
                            player.playOrPause();
                            _later();
                          },
                          child: SizedBox(width: 50, height: 50, child: Icon(playing ? Icons.pause_rounded : Icons.play_arrow_rounded, color: Colors.black, size: 30)),
                        ),
                      ),
                      const SizedBox(width: 10),
                      if (!widget.live) IconButton(icon: const Icon(Icons.replay_10_rounded), onPressed: () => player.seek(pos - const Duration(seconds: 10))),
                      if (!widget.live) IconButton(icon: const Icon(Icons.forward_10_rounded), onPressed: () => player.seek(pos + const Duration(seconds: 10))),
                      IconButton(icon: const Icon(Icons.closed_caption_rounded), onPressed: _subtitles),
                      IconButton(icon: const Icon(Icons.graphic_eq_rounded), onPressed: _audio),
                      if (widget.sources.length > 1 && !widget.live) IconButton(icon: const Icon(Icons.cloud_queue_rounded), onPressed: _sources),
                      if (!widget.live) IconButton(icon: const Icon(Icons.more_horiz_rounded), onPressed: _more),
                    ]),
                  ]),
                ),
              ),
            ),
          ],
        ]),
      ),
    );
  }
}
