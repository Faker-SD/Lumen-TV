import 'package:flutter/material.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'look_preview.dart';
import 'looks.dart';
import 'play_prefs.dart';
import 'prefs.dart';
import 'profiles.dart';
import 'sub_look.dart';
import 'subs_settings.dart' show pickLang;
import 'ui.dart';

/// "Set it up my way" (the owner, 2026-12-23, after an app he liked): a few short steps, each with a preview, then
/// all of it on one page with Change on each line. Back, Skip and Leave on every step; Leave keeps what was picked.
/// From the first start, and again from Settings → Set it up again.
class SetupPage extends StatefulWidget {
  const SetupPage({super.key});
  @override
  State<SetupPage> createState() => _SetupPageState();
}

/// The steps in order; the last one is the summary.
const _steps = ['language', 'home', 'look', 'channels', 'player', 'who', 'done'];

class _SetupPageState extends State<SetupPage> {
  int step = 0;
  String home = '', look = '';
  final more = TextEditingController();

  @override
  void initState() {
    super.initState();
    SharedPreferences.getInstance().then((p) {
      if (!mounted) return;
      setState(() {
        home = p.getString('setup_home') ?? 'sports';
        look = p.getString('setup_look') ?? Looks.i.style;
      });
    });
  }

  @override
  void dispose() {
    more.dispose();
    super.dispose();
  }

  void _go(int k) => setState(() => step = k.clamp(0, _steps.length - 1));
  void _leave() => Navigator.of(context).pop();

  // ---- what each choice changes ----

  /// Home: the sports first (the Hub, Sports second in the bar), the usual (rows, Live second), or films and series
  /// first (Cine, Movies second, the game rows off). Its look and its rows stay changeable in Settings → Home.
  Future<void> _setHome(String v) async {
    final p = AppPrefs.i;
    setState(() => home = v);
    (await SharedPreferences.getInstance()).setString('setup_home', v);
    switch (v) {
      case 'sports':
        await p.setHomeLook('hub');
        await p.setTabOrder(AppPrefs.defaultTabOrder); // always Home, Sports, Movies, Live TV, Downloads (the owner, 2026-12-23)
        // the order only: rows he turned off stay off (the owner, 2026-12-23: Your Teams came back)
        await p.setHome('sports_today', true);
        await p.setHomeOrder(['sports_today', 'games', 'continue', 'top_movies', 'mylist', 'top_series', 'countries', 'trending']);
      case 'movies':
        await p.setHomeLook('cine');
        await p.setTabOrder(AppPrefs.defaultTabOrder); // always Home, Sports, Movies, Live TV, Downloads (the owner, 2026-12-23)
        await p.setHome('games', false);
        await p.setHome('sports_today', false);
        await p.setHomeOrder(['continue', 'top_movies', 'top_series', 'mylist', 'trending', 'countries', 'sports_today', 'games']);
      default:
        await p.setHomeLook('classic');
        await p.setTabOrder(AppPrefs.defaultTabOrder); // always Home, Sports, Movies, Live TV, Downloads (the owner, 2026-12-23)
        await p.setHomeOrder(['continue', 'sports_today', 'top_movies', 'mylist', 'games', 'top_series', 'countries', 'trending']);
    }
  }

  /// A whole look at once: as Lumen comes, pure black (for an OLED screen), or bigger posters and cards to read
  /// from further away. Each part stays changeable in Settings → Appearance.
  Future<void> _setLook(String v) async {
    setState(() => look = v);
    (await SharedPreferences.getInstance()).setString('setup_look', v);
    await Looks.i.setStyle(v);
    if (mounted) rebuildAll(context);
  }

  static const _homeNames = {'sports': 'Sports first', 'regular': 'Regular', 'movies': 'Movies and series'};
  static const _lookNames = Looks.styles;

  String _subsLine() {
    final p = AppPrefs.i;
    if (p.subLang.isNotEmpty) return 'Always in ${p.subLang}';
    return SubsForced.on ? 'Only forced ones' : 'Off';
  }

