import 'dart:async';
import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_local_notifications/flutter_local_notifications.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:timezone/data/latest.dart' as tzdata;
import 'package:timezone/timezone.dart' as tz;

import 'addons.dart';
import 'details.dart';
import 'sports.dart';
import 'store.dart';
import 'ui.dart';
import 'zoom_route.dart';

/// Notices on this phone, made here and kept here (nothing is sent anywhere for them): a new episode of a
/// series in My list or Continue watching, the moment it comes out, and a game of a team you follow, as it
/// starts (or a little before). Set in Settings → The app → Notifications. iOS keeps at most 64 waiting,
/// so the nearest 60 are the ones set.
class Notes extends ChangeNotifier {
  Notes._();
  static final Notes i = Notes._();
  final _n = FlutterLocalNotificationsPlugin();
  SharedPreferences? _p;
  bool _ready = false;
  Timer? _soon;

  bool episodes = false, games = false;
  /// Minutes before a game starts: 0, 15 or 30.
  int early = 0;

  Future<void> load() async {
    _p = await SharedPreferences.getInstance();
    episodes = _p!.getBool('note_eps') ?? false;
    games = _p!.getBool('note_games') ?? false;
    early = _p!.getInt('note_early') ?? 0;
    try {
      tzdata.initializeTimeZones();
      await _n.initialize(
        settings: const InitializationSettings(iOS: DarwinInitializationSettings(requestAlertPermission: false, requestBadgePermission: false, requestSoundPermission: false)),
        onDidReceiveNotificationResponse: (r) => _open(r.payload ?? ''),
      );
      _ready = true;
    } catch (_) {}
    Sports.i.addListener(_later);
    Store.i.addListener(_later);
    _later();
  }

  /// Asks iOS once; false when the phone said no (then it's turned on in the iPhone's Settings → Lumen).
  Future<bool> _allowed() async {
    if (!_ready) return false;
    try {
      final ios = _n.resolvePlatformSpecificImplementation<IOSFlutterLocalNotificationsPlugin>();
      return await ios?.requestPermissions(alert: true, badge: false, sound: true) ?? false;
    } catch (_) {
      return false;
    }
  }

  /// Null when it's on, else why not.
  Future<String?> set(String what, bool on) async {
    if (on && !await _allowed()) return 'The iPhone said no to Lumen\'s notifications. Turn them on in the iPhone\'s Settings → Lumen → Notifications.';
    if (what == 'eps') {
      episodes = on;
      await _p?.setBool('note_eps', on);
      if (on) await _p?.remove('note_eps_at'); // the series read again now
    } else {
      games = on;
      await _p?.setBool('note_games', on);
    }
    notifyListeners();
    await plan();
    return null;
  }

  Future<void> setEarly(int m) async {
    early = m;
    await _p?.setInt('note_early', m);
    notifyListeners();
    await plan();
  }

  /// Sports or the library changed: set them again a little later, once.
  void _later() {
    _soon?.cancel();
    _soon = Timer(const Duration(seconds: 8), plan);
  }

  bool _planning = false;

  /// Every notice set again, from what's known now.
  Future<void> plan() async {
    if (!_ready || _planning) return;
    _planning = true;
    try {
      final now = DateTime.now();
      final soon = <(DateTime, String, String, String)>[]; // when, title, body, what a tap opens
      if (games) {
        final seen = <String>{};
        for (final g in [...Sports.i.today, ...Sports.i.tomorrow]) {
          if (g.state != 'pre' || g.startMs <= 0 || !Sports.i.follows(g) || !seen.add(g.id)) continue;
          final at = DateTime.fromMillisecondsSinceEpoch(g.startMs).subtract(Duration(minutes: early));
          if (at.isBefore(now)) continue;
          soon.add((at, early == 0 ? '${g.title} is starting' : '${g.title} in $early minutes', g.league, 'game:${g.id}'));
        }
      }
      if (episodes) {
        for (final e in await _comingEpisodes()) {
          final at = DateTime.fromMillisecondsSinceEpoch(e['at'] as int);
          if (at.isBefore(now) || at.difference(now).inDays > 30) continue;
          soon.add((at, 'New episode of ${e['name']}', '${e['ep']}', 'series:${e['id']}'));
        }
      }
      soon.sort((a, b) => a.$1.compareTo(b.$1));
      await _n.cancelAll();
      var id = 1;
      for (final s in soon.take(60)) {
        await _n.zonedSchedule(
          id: id++,
          scheduledDate: tz.TZDateTime.from(s.$1.toUtc(), tz.UTC),
          notificationDetails: const NotificationDetails(iOS: DarwinNotificationDetails(presentAlert: true, presentSound: true)),
          androidScheduleMode: AndroidScheduleMode.inexactAllowWhileIdle,
          title: s.$2,
          body: s.$3,
          payload: s.$4,
        );
      }
    } catch (_) {
      // a notice not set isn't worth a message: the next change sets them again
    } finally {
      _planning = false;
    }
  }

