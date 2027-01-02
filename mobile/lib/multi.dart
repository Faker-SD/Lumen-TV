import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:media_kit/media_kit.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:media_kit_video/media_kit_video.dart';

import 'addon_events.dart';
import 'addons.dart';
import 'mini_player.dart';
import 'multi_find.dart';
import 'tv_send.dart';
import 'livetv.dart' show Channel, Live, liveAgent;
import 'sports.dart' show Finder, Sports, TeamBadge;
import 'sports_brain.dart' show Feed, Game;
import 'store.dart';
import 'stall.dart';
import 'ui.dart';

/// Multi: up to four add-on sources at once (two on a phone), one with sound (the owner, 2026-12-06). Sources are
/// added with + Multi in a Sources list; an orange Multi button then opens them side by side.
/// The source Multi starts a game on: the add-on's order, but one it says runs at under 1 Mbps passed over: that
/// was its "Stream Interrupted" picture (~0.2 Mbps, the owner's phone, 2026-12-07) while others played.
Source? multiPick(Iterable<Source> l) {
  final ok = [
    for (final x in l)
      if (!x.unplayable && !Multi.i.has(x)) x
  ];
  for (final x in ok) {
    final m = RegExp(r'([\d.]+)\s*Mbps', caseSensitive: false).firstMatch(x.text);
    final mbps = m == null ? null : double.tryParse(m.group(1)!);
    if (mbps == null || mbps >= 1) return x;
  }
  return ok.firstOrNull;
}

class MultiItem {
  /// Changed in place by Other sources, its place kept (the owner, 2026-12-07).
  Source source;
  final String label;

  /// The game's other sources, to change to when this one is bad.
  final List<Source> alts;

  /// The add-on's game it's from, so the TV can ask its own add-ons for it ('' when not known).
  final String type, id;
  MultiItem(this.source, this.label, [this.alts = const [], this.type = '', this.id = '']);
}

class Multi extends ChangeNotifier {
  static final i = Multi();
  final items = <MultiItem>[];

  /// The Multi page is up: the player and the game page's picture behind it stop (two streams for nothing).
  bool showing = false;

  /// When a stream last closed (a player under Multi, a game taken out). An add-on that allows only so many at once
  /// still counts it for a moment, and a game opened right then stayed black until Multi was opened again (the
  /// owner's phone, 2026-12-07): a new one waits for it.
  DateTime closedAt = DateTime(2000);
  static const settle = Duration(milliseconds: 1200);

  /// Four on an iPad, two on a phone.
  static int maxFor(BuildContext c) => MediaQuery.sizeOf(c).shortestSide < 600 ? 2 : 4;

  bool has(Source s) => items.any((e) => e.source.url == s.url);

  /// The same game is in already (by its name): one game once (the owner, 2026-12-07).
  bool hasGame(String label) => items.any((e) => _same(e.label, label));
  static bool _same(String a, String b) => a.toLowerCase().replaceAll(RegExp(r'[^a-z0-9]'), '') == b.toLowerCase().replaceAll(RegExp(r'[^a-z0-9]'), '');

  /// Two at once: one above the other rather than side by side (the owner, 2026-12-07). Kept.
  bool stacked = false;

  /// Added, or taken out if it's in already; false when it's full or the game is in already.
  bool toggle(Source s, String label, int max, {List<Source> alts = const [], String type = '', String id = ''}) {
    final k = items.indexWhere((e) => e.source.url == s.url);
    if (k >= 0) {
      items.removeAt(k);
    } else {
      if (items.length >= max || hasGame(label)) return false;
      items.add(MultiItem(s, label, [for (final x in alts) if (!x.unplayable) x], type, id));
    }
    notifyListeners();
    return true;
  }

  void removeAt(int k) {
    if (k < 0 || k >= items.length) return;
    items.removeAt(k);
    notifyListeners();
  }

  void clear() {
    items.clear();
    notifyListeners();
  }

  void setShowing(bool v) {
    showing = v;
    notifyListeners();
  }

  /// The Multi page, over whatever is open; empty, its places say + Add a game.
  /// [add]: that game's sources asked for at once.
  Future<void> open({bool live = false, Game? add}) async {
    final nav = lumenNav.currentState;
    if (nav == null || showing) return;
    await nav.push(MaterialPageRoute(builder: (_) => MultiPage(live: live, add: add)));
  }
}

/// + Multi by a source: adds it, or takes it out.
class MultiAddButton extends StatelessWidget {
  final Source source;
  final String label;

