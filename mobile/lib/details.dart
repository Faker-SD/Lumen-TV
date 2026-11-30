import 'package:flutter/material.dart';
import 'package:url_launcher/url_launcher.dart';

import 'addons.dart';
import 'downloads.dart';
import 'player.dart';
import 'store.dart';
import 'ui.dart';

/// Plays {@code videoId} of {@code title}: its sources asked, the first one opened (the rest to change to).
Future<void> watch(BuildContext context, Preview title, String videoId, {String what = '', Episode? ep, int startMs = 0}) async {
  final dl = Downloads.i.of(title.id, videoId);
  if (dl != null && dl.done) {
    await Downloads.i.play(context, dl);
    return;
  }
  showDialog(context: context, barrierDismissible: false, builder: (_) => const Center(child: CircularProgressIndicator()));
  final list = await sources(Store.i.addons, title.type, videoId);
  if (!context.mounted) return;
  Navigator.of(context).pop();
  if (list.isEmpty) {
    ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('No source plays this. Add a sources add-on in Settings.')));
    return;
  }
  Navigator.of(context).push(MaterialPageRoute(builder: (_) => PlayerPage(title: title, videoId: videoId, what: what, sources: list, startMs: startMs, ep: ep)));
}

/// A film's or a series' page: its picture across, its logo, IMDb, what it's about, Play and the round buttons.
class DetailsPage extends StatefulWidget {
  final Preview p;
  const DetailsPage(this.p, {super.key});
  @override
  State<DetailsPage> createState() => _DetailsPageState();
}

class _DetailsPageState extends State<DetailsPage> {
  Meta? m;
  int season = -1;

  @override
  void initState() {
    super.initState();
    meta(Store.i.addons, widget.p.type, widget.p.id).then((got) {
      if (!mounted) return;
      setState(() {
        m = got;
        final was = Store.i.progress[widget.p.id];
        if (got != null && got.seasons.isNotEmpty) {
          final ep = was == null ? null : firstOr(got.episodes, (Episode e) => e.id == was.videoId);
          season = ep?.season ?? got.seasons.first;
        }
      });
    });
  }

