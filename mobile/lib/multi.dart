import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:media_kit/media_kit.dart';
import 'package:media_kit_video/media_kit_video.dart';

import 'addons.dart';
import 'stall.dart';
import 'ui.dart';

/// Multi: up to four add-on sources at once (two on a phone), one with sound (the owner, 2026-12-06). Sources are
/// added with + Multi in a Sources list; an orange Multi button then opens them side by side.
class MultiItem {
  final Source source;
  final String label;
  MultiItem(this.source, this.label);
}

class Multi extends ChangeNotifier {
  static final i = Multi();
  final items = <MultiItem>[];

  /// The Multi page is up: the player and the game page's picture behind it stop (two streams for nothing).
  bool showing = false;

  /// Four on an iPad, two on a phone.
  static int maxFor(BuildContext c) => MediaQuery.sizeOf(c).shortestSide < 600 ? 2 : 4;

  bool has(Source s) => items.any((e) => e.source.url == s.url);

  /// Added, or taken out if it's in already; false when it's full.
  bool toggle(Source s, String label, int max) {
    final k = items.indexWhere((e) => e.source.url == s.url);
    if (k >= 0) {
      items.removeAt(k);
    } else {
      if (items.length >= max) return false;
      items.add(MultiItem(s, label));
    }
    notifyListeners();
    return true;
  }

  void removeAt(int k) {
    if (k < 0 || k >= items.length) return;
    items.removeAt(k);
    notifyListeners();
  }

  void clear() {
    items.clear();
    notifyListeners();
  }

  void setShowing(bool v) {
    showing = v;
    notifyListeners();
  }

  /// The Multi page, over whatever is open.
  Future<void> open() async {
    final nav = lumenNav.currentState;
    if (nav == null || showing || items.isEmpty) return;
    await nav.push(MaterialPageRoute(builder: (_) => const MultiPage()));
  }
}

/// + Multi by a source: adds it, or takes it out.
class MultiAddButton extends StatelessWidget {
  final Source source;
  final String label;
  const MultiAddButton(this.source, this.label, {super.key});

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: Multi.i,
        builder: (context, _) {
          final on = Multi.i.has(source);
          return Tooltip(
            message: on ? 'Take out of Multi' : 'Add to Multi',
            child: GestureDetector(
              onTap: () {
                final max = Multi.maxFor(context);
                if (!Multi.i.toggle(source, label, max)) {
                  ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text('Multi holds $max at once. Take one out first.')));
                }
              },
              child: Container(
                margin: const EdgeInsets.only(left: 8),
                padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
                decoration: BoxDecoration(
                  color: on ? Ink2.accent : Colors.transparent,
                  borderRadius: BorderRadius.circular(16),
                  border: Border.all(color: Ink2.accent, width: 1.5),
                ),
                child: Row(mainAxisSize: MainAxisSize.min, children: [
                  Icon(on ? Icons.check_rounded : Icons.grid_view_rounded, size: 14, color: Colors.white),
                  const SizedBox(width: 5),
                  Text(on ? 'In Multi' : 'Multi', style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 12.5, color: Colors.white)),
                ]),
              ),
            ),
          );
        },
      );
}

/// The orange Multi button over every page while sources are waiting in it.
class MultiPill extends StatelessWidget {
  const MultiPill({super.key});

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: Multi.i,
        builder: (context, _) {
          if (Multi.i.items.isEmpty || Multi.i.showing) return const SizedBox.shrink();
          final n = Multi.i.items.length;
          return Align(
            alignment: Alignment.bottomRight,
            child: Padding(
            padding: EdgeInsets.only(right: 16, bottom: MediaQuery.paddingOf(context).bottom + 96),
            child: Material(
              color: Ink2.accent,
              elevation: 8,
              shape: const StadiumBorder(),
              child: InkWell(
                customBorder: const StadiumBorder(),
                onTap: Multi.i.open,
                // hold: empty it
                onLongPress: Multi.i.clear,
                child: Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 11),
                  child: Row(mainAxisSize: MainAxisSize.min, children: [
                    const Icon(Icons.grid_view_rounded, size: 18, color: Colors.white),
                    const SizedBox(width: 8),
                    Text('Multi ($n)', style: const TextStyle(fontWeight: FontWeight.w900, color: Colors.white)),
                  ]),
                ),
              ),
            ),
            ),
          );
        },
      );
}

class MultiPage extends StatefulWidget {
  const MultiPage({super.key});
  @override
  State<MultiPage> createState() => _MultiPageState();
}

