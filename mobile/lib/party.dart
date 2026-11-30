import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'dart:math';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import 'addons.dart';
import 'details.dart';
import 'sync.dart';
import 'ui.dart';

/// What a player tells the party, and how the party moves it.
class PartyLink {
  final String videoId;
  /// The title and the line under it, as the others open it: {title: {id, type, name, …}, line}.
  final Map<String, dynamic> what;
  final Duration Function() position;
  final bool Function() playing;
  final void Function(Duration pos, bool playing) apply;
  /// The party watches another episode: this player opens it.
  final void Function(String videoId) moveTo;
  PartyLink({required this.videoId, required this.what, required this.position, required this.playing, required this.apply, required this.moveTo});
}

/// A watch party: two or more phones playing the same film or episode together. Each plays it from its own
/// add-ons; only where it is (the title's id, the time, playing or paused) goes between them, through your
/// Lumen server's live channel, under a six-letter code. Never a link, a source or a password.
class Party extends ChangeNotifier {
  Party._();
  static final Party i = Party._();

  String code = '';
  bool host = false;
  /// Others heard from in the last minute.
  final Map<String, int> _others = {};
  String? said;

  WebSocket? _ws;
  Timer? _beat, _tell;
  int _ref = 0, _tries = 0;
  final _me = '${Account.deviceName}-${Random().nextInt(1 << 30)}';

  PartyLink? _link;
  /// What the party watches, as last heard: the title, the episode's id, what to show.
  Map<String, dynamic>? watching;
  /// A player moved by the party: what it does then isn't sent back.
  DateTime _quietTill = DateTime(2000);
  bool _opening = false;

  bool get on => code.isNotEmpty;
  int get others {
    final now = DateTime.now().millisecondsSinceEpoch;
    _others.removeWhere((_, at) => now - at > 60000);
    return _others.length;
  }

  String get _topic => 'realtime:lumen-party-$code';

  static String _newCode() {
    const abc = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
    final r = Random.secure();
    return List.generate(6, (_) => abc[r.nextInt(abc.length)]).join();
  }

  /// A party started from this player.
  Future<void> start(Map<String, dynamic> what) async {
    await leave();
    code = _newCode();
    host = true;
    watching = what;
    await _connect();
  }

  /// A party joined by its code; the film opens when the one who started it answers.
  Future<String?> join(String typed) async {
    final c = typed.trim().toUpperCase().replaceAll(RegExp(r'[^A-Z0-9]'), '');
    if (c.length != 6) return 'A party code is six letters and numbers, like K7QM2X.';
    await leave();
    code = c;
    host = false;
    if (!await _connect()) return said;
    _send('hello', {});
    return null;
  }

  Future<void> leave() async {
    if (on) _send('bye', {});
    _beat?.cancel();
    _tell?.cancel();
    final ws = _ws;
    _ws = null;
    code = '';
    host = false;
    watching = null;
    _others.clear();
    _tries = 0;
    try {
      await ws?.close();
    } catch (_) {}
    notifyListeners();
  }

  Future<bool> _connect() async {
    said = null;
    try {
      final u = '${lumenServer.replaceFirst('https://', 'wss://')}/realtime/v1/websocket?apikey=$lumenKey&vsn=1.0.0';
      final ws = await WebSocket.connect(u).timeout(const Duration(seconds: 15));
      _ws = ws;
      final token = await Account.i.liveToken();
      _raw({
        'topic': _topic,
        'event': 'phx_join',
        'payload': {
          'config': {
            'broadcast': {'ack': false, 'self': false},
            'presence': {'key': ''},
            'postgres_changes': [],
            'private': false,
          },
          if (token.isNotEmpty) 'access_token': token,
        },
        'join_ref': '1',
      });
      ws.listen(_heard, onDone: _lost, onError: (_) => _lost(), cancelOnError: true);
      _beat?.cancel();
      _beat = Timer.periodic(const Duration(seconds: 25), (_) => _raw({'topic': 'phoenix', 'event': 'heartbeat', 'payload': {}}));
      // the one who started it says where it is every 5 seconds, so a phone that fell behind catches up
      _tell?.cancel();
      _tell = Timer.periodic(const Duration(seconds: 5), (_) {
        if (host) tell();
      });
      notifyListeners();
      return true;
    } catch (_) {
      said = 'Couldn\'t reach your Lumen server. Check the connection and try again.';
      notifyListeners();
      return false;
    }
  }

