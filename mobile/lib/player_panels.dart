import 'package:flutter/material.dart';
import 'package:media_kit/media_kit.dart';

import 'multi.dart';
import 'addons.dart';
import 'source_race.dart';
import 'seen.dart';
import 'ui.dart';
import 'net_image.dart';

/// The panels over the film: Subtitles (by language, then each file, then delay and size), Audio,
/// Sources (by add-on) and Episodes (by season). Each fills its side of the screen, the film dim behind.

const _blue = Color(0xFFFF6A3D);
const _panel = Color(0xF0151821);

const _langs = {
  'en': 'English',
  'eng': 'English',
  'es': 'Spanish',
  'spa': 'Spanish',
  'es-419': 'Spanish (Latin America)',
  'spl': 'Spanish (Latin America)',
  'ea': 'Spanish (Latin America)',
  'pt': 'Portuguese',
  'por': 'Portuguese',
  'pob': 'Portuguese (Brazil)',
  'pt-br': 'Portuguese (Brazil)',
  'pb': 'Portuguese (Brazil)',
  'est': 'Estonian',
  'et': 'Estonian',
  'ice': 'Icelandic',
  'isl': 'Icelandic',
  'is': 'Icelandic',
  'lav': 'Latvian',
  'lv': 'Latvian',
  'lit': 'Lithuanian',
  'lt': 'Lithuanian',
  'nob': 'Norwegian',
  'nno': 'Norwegian',
  'nb': 'Norwegian',
  'nn': 'Norwegian',
  'gle': 'Irish',
  'ga': 'Irish',
  'mac': 'Macedonian',
  'mkd': 'Macedonian',
  'mk': 'Macedonian',
  'alb': 'Albanian',
  'sqi': 'Albanian',
  'sq': 'Albanian',
  'bos': 'Bosnian',
  'bs': 'Bosnian',
  'fil': 'Filipino',
  'tl': 'Filipino',
  'tgl': 'Filipino',
  'kur': 'Kurdish',
  'ku': 'Kurdish',
  'urd': 'Urdu',
  'ur': 'Urdu',
  'swa': 'Swahili',
  'sw': 'Swahili',
  'fr': 'French',
  'fre': 'French',
  'fra': 'French',
  'de': 'German',
  'ger': 'German',
  'deu': 'German',
  'it': 'Italian',
  'ita': 'Italian',
  'ja': 'Japanese',
  'jpn': 'Japanese',
  'ko': 'Korean',
  'kor': 'Korean',
  'zh': 'Chinese',
  'chi': 'Chinese',
  'zho': 'Chinese',
  'ze': 'Chinese',
  'ar': 'Arabic',
  'ara': 'Arabic',
  'ru': 'Russian',
  'rus': 'Russian',
  'nl': 'Dutch',
  'dut': 'Dutch',
  'nld': 'Dutch',
  'pl': 'Polish',
  'pol': 'Polish',
  'tr': 'Turkish',
  'tur': 'Turkish',
  'el': 'Greek',
  'gre': 'Greek',
  'ell': 'Greek',
  'bn': 'Bengali',
  'ben': 'Bengali',
  'hi': 'Hindi',
  'hin': 'Hindi',
  'sv': 'Swedish',
  'swe': 'Swedish',
  'no': 'Norwegian',
  'nor': 'Norwegian',
  'da': 'Danish',
  'dan': 'Danish',
  'fi': 'Finnish',
  'fin': 'Finnish',
  'he': 'Hebrew',
  'heb': 'Hebrew',
  'id': 'Indonesian',
  'ind': 'Indonesian',
  'ms': 'Malay',
  'may': 'Malay',
  'msa': 'Malay',
  'th': 'Thai',
  'tha': 'Thai',
  'vi': 'Vietnamese',
  'vie': 'Vietnamese',
  'ro': 'Romanian',
  'rum': 'Romanian',
  'ron': 'Romanian',
  'hu': 'Hungarian',
  'hun': 'Hungarian',
  'cs': 'Czech',
  'cze': 'Czech',
  'ces': 'Czech',
  'uk': 'Ukrainian',
  'ukr': 'Ukrainian',
  'hr': 'Croatian',
  'hrv': 'Croatian',
  'sr': 'Serbian',
  'srp': 'Serbian',
  'bg': 'Bulgarian',
  'bul': 'Bulgarian',
  'sk': 'Slovak',
  'slo': 'Slovak',
  'slk': 'Slovak',
  'sl': 'Slovenian',
  'slv': 'Slovenian',
  'fa': 'Persian',
  'per': 'Persian',
  'fas': 'Persian',
  'ta': 'Tamil',
  'tam': 'Tamil',
  'te': 'Telugu',
  'tel': 'Telugu',
  'ml': 'Malayalam',
  'mal': 'Malayalam',
  'ca': 'Catalan',
  'cat': 'Catalan',
  'eu': 'Basque',
  'baq': 'Basque',
};

