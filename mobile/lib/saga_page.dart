import 'package:flutter/material.dart';

import 'addons.dart';
import 'details.dart';
import 'looks.dart';
import 'menu_look.dart';
import 'prefs.dart';
import 'saga_brain.dart';
import 'saga_data.dart';
import 'store.dart';
import 'ui.dart';
import 'zoom_route.dart';
import 'wide_pick.dart';

/// Movies' row of sagas (the owner, 2027-01-01): each its picture, its name and how far along you are.
class SagaRow extends StatefulWidget {
  const SagaRow({super.key, required this.heading});
  final Widget heading;
  @override
  State<SagaRow> createState() => _SagaRowState();
}

class _SagaRowState extends State<SagaRow> {
  @override
  void initState() {
    super.initState();
    Sagas.i.ahead();
  }

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: Listenable.merge([Sagas.i, Store.i]),
        builder: (context, _) {
          final l = rowSagas(Sagas.i.all, Sagas.i.begun, 24);
          if (l.isEmpty) return const SizedBox.shrink();
          void all() => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const AllSagas()));
          final w = Looks.i.cwW, h = w * 9 / 16;
          return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Row(children: [
              Expanded(child: widget.heading),
              Padding(
                padding: const EdgeInsets.only(right: 12, top: 10),
                child: TextButton(onPressed: all, child: Text('See all', style: TextStyle(color: Ink2.accent, fontWeight: FontWeight.w700))),
              ),
            ]),
            SizedBox(
              height: h,
              child: ListView.separated(
                scrollDirection: Axis.horizontal,
                padding: const EdgeInsets.symmetric(horizontal: 16),
                itemCount: l.length,
                separatorBuilder: (_, __) => const SizedBox(width: 12),
                itemBuilder: (_, i) => SagaCard(l[i], w, h, onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => SagaPage(l[i])))),
              ),
            ),
          ]);
        },
      );
}

class SagaCard extends StatelessWidget {
  const SagaCard(this.s, this.w, this.h, {super.key, required this.onTap});
  final Saga s;
  final double w, h;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final (seen, all) = Sagas.i.count(s);
    final color = Color(s.color);
    return Semantics(
      button: true,
      label: '${s.name}, $seen of $all watched',
      excludeSemantics: true,
      child: GestureDetector(
        onTap: onTap,
        child: ClipRRect(
          borderRadius: BorderRadius.circular(14),
          child: SizedBox(
            width: w,
            height: h,
            child: Stack(fit: StackFit.expand, children: [
              Pic(s.wide, width: w, height: h, radius: 0),
              DecoratedBox(
                decoration: BoxDecoration(
                  gradient: LinearGradient(begin: Alignment.topCenter, end: Alignment.bottomCenter, stops: const [0.25, 1], colors: [Colors.transparent, Color.lerp(color, Colors.black, 0.72)!.withValues(alpha: 0.96)]),
                ),
              ),
              Padding(
                padding: const EdgeInsets.fromLTRB(12, 10, 12, 10),
                child: Column(mainAxisAlignment: MainAxisAlignment.end, crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Text(s.name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 15.5, fontWeight: FontWeight.w800)),
                  const SizedBox(height: 5),
                  Row(children: [
                    Expanded(child: _Bar(all == 0 ? 0 : seen / all, color, 4)),
                    const SizedBox(width: 9),
                    Text(seen == 0 ? '$all titles' : '$seen of $all', style: const TextStyle(fontSize: 11.5, fontWeight: FontWeight.w600, color: Color(0xCCFFFFFF))),
                  ]),
                ]),
              ),
            ]),
          ),
        ),
      ),
    );
  }
}

class _Bar extends StatelessWidget {
  const _Bar(this.f, this.color, this.h);
  final double f, h;
  final Color color;
  @override
  Widget build(BuildContext context) => ClipRRect(
        borderRadius: BorderRadius.circular(h),
        child: LinearProgressIndicator(value: f, minHeight: h, color: color, backgroundColor: const Color(0x40FFFFFF)),
      );
}

/// Every saga, by kind, those begun first.
class AllSagas extends StatefulWidget {
  const AllSagas({super.key});
  @override
  State<AllSagas> createState() => _AllSagasState();
}

class _AllSagasState extends State<AllSagas> {
  static const _on = 'Started';
  String? group;
  final _find = TextEditingController();

  @override
  void initState() {
    super.initState();
    Sagas.i.ahead();
  }

