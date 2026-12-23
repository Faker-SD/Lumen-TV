import 'package:flutter/material.dart';

import 'addons.dart';
import 'jellyfin.dart';
import 'player.dart';
import 'store.dart';
import 'ui.dart';
import 'net_image.dart';

// Jellyfin's screens: signing in (Settings → Jellyfin), its rows in Movies, a film's or series' page, a library.

const _orange = Color(0xFFFF6A2C);

/// Plays a film or an episode from Jellyfin in Lumen's player, from where it was left.
void playJf(BuildContext context, JfItem t, {JfItem? series, bool fromStart = false}) {
  final show = series ?? (t.isEpisode ? null : t);
  final metaId = 'jf:${t.isEpisode ? (series?.id ?? t.seriesId) : t.id}';
  final name = t.isEpisode ? (series?.name ?? t.seriesName) : t.name;
  final title = Preview({
    'id': metaId,
    'type': t.isEpisode ? 'series' : 'movie',
    'name': name,
    'poster': Jellyfin.i.poster(show ?? t),
  });
  // where it was left: the server's (any app), else this phone's
  var start = fromStart ? 0 : t.posMs;
  if (!fromStart && start == 0) {
    final p = Store.i.progress[metaId];
    if (p != null && p.videoId == t.id) start = p.posMs;
  }
  Navigator.of(context).push(MaterialPageRoute(
    builder: (_) => PlayerPage(
      title: title,
      videoId: t.id,
      what: t.se,
      startMs: start,
      sources: [Source('Jellyfin', {'name': 'Jellyfin', 'title': t.isEpisode ? '${t.se} · ${t.name}' : t.name, 'url': Jellyfin.i.streamOf(t.id)})],
    ),
  ));
}

/// Continue watching's Jellyfin title: its page.
Future<void> openJfFromProgress(BuildContext context, Progress p) async {
  final t = await Jellyfin.i.item(p.metaId.substring(3));
  if (!context.mounted) return;
  if (t == null) {
    toast(context, Jellyfin.i.on ? 'Your Jellyfin didn\'t answer. Try again in a moment.' : 'Sign in to Jellyfin again in Settings.', icon: Icons.cloud_off_rounded);
    return;
  }
  Navigator.of(context).push(MaterialPageRoute(builder: (_) => JfItemPage(t)));
}

// ---------------------------------------------------------------- Settings → Jellyfin

class JellyfinSettingsPage extends StatefulWidget {
  const JellyfinSettingsPage({super.key});
  @override
  State<JellyfinSettingsPage> createState() => _JellyfinSettingsPageState();
}

class _JellyfinSettingsPageState extends State<JellyfinSettingsPage> {
  final _server = TextEditingController(), _user = TextEditingController(), _pass = TextEditingController();
  bool busy = false, hide = true;
  String? said;

  @override
  void dispose() {
    _server.dispose();
    _user.dispose();
    _pass.dispose();
    super.dispose();
  }

  Future<void> _go() async {
    if (_server.text.trim().isEmpty || _user.text.trim().isEmpty) {
      setState(() => said = 'Write the server\'s address and your username.');
      return;
    }
    setState(() {
      busy = true;
      said = null;
    });
    final r = await Jellyfin.i.signIn(_server.text, _user.text, _pass.text);
    if (!mounted) return;
    _pass.clear();
    setState(() {
      busy = false;
      said = r;
    });
    if (r == null) toast(context, 'Signed in to ${Jellyfin.i.serverName}');
  }

