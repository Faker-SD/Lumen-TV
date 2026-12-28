import 'dart:async';

import 'addons.dart';
import 'play_prefs.dart';
import 'sports_brain.dart';
import 'store.dart';

/// The live events the add-ons list (a "Live Sports" catalog: "Warriors vs Lakers"), found for a game so its
/// page offers them beside the Live TV channels (the owner, 2026-12-04).
class AddonEvents {
  AddonEvents._();
  static final AddonEvents i = AddonEvents._();

  /// The game whose add-on event is playing, with every add-on's event for it as its page found them: the
  /// player's Sources offers the others' sources too (the owner, 2026-12-21, as on the TV).
  ({Game game, List<(Addon, Preview)> events})? playing;

  List<(Addon, Preview)> _all = [];
  DateTime _at = DateTime(2000);
  Future<List<(Addon, Preview)>>? _asking;

  /// Asked again sooner when an add-on didn't answer in time last round.
  bool _short = false;

  /// Each live catalog's last good answer: one that's slow or comes back empty for a moment is shown with what it
  /// had (the owner, 2026-12-16: a game's Add-ons came up empty, as Movies' Live Now did the day before).
  final Map<String, (List<Preview>, DateTime)> _last = {};

  Future<List<Preview>> _ask(Addon a, Catalog c) {
    final k = '${a.url}|${c.type}|${c.id}';
    List<Preview>? had() {
      final w = _last[k];
      return w != null && DateTime.now().difference(w.$2).inMinutes < 30 ? w.$1 : null;
    }

    // the answer kept whenever it comes, even after we stopped waiting for it
    final asked = catalog(a, c).then((l) {
      if (l.isNotEmpty) _last[k] = (l, DateTime.now());
      return l;
    });
    return asked.timeout(const Duration(seconds: 8), onTimeout: () {
      _short = true;
      return had() ?? const <Preview>[];
    }).then((l) => l.isEmpty ? (had() ?? l) : l, onError: (_) {
      _short = true;
      return had() ?? const <Preview>[];
    });
  }

  final Map<String, Map<String, String>> _names = {};

  // Each add-on's part of the reading going on, or the last one, by its address.
  final Map<String, Future<List<(Addon, Preview)>>> _parts = {};

  /// One add-on's live catalogs. An event listed without its name (the owner's Sports Streams, 2026-12-08) is asked
  /// for it, so it can be matched to its game and shown by name; at most 60, none waited on past 6 seconds.
  Future<List<(Addon, Preview)>> _read(Addon a) async {
    final out = <(Addon, Preview)>[];
    await Future.wait([
      for (final c in a.catalogs.where((c) => liveCatalogOf(a, c)))
        // a slow add-on isn't waited for past 8 seconds (the owner, 2026-12-08: Multi said Finding, then nothing)
        _ask(a, c).then((l) {
          for (final p in l) {
            if (!calledOff(p)) out.add((a, p));
          }
        }, onError: (_) {}),
    ]);
    // a name once asked for is kept: an event keeps its own
    for (var k = 0; k < out.length; k++) {
      final n = _names['${a.url}|${out[k].$2.id}'];
      if (n != null && out[k].$2.name.trim().isEmpty) out[k] = (out[k].$1, Preview({...out[k].$2.raw, ...n}));
    }
    final blank = [
      for (var k = 0; k < out.length; k++)
        if (out[k].$2.name.trim().isEmpty && '${out[k].$2.raw['title'] ?? ''}'.trim().isEmpty) k
    ].take(60).toList();
    await Future.wait([
      for (final k in blank)
        meta([out[k].$1], out[k].$2.type, out[k].$2.id).timeout(const Duration(seconds: 6), onTimeout: () => null).then((m) {
          final n = m == null ? '' : '${m.raw['name'] ?? m.raw['title'] ?? ''}'.trim();
          if (n.isEmpty) return;
          final said = <String, String>{'name': n, if (m!.description.isNotEmpty && out[k].$2.description.isEmpty) 'description': m.description};
          if (_names.length > 2000) _names.clear();
          _names['${a.url}|${out[k].$2.id}'] = said;
          out[k] = (out[k].$1, Preview({...out[k].$2.raw, ...said}));
        }, onError: (_) {}),
    ]);
    return out;
  }

