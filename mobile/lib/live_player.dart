import 'dart:async';
import 'dart:ui' show ImageFilter;

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:media_kit/media_kit.dart';
import 'package:media_kit_video/media_kit_video.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'live_edit.dart';
import 'live_more.dart';
import 'livetv.dart';
import 'prefs.dart';
import 'ui.dart';

const _lime = Color(0xFFE6B450);
const _red = Color(0xFFE5262B);

/// Live TV's player, laid out as a game's full screen (owner, 2026-11-30): close at the top left; the
/// resolution, lock, sound and turn at the top right; the channel and what's on at the bottom left; pause,
/// start again, the guide and ★ at the right; the programme's line with LIVE under it.
/// Swiped up: Details and the Guide (the folder's channels on a time line). It turns with the phone.
class LivePlayerPage extends StatefulWidget {
  final Channel channel;
  final List<Channel>? copies;
  const LivePlayerPage(this.channel, {super.key, this.copies});
  @override
  State<LivePlayerPage> createState() => _LivePlayerPageState();
}

class _LivePlayerPageState extends State<LivePlayerPage> {
  late final Player player = Player(configuration: const PlayerConfiguration(bufferSize: 64 * 1024 * 1024));
  late final VideoController video = VideoController(player);
  late Channel ch = widget.channel;
  late List<Channel> copies = widget.copies == null || widget.copies!.length < 2 ? [widget.channel] : widget.copies!;
  int at = 0;
  bool hls = false, ready = false, buffering = true, shown = true, locked = false, muted = false, failed = false;
  BoxFit fit = BoxFit.contain;
  /// Network buffer, seconds kept ahead: short starts quicker, long rides out a weak connection.
  int buffer = 20;
  Timer? hide;
  final subs = <StreamSubscription>[];

