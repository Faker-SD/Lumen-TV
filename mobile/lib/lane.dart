import 'dart:async';
import 'dart:collection';

/// Heavy work kept in line, [wide] at a time. Each piece runs off the screen's thread, but they all share one memory:
/// ten at once stopped the screen for seconds as Sports opened (the owner, 2026-12-30), one after another it doesn't.
class Lane {
  Lane(this.wide);
  final int wide;
  int _on = 0;
  final Queue<Completer<void>> _line = Queue();

  Future<T> run<T>(Future<T> Function() job) async {
    if (_on >= wide) {
      final c = Completer<void>();
      _line.add(c);
      // its place is handed over by the one that ends
      await c.future;
    } else {
      _on++;
    }
    try {
      return await job();
    } finally {
      if (_line.isNotEmpty) {
        _line.removeFirst().complete();
      } else {
        _on--;
      }
    }
  }
}
