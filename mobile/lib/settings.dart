import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'iptv_vod.dart' show IptvVod;
import 'vod_lang.dart';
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
import 'lights_page.dart';
import 'menu_look.dart';
import 'prefs.dart';
import 'problems.dart';
import 'check_page.dart';
import 'early.dart';
import 'settings_search.dart';
import 'tab_order.dart';
import 'profiles.dart';
import 'ratings.dart';
import 'looks.dart';
import 'play_prefs.dart';
import 'match_stats.dart' show pickWatch;
import 'sports.dart';
import 'subs_settings.dart';
import 'store.dart';
import 'sync.dart';
import 'ui.dart';
import 'update.dart';
import 'look_preview.dart';
import 'welcome.dart';
import 'tab_seen.dart';

Color get _lime => Ink2.accent;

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
  // grouped as the iPhone's own Settings (the owner, 2026-12-13: it felt old): who's watching large on top,
  // then the account, what to watch, and the app, each in its own rounded group
  List<Widget> _menu(AppPrefs p) => [
        ListenableBuilder(
          listenable: Profiles.i,
          builder: (context, _) => Material(
            color: const Color(0xFF1C1C1F),
            borderRadius: BorderRadius.circular(18),
            clipBehavior: Clip.antiAlias,
            child: InkWell(
              onTap: () => showProfiles(context),
              child: Padding(
                padding: const EdgeInsets.all(16),
                child: Row(children: [
                  ProfileFace(Profiles.i.me, size: 60),
                  const SizedBox(width: 16),
                  Expanded(
                    child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      Text(Profiles.i.me['name']!, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 21, fontWeight: FontWeight.w700)),
                      const SizedBox(height: 3),
                      const Text('Profile · tap to change who\'s watching', style: TextStyle(color: Ink2.soft, fontSize: 13)),
                    ]),
                  ),
                  const Icon(Icons.chevron_right_rounded, color: Colors.white38),
                ]),
              ),
            ),
          ),
        ),
        _head('Account'),
        _Card([
          _Nav(
              Icons.cloud_sync_rounded,
              'Lumen account',
              Account.i.signedIn ? '${Account.i.username} · ${Account.i.devices.length + 1} devices' : 'The same everything on the phone and the TV',
              () => _go(const AccountPage())),
        ]),
        _head('Watch'),
        _Card([
          _Nav(Icons.home_rounded, 'Home', 'Rows, their order, Continue watching', () => _area('home')),
          _Nav(Icons.sports_soccer_rounded, 'Sports', 'Leagues, your teams, scores, highlights', () => _area('sports')),
          _Nav(Icons.live_tv_rounded, 'Live TV', 'Your lists, guides, channels', () => _area('live')),
          _Nav(Icons.movie_rounded, 'Movies', 'Add-ons, rows, playback, subtitles, downloads', () => _area('movies')),
          _Nav(Icons.dns_rounded, 'Jellyfin', Jellyfin.i.on ? 'Signed in to ${Jellyfin.i.serverName}' : 'Your own server of films and series',
              () => _go(const JellyfinSettingsPage())),
          _Nav(Icons.lightbulb_rounded, 'Lights', 'Down when a film starts: Alexa, Lutron, Hue and more', () => _go(const LightsPage())),
        ]),
        _head('App'),
        _Card([
          _Nav(Icons.phone_iphone_rounded, 'The app', 'Your TV, the clock, updates', () => _area('app')),
          // the same in all three apps (the owner, 2026-12-25)
          _Nav(Icons.health_and_safety_rounded, 'Check Lumen', 'Find out what\'s failing: internet, a list, an add-on', () => _go(const CheckPage())),
          _Nav(Icons.bug_report_rounded, 'Problem reports', 'Send report: say what went wrong, and it gets fixed', () => _go(const ProblemsPage())),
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
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(updateUnknown ? 'Couldn\'t look for a new version. Check the internet and try again.' : 'This is the newest Lumen Mobile.')));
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
    // a newer sheet (the owner, 2026-12-13: the box was ugly): with a key kept, it says so, never shows it whole, and
    // offers Change or Remove; without one, the box to paste it in
    final t = TextEditingController();
    var editing = now.isEmpty;
    final got = await showModalBottomSheet<String>(
      context: context,
      isScrollControlled: true,
      showDragHandle: true,
      backgroundColor: const Color(0xFF141417),
      shape: const RoundedRectangleBorder(borderRadius: BorderRadius.vertical(top: Radius.circular(28))),
      builder: (c) => StatefulBuilder(
        builder: (c, set) => Padding(
          padding: EdgeInsets.fromLTRB(22, 0, 22, 18 + MediaQuery.viewInsetsOf(c).bottom),
          child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.stretch, children: [
            Row(children: [
              const MenuIcon(Icons.key_rounded, Color(0xFFFFB020), size: 40),
              const SizedBox(width: 12),
              Expanded(child: Text(title, style: const TextStyle(fontSize: 21, fontWeight: FontWeight.w700))),
            ]),
            const SizedBox(height: 12),
            Text(help, style: const TextStyle(color: Ink2.soft, height: 1.35)),
            const SizedBox(height: 16),
            if (!editing) ...[
              Container(
                padding: const EdgeInsets.all(14),
                decoration: BoxDecoration(color: const Color(0x1A30D158), borderRadius: BorderRadius.circular(14), border: Border.all(color: const Color(0x5530D158))),
                child: Row(children: [
                  const Icon(Icons.check_circle_rounded, color: Color(0xFF30D158)),
                  const SizedBox(width: 10),
                  Expanded(
                      child: Text('A key is saved · ends in ${now.length > 4 ? now.substring(now.length - 4) : now}',
                          style: const TextStyle(fontWeight: FontWeight.w600))),
                ]),
              ),
              const SizedBox(height: 14),
              Row(children: [
                Expanded(
                  child: OutlinedButton.icon(
                    style: OutlinedButton.styleFrom(
                        foregroundColor: const Color(0xFFFF7A7E),
                        side: const BorderSide(color: Color(0x55FF7A7E)),
                        padding: const EdgeInsets.symmetric(vertical: 14),
                        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14))),
                    onPressed: () => Navigator.pop(c, ''),
                    icon: const Icon(Icons.delete_outline_rounded),
                    label: const Text('Remove'),
                  ),
                ),
                const SizedBox(width: 10),
                Expanded(
                  child: FilledButton.icon(
                    style: FilledButton.styleFrom(
                        backgroundColor: Ink2.accent, padding: const EdgeInsets.symmetric(vertical: 14), shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14))),
                    onPressed: () => set(() => editing = true),
                    icon: const Icon(Icons.edit_rounded),
                    label: const Text('Change'),
                  ),
                ),
              ]),
            ] else ...[
              TextField(
                controller: t,
                autofocus: true,
                autocorrect: false,
                enableSuggestions: false,
                decoration: InputDecoration(
                  hintText: hint,
                  filled: true,
                  fillColor: const Color(0xFF1E1E23),
                  prefixIcon: const Icon(Icons.vpn_key_outlined),
                  suffixIcon: IconButton(
                    tooltip: 'Paste',
                    icon: const Icon(Icons.content_paste_rounded),
                    onPressed: () async {
                      final d = await Clipboard.getData(Clipboard.kTextPlain);
                      if ((d?.text ?? '').trim().isNotEmpty) t.text = d!.text!.trim();
                    },
                  ),
                  border: OutlineInputBorder(borderRadius: BorderRadius.circular(14), borderSide: BorderSide.none),
                ),
              ),
              const SizedBox(height: 14),
              FilledButton(
                style: FilledButton.styleFrom(
                    backgroundColor: Ink2.accent, padding: const EdgeInsets.symmetric(vertical: 15), shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14))),
                onPressed: () {
                  if (t.text.trim().isNotEmpty) Navigator.pop(c, t.text.trim());
                },
                child: const Text('Save the key', style: TextStyle(fontWeight: FontWeight.w700, fontSize: 16)),
              ),
            ],
          ]),
        ),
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
      'top_series': 'Top 10 series',
      'countries': 'Browse by Country',
      'trending': 'Trending Movies',
    };
    final named = AppPrefs.i.homeNames[k];
    // shown with no title over it: still called by what it is here (the owner, 2026-12-13: "(no name) · col:…")
    if (named != null && named.isNotEmpty) return named;
    if (own[k] != null) return own[k]!;
    if (k.startsWith('col:')) {
      final c = firstOr(Collections.i.all, (c) => 'col:${c['id']}' == k);
      final t = '${c?['title'] ?? ''}'.replaceAll('\u200e', '').trim();
      if (t.isNotEmpty) return t;
      final fs = c == null ? const <Map>[] : Collections.folders(c);
      final first = fs.map((f) => '${f['title'] ?? ''}'.trim()).where((x) => x.isNotEmpty).take(2).join(', ');
      return first.isEmpty ? 'A collection' : 'Collection: $first${fs.length > 2 ? '…' : ''}';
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
            const Text('Cards', style: TextStyle(fontWeight: FontWeight.w600)),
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
            const Padding(padding: EdgeInsets.all(16), child: Text('Add to Home', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w700))),
            if (Collections.i.all.isNotEmpty)
              const Padding(
                  padding: EdgeInsets.fromLTRB(16, 4, 16, 4),
                  child: Text('COLLECTIONS', style: TextStyle(color: Ink2.soft, fontSize: 12, fontWeight: FontWeight.w700))),
            for (final c in Collections.i.all)
              if (!have.contains('col:${c['id']}'))
                ListTile(
                  leading: const Icon(Icons.collections_bookmark_rounded),
                  title: Text(Collections.nameOf(c)),
                  subtitle: Text('${Collections.folders(c).length} folders', style: const TextStyle(color: Ink2.faint)),
                  onTap: () => Navigator.pop(s, 'col:${c['id']}'),
                ),
            const Padding(
                padding: EdgeInsets.fromLTRB(16, 12, 16, 4),
                child: Text('CATALOGS', style: TextStyle(color: Ink2.soft, fontSize: 12, fontWeight: FontWeight.w700))),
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

  /// Where it's looked for (the owner, 2026-12-17: it was only in Collections): a film's page's clean poster,
  /// its logo, where else it streams and its details.
  Future<void> _tmdbKey() => _key(
      title: 'TMDB key',
      help:
          'A film\'s page shows its poster with no words on it, its logo, where else it streams and its details, with your own free key: '
          'themoviedb.org → Settings → API (the API key or the read access token). It goes to your TV with sync.',
      hint: 'Your TMDB key',
      now: AppPrefs.i.tmdbKey,
      works: tmdbWorks,
      save: AppPrefs.i.setTmdbKey);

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
    return SeenBuilder(
      listenable: Listenable.merge([AppPrefs.i, Store.i, Sports.i, Account.i, Live.i, Jellyfin.i]),
      builder: (context, _) {
        final p = AppPrefs.i;
        final hidden = Sports.i.hidden.length;
        return Scaffold(
          backgroundColor: Ink2.page,
          appBar: widget.pushed || widget.section != null
              ? AppBar(
                  backgroundColor: Ink2.bar,
                  title: Text(const {'home': 'Home', 'sports': 'Sports', 'live': 'Live TV', 'movies': 'Movies', 'app': 'The app'}[widget.section] ??
                      'Settings'),
                  actions: [
                    IconButton(tooltip: 'Search Settings', icon: const Icon(Icons.search_rounded), onPressed: () => _go(const SettingsSearchPage())),
                  ])
              : null,
          body: SafeArea(
            child: ListView(padding: const EdgeInsets.fromLTRB(16, 8, 16, 40), children: [
              if (!widget.pushed && widget.section == null)
                Padding(
                  padding: const EdgeInsets.fromLTRB(4, 8, 0, 16),
                  child: Row(children: [
                    const Expanded(child: Text('Settings', style: TextStyle(fontSize: 34, fontWeight: FontWeight.w700, letterSpacing: -0.5))),
                    // any setting by a word near its name (the owner, 2026-12-25)
                    IconButton.filledTonal(tooltip: 'Search Settings', icon: const Icon(Icons.search_rounded), onPressed: () => _go(const SettingsSearchPage())),
                  ]),
                ),
              if (widget.section == null)
                ..._menu(p)
              else if (widget.section == 'home') ...[
                _head('Look'),
                // each look as a small phone, drawn from your own films and today's games (the owner, 2026-12-13)
                LookCards(
                  looks: [('stadium', 'Stadium', homeStadiumPhone()), ('mix', 'Mix', homeMixPhone()), ('cine', 'Cine', homeCinePhone()), ('hub', 'Hub', homeHubPhone()), ('classic', 'Classic', homeClassicPhone())],
                  chosen: p.homeLook,
                  pick: (id) => p.setHomeLook(id),
                ),
                Padding(
                  padding: const EdgeInsets.fromLTRB(8, 2, 8, 0),
                  child: Text(
                      p.homeLook == 'stadium'
                          ? 'Stadium: only games in the spotlight, as large as the movies\' one: what\'s on now first, by your order of competitions. Then the rows in your order.'
                          : p.homeLook == 'mix'
                          ? 'Mix: a game, a movie, a game, a movie, each as large as Movies\' spotlight. Then the rows in your order.'
                          : p.homeLook == 'cine'
                          ? 'Cine: a film large at the top, almost the whole screen, then Continue watching, live games and the rows in your order.'
                          : p.homeLook == 'hub'
                          ? 'Hub: your team\'s game large when it plays, shortcuts, live games and popular movies.'
                          : 'Classic: the large title turning by itself, then the rows below in your order.',
                      style: const TextStyle(color: Ink2.soft, fontSize: 13)),
                ),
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
                        Builder(key: ValueKey(p.homeOrder[k]), builder: (_) {
                          final r = p.homeOrder[k];
                          final added = AppPrefs.isAddedRow(r);
                          final on = added || !p.homeOff.contains(r);
                          final (icon, color) = _homeIcon(r);
                          return Column(children: [
                            if (k > 0) const Divider(height: 1, thickness: 0.5, indent: 100, color: Colors.white12),
                            MenuRow(
                              dim: !on,
                              lead: [
                                ReorderableDragStartListener(index: k, child: const Icon(Icons.drag_indicator_rounded, color: Colors.white38)),
                                MenuIcon(icon, color),
                              ],
                              title: _homeLabel(r),
                              sub: [
                                if (r.startsWith('col:')) 'Collection' else if (r.startsWith('cat:')) 'From Movies',
                                if (AppPrefs.i.homeNames[r] == '') 'no title over it',
                              ].join(' · '),
                              trail: [
                                // the rows from Movies too: collections and catalogs (owner, 2026-12-03)
                                MenuKey(Icons.edit_rounded, 'Rename', () => _renameHome(r)),
                                added
                                    ? MenuKey(Icons.delete_outline_rounded, 'Take it off Home', () => p.removeHomeRow(r), red: true)
                                    : Switch(value: on, activeTrackColor: _lime, onChanged: (v) => p.setHome(r, v)),
                              ],
                            ),
                          ]);
                        }),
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
                  if (isPhone)
                    _Switch('Game page without video', 'The score, the goals and the line-ups first. Watch, or a channel, opens full screen.', Sports.i.plainGame,
                        (v) => p.set('game_plain', v)),
                  if (isPhone && Sports.i.plainGame)
                    _Nav(Icons.play_circle_outline_rounded, 'Watch opens', p.watchAddon ? 'The add-on' : 'The channel', () async {
                      final v = await pickWatch(context, p.watchAddon);
                      if (v != null) await p.set('watch_addon', v);
                    }),
                  _Switch('Open a game\'s add-on at once', 'Tap a game being played and its first add-on opens full screen. Back shows the game\'s page.', p.gameAddonAuto,
                      (v) => p.set('game_addon_auto', v)),
                  _Switch('Back goes straight to Sports', 'After a game opened that way, Back skips the game\'s page.', p.gameBackSports,
                      (v) => p.set('game_back_sports', v)),
                  _Nav(Icons.tune_rounded, 'Sports and leagues', hidden == 0 ? 'All on, in your order' : '$hidden turned off',
                      () => _go(const ChoosePage())),
                  _Nav(
                      Icons.star_rounded,
                      'Your teams',
                      Sports.i.teams.isEmpty ? 'Follow a team from one of its games' : Sports.i.teams.values.map((t) => t[0]).join(', '),
                      () => _go(const TeamsPage())),
                  _Nav(Icons.smart_display_rounded, 'Highlights',
                      p.youtubeKey.isEmpty ? 'Your own YouTube key, for finished games' : 'Key set · ends in ${p.youtubeKey.length > 4 ? p.youtubeKey.substring(p.youtubeKey.length - 4) : p.youtubeKey}', _ytKey),
                  Padding(
                    padding: const EdgeInsets.fromLTRB(18, 14, 18, 14),
                    child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      const Text('How games show', style: TextStyle(fontSize: 17, fontWeight: FontWeight.w600)),
                      const SizedBox(height: 4),
                      const Text('Large cards by competition, or scores in rows, day by day', style: TextStyle(color: Ink2.soft)),
                      const SizedBox(height: 10),
                      // every way in one row, each with its name and its picture (the owner, 2026-12-13: two lists with
                      // different names were confusing); the board's four ways first
                      LookCards(
                        looks: [
                          ('b:featured', 'Featured', sportsPhone('featured')),
                          ('b:board', 'Board', sportsPhone('board')),
                          ('b:hub', 'Live hub', sportsPhone('hub')),
                          ('b:cards', 'Live cards', sportsPhone('livecards')),
                          ('cards', 'Cards', sportsPhone('cards')),
                          ('list', 'Scores list', sportsPhone('list')),
                        ],
                        chosen: Sports.i.style == 'board' ? 'b:${p.boardLook}' : Sports.i.style,
                        pick: (id) {
                          if (id.startsWith('b:')) {
                            p.setBoardLook(id.substring(2));
                            Sports.i.setStyle('board');
                          } else {
                            Sports.i.setStyle(id);
                          }
                        },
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
                // the look on its own page, so it takes one row here (the owner, 2026-12-14)
                _head('Look'),
                _Card([
                  _Nav(Icons.palette_rounded, 'Look',
                      'Countries as ${const {'tiles': 'tiles', 'chips': 'pills', 'circles': 'round flags'}[p.liveCountries] ?? 'tiles'} · channels as ${p.liveGrid ? 'cards' : 'a list'}',
                      () => _go(const LiveLookPage())),
                ]),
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
                  if (Store.i.lists.isNotEmpty)
                    _Switch('Use my lists', 'Off: Live TV is empty and a game shows its add-ons where its channels were, as for someone with add-ons only. Your lists stay saved.',
                        !p.listsOff, (v) async {
                      await p.set('lists_off', !v);
                      Live.i.refilter();
                      if (mounted) setState(() {});
                    }),
                  _Switch('What\'s on now', 'The guide under each channel, asked only for the ones on screen', p.guide, (v) => p.set('guide', v)),
                  _Switch('Adult categories', 'Shown in Live TV and search', p.adult, (v) async {
                    await p.set('adult', v);
                    Live.i.refilter();
                  }),
                ]),
              ] else if (widget.section == 'movies') ...[
                // clearer (the owner, 2026-12-13): the look first, seen as it'll be; then what's in Movies and in what
                // order; then where it comes from
                _head('Look'),
                // small here; full size in Posters and rows (the owner, 2026-12-13)
                const PostersLive(compact: true),
                const SizedBox(height: 10),
                _Card([
                  // the look, as the TV's Settings → Movies (owner, 2026-12-01)
                  _Nav(Icons.palette_rounded, 'Posters and rows', 'Size, corners, names, ratings, Continue watching', () => _go(const LooksPage())),
                ]),
                _head('What shows in Movies'),
                _Card([
                  _Switch('Movies tab', 'Show or hide it in the bar', p.showMovies, (v) => p.set('show_movies', v)),
                  _Nav(Icons.view_agenda_rounded, 'Rows and their order', 'See the page as it\'ll be, drag rows into place, turn some off', () {
                    final c = customizeMovies;
                    if (c == null) {
                      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('Turn the Movies tab on first.')));
                    } else {
                      c();
                    }
                  }),
                  _Switch(
                      'Movies from your IPTV', 'Your list\'s own movies and series as rows in Movies', p.iptvMovies, (v) => p.set('iptv_movies', v)),
                  _Switch('Use add-ons in Movies', 'Off: Movies shows only your IPTV\'s own movies and series, as for someone with no add-ons. Your add-ons stay saved, and Sports still uses them.',
                      !p.moviesAddonsOff, (v) async {
                    // said at once, and again once the films are read: it takes a moment (the owner, 2026-12-23)
                    final say = ScaffoldMessenger.of(context);
                    say.showSnackBar(SnackBar(
                      duration: const Duration(seconds: 30),
                      content: Row(children: [
                        const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2.2)),
                        const SizedBox(width: 14),
                        Expanded(child: Text(v ? 'Turning add-ons on…' : 'Turning add-ons off and reading your IPTV\'s movies…')),
                      ]),
                    ));
                    await p.set('movies_addons_off', !v);
                    if (!v) await IptvVod.i.load();
                    say.hideCurrentSnackBar();
                    say.showSnackBar(SnackBar(
                        content: Text(v
                            ? 'Add-ons are on in Movies.'
                            : 'Add-ons are off. Movies has your IPTV\'s ${IptvVod.i.movies.length + IptvVod.i.series.length} movies and series.')));
                  }),
                  if (p.moviesAddonsOff)
                    _Switch('Lumen\'s catalogs in Movies', 'On: Lumen\'s rows and spotlight, played from your IPTV. Off: your IPTV\'s own movies and series, as your provider has them.',
                        p.moviesLumenRows, (v) => p.set('movies_lumen_rows', v)),
                  _Switch('Subtitles from OpenSubtitles', 'Free subtitles for your IPTV\'s films and any title, when none of your add-ons gives subtitles. No account needed.',
                      p.builtinSubs, (v) => p.set('builtin_subs', v)),
                  // the languages of the IPTV's films kept (the owner, 2026-12-23: here, not on the Movies page)
                  ListenableBuilder(
                    listenable: IptvLangs.i,
                    builder: (context, _) => ListTile(
                      title: const Text('Languages of your IPTV\'s movies'),
                      subtitle: Text(IptvLangs.i.kept.isEmpty ? 'Every language' : IptvLangs.i.kept.map((c) => langNames[c] ?? c).join(', '),
                          style: const TextStyle(color: Ink2.faint)),
                      trailing: const Icon(Icons.chevron_right_rounded),
                      onTap: () => iptvLangsSheet(context),
                    ),
                  ),
                ]),
                _head('Where it comes from'),
                _Card([
                  _Nav(
                      Icons.extension_rounded,
                      'Add-ons',
                      '${Store.i.every.length} add-ons · ${Store.i.addons.length} on · the rows and the sources',
                      () => _go(const AddonsPage())),
                  _Nav(Icons.collections_bookmark_rounded, 'Collections', 'Your folders of films: paste from Nuvio, make your own',
                      () => _go(const CollectionsPage())),
                  _Nav(Icons.star_half_rounded, 'Ratings · MDBList',
                      p.mdblistKey.isEmpty
                          ? 'Your own MDBList key, for TMDB, Rotten Tomatoes, Metacritic…'
                          : 'Key set · ends in ${p.mdblistKey.length > 4 ? p.mdblistKey.substring(p.mdblistKey.length - 4) : p.mdblistKey}',
                      _omdbKey),
                  _Nav(Icons.movie_filter_rounded, 'Pictures and details · TMDB',
                      p.tmdbKey.isEmpty
                          ? 'Your own TMDB key, for clean posters, logos and where else it streams'
                          : 'Key set · ends in ${p.tmdbKey.length > 4 ? p.tmdbKey.substring(p.tmdbKey.length - 4) : p.tmdbKey}',
                      _tmdbKey),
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
                  _Nav(
                      Icons.smart_display_rounded, 'Player', 'Next episode, still watching, stream choice, skip, buttons', () => _go(const PlayerSettingsPage())),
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
                  ListenableBuilder(listenable: DlPrefs.i, builder: (context, _) => _Nav(Icons.high_quality_rounded, 'Download size', dlKinds[DlPrefs.i.kind]!.$1, () => chooseDlKind(context))),
                  _Nav(Icons.bolt_rounded, 'Downloads from', 'Only what\'s ready on ${debridNames[p.debrid]}', () async {
                    final got = await showModalBottomSheet<String>(
                      context: context,
                      backgroundColor: const Color(0xFF141416),
                      builder: (c) => SafeArea(
                        child: Column(mainAxisSize: MainAxisSize.min, children: [
                          const Padding(
                              padding: EdgeInsets.all(16),
                              child: Text('Download only what\'s ready on', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w700))),
                          for (final e in debridNames.entries)
                            ListTile(
                                title: Text(e.key == 'any' ? 'Any debrid service' : e.value),
                                trailing: p.debrid == e.key ? Icon(Icons.check_rounded, color: _lime) : null,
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
                  // the first start's steps once more, each with a preview (the owner, 2026-12-23)
                  _Nav(Icons.auto_awesome_rounded, 'Set it up again', 'The first start once more: your account, your list, what to load, then Language, Home, the look and more, step by step',
                      () => Navigator.of(context).push(MaterialPageRoute(fullscreenDialog: true, builder: (_) => const WelcomePage(again: true)))),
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
                  // before everyone, to find what's wrong with them first (the owner, 2026-12-25)
                  FutureBuilder<bool>(
                    future: Account.i.early(),
                    builder: (context, on) => _Switch('New versions first', 'Some days before everyone; they may still have something wrong', on.data ?? false, (v) async {
                      await setEarly(v);
                      if (mounted) setState(() {});
                    }),
                  ),
                  _Nav(Icons.add_link_rounded, 'Add Lumen to Feather', 'New versions then show in Feather, to install over this one',
                      () => openInFeather()),
                ]),
                const SizedBox(height: 14),
                const SizedBox(height: 24),
                _Card([
                  ListTile(
                    title: const Text('Remove everything from this phone',
                        style: TextStyle(color: Color(0xFFFF6B6B), fontWeight: FontWeight.w600, fontSize: 17)),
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
      padding: const EdgeInsets.fromLTRB(16, 24, 16, 8),
      child: Text(s.toUpperCase(), style: const TextStyle(color: Colors.white54, letterSpacing: 0.8, fontWeight: FontWeight.w600, fontSize: 12.5)),
    );

/// A Home row's icon and colour (the owner, 2026-12-13: a newer look).
(IconData, Color) _homeIcon(String k) => switch (k) {
      'continue' => (Icons.history_rounded, const Color(0xFF0A84FF)),
      'mylist' => (Icons.bookmark_rounded, const Color(0xFFFF9F0A)),
      'games' || 'teams' => (Icons.shield_rounded, const Color(0xFF30D158)),
      'live' || 'sports_today' => (Icons.sports_soccer_rounded, const Color(0xFF30D158)),
      'top_movies' => (Icons.movie_rounded, const Color(0xFF5E5CE6)),
      'top_series' => (Icons.tv_rounded, const Color(0xFF64D2FF)),
      _ when k.startsWith('col:') => (Icons.collections_bookmark_rounded, const Color(0xFFFF9F0A)),
      'countries' => (Icons.public_rounded, const Color(0xFF64D2FF)),
      'trending' => (Icons.local_fire_department_rounded, const Color(0xFFFF453A)),
      _ => (Icons.view_carousel_rounded, const Color(0xFFBF5AF2)),
    };

/// Each area's own colour behind its icon, as the iPhone's Settings; the rest Lumen's orange.
Color _tint(IconData i) {
  final byName = {
    Icons.home_rounded.codePoint: const Color(0xFF0A84FF),
    Icons.sports_soccer_rounded.codePoint: const Color(0xFF30D158),
    Icons.live_tv_rounded.codePoint: const Color(0xFFFF453A),
    Icons.movie_rounded.codePoint: const Color(0xFFBF5AF2),
    Icons.dns_rounded.codePoint: const Color(0xFF64D2FF),
    Icons.lightbulb_rounded.codePoint: const Color(0xFFFF9F0A),
    Icons.phone_iphone_rounded.codePoint: const Color(0xFF8E8E93),
    Icons.cloud_sync_rounded.codePoint: const Color(0xFF0A84FF),
    Icons.download_rounded.codePoint: const Color(0xFF30D158),
    Icons.notifications_rounded.codePoint: const Color(0xFFFF453A),
    Icons.system_update_rounded.codePoint: const Color(0xFF8E8E93),
    Icons.palette_rounded.codePoint: const Color(0xFFFF9F0A),
    Icons.collections_bookmark_rounded.codePoint: const Color(0xFFFF9F0A),
    Icons.groups_rounded.codePoint: const Color(0xFF5E5CE6),
    Icons.qr_code_scanner_rounded.codePoint: const Color(0xFF5E5CE6),
    Icons.bolt_rounded.codePoint: const Color(0xFFFFD60A),
    Icons.star_half_rounded.codePoint: const Color(0xFFFFD60A),
  };
  return byName[i.codePoint] ?? Ink2.accent;
}

class _Card extends StatelessWidget {
  final List<Widget> rows;
  const _Card(this.rows);
  @override
  Widget build(BuildContext context) => Container(
        decoration: BoxDecoration(color: const Color(0xFF1C1C1F), borderRadius: BorderRadius.circular(16)),
        clipBehavior: Clip.antiAlias,
        child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          for (var k = 0; k < rows.length; k++) ...[
            if (k > 0) Divider(height: 1, thickness: 0.5, indent: rows[k] is _Nav ? 62 : 16, color: Colors.white12),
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
        contentPadding: const EdgeInsets.symmetric(horizontal: 16, vertical: 2),
        title: Text(title, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w600)),
        subtitle: Text(sub, style: const TextStyle(color: Ink2.soft, fontSize: 13)),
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
  Widget build(BuildContext context) => InkWell(
        onTap: tap,
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 11),
          child: Row(children: [
            Container(
              width: 32,
              height: 32,
              decoration: BoxDecoration(color: _tint(icon), borderRadius: BorderRadius.circular(8)),
              child: Icon(icon, color: Colors.white, size: 19),
            ),
            const SizedBox(width: 14),
            Expanded(
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Text(title, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w600)),
                if (sub.isNotEmpty) ...[
                  const SizedBox(height: 2),
                  Text(sub, maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Ink2.soft, fontSize: 13)),
                ],
              ]),
            ),
            const SizedBox(width: 8),
            const Icon(Icons.chevron_right_rounded, color: Colors.white38),
          ]),
        ),
      );
}
