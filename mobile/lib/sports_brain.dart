import 'dart:convert';

import 'livetv.dart' show countryOf;

/// The games and which of your channels carry them: Lumen on the TV's own reading (Sports.java,
/// Usual.java), the same rules, for the phone. Pure Dart, so the finding runs off the screen's thread.

class League {
  final String path, name, sport;
  const League(this.path, this.name, this.sport);
}

/// The competitions Lumen knows; the ones the owner added himself join at the end (addedLeagues).
const builtInLeagues = <League>[
  League('soccer/mex.1', 'Liga MX', 'Soccer'),
  League('soccer/uefa.champions', 'Champions League', 'Soccer'),
  League('soccer/eng.1', 'Premier League', 'Soccer'),
  League('soccer/esp.1', 'LaLiga', 'Soccer'),
  League('soccer/ger.1', 'Bundesliga', 'Soccer'),
  League('soccer/ita.1', 'Serie A', 'Soccer'),
  League('soccer/fra.1', 'Ligue 1', 'Soccer'),
  League('soccer/usa.1', 'MLS', 'Soccer'),
  League('soccer/arg.1', 'Liga Profesional Argentina', 'Soccer'),
  League('soccer/bra.1', 'Brasileirão', 'Soccer'),
  League('soccer/uefa.europa', 'Europa League', 'Soccer'),
  League('soccer/uefa.europa.conf', 'Conference League', 'Soccer'),
  League('soccer/fifa.cwc', 'Club World Cup', 'Soccer'),
  League('football/nfl', 'NFL', 'Football'),
  League('basketball/nba', 'NBA', 'Basketball'),
  League('baseball/mlb', 'MLB', 'Baseball'),
  League('hockey/nhl', 'NHL', 'Hockey'),
  League('football/college-football', 'NCAAF', 'Football'),
  League('basketball/mens-college-basketball', 'NCAAM', 'Basketball'),
  League('basketball/wnba', 'WNBA', 'Basketball'),
  League('soccer/ned.1', 'Eredivisie', 'Soccer'),
  League('soccer/por.1', 'Primeira Liga', 'Soccer'),
  League('soccer/sco.1', 'Scottish Premiership', 'Soccer'),
  League('soccer/bel.1', 'Belgian Pro League', 'Soccer'),
  League('soccer/tur.1', 'Süper Lig', 'Soccer'),
  League('soccer/ksa.1', 'Saudi Pro League', 'Soccer'),
  League('soccer/gre.1', 'Greek Super League', 'Soccer'),
  League('soccer/aut.1', 'Austrian Bundesliga', 'Soccer'),
  League('soccer/sui.1', 'Swiss Super League', 'Soccer'),
  League('soccer/den.1', 'Danish Superliga', 'Soccer'),
  League('soccer/nor.1', 'Eliteserien', 'Soccer'),
  League('soccer/swe.1', 'Allsvenskan', 'Soccer'),
  League('soccer/eng.2', 'Championship', 'Soccer'),
  League('soccer/eng.3', 'League One', 'Soccer'),
  League('soccer/esp.2', 'LaLiga 2', 'Soccer'),
  League('soccer/ger.2', '2. Bundesliga', 'Soccer'),
  League('soccer/ita.2', 'Serie B', 'Soccer'),
  League('soccer/fra.2', 'Ligue 2', 'Soccer'),
  League('soccer/mex.2', 'Liga de Expansión MX', 'Soccer'),
  League('soccer/usa.usl.1', 'USL Championship', 'Soccer'),
  League('soccer/eng.fa', 'FA Cup', 'Soccer'),
  League('soccer/eng.league_cup', 'Carabao Cup', 'Soccer'),
  League('soccer/esp.copa_del_rey', 'Copa del Rey', 'Soccer'),
  League('soccer/ger.dfb_pokal', 'DFB-Pokal', 'Soccer'),
  League('soccer/ita.coppa_italia', 'Coppa Italia', 'Soccer'),
  League('soccer/fra.coupe_de_france', 'Coupe de France', 'Soccer'),
  League('soccer/usa.open', 'U.S. Open Cup', 'Soccer'),
  League('soccer/mex.copa_mx', 'Copa MX', 'Soccer'),
  League('soccer/conmebol.libertadores', 'Libertadores', 'Soccer'),
  League('soccer/conmebol.sudamericana', 'Sudamericana', 'Soccer'),
  League('soccer/concacaf.champions', 'Concacaf Champions Cup', 'Soccer'),
  League('soccer/concacaf.leagues.cup', 'Leagues Cup', 'Soccer'),
  League('soccer/bra.copa_do_brazil', 'Copa do Brasil', 'Soccer'),
  League('soccer/arg.copa', 'Copa Argentina', 'Soccer'),
  League('soccer/arg.copa_lpf', 'Copa de la Liga', 'Soccer'),
  League('soccer/col.1', 'Liga BetPlay', 'Soccer'),
  League('soccer/chi.1', 'Primera División de Chile', 'Soccer'),
  League('soccer/per.1', 'Liga 1 Perú', 'Soccer'),
  League('soccer/uru.1', 'Primera División de Uruguay', 'Soccer'),
  League('soccer/ecu.1', 'LigaPro Ecuador', 'Soccer'),
  League('soccer/par.1', 'Primera División de Paraguay', 'Soccer'),
  League('soccer/crc.1', 'Primera División de Costa Rica', 'Soccer'),
  League('soccer/hon.1', 'Liga Nacional de Honduras', 'Soccer'),
  League('soccer/gua.1', 'Liga Nacional de Guatemala', 'Soccer'),
  League('soccer/slv.1', 'Primera División de El Salvador', 'Soccer'),
  League('soccer/jpn.1', 'J1 League', 'Soccer'),
  League('soccer/aus.1', 'A-League', 'Soccer'),
  League('tsdb/4689', 'K League 1', 'Soccer'),
  League('soccer/uefa.nations', 'Nations League', 'Soccer'),
  League('soccer/concacaf.nations.league', 'Concacaf Nations League', 'Soccer'),
  League('soccer/caf.nations', 'Africa Cup of Nations', 'Soccer'),
  League('soccer/fifa.worldq.uefa', 'WC Qualifying UEFA', 'Soccer'),
  League('soccer/fifa.worldq.conmebol', 'WC Qualifying CONMEBOL', 'Soccer'),
  League('soccer/fifa.worldq.concacaf', 'WC Qualifying Concacaf', 'Soccer'),
  League('soccer/uefa.euro', 'Euro', 'Soccer'),
  League('soccer/conmebol.america', 'Copa América', 'Soccer'),
  League('soccer/concacaf.gold', 'Gold Cup', 'Soccer'),
  League('soccer/fifa.friendly', 'Internationals', 'Soccer'),
  League('soccer/club.friendly', 'Club Friendlies', 'Soccer'),
  // more competitions (the owner, 2026-12-08: Al Nassr's game of the day wasn't there)
  League('soccer/afc.champions', 'AFC Champions League Elite', 'Soccer'),
  League('soccer/afc.cup', 'AFC Champions League Two', 'Soccer'),
  League('soccer/ksa.kings.cup', 'King\'s Cup', 'Soccer'),
  // not on ESPN: TheSportsDB's, free (the owner, 2026-12-23)
  League('tsdb/5650', 'Saudi Super Cup', 'Soccer'),
  League('soccer/uefa.super_cup', 'UEFA Super Cup', 'Soccer'),
  League('soccer/esp.super_cup', 'Supercopa de España', 'Soccer'),
  League('soccer/ita.super_cup', 'Supercoppa Italiana', 'Soccer'),
  League('soccer/fra.super_cup', 'Trophée des Champions', 'Soccer'),
  League('soccer/ger.super_cup', 'DFL-Supercup', 'Soccer'),
  League('soccer/eng.charity', 'Community Shield', 'Soccer'),
  // the rest of ESPN's football competitions (the owner, 2026-12-22: more were missing)
  League('soccer/campeones.cup', 'Campeones Cup', 'Soccer'),
  League('soccer/usa.nwsl.cup', 'NWSL Challenge Cup', 'Soccer'),
  League('soccer/ger.playoff.relegation', 'Bundesliga Playoff', 'Soccer'),
  League('soccer/eng.w.1', 'Women\'s Super League', 'Soccer'),
  League('soccer/fifa.wcq.ply', 'World Cup Qualifying Playoffs', 'Soccer'),
  League('soccer/fifa.worldq.afc', 'World Cup Qualifying AFC', 'Soccer'),
  League('soccer/fifa.worldq.caf', 'World Cup Qualifying CAF', 'Soccer'),
  League('soccer/uefa.champions_qual', 'Champions League Qualifying', 'Soccer'),
  League('soccer/eng.w.fa', 'Women\'s FA Cup', 'Soccer'),
  League('soccer/esp.w.1', 'Liga F', 'Soccer'),
  League('soccer/fra.w.1', 'Première Ligue', 'Soccer'),
  League('soccer/ned.cup', 'KNVB Beker', 'Soccer'),
  League('soccer/sco.tennents', 'Scottish Cup', 'Soccer'),
  League('soccer/sco.cis', 'Scottish League Cup', 'Soccer'),
  League('soccer/por.taca.portugal', 'Taça de Portugal', 'Soccer'),
  League('soccer/caf.nations_qual', 'AFCON Qualifying', 'Soccer'),
  League('soccer/concacaf.w.gold', 'W Gold Cup', 'Soccer'),
  League('soccer/uefa.euroq', 'Euro Qualifying', 'Soccer'),
  League('soccer/uefa.weuro', 'Women\'s Euro', 'Soccer'),
  League('soccer/uefa.euro_u21', 'Euro U21', 'Soccer'),
  League('soccer/usa.usl.l1', 'USL League One', 'Soccer'),
  League('soccer/global.finalissima', 'Finalissima', 'Soccer'),
  League('soccer/fifa.world.u20', 'U-20 World Cup', 'Soccer'),
  League('soccer/afc.asian.cup', 'AFC Asian Cup', 'Soccer'),
  League('soccer/caf.championship', 'African Nations Championship', 'Soccer'),
  League('soccer/uefa.europa_qual', 'Europa League Qualifying', 'Soccer'),
  League('soccer/uefa.europa.conf_qual', 'Conference League Qualifying', 'Soccer'),
  League('soccer/fifa.intercontinental_cup', 'Intercontinental Cup', 'Soccer'),
  League('soccer/ned.supercup', 'Johan Cruyff Shield', 'Soccer'),
  League('soccer/eng.trophy', 'EFL Trophy', 'Soccer'),
  League('soccer/sco.2', 'Scottish Championship', 'Soccer'),
  League('soccer/ned.2', 'Eerste Divisie', 'Soccer'),
  League('soccer/conmebol.recopa', 'Recopa Sudamericana', 'Soccer'),
  League('soccer/arg.supercopa', 'Supercopa Argentina', 'Soccer'),
  League('soccer/bra.2', 'Série B', 'Soccer'),
  League('soccer/bra.supercopa_do_brazil', 'Supercopa do Brasil', 'Soccer'),
  League('soccer/bra.camp.carioca', 'Campeonato Carioca', 'Soccer'),
  League('soccer/bra.camp.paulista', 'Campeonato Paulista', 'Soccer'),
  League('soccer/ven.1', 'Venezuelan Primera División', 'Soccer'),
  League('soccer/bol.1', 'Bolivian Liga Profesional', 'Soccer'),
  League('soccer/mex.campeon', 'Campeón de Campeones', 'Soccer'),
  League('soccer/concacaf.central.american.cup', 'Central American Cup', 'Soccer'),
  League('soccer/global.gulf_cup', 'Arabian Gulf Cup', 'Soccer'),
  League('soccer/caf.champions', 'CAF Champions League', 'Soccer'),
  League('soccer/caf.confed', 'CAF Confederation Cup', 'Soccer'),
  League('soccer/rsa.1', 'South African Premiership', 'Soccer'),
  League('soccer/eng.4', 'League Two', 'Soccer'),
  League('soccer/eng.5', 'National League', 'Soccer'),
  League('soccer/arg.2', 'Primera Nacional', 'Soccer'),
  League('soccer/chn.1', 'Chinese Super League', 'Soccer'),
  League('soccer/ind.1', 'Indian Super League', 'Soccer'),
  League('soccer/rus.1', 'Russian Premier League', 'Soccer'),
  League('soccer/usa.nwsl', 'NWSL', 'Soccer'),
  League('soccer/uefa.wchampions', 'Women\'s Champions League', 'Soccer'),
  League('soccer/fifa.wwc', 'Women\'s World Cup', 'Soccer'),
  League('football/ufl', 'UFL', 'Football'),
  League('football/cfl', 'CFL', 'Football'),
  League('basketball/nba-development', 'G League', 'Basketball'),
  League('basketball/fiba', 'FIBA', 'Basketball'),
  League('baseball/world-baseball-classic', 'World Baseball Classic', 'Baseball'),
  League('mma/ufc', 'UFC', 'Fighting'),
  League('rugby/180659', 'Six Nations', 'Rugby'),
  League('australian-football/afl', 'AFL', 'Aussie rules'),
  League('racing/f1', 'Formula 1', 'Racing'),
  League('racing/nascar-premier', 'NASCAR Cup', 'Racing'),
  League('golf/pga', 'PGA Tour', 'Golf'),
  League('tennis/atp', 'ATP', 'Tennis'),
  League('tennis/wta', 'WTA', 'Tennis'),
  // the rest the PC and the TV follow, so every device has the same games (the owner, 2026-12-23)
  League('baseball/college-baseball', 'College Baseball', 'Baseball'),
  League('basketball/womens-college-basketball', 'NCAAW', 'Basketball'),
  League('cricket/8048', 'IPL', 'Cricket'),
  League('field-hockey/womens-college-field-hockey', 'NCAA Field Hockey', 'Field hockey'),
  League('golf/champions-tour', 'PGA Tour Champions', 'Golf'),
  League('golf/eur', 'DP World Tour', 'Golf'),
  League('golf/liv', 'LIV Golf', 'Golf'),
  League('golf/lpga', 'LPGA', 'Golf'),
  League('hockey/mens-college-hockey', 'NCAA Hockey', 'Hockey'),
  League('hockey/womens-college-hockey', 'NCAA Women\'s Hockey', 'Hockey'),
  League('lacrosse/nll', 'NLL', 'Lacrosse'),
  League('lacrosse/pll', 'PLL', 'Lacrosse'),
  League('mma/bellator', 'Bellator', 'Fighting'),
  League('mma/pfl', 'PFL', 'Fighting'),
  League('racing/irl', 'IndyCar', 'Racing'),
  League('racing/nascar-secondary', 'NASCAR Xfinity', 'Racing'),
  League('racing/nascar-truck', 'NASCAR Trucks', 'Racing'),
  League('rugby-league/3', 'Rugby League', 'Rugby'),
  League('rugby/164205', 'Rugby World Cup', 'Rugby'),
  League('rugby/267979', 'Premiership Rugby', 'Rugby'),
  League('rugby/289234', 'Rugby Internationals', 'Rugby'),
  League('volleyball/mens-college-volleyball', 'NCAA Men\'s Volleyball', 'Volleyball'),
  League('volleyball/womens-college-volleyball', 'NCAA Women\'s Volleyball', 'Volleyball'),
];

