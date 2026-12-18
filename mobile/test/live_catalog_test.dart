import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/addons.dart';

Addon addon(String name, Catalog c) => Addon('https://x/manifest.json', name, [c], const ['catalog'], const ['movie']);

void main() {
  test('a channel or event kind is live', () {
    final c = Catalog('tv', 'all', 'Channels');
    expect(liveCatalogOf(addon('Anything', c), c), isTrue);
  });
  test('games listed as films are live when the add-on or catalog says so', () {
    final c = Catalog('movie', 'ls_events', 'Today');
    expect(liveCatalogOf(addon('Live Sports', c), c), isTrue);
    final d = Catalog('movie', 'today', 'Live Events');
    expect(liveCatalogOf(addon('Streams', d), d), isTrue);
  });
  test('an ordinary film catalog is not', () {
    final c = Catalog('movie', 'top', 'Popular');
    expect(liveCatalogOf(addon('Cinemeta', c), c), isFalse);
    final d = Catalog('series', 'tvdb', 'Trending series');
    expect(liveCatalogOf(addon('TMDB Addon', d), d), isFalse);
  });
  test('a postponed or cancelled event is left off; others stay', () {
    final l = [
      Preview({'id': 'a', 'name': 'Arsenal vs Chelsea', 'releaseInfo': 'POSTPONED'}),
      Preview({'id': 'b', 'name': 'Lakers vs Suns', 'releaseInfo': 'LIVE'}),
      Preview({'id': 'c', 'name': 'Napoli vs Roma (Cancelled)'}),
    ];
    expect(notCalledOff(l).map((p) => p.id), ['b']);
  });
  test('words in every description do not take a whole row away', () {
    final l = [for (var k = 0; k < 5; k++) Preview({'id': '$k', 'name': 'Game $k', 'description': 'Streams may be postponed or cancelled.'})];
    expect(notCalledOff(l).length, 5);
  });
}