/// A language's codes as files name it ("English" → en, eng), its regional kinds too, for mpv's alang.
List<String> langCodes(String name) {
  final base = name.split(' (').first;
  return [
    for (final e in _langs.entries)
      if (e.value == name || e.value.split(' (').first == base) e.key,
    base.toLowerCase()
  ];
}

/// Every language name there is, A to Z (to take some off the Subtitles panel).
List<String> get allLangNames => (_langs.values.toSet().toList()..sort());

/// "spa" → "Spanish"; a name already ("Spanish") as it is; nothing → "Unknown".
String langName(String? code) {
  final c = (code ?? '').trim();
  if (c.isEmpty || c == 'und') return 'Unknown';
  final n = _langs[c.toLowerCase()];
  if (n != null) return n;
  return c.length <= 3 ? c.toUpperCase() : '${c[0].toUpperCase()}${c.substring(1)}';
}

/// One subtitle to choose: in the file, or from an add-on.
class SubPick {
  final String lang, label, from;
  final SubtitleTrack track;
  SubPick(this.lang, this.label, this.from, this.track);
}

/// A panel's frame: its title, Close, and what's in it; across the screen or on the right.
/// A small panel over the film, the rest of the screen still showing (a tap outside closes it): Audio at the
/// bottom right, Speed along the bottom.
Widget popFrame(
        {required String title,
        required VoidCallback close,
        required Widget child,
        Alignment at = Alignment.bottomRight,
        double width = 320,
        double maxHeight = 0.6}) =>
    Positioned.fill(
      child: Stack(children: [
        Positioned.fill(child: GestureDetector(onTap: close, child: Container(color: Colors.black26))),
        SafeArea(
          child: Align(
            alignment: at,
            child: Padding(
              padding: const EdgeInsets.fromLTRB(16, 16, 16, 90),
              child: LayoutBuilder(
                builder: (c, box) => Container(
                  width: width,
                  constraints: BoxConstraints(maxHeight: box.maxHeight * maxHeight),
                  padding: const EdgeInsets.fromLTRB(16, 12, 8, 12),
                  decoration: BoxDecoration(
                      color: const Color(0xF2151821), borderRadius: BorderRadius.circular(18), border: Border.all(color: Colors.white12)),
                  child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
                    Row(children: [
                      Expanded(child: Text(title, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w800))),
                      IconButton(visualDensity: VisualDensity.compact, icon: const Icon(Icons.close_rounded, size: 20), onPressed: close),
                    ]),
                    Flexible(child: child),
                  ]),
                ),
              ),
            ),
          ),
        ),
      ]),
    );

