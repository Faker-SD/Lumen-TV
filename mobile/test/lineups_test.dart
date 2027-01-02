import 'dart:convert';
import 'dart:typed_data';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/face.dart';
import 'package:lumen_mobile/lineups.dart';
import 'package:lumen_mobile/match_info.dart';
import 'package:lumen_mobile/match_more.dart';
import 'package:lumen_mobile/sports_brain.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'match_stats_test.dart' show roma;

/// A cut-out: a head [w] wide at [cx],[top], on a neck, and shoulders when [torso].
Uint8List cutOut(int iw, int ih, double cx, double top, double w, {bool torso = true}) {
  final b = Uint8List(iw * ih * 4);
  final tall = w * 1.35;
  for (var y = 0; y < ih; y++) {
    for (var x = 0; x < iw; x++) {
      final dx = (x - cx) / (w / 2), dy = (y - top - tall / 2) / (tall / 2);
      final head = dx * dx + dy * dy <= 1, neck = y > top + tall * 0.8 && (x - cx).abs() < w * 0.3;
      final body = torso && y > top + tall * 1.2 && (x - cx).abs() < w * (1.0 + (y - top - tall * 1.2) / ih);
      if (head || neck || body) b[(y * iw + x) * 4 + 3] = 255;
    }
  }
  return b;
}

Map _man(String name, String no, String pos, int place, {bool starter = true}) => {
      'starter': starter,
      'jersey': no,
      'formationPlace': '$place',
      'athlete': {'id': '', 'displayName': name, 'shortName': name},
      'position': {'abbreviation': pos},
    };

List _eleven(String t) => [
      for (final (i, p) in ['G', 'CD-R', 'CD', 'CD-L', 'RM', 'CM-R', 'CM', 'CM-L', 'LM', 'CF-R', 'CF-L'].indexed) _man('$t ${p.replaceAll('-', '')}', '${i + 1}', p, i + 1),
      _man('$t Sub', '20', 'M', 0, starter: false),
    ];

Map _past(String id, String mine, String other, String r, String mineG, String otherG, {bool home = true, int day = 1}) => {
      'id': id,
      'gameDate': '2026-12-${'$day'.padLeft(2, '0')}T12:00Z',
      'gameResult': r,
      'homeTeamId': home ? mine : other,
      'awayTeamId': home ? other : mine,
      'homeTeamScore': home ? mineG : otherG,
      'awayTeamScore': home ? otherG : mineG,
      'opponent': {'id': other, 'displayName': 'Other'},
    };

final reply = jsonEncode({
  'rosters': [
    {'team': {'id': '1', 'displayName': 'Red Town'}, 'formation': '3-5-2', 'roster': _eleven('R')},
    {'team': {'id': '2', 'displayName': 'Blue City'}, 'formation': '?', 'roster': _eleven('B')},
  ],
  'lastFiveGames': [
    {'team': {'id': '2'}, 'events': [_past('a', '2', '8', 'W', '3', '0', day: 3), _past('b', '2', '9', 'D', '4', '4', day: 5), _past('c', '2', '7', 'W', '3', '2', home: false, day: 9)]},
    {'team': {'id': '1'}, 'events': [_past('d', '1', '8', 'L', '0', '3', day: 9), _past('e', '1', '9', 'D', '0', '0', day: 5), _past('f', '1', '7', 'L', '1', '2', home: false, day: 3)]},
  ],
  'leaders': [
    {'team': {'id': '1'}, 'leaders': [{'displayName': 'Shots', 'leaders': [{'displayValue': '2', 'athlete': {'id': '5', 'displayName': 'Leo Example'}}]}, {'displayName': 'Saves', 'leaders': [{'displayValue': '0', 'athlete': {'displayName': 'No One'}}]}]},
    {'team': {'id': '2'}, 'leaders': [{'displayName': 'Accurate passes', 'leaders': [{'displayValue': '31', 'athlete': {'id': '6', 'displayName': 'Max Surname-Longer'}}]}]},
  ],
  'gameInfo': {
    'venue': {'fullName': 'Town Ground', 'address': {'city': 'Town', 'country': 'Italy'}},
    'attendance': 61234,
    'officials': [{'fullName': 'Fourth Man', 'position': {'name': 'Fourth Official'}}, {'fullName': 'Ref Eree', 'position': {'name': 'Referee'}}],
  },
  'standings': {
    'groups': [
      {
        'standings': {
          'entries': [
            for (final (id, n) in [('1', 'Red Town'), ('5', 'Else'), ('2', 'Blue City')])
              {'id': id, 'team': n, 'stats': [for (final e in {'gamesPlayed': '17', 'wins': '10', 'ties': '3', 'losses': '4', 'pointDifferential': '+23', 'points': '33'}.entries) {'name': e.key, 'displayValue': e.value}]},
          ],
        },
      },
    ],
  },
});

