import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/match_info.dart';
import 'package:lumen_mobile/match_stats.dart';
import 'package:lumen_mobile/sports_brain.dart';
import 'package:shared_preferences/shared_preferences.dart';

Game roma({String state = 'in', String clock = "19'", String color = '990A2C', String away = '0A3D91'}) => Game()
  ..id = 'x'
  ..sport = 'Soccer'
  ..league = 'Serie A'
  ..home = 'Red Town'
  ..away = 'Blue City'
  ..homeId = '1'
  ..awayId = '2'
  ..homeColor = color
  ..awayColor = away
  ..awayAlt = 'F2C230'
  ..homeScore = '0'
  ..awayScore = '0'
  ..state = state
  ..clock = clock;

Map _team(String id, Map<String, String> st) => {
      'team': {'id': id},
      'statistics': [for (final e in st.entries) {'name': e.key, 'displayValue': e.value}],
    };
Map _play(String type, String team, num sec) => {
      'play': {
        'type': {'type': type},
        'team': {'displayName': team},
        'clock': {'value': sec},
      },
    };

String reply({bool stats = true}) => jsonEncode({
      'header': {
        'competitions': [
          {
            'competitors': [
              {'team': {'id': '1', 'displayName': 'Red Town'}},
              {'team': {'id': '2', 'displayName': 'Blue City'}},
            ],
          },
        ],
      },
      'boxscore': {
        'teams': [
          if (stats) _team('2', {'possessionPct': '42.6', 'totalShots': '4', 'shotsOnTarget': '1', 'wonCorners': '2', 'other': '3'}),
          if (stats) _team('1', {'possessionPct': '57.4', 'totalShots': '0', 'shotsOnTarget': '1', 'wonCorners': '3'}),
        ],
      },
      'commentary': [
        if (stats) ...[_play('corner-awarded', 'Red Town', 120), _play('shot-on-target', 'Blue City', 420), _play('foul', 'Blue City', 500), _play('shot-blocked', 'Blue City', 840), _play('goal---header', 'Nobody', 900)],
      ],
    });

void main() {
  setUp(() => SharedPreferences.setMockInitialValues({}));

  test("each side's numbers go to its side, in order, the better one told", () {
    final l = parseSummary(reply(), roma())!.stats;
    expect([for (final s in l) (s.label, s.home, s.away, s.lead)], [('Ball possession', '57%', '43%', 1), ('Total shots', '0', '4', -1), ('Shots on target', '1', '1', 0), ('Corners', '3', '2', 1)]);
    expect(parseSummary(reply(), roma(state: 'pre'))!.stats, isEmpty, reason: "before a game they're the season's");
  });

  test('momentum leans to whoever pressed', () {
    final b = parseSummary(reply(), roma())!.beats;
    expect([for (final x in b) (x.home, x.kind)], [(true, 'corner'), (false, 'onTarget'), (false, 'shot')], reason: 'not a foul, nor a side not in it');
    final v = momentumOf(b, 19);
    expect(v[4], greaterThan(0));
    expect(v[14], closeTo(-1, 0.01));
  });

  test("two sides too alike: the second takes its other colour; a dark one is lifted", () {
    expect(sideColors(roma(away: '9A1030')).$2, const Color(0xFFF2C230));
    expect(sideColors(roma(color: '000000')).$1.computeLuminance(), greaterThan(0.05));
    final (h, a) = sideColors(roma());
    expect(h == a, false);
  });

  for (final w in [320.0, 440.0]) {
    testWidgets('momentum and the numbers fit ($w)', (t) async {
      t.view.physicalSize = Size(w, 900);
      t.view.devicePixelRatio = 1;
      addTearDown(t.view.reset);
      for (final g in [roma(), roma(clock: 'HT'), roma(state: 'post', clock: 'FT')]) {
        final i = parseSummary(reply(), g)!;
        await t.pumpWidget(MaterialApp(home: Scaffold(body: ListView(children: [StatsCard(i.stats, i.beats, g)]))));
        expect(t.takeException(), isNull);
      }
      expect(find.text('Momentum'), findsOneWidget);
      expect(find.text('57%'), findsOneWidget);
    });
  }

  testWidgets('what Watch opens is chosen', (t) async {
    bool? got;
    await t.pumpWidget(MaterialApp(home: Scaffold(body: Builder(builder: (c) => TextButton(onPressed: () async => got = await pickWatch(c, true), child: const Text('hold'))))));
    await t.tap(find.text('hold'));
    await t.pumpAndSettle();
    await t.tap(find.text('The channel'));
    await t.pumpAndSettle();
    expect(got, false);
  });
}
