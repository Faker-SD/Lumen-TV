import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:background_downloader/background_downloader.dart';
import 'package:flutter/material.dart';

import 'package:lumen_folder/lumen_folder.dart';

import 'addons.dart';

import 'own_downloads.dart';
import 'storage_card.dart';
import 'details.dart';
import 'dl_pos.dart';
import 'drive_copies.dart';
import 'player.dart';
import 'prefs.dart';
import 'store.dart';
import 'ui.dart';
import 'zoom_route.dart';

/// One download: which title it is (kept in the task), and how it stands.
class Dl {
  final Task task;
  final TaskStatus status;
  final double progress;
  final int size;
  final TaskException? exception;
  final Map<String, dynamic> m;
  Dl(this.task, this.status, this.progress, this.size, [this.exception]) : m = _meta(task);

  /// Why it didn't finish, in plain words (never the error's own text: it can quote the link).
  String get why {
    final e = exception;
    if (e is TaskHttpException) {
      final c = e.httpResponseCode;
      if (c == 401 || c == 403) return 'The link was refused (it may have run out). Try again for a new one.';
      if (c == 404 || c == 410) return 'The link is gone. Try again for a new one.';
      return 'The server answered with an error ($c). Try again.';
    }
    if (e is TaskConnectionException) return 'The connection dropped near the end, or the server closed it. Try again.';
    if (e is TaskFileSystemException) return 'It couldn\'t be saved on the phone (no room, or the file couldn\'t be moved into Downloads).';
    if (e is TaskResumeException) return 'It couldn\'t go on from where it stopped: the server doesn\'t allow it. Try again.';
    if (e is TaskUrlException) return 'The link isn\'t one the phone can download. Pick another copy.';
    // the phone's own reason (the owner, 2026-12-03: "TaskException" said nothing), any link taken out of it
    if (e != null) {
      final said = e.description.replaceAll(RegExp(r'\S*://\S*'), '').replaceAll(RegExp(r'\s+'), ' ').trim();
      return said.isEmpty ? 'It didn\'t finish. Try again.' : 'It didn\'t finish: $said';
    }
    if (status == TaskStatus.canceled) return 'Stopped.';
    return 'It didn\'t finish. Try again.';
  }

  static Map<String, dynamic> _meta(Task t) {
    try {
      return Map<String, dynamic>.from(jsonDecode(t.metaData) as Map);
    } catch (_) {
      return {};
    }
  }

  String get metaId => '${m['meta'] ?? ''}';
  String get videoId => '${m['video'] ?? ''}';
  String get type => '${m['type'] ?? 'movie'}';
  String get name => '${m['name'] ?? task.displayName}';
  String get poster => '${m['poster'] ?? ''}';
  String get backdrop => '${m['backdrop'] ?? ''}';
  String get thumb => '${m['thumb'] ?? ''}';
  String get epTitle => '${m['epTitle'] ?? ''}';
  String get quality => '${m['quality'] ?? ''}';
  int get season => (m['season'] as num?)?.toInt() ?? 0;
  int get episode => (m['episode'] as num?)?.toInt() ?? 0;
  bool get series => type == 'series';
  bool get done => status == TaskStatus.complete;
  bool get coming => status == TaskStatus.running || status == TaskStatus.enqueued || status == TaskStatus.waitingToRetry || status == TaskStatus.paused;
  String get line => series ? '$name · S$season E$episode${epTitle.isEmpty ? '' : ' · $epTitle'}' : name;
}

String gb(int b) {
  if (b <= 0) return '';
  final g = b / 1073741824;
  return g >= 1 ? '${g.toStringAsFixed(2)} GB' : '${(b / 1048576).toStringAsFixed(1)} MB';
}

/// The downloads, kept by the system's own downloader (they go on with the app in the background).
class Downloads extends ChangeNotifier {
  Downloads._();
  static final Downloads i = Downloads._();

  List<Dl> all = [];
  final Map<String, double> speed = {};
  StreamSubscription<TaskUpdate>? _sub;

  Future<void> start() async {
    await FileDownloader().trackTasks();
    FileDownloader().configureNotification(
      running: const TaskNotification('Downloading', '{displayName}'),
      complete: const TaskNotification('Downloaded', '{displayName}'),
      error: const TaskNotification('Download failed', '{displayName}'),
      progressBar: true,
    );
    // the iPhone's and iPad's own downloads (the system's said "cannot create file" at the end)
    if (Platform.isIOS) {
      OwnDownloads.i.changed = () => refresh();
      await OwnDownloads.i.start();
    }
    _sub ??= FileDownloader().updates.listen((u) {
      if (u is TaskProgressUpdate && u.networkSpeed > 0) speed[u.task.taskId] = u.networkSpeed;
      refresh();
    });
    await refresh();
  }

  Future<void> refresh() async {
    final recs = await FileDownloader().database.allRecords();
    all = [
      ...recs.map((r) => Dl(r.task, r.status, r.progress, r.expectedFileSize, r.exception)),
      for (final o in OwnDownloads.i.recs.values) Dl(o.task, o.status, o.progress, o.size, o.error),
    ];
    for (final o in OwnDownloads.i.recs.values) {
      if (o.speed > 0) {
        speed[o.task.taskId] = o.speed;
      } else {
        speed.remove(o.task.taskId);
      }
    }
    notifyListeners();
  }