  // ---- the page ----

  @override
  Widget build(BuildContext context) {
    final last = step == _steps.length - 1;
    return ListenableBuilder(
      listenable: Listenable.merge([AppPrefs.i, Looks.i, PlayPrefs.i, Profiles.i, SubLook.i]),
      builder: (context, _) => Scaffold(
        backgroundColor: Ink2.page,
        body: SafeArea(
          child: Center(
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 620),
              child: Padding(
                padding: const EdgeInsets.fromLTRB(22, 18, 22, 14),
                child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                  Text('Step ${step + 1} of ${_steps.length}', style: const TextStyle(color: Ink2.soft, fontSize: 14)),
                  const SizedBox(height: 10),
                  Row(children: [
                    for (var i = 0; i < _steps.length; i++)
                      Expanded(
                        child: AnimatedContainer(
                          duration: const Duration(milliseconds: 250),
                          height: 5,
                          margin: const EdgeInsets.symmetric(horizontal: 2.5),
                          decoration: BoxDecoration(color: i <= step ? Ink2.accent : Colors.white12, borderRadius: BorderRadius.circular(3)),
                        ),
                      ),
                  ]),
                  const SizedBox(height: 18),
                  Expanded(child: SingleChildScrollView(child: _body())),
                  if (last) SetupButton('Start watching', _leave),
                  const SizedBox(height: 10),
                  Row(children: [
                    Expanded(child: SetupSmall('Back', step == 0 ? _leave : () => _go(step - 1))),
                    const SizedBox(width: 10),
                    Expanded(child: SetupSmall(last ? 'Done' : 'Skip', last ? _leave : () => _go(step + 1))),
                    const SizedBox(width: 10),
                    Expanded(child: SetupSmall('Leave', _leave)),
                  ]),
                  const Padding(
                    padding: EdgeInsets.only(top: 8),
                    child: Text('Leave keeps what you picked so far. Everything else stays as Lumen comes.', style: TextStyle(color: Ink2.faint, fontSize: 12)),
                  ),
                ]),
              ),
            ),
          ),
        ),
      ),
    );
  }

  Widget _next() => SetupButton('Next', () => _go(step + 1));

  Widget _body() {
    final p = AppPrefs.i, pp = PlayPrefs.i;
    switch (_steps[step]) {
      case 'language':
        return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          const SetupTitle('Language', 'The audio and subtitles that come by themselves, in films, series and channels.'),
          SetupGroup([
            SetupLine('Preferred audio', p.audioLang.isEmpty ? 'Original (the file\'s own)' : p.audioLang, () async {
              final l = await pickLang(context, p.audioLang, 'Original');
              if (l != null) p.setLang('audio_lang', l);
            }),
          ]),
          const SetupHead('Subtitles'),
          SetupGroup([
            SetupRadio('Off', 'Only when you pick them in the player', p.subLang.isEmpty && !SubsForced.on, () async {
              await p.setLang('sub_lang', '');
              await SubsForced.set(false);
              setState(() {});
            }),
            SetupRadio('Only forced ones', 'Signs and other languages spoken, when the sound is in your language', p.subLang.isEmpty && SubsForced.on, () async {
              await p.setLang('sub_lang', '');
              await SubsForced.set(true);
              setState(() {});
            }),
            SetupRadio('Always, in a language', p.subLang.isEmpty ? 'Pick the language' : p.subLang, p.subLang.isNotEmpty, () async {
              final l = await pickLang(context, p.subLang, 'Off');
              if (l != null && l.isNotEmpty) await p.setLang('sub_lang', l);
            }),
          ]),
          const SizedBox(height: 18),
          _next(),
        ]);
      case 'home':
        return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          const SetupTitle('Choose your Home', 'What comes first when Lumen opens on this phone. You can change it later in Settings → Home.'),
          LookCards(
            looks: [('sports', 'Sports first', homeHubPhone()), ('regular', 'Regular', homeClassicPhone()), ('movies', 'Movies and series', homeCinePhone())],
            chosen: home,
            pick: _setHome,
          ),
          SetupNote(switch (home) {
            'sports' => 'The games on now large at the top, then live sports, then films and series.',
            'movies' => 'Continue watching, films and series first. The game rows leave Home; Sports stays in the bar.',
            _ => 'Continue watching first, then today\'s games, films and series.',
          }),
          const SizedBox(height: 14),
          _next(),
        ]);
      case 'look':
        return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          const SetupTitle('Pick a look', 'A whole look at once: background, tiles and sizes. Change any part later in Settings → Appearance.'),
          GridView.count(
            crossAxisCount: 2,
            shrinkWrap: true,
            physics: const NeverScrollableScrollPhysics(),
            mainAxisSpacing: 14,
            crossAxisSpacing: 14,
            childAspectRatio: 0.74,
            children: [
              for (final k in Looks.styles.keys)
                LookSample(k, _lookNames[k]!, lookLine(k), look == k, () => _setLook(k)),
            ],
          ),
          const SetupHead('Text size'),
          SetupGroup([
            Padding(
              padding: const EdgeInsets.all(12),
              child: Wrap(spacing: 8, runSpacing: 8, children: [
                for (final (k, n) in const [(0, 'Compact'), (1, 'Regular'), (2, 'Larger')])
                  ChoiceChip(
                    label: Text(n),
                    selected: Looks.i.textSize == k,
                    onSelected: (_) => Looks.i.put('look_text', k),
                    selectedColor: Ink2.accent,
                    labelStyle: TextStyle(color: Looks.i.textSize == k ? Colors.black : Colors.white, fontWeight: FontWeight.w600),
                  ),
              ]),
            ),
          ]),
          const SizedBox(height: 14),
          _next(),
        ]);
      case 'channels':
        return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          const SetupTitle('Channel list', 'How Live TV shows the channels. Switch it any time in Settings → Live TV.'),
          LookCards(
            looks: [('list', 'List', livePhone(false, countries: p.liveCountries)), ('grid', 'Cards', livePhone(true, countries: p.liveCountries))],
            chosen: p.liveGrid ? 'grid' : 'list',
            pick: (id) => p.setLiveGrid(id == 'grid'),
          ),
          SetupNote(p.liveGrid ? 'Large channel cards side by side.' : 'Channel names, one under another, with what is on now.'),
          const SizedBox(height: 14),
          _next(),
        ]);
      case 'player':
        return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          const SetupTitle('Set up the player', 'A few settings people often miss. Keep them as they are if you are not sure.'),
          SetupGroup([
            SetupSwitch('Next episode by itself', 'When an episode ends, the next one plays', p.autoNext, (v) => p.set('auto_next', v)),
            SetupSwitch('Continue watching plays at once', 'Off: it opens the title\'s page with Resume first', p.resumeAtOnce, (v) => p.set('resume_at_once', v)),
            SetupSwitch('Up next before the end', 'The next episode is offered a little before the credits', pp.nextPrompt > 0, (v) => pp.put('pp_next', v ? 30 : 0)),
          ]),
          const SetupHead('Double tap skips'),
          SetupGroup([
            Padding(
              padding: const EdgeInsets.all(12),
              child: Wrap(spacing: 8, runSpacing: 8, children: [
                for (final s in const [5, 10, 15, 30])
                  ChoiceChip(
                    label: Text('$s s'),
                    selected: pp.seekStep == s,
                    onSelected: (_) => pp.put('pp_seek', s),
                    selectedColor: Ink2.accent,
                    labelStyle: TextStyle(color: pp.seekStep == s ? Colors.black : Colors.white, fontWeight: FontWeight.w600),
                  ),
              ]),
            ),
          ]),
          const SizedBox(height: 18),
          _next(),
        ]);
      case 'who':
        final many = Profiles.i.all.length > 1;
        return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          const SetupTitle('Who watches here?', 'Add a profile now, or later in Settings → Profiles. Each profile keeps its own Continue watching and favorites.'),
          SetupBigChoice('Just me', 'Keep one profile. You can add more later.', !many, () => _go(step + 1)),
          SetupBigChoice('More people', 'A profile each, with its own name and picture.', many, () {}),
          SetupGroup([
            for (final pr in Profiles.i.all)
              ListTile(leading: ProfileFace(pr, size: 36), title: Text(pr['name'] ?? '', style: const TextStyle(fontWeight: FontWeight.w600))),
            if (Profiles.i.all.length < Profiles.max)
              Padding(
                padding: const EdgeInsets.fromLTRB(14, 4, 8, 8),
                child: Row(children: [
                  Expanded(
                    child: TextField(
                      controller: more,
                      textCapitalization: TextCapitalization.words,
                      decoration: const InputDecoration(hintText: 'Their name', border: InputBorder.none),
                      onSubmitted: (_) => _addPerson(),
                    ),
                  ),
                  TextButton(onPressed: _addPerson, child: Text('Add', style: TextStyle(color: Ink2.accent, fontWeight: FontWeight.w700))),
                ]),
              ),
          ]),
          const SizedBox(height: 18),
          _next(),
        ]);
      default:
        return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          const SetupTitle('All set', 'Pick a line to change it now. Everything is also in Settings later.'),
          const SetupHead('This phone'),
          SetupGroup([
            SetupChange('Language', 'Audio: ${p.audioLang.isEmpty ? 'original' : p.audioLang} · Subtitles: ${_subsLine().toLowerCase()}', () => _go(0)),
            SetupChange('Home', _homeNames[home] ?? 'Regular', () => _go(1)),
            SetupChange('Look', _lookNames[look] ?? 'Classic', () => _go(2)),
            SetupChange('Channel list', p.liveGrid ? 'Cards' : 'List', () => _go(3)),
            SetupChange('Player', 'Next episode: ${p.autoNext ? 'on' : 'off'} · Double tap: ${pp.seekStep} s', () => _go(4)),
          ]),
          const SetupHead('Account'),
          SetupGroup([
            SetupChange('Who watches', Profiles.i.all.length == 1 ? 'Just you' : Profiles.i.all.map((x) => x['name']).join(', '), () => _go(5)),
          ]),
          const SizedBox(height: 18),
        ]);
    }
  }

  Future<void> _addPerson() async {
    final n = more.text.trim();
    if (n.isEmpty) return;
    await Profiles.i.add(n);
    more.clear();
    if (mounted) setState(() {});
  }
}