  /// Every live catalog of every add-on that's on, kept 3 minutes (30 seconds when one didn't answer in time).
  Future<List<(Addon, Preview)>> all() {
    final age = DateTime.now().difference(_at).inSeconds;
    if (age < (_short ? 30 : 180)) return Future.value(_all);
    return _asking ??= () async {
      _short = false;
      final out = <(Addon, Preview)>[];
      _parts.clear();
      final asks = [
        for (final a in Store.i.addons)
          // as each answers, as before
          (_parts[a.url] = _read(a)).then<void>(out.addAll, onError: (_) {}),
      ];
      try {
        await Future.wait(asks);
        _all = out;
        _at = DateTime.now();
        return out;
      } finally {
        _asking = null;
      }
    }();
  }

  static bool _isIt(Preview p, Game g) => eventIsGame('${p.name} ${p.description}', home: g.home, away: g.away, homeShort: g.homeShort, awayShort: g.awayShort);

  /// [g]'s event from the first add-on, in the owner's order, that has something to play for it, with its sources; the
  /// ones after it aren't waited for. A reading some minutes old has the game just as well (it's read again behind).
  Future<(Addon, Preview, List<Source>)?> first(Game g) async {
    if (norm(g.home).isEmpty || norm(g.away).isEmpty) return null;
    final had = DateTime.now().difference(_at).inMinutes < 10 ? _all : const <(Addon, Preview)>[];
    final asked = all().catchError((Object _) => <(Addon, Preview)>[]);
    for (final a in List.of(Store.i.addons)) {
      if (!a.catalogs.any((c) => liveCatalogOf(a, c))) continue;
      List<(Addon, Preview)> its(List<(Addon, Preview)> l) => [for (final e in l) if (e.$1.url == a.url && _isIt(e.$2, g)) e];
      var l = its(had);
      if (l.isEmpty) l = its(await (_parts[a.url] ?? asked).catchError((Object _) => <(Addon, Preview)>[]));
      for (final e in l) {
        final got = await sources([a], e.$2.type, e.$2.id).catchError((Object _) => <Source>[]);
        final can = PlayPrefs.i.pick(got.where((s) => !s.unplayable).toList());
        if (can.isNotEmpty) return (e.$1, e.$2, can);
      }
    }
    return null;
  }

  /// Read ahead while Sports is on screen, so a game pressed starts at once (the owner, 2026-12-27).
  void warm() {
    if (DateTime.now().difference(_at).inSeconds >= 180) unawaited(all().then((_) {}, onError: (_) {}));
  }

  /// The add-ons' events that are this game (eventIsGame: both sides named, not too strictly), once each.
  Future<List<(Addon, Preview)>> forGame(Game g) async {
    if (norm(g.home).isEmpty || norm(g.away).isEmpty) return [];
    final seen = <String>{};
    final out = <(Addon, Preview)>[];
    for (final e in await all()) {
      if (!_isIt(e.$2, g)) continue;
      if (seen.add('${e.$1.url}|${e.$2.id}')) out.add(e);
    }
    return out;
  }
}

