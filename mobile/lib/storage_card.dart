import 'dart:io';

import 'package:flutter/material.dart';
import 'ui.dart';
import 'package:path_provider/path_provider.dart';

import 'downloads.dart';
import 'own_downloads.dart';

/// What Lumen keeps on this device, and the leftovers it can let go of (the owner, 2026-12-06: a film moved to
/// the drive stayed on the iPad, and Lumen took 33 GB with little in Downloads). Leftovers are film files no
/// download in the list owns: a move cut short, an old download whose entry is gone, copies the file picker
/// made to play from a drive. Nothing is taken while a download is under way.
class FreeSpaceButton extends StatefulWidget {
  const FreeSpaceButton({super.key});
  @override
  State<FreeSpaceButton> createState() => _FreeSpaceButtonState();
}

const _film = {'mkv', 'mp4', 'm4v', 'mov', 'avi', 'ts', 'webm', 'm2ts', 'mpg', 'mpeg', 'wmv', 'flv'};

bool _filmLike(String path) {
  final name = path.split('/').last.toLowerCase();
  if (RegExp(r'\.part\d+$').hasMatch(name)) return true;
  final dot = name.lastIndexOf('.');
  return dot > 0 && _film.contains(name.substring(dot + 1));
}

class _Scan {
  _Scan(this.kept, this.left);
  final int kept;
  final List<File> left;
  int get leftBytes => left.fold(0, (n, f) => n + (f.existsSync() ? f.lengthSync() : 0));
}

Future<_Scan> _scan() async {
  final owned = <String>{};
  for (final d in Downloads.i.all) {
    try {
      final p = await (OwnDownloads.i.recs[d.task.taskId]?.path() ?? d.task.filePath());
      owned.add(p);
      for (var k = 0; k < 8; k++) {
        owned.add('$p.part$k');
      }
    } catch (_) {}
  }
  final roots = <Directory>[
    await getApplicationDocumentsDirectory(),
    await getTemporaryDirectory(),
    await getApplicationCacheDirectory(),
    if (Platform.isIOS) await getLibraryDirectory(),
  ];
  var kept = 0;
  final left = <File>[];
  final seen = <String>{};
  for (final r in roots) {
    if (!await r.exists()) continue;
    await for (final e in r.list(recursive: true, followLinks: false).handleError((_) {})) {
      if (e is! File || !seen.add(e.path)) continue;
      int size;
      try {
        size = await e.length();
      } catch (_) {
        continue;
      }
      if (owned.contains(e.path)) {
        kept += size;
      } else if (_filmLike(e.path)) {
        left.add(e);
      }
    }
  }
  return _Scan(kept, left);
}

/// The copies the iPad's file picker made to play a film from a drive go by themselves once they're half an
/// hour old: playing ended, or Lumen was closed while it played and couldn't take its copy away then.
Future<void> clearPickerCopies() async {
  try {
    final tmp = await getTemporaryDirectory();
    await for (final e in tmp.list(recursive: true, followLinks: false).handleError((_) {})) {
      if (e is! File || !e.path.contains('-Inbox/') || !_filmLike(e.path)) continue;
      if (DateTime.now().difference(await e.lastModified()).inMinutes < 30) continue;
      await e.delete();
    }
  } catch (_) {}
}

String _gb(int b) => b >= 1 << 30 ? '${(b / (1 << 30)).toStringAsFixed(1)} GB' : '${(b / (1 << 20)).toStringAsFixed(0)} MB';

class _FreeSpaceButtonState extends State<FreeSpaceButton> {
  _Scan? _got;
  bool _busy = false;

  @override
  void initState() {
    super.initState();
    _look();
  }

  Future<void> _look() async {
    final s = await _scan();
    if (mounted) setState(() => _got = s);
  }

  Future<void> _free() async {
    final s = _got;
    if (s == null) return;
    final yes = await showDialog<bool>(
      context: context,
      builder: (c) => AlertDialog(
        title: Text('Free up ${_gb(s.leftBytes)}?'),
        content: Text('${s.left.length} film file${s.left.length == 1 ? '' : 's'} on this device that no download in your list owns '
            '(${s.left.take(3).map((f) => f.path.split('/').last).join(', ')}${s.left.length > 3 ? '…' : ''}). '
            'They go from this device. Your downloads and what\'s on your drive stay.'),
        actions: [
          TextButton(onPressed: () => Navigator.pop(c, false), child: const Text('Cancel')),
          TextButton(onPressed: () => Navigator.pop(c, true), child: const Text('Delete')),
        ],
      ),
    );
    if (yes != true) return;
    setState(() => _busy = true);
    for (final f in s.left) {
      try {
        await f.delete();
      } catch (_) {}
    }
    await _look();
    if (mounted) setState(() => _busy = false);
  }

  @override
  Widget build(BuildContext context) {
    final s = _got;
    final left = s?.leftBytes ?? 0;
    final going = Downloads.i.all.any((d) => d.coming);
    return TextButton.icon(
      onPressed: s == null || _busy
          ? null
          : left == 0
              ? () => ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text('Nothing to free: downloads here take ${_gb(s.kept)}, and nothing is left over.')))
              : going
                  ? () => ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('Leftovers can go once your downloads finish.')))
                  : _free,
      style: TextButton.styleFrom(foregroundColor: Ink2.accent),
      icon: const Icon(Icons.cleaning_services_rounded, size: 20),
      label: Text(_busy ? 'Freeing…' : (left > 0 ? 'Free ${_gb(left)}' : 'Free space'), style: const TextStyle(fontWeight: FontWeight.w700)),
    );
  }
}
