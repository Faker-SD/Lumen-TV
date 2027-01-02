import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/prefs.dart';
import 'package:lumen_mobile/wide_pick.dart';
import 'package:shared_preferences/shared_preferences.dart';

void main() {
  test('the best liked of the large pictures, else the widest; none with words', () {
    Map<String, Object?> b(String n, int w, double v, {String? lang}) => {'file_path': '/$n.jpg', 'width': w, 'height': w * 9 ~/ 16, 'vote_average': v, 'vote_count': 9, 'iso_639_1': lang};
    expect(bestWide([b('small', 1280, 9), b('a', 1920, 5), b('b', 3840, 7), b('words', 3840, 10, lang: 'en')])?.path, '/b.jpg');
    expect(bestWide([b('s', 720, 9), b('m', 1280, 2)]), (path: '/m.jpg', width: 1280));
    expect(bestWide(null), isNull);
    expect(mayBeSmall('https://image.tmdb.org/t/p/w1280/x.jpg', '2024'), isFalse);
    expect(mayBeSmall('https://image.tmdb.org/t/p/w1280/x.jpg', '1986'), isTrue);
  });

  testWidgets('its own picture first, then the larger one kept; with no key it stays', (t) async {
    SharedPreferences.setMockInitialValues({'tmdbwide|series|tt1': 'https://image.tmdb.org/t/p/w1280/big.jpg'});
    AppPrefs.i.tmdbKey = '';
    Widget of(String id) => MaterialApp(home: WideArt(id: id, type: 'series', year: '1986', own: 'own', build: (u) => Text(u)));
    await t.pumpWidget(of('tt1'));
    expect(find.text('own'), findsOneWidget);
    await t.pumpAndSettle();
    expect(find.text('https://image.tmdb.org/t/p/w1280/big.jpg'), findsOneWidget);
    expect(find.text('own'), findsNothing);
    await t.pumpWidget(of('tt2'));
    await t.pumpAndSettle();
    expect(find.text('own'), findsOneWidget);
  });
}
