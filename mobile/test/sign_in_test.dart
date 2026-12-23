import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/sign_in.dart';
import 'package:shared_preferences/shared_preferences.dart';

// The sign-in sheet (the owner, 2026-12-23): Google, Apple, an email or a username, and a new account from the same boxes.
void main() {
  testWidgets('the sheet draws its ways in and turns into Create account', (t) async {
    SharedPreferences.setMockInitialValues({});
    t.view.physicalSize = const Size(390 * 3, 844 * 3);
    t.view.devicePixelRatio = 3;
    addTearDown(t.view.reset);
    await t.pumpWidget(const MaterialApp(home: SignInPage()));
    for (final w in ['Continue with Google', 'Continue with Apple', 'Email or username', 'Password', 'Sign in', 'Forgot password?']) {
      expect(find.text(w), findsOneWidget, reason: w);
    }
    await t.tap(find.text('New here? Create account'));
    await t.pump();
    expect(find.text('Create account'), findsOneWidget);
    expect(find.text('Forgot password?'), findsNothing);
  });
}