/// Lumen's competitions and, after them, the ones added from a team's game (the owner, 2026-12-16: PSG in the
/// Intercontinental Cup); see Sports.addLeague.
final List<League> leagues = [...builtInLeagues];

/// A competition's scoreboard for parseBoard by its path, name and sport (not its place in the list, so one added
/// later reads the same inside another isolate).
List<String> boardFor(League l, String body) => [l.path, body, l.name, l.sport];


class Game {
  String id = '', eventId = '', path = '', homeId = '', awayId = '';
  String league = '', sport = '', home = '', away = '', homeShort = '', awayShort = '';
  /// Each side as a list has room for it ("Man United", "Brighton"), '' when not said.
  String homeNick = '', awayNick = '';
  /// Each side's second colour, for when the two are too alike.
  String homeAlt = '', awayAlt = '';
  /// Players sent off, each side's.
  int homeReds = 0, awayReds = 0;
  String homeScore = '', awayScore = '', clock = '', homeColor = '', awayColor = '', homeLogo = '', awayLogo = '';
  /// Each side's record this season ("5-6-2"), '' when not said.
  String homeRecord = '', awayRecord = '';
  /// The competition's own badge, '' when the scoreboard has none.
  String leagueLogo = '';
  /// pre, in or post.
  String state = 'pre';
  int startMs = 0;
  List<String> networks = [];
  /// Where in the season ("Regular Season", "Week 14"), '' when not said.
  String stage = '';
  /// Each side's best player so far ("Siakam: 28 PTS, 8 AST"), '' when the scoreboard doesn't say.
  String homeLead = '', awayLead = '';

  bool get live => state == 'in';
  String get title => '$home v $away';

  /// Kept on the phone, so Sports opens at once with what it showed last (the owner, 2026-12-12: slow to load).
  Map<String, Object> toJson() => {
        'id': id, 'eventId': eventId, 'path': path, 'homeId': homeId, 'awayId': awayId, 'league': league, 'sport': sport,
        'home': home, 'away': away, 'homeShort': homeShort, 'awayShort': awayShort, 'homeNick': homeNick, 'awayNick': awayNick, 'homeAlt': homeAlt, 'awayAlt': awayAlt, 'homeScore': homeScore, 'awayScore': awayScore,
        'clock': clock, 'homeColor': homeColor, 'awayColor': awayColor, 'homeLogo': homeLogo, 'awayLogo': awayLogo,
        'homeRecord': homeRecord, 'awayRecord': awayRecord, 'leagueLogo': leagueLogo, 'state': state, 'startMs': startMs,
        'homeReds': homeReds, 'awayReds': awayReds, 'networks': networks, 'stage': stage, 'homeLead': homeLead, 'awayLead': awayLead,
      };

  static Game fromJson(Map j) {
    String s(String k) => '${j[k] ?? ''}';
    return Game()
      ..id = s('id')
      ..eventId = s('eventId')
      ..path = s('path')
      ..homeId = s('homeId')
      ..awayId = s('awayId')
      ..league = s('league')
      ..sport = s('sport')
      ..home = s('home')
      ..away = s('away')
      ..homeShort = s('homeShort')
      ..awayShort = s('awayShort')
      ..homeReds = int.tryParse(s('homeReds')) ?? 0
      ..awayReds = int.tryParse(s('awayReds')) ?? 0
      ..homeNick = s('homeNick')
      ..awayNick = s('awayNick')
      ..homeAlt = s('homeAlt')
      ..awayAlt = s('awayAlt')
      ..homeScore = s('homeScore')
      ..awayScore = s('awayScore')
      ..clock = s('clock')
      ..homeColor = s('homeColor')
      ..awayColor = s('awayColor')
      ..homeLogo = s('homeLogo')
      ..awayLogo = s('awayLogo')
      ..homeRecord = s('homeRecord')
      ..awayRecord = s('awayRecord')
      ..leagueLogo = s('leagueLogo')
      ..state = j['state'] == null ? 'pre' : s('state')
      ..startMs = (j['startMs'] as num?)?.toInt() ?? 0
      ..networks = [for (final x in (j['networks'] is List ? j['networks'] as List : const [])) '$x']
      ..stage = s('stage')
      ..homeLead = s('homeLead')
      ..awayLead = s('awayLead');
  }
}

