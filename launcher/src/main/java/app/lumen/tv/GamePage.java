package app.lumen.tv;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A game's page, the way Vesper shows one: the teams, their badges, the league and a red clock
 * while it's on; under it, where to watch it. Each channel of yours that may carry it is one card,
 * its versions together ("RAW", "FHD", "HD", "SD"), its country, and how sure the match is. A
 * version's button plays it; the player then steps through the others with CH+ / CH-.
 */
final class GamePage {
    private final PlayHub hub;
    private final Sports.Game g;
    private final FrameLayout root;
    /** The corner preview: a source's picture, muted, chosen once; chosen again, it fills the screen. */
    private final FrameLayout box;
    private final android.view.TextureView tex;
    private final TextView cap, state;
    private final android.widget.ProgressBar spin;
    private androidx.media3.exoplayer.ExoPlayer pv;
    private M3u.Channel previewing;
    private static final int PREVIEW_W = 320;
    /** Settings → Live TV: previews with sound (off: muted, as Vesper starts them). */
    /** Settings → Live TV → Sports: the first feed previews by itself as the page opens. */
    static final String AUTO = "game_auto_preview";
    static final String SOUND = "live_preview_sound";
    private final LinearLayout list;
    private android.widget.HorizontalScrollView langScroll;
    private LinearLayout langRow;
    /** Settings: the language chosen last ("" every language). */
    static final String FEED_LANG = "feed_lang";
    private LinearLayout removedBox;
    /** This game in the add-ons' live events (a "Live Sports" add-on), under the channels. */
    private LinearLayout addonBox;
    private List<Sports.Feed> lastGone = new ArrayList<>();
    private LinearLayout others;
    private final TextView note;

    /** Opened from another game's full screen (Down, then a game): its first feed full screen at once. */
    private boolean autoFull;

    GamePage(PlayHub hub, Sports.Game g, boolean full) {
        this(hub, g);
        autoFull = full;
    }

