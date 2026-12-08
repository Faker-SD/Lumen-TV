import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/live_look.dart';
import 'package:lumen_mobile/livetv.dart';

void main() {
  testWidgets('channel cards fit two across on a phone, and the country tiles fit', (t) async {
    t.view.physicalSize = const Size(390 * 3, 844 * 3);
    t.view.devicePixelRatio = 3;
    addTearDown(t.view.reset);
    final a = Channel('AR: beIN SPORTS 1 FHD', '', 'AR| SPORTS', '', 0, '1', '');
    final b = Channel('AR: beIN SPORTS 1 HD', '', 'AR| SPORTS', '', 0, '2', '');
    await t.pumpWidget(MaterialApp(
      home: Scaffold(
        body: Column(children: [
          SizedBox(
            height: 92,
            child: ListView(scrollDirection: Axis.horizontal, children: [
              CountryTile(mark: const Icon(Icons.public_rounded), name: 'All countries', on: false, tap: () {}),
              CountryTile(mark: const Icon(Icons.flag), name: 'Arabic', count: 538, on: true, tap: () {}),
            ]),
          ),
          LiveTabs(0, (_) {}),
          SizedBox(height: 92, child: ListView(scrollDirection: Axis.horizontal, children: [CountryCard(name: 'Arabic', count: 538, on: true, tap: () {})])),
          ChannelLine(a, [a, b], tap: () {}, hold: () {}),
          Expanded(
            child: GridView.count(
              crossAxisCount: 2,
              padding: const EdgeInsets.symmetric(horizontal: 14),
              mainAxisSpacing: 10,
              crossAxisSpacing: 10,
              childAspectRatio: 0.98,
              children: [ChannelCard(a, [a, b], tap: () {}, hold: () {}), ChannelCard(b, [b], tap: () {}, hold: () {})],
            ),
          ),
        ]),
      ),
    ));
    await t.pump();
    expect(find.text('FHD'), findsNWidgets(2));
    expect(find.text('538 channels'), findsOneWidget);
    expect(t.takeException(), isNull);
  });
}
