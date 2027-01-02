import 'package:flutter/material.dart';

import 'game_facts.dart' show scoresBox;
import 'game_menu.dart';
import 'league_page.dart';
import 'prefs.dart';
import 'red_card.dart';
import 'sports.dart';
import 'sports_brain.dart';
import 'ui.dart';
import 'net_image.dart';

/// Sports as rows of scores, day by day, each competition a box of its own (Settings → Sports → List).
class ScoresPage extends StatefulWidget {
  const ScoresPage({super.key});
  @override
  State<ScoresPage> createState() => _ScoresPageState();
}

const _fifa = {
  'esp': 'es', 'ger': 'de', 'ita': 'it', 'fra': 'fr', 'usa': 'us', 'mex': 'mx', 'ned': 'nl', 'por': 'pt', 'tur': 'tr', 'ksa': 'sa', 'arg': 'ar',
  'bra': 'br', 'uru': 'uy', 'swe': 'se', 'sui': 'ch', 'slv': 'sv', 'rus': 'ru', 'per': 'pe', 'par': 'py', 'nor': 'no', 'kor': 'kr', 'jpn': 'jp',
  'hon': 'hn', 'gua': 'gt', 'gre': 'gr', 'ecu': 'ec', 'den': 'dk', 'crc': 'cr', 'col': 'co', 'chn': 'cn', 'chi': 'cl', 'bel': 'be', 'aut': 'at',
  'aus': 'au', 'can': 'ca', 'eng': 'gb-eng', 'sco': 'gb-sct',
};

const _country = {
  'es': 'Spain', 'de': 'Germany', 'it': 'Italy', 'fr': 'France', 'us': 'USA', 'mx': 'Mexico', 'nl': 'Netherlands', 'pt': 'Portugal', 'tr': 'Turkey',
  'sa': 'Saudi Arabia', 'ar': 'Argentina', 'br': 'Brazil', 'uy': 'Uruguay', 'se': 'Sweden', 'ch': 'Switzerland', 'sv': 'El Salvador', 'ru': 'Russia',
  'pe': 'Peru', 'py': 'Paraguay', 'no': 'Norway', 'kr': 'South Korea', 'jp': 'Japan', 'hn': 'Honduras', 'gt': 'Guatemala', 'gr': 'Greece',
  'ec': 'Ecuador', 'dk': 'Denmark', 'cr': 'Costa Rica', 'co': 'Colombia', 'cn': 'China', 'cl': 'Chile', 'be': 'Belgium', 'at': 'Austria',
  'au': 'Australia', 'ca': 'Canada', 'gb-eng': 'England', 'gb-sct': 'Scotland',
};

/// The flag a competition goes by ("gb-eng" for the Premier League), '' for internationals; US leagues the US'.
String leagueFlag(String path) {
  if (!path.startsWith('soccer/')) return const {'Football': 'us', 'Basketball': 'us', 'Baseball': 'us', 'Hockey': 'us'}[_sportOf(path)] ?? '';
  final slug = path.substring(7);
  final pre = slug.contains('.') ? slug.substring(0, slug.indexOf('.')) : slug;
  return _fifa[pre] ?? '';
}

/// "England" for "gb-eng"; '' when it isn't one country.
String countryOfFlag(String f) => _country[f] ?? '';

String _sportOf(String path) {
  for (final l in leagues) {
    if (l.path == path) return l.sport;
  }
  return '';
}

class _ScoresPageState extends State<ScoresPage> {
  int day = 0;
  bool liveOnly = false;
  String sport = 'All';
  final Set<String> closed = {};
  Future<List<Game>>? games;

  @override
  void initState() {
    super.initState();
    _load();
    Sports.i.keepFresh();
  }

  void _load({bool force = false}) => setState(() {
        games = Sports.i.dayOf(day, force: force);
      });