/// ESPN's own resizer: a small picture comes quicker.
String _small(String url) =>
    url.startsWith('https://a.espncdn.com/i/') ? 'https://a.espncdn.com/combiner/i?img=${url.substring('https://a.espncdn.com'.length)}&w=200&h=200' : url;

/// A side's score: a scoreboard gives "2", a team's schedule {value, displayValue: "2"}.
String _score(Object? x) => x is Map ? '${x['displayValue'] ?? x['value'] ?? ''}' : (x == null ? '' : '$x');

/// One scoreboard reply as games: [league's index, the reply].
List<Game> parseBoard(List<String> a) {
  // a league's index, or (for a team's schedule from search) its path, name and sport
  final at = int.tryParse(a[0]);
  final l = at != null ? leagues[at] : League(a[0], a.length > 2 ? a[2] : a[0], a.length > 3 ? a[3] : '');
  final out = <Game>[];
  Object? root0;
  try {
    root0 = jsonDecode(a[1]);
  } catch (_) {
    return out;
  }
  if (root0 is! Map) return out;
  Map m(Object? x) => x is Map ? x : const {};
  List li(Object? x) => x is List ? x : const [];
  String s(Object? x) => x == null ? '' : '$x';
  // the competition's badge, for its games' cards
  final lgs = li(root0['leagues']);
  final lgLogos = lgs.isEmpty ? const [] : li(m(lgs[0])['logos']);
  // the badge made for dark backgrounds when there is one (a dark badge vanishes on the cards)
  var pickLogo = lgLogos.isEmpty ? null : lgLogos[0];
  for (final x in lgLogos) {
    if (li(m(x)['rel']).contains('dark')) pickLogo = x;
  }
  final leagueLogo = pickLogo == null ? '' : _small(s(m(pickLogo)['href']));
  for (final e0 in li(root0['events'])) {
    final e = m(e0);
    final all = <Map>[];
    for (final g in li(e['groupings'])) {
      for (final c in li(m(g)['competitions'])) {
        all.add(m(c));
      }
    }
    for (final c in li(e['competitions'])) {
      all.add(m(c));
    }
    for (final c in all) {
      final sides = li(c['competitors']);
      if (sides.length < 2) continue;
      final field = sides.length != 2;
      Map side(String where, int k) {
        for (final x in sides) {
          if (m(x)['homeAway'] == where) return m(x);
        }
        return m(sides[k]);
      }

      final h = field ? const {} : side('home', 0), aw = field ? const {} : side('away', 1);
      String name(Map x) {
        final t = m(x['team']);
        if (t.isNotEmpty) return s(t['displayName'] ?? t['name']);
        return s(m(x['athlete'])['displayName']);
      }

      String logo(Map x) {
        final t = m(x['team']);
        if (s(t['logo']).isNotEmpty) return _small(s(t['logo']));
        final ls = li(t['logos']);
        if (ls.isNotEmpty) return s(m(ls[0])['href']);
        return s(m(m(x['athlete'])['flag'])['href']);
      }

      String record(Map x) {
        final rs = li(x['records']);
        return rs.isEmpty ? '' : s(m(rs[0])['summary']);
      }

      String color(Map x, [String key = 'color']) {
        final v = s(m(x['team'])[key]);
        return RegExp(r'^[0-9a-fA-F]{6}$').hasMatch(v) ? v : '';
      }

      final g = Game()
        ..id = '${l.name}:${s(c['id'] ?? e['id'])}'
        ..eventId = s(e['id'] ?? c['id'])
        ..path = l.path
        ..homeId = s(m(h['team'])['id'])
        ..awayId = s(m(aw['team'])['id'])
        ..league = l.name
        ..sport = l.sport
        ..home = field ? l.name : name(h)
        ..away = field ? s(e['name'] ?? e['shortName']) : name(aw)
        ..homeShort = s(m(h['team'])['abbreviation'])
        ..awayShort = s(m(aw['team'])['abbreviation'])
        ..homeNick = field ? '' : s(m(h['team'])['shortDisplayName'])
        ..awayNick = field ? '' : s(m(aw['team'])['shortDisplayName'])
        ..homeScore = _score(h['score'])
        ..awayScore = _score(aw['score'])
        ..homeColor = color(h)
        ..awayColor = color(aw)
        ..homeAlt = color(h, 'alternateColor')
        ..awayAlt = color(aw, 'alternateColor')
        ..homeLogo = logo(h)
        ..awayLogo = logo(aw)
        ..leagueLogo = leagueLogo
        ..homeRecord = record(h)
        ..awayRecord = record(aw);
      final status = m(c['status']).isNotEmpty ? m(c['status']) : m(e['status']);
      final type = m(status['type']);
      g.state = s(type['state']).isEmpty ? 'pre' : s(type['state']);
      // a final going to extra time or penalties showed "Final" while it went on (the owner, 2026-12-13): the
      // scoreboard's "not completed" and the extra time's own names say it's still on
      final statusName = s(type['name']).toUpperCase();
      // a game put off or called off is not on the boards (the owner, 2026-12-22: a postponed one showed as on)
      if (RegExp('POSTPONED|CANCEL').hasMatch(statusName)) continue;
      if (g.state == 'post' &&
          (type['completed'] == false || RegExp('EXTRA|OVERTIME|END_OF_REGULATION|SHOOTOUT|PENALT|HALFTIME_ET|END_EXTRA').hasMatch(statusName))) {
        g.state = 'in';
      }
      // not begun: no score, not "0–0" (read as a draw: owner, 2026-11-29)
      if (g.state == 'pre') g.homeScore = g.awayScore = '';
      g.clock = s(type['shortDetail']);
      g.startMs = DateTime.tryParse(s(c['date'] ?? e['date']))?.millisecondsSinceEpoch ?? 0;
      final nets = <String>{};
      for (final b in li(c['broadcasts'])) {
        for (final n in li(m(b)['names'])) {
          nets.add(s(n));
        }
      }
      for (final b in li(c['geoBroadcasts'])) {
        final n = s(m(m(b)['media'])['shortName']);
        if (n.isNotEmpty) nets.add(n);
      }
      g.networks = nets.toList();
      g.stage = _stage(m(e['season']), m(e['week']), l.sport);
      g.homeLead = _lead(m, li, s, h);
      g.awayLead = _lead(m, li, s, aw);
      // American football: the game's own leaders (passing, receiving), each on its side
      if (g.homeLead.isEmpty && g.awayLead.isEmpty) {
        final both = _gameLeads(m, li, s, c, s(m(h['team'])['id']), s(m(aw['team'])['id']));
        g.homeLead = both.$1;
        g.awayLead = both.$2;
      }
      if (l.sport == 'Soccer' && !field && g.state != 'pre') {
        for (final d in li(c['details'])) {
          if (m(d)['redCard'] != true) continue;
          final t = s(m(m(d)['team'])['id']);
          if (t.isEmpty) continue;
          if (t == g.homeId) {
            g.homeReds++;
          } else if (t == g.awayId) {
            g.awayReds++;
          }
        }
      }
      // golf weeks and races: one card, the event's name and the league; ESPN lists the away side first
      if (!field && l.sport != 'Soccer') {
        // US sports read "away at home": kept as the TV has them, home side named first for soccer only
        final nick = g.homeNick, alt = g.homeAlt;
        g.homeAlt = g.awayAlt;
        g.awayAlt = alt;
        g.homeNick = g.awayNick;
        g.awayNick = nick;
        final t = [g.home, g.homeShort, g.homeScore, g.homeColor, g.homeLogo, g.homeId, g.homeRecord, g.homeLead];
        g
          ..homeLead = g.awayLead
          ..awayLead = t[7]
          ..home = g.away
          ..homeShort = g.awayShort
          ..homeScore = g.awayScore
          ..homeColor = g.awayColor
          ..homeLogo = g.awayLogo
          ..homeId = g.awayId
          ..homeRecord = g.awayRecord
          ..awayRecord = t[6]
          ..awayId = t[5]
          ..away = t[0]
          ..awayShort = t[1]
          ..awayScore = t[2]
          ..awayColor = t[3]
          ..awayLogo = t[4];
      }
      if (g.home.isNotEmpty && g.away.isNotEmpty) out.add(g);
    }
  }
  return out;
}

/// "Regular Season", or "Week 14" in American football; '' for anything else (a soccer season's long name).
String _stage(Map season, Map week, String sport) {
  final n = week['number'];
  if (sport == 'Football' && n != null) return 'Week $n';
  const kinds = {
    'regular-season': 'Regular Season',
    'preseason': 'Preseason',
    'pre-season': 'Preseason',
    'postseason': 'Playoffs',
    'post-season': 'Playoffs',
    'play-in-tournament': 'Play-In',
  };
  return kinds['${season['slug'] ?? ''}'] ?? '';
}

