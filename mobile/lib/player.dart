import 'dart:async';
import 'lights.dart';
import 'loading_face.dart';
import 'dart:io';

import 'package:flutter/gestures.dart' show GestureBinding;
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:media_kit/media_kit.dart';
import 'package:media_kit_video/media_kit_video.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'sync.dart';
import 'multi.dart';
import 'addons.dart';
import 'addon_events.dart';
import 'downloads.dart';
import 'party.dart';
import 'play_log.dart';
import 'play_prefs.dart';
import 'player_panels.dart';
import 'problems.dart';
import 'prefs.dart';
import 'seen.dart';
import 'skips.dart';
import 'stall.dart';
import 'store.dart';
import 'iptv_link.dart';
import 'player_settings.dart';
import 'sub_look.dart';
import 'scrub_preview.dart';
import 'cast_remote.dart' show CastNow, CastSub;
import 'dl_pos.dart';
import 'mini_player.dart';
import 'tv_send.dart';
import 'ui.dart';
import 'net_image.dart';

/// The film player: sideways, the title at the bottom left, the line across, the buttons in a bar under it;
/// Subtitles (by language, from the file and your add-ons, with delay), Audio, Sources, Episodes and Next.
class PlayerPage extends StatefulWidget {
  final Preview title;
  final String videoId, what;
  final List<Source> sources;
  final int startMs;
  final Episode? ep;
  /// The series, when the page that opened it has it already (for Episodes and Next).
  final Meta? meta;
  /// A Live TV channel: no time line, nothing kept for Continue watching.
  final bool live;
  /// A Live TV channel's copies (FHD, HD, SD…): the first [variants] sources, one each, to choose in Resolution.
  final int variants;
  /// The last live thing played (an add-on's game): its link and headers, so the game's page it was opened from
  /// goes on playing it in its preview after Back (the owner, 2026-12-21). In memory only.
  static ({String url, Map<String, String> headers})? lastLive;
  const PlayerPage(
      {super.key, required this.title, required this.videoId, required this.sources, this.what = '', this.startMs = 0, this.ep, this.meta, this.live = false, this.variants = 0});
  @override
  State<PlayerPage> createState() => _PlayerPageState();
}

enum _Panel { none, subs, audio, sources, episodes, speed, resolution, more }

class _PlayerPageState extends State<PlayerPage> {
  /// Players open now: one opening the next episode keeps the screen sideways.
  static int _players = 0;

  late final Player player = Player(configuration: const PlayerConfiguration(bufferSize: 64 * 1024 * 1024, logLevel: MPVLogLevel.info));
  /// The player's last few warnings, kept for a downloaded file that won't start (said under the reason).
  final List<String> _said = [];
  /// How far a downloaded file got, with the time of each step.
  final List<String> _steps = [];
  // something live: a fixed picture size (the owner's iPad, 2026-12-06: an add-on's game gave only its sound, the
  // picture a thin line, its size never reaching the picture); a film keeps its own
  late final VideoController video = VideoController(player,
      configuration: _liveLike ? const VideoControllerConfiguration(width: 1920, height: 1080) : const VideoControllerConfiguration());
  int at = 0;

  /// Left with the back key: on in the small window when it closes.
  final bool _toMini = false;
  /// Why a downloaded file won't play, in plain words, shown in place of Loading.
  String? _why;
  bool shown = true, ready = false, locked = false, playing = false, phone = true, askingSubs = true, buffering = true;

  /// The volume chosen here, 0 to 100, and whether its slider is open (the phone only, not the TV: owner, 2026-12-02).
  double _vol = 100;
  /// "…" opened: its few buttons along the bar itself, no panel (owner, 2026-12-03).
  bool _moreOpen = false;
  Timer? hide;
  Duration pos = Duration.zero, dur = Duration.zero, buffered = Duration.zero;
  BoxFit fit = BoxFit.contain;
  _Panel panel = _Panel.none;
  double subDelay = 0;
  int subSize = 1;
  List<SubFile> files = [];
  Meta? info;
  final subs = <StreamSubscription>[];
  DateTime lastSave = DateTime.now();
  /// This player in a watch party (films and episodes, not Live TV).
  PartyLink? _party;

  /// The source played last time, marked in Sources (play_prefs.dart).
  int _lastSrc = -1;

