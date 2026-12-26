import 'package:flutter/material.dart';

import 'addons.dart' show Preview;
import 'home_stadium.dart' show StadiumSlide;
import 'home.dart' show PosterCard, continueCard;
import 'looks.dart';
import 'live_look.dart' show ChannelCard, ChannelLine, CountryCard, CountryChip, CountryCircle;
import 'livetv.dart' show Live, Channel, flagUrl, countryName;
import 'net_image.dart';
import 'sports_brain.dart' show Game;
import 'sports.dart' show Sports;
import 'sports_board.dart' show teamColor, fadeOf;
import 'sports_board_cards.dart' show LiveCard;
import 'sports_board_live.dart' show LiveBubble, HubCard;
import 'prefs.dart' show AppPrefs;
import 'store.dart';
import 'ui.dart';

/// Seeing a look before choosing it (the owner, 2026-12-13: as the TV shows how Home will look). Each choice is a
/// small phone with that look drawn in it, from your own films and today's games; the chosen one has an orange
/// edge. The posters' sizes and corners show live above their settings.

Color get _orange => Ink2.accent;

/// The looks side by side, each a small phone; tapped to choose it.
class LookCards extends StatelessWidget {
  final List<(String id, String name, Widget phone)> looks;
  final String chosen;
  final void Function(String id) pick;
  const LookCards({super.key, required this.looks, required this.chosen, required this.pick});

  @override
  Widget build(BuildContext context) => SizedBox(
        height: 300,
        // all of them built (two or three): each choice is always there to tap
        child: SingleChildScrollView(
          scrollDirection: Axis.horizontal,
          padding: const EdgeInsets.symmetric(horizontal: 4, vertical: 6),
          child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [for (var k = 0; k < looks.length; k++) ...[if (k > 0) const SizedBox(width: 14), Builder(builder: (c) {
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
                  if (on) ...[Icon(Icons.check_circle_rounded, color: _orange, size: 16), const SizedBox(width: 4)],
                  Text(name, style: TextStyle(fontWeight: FontWeight.w700, color: on ? _orange : Colors.white)),
                ]),
              ]),
            );
          })]]),
        ),
      );
}

// ---- what the small phones are drawn from: your own films and today's games ----

List<Progress> get _going => Store.i.going.take(4).toList();
List<Game> get _games {
  final l = Sports.i.today.where((g) => g.homeId.isNotEmpty).toList()..sort((a, b) => (a.live ? 0 : 1) - (b.live ? 0 : 1));
  return l.take(4).toList();
}

// With nothing of the person's yet (signed out, a first start), the previews draw sample pictures of their own, so
// each choice shows what it looks like (the owner, 2026-12-23: List and Cards were empty, Home dark).
var _sampleAt = 0;
const _samples = [
  [Color(0xFF7B2FF7), Color(0xFFF107A3)],
  [Color(0xFF0F9B8E), Color(0xFF1D2671)],
  [Color(0xFFFF6A3D), Color(0xFF8E2DE2)],
  [Color(0xFF2193B0), Color(0xFF6DD5ED)],
  [Color(0xFFEE0979), Color(0xFFFF6A00)],
  [Color(0xFF11998E), Color(0xFF38EF7D)],
];

Widget _sample() {
  final c = _samples[_sampleAt++ % _samples.length];
  return DecoratedBox(
    decoration: BoxDecoration(gradient: LinearGradient(begin: Alignment.topLeft, end: Alignment.bottomRight, colors: c)),
    child: const Center(child: Icon(Icons.movie_rounded, color: Colors.white38, size: 28)),
  );
}

Widget _pic(String url, {double? w, double? h, double r = 10}) => ClipRRect(
      borderRadius: BorderRadius.circular(r),
      child: Container(
        width: w,
        height: h,
        color: const Color(0xFF26262C),
        child: url.isEmpty ? _sample() : netImage(url, fit: BoxFit.cover, errorBuilder: (_, __, ___) => _sample()),
      ),
    );

