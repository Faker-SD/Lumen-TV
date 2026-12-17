import 'dart:math' as math;

import 'package:flutter/material.dart';

/// A film's or series' page as in the app the owner showed (2026-12-17): it grows out of the poster that was tapped,
/// whose place in the row stays empty; taken by the finger it gets smaller as it is, nothing in it moving; let go
/// far enough, it goes back into that place (else it grows back). Opened from no poster, it comes up softly.
class ZoomRoute<T> extends PageRoute<T> {
  final WidgetBuilder builder;

  /// The poster it was opened from (PosterHero.next).
  final Object? hero;
  ZoomRoute({required this.builder, super.settings}) : hero = PosterHero.next {
    PosterHero.next = null;
  }

  /// The card while the finger holds it (null: not held).
  final held = ValueNotifier<Rect?>(null);

  /// Where the card was let go: closing goes from there into the poster's place.
  Rect? letGo;

  /// The poster's place on the screen now, if it's still there.
  Rect? get slot {
    final h = hero;
    final r = h is GlobalKey ? h.currentContext?.findRenderObject() : null;
    if (r is! RenderBox || !r.attached || !r.hasSize) return null;
    return r.localToGlobal(Offset.zero) & r.size;
  }

  @override
  void install() {
    super.install();
    if (hero == null) return;
    PosterHero.open.value = hero;
    // its place stays empty till the card is back in it
    animation!.addStatusListener((s) {
      if (s == AnimationStatus.dismissed && PosterHero.open.value == hero) PosterHero.open.value = null;
    });
  }

  @override
  void dispose() {
    held.dispose();
    super.dispose();
  }

  @override
  bool get opaque => false;
  @override
  Color? get barrierColor => null;
  @override
  String? get barrierLabel => null;
  @override
  bool get maintainState => true;
  @override
  Duration get transitionDuration => const Duration(milliseconds: 420);
  @override
  Duration get reverseTransitionDuration => const Duration(milliseconds: 380);

  @override
  Widget buildPage(BuildContext context, Animation<double> animation, Animation<double> secondaryAnimation) =>
      PosterHero(tag: hero, child: SwipeAway(route: this, child: builder(context)));

  @override
  Widget buildTransitions(BuildContext context, Animation<double> animation, Animation<double> secondaryAnimation, Widget child) {
    final size = MediaQuery.sizeOf(context);
    final full = Offset.zero & size;
    final grow = CurvedAnimation(parent: animation, curve: Curves.easeOutCubic, reverseCurve: Curves.easeInOutCubic);
    return AnimatedBuilder(
      animation: Listenable.merge([grow, held]),
      child: child,
      builder: (c, child) {
        final h = held.value;
        if (h != null) return CardMorph(rect: h, size: size, child: child!);
        final start = letGo ?? full;
        if (grow.value >= 1 && letGo == null) return CardMorph(rect: full, size: size, child: child!);
        final from = slot;
        if (from == null) {
          // no poster to go into: comes up and goes away softly
          return Opacity(
            opacity: grow.value,
            child: CardMorph(rect: Rect.lerp(_shrunk(start, 0.9), start, grow.value)!, size: size, child: child!),
          );
        }
        return CardMorph(rect: Rect.lerp(from, start, grow.value)!, size: size, child: child!);
      },
    );
  }

  static Rect _shrunk(Rect r, double k) => Rect.fromCenter(center: r.center, width: r.width * k, height: r.height * k);
}

/// The page drawn as a card in [rect]: at the screen's size it's the page itself; smaller, the page scaled to the
/// card's width, its top shown when the card is shorter (a poster's place), the corners rounded. The same widgets
/// always, so nothing in the page is made again while it moves.
class CardMorph extends StatelessWidget {
  final Rect rect;
  final Size size;
  final Widget child;
  const CardMorph({required this.rect, required this.size, required this.child, super.key});

