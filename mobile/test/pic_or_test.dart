import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/calendar_brain.dart';
import 'package:lumen_mobile/ui.dart';

// An add-on's address with no picture at it: the next one is tried, and the calendar has more than one.

void main() {
  test('the episode, the show, metahub, the poster, each once', () {
    const e = AirEp('tt13918446:1:1', 1, 1, 't', 'https://still', '2026-12-25');
    final a = Airing(const AirShow('tt13918446', 'series', 'A', 'https://poster', 'https://back', [e], 0), DateTime(2026, 12, 25), const [e]);
    expect(a.wides, ['https://still', 'https://back', 'https://images.metahub.space/background/medium/tt13918446/img', 'https://poster']);
    expect(a.wide, 'https://still');
    final b = Airing(const AirShow('x:1', 'series', 'A', 'https://poster', '', [e, e], 0), DateTime(2026, 12, 25), const [e, e]);
    expect(b.wides, ['https://poster']);
  });

  testWidgets('no picture at the first: the next, and the box at the end', (t) async {
    // every request in a test answers 400
    await t.pumpWidget(const MaterialApp(home: Center(child: Pic('https://a/1.jpg', width: 100, height: 60, or: ['https://a/2.jpg', 'https://a/3.jpg']))));
    for (var i = 0; i < 6; i++) {
      await t.runAsync(() => Future<void>.delayed(const Duration(milliseconds: 60)));
      await t.pump();
    }
    while (t.takeException() != null) {}
    final shown = [for (final p in t.widgetList<Pic>(find.byType(Pic))) p.url];
    expect(shown, ['https://a/1.jpg', 'https://a/2.jpg', 'https://a/3.jpg']);
  });
}
