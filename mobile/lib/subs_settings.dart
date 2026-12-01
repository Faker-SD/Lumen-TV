import 'package:flutter/material.dart';

import 'player_panels.dart';
import 'prefs.dart';
import 'sub_look.dart';
import 'ui.dart';

const _gold = Color(0xFFE6B450);
const langChoices = ['English', 'Spanish', 'Spanish (Latin America)', 'Portuguese', 'Portuguese (Brazil)', 'French', 'German', 'Italian', 'Japanese', 'Korean', 'Chinese', 'Arabic', 'Russian', 'Dutch', 'Turkish', 'Polish'];

Widget _head(String s) => Padding(padding: const EdgeInsets.fromLTRB(8, 22, 8, 8), child: Text(s.toUpperCase(), style: const TextStyle(color: Ink2.soft, fontSize: 12, fontWeight: FontWeight.w800, letterSpacing: 1.2)));

Widget _card(List<Widget> rows) => Container(
      decoration: BoxDecoration(color: const Color(0xFF17191F), borderRadius: BorderRadius.circular(18)),
      child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: rows),
    );

Widget _switch(String t, String sub, bool on, void Function(bool) change) =>
    SwitchListTile(title: Text(t), subtitle: Text(sub, style: const TextStyle(color: Ink2.faint)), value: on, activeColor: _gold, onChanged: change);

Widget _slider(String t, double v, double min, double max, String shown, void Function(double) change) => Padding(
      padding: const EdgeInsets.fromLTRB(16, 10, 16, 4),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Row(children: [Expanded(child: Text(t)), Text(shown, style: const TextStyle(color: _gold, fontWeight: FontWeight.w700))]),
        Slider(value: v.clamp(min, max), min: min, max: max, activeColor: _gold, onChanged: change),
      ]),
    );

Future<String?> pickLang(BuildContext context, String now, String none) => showModalBottomSheet<String>(
      context: context,
      isScrollControlled: true,
      backgroundColor: const Color(0xFF16181F),
      builder: (c) => SafeArea(
        child: SizedBox(
          height: MediaQuery.sizeOf(c).height * 0.6,
          child: ListView(children: [
            ListTile(title: Text(none), trailing: now.isEmpty ? const Icon(Icons.check_rounded, color: _gold) : null, onTap: () => Navigator.pop(c, '')),
            for (final l in langChoices) ListTile(title: Text(l), trailing: now == l ? const Icon(Icons.check_rounded, color: _gold) : null, onTap: () => Navigator.pop(c, l)),
          ]),
        ),
      ),
    );

/// The languages to take off the Subtitles panel, ticked in a list.
Future<void> _hideLangs(BuildContext context) => showModalBottomSheet(
      context: context,
      isScrollControlled: true,
      backgroundColor: const Color(0xFF16181F),
      builder: (c) => SafeArea(
        child: SizedBox(
          height: MediaQuery.sizeOf(c).height * 0.8,
          child: ListenableBuilder(
            listenable: SubLook.i,
            builder: (c, _) {
              final s = SubLook.i;
              final all = allLangNames;
              // what's shown now: the ones kept, or every one but those taken off (the older setting)
              final on = s.shownLangs.isNotEmpty ? s.shownLangs : all.where((l) => !s.hiddenLangs.contains(l)).toSet();
              Future<void> put(Set<String> v) async {
                await s.put('sub_shown_langs', v);
                await s.put('sub_hidden_langs', <String>{});
              }

              return Column(children: [
                Padding(
                  padding: const EdgeInsets.fromLTRB(16, 16, 8, 8),
                  child: Row(children: [
                    const Expanded(child: Text('Languages shown', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w800))),
                    TextButton(onPressed: () => put({'\u0000'}), child: const Text('Clear')),
                    TextButton(onPressed: () => put(<String>{}), child: const Text('Select all')),
                  ]),
                ),
                const Padding(
                  padding: EdgeInsets.fromLTRB(16, 0, 16, 8),
                  child: Text('Tick the ones you want: the panel lists only those (Clear, then tick yours).', style: TextStyle(color: Ink2.faint, fontSize: 13)),
                ),
                Expanded(
                  child: ListView(children: [
                    for (final l in all)
                      CheckboxListTile(
                        value: on.contains(l),
                        activeColor: _gold,
                        title: Text(l),
                        onChanged: (v) {
                          final next = Set.of(on)..remove('\u0000');
                          v == true ? next.add(l) : next.remove(l);
                          put(next.isEmpty ? {'\u0000'} : (next.length == all.length ? <String>{} : next));
                        },
                      ),
                  ]),
                ),
              ]);
            },
          ),
        ),
      ),
    );