Widget panelFrame(
    {required String title, required VoidCallback close, required Widget child, bool right = false, String? sub, double rightWidth = 0}) {
  final body = Container(
    color: right ? _panel : const Color(0xE0101218),
    // the narrow one at the right: close to its edges (owner, 2026-11-30)
    padding: rightWidth > 0 ? const EdgeInsets.fromLTRB(14, 10, 10, 0) : const EdgeInsets.fromLTRB(28, 18, 24, 0),
    child: SafeArea(
      bottom: false,
      left: rightWidth == 0,
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Row(children: [
          Expanded(child: Text(title, style: TextStyle(fontSize: rightWidth > 0 ? 16 : 26, fontWeight: FontWeight.w800))),
          TextButton(
            // the side panel's head small (the owner, 2026-12-07)
            style: TextButton.styleFrom(
                backgroundColor: Colors.white10,
                visualDensity: rightWidth > 0 ? VisualDensity.compact : null,
                padding: rightWidth > 0 ? const EdgeInsets.symmetric(horizontal: 12, vertical: 4) : const EdgeInsets.symmetric(horizontal: 18, vertical: 10)),
            onPressed: close,
            child: const Text('Close', style: TextStyle(color: Colors.white, fontWeight: FontWeight.w700)),
          ),
        ]),
        if (sub != null)
          Padding(
              padding: const EdgeInsets.only(top: 2),
              child: Text(sub, maxLines: rightWidth > 0 ? 1 : 3, overflow: TextOverflow.ellipsis, style: TextStyle(color: Ink2.soft, fontSize: rightWidth > 0 ? 12 : 14))),
        SizedBox(height: rightWidth > 0 ? 8 : 12),
        Expanded(child: child),
      ]),
    ),
  );
  // a tap on nothing in it (not a choice) closes it (the owner, 2026-12-07: Subtitles stayed open)
  if (!right) return Positioned.fill(child: GestureDetector(behavior: HitTestBehavior.opaque, onTap: close, child: body));
  final side = ClipRRect(borderRadius: const BorderRadius.horizontal(left: Radius.circular(24)), child: body);
  return Positioned.fill(
    child: Row(children: [
      Expanded(flex: 9, child: GestureDetector(onTap: close, child: Container(color: Colors.black45))),
      if (rightWidth > 0) SizedBox(width: rightWidth, child: side) else Expanded(flex: 11, child: side),
    ]),
  );
}

Widget _choice(String text,
        {String? sub, String? tag, bool on = false, bool last = false, bool? answered, int? count, Widget? trailing, required VoidCallback tap}) =>
    Padding(
      padding: const EdgeInsets.only(bottom: 6),
      child: Material(
        color: on ? _blue : (last ? const Color(0x26FF6A3D) : Colors.white.withValues(alpha: 0.04)),
        borderRadius: BorderRadius.circular(12),
        shape: last && !on
            ? RoundedRectangleBorder(borderRadius: BorderRadius.circular(12), side: const BorderSide(color: Color(0xFFFF6A3D), width: 1.5))
            : null,
        child: InkWell(
          borderRadius: BorderRadius.circular(12),
          onTap: tap,
          child: Padding(
            // smaller (the owner, 2026-12-07: Sources took too much of the phone)
            padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
            child: Row(children: [
              // green: it answered when Play asked; red: it didn't (the owner, 2026-12-14)
              if (answered != null)
                Container(
                  width: 8,
                  height: 8,
                  margin: const EdgeInsets.only(right: 10),
                  decoration: BoxDecoration(shape: BoxShape.circle, color: answered ? const Color(0xFF34D399) : const Color(0xFFFF5A5F)),
                ),
              Expanded(
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  if (tag != null && tag.isNotEmpty)
                    Container(
                      margin: const EdgeInsets.only(bottom: 4),
                      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 2),
                      decoration: BoxDecoration(color: Colors.white.withValues(alpha: on ? 0.2 : 0.08), borderRadius: BorderRadius.circular(20)),
                      child: Text(tag, style: const TextStyle(fontSize: 10.5, fontWeight: FontWeight.w700)),
                    ),
                  Row(children: [
                    Flexible(
                        child: Text(text,
                            maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 14, fontWeight: FontWeight.w700))),
                    if (last) const LastPlayedTag(),
                  ]),
                  if (sub != null && sub.isNotEmpty)
                    Text(sub, maxLines: 2, overflow: TextOverflow.ellipsis, style: TextStyle(color: on ? Colors.white70 : Ink2.soft, fontSize: 11.5)),
                ]),
              ),
              if (count != null)
                Container(
                  padding: const EdgeInsets.symmetric(horizontal: 9, vertical: 3),
                  decoration: BoxDecoration(color: on ? Colors.white24 : _blue, borderRadius: BorderRadius.circular(20)),
                  child: Text('$count', style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 13)),
                ),
              if (on && count == null) const Icon(Icons.check_rounded),
              if (trailing != null) trailing,
            ]),
          ),
        ),
      ),
    );

