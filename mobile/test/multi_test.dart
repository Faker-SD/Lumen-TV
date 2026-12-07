import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/addons.dart';
import 'package:lumen_mobile/multi.dart';

void main() {
  testWidgets('multi pill and add', (t) async {
    t.view.physicalSize = const Size(1024 * 2, 768 * 2);
    t.view.devicePixelRatio = 2;
    final s = Source('Live', {'name': 'HD', 'title': 'River v Boca', 'url': 'https://x/a.m3u8'});
    await t.pumpWidget(MaterialApp(
      builder: (c, child) => Stack(children: [child!, const Positioned.fill(child: MultiPill())]),
      home: Scaffold(body: Center(child: MultiAddButton(s, 'River v Boca'))),
    ));
    expect(find.text('Multi (1)'), findsNothing);
    await t.tap(find.text('Multi'));
    await t.pump();
    expect(find.text('Multi (1)'), findsOneWidget);
    expect(find.text('In Multi'), findsOneWidget);
    await t.tap(find.text('In Multi'));
    await t.pump();
    expect(find.text('Multi (1)'), findsNothing);
  });

  testWidgets('Multi from Sports opens with two places to add a game', (t) async {
    t.view.physicalSize = const Size(1366 * 2, 1024 * 2);
    t.view.devicePixelRatio = 2;
    Multi.i.clear();
    await t.pumpWidget(const MaterialApp(home: MultiPage()));
    await t.pump();
    expect(find.text('Add a game'), findsNWidgets(2));
    final a = t.getSize(find.text('Add a game').first.evaluate().first.findAncestorWidgetOfExactType<GestureDetector>() == null ? find.text('Add a game').first : find.ancestor(of: find.text('Add a game').first, matching: find.byType(GestureDetector)).first);
    expect(a.height, greaterThan(200), reason: 'each place fills its half, not a thin line');
    await t.pumpWidget(const SizedBox());
  });

  test('Multi starts a game on a source that plays, passing over one at under 1 Mbps', () {
    Multi.i.clear();
    final dead = Source('Sports', {'name': 'Leaf', 'description': 'UK: PREMIER SPORT 1\n1920x1080 · ~0.2 Mbps', 'url': 'https://x/dead.m3u8'});
    final good = Source('Sports', {'name': 'Leaf', 'description': 'VIP: PREMIER SPORT 1\n1920x1080 · ~11.5 Mbps', 'url': 'https://x/good.m3u8'});
    expect(multiPick([dead, good])!.url, 'https://x/good.m3u8');
    expect(multiPick([dead])!.url, 'https://x/dead.m3u8', reason: 'only one: it is still tried');
  });
}