  /// The download of this, coming or done (one that failed doesn't count: it can be asked again).
  Dl? of(String metaId, String videoId) {
    for (final d in all) {
      if (d.metaId == metaId && d.videoId == videoId && (d.done || d.coming)) return d;
    }
    return null;
  }

  /// Those that didn't finish, to try again or take off.
  List<Dl> get failed => all.where((d) => !d.done && !d.coming).toList();

  Future<String?> retry(Dl d) async {
    await delete(d);
    return get(title: Preview({'id': d.metaId, 'type': d.type, 'name': d.name, 'poster': d.poster, 'background': d.backdrop}), videoId: d.videoId,
        ep: d.series ? Episode({'id': d.videoId, 'season': d.season, 'episode': d.episode, 'title': d.epTitle, 'thumbnail': d.thumb}) : null,
        onePiece: true);
  }

  /// A film or an episode downloaded from its sources: a 1080p one first (light, sharp), else the first.
  /// With [choose], the ready copies are shown to pick from (quality and size, the owner, 2026-12-03); it
  /// answering null leaves it, and [cancelled] comes back.
  static const cancelled = '';

  Future<String?> get({required Preview title, required String videoId, Episode? ep, Future<Source?> Function(List<Source> ready)? choose, bool onePiece = false}) async {
    if (of(title.id, videoId) != null) return 'It\'s in Downloads already.';
    // only what's ready on your debrid service (Settings → Movies → Downloads from): no torrent to wait for
    // the old try that didn't finish, out of the way
    for (final d in failed.where((d) => d.metaId == title.id && d.videoId == videoId).toList()) {
      await delete(d);
    }
    final svc = AppPrefs.i.debrid;
    final every = await sources(Store.i.addons, title.type, videoId);
    if (every.isEmpty) return 'Your add-ons found no sources for this.';
    final list = every.where((x) => x.cachedOn(svc == 'any' ? '' : svc)).toList();
    if (list.isEmpty) {
      return 'None of the ${every.length} sources is ready on ${debridNames[svc] ?? 'your debrid service'} now: they would still have to be fetched.';
    }
    // those marked ready first, then 1080p (light, sharp), then any under 4K
    final marked = list.where((x) => x.markedReady).toList();
    final pool = marked.isNotEmpty ? marked : list;
    final Source s;
    if (choose != null) {
      final ready = [...list]..sort((a, b) => b.quality != a.quality ? b.quality - a.quality : b.bytes - a.bytes);
      final picked = await choose(ready.take(14).toList());
      if (picked == null) return cancelled;
      s = picked;
    } else {
      s = pool.firstWhere((x) => x.quality == 1080, orElse: () => pool.firstWhere((x) => x.quality > 0 && x.quality < 2160, orElse: () => pool.first));
    }
    final ext = RegExp(r'\.(mkv|mp4|avi|webm|m4v)$', caseSensitive: false).firstMatch(Uri.parse(s.url).path)?.group(0) ?? '.mkv';
    final base = '${title.name}${ep == null ? '' : ' S${ep.season}E${ep.episode}'}'.replaceAll(RegExp(r'[^A-Za-z0-9 ._-]'), '').trim();
    // in 4 pieces at once (the owner, 2026-12-03: slow from TorBox, which holds each connection back); a try
    // again after a failure in one piece, as the server may not allow pieces
    final meta = jsonEncode({
      'meta': title.id,
      'video': videoId,
      'type': title.type,
      'name': title.name,
      'poster': title.poster,
      'backdrop': title.backdrop,
      'quality': s.qualityLabel,
      if (onePiece) 'one': true,
      if (ep != null) ...{'season': ep.season, 'episode': ep.episode, 'epTitle': ep.title, 'thumb': ep.thumbnail},
    });
    final name0 = '${base.isEmpty ? 'video' : base} ${DateTime.now().millisecondsSinceEpoch % 100000}$ext';
    final shown = ep == null ? title.name : '${title.name} · S${ep.season} E${ep.episode}';
    final task = onePiece
        ? DownloadTask(
            url: s.url,
            headers: s.headers,
            filename: name0,
            directory: 'Downloads',
            baseDirectory: BaseDirectory.applicationDocuments,
            updates: Updates.statusAndProgress,
            allowPause: true,
            retries: 0,
            displayName: shown,
            metaData: meta)
        : ParallelDownloadTask(
            url: s.url,
            headers: s.headers,
            chunks: 4,
            filename: name0,
            directory: 'Downloads',
            baseDirectory: BaseDirectory.applicationDocuments,
            updates: Updates.statusAndProgress,
            allowPause: true,
            retries: 0,
            displayName: shown,
            metaData: meta);
    if (Platform.isIOS) {
      // Lumen's own: kept going while Lumen is open
      await OwnDownloads.i.add(DownloadTask(
          url: s.url, filename: name0, directory: 'Downloads', baseDirectory: BaseDirectory.applicationDocuments, displayName: shown, metaData: meta), s.headers);
      await refresh();
      return 'Downloading. Keep Lumen open while it downloads: it pauses when you leave and goes on when you come back.';
    }
    final ok = await FileDownloader().enqueue(task);
    await refresh();
    return ok ? null : 'The download didn\'t start.';
  }

