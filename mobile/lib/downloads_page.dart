part of 'downloads.dart';

/// The Downloads page: how much room there is, what's on its way, and what's ready to watch as pictures. What's seldom
/// wanted (the drive, freeing room, sizes) is under the three dots (the owner, 2026-12-28).
class DownloadsPage extends StatefulWidget {
  const DownloadsPage({super.key});
  @override
  State<DownloadsPage> createState() => _DownloadsPageState();
}

class _DownloadsPageState extends State<DownloadsPage> {
  String filter = 'all';
  (int, int)? room;
  Map<String, int> left = {};
  String _had = '';

  @override
  void initState() {
    super.initState();
    if (Platform.isIOS) DriveCopies.i.load();
  }

  /// The free room and where each was left, read again when what's here changed.
  void _read(List<Dl> all) {
    final now = [for (final d in all.where((d) => d.done)) d.task.taskId].join(',');
    if (_had == '$now ${Downloads.i.plays}') return;
    _had = '$now ${Downloads.i.plays}';
    () async {
      final r = await LumenFolder.room();
      final at = <String, int>{for (final d in all.where((d) => d.done)) d.videoId: await DlPos.at(d.videoId.isEmpty ? d.metaId : d.videoId)};
      if (mounted) setState(() {
        room = r;
        left = at;
      });
    }();
  }

