import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/problems.dart';
import 'package:lumen_mobile/report_issue.dart';

void main() {
  test('nothing of the owner\'s is left in what anyone can read', () {
    for (final (said, gone) in const [
      ('HttpException: x, uri = http://prov.example.test:8080/live/joe/s3cret/12.ts', ['prov', 'joe', 's3cret']),
      ('Failed host lookup: \'prov.example.test\' (OS Error: nodename), address = prov.example.test', ['prov']),
      ('GET /player_api.php?username=joe&password=s3cret', ['joe', 's3cret']),
      ('{"token":"abc123"} me@example.test 192.168.1.4:80 00:1A:79:aa:bb:cc', ['abc123', 'me@', '192.168', '1A:79']),
      (r'C:\Users\joe\AppData', ['joe']),
    ]) {
      for (final g in gone) {
        expect(cleanReport(said), isNot(contains(g)));
      }
    }
    const kept = 'RangeError: 3\n#0 Player.open (package:lumen_mobile/player.dart:185:7)';
    expect(cleanReport(kept), kept);
  });

  test('the issue fits, newest kept, his words first', () {
    final u = reportIssue(app: 'Phone', version: '3.85', said: 'La película se cierra 😀', about: 'iOS', parts: [for (var i = 0; i < 60; i++) 'problem-$i ``` ${'x y ' * 40}']);
    expect(u.toString().length, lessThanOrEqualTo(reportMost));
    final body = u.queryParameters['body']!;
    expect(body.startsWith('La película se cierra 😀'), true);
    expect(body, allOf(contains('problem-0 '), isNot(contains('problem-59 ')), contains('older left out')));
    expect('```'.allMatches(body).length, 2);
    expect(u.queryParameters['title'], 'Phone report: La película se cierra 😀 (Lumen 3.85)');
  });

  testWidgets('what was sent goes from the list; what came meanwhile stays', (t) async {
    await Problems.i.clear();
    Problems.i.note('app', StateError('first'));
    Problems.i.note('screen', StateError('second'));
    final went = List.of(Problems.i.all);
    Problems.i.note('app', StateError('while it was sent'));
    Problems.i.sent(went);
    expect(Problems.i.all.single, contains('while it was sent'));
    Problems.i.sent(List.of(Problems.i.all));
    await t.pumpWidget(const MaterialApp(home: ProblemsPage()));
    await t.pump();
    expect(find.text('Nothing noted lately.'), findsOneWidget);
  });

  testWidgets('the page has the button and what was noted', (t) async {
    Problems.i.note('app', StateError('it stopped at http://prov.example.test/a'));
    Problems.i.note('player', 'Failed to open the stream'); // in the report, not in sight
    await t.pumpWidget(const MaterialApp(home: ProblemsPage()));
    await t.pump();
    // signed out: it says to sign in, and there's nothing to send with
    expect(find.text('To send a report, sign in with your Lumen account.'), findsOneWidget);
    expect(find.text('Send report'), findsNothing);
    expect(find.textContaining('it stopped at (link)'), findsOneWidget);
    expect(find.textContaining('Failed to open'), findsNothing);
    expect(Problems.i.all, hasLength(2));
    expect(t.takeException(), isNull);
  });
}