  @override
  void initState() {
    super.initState();
    SystemChrome.setEnabledSystemUIMode(SystemUiMode.immersiveSticky);
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted) keepTurnThenFollow(context);
    });
    at = copies.indexOf(ch).clamp(0, copies.length - 1);
    subs.add(player.stream.buffering.listen((b) {
      if (mounted) setState(() => buffering = b);
    }));
    subs.add(player.stream.width.listen((w) {
      if ((w ?? 0) > 0 && !ready && mounted) setState(() => ready = true);
    }));
    subs.add(player.stream.playing.listen((_) {
      if (mounted) setState(() {});
    }));
    subs.add(player.stream.error.listen((_) => _failed()));
    SharedPreferences.getInstance().then((p) {
      buffer = p.getInt('live_buffer') ?? 20;
      fit = const [BoxFit.contain, BoxFit.cover, BoxFit.fill][(p.getInt('live_fit') ?? 0).clamp(0, 2)];
      _cache();
      if (mounted) setState(() {});
    });
    _open();
    _later();
  }

  void _cache() {
    final p = player.platform;
    if (p is NativePlayer) p.setProperty('cache-secs', '$buffer');
  }

  void _open() {
    final c = copies[at];
    setState(() {
      ready = false;
      buffering = true;
      failed = false;
    });
    player.open(Media(Live.i.urlOf(c, hls: hls), httpHeaders: const {'User-Agent': liveAgent}));
  }

  /// It wouldn't play: the server's other ending, then the next copy, then it says so.
  void _failed() {
    if (!mounted) return;
    if (!hls && copies[at].url.isEmpty) {
      hls = true;
      return _open();
    }
    if (at + 1 < copies.length) {
      at++;
      hls = false;
      return _open();
    }
    setState(() => failed = true);
  }

  /// Another channel from the guide: its copies, the best first.
  void _switch(List<Channel> to) {
    ch = to.first;
    copies = to;
    at = 0;
    hls = false;
    _open();
  }

  void _later() {
    hide?.cancel();
    hide = Timer(const Duration(seconds: 4), () {
      if (mounted) setState(() => shown = false);
    });
  }

  @override
  void dispose() {
    hide?.cancel();
    for (final s in subs) {
      s.cancel();
    }
    player.dispose();
    SystemChrome.setEnabledSystemUIMode(SystemUiMode.edgeToEdge);
    uprightOutsidePlayer();
    super.dispose();
  }

  String get _name => copies.length > 1 ? ch.base : ch.name;
  String _q(Channel c) => c.qual.isEmpty ? 'Standard' : c.qual;

  Widget _glass(Widget child, {bool round = false}) => ClipRRect(
        borderRadius: BorderRadius.circular(40),
        child: BackdropFilter(
          filter: ImageFilter.blur(sigmaX: 16, sigmaY: 16),
          child: Container(
            padding: EdgeInsets.symmetric(horizontal: round ? 0 : 6, vertical: round ? 0 : 2),
            decoration: BoxDecoration(color: const Color(0x66262A36), borderRadius: BorderRadius.circular(40), border: Border.all(color: Colors.white24)),
            child: child,
          ),
        ),
      );

  Widget _i(IconData i, String tip, VoidCallback tap, {Color? color}) => IconButton(
        tooltip: tip,
        icon: Icon(i, color: color ?? Colors.white),
        iconSize: 24,
        onPressed: () {
          tap();
          if (mounted) setState(() {});
          _later();
        },
      );

  Future<void> _resolution() async {
    if (copies.length < 2) return;
    hide?.cancel();
    final k = await showModalBottomSheet<int>(
      context: context,
      backgroundColor: const Color(0xF0151821),
      builder: (c) => SafeArea(
        child: ListView(shrinkWrap: true, children: [
          const ListTile(title: Text('Resolution', style: TextStyle(fontWeight: FontWeight.w800))),
          for (var j = 0; j < copies.length; j++)
            ListTile(title: Text(_q(copies[j])), trailing: j == at ? const Icon(Icons.check_rounded) : null, onTap: () => Navigator.pop(c, j)),
        ]),
      ),
    );
    if (k != null && k != at) {
      at = k;
      hls = false;
      _open();
    }
    _later();
  }

  Future<void> _guide({int tab = 1}) async {
    hide?.cancel();
    final to = await showModalBottomSheet<List<Channel>>(
      context: context,
      backgroundColor: const Color(0xFA141414),
      isScrollControlled: true,
      shape: const RoundedRectangleBorder(borderRadius: BorderRadius.vertical(top: Radius.circular(24))),
      builder: (c) => SizedBox(height: MediaQuery.sizeOf(c).height * 0.92, child: _GuideSheet(ch, tab)),
    );
    if (to != null && to.isNotEmpty) _switch(to);
    _later();
  }

  @override
  Widget build(BuildContext context) {
    final on = player.state.playing;
    final show = Epg.i.now(ch);
    final n = DateTime.now().millisecondsSinceEpoch;
    final part = show == null ? 0.0 : ((n - show.start) / (show.end - show.start)).clamp(0.0, 1.0);
    final left = show == null ? 0 : ((show.end - n) / 60000).round();
    final fav = ChannelPrefs.i.fav(ch);
    return Scaffold(
      backgroundColor: Colors.black,
      body: GestureDetector(
        behavior: HitTestBehavior.opaque,
        onTap: () {
          setState(() => shown = !shown);
          if (shown) _later();
        },
        // swiped up: the guide
        onVerticalDragEnd: (d) {
          if (!locked && (d.primaryVelocity ?? 0) < -300) _guide();
        },
        child: Stack(children: [
          Positioned.fill(child: TurnedVideo(Video(controller: video, controls: NoVideoControls, fit: fit))),
          if (!failed && (!ready || buffering))
            IgnorePointer(
              child: Center(
                child: Column(mainAxisSize: MainAxisSize.min, children: [
                  const CircularProgressIndicator(color: Colors.white),
                  const SizedBox(height: 12),
                  Text('Loading $_name${copies.length > 1 ? ' · ${_q(copies[at])}' : ''}…', style: const TextStyle(shadows: [Shadow(blurRadius: 6)])),
                ]),
              ),
            ),
          if (failed)
            Center(
              child: Column(mainAxisSize: MainAxisSize.min, children: [
                const Text('This channel won\'t play right now.', style: TextStyle(fontSize: 16)),
                const SizedBox(height: 10),
                TextButton.icon(
                    onPressed: () {
                      at = 0;
                      hls = false;
                      _open();
                    },
                    icon: const Icon(Icons.refresh_rounded),
                    label: const Text('Try again')),
              ]),
            ),
          if (shown && locked)
            Positioned(right: 16, top: 12, child: SafeArea(child: _glass(_i(Icons.lock_rounded, 'Unlock', () => setState(() => locked = false)), round: true))),
          if (shown && !locked) ...[
            const Positioned.fill(
              child: IgnorePointer(
                child: DecoratedBox(
                    decoration: BoxDecoration(
                        gradient: LinearGradient(
                            begin: Alignment.topCenter,
                            end: Alignment.bottomCenter,
                            colors: [Color(0x99000000), Color(0x00000000), Color(0x00000000), Color(0xCC000000)],
                            stops: [0, 0.25, 0.55, 1]))),
              ),
            ),
            Positioned(
              left: 16,
              right: 16,
              top: 10,
              child: SafeArea(
                bottom: false,
                child: Row(children: [
                  _glass(_i(Icons.close_rounded, 'Close', () => Navigator.pop(context)), round: true),
                  const Spacer(),
                  if (copies.length > 1)
                    _glass(TextButton(onPressed: _resolution, child: Text(_q(copies[at]), style: const TextStyle(color: Colors.white, fontWeight: FontWeight.w800, fontSize: 15)))),
                  const SizedBox(width: 8),
                  _glass(_i(Icons.lock_open_rounded, 'Lock the screen', () => setState(() => locked = true)), round: true),
                  const SizedBox(width: 8),
                  _glass(_i(muted ? Icons.volume_off_rounded : Icons.volume_up_rounded, muted ? 'Sound on' : 'Sound off', () {
                    muted = !muted;
                    player.setVolume(muted ? 0 : 100);
                  }), round: true),
                  const SizedBox(width: 8),
                  _glass(_i(Icons.screen_rotation_rounded, 'Turn the screen', () => turnScreen(context)), round: true),
                ]),
              ),
            ),
            Positioned(
              left: 24,
              right: 24,
              bottom: 6,
              child: SafeArea(
                top: false,
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisSize: MainAxisSize.min, children: [
                  Row(crossAxisAlignment: CrossAxisAlignment.end, children: [
                    Expanded(
                      child: Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisSize: MainAxisSize.min, children: [
                        Text(_name.toUpperCase(), maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Colors.white70, fontSize: 13, letterSpacing: 0.6)),
                        Text(show?.title ?? _name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 26, fontWeight: FontWeight.w800)),
                        Text(folderLabel(ch.group), maxLines: 1, style: const TextStyle(color: Colors.white60, fontSize: 13)),
                      ]),
                    ),
                    _glass(_i(on ? Icons.pause_rounded : Icons.play_arrow_rounded, on ? 'Pause' : 'Play', player.playOrPause), round: true),
                    const SizedBox(width: 10),
                    _glass(Row(mainAxisSize: MainAxisSize.min, children: [
                      _i(Icons.refresh_rounded, 'Start the channel again', _open),
                      _i(Icons.view_timeline_rounded, 'Guide', () => _guide()),
                      _i(Icons.emoji_events_rounded, 'Add to a sport or competition', () => channelMenu(context, ch)),
                      _i(fav ? Icons.star_rounded : Icons.star_border_rounded, fav ? 'Take off Favorites' : 'Add to Favorites', () => ChannelPrefs.i.setFav(ch, !fav),
                          color: fav ? _lime : null),
                    ])),
                  ]),
                  const SizedBox(height: 12),
                  ClipRRect(borderRadius: BorderRadius.circular(3), child: LinearProgressIndicator(value: part, minHeight: 4, color: _red, backgroundColor: Colors.white24)),
                  const SizedBox(height: 8),
                  Row(children: [
                    if (show != null) Text(timeOf(show.start), style: const TextStyle(fontSize: 13)),
                    const SizedBox(width: 10),
                    Container(
                      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 3),
                      decoration: BoxDecoration(color: _red, borderRadius: BorderRadius.circular(20)),
                      child: const Text('● LIVE', style: TextStyle(fontSize: 12, fontWeight: FontWeight.w800)),
                    ),
                    const Spacer(),
                    const Text('⌃  Swipe up for the guide  ⌃', style: TextStyle(color: Colors.white60, fontSize: 12)),
                    const Spacer(),
                    if (left > 0) Text('$left min left', style: const TextStyle(color: Colors.white60, fontSize: 13)),
                    if (show != null) ...[const SizedBox(width: 10), Text(timeOf(show.end), style: const TextStyle(fontSize: 13))],
                  ]),
                ]),
              ),
            ),
          ],
        ]),
      ),
    );
  }

}