  /// The line dropped: tried again, three times, while the party is on.
  void _lost() {
    if (!on || _ws == null) return;
    _ws = null;
    if (_tries++ >= 3) {
      said = 'The party\'s line dropped. Join again with the code.';
      notifyListeners();
      return;
    }
    Future.delayed(Duration(seconds: 2 * _tries), () {
      if (on && _ws == null) _connect().then((ok) => ok ? _send('hello', {}) : null);
    });
  }

  void _raw(Map<String, dynamic> m) {
    try {
      _ws?.add(jsonEncode({...m, 'ref': '${++_ref}'}));
    } catch (_) {}
  }

  void _send(String event, Map<String, dynamic> body) =>
      _raw({'topic': _topic, 'event': 'broadcast', 'payload': {'type': 'broadcast', 'event': event, 'payload': {...body, 'from': _me}}, 'join_ref': '1'});

  void _heard(dynamic data) {
    Map m;
    try {
      m = jsonDecode('$data') as Map;
    } catch (_) {
      return;
    }
    if (m['event'] == 'phx_reply' && m['payload'] is Map && (m['payload'] as Map)['status'] == 'error') {
      said = 'Your Lumen server didn\'t let the phone into the party. Try again in a moment.';
      notifyListeners();
      return;
    }
    if (m['event'] != 'broadcast' || m['payload'] is! Map) return;
    final p = m['payload'] as Map;
    final body = p['payload'] is Map ? Map<String, dynamic>.from(p['payload'] as Map) : <String, dynamic>{};
    final from = '${body['from'] ?? ''}';
    if (from == _me) return;
    _tries = 0;
    switch (p['event']) {
      case 'hello':
        _others[from] = DateTime.now().millisecondsSinceEpoch;
        notifyListeners();
        tell();
      case 'bye':
        _others.remove(from);
        notifyListeners();
      case 'state':
        _others[from] = DateTime.now().millisecondsSinceEpoch;
        _state(body);
    }
  }

  /// Another phone's place: this one goes there.
  void _state(Map<String, dynamic> s) {
    final w = s['what'];
    if (w is Map) watching = Map<String, dynamic>.from(w);
    notifyListeners();
    final v = '${s['v'] ?? ''}';
    final pos = Duration(milliseconds: (s['pos'] as num?)?.toInt() ?? 0);
    final playing = s['playing'] == true;
    final l = _link;
    if (l == null) {
      _openHere(v, pos);
      return;
    }
    if (v.isNotEmpty && v != l.videoId) {
      _quietTill = DateTime.now().add(const Duration(seconds: 3));
      l.moveTo(v);
      return;
    }
    final target = playing ? pos + const Duration(milliseconds: 400) : pos;
    final off = (l.position() - target).inMilliseconds.abs();
    if (off > 2500 || playing != l.playing()) {
      _quietTill = DateTime.now().add(const Duration(milliseconds: 1500));
      l.apply(off > 2500 ? target : l.position(), playing);
    }
  }

  /// No player open: the party's film opened here, from this phone's own add-ons.
  void _openHere(String v, Duration pos) {
    final w = watching;
    final ctx = lumenNav.currentContext;
    if (_opening || w == null || v.isEmpty || ctx == null) return;
    _opening = true;
    Future.delayed(const Duration(seconds: 45), () => _opening = false);
    final t = Preview(Map<String, dynamic>.from(w['title'] as Map? ?? {}));
    watch(ctx, t, v, what: '${w['line'] ?? ''}', startMs: pos.inMilliseconds).whenComplete(() => _opening = false);
  }

  /// A player opened or closed.
  void attach(PartyLink? l) {
    _link = l;
    if (l != null) {
      _opening = false;
      if (host) watching = l.what;
      if (host) tell();
      if (!host) _send('hello', {});
    }
  }

  void detach(PartyLink l) {
    if (_link == l) _link = null;
  }

  /// Where this phone is, sent to the others (after a play, a pause, a jump, and every 5 seconds from the one
  /// who started it). Not while the party itself just moved this player.
  void tell() {
    if (!on) return;
    final l = _link;
    if (l == null) return;
    if (DateTime.now().isBefore(_quietTill)) return;
    _send('state', {'v': l.videoId, 'pos': l.position().inMilliseconds, 'playing': l.playing(), 'what': l.what});
  }

  /// The player's own buttons: told a moment later, once the player has moved.
  void acted() => Future.delayed(const Duration(milliseconds: 350), tell);
}

