import 'package:flutter/material.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'account_page.dart';
import 'downloads.dart';
import 'pair_page.dart';
import 'lists_page.dart';
import 'live_edit.dart';
import 'live_more.dart';
import 'livetv.dart';
import 'main.dart' show SetupPage;
import 'prefs.dart';
import 'ratings.dart';
import 'sports.dart';
import 'store.dart';
import 'sync.dart';
import 'ui.dart';
import 'update.dart';

const _lime = Color(0xFFE6B450);

/// Settings, by part of the app: the app in general, Live TV, Sports, Movies and series.
class SettingsPage extends StatefulWidget {
  final bool pushed;
  const SettingsPage({super.key, this.pushed = false});
  @override
  State<SettingsPage> createState() => _SettingsPageState();
}

class _SettingsPageState extends State<SettingsPage> {
  bool checking = false;

  void _go(Widget page) => Navigator.of(context).push(MaterialPageRoute(builder: (_) => page));
  void _setup() => _go(Scaffold(backgroundColor: Ink2.bg, appBar: AppBar(backgroundColor: Ink2.bg), body: const SetupPage()));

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
  Future<void> _key({required String title, required String help, required String hint, required String now,
      required Future<bool> Function(String) works, required Future<void> Function(String) save}) async {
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
      content: Text(ok ? 'Success: $title works.' : 'Failed: $title wasn\'t taken. Check it and save again.', style: const TextStyle(color: Colors.white)),
    ));
  }

  Future<void> _ytKey() => _key(
      title: 'YouTube key',
      help: 'A finished game shows its highlights from YouTube with your own key: Google Cloud → YouTube Data API v3 → Credentials → API key. It stays on this phone.',
      hint: 'AIza…',
      now: AppPrefs.i.youtubeKey,
      works: youtubeWorks,
      save: AppPrefs.i.setYoutubeKey);

  Future<void> _omdbKey() => _key(
      title: 'MDBList key',
      help: 'A film\'s page shows TMDB, Rotten Tomatoes, Metacritic, Popcorn and Letterboxd, and its age rating, with your own free key: mdblist.com → Preferences → API key. It stays on this phone.',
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
      listenable: Listenable.merge([AppPrefs.i, Store.i, Sports.i, Account.i, Live.i]),
      builder: (context, _) {
        final p = AppPrefs.i;
        final hidden = Sports.i.hidden.length;
        return Scaffold(
          backgroundColor: Ink2.bg,
          appBar: widget.pushed ? AppBar(backgroundColor: Ink2.bg, title: const Text('Settings')) : null,
          body: SafeArea(
            child: ListView(padding: const EdgeInsets.fromLTRB(16, 8, 16, 40), children: [
              if (!widget.pushed) const Padding(padding: EdgeInsets.fromLTRB(4, 8, 4, 8), child: Text('Settings', style: TextStyle(fontSize: 30, fontWeight: FontWeight.w800))),
              _head('Home'),
              _Card([
                for (final r in const [
                  ['featured', 'Featured', 'The large title turning by itself'],
                  ['continue', 'Continue watching', ''],
                  ['mylist', 'My list', ''],
                  ['games', 'Your teams and live games', ''],
                  ['top_movies', 'Top 10 movies', ''],
                  ['top_series', 'Top 10 series', ''],
                ])
                  _Switch(r[1], r[2].isEmpty ? 'Shown on Home' : r[2], !p.homeOff.contains(r[0]), (v) => p.setHome(r[0], v)),
                _Switch('Resume at once', 'Continue watching goes straight back into the film. Off: its page opens first, with Resume', p.resumeAtOnce,
                    (v) => p.set('resume_at_once', v)),
              ]),
              _head('Sports'),
              _Card([
                _Switch('Live scores', 'Off hides them everywhere, so nothing spoils a replay', p.liveScores, (v) => p.set('live_scores', v)),
                _Nav(Icons.tune_rounded, 'Sports and leagues', hidden == 0 ? 'All on, in your order' : '$hidden turned off', () => _go(const ChoosePage())),
                _Nav(Icons.star_rounded, 'Your teams', Sports.i.teams.isEmpty ? 'Follow a team from one of its games' : Sports.i.teams.values.map((t) => t[0]).join(', '),
                    () => _go(const TeamsPage())),
                _Nav(Icons.smart_display_rounded, 'Highlights', p.youtubeKey.isEmpty ? 'Your own YouTube key, for finished games' : 'Key: ${p.youtubeKey}', _ytKey),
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
                      ],
                      selected: {Sports.i.style},
                      onSelectionChanged: (v) => Sports.i.setStyle(v.first),
                    ),
                  ]),
                ),
                _Nav(Icons.restart_alt_rounded, 'Removed channels', 'Bring back every channel you removed from games', () async {
                  final n = await Finder.i.clearRemoved();
                  if (context.mounted) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(n == 0 ? 'Nothing was removed.' : 'Every removed channel is back.')));
                }),
              ]),
              _head('Live TV'),
              _Card([
                _Nav(Icons.playlist_play_rounded, 'Your lists', Live.i.loading ? 'Loading channels…' : '${Store.i.lists.length} list${Store.i.lists.length == 1 ? '' : 's'} · ${Live.i.all.length} channels · add one here', () => _go(const ListsPage())),
                _Nav(Icons.event_note_rounded, 'Guides', '${Guides.i.fromLists.length + Guides.i.added.length} guide${Guides.i.fromLists.length + Guides.i.added.length == 1 ? '' : 's'} · add up to ${Guides.most}',
                    () => _go(const GuidesPage())),
                _Nav(Icons.tune_rounded, 'Edit channels', 'Turn off countries and the folders inside them', () => _go(const EditChannelsPage())),
                _Nav(Icons.visibility_off_rounded, 'Hidden', '${ChannelPrefs.i.hidden.length} channels, ${ChannelPrefs.i.hiddenGroups.length} folders hidden', () => _go(const HiddenPage())),
                _Switch('What\'s on now', 'The guide under each channel, asked only for the ones on screen', p.guide, (v) => p.set('guide', v)),
                _Switch('Adult categories', 'Shown in Live TV and search', p.adult, (v) async {
                  await p.set('adult', v);
                  Live.i.refilter();
                }),
              ]),
              _head('Movies'),
              _Card([
                _Switch('Movies tab', 'Show or hide it in the bar', p.showMovies, (v) => p.set('show_movies', v)),
                _Nav(Icons.star_half_rounded, 'Ratings · MDBList', p.mdblistKey.isEmpty ? 'Your own MDBList key, for TMDB, Rotten Tomatoes, Metacritic…' : 'Key: ${p.mdblistKey}', _omdbKey),
                _Nav(Icons.extension_rounded, 'Add-ons and updates', '${Store.i.addons.length} add-ons', () => _setup()),
              ]),
              _head('Downloads'),
              _Card([
                _Nav(Icons.download_rounded, 'Downloads', 'Films and episodes kept on this phone', () => _go(const DownloadsPage())),
                _Nav(Icons.bolt_rounded, 'Downloads from', 'Only what\'s ready on ${debridNames[p.debrid]}', () async {
                  final got = await showModalBottomSheet<String>(
                    context: context,
                    backgroundColor: const Color(0xFF16181F),
                    builder: (c) => SafeArea(
                      child: Column(mainAxisSize: MainAxisSize.min, children: [
                        const Padding(padding: EdgeInsets.all(16), child: Text('Download only what\'s ready on', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w800))),
                        for (final e in debridNames.entries)
                          ListTile(title: Text(e.key == 'any' ? 'Any debrid service' : e.value), trailing: p.debrid == e.key ? const Icon(Icons.check_rounded, color: _lime) : null, onTap: () => Navigator.pop(c, e.key)),
                      ]),
                    ),
                  );
                  if (got != null) p.setDebrid(got);
                }),
              ]),
              _head('The app'),
              _Card([
                _Nav(Icons.qr_code_scanner_rounded, 'Sign in your TV', 'Scan the code on the TV: Settings → Lumen account', () => _go(const ScanTvPage())),
                _Nav(Icons.cloud_sync_rounded, 'Lumen account', Account.i.signedIn ? '${Account.i.username} · ${Account.i.devices.length + 1} devices' : 'Sign in to have the same everything on the phone and the TV',
                    () => _go(const AccountPage())),
                _Switch('12-hour clock', '9:00 PM instead of 21:00', p.clock12, (v) => p.set('clock12', v)),
                _Nav(Icons.system_update_rounded, 'Check for updates', 'Lumen Mobile ${version.replaceFirst('mobile-', '')}', checking ? () {} : _check),
                _Nav(Icons.add_link_rounded, 'Add Lumen to Feather', 'New versions then show in Feather, to install over this one', () => openInFeather()),
              ]),
              const SizedBox(height: 24),
              _Card([
                ListTile(
                  title: const Text('Remove everything from this phone', style: TextStyle(color: Color(0xFFFF6B6B), fontWeight: FontWeight.w700, fontSize: 17)),
                  onTap: _wipe,
                ),
              ]),
              const SizedBox(height: 14),
              Text('Lumen Mobile ${version.replaceFirst('mobile-', '')}', style: const TextStyle(color: Ink2.faint)),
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
        decoration: BoxDecoration(color: const Color(0xFF151821), borderRadius: BorderRadius.circular(22)),
        clipBehavior: Clip.antiAlias,
        child: Column(children: [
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
          decoration: BoxDecoration(color: const Color(0xFF26301A), borderRadius: BorderRadius.circular(12)),
          child: Icon(icon, color: _lime, size: 22),
        ),
        title: Text(title, style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w700)),
        subtitle: Text(sub, style: const TextStyle(color: Ink2.soft)),
        trailing: const Icon(Icons.chevron_right_rounded, color: Colors.white38),
        onTap: tap,
      );
}