Widget _head(String s) =>
    Padding(padding: const EdgeInsets.only(bottom: 10), child: Text(s, style: const TextStyle(color: Ink2.soft, fontWeight: FontWeight.w700)));

/// A smaller choice, for the Subtitles panel.
Widget _small(String text, {String? sub, String? tag, bool on = false, int? count, required VoidCallback tap}) => Padding(
      padding: const EdgeInsets.only(bottom: 6),
      child: Material(
        color: on ? _blue : Colors.white.withValues(alpha: 0.04),
        borderRadius: BorderRadius.circular(12),
        child: InkWell(
          borderRadius: BorderRadius.circular(12),
          onTap: tap,
          child: Padding(
            padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
            child: Row(children: [
              Expanded(
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  if (tag != null && tag.isNotEmpty)
                    Text(tag, style: TextStyle(fontSize: 11, fontWeight: FontWeight.w700, color: on ? Colors.white70 : Ink2.soft)),
                  Text(text, maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 14, fontWeight: FontWeight.w600)),
                  if (sub != null && sub.isNotEmpty)
                    Text(sub, maxLines: 2, overflow: TextOverflow.ellipsis, style: TextStyle(color: on ? Colors.white70 : Ink2.soft, fontSize: 12)),
                ]),
              ),
              if (count != null)
                Container(
                  padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 2),
                  decoration: BoxDecoration(color: on ? Colors.white24 : _blue, borderRadius: BorderRadius.circular(20)),
                  child: Text('$count', style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 12)),
                ),
              if (on && count == null) const Icon(Icons.check_rounded, size: 18),
            ]),
          ),
        ),
      ),
    );

/// Subtitles: the languages, that language's subtitles, and how they show (delay, size).
class SubtitlesPanel extends StatefulWidget {
  final List<SubPick> picks;
  final String currentId;
  final double delay;
  final int size;
  final bool searching;
  final void Function(SubPick? p) choose;

  /// Delay, set at the top of the screen with the film playing.
  final VoidCallback delayOverFilm;
  final void Function(int s) setSize;
  final VoidCallback close;
  const SubtitlesPanel(
      {super.key,
      required this.picks,
      required this.currentId,
      required this.delay,
      required this.size,
      required this.searching,
      required this.choose,
      required this.delayOverFilm,
      required this.setSize,
      required this.close});
  @override
  State<SubtitlesPanel> createState() => _SubtitlesPanelState();
}

class _SubtitlesPanelState extends State<SubtitlesPanel> {
  String? lang;

  @override
  void initState() {
    super.initState();
    final now = widget.picks.where((p) => p.track.id == widget.currentId).firstOrNull;
    lang = now?.lang;
  }

