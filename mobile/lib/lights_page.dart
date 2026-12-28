import 'package:flutter/material.dart';

import 'lights.dart';
import 'lights_hub.dart' show Light;
import 'package:url_launcher/url_launcher.dart';
import 'sync.dart' show Account;
import 'tv_send.dart' show sendAlexaToTv;
import 'ui.dart';

/// Settings → Lights: the room's lights go down with a film (the owner, 2026-12-27, first on the TV).
class LightsPage extends StatefulWidget {
  const LightsPage({super.key});
  @override
  State<LightsPage> createState() => _LightsPageState();
}

class _LightsPageState extends State<LightsPage> {
  /// What's going on, said on the page; empty with nothing.
  String busy = '', said = '';
  VoidCallback? stop;

  @override
  void initState() {
    super.initState();
    Lights.i.load().then((_) => _away());
  }

  bool away = false;
  Future<void> _away() async {
    final a = !await Lights.i.atHome();
    if (mounted && a != away) setState(() => away = a);
  }

  @override
  void dispose() {
    stop?.call();
    super.dispose();
  }

  Future<void> _do(String what, Future<String> Function() f) async {
    if (busy.isNotEmpty) return;
    setState(() {
      busy = what;
      said = '';
    });
    var end = '';
    try {
      end = await f();
    } on Object {
      end = 'The lights didn\'t answer. Are they on, and on the same Wi-Fi as this phone?';
    }
    stop = null;
    if (mounted) {
      setState(() {
        busy = '';
        said = end;
      });
    }
  }