/// "S. Curry" → "Curry".
String _surname(String n) => n.trim().split(' ').last;

/// A side's leader from the scoreboard: its "rating" line ("28 PTS, 8 REB, 5 AST", the first two kept), else its
/// top scorer. '' when none is given.
String _lead(Map Function(Object?) m, List Function(Object?) li, String Function(Object?) s, Map side) {
  String? pts;
  for (final cat0 in li(side['leaders'])) {
    final cat = m(cat0);
    final top = li(cat['leaders']);
    if (top.isEmpty) continue;
    final who = _surname(s(m(m(top[0])['athlete'])['shortName']).isNotEmpty ? s(m(m(top[0])['athlete'])['shortName']) : s(m(m(top[0])['athlete'])['displayName']));
    final v = s(m(top[0])['displayValue']);
    if (who.isEmpty || v.isEmpty) continue;
    if (cat['name'] == 'rating') return '$who: ${v.split(',').take(2).map((x) => x.trim()).join(', ')}';
    if (cat['name'] == 'points') pts ??= '$who: $v PTS';
  }
  return pts ?? '';
}

/// American football: the passing and receiving leaders, put on their own team's side; yards and touchdowns only.
(String, String) _gameLeads(Map Function(Object?) m, List Function(Object?) li, String Function(Object?) s, Map c, String homeId, String awayId) {
  var hl = '', al = '';
  for (final want in const ['passingYards', 'rushingYards', 'receivingYards']) {
    for (final cat0 in li(c['leaders'])) {
      final cat = m(cat0);
      if (cat['name'] != want) continue;
      final top = li(cat['leaders']);
      if (top.isEmpty) continue;
      final t = m(top[0]);
      final who = _surname(s(m(t['athlete'])['shortName']));
      final v = s(t['displayValue']).split(',').map((x) => x.trim()).where((x) => x.contains('YDS') || x.contains('TD')).join(', ');
      if (who.isEmpty || v.isEmpty) continue;
      final team = s(m(t['team'])['id']).isNotEmpty ? s(m(t['team'])['id']) : s(m(m(t['athlete'])['team'])['id']);
      final line = '$who: $v';
      if (team == homeId && hl.isEmpty) {
        hl = line;
      } else if (team == awayId && al.isEmpty) {
        al = line;
      } else if (team.isEmpty) {
        if (hl.isEmpty) {
          hl = line;
        } else if (al.isEmpty) {
          al = line;
        }
      }
    }
  }
  return (hl, al);
}

// ---- words ------------------------------------------------------------------------------

const _accented = 'àáâãäåāăąçćčďèéêëēęěìíîïīñńňòóôõöøōŕřśšťùúûüūůýÿźżž';
const _plain = 'aaaaaaaaacccdeeeeeeeiiiiinnnooooooorrsstuuuuuuyyzzz';

/// Lower case, no accents, letters and digits only, single spaces; one pass, no regular expressions.
String norm(String s) {
  if (s.isEmpty) return '';
  final b = StringBuffer();
  var space = true;
  for (var i = 0; i < s.length; i++) {
    var c = s.codeUnitAt(i);
    if (c >= 65 && c <= 90) {
      c += 32;
    } else if (c >= 0xC0) {
      final l = String.fromCharCode(c).toLowerCase();
      final k = _accented.indexOf(l);
      final lc = l.isEmpty ? 32 : l.codeUnitAt(0);
      c = k >= 0 ? _plain.codeUnitAt(k) : (l == 'ß' ? 115 : (lc >= 97 && lc <= 122 ? lc : 32));
    }
    if ((c >= 97 && c <= 122) || (c >= 48 && c <= 57)) {
      b.writeCharCode(c);
      space = false;
    } else if (!space) {
      b.write(' ');
      space = true;
    }
  }
  final out = b.toString();
  return out.endsWith(' ') ? out.substring(0, out.length - 1) : out;
}

const _regions = {'us', 'usa', 'mx', 'es', 'latam', 'lat', 'ca', 'uk', 'ar', 'co', 'cl'};
const _tags = {'hd', 'fhd', 'uhd', 'sd', '4k', 'hevc', 'h265', 'backup', 'east', '720p', '1080p', '60fps', 'vip'};
const _quality = ['8k', '4k', 'uhd', 'fhd', 'hd', 'sd', 'raw', 'hevc', 'h265', '1080p', '720p', '60fps', '50fps', 'backup', 'vip'];

/// "US: ESPN FHD" → "espn".
String channelWords(String name) {
  final w = norm(name).split(' ');
  final b = <String>[];
  for (var i = 0; i < w.length; i++) {
    if (w[i].isEmpty || (i == 0 && w.length > 1 && _regions.contains(w[i])) || _tags.contains(w[i])) continue;
    b.add(w[i]);
  }
  return b.join(' ');
}

bool words(String hay, String needle) {
  if (needle.isEmpty || hay.length < needle.length) return false;
  for (var at = hay.indexOf(needle); at >= 0; at = hay.indexOf(needle, at + 1)) {
    final end = at + needle.length;
    if ((at == 0 || hay.codeUnitAt(at - 1) == 32) && (end == hay.length || hay.codeUnitAt(end) == 32)) return true;
  }
  return false;
}

bool _any(String hay, List<String> keys) => keys.any((k) => words(hay, k));

const _shared = {
  'borussia', 'real', 'sporting', 'atletico', 'athletic', 'olympique', 'racing', 'deportivo', 'union', 'dynamo', 'dinamo',
  'inter', 'club', 'royal', 'red', 'west', 'new', 'san', 'santa', 'saint', 'st', 'nacional', 'universidad',
  'central', 'united', 'city', 'town', 'county', 'rovers', 'wanderers', 'albion', 'juniors', 'junior',
  'plate', 'sports', 'unidos', 'ciudad', 'rangers', 'star', 'stars', 'fire', 'galaxy',
};

const _also = <String, List<String>>{
  'tottenham hotspur': ['spurs', 'tottenham'], 'wolverhampton wanderers': ['wolves'], 'nottingham forest': ['forest', 'nottm forest'],
  'crystal palace': ['palace'], 'aston villa': ['villa'], 'brighton hove albion': ['brighton'], 'brighton and hove albion': ['brighton'],
  'west ham united': ['west ham'], 'newcastle united': ['newcastle'], 'leicester city': ['leicester'], 'afc bournemouth': ['bournemouth'],
  'paris saint germain': ['psg', 'paris sg'], 'internazionale': ['inter', 'inter milan'], 'inter milan': ['inter'], 'atletico madrid': ['atletico', 'atleti'],
  'atletico de madrid': ['atletico', 'atleti'], 'borussia dortmund': ['dortmund', 'bvb'], 'bayern munich': ['bayern'], 'bayern munchen': ['bayern'],
  'real madrid': ['madrid'], 'fc barcelona': ['barca', 'barcelona'], 'barcelona': ['barca'], 'sheffield united': ['sheffield utd'], 'leeds united': ['leeds'],
};

List<String> _bareWords(String n, Set<String> club) {
  final w = n.split(' ');
  while (w.length > 1 && club.contains(w.last)) {
    w.removeLast();
  }
  while (w.length > 1 && club.contains(w.first)) {
    w.removeAt(0);
  }
  return w;
}

void _manchester(List<String> w, List<String> out) {
  if (w.length > 1 && w.first == 'manchester') {
    out.add('man ${w.last}');
    if (w.last == 'united') out.addAll(['man utd', 'man u']);
  }
}

/// A team by its whole name and its known short names ("Manchester City", "Man City"), no word of it alone.
List<String> fullKeys(String team) {
  final n = norm(team);
  if (n.isEmpty) return [];
  final out = [n];
  final w = _bareWords(n, {'fc', 'cf', 'sc', 'ac', 'afc', 'cd', 'club', 'de', 'the', 'ca'});
  final bare = w.join(' ');
  if (!out.contains(bare) && (w.length > 1 || !_shared.contains(bare))) out.add(bare);
  _manchester(w, out);
  for (final x in _also[bare] ?? const <String>[]) {
    if (!out.contains(x)) out.add(x);
  }
  return out;
}

String _teamWord(String team) {
  final n = norm(team);
  if (n.isEmpty) return '';
  final w = n.split(' ');
  final last = w.last;
  if (const {'fc', 'cf', 'sc', 'united', 'city'}.contains(last) && w.length > 1) return '${w[w.length - 2]} $last';
  return last.length >= 4 ? last : n;
}

/// Every name a side goes by, for a match's own name ("Dortmund vs Leverkusen").
List<String> teamKeys(String team, String short) {
  final n = norm(team);
  if (n.isEmpty) return [];
  final out = [n];
  final w = _bareWords(n, {'fc', 'cf', 'sc', 'ac', 'afc', 'cd', 'club', 'de', 'the'});
  final bare = w.join(' ');
  if (!out.contains(bare)) out.add(bare);
  if (w.length > 1) {
    final last = w.last;
    if (last.length >= 4 && !_shared.contains(last)) out.add(last);
    final city = w.sublist(0, w.length - 1).join(' ');
    if (city.length >= 4 && !_shared.contains(city)) out.add(city);
  }
  _manchester(w, out);
  for (final x in _also[bare] ?? const <String>[]) {
    if (!out.contains(x)) out.add(x);
  }
  final sh = norm(short);
  if (sh.length >= 4 && !out.contains(sh) && !_shared.contains(sh)) out.add(sh);
  final old = _teamWord(team);
  if (old.isNotEmpty && !out.contains(old) && !_shared.contains(old)) out.add(old);
  return out;
}

