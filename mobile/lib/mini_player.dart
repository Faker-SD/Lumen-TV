import 'dart:async';
import 'dart:io' show Platform;

import 'package:flutter/material.dart';
import 'package:media_kit/media_kit.dart';
import 'package:media_kit_video/media_kit_video.dart';
import 'package:lumen_cast/lumen_cast.dart';

import 'ui.dart';

/// A player closed with the back key goes on in a small window over Lumen, in a corner, as YouTube's (the owner,
/// 2026-12-12): dragged to any corner, tapped for the full player again where it was, ✕ to stop it. Another
/// player opening stops it.
class MiniPlay extends ChangeNotifier {
  static final i = MiniPlay._();
  MiniPlay._();

  Player? player;
  VideoController? video;
  String title = '';
  bool live = false;

  /// The full player again, from where it is now.
  Widget Function(Duration at)? _again;

  /// Which corner: 0 bottom right, 1 bottom left, 2 top right, 3 top left.
  int corner = 0;

  void show({required Player p, required VideoController v, required String title, required bool live, required Widget Function(Duration at) again}) {
    final old = player;
    player = p;
    video = v;
    this.title = title;
    this.live = live;
    _again = again;
    if (old != null && old != p) old.dispose();
    notifyListeners();
  }

  /// Stopped and gone.
  Future<void> close() async {
    final p = player;
    if (p == null) return;
    player = null;
    video = null;
    _again = null;
    notifyListeners();
    await p.dispose();
  }

  /// The full player again, where it was.
  Future<void> open() async {
    final p = player, b = _again;
    if (p == null || b == null) return;
    final at = p.state.position;
    await close();
    lumenNav.currentState?.push(MaterialPageRoute(builder: (_) => b(at)));
  }
}

/// iOS's own small window, over everything, Lumen closed or not (the owner, 2026-12-12): [url] plays in iOS's
/// player from [start]; its ↗ brings Lumen's player back there ([again]). True when it started.
Future<bool> toSystemPip(BuildContext context, {required String url, Map<String, String> headers = const {}, Duration start = Duration.zero, required Widget Function(Duration at) again}) async {
  final ok = await LumenCast.pip(url, headers: headers, start: start.inMilliseconds / 1000);
  void say(String t) {
    final c = lumenNav.currentContext;
    if (c != null) ScaffoldMessenger.maybeOf(c)?.showSnackBar(SnackBar(content: Text(t)));
  }

  if (!ok) {
    say('Picture in picture can\'t start on this phone.');
    return false;
  }
  LumenCast.onPipBack = (pos) {
    LumenCast.pipStop();
    lumenNav.currentState?.push(MaterialPageRoute(builder: (_) => again(Duration(milliseconds: (pos * 1000).round()))));
  };
  LumenCast.onPipFailed = () => say('iOS\'s player can\'t open this one in a small window. Lumen\'s own small window can: close the player with the back key.');
  return true;
}

/// The small window, over every page, while [MiniPlay] has a player.
class MiniPlayer extends StatefulWidget {
  const MiniPlayer({super.key});
  @override
  State<MiniPlayer> createState() => _MiniPlayerState();
}

class _MiniPlayerState extends State<MiniPlayer> {
  Offset? drag;

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: MiniPlay.i,
        builder: (context, _) {
          final m = MiniPlay.i;
          final v = m.video, p = m.player;
          if (v == null || p == null) return const SizedBox.shrink();
          final size = MediaQuery.sizeOf(context);
          final pad = MediaQuery.paddingOf(context);
          final w = (size.shortestSide * 0.52).clamp(170.0, 300.0), h = w * 9 / 16;
          const edge = 12.0;
          final right = m.corner == 0 || m.corner == 2, bottom = m.corner < 2;
          // over the bottom bar's height at the bottom
          final x = right ? size.width - w - edge : edge;
          final y = bottom ? size.height - h - pad.bottom - 104 : pad.top + 56;
          final at = drag ?? Offset(x, y);
          return Stack(children: [
            AnimatedPositioned(
              duration: drag == null ? const Duration(milliseconds: 220) : Duration.zero,
              curve: Curves.easeOut,
              left: at.dx,
              top: at.dy,
              width: w,
              height: h,
              child: GestureDetector(
                onTap: m.open,
                onPanUpdate: (d) => setState(() => drag = (drag ?? Offset(x, y)) + d.delta),
                onPanEnd: (_) {
                  final c = (drag ?? Offset(x, y)) + Offset(w / 2, h / 2);
                  setState(() {
                    m.corner = (c.dy > size.height / 2 ? 0 : 2) + (c.dx > size.width / 2 ? 0 : 1);
                    drag = null;
                  });
                },
                child: Material(
                  color: Colors.black,
                  elevation: 12,
                  borderRadius: BorderRadius.circular(14),
                  clipBehavior: Clip.antiAlias,
                  child: Stack(children: [
                    Positioned.fill(child: IgnorePointer(child: Video(controller: v, controls: NoVideoControls, fill: Colors.black))),
                    // play/pause and close, small, over the picture
                    Positioned(
                      right: 4,
                      top: 4,
                      child: Row(children: [
                        StreamBuilder<bool>(
                          stream: p.stream.playing,
                          initialData: p.state.playing,
                          builder: (c, s) => _key(s.data == true ? Icons.pause_rounded : Icons.play_arrow_rounded, p.playOrPause),
                        ),
                        const SizedBox(width: 4),
                        _key(Icons.close_rounded, m.close),
                      ]),
                    ),
                  ]),
                ),
              ),
            ),
          ]);
        },
      );

  Widget _key(IconData i, VoidCallback tap) => Material(
        color: Colors.black54,
        shape: const CircleBorder(),
        child: InkWell(customBorder: const CircleBorder(), onTap: tap, child: Padding(padding: const EdgeInsets.all(5), child: Icon(i, size: 18, color: Colors.white))),
      );
}