  Future<void> _menu(List<Dl> done) async {
    final pick = await showModalBottomSheet<String>(
      context: context,
      backgroundColor: const Color(0xFF17171A),
      isScrollControlled: true,
      constraints: const BoxConstraints(maxWidth: 560),
      builder: (c) => SafeArea(
        child: SingleChildScrollView(
          child: Column(mainAxisSize: MainAxisSize.min, children: [
            const SizedBox(height: 8),
            ListTile(
                leading: const Icon(Icons.high_quality_rounded),
                title: const Text('Download size'),
                subtitle: Text(dlKinds[DlPrefs.i.kind]!.$1, style: const TextStyle(color: Ink2.soft)),
                onTap: () => Navigator.pop(c, 'size')),
            if (Platform.isIOS)
              StatefulBuilder(
                builder: (_, redo) => SwitchListTile(
                  secondary: const Icon(Icons.light_mode_rounded),
                  title: const Text('Screen on while downloading'),
                  subtitle: Text('Your $thisDevice stops downloads when it locks', style: const TextStyle(color: Ink2.soft)),
                  value: DlPrefs.i.awake,
                  activeTrackColor: Ink2.accent,
                  onChanged: (v) => DlPrefs.i.setAwake(v).then((_) => redo(() {})),
                ),
              ),
            if (Platform.isIOS && done.isNotEmpty)
              ListTile(
                  leading: const Icon(Icons.usb_rounded),
                  title: const Text('Move everything to a drive'),
                  subtitle: const Text('They leave this device, and stay in Lumen under On your drive', style: TextStyle(color: Ink2.soft)),
                  onTap: () => Navigator.pop(c, 'move')),
            if (Platform.isIOS) ListTile(leading: const Icon(Icons.add_rounded), title: const Text('Add a film from a drive'), onTap: () => Navigator.pop(c, 'add')),
            ListTile(
                leading: const Icon(Icons.cleaning_services_rounded),
                title: const Text('Free up space'),
                subtitle: const Text('Leftover files only. Your downloads stay', style: TextStyle(color: Ink2.soft)),
                onTap: () => Navigator.pop(c, 'free')),
          ]),
        ),
      ),
    );
    if (!mounted) return;
    switch (pick) {
      case 'size':
        await chooseDlKind(context);
      case 'move':
        await moveToDrive(context, done, done: done.length == 1 ? '${done.first.line} is' : '${done.length} downloads are');
      case 'add':
        await addFromDrive(context);
      case 'free':
        await freeSpace(context);
    }
  }

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: Listenable.merge([Downloads.i, DriveCopies.i, DlPrefs.i]),
      builder: (context, _) {
        final every = Downloads.i.all;
        _read(every);
        final kinds = {for (final d in every.where((d) => d.done)) d.series};
        final f = kinds.length < 2 ? 'all' : filter;
        final coming = every.where((d) => d.coming).toList()..sort((a, b) => (a.status == TaskStatus.enqueued ? 1 : 0) - (b.status == TaskStatus.enqueued ? 1 : 0));
        final failed = Downloads.i.failed;
        final done = every.where((d) => d.done).toList();
        // the ones ready, by title, the newest first
        final byTitle = <String, List<Dl>>{};
        for (final d in done.reversed) {
          if (f == 'all' || (f == 'series') == d.series) byTitle.putIfAbsent(d.metaId, () => []).add(d);
        }
        final used = done.fold<int>(0, (a, d) => a + d.size);
        final nothing = every.isEmpty && DriveCopies.i.items.isEmpty;
        return Scaffold(
          backgroundColor: Ink2.page,
          body: SafeArea(
            bottom: false,
            child: LayoutBuilder(builder: (context, box) {
              final side = box.maxWidth > 700 ? 28.0 : 18.0;
              final cols = ((box.maxWidth - 2 * side + 14) / (box.maxWidth > 700 ? 250 : 170)).floor().clamp(2, 6);
              final w = (box.maxWidth - 2 * side - 14 * (cols - 1)) / cols;
              return ListView(
                padding: EdgeInsets.fromLTRB(side, 14, side, 130),
                children: [
                  Row(children: [
                    // opened from Settings: a way back beside the title
                    if (Navigator.of(context).canPop())
                      Padding(padding: const EdgeInsets.only(right: 4), child: IconButton(icon: const Icon(Icons.arrow_back_rounded), onPressed: () => Navigator.of(context).pop())),
                    const Expanded(child: Text('Downloads', style: TextStyle(fontSize: 32, fontWeight: FontWeight.w800, letterSpacing: -0.6))),
                    RoundIcon(Icons.more_horiz_rounded, () => _menu(done), tip: 'More'),
                  ]),
                  const SizedBox(height: 12),
                  if (!nothing) _Room(used: used, room: room),
                  if (nothing) const _Nothing(),
                  if (coming.isNotEmpty || failed.isNotEmpty) ...[
                    _Head('On its way', '${coming.length + failed.length}'),
                    for (final d in [...failed, ...coming]) _ComingCard(d),
                    if (Platform.isIOS && coming.isNotEmpty)
                      Padding(
                        padding: const EdgeInsets.fromLTRB(4, 4, 4, 0),
                        child: Text(
                            DlPrefs.i.awake ? 'Keep Lumen open. The screen stays on until they\'re done.' : 'Keep Lumen open: downloads pause when you leave, and go on when you come back.',
                            style: const TextStyle(color: Ink2.faint, fontSize: 13)),
                      ),
                  ],
                  if (byTitle.isNotEmpty) ...[
                    _Head('Ready to watch', ''),
                    if (kinds.length > 1)
                      Padding(
                        padding: const EdgeInsets.only(bottom: 14),
                        child: Wrap(spacing: 8, children: [
                          for (final x in const [['all', 'All'], ['movie', 'Movies'], ['series', 'Series']])
                            ChoiceChip(label: Text(x[1]), showCheckmark: false, selected: f == x[0], onSelected: (_) => setState(() => filter = x[0])),
                        ]),
                      ),
                    Wrap(spacing: 14, runSpacing: 20, children: [
                      for (final e in byTitle.values) SizedBox(key: ValueKey(e.first.metaId), width: w, child: _ReadyCard(e, w, left)),
                    ]),
                  ],
                  if (Platform.isIOS) const DriveSection(),
                ],
              );
            }),
          ),
        );
      },
    );
  }
}

class _Head extends StatelessWidget {
  final String text, count;
  const _Head(this.text, this.count);
  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.only(top: 26, bottom: 12),
        child: Row(children: [
          Text(text, style: const TextStyle(fontSize: 20, fontWeight: FontWeight.w700, letterSpacing: -0.2)),
          if (count.isNotEmpty) Padding(padding: const EdgeInsets.only(left: 8), child: Text(count, style: const TextStyle(fontSize: 20, fontWeight: FontWeight.w600, color: Ink2.faint))),
        ]),
      );
}