/// Settings → Movies → Subtitles: which come by themselves, and how they look, with a preview.
class SubtitlesSettingsPage extends StatelessWidget {
  const SubtitlesSettingsPage({super.key});

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: Listenable.merge([SubLook.i, AppPrefs.i]),
        builder: (context, _) {
          final s = SubLook.i, p = AppPrefs.i;
          return Scaffold(
            backgroundColor: Ink2.bg,
            appBar: AppBar(backgroundColor: Ink2.bg, title: const Text('Subtitles')),
            body: ListView(padding: const EdgeInsets.fromLTRB(16, 0, 16, 60), children: [
              _head('Preview'),
              ClipRRect(
                borderRadius: BorderRadius.circular(18),
                child: Container(
                  height: 190,
                  decoration: const BoxDecoration(gradient: LinearGradient(colors: [Color(0xFF2B3A4A), Color(0xFF151A22)], begin: Alignment.topLeft, end: Alignment.bottomRight)),
                  alignment: Alignment.bottomCenter,
                  padding: s.padding(scale: 0.5),
                  child: Text('Every story begins with a little curiosity.', textAlign: TextAlign.center, style: s.style(scale: 0.5)),
                ),
              ),
              const Padding(padding: EdgeInsets.fromLTRB(8, 6, 8, 0), child: Text('For text subtitles. Styled ones (ASS) and picture ones keep their own look.', style: TextStyle(color: Ink2.faint, fontSize: 12))),
              _head('Which come by themselves'),
              _card([
                ListTile(
                  title: const Text('Preferred language'),
                  subtitle: Text(p.subLang.isEmpty ? 'Off: none chosen by itself' : p.subLang, style: const TextStyle(color: Ink2.faint)),
                  trailing: const Icon(Icons.chevron_right_rounded),
                  onTap: () async {
                    final l = await pickLang(context, p.subLang, 'Off');
                    if (l != null) p.setLang('sub_lang', l);
                  },
                ),
                _switch('Use forced subtitles', 'When the sound is in your language, only the forced ones (signs, other languages spoken)', s.forced, (v) => s.put('sub_forced', v)),
                _switch('Only preferred languages', 'The Subtitles panel shows your language only', s.onlyPreferred, (v) => s.put('sub_only_pref', v)),
              ]),
              _head('Which the panel lists'),
              _card([
                ListTile(
                  title: const Text('Languages shown'),
                  subtitle: Text(
                      s.shownLangs.isEmpty
                          ? (s.hiddenLangs.isEmpty ? 'Every language' : 'Every language but ${s.hiddenLangs.length}')
                          : (s.shownLangs.where((x) => x != '\u0000').toList()..sort()).join(', ').ifEmpty('None'),
                      style: const TextStyle(color: Ink2.faint)),
                  trailing: const Icon(Icons.chevron_right_rounded),
                  onTap: () => _hideLangs(context),
                ),
                Padding(
                  padding: const EdgeInsets.fromLTRB(16, 10, 16, 14),
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    const Text('Most per language'),
                    const Text('Each language lists this many subtitles at most, the film\'s own first', style: TextStyle(color: Ink2.faint, fontSize: 13)),
                    const SizedBox(height: 8),
                    Wrap(spacing: 8, runSpacing: 6, children: [
                      for (final n in const [0, 1, 2, 3, 5, 10])
                        ChoiceChip(label: Text(n == 0 ? 'All' : '$n'), selected: s.perLang == n, onSelected: (_) => s.put('sub_per_lang', n)),
                    ]),
                  ]),
                ),
              ]),
              _head('Look'),
              _card([
                ListTile(
                  title: const Text('Font'),
                  trailing: DropdownButton<String>(
                    value: s.font,
                    underline: const SizedBox(),
                    items: [for (final f in SubLook.fonts) DropdownMenuItem(value: f, child: Text(f))],
                    onChanged: (v) => v == null ? null : s.put('sub_font', v),
                  ),
                ),
                _switch('Bold', 'Thicker letters, easier to read', s.bold, (v) => s.put('sub_bold', v)),
                _slider('Size', s.size, 20, 72, '${s.size.round()}', (v) => s.put('sub_px', v)),
                Padding(
                  padding: const EdgeInsets.fromLTRB(16, 8, 16, 12),
                  child: Row(children: [
                    const Expanded(child: Text('Colour')),
                    for (final e in SubLook.colours.entries)
                      GestureDetector(
                        onTap: () => s.put('sub_colour', e.value),
                        child: Container(
                          margin: const EdgeInsets.only(left: 8),
                          width: 28,
                          height: 28,
                          decoration: BoxDecoration(color: Color(e.value), shape: BoxShape.circle, border: Border.all(color: s.colour == e.value ? _gold : Colors.white24, width: s.colour == e.value ? 3 : 1)),
                        ),
                      ),
                  ]),
                ),
                _slider('Background', s.background, 0, 1, '${(s.background * 100).round()}%', (v) => s.put('sub_bg', v)),
                _switch('Outline', 'A line round each letter', s.outline, (v) => s.put('sub_outline', v)),
                if (s.outline) ...[
                  Padding(
                    padding: const EdgeInsets.fromLTRB(16, 4, 16, 10),
                    child: Row(children: [
                      const Expanded(child: Text('Outline colour')),
                      for (final c in const [0xFF000000, 0xFF333333, 0xFF1B3A8A, 0xFFFFFFFF])
                        GestureDetector(
                          onTap: () => s.put('sub_outline_colour', c),
                          child: Container(
                            margin: const EdgeInsets.only(left: 8),
                            width: 26,
                            height: 26,
                            decoration: BoxDecoration(color: Color(c), shape: BoxShape.circle, border: Border.all(color: s.outlineColour == c ? _gold : Colors.white24, width: s.outlineColour == c ? 3 : 1)),
                          ),
                        ),
                    ]),
                  ),
                  _slider('Outline blur', s.outlineBlur, 0, 6, s.outlineBlur.toStringAsFixed(1), (v) => s.put('sub_outline_blur', v)),
                ],
                _switch('Drop shadow', 'Keeps the words off bright scenes', s.shadow, (v) => s.put('sub_shadow', v)),
                _slider('Height on the screen', s.offset, 0, 160, '${s.offset.round()}', (v) => s.put('sub_offset', v)),
                TextButton(onPressed: s.reset, child: const Text('Reset the look', style: TextStyle(color: _gold))),
              ]),
            ]),
          );
        },
      );
}

