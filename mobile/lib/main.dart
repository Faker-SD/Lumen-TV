import 'dart:async';
import 'dart:ui' show ImageFilter;

import 'package:flutter/material.dart';
import 'package:media_kit/media_kit.dart';
import 'package:mobile_scanner/mobile_scanner.dart';

import 'multi.dart';
import 'downloads.dart';
import 'net.dart';
import 'home.dart';
import 'home_tab.dart';
import 'live_more.dart';
import 'livetv.dart';
import 'sports.dart';
import 'store.dart';
import 'looks.dart';
import 'play_prefs.dart';
import 'sub_look.dart';
import 'poster_cache.dart';
import 'ui.dart';
import 'update.dart';
import 'collections.dart';
import 'notes.dart';
import 'prefs.dart';
import 'profiles.dart';
import 'settings.dart';
import 'sync.dart';
import 'pair_page.dart';
import 'tab_order.dart';
import 'welcome.dart';

/// A step of opening, waited for a few seconds at most: with no internet (aeroplane mode), one that asks the
/// network kept Lumen from opening at all (the owner, 2026-12-03); it finishes in its own time.
Future<void> _soon(Future<void> Function() step) async {
  try {
    await step().timeout(startedOffline ? const Duration(milliseconds: 800) : const Duration(seconds: 4));
  } catch (_) {}
}

/// No internet as Lumen opens: it opens on Downloads.
bool startedOffline = false;

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  MediaKit.ensureInitialized();
  // no internet: every request stops at once (left waiting, they held up reading the downloaded files)
  Net.install();
  startedOffline = !await Net.check();
  await PosterCache.start();
  await _soon(Store.i.load);
  await _soon(Downloads.i.start);
  await _soon(AppPrefs.i.load);
  await _soon(Profiles.i.load);
  await _soon(ChannelPrefs.i.load);
  await _soon(SubLook.i.load);
  await _soon(PlayPrefs.i.load);
  await _soon(Looks.i.load);
  // what needs the internet: never in the way of opening
  if (startedOffline) {
    unawaited(Sports.i.start().catchError((_) {}));
    unawaited(Account.i.load().catchError((_) {}));
    unawaited(Guides.i.load().catchError((_) {}));
    unawaited(Collections.i.load().catchError((_) {}));
  } else {
    await _soon(Sports.i.start);
    await _soon(Account.i.load);
    await _soon(Guides.i.load);
    await _soon(Collections.i.load);
  }
  // back online after opening without it: the add-ons and the rest read again, no restart needed
  Net.onBack.add(() {
    unawaited(Store.i.readQuietAgain().catchError((_) {}));
    unawaited(Sports.i.load(force: true).catchError((_) {}));
    unawaited(Guides.i.load().catchError((_) {}));
    unawaited(Collections.i.load().catchError((_) {}));
  });
  Live.i.follow();
  // the notices this phone sets itself (Settings → The app → Notifications)
  unawaited(Notes.i.load());
  await uprightOutsidePlayer();
  runApp(const LumenApp());
}

class LumenApp extends StatelessWidget {
  const LumenApp({super.key});
  @override
  Widget build(BuildContext context) {
    // made again when the look changes (pure black, the glass bar)
    return ListenableBuilder(listenable: Looks.i, builder: (context, _) => _app());
  }