  @override
  void dispose() {
    _find.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        backgroundColor: Ink2.page,
        appBar: AppBar(backgroundColor: Ink2.page, surfaceTintColor: Colors.transparent, title: const Text('Sagas', style: TextStyle(fontWeight: FontWeight.w800))),
        body: ListenableBuilder(
          listenable: Listenable.merge([Sagas.i, Store.i, _find]),
          builder: (context, _) {
            final all = Sagas.i.all;
            final on = all.where(Sagas.i.begun).toList();
            final groups = [if (on.isNotEmpty) _on, ...sagaGroups(all)];
            final at = groups.contains(group) ? group! : groups.firstOrNull;
            final q = _find.text.trim().toLowerCase();
            // what's typed is looked for in every kind, and among the titles too
            final l = q.isNotEmpty
                ? [for (final s in all) if (s.name.toLowerCase().contains(q) || s.titles.any((t) => t.name.toLowerCase().contains(q))) s]
                : at == _on
                    ? on
                    : [for (final s in all) if (s.group == at) s];
            return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
              Padding(
                padding: const EdgeInsets.fromLTRB(16, 0, 16, 10),
                child: TextField(
                  controller: _find,
                  textInputAction: TextInputAction.search,
                  decoration: InputDecoration(
                    hintText: 'Find a saga or a title',
                    prefixIcon: const Icon(Icons.search_rounded),
                    suffixIcon: q.isEmpty ? null : IconButton(tooltip: 'Clear', icon: const Icon(Icons.close_rounded), onPressed: _find.clear),
                    filled: true,
                    fillColor: const Color(0x14FFFFFF),
                    isDense: true,
                    border: OutlineInputBorder(borderRadius: BorderRadius.circular(14), borderSide: BorderSide.none),
                  ),
                ),
              ),
              if (q.isEmpty)
                SizedBox(
                  height: 42,
                  child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 16), children: [
                    for (final g in groups)
                      Padding(
                        padding: const EdgeInsets.only(right: 8, bottom: 6),
                        child: GestureDetector(
                          onTap: () => setState(() => group = g),
                          child: Container(
                            alignment: Alignment.center,
                            padding: const EdgeInsets.symmetric(horizontal: 15),
                            decoration: BoxDecoration(color: g == at ? Colors.white : const Color(0x14FFFFFF), borderRadius: BorderRadius.circular(20)),
                            child: Text(g, style: TextStyle(fontSize: 13.5, fontWeight: FontWeight.w700, color: g == at ? Colors.black : Colors.white)),
                          ),
                        ),
                      ),
                  ]),
                ),
              Expanded(
                child: l.isEmpty && q.isNotEmpty
                    ? const Center(child: Text('No saga with that name', style: TextStyle(color: Ink2.soft)))
                    : LayoutBuilder(builder: (context, box) {
                        const gap = 12.0;
                        final n = ((box.maxWidth - 32 + gap) / (230 + gap)).ceil().clamp(1, 8);
                        final w = (box.maxWidth - 32 - gap * (n - 1)) / n;
                        return GridView.builder(
                          keyboardDismissBehavior: ScrollViewKeyboardDismissBehavior.onDrag,
                          padding: EdgeInsets.fromLTRB(16, 8, 16, 30 + MediaQuery.paddingOf(context).bottom),
                          gridDelegate: SliverGridDelegateWithFixedCrossAxisCount(crossAxisCount: n, crossAxisSpacing: gap, mainAxisSpacing: gap, mainAxisExtent: w * 9 / 16),
                          itemCount: l.length,
                          itemBuilder: (_, i) => SagaCard(l[i], w, w * 9 / 16, onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => SagaPage(l[i])))),
                        );
                      }),
              ),
            ]);
          },
        ),
      );
}

/// A saga: its titles along one line, chapter by chapter, in the order they came out or the story's own, and the next
/// one to see. Lumen's own look.
class SagaPage extends StatefulWidget {
  const SagaPage(this.s, {super.key, this.ask = true});
  final Saga s;

  /// Off in tests: nothing asked of the add-ons.
  final bool ask;
  @override
  State<SagaPage> createState() => _SagaPageState();
}

class _SagaPageState extends State<SagaPage> {
  int route = 0;
  Saga get s => widget.s;
  late final Color color = Color(s.color);
  final _lines = <(int, int), ScrollController>{};

  @override
  void dispose() {
    for (final c in _lines.values) {
      c.dispose();
    }
    super.dispose();
  }

  @override
  void initState() {
    super.initState();
    if (widget.ask) Sagas.i.open(s);
  }

