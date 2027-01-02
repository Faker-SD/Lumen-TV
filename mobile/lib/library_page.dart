import 'package:flutter/material.dart';

import 'addons.dart';
import 'calendar_data.dart';
import 'details.dart';
import 'looks.dart';
import 'seen.dart';
import 'shelf_brain.dart';
import 'shelf_data.dart';
import 'store.dart';
import 'ui.dart';
import 'zoom_route.dart';

const shelfIcons = {
  Shelf.watching: Icons.play_circle_rounded,
  Shelf.plan: Icons.bookmark_rounded,
  Shelf.hold: Icons.pause_circle_rounded,
  Shelf.completed: Icons.check_circle_rounded,
  Shelf.dropped: Icons.cancel_rounded,
};

/// The Library (the owner, 2027-01-01): everything of yours on its list, each title moved by itself as it's watched,
/// or by hand from its three dots.
class LibraryPage extends StatefulWidget {
  const LibraryPage({super.key, this.now});

  /// For tests: what today is (nothing is asked of any add-on then).
  final DateTime? now;
  @override
  State<LibraryPage> createState() => _LibraryPageState();
}

class _LibraryPageState extends State<LibraryPage> {
  Shelf? shelf = Shelf.watching;
  // null: both
  bool? films;
  bool _chosen = false;

  @override
  void initState() {
    super.initState();
    Seen.i.load().then((_) => ShelfData.i.load()).then((_) {
      if (mounted) setState(() {});
      if (widget.now == null) Calendar.i.load(films: true);
    });
  }

  void _open(ShelfTitle t) {
    Navigator.of(context).push(ZoomRoute(
        builder: (_) => DetailsPage(Preview({'id': t.id, 'type': t.type, 'name': t.name, 'poster': t.poster, if (t.back.isNotEmpty) 'background': t.back})))).then((_) {
      if (mounted) setState(() {});
    });
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        backgroundColor: Ink2.page,
        appBar: AppBar(
          backgroundColor: Ink2.page,
          surfaceTintColor: Colors.transparent,
          title: const Text('Library', style: TextStyle(fontWeight: FontWeight.w800)),
          actions: [
            PopupMenuButton<int>(
              tooltip: 'Movies or series',
              color: const Color(0xFF1B1F2A),
              icon: Icon(Icons.filter_list_rounded, color: films == null ? Colors.white : Ink2.accent),
              onSelected: (v) => setState(() => films = v == 0 ? null : v == 1),
              itemBuilder: (_) => [
                for (final (i, n) in const ['Movies and series', 'Movies', 'Series'].indexed)
                  CheckedPopupMenuItem(value: i, checked: i == (films == null ? 0 : films! ? 1 : 2), child: Text(n)),
              ],
            ),
          ],
        ),
        body: ListenableBuilder(
          listenable: Listenable.merge([Store.i, ShelfData.i, Calendar.i]),
          builder: (context, _) {
            final every = [for (final t in ShelfData.i.all(now: widget.now)) if (films == null || t.film == films) t];
            int count(Shelf? s) => s == null ? every.length : every.where((t) => t.shelf == s).length;
            // it opens on what's being watched, or on all of it when nothing is
            final at = !_chosen && count(shelf) == 0 ? null : shelf;
            final l = at == null ? every : every.where((t) => t.shelf == at).toList();
            return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
              SizedBox(
                height: 44,
                child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 16), children: [
                  for (final s in [null, ...Shelf.values])
                    Padding(
                      padding: const EdgeInsets.only(right: 8, bottom: 6, top: 2),
                      child: _Chip(s?.label ?? 'All', count(s), s == null ? null : shelfIcons[s], on: s == at, onTap: () => setState(() {
                            shelf = s;
                            _chosen = true;
                          })),
                    ),
                ]),
              ),
              SizedBox(
                height: 2,
                child: Calendar.i.loading && Calendar.i.total > 0
                    ? LinearProgressIndicator(value: 1 - Calendar.i.left / Calendar.i.total, minHeight: 2, color: Ink2.accent, backgroundColor: Colors.transparent)
                    : null,
              ),
              Expanded(child: l.isEmpty ? _empty(at) : _grid(l, at == null)),
            ]);
          },
        ),
      );

  Widget _empty(Shelf? s) {
    final (title, line) = switch (s) {
      null => ('Nothing here yet', 'What you save or start watching shows here, each on its own list.'),
      Shelf.watching => ('Nothing being watched', 'Start a film or an episode and it waits here for you.'),
      Shelf.plan => ('Nothing planned', 'The bookmark on a title\'s page puts it here.'),
      Shelf.hold => ('Nothing on hold', 'For what you\'ll come back to: the three dots on a title move it here.'),
      Shelf.completed => ('Nothing finished yet', 'Films you finish come here by themselves, and series when you see their last episode.'),
      Shelf.dropped => ('Nothing dropped', 'For what you won\'t go on with: the three dots on a title move it here.'),
    };
    return ListView(padding: const EdgeInsets.fromLTRB(36, 90, 36, 30), children: [
      Icon(s == null ? Icons.video_library_rounded : shelfIcons[s], size: 52, color: Ink2.accent),
      const SizedBox(height: 16),
      Text(title, textAlign: TextAlign.center, style: const TextStyle(fontSize: 19, fontWeight: FontWeight.w700)),
      const SizedBox(height: 8),
      Text(line, textAlign: TextAlign.center, style: const TextStyle(color: Ink2.soft, height: 1.4)),
    ]);
  }

  Widget _grid(List<ShelfTitle> l, bool all) => LayoutBuilder(builder: (context, box) {
        const gap = 12.0;
        final n = ((box.maxWidth - 32 + gap) / ((box.maxWidth > 700 ? 150 : 104) + gap)).floor().clamp(2, 9);
        final w = (box.maxWidth - 32 - gap * (n - 1)) / n;
        final text = MediaQuery.textScalerOf(context).scale(34) + 14;
        return GridView.builder(
          padding: EdgeInsets.fromLTRB(16, 10, 16, 30 + MediaQuery.paddingOf(context).bottom),
          gridDelegate: SliverGridDelegateWithFixedCrossAxisCount(crossAxisCount: n, crossAxisSpacing: gap, mainAxisSpacing: 14, mainAxisExtent: w * 1.5 + text),
          itemCount: l.length,
          itemBuilder: (_, i) => _Card(l[i], w, all: all, onTap: () => _open(l[i])),
        );
      });
}