/// Swiped up: Details of what's on, and the Guide — the folder's channels down the side, their programmes
/// along the hours, now marked. Dragged sideways it moves through the hours; a channel tapped plays.
class _GuideSheet extends StatefulWidget {
  final Channel ch;
  final int tab;
  const _GuideSheet(this.ch, this.tab);
  @override
  State<_GuideSheet> createState() => _GuideSheetState();
}

class _GuideSheetState extends State<_GuideSheet> {
  late int tab = widget.tab;
  static const px = 6.0; // a minute's width
  static const logoW = 104.0, rowH = 58.0, gap = 6.0;
  static const hours = 12;
  static const copper = Color(0xFF6E3B2A), ember = Color(0xFF34201A), slate = Color(0xFF2A2A2C), cell = Color(0xFF1D1816);
  double dx = 0;

  /// The half hour before the last one gone: where the line starts.
  late final int from = _start();
  static int _start() {
    final n = DateTime.now();
    return DateTime(n.year, n.month, n.day, n.hour, n.minute < 30 ? 0 : 30).millisecondsSinceEpoch - 30 * 60000;
  }

  late final List<List<Channel>> rows = copiesOf(Live.i.all.where((c) => c.group == widget.ch.group).toList());

  double _x(int ms) => (ms - from) / 60000 * px;

