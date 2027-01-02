import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'dart:io' show File;

import 'poster_cache.dart';
import 'net_image.dart';

/// Whether [context]'s own page was opened over another, so an arrow back belongs on it. Not Navigator.canPop: that also says
/// yes on a tab while a question or a sheet is open over it, and the arrow it left there closed Lumen's only page,
/// leaving the screen black (the owner, 2026-12-28).
bool hasBack(BuildContext context) => ModalRoute.of(context)?.isFirst == false;

/// The app's navigator, for what opens a page from outside one (a notice tapped, a watch party joined).
final lumenNav = GlobalKey<NavigatorState>();

/// A picture's larger copy where its host keeps one (Metahub small/medium → large, TMDB w342/w500 → w1280),
/// for the spotlights, which fill the screen.
String sharp(String u) => u
    .replaceFirstMapped(RegExp(r'/(poster|background|logo)/(small|medium)/'), (m) => '/${m[1]}/large/')
    .replaceFirst(RegExp(r'image\.tmdb\.org/t/p/w\d+/'), 'image.tmdb.org/t/p/w1280/');

/// A short notice that pops up at the bottom middle, in the app's colours, and goes by itself in two seconds. With
/// [undo] it has that key, and goes at once when another page opens (the owner, 2027-01-02: a system notice with Undo
/// never left, and followed him into a game).
void toast(BuildContext context, String text, {IconData icon = Icons.check_circle_rounded, VoidCallback? undo}) {
  final o = Overlay.maybeOf(context, rootOverlay: true);
  if (o == null) return;
  late OverlayEntry e;
  var up = true;
  void gone() {
    if (!up) return;
    up = false;
    if (_undoUp == gone) _undoUp = null;
    e.remove();
  }

  _undoUp?.call();
  e = OverlayEntry(builder: (c) => _Toast(text, icon, gone, undo));
  if (undo != null) _undoUp = gone;
  o.insert(e);
}

/// Takes down the notice with Undo that is up, if one is.
VoidCallback? _undoUp;

class _Toast extends StatefulWidget {
  final String text;
  final IconData icon;
  final VoidCallback done;
  final VoidCallback? undo;
  const _Toast(this.text, this.icon, this.done, this.undo);
  @override
  State<_Toast> createState() => _ToastState();
}

class _ToastState extends State<_Toast> with SingleTickerProviderStateMixin {
  late final a = AnimationController(vsync: this, duration: const Duration(milliseconds: 260))..forward();

  @override
  void initState() {
    super.initState();
    Future.delayed(const Duration(milliseconds: 1900), () async {
      if (!mounted) return;
      await a.reverse();
      widget.done();
    });
  }

