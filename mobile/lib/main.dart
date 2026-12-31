import 'dart:async';
import 'clean_start.dart';
import 'dart:ui' show ImageFilter;

import 'package:flutter/material.dart';

import 'package:media_kit/media_kit.dart';
import 'package:mobile_scanner/mobile_scanner.dart';

import 'downloads.dart';
import 'net.dart';
import 'home.dart';
import 'home_tab.dart';
import 'jellyfin.dart';
import 'lights.dart';
import 'live_more.dart';
import 'livetv.dart';
import 'sports.dart';
import 'store.dart';
import 'look_back.dart';
import 'looks.dart';
import 'play_prefs.dart';
import 'sub_look.dart';
import 'net_image.dart';
import 'poster_cache.dart';
import 'cast_remote.dart' show CastPill;
import 'mini_player.dart';
import 'ui.dart';
import 'vod_lang.dart' show IptvLangs;
import 'update.dart';
import 'collections.dart';
import 'notes.dart';
import 'prefs.dart';
import 'problems.dart';
import 'profiles.dart';
import 'settings.dart';
import 'sign_in.dart';
import 'sync.dart';
import 'live_share.dart';
import 'pair_page.dart';
import 'tab_order.dart';
import 'tab_seen.dart';
import 'trailer.dart';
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
  unawaited(Problems.i.start());
  // no internet: every request stops at once (left waiting, they held up reading the downloaded files)
  Net.install();
  // side by side: one after the other they added up, a black screen for seconds at each start (the owner, 2026-12-14)
  await Future.wait([PosterCache.start(), NetPics.start(), Net.check().then((on) => startedOffline = !on)]);
  await Future.wait([
    _soon(Store.i.load),
    _soon(Downloads.i.start),
    _soon(AppPrefs.i.load),
    _soon(Profiles.i.load),
    _soon(ChannelPrefs.i.load),
    _soon(SubLook.i.load),
    _soon(PlayPrefs.i.load),
    _soon(Looks.i.load),
    _soon(IptvLangs.i.load),
    _soon(Jellyfin.i.load),
  ]);
  // what needs the internet: never in the way of opening
  if (startedOffline) {
    unawaited(Sports.i.start().catchError((_) {}));
    unawaited(Account.i.load().catchError((_) {}));
    unawaited(Guides.i.load().catchError((_) {}));
    unawaited(Collections.i.load().catchError((_) {}));
  } else {
    // side by side, and a little over a second at most before the first screen: one after the other, up to four
    // seconds each, left the phone on a blank screen as Lumen opened (the owner, 2026-12-13); they finish after
    try {
      await Future.wait([
        Sports.i.start().catchError((_) {}),
        Account.i.load().catchError((_) {}),
        Guides.i.load().catchError((_) {}),
        Collections.i.load().catchError((_) {}),
      ]).timeout(const Duration(milliseconds: 250));
    } catch (_) {}
  }
  // back online after opening without it: the add-ons and the rest read again, no restart needed
  Net.onBack.add(() {
    unawaited(Store.i.readQuietAgain().catchError((_) {}));
    unawaited(Sports.i.load(force: true).catchError((_) {}));
    Sports.i.keepFresh();
    unawaited(Guides.i.load().catchError((_) {}));
    unawaited(Collections.i.load().catchError((_) {}));
  });
  Live.i.follow();
  // a phone signed out before 3.44: the old account's teams go (once)
  unawaited(tidyGuest().catchError((_) {}));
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
      navigatorObservers: [UprightWatch(), routeWatch],
      debugShowCheckedModeBanner: false,
      theme: ThemeData(
        brightness: Brightness.dark,
        scaffoldBackgroundColor: Ink2.page,
        // each page slides in with the look's photo or gradient behind it (Cinematic, Warm)
        pageTransitionsTheme: const PageTransitionsTheme(builders: {
          TargetPlatform.iOS: LookTransitions(),
          TargetPlatform.android: LookTransitions(),
          TargetPlatform.macOS: LookTransitions(),
        }),
        // orange where it was white: chosen buttons, switches, loading lines (the owner, 2026-12-06)
        colorScheme: ColorScheme.dark(primary: Ink2.accent, onPrimary: Ink2.accent.computeLuminance() > 0.5 ? Colors.black : Colors.white, secondary: Ink2.accent, surface: Ink2.bg),
        useMaterial3: true,
        // the iPhone's own letters, without the extra space between them Material adds (the owner, 2026-12-23:
        // the reference app's writing is tighter and smaller)
        textTheme: _tight(Typography.material2021(platform: TargetPlatform.iOS).white),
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
      // (the orange Multi button over every page is gone: Multi is opened inside a game or at the top, the owner 2026-12-16)
      // the app's own text size (Settings → Appearance), on top of the iPhone's
      builder: (c, child) => MediaQuery(
        data: MediaQuery.of(c).copyWith(textScaler: TextScaler.linear(MediaQuery.textScalerOf(c).scale(1) * Looks.i.textScale)),
        child: Stack(children: [child ?? const SizedBox.shrink(), const Positioned.fill(child: CastPill()), const Positioned.fill(child: MiniPlayer())]),
      ),
      home: const Shell(),
      // lumen://lumen/pair?tv=…: the TV's account code, opened by the phone's camera
      onGenerateRoute: (st) {
        final n = st.name ?? '';
        // lumen://lumen/auth?code=…: back from Google or Apple; /reset?code=…: back from the password link
        if ((n.contains('/auth') || n.contains('/reset')) && n.contains('code=')) {
          final u = Uri.parse(n.startsWith('/') ? 'lumen://lumen$n' : n);
          return MaterialPageRoute(builder: (_) => SignInBack(u.queryParameters['code'] ?? '', reset: n.contains('/reset')));
        }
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
  Future<void> _tellUpdate() async {
    final v = await updateToTell();
    // never over a player
    if (v != null && mounted && playersOpen == 0) offerUpdate(context, v);
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState st) {
    if (st == AppLifecycleState.resumed || st == AppLifecycleState.paused) Account.i.sync();
    // closed over a film: the room's lights back
    if (st == AppLifecycleState.detached) unawaited(Lights.i.closing());
    // Live TV, change by change (the owner, 2026-12-21)
    if (st == AppLifecycleState.resumed) LiveShare.i.resumed();
    if (st == AppLifecycleState.paused) LiveShare.i.paused();
    if (st == AppLifecycleState.resumed) {
      // back in the app with no player open: upright, whatever was left sideways
      if (playersOpen == 0) uprightOutsidePlayer();
      Net.check();
      _every();
      if (playersOpen == 0) _tellUpdate();
      // the scores at once when it's been half a minute (the owner, 2026-12-18)
      unawaited(Sports.i.load(every: 30).catchError((_) {}));
    }
    if (st == AppLifecycleState.paused) _tick?.cancel();
  }

  /// And every 2 minutes while the app is open (owner, 2026-11-30): what the TV added or took off comes here.
  Timer? _tick;
  void _every() {
    _tick?.cancel();
    _tick = Timer.periodic(const Duration(minutes: 2), (_) {
      if (playersOpen == 0) Account.i.sync();
      unawaited(Problems.i.auto.look().catchError((_) => false));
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
    LiveShare.i.start();
    _every();
    // the channels read a little after opening, though Live TV isn't made till it's looked at
    Future.delayed(const Duration(seconds: 5), () {
      if (mounted && Store.i.lists.isNotEmpty && Live.i.all.isEmpty && !Live.i.loading && Live.i.triedFor != Live.keyNow) Live.i.load();
    });
    // a newer Lumen Mobile on GitHub: said once as the app opens
    WidgetsBinding.instance.addPostFrameCallback((_) async {
      // the first start: account or guest, the list, the channels, movies (owner, 2026-12-01)
      if (await Welcome.due() && mounted) {
        await Navigator.of(context).push(MaterialPageRoute(fullscreenDialog: true, builder: (_) => const WelcomePage()));
      }
      _tellUpdate();
    });
  }

  static const tabs = appTabs;

  void _settings() => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const SettingsPage(pushed: true)));

  Widget _page(int i) {
    switch (i) {
      case 0:
        return HomeTab(openSettings: _settings, openSports: () => _go(_ids.indexOf(1)), openTab: (t) {
          final k = _ids.indexOf(t);
          if (k >= 0) _go(k);
        });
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
        // the tabs shown: Movies only when it's on (Settings), Settings in the bar on the iPad only
        // in the owner's order (AppPrefs.tabOrder); the tab on stays on as the order changes
        final was = at < _ids.length ? _ids[at] : -1;
        final ids = _ids = [
          for (final i in AppPrefs.i.tabOrder)
            if (i != 3 || AppPrefs.i.showMovies) i,
          4,
          // Settings in the bar with the others, the bar staying (the owner, 2026-12-23)
          6
        ];
        at = ids.contains(was) ? ids.indexOf(was) : (at >= ids.length ? 0 : at);
        final body = IndexedStack(index: at, children: [for (final i in ids) TabSeen(key: ValueKey('tab$i'), seen: ids.indexOf(i) == at, child: _page(i))]);
        // a floating glass bar (Home, Sports, Live TV, Movies, Downloads; Settings too on the iPad) and Search round
        // beside it; the iPad has it at the bottom as the phone does (owner, 2026-12-01: not down the left side)
        final bar = [
          for (final i in ids)
            if (i != 4) i
        ];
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
        backgroundColor: Ink2.page,
        body: SafeArea(
          child: ListView(padding: const EdgeInsets.all(20), children: [
            const Text('Add-ons', style: TextStyle(fontSize: 26, fontWeight: FontWeight.w700)),
            const SizedBox(height: 18),
            const Text('Add-ons', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w600)),
            const SizedBox(height: 4),
            const Text('Where the rows, the details and the sources come from. Paste an add-on\'s address (…/manifest.json).',
                style: TextStyle(color: Ink2.soft)),
            const SizedBox(height: 10),
            Row(children: [
              Expanded(
                  child: TextField(
                      controller: field,
                      decoration: const InputDecoration(hintText: 'https://…/manifest.json', filled: true),
                      onSubmitted: (_) => _add())),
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
  static Color get on => Ink2.accent;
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
            AnimatedScale(
              scale: chosen ? 1.08 : 1,
              duration: const Duration(milliseconds: 200),
              child: tabIconView(icon, label, chosen, size: 26, color: chosen ? on : Colors.white70),
            ),
            const SizedBox(height: 2),
            Text(label,
                maxLines: 1,
                overflow: TextOverflow.fade,
                softWrap: false,
                style: TextStyle(fontSize: 11, fontWeight: chosen ? FontWeight.w700 : FontWeight.w600, color: chosen ? on : Colors.white70)),
          ]),
        ),
      );
}

TextTheme _tight(TextTheme t) {
  TextStyle? z(TextStyle? s) => s?.copyWith(letterSpacing: 0);
  return t.copyWith(
    displayLarge: z(t.displayLarge), displayMedium: z(t.displayMedium), displaySmall: z(t.displaySmall),
    headlineLarge: z(t.headlineLarge), headlineMedium: z(t.headlineMedium), headlineSmall: z(t.headlineSmall),
    titleLarge: z(t.titleLarge), titleMedium: z(t.titleMedium), titleSmall: z(t.titleSmall),
    bodyLarge: z(t.bodyLarge), bodyMedium: z(t.bodyMedium), bodySmall: z(t.bodySmall),
    labelLarge: z(t.labelLarge), labelMedium: z(t.labelMedium), labelSmall: z(t.labelSmall),
  );
}
