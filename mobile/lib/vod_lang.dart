import 'addons.dart' show Preview;
import 'iptv_vod.dart';

/// The language a provider marks a film or series with (the owner, 2026-12-23: "EN", "AR" and so on, to keep to one
/// language, as the app he liked does): from the start of its name ("EN - Dune", "[AR] Dune", "|FR| Dune"), else
/// from its category ("EN| NETFLIX", "SPANISH MOVIES"). Two letters, the same everywhere; '' when nothing says.

/// A mark a provider puts before a name, to its language.
const _codes = {
  'EN': 'EN', 'ENG': 'EN', 'UK': 'EN', 'US': 'EN', 'GB': 'EN',
  'ES': 'ES', 'SPA': 'ES', 'ESP': 'ES', 'LAT': 'ES', 'LATINO': 'ES', 'LATAM': 'ES', 'MX': 'ES', 'CAST': 'ES',
  'FR': 'FR', 'FRA': 'FR', 'VF': 'FR', 'VOSTFR': 'FR',
  'DE': 'DE', 'GER': 'DE', 'GE': 'DE',
  'IT': 'IT', 'ITA': 'IT',
  'PT': 'PT', 'POR': 'PT', 'BR': 'PT', 'PTBR': 'PT',
  'AR': 'AR', 'ARA': 'AR', 'ARAB': 'AR',
  'NL': 'NL', 'NED': 'NL', 'DUT': 'NL',
  'TR': 'TR', 'TUR': 'TR',
  'PL': 'PL', 'POL': 'PL',
  'RU': 'RU', 'RUS': 'RU',
  'IN': 'HI', 'HI': 'HI', 'HIN': 'HI',
  'SE': 'SV', 'SV': 'SV', 'SWE': 'SV',
  'NO': 'NO', 'NOR': 'NO',
  'DK': 'DA', 'DA': 'DA',
  'FI': 'FI', 'FIN': 'FI',
  'GR': 'EL', 'EL': 'EL',
  'RO': 'RO', 'ROM': 'RO',
  'AL': 'SQ', 'ALB': 'SQ', 'SQ': 'SQ',
  'EX': 'YU', 'EXYU': 'YU', 'YU': 'YU', 'HR': 'YU', 'RS': 'YU', 'BA': 'YU',
  'HU': 'HU', 'HUN': 'HU',
  'CZ': 'CS', 'CS': 'CS', 'SK': 'SK',
  'KR': 'KO', 'KO': 'KO', 'KOR': 'KO',
  'JP': 'JA', 'JA': 'JA', 'JAP': 'JA',
  'CN': 'ZH', 'ZH': 'ZH', 'CHI': 'ZH',
  'PK': 'UR', 'UR': 'UR',
  'IR': 'FA', 'FA': 'FA', 'PER': 'FA',
  'KU': 'KU', 'KUR': 'KU',
  'IL': 'HE', 'HE': 'HE',
  'BG': 'BG', 'UA': 'UK', 'UKR': 'UK', 'TH': 'TH', 'VN': 'VI', 'VI': 'VI', 'ID': 'ID', 'PH': 'TL', 'BN': 'BN', 'TA': 'TA', 'TE': 'TE',
  'MULTI': 'MULTI', 'MULTISUB': 'MULTI',
};

/// Words a category says its language with.
const _words = {
  'english': 'EN', 'spanish': 'ES', 'español': 'ES', 'espanol': 'ES', 'castellano': 'ES', 'latino': 'ES', 'french': 'FR', 'français': 'FR',
  'francais': 'FR', 'german': 'DE', 'deutsch': 'DE', 'italian': 'IT', 'italiano': 'IT', 'portugu': 'PT', 'brasil': 'PT', 'brazil': 'PT',
  'arabic': 'AR', 'عربي': 'AR', 'dutch': 'NL', 'nederland': 'NL', 'turk': 'TR', 'polish': 'PL', 'polski': 'PL', 'russian': 'RU',
  'hindi': 'HI', 'bollywood': 'HI', 'swedish': 'SV', 'norweg': 'NO', 'danish': 'DA', 'finnish': 'FI', 'greek': 'EL', 'romanian': 'RO',
  'albanian': 'SQ', 'shqip': 'SQ', 'hungarian': 'HU', 'czech': 'CS', 'korean': 'KO', 'k-drama': 'KO', 'japanese': 'JA', 'anime': 'JA',
  'chinese': 'ZH', 'urdu': 'UR', 'pakistan': 'UR', 'persian': 'FA', 'farsi': 'FA', 'kurdish': 'KU', 'hebrew': 'HE', 'bulgarian': 'BG',
  'ukrainian': 'UK', 'thai': 'TH', 'vietnam': 'VI', 'indonesia': 'ID', 'filipino': 'TL', 'tagalog': 'TL', 'bengali': 'BN', 'bangla': 'BN',
  'tamil': 'TA', 'telugu': 'TE', 'multi': 'MULTI',
};