  String _dayName(int d) {
    if (d == 0) return liveOnly ? 'Ongoing' : 'Today';
    if (d == -1) return 'Yesterday';
    if (d == 1) return 'Tomorrow';
    final t = DateTime.now().add(Duration(days: d));
    const wd = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'], mo = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
    return '${wd[t.weekday - 1]}, ${mo[t.month - 1]} ${t.day}';
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: Colors.black,
      body: SafeArea(
        bottom: false,
        child: Column(children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(20, 10, 12, 4),
            child: Row(children: [
              const Expanded(child: Text('Sports', style: TextStyle(fontSize: 30, fontWeight: FontWeight.w700))),
              // scores on or off, so nothing spoils a replay
              ListenableBuilder(
                listenable: AppPrefs.i,
                builder: (context, _) => GestureDetector(
                  onTap: () => AppPrefs.i.set('live_scores', !AppPrefs.i.liveScores),
                  child: Container(
                    margin: const EdgeInsets.only(right: 8),
                    padding: const EdgeInsets.fromLTRB(12, 4, 6, 4),
                    decoration: BoxDecoration(color: const Color(0xFF1C1C1F), borderRadius: BorderRadius.circular(20)),
                    child: Row(children: [
                      const Text('Score', style: TextStyle(fontWeight: FontWeight.w700, fontSize: 15)),
                      const SizedBox(width: 6),
                      SizedBox(
                        height: 28,
                        child: FittedBox(
                          child: Switch(value: AppPrefs.i.liveScores, activeTrackColor: Ink2.accent, onChanged: (v) => AppPrefs.i.set('live_scores', v)),
                        ),
                      ),
                    ]),
                  ),
                ),
              ),
              GestureDetector(
                onTap: () => setState(() {
                  liveOnly = !liveOnly;
                  if (liveOnly) day = 0;
                  _load();
                }),
                child: Container(
                  padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 8),
                  decoration: BoxDecoration(color: liveOnly ? const Color(0xFF1F3A27) : const Color(0xFF1C1C1F), borderRadius: BorderRadius.circular(20)),
                  child: Row(children: [
                    Icon(Icons.circle, size: 11, color: liveOnly ? const Color(0xFF4ADE80) : Colors.white38),
                    const SizedBox(width: 6),
                    const Text('Live', style: TextStyle(fontWeight: FontWeight.w700, fontSize: 16)),
                  ]),
                ),
              ),
              IconButton(
                  tooltip: 'Choose sports and leagues',
                  onPressed: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const ChoosePage())),
                  icon: const Icon(Icons.tune_rounded)),
            ]),
          ),
          // only the sports with a game that day, as the other looks (the owner, 2027-01-02: cricket and others he never
          // has were up there)
          FutureBuilder<List<Game>>(future: games, builder: (context, snap) => ListenableBuilder(listenable: Sports.i, builder: (context, _) {
            final all = day == 0 ? Sports.i.today : snap.data ?? const <Game>[];
            final sports = <String>[];
            for (final l in Sports.i.ordered) {
              if (!sports.contains(l.sport) && !Sports.i.hidden.contains(l.name) && all.any((g) => g.sport == l.sport)) sports.add(l.sport);
            }
            // the one chosen stays, to get out of it on a day with none
            if (sport != 'All' && !sports.contains(sport)) sports.add(sport);
            if (sports.length < 2 && sport == 'All') return const SizedBox.shrink();
            return SizedBox(
              height: 44,
              child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.fromLTRB(16, 2, 16, 4), children: [
                for (final sp in ['All', ...sports])
                  Padding(
                    padding: const EdgeInsets.only(right: 8),
                    child: GestureDetector(
                      onTap: () => setState(() => sport = sp),
                      child: Container(
                        padding: const EdgeInsets.symmetric(horizontal: 14),
                        decoration: BoxDecoration(color: sport == sp ? Ink2.accent : const Color(0xFF1C1C1F), borderRadius: BorderRadius.circular(20)),
                        child: Tooltip(
                          message: sp == 'All' ? 'All' : sportNames[sp] ?? sp,
                          child: Center(
                            child: sp == 'All'
                                ? Text('All', style: TextStyle(fontWeight: FontWeight.w600, color: sport == sp ? Colors.white : Colors.white70))
                                : Icon(sportIcons[sp] ?? Icons.sports_rounded, size: 22, color: sport == sp ? Colors.white : Colors.white70),
                          ),
                        ),
                      ),
                    ),
                  ),
              ]),
            );
          })),
          DayStrip(
            from: -2,
            to: 6,
            day: day,
            name: _dayName,
            pick: (d) => setState(() {
              day = d;
              if (d != 0) liveOnly = false;
              _load();
            }),
          ),
          Expanded(
            child: FutureBuilder<List<Game>>(
              future: games,
              builder: (context, snap) {
                if (!snap.hasData) return const Center(child: CircularProgressIndicator());
                // today's list follows the scoreboard as it's read again
                return ListenableBuilder(
                  listenable: Sports.i,
                  builder: (context, _) {
                    var all = day == 0 ? Sports.i.today : [for (final g in snap.data!) if (!Sports.i.hidden.contains(g.league)) g];
                    if (liveOnly) all = all.where((g) => g.live).toList();
                    if (sport != 'All') all = all.where((g) => g.sport == sport).toList();
                    if (all.isEmpty) {
                      return Center(child: Text((liveOnly ? 'No game on right now.' : 'No games this day.'), style: const TextStyle(color: Ink2.soft)));
                    }
                    final boxes = <Widget>[];
                    // your teams' games in a box of their own, first
                    final mine0 = all.where(Sports.i.follows).toList();
                    if (mine0.isNotEmpty) {
                      boxes.add(_Box(const League('', 'Your teams', ''), mine0, closed.contains('Your teams'),
                          () => setState(() => closed.contains('Your teams') ? closed.remove('Your teams') : closed.add('Your teams'))));
                    }
                    for (final l in Sports.i.ordered) {
                      final mine = all.where((g) => g.league == l.name).toList()..sort((a, b) => a.startMs - b.startMs);
                      if (mine.isEmpty) continue;
                      boxes.add(_Box(l, mine, closed.contains(l.name), () => setState(() => closed.contains(l.name) ? closed.remove(l.name) : closed.add(l.name))));
                    }
                    return RefreshIndicator(
                      onRefresh: () async => _load(force: true),
                      child: ListView(padding: const EdgeInsets.fromLTRB(8, 6, 8, 40), children: boxes),
                    );
                  },
                );
              },
            ),
          ),
        ]),
      ),
    );
  }
}

