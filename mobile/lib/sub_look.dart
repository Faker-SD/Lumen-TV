import 'package:flutter/material.dart';
import 'package:shared_preferences/shared_preferences.dart';

/// How subtitles look and which come by themselves (Settings → Movies → Subtitles), as Nuvio offers them:
/// font, size, colour, background, outline, shadow, height on the screen; forced ones, only the preferred
/// languages. Kept on the phone and synced as the other settings are.
class SubLook extends ChangeNotifier {
  SubLook._();
  static final SubLook i = SubLook._();

  static const fonts = ['Default', 'Serif', 'Monospace', 'Rounded'];
  static const colours = {'White': 0xFFFFFFFF, 'Yellow': 0xFFFFE14D, 'Cyan': 0xFF7FE6FF, 'Green': 0xFF8CF08C, 'Gold': 0xFFFF6A3D};

  double size = 40; // logical pixels on the player
  String font = 'Default';
  int colour = 0xFFFFFFFF;
  double background = 0; // 0 none … 1 solid black behind the words
  bool outline = true;
  int outlineColour = 0xFF000000;
  double outlineBlur = 2;
  bool shadow = true;
  double offset = 24; // above the bottom edge
  bool bold = true;
  bool forced = true, onlyPreferred = false;
  /// The player's night mode: loud and quiet evened out (a button in the player when on).
  bool nightButton = false;
  /// Languages never listed in the Subtitles panel ("Greek"), and how many of each language at most (0 all).
  Set<String> hiddenLangs = {};
  /// The languages the Subtitles panel lists (empty: every one). The others, and any it can't name, left out.
  Set<String> shownLangs = {};
  int perLang = 0;

  /// A number however it was kept: the account can bring "0" back as a whole number where this phone keeps
  /// 0.0, and reading it as the wrong kind stopped every subtitle setting from loading (the owner, 2026-12-23:
  /// Off stayed on "Only forced ones").
  static double? _num(SharedPreferences p, String k) {
    final v = p.get(k);
    return v is num ? v.toDouble() : null;
  }

  Future<void> load() async {
    final p = await SharedPreferences.getInstance();
    size = _num(p, 'sub_px') ?? [30.0, 40.0, 52.0][(p.getInt('sub_size') ?? 1).clamp(0, 2)];
    font = p.getString('sub_font') ?? 'Default';
    colour = p.getInt('sub_colour') ?? 0xFFFFFFFF;
    background = _num(p, 'sub_bg') ?? 0;
    outline = p.getBool('sub_outline') ?? true;
    outlineColour = p.getInt('sub_outline_colour') ?? 0xFF000000;
    outlineBlur = _num(p, 'sub_outline_blur') ?? 2;
    shadow = p.getBool('sub_shadow') ?? true;
    offset = _num(p, 'sub_offset') ?? 24;
    bold = p.getBool('sub_bold') ?? true;
    forced = p.getBool('sub_forced') ?? true;
    onlyPreferred = p.getBool('sub_only_pref') ?? false;
    nightButton = p.getBool('night_button') ?? false;
    hiddenLangs = (p.getStringList('sub_hidden_langs') ?? []).toSet();
    shownLangs = (p.getStringList('sub_shown_langs') ?? []).toSet();
    perLang = p.getInt('sub_per_lang') ?? 0;
    notifyListeners();
  }

  Future<void> put(String key, Object v) async {
    final p = await SharedPreferences.getInstance();
    if (v is bool) await p.setBool(key, v);
    if (v is int) await p.setInt(key, v);
    if (v is double) await p.setDouble(key, v);
    if (v is String) await p.setString(key, v);
    if (v is Set<String>) await p.setStringList(key, v.toList());
    await load();
  }

  Future<void> reset() async {
    final p = await SharedPreferences.getInstance();
    for (final k in const ['sub_px', 'sub_font', 'sub_colour', 'sub_bg', 'sub_outline', 'sub_outline_colour', 'sub_outline_blur', 'sub_shadow', 'sub_offset', 'sub_bold']) {
      await p.remove(k);
    }
    await load();
  }

  String? get _family => switch (font) { 'Serif' => 'Georgia', 'Monospace' => 'Courier', 'Rounded' => 'Arial Rounded MT Bold', _ => null };

  /// The words' style: an outline drawn as shadows all round, then the drop shadow.
  TextStyle style({double scale = 1}) {
    final o = Color(outlineColour);
    final w = (size / 20).clamp(1.0, 3.0);
    return TextStyle(
      fontSize: size * scale,
      color: Color(colour),
      fontFamily: _family,
      fontWeight: bold ? FontWeight.w600 : FontWeight.w500,
      backgroundColor: background > 0 ? Colors.black.withValues(alpha: background) : null,
      shadows: [
        if (outline)
          for (final d in const [Offset(1, 0), Offset(-1, 0), Offset(0, 1), Offset(0, -1), Offset(1, 1), Offset(-1, -1), Offset(1, -1), Offset(-1, 1)])
            Shadow(offset: d * w * scale, blurRadius: outlineBlur * scale, color: o),
        if (shadow) Shadow(offset: Offset(2, 3) * scale, blurRadius: 6 * scale, color: Colors.black87),
      ],
    );
  }

  EdgeInsets padding({double scale = 1}) => EdgeInsets.fromLTRB(16, 0, 16, offset * scale);
}
