import 'dart:math' as math;

import 'package:flutter/material.dart';

/// A film's or series' page as in the app the owner showed (2026-12-17): it comes up softly, and it's taken by the
/// finger and thrown to the right to close, shrinking into a card as it goes, the page under it showing; let go
/// short of that, it comes back. Nothing grows from the poster (that looked glitchy, the owner said).
class ZoomRoute<T> extends PageRoute<T> {
  final WidgetBuilder builder;

  /// The poster it was opened from (PosterHero.next), whose picture leaves its place and goes back into it.
  final Object? hero;
  ZoomRoute({required this.builder, super.settings}) : hero = PosterHero.next {
    PosterHero.next = null;
  }

  @override
  void install() {
    super.install();
    if (hero == null) return;
    PosterHero.open.value = hero;
    // its place stays empty till the picture has flown back into it
    animation!.addStatusListener((s) {
      if (s == AnimationStatus.dismissed && PosterHero.open.value == hero) PosterHero.open.value = null;
    });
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
  Duration get transitionDuration => const Duration(milliseconds: 300);
  @override
  Duration get reverseTransitionDuration => const Duration(milliseconds: 260);

  @override
  Widget buildPage(BuildContext context, Animation<double> animation, Animation<double> secondaryAnimation) =>
      PosterHero(tag: hero, child: SwipeAway(child: builder(context)));

  @override
  Widget buildTransitions(BuildContext context, Animation<double> animation, Animation<double> secondaryAnimation, Widget child) {
    final a = CurvedAnimation(parent: animation, curve: Curves.easeOutCubic, reverseCurve: Curves.easeInCubic);
    return FadeTransition(
      opacity: a,
      child: SlideTransition(position: Tween(begin: const Offset(0, 0.04), end: Offset.zero).animate(a), child: child),
    );
  }
}

/// Dragged sideways to the right: the page follows the finger, smaller and rounded; past a third of the screen (or
/// thrown) it closes, else it springs back.
class SwipeAway extends StatefulWidget {
  final Widget child;
  const SwipeAway({required this.child, super.key});
  @override
  State<SwipeAway> createState() => _SwipeAwayState();
}

class _SwipeAwayState extends State<SwipeAway> with SingleTickerProviderStateMixin {
  late final AnimationController back = AnimationController(vsync: this, duration: const Duration(milliseconds: 220));
  double dx = 0, dy = 0;
  bool gone = false;

  @override
  void initState() {
    super.initState();
    back.addListener(() {
      if (!mounted) return;
      setState(() {
        dx = _fromX * (1 - back.value);
        dy = _fromY * (1 - back.value);
      });
    });
  }

  double _fromX = 0, _fromY = 0;

  @override
  void dispose() {
    back.dispose();
    super.dispose();
  }

  void _end(DragEndDetails d) {
    if (gone) return;
    final w = MediaQuery.sizeOf(context).width;
    if (dx > w / 3 || (d.primaryVelocity ?? 0) > 700) {
      gone = true;
      Navigator.of(context).maybePop();
      return;
    }
    _fromX = dx;
    _fromY = dy;
    back.forward(from: 0);
  }

  @override
  Widget build(BuildContext context) {
    final w = MediaQuery.sizeOf(context).width;
    final p = (dx / w).clamp(0.0, 1.0);
    return GestureDetector(
      behavior: HitTestBehavior.translucent,
      onHorizontalDragStart: (_) => back.stop(),
      onHorizontalDragUpdate: (d) {
        if (gone) return;
        setState(() {
          dx = math.max(0, dx + d.delta.dx);
          dy = (dy + d.delta.dy * 0.5).clamp(-80.0, 160.0);
        });
      },
      onHorizontalDragEnd: _end,
      child: p == 0 && dy == 0
          ? widget.child
          : Transform.translate(
              offset: Offset(dx * 0.75, dy + 40 * p),
              child: Transform.scale(
                scale: 1 - 0.28 * p,
                child: ClipRRect(borderRadius: BorderRadius.circular(36 * math.min(1, p * 4)), child: widget.child),
              ),
            ),
    );
  }
}

/// The poster a page was opened from: its picture flies up into the page, and back into its place in the row when
/// the page is closed; its place stays empty meanwhile (the owner, 2026-12-17, as the app he showed).
class PosterHero extends InheritedWidget {
  /// The poster being tapped (set by the poster just before it opens the page).
  static Object? next;

  /// The poster whose page is open: its place shows empty.
  static final open = ValueNotifier<Object?>(null);

  final Object? tag;
  const PosterHero({required this.tag, required super.child, super.key});

  static Object? of(BuildContext c) => c.dependOnInheritedWidgetOfExactType<PosterHero>()?.tag;

  @override
  bool updateShouldNotify(PosterHero old) => old.tag != tag;
}