  /// The game's other sources, for Other sources in Multi.
  final List<Source> alts;
  const MultiAddButton(this.source, this.label, {this.alts = const [], super.key});

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: Multi.i,
        builder: (context, _) {
          final on = Multi.i.has(source);
          return Tooltip(
            message: on ? 'Take out of Multi' : 'Add to Multi',
            child: GestureDetector(
              onTap: () {
                final max = Multi.maxFor(context);
                final twice = !Multi.i.has(source) && Multi.i.hasGame(label);
                if (!Multi.i.toggle(source, label, max, alts: alts)) {
                  ScaffoldMessenger.of(context)
                      .showSnackBar(SnackBar(content: Text(twice ? 'This game is in Multi already.' : 'Multi holds $max at once. Take one out first.')));
                }
              },
              child: Container(
                margin: const EdgeInsets.only(left: 8),
                padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
                decoration: BoxDecoration(
                  color: on ? Ink2.accent : Colors.transparent,
                  borderRadius: BorderRadius.circular(16),
                  border: Border.all(color: Ink2.accent, width: 1.5),
                ),
                child: Row(mainAxisSize: MainAxisSize.min, children: [
                  Icon(on ? Icons.check_rounded : Icons.grid_view_rounded, size: 14, color: Colors.white),
                  const SizedBox(width: 5),
                  Text(on ? 'In Multi' : 'Multi', style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 12.5, color: Colors.white)),
                ]),
              ),
            ),
          );
        },
      );
}

/// A game's minute ("67'", "HT", "3:12 - 4th") first in its row, in red, to choose by it (the owner, 2026-12-26).
class GameMinute extends StatelessWidget {
  const GameMinute(this.clock, {super.key});
  final String clock;

  /// What it takes of the row, the gap after it too.
  static const room = 56.0;

  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.only(right: 8),
        child: SizedBox(
          width: room - 8,
          child: Text(clock.isEmpty ? 'LIVE' : clock,
              maxLines: 2, textAlign: TextAlign.center, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Color(0xFFFF453A), fontSize: 13, height: 1.15, fontWeight: FontWeight.w800)),
        ),
      );
}

/// Multi's round button at the top of Sports: Multi opens, its places to fill with games on now.
class MultiCircle extends StatelessWidget {
  final double size;
  const MultiCircle({this.size = 40, super.key});
  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.symmetric(horizontal: 4),
        child: Tooltip(
          message: 'Multi: several games at once',
          // no fill, like the keys beside it, so it doesn't look pressed (the owner, 2026-12-14)
          child: Material(
            color: Colors.transparent,
            shape: const CircleBorder(side: BorderSide(color: Colors.white24)),
            child: InkWell(
              customBorder: const CircleBorder(),
              onTap: Multi.i.open,
              child: SizedBox(width: size, height: size, child: Icon(Icons.grid_view_rounded, size: size / 2, color: Colors.white)),
            ),
          ),
        ),
      );
}

/// The orange Multi button over every page while sources are waiting in it.
class MultiPill extends StatelessWidget {
  const MultiPill({super.key});

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: Multi.i,
        builder: (context, _) {
          if (Multi.i.items.isEmpty || Multi.i.showing) return const SizedBox.shrink();
          final n = Multi.i.items.length;
          return Align(
            alignment: Alignment.bottomRight,
            child: Padding(
            padding: EdgeInsets.only(right: 16, bottom: MediaQuery.paddingOf(context).bottom + 96),
            child: Material(
              color: Ink2.accent,
              elevation: 8,
              shape: const StadiumBorder(),
              child: InkWell(
                customBorder: const StadiumBorder(),
                onTap: Multi.i.open,
                // hold: empty it, felt (the owner, 2026-12-16: holding it didn't take it away)
                onLongPress: () {
                  HapticFeedback.mediumImpact();
                  Multi.i.clear();
                },
                child: Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 11),
                  child: Row(mainAxisSize: MainAxisSize.min, children: [
                    const Icon(Icons.grid_view_rounded, size: 18, color: Colors.white),
                    const SizedBox(width: 8),
                    Text('Multi ($n)', style: const TextStyle(fontWeight: FontWeight.w800, color: Colors.white)),
                  ]),
                ),
              ),
            ),
            ),
          );
        },
      );
}

class MultiPage extends StatefulWidget {
  const MultiPage({super.key, this.live = false, this.add});

  /// A game to put in as it opens, from a game held.
  final Game? add;

  /// Opened from Live TV: a place adds a channel (found by name, or one carrying a game on now), not an add-on's game.
  final bool live;
  @override
  State<MultiPage> createState() => _MultiPageState();
}

class _Tile {
  final MultiItem item;
  final Player player = quickLive(Player(configuration: const PlayerConfiguration(bufferSize: 32 * 1024 * 1024)));
  // a fixed picture size (the owner's iPad, 2026-12-06: only the sound, the picture a thin line: the stream's size
  // never reached the picture, left 1 pixel tall), made before it opens
  late final VideoController video;
  final bool chip;
  StallWatch? stall;
  bool bare = false;
  // the first with the iPad's video chip, the others drawn by the processor: two on the chip at once gave the
  // thin line again (the owner's iPad, 2026-12-06: one played, two didn't)
  _Tile(this.item) : chip = true {
    video = VideoController(player,
        configuration: chip
            ? const VideoControllerConfiguration(width: 1280, height: 720)
            : const VideoControllerConfiguration(width: 1280, height: 720, enableHardwareAcceleration: false));
  }

