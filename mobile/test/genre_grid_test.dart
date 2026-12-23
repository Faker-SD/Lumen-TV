import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/live_look.dart';
import 'package:lumen_mobile/livetv.dart';

// Live TV's genres as cards (the owner, 2026-12-23): each with its count, two across, and a channel's genre read
// from its group and name.
void main() {
  testWidgets('the genre cards draw two across with their counts, and a tap picks one', (t) async {
    t.view.physicalSize = const Size(390 * 3, 844 * 3);
    t.view.devicePixelRatio = 3;
    addTearDown(t.view.reset);
    String? picked;
    await t.pumpWidget(MaterialApp(
      home: Scaffold(
        body: GenreGrid(const [('General', 23691), ('Sports', 20474), ('Radio', 1082), ('Religion', 352), ('Music', 0)], 'All topics', (g) => picked = g, all: 45599),
      ),
    ));
    expect(find.text('23,691 channels'), findsOneWidget);
    expect(find.text('Music'), findsNothing);
    await t.tap(find.text('Sports'));
    expect(picked, 'Sports');
    expect(t.takeException(), isNull);
  });

  test('a channel\'s genre', () {
    Channel c(String name, String group) => Channel(name, '', group, '', 0, name, '');
    expect(topicOf(c('US| ESPN HD', 'US| SPORTS')), 'Sports');
    expect(topicOf(c('KISS FM', 'UK| RADIO')), 'Radio');
    expect(topicOf(c('EWTN', 'US| FAITH')), 'Religion');
    expect(topicOf(c('HGTV', 'US| ENTERTAINMENT')), 'Lifestyle');
    expect(topicOf(c('ABC', 'US| ENTERTAINMENT')), 'General');
  });
}