  /// The episodes still to come of the series followed, read again at most twice a day (25 series at most,
  /// one after another, from the add-ons the series pages use).
  Future<List<Map<String, dynamic>>> _comingEpisodes() async {
    final p = _p!;
    final at = p.getInt('note_eps_at') ?? 0;
    final now = DateTime.now().millisecondsSinceEpoch;
    if (now - at < 12 * 3600000) {
      try {
        return (jsonDecode(p.getString('note_eps_list') ?? '[]') as List).map((e) => Map<String, dynamic>.from(e as Map)).toList();
      } catch (_) {}
    }
    final series = <String, String>{};
    for (final m in Store.i.library) {
      if ('${m['type']}' == 'series') series['${m['id']}'] = '${m['name'] ?? ''}';
    }
    for (final pr in Store.i.progress.values) {
      if (pr.type == 'series') series[pr.metaId] = pr.name;
    }
    final out = <Map<String, dynamic>>[];
    for (final e in series.entries.take(25)) {
      final m = await meta(Store.i.addons, 'series', e.key);
      if (m == null) continue;
      for (final ep in m.episodes) {
        final r = DateTime.tryParse(ep.released);
        if (r == null || r.millisecondsSinceEpoch <= now) continue;
        out.add({'id': e.key, 'name': m.name.isEmpty ? e.value : m.name, 'ep': 'S${ep.season} E${ep.episode}${ep.title.isEmpty ? '' : ' · ${ep.title}'}', 'at': r.millisecondsSinceEpoch});
      }
    }
    await p.setString('note_eps_list', jsonEncode(out));
    await p.setInt('note_eps_at', now);
    return out;
  }

  /// A notice tapped: the series' page, or the game.
  void _open(String what) {
    final nav = lumenNav.currentState;
    if (nav == null) return;
    if (what.startsWith('series:')) {
      final id = what.substring(7);
      final kept = firstOr(Store.i.library, (m) => '${m['id']}' == id);
      nav.push(ZoomRoute(builder: (_) => DetailsPage(Preview(kept ?? {'id': id, 'type': 'series'}))));
    } else if (what.startsWith('game:')) {
      final id = what.substring(5);
      final g = firstOr([...Sports.i.today, ...Sports.i.tomorrow], (x) => x.id == id);
      if (g != null) nav.push(MaterialPageRoute(builder: (_) => GamePage(g)));
    }
  }
}

/// Settings → The app → Notifications.
class NotesPage extends StatelessWidget {
  const NotesPage({super.key});
  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: Ink2.bg,
      appBar: AppBar(backgroundColor: Ink2.bg, title: const Text('Notifications')),
      body: ListenableBuilder(
        listenable: Notes.i,
        builder: (context, _) {
          final n = Notes.i;
          Future<void> turn(String what, bool on) async {
            final why = await n.set(what, on);
            if (why != null && context.mounted) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(why)));
          }

          return ListView(padding: const EdgeInsets.all(16), children: [
            const Padding(
              padding: EdgeInsets.fromLTRB(4, 0, 4, 12),
              child: Text('Made on this phone from what Lumen already knows. Nothing is sent anywhere for them.', style: TextStyle(color: Ink2.soft)),
            ),
            _card([
              SwitchListTile(
                value: n.episodes,
                activeThumbColor: Ink2.accent,
                title: const Text('New episodes'),
                subtitle: const Text('When a series in My list or Continue watching gets a new one', style: TextStyle(color: Ink2.soft)),
                onChanged: (v) => turn('eps', v),
              ),
              SwitchListTile(
                value: n.games,
                activeThumbColor: Ink2.accent,
                title: const Text('Your teams\' games'),
                subtitle: Text(Sports.i.teams.isEmpty ? 'Follow a team from one of its games first' : Sports.i.teams.values.map((t) => t[0]).join(', '),
                    style: const TextStyle(color: Ink2.soft)),
                onChanged: (v) => turn('games', v),
              ),
            ]),
            if (n.games) ...[
              const Padding(padding: EdgeInsets.fromLTRB(4, 20, 4, 8), child: Text('When', style: TextStyle(fontWeight: FontWeight.w700, color: Ink2.soft))),
              _card([
                for (final m in const [0, 15, 30])
                  ListTile(
                    title: Text(m == 0 ? 'As it starts' : '$m minutes before'),
                    trailing: n.early == m ? const Icon(Icons.check_rounded, color: Ink2.accent) : null,
                    onTap: () => n.setEarly(m),
                  ),
              ]),
            ],
            const Padding(
              padding: EdgeInsets.fromLTRB(4, 16, 4, 0),
              child: Text('Games are set for today and tomorrow, each time Sports reads the scores. Episodes are read again twice a day.',
                  style: TextStyle(color: Ink2.faint, fontSize: 13)),
            ),
          ]);
        },
      ),
    );
  }

  Widget _card(List<Widget> c) => Container(
        decoration: BoxDecoration(color: Ink2.card, borderRadius: BorderRadius.circular(16)),
        clipBehavior: Clip.antiAlias,
        child: Column(children: c),
      );
}