/// A sample channel for the Live TV previews, when there's no list yet.
Widget _sampleChannel(int n, bool grid) {
  const names = ['News 24', 'Sports One', 'Cinema', 'Kids', 'Music', 'Docs'];
  const now = ['Morning news', 'Football: live', 'An evening film', 'Cartoons', 'Top 20', 'Wild planet'];
  final c = _samples[n % _samples.length];
  final logo = Container(
    width: grid ? 64 : 44,
    height: grid ? 64 : 44,
    decoration: BoxDecoration(gradient: LinearGradient(colors: c), borderRadius: BorderRadius.circular(10)),
    child: Center(child: Text(names[n][0], style: const TextStyle(fontSize: 20, fontWeight: FontWeight.w800))),
  );
  if (grid) {
    return Container(
      width: 161,
      height: 150,
      padding: const EdgeInsets.all(12),
      decoration: BoxDecoration(color: const Color(0xFF1C1C1F), borderRadius: BorderRadius.circular(16)),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        logo,
        const Spacer(),
        Text(names[n], maxLines: 1, style: const TextStyle(fontWeight: FontWeight.w700)),
        Text(now[n], maxLines: 1, style: const TextStyle(color: Colors.white60, fontSize: 12)),
      ]),
    );
  }
  return Padding(
    padding: const EdgeInsets.fromLTRB(14, 0, 14, 10),
    child: Row(children: [
      logo,
      const SizedBox(width: 12),
      Expanded(
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text(names[n], style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 16)),
          Text(now[n], style: const TextStyle(color: Colors.white60)),
        ]),
      ),
    ]),
  );
}

Widget _chipsRow() => Padding(
      padding: const EdgeInsets.fromLTRB(14, 0, 14, 0),
      child: Row(children: [
        for (final (t, on) in [('All', true), ('Football', false), ('Basketball', false)])
          Container(
            margin: const EdgeInsets.only(right: 8),
            padding: const EdgeInsets.symmetric(horizontal: 13, vertical: 7),
            decoration: BoxDecoration(color: on ? _orange : Colors.transparent, borderRadius: BorderRadius.circular(20), border: on ? null : Border.all(color: Colors.white24)),
            child: Text(t, style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w600)),
          ),
      ]),
    );

Widget _sortHead(List<Game> gs) {
  final live = gs.any((g) => g.live);
  return Padding(
    padding: const EdgeInsets.fromLTRB(16, 12, 12, 9),
    child: Row(children: [
      Expanded(child: Text(live ? 'LIVE NOW' : 'LATER', style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w700, letterSpacing: 1.2))),
      Text('${gs.length} games', style: const TextStyle(fontSize: 12.5, color: Colors.white54)),
      const SizedBox(width: 10),
      Container(
        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
        decoration: BoxDecoration(color: Colors.white.withValues(alpha: 0.07), borderRadius: BorderRadius.circular(14), border: Border.all(color: Colors.white24)),
        child: const Row(mainAxisSize: MainAxisSize.min, children: [
          Icon(Icons.swap_vert_rounded, size: 15),
          SizedBox(width: 4),
          Text('Sort', style: TextStyle(fontSize: 12.5, fontWeight: FontWeight.w600)),
        ]),
      ),
    ]),
  );
}

Widget _boardCard(Game g) {
  Widget side(String name, String logo, String hex, Color fb) => Container(
        height: 50,
        padding: const EdgeInsets.only(left: 10, right: 12),
        decoration: BoxDecoration(gradient: fadeOf(teamColor(hex, fb))),
        child: Row(children: [
          _pic(logo, w: 28, h: 28, r: 4),
          const SizedBox(width: 10),
          Expanded(child: Text(name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700))),
        ]),
      );
  return Container(
    margin: const EdgeInsets.fromLTRB(14, 0, 14, 10),
    decoration: BoxDecoration(color: const Color(0xFF151A2E), borderRadius: BorderRadius.circular(18), border: Border.all(color: Colors.white12)),
    clipBehavior: Clip.antiAlias,
    child: Row(children: [
      Expanded(child: Column(children: [side(g.home, g.homeLogo, g.homeColor, const Color(0xFF2A3350)), side(g.away, g.awayLogo, g.awayColor, const Color(0xFF4A2440))])),
      SizedBox(
        width: 112,
        child: Padding(
          padding: const EdgeInsets.fromLTRB(10, 8, 6, 8),
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Row(children: [
              _pic(g.leagueLogo, w: 20, h: 20, r: 3),
              const SizedBox(width: 5),
              Expanded(child: Text(g.league, maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 9, color: Colors.white54, fontWeight: FontWeight.w600))),
            ]),
            const SizedBox(height: 8),
            Text(g.live ? 'LIVE' : g.clock, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 14, fontWeight: FontWeight.w700)),
          ]),
        ),
      ),
    ]),
  );
}

Widget _title(String t) => Padding(
      padding: const EdgeInsets.fromLTRB(16, 18, 16, 8),
      child: Text(t, style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w700)),
    );

