import 'dart:ui' show ImageFilter;

import 'package:flutter/material.dart';
import 'package:media_kit/media_kit.dart';
import 'package:mobile_scanner/mobile_scanner.dart';

import 'downloads.dart';
import 'home.dart';
import 'home_tab.dart';
import 'live_more.dart';
import 'livetv.dart';
import 'sports.dart';
import 'store.dart';
import 'ui.dart';
import 'update.dart';
import 'prefs.dart';
import 'settings.dart';
import 'sync.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  MediaKit.ensureInitialized();
  await Store.i.load();
  await Downloads.i.start();
  await Sports.i.start();
  await AppPrefs.i.load();
  await Account.i.load();
  await ChannelPrefs.i.load();
  await Guides.i.load();
  runApp(const LumenApp());
}

class LumenApp extends StatelessWidget {
  const LumenApp({super.key});
  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'Lumen',
      debugShowCheckedModeBanner: false,
      theme: ThemeData(
        brightness: Brightness.dark,
        scaffoldBackgroundColor: Ink2.bg,
        colorScheme: const ColorScheme.dark(primary: Colors.white, secondary: Ink2.accent, surface: Ink2.bg),
        useMaterial3: true,
      ),
      home: const Shell(),
    );
  }
}

/// Movies, Live TV, Sports, Downloads and Settings: a bar at the bottom on the phone, a rail at the left on the iPad.
class Shell extends StatefulWidget {
  const Shell({super.key});
  @override
  State<Shell> createState() => _ShellState();
}

class _ShellState extends State<Shell> with WidgetsBindingObserver {
  int at = 0;

  // synced as the app opens, comes back, and goes to the background
  @override
  void didChangeAppLifecycleState(AppLifecycleState st) {
    if (st == AppLifecycleState.resumed || st == AppLifecycleState.paused) Account.i.sync();
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    Account.i.sync();
    // a newer Lumen Mobile on GitHub: said once as the app opens
    WidgetsBinding.instance.addPostFrameCallback((_) async {
      final v = await checkForUpdate();
      if (v != null && mounted) offerUpdate(context, v);
    });
  }
  // Home first; Settings on the phone from Home's gear (six tabs fit the bar), on the iPad in the rail too
  static const tabs = [
    [Icons.home_rounded, 'Home'],
    [Icons.sports_soccer_rounded, 'Sports'],
    [Icons.live_tv_rounded, 'Live'],
    [Icons.movie_creation_rounded, 'Movies'],
    [Icons.search_rounded, 'Search'],
    [Icons.download_rounded, 'Downloads'],
    [Icons.settings_outlined, 'Settings'],
  ];

  void _settings() => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const SettingsPage(pushed: true)));

  Widget _page(int i) {
    switch (i) {
      case 0:
        return HomeTab(openSettings: _settings, openSports: () => setState(() => at = 1));
      case 1:
        return const SportsPage();
      case 2:
        return const LivePage();
      case 3:
        return const MoviesPage();
      case 4:
        return const SearchPage();
      case 5:
        return const DownloadsPage();
      default:
        return const SettingsPage();
    }
  }

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: AppPrefs.i,
      builder: (context, _) {
        final wide = MediaQuery.of(context).size.width > 700;
        // the tabs shown: Movies only when it's on (Settings), Settings in the bar on the iPad only
        final ids = [0, 1, 2, if (AppPrefs.i.showMovies) 3, 4, 5, if (wide) 6];
        if (at >= ids.length) at = 0;
        final body = IndexedStack(index: at, children: [for (final i in ids) _page(i)]);
        if (wide) {
          return Scaffold(
            body: Row(children: [
              NavigationRail(
                backgroundColor: Colors.black,
                selectedIndex: at,
                labelType: NavigationRailLabelType.all,
                onDestinationSelected: (i) => setState(() => at = i),
                destinations: [for (final i in ids) NavigationRailDestination(icon: Icon(tabs[i][0] as IconData), label: Text(tabs[i][1] as String))],
              ),
              Expanded(child: body),
            ]),
          );
        }
        // the phone: a floating glass bar (Home, Sports, Live TV, Movies, Downloads) and Search round beside it
        final bar = [for (final i in ids) if (i != 4) i];
        final searchAt = ids.indexOf(4);
        return Scaffold(
          // the pages end above the bar, so nothing is ever under it
          backgroundColor: Colors.black,
          body: body,
          bottomNavigationBar: SafeArea(
            minimum: const EdgeInsets.only(bottom: 6),
            child: Padding(
              padding: const EdgeInsets.fromLTRB(14, 0, 14, 4),
              child: Row(children: [
                Expanded(
                  child: _Glass(
                    radius: 36,
                    child: Padding(
                      padding: const EdgeInsets.all(5),
                      child: Row(children: [
                        for (final i in bar)
                          Expanded(child: _Tab(tabs[i][0] as IconData, tabs[i][1] as String, ids.indexOf(i) == at, () => setState(() => at = ids.indexOf(i)))),
                      ]),
                    ),
                  ),
                ),
                const SizedBox(width: 10),
                GestureDetector(
                  onTap: () => setState(() => at = searchAt),
                  child: _Glass(
                    radius: 34,
                    child: SizedBox(width: 66, height: 66, child: Icon(Icons.search_rounded, size: 32, color: at == searchAt ? _Tab.on : Colors.white)),
                  ),
                ),
              ]),
            ),
          ),
        );
      },
    );
  }
}