  @override
  Widget build(BuildContext context) {
    final byLang = <String, List<SubPick>>{};
    for (final p in widget.picks) {
      (byLang[p.lang] ??= []).add(p);
    }
    final langs = byLang.keys.toList()..sort();
    final shown = lang == null ? const <SubPick>[] : byLang[lang] ?? const <SubPick>[];
    return panelFrame(
      title: 'Subtitles',
      close: widget.close,
      child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
        SizedBox(
          width: 190,
          child: ListView(children: [
            _head('Languages'),
            _small('None', on: widget.currentId == 'no' || widget.currentId.isEmpty, tap: () {
              widget.choose(null);
              setState(() => lang = null);
            }),
            for (final l in langs) _small(l, count: byLang[l]!.length, on: l == lang, tap: () => setState(() => lang = l)),
            if (widget.searching) const Padding(padding: EdgeInsets.all(8), child: Text('Asking your add-ons…', style: TextStyle(color: Ink2.faint))),
          ]),
        ),
        const SizedBox(width: 18),
        Expanded(
          child: ListView(children: [
            _head('Subtitles'),
            if (lang == null) const Text('Choose a language.', style: TextStyle(color: Ink2.faint)),
            for (final p in shown) _small(p.label, tag: p.from, on: p.track.id == widget.currentId, tap: () => widget.choose(p)),
          ]),
        ),
        const SizedBox(width: 18),
        SizedBox(
          width: 190,
          child: ListView(children: [
            _head('Style'),
            _small('Subtitle delay',
                sub: '${widget.delay >= 0 ? '+' : ''}${widget.delay.toStringAsFixed(2)}s · set it over the film', tap: widget.delayOverFilm),
            const SizedBox(height: 10),
            const Text('Size', style: TextStyle(fontWeight: FontWeight.w700, fontSize: 13)),
            const SizedBox(height: 8),
            Wrap(spacing: 6, children: [
              for (final e in const ['Small', 'Medium', 'Large'].asMap().entries)
                ChoiceChip(
                    label: Text(e.value, style: const TextStyle(fontSize: 12)),
                    visualDensity: VisualDensity.compact,
                    selected: widget.size == e.key,
                    onSelected: (_) => widget.setSize(e.key)),
            ]),
          ]),
        ),
      ]),
    );
  }
}

/// The film's sound tracks: each with its language.
Widget audioPanel(List<AudioTrack> tracks, String currentId, void Function(AudioTrack) choose, VoidCallback close) => popFrame(
      title: 'Audio',
      close: close,
      at: Alignment.bottomLeft,
      child: ListView(shrinkWrap: true, padding: const EdgeInsets.only(right: 8), children: [
        if (tracks.isEmpty) const Text('This film has one sound track.', style: TextStyle(color: Ink2.faint)),
        for (var k = 0; k < tracks.length; k++)
          _small((tracks[k].title ?? '').isNotEmpty ? tracks[k].title! : '${langName(tracks[k].language)} · track ${k + 1}',
              sub: langName(tracks[k].language), on: tracks[k].id == currentId, tap: () => choose(tracks[k])),
      ]),
    );

/// Every source, by add-on: the one playing marked; another plays from the same place.
/// The orange tag on the source played last (the owner, 2026-12-06).
class LastPlayedTag extends StatelessWidget {
  const LastPlayedTag({super.key});
  @override
  Widget build(BuildContext context) => Container(
        margin: const EdgeInsets.only(left: 8),
        padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 2),
        decoration: BoxDecoration(color: const Color(0xFFFF6A3D), borderRadius: BorderRadius.circular(6)),
        child: const Text('LAST PLAYED', style: TextStyle(fontSize: 10.5, fontWeight: FontWeight.w800, letterSpacing: 0.4)),
      );
}

class SourcesPanel extends StatefulWidget {
  final List<Source> sources;
  final int at;

  /// The one played last, or -1.
  final int last;
  final String sub;
  final void Function(int) choose;
  final VoidCallback close;

  /// Something live: each source can go into Multi.
  final bool multi;
  const SourcesPanel(
      {super.key,
      required this.sources,
      required this.at,
      this.last = -1,
      required this.sub,
      required this.choose,
      required this.close,
      this.multi = false});
  @override
  State<SourcesPanel> createState() => _SourcesPanelState();
}

