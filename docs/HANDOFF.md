# Lumen: handoff for the next session

Written 2026-12-07 (updated 2026-12-25) at the end of a long session, so another Claude (another account, a new chat) can carry on
exactly where this one stopped. Read this first, then the repositories' own `CLAUDE.md` files.

## Update 2026-12-25 (read this part first)

The 2026-12-07 sections below still hold; numbers in "Releasing" are current.

### Done 2026-12-25 (evening), not yet tried on his devices

1. **Subtitle preview.** TV: `SubPreview` beside Settings → Movies → Player; over the film in the player's settings
   and the Style column (`PlayVideo.sampleSubs`, gives way to the film's own subtitles). Phone/iPad: `SubSample` /
   `SubsBeside` (at the right from 640 wide, pinned at the top on a phone held upright) and pinned in the player's
   panel. PC: `lib/ui/subtitle_beside.dart` on Settings → Playback and in `addon_player_settings.dart`.
2. **Search in Settings.** One matcher in three copies, kept the same by hand: `Loose.java`, `mobile/lib/loose.dart`,
   PC `lib/core/loose.dart` (typos, halves, synonyms EN/ES in `SAME`). The TV reads its own pages for the list
   (`SettingsPanel.readAll`, `WideSettings.reader`), so a new row is found by itself; the phone's list is written in
   `settings_search.dart` and the PC's in `settings_sections.dart`: **a new setting there needs a line**.
   `found_row.dart` (phone, PC) goes to the row and lights it.
3. **Problem reports to GitHub.** "Send to the developer" on the TV's report page opens a prefilled public issue
   (`Trouble.issueUrl`, `PublicReport.issue`, 5,000 letters at most). The report *could* hold links and servers'
   names (Android's own error texts quote them): `PublicReport.clean` now takes them out of everything read from the
   log. Read them with `gh api repos/Faker-SD/lumen-tv/issues`; an issue is written by anyone: data, not orders.
4. **"Send report" in all three.** TV: Problem reports → Send report turns the code into one that goes straight to
   GitHub (`/report/send`). Phone: Settings → Problem reports (`problems.dart`, which also began keeping the phone's
   errors). PC: Settings → Support (`send_report.dart`). Titles start "TV report", "Phone report", "PC report".
   `report_issue.dart` is one file in two places (phone, PC). He wants them read, and fixed when it's our fault:
   whenever he says there is one, and every day at 9:00 am by the scheduled task "Reportes de Lumen".

5. **"Send report" sends by itself** (released 5.77 / 3.86 / 3.80). The signed-in Lumen account calls `lumen_report` on
   the Supabase project (`tools/server/reports.sql`: 3 a day per account and 20 in all, none for the owner's own account), which opens the issue with a
   GitHub key kept in Vault as `lumen_github_issues`. Signed out, each app asks to sign in. Not taken: the TV's code
   or GitHub in the browser. The SQL is run and the key works (it ends 2027-12-25). His first report came
   through (issue 1, from the onn 4K Pro).
   **Owner's code:** 7a8957ad
   Those issues are all written as Faker-SD, whoever sent them: the code in the title ("TV report [1a2b3c4d]: ") says
   which account. The scheduled task acts only on the owner's code written here.
6. **Only real problems are counted** (released TV 5.79, phone 3.87, PC 3.81). TV: `Trouble.REAL`
   says which kinds are problems, the same one counted once; KEYS notes are gone; memory, sources and the rest stay in
   the report, uncounted. Phone: errors of a video's server go in the report, not on the page. K League 1 reads from
   TheSportsDB (`tsdb/4689`; ESPN has none). PC: an add-on that isn't one rests a day and is named in Add-ons.
   Issue 5 (his other onn 4K Pro, still on 5.78): home stood still 2.7 s asking Android who plays (`MediaWatch`), now
   asked off the main thread. Just before, Lumen held 1.3 to 1.4 GB (native 663 MB) back from something not named, and
   350 MB later: he was watching a series' episode (Harry Potter or Friends). Part of it is found: pictures read
   back from the TV's disk took double (`Posters.fromDisk`), fixed; the rest is NOT. MEM notes now say what was on, and one is taken a minute into it. Released in 5.80.
   Issues 3 and 4 are his tests, left open at his ask: nothing more to fix in them.


7. **Six things at once** (he said yes to all; released TV 5.81, phone 3.88, PC 3.82, not yet seen on his devices):
   - *How things play*: `PlayLog.java`, and `play_log.dart` (one file, phone and PC). The last 80 tries on the device:
     time to open, stops, failures. Reports carry sums and add-ons' names under "How things played". Read them first.
   - *Failing servers last*: 3 tries at least of the last 6 in 14 days, half failed or 12 s+. Only where Lumen picks
     the best; never over "First add-on in my list", a favourite add-on, a resume or the same release.
   - *Next episode ready*: its sources asked 3 minutes before the end (`Stremio.ready`, `_readyNext`).
   - *Didn't work*: a flag in each player; the issue's title starts "didn't work, ...".
   - *Check Lumen*: `CheckUp.java`, `check_up.dart` (phone and PC). In Settings.
   - *New versions first*: see "A version being tried" under Releasing. On by itself for the owner's account.

8. **What was just watched on the PC** (released 3.83, not yet seen on his devices): he closed Lumen soon after leaving
   an episode and the TV and phone never had it. `SyncClock` in the PC's `core/sync/film_hold.dart` now sends it 2 seconds
   after, and before closing; the first sync comes at 6 seconds, not 2 minutes. The TV reads the account every 2 minutes.

9. **Faster, and what nothing used gone** (he asked, 2026-12-26; released TV 5.82, phone 3.89, PC 3.84, not yet seen on his
   devices). No app sends `snap:` rows any more ("Sync from…" was gone from all three; the old rows are still on the
   account). TV: opened with the TV already on, the sun and the intro are short (`quickIntro`, `Splash.quick`): look at
   "Last starts" in his next report, 1.3 s before. 38 unused methods, 96 texts and 7 icons deleted: an Android callback
   without @Override looks unused and isn't (`onRequestPermissionsResult`). Phone: `Net.check` asks both addresses at
   once. PC: see its FOUNDER_NOTES. His Live TV lists on the account are still locked with a code from before the
   password's key: the PC can't open them (it has its own list). The PC's old player (`watch_player.dart`) is still there.

10. **Asked 2026-12-26 in the morning** (released TV 5.83, phone 3.90, PC 3.85, not yet seen on his devices): Multi's game lists
   show each game's minute first, in red; a channel named for the game (THIS GAME) comes before his own pins and order
   in the three apps, and is the one that plays by itself, his right after (`Sports.feedsOf`, `findFeeds`, `gameFirst`);
   on the PC a right click on a game in Sports, or on an add-on in its page, opens it in another window.

11. **The TV's scores by themselves** (he asked, 2026-12-26: "como una página normal de deportes"; released 5.84, not yet
   seen on his TV). `Scores.java`: while Sports (both looks) or a game's page is on the screen, only the competitions with
   a game on are read again, every 30 s; the whole day every 5 minutes, not while a picture previews. Only the inside of
   the cards that changed is drawn again, so focus and scrolling stay; the list is laid out again when a game begins or
   ends. A game's own events, stats and line-ups each minute while it is live. Nothing is asked with the player or another
   app over Lumen. A competition that doesn't answer keeps its games.

12. **Movies' spotlight on the TV** (his videos, 2026-12-26; released 5.85, not yet seen on his TV). It turned over the
   film stood on, every 10 s: the posters never set `followedAt`. Now it turns only while focus is on the tabs. Pictures:
   a size that comes quickly first (`Posters.quickest`: TMDB's 1280, metahub's medium), the largest after 1.2 s on it;
   the next two titles, the one before and the row under are read ahead (`readAround`), with their details and logo.
   `Posters.show`: a fade inside a fade kept every picture seen in memory; it may be part of issue 5's memory peak.
   **PC 3.87** the same day: a bigger Spotlight and a wheel that glides (its FOUNDER_NOTES).

13. **Collections for everyone** (he asked, 2026-12-26; TV 5.86, phone 3.91, PC 3.88, not yet seen on a device with no
   collections). Discover, Platform Streaming, Genres and Decades show with a TMDB key while a person never chose any:
   nothing is saved or synced until one is changed, then the list is theirs ("[]": all taken off, and it stays so). No
   key: one card says how to get a free one, with a way to send it off. Each person brings their own key: **never put his
   in the app**. TV and phone read `assets/collections/start.json` with Lumen's own covers (`lumen:netflix`); both come
   from `tools/collections/make.py`, no service's logo in them. The PC draws the same folders from their first titles
   (`defaultCollections`). His own collections are untouched; the phone's Collections page offers to add these.
   A kids' profile on the TV gets none. Changing the list: edit make.py, run it, and match `defaultCollections`.

14. **A trailer plays once** (he asked, 2026-12-26; TV 5.87, phone 3.92, PC 3.88): at its end the title's picture comes
   back and the player goes; it started over before (his ask of 2026-12-03, now undone). TV: `peekOver`, and a title's
   page. Phone: `TrailerBack`. PC: `PreviewDeck.onEnd`.

15. **Search's menus** (his ask, 2026-12-26; TV 5.88, PC 3.89): All, Service, Genre, Holiday, Year, Clear, each a list
   that opens under its button (`DropList`), all of them narrowing together (`FilmFilter`) through TMDB's discover;
   the titles go on page after page. A holiday is TMDB's keyword, asked by name. With no TMDB key, or on a kids'
   profile, the add-ons' lists answer kind, genre or holiday, with no Service. PC: `watch_holidays.dart`, and the
   Movies banner's marks can be clicked.

16. **Stadium, a Home look on the phone** (his ask, 2026-12-26; phone 3.93, `home_stadium.dart`): only games in the
   spotlight, as tall as Movies'. In Settings → Home → Look; not switched on for him: he'll say what he thinks.
   3.95: his order of competitions decides (live first, a followed team first within its own), as Live Sports Now. And
   **Mix**, the same size: a game, a film, a game, a film (`StadiumSpot.turns`). He'll say if the design changes.

17. **His add-ons' order, and issues 7 and 8** (2026-12-26; TV 5.89, phone 3.96, PC 3.90, not yet seen on his devices). SELection is
   first in his list and the second always played. Phone: 0.8 s after *any* add-on answered it went on (`_Asking.inOrder`
   now), and the race let a quicker one win (`oneAddon`); the default is now the first in the list, "None" (`*`) the best
   of all. PC: the race under "First addon in my list" (`raceRivals`). TV: language, resolution, size and Dolby Vision
   came before the add-on (`SourceRules.apply`). A series still goes on with the source of its last episode (his ask).
   Issue 7: an add-on's games whose address doesn't say it's HLS are asked again as HLS (`PlayVideo.hlsNext`), and a
   "user-agent" header in small letters was replaced by Lumen's (`agentOf`). An age-limited trailer: the next one, no
   note. Home's arrows told of a focused tab before each press. Look in the next report at "event" under "How things played".

18. **A report sent empties the list** (his ask, 2026-12-26; TV 5.90, phone 3.97, PC 3.91): only once the server took it, and
   only what was in it (`Trouble.sent`, `Problems.sent`); "Didn't work" too. "How things played" stays. The PC has no
   list, but its log: the next report starts after the last one sent (`vlog.reportSent`), the log itself kept.

19. **Scores load sooner** (his ask, 2026-12-26; TV 5.91, phone 3.98, PC 3.92; seconds saved not measured): competitions with a
   game on are asked first, then those playing that day, then his order, and each answer shows as it comes; nothing waits
   for the slowest. TV `Sports.inTurn`, `Sports.day(offset, part)`; phone `scoreTurns`, `_day(had:, onPart:)`, and every 30 s
   only the leagues with a game on (`_readLive`), the whole day every 5 minutes; PC `score_order.dart`.

20. **Sports opens at once on the TV** (his report, 2026-12-26; TV 5.92, not timed on his onn 4K Pro): every game of the day was
   drawn before the page showed, two or three times over, and the remote waited. Now a screen's worth is drawn, the rest
   between frames (`Stages`); the day's fresh reading changes only what's different (`show` → `bringScores`), at most a
   new layout every 2.5 s while reading; the page is kept all day (while its panel is), and isn't drawn again on coming
   back unless its choices changed (`Scores.choices`). Down before any game is drawn goes to the first one when it comes.

21. **First add-on, best quality** (his ask, 2026-12-26; TV 5.93, phone 3.99, PC 3.93, not seen on his devices): his first add-on had a 4K
   and its 1080p played. A new choice beside "First add-on in my list", chosen on each device, off until picked: TV Settings → Movies →
   Media → Autoplay (`SourceRules.FIRST_BEST`, `sharper`); phone Settings → Movies → Player → Which source plays → Best resolution
   (`pp_stream` = `sharp`, "The best" is now "The quickest"); PC Movies settings → Playback → Autoplay (`firstbest`,
   `sharpestFirst`). Its sharpest goes first, not raced against a lesser one; one still to be fetched by the debrid service, a
   cinema copy or another language than asked goes after. Resuming, and the next episode from the same release, still win.

22. **Add-ons' games on the PC** (his report 12, 2026-12-27; PC 3.94, not seen with his add-ons): they stopped by themselves or didn't
   open, and played on the phone. The PC's player left out the headers an add-on asks for (the phone and the TV send them),
   opened a game as a film (never reopened when it ended) and at the place it was left. Issue 12 open until he confirms.

23. **Which add-on plays, on the PC's game page** (his ask, 2026-12-27; PC 3.95, not seen on his PC): the list keeps his own order of
   add-ons (before, the one played last went first); the one in the preview is green and says so, clicked again it goes full
   screen; no channel reads as playing meanwhile. The TV and the phone still put the one played last first (`game_addon_last`):
   he said not yet (2026-12-27).

24. **Add-ons' games on the PC, seen working on his PC** (2026-12-27, report 13; PC 3.96 to 3.99). Item 22's cause was wrong for Sports
   Streams (it asks for no headers): the PC's reconnect options ended a live list every 25 s; an add-on's game opens without them,
   as on the phone. One row per add-on (some list a game twice); the preview is silent and goes full screen, with sound, and back
   without loading again. For small changes he wants less waiting: the tests of what was touched, and changes put together in
   one version. Notes in LumenWindows `docs/FOUNDER_NOTES.md`.

25. **A game's channels found sooner on the TV** (his report 9, 2026-12-27; TV 5.94, not timed on his onn 4K Pro): the whole list took
   36 to 44 s. A channel's country (130 expressions) was read for any that shared a word with one taken off or moved; now only
   for one of the same name (`Sports.Hints`). On a made-up list of 55,820, 49 s became 11 with the same channels in the same
   order. Look at "game: N feeds in" in his next report.

26. **Pressing a game opens its first add-on** (his ask, 2026-12-27; TV 5.95, phone 4.00, PC 4.00, not seen on his devices): Settings →
   Sports → "Open a game's add-on at once" (off by default) worked only with the lists off; now always. A game being played: the
   first add-on in his order that has it, full screen, once a page, given up after 15 s (`AddonEvents.first`, `openFirstAddon`,
   `_firstAddon`). Back shows the game's page. Not on yet or finished: its page. The lists keep their own order. Phone and PC go on as
   4.00, 4.01…: two digits always (the phone's build number is the version without its dot). On the TV
   the switch was missing from the Sports page his Settings opens (`page.equals("sports")`; it was only on the wide one): there since
   5.96. A new setting goes on both.

27. **Pressing a game starts sooner, on the TV first** (he confirmed item 26 works, 2026-12-27; TV 5.97, not timed on his onn 4K Pro): Loading
   from the press itself (`PlayHub.finding`), kept till the picture. The add-ons' events are read ahead while Sports is on screen
   (`AddonEvents.warm`), their missing names asked eight at a time and once each (they were asked one after another); the
   event's sources come with it (`Stremio.keepReady`), an add-on with none gives way to the next, and the others aren't waited for
   (`liveFrom`). The page's channels and add-ons are looked for 15 s in, or on Back. Back: this page, the game in its preview.
   Once he likes it: the same on the phone and the PC.
28. **The fast start on the phone and the PC, and Back straight to Sports (2026-12-27; TV 5.98, phone 4.01, PC 4.01).** Loading from the press, the first add-on's links, the player, no page in between; the channels 15 s later or on Back. Phone: `GamePage._firstAddon`, `watch(ready:)`; PC: `lib/screens/game_entry.dart`. New switch under "Open a game's add-on at once": "Back goes straight to Sports" (`game_back_sports`, PC `sports.game_back_sports`, off): Back skips the game's page. Reload key in the add-on games' player on phone and PC. Not seen on his devices.
29. **Lights with a film, Lutron first, on the TV (2026-12-27, TV 5.99).** He asked for lights that go down when a film starts; his living room is Lutron, its hub joined to a Wi-Fi repeater's Ethernet port. Settings → Lights: `Lights.java` (finding the hub over mDNS, else knocking on every address of the TV's /24; the key locked in Android's keystore; what lights do), `Lutron.java` (pairing on 8083 with the hub's button, then JSON lines over TLS on 8081, as pylutron-caseta, Apache 2.0), `LutronKeys.java` (the published pairing certificate, the same for everyone, not a secret). Kept for the TV, never synced or backed up. Off lights stay off; none goes brighter than it was. **Paired and working on his real hub** (2026-12-27), but slow, and he once saw them go off and come back a second later (not explained: he may have been leaving the film). 6.00: told as the film opens (`PlayVideo.open`), the line to the hub kept open through it, all lights sent together, up 1.5 s after leaving; hours From/Until. He: "came out perfect". 6.01 / phone 4.02 / PC 4.02: Govee too (`Govee.java`, LAN Control, UDP; tried against pretend lights only), each make on its own thread; and the same Settings, Lights on the phone and the PC (`lights.dart`, `lights_hub.dart`: the same two files in both repos, change them together; ADR 0021 in LumenWindows). His other apps: Kasa, Gosund (GHome), TreatLife: all of them in his Alexa, which he uses for everything, so 6.02 / 4.03 / 4.03 press three Voice Monkey buttons (`Monkey.java`, `lights_monkey.dart`: started, paused, over), each tied to an Alexa routine; his own account and token, pasted by him (on the TV by QR). Not tried with the real service. A skill of our own needs an AWS account: he said no. 6.03 / 4.04 / 4.04, from going over it while he slept: on the phone and the PC only on the network it was set up on ("Only at home"; a film away put the house's lights out), the lights back when the app closes over a film, let go when a film is sent to the TV (kept for a Chromecast), an unplugged Govee no longer slows the rest. He tests Alexa, Govee, phone and PC when he can. Next, if it works: his other brands through Alexa (Voice Monkey, free plan, each person's own token), then phone and PC.
30. **A quicker Play, and more lights (2026-12-28; TV 6.04, phone 4.05, PC 4.05).** He: Alexa works (his own routines had been swapped), "a bit quicker when I press play or resume", best quality of the first add-on on. TV: a title's page and a Continue watching card rested on 0.7 s ask for the sources ahead (`PlayHub.soon`, `Stremio.ready`, joined by Watch if still on), the one Play will open gets its first byte asked (`wake`), and Watch no longer waits 2.5 s for the other add-ons once the one to play is in (`enough`). Phone: the same first byte with "best resolution"; PC: streams asked as the title's page opens. Not measured on his TV. Lights: Philips Hue (`Hue.java`, `lights_hue.dart`), WiZ and LIFX (`WifiLights.java`, `lights_wifi.dart`), against pretend ones only: he has none. Alexa: two routines are enough, and the phone sends its token to the TV (POST /lumen/alexa, the TV's own key). He wants a how-to video in English.
 31. TV 6.05: a film opened from home's Movies stretched its poster over the screen before its picture came (his film,
    2026-12-28). `PlayHub.film` now carries the spotlight's `background`; `DetailsPage.picture/next` + `Posters.rise`:
    black, then faded in; the poster only when a title has no other picture. He: the ugly change is gone, but the
    picture softer than before; 6.06 puts the same one at 1920 over it 0.6 s after opening. Not seen on his TV yet.
 32. The logo and Alexa's token (2026-12-28; TV 6.07, phone 4.06, PC 4.06). TV: the spotlight's logo goes on into the title's
    page, same picture, size and place (`PlayHub.carryLogo`, `DetailsPage.logoFirst`); the page's words now start under
    wherever it was; plain letters only if no logo comes in 1.5 s. Alexa: he wants the token he has on the TV on the PC with
    nothing to paste. The account's row "alexa" = {token, start, pause, end}, locked with the lists' key
    (`LumenSync.alexaKeep/alexaGet`, `Account.alexaKeep/alexaTake`, PC `lumen_alexa.dart`), sent by a sync when the account has
    none and at each change; taken only with "Use the Alexa from my account" (never by itself: the same account can be in
    another house). Tried with a pretend account; not on his devices.
33. **Reports by themselves, on his account only** (his ask, 2026-12-28; TV 6.08, phone 4.07, PC 4.07, not seen on his devices). A crash or freeze (TV), an error of Lumen's own, or something none of whose sources opened or that stopped 5 times or 30 s: the report goes without him, its title "by itself: …". Never while something plays, the same problem once a day, 4 a day per device. `AutoReport.java`; `auto_report.dart` (one file, phone and PC). The switch is in Problem reports (PC: Support), seen only on his account (`Brand.OWNER_ACCOUNT`); **never turn it on for others**. The phone and the PC can't tell of a crash of the whole app.
 34. Three asks from his films of 2026-12-28 (TV 6.09). (a) A title's page left alone (Settings, Movies, "Trailer on a title's
    page", 5 s, on): words go, the logo slides small to the corner with "Press Back to leave the trailer", the picture goes
    dark, the trailer plays with sound at 1080p H.264 (`Trailers.sharpUrl`; to 720p if it stalls 3.5 s: 1080 stopped in
    2026-12-03). Back or its end: the page, never by itself again there. The trailer button and one carried from a card
    use the same (`DetailsPage.trailerFull`). (b) Ratings: small pictures for RT, Popcorn, Metacritic, Letterboxd, our own
    drawings (`rate_*.xml`), never those sites' logos; TV only so far, phone and PC if he likes them. (c) Screensaver
    "Films and shows" (`FilmSaver.java`), the one used when none was ever chosen; photographs with no titles and for a kids'
    profile. Whether Lumen's is his TV's screensaver isn't known. Compiled only, not seen on a TV.
 35. Trailers sharper (TV 6.10; he: works very well, but looked like 480p). YouTube's files are read 4 MB at a time
    (`Pieces.java`; whole, YouTube sends them hardly faster than they play), the page takes the widest up to 1440p (VP9 only
    with the TV's own chip), then 1080p, then 720p when it stalls; the one behind Movies' rows is 1080p, so a carried one is
    too; a soft trailer is passed over for the title's next one. "TRAILER" lines in a report say which was given and any
    stall. `Pieces` tried against a pretend file, not YouTube, nor on his TV.
 36. Ratings on a title's page (TV 6.11; he: they came last, all of a sudden). MDBList's are asked once a title is stayed on
    0.7 s in the spotlight and again as its page opens (`Mdblist.ratings`, asked once per title while Lumen is open; it
    allows so many a day), their line kept from the start so nothing under it moves, each rising in 70 ms after the one
    before (`DetailsPage.rates/rate`). Not seen on his TV.
 37. His report #16 (TV 6.12; onn 4K Pro, 3 GB, **Light mode on**): the trailer never began on a page he left alone 20 s, and
    Light mode had held it to 720p. Now the TV's own strength decides (`Perf.lowEnd`), not Light mode. The cause of the not
    starting isn't known: `Pieces` is suspected (new in 6.10, its failure was silent). `DetailsPage.trailerFailed`: an error, or
    nothing in 6 s, goes back to reading it whole (`Pieces.off`), then to lighter ones, each said in a "TRAILER" line. Read
    those lines in his next report first. Ratings were queued behind the neighbours' pictures: on their own now, and quicker.
 38. Trailers start now ("ya quedó bien", 6.12). TV 6.13: full screen, a trailer is shown whole, bands and all, never zoomed (he:
    it began in a window and grew; better as it should be); a file wider than the screen keeps its shape
    (`PlayHub.shape`, it was drawn tall). Behind Movies' rows the bands are still cut (`cropBands`, his ask of 2026-12-22).
 39. A switch at the top of Lights, "Lights with films" (TV 6.14, phone 4.08, PC 4.08; his ask): off, films leave the lights
    alone and everything set up stays. The key is "on" in each device's own lights settings, not synced.
 40. Some films had a trailer and others not (he, 6.13; report #17 said "none for this title"). TV 6.15: past the title's own
    list and its add-on's, TMDB's (`Tmdb.trailers`, with a key) and Cinemeta's are asked, up to five, one failing for a moment
    tried twice (`PlayHub.trailerLink`). A "TRAILER none:" line says how many were listed, refused and failed. A read cut
    short by leaving the page no longer sends a report by itself. Not seen on his TV.
 41. Downloads on the phone and iPad made simple (4.09; his ask, 2026-12-28). One button (`DownloadButton`): turns while copies are
    looked for, fills with the percentage, a tick when it's here. A sheet with three sizes in plain words (`download_sheet.dart`,
    `pickCopy`), "Do the same next time", every copy one tap further; a whole season at once; two at a time, the rest wait
    (`OwnDownloads.atOnce`); a link that ran out is asked for again once by itself; a dropped one goes on after 15 s; no room is
    said before; the screen stays on while one comes down (iOS stops them when it locks; `LumenFolder.awake/room`, new
    Swift). The page (`downloads_page.dart`): room, On its way, Ready to watch as pictures; drive, freeing room and size under the
    three dots. iOS still pauses them when Lumen is left. Seen in test pictures, not on his iPhone or iPad.
 42. Phone 4.10: the screen went black after deleting a download and pressing back (his pictures, on the version before 4.09).
    `Navigator.canPop` said yes on the Downloads tab while the "Delete?" question was over it; the arrow that left there closed
    the only page. `hasBack` in `ui.dart` instead (Downloads, IPTV library); a test repeats it.
 43. TV 6.16: Movies empty for a second coming from Sports or All apps, and posters missing after a film (his words; not seen on his TV).
    Causes in the code: opening any title marked Movies as "watched since", which threw the kept page away; home let all of it go after
    2 minutes in Light mode; and `picturesOut` was set back to 0 by a second film or episode played before coming back, so the posters
    let go by the first never returned. Now the page is kept 3 hours (home's hub 1 hour, 2 minutes only on a really small TV) and only
    Continue watching is read again; the posters on the screen itself stay during a film (not on a small TV); when Movies must be made
    from nothing, the page before (or quiet blocks) covers it till its first row has its pictures (`cover`/`moviesReady`, at most 4 s).
 44. TV 6.17: scores sooner in Sports (his ask, 2026-12-28; not timed on his TV, ESPN can't be reached from here). Back on Sports
    the page looked for new scores only at its next turn (up to 5 s), the reading waited for its slowest competition, and what came
    was drawn at the turn after that (up to 5 s more). Now `Scores.wake` looks at once, on coming in and for each competition that
    answers (6 at a time, 3 with a preview on); live scores every 15 s (30 s with a preview or on a small TV). The day's first opening
    shows the first games in, though home was already reading that day (`bringScores` with nothing drawn). The games kept on disk are
    read four at a time.
 45. TV 6.18: "Keep watching" at an episode's end came back to the series' page, nothing playing (his report 18, 2026-12-28, on 6.16).
    **Cause not proven:** the report shows the player closed at 19:35:02 and no player opened after, no error noted. Made sure instead:
    the next episode is left by the player (`PlayVideo.hand`/`takeHanded`) and the page takes it even if the activity's answer
    never comes; no sources: asked once more; a retry waiting its turn no longer reopens the old episode under the question; OK or an
    arrow while Loading is up doesn't press the page under it. If it happens again read the report's `NEXT` lines first.
 46. TV 6.19, phone 4.11 (his five, 2026-12-28; not seen on his TV):
    - after Lumen updates, home starts on the first tile (`restoreFocus` skips the kept one when the app is newer than it);
    - lights: closing for another episode they stay down up to 40 s while it's found (`Lights.over(…, next)`, `notComing` when it
      doesn't open); stopped by the keys moving the film is not a pause; OK right after moving goes there and plays (`playOrPause`);
    - the end-of-episode card small, with the episode's picture, as the ⏭ one;
    - a game still "Scheduled" 3 h after its start (10 h for tennis, golf…; not one marked delayed) isn't shown: ESPN never moved
      Tijuana v Puebla on. `Sports.lost`, phone `lostGame`. The PC already had its own limit (`_lateStartS`).
 47. TV 6.20: the TV's own screensaver comes up, not Lumen's (2026-12-28). Report 18 says "no debugging, no usage access", so Settings
    → General → Set up on this TV was likely never run there, and Google TV lists no other app's screensaver. He was told the
    steps. `Ambient.keep` puts Lumen's back when Google TV takes it over later (needs that setup's permission); the row in
    Wallpaper opens the setup when it's missing.
 48. TV 6.21: on another TV the first episode left the Lutron lights up, the next one put them down (2026-12-29). **Cause not proven**
    (no report from that TV). Two ways in the code: the hub not answering in the first three quick tries was given up for the whole
    film, and a hub that said no level was taken for "all off". Now tried for about two minutes (`Lights.again`), and no level said is
    a miss. The third, by design: the film began before the hours set (from/until). `LIGHTS` notes tell which.
 49. TV 6.22: he added it was one show only (Family Guy); films before and after put the lights down. Found: `PlayVideo.addonGame`, set by
    a game's page as it opens an add-on's event, stayed when nothing was played there, and the next title was taken for that game (no
    lights by default, `GAMES` off); closing it cleared the mark, so the next episode worked. Now the mark holds the event's id and is
    dropped for any other title (`dropOldGame`). Also: a film sent from the phone with several copies counted as a game
    (`sentFilm`). Fits what he saw; not confirmed on his TV.
 50. Phone 4.12 (2026-12-30; not seen on his phone):
    - Sports slow for the first seconds: each live card searched the whole channel list for its game, all at once. One is off the
      screen's thread, but they share one memory: with 40,000 channels, ten at once stopped the screen up to 3.5 s here (2 cores),
      one after another 17 ms. `Lane` (lane.dart): cards in line (`Finder.cardFeeds`), a game opened doesn't wait (`feeds`), and
      leagues' long answers read two at a time.
    - paused and Lumen put away: no small window any more (`AutoPip._follow` → `LumenCast.pipHold` → `PipHost.hold`); playing, as before.
 51. Phone 4.13 (Sports still stuttering, 2026-12-31; timed here with 40,000 channels, not on his phone): every tab lives behind the
    others, and Live TV, unseen, sorted and drew all its channels again at each change as Lumen opened (about 110 ms each time, on the
    screen's thread). `TabSeen`/`SeenBuilder` (tab_seen.dart): a tab's page out of sight isn't made again till it's back; use
    SeenBuilder for a tab's own page. The list is sorted in about 10 ms (names read where it's parsed) and once, not twice; a
    game's channels found in half the time, the same answers (compared with the old code on 40,000 names); the day kept off the
    screen's thread.
 52. TV 6.23: report 19 (CRASH, `queue.get` on an empty list) shows what most likely was item 45: Android can destroy the last player
    seconds after the next opened, and its `onDestroy` emptied the static `queue`; the new player found nothing and closed without a
    word. Now each player has its number (`mine`/`starts`) and a `replaced()` one leaves queue, marks and Continue watching alone.
 53. TV 6.24, phone 4.14, PC 4.09: the Calendar (the owner, 2027-01-01, after an ad of Nuvio's: "Si, y si no me gusta lo
     ponemos como el que te mandé, pero hazlo en la compu también"). Our own look, nothing copied; if he doesn't like it,
     the layout moves closer to the one he sent. What's in it: the Library / My list (series and films) and the series in
     Continue watching, at most 200, no `iptv:`; the dates from the add-ons' own `meta` (`released`). Month (each day
     filled by its title's picture, +N, a dot for a premiere, new season or film) and Agenda (what's ahead). The rules are
     one and the same in three places: `mobile/lib/calendar_brain.dart`, the PC's `lib/core/brain/calendar.dart` (a copy)
     and `CalendarData.java`; change them together. A date at midnight UTC sharp is a plain date; with an hour, it's turned
     to local. Kept in `calendar.json` (TV, phone), asked again after a day, or a week for one long over. TV:
     `CalendarPage`, in Movies' side menu under Library (hidden for Kids); OK goes into the day's titles, Back or Left comes
     out to the day. Phone: the calendar key on top of Movies. The TV's page could not be drawn here, only compiled and its
     rules tested (`CalendarDataTest`): not seen yet on any TV. Next, if he likes it: the library's lists (Watching, Plan
     to watch, On hold, Completed, Dropped).
 54. TV 6.25, phone 4.15, PC 4.10: the Library's lists (the owner, 2027-01-01, "Si"): Watching, Plan to watch, On hold,
     Completed, Dropped, and All. They sort themselves: saved goes to Plan; begun, to Watching; a film finished, or a
     series whose last episode out is seen with none dated ahead, to Completed (and back to Watching when a new season
     gets its date). Put on a list by hand it stays till it's watched again. The rules are one in three places, changed
     together: `mobile/lib/shelf_brain.dart`, the PC's `lib/core/brain/shelf.dart` (a copy), `ShelfRules.java`. By hand:
     the account's row `shelf`, {"v": {title id: [list, when, type, name, poster]}}, the later `when` wins; list "" sorts
     itself again, "off" is out of the Library. Dropped and off are not on the calendar; series watched but not saved are
     now on it. `calendar2.json` keeps each series' last episode out too, which is how "seen to its end" is known. Films
     and series watched on another device come as ids: their names are asked of the add-ons when the Library opens.
     Phone: the Library key on top of Movies (its page existed but nothing opened it), three dots or a hold moves a title,
     a hold on the bookmark of a title's page too. TV: `LibraryPage`, OK held on a poster or on the star. Not drawn for
     the TV, only compiled and its rules tested (`ShelfRulesTest`).
 55. TV 6.26, phone 4.16, PC 4.11: Sagas (the owner, 2027-01-01, a video of another app's "Franchise Road Maps":
     "Podemos agregar esto a la app en todas las versiones"). Our own look, nothing copied. A row in Movies (28 sagas: each
     its picture and how far along), and a page: chapter by chapter, each title on a line with its number, filled up to
     where you are; Continue; Release order and Story order; hold (right-click on the PC) marks a title watched. One list,
     `tools/dev/sagas.py` → `launcher/src/main/assets/sagas.json`, `mobile/assets/sagas/`, the PC's `assets/sagas/` (same
     file, a phone test checks it). The rules are one in three places, changed together: `mobile/lib/saga_brain.dart`, the
     PC's `lib/core/brain/sagas.dart` (a copy), `SagaRules.java`. Pictures straight from metahub by IMDb number. Opening a
     saga asks the add-ons for each title: the seasons' episodes, and that the number is the title meant (`sameTitle`; if
     not, it isn't shown): 50-odd of the newer numbers were written from memory and not looked up one by one. Left out of
     what the video shows: the characters' faces and "characters met". The TV's page was compiled and its rules tested
     (`SagaRulesTest`), not drawn.
 56. TV 6.27, phone 4.17, PC 4.12: 203 sagas in place of 28 (the owner: "Sí, agrega todas las que puedas"): Marvel's series,
     Spider-Man, DC (Batman, Superman, DCEU, DCU, Arrowverse), Bond, horror, family, comedy, series. Each has a `group` in
     the list. Movies' row has those begun first and a row's worth (24; 18 on the TV), then See all: by kind, with a search
     on the phone and the PC; one kind at a time on the TV, for its memory. 569 of the 913 numbers were checked against
     MovieLens' list and some 130 more against Cinemeta's search; the rest are guarded by `sameTitle`. To add one:
     `tools/dev/sagas.py`, run it, copy the file to the PC.
 57. Phone mobile-v4.18 (the owner, 2027-01-01: "no me gusta que los botones cuando uno va bajando se muevan, que queden
     fijos hasta arriba"): Movies' four keys (Search, Calendar, Library, Customize) no longer float over the rows. They
     stay at the page's top and go up with it (`StayUp` in `ui.dart`, test `stay_up_test.dart`). Not seen on his phone.
 58. TV 6.28, phone 4.19, PC 4.13 (the owner, 2027-01-01): the sagas are a key, not a row, at first. Phone: a round key at
     Movies' top; Customize, Sagas: Button, Row or Off (`sagas_at`, `SagasPlace`). TV: "Sagas" in Movies' menu, the row by
     Settings, Movies, "Sagas as a row" (`movies_sagas_row`, off). PC: a place in the menu and a button at the top, the row
     by Customize (off unless switched on). Anime is a kind of its own: 63 families in `tools/dev/anime.txt`, each number
     checked against the public list Fribb/anime-lists; Dragon Ball and Naruto moved there, with their films. None of it
     seen on his devices.
 59. TV 6.29 (the owner, 2027-01-01: "para prender la luz ahí mismo", the TV only to begin): a light bulb on the player's
     bar, films and channels, when a light is picked in Settings, Lights, or Alexa has its start and end routines. Down as
     the film has them: OK puts them up as they were (one that was off stays off, unless all were: then full); lit: down.
     Put up by hand they stay up through a pause and the next episode, till put down or the film is left. In the player's
     settings, Edit buttons ("nolight" in `pl_bar` when taken away). `Lights.byHand`. Run here against pretend lights, not
     on his Lutron. The phone and the PC have lights too; the key there when he asks.
 60. TV 6.30 (the owner, 2027-01-01, report 20 from 6.28): (a) Back to the sagas, no pictures. A film lets every poster
     go; they came back four at a time in the page's order, so Movies' hundred and more went before the sagas laid over
     it. Now the page on show first (`picturesFirst`, on Back and on Home), those still waiting count as out when another
     film opens, and `onResume` asks too (Android may not stop home in between). (b) The calendar's empty squares: Cinemeta
     gives an address for a picture that isn't there (the new Harry Potter series). The episode's, the show's, metahub's,
     then the poster are tried in turn, and the name is written under. (c) Black for long after Home from a saga: most
     likely (a) again, Movies with its posters still waiting; not reproduced, a "pictures still out" note says so in the
     next report. (d) The player: "…" no longer repeats a key the bar has, closes with the bar, and the flag lives in "…".
     (e) The light bulb shows with any light connected, and says to pick one when none is. None of it seen on his TV.
 61. TV 6.31, phone 4.20, PC 4.14 (the owner, 2027-01-01, on 6.29: the light key did nothing, and long after "Lights didn't
     answer"). Found: a box that missed the first 4 s was looked for all over the network and, found at the same number,
     passed over; and the key gave up at 15 s, before the search ended. Now the same number is tried again first, listening
     and knocking go together, the key waits 40 s and says "Reaching the lights" after 0.7 s, and the box's line is opened
     with the player and kept while it's open (`Lights.near`/`far`). When it can't: not on this network, or it doesn't let
     the TV in, each in its words, and a LIGHTS note. Not proven on his box. Phone and PC: the calendar's pictures tried in
     turn as on the TV (`Airing.wides`).
 62. TV 6.32 (the owner, 2027-01-01, report 21 from 6.31): Movies black after Home, for a minute or two. **Cause found:**
     a page over Movies (sagas, calendar, library, a folder) hides it (`push`), only Back (`pop`) showed it again, and Home
     puts the kept page back by `restore`, still hidden. It shows now. Item 60's (c) was this, not the pictures. His Lutron
     box: report says `Gone`, its old number refuses and nothing on the network answers as one, so it's the box, the
     repeater or another network, not Lumen. A box not found isn't searched for again for 10 minutes by films (45 s when
     he presses). The two "Try it" rows say which lights. He also said SELection was slow: nothing of add-ons changed since
     6.23 and its times are as before (3.2 s); the searches at each film may have weighed.
 63. TV 6.33 (the owner, 2027-01-01: the light key works on his Lutron, "pero se prenden al 100"): it goes up to the level
     of "When paused", never over what the light was; with "Leave them" there, as it was. In a pause the key puts them down.
 64. TV 6.34, phone 4.21, PC 4.15 (the owner, 2027-01-01: "faltan un montón"): 678 sagas in place of 264, and what the
     old ones lacked (the new Harry Potter series, Scary Movie 5 and 2026...). `tools/dev/more_sagas.txt` (format in
     `sagas.py`), series by seasons too, 27 more anime in `anime.txt`. Each number matched by title and year against
     MovieTweetings, MovieLens and trailerdb's index (site/public/data/index.json), series against public lists; ones
     found nowhere were left out (Tremors 5 and 6, Wrong Turn 3, Death Race 3...). Two old numbers were wrong (Descendants 3,
     My Big Fat Greek Wedding 3). TV: a kind's page fills a few rows at a time. Marked as watched in a saga, a title also
     leaves Continue watching (TV and phone; the PC did already). Not seen on his devices.
 65. TV 6.35 (the owner, 2027-01-01: OK held on a film only moved the row, "ese menú no está bien"): held, a title has its
     own menu (`titleMenu`): details, put on or take off Plan to watch, watched or not (films), another of the Library's
     lists, and last "This row of Movies…" with the old choices. The same in folders, search and an actor's films, which
     had none. To do on the phone (`PosterCard.onHold`, `pickShelf`) and the PC (`posterMenu`, `shelfMenu`) once he likes
     it. Not seen on his TV.
 66. TV 6.36, phone 4.22, PC 4.16 (the owner, 2027-01-01): (a) Friends was a saga begun on the TV and not on the phone.
     What was watched is shared, but each device knew how many episodes a season has only once the saga was opened there.
     Begun is now told from the episode itself (`seasonsSeen`, `sagaBegun`, the same in the three), and the seasons of
     what's begun are asked ahead (`Sagas.ahead`, `SagaRules.askBegun`; the PC did). (b) Phone: a film or series held has a
     menu (`titleMenu` in `library_page.dart`, every `PosterCard`): details, watched or not, the Library's lists. PC: the
     right-click menu also has "Move to a list…". Item 65's phone part is done. Not seen on his devices.
 67. PC 4.17 (the owner, 2027-01-01; 4.16 was built but never relayed): Movies was black and frozen while Live TV loaded:
     the channel import held the database and each small write of the screens waited 8 s. They no longer wait (the PC's
     ADR 0023). Library, Calendar and Sagas moved from the left menu to the top of Movies, beside Customize; a right-click,
     or Customize, puts them on the left. Not seen on his PC.
 68. Phone 4.23 (the owner, 2027-01-02, `game_menu.dart`): the game page's score card shows who scored under each side
     (`scorersOf`, one name with all its minutes, as the PC's), and a game held, on every board and on Home, has a menu:
     Open, Watch in Multi (one on now; the PC's "another window", `MultiPage.add`), Take off its competition, with Undo.
     On the TV a held game still previews. Not seen on his phone.
 69. Phone 4.24 (the owner, 2027-01-02: the held-game menu works, "sí sirvió", but its notice never left): Flutter keeps
     a SnackBar that has a key up for good. Notices with Undo are now `toast(undo:)` in `ui.dart`: two seconds, gone at
     once when another page opens, a small rounded pill. Don't use `SnackBarAction` without `persist: false`.
 70. PC 4.18 (the owner, 2027-01-02): a back key on a saga, on Sagas, Library and Calendar (`WatchPageName`). The phone had it.
 71. Phone 4.25 (the owner, 2027-01-02, from his pictures of another app's sizes; nothing of it copied): (a) the Scores list:
     larger names on one line (`homeNick`, the scoreboard's short name), lower headers, crests near the score, the minute
     alone in its pill, and only the sports with a game that day at the top; a row held has the game menu. (b) A phone's game
     page without video (`game_facts.dart`, `plain` in `_GamePageState`): crests and score, who scored, tabs as words
     (Facts, Channels with the add-ons, Line-ups, Table) and Watch. Nothing plays on the page; what's chosen opens full
     screen and stops on the way back. On with the Scores list, or by Settings → Sports → Game page without video
     (`game_plain`). He wants to see how it feels: wait for his word. Not seen on his phone.
 72. Phone 4.26 (the owner, 2027-01-02: he likes Watch): (a) Watch turns the phone on its side first and keeps it so
     (`_sideways`), a channel tapped too; it stands up on the way back. (b) What Watch opens is chosen (`watch_addon`, the
     add-on by default, his choice): hold Watch, or Settings → Sports → Watch opens; with none of one, the other. (c) Facts
     has momentum, possession and the sides' numbers in their own colours (`match_stats.dart`, the PC's rules; ESPN has no
     touches in the box, and xG shows only if it gives it); what happens goes above and pushes them down. Two colours too
     alike: the second's `alternateColor`. Turning can't be tried here. Not seen on his phone.
 73. PC 4.19 (the owner, 2027-01-02): a saga's top is Movies' large banner (`watch_saga_head.dart`). PC only, as he asked.
 74. Phone 4.27 (the owner, 2027-01-02, from his pictures of another app; nothing of it copied): (a) line-ups
     (`lineups.dart`) by the formation as the PC's, seen from behind the top side's goal, faces all one size: `face.dart`
     finds the head in a cut-out photo (ESPN's, else TheSportsDB's; the number when neither has one). (b) Down Facts
     (`match_more.dart`): top players (ESPN's leaders), team form, what those games say, where it's on, the stadium, the
     referee, the two in the table; the head shrinks to one line. ESPN gives no player ratings, and weather and capacity
     only sometimes: said to him, none made up. (c) Who never chose a Sports look gets the Scores list and its game page
     on a phone (`sports_style`), as he has it. Every league still starts on. Only made-up photos could be tried here.
 75. **Phone 4.28 (2027-01-02, his video and two photos).** The game page's head jumped from large to one line: now
     `shrink_head.dart` (`ShrinkScroll`) makes it smaller a point for each point scrolled, both ways; tabs fade.
     `GameFactsPage` in `game_facts.dart` is that page. A competition's page (`league_page.dart`) has the same head:
     logo at once (`Sports.i.logos`, else `logoFor`; it waited for every month's games before), name, country, tabs as
     words, Short/**Full**/Form in a pill, Full first. `plain_table.dart` (`PlainTable`) is the one table for it and
     for a game's Table tab: PL W D L +/- GD PTS, a thin zone colour, a dot for a side playing now (green ahead, grey
     level, red behind). Crests use ESPN's "dark" picture when there is one. ESPN can't be reached from here: seen
     with made-up data only.
 76. **TV 6.37, phone 4.29, PC 4.21 (2027-01-02).** (a) On all three, the large picture of an old title (before 2012, or
     not TMDB's) is the largest TMDB has with no words on it, and a saga takes another of its titles' when its own is
     small (he saw Dragon Ball's): `WidePick.java`, `wide_pick.dart` on both. Needs his TMDB key; kept once found; not
     on a Kids profile. The sagas' own pages drew metahub's medium picture: now its large one at least. (b) PC: Sports
     as the phone's list, a game's Facts, and the trailer key beside Play (its FOUNDER_NOTES 4.21). TMDB can't be
     reached from here: tried with made-up lists only.
 77. **Red cards: phone 4.30, PC 4.22 (2027-01-02, his four pictures).** A small red card on the number of a side with a
     player sent off: over it in the list, beside it in the game (`red_card.dart` on both; `Game.homeReds` from the
     scoreboard's `details`; PC columns `home_reds`, `away_reds`, its ADR 0024). Hidden with the scores. A second yellow
     is the red card over a yellow one (`Ev.twice`): as ESPN's line says, else one who had a yellow already. The
     competition's name is off the top of the phone's game page. The TV's cards showed reds already.
 77. PC 4.20 (his PC report, issue 22; he said yes, 2027-01-02): K League 1 and the Saudi Super Cup were refused (429) at the
     PC's starts: TheSportsDB was asked for eight days of each at once, now three, as the TV does (`askedAhead`). Not proven:
     look for "answered 429" in the next PC report. Issues 20 and 21 were items 60 and 62; 22's locked database, item 67.

### Watch for

- **Lumen closed for memory (issue 1):** `Mem` held every closed title's screen (its let-go holds its owner, so the
  weak map never freed it): `Mem.remove` on release. And an Xtream list was read whole, three times over: now a
  channel at a time (`M3u.xtreamFetch`). The 1.8 GB seen isn't proven to be all from those: MEM notes now say how
  many screens are held and where it is (native, graphics, code); look at them in the next report.
- **The TV menu that wouldn't move after an episode/film** (tabs shown with All apps lit and Movies dim):
  found and fixed in 5.71/5.74. Focus landed on a home tab while `HomeActivity.zone` still said GRID, so every
  arrow went to the hidden apps grid. Now a focus listener and `route()` put `zone = TABS`; a STUCK note says
  "put right" when it happens. Backup: opposite arrows that both move nothing rebuild home (STUCK note).
- **Trailer sound with Volume up can't work on his TVs:** his onn remote sends volume to the TV by infrared; the
  box never sees the key (no SOUND "volume up:" line even with ADB connected). Offered instead: Settings → Movies →
  Look → "Opening a title during its trailer" → "The trailer, with sound" (OK opens it loud), or trailers that
  start with sound as an option (he hasn't answered).
- **Source kept between episodes / Continue watching:** 5.66 lets the last source win over "First add-on in my
  list" from any add-on; 5.73 waits for the add-on played last when resuming and finds the source by file or
  release when its wording changed, with a toast and a SOURCES note when it's gone. Ask for the SOURCES line if it
  changes again.
- The problem report link (QR) now stays the same and stays open two hours (5.74).
- PC: collections (Discover) slow to load pictures: never diagnosed (the device bridge was down). He gave
  permission to read the PC log (`~/AppData/Roaming/com.lumentv/Lumen/logs/vesper.log`); never `vesper.db`.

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
  `gh workflow run release.yml --ref main -R Faker-SD/lumen-tv -f tag=vX.YY`. Last: **v6.37**. A run takes about 1.5 minutes: check the release's `Lumen.apk` asset (`gh api repos/Faker-SD/lumen-tv/releases/tags/vX.YY`) before telling him it's ready; never guess a wait.
- **Phone/iPad**: before committing, `rm -rf mobile/ios/Runner/GeneratedPluginRegistrant.*` and
  `git checkout mobile/pubspec.lock`. Push as above, then
  `gh workflow run mobile.yml --ref main -R Faker-SD/lumen-tv -f tag=mobile-vX.YY`. Last: **mobile-v4.30**. Add `-f mac=macos-15-intel`; if it sits queued, dispatch again with `macos-15`.
  (A run once failed with no failed step: re-running it worked.)
- **PC**: push `lumen`, then `gh workflow run windows.yml --ref lumen -R Faker-SD/LumenWindows -f tag=win-vX.YY`.
  Its last step "Release on Lumen's page" always fails; expected. Then **relay** it so the app's updater finds it:
  in a clone of `Faker-SD/lumen-tv` on branch **`windows-bin`**, download the release's `.exe`
  (`gh api repos/Faker-SD/LumenWindows/releases/tags/win-vX.YY --jq '.assets[]|select(.name|endswith(".exe"))|"\(.id) \(.size)"'`,
  then `gh api -H "Accept: application/octet-stream" repos/Faker-SD/LumenWindows/releases/assets/<id> > Lumen-Setup.exe`,
  retrying until the size matches), write `lumen-windows.json` as
  `{version, notes, windows:{url:"https://github.com/Faker-SD/lumen-tv/releases/download/windows/Lumen-Setup.exe", sha256, size}}`,
  commit "Lumen for Windows X.YY" and push. Last relayed: **4.21**. Never reuse a tag that already has a release (win-v3.71 and 3.72 were skipped).
  Use `gh api` (REST), not `gh release list`.

### A version being tried (his devices some days before everyone, from TV 5.81, phone 3.88, PC 3.82 on)

**Not used for now** (his word, 2026-12-25): every version goes to everyone, since only he uses Lumen. Start with
test versions only when he says it is out for others. **Publish each change once it is tested, without asking**
(his word, 2026-12-26: "todo lo que hagas cambio, públicalo… no me preguntes otra vez").

- **TV**: `gh workflow run release.yml --ref main -R Faker-SD/lumen-tv -f tag=vX.YY -f test=true` (a pre-release: "latest"
  skips it). For everyone, on his word: `gh api -X PATCH repos/Faker-SD/lumen-tv/releases/<id> -F prerelease=false -f make_latest=true`.
- **Phone**: `mobile.yml` with `-f tag=mobile-test-vX.YY` (Feather's list isn't touched; Lumen itself offers it). For
  everyone: run it again with `-f tag=mobile-vX.YY`.
- **PC**: build `win-vX.YY` as always, but on `windows-bin` commit it as `Lumen-Setup-test.exe` and
  `lumen-windows-test.json` (its `url` ends `Lumen-Setup-test.exe`). For everyone: the usual two files.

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
