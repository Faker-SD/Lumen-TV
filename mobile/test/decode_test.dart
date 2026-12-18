import 'dart:convert';
import 'dart:typed_data';

import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/addons.dart';

void main() {
  test('a big answer read off the screen thread comes back as a map', () async {
    final big = {'metas': [for (var k = 0; k < 400; k++) {'id': 'x$k', 'name': 'Game $k', 'description': 'd' * 200}]};
    final b = Uint8List.fromList(utf8.encode(jsonEncode(big)));
    expect(b.length > 30000, isTrue);
    final j = await decodeJson(b);
    expect(j is Map<String, dynamic>, isTrue);
    expect(((j as Map)['metas'] as List).length, 400);
  });
}
