import 'package:flutter/material.dart';

import 'addons.dart';
import 'calendar_brain.dart';
import 'calendar_data.dart';
import 'details.dart';
import 'seen.dart';
import 'ui.dart';
import 'zoom_route.dart';

/// Your calendar (the owner, 2027-01-01): the month with each day's poster filling its square, the day chosen under it
/// (beside it on an iPad), or day by day. Lumen's own look.
class CalendarPage extends StatefulWidget {
  const CalendarPage({super.key, this.now});

  /// For tests: what today is.
  final DateTime? now;
  @override
  State<CalendarPage> createState() => _CalendarPageState();
}

class _CalendarPageState extends State<CalendarPage> {
  late final DateTime today = dayOf(widget.now ?? DateTime.now());
  late DateTime month = DateTime(today.year, today.month);
  late DateTime day = today;
  bool agenda = false;
  // which way the month went, for how it slides in
  int way = 1;

  @override
  void initState() {
    super.initState();
    Seen.i.load().then((_) {
      if (mounted) setState(() {});
    });
    if (widget.now == null) Calendar.i.load();
  }

  void _month(int by) => setState(() {
        way = by;
        month = DateTime(month.year, month.month + by);
        // the day shown is one of the month's: today in its own month, else its first with something
        final n = Calendar.i.days;
        if (month.year == today.year && month.month == today.month) {
          day = today;
        } else {
          day = month;
          for (var d = month; d.month == month.month; d = DateTime(d.year, d.month, d.day + 1)) {
            if (n[d] != null) {
              day = d;
              break;
            }
          }
        }
      });

  void _pick(DateTime d) => setState(() {
        if (d.month != month.month || d.year != month.year) {
          way = d.isAfter(month) ? 1 : -1;
          month = DateTime(d.year, d.month);
        }
        day = d;
      });

