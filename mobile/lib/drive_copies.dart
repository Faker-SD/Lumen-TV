import 'dart:convert';
import 'dart:io';

import 'package:flutter/material.dart';
import 'package:lumen_folder/lumen_folder.dart';
import 'package:http/http.dart' as http;
import 'package:shared_preferences/shared_preferences.dart';

import 'addons.dart';
import 'player.dart';
import 'storage_card.dart' show clearPickerCopies;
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

  Future<void> changed() => _save();

  /// A file's name read as a title: "Rocky 1976 1080p BrRip x264 YIFY" is "Rocky (1976)"; "Gone Girls … - S01E02 -
  /// Part Two" is the series "Gone Girls …" with S1 E2 · Part Two.
  static Map<String, dynamic> readName(String file) {
    var t = file.replaceAll(RegExp(r'\.[A-Za-z0-9]{2,4}$'), '').replaceAll(RegExp(r'[._]+'), ' ').trim();
    t = t.replaceAll(RegExp(r'\s+\d{4,6}$'), '');
    final ep = RegExp(r'^(.*?)[\s\-]*S(\d{1,2})\s*E(\d{1,3})(?:[\s\-]+(.*))?$', caseSensitive: false).firstMatch(t);
    if (ep != null) {
      final show = ep.group(1)!.trim();
      final rest = (ep.group(4) ?? '').replaceAll(RegExp(r'\b(1080p|720p|2160p|480p|WEB|WEBRip|BluRay|BrRip|x264|x265|HEVC|AAC.*)\b.*', caseSensitive: false), '').trim();
      final se = int.parse(ep.group(2)!), e = int.parse(ep.group(3)!);
      return {'name': show, 'type': 'series', 'season': se, 'episode': e, 'what': 'S$se E$e${rest.isEmpty ? '' : ' · $rest'}', 'line': 'S$se E$e${rest.isEmpty ? '' : ' · $rest'}'};
    }
    t = t.replaceFirst(RegExp(r'^\d{1,2}\s+'), '');
    final y = RegExp(r'^(.*?)[\s\-(]*((?:19|20)\d\d)\b').firstMatch(t);
    var name = t, year = '';
    if (y != null && y.group(1)!.trim().length > 1) {
      name = y.group(1)!;
      year = y.group(2)!;
    } else {
      name = t.replaceAll(RegExp(r'\b(1080p|720p|2160p|480p|WEBRip|BluRay|BrRip|x264|x265|HEVC)\b.*', caseSensitive: false), '');
    }
    name = name.replaceAll(RegExp(r'\s+-\s+\w+$'), '').replaceAll(RegExp(r'[\s\-]+$'), '').trim();
    return {'name': name, 'year': year, 'type': 'movie', 'line': year.isEmpty ? name : '$name ($year)'};
  }

  /// Its poster and picture, found by its title (Cinemeta), and kept: shown offline too.
  Future<void> findPoster(Map<String, dynamic> m) async {
    if ('${m['poster'] ?? ''}'.isNotEmpty) return;
    final type = m['type'] == 'series' ? 'series' : 'movie';
    final q = Uri.encodeComponent('${m['name']}');
    try {
      final r = await http.get(Uri.parse('https://v3-cinemeta.strem.io/catalog/$type/top/search=$q.json')).timeout(const Duration(seconds: 12));
      if (r.statusCode != 200) return;
      final metas = (jsonDecode(r.body) as Map)['metas'] as List? ?? [];
      Map? best;
      for (final x in metas) {
        final mm = x as Map;
        final yr = '${mm['releaseInfo'] ?? ''}';
        if ('${m['year'] ?? ''}'.isNotEmpty && yr.startsWith('${m['year']}')) {
          best = mm;
          break;
        }
        best ??= mm;
      }
      if (best == null) return;
      m['poster'] = '${best['poster'] ?? ''}';
      final id = '${best['id'] ?? ''}';
      m['backdrop'] = '${best['background'] ?? (id.startsWith('tt') ? 'https://images.metahub.space/background/medium/$id/img' : '')}';
      if ('${m['metaId']}'.startsWith('file:') && id.isNotEmpty) m['metaId'] = id;
      await _save();
    } catch (_) {}
  }

  /// The folder it's in: one the owner made, else its series.
  static String folderOf(Map<String, dynamic> m) {
    final f = '${m['folder'] ?? ''}';
    if (f.isNotEmpty) return f;
    if (m['type'] == 'series') return '${m['name']}';
    return '';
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

/// A film already on the drive: picked (the iPad copies it for Lumen), played at once, and kept in the list.
Future<void> addFromDrive(BuildContext context) async {
  ScaffoldMessenger.of(context).showSnackBar(const SnackBar(
      duration: Duration(seconds: 6), content: Text('Tap the film on the drive. A big one takes a moment to start: the iPad copies it for Lumen while you watch.')));
  final got = await LumenFolder.openVideo(copy: true);
  if (!context.mounted) return;
  if (got == null) {
    ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('No film was added.')));
    return;
  }
  final file = got['name'] ?? 'Film';
  final m = <String, dynamic>{'bookmark': '', 'file': file, 'metaId': 'file:$file', 'videoId': 'file:$file', 'read': true, ...DriveCopies.readName(file)};
  await DriveCopies.i.add(m);
  DriveCopies.i.findPoster(m);
  if (context.mounted) await DriveCopies.i.play(context, m, picked: got['path']);
}

