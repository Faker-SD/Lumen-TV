import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/addons.dart';
import 'package:lumen_mobile/play_prefs.dart';
import 'package:lumen_mobile/source_race.dart';

// The add-ons' order in his list decides (the owner, 2026-12-26: the second always played).

Source s(String addon, String title) => Source(addon, {'name': title, 'title': title, 'url': 'https://x.test/${title.hashCode}'});

void main() {
  final all = [s('SELection', '720p a'), s('SELection', '1080p b'), s('Other', '2160p c'), s('Other', '1080p d')];
  tearDown(() => PlayPrefs.i
    ..favAddon = ''
    ..streamMode = 'auto'
    ..firstRes = 'best');

  test('the first in the list goes first, even when another has the resolution asked for', () {
    PlayPrefs.i.firstRes = '4k';
    expect(PlayPrefs.i.pick(all).map((x) => x.addon), ['SELection', 'SELection', 'Other', 'Other']);
    PlayPrefs.i.firstRes = '1080p';
    expect(PlayPrefs.i.pick(all).map((x) => x.name), ['1080p b', '720p a', '1080p d', '2160p c'], reason: 'inside each, the one asked for');
  });

  test('an add-on chosen by name still goes before, and None takes the best of all', () {
    PlayPrefs.i.favAddon = 'Other';
    expect(PlayPrefs.i.pick(all).first.addon, 'Other');
    PlayPrefs.i
      ..favAddon = PlayPrefs.bestOfAll
      ..firstRes = '4k';
    expect(PlayPrefs.i.pick(all).first.name, '2160p c');
  });

  test('best resolution: the first add-on\'s sharpest, not its first nor a sharper one below it', () {
    final l = [s('SELection', '1080p a'), s('SELection', '4K HDCAM'), s('SELection', '[RD download] 2160p'), s('SELection', '4K b'), s('SELection', '4K c'), s('Other', '2160p d')];
    PlayPrefs.i.streamMode = 'sharp';
    PlayPrefs.i.firstRes = '1080p';
    expect(PlayPrefs.i.pick(l).map((x) => x.name), ['4K b', '4K c', '1080p a', '4K HDCAM', '[RD download] 2160p', '2160p d']);
    PlayPrefs.i.favAddon = PlayPrefs.bestOfAll;
    expect(PlayPrefs.i.pick(l).take(3).map((x) => x.name), ['4K b', '4K c', '2160p d']);
  });

  test('an add-on above still to answer is waited for; one with nothing is not', () {
    expect(firstAnswered([null, ['x']]), isFalse);
    expect(firstAnswered([<String>[], ['x'], null]), isTrue);
    expect(firstAnswered([['x'], null]), isTrue);
    expect(firstAnswered(<List<String>?>[[], []]), isFalse);
  });

  test("the quickest is looked for only among the first one's own", () async {
    // one of its own only: nothing to race, and the second add-on isn't asked
    final l = [all.first, all[2], all[3]];
    expect(await SourceRace.fastest(l, oneAddon: true), same(l));
  });
}
