part of 'downloads.dart';

/// Downloading in one tap (the owner, 2026-12-28: cleaner, kinder): the button turns while copies are looked for, a sheet
/// offers three sizes in plain words, and the button fills as it comes down. The add-ons' own file names are one tap
/// further, under "See every copy".

String get thisDevice => Platform.isIOS ? (isPhone ? 'iPhone' : 'iPad') : 'device';

enum DlKind { ask, best, good, small }

const dlKinds = {
  DlKind.ask: ('Ask each time', 'Three sizes to choose from'),
  DlKind.best: ('Best picture', 'The sharpest there is, 4K when it exists. Takes the most room'),
  DlKind.good: ('Balanced', '1080p: sharp, and quick to bring down'),
  DlKind.small: ('Smallest', 'For a trip, or when there\'s little room'),
};

/// How downloads are wanted, kept on this device alone (an iPad may want them large and a phone small).
class DlPrefs extends ChangeNotifier {
  DlPrefs._();
  static final DlPrefs i = DlPrefs._();
  DlKind kind = DlKind.ask;
  bool awake = true;

  Future<void> load() async {
    final p = await SharedPreferences.getInstance();
    kind = DlKind.values.asNameMap()[p.getString('dl_kind')] ?? DlKind.ask;
    awake = p.getBool('dl_awake') ?? true;
    notifyListeners();
  }

  Future<void> setKind(DlKind k) async {
    kind = k;
    notifyListeners();
    await (await SharedPreferences.getInstance()).setString('dl_kind', k.name);
  }

  Future<void> setAwake(bool on) async {
    awake = on;
    notifyListeners();
    await (await SharedPreferences.getInstance()).setBool('dl_awake', on);
  }
}

/// Filmed in a cinema: never by itself.
bool _cam(Source s) => RegExp(r'\b(cam|hd-?cam|cam-?rip|hd-?ts|telesync|telecine|hdtc)\b', caseSensitive: false).hasMatch(s.text);

/// The copy of [kind] among [list], which is in the add-ons' order (their first is the best of each quality).
Source pickCopy(List<Source> list, DlKind kind, {bool series = false}) {
  final clean = list.where((s) => !_cam(s)).toList();
  final all = clean.isEmpty ? list : clean;
  // those marked ready first
  final by = [...all.where((s) => s.markedReady), ...all.where((s) => !s.markedReady)];
  Source of(int q, double most) {
    final l = by.where((s) => s.quality == q).toList();
    return l.where((s) => s.gb > 0 && s.gb <= most).firstOrNull ?? (l.where((s) => s.gb > 0).toList()..sort((a, b) => a.gb.compareTo(b.gb))).firstOrNull ?? l.first;
  }

  final have = {for (final s in by) s.quality};
  switch (kind) {
    case DlKind.best:
      final q = have.reduce((a, b) => a > b ? a : b);
      // not the disc whole when a lighter one as sharp is there
      return of(q, q >= 2160 ? (series ? 12 : 30) : (series ? 6 : 16));
    case DlKind.small:
      final sized = by.where((s) => s.quality >= 480 && s.quality <= 1080 && s.gb >= (series ? 0.08 : 0.3)).toList()..sort((a, b) => a.gb.compareTo(b.gb));
      if (sized.isNotEmpty) return sized.first;
      for (final q in const [720, 480, 1080]) {
        if (have.contains(q)) return of(q, 99);
      }
      return by.last;
    default:
      for (final q in const [1080, 1440, 720]) {
        if (have.contains(q)) return of(q, series ? 4 : 9);
      }
      return by.where((s) => s.quality > 0).firstOrNull ?? by.first;
  }
}

/// The sizes worth offering, the same copy never twice.
List<(DlKind, Source)> dlChoices(List<Source> list, {bool series = false}) {
  final out = <(DlKind, Source)>[];
  for (final k in const [DlKind.good, DlKind.best, DlKind.small]) {
    final s = pickCopy(list, k, series: series);
    if (out.every((x) => x.$2.url != s.url)) out.add((k, s));
  }
  // largest to smallest
  out.sort((a, b) => a.$1.index - b.$1.index);
  return out;
}

