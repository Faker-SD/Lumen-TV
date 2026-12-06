import 'dart:convert';
import 'dart:io';

import 'package:flutter/material.dart';
import 'package:lumen_folder/lumen_folder.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'addons.dart';
import 'player.dart';
import 'store.dart';
import 'ui.dart';

/// Downloads copied to a drive (Copy to a drive), kept in the app: played from the drive while it's plugged in
/// (the owner, 2026-12-05: "que se vean en la app", not only in Files).
class DriveCopies extends ChangeNotifier {
  DriveCopies._();
  static final DriveCopies i = DriveCopies._();
  static const _key = 'drive_copies';

  List<Map<String, dynamic>> items = [];
  bool _read = false;

  Future<void> load() async {
    if (_read) return;
    _read = true;
    final p = await SharedPreferences.getInstance();
    items = [for (final s in p.getStringList(_key) ?? <String>[]) Map<String, dynamic>.from(jsonDecode(s) as Map)];
    notifyListeners();
  }

  Future<void> _save() async {
    final p = await SharedPreferences.getInstance();
    await p.setStringList(_key, [for (final m in items) jsonEncode(m)]);
    notifyListeners();
  }

  Future<void> add(Map<String, dynamic> m) async {
    await load();
    final bm = '${m['bookmark'] ?? ''}';
    items.removeWhere((x) => (bm.isNotEmpty && x['bookmark'] == bm) || (x['videoId'] == m['videoId'] && x['name'] == m['name'] && x['line'] == m['line']));
    items.insert(0, m);
    await _save();
  }

  Future<void> remove(Map<String, dynamic> m) async {
    items.remove(m);
    await _save();
  }

  /// Plays it from the drive; when the drive isn't there, says so and offers to find the file on it.
  Future<void> play(BuildContext context, Map<String, dynamic> m, {String? picked}) async {
    var path = picked ?? await LumenFolder.resolveFile('${m['bookmark'] ?? ''}');
    String? temp = picked;
    if (path == null && context.mounted) {
      // the iPad doesn't let Lumen read the drive by itself (signed on the device): the film picked there, and
      // the picker gives Lumen a copy for while it plays, taken off after (the owner, 2026-12-05)
      final go = await showDialog<bool>(
        context: context,
        builder: (c) => AlertDialog(
          title: const Text('Play from the drive'),
          content: Text('Tap ${m['file'] ?? 'the film'} on the drive. The iPad copies it for Lumen while you watch '
              '(a big film takes a moment), and the copy goes when you close the player.'),
          actions: [
            TextButton(onPressed: () => Navigator.pop(c, false), child: const Text('Cancel')),
            TextButton(onPressed: () => Navigator.pop(c, true), child: const Text('Find it')),
          ],
        ),
      );
      if (go != true) return;
      final got = await LumenFolder.openVideo(copy: true);
      if (got == null) return;
      path = got['path'];
      temp = path;
    }
    if (path == null || !context.mounted) return;
    final title = Preview({'id': m['metaId'] ?? '', 'type': m['type'] ?? 'movie', 'name': m['name'] ?? '', 'poster': m['poster'] ?? '', 'background': m['backdrop'] ?? ''});
    final was = Store.i.progress['${m['metaId']}'];
    await Navigator.of(context).push(MaterialPageRoute(
        builder: (_) => PlayerPage(
              title: title,
              videoId: '${m['videoId'] ?? ''}',
              what: '${m['what'] ?? ''}',
              sources: [Source('Drive', {'name': 'On your drive', 'title': '${m['quality'] ?? ''}', 'url': path})],
              startMs: was != null && was.videoId == m['videoId'] ? was.posMs : 0,
            )));
    if (temp != null) {
      try {
        await File(temp).delete();
      } catch (_) {}
    }
  }
}

/// "On your drive": each copy, tap to play, hold to take it off the list.
class DriveSection extends StatefulWidget {
  const DriveSection({super.key});
  @override
  State<DriveSection> createState() => _DriveSectionState();
}

class _DriveSectionState extends State<DriveSection> {
  @override
  void initState() {
    super.initState();
    DriveCopies.i.load();
  }

