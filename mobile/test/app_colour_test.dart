import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/looks.dart';
import 'package:lumen_mobile/ui.dart';
import 'package:shared_preferences/shared_preferences.dart';

// Lumen's colour on the phone (the owner, 2026-12-23): the same ten as the TV and the PC, orange until one is picked.
void main() {
  test('the colours, and a pick becomes the app\'s colour', () async {
    SharedPreferences.setMockInitialValues({});
    expect(appColours.map((c) => c.$1).toList(), ['Orange', 'Red', 'Pink', 'Purple', 'Blue', 'Sky blue', 'Teal', 'Green', 'Gold', 'White']);
    await Looks.i.load();
    expect(Ink2.accent, const Color(0xFFFF6A3D));
    await Looks.i.put('app_colour', 0xFF22C55E);
    expect(Ink2.accent, const Color(0xFF22C55E));
  });
}
