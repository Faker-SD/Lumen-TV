import 'dart:async';

import 'package:flutter/material.dart';
import 'package:media_kit/media_kit.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'play_prefs.dart';
import 'prefs.dart';
import 'sub_look.dart';
import 'subs_settings.dart' show SubSample, pickLang;

/// The player's own settings, from the key on its bar (the owner, 2026-12-23: as on the TV, all of them, easy to
/// read): a panel in parts (languages, subtitles, controls and the clock, skipping, episodes, picture and sound).
/// A tap on a line moves it to its next choice, at once; the same settings Settings keeps, and a few of the
/// player's own (the clock).
Future<void> showPlayerSettings(BuildContext context) => showGeneralDialog<void>(
      context: context,
      barrierDismissible: true,
      barrierLabel: 'Close',
      barrierColor: const Color(0x55000000),
      transitionDuration: const Duration(milliseconds: 220),
      // a panel at the right, over the film, as on the TV (the owner, 2026-12-23: not the Settings pages)
      pageBuilder: (c, _, __) {
        final w = MediaQuery.of(c).size.width;
        return Align(
          alignment: Alignment.centerRight,
          child: Material(
            color: const Color(0xF7101216),
            child: SizedBox(width: w > 600 ? (w * 0.42).clamp(360.0, 460.0) : w * 0.92, height: double.infinity, child: const _Panel()),
          ),
        );
      },
      transitionBuilder: (c, a, _, child) => SlideTransition(position: Tween(begin: const Offset(1, 0), end: Offset.zero).animate(CurvedAnimation(parent: a, curve: Curves.easeOutCubic)), child: child),
    );

/// The clock over the film: 0 off, 1 the time, 2 time left, 3 when it ends, 4 all three; and where, and how big.
class PlayerClockPrefs {
  static int mode = 0, place = 0, size = 1;
  static Future<void> load() async {
    final p = await SharedPreferences.getInstance();
    mode = p.getInt('pl_clock') ?? 0;
    place = p.getInt('pl_clock_pos') ?? 0;
    size = p.getInt('pl_clock_size') ?? 1;
  }

  static Future<void> put(String key, int v) async {
    final p = await SharedPreferences.getInstance();
    await p.setInt(key, v);
    await load();
  }
}

class _Panel extends StatefulWidget {
  const _Panel();
  @override
  State<_Panel> createState() => _PanelState();
}

class _PanelState extends State<_Panel> {
  @override
  void initState() {
    super.initState();
    PlayerClockPrefs.load().then((_) => mounted ? setState(() {}) : null);
  }

  int _near(List<num> all, num v) {
    var best = 0;
    for (var i = 0; i < all.length; i++) {
      if ((all[i] - v).abs() < (all[best] - v).abs()) best = i;
    }
    return best;
  }

  Widget _head(String t) => Padding(
        padding: const EdgeInsets.fromLTRB(16, 22, 16, 6),
        child: Text(t.toUpperCase(), style: const TextStyle(fontSize: 11.5, letterSpacing: 1.3, color: Colors.white54, fontWeight: FontWeight.w600)),
      );

