import 'package:flutter/material.dart';
import 'ui.dart';

import 'live_edit.dart' show folderLabel;
import 'live_more.dart';
import 'livetv.dart';
import 'net_image.dart';

// Live TV's new look (the owner, 2026-12-07, from his picture): the countries as tiles with their flags and
// counts, the topics as pills, and the channels as cards: the logo large, LIVE, the quality, a star, the name,
// what's on now and a line that fills as it goes.

const _orange = Color(0xFFFF6A2C);
const _cardBg = Color(0xFF16171E);

/// A country tile: its flag (or a sign), its name, how many channels; orange with a tick when picked.
class CountryTile extends StatelessWidget {
  final Widget mark;
  final String name;
  final int? count;
  final bool on;
  final VoidCallback tap;
  const CountryTile({required this.mark, required this.name, this.count, required this.on, required this.tap, super.key});

  @override
  Widget build(BuildContext context) => GestureDetector(
        onTap: tap,
        child: Container(
          width: 74,
          margin: const EdgeInsets.only(right: 6),
          padding: const EdgeInsets.fromLTRB(4, 7, 4, 6),
          decoration: BoxDecoration(
            color: on ? _orange : Colors.transparent,
            borderRadius: BorderRadius.circular(12),
            boxShadow: on ? [BoxShadow(color: _orange.withValues(alpha: 0.35), blurRadius: 10)] : null,
          ),
          child: Stack(clipBehavior: Clip.none, children: [
            Column(mainAxisSize: MainAxisSize.min, children: [
              SizedBox(height: 22, child: Center(child: mark)),
              const SizedBox(height: 5),
              Text(name, maxLines: 2, textAlign: TextAlign.center, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 11, height: 1.15, fontWeight: FontWeight.w600)),
              if (count != null) Text('(${_thousands(count!)})', style: TextStyle(fontSize: 10, color: on ? Colors.white70 : Colors.white54)),
            ]),
            if (on)
              Positioned(
                right: 0,
                top: -2,
                child: Container(
                  width: 14,
                  height: 14,
                  decoration: const BoxDecoration(color: Colors.white, shape: BoxShape.circle),
                  child: const Icon(Icons.check_rounded, size: 11, color: _orange),
                ),
              ),
          ]),
        ),
      );
}

String _thousands(int n) {
  final s = '$n';
  final out = StringBuffer();
  for (var i = 0; i < s.length; i++) {
    if (i > 0 && (s.length - i) % 3 == 0) out.write(',');
    out.write(s[i]);
  }
  return out.toString();
}

String thousands(int n) => _thousands(n);

/// A topic's pill, its small picture before it.
Widget topicPill(String text, String emoji, bool on, VoidCallback tap) => Padding(
      padding: const EdgeInsets.only(right: 6),
      child: GestureDetector(
        onTap: tap,
        child: Container(
          padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 6),
          decoration: BoxDecoration(
            color: on ? _orange : Colors.transparent,
            borderRadius: BorderRadius.circular(18),
            border: Border.all(color: on ? _orange : Colors.white24),
          ),
          child: Text(emoji.isEmpty ? text : '$emoji  $text', style: const TextStyle(fontSize: 12.5, fontWeight: FontWeight.w600)),
        ),
      ),
    );

const topicEmoji = {
  'Sports': '⚽',
  'Movies & Series': '🎬',
  'News': '📰',
  'General': '📺',
  'Kids': '🧸',
  'Documentary & Science': '🔭',
  'Music': '🎵',
  'Radio': '📻',
  'Lifestyle': '🛍️',
  'Religion': '⛪',
  '★ Favorites': '',
};

/// Each genre's line icon, in the app's colour on its card.
const genreIcons = <String, IconData>{
  'General': Icons.tv_rounded,
  'Sports': Icons.emoji_events_outlined,
  'Movies & Series': Icons.movie_creation_outlined,
  'Kids': Icons.child_care_rounded,
  'Documentary & Science': Icons.public_rounded,
  'News': Icons.newspaper_rounded,
  'Music': Icons.music_note_rounded,
  'Radio': Icons.sensors_rounded,
  'Lifestyle': Icons.shopping_bag_outlined,
  'Religion': Icons.church_outlined,
};