/// Lumen's films, the rest of what's taken, and what's free, as one line.
class _Room extends StatelessWidget {
  final int used;
  final (int, int)? room;
  const _Room({required this.used, required this.room});
  @override
  Widget build(BuildContext context) {
    final r = room;
    final mine = used > 0 ? '${gb(used)} of films' : 'No films here yet';
    return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
      if (r != null && r.$2 > 0) ...[
        ClipRRect(
          borderRadius: BorderRadius.circular(4),
          child: SizedBox(
            height: 7,
            child: LayoutBuilder(builder: (_, b) {
              final m = (used / r.$2).clamp(0, 1) * b.maxWidth, other = ((r.$2 - r.$1 - used) / r.$2).clamp(0, 1) * b.maxWidth;
              return Stack(children: [
                Container(color: Colors.white10),
                Positioned(left: 0, top: 0, bottom: 0, width: m + other, child: Container(color: Colors.white24)),
                Positioned(left: 0, top: 0, bottom: 0, width: used > 0 ? (m < 5 ? 5 : m) : 0, child: Container(color: Ink2.accent)),
              ]);
            }),
          ),
        ),
        const SizedBox(height: 8),
      ],
      Row(children: [
        Expanded(child: Text(mine, style: const TextStyle(color: Ink2.soft, fontSize: 13.5))),
        if (r != null) Text('${gb(r.$1)} free', style: const TextStyle(color: Ink2.soft, fontSize: 13.5)),
      ]),
    ]);
  }
}

class _Nothing extends StatelessWidget {
  const _Nothing();
  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.fromLTRB(20, 90, 20, 0),
        child: Column(children: [
          Container(
            width: 92,
            height: 92,
            decoration: BoxDecoration(color: Ink2.accent.withValues(alpha: 0.16), shape: BoxShape.circle),
            child: Icon(Icons.download_rounded, size: 44, color: Ink2.accent),
          ),
          const SizedBox(height: 20),
          const Text('Watch with no internet', textAlign: TextAlign.center, style: TextStyle(fontSize: 21, fontWeight: FontWeight.w700)),
          const SizedBox(height: 8),
          ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 340),
            child: Text('Open a film or an episode and tap the arrow. It\'s kept on this $thisDevice, for the plane or the road.',
                textAlign: TextAlign.center, style: const TextStyle(color: Ink2.soft, fontSize: 15, height: 1.4)),
          ),
        ]),
      );
}

String _timeLeft(Dl d) {
  final sp = Downloads.i.speed[d.task.taskId] ?? -1;
  if (sp <= 0.02 || d.size <= 0 || d.status != TaskStatus.running) return '';
  final m = (d.size * (1 - d.progress) / 1048576 / sp / 60).ceil();
  return m <= 1 ? 'Less than a minute' : m < 60 ? '$m min left' : '${m ~/ 60} h ${m % 60} min left';
}

/// One on its way, or one that stopped: its picture, how far, how long, and one button.
class _ComingCard extends StatelessWidget {
  final Dl d;
  const _ComingCard(this.d);
  @override
  Widget build(BuildContext context) {
    final failed = !d.coming, paused = d.status == TaskStatus.paused, waiting = d.status == TaskStatus.enqueued;
    final time = _timeLeft(d);
    final pct = (d.progress.clamp(0, 1) * 100).floor();
    final says = failed
        ? d.why
        : paused
            ? 'Paused at $pct%'
            : waiting
                ? 'Waiting its turn'
                : [if (d.progress > 0) d.size > 0 ? '$pct% of ${gb(d.size)}' : '$pct%', time.isEmpty ? (d.progress > 0 ? '' : 'Starting…') : time].where((x) => x.isNotEmpty).join(' · ');
    return Padding(
      padding: const EdgeInsets.only(bottom: 10),
      child: Material(
        color: const Color(0x12FFFFFF),
        borderRadius: BorderRadius.circular(18),
        clipBehavior: Clip.antiAlias,
        child: InkWell(
          onTap: failed ? null : () => _comingMenu(context, d),
          child: Column(children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(10, 10, 12, 10),
              child: Row(children: [
                Pic(d.thumb.isNotEmpty ? d.thumb : d.backdrop.isNotEmpty ? d.backdrop : d.poster, width: 96, height: 56, radius: 11),
                const SizedBox(width: 13),
                Expanded(
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    Text(d.name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 15.5)),
                    if (d.series)
                      Text('S${d.season} E${d.episode}${d.epTitle.isEmpty ? '' : ' · ${d.epTitle}'}', maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Ink2.soft, fontSize: 13)),
                    const SizedBox(height: 4),
                    Text(failed ? 'It stopped' : says,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: TextStyle(color: failed ? Colors.orangeAccent : Ink2.soft, fontSize: 13, fontFeatures: const [FontFeature.tabularFigures()])),
                  ]),
                ),
                const SizedBox(width: 8),
                if (failed) ...[
                  RoundIcon(Icons.refresh_rounded, () async {
                    final err = await Downloads.i.retry(d);
                    if (err != null && context.mounted) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(err)));
                  }, tip: 'Try again', size: 42),
                  const SizedBox(width: 6),
                  RoundIcon(Icons.close_rounded, () => Downloads.i.delete(d), tip: 'Take off', size: 42),
                ] else
                  RoundIcon(paused ? Icons.play_arrow_rounded : Icons.pause_rounded, () => paused ? Downloads.i.resume(d) : Downloads.i.pause(d), tip: paused ? 'Go on' : 'Pause', size: 42),
              ]),
            ),
            // why, in the card's whole width
            if (failed) Padding(padding: const EdgeInsets.fromLTRB(14, 0, 14, 12), child: Align(alignment: Alignment.centerLeft, child: Text(says, style: const TextStyle(color: Ink2.soft, fontSize: 13, height: 1.3)))),
            if (!failed)
              TweenAnimationBuilder<double>(
                tween: Tween(end: d.progress.clamp(0, 1).toDouble()),
                duration: const Duration(milliseconds: 900),
                builder: (_, v, __) => LinearProgressIndicator(
                    value: d.status == TaskStatus.running && d.progress <= 0 ? null : v, minHeight: 4, color: paused || waiting ? Colors.white38 : Ink2.accent, backgroundColor: Colors.white10),
              ),
          ]),
        ),
      ),
    );
  }
}

