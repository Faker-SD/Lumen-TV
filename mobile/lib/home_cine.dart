import 'dart:async';

import 'package:flutter/material.dart';

import 'addons.dart';
import 'details.dart';
import 'net_image.dart';
import 'profiles.dart';
import 'store.dart';
import 'tmdb_more.dart';
import 'zoom_route.dart';

/// Home's "Cine" look (the owner chose it, 2026-12-18, option A of four): a film large at the top, almost the whole
/// screen, its clean picture with its logo, kind, genres, year and runtime, Watch now and My list, turning by itself;
/// "Lumen" and the profile over it. The rows under it are the Hub's (Continue watching, Live now, Trending, Top 10…).
class CineHero extends StatefulWidget {
  final Future<List<Preview>>? movies;
  const CineHero({required this.movies, super.key});
  @override
  State<CineHero> createState() => _CineHeroState();
}

class _CineHeroState extends State<CineHero> {
  final page = PageController();
  Timer? turn;
  int at = 0;
  int count = 0;

  @override
  void initState() {
    super.initState();
    // on by itself every 8 seconds, but not while the finger is on it
    turn = Timer.periodic(const Duration(seconds: 8), (_) {
      if (!mounted || count < 2 || !page.hasClients) return;
      page.animateToPage((at + 1) % count, duration: const Duration(milliseconds: 600), curve: Curves.easeInOutCubic);
    });
  }

  @override
  void dispose() {
    turn?.cancel();
    page.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final h = (MediaQuery.sizeOf(context).height * 0.66).clamp(460.0, 720.0);
    final top = MediaQuery.paddingOf(context).top;
    return FutureBuilder<List<Preview>>(
      future: widget.movies,
      builder: (context, s) {
        final films = (s.data ?? const <Preview>[]).where((p) => p.id.isNotEmpty).take(6).toList();
        count = films.length;
        return SizedBox(
          height: h,
          child: Stack(children: [
            if (films.isEmpty)
              const Positioned.fill(child: ColoredBox(color: Color(0xFF15161C)))
            else
              PageView.builder(
                controller: page,
                itemCount: films.length,
                onPageChanged: (k) => setState(() => at = k),
                itemBuilder: (c, k) => _Slide(films[k]),
              ),
            // Lumen and the profile, over the picture
            Positioned(
              top: top + 8,
              left: 20,
              right: 20,
              child: Row(children: [
                const Text('Lumen', style: TextStyle(fontSize: 22, fontWeight: FontWeight.w800, letterSpacing: -0.5, shadows: [Shadow(blurRadius: 12, color: Colors.black54)])),
                const Spacer(),
                GestureDetector(onTap: () => showProfiles(context), child: ProfileFace(Profiles.i.me, size: 38)),
              ]),
            ),
            // which one of how many
            if (films.length > 1)
              Positioned(
                left: 0,
                right: 0,
                bottom: 8,
                child: Row(mainAxisAlignment: MainAxisAlignment.center, children: [
                  for (var k = 0; k < films.length; k++)
                    AnimatedContainer(
                      duration: const Duration(milliseconds: 250),
                      margin: const EdgeInsets.symmetric(horizontal: 3),
                      width: k == at ? 18 : 6,
                      height: 4,
                      decoration: BoxDecoration(color: Colors.white.withValues(alpha: k == at ? 1 : 0.35), borderRadius: BorderRadius.circular(2)),
                    ),
                ]),
              ),
          ]),
        );
      },
    );
  }
}

class _Slide extends StatefulWidget {
  final Preview p;
  const _Slide(this.p);
  @override
  State<_Slide> createState() => _SlideState();
}

class _SlideState extends State<_Slide> {
  String pic = '', logo = '';
  bool shown = false;

  @override
  void initState() {
    super.initState();
    final p = widget.p;
    // its clean picture (TMDB's poster with no words, else its still) and its logo, as a film's own page has them
    Ready.pictureFor(p).then((u) {
      if (mounted) setState(() => pic = u);
    });
    tmdbMore(p.id, p.type, name: p.name, year: p.year).then((m) {
      if (mounted) setState(() => logo = (m?.logo ?? '').isNotEmpty ? m!.logo : p.logo);
    });
  }

