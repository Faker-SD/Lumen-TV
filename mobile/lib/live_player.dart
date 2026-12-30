import 'dart:async';
import 'dart:io';
import 'dart:ui' show ImageFilter;

import 'mini_player.dart';
import 'multi.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:media_kit/media_kit.dart';
import 'package:media_kit_video/media_kit_video.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'live_edit.dart';
import 'live_more.dart';
import 'livetv.dart';
import 'play_log.dart';
import 'problems.dart' show didntWork;
import 'prefs.dart';
import 'tv_send.dart';
import 'ui.dart';
import 'net_image.dart';

Color get _lime => Ink2.accent;
const _red = Color(0xFFE5262B);

/// Live TV's player, laid out as a game's full screen (owner, 2026-11-30): close at the top left; the
/// resolution, lock, sound and turn at the top right; the channel and what's on at the bottom left; pause,
/// start again, the guide and ★ at the right; the programme's line with LIVE under it.
/// Swiped up: Details and the Guide (the folder's channels on a time line). It turns with the phone.
class LivePlayerPage extends StatefulWidget {
  final Channel channel;
  final List<Channel>? copies;
  /// The channels being looked at when it opened (a country and a topic): the guide's list.
  final List<List<Channel>>? around;
  const LivePlayerPage(this.channel, {super.key, this.copies, this.around});
  @override
  State<LivePlayerPage> createState() => _LivePlayerPageState();
}

