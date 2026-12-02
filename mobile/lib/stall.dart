import 'dart:async';

import 'package:media_kit/media_kit.dart';

/// A live channel whose picture stopped (the owner's phone, 2026-12-02): the stream stalled with no
/// "loading" at all, and only the reload button brought it back. Each second the position is looked at;
/// still for 8 seconds while playing (15 while it says it's loading, or before it started), the channel
/// is opened again, as the reload button does. A pause of the owner's is never a stall; but a live channel
/// that stopped by itself (the provider closed it, and the player took that for the end and held the last
/// picture with Play showing: the owner's phone, 2026-12-02) opens again at once.
class StallWatch {
  StallWatch(this.player, this.reopen);
  final Player player;
  final void Function() reopen;
  Timer? _t;
  Duration _last = Duration.zero;
  DateTime _since = DateTime.now();
  StreamSubscription<bool>? _done;

  /// The owner pressed pause: only then is a still picture left alone. Set by the page's own play key.
  bool userPaused = false;

  /// The page's play key: play or pause, and whether the owner chose the pause.
  void toggle() {
    if (player.state.playing) {
      userPaused = true;
      player.pause();
    } else {
      userPaused = false;
      // stopped by itself, it is opened again, rather than played on from its stale end
      if (player.state.completed) {
        _again();
      } else {
        player.play();
      }
    }
  }

  void _again() {
    _since = DateTime.now();
    userPaused = false;
    reopen();
  }

  void start() {
    _t?.cancel();
    _since = DateTime.now();
    _last = player.state.position;
    _t = Timer.periodic(const Duration(seconds: 1), (_) => _check());
    _done?.cancel();
    // a live stream never ends: one that says it did was cut
    _done = player.stream.completed.listen((d) {
      if (d && !userPaused) _again();
    });
  }

  /// After a reopen of the page's own (a channel changed): the count starts over.
  void opened() {
    _since = DateTime.now();
    _last = Duration.zero;
    userPaused = false;
  }

  void _check() {
    final s = player.state;
    final pos = s.position;
    if (userPaused) {
      _since = DateTime.now();
      _last = pos;
      return;
    }
    if (s.completed) {
      _again();
      return;
    }
    if (!s.playing && !s.buffering) {
      // paused, and not by the owner: the player stopped by itself, 3 seconds and it opens again
      if (pos > Duration.zero && DateTime.now().difference(_since).inSeconds >= 3) _again();
      return;
    }
    if (pos != _last) {
      _last = pos;
      _since = DateTime.now();
      return;
    }
    final limit = s.buffering || pos == Duration.zero ? 15 : 8;
    if (DateTime.now().difference(_since).inSeconds >= limit) {
      _since = DateTime.now();
      reopen();
    }
  }

  void stop() {
    _done?.cancel();
    _t?.cancel();
    _t = null;
  }
}