  void open() => player.open(Media(item.source.url, httpHeaders: bare ? const {} : item.source.headers));

  /// Opened once a stream closed just before has let go.
  Future<void> openSoon() async {
    final wait = Multi.settle - DateTime.now().difference(Multi.i.closedAt);
    if (wait > Duration.zero) await Future<void>.delayed(wait);
    open();
  }

  /// Reload or another source: this one closed first and a moment given, so an add-on that allows only so many at
  /// once doesn't cut the other games (the owner's phone, 2026-12-07: Reload on one stopped the other too).
  Future<void> again() async {
    stall?.stop();
    await player.stop();
    Multi.i.closedAt = DateTime.now();
    await Future<void>.delayed(const Duration(milliseconds: 900));
    bare = false;
    open();
    stall?.start();
  }
}

class _MultiPageState extends State<MultiPage> {
  final tiles = <_Tile>[];
  int sound = 0;

  /// Double tap: that one alone, big; again: back to all.
  int? big;
  bool chrome = true;
  Timer? _hide;
  bool phone = false;

  @override
  void initState() {
    super.initState();
    Multi.i.setShowing(true);
    playersOpen++;
    // another player: the small window stops
    MiniPlay.i.close();
    SystemChrome.setEnabledSystemUIMode(SystemUiMode.immersiveSticky);
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!mounted) return;
      phone = MediaQuery.sizeOf(context).shortestSide < 600;
      if (phone) {
        SystemChrome.setPreferredOrientations([DeviceOrientation.landscapeLeft, DeviceOrientation.landscapeRight]);
      }
      if (widget.add != null) _putIn(widget.add!);
    });
    _sync();
    Multi.i.addListener(_sync);
    SharedPreferences.getInstance().then((p) {
      if (mounted) setState(() => Multi.i.stacked = p.getBool('multi_stacked') ?? false);
    });
    _wake();

  }

  /// The tiles as the list is: new ones opened, those taken out closed.
  void _sync() {
    final want = Multi.i.items;
    for (final t in [...tiles]) {
      if (!want.contains(t.item)) {
        t.stall?.stop();
        // closed first, so the add-on lets go of it before another opens
        t.player.stop().whenComplete(t.player.dispose);
        Multi.i.closedAt = DateTime.now();
        tiles.remove(t);
      }
    }
    for (final it in want) {
      if (tiles.any((t) => t.item == it)) continue;
      // every one on the video chip: the thin line was the tile given no height, not the chip
      final t = _Tile(it);
      tiles.add(t);
      t.openSoon();
      // a still picture opens again by itself, as a live channel's: the old one let go of first
      t.stall = StallWatch(t.player, () => t.again())..start();
      // one that won't open with its add-on's headers is asked once more without them, as the player does
      t.player.stream.error.listen((_) {
        if (!t.bare) {
          t.bare = true;
          t.open();
        }
      });
    }
    if (sound >= tiles.length) sound = 0;
    if (big != null && big! >= tiles.length) big = null;
    _volumes();
    if (mounted) setState(() {});
  }

  void _volumes() {
    for (var k = 0; k < tiles.length; k++) {
      tiles[k].player.setVolume(k == sound ? 100 : 0);
    }
  }

  void _wake() {
    _hide?.cancel();
    if (!chrome) setState(() => chrome = true);
    // edges, names and keys away 3 s after the last touch, as on the TV (the owner, 2026-12-07)
    _hide = Timer(const Duration(seconds: 3), () {
      if (mounted) setState(() => chrome = false);
    });
  }

  @override
  void dispose() {
    _hide?.cancel();
    Multi.i.removeListener(_sync);
    for (final t in tiles) {
      t.stall?.stop();
      t.player.dispose();
    }
    playersOpen--;
    Multi.i.setShowing(false);
    if (playersOpen == 0) {
      SystemChrome.setEnabledSystemUIMode(SystemUiMode.edgeToEdge);
      SystemChrome.setPreferredOrientations(phone ? [DeviceOrientation.portraitUp] : DeviceOrientation.values);
    }
    super.dispose();
  }

  Widget _tile(int k) {
    final t = tiles[k];
    final on = k == sound;
    return GestureDetector(
      onTap: () {
        setState(() => sound = k);
        _volumes();
        _wake();
      },
      onDoubleTap: () => setState(() => big = big == null ? k : null),
      onLongPress: () => _tileMenu(k),
      child: Container(
        margin: const EdgeInsets.all(2),
        decoration: BoxDecoration(
          color: Colors.black,
          // no frame: only the one with the sound in orange, and only while the keys show (the owner, 2026-12-07)
          border: Border.all(color: chrome && on && tiles.length > 1 ? Ink2.accent : Colors.transparent, width: 3),
        ),
        // filling its place: in a row it was given no height of its own, and drew as a thin line (the owner's
        // iPad, 2026-12-06)
        child: Stack(fit: StackFit.expand, children: [
          Positioned.fill(child: Video(controller: t.video, controls: NoVideoControls, fit: BoxFit.contain)),
          if (chrome)
            Positioned(
              left: 8,
              top: 8,
              right: 8,
              child: Row(children: [
                Container(
                  padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
                  decoration: BoxDecoration(color: const Color(0xB3000000), borderRadius: BorderRadius.circular(8)),
                  child: Row(mainAxisSize: MainAxisSize.min, children: [
                    Icon(on ? Icons.volume_up_rounded : Icons.volume_off_rounded, size: 14, color: on ? Ink2.accent : Colors.white70),
                    ...[
                      const SizedBox(width: 6),
                      ConstrainedBox(
                        constraints: const BoxConstraints(maxWidth: 260),
                        child: Text(t.item.label, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w600)),
                      ),
                    ],
                  ]),
                ),
              ]),
            ),
          // loading
          StreamBuilder<bool>(
            stream: t.player.stream.buffering,
            builder: (_, b) => b.data == true ? const Center(child: CircularProgressIndicator(strokeWidth: 2.5)) : const SizedBox.shrink(),
          ),
        ]),
      ),
    );
  }

  /// An empty place: + another game on now, its add-on's best source straight in (the owner, 2026-12-06).
  Widget _addTile() {
    if (tiles.length >= Multi.maxFor(context)) return const SizedBox.shrink();
    return GestureDetector(
      onTap: widget.live ? _addLive : _addGame,
      child: Container(
        margin: const EdgeInsets.all(2),
        decoration: const BoxDecoration(color: Color(0xFF111114)),
        child: Center(
          child: Column(mainAxisSize: MainAxisSize.min, children: [
            Icon(Icons.add_circle_outline_rounded, size: 40, color: Ink2.accent),
            const SizedBox(height: 8),
            Text(widget.live ? 'Add a channel' : 'Add a game', style: const TextStyle(fontWeight: FontWeight.w700)),
          ]),
        ),
      ),
    );
  }

  /// The games here sent to Lumen on the TV, each in its own place there; playing there, they stop here.
  Future<void> _toTv([_Tile? only]) async {
    final List<TvItem> items;
    if (only != null) {
      // one game, big or held (the owner, 2026-12-08): its source, then its others in case it fails
      final x = only.item;
      items = [
        for (final s in [x.source, ...x.alts.where((a) => a.url != x.source.url)].take(10))
          if (!s.unplayable) (url: s.url, headers: s.headers, label: x.label, name: s.name.replaceAll('\n', ' '), type: x.type, id: x.id),
      ];
    } else {
      items = [
        for (final x in Multi.i.items) (url: x.source.url, headers: x.source.headers, label: x.label, name: x.source.name.replaceAll('\n', ' '), type: x.type, id: x.id)
      ];
    }
    final ok = await sendToTv(context, title: only?.item.label ?? 'Multi', multi: only == null && items.length > 1, items: items);
    if (ok && mounted) {
      for (final t in tiles) {
        if (only == null || t == only) await t.player.pause();
      }
    }
  }

  /// Live TV's Multi (the owner, 2026-12-21): Find a channel (a box, every channel under it) or Sports (the games on
  /// now, each with its four best channels, the teams' whole names).
  Future<void> _addLive() async {
    final picked = await showModalBottomSheet<(Channel, String)>(
      context: context,
      backgroundColor: const Color(0xFF141416),
      isScrollControlled: true,
      useSafeArea: true,
      builder: (c) => SizedBox(height: MediaQuery.sizeOf(c).height * 0.8, child: const _LivePick()),
    );
    if (picked == null || !mounted) return;
    final (ch, label) = picked;
    final src = Source('Live TV', {
      'url': Live.i.urlOf(ch, hls: false),
      'name': ch.name,
      'behaviorHints': {
        'proxyHeaders': {
          'request': {'User-Agent': liveAgent}
        }
      },
    });
    if (!Multi.i.toggle(src, label, Multi.maxFor(context)) && mounted) {
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('That one is in already, or Multi is full.')));
    }
  }

  /// The games on now; one tapped: its add-on's best source not in yet goes in.
  Future<void> _addGame() async {
    // a game in already isn't offered again
    bool free(Game g) => g.live && !Multi.i.hasGame('${g.home} v ${g.away}');
    // the board's games at once; every other league's on now joins as it comes (the owner, 2026-12-08)
    final more = Sports.i.liveEverywhere();
    final g = await showModalBottomSheet<Game>(
      context: context,
      backgroundColor: const Color(0xFF141416),
      isScrollControlled: true,
      builder: (c) => SafeArea(
        child: ConstrainedBox(
          constraints: BoxConstraints(maxHeight: MediaQuery.sizeOf(c).height * 0.75),
          child: FutureBuilder<List<Game>>(
            future: more,
            builder: (c, snap) {
              final games = (snap.data ?? Sports.i.today).where(free).toList();
              final waiting = snap.connectionState != ConnectionState.done;
              return ListView(shrinkWrap: true, children: [
                ListTile(
                  title: const Text('Add a game on now', style: TextStyle(fontWeight: FontWeight.w700)),
                  subtitle: waiting ? const Text('Finding the games in every league…', style: TextStyle(color: Ink2.soft)) : null,
                  trailing: waiting ? SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2.2, color: Ink2.accent)) : null,
                ),
                if (games.isEmpty && !waiting) const Padding(padding: EdgeInsets.all(20), child: Text('No game on right now.')),
                for (final x in games)
                  ListTile(
                    // both crests, to see the game at a glance (the owner, 2026-12-08)
                    leading: SizedBox(
                      width: 62 + GameMinute.room,
                      child: Row(children: [GameMinute(x.clock), TeamBadge(x.homeLogo, size: 28), const SizedBox(width: 6), TeamBadge(x.awayLogo, size: 28)]),
                    ),
                    title: Text('${x.home} v ${x.away}', maxLines: 2, overflow: TextOverflow.ellipsis),
                    subtitle: Text(x.league, style: const TextStyle(color: Ink2.soft)),
                    trailing: Icon(Icons.add_rounded, color: Ink2.accent),
                    onTap: () => Navigator.pop(c, x),
                  ),
              ]);
            },
          ),
        ),
      ),
    );
    if (g != null && mounted) await _putIn(g);
  }

  Future<void> _putIn(Game g) async {
    final name = '${g.home} v ${g.away}';
    // a sheet at once, each source in it as soon as its add-on answers (the owner, 2026-12-08)
    final f = await findSources(context, name, () async => [for (final e in await AddonEvents.i.forGame(g)) (e.$2.type, e.$2.id)], skip: Multi.i.has);
    if (f == null || !mounted) return;
    if (f.byHand) {
      // not found by its names: picked by hand from what the add-ons have on (the owner, 2026-12-08)
      final hand = await _byHand(name);
      if (hand == null || !mounted) return;
      Multi.i.toggle(hand.$1, name, Multi.maxFor(context), alts: hand.$2, type: hand.$3, id: hand.$4);
      return;
    }
    Multi.i.toggle(f.pick!, name, Multi.maxFor(context), alts: f.all, type: f.from.$1, id: f.from.$2);
  }

  /// The add-ons' live events to pick the game from, with a box to find it; then one of its sources.
  Future<(Source, List<Source>, String, String)?> _byHand(String game) async {
    final events = await AddonEvents.i.all().timeout(const Duration(seconds: 12), onTimeout: () => const []);
    if (!mounted) return null;
    final e = await showModalBottomSheet<(Addon, Preview)>(
      context: context,
      backgroundColor: const Color(0xFF141416),
      isScrollControlled: true,
      useSafeArea: true,
      builder: (c) {
        var q = '';
        return StatefulBuilder(builder: (c, set) {
          final w = q.trim().toLowerCase();
          final l = w.isEmpty ? events : events.where((e) => '${e.$2.name} ${e.$2.raw['title'] ?? ''} ${e.$2.description} ${e.$1.name}'.toLowerCase().contains(w)).toList();
          return SizedBox(
            height: MediaQuery.sizeOf(c).height * 0.8,
            child: Column(children: [
              ListTile(
                title: Text('Which one is $game?', style: const TextStyle(fontWeight: FontWeight.w700)),
                subtitle: const Text('Lumen didn\'t find it by its names. Pick it from what your add-ons have on.', style: TextStyle(color: Ink2.soft)),
              ),
              Padding(
                padding: const EdgeInsets.symmetric(horizontal: 16),
                child: TextField(
                  onChanged: (v) => set(() => q = v),
                  decoration: InputDecoration(
                    hintText: 'Find a team or a league',
                    prefixIcon: const Icon(Icons.search_rounded),
                    filled: true,
                    fillColor: Colors.white.withValues(alpha: 0.06),
                    border: OutlineInputBorder(borderRadius: BorderRadius.circular(14), borderSide: BorderSide.none),
                  ),
                ),
              ),
              Expanded(
                child: l.isEmpty
                    ? Center(child: Text(events.isEmpty ? 'Your add-ons have nothing on right now.' : 'Nothing by that name.', style: const TextStyle(color: Ink2.soft)))
                    : ListView(children: [
                        for (final x in l)
                          ListTile(
                            // the event's own name; one listed without it is asked for it (the owner, 2026-12-08:
                            // only "Sports Streams" showed, not which game)
                            title: EventName(x.$2),
                            subtitle: Text(x.$1.name, style: const TextStyle(color: Ink2.soft)),
                            trailing: Icon(Icons.add_rounded, color: Ink2.accent),
                            onTap: () => Navigator.pop(c, x),
                          ),
                      ]),
              ),
            ]),
          );
        });
      },
    );
    if (e == null || !mounted) return null;
    final f = await findSources(context, e.$2.name.isEmpty ? game : e.$2.name, () async => [(e.$2.type, e.$2.id)], skip: Multi.i.has);
    if (f == null || f.pick == null || !mounted) return null;
    return (f.pick!, f.all, e.$2.type, e.$2.id);
  }

  Widget _key(IconData i, String text, VoidCallback tap) => Material(
        color: const Color(0xCC000000),
        shape: StadiumBorder(side: BorderSide(color: Ink2.accent.withValues(alpha: 0.7))),
        child: InkWell(
          customBorder: const StadiumBorder(),
          onTap: tap,
          child: Padding(
            padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
            child: Row(mainAxisSize: MainAxisSize.min, children: [
              Icon(i, size: 16, color: Ink2.accent),
              const SizedBox(width: 6),
              Text(text, style: const TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700)),
            ]),
          ),
        ),
      );

  Future<void> _tileMenu(int k) async {
    final t = tiles[k];
    final pick = await showModalBottomSheet<String>(
      context: context,
      backgroundColor: const Color(0xFF141416),
      builder: (c) => SafeArea(
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          ListTile(title: Text(t.item.label, maxLines: 2, style: const TextStyle(fontWeight: FontWeight.w700))),
          ListTile(leading: const Icon(Icons.swap_horiz_rounded), title: const Text('Other sources'), onTap: () => Navigator.pop(c, 'sources')),
          ListTile(leading: const Icon(Icons.cast_rounded), title: const Text('This game to the TV'), onTap: () => Navigator.pop(c, 'tv')),
          ListTile(leading: const Icon(Icons.refresh_rounded), title: const Text('Reload'), onTap: () => Navigator.pop(c, 'reload')),
          ListTile(leading: const Icon(Icons.close_rounded), title: const Text('Take out of Multi'), onTap: () => Navigator.pop(c, 'out')),
        ]),
      ),
    );
    if (pick == 'reload') await t.again();
    if (pick == 'sources') await _otherSources(t);
    if (pick == 'tv') await _toTv(t);
    if (pick == 'out') Multi.i.removeAt(Multi.i.items.indexOf(t.item));
  }

  /// The game's other sources: the one picked plays in its place (the owner, 2026-12-07: a bad one couldn't be
  /// changed).
  Future<void> _otherSources(_Tile t) async {
    var alts = t.item.alts;
    if (alts.isEmpty) {
      // added before sources were kept with it: its game looked up again, in the sheet that fills as it finds
      final g = Sports.i.today.where((g) => Multi._same('${g.home} v ${g.away}', t.item.label)).firstOrNull;
      if (g == null) return;
      final f = await findSources(context, 'Other sources · ${t.item.label}', () async => [for (final e in await AddonEvents.i.forGame(g)) (e.$2.type, e.$2.id)],
          skip: (x) => x.url == t.item.source.url || Multi.i.has(x));
      if (f == null || f.pick == null || !mounted || !tiles.contains(t)) return;
      t.item.source = f.pick!;
      await t.again();
      return;
    }
    final l = [
      for (final x in alts)
        if (!x.unplayable && x.url != t.item.source.url && !Multi.i.has(x)) x
    ];
    if (l.isEmpty) {
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('No other source for this game.')));
      return;
    }
    final x = await showModalBottomSheet<Source>(
      context: context,
      backgroundColor: const Color(0xFF141416),
      isScrollControlled: true,
      builder: (c) => SafeArea(
        child: ConstrainedBox(
          constraints: BoxConstraints(maxHeight: MediaQuery.sizeOf(c).height * 0.7),
          child: ListView(shrinkWrap: true, children: [
            ListTile(title: Text('Other sources · ${t.item.label}', maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w700))),
            for (final x in l)
              ListTile(
                title: Text(x.name.replaceAll('\n', ' ').trim().isEmpty ? x.addon : x.name.replaceAll('\n', ' '), maxLines: 1, overflow: TextOverflow.ellipsis),
                subtitle: Text(x.title.replaceAll('\n', ' '), maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Ink2.soft, fontSize: 12.5)),
                onTap: () => Navigator.pop(c, x),
              ),
          ]),
        ),
      ),
    );
    if (x == null || !mounted || !tiles.contains(t)) return;
    t.item.source = x;
    await t.again();
  }

  @override
  Widget build(BuildContext context) {
    final n = tiles.length;
    Widget grid;
    // two places: side by side, or one above the other (the owner, 2026-12-07); a third or fourth: + Add a game
    // at the top, then two by two
    final across = !Multi.i.stacked;
    Widget two(Widget a, Widget b) => Flex(direction: across ? Axis.horizontal : Axis.vertical, crossAxisAlignment: CrossAxisAlignment.stretch, children: [Expanded(child: a), Expanded(child: b)]);
    if (big != null && big! < n) {
      grid = _tile(big!);
    } else if (n <= 2) {
      grid = two(n > 0 ? _tile(0) : _addTile(), n > 1 ? _tile(1) : _addTile());
    } else {
      grid = Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
        Expanded(child: Row(crossAxisAlignment: CrossAxisAlignment.stretch, children: [Expanded(child: _tile(0)), Expanded(child: _tile(1))])),
        Expanded(child: Row(crossAxisAlignment: CrossAxisAlignment.stretch, children: [Expanded(child: _tile(2)), Expanded(child: n > 3 ? _tile(3) : _addTile())])),
      ]);
    }
    return Scaffold(
      backgroundColor: Colors.black,
      body: Listener(
        onPointerDown: (_) => _wake(),
        child: Stack(children: [
          Positioned.fill(child: grid),
          if (chrome)
            Positioned(
              left: 12,
              top: MediaQuery.paddingOf(context).top + 8,
              child: RoundIcon(Icons.arrow_back_ios_new_rounded, () => Navigator.pop(context), size: 40, dark: true),
            ),
          // one game big: it alone to the TV (the owner, 2026-12-08)
          if (chrome && big != null && big! < tiles.length)
            Positioned(
              top: MediaQuery.paddingOf(context).top + 8,
              left: 0,
              right: 0,
              child: Center(child: _key(Icons.cast_rounded, 'This game to the TV', () => _toTv(tiles[big!]))),
            ),
          if (chrome && big == null)
            Positioned(
              top: MediaQuery.paddingOf(context).top + 8,
              left: 0,
              right: 0,
              child: Center(
                child: Row(mainAxisSize: MainAxisSize.min, children: [
                  if (n >= 2 && n < Multi.maxFor(context)) _key(Icons.add_rounded, widget.live ? 'Add a channel' : 'Add a game', widget.live ? _addLive : _addGame),
                  // every game here to Multi on the TV (the owner, 2026-12-08)
                  if (n >= 1) ...[const SizedBox(width: 8), _key(Icons.cast_rounded, 'TV', _toTv)],
                  if (n <= 2) ...[
                    const SizedBox(width: 8),
                    _key(Multi.i.stacked ? Icons.view_column_rounded : Icons.view_agenda_rounded, Multi.i.stacked ? 'Side by side' : 'One above the other', () {
                      setState(() => Multi.i.stacked = !Multi.i.stacked);
                      SharedPreferences.getInstance().then((p) => p.setBool('multi_stacked', Multi.i.stacked));
                    }),
                  ],
                ]),
              ),
            ),
          if (chrome)
            Positioned(
              right: 12,
              bottom: 12,
              child: Container(
                padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
                decoration: BoxDecoration(color: const Color(0xB3000000), borderRadius: BorderRadius.circular(18)),
                child: Text(
                  big != null ? 'Double tap: back to all' : 'Tap: its sound · Double tap: big · Hold: reload or take out',
                  style: const TextStyle(fontSize: 12, color: Colors.white70, fontWeight: FontWeight.w600),
                ),
              ),
            ),
        ]),
      ),
    );
  }
}