  @override
  void initState() {
    super.initState();
    // a little of what's gone shows, now near the left
    dx = (_x(DateTime.now().millisecondsSinceEpoch) - 120).clamp(0.0, double.infinity);
  }

  @override
  Widget build(BuildContext context) => Column(children: [
        Center(child: Container(margin: const EdgeInsets.only(top: 10), width: 44, height: 5, decoration: BoxDecoration(color: Colors.white30, borderRadius: BorderRadius.circular(3)))),
        Padding(
          padding: const EdgeInsets.symmetric(vertical: 12),
          child: Row(mainAxisAlignment: MainAxisAlignment.center, children: [
            for (final t in const ['Details', 'Guide'].asMap().entries)
              GestureDetector(
                onTap: () => setState(() => tab = t.key),
                child: Container(
                  margin: const EdgeInsets.symmetric(horizontal: 6),
                  padding: const EdgeInsets.symmetric(horizontal: 22, vertical: 10),
                  decoration: BoxDecoration(color: tab == t.key ? Colors.white : Colors.transparent, borderRadius: BorderRadius.circular(24)),
                  child: Text(t.value, style: TextStyle(fontSize: 17, fontWeight: FontWeight.w700, color: tab == t.key ? Colors.black : Colors.white70)),
                ),
              ),
          ]),
        ),
        const Padding(padding: EdgeInsets.symmetric(horizontal: 16), child: Divider(height: 1, color: Colors.white12)),
        Expanded(child: tab == 0 ? _details() : _grid()),
      ]);

