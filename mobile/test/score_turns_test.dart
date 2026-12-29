import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/sports.dart';
import 'package:lumen_mobile/sports_brain.dart';

void main() {
  test('what is on is asked first, then what plays that day, then his order', () {
    final by = {for (final l in leagues) l.name: l};
    final his = [by['Premier League']!, by['NFL']!, by['MLS']!, by['NBA']!];
    Game g(String league, String state, int at) => Game()
      ..league = league
      ..state = state
      ..startMs = at;
    expect(scoreTurns(his, [g('NBA', 'in', 1), g('MLS', 'pre', 900)], 500).map((l) => l.name), ['NBA', 'MLS', 'Premier League', 'NFL']);
    // due to have begun counts as on
    expect(scoreTurns(his, [g('MLS', 'pre', 400)], 500).first.name, 'MLS');
    expect(scoreTurns(his, const [], 500), his);
  });

  test('a game never brought up to date is not shown as to come', () {
    const h = 3600000, now = 100 * h;
    Game g(String sport, String state, int start, [String clock = '']) => Game()
      ..sport = sport
      ..state = state
      ..startMs = start
      ..clock = clock;
    expect(lostGame(g('Soccer', 'pre', now - 7 * h), now), true);
    expect(lostGame(g('Soccer', 'pre', now - 7 * h, 'Delayed'), now), false);
    expect(lostGame(g('Soccer', 'pre', now - h), now), false);
    expect(lostGame(g('Soccer', 'in', now - 7 * h), now), false);
    expect(lostGame(g('Tennis', 'pre', now - 7 * h), now), false);
  });
}
