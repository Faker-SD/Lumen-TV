import 'package:flutter/material.dart';

import 'ui.dart';

/// The newer look for lists of things to set (the owner, 2026-12-13: Collections and Customize felt old): rounded
/// groups as the iPhone's own Settings, a coloured square behind each icon, a switch to turn a thing on or off.

/// An icon on its own coloured square.
class MenuIcon extends StatelessWidget {
  final IconData icon;
  final Color color;
  final double size;
  const MenuIcon(this.icon, this.color, {super.key, this.size = 32});
  @override
  Widget build(BuildContext context) => Container(
        width: size,
        height: size,
        decoration: BoxDecoration(color: color, borderRadius: BorderRadius.circular(size / 4)),
        child: Icon(icon, color: Colors.white, size: size * 0.58),
      );
}

/// Rows together in one rounded group, a thin line between them.
class MenuGroup extends StatelessWidget {
  final List<Widget> children;
  final double indent;
  const MenuGroup(this.children, {super.key, this.indent = 62});
  @override
  Widget build(BuildContext context) => Container(
        decoration: BoxDecoration(color: const Color(0xFF1C1C1F), borderRadius: BorderRadius.circular(16)),
        clipBehavior: Clip.antiAlias,
        child: Material(
          color: Colors.transparent,
          child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
            for (var k = 0; k < children.length; k++) ...[
              if (k > 0) Divider(height: 1, thickness: 0.5, indent: indent, color: Colors.white12),
              children[k],
            ],
          ]),
        ),
      );
}

/// One row: what's before it (a handle, an icon), its name and a line under, what's after it.
class MenuRow extends StatelessWidget {
  final List<Widget> lead;
  final String title, sub;
  final List<Widget> trail;
  final VoidCallback? onTap;
  final bool dim;
  const MenuRow({super.key, this.lead = const [], required this.title, this.sub = '', this.trail = const [], this.onTap, this.dim = false});
  @override
  Widget build(BuildContext context) => InkWell(
        onTap: onTap,
        child: Opacity(
          opacity: dim ? 0.5 : 1,
          child: Padding(
            padding: const EdgeInsets.fromLTRB(14, 10, 8, 10),
            child: Row(children: [
              for (final w in lead) ...[w, const SizedBox(width: 12)],
              Expanded(
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Text(title, maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w600)),
                  if (sub.isNotEmpty) ...[
                    const SizedBox(height: 2),
                    Text(sub, maxLines: 3, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Ink2.soft, fontSize: 13)),
                  ],
                ]),
              ),
              ...trail,
            ]),
          ),
        ),
      );
}

/// A small round key in a row (rename, take off).
class MenuKey extends StatelessWidget {
  final IconData icon;
  final String tip;
  final VoidCallback onTap;
  final bool red;
  const MenuKey(this.icon, this.tip, this.onTap, {super.key, this.red = false});
  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.only(left: 6),
        child: Material(
          color: (red ? const Color(0xFFFF5A5F) : Colors.white).withValues(alpha: red ? 0.15 : 0.08),
          shape: const CircleBorder(),
          child: InkWell(
            customBorder: const CircleBorder(),
            onTap: onTap,
            child: Tooltip(
              message: tip,
              child: Padding(
                padding: const EdgeInsets.all(8),
                child: Icon(icon, size: 19, color: red ? const Color(0xFFFF7A7E) : Colors.white),
              ),
            ),
          ),
        ),
      );
}

/// A group's name over it, small.
Widget menuHead(String s) => Padding(
      padding: const EdgeInsets.fromLTRB(16, 20, 16, 8),
      child: Text(s.toUpperCase(), style: const TextStyle(color: Colors.white54, letterSpacing: 0.8, fontWeight: FontWeight.w600, fontSize: 12.5)),
    );
