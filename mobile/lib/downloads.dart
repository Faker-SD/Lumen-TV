import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:background_downloader/background_downloader.dart';
import 'package:flutter/material.dart';
import 'package:shared_preferences/shared_preferences.dart';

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
import 'tab_seen.dart';

part 'download_sheet.dart';
part 'downloads_page.dart';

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
  Preview get title => Preview({'id': metaId, 'type': type, 'name': name, 'poster': poster, 'background': backdrop});
  Episode? get ep => series ? Episode({'id': videoId, 'season': season, 'episode': episode, 'title': epTitle, 'thumbnail': thumb}) : null;
  /// The size it was asked in, for asking again.
  DlKind get kind => quality == '4K' || quality == '2K' ? DlKind.best : quality == '1080p' ? DlKind.good : DlKind.small;
  String get line => series ? '$name · S$season E$episode${epTitle.isEmpty ? '' : ' · $epTitle'}' : name;
}

String gb(int b) {
  if (b <= 0) return '';
  final g = b / 1073741824;
  return g >= 1 ? '${g.toStringAsFixed(g >= 100 ? 0 : 1)} GB' : '${(b / 1048576).round()} MB';
}

/// The downloads, kept by the system's own downloader (they go on with the app in the background).
class Downloads extends ChangeNotifier {
  Downloads._();
  static final Downloads i = Downloads._();

  List<Dl> all = [];
  final Map<String, double> speed = {};
  StreamSubscription<TaskUpdate>? _sub;

  Future<void> start() async {
    await DlPrefs.i.load();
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
    _stayOn();
    notifyListeners();
    _renew();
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
    return get(title: d.title, videoId: d.videoId, ep: d.ep, kind: d.kind, onePiece: true);
  }

  static const cancelled = '';

  /// Titles whose copies are being looked for now, by [Dl.videoId]: their button turns.
  final Set<String> finding = {};

  /// How many times one was played and left: where it stopped is read again.
  int plays = 0;

  /// The copies of a title ready to come down now, in the add-ons' order; or why there are none, in plain words.
  Future<(List<Source>, String?)> ready(Preview title, String videoId) async {
    // only what's ready on your debrid service (Settings → Movies → Downloads from): no torrent to wait for
    final svc = AppPrefs.i.debrid;
    final every = await sources(Store.i.addons, title.type, videoId);
    if (every.isEmpty) return (const <Source>[], 'Your add-ons found no copies of this.');
    final list = every.where((x) => !x.unplayable && x.cachedOn(svc == 'any' ? '' : svc)).toList();
    if (list.isEmpty) return (const <Source>[], 'No copy is ready on ${debridNames[svc] ?? 'your debrid service'} yet. Try again later, or another title.');
    return (list, null);
  }

  /// A film or an episode brought down in the size asked for in Settings, with no question (a season's episodes, the
  /// player's button). Null when it's on its way, else why not.
  Future<String?> get({required Preview title, required String videoId, Episode? ep, DlKind? kind, bool onePiece = false, bool again = false}) async {
    if (of(title.id, videoId) != null) return 'It\'s in Downloads already.';
    if (!finding.add(videoId)) return null;
    notifyListeners();
    try {
      final (list, bad) = await ready(title, videoId);
      if (bad != null) return bad;
      final s = pickCopy(list, kind ?? (DlPrefs.i.kind == DlKind.ask ? DlKind.good : DlPrefs.i.kind), series: ep != null);
      return await begin(title: title, videoId: videoId, ep: ep, s: s, onePiece: onePiece, again: again);
    } finally {
      finding.remove(videoId);
      notifyListeners();
    }
  }

  /// A season's episodes one after another, each looked for as its turn comes. How many are on their way.
  Future<int> season(Preview title, List<Episode> eps, DlKind kind) async {
    var n = 0;
    for (final e in eps) {
      if (of(title.id, e.id) != null) continue;
      if (await get(title: title, videoId: e.id, ep: e, kind: kind) == null) n++;
    }
    return n;
  }

  /// [s] on its way. Null when it is, else why not.
  Future<String?> begin({required Preview title, required String videoId, Episode? ep, required Source s, bool onePiece = false, bool again = false}) async {
    // the old try that didn't finish, out of the way
    for (final d in failed.where((d) => d.metaId == title.id && d.videoId == videoId).toList()) {
      await delete(d);
    }
    // said before, not after an hour (half a GB is left for the device itself)
    final room = await LumenFolder.room();
    if (room != null && s.gb > 0 && s.gb * 1073741824 > room.$1 - 536870912) {
      return 'Not enough room: this copy is ${s.size} and your $thisDevice has ${gb(room.$1)} free. Pick a smaller one, or free some space.';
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
      if (again) 'again': true,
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
      return null;
    }
    final ok = await FileDownloader().enqueue(task);
    await refresh();
    return ok ? null : 'The download didn\'t start.';
  }

  // ---- by itself ----

  bool _on = false;

  /// The screen stays on while something comes down: locked, the iPhone stops it. Not over a film, which sees to it itself.
  void _stayOn() {
    if (!Platform.isIOS) return;
    final going = DlPrefs.i.awake && all.any((d) => d.status == TaskStatus.running);
    if (going) {
      LumenFolder.awake(true);
    } else if (_on && filmsOpen == 0) {
      LumenFolder.awake(false);
    }
    _on = going;
  }

  final Set<String> _renewing = {};

  /// A link that ran out before its turn came: a new one looked for once, with nothing to press.
  void _renew() {
    for (final d in failed) {
      final e = d.exception;
      if (e is! TaskHttpException || !const [401, 403, 404, 410].contains(e.httpResponseCode)) continue;
      if (d.m['again'] == true || !_renewing.add(d.task.taskId)) continue;
      get(title: d.title, videoId: d.videoId, ep: d.ep, kind: d.kind, again: true);
    }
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
    await Navigator.of(context).push(MaterialPageRoute(
        builder: (_) => PlayerPage(
              title: title,
              videoId: d.videoId,
              what: d.series ? 'S${d.season} E${d.episode}${d.epTitle.isEmpty ? '' : ' · ${d.epTitle}'}' : '',
              // the file's own path, not a file:// address (its spaces encoded): it stayed on Loading
              sources: [Source('Downloaded', {'name': 'On this device', 'title': d.quality, 'url': path})],
              startMs: mine > 0 ? mine : (was != null && was.videoId == d.videoId ? was.posMs : 0),
            )));
    plays++;
    notifyListeners();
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
        PillButton(Icons.download_rounded, 'Download all', () => startSeason(context, mm, list, season)),
      ]),
      const SizedBox(height: 8),
      for (final e in list)
        _EpisodeRow(
          thumb: e.thumbnail,
          title: '${e.episode}. ${e.title}',
          sub: e.overview,
          trailing: [
            DownloadButton(mm, e.id, ep: e),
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