/// "Use forced subtitles" (Settings → Subtitles), read and set from here.
class SubsForced {
  static bool get on => SubLook.i.forced;
  static Future<void> set(bool v) => SubLook.i.put('sub_forced', v);
}

// ---- the pieces, shared by the first start and the steps ----

/// Lumen's name, large, its second half in the app's colour.
class LumenMark extends StatelessWidget {
  const LumenMark({super.key});
  @override
  Widget build(BuildContext context) => Text.rich(
        TextSpan(children: [
          TextSpan(text: 'Lu'),
          TextSpan(text: 'men', style: TextStyle(color: Ink2.accent)),
        ]),
        textAlign: TextAlign.center,
        style: TextStyle(fontSize: 40, fontWeight: FontWeight.w800, letterSpacing: -1.1),
      );
}

class SetupTitle extends StatelessWidget {
  final String title, text;
  const SetupTitle(this.title, this.text, {super.key});
  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.only(bottom: 16),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text(title, style: const TextStyle(fontSize: 30, fontWeight: FontWeight.w800, height: 1.1, letterSpacing: -0.8)),
          const SizedBox(height: 8),
          Text(text, style: const TextStyle(fontSize: 14.5, color: Ink2.soft, height: 1.3)),
        ]),
      );
}

class SetupHead extends StatelessWidget {
  final String text;
  const SetupHead(this.text, {super.key});
  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.fromLTRB(6, 18, 6, 8),
        child: Text(text.toUpperCase(), style: const TextStyle(color: Ink2.soft, fontSize: 12.5, fontWeight: FontWeight.w700, letterSpacing: 2)),
      );
}