/// Live TV's genres as cards two across, each with its icon and how many channels (the owner's picture, 2026-12-23);
/// the one chosen outlined in the app's colour, tapped again to see every channel. Hide folds them away.
class GenreGrid extends StatefulWidget {
  final List<(String, int)> genres;
  final String chosen;
  final void Function(String) pick;
  final int all;
  const GenreGrid(this.genres, this.chosen, this.pick, {super.key, required this.all});
  @override
  State<GenreGrid> createState() => _GenreGridState();
}

class _GenreGridState extends State<GenreGrid> {
  static bool hidden = false;

  static String _n(int n) {
    final s = '$n', b = StringBuffer();
    for (var i = 0; i < s.length; i++) {
      if (i > 0 && (s.length - i) % 3 == 0) b.write(',');
      b.write(s[i]);
    }
    return b.toString();
  }

  @override
  Widget build(BuildContext context) {
    final accent = Ink2.accent;
    final l = widget.genres.where((g) => g.$2 > 0).toList();
    return Padding(
      padding: const EdgeInsets.fromLTRB(14, 10, 14, 4),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Row(children: [
          const Expanded(child: Text('GENRES', style: TextStyle(color: Colors.white54, fontSize: 12.5, fontWeight: FontWeight.w800, letterSpacing: 2))),
          GestureDetector(
            onTap: () => setState(() => hidden = !hidden),
            child: Row(children: [
              Text(hidden ? 'Show' : 'Hide', style: const TextStyle(color: Colors.white54, fontWeight: FontWeight.w600)),
              Icon(hidden ? Icons.expand_more_rounded : Icons.expand_less_rounded, color: Colors.white54),
            ]),
          ),
        ]),
        if (!hidden) ...[
          const SizedBox(height: 10),
          LayoutBuilder(builder: (context, box) {
            final w = (box.maxWidth - 10) / 2;
            return Wrap(spacing: 10, runSpacing: 10, children: [
              for (final (t, n) in l)
                SizedBox(
                  width: w,
                  child: Material(
                    color: const Color(0xFF1C1C1F),
                    shape: RoundedRectangleBorder(
                      borderRadius: BorderRadius.circular(20),
                      side: BorderSide(color: t == widget.chosen ? accent : Colors.white10, width: t == widget.chosen ? 2 : 1),
                    ),
                    child: InkWell(
                      borderRadius: BorderRadius.circular(20),
                      onTap: () => widget.pick(t),
                      child: Padding(
                        padding: const EdgeInsets.all(12),
                        child: Row(children: [
                          Container(
                            width: 42,
                            height: 42,
                            decoration: BoxDecoration(color: accent.withValues(alpha: 0.14), borderRadius: BorderRadius.circular(13)),
                            child: Icon(genreIcons[t] ?? Icons.grid_view_rounded, color: accent, size: 22),
                          ),
                          const SizedBox(width: 12),
                          Expanded(
                            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                              Text(t == 'Documentary & Science' ? 'Documentary' : t, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 15.5, fontWeight: FontWeight.w800)),
                              Text('${_n(n)} channels', maxLines: 1, style: const TextStyle(color: Colors.white54, fontSize: 12.5)),
                            ]),
                          ),
                        ]),
                      ),
                    ),
                  ),
                ),
            ]);
          }),
          if (widget.chosen != 'All topics')
            Padding(
              padding: const EdgeInsets.only(top: 10),
              child: GestureDetector(
                onTap: () => widget.pick(widget.chosen),
                child: Text('See all ${_n(widget.all)} channels', style: TextStyle(color: accent, fontWeight: FontWeight.w700)),
              ),
            ),
        ],
      ]),
    );
  }
}