Widget _bar() => Padding(
      padding: const EdgeInsets.fromLTRB(14, 0, 14, 14),
      child: Container(
        height: 56,
        decoration: BoxDecoration(color: const Color(0xFF1A1A1C), borderRadius: BorderRadius.circular(28), border: Border.all(color: Colors.white12)),
        child: Row(mainAxisAlignment: MainAxisAlignment.spaceEvenly, children: [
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
                  Expanded(child: Text(name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w600))),
                  Text(score, style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 17)),
                ]),
              ),
          ]),
        ),
        const SizedBox(width: 10),
        Text(g.live ? 'LIVE' : g.clock, style: TextStyle(color: g.live ? const Color(0xFFFF4D57) : Colors.white60, fontWeight: FontWeight.w700, fontSize: 12)),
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
    Padding(
      padding: EdgeInsets.fromLTRB(16, 6, 16, 10),
      child: Row(children: [
        Text('Home', style: TextStyle(fontSize: 30, fontWeight: FontWeight.w800)),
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
          // a sample game when there are none yet (signed out, a first start)
          ? Align(
              alignment: Alignment.bottomLeft,
              child: FittedBox(
                fit: BoxFit.scaleDown,
                alignment: Alignment.bottomLeft,
                child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
                  const Text('LIVE', style: TextStyle(color: Colors.white70, fontWeight: FontWeight.w600)),
                  const SizedBox(height: 30),
                  const Text('Home team vs Away team', style: TextStyle(fontSize: 20, fontWeight: FontWeight.w800)),
                  const SizedBox(height: 10),
                  Container(
                    padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 8),
                    decoration: BoxDecoration(color: _orange, borderRadius: BorderRadius.circular(20)),
                    child: const Text('Watch live', style: TextStyle(fontWeight: FontWeight.w700)),
                  ),
                ]),
              ),
            )
          : Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(gs.first.league, style: const TextStyle(color: Colors.white70, fontWeight: FontWeight.w600)),
              const Spacer(),
              Text('${gs.first.home} vs ${gs.first.away}', maxLines: 2, style: const TextStyle(fontSize: 20, fontWeight: FontWeight.w800)),
              const SizedBox(height: 10),
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 8),
                decoration: BoxDecoration(color: _orange, borderRadius: BorderRadius.circular(20)),
                child: const Text('Watch live', style: TextStyle(fontWeight: FontWeight.w700)),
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
/// Home's Cine look, small: a film large at the top with its name, Watch now; then the rows.
Widget homeCinePhone() => _phone([
      Stack(children: [
        _pic(_going.isEmpty ? '' : _going.first.poster, w: 360, h: 380, r: 0),
        Positioned.fill(
          child: DecoratedBox(
            decoration: BoxDecoration(gradient: LinearGradient(begin: Alignment.topCenter, end: Alignment.bottomCenter, colors: [Colors.transparent, Ink2.bg])),
          ),
        ),
        const Positioned(left: 16, top: 10, child: Text('Lumen', style: TextStyle(fontSize: 24, fontWeight: FontWeight.w800))),
        Positioned(
          left: 0,
          right: 0,
          bottom: 18,
          child: Center(
            child: Container(
              padding: const EdgeInsets.symmetric(horizontal: 22, vertical: 10),
              decoration: BoxDecoration(color: Colors.white, borderRadius: BorderRadius.circular(24)),
              child: const Text('▶  Watch now', style: TextStyle(color: Colors.black, fontWeight: FontWeight.w700)),
            ),
          ),
        ),
      ]),
      _title('Continue watching'),
      _goingRow(),
    ]);

/// Home's Stadium look, small: a game of today's, large.
Widget homeStadiumPhone() => _phone([
      if (_games.isEmpty) const SizedBox(height: 470) else SizedBox(height: 470, child: StadiumSlide(_games.first, mine: false, open: () {})),
      _title('Continue watching'),
      _goingRow(),
    ]);

/// Home's Mix look, small: a game, and the film that comes after it.
Widget homeMixPhone() => _phone([
      if (_games.isEmpty) const SizedBox(height: 350) else SizedBox(height: 350, child: StadiumSlide(_games.first, mine: false, open: () {})),
      _pic(_going.isEmpty ? '' : _going.first.poster, w: 360, h: 230, r: 0),
      _title('Continue watching'),
      _goingRow(),
    ]);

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
              child: const Text('▶  Play', style: TextStyle(color: Colors.black, fontWeight: FontWeight.w700)),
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