bool leagueIn(String hay, String league) {
  if (league.isEmpty || hay.isEmpty) return false;
  if (words(hay, league)) return true;
  var n = 0;
  for (final w in league.split(' ')) {
    if (w.length < 3 || const {'de', 'del', 'the', 'fc'}.contains(w)) continue;
    if (!words(hay, w)) return false;
    n++;
  }
  return n >= 2;
}

final _matchup = RegExp(r'(\bvs\.?(\s|$)|\sv\.?\s|\s@\s|\s[x]\s)', caseSensitive: false);

const _months = 'jan(?:uary)?|ene(?:ro)?|feb(?:rero|ruary)?|mar(?:ch|zo)?|apr(?:il)?|abr(?:il)?|may(?:o)?|jun(?:e|io)?|jul(?:y|io)?|aug(?:ust)?|ago(?:sto)?|sep(?:t|tember|tiembre)?|oct(?:ober|ubre)?|nov(?:ember|iembre)?|dec(?:ember)?|dic(?:iembre)?';
final _isoDay = RegExp(r'\b(20\d\d)-(\d\d)-(\d\d)\b');
final _monthDay = RegExp('\\b($_months)\\.?\\s+(\\d{1,2})\\b(?![:.h]\\d)', caseSensitive: false);
final _dayMonth = RegExp('\\b(\\d{1,2})\\s+($_months)\\b', caseSensitive: false);

int _month(String m) {
  switch (m.substring(0, 3).toLowerCase()) {
    case 'jan':
    case 'ene':
      return 1;
    case 'feb':
      return 2;
    case 'mar':
      return 3;
    case 'apr':
    case 'abr':
      return 4;
    case 'may':
      return 5;
    case 'jun':
      return 6;
    case 'jul':
      return 7;
    case 'aug':
    case 'ago':
      return 8;
    case 'sep':
      return 9;
    case 'oct':
      return 10;
    case 'nov':
      return 11;
    default:
      return 12;
  }
}

/// A name that gives a date, and not this game's ("Sat 28 Nov", "2026-12-09"); a day either side allowed.
bool otherDay(String text, Game g) {
  if (g.startMs <= 0) return false;
  final said = <List<int>>[];
  for (final m in _isoDay.allMatches(text)) {
    said.add([int.parse(m.group(2)!), int.parse(m.group(3)!)]);
  }
  for (final m in _monthDay.allMatches(text)) {
    said.add([_month(m.group(1)!), int.parse(m.group(2)!)]);
  }
  for (final m in _dayMonth.allMatches(text)) {
    said.add([_month(m.group(2)!), int.parse(m.group(1)!)]);
  }
  if (said.isEmpty) return false;
  for (var d = -1; d <= 1; d++) {
    final k = DateTime.fromMillisecondsSinceEpoch(g.startMs + d * 86400000);
    for (final x in said) {
      if (x[0] == k.month && x[1] == k.day) return false;
    }
  }
  return true;
}

// ---- networks -----------------------------------------------------------------------------

const _aliases = <String, List<String>>{
  'espn': ['espn', 'espn hd', 'espn usa'], 'espn2': ['espn2', 'espn 2'], 'espnu': ['espnu', 'espn u'], 'espnews': ['espnews', 'espn news'],
  'espn deportes': ['espn deportes'], 'abc': ['abc', 'abc east', 'abc west'], 'nbc': ['nbc', 'nbc east', 'nbc west'], 'cbs': ['cbs', 'cbs east', 'cbs west'],
  'fox': ['fox', 'fox east', 'fox west'], 'fs1': ['fs1', 'fox sports 1', 'fox sports one'], 'fs2': ['fs2', 'fox sports 2'], 'fox deportes': ['fox deportes'],
  'tnt': ['tnt', 'tnt east', 'tnt west', 'tnt usa'], 'tbs': ['tbs', 'tbs east'], 'trutv': ['trutv', 'tru tv'], 'usa net': ['usa network'],
  'nba tv': ['nba tv', 'nbatv'], 'nfl net': ['nfl network'], 'nfl network': ['nfl network'], 'mlb net': ['mlb network'], 'mlb network': ['mlb network'],
  'nhl network': ['nhl network'], 'peacock': ['peacock'], 'prime video': ['prime video', 'amazon prime'], 'cbssn': ['cbs sports network', 'cbssn'],
  'cbs sports network': ['cbs sports network', 'cbssn'], 'sec network': ['sec network'], 'acc network': ['acc network'], 'big ten network': ['big ten network', 'btn'],
  'btn': ['big ten network', 'btn'], 'univision': ['univision'], 'unimas': ['unimas'], 'tudn': ['tudn'], 'telemundo': ['telemundo'], 'universo': ['universo'],
  'galavision': ['galavision'], 'tv azteca': ['azteca 7', 'azteca deportes'], 'azteca 7': ['azteca 7'], 'canal 5': ['canal 5'], 'vix': ['vix'],
  'paramount': ['paramount'], 'dazn': ['dazn'], 'apple tv': ['apple tv', 'mls season pass'],
};

const _same = {'usa', 'us', 'tv', 'network', 'channel', 'latino', 'latin', 'mexico', 'mx', 'en', 'vivo', 'live', 'hd', 'plus', 'america'};

bool sameNetwork(String channel, String network) {
  if (!words(channel, network)) return false;
  final rest = ' $channel '.replaceFirst(' $network ', ' ').trim();
  if (rest.isEmpty) return true;
  return rest.split(' ').every(_same.contains);
}

/// Where each competition is usually shown: [Mexico, Spain, US, its own country, Italy] (Usual.java).
final Map<String, List<List<String>>> _byCountry = {};
final Map<String, String> _homeOf = {};
final Map<String, List<List<String>>> _elsewhere = {};

void _put(String l, List<String> mx, List<String> es, List<String> us) => _byCountry[l] = [mx, es, us, [], []];
void _home(String l, String code, List<String> n) {
  final b = _byCountry[l];
  if (b == null) return;
  b[3] = n;
  _homeOf[l] = code;
}

void _italy(String l, List<String> n) => _byCountry[l]?[4] = n;
void _else(String l, String code, List<String> n) => (_elsewhere[l] ??= []).add([code, ...n]);