  @override
  Widget build(BuildContext context) {
    final k = (rect.width / size.width).clamp(0.05, 1.0);
    final over = math.max(0.0, size.height * k - rect.height);
    final round = k >= 1 ? 0.0 : math.min(22.0, 60 * (1 - k));
    return Stack(children: [
      Positioned.fromRect(
        rect: rect,
        child: ClipRRect(
          borderRadius: BorderRadius.circular(round),
          clipBehavior: k >= 1 ? Clip.none : Clip.antiAlias,
          child: OverflowBox(
            alignment: Alignment.topLeft,
            minWidth: size.width,
            maxWidth: size.width,
            minHeight: size.height,
            maxHeight: size.height,
            child: Transform(
              transform: Matrix4.identity()
                ..translate(0.0, -over * 0.12)
                ..scale(k, k),
              child: child,
            ),
          ),
        ),
      ),
    ]);
  }
}

/// Dragged sideways: the page gets smaller with the finger, as it is; past a third of the screen (or thrown) it
/// closes into the poster's place, else it grows back.
class SwipeAway extends StatefulWidget {
  final ZoomRoute route;
  final Widget child;
  const SwipeAway({required this.route, required this.child, super.key});
  @override
  State<SwipeAway> createState() => _SwipeAwayState();
}

class _SwipeAwayState extends State<SwipeAway> with SingleTickerProviderStateMixin {
  late final AnimationController back = AnimationController(vsync: this, duration: const Duration(milliseconds: 240));
  double dx = 0, dy = 0;
  Rect? _from;
  bool gone = false;

  Rect _card(Size s) {
    final p = (dx / s.width).clamp(0.0, 1.0);
    final k = 1 - 0.45 * p;
    final c = s.center(Offset.zero) + Offset(dx * 0.6, dy * 0.6 + 30 * p);
    return Rect.fromCenter(center: c, width: s.width * k, height: s.height * k);
  }

  @override
  void initState() {
    super.initState();
    back.addListener(() {
      final f = _from;
      if (f == null || !mounted) return;
      final full = Offset.zero & MediaQuery.sizeOf(context);
      widget.route.held.value = back.value >= 1 ? null : Rect.lerp(f, full, Curves.easeOutCubic.transform(back.value));
    });
  }

  @override
  void dispose() {
    back.dispose();
    super.dispose();
  }

  void _move(DragUpdateDetails d) {
    if (gone) return;
    dx = math.max(0, dx + d.delta.dx);
    dy = (dy + d.delta.dy).clamp(-120.0, 240.0);
    widget.route.held.value = _card(MediaQuery.sizeOf(context));
  }

  void _end(DragEndDetails d) {
    if (gone) return;
    final s = MediaQuery.sizeOf(context);
    final now = widget.route.held.value;
    if (now != null && (dx > s.width / 3 || (d.primaryVelocity ?? 0) > 700)) {
      gone = true;
      widget.route.letGo = now;
      widget.route.held.value = null;
      Navigator.of(context).maybePop();
      return;
    }
    _from = now;
    dx = 0;
    dy = 0;
    if (_from != null) back.forward(from: 0);
  }

  @override
  Widget build(BuildContext context) => GestureDetector(
        behavior: HitTestBehavior.translucent,
        onHorizontalDragStart: (_) => back.stop(),
        onHorizontalDragUpdate: _move,
        onHorizontalDragEnd: _end,
        child: widget.child,
      );
}

/// The poster a page was opened from: its place in the row stays empty while the page is open (the page grows out
/// of it and goes back into it).
class PosterHero extends InheritedWidget {
  /// The poster being tapped (set by the poster just before it opens the page).
  static Object? next;

  /// A page being readied: another tap waits.
  static bool busy = false;

  /// The poster whose page is open: its place shows empty.
  static final open = ValueNotifier<Object?>(null);

  final Object? tag;
  const PosterHero({required this.tag, required super.child, super.key});

  static Object? of(BuildContext c) => c.dependOnInheritedWidgetOfExactType<PosterHero>()?.tag;

  @override
  bool updateShouldNotify(PosterHero old) => old.tag != tag;
}
