import 'dart:io';
import 'dart:ui' as ui;

import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;
import 'package:path_provider/path_provider.dart';

/// Pictures from the network kept on the phone: a poster, a logo or a crest seen once shows at once after,
/// even after Lumen closes (the owner, 2026-12-13: make everything load faster). Kept 3 weeks, then fetched
/// again; past 2,500 kept, the oldest go.
class NetPics {
  static String? _dir;
  static final _client = http.Client();

  static Future<void> start() async {
    try {
      final d = Directory('${(await getApplicationSupportDirectory()).path}/pics');
      if (!d.existsSync()) d.createSync(recursive: true);
      _dir = d.path;
      // tidied after the first screen
      Future.delayed(const Duration(seconds: 20), _tidy);
    } catch (_) {}
  }

  static String _name(String url) {
    var h = 0, g = 0;
    for (final c in url.codeUnits) {
      h = (h * 31 + c) & 0x7fffffff;
      g = (g * 131 + c) & 0x7fffffff;
    }
    return '$h-$g-${url.length}';
  }

  static final Map<String, Future<Uint8List>> _going = {};

  /// The picture's bytes: the kept copy, else from the network (and kept).
  static Future<Uint8List> bytes(String url) {
    final d = _dir;
    if (d != null) {
      final f = File('$d/${_name(url)}');
      if (f.existsSync()) {
        return f.readAsBytes().then((b) => b.isNotEmpty ? b : _get(url, f));
      }
      return _get(url, f);
    }
    return _get(url, null);
  }

  static Future<Uint8List> _get(String url, File? f) => _going[url] ??= () async {
        try {
          final r = await _client.get(Uri.parse(url)).timeout(const Duration(seconds: 20));
          if (r.statusCode != 200 || r.bodyBytes.isEmpty) throw Exception('no picture');
          if (f != null) f.writeAsBytes(r.bodyBytes).catchError((_) => f);
          return r.bodyBytes;
        } finally {
          _going.remove(url);
        }
      }();

  static Future<void> _tidy() async {
    final d = _dir;
    if (d == null) return;
    try {
      final now = DateTime.now();
      final files = <(File, DateTime)>[];
      await for (final e in Directory(d).list()) {
        if (e is! File) continue;
        final t = (await e.stat()).modified;
        if (now.difference(t).inDays > 21) {
          await e.delete().catchError((_) => e);
        } else {
          files.add((e, t));
        }
      }
      if (files.length > 2500) {
        files.sort((a, b) => a.$2.compareTo(b.$2));
        for (final f in files.take(files.length - 2500)) {
          await f.$1.delete().catchError((_) => f.$1);
        }
      }
    } catch (_) {}
  }
}

/// [NetworkImage], kept on the phone by [NetPics].
@immutable
class KeptNetImage extends ImageProvider<KeptNetImage> {
  const KeptNetImage(this.url);
  final String url;

  @override
  Future<KeptNetImage> obtainKey(ImageConfiguration configuration) => SynchronousFuture(this);

  @override
  ImageStreamCompleter loadImage(KeptNetImage key, ImageDecoderCallback decode) =>
      MultiFrameImageStreamCompleter(codec: _load(decode), scale: 1.0, debugLabel: url);

  Future<ui.Codec> _load(ImageDecoderCallback decode) async {
    final b = await NetPics.bytes(url);
    return decode(await ui.ImmutableBuffer.fromUint8List(b));
  }

  @override
  bool operator ==(Object other) => other is KeptNetImage && other.url == url;

  @override
  int get hashCode => url.hashCode;
}

/// Lumen's own covers, "lumen:netflix": the starting collections' (start_collections.dart). Null for any other.
AssetImage? ourPicture(String src) => RegExp(r'^lumen:[a-z0-9-]+$').hasMatch(src) ? AssetImage('assets/collections/${src.substring(6)}.jpg') : null;

