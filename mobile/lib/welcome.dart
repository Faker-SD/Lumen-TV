import 'package:flutter/material.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'account_page.dart';
import 'addons_page.dart';
import 'live_edit.dart';
import 'lists_page.dart';
import 'prefs.dart';
import 'store.dart';
import 'sync.dart';
import 'ui.dart';

/// The first start (owner, 2026-12-01): a Lumen account or guest, then the IPTV list, cleaning the channels,
/// and where movies come from. Shown once, and only to someone with no account and no list yet.
class Welcome {
  static const _done = 'welcome_done';

  static Future<bool> due() async {
    final p = await SharedPreferences.getInstance();
    if (p.getBool(_done) ?? false) return false;
    if (Account.i.signedIn || Store.i.lists.isNotEmpty) {
      await p.setBool(_done, true);
      return false;
    }
    return true;
  }

  static Future<void> finish() async => (await SharedPreferences.getInstance()).setBool(_done, true);
}

class WelcomePage extends StatefulWidget {
  const WelcomePage({super.key});
  @override
  State<WelcomePage> createState() => _WelcomePageState();
}

class _WelcomePageState extends State<WelcomePage> {
  int step = 0;

  Future<void> _push(Widget page) => Navigator.of(context).push(MaterialPageRoute(builder: (_) => page));

  void _next() {
    if (step >= 3) {
      Welcome.finish();
      Navigator.of(context).pop();
      return;
    }
    setState(() => step++);
  }

  Future<void> _account() async {
    await _push(const AccountPage());
    if (!mounted) return;
    // signed in: what the account holds came over (lists, add-ons…), so only the steps still missing are left
    if (Account.i.signedIn) setState(() => step = Store.i.lists.isEmpty ? 1 : 2);
  }

  @override
  Widget build(BuildContext context) {
    return PopScope(
      canPop: false,
      child: ListenableBuilder(
        listenable: Listenable.merge([Store.i, Account.i, AppPrefs.i]),
        builder: (context, _) => Scaffold(
          backgroundColor: Colors.black,
          body: SafeArea(
            child: Center(
              child: ConstrainedBox(
                constraints: const BoxConstraints(maxWidth: 560),
                child: Padding(
                  padding: const EdgeInsets.fromLTRB(26, 18, 26, 22),
                  child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                    Row(children: [
                      for (var i = 0; i < 4; i++)
                        Expanded(
                          child: Container(
                            height: 4,
                            margin: const EdgeInsets.symmetric(horizontal: 3),
                            decoration: BoxDecoration(color: i <= step ? Ink2.accent : Colors.white12, borderRadius: BorderRadius.circular(2)),
                          ),
                        ),
                    ]),
                    Expanded(child: SingleChildScrollView(padding: const EdgeInsets.only(top: 40), child: _body())),
                    ..._buttons(),
                  ]),
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }

  Widget _head(IconData icon, String title, String text) => Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Icon(icon, size: 54, color: Ink2.accent),
        const SizedBox(height: 22),
        Text(title, style: const TextStyle(fontSize: 32, fontWeight: FontWeight.w900, height: 1.1)),
        const SizedBox(height: 14),
        Text(text, style: const TextStyle(fontSize: 17, color: Ink2.soft, height: 1.4)),
      ]);

  Widget _done(String text) => Padding(
        padding: const EdgeInsets.only(top: 22),
        child: Row(children: [
          const Icon(Icons.check_circle_rounded, color: Color(0xFF3CC46A)),
          const SizedBox(width: 10),
          Expanded(child: Text(text, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w600))),
        ]),
      );

  Widget _body() {
    switch (step) {
      case 0:
        return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          _head(Icons.auto_awesome_rounded, 'Welcome to Lumen',
              'Make a free Lumen account and everything you set up here (your lists, add-ons, Continue watching, your teams) comes with you to your TV, your phone and your iPad.'),
          if (Account.i.signedIn) _done('Signed in as ${Account.i.username}'),
        ]);
      case 1:
        return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          _head(Icons.live_tv_rounded, 'Your IPTV list',
              'Add the list from your own IPTV service: its server, username and password, or an M3U link. Lumen comes with no channels of its own. Your password stays on this device.'),
          if (Store.i.lists.isNotEmpty) _done('${Store.i.lists.length} list${Store.i.lists.length == 1 ? '' : 's'} added'),
        ]);
      case 2:
        return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          _head(Icons.tune_rounded, 'Clean up your channels',
              'Turn off the countries and folders you don\'t watch, and put the rest in your order. You can change it any time from Live TV.'),
          if (Store.i.lists.isEmpty) _done('No list yet: you can add one later in Settings.'),
        ]);
      default:
        return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          _head(Icons.movie_creation_rounded, 'Movies and series',
              'Two ways, or both: the movies and series your IPTV service already gives you, or an add-on (the same link as in Nuvio or Stremio) for its rows and sources. You can change it later in Settings.'),
          if (AppPrefs.i.iptvMovies) _done('Your IPTV\'s movies and series are on'),
          if (Store.i.addons.isNotEmpty) _done('${Store.i.addons.length} add-on${Store.i.addons.length == 1 ? '' : 's'} here'),
        ]);
    }
  }

  Widget _big(String label, VoidCallback go, {bool main = true}) => Padding(
        padding: const EdgeInsets.only(top: 10),
        child: SizedBox(
          height: 54,
          child: main
              ? FilledButton(
                  style: FilledButton.styleFrom(backgroundColor: Ink2.accent, foregroundColor: Colors.black, shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(27))),
                  onPressed: go,
                  child: Text(label, style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w800)),
                )
              : OutlinedButton(
                  style: OutlinedButton.styleFrom(foregroundColor: Colors.white, side: const BorderSide(color: Colors.white24), shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(27))),
                  onPressed: go,
                  child: Text(label, style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w700)),
                ),
        ),
      );

  List<Widget> _buttons() {
    switch (step) {
      case 0:
        if (Account.i.signedIn) return [_big('Next', _next)];
        return [
          _big('Create an account or sign in', _account),
          _big('Continue as guest', _next, main: false),
          const Padding(
            padding: EdgeInsets.only(top: 10),
            child: Text('As a guest everything stays on this device. You can make an account later in Settings.',
                textAlign: TextAlign.center, style: TextStyle(color: Ink2.soft, fontSize: 13)),
          ),
        ];
      case 1:
        return [
          if (Store.i.lists.isEmpty) _big('Add my list', () => _push(const AddListPage())),
          _big(Store.i.lists.isEmpty ? 'Skip for now' : 'Next', _next, main: Store.i.lists.isNotEmpty),
        ];
      case 2:
        return [
          if (Store.i.lists.isNotEmpty) _big('Choose countries and folders', () => _push(const EditChannelsPage())),
          _big('Next', _next, main: Store.i.lists.isEmpty),
        ];
      default:
        final xtream = Store.i.lists.any((l) => '${l['kind']}' == 'xtream');
        return [
          if (xtream && !AppPrefs.i.iptvMovies) _big('Use my IPTV\'s movies', () => AppPrefs.i.set('iptv_movies', true), main: false),
          _big('Add an add-on', () => _push(const AddonsPage()), main: false),
          _big('Start watching', _next),
        ];
    }
  }
}