class _Box extends StatelessWidget {
  final League l;
  final List<Game> games;
  final bool closed;
  final VoidCallback toggle;
  const _Box(this.l, this.games, this.closed, this.toggle);
  @override
  Widget build(BuildContext context) {
    final f = leagueFlag(l.path);
    final where = _country[f];
    return Container(
      margin: const EdgeInsets.only(bottom: 10),
      decoration: BoxDecoration(color: scoresBox, borderRadius: BorderRadius.circular(18)),
      clipBehavior: Clip.antiAlias,
      child: Column(children: [
        InkWell(
          // the name opens the competition; the arrow folds it
          onTap: l.path.isEmpty ? toggle : () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => LeaguePage(l))),
          child: Container(
            color: const Color(0xFF27272A),
            padding: const EdgeInsets.only(left: 12),
            height: 46,
            child: Row(children: [
              ClipOval(
                child: f.isEmpty
                    ? Container(width: 18, height: 18, color: Colors.white12, child: Icon(l.name == 'Your teams' ? Icons.star_rounded : sportIcons[l.sport] ?? Icons.public_rounded, size: 12))
                    : netImage('https://flagcdn.com/w80/$f.png', width: 18, height: 18, fit: BoxFit.cover,
                        errorBuilder: (_, __, ___) => Container(width: 18, height: 18, color: Colors.white12)),
              ),
              const SizedBox(width: 12),
              Expanded(
                  child: Text(where == null ? l.name : '$where - ${l.name}',
                      maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w700))),
              IconButton(
                  iconSize: 20,
                  onPressed: toggle,
                  icon: Icon(closed ? Icons.keyboard_arrow_down_rounded : Icons.keyboard_arrow_up_rounded, color: Colors.white60)),
            ]),
          ),
        ),
        if (!closed)
          for (var k = 0; k < games.length; k++) ...[
            if (k > 0) const Divider(height: 1, color: Color(0x12FFFFFF)),
            ScoreLine(games[k]),
          ],
      ]),
    );
  }
}

/// A side's name as a list has room for it: "Man United" (the scoreboard's own short one), else the whole.
String nickFor(Game g, bool home) {
  final n = home ? g.homeNick : g.awayNick;
  return n.isNotEmpty ? n : (home ? g.home : g.away);
}