/// The add-ons: Cinemeta's catalogs at first; a sources add-on added by its address.
class SetupPage extends StatefulWidget {
  const SetupPage({super.key});
  @override
  State<SetupPage> createState() => _SetupPageState();
}

class _SetupPageState extends State<SetupPage> {
  final field = TextEditingController(), tv = TextEditingController();
  bool busy = false, bringing = false, checking = false;

  Future<void> _bring() async {
    setState(() => bringing = true);
    final err = await Store.i.bringFromTv(tv.text);
    if (!mounted) return;
    setState(() => bringing = false);
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(
        content: Text(err ?? 'Here now: ${Store.i.lists.length} Live TV list${Store.i.lists.length == 1 ? '' : 's'}, ${Store.i.addons.length} add-ons and Continue watching.')));
  }

  /// The TV's QR code ("lumen-tv:192.168.1.20:8686/abc123") read with the camera.
  Future<void> _scan() async {
    final got = await Navigator.of(context).push<String>(MaterialPageRoute(builder: (_) => const _Scanner()));
    if (got == null || !mounted) return;
    tv.text = got.replaceFirst('lumen-tv:', '');
    await _bring();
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

  Future<void> _add() async {
    if (field.text.trim().isEmpty) return;
    setState(() => busy = true);
    final err = await Store.i.addAddon(field.text);
    if (!mounted) return;
    setState(() => busy = false);
    if (err == null) field.clear();
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(err ?? 'Added')));
  }

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: Store.i,
      builder: (context, _) => Scaffold(
        backgroundColor: Ink2.bg,
        body: SafeArea(
          child: ListView(padding: const EdgeInsets.all(20), children: [
            const Text('Lists, add-ons and updates', style: TextStyle(fontSize: 26, fontWeight: FontWeight.w800)),
            const SizedBox(height: 18),
            const Text('Bring from your TV', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w700)),
            const SizedBox(height: 4),
            const Text('Your Live TV lists, add-ons and Continue watching from Lumen on the TV. On the TV: Settings → To your phone or iPad; then, on the same Wi-Fi, type what it shows.',
                style: TextStyle(color: Ink2.soft)),
            const SizedBox(height: 10),
            Row(children: [
              Expanded(
                  child: TextField(
                      controller: tv,
                      keyboardType: TextInputType.url,
                      autocorrect: false,
                      decoration: const InputDecoration(hintText: '192.168.1.20:8686/abc123', filled: true),
                      onSubmitted: (_) => _bring())),
              const SizedBox(width: 10),
              bringing ? const CircularProgressIndicator() : FilledButton(onPressed: _bring, child: const Text('Bring')),
            ]),
            const SizedBox(height: 8),
            Align(alignment: Alignment.centerLeft, child: PillButton(Icons.qr_code_scanner_rounded, 'Scan the TV\'s code', _scan)),
            if (Store.i.lists.isNotEmpty)
              Padding(
                padding: const EdgeInsets.only(top: 8),
                child: Text('Live TV lists here: ${Store.i.lists.map((l) => l['name']).join(', ')}', style: const TextStyle(color: Ink2.soft)),
              ),
            const SizedBox(height: 26),
            const Text('Add-ons', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w700)),
            const SizedBox(height: 4),
            const Text('Where the rows, the details and the sources come from. Paste an add-on\'s address (…/manifest.json).', style: TextStyle(color: Ink2.soft)),
            const SizedBox(height: 10),
            Row(children: [
              Expanded(child: TextField(controller: field, decoration: const InputDecoration(hintText: 'https://…/manifest.json', filled: true), onSubmitted: (_) => _add())),
              const SizedBox(width: 10),
              busy ? const CircularProgressIndicator() : FilledButton(onPressed: _add, child: const Text('Add')),
            ]),
            const SizedBox(height: 10),
            for (final a in Store.i.addons)
              ListTile(
                contentPadding: EdgeInsets.zero,
                title: Text(a.name),
                subtitle: Text([if (a.catalogs.isNotEmpty) '${a.catalogs.length} rows', ...a.resources].join(' · ')),
                trailing: IconButton(icon: const Icon(Icons.delete_outline_rounded), onPressed: () => Store.i.removeAddon(a)),
              ),
            const SizedBox(height: 26),
            const Text('Updates', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w700)),
            const SizedBox(height: 4),
            Text('Lumen Mobile ${version.replaceFirst('mobile-', '')}', style: const TextStyle(color: Ink2.soft)),
            const SizedBox(height: 10),
            Align(alignment: Alignment.centerLeft, child: checking ? const CircularProgressIndicator() : FilledButton(onPressed: _check, child: const Text('Check for updates'))),
            const SizedBox(height: 14),
            const Text('Once: add Lumen to Feather. Then each new version shows in Feather → Sources → Lumen, to install over this one with a tap.', style: TextStyle(color: Ink2.soft)),
            const SizedBox(height: 8),
            Align(alignment: Alignment.centerLeft, child: PillButton(Icons.add_link_rounded, 'Add Lumen to Feather', () => openInFeather())),
          ]),
        ),
      ),
    );
  }
}