bool _usualMade = false;
void _usual() {
  if (_usualMade) return;
  _usualMade = true;
  _put('Liga MX', ['tudn', 'canal 5', 'las estrellas', 'azteca 7', 'azteca deportes', 'fox sports', 'fox', 'vix', 'caliente'], [],
      ['tudn', 'univision', 'unimas', 'telemundo', 'universo', 'fox deportes', 'estrella tv', 'cbs sports golazo', 'cbssn']);
  _put('Liga de Expansión MX', ['tudn', 'fox sports', 'claro sports', 'vix'], [], ['tudn', 'fox deportes']);
  _put('Copa MX', ['tudn', 'fox sports', 'vix'], [], ['tudn', 'fox deportes']);
  _put('MLS', ['apple'], ['apple'], ['fox', 'fs1', 'fox sports', 'fox deportes', 'tudn', 'unimas', 'univision', 'apple']);
  _put('Premier League', ['fox', 'fox sports', 'tnt sports', 'hbo max', 'max', 'caliente'], ['dazn'], ['nbc', 'usa network', 'peacock', 'telemundo', 'universo']);
  _put('LaLiga', ['sky sports', 'canal 5', 'izzi'], ['movistar laliga', 'm laliga', 'laliga tv', 'dazn laliga', 'dazn'], ['espn', 'espn 2', 'espn deportes', 'abc']);
  _put('LaLiga 2', ['sky sports'], ['laliga hypermotion', 'movistar'], ['espn', 'espn deportes']);
  _put('Copa del Rey', ['sky sports'], ['movistar', 'la 1', 'tve'], ['espn', 'espn deportes']);
  _put('Champions League', ['fox', 'fox sports', 'tnt sports', 'hbo max', 'max', 'caliente'], ['m liga de campeones', 'liga de campeones', 'movistar'],
      ['paramount', 'cbs', 'cbssn', 'tudn', 'unimas', 'vix', 'dazn']);
  _put('Europa League', ['fox sports', 'fox', 'espn', 'disney', 'claro sports'], ['m liga de campeones', 'liga de campeones', 'movistar'], ['paramount', 'cbssn', 'dazn', 'tudn']);
  _put('Conference League', ['espn', 'fox sports', 'claro sports'], ['m liga de campeones', 'movistar'], ['paramount', 'cbssn']);
  _put('Serie A', ['espn', 'disney'], ['dazn'], ['cbs', 'cbssn', 'paramount', 'fox deportes', 'dazn', 'telemundo']);
  _put('Bundesliga', ['sky sports', 'fox'], ['dazn'], ['usa network', 'telemundo', 'universo', 'peacock', 'espn']);
  _put('Ligue 1', ['fox', 'fox one', 'caliente'], ['movistar', 'tv5'], ['bein', 'bein sports']);
  _put('Liga Profesional Argentina', ['espn', 'espn 2', 'espn 3', 'espn 4', 'disney'], ['liga de campeones', 'm liga de campeones', 'movistar liga de campeones', 'fanatiz'],
      ['fanatiz', 'tyc sports', 'tyc', 'fubo sports']);
  _put('Libertadores', ['espn', 'fox sports'], [], ['bein', 'fox deportes']);
  _put('Concacaf Champions Cup', ['tudn', 'fox sports', 'vix'], [], ['fox', 'fs1', 'fox deportes', 'tudn']);
  _put('NFL', ['espn', 'fox', 'fox sports', 'canal 5', 'azteca 7'], ['dazn', 'movistar'], ['nfl network', 'redzone', 'cbs', 'fox', 'nbc', 'espn', 'abc', 'prime']);
  _put('NBA', ['espn', 'fox sports'], ['movistar', 'dazn'], ['espn', 'abc', 'nba tv', 'nbc', 'peacock', 'prime']);
  _put('MLB', ['espn', 'fox sports', 'sky sports'], ['dazn'], ['mlb network', 'fox', 'fs1', 'espn', 'tbs', 'apple']);
  _put('NHL', ['espn', 'sky sports'], ['movistar'], ['espn', 'abc', 'tnt', 'tbs', 'nhl network', 'trutv']);
  _home('Liga Profesional Argentina', 'AR', ['espn premium', 'tnt sports premium', 'tnt sports', 'espn', 'tyc sports', 'tv publica']);
  _home('Libertadores', 'AR', ['espn', 'fox sports', 'telefe']);
  _home('Serie A', 'IT', ['dazn', 'sky sport', 'sky sport calcio', 'sky sport uno']);
  _home('Premier League', 'GB', ['sky sports', 'sky sports premier league', 'sky sports main event', 'tnt sports']);
  _home('Bundesliga', 'DE', ['sky', 'sky sport', 'sky bundesliga', 'dazn']);
  _home('Ligue 1', 'FR', ['ligue 1', 'ligue 1+', 'bein sports', 'bein']);
  _home('LaLiga', 'ES', ['movistar laliga', 'dazn laliga', 'laliga tv']);
  _home('Liga MX', 'MX', ['tudn', 'canal 5', 'azteca 7', 'fox']);
  _home('MLS', 'US', ['fox', 'fs1', 'apple']);
  _italy('Premier League', ['sky sport', 'sky sport calcio', 'sky sport uno', 'sky sport 24', 'now']);
  _italy('Bundesliga', ['sky sport', 'sky sport calcio', 'sky sport uno']);
  _italy('LaLiga', ['dazn', 'dazn 1', 'dazn 2']);
  _italy('Champions League', ['sky sport', 'sky sport calcio', 'sky sport uno', 'prime video', 'amazon prime']);
  _italy('Europa League', ['sky sport', 'sky sport calcio', 'sky sport uno']);
  _italy('Conference League', ['sky sport', 'sky sport calcio', 'sky sport uno']);
  _italy('NBA', ['sky sport nba', 'sky sport']);
  _italy('NFL', ['dazn']);
  _italy('Liga Profesional Argentina', ['sportitalia']);
  _else('Liga Profesional Argentina', 'US', ['vix']);
  _else('Liga Profesional Argentina', 'DE', ['sportdigital', 'sportdigital fussball', 'sport1']);
  _else('Liga Profesional Argentina', 'AT', ['sportdigital', 'sportdigital fussball', 'sport1']);
  _else('Liga Profesional Argentina', 'CH', ['sportdigital', 'sportdigital fussball']);
  _else('Liga Profesional Argentina', 'PT', ['sport tv', 'sport tv 1', 'sport tv 2', 'sport tv 3']);
  _else('Liga Profesional Argentina', 'FR', ['bein sports', 'bein']);
  for (final k in ['UY', 'CL', 'CO', 'PE', 'EC', 'PY', 'BO', 'VE']) {
    _else('Liga Profesional Argentina', k, ['espn', 'espn 2', 'espn 3', 'espn 4', 'espn 5', 'disney']);
  }
  _else('Liga Profesional Argentina', '*', ['tyc sports internacional', 'tyc sports int', 'afa play']);
  _put('Brasileirão', ['azteca deportes', 'azteca 7', 'fanatiz'], [], ['fanatiz']);
  _home('Brasileirão', 'BR', ['premiere', 'sportv', 'globo', 'tv globo', 'record', 'record tv', 'cazetv', 'caze tv', 'ge tv', 'prime video', 'amazon prime']);
  _else('Brasileirão', 'GB', ['premier sports', 'premier sports 1', 'premier sports 2']);
  _else('Brasileirão', 'PT', ['canal 11']);
  _else('Brasileirão', 'PL', ['polsat sport']);
  _else('Brasileirão', '*', ['globo internacional', 'tv globo internacional', 'globo int']);
  _put('Copa do Brasil', ['fanatiz'], [], ['fanatiz']);
  _home('Copa do Brasil', 'BR', ['premiere', 'sportv', 'globo', 'tv globo', 'prime video', 'amazon prime']);
  _else('Copa do Brasil', '*', ['globo internacional', 'tv globo internacional']);
  _put('Copa Argentina', ['espn', 'fox sports'], [], ['tyc sports', 'tyc sports internacional', 'fanatiz']);
  _home('Copa Argentina', 'AR', ['tyc sports', 'tv publica', 'espn premium', 'tnt sports']);
  _else('Copa Argentina', '*', ['tyc sports internacional', 'tyc sports int']);
  _put('Copa de la Liga', ['espn', 'espn 2', 'disney'], [], ['fanatiz', 'tyc sports']);
  _home('Copa de la Liga', 'AR', ['espn premium', 'tnt sports premium', 'tnt sports', 'espn']);
}

final _prefix = RegExp(r'^(USA|US|MEX|MX|ESP|ES|ARG|AR|ITA|IT|UK|GB|GER|DE|FRA|FR|POR|PT|BRA|BR)\b');
const _prefixCode = {'USA': 'US', 'MEX': 'MX', 'ESP': 'ES', 'ARG': 'AR', 'ITA': 'IT', 'UK': 'GB', 'GER': 'DE', 'FRA': 'FR', 'POR': 'PT', 'BRA': 'BR'};

String? _usualCountry(String name, String group) {
  final m = _prefix.firstMatch(name.trim().toUpperCase());
  if (m != null) return _prefixCode[m.group(1)] ?? m.group(1);
  final k = countryOf(group);
  if (k.isEmpty) return null;
  return k == 'UK' ? 'GB' : k;
}

String _deaccent(String s) {
  final b = StringBuffer();
  for (var i = 0; i < s.length; i++) {
    final ch = s[i];
    final k = _accented.indexOf(ch);
    b.write(k >= 0 ? _plain[k] : ch);
  }
  return b.toString();
}

/// A channel name as guides write it: no country prefix, quality, accents or signs.
String guideKey(String name) {
  var n = _deaccent(name.toLowerCase());
  n = n.replaceFirst(RegExp(r'^\s*[a-z]{2,3}\s*[:|\-]\s*'), '');
  n = n.replaceAll(RegExp(r'\b(8k|4k|uhd|fhd|hd|sd|raw|hevc|h265|1080p|720p|50fps|60fps|backup|vip)\b'), ' ');
  return n.replaceAll(RegExp(r'[^a-z0-9]+'), ' ').trim().replaceAll(RegExp(r'\s+'), ' ');
}

const _tail = {
  'mx', 'us', 'usa', 'es', 'esp', 'mexico', 'espana', 'spain', 'east', 'west', 'este', 'oeste', 'plus', 'premium', 'sports', 'sport', 'deportes',
  'network', 'channel', 'tv', 'en', 'vivo', 'live', '1', '2', '3', '4', '5', '6', '7', '8', '9', '10', 'hd', 'fhd', 'uhd', '4k',
};

/// The network's own channel ("ViX 2"), not one of its event feeds ("VIX: Costa Rica vs Brasil").
bool _own(String channelName, String network) {
  final k = guideKey(channelName);
  if (network.isEmpty || !(k == network || k.startsWith('$network '))) return false;
  return k.substring(network.length).trim().split(' ').every((w) => w.isEmpty || _tail.contains(w));
}

/// A single club's channel ("EPL Fulham"): the competition's name, then words that are no network or tail.
/// Offered only for a game of that club (the owner, 2026-12-12: Fulham's channel at City–Chelsea).
const _notClub = {
  'premier', 'league', 'sports', 'sport', 'channel', 'ch', 'tv', 'live', 'event', 'events', 'ppv', 'match', 'game',
  'extra', 'plus', 'main', 'multi', 'backup', 'raw', 'fps', '60fps', 'hd', 'fhd', 'uhd', 'sd', '4k', 'hevc', 'vip',
  'sky', 'bt', 'tnt', 'nbc', 'peacock', 'usa', 'dazn', 'bein', 'espn', 'fox', 'canal', 'movistar', 'viaplay', 'optus',
  'stan', 'supersport', 'star', 'paramount', 'amazon', 'prime', 'uk', 'us', 'en', 'es', 'ar', 'mena', 'xtra',
};
String _wordsFor = '';
Set<String> _wordsLast = const {};
Set<String> _wordsOf(String league) {
  if (league != _wordsFor) {
    _wordsLast = league.split(' ').where((x) => x.isNotEmpty).toSet();
    _wordsFor = league;
  }
  return _wordsLast;
}