/// Each language's name, for the filter.
const langNames = {
  'EN': 'English', 'ES': 'Spanish', 'FR': 'French', 'DE': 'German', 'IT': 'Italian', 'PT': 'Portuguese', 'AR': 'Arabic', 'NL': 'Dutch',
  'TR': 'Turkish', 'PL': 'Polish', 'RU': 'Russian', 'HI': 'Hindi', 'SV': 'Swedish', 'NO': 'Norwegian', 'DA': 'Danish', 'FI': 'Finnish',
  'EL': 'Greek', 'RO': 'Romanian', 'SQ': 'Albanian', 'YU': 'Ex-Yu', 'HU': 'Hungarian', 'CS': 'Czech', 'SK': 'Slovak', 'KO': 'Korean',
  'JA': 'Japanese', 'ZH': 'Chinese', 'UR': 'Urdu', 'FA': 'Persian', 'KU': 'Kurdish', 'HE': 'Hebrew', 'BG': 'Bulgarian', 'UK': 'Ukrainian',
  'TH': 'Thai', 'VI': 'Vietnamese', 'ID': 'Indonesian', 'TL': 'Filipino', 'BN': 'Bengali', 'TA': 'Tamil', 'TE': 'Telugu', 'MULTI': 'Multi',
};

/// "EN - ", "[EN] ", "|EN| ", "EN: ", "(EN) " before a name.
final _lead = RegExp(r'^\s*[\[\(|]?\s*([A-Za-z]{2,7})\s*[\]\)|:\-–]+\s*');
final _tags = RegExp(r'\b(MULTI(?:-?SUB)?|DUB(?:BED)?|SUB(?:BED)?|4K|UHD|FHD|1080P|720P|HDR|HEVC|H\.?265|VOSTFR|VF)\b', caseSensitive: false);

/// The language a mark at the start of [s] gives, and the rest of it.
(String, String) _leading(String s) {
  final m = _lead.firstMatch(s);
  if (m == null) return ('', s);
  final code = _codes[m.group(1)!.toUpperCase()];
  if (code == null) return ('', s);
  return (code, s.substring(m.end));
}

/// The language a category's name gives ("EN | ACTION", "FRENCH MOVIES"), '' when it doesn't say.
String catLang(String cat) {
  final l = _leading(cat).$1;
  if (l.isNotEmpty) return l;
  final c = cat.toLowerCase();
  for (final e in _words.entries) {
    if (c.contains(e.key)) return e.value;
  }
  return '';
}

final Expando<(String, String, List<String>)> _read = Expando();

extension VodTitle on IptvItem {
  (String, String, List<String>) get _r => _read[this] ??= _reading();

  (String, String, List<String>) _reading() {
    var (lang, rest) = _leading(name);
    if (lang.isEmpty) {
      final cat = (kind == 'series' ? IptvVod.i.seriesCats : IptvVod.i.movieCats)[this.cat] ?? '';
      lang = _leading(cat).$1;
      if (lang.isEmpty) {
        final c = cat.toLowerCase();
        for (final e in _words.entries) {
          if (c.contains(e.key)) {
            lang = e.value;
            break;
          }
        }
      }
    }
    final tags = <String>{for (final m in _tags.allMatches(rest)) m.group(1)!.toUpperCase().replaceAll('DUBBED', 'DUB').replaceAll('SUBBED', 'SUB')}.toList();
    var clean = rest.replaceAll(RegExp(r'\[[^\]]*\]'), ' ').replaceAll(_tags, ' ').replaceAll(RegExp(r'\(\s*(19|20)\d\d\s*\)'), ' ');
    clean = clean.replaceAll(RegExp(r'[\s\-–|:]+$'), '').replaceAll(RegExp(r'\s{2,}'), ' ').trim();
    if (clean.isEmpty) clean = name.trim();
    return (lang, clean, tags);
  }

  /// Two letters ("EN"), "MULTI", or '' when the provider doesn't say.
  String get lang => _r.$1;

  /// Its name without the provider's marks: "EN - Dune (2021) 4K" is "Dune".
  String get clean => _r.$2;

  /// What the name says about this copy: MULTI, DUB, SUB, 4K…
  List<String> get tags => _r.$3;

  /// The same film or series across copies: its clean name, kind and year.
  String get sameKey {
    final n = clean.toLowerCase().replaceAll(RegExp(r'[^a-z0-9\u00c0-\u024f\u0600-\u06ff]+'), ' ').replaceAll(RegExp(r'^the '), '').trim();
    return '$kind|$n|$year';
  }

  /// Its tile: the clean name, the same id (Continue watching finds it as before).
  Preview get cleanPreview => Preview({'id': metaId, 'type': kind == 'series' ? 'series' : 'movie', 'name': clean, 'poster': poster, 'releaseInfo': year, 'description': plot});

  /// A short line under its poster: language and year.
  String get badgeLine => [if (lang.isNotEmpty) lang, ...tags.where((t) => t != lang).take(1), if (year.isNotEmpty) year].join(' · ');
}

/// The copies of each film or series as one, the one shown first in [prefer] (its language) when there is one,
/// else the newest. Keeps the order of [l] (each group where its first copy was).
List<List<IptvItem>> oneTile(List<IptvItem> l, String prefer) {
  final by = <String, List<IptvItem>>{};
  for (final t in l) {
    (by[t.sameKey] ??= []).add(t);
  }
  return [
    for (final g in by.values)
      if (prefer.isEmpty) g else [...g.where((t) => t.lang == prefer), ...g.where((t) => t.lang != prefer)],
  ];
}

/// How many of [l] are in each language, most first.
List<(String, int)> langCounts(Iterable<IptvItem> l) {
  final n = <String, int>{};
  for (final t in l) {
    if (t.lang.isNotEmpty) n[t.lang] = (n[t.lang] ?? 0) + 1;
  }
  return n.entries.map((e) => (e.key, e.value)).toList()..sort((a, b) => b.$2 - a.$2);
}
