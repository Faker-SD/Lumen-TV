import 'addons.dart';
import 'sports_brain.dart';
import 'store.dart';

/// The live events the add-ons list (a "Live Sports" catalog: "Warriors vs Lakers"), found for a game so its
/// page offers them beside the Live TV channels (the owner, 2026-12-04).
class AddonEvents {
  AddonEvents._();
  static final AddonEvents i = AddonEvents._();

  List<(Addon, Preview)> _all = [];
  DateTime _at = DateTime(2000);
  Future<List<(Addon, Preview)>>? _asking;

  static bool liveCatalog(Catalog c) => !const {'movie', 'series', 'anime'}.contains(c.type);

  /// Every live catalog of every add-on that's on, kept 3 minutes.
  Future<List<(Addon, Preview)>> all() {
    if (DateTime.now().difference(_at).inMinutes < 3) return Future.value(_all);
    return _asking ??= () async {
      final out = <(Addon, Preview)>[];
      final asks = <Future<void>>[];
      for (final a in Store.i.addons) {
        for (final c in a.catalogs.where(liveCatalog)) {
          asks.add(catalog(a, c).then((l) {
            for (final p in l) {
              out.add((a, p));
            }
          }));
        }
      }
      await Future.wait(asks);
      _all = out;
      _at = DateTime.now();
      _asking = null;
      return out;
    }();
  }

  /// The add-ons' events that are this game: both teams named in it (their full names, their nicknames or
  /// their short names), once each.
  Future<List<(Addon, Preview)>> forGame(Game g) async {
    final sides = [_names(g.home, g.homeShort), _names(g.away, g.awayShort)];
    if (sides.any((s) => s.isEmpty)) return [];
    final seen = <String>{};
    final out = <(Addon, Preview)>[];
    for (final e in await all()) {
      final t = ' ${norm('${e.$2.name} ${e.$2.description}')} ';
      if (!sides.every((s) => s.any((n) => t.contains(' $n ')))) continue;
      if (seen.add('${e.$1.url}|${e.$2.id}')) out.add(e);
    }
    return out;
  }

  static List<String> _names(String full, String short) {
    final f = norm(full);
    if (f.isEmpty) return [];
    final words = f.split(' ');
    return {
      f,
      // the nickname ("warriors"), not a word many teams share ("united", "city")
      if (words.length > 1 && words.last.length >= 4 && !_shared.contains(words.last)) words.last,
      if (norm(short).length >= 4) norm(short),
    }.toList();
  }
}

const _shared = {'united', 'city', 'town', 'county', 'club', 'real', 'athletic', 'sporting', 'rovers', 'wanderers', 'albion', 'state', 'america', 'football'};