class _Chip extends StatelessWidget {
  const _Chip(this.label, this.n, this.icon, {required this.on, required this.onTap});
  final String label;
  final int n;
  final IconData? icon;
  final bool on;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) => Material(
        color: on ? Colors.white : const Color(0x14FFFFFF),
        borderRadius: BorderRadius.circular(20),
        child: InkWell(
          borderRadius: BorderRadius.circular(20),
          onTap: onTap,
          child: Padding(
            padding: const EdgeInsets.symmetric(horizontal: 13),
            child: Row(mainAxisSize: MainAxisSize.min, children: [
              if (icon != null) ...[Icon(icon, size: 16, color: on ? Colors.black : Ink2.soft), const SizedBox(width: 6)],
              Text(label, style: TextStyle(fontSize: 13.5, fontWeight: FontWeight.w700, color: on ? Colors.black : Colors.white)),
              if (n > 0) ...[const SizedBox(width: 6), Text('$n', style: TextStyle(fontSize: 12.5, fontWeight: FontWeight.w600, color: on ? Colors.black54 : Ink2.faint))],
            ]),
          ),
        ),
      );
}

class _Card extends StatelessWidget {
  const _Card(this.t, this.w, {required this.all, required this.onTap});
  final ShelfTitle t;
  final double w;
  final bool all;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    void pick() => pickShelf(context, t.id, t.type, t.name, t.poster);
    final r = Looks.i.corners;
    return GestureDetector(
      onTap: onTap,
      onLongPress: pick,
      behavior: HitTestBehavior.opaque,
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        ClipRRect(
          borderRadius: BorderRadius.circular(r),
          child: SizedBox(
            width: w,
            height: w * 1.5,
            child: Stack(fit: StackFit.expand, children: [
              Pic(t.poster, width: w, height: w * 1.5, label: t.name, radius: 0),
              // among all of them, which list it's on
              if (all)
                Positioned(
                  left: 6,
                  top: 6,
                  child: Container(
                    padding: const EdgeInsets.all(4),
                    decoration: const BoxDecoration(color: Color(0xB3000000), shape: BoxShape.circle),
                    child: Icon(shelfIcons[t.shelf], size: 14, color: t.shelf == Shelf.completed ? const Color(0xFF34C759) : Colors.white, semanticLabel: t.shelf.label),
                  ),
                ),
              Positioned(
                right: 0,
                top: 0,
                child: Semantics(
                  button: true,
                  label: 'Move ${t.name}',
                  excludeSemantics: true,
                  child: GestureDetector(
                    onTap: pick,
                    behavior: HitTestBehavior.opaque,
                    child: Padding(
                      padding: const EdgeInsets.fromLTRB(12, 6, 6, 12),
                      child: Container(
                        padding: const EdgeInsets.all(4),
                        decoration: const BoxDecoration(color: Color(0xB3000000), shape: BoxShape.circle),
                        child: const Icon(Icons.more_horiz_rounded, size: 16),
                      ),
                    ),
                  ),
                ),
              ),
              if (t.done != null)
                Positioned(left: 0, right: 0, bottom: 0, child: LinearProgressIndicator(value: t.done, minHeight: 4, color: Ink2.accent, backgroundColor: Colors.black54)),
            ]),
          ),
        ),
        const SizedBox(height: 6),
        Text(t.name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w600, fontSize: 12.5)),
        Text(t.line, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Ink2.faint, fontSize: 11)),
      ]),
    );
  }
}

