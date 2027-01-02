import 'package:flutter/material.dart';

import 'game_menu.dart' show scorersOf;
import 'league_page.dart';
import 'match_info.dart' show MatchInfo;
import 'prefs.dart';
import 'sports.dart';
import 'sports_brain.dart';
import 'sports_list.dart' show nickFor;
import 'team_page.dart';
import 'ui.dart';

/// The dark box of the Scores list and of this page.
const scoresBox = Color(0xFF1D1D1F);

/// A game's page with no picture at the top (the owner, 2027-01-02): the two crests with the score between them, who
/// scored under it, then the tabs as words. Hold a crest to follow its team, tap it for its page.
class GameHead extends StatelessWidget {
  final Game g;
  final MatchInfo? info;

  /// Plays it full screen; null when there is nothing to watch.
  final VoidCallback? watch;

  /// Watch held: what it opens.
  final VoidCallback? watchHold;

  /// Scrolled down: one line with the crests, the score and the minute, so what's read has the room.
  final bool small;
  const GameHead(this.g, {this.info, this.watch, this.watchHold, this.small = false, super.key});

  @override
  Widget build(BuildContext context) {
    final scores = g.state != 'pre' && g.homeScore.isNotEmpty && AppPrefs.i.liveScores;
    final goals = scores ? scorersOf(info, g) : ('', '');
    final league = firstLeague(g.league);
    final when = g.live
        ? (g.clock.isEmpty ? 'LIVE' : g.clock)
        : g.state == 'post'
            ? (g.clock.isEmpty ? 'FT' : g.clock)
            : whenOf(g);
    final h = int.tryParse(g.homeScore) ?? 0, a = int.tryParse(g.awayScore) ?? 0;
    Widget side(bool home) {
      final id = home ? g.homeId : g.awayId, name = home ? g.home : g.away, logo = home ? g.homeLogo : g.awayLogo;
      return Expanded(
        child: GestureDetector(
          behavior: HitTestBehavior.opaque,
          onTap: id.isEmpty || g.path.isEmpty
              ? null
              : () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => TeamPage(id: id, name: name, logo: logo, path: g.path, league: g.league))),
          onLongPress: id.isEmpty ? null : () => _follow(context, home),
          child: Column(children: [
            TeamBadge(logo, size: 50),
            const SizedBox(height: 12),
            Text(nickFor(g, home), textAlign: TextAlign.center, maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 15.5, height: 1.2)),
          ]),
        ),
      );
    }

    if (small) {
      Widget n(String t) => Text(t, style: const TextStyle(fontSize: 21, fontWeight: FontWeight.w500, fontFeatures: [FontFeature.tabularFigures()]));
      return Padding(
        padding: const EdgeInsets.fromLTRB(16, 8, 16, 2),
        child: Row(children: [
          RoundIcon(Icons.arrow_back_ios_new_rounded, () => Navigator.pop(context), tip: 'Back'),
          Expanded(
            child: FittedBox(
              fit: BoxFit.scaleDown,
              child: Row(mainAxisSize: MainAxisSize.min, children: [
                const SizedBox(width: 12),
                TeamBadge(g.homeLogo, size: 26),
                const SizedBox(width: 14),
                if (scores) ...[n(g.homeScore), const SizedBox(width: 12)],
                Text(when, style: TextStyle(fontSize: 14, color: g.live ? const Color(0xFF5CC97B) : Ink2.soft)),
                if (scores) ...[const SizedBox(width: 12), n(g.awayScore)],
                const SizedBox(width: 14),
                TeamBadge(g.awayLogo, size: 26),
                const SizedBox(width: 12),
              ]),
            ),
          ),
          if (watch == null)
            const SizedBox(width: 44)
          else
            Material(
              color: Ink2.accent,
              shape: const CircleBorder(),
              child: InkWell(
                customBorder: const CircleBorder(),
                onTap: watch,
                onLongPress: watchHold,
                child: const Tooltip(message: 'Watch', child: SizedBox(width: 44, height: 44, child: Icon(Icons.play_arrow_rounded, color: Colors.white, size: 26))),
              ),
            ),
        ]),
      );
    }
    return ListenableBuilder(
      listenable: Sports.i,
      builder: (context, _) => Padding(
        padding: const EdgeInsets.fromLTRB(16, 8, 16, 4),
        child: Column(children: [
          Row(children: [
            RoundIcon(Icons.arrow_back_ios_new_rounded, () => Navigator.pop(context), tip: 'Back'),
            Expanded(
              child: GestureDetector(
                behavior: HitTestBehavior.opaque,
                onTap: league == null ? null : () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => LeaguePage(league))),
                child: Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 10),
                  child: Text(g.league, maxLines: 1, overflow: TextOverflow.ellipsis, textAlign: TextAlign.center, style: const TextStyle(color: Ink2.soft, fontSize: 14, fontWeight: FontWeight.w600)),
                ),
              ),
            ),
            RoundIcon(_followed ? Icons.star_rounded : Icons.star_border_rounded, () => _teams(context), tip: 'Follow a team'),
            if (watch != null) ...[
              const SizedBox(width: 8),
              Material(
                color: Ink2.accent,
                shape: const StadiumBorder(),
                child: InkWell(
                  customBorder: const StadiumBorder(),
                  onTap: watch,
                  onLongPress: watchHold,
                  child: const Padding(
                    padding: EdgeInsets.fromLTRB(10, 10, 16, 10),
                    child: Row(mainAxisSize: MainAxisSize.min, children: [
                      Icon(Icons.play_arrow_rounded, color: Colors.white, size: 24),
                      SizedBox(width: 2),
                      Text('Watch', style: TextStyle(color: Colors.white, fontWeight: FontWeight.w700, fontSize: 15)),
                    ]),
                  ),
                ),
              ),
            ],
          ]),
          const SizedBox(height: 18),
          Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
            side(true),
            SizedBox(
              width: 130,
              child: Column(children: [
                SizedBox(
                  height: 50,
                  child: Center(
                    child: FittedBox(
                      fit: BoxFit.scaleDown,
                      child: scores
                          ? Text('${g.homeScore} - ${g.awayScore}', maxLines: 1, style: const TextStyle(fontSize: 42, fontWeight: FontWeight.w500, height: 1.1, fontFeatures: [FontFeature.tabularFigures()]))
                          : const Text('–', style: TextStyle(fontSize: 34, color: Colors.white54)),
                    ),
                  ),
                ),
                const SizedBox(height: 12),
                Text(when, textAlign: TextAlign.center, maxLines: 2, overflow: TextOverflow.ellipsis, style: TextStyle(fontSize: 15.5, height: 1.2, color: g.live ? const Color(0xFF5CC97B) : Ink2.soft, fontWeight: g.live ? FontWeight.w600 : FontWeight.w400)),
              ]),
            ),
            side(false),
          ]),
          if (scores && h + a > 0 && (goals.$1.isNotEmpty || goals.$2.isNotEmpty))
            Padding(
              padding: const EdgeInsets.only(top: 14),
              child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Expanded(child: _names(goals.$1, TextAlign.right)),
                const Padding(padding: EdgeInsets.fromLTRB(14, 2, 14, 0), child: Icon(Icons.sports_soccer_rounded, size: 15, color: Ink2.soft)),
                Expanded(child: _names(goals.$2, TextAlign.left)),
              ]),
            ),
        ]),
      ),
    );
  }

  // one scorer a line, as long as they're few
  Widget _names(String all, TextAlign at) {
    final l = all.split(' · ');
    return Text(l.length > 4 ? all : l.join('\n'), textAlign: at, maxLines: 4, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 14, height: 1.35, color: Ink2.soft));
  }

  bool get _followed => Sports.i.teams.containsKey(g.homeId) || Sports.i.teams.containsKey(g.awayId);

  void _follow(BuildContext context, bool home) {
    final id = home ? g.homeId : g.awayId, name = home ? g.home : g.away;
    final on = !Sports.i.teams.containsKey(id);
    Sports.i.follow(id, name, home ? g.homeLogo : g.awayLogo, on, path: g.path);
    toast(context, on ? 'Following $name' : 'Not following $name', icon: on ? Icons.star_rounded : Icons.star_border_rounded);
  }

  Future<void> _teams(BuildContext context) async {
    final home = await showModalBottomSheet<bool>(
      context: context,
      backgroundColor: const Color(0xFF121215),
      showDragHandle: true,
      builder: (c) => SafeArea(
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          for (final home in [true, false])
            if ((home ? g.homeId : g.awayId).isNotEmpty)
              ListTile(
                leading: TeamBadge(home ? g.homeLogo : g.awayLogo, size: 30),
                title: Text(home ? g.home : g.away, style: const TextStyle(fontWeight: FontWeight.w600)),
                subtitle: const Text('Its games come first', style: TextStyle(color: Ink2.soft, fontSize: 12.5)),
                trailing: Icon(Sports.i.teams.containsKey(home ? g.homeId : g.awayId) ? Icons.star_rounded : Icons.star_border_rounded, color: Ink2.accent),
                onTap: () => Navigator.pop(c, home),
              ),
          const SizedBox(height: 8),
        ]),
      ),
    );
    if (home != null && context.mounted) _follow(context, home);
  }
}