/// An add-on's event by its name: the catalog's, else its title or description, else its page asked for it.
class EventName extends StatelessWidget {
  final Preview p;
  const EventName(this.p, {super.key});

  static final Map<String, Future<String>> _asked = {};

  static String _own(Map<String, dynamic> raw) {
    for (final k in const ['name', 'title', 'description']) {
      final v = '${raw[k] ?? ''}'.replaceAll('\n', ' ').trim();
      if (v.isNotEmpty) return v;
    }
    return '';
  }

  @override
  Widget build(BuildContext context) {
    final own = _own(p.raw);
    if (own.isNotEmpty) return Text(own, maxLines: 2, overflow: TextOverflow.ellipsis);
    final f = _asked['${p.type}|${p.id}'] ??= meta(Store.i.addons, p.type, p.id).then((m) => m == null ? '' : _own(m.raw)).catchError((_) => '');
    return FutureBuilder<String>(
      future: f,
      builder: (c, s) => Text(
        (s.data ?? '').isNotEmpty ? s.data! : (s.connectionState == ConnectionState.done ? 'An event' : 'Finding its name…'),
        maxLines: 2,
        overflow: TextOverflow.ellipsis,
        style: (s.data ?? '').isEmpty ? const TextStyle(color: Ink2.soft) : null,
      ),
    );
  }
}


