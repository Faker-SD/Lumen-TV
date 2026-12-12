import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/sports_brain.dart';

// Another club's own channel is not offered for a game it isn't in (the owner, 2026-12-12).
void main() {
  test('club channels only for their own games', () {
    final names = ['EPL FULHAM', 'UK| EPL FULHAM', 'EPL: ARSENAL', 'EPL CHELSEA', 'UK| EPL MANCHESTER CITY', 'SKY SPORTS PREMIER LEAGUE', 'EPL 05', 'FULHAM'];
    final groups = ['EPL PREMIER LEAGUE', 'UK SPORTS', 'EPL PREMIER LEAGUE', 'EPL PREMIER LEAGUE', 'UK SPORTS', 'UK SPORTS', 'EPL PREMIER LEAGUE', 'EPL PREMIER LEAGUE'];
    final x = buildIndex([names, groups]);
    final g = Game.fromJson({'id': '1', 'league': 'Premier League', 'sport': 'Soccer', 'home': 'Manchester City', 'away': 'Chelsea', 'homeShort': 'MCI', 'awayShort': 'CHE', 'state': 'in'});
    final everyone = [for (final n in names) byName(n)];
    final got = findFeeds(FindJob(g, x, everyone, {})).map((f) => f.name.toUpperCase()).join(' / ');
    expect(got.contains('FULHAM'), isFalse, reason: got);
    expect(got.contains('ARSENAL'), isFalse, reason: got);
    expect(got.contains('CHELSEA'), isTrue, reason: got);
    expect(got.contains('MANCHESTER CITY'), isTrue, reason: got);
    expect(got.contains('SKY SPORTS'), isTrue, reason: got);
  });
}