class _SourcesPanelState extends State<SourcesPanel> {
  String addon = '';
  @override
  Widget build(BuildContext context) {
    final addons = <String>[];
    for (final s in widget.sources) {
      if (!addons.contains(s.addon)) addons.add(s.addon);
    }
    final all = [
      for (var k = 0; k < widget.sources.length; k++)
        if (addon.isEmpty || widget.sources[k].addon == addon) k
    ];
    // the locked ones (🔒, premium not paid for) at the bottom (the owner, 2026-12-21)
    final idx = [...all.where((k) => !widget.sources[k].unplayable), ...all.where((k) => widget.sources[k].unplayable)];
    return panelFrame(
      title: 'Sources',
      sub: widget.sub,
      right: true,
      // a phone: narrower (the owner, 2026-12-07)
      rightWidth: MediaQuery.sizeOf(context).shortestSide < 600 ? 300 : 400,
      close: widget.close,
      child: Column(children: [
        SizedBox(
          height: 30,
          child: ListView(scrollDirection: Axis.horizontal, children: [
            for (final a in ['', ...addons])
              Padding(
                padding: const EdgeInsets.only(right: 6),
                child: ChoiceChip(
                  label: Text(a.isEmpty ? 'All' : a, style: const TextStyle(fontSize: 11.5, fontWeight: FontWeight.w700)),
                  selected: addon == a,
                  showCheckmark: false,
                  visualDensity: VisualDensity.compact,
                  materialTapTargetSize: MaterialTapTargetSize.shrinkWrap,
                  padding: const EdgeInsets.symmetric(horizontal: 4),
                  onSelected: (_) => setState(() => addon = a),
                ),
              ),
          ]),
        ),
        const SizedBox(height: 8),
        Expanded(
          child: ListView(padding: const EdgeInsets.only(bottom: 24), children: [
            for (final k in idx)
              _choice(
                widget.sources[k].name.replaceAll('\n', ' ').trim().isEmpty ? widget.sources[k].addon : widget.sources[k].name.replaceAll('\n', ' '),
                tag: widget.sources[k].addon,
                sub: [
                  widget.sources[k].title.replaceAll('\n', ' '),
                  [widget.sources[k].qualityLabel, widget.sources[k].size].where((x) => x.isNotEmpty).join(' · ')
                ].where((x) => x.isNotEmpty).join('\n'),
                on: k == widget.at,
                last: k == widget.last,
                answered: SourceRace.checked[widget.sources[k]],
                trailing: widget.multi && !widget.sources[k].unplayable ? MultiAddButton(widget.sources[k], widget.sub, alts: widget.sources) : null,
                tap: () => widget.choose(k),
              ),
          ]),
        ),
      ]),
    );
  }
}

String _date(String iso) {
  final d = DateTime.tryParse(iso);
  if (d == null) return '';
  const m = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'];
  return '${m[d.month - 1]} ${d.day}, ${d.year}';
}

/// The series' episodes by season, the one playing marked; another starts at once.
class EpisodesPanel extends StatefulWidget {
  final Meta meta;
  final String videoId;
  final void Function(Episode) choose;
  final VoidCallback close;
  const EpisodesPanel({super.key, required this.meta, required this.videoId, required this.choose, required this.close});
  @override
  State<EpisodesPanel> createState() => _EpisodesPanelState();
}

class _EpisodesPanelState extends State<EpisodesPanel> {
  int season = 1;
  final sc = ScrollController();

  @override
  void initState() {
    super.initState();
    final now = widget.meta.episodes.where((e) => e.id == widget.videoId).firstOrNull;
    season = now?.season ?? (widget.meta.seasons.isEmpty ? 1 : widget.meta.seasons.first);
  }

