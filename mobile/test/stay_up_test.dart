import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/ui.dart';

// Movies' keys stay at the top of the page: gone when you go down, back and pressed again at the top.

void main() {
  testWidgets('they go up with the page and come back with it', (t) async {
    final c = ScrollController();
    addTearDown(c.dispose);
    var n = 0;
    await t.pumpWidget(MaterialApp(
      home: Scaffold(
        body: Stack(children: [
          ListView(controller: c, children: const [SizedBox(height: 4000)]),
          Positioned(top: 20, right: 14, child: StayUp(scroll: c, child: Row(children: [RoundIcon(Icons.search_rounded, () => n++, tip: 'Search')]))),
        ]),
      ),
    ));
    final key = find.byIcon(Icons.search_rounded);
    final y = t.getCenter(key).dy;
    await t.tap(key);
    expect(n, 1);
    await t.drag(find.byType(ListView), const Offset(0, -300));
    await t.pumpAndSettle();
    expect(t.getCenter(key).dy, lessThan(0));
    c.jumpTo(0);
    await t.pump();
    expect(t.getCenter(key).dy, y);
    await t.tap(key);
    expect(n, 2);
  });
}