/// In place of Image.network: the same picture, kept on the phone.
Image netImage(
  String src, {
  Key? key,
  double? width,
  double? height,
  BoxFit? fit,
  Color? color,
  AlignmentGeometry alignment = Alignment.center,
  FilterQuality filterQuality = FilterQuality.medium,
  int? cacheWidth,
  int? cacheHeight,
  bool gaplessPlayback = false,
  ImageFrameBuilder? frameBuilder,
  ImageLoadingBuilder? loadingBuilder,
  ImageErrorWidgetBuilder? errorBuilder,
}) =>
    Image(
      key: key,
      image: ResizeImage.resizeIfNeeded(cacheWidth, cacheHeight, src.startsWith('http') ? KeptNetImage(src) : ourPicture(src) ?? NetworkImage(src)),
      width: width,
      height: height,
      fit: fit,
      color: color,
      alignment: alignment,
      filterQuality: filterQuality,
      gaplessPlayback: gaplessPlayback,
      frameBuilder: frameBuilder ??
          (loadingBuilder == null
              ? null
              // still coming: as the network picture's "loading" (a kept one shows at once)
              : (c, w, frame, sync) => frame == null && !sync ? loadingBuilder(c, w, const ImageChunkEvent(cumulativeBytesLoaded: 0, expectedTotalBytes: null)) : w),
      errorBuilder: errorBuilder,
    );

/// The same picture, bigger, where its address says the size (the owner, 2026-12-14: a film's page looked blurry
/// on the phone): TMDB's w92–w500 to w780 (w1280 across), IMDb's SX300 to SX1000, MetaHub's small to medium.
String hiRes(String u, {bool across = false}) {
  if (u.isEmpty) return u;
  if (u.contains('image.tmdb.org/t/p/')) return u.replaceFirst(RegExp(r'/t/p/w\d+/'), across ? '/t/p/w1280/' : '/t/p/w780/');
  if (u.contains('media-amazon.com/images/')) return u.replaceFirst(RegExp(r'\._V1_[^/]*\.(jpg|png)$'), '._V1_SX1000.jpg');
  if (u.contains('metahub.space/')) return u.replaceFirst('/small/', '/medium/');
  return u;
}

/// A poster's copy big enough for [px] screen pixels across: TMDB w342 → w500 (w780 past 500), MetaHub small or
/// medium → large past 300, IMDb's to about that width.
String posterRes(String u, int px) {
  if (u.isEmpty) return u;
  if (u.contains('image.tmdb.org/t/p/w')) {
    final m = RegExp(r'/t/p/w(\d+)/').firstMatch(u);
    final have = int.tryParse(m?.group(1) ?? '') ?? 0;
    if (have >= px) return u;
    return u.replaceFirst(RegExp(r'/t/p/w\d+/'), px > 500 ? '/t/p/w780/' : '/t/p/w500/');
  }
  if (u.contains('metahub.space/poster/')) return px > 300 ? u.replaceFirst(RegExp(r'/poster/(small|medium)/'), '/poster/large/') : u.replaceFirst('/poster/small/', '/poster/medium/');
  if (u.contains('media-amazon.com/images/')) return u.replaceFirst(RegExp(r'\._V1_[^/]*\.(jpg|png)$'), '._V1_SX${px < 400 ? 400 : 600}.jpg');
  return u;
}

/// A large picture: the small one at once, the sharp one over it as soon as it's here.
Widget sharpImage(String src, {BoxFit fit = BoxFit.cover, AlignmentGeometry alignment = Alignment.center, bool across = false, ImageErrorWidgetBuilder? errorBuilder}) {
  final big = hiRes(src, across: across);
  // gapless: when the page's picture changes (the film's own details come in), the one before stays till the
  // new one is here, no black between (the owner, 2026-12-14)
  final small = netImage(src, fit: fit, alignment: alignment, gaplessPlayback: true, errorBuilder: errorBuilder);
  if (big == src) return small;
  return Stack(fit: StackFit.expand, children: [
    small,
    netImage(big,
        fit: fit,
        alignment: alignment,
        gaplessPlayback: true,
        filterQuality: FilterQuality.high,
        // no sharper one: the small one stays
        errorBuilder: (_, __, ___) => const SizedBox.shrink(),
        frameBuilder: (c, w, frame, sync) => sync ? w : AnimatedOpacity(opacity: frame == null ? 0 : 1, duration: const Duration(milliseconds: 250), child: w)),
  ]);
}
