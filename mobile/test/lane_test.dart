import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/lane.dart';

void main() {
  test('never more than its width at once, in order, and one that fails lets the next in', () async {
    final lane = Lane(2);
    var on = 0, most = 0;
    final done = <int>[];
    final all = [
      for (var i = 0; i < 9; i++)
        lane.run(() async {
          on++;
          if (on > most) most = on;
          await Future<void>.delayed(const Duration(milliseconds: 3));
          on--;
          if (i == 3) throw StateError('no');
          done.add(i);
        }).catchError((_) {}),
    ];
    await Future.wait(all);
    expect(most, 2);
    expect(done, [0, 1, 2, 4, 5, 6, 7, 8]);
    // free again
    expect(await lane.run(() async => 5), 5);
  });
}
