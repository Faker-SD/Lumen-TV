import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/sports_brain.dart';
import 'package:lumen_mobile/tsdb_scores.dart';

// an hour ago, as the feed writes it: on now unless it says it ended
final _start = DateTime.now().toUtc().subtract(const Duration(hours: 1));
final _hourAgo = _start.toIso8601String().substring(0, 19);

void main() {
  const l = League('tsdb/5650', 'Saudi Super Cup', 'Soccer');
  String day(Map<String, Object?> e) => jsonEncode(tsdbAsEspn(jsonEncode({'events': [e]})));
  Map<String, Object?> ev(String status, {String? hs, String? as, String? progress, String? when}) => {
        'idEvent': '2657267',
        'strEvent': 'Al-Ahli vs Al-Nassr',
        'strHomeTeam': 'Al-Ahli',
        'strAwayTeam': 'Al-Nassr',
        'strTimestamp': when ?? _hourAgo,
        'strStatus': status,
        'intHomeScore': hs,
        'intAwayScore': as,
        'strProgress': progress,
      };

  test('the Saudi Super Cup from TheSportsDB reads as an ESPN game', () {
    final g = parseBoard(boardFor(l, day(ev('2H', hs: '1', as: '1', progress: '67')))).single;
    expect([g.home, g.away, g.homeScore, g.awayScore, g.state, g.league], ['Al-Ahli', 'Al-Nassr', '1', '1', 'in', 'Saudi Super Cup']);
    expect(g.startMs, DateTime.parse('${_hourAgo}Z').millisecondsSinceEpoch);
    expect(parseBoard(boardFor(l, day(ev('NS')))).single.state, 'pre');
    expect(parseBoard(boardFor(l, day(ev('FT', hs: '2', as: '1')))).single.state, 'post');
    expect(isTsdb('soccer/ksa.1'), isFalse);
  });

  test('a game the free feed left at the second half is over three hours after it began', () {
    final long = DateTime.now().toUtc().subtract(const Duration(hours: 4)).toIso8601String().substring(0, 19);
    final g = parseBoard(boardFor(l, day(ev('2H', hs: '2', as: '1', when: long)))).single;
    expect([g.state, g.homeShort, g.homeId.isNotEmpty], ['post', 'AHL', true]);
  });
}