/// Which of the Library's lists a title is on, to move it.
Future<void> pickShelf(BuildContext context, String id, String type, String name, String poster) async {
  await Seen.i.load();
  await ShelfData.i.load();
  if (!context.mounted) return;
  final at = ShelfData.i.all().where((t) => t.id == id).firstOrNull;
  final to = await showModalBottomSheet<String>(
    context: context,
    backgroundColor: const Color(0xF2161A24),
    isScrollControlled: true,
    builder: (c) => SafeArea(
      child: SingleChildScrollView(
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(20, 18, 20, 8),
            child: Align(alignment: Alignment.centerLeft, child: Text(name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w700))),
          ),
          for (final s in Shelf.values)
            ListTile(
              leading: Icon(shelfIcons[s], color: s == at?.shelf ? Ink2.accent : Ink2.soft),
              title: Text(s.label),
              trailing: s == at?.shelf ? Icon(Icons.check_rounded, color: Ink2.accent) : null,
              onTap: () => Navigator.pop(c, s.name),
            ),
          if (at != null) ...[
            const Divider(height: 1, color: Colors.white12),
            if (at.byHand)
              ListTile(leading: const Icon(Icons.auto_awesome_rounded, color: Ink2.soft), title: const Text('Let it sort itself'), onTap: () => Navigator.pop(c, '')),
            ListTile(leading: const Icon(Icons.remove_circle_outline_rounded, color: Ink2.soft), title: const Text('Take out of the Library'), onTap: () => Navigator.pop(c, ShelfMark.off)),
          ],
          const SizedBox(height: 8),
        ]),
      ),
    ),
  );
  if (to == null || (to == at?.shelf.name && at!.byHand)) return;
  await ShelfData.i.put(id, type, name, poster, to);
  if (!context.mounted) return;
  toast(context, to == ShelfMark.off ? 'Out of the Library' : to.isEmpty ? 'It sorts itself again' : 'Now in ${Shelf.of(to)!.label}');
}

