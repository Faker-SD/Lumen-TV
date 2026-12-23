import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/iptv_library.dart';
import 'package:lumen_mobile/iptv_vod.dart';
import 'package:lumen_mobile/prefs.dart';
import 'package:lumen_mobile/store.dart';
import 'package:shared_preferences/shared_preferences.dart';

// The IPTV's movies and series in one place (the owner, 2026-12-23): All, Movies or Series, a category, and the
// rows, the grid and the list each draw.
void main() {
  testWidgets('movies and series together, by kind and by category, as rows, grid and list', (t) async {
    SharedPreferences.setMockInitialValues({});
    t.view.physicalSize = const Size(390 * 3, 844 * 3);
    t.view.devicePixelRatio = 3;
    addTearDown(t.view.reset);
    await t.runAsync(() async {
      await Store.i.load().catchError((_) {});
      await AppPrefs.i.load();
    });
    final v = IptvVod.i;
    v.movies = [
      for (var n = 0; n < 30; n++) IptvItem(0, 'movie', 'm$n', n.isEven ? 'Dune $n' : 'Cleopatra $n', '', n < 15 ? '1' : '2', 'mp4', '7.8', '2021', '', 1000 - n),
    ];
    v.series = [for (var n = 0; n < 10; n++) IptvItem(0, 'series', 's$n', 'Friends $n', '', '9', '', '8.0', '1994', '', 900 - n)];
    v.movieCats = {'1': 'Top IMDb movies', '2': 'Broadway'};
    v.seriesCats = {'9': 'Top series'};
    await t.pumpWidget(const MaterialApp(home: IptvLibrary()));
    await t.pump(const Duration(milliseconds: 200));
    expect(find.text('Movies & Series'), findsOneWidget);
    expect(find.text('40 titles'), findsOneWidget);
    expect(find.text('Recently added'), findsOneWidget);
    expect(find.text('Top IMDb movies'), findsOneWidget);
    // Series alone
    await t.tap(find.text('Series'));
    await t.pump(const Duration(milliseconds: 200));
    expect(find.text('10 titles'), findsOneWidget);
    expect(find.text('Top series'), findsOneWidget);
    expect(find.text('Top IMDb movies'), findsNothing);
    // Movies, one category: a grid of its titles
    await t.tap(find.text('Movies'));
    await t.pump(const Duration(milliseconds: 200));
    await t.tap(find.text('See all').first);
    await t.pump(const Duration(milliseconds: 200));
    expect(find.text('15 titles'), findsOneWidget);
    // search: "dune" among them
    await t.tap(find.byIcon(Icons.search_rounded));
    await t.pump();
    await t.enterText(find.byType(TextField), 'dune');
    await t.pump(const Duration(milliseconds: 200));
    expect(find.textContaining('titles'), findsOneWidget);
    expect(find.text('8 titles'), findsOneWidget);
    expect(t.takeException(), isNull);
  });

  testWidgets('a language kept to, and copies as one tile with Versions', (t) async {
    SharedPreferences.setMockInitialValues({});
    t.view.physicalSize = const Size(390 * 3, 844 * 3);
    t.view.devicePixelRatio = 3;
    addTearDown(t.view.reset);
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
    expect(find.text('3 titles'), findsOneWidget);
    expect(find.textContaining('2 versions'), findsWidgets);
    await t.ensureVisible(find.text('Arabic  2'));
    await t.pump();
    await t.tap(find.text('Arabic  2'));
    await t.pump(const Duration(milliseconds: 200));
    expect(find.text('2 titles'), findsOneWidget);
    expect(t.takeException(), isNull);
  });
}
