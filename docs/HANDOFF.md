# Lumen: handoff for the next session

Written 2026-12-07 at the end of a long session, so another Claude (another account, a new chat) can carry on
exactly where this one stopped. Read this first, then the repositories' own `CLAUDE.md` files.

## The owner

- GitHub **Faker-SD**. He writes in **Spanish** and wants every reply in Spanish, in plain words: he is not reading
  code. He sends photos and screen recordings of his TV, iPhone, iPad and PC and asks for changes, usually
  "in all four" (TV, PC, iPad, phone).
- Every report says plainly what was **not tested on his devices** (nothing here runs on his hardware).
- He likes to try a design and keep the earlier one to go back to: keep old looks selectable rather than
  deleting them (see "Sports looks" below).

## The three apps and where they live

| App | Repository | Branch | Code |
|---|---|---|---|
| Lumen TV (Android TV / Fire TV, Java) | `Faker-SD/Lumen-TV` (also reached as `Faker-SD/lumen-tv`) | `main` (also push `player`) | `launcher/src/main/java/app/lumen/tv` |
| Lumen Mobile (Flutter, one IPA for iPhone and iPad) | same repository | `main` | `mobile/lib` |
| Lumen for Windows (Flutter, the "Vesper" codebase) | `Faker-SD/vesper-player`, built as `Faker-SD/LumenWindows` | **`lumen`** | `lib/` |

The Windows repo has its own `CLAUDE.md` with locked rules (read it before touching that repo): never touch
`lib/core/engine.dart`; `lib/core` never imports `screens`/`ui`; files over 500 lines must not grow; anything
leaving the device must be listed in `docs/SECURITY.md`; never push `main` or `preview/launch-prep` without his OK.
Work there goes on the `lumen` branch.

## Releasing (all through GitHub Actions)

Commit as the owner: `git -c user.name=Faker-SD -c user.email=Faker-SD@users.noreply.github.com commit ...`
with the session's attribution trailers. **Never chain a commit after a test run in one command**: run the
tests, read the output, then commit (a failed test blocks a commit).

- **TV**: push `HEAD:player` and `HEAD:main`, then
  `gh workflow run release.yml --ref main -R Faker-SD/lumen-tv -f tag=vX.YY`. Last: **v4.03**.
- **Phone/iPad**: before committing, `rm -rf mobile/ios/Runner/GeneratedPluginRegistrant.*` and
  `git checkout mobile/pubspec.lock`. Push as above, then
  `gh workflow run mobile.yml --ref main -R Faker-SD/lumen-tv -f tag=mobile-vX.YY`. Last: **mobile-v2.08**.
  (A run once failed with no failed step: re-running it worked.)
- **PC**: push `lumen`, then `gh workflow run windows.yml --ref lumen -R Faker-SD/LumenWindows -f tag=win-vX.YY`.
  Its last step "Release on Lumen's page" always fails; expected. Then **relay** it so the app's updater finds it:
  in a clone of `Faker-SD/lumen-tv` on branch **`windows-bin`**, download the release's `.exe`
  (`gh api repos/Faker-SD/LumenWindows/releases/tags/win-vX.YY --jq '.assets[]|select(.name|endswith(".exe"))|"\(.id) \(.size)"'`,
  then `gh api -H "Accept: application/octet-stream" repos/Faker-SD/LumenWindows/releases/assets/<id> > Lumen-Setup.exe`,
  retrying until the size matches), write `lumen-windows.json` as
  `{version, notes, windows:{url:"https://github.com/Faker-SD/lumen-tv/releases/download/windows/Lumen-Setup.exe", sha256, size}}`,
  commit "Lumen for Windows X.YY" and push. Last relayed: **2.63**.
  Use `gh api` (REST), not `gh release list`.

## Checking work locally

- Flutter is not on the PATH by default in a fresh machine: install Flutter stable, then
  `flutter analyze lib/` and `flutter test` in `mobile/` (and in the Windows repo).
  - Phone: all tests pass (`test/multi_test.dart`, `sports_look_test.dart`, `live_look_test.dart`, …).
  - PC: analyze baseline is "10 issues found" (infos only). Useful tests:
    `sports_board_test home_sports_test match_page_test game_tv_test match_box_page_test watch_streams_page_test addon_multi_test link_kind_test`.
    Some fail before and after any change because of the sqlite environment
    (`channel_edit`, `pair`, `click`, `channel_ui`, `watch_home`, `tv`, one in `watch_popout_window`, two in `watch_player`).
