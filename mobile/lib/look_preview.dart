import 'package:flutter/material.dart';

import 'addons.dart' show Preview;
import 'home.dart' show PosterCard, continueCard;
import 'looks.dart';
import 'net_image.dart';
import 'sports_brain.dart' show Game;
import 'sports.dart' show Sports;
import 'store.dart';
import 'ui.dart';

/// Seeing a look before choosing it (the owner, 2026-12-13: as the TV shows how Home will look). Each choice is a
/// small phone with that look drawn in it, from your own films and today's games; the chosen one has an orange
/// edge. The posters' sizes and corners show live above their settings.

const _orange = Color(0xFFFF6A3D);

/// The looks side by side, each a small phone; tapped to choose it.
class LookCards extends StatelessWidget {
  final List<(String id, String name, Widget phone)> looks;
  final String chosen;
  final void Function(String id) pick;
  const LookCards({super.key, required this.looks, required this.chosen, required this.pick});

  @override
  Widget build(BuildContext context) => SizedBox(
        height: 300,
        child: ListView.separated(
          scrollDirection: Axis.horizontal,
          padding: const EdgeInsets.symmetric(horizontal: 4, vertical: 6),
          itemCount: looks.length,
          separatorBuilder: (_, __) => const SizedBox(width: 14),
          itemBuilder: (c, k) {
            final (id, name, phone) = looks[k];
            final on = id == chosen;
            return GestureDetector(
              onTap: () => pick(id),
              child: Column(children: [
                AnimatedContainer(
                  duration: const Duration(milliseconds: 200),
                  width: 136,
                  height: 250,
                  padding: const EdgeInsets.all(4),
                  decoration: BoxDecoration(
                    borderRadius: BorderRadius.circular(24),
                    border: Border.all(color: on ? _orange : Colors.white12, width: on ? 3 : 1),
                    boxShadow: on ? [BoxShadow(color: _orange.withValues(alpha: 0.35), blurRadius: 16)] : null,
                  ),
                  child: ClipRRect(
                    borderRadius: BorderRadius.circular(19),
                    child: IgnorePointer(
                      child: FittedBox(fit: BoxFit.cover, alignment: Alignment.topCenter, child: SizedBox(width: 360, height: 662, child: phone)),
                    ),
                  ),
                ),
                const SizedBox(height: 8),
                Row(mainAxisSize: MainAxisSize.min, children: [
                  if (on) ...[const Icon(Icons.check_circle_rounded, color: _orange, size: 16), const SizedBox(width: 4)],
                  Text(name, style: TextStyle(fontWeight: FontWeight.w800, color: on ? _orange : Colors.white)),
                ]),
              ]),
            );
          },
        ),
      );
}

// ---- what the small phones are drawn from: your own films and today's games ----

List<Progress> get _going => Store.i.going.take(4).toList();
List<Game> get _games {
  final l = Sports.i.today.where((g) => g.homeId.isNotEmpty).toList()..sort((a, b) => (a.live ? 0 : 1) - (b.live ? 0 : 1));
  return l.take(4).toList();
}

Widget _pic(String url, {double? w, double? h, double r = 10}) => ClipRRect(
      borderRadius: BorderRadius.circular(r),
      child: Container(
        width: w,
        height: h,
        color: const Color(0xFF26262C),
        child: url.isEmpty ? null : netImage(url, fit: BoxFit.cover, errorBuilder: (_, __, ___) => const SizedBox()),
      ),
    );

Widget _title(String t) => Padding(
      padding: const EdgeInsets.fromLTRB(16, 18, 16, 8),
      child: Text(t, style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w800)),
    );

Widget _bar() => Padding(
      padding: const EdgeInsets.fromLTRB(14, 0, 14, 14),
      child: Container(
        height: 56,
        decoration: BoxDecoration(color: const Color(0xFF1A1A1C), borderRadius: BorderRadius.circular(28), border: Border.all(color: Colors.white12)),
        child: const Row(mainAxisAlignment: MainAxisAlignment.spaceEvenly, children: [
          Icon(Icons.home_rounded, color: _orange),
          Icon(Icons.sports_soccer_outlined, color: Colors.white70),
          Icon(Icons.theaters_outlined, color: Colors.white70),
          Icon(Icons.connected_tv_outlined, color: Colors.white70),
        ]),
      ),
    );

