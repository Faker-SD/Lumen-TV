import 'package:flutter/material.dart';

import 'game_menu.dart' show scorersOf;
import 'league_page.dart';
import 'match_info.dart' show MatchInfo;
import 'prefs.dart';
import 'shrink_head.dart';
import 'sports.dart';
import 'sports_brain.dart';
import 'sports_list.dart' show nickFor;
import 'team_page.dart';
import 'ui.dart';

/// The dark box of the Scores list and of this page.
const scoresBox = Color(0xFF1D1D1F);

/// A game's page with no picture at the top (the owner, 2027-01-02): the two crests with the score between them, who
/// scored under it, then the tabs as words; scrolled, one line with both. Hold a crest to follow its team, tap it for
/// its page.
class GameFactsPage extends StatelessWidget {
  final Game g;
  final MatchInfo? info;

  /// Plays it full screen; null when there is nothing to watch.
  final VoidCallback? watch;

  /// Watch held: what it opens.
  final VoidCallback? watchHold;
  final int tab;
  final void Function(int) pick;
  final List<Widget> children;
  const GameFactsPage(this.g, {this.info, this.watch, this.watchHold, required this.tab, required this.pick, required this.children, super.key});

  static const tabs = [(1, 'Facts'), (0, 'Channels'), (2, 'Line-ups'), (3, 'Table')];

  bool get _scores => g.state != 'pre' && g.homeScore.isNotEmpty && AppPrefs.i.liveScores;
  String get _when => g.live
      ? (g.clock.isEmpty ? 'LIVE' : g.clock)
      : g.state == 'post'
          ? (g.clock.isEmpty ? 'FT' : g.clock)
          : whenOf(g);

  @override
  Widget build(BuildContext context) {
    final text = MediaQuery.textScalerOf(context);
    final goals = _scores ? scorersOf(info, g) : ('', '');
    List<String> lines(String all) {
      final l = all.isEmpty ? const <String>[] : all.split(' \u00b7 ');
      // one scorer a line, four at most
      return l.length <= 4 ? l : [...l.take(3), l.skip(3).join(' \u00b7 ')];
    }

    final h = lines(goals.$1), a = lines(goals.$2);
    final n = h.length > a.length ? h.length : a.length;
    final name = text.scale(15.5) * 1.35, line = text.scale(14) * 1.4;
    return ListenableBuilder(
      listenable: Sports.i,
      builder: (context, _) => ShrinkScroll(
        tab: tab,
        tall: 8 + 50 + 12 + name + (n == 0 ? 0 : 12 + n * line) + 6,
        bar: (t) => _bar(context, t),
        large: _large(context, name, line, h, a),
        tabs: WordTabs(tabs, tab, pick),
        children: children,
      ),
    );
  }