bool clubChannel(String full, String league, [String group = '']) {
  final lw = _wordsOf(league);
  // neither the league nor "epl" anywhere in it: the answer for nearly all, without taking the names apart
  if (!full.contains('epl') && !group.contains('epl') && (lw.isEmpty || !lw.every(full.contains) && !lw.every(group.contains))) return false;
  var w = full.split(' ').where((x) => x.isNotEmpty).toList();
  // a country before it ("UK | EPL Fulham")
  while (w.length > 2 && w.first.length <= 3 && w.first != 'epl' && countryWord(w.first)) {
    w = w.sublist(1);
  }
  final named = w.isNotEmpty && (w.first == 'epl' || (lw.isNotEmpty && w.length > lw.length && w.take(lw.length).toSet().containsAll(lw)));
  final grouped = lw.isNotEmpty && (' $group '.contains(' epl ') || group.split(' ').toSet().containsAll(lw));
  if (!named && !grouped) return false;
  final rest = w.where((x) => x != 'epl' && !lw.contains(x) && !_tail.contains(x) && !_notClub.contains(x) && int.tryParse(x) == null).toList();
  return rest.isNotEmpty && rest.every((x) => x.length > 2);
}

bool countryWord(String w) => const {'uk', 'gb', 'us', 'usa', 'mx', 'mex', 'es', 'esp', 'ar', 'arg', 'it', 'ita', 'de', 'ger', 'fr', 'fra', 'pt', 'por', 'br', 'bra', 'ca', 'can', 'au', 'nl', 'tr', 'ie', 'in'}.contains(w);

bool _offTopic(String n) =>
    const ['news', 'noticias', 'business', 'kids', 'movies', 'cine', 'life', 'local', 'weather', 'music', 'comedy', 'drama', 'novelas'].any(n.contains);

int _usualRank(String name, String group, String full, String league, String sport) {
  final by = _byCountry[league];
  if (by == null) return -1;
  final home = _homeOf[league];
  final tiers = <List<Object>>[];
  if (sport == 'Soccer') {
    if (home != null) tiers.add([home, 3]);
    tiers.addAll([
      ['MX', 0],
      ['US', 2],
      ['ES', 1],
    ]);
    if (home != 'IT') tiers.add(['IT', 4]);
  } else {
    tiers.addAll([
      ['US', 2],
      ['MX', 0],
      ['ES', 1],
    ]);
    if (home != 'IT') tiers.add(['IT', 4]);
    if (home != null) tiers.add([home, 3]);
  }
  final extra = _elsewhere[league] ?? const <List<String>>[];
  String? where;
  var looked = false;
  for (var t = 0; t < tiers.length + extra.length; t++) {
    final String want;
    final List<String> names;
    var from = 0;
    if (t < tiers.length) {
      want = tiers[t][0] as String;
      names = by[tiers[t][1] as int];
    } else {
      names = extra[t - tiers.length];
      want = names[0];
      from = 1;
    }
    for (var i = from; i < names.length; i++) {
      final u = names[i];
      if (!full.contains(u) || !_own(name, u)) continue;
      if (want == '*') return t;
      if (!looked) {
        where = _usualCountry(name, group);
        looked = true;
      }
      if (want == where) return t;
    }
  }
  return -1;
}

// ---- the channels of a game ----------------------------------------------------------------

/// Each channel's names, read once a list: its name normalized, without tags, its group normalized, its country.
class ChannelIndex {
  final List<String> raw, groups, full, cw, grp, country;

  /// Named as a match ("Lakers vs Celtics"), and each one's exact name ([byName]): asked for every game.
  final List<bool> listing;
  final List<String> names;
  ChannelIndex(this.raw, this.groups, this.full, this.cw, this.grp, this.country)
      : listing = [for (final r in raw) _matchup.hasMatch(r)],
        names = [for (final r in raw) byName(r)];
}

ChannelIndex buildIndex(List<List<String>> a) {
  final raw = a[0], groups = a[1];
  final full = <String>[], cw = <String>[], grp = <String>[], country = <String>[];
  final groupNorm = <String, String>{}, groupCountry = <String, String>{};
  for (var i = 0; i < raw.length; i++) {
    final n = norm(raw[i]);
    full.add(n);
    cw.add(channelWords(raw[i]));
    final g = groups[i];
    grp.add(groupNorm[g] ??= norm(g));
    final k = countryOf(raw[i]);
    country.add(k.isNotEmpty ? k : (groupCountry[g] ??= countryOf(g)));
  }
  return ChannelIndex(raw, groups, full, cw, grp, country);
}

final _spaces = RegExp(r'\s+');

/// "n:espn hd": a channel by its exact name, every copy alike.
String byName(String name) => 'n:${name.trim().toLowerCase().split(_spaces).where((w) => w.isNotEmpty).join(' ')}';

/// {base name, quality words, country}, as a game's cards group them.
List<String> groupParts(String name, String country) {
  final w = norm(name).split(' ');
  final base = <String>[], q = <String>[];
  for (var i = 0; i < w.length; i++) {
    if (_quality.contains(w[i])) {
      q.add(w[i].toUpperCase());
    } else if (!(i == 0 && w.length > 1 && _regions.contains(w[i]))) {
      base.add(RegExp(r'^0+\d+$').hasMatch(w[i]) ? w[i].replaceFirst(RegExp(r'^0+'), '') : w[i]);
    }
  }
  return [base.join(' '), q.join(' '), country];
}

/// "k:espn|us": the card a channel lands on, whatever its quality or spelling.
String? byCard(String name, String country) {
  final p = groupParts(name, country);
  return p[0].isEmpty ? null : 'k:${p[0]}|${p[2]}';
}

/// One channel of a game, in all its versions ("FHD", "HD", "" for the plain one): indexes into the list.
class Feed {
  final String name, country;
  final int score;
  final List<String> quality = [];
  final List<int> index = [];
  Feed(this.name, this.country, this.score);

  /// The keys the owner's order and removals know it by.
  /// The keys of every copy in this feed, not just the first: copies such as "LA 1 /" and "LA 1 RAW"
  /// swap places, and a star kept by one copy's key could not be taken off by the other's (the owner,
  /// 2026-12-03).
  List<String> keys(ChannelIndex x) {
    final out = <String>[];
    for (final i in index) {
      final k = byCard(x.raw[i], x.country[i]);
      for (final e in [byName(x.raw[i]), if (k != null) k]) {
        if (!out.contains(e)) out.add(e);
      }
    }
    return out;
  }

  String get likely => score >= 5000
      ? 'Your pick'
      : score >= 1500
          ? 'Pinned by you'
          : score >= 1100
          ? 'Very likely'
          : score >= 900
              ? 'Usually shown here'
              : score >= 10
                  ? 'Likely'
                  : 'Worth a try';
}

class FindJob {
  final Game g;
  final ChannelIndex x;
  final List<String> moved;
  final Set<String> off;
  /// The channels given a sport or a competition on the TV (Pins): "n:…"/"k:…" → "league:…", "sport:…".
  final Map<String, Set<String>> pins;
  FindJob(this.g, this.x, this.moved, this.off, [this.pins = const {}]);
}

const versionOrder = ['4K', 'UHD', 'FHD', 'HD', '', 'SD', '8K', 'RAW'];

int versionRank(String q) {
  final k = q.replaceAll('·', '').trim().toUpperCase();
  final i = versionOrder.indexOf(k);
  if (i >= 0) return i;
  for (var j = 0; j < versionOrder.length; j++) {
    if (versionOrder[j].isNotEmpty && k.contains(versionOrder[j])) return j;
  }
  return 50;
}

final _qualityWords = RegExp(r'\b(8K|4K|UHD|FHD|HD|SD|RAW|HEVC|H265|1080p|720p|60fps|50fps|BACKUP|VIP)\b', caseSensitive: false);