/// "On your drive": films, and folders (a series, or ones the owner put together); tap to play, hold for more.
class DriveSection extends StatefulWidget {
  const DriveSection({super.key});
  @override
  State<DriveSection> createState() => _DriveSectionState();
}

class _DriveSectionState extends State<DriveSection> {
  @override
  void initState() {
    super.initState();
    DriveCopies.i.load().then((_) => _tidy());
    clearPickerCopies();
  }

  /// Names read from the files, and posters found, once each.
  Future<void> _tidy() async {
    var any = false;
    for (final m in [...DriveCopies.i.items]) {
      if ('${m['metaId']}'.startsWith('file:') && m['read'] != true) {
        m.addAll(DriveCopies.readName('${m['file'] ?? m['name']}'));
        m['read'] = true;
        any = true;
      }
    }
    if (any) await DriveCopies.i.changed();
    for (final m in [...DriveCopies.i.items]) {
      await DriveCopies.i.findPoster(m);
    }
  }

  static (int, int) _se(Map<String, dynamic> m) {
    if (m['season'] is int) return (m['season'] as int, (m['episode'] as int?) ?? 0);
    final r = RegExp(r'S(\d+)\s*E(\d+)').firstMatch('${m['what'] ?? ''} ${m['line'] ?? ''} ${m['file'] ?? ''}');
    return r == null ? (0, 0) : (int.parse(r.group(1)!), int.parse(r.group(2)!));
  }