  Future<void> pause(Dl d) async {
    if (OwnDownloads.i.recs.containsKey(d.task.taskId)) {
      OwnDownloads.i.pause(d.task.taskId);
      return;
    }
    if (d.task is DownloadTask) await FileDownloader().pause(d.task as DownloadTask);
    await refresh();
  }

  Future<void> resume(Dl d) async {
    if (OwnDownloads.i.recs.containsKey(d.task.taskId)) {
      OwnDownloads.i.resume(d.task.taskId);
      return;
    }
    if (d.task is DownloadTask) await FileDownloader().resume(d.task as DownloadTask);
    await refresh();
  }

  Future<void> delete(Dl d) async {
    if (OwnDownloads.i.recs.containsKey(d.task.taskId)) {
      await OwnDownloads.i.remove(d.task.taskId);
      await refresh();
      return;
    }
    await FileDownloader().cancelTaskWithId(d.task.taskId);
    try {
      final f = File(await d.task.filePath());
      if (await f.exists()) await f.delete();
    } catch (_) {}
    await FileDownloader().database.deleteRecordWithId(d.task.taskId);
    await refresh();
  }

  Future<void> play(BuildContext context, Dl d) async {
    final String path;
    try {
      final own = OwnDownloads.i.recs[d.task.taskId];
      path = own != null ? await own.path() : await d.task.filePath();
    } on FileSystemException catch (e) {
      // kept on the drive, and it isn't plugged in
      if (context.mounted) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(e.message)));
      return;
    }
    if (!context.mounted) return;
    final title = Preview({'id': d.metaId, 'type': d.type, 'name': d.name, 'poster': d.poster, 'background': d.backdrop});
    final was = Store.i.progress[d.metaId];
    // where the download itself was left (offline too), else Continue watching's
    final mine = await DlPos.at(d.videoId.isEmpty ? d.metaId : d.videoId);
    if (!context.mounted) return;
    Navigator.of(context).push(MaterialPageRoute(
        builder: (_) => PlayerPage(
              title: title,
              videoId: d.videoId,
              what: d.series ? 'S${d.season} E${d.episode}${d.epTitle.isEmpty ? '' : ' · ${d.epTitle}'}' : '',
              // the file's own path, not a file:// address (its spaces encoded): it stayed on Loading
              sources: [Source('Downloaded', {'name': 'On this device', 'title': d.quality, 'url': path})],
              startMs: mine > 0 ? mine : (was != null && was.videoId == d.videoId ? was.posMs : 0),
            )));
  }
}

// ---- the Downloads page, as the owner showed it: what's coming, then each title -------------------------

class DownloadsPage extends StatefulWidget {
  const DownloadsPage({super.key});
  @override
  State<DownloadsPage> createState() => _DownloadsPageState();
}

class _DownloadsPageState extends State<DownloadsPage> {
  String filter = 'all';

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: Downloads.i,
      builder: (context, _) {
        final all = Downloads.i.all.where((d) => filter == 'all' || (filter == 'series') == d.series).toList();
        final coming = all.where((d) => d.coming).toList();
        final done = all.where((d) => d.done).toList();
        final failed = all.where((d) => !d.done && !d.coming).toList();
        // the downloaded ones by title
        final byTitle = <String, List<Dl>>{};
        for (final d in done) {
          byTitle.putIfAbsent(d.metaId, () => []).add(d);
        }
        return Scaffold(
          backgroundColor: Ink2.page,
          body: SafeArea(
            child: ListView(
              padding: const EdgeInsets.fromLTRB(20, 16, 20, 40),
              children: [
                Row(children: [
                  // opened from Settings: a way back beside the title
                  if (Navigator.of(context).canPop())
                    Padding(padding: const EdgeInsets.only(right: 6), child: IconButton(icon: const Icon(Icons.arrow_back_rounded), onPressed: () => Navigator.of(context).pop())),
                  const Text('Downloads', style: TextStyle(fontSize: 30, fontWeight: FontWeight.w700)),
                  const Spacer(),
                  // everything downloaded to the drive at once, one picker (the owner, 2026-12-06)
                  if (Platform.isIOS && all.any((d) => d.done))
                    TextButton.icon(
                      onPressed: () {
                        final done = all.where((d) => d.done).toList();
                        moveToDrive(context, done, done: done.length == 1 ? '${done.first.line} is' : '${done.length} downloads are');
                      },
                      style: TextButton.styleFrom(foregroundColor: Colors.white),
                      icon: const Icon(Icons.usb_rounded, size: 20),
                      label: const Text('Move all', style: TextStyle(fontWeight: FontWeight.w600)),
                    ),
                  // leftover film files freed from here (the owner, 2026-12-06); downloads always go to this device,
                  // so the Save to choice is gone
                  const FreeSpaceButton(),
                ]),
                const SizedBox(height: 10),
                Wrap(spacing: 8, children: [
                  for (final f in const [['all', 'All'], ['movie', 'Movies'], ['series', 'Series']])
                    ChoiceChip(label: Text(f[1]), selected: filter == f[0], onSelected: (_) => setState(() => filter = f[0])),
                ]),
                if (all.isEmpty && DriveCopies.i.items.isEmpty)
                  const Padding(
                    padding: EdgeInsets.only(top: 60),
                    child: Text('Nothing downloaded yet. On a film or an episode, tap the download button.', style: TextStyle(color: Ink2.soft)),
                  ),
                if (coming.isNotEmpty) ...[
                  const SizedBox(height: 22),
                  Text('Downloading · ${coming.length}', style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w600)),
                  const Divider(color: Colors.white12),
                  for (final d in coming) _ComingRow(d),
                ],
                if (failed.isNotEmpty) ...[
                  const SizedBox(height: 22),
                  Text('Didn\'t finish · ${failed.length}', style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w600)),
                  const Divider(color: Colors.white12),
                  for (final d in failed)
                    ListTile(
                      contentPadding: EdgeInsets.zero,
                      leading: const Icon(Icons.error_outline_rounded, color: Colors.orangeAccent),
                      title: Text(d.line, maxLines: 1, overflow: TextOverflow.ellipsis),
                      subtitle: Text(d.why, style: const TextStyle(color: Ink2.faint)),
                      trailing: Row(mainAxisSize: MainAxisSize.min, children: [
                        IconButton(
                          tooltip: 'Try again',
                          icon: const Icon(Icons.refresh_rounded),
                          onPressed: () async {
                            final err = await Downloads.i.retry(d);
                            if (err != null && context.mounted) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(err)));
                          },
                        ),
                        IconButton(tooltip: 'Take off', icon: const Icon(Icons.close_rounded), onPressed: () => Downloads.i.delete(d)),
                      ]),
                    ),
                ],
                if (Platform.isIOS) const DriveSection(),
                if (byTitle.isNotEmpty) ...[
                  const SizedBox(height: 22),
                  const Text('Downloaded', style: TextStyle(fontSize: 17, fontWeight: FontWeight.w600)),
                  const Divider(color: Colors.white12),
                  for (final e in byTitle.entries) _TitleRow(e.value),
                ],
              ],
            ),
          ),
        );
      },
    );
  }
}