/// The party, from the player's button or Settings: its code to give, who's in, leave; or join by a code.
Future<void> partySheet(BuildContext context, {Map<String, dynamic>? what}) => showModalBottomSheet(
      context: context,
      backgroundColor: const Color(0xF2161A24),
      isScrollControlled: true,
      builder: (c) => Padding(
        padding: EdgeInsets.only(bottom: MediaQuery.viewInsetsOf(c).bottom),
        child: SafeArea(child: _PartyBox(what: what)),
      ),
    );

class _PartyBox extends StatefulWidget {
  final Map<String, dynamic>? what;
  const _PartyBox({this.what});
  @override
  State<_PartyBox> createState() => _PartyBoxState();
}

class _PartyBoxState extends State<_PartyBox> {
  final box = TextEditingController();
  bool busy = false;
  String? why;

  @override
  void dispose() {
    box.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: Party.i,
      builder: (context, _) {
        final p = Party.i;
        return Padding(
          padding: const EdgeInsets.fromLTRB(20, 18, 20, 20),
          child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
            const Row(children: [
              Icon(Icons.groups_rounded, color: Ink2.accent),
              SizedBox(width: 10),
              Text('Watch party', style: TextStyle(fontSize: 20, fontWeight: FontWeight.w800)),
            ]),
            const SizedBox(height: 6),
            const Text('Watch the same film at the same moment as someone else. Each phone plays it from its own add-ons; only the time, play and pause go between you.',
                style: TextStyle(color: Ink2.soft)),
            const SizedBox(height: 18),
            if (p.on) ...[
              Row(children: [
                Text(p.code, style: const TextStyle(fontSize: 34, fontWeight: FontWeight.w900, letterSpacing: 4, color: Ink2.accent)),
                const SizedBox(width: 8),
                IconButton(
                  tooltip: 'Copy the code',
                  icon: const Icon(Icons.copy_rounded),
                  onPressed: () {
                    Clipboard.setData(ClipboardData(text: p.code));
                    ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('Code copied')));
                  },
                ),
              ]),
              Text(
                  p.others == 0
                      ? (p.host ? 'Give this code to the others: Settings → The app → Watch party → Join. No one in yet.' : 'Waiting for the one who started it to answer…')
                      : '${p.others} more watching with you',
                  style: const TextStyle(color: Ink2.soft)),
              if (p.watching != null) ...[
                const SizedBox(height: 8),
                Text('${(p.watching!['title'] as Map?)?['name'] ?? ''}  ${p.watching!['line'] ?? ''}'.trim(), style: const TextStyle(fontWeight: FontWeight.w700)),
              ],
              if (p.said != null) Padding(padding: const EdgeInsets.only(top: 8), child: Text(p.said!, style: const TextStyle(color: Color(0xFFFF8A80)))),
              const SizedBox(height: 16),
              OutlinedButton.icon(
                onPressed: () async {
                  await p.leave();
                  if (context.mounted) Navigator.pop(context);
                },
                icon: const Icon(Icons.logout_rounded),
                label: const Text('Leave the party'),
              ),
            ] else ...[
              if (widget.what != null) ...[
                SizedBox(
                  width: double.infinity,
                  child: FilledButton.icon(
                    style: FilledButton.styleFrom(backgroundColor: Ink2.accent, foregroundColor: Colors.black, padding: const EdgeInsets.symmetric(vertical: 14)),
                    onPressed: busy
                        ? null
                        : () async {
                            setState(() => busy = true);
                            await p.start(widget.what!);
                            if (mounted) setState(() => busy = false);
                          },
                    icon: const Icon(Icons.add_rounded),
                    label: const Text('Start a party with this'),
                  ),
                ),
                const SizedBox(height: 18),
                const Text('Or join one', style: TextStyle(fontWeight: FontWeight.w700, color: Ink2.soft)),
                const SizedBox(height: 8),
              ],
              Row(children: [
                Expanded(
                  child: TextField(
                    controller: box,
                    textCapitalization: TextCapitalization.characters,
                    autocorrect: false,
                    decoration: const InputDecoration(hintText: 'Party code', border: OutlineInputBorder()),
                  ),
                ),
                const SizedBox(width: 10),
                FilledButton(
                  onPressed: busy
                      ? null
                      : () async {
                          setState(() {
                            busy = true;
                            why = null;
                          });
                          final w = await p.join(box.text);
                          if (!mounted) return;
                          setState(() {
                            busy = false;
                            why = w;
                          });
                        },
                  child: const Text('Join'),
                ),
              ]),
              if (why != null) Padding(padding: const EdgeInsets.only(top: 8), child: Text(why!, style: const TextStyle(color: Color(0xFFFF8A80)))),
            ],
          ]),
        );
      },
    );
  }
}
