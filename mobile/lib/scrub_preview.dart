import 'dart:async';
import 'dart:typed_data';

import 'package:flutter/material.dart';
import 'package:media_kit/media_kit.dart';
import 'package:media_kit_video/media_kit_video.dart';

/// A small picture of the place the finger is on while the time line is dragged (the owner, 2026-12-23: as
/// other apps show it). A second player, muted, paused and small, open only while dragging and a little
/// after; one move at a time, only the newest made. Nothing about it is kept or logged.
class ScrubPeek {
  ScrubPeek(this.url);
  final String url;
  Player? _p;
  VideoController? _c;
  bool _ready = false, _moving = false, _gone = false;
  Duration? _next;
  Timer? _close;
  final shown = ValueNotifier<bool>(false);
  /// The place's picture, taken from the quiet player (its own screen can stay on its first picture while paused).
  final pic = ValueNotifier<Uint8List?>(null);

  Future<void> _open(Duration at) async {
    final p = _p = Player(configuration: const PlayerConfiguration(muted: true, bufferSize: 2 * 1048576));
    _c = VideoController(p, configuration: const VideoControllerConfiguration(width: 240, height: 135));
    final mpv = p.platform;
    if (mpv is NativePlayer) {
      for (final (k, v) in [('aid', 'no'), ('sid', 'no'), ('hr-seek', 'no'), ('vd-lavc-skiploopfilter', 'all'), ('vd-lavc-fast', 'yes'), ('demuxer-readahead-secs', '1'), ('cache-secs', '2'), ('vf', 'scale=240:-2')]) {
        await mpv.setProperty(k, v);
      }
    }
    if (_gone) return;
    await p.open(Media(url, start: at), play: false);
    _ready = true;
    shown.value = true;
    _next ??= at;
    if (!_moving) unawaited(_move());
  }

  /// The picture moved to [at].
  void aim(Duration at) {
    _close?.cancel();
    if (_p == null) {
      unawaited(_open(at).catchError((Object _) {}));
      return;
    }
    if (!_ready) return;
    _next = at;
    if (!_moving) unawaited(_move());
  }

  Future<void> _move() async {
    _moving = true;
    while (_next != null && !_gone) {
      final to = _next!;
      _next = null;
      try {
        await _p!.seek(to);
        await Future<void>.delayed(const Duration(milliseconds: 250));
        if (_next != null || _p == null) continue;
        final b = await _p!.screenshot(format: 'image/jpeg');
        if (b != null && b.isNotEmpty) pic.value = b;
      } catch (_) {
        break;
      }
    }
    _moving = false;
  }

  /// The finger let go: closed a little after, so a second drag right away is quick.
  void rest() {
    _close?.cancel();
    _close = Timer(const Duration(seconds: 15), _shut);
  }

  void _shut() {
    final p = _p;
    _p = null;
    _c = null;
    _ready = false;
    shown.value = false;
    if (p != null) unawaited(p.dispose());
  }

  Widget view() => _c == null
      ? const SizedBox.shrink()
      : Stack(fit: StackFit.expand, children: [
          Video(controller: _c!, controls: NoVideoControls, fit: BoxFit.cover, fill: Colors.black),
          ValueListenableBuilder<Uint8List?>(valueListenable: pic, builder: (_, b, __) => b == null ? const SizedBox.shrink() : Image.memory(b, fit: BoxFit.cover, gaplessPlayback: true)),
        ]);

  void dispose() {
    _gone = true;
    _close?.cancel();
    _shut();
    shown.dispose();
    pic.dispose();
  }
}