  @override
  void initState() {
    super.initState();
    if (!widget.live) PlayPrefs.lastIndex(widget.title.id, widget.videoId, widget.sources).then((k) {
      if (mounted) setState(() => _lastSrc = k);
    });
    _players++;
    filmsOpen++;
    playersOpen++;
    // another player: the small window stops
    MiniPlay.i.close();
    SystemChrome.setEnabledSystemUIMode(SystemUiMode.immersiveSticky);
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!mounted) return;
      // a film or an episode turns sideways as it opens (owner, 2026-11-30); a channel stays as the screen is
      if (!widget.live && phone && !turnedByHand) {
        SystemChrome.setPreferredOrientations([DeviceOrientation.landscapeLeft, DeviceOrientation.landscapeRight]);
      } else {
        keepTurnThenFollow(context);
      }
    });
    info = widget.meta;
    Multi.i.addListener(_multi);
    subs.add(player.stream.position.listen((p) {
      pos = p;
      _checkSkip(p);
      // also near the end with the controls hidden: the Up next card is drawn as the time comes (the owner,
      // 2026-12-24: at 10, 20 or 30 s it never showed)
      if (mounted && ((shown && panel == _Panel.none) || _nearEnd(p))) setState(() {});
      if (DateTime.now().difference(lastSave).inSeconds >= 10) _save();
      _readyNext(p);
      // two seconds in, once: still not in the preferred language (the file's own first one won)? set again
      if (!_audioChecked && p.inSeconds >= 2) {
        _audioChecked = true;
        _audioSet = false;
        _prefer();
      }
    }));
    subs.add(player.stream.duration.listen((d) {
      setState(() => dur = d);
      // a live window's tiny length: a live game the add-on calls a film; watched for stalls from now
      if (_liveLike) _watchStalls();
      _shortClip(d);
      _fileOrLive(d);
    }));
    subs.add(player.stream.buffer.listen((b) => buffered = b));
    subs.add(player.stream.playing.listen((p) {
      setState(() => playing = p);
      // the room's lights (Settings → Lights): up a little in a pause, once it's one, not a jump's moment
      _litPause?.cancel();
      if (p) {
        unawaited(Lights.i.playing(this, film: !_liveLike));
      } else {
        _litPause = Timer(const Duration(milliseconds: 1500), () {
          if (mounted && ready && !player.state.playing && !player.state.completed) Lights.i.paused(this);
        });
      }
    }));
    subs.add(player.stream.tracks.listen((_) {
      _prefer();
      if (mounted) setState(() {});
    }));
    // the end: the next episode, when set so (Settings → Movies)
    subs.add(player.stream.completed.listen((done) {
      final n = _nextEp;
      if (!done || !mounted || !AppPrefs.i.autoNext || n == null || noNext) return;
      // episodes on their own with nothing touched: stopped here, asked (someone asleep: the owner, 2026-12-07)
      final after = AppPrefs.i.stillAfter;
      if (after > 0 && _inRow >= after) {
        setState(() => stillNext = n);
        return;
      }
      _inRow++;
      _play(n);
    }));
    GestureBinding.instance.pointerRouter.addGlobalRoute(_touched);
    // "Loading" till a picture shows (a channel opened, a resolution changed), and while it waits for more
    subs.add(player.stream.buffering.listen((b) {
      if (b && player.state.playing) PlayLog.i.loading();
      if (!b && ready) PlayLog.i.playing();
      if (mounted) setState(() => buffering = b);
    }));
    subs.add(player.stream.width.listen((w) {
      _hasPicture = (w ?? 0) > 0;
      _showWhenOk();
    }));
    subs.add(player.stream.position.listen((p) {
      if (!ready && p > const Duration(milliseconds: 600) && mounted && _lenFine) {
        PlayLog.i.playing();
        setState(() => ready = true);
      }
    }));
    subs.add(player.stream.log.listen((l) {
      if (!_local) return;
      // no links and no paths on screen
      final t = '${l.prefix}: ${l.text}'.replaceAll(RegExp(r'\S*://\S*'), '').replaceAll(RegExp(r'/\S+'), '').replaceAll(RegExp(r'\s+'), ' ').trim();
      if (t.length > 4) {
        _said.add(t.length > 110 ? t.substring(0, 110) : t);
        if (_said.length > 9) _said.removeAt(0);
      }
    }));
    subs.add(player.stream.error.listen((e) {
      Problems.i.note('player', e);
      // a file on this phone: no other source to go to, so the reason is said, not Loading for ever
      if (_local) {
        if (!_asFile && !_hasPicture) {
          _asFile = true;
          _open(pos.inMilliseconds);
          return;
        }
        if (mounted && !_hasPicture) setState(() => _why = "The phone couldn't open this file. It may be in a format the phone can't play.");
        return;
      }
      // a live game: mpv says "error" for a bad piece now and then (a segment, a track) while the game goes on;
      // given up only if it really stopped (the owner, 2026-12-14: a flash of the game, then "didn't start")
      if (_liveLike) {
        final was = at, p0 = player.state.position;
        Future.delayed(const Duration(milliseconds: 2500), () {
          if (!mounted || at != was) return;
          if (_hasPicture && player.state.position > p0) return;
          if (_handPicked()) return;
          _next();
        });
        return;
      }
      if (_handPicked()) return;
      _next();
    }));
    _open(widget.startMs);
    if (!widget.live) _watchFilm();
    // a live thing, an add-on's live game too (the owner's iPad, 2026-12-06: an add-on's game stopped on a still
    // picture until moved on or paused and played): a still picture opens again by itself, as Reload does
    if (_liveLike) _watchStalls();
    _later();
    _extras();
    // the intro, recap and outro, when known (Settings → Movies → Player → Skip)
    if (!widget.live && PlayPrefs.i.skipMode != 2) {
      Skips.of(widget.videoId).then((l) {
        if (mounted) skips = l;
      });
    }
    Seen.i.load();
    if (!widget.live) {
      final t = widget.title;
      _party = PartyLink(
        videoId: widget.videoId,
        what: {
          'title': {'id': t.id, 'type': t.type, 'name': t.name, 'poster': t.poster, 'background': t.background, 'logo': t.logo},
          'line': widget.ep != null ? 'S${widget.ep!.season} E${widget.ep!.episode}' : widget.what,
        },
        position: () => player.state.position,
        playing: () => player.state.playing,
        apply: (p, on) {
          if ((player.state.position - p).inMilliseconds.abs() > 2500) player.seek(p);
          on ? player.play() : player.pause();
        },
        moveTo: (v) {
          final e = firstOr(info?.episodes ?? const <Episode>[], (x) => x.id == v);
          if (e != null && mounted) _play(e);
        },
      );
      Party.i.attach(_party);
      Party.i.addListener(_partyChanged);
    }
  }

  void _partyChanged() {
    if (mounted) setState(() {});
  }

  /// The player's own jumps and play/pause, told to a watch party.
  void _seek(Duration d) {
    PlayLog.i.moved();
    player.seek(d);
    Party.i.acted();
  }

  void _toggle() {
    final w = _stall;
    w != null ? w.toggle() : player.playOrPause();
    Party.i.acted();
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    phone = MediaQuery.sizeOf(context).shortestSide < 600;
  }

  /// The add-ons' subtitles, the series' episodes, the size chosen last time.
  Future<void> _extras() async {
    final p = await SharedPreferences.getInstance();
    subSize = p.getInt('sub_size') ?? 1;
    if (!widget.live) {
      subtitlesFor(Store.i.addons, widget.title.type, widget.videoId).then((l) {
        if (!mounted) return;
        setState(() {
          files = l;
          askingSubs = false;
        });
        _prefer();
      });
      // a film: its details for how long it runs (a source far shorter is a clip)
      if (info == null && widget.title.type == 'movie' && widget.title.runtime.isEmpty && widget.title.id.startsWith('tt')) {
        meta(Store.i.addons, 'movie', widget.title.id).then((m) {
          if (!mounted || m == null) return;
          info = m;
          if (dur > Duration.zero && pos.inSeconds < 60) {
            _lenChecked.remove(at);
            _shortClip(dur);
          }
        });
      }
      if (info == null && widget.title.type == 'series' && !widget.title.id.startsWith('iptv:')) {
        meta(Store.i.addons, 'series', widget.title.id).then((m) {
          if (mounted) setState(() => info = m);
        });
      }
    } else {
      askingSubs = false;
    }
    if (mounted) setState(() {});
  }

  void _open(int startMs) {
    if (mounted) {
      setState(() {
        ready = false;
        buffering = true;
      });
    }
    final s = widget.sources[at];
    unawaited(Lights.i.playing(this, film: !_liveLike));
    if (!_local) PlayLog.i.asked(widget.live ? 'channel' : _liveLike ? 'event' : 'film', widget.live ? '' : s.addon, s.url);
    _hasPicture = false;
    _stall?.opened();
    // no picture in 20 s: the next source, the best after it (the owner, 2026-12-03: a locked one, "Upgrade to
    // Premium", loaded for ever and the next was never tried)
    _noPicture?.cancel();
    final tried = at;
    _noPicture = Timer(const Duration(seconds: 20), () {
      if (!mounted || at != tried || _hasPicture) return;
      if (_local) {
        if (!_asFile) {
          _asFile = true;
          _open(pos.inMilliseconds);
          return;
        }
        setState(() => _why ??= "Lumen couldn't start this file. You can still watch it from the Files app (On My iPhone → Lumen → Downloads).");
        return;
      }
      if (_handPicked()) return;
      _next();
    });
    // silent till its length shows it's the title, not a clip (8 s at most: one that never says its length plays)
    if (!_lenFine) {
      player.setVolume(0);
      final was = at;
      Future.delayed(const Duration(seconds: 8), () {
        if (mounted && at == was && _lenOk != at) _lenGood();
      });
    }
    // asked once more bare, as the computer asks (it plays these): an add-on's own headers turned some live
    // links away on the phone (the owner, 2026-12-03)
    final heads = _bare.contains(at) ? const <String, String>{} : s.headers;
    if (_local) {
      // a downloaded file: looked at first, so a missing or broken one says so
      _why = null;
      final t0 = DateTime.now();
      void step(String w) => _steps.add('${DateTime.now().difference(t0).inMilliseconds} ms: $w');
      step(_asFile ? 'as a file' : 'as a link');
      fileTrouble(s.url).then((t) {
        if (!mounted) return;
        step('file looked at');
        if (t != null) return setState(() => _why = t);
        // given as a link from the phone itself (as a file it never started); the file itself if that fails
        (_asFile ? Future.value(s.url) : LocalServe.link(s.url).catchError((_) => s.url)).then((u) {
          step(u.startsWith('http') ? 'link made' : 'file path');
          return _langsFirst().whenComplete(() {
            step('opening');
            player.open(Media(u, start: Duration(milliseconds: startMs))).then((_) => step('opened'), onError: (_) => step('open failed'));
          });
        });
      });
      return;
    }
    _langsFirst().whenComplete(() => player.open(Media(s.url, httpHeaders: heads, start: Duration(milliseconds: startMs))));
    if (_liveLike) PlayerPage.lastLive = (url: s.url, headers: heads);
    // games and live things only, not a film (the owner, 2026-12-13)
    if (_liveLike) autoPip.arm(s.url, headers: heads, player: player);
  }

  // swiping home: the film or game goes on in iOS's small window, and back here at its second (the owner, 2026-12-13)
  // Lumen's own player waits silent meanwhile (a film paused), so coming back is at once, not loaded again (the
  // owner, 2026-12-13)
  late final autoPip = AutoPip(away: () {
    player.setVolume(0);
    if (!widget.live) {
      _stall?.userPaused = true;
      player.pause();
    }
  }, back: (pos) {
    if (!mounted) return;
    if (!widget.live) {
      _stall?.userPaused = false;
      if (pos > 0) player.seek(Duration(milliseconds: (pos * 1000).round()));
      player.play();
    }
    // its sound back (the owner, 2026-12-13: back from the small window, no sound)
    player.setVolume(_lenFine ? _vol : 0);
    soundBack(player);
  });

  bool get _local => widget.sources[at].url.startsWith('/');

  /// Where another source starts: where this one was, for a film; for something live, its live edge (the owner,
  /// 2026-12-05: a live game's other sources, picked by hand, were asked to start 20 minutes in, and never played).
  int get _from => _liveLike ? 0 : pos.inMilliseconds;

  String _seen() {
    final st = player.state;
    String codecs(List<dynamic> l) => l.map((t) => t.codec).whereType<String>().toSet().join(', ');
    final v = codecs(st.tracks.video), a = codecs(st.tracks.audio);
    return [
      'Picture: ${v.isEmpty ? 'none found' : v}${st.width != null ? ' ${st.width}×${st.height}' : ''}',
      'Sound: ${a.isEmpty ? 'none found' : a}',
      'Length: ${st.duration.inMinutes} min · at ${st.position.inSeconds} s',
      ..._steps,
      ..._said,
    ].join('\n');
  }
  /// The downloaded file opened as a file, after the link from the phone itself failed.
  bool _asFile = false;

  /// The three preferred sound languages told to mpv before the file opens, so it starts in the first the
  /// film has (set afterwards, the film's own first track could win: English chosen, French played).
  Future<void> _langsFirst() async {
    final want = _audioWants;
    final p = player.platform;
    if (p is! NativePlayer) return;
    // a film or an episode: its tracks read for half a second, not ffmpeg's five, so its first picture comes
    // sooner (the owner, 2026-12-22: "que cargue todo más rápido", as on the PC); a channel keeps its own way
    if (!widget.live) {
      try {
        await p.setProperty('demuxer-lavf-analyzeduration', '0.5');
      } catch (_) {}
    }
    if (want.isEmpty || widget.live) return;
    try {
      await p.setProperty('alang', {for (final w in want) ...langCodes(w)}.join(','));
    } catch (_) {}
  }

  // ---- a source far shorter than the title: a clip ("no stream"), not the film ----------------------

  final Set<int> _lenChecked = {};
  /// The source whose length was found right (not a clip); till then its picture stays under Loading, silent.
  int _lenOk = -1;
  bool _hasPicture = false;
  Timer? _noPicture;
  /// The sources asked again without their add-on's headers.
  final Set<int> _bare = {};
  bool get _lenFine => _liveLike || widget.sources.length < 2 || _lenOk == at;

  /// A live thing: a channel, or an add-on's event (not a film or a series). A live stream reports a short length
  /// (its window), and was taken for a clip: source after source was skipped, down to the premium one at the end
  /// (the owner, 2026-12-05).
  bool get _liveLike => widget.live || !const {'movie', 'series', 'anime'}.contains(widget.title.type) || widget.title.looksLive || _tinyLen;

  /// A length under 15 s: a live stream's window, not a film nor a clip (the owner, 2026-12-05: a live game
  /// the add-on calls a "movie" said 0:01, was taken for a clip and skipped to the next source, a "Tip").
  /// A plain file of a few seconds is not live: a debrid's "not cached yet" clip (the owner, 2026-12-22: an
  /// 8-second one played as if live, with Multi on it). Only a stream's window (HLS, TS, DASH) is.
  bool get _tinyLen => dur > Duration.zero && dur < const Duration(seconds: 15) && _fileAt != at;

  /// The source [at] that mpv read as a plain file, not a stream's window.
  int _fileAt = -1;

  /// A tiny length: what mpv opened it as says a file (then a clip, skipped) or a live window (stays).
  Future<void> _fileOrLive(Duration d) async {
    if (d <= Duration.zero || d >= const Duration(seconds: 15) || _fileAt == at || widget.live) return;
    final p = player.platform, was = at;
    if (p is! NativePlayer) return;
    final f = await p.getProperty('file-format').catchError((_) => '');
    if (!mounted || at != was || f.isEmpty || RegExp('hls|applehttp|mpegts|dash').hasMatch(f)) return;
    _fileAt = was;
    _lenChecked.remove(was);
    _shortClip(dur);
    if (mounted) setState(() {});
  }

  void _showWhenOk() {
    if (!_hasPicture || ready || !mounted || !_lenFine) return;
    PlayLog.i.playing();
    setState(() => ready = true);
    if (!widget.live && !_local) PlayPrefs.played(widget.title.id, widget.sources[at].addon, video: widget.videoId, source: widget.sources[at]);
  }

  void _lenGood() {
    _lenOk = at;
    player.setVolume(_vol);
    _showWhenOk();
  }

  static int _runtimeMin(String r) {
    final h = RegExp(r'(\d+)\s*h').firstMatch(r), m = RegExp(r'(\d+)\s*m').firstMatch(r);
    var mins = (int.tryParse(h?.group(1) ?? '') ?? 0) * 60 + (int.tryParse(m?.group(1) ?? '') ?? 0);
    if (mins == 0) mins = int.tryParse(r.trim()) ?? 0;
    return mins;
  }

  /// Its length known: a film under 5 minutes, an episode under 90 seconds, or under 40% of what the title runs,
  /// is a clip, not it: the next source plays by itself (owner, 2026-12-01: a 30-second "no stream").
  void _shortClip(Duration d) {
    if (_liveLike || d <= Duration.zero || widget.sources.length < 2) return;
    if (!_lenChecked.add(at)) {
      if (_lenOk != at) _lenGood();
      return;
    }
    final film = widget.title.type != 'series';
    final expect = _runtimeMin((info?.runtime ?? '').isNotEmpty ? info!.runtime : widget.title.runtime);
    final clip = d < (film ? const Duration(minutes: 5) : const Duration(seconds: 90)) || (expect > 0 && d.inSeconds < expect * 60 * 0.4);
    if (!clip) return _lenGood();
    int? next;
    for (var k = 1; k < widget.sources.length && next == null; k++) {
      final i = (at + k) % widget.sources.length;
      if (!_lenChecked.contains(i) && !widget.sources[i].unplayable) next = i;
    }
    if (next == null || !mounted) return _lenGood();
    // quietly: the clip never shown, the right one in its place (owner, 2026-12-01)
    at = next;
    _open(widget.startMs);
  }

  /// The source picked by hand ([at] when it is), so a failure says so instead of moving on by itself.
  int _picked = -1;

  /// A source picked by hand that won't play: said, and it stays there for another to be picked (moving on by
  /// itself looked as if the pick did nothing: the owner, 2026-12-05).
  bool _handPicked() {
    if (_picked != at || !mounted) return false;
    _picked = -1;
    PlayLog.i.gaveUp();
    ScaffoldMessenger.maybeOf(context)?.showSnackBar(_small(Text("That source didn't start. Open Sources and pick another.")));
    return true;
  }

  /// This source failed: the next one, from where it was.
  void _next() {
    // a source sent with headers: once more without them, then the next
    if (widget.sources[at].headers.isNotEmpty && _bare.add(at)) {
      _open(_from);
      return;
    }
    PlayLog.i.gaveUp();
    if (at + 1 >= widget.sources.length) return;
    // never onto a locked one (premium) by itself: it can't play
    if (widget.sources[at + 1].unplayable) return;
    at++;
    _open(_from);
  }

  void _save() {
    lastSave = DateTime.now();
    if (widget.live || dur.inMilliseconds <= 0) return;
    final t = widget.title;
    // not a film or a series (a live channel or event from an add-on), or from an add-on kept out of it: not
    // in Continue watching (the owner, 2026-12-03)
    if (t.type != 'movie' && t.type != 'series' && t.type != 'anime') return;
    // a download (on this device or a drive): never in Continue watching (the owner, 2026-12-05); an episode still
    // marked as seen
    if (_local) {
      if (t.type == 'series') Seen.i.note(widget.videoId, pos.inMilliseconds, dur.inMilliseconds);
      // where it was left, kept for the download itself, offline too (the owner, 2026-12-10)
      DlPos.keep(widget.videoId.isEmpty ? t.id : widget.videoId, pos.inMilliseconds, dur.inMilliseconds);
      return;
    }
    final from = widget.sources[at].addon;
    if (Store.i.addons.any((a) => a.name == from && AppPrefs.i.noResume.contains(a.url))) return;
    // the source it's really playing from (changed by hand, or past a clip), for Continue watching next time
    if (ready && pos.inSeconds >= 20) PlayPrefs.played(t.id, widget.sources[at].addon, video: widget.videoId, source: widget.sources[at]);
    if (t.type == 'series') Seen.i.note(widget.videoId, pos.inMilliseconds, dur.inMilliseconds);
    // only a few seconds in (opened, then left): what Continue watching had stays (owner, 2026-12-01: a film
    // opened again from Movies and left at once fell off the row)
    final had = Store.i.progress[t.id];
    if (had != null && pos.inSeconds < 30 && (had.videoId != widget.videoId || had.posMs > pos.inMilliseconds)) return;
    final done = pos.inMilliseconds > dur.inMilliseconds * 0.92;
    final n = done && t.type == 'series' ? _nextEp : null;
    // done with an episode: the next one waits in Continue watching, from its start (owner, 2026-12-01)
    Store.i.save(n != null
        ? Progress(metaId: t.id, type: t.type, videoId: n.id, name: t.name, poster: t.poster, what: 'S${n.season} E${n.episode}', posMs: 0, durMs: 0)
        : Progress(
            metaId: t.id, type: t.type, videoId: widget.videoId, name: t.name, poster: t.poster, what: widget.what, posMs: pos.inMilliseconds, durMs: dur.inMilliseconds, src: PlayPrefs.srcOf(widget.sources[at])));
  }

  /// The "still watching?" card put away: this episode at its end, paused, its controls up.
  void _stillAway() {
    _inRow = 0;
    setState(() {
      stillNext = null;
      shown = true;
    });
    final d = player.state.duration;
    if (d > const Duration(seconds: 5)) unawaited(player.seek(d - const Duration(seconds: 3)).then((_) => player.pause()));
    _later();
  }

  void _later() {
    hide?.cancel();
    hide = Timer(const Duration(seconds: 4), () {
      if (mounted && playing && panel == _Panel.none) setState(() => shown = false);
    });
  }

  void _tap() {
    if (panel != _Panel.none) return;
    setState(() => shown = !shown);
    if (shown) _later();
  }

  void _show(_Panel p) {
    hide?.cancel();
    setState(() => panel = p);
    if (p == _Panel.sources) _widen();
  }

  /// A game from an add-on: the same game's events in the other add-ons, their sources added under each one's
  /// name (the owner, 2026-12-21, as on the TV). Asked again next time when none came.
  bool _widening = false;
  static String? _widenedFor;

  bool get _fromGame {
    final p = AddonEvents.i.playing;
    return p != null && _liveLike && p.events.any((e) => e.$2.id == widget.title.id);
  }

  void _widen() {
    final p = AddonEvents.i.playing;
    if (p == null || !_fromGame || _widening) return;
    final key = '${widget.title.id}|${p.game.home}|${p.game.away}';
    if (_widenedFor == key) return;
    _widening = true;
    () async {
      final more = <Source>[];
      try {
        final evs = [for (final e in p.events) if (e.$2.id != widget.title.id) e];
        // asked again too: an add-on that answered late on the game's page
        for (final e in await AddonEvents.i.forGame(p.game).timeout(const Duration(seconds: 12), onTimeout: () => const [])) {
          if (e.$2.id != widget.title.id && !evs.any((x) => x.$1.url == e.$1.url && x.$2.id == e.$2.id)) evs.add(e);
        }
        final had = {for (final s in widget.sources) s.url};
        await Future.wait([
          for (final e in evs)
            sources(Store.i.addons, e.$2.type, e.$2.id).timeout(const Duration(seconds: 15), onTimeout: () => const <Source>[]).then((l) {
              for (final s in l) {
                if (s.url.isEmpty || !had.add(s.url)) continue;
                // under the listing add-on's name, so its chip says which of the game's events it is
                more.add(Source(e.$1.name, {
                  'name': s.name,
                  'title': s.title,
                  'url': s.url,
                  'behaviorHints': {'proxyHeaders': {'request': s.headers}, if (s.filename.isNotEmpty) 'filename': s.filename},
                }));
              }
            }, onError: (_) {}),
        ]);
      } catch (_) {}
      _widening = false;
      if (!mounted || more.isEmpty) return;
      _widenedFor = key;
      try {
        setState(() => widget.sources.addAll(more));
      } on UnsupportedError {
        // a fixed list: left as it is
      }
    }();
  }

  void _close() {
    setState(() => panel = _Panel.none);
    _later();
  }

  Timer? _litPause;

  @override
  void dispose() {
    _litPause?.cancel();
    Lights.i.over(this);
    PlayLog.i.left();
    _noPicture?.cancel();
    _save();
    hide?.cancel();
    _delayHide?.cancel();
    _nextTick?.cancel();
    _stall?.stop();
    _filmTick?.cancel();
    // the copy waiting for iOS's small window goes with the player (the owner, 2026-12-15: a game backed out of
    // came up in the small window once Lumen was put away)
    autoPip.dispose();
    if (_party != null) {
      Party.i.detach(_party!);
      Party.i.removeListener(_partyChanged);
    }
    for (final s in subs) {
      s.cancel();
    }
    Multi.i.removeListener(_multi);
    GestureBinding.instance.pointerRouter.removeGlobalRoute(_touched);
    // closed with the back key while it plays: on in the small window, else stopped
    // not over a game's page, whose own picture is already on (the owner, 2026-12-13: the game twice)
    // games and live things only; a film closes (the owner, 2026-12-13)
    if (_toMini && !locked && _liveLike && playersOpen <= 1 && (player.state.playing || player.state.buffering) && Multi.i.items.isEmpty) {
      final w = widget;
      MiniPlay.i.show(
        p: player,
        v: video,
        title: w.what.isEmpty ? w.title.name : '${w.title.name} · ${w.what}',
        live: w.live,
        again: (at) => PlayerPage(
            title: w.title, videoId: w.videoId, sources: [w.sources[this.at], ...w.sources.where((x) => x != w.sources[this.at])],
            what: w.what, startMs: w.live ? 0 : at.inMilliseconds, ep: w.ep, meta: w.meta, live: w.live, variants: w.variants),
      );
    } else {
      player.dispose();
    }
    _players--;
    filmsOpen--;
    playersOpen--;
    // where it was left goes to the account now (the owner, 2026-12-07: a dozen episodes on the phone, the TV two
    // behind): episodes back to back kept the player open, when the phone never synced, and going to the background
    // the phone may stop before its sync is done
    Future.delayed(const Duration(seconds: 2), () => Account.i.sync());
    // Multi open over it keeps its own way of turning
    // back to a game's page: upright too, its picture on top (the owner, 2026-12-13: it stayed sideways)
    if (_players == 0 && playersOpen > 0 && phone && Multi.i.items.isEmpty) uprightOutsidePlayer();
    if (_players == 0 && playersOpen == 0) {
      SystemChrome.setEnabledSystemUIMode(SystemUiMode.edgeToEdge);
      // back upright on a phone, and kept so (it turned twice: upright, then free and sideways again);
      // an iPad turns as it's held
      SystemChrome.setPreferredOrientations(phone ? [DeviceOrientation.portraitUp] : DeviceOrientation.values);
    }
    super.dispose();
  }

  String _t(Duration d) {
    final h = d.inHours, m = d.inMinutes % 60, s = d.inSeconds % 60;
    String two(int v) => v.toString().padLeft(2, '0');
    return h > 0 ? '$h:${two(m)}:${two(s)}' : '${two(m)}:${two(s)}';
  }

  // ---- subtitles, audio ----------------------------------------------------------------------

  /// Every subtitle there is, less the languages taken off and past the most per language (Settings → Subtitles).
  List<SubPick> get _picks {
    final hide = SubLook.i.hiddenLangs, keep = SubLook.i.shownLangs, most = SubLook.i.perLang;
    final per = <String, int>{};
    // "Spanish" keeps Spanish (Latin America) too
    bool kept(String l) => keep.isEmpty ? !hide.contains(l) : keep.contains(l) || keep.contains(l.split(' (').first);
    return [
      for (final p in _allPicks)
        if (kept(p.lang) && (most <= 0 || (per[p.lang] = (per[p.lang] ?? 0) + 1) <= most)) p,
    ];
  }

  List<SubPick> get _allPicks {
    final l = <SubPick>[];
    var n = 0;
    for (final t in player.state.tracks.subtitle) {
      if (t.id == 'no' || t.id == 'auto') continue;
      n++;
      l.add(SubPick(langName(t.language), (t.title ?? '').isNotEmpty ? t.title! : 'Subtitle $n', 'In the file', t));
    }
    for (final f in files) {
      final lang = langName(f.lang);
      l.add(SubPick(lang, lang, f.addon, SubtitleTrack.uri(f.url, title: '${f.addon} · $lang', language: f.lang)));
    }
    return l;
  }

  /// Anime: its own Japanese sound first, not a dub (owner, 2026-12-01).
  bool get _anime {
    final id = widget.title.id;
    if (id.startsWith('kitsu:') || id.startsWith('mal:') || id.startsWith('anilist:') || id.startsWith('anidb:')) return true;
    final t = info ?? widget.title;
    final g = {for (final x in [...t.genres, ...widget.title.genres]) x.toLowerCase()};
    if (g.contains('anime')) return true;
    final country = '${t.raw['country'] ?? ''}'.toLowerCase();
    return g.contains('animation') && (country.contains('japan') || country.contains('jp'));
  }

  List<String> get _audioWants {
    final l = [AppPrefs.i.audioLang, AppPrefs.i.audioLang2, AppPrefs.i.audioLang3].where((x) => x.isNotEmpty).toList();
    if (_anime) return ['Japanese', ...l.where((x) => x != 'Japanese')];
    return l;
  }

  /// The sound and subtitles in the languages chosen in Settings, once each, when the film has them.
  bool _audioSet = false, _subsSet = false, _audioChecked = false;

  /// An add-on's subtitles put on while the film's own weren't known yet.
  bool _subsFromFile = false;

  void _prefer() {
    final a = AppPrefs.i.audioLang, t = AppPrefs.i.subLang;
    final audios = player.state.tracks.audio.where((x) => x.id != 'auto' && x.id != 'no').toList();
    if (!_audioSet && a.isNotEmpty && audios.isNotEmpty) {
      // the first of the three chosen languages the film has ("Spanish" takes Spanish (Latin America) too); a
      // track that doesn't say its language counts just after the first choice, so it isn't passed over for the
      // second (owner, 2026-12-01: English then Spanish wanted, Spanish played)
      String base(String s) => s.split(' (').first.toLowerCase();
      final wants = _audioWants;
      double rank(AudioTrack x) {
        final name = langName(x.language), title = (x.title ?? '').toLowerCase();
        for (var k = 0; k < wants.length; k++) {
          if (name == wants[k] || base(name) == base(wants[k]) || title.contains(base(wants[k]))) return k.toDouble();
        }
        final unknown = (x.language ?? '').isEmpty || x.language == 'und';
        return unknown ? 0.5 : 99;
      }
      AudioTrack? m;
      var best = 98.0;
      for (final x in audios) {
        final r = rank(x);
        if (r < best) {
          best = r;
          m = x;
        }
      }
      // an unknown one as the best: left as the file plays it
      if (best == 0.5) m = null;
      if (m != null) {
        _audioSet = true;
        if (player.state.track.audio.id != m.id) player.setAudioTrack(m);
      }
    }
    if (!_subsSet && t.isNotEmpty) {
      // the film's own (built in) first, always (the owner, 2026-12-07): a track saying the language, or naming it
      // in its title when it doesn't say
      final tl = t.split(' (').first.toLowerCase();
      final subsIn = player.state.tracks.subtitle
          .where((x) => x.id != 'auto' && x.id != 'no' && !x.uri && (langName(x.language) == t || ((x.language ?? '').isEmpty || x.language == 'und') && (x.title ?? '').toLowerCase().contains(tl)))
          .toList();
      final soundIn = langName(player.state.track.audio.language) == t;
      bool isForced(SubtitleTrack x) => '${x.title ?? ''}'.toLowerCase().contains('forced');
      // the sound already in that language: only the forced ones (signs, other tongues), when set so
      if (soundIn && SubLook.i.forced) {
        final f = subsIn.where(isForced).firstOrNull;
        _subsSet = true;
        if (f != null) player.setSubtitleTrack(f);
        return;
      }
      final m = subsIn.where((x) => !isForced(x)).firstOrNull ?? subsIn.firstOrNull;
      if (m != null) {
        _subsSet = true;
        player.setSubtitleTrack(m);
      } else if (!_subsFromFile) {
        // none built in (yet: the add-ons' often answer before the film says its own): an add-on's for now; a
        // built-in one found after still takes its place
        final f = files.where((x) => langName(x.lang) == t).firstOrNull;
        if (f != null) {
          _subsFromFile = true;
          player.setSubtitleTrack(SubtitleTrack.uri(f.url, title: '${f.addon} · $t', language: f.lang));
        }
      }
    }
  }

  Future<void> _delay(double d) async {
    setState(() => subDelay = double.parse(d.toStringAsFixed(2)));
    final p = player.platform;
    if (p is NativePlayer) await p.setProperty('sub-delay', subDelay.toStringAsFixed(2));
  }

  Future<void> _size(int s) async {
    setState(() => subSize = s);
    (await SharedPreferences.getInstance()).setInt('sub_size', s);
    await SubLook.i.put('sub_px', const [30.0, 40.0, 52.0][s.clamp(0, 2)]);
    if (mounted) setState(() {});
  }

  /// Night mode: loud and quiet evened out (mpv's compressor and level).
  bool night = false;
  /// The next-episode card closed by hand.
  bool noNext = false, nextShut = false;
  Future<void> _night() async {
    night = !night;
    final p = player.platform;
    if (p is NativePlayer) await p.setProperty('af', night ? 'lavfi=[acompressor=threshold=-24dB:ratio=6:makeup=8,dynaudnorm]' : '');
    if (mounted) setState(() {});
  }

  // ---- episodes ------------------------------------------------------------------------------

  Episode? get _nextEp {
    final m = info;
    if (m == null) return null;
    final eps = m.episodes.where((e) => e.season > 0).toList()..sort((a, b) => a.season != b.season ? a.season - b.season : a.episode - b.episode);
    final i = eps.indexWhere((e) => e.id == widget.videoId);
    return i >= 0 && i + 1 < eps.length ? eps[i + 1] : null;
  }

  Episode? get _prevEp {
    final m = info;
    if (m == null) return null;
    final eps = m.episodes.where((e) => e.season > 0).toList()..sort((a, b) => a.season != b.season ? a.season - b.season : a.episode - b.episode);
    final i = eps.indexWhere((e) => e.id == widget.videoId);
    return i > 0 ? eps[i - 1] : null;
  }

  // ---- skip intro / recap / outro --------------------------------------------------------------

  List<SkipPart> skips = const [];
  SkipPart? skipOn;
  final Set<String> _skipped = {};

  bool _nearEnd(Duration p) =>
      !widget.live && !nextShut && PlayPrefs.i.nextPrompt > 0 && dur.inSeconds > 60 && (dur - p).inSeconds <= PlayPrefs.i.nextPrompt + 1;

  void _checkSkip(Duration p) {
    if (skips.isEmpty) return;
    SkipPart? inside;
    for (final s in skips) {
      if (p >= s.from && p < s.to - const Duration(milliseconds: 1500)) inside = s;
    }
    if (inside != null && PlayPrefs.i.skipMode == 1) {
      if (_skipped.add('${inside.kind}${inside.from.inMilliseconds}')) {
        PlayLog.i.moved();
        player.seek(inside.to);
      }
      return;
    }
    if (inside != skipOn && mounted) setState(() => skipOn = inside);
  }

  // ---- the next episode asked for: a card for 5 s, Cancel stays on this one -------------------------

  Episode? asking;

  /// Episodes started by themselves in a row, nothing touched (across the players); and the one waiting on
  /// "Are you still watching?".
  static int _inRow = 0;
  Episode? stillNext;

  void _touched(PointerEvent e) {
    if (e is PointerDownEvent) _inRow = 0;
  }
  int askLeft = 5;
  Timer? _nextTick;
  /// A live channel's picture that stopped opens again by itself (stall.dart).
  StallWatch? _stall;

  /// A notice over the player, small (the owner, 2026-12-07: "Opening S2 E33…" was too big).
  static SnackBar _small(Text t, {Duration duration = const Duration(seconds: 3)}) => SnackBar(
        content: DefaultTextStyle.merge(style: const TextStyle(fontSize: 12.5, fontWeight: FontWeight.w600), child: t),
        duration: duration,
        width: 320,
        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 8),
      );

  /// This one into Multi, with its other sources to change to there, and Multi opened: this player closes then.
  void _toMulti(String label) {
    final s = widget.sources[at];
    var added = false;
    if (!Multi.i.has(s) && !Multi.i.hasGame(label)) {
      if (!Multi.i.toggle(s, label, Multi.maxFor(context), alts: widget.sources, type: widget.title.type, id: widget.videoId)) {
        ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text('Multi holds ${Multi.maxFor(context)} at once. Take one out first.')));
        return;
      }
      added = true;
    }
    _sent = (s.url, added);
    Multi.i.open();
  }

  /// Multi opened from this player's own key: the game this player put in, and whether it was put in just now.
  /// Back out of Multi comes back here, full screen, playing again; Multi holding nothing but that game, it's taken
  /// out (the owner, 2026-12-16: Multi pressed by mistake went back to the game's page, its pill left behind).
  (String, bool)? _sent;
  bool _underMulti = false;

  /// Multi opened over it: this player stops, its stream not left going on behind (the owner, 2026-12-06); opened
  /// from anywhere else, this player closes.
  void _multi() {
    if (!mounted) return;
    if (!Multi.i.showing) {
      if (!_underMulti) return;
      _underMulti = false;
      final sent = _sent;
      _sent = null;
      if (sent != null && sent.$2 && Multi.i.items.length == 1 && Multi.i.items.first.source.url == sent.$1) Multi.i.clear();
      _stall?.userPaused = false;
      // a stream Multi just closed may still be counted by its add-on a moment
      Future.delayed(Multi.settle, () {
        if (mounted && !Multi.i.showing) _open(_liveLike ? 0 : pos.inMilliseconds);
      });
      return;
    }
    if (_underMulti) return;
    _stall?.userPaused = true;
    player.stop();
    Multi.i.closedAt = DateTime.now();
    if (_sent != null) {
      _underMulti = true;
      return;
    }
    final r = ModalRoute.of(context);
    if (r != null && r.isActive) Navigator.of(context).removeRoute(r);
  }

  /// A film or episode stuck on Loading partway (the owner, 2026-12-10: 25 minutes in, it loaded for ever and
  /// had to be closed): playing, yet not a frame on in 20 seconds, it's opened again where it was; twice so and
  /// still stuck, the next source is tried there.
  Timer? _filmTick;
  Duration _filmLast = Duration.zero;
  int _filmStill = 0, _filmAgain = 0;

  void _watchFilm() {
    _filmTick?.cancel();
    _filmTick = Timer.periodic(const Duration(seconds: 1), (_) {
      if (!mounted) return;
      final s = player.state;
      // paused by the owner, not started yet (its own 20 s check is there), or at its end: left alone
      if (!s.playing || !ready || s.completed || dur.inMilliseconds <= 0) {
        _filmStill = 0;
        _filmLast = s.position;
        return;
      }
      if (s.position != _filmLast) {
        _filmLast = s.position;
        _filmStill = 0;
        _filmAgain = 0;
        return;
      }
      if (++_filmStill < 20) return;
      _filmStill = 0;
      final here = _filmLast.inMilliseconds;
      if (++_filmAgain <= 2 || widget.sources.length < 2) {
        _open(here);
      } else {
        _filmAgain = 0;
        PlayLog.i.gaveUp();
        at = (at + 1) % widget.sources.length;
        _open(here);
      }
    });
  }

  void _watchStalls() {
    if (_stall != null || !mounted) return;
    _stall = StallWatch(player, () => _open(0))..start();
  }

  void _askNext(Episode e) {
    _nextTick?.cancel();
    setState(() {
      asking = e;
      askLeft = 5;
      panel = _Panel.none;
    });
    _nextTick = Timer.periodic(const Duration(seconds: 1), (t) {
      if (!mounted) return t.cancel();
      if (askLeft <= 1) {
        t.cancel();
        final go = asking;
        setState(() => asking = null);
        if (go != null) _play(go);
        return;
      }
      setState(() => askLeft--);
    });
  }

  void _stayHere() {
    _nextTick?.cancel();
    setState(() => asking = null);
  }

  /// The next episode's sources asked for quietly three minutes before this one ends, so it starts at once (the
  /// owner, 2026-12-25); kept ten minutes by [sources] itself.
  String _readied = '';

  void _readyNext(Duration p) {
    if (widget.live || dur.inSeconds < 60 || (dur - p).inSeconds > 180) return;
    final n = _nextEp;
    if (n == null || n.id == _readied) return;
    _readied = n.id;
    if (AppPrefs.i.moviesAddonsOff || widget.title.id.startsWith('iptv:')) return;
    unawaited(sources(Store.i.addons, 'series', n.id).then((_) {}, onError: (_) {}));
  }

  /// "Didn't work": what was going on just now, for Lumen's developer. Never what was on nor where from.
  void _didntWork() {
    hide?.cancel();
    final st = player.state;
    String codecs(List<dynamic> l) => l.map((t) => t.codec).whereType<String>().toSet().join(', ');
    didntWork(context, PlayLog.i.nowText, [
      'way: ${widget.sources.length} sources, at ${at + 1}${ready ? ', started' : ', not started'}',
      'player: ${st.playing ? 'playing' : 'paused'}${st.buffering ? ', loading' : ''}, ${(st.buffer - st.position).inSeconds} s ahead',
      'picture: ${codecs(st.tracks.video)} ${st.width ?? 0}x${st.height ?? 0}',
      'sound: ${codecs(st.tracks.audio)}',
    ]).whenComplete(_later);
  }

  Future<void> _play(Episode e) async {
    _nextTick?.cancel();
    asking = null;
    setState(() => panel = _Panel.none);
    final m = ScaffoldMessenger.of(context);
    m.showSnackBar(_small(Text('Opening S${e.season} E${e.episode}…'), duration: const Duration(seconds: 2)));
    // an episode from the IPTV: the next one from the IPTV too, its versions first (the owner, 2026-12-23: Keep
    // watching must go on to the next episode, as on the TV and the PC)
    final fromIptv = widget.sources.isNotEmpty && widget.sources[at].addon == 'Your IPTV';
    final mine = fromIptv || AppPrefs.i.moviesAddonsOff ? await IptvLinks.i.sourcesFor(widget.title, e.id) : const <Source>[];
    final list = [...mine, if (mine.isEmpty || !AppPrefs.i.moviesAddonsOff) ...PlayPrefs.i.pick(await sources(Store.i.addons, 'series', e.id))];
    if (!mounted) return;
    // never the link just played: the same episode again (the owner, 2026-12-23)
    list.removeWhere((s) => s.url.isNotEmpty && s.url == widget.sources[at].url);
    if (list.isEmpty) {
      m.showSnackBar(_small(Text('No source plays that episode.')));
      return;
    }
    // the same season pack first (no picking it again: owner, 2026-12-01), then the same add-on
    final same = widget.sources[at].addon, pack = widget.sources[at].pack;
    // then the same add-on's file from the same group (a show without packs: the owner, 2026-12-24)
    // the latest from any device (Continue watching's "src"), else what this phone kept
    var lastK = PlayPrefs.fromSrc(Store.i.progress[widget.title.id]?.src ?? '', list);
    if (lastK < 0) lastK = await PlayPrefs.lastIndex(widget.title.id, e.id, list);
    final kin = lastK >= 0 ? list[lastK] : null;
    int rank(Source s) => pack.isNotEmpty && s.pack == pack ? 0 : identical(s, kin) ? 1 : s.addon == same ? 2 : 3;
    list.sort((a, b) => rank(a) - rank(b));
    _save();
    Navigator.of(context).pushReplacement(MaterialPageRoute(
        builder: (_) => PlayerPage(title: widget.title, videoId: e.id, sources: list, ep: e, meta: info, what: 'S${e.season} E${e.episode}')));
  }

  // ---- the screen ----------------------------------------------------------------------------

  Widget _round(IconData i, VoidCallback tap, {double size = 64, double icon = 34}) => Material(
        color: Colors.black26,
        shape: const CircleBorder(side: BorderSide(color: Colors.white24)),
        child: InkWell(
          customBorder: const CircleBorder(),
          onTap: () {
            tap();
            _later();
          },
          child: SizedBox(width: size, height: size, child: Icon(i, size: icon, color: Colors.white)),
        ),
      );

  Widget _bar(List<Widget> children) => Container(
        padding: const EdgeInsets.symmetric(horizontal: 6),
        decoration: BoxDecoration(color: Colors.black38, borderRadius: BorderRadius.circular(40), border: Border.all(color: Colors.white24)),
        child: Row(mainAxisSize: MainAxisSize.min, children: children),
      );

  /// On in iOS's own small window; this player closes.
  Future<void> _toPip() async {
    final w = widget, s = w.sources[at];
    if (_local) {
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('A download plays in Lumen\'s own small window: close the player with the back key.')));
      return;
    }
    final from = player.state.position;
    final ok = await toSystemPip(context,
        url: s.url,
        headers: s.headers,
        start: w.live ? Duration.zero : from,
        again: (p) => PlayerPage(
            title: w.title, videoId: w.videoId, sources: [s, ...w.sources.where((x) => x != s)], what: w.what,
            startMs: w.live ? 0 : p.inMilliseconds, ep: w.ep, meta: w.meta, live: w.live, variants: w.variants));
    if (!ok || !mounted) return;
    await player.stop();
    if (mounted) Navigator.pop(context);
  }

  /// The add-ons' subtitles for a Chromecast, as on the phone (the owner, 2026-12-08: it took one at random), and
  /// the one on here, else none.
  (List<CastSub>, int) _castSubs() {
    final per = <String, int>{};
    final l = <CastSub>[];
    for (final f in files) {
      final lang = langName(f.lang);
      final k = per[lang] = (per[lang] ?? 0) + 1;
      l.add((url: f.url, label: '$lang${k > 1 ? ' $k' : ''} · ${f.addon}'));
    }
    final id = player.state.track.subtitle.id;
    return (l, files.indexWhere((f) => f.url == id));
  }

  /// This one, its other sources after it, sent to Lumen on the TV; playing there, it stops here.
  Future<void> _toTv() async {
    hide?.cancel();
    final l = [widget.sources[at], ...widget.sources.where((x) => x != widget.sources[at])];
    final what = widget.what.isEmpty ? widget.title.name : '${widget.title.name} · ${widget.what}';
    // the lights let go while the TV is picked: Lumen there does them itself, from how the room really is
    Lights.i.letGo(this);
    final film = !_liveLike;
    final ok = await sendToTv(context,
        title: what,
        live: widget.live,
        // where it is, so the TV starts there (the owner, 2026-12-08: it started the episode over)
        startMs: player.state.position.inMilliseconds,
        castSubs: _castSubs,
        items: [
          for (final s in l.take(12))
            (url: s.url, headers: s.headers, label: what, name: s.name.replaceAll('\n', ' '), type: widget.ep != null ? 'series' : widget.title.type, id: widget.live ? '' : widget.videoId)
        ]);
    if (!ok && mounted) unawaited(Lights.i.playing(this, film: film));
    // a Chromecast can't: this phone goes on with them till it ends there
    if (ok && CastNow.i.now != null) _castLights(film);
    if (ok && mounted) {
      // stopped here for good: left paused, the stall watch opened it again and its sound went to the TV over
      // AirPlay's picture (the owner, 2026-12-13: only sound on the TV)
      _stall?.userPaused = true;
      await player.setVolume(0);
      await player.pause();
    }
    _later();
  }

  static void _castLights(bool film) {
    final on = Object(), cast = CastNow.i;
    unawaited(Lights.i.playing(on, film: film));
    late final VoidCallback look;
    look = () {
      if (cast.now != null) return;
      cast.removeListener(look);
      Lights.i.over(on);
    };
    cast.addListener(look);
  }

  Widget _btn(IconData i, String tip, VoidCallback tap) => IconButton(
        tooltip: tip,
        icon: Icon(i, color: Colors.white),
        iconSize: 26,
        onPressed: () {
          tap();
          _later();
        },
      );

  /// Subtitle delay set at the top, the film playing under it (as on the TV); gone after a few quiet seconds.
  bool delaying = false;
  Timer? _delayHide;

  void _delayBar() {
    _delayHide?.cancel();
    setState(() {
      delaying = true;
      shown = false;
    });
    _delayHide = Timer(const Duration(seconds: 6), () {
      if (mounted) setState(() => delaying = false);
    });
  }

  Widget _delayStrip() {
    Widget b(IconData i, VoidCallback f) => IconButton(icon: Icon(i, color: Colors.white), onPressed: () {
          f();
          _delayBar();
        });
    return Positioned(
      top: 0,
      left: 0,
      right: 0,
      child: SafeArea(
        child: Center(
          child: Container(
            margin: const EdgeInsets.only(top: 10),
            padding: const EdgeInsets.symmetric(horizontal: 8),
            decoration: BoxDecoration(color: const Color(0xE0101218), borderRadius: BorderRadius.circular(30), border: Border.all(color: Colors.white24)),
            child: Row(mainAxisSize: MainAxisSize.min, children: [
              const Padding(padding: EdgeInsets.only(left: 8, right: 4), child: Text('Subtitle delay', style: TextStyle(color: Ink2.soft, fontSize: 13))),
              b(Icons.remove_rounded, () => _delay(subDelay - 0.25)),
              SizedBox(width: 70, child: Center(child: Text('${subDelay >= 0 ? '+' : ''}${subDelay.toStringAsFixed(2)}s', style: const TextStyle(fontWeight: FontWeight.w700)))),
              b(Icons.add_rounded, () => _delay(subDelay + 0.25)),
              TextButton(onPressed: () => _delay(0).then((_) => _delayBar()), child: const Text('Reset', style: TextStyle(color: Colors.white70))),
              IconButton(
                icon: Icon(Icons.check_rounded, color: Ink2.accent),
                onPressed: () {
                  _delayHide?.cancel();
                  setState(() => delaying = false);
                },
              ),
            ]),
          ),
        ),
      ),
    );
  }

  IconData get _fitIcon => fit == BoxFit.contain ? Icons.fit_screen_rounded : fit == BoxFit.cover ? Icons.crop_free_rounded : Icons.aspect_ratio_rounded;
  void _nextFit() => setState(() => fit = fit == BoxFit.contain ? BoxFit.cover : fit == BoxFit.cover ? BoxFit.fill : BoxFit.contain);

  /// What's under More (…), as on the PC and the TV (owner, 2026-12-03): the picture's size, speed, night and download.
  List<(IconData, String, VoidCallback)> get _more {
    final p = PlayPrefs.i;
    return [
      (Icons.flag_outlined, 'Didn\'t work', _didntWork),
      if (p.shows('speed')) (Icons.speed_rounded, 'Speed', () => _show(_Panel.speed)),
      if (p.shows('fit')) (_fitIcon, 'Picture size', _nextFit),
      if (SubLook.i.nightButton) (night ? Icons.nightlight_rounded : Icons.nightlight_outlined, night ? 'Night mode: on' : 'Night mode', _night),
      if (p.shows('download'))
        (Icons.download_rounded, 'Download', () {
          Downloads.i.get(title: widget.title, videoId: widget.videoId, ep: widget.ep).then((err) {
            if (mounted) ScaffoldMessenger.of(context).showSnackBar(_small(Text(err ?? 'Downloading ${widget.title.name}')));
          });
        }),
    ];
  }

  @override
  Widget build(BuildContext context) {
    final t = widget.title;
    final s = widget.sources[at];
    final cover = t.backdrop;
    final ep = widget.ep;
    final line = ep != null ? 'S${ep.season} E${ep.episode}${ep.title.isEmpty ? '' : '  •  ${ep.title}'}' : widget.what;
    final next = _nextEp;
    // an iPad: sideways as a phone opens it, by turning the picture (owner, 2026-12-01)
    // the back key (or a swipe back) inside the app closes it: no small window unless asked for with its button,
    // or the app put away, where the phone's own picture-in-picture takes over (the owner, 2026-12-14)
    return PopScope(
      onPopInvokedWithResult: (didPop, _) {},
      child: IpadTurn(
      sideways: !widget.live,
      child: Scaffold(
      backgroundColor: Colors.black,
      body: GestureDetector(
        behavior: HitTestBehavior.opaque,
        onTap: _tap,
        onDoubleTapDown: widget.live || locked
            ? null
            : (d) {
                final w = MediaQuery.of(context).size.width;
                _seek(pos + Duration(seconds: d.localPosition.dx < w / 2 ? -PlayPrefs.i.seekStep : PlayPrefs.i.seekStep));
              },
        child: Stack(children: [
          // the subtitles' look changed in the player's settings shows at once (the owner, 2026-12-23: moving them did
          // nothing till the film was opened again)
          Positioned.fill(
            child: ListenableBuilder(
              listenable: SubLook.i,
              builder: (context, _) => TurnedVideo(Video(
                key: ValueKey('subs ${SubLook.i.size} ${SubLook.i.offset} ${SubLook.i.colour} ${SubLook.i.background} ${SubLook.i.font} ${SubLook.i.bold} ${SubLook.i.outline} ${SubLook.i.shadow}'),
                controller: video,
                controls: NoVideoControls,
                fit: fit,
                // as set in Settings → Movies → Subtitles
                subtitleViewConfiguration: SubtitleViewConfiguration(style: SubLook.i.style(), padding: SubLook.i.padding()),
              )),
            ),
          ),
          // the clock over the film, as set in the player's settings (the owner, 2026-12-23)
          Positioned.fill(child: PlayerClock(player: player)),
          // the title's picture and Loading till the film comes
          if (!ready)
            Positioned.fill(
              child: _why == null
                  // the same face as while its sources were asked: logo, rating and a bar, a little low (2026-12-22)
                  ? LoadingFace(
                      cover: PlayPrefs.i.loadingCover ? cover : '',
                      logo: widget.title.logo,
                      name: widget.title.name,
                      rating: widget.title.rating,
                      below: [s.qualityLabel, s.addon].where((x) => x.isNotEmpty).join(' · '))
                  : Stack(fit: StackFit.expand, children: [
                if (cover.isNotEmpty && PlayPrefs.i.loadingCover) netImage(cover, fit: BoxFit.cover, errorBuilder: (_, __, ___) => const SizedBox()),
                Container(color: Colors.black54),
                Center(
                    child: Column(mainAxisSize: MainAxisSize.min, children: [
                  if (_why == null) ...[
                    const CircularProgressIndicator(color: Colors.white),
                  ] else
                    Padding(
                      padding: const EdgeInsets.symmetric(horizontal: 40),
                      child: SingleChildScrollView(child: Column(mainAxisSize: MainAxisSize.min, children: [
                        Text(_why!, textAlign: TextAlign.center, style: const TextStyle(fontSize: 16)),
                        const SizedBox(height: 14),
                        // what the player saw, for finding why (the owner sends a picture of it)
                        Text(_seen(), textAlign: TextAlign.center, style: const TextStyle(fontSize: 12, color: Colors.white60)),
                      ])),
                    ),
                ])),
              ]),
            ),
          // the next episode, a little before the end (Settings → Movies → Player → Up next)
          if (!widget.live && next != null && PlayPrefs.i.nextPrompt > 0 && dur.inSeconds > 60 && (dur - pos).inSeconds <= PlayPrefs.i.nextPrompt && !nextShut)
            Positioned(
              right: 24,
              bottom: 120,
              child: SafeArea(
                child: Material(
                  color: const Color(0xE6181A20),
                  borderRadius: BorderRadius.circular(14),
                  // small: the episode's number and the time left, Keep playing or No (the owner, 2026-12-23: the
                  // whole name made it too long); No: this one ends and nothing starts by itself
                  child: Padding(
                    padding: const EdgeInsets.fromLTRB(12, 6, 6, 6),
                    child: Row(mainAxisSize: MainAxisSize.min, children: [
                      Text('S${next.season} E${next.episode} · ${(dur - pos).inSeconds}s', style: const TextStyle(color: Colors.white70, fontSize: 12, fontWeight: FontWeight.w600)),
                      const SizedBox(width: 8),
                      FilledButton(
                        style: FilledButton.styleFrom(backgroundColor: Ink2.accent, foregroundColor: Colors.black, visualDensity: VisualDensity.compact, padding: const EdgeInsets.symmetric(horizontal: 12), textStyle: const TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700)),
                        onPressed: () => _play(next),
                        child: const Text('Keep playing'),
                      ),
                      const SizedBox(width: 6),
                      OutlinedButton(
                        style: OutlinedButton.styleFrom(foregroundColor: Colors.white, visualDensity: VisualDensity.compact, padding: const EdgeInsets.symmetric(horizontal: 12), textStyle: const TextStyle(fontSize: 12.5, fontWeight: FontWeight.w600)),
                        onPressed: () => setState(() => nextShut = noNext = true),
                        child: const Text('No'),
                      ),
                    ]),
                  ),
                ),
              ),
            ),
          // waiting for more of it, once it showed
          if (ready && buffering)
            const Center(
              child: Column(mainAxisSize: MainAxisSize.min, children: [
                CircularProgressIndicator(color: Colors.white),
                SizedBox(height: 10),
                Text('Loading…', style: TextStyle(shadows: [Shadow(blurRadius: 6)])),
              ]),
            ),
          if (shown && locked)
            Positioned(
              top: 0,
              right: 0,
              child: SafeArea(
                child: Padding(
                  padding: const EdgeInsets.all(12),
                  child: _round(Icons.lock_rounded, () => setState(() => locked = false), size: 56, icon: 26),
                ),
              ),
            ),
          // still loading: only the way back, the player's buttons once the film is there (the owner, 2026-12-22)
          if (!ready && _why == null)
            Positioned(
              top: 0,
              left: 0,
              child: SafeArea(child: Padding(padding: const EdgeInsets.all(12), child: _round(Icons.arrow_back_rounded, () => Navigator.pop(context), size: 56, icon: 26))),
            ),
          if (!ready && _why == null && !_local)
            Positioned(
              top: 0,
              right: 0,
              child: SafeArea(child: Padding(padding: const EdgeInsets.all(12), child: _round(Icons.flag_outlined, _didntWork, size: 56, icon: 24))),
            ),
          if (shown && !locked && panel == _Panel.none && (ready || _why != null)) ...[
            Positioned.fill(child: IgnorePointer(child: Container(color: Colors.black26))),
            // the top: back on the left (owner, 2026-12-01); party, turn and lock on the right
            Positioned(
              top: 0,
              left: 0,
              right: 0,
              child: SafeArea(
                child: Padding(
                  padding: const EdgeInsets.all(12),
                  child: Row(children: [
                    _round(Icons.arrow_back_rounded, () => Navigator.pop(context), size: 56, icon: 26),
                    const Spacer(),
                    _bar([
                      if (!widget.live && PlayPrefs.i.shows('party'))
                        IconButton(
                          tooltip: 'Watch party',
                          icon: Icon(Icons.groups_rounded, color: Party.i.on ? Ink2.accent : Colors.white),
                          iconSize: 26,
                          onPressed: () {
                            hide?.cancel();
                            partySheet(context, what: _party?.what).whenComplete(_later);
                          },
                        ),
                      // to the TV: Lumen there plays it itself (the owner, 2026-12-08)
                      _btn(Icons.cast_rounded, 'Play on the TV', _toTv),
                      // iOS's own small window, over other apps too (the owner, 2026-12-12)
                      if (Platform.isIOS) _btn(Icons.picture_in_picture_alt_rounded, 'Picture in picture', _toPip),
                      // on an iPad it turns the picture itself (forced, iPadOS shows the app in a window)
                      _btn(MediaQuery.orientationOf(context) == Orientation.landscape ? Icons.stay_current_portrait_rounded : Icons.stay_current_landscape_rounded, 'Turn the screen',
                          () => turnScreen(context)),
                      // a mute key only, no slider (owner, 2026-12-03)
                      _btn(_vol == 0 ? Icons.volume_off_rounded : Icons.volume_up_rounded, _vol == 0 ? 'Sound on' : 'Mute', () {
                        setState(() => _vol = _vol == 0 ? 100 : 0);
                        if (_lenFine) player.setVolume(_vol);
                      }),
                      _btn(Icons.lock_open_rounded, 'Lock the screen', () => setState(() => locked = true)),
                    ]),
                  ]),
                ),
              ),
            ),
            // the bottom: the title, the line, the bar
            Positioned(
              left: 0,
              right: 0,
              bottom: 0,
              child: Container(
                decoration: const BoxDecoration(gradient: LinearGradient(begin: Alignment.bottomCenter, end: Alignment.topCenter, colors: [Color(0xCC000000), Color(0x00000000)])),
                // the title, the line and the time a little in from the edges (owner, 2026-12-03)
                padding: const EdgeInsets.fromLTRB(44, 50, 44, 10),
                child: SafeArea(
                  top: false,
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    Row(crossAxisAlignment: CrossAxisAlignment.end, children: [
                      Expanded(
                        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                          if (PlayPrefs.i.showLogo && t.logo.startsWith('http'))
                            netImage(t.logo, height: 56, fit: BoxFit.contain, alignment: Alignment.centerLeft,
                                errorBuilder: (_, __, ___) => Text(t.name, maxLines: 1, style: const TextStyle(fontSize: 24, fontWeight: FontWeight.w700)))
                          else
                            Text(t.name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 24, fontWeight: FontWeight.w700)),
                          if (line.isNotEmpty) Text(line, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 15, color: Colors.white70)),
                        ]),
                      ),
                      if (!widget.live && dur.inSeconds > 0) Text('${_t(pos)} / ${_t(dur)}', style: const TextStyle(color: Colors.white, fontSize: 15, fontWeight: FontWeight.w600)),
                    ]),
                    if (!widget.live) ...[
                      const SizedBox(height: 6),
                      _Line(pos: pos, dur: dur, buffered: buffered, marks: [for (final k in skips) ...[k.from, k.to]], url: widget.sources.isEmpty ? '' : widget.sources[at].url, onMove: _later, seek: (d) {
                        _seek(d);
                        _later();
                      }),
                    ],
                    const SizedBox(height: 6),
                    Row(children: [
                      Flexible(
                        child: SingleChildScrollView(
                          scrollDirection: Axis.horizontal,
                          child: AnimatedSize(
                            duration: const Duration(milliseconds: 220),
                            curve: Curves.easeOut,
                            alignment: Alignment.centerLeft,
                            child: _bar([
                              _btn(playing ? Icons.pause_rounded : Icons.play_arrow_rounded, playing ? 'Pause' : 'Play', _toggle),
                              if (widget.live) ...[
                                if (widget.variants > 1) _btn(Icons.hd_rounded, 'Resolution', () => _show(_Panel.resolution)),
                                if (PlayPrefs.i.shows('fit')) _btn(_fitIcon, 'Picture size', _nextFit),
                                _btn(Icons.flag_outlined, 'Didn\'t work', _didntWork),
                              ] else ...[
                                // the order of the PC's and the TV's (owner, 2026-12-03): the episode before and after, subtitles, audio, sources, episodes, …
                                if (_prevEp case final prev?) _btn(Icons.skip_previous_rounded, 'Previous episode', () => _play(prev)),
                                if (_nextEp case final next?) _btn(Icons.skip_next_rounded, 'Next episode', () => _askNext(next)),
                                if (PlayPrefs.i.shows('subs')) _btn(Icons.closed_caption_rounded, 'Subtitles', () => _show(_Panel.subs)),
                                if (PlayPrefs.i.shows('audio')) _btn(Icons.multitrack_audio_rounded, 'Audio', () => _show(_Panel.audio)),
                                if ((widget.sources.length > 1 || _fromGame) && PlayPrefs.i.shows('sources')) _btn(Icons.cloud_queue_rounded, 'Sources', () => _show(_Panel.sources)),
                                if (info != null && info!.episodes.isNotEmpty && PlayPrefs.i.shows('episodes')) _btn(Icons.filter_none_rounded, 'Episodes', () => _show(_Panel.episodes)),
                                // a game from an add-on: Multi right on the bar, as in Sources (the owner, 2026-12-07)
                                // opened again when it froze (the owner, 2026-12-27, as on the TV)
                                if (_liveLike && !_local) _btn(Icons.refresh_rounded, 'Reload', () {
                                  _stall?.userPaused = false;
                                  _open(0);
                                }),
                                if (_liveLike && !_local) _btn(Icons.grid_view_rounded, 'Multi', () => _toMulti(line.isEmpty ? t.name : line)),
                                // the player's own settings (the owner, 2026-12-23)
                                _btn(Icons.settings_rounded, 'Player settings', () => showPlayerSettings(context)),
                                // "…": the rest in one list, as on the PC and the TV
                                if (_moreOpen) for (final m in _more) _btn(m.$1, m.$2, m.$3),
                                if (_more.isNotEmpty) _btn(_moreOpen ? Icons.close_rounded : Icons.more_horiz_rounded, _moreOpen ? 'Fewer' : 'More', () => setState(() => _moreOpen = !_moreOpen)),
                              ],
                            ]),
                          ),
                        ),
                      ),
                    ]),
                  ]),
                ),
              ),
            ),
          ],
          // the Skip button while an intro, recap or outro plays
          // not over the loading screen (the owner, 2026-12-24: Skip intro showed while the next one opened)
          if (skipOn != null && ready && !buffering && asking == null && panel == _Panel.none)
            Positioned(
              right: 24,
              bottom: shown ? 150 : 40,
              child: SafeArea(
                child: FilledButton.icon(
                  style: FilledButton.styleFrom(backgroundColor: Colors.white.withValues(alpha: 0.95), foregroundColor: Colors.black, padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 12)),
                  onPressed: () {
                    final s = skipOn;
                    if (s == null) return;
                    _seek(s.to);
                    setState(() => skipOn = null);
                  },
                  icon: const Icon(Icons.skip_next_rounded, size: 20),
                  label: Text(skipOn!.label, style: const TextStyle(fontWeight: FontWeight.w700)),
                ),
              ),
            ),
          // Next episode pressed: its card, 5 s, Cancel stays on this one (a press by mistake)
          if (stillNext != null)
            Positioned.fill(
              // a tap beside the card, or "This episode": only the card goes, the episode stays at its end with its
              // controls, to go back into it if its end was missed (the owner, 2026-12-24)
              child: GestureDetector(
                behavior: HitTestBehavior.opaque,
                onTap: _stillAway,
                child: Container(
                color: Colors.black54,
                alignment: Alignment.center,
                child: GestureDetector(onTap: () {}, child: Container(
                  width: 340,
                  padding: const EdgeInsets.all(20),
                  decoration: BoxDecoration(color: const Color(0xF2141820), borderRadius: BorderRadius.circular(20), border: Border.all(color: Ink2.accent.withValues(alpha: 0.5))),
                  child: Column(mainAxisSize: MainAxisSize.min, children: [
                    const Text('Are you still watching?', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w800)),
                    const SizedBox(height: 6),
                    Text('Next: S${stillNext!.season} E${stillNext!.episode}${stillNext!.title.isEmpty ? '' : ' · ${stillNext!.title}'}',
                        textAlign: TextAlign.center, maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Ink2.soft, fontSize: 13)),
                    const SizedBox(height: 16),
                    Row(children: [
                      Expanded(
                        child: FilledButton(
                          onPressed: () {
                            final n = stillNext!;
                            _inRow = 0;
                            setState(() => stillNext = null);
                            _play(n);
                          },
                          child: const Text('Keep watching', style: TextStyle(fontWeight: FontWeight.w700)),
                        ),
                      ),
                      const SizedBox(width: 10),
                      Expanded(
                        child: OutlinedButton(
                          onPressed: () => Navigator.of(context).maybePop(),
                          child: const Text('Stop', style: TextStyle(color: Colors.white, fontWeight: FontWeight.w700)),
                        ),
                      ),
                    ]),
                    const SizedBox(height: 6),
                    TextButton(onPressed: _stillAway, child: const Text('Back to this episode', style: TextStyle(color: Ink2.soft, fontSize: 13))),
                  ]),
                )),
              ),
              ),
            ),
          if (asking != null)
            Positioned(
              right: 20,
              bottom: 110,
              child: SafeArea(
                child: Container(
                  padding: const EdgeInsets.all(8),
                  decoration: BoxDecoration(color: const Color(0xE6141820), borderRadius: BorderRadius.circular(14), border: Border.all(color: Colors.white24)),
                  child: Row(mainAxisSize: MainAxisSize.min, children: [
                    ClipRRect(
                      borderRadius: BorderRadius.circular(9),
                      child: SizedBox(
                        width: 104,
                        height: 58,
                        child: asking!.thumbnail.isNotEmpty
                            ? netImage(asking!.thumbnail, fit: BoxFit.cover, errorBuilder: (_, __, ___) => Container(color: Ink2.card))
                            : Container(color: Ink2.card),
                      ),
                    ),
                    const SizedBox(width: 10),
                    ConstrainedBox(
                      constraints: const BoxConstraints(maxWidth: 190),
                      child: Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisSize: MainAxisSize.min, children: [
                        const Text('Next episode', style: TextStyle(fontSize: 11, color: Colors.white70, fontWeight: FontWeight.w600)),
                        Text('S${asking!.season} E${asking!.episode}${asking!.title.isEmpty ? '' : '  •  ${asking!.title}'}',
                            maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w700)),
                        Text('Starting in ${askLeft}s', style: const TextStyle(fontSize: 11, color: Colors.white60)),
                      ]),
                    ),
                    const SizedBox(width: 8),
                    OutlinedButton(
                      style: OutlinedButton.styleFrom(foregroundColor: Colors.white, side: const BorderSide(color: Colors.white70), padding: const EdgeInsets.symmetric(horizontal: 12), minimumSize: const Size(0, 34)),
                      onPressed: () => _play(asking!),
                      child: const Text('▶ Play'),
                    ),
                    IconButton(tooltip: 'Stay on this one', onPressed: _stayHere, icon: const Icon(Icons.close_rounded, size: 20)),
                  ]),
                ),
              ),
            ),
          if (delaying) _delayStrip(),
          if (panel == _Panel.subs)
            SubtitlesPanel(
              picks: SubLook.i.onlyPreferred && AppPrefs.i.subLang.isNotEmpty ? _picks.where((x) => x.lang == AppPrefs.i.subLang).toList() : _picks,
              currentId: player.state.track.subtitle.id,
              delay: subDelay,
              size: subSize,
              searching: askingSubs,
              choose: (p) {
                // the one shown let go first, then the new one: two were seen at once once (owner, 2026-12-01)
                player.setSubtitleTrack(SubtitleTrack.no()).whenComplete(() {
                  if (p != null && mounted) player.setSubtitleTrack(p.track);
                });
                _close();
                // the delay at the top at once: ✓ if it's in time, or set it now
                if (p != null) _delayBar();
              },
              delayOverFilm: () {
                _close();
                _delayBar();
              },
              setSize: _size,
              close: _close,
            ),
          if (panel == _Panel.audio)
            audioPanel(player.state.tracks.audio.where((a) => a.id != 'no' && a.id != 'auto').toList(), player.state.track.audio.id, (a) {
              player.setAudioTrack(a);
              _close();
            }, _close),
          if (panel == _Panel.sources)
            SourcesPanel(
              sources: widget.sources,
              at: at,
              last: _lastSrc,
              sub: line.isEmpty ? t.name : line,
              multi: _liveLike,
              choose: (k) {
                at = k;
                // picked by hand: trusted, shown at once
                _lenOk = k;
                _lenChecked.add(k);
                _picked = k;
                player.setVolume(_vol);
                ready = false;
                // the one playing stopped first, so nothing of it goes on under the new one
                final from = _from;
                player.stop().whenComplete(() {
                  if (mounted && at == k) _open(from);
                });
                _close();
              },
              close: _close,
            ),
          if (panel == _Panel.episodes && info != null) EpisodesPanel(meta: info!, videoId: widget.videoId, choose: _play, close: _close),
          if (panel == _Panel.more)
            panelFrame(
              title: 'More',
              close: _close,
              right: true,
              child: ListView(children: [
                for (final m in _more)
                  ListTile(
                    leading: Icon(m.$1, color: Colors.white),
                    title: Text(m.$2, style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w600)),
                    onTap: () {
                      // a panel of its own opens in its place; the rest close More and act
                      final opens = m.$2 == 'Episodes' || m.$2 == 'Speed';
                      if (!opens) _close();
                      m.$3();
                    },
                  ),
              ]),
            ),
          if (panel == _Panel.resolution)
            panelFrame(
              title: 'Resolution',
              close: _close,
              child: ListView(children: [
                for (var k = 0; k < widget.variants && k < widget.sources.length; k++)
                  ListTile(
                    title: Text(widget.sources[k].name, style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w600)),
                    trailing: k == at ? const Icon(Icons.check_rounded) : null,
                    onTap: () {
                      at = k;
                      ready = false;
                      _open(0);
                      _close();
                    },
                  ),
              ]),
            ),
          if (panel == _Panel.speed)
            speedPanel(player.state.rate, (r) {
              player.setRate(r);
              _close();
            }, _close),
        ]),
      ),
    ),
    ),
    );
  }
}

