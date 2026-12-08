import 'package:flutter/material.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'account_page.dart';
import 'downloads.dart';
import 'pair_page.dart';
import 'lists_page.dart';
import 'addons_page.dart';
import 'addons.dart';
import 'collections.dart';
import 'home.dart' show customizeMovies, catalogLabel;
import 'live_edit.dart';
import 'live_more.dart';
import 'livetv.dart';
import 'notes.dart';
import 'party.dart';
import 'jellyfin.dart';
import 'jellyfin_page.dart';
import 'prefs.dart';
import 'tab_order.dart';
import 'profiles.dart';
import 'ratings.dart';
import 'looks.dart';
import 'play_prefs.dart';
import 'sports.dart';
import 'subs_settings.dart';
import 'store.dart';
import 'sync.dart';
import 'ui.dart';
import 'update.dart';

const _lime = Color(0xFFFF6A3D);

/// Settings, by part of the app: the app in general, Live TV, Sports, Movies and series.
class SettingsPage extends StatefulWidget {
  final bool pushed;

  /// One area's page (home, sports, live, movies, app); none: the list of areas.
  final String? section;
  const SettingsPage({super.key, this.pushed = false, this.section});
  @override
  State<SettingsPage> createState() => _SettingsPageState();
}

class _SettingsPageState extends State<SettingsPage> {
  bool checking = false;

  void _go(Widget page) => Navigator.of(context).push(MaterialPageRoute(builder: (_) => page));
  void _area(String a) => _go(SettingsPage(section: a));

  /// The areas, each opening its own page (owner, 2026-11-30).
  List<Widget> _menu(AppPrefs p) => [
        _Card([
          _Nav(
              Icons.cloud_sync_rounded,
              'Lumen account',
              Account.i.signedIn ? '${Account.i.username} · ${Account.i.devices.length + 1} devices' : 'The same everything on the phone and the TV',
              () => _go(const AccountPage())),
          // who's watching, right under the account, as on the TV and the PC (owner, 2026-12-03)
          ListenableBuilder(
            listenable: Profiles.i,
            builder: (context, _) => ListTile(
              contentPadding: const EdgeInsets.symmetric(horizontal: 16, vertical: 6),
              leading: ProfileFace(Profiles.i.me, size: 44),
              title: const Text('Profile', style: TextStyle(fontWeight: FontWeight.w800, fontSize: 17)),
              subtitle: Text(Profiles.i.me['name']!, style: const TextStyle(color: Ink2.soft)),
              trailing: const Icon(Icons.chevron_right_rounded),
              onTap: () => showProfiles(context),
            ),
          ),
        ]),
        const SizedBox(height: 14),
        _Card([
          _Nav(Icons.home_rounded, 'Home', 'Rows, their order, Continue watching', () => _area('home')),
          _Nav(Icons.sports_soccer_rounded, 'Sports', 'Leagues, your teams, scores, highlights', () => _area('sports')),
          _Nav(Icons.live_tv_rounded, 'Live TV', 'Your lists, guides, channels', () => _area('live')),
          _Nav(Icons.movie_rounded, 'Movies', 'Add-ons, rows, playback, subtitles, downloads', () => _area('movies')),
          _Nav(Icons.dns_rounded, 'Jellyfin', Jellyfin.i.on ? 'Signed in to ${Jellyfin.i.serverName}' : 'Your own server of films and series',
              () => _go(const JellyfinSettingsPage())),
          _Nav(Icons.phone_iphone_rounded, 'The app', 'Your TV, the clock, updates', () => _area('app')),
        ]),
      ];

  int subSize = 1;

  @override
  void initState() {
    super.initState();
    SharedPreferences.getInstance().then((sp) {
      if (mounted) setState(() => subSize = sp.getInt('sub_size') ?? 1);
    });
  }

