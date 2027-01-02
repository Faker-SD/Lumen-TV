import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/calendar_brain.dart';
import 'package:lumen_mobile/calendar_data.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:lumen_mobile/addons.dart';
import 'package:lumen_mobile/home.dart' show PosterCard;
import 'package:lumen_mobile/library_page.dart';
import 'package:lumen_mobile/seen.dart';
import 'package:lumen_mobile/shelf_data.dart';
import 'package:lumen_mobile/store.dart';
import 'package:shared_preferences/shared_preferences.dart';

// The Library on the phone: each title on its list, and moved by hand.

final now = DateTime(2027, 1, 14, 9);

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  setUp(() async {
    FlutterSecureStorage.setMockInitialValues({});
    SharedPreferences.setMockInitialValues({
      'library': [
        jsonEncode({'id': 'tt1', 'type': 'series', 'name': 'Northbound', 'releaseInfo': '2025-'}),
        jsonEncode({'id': 'tt2', 'type': 'movie', 'name': 'The Glass Orchard', 'releaseInfo': '2024'}),
      ],
      'progress': [
        jsonEncode({'meta': 'tt3', 'type': 'series', 'video': 'tt3:1:2', 'name': 'Ember Line', 'what': 'S1 E2', 'pos': 600000, 'dur': 3000000, 'at': 1000}),
      ],
      'seen_eps': jsonEncode({
        'tt4:1:2': [1, 1, 900],
        'tt5': [1, 1, 800],
        'match-77': [1, 1, 950],
      }),
    });
    await Store.i.load().catchError((_) {});
    await Seen.i.reread();
    await ShelfData.i.reread();
    Calendar.i.show(const [
      AirShow('tt4', 'series', 'Old Harbour', '', '', [AirEp('tt4:1:2', 1, 2, '', '', '2009-02-01')], 1),
      AirShow('tt5', 'movie', 'Paper Moons', '', '', [], 1),
    ]);
  });

  testWidgets('each on its list, and one moved to On hold stays there', (t) async {
    t.view.physicalSize = const Size(390, 844);
    t.view.devicePixelRatio = 1;
    addTearDown(t.view.reset);
    await t.pumpWidget(MaterialApp(theme: ThemeData.dark(), home: LibraryPage(now: now)));
    await t.pumpAndSettle();
    // opens on Watching
    expect(find.text('Ember Line'), findsWidgets);
    expect(find.text('Northbound'), findsNothing);
    expect({for (final x in ShelfData.i.all(now: now)) x.name: x.shelf.name}, {
      'Ember Line': 'watching',
      'Old Harbour': 'completed',
      'Paper Moons': 'completed',
      'Northbound': 'plan',
      'The Glass Orchard': 'plan',
    });
    await t.tap(find.byIcon(Icons.more_horiz_rounded));
    await t.pumpAndSettle();
    await t.tap(find.widgetWithText(ListTile, 'On hold'));
    await t.pump(const Duration(seconds: 1));
    await t.pump(const Duration(seconds: 5));
    await t.pumpAndSettle();
    expect(find.text('Nothing being watched'), findsNothing, reason: 'it opens on all when nothing is being watched');
    expect(ShelfData.i.all(now: now).firstWhere((x) => x.id == 'tt3').shelf.name, 'hold');
    // what goes to the account, and a later word from another device
    final up = await ShelfData.i.share(null);
    expect((up!['v'] as Map).keys, ['tt3']);
    expect(await ShelfData.i.share(up), null);
    await ShelfData.i.share({
      'v': {
        'tt3': ['dropped', DateTime.now().millisecondsSinceEpoch + 5000, 'series', 'Ember Line', ''],
      },
    });
    expect(ShelfData.i.quiet(), {'tt3'});
    expect(t.takeException(), isNull);
  });

  testWidgets('a film held: planned, then watched, and off Continue watching', (t) async {
    addTearDown(t.view.reset);
    t.view.devicePixelRatio = 1;
    final film = Preview({'id': 'tt9', 'type': 'movie', 'name': 'Salt Road', 'releaseInfo': '2026'});
    Store.i.progress['tt9'] = Progress(metaId: 'tt9', type: 'movie', videoId: 'tt9', name: 'Salt Road', posMs: 600000, durMs: 6000000);
    Future<void> hold() async {
      await t.longPressAt(t.getTopLeft(find.byType(PosterCard)) + const Offset(40, 60));
      await t.pumpAndSettle();
      // the made-up film has no picture to ready
      final e = t.takeException();
      expect(e == null || '$e'.contains('no picture'), true, reason: '$e');
    }

    for (final size in const [Size(320, 568), Size(1180, 820), Size(390, 844)]) {
      t.view.physicalSize = size;
      await t.pumpWidget(MaterialApp(theme: ThemeData.dark(), home: Scaffold(body: Align(alignment: Alignment.topLeft, child: SizedBox(height: 260, child: PosterCard(film, sub: '2026', onTap: () {}))))));
      await hold();
      expect(find.text('Go to details'), findsOneWidget, reason: '$size');
      Navigator.of(t.element(find.text('Go to details'))).pop();
      await t.pumpAndSettle();
    }
    await hold();
    await t.tap(find.text('Plan to watch'));
    await t.pumpAndSettle();
    expect(ShelfData.i.all(now: now).firstWhere((x) => x.id == 'tt9').shelf.name, 'plan');
    await t.pump(const Duration(seconds: 5));
    await t.pumpAndSettle();
    await hold();
    expect(find.text('In your Library · Plan to watch'), findsOneWidget);
    await t.tap(find.text('Mark as watched'));
    await t.pumpAndSettle();
    expect(Seen.i.done('tt9'), true);
    expect(Store.i.progress.containsKey('tt9'), false);
    await t.pump(const Duration(seconds: 5));
    await t.pumpAndSettle();
  });

  test('a live event, a channel and the list\'s own films have no such menu', () {
    expect(hasTitleMenu(Preview({'id': 'iptv:7', 'type': 'movie', 'name': 'x'})), false);
    expect(hasTitleMenu(Preview({'id': 'match-7', 'type': 'events', 'name': 'x'})), false);
    expect(hasTitleMenu(Preview({'id': 'tt7', 'type': 'series', 'name': 'x'})), true);
  });
}