/// A channel as a card: the logo large over a dark field, LIVE, its quality, a star; under it the logo small,
/// its name, what's on now, its country, and how far the programme is.
class ChannelCard extends StatelessWidget {
  final Channel c;
  final List<Channel> copies;
  final VoidCallback tap, hold;
  const ChannelCard(this.c, this.copies, {required this.tap, required this.hold, super.key});

  Widget _logo(double pad) => c.logo.isEmpty
      ? const Icon(Icons.tv_rounded, color: Colors.white38)
      : Padding(padding: EdgeInsets.all(pad), child: netImage(c.logo, fit: BoxFit.contain, errorBuilder: (_, __, ___) => const Icon(Icons.tv_rounded, color: Colors.white38)));

  @override
  Widget build(BuildContext context) {
    final best = bestQuality(copies);
    final code = countryOf(c.group);
    final flag = flagUrl(code);
    return GestureDetector(
      onTap: tap,
      onLongPress: hold,
      child: Container(
        decoration: BoxDecoration(color: _cardBg, borderRadius: BorderRadius.circular(14), border: Border.all(color: Colors.white.withValues(alpha: 0.08))),
        clipBehavior: Clip.antiAlias,
        child: ListenableBuilder(
          listenable: Listenable.merge([Epg.i, Guides.i, ChannelPrefs.i]),
          builder: (context, _) {
            final s = Epg.i.now(c);
            final n = DateTime.now().millisecondsSinceEpoch;
            final fav = ChannelPrefs.i.fav(c);
            return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              // the top: the logo large on a dark field
              AspectRatio(
                aspectRatio: 16 / 7.2,
                child: Stack(children: [
                  Positioned.fill(
                    child: Container(
                      decoration: const BoxDecoration(gradient: LinearGradient(begin: Alignment.topLeft, end: Alignment.bottomRight, colors: [Color(0xFF2A2440), Color(0xFF15161E)])),
                      padding: const EdgeInsets.fromLTRB(40, 18, 40, 10),
                      child: _logo(0),
                    ),
                  ),
                  Positioned(
                    left: 6,
                    top: 6,
                    child: Container(
                      padding: const EdgeInsets.symmetric(horizontal: 5, vertical: 1.5),
                      decoration: BoxDecoration(color: const Color(0xFFE5304A), borderRadius: BorderRadius.circular(5)),
                      child: const Text('● LIVE', style: TextStyle(fontSize: 8.5, fontWeight: FontWeight.w800)),
                    ),
                  ),
                  Positioned(
                    right: 4,
                    top: 2,
                    child: Row(children: [
                      if (best.isNotEmpty)
                        Container(
                          padding: const EdgeInsets.symmetric(horizontal: 4, vertical: 1.5),
                          decoration: BoxDecoration(color: _orange, borderRadius: BorderRadius.circular(4)),
                          child: Text(best, style: const TextStyle(fontSize: 8.5, fontWeight: FontWeight.w800)),
                        ),
                      GestureDetector(
                        onTap: () => ChannelPrefs.i.setFav(c, !fav),
                        child: Padding(
                          padding: const EdgeInsets.all(4),
                          child: Icon(fav ? Icons.star_rounded : Icons.star_border_rounded, size: 18, color: fav ? _orange : Colors.white),
                        ),
                      ),
                    ]),
                  ),
                ]),
              ),
              Padding(
                padding: const EdgeInsets.fromLTRB(8, 6, 8, 8),
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Row(children: [
                    Container(
                      width: 22,
                      height: 22,
                      decoration: BoxDecoration(color: Colors.white, borderRadius: BorderRadius.circular(5)),
                      child: _logo(2),
                    ),
                    const SizedBox(width: 6),
                    Expanded(child: Text(copies.length > 1 ? c.base : c.name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700))),
                  ]),
                  const SizedBox(height: 4),
                  Text(s?.title ?? folderLabel(c.group), maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w600)),
                  const SizedBox(height: 1),
                  Row(children: [
                    Expanded(
                      child: Text(s == null ? topicOf(c) : 'until ${hm(s.end)}', maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 10.5, color: Colors.white54)),
                    ),
                    if (flag.isNotEmpty) ...[
                      ClipRRect(borderRadius: BorderRadius.circular(2), child: netImage(flag, width: 13, height: 9, fit: BoxFit.cover, errorBuilder: (_, __, ___) => const SizedBox())),
                      const SizedBox(width: 4),
                    ],
                    Flexible(child: Text(countryName(code), maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 10.5, color: Colors.white54))),
                  ]),
                  const SizedBox(height: 6),
                  ClipRRect(
                    borderRadius: BorderRadius.circular(2),
                    child: LinearProgressIndicator(
                      value: s == null ? 0 : ((n - s.start) / (s.end - s.start)).clamp(0.0, 1.0),
                      minHeight: 2.5,
                      color: Colors.white70,
                      backgroundColor: Colors.white12,
                    ),
                  ),
                ]),
              ),
            ]);
          },
        ),
      ),
    );
  }
}

