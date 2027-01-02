import 'package:flutter/material.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/game_facts.dart';
import 'package:lumen_mobile/match_info.dart';
import 'package:lumen_mobile/prefs.dart';
import 'package:lumen_mobile/sports.dart';
import 'package:lumen_mobile/sports_brain.dart';
import 'package:lumen_mobile/sports_list.dart';
import 'package:lumen_mobile/store.dart';
import 'package:shared_preferences/shared_preferences.dart';

Game match(String home, String away, {String hn = '', String an = '', String hs = '2', String as = '0', String state = 'in', String clock = "84'", String sport = 'Soccer', String league = 'Premier League'}) => Game()
  ..id = '$league:$home'
  ..path = 'soccer/eng.1'
  ..league = league
  ..sport = sport
  ..home = home
  ..away = away
  ..homeNick = hn
  ..awayNick = an
  ..homeId = '1'
  ..awayId = '2'
  ..state = state
  ..homeScore = state == 'pre' ? '' : hs
  ..awayScore = state == 'pre' ? '' : as
  ..startMs = DateTime(2027, 1, 2, 9, 30).millisecondsSinceEpoch
  ..clock = clock;

final facts = MatchInfo([
  Ev('goal', "83'", '1', 'Martin Example', '', 4),
  Ev('sub', "76'", '1', 'Cara On', 'Eve Off', 3),
  Ev('sub', "74'", '2', 'Jay Inside', 'Jo Out-Longname', 2),
  Ev('yellow', "60'", '2', 'Ty Card', '', 1),
  Ev('goal', "54'", '1', 'Martin Example', 'Assist: Max Helper', 0),
], const [], const [], '', '');

final games = [
  match('Brighton & Hove Albion', 'Manchester United', hn: 'Brighton', an: 'Man United', hs: '4', as: '2', state: 'post', clock: 'FT'),
  match('Nottingham Forest', 'Fulham'),
  match('Wolverhampton Wanderers', 'Borussia Mönchengladbach', clock: "45'+2"),
  match('Bournemouth', 'Aston Villa', state: 'pre', clock: ''),
  match('Golden State Warriors', 'Oklahoma City Thunder', hn: 'Warriors', an: 'Thunder', hs: '112', as: '108', clock: '5:19 - 4th', sport: 'Basketball', league: 'NBA'),
];

void main() {
  setUp(() async {
    SharedPreferences.setMockInitialValues({});
    FlutterSecureStorage.setMockInitialValues({});
    await Store.i.load().catchError((_) {});
    Sports.i.hidden = {};
  });

  test('the pill says the minute alone, and a long clock as it comes', () {
    expect([for (final g in games) ScoreLine.pillOf(g)], ['FT', '84', "45'+2'".substring(0, 5), '', '5:19 4th']);
  });

  for (final w in [320.0, 390.0, 440.0]) {
    testWidgets('each row fits, the score in the middle and no word cut in two ($w)', (t) async {
      t.view.physicalSize = Size(w, 900);
      t.view.devicePixelRatio = 1;
      addTearDown(t.view.reset);
      await t.pumpWidget(MaterialApp(home: Scaffold(body: ListView(children: [for (final g in games) ScoreLine(g)]))));
      expect(t.takeException(), isNull);
      expect(t.getCenter(find.text('4 - 2')).dx, closeTo(w / 2, 1));
      expect(t.getCenter(find.text('112 - 108')).dx, closeTo(w / 2, 1));
      expect(find.text('Man United'), findsOneWidget);
    });

    testWidgets('the head of a game fits, with who scored ($w)', (t) async {
      t.view.physicalSize = Size(w, 900);
      t.view.devicePixelRatio = 1;
      addTearDown(t.view.reset);
      for (final g in games) {
        var tab = -1;
        await t.pumpWidget(MaterialApp(
          home: Scaffold(
            body: Column(children: [
              GameHead(g, info: facts, watch: () {}),
              WordTabs(const [(1, 'Facts'), (0, 'Channels'), (2, 'Line-ups'), (3, 'Table')], 1, (i) => tab = i),
              Expanded(child: ListView(children: [ActionsTab(facts, g, plain: true)])),
            ]),
          ),
        ));
        expect(t.takeException(), isNull, reason: g.home);
        await t.tap(find.text('Channels'));
        expect(tab, 0);
      }
      await t.pumpWidget(MaterialApp(home: Scaffold(body: GameHead(games[1], info: facts))));
      expect(find.text("Example 54', 83'"), findsOneWidget);
      expect(find.text('Watch'), findsNothing);
    });
  }

  testWidgets("the page without video goes with the Scores list, unless chosen", (t) async {
    Sports.i.style = 'list';
    expect(Sports.i.plainGame, true);
    Sports.i.style = 'cards';
    expect(Sports.i.plainGame, false);
    await AppPrefs.i.set('game_plain', true);
    expect(Sports.i.plainGame, true);
    AppPrefs.i.gamePlain = null;
  });

  testWidgets('someone new gets the Scores list and its game page on a phone; a look chosen before stays', (t) async {
    t.view.physicalSize = const Size(390, 844);
    t.view.devicePixelRatio = 1;
    addTearDown(t.view.reset);
    Sports.i.style = '';
    await Sports.i.readAgainForTest();
    expect(Sports.i.style, 'list');
    expect(Sports.i.plainGame, true);
    expect(AppPrefs.i.watchAddon, true);
    SharedPreferences.setMockInitialValues({'sports_style': 'board'});
    await Sports.i.readAgainForTest();
    expect(Sports.i.style, 'board');
    Sports.i.style = 'cards';
  });

  testWidgets('only the sports with a game that day are at the top', (t) async {
    t.view.physicalSize = const Size(440, 956);
    t.view.devicePixelRatio = 1;
    addTearDown(t.view.reset);
    Sports.i.today = games;
    await t.pumpWidget(const MaterialApp(home: ScoresPage()));
    await t.pump(const Duration(milliseconds: 300));
    expect(t.takeException(), isNull);
    expect(find.byTooltip('Football'), findsOneWidget);
    expect(find.byTooltip('Basketball'), findsOneWidget);
    expect(find.byTooltip('Cricket'), findsNothing);
    Sports.i.stopFresh();
    await t.pumpWidget(const SizedBox());
    await t.pump(const Duration(seconds: 30));
  });

  testWidgets("a phone's real page opens on Facts with no picture, and every tab is there", (t) async {
    t.view.physicalSize = const Size(390, 844);
    t.view.devicePixelRatio = 1;
    addTearDown(t.view.reset);
    Sports.i.style = 'list';
    Sports.i.today = games;
    await t.pumpWidget(MaterialApp(home: GamePage(games[1])));
    await t.pump(const Duration(seconds: 1));
    expect(t.takeException(), isNull);
    expect(find.byType(GameHead), findsOneWidget);
    expect(find.text('No channel found for this game.'), findsNothing);
    expect(find.byType(AspectRatio), findsNothing);
    for (final tab in ['Channels', 'Line-ups', 'Table', 'Facts']) {
      await t.ensureVisible(find.text(tab));
      await t.tap(find.text(tab));
      await t.pump(const Duration(milliseconds: 200));
      expect(t.takeException(), isNull, reason: tab);
    }
    // nothing to watch: Watch shows the channels' tab
    await t.tap(find.text('Watch'));
    await t.pump(const Duration(milliseconds: 200));
    expect(find.textContaining('No Live TV list here yet'), findsOneWidget);
    Sports.i.stopFresh();
    await t.pumpWidget(const SizedBox());
    await t.pump(const Duration(seconds: 40));
    Sports.i.style = 'cards';
  });
}