/// The download button pressed: at once in the size of Settings, else the sheet.
Future<void> startDownload(BuildContext context, Preview title, String videoId, {Episode? ep}) async {
  if (DlPrefs.i.kind == DlKind.ask) {
    await showModalBottomSheet<void>(
      context: context,
      backgroundColor: const Color(0xFF17171A),
      isScrollControlled: true,
      constraints: const BoxConstraints(maxWidth: 560),
      shape: const RoundedRectangleBorder(borderRadius: BorderRadius.vertical(top: Radius.circular(26))),
      builder: (_) => DownloadSheet(title, videoId, ep: ep),
    );
    return;
  }
  final bad = await Downloads.i.get(title: title, videoId: videoId, ep: ep);
  if (!context.mounted) return;
  if (bad != null) {
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(bad)));
  } else {
    toast(context, 'On its way', icon: Icons.download_rounded);
  }
}

/// A whole season: its size asked once, then one episode after another.
Future<void> startSeason(BuildContext context, Preview title, List<Episode> eps, int season) async {
  final want = eps.where((e) => Downloads.i.of(title.id, e.id) == null).toList();
  final name = season == 0 ? 'Specials' : 'Season $season';
  if (want.isEmpty) return toast(context, '$name is in Downloads already');
  var kind = DlPrefs.i.kind;
  if (kind == DlKind.ask) {
    final got = await showModalBottomSheet<DlKind>(
      context: context,
      backgroundColor: const Color(0xFF17171A),
      constraints: const BoxConstraints(maxWidth: 560),
      shape: const RoundedRectangleBorder(borderRadius: BorderRadius.vertical(top: Radius.circular(26))),
      builder: (c) => SafeArea(
        child: Padding(
          padding: const EdgeInsets.fromLTRB(18, 12, 18, 14),
          child: Column(mainAxisSize: MainAxisSize.min, children: [
            const _Grip(),
            _SheetHead(title, '$name · ${want.length} episode${want.length == 1 ? '' : 's'}'),
            const SizedBox(height: 14),
            for (final k in const [DlKind.best, DlKind.good, DlKind.small])
              _ChoiceRow(k, dlKinds[k]!.$2, '', () => Navigator.pop(c, k)),
          ]),
        ),
      ),
    );
    if (got == null || !context.mounted) return;
    kind = got;
  }
  toast(context, '$name is on its way', icon: Icons.download_rounded);
  final n = await Downloads.i.season(title, want, kind);
  if (context.mounted && n < want.length) {
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text('${want.length - n} of ${want.length} episodes had no copy ready, or no room.')));
  }
}

class _Grip extends StatelessWidget {
  const _Grip();
  @override
  Widget build(BuildContext context) =>
      Container(width: 38, height: 5, margin: const EdgeInsets.only(bottom: 16), decoration: BoxDecoration(color: Colors.white24, borderRadius: BorderRadius.circular(3)));
}

class _SheetHead extends StatelessWidget {
  final Preview title;
  final String sub;
  const _SheetHead(this.title, this.sub);
  @override
  Widget build(BuildContext context) => Row(children: [
        Pic(title.poster, width: 52, height: 76, radius: 9),
        const SizedBox(width: 14),
        Expanded(
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text('Download', style: TextStyle(color: Ink2.accent, fontWeight: FontWeight.w700, fontSize: 13)),
            const SizedBox(height: 2),
            Text(title.name, maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 19, fontWeight: FontWeight.w700, height: 1.15)),
            if (sub.isNotEmpty) Padding(padding: const EdgeInsets.only(top: 3), child: Text(sub, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Ink2.soft, fontSize: 13.5))),
          ]),
        ),
      ]);
}