  InputDecoration _box(String label, String hint) => InputDecoration(
        labelText: label,
        hintText: hint,
        filled: true,
        fillColor: Colors.white.withValues(alpha: 0.06),
        border: OutlineInputBorder(borderRadius: BorderRadius.circular(14), borderSide: BorderSide.none),
      );

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: Jellyfin.i,
      builder: (context, _) {
        final j = Jellyfin.i;
        return Scaffold(
          backgroundColor: Ink2.page,
          appBar: AppBar(backgroundColor: Ink2.bar, title: const Text('Jellyfin', style: TextStyle(fontWeight: FontWeight.w800))),
          body: ListView(padding: const EdgeInsets.fromLTRB(18, 8, 18, 40), children: [
            const Text(
              'Jellyfin is a free server you run on your own computer with your own films and series. Sign in to it and they show in Movies, play here, and what you watch is kept on your server too.',
              style: TextStyle(color: Ink2.soft, fontSize: 14, height: 1.35),
            ),
            const SizedBox(height: 18),
            if (j.on) ...[
              Container(
                padding: const EdgeInsets.all(16),
                decoration: BoxDecoration(color: const Color(0xFF141416), borderRadius: BorderRadius.circular(18)),
                child: Row(children: [
                  const CircleAvatar(radius: 22, backgroundColor: Color(0x33FF6A2C), child: Icon(Icons.dns_rounded, color: _orange)),
                  const SizedBox(width: 14),
                  Expanded(
                    child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      Text(j.serverName, style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w800)),
                      Text('Signed in as ${j.user}', style: const TextStyle(color: Ink2.soft)),
                    ]),
                  ),
                  const Icon(Icons.check_circle_rounded, color: Color(0xFF3DDC84)),
                ]),
              ),
              const SizedBox(height: 14),
              FilledButton.icon(
                style: FilledButton.styleFrom(backgroundColor: _orange, minimumSize: const Size.fromHeight(50)),
                onPressed: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const JfLibrariesPage())),
                icon: const Icon(Icons.video_library_rounded),
                label: const Text('Open my Jellyfin', style: TextStyle(fontWeight: FontWeight.w700)),
              ),
              const SizedBox(height: 10),
              OutlinedButton.icon(
                style: OutlinedButton.styleFrom(minimumSize: const Size.fromHeight(48)),
                onPressed: () async {
                  await j.signOut();
                  if (context.mounted) toast(context, 'Signed out of Jellyfin', icon: Icons.logout_rounded);
                },
                icon: const Icon(Icons.logout_rounded),
                label: const Text('Sign out'),
              ),
            ] else ...[
              TextField(
                controller: _server,
                keyboardType: TextInputType.url,
                autocorrect: false,
                decoration: _box('Server address', '192.168.1.20:8096 or https://your-server.com'),
              ),
              const SizedBox(height: 12),
              TextField(controller: _user, autocorrect: false, decoration: _box('Username', '')),
              const SizedBox(height: 12),
              TextField(
                controller: _pass,
                obscureText: hide,
                autocorrect: false,
                onSubmitted: (_) => _go(),
                decoration: _box('Password', 'Empty if your user has none').copyWith(
                  suffixIcon: IconButton(icon: Icon(hide ? Icons.visibility_rounded : Icons.visibility_off_rounded), onPressed: () => setState(() => hide = !hide)),
                ),
              ),
              if (said != null) ...[
                const SizedBox(height: 12),
                Text(said!, style: const TextStyle(color: Colors.orangeAccent)),
              ],
              const SizedBox(height: 16),
              FilledButton(
                style: FilledButton.styleFrom(backgroundColor: _orange, minimumSize: const Size.fromHeight(50)),
                onPressed: busy ? null : _go,
                child: busy
                    ? const SizedBox(width: 22, height: 22, child: CircularProgressIndicator(strokeWidth: 2.5, color: Colors.white))
                    : const Text('Sign in', style: TextStyle(fontWeight: FontWeight.w700, fontSize: 16)),
              ),
              const SizedBox(height: 10),
              const Text('Your password isn\'t kept: only the key your server gives back, in this phone\'s Keychain.',
                  style: TextStyle(color: Colors.white38, fontSize: 12.5)),
            ],
          ]),
        );
      },
    );
  }
}

// ---------------------------------------------------------------- rows in Movies

/// Jellyfin's rows in Movies when signed in: Continue watching from the server, newest films, newest series, and the
/// libraries.
class JellyfinRows extends StatefulWidget {
  const JellyfinRows({super.key});
  @override
  State<JellyfinRows> createState() => _JellyfinRowsState();
}

class _JellyfinRowsState extends State<JellyfinRows> {
  Future<List<JfItem>>? resume, films, shows, libs;
  String _for = '';