  @override
  Widget build(BuildContext context) {
    final Preview t = m ?? widget.p;
    final series = t.type == 'series';
    final wide = MediaQuery.of(context).size.width > 700;
    return ListenableBuilder(
      listenable: Listenable.merge([Store.i, Downloads.i]),
      builder: (context, _) {
        final was = Store.i.progress[t.id];
        return Scaffold(
          backgroundColor: Ink2.bg,
          extendBodyBehindAppBar: true,
          appBar: AppBar(backgroundColor: Colors.transparent, elevation: 0),
          body: ListView(padding: EdgeInsets.zero, children: [
            Stack(children: [
              AspectRatio(
                aspectRatio: wide ? 16 / 7 : 4 / 3,
                child: Image.network(t.backdrop, fit: BoxFit.cover, errorBuilder: (_, __, ___) => Container(color: Ink2.card)),
              ),
              Positioned.fill(
                child: Container(
                    decoration: const BoxDecoration(
                        gradient: LinearGradient(begin: Alignment.bottomCenter, end: Alignment.topCenter, colors: [Ink2.bg, Color(0x330B0B0D), Color(0x000B0B0D)], stops: [0, 0.6, 1]))),
              ),
              Positioned(
                left: 20,
                right: 20,
                bottom: 10,
                child: t.logo.isNotEmpty
                    ? Align(alignment: Alignment.bottomLeft, child: Image.network(t.logo, height: wide ? 110 : 70, errorBuilder: (_, __, ___) => _name(t)))
                    : _name(t),
              ),
            ]),
            Padding(
              padding: const EdgeInsets.fromLTRB(20, 8, 20, 0),
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Wrap(spacing: 12, crossAxisAlignment: WrapCrossAlignment.center, children: [
                  if (t.year.isNotEmpty) Text(t.year, style: const TextStyle(fontWeight: FontWeight.w700)),
                  if (t.runtime.isNotEmpty) Text(t.runtime, style: const TextStyle(fontWeight: FontWeight.w700)),
                  Rating(t.rating),
                ]),
                if (t.genres.isNotEmpty) Padding(padding: const EdgeInsets.only(top: 6), child: Text(t.genres.join(' • '), style: const TextStyle(color: Ink2.soft))),
                if (t.description.isNotEmpty)
                  Padding(padding: const EdgeInsets.only(top: 10), child: Text(t.description, style: const TextStyle(height: 1.4, color: Color(0xE6FFFFFF)))),
                const SizedBox(height: 18),
                Wrap(spacing: 10, runSpacing: 10, crossAxisAlignment: WrapCrossAlignment.center, children: [
                  PillButton(Icons.play_arrow_rounded, _playLabel(t, was), () => _play(t, was), primary: true),
                  if (!series) RoundIcon(Icons.cloud_queue_rounded, () => _chooseSource(t, t.id), tip: 'Sources'),
                  if (t.trailer != null)
                    RoundIcon(Icons.smart_display_rounded, () => launchUrl(Uri.parse('https://www.youtube.com/watch?v=${t.trailer}'), mode: LaunchMode.externalApplication), tip: 'Trailer'),
                  if (!series) _downloadButton(t, t.id, null),
                  if (was != null) RoundIcon(Icons.check_circle_outline_rounded, () => Store.i.forget(t.id), tip: 'Take off Continue watching'),
                ]),
                if (series && m != null) ..._episodes(m!),
              ]),
            ),
            const SizedBox(height: 40),
          ]),
        );
      },
    );
  }

  Widget _name(Preview t) => Text(t.name, style: const TextStyle(fontSize: 30, fontWeight: FontWeight.w800));

  String _playLabel(Preview t, Progress? was) {
    if (was != null) return was.what.isEmpty ? 'Resume' : 'Resume ${was.what.split(' ·').first}';
    return t.type == 'series' ? 'Play S1 E1' : 'Play';
  }

  void _play(Preview t, Progress? was) {
    if (was != null) {
      final mm = m;
      final ep = mm == null ? null : firstOr(mm.episodes, (Episode e) => e.id == was.videoId);
      watch(context, t, was.videoId, what: was.what, ep: ep, startMs: was.posMs);
      return;
    }
    if (t.type == 'series') {
      final mm = m;
      if (mm == null || mm.episodes.isEmpty) return;
      final first = mm.episodes.firstWhere((e) => e.season > 0, orElse: () => mm.episodes.first);
      watch(context, t, first.id, what: 'S${first.season} E${first.episode}', ep: first);
      return;
    }
    watch(context, t, t.id);
  }

  Future<void> _chooseSource(Preview t, String videoId, {Episode? ep}) async {
    final list = await sources(Store.i.addons, t.type, videoId);
    if (!mounted) return;
    final i = await showModalBottomSheet<int>(
      context: context,
      backgroundColor: const Color(0xF2161A24),
      isScrollControlled: true,
      builder: (c) => DraggableScrollableSheet(
        expand: false,
        builder: (c, sc) => ListView(controller: sc, children: [
          const Padding(padding: EdgeInsets.all(16), child: Text('Sources', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w700))),
          if (list.isEmpty) const Padding(padding: EdgeInsets.all(16), child: Text('No sources.')),
          for (var k = 0; k < list.length; k++)
            ListTile(
              title: Text([list[k].qualityLabel, list[k].size].where((x) => x.isNotEmpty).join(' · ')),
              subtitle: Text('${list[k].addon} · ${list[k].title.replaceAll('\n', ' ')}', maxLines: 2, overflow: TextOverflow.ellipsis),
              onTap: () => Navigator.pop(c, k),
            ),
        ]),
      ),
    );
    if (i == null || !mounted) return;
    final chosen = [list[i], ...list.where((x) => x != list[i])];
    Navigator.of(context).push(MaterialPageRoute(builder: (_) => PlayerPage(title: t, videoId: videoId, sources: chosen, ep: ep, what: ep == null ? '' : 'S${ep.season} E${ep.episode}')));
  }

  Widget _downloadButton(Preview t, String videoId, Episode? ep) {
    final d = Downloads.i.of(t.id, videoId);
    final icon = d == null ? Icons.download_rounded : d.done ? Icons.download_done_rounded : Icons.downloading_rounded;
    return RoundIcon(icon, () async {
      if (d != null) {
        if (d.done) Downloads.i.play(context, d);
        return;
      }
      final err = await Downloads.i.get(title: t, videoId: videoId, ep: ep);
      if (mounted) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(err ?? 'Downloading — see Downloads')));
    }, tip: 'Download');
  }

  List<Widget> _episodes(Meta mm) {
    final ss = mm.seasons;
    if (!ss.contains(season) && ss.isNotEmpty) season = ss.first;
    final list = mm.episodes.where((e) => e.season == season).toList()..sort((a, b) => a.episode - b.episode);
    return [
      const SizedBox(height: 24),
      const Text('Seasons', style: TextStyle(fontSize: 20, fontWeight: FontWeight.w800)),
      const SizedBox(height: 10),
      Wrap(spacing: 8, runSpacing: 8, children: [
        for (final s in ss) ChoiceChip(label: Text(s == 0 ? 'Specials' : 'Season $s'), selected: season == s, onSelected: (_) => setState(() => season = s)),
      ]),
      const SizedBox(height: 12),
      for (final e in list)
        InkWell(
          onTap: () => watch(context, mm, e.id, what: 'S${e.season} E${e.episode} · ${e.title}', ep: e),
          child: Padding(
            padding: const EdgeInsets.symmetric(vertical: 7),
            child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Thumb(e.thumbnail, width: 150, height: 85),
              const SizedBox(width: 12),
              Expanded(
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Text('${e.episode}. ${e.title}', style: const TextStyle(fontWeight: FontWeight.w600)),
                  const SizedBox(height: 3),
                  Text(e.overview, maxLines: 3, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Ink2.soft, fontSize: 12.5)),
                ]),
              ),
              const SizedBox(width: 8),
              _downloadButton(mm, e.id, e),
            ]),
          ),
        ),
    ];
  }
}