/// Sports as cards, as a list of scores, or as a board: each drawn as that page is, its top too (the owner,
/// 2026-12-13: two of them didn't look like his).
Widget sportsPhone(String style) {
  final gs = _games;
  Widget icon(IconData i, {bool orange = false}) => Container(
        width: 40,
        height: 40,
        margin: const EdgeInsets.only(left: 6),
        decoration: BoxDecoration(shape: BoxShape.circle, color: orange ? _orange : Colors.transparent, border: orange ? null : Border.all(color: Colors.white24)),
        child: Icon(i, size: 20),
      );
  Widget days() => const Padding(
        padding: EdgeInsets.fromLTRB(16, 12, 16, 8),
        child: Row(children: [
          Text('Yesterday', style: TextStyle(color: Colors.white38, fontSize: 17, fontWeight: FontWeight.w600)),
          SizedBox(width: 26),
          Text('Today', style: TextStyle(fontSize: 19, fontWeight: FontWeight.w800)),
          SizedBox(width: 26),
          Text('Tomorrow', style: TextStyle(color: Colors.white38, fontSize: 17, fontWeight: FontWeight.w600)),
        ]),
      );
  Widget sportPills({bool orangeAll = false}) => Padding(
        padding: const EdgeInsets.fromLTRB(14, 4, 14, 0),
        child: Row(children: [
          Container(
            padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 9),
            decoration: BoxDecoration(color: orangeAll ? _orange : const Color(0xFF262B38), borderRadius: BorderRadius.circular(22)),
            child: const Text('All', style: TextStyle(fontWeight: FontWeight.w700)),
          ),
          for (final i in [Icons.sports_soccer_rounded, Icons.sports_football_rounded, Icons.sports_basketball_rounded])
            Container(
              margin: const EdgeInsets.only(left: 8),
              width: 44,
              height: 38,
              decoration: BoxDecoration(color: orangeAll ? const Color(0xFF1C1C1F) : Colors.transparent, borderRadius: BorderRadius.circular(20)),
              child: Icon(i, size: 20, color: Colors.white70),
            ),
        ]),
      );
  Widget top(List<Widget> keys) => Padding(
        padding: const EdgeInsets.fromLTRB(16, 4, 12, 8),
        child: Row(children: [const Text('Sports', style: TextStyle(fontSize: 30, fontWeight: FontWeight.w800)), const Spacer(), ...keys]),
      );
  // cards: a large card per game, its two colours meeting on a slant
  Widget card(Game g) {
    final a = teamColor(g.homeColor, const Color(0xFF2A2F3A)), b = teamColor(g.awayColor, const Color(0xFF7A1424));
    final played = g.state != 'pre' && g.homeScore.isNotEmpty;
    return Container(
      width: 300,
      margin: const EdgeInsets.only(right: 12),
      decoration: BoxDecoration(color: const Color(0xFF16161A), borderRadius: BorderRadius.circular(20)),
      clipBehavior: Clip.antiAlias,
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        SizedBox(
          height: 120,
          child: Stack(children: [
            Positioned.fill(child: Container(color: a)),
            Positioned.fill(child: ClipPath(clipper: _Slant(), child: Container(color: b))),
            Positioned(
              left: 12,
              top: 10,
              child: Container(
                padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 5),
                decoration: BoxDecoration(color: Colors.black54, borderRadius: BorderRadius.circular(14)),
                child: Text(g.live ? 'LIVE' : (played ? 'FT' : g.clock), style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 12)),
              ),
            ),
            Positioned.fill(
              top: 30,
              child: Row(mainAxisAlignment: MainAxisAlignment.spaceEvenly, children: [
                _pic(g.homeLogo, w: 54, h: 54, r: 6),
                if (played) Text('${g.homeScore}–${g.awayScore}', style: const TextStyle(fontSize: 30, fontWeight: FontWeight.w800)),
                _pic(g.awayLogo, w: 54, h: 54, r: 6),
              ]),
            ),
          ]),
        ),
        Padding(
          padding: const EdgeInsets.fromLTRB(14, 12, 14, 16),
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text('${g.home} vs ${g.away}', maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 16)),
            const SizedBox(height: 4),
            Text(g.league, style: const TextStyle(color: Colors.white60)),
          ]),
        ),
      ]),
    );
  }

  // the scores list: games under their competition, the score between the two crests
  Widget line(Game g) => Container(
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 14),
        decoration: const BoxDecoration(border: Border(top: BorderSide(color: Colors.white10))),
        child: Row(children: [
          Container(
            padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
            decoration: BoxDecoration(color: Colors.white10, borderRadius: BorderRadius.circular(10)),
            child: Text(g.live ? 'LIVE' : (g.state == 'post' ? 'FT' : g.clock), style: const TextStyle(fontSize: 11, color: Colors.white60, fontWeight: FontWeight.w700)),
          ),
          Expanded(child: Text(g.home, textAlign: TextAlign.right, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 14))),
          const SizedBox(width: 6),
          _pic(g.homeLogo, w: 24, h: 24, r: 4),
          SizedBox(width: 62, child: Text('${g.homeScore} - ${g.awayScore}', textAlign: TextAlign.center, style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 16))),
          _pic(g.awayLogo, w: 24, h: 24, r: 4),
          const SizedBox(width: 6),
          Expanded(child: Text(g.away, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 14))),
        ]),
      );
  Widget group(String name, IconData mark, List<Game> l) => Container(
        margin: const EdgeInsets.fromLTRB(12, 0, 12, 12),
        decoration: BoxDecoration(color: const Color(0xFF1B1C20), borderRadius: BorderRadius.circular(18)),
        clipBehavior: Clip.antiAlias,
        child: Column(children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(14, 12, 14, 12),
            child: Row(children: [
              CircleAvatar(radius: 14, backgroundColor: Colors.white12, child: Icon(mark, size: 15)),
              const SizedBox(width: 10),
              Expanded(child: Text(name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 16))),
              const Icon(Icons.expand_less_rounded, color: Colors.white54),
            ]),
          ),
          for (final g in l) line(g),
        ]),
      );
  Widget row(Game g) => Padding(padding: const EdgeInsets.fromLTRB(14, 0, 14, 8), child: _gameCard(g, w: 332));

  return _phone([
    if (style == 'cards') ...[
      top([icon(Icons.grid_view_rounded, orange: true), icon(Icons.search_rounded), icon(Icons.refresh_rounded), icon(Icons.tune_rounded)]),
      sportPills(),
      days(),
      const Padding(
        padding: EdgeInsets.fromLTRB(16, 10, 16, 10),
        child: Align(alignment: Alignment.centerLeft, child: Text('Your teams', style: TextStyle(fontSize: 21, fontWeight: FontWeight.w800))),
      ),
      SizedBox(height: 196, child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.only(left: 14), children: [for (final g in gs.take(2)) card(g)])),
      if (gs.isNotEmpty) ...[
        Padding(
          padding: const EdgeInsets.fromLTRB(16, 14, 16, 10),
          child: Align(alignment: Alignment.centerLeft, child: Text(gs.last.league, style: const TextStyle(fontSize: 21, fontWeight: FontWeight.w800))),
        ),
        SizedBox(height: 196, child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.only(left: 14), children: [for (final g in gs.reversed.take(2)) card(g)])),
      ],
    ],
    if (style == 'list') ...[
      top([
        Container(
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 7),
          decoration: BoxDecoration(color: const Color(0xFF1C1C1F), borderRadius: BorderRadius.circular(20)),
          child: Row(children: [
            Text('Score', style: TextStyle(fontWeight: FontWeight.w700)),
            SizedBox(width: 6),
            Icon(Icons.toggle_on_rounded, color: _orange, size: 30),
          ]),
        ),
        const SizedBox(width: 6),
        Container(
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 9),
          decoration: BoxDecoration(color: const Color(0xFF1C1C1F), borderRadius: BorderRadius.circular(20)),
          child: const Text('● Live', style: TextStyle(fontWeight: FontWeight.w700)),
        ),
        icon(Icons.tune_rounded),
      ]),
      sportPills(orangeAll: true),
      days(),
      if (gs.isNotEmpty) group('Your teams', Icons.star_rounded, gs.take(1).toList()),
      if (gs.length > 1) group(gs[1].league, Icons.flag_rounded, gs.skip(1).toList()),
    ],
    if (style == 'featured' || style == 'hub' || style == 'livecards') ...[
      top([
        Container(
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 9),
          decoration: BoxDecoration(borderRadius: BorderRadius.circular(20), border: Border.all(color: Colors.white24)),
          child: const Text('VPN', style: TextStyle(fontWeight: FontWeight.w700)),
        ),
        icon(Icons.grid_view_rounded, orange: true),
        icon(Icons.refresh_rounded),
        icon(Icons.search_rounded),
      ]),
      days(),
      // Featured: the game that matters most large, then rows
      if (style == 'featured') ...[
        if (gs.isNotEmpty) boardHero(gs.first),
        for (final g in gs.skip(1)) row(g),
      ],
      // Live hub and Live cards: the real cards, so the preview looks like the page (the owner, 2026-12-14)
      if (style == 'hub') ...[
        SizedBox(
          height: 120,
          child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 10), children: [
            for (var k = 0; k < gs.length; k++) Padding(padding: const EdgeInsets.symmetric(horizontal: 4), child: LiveBubble(gs[k], mark: k == 0, open: () {})),
          ]),
        ),
        _chipsRow(),
        _sortHead(gs),
        for (final g in gs.take(3)) HubCard(g, open: () {}),
      ],
      if (style == 'livecards') ...[
        _chipsRow(),
        const SizedBox(height: 6),
        _sortHead(gs),
        for (final g in [...gs, ...gs].take(4)) LiveCard(g, open: () {}),
      ],
    ],
    // Board: as the page (the owner, 2026-12-14): All Events and Tables, the days, the sports, the league list, then
    // each game two coloured rows with the competition and its time beside them
    if (style == 'board') ...[
      top([
        Container(
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 9),
          decoration: BoxDecoration(borderRadius: BorderRadius.circular(20), border: Border.all(color: Colors.white24)),
          child: const Text('VPN', style: TextStyle(fontWeight: FontWeight.w700)),
        ),
        icon(Icons.grid_view_rounded, orange: true),
        icon(Icons.search_rounded),
      ]),
      Padding(
        padding: const EdgeInsets.fromLTRB(14, 2, 14, 0),
        child: Row(children: [
          for (final (t, i, on) in [('All Events', Icons.calendar_today_rounded, true), ('Tables', Icons.emoji_events_outlined, false)])
            Container(
              margin: const EdgeInsets.only(right: 8),
              padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 9),
              decoration: BoxDecoration(color: on ? _orange : Colors.transparent, borderRadius: BorderRadius.circular(22), border: on ? null : Border.all(color: Colors.white24)),
              child: Row(children: [Icon(i, size: 16), const SizedBox(width: 6), Text(t, style: const TextStyle(fontWeight: FontWeight.w700))]),
            ),
        ]),
      ),
      Padding(
        padding: const EdgeInsets.fromLTRB(16, 10, 16, 6),
        child: Row(children: [
          const Text('Yesterday', style: TextStyle(color: Colors.white54, fontSize: 15, fontWeight: FontWeight.w600)),
          const SizedBox(width: 14),
          Container(
            padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 5),
            decoration: BoxDecoration(borderRadius: BorderRadius.circular(18), border: Border.all(color: _orange, width: 2)),
            child: const Text('Today', style: TextStyle(fontSize: 15, fontWeight: FontWeight.w700)),
          ),
          const SizedBox(width: 14),
          const Text('Tomorrow', style: TextStyle(color: Colors.white54, fontSize: 15, fontWeight: FontWeight.w600)),
        ]),
      ),
      _chipsRow(),
      Container(
        margin: const EdgeInsets.fromLTRB(14, 10, 14, 0),
        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 11),
        decoration: BoxDecoration(color: Colors.white.withValues(alpha: 0.06), borderRadius: BorderRadius.circular(14), border: Border.all(color: Colors.white24)),
        child: const Row(children: [
          Expanded(child: Text('Showing 10 leagues', style: TextStyle(color: Colors.white60, fontSize: 13))),
          Text('Edit League List ›', style: TextStyle(color: Color(0xFF4FA3FF), fontWeight: FontWeight.w700, fontSize: 13)),
        ]),
      ),
      _sortHead(gs),
      for (final g in gs.take(3)) _boardCard(g),
    ],
  ]);
}