/// A country as a card: its flag round, its name, how many channels; edged orange when picked.
class CountryCard extends StatelessWidget {
  final String flag;
  final Widget? mark;
  final String name;
  final int count;
  final bool on;
  final VoidCallback tap;
  const CountryCard({this.flag = '', this.mark, required this.name, required this.count, required this.on, required this.tap, super.key});

  @override
  Widget build(BuildContext context) => GestureDetector(
        onTap: tap,
        child: Container(
          width: 86,
          margin: const EdgeInsets.only(right: 7),
          padding: const EdgeInsets.fromLTRB(4, 9, 4, 8),
          decoration: BoxDecoration(
            color: on ? const Color(0xFF2A1A14) : _cardBg,
            borderRadius: BorderRadius.circular(12),
            border: Border.all(color: on ? _orange : Colors.white12, width: on ? 1.5 : 1),
            boxShadow: on ? [BoxShadow(color: _orange.withValues(alpha: 0.3), blurRadius: 10)] : null,
          ),
          child: Column(mainAxisSize: MainAxisSize.min, children: [
            ClipOval(
              child: SizedBox(
                width: 30,
                height: 30,
                child: flag.isNotEmpty
                    ? netImage(flag, fit: BoxFit.cover, errorBuilder: (_, __, ___) => const Icon(Icons.public_rounded, size: 26, color: Colors.white54))
                    : Center(child: mark ?? const Icon(Icons.public_rounded, size: 26, color: Color(0xFF7CC4FF))),
              ),
            ),
            const SizedBox(height: 6),
            Text(name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w700)),
            Text('${_thousands(count)} channels', maxLines: 1, style: const TextStyle(fontSize: 9.5, color: Colors.white54)),
          ]),
        ),
      );
}

/// The three tabs at the top: Countries, Categories, Favorites.
class LiveTabs extends StatelessWidget {
  final int at;
  final ValueChanged<int> pick;
  const LiveTabs(this.at, this.pick, {super.key});
  @override
  Widget build(BuildContext context) => Container(
        padding: const EdgeInsets.all(3),
        decoration: BoxDecoration(color: Colors.white.withValues(alpha: 0.04), borderRadius: BorderRadius.circular(12), border: Border.all(color: Colors.white12)),
        child: Row(children: [
          for (final (k, e, t) in const [(0, '🌍', 'Countries'), (1, '⚽', 'Categories'), (2, '⭐', 'Favorites')])
            Expanded(
              child: GestureDetector(
                onTap: () => pick(k),
                child: Container(
                  padding: const EdgeInsets.symmetric(vertical: 7),
                  decoration: BoxDecoration(
                    color: at == k ? const Color(0xFF3A2218) : Colors.transparent,
                    borderRadius: BorderRadius.circular(9),
                    border: at == k ? Border.all(color: _orange.withValues(alpha: 0.5)) : null,
                  ),
                  alignment: Alignment.center,
                  child: Text('$e  $t', style: TextStyle(fontSize: 13, fontWeight: FontWeight.w600, color: at == k ? Colors.white : Colors.white60)),
                ),
              ),
            ),
        ]),
      );
}