Widget _phone(List<Widget> children) => Container(
      color: Ink2.bg,
      child: Column(children: [
        const SizedBox(height: 30),
        Expanded(child: ClipRect(child: OverflowBox(alignment: Alignment.topCenter, maxHeight: double.infinity, child: Column(children: children)))),
        _bar(),
      ]),
    );

Widget _gameCard(Game g, {double w = 300}) => Container(
      width: w,
      padding: const EdgeInsets.all(12),
      decoration: BoxDecoration(color: const Color(0xFF151A24), borderRadius: BorderRadius.circular(14), border: Border.all(color: Colors.white10)),
      child: Row(children: [
        Expanded(
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            for (final (logo, name, score) in [(g.homeLogo, g.home, g.homeScore), (g.awayLogo, g.away, g.awayScore)])
              Padding(
                padding: const EdgeInsets.symmetric(vertical: 4),
                child: Row(children: [
                  _pic(logo, w: 22, h: 22, r: 4),
                  const SizedBox(width: 8),
                  Expanded(child: Text(name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w700))),
                  Text(score, style: const TextStyle(fontWeight: FontWeight.w900, fontSize: 17)),
                ]),
              ),
          ]),
        ),
        const SizedBox(width: 10),
        Text(g.live ? 'LIVE' : g.clock, style: TextStyle(color: g.live ? const Color(0xFFFF4D57) : Colors.white60, fontWeight: FontWeight.w800, fontSize: 12)),
      ]),
    );

Widget _goingRow() => SizedBox(
      height: 96,
      child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 14), children: [
        for (final p in _going) Padding(padding: const EdgeInsets.only(right: 8), child: _pic(p.poster, w: 160, h: 90)),
        if (_going.isEmpty) for (var k = 0; k < 3; k++) Padding(padding: const EdgeInsets.only(right: 8), child: _pic('', w: 160, h: 90)),
      ]),
    );

Widget _posterRow() => SizedBox(
      height: 150,
      child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 14), children: [
        for (var k = 0; k < 5; k++)
          Padding(padding: const EdgeInsets.only(right: 8), child: _pic(k < _going.length ? _going[k].poster : '', w: 100, h: 150, r: Looks.i.corners)),
      ]),
    );

/// Home, Hub: greeting, a game large, then the rows.
Widget homeHubPhone() {
  final gs = _games;
  return _phone([
    const Padding(
      padding: EdgeInsets.fromLTRB(16, 6, 16, 10),
      child: Row(children: [
        Text('Home', style: TextStyle(fontSize: 30, fontWeight: FontWeight.w900)),
        Spacer(),
        CircleAvatar(radius: 16, backgroundColor: _orange),
      ]),
    ),
    Container(
      margin: const EdgeInsets.symmetric(horizontal: 14),
      height: 170,
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(18),
        gradient: const LinearGradient(colors: [Color(0xFF2A3350), Color(0xFF15192A)]),
      ),
      child: gs.isEmpty
          ? null
          : Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(gs.first.league, style: const TextStyle(color: Colors.white70, fontWeight: FontWeight.w700)),
              const Spacer(),
              Text('${gs.first.home} vs ${gs.first.away}', maxLines: 2, style: const TextStyle(fontSize: 20, fontWeight: FontWeight.w900)),
              const SizedBox(height: 10),
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 8),
                decoration: BoxDecoration(color: _orange, borderRadius: BorderRadius.circular(20)),
                child: const Text('Watch live', style: TextStyle(fontWeight: FontWeight.w800)),
              ),
            ]),
    ),
    _title('Continue Watching'),
    _goingRow(),
    _title('Live Sports Now'),
    SizedBox(
      height: 92,
      child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 14), children: [
        for (final g in gs) Padding(padding: const EdgeInsets.only(right: 8), child: _gameCard(g, w: 280)),
      ]),
    ),
    _title('Trending Movies'),
    _posterRow(),
  ]);
}