  Widget _app() {
    return MaterialApp(
      title: 'Lumen',
      navigatorKey: lumenNav,
      debugShowCheckedModeBanner: false,
      theme: ThemeData(
        brightness: Brightness.dark,
        scaffoldBackgroundColor: Ink2.bg,
        // orange where it was white: chosen buttons, switches, loading lines (the owner, 2026-12-06)
        colorScheme: ColorScheme.dark(primary: Ink2.accent, onPrimary: Colors.white, secondary: Ink2.accent, surface: Ink2.bg),
        useMaterial3: true,
        // every other notice the same way: a dark rounded pop above the bar, not a white strip
        snackBarTheme: SnackBarThemeData(
          behavior: SnackBarBehavior.floating,
          backgroundColor: const Color(0xF21A1C24),
          contentTextStyle: const TextStyle(color: Colors.white, fontWeight: FontWeight.w600),
          actionTextColor: Ink2.accent,
          shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(22), side: BorderSide(color: Ink2.accent.withValues(alpha: 0.5))),
          insetPadding: const EdgeInsets.fromLTRB(24, 0, 24, 100),
        ),
      ),
      // the orange Multi button over every page while sources wait in it
      builder: (c, child) => Stack(children: [child ?? const SizedBox.shrink(), const Positioned.fill(child: MultiPill())]),
      home: const Shell(),
      // lumen://lumen/pair?tv=…: the TV's account code, opened by the phone's camera
      onGenerateRoute: (st) {
        final n = st.name ?? '';
        if (n.contains('pair') && n.contains('tv=')) {
          final u = Uri.parse(n.startsWith('/') ? 'lumen://lumen$n' : n);
          return MaterialPageRoute(builder: (_) => PairPage(u.queryParameters['tv'] ?? '', u.queryParameters['name'] ?? 'your TV'));
        }
        return null;
      },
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
  List<int> _ids = const [0, 1, 2, 3, 4, 5];

  /// Another tab: Live TV's preview stops when it's left (it would play on unseen).
  void _go(int a) {
    // the tab it's on, tapped again: back to the top of its page
    if (a == at && a < _ids.length) {
      final c = tabScrolls[_ids[a]];
      if (c != null && c.hasClients) c.animateTo(0, duration: const Duration(milliseconds: 450), curve: Curves.easeOutCubic);
      return;
    }
    setState(() => at = a);
    if (a >= _ids.length || _ids[a] != 2) Live.leftTab();
  }

  // synced as the app opens, comes back, and goes to the background
  @override
  void didChangeAppLifecycleState(AppLifecycleState st) {
    if (st == AppLifecycleState.resumed || st == AppLifecycleState.paused) Account.i.sync();
    if (st == AppLifecycleState.resumed) {
      Net.check();
      _every();
    }
    if (st == AppLifecycleState.paused) _tick?.cancel();
  }

  /// And every 2 minutes while the app is open (owner, 2026-11-30): what the TV added or took off comes here.
  Timer? _tick;
  void _every() {
    _tick?.cancel();
    _tick = Timer.periodic(const Duration(minutes: 2), (_) {
      if (playersOpen == 0) Account.i.sync();
    });
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    _tick?.cancel();
    super.dispose();
  }

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    // no internet: straight to what's downloaded
    if (startedOffline) {
      final d = _ids.indexOf(5);
      if (d >= 0) at = d;
    }
    Account.i.sync();
    _every();
    // a newer Lumen Mobile on GitHub: said once as the app opens
    WidgetsBinding.instance.addPostFrameCallback((_) async {
      // the first start: account or guest, the list, the channels, movies (owner, 2026-12-01)
      if (await Welcome.due() && mounted) {
        await Navigator.of(context).push(MaterialPageRoute(fullscreenDialog: true, builder: (_) => const WelcomePage()));
      }
      final v = await checkForUpdate();
      if (v != null && mounted) offerUpdate(context, v);
    });
  }
  static const tabs = appTabs;

