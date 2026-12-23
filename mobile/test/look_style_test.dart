import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/looks.dart';
import 'package:lumen_mobile/ui.dart';
import 'package:shared_preferences/shared_preferences.dart';

void main() {
  test('each look changes the screen: Warm and Cinematic see through to what is behind, Big & clear writes larger', () async {
    SharedPreferences.setMockInitialValues({});
    await Looks.i.load();
    expect([Looks.i.style, Looks.i.textSize, Ink2.page], ['classic', 0, const Color(0xFF0B0B0D)]);
    await Looks.i.setStyle('warm');
    expect([Ink2.page, Ink2.bg.a == 1], [Colors.transparent, true]);
    await Looks.i.setStyle('big');
    expect([Looks.i.posterSize, Looks.i.textSize, Looks.i.textScale], [2, 2, 1.12]);
    await Looks.i.setStyle('black');
    expect([Ink2.page, Looks.i.pureBlack], [const Color(0xFF000000), true]);
  });
}
