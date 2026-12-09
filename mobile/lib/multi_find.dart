import 'dart:async';

import 'package:flutter/material.dart';

import 'addons.dart';
import 'store.dart';
import 'ui.dart';

/// What [findSources] gives back: the source tapped and all found with it, or [byHand] when the names found nothing
/// and the owner chose to pick the event himself.
/// [from]: the type and id of the event the picked source came from ('' when not known).
typedef Found = ({Source? pick, List<Source> all, bool byHand, (String, String) from});

/// A source the add-on says runs under 1 Mbps: its "Stream Interrupted" picture (the owner's phone, 2026-12-07).
bool slowSource(Source x) {
  final m = RegExp(r'([\d.]+)\s*Mbps', caseSensitive: false).firstMatch(x.text);
  final mbps = m == null ? null : double.tryParse(m.group(1)!);
  return mbps != null && mbps < 1;
}

/// Finds a game's sources and shows them as they come in (the owner, 2026-12-08: Add a game said "Finding" and
/// stayed there): a sheet opens at once with a spinner, each source joins the list when its add-on answers, and a
/// tap puts it in. [asks] gives where to ask (an event's type and id); nothing found by the names offers the
/// owner's own pick. [skip] holds the sources already playing.
Future<Found?> findSources(BuildContext context, String title, Future<List<(String, String)>> Function() asks, {bool Function(Source)? skip}) {
  final found = ValueNotifier<List<Source>>(const []);
  final phase = ValueNotifier<String>('Finding the game in your add-ons…');
  final done = ValueNotifier<bool>(false), none = ValueNotifier<bool>(false);
  var open = true;
  Future<void> work() async {
    List<(String, String)> where;
    try {
      where = await asks().timeout(const Duration(seconds: 12), onTimeout: () => const []);
    } catch (_) {
      where = const [];
    }
    if (!open) return;
    if (where.isEmpty) {
      none.value = true;
      done.value = true;
      return;
    }
    phase.value = 'Finding its sources…';
    final per = List<List<Source>>.filled(where.length, const []);
    final fromOf = <String, (String, String)>{};
    void show() {
      final seen = <String>{};
      final l = [
        for (final p in per)
          for (final x in p)
            if (!x.unplayable && !(skip?.call(x) ?? false) && seen.add(x.url)) x,
      ]..sort((a, b) => (slowSource(a) ? 1 : 0) - (slowSource(b) ? 1 : 0));
      if (open) found.value = l;
    }

    await Future.wait([
      for (final (k, w) in where.indexed)
        sourcesLive(Store.i.addons, w.$1, w.$2, (now) {
          per[k] = now;
          for (final x in now) {
            fromOf[x.url] ??= w;
          }
          show();
        }).catchError((_) {}),
    ]);
    if (open) done.value = true;
  }

  unawaited(work());
  return showModalBottomSheet<Found>(
    context: context,
    backgroundColor: const Color(0xFF141416),
    isScrollControlled: true,
    useSafeArea: true,
    builder: (c) => SizedBox(
      height: MediaQuery.sizeOf(c).height * 0.7,
      child: ListenableBuilder(
        listenable: Listenable.merge([found, phase, done, none]),
        builder: (c, _) {
          final l = found.value;
          return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
            ListTile(
              title: Text(title, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w800)),
              subtitle: Text(
                !done.value ? (l.isEmpty ? phase.value : 'Tap one to put it in; more may come.') : (l.isEmpty ? '' : 'Tap one to put it in.'),
                style: const TextStyle(color: Ink2.soft),
              ),
              trailing: done.value ? null : const SizedBox(width: 22, height: 22, child: CircularProgressIndicator(strokeWidth: 2.4, color: Ink2.accent)),
            ),
            Expanded(
              child: l.isEmpty
                  ? Center(
                      child: !done.value
                          ? const SizedBox.shrink()
                          : Padding(
                              padding: const EdgeInsets.all(20),
                              child: Column(mainAxisSize: MainAxisSize.min, children: [
                                Text(none.value ? 'Lumen didn\'t find it by its names.' : 'No source that plays here.', style: const TextStyle(color: Ink2.soft, fontSize: 15)),
                                const SizedBox(height: 14),
                                FilledButton.icon(
                                  onPressed: () => Navigator.pop(c, (pick: null, all: const <Source>[], byHand: true, from: ('', ''))),
                                  icon: const Icon(Icons.search_rounded),
                                  label: const Text('Pick it from what your add-ons have on'),
                                ),
                              ]),
                            ),
                    )
                  : ListView(children: [
                      for (final (i, x) in l.indexed)
                        ListTile(
                          leading: Icon(i == 0 ? Icons.play_circle_fill_rounded : Icons.play_circle_outline_rounded, color: Ink2.accent),
                          title: Text(x.name.replaceAll('\n', ' ').trim().isEmpty ? x.addon : x.name.replaceAll('\n', ' '), maxLines: 1, overflow: TextOverflow.ellipsis),
                          subtitle: Text('${x.addon}  ${x.title.replaceAll('\n', ' ')}', maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Ink2.soft, fontSize: 12.5)),
                          onTap: () => Navigator.pop(c, (pick: x, all: List.of(l), byHand: false, from: fromOf[x.url] ?? ('', ''))),
                        ),
                    ]),
            ),
          ]);
        },
      ),
    ),
  ).whenComplete(() => open = false);
}
