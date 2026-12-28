import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/auto_report.dart';
import 'package:lumen_mobile/play_log.dart';
import 'package:lumen_mobile/problems.dart';

void main() {
  const min = 60000;
  PlayTry t(int at, {String kind = 'film', String addon = 'A', int open = 900, int stops = 0, int ms = 0}) => PlayTry(at: at, kind: kind, addon: addon, server: '', openMs: open, stops: stops, stoppedMs: ms);

  test('a source passed over is no problem; nothing opened, or stopping often, is', () {
    expect(playsWrong([t(0, open: -1), t(min)], 0), isEmpty);
    expect(playsWrong([t(0, open: -1), t(min, kind: 'channel')], 0).single.said, 'film from A didn\'t open');
    expect(playsWrong([t(0, open: -1), t(min, open: -1, addon: 'B'), t(9 * min)], 0), hasLength(2));
    expect(playsWrong([t(0, stops: 4, ms: 9000)], 0), isEmpty);
    expect(playsWrong([t(0, kind: 'event', stops: 10, ms: 43000)], 0).single.said, 'event from A stopped to load 10 times, 43.0 s in all');
    expect(playsWrong([t(0, open: -1)], 1), isEmpty);
  });

  test('only where allowed, never while something plays, the same once a day, four a day', () async {
    var kept = '', allowed = false, busy = false, taken = true, now = DateTime(2026, 12, 28, 9);
    final sent = <String>[], plays = <PlayTry>[];
    var errors = <Wrong>[];
    final a = AutoReport(
      read: () => kept,
      write: (s) => kept = s,
      allowed: () async => allowed,
      busy: () => busy,
      plays: () => plays,
      errors: (_) async => errors,
      send: (title, part) async {
        if (taken) sent.add(title);
        return taken;
      },
      clock: () => now,
    );
    void bad(String addon) => plays.add(t((now = now.add(const Duration(minutes: 10))).millisecondsSinceEpoch, addon: addon, open: -1));

    plays.add(t(0, open: -1));
    expect(await a.look(), false);
    expect(kept, '', reason: 'nobody else\'s account keeps or sends anything');
    allowed = true;
    expect(await a.look(), false, reason: 'what was there before stays');
    bad('A');
    busy = true;
    expect(await a.look(), false);
    busy = false;
    now = now.add(const Duration(minutes: 1));
    expect(await a.look(), true);
    expect(sent, ['by itself: film from A didn\'t open']);
    bad('A');
    now = now.add(const Duration(minutes: 1));
    expect(await a.look(), false, reason: 'told of today');
    for (final x in ['B', 'C', 'D']) {
      bad(x);
      now = now.add(const Duration(minutes: 1));
      expect(await a.look(), true);
    }
    bad('E');
    now = now.add(const Duration(minutes: 1));
    expect(await a.look(), false, reason: 'enough for today');
    now = DateTime(2026, 12, 29, 9);
    expect(await a.look(), true, reason: 'kept for the next day');
    taken = false;
    errors = [(key: 'x', said: 'error: x')];
    now = now.add(const Duration(minutes: 5));
    expect(await a.look(), false);
    taken = true;
    now = now.add(const Duration(minutes: 5));
    expect(await a.look(), false, reason: 'not again so soon');
    now = now.add(const Duration(minutes: 30));
    expect(await a.look(), true);
    expect(sent.last, 'by itself: error: x');
  });

  test('the phone\'s own errors only, each once, and only new ones', () {
    final from = DateTime(2026, 12, 28, 10);
    final l = errorsSince([
      '2026-12-28 11:00:00  screen  (Lumen v4.06)\nRangeError: 5',
      '2026-12-28 10:30:00  screen  (Lumen v4.06)\nRangeError: 7',
      '2026-12-28 10:20:00  app  (Lumen v4.06)\nTimeoutException after 0:00:10',
      '2026-12-28 09:00:00  app  (Lumen v4.06)\nBad state: old',
    ], from);
    expect(l.map((w) => w.said), ['error in screen: RangeError: 5']);
  });
}
