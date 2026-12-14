import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/sports_board_cards.dart';
import 'package:lumen_mobile/sports_board_look.dart';
import 'package:lumen_mobile/sports_brain.dart';

Game game(String id, String league, String state, {String hs = '', String as = '', String home = 'Charlotte Hornets', String away = 'Toronto Raptors'}) => Game()
  ..id = id
  ..league = league
  ..sport = 'Basketball'
  ..home = home
  ..away = away
  ..homeId = 'h$id'
  ..awayId = 'a$id'
  ..state = state
  ..homeScore = hs
  ..awayScore = as
  ..clock = state == 'in' ? '5:19 - 4th Quarter' : ''
  ..homeRecord = '5-15'
  ..awayRecord = '8-13'
  ..networks = ['ESPN'];

void main() {
  test('the large game: a team followed first, else the live ones by how much they matter', () {
    final nba = game('1', 'NBA', 'in', hs: '97', as: '104');
    final small = game('2', 'Turkish Super Lig', 'in', hs: '1', as: '0');
    final next = game('3', 'NFL', 'pre');
    expect(featuredChoices([small, nba, next], (_) => false).first, nba);
    expect(featuredChoices([small, nba, next], (g) => g == next).first, nba, reason: 'games on now turn first; a followed one to come waits');
    expect(featuredChoices([small, nba, next], (g) => g == small).first, small, reason: 'a followed team on now comes first');
    expect(featuredChoices([small, nba, next], (_) => false).last, next, reason: 'the games to come follow the live ones');
    final next2 = game('4', 'NBA', 'pre');
    expect(featuredChoices([next, next2], (g) => g == next2), [next2, next], reason: 'none on: every game to come, a followed team first');
    expect(featuredChoices([next], (_) => false), [next], reason: 'none live: the next one that matters');
  });

  testWidgets('the large card and a game card fit a phone', (t) async {
    t.view.physicalSize = const Size(390 * 3, 844 * 3);
    t.view.devicePixelRatio = 3;
    addTearDown(t.view.reset);
    final g = game('1', 'NBA', 'in', hs: '100', as: '104', home: 'Golden State Warriors', away: 'New Orleans Pelicans');
    await t.pumpWidget(MaterialApp(
      home: Scaffold(
        body: ListView(children: [
          Padding(padding: const EdgeInsets.all(14), child: FeaturedCard(g, open: () {})),
          GameRowCard(g, open: () {}),
          SizedBox(width: 180, child: GameTile(g, open: () {})),
          LiveCard(g, open: () {}),
          LiveCard(game('9', 'NFL', 'in', hs: '10', as: '30', home: 'Dallas Cowboys', away: 'Seattle Seahawks')..sport = 'Football', open: () {}),
        ]),
      ),
    ));
    await t.pump();
    expect(find.text('WATCH LIVE NOW'), findsOneWidget);
    expect(find.text('Watch'), findsOneWidget);
    expect(find.text('WATCH LIVE'), findsNWidgets(2));
    expect(t.takeException(), isNull);
  });
}