/// The camera, till it sees Lumen's code on the TV.
class _Scanner extends StatefulWidget {
  const _Scanner();
  @override
  State<_Scanner> createState() => _ScannerState();
}

class _ScannerState extends State<_Scanner> {
  bool done = false;
  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: Colors.black,
      appBar: AppBar(backgroundColor: Colors.black, title: const Text('Scan the code on your TV')),
      body: MobileScanner(
        onDetect: (capture) {
          if (done) return;
          for (final b in capture.barcodes) {
            final v = b.rawValue ?? '';
            if (v.startsWith('lumen-tv:')) {
              done = true;
              Navigator.of(context).pop(v);
              return;
            }
          }
        },
      ),
    );
  }
}


/// Frosted glass, rounded: the bar's look.
class _Glass extends StatelessWidget {
  final Widget child;
  final double radius;
  const _Glass({required this.child, required this.radius});
  @override
  Widget build(BuildContext context) => ClipRRect(
        borderRadius: BorderRadius.circular(radius),
        child: BackdropFilter(
          filter: ImageFilter.blur(sigmaX: 18, sigmaY: 18),
          child: Container(
            decoration: BoxDecoration(
              color: const Color(0xB3202228),
              borderRadius: BorderRadius.circular(radius),
              border: Border.all(color: Colors.white12),
            ),
            child: child,
          ),
        ),
      );
}

/// One place in the bar: its icon over its name, the chosen one on a darker pill, in colour.
class _Tab extends StatelessWidget {
  static const on = Color(0xFFFF6A3D);
  final IconData icon;
  final String label;
  final bool chosen;
  final VoidCallback tap;
  const _Tab(this.icon, this.label, this.chosen, this.tap);
  @override
  Widget build(BuildContext context) => GestureDetector(
        behavior: HitTestBehavior.opaque,
        onTap: tap,
        child: AnimatedContainer(
          duration: const Duration(milliseconds: 200),
          padding: const EdgeInsets.symmetric(vertical: 7),
          decoration: BoxDecoration(color: chosen ? const Color(0xCC121317) : Colors.transparent, borderRadius: BorderRadius.circular(30)),
          child: Column(mainAxisSize: MainAxisSize.min, children: [
            Icon(icon, size: 27, color: chosen ? on : Colors.white),
            const SizedBox(height: 2),
            Text(label, maxLines: 1, overflow: TextOverflow.fade, softWrap: false,
                style: TextStyle(fontSize: 11.5, fontWeight: FontWeight.w700, color: chosen ? on : Colors.white)),
          ]),
        ),
      );
}
