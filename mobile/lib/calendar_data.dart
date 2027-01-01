import 'dart:convert';
import 'dart:io';

import 'package:flutter/foundation.dart';
import 'package:path_provider/path_provider.dart';

import 'addons.dart';
import 'calendar_brain.dart';
import 'lane.dart';
import 'seen.dart';
import 'shelf_data.dart';
import 'shelf_brain.dart' show lastOut;
import 'store.dart';

/// Your series' coming episodes, and your saved films' day: My list and Continue watching, their dates from the add-ons.
/// Kept on the phone, so the calendar is there at once; each title's asked again once a day.
class Calendar extends ChangeNotifier {
  Calendar._();
  static final Calendar i = Calendar._();

  Map<String, AirShow> _kept = {};
  Map<DateTime, List<Airing>> days = const {};
  bool loading = false, _read = false;

  /// Titles whose dates are still being asked, and all of them.
  int left = 0, total = 0;

  /// What's known of a title: its name, its pictures, its dates.
  AirShow? known(String id) => _kept[id];

  static const _most = 200;

  /// What's yours: saved, then being watched, each once. (The IPTV's own have no dates.)
  static List<Map<String, String>> yours() {
    final out = <String, Map<String, String>>{};
    void put(String id, String type, String name, String poster, String back) {
      if (id.isEmpty || id.startsWith('iptv:') || !const {'series', 'anime', 'movie'}.contains(type)) return;
      out.putIfAbsent(id, () => {'id': id, 'type': type, 'name': name, 'poster': poster, 'back': back});
    }

    for (final m in Store.i.library) {
      put('${m['id'] ?? ''}', '${m['type'] ?? ''}', '${m['name'] ?? ''}', '${m['poster'] ?? ''}', '${m['background'] ?? ''}');
    }
    for (final p in Store.i.going) {
      if (p.type != 'movie') put(p.metaId, p.type, p.name, p.poster, '');
    }
    return out.values.take(_most).toList();
  }

  static Future<File> _file() async => File('${(await getApplicationSupportDirectory()).path}/calendar2.json');

  void _sort(Iterable<String> ids) {
    days = airings([for (final id in ids) if (_kept[id] != null) _kept[id]!]);
    notifyListeners();
  }

  /// The series seen to some point and not on any row: their new seasons come out too. Newest seen first.
  static List<Map<String, String>> _seenOnly(Set<String> had, String kind) {
    final l = Seen.i.titles().entries.where((e) => e.value.$1 == kind && !had.contains(e.key)).toList()..sort((a, b) => b.value.$2.compareTo(a.value.$2));
    return [for (final e in l.take(_most)) {'id': e.key, 'type': kind, 'name': '', 'poster': '', 'back': ''}];
  }

  /// [films]: the films seen too, for the Library, which has to say their names. They have no day on the calendar.
  Future<void> load({bool again = false, bool films = false}) async {
    if (loading) return;
    loading = true;
    try {
      if (!_read) {
        _read = true;
        try {
          final j = jsonDecode(await (await _file()).readAsString()) as List;
          _kept = {for (final x in j) '${(x as Map)['id']}': AirShow.of(x)};
        } catch (_) {
          // the first time, or not readable: asked anew
        }
      }
      await Seen.i.load();
      await ShelfData.i.load();
      final quiet = ShelfData.i.quiet();
      final mine = yours()..removeWhere((m) => quiet.contains(m['id']));
      mine.addAll(_seenOnly({for (final m in mine) m['id']!}, 'series').where((m) => !quiet.contains(m['id'])));
      final ids = [for (final m in mine) m['id']!];
      _sort(ids);
      final now = DateTime.now();
      final ask = [
        for (final m in mine)
          if (again || _kept[m['id']] == null || now.millisecondsSinceEpoch - _kept[m['id']]!.at > askAgainMs(_kept[m['id']]!, now)) m,
        if (films)
          for (final m in _seenOnly(ids.toSet(), 'movie'))
            if (_kept[m['id']] == null) m,
      ];
      total = left = ask.length;
      if (ask.isEmpty) return;
      notifyListeners();
      final lane = Lane(4);
      var drawn = DateTime.now();
      await Future.wait([
        for (final m in ask)
          lane.run(() async {
            final s = await _one(m, now);
            left--;
            // one that didn't answer keeps what was known
            if (s != null) _kept[s.id] = s;
            if (DateTime.now().difference(drawn).inMilliseconds > 400) {
              drawn = DateTime.now();
              _sort(ids);
            }
          }),
      ]);
      await (await _file()).writeAsString(jsonEncode([for (final s in _kept.values) s.toJson()]));
      _sort(ids);
    } catch (_) {
      // no room to keep it: shown all the same
    } finally {
      loading = false;
      left = 0;
      notifyListeners();
    }
  }

  static Future<AirShow?> _one(Map<String, String> m, DateTime now) async {
    try {
      final x = await meta(Store.i.addons, m['type']!, m['id']!).timeout(const Duration(seconds: 20));
      if (x == null) return null;
      final film = m['type'] == 'movie';
      final eps = [for (final e in x.episodes) AirEp(e.id, e.season, e.episode, e.title, e.thumbnail, e.released)];
      // its last one out is always kept: whether the series was seen to its end
      final last = film ? null : lastOut(eps, now);
      return AirShow(
        m['id']!,
        m['type']!,
        x.name.isNotEmpty ? x.name : m['name']!,
        m['poster']!.isNotEmpty ? m['poster']! : x.poster,
        x.background.isNotEmpty ? x.background : m['back']!,
        film
            ? [if (worthKeeping('${x.raw['released'] ?? ''}', now)) AirEp(x.id, 0, 0, '', '', '${x.raw['released']}')]
            : [...eps.where((e) => worthKeeping(e.released, now)), if (last != null && !worthKeeping(last.released, now)) last],
        now.millisecondsSinceEpoch,
      );
    } catch (_) {
      return null;
    }
  }

  /// For tests: these, as if they had been read.
  @visibleForTesting
  void show(List<AirShow> l) {
    _kept = {for (final s in l) s.id: s};
    _sort(_kept.keys.toList());
  }
}