  @override
  Widget build(BuildContext context) {
    final p = widget.p;
    final src = pic.isNotEmpty ? pic : (p.backdrop.isNotEmpty ? hiRes(p.backdrop, across: true) : hiRes(p.poster));
    final facts = [
      p.type == 'series' ? 'Series' : 'Movie',
      ...p.genres.take(2),
      if (p.year.isNotEmpty) p.year,
    ].join(' · ');
    return GestureDetector(
      onTap: () => Navigator.of(context).push(ZoomRoute(builder: (_) => DetailsPage(p))),
      child: Stack(fit: StackFit.expand, children: [
        const ColoredBox(color: Color(0xFF15161C)),
        if (src.isNotEmpty)
          netImage(src,
              key: ValueKey(src),
              fit: BoxFit.cover,
              alignment: Alignment.topCenter,
              errorBuilder: (_, __, ___) => const SizedBox.shrink(),
              frameBuilder: (c, w, frame, sync) => sync ? w : AnimatedOpacity(opacity: frame == null ? 0 : 1, duration: const Duration(milliseconds: 300), child: w)),
        // dark at the top for Lumen and the profile, and at the foot for the words
        const DecoratedBox(
          decoration: BoxDecoration(
            gradient: LinearGradient(
              begin: Alignment.topCenter,
              end: Alignment.bottomCenter,
              stops: [0, 0.18, 0.5, 1],
              colors: [Color(0x99000000), Color(0x00000000), Color(0x00000000), Color(0xFF0B0B0F)],
            ),
          ),
        ),
        Positioned(
          left: 24,
          right: 24,
          bottom: 30,
          child: Column(mainAxisSize: MainAxisSize.min, children: [
            SizedBox(
              height: 92,
              child: logo.startsWith('http')
                  ? netImage(logo, fit: BoxFit.contain, errorBuilder: (_, __, ___) => _name(p))
                  : _name(p),
            ),
            const SizedBox(height: 12),
            Text(facts, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 13.5, color: Colors.white70, fontWeight: FontWeight.w600)),
            const SizedBox(height: 14),
            ListenableBuilder(
              listenable: Store.i,
              builder: (context, _) {
                final kept = Store.i.kept(p.id);
                return Row(mainAxisSize: MainAxisSize.min, children: [
                  FilledButton.icon(
                    style: FilledButton.styleFrom(
                      backgroundColor: Colors.white,
                      foregroundColor: Colors.black,
                      minimumSize: const Size(0, 48),
                      padding: const EdgeInsets.symmetric(horizontal: 26),
                      shape: const StadiumBorder(),
                      textStyle: const TextStyle(fontSize: 16, fontWeight: FontWeight.w800),
                    ),
                    onPressed: () => Navigator.of(context).push(ZoomRoute(builder: (_) => DetailsPage(p))),
                    icon: const Icon(Icons.play_arrow_rounded, size: 26),
                    label: const Text('Watch now'),
                  ),
                  const SizedBox(width: 10),
                  SizedBox(
                    width: 48,
                    height: 48,
                    child: IconButton(
                      tooltip: kept ? 'In My list' : 'My list',
                      style: IconButton.styleFrom(backgroundColor: Colors.white.withValues(alpha: 0.12), side: const BorderSide(color: Colors.white38)),
                      onPressed: () => Store.i.keep(p.raw, !kept),
                      icon: Icon(kept ? Icons.check_rounded : Icons.add_rounded, color: Colors.white),
                    ),
                  ),
                ]);
              },
            ),
          ]),
        ),
      ]),
    );
  }

  Widget _name(Preview p) => Center(
        child: Text(p.name,
            maxLines: 2,
            textAlign: TextAlign.center,
            overflow: TextOverflow.ellipsis,
            style: const TextStyle(fontSize: 34, height: 1.05, fontWeight: FontWeight.w900, letterSpacing: 1)),
      );
}
