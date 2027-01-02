import 'package:flutter/material.dart';

/// A score's number with a small red card for each player its side had sent off: over it in a list, beside it in the
/// game (the owner, 2027-01-02, from his pictures). The cards take no room, so the score stays in the middle.
class CardedScore extends StatelessWidget {
  final String score;
  final int reds;
  final TextStyle style;

  /// Beside the number, outward: -1 at its left, 1 at its right; 0 over it.
  final int beside;
  const CardedScore(this.score, this.reds, this.style, {this.beside = 0, super.key});

  @override
  Widget build(BuildContext context) {
    final text = Text(score, maxLines: 1, style: style);
    if (reds <= 0) return text;
    final size = style.fontSize ?? 18, w = beside == 0 ? 5.5 : size * 0.18, h = w * 1.4;
    final cards = Row(mainAxisSize: MainAxisSize.min, children: [
      for (var i = 0; i < reds && i < 4; i++)
        Container(width: w, height: h, margin: EdgeInsets.only(left: i == 0 ? 0 : 2), decoration: BoxDecoration(color: redCard, borderRadius: BorderRadius.circular(w * 0.25))),
    ]);
    return Semantics(
      label: reds == 1 ? '1 red card' : '$reds red cards',
      child: Stack(clipBehavior: Clip.none, alignment: Alignment.center, children: [
        text,
        if (beside == 0)
          Positioned(top: -h - 0.5, child: cards)
        else
          Positioned(left: beside > 0 ? null : -(w + 2) * reds.clamp(1, 4) - 6, right: beside > 0 ? -(w + 2) * reds.clamp(1, 4) - 6 : null, child: cards),
      ]),
    );
  }
}

const redCard = Color(0xFFE5383D);

/// A second yellow: the red card over the yellow one.
class TwoCards extends StatelessWidget {
  final double size;
  const TwoCards({this.size = 16, super.key});
  @override
  Widget build(BuildContext context) {
    final w = size * 0.75, by = size * 0.19;
    Widget card(Color c) => Container(width: w, height: size, decoration: BoxDecoration(color: c, borderRadius: BorderRadius.circular(2)));
    return SizedBox(
      width: w + by,
      height: size + by,
      child: Stack(children: [Positioned(left: 0, bottom: 0, child: card(const Color(0xFFFFD21F))), Positioned(right: 0, top: 0, child: card(redCard))]),
    );
  }
}