/// A film, or a series with its episodes, ready: its picture, tapped to play or to see the episodes.
class _ReadyCard extends StatelessWidget {
  final List<Dl> eps;
  final double width;
  final Map<String, int> left;
  const _ReadyCard(this.eps, this.width, this.left);
  @override
  Widget build(BuildContext context) {
    final d = eps.first;
    final size = gb(eps.fold<int>(0, (a, b) => a + b.size));
    final sub = [if (d.series) '${eps.length} episode${eps.length == 1 ? '' : 's'}' else if (d.quality.isNotEmpty) d.quality, if (size.isNotEmpty) size].join(' · ');
    final begun = !d.series && (left[d.videoId] ?? 0) > 0;
    void menu() => d.series ? _seriesMenu(context, eps) : _itemMenu(context, d);
    void open() => d.series ? Navigator.of(context).push(MaterialPageRoute(builder: (_) => DownloadedTitlePage(metaId: d.metaId))) : Downloads.i.play(context, d);
    return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
      GestureDetector(
        onTap: open,
        onLongPress: menu,
        child: Stack(children: [
          Pic(d.backdrop.isNotEmpty ? d.backdrop : d.poster, width: width, height: width * 9 / 16, radius: 14, keep: true, label: d.name),
          Positioned(
            right: 8,
            bottom: 8,
            child: Container(
              padding: EdgeInsets.symmetric(horizontal: begun ? 10 : 6, vertical: 5),
              decoration: BoxDecoration(color: Colors.black.withValues(alpha: 0.65), borderRadius: BorderRadius.circular(20)),
              child: Row(mainAxisSize: MainAxisSize.min, children: [
                Icon(d.series ? Icons.video_library_rounded : Icons.play_arrow_rounded, size: 18),
                if (begun) const Padding(padding: EdgeInsets.only(left: 3, right: 2), child: Text('Resume', style: TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700))),
              ]),
            ),
          ),
        ]),
      ),
      const SizedBox(height: 8),
      Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Expanded(
          child: GestureDetector(
            behavior: HitTestBehavior.opaque,
            onTap: open,
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(d.name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700)),
              const SizedBox(height: 1),
              Text(sub, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Ink2.soft, fontSize: 12.5)),
            ]),
          ),
        ),
        // what holding it shows, where it can be seen
        GestureDetector(
          behavior: HitTestBehavior.opaque,
          onTap: menu,
          child: const Padding(padding: EdgeInsets.fromLTRB(10, 2, 2, 12), child: Icon(Icons.more_horiz_rounded, color: Ink2.soft, size: 22)),
        ),
      ]),
    ]);
  }
}
