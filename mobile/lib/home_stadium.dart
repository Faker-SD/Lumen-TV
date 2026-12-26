import 'package:flutter/material.dart';

import 'addons.dart';
import 'home_cine.dart' show AutoTurn, FilmBig;
import 'home_hub.dart' show GameChannel;
import 'sports.dart' show TeamBadge;
import 'sports_board.dart' show teamColor;
import 'sports_board_look.dart' show clockOf, timeOf;
import 'sports_brain.dart';
import 'ui.dart';

/// Home's "Stadium" look (the owner, 2026-12-26: a spotlight as large as the films', but of sports): only games, one
/// at a time, almost two thirds of the screen. The two teams' colours meet on a slant with a crest large in each; under
/// them the two names and their scores as on a stadium's board, where it's on, Watch live and Details. With no game
/// today, films take its place. The Mix look is the same with a film after each game (the owner, 2026-12-26).
class StadiumSpot extends StatefulWidget {
  final List<Game> today;
  final Future<List<Preview>>? films;
  final bool Function(Game) follows;

  /// His competitions' names, in his order.
  final List<String> leagues;
  final void Function(Game) open;

  /// A game, a film, a game, a film.
  final bool mix;
  const StadiumSpot({required this.today, required this.films, required this.follows, required this.leagues, required this.open, this.mix = false, super.key});

  /// The games to show, at most eight: those on now, then those still to start, each by his order of competitions as
  /// Live Sports Now has them, a followed team first within its own (the owner, 2026-12-26: Premier League is his
  /// first, and two others came before it). The ones over only when nothing else is left today.
  static List<Game> pick(List<Game> today, bool Function(Game) follows, List<String> leagues) {
    final rank = {for (final (i, l) in leagues.indexed) l: i};
    // two sides only: a race or a tournament has no two crests
    final all = today.where((g) => g.home.isNotEmpty && g.away.isNotEmpty).toList();
    final left = all.where((g) => g.state != 'post').toList();
    final out = left.isEmpty ? all : left;
    out.sort((a, b) {
      if (a.live != b.live) return a.live ? -1 : 1;
      final r = (rank[a.league] ?? 999) - (rank[b.league] ?? 999);
      if (r != 0) return r;
      if (follows(a) != follows(b)) return follows(a) ? -1 : 1;
      return a.startMs - b.startMs;
    });
    return out.take(8).toList();
  }

  /// A game and a film by turns, three to five of each; with fewer games than films they come round again, so it's
  /// never two films in a row. Either alone when there's none of the other.
  static List<T> turns<T>(List<T> games, List<T> films) {
    if (games.isEmpty || films.isEmpty) return [...games, ...films].take(8).toList();
    final n = games.length.clamp(3, 5);
    return [for (var k = 0; k < n; k++) ...[games[k % games.length], films[k % films.length]]];
  }

  @override
  State<StadiumSpot> createState() => _StadiumSpotState();
}

class _StadiumSpotState extends State<StadiumSpot> {
  final page = PageController();
  late final AutoTurn turner;
  int at = 0, count = 0;

  @override
  void initState() {
    super.initState();
    turner = AutoTurn(page, () => count);
  }

  @override
  void dispose() {
    turner.dispose();
    page.dispose();
    super.dispose();
  }

  void _go(int i) {
    if (!page.hasClients) return;
    page.animateToPage((page.page ?? 0).round() + i - at, duration: const Duration(milliseconds: 450), curve: Curves.easeInOutCubic);
  }