class _Slant extends CustomClipper<Path> {
  @override
  Path getClip(Size s) => Path()
    ..moveTo(s.width * 0.6, 0)
    ..lineTo(s.width, 0)
    ..lineTo(s.width, s.height)
    ..lineTo(s.width * 0.42, s.height)
    ..close();
  @override
  bool shouldReclip(_) => false;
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
          Text('${g.league} · ${g.live ? 'LIVE' : g.clock}', style: const TextStyle(color: Colors.white70, fontWeight: FontWeight.w600, fontSize: 13)),
        ]),
        const SizedBox(height: 14),
        Row(children: [
          Expanded(child: Column(children: [_pic(g.homeLogo, w: 46, h: 46, r: 6), const SizedBox(height: 6), Text(g.home, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w700))])),
          Text(g.homeScore, style: const TextStyle(fontSize: 34, fontWeight: FontWeight.w800)),
          Container(
            margin: const EdgeInsets.symmetric(horizontal: 10),
            padding: const EdgeInsets.all(6),
            decoration: BoxDecoration(shape: BoxShape.circle, border: Border.all(color: Colors.white24)),
            child: const Text('vs', style: TextStyle(fontSize: 11, color: Colors.white60)),
          ),
          Text(g.awayScore, style: const TextStyle(fontSize: 34, fontWeight: FontWeight.w800, color: Colors.white70)),
          Expanded(child: Column(children: [_pic(g.awayLogo, w: 46, h: 46, r: 6), const SizedBox(height: 6), Text(g.away, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w700))])),
        ]),
        const SizedBox(height: 14),
        Container(
          padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 11),
          decoration: BoxDecoration(color: _orange, borderRadius: BorderRadius.circular(14)),
          child: const Row(children: [
            Icon(Icons.play_arrow_rounded, size: 20),
            SizedBox(width: 6),
            Text('SEE THE GAME', style: TextStyle(fontWeight: FontWeight.w800, letterSpacing: 1)),
          ]),
        ),
      ]),
    );

