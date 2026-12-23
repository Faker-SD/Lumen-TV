import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/iptv_library.dart';
import 'package:lumen_mobile/iptv_vod.dart';
import 'package:lumen_mobile/prefs.dart';
import 'package:lumen_mobile/store.dart';
import 'package:lumen_mobile/vod_lang.dart';
import 'package:shared_preferences/shared_preferences.dart';

// The IPTV's movies and series in one place (the owner, 2026-12-23, as his reference app): a grid first, the
// filters (Show, Sort by…) in a sheet, a category, search, and the languages kept from Settings.
Future<void> _boot(WidgetTester t) async {
  SharedPreferences.setMockInitialValues({});
  t.view.physicalSize = const Size(390 * 3, 844 * 3);
  t.view.devicePixelRatio = 3;
  addTearDown(t.view.reset);
  await t.runAsync(() async {
    await Store.i.load().catchError((_) {});
    await AppPrefs.i.load();
    await IptvLangs.i.set({});
  });
}

void main() {
  testWidgets('movies and series together, the filters sheet, a category and search', (t) async {
    await _boot(t);
    final v = IptvVod.i;
    v.movies = [
      for (var n = 0; n < 30; n++) IptvItem(0, 'movie', 'm$n', n.isEven ? 'Dune $n' : 'Cleopatra $n', '', n < 15 ? '1' : '2', 'mp4', '7.8', '2021', '', 1000 - n, n),
    ];
    v.series = [for (var n = 0; n < 10; n++) IptvItem(0, 'series', 's$n', 'Friends $n', '', '9', '', '8.0', '1994', '', 900 - n, 100 + n)];
    v.movieCats = {'1': 'Top IMDb movies', '2': 'Broadway'};
    v.seriesCats = {'9': 'Top series'};
    await t.pumpWidget(const MaterialApp(home: IptvLibrary()));
    await t.pump(const Duration(milliseconds: 200));
    expect(find.text('Movies & Series'), findsOneWidget);
    expect(find.textContaining('40 titles'), findsOneWidget);
    // Series alone, from the filters
    await t.tap(find.byIcon(Icons.tune_rounded));
    await t.pumpAndSettle();
    expect(find.text('Filters'), findsOneWidget);
    await t.tap(find.text('Series').last);
    await t.pump(const Duration(milliseconds: 200));
    await t.tap(find.text('Done'));
    await t.pumpAndSettle();
    expect(find.textContaining('10 titles'), findsOneWidget);
    // search: "friends 1" among them
    await t.tap(find.byIcon(Icons.search_rounded));
    await t.pump();
    await t.enterText(find.byType(TextField), 'friends 1');
    await t.pump(const Duration(milliseconds: 200));
    expect(find.textContaining('1 titles'), findsOneWidget);
    expect(t.takeException(), isNull);
  });

  testWidgets('the languages kept in Settings, and copies as one tile', (t) async {
    await _boot(t);
    final v = IptvVod.i;
    v.movieCats = {'1': 'Movies'};
    v.seriesCats = {};
    v.series = [];
    v.movies = [
      IptvItem(0, 'movie', 'a', 'EN - Dune', '', '1', 'mkv', '', '2021', '', 9),
      IptvItem(0, 'movie', 'b', 'AR - Dune', '', '1', 'mkv', '', '2021', '', 8),
      IptvItem(0, 'movie', 'c', 'EN - Wicked', '', '1', 'mkv', '', '2024', '', 7),
      IptvItem(0, 'movie', 'd', 'AR - Coco', '', '1', 'mkv', '', '2017', '', 6),
    ];
    await t.pumpWidget(const MaterialApp(home: IptvLibrary()));
    await t.pump(const Duration(milliseconds: 200));
    // Dune's two copies as one: three titles
    expect(find.textContaining('3 titles'), findsOneWidget);
    await t.runAsync(() => IptvLangs.i.set({'AR'}));
    await t.pump(const Duration(milliseconds: 200));
    expect(find.textContaining('2 titles'), findsOneWidget);
    expect(t.takeException(), isNull);
  });
}