  /// The round Search button: Search and Settings rise above it, so Settings is a tap away from any tab
  /// (owner, 2026-12-01: the bar has enough buttons already).
  void _searchOrSettings(int searchAt) {
    showGeneralDialog(
      context: context,
      barrierDismissible: true,
      barrierLabel: 'Close',
      barrierColor: Colors.black38,
      transitionDuration: const Duration(milliseconds: 180),
      pageBuilder: (ctx, _, __) {
        Widget pick(IconData icon, String label, VoidCallback go) => Padding(
              padding: const EdgeInsets.only(top: 10),
              child: GestureDetector(
                onTap: () {
                  Navigator.of(ctx).pop();
                  go();
                },
                child: Row(mainAxisSize: MainAxisSize.min, children: [
                  Text(label, style: const TextStyle(color: Colors.white, fontSize: 16, fontWeight: FontWeight.w600, decoration: TextDecoration.none)),
                  const SizedBox(width: 12),
                  _Glass(radius: 30, child: SizedBox(width: 60, height: 60, child: Icon(icon, size: 28, color: Colors.white))),
                ]),
              ),
            );
        final pad = MediaQuery.of(ctx).padding.bottom;
        return SafeArea(
          child: Align(
            alignment: Alignment.bottomRight,
            child: Padding(
              padding: EdgeInsets.fromLTRB(0, 0, 17, 84 + (pad > 0 ? 0 : 6)),
              child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.end, children: [
                pick(Icons.settings_rounded, 'Settings', () {
                  final s = _ids.indexOf(6);
                  if (s >= 0) {
                    _go(s);
                  } else {
                    _settings();
                  }
                }),
                pick(Icons.search_rounded, 'Search', () => _go(searchAt)),
              ]),
            ),
          ),
        );
      },
      transitionBuilder: (ctx, a, _, child) => FadeTransition(
        opacity: a,
        child: SlideTransition(position: Tween(begin: const Offset(0, 0.04), end: Offset.zero).animate(a), child: child),
      ),
    );
  }

  void _settings() => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const SettingsPage(pushed: true)));

  Widget _page(int i) {
    switch (i) {
      case 0:
        return HomeTab(openSettings: _settings, openSports: () => _go(_ids.indexOf(1)));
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
    Account.deviceName = MediaQuery.of(context).size.shortestSide >= 600 ? 'iPad' : 'iPhone';
    return ListenableBuilder(
      listenable: AppPrefs.i,
      builder: (context, _) {
        final wide = MediaQuery.of(context).size.width > 700;
        // the tabs shown: Movies only when it's on (Settings), Settings in the bar on the iPad only
        // in the owner's order (AppPrefs.tabOrder); the tab on stays on as the order changes
        final was = at < _ids.length ? _ids[at] : -1;
        final ids = _ids = [for (final i in AppPrefs.i.tabOrder) if (i != 3 || AppPrefs.i.showMovies) i, 4, if (wide) 6];
        at = ids.contains(was) ? ids.indexOf(was) : (at >= ids.length ? 0 : at);
        final body = IndexedStack(index: at, children: [for (final i in ids) KeyedSubtree(key: ValueKey('tab$i'), child: _page(i))]);
        // a floating glass bar (Home, Sports, Live TV, Movies, Downloads; Settings too on the iPad) and Search round
        // beside it; the iPad has it at the bottom as the phone does (owner, 2026-12-01: not down the left side)
        final bar = [for (final i in ids) if (i != 4) i];
        final searchAt = ids.indexOf(4);
        return Scaffold(
          // the pages end above the bar, so nothing is ever under it
          backgroundColor: Colors.black,
          body: body,
          bottomNavigationBar: SafeArea(
            minimum: const EdgeInsets.only(bottom: 6),
            child: Center(
             heightFactor: 1,
             child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 760),
              child: Padding(
              padding: const EdgeInsets.fromLTRB(14, 0, 14, 4),
              child: Row(children: [
                Expanded(
                  // a long press on the bar: its buttons dragged into another order (the owner, 2026-12-06)
                  child: GestureDetector(
                  onLongPress: () => showTabOrder(context),
                  child: _Glass(
                    radius: 36,
                    child: Padding(
                      padding: const EdgeInsets.all(5),
                      child: Row(children: [
                        for (final i in bar)
                          Expanded(child: _Tab(tabs[i][0] as IconData, tabs[i][1] as String, ids.indexOf(i) == at, () => _go(ids.indexOf(i)))),
                      ]),
                    ),
                  ),
                  ),
                ),
                const SizedBox(width: 10),
                GestureDetector(
                  onTap: () => _searchOrSettings(searchAt),
                  child: _Glass(
                    radius: 34,
                    child: SizedBox(width: 66, height: 66, child: Icon(Icons.search_rounded, size: 32, color: at == searchAt ? _Tab.on : Colors.white)),
                  ),
                ),
              ]),
            ),
            ),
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
            const Text('Add-ons', style: TextStyle(fontSize: 26, fontWeight: FontWeight.w800)),
            const SizedBox(height: 18),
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
            if (v.startsWith('lumen-tv:') || v.startsWith('lumen://')) {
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
          filter: Looks.i.glass ? ImageFilter.blur(sigmaX: 18, sigmaY: 18) : ImageFilter.blur(),
          child: Container(
            decoration: BoxDecoration(
              color: Looks.i.glass ? const Color(0xB3202228) : const Color(0xFF1A1A1C),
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
