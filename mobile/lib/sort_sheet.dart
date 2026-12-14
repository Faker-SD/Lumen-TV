import 'package:flutter/material.dart';

import 'menu_look.dart';

/// How games can be put, one place for every Sports look.
const gameSorts = {
  'mine': ('Your order', 'Your sports, then your leagues, as in Edit League List', Icons.star_rounded, Color(0xFFFF6A2C)),
  'time': ('By time', 'Earliest first, whatever the sport', Icons.schedule_rounded, Color(0xFF3B82F6)),
  'late': ('Latest first', 'The last to start at the top', Icons.history_rounded, Color(0xFF8B5CF6)),
  'league': ('By competition', 'Competitions A to Z, each by time', Icons.sort_by_alpha_rounded, Color(0xFF14B8A6)),
  'teams': ('Your teams first', 'The teams you follow at the top, then your order', Icons.favorite_rounded, Color(0xFFEF4444)),
};

/// The sort sheet, newer (the owner, 2026-12-14): a handle, a title, the ways in one rounded group with a coloured
/// square each and a round tick on the one in use; the league list and reading the scores again in a group under.
/// Gives back the way picked, '_leagues', '_refresh', or nothing.
Future<String?> showSortSheet(BuildContext context, String current, {int leagues = -1, bool extras = true}) =>
    showModalBottomSheet<String>(
      context: context,
      backgroundColor: const Color(0xFF111113),
      isScrollControlled: true,
      useSafeArea: true,
      constraints: BoxConstraints(maxHeight: MediaQuery.of(context).size.height * 0.88),
      shape: const RoundedRectangleBorder(borderRadius: BorderRadius.vertical(top: Radius.circular(26))),
      builder: (c) => SafeArea(
        child: SingleChildScrollView(
          padding: const EdgeInsets.fromLTRB(14, 0, 14, 16),
          child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, mainAxisSize: MainAxisSize.min, children: [
            Center(
              child: Container(
                margin: const EdgeInsets.only(top: 10, bottom: 14),
                width: 38,
                height: 5,
                decoration: BoxDecoration(color: Colors.white24, borderRadius: BorderRadius.circular(3)),
              ),
            ),
            Row(children: [
              const Padding(padding: EdgeInsets.only(left: 4), child: Icon(Icons.swap_vert_rounded, size: 24)),
              const SizedBox(width: 8),
              const Expanded(child: Text('Sort games', style: TextStyle(fontSize: 22, fontWeight: FontWeight.w800, letterSpacing: -0.3))),
              IconButton(
                onPressed: () => Navigator.pop(c),
                icon: const Icon(Icons.close_rounded, size: 20),
                style: IconButton.styleFrom(backgroundColor: Colors.white.withValues(alpha: 0.08)),
              ),
            ]),
            const Padding(
              padding: EdgeInsets.fromLTRB(4, 2, 4, 14),
              child: Text('How the games are put, in every day and every sport', style: TextStyle(color: Colors.white54, fontSize: 13)),
            ),
            MenuGroup([
              for (final e in gameSorts.entries)
                MenuRow(
                  lead: [MenuIcon(e.value.$3, e.value.$4)],
                  title: e.value.$1,
                  sub: e.value.$2,
                  onTap: () => Navigator.pop(c, e.key),
                  trail: [
                    Padding(
                      padding: const EdgeInsets.only(left: 8, right: 6),
                      child: AnimatedContainer(
                        duration: const Duration(milliseconds: 180),
                        width: 24,
                        height: 24,
                        decoration: BoxDecoration(
                          shape: BoxShape.circle,
                          color: current == e.key ? const Color(0xFFFF6A2C) : Colors.transparent,
                          border: Border.all(color: current == e.key ? const Color(0xFFFF6A2C) : Colors.white30, width: 2),
                        ),
                        child: current == e.key ? const Icon(Icons.check_rounded, size: 15, color: Colors.white) : null,
                      ),
                    ),
                  ],
                ),
            ]),
            if (extras) ...[
              menuHead('More'),
              MenuGroup([
                MenuRow(
                  lead: const [MenuIcon(Icons.format_list_bulleted_rounded, Color(0xFF64748B))],
                  title: 'Edit League List',
                  sub: leagues >= 0 ? 'Showing $leagues leagues' : '',
                  onTap: () => Navigator.pop(c, '_leagues'),
                  trail: const [Icon(Icons.chevron_right_rounded, color: Colors.white30)],
                ),
                MenuRow(
                  lead: const [MenuIcon(Icons.refresh_rounded, Color(0xFF22A06B))],
                  title: 'Read the scores again',
                  onTap: () => Navigator.pop(c, '_refresh'),
                ),
              ]),
            ],
          ]),
        ),
      ),
    );

/// The Sort key beside the first heading where the games start (the owner, 2026-12-14), orange when not your order.
class SortKey extends StatelessWidget {
  final String current;
  final VoidCallback onTap;
  const SortKey(this.current, this.onTap, {super.key});
  @override
  Widget build(BuildContext context) {
    final mine = current == 'mine';
    const orange = Color(0xFFFF6A2C);
    return Tooltip(
      message: 'Sort, leagues and more',
      child: GestureDetector(
        onTap: onTap,
        child: Container(
          padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
          decoration: BoxDecoration(
            color: mine ? Colors.white.withValues(alpha: 0.07) : orange.withValues(alpha: 0.16),
            borderRadius: BorderRadius.circular(14),
            border: Border.all(color: mine ? Colors.white24 : orange),
          ),
          child: Row(mainAxisSize: MainAxisSize.min, children: [
            Icon(Icons.swap_vert_rounded, size: 15, color: mine ? Colors.white : orange),
            const SizedBox(width: 4),
            Text(mine ? 'Sort' : gameSorts[current]?.$1 ?? 'Sort',
                style: TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700, color: mine ? Colors.white : orange)),
          ]),
        ),
      ),
    );
  }
}