class _LivePlayerPageState extends State<LivePlayerPage> {
  /// Left with the back key: on in the small window when it closes.
  final bool _toMini = false;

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
    quickLive(player);
    playersOpen++;
    // another player: the small window stops
    MiniPlay.i.close();
    SystemChrome.setEnabledSystemUIMode(SystemUiMode.immersiveSticky);
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted) keepTurnThenFollow(context);
    });
    at = copies.indexOf(ch).clamp(0, copies.length - 1);
    subs.add(player.stream.buffering.listen((b) {
      if (b && player.state.playing) PlayLog.i.loading();
      if (!b && ready) PlayLog.i.playing();
      if (mounted) setState(() => buffering = b);
    }));
    subs.add(player.stream.width.listen((w) {
      if ((w ?? 0) > 0 && !ready && mounted) {
        PlayLog.i.playing();
        setState(() => ready = true);
      }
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
    ChannelPrefs.i.played(c);
    // the server's other ending is the same try
    PlayLog.i.asked('channel', '', Live.i.urlOf(c, hls: false));
    setState(() {
      ready = false;
      buffering = true;
      failed = false;
    });
    player.open(Media(Live.i.urlOf(c, hls: hls), httpHeaders: const {'User-Agent': liveAgent}));
    autoPip.arm(Live.i.urlOf(c, hls: true), headers: const {'User-Agent': liveAgent}, player: player);
  }

  // swiping home: the channel goes on in iOS's small window (the owner, 2026-12-13)
  // Lumen's own player goes on silent meanwhile, so coming back is at once, not loaded again (the owner, 2026-12-13)
  late final autoPip = AutoPip(away: () {
    player.setVolume(0);
  }, back: (_) {
    if (!mounted) return;
    // its sound back as it was (the owner, 2026-12-13: back from the small window, no sound)
    player.setVolume(muted ? 0 : 100);
    soundBack(player);
  });

  /// It wouldn't play: the server's other ending, then the next copy, then it says so.
  void _failed() {
    if (!mounted) return;
    if (!hls && copies[at].url.isEmpty) {
      hls = true;
      return _open();
    }
    PlayLog.i.gaveUp();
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

  /// The channel, its other copies after it, sent to Lumen on the TV; playing there, it stops here.
  Future<void> _toTv() async {
    hide?.cancel();
    final l = [copies[at], ...copies.where((c) => c != copies[at])];
    final ok = await sendToTv(context,
        title: _name,
        // AirPlay and Chromecast take the HLS ending
        airUrl: Live.i.urlOf(copies[at], hls: true),
        items: [for (final c in l.take(8)) (url: Live.i.urlOf(c, hls: hls), headers: const {'User-Agent': liveAgent}, label: _name, name: _q(c), type: '', id: '')]);
    // stopped here, silent (the owner, 2026-12-13: its sound went to the TV over AirPlay's picture)
    if (ok && mounted) {
      await player.setVolume(0);
      await player.stop();
    }
    _later();
  }

  /// On in iOS's own small window (its HLS ending, which iOS's player takes); this player closes.
  Future<void> _toPip() async {
    final w = widget;
    final ok = await toSystemPip(context,
        url: Live.i.urlOf(ch, hls: true), headers: const {'User-Agent': liveAgent}, again: (_) => LivePlayerPage(ch, copies: w.copies, around: w.around));
    if (!ok || !mounted) return;
    await player.stop();
    if (mounted) Navigator.pop(context);
  }

  /// What was going on just now, for Lumen's developer: never the channel nor its server.
  void _didntWork() {
    final st = player.state;
    didntWork(context, PlayLog.i.nowText, [
      'way: ${copies.length} copies, at ${at + 1}${hls ? ', the other ending' : ''}${failed ? ', given up' : ready ? ', started' : ', not started'}',
      'player: ${st.playing ? 'playing' : 'paused'}${st.buffering ? ', loading' : ''}, picture ${st.width ?? 0}x${st.height ?? 0}',
    ]);
  }

  void _later() {
    hide?.cancel();
    hide = Timer(const Duration(seconds: 4), () {
      if (mounted) setState(() => shown = false);
    });
  }

  @override
  void dispose() {
    PlayLog.i.left();
    autoPip.dispose();
    hide?.cancel();
    for (final s in subs) {
      s.cancel();
    }
    if (_toMini && playersOpen <= 1 && (player.state.playing || player.state.buffering) && Multi.i.items.isEmpty) {
      final w = widget;
      MiniPlay.i.show(p: player, v: video, title: _name, live: true, again: (_) => LivePlayerPage(ch, copies: w.copies, around: w.around));
    } else {
      player.dispose();
    }
    playersOpen--;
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
          const ListTile(title: Text('Resolution', style: TextStyle(fontWeight: FontWeight.w700))),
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

  /// The guide, as on the TV: the channels at the left; the picture at the top right, the channel's
  /// programmes under it. A channel tapped plays; the picture tapped goes back to full screen.
  bool guide = false;

  late final List<List<Channel>> around = widget.around != null && widget.around!.isNotEmpty
      ? widget.around!
      : copiesOf(Live.i.all.where((c) => c.group == widget.channel.group).toList());

  void _guide() {
    hide?.cancel();
    setState(() {
      guide = true;
      shown = true;
    });
  }

  Widget _guideView() {
    final wide = MediaQuery.orientationOf(context) == Orientation.landscape;
    final picture = GestureDetector(
      onTap: () {
        setState(() => guide = false);
        _later();
      },
      child: AspectRatio(
        aspectRatio: 16 / 9,
        child: ClipRRect(
          borderRadius: BorderRadius.circular(wide ? 16 : 0),
          child: Container(
            color: Colors.black,
            child: Stack(children: [
              Positioned.fill(child: TurnedVideo(Video(controller: video, controls: NoVideoControls))),
              if (!ready || buffering) const Center(child: CircularProgressIndicator(color: Colors.white)),
              const Positioned(right: 8, bottom: 8, child: Icon(Icons.fullscreen_rounded)),
            ]),
          ),
        ),
      ),
    );
    final channels = ListenableBuilder(
      listenable: Listenable.merge([Epg.i, Guides.i]),
      builder: (context, _) => ListView.builder(
        padding: const EdgeInsets.only(bottom: 20),
        itemCount: around.length,
        itemBuilder: (context, k) {
          final g = around[k];
          final c = g.first;
          final on = g.contains(ch) || copies.contains(c);
          final now = Epg.i.now(c);
          final n = DateTime.now().millisecondsSinceEpoch;
          return InkWell(
            onTap: () => _switch(g),
            child: Container(
              margin: const EdgeInsets.fromLTRB(6, 2, 6, 2),
              padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 7),
              decoration: BoxDecoration(color: on ? Colors.white.withValues(alpha: 0.12) : Colors.transparent, borderRadius: BorderRadius.circular(10)),
              child: Row(children: [
                SizedBox(width: 26, child: Text('${k + 1}', style: const TextStyle(color: Colors.white54, fontSize: 12))),
                SizedBox(
                  width: 46,
                  height: 28,
                  child: c.logo.isEmpty
                      ? const Icon(Icons.tv_rounded, color: Ink2.faint, size: 18)
                      : netImage(c.logo, fit: BoxFit.contain, errorBuilder: (_, __, ___) => const Icon(Icons.tv_rounded, color: Ink2.faint, size: 18)),
                ),
                const SizedBox(width: 10),
                Expanded(
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    Row(children: [
                      Flexible(child: Text(g.length > 1 ? c.base : c.name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w600, fontSize: 13))),
                      if (ChannelPrefs.i.fav(c)) Padding(padding: EdgeInsets.only(left: 4), child: Icon(Icons.star_rounded, size: 13, color: Ink2.accent)),
                    ]),
                    if (now != null) Text(now.title, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Ink2.soft, fontSize: 11)),
                  ]),
                ),
                if (now != null)
                  SizedBox(
                    width: 66,
                    child: Column(crossAxisAlignment: CrossAxisAlignment.end, children: [
                      Text('until ${timeOf(now.end)}', style: const TextStyle(fontSize: 10, color: Colors.white70)),
                      const SizedBox(height: 4),
                      ClipRRect(
                        borderRadius: BorderRadius.circular(2),
                        child: LinearProgressIndicator(
                            value: ((n - now.start) / (now.end - now.start)).clamp(0.0, 1.0), minHeight: 2, color: Colors.white, backgroundColor: Colors.white12),
                      ),
                    ]),
                  ),
              ]),
            ),
          );
        },
      ),
    );
    final programmes = ListenableBuilder(
      listenable: Listenable.merge([Epg.i, Guides.i]),
      builder: (context, _) {
        final n = DateTime.now().millisecondsSinceEpoch;
        final list = Epg.i.shows(ch).where((x) => x.end > n).toList()..sort((a, b) => a.start - b.start);
        final now = list.where((x) => x.on).firstOrNull;
        final after = list.where((x) => !x.on).toList();
        final num = around.indexWhere((g) => g.contains(ch)) + 1;
        return ListView(padding: const EdgeInsets.fromLTRB(14, 12, 14, 20), children: [
          Row(children: [
            Container(
              padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 2),
              decoration: BoxDecoration(color: const Color(0xFFE5262B), borderRadius: BorderRadius.circular(5)),
              child: const Text('● LIVE', style: TextStyle(fontSize: 11, fontWeight: FontWeight.w700)),
            ),
            const SizedBox(width: 8),
            Expanded(child: Text('${num > 0 ? '$num  ' : ''}$_name', maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w600))),
          ]),
          const SizedBox(height: 6),
          Text(now?.title ?? _name, style: const TextStyle(fontSize: 20, fontWeight: FontWeight.w700)),
          if (now != null) ...[
            Text('${timeOf(now.start)}–${timeOf(now.end)}', style: const TextStyle(color: Ink2.soft)),
            const SizedBox(height: 8),
            ClipRRect(
              borderRadius: BorderRadius.circular(2),
              child: LinearProgressIndicator(value: ((n - now.start) / (now.end - now.start)).clamp(0.0, 1.0), minHeight: 3, color: Colors.white, backgroundColor: Colors.white12),
            ),
          ] else
            Text(folderLabel(ch.group), style: const TextStyle(color: Ink2.soft)),
          if (after.isNotEmpty) ...[
            const SizedBox(height: 12),
            Row(children: [
              const Text('Up next  ', style: TextStyle(color: Ink2.soft)),
              Text('${timeOf(after.first.start)}  ', style: const TextStyle(fontWeight: FontWeight.w600)),
              Expanded(child: Text(after.first.title, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w600))),
            ]),
            for (final x in after.skip(1).take(6))
              Padding(
                padding: const EdgeInsets.only(top: 6),
                child: Row(children: [
                  SizedBox(width: 62, child: Text(timeOf(x.start), style: const TextStyle(color: Colors.white54, fontSize: 12))),
                  Expanded(child: Text(x.title, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Colors.white70, fontSize: 13))),
                ]),
              ),
          ],
          if (list.isEmpty) const Padding(padding: EdgeInsets.only(top: 10), child: Text('No programme information for this channel.', style: TextStyle(color: Ink2.faint))),
        ]);
      },
    );
    final top = Padding(
      padding: const EdgeInsets.fromLTRB(8, 6, 8, 4),
      child: Row(children: [
        IconButton(
            tooltip: 'Back to the picture',
            icon: const Icon(Icons.arrow_back_rounded),
            onPressed: () {
              setState(() => guide = false);
              _later();
            }),
        const Text('Guide', style: TextStyle(fontSize: 20, fontWeight: FontWeight.w700)),
        const Spacer(),
        IconButton(tooltip: 'Turn the screen', icon: const Icon(Icons.screen_rotation_rounded), onPressed: () => turnScreen(context)),
      ]),
    );
    return Positioned.fill(
      child: Container(
        color: const Color(0xFF101114),
        child: SafeArea(
          child: Column(children: [
            top,
            Expanded(
              child: wide
                  ? Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      SizedBox(width: MediaQuery.sizeOf(context).width * 0.56, child: channels),
                      Expanded(
                        child: Column(children: [
                          Padding(padding: const EdgeInsets.fromLTRB(4, 0, 12, 0), child: picture),
                          Expanded(child: programmes),
                        ]),
                      ),
                    ])
                  // upright: the picture across the top, the channels and the programmes side by side under it
                  : Column(children: [
                      picture,
                      Expanded(
                        child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
                          Expanded(flex: 11, child: channels),
                          Expanded(flex: 9, child: programmes),
                        ]),
                      ),
                    ]),
            ),
          ]),
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) => IpadTurn(child: Builder(builder: _page));

  Widget _page(BuildContext context) {
    final on = player.state.playing;
    final show = Epg.i.now(ch);
    final n = DateTime.now().millisecondsSinceEpoch;
    final part = show == null ? 0.0 : ((n - show.start) / (show.end - show.start)).clamp(0.0, 1.0);
    final left = show == null ? 0 : ((show.end - n) / 60000).round();
    final fav = ChannelPrefs.i.fav(ch);
    // the back key (or a swipe back) inside the app closes it: no small window unless asked for with its button,
    // or the app put away, where the phone's own picture-in-picture takes over (the owner, 2026-12-14)
    return PopScope(
      onPopInvokedWithResult: (didPop, _) {},
      child: Scaffold(
      backgroundColor: Colors.black,
      body: GestureDetector(
        behavior: HitTestBehavior.opaque,
        onTap: () {
          if (guide) return;
          setState(() => shown = !shown);
          if (shown) _later();
        },
        // swiped up: the guide
        onVerticalDragEnd: (d) {
          if (!guide && !locked && (d.primaryVelocity ?? 0) < -300) _guide();
        },
        child: Stack(children: [
          if (guide) _guideView() else Positioned.fill(child: TurnedVideo(Video(controller: video, controls: NoVideoControls, fit: fit))),
          if (!guide && !failed && (!ready || buffering))
            IgnorePointer(
              child: Center(
                child: Column(mainAxisSize: MainAxisSize.min, children: [
                  const CircularProgressIndicator(color: Colors.white),
                  const SizedBox(height: 12),
                  Text('Loading $_name${copies.length > 1 ? ' · ${_q(copies[at])}' : ''}…', style: const TextStyle(shadows: [Shadow(blurRadius: 6)])),
                ]),
              ),
            ),
          if (failed && !guide)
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
          if (shown && locked && !guide)
            Positioned(right: 16, top: 12, child: SafeArea(child: _glass(_i(Icons.lock_rounded, 'Unlock', () => setState(() => locked = false)), round: true))),
          if (shown && !locked && !guide) ...[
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
                    _glass(TextButton(onPressed: _resolution, child: Text(_q(copies[at]), style: const TextStyle(color: Colors.white, fontWeight: FontWeight.w700, fontSize: 15)))),
                  // a phone upright has no room for one more
                  if (failed || !ready || MediaQuery.sizeOf(context).width > 600) ...[
                    const SizedBox(width: 8),
                    _glass(_i(Icons.flag_outlined, 'Didn\'t work', _didntWork), round: true),
                  ],
                  if (MediaQuery.sizeOf(context).width > 600 || ready && !failed) ...[
                  const SizedBox(width: 8),
                  _glass(_i(Icons.lock_open_rounded, 'Lock the screen', () => setState(() => locked = true)), round: true),
                  ],
                  const SizedBox(width: 8),
                  _glass(_i(muted ? Icons.volume_off_rounded : Icons.volume_up_rounded, muted ? 'Sound on' : 'Sound off', () {
                    muted = !muted;
                    player.setVolume(muted ? 0 : 100);
                  }), round: true),
                  const SizedBox(width: 8),
                  _glass(_i(Icons.screen_rotation_rounded, 'Turn the screen', () => turnScreen(context)), round: true),
                  const SizedBox(width: 8),
                  // to the TV: Lumen there plays the channel itself (the owner, 2026-12-08)
                  _glass(_i(Icons.cast_rounded, 'Play on the TV', _toTv), round: true),
                  // iOS's own small window, over other apps too (the owner, 2026-12-12)
                  if (Platform.isIOS) ...[
                    const SizedBox(width: 8),
                    _glass(_i(Icons.picture_in_picture_alt_rounded, 'Picture in picture', _toPip), round: true),
                  ],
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
                        Text(show?.title ?? _name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 26, fontWeight: FontWeight.w700)),
                        Text(folderLabel(ch.group), maxLines: 1, style: const TextStyle(color: Colors.white60, fontSize: 13)),
                      ]),
                    ),
                    _glass(_i(on ? Icons.pause_rounded : Icons.play_arrow_rounded, on ? 'Pause' : 'Play', player.playOrPause), round: true),
                    const SizedBox(width: 10),
                    _glass(Row(mainAxisSize: MainAxisSize.min, children: [
                      _i(Icons.refresh_rounded, 'Start the channel again', _open),
                      _i(Icons.view_timeline_rounded, 'Guide', _guide),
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
                      child: const Text('● LIVE', style: TextStyle(fontSize: 12, fontWeight: FontWeight.w700)),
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
    ),
    );
  }

}

