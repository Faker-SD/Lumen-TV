import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/iptv_vod.dart';
import 'package:lumen_mobile/vod_lang.dart';

// The provider's language marks (the owner, 2026-12-23): EN, AR… read from the name or the category, the clean
// name without them, and the copies of one film as one tile.
void main() {
  IptvItem m(String name, {String cat = '1', String year = '2021', int added = 0}) => IptvItem(0, 'movie', name, name, '', cat, 'mkv', '', year, '', added);

  test('the language and the clean name, from the name', () {
    expect((m('EN - Dune Part One').lang, m('EN - Dune Part One').clean), ('EN', 'Dune Part One'));
    expect((m('[AR] Dune (2021)').lang, m('[AR] Dune (2021)').clean), ('AR', 'Dune'));
    expect((m('|FR| Dune 4K').lang, m('|FR| Dune 4K').clean), ('FR', 'Dune'));
    expect(m('|FR| Dune 4K').tags, ['4K']);
    expect(m('The Whale').lang, '');
    expect(m('The Whale').clean, 'The Whale');
    expect(m('LAT - Wicked').lang, 'ES');
  });

  test('the language from the category when the name says nothing', () {
    IptvVod.i.movieCats = {'5': 'SPANISH MOVIES', '6': 'EN| NETFLIX', '7': 'Top imdb/oscar movies'};
    expect(m('Coco', cat: '5').lang, 'ES');
    expect(m('Wicked', cat: '6').lang, 'EN');
    expect(m('Dune', cat: '7').lang, '');
  });

  test('copies as one tile, the preferred language first', () {
    final l = [m('EN - Dune'), m('AR - Dune'), m('DE - Dune 4K'), m('EN - Wicked', year: '2024'), m('Dune', year: '1984')];
    final g = oneTile(l, 'AR');
    expect(g.length, 3);
    expect(g.first.map((t) => t.lang).toList(), ['AR', 'EN', 'DE']);
    expect(langCounts(l).first, ('EN', 2));
  });
}
