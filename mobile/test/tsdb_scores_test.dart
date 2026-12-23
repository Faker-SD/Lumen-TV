import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/sports_brain.dart';
import 'package:lumen_mobile/tsdb_scores.dart';

void main() {
  const l = League('tsdb/5650', 'Saudi Super Cup', 'Soccer');
  String day(Map<String, Object?> e) => jsonEncode(tsdbAsEspn(jsonEncode({'events': [e]})));
  Map<String, Object?> ev(String status, {String? hs, String? as, String? progress}) => {
        'idEvent': '2657267',
        'strEvent': 'Al-Ahli vs Al-Nassr',
        'strHomeTeam': 'Al-Ahli',
        'strAwayTeam': 'Al-Nassr',
        'strTimestamp': '2026-12-23T16:00:00',
        'strStatus': status,
        'intHomeScore': hs,
        'intAwayScore': as,
        'strProgress': progress,
      };

  test('the Saudi Super Cup from TheSportsDB reads as an ESPN game', () {
    final g = parseBoard(boardFor(l, day(ev('2H', hs: '1', as: '1', progress: '67')))).single;
    expect([g.home, g.away, g.homeScore, g.awayScore, g.state, g.league], ['Al-Ahli', 'Al-Nassr', '1', '1', 'in', 'Saudi Super Cup']);
    expect(g.startMs, DateTime.utc(2026, 12, 23, 16).millisecondsSinceEpoch);
    expect(parseBoard(boardFor(l, day(ev('NS')))).single.state, 'pre');
    expect(parseBoard(boardFor(l, day(ev('FT', hs: '2', as: '1')))).single.state, 'post');
    expect(isTsdb('soccer/ksa.1'), isFalse);
  });
}
