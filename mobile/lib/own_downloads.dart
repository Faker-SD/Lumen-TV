import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:background_downloader/background_downloader.dart';
import 'package:flutter/widgets.dart';
import 'package:http/http.dart' as http;
import 'package:lumen_folder/lumen_folder.dart';
import 'package:path_provider/path_provider.dart';

/// Lumen's own downloads on the iPhone and the iPad (the owner, 2026-12-03): the system's downloader brought
/// the whole file down, then said "cannot create file" at the end, every time. These write straight into
/// Lumen's Downloads folder, in 4 pieces at once (TorBox holds each connection back), and go on where they
/// stopped. iOS lets them run only while Lumen is open: leaving it pauses them, coming back carries on.
class OwnDownloads with WidgetsBindingObserver {
  OwnDownloads._();
  static final OwnDownloads i = OwnDownloads._();

  /// Each download as the Downloads page reads them, by task id.
  final Map<String, OwnRec> recs = {};
  final Map<String, _Run> _runs = {};
  /// Said when anything changed (the page refreshes).
  VoidCallback? changed;
  bool _ready = false;

  Future<File> get _book async => File('${(await getApplicationDocumentsDirectory()).path}/own_downloads.json');

  Future<void> start() async {
    if (_ready) return;
    _ready = true;
    WidgetsBinding.instance.addObserver(this);
    try {
      final f = await _book;
      if (await f.exists()) {
        final j = jsonDecode(await f.readAsString()) as List;
        for (final x in j) {
          final r = OwnRec.fromJson(Map<String, dynamic>.from(x as Map));
          if (r != null) recs[r.task.taskId] = r;
        }
      }
    } catch (_) {}
    // those left going when Lumen closed: on again
    for (final r in recs.values.where((r) => r.status == TaskStatus.running || r.status == TaskStatus.enqueued).toList()) {
      _go(r);
    }
  }

  Future<void> _keep() async {
    try {
      await (await _book).writeAsString(jsonEncode([for (final r in recs.values) r.toJson()]));
    } catch (_) {}
  }

  void _said() {
    changed?.call();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState s) {
    // back in Lumen: the downloads iOS stopped while away go on
    _away = s == AppLifecycleState.paused || s == AppLifecycleState.detached;
    if (s == AppLifecycleState.resumed) {
      for (final r in recs.values.where((r) => r.status == TaskStatus.running && !_runs.containsKey(r.task.taskId)).toList()) {
        _go(r);
      }
      _next();
    }
  }

  Future<void> add(DownloadTask t, Map<String, String> headers) async {
    final r = OwnRec(t, headers);
    // always this device: a drive can't take a download as it comes (the owner, 2026-12-06); moved after
    r.ext = false;
    recs[t.taskId] = r;
    await _keep();
    _go(r);
  }

  void pause(String id) {
    final r = recs[id];
    if (r == null) return;
    _runs.remove(id)?.stop();
    r.status = TaskStatus.paused;
    _keep();
    _said();
    _next();
  }

  void resume(String id) {
    final r = recs[id];
    if (r == null) return;
    _go(r);
  }

  Future<void> remove(String id) async {
    _runs.remove(id)?.stop();
    final r = recs.remove(id);
    if (r != null) {
      try {
        final path = await r.path();
        for (final f in [File(path), for (var k = 0; k < 8; k++) File('$path.part$k')]) {
          if (await f.exists()) await f.delete();
        }
      } catch (_) {}
    }
    await _keep();
    _said();
    _next();
  }

  /// At once at most; the others wait their turn (a season's ten episodes together left each one a crawl).
  static const atOnce = 2;

  void _go(OwnRec r) {
    _runs.remove(r.task.taskId)?.stop();
    if (_runs.length >= atOnce) {
      r.status = TaskStatus.enqueued;
      r.error = null;
      _keep();
      _said();
      return;
    }
    r.status = TaskStatus.running;
    r.error = null;
    final run = _Run(r, () {
      _keep();
      _said();
    });
    _runs[r.task.taskId] = run;
    _said();
    run.start().whenComplete(() {
      final mine = _runs[r.task.taskId] == run;
      if (mine) _runs.remove(r.task.taskId);
      _keep();
      _said();
      _next();
      // the connection dropped for longer than its tries: once more in a while, with Lumen still in front
      if (mine && r.status == TaskStatus.running) {
        Timer(const Duration(seconds: 15), () {
          if (recs[r.task.taskId] == r && r.status == TaskStatus.running && !_runs.containsKey(r.task.taskId) && !_away) _go(r);
        });
      }
    });
  }