class SetupNote extends StatelessWidget {
  final String text;
  const SetupNote(this.text, {super.key});
  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.fromLTRB(4, 10, 4, 0),
        child: Text(text, style: const TextStyle(color: Ink2.soft, fontSize: 13.5, height: 1.3)),
      );
}

class SetupDone extends StatelessWidget {
  final String text;
  const SetupDone(this.text, {super.key});
  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.symmetric(vertical: 10),
        child: Row(children: [
          const Icon(Icons.check_circle_rounded, color: Color(0xFF3CC46A)),
          const SizedBox(width: 10),
          Expanded(child: Text(text, style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w600))),
        ]),
      );
}

/// The large pill: filled in the app's colour (the step's main way on), or outlined.
class SetupButton extends StatelessWidget {
  final String label;
  final VoidCallback go;
  final bool main;
  const SetupButton(this.label, this.go, {super.key, this.main = true});
  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.only(top: 10),
        child: SizedBox(
          height: 52,
          child: main
              ? FilledButton(
                  style: FilledButton.styleFrom(backgroundColor: Ink2.accent, foregroundColor: Colors.black, shape: const StadiumBorder()),
                  onPressed: go,
                  child: Text(label, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700)),
                )
              : OutlinedButton(
                  style: OutlinedButton.styleFrom(foregroundColor: Colors.white, side: const BorderSide(color: Colors.white24, width: 1.5), shape: const StadiumBorder()),
                  onPressed: go,
                  child: Text(label, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700)),
                ),
        ),
      );
}

