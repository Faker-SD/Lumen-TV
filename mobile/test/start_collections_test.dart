import 'dart:convert';
import 'dart:io';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/collections.dart';
import 'package:lumen_mobile/net_image.dart';
import 'package:lumen_mobile/prefs.dart';
import 'package:lumen_mobile/start_collections.dart';
import 'package:shared_preferences/shared_preferences.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  Future<void> open(Map<String, Object> kept, {String key = 'k'}) async {
    SharedPreferences.setMockInitialValues(kept);
    AppPrefs.i.tmdbKey = key;
    await Collections.i.load();
  }

  List<String> ids() => [for (final c in Collections.i.all) '${c['id']}'];
  Future<String?> saved() async => (await SharedPreferences.getInstance()).getString('collections');

  test('the four show with a TMDB key, and nothing is saved by looking', () async {
    await open({});
    expect(ids(), ['discover', 'streaming', 'genres', 'decades']);
    expect(Collections.i.offersStart, isFalse);
    expect(await saved(), isNull);
  });

  test('no key: none, and one card offers them until it is sent away', () async {
    await open({}, key: '');
    expect(ids(), isEmpty);
    expect(Collections.i.offersStart, isTrue);
    await StartCollections.hideNote();
    expect(Collections.i.offersStart, isFalse);
  });

  test('one taken off stays off, and all of them too', () async {
    await open({});
    await Collections.i.remove(Collections.i.all[1]);
    await Collections.i.load();
    expect(ids(), ['discover', 'genres', 'decades']);
    while (Collections.i.all.isNotEmpty) {
      await Collections.i.remove(Collections.i.all.first);
    }
    await Collections.i.load();
    expect(ids(), isEmpty);
    expect(await saved(), '[]');
  });

  test("someone's own are left as they are, and can add these", () async {
    await open({'collections': '[{"id":"mine","title":"Mine","folders":[]}]'});
    expect(ids(), ['mine']);
    await Collections.i.addStart();
    expect(ids(), ['mine', 'discover', 'streaming', 'genres', 'decades']);
    expect(await Collections.i.missingStart(), isEmpty);
  });

  test('every folder has its cover, sources TMDB takes, and the TV has the same list', () async {
    final text = File('assets/collections/start.json').readAsStringSync();
    expect(File('../launcher/src/main/assets/collections/start.json').readAsStringSync(), text);
    const known = {'withGenres', 'withOriginalLanguage', 'releaseDateGte', 'releaseDateLte', 'voteCountGte', 'watchRegion', 'withWatchProviders'};
    final seen = <String>{};
    for (final c in jsonDecode(text) as List) {
      for (final f in c['folders'] as List) {
        expect(seen.add('${f['id']}'), isTrue);
        final name = ourPicture('${f['coverImageUrl']}')!.assetName;
        expect(File(name).existsSync(), isTrue, reason: name);
        expect(File('../launcher/src/main/$name').existsSync(), isTrue, reason: name);
        expect(File('../launcher/src/main/assets/collections/bg/${f['id']}.jpg').existsSync(), isTrue);
        expect(f['sources'], isNotEmpty);
        for (final s in f['sources'] as List) {
          expect(s['provider'], 'tmdb');
          expect(known.containsAll((s['filters'] as Map).keys), isTrue);
        }
      }
    }
    expect(seen, hasLength(39));
    expect(ourPicture('https://x.test/a.jpg'), isNull);
  });

  testWidgets('the card says what it needs', (t) async {
    await t.pumpWidget(const MaterialApp(home: Scaffold(body: StartNote())));
    expect(find.text('Add my free key'), findsOneWidget);
    await t.tap(find.text('Add my free key'));
    await t.pumpAndSettle();
    expect(find.textContaining('themoviedb.org'), findsOneWidget);
    expect(find.text('Save'), findsOneWidget);
  });
}