/// Live TV as cards two across, or as a list: drawn with your own channels (the owner, 2026-12-13).
Widget livePhone(bool grid, {String countries = 'tiles'}) {
  final chans = <Channel>[];
  for (final g in Live.i.groups) {
    for (final c in g.channels) {
      if (c.logo.isNotEmpty) chans.add(c);
      if (chans.length >= 8) break;
    }
    if (chans.length >= 8) break;
  }
  return _phone([
    const Padding(
      padding: EdgeInsets.fromLTRB(16, 6, 16, 10),
      child: Align(alignment: Alignment.centerLeft, child: Text('Live TV', style: TextStyle(fontSize: 30, fontWeight: FontWeight.w800))),
    ),
    // the countries as chosen: tiles, pills in two rows, or round flags
    Builder(builder: (_) {
      final by = <String, int>{};
      for (final g in Live.i.groups) {
        by[g.code] = (by[g.code] ?? 0) + g.channels.length;
      }
      final cs = (by.keys.toList()..sort((a, b) => by[b]! - by[a]!)).take(8).toList();
      return Padding(
        padding: const EdgeInsets.fromLTRB(14, 0, 0, 12),
        child: switch (countries) {
          'chips' => Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              for (final half in [0, 1]) ...[
                Row(children: [
                  for (var n = half; n < cs.length; n += 2) CountryChip(flag: flagUrl(cs[n]), name: countryName(cs[n]), count: by[cs[n]]!, on: n == 0, tap: () {}),
                ]),
                const SizedBox(height: 8),
              ],
            ]),
          'circles' => Row(children: [for (var n = 0; n < cs.length; n++) CountryCircle(flag: flagUrl(cs[n]), name: countryName(cs[n]), on: n == 0, tap: () {})]),
          _ => SizedBox(
              height: 92,
              child: Row(children: [
                for (var n = 0; n < cs.length; n++) CountryCard(flag: flagUrl(cs[n]), name: countryName(cs[n]), count: by[cs[n]]!, on: n == 0, tap: () {}),
              ]),
            ),
        },
      );
    }),
    Padding(
      padding: const EdgeInsets.fromLTRB(14, 0, 14, 12),
      child: Wrap(runSpacing: 8, children: [
        for (final (t, on) in [('All', true), ('Sports', false), ('News', false), ('Movies', false)])
          Container(
            margin: const EdgeInsets.only(right: 8),
            padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 8),
            decoration: BoxDecoration(color: on ? _orange : const Color(0xFF1C1C1F), borderRadius: BorderRadius.circular(20)),
            child: Text(t, style: const TextStyle(fontWeight: FontWeight.w600)),
          ),
      ]),
    ),
    if (chans.isEmpty && grid)
      Padding(
        padding: const EdgeInsets.symmetric(horizontal: 14),
        child: Wrap(spacing: 10, runSpacing: 10, children: [for (var n = 0; n < 6; n++) _sampleChannel(n, true)]),
      )
    else if (chans.isEmpty)
      for (var n = 0; n < 6; n++) _sampleChannel(n, false)
    else if (grid)
      Padding(
        padding: const EdgeInsets.symmetric(horizontal: 14),
        child: Wrap(spacing: 10, runSpacing: 10, children: [
          for (final c in chans.take(6)) SizedBox(width: 161, height: 164, child: ChannelCard(c, [c], tap: () {}, hold: () {})),
        ]),
      )
    else
      for (final c in chans) ChannelLine(c, [c], tap: () {}, hold: () {}),
  ]);
}

