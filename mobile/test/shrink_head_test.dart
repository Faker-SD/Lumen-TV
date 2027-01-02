import 'package:flutter/material.dart' hide TableRow;
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/game_facts.dart';
import 'package:lumen_mobile/league_page.dart';
import 'package:lumen_mobile/match_info.dart';
import 'package:lumen_mobile/plain_table.dart';
import 'package:lumen_mobile/shrink_head.dart';
import 'package:lumen_mobile/sports.dart';
import 'package:lumen_mobile/sports_brain.dart';
import 'package:lumen_mobile/store.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'match_stats_test.dart' show roma;

final rows = [
  for (var i = 1; i <= 20; i++)
    TableRow('$i', i == 3 ? 'A Team With Quite A Long Name' : 'Team $i', '', '$i', '17', i.isEven ? '+2$i' : '-3', '${60 - i}', '13', '3', '', ties: '1', goalsFor: '42', goalsAgainst: '20', zone: i < 5 ? '5CC97B' : ''),
];

void main() {
  setUp(() async {
    SharedPreferences.setMockInitialValues({});
    FlutterSecureStorage.setMockInitialValues({});
    await Store.i.load().catchError((_) {});
  });

  for (final w in [320.0, 440.0]) {
    testWidgets('the head shrinks a point for a point, both ways, with no jump ($w)', (t) async {
      t.view.physicalSize = Size(w, 800);
      t.view.devicePixelRatio = 1;
      addTearDown(t.view.reset);
      final g = roma()..homeScore = '5';
      final info = MatchInfo([for (var i = 5; i > 0; i--) Ev('goal', "${i * 9}'", '1', 'Name Surname$i', '', i)], const [], const [], '', '');
      var tab = 1;
      late StateSetter set;
      await t.pumpWidget(MaterialApp(home: Scaffold(body: StatefulBuilder(builder: (_, s) {
        set = s;
        return GameFactsPage(g, info: info, watch: () {}, tab: tab, pick: (i) => set(() => tab = i), children: [for (var i = 0; i < 30; i++) SizedBox(height: 60, child: Text('tab $tab line $i'))]);
      }))));
      double tabs() => t.getTopLeft(find.byType(WordTabs)).dy;
      expect(t.takeException(), isNull);
      final large = tabs();
      var last = large;
      final sc = t.widget<CustomScrollView>(find.byType(CustomScrollView)).controller!;
      for (var y = 0.0; y <= 400; y += 7) {
        sc.jumpTo(y);
        await t.pump();
        expect(t.takeException(), isNull);
        expect(last - tabs(), inInclusiveRange(0, 7.01), reason: 'at $y');
        last = tabs();
      }
      expect(last, ShrinkScroll.barTall, reason: 'one line, then the tabs');
      // another tab, read down: its top, the head as small
      set(() => tab = 3);
      await t.pump();
      expect(tabs(), last);
      expect(find.text('tab 3 line 0'), findsOneWidget);
      await t.pumpAndSettle();
      for (var y = sc.offset; y >= 0; y -= 7) {
        sc.jumpTo(y);
        await t.pump();
        expect(tabs() - last, inInclusiveRange(0, 7.01));
        last = tabs();
      }
      sc.jumpTo(0);
      await t.pump();
      expect(tabs(), large);
    });

    testWidgets("a competition's table fits with every number, and its page too ($w)", (t) async {
      t.view.physicalSize = Size(w, 1200);
      t.view.devicePixelRatio = 1;
      addTearDown(t.view.reset);
      Sports.i.today = [roma()..homeScore = '1'];
      for (final short in [true, false]) {
        await t.pumpWidget(MaterialApp(home: Scaffold(body: ListView(children: [PlainTable(rows, path: 'soccer/ita.1', league: 'Serie A', short: short)]))));
        expect(t.takeException(), isNull);
        expect(find.text('42-20'), short ? findsNothing : findsWidgets);
      }
      Sports.i.logos['Serie A'] = '';
      await t.pumpWidget(const MaterialApp(home: LeaguePage(League('soccer/ita.1', 'Serie A', 'Soccer'))));
      await t.pump(const Duration(milliseconds: 300));
      expect(t.takeException(), isNull);
      expect(find.text('Italy'), findsOneWidget);
      await t.pumpWidget(const SizedBox());
      await t.pump(const Duration(seconds: 25));
      Sports.i.today = [];
    });
  }
}
