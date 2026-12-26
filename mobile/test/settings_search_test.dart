import 'dart:io';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/found_row.dart';
import 'package:lumen_mobile/player_settings.dart';
import 'package:lumen_mobile/settings_search.dart';
import 'package:lumen_mobile/sub_look.dart';
import 'package:lumen_mobile/subs_settings.dart';
import 'package:shared_preferences/shared_preferences.dart';

// The owner, 2026-12-25: a magnifier in Settings that finds the closest thing, and a subtitle sample always in sight.
void main() {
  test('words near a setting find it first, in English and Spanish, misspelt or half typed', () {
    for (final (q, place, name) in const [
      ('subtitle size', SettingsPlace.subtitles, 'Size'),
      ('tamaño subtitulos', SettingsPlace.subtitles, 'Size'),
      ('subtitulos amarilos', SettingsPlace.subtitles, 'Colour'),
      ('contrno', SettingsPlace.subtitles, 'Outline'),
      ('captions font', SettingsPlace.subtitles, 'Font'),
      ('siguiente episodio automatico', SettingsPlace.player, 'Next episode by itself'),
      ('actualizacion', SettingsPlace.app, 'Check for updates'),
      ('pure blak', SettingsPlace.looks, 'Pure black'),
      ('descargas', SettingsPlace.downloads, 'Downloads'),
      ('canales ocultos', SettingsPlace.hidden, 'Hidden'),
      ('epg', SettingsPlace.guides, 'Guides'),
      ('ligas', SettingsPlace.leagues, 'Sports and leagues'),
      ('reloj', SettingsPlace.app, '12-hour clock'),
      ('tmdb', SettingsPlace.movies, 'Pictures and details · TMDB'),
      ('idioma audio', SettingsPlace.audio, 'Preferred audio language'),
    ]) {
      expect(findSettings(q).firstOrNull, (place, name), reason: '$q → ${findSettings(q).take(4)}');
    }
    expect(findSettings('zzzz'), isEmpty);
    expect(findSettings('  '), isEmpty);
  });

  test('every name in the search is written on some page of the app', () {
    final code = [for (final f in Directory('lib').listSync().whereType<File>()) if (!f.path.endsWith('settings_search.dart')) f.readAsStringSync()].join('\n').replaceAll(r"\'", "'");
    for (final p in settingsIndex.entries) {
      for (final n in p.value.keys) {
        expect(code.contains("'$n'") || code.contains('"$n"'), true, reason: '${p.key.name}: $n');
      }
    }
  });

  testWidgets('a result opens its page at the row', (t) async {
    SharedPreferences.setMockInitialValues({});
    t.view.physicalSize = const Size(390 * 3, 844 * 3);
    t.view.devicePixelRatio = 3;
    addTearDown(t.view.reset);
    await t.pumpWidget(const MaterialApp(home: FoundRow(label: 'Height on the screen', child: SubtitlesSettingsPage())));
    for (var i = 0; i < 60; i++) {
      await t.pump(const Duration(milliseconds: 40));
    }
    final at = t.getRect(find.text('Height on the screen'));
    expect(at.top, greaterThan(150));
    expect(at.bottom, lessThan(844));
    await t.pump(const Duration(seconds: 2));
  });

  for (final (name, size, right) in const [('upright', Size(390, 844), false), ('on its side', Size(844, 390), true), ('an iPad', Size(1024, 1366), true)]) {
    testWidgets('the sample stays in sight on a phone or iPad: $name', (t) async {
      SharedPreferences.setMockInitialValues({});
      t.view.physicalSize = size;
      t.view.devicePixelRatio = 1;
      addTearDown(t.view.reset);
      await t.pumpWidget(const MaterialApp(home: SubtitlesSettingsPage()));
      await t.pump();
      final was = t.getRect(find.byType(SubSample));
      expect(was.left > size.width / 2, right);
      await t.drag(find.byType(ListView), const Offset(0, -900));
      await t.pump();
      expect(t.getRect(find.byType(SubSample)), was);
      await t.runAsync(() => SubLook.i.put('sub_colour', 0xFFFFE14D));
      await t.pump();
      final line = t.widget<Text>(find.descendant(of: find.byType(SubSample), matching: find.byType(Text)));
      expect(line.style!.color, const Color(0xFFFFE14D));
      expect(t.takeException(), isNull);
    });
  }

  testWidgets('the player\'s panel holds the sample while its subtitle lines go by', (t) async {
    SharedPreferences.setMockInitialValues({});
    t.view.physicalSize = const Size(844, 390);
    t.view.devicePixelRatio = 1;
    addTearDown(t.view.reset);
    await t.pumpWidget(MaterialApp(home: Builder(builder: (c) => Scaffold(body: TextButton(onPressed: () => showPlayerSettings(c), child: const Text('open'))))));
    await t.tap(find.text('open'));
    await t.pumpAndSettle();
    await t.drag(find.byType(CustomScrollView), const Offset(0, -830));
    await t.pumpAndSettle();
    expect(find.byType(SubSample), findsOneWidget);
    expect(t.getRect(find.byType(SubSample)).top, lessThan(40));
    expect(t.takeException(), isNull);
  });
}
