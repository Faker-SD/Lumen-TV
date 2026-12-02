import 'dart:async';

import 'package:media_kit/media_kit.dart';

/// A live channel whose picture stopped (the owner's phone, 2026-12-02): the stream stalled with no
/// "loading" at all, and only the reload button brought it back. Each second the position is looked at;
/// still for 8 seconds while playing (15 while it says it's loading, or before it started), the channel
/// is opened again, as the reload button does. A pause of the owner's is never a stall.
class StallWatch {
  StallWatch(this.player, this.reopen);
  final Player player;
  final void Function() reopen;
  Timer? _t;
  Duration _last = Duration.zero;
  DateTime _since = DateTime.now();

  void start() {
    _t?.cancel();
    _since = DateTime.now();
    _last = player.state.position;
    _t = Timer.periodic(const Duration(seconds: 1), (_) => _check());
  }

  /// After a reopen of the page's own (a channel changed): the count starts over.
  void opened() {
    _since = DateTime.now();
    _last = Duration.zero;
  }

  void _check() {
    final s = player.state;
    final pos = s.position;
    if (!s.playing && !s.buffering) {
      _since = DateTime.now();
      _last = pos;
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
    _t?.cancel();
    _t = null;
  }
}
