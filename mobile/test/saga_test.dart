import 'dart:convert';
import 'dart:io';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/calendar_brain.dart';
import 'package:lumen_mobile/prefs.dart';
import 'package:lumen_mobile/saga_brain.dart';
import 'package:lumen_mobile/saga_data.dart';
import 'package:lumen_mobile/saga_page.dart';
import 'package:lumen_mobile/seen.dart';
import 'package:lumen_mobile/store.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:shared_preferences/shared_preferences.dart';

// The sagas: the list itself, how far along you are, and the page.

final all = readSagas(jsonDecode(File('assets/sagas/sagas.json').readAsStringSync()));
Saga saga(String id) => all.firstWhere((s) => s.id == id);

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  test('the list: every route has the same titles, each once', () {
    expect(all.length, greaterThan(200));
    expect(sagaGroups(all), hasLength(8));
    expect([for (final s in all) if (s.group == 'Anime') s.id], containsAll(['naruto', 'dragon-ball', 'one-piece']));
    expect([for (final s in all) if (s.group == 'Anime') s.id].length, greaterThan(50));
    expect(all.every((s) => s.group.isNotEmpty && s.routes.every((r) => r.chapters.every((c) => c.titles.isNotEmpty))), true);
    expect({for (final s in all) s.id}.length, all.length);
    for (final s in all) {
      for (final r in s.routes) {
        final keys = [for (final t in r.titles) t.key];
        expect(keys.toSet().length, keys.length, reason: '${s.id} ${r.name}');
        expect(keys.toSet(), {for (final t in s.titles) t.key}, reason: '${s.id} ${r.name}');
      }
      for (final t in s.titles) {
        expect(t.id, matches(r'^tt\d{7,8}$'));
        expect(t.year, inInclusiveRange(1930, 2027));
        expect(t.type, t.season != null ? 'series' : anyOf('series', 'movie'));
      }
    }
    final y = [for (final t in saga('rocky').titles) t.year];
    expect(y, [...y]..sort());
  });

  test('the same file as the TV\'s', () {
    expect(File('assets/sagas/sagas.json').readAsStringSync(), File('../launcher/src/main/assets/sagas.json').readAsStringSync());
  });

  final today = DateTime(2027, 1, 14);
  AirEp ep(int s, int e, String d) => AirEp('x:$s:$e', s, e, '', '', d);

  test('a season is done with its last episode, and what is not out does not count', () {
    final out = seasonsOut([ep(0, 1, '2020-01-01'), ep(1, 2, '2020-01-08'), ep(1, 1, '2020-01-01'), ep(2, 1, '2021-01-01'), ep(2, 2, '2027-05-01')], today);
    expect(out, {1: ['x:1:1', 'x:1:2'], 2: ['x:2:1']});
    const one = SagaTitle('x:1', 'x', 'series', 'X', 2020, 1), two = SagaTitle('x:2', 'x', 'series', 'X', 2021, 2), whole = SagaTitle('x:*', 'x', 'series', 'X', 2020, null);
    bool seen(String id) => id == 'x:1:1';
    expect(stopDone(one, seen: seen, out: out), 0.5);
    expect(stopDone(one, seen: (id) => id == 'x:1:2', out: out), 1);
    expect(stopDone(two, seen: seen, out: out), 0);
    expect(stopDone(whole, seen: seen, out: out), closeTo(1 / 3, 0.001));
    expect(stopDone(whole, seen: seen), 0, reason: 'nothing known of it yet');
    const film = SagaTitle('tt1', 'tt1', 'movie', 'F', 2000, null);
    expect(stopDone(film, seen: (_) => true), 1);
    expect(stopDone(film, seen: (_) => false, part: 1), 0.99);
    const r = SagaRoute('r', [SagaChapter('c', [one, two])]);
    expect(nextStop(r, (t) => t == one ? 1 : 0), two);
    expect(nextStop(r, (_) => 1), null);
  });

  test('an episode seen is a saga begun, its season known here or not', () {
    final had = seasonsSeen(['tt0108778:8:5', 'tt0075148', 'iptv:x']);
    expect(had, {'tt0108778', 'tt0108778:8'});
    expect(sagaBegun(saga('friends'), (0, 10), had), true);
    expect(sagaBegun(saga('friends'), (10, 10), had), false, reason: 'seen whole');
    expect(sagaBegun(saga('breaking-bad'), (0, 12), had), false);
    expect(sagaBegun(saga('rocky'), (2, 9), const {}), true);
  });

  test('a number that is another title is told', () {
    const t = SagaTitle('tt1', 'tt1', 'movie', 'The Matrix Reloaded', 2003, null);
    expect(sameTitle(t, 'Matrix recargado', '2003'), true);
    expect(sameTitle(t, 'The Matrix Reloaded', '2010'), true);
    expect(sameTitle(t, 'Cooking at home', '2010'), false);
    expect(sameTitle(t, 'Anything', ''), true);
    expect(sameTitle(const SagaTitle('a:5', 'a', 'series', 'Breaking Bad', 2012, 5), 'Otra', '2008-2013'), true);
  });

  group('the page', () {
    setUp(() async {
      FlutterSecureStorage.setMockInitialValues({});
      SharedPreferences.setMockInitialValues({
        'seen_eps': jsonEncode({'tt0075148': [1, 1, 5], 'tt0079817': [1, 1, 6]}),
      });
      await Store.i.load().catchError((_) {});
      await Seen.i.reread();
      Sagas.i.show(all, {});
    });

    testWidgets('all of them by kind, those begun first, and found by a title of theirs', (t) async {
      expect(rowSagas(all, Sagas.i.begun, 24).first.id, 'rocky');
      expect(rowSagas(all, Sagas.i.begun, 24), hasLength(24));
      for (final size in const [Size(320, 568), Size(1180, 820), Size(390, 844)]) {
        t.view.physicalSize = size;
        t.view.devicePixelRatio = 1;
        await t.pumpWidget(MaterialApp(theme: ThemeData.dark(), home: AllSagas(key: ValueKey(size))));
        await t.pump(const Duration(milliseconds: 300));
        expect(t.takeException(), isNull, reason: '$size');
      }
      addTearDown(t.view.reset);
      expect(find.text('Started'), findsOneWidget);
      expect(find.byType(SagaCard), findsOneWidget);
      await t.tap(find.text('Superheroes'));
      await t.pump();
      expect(find.text('Marvel Cinematic Universe'), findsOneWidget);
      await t.enterText(find.byType(TextField), 'skyfall');
      await t.pump();
      expect(find.text('James Bond'), findsOneWidget);
      expect(find.byType(SagaCard), findsOneWidget);
    });

    testWidgets('from all the sagas into one, and back to them', (t) async {
      t.view.physicalSize = const Size(390, 844);
      t.view.devicePixelRatio = 1;
      addTearDown(t.view.reset);
      await t.pumpWidget(MaterialApp(theme: ThemeData.dark(), home: Builder(builder: (c) => TextButton(onPressed: () => Navigator.of(c).push(MaterialPageRoute<void>(builder: (_) => const AllSagas())), child: const Text('movies')))));
      await t.tap(find.text('movies'));
      await t.pump();
      await t.pump(const Duration(milliseconds: 600));
      await t.tap(find.byType(SagaCard).first);
      await t.pump();
      await t.pump(const Duration(milliseconds: 600));
      expect(find.byType(SagaPage), findsOneWidget);
      // still there with the page scrolled down
      await t.drag(find.byType(ListView).first, const Offset(0, -500));
      await t.pump(const Duration(milliseconds: 600));
      await t.tap(find.byTooltip('Back').last);
      await t.pump();
      await t.pump(const Duration(milliseconds: 600));
      expect(find.byType(SagaPage), findsNothing);
      await t.tap(find.byTooltip('Back'));
      await t.pump();
      await t.pump(const Duration(milliseconds: 600));
      expect(find.byType(AllSagas), findsNothing);
    });

    testWidgets('Customize: a key at the top, a row, or off, kept', (t) async {
      t.view.physicalSize = const Size(320, 568);
      t.view.devicePixelRatio = 1;
      addTearDown(t.view.reset);
      expect(AppPrefs.i.sagasAt, 'top');
      var said = '';
      await t.pumpWidget(MaterialApp(theme: ThemeData.dark(), home: Scaffold(body: StatefulBuilder(builder: (_, set) => SagasPlace(onChanged: (v) => set(() => said = v))))));
      await t.tap(find.text('Row'));
      await t.pumpAndSettle();
      expect(said, 'row');
      expect(AppPrefs.i.sagasAt, 'row');
      expect((await SharedPreferences.getInstance()).getString('sagas_at'), 'row');
      expect(t.takeException(), isNull);
      await AppPrefs.i.setSagasAt('top');
    });

    testWidgets('says the next one, marks it by hand, and fits a small phone', (t) async {
      for (final size in const [Size(390, 844), Size(320, 568), Size(1180, 820)]) {
        t.view.physicalSize = size;
        t.view.devicePixelRatio = 1;
        await t.pumpWidget(MaterialApp(theme: ThemeData.dark(), home: SagaPage(saga('rocky'), key: ValueKey(size), ask: false)));
        await t.pump(const Duration(milliseconds: 300));
        expect(t.takeException(), isNull, reason: '$size');
      }
      addTearDown(t.view.reset);
      expect(Sagas.i.count(saga('rocky')), (2, 9));
      expect(find.text('2 of 9 watched'), findsOneWidget);
      expect(find.text('Continue · Rocky III'), findsOneWidget);
      await Sagas.i.mark(saga('rocky').titles[2], true);
      await t.pump();
      expect(find.text('Continue · Rocky IV'), findsOneWidget);
      await Sagas.i.mark(saga('rocky').titles[2], false);
      // marked seen: off Continue watching too (the owner, 2027-01-01); the others stay
      final iii = saga('rocky').titles[2].id;
      for (final id in [iii, 'tt0000001']) {
        Store.i.progress[id] = Progress(metaId: id, type: 'movie', videoId: id, name: 'x', posMs: 600000, durMs: 6000000);
      }
      await Sagas.i.mark(saga('rocky').titles[2], true);
      expect(Store.i.progress.keys, ['tt0000001']);
      await Sagas.i.mark(saga('rocky').titles[2], false);
      await Store.i.forget('tt0000001');
      Sagas.i.wrong.add('tt0084602');
      Sagas.i.changed();
      await t.pump();
      expect(find.text('2 of 8 watched'), findsOneWidget);
      Sagas.i.wrong.clear();
    });
  });
}
