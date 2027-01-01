import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'calendar_data.dart';
import 'seen.dart';
import 'shelf_brain.dart';
import 'store.dart';

/// A title in the Library: where it is, and where you are in it.
class ShelfTitle {
  final String id, type, name, poster, back, line;
  final Shelf shelf;
  final double? done;
  final bool saved, byHand;

  /// When it was last touched: watched, or put on its list.
  final int at;
  final Progress? place;
  const ShelfTitle(this.id, this.type, this.name, this.poster, this.back, this.line, this.shelf, this.at, {this.done, this.saved = false, this.byHand = false, this.place});
  bool get film => type == 'movie';
}

/// The Library (the owner, 2027-01-01): My list, what's being watched, what was watched, and what was put on a list by
/// hand; the lists sort themselves (shelf_brain.dart).
class ShelfData extends ChangeNotifier {
  ShelfData._();
  static final ShelfData i = ShelfData._();
  static const _key = 'shelf_marks';

  Map<String, ShelfMark> marks = {};
  bool _read = false;

  Future<void> load() async {
    if (_read) return;
    _read = true;
    try {
      final raw = (await SharedPreferences.getInstance()).getString(_key);
      if (raw != null) marks = joinMarks(marks, ShelfMark.read(jsonDecode(raw)));
    } catch (_) {
      // nothing by hand, then
    }
    notifyListeners();
  }

  /// Read again from the phone (signed out: nothing).
  Future<void> reread() async {
    marks = {};
    _read = false;
    await load();
  }

  Future<void> _keep() async {
    notifyListeners();
    await (await SharedPreferences.getInstance()).setString(_key, jsonEncode(ShelfMark.write(marks)));
  }

  /// Put on [list] by hand; '' to sort itself again, [ShelfMark.off] out of the Library.
  Future<void> put(String id, String type, String name, String poster, String list) async {
    await load();
    marks = {...marks, id: ShelfMark(list, DateTime.now().millisecondsSinceEpoch, type, name, poster)};
    final kept = Store.i.kept(id);
    if (list == Shelf.plan.name && !kept) await Store.i.keep({'id': id, 'type': type, 'name': name, 'poster': poster}, true);
    if (list == ShelfMark.off && kept) await Store.i.keep({'id': id}, false);
    await _keep();
  }

  /// The bookmark, pressed: saved, it's back in the Library; taken off, it isn't planned any more.
  Future<void> bookmark(String id, bool on) async {
    await load();
    final m = marks[id];
    if (m == null || m.list != (on ? ShelfMark.off : Shelf.plan.name)) return;
    marks = {...marks, id: ShelfMark('', DateTime.now().millisecondsSinceEpoch, m.type, m.name, m.poster)};
    await _keep();
  }

  /// The account's row "shelf" put here and this phone's added: {"v": {title id: [list, when, type, name, poster]}}.
  /// The row to send, or null when the account has it all.
  Future<Map<String, dynamic>?> share(Object? remote) async {
    await load();
    final theirs = ShelfMark.read(remote is Map ? remote['v'] : null);
    final all = joinMarks(marks, theirs);
    if (!sameMarks(all, marks)) {
      marks = all;
      await _keep();
    }
    return sameMarks(all, theirs) ? null : {'v': ShelfMark.write(all)};
  }

  /// Dropped, or out of the Library, and not watched since: nothing of theirs on the calendar.
  Set<String> quiet() {
    final seen = Seen.i.titles();
    return {
      for (final e in marks.entries)
        if ((e.value.list == Shelf.dropped.name || e.value.list == ShelfMark.off) && e.value.at >= (seen[e.key]?.$2 ?? 0) && e.value.at >= (Store.i.progress[e.key]?.at ?? 0)) e.key,
    };
  }

  /// Everything of yours, the last touched first.
  List<ShelfTitle> all({DateTime? now}) {
    final today = now ?? DateTime.now();
    final going = {for (final p in Store.i.going) if (!p.metaId.startsWith('iptv:')) p.metaId: p};
    final saved = <String, Map<String, dynamic>>{for (final m in Store.i.library) '${m['id']}': m};
    final seen = Seen.i.titles();
    final out = <ShelfTitle>[];
    for (final id in {...going.keys, ...saved.keys, ...seen.keys, ...marks.keys}) {
      if (id.isEmpty || id.startsWith('iptv:')) continue;
      final p = going[id], s = saved[id], m = marks[id], k = Calendar.i.known(id), w = seen[id];
      final type = s != null ? '${s['type']}' : p?.type ?? k?.type ?? (m != null && m.type.isNotEmpty ? m.type : w!.$1);
      if (!const {'series', 'anime', 'movie'}.contains(type)) continue;
      String first(List<String?> l) => l.firstWhere((x) => x != null && x.isNotEmpty && x != 'null', orElse: () => '')!;
      final name = first([s?['name']?.toString(), p?.name, k?.name, m?.name]);
      if (name.isEmpty) continue; // only seen elsewhere, and its add-on hasn't said what it is yet
      final film = type == 'movie';
      final part = p != null && p.posMs > 0 && !p.finished;
      final done = !part && (film ? w != null : k != null && seenToTheEnd(k.eps, today, Seen.i.done));
      final at = [p?.at ?? 0, w?.$2 ?? 0].reduce((a, b) => a > b ? a : b);
      final shelf = shelfOf(mark: m, at: at, saved: s != null, started: p != null || w != null, done: done);
      if (shelf == null) continue;
      final hand = m != null && m.list.isNotEmpty && m.at >= at;
      final line = p != null && shelf == Shelf.watching ? [p.what, p.left].where((x) => x.isNotEmpty).join(' · ') : first([s?['releaseInfo']?.toString(), film ? 'Movie' : 'Series']);
      out.add(ShelfTitle(id, type, name, first([s?['poster']?.toString(), p?.poster, k?.poster, m?.poster]), first([s?['background']?.toString(), k?.back]), line, shelf, hand ? m.at : at,
          done: part && shelf == Shelf.watching ? p.done : null, saved: s != null, byHand: hand, place: p));
    }
    // My list keeps its own order among those never watched
    final order = {for (final (n, id) in saved.keys.indexed) id: n};
    out.sort((a, b) => a.at != b.at ? b.at.compareTo(a.at) : (order[a.id] ?? 1 << 20).compareTo(order[b.id] ?? 1 << 20));
    return out;
  }
}
