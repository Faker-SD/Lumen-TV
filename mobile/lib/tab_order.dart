import 'package:flutter/material.dart';

import 'prefs.dart';

/// The app's tabs by their number: the bar shows them in the owner's order (AppPrefs.tabOrder);
/// Search is the round button beside it, Settings sits in the bar on the iPad only.
const appTabs = [
  [Icons.home_rounded, 'Home'],
  [Icons.sports_soccer_rounded, 'Sports'],
  [Icons.connected_tv_rounded, 'Live'],
  [Icons.theaters_rounded, 'Movies'],
  [Icons.search_rounded, 'Search'],
  [Icons.download_for_offline_rounded, 'Downloads'],
  [Icons.settings_rounded, 'Settings'],
];

/// A newer bar (the owner, 2026-12-13): a line icon, filled when it's the one chosen, as the iPhone's own apps.
const _lineIcons = {
  'Home': Icons.home_outlined,
  'Sports': Icons.sports_soccer_outlined,
  'Live': Icons.connected_tv_outlined,
  'Movies': Icons.theaters_outlined,
  'Search': Icons.search_rounded,
  'Downloads': Icons.download_for_offline_outlined,
  'Settings': Icons.settings_outlined,
};
IconData tabIcon(IconData filled, String label, bool chosen) => chosen ? filled : (_lineIcons[label] ?? filled);

/// The bar's buttons, dragged into another order (the owner, 2026-12-06): from a long press on the bar, or
/// Settings → The app → Bottom bar.
Future<void> showTabOrder(BuildContext context) => showModalBottomSheet(
      context: context,
      backgroundColor: const Color(0xFF15171F),
      shape: const RoundedRectangleBorder(borderRadius: BorderRadius.vertical(top: Radius.circular(24))),
      builder: (_) => const _TabOrder(),
    );

class _TabOrder extends StatefulWidget {
  const _TabOrder();
  @override
  State<_TabOrder> createState() => _TabOrderState();
}

class _TabOrderState extends State<_TabOrder> {
  late List<int> order = [...AppPrefs.i.tabOrder];

  @override
  Widget build(BuildContext context) => SafeArea(
        child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          const SizedBox(height: 10),
          Center(child: Container(width: 40, height: 4, decoration: BoxDecoration(color: Colors.white24, borderRadius: BorderRadius.circular(2)))),
          Padding(
            padding: const EdgeInsets.fromLTRB(20, 16, 12, 4),
            child: Row(children: [
              const Expanded(child: Text('Bottom bar', style: TextStyle(color: Colors.white, fontSize: 20, fontWeight: FontWeight.w800))),
              TextButton(
                onPressed: () {
                  setState(() => order = [...AppPrefs.defaultTabOrder]);
                  AppPrefs.i.setTabOrder(order);
                },
                child: const Text('Reset'),
              ),
            ]),
          ),
          const Padding(
            padding: EdgeInsets.fromLTRB(20, 0, 20, 8),
            child: Text('Drag the buttons into the order you want. The first one is where the app opens.', style: TextStyle(color: Colors.white60, fontSize: 13.5)),
          ),
          ReorderableListView(
            shrinkWrap: true,
            buildDefaultDragHandles: false,
            onReorder: (a, b) {
              setState(() {
                if (b > a) b--;
                order.insert(b, order.removeAt(a));
              });
              AppPrefs.i.setTabOrder(order);
            },
            children: [
              for (final (n, i) in order.indexed)
                ReorderableDelayedDragStartListener(
                  key: ValueKey(i),
                  index: n,
                  child: ListTile(
                    leading: Icon(appTabs[i][0] as IconData, color: Colors.white),
                    title: Text(appTabs[i][1] as String, style: const TextStyle(color: Colors.white, fontSize: 16, fontWeight: FontWeight.w600)),
                    subtitle: i == 3 && !AppPrefs.i.showMovies ? const Text('Turned off in Settings → Movies', style: TextStyle(color: Colors.white38)) : null,
                    trailing: ReorderableDragStartListener(index: n, child: const Icon(Icons.drag_handle_rounded, color: Colors.white54)),
                  ),
                ),
            ],
          ),
          const SizedBox(height: 12),
        ]),
      );
}
