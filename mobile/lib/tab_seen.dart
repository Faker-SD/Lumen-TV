import 'package:flutter/widgets.dart';

/// Whether the tab a page is in is the one on the screen. Every tab stays alive behind the others.
class TabSeen extends InheritedWidget {
  const TabSeen({super.key, required this.seen, required super.child});
  final bool seen;

  static bool of(BuildContext c) => c.dependOnInheritedWidgetOfExactType<TabSeen>()?.seen ?? true;

  @override
  bool updateShouldNotify(TabSeen o) => o.seen != seen;
}

/// [ListenableBuilder] for a tab's page: while another tab is on it isn't made again, only once it's back. With 40,000
/// channels Live TV, out of sight, stopped the screen a tenth of a second at every change as Lumen opened (the owner,
/// 2026-12-31: Sports still stuttering).
class SeenBuilder extends StatefulWidget {
  const SeenBuilder({super.key, required this.listenable, required this.builder});
  final Listenable listenable;
  final Widget Function(BuildContext context, Widget? child) builder;

  @override
  State<SeenBuilder> createState() => _SeenBuilderState();
}

class _SeenBuilderState extends State<SeenBuilder> {
  bool _seen = true;
  Widget? _last;

  @override
  void initState() {
    super.initState();
    widget.listenable.addListener(_told);
  }

  @override
  void didUpdateWidget(SeenBuilder o) {
    super.didUpdateWidget(o);
    if (!identical(o.listenable, widget.listenable)) {
      o.listenable.removeListener(_told);
      widget.listenable.addListener(_told);
    }
  }

  @override
  void dispose() {
    widget.listenable.removeListener(_told);
    super.dispose();
  }

  void _told() {
    if (mounted && _seen) setState(() {});
  }

  @override
  Widget build(BuildContext context) {
    _seen = TabSeen.of(context);
    // out of sight: as it was; never seen yet, nothing
    if (!_seen) return _last ?? const SizedBox.shrink();
    return _last = widget.builder(context, null);
  }
}