class _ComingRow extends StatelessWidget {
  final Dl d;
  const _ComingRow(this.d);
  @override
  Widget build(BuildContext context) {
    final sp = Downloads.i.speed[d.task.taskId] ?? -1;
    final got = d.size > 0 && d.progress > 0 ? (d.size * d.progress).round() : 0;
    final bits = [
      if (d.size > 0) '${gb(got)} of ${gb(d.size)}',
      if (sp > 0 && d.status == TaskStatus.running) '${sp.toStringAsFixed(1)} MB/s',
      if (d.status == TaskStatus.paused) 'Paused',
      if (d.quality.isNotEmpty) d.quality,
    ];
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 8),
      child: Row(children: [
        Pic(d.thumb.isNotEmpty ? d.thumb : d.backdrop, width: 112, height: 63),
        const SizedBox(width: 12),
        Expanded(
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text(d.line, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w600)),
            const SizedBox(height: 6),
            LinearProgressIndicator(value: d.progress > 0 ? d.progress : null, minHeight: 3, color: Ink2.accent, backgroundColor: Colors.white12),
            const SizedBox(height: 5),
            Text(bits.join(' · '), style: const TextStyle(color: Ink2.soft, fontSize: 12)),
          ]),
        ),
        RoundIcon(d.status == TaskStatus.paused ? Icons.play_arrow_rounded : Icons.pause_rounded,
            () => d.status == TaskStatus.paused ? Downloads.i.resume(d) : Downloads.i.pause(d)),
        const SizedBox(width: 6),
        RoundIcon(Icons.close_rounded, () => Downloads.i.delete(d)),
      ]),
    );
  }
}

class _TitleRow extends StatelessWidget {
  final List<Dl> eps;
  const _TitleRow(this.eps);
  @override
  Widget build(BuildContext context) {
    final d = eps.first;
    final size = eps.fold<int>(0, (a, b) => a + b.size);
    final sub = d.series ? '${eps.length} episode${eps.length == 1 ? '' : 's'} · ${gb(size)}' : '${d.quality.isEmpty ? '' : '${d.quality} · '}${gb(size)}';
    return InkWell(
      onTap: () => d.series
          ? Navigator.of(context).push(MaterialPageRoute(builder: (_) => DownloadedTitlePage(metaId: d.metaId)))
          : Downloads.i.play(context, d),
      onLongPress: d.series ? () => _seriesMenu(context, eps) : () => _itemMenu(context, d),
      child: Padding(
        padding: const EdgeInsets.symmetric(vertical: 8),
        child: Row(children: [
          Pic(d.backdrop.isNotEmpty ? d.backdrop : d.poster, width: 140, height: 79, keep: true),
          const SizedBox(width: 14),
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(d.name, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w600)),
              const SizedBox(height: 4),
              Text(sub, style: const TextStyle(color: Ink2.soft, fontSize: 12.5)),
            ]),
          ),
          Icon(d.series ? Icons.chevron_right_rounded : Icons.play_arrow_rounded, color: Colors.white70),
        ]),
      ),
    );
  }
}