/// A channel as a line: its logo, its name with LIVE, what's on now, a line that fills with how far, its
/// quality, a star.
class ChannelLine extends StatelessWidget {
  final Channel c;
  final List<Channel> copies;
  final VoidCallback tap, hold;
  const ChannelLine(this.c, this.copies, {required this.tap, required this.hold, super.key});

  @override
  Widget build(BuildContext context) {
    final best = bestQuality(copies);
    return Padding(
      padding: const EdgeInsets.fromLTRB(14, 0, 14, 8),
      child: GestureDetector(
        onTap: tap,
        onLongPress: hold,
        child: Container(
          padding: const EdgeInsets.fromLTRB(8, 8, 6, 8),
          decoration: BoxDecoration(color: _cardBg, borderRadius: BorderRadius.circular(12), border: Border.all(color: Colors.white.withValues(alpha: 0.08))),
          child: ListenableBuilder(
            listenable: Listenable.merge([Epg.i, Guides.i, ChannelPrefs.i]),
            builder: (context, _) {
              final s = Epg.i.now(c);
              final n = DateTime.now().millisecondsSinceEpoch;
              final fav = ChannelPrefs.i.fav(c);
              final pct = s == null ? null : ((n - s.start) / (s.end - s.start)).clamp(0.0, 1.0);
              return Row(children: [
                Container(
                  width: 42,
                  height: 42,
                  decoration: BoxDecoration(color: const Color(0xFF22232B), borderRadius: BorderRadius.circular(9), border: Border.all(color: Colors.white12)),
                  padding: const EdgeInsets.all(4),
                  child: c.logo.isEmpty
                      ? const Icon(Icons.tv_rounded, color: Colors.white38, size: 20)
                      : netImage(c.logo, fit: BoxFit.contain, errorBuilder: (_, __, ___) => const Icon(Icons.tv_rounded, color: Colors.white38, size: 20)),
                ),
                const SizedBox(width: 10),
                Expanded(
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    Row(children: [
                      Flexible(child: Text(copies.length > 1 ? c.base : c.name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 14, fontWeight: FontWeight.w700))),
                      if (s != null) ...[
                        const SizedBox(width: 6),
                        Container(
                          padding: const EdgeInsets.symmetric(horizontal: 4, vertical: 1),
                          decoration: BoxDecoration(color: _orange.withValues(alpha: 0.15), borderRadius: BorderRadius.circular(4)),
                          child: const Text('● LIVE', style: TextStyle(fontSize: 8.5, fontWeight: FontWeight.w700, color: _orange)),
                        ),
                      ],
                    ]),
                    const SizedBox(height: 2),
                    Text(s?.title ?? folderLabel(c.group), maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 12, color: Colors.white60)),
                    if (pct != null) ...[
                      const SizedBox(height: 5),
                      Row(children: [
                        Expanded(
                          child: ClipRRect(
                            borderRadius: BorderRadius.circular(2),
                            child: LinearProgressIndicator(value: pct, minHeight: 2.5, color: _orange, backgroundColor: Colors.white12),
                          ),
                        ),
                        const SizedBox(width: 8),
                        Text('${(pct * 100).round()}%', style: const TextStyle(fontSize: 9.5, color: Colors.white54)),
                      ]),
                    ],
                  ]),
                ),
                const SizedBox(width: 8),
                if (best.isNotEmpty)
                  Container(
                    padding: const EdgeInsets.symmetric(horizontal: 5, vertical: 2),
                    decoration: BoxDecoration(color: _orange, borderRadius: BorderRadius.circular(5)),
                    child: Text(best, style: const TextStyle(fontSize: 9.5, fontWeight: FontWeight.w800)),
                  ),
                IconButton(
                  visualDensity: VisualDensity.compact,
                  onPressed: () => ChannelPrefs.i.setFav(c, !fav),
                  icon: Icon(fav ? Icons.star_rounded : Icons.star_border_rounded, size: 22, color: fav ? const Color(0xFFFFB020) : Colors.white38),
                ),
              ]);
            },
          ),
        ),
      ),
    );
  }
}

