import 'dart:async';

import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/net.dart';

void main() {
  test('the first to answer is enough', () async {
    final never = Completer<bool>();
    expect(await Net.anyAnswers([() => never.future, () async => true]), isTrue);
    expect(await Net.anyAnswers([() async => throw 'no', () async => true]), isTrue);
  });
  test('none answering is no internet', () async {
    expect(await Net.anyAnswers([() async => throw 'no', () async => throw 'no']), isFalse);
  });
}