/// Held on a download: copy it to a drive (the picker writes it there), or delete it.
Future<void> _itemMenu(BuildContext context, Dl d) async {
  final pick = await showModalBottomSheet<String>(
    context: context,
    backgroundColor: const Color(0xFF17171A),
    builder: (c) => SafeArea(
      child: Column(mainAxisSize: MainAxisSize.min, children: [
        if (Platform.isIOS)
          ListTile(
              leading: const Icon(Icons.usb_rounded),
              title: const Text('Move to a drive'),
              subtitle: const Text('Moved: it leaves this device, and stays in Lumen under On your drive'),
              onTap: () => Navigator.pop(c, 'copy')),
        ListTile(leading: const Icon(Icons.delete_outline_rounded), title: const Text('Delete'), onTap: () => Navigator.pop(c, 'delete')),
      ]),
    ),
  );
  if (!context.mounted) return;
  if (pick == 'delete') return _deleteOne(context, d);
  if (pick != 'copy') return;
  String path;
  try {
    path = await (OwnDownloads.i.recs[d.task.taskId]?.path() ?? d.task.filePath());
  } catch (_) {
    if (context.mounted) ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text("This download's file isn't here.")));
    return;
  }
  final went = await LumenFolder.export([path]);
  // the move finishes even when this page went away while the iPad copied (the owner, 2026-12-06: a film moved
  // to the drive stayed on the iPad)
  if (went == null || went.isEmpty) return;
  // kept in the app, played from the drive (the owner, 2026-12-05), and gone from here at once: it was moved
  await DriveCopies.i.add({
    'bookmark': went.first['bookmark'] ?? '',
    'file': went.first['name'] ?? '',
    'metaId': d.metaId,
    'type': d.type,
    'name': d.name,
    'line': d.line,
    'poster': d.poster,
    'backdrop': d.backdrop,
    'videoId': d.videoId,
    'quality': d.quality,
    'what': d.series ? 'S${d.season} E${d.episode}${d.epTitle.isEmpty ? '' : ' · ${d.epTitle}'}' : '',
  });
  await Downloads.i.delete(d);
  if (context.mounted) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text('${d.line} is on the drive now. It\'s under On your drive.')));
}

/// Held on a series: all its episodes moved to a drive at once (the owner, 2026-12-05: one by one was slow), or deleted.
Future<void> _seriesMenu(BuildContext context, List<Dl> eps) async {
  final d = eps.first;
  final pick = await showModalBottomSheet<String>(
    context: context,
    backgroundColor: const Color(0xFF17171A),
    builder: (c) => SafeArea(
      child: Column(mainAxisSize: MainAxisSize.min, children: [
        if (Platform.isIOS)
          ListTile(
              leading: const Icon(Icons.usb_rounded),
              title: Text('Move all ${eps.length} episodes to a drive'),
              subtitle: const Text('They leave this device, and stay in Lumen under On your drive'),
              onTap: () => Navigator.pop(c, 'copy')),
        ListTile(leading: const Icon(Icons.delete_outline_rounded), title: Text('Delete all ${eps.length} episodes'), onTap: () => Navigator.pop(c, 'delete')),
      ]),
    ),
  );
  if (!context.mounted || pick == null) return;
  if (pick == 'delete') {
    final yes = await showDialog<bool>(
      context: context,
      builder: (c) => AlertDialog(
        title: Text('Delete ${d.name}?'),
        content: Text('All ${eps.length} episodes go from this device.'),
        actions: [
          TextButton(onPressed: () => Navigator.pop(c, false), child: const Text('Cancel')),
          TextButton(onPressed: () => Navigator.pop(c, true), child: const Text('Delete')),
        ],
      ),
    );
    if (yes == true) for (final e in eps) await Downloads.i.delete(e);
    return;
  }
  await moveToDrive(context, eps, done: '${d.name}: ${eps.length} episodes');
}

Future<void> _deleteOne(BuildContext context, Dl d) async {
  final yes = await showDialog<bool>(
    context: context,
    builder: (c) => AlertDialog(
      title: Text('Delete ${d.line}?'),
      content: const Text('It goes from this device. You can download it again later.'),
      actions: [
        TextButton(onPressed: () => Navigator.pop(c, false), child: const Text('Cancel')),
        TextButton(onPressed: () => Navigator.pop(c, true), child: const Text('Delete')),
      ],
    ),
  );
  if (yes == true) await Downloads.i.delete(d);
}

/// A series' downloaded episodes by season, and its other episodes to download (as the owner's pictures).
class DownloadedTitlePage extends StatefulWidget {
  final String metaId;
  const DownloadedTitlePage({super.key, required this.metaId});
  @override
  State<DownloadedTitlePage> createState() => _DownloadedTitlePageState();
}

class _DownloadedTitlePageState extends State<DownloadedTitlePage> {
  bool more = false;
  Meta? m;
  int season = -1;