/// The best of a channel's copies: 4K, FHD, HD, or whatever its name says.
String bestQuality(List<Channel> copies) {
  final quals = [for (final x in copies) if (x.qual.isNotEmpty) x.qual];
  for (final q in ['4K', 'UHD', 'FHD', 'HD']) {
    if (quals.contains(q)) return q;
  }
  return quals.isEmpty ? '' : quals.first;
}

/// How good, for sorting by quality: 4K first.
int qualityRank(List<Channel> copies) => switch (bestQuality(copies)) { '4K' || 'UHD' => 0, 'FHD' => 1, 'HD' => 2, '' => 4, _ => 3 };

/// A country as a pill: its flag, its name and how many channels (the owner's first picture, 2026-12-13).
class CountryChip extends StatelessWidget {
  final String flag, name;
  final int count;
  final bool on;
  final VoidCallback tap;
  const CountryChip({this.flag = '', required this.name, required this.count, required this.on, required this.tap, super.key});
  @override
  Widget build(BuildContext context) => GestureDetector(
        onTap: tap,
        child: Container(
          margin: const EdgeInsets.only(right: 8),
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 7),
          decoration: BoxDecoration(
            color: on ? _orange : _cardBg,
            borderRadius: BorderRadius.circular(20),
            border: Border.all(color: on ? _orange : Colors.white12),
          ),
          child: Row(mainAxisSize: MainAxisSize.min, children: [
            if (on) ...[const Icon(Icons.check_rounded, size: 15), const SizedBox(width: 4)],
            if (flag.isNotEmpty) ...[
              ClipRRect(borderRadius: BorderRadius.circular(2), child: netImage(flag, width: 18, height: 12, fit: BoxFit.cover, errorBuilder: (_, __, ___) => const SizedBox())),
              const SizedBox(width: 6),
            ] else ...[
              const Icon(Icons.public_rounded, size: 15, color: Color(0xFF7CC4FF)),
              const SizedBox(width: 6),
            ],
            Text(name, style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w700)),
            Text(' (${_thousands(count)})', style: TextStyle(fontSize: 12, color: on ? Colors.white : Colors.white54)),
          ]),
        ),
      );
}

/// A country as a round flag with its name under, an orange ring when chosen (the owner's second picture).
class CountryCircle extends StatelessWidget {
  final String flag, name;
  final bool on;
  final VoidCallback tap;
  const CountryCircle({this.flag = '', required this.name, required this.on, required this.tap, super.key});
  @override
  Widget build(BuildContext context) => GestureDetector(
        onTap: tap,
        child: Container(
          width: 72,
          margin: const EdgeInsets.only(right: 6),
          child: Column(children: [
            Container(
              width: 58,
              height: 58,
              padding: const EdgeInsets.all(3),
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                border: Border.all(color: on ? _orange : Colors.white24, width: on ? 2.5 : 1.5),
                boxShadow: on ? [BoxShadow(color: _orange.withValues(alpha: 0.4), blurRadius: 12)] : null,
              ),
              child: ClipOval(
                child: Container(
                  color: _cardBg,
                  child: flag.isNotEmpty
                      ? netImage(flag, fit: BoxFit.cover, errorBuilder: (_, __, ___) => const Icon(Icons.public_rounded, color: Colors.white54))
                      : const Icon(Icons.public_rounded, size: 28, color: Colors.white70),
                ),
              ),
            ),
            const SizedBox(height: 6),
            Text(name, maxLines: 1, overflow: TextOverflow.ellipsis, style: TextStyle(fontSize: 12, fontWeight: on ? FontWeight.w800 : FontWeight.w500, color: on ? Colors.white : Colors.white70)),
          ]),
        ),
      );
}
