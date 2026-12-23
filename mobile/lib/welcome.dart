import 'package:flutter/material.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'choose_categories.dart';
import 'sign_in.dart';
import 'addons_page.dart';
import 'jellyfin_page.dart';
import 'live_edit.dart';
import 'lists_page.dart';
import 'prefs.dart';
import 'setup_steps.dart';
import 'store.dart';
import 'sync.dart';
import 'ui.dart';

/// The first start (owner, 2026-12-01, made fuller 2026-12-23 after an app he liked): the Lumen account or guest,
/// the list and how to add it, what to load from it, then straight to watching or the app set up step by step.
/// Shown once, and only to someone with no account and no list yet.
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
  /// From Settings → Set it up again: the same start, with a way out on each step.
  final bool again;
  const WelcomePage({super.key, this.again = false});
  @override
  State<WelcomePage> createState() => _WelcomePageState();
}

class _WelcomePageState extends State<WelcomePage> {
  /// 0 the account, 1 the list, 2 what to load, 3 start now or set it up.
  int step = 0;

  Future<void> _push(Widget page) => Navigator.of(context).push(MaterialPageRoute(builder: (_) => page));

  /// A list added, then its categories to choose (an Xtream list's), then setting things up, then on.
  Future<void> _addList(Widget page) async {
    final had = Store.i.lists.length;
    await _push(page);
    if (!mounted || Store.i.lists.length <= had) return;
    final l = Store.i.lists.last;
    if ('${l['kind']}' == 'xtream') {
      await _push(ChooseCategoriesPage(l));
      if (!mounted) return;
      // the categories chosen already said what to load: past that step
      setState(() => step = 3);
    } else {
      setState(() {});
    }
  }

  void _next() => setState(() => step++);

  Future<void> _account() async {
    await _push(const SignInPage());
    if (!mounted) return;
    // signed in: what the account holds came over (lists, add-ons…), so only the steps still missing are left
    if (Account.i.signedIn) setState(() => step = Store.i.lists.isEmpty ? 1 : 2);
  }

  Future<void> _done({bool setUp = false}) async {
    await Welcome.finish();
    if (!mounted) return;
    if (setUp) {
      await Navigator.of(context).pushReplacement(MaterialPageRoute(fullscreenDialog: true, builder: (_) => const SetupPage()));
    } else {
      Navigator.of(context).pop();
    }
  }