  /// A folder's films and episodes in order: season and episode, then year, then name.
  static List<Map<String, dynamic>> sorted(List<Map<String, dynamic>> l) => [...l]
    ..sort((a, b) {
      final x = _se(a), y = _se(b);
      if (x.$1 != y.$1) return x.$1 - y.$1;
      if (x.$2 != y.$2) return x.$2 - y.$2;
      final c = '${a['year'] ?? ''}'.compareTo('${b['year'] ?? ''}');
      return c != 0 ? c : '${a['line']}'.compareTo('${b['line']}');
    });

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: DriveCopies.i,
      builder: (context, _) {
        final l = DriveCopies.i.items;
        // nothing there: its Add is under the page's three dots
        if (l.isEmpty) return const SizedBox.shrink();
        final folders = <String, List<Map<String, dynamic>>>{};
        final loose = <Map<String, dynamic>>[];
        final order = <Object>[];
        for (final m in l) {
          final f = DriveCopies.folderOf(m);
          if (f.isEmpty) {
            loose.add(m);
            order.add(m);
          } else {
            if (!folders.containsKey(f)) order.add(f);
            folders.putIfAbsent(f, () => []).add(m);
          }
        }
        return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          const SizedBox(height: 22),
          Row(children: [
            const Icon(Icons.usb_rounded, size: 18),
            const SizedBox(width: 6),
            Expanded(child: Text('On your drive · ${l.length}', style: const TextStyle(fontSize: 20, fontWeight: FontWeight.w700, letterSpacing: -0.2))),
            TextButton.icon(onPressed: () => addFromDrive(context), icon: const Icon(Icons.add_rounded, size: 18), label: const Text('Add')),
          ]),
          const SizedBox(height: 4),
          for (final o in order)
            if (o is String) folderRow(context, o, folders[o]!) else driveRow(context, o as Map<String, dynamic>),
        ]);
      },
    );
  }
}

/// A folder: its first picture, how many, tap to open, hold to rename it or take the films out.
Widget folderRow(BuildContext context, String name, List<Map<String, dynamic>> g) {
  final pic = g.map((m) => '${(m['backdrop'] ?? '').toString().isNotEmpty ? m['backdrop'] : m['poster'] ?? ''}').firstWhere((x) => x.isNotEmpty, orElse: () => '');
  final eps = g.every((m) => m['type'] == 'series');
  return InkWell(
    onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => _DriveFolderPage(name: name))),
    onLongPress: () async {
      final pick = await showModalBottomSheet<String>(
        context: context,
        backgroundColor: const Color(0xFF17171A),
        builder: (c) => SafeArea(
          child: Column(mainAxisSize: MainAxisSize.min, children: [
            ListTile(leading: const Icon(Icons.edit_rounded), title: const Text('Rename the folder'), onTap: () => Navigator.pop(c, 'rename')),
            ListTile(leading: const Icon(Icons.folder_off_rounded), title: const Text('Take everything out of it'), onTap: () => Navigator.pop(c, 'undo')),
          ]),
        ),
      );
      if (!context.mounted) return;
      if (pick == 'rename') {
        final n = await _askName(context, 'Rename the folder', name);
        if (n == null || n.isEmpty) return;
        for (final m in g) {
          m['folder'] = n;
        }
        await DriveCopies.i.changed();
      } else if (pick == 'undo') {
        for (final m in g) {
          m['folder'] = '';
          if (m['type'] == 'series') m['type'] = 'movie';
        }
        await DriveCopies.i.changed();
      }
    },
    child: Padding(
      padding: const EdgeInsets.symmetric(vertical: 8),
      child: Row(children: [
        Stack(children: [
          Pic(pic, width: 140, height: 79, keep: true),
          const Positioned(left: 6, top: 6, child: Icon(Icons.folder_rounded, size: 20, color: Colors.white)),
        ]),
        const SizedBox(width: 14),
        Expanded(
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text(name, maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w600)),
            const SizedBox(height: 4),
            Text('${g.length} ${eps ? 'episode' : 'film'}${g.length == 1 ? '' : 's'} · on your drive', style: const TextStyle(color: Ink2.soft, fontSize: 12.5)),
          ]),
        ),
        const Icon(Icons.chevron_right_rounded, color: Colors.white70),
      ]),
    ),
  );
}

Future<String?> _askName(BuildContext context, String title, String now) {
  final c = TextEditingController(text: now);
  return showDialog<String>(
    context: context,
    builder: (d) => AlertDialog(
      title: Text(title),
      content: TextField(controller: c, autofocus: true, decoration: const InputDecoration(hintText: 'Rocky, say')),
      actions: [
        TextButton(onPressed: () => Navigator.pop(d), child: const Text('Cancel')),
        TextButton(onPressed: () => Navigator.pop(d, c.text.trim()), child: const Text('OK')),
      ],
    ),
  );
}

