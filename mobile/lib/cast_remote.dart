import 'dart:async';
import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;
import 'package:lumen_cast/lumen_cast.dart';

import 'ui.dart';

/// A subtitle file as WebVTT inside a data: link, for a Chromecast (which reads WebVTT, not SRT, and can't reach
/// the phone): null when it can't be read or is too large to send (the owner, 2026-12-08: subtitles on the TV).
Future<String?> vttData(String url, {int room = 60000}) async {
  try {
    final r = await http.get(Uri.parse(url)).timeout(const Duration(seconds: 8));
    if (r.statusCode != 200) return null;
    var t = utf8.decode(r.bodyBytes, allowMalformed: true).replaceAll('\r', '');
    if (!t.trimLeft().startsWith('WEBVTT')) {
      // SRT: its times with a dot, under WebVTT's own first line
      t = 'WEBVTT\n\n${t.replaceAllMapped(RegExp(r'(\d\d:\d\d:\d\d),(\d\d\d)'), (m) => '${m[1]}.${m[2]}')}';
    }
    final d = 'data:text/vtt;base64,${base64Encode(utf8.encode(t))}';
    return d.length <= room ? d : null;
  } catch (_) {
    return null;
  }
}

/// One of the add-ons' subtitles the TV can be given.
typedef CastSub = ({String url, String label});

/// What a Chromecast plays now, kept while it plays so its remote can be opened again from anywhere in the app
/// (the owner, 2026-12-08: closed, the remote was lost).
class CastNow extends ChangeNotifier {
  static final i = CastNow();
  ({String device, String tv, String title, String url, String type, bool live, List<CastSub> subs})? now;

  /// The subtitles on: their place in [now]'s list, -1 none.
  int sub = -1;
  bool showing = false;
  Timer? _watch;
  int _missed = 0;

  void start(({String device, String tv, String title, String url, String type, bool live, List<CastSub> subs}) n, int on) {
    now = n;
    sub = on;
    _missed = 0;
    _watch?.cancel();
    // gone from the TV (stopped there, or the TV off): the pill goes too
    _watch = Timer.periodic(const Duration(seconds: 6), (_) async {
      final s = await LumenCast.status();
      if (s == null || s.idle) {
        if (++_missed >= 3) end();
      } else {
        _missed = 0;
      }
    });
    notifyListeners();
  }

  void refresh() => notifyListeners();

  void end() {
    _watch?.cancel();
    now = null;
    sub = -1;
    notifyListeners();
  }

  void open() {
    final nav = lumenNav.currentState;
    if (nav == null || now == null || showing) return;
    nav.push(MaterialPageRoute(builder: (_) => const CastRemote()));
  }
}

/// The pill that brings the Chromecast's remote back, over every page while something plays on it.
class CastPill extends StatelessWidget {
  const CastPill({super.key});
  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: CastNow.i,
        builder: (context, _) {
          final n = CastNow.i.now;
          if (n == null || CastNow.i.showing) return const SizedBox.shrink();
          return Align(
            alignment: Alignment.bottomLeft,
            child: Padding(
              padding: EdgeInsets.only(left: 16, bottom: MediaQuery.paddingOf(context).bottom + 96),
              child: Material(
                color: const Color(0xFF1F2230),
                elevation: 8,
                shape: const StadiumBorder(side: BorderSide(color: Ink2.accent)),
                child: InkWell(
                  customBorder: const StadiumBorder(),
                  onTap: CastNow.i.open,
                  child: Padding(
                    padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
                    child: Row(mainAxisSize: MainAxisSize.min, children: [
                      const Icon(Icons.cast_connected_rounded, size: 18, color: Ink2.accent),
                      const SizedBox(width: 8),
                      ConstrainedBox(
                        constraints: const BoxConstraints(maxWidth: 200),
                        child: Text(n.tv, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w800, color: Colors.white)),
                      ),
                    ]),
                  ),
                ),
              ),
            ),
          );
        },
      );
}

/// The phone as the remote for what plays on a Chromecast (the owner, 2026-12-08): play and pause, ten seconds
/// back and on, the line to move along, the subtitles (any of the add-ons', as on the phone) or none, and stop.
/// Closing it leaves it playing on the TV; the pill brings it back.
class CastRemote extends StatefulWidget {
  const CastRemote({super.key});
  @override
  State<CastRemote> createState() => _CastRemoteState();
}

class _CastRemoteState extends State<CastRemote> {
  Timer? _tick;
  double pos = 0, dur = 0;
  bool playing = true, dragging = false, gone = false, changing = false;

  @override
  void initState() {
    super.initState();
    CastNow.i.showing = true;
    _read();
    _tick = Timer.periodic(const Duration(seconds: 1), (_) => _read());
  }

  Future<void> _read() async {
    final s = await LumenCast.status();
    if (!mounted) return;
    setState(() {
      gone = s == null;
      if (s != null) {
        if (!dragging) pos = s.pos;
        dur = s.dur;
        playing = s.playing;
      }
    });
  }

  @override
  void dispose() {
    _tick?.cancel();
    CastNow.i.showing = false;
    // the pill shown again
    WidgetsBinding.instance.addPostFrameCallback((_) => CastNow.i.refresh());
    super.dispose();
  }

  String _t(double s) {
    final x = s.round();
    final h = x ~/ 3600, m = (x % 3600) ~/ 60, sec = x % 60;
    return h > 0 ? '$h:${'$m'.padLeft(2, '0')}:${'$sec'.padLeft(2, '0')}' : '$m:${'$sec'.padLeft(2, '0')}';
  }