class _Tile {
  final MultiItem item;
  final Player player = Player(configuration: const PlayerConfiguration(bufferSize: 32 * 1024 * 1024));
  // a fixed picture size (the owner's iPad, 2026-12-06: only the sound, the picture a thin line: the stream's size
  // never reached the picture, left 1 pixel tall), made before it opens
  late final VideoController video;
  final bool chip;
  StallWatch? stall;
  bool bare = false;
  // the first with the iPad's video chip, the others drawn by the processor: two on the chip at once gave the
  // thin line again (the owner's iPad, 2026-12-06: one played, two didn't)
  _Tile(this.item, {this.chip = true}) {
    video = VideoController(player,
        configuration: chip
            ? const VideoControllerConfiguration(width: 1280, height: 720)
            : const VideoControllerConfiguration(width: 1280, height: 720, enableHardwareAcceleration: false));
  }

  void open() => player.open(Media(item.source.url, httpHeaders: bare ? const {} : item.source.headers));
}

class _MultiPageState extends State<MultiPage> {
  final tiles = <_Tile>[];
  int sound = 0;

  /// Double tap: that one alone, big; again: back to all.
  int? big;
  bool chrome = true;
  Timer? _hide;
  bool phone = false;
  Timer? _tick;

  @override
  void initState() {
    super.initState();
    Multi.i.setShowing(true);
    playersOpen++;
    SystemChrome.setEnabledSystemUIMode(SystemUiMode.immersiveSticky);
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!mounted) return;
      phone = MediaQuery.sizeOf(context).shortestSide < 600;
      if (phone) {
        SystemChrome.setPreferredOrientations([DeviceOrientation.landscapeLeft, DeviceOrientation.landscapeRight]);
      }
    });
    _sync();
    Multi.i.addListener(_sync);
    _wake();
    _tick = Timer.periodic(const Duration(seconds: 1), (_) {
      if (mounted && chrome) setState(() {});
    });
  }

  /// The tiles as the list is: new ones opened, those taken out closed.
  void _sync() {
    final want = Multi.i.items;
    for (final t in [...tiles]) {
      if (!want.contains(t.item)) {
        t.stall?.stop();
        t.player.dispose();
        tiles.remove(t);
      }
    }
    for (final it in want) {
      if (tiles.any((t) => t.item == it)) continue;
      final t = _Tile(it, chip: !tiles.any((x) => x.chip));
      tiles.add(t);
      t.open();
      // a still picture opens again by itself, as a live channel's
      t.stall = StallWatch(t.player, t.open)..start();
      // one that won't open with its add-on's headers is asked once more without them, as the player does
      t.player.stream.error.listen((_) {
        if (!t.bare) {
          t.bare = true;
          t.open();
        }
      });
    }
    if (sound >= tiles.length) sound = 0;
    if (big != null && big! >= tiles.length) big = null;
    _volumes();
    if (tiles.isEmpty && mounted) {
      Navigator.of(context).maybePop();
      return;
    }
    if (mounted) setState(() {});
  }

  void _volumes() {
    for (var k = 0; k < tiles.length; k++) {
      tiles[k].player.setVolume(k == sound ? 100 : 0);
    }
  }

  void _wake() {
    _hide?.cancel();
    if (!chrome) setState(() => chrome = true);
    _hide = Timer(const Duration(seconds: 4), () {
      if (mounted) setState(() => chrome = false);
    });
  }

  @override
  void dispose() {
    _hide?.cancel();
    _tick?.cancel();
    Multi.i.removeListener(_sync);
    for (final t in tiles) {
      t.stall?.stop();
      t.player.dispose();
    }
    playersOpen--;
    Multi.i.setShowing(false);
    if (playersOpen == 0) {
      SystemChrome.setEnabledSystemUIMode(SystemUiMode.edgeToEdge);
      SystemChrome.setPreferredOrientations(phone ? [DeviceOrientation.portraitUp] : DeviceOrientation.values);
    }
    super.dispose();
  }

  Widget _tile(int k) {
    final t = tiles[k];
    final on = k == sound;
    return GestureDetector(
      onTap: () {
        setState(() => sound = k);
        _volumes();
        _wake();
      },
      onDoubleTap: () => setState(() => big = big == null ? k : null),
      onLongPress: () => _tileMenu(k),
      child: Container(
        margin: const EdgeInsets.all(2),
        decoration: BoxDecoration(
          color: Colors.black,
          border: Border.all(color: on && tiles.length > 1 ? Ink2.accent : Colors.transparent, width: 3),
        ),
        child: Stack(children: [
          Positioned.fill(child: Video(controller: t.video, controls: NoVideoControls, fit: BoxFit.contain)),
          if (chrome || on)
            Positioned(
              left: 8,
              top: 8,
              right: 8,
              child: Row(children: [
                Container(
                  padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
                  decoration: BoxDecoration(color: const Color(0xB3000000), borderRadius: BorderRadius.circular(8)),
                  child: Row(mainAxisSize: MainAxisSize.min, children: [
                    Icon(on ? Icons.volume_up_rounded : Icons.volume_off_rounded, size: 14, color: on ? Ink2.accent : Colors.white70),
                    if (chrome) ...[
                      const SizedBox(width: 6),
                      ConstrainedBox(
                        constraints: const BoxConstraints(maxWidth: 260),
                        child: Text(t.item.label, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w700)),
                      ),
                      // what the picture reports, for a screenshot when it shows a line (to be taken off once it works)
                      const SizedBox(width: 8),
                      Text(_said(t), style: const TextStyle(fontSize: 11, color: Colors.white54)),
                    ],
                  ]),
                ),
              ]),
            ),
          // loading
          StreamBuilder<bool>(
            stream: t.player.stream.buffering,
            builder: (_, b) => b.data == true ? const Center(child: CircularProgressIndicator(strokeWidth: 2.5)) : const SizedBox.shrink(),
          ),
        ]),
      ),
    );
  }

  String _said(_Tile t) {
    final st = t.player.state;
    final r = t.video.notifier.value?.rect.value;
    return '${t.chip ? 'chip' : 'cpu'} · ${st.width ?? 0}×${st.height ?? 0} · ${r == null ? '-' : '${r.width.round()}×${r.height.round()}'}${st.playing ? ' · ▶' : ''}';
  }

  Future<void> _tileMenu(int k) async {
    final t = tiles[k];
    final pick = await showModalBottomSheet<String>(
      context: context,
      backgroundColor: const Color(0xFF141416),
      builder: (c) => SafeArea(
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          ListTile(title: Text(t.item.label, maxLines: 2, style: const TextStyle(fontWeight: FontWeight.w800))),
          ListTile(leading: const Icon(Icons.refresh_rounded), title: const Text('Reload'), onTap: () => Navigator.pop(c, 'reload')),
          ListTile(leading: const Icon(Icons.close_rounded), title: const Text('Take out of Multi'), onTap: () => Navigator.pop(c, 'out')),
        ]),
      ),
    );
    if (pick == 'reload') t.open();
    if (pick == 'out') Multi.i.removeAt(Multi.i.items.indexOf(t.item));
  }

  @override
  Widget build(BuildContext context) {
    final n = tiles.length;
    Widget grid;
    if (n == 0) {
      grid = const SizedBox.shrink();
    } else if (big != null) {
      grid = _tile(big!);
    } else if (n == 1) {
      grid = _tile(0);
    } else if (n == 2) {
      final side = MediaQuery.sizeOf(context).width > MediaQuery.sizeOf(context).height;
      grid = Flex(direction: side ? Axis.horizontal : Axis.vertical, children: [Expanded(child: _tile(0)), Expanded(child: _tile(1))]);
    } else {
      grid = Column(children: [
        Expanded(child: Row(children: [Expanded(child: _tile(0)), Expanded(child: _tile(1))])),
        Expanded(child: Row(children: [Expanded(child: _tile(2)), Expanded(child: n > 3 ? _tile(3) : const SizedBox.shrink())])),
      ]);
    }
    return Scaffold(
      backgroundColor: Colors.black,
      body: Listener(
        onPointerDown: (_) => _wake(),
        child: Stack(children: [
          Positioned.fill(child: grid),
          if (chrome)
            Positioned(
              left: 12,
              top: MediaQuery.paddingOf(context).top + 8,
              child: RoundIcon(Icons.arrow_back_ios_new_rounded, () => Navigator.pop(context), size: 40, dark: true),
            ),
          if (chrome)
            Positioned(
              right: 12,
              top: MediaQuery.paddingOf(context).top + 8,
              child: Container(
                padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
                decoration: BoxDecoration(color: const Color(0xB3000000), borderRadius: BorderRadius.circular(18)),
                child: Text(
                  big != null ? 'Double tap: back to all' : 'Tap: its sound · Double tap: big · Hold: reload or take out',
                  style: const TextStyle(fontSize: 12, color: Colors.white70, fontWeight: FontWeight.w600),
                ),
              ),
            ),
        ]),
      ),
    );
  }
}