  void _ask() {
    final k = '${Jellyfin.i.server}|${Jellyfin.i.userId}';
    if (k == _for) return;
    _for = k;
    resume = Jellyfin.i.resume();
    films = Jellyfin.i.latest('Movie');
    shows = Jellyfin.i.latest('Series');
    libs = Jellyfin.i.views();
  }

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: Jellyfin.i,
      builder: (context, _) {
        if (!Jellyfin.i.on) return const SizedBox.shrink();
        _ask();
        return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          JfRow('Jellyfin · Continue watching', resume!, wide: true),
          JfRow('Jellyfin · New movies', films!),
          JfRow('Jellyfin · New series', shows!),
          FutureBuilder<List<JfItem>>(
            future: libs,
            builder: (context, s) {
              final l = (s.data ?? const <JfItem>[]).where((v) => '${v.j['CollectionType'] ?? ''}' != 'livetv' && '${v.j['CollectionType'] ?? ''}' != 'music').toList();
              if (l.isEmpty) return const SizedBox.shrink();
              return SizedBox(
                height: 44,
                child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 16), children: [
                  for (final v in l)
                    Padding(
                      padding: const EdgeInsets.only(right: 8),
                      child: ActionChip(
                        avatar: const Icon(Icons.video_library_rounded, size: 17),
                        label: Text(v.name),
                        onPressed: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => JfLibraryPage(v))),
                      ),
                    ),
                ]),
              );
            },
          ),
        ]);
      },
    );
  }
}

/// A row of Jellyfin titles: posters, or wide pictures for what's being watched.
class JfRow extends StatelessWidget {
  final String name;
  final Future<List<JfItem>> items;
  final bool wide;
  const JfRow(this.name, this.items, {super.key, this.wide = false});
  @override
  Widget build(BuildContext context) => FutureBuilder<List<JfItem>>(
        future: items,
        builder: (context, s) {
          final l = s.data ?? const <JfItem>[];
          if (l.isEmpty) return const SizedBox.shrink();
          final w = wide ? 200.0 : 112.0, h = wide ? 112.0 : 168.0;
          return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Padding(padding: const EdgeInsets.fromLTRB(20, 20, 20, 10), child: Text(name, style: const TextStyle(fontSize: 19, fontWeight: FontWeight.w800))),
            SizedBox(
              height: h + 40,
              child: ListView.separated(
                scrollDirection: Axis.horizontal,
                padding: const EdgeInsets.symmetric(horizontal: 16),
                itemCount: l.length,
                separatorBuilder: (_, __) => const SizedBox(width: 10),
                itemBuilder: (c, k) => JfCard(l[k], w: w, h: h, wide: wide),
              ),
            ),
          ]);
        },
      );
}

class JfCard extends StatelessWidget {
  final JfItem t;
  final double w, h;
  final bool wide;
  const JfCard(this.t, {super.key, this.w = 112, this.h = 168, this.wide = false});
  @override
  Widget build(BuildContext context) {
    final pic = wide ? (t.isEpisode ? Jellyfin.i.still(t) : Jellyfin.i.backdrop(t)) : Jellyfin.i.poster(t);
    final done = t.runMs > 0 ? (t.posMs / t.runMs).clamp(0.0, 1.0) : 0.0;
    return GestureDetector(
      onTap: () {
        if (wide) {
          playJf(context, t);
        } else {
          Navigator.of(context).push(MaterialPageRoute(builder: (_) => JfItemPage(t)));
        }
      },
      onLongPress: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => JfItemPage(t))),
      child: SizedBox(
        width: w,
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          ClipRRect(
            borderRadius: BorderRadius.circular(10),
            child: Stack(children: [
              Pic(pic, width: w, height: h, radius: 0, label: t.name),
              if (done > 0)
                Positioned(left: 0, right: 0, bottom: 0, child: LinearProgressIndicator(value: done, minHeight: 3, color: _orange, backgroundColor: Colors.black45)),
            ]),
          ),
          const SizedBox(height: 5),
          Text(t.isEpisode ? t.seriesName : t.name, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w700)),
          Text(t.isEpisode ? '${t.se} · ${t.name}' : t.year, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 11.5, color: Ink2.soft)),
        ]),
      ),
    );
  }
}

// ---------------------------------------------------------------- libraries

/// Every library on the server.
class JfLibrariesPage extends StatelessWidget {
  const JfLibrariesPage({super.key});
  @override
  Widget build(BuildContext context) => Scaffold(
        backgroundColor: Ink2.page,
        appBar: AppBar(backgroundColor: Ink2.bar, title: Text(Jellyfin.i.serverName, style: const TextStyle(fontWeight: FontWeight.w800))),
        body: ListView(padding: const EdgeInsets.only(bottom: 40), children: [
          const JellyfinRows(),
        ]),
      );
}