  @override
  Widget build(BuildContext context) {
    // as tall as Movies' spotlight
    final h = (MediaQuery.sizeOf(context).height * 0.66).clamp(460.0, 720.0);
    final games = StadiumSpot.pick(widget.today, widget.follows, widget.leagues);
    return FutureBuilder<List<Preview>>(
      future: widget.mix || games.isEmpty ? widget.films : null,
      builder: (context, s) {
        final big = <Widget>[for (final g in games) StadiumSlide(g, mine: widget.follows(g), open: () => widget.open(g))];
        final films = <Widget>[
          if (widget.mix || games.isEmpty)
            for (final p in (s.data ?? const <Preview>[]).where((p) => p.id.isNotEmpty).take(8)) FilmBig(p),
        ];
        final all = StadiumSpot.turns(big, films);
        // each its own place: the same game can be in it twice
        final slides = <Widget>[for (final (i, w) in all.indexed) KeyedSubtree(key: ValueKey('$i ${w is StadiumSlide ? w.g.id : (w as FilmBig).p.id}'), child: w)];
        count = slides.length;
        if (slides.isEmpty) return SizedBox(height: MediaQuery.paddingOf(context).top + 64);
        if (at >= count) at = 0;
        return SizedBox(
          height: h,
          child: Stack(children: [
            NotificationListener<ScrollNotification>(
              onNotification: turner.onScroll,
              // no end: past the last comes the first again
              child: PageView.builder(controller: page, onPageChanged: (i) => setState(() => at = i % count), itemBuilder: (c, i) => slides[i % slides.length]),
            ),
            if (count > 1)
              Positioned(
                left: 0,
                right: 0,
                bottom: 0,
                child: Row(mainAxisAlignment: MainAxisAlignment.center, children: [
                  for (var i = 0; i < count; i++)
                    GestureDetector(
                      behavior: HitTestBehavior.opaque,
                      onTap: () => _go(i),
                      child: Padding(
                        padding: const EdgeInsets.symmetric(horizontal: 3, vertical: 10),
                        child: AnimatedContainer(
                          duration: const Duration(milliseconds: 250),
                          width: i == at ? 22 : 7,
                          height: 7,
                          decoration: BoxDecoration(color: i == at ? Ink2.accent : Colors.white38, borderRadius: BorderRadius.circular(4)),
                        ),
                      ),
                    ),
                ]),
              ),
          ]),
        );
      },
    );
  }
}

/// One game, the whole spotlight.
class StadiumSlide extends StatefulWidget {
  final Game g;
  final bool mine;
  final VoidCallback open;
  const StadiumSlide(this.g, {required this.mine, required this.open, super.key});
  @override
  State<StadiumSlide> createState() => _StadiumSlideState();
}

class _StadiumSlideState extends State<StadiumSlide> with GameChannel<StadiumSlide> {
  static const _red = Color(0xFFE5304A);

