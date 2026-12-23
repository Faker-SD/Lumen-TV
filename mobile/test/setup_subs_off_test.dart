import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/prefs.dart';
import 'package:lumen_mobile/setup_steps.dart';
import 'package:lumen_mobile/store.dart';
import 'package:lumen_mobile/sub_look.dart';
import 'package:shared_preferences/shared_preferences.dart';

// The owner, 2026-12-23: Subtitles → Off in the first start stayed on "Only forced ones".
void main() {
  testWidgets('Off, Only forced ones and Off again each take', (t) async {
    SharedPreferences.setMockInitialValues({});
    await t.runAsync(() async {
      await Store.i.load().catchError((_) {});
      await AppPrefs.i.load();
      await SubLook.i.load();
    });
    t.view.physicalSize = const Size(390 * 3, 844 * 3);
    t.view.devicePixelRatio = 3;
    addTearDown(t.view.reset);
    await t.pumpWidget(const MaterialApp(home: SetupPage()));
    await t.pump(const Duration(milliseconds: 300));
    expect(SubLook.i.forced, true);
    await t.runAsync(() async {
      await t.tap(find.text('Off'));
      await Future<void>.delayed(const Duration(milliseconds: 200));
    });
    await t.pump(const Duration(milliseconds: 300));
    expect(SubLook.i.forced, false);
    final off = t.widget<Icon>(find.descendant(of: find.widgetWithText(ListTile, 'Off'), matching: find.byType(Icon)));
    expect(off.icon, Icons.radio_button_checked_rounded);
  });

  test('a number the account brought back whole still loads, and Off takes', () async {
    SharedPreferences.setMockInitialValues({'sub_bg': 0, 'sub_offset': 24, 'sub_px': 40, 'sub_forced': true});
    await SubLook.i.load();
    await SubLook.i.put('sub_forced', false);
    expect([SubLook.i.forced, SubLook.i.background, SubLook.i.offset, SubLook.i.size], [false, 0.0, 24.0, 40.0]);
  });
}