/// One library, everything in it by name.
class JfLibraryPage extends StatefulWidget {
  final JfItem lib;
  const JfLibraryPage(this.lib, {super.key});
  @override
  State<JfLibraryPage> createState() => _JfLibraryPageState();
}

class _JfLibraryPageState extends State<JfLibraryPage> {
  final List<JfItem> all = [];
  bool more = true, busy = false;

  @override
  void initState() {
    super.initState();
    _next();
  }

  Future<void> _next() async {
    if (busy || !more) return;
    busy = true;
    final l = await Jellyfin.i.inside(widget.lib.id, from: all.length);
    if (!mounted) return;
    setState(() {
      all.addAll(l);
      more = l.length >= 60;
      busy = false;
    });
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        backgroundColor: Ink2.page,
        appBar: AppBar(backgroundColor: Ink2.bar, title: Text(widget.lib.name, style: const TextStyle(fontWeight: FontWeight.w800))),
        body: all.isEmpty && busy
            ? const Center(child: CircularProgressIndicator())
            : all.isEmpty
                ? const Center(child: Text('Nothing here yet.', style: TextStyle(color: Ink2.soft)))
                : NotificationListener<ScrollNotification>(
                    onNotification: (n) {
                      if (n.metrics.pixels > n.metrics.maxScrollExtent - 600) _next();
                      return false;
                    },
                    child: GridView.builder(
                      padding: const EdgeInsets.fromLTRB(14, 8, 14, 40),
                      gridDelegate: const SliverGridDelegateWithMaxCrossAxisExtent(maxCrossAxisExtent: 130, childAspectRatio: 0.52, crossAxisSpacing: 10, mainAxisSpacing: 12),
                      itemCount: all.length,
                      itemBuilder: (c, k) => LayoutBuilder(builder: (c, b) => JfCard(all[k], w: b.maxWidth, h: b.maxWidth * 1.5)),
                    ),
                  ),
      );
}

// ---------------------------------------------------------------- a film's or a series' page

class JfItemPage extends StatefulWidget {
  final JfItem t;
  const JfItemPage(this.t, {super.key});
  @override
  State<JfItemPage> createState() => _JfItemPageState();
}

class _JfItemPageState extends State<JfItemPage> {
  JfItem? full;
  List<JfItem> seasons = [], eps = [];
  int at = 0;
  bool loadingEps = false;

  JfItem get t => full ?? widget.t;

  @override
  void initState() {
    super.initState();
    // an episode opens its series' page, on its season
    final id = widget.t.isEpisode ? widget.t.seriesId : widget.t.id;
    Jellyfin.i.item(id).then((x) async {
      if (!mounted || x == null) return;
      setState(() => full = x);
      if (x.isSeries) {
        final s = await Jellyfin.i.seasons(x.id);
        if (!mounted) return;
        final want = widget.t.isEpisode ? s.indexWhere((z) => z.j['IndexNumber'] == widget.t.season) : 0;
        setState(() {
          seasons = s;
          at = want < 0 ? 0 : want;
        });
        _episodes();
      }
    });
  }

  Future<void> _episodes() async {
    if (seasons.isEmpty) return;
    setState(() => loadingEps = true);
    final l = await Jellyfin.i.episodes(t.id, seasons[at].id);
    if (!mounted) return;
    setState(() {
      eps = l;
      loadingEps = false;
    });
  }

  /// The episode to go on with: the one started, else the first not seen.
  JfItem? get _next {
    for (final e in eps) {
      if (e.posMs > 0 && !e.played) return e;
    }
    for (final e in eps) {
      if (!e.played) return e;
    }
    return eps.isEmpty ? null : eps.first;
  }