  /// The next one waiting, now that there's a place.
  void _next() {
    if (_runs.length >= atOnce || _away) return;
    final w = recs.values.where((r) => r.status == TaskStatus.enqueued).firstOrNull;
    if (w != null) _go(w);
  }

  bool _away = false;
}

/// One of Lumen's own downloads, as kept between launches.
class OwnRec {
  final DownloadTask task;
  final Map<String, String> headers;
  TaskStatus status = TaskStatus.enqueued;
  double progress = 0;
  int size = 0;
  /// MB/s, while it goes.
  double speed = -1;
  TaskException? error;
  /// Kept in the folder picked on a drive (Downloads → Save to), not on this device.
  bool ext = false;
  OwnRec(this.task, this.headers);

  /// Where its file is: this device's Downloads, or the drive's folder (an error when the drive isn't plugged in).
  Future<String> path() async {
    if (!ext) return task.filePath();
    final d = await LumenFolder.path();
    if (d == null) throw const FileSystemException('The drive with your download folder isn\'t plugged in.');
    return '$d/${task.filename}';
  }

  Map<String, dynamic> toJson() => {
        'task': task.toJson(),
        'headers': headers,
        'status': status.name,
        'progress': progress,
        'size': size,
        if (error != null) 'error': error!.description,
        if (ext) 'ext': true,
      };

  static OwnRec? fromJson(Map<String, dynamic> j) {
    try {
      final t = Task.createFromJson(Map<String, dynamic>.from(j['task'] as Map));
      if (t is! DownloadTask) return null;
      final r = OwnRec(t, Map<String, String>.from((j['headers'] ?? {}) as Map));
      r.status = TaskStatus.values.firstWhere((s) => s.name == j['status'], orElse: () => TaskStatus.paused);
      r.progress = (j['progress'] as num?)?.toDouble() ?? 0;
      r.size = (j['size'] as num?)?.toInt() ?? 0;
      r.ext = j['ext'] == true;
      if (j['error'] is String) r.error = TaskConnectionException(j['error'] as String);
      return r;
    } catch (_) {
      return null;
    }
  }
}

/// The work of one download: its size and whether the server gives pieces, then the pieces (or the whole)
/// written beside the file and put together at the end.
class _Run {
  final OwnRec r;
  final VoidCallback tick;
  _Run(this.r, this.tick);

  final List<http.Client> _clients = [];
  bool _stopped = false;

  void stop() {
    _stopped = true;
    for (final c in _clients) {
      c.close();
    }
  }

