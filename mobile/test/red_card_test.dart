import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/game_facts.dart';
import 'package:lumen_mobile/match_info.dart';
import 'package:lumen_mobile/red_card.dart';
import 'package:lumen_mobile/sports_brain.dart';
import 'package:lumen_mobile/sports_list.dart';
import 'package:lumen_mobile/store.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'match_stats_test.dart' show roma;

void main() {
  setUp(() async {
    SharedPreferences.setMockInitialValues({});
    FlutterSecureStorage.setMockInitialValues({});
    await Store.i.load().catchError((_) {});
  });

  test('a card sent off is counted for its side, and kept with the game', () {
    final g = roma()..awayReds = 2;
    expect(Game.fromJson(jsonDecode(jsonEncode(g.toJson())) as Map).awayReds, 2);
    expect(Game.fromJson({}).homeReds, 0);
  });

  test("the scoreboard's red cards, each on its side", () {
    Map side(String id, String at) => {'homeAway': at, 'score': '1', 'team': {'id': id, 'displayName': 'T$id'}};
    final body = jsonEncode({
      'events': [
        {
          'id': '9',
          'competitions': [
            {
              'id': '9',
              'competitors': [side('1', 'home'), side('2', 'away')],
              'status': {'type': {'state': 'in', 'shortDetail': "80'"}},
              'details': [
                {'redCard': true, 'team': {'id': '2'}},
                {'redCard': false, 'yellowCard': true, 'team': {'id': '1'}},
              ],
            },
          ],
        },
      ],
    });
    final g = parseBoard(['soccer/ita.1', body, 'Serie A', 'Soccer']).single;
    expect((g.homeReds, g.awayReds), (0, 1));
  });

  for (final w in [320.0, 440.0]) {
    testWidgets('red cards by the score, which stays in the middle; the competition not named ($w)', (t) async {
      t.view.physicalSize = Size(w, 900);
      t.view.devicePixelRatio = 1;
      addTearDown(t.view.reset);
      Finder dash(Type of) => find.descendant(of: find.byType(of), matching: find.text(' - '));
      final g = roma()
        ..state = 'in'
        ..homeScore = '2'
        ..awayScore = '1'
        ..awayReds = 1;
      await t.pumpWidget(MaterialApp(home: Scaffold(body: ScoreLine(g))));
      expect(t.takeException(), isNull);
      expect(t.getCenter(dash(ScoreLine)).dx, closeTo(w / 2, 1));
      final red = Ev('red', "80'", g.awayId, 'Enzo T', '', 2, twice: true);
      final info = MatchInfo([red, Ev('yellow', "74'", g.awayId, 'Enzo T', '', 1)], const [], const [], '', '');
      await t.pumpWidget(MaterialApp(home: Scaffold(body: GameFactsPage(g, info: info, watch: () {}, tab: 0, pick: (_) {}, children: [ActionsTab(info, g, plain: true)]))));
      expect(t.takeException(), isNull);
      expect(t.getCenter(dash(GameFactsPage).first).dx, closeTo(w / 2, 1));
      expect(find.byType(TwoCards), findsOneWidget);
      expect(find.text(g.league), findsNothing);
      expect(t.widgetList<CardedScore>(find.byType(CardedScore)).map((c) => c.reds), containsAll([0, 1]));
    });
  }
}
