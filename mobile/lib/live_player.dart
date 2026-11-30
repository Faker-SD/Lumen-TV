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

const _lime = Color(0xFFD4FF3A);
const _red = Color(0xFFE5262B);

/// Live TV's player, laid out as a game's full screen (owner, 2026-11-30): close at the top left; the
/// resolution, lock, sound and turn at the top right; the channel and what's on at the bottom left; pause,
/// start again, the guide, the settings and ★ at the right; the programme's line with LIVE under it.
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
  bool hls = false, ready = false, buffering = true, shown = true, locked = false, muted = false, failed = false, settings = false;
  BoxFit fit = BoxFit.contain;
  /// Network buffer, seconds kept ahead: short starts quicker, long rides out a weak connection.
  int buffer = 20;
  String page = '';
  Timer? hide;
  final subs = <StreamSubscription>[];

  @override
  void initState() {
    super.initState();
    SystemChrome.setEnabledSystemUIMode(SystemUiMode.immersiveSticky);
    SystemChrome.setPreferredOrientations(DeviceOrientation.values);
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
      if (mounted && !settings) setState(() => shown = false);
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
      backgroundColor: const Color(0xF2121418),
      isScrollControlled: true,
      shape: const RoundedRectangleBorder(borderRadius: BorderRadius.vertical(top: Radius.circular(24))),
      builder: (c) => SizedBox(height: MediaQuery.sizeOf(c).height * 0.62, child: _GuideSheet(ch, tab)),
    );
    if (to != null && to.isNotEmpty) _switch(to);
    _later();
  }

  Future<void> _setFit(int k) async {
    setState(() => fit = const [BoxFit.contain, BoxFit.cover, BoxFit.fill][k]);
    (await SharedPreferences.getInstance()).setInt('live_fit', k);
  }

  Future<void> _setBuffer(int s) async {
    setState(() => buffer = s);
    _cache();
    (await SharedPreferences.getInstance()).setInt('live_buffer', s);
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
          if (settings) return setState(() => settings = false);
          setState(() => shown = !shown);
          if (shown) _later();
        },
        // swiped up: the guide
        onVerticalDragEnd: (d) {
          if (!locked && (d.primaryVelocity ?? 0) < -300) _guide();
        },
        child: Stack(children: [
          Positioned.fill(child: Video(controller: video, controls: NoVideoControls, fit: fit)),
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
                      _i(Icons.settings_rounded, 'Settings', () => setState(() {
                            settings = true;
                            page = '';
                          })),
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
          if (settings) _settings(),
        ]),
      ),
    );
  }

  /// The settings, a glass panel at the right: aspect ratio, network buffer, start again.
  Widget _settings() {
    Widget row(IconData i, String t, {String? sub, VoidCallback? tap, bool more = false, bool on = false}) => InkWell(
          onTap: tap,
          child: Padding(
            padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 14),
            child: Row(children: [
              Icon(i, color: Colors.white),
              const SizedBox(width: 16),
              Expanded(
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Text(t, style: const TextStyle(fontSize: 17)),
                  if (sub != null) Text(sub, style: const TextStyle(color: Colors.white54, fontSize: 13)),
                ]),
              ),
              if (more) const Icon(Icons.chevron_right_rounded, color: Colors.white70),
              if (on) const Icon(Icons.check_rounded, color: _lime),
            ]),
          ),
        );
    const fits = ['Fit (whole picture)', 'Fill (cut the edges)', 'Stretch'];
    final fk = fit == BoxFit.cover ? 1 : fit == BoxFit.fill ? 2 : 0;
    const buffers = {5: 'Short (starts quicker)', 20: 'Normal', 60: 'Long (for a weak connection)'};
    final rows = page == 'fit'
        ? [
            row(Icons.arrow_back_rounded, 'Aspect ratio', tap: () => setState(() => page = '')),
            for (var k = 0; k < 3; k++) row(Icons.aspect_ratio_rounded, fits[k], on: k == fk, tap: () => _setFit(k)),
          ]
        : page == 'buffer'
            ? [
                row(Icons.arrow_back_rounded, 'Network buffer', tap: () => setState(() => page = '')),
                for (final e in buffers.entries) row(Icons.wifi_rounded, e.value, sub: '${e.key} seconds ahead', on: e.key == buffer, tap: () => _setBuffer(e.key)),
              ]
            : [
                row(Icons.aspect_ratio_rounded, 'Aspect ratio', sub: fits[fk], more: true, tap: () => setState(() => page = 'fit')),
                row(Icons.wifi_rounded, 'Network buffer', sub: buffers[buffer] ?? '$buffer s', more: true, tap: () => setState(() => page = 'buffer')),
                if (copies.length > 1) row(Icons.hd_rounded, 'Resolution', sub: _q(copies[at]), more: true, tap: _resolution),
                row(Icons.refresh_rounded, 'Start the channel again', tap: () {
                  _open();
                  setState(() => settings = false);
                }),
                row(Icons.info_outline_rounded, 'About this channel', sub: _name, more: true, tap: () {
                  setState(() => settings = false);
                  _guide(tab: 0);
                }),
              ];
    return Positioned(
      right: 16,
      top: 12,
      bottom: 12,
      child: SafeArea(
        child: GestureDetector(
          onTap: () {},
          child: ClipRRect(
            borderRadius: BorderRadius.circular(28),
            child: BackdropFilter(
              filter: ImageFilter.blur(sigmaX: 24, sigmaY: 24),
              child: Container(
                width: 340,
                decoration: BoxDecoration(color: const Color(0x99343A2E), borderRadius: BorderRadius.circular(28), border: Border.all(color: Colors.white24)),
                child: ListView(padding: const EdgeInsets.symmetric(vertical: 10), children: rows),
              ),
            ),
          ),
        ),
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
  static const px = 5.0; // a minute's width
  static const logoW = 120.0, rowH = 64.0;
  double dx = 0;
  /// The half hour before the last one gone: where the line starts.
  late final int from = _start();
  static int _start() {
    final n = DateTime.now();
    return DateTime(n.year, n.month, n.day, n.hour, n.minute < 30 ? 0 : 30).millisecondsSinceEpoch - 30 * 60000;
  }
  static const hours = 12;

  late final List<List<Channel>> rows = copiesOf(Live.i.all.where((c) => c.group == widget.ch.group).toList());

  double _x(int ms) => (ms - from) / 60000 * px;

  @override
  Widget build(BuildContext context) => Column(children: [
        Center(child: Container(margin: const EdgeInsets.only(top: 10), width: 40, height: 4, decoration: BoxDecoration(color: Colors.white24, borderRadius: BorderRadius.circular(2)))),
        Padding(
          padding: const EdgeInsets.symmetric(vertical: 10),
          child: Row(mainAxisAlignment: MainAxisAlignment.center, children: [
            for (final t in const ['Details', 'Guide'].asMap().entries)
              Padding(
                padding: const EdgeInsets.symmetric(horizontal: 4),
                child: ChoiceChip(label: Text(t.value), selected: tab == t.key, onSelected: (_) => setState(() => tab = t.key)),
              ),
          ]),
        ),
        const Divider(height: 1, color: Colors.white12),
        Expanded(child: tab == 0 ? _details() : _grid()),
      ]);

  Widget _details() => ListenableBuilder(
        listenable: Listenable.merge([Epg.i, Guides.i]),
        builder: (context, _) {
          final c = widget.ch;
          final n = DateTime.now().millisecondsSinceEpoch;
          final list = Epg.i.shows(c).where((s) => s.end > n).toList()..sort((a, b) => a.start - b.start);
          return ListView(padding: const EdgeInsets.all(20), children: [
            Text(c.base, style: const TextStyle(fontSize: 22, fontWeight: FontWeight.w800)),
            Text(folderLabel(c.group), style: const TextStyle(color: Ink2.soft)),
            const SizedBox(height: 16),
            if (list.isEmpty) const Text('This channel has no programme information.', style: TextStyle(color: Ink2.faint)),
            for (final s in list.take(6))
              ListTile(
                contentPadding: EdgeInsets.zero,
                leading: s.on ? const Icon(Icons.circle, size: 10, color: _red) : const SizedBox(width: 10),
                title: Text(s.title, style: TextStyle(fontWeight: s.on ? FontWeight.w800 : FontWeight.w500)),
                subtitle: Text('${timeOf(s.start)} – ${timeOf(s.end)}', style: const TextStyle(color: Ink2.faint)),
              ),
          ]);
        },
      );

  Widget _grid() {
    final n = DateTime.now().millisecondsSinceEpoch;
    final width = hours * 60 * px;
    return LayoutBuilder(builder: (context, box) {
      final view = box.maxWidth - logoW - 24;
      final maxDx = (width - view).clamp(0.0, double.infinity);
      return GestureDetector(
        onHorizontalDragUpdate: (d) => setState(() => dx = (dx - d.delta.dx).clamp(0.0, maxDx)),
        child: Column(children: [
          // the hours
          SizedBox(
            height: 34,
            child: Row(children: [
              const SizedBox(width: logoW + 12, child: Padding(padding: EdgeInsets.only(left: 16), child: Text('Today', style: TextStyle(fontWeight: FontWeight.w800)))),
              Expanded(
                child: ClipRect(
                  child: Stack(clipBehavior: Clip.hardEdge, children: [
                    for (var m = 0; m <= hours * 60; m += 30)
                      Positioned(
                        left: m * px - dx,
                        top: 8,
                        child: Text(timeOf(from + m * 60000), style: TextStyle(color: m % 60 == 0 ? Colors.white : Colors.white54, fontWeight: FontWeight.w700, fontSize: 13)),
                      ),
                    Positioned(left: _x(n) - dx - 5, bottom: 0, child: const Icon(Icons.arrow_drop_down_rounded, size: 16)),
                  ]),
                ),
              ),
            ]),
          ),
          Expanded(
            child: ListenableBuilder(
              listenable: Listenable.merge([Epg.i, Guides.i]),
              builder: (context, _) => ListView.builder(
                padding: const EdgeInsets.fromLTRB(12, 4, 12, 24),
                itemCount: rows.length,
                itemBuilder: (context, k) {
                  final g = rows[k];
                  final c = g.first;
                  final mine = g.contains(widget.ch);
                  final shows = Epg.i.shows(c).where((s) => s.end > from && s.start < from + hours * 3600000).toList();
                  return GestureDetector(
                    onTap: () => Navigator.pop(context, g),
                    child: Container(
                      height: rowH,
                      margin: const EdgeInsets.only(bottom: 6),
                      child: Row(children: [
                        Container(
                          width: logoW,
                          decoration: BoxDecoration(
                              color: const Color(0xFF1E1A18), borderRadius: BorderRadius.circular(12), border: mine ? Border.all(color: _lime, width: 1.5) : null),
                          padding: const EdgeInsets.all(8),
                          child: c.logo.isEmpty
                              ? Center(child: Text(c.base, maxLines: 2, textAlign: TextAlign.center, style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w700)))
                              : Image.network(c.logo, fit: BoxFit.contain, errorBuilder: (_, __, ___) => Center(child: Text(c.base, maxLines: 2, style: const TextStyle(fontSize: 12)))),
                        ),
                        const SizedBox(width: 6),
                        Expanded(
                          child: ClipRRect(
                            borderRadius: BorderRadius.circular(12),
                            child: Stack(children: [
                              if (shows.isEmpty)
                                Positioned.fill(
                                  child: Container(
                                    color: const Color(0xFF26282C),
                                    padding: const EdgeInsets.symmetric(horizontal: 14),
                                    alignment: Alignment.centerLeft,
                                    child: Text(c.base, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w700)),
                                  ),
                                ),
                              for (final s in shows)
                                Positioned(
                                  left: _x(s.start).clamp(0.0, width) - dx,
                                  width: (_x(s.end).clamp(0.0, width) - _x(s.start).clamp(0.0, width) - 4).clamp(8.0, width),
                                  top: 0,
                                  bottom: 0,
                                  child: Container(
                                    decoration: BoxDecoration(color: s.on ? const Color(0xFF6E3A2A) : const Color(0xFF26282C), borderRadius: BorderRadius.circular(12)),
                                    padding: const EdgeInsets.symmetric(horizontal: 12),
                                    child: Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisAlignment: MainAxisAlignment.center, children: [
                                      Text(s.on ? '${c.base.toUpperCase()} · ${timeOf(s.start)}' : timeOf(s.start),
                                          maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Colors.white60, fontSize: 11)),
                                      Text(s.title, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 15)),
                                    ]),
                                  ),
                                ),
                              // now
                              Positioned(left: _x(n) - dx, top: 0, bottom: 0, child: Container(width: 2, color: Colors.white70)),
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
}
