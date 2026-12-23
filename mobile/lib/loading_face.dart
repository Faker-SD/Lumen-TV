import 'package:flutter/material.dart';

import 'net_image.dart';

/// What shows while a film or an episode opens, the same on the phone, the TV and the PC (the owner, 2026-12-22):
/// its picture, darker toward the foot; its logo (else its name) and IMDb rating a little under the middle; a clear
/// bar and Loading under them. [below] adds a line (the source, the quality).
class LoadingFace extends StatelessWidget {
  const LoadingFace({super.key, this.cover = '', this.logo = '', this.name = '', this.rating = '', this.below = ''});
  final String cover, logo, name, rating, below;

  @override
  Widget build(BuildContext context) {
    final accent = Theme.of(context).colorScheme.primary;
    final title = Text(name, textAlign: TextAlign.center, maxLines: 2, style: const TextStyle(color: Colors.white, decoration: TextDecoration.none, fontSize: 26, fontWeight: FontWeight.w700));
    return Stack(fit: StackFit.expand, children: [
      const ColoredBox(color: Colors.black),
      if (cover.isNotEmpty) netImage(cover, fit: BoxFit.cover, errorBuilder: (_, __, ___) => const SizedBox()),
      const DecoratedBox(
        decoration: BoxDecoration(
          gradient: LinearGradient(begin: Alignment.topCenter, end: Alignment.bottomCenter, colors: [Color(0x66000000), Color(0x8C000000), Color(0xE6000000)], stops: [0, .45, 1]),
        ),
      ),
      Align(
        alignment: const Alignment(0, 0.5),
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: 32),
          child: Column(mainAxisSize: MainAxisSize.min, children: [
            if (logo.isNotEmpty)
              SizedBox(width: 260, height: 84, child: netImage(logo, fit: BoxFit.contain, errorBuilder: (_, __, ___) => Center(child: title)))
            else if (name.isNotEmpty)
              title,
            if (rating.isNotEmpty) ...[
              const SizedBox(height: 10),
              Row(mainAxisSize: MainAxisSize.min, children: [
                Container(
                  padding: const EdgeInsets.symmetric(horizontal: 5, vertical: 1),
                  decoration: BoxDecoration(color: const Color(0xFFF5C518), borderRadius: BorderRadius.circular(3)),
                  child: const Text('IMDb', style: TextStyle(color: Colors.black, decoration: TextDecoration.none, fontSize: 11, fontWeight: FontWeight.w800)),
                ),
                const SizedBox(width: 6),
                Text(rating, style: const TextStyle(color: Colors.white, decoration: TextDecoration.none, fontSize: 14, fontWeight: FontWeight.w600)),
              ]),
            ],
            const SizedBox(height: 22),
            SizedBox(width: 200, child: ClipRRect(borderRadius: BorderRadius.circular(3), child: LinearProgressIndicator(minHeight: 5, color: accent, backgroundColor: Colors.white24))),
            const SizedBox(height: 10),
            const Text('Loading…', style: TextStyle(color: Colors.white, decoration: TextDecoration.none, fontSize: 14, fontWeight: FontWeight.w600)),
            if (below.isNotEmpty)
              Padding(
                padding: const EdgeInsets.only(top: 4),
                child: Text(below, style: const TextStyle(color: Colors.white54, decoration: TextDecoration.none, fontSize: 11.5)),
              ),
          ]),
        ),
      ),
    ]);
  }
}