  /// A film already on the drive: picked (the iPad copies it for Lumen, a moment for a big one), played at once,
  /// and kept in the list after (the owner, 2026-12-05: picking it alone seemed to do nothing).
  Future<void> _addFromDrive() async {
    ScaffoldMessenger.of(context).showSnackBar(const SnackBar(
        duration: Duration(seconds: 6), content: Text('Tap the film on the drive. A big one takes a moment to start: the iPad copies it for Lumen while you watch.')));
    final got = await LumenFolder.openVideo(copy: true);
    if (!mounted) return;
    if (got == null) {
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('No film was added.')));
      return;
    }
    final file = got['name'] ?? 'Film';
    final name = file.replaceAll(RegExp(r'\.[A-Za-z0-9]{2,4}$'), '').replaceAll(RegExp(r'[._]+'), ' ').replaceAll(RegExp(r'\s+\d{4,6}$'), '').trim();
    final m = <String, dynamic>{'bookmark': '', 'file': file, 'name': name, 'line': name, 'type': 'movie', 'metaId': 'file:$file', 'videoId': 'file:$file'};
    await DriveCopies.i.add(m);
    if (mounted) await DriveCopies.i.play(context, m, picked: got['path']);
  }

  /// Season and episode, from what was kept ("S1 E3 · …"), for the order.
  static (int, int) _se(Map<String, dynamic> m) {
    final r = RegExp(r'S(\d+)\s*E(\d+)').firstMatch('${m['what'] ?? ''} ${m['line'] ?? ''} ${m['file'] ?? ''}');
    return r == null ? (0, 0) : (int.parse(r.group(1)!), int.parse(r.group(2)!));
  }

  static List<Map<String, dynamic>> sorted(List<Map<String, dynamic>> l) => [...l]
    ..sort((a, b) {
      final x = _se(a), y = _se(b);
      return x.$1 != y.$1 ? x.$1 - y.$1 : x.$2 - y.$2;
    });

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: DriveCopies.i,
      builder: (context, _) {
        final l = DriveCopies.i.items;
        return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          const SizedBox(height: 22),
          Row(children: [
            const Icon(Icons.usb_rounded, size: 18),
            const SizedBox(width: 6),
            Expanded(child: Text('On your drive${l.isEmpty ? '' : ' · ${l.length}'}', style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w700))),
            // films already on the drive (moved before, or put there another way): found once, kept here
            TextButton.icon(onPressed: _addFromDrive, icon: const Icon(Icons.add_rounded, size: 18), label: const Text('Add from the drive')),
          ]),
          const Divider(color: Colors.white12),
          for (final g in _groups(l))
            if (g.length > 1 || g.first['type'] == 'series')
              _seriesRow(context, g)
            else
              _row(context, g.first),
        ]);
      },
    );
  }

  /// The copies, a series' episodes together (in the order they were first added).
  List<List<Map<String, dynamic>>> _groups(List<Map<String, dynamic>> l) {
    final out = <String, List<Map<String, dynamic>>>{};
    for (final m in l) {
      final k = m['type'] == 'series' ? 'S:${m['metaId']}' : 'M:${m['bookmark']}${m['line']}';
      out.putIfAbsent(k, () => []).add(m);
    }
    return out.values.toList();
  }

  Widget _seriesRow(BuildContext context, List<Map<String, dynamic>> g) {
    final m = g.first;
    return InkWell(
      onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => _DriveSeriesPage(metaId: '${m['metaId']}', name: '${m['name']}'))),
      child: Padding(
        padding: const EdgeInsets.symmetric(vertical: 8),
        child: Row(children: [
          Pic('${(m['backdrop'] ?? '').toString().isNotEmpty ? m['backdrop'] : m['poster'] ?? ''}', width: 140, height: 79),
          const SizedBox(width: 14),
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text('${m['name']}', maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700)),
              const SizedBox(height: 4),
              Text('${g.length} episode${g.length == 1 ? '' : 's'} · on your drive', style: const TextStyle(color: Ink2.soft, fontSize: 12.5)),
            ]),
          ),
          const Icon(Icons.chevron_right_rounded, color: Colors.white70),
        ]),
      ),
    );
  }

  Widget _row(BuildContext context, Map<String, dynamic> m) => driveRow(context, m);
}

/// One copy: tap to play, hold to take it off the list.
Widget driveRow(BuildContext context, Map<String, dynamic> m) {
  return InkWell(
              onTap: () => DriveCopies.i.play(context, m),
              onLongPress: () async {
                final yes = await showDialog<bool>(
                  context: context,
                  builder: (c) => AlertDialog(
                    title: Text('Take ${m['line']} off this list?'),
                    content: const Text('The file stays on the drive.'),
                    actions: [
                      TextButton(onPressed: () => Navigator.pop(c, false), child: const Text('Cancel')),
                      TextButton(onPressed: () => Navigator.pop(c, true), child: const Text('Take off')),
                    ],
                  ),
                );
                if (yes == true) DriveCopies.i.remove(m);
              },
              child: Padding(
                padding: const EdgeInsets.symmetric(vertical: 8),
                child: Row(children: [
                  Pic('${(m['backdrop'] ?? '').toString().isNotEmpty ? m['backdrop'] : m['poster'] ?? ''}', width: 140, height: 79),
                  const SizedBox(width: 14),
                  Expanded(
                    child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      Text('${m['line'] ?? m['name']}', maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700)),
                      const SizedBox(height: 4),
                      Text('On your drive${(m['quality'] ?? '').toString().isEmpty ? '' : ' · ${m['quality']}'}', style: const TextStyle(color: Ink2.soft, fontSize: 12.5)),
                    ]),
                  ),
                  const Icon(Icons.play_arrow_rounded, color: Colors.white70),
                ]),
              ),
            );
}

/// A series' episodes on the drive, in order.
class _DriveSeriesPage extends StatelessWidget {
  final String metaId, name;
  const _DriveSeriesPage({required this.metaId, required this.name});
  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: Ink2.bg,
      appBar: AppBar(backgroundColor: Ink2.bg, title: Text(name)),
      body: ListenableBuilder(
        listenable: DriveCopies.i,
        builder: (context, _) {
          final l = _DriveSectionState.sorted(DriveCopies.i.items.where((m) => m['type'] == 'series' && '${m['metaId']}' == metaId).toList());
          return ListView(padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 10), children: [for (final m in l) driveRow(context, m)]);
        },
      ),
    );
  }
}