class _ChoiceRow extends StatelessWidget {
  final DlKind kind;
  final String sub, size;
  final VoidCallback tap;
  const _ChoiceRow(this.kind, this.sub, this.size, this.tap);
  @override
  Widget build(BuildContext context) {
    final main = kind == DlKind.good;
    return Padding(
      padding: const EdgeInsets.only(bottom: 10),
      child: Material(
        color: main ? Ink2.accent.withValues(alpha: 0.16) : const Color(0x12FFFFFF),
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(18), side: main ? BorderSide(color: Ink2.accent, width: 1.5) : BorderSide.none),
        clipBehavior: Clip.antiAlias,
        child: InkWell(
          onTap: tap,
          child: Padding(
            padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 14),
            child: Row(children: [
              Icon(kind == DlKind.best ? Icons.hd_rounded : main ? Icons.thumb_up_alt_rounded : Icons.luggage_rounded, color: main ? Ink2.accent : Colors.white70, size: 25),
              const SizedBox(width: 14),
              Expanded(
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Text(dlKinds[kind]!.$1, style: const TextStyle(fontSize: 16.5, fontWeight: FontWeight.w700)),
                  const SizedBox(height: 2),
                  Text(sub, style: const TextStyle(color: Ink2.soft, fontSize: 13)),
                ]),
              ),
              if (size.isNotEmpty) Padding(padding: const EdgeInsets.only(left: 10), child: Text(size, style: const TextStyle(fontSize: 15.5, fontWeight: FontWeight.w700))),
            ]),
          ),
        ),
      ),
    );
  }
}

class DownloadSheet extends StatefulWidget {
  final Preview title;
  final String videoId;
  final Episode? ep;
  const DownloadSheet(this.title, this.videoId, {super.key, this.ep});
  @override
  State<DownloadSheet> createState() => _DownloadSheetState();
}

class _DownloadSheetState extends State<DownloadSheet> {
  List<Source>? list;
  String? bad;
  bool every = false, always = false, busy = false;
  (int, int)? room;

  @override
  void initState() {
    super.initState();
    _look();
    LumenFolder.room().then((r) {
      if (mounted) setState(() => room = r);
    });
  }

  Future<void> _look() async {
    setState(() {
      bad = null;
      list = null;
    });
    try {
      final (l, b) = await Downloads.i.ready(widget.title, widget.videoId);
      if (mounted) setState(() {
        list = l;
        bad = b;
      });
    } catch (_) {
      if (mounted) setState(() => bad = 'Your add-ons didn\'t answer. Check the internet and try again.');
    }
  }

  Future<void> _take(Source s, [DlKind? kind]) async {
    if (busy) return;
    busy = true;
    if (always && kind != null) await DlPrefs.i.setKind(kind);
    final b = await Downloads.i.begin(title: widget.title, videoId: widget.videoId, ep: widget.ep, s: s);
    if (!mounted) return;
    if (b != null) {
      setState(() {
        busy = false;
        bad = b;
      });
      return;
    }
    toast(context, 'On its way', icon: Icons.download_rounded);
    Navigator.of(context).pop();
  }