  void _open(SagaTitle t) => Navigator.of(context)
          .push(ZoomRoute(builder: (_) => DetailsPage(Preview({'id': t.id, 'type': t.type, 'name': t.name, 'poster': t.poster, 'background': t.wide, 'releaseInfo': '${t.year}'}))))
          .then((_) {
        if (mounted) Sagas.i.changed();
      });

  Future<void> _hold(SagaTitle t) async {
    final seen = Sagas.i.done(t) >= 1;
    final known = t.film || episodesOf(t, Sagas.i.seasons[t.id]).isNotEmpty;
    final to = await showModalBottomSheet<bool>(
      context: context,
      backgroundColor: const Color(0xF2161A24),
      builder: (c) => SafeArea(
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          ListTile(title: Text(t.name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w700)), subtitle: Text(t.line)),
          if (known)
            ListTile(
              leading: Icon(seen ? Icons.remove_done_rounded : Icons.check_circle_rounded, color: Ink2.soft),
              title: Text(seen ? 'Mark as not watched' : 'Mark as watched'),
              onTap: () => Navigator.pop(c, !seen),
            ),
          ListTile(leading: const Icon(Icons.info_outline_rounded, color: Ink2.soft), title: const Text('Open its page'), onTap: () {
            Navigator.pop(c);
            _open(t);
          }),
          const SizedBox(height: 8),
        ]),
      ),
    );
    if (to != null) await Sagas.i.mark(t, to);
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        backgroundColor: Ink2.page,
        body: ListenableBuilder(
          listenable: Listenable.merge([Sagas.i, Store.i]),
          builder: (context, _) {
            final wrong = Sagas.i.wrong;
            final r = s.routes[route];
            final l = [for (final t in r.titles) if (!wrong.contains(t.id)) t];
            final done = {for (final t in l) t.key: Sagas.i.done(t)};
            final seen = done.values.where((d) => d >= 1).length;
            final next = l.where((t) => done[t.key]! < 1).firstOrNull;
            final wide = MediaQuery.sizeOf(context).width >= 700;
            return Stack(children: [
              ListView(padding: EdgeInsets.only(bottom: 40 + MediaQuery.paddingOf(context).bottom), children: [
                _head(l, done, seen, next, wide),
                if (s.routes.length > 1)
                  Padding(
                    padding: const EdgeInsets.fromLTRB(20, 20, 20, 0),
                    child: Wrap(spacing: 8, runSpacing: 8, children: [
                      for (final (i, x) in s.routes.indexed)
                        GestureDetector(
                          onTap: () => setState(() => route = i),
                          child: Container(
                            padding: const EdgeInsets.symmetric(horizontal: 15, vertical: 8),
                            decoration: BoxDecoration(color: i == route ? Colors.white : const Color(0x14FFFFFF), borderRadius: BorderRadius.circular(20)),
                            child: Text(x.name, style: TextStyle(fontSize: 13.5, fontWeight: FontWeight.w700, color: i == route ? Colors.black : Colors.white)),
                          ),
                        ),
                    ]),
                  ),
                for (final (i, c) in r.chapters.indexed)
                  if (c.titles.any((t) => done.containsKey(t.key))) _chapter(i, c, done, next, l),
              ]),
              Positioned(
                left: 14,
                top: MediaQuery.paddingOf(context).top + 8,
                child: RoundIcon(Icons.arrow_back_rounded, () => Navigator.of(context).pop(), tip: 'Back', dark: true),
              ),
            ]);
          },
        ),
      );

  Widget _head(List<SagaTitle> l, Map<String, double> done, int seen, SagaTitle? next, bool wide) {
    final w = MediaQuery.sizeOf(context).width;
    final h = (wide ? 400.0 : w * 0.82).clamp(260.0, 420.0);
    return SizedBox(
      height: h + (wide ? 0 : 70),
      child: Stack(children: [
        Positioned(
          left: 0,
          right: 0,
          top: 0,
          height: h,
          // the largest there is, of the saga's other titles too (the owner, 2027-01-02: an old show's was very small)
          child: WideArt(
            id: s.picture,
            type: s.titles.where((t) => t.id == s.picture).firstOrNull?.type ?? 'movie',
            own: sharp(s.wide),
            also: sagaPictures(s),
            build: (u) => Pic(u, width: w, height: h, radius: 0),
          ),
        ),
        Positioned.fill(
          child: DecoratedBox(
            decoration: BoxDecoration(
              gradient: LinearGradient(begin: Alignment.topCenter, end: Alignment.bottomCenter, stops: [0, 0.35, wide ? 1 : h / (h + 70)], colors: [const Color(0x66000000), const Color(0x22000000), Color.alphaBlend(Ink2.page, const Color(0xFF0B0B0D))]),
            ),
          ),
        ),
        Positioned(
          left: 20,
          right: 20,
          bottom: 0,
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text(s.name, maxLines: 2, overflow: TextOverflow.ellipsis, style: TextStyle(fontSize: wide ? 40 : 30, fontWeight: FontWeight.w900, height: 1.08)),
            const SizedBox(height: 12),
            if (next != null)
              FilledButton.icon(
                style: FilledButton.styleFrom(
                  backgroundColor: color,
                  foregroundColor: color.computeLuminance() > 0.4 ? Colors.black : Colors.white,
                  padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 12),
                ),
                onPressed: () => _open(next),
                icon: const Icon(Icons.play_arrow_rounded),
                label: Text('${seen == 0 && done[next.key] == 0 ? 'Start' : 'Continue'} · ${next.name}${next.season == null ? '' : ' S${next.season}'}', maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w800)),
              )
            else if (l.isNotEmpty)
              Row(children: [Icon(Icons.check_circle_rounded, color: color), const SizedBox(width: 8), const Text('You\'ve seen it all', style: TextStyle(fontWeight: FontWeight.w700, fontSize: 16))]),
            const SizedBox(height: 14),
            // a mark for each title, in order
            SizedBox(
              height: 6,
              width: wide ? 560 : double.infinity,
              child: Row(children: [
                for (final (i, t) in l.indexed) ...[
                  if (i > 0) SizedBox(width: l.length > 25 ? 2 : 4),
                  Expanded(child: _Bar(done[t.key]!, color, 6)),
                ],
              ]),
            ),
            const SizedBox(height: 7),
            Text('$seen of ${l.length} watched', style: const TextStyle(color: Ink2.soft, fontWeight: FontWeight.w600, fontSize: 13)),
            const Text('Hold a title to mark it as watched', style: TextStyle(color: Ink2.faint, fontSize: 12)),
          ]),
        ),
      ]),
    );
  }

  Widget _chapter(int i, SagaChapter c, Map<String, double> done, SagaTitle? next, List<SagaTitle> all) {
    final l = [for (final t in c.titles) if (done.containsKey(t.key)) t];
    final seen = l.where((t) => done[t.key]! >= 1).length;
    final w = MediaQuery.sizeOf(context).width >= 700 ? 138.0 : 112.0;
    final text = MediaQuery.textScalerOf(context).scale(46) + 8;
    return Padding(
      padding: const EdgeInsets.only(top: 26),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Padding(
          padding: const EdgeInsets.symmetric(horizontal: 20),
          child: Row(crossAxisAlignment: CrossAxisAlignment.end, children: [
            Expanded(
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Text('CHAPTER ${i + 1}', style: TextStyle(fontSize: 11, fontWeight: FontWeight.w800, letterSpacing: 1.2, color: Color.lerp(color, Colors.white, 0.35))),
                const SizedBox(height: 2),
                Text(c.name, style: const TextStyle(fontSize: 21, fontWeight: FontWeight.w800)),
              ]),
            ),
            Text('${c.years}   $seen/${l.length}', style: const TextStyle(color: Ink2.faint, fontSize: 12.5, fontWeight: FontWeight.w600)),
          ]),
        ),
        const SizedBox(height: 12),
        SizedBox(
          height: 26 + w * 1.5 + text,
          child: ListView.builder(
            scrollDirection: Axis.horizontal,
            // the next one is in sight when its chapter shows
            controller: _lines.putIfAbsent((route, i), () => ScrollController(initialScrollOffset: l.contains(next) ? ((l.indexOf(next!) - 1).clamp(0, 99) * (w + 14)) : 0)),
            padding: const EdgeInsets.symmetric(horizontal: 20),
            itemCount: l.length,
            itemBuilder: (_, k) => _stop(l[k], all.indexOf(l[k]) + 1, w, done, before: k > 0 ? done[l[k - 1].key]! >= 1 : null, last: k == l.length - 1, next: l[k] == next),
          ),
        ),
      ]),
    );
  }

  /// A title on the line: its number in a dot, the line filled up to where you are, its poster under it.
  Widget _stop(SagaTitle t, int n, double w, Map<String, double> done, {required bool? before, required bool last, required bool next}) {
    final d = done[t.key]!, full = d >= 1;
    const gap = 14.0;
    const off = Color(0x33FFFFFF);
    return SizedBox(
      width: w + gap,
      child: GestureDetector(
        behavior: HitTestBehavior.opaque,
        onTap: () => _open(t),
        onLongPress: () => _hold(t),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          SizedBox(
            height: 26,
            child: Row(children: [
              Container(
                width: 22,
                height: 22,
                alignment: Alignment.center,
                decoration: BoxDecoration(color: full ? color : Ink2.card, shape: BoxShape.circle, border: Border.all(color: full || next ? color : off, width: 2)),
                child: full
                    ? Icon(Icons.check_rounded, size: 13, color: color.computeLuminance() > 0.4 ? Colors.black : Colors.white)
                    : Text('$n', style: const TextStyle(fontSize: 9.5, fontWeight: FontWeight.w800)),
              ),
              Expanded(child: last ? const SizedBox.shrink() : Container(height: 3, color: full ? color : off)),
            ]),
          ),
          Container(
            foregroundDecoration: next ? BoxDecoration(borderRadius: BorderRadius.circular(Looks.i.corners), border: Border.all(color: color, width: 2.5)) : null,
            child: ClipRRect(
              borderRadius: BorderRadius.circular(Looks.i.corners),
              child: SizedBox(
                width: w,
                height: w * 1.5,
                child: Stack(fit: StackFit.expand, children: [
                  Pic(t.poster, width: w, height: w * 1.5, label: t.name, radius: 0),
                  if (t.season != null)
                    Positioned(
                      right: 6,
                      top: 6,
                      child: Container(
                        padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 2),
                        decoration: BoxDecoration(color: const Color(0xCC000000), borderRadius: BorderRadius.circular(8)),
                        child: Text('S${t.season}', style: const TextStyle(fontSize: 11.5, fontWeight: FontWeight.w800)),
                      ),
                    ),
                  if (next)
                    Align(
                      alignment: Alignment.bottomCenter,
                      child: Container(
                        width: double.infinity,
                        padding: const EdgeInsets.symmetric(vertical: 4),
                        color: color,
                        child: Text(d > 0 ? 'KEEP WATCHING' : 'UP NEXT', textAlign: TextAlign.center, style: TextStyle(fontSize: 10, fontWeight: FontWeight.w800, letterSpacing: 0.6, color: color.computeLuminance() > 0.4 ? Colors.black : Colors.white)),
                      ),
                    ),
                  if (d > 0 && !full && !next) Align(alignment: Alignment.bottomCenter, child: _Bar(d, color, 4)),
                ]),
              ),
            ),
          ),
          const SizedBox(height: 6),
          SizedBox(width: w, child: Text(t.name, maxLines: 2, overflow: TextOverflow.ellipsis, style: TextStyle(fontSize: 12, height: 1.2, fontWeight: FontWeight.w600, color: full ? Ink2.soft : Colors.white))),
          SizedBox(width: w, child: Text(t.line, maxLines: 1, style: const TextStyle(fontSize: 11, color: Ink2.faint))),
        ]),
      ),
    );
  }
}