/// Add a channel to Live TV's Multi: two tabs, Find a channel and Sports.
class _LivePick extends StatefulWidget {
  const _LivePick();
  @override
  State<_LivePick> createState() => _LivePickState();
}

class _LivePickState extends State<_LivePick> {
  String q = '';
  final Map<String, Future<List<Feed>>> _feeds = {};

  @override
  Widget build(BuildContext context) {
    return DefaultTabController(
      length: 2,
      child: Column(children: [
        const Padding(padding: EdgeInsets.fromLTRB(18, 14, 18, 4), child: Align(alignment: Alignment.centerLeft, child: Text('Add a channel', style: TextStyle(fontSize: 20, fontWeight: FontWeight.w700)))),
        TabBar(indicatorColor: Ink2.accent, labelColor: Colors.white, unselectedLabelColor: Colors.white54, tabs: [Tab(text: 'Find channel'), Tab(text: 'Sports')]),
        Expanded(child: TabBarView(children: [_channels(), _sports()])),
      ]),
    );
  }

  Widget _channels() {
    final w = q.trim().toLowerCase();
    final all = Live.i.all;
    final shown = <Channel>[];
    for (final c in all) {
      if (w.isNotEmpty && !c.name.toLowerCase().contains(w)) continue;
      shown.add(c);
      if (shown.length >= 400) break;
    }
    return Column(children: [
      Padding(
        padding: const EdgeInsets.fromLTRB(14, 10, 14, 6),
        child: TextField(
          autofocus: false,
          onChanged: (v) => setState(() => q = v),
          decoration: InputDecoration(
            hintText: 'Name of the channel',
            prefixIcon: const Icon(Icons.search_rounded),
            isDense: true,
            filled: true,
            fillColor: Colors.white10,
            border: OutlineInputBorder(borderRadius: BorderRadius.circular(14), borderSide: BorderSide.none),
          ),
        ),
      ),
      Expanded(
        child: ListView.builder(
          itemCount: shown.length,
          itemBuilder: (c, i) => ListTile(
            dense: true,
            title: Text(shown[i].name, maxLines: 1, overflow: TextOverflow.ellipsis),
            subtitle: shown[i].group.isEmpty ? null : Text(shown[i].group, maxLines: 1, style: const TextStyle(color: Ink2.soft)),
            trailing: Icon(Icons.add_rounded, color: Ink2.accent),
            onTap: () => Navigator.pop(context, (shown[i], shown[i].name)),
          ),
        ),
      ),
    ]);
  }