/// Back, Skip and Leave under each step.
class SetupSmall extends StatelessWidget {
  final String label;
  final VoidCallback go;
  const SetupSmall(this.label, this.go, {super.key});
  @override
  Widget build(BuildContext context) => SizedBox(
        height: 46,
        child: TextButton(
          style: TextButton.styleFrom(
            backgroundColor: Ink2.card,
            foregroundColor: Colors.white,
            shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(18), side: const BorderSide(color: Colors.white10)),
          ),
          onPressed: go,
          child: Text(label, style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700)),
        ),
      );
}

/// A way in: a coloured square icon, a name, a line under it, and an arrow.
class SetupCard extends StatelessWidget {
  final IconData icon;
  final Color color;
  final String title, text;
  final VoidCallback go;
  const SetupCard(this.icon, this.color, this.title, this.text, this.go, {super.key});
  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.only(bottom: 10),
        child: Material(
          color: Ink2.card,
          borderRadius: BorderRadius.circular(20),
          child: InkWell(
            borderRadius: BorderRadius.circular(20),
            onTap: go,
            child: Padding(
              padding: const EdgeInsets.fromLTRB(14, 13, 10, 13),
              child: Row(children: [
                Container(
                  width: 40,
                  height: 40,
                  decoration: BoxDecoration(color: color, borderRadius: BorderRadius.circular(12)),
                  child: Icon(icon, color: Colors.white, size: 21),
                ),
                const SizedBox(width: 14),
                Expanded(
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    Text(title, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700)),
                    const SizedBox(height: 2),
                    Text(text, style: const TextStyle(fontSize: 13, color: Ink2.soft, height: 1.25)),
                  ]),
                ),
                const Icon(Icons.chevron_right_rounded, color: Ink2.soft),
              ]),
            ),
          ),
        ),
      );
}

