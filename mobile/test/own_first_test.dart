import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/sports_brain.dart';

// The channel named for the game plays before the ones the owner put by hand, which stay after it (2026-12-26).
void main() {
  test('THIS GAME first, then the owner\'s, none taken out', () {
    final names = ['US: USA NETWORK HD', 'SKY SPORTS MAIN EVENT', 'PPV 07: Aston Villa vs Leeds United', 'PPV 08: Chelsea vs Everton', 'TNT SPORTS 1'];
    final x = buildIndex([names, [for (final _ in names) 'SPORTS']]);
    final g = Game.fromJson({'id': '1', 'league': 'Premier League', 'sport': 'soccer', 'home': 'Aston Villa', 'away': 'Leeds United', 'homeShort': 'AVL', 'awayShort': 'LEE', 'state': 'in'});
    final mine = [byName(names[4]), byName(names[1])];
    final got = [for (final f in findFeeds(FindJob(g, x, mine, {}))) f.name];
    expect(got.first, contains('Aston Villa vs Leeds'), reason: '$got');
    expect(got[1], contains('TNT SPORTS'), reason: '$got');
    expect(got[2].toUpperCase(), contains('SKY SPORTS'), reason: '$got');
    expect(got.join(), isNot(contains('Everton')));
  });
}