/// The tabs as words, the one open in white (the owner, 2027-01-02).
class WordTabs extends StatelessWidget {
  final List<(int, String)> tabs;
  final int at;
  final void Function(int) pick;
  const WordTabs(this.tabs, this.at, this.pick, {super.key});

  @override
  Widget build(BuildContext context) => SizedBox(
        height: 46,
        child: LayoutBuilder(
          builder: (context, box) => SingleChildScrollView(
            scrollDirection: Axis.horizontal,
            padding: const EdgeInsets.symmetric(horizontal: 8),
            child: ConstrainedBox(
              constraints: BoxConstraints(minWidth: box.maxWidth - 16),
              child: Row(mainAxisAlignment: MainAxisAlignment.spaceBetween, children: [
                for (final (i, t) in tabs)
                  GestureDetector(
                    behavior: HitTestBehavior.opaque,
                    onTap: () => pick(i),
                    child: Container(
                      height: 46,
                      padding: const EdgeInsets.symmetric(horizontal: 10),
                      alignment: Alignment.center,
                      decoration: BoxDecoration(border: Border(bottom: BorderSide(color: i == at ? Ink2.accent : Colors.transparent, width: 2.5))),
                      child: Text(t, maxLines: 1, style: TextStyle(fontSize: 17, fontWeight: FontWeight.w700, color: i == at ? Colors.white : Colors.white54)),
                    ),
                  ),
              ]),
            ),
          ),
        ),
      );
}
