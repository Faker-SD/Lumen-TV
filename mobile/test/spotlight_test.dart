import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/home_hub.dart';
import 'package:lumen_mobile/sports_brain.dart';

Game g(String id, String sport, int start, {String state = 'pre', String home = ''}) => Game()
  ..id = id
  ..sport = sport
  ..startMs = start
  ..state = state
  ..homeId = home;

void main() {
  final order = ['soccer', 'soccer', 'basketball', 'football'];
  bool none(Game _) => false;

  test('the first sport in the order comes first, its games by time', () {
    final out = HomeHub.spotGames([
      g('nba-late', 'basketball', 900),
      g('epl-late', 'soccer', 500),
      g('epl-early', 'soccer', 100),
      g('nba-early', 'basketball', 50),
    ], none, order);
    expect(out.map((e) => e.id), ['epl-early', 'epl-late', 'nba-early', 'nba-late']);
  });

  test('a game on now comes before the later ones of its sport; finished games are left out', () {
    final out = HomeHub.spotGames([
      g('later', 'soccer', 300),
      g('done', 'soccer', 10, state: 'post'),
      g('now', 'soccer', 100, state: 'in'),
    ], none, order);
    expect(out.map((e) => e.id), ['now', 'later']);
  });

  test('a sport with nothing left today gives way to the next', () {
    final out = HomeHub.spotGames([
      g('done', 'soccer', 10, state: 'post'),
      g('nfl', 'football', 200),
      g('nba', 'basketball', 400),
    ], none, order);
    expect(out.map((e) => e.id), ['nba', 'nfl']);
  });

  test("a followed team's game is always first", () {
    final out = HomeHub.spotGames([
      g('epl', 'soccer', 100),
      g('mine', 'basketball', 900, home: '7'),
    ], (x) => x.homeId == '7', order);
    expect(out.first.id, 'mine');
  });
}