  Future<void> _choose(String title, Map<int, String> of, int now, String key) async {
    final got = await showModalBottomSheet<int>(
      context: context,
      backgroundColor: const Color(0xFF141416),
      builder: (c) => SafeArea(
        child: ListView(shrinkWrap: true, children: [
          Padding(padding: const EdgeInsets.all(16), child: Text(title, style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w700))),
          for (final e in of.entries)
            ListTile(title: Text(e.value), trailing: e.key == now ? Icon(Icons.check_rounded, color: Ink2.accent) : null, onTap: () => Navigator.pop(c, e.key)),
        ]),
      ),
    );
    if (got != null) await Lights.i.put(key, got);
  }

  Widget _head(String t) => Padding(
        padding: const EdgeInsets.fromLTRB(4, 22, 4, 8),
        child: Text(t, style: const TextStyle(color: Ink2.soft, fontSize: 14, fontWeight: FontWeight.w600)),
      );

  Widget _card(List<Widget> rows) => Material(
        color: const Color(0xFF1C1C1F),
        borderRadius: BorderRadius.circular(16),
        clipBehavior: Clip.antiAlias,
        child: Column(children: rows),
      );

  Widget _switch(String title, String sub, bool on, ValueChanged<bool> change) => SwitchListTile(
        title: Text(title, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w600)),
        subtitle: sub.isEmpty ? null : Text(sub, style: const TextStyle(color: Ink2.soft, fontSize: 13)),
        value: on,
        activeTrackColor: Ink2.accent,
        onChanged: change,
      );

  Widget _row(String title, String sub, String value, VoidCallback? tap) => ListTile(
        title: Text(title, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w600)),
        subtitle: sub.isEmpty ? null : Text(sub, style: const TextStyle(color: Ink2.soft, fontSize: 13)),
        trailing: value.isEmpty ? const Icon(Icons.chevron_right_rounded, color: Colors.white38) : Text(value, style: const TextStyle(color: Ink2.soft, fontSize: 15)),
        onTap: tap,
      );

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: Lights.i,
        builder: (context, _) {
          final l = Lights.i;
          final all = l.all;
          return Scaffold(
            backgroundColor: Ink2.page,
            appBar: AppBar(backgroundColor: Ink2.bar, title: const Text('Lights', style: TextStyle(fontWeight: FontWeight.w700))),
            body: ListView(padding: const EdgeInsets.fromLTRB(16, 8, 16, 40), children: [
              const Text('Your lights go down when a film or an episode starts on this phone, up a little when you pause, and back as they were at the end.',
                  style: TextStyle(color: Ink2.soft, fontSize: 14, height: 1.35)),
              if (all.isNotEmpty || l.alexa) ...[
                const SizedBox(height: 14),
                _card([_switch('Lights with films', 'Off, Lumen leaves your lights alone. Everything below stays as you set it up', l.on, (v) => l.put('on', v))]),
              ],
              if (busy.isNotEmpty || said.isNotEmpty) ...[
                const SizedBox(height: 14),
                Container(
                  padding: const EdgeInsets.all(14),
                  decoration: BoxDecoration(color: Ink2.accent.withValues(alpha: 0.16), borderRadius: BorderRadius.circular(14)),
                  child: Row(children: [
                    if (busy.isNotEmpty) ...[const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2)), const SizedBox(width: 12)],
                    Expanded(child: Text(busy.isNotEmpty ? busy : said, style: const TextStyle(fontSize: 15, height: 1.3))),
                    if (stop != null) TextButton(onPressed: () => stop?.call(), child: const Text('Stop')),
                  ]),
                ),
              ],
              if (away && (all.isNotEmpty || l.alexa)) ...[
                const SizedBox(height: 14),
                _card([
                  _row('Not on this Wi-Fi yet', 'Lights was set up on another one, so films here leave them alone. Tap if this is home too', '', () async {
                    await l.hereToo();
                    _away();
                  }),
                ]),
              ],
              if (all.isNotEmpty) ...[
                _head('Lights of this room'),
                _card([
                  for (final x in all)
                    _switch(x.name, x.wifi ? 'Changes for a moment when you pick it, so you see which one it is' : '', l.uses(x), (v) => _use(x, v)),
                ]),
              ],
              _head('Your lights'),
              _card([
                if (!l.paired) _hub('Find my Lutron box', 'For Lutron lights with their Smart Hub, the small white box joined to your router', 'Found it. Press the small button on the back of the box, once.', l.pair),
                if (!l.hue) _hub('Find my Philips Hue bridge', 'For Hue lights with their bridge, the white box joined to your router', 'Found it. Press the big round button on the bridge, once.', l.pairHue),
                _row('Find my Wi-Fi lights', 'Govee, WiZ and LIFX lights, with no box. For Govee, first switch on LAN Control in each light\'s settings in the Govee app', '',
                    () => _do('Looking for them…', () async {
                          final n = await l.findWifi();
                          return n == 0 ? 'No light answered. For Govee, is LAN Control on in its app? If your phone just asked about your local network, allow it and try again.' : 'Lights found: $n. Pick them above.';
                        })),
              ]),
              _head('Alexa'),
              _alexa(l),
              if (all.isNotEmpty || l.alexa) ...[
                _head('What they do'),
                _card([
                  if (all.isNotEmpty) _row('When it starts', '', lightsStart[l.start] ?? '${l.start}%', () => _choose('When it starts', lightsStart, l.start, 'start')),
                  if (all.isNotEmpty) _row('When paused', '', lightsPause[l.pause] ?? '${l.pause}%', () => _choose('When paused', lightsPause, l.pause, 'pause')),
                  _row('From', 'Films started before this time leave the lights alone', lightsHour(l.from),
                      () => _choose('From', {-1: lightsHour(-1), for (var i = 0; i < 24; i++) (i + 12) % 24: lightsHour((i + 12) % 24)}, l.from, 'from')),
                  if (l.from >= 0) _row('Until', '', lightsHour(l.until), () => _choose('Until', {for (var i = 0; i < 24; i++) i: lightsHour(i)}, l.until, 'until')),
                  if (all.isNotEmpty) _switch('Back as they were at the end', '', l.back, (v) => l.put('back', v)),
                  _switch('Only at home', 'Only on the Wi-Fi where you set it up, so a film somewhere else leaves your house alone', l.homeOnly, (v) async {
                    await l.put('home_only', v);
                    if (v) await l.hereToo();
                    _away();
                  }),
                  _switch('Games too', '', l.games, (v) => l.put('games', v)),
                  if (all.isNotEmpty) _row('Try it', 'The lights you picked change for a few seconds, then go back', '', () {
                    if (!all.any(l.uses)) return setState(() => said = 'Pick a light first.');
                    _do('Trying…', () async => await l.tryIt() ? '' : 'The lights didn\'t answer.');
                  }),
                ]),
              ],
              if (l.paired || l.hue) ...[
                _head('Your boxes'),
                _card([
                  _row('Read the lights again', '', '', () => _do('Reading…', () async {
                        await l.read();
                        return '';
                      })),
                  if (l.paired) _row('Forget the Lutron box', 'Lumen won\'t touch its lights until you pair it again', '', () => l.forget()),
                  if (l.hue) _row('Forget the Hue bridge', 'Lumen won\'t touch its lights until you pair it again', '', () => l.forgetHue()),
                ]),
              ],
            ]),
          );
        },
      );

  /// A hub with a button, looked for and paired.
  Widget _hub(String title, String sub, String press, Future<String?> Function(void Function(void Function() stop) ready) pair) => _row(title, sub, '', () => _do('Looking for it…', () async {
        final bad = await pair((s) {
          if (!mounted) return s();
          setState(() {
            stop = s;
            busy = press;
          });
        });
        return bad ?? 'Connected. Pick your lights above.';
      }));

  /// The rest of the house, through the person's own Alexa routines.
  Widget _alexa(Lights l) {
    if (!l.alexa) {
      return _card([
        if (Account.i.signedIn)
          _row('Use the Alexa from my account', 'Already connected on another device with this Lumen account? It comes here with its buttons, nothing to paste', '',
              () => _do('Asking your account…', () async => await Account.i.alexaTake() ?? 'Alexa connected.')),
        _row('Connect Alexa', 'For any light you have in Alexa, of any brand, through Voice Monkey, a free service that starts your Alexa routines', '', _connect),
      ]);
    }
    final names = {'': 'Nothing', for (final b in l.buttons) b.$1: b.$2};
    const says = ['When it starts', 'When paused', 'At the end'];
    return _card([
      for (var k = 0; k < 3; k++)
        _row(says[k], l.buttons.isEmpty ? 'Voice Monkey has no buttons yet: make them there, then read them again' : '', names[l.button(k)] ?? 'Nothing', () async {
          final ids = names.keys.toList();
          final got = await showModalBottomSheet<String>(
            context: context,
            backgroundColor: const Color(0xFF141416),
            builder: (c) => SafeArea(
              child: ListView(shrinkWrap: true, children: [
                Padding(padding: const EdgeInsets.all(16), child: Text(says[k], style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w700))),
                for (final id in ids)
                  ListTile(title: Text(names[id]!), trailing: id == l.button(k) ? Icon(Icons.check_rounded, color: Ink2.accent) : null, onTap: () => Navigator.pop(c, id)),
              ]),
            ),
          );
          if (got == null) return;
          await l.put(Lights.moments[k], got);
          await Account.i.alexaKeep();
        }),
      _row('Try it', 'The start\'s routine, and the end\'s a few seconds after', '', () => _do('Trying…', () async {
            await l.tryAlexa();
            return '';
          })),
      _row('Read the buttons again', '', '', () => _do('Reading…', () async {
            await l.readAlexa();
            await Account.i.alexaKeep();
            return '';
          })),
      _row('Send it to the TV', 'The same token and buttons on Lumen on your TV, with nothing to paste there', '', () => sendAlexaToTv(context, l.alexaForTv)),
      _row('Disconnect Alexa', '', '', () => l.forgetAlexa()),
    ]);
  }

  Future<void> _connect() async {
    final c = TextEditingController();
    Widget step(int n, String t, [String? link]) => Padding(
          padding: const EdgeInsets.only(bottom: 12),
          child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text('$n. ', style: TextStyle(color: Ink2.accent, fontSize: 15, fontWeight: FontWeight.w700)),
            Expanded(
              child: GestureDetector(
                onTap: link == null ? null : () => launchUrl(Uri.parse('https://$link'), mode: LaunchMode.externalApplication),
                child: Text.rich(TextSpan(text: t, children: [if (link != null) TextSpan(text: '\n$link', style: TextStyle(color: Ink2.accent))]), style: const TextStyle(fontSize: 15, height: 1.35)),
              ),
            ),
          ]),
        );
    final token = await showModalBottomSheet<String>(
      context: context,
      backgroundColor: const Color(0xFF141416),
      isScrollControlled: true,
      builder: (x) => SafeArea(
        child: Padding(
          padding: EdgeInsets.fromLTRB(20, 20, 20, 20 + MediaQuery.viewInsetsOf(x).bottom),
          child: SingleChildScrollView(
            child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, mainAxisSize: MainAxisSize.min, children: [
              const Text('Connect Alexa', style: TextStyle(fontSize: 20, fontWeight: FontWeight.w700)),
              const SizedBox(height: 14),
              step(1, 'Make a free account, with the same Amazon account as your Alexa.', 'voicemonkey.io/start'),
              step(2, 'Make two Routine Triggers: Movie starts and Movie ends. A third, Movie paused, only if you want some light in a pause.', 'app.voicemonkey.io/routines'),
              step(3, 'In the Alexa app make a routine for each. When this happens: the device Alexa Voice Monkey v3, then the one with that name. Then your lights: off when it starts, on when it ends.'),
              step(4, 'Make a token, copy it and paste it here. It\'s like a password: don\'t share it.', 'app.voicemonkey.io/tokens'),
              TextField(controller: c, obscureText: true, autocorrect: false, enableSuggestions: false, decoration: const InputDecoration(hintText: 'Your token', border: OutlineInputBorder())),
              const SizedBox(height: 12),
              FilledButton(onPressed: () => Navigator.pop(x, c.text.trim()), child: const Text('Connect')),
            ]),
          ),
        ),
      ),
    );
    if (token == null || token.isEmpty || !mounted) return;
    await _do('Asking Voice Monkey…', () async {
      final bad = await Lights.i.connectAlexa(token);
      if (bad == null) await Account.i.alexaKeep();
      return bad ?? 'Alexa connected.';
    });
  }

  Future<void> _use(Light x, bool on) async {
    await Lights.i.use(x, on);
    if (on && x.wifi) await Lights.i.tryIt(x);
  }
}