/// Held on a film: put it in a folder (one there or a new one), take it out, or off the list.
Future<void> _filmMenu(BuildContext context, Map<String, dynamic> m) async {
  final have = <String>{for (final x in DriveCopies.i.items) DriveCopies.folderOf(x)}..remove('');
  final inOne = DriveCopies.folderOf(m).isNotEmpty;
  final pick = await showModalBottomSheet<String>(
    context: context,
    backgroundColor: const Color(0xFF17171A),
    builder: (c) => SafeArea(
      child: ListView(shrinkWrap: true, children: [
        const Padding(padding: EdgeInsets.fromLTRB(20, 14, 20, 4), child: Text('Put in a folder', style: TextStyle(fontWeight: FontWeight.w700))),
        for (final f in have)
          if (f != DriveCopies.folderOf(m)) ListTile(leading: const Icon(Icons.folder_rounded), title: Text(f), onTap: () => Navigator.pop(c, 'f:$f')),
        ListTile(leading: const Icon(Icons.create_new_folder_rounded), title: const Text('A new folder…'), onTap: () => Navigator.pop(c, 'new')),
        if (inOne) ListTile(leading: const Icon(Icons.drive_file_move_outline), title: const Text('Take it out of the folder'), onTap: () => Navigator.pop(c, 'out')),
        ListTile(leading: const Icon(Icons.close_rounded), title: const Text('Take it off this list'), subtitle: const Text('The file stays on the drive'), onTap: () => Navigator.pop(c, 'off')),
      ]),
    ),
  );
  if (!context.mounted || pick == null) return;
  if (pick == 'off') return DriveCopies.i.remove(m);
  if (pick == 'out') {
    m['folder'] = '';
    if (m['type'] == 'series') m['type'] = 'movie';
    return DriveCopies.i.changed();
  }
  String? f = pick.startsWith('f:') ? pick.substring(2) : await _askName(context, 'New folder', '${m['name'] ?? ''}');
  if (f == null || f.isEmpty) return;
  m['folder'] = f;
  await DriveCopies.i.changed();
}

/// One film or episode: tap to play, hold for its folder.
Widget driveRow(BuildContext context, Map<String, dynamic> m) {
  return InkWell(
    onTap: () => DriveCopies.i.play(context, m),
    onLongPress: () => _filmMenu(context, m),
    child: Padding(
      padding: const EdgeInsets.symmetric(vertical: 8),
      child: Row(children: [
        Pic('${(m['backdrop'] ?? '').toString().isNotEmpty ? m['backdrop'] : m['poster'] ?? ''}', width: 140, height: 79, keep: true, label: '${m['name'] ?? ''}'),
        const SizedBox(width: 14),
        Expanded(
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text('${m['line'] ?? m['name']}', maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w600)),
            const SizedBox(height: 4),
            Text('On your drive${(m['quality'] ?? '').toString().isEmpty ? '' : ' · ${m['quality']}'}', style: const TextStyle(color: Ink2.soft, fontSize: 12.5)),
          ]),
        ),
        const Icon(Icons.play_arrow_rounded, color: Colors.white70),
      ]),
    ),
  );
}

/// A folder's films or episodes, in order.
class _DriveFolderPage extends StatelessWidget {
  final String name;
  const _DriveFolderPage({required this.name});
  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: Ink2.page,
      appBar: AppBar(backgroundColor: Ink2.bar, title: Text(name)),
      body: ListenableBuilder(
        listenable: DriveCopies.i,
        builder: (context, _) {
          final l = _DriveSectionState.sorted(DriveCopies.i.items.where((m) => DriveCopies.folderOf(m) == name).toList());
          return ListView(padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 10), children: [for (final m in l) driveRow(context, m)]);
        },
      ),
    );
  }
}
