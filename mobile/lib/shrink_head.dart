import 'package:flutter/material.dart';

/// A page whose head shrinks under the finger as it scrolls, a point for a point, to one line and its tabs (the owner,
/// 2027-01-02: it jumped from large to small). [bar] is the line that stays, told how far along it is (0 large, 1 small);
/// [large] what goes under it, [tall] points of it; [tabs] stay at its foot. Another [tab] fades in, and starts at its
/// top with the head as it was.
class ShrinkScroll extends StatefulWidget {
  final Widget Function(double t) bar;
  final Widget large, tabs;
  final double tall, tabsTall;
  final int tab;
  final Color color;
  final List<Widget> children;
  const ShrinkScroll({required this.bar, required this.large, required this.tall, required this.tabs, required this.tab, required this.children, this.tabsTall = 46, this.color = const Color(0xFF171719), super.key});

  /// The line that stays, with the room round it.
  static const barTall = 58.0;
  @override
  State<ShrinkScroll> createState() => _ShrinkScrollState();
}

class _ShrinkScrollState extends State<ShrinkScroll> with SingleTickerProviderStateMixin {
  final sc = ScrollController();
  late final fade = AnimationController(vsync: this, duration: const Duration(milliseconds: 180), value: 1);

  @override
  void didUpdateWidget(ShrinkScroll old) {
    super.didUpdateWidget(old);
    if (old.tab == widget.tab) return;
    // without telling anyone: the page is being built with it
    if (sc.hasClients && sc.position.pixels > widget.tall) sc.position.correctPixels(widget.tall);
    fade.forward(from: 0);
  }

  @override
  void dispose() {
    sc.dispose();
    fade.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => CustomScrollView(
        controller: sc,
        slivers: [
          SliverPersistentHeader(pinned: true, delegate: _Head(widget, MediaQuery.paddingOf(context).top)),
          SliverFadeTransition(opacity: fade, sliver: SliverList.list(key: ValueKey(widget.tab), children: widget.children)),
        ],
      );
}

class _Head extends SliverPersistentHeaderDelegate {
  final ShrinkScroll w;
  final double safe;
  const _Head(this.w, this.safe);

  @override
  double get minExtent => safe + ShrinkScroll.barTall + w.tabsTall;
  @override
  double get maxExtent => minExtent + w.tall;

  @override
  Widget build(BuildContext context, double shrink, bool overlaps) {
    final t = w.tall <= 0 ? 1.0 : (shrink / w.tall).clamp(0.0, 1.0);
    return Material(
      color: w.color,
      child: Stack(children: [
        // it goes up under the bar, and is gone before it gets there
        Positioned(
          left: 0,
          right: 0,
          top: safe + ShrinkScroll.barTall,
          bottom: w.tabsTall,
          child: ClipRect(
            child: Stack(clipBehavior: Clip.none, children: [
              Positioned(
                left: 0,
                right: 0,
                top: -shrink.clamp(0.0, w.tall),
                height: w.tall,
                child: IgnorePointer(ignoring: t > 0.5, child: Opacity(opacity: (1 - t * 1.5).clamp(0.0, 1.0), child: w.large)),
              ),
            ]),
          ),
        ),
        Positioned(left: 0, right: 0, top: safe, height: ShrinkScroll.barTall, child: w.bar(t)),
        Positioned(left: 0, right: 0, bottom: 0, height: w.tabsTall, child: w.tabs),
      ]),
    );
  }

  @override
  bool shouldRebuild(_Head old) => true;
}
