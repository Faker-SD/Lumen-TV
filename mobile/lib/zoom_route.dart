import 'package:flutter/material.dart';

/// A film's or series' page grows out of the poster that was tapped and shrinks back into it, and is pulled down to
/// close, as in the app the owner showed (2026-12-16).
class ZoomRoute<T> extends PageRoute<T> {
  /// Where the screen was last touched (the root's Listener keeps it): the page grows from there.
  static Offset lastTap = Offset.zero;

  final WidgetBuilder builder;
  final Offset from;
  ZoomRoute({required this.builder, super.settings}) : from = lastTap;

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
  Duration get reverseTransitionDuration => const Duration(milliseconds: 320);

  @override
  Widget buildPage(BuildContext context, Animation<double> animation, Animation<double> secondaryAnimation) => PullToClose(child: builder(context));

  @override
  Widget buildTransitions(BuildContext context, Animation<double> animation, Animation<double> secondaryAnimation, Widget child) {
    final size = MediaQuery.sizeOf(context);
    final grow = CurvedAnimation(parent: animation, curve: Curves.easeOutQuart, reverseCurve: Curves.easeInCubic);
    final fade = CurvedAnimation(parent: animation, curve: const Interval(0, 0.35, curve: Curves.easeOut));
    // from the tapped spot (the middle when nothing was tapped)
    final at = from == Offset.zero ? Alignment.center : Alignment((from.dx / size.width) * 2 - 1, (from.dy / size.height) * 2 - 1);
    return AnimatedBuilder(
      animation: grow,
      child: child,
      builder: (c, child) {
        final v = grow.value;
        return Opacity(
          opacity: fade.value,
          child: Transform.scale(
            scale: 0.3 + 0.7 * v,
            alignment: at,
            child: ClipRRect(borderRadius: BorderRadius.circular(28 * (1 - v)), child: child),
          ),
        );
      },
    );
  }
}

/// The page pulled down from its top shrinks with the finger and closes once let go far enough; not far enough, it
/// comes back.
class PullToClose extends StatefulWidget {
  final Widget child;
  const PullToClose({required this.child, super.key});
  @override
  State<PullToClose> createState() => _PullToCloseState();
}

class _PullToCloseState extends State<PullToClose> {
  final pulled = ValueNotifier<double>(0);
  bool closing = false;

  bool _on(ScrollNotification n) {
    if (n.depth != 0 || n.metrics.axis != Axis.vertical || closing) return false;
    final over = (-n.metrics.pixels + n.metrics.minScrollExtent).clamp(0.0, 400.0);
    pulled.value = over;
    // let go past 110 points: closed
    if (n is ScrollUpdateNotification && n.dragDetails == null && over > 110) {
      closing = true;
      Navigator.of(context).maybePop();
    }
    return false;
  }

  @override
  void dispose() {
    pulled.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => NotificationListener<ScrollNotification>(
        onNotification: _on,
        child: ValueListenableBuilder<double>(
          valueListenable: pulled,
          child: widget.child,
          builder: (c, v, child) {
            if (v <= 0) return child!;
            final k = (v / 400).clamp(0.0, 1.0);
            return Transform.scale(
              scale: 1 - k * 0.18,
              child: ClipRRect(borderRadius: BorderRadius.circular(40 * k), child: child),
            );
          },
        ),
      );
}