/// Whether an addon's event names this game, not too strictly (the owner, 2026-12-06: "Athletic Bilbao vs
/// Real Madrid" is the game ESPN calls Athletic Club v Real Madrid). A side is named by its full name,
/// a well-known other name, its short name, or any word of its name that's its own (four letters or more, not
/// one many clubs share, not in the other side's name), where before only its last word counted. The game is
/// the event when both sides are named. A word followed by a club word the team doesn't have ("Manchester City"
/// for Manchester United) doesn't count.
bool eventIsGame(String event, {required String home, required String away, String homeShort = '', String awayShort = ''}) {
  final t = ' ${norm(event)} ';
  final h = norm(home), a = norm(away);
  if (h.isEmpty || a.isEmpty) return false;
  final hw = h.split(' ').toSet(), aw = a.split(' ').toSet();
  final both = hw.intersection(aw);
  bool named(String full, Set<String> words, String short) {
    final mine = full.split(' ');
    final tokens = t.trim().split(' ');
    // "Manchester City" isn't Manchester United, "Los Angeles Clippers" isn't the Lakers: a word of the name's
    // start counts when what follows it is the name's next word, a short tag ("BK", "04") or the end
    bool after(String n, String next) {
      final i = mine.indexOf(n);
      if (_shared.contains(next) && !words.contains(next)) return false;
      return i < 0 || i == mine.length - 1 || next == mine[i + 1] || next.length <= 3 || _between.contains(next);
    }

    bool hit(String n) {
      if (n.contains(' ')) {
        var at = t.indexOf(' $n ');
        while (at >= 0) {
          final rest = t.substring(at + n.length + 2).split(' ');
          if (after(n, rest.isEmpty ? '' : rest.first)) return true;
          at = t.indexOf(' $n ', at + 1);
        }
        return false;
      }
      // one word, or one spelled a little apart: "Rennes" for Rennais, "Brest" for Brestois (the owner, 2026-12-06)
      for (var j = 0; j < tokens.length; j++) {
        if ((tokens[j] == n || _near(n, tokens[j])) && after(n, j + 1 < tokens.length ? tokens[j + 1] : '')) return true;
      }
      return false;
    }

    final strong = {
      full,
      ...?_otherNames[full],
      if (norm(short).length >= 4) norm(short),
      for (final w in words)
        if (w.length >= 4 && !_shared.contains(w) && !_generic.contains(w) && !both.contains(w)) w,
    };
    return strong.any(hit);
  }

  return named(h, hw, homeShort) && named(a, aw, awayShort);
}

/// Two spellings of one name: the same start, four letters or more and most of the shorter word.
bool _near(String a, String b) {
  if (a.length < 4 || b.length < 4) return false;
  var k = 0;
  while (k < a.length && k < b.length && a[k] == b[k]) {
    k++;
  }
  final short = a.length < b.length ? a.length : b.length;
  return k >= 4 && k * 10 >= short * 6;
}

/// Words between the two sides of an event's name.
const _between = {'vs', 'versus', 'contra', 'live', 'today', 'tonight'};

/// Words in many names that say nothing of which club: never a match on their own.
const _generic = {'fc', 'cf', 'sc', 'ac', 'afc', 'cd', 'ud', 'sd', 'ss', 'as', 'us', 'de', 'del', 'la', 'le', 'the', 'and', 'club', 'football', 'calcio', 'team'};

/// Other names the addons use for some clubs.
const _otherNames = {
  'athletic club': ['bilbao', 'athletic bilbao'],
  'paris saint germain': ['psg'],
  'internazionale': ['inter', 'inter milan'],
  'manchester united': ['man utd', 'man united'],
  'manchester city': ['man city'],
  'wolverhampton wanderers': ['wolves'],
  'tottenham hotspur': ['spurs'],
  'bayern munich': ['bayern munchen'],
  'borussia dortmund': ['bvb'],
  'borussia monchengladbach': ['gladbach'],
  'atletico madrid': ['atleti'],
  'sporting cp': ['sporting lisbon'],
  'nottingham forest': ['forest'],
  'sheffield wednesday': ['wednesday'],
};

const _shared = {'united', 'city', 'town', 'county', 'club', 'real', 'athletic', 'sporting', 'rovers', 'wanderers', 'albion', 'state', 'america', 'football', 'stade', 'olympique', 'racing'};
