import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/multi.dart';

void main() {
  testWidgets('the minute stands first and fits, whatever the sport', (t) async {
    for (final (clock, shown) in [("67'", "67'"), ("90'+4'", "90'+4'"), ('HT', 'HT'), ('3:12 - 4th', '3:12 - 4th'), ('', 'LIVE')]) {
      await t.pumpWidget(MaterialApp(home: Scaffold(body: Row(children: [GameMinute(clock), const Text('Leeds United')]))));
      expect(t.takeException(), isNull);
      expect(t.getTopLeft(find.text(shown)).dx, lessThan(t.getTopLeft(find.text('Leeds United')).dx));
      expect(t.getSize(find.byType(GameMinute)).width, GameMinute.room);
    }
  });
}