/// The time line: what's played, what's loaded ahead, a dot to drag; while dragged, a small picture of that place
/// and its time over the finger, and the film moves there when the finger lets go (the owner, 2026-12-23).
class _Line extends StatefulWidget {
  final Duration pos, dur, buffered;
  final void Function(Duration) seek;
  final String url;
  final VoidCallback? onMove;

  /// The intro's, recap's and credits' edges: breaks in the line, as Lumen on a PC shows (owner, 2026-12-02).
  final List<Duration> marks;
  const _Line({required this.pos, required this.dur, required this.buffered, required this.seek, this.marks = const [], this.url = '', this.onMove});
  @override
  State<_Line> createState() => _LineState();
}

class _LineState extends State<_Line> {
  Duration? drag;
  ScrubPeek? _peek;

  ScrubPeek? get peek {
    final u = widget.url;
    if (!u.startsWith('http')) return null;
    if (_peek?.url != u) {
      _peek?.dispose();
      _peek = ScrubPeek(u);
    }
    return _peek;
  }

  @override
  void dispose() {
    _peek?.dispose();
    super.dispose();
  }

  static String _clock(Duration d) {
    String two(int n) => n.toString().padLeft(2, '0');
    final h = d.inHours, m = d.inMinutes % 60, s = d.inSeconds % 60;
    return h > 0 ? '$h:${two(m)}:${two(s)}' : '$m:${two(s)}';
  }