/// One game in a row: its state at the left, the two sides around the score, which stays in the middle. Sizes as the
/// owner's picture (2027-01-02): large names on one line, little between the crests and the score.
class ScoreLine extends StatelessWidget {
  final Game g;
  const ScoreLine(this.g, {super.key});

  static const _num = TextStyle(fontSize: 18, height: 1.2, fontWeight: FontWeight.w700, color: Colors.white);

  /// "84'" is "84"; a longer clock ("5:19 - 4th") is as it comes.
  static String pillOf(Game g) {
    final t = g.clock.replaceAll(RegExp(r'\s*-\s*'), ' ').trim();
    if (g.live) return RegExp(r"^\d+'$").hasMatch(t) ? t.substring(0, t.length - 1) : (t.isEmpty ? 'LIVE' : t);
    if (g.state != 'post') return '';
    return t.isEmpty || t.toUpperCase().startsWith('FT') || t.toLowerCase().startsWith('final') ? 'FT' : t;
  }

  // a name on one line, or two when it has more than one word, a little smaller rather than cut inside a word
  Widget _name(String n, TextAlign at) => LayoutBuilder(builder: (context, box) {
        final scale = MediaQuery.textScalerOf(context), style = DefaultTextStyle.of(context).style;
        var size = 17.5;
        for (; size > 12; size -= 0.5) {
          final fits = n.split(' ').every((w) => (TextPainter(text: TextSpan(text: w, style: style.copyWith(fontSize: size)), textDirection: TextDirection.ltr, textScaler: scale, maxLines: 1)..layout()).width <= box.maxWidth);
          if (fits) break;
        }
        return Text(n, textAlign: at, maxLines: 2, overflow: TextOverflow.ellipsis, style: TextStyle(fontSize: size, height: 1.15));
      });

  @override
  Widget build(BuildContext context) {
    final pill = pillOf(g);
    final pre = g.state == 'pre';
    final score = pre ? clockOf(g.startMs).replaceFirst(' ', '\n') : scoreOf(g, sep: ' - ');
    void open() => Navigator.of(context).push(MaterialPageRoute(builder: (_) => GamePage(g)));
    return InkWell(
      onTap: open,
      onLongPress: () => gameMenu(context, g, open),
      child: Container(
        constraints: const BoxConstraints(minHeight: 66),
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
        child: Row(children: [
          Expanded(
            child: Row(children: [
              SizedBox(
                width: pill.length > 5 ? 50 : 32,
                child: pill.isEmpty
                    ? null
                    : FittedBox(
                        fit: BoxFit.scaleDown,
                        alignment: Alignment.centerLeft,
                        child: Container(
                          constraints: const BoxConstraints(minWidth: 25),
                          alignment: pill.length > 5 ? null : Alignment.center,
                          padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2),
                          decoration: BoxDecoration(color: g.live ? const Color(0xFF5CC97B) : const Color(0xFF38383B), borderRadius: BorderRadius.circular(12)),
                          child: Text(pill, maxLines: 1, style: TextStyle(color: g.live ? Colors.black : Colors.white60, fontWeight: FontWeight.w700, fontSize: 13)),
                        ),
                      ),
              ),
              const SizedBox(width: 4),
              Expanded(child: _name(nickFor(g, true), TextAlign.right)),
            ]),
          ),
          const SizedBox(width: 9),
          TeamBadge(g.homeLogo, size: 28),
          SizedBox(
            width: score.length > 7 && !pre ? 76 : 52,
            child: Center(
              child: FittedBox(
                fit: BoxFit.scaleDown,
                child: !pre && AppPrefs.i.liveScores && g.homeReds + g.awayReds > 0
                    ? Row(mainAxisSize: MainAxisSize.min, children: [
                        CardedScore(g.homeScore, g.homeReds, _num),
                        const Text(' - ', style: _num),
                        CardedScore(g.awayScore, g.awayReds, _num),
                      ])
                    : Text(score, textAlign: TextAlign.center, style: pre ? _num.copyWith(fontSize: 15.5, color: Colors.white54) : _num),
              ),
            ),
          ),
          TeamBadge(g.awayLogo, size: 28),
          const SizedBox(width: 9),
          Expanded(child: _name(nickFor(g, false), TextAlign.left)),
        ]),
      ),
    );
  }
}