  /// A line: its name, its choice on the right; a tap moves to the next choice.
  Widget _line(String name, List<String> choices, int at, Future<void> Function(int) set) {
    final i = at.clamp(0, choices.length - 1);
    return ListTile(
      dense: true,
      title: Text(name, style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w500)),
      trailing: Text(choices[i], style: TextStyle(fontSize: 14, color: Theme.of(context).colorScheme.primary, fontWeight: FontWeight.w600)),
      onTap: () async {
        await set((i + 1) % choices.length);
        if (mounted) setState(() {});
      },
    );
  }

  Widget _open(String name, String value, Future<void> Function() go) => ListTile(
        dense: true,
        title: Text(name, style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w500)),
        trailing: Row(mainAxisSize: MainAxisSize.min, children: [
          Text(value, style: const TextStyle(fontSize: 14, color: Colors.white70)),
          const Icon(Icons.chevron_right_rounded, color: Colors.white54),
        ]),
        onTap: () async {
          await go();
          if (mounted) setState(() {});
        },
      );

  Future<void> _editButtons() async {
    final pp = PlayPrefs.i;
    await showModalBottomSheet<void>(
      context: context,
      backgroundColor: const Color(0xF7141416),
      builder: (c) => StatefulBuilder(
        builder: (c, set) => SafeArea(
          child: ListView(shrinkWrap: true, padding: const EdgeInsets.symmetric(vertical: 12), children: [
            const Padding(padding: EdgeInsets.fromLTRB(16, 0, 16, 8), child: Text('Edit buttons', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w600))),
            for (final e in PlayPrefs.buttons.entries)
              CheckboxListTile(
                title: Text(e.value),
                value: pp.shows(e.key),
                onChanged: (v) async {
                  final h = {...pp.hidden};
                  v == true ? h.remove(e.key) : h.add(e.key);
                  await pp.put('pp_hidden', h);
                  set(() {});
                },
              ),
            TextButton(
              onPressed: () async {
                await pp.put('pp_hidden', <String>{});
                set(() {});
              },
              child: const Text('As it started'),
            ),
          ]),
        ),
      ),
    );
  }

  Widget _part(List<Widget> rows, {bool first = false, bool last = false}) =>
      SliverPadding(padding: EdgeInsets.fromLTRB(4, first ? 16 : 0, 4, last ? 30 : 0), sliver: SliverList.list(children: rows));

  @override
  Widget build(BuildContext context) {
    final a = AppPrefs.i, s = SubLook.i, pp = PlayPrefs.i;
    const onOff = ['Off', 'On'];
    final colours = SubLook.colours.entries.toList();
    const sizes = [24.0, 30.0, 40.0, 52.0, 64.0];
    const bgs = [0.0, 0.25, 0.5, 0.75, 1.0];
    const offs = [8.0, 24.0, 48.0, 80.0, 120.0];
    const steps = [5, 10, 15, 30, 60];
    const prompts = [10, 20, 30, 60];
    return SafeArea(
      child: CustomScrollView(slivers: [
        _part(first: true, [
        const Padding(
          padding: EdgeInsets.fromLTRB(16, 0, 16, 4),
          child: Text('Player settings', style: TextStyle(fontSize: 21, fontWeight: FontWeight.w700)),
        ),
        _head('Languages'),
        _open('Preferred audio', a.audioLang.isEmpty ? 'As the film has it' : a.audioLang, () async {
          final l = await pickLang(context, a.audioLang, 'As the film has it');
          if (l != null) await a.setLang('audio_lang', l);
        }),
        _open('Second audio', a.audioLang2.isEmpty ? 'None' : a.audioLang2, () async {
          final l = await pickLang(context, a.audioLang2, 'None');
          if (l != null) await a.setLang('audio_lang2', l);
        }),
        _open('Preferred subtitles', a.subLang.isEmpty ? 'Off' : a.subLang, () async {
          final l = await pickLang(context, a.subLang, 'Off');
          if (l != null) await a.setLang('sub_lang', l);
        }),
        _line('Forced subtitles (signs, other languages)', onOff, s.forced ? 1 : 0, (k) => s.put('sub_forced', k == 1)),
        _line('Only my languages in Subtitles', onOff, s.onlyPreferred ? 1 : 0, (k) => s.put('sub_only_pref', k == 1)),
        _line('Subtitles from OpenSubtitles', onOff, a.builtinSubs ? 1 : 0, (k) => a.set('builtin_subs', k == 1)),
        ]),
        // the sample stays at the top while the subtitles' lines go by, and leaves with them (the owner, 2026-12-25)
        SliverMainAxisGroup(slivers: [
        const SliverPersistentHeader(pinned: true, delegate: _Sample()),
        _part([
        _head('Subtitles'),
        _line('Size', const ['Small', 'Medium', 'Normal', 'Large', 'Huge'], _near(sizes, s.size), (k) => s.put('sub_px', sizes[k])),
        _line('Colour', [for (final c in colours) c.key], colours.indexWhere((c) => c.value == s.colour).clamp(0, colours.length - 1), (k) => s.put('sub_colour', colours[k].value)),
        _line('Background', const ['Off', '25%', '50%', '75%', 'Solid'], _near(bgs, s.background), (k) => s.put('sub_bg', bgs[k])),
        _line('Position', const ['Lowest', 'Low', 'Normal', 'Higher', 'Highest'], _near(offs, s.offset), (k) => s.put('sub_offset', offs[k])),
        _line('Font', SubLook.fonts, SubLook.fonts.indexOf(s.font).clamp(0, SubLook.fonts.length - 1), (k) => s.put('sub_font', SubLook.fonts[k])),
        _line('Bold', onOff, s.bold ? 1 : 0, (k) => s.put('sub_bold', k == 1)),
        _line('Outline', onOff, s.outline ? 1 : 0, (k) => s.put('sub_outline', k == 1)),
        _line('Shadow', onOff, s.shadow ? 1 : 0, (k) => s.put('sub_shadow', k == 1)),
        ]),
        ]),
        _part(last: true, [
        _head('Controls and clock'),
        _open('Edit buttons', '${PlayPrefs.buttons.keys.where(pp.shows).length} on the bar', _editButtons),
        _line('Clock while watching', const ['Off', 'Time', 'Time left', 'Finish time', 'All three'], PlayerClockPrefs.mode, (k) => PlayerClockPrefs.put('pl_clock', k)),
        _line('Clock position', const ['Top right', 'Top left', 'Bottom right'], PlayerClockPrefs.place, (k) => PlayerClockPrefs.put('pl_clock_pos', k)),
        _line('Clock size', const ['Small', 'Normal', 'Large'], PlayerClockPrefs.size, (k) => PlayerClockPrefs.put('pl_clock_size', k)),
        _line('Logo of the film on the controls', onOff, pp.showLogo ? 1 : 0, (k) => pp.put('pp_logo', k == 1)),
        _head('Skip'),
        _line('Skip back and forward', const ['5 s', '10 s', '15 s', '30 s', '60 s'], _near(steps, pp.seekStep), (k) => pp.put('pp_seek', steps[k])),
        _line('Intro and outro', const ['Skip button', 'Skip by itself', 'Off'], pp.skipMode, (k) => pp.put('pp_skip', k)),
        _line('Skip buttons on the picture', onOff, pp.showSkips ? 1 : 0, (k) => pp.put('pp_skips', k == 1)),
        _head('Episodes'),
        _line('Next episode by itself', onOff, a.autoNext ? 1 : 0, (k) => a.set('auto_next', k == 1)),
        _line('The next one is offered', const ['10 s before the end', '20 s before', '30 s before', '60 s before'], _near(prompts, pp.nextPrompt), (k) => pp.put('pp_next', prompts[k])),
        _line('Are you still watching?', const ['Never', 'After 1 episode', 'After 2', 'After 3'], a.stillAfter.clamp(0, 3), (k) => a.setStill(k)),
        _head('Picture and sound'),
        _line('Picture and name while loading', onOff, pp.loadingCover ? 1 : 0, (k) => pp.put('pp_cover', k == 1)),
        _line('Night mode key (evens out loud and quiet)', onOff, s.nightButton ? 1 : 0, (k) => s.put('night_button', k == 1)),
        const Padding(
          padding: EdgeInsets.fromLTRB(16, 18, 16, 0),
          child: Text('A tap changes a line. The same settings as in Settings, kept on this phone.', style: TextStyle(color: Colors.white54, fontSize: 12.5)),
        ),
        ]),
      ]),
    );
  }
}