  Widget _bar(BuildContext context, double t) {
    final league = firstLeague(g.league);
    Widget n(String t) => Text(t, style: const TextStyle(fontSize: 21, fontWeight: FontWeight.w500, fontFeatures: [FontFeature.tabularFigures()]));
    // what goes, goes in the first half; what comes, comes in the second
    final gone = (1 - t * 2.2).clamp(0.0, 1.0), come = ((t - 0.55) / 0.45).clamp(0.0, 1.0);
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 7),
      child: Row(children: [
        RoundIcon(Icons.arrow_back_ios_new_rounded, () => Navigator.pop(context), tip: 'Back'),
        Expanded(
          child: Stack(alignment: Alignment.center, children: [
            if (gone > 0)
              Opacity(
                opacity: gone,
                child: GestureDetector(
                  behavior: HitTestBehavior.opaque,
                  onTap: league == null ? null : () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => LeaguePage(league))),
                  child: Padding(
                    padding: const EdgeInsets.all(10),
                    child: Text(g.league, maxLines: 1, overflow: TextOverflow.ellipsis, textAlign: TextAlign.center, style: const TextStyle(color: Ink2.soft, fontSize: 14, fontWeight: FontWeight.w600)),
                  ),
                ),
              ),
            if (come > 0)
              Opacity(
                opacity: come,
                child: Transform.translate(
                  offset: Offset(0, 10 * (1 - come)),
                  child: FittedBox(
                    fit: BoxFit.scaleDown,
                    child: Row(mainAxisSize: MainAxisSize.min, children: [
                      const SizedBox(width: 12),
                      TeamBadge(g.homeLogo, size: 26),
                      const SizedBox(width: 14),
                      if (_scores) ...[n(g.homeScore), const SizedBox(width: 12)],
                      Text(_when, style: TextStyle(fontSize: 14, color: g.live ? const Color(0xFF5CC97B) : Ink2.soft)),
                      if (_scores) ...[const SizedBox(width: 12), n(g.awayScore)],
                      const SizedBox(width: 14),
                      TeamBadge(g.awayLogo, size: 26),
                      const SizedBox(width: 12),
                    ]),
                  ),
                ),
              ),
          ]),
        ),
        // the star folds away, and Watch keeps its sign
        ClipRect(
          child: Align(
            alignment: Alignment.centerLeft,
            widthFactor: 1 - t,
            child: Opacity(
              opacity: gone,
              child: Padding(
                padding: const EdgeInsets.only(right: 8),
                child: IgnorePointer(ignoring: t > 0.3, child: RoundIcon(_followed ? Icons.star_rounded : Icons.star_border_rounded, () => _teams(context), tip: 'Follow a team')),
              ),
            ),
          ),
        ),
        if (watch != null)
          Material(
            color: Ink2.accent,
            shape: const StadiumBorder(),
            clipBehavior: Clip.antiAlias,
            child: InkWell(
              onTap: watch,
              onLongPress: watchHold,
              child: Tooltip(
                message: 'Watch',
                child: SizedBox(
                  height: 44,
                  child: Padding(
                    padding: const EdgeInsets.symmetric(horizontal: 10),
                    child: Row(mainAxisSize: MainAxisSize.min, children: [
                      const Icon(Icons.play_arrow_rounded, color: Colors.white, size: 24),
                      ClipRect(
                        child: Align(
                          alignment: Alignment.centerLeft,
                          widthFactor: 1 - t,
                          child: Opacity(
                            opacity: gone,
                            child: const Padding(padding: EdgeInsets.fromLTRB(2, 0, 6, 0), child: Text('Watch', maxLines: 1, style: TextStyle(color: Colors.white, fontWeight: FontWeight.w700, fontSize: 15))),
                          ),
                        ),
                      ),
                    ]),
                  ),
                ),
              ),
            ),
          )
        else
          SizedBox(width: 44 * t),
      ]),
    );
  }

  Widget _large(BuildContext context, double name, double line, List<String> h, List<String> a) {
    Widget side(bool home) {
      final id = home ? g.homeId : g.awayId, full = home ? g.home : g.away, logo = home ? g.homeLogo : g.awayLogo;
      return Expanded(
        child: GestureDetector(
          behavior: HitTestBehavior.opaque,
          onTap: id.isEmpty || g.path.isEmpty
              ? null
              : () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => TeamPage(id: id, name: full, logo: logo, path: g.path, league: g.league))),
          onLongPress: id.isEmpty ? null : () => _follow(context, home),
          child: Column(children: [
            TeamBadge(logo, size: 50),
            const SizedBox(height: 12),
            SizedBox(height: name, child: FittedBox(fit: BoxFit.scaleDown, child: Text(nickFor(g, home), maxLines: 1, style: const TextStyle(fontSize: 15.5, height: 1.2)))),
          ]),
        ),
      );
    }

    Widget names(List<String> l, TextAlign at) => Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          for (final t in l) SizedBox(height: line, child: Text(t, maxLines: 1, overflow: TextOverflow.ellipsis, textAlign: at, style: const TextStyle(fontSize: 14, height: 1.3, color: Ink2.soft))),
        ]);
    return Padding(
      padding: const EdgeInsets.fromLTRB(16, 8, 16, 0),
      child: Column(children: [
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
                    child: _scores
                        ? Text('${g.homeScore} - ${g.awayScore}', maxLines: 1, style: const TextStyle(fontSize: 42, fontWeight: FontWeight.w500, height: 1.1, fontFeatures: [FontFeature.tabularFigures()]))
                        : const Text('\u2013', style: TextStyle(fontSize: 34, color: Colors.white54)),
                  ),
                ),
              ),
              const SizedBox(height: 12),
              SizedBox(
                height: name,
                child: FittedBox(
                  fit: BoxFit.scaleDown,
                  child: Text(_when, maxLines: 1, style: TextStyle(fontSize: 15.5, height: 1.2, color: g.live ? const Color(0xFF5CC97B) : Ink2.soft, fontWeight: g.live ? FontWeight.w600 : FontWeight.w400)),
                ),
              ),
            ]),
          ),
          side(false),
        ]),
        if (h.isNotEmpty || a.isNotEmpty)
          Padding(
            padding: const EdgeInsets.only(top: 12),
            child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Expanded(child: names(h, TextAlign.right)),
              const Padding(padding: EdgeInsets.fromLTRB(14, 2, 14, 0), child: Icon(Icons.sports_soccer_rounded, size: 15, color: Ink2.soft)),
              Expanded(child: names(a, TextAlign.left)),
            ]),
          ),
      ]),
    );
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

  /// Across the whole width; else one after another from the left.
  final bool spread;
  const WordTabs(this.tabs, this.at, this.pick, {this.spread = true, super.key});

  @override
  Widget build(BuildContext context) => SizedBox(
        height: 46,
        child: LayoutBuilder(
          builder: (context, box) => SingleChildScrollView(
            scrollDirection: Axis.horizontal,
            padding: const EdgeInsets.symmetric(horizontal: 8),
            child: ConstrainedBox(
              constraints: BoxConstraints(minWidth: box.maxWidth - 16),
              child: Row(mainAxisAlignment: spread ? MainAxisAlignment.spaceBetween : MainAxisAlignment.start, children: [
                for (final (i, t) in tabs)
                  GestureDetector(
                    behavior: HitTestBehavior.opaque,
                    onTap: () => pick(i),
                    child: Container(
                      height: 46,
                      padding: const EdgeInsets.symmetric(horizontal: 10),
                      margin: EdgeInsets.only(right: spread ? 0 : 16),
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