  @override
  Widget build(BuildContext context) {
    final g = widget.g;
    final hc = teamColor(g.homeColor, const Color(0xFF24345E)), ac = teamColor(g.awayColor, const Color(0xFF5E2434));
    final over = g.state == 'post', on = g.live;
    final scores = g.state != 'pre' && g.homeScore.isNotEmpty;
    final h = int.tryParse(g.homeScore) ?? 0, a = int.tryParse(g.awayScore) ?? 0;
    final when = on ? clockOf(g).replaceAll(' • ', ' · ') : over ? 'Final' : timeOf(g);
    final channel = channelOf(g);
    Widget line(String logo, String name, String score, bool behind) => SizedBox(
          height: 44,
          child: Row(children: [
            TeamBadge(logo, size: 30),
            const SizedBox(width: 12),
            Expanded(
              child: FittedBox(
                fit: BoxFit.scaleDown,
                alignment: Alignment.centerLeft,
                child: Text(name, maxLines: 1, style: TextStyle(fontSize: 25, fontWeight: FontWeight.w800, letterSpacing: -0.6, color: behind ? Colors.white60 : Colors.white)),
              ),
            ),
            if (scores) ...[
              const SizedBox(width: 12),
              Text(score, style: TextStyle(fontSize: 38, height: 1, fontWeight: FontWeight.w800, letterSpacing: -1, color: behind ? Colors.white60 : Colors.white)),
            ],
          ]),
        );
    return GestureDetector(
      onTap: widget.open,
      child: LayoutBuilder(builder: (context, box) {
        // the crests take the room over the board, whatever the phone's height
        final room = box.maxHeight - 262, crest = (box.maxWidth * 0.42).clamp(110.0, 230.0);
        final top = MediaQuery.paddingOf(context).top + 44;
        return Stack(fit: StackFit.expand, children: [
          CustomPaint(painter: _Slant(Color.lerp(hc, Colors.black, 0.12)!, Color.lerp(ac, Colors.black, 0.12)!)),
          Positioned(left: box.maxWidth * 0.05, top: top, child: TeamBadge(g.homeLogo, size: crest)),
          Positioned(right: box.maxWidth * 0.05, top: (room - crest * 0.86).clamp(top + 10, top + crest * 0.75), child: TeamBadge(g.awayLogo, size: crest)),
          DecoratedBox(
            decoration: BoxDecoration(
              gradient: LinearGradient(
                begin: Alignment.topCenter,
                end: Alignment.bottomCenter,
                stops: const [0, 0.2, 0.42, 0.68, 1],
                colors: [const Color(0x80000000), const Color(0x00000000), const Color(0x00000000), Ink2.page.withValues(alpha: 0.88), Ink2.page],
              ),
            ),
          ),
          Positioned(
            left: 20,
            right: 20,
            bottom: 34,
            child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
              Wrap(spacing: 8, runSpacing: 6, children: [
                if (on) _chip('● LIVE · $when', _red, Colors.white) else _chip(when.toUpperCase(), Colors.white, Colors.black),
                _chip(g.league.toUpperCase(), Colors.black.withValues(alpha: 0.45), Colors.white),
                if (widget.mine) _chip('YOUR TEAM', Ink2.accent, Colors.white),
              ]),
              const SizedBox(height: 12),
              line(g.homeLogo, g.home, g.homeScore, over && h < a),
              line(g.awayLogo, g.away, g.awayScore, over && a < h),
              const SizedBox(height: 6),
              // its room kept while the channel is looked for, so nothing jumps
              SizedBox(
                height: 20,
                child: channel.isEmpty
                    ? null
                    : Row(children: [
                        const Icon(Icons.live_tv_rounded, size: 15, color: Colors.white60),
                        const SizedBox(width: 6),
                        Expanded(child: Text(channel, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 13.5, color: Colors.white70, fontWeight: FontWeight.w500))),
                      ]),
              ),
              const SizedBox(height: 12),
              Row(children: [
                Expanded(
                  child: FilledButton.icon(
                    style: FilledButton.styleFrom(
                      backgroundColor: Ink2.accent,
                      foregroundColor: Colors.white,
                      minimumSize: const Size(0, 50),
                      shape: const StadiumBorder(),
                      textStyle: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700),
                    ),
                    onPressed: widget.open,
                    icon: Icon(over ? Icons.scoreboard_rounded : Icons.play_arrow_rounded, size: 25),
                    label: Text(on ? 'Watch live' : over ? 'See the result' : 'Open the game'),
                  ),
                ),
              ]),
            ]),
          ),
        ]);
      }),
    );
  }

  Widget _chip(String t, Color back, Color ink) => Container(
        padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 5),
        decoration: BoxDecoration(color: back, borderRadius: BorderRadius.circular(14)),
        child: Text(t, maxLines: 1, overflow: TextOverflow.ellipsis, style: TextStyle(color: ink, fontSize: 12, fontWeight: FontWeight.w700, letterSpacing: 0.3)),
      );
}

/// The two colours meeting on a slant, a thin light between them, each a little lighter at its outer corner.
class _Slant extends CustomPainter {
  final Color a, b;
  _Slant(this.a, this.b);

  @override
  void paint(Canvas c, Size s) {
    Paint fade(Color x, Alignment from, Alignment to) => Paint()
      ..shader = LinearGradient(begin: from, end: to, colors: [Color.lerp(x, Colors.white, 0.10)!, Color.lerp(x, Colors.black, 0.28)!]).createShader(Offset.zero & s);
    c.drawRect(Offset.zero & s, fade(a, Alignment.topLeft, Alignment.center));
    final from = Offset(s.width * 0.78, 0), to = Offset(s.width * 0.22, s.height * 0.66);
    c.drawPath(
        Path()
          ..moveTo(from.dx, from.dy)
          ..lineTo(s.width, 0)
          ..lineTo(s.width, s.height)
          ..lineTo(to.dx - (from.dx - to.dx) * 0.52, s.height)
          ..lineTo(to.dx, to.dy)
          ..close(),
        fade(b, Alignment.centerRight, Alignment.center));
    c.drawLine(
        from,
        to,
        Paint()
          ..color = Colors.white24
          ..strokeWidth = 2);
  }

  @override
  bool shouldRepaint(_Slant old) => old.a != a || old.b != b;
}