/// One of a few: a box ticked when it's the one chosen.
class SetupChoice extends StatelessWidget {
  final String title, text;
  final bool on;
  final VoidCallback go;
  const SetupChoice(this.title, this.text, this.on, this.go, {super.key});
  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.only(bottom: 10),
        child: Material(
          color: Ink2.card,
          borderRadius: BorderRadius.circular(18),
          child: InkWell(
            borderRadius: BorderRadius.circular(18),
            onTap: go,
            child: Padding(
              padding: const EdgeInsets.all(12),
              child: Row(children: [
                Icon(on ? Icons.check_box_rounded : Icons.check_box_outline_blank_rounded, color: on ? Ink2.accent : Colors.white38, size: 24),
                const SizedBox(width: 12),
                Expanded(
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    Text(title, style: const TextStyle(fontSize: 15.5, fontWeight: FontWeight.w700)),
                    Text(text, style: const TextStyle(fontSize: 13, color: Ink2.soft)),
                  ]),
                ),
              ]),
            ),
          ),
        ),
      );
}

/// A large card to pick: filled in the app's colour when it's the one chosen.
class SetupBigChoice extends StatelessWidget {
  final String title, text;
  final bool on;
  final VoidCallback go;
  const SetupBigChoice(this.title, this.text, this.on, this.go, {super.key});
  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.only(bottom: 14),
        child: Material(
          color: on ? Ink2.accent : Ink2.card,
          borderRadius: BorderRadius.circular(28),
          child: InkWell(
            borderRadius: BorderRadius.circular(28),
            onTap: go,
            child: Container(
              padding: const EdgeInsets.fromLTRB(18, 16, 18, 16),
              decoration: BoxDecoration(borderRadius: BorderRadius.circular(28), border: Border.all(color: on ? Colors.transparent : Colors.white10)),
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Text(title, style: TextStyle(fontSize: 19, fontWeight: FontWeight.w800, letterSpacing: -0.3, color: on ? Colors.black : Colors.white)),
                const SizedBox(height: 6),
                Text(text, style: TextStyle(fontSize: 13.5, height: 1.3, color: on ? Colors.black87 : Ink2.soft)),
              ]),
            ),
          ),
        ),
      );
}

/// Lines in one rounded box.
class SetupGroup extends StatelessWidget {
  final List<Widget> children;
  const SetupGroup(this.children, {super.key});
  @override
  Widget build(BuildContext context) => Material(
        color: Ink2.card,
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(22), side: const BorderSide(color: Colors.white10)),
        clipBehavior: Clip.antiAlias,
        child: Column(children: [
          for (var i = 0; i < children.length; i++) ...[
            if (i > 0) const Divider(height: 1, color: Colors.white10),
            children[i],
          ],
        ]),
      );
}

class SetupLine extends StatelessWidget {
  final String title, value;
  final VoidCallback go;
  const SetupLine(this.title, this.value, this.go, {super.key});
  @override
  Widget build(BuildContext context) => ListTile(
        contentPadding: const EdgeInsets.fromLTRB(18, 6, 10, 6),
        title: Text(title, style: const TextStyle(fontWeight: FontWeight.w600, fontSize: 15.5)),
        trailing: Row(mainAxisSize: MainAxisSize.min, children: [
          Text(value, style: const TextStyle(color: Ink2.soft)),
          const Icon(Icons.chevron_right_rounded, color: Ink2.soft),
        ]),
        onTap: go,
      );
}

class SetupRadio extends StatelessWidget {
  final String title, text;
  final bool on;
  final VoidCallback go;
  const SetupRadio(this.title, this.text, this.on, this.go, {super.key});
  @override
  Widget build(BuildContext context) => ListTile(
        contentPadding: const EdgeInsets.fromLTRB(14, 4, 14, 4),
        leading: Icon(on ? Icons.radio_button_checked_rounded : Icons.radio_button_off_rounded, color: on ? Ink2.accent : Colors.white38, size: 28),
        title: Text(title, style: TextStyle(fontWeight: FontWeight.w600, color: on ? Colors.white : Colors.white70)),
        subtitle: Text(text, style: const TextStyle(color: Ink2.faint)),
        onTap: go,
      );
}

