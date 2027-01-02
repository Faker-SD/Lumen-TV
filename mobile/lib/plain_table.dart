import 'package:flutter/material.dart' hide TableRow;

import 'match_info.dart' show TableRow;
import 'sports.dart';
import 'team_page.dart';
import 'ui.dart';

/// A competition's table as the Scores list's boxes (the owner, 2027-01-02, from his picture's sizes): a thin colour at
/// the left for the place's prize, small rows, and every number on a phone. Each side playing now has a dot: green
/// ahead, grey level, red behind.
class PlainTable extends StatelessWidget {
  final List<TableRow> rows;
  final String path, league;

  /// Short: played, difference, points. Else all of it.
  final bool short;

  /// In place of the numbers, such as the last games.
  final Widget Function(TableRow)? instead;
  final String insteadTitle;

  /// Told apart: the two of a game.
  final Set<String> marked;
  const PlainTable(this.rows, {required this.path, required this.league, this.short = false, this.instead, this.insteadTitle = '', this.marked = const {}, super.key});

  static Color? _now(String id) {
    if (id.isEmpty) return null;
    for (final g in Sports.i.today) {
      if (!g.live || (g.homeId != id && g.awayId != id)) continue;
      final h = int.tryParse(g.homeScore) ?? 0, a = int.tryParse(g.awayScore) ?? 0, own = g.homeId == id ? h - a : a - h;
      return own > 0 ? const Color(0xFF3F9163) : own < 0 ? const Color(0xFFC9443F) : const Color(0xFF7A7E83);
    }
    return null;
  }

  @override
  Widget build(BuildContext context) => ListenableBuilder(listenable: Sports.i, builder: (context, _) => LayoutBuilder(builder: _build));

  Widget _build(BuildContext context, BoxConstraints box) {
    final soccer = rows.any((r) => r.points.isNotEmpty && r.ties.isNotEmpty) || path.startsWith('soccer/');
    final points = rows.any((r) => r.points.isNotEmpty);
    // the columns as they fit: a narrow phone has them a little closer
    final k = (box.maxWidth / 424).clamp(0.78, 1.15), size = (15.5 * k).clamp(13.0, 16.0);
    final cols = <(String, double, String Function(TableRow))>[
      if (soccer) ...[
        ('PL', 31, (r) => r.played),
        if (!short) ...[('W', 29, (r) => r.wins), ('D', 24, (r) => r.ties), ('L', 24, (r) => r.losses), ('+/-', 48, (r) => r.goalsFor.isEmpty ? '' : '${r.goalsFor}-${r.goalsAgainst}')],
        ('GD', 40, (r) => r.diff),
        ('PTS', 36, (r) => r.points),
      ] else ...[
        if (!short && !points) ('GP', 34, (r) => r.played),
        ('W', 34, (r) => r.wins),
        ('L', 34, (r) => r.losses),
        if (points) ('PTS', 40, (r) => r.points) else ('PCT', 48, (r) => r.pct),
      ],
    ];
    Widget cell(String t, double w, TextStyle st) => SizedBox(width: w * k, child: FittedBox(fit: BoxFit.scaleDown, child: Text(t, maxLines: 1, style: st)));
    final head = TextStyle(fontSize: size - 1.5, fontWeight: FontWeight.w600);
    return Container(
      clipBehavior: Clip.antiAlias,
      decoration: BoxDecoration(color: const Color(0xFF1D1D1F), borderRadius: BorderRadius.circular(18)),
      child: Column(children: [
        SizedBox(
          height: 46,
          child: Row(children: [
            SizedBox(width: 44 * k),
            Expanded(child: Text('Team', style: head)),
            if (instead != null) Text(insteadTitle, style: head) else for (final c in cols) cell(c.$1, c.$2, head),
            const SizedBox(width: 10),
          ]),
        ),
        for (final r in rows) _row(context, r, k, size, cols, cell),
        const SizedBox(height: 4),
      ]),
    );
  }

  Widget _row(BuildContext context, TableRow r, double k, double size, List<(String, double, String Function(TableRow))> cols, Widget Function(String, double, TextStyle) cell) {
    final zone = r.zone.length == 6 ? int.tryParse(r.zone, radix: 16) : null, now = _now(r.id);
    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      // a team tapped: its own page, to follow or not
      onTap: r.id.isEmpty || path.isEmpty ? null : () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => TeamPage(id: r.id, name: r.team, logo: r.logo, path: path, league: league))),
      child: Container(
        height: 46,
        decoration: BoxDecoration(color: marked.contains(r.id) ? const Color(0x14FFFFFF) : null, border: const Border(top: BorderSide(color: Color(0x0FFFFFFF)))),
        child: Row(children: [
          Container(
            width: 3.5,
            margin: const EdgeInsets.symmetric(vertical: 1.5),
            decoration: BoxDecoration(color: zone == null ? null : Color(0xFF000000 | zone), borderRadius: const BorderRadius.horizontal(right: Radius.circular(2))),
          ),
          SizedBox(width: 36 * k, child: Center(child: Text(r.rank, maxLines: 1, style: TextStyle(fontSize: size, fontWeight: FontWeight.w600)))),
          TeamBadge(r.logo, size: 23),
          SizedBox(width: 9 * k),
          Expanded(
            child: Row(children: [
              Flexible(child: Text(r.team, maxLines: 1, overflow: TextOverflow.ellipsis, style: TextStyle(fontSize: size))),
              if (now != null) ...[const SizedBox(width: 6), Container(width: 8, height: 8, decoration: BoxDecoration(color: now, shape: BoxShape.circle)), const SizedBox(width: 4)],
            ]),
          ),
          if (instead != null)
            instead!(r)
          else
            for (final (i, c) in cols.indexed) cell(c.$3(r), c.$2, TextStyle(fontSize: size, fontWeight: i == cols.length - 1 ? FontWeight.w700 : FontWeight.w400, fontFeatures: const [FontFeature.tabularFigures()])),
          const SizedBox(width: 10),
        ]),
      ),
    );
  }
}

/// A few choices in one dark pill, the one on lifted, its words in Lumen's colour.
class PillChoice extends StatelessWidget {
  final List<String> names;
  final int at;
  final void Function(int) pick;
  const PillChoice(this.names, this.at, this.pick, {super.key});
  @override
  Widget build(BuildContext context) => Container(
        height: 38,
        padding: const EdgeInsets.all(3),
        decoration: BoxDecoration(color: const Color(0xFF1D1D1F), borderRadius: BorderRadius.circular(19)),
        child: LayoutBuilder(
          builder: (context, box) => Stack(children: [
            AnimatedPositioned(
              duration: const Duration(milliseconds: 200),
              curve: Curves.easeOut,
              left: box.maxWidth / names.length * at,
              width: box.maxWidth / names.length,
              top: 0,
              bottom: 0,
              child: DecoratedBox(decoration: BoxDecoration(color: const Color(0xFF48484B), borderRadius: BorderRadius.circular(16))),
            ),
            Row(children: [
              for (final (i, n) in names.indexed)
                Expanded(
                  child: GestureDetector(
                    behavior: HitTestBehavior.opaque,
                    onTap: () => pick(i),
                    child: Center(child: Text(n, style: TextStyle(fontSize: 14, fontWeight: FontWeight.w600, color: i == at ? Ink2.accent : Colors.white))),
                  ),
                ),
            ]),
          ]),
        ),
      );
}