    GamePage(PlayHub hub, Sports.Game g) {
        this.hub = hub;
        this.g = g;
        root = new FrameLayout(hub) {
            @Override
            protected void onWindowVisibilityChanged(int v) {
                super.onWindowVisibilityChanged(v);
                // home left for another app, or the player: the preview lets its decoder go
                if (v != VISIBLE) stopPreview();
            }

            @Override
            protected void onDetachedFromWindow() {
                stopPreview();
                super.onDetachedFromWindow();
            }

            @Override
            protected void onVisibilityChanged(View changed, int v) {
                super.onVisibilityChanged(changed, v);
                // another page over it (a game's highlights, the next game): its preview goes, or each page kept
                // its own player and Lumen ran out of memory (the owner, 2026-12-03)
                if (changed == this && v != VISIBLE) stopPreview();
            }
        };
        // the owner's layout (2026-12-03): the games on now in a strip at the top; the picture with the score
        // beside it, and the game's tabs (Overview, Stats, Events, Line-ups, Table) under it on the left; the
        // channels down the right, one line each
        final ScrollView scroll = hub.scroller();
        channelScroll = scroll;
        LinearLayout col = hub.column(scroll);
        scroll.removeView(col);
        LinearLayout page = new LinearLayout(hub);
        page.setOrientation(LinearLayout.VERTICAL);
        // close to home's bar, for more room (the owner, 2026-12-21)
        page.setPadding(col.getPaddingLeft(), 0, col.getPaddingRight(), 0);
        root.addView(page, PlayHub.match());
        // the strip of games
        android.widget.HorizontalScrollView strip = new Smooth.Horizontal(hub);
        strip.setHorizontalScrollBarEnabled(false);
        strip.setClipToPadding(false);
        strip.setClipChildren(false);
        others = new LinearLayout(hub);
        others.setClipChildren(false);
        // room on the left for the first game's focus ring (it was cut)
        others.setPadding(Ui.dp(8), Ui.dp(3), Ui.dp(40), Ui.dp(4));
        strip.addView(others);
        page.addView(strip, PlayHub.lp(-1, -2, 0, -6, 0, 4));
        LinearLayout two = new LinearLayout(hub);
        page.addView(two, new LinearLayout.LayoutParams(-1, 0, 1f));
        // the left: picture and score, then the tabs and what they show
        LinearLayout left = new LinearLayout(hub);
        left.setOrientation(LinearLayout.VERTICAL);
        LinearLayout top = new LinearLayout(hub);
        box = new FrameLayout(hub);
        box.setBackground(PlayHub.pill(0xFF000000, 14));
        box.setClipToOutline(true);
        tex = new android.view.TextureView(hub);
        box.addView(tex, PlayHub.match());
        // Up from the sources stops on the picture (owner, 2026-11-29): OK there, full screen
        box.setFocusable(true);
        box.setClickable(true);
        // back from full screen with focus nowhere: here, on the picture, not the games' strip
        root.setTag(box);
        box.setOnClickListener(v -> {
            if (previewing != null) watchFrom(previewing, previewOrder);
        });
        box.setOnFocusChangeListener((v, has) -> {
            GradientDrawable ring = new GradientDrawable();
            ring.setCornerRadius(Ui.dpf(14));
            ring.setStroke(Ui.dp(3), has ? PlayHub.ringColor(hub) : 0x00000000);
            box.setForeground(has ? ring : null);
        });
        // black over the last picture while the next preview loads, so Loading reads
        blank = new View(hub);
        blank.setBackgroundColor(0xFF000000);
        box.addView(blank, PlayHub.match());
        LinearLayout over = new LinearLayout(hub);
        over.setOrientation(LinearLayout.VERTICAL);
        over.setGravity(Gravity.CENTER);
        spin = new android.widget.ProgressBar(hub);
        spin.setIndeterminate(true);
        spin.setVisibility(View.GONE);
        over.addView(spin, new LinearLayout.LayoutParams(Ui.dp(28), Ui.dp(28)));
        state = Ui.text(hub, 11.5f, Ui.semibold, PlayHub.INK);
        state.setGravity(Gravity.CENTER);
        state.setText(R.string.game_preview_hint);
        over.addView(state, PlayHub.lp(-2, -2, 12, 8, 12, 0));
        box.addView(over, PlayHub.match());
        LinearLayout pv = new LinearLayout(hub);
        pv.setOrientation(LinearLayout.VERTICAL);
        pv.addView(box, new LinearLayout.LayoutParams(Ui.dp(PREVIEW_W), Ui.dp(PREVIEW_W * 9 / 16)));
        cap = Ui.text(hub, 10.5f, Ui.medium, PlayHub.SOFT);
        cap.setSingleLine(true);
        cap.setEllipsize(TextUtils.TruncateAt.END);
        cap.setText("");
        pv.addView(cap, PlayHub.lp(Ui.dp(PREVIEW_W), -2, 2, 4, 0, 0));
        top.addView(pv);
        View side = scoreSide();
        infoState = g.state;
        scoreCard = new Scores.Card(g, side, x -> scoreSide());
        top.addView(side, PlayHub.lp(0, -2, 14, 0, 0, 0));
        ((LinearLayout.LayoutParams) top.getChildAt(1).getLayoutParams()).weight = 1f;
        left.addView(top);
        // the tabs, and under them what the one picked shows
        tabs = new LinearLayout(hub);
        tabs.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.HorizontalScrollView ts = new Smooth.Horizontal(hub);
        ts.setHorizontalScrollBarEnabled(false);
        ts.setClipToPadding(false);
        ts.setClipChildren(false);
        ts.addView(tabs);
        left.addView(ts, PlayHub.lp(-1, -2, 0, 6, 0, 4));
        ScrollView tabScroll = hub.scroller();
        tabBody = new LinearLayout(hub);
        tabBody.setOrientation(LinearLayout.VERTICAL);
        tabBody.setPadding(Ui.dp(2), 0, Ui.dp(6), Ui.dp(16));
        tabScroll.addView(tabBody, new FrameLayout.LayoutParams(-1, -2));
        // the tab's box ends above the screen's edge, rounded, and scrolls inside (the owner, 2026-12-05: the table
        // ran off the bottom, cut)
        FrameLayout tabBox = new FrameLayout(hub);
        tabBox.setBackground(PlayHub.pill(0x14FFFFFF, 18));
        tabBox.setClipToOutline(true);
        tabBox.setPadding(Ui.dp(10), Ui.dp(10), Ui.dp(10), 0);
        tabBox.addView(tabScroll, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams tbl = new LinearLayout.LayoutParams(-1, 0, 1f);
        tbl.bottomMargin = Ui.dp(18);
        left.addView(tabBox, tbl);
        two.addView(left, new LinearLayout.LayoutParams(0, -1, 1.3f));
        // the right: the channels
        LinearLayout right = new LinearLayout(hub);
        right.setOrientation(LinearLayout.VERTICAL);
        TextView h = Ui.text(hub, 12, Ui.bold, PlayHub.SOFT);
        h.setLetterSpacing(0.16f);
        h.setText(hub.getString(R.string.game_your_channels).toUpperCase(java.util.Locale.getDefault()));
        right.addView(h, PlayHub.lp(-1, -2, 4, 2, 0, 2));
        note = Ui.text(hub, 11, Ui.regular, PlayHub.FAINT);
        note.setText(R.string.home_finding_channel);
        right.addView(note, PlayHub.lp(-1, -2, 4, 0, 0, 8));
        // Sort channels, Recheck, All regions (the owner, 2026-12-05)
        android.widget.HorizontalScrollView toolScroll = new Smooth.Horizontal(hub);
        toolScroll.setHorizontalScrollBarEnabled(false);
        toolScroll.setClipToPadding(false);
        toolScroll.setClipChildren(false);
        LinearLayout tools = new LinearLayout(hub);
        tools.setGravity(Gravity.CENTER_VERTICAL);
        toolScroll.addView(tools);
        tools.addView(tool(hub.getString(R.string.game_sort), this::chooseSort));
        tools.addView(tool(hub.getString(R.string.game_recheck), this::recheck));
        regionButton = tool(regionLabel(), this::chooseRegion);
        tools.addView(regionButton);
        // straight to the add-ons' events for this game, under all the channels; shown only when there are some
        addonsButton = tool(hub.getString(R.string.game_addons_btn), this::toAddons);
        addonsButton.setVisibility(View.GONE);
        tools.addView(addonsButton);
        right.addView(toolScroll, PlayHub.lp(-1, -2, 0, 0, 0, 8));
        toolRow = toolScroll;
        langScroll = new android.widget.HorizontalScrollView(hub);
        langRow = new LinearLayout(hub);
        langScroll.addView(langRow);
        langScroll.setVisibility(View.GONE);
        right.addView(langScroll, new LinearLayout.LayoutParams(-1, -2));
        list = new LinearLayout(hub);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setClipChildren(false);
        col.setPadding(0, 0, Ui.dp(6), Ui.dp(40));
        col.addView(list, new LinearLayout.LayoutParams(-1, -2));
        addonBox = new LinearLayout(hub);
        addonBox.setOrientation(LinearLayout.VERTICAL);
        col.addView(addonBox, new LinearLayout.LayoutParams(-1, -2));
        // the channels taken off this competition's games, last: put back, or tried once more
        removedBox = new LinearLayout(hub);
        removedBox.setOrientation(LinearLayout.VERTICAL);
        col.addView(removedBox, new LinearLayout.LayoutParams(-1, -2));
        scroll.addView(col, new FrameLayout.LayoutParams(-1, -2));
        right.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(0, -1, 1f);
        rl.leftMargin = Ui.dp(16);
        two.addView(right, rl);
        buildTabs();
        otherGames();
        new Scores.Watch(root) {
            @Override
            int day() {
                return 0;
            }

            @Override
            java.util.Set<String> only() {
                java.util.Set<String> in = new java.util.HashSet<>();
                for (Scores.Card c : cards) in.add(c.g.league);
                return in;
            }

            @Override
            Sports.Game also() {
                return GamePage.this.g;
            }

            @Override
            boolean whole() {
                return false;
            }

            @Override
            void look() {
                bringScores();
            }
        };
        // opened from the board while it previewed this game: its player goes on here, the same channel, no
        // other one loaded first (the owner, 2026-12-05)
        androidx.media3.exoplayer.ExoPlayer carried = carry;
        M3u.Channel carriedCh = carryCh;
        String carriedFor = carryGame;
        carry = null;
        carryCh = null;
        carryGame = null;
        if (carried != null) {
            if (carriedCh != null && g.id.equals(carriedFor)) {
                java.util.List<M3u.Channel> one = new ArrayList<>();
                one.add(carriedCh);
                adopt(carried, carriedCh, one);
            } else {
                try {
                    carried.release();
                } catch (RuntimeException ignored) {
                }
            }
        }
        // add-ons first: the owner watches them more than the channels now (2026-12-20)
        openFirstAddon();
        // back from full screen: the channel left previews here again, the same game going on
        final android.view.ViewTreeObserver.OnWindowFocusChangeListener back = has -> {
            if (has) backFromFull();
        };
        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                v.getViewTreeObserver().addOnWindowFocusChangeListener(back);
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                v.getViewTreeObserver().removeOnWindowFocusChangeListener(back);
            }
        });
    }

    /** The add-on event last opened full screen from here, by name, so Back shows it in the preview. */
    private String addonShown;

    private void backFromFull() {
        if (skipPage && PlayVideo.goGame == null) {
            skipPage = false;
            // once the return has settled, as the next game's page does
            hub.main.post(() -> {
                if (!hub.isDestroyed()) hub.leave(root);
            });
            return;
        }
        if (skipPage) {
            // another game picked in the player: this page gives way to its own
            skipPage = false;
            root.setAlpha(1f);
        }
        restOnce();
        final Sports.Game next = PlayVideo.goGame;
        if (next != null) {
            PlayVideo.goGame = null;
            PlayVideo.backToPreview = null;
            // after the return settles (pushed in the middle of it, the app fell and started again)
            hub.main.postDelayed(() -> {
                if (hub.isDestroyed()) return;
                try {
                    hub.replace(new GamePage(hub, next, true).view());
                } catch (RuntimeException e) {
                    Trouble.caught("next game", e);
                }
            }, 250);
            return;
        }
        final String u = PlayVideo.backToPreview;
        // back here before the full screen has handed its player over (it does as it closes, a moment later): asked
        // again a few times, so the channel goes on in the preview with its sound (the owner, 2026-12-05: it stopped)
        if (u == null && wentFull && backTries < 12) {
            backTries++;
            hub.main.postDelayed(() -> {
                if (!hub.isDestroyed() && root.isAttachedToWindow()) backFromFull();
            }, 200);
            return;
        }
        wentFull = false;
        backTries = 0;
        // an add-on's event played full screen from here: its player goes on in the preview, as a channel's does
        if (u != null && addonShown != null && u.equals(PlayVideo.handBackUrl) && PlayVideo.handBack != null) {
            androidx.media3.exoplayer.ExoPlayer back = PlayVideo.handBack;
            PlayVideo.handBack = null;
            PlayVideo.handBackUrl = null;
            PlayVideo.backToPreview = null;
            M3u.Channel ch = new M3u.Channel();
            ch.name = addonShown;
            ch.url = u;
            addonShown = null;
            stopPreview();
            adopt(back, ch, new ArrayList<>());
            return;
        }
        addonShown = null;
        if (u == null || previewOrder.isEmpty() && shownFeeds == null) return;
        PlayVideo.backToPreview = null;
        List<M3u.Playlist> lists = M3u.shown(hub);
        List<M3u.Channel> order = new ArrayList<>(previewOrder);
        if (order.isEmpty()) for (Sports.Feed f : shownFeeds) order.addAll(f.versions.values());
        for (final M3u.Channel ch : order) {
            if (!M3u.resolve(lists, ch.url).equals(u)) continue;
            final List<M3u.Channel> o = order;
            // the full screen's own player handed back, still playing: into the preview as it is,
            // with its sound, not opened again (owner, 2026-11-29)
            androidx.media3.exoplayer.ExoPlayer back = PlayVideo.handBack;
            String backUrl = PlayVideo.handBackUrl;
            PlayVideo.handBack = null;
            PlayVideo.handBackUrl = null;
            if (back != null && u.equals(backUrl)) {
                stopPreview();
                adopt(back, ch, o);
                return;
            }
            if (back != null) {
                try {
                    back.release();
                } catch (RuntimeException ignored) {
                }
            }
            stopPreview();
            // the full screen's connection let go first, on an account that allows one
            root.postDelayed(() -> {
                if (root.isAttachedToWindow() && previewing == null) preview(ch, o);
            }, M3u.maxConnections(hub) == 1 ? 2_500 : 300);
            return;
        }
    }

    View view() {
        return root;
    }

    /** The game's highlight videos side by side: OK plays them in Lumen's player, the others after it. */
    private View highlights() {
        LinearLayout box = new LinearLayout(hub);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView h = Ui.text(hub, 12, Ui.bold, PlayHub.SOFT);
        h.setLetterSpacing(0.16f);
        h.setText(hub.getString(R.string.game_highlights).toUpperCase(java.util.Locale.getDefault()));
        box.addView(h, PlayHub.lp(-1, -2, 4, 0, 0, 8));
        Smooth.Horizontal hs = new Smooth.Horizontal(hub);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipToPadding(false);
        hs.setClipChildren(false);
        LinearLayout row = new LinearLayout(hub);
        row.setClipChildren(false);
        row.setPadding(Ui.dp(4), Ui.dp(4), Ui.dp(40), Ui.dp(6));
        hs.addView(row);
        final List<PlayVideo.Item> items = new ArrayList<>();
        for (String[] c : g.clips) items.add(new PlayVideo.Item(c[0].isEmpty() ? g.title() : c[0], c[2], "", g.title(), false, new java.util.HashMap<>()));
        for (int k = 0; k < g.clips.size(); k++) {
            final int at = k;
            String[] c = g.clips.get(k);
            FrameLayout card = new FrameLayout(hub);
            card.setBackground(PlayHub.pill(0xFF1C1F26, 12));
            card.setClipToOutline(true);
            ImageView img = new ImageView(hub);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            card.addView(img, PlayHub.match());
            if (!c[1].isEmpty()) hub.art.into(img, c[1], Ui.dp(240));
            View shade = new View(hub);
            shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x00000000, 0x33000000, 0xE6000000}));
            card.addView(shade, PlayHub.match());
            TextView t = Ui.text(hub, 11.5f, Ui.bold, 0xFFFFFFFF);
            t.setText(c[0]);
            t.setMaxLines(2);
            t.setEllipsize(TextUtils.TruncateAt.END);
            FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
            tl.setMargins(Ui.dp(10), 0, Ui.dp(10), Ui.dp(8));
            card.addView(t, tl);
            TextView play = Ui.text(hub, 14, Ui.bold, 0xFFFFFFFF);
            play.setText("▶");
            FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
            pl.setMargins(Ui.dp(10), Ui.dp(8), 0, 0);
            card.addView(play, pl);
            card.setFocusable(true);
            card.setClickable(true);
            card.setOnClickListener(v -> PlayVideo.start(hub, items, at));
            View out = SportsPage.ringed(card, 12, 1f);
            out.setLayoutParams(PlayHub.lp(Ui.dp(240), Ui.dp(135), 0, 0, 12, 0));
            row.addView(out);
        }
        box.addView(hs);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, -2);
        bl.bottomMargin = Ui.dp(14);
        box.setLayoutParams(bl);
        return box;
    }

    private View header() {
        FrameLayout f = new FrameLayout(hub);
        f.setClipToOutline(true);
        f.setBackground(PlayHub.pill(0xFF161A26, 16));
        f.addView(new SportsPage.Banner(hub, Ui.mix(team(g.awayColor, 0xFF2A3350), 0xFF000000, 0.55f), Ui.mix(team(g.homeColor, 0xFF4A2440), 0xFF000000, 0.55f)), PlayHub.match());
        View shade = new View(hub);
        shade.setBackgroundColor(0x66000000);
        f.addView(shade, PlayHub.match());
        LinearLayout col = new LinearLayout(hub);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(Ui.dp(16), Ui.dp(12), Ui.dp(16), Ui.dp(12));
        LinearLayout line = new LinearLayout(hub);
        line.setGravity(Gravity.CENTER);
        TextView league = Ui.text(hub, 11.5f, Ui.semibold, PlayHub.SOFT);
        league.setText(g.league);
        line.addView(league);
        TextView clock = Ui.text(hub, 11.5f, Ui.bold, g.live() ? 0xFFFF5A6E : PlayHub.SOFT);
        clock.setText((g.live() ? "   ●  " : "   ·   ") + g.clock);
        line.addView(clock);
        col.addView(line);
        LinearLayout mid = new LinearLayout(hub);
        mid.setGravity(Gravity.CENTER_VERTICAL);
        mid.addView(team(g.awayLogo, g.away), new LinearLayout.LayoutParams(0, -2, 1f));
        // the whole score on one line, however long (100 – 101 was cut to 100 – 10, owner 2026-12-01)
        TextView score = Ui.text(hub, 30, Ui.heavy, PlayHub.INK);
        score.setGravity(Gravity.CENTER);
        score.setSingleLine(true);
        score.setIncludeFontPadding(false);
        score.setMinWidth(Ui.dp(130));
        score.setPadding(Ui.dp(10), 0, Ui.dp(10), 0);
        boolean scores = !g.state.equals("pre") && !g.homeScore.isEmpty();
        score.setText(scores ? g.awayScore + " – " + g.homeScore : "vs");
        mid.addView(score, new LinearLayout.LayoutParams(-2, -2));
        mid.addView(team(g.homeLogo, g.home), new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(-1, 0, 1f);
        col.addView(mid, ml);
        // who scored: one under the other, by the minute, under the score (soccer)
        if (!g.awayGoals.isEmpty() || !g.homeGoals.isEmpty()) {
            // under each side, its own goals, a line each, one under the other
            LinearLayout sides = new LinearLayout(hub);
            sides.addView(goalList(g.awayGoals), new LinearLayout.LayoutParams(0, -2, 1f));
            sides.addView(new View(hub), new LinearLayout.LayoutParams(Ui.dp(130), 1));
            sides.addView(goalList(g.homeGoals), new LinearLayout.LayoutParams(0, -2, 1f));
            col.addView(sides, PlayHub.lp(-1, -2, 0, 2, 0, 2));
        }
        if (!g.networks.isEmpty()) {
            TextView nets = Ui.text(hub, 11, Ui.medium, PlayHub.SOFT);
            nets.setText(hub.getString(R.string.game_on_networks, TextUtils.join(", ", g.networks)));
            col.addView(nets);
        }
        f.addView(col, PlayHub.match());
        return f;
    }

    private View goalList(List<String> lines) {
        LinearLayout list = new LinearLayout(hub);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setGravity(Gravity.CENTER_HORIZONTAL);
        List<String> sorted = new ArrayList<>(lines);
        java.util.Collections.sort(sorted, (p, q) -> minute(p) - minute(q));
        int shown = Math.min(sorted.size(), 4);
        for (int i = 0; i < shown; i++) {
            TextView t = Ui.text(hub, 10.5f, Ui.medium, PlayHub.SOFT);
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setGravity(Gravity.CENTER_HORIZONTAL);
            t.setText("⚽  " + sorted.get(i) + (i == shown - 1 && sorted.size() > shown ? "   +" + (sorted.size() - shown) : ""));
            list.addView(t, new LinearLayout.LayoutParams(-1, -2));
        }
        return list;
    }

    /** The minute a goal line ends with ("L. Messi 45'+2'"): 45; a line without one goes last. */
    private static int minute(String line) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+)'").matcher(line);
        return m.find() ? Integer.parseInt(m.group(1)) : 999;
    }

    private View team(String logo, String name) {
        LinearLayout t = new LinearLayout(hub);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        int bs = Ui.dp(g.awayGoals.isEmpty() && g.homeGoals.isEmpty() ? 62 : 44);
        t.addView(badge(hub, hub.art, logo), new LinearLayout.LayoutParams(bs, bs));
        TextView n = Ui.text(hub, 13, Ui.bold, PlayHub.INK);
        n.setGravity(Gravity.CENTER);
        n.setMaxLines(2);
        n.setEllipsize(TextUtils.TruncateAt.END);
        n.setText(name);
        t.addView(n, PlayHub.lp(-1, -2, 0, 6, 0, 0));
        return t;
    }

    /** The games at the top (the owner, 2026-12-03): this one first, then the others on now, then this round's. */
    private void otherGames() {
        others.addView(kept(g, true), PlayHub.lp(-2, -2, 0, 0, 8, 0));
        // the owner's sports only, in his order (Soccer, then Basketball…), the competitions he switched off left
        // out (the owner, 2026-12-05: golf came up, which he doesn't have)
        final java.util.Set<String> offLeagues = new java.util.HashSet<>(Prefs.of(hub).getStringSet(SportsPage.OFF_LEAGUES, java.util.Collections.<String>emptySet()));
        final java.util.Set<String> hiddenSports = new java.util.HashSet<>(Prefs.of(hub).getStringSet(SportsPage.HIDDEN_SPORTS, java.util.Collections.<String>emptySet()));
        final List<String> mine = new ArrayList<>();
        for (String x : Prefs.of(hub).getString(SportsPage.ORDER, "").split(",")) if (!x.isEmpty()) mine.add(x);
        final List<String> leagues = Sports.leaguesInOrder(hub);
        hub.net.execute(() -> {
            final List<Sports.Game> on = new ArrayList<>();
            List<Sports.Game> liveElse = new ArrayList<>(), over = new ArrayList<>(), soon = new ArrayList<>();
            java.util.Set<String> seen = new java.util.HashSet<>();
            seen.add(g.id);
            for (int d : new int[]{0, -1, 1}) {
                for (Sports.Game x : Sports.day(d)) {
                    if (!seen.add(x.id)) continue;
                    if (offLeagues.contains(x.league) || hiddenSports.contains(x.sport)) continue;
                    if (!x.league.equals(g.league)) {
                        if (x.live()) liveElse.add(x);
                        continue;
                    }
                    if (x.live()) on.add(x);
                    else if (x.state.equals("post")) over.add(x);
                    else soon.add(x);
                }
            }
            // the others live by the owner's order of sports: his own first (this game's sport when he has none)
            final List<String> by = new ArrayList<>(mine);
            if (by.isEmpty()) by.add(g.sport);
            java.util.Collections.sort(liveElse, (p, q) -> {
                int a = by.indexOf(p.sport), b = by.indexOf(q.sport);
                if (a < 0) a = p.sport.equals(g.sport) ? -1 : 999;
                if (b < 0) b = q.sport.equals(g.sport) ? -1 : 999;
                if (a != b) return a - b;
                // the same sport: the owner's order of competitions (Premier League, then LaLiga…)
                int la = leagues.indexOf(p.league), lb = leagues.indexOf(q.league);
                return (la < 0 ? 999 : la) - (lb < 0 ? 999 : lb);
            });
            java.util.Collections.sort(over, (p, q) -> Long.compare(q.startMs, p.startMs));
            java.util.Collections.sort(soon, (p, q) -> Long.compare(p.startMs, q.startMs));
            // as the PC's (the owner, 2026-12-06): this sport live, this competition's to come, the other sports
            // live, then the ones over
            for (Sports.Game x : liveElse) if (x.sport.equals(g.sport)) on.add(x);
            on.addAll(soon);
            for (Sports.Game x : liveElse) if (!x.sport.equals(g.sport)) on.add(x);
            on.addAll(over);
            while (on.size() > 16) on.remove(on.size() - 1);
            hub.main.post(() -> {
                if (hub.isDestroyed()) return;
                for (final Sports.Game x : on) others.addView(kept(x, false), PlayHub.lp(-2, -2, 0, 0, 8, 0));
            });
        });
    }

    /** The strip's games and the score beside the picture, to bring up to date in place (Scores). */
    private final List<Scores.Card> cards = new ArrayList<>();
    private Scores.Card scoreCard;
    /** How the game stood when its tabs were last read. */
    private String infoState;

    private View kept(Sports.Game x, boolean here) {
        View v = chip(x, here);
        cards.add(new Scores.Card(x, v, y -> chip(y, here)));
        return v;
    }

    /** The scores as last read shown, only what changed; the game's own events, stats and line-ups each minute. */
    private void bringScores() {
        for (Scores.Card c : cards) {
            Sports.Game n = Sports.now(c.g.id);
            if (n != null) c.g.take(n);
        }
        Scores.redraw(root, cards);
        if (scoreCard.old()) scoreCard.draw();
        boolean turned = !g.state.equals(infoState);
        infoState = g.state;
        // its first reading, asked as the page opened, not doubled
        if (infoAt > 0 && (turned || g.live() && System.currentTimeMillis() - infoAt >= 60_000)) freshInfo();
    }

    /** The open tab read again quietly; while it's being gone through it's drawn the next time. */
    private void freshInfo() {
        infoAt = System.currentTimeMillis();
        hub.net.execute(() -> {
            final MatchInfo m = MatchInfo.of(g);
            if (m == null) return;
            hub.main.post(() -> {
                if (hub.isDestroyed()) return;
                info = m;
                if (tab != TABLE && !tabBody.hasFocus()) showTab();
            });
        });
    }

    /**
     * A game in the strip as the PC's (the owner, 2026-12-06): the two sides one over the other, each in its colour
     * fading right with its crest, name and score; the competition's badge and the minute at the right; outlined.
     */
    private View chip(final Sports.Game x, boolean here) {
        LinearLayout c = new LinearLayout(hub);
        GradientDrawable fill = new GradientDrawable();
        fill.setColor(0xFF161A2E);
        fill.setCornerRadius(Ui.dpf(10));
        c.setBackground(fill);
        // the edge drawn over the two sides, so their colours no longer cover it at the corners (the owner,
        // 2026-12-07: the white frame was missing there)
        GradientDrawable edge = new GradientDrawable();
        edge.setColor(0x00000000);
        edge.setCornerRadius(Ui.dpf(10));
        edge.setStroke(Ui.dp(here ? 2 : 1), here ? Tint.main : 0x66FFFFFF);
        // over the sides where Android draws a layout's foreground (6.0 on); before, the edge stays behind them
        if (android.os.Build.VERSION.SDK_INT >= 23) c.setForeground(edge);
        else fill.setStroke(Ui.dp(here ? 2 : 1), here ? Tint.main : 0x66FFFFFF);
        int in = Ui.dp(here ? 2 : 1);
        c.setPadding(in, in, in, in);
        c.setClipToOutline(true);
        LinearLayout sides = new LinearLayout(hub);
        sides.setOrientation(LinearLayout.VERTICAL);
        boolean scores = !x.state.equals("pre") && !x.homeScore.isEmpty();
        sides.addView(miniSide(x.home, x.homeLogo, x.homeColor, scores ? x.homeScore : "", 0xFF2A3350), new LinearLayout.LayoutParams(-1, Ui.dp(30)));
        sides.addView(miniSide(x.away, x.awayLogo, x.awayColor, scores ? x.awayScore : "", 0xFF4A2440), new LinearLayout.LayoutParams(-1, Ui.dp(30)));
        c.addView(sides, new LinearLayout.LayoutParams(Ui.dp(168), -2));
        LinearLayout right = new LinearLayout(hub);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.CENTER);
        right.setBackgroundColor(0xFF10131F);
        ImageView lg = new ImageView(hub);
        lg.setScaleType(ImageView.ScaleType.FIT_CENTER);
        right.addView(lg, new LinearLayout.LayoutParams(Ui.dp(20), Ui.dp(20)));
        String lgo = Sports.LEAGUE_LOGOS.get(x.league);
        if (lgo != null && !lgo.isEmpty()) hub.art.into(lg, lgo, Ui.dp(40));
        TextView ck = Ui.text(hub, 11, Ui.heavy, x.live() ? 0xFFFF5A6E : PlayHub.INK);
        ck.setSingleLine(true);
        ck.setGravity(Gravity.CENTER);
        ck.setText(x.live() ? x.clock : x.state.equals("post") ? hub.getString(R.string.game_final)
                : android.text.format.DateFormat.format("h:mm a", x.startMs).toString());
        right.addView(ck, PlayHub.lp(-2, -2, 0, 3, 0, 0));
        c.addView(right, new LinearLayout.LayoutParams(Ui.dp(64), -1));
        if (here) {
            // this one can be stood on too, so Left all the way reaches it (the owner, 2026-12-05); OK: its picture
            c.setFocusable(true);
            c.setClickable(true);
            c.setOnClickListener(v -> {
                box.requestFocus();
            });
            return SportsPage.ringed(c, 12, 1.02f);
        }
        c.setFocusable(true);
        c.setClickable(true);
        // in this page's place: one game page at a time
        c.setOnClickListener(v -> {
            stopPreview();
            hub.replace(new GamePage(hub, x).view());
        });
        return SportsPage.ringed(c, 12, 1.02f);
    }

    /** One side of a strip card: its colour fading right, the crest, the name and the score. */
    private View miniSide(String name, String logo, String color, String score, int fallback) {
        LinearLayout r = new LinearLayout(hub);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Ui.dp(8), 0, Ui.dp(10), 0);
        r.setBackground(SportsBoard.sideBg(team(color, fallback)));
        r.addView(badge(hub, hub.art, logo), new LinearLayout.LayoutParams(Ui.dp(20), Ui.dp(20)));
        TextView n = Ui.text(hub, 12.5f, Ui.bold, 0xFFFFFFFF);
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.END);
        n.setText(name);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, -2, 1f);
        nl.setMargins(Ui.dp(8), 0, Ui.dp(6), 0);
        r.addView(n, nl);
        TextView s = Ui.text(hub, 15, Ui.heavy, 0xFFFFFFFF);
        s.setText(score);
        r.addView(s, new LinearLayout.LayoutParams(-2, -2));
        return r;
    }

    private static String shortOf(String name, String abbr) {
        if (abbr != null && !abbr.isEmpty()) return abbr;
        return name.length() <= 4 ? name : name.substring(0, 3).toUpperCase(java.util.Locale.getDefault());
    }

    /** Beside the picture: the competition and the minute, each side on its line with its score, then the networks. */
    private View scoreSide() {
        LinearLayout c = new LinearLayout(hub);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(Ui.dp(4), Ui.dp(4), 0, 0);
        TextView lg = Ui.text(hub, 11, Ui.semibold, PlayHub.SOFT);
        lg.setSingleLine(true);
        lg.setEllipsize(TextUtils.TruncateAt.END);
        lg.setText(g.league);
        c.addView(lg);
        boolean scores = !g.state.equals("pre") && !g.homeScore.isEmpty();
        for (int i = 0; i < 2; i++) {
            LinearLayout r = new LinearLayout(hub);
            r.setGravity(Gravity.CENTER_VERTICAL);
            // each side on its own colour, fading across, a strip of it at the start, as the board's cards (the
            // owner, 2026-12-21)
            int tc = SportsBoard.lift(team(i == 0 ? g.awayColor : g.homeColor, 0xFF3A3F6A));
            GradientDrawable fadeBg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{Ui.withAlpha(tc, 0x8C), Ui.withAlpha(tc, 0x26)});
            fadeBg.setCornerRadius(Ui.dpf(10));
            r.setBackground(fadeBg);
            r.setPadding(Ui.dp(8), Ui.dp(4), Ui.dp(10), Ui.dp(4));
            r.addView(badge(hub, hub.art, i == 0 ? g.awayLogo : g.homeLogo), new LinearLayout.LayoutParams(Ui.dp(34), Ui.dp(34)));
            TextView n = Ui.text(hub, 15, Ui.bold, PlayHub.INK);
            n.setSingleLine(true);
            n.setEllipsize(TextUtils.TruncateAt.END);
            n.setText(i == 0 ? g.away : g.home);
            // its red cards just after the name (the owner, 2026-12-21)
            SportsBoard.reds(n, i == 0 ? g.awayReds : g.homeReds);
            LinearLayout hold = new LinearLayout(hub);
            hold.setGravity(Gravity.CENTER_VERTICAL);
            hold.addView(n, new LinearLayout.LayoutParams(-2, -2));
            r.addView(hold, PlayHub.lp(0, -2, 10, 0, 6, 0));
            ((LinearLayout.LayoutParams) hold.getLayoutParams()).weight = 1f;
            TextView sc = Ui.text(hub, 26, Ui.heavy, PlayHub.INK);
            sc.setIncludeFontPadding(false);
            sc.setText(scores ? (i == 0 ? g.awayScore : g.homeScore) : "");
            r.addView(sc);
            c.addView(r, PlayHub.lp(-1, -2, 0, i == 0 ? 8 : 5, 0, 0));
            // who scored for it, small, under its row (the owner, 2026-12-21)
            List<String> goals = new ArrayList<>(i == 0 ? g.awayGoals : g.homeGoals);
            if (!goals.isEmpty()) {
                java.util.Collections.sort(goals, (x, y) -> minute(x) - minute(y));
                TextView gl = Ui.text(hub, 10, Ui.medium, PlayHub.SOFT);
                gl.setMaxLines(2);
                gl.setEllipsize(TextUtils.TruncateAt.END);
                gl.setText("⚽  " + TextUtils.join("  ·  ", goals));
                c.addView(gl, PlayHub.lp(-1, -2, 12, 3, 4, 0));
            }
        }
        TextView ck = Ui.text(hub, 12, Ui.bold, g.live() ? 0xFFFF5A6E : PlayHub.SOFT);
        ck.setText(g.live() ? "● " + g.clock : g.state.equals("post") ? hub.getString(R.string.game_final)
                : android.text.format.DateFormat.format("EEE d MMM, h:mm a", g.startMs).toString());
        c.addView(ck, PlayHub.lp(-1, -2, 0, 12, 0, 0));
        // how far a soccer game has gone: a line under the minute
        java.util.regex.Matcher mm = java.util.regex.Pattern.compile("^(\\d+)").matcher(g.clock.trim());
        if (g.live() && "soccer".equals(g.sport) && mm.find()) {
            float done = Math.min(1f, Integer.parseInt(mm.group(1)) / 90f);
            FrameLayout bar = new FrameLayout(hub);
            bar.setBackground(PlayHub.pill(0x26FFFFFF, 3));
            View fill = new View(hub);
            fill.setBackground(PlayHub.pill(0xFFFF5A6E, 3));
            bar.addView(fill, new FrameLayout.LayoutParams(0, -1));
            bar.post(() -> {
                fill.getLayoutParams().width = (int) (bar.getWidth() * done);
                fill.requestLayout();
            });
            c.addView(bar, PlayHub.lp(-1, Ui.dp(4), 0, 6, 0, 0));
        }
        if (!g.networks.isEmpty()) {
            TextView nets = Ui.text(hub, 10.5f, Ui.medium, PlayHub.FAINT);
            nets.setMaxLines(2);
            nets.setEllipsize(TextUtils.TruncateAt.END);
            nets.setText(hub.getString(R.string.game_on_networks, TextUtils.join(", ", g.networks)));
            c.addView(nets, PlayHub.lp(-1, -2, 0, 8, 0, 0));
        }
        return c;
    }

    // ---- the tabs under the picture --------------------------------------------------------------

    private LinearLayout tabs, tabBody;
    private MatchInfo info;
    private long infoAt;
    private boolean infoAsked;
    // no Overview (the owner, 2026-12-21: too much): Stats first
    private int tab = 1;
    private static final int OVERVIEW = 0, STATS = 1, EVENTS = 2, LINEUPS = 3, TABLE = 4;

    private void buildTabs() {
        int[] names = {R.string.game_tab_stats, R.string.game_tab_events, R.string.game_tab_lineups, R.string.game_tab_table};
        for (int i = 0; i < names.length; i++) {
            final int k = i + 1;
            final TextView t = Ui.text(hub, 10.5f, Ui.semibold, PlayHub.INK);
            t.setText(names[i]);
            t.setPadding(Ui.dp(11), Ui.dp(4), Ui.dp(11), Ui.dp(4));
            t.setFocusable(true);
            t.setClickable(true);
            t.setOnClickListener(v -> pickTab(k));
            // only OK picks a tab; resting on one just lights it (the owner, 2026-12-21)
            t.setOnFocusChangeListener((v, has) -> paintTabs());
            tabs.addView(t, PlayHub.lp(-2, -2, 0, 0, 6, 0));
        }
        paintTabs();
        showTab();
        loadInfo();
    }

    private void pickTab(int k) {
        tab = k;
        paintTabs();
        showTab();
        // a live game's numbers read again when looked at after a minute
        if (g.live() && System.currentTimeMillis() - infoAt > 60_000) loadInfo();
    }

    private void paintTabs() {
        for (int i = 0; i < tabs.getChildCount(); i++) {
            TextView t = (TextView) tabs.getChildAt(i);
            boolean on = i + 1 == tab, has = t.hasFocus();
            // the tab picked, not in focus: lit softly with its name in white (in the accent, white, it went blank)
            t.setBackground(PlayHub.pill(has ? 0xFFFFFFFF : on ? 0x59FFFFFF : 0x1FFFFFFF, 18));
            t.setTextColor(has ? 0xFF111111 : PlayHub.INK);
            t.setTypeface(on ? Ui.bold : Ui.semibold);
        }
    }

    private void loadInfo() {
        if (infoAsked && System.currentTimeMillis() - infoAt < 60_000) return;
        infoAsked = true;
        hub.net.execute(() -> {
            final MatchInfo m = MatchInfo.of(g);
            hub.main.post(() -> {
                if (hub.isDestroyed()) return;
                infoAt = System.currentTimeMillis();
                if (m != null) info = m;
                showTab();
            });
        });
    }

    private void showTab() {
        tabBody.removeAllViews();
        switch (tab) {
            case OVERVIEW:
                overview();
                break;
            case STATS:
                // a game over: its highlights first, where Overview had them
                if (g.state.equals("post") && !g.clips.isEmpty()) tabBody.addView(highlights(), PlayHub.lp(-1, -2, 0, 0, 0, 8));
                stats();
                break;
            case EVENTS:
                events(info == null ? null : info.events, false);
                break;
            case LINEUPS:
                lineups();
                break;
            default:
                table();
        }
    }

    private TextView head(int text) {
        TextView h = Ui.text(hub, 10, Ui.bold, PlayHub.SOFT);
        h.setLetterSpacing(0.14f);
        h.setText(hub.getString(text).toUpperCase(java.util.Locale.getDefault()));
        tabBody.addView(h, PlayHub.lp(-1, -2, 4, 2, 0, 3));
        return h;
    }

    private void quiet(int text) {
        TextView t = Ui.text(hub, 12, Ui.regular, PlayHub.FAINT);
        t.setText(info == null && infoAt == 0 ? hub.getString(R.string.game_info_loading) : hub.getString(text));
        tabBody.addView(t, PlayHub.lp(-1, -2, 4, 6, 0, 0));
    }

    private LinearLayout panel() {
        LinearLayout p = new LinearLayout(hub);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(Ui.dp(12), Ui.dp(6), Ui.dp(12), Ui.dp(6));
        p.setBackground(PlayHub.pill(0xFF171A23, 14));
        tabBody.addView(p, PlayHub.lp(-1, -2, 0, 0, 0, 6));
        return p;
    }

    private void overview() {
        // over: its highlights first, played here (owner, 2026-12-01: not out to YouTube)
        if (g.state.equals("post") && !g.clips.isEmpty()) tabBody.addView(highlights(), PlayHub.lp(-1, -2, 0, 0, 0, 10));
        // NFL, NBA: the game's leaders first, each side under its crest (the owner, 2026-12-06)
        // soccer: momentum, not game leaders (the owner, 2026-12-21); the leaders stay for the NBA, NFL and the rest
        boolean soccer = "soccer".equals(g.sport);
        if (soccer && info != null && !info.beats.isEmpty()) momentum();
        else if (!soccer && info != null && !info.leaders.isEmpty()) leaders();
        List<MatchInfo.Ev> goals = new ArrayList<>();
        if (info != null) for (MatchInfo.Ev e : info.events) if (e.kind.equals("goal") || e.kind.equals("pen") || e.kind.equals("own")) goals.add(e);
        if (!goals.isEmpty()) {
            head(R.string.game_latest_scoring);
            events(goals, true);
        } else if (!g.homeGoals.isEmpty() || !g.awayGoals.isEmpty()) {
            head(R.string.game_latest_scoring);
            LinearLayout p = panel();
            for (String x : g.awayGoals) p.addView(line("⚽  " + x + "  ·  " + g.away));
            for (String x : g.homeGoals) p.addView(line("⚽  " + x + "  ·  " + g.home));
        }
        head(R.string.game_tab_info);
        LinearLayout p = panel();
        p.addView(line(g.league + (info != null && !info.venue.isEmpty() ? "  ·  " + info.venue : "") + "  ·  "
                + android.text.format.DateFormat.format("EEE d MMM, h:mm a", g.startMs)));
        if (!g.networks.isEmpty()) p.addView(line(hub.getString(R.string.game_on_networks, TextUtils.join(", ", g.networks))));
        // the two sides' places in the table, when it's there
        if (info != null) for (MatchInfo.Row r : info.table) {
            if (r.teamId.equals(g.homeId) || r.teamId.equals(g.awayId))
                p.addView(line(r.rank + ".  " + r.team + "   ·   " + r.points + " " + hub.getString(R.string.game_pts) + "   ·   " + r.played + " " + hub.getString(R.string.game_played)));
        }
        nextGames();
    }

    /** Each side's next game, as the board's cards, side by side (the owner, 2026-12-06), from its competition's two weeks ahead. */
    private void nextGames() {
        if (g.home.isEmpty() || g.away.isEmpty()) return;
        final LinearLayout body = tabBody;
        hub.net.execute(() -> {
            Sports.Game[] next = new Sports.Game[2];
            String[] sides = {g.away, g.home};
            // this competition's next two weeks, one ask
            List<Sports.Game> ahead = Sports.ahead(g.league);
            java.util.Collections.sort(ahead, (a, b) -> Long.compare(a.startMs, b.startMs));
            for (Sports.Game x : ahead) {
                if (x.id.equals(g.id) || !x.state.equals("pre")) continue;
                for (int i = 0; i < 2; i++) {
                    if (next[i] == null && (x.home.equals(sides[i]) || x.away.equals(sides[i])) && x.startMs > g.startMs) next[i] = x;
                }
            }
            hub.main.post(() -> {
                if (body != tabBody || tab != OVERVIEW || (next[0] == null && next[1] == null)) return;
                head(R.string.game_next_games);
                LinearLayout row = new LinearLayout(hub);
                for (int i = 0; i < 2; i++) {
                    if (next[i] == null) continue;
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(96), 1f);
                    if (row.getChildCount() > 0) lp.leftMargin = Ui.dp(10);
                    row.addView(mini(next[i]), lp);
                }
                if (row.getChildCount() == 1) row.addView(new View(hub), new LinearLayout.LayoutParams(0, 1, 1f));
                tabBody.addView(row, PlayHub.lp(-1, -2, 0, 0, 0, 8));
            });
        });
    }

    /** Momentum: who was pressing, minute by minute, away's colour above the line and home's below. */
    private void momentum() {
        head(R.string.game_momentum);
        LinearLayout p = panel();
        double most = 90;
        for (double[] b : info.beats) most = Math.max(most, Math.ceil(b[0]));
        final double end = most;
        final float[] v = MatchInfo.momentum(info.beats, end);
        final int up = SportsBoard.lift(team(g.awayColor, 0xFFB0B8C8)), down = SportsBoard.lift(team(g.homeColor, Tint.main));
        final double last = g.live() || g.state.equals("post") ? end : 0;
        View chart = new View(hub) {
            final android.graphics.Paint a = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG),
                    mid = new android.graphics.Paint();

            @Override
            protected void onDraw(android.graphics.Canvas c) {
                int w = getWidth(), h = getHeight();
                float cy = h / 2f;
                mid.setColor(0x33FFFFFF);
                c.drawRect(0, cy - 0.5f, w, cy + 0.5f, mid);
                // half time
                c.drawRect(w * 45f / (float) end - 0.5f, 0, w * 45f / (float) end + 0.5f, h, mid);
                if (last <= 0 || v.length < 2) return;
                float bw = w / (float) v.length;
                for (int i = 0; i < v.length; i++) {
                    float x = i * bw, y = v[i] * (cy - 2);
                    a.setColor(y >= 0 ? up : down);
                    if (y >= 0) c.drawRect(x, cy - y, x + bw + 0.5f, cy, a);
                    else c.drawRect(x, cy, x + bw + 0.5f, cy - y, a);
                }
            }
        };
        p.addView(chart, new LinearLayout.LayoutParams(-1, Ui.dp(56)));
        LinearLayout key = new LinearLayout(hub);
        TextView l = Ui.text(hub, 10, Ui.bold, up);
        l.setText("▲ " + (g.awayShort.isEmpty() ? g.away : g.awayShort));
        TextView r = Ui.text(hub, 10, Ui.bold, down);
        r.setText((g.homeShort.isEmpty() ? g.home : g.homeShort) + " ▼");
        key.addView(l, new LinearLayout.LayoutParams(0, -2, 1f));
        key.addView(r);
        p.addView(key, PlayHub.lp(-1, -2, 0, 3, 0, 0));
    }

    /** The leaders, category by category: away's at the left under its crest, home's at the right under its. */
    private void leaders() {
        head(R.string.game_leaders);
        LinearLayout p = panel();
        LinearLayout crests = new LinearLayout(hub);
        crests.setGravity(Gravity.CENTER_VERTICAL);
        // small, so Overview fits without scrolling (the owner, 2026-12-21): crests of 24, a line a leader, four at most
        crests.addView(badge(hub, hub.art, g.awayLogo, 20), new LinearLayout.LayoutParams(Ui.dp(24), Ui.dp(24)));
        crests.addView(new View(hub), new LinearLayout.LayoutParams(0, 1, 1f));
        crests.addView(badge(hub, hub.art, g.homeLogo, 20), new LinearLayout.LayoutParams(Ui.dp(24), Ui.dp(24)));
        p.addView(crests, PlayHub.lp(-1, -2, 0, 0, 0, 2));
        List<String> cats = new ArrayList<>();
        for (String[] l : info.leaders) if (!cats.contains(l[1]) && cats.size() < 4) cats.add(l[1]);
        for (String cat : cats) {
            String[] a = null, h = null;
            for (String[] l : info.leaders) {
                if (!l[1].equals(cat)) continue;
                if (l[0].equals(g.awayId)) a = l;
                else if (l[0].equals(g.homeId)) h = l;
            }
            LinearLayout r = new LinearLayout(hub);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.addView(leader(a, false), new LinearLayout.LayoutParams(0, -2, 1f));
            TextView lb = Ui.text(hub, 10, Ui.medium, PlayHub.SOFT);
            lb.setText(cat);
            lb.setGravity(Gravity.CENTER);
            lb.setSingleLine(true);
            lb.setEllipsize(TextUtils.TruncateAt.END);
            r.addView(lb, new LinearLayout.LayoutParams(Ui.dp(110), -2));
            r.addView(leader(h, true), new LinearLayout.LayoutParams(0, -2, 1f));
            p.addView(reach(r), PlayHub.lp(-1, -2, 0, 1, 0, 1));
        }
    }

    private View leader(String[] l, boolean right) {
        // one line: the name and the number beside it
        LinearLayout c = new LinearLayout(hub);
        c.setGravity((right ? Gravity.END : Gravity.START) | Gravity.CENTER_VERTICAL);
        if (l == null) return c;
        TextView n = Ui.text(hub, 11, Ui.bold, PlayHub.INK);
        n.setText(l[2]);
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.END);
        TextView v = Ui.text(hub, 11, Ui.bold, Tint.main);
        v.setText(l[3]);
        if (right) {
            c.addView(v, PlayHub.lp(-2, -2, 0, 0, 6, 0));
            c.addView(n, new LinearLayout.LayoutParams(0, -2, 1f));
            n.setGravity(Gravity.END);
        } else {
            c.addView(n, new LinearLayout.LayoutParams(0, -2, 1f));
            c.addView(v, PlayHub.lp(-2, -2, 6, 0, 0, 0));
        }
        return c;
    }

    private TextView line(String text) {
        TextView t = Ui.text(hub, 11, Ui.medium, PlayHub.INK);
        t.setText(text);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setPadding(Ui.dp(6), Ui.dp(1), Ui.dp(6), Ui.dp(1));
        return reach(t);
    }

    /** A row of a tab the remote can stop on, softly lit, so Down goes through a long table or list. */
    private <T extends View> T reach(final T v) {
        v.setFocusable(true);
        v.setOnFocusChangeListener((x, has) -> x.setBackground(has ? PlayHub.pill(0x24FFFFFF, 8) : null));
        return v;
    }

    private void stats() {
        if (info == null || info.stats.isEmpty()) {
            quiet(R.string.game_no_stats);
            return;
        }
        LinearLayout p = panel();
        LinearLayout names = new LinearLayout(hub);
        TextView a = Ui.text(hub, 10.5f, Ui.bold, PlayHub.INK), b = Ui.text(hub, 10.5f, Ui.bold, PlayHub.INK);
        a.setText(g.away);
        b.setText(g.home);
        b.setGravity(Gravity.END);
        names.addView(a, new LinearLayout.LayoutParams(0, -2, 1f));
        names.addView(b, new LinearLayout.LayoutParams(0, -2, 1f));
        p.addView(names, PlayHub.lp(-1, -2, 0, 0, 0, 6));
        // each side's bar in its team's colour, growing out from the middle, as on the computer (the owner, 2026-12-21)
        int ca = SportsBoard.lift(team(g.awayColor, 0xFF5C8DFF)), cb = SportsBoard.lift(team(g.homeColor, 0xFFFF6A8A));
        if (Math.abs(Color.red(ca) - Color.red(cb)) + Math.abs(Color.green(ca) - Color.green(cb)) + Math.abs(Color.blue(ca) - Color.blue(cb)) < 90) cb = 0xFFE8E8EE;
        a.setTextColor(ca);
        b.setTextColor(cb);
        for (String[] st : info.stats) {
            LinearLayout r = new LinearLayout(hub);
            r.setGravity(Gravity.CENTER_VERTICAL);
            TextView va = Ui.text(hub, 10.5f, Ui.bold, PlayHub.INK), vb = Ui.text(hub, 10.5f, Ui.bold, PlayHub.INK), lb = Ui.text(hub, 9.5f, Ui.medium, PlayHub.SOFT);
            va.setText(st[1]);
            vb.setText(st[2]);
            vb.setGravity(Gravity.END);
            lb.setText(st[0]);
            lb.setGravity(Gravity.CENTER);
            r.addView(va, new LinearLayout.LayoutParams(Ui.dp(56), -2));
            r.addView(lb, new LinearLayout.LayoutParams(0, -2, 1f));
            r.addView(vb, new LinearLayout.LayoutParams(Ui.dp(56), -2));
            p.addView(reach(r), PlayHub.lp(-1, -2, 0, 2, 0, 1));
            // a bar of the two, when both are numbers
            float x = num(st[1]), y = num(st[2]);
            if (x >= 0 && y >= 0 && x + y > 0) {
                LinearLayout bar = new LinearLayout(hub);
                bar.addView(half(x / (x + y), ca, x >= y, true), new LinearLayout.LayoutParams(0, -1, 1f));
                bar.addView(new View(hub), new LinearLayout.LayoutParams(Ui.dp(6), -1));
                bar.addView(half(y / (x + y), cb, y >= x, false), new LinearLayout.LayoutParams(0, -1, 1f));
                p.addView(bar, PlayHub.lp(-1, Ui.dp(5), 0, 2, 0, 4));
            }
        }
    }

    /** One side's half of a stat's bar: a faint track, its share filled in its colour from the middle out. */
    private View half(float share, int colour, boolean ahead, boolean left) {
        LinearLayout h = new LinearLayout(hub);
        h.setBackground(PlayHub.pill(0x1FFFFFFF, 3));
        View fill = new View(hub), rest = new View(hub);
        fill.setBackground(PlayHub.pill(ahead ? colour : Ui.withAlpha(colour, 0x99), 3));
        float f = Math.max(0.02f, Math.min(1f, share));
        if (left) h.addView(rest, new LinearLayout.LayoutParams(0, -1, 1f - f));
        h.addView(fill, new LinearLayout.LayoutParams(0, -1, f));
        if (!left) h.addView(rest, new LinearLayout.LayoutParams(0, -1, 1f - f));
        return h;
    }

    private static float num(String s) {
        try {
            return Float.parseFloat(s.replace("%", "").trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private void events(List<MatchInfo.Ev> evs, boolean inPanelOnly) {
        if (evs == null || evs.isEmpty()) {
            if (!inPanelOnly) quiet(R.string.game_no_events);
            return;
        }
        LinearLayout p = panel();
        for (MatchInfo.Ev e : evs) {
            LinearLayout r = new LinearLayout(hub);
            r.setGravity(Gravity.CENTER_VERTICAL);
            // small, so a game with many goals still fits (the owner, 2026-12-21)
            r.setPadding(Ui.dp(4), Ui.dp(1), Ui.dp(4), Ui.dp(1));
            reach(r);
            TextView min = Ui.text(hub, 10, Ui.heavy, PlayHub.SOFT);
            min.setText(e.minute);
            r.addView(min, new LinearLayout.LayoutParams(Ui.dp(36), -2));
            // the team's crest after the minute, so whose goal (or card, or change) it was shows at a glance
            // (the owner, 2026-12-05)
            String crest = e.teamId.equals(g.homeId) ? g.homeLogo : e.teamId.equals(g.awayId) ? g.awayLogo : "";
            if (crest != null && !crest.isEmpty()) r.addView(badge(hub, hub.art, crest, 14), PlayHub.lp(Ui.dp(16), Ui.dp(16), 0, 0, 8, 0));
            else r.addView(new View(hub), PlayHub.lp(Ui.dp(16), Ui.dp(16), 0, 0, 8, 0));
            TextView ic = Ui.text(hub, 10.5f, Ui.bold, PlayHub.INK);
            ic.setText(e.kind.equals("yellow") ? "🟨" : e.kind.equals("red") ? "🟥" : e.kind.equals("sub") ? "⇄" : "⚽");
            r.addView(ic, new LinearLayout.LayoutParams(Ui.dp(20), -2));
            LinearLayout who = new LinearLayout(hub);
            who.setOrientation(LinearLayout.VERTICAL);
            // the name and what it was on one line
            TextView n = Ui.text(hub, 10.5f, Ui.bold, PlayHub.INK);
            n.setSingleLine(true);
            n.setEllipsize(TextUtils.TruncateAt.END);
            n.setText(e.name);
            who.setOrientation(LinearLayout.HORIZONTAL);
            who.setGravity(Gravity.CENTER_VERTICAL);
            who.addView(n);
            String team = e.teamId.equals(g.homeId) ? g.home : e.teamId.equals(g.awayId) ? g.away : "";
            String sub = e.kind.equals("sub") ? hub.getString(R.string.game_sub_for, e.second) : e.second.isEmpty() ? "" : e.second;
            if (!team.isEmpty()) sub = sub.isEmpty() ? team : team + "  ·  " + sub;
            if (!sub.isEmpty()) {
                TextView s2 = Ui.text(hub, 9.5f, Ui.regular, PlayHub.SOFT);
                s2.setSingleLine(true);
                s2.setEllipsize(TextUtils.TruncateAt.END);
                s2.setText("   " + sub);
                who.addView(s2, new LinearLayout.LayoutParams(0, -2, 1f));
            }
            r.addView(who, new LinearLayout.LayoutParams(0, -2, 1f));
            p.addView(r);
        }
    }

    private void lineups() {
        if (info == null || info.sides.isEmpty()) {
            quiet(R.string.game_no_lineups);
            return;
        }
        LinearLayout both = new LinearLayout(hub);
        tabBody.addView(both, new LinearLayout.LayoutParams(-1, -2));
        for (int i = 0; i < info.sides.size() && i < 2; i++) {
            MatchInfo.Side sd = info.sides.get(i);
            LinearLayout p = new LinearLayout(hub);
            p.setOrientation(LinearLayout.VERTICAL);
            // small, so both elevens and the benches fit the first screen (the owner, 2026-12-21)
            p.setPadding(Ui.dp(10), Ui.dp(6), Ui.dp(10), Ui.dp(6));
            p.setBackground(PlayHub.pill(0xFF171A23, 14));
            TextView n = Ui.text(hub, 10.5f, Ui.bold, PlayHub.INK);
            n.setText(sd.name + (sd.formation.isEmpty() ? "" : "  ·  " + sd.formation));
            p.addView(n, PlayHub.lp(-1, -2, 0, 0, 0, 3));
            boolean bench = false;
            for (MatchInfo.Player pl : sd.players) {
                if (!pl.starter && !bench) {
                    bench = true;
                    TextView b = Ui.text(hub, 8.5f, Ui.bold, PlayHub.FAINT);
                    b.setLetterSpacing(0.12f);
                    b.setText(hub.getString(R.string.game_bench).toUpperCase(java.util.Locale.getDefault()));
                    p.addView(b, PlayHub.lp(-1, -2, 0, 4, 0, 1));
                }
                TextView t = Ui.text(hub, 9.5f, pl.starter ? Ui.medium : Ui.regular, pl.starter ? PlayHub.INK : PlayHub.SOFT);
                t.setSingleLine(true);
                t.setEllipsize(TextUtils.TruncateAt.END);
                t.setText((pl.jersey.isEmpty() ? "" : pl.jersey + "   ") + pl.name + (pl.pos.isEmpty() ? "" : "   " + pl.pos));
                t.setPadding(Ui.dp(4), 0, Ui.dp(4), 0);
                p.addView(reach(t), PlayHub.lp(-1, -2, 0, 0, 0, 0));
            }
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1f);
            if (i == 1) l.leftMargin = Ui.dp(10);
            both.addView(p, l);
        }
    }

    /** The whole table asked for (OK on Full table); short otherwise. */
    private boolean wholeTable;

    /**
     * The table as on the board: each team in its colour fading across, the two of this game edged white;
     * short (the top two and the places round the two sides, about eight rows) so it fits under the
     * picture, OK on Full table for the rest (the owner, 2026-12-05).
     */
    private void table() {
        if (info == null || info.table.isEmpty()) {
            quiet(R.string.game_no_table);
            return;
        }
        LinearLayout top = new LinearLayout(hub);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView h = Ui.text(hub, 11, Ui.bold, PlayHub.SOFT);
        h.setLetterSpacing(0.1f);
        h.setText((info.tableName.isEmpty() ? g.league : info.tableName).toUpperCase(java.util.Locale.getDefault()));
        top.addView(h, new LinearLayout.LayoutParams(0, -2, 1f));
        final TextView more = Ui.text(hub, 11, Ui.bold, GamePage.playing());
        more.setText(wholeTable ? hub.getString(R.string.game_table_short) : hub.getString(R.string.game_table_full));
        more.setPadding(Ui.dp(10), Ui.dp(4), Ui.dp(10), Ui.dp(4));
        more.setFocusable(true);
        more.setClickable(true);
        more.setOnFocusChangeListener((x, has) -> x.setBackground(has ? PlayHub.pill(0x33FFFFFF, 10) : null));
        more.setOnClickListener(v -> {
            wholeTable = !wholeTable;
            showTab();
            View m = tabBody.findViewWithTag("table:more");
            if (m != null) m.requestFocus();
        });
        more.setTag("table:more");
        top.addView(more);
        tabBody.addView(top, PlayHub.lp(-1, -2, 4, 0, 0, 6));
        boolean wdl = false;
        for (MatchInfo.Row r : info.tableFor(g)) if (!r.won.isEmpty()) wdl = true;
        LinearLayout p = new LinearLayout(hub);
        p.setOrientation(LinearLayout.VERTICAL);
        tabBody.addView(p, new LinearLayout.LayoutParams(-1, -2));
        p.addView(tableRow(null, wdl, 0, false), PlayHub.lp(-1, -2, 0, 0, 0, 2));
        List<MatchInfo.Row> rows = info.tableFor(g);
        java.util.TreeSet<Integer> keep = new java.util.TreeSet<>();
        int lo = -1, hi = -1;
        for (int i = 0; i < rows.size(); i++) {
            MatchInfo.Row r = rows.get(i);
            if (r.teamId.equals(g.homeId) || r.teamId.equals(g.awayId)) {
                if (lo < 0) lo = i;
                hi = i;
            }
        }
        if (wholeTable || lo < 0) {
            for (int i = 0; i < rows.size() && (wholeTable || i < 8); i++) keep.add(i);
        } else {
            for (int k = 0; k < 2 && k < rows.size(); k++) keep.add(k);
            if (hi - lo <= 4) {
                for (int k = Math.max(0, lo - 1); k <= Math.min(rows.size() - 1, hi + 1); k++) keep.add(k);
            } else {
                for (int i : new int[]{lo, hi}) for (int k = i - 1; k <= i + 1; k++) if (k >= 0 && k < rows.size()) keep.add(k);
            }
        }
        Map<String, String> colors = Sports.colorsKept(g.league);
        if (colors == null) {
            // the league's colours not read yet: read, then drawn again in them
            final String league = g.league;
            hub.net.execute(() -> {
                Map<String, String> c = Sports.colors(league);
                if (c == null || c.isEmpty()) return;
                hub.main.post(() -> {
                    if (!hub.isDestroyed() && root.isAttachedToWindow() && tab == TABLE) showTab();
                });
            });
            colors = new java.util.HashMap<>();
        }
        int last = -1;
        for (int i : keep) {
            if (last >= 0 && i > last + 1) {
                TextView dots = Ui.text(hub, 11, Ui.bold, PlayHub.FAINT);
                dots.setText("…");
                p.addView(dots, PlayHub.lp(-1, -2, 14, 0, 0, 0));
            }
            last = i;
            MatchInfo.Row r = rows.get(i);
            boolean home = r.teamId.equals(g.homeId), away = r.teamId.equals(g.awayId);
            String hex = colors.get(r.teamId);
            int col = home ? team(g.homeColor, 0xFF4A2440) : away ? team(g.awayColor, 0xFF2A3350) : hex != null ? team(hex, 0) : 0;
            p.addView(tableRow(r, wdl, col, home || away), PlayHub.lp(-1, -2, 0, 1, 0, 1));
        }
    }

    /** A row of the table (the heads when {@code r} is null): its colour fading across, its zone a bar at the start. */
    private View tableRow(MatchInfo.Row r, boolean wdl, int color, boolean ours) {
        LinearLayout row = new LinearLayout(hub);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(4), Ui.dp(1), Ui.dp(8), Ui.dp(1));
        boolean head = r == null;
        final GradientDrawable bg = head ? null : SportsBoard.band(color, r.zoneColor);
        if (bg != null) {
            bg.setCornerRadius(Ui.dpf(10));
            // the game's two teams ringed in the colour chosen for the outline, as the rest (the owner, 2026-12-21)
            if (ours) bg.setStroke(Ui.dp(4), PlayHub.ringColor(hub));
            row.setBackground(bg);
            // the remote can stop on each row (a long table goes down); in focus, an orange edge
            row.setFocusable(true);
            final GradientDrawable edge = new GradientDrawable();
            edge.setCornerRadius(Ui.dpf(10));
            edge.setStroke(Ui.dp(2), PlayHub.ringColor(hub));
            row.setOnFocusChangeListener((x, has) -> x.setForeground(has ? edge : null));
        }
        int ink = head ? PlayHub.FAINT : PlayHub.INK, soft = head ? PlayHub.FAINT : PlayHub.SOFT;
        View bar = new View(hub);
        bar.setBackground(PlayHub.pill(head || r.zoneColor == 0 ? 0x00000000 : r.zoneColor, 2));
        row.addView(bar, PlayHub.lp(Ui.dp(3), Ui.dp(16), 0, 0, 6, 0));
        row.addView(cell(head ? "#" : r.rank, 24, ink, Gravity.START), new LinearLayout.LayoutParams(Ui.dp(24), -2));
        ImageView logo = new ImageView(hub);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        row.addView(logo, PlayHub.lp(Ui.dp(head ? 0 : 14), Ui.dp(14), 0, 0, head ? 0 : 6, 0));
        if (!head && !r.logo.isEmpty()) hub.art.into(logo, r.logo, Ui.dp(64));
        TextView tn = cell(head ? "" : r.team, 0, ink, Gravity.START);
        tn.setSingleLine(true);
        tn.setEllipsize(TextUtils.TruncateAt.END);
        if (!head) tn.setTypeface(Ui.bold);
        row.addView(tn, new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(cell(head ? hub.getString(R.string.game_col_played) : r.played, 28, soft, Gravity.END), new LinearLayout.LayoutParams(Ui.dp(28), -2));
        if (wdl) {
            String[] v = head ? new String[]{"W", "D", "L"} : new String[]{r.won, r.drawn, r.lost};
            for (String x : v) row.addView(cell(x, 24, soft, Gravity.END), new LinearLayout.LayoutParams(Ui.dp(24), -2));
        }
        row.addView(cell(head ? hub.getString(R.string.game_col_diff) : r.diff, 36, soft, Gravity.END), new LinearLayout.LayoutParams(Ui.dp(36), -2));
        TextView pts = cell(head ? hub.getString(R.string.game_col_points) : r.points, 36, ink, Gravity.END);
        if (!head) pts.setTypeface(Ui.heavy);
        row.addView(pts, new LinearLayout.LayoutParams(Ui.dp(36), -2));
        if (head) for (int i = 0; i < row.getChildCount(); i++) if (row.getChildAt(i) instanceof TextView) ((TextView) row.getChildAt(i)).setTextSize(8.5f);
        return row;
    }

    private TextView cell(String text, int w, int color, int gravity) {
        TextView t = Ui.text(hub, 9.5f, Ui.semibold, color);
        t.setText(text);
        t.setGravity(gravity);
        return t;
    }

    /** A game as its scoreboard card: the two colours and badges, the minute, both sides and the score. */
    static FrameLayout scoreCard(Context hub, Posters art, final Sports.Game x) {
        FrameLayout f = new FrameLayout(hub);
        f.setClipToOutline(true);
        f.setBackground(PlayHub.pill(0xFF1A1D26, 12));
        LinearLayout c = new LinearLayout(hub);
        c.setOrientation(LinearLayout.VERTICAL);
        FrameLayout band = new FrameLayout(hub);
        band.addView(new SportsPage.Banner(hub, Ui.mix(team(x.awayColor, 0xFF2A3350), 0xFF000000, 0.15f), Ui.mix(team(x.homeColor, 0xFF4A2440), 0xFF000000, 0.15f)), PlayHub.match());
        LinearLayout crests = new LinearLayout(hub);
        crests.setGravity(Gravity.CENTER_VERTICAL);
        crests.addView(badge(hub, art, x.awayLogo), PlayHub.lp(Ui.dp(36), Ui.dp(36), 0, 0, 0, 0));
        ((LinearLayout.LayoutParams) crests.getChildAt(0).getLayoutParams()).weight = 1f;
        crests.addView(badge(hub, art, x.homeLogo), PlayHub.lp(Ui.dp(36), Ui.dp(36), 0, 0, 0, 0));
        ((LinearLayout.LayoutParams) crests.getChildAt(1).getLayoutParams()).weight = 1f;
        band.addView(crests, PlayHub.match());
        TextView pill = Ui.text(hub, 9, Ui.bold, 0xFFFFFFFF);
        pill.setPadding(Ui.dp(6), Ui.dp(2), Ui.dp(6), Ui.dp(2));
        String when = x.live() ? x.clock : x.state.equals("post") ? hub.getString(R.string.game_final)
                : android.text.format.DateFormat.format("EEE h:mm a", x.startMs).toString();
        pill.setText(when);
        pill.setBackground(PlayHub.pill(x.live() ? 0xFFE5304A : 0xFF3A3F4D, 8));
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        pl.setMargins(Ui.dp(8), Ui.dp(6), 0, 0);
        band.addView(pill, pl);
        c.addView(band, new LinearLayout.LayoutParams(-1, Ui.dp(48)));
        for (int i = 0; i < 2; i++) {
            LinearLayout r = new LinearLayout(hub);
            r.setPadding(Ui.dp(10), Ui.dp(i == 0 ? 6 : 1), Ui.dp(10), Ui.dp(i == 0 ? 0 : 7));
            TextView n = Ui.text(hub, 11.5f, Ui.semibold, PlayHub.INK);
            n.setSingleLine(true);
            n.setEllipsize(TextUtils.TruncateAt.END);
            n.setText(i == 0 ? x.away : x.home);
            r.addView(n, new LinearLayout.LayoutParams(0, -2, 1f));
            TextView sc = Ui.text(hub, 12, Ui.heavy, PlayHub.INK);
            sc.setText(i == 0 ? x.awayScore : x.homeScore);
            r.addView(sc);
            c.addView(r);
        }
        f.addView(c, PlayHub.match());
        return f;
    }

    private View mini(final Sports.Game x) {
        FrameLayout f = scoreCard(hub, hub.art, x);
        f.setFocusable(true);
        f.setClickable(true);
        f.setOnClickListener(v -> hub.replace(new GamePage(hub, x).view()));
        return SportsPage.ringed(f, 12, 1f);
    }

    static int team(String hex, int fallback) {
        try {
            return hex == null || hex.isEmpty() ? fallback : 0xFF000000 | Integer.parseInt(hex, 16);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static View badge(Context hub, Posters art, String logo) {
        return badge(hub, art, logo, 40);
    }

    /** {@code size}: the crest's own size in dp, inside its circle (Overview's leaders take a small one). */
    private static View badge(Context hub, Posters art, String logo, int size) {
        FrameLayout f = new FrameLayout(hub);
        GradientDrawable o = new GradientDrawable();
        o.setShape(GradientDrawable.OVAL);
        o.setColor(0x40000000);
        f.setBackground(o);
        ImageView img = new ImageView(hub);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        f.addView(img, new FrameLayout.LayoutParams(Ui.dp(size), Ui.dp(size), Gravity.CENTER));
        if (art != null) art.into(img, logo, Ui.dp(64));
        return f;
    }

    /** The add-ons' events that are this game: each opens its page, where its links are (the owner, 2026-12-04). */
    /** The add-on event playing in the window, by id; OK on it again opens it full screen. */
    private String addonInWindow;

    /** An add-on's event in the window: its first source that isn't locked, as a channel there. */
    private void addonPreview(final AddonEvents.Found f) {
        final Context app = hub.getApplicationContext();
        addonInWindow = f.event.id;
        stopPreview();
        cap.setText(AddonEvents.nameOf(f));
        spin.setVisibility(View.VISIBLE);
        state.setVisibility(View.VISIBLE);
        state.setText(R.string.play_loading);
        new SafeThread(() -> {
            List<PlayVideo.Item> got = new ArrayList<>();
            for (Stremio.Addon a : Stremio.installed(app)) {
                if (!a.serves("stream", f.event.type, f.event.id)) continue;
                try {
                    for (Stremio.Stream x : Stremio.streams(a, f.event.type, f.event.id)) {
                        if (x.url.isEmpty()) continue;
                        PlayVideo.Item it = new PlayVideo.Item(f.event.name, x.url, "", x.addon, false, x.headers);
                        it.name = x.name;
                        it.desc = x.title;
                        got.add(it);
                    }
                } catch (java.io.IOException | RuntimeException ignored) {
                    // that add-on left out
                }
                if (!got.isEmpty()) break;
            }
            PlayVideo.lockedLast(got);
            hub.main.post(() -> {
                if (hub.isDestroyed() || !root.isAttachedToWindow() || !f.event.id.equals(addonInWindow)) return;
                if (got.isEmpty()) {
                    spin.setVisibility(View.GONE);
                    state.setText(R.string.game_preview_failed);
                    return;
                }
                M3u.Channel ch = new M3u.Channel();
                ch.name = AddonEvents.nameOf(f);
                ch.url = got.get(0).url;
                if (!got.get(0).headers.isEmpty()) ch.headers = new java.util.HashMap<>(got.get(0).headers);
                preview(ch, new ArrayList<>());
            });
        }, "addon-preview").start();
    }

    /** Settings → Sports: a game being played opens its first add-on full screen at once; Back shows its page. */
    static final String ADDON_AUTO = "game_addon_auto";

    /** The first add-on event's row, and whether it was opened by itself (once a page). */
    private View firstAddon;
    private boolean autoAddon;

    /** The one opened by itself, until the page's own list of them has come. */
    private boolean autoGoing;
    /** Still looking for the one to open by itself. */
    private boolean autoPending;
    private Runnable afterAuto;

    /** The channels and the list of add-ons, looked for once the game has settled, or on Back: they'd slow its start. */
    private static final long REST_MS = 15_000;
    private boolean rested = true;
    /** Settings → Sports: Back from a game opened by itself goes straight to where it was pressed, not to its page. */
    static final String BACK_SPORTS = "game_back_sports";
    private boolean skipPage;

    /**
     * Pressing a game goes straight into it (the owner, 2026-12-27): Loading from the press itself, then the first add-on,
     * in his order, that has it, full screen, once a page; Back shows this page, the game going on in its preview. Back
     * while it loads, or none in 12 s: this page.
     */
    private void openFirstAddon() {
        final Context app = hub.getApplicationContext();
        if (!g.live() || !Prefs.of(app).getBoolean(ADDON_AUTO, false)) {
            addonEvents();
            find();
            return;
        }
        autoPending = true;
        // the board's own preview of it, brought here: not under the Loading
        stopPreview();
        hub.finding(g.home + "  v  " + g.away);
        final long asked = android.os.SystemClock.uptimeMillis();
        hub.main.postDelayed(() -> firstFound(null, asked), 12_000);
        new SafeThread(() -> {
            java.util.concurrent.ExecutorService pool = Compat.pool("game-first", 4);
            final AddonEvents.Found f;
            try {
                f = AddonEvents.first(app, g, pool, 7000);
            } finally {
                pool.shutdownNow();
            }
            hub.main.post(() -> firstFound(f, asked));
        }, "first-addon").start();
    }

    private void firstFound(AddonEvents.Found f, long asked) {
        if (!autoPending) return;
        autoPending = false;
        Runnable then = afterAuto;
        afterAuto = null;
        if (hub.isDestroyed()) return;
        boolean left = PlayHub.cancelledAt > asked;
        if (f != null && !left && root.isAttachedToWindow() && root.isShown() && root.hasWindowFocus() && !wentFull) {
            autoGoing = true;
            openAddon(f, java.util.Collections.singletonList(f));
            if (Prefs.of(hub).getBoolean(BACK_SPORTS, false)) {
                skipPage = true;
                PlayVideo.straightBack = true;
                // the page not seen for a moment on the way out
                root.setAlpha(0f);
                return;
            }
            rested = false;
            root.postDelayed(this::restOnce, REST_MS);
            return;
        }
        if (!left) hub.hideLoading();
        rest();
        if (then != null) then.run();
    }

    private void restOnce() {
        if (rested) return;
        rested = true;
        rest();
    }

    private void rest() {
        if (hub.isDestroyed()) return;
        addonEvents();
        find();
    }

    /** {@code f} full screen; Back from it, it goes on in the preview here (the owner, 2026-12-21). */
    private void openAddon(AddonEvents.Found f, List<AddonEvents.Found> all) {
        addonInWindow = null;
        stopPreview();
        hub.liveFrom = autoGoing || !f.event.type.isEmpty() && Stremio.live(f.event.type) ? f.addon : null;
        PlayVideo.straightBack = false;
        PlayVideo.addonGame = f.event.name;
        PlayVideo.addonGameId = f.event.id;
        PlayVideo.addonFor = g;
        PlayVideo.addonEvents = all;
        addonShown = f.event.name;
        wentFull = true;
        backTries = 0;
        // opened by itself it plays whatever kind its add-on calls it: some list their games as films, with a page
        if (autoGoing && !Stremio.live(f.event.type)) hub.watch(f.event.type, f.event.id, AddonEvents.nameOf(f), f.event.poster);
        else hub.details(f.event);
    }

    private void addonEvents() {
        final Context app = hub.getApplicationContext();
        new SafeThread(() -> {
            // every live catalog asked at once, not one after another (the owner, 2026-12-20: add-ons first and fast)
            java.util.concurrent.ExecutorService pool = Compat.pool("game-addons", 6);
            final List<AddonEvents.Found> got;
            try {
                got = AddonEvents.forGame(app, g, pool, 12000);
            } finally {
                pool.shutdownNow();
            }
            if (got.isEmpty()) return;
            // the add-on picked last time first (the owner, 2026-12-21: Sports Streams, the quickest, is his first)
            final String fav = Prefs.of(app).getString("game_addon_last", "");
            if (!fav.isEmpty()) {
                List<AddonEvents.Found> first = new ArrayList<>(), rest = new ArrayList<>();
                for (AddonEvents.Found f : got) (f.addon.equals(fav) ? first : rest).add(f);
                got.clear();
                got.addAll(first);
                got.addAll(rest);
            }
            hub.main.post(() -> {
                if (hub.isDestroyed() || !root.isAttachedToWindow()) return;
                // the one that opened by itself: the others' sources are in its player too
                if (autoGoing && PlayVideo.addonFor == g) PlayVideo.addonEvents = got;
                autoGoing = false;
                addonBox.removeAllViews();
                addonCount = got.size();
                if (!addonsOnly) addonsButton.setText(hub.getString(R.string.game_addons_btn) + "  " + got.size());
                addonsButton.setVisibility(View.VISIBLE);
                TextView h = Ui.text(hub, 12, Ui.bold, PlayHub.SOFT);
                h.setLetterSpacing(0.16f);
                h.setText(hub.getString(R.string.game_from_addons).toUpperCase(java.util.Locale.getDefault()));
                addonBox.addView(h, PlayHub.lp(-1, -2, 4, 14, 0, 6));
                for (final AddonEvents.Found f : got) {
                    String pic = f.event.poster.isEmpty() ? f.event.raw.optString("logo", "") : f.event.poster;
                    View r = hub.listRow(f.event.name, f.addon, pic, () -> {
                        // no lists: OK plays it in the window first, OK again full screen (the owner, 2026-12-21)
                        if (M3u.shown(app).isEmpty() && !f.event.id.equals(addonInWindow)) {
                            addonPreview(f);
                            return;
                        }
                        Prefs.of(app).edit().putString("game_addon_last", f.addon).apply();
                        openAddon(f, got);
                    });
                    // the one stood on, orange, as the rest of the page (the owner, 2026-12-07: it didn't show)
                    r.setOnFocusChangeListener(PlayHub.chainFocus(r.getOnFocusChangeListener(), (v, has) -> {
                        GradientDrawable g = new GradientDrawable();
                        g.setCornerRadius(Ui.dpf(14));
                        g.setColor(has ? Tint.fill() : 0x00000000);
                        v.setBackground(g);
                    }));
                    addonBox.addView(r, PlayHub.lp(-1, -2, 0, 0, 0, 6));
                    if (firstAddon == null) firstAddon = r;
                }
                // no lists: the add-ons where the channels were, the first one stood on; it opens by itself only
                // when Settings → Sports says so (the owner, 2026-12-21: the score page first, by default)
                if (firstAddon != null && M3u.shown(app).isEmpty()) {
                    addonsButton.setVisibility(View.GONE);
                    note.setText(hub.getString(R.string.game_in_addons, got.size()));
                    if (!autoAddon) {
                        autoAddon = true;
                        firstAddon.requestFocus();
                        // the window plays the first one, as it does a game's best channel
                        if (!wentFull && !autoPending && previewing == null && Prefs.of(app).getBoolean(AUTO, true)) addonPreview(got.get(0));
                    }
                }
            });
        }, "addon-events").start();
    }

    private void find() {
        final Context app = hub.getApplicationContext();
        // no lists (switched off, or none): no channels to look for; the add-ons' events take their place
        // (the owner, 2026-12-21)
        if (M3u.shown(app).isEmpty()) {
            note.setText(R.string.game_finding_addons);
            toolRow.setVisibility(View.GONE);
            list.setVisibility(View.GONE);
            removedBox.setVisibility(View.GONE);
            return;
        }
        // its own thread: the shared ones may be busy with Sports' scores, the guide, the covers, and
        // this waited its turn behind them (finding took long: owner, 2026-11-29)
        new SafeThread(() -> {
            final long t0 = android.os.SystemClock.elapsedRealtime();
            List<M3u.Channel> all = new ArrayList<>();
            for (M3u.Playlist p : M3u.shown(app)) all.addAll(M3u.channels(app, p));
            Sports.pins = Pins.all(app);
            Sports.blocked = Sports.blocked(app);
            Sports.langOver(app);
            Sports.orders.put(g.league, Sports.order(app, g.league));
            // a first few at once: the channels named for this game, and the owner's own; the rest after
            boolean early = false;
            try {
                List<M3u.Channel> few = Sports.quick(g, all);
                Trouble.note("SPORTS", "game: list " + all.size() + " read in " + (android.os.SystemClock.elapsedRealtime() - t0) + " ms, " + few.size() + " at a glance");
                if (!few.isEmpty()) {
                    final List<Sports.Feed> fast = Sports.feeds(g, few, null);
                    if (!fast.isEmpty()) {
                        early = true;
                        hub.main.post(() -> {
                            if (hub.isDestroyed() || !root.isAttachedToWindow() || moving != null) return;
                            if (shownFeeds == null) show(fast, true);
                        });
                    }
                }
            } catch (RuntimeException e) {
                Trouble.caught("feeds, quick look", e);
            }
            final boolean shownEarly = early;
            List<Sports.Feed> found;
            final List<Sports.Feed> gone = new ArrayList<>();
            try {
                found = Sports.feeds(g, all, gone);
            } catch (RuntimeException e) {
                // a fault in the search: said, and the page not left waiting forever
                Trouble.caught("feeds", e);
                found = new ArrayList<>();
            }
            final List<Sports.Feed> feeds = found;
            Trouble.note("SPORTS", "game: " + feeds.size() + " feeds in " + (android.os.SystemClock.elapsedRealtime() - t0) + " ms");
            final boolean guided = Guide.any();
            hub.main.post(() -> {
                if (hub.isDestroyed()) return;
                if (shownEarly && (moving != null || !root.isAttachedToWindow() || feeds.isEmpty())) return;
                show(feeds, !shownEarly || shownFeeds == null);
                lastGone = gone;
                showRemoved(gone);
                // a game on now and the list's copy an hour old: read again (its event channels are named
                // for today's games by now), then the feeds again with it
                if (EventGuide.near(g)) hub.net.execute(() -> {
                    List<Sports.Feed> again = null;
                    final List<Sports.Feed> gone3 = new ArrayList<>();
                    try {
                        if (M3u.freshen(app, 60 * 60_000L)) {
                            List<M3u.Channel> now = new ArrayList<>();
                            for (M3u.Playlist p : M3u.shown(app)) now.addAll(M3u.channels(app, p));
                            again = Sports.feeds(g, now, gone3);
                        }
                    } catch (RuntimeException e) {
                        Trouble.caught("list again for game", e);
                    }
                    final List<Sports.Feed> got = again;
                    hub.main.post(() -> {
                        if (hub.isDestroyed() || !root.isAttachedToWindow() || got == null || moving != null) return;
                        show(got, false);
                        lastGone = gone3;
                        showRemoved(gone3);
                    });
                });
                // the guide not in memory yet: read in the background, then the feeds again with it
                // (the channels the guide lists for this game: Vesper had them, this page didn't)
                if (!guided) hub.net.execute(() -> {
                    List<Sports.Feed> again = null;
                    final List<Sports.Feed> gone2 = new ArrayList<>();
                    try {
                        Guide.ready(app);
                        if (Guide.any()) again = Sports.feeds(g, all, gone2);
                    } catch (RuntimeException e) {
                        Trouble.caught("guide for game", e);
                    }
                    final List<Sports.Feed> got = again;
                    hub.main.post(() -> {
                        if (hub.isDestroyed() || !root.isAttachedToWindow() || got == null || moving != null) return;
                        if (!same(got, feeds)) {
                            show(got, false);
                            lastGone = gone2;
                            showRemoved(gone2);
                        }
                    });
                });
                // a game on now: the event channels as the server has them this minute (names, listings),
                // then the feeds again with them (the list and guide read hours ago point at old numbers)
                if (EventGuide.near(g)) {
                    note.setText(note.getText() + "  ·  " + hub.getString(R.string.game_checking_events));
                    hub.net.execute(() -> {
                        List<Sports.Feed> more;
                        try {
                            List<M3u.Channel> now = EventGuide.now(app, g, all);
                            more = Sports.feeds(g, now);
                        } catch (RuntimeException e) {
                            Trouble.caught("event channels", e);
                            more = null;
                        }
                        final List<Sports.Feed> got = more;
                        hub.main.post(() -> {
                            if (hub.isDestroyed() || !root.isAttachedToWindow() || got == null) return;
                            if (!same(got, feeds)) show(got, false);
                            else show(feeds, false);
                        });
                    });
                }
            });
        }, "game-find").start();
    }

    /** A feed's language, as its country and its name say: US and UK English, MX, LAT and ES Spanish… */
    static String language(Sports.Feed f) {
        // the owner's word first (a US channel in Spanish)
        for (M3u.Channel ch : f.versions.values()) {
            String o = Sports.langOver.get(ch.url);
            if (o != null) return o;
        }
        String n = " " + Sports.norm(f.name) + " ";
        // Spanish channels of US networks, and names that say so
        for (String w : new String[]{" deportes ", " tudn ", " univision ", " unimas ", " telemundo ", " galavision ", " vix ", " espanol ", " spanish ", " latino ", " latam ", " lat ", " esp "})
            if (n.contains(w)) return "es";
        if (n.contains(" english ") || n.contains(" eng ")) return "en";
        if (n.contains(" portugues ") || n.contains(" brasil ")) return "pt";
        if (n.contains(" arabic ") || n.contains(" arab ")) return "ar";
        if (n.contains(" french ") || n.contains(" francais ")) return "fr";
        switch (f.country) {
            case "US": case "GB": case "UK": case "CA": case "AU": case "IE": case "NZ": case "ZA": return "en";
            case "MX": case "AR": case "ES": case "CO": case "CL": case "PE": case "VE": case "EC": case "UY": case "PY": case "BO":
            case "CR": case "GT": case "HN": case "SV": case "NI": case "PA": case "DO": case "PR": case "CU": case "LAT": return "es";
            case "BR": case "PT": return "pt";
            case "FR": case "BE": return "fr";
            case "DE": case "AT": case "CH": return "de";
            case "IT": return "it";
            case "NL": return "nl";
            case "TR": return "tr";
            case "PL": return "pl";
            case "SA": case "AE": case "QA": case "EG": case "MA": case "DZ": case "TN": case "KW": case "JO": case "LB": return "ar";
            default: return "";
        }
    }

    /** A channel's language from its name and group (the player's Language button). */
    static String languageOf(String name, String group, String url) {
        String o = Sports.langOver.get(url);
        if (o != null) return o;
        Countries.Country k = Countries.of(name);
        if (k == null) k = Countries.of(group);
        return language(new Sports.Feed(name, k != null ? k.code : "", 0));
    }

    /** The languages offered when setting a channel's by hand. */
    static final String[] LANGS = {"en", "es", "pt", "fr", "de", "it", "ar", "nl", "tr", "pl"};

    /** The feeds in the language chosen (all when none is, or none come in it); the chips above, drawn for the ones there. */
    /** A language chosen on this page, this time (a US game opens on all of them otherwise). */
    private boolean langPicked;

    /** The feeds taken off, under the others: each with Preview, Watch and Put back. */
    private void showRemoved(List<Sports.Feed> gone) {
        removedBox.removeAllViews();
        if (gone.isEmpty()) return;
        // one row, folded: OK opens it (so they're never taken for the sources themselves)
        final LinearLayout inner = new LinearLayout(hub);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setVisibility(View.GONE);
        final String label = hub.getString(R.string.game_removed_head) + " (" + gone.size() + ")";
        final TextView h = hub.button("▸  " + label, false, null);
        h.setOnClickListener(v -> {
            boolean open = inner.getVisibility() != View.VISIBLE;
            inner.setVisibility(open ? View.VISIBLE : View.GONE);
            h.setText((open ? "▾  " : "▸  ") + label);
        });
        h.setTextSize(11);
        h.setPadding(Ui.dp(14), Ui.dp(6), Ui.dp(14), Ui.dp(6));
        removedBox.addView(h, PlayHub.lp(-2, -2, 0, 10, 0, 10));
        removedBox.addView(inner, new LinearLayout.LayoutParams(-1, -2));
        final List<M3u.Channel> order = new ArrayList<>();
        for (Sports.Feed f : gone) order.addAll(f.versions.values());
        for (final Sports.Feed f : gone) {
            final LinearLayout c = new LinearLayout(hub);
            c.setOrientation(LinearLayout.VERTICAL);
            c.setPadding(Ui.dp(12), Ui.dp(8), Ui.dp(12), Ui.dp(8));
            c.setAlpha(0.75f);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xFF15171E);
            bg.setCornerRadius(Ui.dpf(12));
            c.setBackground(bg);
            TextView n = Ui.text(hub, 12.5f, Ui.bold, PlayHub.INK);
            n.setEllipsize(TextUtils.TruncateAt.END);
            n.setText(f.name + (f.country.isEmpty() ? "" : "   " + f.country));
            c.addView(n, PlayHub.lp(-1, -2, 0, 0, 0, 6));
            LinearLayout chips = new LinearLayout(hub);
            chips.setGravity(Gravity.CENTER_VERTICAL);
            final M3u.Channel best = f.versions.values().iterator().next();
            TextView back = hub.button("↺  " + hub.getString(R.string.game_put_back), true, () -> {
                Sports.unblock(hub, g.league, f);
                android.widget.Toast.makeText(hub, hub.getString(R.string.game_put_back_done, f.name), android.widget.Toast.LENGTH_SHORT).show();
                find();
            });
            TextView look = hub.button("◱  " + hub.getString(R.string.game_preview), false, () -> {
                if (f.versions.containsValue(previewing)) stopPreview();
                else preview(best, order);
            });
            TextView watch = hub.button("▶  " + hub.getString(R.string.game_watch), false, () -> watchFrom(best, order));
            for (TextView b : new TextView[]{back, look, watch}) {
                b.setTextSize(11);
                b.setPadding(Ui.dp(14), Ui.dp(6), Ui.dp(14), Ui.dp(6));
                ((LinearLayout.LayoutParams) b.getLayoutParams()).rightMargin = Ui.dp(8);
                chips.addView(b);
            }
            c.addView(chips);
            inner.addView(c, PlayHub.lp(-1, -2, 0, 0, 0, 10));
        }
    }

    /** The same feeds, in the same order (by their first channel). */
    private static boolean same(List<Sports.Feed> a, List<Sports.Feed> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            M3u.Channel x = a.get(i).versions.isEmpty() ? null : a.get(i).versions.values().iterator().next();
            M3u.Channel y = b.get(i).versions.isEmpty() ? null : b.get(i).versions.values().iterator().next();
            if (x == null || y == null || !x.url.equals(y.url) || !x.name.equals(y.name)) return false;
        }
        return true;
    }

    /** The feeds on the page; {@code first}: the first time (focus and the preview go to the best). */
    private void show(List<Sports.Feed> feeds, boolean first) {
        if (feeds.isEmpty()) {
            String nets = TextUtils.join(", ", g.networks);
            note.setText(nets.isEmpty() ? hub.getString(R.string.home_no_channel_no_net) : hub.getString(R.string.home_no_channel_for_game, nets));
            return;
        }
        if (!first && shownFeeds != null && same(shownFeeds, feeds)) return;
        // a card being moved: the list stays as it is under it (the new order shows next time)
        if (!first && moving != null) return;
        shownFeeds = feeds;
        foundFeeds = feeds;
        feeds = arranged(feeds);
        // the channel previewing (carried over from the board, say): its feed first in the list (the owner, 2026-12-05)
        if (previewing != null) {
            for (int i = 1; i < feeds.size(); i++) {
                boolean has = false;
                for (M3u.Channel c : feeds.get(i).versions.values()) if (c.url.equals(previewing.url)) has = true;
                if (has) {
                    feeds = new ArrayList<>(feeds);
                    feeds.add(0, feeds.remove(i));
                    break;
                }
            }
        }
        // two groups, as the phone's (the owner, 2026-12-06): the game's own streams, then the channels
        {
            List<Sports.Feed> game = new ArrayList<>(), chans = new ArrayList<>();
            for (Sports.Feed f : feeds) (isGameFeed(f.name) ? game : chans).add(f);
            gameCount = game.size();
            feeds = new ArrayList<>(game);
            feeds.addAll(chans);
        }
        final List<Sports.Feed> all = feeds;
        // the languages live in the player now (owner, 2026-11-29): the page shows every source
        langScroll.setVisibility(View.GONE);
        note.setText(hub.getString(R.string.game_n_feeds, feeds.size()));
        boolean had = list.hasFocus() || langRow.hasFocus();
        list.removeAllViews();
        looks.clear();
        names.clear();
        feedOf.clear();
        qualChips.clear();
        cardOf.clear();
        langPill.clear();
        cardKey.clear();
        cardFeed.clear();
        if (moving != null) hub.grab = null;
        moving = null;
        // every version of every feed, in order: what CH+ / CH- step through once one plays
        final List<M3u.Channel> order = new ArrayList<>();
        for (Sports.Feed f : feeds) order.addAll(f.versions.values());
        View top = null;
        for (int k = 0; k < feeds.size(); k++) {
            Sports.Feed f = feeds.get(k);
            if (k == 0 && gameCount > 0) list.addView(groupHead("THIS GAME", gameCount), PlayHub.lp(-1, -2, 0, 4, 0, 6));
            if (k == gameCount) list.addView(groupHead("CHANNELS", feeds.size() - gameCount), PlayHub.lp(-1, -2, 0, k == 0 ? 4 : 10, 0, 6));
            View c = card(f, order);
            list.addView(c, PlayHub.lp(-1, -2, 0, 0, 0, 6));
            if (top == null) top = c.findViewWithTag("first");
        }
        // also with focus nowhere (the list made again while the full screen was up): Back then left the app's page
        if (top != null && (first || had || hub.getCurrentFocus() == null)) top.requestFocus();
        // the channel carried over from the board's preview: the same one found in this list, marked playing there
        if (previewing != null) for (M3u.Channel c : order) if (c != previewing && c.url.equals(previewing.url)) {
            previewing = c;
            previewOrder = order;
            break;
        }
        paintLooks();
        // the first feed starts in the preview by itself, muted (owner, 2026-11-28, as Vesper's)
        // after a moment on the page: passing through games quickly doesn't open stream after stream;
        // never on an account with a single connection: the preview would hold it, and Watch on
        // another feed would then be turned away while the server still counts it
        if (autoFull && !order.isEmpty()) {
            // picked from another game's full screen: full screen straight away; if it won't play, back here to the channels
            autoFull = false;
            final List<M3u.Channel> o = order;
            root.post(() -> {
                if (!root.isAttachedToWindow() && !hub.isDestroyed()) return;
                PlayVideo.exitOnFail = true;
                watchFrom(o.get(0), o);
            });
            return;
        }
        if (!order.isEmpty() && (first || previewing == null) && !g.state.equals("post") && Prefs.of(root.getContext()).getBoolean(AUTO, true)) root.postDelayed(() -> {
            // not behind the add-on that opens by itself; when none does, then
            Runnable best = () -> {
                if (root.isAttachedToWindow() && !wentFull && previewing == null && !order.isEmpty()) preview(order.get(0), order);
            };
            if (autoPending) afterAuto = best;
            else best.run();
        }, 1_500);
    }

    /**
     * One channel as one line (the owner, 2026-12-03): its logo, its name, how likely and its country; on the right
     * its language, the best copy and what OK does. OK previews it, OK on the one previewing: full screen; the copies
     * (FHD, HD…) are picked by holding OK, or in the player.
     */
    private View card(Sports.Feed f, List<M3u.Channel> order) {
        final M3u.Channel best = f.versions.values().iterator().next();
        LinearLayout c = new LinearLayout(hub);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(Ui.dp(10), Ui.dp(8), Ui.dp(12), Ui.dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF1A1D26);
        bg.setCornerRadius(Ui.dpf(12));
        c.setBackground(bg);
        c.setFocusable(true);
        c.setClickable(true);
        c.setTag(cardOf.isEmpty() ? "first" : null);
        // the logo in a dark rounded square, all the same size (the owner, 2026-12-06, as the phone's)
        FrameLayout lg = new FrameLayout(hub);
        GradientDrawable lb = PlayHub.pill(0xFF0E0E10, 9);
        lb.setStroke(Ui.dp(1), 0x1AFFFFFF);
        lg.setBackground(lb);
        lg.setClipToOutline(true);
        ImageView logo = new ImageView(hub);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setPadding(Ui.dp(5), Ui.dp(5), Ui.dp(5), Ui.dp(5));
        lg.addView(logo, PlayHub.match());
        if (best.logo != null && !best.logo.isEmpty()) hub.art.into(logo, best.logo, Ui.dp(72));
        c.addView(lg, new LinearLayout.LayoutParams(Ui.dp(40), Ui.dp(40)));
        final String[] tf = feedTitle(f.name);
        LinearLayout mid = new LinearLayout(hub);
        mid.setOrientation(LinearLayout.VERTICAL);
        TextView n = Ui.text(hub, 12.5f, Ui.bold, PlayHub.INK);
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.END);
        n.setText(tf[0]);
        mid.addView(n);
        names.put(best, n);
        TextView sure = Ui.text(hub, 10, Ui.regular, f.score >= 10 ? 0xFF7BE495 : PlayHub.FAINT);
        String said = hub.getString(f.score >= 10 ? R.string.game_very_likely : f.score >= 5 ? R.string.game_likely : R.string.game_maybe);
        // the competition's usual network (Usual): said so, rather than as sure as a listed game
        String[] usual = Usual.BY_LEAGUE.get(g.league);
        if (usual != null) for (String u : usual) if (Usual.own(best.name, u)) {
            said = hub.getString(R.string.game_usual, g.league);
            break;
        }
        sure.setSingleLine(true);
        sure.setEllipsize(TextUtils.TruncateAt.END);
        // under the name: where it comes from ("US (ESPN+ 132)"), else its category in the list, else how likely
        String from = tf[1].isEmpty() ? best.group.replaceFirst("^\\s*[A-Za-z]{2,5}\\s*[|:\\-–]\\s*", "").trim() : tf[1];
        sure.setTextColor(from.isEmpty() ? sure.getCurrentTextColor() : PlayHub.SOFT);
        String said2 = from.isEmpty() ? said : from;
        sure.setText(f.country.isEmpty() ? said2 : said2 + "  ·  " + f.country);
        mid.addView(sure);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(0, -2, 1f);
        ml.leftMargin = Ui.dp(10);
        c.addView(mid, ml);
        String lang = language(f);
        TextView lp = Ui.text(hub, 9.5f, Ui.bold, PlayHub.SOFT);
        lp.setText(lang.isEmpty() ? "" : PlayerSubs.name(hub, lang));
        lp.setVisibility(lang.isEmpty() ? View.GONE : View.VISIBLE);
        lp.setPadding(Ui.dp(6), Ui.dp(2), Ui.dp(6), Ui.dp(2));
        lp.setBackground(PlayHub.pill(0x1AFFFFFF, 6));
        c.addView(lp, PlayHub.lp(-2, -2, 6, 0, 0, 0));
        langPill.put(f, lp);
        // no HD / SD on the line (the owner, 2026-12-06): the player's own button picks the copy
        // what OK does: Preview, or on the one previewing, Full screen (painted by paintLooks)
        TextView look = Ui.text(hub, 10, Ui.semibold, PlayHub.SOFT);
        look.setText("◱  " + hub.getString(R.string.game_preview));
        c.addView(look, PlayHub.lp(-2, -2, 10, 0, 0, 0));
        looks.put(best, look);
        c.setOnClickListener(v -> {
            if (dead.contains(best) && previewing == null) {
                watchFrom(best, order);
                return;
            }
            if (best == previewing || f.versions.containsValue(previewing)) watchFrom(previewing, order);
            else preview(best, order);
        });
        c.setOnFocusChangeListener((v, has) -> {
            // no zoom (the owner, 2026-12-05: the card grew and its left corner was cut); an orange edge says where
            GradientDrawable d = (GradientDrawable) v.getBackground();
            boolean on = previewing != null && (best == previewing || f.versions.containsValue(previewing));
            d.setColor(on ? (has ? 0xFF4A2E22 : 0xFF2E2019) : has ? 0xFF2A3042 : 0xFF1A1D26);
            if (android.os.Build.VERSION.SDK_INT >= 23) {
                GradientDrawable edge = new GradientDrawable();
                edge.setCornerRadius(Ui.dpf(12));
                edge.setStroke(Ui.dp(3), PlayHub.ringColor(hub));
                v.setForeground(has ? edge : null);
            }
        });
        feedOf.put(best, f.versions.values());
        // the player's resolution button: this feed's versions
        {
            List<String> labels = new ArrayList<>();
            for (String k : f.versions.keySet()) labels.add(k.replace("·", "").isEmpty() ? "·" : k.replace("·", ""));
            PlayVideo.offerVersions(M3u.lists(hub), labels, new ArrayList<>(f.versions.values()));
        }
        cardOf.put(best, c);
        final View card = c;
        cardKey.put(card, f.key());
        cardFeed.put(card, f);
        c.setOnLongClickListener(v -> {
            offerRemove(f, best, card, v, order);
            return true;
        });
        return c;
    }

    /** Each card's name (orange while it plays); how many lead the list under THIS GAME. */
    private final Map<M3u.Channel, TextView> names = new java.util.HashMap<>();
    private int gameCount;

    private TextView groupHead(String t, int n) {
        TextView h = Ui.text(hub, 10.5f, Ui.heavy, Tint.main);
        h.setLetterSpacing(0.14f);
        h.setText(t + "   " + n);
        h.setPadding(Ui.dp(4), 0, 0, 0);
        return h;
    }

    private static final java.util.regex.Pattern VS = java.util.regex.Pattern.compile(" (vs\\.?|v|x|at|@|-) ", java.util.regex.Pattern.CASE_INSENSITIVE);

    /** "US (ESPN+ 132) | Soccer: A vs. B" is {"A vs. B", "US (ESPN+ 132)"}; a channel's own name stays, nothing under it. */
    static String[] feedTitle(String name) {
        List<String> parts = new ArrayList<>();
        for (String p : name.split("\\|")) if (!p.trim().isEmpty()) parts.add(p.trim());
        if (parts.size() < 2) return new String[]{name.trim(), ""};
        int at = -1;
        for (int k = 0; k < parts.size() && at < 0; k++) if (VS.matcher(" " + parts.get(k) + " ").find()) at = k;
        if (at < 0) {
            at = 0;
            for (int k = 1; k < parts.size(); k++) if (parts.get(k).length() > parts.get(at).length()) at = k;
        }
        String title = parts.get(at).replaceFirst("^[A-Za-z ]{2,14}:\\s*", "");
        StringBuilder rest = new StringBuilder();
        for (int k = 0; k < parts.size(); k++) {
            if (k == at || parts.get(k).matches("[\\d\\-./: ]+")) continue;
            if (rest.length() > 0) rest.append(" · ");
            rest.append(parts.get(k));
        }
        return new String[]{title, rest.toString()};
    }

    /** A stream of the game itself (its name says "vs", or both sides), not a channel. */
    private boolean isGameFeed(String name) {
        String n = " " + name.toLowerCase(java.util.Locale.ROOT) + " ";
        if (VS.matcher(n).find()) return true;
        return hasTeam(n, g.home) && hasTeam(n, g.away);
    }

    private static boolean hasTeam(String n, String team) {
        if (team == null) return false;
        java.util.Set<String> skip = new java.util.HashSet<>(java.util.Arrays.asList("city", "united", "real", "club", "sporting", "atlético", "atletico"));
        for (String w : team.toLowerCase(java.util.Locale.ROOT).split("\\s+")) if (w.length() >= 4 && !skip.contains(w) && n.contains(w)) return true;
        return false;
    }

    /** A feed's versions, by its first (the Preview button's); each version's own chip; a card's chips being made. */
    private final Map<M3u.Channel, java.util.Collection<M3u.Channel>> feedOf = new java.util.HashMap<>();
    private final Map<M3u.Channel, TextView> qualChips = new java.util.HashMap<>();
    private final Map<M3u.Channel, View> cardOf = new java.util.HashMap<>();
    /** The colour of what's playing (in the preview): a quality chip, its card's edge. */

    private void paintChip(TextView b, M3u.Channel ch) {
        boolean on = ch == previewing, has = b.hasFocus();
        GradientDrawable g = PlayHub.pill(has ? Ui.RING_TOP : on ? 0x665CC8FF : 0x24FFFFFF, 22);
        if (has && on) g.setStroke(Ui.dp(2), PlayHub.ringColor(hub));
        b.setBackground(g);
        b.setTextColor(has ? 0xFF111111 : PlayHub.INK);
    }
    private final List<View> chipsOf = new ArrayList<>();

    /** Each card's feed, as Move saves the order. */
    private final Map<View, String> cardKey = new java.util.HashMap<>();
    private final Map<View, Sports.Feed> cardFeed = new java.util.HashMap<>();
    /** The card being moved (Up / Down move it, OK leaves it there). */
    private View moving;

    private void offerRemove(final Sports.Feed f, final M3u.Channel ch, final View card, final View button, final List<M3u.Channel> order) {
        String name = Countries.shown(hub, ch.name);
        final boolean copies = f.versions.size() > 1;
        List<String> items = new ArrayList<>();
        if (copies) items.add(hub.getString(R.string.game_pick_copy));
        items.add(hub.getString(R.string.game_move));
        items.add(hub.getString(R.string.game_set_lang));
        items.add(hub.getString(R.string.pin_add));
        items.add(hub.getString(R.string.game_remove_league, g.league));
        items.add(hub.getString(R.string.game_remove_all));
        new android.app.AlertDialog.Builder(hub, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(name)
                .setItems(items.toArray(new String[0]), (d, w000) -> {
                    if (copies && w000 == 0) {
                        pickCopy(f, order);
                        return;
                    }
                    int w00 = copies ? w000 - 1 : w000;
                    if (w00 == 0) {
                        startMove(card, button);
                        return;
                    }
                    if (w00 == 1) {
                        chooseLang(f);
                        return;
                    }
                    int w0 = w00 - 1;
                    // as in Live TV: give the channel a sport or a competition, so its games find it
                    if (w0 == 1) {
                        Pins.menu(hub.act, ch);
                        return;
                    }
                    int w = w0 - 2;
                    Sports.block(hub, w == 0 ? g.league : null, f);
                    // straight into Removed, so it's plain where it went
                    if (!lastGone.contains(f)) lastGone.add(f);
                    showRemoved(lastGone);
                    if (ch == previewing) stopPreview();
                    View next = null;
                    int at = list.indexOfChild(card);
                    if (at >= 0) {
                        list.removeView(card);
                        if (list.getChildCount() > 0) next = list.getChildAt(Math.min(at, list.getChildCount() - 1));
                    }
                    // on the card that took its place, once the dialog has gone (it put focus back on the card
                    // removed, and focus fell to the bottom of the page)
                    final View then = next;
                    list.postDelayed(() -> {
                        if (then == null || !then.isAttachedToWindow()) return;
                        ArrayList<View> fs = new ArrayList<>();
                        then.addFocusables(fs, View.FOCUS_DOWN);
                        if (!fs.isEmpty()) fs.get(0).requestFocus();
                    }, 120);
                    android.widget.Toast.makeText(hub, hub.getString(R.string.game_removed, name), android.widget.Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(R.string.play_cancel, null)
                .show();
    }

    /** Which copy of a channel plays (UHD, FHD, HD…): OK previews it, as the quality chips did. */
    private void pickCopy(final Sports.Feed f, final List<M3u.Channel> order) {
        final List<M3u.Channel> chs = new ArrayList<>(f.versions.values());
        List<String> labels = new ArrayList<>();
        for (Map.Entry<String, M3u.Channel> v : f.versions.entrySet()) {
            String q = v.getKey().replace("·", "").trim();
            labels.add((v.getValue() == previewing ? "▶  " : "") + (q.isEmpty() ? hub.getString(R.string.game_copy_plain) : q));
        }
        new android.app.AlertDialog.Builder(hub, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(hub.getString(R.string.game_pick_copy) + "  ·  " + f.name)
                .setItems(labels.toArray(new String[0]), (d, w) -> {
                    M3u.Channel ch = chs.get(w);
                    if (ch == previewing) watchFrom(ch, order);
                    else preview(ch, order);
                })
                .setNegativeButton(R.string.play_cancel, null)
                .show();
    }

    /** Move, as the apps' Move: Up and Down carry the card, OK leaves it; the order is this competition's from then on. */
    /** This channel's language, by hand: Automatic, English, Español… */
    private void chooseLang(final Sports.Feed f) {
        final String[] names = new String[LANGS.length + 1];
        names[0] = hub.getString(R.string.ws_automatic);
        for (int i = 0; i < LANGS.length; i++) names[i + 1] = PlayerSubs.name(hub, LANGS[i]);
        new android.app.AlertDialog.Builder(hub, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(hub.getString(R.string.game_set_lang) + "  ·  " + f.name)
                .setItems(names, (d, w) -> {
                    Sports.setLang(hub, f, w == 0 ? "" : LANGS[w - 1]);
                    String now = language(f);
                    TextView pill = langPill.get(f);
                    if (pill != null) {
                        pill.setText(now.isEmpty() ? "" : PlayerSubs.name(hub, now));
                        pill.setVisibility(now.isEmpty() ? View.GONE : View.VISIBLE);
                    }
                })
                .setNegativeButton(R.string.play_cancel, null)
                .show();
    }

    private final Map<Sports.Feed, TextView> langPill = new java.util.HashMap<>();

    private void startMove(final View card, final View button) {
        moving = card;
        final android.graphics.drawable.Drawable was = card.getBackground();
        GradientDrawable lit = new GradientDrawable();
        lit.setColor(0xFF232838);
        lit.setCornerRadius(Ui.dpf(12));
        lit.setStroke(Ui.dp(2), PlayHub.accent(hub));
        card.setBackground(lit);
        card.animate().scaleX(1.03f).scaleY(1.03f).setDuration(120).start();
        android.widget.Toast.makeText(hub, R.string.game_move_hint, android.widget.Toast.LENGTH_LONG).show();
        button.requestFocus();
        // the remote's keys come here first while moving (home's own handling took Up / Down before the card saw them)
        hub.grab = code -> {
            if (moving != card) {
                hub.grab = null;
                return false;
            }
            switch (code) {
                case android.view.KeyEvent.KEYCODE_DPAD_UP:
                case android.view.KeyEvent.KEYCODE_DPAD_DOWN: {
                    int i = list.indexOfChild(card), to = code == android.view.KeyEvent.KEYCODE_DPAD_UP ? i - 1 : i + 1;
                    if (i < 0 || to < 0 || to >= list.getChildCount()) return true;
                    android.view.ViewGroup.LayoutParams lp = card.getLayoutParams();
                    list.removeView(card);
                    list.addView(card, to, lp);
                    button.requestFocus();
                    card.post(() -> card.requestRectangleOnScreen(new android.graphics.Rect(0, 0, card.getWidth(), card.getHeight()), false));
                    saveOrder();
                    return true;
                }
                case android.view.KeyEvent.KEYCODE_DPAD_CENTER:
                case android.view.KeyEvent.KEYCODE_ENTER:
                case android.view.KeyEvent.KEYCODE_BACK:
                    moving = null;
                    hub.grab = null;
                    card.setBackground(was);
                    card.animate().scaleX(1f).scaleY(1f).setDuration(120).start();
                    saveOrder();
                    android.widget.Toast.makeText(hub, hub.getString(R.string.game_moved, g.league), android.widget.Toast.LENGTH_SHORT).show();
                    return true;
                default:
                    // Left, Right and the rest: held while moving
                    return true;
            }
        };
    }

    private void saveOrder() {
        List<String> keys = new ArrayList<>();
        for (int i = 0; i < list.getChildCount(); i++) {
            Sports.Feed f = cardFeed.get(list.getChildAt(i));
            if (f == null) continue;
            for (String k : f.keys()) if (!keys.contains(k)) keys.add(k);
        }
        Sports.setOrder(hub, g.league, keys);
    }

    /** First OK on a source: it plays in the corner, muted. OK on the same one again: full screen, Up / Down through the game's options. */
    /** The channels the preview steps through (its game's), for full screen from the picture itself. */
    private List<M3u.Channel> previewOrder = new ArrayList<>();

    /** A player already playing {@code ch} (the full screen's) shown in the preview, its sound on. */
    /** A player handed over from the board's preview, for the game {@link #carryGame}, playing {@link #carryCh}. */
    static androidx.media3.exoplayer.ExoPlayer carry;
    static M3u.Channel carryCh;
    static String carryGame;

    private void adopt(final androidx.media3.exoplayer.ExoPlayer p, M3u.Channel ch, List<M3u.Channel> order) {
        previewOrder = order;
        previewing = ch;
        pv = p;
        PlayVideo.preview = p;
        cap.setText(Countries.shown(hub, ch.name));
        try {
            p.setVideoTextureView(tex);
            p.setVolume(1f);
            p.setPlayWhenReady(true);
        } catch (RuntimeException e) {
            Trouble.caught("preview back", e);
        }
        boolean ready = p.getPlaybackState() == androidx.media3.common.Player.STATE_READY;
        blank.setVisibility(View.GONE);
        spin.setVisibility(ready ? View.GONE : View.VISIBLE);
        state.setVisibility(ready ? View.GONE : View.VISIBLE);
        p.addListener(new androidx.media3.common.Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int st) {
                if (pv != p) return;
                boolean r = st == androidx.media3.common.Player.STATE_READY;
                spin.setVisibility(r ? View.GONE : View.VISIBLE);
                state.setVisibility(r ? View.GONE : View.VISIBLE);
            }

            @Override
            public void onPlayerError(androidx.media3.common.PlaybackException e) {
                if (pv != p) return;
                deadFeed(previewing, previewOrder, Why.words(hub, e));
            }
        });
        paintLooks();
    }

    private void preview(M3u.Channel ch, List<M3u.Channel> order) {
        final Context app = hub.getApplicationContext();
        if (ch == previewing) return;
        previewOrder = order;
        stopPreview();
        previewing = ch;
        paintLooks();
        cap.setText(Countries.shown(hub, ch.name));
        spin.setVisibility(View.VISIBLE);
        state.setVisibility(View.VISIBLE);
        state.setText(R.string.play_loading);
        try {
            PlayVideo.Item it = PlayHub.channelItems(app, java.util.Collections.singletonList(ch)).get(0);
            androidx.media3.exoplayer.ExoPlayer p = new androidx.media3.exoplayer.ExoPlayer.Builder(hub,
                    PlayVideo.renderers(hub))
                    .setLoadControl(PlayVideo.loadControl(hub))
                    .build();
            pv = p;
            p.setVideoTextureView(tex);
            PlayVideo.preview = p;
            p.setVolume(Prefs.of(hub).getBoolean(SOUND, false) ? 1f : 0f);
            p.addListener(new androidx.media3.common.Player.Listener() {
                @Override
                public void onPlaybackStateChanged(int st) {
                    if (pv != p) return;
                    boolean ready = st == androidx.media3.common.Player.STATE_READY;
                    if (ready) {
                        blank.setVisibility(View.GONE);
                        PlayVideo.wayWorked(hub);
                    }
                    spin.setVisibility(ready ? View.GONE : View.VISIBLE);
                    state.setVisibility(ready ? View.GONE : View.VISIBLE);
                }

                @Override
                public void onPlayerError(androidx.media3.common.PlaybackException e) {
                    if (pv != p) return;
                    spin.setVisibility(View.GONE);
                    state.setVisibility(View.VISIBLE);
                    // no picture: why, as Vesper says it (the account's connections all in use, most often)
                    String why = Why.words(hub, e);
                    // the next way to ask (other ending, another player's name), while no way has worked yet
                    // and the server refused rather than said the channel is gone
                    if (flipped < PlayVideo.LIVE_WAYS - 1 && PlayVideo.wayWorth(hub, e)) {
                        flipped++;
                        PlayVideo.nextLiveWay(hub, it.url);
                        M3u.Channel again = previewing;
                        previewing = null;
                        preview(again, order);
                        state.setText(hub.getString(R.string.game_trying_way, flipped + 1));
                        return;
                    }
                    // this feed is dead: marked, and the next one tried by itself
                    deadFeed(previewing, order, why);
                }
            });
            p.setMediaSource(PlayVideo.source(app, it));
            p.prepare();
            p.setPlayWhenReady(true);
            // no picture after a while: the other ending, once
            box.postDelayed(() -> {
                if (pv != p || p.getPlaybackState() == androidx.media3.common.Player.STATE_READY) return;
                if (flipped >= PlayVideo.LIVE_WAYS - 1 || PlayVideo.wayKnown(hub)) {
                    deadFeed(previewing, order, null);
                    return;
                }
                {
                    flipped++;
                    PlayVideo.nextLiveWay(hub, it.url);
                    M3u.Channel again = previewing;
                    previewing = null;
                    preview(again, order);
                        state.setText(hub.getString(R.string.game_trying_way, flipped + 1));
                }
            }, 9_000);
        } catch (RuntimeException | LinkageError e) {
            spin.setVisibility(View.GONE);
            state.setVisibility(View.VISIBLE);
            state.setText(R.string.game_preview_failed);
        }
    }

    /**
     * Full screen on {@code ch}. When the preview is already playing it, its player goes along to
     * the full screen (one connection, not two); any other preview stops first.
     */
    /** Gone full screen from here: on the way back, the preview takes its player again. */
    private boolean wentFull;
    private int backTries;

    private void watchFrom(M3u.Channel ch, List<M3u.Channel> order) {
        PlayVideo.game = g;
        wentFull = true;
        backTries = 0;
        List<PlayVideo.Item> items = PlayHub.channelItems(hub.getApplicationContext(), order);
        int at = Math.max(0, order.indexOf(ch));
        boolean internal = Prefs.of(hub).getString(PlayHub.PLAYER, "internal").equals("internal");
        // only a preview that's playing (or on its way) goes along; one that failed is let go
        int st = pv != null ? pv.getPlaybackState() : 0;
        boolean going = st == androidx.media3.common.Player.STATE_READY || st == androidx.media3.common.Player.STATE_BUFFERING;
        if (internal && ch == previewing && pv != null && going && pv.getPlayerError() == null && at < items.size()) {
            PlayVideo.handOff = pv;
            PlayVideo.handOffUrl = items.get(at).url;
            pv = null;
            stopPreview();
            PlayHub.playOptions(hub.act, items, at);
            return;
        }
        // another channel than the preview's: the preview's connection is closed first and the
        // server given a moment to let it go (an account with one connection turned the new one away)
        boolean had = pv != null;
        stopPreview();
        if (!had) {
            PlayHub.playOptions(hub.act, items, at);
            return;
        }
        root.postDelayed(() -> {
            if (!hub.isDestroyed()) PlayHub.playOptions(hub.act, items, at);
        }, M3u.maxConnections(hub) == 1 ? 4_000 : 1_500);
    }

    /** Feeds that showed nothing here, and how many were skipped by themselves. */
    private final java.util.Set<M3u.Channel> dead = new java.util.HashSet<>();
    private int hops;

    /** {@code ch} plays nothing: its button says so, and the next feed not known dead previews (three at most). */
    private void deadFeed(M3u.Channel ch, List<M3u.Channel> order, String why) {
        if (ch == null) return;
        dead.add(ch);
        TextView b = looks.get(ch);
        if (b != null) {
            b.setText("✕  " + hub.getString(R.string.game_feed_dead));
            b.setAlpha(0.6f);
        }
        stopPreview();
        state.setText(why != null ? why : hub.getString(R.string.game_preview_failed));
        if (hops >= 2) return;
        for (M3u.Channel next : order) {
            if (dead.contains(next) || !looks.containsKey(next)) continue;
            hops++;
            preview(next, order);
            state.setText(hub.getString(R.string.game_next_feed));
            return;
        }
    }

    /** The other ending tried already on this page. */
    private int flipped;
    private List<Sports.Feed> shownFeeds;
    /** The feeds as found, before the sort and the region picked. */
    private List<Sports.Feed> foundFeeds;
    private TextView regionButton, addonsButton;
    /** Sort, Recheck, regions: put away with no lists. */
    private View toolRow;
    private ScrollView channelScroll;

    /** The add-ons' events alone at the top (the channels put aside), or the channels back (the owner, 2026-12-05). */
    private boolean addonsOnly;
    private int addonCount;

    private void toAddons() {
        if (addonBox.getChildCount() < 2) return;
        addonsOnly = !addonsOnly;
        list.setVisibility(addonsOnly ? View.GONE : View.VISIBLE);
        removedBox.setVisibility(addonsOnly ? View.GONE : View.VISIBLE);
        addonsButton.setText(addonsOnly ? hub.getString(R.string.game_channels_btn) : hub.getString(R.string.game_addons_btn) + "  " + addonCount);
        channelScroll.scrollTo(0, 0);
        View first = addonsOnly ? addonBox.getChildAt(1) : list.getChildCount() > 0 ? list.getChildAt(0) : null;
        if (first == null) return;
        ArrayList<View> fs = new ArrayList<>();
        first.addFocusables(fs, View.FOCUS_DOWN);
        if (!fs.isEmpty()) fs.get(0).requestFocus();
    }
    /** Sort: 0 best match (as found), 1 best picture, 2 by name. Kept. */
    private static final String FEED_SORT = "game_feed_sort";
    /** A region picked (a country code), "" for all; this visit only. */
    private String region = "";

    private TextView tool(String label, Runnable click) {
        final TextView b = hub.button(label, false, click);
        b.setTextSize(11);
        b.setPadding(Ui.dp(14), Ui.dp(6), Ui.dp(14), Ui.dp(6));
        // dark with a light edge at rest, orange in focus (the owner, 2026-12-07: prettier, orange)
        final Runnable paint = () -> {
            boolean has = b.hasFocus();
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(Ui.dpf(22));
            g.setColor(has ? Tint.fill() : 0x1FFFFFFF);
            if (!has) g.setStroke(Ui.dp(1), 0x40FFFFFF);
            b.setBackground(g);
            b.setTextColor(0xFFFFFFFF);
        };
        paint.run();
        b.setOnFocusChangeListener((v, has) -> paint.run());
        ((LinearLayout.LayoutParams) b.getLayoutParams()).rightMargin = Ui.dp(8);
        return b;
    }

    private String regionLabel() {
        return (region.isEmpty() ? hub.getString(R.string.game_langs_all) : PlayerSubs.name(hub, region)) + "  ▾";
    }

    /** Where a feed is from: the country the search gave it, else the one its name or its group says (UK, MX, LAT…). */
    private static String regionOf(Sports.Feed f) {
        if (!f.country.isEmpty()) return f.country;
        for (M3u.Channel c : f.versions.values()) {
            Countries.Country k = Countries.of(c.name);
            if (k == null) k = Countries.of(c.group);
            if (k != null) return k.code;
        }
        return "";
    }

    private static String countryName(String code) {
        Countries.Country c = Countries.byCode(code);
        return c == null ? code : (c.flag.isEmpty() ? "" : c.flag + "  ") + c.name;
    }

    private void chooseSort() {
        final int now = Prefs.of(hub).getInt(FEED_SORT, 0);
        String[] items = {hub.getString(R.string.game_sort_best), hub.getString(R.string.game_sort_quality), hub.getString(R.string.game_sort_name)};
        for (int i = 0; i < items.length; i++) if (i == now) items[i] = "✓  " + items[i];
        new android.app.AlertDialog.Builder(hub, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(R.string.game_sort)
                .setItems(items, (d, w) -> {
                    Prefs.of(hub).edit().putInt(FEED_SORT, w).apply();
                    again();
                })
                .show();
    }

    private void chooseRegion() {
        if (foundFeeds == null) return;
        final java.util.LinkedHashMap<String, Integer> n = new java.util.LinkedHashMap<>();
        for (Sports.Feed f : foundFeeds) {
            // by language now (the owner, 2026-12-05: English, Spanish… rather than countries)
            String r = language(f);
            if (!r.isEmpty()) n.put(r, n.containsKey(r) ? n.get(r) + 1 : 1);
        }
        final List<String> codes = new ArrayList<>();
        List<String> items = new ArrayList<>();
        codes.add("");
        items.add((region.isEmpty() ? "✓  " : "") + hub.getString(R.string.game_langs_all) + "  " + foundFeeds.size());
        for (Map.Entry<String, Integer> e : n.entrySet()) {
            codes.add(e.getKey());
            items.add((e.getKey().equals(region) ? "✓  " : "") + PlayerSubs.name(hub, e.getKey()) + "  " + e.getValue());
        }
        new android.app.AlertDialog.Builder(hub, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(R.string.game_langs_all)
                .setItems(items.toArray(new String[0]), (d, w) -> {
                    region = codes.get(w);
                    regionButton.setText(regionLabel());
                    again();
                })
                .show();
    }

    /** The list shown again with the sort and region picked. */
    private void again() {
        if (foundFeeds == null) return;
        shownFeeds = null;
        show(foundFeeds, true);
    }

    /** The channels looked for again, from a fresh read of the list. */
    private void recheck() {
        note.setText(R.string.game_rechecking);
        stopPreview();
        shownFeeds = null;
        final Context app = hub.getApplicationContext();
        // the list read again first when its copy is over ten minutes old (gentle with the provider)
        new SafeThread(() -> {
            try {
                M3u.freshen(app, 10 * 60_000L);
            } catch (RuntimeException e) {
                Trouble.caught("recheck list", e);
            }
            hub.main.post(() -> {
                if (!hub.isDestroyed() && root.isAttachedToWindow()) find();
            });
        }, "recheck").start();
    }

    /** The sort and region picked, over the feeds as found. */
    private List<Sports.Feed> arranged(List<Sports.Feed> feeds) {
        List<Sports.Feed> out = new ArrayList<>();
        for (Sports.Feed f : feeds) if (region.isEmpty() || region.equals(language(f))) out.add(f);
        if (out.isEmpty()) out.addAll(feeds);
        int sort = Prefs.of(hub).getInt(FEED_SORT, 0);
        if (sort == 1) {
            final List<Sports.Feed> was = new ArrayList<>(out);
            java.util.Collections.sort(out, (a, b) -> {
                int qa = picture(a), qb = picture(b);
                return qa != qb ? qb - qa : was.indexOf(a) - was.indexOf(b);
            });
        } else if (sort == 2) {
            java.util.Collections.sort(out, (a, b) -> a.name.compareToIgnoreCase(b.name));
        }
        return out;
    }

    /** The best picture among a feed's copies: 4 for 4K/UHD, 3 FHD, 2 HD, 1 SD, 0 unsaid. */
    private static int picture(Sports.Feed f) {
        int best = 0;
        for (String k : f.versions.keySet()) {
            String q = k.toUpperCase(java.util.Locale.ROOT);
            int v = q.contains("4K") || q.contains("UHD") || q.contains("8K") ? 4 : q.contains("FHD") || q.contains("1080") ? 3 : q.contains("HD") || q.contains("720") ? 2 : q.contains("SD") ? 1 : 0;
            if (v > best) best = v;
        }
        return best;
    }

    private View blank;

    private void stopPreview() {
        if (PlayVideo.preview == pv) PlayVideo.preview = null;
        previewing = null;
        if (blank != null) blank.setVisibility(View.VISIBLE);
        androidx.media3.exoplayer.ExoPlayer p = pv;
        pv = null;
        if (p != null) {
            try {
                p.release();
            } catch (RuntimeException ignored) {
            }
        }
        cap.setText("");
        spin.setVisibility(View.GONE);
        state.setVisibility(View.VISIBLE);
        state.setText(R.string.game_preview_hint);
        paintLooks();
    }

    /** Each feed's Preview button, so the one previewing reads Stop preview. */
    private final java.util.Map<M3u.Channel, TextView> looks = new java.util.HashMap<>();

    /** The one previewing: blue (focus is orange). */
    static int playing() {
        return Tint.main;
    }

    private void paintLooks() {
        for (java.util.Map.Entry<M3u.Channel, TextView> e : looks.entrySet()) {
            java.util.Collection<M3u.Channel> vs = feedOf.get(e.getKey());
            boolean on = e.getKey() == previewing || vs != null && previewing != null && vs.contains(previewing);
            // the one previewing reads Playing, in blue, so it isn't taken for the one in focus (orange; the owner, 2026-12-05)
            if (!dead.contains(e.getKey())) {
                e.getValue().setText(on ? hub.getString(R.string.game_playing_full) : "◱  " + hub.getString(R.string.game_preview));
                e.getValue().setTextColor(on ? playing() : PlayHub.INK);
            }
        }
        // the quality previewing: green (OK on it again: full screen); its card edged green
        for (java.util.Map.Entry<M3u.Channel, TextView> e : qualChips.entrySet()) {
            String t = e.getValue().getText().toString().replace("▶ ", "");
            e.getValue().setText(e.getKey() == previewing ? "▶ " + t : t);
            paintChip(e.getValue(), e.getKey());
        }
        for (java.util.Map.Entry<M3u.Channel, View> e : cardOf.entrySet()) {
            java.util.Collection<M3u.Channel> vs = feedOf.get(e.getKey());
            boolean on = previewing != null && (e.getKey() == previewing || vs != null && vs.contains(previewing));
            android.graphics.drawable.Drawable d = e.getValue().getBackground();
            // the one playing: a soft orange, an orange edge, its name in orange (the owner, 2026-12-06)
            if (d instanceof GradientDrawable) {
                ((GradientDrawable) d).setStroke(on ? Ui.dp(2) : 0, playing());
                ((GradientDrawable) d).setColor(on ? (e.getValue().hasFocus() ? 0xFF4A2E22 : 0xFF2E2019) : e.getValue().hasFocus() ? 0xFF2A3042 : 0xFF1A1D26);
            }
            TextView nm = names.get(e.getKey());
            if (nm != null) nm.setTextColor(on ? playing() : PlayHub.INK);
        }
    }
}