  Future<void> _check() async {
    setState(() => checking = true);
    final v = await checkForUpdate();
    if (!mounted) return;
    setState(() => checking = false);
    if (v != null) {
      offerUpdate(context, v);
    } else {
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('This is the newest Lumen Mobile.')));
    }
  }

  /// A key typed in, tried at once: "Success" or "Failed", and kept either way so it can be fixed.
  Future<void> _key(
      {required String title,
      required String help,
      required String hint,
      required String now,
      required Future<bool> Function(String) works,
      required Future<void> Function(String) save}) async {
    final t = TextEditingController(text: now);
    final got = await showDialog<String>(
      context: context,
      builder: (c) => AlertDialog(
        title: Text(title),
        content: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text(help, style: const TextStyle(color: Ink2.soft)),
          const SizedBox(height: 12),
          TextField(controller: t, autocorrect: false, enableSuggestions: false, decoration: InputDecoration(hintText: hint)),
        ]),
        actions: [
          TextButton(onPressed: () => Navigator.pop(c, ''), child: const Text('Remove')),
          TextButton(onPressed: () => Navigator.pop(c, t.text), child: const Text('Save')),
        ],
      ),
    );
    if (got == null) return;
    await save(got);
    if (got.trim().isEmpty || !mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('Checking the key…'), duration: Duration(seconds: 2)));
    final ok = await works(got.trim());
    if (!mounted) return;
    ScaffoldMessenger.of(context).hideCurrentSnackBar();
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(
      backgroundColor: ok ? const Color(0xFF2E9B4E) : const Color(0xFFD33A33),
      content:
          Text(ok ? 'Success: $title works.' : 'Failed: $title wasn\'t taken. Check it and save again.', style: const TextStyle(color: Colors.white)),
    ));
  }

  /// A Home row's name: its own, a collection's, or a catalog's as Movies calls it.
  String _homeLabel(String k) {
    const own = {
      'continue': 'Continue watching',
      'mylist': 'My list',
      'games': 'Your teams and live games',
      'teams': 'Your teams',
      'live': 'Live now',
      'sports_today': 'Sports today',
      'top_movies': 'Top 10 movies',
      'top_series': 'Top 10 series'
    };
    final named = AppPrefs.i.homeNames[k];
    if (named != null) return named.isEmpty ? '(no name) · ${own[k] ?? k}' : named;
    if (own[k] != null) return own[k]!;
    if (k.startsWith('col:')) {
      final c = firstOr(Collections.i.all, (c) => 'col:${c['id']}' == k);
      final t = '${c?['title'] ?? ''}'.replaceAll('\u200e', '').trim();
      return 'Collection · ${t.isEmpty ? '(no name)' : t}';
    }
    final parts = k.substring(4).split('|');
    final a = firstOr(Store.i.addons, (x) => x.url == parts.first);
    final c = a == null || parts.length < 3 ? null : firstOr(a.catalogs, (x) => x.type == parts[1] && x.id == parts.sublist(2).join('|'));
    return c == null ? 'A catalog no longer installed' : '${catalogLabel(c)} · ${a!.name}';
  }

  /// A Home row's own name, typed; empty: no name over it; "Its own name" gives the first back.
  Future<void> _renameHome(String k) async {
    final box = TextEditingController(text: AppPrefs.i.homeNames[k] ?? _homeLabel(k));
    final v = await showDialog<String>(
      context: context,
      builder: (c) => AlertDialog(
        title: const Text('Row name'),
        content: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
          TextField(controller: box, autofocus: true),
          const SizedBox(height: 8),
          const Text('Leave it empty for no name over the row.', style: TextStyle(color: Ink2.faint, fontSize: 13)),
          // its cards: posters, or wide pictures (the owner, 2026-12-03)
          if (k.startsWith('cat:')) ...[
            const SizedBox(height: 16),
            const Text('Cards', style: TextStyle(fontWeight: FontWeight.w700)),
            const SizedBox(height: 6),
            ListenableBuilder(
              listenable: AppPrefs.i,
              builder: (c2, _) {
                final now = AppPrefs.i.rowShapes[k];
                return Wrap(spacing: 8, children: [
                  for (final (v, label) in const [(null, 'As the add-on says'), ('poster', 'Poster'), ('wide', 'Wide')])
                    ChoiceChip(label: Text(label), selected: now == v, onSelected: (_) => AppPrefs.i.setRowShape(k, v)),
                ]);
              },
            ),
          ],
        ]),
        actions: [
          TextButton(onPressed: () => Navigator.pop(c, '\u0000'), child: const Text('Its own name')),
          TextButton(onPressed: () => Navigator.pop(c, box.text.trim()), child: const Text('Save')),
        ],
      ),
    );
    if (v == null) return;
    await AppPrefs.i.setHomeName(k, v == '\u0000' ? null : v);
  }

  /// A collection or a catalog from Movies, put on Home too (at the end; drag it into place).
  Future<void> _addHomeRow() async {
    final have = AppPrefs.i.homeOrder.toSet();
    final k = await showModalBottomSheet<String>(
      context: context,
      isScrollControlled: true,
      backgroundColor: const Color(0xFF141416),
      builder: (s) => SafeArea(
        child: SizedBox(
          height: MediaQuery.sizeOf(s).height * 0.75,
          child: ListView(children: [
            const Padding(padding: EdgeInsets.all(16), child: Text('Add to Home', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w800))),
            if (Collections.i.all.isNotEmpty)
              const Padding(
                  padding: EdgeInsets.fromLTRB(16, 4, 16, 4),
                  child: Text('COLLECTIONS', style: TextStyle(color: Ink2.soft, fontSize: 12, fontWeight: FontWeight.w800))),
            for (final c in Collections.i.all)
              if (!have.contains('col:${c['id']}'))
                ListTile(
                  leading: const Icon(Icons.collections_bookmark_rounded),
                  title: Text('${c['title'] ?? ''}'.replaceAll('\u200e', '').trim().isEmpty ? '(no name)' : '${c['title']}'),
                  subtitle: Text('${Collections.folders(c).length} folders', style: const TextStyle(color: Ink2.faint)),
                  onTap: () => Navigator.pop(s, 'col:${c['id']}'),
                ),
            const Padding(
                padding: EdgeInsets.fromLTRB(16, 12, 16, 4),
                child: Text('CATALOGS', style: TextStyle(color: Ink2.soft, fontSize: 12, fontWeight: FontWeight.w800))),
            for (final a in Store.i.addons)
              for (final c in a.catalogs)
                if (!have.contains('cat:${a.url}|${c.type}|${c.id}'))
                  ListTile(
                    leading: const Icon(Icons.view_carousel_rounded),
                    title: Text(catalogLabel(c)),
                    subtitle: Text(a.name, style: const TextStyle(color: Ink2.faint)),
                    onTap: () => Navigator.pop(s, 'cat:${a.url}|${c.type}|${c.id}'),
                  ),
          ]),
        ),
      ),
    );
    if (k == null) return;
    await AppPrefs.i.addHomeRow(k);
    if (mounted) toast(context, 'Added to Home');
  }

  Future<void> _ytKey() => _key(
      title: 'YouTube key',
      help:
          'A finished game shows its highlights from YouTube with your own key: Google Cloud → YouTube Data API v3 → Credentials → API key. It stays on this phone.',
      hint: 'AIza…',
      now: AppPrefs.i.youtubeKey,
      works: youtubeWorks,
      save: AppPrefs.i.setYoutubeKey);

  Future<void> _omdbKey() => _key(
      title: 'MDBList key',
      help:
          'A film\'s page shows TMDB, Rotten Tomatoes, Metacritic, Popcorn and Letterboxd, and its age rating, with your own free key: mdblist.com → Preferences → API key. It stays on this phone.',
      hint: 'Your MDBList key',
      now: AppPrefs.i.mdblistKey,
      works: mdblistWorks,
      save: AppPrefs.i.setMdblistKey);

  Future<void> _wipe() async {
    final yes = await showDialog<bool>(
      context: context,
      builder: (c) => AlertDialog(
        title: const Text('Remove everything from this phone?'),
        content: const Text('Your Live TV lists and logins, add-ons, Continue watching and every setting go, and can\'t be brought back here. '
            'Downloaded films stay until you delete them in Downloads. Lumen on your TV keeps all of its own.'),
        actions: [
          TextButton(onPressed: () => Navigator.pop(c, false), child: const Text('Cancel')),
          TextButton(onPressed: () => Navigator.pop(c, true), child: const Text('Remove', style: TextStyle(color: Color(0xFFFF6B6B)))),
        ],
      ),
    );
    if (yes != true) return;
    await (await SharedPreferences.getInstance()).clear();
    await const FlutterSecureStorage().delete(key: 'lists');
    Store.i.progress.clear();
    Store.i.lists = [];
    await Store.i.load();
    await AppPrefs.i.load();
    await Live.i.load(again: true);
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('Everything is gone from this phone.')));
  }

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: Listenable.merge([AppPrefs.i, Store.i, Sports.i, Account.i, Live.i, Jellyfin.i]),
      builder: (context, _) {
        final p = AppPrefs.i;
        final hidden = Sports.i.hidden.length;
        return Scaffold(
          backgroundColor: Ink2.bg,
          appBar: widget.pushed || widget.section != null
              ? AppBar(
                  backgroundColor: Ink2.bg,
                  title: Text(const {'home': 'Home', 'sports': 'Sports', 'live': 'Live TV', 'movies': 'Movies', 'app': 'The app'}[widget.section] ??
                      'Settings'))
              : null,
          body: SafeArea(
            child: ListView(padding: const EdgeInsets.fromLTRB(16, 8, 16, 40), children: [
              if (!widget.pushed && widget.section == null)
                const Padding(
                    padding: EdgeInsets.fromLTRB(4, 8, 4, 8), child: Text('Settings', style: TextStyle(fontSize: 30, fontWeight: FontWeight.w800))),
              if (widget.section == null)
                ..._menu(p)
              else if (widget.section == 'home') ...[
                _head('Look'),
                _Card([
                  for (final l in const [
                    ('hub', 'Hub', 'Your team\'s game large when it plays, shortcuts, live games and popular movies'),
                    ('classic', 'Classic', 'The large title turning by itself, then the rows below in your order'),
                  ])
                    ListTile(
                      contentPadding: const EdgeInsets.symmetric(horizontal: 18, vertical: 4),
                      title: Text(l.$2, style: TextStyle(fontSize: 17, fontWeight: FontWeight.w700, color: p.homeLook == l.$1 ? _lime : Colors.white)),
                      subtitle: Text(l.$3, style: const TextStyle(color: Ink2.soft)),
                      trailing: p.homeLook == l.$1 ? const Icon(Icons.check_rounded, color: _lime) : null,
                      onTap: () => p.setHomeLook(l.$1),
                    ),
                ]),
                _head('Rows'),
                _Card([
                  _Switch(
                      'Featured', 'The large title turning by itself, at the top', !p.homeOff.contains('featured'), (v) => p.setHome('featured', v)),
                  ReorderableListView(
                    shrinkWrap: true,
                    physics: const NeverScrollableScrollPhysics(),
                    buildDefaultDragHandles: false,
                    onReorder: (a, b) {
                      final o = List.of(p.homeOrder);
                      if (b > a) b--;
                      o.insert(b, o.removeAt(a));
                      p.setHomeOrder(o);
                    },
                    children: [
                      for (var k = 0; k < p.homeOrder.length; k++)
                        ListTile(
                          key: ValueKey(p.homeOrder[k]),
                          leading: ReorderableDragStartListener(index: k, child: const Icon(Icons.drag_handle_rounded, color: Ink2.faint)),
                          title: Text(_homeLabel(p.homeOrder[k])),
                          subtitle: Text(AppPrefs.isAddedRow(p.homeOrder[k]) ? 'From Movies · drag ☰ to move it' : 'Drag ☰ to move it',
                              style: const TextStyle(color: Ink2.faint)),
                          trailing: Row(mainAxisSize: MainAxisSize.min, children: [
                            // the rows from Movies too: collections and catalogs (owner, 2026-12-03)
                            IconButton(icon: const Icon(Icons.edit_outlined), tooltip: 'Rename', onPressed: () => _renameHome(p.homeOrder[k])),
                            AppPrefs.isAddedRow(p.homeOrder[k])
                                ? IconButton(
                                    icon: const Icon(Icons.delete_outline_rounded),
                                    tooltip: 'Take it off Home',
                                    onPressed: () => p.removeHomeRow(p.homeOrder[k]))
                                : Switch(
                                    value: !p.homeOff.contains(p.homeOrder[k]), activeColor: _lime, onChanged: (v) => p.setHome(p.homeOrder[k], v)),
                          ]),
                        ),
                    ],
                  ),
                ]),
                const SizedBox(height: 10),
                OutlinedButton.icon(
                  onPressed: _addHomeRow,
                  icon: const Icon(Icons.add_rounded),
                  label: const Text('Add a row from Movies'),
                ),
                _head('Continue watching'),
                _Card([
                  _Switch('Resume at once', 'Straight back into the film. Off: its page opens first, with Resume', p.resumeAtOnce,
                      (v) => p.set('resume_at_once', v)),
                ]),
              ] else if (widget.section == 'sports') ...[
                _head('Sports'),
                _Card([
                  _Switch('Live scores', 'Off hides them everywhere, so nothing spoils a replay', p.liveScores, (v) => p.set('live_scores', v)),
                  _Nav(Icons.tune_rounded, 'Sports and leagues', hidden == 0 ? 'All on, in your order' : '$hidden turned off',
                      () => _go(const ChoosePage())),
                  _Nav(
                      Icons.star_rounded,
                      'Your teams',
                      Sports.i.teams.isEmpty ? 'Follow a team from one of its games' : Sports.i.teams.values.map((t) => t[0]).join(', '),
                      () => _go(const TeamsPage())),
                  _Nav(Icons.smart_display_rounded, 'Highlights',
                      p.youtubeKey.isEmpty ? 'Your own YouTube key, for finished games' : 'Key: ${p.youtubeKey}', _ytKey),
                  Padding(
                    padding: const EdgeInsets.fromLTRB(18, 14, 18, 14),
                    child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      const Text('How games show', style: TextStyle(fontSize: 17, fontWeight: FontWeight.w700)),
                      const SizedBox(height: 4),
                      const Text('Large cards by competition, or scores in rows, day by day', style: TextStyle(color: Ink2.soft)),
                      const SizedBox(height: 10),
                      SegmentedButton<String>(
                        segments: const [
                          ButtonSegment(value: 'cards', label: Text('Cards'), icon: Icon(Icons.view_carousel_rounded)),
                          ButtonSegment(value: 'list', label: Text('Scores list'), icon: Icon(Icons.view_list_rounded)),
                          ButtonSegment(value: 'board', label: Text('Board'), icon: Icon(Icons.dashboard_rounded)),
                        ],
                        selected: {Sports.i.style},
                        onSelectionChanged: (v) => Sports.i.setStyle(v.first),
                      ),
                    ]),
                  ),
                  _Nav(Icons.restart_alt_rounded, 'Removed channels', 'Bring back every channel you removed from games', () async {
                    final n = await Finder.i.clearRemoved();
                    if (context.mounted)
                      ScaffoldMessenger.of(context)
                          .showSnackBar(SnackBar(content: Text(n == 0 ? 'Nothing was removed.' : 'Every removed channel is back.')));
                  }),
                ]),
              ] else if (widget.section == 'live') ...[
                _head('Live TV'),
                _Card([
                  _Nav(
                      Icons.playlist_play_rounded,
                      'Your lists',
                      Live.i.loading
                          ? 'Loading channels…'
                          : '${Store.i.lists.length} list${Store.i.lists.length == 1 ? '' : 's'} · ${Live.i.all.length} channels · add one here',
                      () => _go(const ListsPage())),
                  _Nav(
                      Icons.event_note_rounded,
                      'Guides',
                      '${Guides.i.fromLists.length + Guides.i.added.length} guide${Guides.i.fromLists.length + Guides.i.added.length == 1 ? '' : 's'} · add up to ${Guides.most}',
                      () => _go(const GuidesPage())),
                  _Nav(Icons.tune_rounded, 'Edit channels', 'Turn off countries and the folders inside them', () => _go(const EditChannelsPage())),
                  _Nav(
                      Icons.visibility_off_rounded,
                      'Hidden',
                      '${ChannelPrefs.i.hidden.length} channels, ${ChannelPrefs.i.hiddenGroups.length} folders hidden',
                      () => _go(const HiddenPage())),
                  _Switch('What\'s on now', 'The guide under each channel, asked only for the ones on screen', p.guide, (v) => p.set('guide', v)),
                  _Switch('Adult categories', 'Shown in Live TV and search', p.adult, (v) async {
                    await p.set('adult', v);
                    Live.i.refilter();
                  }),
                ]),
              ] else if (widget.section == 'movies') ...[
                _head('Content & discovery'),
                _Card([
                  _Switch('Movies tab', 'Show or hide it in the bar', p.showMovies, (v) => p.set('show_movies', v)),
                  _Switch(
                      'Movies from your IPTV', 'Your list\'s own movies and series as rows in Movies', p.iptvMovies, (v) => p.set('iptv_movies', v)),
                  _Nav(
                      Icons.extension_rounded,
                      'Add-ons',
                      '${Store.i.every.length} add-ons · ${Store.i.addons.length} on · where the rows and the sources come from',
                      () => _go(const AddonsPage())),
                  _Nav(Icons.collections_bookmark_rounded, 'Collections', 'Paste your Nuvio collections, make your own, copy them out',
                      () => _go(const CollectionsPage())),
                  _Nav(Icons.view_agenda_rounded, 'Movie rows', 'Drag the rows into place, take some off', () {
                    final c = customizeMovies;
                    if (c == null) {
                      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('Turn the Movies tab on first.')));
                    } else {
                      c();
                    }
                  }),
                  // the look, as the TV's Settings → Movies (owner, 2026-12-01)
                  _Nav(Icons.palette_rounded, 'Look', 'Poster size, Continue watching, names, corners', () => _go(const LooksPage())),
                  _Nav(Icons.star_half_rounded, 'Ratings · MDBList',
                      p.mdblistKey.isEmpty ? 'Your own MDBList key, for TMDB, Rotten Tomatoes, Metacritic…' : 'Key: ${p.mdblistKey}', _omdbKey),
                ]),
                // Continue watching's own choices here too, where they're looked for (owner, 2026-12-01)
                _head('Continue watching'),
                _Card([
                  _Switch('Posters', 'Off: wide cards with the episode\'s picture', !Looks.i.cwWide, (v) async {
                    await Looks.i.put('look_cw_wide', !v);
                    if (mounted) setState(() {});
                  }),
                  _Switch('Play at once', 'A tap goes straight back into the film where you left it. Off: its page first, with Resume',
                      p.resumeAtOnce, (v) => p.set('resume_at_once', v)),
                ]),
                _head('Playback'),
                _Card([
                  _Switch('Next episode by itself', 'When an episode ends, the next one starts', p.autoNext, (v) => p.set('auto_next', v)),
                  // asleep: it stops and asks (the owner, 2026-12-07); a tap goes to the next choice
                  ListTile(
                    contentPadding: const EdgeInsets.symmetric(horizontal: 18, vertical: 4),
                    title: const Text('Are you still watching?', style: TextStyle(fontSize: 17, fontWeight: FontWeight.w700)),
                    subtitle: const Text('Episodes on their own, nothing touched: it stops and asks, for when someone falls asleep', style: TextStyle(color: Ink2.soft)),
                    trailing: Text(p.stillAfter == 0 ? 'Off' : 'After ${p.stillAfter}', style: const TextStyle(color: Ink2.accent, fontWeight: FontWeight.w800)),
                    onTap: () => p.setStill((p.stillAfter + 1) % 4),
                  ),
                  _Nav(
                      Icons.smart_display_rounded, 'Player', 'Stream selection, up next, skip, logo, buttons', () => _go(const PlayerSettingsPage())),
                  _Nav(
                      Icons.multitrack_audio_rounded,
                      'Audio',
                      p.audioLang.isEmpty
                          ? 'Languages, night mode'
                          : [p.audioLang, p.audioLang2, p.audioLang3].where((x) => x.isNotEmpty).join(', then '),
                      () => _go(const AudioSettingsPage())),
                  _Nav(
                      Icons.closed_caption_rounded,
                      'Subtitles',
                      p.subLang.isEmpty ? 'Language, forced ones, font, size, colour, outline…' : '${p.subLang} · their look',
                      () => _go(const SubtitlesSettingsPage())),
                ]),
                _head('Downloads'),
                _Card([
                  _Nav(Icons.download_rounded, 'Downloads', 'Films and episodes kept on this phone', () => _go(const DownloadsPage())),
                  _Nav(Icons.bolt_rounded, 'Downloads from', 'Only what\'s ready on ${debridNames[p.debrid]}', () async {
                    final got = await showModalBottomSheet<String>(
                      context: context,
                      backgroundColor: const Color(0xFF141416),
                      builder: (c) => SafeArea(
                        child: Column(mainAxisSize: MainAxisSize.min, children: [
                          const Padding(
                              padding: EdgeInsets.all(16),
                              child: Text('Download only what\'s ready on', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w800))),
                          for (final e in debridNames.entries)
                            ListTile(
                                title: Text(e.key == 'any' ? 'Any debrid service' : e.value),
                                trailing: p.debrid == e.key ? const Icon(Icons.check_rounded, color: _lime) : null,
                                onTap: () => Navigator.pop(c, e.key)),
                        ]),
                      ),
                    );
                    if (got != null) p.setDebrid(got);
                  }),
                ]),
              ] else ...[
                _head('The app'),
                _Card([
                  _Nav(Icons.qr_code_scanner_rounded, 'Sign in your TV', 'Scan the code on the TV: Settings → Lumen account',
                      () => _go(const ScanTvPage())),
                  _Nav(
                      Icons.cloud_sync_rounded,
                      'Lumen account',
                      Account.i.signedIn
                          ? '${Account.i.username} · ${Account.i.devices.length + 1} devices'
                          : 'Sign in to have the same everything on the phone and the TV',
                      () => _go(const AccountPage())),
                  _Nav(Icons.palette_rounded, 'Appearance and layout', 'Pure black, the glass bar, poster corners, a film\'s page, recent searches',
                      () => _go(const LooksPage())),
                  _Nav(
                      Icons.swap_vert_rounded,
                      'Bottom bar',
                      'The buttons\' order: ${[
                        for (final i in p.tabOrder)
                          if (i != 3 || p.showMovies) appTabs[i][1]
                      ].join(', ')}',
                      () => showTabOrder(context)),
                  _Nav(Icons.notifications_rounded, 'Notifications', 'New episodes, your teams\' games', () => _go(const NotesPage())),
                  _Nav(Icons.groups_rounded, 'Watch party', Party.i.on ? 'In party ${Party.i.code}' : 'Join someone\'s party by its code',
                      () => partySheet(context)),
                  _Switch('12-hour clock', '9:00 PM instead of 21:00', p.clock12, (v) => p.set('clock12', v)),
                  _Nav(Icons.system_update_rounded, 'Check for updates', 'Lumen Mobile ${version.replaceFirst('mobile-', '')}',
                      checking ? () {} : _check),
                  _Nav(Icons.add_link_rounded, 'Add Lumen to Feather', 'New versions then show in Feather, to install over this one',
                      () => openInFeather()),
                ]),
                const SizedBox(height: 14),
                // owner, 2026-12-03: one switch per device for whether it looks and is arranged as the others
                _Card([
                  FutureBuilder<SharedPreferences>(
                    future: SharedPreferences.getInstance(),
                    builder: (context, sp) => _Switch(
                      'The same on all my devices',
                      'On: Home, Movies, collections, Sports\' order and how it all looks are the same as on your other devices with this on. Off: this phone keeps its own. Continue watching, My list, add-ons, Live TV, subtitles and profiles are shared either way.',
                      sp.data?.getBool('mirror') ?? true,
                      (v) async {
                        await sp.data?.setBool('mirror', v);
                        setState(() {});
                        if (v) Account.i.sync();
                      },
                    ),
                  ),
                ]),
                const SizedBox(height: 24),
                _Card([
                  ListTile(
                    title: const Text('Remove everything from this phone',
                        style: TextStyle(color: Color(0xFFFF6B6B), fontWeight: FontWeight.w700, fontSize: 17)),
                    onTap: _wipe,
                  ),
                ]),
                const SizedBox(height: 14),
                Text('Lumen Mobile ${version.replaceFirst('mobile-', '')}', style: const TextStyle(color: Ink2.faint)),
              ],
            ]),
          ),
        );
      },
    );
  }
}

