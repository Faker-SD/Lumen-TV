import 'dart:convert';
import 'dart:io';
import 'dart:math';

import 'package:background_downloader/background_downloader.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/addons.dart';
import 'package:lumen_mobile/downloads.dart';
import 'package:lumen_mobile/own_downloads.dart';
import 'package:shared_preferences/shared_preferences.dart';

Source src(String name, String title, [int gbTenths = 0]) =>
    Source('A', {'name': name, 'title': title, 'url': 'https://x.test/${title.hashCode}', 'behaviorHints': {if (gbTenths > 0) 'videoSize': gbTenths * 107374182}});

void main() {
  test('three sizes, sensible ones: never a cinema recording, nor the whole disc when a lighter one is as sharp', () {
    final l = [
      src('4K ⚡', 'Film 2160p REMUX', 780),
      src('4K ⚡', 'Film 2160p WEB', 180),
      src('1080p ⚡', 'Film 1080p HDCAM', 20),
      src('1080p ⚡', 'Film 1080p BluRay REMUX', 310),
      src('1080p ⚡', 'Film 1080p WEB', 45),
      src('720p ⚡', 'Film 720p', 12),
    ];
    expect([for (final (k, s) in dlChoices(l)) '${k.name} ${s.title}'], ['best Film 2160p WEB', 'good Film 1080p WEB', 'small Film 720p']);
    // only one: offered once
    expect(dlChoices([l[4]]).length, 1);
    // no size said, no quality said: still one to take
    expect(pickCopy([src('x', 'Film')], DlKind.best).title, 'Film');
    // only cinema recordings: better than nothing
    expect(pickCopy([l[2]], DlKind.good).title, contains('HDCAM'));
  });

  test('two at a time, the third in its turn, each file whole; a stopped one makes room', () async {
    TestWidgetsFlutterBinding.ensureInitialized();
    HttpOverrides.global = null;
    final dir = Directory.systemTemp.createTempSync('dl');
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(const MethodChannel('plugins.flutter.io/path_provider'), (_) async => dir.path);
    final rnd = Random(3);
    final film = Uint8List.fromList(List.generate(9 << 20, (_) => rnd.nextInt(256)));
    var most = 0;
    final server = await HttpServer.bind('127.0.0.1', 0);
    server.listen((q) async {
      final m = RegExp(r'bytes=(\d+)-(\d*)').firstMatch(q.headers.value('range') ?? '');
      final from = int.parse(m?.group(1) ?? '0'), to = (m?.group(2) ?? '').isEmpty ? film.length - 1 : int.parse(m!.group(2)!);
      q.response.statusCode = 206;
      q.response.headers.set('Content-Range', 'bytes $from-$to/${film.length}');
      most = max(most, OwnDownloads.i.recs.values.where((r) => r.status == TaskStatus.running).length);
      try {
        for (var k = from; k <= to; k += 1 << 19) {
          q.response.add(Uint8List.sublistView(film, k, min(to + 1, k + (1 << 19))));
          await q.response.flush();
          if (to > 0) await Future<void>.delayed(const Duration(milliseconds: 40));
        }
        await q.response.close();
      } catch (_) {}
    });
    DownloadTask t(int k) => DownloadTask(url: 'http://127.0.0.1:${server.port}/$k', filename: 'f$k.mkv', directory: 'Downloads', baseDirectory: BaseDirectory.applicationDocuments, metaData: jsonEncode({'name': 'f$k'}));
    final own = OwnDownloads.i, tasks = [for (var k = 0; k < 4; k++) t(k)];
    for (final x in tasks) {
      await own.add(x, {});
    }
    TaskStatus at(int k) => own.recs[tasks[k].taskId]!.status;
    expect([for (var k = 0; k < 4; k++) at(k)], [TaskStatus.running, TaskStatus.running, TaskStatus.enqueued, TaskStatus.enqueued]);
    await Future<void>.delayed(const Duration(milliseconds: 100));
    // the first stopped: the third takes its place
    await own.remove(tasks[0].taskId);
    expect([at(1), at(2), at(3)], [TaskStatus.running, TaskStatus.running, TaskStatus.enqueued]);
    // the second paused, then on again when there's room
    own.pause(tasks[1].taskId);
    expect([at(1), at(2), at(3)], [TaskStatus.paused, TaskStatus.running, TaskStatus.running]);
    own.resume(tasks[1].taskId);
    expect(at(1), TaskStatus.enqueued);
    for (var k = 0; k < 200 && [1, 2, 3].any((k) => at(k) != TaskStatus.complete); k++) {
      await Future<void>.delayed(const Duration(milliseconds: 100));
    }
    for (final k in [1, 2, 3]) {
      expect(at(k), TaskStatus.complete, reason: 'f$k');
      expect(File('${dir.path}/Downloads/f$k.mkv').readAsBytesSync(), film, reason: 'f$k');
    }
    expect(most, 2);
    await server.close(force: true);
    dir.deleteSync(recursive: true);
  }, timeout: const Timeout(Duration(seconds: 60)));

  testWidgets('no way back on the Downloads tab, even drawn again with a question open over it; one when opened from Settings', (t) async {
    SharedPreferences.setMockInitialValues({});
    final nav = GlobalKey<NavigatorState>();
    await t.pumpWidget(MaterialApp(navigatorKey: nav, home: const DownloadsPage()));
    showDialog<void>(context: nav.currentContext!, builder: (_) => const AlertDialog(title: Text('Delete?')));
    await t.pumpAndSettle();
    // the list changes while the question is up, as when one is deleted: its arrow closed Lumen's only page, all black
    await DlPrefs.i.setAwake(false);
    await t.pumpAndSettle();
    expect(find.byIcon(Icons.arrow_back_rounded), findsNothing);
    nav.currentState!.pop();
    await t.pumpAndSettle();
    expect(find.text('Downloads'), findsOneWidget);

    nav.currentState!.push(MaterialPageRoute<void>(builder: (_) => const DownloadsPage()));
    await t.pumpAndSettle();
    await t.tap(find.byIcon(Icons.arrow_back_rounded));
    await t.pumpAndSettle();
    expect(find.text('Downloads'), findsOneWidget);
    expect(find.byIcon(Icons.arrow_back_rounded), findsNothing);
  });
}
