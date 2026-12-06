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
    items.removeWhere((x) => x['bookmark'] == m['bookmark'] || (x['videoId'] == m['videoId'] && x['name'] == m['name'] && x['line'] == m['line']));
    items.insert(0, m);
    await _save();
  }

  Future<void> remove(Map<String, dynamic> m) async {
    items.remove(m);
    await _save();
  }

  /// Plays it from the drive; when the drive isn't there, says so and offers to find the file on it.
  Future<void> play(BuildContext context, Map<String, dynamic> m) async {
    var path = await LumenFolder.resolveFile('${m['bookmark'] ?? ''}');
    String? temp;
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

  Future<void> _addFromDrive() async {
    final got = await LumenFolder.openVideo(copy: true);
    if (got != null) {
      // only its name kept: the copy itself isn't needed till it plays
      try {
        await File(got['path'] ?? '').delete();
      } catch (_) {}
      got['bookmark'] = '';
    }
    if (got == null) {
      if (mounted) ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('No film was added. Tap the film on the drive, then Open.')));
      return;
    }
    final file = got['name'] ?? 'Film';
    final name = file.replaceAll(RegExp(r'\.[A-Za-z0-9]{2,4}$'), '').replaceAll(RegExp(r'[._]+'), ' ').trim();
    await DriveCopies.i.add({'bookmark': got['bookmark'] ?? '', 'file': file, 'name': name, 'line': name, 'type': 'movie', 'metaId': 'file:$file', 'videoId': 'file:$file'});
  }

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
          for (final m in l)
            InkWell(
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
            ),
        ]);
      },
    );
  }
}