/// Customize Movies: where the sagas are, a key at the top, a row, or nowhere.
class SagasPlace extends StatelessWidget {
  const SagasPlace({super.key, required this.onChanged});
  final void Function(String at) onChanged;

  @override
  Widget build(BuildContext context) => MenuGroup([
        Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          const MenuRow(lead: [MenuIcon(Icons.route_rounded, Color(0xFFBF5AF2))], title: 'Sagas', sub: 'Films, series and anime in order'),
          Padding(
            padding: const EdgeInsets.fromLTRB(14, 0, 14, 12),
            child: SegmentedButton<String>(
              showSelectedIcon: false,
              segments: const [
                ButtonSegment(value: 'top', label: Text('Button', maxLines: 1)),
                ButtonSegment(value: 'row', label: Text('Row', maxLines: 1)),
                ButtonSegment(value: 'off', label: Text('Off', maxLines: 1)),
              ],
              selected: {AppPrefs.i.sagasAt},
              onSelectionChanged: (v) {
                AppPrefs.i.setSagasAt(v.first);
                onChanged(v.first);
              },
            ),
          ),
        ]),
      ]);
}

/// A saga's other titles, the newest first, for a larger picture than an old show's.
List<WideTitle> sagaPictures(Saga s) {
  final l = [...s.titles]..sort((a, b) => b.year - a.year);
  final seen = {s.picture};
  return [for (final t in l) if (seen.add(t.id)) (id: t.id, type: t.type)];
}