  @override
  Widget build(BuildContext context) {
    final e = widget.ep, l = list;
    final sub = e == null ? widget.title.year : 'S${e.season} E${e.episode}${e.title.isEmpty ? '' : ' · ${e.title}'}';
    return SafeArea(
      child: ConstrainedBox(
        constraints: BoxConstraints(maxHeight: MediaQuery.sizeOf(context).height * 0.8),
        child: AnimatedSize(
          duration: const Duration(milliseconds: 260),
          curve: Curves.easeOutCubic,
          alignment: Alignment.topCenter,
          child: SingleChildScrollView(
            padding: const EdgeInsets.fromLTRB(18, 12, 18, 10),
            child: Column(mainAxisSize: MainAxisSize.min, children: [
              const _Grip(),
              _SheetHead(widget.title, sub),
              const SizedBox(height: 16),
              if (bad != null) ...[
                Padding(padding: const EdgeInsets.symmetric(vertical: 10, horizontal: 6), child: Text(bad!, textAlign: TextAlign.center, style: const TextStyle(fontSize: 15.5, height: 1.35))),
                const SizedBox(height: 8),
                PillButton(l == null || l.isEmpty ? Icons.refresh_rounded : Icons.arrow_back_rounded, l == null || l.isEmpty ? 'Try again' : 'Back to the sizes',
                    () => l == null || l.isEmpty ? _look() : setState(() => bad = null)),
                const SizedBox(height: 10),
              ] else if (l == null) ...[
                for (var k = 0; k < 3; k++)
                  Container(height: 68, margin: const EdgeInsets.only(bottom: 10), decoration: BoxDecoration(color: const Color(0x0EFFFFFF), borderRadius: BorderRadius.circular(18))),
                const Row(mainAxisAlignment: MainAxisAlignment.center, children: [
                  SizedBox(width: 16, height: 16, child: CircularProgressIndicator(strokeWidth: 2)),
                  SizedBox(width: 10),
                  Text('Looking for the best copies…', style: TextStyle(color: Ink2.soft)),
                ]),
                const SizedBox(height: 16),
              ] else if (every) ...[
                for (final x in _ordered(l)) _copy(x),
              ] else ...[
                for (final (k, s) in dlChoices(l, series: e != null))
                  _ChoiceRow(k, [if (s.qualityLabel.isNotEmpty) s.qualityLabel, _says(k)].join(' · '), s.gb > 0 ? gb((s.gb * 1073741824).round()) : '', () => _take(s, k)),
                SwitchListTile(
                  contentPadding: const EdgeInsets.symmetric(horizontal: 8),
                  dense: true,
                  title: const Text('Do the same next time', style: TextStyle(fontSize: 15, fontWeight: FontWeight.w600)),
                  value: always,
                  activeTrackColor: Ink2.accent,
                  onChanged: (v) => setState(() => always = v),
                ),
                Row(children: [
                  Expanded(
                    child: Padding(
                      padding: const EdgeInsets.only(left: 8),
                      child: Text(room == null ? '' : '${gb(room!.$1)} free on your $thisDevice', style: const TextStyle(color: Ink2.faint, fontSize: 13)),
                    ),
                  ),
                  if (l.length > 1) TextButton(onPressed: () => setState(() => every = true), child: Text('See every copy (${l.length})')),
                ]),
              ],
            ]),
          ),
        ),
      ),
    );
  }

  static String _says(DlKind k) => switch (k) {
        DlKind.best => 'the sharpest there is',
        DlKind.good => 'sharp and quick',
        _ => 'takes the least room',
      };

  static List<Source> _ordered(List<Source> l) => [...l]..sort((a, b) => b.quality != a.quality ? b.quality - a.quality : b.gb.compareTo(a.gb));

  Widget _copy(Source x) => ListTile(
        contentPadding: const EdgeInsets.symmetric(horizontal: 6),
        leading: Container(
          width: 52,
          padding: const EdgeInsets.symmetric(vertical: 4),
          alignment: Alignment.center,
          decoration: BoxDecoration(color: x.quality >= 2160 ? Ink2.accent : const Color(0x26FFFFFF), borderRadius: BorderRadius.circular(8)),
          child: Text(x.qualityLabel.isEmpty ? '?' : x.qualityLabel, style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 13)),
        ),
        title: Text(x.size.isEmpty ? 'Size not said' : x.size, style: const TextStyle(fontWeight: FontWeight.w600)),
        subtitle: Text(x.filename.isNotEmpty ? x.filename : x.title.split('\n').first, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Colors.white54, fontSize: 12)),
        trailing: Text(x.addon, style: const TextStyle(color: Colors.white38, fontSize: 11)),
        onTap: () => _take(x),
      );
}