  @override
  Widget build(BuildContext context) {
    final x = t;
    final next = x.isSeries ? _next : null;
    final started = x.isSeries ? (next != null && next.posMs > 0) : x.posMs > 0;
    final playLabel = x.isSeries ? (next == null ? 'Play' : '${started ? 'Resume' : 'Play'} ${next.se}') : (started ? 'Resume' : 'Play');
    return Scaffold(
      backgroundColor: Ink2.page,
      body: CustomScrollView(slivers: [
        SliverAppBar(
          backgroundColor: Ink2.bar,
          expandedHeight: 260,
          pinned: true,
          flexibleSpace: FlexibleSpaceBar(
            background: Stack(fit: StackFit.expand, children: [
              netImage(Jellyfin.i.backdrop(x), fit: BoxFit.cover, errorBuilder: (_, __, ___) => Container(color: Ink2.card)),
              DecoratedBox(
                decoration: BoxDecoration(gradient: LinearGradient(begin: Alignment.bottomCenter, end: Alignment.topCenter, colors: [Ink2.bg, Ink2.bg.withValues(alpha: 0)], stops: const [0, 0.7])),
              ),
            ]),
          ),
        ),
        SliverToBoxAdapter(
          child: Padding(
            padding: const EdgeInsets.fromLTRB(20, 0, 20, 10),
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(x.name, style: const TextStyle(fontSize: 26, fontWeight: FontWeight.w900)),
              const SizedBox(height: 6),
              Text(
                [x.year, ...x.genres.take(2), if (!x.isSeries) x.minutes, if (x.rating.isNotEmpty) '★ ${x.rating}'].where((s) => s.isNotEmpty).join('  ·  '),
                style: const TextStyle(color: Ink2.soft),
              ),
              const SizedBox(height: 14),
              Row(children: [
                Expanded(
                  child: FilledButton.icon(
                    style: FilledButton.styleFrom(backgroundColor: Colors.white, foregroundColor: Colors.black, minimumSize: const Size.fromHeight(50)),
                    onPressed: x.isSeries && next == null ? null : () => playJf(context, next ?? x, series: x.isSeries ? x : null),
                    icon: const Icon(Icons.play_arrow_rounded),
                    label: Text(playLabel, style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 16)),
                  ),
                ),
                if (started) ...[
                  const SizedBox(width: 10),
                  RoundIcon(Icons.replay_rounded, () => playJf(context, next ?? x, series: x.isSeries ? x : null, fromStart: true), tip: 'From the start', size: 50),
                ],
              ]),
              if (x.overview.isNotEmpty) ...[
                const SizedBox(height: 14),
                Text(x.overview, style: const TextStyle(color: Colors.white70, height: 1.4)),
              ],
              if (seasons.isNotEmpty) ...[
                const SizedBox(height: 18),
                SizedBox(
                  height: 38,
                  child: ListView(scrollDirection: Axis.horizontal, children: [
                    for (var k = 0; k < seasons.length; k++)
                      Padding(
                        padding: const EdgeInsets.only(right: 8),
                        child: ChoiceChip(
                          label: Text(seasons[k].name),
                          selected: k == at,
                          selectedColor: _orange,
                          onSelected: (_) {
                            setState(() => at = k);
                            _episodes();
                          },
                        ),
                      ),
                  ]),
                ),
              ],
            ]),
          ),
        ),
        if (loadingEps) const SliverToBoxAdapter(child: Padding(padding: EdgeInsets.all(30), child: Center(child: CircularProgressIndicator()))),
        if (!loadingEps)
          SliverList.builder(
            itemCount: eps.length,
            itemBuilder: (c, k) {
              final e = eps[k];
              final done = e.runMs > 0 ? (e.posMs / e.runMs).clamp(0.0, 1.0) : 0.0;
              return InkWell(
                onTap: () => playJf(context, e, series: x),
                child: Padding(
                  padding: const EdgeInsets.fromLTRB(20, 8, 20, 8),
                  child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    ClipRRect(
                      borderRadius: BorderRadius.circular(8),
                      child: Stack(children: [
                        Pic(Jellyfin.i.still(e), width: 140, height: 79, radius: 0),
                        if (done > 0) Positioned(left: 0, right: 0, bottom: 0, child: LinearProgressIndicator(value: done, minHeight: 3, color: _orange, backgroundColor: Colors.black45)),
                        if (e.played)
                          const Positioned(top: 4, right: 4, child: Icon(Icons.check_circle_rounded, size: 18, color: Color(0xFF3DDC84))),
                      ]),
                    ),
                    const SizedBox(width: 12),
                    Expanded(
                      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                        Text('${e.episode}. ${e.name}', maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w700)),
                        if (e.minutes.isNotEmpty) Text(e.minutes, style: const TextStyle(color: Ink2.soft, fontSize: 12.5)),
                        if (e.overview.isNotEmpty)
                          Text(e.overview, maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Colors.white54, fontSize: 12.5)),
                      ]),
                    ),
                  ]),
                ),
              );
            },
          ),
        const SliverToBoxAdapter(child: SizedBox(height: 40)),
      ]),
    );
  }
}
