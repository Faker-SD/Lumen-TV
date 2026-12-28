import 'dart:convert';

import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:lumen_mobile/lights.dart';
import 'package:lumen_mobile/lights_monkey.dart';
import 'package:lumen_mobile/sync.dart';
import 'package:shared_preferences/shared_preferences.dart';

void main() {
  test('Alexa from one device to another by the account, never readable there', () async {
    TestWidgetsFlutterBinding.ensureInitialized();
    SharedPreferences.setMockInitialValues({});
    final session = jsonEncode({'email': 'a@users.lumentv.app', 'access': 'x', 'refresh': 'y', 'expires': DateTime.now().millisecondsSinceEpoch + 3600000});
    FlutterSecureStorage.setMockInitialValues({'lumen_session': session, 'lumen_pass': 'secret1'});
    var good = 'monkey-token';
    Monkey.client = MockClient((r) async => r.headers['Authorization'] != 'Bearer $good'
        ? http.Response('{}', 401)
        : http.Response(jsonEncode({'data': [for (final (id, n) in [('a', 'Movie starts'), ('b', 'Movie paused'), ('c', 'Movie ends')]) {'id': id, 'name': n, 'capability': 'routines'}]}), 200));
    addTearDown(() => Monkey.client = null);
    Map? row;
    final server = MockClient((r) async {
      expect(r.url.host, Uri.parse(lumenServer).host);
      if (r.method == 'POST') {
        row = (jsonDecode(r.body) as List).single as Map;
        return http.Response('', 201);
      }
      return http.Response(jsonEncode([if (row != null) {'value': row!['value']}]), 200);
    });
    await http.runWithClient(() async {
      await Account.i.load();
      final l = Lights.i;
      await l.load();
      expect(await Account.i.alexaTake(), contains('No Alexa on your account yet'));
      expect(await l.connectAlexa(good), isNull);
      await l.put(Lights.moments[1], ''); // nothing in a pause
      await Account.i.alexaKeep();
      expect(row!['key'], 'alexa');
      expect(jsonEncode(row), isNot(contains(good)));

      await l.forgetAlexa();
      expect(l.alexa, isFalse);
      expect(await Account.i.alexaTake(), isNull);
      expect(l.alexaForTv, {'token': good, 'start': 'a', 'pause': '', 'end': 'c'});

      await l.forgetAlexa();
      good = 'another';
      expect(await Account.i.alexaTake(), contains('no longer works'));
      expect(l.alexa, isFalse);
      await const FlutterSecureStorage().write(key: 'lumen_pass', value: 'other password');
      expect(await Account.i.alexaTake(), contains('locked with your password'));
    }, () => server);
  });
}