  Future<void> _loadMeta(Dl d) async {
    if (m != null) return;
    final got = await meta(Store.i.addons, d.type, d.metaId);
    if (!mounted) return;
    setState(() {
      m = got;
      if (got != null && season < 0) season = d.season;
    });
  }

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: Downloads.i,
      builder: (context, _) {
        final eps = Downloads.i.all.where((x) => x.metaId == widget.metaId).toList()..sort((a, b) => a.season != b.season ? a.season - b.season : a.episode - b.episode);
        if (eps.isEmpty) {
          return Scaffold(backgroundColor: Ink2.page, appBar: AppBar(backgroundColor: Ink2.page), body: const Center(child: Text('Nothing downloaded here any more.')));
        }
        final d = eps.first;
        final done = eps.where((x) => x.done).toList();
        final size = done.fold<int>(0, (a, b) => a + b.size);
        final seasons = done.map((x) => x.season).toSet().toList()..sort();
        if (season < 0) season = seasons.isNotEmpty ? seasons.first : d.season;
        return Scaffold(
          backgroundColor: Ink2.page,
          appBar: AppBar(backgroundColor: Ink2.bar, title: const Text('Downloads')),
          body: ListView(
            padding: const EdgeInsets.fromLTRB(20, 8, 20, 40),
            children: [
              Row(children: [
                Pic(d.backdrop.isNotEmpty ? d.backdrop : d.poster, width: 150, height: 85, keep: true),
                const SizedBox(width: 16),
                Expanded(
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    Text(d.name, style: const TextStyle(fontSize: 24, fontWeight: FontWeight.w700)),
                    Text('${done.length} episode${done.length == 1 ? '' : 's'} · ${gb(size)}', style: const TextStyle(color: Ink2.soft)),
                  ]),
                ),
              ]),
              const SizedBox(height: 14),
              Wrap(spacing: 8, runSpacing: 8, children: [
                for (final s in seasons) ChoiceChip(label: Text(s == 0 ? 'Specials' : 'Season $s'), selected: !more && season == s, onSelected: (_) => setState(() {
                      season = s;
                      more = false;
                    })),
                PillButton(more ? Icons.download_done_rounded : Icons.download_rounded, more ? 'Downloaded' : 'Download more episodes', () {
                  setState(() => more = !more);
                  _loadMeta(d);
                }),
                PillButton(Icons.open_in_new_rounded, 'Open its page', () {
                  Navigator.of(context).push(ZoomRoute(builder: (_) => DetailsPage(Preview({'id': d.metaId, 'type': d.type, 'name': d.name, 'poster': d.poster, 'background': d.backdrop}))));
                }),
                PillButton(Icons.delete_outline_rounded, 'Delete all', () async {
                  final yes = await showDialog<bool>(
                    context: context,
                    builder: (c) => AlertDialog(
                      title: Text('Delete every episode of ${d.name}?'),
                      content: const Text('They go from this device.'),
                      actions: [
                        TextButton(onPressed: () => Navigator.pop(c, false), child: const Text('Cancel')),
                        TextButton(onPressed: () => Navigator.pop(c, true), child: const Text('Delete all')),
                      ],
                    ),
                  );
                  if (yes == true) {
                    for (final x in eps) {
                      await Downloads.i.delete(x);
                    }
                  }
                }),
              ]),
              const SizedBox(height: 18),
              if (!more) ...[
                Text('${season == 0 ? 'Specials' : 'Season $season'} · ${done.where((x) => x.season == season).length} episodes · ${gb(done.where((x) => x.season == season).fold<int>(0, (a, b) => a + b.size))}',
                    style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w600)),
                const SizedBox(height: 8),
                for (final x in done.where((x) => x.season == season))
                  _EpisodeRow(
                    thumb: x.thumb,
                    title: '${x.episode}. ${x.epTitle}',
                    sub: [x.quality, gb(x.size)].where((s) => s.isNotEmpty).join(' · '),
                    trailing: [
                      RoundIcon(Icons.play_arrow_rounded, () => Downloads.i.play(context, x)),
                      const SizedBox(width: 6),
                      RoundIcon(Icons.more_horiz_rounded, () => _itemMenu(context, x)),
                    ],
                  ),
              ] else
                _moreEpisodes(context, d),
            ],
          ),
        );
      },
    );
  }

  Widget _moreEpisodes(BuildContext context, Dl d) {
    final mm = m;
    if (mm == null) return const Padding(padding: EdgeInsets.all(30), child: Center(child: CircularProgressIndicator()));
    final ss = mm.seasons;
    if (!ss.contains(season) && ss.isNotEmpty) season = ss.first;
    final list = mm.episodes.where((e) => e.season == season).toList()..sort((a, b) => a.episode - b.episode);
    return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
      Wrap(spacing: 8, children: [
        for (final s in ss) ChoiceChip(label: Text(s == 0 ? 'Specials' : 'Season $s'), selected: season == s, onSelected: (_) => setState(() => season = s)),
      ]),
      const SizedBox(height: 12),
      Row(children: [
        Expanded(child: Text('${season == 0 ? 'Specials' : 'Season $season'} · ${list.length} episodes', style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w600))),
        PillButton(Icons.download_rounded, 'Download all', () async {
          for (final e in list) {
            if (Downloads.i.of(mm.id, e.id) == null) await Downloads.i.get(title: mm, videoId: e.id, ep: e);
          }
        }),
      ]),
      const SizedBox(height: 8),
      for (final e in list)
        _EpisodeRow(
          thumb: e.thumbnail,
          title: '${e.episode}. ${e.title}',
          sub: e.overview,
          trailing: [
            Builder(builder: (context) {
              final have = Downloads.i.of(mm.id, e.id);
              return RoundIcon(have == null ? Icons.download_rounded : (have.done ? Icons.download_done_rounded : Icons.downloading_rounded), () async {
                if (have != null) return;
                final err = await Downloads.i.get(title: mm, videoId: e.id, ep: e);
                if (err != null && context.mounted) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(err)));
              });
            }),
          ],
        ),
    ]);
  }
}