/// The posters as they'll be, live above their settings: Continue watching and one row, at their real size.
class PostersLive extends StatelessWidget {
  /// Drawn at its real size, then shrunk to about half (Settings → Movies).
  final bool compact;
  const PostersLive({super.key, this.compact = false});

  @override
  Widget build(BuildContext context) => compact
      ? LayoutBuilder(
          builder: (c, box) => ClipRRect(
            borderRadius: BorderRadius.circular(18),
            child: SizedBox(
              width: box.maxWidth,
              child: FittedBox(fit: BoxFit.fitWidth, alignment: Alignment.topLeft, child: SizedBox(width: box.maxWidth / 0.5, child: _full(c))),
            ),
          ),
        )
      : _full(context);

  Widget _full(BuildContext context) => ListenableBuilder(
        listenable: Looks.i,
        builder: (context, _) {
          final going = Store.i.going.take(6).toList();
          return Container(
            decoration: BoxDecoration(color: Ink2.bg, borderRadius: BorderRadius.circular(18), border: Border.all(color: Colors.white12)),
            clipBehavior: Clip.antiAlias,
            child: IgnorePointer(
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Padding(
                  padding: EdgeInsets.fromLTRB(14, 12, 14, 2),
                  child: Row(children: [
                    Icon(Icons.visibility_rounded, size: 16, color: _orange),
                    SizedBox(width: 6),
                    Text('PREVIEW', style: TextStyle(color: _orange, fontSize: 12, fontWeight: FontWeight.w700, letterSpacing: 1)),
                  ]),
                ),
                if (going.isNotEmpty) ...[
                  const Padding(padding: EdgeInsets.fromLTRB(14, 6, 14, 6), child: Text('Continue watching', style: TextStyle(fontWeight: FontWeight.w700))),
                  SizedBox(
                    height: Looks.i.cwRowH,
                    child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 8), children: [
                      for (final p in going) continueCard(context, p, () {}),
                    ]),
                  ),
                ],
                const Padding(padding: EdgeInsets.fromLTRB(14, 6, 14, 6), child: Text('A row of posters', style: TextStyle(fontWeight: FontWeight.w700))),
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


/// Settings → Live TV → Look: the countries and the channels, each seen before choosing (the owner, 2026-12-14: on its
/// own page, so Live TV's settings stay short).
class LiveLookPage extends StatelessWidget {
  const LiveLookPage({super.key});
  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: AppPrefs.i,
        builder: (context, _) {
          final p = AppPrefs.i;
          Widget head(String t, String sub) => Padding(
                padding: const EdgeInsets.fromLTRB(20, 18, 20, 6),
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Text(t, style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w700)),
                  const SizedBox(height: 2),
                  Text(sub, style: const TextStyle(color: Colors.white54, fontSize: 13)),
                ]),
              );
          return Scaffold(
            backgroundColor: Ink2.page,
            appBar: AppBar(backgroundColor: Ink2.bar, title: const Text('Look')),
            body: ListView(padding: const EdgeInsets.only(bottom: 40), children: [
              head('The countries', 'How the countries show above the channels'),
              Padding(
                padding: const EdgeInsets.symmetric(horizontal: 12),
                child: LookCards(
                  looks: [
                    ('tiles', 'Tiles', livePhone(p.liveGrid, countries: 'tiles')),
                    ('chips', 'Pills', livePhone(p.liveGrid, countries: 'chips')),
                    ('circles', 'Round flags', livePhone(p.liveGrid, countries: 'circles')),
                  ],
                  chosen: p.liveCountries,
                  pick: (id) => p.setLiveCountries(id),
                ),
              ),
              head('The channels', 'Large cards with their pictures, or a list'),
              Padding(
                padding: const EdgeInsets.symmetric(horizontal: 12),
                child: LookCards(
                  looks: [
                    ('grid', 'Cards', livePhone(true, countries: p.liveCountries)),
                    ('list', 'List', livePhone(false, countries: p.liveCountries)),
                  ],
                  chosen: p.liveGrid ? 'grid' : 'list',
                  pick: (id) => p.setLiveGrid(id == 'grid'),
                ),
              ),
            ]),
          );
        },
      );
}