class SetupSwitch extends StatelessWidget {
  final String title, text;
  final bool on;
  final void Function(bool) set;
  const SetupSwitch(this.title, this.text, this.on, this.set, {super.key});
  @override
  Widget build(BuildContext context) => SwitchListTile(
        contentPadding: const EdgeInsets.fromLTRB(18, 4, 12, 4),
        value: on,
        onChanged: set,
        activeThumbColor: Colors.white,
        activeTrackColor: Ink2.accent,
        title: Text(title, style: const TextStyle(fontWeight: FontWeight.w600)),
        subtitle: Text(text, style: const TextStyle(color: Ink2.soft)),
      );
}

/// A summary line: what was picked, with Change on the right.
class SetupChange extends StatelessWidget {
  final String title, value;
  final VoidCallback go;
  const SetupChange(this.title, this.value, this.go, {super.key});
  @override
  Widget build(BuildContext context) => InkWell(
        onTap: go,
        child: Padding(
          padding: const EdgeInsets.fromLTRB(18, 14, 18, 14),
          child: Row(children: [
            Expanded(
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Text(title, style: const TextStyle(fontSize: 15.5, fontWeight: FontWeight.w600)),
                const SizedBox(height: 2),
                Text(value, style: const TextStyle(color: Ink2.soft)),
              ]),
            ),
            Text('Change', style: TextStyle(color: Ink2.accent, fontWeight: FontWeight.w700, fontSize: 15)),
          ]),
        ),
      );
}

/// A small drawing of a look, as Home would show it with that look: two rows of Continue watching with
/// names, time left and a line, then Tonight. Made-up titles, drawn pictures.
class LookSample extends StatelessWidget {
  final String id, name, text;
  final bool on;
  final VoidCallback go;
  const LookSample(this.id, this.name, this.text, this.on, this.go, {super.key});

  /// What each look is, in a line.
  static String line(String k) => switch (k) {
        'black' => 'Pure black, for an OLED screen.',
        'cinematic' => 'A photo from your titles behind every screen.',
        'warm' => 'A soft warm gradient behind every screen.',
        'big' => 'Bigger tiles and writing, easy to read from afar.',
        _ => 'Dark and calm, as Lumen comes.',
      };

  static const _films = [('Harbor Lights', '7 min left', '2023'), ('Night Shift', '6 min left', '2022'), ('Ridgeline', '2 min left', '2024')];
  static const _shows = [('Cold Coast', '3 min left', '2021'), ('Low Tide', '3 min left', '2023'), ('Orbit', '4 min left', '2020')];
  static const _skies = [
    [Color(0xFF1E3A5F), Color(0xFF0B1320)],
    [Color(0xFF4B1F5E), Color(0xFF10091A)],
    [Color(0xFF5E3A1E), Color(0xFF1A100A)],
  ];