/// The channels most likely to carry a game, in feeds, best first (Sports.feeds on the TV, without its guide).
List<Feed> findFeeds(FindJob j) {
  _usual();
  final g = j.g, x = j.x;
  final nets = <String>[];
  for (final n in g.networks) {
    final k = norm(n);
    nets.addAll(_aliases[k] ?? [k]);
  }
  final league = norm(g.league);
  final hasUsual = _byCountry.containsKey(g.league);
  final home = teamKeys(g.home, g.homeShort), away = teamKeys(g.away, g.awayShort);
  final homeFull = fullKeys(g.home), awayFull = fullKeys(g.away);
  final score = <int, int>{};
  // named for this very game, both sides in the name (THIS GAME)
  final own = <int>{};
  final usualRank = <int, int>{};
  var sureCount = 0;
  // the owner's pinned channels: this competition's, or the whole sport's
  final wantPin = {'league:${g.league}', 'sport:${g.sport}'};
  final pinned = <String, Set<String>>{};
  for (final e in j.pins.entries) {
    if (e.value.any(wantPin.contains)) pinned[e.key] = e.value;
  }
  final pinWords = <String>[];
  for (final k in pinned.keys) {
    if (!k.startsWith('k:')) continue;
    var best = '';
    for (final w in k.substring(2, k.lastIndexOf('|') > 2 ? k.lastIndexOf('|') : k.length).split(' ')) {
      if (w.length > best.length) best = w;
    }
    if (best.isNotEmpty) pinWords.add(best);
  }
  Set<String>? pinOf(int i) {
    if (pinned.isEmpty) return null;
    final n = pinned[x.names[i]];
    if (n != null) return n;
    if (!pinWords.any(x.full[i].contains)) return null;
    final k = byCard(x.raw[i], x.country[i]);
    return k == null ? null : pinned[k];
  }

  for (var i = 0; i < x.raw.length; i++) {
    final full = x.full[i], cw = x.cw[i];
    final pin = pinOf(i);
    final listing = x.listing[i];
    final h = listing ? _any(full, home) : _any(full, homeFull), a = listing ? _any(full, away) : _any(full, awayFull);
    // a match named: both of this game's teams, and not another day's
    if (listing && !(h && a) && pin == null) continue;
    // another club's own channel, even one starred
    if (!h && !a && clubChannel(full, league, x.grp[i])) continue;
    if ((listing || (h && a)) && otherDay(x.raw[i], g) && pin == null) continue;
    var s = 0;
    if (pin != null) s += pin.contains('league:${g.league}') ? 2000 : 1500;
    if (h && a) {
      s += 10;
    } else if ((h || a) && (leagueIn(full, league) || leagueIn(x.grp[i], league) || (g.league == 'Premier League' && ' $full '.contains(' epl ')))) {
      s += 6;
    }
    for (final n in nets) {
      if (cw == n) {
        s += 5;
        break;
      }
      if (sameNetwork(cw, n)) {
        s += 3;
        break;
      }
    }
    if (hasUsual) {
      final r = _usualRank(x.raw[i], x.groups[i], full, g.league, g.sport);
      if (r >= 0 && !_offTopic(full)) usualRank[i] = r;
    }
    if (h && a) {
      s += 1100;
      sureCount++;
      own.add(i);
    }
    if (s > 0 || usualRank.containsKey(i)) score[i] = s;
  }
  // the usual networks: a few of each country's, fewer when the game's own channels were found
  final u = usualRank.entries.toList()..sort((p, q) => p.value - q.value);
  final perTier = <int, int>{};
  var taken = 0;
  final perCountry = sureCount >= 3 ? 3 : 9, most = sureCount >= 3 ? 12 : 36;
  for (final e in u) {
    final n = perTier[e.value] ?? 0;
    final had = score[e.key];
    if (had != null && had >= 1100) continue;
    if (n < perCountry && taken < most) {
      perTier[e.value] = n + 1;
      taken++;
      score[e.key] = (had == null ? 0 : (had < 60 ? had : 60)) + 1000 - 40 * (e.value < 20 ? e.value : 20);
    } else if (had != null && had <= 0) {
      score.remove(e.key);
    }
  }
  // the ones the owner put first in this competition: always offered, above the rest
  final wanted = j.moved.toSet();
  if (wanted.isNotEmpty) {
    final hints = <String>[];
    for (final k in wanted) {
      if (!k.startsWith('k:')) continue;
      final base = k.substring(2, k.lastIndexOf('|') > 2 ? k.lastIndexOf('|') : k.length);
      var best = '';
      for (final w in base.split(' ')) {
        if (w.length > best.length) best = w;
      }
      if (best.isNotEmpty) hints.add(best);
    }
    for (var i = 0; i < x.raw.length; i++) {
      var hit = wanted.contains(x.names[i]);
      if (!hit && hints.any(x.full[i].contains)) hit = wanted.contains(byCard(x.raw[i], x.country[i]));
      if (!hit) continue;
      if (clubChannel(x.full[i], league, x.grp[i]) && !_any(x.full[i], homeFull) && !_any(x.full[i], awayFull)) continue;
      if (x.listing[i] && !score.containsKey(i)) continue;
      final was = score[i] ?? 0;
      score[i] = was > 5000 ? was : 5000;
    }
  }
  // the ones taken off, out before the places are counted
  bool isOff(int i) {
    if (j.off.isEmpty) return false;
    final n = x.names[i];
    if (j.off.contains('${g.league}\t$n') || j.off.contains('*\t$n')) return true;
    final k = byCard(x.raw[i], x.country[i]);
    return k != null && (j.off.contains('${g.league}\t$k') || j.off.contains('*\t$k'));
  }

  var found = score.keys.where((i) => !isOff(i)).toList()..sort((p, q) => score[q]! - score[p]!);
  // the game's own channels first, then the owner's and the rest, each in its order (the owner, 2026-12-26: the
  // ones put by hand played before THIS GAME's)
  found = [...found.where(own.contains), ...found.where((i) => !own.contains(i))];
  if (found.length > 60) found = found.sublist(0, 60);
  final by = <String, Feed>{};
  for (final i in found) {
    final p = groupParts(x.raw[i], x.country[i]);
    final key = '${p[0]}|${p[2]}';
    var f = by[key];
    if (f == null) {
      var shown = x.raw[i].replaceAll(_qualityWords, '').replaceAll(RegExp(r'\s{2,}'), ' ').trim();
      shown = shown.replaceFirst(RegExp(r'^\s*[A-Za-z]{2,4}\s*[|:\-–]\s*'), '').trim();
      f = by[key] = Feed(shown.isEmpty ? x.raw[i] : shown, p[2], score[i] ?? 0);
    }
    if (!f.quality.contains(p[1])) {
      f.quality.add(p[1]);
      f.index.add(i);
    }
  }
  // a copy whose country can't be told joins its channel's one feed that has a country
  final byBase = <String, List<String>>{};
  for (final k in by.keys) {
    (byBase[k.substring(0, k.lastIndexOf('|'))] ??= []).add(k);
  }
  for (final ks in byBase.values) {
    if (ks.length < 2) continue;
    final plain = ks.where((k) => k.endsWith('|')).toList(), named = ks.where((k) => !k.endsWith('|')).toList();
    if (named.length != 1 || plain.isEmpty) continue;
    final into = by[named.first]!;
    for (final k in plain) {
      final from = by.remove(k)!;
      for (var v = 0; v < from.index.length; v++) {
        var q = from.quality[v];
        while (into.quality.contains(q)) {
          q = '$q·';
        }
        into.quality.add(q);
        into.index.add(from.index[v]);
      }
    }
  }
  final out = by.values.toList();
  for (final f in out) {
    final order = List.generate(f.index.length, (k) => k)..sort((p, q) => versionRank(f.quality[p]) - versionRank(f.quality[q]));
    final qs = [for (final k in order) f.quality[k]], ix = [for (final k in order) f.index[k]];
    f.quality
      ..clear()
      ..addAll(qs);
    f.index
      ..clear()
      ..addAll(ix);
  }
  // the owner's order for this competition first, in it
  if (j.moved.isNotEmpty) {
    int rank(Feed f) {
      var best = -1;
      for (final i in f.index) {
        var r = j.moved.indexOf(byName(x.raw[i]));
        if (r < 0) {
          final k = byCard(x.raw[i], x.country[i]);
          if (k != null) r = j.moved.indexOf(k);
        }
        if (r >= 0 && (best < 0 || r < best)) best = r;
      }
      return best;
    }

    final was = List.of(out);
    out.sort((p, q) {
      final ia = rank(p), ib = rank(q);
      if (ia >= 0 || ib >= 0) return (ia < 0 ? 1 << 30 : ia).compareTo(ib < 0 ? 1 << 30 : ib);
      return was.indexOf(p) - was.indexOf(q);
    });
  }
  bool mine(Feed f) => f.index.any(own.contains);
  return [...out.where(mine), ...out.where((f) => !mine(f))];
}


/// The languages a feed can be set to by hand, and their names.
const feedLangs = {'en': 'English', 'es': 'Español', 'pt': 'Português', 'fr': 'Français', 'de': 'Deutsch', 'it': 'Italiano', 'ar': 'العربية', 'nl': 'Nederlands', 'tr': 'Türkçe', 'pl': 'Polski'};

/// A feed's language, as on the TV: the owner's word first ([over], by its keys), then its name
/// ("TUDN", "Deportes", "ESPN Latino"), then its country (US and UK English, MX and ES Spanish…); "" unknown.
String feedLanguage(Feed f, ChannelIndex x, Map<String, String> over) {
  for (final k in f.keys(x)) {
    final o = over[k];
    if (o != null) return o;
  }
  final n = ' ${norm(f.name)} ';
  for (final w in const [' deportes ', ' tudn ', ' univision ', ' unimas ', ' telemundo ', ' galavision ', ' vix ', ' espanol ', ' spanish ', ' latino ', ' latam ', ' lat ', ' esp ']) {
    if (n.contains(w)) return 'es';
  }
  if (n.contains(' english ') || n.contains(' eng ')) return 'en';
  if (n.contains(' portugues ') || n.contains(' brasil ')) return 'pt';
  if (n.contains(' arabic ') || n.contains(' arab ')) return 'ar';
  if (n.contains(' french ') || n.contains(' francais ')) return 'fr';
  switch (f.country.toUpperCase()) {
    case 'US' || 'GB' || 'UK' || 'CA' || 'AU' || 'IE' || 'NZ' || 'ZA':
      return 'en';
    case 'MX' || 'ES' || 'CO' || 'CL' || 'PE' || 'VE' || 'EC' || 'UY' || 'PY' || 'BO' || 'CR' || 'GT' || 'HN' || 'SV' || 'NI' || 'PA' || 'DO' || 'PR' || 'CU' || 'LAT' || 'AR':
      return 'es';
    case 'BR' || 'PT':
      return 'pt';
    case 'FR' || 'BE':
      return 'fr';
    case 'DE' || 'AT' || 'CH':
      return 'de';
    case 'IT':
      return 'it';
    case 'NL':
      return 'nl';
    case 'TR':
      return 'tr';
    case 'PL':
      return 'pl';
    case 'SA' || 'AE' || 'QA' || 'EG' || 'MA' || 'DZ' || 'TN' || 'KW' || 'JO' || 'LB':
      return 'ar';
  }
  return '';
}