  @override
  void dispose() {
    a.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final curve = CurvedAnimation(parent: a, curve: Curves.easeOutBack, reverseCurve: Curves.easeIn);
    return Positioned(
      left: 0,
      right: 0,
      bottom: MediaQuery.of(context).padding.bottom + 110,
      child: IgnorePointer(
        ignoring: widget.undo == null,
        child: Center(
          child: FadeTransition(
            opacity: a,
            child: ScaleTransition(
              scale: Tween(begin: 0.8, end: 1.0).animate(curve),
              child: Material(
                color: Colors.transparent,
                child: Container(
                  margin: const EdgeInsets.symmetric(horizontal: 20),
                  padding: widget.undo == null ? const EdgeInsets.symmetric(horizontal: 18, vertical: 12) : const EdgeInsets.fromLTRB(16, 7, 7, 7),
                  decoration: BoxDecoration(
                    color: const Color(0xF526272E),
                    borderRadius: BorderRadius.circular(30),
                    border: Border.all(color: Colors.white.withValues(alpha: 0.10)),
                    boxShadow: const [BoxShadow(color: Color(0x99000000), blurRadius: 24, offset: Offset(0, 8))],
                  ),
                  child: Row(mainAxisSize: MainAxisSize.min, children: [
                    Icon(widget.icon, color: Ink2.accent, size: 22),
                    const SizedBox(width: 10),
                    Flexible(child: Text(widget.text, maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Colors.white, fontWeight: FontWeight.w600, fontSize: 15))),
                    if (widget.undo != null) ...[
                      const SizedBox(width: 14),
                      GestureDetector(
                        behavior: HitTestBehavior.opaque,
                        onTap: () {
                          widget.undo!();
                          widget.done();
                        },
                        child: Container(
                          padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 9),
                          decoration: BoxDecoration(color: Ink2.accent.withValues(alpha: 0.18), borderRadius: BorderRadius.circular(22)),
                          child: Text('Undo', style: TextStyle(color: Ink2.accent, fontWeight: FontWeight.w700, fontSize: 14.5)),
                        ),
                      ),
                    ],
                  ]),
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}

/// Each tab's page list, so its tab tapped again goes back to the top (0 Home, 1 Sports, 3 Movies).
final tabScrolls = <int, ScrollController>{for (final k in const [0, 1, 3]) k: ScrollController()};

/// The app's colours, as the TV's.
class Ink2 {
  /// Pure black when set (Settings → The app → Appearance).
  static Color bg = const Color(0xFF000000);
  /// A page's own background: see-through in the Cinematic and Warm looks, where a photo or a gradient is behind.
  static Color page = const Color(0xFF0B0B0D);
  /// A page's top bar: a little see-through over a photo or a gradient.
  static Color bar = const Color(0xFF0B0B0D);
  static Color card = const Color(0xFF1C1C1F);
  static const soft = Color(0xA6FFFFFF);
  static const faint = Color(0x66FFFFFF);
  /// The app's colour, chosen in Settings → Appearance from the same ten as the TV and the PC (the owner, 2026-12-23).
  static Color accent = const Color(0xFFFF6A3D);
  static Color get blue => accent;
}

/// A picture from the network, rounded, a plain block while it comes or when there's none.
class Pic extends StatelessWidget {
  final String url;
  final double width, height, radius;
  /// Written on the box when there's no picture (a library's files have none).
  final String label;
  /// Kept on the device, for offline (what's downloaded).
  final bool keep;
  /// Tried in turn when there's nothing at [url].
  final List<String> or;
  const Pic(this.url, {super.key, required this.width, required this.height, this.radius = 10, this.label = '', this.keep = false, this.or = const []});
  @override
  Widget build(BuildContext context) {
    final box = Container(
      width: width,
      height: height,
      color: Ink2.card,
      alignment: Alignment.center,
      padding: const EdgeInsets.all(10),
      child: label.isEmpty
          ? null
          : Text(label, maxLines: 5, overflow: TextOverflow.ellipsis, textAlign: TextAlign.center, style: const TextStyle(color: Colors.white70, fontSize: 12, fontWeight: FontWeight.w600)),
    );
    final kept = url.startsWith('/') ? url : keep ? PosterCache.local(url) : null;
    // as sharp as the screen shows it (the owner, 2026-12-16: another app's posters looked sharper): its larger
    // copy where the host keeps one, read at the screen's own pixels (it was twice the size, on a 3× iPhone)
    final px = (width * MediaQuery.devicePixelRatioOf(context)).round();
    final src = posterRes(url, px);
    return ClipRRect(
      borderRadius: BorderRadius.circular(radius),
      child: url.isEmpty
          ? box
          : kept != null
          ? Image.file(File(kept), width: width, height: height, fit: BoxFit.cover, cacheWidth: px, errorBuilder: (_, __, ___) => box)
          : netImage(src, width: width, height: height, fit: BoxFit.cover, cacheWidth: px, filterQuality: FilterQuality.medium,
              errorBuilder: (_, __, ___) => or.isEmpty ? box : Pic(or.first, width: width, height: height, radius: 0, label: label, or: or.sublist(1)),
              loadingBuilder: (c, w, p) => p == null ? w : box),
    );
  }
}

/// A phone (not an iPad): the app stands upright outside the player.
bool get isPhone {
  final v = WidgetsBinding.instance.platformDispatcher.views.first;
  return (v.physicalSize / v.devicePixelRatio).shortestSide < 600;
}

/// The player's turn button: sideways if it stands, upright if it's sideways (it never turns by itself,
/// owner 2026-11-30).
/// Players open now (a game, a channel, a film): the 2-minute sync waits till none is (it made the picture stall).
int playersOpen = 0;

/// Film players open now: they keep the screen on themselves.
int filmsOpen = 0;

/// Turned by hand with the button: kept so till the player closes (the next game opened sideways, then stood up).
bool turnedByHand = false;

/// An iPad's turn button pressed: the player's picture turned a quarter (iPadOS won't turn the screen for an
/// app without putting it in a window, owner 2026-12-01); turning the iPad by hand then follows it.
final ipadTurns = ValueNotifier<int>(0);

Future<void> turnScreen(BuildContext context) {
  // an iPad is never forced: iPadOS then shows the app in a window that stays so (owner, 2026-12-01)
  if (!isPhone) {
    ipadTurns.value++;
    return SystemChrome.setPreferredOrientations(DeviceOrientation.values);
  }
  turnedByHand = true;
  final sideways = MediaQuery.orientationOf(context) == Orientation.landscape;
  return SystemChrome.setPreferredOrientations(
      sideways ? [DeviceOrientation.portraitUp] : [DeviceOrientation.landscapeLeft, DeviceOrientation.landscapeRight]);
}

/// A player opening: it stays the way the screen stands (it turned twice, owner 2026-11-30), then follows
/// the phone as it's turned; the turn button turns it by hand.
void keepTurnThenFollow(BuildContext context) {
  if (!isPhone) {
    SystemChrome.setPreferredOrientations(DeviceOrientation.values);
    return;
  }
  final sideways = MediaQuery.orientationOf(context) == Orientation.landscape;
  SystemChrome.setPreferredOrientations(
      sideways ? [DeviceOrientation.landscapeLeft, DeviceOrientation.landscapeRight] : [DeviceOrientation.portraitUp]);
  Future.delayed(const Duration(milliseconds: 1500), () {
    // the player already closed in those 1.5 seconds: left upright, not freed to turn
    if (!turnedByHand && playersOpen > 0) SystemChrome.setPreferredOrientations(DeviceOrientation.values);
  });
}

/// Watches every page closing: with no player open any more, the phone stands upright again (the owner,
/// 2026-12-10: out of a game sideways, the app stayed sideways and wouldn't turn till closed).
class UprightWatch extends NavigatorObserver {
  // another page opens: a notice with Undo doesn't go along
  @override
  void didPush(Route<dynamic> route, Route<dynamic>? previousRoute) => _undoUp?.call();

  void _check() {
    // a moment after, so a page opening in its place (another game, full screen) counts first
    Future.delayed(const Duration(milliseconds: 700), () {
      if (playersOpen == 0) uprightOutsidePlayer();
    });
  }

  @override
  void didPop(Route<dynamic> route, Route<dynamic>? previousRoute) => _check();
  @override
  void didRemove(Route<dynamic> route, Route<dynamic>? previousRoute) => _check();
  @override
  void didReplace({Route<dynamic>? newRoute, Route<dynamic>? oldRoute}) => _check();
}

/// A player closed: with none left a moment later, upright again (the owner, 2026-12-13: back out of a game held
/// sideways, Sports stayed sideways; a page in a tab's own stack isn't seen by [UprightWatch]).
void playerClosed() {
  Future.delayed(const Duration(milliseconds: 700), () {
    if (playersOpen == 0) uprightOutsidePlayer();
  });
}

Future<void> uprightOutsidePlayer() {
  turnedByHand = false;
  return _upright();
}

Future<void> _upright() => SystemChrome.setPreferredOrientations(isPhone ? [DeviceOrientation.portraitUp] : DeviceOrientation.values);

class RoundIcon extends StatelessWidget {
  final IconData icon;
  final VoidCallback onTap;
  final String? tip;
  final double size;
  /// On a picture: a dark round behind it, so it shows on a light one too.
  final bool dark;
  final VoidCallback? onHold;
  const RoundIcon(this.icon, this.onTap, {super.key, this.tip, this.size = 44, this.dark = false, this.onHold});
  @override
  Widget build(BuildContext context) {
    final b = Material(
      color: dark ? Colors.black.withValues(alpha: 0.55) : Colors.white12,
      shape: CircleBorder(side: dark ? const BorderSide(color: Colors.white24) : BorderSide.none),
      child: InkWell(customBorder: const CircleBorder(), onTap: onTap, onLongPress: onHold, child: SizedBox(width: size, height: size, child: Icon(icon, size: size * 0.5, color: Colors.white))),
    );
    return tip == null ? b : Tooltip(message: tip!, child: b);
  }
}

class PillButton extends StatelessWidget {
  final IconData icon;
  final String text;
  final VoidCallback onTap;
  final bool primary;
  const PillButton(this.icon, this.text, this.onTap, {super.key, this.primary = false});
  @override
  Widget build(BuildContext context) {
    return Material(
      color: primary ? Ink2.accent : Colors.white12,
      borderRadius: BorderRadius.circular(30),
      child: InkWell(
        borderRadius: BorderRadius.circular(30),
        onTap: onTap,
        child: Padding(
          padding: EdgeInsets.symmetric(horizontal: primary ? 24 : 16, vertical: primary ? 13 : 10),
          child: Row(mainAxisSize: MainAxisSize.min, children: [
            Icon(icon, size: 19, color: Colors.white),
            const SizedBox(width: 7),
            Text(text, style: TextStyle(fontWeight: FontWeight.w600, color: Colors.white)),
          ]),
        ),
      ),
    );
  }
}

/// "IMDb 7.1" as a yellow badge.
class Rating extends StatelessWidget {
  final String value;
  const Rating(this.value, {super.key});
  @override
  Widget build(BuildContext context) {
    if (value.isEmpty) return const SizedBox.shrink();
    return Row(mainAxisSize: MainAxisSize.min, children: [
      Container(
        padding: const EdgeInsets.symmetric(horizontal: 5, vertical: 1),
        decoration: BoxDecoration(color: const Color(0xFFF5C518), borderRadius: BorderRadius.circular(3)),
        child: const Text('IMDb', style: TextStyle(color: Colors.black, fontWeight: FontWeight.w800, fontSize: 10.5)),
      ),
      const SizedBox(width: 5),
      Text(value, style: const TextStyle(fontWeight: FontWeight.w600, color: Color(0xFFF5C518))),
    ]);
  }
}


/// A picture drawn again at the new size when the screen turns: the player's picture kept the old one
/// (small in the middle, or stretched, till something else redrew it).
/// A player on an iPad: shown sideways (or upright) as asked, whichever way the iPad is held. Sideways at the
/// start when [sideways]; the turn button flips it; turning the iPad by hand to the way shown keeps it so.
class IpadTurn extends StatefulWidget {
  final Widget child;
  /// Null: as the iPad is held at the start.
  final bool? sideways;
  const IpadTurn({super.key, required this.child, this.sideways});
  @override
  State<IpadTurn> createState() => _IpadTurnState();
}

class _IpadTurnState extends State<IpadTurn> {
  bool? want;
  Orientation? held;
  late int taps = ipadTurns.value;

  void _tapped() {
    if (!mounted) return;
    setState(() {
      taps = ipadTurns.value;
      want = !(want ?? widget.sideways ?? held == Orientation.landscape);
    });
  }

  @override
  void initState() {
    super.initState();
    ipadTurns.addListener(_tapped);
  }

  @override
  void dispose() {
    ipadTurns.removeListener(_tapped);
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    if (isPhone) return widget.child;
    final o = MediaQuery.orientationOf(context);
    final side = o == Orientation.landscape;
    // turned by hand: it shows as it's held from now on
    if (held != null && o != held) want = side;
    held = o;
    final w = want ?? widget.sideways ?? side;
    if (w == side) return widget.child;
    return RotatedBox(quarterTurns: 1, child: widget.child);
  }
}

class TurnedVideo extends StatelessWidget {
  final Widget video;
  const TurnedVideo(this.video, {super.key});
  @override
  Widget build(BuildContext context) {
    final s = MediaQuery.sizeOf(context);
    return KeyedSubtree(key: ValueKey('${s.width.round()}x${s.height.round()}'), child: video);
  }
}

/// Keys drawn over a page that stay at its top: they go up with it as it scrolls, and are there again back at the top.
class StayUp extends StatelessWidget {
  const StayUp({super.key, required this.scroll, required this.child});
  final ScrollController scroll;
  final Widget child;

  @override
  Widget build(BuildContext context) => AnimatedBuilder(
        animation: scroll,
        builder: (_, child) {
          final at = scroll.positions.length == 1 && scroll.position.hasPixels ? scroll.offset : 0.0;
          return Transform.translate(offset: Offset(0, at > 0 ? -at : 0), child: child);
        },
        child: child,
      );
}
