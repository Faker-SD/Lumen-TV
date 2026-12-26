import 'dart:io';
import 'dart:ui' as ui;

import 'package:flutter/material.dart';
import 'package:flutter/rendering.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/addons.dart';
import 'package:lumen_mobile/home_cine.dart';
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
  test("on now by his order of competitions, a followed team first in its own, then still to come; over only when nothing's left", () {
    final day = [
      g('over', 'post', 1),
      g('late', 'pre', 900),
      g('belgian', 'in', 1)..league = 'Belgian Pro League',
      g('nba', 'in', 2)..league = 'NBA',
      g('premier', 'in', 5),
      g('followed', 'in', 9),
      g('race', 'in', 1, away: ''),
    ];
    List<String> ids(List<Game> l) => [for (final e in l) e.id];
    expect(ids(StadiumSpot.pick(day, (x) => x.id == 'followed', ['Premier League', 'NBA'])), ['followed', 'premier', 'nba', 'belgian', 'late']);
    // a followed team in a competition further down waits its turn
    expect(ids(StadiumSpot.pick(day, (x) => x.id == 'belgian', ['Premier League', 'NBA'])).first, 'premier');
    expect(StadiumSpot.pick([day.first], (_) => false, []).single.id, 'over');
  });

  test('Mix: a game, a film, a game, a film, never two films in a row', () {
    expect(StadiumSpot.turns(['g1', 'g2', 'g3', 'g4'], ['f1', 'f2', 'f3', 'f4', 'f5']), ['g1', 'f1', 'g2', 'f2', 'g3', 'f3', 'g4', 'f4']);
    expect(StadiumSpot.turns(['g1'], ['f1', 'f2', 'f3']), ['g1', 'f1', 'g1', 'f2', 'g1', 'f3']);
    expect(StadiumSpot.turns(<String>[], ['f1', 'f2']), ['f1', 'f2']);
    expect(StadiumSpot.turns(['g1', 'g2'], <String>[]), ['g1', 'g2']);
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
              StadiumSpot(today: [g('a', 'in', 1), g('b', 'pre', 2, home: 'Brighton & Hove Albion', away: 'Wolverhampton Wanderers')], films: null, follows: (_) => false, leagues: const [], open: (_) {}),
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

  testWidgets('Mix puts a film after the game, both the same size', (t) async {
    t.view.devicePixelRatio = 1;
    t.view.physicalSize = const Size(402, 874);
    addTearDown(t.view.reset);
    final film = Preview({'id': 'tt1', 'type': 'movie', 'name': 'A Film'});
    await t.pumpWidget(MaterialApp(
      home: Scaffold(
        body: ListView(padding: EdgeInsets.zero, children: [StadiumSpot(today: [g('a', 'in', 1)], films: Future.value([film]), follows: (_) => false, leagues: const [], mix: true, open: (_) {})]),
      ),
    ));
    await t.pump();
    final tall = t.getSize(find.byType(StadiumSlide));
    await t.drag(find.byType(PageView), const Offset(-380, 0));
    await t.pump(const Duration(milliseconds: 100));
    await t.pump(const Duration(seconds: 1));
    expect(find.text('A Film'), findsWidgets);
    expect(t.getSize(find.byType(FilmBig)), tall);
    expect(t.takeException(), isNull);
    await t.pumpWidget(const SizedBox());
    await t.pump(const Duration(seconds: 30));
  });
}
