import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'addons.dart';
import 'calendar_brain.dart';
import 'lane.dart';
import 'saga_brain.dart';
import 'seen.dart';
import 'store.dart';

/// The sagas and how far along each is (the owner, 2027-01-01).
class Sagas extends ChangeNotifier {
  Sagas._();
  static final Sagas i = Sagas._();
  static const _key = 'saga_seasons';

  List<Saga> all = const [];

  /// Each series' episodes out, by season, as its add-on last said them; asked again after a day.
  Map<String, Map<int, List<String>>> seasons = {};
  final Map<String, int> _at = {};

  /// Ids that turned out to be another title.
  final Set<String> wrong = {};
  final Set<String> _checked = {};
  Future<void>? _loading;

  Future<void> load() => _loading ??= _load();

  Future<void> _load() async {
    await Seen.i.load();
    try {
      all = readSagas(jsonDecode(await rootBundle.loadString('assets/sagas/sagas.json')));
      final raw = (await SharedPreferences.getInstance()).getString(_key);
      if (raw != null) {
        for (final e in (jsonDecode(raw) as Map).entries) {
          _at['${e.key}'] = (e.value['at'] as num).toInt();
          seasons['${e.key}'] = {for (final s in (e.value['s'] as Map).entries) int.parse('${s.key}'): [for (final x in s.value as List) '$x']};
        }
      }
    } catch (_) {
      // the seasons are asked anew
    }
    notifyListeners();
  }

  /// For tests: these, asking nothing.
  void show(List<Saga> l, Map<String, Map<int, List<String>>> s) {
    all = l;
    seasons = s;
    _loading = Future.value();
    notifyListeners();
  }

  Future<void> _keep() async => (await SharedPreferences.getInstance()).setString(
      _key,
      jsonEncode({
        for (final e in seasons.entries)
          e.key: {
            'at': _at[e.key] ?? 0,
            's': {for (final s in e.value.entries) '${s.key}': s.value},
          },
      }));

  /// Those begun, first in the row and in "Started".
  bool Function(Saga s) get begun {
    final seasons = seasonsSeen(Seen.i.allDone);
    return (s) => sagaBegun(s, count(s), seasons);
  }

  /// The seasons of every series begun, asked without its saga being opened: how far along shows then too.
  Future<void> ahead() async {
    await load();
    final had = seasonsSeen(Seen.i.allDone);
    final l = <String, SagaTitle>{for (final s in all) for (final t in s.titles) if (!t.film && had.contains(t.id)) t.id: t};
    if (l.isNotEmpty) await _ask(l);
  }

  /// A saga opened: its series' seasons asked, and each title checked to be the one meant, four at a time.
  Future<void> open(Saga s) async {
    await load();
    await _ask({for (final t in s.titles) t.id: t});
  }

  Future<void> _ask(Map<String, SagaTitle> ids) async {
    final now = DateTime.now();
    final lane = Lane(4);
    var asked = false;
    await Future.wait([
      for (final t in ids.values)
        if (t.film ? !_checked.contains(t.id) : now.millisecondsSinceEpoch - (_at[t.id] ?? 0) > 24 * 3600 * 1000 || !_checked.contains(t.id))
          lane.run(() async {
            try {
              final m = await meta(Store.i.addons, t.type, t.id).timeout(const Duration(seconds: 20));
              if (m == null) return;
              _checked.add(t.id);
              if (!sameTitle(t, m.name, m.year)) {
                wrong.add(t.id);
              } else if (!t.film) {
                seasons[t.id] = seasonsOut([for (final e in m.episodes) AirEp(e.id, e.season, e.episode, '', '', e.released)], now);
                _at[t.id] = now.millisecondsSinceEpoch;
                asked = true;
              }
              notifyListeners();
            } catch (_) {
              // no answer: its poster shows, and nothing is known of its episodes
            }
          }),
    ]);
    if (asked) await _keep();
  }

  double done(SagaTitle t) {
    final p = Store.i.progress[t.id];
    return stopDone(t, seen: Seen.i.done, out: seasons[t.id], part: t.film && p != null && !p.finished ? p.done : 0);
  }

  /// (seen, all) of a saga's titles.
  (int, int) count(Saga s) {
    final l = s.titles.where((t) => !wrong.contains(t.id));
    return (l.where((t) => done(t) >= 1).length, l.length);
  }

  /// Seen or not, by hand: a film, or every episode out of a season.
  Future<void> mark(SagaTitle t, bool seen) async {
    if (t.film) {
      await Seen.i.mark(t.id, seen);
    } else {
      await Seen.i.markAll(episodesOf(t, seasons[t.id]), seen);
    }
    // seen: off Continue watching too (the owner, 2027-01-01); a series only when it was left at one of these
    final p = Store.i.progress[t.id];
    if (seen && p != null && (t.film || episodesOf(t, seasons[t.id]).contains(p.videoId))) await Store.i.forget(t.id);
    notifyListeners();
    Store.i.touched();
  }

  void changed() => notifyListeners();
}
