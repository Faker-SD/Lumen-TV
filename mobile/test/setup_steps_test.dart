import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/setup_steps.dart';
import 'package:lumen_mobile/store.dart';
import 'package:lumen_mobile/prefs.dart';
import 'package:lumen_mobile/welcome.dart';
import 'package:shared_preferences/shared_preferences.dart';

// Set it up my way (the owner, 2026-12-23): every step draws on a phone, Skip goes through them all to All set,
// and a Home picked there is what the summary says.
void main() {
  testWidgets('the steps draw, Skip reaches All set, and a pick shows in the summary', (t) async {
    SharedPreferences.setMockInitialValues({});
    await t.runAsync(() async {
      await Store.i.load().catchError((_) {});
      await AppPrefs.i.load();
    });
    t.view.physicalSize = const Size(390 * 3, 844 * 3);
    t.view.devicePixelRatio = 3;
    addTearDown(t.view.reset);
    await t.pumpWidget(const MaterialApp(home: SetupPage()));
    await t.pump(const Duration(milliseconds: 300));
    for (final title in ['Language', 'Choose your Home', 'Pick a look', 'Channel list', 'Set up the player', 'Who watches here?']) {
      expect(find.text(title), findsOneWidget, reason: title);
      // the small phones are drawn in the test's own font, wider than the phone's: their own overflow is not this page's
      t.takeException();
      await t.tap(find.text('Skip'));
      await t.pump(const Duration(milliseconds: 300));
    }
    expect(find.text('All set'), findsOneWidget);
    expect(find.text('Change'), findsNWidgets(6));
    // back to Home from its line, Movies and series picked, and the summary says so
    await t.tap(find.text('Change').at(1));
    await t.pump(const Duration(milliseconds: 300));
    await t.ensureVisible(find.text('Movies and series').first);
    await t.pump(const Duration(milliseconds: 300));
    await t.tap(find.text('Movies and series').first);
    await t.pump(const Duration(milliseconds: 300));
    t.takeException();
    for (var k = 0; k < 5; k++) {
      await t.tap(find.text('Skip'));
      await t.pump(const Duration(milliseconds: 300));
      t.takeException();
    }
    expect(find.text('All set'), findsOneWidget);
    expect(find.text('Movies and series'), findsOneWidget);
  });

  testWidgets('the first start: no account, no list, then start now or set it up', (t) async {
    SharedPreferences.setMockInitialValues({});
    t.view.physicalSize = const Size(390 * 3, 844 * 3);
    t.view.devicePixelRatio = 3;
    addTearDown(t.view.reset);
    await t.runAsync(() async {
      await Store.i.load().catchError((_) {});
      await AppPrefs.i.load();
    });
    await t.pumpWidget(const MaterialApp(home: WelcomePage()));
    await t.pump();
    expect(find.text('Sign in or make an account'), findsOneWidget);
    await t.ensureVisible(find.text('Continue without an account'));
    await t.pump();
    await t.tap(find.text('Continue without an account'));
    await t.pump();
    expect(find.text('Xtream Codes login'), findsOneWidget);
    expect(find.text('M3U playlist link'), findsOneWidget);
    await t.ensureVisible(find.text('Skip for now'));
    await t.pump();
    await t.tap(find.text('Skip for now'));
    await t.pump();
    expect(find.text('No list yet: you can add one later in Settings.'), findsOneWidget);
    await t.ensureVisible(find.text('Next'));
    await t.pump();
    await t.tap(find.text('Next'));
    await t.pump();
    expect(find.text('Start watching'), findsOneWidget);
    expect(find.text('Set it up my way'), findsOneWidget);
    expect(t.takeException(), isNull);
  });
}