/// Home, Classic: a title large, then rows of posters.
Widget homeClassicPhone() => _phone([
      Stack(children: [
        _pic(_going.isEmpty ? '' : _going.first.poster, w: 360, h: 300, r: 0),
        Positioned.fill(
          child: DecoratedBox(
            decoration: BoxDecoration(gradient: LinearGradient(begin: Alignment.topCenter, end: Alignment.bottomCenter, colors: [Colors.transparent, Ink2.bg])),
          ),
        ),
        Positioned(
          left: 16,
          bottom: 16,
          child: Row(children: [
            Container(
              padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 9),
              decoration: BoxDecoration(color: Colors.white, borderRadius: BorderRadius.circular(22)),
              child: const Text('▶  Play', style: TextStyle(color: Colors.black, fontWeight: FontWeight.w800)),
            ),
          ]),
        ),
      ]),
      _title('Continue watching'),
      _goingRow(),
      _title('Your teams'),
      SizedBox(
        height: 92,
        child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 14), children: [
          for (final g in _games) Padding(padding: const EdgeInsets.only(right: 8), child: _gameCard(g, w: 280)),
        ]),
      ),
      _title('Top 10 movies'),
      _posterRow(),
    ]);

/// Sports as cards, as a list of scores, or as a board.
Widget sportsPhone(String style) {
  final gs = _games;
  Widget bigCard(Game g) => Container(
        margin: const EdgeInsets.fromLTRB(14, 0, 14, 12),
        padding: const EdgeInsets.all(16),
        height: 160,
        decoration: BoxDecoration(borderRadius: BorderRadius.circular(18), gradient: const LinearGradient(colors: [Color(0xFF5A1D1D), Color(0xFF1D2A5A)])),
        child: Row(children: [
          Expanded(child: Column(mainAxisAlignment: MainAxisAlignment.center, children: [_pic(g.homeLogo, w: 54, h: 54, r: 6), const SizedBox(height: 6), Text(g.home, maxLines: 1, overflow: TextOverflow.ellipsis)])),
          Text('${g.homeScore}  ${g.awayScore}', style: const TextStyle(fontSize: 32, fontWeight: FontWeight.w900)),
          Expanded(child: Column(mainAxisAlignment: MainAxisAlignment.center, children: [_pic(g.awayLogo, w: 54, h: 54, r: 6), const SizedBox(height: 6), Text(g.away, maxLines: 1, overflow: TextOverflow.ellipsis)])),
        ]),
      );
  Widget row(Game g) => Padding(padding: const EdgeInsets.fromLTRB(14, 0, 14, 8), child: _gameCard(g, w: 332));
  return _phone([
    const Padding(
      padding: EdgeInsets.fromLTRB(16, 6, 16, 12),
      child: Align(alignment: Alignment.centerLeft, child: Text('Sports', style: TextStyle(fontSize: 30, fontWeight: FontWeight.w900))),
    ),
    if (style == 'cards') ...[for (final g in gs.take(3)) bigCard(g)],
    if (style == 'list') ...[for (final g in gs) row(g), for (final g in gs) row(g)],
    // as the board is now: the day's large game, then the games in rows (the owner, 2026-12-13: it didn't look
    // like his)
    if (style == 'board') ...[
      const Padding(
        padding: EdgeInsets.fromLTRB(16, 0, 16, 8),
        child: Align(alignment: Alignment.centerLeft, child: Text('THE DAY\'S GAMES', style: TextStyle(color: Colors.white54, fontSize: 12, fontWeight: FontWeight.w800, letterSpacing: 1.2))),
      ),
      if (gs.isNotEmpty) boardHero(gs.first),
      for (final g in gs.skip(1)) row(g),
    ],
  ]);
}