class _EpisodeRow extends StatelessWidget {
  final String thumb, title, sub;
  final List<Widget> trailing;
  const _EpisodeRow({required this.thumb, required this.title, required this.sub, required this.trailing});
  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 7),
      child: Row(children: [
        Pic(thumb, width: 150, height: 85, keep: true),
        const SizedBox(width: 14),
        Expanded(
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text(title, style: const TextStyle(fontWeight: FontWeight.w600, fontSize: 15)),
            const SizedBox(height: 4),
            Text(sub, maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Ink2.soft, fontSize: 12.5)),
          ]),
        ),
        ...trailing,
      ]),
    );
  }
}

/// What's wrong with a downloaded file before it's played, in plain words; null when it looks like a video.
/// Looks at its first bytes (a page or a playlist saved instead of the film) and where its pieces meet (a
/// server that sent the whole file for each piece: the start found again inside it).
Future<String?> fileTrouble(String path) async {
  // read here and now, not handed to the phone's file threads (with no internet they were held up)
  RandomAccessFile? f;
  try {
    final file = File(path);
    if (!file.existsSync()) return "The file isn't on this phone any more. Download it again.";
    final len = file.lengthSync();
    if (len < 1024 * 1024) return 'The file is too small to be the video. Download it again.';
    f = file.openSync();
    final head = f.readSync(4096);
    if (head.every((b) => b == 0)) return 'The file is damaged (its start is empty). Download it again.';
    final text = String.fromCharCodes(head.take(16)).trimLeft();
    if (text.startsWith('<') || text.startsWith('{')) return 'What was saved is a web page, not the video. Try another source.';
    if (text.startsWith('#EXTM3U')) return 'What was saved is a list of links, not the video. Try another source.';
    final known = (head[0] == 0x1A && head[1] == 0x45 && head[2] == 0xDF && head[3] == 0xA3) ||
        const ['ftyp', 'moov', 'free', 'mdat', 'wide', 'skip'].contains(String.fromCharCodes(head.sublist(4, 8))) ||
        head[0] == 0x47 ||
        String.fromCharCodes(head.sublist(0, 4)) == 'RIFF' ||
        String.fromCharCodes(head.sublist(0, 3)) == 'FLV';
    if (!known) return null; // not one it knows: the player tries it
    // the start of the file found again where a piece begins: put together wrong
    final each = len ~/ 4;
    for (var k = 1; k < 4; k++) {
      f.setPositionSync(k * each);
      final b = f.readSync(16);
      if (b.length == 16 && List.generate(16, (i) => b[i] == head[i]).every((x) => x)) {
        return 'The file came out damaged when its pieces were put together. Delete it and download it again.';
      }
    }
    return null;
  } catch (_) {
    return "Lumen couldn't read the file on this phone.";
  } finally {
    f?.closeSync();
  }
}

/// A downloaded file handed to the player as a stream from this phone itself (127.0.0.1, nothing leaves it):
/// opened as a file, the player sat on Loading while VLC played the same file (the owner, 2026-12-03), and
/// it plays what comes over a link.
class LocalServe {
  static HttpServer? _server;
  static final Map<String, String> _files = {};

  static Future<String> link(String path) async {
    // made again each time: iOS may have closed it while Lumen was away
    try {
      await _server?.close(force: true);
    } catch (_) {}
    final s = await HttpServer.bind(InternetAddress.loopbackIPv4, 0);
    _server = s;
    s.listen(_answer, onError: (_) {});
    final key = '${DateTime.now().microsecondsSinceEpoch}';
    _files
      ..clear()
      ..[key] = path;
    final dot = path.lastIndexOf('.');
    final ext = dot > path.lastIndexOf('/') ? path.substring(dot) : '';
    return 'http://127.0.0.1:${s.port}/$key$ext';
  }

  static Future<void> _answer(HttpRequest q) async {
    final res = q.response;
    try {
      final seg = q.uri.pathSegments.isEmpty ? '' : q.uri.pathSegments.first;
      final key = seg.contains('.') ? seg.substring(0, seg.indexOf('.')) : seg;
      final path = _files[key];
      if (path == null) {
        res.statusCode = 404;
        return;
      }
      final f = File(path);
      final len = f.lengthSync();
      var from = 0, to = len - 1;
      final r = RegExp(r'bytes=(\d*)-(\d*)').firstMatch(q.headers.value('range') ?? '');
      if (r != null) {
        if (r.group(1)!.isNotEmpty) {
          from = int.parse(r.group(1)!);
          if (r.group(2)!.isNotEmpty) to = int.parse(r.group(2)!).clamp(0, len - 1);
        } else if (r.group(2)!.isNotEmpty) {
          from = (len - int.parse(r.group(2)!)).clamp(0, len - 1);
        }
        if (from >= len) {
          res.statusCode = 416;
          res.headers.set('Content-Range', 'bytes */$len');
          return;
        }
        res.statusCode = 206;
        res.headers.set('Content-Range', 'bytes $from-$to/$len');
      }
      final lower = path.toLowerCase();
      res.headers.contentType = ContentType.parse(lower.endsWith('.mp4') || lower.endsWith('.m4v')
          ? 'video/mp4'
          : lower.endsWith('.webm')
              ? 'video/webm'
              : lower.endsWith('.avi')
                  ? 'video/x-msvideo'
                  : 'video/x-matroska');
      res.headers.set('Accept-Ranges', 'bytes');
      res.contentLength = to - from + 1;
      if (q.method == 'HEAD') return;
      await res.addStream(f.openRead(from, to + 1));
    } catch (_) {
      // the player let go mid-way (a seek): nothing to say
    } finally {
      try {
        await res.close();
      } catch (_) {}
    }
  }
}

