import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/seen.dart';
import 'package:shared_preferences/shared_preferences.dart';

// Every episode finished, on every device (the owner, 2026-12-22).
void main() {
  test("an episode's title and kind from its id", () {
    expect(Seen.titleOf('tt0108778:6:8'), ('tt0108778', 'series'));
    expect(Seen.titleOf('kitsu:123:1:5'), ('kitsu:123', 'series'));
    expect(Seen.titleOf('tt1375666'), ('tt1375666', 'movie'));
  });

  test("the account's put here, this phone's sent up", () async {
    SharedPreferences.setMockInitialValues({});
    await Seen.i.mark('tt0108778:1:1', true);
    final up = await Seen.i.share({
      'v': {
        'tt0108778:6:8': ['tt0108778', 'series', 5],
      },
    });
    expect(Seen.i.done('tt0108778:6:8'), isTrue);
    expect((up!['v'] as Map).keys, containsAll(['tt0108778:6:8', 'tt0108778:1:1']));
    expect(await Seen.i.share(up), isNull);
  });
}
