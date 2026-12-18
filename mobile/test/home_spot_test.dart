import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/home_cine.dart';
import 'package:lumen_mobile/sports_brain.dart';

Game g(String id, String state, int start, {String home = ''}) => Game()
  ..id = id
  ..state = state
  ..startMs = start
  ..homeId = home;

void main() {
  test("a followed team's game first, then on now, then still to come, then the ones over", () {
    final out = HomeSpot.order([
      g('over', 'post', 10),
      g('later', 'pre', 500),
      g('now', 'in', 100),
      g('mine', 'pre', 900, home: '7'),
    ], (x) => x.homeId == '7');
    expect(out.map((e) => e.id), ['mine', 'now', 'later', 'over']);
  });
}
