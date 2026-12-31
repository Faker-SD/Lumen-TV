import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/tab_seen.dart';

void main() {
  testWidgets('a tab out of sight is not made again till it is back, then with what changed', (t) async {
    final n = ValueNotifier(0);
    var made = 0;
    final page = SeenBuilder(
      listenable: n,
      builder: (_, __) {
        made++;
        return Text('now ${n.value}', textDirection: TextDirection.ltr);
      },
    );
    Future<void> show(bool seen) => t.pumpWidget(TabSeen(seen: seen, child: page));
    await show(false);
    expect(made, 0);
    await show(true);
    expect(find.text('now 0'), findsOneWidget);
    n.value = 1;
    await t.pump();
    expect(find.text('now 1'), findsOneWidget);
    await show(false);
    final was = made;
    n.value = 2;
    await t.pump();
    n.value = 3;
    await t.pump();
    expect(made, was);
    expect(find.text('now 1'), findsOneWidget);
    await show(true);
    expect(find.text('now 3'), findsOneWidget);
    expect(made, was + 1);
  });
}