- TV has no automated tests: compile-check with `ANDROID_JAR=/path/to/android.jar bash tools/dev/check.sh`
  (any Android platform `android.jar`, API 34–36). It prints `classes: N` when it compiles.
- TV strings: add a tuple at the top of `S = {` in `tools/dev/add_strings.py` (English, Spanish, Portuguese,
  German), then `cd launcher && python3 -I ../tools/dev/add_strings.py src/main/res`. It never overwrites a
  key that exists; edit those in the XML.

## Rules that always hold

- Never use or test with the owner's real IPTV provider login, never write the provider's hostname anywhere,
  never put raw error text on a screen or in a log (it can hold a link with a password).
- Passwords only in the Keychain / Android keystore. Never read or use the Supabase service_role key.
- Never enter passwords, tokens or API keys into web forms; don't create repositories.
- Ask before adding any dependency.
- VPN: Lumen names and recommends none. The Sports VPN key only opens the app the owner picked (TV) or runs his
  own Shortcuts (phone). The Windows rules forbid VPN settings there.
- His Stremio add-on "Sports Streams" has a personal configuration code in its install link: treat it as a
  password, never repeat or store it.

## What was built lately (so the next changes fit)

### Sports (phone/iPad) — three looks, all kept

Chosen in Sports → the settings key (sliders icon) → **Look**; remembered in `board_look`:
- **Live cards** (default): every game a card, each side's colour across the top, a little court/field drawn by
  sport, WATCH LIVE. `mobile/lib/sports_board_cards.dart`.
- **Featured**: the game that matters large at the top (a followed team's game stays; else the live ones by
  weight, by turns every 12 s), the rest as cards, list/grid. `mobile/lib/sports_board_look.dart`.
- **Board**: the earlier look, restored from mobile-v2.02. `mobile/lib/sports_board_classic.dart`.
`mobile/lib/sports_board.dart` holds the page, the settings sheet (`_options`) and the tables.
"My Sports" was removed everywhere; a followed team's games come first in All Events.

### Live TV (phone/iPad)

Countries / Categories / Favorites tabs, country cards with round flags and "See all", topic pills, the
channels as lines (`ChannelLine`) or cards (`ChannelCard`, the grid), sort by quality. `mobile/lib/live_look.dart`
and `mobile/lib/livetv.dart`. Texts are in English like the rest of the app (his pictures were in Spanish).

### Multi (several games at once)

On all four. Phone `mobile/lib/multi.dart`; TV `MultiActivity.java`; PC `lib/screens/addon_multi*.dart`.
Other sources per tile, no duplicate game, edges orange only on the one with the sound and hidden after 3 s,
add-on sources under 1 Mbps passed over when picking (those showed the add-on's "Stream Interrupted" picture),
a stream closed before another opens (add-ons allow few connections at once). PC: right click a tile →
"Its own window" for a second monitor. TV keeps the screen on in Multi.

### Other recent work

- "Are you still watching?": on by default after one episode that started by itself; Settings → Movies.
- Continue watching keeps a series whose episode was finished in the credits ("Up next").
- TV Movies: Settings → Movies → **Movies rows** (switch and ▲▼ for each row); a new add-on catalog comes in
  hidden; with the phone's layout synced, only the phone's rows show; Sync from the phone resets the TV's own.
- Phone VPN key: VPN on / VPN off shortcuts by turns, green after "VPN on" (iOS can't tell an app whether a VPN
  is connected; tested on his iPhone, the interfaces look the same either way).
- Phone start: Live TV lists, My list and Continue watching load at once; add-ons fill in as they answer.

## Open ends

- Live TV grid cards show the channel logo, not the teams' crests (the list has no such pictures).
- Sports cards don't show possession or player stats (the scoreboard used doesn't give them; the game page does).
- The app is in English; his mockups are in Spanish. Translating the app would be its own job.