  @override
  Widget build(BuildContext context) {
    final Decoration paint = switch (id) {
      'black' => const BoxDecoration(color: Colors.black),
      'warm' => const BoxDecoration(gradient: LinearGradient(begin: Alignment.topCenter, end: Alignment.bottomCenter, colors: [Color(0xFF5A2A2E), Color(0xFF3A1D26), Color(0xFF1C1016)])),
      // a drawn landscape, dimmed, as a photo behind the screen
      'cinematic' => const BoxDecoration(
          gradient: LinearGradient(begin: Alignment.topCenter, end: Alignment.bottomCenter, colors: [Color(0xFF4E6C88), Color(0xFF2C3F52), Color(0xFF1A2530), Color(0xFF0C1218)], stops: [0, 0.35, 0.7, 1]),
        ),
      _ => const BoxDecoration(color: Color(0xFF111114)),
    };
    final big = id == 'big';
    final tileW = big ? 170.0 : 96.0;
    Widget tile(int i, (String, String, String) t) => Container(
          width: tileW,
          margin: const EdgeInsets.only(right: 6),
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            AspectRatio(
              aspectRatio: 16 / 9,
              child: Container(
                decoration: BoxDecoration(
                  borderRadius: BorderRadius.circular(6),
                  gradient: LinearGradient(colors: _skies[i % 3], begin: Alignment.topRight, end: Alignment.bottomLeft),
                ),
                child: Stack(children: [
                  const Center(child: Icon(Icons.play_arrow_rounded, size: 14, color: Colors.white70)),
                  Positioned(
                    left: 0,
                    right: 0,
                    bottom: 0,
                    child: FractionallySizedBox(
                      alignment: Alignment.centerLeft,
                      widthFactor: 0.3 + 0.2 * i,
                      child: Container(height: 2, color: Ink2.accent),
                    ),
                  ),
                ]),
              ),
            ),
            const SizedBox(height: 3),
            Text(t.$1, maxLines: 1, overflow: TextOverflow.clip, style: TextStyle(fontSize: big ? 9 : 7.5, fontWeight: FontWeight.w600)),
            Row(children: [
              Expanded(child: Text(t.$2, maxLines: 1, style: TextStyle(fontSize: big ? 7.5 : 6.5, color: Colors.white54))),
              Text(t.$3, style: TextStyle(fontSize: big ? 7 : 6, color: Colors.white54)),
            ]),
          ]),
        );
    Widget row(String head, List<(String, String, String)> l) => Padding(
          padding: const EdgeInsets.only(bottom: 8),
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text(head, style: TextStyle(fontSize: big ? 10 : 8.5, fontWeight: FontWeight.w700)),
            const SizedBox(height: 4),
            SizedBox(
              height: tileW * 9 / 16 + (big ? 30 : 26),
              child: OverflowBox(
                alignment: Alignment.topLeft,
                maxWidth: double.infinity,
                child: Row(children: [for (final (i, t) in l.indexed) tile(i, t)]),
              ),
            ),
          ]),
        );
    return GestureDetector(
      onTap: go,
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Expanded(
          child: AnimatedContainer(
            duration: const Duration(milliseconds: 200),
            foregroundDecoration: BoxDecoration(
              borderRadius: BorderRadius.circular(18),
              border: Border.all(color: on ? Ink2.accent : Colors.white12, width: on ? 2.5 : 1),
            ),
            decoration: BoxDecoration(borderRadius: BorderRadius.circular(18)),
            clipBehavior: Clip.antiAlias,
            // a drawing: what doesn't fit is cut at its foot and its right side, never pushed out of the card
            child: DecoratedBox(
              decoration: paint,
              child: Padding(
                padding: const EdgeInsets.fromLTRB(9, 9, 0, 0),
                child: SingleChildScrollView(
                  physics: const NeverScrollableScrollPhysics(),
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    row('Continue watching · Movies', _films),
                    row('Continue watching · Series', _shows),
                    Padding(
                      padding: const EdgeInsets.only(right: 9),
                      child: Row(children: [
                        Text('Tonight', style: TextStyle(fontSize: big ? 10 : 8.5, fontWeight: FontWeight.w700)),
                        const Spacer(),
                        Text('More', style: TextStyle(fontSize: 7, color: Ink2.accent)),
                      ]),
                    ),
                  ]),
                ),
              ),
            ),
          ),
        ),
        const SizedBox(height: 8),
        Text(name, style: TextStyle(fontSize: 17, fontWeight: FontWeight.w800, color: on ? Ink2.accent : Colors.white)),
        Text(text, maxLines: 2, style: const TextStyle(color: Ink2.soft, fontSize: 12.5, height: 1.25)),
      ]),
    );
  }
}

/// What each look is, in a line (the first start and Settings → Appearance).
String lookLine(String k) => LookSample.line(k);