/// A title's download button: an arrow, then a ring that fills with how much has come, then a tick. Tapped while it comes:
/// pause it, stop it or see them all; tapped when it's here, it plays.
class DownloadButton extends StatelessWidget {
  final Preview title;
  final String videoId;
  final Episode? ep;
  final double size;
  const DownloadButton(this.title, this.videoId, {super.key, this.ep, this.size = 44});

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: Downloads.i,
        builder: (context, _) {
          final d = Downloads.i.of(title.id, videoId);
          final looking = Downloads.i.finding.contains(videoId);
          if (d == null && !looking) {
            return RoundIcon(Icons.download_rounded, () => startDownload(context, title, videoId, ep: ep), tip: 'Download', size: size);
          }
          if (d != null && d.done) {
            return GestureDetector(
              onLongPress: () => _itemMenu(context, d),
              child: RoundIcon(Icons.download_done_rounded, () => Downloads.i.play(context, d), size: size),
            );
          }
          final waiting = d == null || d.status == TaskStatus.enqueued, paused = d?.status == TaskStatus.paused;
          final pct = ((d?.progress ?? 0).clamp(0, 1) * 100).floor();
          return Semantics(
            button: true,
            label: waiting ? 'Waiting to download' : '$pct% downloaded',
            child: GestureDetector(
              behavior: HitTestBehavior.opaque,
              onTap: d == null ? null : () => _comingMenu(context, d),
              child: SizedBox(
                width: size,
                height: size,
                child: Stack(alignment: Alignment.center, children: [
                  SizedBox.expand(
                    child: Padding(
                      padding: const EdgeInsets.all(2),
                      child: CircularProgressIndicator(
                        value: looking || waiting ? (looking ? null : 0) : (d.progress <= 0 ? null : d.progress.clamp(0.02, 1).toDouble()),
                        strokeWidth: 3,
                        strokeCap: StrokeCap.round,
                        color: Ink2.accent,
                        backgroundColor: Colors.white12,
                      ),
                    ),
                  ),
                  if (paused)
                    Icon(Icons.pause_rounded, size: size * 0.42)
                  else if (waiting)
                    Icon(looking ? Icons.search_rounded : Icons.schedule_rounded, size: size * 0.4, color: Colors.white70)
                  else
                    Text('$pct', style: TextStyle(fontSize: size * 0.29, fontWeight: FontWeight.w700, fontFeatures: const [FontFeature.tabularFigures()])),
                ]),
              ),
            ),
          );
        },
      );
}

/// One on its way: what can be done with it.
Future<void> _comingMenu(BuildContext context, Dl d) async {
  final paused = d.status == TaskStatus.paused;
  final pick = await showModalBottomSheet<String>(
    context: context,
    backgroundColor: const Color(0xFF17171A),
    constraints: const BoxConstraints(maxWidth: 560),
    builder: (c) => SafeArea(
      child: Column(mainAxisSize: MainAxisSize.min, children: [
        Padding(padding: const EdgeInsets.fromLTRB(20, 18, 20, 6), child: Text(d.line, maxLines: 2, overflow: TextOverflow.ellipsis, textAlign: TextAlign.center, style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 16))),
        ListTile(leading: Icon(paused ? Icons.play_arrow_rounded : Icons.pause_rounded), title: Text(paused ? 'Go on' : 'Pause'), onTap: () => Navigator.pop(c, 'pause')),
        ListTile(leading: const Icon(Icons.download_rounded), title: const Text('See all downloads'), onTap: () => Navigator.pop(c, 'all')),
        ListTile(leading: const Icon(Icons.close_rounded, color: Colors.redAccent), title: const Text('Stop this download', style: TextStyle(color: Colors.redAccent)), onTap: () => Navigator.pop(c, 'stop')),
      ]),
    ),
  );
  if (pick == 'pause') paused ? Downloads.i.resume(d) : Downloads.i.pause(d);
  if (pick == 'stop') Downloads.i.delete(d);
  if (pick == 'all' && context.mounted) Navigator.of(context).push(MaterialPageRoute(builder: (_) => const DownloadsPage()));
}

/// The size picked for every download, from Settings or the page's menu.
Future<void> chooseDlKind(BuildContext context) async {
  final got = await showModalBottomSheet<DlKind>(
    context: context,
    backgroundColor: const Color(0xFF17171A),
    constraints: const BoxConstraints(maxWidth: 560),
    builder: (c) => SafeArea(
      child: Column(mainAxisSize: MainAxisSize.min, children: [
        const Padding(padding: EdgeInsets.all(16), child: Text('Download size', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w700))),
        for (final e in dlKinds.entries)
          ListTile(
            title: Text(e.value.$1, style: const TextStyle(fontWeight: FontWeight.w600)),
            subtitle: Text(e.value.$2, style: const TextStyle(color: Ink2.soft, fontSize: 13)),
            trailing: DlPrefs.i.kind == e.key ? Icon(Icons.check_rounded, color: Ink2.accent) : null,
            onTap: () => Navigator.pop(c, e.key),
          ),
      ]),
    ),
  );
  if (got != null) await DlPrefs.i.setKind(got);
}