  void _open(Airing a) => Navigator.of(context).push(ZoomRoute(
      builder: (_) => DetailsPage(Preview({'id': a.show.id, 'type': a.show.type, 'name': a.show.name, 'poster': a.show.poster, if (a.show.back.isNotEmpty) 'background': a.show.back}))));

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: Calendar.i,
        builder: (context, _) {
          final c = Calendar.i;
          return Scaffold(
            backgroundColor: Ink2.page,
            appBar: AppBar(
              backgroundColor: Ink2.bar,
              title: const Text('Calendar', style: TextStyle(fontWeight: FontWeight.w700)),
              actions: [
                _Switch(agenda: agenda, pick: (v) => setState(() => agenda = v)),
                const SizedBox(width: 14),
              ],
              bottom: c.loading && c.total > 0
                  ? PreferredSize(
                      preferredSize: const Size.fromHeight(2),
                      child: LinearProgressIndicator(value: c.total == 0 ? null : 1 - c.left / c.total, minHeight: 2, color: Ink2.accent, backgroundColor: Colors.transparent),
                    )
                  : null,
            ),
            body: RefreshIndicator(
              onRefresh: () => c.load(again: true),
              child: c.days.isEmpty && !c.loading ? _nothing() : (agenda ? _agenda(c) : _both(c)),
            ),
          );
        },
      );

  Widget _nothing() => ListView(padding: const EdgeInsets.fromLTRB(32, 120, 32, 0), children: [
        Icon(Icons.calendar_month_rounded, size: 54, color: Ink2.accent),
        const SizedBox(height: 18),
        const Text('Nothing on your calendar yet', textAlign: TextAlign.center, style: TextStyle(fontSize: 20, fontWeight: FontWeight.w700)),
        const SizedBox(height: 8),
        const Text('Save a series to My list, or start watching one, and its new episodes show here on the day they come out.',
            textAlign: TextAlign.center, style: TextStyle(color: Ink2.soft, height: 1.4)),
      ]);

  Widget _both(Calendar c) => LayoutBuilder(builder: (context, box) {
        final wide = box.maxWidth >= 820;
        final grid = _grid(c, wide ? box.maxWidth * 0.6 : box.maxWidth, wide ? box.maxHeight : null);
        if (!wide) {
          return ListView(padding: const EdgeInsets.only(bottom: 40), children: [grid, _dayList(c)]);
        }
        return Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
          SizedBox(width: box.maxWidth * 0.6, child: SingleChildScrollView(physics: const AlwaysScrollableScrollPhysics(), child: grid)),
          Expanded(child: ListView(padding: const EdgeInsets.only(top: 8, right: 10, bottom: 40), children: [_dayList(c)])),
        ]);
      });

  Widget _grid(Calendar c, double width, double? tall) {
    final first = MaterialLocalizations.of(context).firstDayOfWeekIndex;
    final ds = monthDays(month.year, month.month, firstWeekday: first);
    final w = (width - 24) / 7 - 5;
    // beside the day's list the whole month is on the screen, its squares as low as that takes
    final h = tall == null ? w * 1.36 : ((tall - 110) / (ds.length / 7) - 5).clamp(56.0, w * 1.36);
    return GestureDetector(
      onHorizontalDragEnd: (d) {
        final v = d.primaryVelocity ?? 0;
        if (v.abs() > 200) _month(v < 0 ? 1 : -1);
      },
      behavior: HitTestBehavior.opaque,
      child: Padding(
        padding: const EdgeInsets.fromLTRB(12, 6, 12, 8),
        child: Column(children: [
          Row(children: [
            const SizedBox(width: 4),
            Expanded(
              child: Text.rich(
                TextSpan(text: monthNames[month.month - 1], children: [TextSpan(text: '  ${month.year}', style: const TextStyle(color: Ink2.faint, fontWeight: FontWeight.w500))]),
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: const TextStyle(fontSize: 22, fontWeight: FontWeight.w800, letterSpacing: -0.4),
              ),
            ),
            if (month.month != today.month || month.year != today.year || day != today)
              TextButton(onPressed: () => _pick(today), child: Text('Today', style: TextStyle(color: Ink2.accent, fontWeight: FontWeight.w700))),
            IconButton(tooltip: 'Month before', onPressed: () => _month(-1), icon: const Icon(Icons.chevron_left_rounded)),
            IconButton(tooltip: 'Next month', onPressed: () => _month(1), icon: const Icon(Icons.chevron_right_rounded)),
          ]),
          const SizedBox(height: 4),
          Row(children: [
            for (var i = 0; i < 7; i++)
              Expanded(
                  child: Center(
                      child: Text(weekdayNames[(first + i) % 7].substring(0, 3).toUpperCase(), style: const TextStyle(fontSize: 10.5, letterSpacing: 0.8, fontWeight: FontWeight.w700, color: Ink2.faint)))),
          ]),
          const SizedBox(height: 6),
          AnimatedSwitcher(
            duration: const Duration(milliseconds: 260),
            switchInCurve: Curves.easeOutCubic,
            transitionBuilder: (w, a) => FadeTransition(
                opacity: a, child: SlideTransition(position: Tween(begin: Offset((w.key == ValueKey(month) ? 0.12 : -0.12) * way, 0), end: Offset.zero).animate(a), child: w)),
            layoutBuilder: (now, old) => Stack(alignment: Alignment.topCenter, children: [...old, if (now != null) now]),
            child: Column(
              key: ValueKey(month),
              children: [
                for (var r = 0; r < ds.length; r += 7)
                  Row(children: [
                    for (final d in ds.sublist(r, r + 7))
                      Expanded(
                        child: Padding(
                          padding: const EdgeInsets.all(2.5),
                          child: _DayBox(d, c.days[d] ?? const [], inMonth: d.month == month.month, today: d == today, chosen: d == day, onTap: () => _pick(d), width: w, height: h),
                        ),
                      ),
                  ]),
              ],
            ),
          ),
        ]),
      ),
    );
  }

  Widget _dayList(Calendar c) {
    final l = c.days[day] ?? const <Airing>[];
    return Padding(
      padding: const EdgeInsets.fromLTRB(16, 10, 16, 0),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Text(dayTitle(day), style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w800)),
        Text([airWhen(day, today), if (l.isNotEmpty) l.length == 1 ? '1 title' : '${l.length} titles'].join('  ·  '), style: const TextStyle(color: Ink2.soft, fontSize: 13)),
        const SizedBox(height: 12),
        if (l.isEmpty) Padding(padding: const EdgeInsets.symmetric(vertical: 14), child: Text(c.loading ? 'Reading your series…' : 'Nothing of yours comes out this day.', style: const TextStyle(color: Ink2.faint))),
        for (final a in l) Padding(padding: const EdgeInsets.only(bottom: 10), child: AiringCard(a, today: today, onTap: () => _open(a))),
      ]),
    );
  }

  Widget _agenda(Calendar c) {
    final ds = c.days.keys.where((d) => !d.isBefore(today)).toList()..sort();
    if (ds.isEmpty) {
      return ListView(padding: const EdgeInsets.fromLTRB(32, 120, 32, 0), children: [
        Text(c.loading ? 'Reading your series…' : 'None of your series has a date ahead yet.', textAlign: TextAlign.center, style: const TextStyle(color: Ink2.soft)),
      ]);
    }
    return ListView.builder(
      padding: const EdgeInsets.fromLTRB(16, 8, 16, 40),
      itemCount: ds.length,
      itemBuilder: (_, i) {
        final d = ds[i];
        final newMonth = i == 0 || ds[i - 1].month != d.month || ds[i - 1].year != d.year;
        return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          if (newMonth)
            Padding(
              padding: EdgeInsets.only(top: i == 0 ? 4 : 20, bottom: 12),
              child: Text('${monthNames[d.month - 1]} ${d.year}', style: const TextStyle(fontSize: 22, fontWeight: FontWeight.w800, letterSpacing: -0.4)),
            ),
          Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
            SizedBox(
              width: 54,
              child: Column(children: [
                Text(weekdayNames[d.weekday % 7].substring(0, 3).toUpperCase(), style: TextStyle(fontSize: 11, letterSpacing: 0.8, fontWeight: FontWeight.w700, color: d == today ? Ink2.accent : Ink2.faint)),
                Text('${d.day}', style: TextStyle(fontSize: 28, height: 1.1, fontWeight: FontWeight.w800, color: d == today ? Ink2.accent : Colors.white)),
              ]),
            ),
            const SizedBox(width: 10),
            Expanded(
              child: Column(children: [
                for (final a in c.days[d]!) Padding(padding: const EdgeInsets.only(bottom: 10), child: AiringCard(a, today: today, onTap: () => _open(a))),
              ]),
            ),
          ]),
          const SizedBox(height: 8),
        ]);
      },
    );
  }
}