/// A film or a series held, anywhere: what to do with it (the owner, 2027-01-01: on the phone holding one did nothing).
/// Its page, watched or not, and the Library's lists, the one it's on marked.
Future<void> titleMenu(BuildContext context, Preview t) async {
  await Seen.i.load();
  await ShelfData.i.load();
  if (!context.mounted) return;
  final at = ShelfData.i.all().where((x) => x.id == t.id).firstOrNull;
  final film = t.type == 'movie', seen = Seen.i.done(t.id);
  Widget line(BuildContext c, IconData icon, String text, String value, {bool on = false, Color? color}) => ListTile(
        dense: true,
        leading: Icon(icon, color: on ? Ink2.accent : color ?? Ink2.soft),
        title: Text(text, style: TextStyle(fontSize: 16, fontWeight: on ? FontWeight.w700 : FontWeight.w500, color: color)),
        trailing: on ? Icon(Icons.check_rounded, color: Ink2.accent) : null,
        onTap: () => Navigator.pop(c, value),
      );
  Widget box(List<Widget> l) => Padding(
        padding: const EdgeInsets.fromLTRB(16, 0, 16, 12),
        child: Material(color: const Color(0xFF1E1E23), borderRadius: BorderRadius.circular(16), clipBehavior: Clip.antiAlias, child: Column(children: l)),
      );
  final go = await showModalBottomSheet<String>(
    context: context,
    backgroundColor: const Color(0xFF121215),
    showDragHandle: true,
    isScrollControlled: true,
    useSafeArea: true,
    shape: const RoundedRectangleBorder(borderRadius: BorderRadius.vertical(top: Radius.circular(28))),
    builder: (c) => SafeArea(
      child: SingleChildScrollView(
        child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(20, 0, 20, 16),
            child: Row(children: [
              Pic(t.poster, width: 56, height: 84, radius: 10, label: t.name),
              const SizedBox(width: 14),
              Expanded(
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Text(t.name, maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 19, fontWeight: FontWeight.w700, height: 1.15)),
                  const SizedBox(height: 4),
                  Text(at == null ? t.year : 'In your Library · ${at.shelf.label}', maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Ink2.soft, fontSize: 13)),
                ]),
              ),
            ]),
          ),
          box([
            line(c, Icons.info_outline_rounded, 'Go to details', 'details'),
            if (film) line(c, seen ? Icons.remove_done_rounded : Icons.check_circle_outline_rounded, seen ? 'Mark as not watched' : 'Mark as watched', 'seen'),
          ]),
          const Padding(
            padding: EdgeInsets.fromLTRB(22, 0, 20, 8),
            child: Text('YOUR LIBRARY', style: TextStyle(color: Colors.white54, letterSpacing: 0.8, fontWeight: FontWeight.w600, fontSize: 12)),
          ),
          box([
            // planned first: what a film not seen yet is held for
            for (final s in [Shelf.plan, ...Shelf.values.where((s) => s != Shelf.plan)]) line(c, shelfIcons[s] ?? Icons.bookmark_rounded, s.label, 'on:${s.name}', on: s == at?.shelf),
            if (at != null) line(c, Icons.remove_circle_outline_rounded, 'Take out of the Library', 'on:${ShelfMark.off}', color: const Color(0xFFFF6961)),
          ]),
        ]),
      ),
    ),
  );
  if (go == null) return;
  if (go == 'details') {
    if (context.mounted) await Navigator.of(context).push(ZoomRoute(builder: (_) => DetailsPage(t)));
    return;
  }
  var said = '';
  if (go == 'seen') {
    await Seen.i.mark(t.id, !seen);
    if (!seen && Store.i.progress[t.id] != null) await Store.i.forget(t.id);
    Store.i.touched();
    said = seen ? 'Marked as not watched' : 'Marked as watched';
  } else {
    final to = go.substring(3);
    if (to == at?.shelf.name && at!.byHand) return;
    await ShelfData.i.put(t.id, t.type, t.name, t.poster, to);
    said = to == ShelfMark.off ? 'Out of the Library' : 'Now in ${Shelf.of(to)!.label}';
  }
  if (context.mounted) toast(context, said);
}

/// Whether a title has that menu: a film or a series an add-on can say the name of, not a live event nor the list's own.
bool hasTitleMenu(Preview t) => (t.type == 'movie' || t.type == 'series' || t.type == 'anime') && !t.id.startsWith('iptv:') && !t.id.startsWith('jf:');