Widget boardHero(Game g) => Container(
      margin: const EdgeInsets.fromLTRB(14, 0, 14, 14),
      padding: const EdgeInsets.fromLTRB(16, 14, 16, 14),
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(20),
        border: Border.all(color: Colors.white12),
        gradient: const LinearGradient(colors: [Color(0xFF14204A), Color(0xFF1B2E26)]),
      ),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Row(children: [
          _pic(g.leagueLogo, w: 22, h: 22, r: 4),
          const SizedBox(width: 8),
          Text('${g.league} · ${g.live ? 'LIVE' : g.clock}', style: const TextStyle(color: Colors.white70, fontWeight: FontWeight.w700, fontSize: 13)),
        ]),
        const SizedBox(height: 14),
        Row(children: [
          Expanded(child: Column(children: [_pic(g.homeLogo, w: 46, h: 46, r: 6), const SizedBox(height: 6), Text(g.home, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w800))])),
          Text(g.homeScore, style: const TextStyle(fontSize: 34, fontWeight: FontWeight.w900)),
          Container(
            margin: const EdgeInsets.symmetric(horizontal: 10),
            padding: const EdgeInsets.all(6),
            decoration: BoxDecoration(shape: BoxShape.circle, border: Border.all(color: Colors.white24)),
            child: const Text('vs', style: TextStyle(fontSize: 11, color: Colors.white60)),
          ),
          Text(g.awayScore, style: const TextStyle(fontSize: 34, fontWeight: FontWeight.w900, color: Colors.white70)),
          Expanded(child: Column(children: [_pic(g.awayLogo, w: 46, h: 46, r: 6), const SizedBox(height: 6), Text(g.away, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w800))])),
        ]),
        const SizedBox(height: 14),
        Container(
          padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 11),
          decoration: BoxDecoration(color: _orange, borderRadius: BorderRadius.circular(14)),
          child: const Row(children: [
            Icon(Icons.play_arrow_rounded, size: 20),
            SizedBox(width: 6),
            Text('SEE THE GAME', style: TextStyle(fontWeight: FontWeight.w900, letterSpacing: 1)),
          ]),
        ),
      ]),
    );

/// The posters as they'll be, live above their settings: Continue watching and one row, at their real size.
class PostersLive extends StatelessWidget {
  const PostersLive({super.key});
  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: Looks.i,
        builder: (context, _) {
          final going = Store.i.going.take(6).toList();
          return Container(
            decoration: BoxDecoration(color: Ink2.bg, borderRadius: BorderRadius.circular(18), border: Border.all(color: Colors.white12)),
            clipBehavior: Clip.antiAlias,
            child: IgnorePointer(
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                const Padding(
                  padding: EdgeInsets.fromLTRB(14, 12, 14, 2),
                  child: Row(children: [
                    Icon(Icons.visibility_rounded, size: 16, color: _orange),
                    SizedBox(width: 6),
                    Text('PREVIEW', style: TextStyle(color: _orange, fontSize: 12, fontWeight: FontWeight.w800, letterSpacing: 1)),
                  ]),
                ),
                if (going.isNotEmpty) ...[
                  const Padding(padding: EdgeInsets.fromLTRB(14, 6, 14, 6), child: Text('Continue watching', style: TextStyle(fontWeight: FontWeight.w800))),
                  SizedBox(
                    height: Looks.i.cwRowH,
                    child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 8), children: [
                      for (final p in going) continueCard(context, p, () {}),
                    ]),
                  ),
                ],
                const Padding(padding: EdgeInsets.fromLTRB(14, 6, 14, 6), child: Text('A row of posters', style: TextStyle(fontWeight: FontWeight.w800))),
                SizedBox(
                  height: Looks.i.rowH,
                  child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 10), children: [
                    for (final p in going)
                      PosterCard(Preview({'id': p.metaId, 'type': p.type, 'name': p.name, 'poster': p.poster, 'releaseInfo': ''}), sub: '', onTap: () {}),
                  ]),
                ),
                const SizedBox(height: 10),
              ]),
            ),
          );
        },
      );
}