/// Settings → Movies → Audio: the sound's language (and a second choice), and the night-mode button.
class AudioSettingsPage extends StatelessWidget {
  const AudioSettingsPage({super.key});

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: Listenable.merge([SubLook.i, AppPrefs.i]),
        builder: (context, _) {
          final p = AppPrefs.i, s = SubLook.i;
          return Scaffold(
            backgroundColor: Ink2.bg,
            appBar: AppBar(backgroundColor: Ink2.bg, title: const Text('Audio')),
            body: ListView(padding: const EdgeInsets.fromLTRB(16, 0, 16, 60), children: [
              _head('Language'),
              _card([
                ListTile(
                  title: const Text('Preferred audio language'),
                  subtitle: Text(p.audioLang.isEmpty ? 'As the film has it' : p.audioLang, style: const TextStyle(color: Ink2.faint)),
                  trailing: const Icon(Icons.chevron_right_rounded),
                  onTap: () async {
                    final l = await pickLang(context, p.audioLang, 'As the film has it');
                    if (l != null) p.setLang('audio_lang', l);
                  },
                ),
                ListTile(
                  title: const Text('Second choice'),
                  subtitle: Text(p.audioLang2.isEmpty ? 'None' : p.audioLang2, style: const TextStyle(color: Ink2.faint)),
                  trailing: const Icon(Icons.chevron_right_rounded),
                  onTap: () async {
                    final l = await pickLang(context, p.audioLang2, 'None');
                    if (l != null) p.setLang('audio_lang2', l);
                  },
                ),
                ListTile(
                  title: const Text('Third choice'),
                  subtitle: Text(p.audioLang3.isEmpty ? 'None' : p.audioLang3, style: const TextStyle(color: Ink2.faint)),
                  trailing: const Icon(Icons.chevron_right_rounded),
                  onTap: () async {
                    final l = await pickLang(context, p.audioLang3, 'None');
                    if (l != null) p.setLang('audio_lang3', l);
                  },
                ),
                const Padding(
                  padding: EdgeInsets.fromLTRB(16, 0, 16, 12),
                  child: Text('A film plays in the first of these it has.', style: TextStyle(color: Ink2.faint, fontSize: 13)),
                ),
              ]),
              _head('Player'),
              _card([
                _switch('Night mode button', 'A button in the player that evens out loud and quiet, for listening low', s.nightButton, (v) => s.put('night_button', v)),
              ]),
            ]),
          );
        },
      );
}

extension on String {
  String ifEmpty(String other) => isEmpty ? other : this;
}
