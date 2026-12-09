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

/// The phone as the remote for what plays on a Chromecast (the owner, 2026-12-08): play and pause, ten seconds
/// back and on, the line to move along, the subtitles on or off, and stop. Closing it leaves it playing on the TV.
class CastRemote extends StatefulWidget {
  final String title, tv;
  final List<String> subs;
  const CastRemote({super.key, required this.title, required this.tv, this.subs = const []});
  @override
  State<CastRemote> createState() => _CastRemoteState();
}

class _CastRemoteState extends State<CastRemote> {
  Timer? _tick;
  double pos = 0, dur = 0;
  bool playing = true, dragging = false, gone = false;
  int track = 0;

  @override
  void initState() {
    super.initState();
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
        track = s.track;
      }
    });
  }

  @override
  void dispose() {
    _tick?.cancel();
    super.dispose();
  }

  String _t(double s) {
    final x = s.round();
    final h = x ~/ 3600, m = (x % 3600) ~/ 60, sec = x % 60;
    return h > 0 ? '$h:${'$m'.padLeft(2, '0')}:${'$sec'.padLeft(2, '0')}' : '$m:${'$sec'.padLeft(2, '0')}';
  }

  Future<void> _subsMenu() async {
    final v = await showDialog<int>(
      context: context,
      builder: (c) => SimpleDialog(
        backgroundColor: const Color(0xFF1B1C22),
        title: const Text('Subtitles on the TV'),
        children: [
          SimpleDialogOption(onPressed: () => Navigator.pop(c, 0), child: Text('Off', style: TextStyle(color: track == 0 ? Ink2.accent : Colors.white, fontSize: 16))),
          for (final (i, n) in widget.subs.indexed)
            SimpleDialogOption(onPressed: () => Navigator.pop(c, i + 1), child: Text(n, style: TextStyle(color: track == i + 1 ? Ink2.accent : Colors.white, fontSize: 16))),
        ],
      ),
    );
    if (v == null) return;
    await LumenCast.control('subs', track: v);
    _read();
  }

  @override
  Widget build(BuildContext context) {
    Widget round(IconData i, VoidCallback tap, {double size = 64}) => Material(
          color: Colors.white.withValues(alpha: 0.08),
          shape: const CircleBorder(),
          child: InkWell(customBorder: const CircleBorder(), onTap: tap, child: SizedBox(width: size, height: size, child: Icon(i, size: size * 0.5))),
        );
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
                  Flexible(child: Text(widget.tv, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Ink2.soft, fontWeight: FontWeight.w700))),
                  const Spacer(),
                  const SizedBox(width: 48),
                ]),
                const SizedBox(height: 18),
                Text(widget.title, textAlign: TextAlign.center, maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 22, fontWeight: FontWeight.w800)),
                const SizedBox(height: 6),
                Text(gone ? 'Not playing on the TV any more.' : 'Playing on the TV', style: const TextStyle(color: Ink2.soft)),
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
                    onPressed: widget.subs.isEmpty ? null : _subsMenu,
                    icon: const Icon(Icons.closed_caption_rounded),
                    label: Text(widget.subs.isEmpty ? 'No subtitles for the TV' : (track == 0 ? 'Subtitles: off' : 'Subtitles: ${widget.subs[(track - 1).clamp(0, widget.subs.length - 1)]}')),
                  ),
                  OutlinedButton.icon(
                    onPressed: () async {
                      await LumenCast.stop();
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