  @override
  Widget build(BuildContext context) {
    final eps = widget.meta.episodes.where((e) => e.season == season).toList()..sort((a, b) => a.episode - b.episode);
    return panelFrame(
      // as Lumen on a PC: the season as the title, short chips, the one playing filled orange (owner, 2026-12-02)
      title: season == 0 ? 'Specials' : 'Season $season',
      right: true,
      close: widget.close,
      child: Column(children: [
        SizedBox(
          height: 44,
          child: ListView(scrollDirection: Axis.horizontal, children: [
            for (final s in widget.meta.seasons)
              Padding(
                padding: const EdgeInsets.only(right: 8),
                child: ChoiceChip(
                    label: Text(s == 0 ? 'Specials' : 'S$s'),
                    selected: season == s,
                    selectedColor: _blue,
                    checkmarkColor: Colors.white,
                    onSelected: (_) => setState(() => season = s)),
              ),
          ]),
        ),
        const SizedBox(height: 10),
        Expanded(
          child: ListView.builder(
            controller: sc,
            padding: const EdgeInsets.only(bottom: 24),
            itemCount: eps.length,
            itemBuilder: (context, k) {
              final e = eps[k];
              final on = e.id == widget.videoId;
              return Padding(
                padding: const EdgeInsets.only(bottom: 10),
                child: Material(
                  color: on ? _blue : Colors.white.withValues(alpha: 0.04),
                  shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(18)),
                  child: InkWell(
                    borderRadius: BorderRadius.circular(18),
                    onTap: on ? widget.close : () => widget.choose(e),
                    child: Padding(
                      padding: const EdgeInsets.all(10),
                      child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
                        ClipRRect(
                          borderRadius: BorderRadius.circular(12),
                          child: SizedBox(
                            width: 150,
                            height: 84,
                            child: Stack(fit: StackFit.expand, children: [
                              if (e.thumbnail.isNotEmpty)
                                netImage(e.thumbnail, fit: BoxFit.cover, errorBuilder: (_, __, ___) => Container(color: Ink2.card))
                              else
                                Container(color: Ink2.card),
                              Positioned(
                                left: 6,
                                bottom: 6,
                                child: Container(
                                  padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 2),
                                  decoration: BoxDecoration(color: Colors.black87, borderRadius: BorderRadius.circular(8)),
                                  child: Text('S${e.season} E${e.episode}', style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w800)),
                                ),
                              ),
                              // watched: ✓; begun: a blue line as far as it went (as on the TV)
                              if (Seen.i.watched(widget.meta.id, e, widget.meta.episodes))
                                Positioned(
                                    top: 6,
                                    right: 6,
                                    child: CircleAvatar(
                                        radius: 10,
                                        backgroundColor: on ? Colors.black87 : _blue,
                                        child: Icon(Icons.check_rounded, size: 14, color: Colors.white))),
                              if (Seen.i.of(e.id) != null)
                                Positioned(
                                  left: 0,
                                  right: 0,
                                  bottom: 0,
                                  child: LinearProgressIndicator(
                                      value: Seen.i.of(e.id)!.clamp(0.04, 1.0).toDouble(),
                                      minHeight: 3,
                                      color: _blue,
                                      backgroundColor: Colors.black45),
                                ),
                            ]),
                          ),
                        ),
                        const SizedBox(width: 12),
                        Expanded(
                          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                            Text(e.title.isEmpty ? 'Episode ${e.episode}' : '${e.episode}. ${e.title}',
                                maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 15)),
                            if (on) const Text('Playing', style: TextStyle(fontWeight: FontWeight.w700, fontSize: 12)),
                            if (!on && _date(e.released).isNotEmpty) Text(_date(e.released), style: const TextStyle(color: Ink2.faint, fontSize: 12)),
                            const SizedBox(height: 4),
                            Text(e.overview,
                                maxLines: 2, overflow: TextOverflow.ellipsis, style: TextStyle(color: on ? Colors.white : Ink2.soft, fontSize: 12)),
                          ]),
                        ),
                      ]),
                    ),
                  ),
                ),
              );
            },
          ),
        ),
      ]),
    );
  }
}

/// Speed: a few steps.
Widget speedPanel(double rate, void Function(double) choose, VoidCallback close) => popFrame(
      title: 'Speed',
      close: close,
      at: Alignment.bottomLeft,
      width: 460,
      child: SingleChildScrollView(
        scrollDirection: Axis.horizontal,
        child: Row(children: [
          for (final r in const [0.5, 0.75, 1.0, 1.25, 1.5, 2.0])
            Padding(
              padding: const EdgeInsets.only(right: 6, bottom: 4),
              child: ChoiceChip(
                  visualDensity: VisualDensity.compact,
                  label: Text(r == 1.0 ? 'Normal' : '${r}x'),
                  selected: (rate - r).abs() < 0.01,
                  onSelected: (_) => choose(r)),
            ),
        ]),
      ),
    );
