import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/game_menu.dart';
import 'package:lumen_mobile/game_phone.dart';
import 'package:lumen_mobile/game_row_look.dart';
import 'package:lumen_mobile/match_info.dart';
import 'package:lumen_mobile/prefs.dart';
import 'package:lumen_mobile/sports.dart';
import 'package:lumen_mobile/sports_board_look.dart';
import 'package:lumen_mobile/sports_brain.dart';
import 'package:lumen_mobile/ui.dart';
import 'package:shared_preferences/shared_preferences.dart';

Game game({String hs = '1', String as = '3', String state = 'post'}) => Game()
  ..id = 'g1'
  ..league = 'Test League'
  ..sport = 'Soccer'
  ..home = 'North Harbour'
  ..away = 'South Valley'
  ..homeId = '1'
  ..awayId = '2'
  ..state = state
  ..homeScore = hs
  ..awayScore = as
  ..clock = state == 'in' ? "60'" : '';

// newest first, as the summary's are
MatchInfo info(List<Ev> oldestFirst) => MatchInfo(oldestFirst.reversed.toList(), const [], const [], '', '');

void main() {
  setUp(() {
    SharedPreferences.setMockInitialValues({});
    Sports.i.hidden = {};
  });

  final goals = [
    Ev('goal', "12'", '2', 'Ana Le Roux', '', 0),
    Ev('yellow', "20'", '1', 'Bo Card', '', 1),
    Ev('goal', "30'", '1', 'Solo', '', 2),
    Ev('pen', "50'", '2', 'Ana Le Roux', '', 3),
    Ev('own', "70'", '2', 'Cy Back', '', 4),
  ];

  test("each side's scorers, one name with all its minutes", () {
    expect(scorersOf(info(goals), game()), ("Solo 30'", "Le Roux 12', 50' (P) · Back 70' (OG)"));
    expect(scorersOf(null, game()), ('', ''));
    expect(scorersOf(info([]), game()), ('', ''));
  });

  test('an own goal goes to the side it counted for', () {
    // the line names the scorer's own side here: only the other way comes to 1 - 2
    final l = info([Ev('own', "5'", '1', 'Cy Back', '', 0), Ev('goal', "9'", '1', 'Solo', '', 1), Ev('goal', "80'", '2', 'Ana Le Roux', '', 2)]);
    expect(scorersOf(l, game(hs: '1', as: '2')), ("Solo 9'", "Back 5' (OG) · Le Roux 80'"));
  });

  for (final look in ['featured', 'classic']) {
    for (final w in [320.0, 390.0]) {
      testWidgets('the score shows who scored and fits ($look, $w)', (t) async {
        t.view.physicalSize = Size(w, 800);
        t.view.devicePixelRatio = 1;
        addTearDown(t.view.reset);
        AppPrefs.i.setBoardLook(look);
        await t.pumpWidget(MaterialApp(home: Scaffold(body: ListView(children: [GameScoreCard(game(), info: info(goals))]))));
        await t.pump();
        expect(rowLook, look == 'featured');
        expect(find.textContaining("Solo 30'"), findsOneWidget);
        expect(find.textContaining("Le Roux 12', 50' (P)"), findsOneWidget);
        expect(t.takeException(), isNull);
      });
    }
  }

  testWidgets("a game held offers to open it, Multi for one on now, and takes its competition off", (t) async {
    var opened = 0;
    await t.pumpWidget(MaterialApp(home: Scaffold(body: GameRowCard(game(state: 'in'), open: () => opened++))));
    Future<void> hold() async {
      await t.longPress(find.text('North Harbour').first);
      await t.pumpAndSettle();
    }

    await hold();
    expect(find.text('Watch in Multi'), findsOneWidget);
    await t.tap(find.text('Open'));
    await t.pumpAndSettle();
    expect(opened, 1);
    await hold();
    await t.tap(find.text('Take off Test League'));
    await t.pump();
    await t.pump(const Duration(milliseconds: 500));
    expect(Sports.i.hidden, {'Test League'});
    expect(find.text('Test League is off'), findsOneWidget);
    expect((await SharedPreferences.getInstance()).getStringList('sports_hidden'), ['Test League']);
    // gone by itself in two seconds
    await t.pump(const Duration(seconds: 2));
    await t.pump(const Duration(milliseconds: 400));
    await t.pump();
    expect(find.text('Test League is off'), findsNothing);
  });

  testWidgets('the notice with Undo: it undoes, and never follows into another page', (t) async {
    t.view.physicalSize = const Size(320, 640);
    t.view.devicePixelRatio = 1;
    addTearDown(t.view.reset);
    var undone = 0;
    final nav = GlobalKey<NavigatorState>();
    await t.pumpWidget(MaterialApp(navigatorKey: nav, navigatorObservers: [UprightWatch()], home: Builder(builder: (c) => TextButton(onPressed: () => toast(c, 'A Very Long Competition Name Of Somewhere is off', undo: () => undone++), child: const Text('go')))));
    await t.tap(find.text('go'));
    await t.pump(const Duration(milliseconds: 400));
    expect(t.takeException(), isNull);
    await t.tap(find.text('Undo'));
    await t.pump();
    expect(undone, 1);
    expect(find.text('Undo'), findsNothing);
    await t.tap(find.text('go'));
    await t.pump(const Duration(milliseconds: 400));
    expect(find.text('Undo'), findsOneWidget);
    nav.currentState!.push(MaterialPageRoute<void>(builder: (_) => const Scaffold(body: Text('a game'))));
    await t.pumpAndSettle();
    expect(find.text('a game'), findsOneWidget);
    expect(find.text('Undo'), findsNothing);
    await t.pump(const Duration(seconds: 3));
  });

  testWidgets('a game over has no Multi', (t) async {
    await t.pumpWidget(MaterialApp(home: Scaffold(body: GameRowCard(game(), open: () {}))));
    await t.longPress(find.text('North Harbour').first);
    await t.pumpAndSettle();
    expect(find.text('Watch in Multi'), findsNothing);
    expect(find.text('Take off Test League'), findsOneWidget);
  });
}