Game town() => roma()..networks = ['Paramount+', 'CBS Sports Golazo', 'A Channel With A Long Name'];

void main() {
  setUp(() => SharedPreferences.setMockInitialValues({}));

  test('a face is found as large in a torso as in a head alone', () {
    final body = headOf(cutOut(600, 436, 300, 20, 66), 600, 436)!, alone = headOf(cutOut(350, 254, 180, 10, 150), 350, 254)!;
    expect(body.center.dx, closeTo(300, 4));
    expect(body.width / 66, closeTo(alone.width / 150, 0.25), reason: 'the same share of the circle');
    expect(body.top, lessThan(20));
    expect(body.bottom, inInclusiveRange(20 + 66 * 1.3, 20 + 66 * 1.9));
    expect(headOf(Uint8List(100 * 100 * 4)..fillRange(0, 40000, 255), 100, 100), null, reason: 'a photo with its background');
    expect(headOf(Uint8List(100 * 100 * 4), 100, 100), null);
  });

  test('the eleven stand as the formation says, each line from their own left', () {
    final i = parseSummary(reply, town())!;
    expect([for (final l in pitchLines(i.lineups.first)) [for (final p in l) p.position]], [
      ['G'],
      ['CD-L', 'CD', 'CD-R'],
      ['LM', 'CM-L', 'CM', 'CM-R', 'RM'],
      ['CF-L', 'CF-R'],
    ]);
    final odd = pitchLines(i.lineups.last);
    expect(odd.expand((l) => l), hasLength(11), reason: 'no formation: by where each plays');
    expect(odd.every((l) => l.length <= 5), true);
  });

  test('form newest first, the referee and not another, and what the games say', () {
    final m = parseSummary(reply, town())!.more;
    expect([for (final x in m.homeForm) (x.result, x.own, x.theirs, x.home)], [('L', '0', '3', true), ('D', '0', '0', true), ('L', '1', '2', false)]);
    expect(m.referee, 'Ref Eree');
    expect((m.stadium, m.city, m.crowd, m.capacity), ('Town Ground', 'Town, Italy', '61,234', ''));
    expect([for (final b in m.homeBest) b.name], ['Leo Example'], reason: 'nought is no best');
    expect(insightsOf('Red', m.homeForm, soccer: true), ['Red are winless in their last three games', "Red haven't scored in their last two games"]);
    expect(insightsOf('Blue', m.awayForm, soccer: true), ['Blue scored 10 goals in their last three games', 'Blue let in 6 goals in their last three games']);
    expect(insightsOf('Blue', m.awayForm.take(2).toList(), soccer: true), isEmpty);
  });

  for (final w in [320.0, 440.0]) {
    testWidgets('the line-ups and the rest of Facts fit ($w)', (t) async {
      t.view.physicalSize = Size(w, 3000);
      t.view.devicePixelRatio = 1;
      addTearDown(t.view.reset);
      final g = town(), i = parseSummary(reply, g)!;
      await t.pumpWidget(MaterialApp(home: Scaffold(body: ListView(children: [LineupsTab(i, g)]))));
      await t.pump(const Duration(milliseconds: 100));
      expect(t.takeException(), isNull);
      // seen from behind the game: the top side's right is at the left
      expect(t.getCenter(find.textContaining('R RM').first).dx, lessThan(t.getCenter(find.textContaining('R LM').first).dx));
      expect(t.getCenter(find.textContaining('B LM').first).dx, lessThan(t.getCenter(find.textContaining('B RM').first).dx));
      var table = 0;
      await t.pumpWidget(MaterialApp(home: Scaffold(body: ListView(children: [MoreFacts(i.more, i.table, g, onTable: () => table++, box: (c) => c)]))));
      await t.pump(const Duration(milliseconds: 100));
      expect(t.takeException(), isNull);
      for (final s in ['Top players', 'Team form', 'Insights', 'Town Ground', 'Ref Eree', '33']) {
        expect(find.text(s), findsWidgets, reason: s);
      }
      await t.tap(find.text('Serie A'));
      expect(table, 1);
      await t.pumpWidget(const SizedBox());
      await t.pump(const Duration(seconds: 12));
    });
  }
}