  Future<void> start() async {
    final String path;
    try {
      path = await r.path();
    } on FileSystemException catch (e) {
      r.status = TaskStatus.failed;
      r.error = TaskException(e.message);
      return;
    }
    await Directory(File(path).parent.path).create(recursive: true);
    // how long, and whether it comes in pieces: one byte asked for
    int total = 0;
    bool pieces = false;
    for (var round = 0; round < 3 && !_stopped; round++) {
      final c = http.Client();
      _clients.add(c);
      try {
        final q = http.Request('GET', Uri.parse(r.task.url))
          ..headers.addAll(r.headers)
          ..headers['Range'] = 'bytes=0-0';
        final res = await c.send(q).timeout(const Duration(seconds: 30));
        final cr = res.headers['content-range'] ?? '';
        final m = RegExp(r'/(\d+)$').firstMatch(cr);
        if (res.statusCode == 206 && m != null) {
          total = int.parse(m.group(1)!);
          pieces = true;
        } else if (res.statusCode == 200) {
          total = int.tryParse(res.headers['content-length'] ?? '') ?? 0;
        } else {
          r.status = TaskStatus.failed;
          r.error = TaskHttpException('', res.statusCode);
          await res.stream.drain<void>().catchError((_) {});
          return;
        }
        await res.stream.listen(null).cancel();
        break;
      } catch (_) {
        if (round == 2) {
          _lost();
          return;
        }
        await Future<void>.delayed(const Duration(seconds: 3));
      } finally {
        c.close();
        _clients.remove(c);
      }
    }
    if (_stopped) return;
    r.size = total;
    final n = pieces && total > 8 * 1048576 ? 4 : 1;
    final parts = <(int, int)>[];
    if (n == 1) {
      parts.add((0, total > 0 ? total - 1 : -1));
    } else {
      final each = total ~/ n;
      for (var k = 0; k < n; k++) {
        parts.add((k * each, k == n - 1 ? total - 1 : (k + 1) * each - 1));
      }
    }
    // how fast, each second
    final got = List<int>.filled(n, 0);
    for (var k = 0; k < n; k++) {
      final f = File('$path.part$k');
      got[k] = await f.exists() ? await f.length() : 0;
    }
    var last = got.fold<int>(0, (a, b) => a + b);
    final clock = Timer.periodic(const Duration(seconds: 1), (_) {
      final now = got.fold<int>(0, (a, b) => a + b);
      r.speed = (now - last) / 1048576;
      last = now;
      if (total > 0) r.progress = (now / total).clamp(0, 1).toDouble();
      tick();
    });
    try {
      final ok = await Future.wait([for (var k = 0; k < n; k++) _piece(k, parts[k], '$path.part$k', got, pieces)]);
      if (_stopped || r.status == TaskStatus.failed) return;
      if (ok.contains(false)) {
        _lost();
        return;
      }
      // the pieces into the file
      final out = File(path).openWrite();
      for (var k = 0; k < n; k++) {
        await out.addStream(File('$path.part$k').openRead());
      }
      await out.close();
      for (var k = 0; k < n; k++) {
        await File('$path.part$k').delete();
      }
      r.size = await File(path).length();
      // not the length the server said: damaged, said so rather than left to load for ever
      if (total > 0 && r.size != total) {
        r.status = TaskStatus.failed;
        r.error = TaskException('the download came out the wrong size. Try again.');
        return;
      }
      r.progress = 1;
      r.status = TaskStatus.complete;
    } on FileSystemException {
      r.status = TaskStatus.failed;
      r.error = TaskFileSystemException('no room');
    } finally {
      clock.cancel();
      r.speed = -1;
    }
  }

  void _lost() {
    if (_stopped || r.status == TaskStatus.failed) return;
    // cut off (Lumen left, the connection dropped): kept as going, on again when Lumen is back in front
    r.status = TaskStatus.running;
    r.error = null;
  }

  /// One piece, from where its file ends, a few tries; false when it couldn't be had.
  Future<bool> _piece(int k, (int, int) span, String file, List<int> got, bool pieces) async {
    for (var round = 0; round < 6 && !_stopped; round++) {
      final f = File(file);
      final have = await f.exists() ? await f.length() : 0;
      got[k] = have;
      final from = span.$1 + have;
      if (span.$2 >= 0 && from > span.$2) return true;
      if (!pieces && have > 0) {
        // no pieces from this server: again from its start
        await f.delete();
        got[k] = 0;
      }
      final c = http.Client();
      _clients.add(c);
      IOSink? sink;
      try {
        final q = http.Request('GET', Uri.parse(r.task.url))..headers.addAll(r.headers);
        if (pieces) q.headers['Range'] = 'bytes=${span.$1 + got[k]}-${span.$2 >= 0 ? span.$2 : ''}';
        final res = await c.send(q).timeout(const Duration(seconds: 30));
        // asked for a piece, sent the whole film: written in, it would come out damaged
        if (pieces && res.statusCode == 200 && (span.$1 + got[k]) > 0) {
          await res.stream.listen(null).cancel();
          throw const HttpException('again');
        }
        if (res.statusCode != 200 && res.statusCode != 206) {
          await res.stream.drain<void>().catchError((_) {});
          if (res.statusCode == 401 || res.statusCode == 403 || res.statusCode == 404 || res.statusCode == 410) {
            r.status = TaskStatus.failed;
            r.error = TaskHttpException('', res.statusCode);
            return false;
          }
          throw const HttpException('again');
        }
        sink = File(file).openWrite(mode: FileMode.append);
        await for (final chunk in res.stream.timeout(const Duration(seconds: 45))) {
          if (_stopped) break;
          sink.add(chunk);
          got[k] += chunk.length;
        }
        await sink.close();
        sink = null;
        if (_stopped) return false;
        if (span.$2 < 0 || span.$1 + got[k] > span.$2) return true;
      } on FileSystemException {
        rethrow;
      } catch (_) {
        if (_stopped) return false;
        await Future<void>.delayed(Duration(seconds: 2 + round * 2));
      } finally {
        await sink?.close();
        c.close();
        _clients.remove(c);
      }
    }
    return false;
  }
}