/// Where new downloads go: this device, or a folder picked once on a drive (an iPad's USB drive). Picked once,
/// it isn't asked again: while the drive is plugged in they go there; unplugged, here.
class _SaveTo extends StatefulWidget {
  const _SaveTo();
  @override
  State<_SaveTo> createState() => _SaveToState();
}

class _SaveToState extends State<_SaveTo> {
  String? name;
  bool there = false;

  @override
  void initState() {
    super.initState();
    _read();
  }

  Future<void> _read() async {
    final n = await LumenFolder.name();
    final p = n == null ? null : await LumenFolder.path();
    if (mounted) setState(() {
      name = n;
      there = p != null;
    });
  }

  Future<void> _choose() async {
    final pick = await showModalBottomSheet<String>(
      context: context,
      backgroundColor: const Color(0xFF141416),
      builder: (c) => SafeArea(
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          const ListTile(title: Text('Save downloads to', style: TextStyle(fontWeight: FontWeight.w700))),
          ListTile(
            leading: const Icon(Icons.tablet_mac_rounded),
            title: const Text('This device'),
            trailing: name == null ? const Icon(Icons.check_rounded) : null,
            onTap: () => Navigator.pop(c, 'here'),
          ),
          ListTile(
            leading: const Icon(Icons.usb_rounded),
            title: Text(name == null ? 'A folder on a drive…' : 'Folder: $name'),
            subtitle: const Text('Picked once. While the drive is plugged in, downloads go there by themselves.', style: TextStyle(color: Ink2.faint)),
            trailing: name != null ? const Icon(Icons.check_rounded) : null,
            onTap: () => Navigator.pop(c, 'drive'),
          ),
          if (name != null)
            ListTile(leading: const Icon(Icons.folder_open_rounded), title: const Text('Pick another folder'), onTap: () => Navigator.pop(c, 'drive')),
        ]),
      ),
    );
    if (pick == 'here') await LumenFolder.clear();
    if (pick == 'drive' && mounted) {
      // how Files picks a folder: tapping one goes into it; Open (top right) chooses the one you're in (the owner,
      // 2026-12-05, couldn't choose one)
      final go = await showDialog<bool>(
        context: context,
        builder: (c) => AlertDialog(
          title: const Text('Choosing the folder'),
          content: const Text('In the window that opens, tap the drive under Locations, then go into the folder you want '
              '(or stay at the top of the drive). Then tap Open, at the top right, to choose the folder you\'re in.\n\n'
              'Tapping a folder only opens it; Open is what chooses it. You can make a new folder there first.'),
          actions: [
            TextButton(onPressed: () => Navigator.pop(c, false), child: const Text('Cancel')),
            FilledButton(onPressed: () => Navigator.pop(c, true), child: const Text('Got it')),
          ],
        ),
      );
      if (go == true) {
        final got = await LumenFolder.pick();
        if (got == null && mounted) {
          ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(LumenFolder.lastError ?? 'No folder was chosen. Go into the folder, then tap Open at the top right.')));
        }
      }
    }
    await _read();
  }

  @override
  Widget build(BuildContext context) {
    final where = name == null ? 'This device' : there ? '$name (plugged in)' : '$name — not plugged in: this device for now';
    return ListTile(
      contentPadding: EdgeInsets.zero,
      leading: Icon(name == null ? Icons.tablet_mac_rounded : Icons.usb_rounded, color: there || name == null ? Colors.white : Colors.orangeAccent),
      title: const Text('Save to', style: TextStyle(fontWeight: FontWeight.w600)),
      subtitle: Text(where, style: const TextStyle(color: Ink2.soft)),
      trailing: const Icon(Icons.chevron_right_rounded),
      onTap: _choose,
    );
  }
}

/// Downloads moved to a drive with one picker for all (the owner, 2026-12-06: fewer steps): each kept under
/// On your drive and gone from this device. [done] names them in the word after.
Future<void> moveToDrive(BuildContext context, List<Dl> eps, {required String done}) async {
  final paths = <String>[];
  final have = <Dl>[];
  for (final e in eps) {
    try {
      paths.add(await (OwnDownloads.i.recs[e.task.taskId]?.path() ?? e.task.filePath()));
      have.add(e);
    } catch (_) {}
  }
  if (paths.isEmpty) return;
  final went = await LumenFolder.export(paths);
  if (went == null || went.isEmpty) return;
  for (var k = 0; k < have.length; k++) {
    final e = have[k];
    final w = k < went.length ? went[k] : const <String, String>{};
    await DriveCopies.i.add({
      'bookmark': w['bookmark'] ?? '',
      'file': w['name'] ?? '',
      'metaId': e.metaId,
      'type': e.type,
      'name': e.name,
      'line': e.line,
      'poster': e.poster,
      'backdrop': e.backdrop,
      'videoId': e.videoId,
      'quality': e.quality,
      'what': e.series ? 'S${e.season} E${e.episode}${e.epTitle.isEmpty ? '' : ' · ${e.epTitle}'}' : '',
    });
    await Downloads.i.delete(e);
  }
  if (context.mounted) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text('$done on the drive now, under On your drive.')));
}
