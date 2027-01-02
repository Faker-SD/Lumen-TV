import 'package:flutter/material.dart';

import 'match_info.dart' show MatchInfo, Ev;
import 'multi.dart';
import 'sports.dart';
import 'sports_brain.dart';
import 'ui.dart';

/// A game held, on any board or on Home (the owner, 2027-01-02: as the PC's right-click): open it, put it in Multi
/// beside another (the PC's other window), or take its competition off, here and, through the account, on the rest.
Future<void> gameMenu(BuildContext context, Game g, VoidCallback open) async {
  final sides = g.home.isNotEmpty && g.away.isNotEmpty;
  final name = sides ? '${g.home} v ${g.away}' : (g.home.isNotEmpty ? g.home : g.away);
  final multi = sides && g.live && !Multi.i.hasGame(name) && Multi.i.items.length < Multi.maxFor(context);
  Widget line(BuildContext c, IconData icon, String text, String value, {String? note, Color? color}) => ListTile(
        leading: Icon(icon, color: color ?? Ink2.soft),
        title: Text(text, maxLines: 2, overflow: TextOverflow.ellipsis, style: TextStyle(fontSize: 16, fontWeight: FontWeight.w500, color: color)),
        subtitle: note == null ? null : Text(note, style: const TextStyle(color: Ink2.soft, fontSize: 12.5)),
        onTap: () => Navigator.pop(c, value),
      );
  final go = await showModalBottomSheet<String>(
    context: context,
    backgroundColor: const Color(0xFF121215),
    showDragHandle: true,
    isScrollControlled: true,
    useSafeArea: true,
    shape: const RoundedRectangleBorder(borderRadius: BorderRadius.vertical(top: Radius.circular(28))),
    builder: (c) => SafeArea(
      child: SingleChildScrollView(
        child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(20, 0, 20, 16),
            child: Row(children: [
              if (sides) ...[TeamBadge(g.homeLogo, size: 34), const SizedBox(width: 6), TeamBadge(g.awayLogo, size: 34), const SizedBox(width: 12)],
              Expanded(
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Text(name.isEmpty ? g.league : name, maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w700, height: 1.15)),
                  if (name.isNotEmpty && g.league.isNotEmpty)
                    Padding(
                      padding: const EdgeInsets.only(top: 3),
                      child: Text(g.league, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Ink2.soft, fontSize: 13)),
                    ),
                ]),
              ),
            ]),
          ),
          Padding(
            padding: const EdgeInsets.fromLTRB(16, 0, 16, 12),
            child: Material(
              color: const Color(0xFF1E1E23),
              borderRadius: BorderRadius.circular(16),
              clipBehavior: Clip.antiAlias,
              child: Column(children: [
                line(c, Icons.play_arrow_rounded, 'Open', 'open'),
                if (multi) line(c, Icons.grid_view_rounded, 'Watch in Multi', 'multi', note: 'Next to another game'),
                if (g.league.isNotEmpty)
                  line(c, Icons.visibility_off_outlined, 'Take off ${g.league}', 'off', note: 'Back any time in Sports and leagues', color: const Color(0xFFFF6961)),
              ]),
            ),
          ),
        ]),
      ),
    ),
  );
  if (go == 'open') open();
  if (go == 'multi') await Multi.i.open(add: g);
  if (go == 'off') {
    final say = context.mounted ? ScaffoldMessenger.maybeOf(context) : null;
    await Sports.i.setHidden({...Sports.i.hidden, g.league});
    say
      ?..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(
        content: Text('${g.league} is off.'),
        action: SnackBarAction(label: 'Undo', onPressed: () => Sports.i.setHidden({...Sports.i.hidden}..remove(g.league))),
      ));
  }
}

/// Each side's scorers for the score's card, in the order they scored, one name with all its minutes:
/// "Palmer 50', 75' · James 80' (P)" (the owner, 2027-01-02; the PC's card has them). '' for a side with none.
(String home, String away) scorersOf(MatchInfo? info, Game g) {
  if (info == null) return ('', '');
  final goals = [
    for (final e in info.events.reversed)
      if (e.kind == 'goal' || e.kind == 'pen' || e.kind == 'own') e
  ];
  bool home(Ev e) => e.teamId == g.homeId || (e.teamId != g.awayId && e.teamId.isEmpty);
  // an own goal is for the side its line names, or for the other when only that comes to the score (as Actions does)
  bool fits(bool other) =>
      '${goals.where((e) => home(e) != (other && e.kind == 'own')).length}' == g.homeScore &&
      '${goals.where((e) => home(e) == (other && e.kind == 'own')).length}' == g.awayScore;
  final other = !fits(false) && fits(true);
  String side(bool want) {
    final by = <String, List<String>>{};
    for (final e in goals) {
      if ((home(e) != (other && e.kind == 'own')) != want) continue;
      final words = e.name.trim().split(RegExp(r'\s+'));
      final who = words.length > 1 ? words.sublist(1).join(' ') : e.name.trim();
      by.putIfAbsent(who, () => []).add('${e.minute}${e.kind == 'pen' ? ' (P)' : e.kind == 'own' ? ' (OG)' : ''}'.trim());
    }
    return [for (final x in by.entries) '${x.key} ${x.value.join(', ')}'.trim()].join(' · ');
  }

  return (side(true), side(false));
}

/// The line under a side's name with its scorers.
class GoalsLine extends StatelessWidget {
  final String text;
  const GoalsLine(this.text, {super.key});
  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.only(top: 2),
        child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
          const Padding(padding: EdgeInsets.only(top: 2), child: Icon(Icons.sports_soccer_rounded, size: 12, color: Colors.white70)),
          const SizedBox(width: 5),
          Expanded(child: Text(text, maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 12.5, height: 1.25, color: Colors.white70, fontWeight: FontWeight.w600))),
        ]),
      );
}
