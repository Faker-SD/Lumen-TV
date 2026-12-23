import 'dart:ui' show ImageFilter;

import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';

import 'looks.dart';
import 'store.dart';
import 'ui.dart';

/// What is behind every screen in the Cinematic and Warm looks (the owner, 2026-12-23: the looks must look
/// different). Classic, Black and Big & clear paint their plain colour instead.
class LookBack extends StatelessWidget {
  final Widget child;
  const LookBack(this.child, {super.key});

  /// A picture from his own titles for Cinematic: a kept film's backdrop, else what he is watching.
  static String photo() {
    for (final m in Store.i.library) {
      final b = '${m['background'] ?? ''}';
      if (b.startsWith('http')) return b;
    }
    for (final p in Store.i.going) {
      if (p.poster.startsWith('http')) return p.poster;
    }
    return '';
  }

  @override
  Widget build(BuildContext context) {
    final s = Looks.i.style;
    if (s != 'cinematic' && s != 'warm') return child;
    final back = s == 'warm'
        ? const DecoratedBox(
            decoration: BoxDecoration(
              gradient: LinearGradient(
                begin: Alignment.topCenter,
                end: Alignment.bottomCenter,
                colors: [Color(0xFF5A2A2E), Color(0xFF3A1D26), Color(0xFF1C1016)],
              ),
            ),
          )
        : _Photo(photo());
    return Stack(fit: StackFit.expand, children: [
      ColoredBox(color: Colors.black, child: back),
      child,
    ]);
  }
}

class _Photo extends StatelessWidget {
  final String url;
  const _Photo(this.url);
  @override
  Widget build(BuildContext context) {
    const night = DecoratedBox(
      decoration: BoxDecoration(
        gradient: LinearGradient(begin: Alignment.topCenter, end: Alignment.bottomCenter, colors: [Color(0xFF2B4259), Color(0xFF15202C), Color(0xFF0A0F15)]),
      ),
    );
    if (url.isEmpty) return night;
    return Stack(fit: StackFit.expand, children: [
      night,
      ImageFiltered(
        imageFilter: ImageFilter.blur(sigmaX: 14, sigmaY: 14),
        child: Image.network(url, fit: BoxFit.cover, errorBuilder: (c, e, st) => const SizedBox.shrink()),
      ),
      // dark enough that the writing stays easy to read
      const DecoratedBox(
        decoration: BoxDecoration(
          gradient: LinearGradient(begin: Alignment.topCenter, end: Alignment.bottomCenter, colors: [Color(0x88000000), Color(0xBB000000), Color(0xEE000000)]),
        ),
      ),
    ]);
  }
}

/// The iPhone's own page slide, each page carrying the look's backdrop, so a photo or a gradient slides with it
/// rather than showing the page under it.
class LookTransitions extends PageTransitionsBuilder {
  const LookTransitions();
  static const _ios = CupertinoPageTransitionsBuilder();
  @override
  Widget buildTransitions<T>(PageRoute<T> route, BuildContext context, Animation<double> animation, Animation<double> secondaryAnimation, Widget child) =>
      _ios.buildTransitions(route, context, animation, secondaryAnimation, LookBack(child));
}

/// The look's colours: the page's own and its cards'.
void applyLookColours(String style) {
  switch (style) {
    case 'black':
      Ink2.bg = Ink2.page = Ink2.bar = const Color(0xFF000000);
      Ink2.card = const Color(0xFF141416);
    case 'warm':
      // solid where something must cover (sheets, menus); see-through for pages
      Ink2.bg = const Color(0xFF2A161C);
      Ink2.page = Colors.transparent;
      Ink2.bar = const Color(0x99341A22);
      Ink2.card = const Color(0x2EFFFFFF);
    case 'cinematic':
      Ink2.bg = const Color(0xFF111A24);
      Ink2.page = Colors.transparent;
      Ink2.bar = const Color(0x99000000);
      Ink2.card = const Color(0x29FFFFFF);
    default:
      Ink2.bg = Ink2.page = Ink2.bar = const Color(0xFF0B0B0D);
      Ink2.card = const Color(0xFF1C1C1F);
  }
}
