import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'collections.dart';
import 'iptv_vod.dart';
import 'jellyfin.dart';
import 'live_more.dart';
import 'livetv.dart';
import 'play_prefs.dart';
import 'prefs.dart';
import 'profiles.dart';
import 'sports.dart';
import 'seen.dart';
import 'shelf_data.dart';
import 'store.dart';
import 'sync.dart';

/// Leaving the Lumen account: Lumen as just put on (the owner, 2026-12-14: signed out, everything stayed), so the
/// next one adds his own IPTV and add-ons. Sports stays as it was (scores, leagues, teams), and so does how the app
/// looks and this phone's own number. Downloaded films stay till taken off in Downloads.
const _kept = [
  'device_id', 'jf_device', // this phone itself
  'sports_', 'board_', 'league_', 'live_scores', 'team_paths', 'note_games', // Sports
  'look_', 'clock12', 'tab_order', // how the app looks
];

/// Kept with Sports above but the account's own, so they go.
const _guestless = {'sports_teams', 'team_paths'};

Future<void> cleanStart() async {
  final p = await SharedPreferences.getInstance();
  for (final k in p.getKeys().toList()) {
    // the teams followed are the account's: a guest has none (the owner, 2026-12-22: Your Teams stayed on Home)
    if (!_guestless.contains(k) && _kept.any((w) => w.endsWith('_') ? k.startsWith(w) : k == w)) continue;
    await p.remove(k);
  }
  // logins, IPTV lists, keys: all of them
  try {
    await const FlutterSecureStorage().deleteAll();
  } catch (_) {}
  Store.i.progress.clear();
  Store.i.lists = [];
  Store.i.library = [];
  final steps = <Future<void> Function()>[
    Store.i.load,
    Seen.i.reread,
    ShelfData.i.reread,
    AppPrefs.i.load,
    Profiles.i.load,
    PlayPrefs.i.load,
    ChannelPrefs.i.load,
    Guides.i.load,
    Collections.i.load,
    Sports.i.reread,
    Jellyfin.i.load,
    () => Live.i.load(again: true),
    () => IptvVod.i.load(again: true),
  ];
  for (final s in steps) {
    try {
      await s().timeout(const Duration(seconds: 4));
    } catch (_) {}
  }
}

/// Once, on a phone already signed out before signing out took the teams too (3.44): its old teams go, as a guest
/// has none (the owner, 2026-12-22: Your Teams still on Home after updating).
Future<void> tidyGuest() async {
  final p = await SharedPreferences.getInstance();
  if (p.getBool('guest_tidy_1') ?? false) return;
  await Account.i.load();
  await p.setBool('guest_tidy_1', true);
  if (Account.i.signedIn) return;
  for (final k in _guestless) {
    await p.remove(k);
  }
  await Sports.i.reread();
}
