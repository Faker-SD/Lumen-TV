import 'package:flutter/material.dart';

import 'game_menu.dart';
import 'prefs.dart' show AppPrefs;
import 'sports_board.dart' show teamColor;
import 'sports_board_look.dart' show clockOf, timeOf, leagueMark;
import 'sports_brain.dart';
import 'sports.dart' show TeamBadge;

/// Sports' Featured look chosen (the owner, 2026-12-08): every scoreboard then takes its dark card.
bool get rowLook => AppPrefs.i.rowLook;

/// A game as the Featured look's cards: dark, a strip in each side's colour at the left, each side its crest, name
/// and score; the competition's badge over the minute or the time at the right. [scale] 1 is the game's page.
class DarkGameCard extends StatelessWidget {
  final Game g;
  final double scale;
  final VoidCallback? onTap;

  /// Held on a side (home true), such as following its team.
  final void Function(bool home)? onHold;

  /// Tapped on a side, such as opening its team's page.
  final void Function(bool home)? onSide;

  /// Beside a side's name, such as a star for a team followed.
  final Widget? Function(bool home)? extra;
  /// Under a side's name, such as who scored: the card grows for it.
  final Widget? Function(bool home)? under;
  final EdgeInsetsGeometry margin;
  final double? width;
  const DarkGameCard(this.g, {this.scale = 1, this.onTap, this.onHold, this.onSide, this.extra, this.under, this.margin = EdgeInsets.zero, this.width, super.key});

  static const _card = Color(0xFF15171F);

  // a black side lifted, so its strip still shows on the dark card
  static Color _tint(String hex, Color fb) {
    final c = teamColor(hex, fb);
    return c.computeLuminance() < 0.04 ? Color.lerp(c, Colors.white, 0.4)! : c;
  }

  @override
  Widget build(BuildContext context) {
    final k = scale;
    final scores = g.state != 'pre' && g.homeScore.isNotEmpty && AppPrefs.i.liveScores;
    final h = int.tryParse(g.homeScore) ?? 0, a = int.tryParse(g.awayScore) ?? 0;
    final post = g.state == 'post';
    final when = g.live
        ? clockOf(g)
        : post
            ? (g.clock.isEmpty ? 'FT' : g.clock)
            : timeOf(g);
    Widget side(bool home) {
      final name = home ? g.home : g.away;
      final more = extra?.call(home), below = under?.call(home);
      final dim = post && (home ? h < a : a < h);
      return GestureDetector(
        behavior: HitTestBehavior.opaque,
        onTap: onSide == null ? null : () => onSide!(home),
        onLongPress: onHold == null ? null : () => onHold!(home),
        child: Container(
          constraints: BoxConstraints(minHeight: 44 * k),
          padding: EdgeInsets.symmetric(vertical: below == null ? 0 : 5 * k),
          child: Row(children: [
            TeamBadge(home ? g.homeLogo : g.awayLogo, size: 28 * k),
            SizedBox(width: 10 * k),
            Expanded(
              child: Column(mainAxisSize: MainAxisSize.min, children: [
                Row(children: [
                  Flexible(child: Text(name, maxLines: 1, overflow: TextOverflow.ellipsis, style: TextStyle(fontSize: 16 * k, fontWeight: FontWeight.w700))),
                  if (more != null) more,
                ]),
                if (below != null) below,
              ]),
            ),
            if (scores)
              // a basketball score (112) on one line, smaller if it must (the owner, 2026-12-15: it broke in two)
              SizedBox(
                width: 52 * k,
                child: FittedBox(
                  fit: BoxFit.scaleDown,
                  child: Text(home ? g.homeScore : g.awayScore,
                      maxLines: 1,
                      textAlign: TextAlign.center,
                      style: TextStyle(fontSize: 24 * k, fontWeight: FontWeight.w800, color: dim ? Colors.white60 : Colors.white, fontFeatures: const [FontFeature.tabularFigures()])),
                ),
              ),
          ]),
        ),
      );
    }

    final card = Container(
      width: width,
      margin: margin,
      clipBehavior: Clip.antiAlias,
      decoration: BoxDecoration(color: _card, borderRadius: BorderRadius.circular(14 * k.clamp(0.7, 1)), border: Border.all(color: Colors.white.withValues(alpha: 0.1))),
      child: IntrinsicHeight(
        child: Row(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          Column(children: [
            Expanded(child: Container(width: 4 * k, color: _tint(g.homeColor, const Color(0xFF2A3350)))),
            Expanded(child: Container(width: 4 * k, color: _tint(g.awayColor, const Color(0xFF4A2440)))),
          ]),
          Expanded(
            child: Padding(
              padding: EdgeInsets.fromLTRB(10 * k, 6 * k, 6 * k, 6 * k),
              child: Column(mainAxisAlignment: MainAxisAlignment.center, children: [side(true), side(false)]),
            ),
          ),
          Container(width: 1, margin: EdgeInsets.symmetric(vertical: 10 * k), color: Colors.white12),
          SizedBox(
            width: 84 * k,
            child: Padding(
              padding: EdgeInsets.symmetric(horizontal: 6 * k, vertical: 6 * k),
              child: Column(mainAxisAlignment: MainAxisAlignment.center, children: [
                leagueMark(g, size: 34 * k),
                SizedBox(height: 5 * k),
                Text(when,
                    maxLines: 2,
                    textAlign: TextAlign.center,
                    overflow: TextOverflow.ellipsis,
                    style: TextStyle(fontSize: 14 * k, fontWeight: FontWeight.w800, color: g.live ? const Color(0xFFFF5A5F) : Colors.white)),
              ]),
            ),
          ),
        ]),
      ),
    );
    return onTap == null ? card : GestureDetector(onTap: onTap, onLongPress: onHold == null ? () => gameMenu(context, g, onTap!) : null, child: card);
  }
}
