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
    private static final int PREVIEW_W = 380;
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
        };
        // the picture and the score stay put; only the ways to watch (and the other games) move under them
        ScrollView scroll = hub.scroller();
        LinearLayout col = hub.column(scroll);
        scroll.removeView(col);
        LinearLayout page = new LinearLayout(hub);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(col.getPaddingLeft(), Ui.dp(8), col.getPaddingRight(), 0);
        root.addView(page, PlayHub.match());
        col.setPadding(0, 0, 0, col.getPaddingBottom());
        // as Vesper's game page: the picture on the left, the score on the right; under them the ways
        // to watch, and the other games on now beside them
        LinearLayout top = new LinearLayout(hub);
        LinearLayout side = new LinearLayout(hub);
        side.setOrientation(LinearLayout.VERTICAL);
        box = new FrameLayout(hub);
        box.setBackground(PlayHub.pill(0xFF000000, 14));
        box.setClipToOutline(true);
        tex = new android.view.TextureView(hub);
        box.addView(tex, PlayHub.match());
        // Up from the sources stops on the picture (owner, 2026-11-29): OK there, full screen
        box.setFocusable(true);
        box.setClickable(true);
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
        // over the picture: loading while it starts, and a plain word when it won't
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
        side.addView(box, new LinearLayout.LayoutParams(Ui.dp(PREVIEW_W), Ui.dp(PREVIEW_W * 9 / 16)));
        cap = Ui.text(hub, 11, Ui.medium, PlayHub.SOFT);
        cap.setText("");
        side.addView(cap, PlayHub.lp(Ui.dp(PREVIEW_W), -2, 2, 6, 0, 0));
        top.addView(side);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(0, Ui.dp(PREVIEW_W * 9 / 16), 1f);
        hl.leftMargin = Ui.dp(14);
        top.addView(header(), hl);
        page.addView(top, PlayHub.lp(-1, -2, 0, 0, 0, 14));
        scroll.addView(col, new FrameLayout.LayoutParams(-1, -2));
        // over: its highlights first, played here (owner, 2026-12-01: not out to YouTube)
        if (g.state.equals("post") && !g.clips.isEmpty()) col.addView(highlights(), 0);
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout below = new LinearLayout(hub);
        LinearLayout left = new LinearLayout(hub);
        left.setOrientation(LinearLayout.VERTICAL);
        TextView h = Ui.text(hub, 12, Ui.bold, PlayHub.SOFT);
        h.setLetterSpacing(0.16f);
        h.setText(hub.getString(R.string.home_where_game).toUpperCase(java.util.Locale.getDefault()));
        left.addView(h, PlayHub.lp(-1, -2, 4, 0, 0, 4));
        note = Ui.text(hub, 12, Ui.regular, PlayHub.FAINT);
        note.setText(R.string.home_finding_channel);
        left.addView(note, PlayHub.lp(-1, -2, 4, 0, 0, 10));
        // the languages the sources come in (owner, 2026-11-29): English, Español… one tap shows only those
        langScroll = new android.widget.HorizontalScrollView(hub);
        langScroll.setHorizontalScrollBarEnabled(false);
        langRow = new LinearLayout(hub);
        langRow.setGravity(Gravity.CENTER_VERTICAL);
        langScroll.addView(langRow);
        langScroll.setVisibility(View.GONE);
        left.addView(langScroll, PlayHub.lp(-1, -2, 0, 0, 0, 10));
        list = new LinearLayout(hub);
        list.setOrientation(LinearLayout.VERTICAL);
        left.addView(list, new LinearLayout.LayoutParams(-1, -2));
        // the channels taken off this competition's games, last: put back, or tried once more
        removedBox = new LinearLayout(hub);
        removedBox.setOrientation(LinearLayout.VERTICAL);
        left.addView(removedBox, new LinearLayout.LayoutParams(-1, -2));
        below.addView(left, new LinearLayout.LayoutParams(0, -2, 1.55f));
        others = new LinearLayout(hub);
        others.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams ol = new LinearLayout.LayoutParams(0, -2, 1f);
        ol.leftMargin = Ui.dp(14);
        below.addView(others, ol);
        col.addView(below, new LinearLayout.LayoutParams(-1, -2));
        otherGames();
        find();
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

    private void backFromFull() {
        final Sports.Game next = PlayVideo.goGame;
        if (next != null) {
            PlayVideo.goGame = null;
            PlayVideo.backToPreview = null;
            // after the return settles (pushed in the middle of it, the app fell and started again)
            hub.main.postDelayed(() -> {
                if (hub.isDestroyed()) return;
                try {
                    hub.push(new GamePage(hub, next, true).view());
                } catch (RuntimeException e) {
                    Trouble.caught("next game", e);
                }
            }, 250);
            return;
        }
        final String u = PlayVideo.backToPreview;
        if (u == null || previewOrder.isEmpty() && shownFeeds == null) return;
        PlayVideo.backToPreview = null;
        List<M3u.Playlist> lists = M3u.lists(hub);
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

    /** The other games on now, beside the ways to watch: OK opens one. */
    private void otherGames() {
        TextView h = Ui.text(hub, 12, Ui.bold, PlayHub.SOFT);
        h.setLetterSpacing(0.16f);
        // the same competition's games of the day: on now, then the ones over (with their score)
        h.setText(hub.getString(R.string.game_more_in_round, g.league).toUpperCase(java.util.Locale.getDefault()));
        others.addView(h, PlayHub.lp(-1, -2, 4, 0, 0, 10));
        hub.net.execute(() -> {
            final List<Sports.Game> on = new ArrayList<>();
            // the matchday: yesterday, today and tomorrow (a round runs over days); live first, then
            // the ones over (latest first), then those to come
            List<Sports.Game> over = new ArrayList<>(), soon = new ArrayList<>();
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (int d : new int[]{0, -1, 1}) {
                for (Sports.Game x : Sports.day(d)) {
                    if (x.id.equals(g.id) || !x.league.equals(g.league) || !seen.add(x.id)) continue;
                    if (x.live()) on.add(x);
                    else if (x.state.equals("post")) over.add(x);
                    else soon.add(x);
                }
            }
            java.util.Collections.sort(over, (p, q) -> Long.compare(q.startMs, p.startMs));
            java.util.Collections.sort(soon, (p, q) -> Long.compare(p.startMs, q.startMs));
            // live first, then the round's games still to come, then those over (owner, 2026-11-29)
            on.addAll(soon);
            on.addAll(over);
            while (on.size() > 12) on.remove(on.size() - 1);
            hub.main.post(() -> {
                if (hub.isDestroyed()) return;
                if (on.isEmpty()) {
                    others.setVisibility(View.GONE);
                    return;
                }
                for (final Sports.Game x : on) others.addView(mini(x), PlayHub.lp(-1, -2, 0, 0, 0, 8));
            });
        });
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
        f.setOnClickListener(v -> hub.push(new GamePage(hub, x).view()));
        return SportsPage.ringed(f, 12, 1.02f);
    }

    static int team(String hex, int fallback) {
        try {
            return hex == null || hex.isEmpty() ? fallback : 0xFF000000 | Integer.parseInt(hex, 16);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static View badge(Context hub, Posters art, String logo) {
        FrameLayout f = new FrameLayout(hub);
        GradientDrawable o = new GradientDrawable();
        o.setShape(GradientDrawable.OVAL);
        o.setColor(0x40000000);
        f.setBackground(o);
        ImageView img = new ImageView(hub);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        f.addView(img, new FrameLayout.LayoutParams(Ui.dp(40), Ui.dp(40), Gravity.CENTER));
        if (art != null) art.into(img, logo, Ui.dp(64));
        return f;
    }

    private void find() {
        final Context app = hub.getApplicationContext();
        // its own thread: the shared ones may be busy with Sports' scores, the guide, the covers, and
        // this waited its turn behind them (finding took long: owner, 2026-11-29)
        new SafeThread(() -> {
            final long t0 = android.os.SystemClock.elapsedRealtime();
            List<M3u.Channel> all = new ArrayList<>();
            for (M3u.Playlist p : M3u.lists(app)) all.addAll(M3u.channels(app, p));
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
                            for (M3u.Playlist p : M3u.lists(app)) now.addAll(M3u.channels(app, p));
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

    private List<Sports.Feed> byLanguage(final List<Sports.Feed> all) {
        java.util.LinkedHashMap<String, Integer> langs = new java.util.LinkedHashMap<>();
        for (Sports.Feed f : all) {
            String l = language(f);
            if (!l.isEmpty()) langs.put(l, langs.containsKey(l) ? langs.get(l) + 1 : 1);
        }
        String want = Prefs.of(hub).getString(FEED_LANG, "");
        // a US game: every channel shown, the US's first (a language chosen for soccer hid them)
        if (Sports.usFirst(g) && !langPicked) want = "";
        if (!langs.containsKey(want)) want = "";
        langRow.removeAllViews();
        langScroll.setVisibility(langs.size() > 1 ? View.VISIBLE : View.GONE);
        if (langs.size() > 1) {
            addLang("", hub.getString(R.string.ps_all) + "  " + all.size(), want.isEmpty(), all);
            for (java.util.Map.Entry<String, Integer> e : langs.entrySet()) {
                String name = PlayerSubs.name(hub, e.getKey());
                addLang(e.getKey(), name + "  " + e.getValue(), e.getKey().equals(want), all);
            }
        }
        if (want.isEmpty()) return all;
        List<Sports.Feed> out = new ArrayList<>();
        for (Sports.Feed f : all) if (language(f).equals(want)) out.add(f);
        return out.isEmpty() ? all : out;
    }

    private void addLang(final String code, String label, boolean on, final List<Sports.Feed> all) {
        final TextView b = hub.button(label, on, () -> {
            langPicked = true;
            Prefs.of(hub).edit().putString(FEED_LANG, code).apply();
            shownFeeds = null;
            show(all, false);
            // focus stays on the language chosen
            View again = langRow.findViewWithTag("lang:" + code);
            if (again != null) again.requestFocus();
        });
        b.setTag("lang:" + code);
        b.setTextSize(11);
        b.setPadding(Ui.dp(14), Ui.dp(6), Ui.dp(14), Ui.dp(6));
        ((LinearLayout.LayoutParams) b.getLayoutParams()).rightMargin = Ui.dp(8);
        langRow.addView(b);
    }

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
        final List<Sports.Feed> all = feeds;
        // the languages live in the player now (owner, 2026-11-29): the page shows every source
        langScroll.setVisibility(View.GONE);
        note.setText(hub.getString(R.string.game_n_feeds, feeds.size()));
        boolean had = list.hasFocus() || langRow.hasFocus();
        list.removeAllViews();
        looks.clear();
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
        for (Sports.Feed f : feeds) {
            View c = card(f, order);
            list.addView(c, PlayHub.lp(-1, -2, 0, 0, 0, 10));
            if (top == null) top = c.findViewWithTag("first");
        }
        if (top != null && (first || had)) top.requestFocus();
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
            if (root.isAttachedToWindow() && previewing == null && !order.isEmpty()) preview(order.get(0), order);
        }, 1_500);
    }

    private View card(Sports.Feed f, List<M3u.Channel> order) {
        LinearLayout c = new LinearLayout(hub);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(Ui.dp(12), Ui.dp(8), Ui.dp(12), Ui.dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF1A1D26);
        bg.setCornerRadius(Ui.dpf(12));
        c.setBackground(bg);
        LinearLayout top = new LinearLayout(hub);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView n = Ui.text(hub, 12.5f, Ui.bold, PlayHub.INK);
        n.setEllipsize(TextUtils.TruncateAt.END);
        n.setText(f.name);
        top.addView(n, new LinearLayout.LayoutParams(0, -2, 1f));
        if (!f.country.isEmpty()) {
            TextView k = Ui.text(hub, 10, Ui.bold, PlayHub.SOFT);
            k.setText(f.country);
            k.setPadding(Ui.dp(7), Ui.dp(2), Ui.dp(7), Ui.dp(2));
            k.setBackground(PlayHub.pill(0x26FFFFFF, 6));
            top.addView(k, PlayHub.lp(-2, -2, 10, 0, 0, 0));
        }
        String lang = language(f);
        TextView lp = Ui.text(hub, 10, Ui.bold, PlayHub.SOFT);
        lp.setText(lang.isEmpty() ? "" : PlayerSubs.name(hub, lang));
        lp.setVisibility(lang.isEmpty() ? View.GONE : View.VISIBLE);
        lp.setPadding(Ui.dp(7), Ui.dp(2), Ui.dp(7), Ui.dp(2));
        lp.setBackground(PlayHub.pill(0x1AFFFFFF, 6));
        top.addView(lp, PlayHub.lp(-2, -2, 6, 0, 0, 0));
        langPill.put(f, lp);
        c.addView(top);
        TextView sure = Ui.text(hub, 10, Ui.regular, f.score >= 10 ? 0xFF7BE495 : PlayHub.FAINT);
        sure.setText(f.score >= 10 ? R.string.game_very_likely : f.score >= 5 ? R.string.game_likely : R.string.game_maybe);
        // the competition's usual network (Usual): said so, rather than as sure as a listed game
        String[] usual = Usual.BY_LEAGUE.get(g.league);
        M3u.Channel any = f.versions.isEmpty() ? null : f.versions.values().iterator().next();
        if (usual != null && any != null) for (String u : usual) if (Usual.own(any.name, u)) {
            sure.setText(hub.getString(R.string.game_usual, g.league));
            break;
        }
        c.addView(sure, PlayHub.lp(-1, -2, 0, 2, 0, 6));
        LinearLayout chips = new LinearLayout(hub);
        chips.setGravity(Gravity.CENTER_VERTICAL);
        final M3u.Channel best = f.versions.values().iterator().next();
        // as Vesper's: Preview first, then Watch
        TextView look = hub.button("◱  " + hub.getString(R.string.game_preview), false, () -> {
            // Preview, and on the one previewing, Stop preview
            // the one previewing: full screen (no Stop preview: owner, 2026-11-29)
            if (best == previewing || f.versions.containsValue(previewing)) watchFrom(previewing, order);
            else preview(best, order);
        });
        looks.put(best, look);
        look.setTextSize(11);
        look.setPadding(Ui.dp(14), Ui.dp(6), Ui.dp(14), Ui.dp(6));
        ((LinearLayout.LayoutParams) look.getLayoutParams()).rightMargin = Ui.dp(8);
        look.setTag(list.getChildCount() == 0 ? "first" : null);
        chips.addView(look);
        TextView watch = hub.button("▶  " + hub.getString(R.string.game_watch), true, () -> watchFrom(best, order));
        watch.setTextSize(11);
        watch.setPadding(Ui.dp(14), Ui.dp(6), Ui.dp(14), Ui.dp(6));
        ((LinearLayout.LayoutParams) watch.getLayoutParams()).rightMargin = Ui.dp(12);
        chips.addView(watch);
        // each quality under the name (owner, 2026-11-29): OK previews that one, OK again on it: full screen
        feedOf.put(best, f.versions.values());
        // the player's resolution button: this feed's versions
        {
            List<String> labels = new ArrayList<>();
            for (String k : f.versions.keySet()) labels.add(k.replace("·", "").isEmpty() ? "·" : k.replace("·", ""));
            PlayVideo.offerVersions(M3u.lists(hub), labels, new ArrayList<>(f.versions.values()));
        }
        cardOf.put(best, c);
        if (f.versions.size() > 1) {
            LinearLayout quals = new LinearLayout(hub);
            quals.setGravity(Gravity.CENTER_VERTICAL);
            for (Map.Entry<String, M3u.Channel> v : f.versions.entrySet()) {
                final M3u.Channel ch = v.getValue();
                TextView b = qualChip(v.getKey().replace("·", "").isEmpty() ? "·" : v.getKey().replace("·", ""), ch, () -> {
                    if (ch == previewing) watchFrom(ch, order);
                    else preview(ch, order);
                });
                quals.addView(b);
                qualChips.put(ch, b);
            }
            c.addView(quals, PlayHub.lp(-1, -2, 0, 0, 0, 6));
            for (int i = 0; i < quals.getChildCount(); i++) chipsOf.add(quals.getChildAt(i));
        }
        c.addView(chips);
        // held: take this channel off this competition's games, or off every game
        final View card = c;
        cardKey.put(card, f.key());
        cardFeed.put(card, f);
        View.OnLongClickListener hold = v -> {
            offerRemove(f, best, card, v);
            return true;
        };
        for (int i = 0; i < chips.getChildCount(); i++) chips.getChildAt(i).setOnLongClickListener(hold);
        for (View q : chipsOf) q.setOnLongClickListener(hold);
        chipsOf.clear();
        return c;
    }

    /** A feed's versions, by its first (the Preview button's); each version's own chip; a card's chips being made. */
    private final Map<M3u.Channel, java.util.Collection<M3u.Channel>> feedOf = new java.util.HashMap<>();
    private final Map<M3u.Channel, TextView> qualChips = new java.util.HashMap<>();
    private final Map<M3u.Channel, View> cardOf = new java.util.HashMap<>();
    /** The colour of what's playing (in the preview): a quality chip, its card's edge. */

    /** A quality chip: green while it's the one playing, white in focus. */
    private TextView qualChip(String text, final M3u.Channel ch, Runnable click) {
        final TextView b = Ui.text(hub, 10.5f, Ui.bold, PlayHub.INK);
        b.setText(text);
        b.setGravity(Gravity.CENTER);
        b.setPadding(Ui.dp(11), Ui.dp(5), Ui.dp(11), Ui.dp(5));
        b.setFocusable(true);
        b.setClickable(true);
        b.setOnClickListener(v -> click.run());
        b.setOnFocusChangeListener((v, has) -> paintChip(b, ch));
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2);
        l.rightMargin = Ui.dp(6);
        b.setLayoutParams(l);
        paintChip(b, ch);
        return b;
    }

    private void paintChip(TextView b, M3u.Channel ch) {
        boolean on = ch == previewing, has = b.hasFocus();
        GradientDrawable g = PlayHub.pill(has ? Ui.RING_TOP : on ? PlayHub.ringColor(hub) : 0x24FFFFFF, 22);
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

    private void offerRemove(final Sports.Feed f, final M3u.Channel ch, final View card, final View button) {
        String name = Countries.shown(hub, ch.name);
        new android.app.AlertDialog.Builder(hub, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(name)
                .setItems(new String[]{hub.getString(R.string.game_move), hub.getString(R.string.game_set_lang), hub.getString(R.string.pin_add),
                        hub.getString(R.string.game_remove_league, g.league), hub.getString(R.string.game_remove_all)}, (d, w00) -> {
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
    private void watchFrom(M3u.Channel ch, List<M3u.Channel> order) {
        PlayVideo.game = g;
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

    private void paintLooks() {
        for (java.util.Map.Entry<M3u.Channel, TextView> e : looks.entrySet()) {
            java.util.Collection<M3u.Channel> vs = feedOf.get(e.getKey());
            boolean on = e.getKey() == previewing || vs != null && previewing != null && vs.contains(previewing);
            if (!dead.contains(e.getKey())) e.getValue().setText(on ? "⛶  " + hub.getString(R.string.game_full_screen) : "◱  " + hub.getString(R.string.game_preview));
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
            if (d instanceof GradientDrawable) ((GradientDrawable) d).setStroke(on ? Ui.dp(2) : 0, PlayHub.ringColor(hub));
        }
    }
}