/// Month or day by day.
class _Switch extends StatelessWidget {
  const _Switch({required this.agenda, required this.pick});
  final bool agenda;
  final ValueChanged<bool> pick;

  @override
  Widget build(BuildContext context) => Container(
        padding: const EdgeInsets.all(3),
        decoration: BoxDecoration(color: Ink2.card, borderRadius: BorderRadius.circular(20)),
        child: Row(mainAxisSize: MainAxisSize.min, children: [
          for (final (v, name) in const [(false, 'Month'), (true, 'Agenda')])
            GestureDetector(
              onTap: () => pick(v),
              child: AnimatedContainer(
                duration: const Duration(milliseconds: 180),
                padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 7),
                decoration: BoxDecoration(color: v == agenda ? Colors.white : Colors.transparent, borderRadius: BorderRadius.circular(18)),
                child: Text(name, style: TextStyle(fontSize: 13, fontWeight: FontWeight.w700, color: v == agenda ? Colors.black : Ink2.soft)),
              ),
            ),
        ]),
      );
}

/// A day: its first title's poster fills it, its number over it, how many more in the corner.
class _DayBox extends StatelessWidget {
  const _DayBox(this.d, this.l, {required this.inMonth, required this.today, required this.chosen, required this.onTap, required this.width, required this.height});
  final DateTime d;
  final List<Airing> l;
  final bool inMonth, today, chosen;
  final VoidCallback onTap;
  final double width, height;

