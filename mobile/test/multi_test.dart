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
}