/// The subtitles' sample, held at the panel's top.
class _Sample extends SliverPersistentHeaderDelegate {
  const _Sample();
  @override
  double get minExtent => 126;
  @override
  double get maxExtent => 126;
  @override
  bool shouldRebuild(_Sample old) => false;
  @override
  Widget build(BuildContext context, double shrinkOffset, bool overlapsContent) =>
      const ColoredBox(color: Color(0xFF101216), child: Padding(padding: EdgeInsets.fromLTRB(16, 8, 16, 8), child: SubSample(height: 110, scale: 0.42)));
}

/// The clock over the film, as set in the player's settings.
class PlayerClock extends StatefulWidget {
  const PlayerClock({super.key, required this.player});
  final Player player;
  @override
  State<PlayerClock> createState() => _PlayerClockState();
}

class _PlayerClockState extends State<PlayerClock> {
  Timer? _t;

  @override
  void initState() {
    super.initState();
    PlayerClockPrefs.load().then((_) => mounted ? setState(() {}) : null);
    _t = Timer.periodic(const Duration(seconds: 5), (_) => mounted ? PlayerClockPrefs.load().then((_) => mounted ? setState(() {}) : null) : null);
  }

  @override
  void dispose() {
    _t?.cancel();
    super.dispose();
  }

  String _hm(DateTime d) => TimeOfDay.fromDateTime(d).format(context);

  @override
  Widget build(BuildContext context) {
    final mode = PlayerClockPrefs.mode;
    if (mode == 0) return const SizedBox.shrink();
    final st = widget.player.state;
    final left = st.duration > Duration.zero ? st.duration - st.position : Duration.zero;
    final now = DateTime.now();
    final leftS = left > Duration.zero ? (left.inMinutes >= 60 ? '${left.inHours}h ${left.inMinutes % 60}m left' : '${left.inMinutes.clamp(1, 59)}m left') : '';
    final ends = left > Duration.zero ? 'Ends ${_hm(now.add(left))}' : '';
    final text = switch (mode) {
      2 => leftS.isEmpty ? _hm(now) : leftS,
      3 => ends.isEmpty ? _hm(now) : ends,
      4 => [_hm(now), if (leftS.isNotEmpty) leftS, if (ends.isNotEmpty) ends].join('  ·  '),
      _ => _hm(now),
    };
    final place = PlayerClockPrefs.place;
    final box = Container(
      padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 5),
      decoration: BoxDecoration(color: const Color(0x99000000), borderRadius: BorderRadius.circular(12)),
      child: Text(text, style: TextStyle(fontSize: const [12.0, 14.0, 17.0][PlayerClockPrefs.size.clamp(0, 2)], fontWeight: FontWeight.w600, color: Colors.white)),
    );
    return SafeArea(
      child: Align(
        alignment: place == 1 ? Alignment.topLeft : place == 2 ? Alignment.bottomRight : Alignment.topRight,
        child: Padding(padding: const EdgeInsets.all(14), child: IgnorePointer(child: box)),
      ),
    );
  }
}