/// Leaving Lumen with a player open: iOS's small window takes it by itself (the owner, 2026-12-13). A silent copy
/// waits beside Lumen's player; swiped home, [away] stops Lumen's, and coming back [back] plays it again, at the
/// small window's second for a film.
class AutoPip {
  AutoPip({required this.away, required this.back});
  final void Function() away;
  final void Function(double pos) back;
  bool inPip = false;
  AppLifecycleListener? _life;

  String _url = '';
  Map<String, String> _headers = const {};

  /// Closed: no longer armed, even by a source that answers after the player was gone (the owner, 2026-12-15: a
  /// game backed out of came up in the small window when Lumen was put away later).
  bool _dead = false, _armed = false;

  Player? _player;
  StreamSubscription<bool>? _plays;

  /// Paused, leaving Lumen opens no small window: it came up and played by itself (the owner, 2026-12-30). Not told
  /// once Lumen is out of sight, where its picture is stopped by iOS and not by anyone.
  void _follow() {
    final s = WidgetsBinding.instance.lifecycleState, p = _player;
    if (p == null || !_armed || _dead || inPip) return;
    if (s == AppLifecycleState.paused || s == AppLifecycleState.hidden || s == AppLifecycleState.detached) return;
    LumenCast.pipHold(!p.state.playing);
  }

  /// What it was armed for stopped: leaving Lumen opens no small window till it's armed again.
  void disarm() {
    if (!_armed) return;
    _armed = false;
    if (!inPip) LumenCast.pipDisarm();
  }

  void arm(String url, {Map<String, String> headers = const {}, Player? player}) {
    if (_dead || !Platform.isIOS || url.isEmpty || url.startsWith('/')) return;
    _armed = true;
    _url = url;
    _headers = headers;
    if (player != null && player != _player) {
      _player = player;
      _plays?.cancel();
      _plays = player.stream.playing.listen((_) => _follow());
    }
    LumenCast.onPipAuto = () {
      inPip = true;
      away();
    };
    LumenCast.onPipBack = (pos) => _back(pos);
    _life ??= AppLifecycleListener(onResume: () async {
      await _back(null);
      // paused or played from the iPhone's own keys meanwhile
      Future.delayed(const Duration(seconds: 1), _follow);
    });
    LumenCast.pipArm(url, headers: headers);
  }

  Future<void> _back(double? pos) async {
    if (!inPip) return;
    inPip = false;
    final at = await LumenCast.pipStop();
    back(pos ?? at);
    // ready again for the next swipe home
    if (_url.isNotEmpty && _life != null) arm(_url, headers: _headers);
  }

  void dispose() {
    _dead = true;
    _plays?.cancel();
    _player = null;
    _life?.dispose();
    _life = null;
    if (_armed && !inPip) LumenCast.pipDisarm();
    _armed = false;
  }
}

/// Lumen's own sound again after iOS's small window had it: the small window takes the phone's sound, and Lumen's
/// player came back silent (the owner, 2026-12-13); its sound is set up again, now and once the picture is back.
void soundBack(Player p) {
  void again() {
    final n = p.platform;
    if (n is NativePlayer) n.command(['ao-reload']).catchError((_) {});
  }

  again();
  Future.delayed(const Duration(milliseconds: 1500), again);
}

/// A live channel starts sooner: Lumen's player looks at a second and a half of it, not up to five, to learn what's
/// in it (the owner, 2026-12-13: make everything load faster).
Player quickLive(Player p) {
  final n = p.platform;
  if (n is NativePlayer) {
    n.setProperty('demuxer-lavf-analyzeduration', '1.5').catchError((_) {});
    n.setProperty('demuxer-lavf-probesize', '2000000').catchError((_) {});
  }
  return p;
}
