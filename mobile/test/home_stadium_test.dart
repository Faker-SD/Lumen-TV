import 'dart:io';
import 'dart:ui' as ui;

import 'package:flutter/material.dart';
import 'package:flutter/rendering.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/home_stadium.dart';
import 'package:lumen_mobile/sports_brain.dart';

Game g(String id, String state, int start, {String sport = 'soccer', String home = 'Newcastle United', String away = 'Manchester City'}) => Game()
  ..id = id
  ..state = state
  ..startMs = start
  ..sport = sport
  ..league = 'Premier League'
  ..home = home
  ..away = away
  ..homeColor = '241f20'
  ..awayColor = '6cabdd'
  ..homeScore = '0'
  ..awayScore = '2'
  ..clock = "16'"
  ..networks = ['Peacock'];

void main() {
  test("a followed team's game, then on now by his order of sports, then still to come; over only when nothing's left", () {
    final day = [g('over', 'post', 1), g('late', 'pre', 900), g('hockey', 'in', 1, sport: 'hockey'), g('foot', 'in', 5), g('mine', 'pre', 999), g('race', 'in', 1, away: '')];
    expect(StadiumSpot.pick(day, (x) => x.id == 'mine', ['soccer', 'hockey']).map((e) => e.id), ['mine', 'foot', 'hockey', 'late']);
    expect(StadiumSpot.pick([day.first], (_) => false, []).single.id, 'over');
  });

  for (final (name, size, pad) in [('small', const Size(320, 568), 20.0), ('phone', const Size(402, 874), 62.0), ('wide', const Size(820, 1180), 24.0)]) {
    testWidgets('a game fills the spotlight on a $name screen, nothing cut', (t) async {
      final shot = Platform.environment['SHOT'];
      if (shot != null) {
        await t.runAsync(() async {
          final f = File('/home/claude/flutter/bin/cache/artifacts/material_fonts/Roboto-Regular.ttf').readAsBytesSync();
          await (FontLoader('Roboto')..addFont(Future.value(ByteData.sublistView(f)))).load();
        });
      }
      t.view.devicePixelRatio = 1;
      t.view.physicalSize = size;
      t.view.padding = FakeViewPadding(top: pad);
      addTearDown(t.view.reset);
      final key = GlobalKey();
      await t.pumpWidget(MaterialApp(
        theme: ThemeData.dark(),
        home: RepaintBoundary(
          key: key,
          child: Scaffold(
            body: ListView(padding: EdgeInsets.zero, children: [
              StadiumSpot(today: [g('a', 'in', 1), g('b', 'pre', 2, home: 'Brighton & Hove Albion', away: 'Wolverhampton Wanderers')], films: null, follows: (_) => false, sports: const [], open: (_) {}),
            ]),
          ),
        ),
      ));
      await t.pump(const Duration(seconds: 1));
      expect(t.takeException(), isNull);
      expect(find.text('Watch live'), findsOneWidget);
      if (shot != null) {
        await t.runAsync(() async {
          final img = await (key.currentContext!.findRenderObject()! as RenderRepaintBoundary).toImage();
          File('$shot/$name.png').writeAsBytesSync((await img.toByteData(format: ui.ImageByteFormat.png))!.buffer.asUint8List());
        });
      }
      await t.pumpWidget(const SizedBox());
    });
  }
}