  /// Any of the add-ons' subtitles: the TV given that one, where it is; or none.
  Future<void> _subsMenu() async {
    final n = CastNow.i.now;
    if (n == null) return;
    final v = await showDialog<int>(
      context: context,
      builder: (c) => SimpleDialog(
        backgroundColor: const Color(0xFF1B1C22),
        title: const Text('Subtitles on the TV'),
        children: [
          SimpleDialogOption(
              onPressed: () => Navigator.pop(c, -1), child: Text('Off', style: TextStyle(color: CastNow.i.sub < 0 ? Ink2.accent : Colors.white, fontSize: 16))),
          for (final (i, x) in n.subs.indexed)
            SimpleDialogOption(
                onPressed: () => Navigator.pop(c, i), child: Text(x.label, style: TextStyle(color: CastNow.i.sub == i ? Ink2.accent : Colors.white, fontSize: 16))),
        ],
      ),
    );
    if (v == null || v == CastNow.i.sub) return;
    if (v < 0) {
      await LumenCast.control('subs', track: 0);
      setState(() => CastNow.i.sub = -1);
      return;
    }
    setState(() => changing = true);
    final vtt = await vttData(n.subs[v].url);
    if (!mounted) return;
    if (vtt == null) {
      setState(() => changing = false);
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('These subtitles are too large to send to the TV. Try another.')));
      return;
    }
    // the TV given it with the video again, where it was
    final ok = await LumenCast.play(n.device, n.url,
        title: n.title, live: n.live, type: n.type, start: n.live ? 0 : pos, subs: [{'vtt': vtt, 'lang': '', 'name': n.subs[v].label}], subOn: 0);
    if (!mounted) return;
    setState(() {
      changing = false;
      if (ok) CastNow.i.sub = v;
    });
  }

  @override
  Widget build(BuildContext context) {
    final n = CastNow.i.now;
    Widget round(IconData i, VoidCallback tap, {double size = 64}) => Material(
          color: Colors.white.withValues(alpha: 0.08),
          shape: const CircleBorder(),
          child: InkWell(customBorder: const CircleBorder(), onTap: tap, child: SizedBox(width: size, height: size, child: Icon(i, size: size * 0.5))),
        );
    final subs = n?.subs ?? const <CastSub>[];
    final on = CastNow.i.sub;
    return Scaffold(
      backgroundColor: const Color(0xFF0E0F13),
      body: SafeArea(
        child: Center(
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 560),
            child: SingleChildScrollView(
              padding: const EdgeInsets.all(24),
              child: Column(mainAxisSize: MainAxisSize.min, children: [
                Row(children: [
                  IconButton(onPressed: () => Navigator.pop(context), icon: const Icon(Icons.keyboard_arrow_down_rounded, size: 30)),
                  const Spacer(),
                  const Icon(Icons.cast_connected_rounded, color: Ink2.accent, size: 20),
                  const SizedBox(width: 8),
                  Flexible(child: Text(n?.tv ?? '', maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Ink2.soft, fontWeight: FontWeight.w700))),
                  const Spacer(),
                  const SizedBox(width: 48),
                ]),
                const SizedBox(height: 18),
                Text(n?.title ?? '', textAlign: TextAlign.center, maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 22, fontWeight: FontWeight.w800)),
                const SizedBox(height: 6),
                Text(changing ? 'Changing the subtitles…' : (gone ? 'Not playing on the TV any more.' : 'Playing on the TV'), style: const TextStyle(color: Ink2.soft)),
                const SizedBox(height: 22),
                Slider(
                  value: dur > 0 ? pos.clamp(0, dur) : 0,
                  max: dur > 0 ? dur : 1,
                  activeColor: Ink2.accent,
                  onChangeStart: (_) => dragging = true,
                  onChanged: dur > 0 ? (v) => setState(() => pos = v) : null,
                  onChangeEnd: (v) {
                    dragging = false;
                    LumenCast.control('seek', to: v);
                  },
                ),
                Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 22),
                  child: Row(children: [
                    Text(_t(pos), style: const TextStyle(color: Ink2.soft)),
                    const Spacer(),
                    Text(dur > 0 ? _t(dur) : '', style: const TextStyle(color: Ink2.soft)),
                  ]),
                ),
                const SizedBox(height: 18),
                Row(mainAxisAlignment: MainAxisAlignment.center, children: [
                  round(Icons.replay_10_rounded, () => LumenCast.control('seek', to: (pos - 10).clamp(0, dur > 0 ? dur : pos))),
                  const SizedBox(width: 22),
                  round(playing ? Icons.pause_rounded : Icons.play_arrow_rounded, () {
                    LumenCast.control(playing ? 'pause' : 'play');
                    setState(() => playing = !playing);
                  }, size: 84),
                  const SizedBox(width: 22),
                  round(Icons.forward_10_rounded, () => LumenCast.control('seek', to: dur > 0 ? (pos + 10).clamp(0, dur) : pos + 10)),
                ]),
                const SizedBox(height: 26),
                Wrap(alignment: WrapAlignment.center, spacing: 12, runSpacing: 10, children: [
                  OutlinedButton.icon(
                    onPressed: subs.isEmpty || changing ? null : _subsMenu,
                    icon: const Icon(Icons.closed_caption_rounded),
                    label: Text(subs.isEmpty ? 'No subtitles for the TV' : (on < 0 || on >= subs.length ? 'Subtitles: off' : 'Subtitles: ${subs[on].label}')),
                  ),
                  OutlinedButton.icon(
                    onPressed: () async {
                      await LumenCast.stop();
                      CastNow.i.end();
                      if (mounted) Navigator.pop(context);
                    },
                    icon: const Icon(Icons.stop_rounded),
                    label: const Text('Stop on the TV'),
                  ),
                ]),
              ]),
            ),
          ),
        ),
      ),
    );
  }
}