  @override
  Widget build(BuildContext context) {
    final dur = widget.dur, buffered = widget.buffered, marks = widget.marks;
    final pos = drag ?? widget.pos;
    final max = dur.inMilliseconds > 0 ? dur.inMilliseconds.toDouble() : 1.0;
    final p = drag == null ? null : peek;
    return SizedBox(
      height: 26,
      child: Stack(alignment: Alignment.centerLeft, clipBehavior: Clip.none, children: [
        if (drag != null)
          LayoutBuilder(
            builder: (context, c) {
              const w = 160.0, h = 90.0;
              final x = (c.maxWidth * pos.inMilliseconds / max - w / 2).clamp(0.0, (c.maxWidth - w).clamp(0.0, double.infinity));
              return Stack(clipBehavior: Clip.none, children: [
                Positioned(
                  left: x,
                  bottom: 30,
                  child: IgnorePointer(
                    child: Column(mainAxisSize: MainAxisSize.min, children: [
                      if (p != null)
                        ValueListenableBuilder<bool>(
                          valueListenable: p.shown,
                          builder: (_, on, __) => on
                              ? Container(
                                  width: w,
                                  height: h,
                                  decoration: BoxDecoration(color: Colors.black, borderRadius: BorderRadius.circular(8), border: Border.all(color: Colors.white54)),
                                  clipBehavior: Clip.antiAlias,
                                  child: p.view(),
                                )
                              : const SizedBox.shrink(),
                        ),
                      const SizedBox(height: 4),
                      Container(
                        padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 2),
                        decoration: BoxDecoration(color: Colors.black87, borderRadius: BorderRadius.circular(6)),
                        child: Text(_clock(pos), style: const TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700)),
                      ),
                    ]),
                  ),
                ),
              ]);
            },
          ),
        LayoutBuilder(
          builder: (context, c) => Stack(children: [
            Container(height: 5, decoration: BoxDecoration(color: Colors.white24, borderRadius: BorderRadius.circular(4))),
            Container(
                height: 5,
                width: c.maxWidth * (buffered.inMilliseconds / max).clamp(0.0, 1.0),
                decoration: BoxDecoration(color: Colors.white38, borderRadius: BorderRadius.circular(4))),
          ]),
        ),
        // the breaks: drawn over the line, under the dot
        if (marks.isNotEmpty && dur.inMilliseconds > 0)
          IgnorePointer(
            child: LayoutBuilder(
              builder: (context, c) => Stack(children: [
                for (final m in marks)
                  if (m > Duration.zero && m < dur)
                    Positioned(left: c.maxWidth * m.inMilliseconds / max - 1, top: (26 - 5) / 2, child: Container(width: 2.5, height: 5, color: Colors.black)),
              ]),
            ),
          ),
        SliderTheme(
          data: SliderTheme.of(context).copyWith(
            trackHeight: 5,
            activeTrackColor: Ink2.blue,
            inactiveTrackColor: Colors.transparent,
            thumbColor: Colors.white,
            thumbShape: const RoundSliderThumbShape(enabledThumbRadius: 7),
            overlayShape: SliderComponentShape.noOverlay,
            trackShape: const _FullTrack(),
          ),
          child: Slider(
            padding: EdgeInsets.zero,
            value: pos.inMilliseconds.clamp(0, max.toInt()).toDouble(),
            max: max,
            onChanged: (v) {
              final d = Duration(milliseconds: v.round());
              setState(() => drag = d);
              peek?.aim(d);
              widget.onMove?.call();
            },
            onChangeEnd: (v) {
              widget.seek(Duration(milliseconds: v.round()));
              _peek?.rest();
              setState(() => drag = null);
            },
          ),
        ),
      ]),
    );
  }
}

/// The line from edge to edge, so the blue starts where the grey does (the usual one leaves room for the dot).
class _FullTrack extends RectangularSliderTrackShape {
  const _FullTrack();
  @override
  Rect getPreferredRect({required RenderBox parentBox, Offset offset = Offset.zero, required SliderThemeData sliderTheme, bool isEnabled = false, bool isDiscrete = false}) {
    final h = sliderTheme.trackHeight ?? 4;
    return Rect.fromLTWH(offset.dx, offset.dy + (parentBox.size.height - h) / 2, parentBox.size.width, h);
  }
}
