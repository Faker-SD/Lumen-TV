import 'dart:async';
import 'dart:typed_data';
import 'dart:ui' as ui;

import 'package:flutter/material.dart';

import 'net_image.dart';
import 'player_photos.dart';

/// Where the head is in a player's cut-out photo, so every face shows the same size (the owner, 2027-01-02: some were a
/// whole torso in the circle, some only a head). Read from the see-through part round the player: the head is what stands
/// on top, and ends where it is 1.3 times as tall as it is wide. Null when the photo isn't a cut-out or no head stands out.
Rect? headOf(Uint8List rgba, int w, int h) {
  if (w < 20 || h < 20 || rgba.length < w * h * 4) return null;
  // both top corners solid: a photo with its background
  if (rgba[3] > 40 && rgba[(w - 1) * 4 + 3] > 40) return null;
  final wide = List.filled(h, 0), mid = List.filled(h, 0.0);
  for (var y = 0; y < h; y++) {
    var a = -1, b = -1;
    for (var x = 0; x < w; x++) {
      if (rgba[(y * w + x) * 4 + 3] > 120) {
        if (a < 0) a = x;
        b = x;
      }
    }
    if (a >= 0) {
      wide[y] = b - a + 1;
      mid[y] = (a + b) / 2;
    }
  }
  final top = wide.indexWhere((v) => v > w * 0.015);
  if (top < 0) return null;
  for (var tall = (h * 0.06).ceil(); top + tall <= h; tall++) {
    final from = top + (tall * 0.35).floor(), to = top + (tall * 0.65).ceil();
    final l = wide.sublist(from, to)..sort();
    final head = l[l.length ~/ 2];
    if (head < 3 || tall < head * 1.3) continue;
    final m = mid.sublist(from, to);
    final cx = m.reduce((a, b) => a + b) / m.length;
    // a little air over it, and the neck
    final side = tall * 1.18;
    return Rect.fromLTWH(cx - side / 2, top - tall * 0.07, side, side);
  }
  return null;
}

/// A player's face in a circle: from [photo] (ESPN's), else TheSportsDB's by [name], else [fallback].
class Face extends StatefulWidget {
  final String photo, name;
  final Widget fallback;
  const Face(this.photo, this.name, this.fallback, {super.key});
  @override
  State<Face> createState() => _FaceState();
}

class _FaceState extends State<Face> {
  static final _heads = <String, Rect?>{};
  ui.Image? img;
  Rect? head;
  ImageStream? _stream;
  late final ImageStreamListener _l = ImageStreamListener(_got, onError: (_, __) => _next());
  String _url = '';
  int _try = 0;

  @override
  void initState() {
    super.initState();
    _start();
  }

  @override
  void didUpdateWidget(Face old) {
    super.didUpdateWidget(old);
    if (old.photo != widget.photo || old.name != widget.name) _start();
  }

  void _start() {
    _try = 0;
    img?.dispose();
    img = null;
    if (widget.photo.isEmpty) {
      _next();
    } else {
      _ask(widget.photo);
    }
  }

  void _ask(String url) {
    _url = url;
    _stream?.removeListener(_l);
    _stream = KeptNetImage(url).resolve(ImageConfiguration.empty)..addListener(_l);
  }

  // the first wouldn't come: the other place, once
  Future<void> _next() async {
    if (_try++ > 0) return;
    final name = widget.name;
    final u = await PlayerPhotos.i.of(name).catchError((_) => '');
    if (mounted && widget.name == name && u.isNotEmpty) _ask(u);
  }

  Future<void> _got(ImageInfo i, bool _) async {
    final url = _url, im = i.image;
    if (!_heads.containsKey(url)) {
      Rect? r;
      try {
        final b = await im.toByteData();
        if (b != null) r = headOf(b.buffer.asUint8List(), im.width, im.height);
      } catch (_) {
        // shown from its top
      }
      _heads[url] = r;
    }
    if (!mounted || url != _url) return im.dispose();
    setState(() {
      img?.dispose();
      img = im;
      head = _heads[url];
    });
  }

  @override
  void dispose() {
    _stream?.removeListener(_l);
    img?.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => img == null ? widget.fallback : CustomPaint(painter: _FacePaint(img!, head), child: const SizedBox.expand());
}

class _FacePaint extends CustomPainter {
  final ui.Image im;
  final Rect? head;
  const _FacePaint(this.im, this.head);
  @override
  void paint(Canvas c, Size s) {
    final w = im.width.toDouble(), h = im.height.toDouble();
    // no head found: the widest square, from the top
    final side = w < h ? w : h;
    final from = head ?? Rect.fromLTWH((w - side) / 2, 0, side, side);
    final k = s.shortestSide / from.width;
    c.save();
    c.clipPath(Path()..addOval(Offset.zero & s));
    c.drawImageRect(im, Rect.fromLTWH(0, 0, w, h), Rect.fromLTWH(-from.left * k, -from.top * k, w * k, h * k), Paint()..filterQuality = FilterQuality.medium);
    c.restore();
  }

  @override
  bool shouldRepaint(_FacePaint o) => o.im != im || o.head != head;
}