  @override
  Widget build(BuildContext context) {
    final h = height, r = BorderRadius.circular(width > 70 ? 12 : 9);
    final special = l.any((a) => a.tag != AirTag.none);
    return Semantics(
      button: true,
      selected: chosen,
      label: '${dayTitle(d)}, ${l.isEmpty ? 'nothing' : l.length == 1 ? '1 title' : '${l.length} titles'}',
      excludeSemantics: true,
      child: GestureDetector(
        onTap: onTap,
        child: Opacity(
          opacity: inMonth ? 1 : 0.32,
          child: Container(
            height: h,
            foregroundDecoration: BoxDecoration(
              borderRadius: r,
              border: chosen ? Border.all(color: Colors.white, width: 2.2) : (today ? Border.all(color: Ink2.accent, width: 1.8) : null),
            ),
            decoration: BoxDecoration(color: const Color(0xFF161618), borderRadius: r),
            clipBehavior: Clip.antiAlias,
            child: Stack(fit: StackFit.expand, children: [
              if (l.isNotEmpty) ...[
                Pic(width > h ? l.first.wide : l.first.show.poster, width: width, height: h, radius: 0, or: width > h ? l.first.wides.skip(1).toList() : l.first.wides),
                const DecoratedBox(
                    decoration: BoxDecoration(
                        gradient: LinearGradient(begin: Alignment.topCenter, end: Alignment.bottomCenter, stops: [0, 0.45, 1], colors: [Color(0xB3000000), Color(0x00000000), Color(0x59000000)]))),
              ],
              Positioned(
                left: 5,
                top: 4,
                child: today
                    ? Container(
                        padding: const EdgeInsets.symmetric(horizontal: 5, vertical: 1),
                        decoration: BoxDecoration(color: Ink2.accent, borderRadius: BorderRadius.circular(8)),
                        child: Text('${d.day}', style: TextStyle(fontSize: 12, fontWeight: FontWeight.w800, color: Ink2.accent.computeLuminance() > 0.5 ? Colors.black : Colors.white)),
                      )
                    : Text('${d.day}', style: TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700, color: l.isEmpty ? Ink2.faint : Colors.white)),
              ),
              if (special) Positioned(right: 6, top: 8, child: Container(width: 7, height: 7, decoration: BoxDecoration(color: Ink2.accent, shape: BoxShape.circle, border: Border.all(color: Colors.black54, width: 0.5)))),
              if (l.length > 1)
                Positioned(
                  right: 4,
                  bottom: 4,
                  child: Container(
                    padding: const EdgeInsets.symmetric(horizontal: 5, vertical: 1.5),
                    decoration: BoxDecoration(color: const Color(0xCC000000), borderRadius: BorderRadius.circular(8)),
                    child: Text('+${l.length - 1}', style: const TextStyle(fontSize: 10.5, fontWeight: FontWeight.w800, color: Colors.white)),
                  ),
                ),
            ]),
          ),
        ),
      ),
    );
  }
}

/// A title on its day: its picture, what it is, when.
class AiringCard extends StatelessWidget {
  const AiringCard(this.a, {super.key, required this.today, required this.onTap});
  final Airing a;
  final DateTime today;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final seen = !a.show.film && a.eps.every((e) => Seen.i.done(e.id));
    final line = a.show.film ? 'Release day' : [a.code, if (a.eps.length == 1 && a.first.title.isNotEmpty) a.first.title else if (a.eps.length > 1) '${a.eps.length} episodes'].join('  ·  ');
    final tag = switch (a.tag) { AirTag.premiere => 'Premiere', AirTag.season => 'New season', AirTag.film => 'Film', AirTag.none => null };
    return Material(
      color: const Color(0xFF161618),
      borderRadius: BorderRadius.circular(14),
      clipBehavior: Clip.antiAlias,
      child: InkWell(
        onTap: onTap,
        child: Row(children: [
          Stack(children: [
            Pic(a.wide, width: 132, height: 78, radius: 0, or: a.wides.skip(1).toList()),
            if (seen)
              Positioned(
                left: 6,
                bottom: 6,
                child: Container(
                  decoration: const BoxDecoration(color: Color(0xCC000000), shape: BoxShape.circle),
                  padding: const EdgeInsets.all(3),
                  child: const Icon(Icons.check_rounded, size: 14, color: Color(0xFF34C759)),
                ),
              ),
          ]),
          const SizedBox(width: 12),
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(a.show.name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700)),
              const SizedBox(height: 2),
              Text(line, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 12.5, color: Ink2.soft)),
              const SizedBox(height: 6),
              Row(children: [
                if (tag != null) ...[_pill(tag, Ink2.accent, Ink2.accent.computeLuminance() > 0.5 ? Colors.black : Colors.white), const SizedBox(width: 6)],
                Flexible(child: _pill(airWhen(a.day, today), const Color(0x26FFFFFF), Colors.white)),
              ]),
            ]),
          ),
          const SizedBox(width: 10),
        ]),
      ),
    );
  }

  static Widget _pill(String s, Color bg, Color ink) => Container(
        padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 2.5),
        decoration: BoxDecoration(color: bg, borderRadius: BorderRadius.circular(10)),
        child: Text(s, maxLines: 1, overflow: TextOverflow.ellipsis, style: TextStyle(fontSize: 11, fontWeight: FontWeight.w700, color: ink)),
      );
}