  Widget _details() => ListenableBuilder(
        listenable: Listenable.merge([Epg.i, Guides.i]),
        builder: (context, _) {
          final c = widget.ch;
          final n = DateTime.now().millisecondsSinceEpoch;
          final list = Epg.i.shows(c).where((s) => s.end > n).toList()..sort((a, b) => a.start - b.start);
          return ListView(padding: const EdgeInsets.all(24), children: [
            Row(children: [
              if (c.logo.isNotEmpty)
                Container(
                  width: 90,
                  height: 56,
                  margin: const EdgeInsets.only(right: 14),
                  padding: const EdgeInsets.all(6),
                  decoration: BoxDecoration(color: cell, borderRadius: BorderRadius.circular(12)),
                  child: Image.network(c.logo, fit: BoxFit.contain, errorBuilder: (_, __, ___) => const SizedBox()),
                ),
              Expanded(
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Text(c.base, style: const TextStyle(fontSize: 22, fontWeight: FontWeight.w800)),
                  Text(folderLabel(c.group), style: const TextStyle(color: Ink2.soft)),
                ]),
              ),
            ]),
            const SizedBox(height: 18),
            if (list.isEmpty) const Text('This channel has no programme information.', style: TextStyle(color: Ink2.faint)),
            for (final s in list.take(8))
              Container(
                margin: const EdgeInsets.only(bottom: 8),
                padding: const EdgeInsets.all(14),
                decoration: BoxDecoration(color: s.on ? copper : slate, borderRadius: BorderRadius.circular(14)),
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Text('${s.on ? 'NOW · ' : ''}${timeOf(s.start)} – ${timeOf(s.end)}', style: const TextStyle(color: Colors.white70, fontSize: 12)),
                  const SizedBox(height: 2),
                  Text(s.title, style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w800)),
                ]),
              ),
          ]);
        },
      );

  Widget _grid() {
    final n = DateTime.now().millisecondsSinceEpoch;
    final width = hours * 60 * px;
    return LayoutBuilder(builder: (context, box) {
      final view = box.maxWidth - logoW - 32 - gap;
      final maxDx = (width - view).clamp(0.0, double.infinity);
      if (dx > maxDx) dx = maxDx;
      return GestureDetector(
        // sideways moves through the hours; up and down scrolls the channels
        onHorizontalDragUpdate: (d) => setState(() => dx = (dx - d.delta.dx).clamp(0.0, maxDx)),
        child: Column(children: [
          // the hours: the whole ones bright, the halves grey; ▼ is now
          SizedBox(
            height: 52,
            child: Row(children: [
              const SizedBox(
                width: logoW + 16 + gap,
                child: Padding(
                  padding: EdgeInsets.only(left: 20),
                  child: Row(children: [
                    Text('Today', style: TextStyle(fontWeight: FontWeight.w800, fontSize: 17)),
                    SizedBox(width: 6),
                    Icon(Icons.check_circle_rounded, size: 18, color: Colors.white38),
                  ]),
                ),
              ),
              Expanded(
                child: ClipRect(
                  child: Stack(clipBehavior: Clip.hardEdge, children: [
                    for (var m = 0; m <= hours * 60; m += 30) ...[
                      Positioned(
                        left: m * px - dx,
                        top: 10,
                        child: Text(timeOf(from + m * 60000),
                            style: TextStyle(color: m % 60 == 0 ? Colors.white : Colors.white54, fontWeight: m % 60 == 0 ? FontWeight.w800 : FontWeight.w500, fontSize: 14)),
                      ),
                      Positioned(left: m * px - dx, bottom: 0, child: Container(width: 1, height: 10, color: Colors.white24)),
                    ],
                    Positioned(left: _x(n) - dx - 8, bottom: -2, child: const Icon(Icons.arrow_drop_down_rounded, size: 18, color: Colors.white)),
                  ]),
                ),
              ),
            ]),
          ),
          Expanded(
            child: ListenableBuilder(
              listenable: Listenable.merge([Epg.i, Guides.i]),
              builder: (context, _) => ListView.builder(
                padding: const EdgeInsets.fromLTRB(16, 6, 16, 30),
                itemCount: rows.length,
                itemBuilder: (context, k) {
                  final g = rows[k];
                  final c = g.first;
                  final mine = g.contains(widget.ch);
                  final shows = Epg.i.shows(c).where((s) => s.end > from && s.start < from + hours * 3600000).toList();
                  final live = shows.any((s) => s.on);
                  return GestureDetector(
                    onTap: () => Navigator.pop(context, g),
                    child: Container(
                      height: rowH,
                      margin: const EdgeInsets.only(bottom: 6),
                      child: Row(children: [
                        Container(
                          width: logoW,
                          decoration: BoxDecoration(
                            color: live ? const Color(0xFF241815) : cell,
                            borderRadius: BorderRadius.circular(16),
                            border: Border.all(color: mine ? Ink2.accent : Colors.white10, width: mine ? 2 : 1),
                          ),
                          padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
                          child: c.logo.isEmpty
                              ? Center(child: Text(c.base, maxLines: 2, textAlign: TextAlign.center, style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w800)))
                              : Image.network(c.logo,
                                  fit: BoxFit.contain,
                                  errorBuilder: (_, __, ___) => Center(child: Text(c.base, maxLines: 2, textAlign: TextAlign.center, style: const TextStyle(fontSize: 13)))),
                        ),
                        const SizedBox(width: gap),
                        Expanded(
                          child: ClipRect(
                            child: Stack(children: [
                              if (shows.isEmpty)
                                Positioned.fill(
                                  child: Container(
                                    decoration: BoxDecoration(color: slate, borderRadius: BorderRadius.circular(16)),
                                    padding: const EdgeInsets.symmetric(horizontal: 16),
                                    alignment: Alignment.centerLeft,
                                    child: Column(mainAxisAlignment: MainAxisAlignment.center, crossAxisAlignment: CrossAxisAlignment.start, children: [
                                      Text(c.base.toUpperCase(), maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Colors.white54, fontSize: 12)),
                                      const Text('No programme information', style: TextStyle(fontWeight: FontWeight.w700, color: Colors.white70)),
                                    ]),
                                  ),
                                ),
                              for (final s in shows) _block(c, s, n, width),
                            ]),
                          ),
                        ),
                      ]),
                    ),
                  );
                },
              ),
            ),
          ),
        ]),
      );
    });
  }

  /// One programme: grey; the one on now copper up to now, darker after.
  Widget _block(Channel c, Show s, int n, double width) {
    final l = _x(s.start).clamp(0.0, width), r = _x(s.end).clamp(0.0, width);
    final w = (r - l - 6).clamp(10.0, width);
    final done = s.on ? (_x(n) - l).clamp(0.0, w) : 0.0;
    return Positioned(
      left: l - dx,
      width: w,
      top: 0,
      bottom: 0,
      child: ClipRRect(
        borderRadius: BorderRadius.circular(12),
        child: Stack(children: [
          Positioned.fill(child: Container(color: s.on ? ember : slate)),
          if (s.on) Positioned(left: 0, top: 0, bottom: 0, width: done, child: Container(color: copper)),
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: 12),
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisAlignment: MainAxisAlignment.center, children: [
              Text(s.on ? '${c.base.toUpperCase()} · ${timeOf(s.start)}' : timeOf(s.start),
                  maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Colors.white60, fontSize: 11, fontWeight: FontWeight.w600)),
              Text(s.title, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 15)),
            ]),
          ),
        ]),
      ),
    );
  }
}