Widget _head(String s) => Padding(
      padding: const EdgeInsets.fromLTRB(8, 26, 8, 10),
      child: Text(s.toUpperCase(), style: const TextStyle(color: Colors.white54, letterSpacing: 1.8, fontWeight: FontWeight.w800, fontSize: 13)),
    );

class _Card extends StatelessWidget {
  final List<Widget> rows;
  const _Card(this.rows);
  @override
  Widget build(BuildContext context) => Container(
        decoration: BoxDecoration(color: const Color(0xFF141416), borderRadius: BorderRadius.circular(22)),
        clipBehavior: Clip.antiAlias,
        child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          for (var k = 0; k < rows.length; k++) ...[
            if (k > 0) const Divider(height: 1, color: Colors.white10),
            rows[k],
          ],
        ]),
      );
}

class _Switch extends StatelessWidget {
  final String title, sub;
  final bool on;
  final ValueChanged<bool> change;
  const _Switch(this.title, this.sub, this.on, this.change);
  @override
  Widget build(BuildContext context) => SwitchListTile(
        contentPadding: const EdgeInsets.symmetric(horizontal: 18, vertical: 4),
        title: Text(title, style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w700)),
        subtitle: Text(sub, style: const TextStyle(color: Ink2.soft)),
        value: on,
        activeTrackColor: _lime,
        onChanged: change,
      );
}

class _Nav extends StatelessWidget {
  final IconData icon;
  final String title, sub;
  final VoidCallback tap;
  const _Nav(this.icon, this.title, this.sub, this.tap);
  @override
  Widget build(BuildContext context) => ListTile(
        contentPadding: const EdgeInsets.symmetric(horizontal: 18, vertical: 4),
        leading: Container(
          width: 42,
          height: 42,
          decoration: BoxDecoration(color: const Color(0xFF3A1D10), borderRadius: BorderRadius.circular(12)),
          child: Icon(icon, color: _lime, size: 22),
        ),
        title: Text(title, style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w700)),
        subtitle: Text(sub, style: const TextStyle(color: Ink2.soft)),
        trailing: const Icon(Icons.chevron_right_rounded, color: Colors.white38),
        onTap: tap,
      );
}