  Widget _sports() {
    final games = Sports.i.today.where((g) => g.live && g.home.isNotEmpty).toList();
    if (games.isEmpty) return const Center(child: Text('No game on right now.', style: TextStyle(color: Ink2.soft)));
    return ListView(children: [
      for (final g in games) ...[
        ListTile(
          leading: SizedBox(width: 62 + GameMinute.room, child: Row(children: [GameMinute(g.clock), TeamBadge(g.awayLogo, size: 28), const SizedBox(width: 6), TeamBadge(g.homeLogo, size: 28)])),
          title: Text('${g.away} ${g.awayScore}  vs  ${g.home} ${g.homeScore}', maxLines: 2, style: const TextStyle(fontWeight: FontWeight.w600)),
          subtitle: Text(g.league, style: const TextStyle(color: Ink2.soft)),
        ),
        FutureBuilder<List<Feed>>(
          future: _feeds[g.id] ??= Finder.i.cardFeeds(g),
          builder: (c, snap) {
            final f = (snap.data ?? const <Feed>[]).take(4).toList();
            if (snap.connectionState != ConnectionState.done) return const Padding(padding: EdgeInsets.all(12), child: Center(child: SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2))));
            if (f.isEmpty) return const Padding(padding: EdgeInsets.fromLTRB(20, 0, 20, 10), child: Text('No channel of yours carries it.', style: TextStyle(color: Ink2.soft)));
            final chans = Finder.i.channels;
            return Column(children: [
              for (final x in f)
                if (x.index.isNotEmpty && x.index.first < chans.length)
                  ListTile(
                    dense: true,
                    contentPadding: const EdgeInsets.only(left: 36, right: 16),
                    title: Text(x.name, maxLines: 1, overflow: TextOverflow.ellipsis),
                    trailing: Icon(Icons.add_rounded, color: Ink2.accent),
                    onTap: () => Navigator.pop(context, (chans[x.index.first], '${g.away} vs ${g.home}')),
                  ),
            ]);
          },
        ),
      ],
    ]);
  }
}