  @override
  Widget build(BuildContext context) {
    return PopScope(
      canPop: false,
      onPopInvokedWithResult: (did, _) {
        if (did) return;
        if (step > 0) {
          setState(() => step--);
        } else if (widget.again) {
          Navigator.of(context).pop();
        }
      },
      child: ListenableBuilder(
        listenable: Listenable.merge([Store.i, Account.i, AppPrefs.i]),
        builder: (context, _) => Scaffold(
          backgroundColor: Ink2.page,
          body: SafeArea(
            child: Center(
              child: ConstrainedBox(
                constraints: const BoxConstraints(maxWidth: 560),
                child: Padding(
                  padding: const EdgeInsets.fromLTRB(22, 14, 22, 18),
                  child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                    Row(children: [
                      if (step > 0) IconButton(onPressed: () => setState(() => step--), icon: const Icon(Icons.arrow_back_ios_new_rounded, size: 20)) else const SizedBox(height: 48),
                      const Spacer(),
                      if (widget.again) IconButton(onPressed: () => Navigator.of(context).pop(), icon: const Icon(Icons.close_rounded)),
                    ]),
                    Expanded(child: SingleChildScrollView(child: _body())),
                  ]),
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }

  Widget _body() => switch (step) {
        0 => _accountStep(),
        1 => _listStep(),
        2 => _whatStep(),
        _ => _startStep(),
      };

  Widget _accountStep() => Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
        const SizedBox(height: 40),
        const LumenMark(),
        const SizedBox(height: 14),
        const Text('Your live TV, movies and series in one fast, beautiful player.', textAlign: TextAlign.center, style: TextStyle(color: Ink2.soft, fontSize: 16, height: 1.35)),
        const SizedBox(height: 34),
        if (Account.i.signedIn) ...[
          SetupDone('Signed in as ${Account.i.username}'),
          SetupButton('Next', _next),
        ] else ...[
          SetupButton('Sign in or make an account', _account),
          SetupButton('Continue without an account', _next, main: false),
          const SizedBox(height: 12),
          const Text('An account brings your lists, favorites, Continue watching and settings to your TV, your computer and your other devices. '
              'Without one, everything stays on this phone. Lumen is free, with nothing to pay.',
              textAlign: TextAlign.center, style: TextStyle(color: Ink2.soft, fontSize: 13, height: 1.4)),
        ],
      ]);

  Widget _listStep() => Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
        const SetupTitle('Add your list', 'From your own IPTV service, or your own media server. Lumen comes with no channels of its own, and your password stays on this phone.'),
        if (Store.i.lists.isNotEmpty) SetupDone('${Store.i.lists.length} list${Store.i.lists.length == 1 ? '' : 's'} added'),
        // a list already here: its categories can be chosen again (the owner tests the first start with his own)
        if (Store.i.lists.any((l) => '${l['kind']}' == 'xtream'))
          SetupCard(Icons.checklist_rounded, Ink2.accent, 'Choose categories', 'Live TV, movies and series: untick what you don\'t watch', () async {
            await _push(ChooseCategoriesPage(Store.i.lists.firstWhere((l) => '${l['kind']}' == 'xtream')));
            if (mounted) setState(() => step = 3);
          }),
        const SizedBox(height: 18),
        SetupCard(Icons.dns_rounded, const Color(0xFF3B6FE0), 'Xtream Codes login', 'Server, username and password from your provider',
            () => _addList(const AddListPage())),
        SetupCard(Icons.link_rounded, const Color(0xFF14A595), 'M3U playlist link', 'Paste a link to your .m3u or .m3u8 playlist', () => _addList(const AddListPage(kind: 'm3u'))),
        SetupCard(Icons.video_library_rounded, const Color(0xFF8B4FD8), 'Jellyfin or Emby', 'Films and series from your own media server', () => _push(const JellyfinSettingsPage())),
        if (Account.i.signedIn)
          Padding(
            padding: const EdgeInsets.only(top: 6),
            child: Text('Signed in as ${Account.i.username} · your lists, favorites and settings sync by themselves.', style: const TextStyle(color: Ink2.faint, fontSize: 12.5)),
          ),
      const SizedBox(height: 18),
        SetupButton(Store.i.lists.isEmpty ? 'Skip for now' : 'Next', _next, main: Store.i.lists.isNotEmpty),
      ]);

  Widget _whatStep() {
    final p = AppPrefs.i;
    final xtream = Store.i.lists.any((l) => '${l['kind']}' == 'xtream');
    // what the list gives: live, its own movies and series, or both (the IPTV's movies need an Xtream list)
    final what = !xtream ? 'live' : p.listsOff ? 'vod' : p.iptvMovies ? 'both' : 'live';
    return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
      const SetupTitle('What to load', 'Pick what you watch from your list. Leaving out what you don\'t watch loads faster. You can change it later in Settings.'),
      const SizedBox(height: 14),
      if (Store.i.lists.isEmpty)
        const SetupDone('No list yet: you can add one later in Settings.')
      else ...[
        if (xtream) ...[
          SetupChoice('Live TV, movies and series', 'Everything your list has', what == 'both', () async {
            await p.set('lists_off', false);
            await p.set('iptv_movies', true);
          }),
          SetupChoice('Live TV only', 'Leaves out your list\'s movies and series', what == 'live', () async {
            await p.set('lists_off', false);
            await p.set('iptv_movies', false);
          }),
          SetupChoice('Movies and series only', 'Leaves out Live TV', what == 'vod', () async {
            await p.set('iptv_movies', true);
            await p.set('lists_off', true);
          }),
        ],
        const SizedBox(height: 8),
        SetupCard(Icons.public_rounded, const Color(0xFF3CC46A), 'Choose countries and folders', 'Untick the ones you don\'t watch, and put the rest in your order',
            () => _push(const EditChannelsPage())),
      ],
      const SizedBox(height: 18),
      SetupButton('Next', _next),
    ]);
  }

  Widget _startStep() => Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
        const SizedBox(height: 60),
        const SetupTitle('Welcome to Lumen', 'Your list is ready. Start now, or set the app up your way first.'),
        const SizedBox(height: 26),
        SetupBigChoice('Start watching', 'Go straight to Home. Everything stays as Lumen comes, and you can set it up later in Settings.', true, () => _done()),
        SetupBigChoice('Set it up my way', 'A few short steps, each with a preview. You can leave at any step.', false, () => _done(setUp: true)),
        const SizedBox(height: 14),
        SetupCard(Icons.extension_rounded, const Color(0xFFE08A2C), 'Add an add-on', 'Movies and series from an add-on too (the same link as in Nuvio or Stremio)',
            () => _push(const AddonsPage())),
      ]);
}
