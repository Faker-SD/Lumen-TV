package app.lumen.tv;

import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Sports as a board (the owner, 2026-12-05, a second look beside the classic page, chosen in Settings → Sports or
 * with ⇄ on either page): My Sports / All Events / Tables / League Networks, the days, the sports, the games down
 * the left in their teams' colours, and on the right the game in focus large, how many of your channels carry it,
 * and its competition's table around the two sides.
 */
final class SportsBoard {
    static final String LOOK = "sports_look";

    /**
     * The scoreboards' cards (the owner, 2026-12-08, one choice for all of them, as on the phone and the PC):
     * "colours", each side in its colour fading across, or "rows", dark with a strip in each side's colour at the
     * left. Kept here as well, for the Home tiles that paint with no Context.
     */
    static final String CARDS = "sports_cards";
    static volatile boolean rows;
    /**
     * "phone": as the phone's cards (the owner, 2026-12-20: the dark strips didn't look good; the phone's do):
     * near black, a thin strip in both sides' colours, the score, and at the right how it stands and the
     * competition's badge and name. Set once in place of the strips; the other two stay in Look.
     */
    static volatile boolean phone;

    static void readCards(android.content.Context c) {
        android.content.SharedPreferences p = Prefs.of(c);
        if (!p.getBoolean("sports_cards_phone_once", false)) {
            String was = p.getString(CARDS, "");
            p.edit().putBoolean("sports_cards_phone_once", true).putString(CARDS, was.equals("colours") ? "colours" : "phone").apply();
        }
        String k = p.getString(CARDS, "phone");
        phone = "phone".equals(k);
        rows = "rows".equals(k) || phone;
    }

    /**
     * Every look behind one key (the owner, 2026-12-08): the page (the board or the classic one) and the cards (in
     * the teams' colours or dark with strips), the one in use marked.
     */
    static void lookMenu(final PlayHub hub) {
        final boolean board = on(hub);
        String[] items = {
                (board ? "✓  " : "     ") + "Page: Board",
                (!board ? "✓  " : "     ") + "Page: Classic",
                (!rows ? "✓  " : "     ") + "Cards: Teams' colours",
                (rows && !phone ? "✓  " : "     ") + "Cards: Dark, with colour strips",
                (phone ? "✓  " : "     ") + "Cards: Modern"};
        new android.app.AlertDialog.Builder(hub.act, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Look")
                .setItems(items, (d, w) -> {
                    if (w <= 1) {
                        Prefs.of(hub).edit().putString(LOOK, w == 0 ? "board" : "classic").apply();
                        switched(hub);
                    } else {
                        setCards(hub, w == 2 ? "colours" : w == 3 ? "rows" : "phone");
                    }
                })
                .show();
    }

    static void setCards(PlayHub hub, String k) {
        phone = k.equals("phone");
        rows = phone || k.equals("rows");
        Prefs.of(hub).edit().putString(CARDS, k).apply();
        switched(hub);
    }

    static final int DARK = 0xFF15171F;

    /** A side's colour lifted when near black, so its strip still shows on the dark card. */
    static int lift(int c) {
        int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
        return r + g + b < 60 ? Ui.mix(c, 0xFFFFFFFF, 0.4f) : c;
    }

    /** One side's background: its colour fading across, or with "rows" dark and a strip in its colour at the left. */
    static android.graphics.drawable.Drawable sideBg(int col) {
        if (!rows) return fade(col);
        android.graphics.drawable.LayerDrawable l = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                new android.graphics.drawable.ColorDrawable(lift(col)), new android.graphics.drawable.ColorDrawable(DARK)});
        l.setLayerInset(1, Ui.dp(5), 0, 0, 0);
        return l;
    }

    /** Whether Sports opens as the board. */
    static boolean on(android.content.Context c) {
        return "board".equals(Prefs.of(c).getString(LOOK, "classic"));
    }

    private final PlayHub hub;
    private final LinearLayout root, modes, days, sportsRow, list, side;
    private final TextView hint;
    /** 0 My Sports, 1 All Events, 2 Tables, 3 League Networks. */
    private int mode = 1;
    private int day;
    private String sport;
    private List<Sports.Game> games = new ArrayList<>();
    private int gen;
    private Sports.Game shown;
    private static List<M3u.Channel> allChannels;

    /** The channels read again next time (the lists switched off or on). */
    static void forgetChannels() {
        allChannels = null;
    }
    private static final Map<String, MatchInfo> infos = new HashMap<>();

    SportsBoard(PlayHub hub) {
        this.hub = hub;
        // come into from the tabs (Down on Sports): onto the first game, not the buttons over the list (the owner,
        // 2026-12-05); Up from the games still reaches them
        root = new LinearLayout(hub) {
            @Override
            protected boolean onRequestFocusInDescendants(int direction, android.graphics.Rect previous) {
                View f = list == null ? null : list.findViewWithTag(GAME);
                if (f == null && list != null) f = PlayHub.firstFocusable(list);
                if (f != null && f.requestFocus()) return true;
                return super.onRequestFocusInDescendants(direction, previous);
            }
        };
        // in from the screen's sides a little more (the owner, 2026-12-05: it ran too wide)
        root.setPadding(Ui.dp(30), Ui.dp(4), Ui.dp(30), 0);
        // solid black, the same as the top of the screen (the owner, 2026-12-21: a band of another colour showed)
        if (phone || Scrim.solid) root.setBackgroundColor(0xFF000000);
        LinearLayout left = new LinearLayout(hub);
        left.setOrientation(LinearLayout.VERTICAL);
        modes = row(left, 0);
        days = row(left, 1);
        sportsRow = row(left, 1);
        ScrollView sv = hub.scroller();
        list = new LinearLayout(hub);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(Ui.dp(4), Ui.dp(6), Ui.dp(10), Ui.dp(40));
        list.setClipChildren(false);
        stages = new Stages(list);
        sv.addView(list, new FrameLayout.LayoutParams(-1, -2));
        left.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        hint = Ui.text(hub, 10.5f, Ui.regular, PlayHub.FAINT);
        hint.setText(R.string.board_hint);
        left.addView(hint, PlayHub.lp(-1, -2, 6, 4, 0, 8));
        root.addView(left, new LinearLayout.LayoutParams(0, -1, 1.05f));
        ScrollView rs = hub.scroller();
        side = new LinearLayout(hub);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setPadding(Ui.dp(6), Ui.dp(4), Ui.dp(6), Ui.dp(30));
        rs.addView(side, new FrameLayout.LayoutParams(-1, -2));
        rs.setFocusable(false);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(0, -1, 1f);
        rl.leftMargin = Ui.dp(14);
        root.addView(rs, rl);
        buildModes();
        buildDays();
        load(false);
        new Scores.Watch(root) {
            @Override
            int day() {
                return day;
            }

            @Override
            boolean whole() {
                return previewGame == null;
            }

            @Override
            java.util.Set<String> only() {
                return Scores.leagues(shownGames());
            }

            @Override
            void look() {
                bringScores();
            }
        };
        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                // back from Sports and leagues: its order and choices shown; from a game's page or another tab with
                // nothing chosen, the page as it was
                if (!games.isEmpty() && !Scores.choices(hub).equals(drawnAs)) {
                    buildSports();
                    buildModes();
                    render();
                }
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                stopPreview();
            }
        });
    }

    View view() {
        return root;
    }

    private LinearLayout row(LinearLayout into, int top) {
        HorizontalScrollView hs = new Smooth.Horizontal(hub);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipToPadding(false);
        LinearLayout r = new LinearLayout(hub);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Ui.dp(2), Ui.dp(2), Ui.dp(30), Ui.dp(2));
        hs.addView(r);
        into.addView(hs, PlayHub.lp(-1, -2, 0, top, 0, 0));
        return r;
    }

    private static final int BLUE = 0xFF5CC8FF;
    /** A game's card in the list (the first is where focus comes in). */
    private static final String GAME = "board:game";
    /** How the board's games are put (the owner, 2026-12-07), and Sort's key to be stood on again after. */
    static final String SORT = "board_sort";
    private boolean focusSort;

    /** A pill: outlined at rest, white when it's the one picked, lit in focus; a red number after it when given. */
    private View chip(String text, boolean on, Runnable pick) {
        return chip(text, on, pick, 0, false);
    }

    private View chip(String text, final boolean on, Runnable pick, int count, final boolean plain) {
        return chip(0, text, on, pick, count, plain);
    }

    /** A key with the phone's own icon before its words (the owner, 2026-12-21: the same icons as the phone). */
    private View chip(int icon, String text, final boolean on, Runnable pick, int count, final boolean plain) {
        final LinearLayout b = new LinearLayout(hub);
        b.setGravity(Gravity.CENTER_VERTICAL);
        // a little smaller, so more games fit (the owner, 2026-12-21: the left side was too big)
        b.setPadding(Ui.dp(plain ? 7 : 8), Ui.dp(2), Ui.dp(8), Ui.dp(2));
        final ImageView ic = icon == 0 ? null : new ImageView(hub);
        if (ic != null) {
            ic.setImageResource(icon);
            b.addView(ic, PlayHub.lp(Ui.dp(13), Ui.dp(13), 0, 0, 5, 0));
        }
        final TextView t = Ui.text(hub, 9.5f, Ui.semibold, PlayHub.INK);
        t.setText(text);
        b.setTag(t);
        b.addView(t);
        if (count > 0) {
            TextView n = Ui.text(hub, 8.5f, Ui.bold, 0xFFFFFFFF);
            n.setText(String.valueOf(count));
            n.setGravity(Gravity.CENTER);
            n.setMinWidth(Ui.dp(16));
            n.setPadding(Ui.dp(4), 0, Ui.dp(4), 0);
            n.setBackground(PlayHub.pill(0xFFE5304A, 10));
            b.addView(n, PlayHub.lp(-2, -2, 8, 0, 0, 0));
        }
        final int edge = PlayHub.ringColor(hub);
        final Runnable paint = () -> {
            // in focus: its own look with an orange edge, so the one picked (white) still shows it's the one in focus
            // (the owner, 2026-12-05: All, picked and in focus, looked the same as picked)
            boolean has = b.hasFocus() || b.isFocused();
            GradientDrawable bg;
            // the day picked (Today): orange, as Lumen's own colour (the owner, 2026-12-05)
            // the one picked: orange, not white (the owner, 2026-12-06), a white edge on it in focus
            if (on) bg = plain ? ring(0x00000000, edge) : ring(Tint.fill(), 0);
            else bg = plain ? ring(has ? 0x26FFFFFF : 0x00000000, 0) : ring(has ? 0x33FFFFFF : 0x14FFFFFF, 0x55FFFFFF);
            if (has) bg.setStroke(Ui.dp(3), on && !plain ? 0xFFFFFFFF : edge);
            b.setBackground(bg);
            t.setTextColor(on || has ? 0xFFFFFFFF : plain ? 0xCCFFFFFF : PlayHub.INK);
            if (ic != null) ic.setColorFilter(t.getCurrentTextColor());
        };
        paint.run();
        b.setFocusable(true);
        b.setClickable(true);
        b.setOnClickListener(v -> pick.run());
        b.setOnFocusChangeListener((v, has) -> paint.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = Ui.dp(plain ? 4 : 8);
        b.setLayoutParams(lp);
        return b;
    }

    private static GradientDrawable ring(int fill, int line) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(Ui.dpf(20));
        if (line != 0) d.setStroke(Ui.dp(1), line);
        return d;
    }

    private void buildModes() {
        modes.removeAllViews();
        int n = 0;
        for (Sports.Game g : games) if (sport == null || g.sport.equals(sport)) n++;
        String[] names = {hub.getString(R.string.board_my_sports), hub.getString(R.string.board_all_events),
                hub.getString(R.string.board_tables)};
        int[] marks = {R.drawable.ic_star, R.drawable.mi_live_tv, R.drawable.mi_emoji_events};
        // League Networks taken off (the owner, 2026-12-06: no use to him); My Sports too (the owner, 2026-12-07):
        // a team followed shows first in All Events, and on Home
        if (mode == 0) mode = 1;
        for (int i = 1; i < names.length; i++) {
            final int m = i;
            modes.addView(chip(marks[i], names[i], mode == m, () -> {
                mode = m;
                buildModes();
                render();
            }, i == 1 ? live() : 0, false));
        }
        // Multi for the add-ons' games, as the phone's (the owner, 2026-12-06): orange, opens two places to fill
        View multi = chip(R.drawable.mi_grid_view, hub.getString(R.string.multi), false, () -> {
            stopPreview();
            hub.startActivity(new android.content.Intent(hub, MultiActivity.class));
        }, 0, false);
        // as the other keys at rest, orange only in focus (the owner, 2026-12-07: too strong)
        multi.setOnFocusChangeListener(PlayHub.chainFocus(multi.getOnFocusChangeListener(), (v, has) -> {
            if (has) v.setBackground(ring(Tint.fill(), 0xFFFFFFFF));
        }));
        modes.addView(multi);
        // whether a VPN is on, and a press opens the VPN app picked (held: pick another); to try (the owner, 2026-12-07)
        final View vpn = chip(R.drawable.mi_shield, VpnKey.word(hub), false, () -> VpnKey.open(hub.act), 0, false);
        vpn.setOnLongClickListener(v -> {
            VpnKey.pick(hub.act, false);
            return true;
        });
        final TextView vpnText = (TextView) vpn.getTag();
        final ImageView vpnMark = (ImageView) ((LinearLayout) vpn).getChildAt(0);
        vpn.post(new Runnable() {
            @Override
            public void run() {
                if (!vpn.isAttachedToWindow()) return;
                vpnText.setText(VpnKey.word(hub));
                vpnText.setTextColor(VpnKey.on(hub) ? 0xFF4ADE80 : vpn.hasFocus() ? 0xFFFFFFFF : PlayHub.INK);
                vpnMark.setColorFilter(vpnText.getCurrentTextColor());
                vpn.postDelayed(this, 3000);
            }
        });
        modes.addView(vpn);
        // the looks are in Settings → Sports now, with a preview: the key gone, more room (the owner, 2026-12-21)
    }

    private void buildDays() {
        days.removeAllViews();
        for (int d = -1; d <= 5; d++) {
            final int at = d;
            String name;
            if (d == -1) name = hub.getString(R.string.board_yesterday);
            else if (d == 0) name = hub.getString(R.string.sports_today);
            else if (d == 1) name = hub.getString(R.string.sports_tomorrow);
            else {
                Calendar c = Calendar.getInstance();
                c.add(Calendar.DAY_OF_YEAR, d);
                name = new SimpleDateFormat("EEE d", Locale.getDefault()).format(c.getTime());
            }
            days.addView(chip(name, day == d, () -> {
                day = at;
                buildDays();
                load(false);
            }, 0, true));
        }
    }

    private void buildSports() {
        sportsRow.removeAllViews();
        sportsRow.addView(chip(hub.getString(R.string.ps_all), sport == null, () -> {
            sport = null;
            buildSports();
            buildModes();
            render();
        }));
        for (final String s : sportOrder()) {
            View c = chip(SportsPage.mark(s), SportsPage.nameOf(hub, s), s.equals(sport), () -> {
                sport = s;
                buildSports();
                buildModes();
                render();
            }, 0, false);
            // held: its menu, as on the classic page: move it, hide it (the owner, 2026-12-05)
            c.setOnLongClickListener(v -> {
                sportMenu(s);
                return true;
            });
            sportsRow.addView(c);
        }
    }

    /** How many games are on now (the red number on All Events). */
    private int live() {
        int n = 0;
        for (Sports.Game g : shownGames()) if (g.live() && (sport == null || g.sport.equals(sport))) n++;
        return n;
    }

    /** The day's games, the competitions switched off left out. */
    private List<Sports.Game> shownGames() {
        java.util.Set<String> off = Prefs.of(hub).getStringSet(SportsPage.OFF_LEAGUES, java.util.Collections.<String>emptySet());
        List<Sports.Game> out = new ArrayList<>();
        java.util.Set<String> away = hidden();
        long now = System.currentTimeMillis();
        for (Sports.Game g : games) if (!off.contains(g.league) && !away.contains(g.sport) && !Sports.lost(g, now)) out.add(g);
        return out;
    }

    /** Sports opened again in the other look, the remote put on its first thing (it was left on nothing). */
    static void switched(PlayHub hub) {
        hub.show(PlayHub.SPORTS);
        hub.main.post(hub::refocus);
    }

    private java.util.Set<String> hidden() {
        return new java.util.HashSet<>(Prefs.of(hub).getStringSet(SportsPage.HIDDEN_SPORTS, new java.util.HashSet<>()));
    }

    /** A sport's menu: one place to the left, first, the order as it was, hide it; and the hidden ones back. */
    private void sportMenu(final String s) {
        final boolean anyHidden = !hidden().isEmpty();
        List<String> items = new ArrayList<>();
        items.add(hub.getString(R.string.board_move_left));
        items.add(hub.getString(R.string.sports_move_top));
        items.add(hub.getString(R.string.sports_order_reset));
        items.add(hub.getString(R.string.sports_hide));
        if (anyHidden) items.add(hub.getString(R.string.sports_show_hidden));
        new android.app.AlertDialog.Builder(hub.act, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(SportsPage.icon(s) + "  " + SportsPage.nameOf(hub, s))
                .setItems(items.toArray(new String[0]), (d, w) -> {
                    if (w == 3 || w == 4) {
                        java.util.Set<String> h = hidden();
                        if (w == 3) h.add(s);
                        else h.clear();
                        Prefs.of(hub).edit().putStringSet(SportsPage.HIDDEN_SPORTS, h).apply();
                        if (w == 3 && s.equals(sport)) sport = null;
                    } else if (w == 2) {
                        Prefs.of(hub).edit().remove(SportsPage.ORDER).apply();
                    } else {
                        List<String> now = sportOrder();
                        for (String x : savedOrder()) if (!now.contains(x)) now.add(x);
                        int i = now.indexOf(s);
                        if (i > 0) {
                            now.remove(i);
                            now.add(w == 1 ? 0 : i - 1, s);
                        }
                        Prefs.of(hub).edit().putString(SportsPage.ORDER, TextUtils.join(",", now)).apply();
                    }
                    if (w == 4) {
                        // the hidden ones' games weren't read: read the day again, so they come back in the row
                        // (the owner, 2026-12-05: Show hidden brought nothing back)
                        buildSports();
                        load(true);
                        return;
                    }
                    buildSports();
                    buildModes();
                    render();
                    View again = PlayHub.firstFocusable(sportsRow);
                    if (again != null) again.requestFocus();
                })
                .setNegativeButton(R.string.play_cancel, null)
                .show();
    }

    private List<String> savedOrder() {
        List<String> out = new ArrayList<>();
        for (String x : Prefs.of(hub).getString(SportsPage.ORDER, "").split(",")) if (!x.isEmpty()) out.add(x);
        return out;
    }

    /** The day's sports: the owner's order first (Soccer first, say), then the most games. */
    private List<String> sportOrder() {
        final List<String> mine = savedOrder();
        // then each sport where its first competition is in the owner's order of competitions (Premier League first:
        // Soccer first): Basketball, with more games, had come first (the owner, 2026-12-21)
        for (String lg : Sports.leaguesInOrder(hub)) {
            String sp = Sports.sportOf(lg);
            if (!sp.isEmpty() && !mine.contains(sp)) mine.add(sp);
        }
        final List<String> by = Sports.sportsIn(shownGames());
        List<String> out = new ArrayList<>(by);
        out.removeAll(hidden());
        java.util.Collections.sort(out, (a, b) -> {
            int ia = mine.indexOf(a), ib = mine.indexOf(b);
            if (ia < 0 && ib < 0) return by.indexOf(a) - by.indexOf(b);
            if (ia < 0) return 1;
            if (ib < 0) return -1;
            return ia - ib;
        });
        return out;
    }

    private void load(boolean again) {
        final int mine = ++gen;
        final int d = day;
        // the games already at hand shown at once, no "Loading" first (the owner, 2026-12-21: Sports should
        // open with its games already there)
        final List<Sports.Game> ready = again ? null : Sports.inMemory(d);
        if (ready != null && !ready.isEmpty()) {
            show(ready);
        } else {
            stages.clear();
            cards.clear();
            drawnDay = Integer.MIN_VALUE;
            list.removeAllViews();
            pills.clear();
            list.addView(quiet(hub.getString(R.string.play_loading)));
        }
        // its own thread, not behind Movies' loads; the games kept from last time shown at once, then ESPN's
        // fresh ones; the days either side asked after (the owner, 2026-12-20: Today said Loading, Tomorrow slow)
        new SafeThread(() -> {
            if (again) Sports.forget(d);
            final List<Sports.Game> quick = again ? null : Sports.kept(d);
            if (quick != null && !quick.isEmpty() && quick != ready) hub.main.post(() -> {
                if (hub.isDestroyed() || mine != gen) return;
                show(quick);
            });
            // nothing to show yet: the first ones in, the rest joining as they come
            final List<Sports.Game> got = Sports.day(d, some -> hub.main.post(() -> {
                if (!hub.isDestroyed() && mine == gen) show(some);
            }));
            Sports.warmAround(d);
            if (got == quick || got == ready) return;
            hub.main.post(() -> {
                if (hub.isDestroyed() || mine != gen) return;
                show(got);
            });
        }, "sports-day").start();
    }

    /** The day laid out now, when, and by which choices; and that a game began or ended since. */
    private int drawnDay = Integer.MIN_VALUE;
    private long drawnAt;
    private String drawnAs = "";
    private boolean owed;
    private final Stages stages;
    /** Down pressed with no game drawn yet: onto the first one until then. */
    private long wantFirst;

    private void show(List<Sports.Game> got) {
        // this day is on the screen already: only what changed
        if (drawnDay == day && !cards.isEmpty() && !got.isEmpty()) {
            owedNow = true;
            bringScores();
            owedNow = false;
            return;
        }
        // the row stood on stays stood on when the fresh games replace the kept ones
        int at = -1;
        View f = hub.getCurrentFocus();
        while (f != null && f.getParent() instanceof View && f.getParent() != list) f = (View) f.getParent();
        if (f != null && f.getParent() == list) at = list.indexOfChild(f);
        Object[] was = Scores.focused(hub.getCurrentFocus(), cards);
        games = got;
        if (sport != null && !Sports.sportsIn(games).contains(sport)) sport = null;
        buildSports();
        buildModes();
        render();
        // on the same game, wherever it is now; else the same row
        if (at >= 0 && !(was != null && stages.until(() -> Scores.focus(was, cards))) && list.getChildCount() > 0) {
            View back = list.getChildAt(Math.min(at, list.getChildCount() - 1));
            if (back != null) back.requestFocus();
        }
    }

    /** The games' cards in the list, and the big one at the right, to bring up to date in place (Scores). */
    private final List<Scores.Card> cards = new ArrayList<>();
    private Scores.Card bigCard;
    private View goalsRow;

    /** The scores as last read shown: only the cards that changed; the list laid out again when a game begins or ends. */
    /** The reading is over: what was put off is drawn now. */
    private boolean owedNow;

    private void bringScores() {
        List<Sports.Game> now = Sports.inMemory(day);
        if (now == null || now.isEmpty()) return;
        // still "Loading" while the day was being read for home: the first ones in, shown (this page waited for the last
        // competition of all: the owner, 2026-12-28)
        if (games.isEmpty() || drawnDay != day) {
            if (drawnDay != day) show(now);
            return;
        }
        boolean[] moved = new boolean[1];
        games = Scores.bring(games, now, moved);
        if (!moved[0]) for (Scores.Card c : cards) if (!c.state.equals(c.g.state)) moved[0] = true;
        moved[0] |= owed;
        // still being read: not laid out again for each competition that answers
        owed = moved[0] && !owedNow && Sports.reading(day) && android.os.SystemClock.uptimeMillis() - drawnAt < Scores.AGAIN_MS;
        if (owed) moved[0] = false;
        if (moved[0] && mode <= 1) {
            if (!sportsRow.hasFocus()) buildSports();
            if (!modes.hasFocus()) buildModes();
            View f = hub.getCurrentFocus();
            Object[] was = Scores.focused(f, cards);
            boolean in = f != null && within(f, list);
            render();
            if (in && !(was != null && stages.until(() -> Scores.focus(was, cards))) && !cards.isEmpty()) Scores.inner(cards.get(0).at).requestFocus();
        } else Scores.redraw(root, cards);
        if (bigCard != null && bigCard.at.isAttachedToWindow() && bigCard.old()) {
            bigCard.draw();
            // who scored, while it previews
            if (previewGame == bigCard.g && goalsRow != null && goalsRow.getParent() == bigCard.at.getParent()) Scores.swap(goalsRow, watching(previewGame));
        }
    }

    private static boolean within(View v, View in) {
        for (Object p = v; p instanceof View; p = ((View) p).getParent()) if (p == in) return true;
        return false;
    }

    private TextView quiet(String text) {
        TextView t = Ui.text(hub, 13, Ui.regular, PlayHub.SOFT);
        t.setText(text);
        t.setPadding(Ui.dp(6), Ui.dp(10), 0, 0);
        return t;
    }

    private List<Sports.Game> picked() {
        List<Sports.Game> out = new ArrayList<>();
        List<Sports.Game> from = mode == 0 ? Teams.games(hub, shownGames()) : shownGames();
        for (Sports.Game g : from) if (sport == null || g.sport.equals(sport)) out.add(g);
        return out;
    }

    private void render() {
        // a table has nothing to do with the day: no days over Tables (the owner, 2026-12-21)
        days.setVisibility(mode == 2 || mode == 3 ? View.GONE : View.VISIBLE);
        tableFor = null;
        stages.clear();
        list.removeAllViews();
        pills.clear();
        cards.clear();
        drawnDay = day;
        drawnAt = android.os.SystemClock.uptimeMillis();
        drawnAs = Scores.choices(hub);
        owed = false;
        List<Sports.Game> l = picked();
        if (mode == 0 && l.isEmpty()) {
            list.addView(quiet(hub.getString(R.string.board_no_teams)));
            return;
        }
        if (l.isEmpty() && mode != 2 && mode != 3) {
            list.addView(quiet(Sports.trouble != null ? hub.getString(R.string.sports_trouble, Sports.trouble) : hub.getString(R.string.home_no_games)));
            return;
        }
        if (mode == 2 || mode == 3) {
            // every competition switched on, not only the day's (the owner, 2026-12-21: Serie A and the rest were
            // missing), in the owner's order: his sports' order first (Soccer, Football, Basketball), his order of
            // competitions inside; a competition playing today shows its game and table at the right, any one opens
            // its own table on OK
            Map<String, Sports.Game> first = new HashMap<>();
            for (Sports.Game g : l) if (!first.containsKey(g.league)) first.put(g.league, g);
            final List<String> rank = savedOrder();
            List<String> order = Sports.leaguesInOrder(hub);
            for (String lg : order) {
                String sp = Sports.sportOf(lg);
                if (!sp.isEmpty() && !rank.contains(sp)) rank.add(sp);
            }
            java.util.Set<String> off = Prefs.of(hub).getStringSet(SportsPage.OFF_LEAGUES, java.util.Collections.<String>emptySet());
            java.util.Set<String> away = hidden();
            List<String> leagues = new ArrayList<>();
            for (String lg : order) {
                String sp = Sports.sportOf(lg);
                if (off.contains(lg) || away.contains(sp) || (sport != null && !sport.equals(sp))) continue;
                leagues.add(lg);
            }
            final List<String> was = new ArrayList<>(leagues);
            java.util.Collections.sort(leagues, (x, y) -> {
                int a = rank.indexOf(Sports.sportOf(x)), b = rank.indexOf(Sports.sportOf(y));
                if (a != b) return (a < 0 ? 999 : a) - (b < 0 ? 999 : b);
                return was.indexOf(x) - was.indexOf(y);
            });
            for (final String lg : leagues) {
                final Sports.Game g = first.get(lg);
                final Sports.League league = leagueNamed(lg);
                View r = leagueRow(lg, g != null ? g.sport : Sports.sportOf(lg));
                r.setOnClickListener(v -> {
                    if (league != null) hub.push(SportsTeams.leaguePage(hub, league));
                });
                // the table alone, as it stands now, whether it plays today or not (the owner, 2026-12-21)
                r.setOnFocusChangeListener(PlayHub.chainFocus(r.getOnFocusChangeListener(), (v, has) -> {
                    if (has) tableOnly(lg, league);
                }));
                list.addView(r, PlayHub.lp(-1, -2, 0, 0, 0, 4));
            }
            return;
        }
        // how many competitions show, and where they're switched on and off
        java.util.Set<String> lg = new java.util.HashSet<>();
        for (Sports.Game g : l) lg.add(g.league);
        list.addView(leaguesBar(lg.size()), PlayHub.lp(-1, -2, 0, 0, 0, 6));
        // live first, then to come, then over
        // the first sport's games first (Soccer's, when it's first), then the next sport's; the competitions in the
        // owner's order inside (the owner, 2026-12-05)
        final List<String> rank = sportOrder();
        final Map<String, Integer> leagues = Scores.places(Sports.leagueOrder(hub)), lumen = Scores.places(Sports.leaguesInOrder(hub));
        java.util.Collections.sort(l, (a, b) -> {
            int sa = rank.indexOf(a.sport), sb = rank.indexOf(b.sport);
            if (sa != sb) return (sa < 0 ? 999 : sa) - (sb < 0 ? 999 : sb);
            int c = Scores.place(leagues, a.league) - Scores.place(leagues, b.league);
            // the rest as they were (the sort keeps equals in place)
            return c != 0 ? c : Scores.place(lumen, a.league) - Scores.place(lumen, b.league);
        });
        // the owner's own sort over it (Sort beside ↻, the owner, 2026-12-07): by time, latest first, by
        // competition, his teams first; "mine" leaves it as above
        final String by = Prefs.of(hub).getString(SORT, "mine");
        if (!by.equals("mine")) {
            final java.util.Set<Sports.Game> his = by.equals("teams") ? new java.util.HashSet<>(Teams.games(hub, l)) : java.util.Collections.<Sports.Game>emptySet();
            java.util.Collections.sort(l, (a, b) -> {
                switch (by) {
                    case "time": return Long.compare(a.startMs, b.startMs);
                    case "late": return Long.compare(b.startMs, a.startMs);
                    case "league": {
                        int c = a.league.compareToIgnoreCase(b.league);
                        return c != 0 ? c : Long.compare(a.startMs, b.startMs);
                    }
                    case "teams": return Boolean.compare(his.contains(b), his.contains(a));
                    default: return 0;
                }
            });
        }
        // a team followed: its games first (the owner, 2026-12-07); none followed, nothing changes
        final java.util.Set<Sports.Game> mine = new java.util.HashSet<>(Teams.games(hub, l));
        if (!mine.isEmpty()) {
            java.util.Collections.sort(l, (a, b) -> Boolean.compare(mine.contains(b), mine.contains(a)));
        }
        List<Sports.Game> live = new ArrayList<>(), later = new ArrayList<>(), over = new ArrayList<>();
        for (Sports.Game g : l) (g.live() ? live : g.state.equals("pre") ? later : over).add(g);
        final int[] names = {R.string.board_live_now, R.string.board_later, R.string.board_over};
        final List<List<Sports.Game>> parts = java.util.Arrays.asList(live, later, over);
        for (int i = 0; i < 3; i++) {
            final int k = i;
            final List<Sports.Game> part = parts.get(i);
            for (int j = 0; j < part.size(); j++) {
                final boolean first = j == 0;
                final Sports.Game g = part.get(j);
                final String state = g.state;
                stages.add(() -> {
                    if (first) head(hub.getString(names[k]), part.size());
                    list.addView(kept(g, state), PlayHub.lp(-1, -2, 0, 0, 0, 6));
                });
            }
        }
        // a screen's worth now, the rest behind
        stages.go(FIRST);
        if (android.os.SystemClock.uptimeMillis() < wantFirst && root.hasFocus() && !list.hasFocus()) focusFirstGame();
        wantFirst = 0;
        readAhead(l);
        Sports.Game top = !live.isEmpty() ? live.get(0) : !later.isEmpty() ? later.get(0) : over.get(0);
        if (shown == null || !l.contains(shown)) showSoon(top);
    }

    private void head(String title, int n) {
        LinearLayout r = new LinearLayout(hub);
        r.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = Ui.text(hub, 9.5f, Ui.bold, PlayHub.INK);
        t.setLetterSpacing(0.08f);
        boolean live = title.equals(hub.getString(R.string.board_live_now));
        t.setText((live ? "●  " : "") + title.toUpperCase(Locale.getDefault()));
        if (live) {
            android.text.SpannableString sp = new android.text.SpannableString(t.getText());
            sp.setSpan(new android.text.style.ForegroundColorSpan(0xFFFF4D63), 0, 1, 0);
            t.setText(sp);
        }
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView c = Ui.text(hub, 9.5f, Ui.medium, PlayHub.SOFT);
        c.setText(hub.getResources().getQuantityString(R.plurals.board_games, n, n));
        r.addView(c);
        list.addView(r, PlayHub.lp(-1, -2, 6, 3, 4, 3));
    }

    /** "Showing 58 leagues   Edit League List ›": OK picks which competitions show. */
    private View leaguesBar(int n) {
        final LinearLayout b = new LinearLayout(hub);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setPadding(Ui.dp(10), Ui.dp(4), Ui.dp(10), Ui.dp(4));
        TextView a = Ui.text(hub, 10, Ui.medium, PlayHub.SOFT);
        a.setText(hub.getResources().getQuantityString(R.plurals.board_showing, n, n));
        b.addView(a, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView e = Ui.text(hub, 10, Ui.bold, BLUE);
        e.setText(hub.getString(R.string.board_edit_leagues) + "  ›");
        b.addView(e);
        b.setBackground(ring(0x14FFFFFF, 0x33FFFFFF));
        b.setFocusable(true);
        b.setClickable(true);
        b.setOnFocusChangeListener((v, has) -> b.setBackground(ring(has ? 0x40FFFFFF : 0x14FFFFFF, has ? 0xFFFFFFFF : 0x33FFFFFF)));
        // a page of its own, as the phone's: sports and leagues on or off, ▲ ▼ to put them in order (the owner,
        // 2026-12-05)
        b.setOnClickListener(v -> hub.push(new LeagueEditor(hub).view()));
        // beside it, small: read the scores again now (the owner, 2026-12-05: they weren't always up to date)
        LinearLayout row = new LinearLayout(hub);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(b, new LinearLayout.LayoutParams(0, -2, 1f));
        final TextView r = Ui.text(hub, 12, Ui.bold, PlayHub.INK);
        // the phone's icon, not a sign (the owner, 2026-12-21)
        r.setText("");
        android.graphics.drawable.Drawable rMark = hub.getDrawable(R.drawable.mi_refresh).mutate();
        rMark.setBounds(0, 0, Ui.dp(15), Ui.dp(15));
        rMark.setTint(r.getCurrentTextColor());
        r.setCompoundDrawables(rMark, null, null, null);
        r.setPadding(Ui.dp(5), 0, 0, 0);
        r.setGravity(Gravity.CENTER);
        r.setContentDescription(hub.getString(R.string.board_refresh));
        r.setBackground(ring(0x14FFFFFF, 0x33FFFFFF));
        r.setFocusable(true);
        r.setClickable(true);
        r.setOnFocusChangeListener((v, has) -> r.setBackground(ring(has ? 0x40FFFFFF : 0x14FFFFFF, has ? 0xFFFFFFFF : 0x33FFFFFF)));
        r.setOnClickListener(v -> {
            synchronized (infos) {
                infos.clear();
            }
            none.clear();
            focusRefresh = true;
            load(true);
        });
        if (focusRefresh) {
            focusRefresh = false;
            r.post(r::requestFocus);
        }
        row.addView(r, PlayHub.lp(Ui.dp(26), Ui.dp(26), 6, 0, 0, 0));
        // Sort: orange when not the owner's own order
        final boolean sorted = !Prefs.of(hub).getString(SORT, "mine").equals("mine");
        final TextView so = Ui.text(hub, 12, Ui.bold, sorted ? Tint.main : PlayHub.INK);
        // the phone's icon, not a sign (the owner, 2026-12-21)
        so.setText("");
        android.graphics.drawable.Drawable soMark = hub.getDrawable(R.drawable.mi_swap_vert).mutate();
        soMark.setBounds(0, 0, Ui.dp(15), Ui.dp(15));
        soMark.setTint(so.getCurrentTextColor());
        so.setCompoundDrawables(soMark, null, null, null);
        so.setPadding(Ui.dp(5), 0, 0, 0);
        so.setGravity(Gravity.CENTER);
        so.setContentDescription(hub.getString(R.string.board_sort));
        so.setBackground(ring(sorted ? Tint.a(0x2E) : 0x14FFFFFF, sorted ? Tint.main : 0x33FFFFFF));
        so.setFocusable(true);
        so.setClickable(true);
        so.setOnFocusChangeListener((v, has) -> so.setBackground(ring(has ? 0x40FFFFFF : sorted ? Tint.a(0x2E) : 0x14FFFFFF, has ? 0xFFFFFFFF : sorted ? Tint.main : 0x33FFFFFF)));
        so.setOnClickListener(v -> {
            final String[] keys = {"mine", "time", "late", "league", "teams"};
            final String[] names = {hub.getString(R.string.sort_mine), hub.getString(R.string.sort_time), hub.getString(R.string.sort_late), hub.getString(R.string.sort_league), hub.getString(R.string.sort_teams)};
            int at = java.util.Arrays.asList(keys).indexOf(Prefs.of(hub).getString(SORT, "mine"));
            TvPicker.show(hub.act, hub.getString(R.string.board_sort), names, Math.max(0, at), w -> {
                Prefs.of(hub).edit().putString(SORT, keys[w]).apply();
                focusSort = true;
                render();
            });
        });
        if (focusSort) {
            focusSort = false;
            so.post(so::requestFocus);
        }
        row.addView(so, PlayHub.lp(Ui.dp(26), Ui.dp(26), 6, 0, 0, 0));
        return row;
    }

    /** Refresh was pressed: it keeps focus once the games are back. */
    private boolean focusRefresh;

    // ---- a game's card: the competition's badge, the two sides in their colours, the score, the clock -----

    /** Cards a screen shows, and one or two more. */
    private static final int FIRST = 9;

    private View kept(Sports.Game g, String state) {
        View v = card(g);
        cards.add(new Scores.Card(g, v, this::card, state));
        return v;
    }

    private View card(final Sports.Game g) {
        final FrameLayout outer = new FrameLayout(hub);
        final GradientDrawable frame = new GradientDrawable();
        if (phone && !(g.homeId.isEmpty() && g.awayId.isEmpty())) {
            frame.setColor(0xFF171A21);
            frame.setCornerRadius(Ui.dpf(14));
            outer.setBackground(frame);
            outer.setClipToOutline(true);
            outer.addView(phoneBody(g), PlayHub.match());
            return wire(outer, g);
        }
        frame.setColor(0xFF1B2150);
        frame.setCornerRadius(Ui.dpf(18));
        frame.setStroke(Ui.dp(1), 0x40FFFFFF);
        outer.setBackground(frame);
        outer.setClipToOutline(true);
        LinearLayout c = new LinearLayout(hub);
        // the competition's badge down the left
        FrameLayout strip = new FrameLayout(hub);
        ImageView lg = new ImageView(hub);
        lg.setScaleType(ImageView.ScaleType.FIT_CENTER);
        lg.setAlpha(0.85f);
        strip.addView(lg, new FrameLayout.LayoutParams(Ui.dp(22), Ui.dp(22), Gravity.CENTER));
        String logo = Sports.LEAGUE_LOGOS.get(g.league);
        if (logo != null) hub.art.into(lg, logo, Ui.dp(56));
        c.addView(strip, new LinearLayout.LayoutParams(Ui.dp(42), -1));
        LinearLayout teams = new LinearLayout(hub);
        teams.setOrientation(LinearLayout.VERTICAL);
        boolean scores = !g.state.equals("pre") && !g.homeScore.isEmpty();
        if (g.homeId.isEmpty() && g.awayId.isEmpty()) {
            // a race or a golf week: one line, the competition over the event's name, not two "sides" (the owner,
            // 2026-12-05: Formula 1 read as a team against "Etihad Airways…")
            LinearLayout one = new LinearLayout(hub);
            one.setOrientation(LinearLayout.VERTICAL);
            one.setGravity(Gravity.CENTER_VERTICAL);
            one.setPadding(Ui.dp(12), Ui.dp(12), Ui.dp(12), Ui.dp(12));
            one.setBackground(fade(0xFF3A3F6A));
            TextView lgName = Ui.text(hub, 10.5f, Ui.bold, PlayHub.SOFT);
            lgName.setText(g.league);
            one.addView(lgName);
            TextView ev = Ui.text(hub, 14, Ui.heavy, PlayHub.INK);
            ev.setText(g.away);
            ev.setSingleLine(false);
            ev.setMaxLines(2);
            ev.setEllipsize(TextUtils.TruncateAt.END);
            one.addView(ev, PlayHub.lp(-1, -2, 0, 3, 0, 0));
            teams.addView(one, new LinearLayout.LayoutParams(-1, Ui.dp(80)));
        } else {
            teams.addView(side(g.away, g.awayShort, g.awayLogo, g.awayColor, g.awayRecord, "", scores ? g.awayScore : "", 0xFF2A3350, 40, 13, g.awayReds));
            teams.addView(side(g.home, g.homeShort, g.homeLogo, g.homeColor, g.homeRecord, "", scores ? g.homeScore : "", 0xFF4A2440, 40, 13, g.homeReds));
        }
        c.addView(teams, new LinearLayout.LayoutParams(0, -2, 1f));
        c.addView(clock(g, 10, true), new LinearLayout.LayoutParams(Ui.dp(96), -1));
        outer.addView(c, PlayHub.match());
        return wire(outer, g);
    }

    /** A card's OK, hold and focus ring, whichever look it has. */
    private View wire(final FrameLayout outer, final Sports.Game g) {
        outer.setFocusable(true);
        outer.setClickable(true);
        outer.setTag(GAME);
        outer.setOnClickListener(v -> {
            // its page: the channel previewing here goes on there, the same player (the owner, 2026-12-05);
            // else its page previews by itself
            if (previewGame == g && pv != null && pv.getPlayerError() == null && previewAt < previewOrder.size()) {
                GamePage.carry = pv;
                GamePage.carryCh = previewOrder.get(previewAt);
                GamePage.carryGame = g.id;
                if (PlayVideo.preview == pv) PlayVideo.preview = null;
                pv = null;
            }
            stopPreview();
            hub.push(new GamePage(hub, g).view());
        });
        // held: it previews here, at the top of the right side (the owner, 2026-12-05)
        outer.setOnLongClickListener(v -> {
            // held again on the one previewing: it stops
            if (previewGame == g) {
                stopPreview();
                showSoon(g);
            } else {
                preview(g);
            }
            return true;
        });
        // in focus: an orange line round it, drawn over the teams' colours so it's seen (the owner, 2026-12-05), and
        // no growing
        final GradientDrawable edge = new GradientDrawable();
        // the same roundness as the card itself, so the teams' strip sits inside the line (the owner, 2026-12-21)
        final float round = Ui.dpf(phone && !(g.homeId.isEmpty() && g.awayId.isEmpty()) ? 14 : 18);
        edge.setCornerRadius(round);
        edge.setStroke(Ui.dp(3), PlayHub.ringColor(hub));
        // the card's own line drawn over the teams' colours too, so its whole outline shows (the owner, 2026-12-05:
        // the blue and the red ran over it)
        final GradientDrawable rim = new GradientDrawable();
        rim.setCornerRadius(round);
        rim.setStroke(Ui.dp(1), 0x59FFFFFF);
        outer.setForeground(rim);
        outer.setOnFocusChangeListener((v, has) -> {
            outer.setForeground(has ? edge : rim);
            if (has) showSoon(g);
        });
        return outer;
    }

    /** The phone's card: the strip in both colours, the two sides and their scores, a line, how it stands and the competition. */
    private View phoneBody(Sports.Game g) {
        LinearLayout c = new LinearLayout(hub);
        // the strip down the left: the first side's colour over the second's
        LinearLayout strip = new LinearLayout(hub);
        strip.setOrientation(LinearLayout.VERTICAL);
        View top = new View(hub), bottom = new View(hub);
        top.setBackgroundColor(lift(GamePage.team(g.awayColor, 0xFF5C6B8A)));
        bottom.setBackgroundColor(lift(GamePage.team(g.homeColor, 0xFF8A5C6B)));
        strip.addView(top, new LinearLayout.LayoutParams(-1, 0, 1f));
        strip.addView(bottom, new LinearLayout.LayoutParams(-1, 0, 1f));
        c.addView(strip, new LinearLayout.LayoutParams(Ui.dp(5), -1));
        boolean scores = !g.state.equals("pre") && !g.homeScore.isEmpty();
        int a = num(g.awayScore), h = num(g.homeScore);
        boolean over = g.state.equals("post");
        LinearLayout teams = new LinearLayout(hub);
        teams.setOrientation(LinearLayout.VERTICAL);
        teams.setPadding(Ui.dp(12), Ui.dp(6), Ui.dp(12), Ui.dp(6));
        teams.addView(phoneSide(g.away, g.awayShort, g.awayLogo, g.awayRecord, scores ? g.awayScore : "", over && a < h, g.awayReds));
        teams.addView(phoneSide(g.home, g.homeShort, g.homeLogo, g.homeRecord, scores ? g.homeScore : "", over && h < a, g.homeReds));
        c.addView(teams, new LinearLayout.LayoutParams(0, -2, 1f));
        View line = new View(hub);
        line.setBackgroundColor(0x26FFFFFF);
        c.addView(line, PlayHub.lp(Ui.dp(1), -1, 0, 10, 0, 10));
        // the right: how it stands over the competition's badge and name
        LinearLayout right = new LinearLayout(hub);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        right.setPadding(Ui.dp(12), 0, Ui.dp(14), 0);
        if (g.live()) {
            LinearLayout on = new LinearLayout(hub);
            on.setGravity(Gravity.CENTER_VERTICAL);
            TextView pill = Ui.text(hub, 9, Ui.bold, 0xFFFFFFFF);
            pill.setPadding(Ui.dp(7), Ui.dp(1), Ui.dp(7), Ui.dp(1));
            pill.setText("● LIVE");
            pill.setBackground(PlayHub.pill(0xFFE5304A, 8));
            pills.put(g.id, pill);
            if (previewGame == g) playing(pill, true);
            on.addView(pill);
            TextView k = Ui.text(hub, 11, Ui.bold, 0xFFFFFFFF);
            k.setText(g.clock);
            on.addView(k, PlayHub.lp(-2, -2, 8, 0, 0, 0));
            // at the right, over the competition (the owner, 2026-12-21: it sat at the left)
            right.addView(on, new LinearLayout.LayoutParams(-2, -2));
        } else {
            TextView st = Ui.text(hub, 11, Ui.semibold, 0xFFFFFFFF);
            st.setText(over ? hub.getString(R.string.board_final) : status(g));
            st.setSingleLine(true);
            st.setGravity(Gravity.END);
            right.addView(st, new LinearLayout.LayoutParams(-2, -2));
        }
        LinearLayout lg = new LinearLayout(hub);
        lg.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        String logo = Sports.LEAGUE_LOGOS.get(g.league);
        if (logo != null) {
            ImageView li = new ImageView(hub);
            li.setScaleType(ImageView.ScaleType.FIT_CENTER);
            // bigger (the owner, 2026-12-21), the badge made for dark backgrounds (Sports.parse)
            lg.addView(li, PlayHub.lp(Ui.dp(26), Ui.dp(26), 0, 0, 7, 0));
            hub.art.into(li, logo, Ui.dp(72));
        }
        TextView ln = Ui.text(hub, 10, Ui.medium, 0xFFB3B8C4);
        ln.setText(g.league);
        ln.setSingleLine(true);
        ln.setEllipsize(TextUtils.TruncateAt.END);
        ln.setMaxWidth(Ui.dp(104));
        lg.addView(ln);
        right.addView(lg, PlayHub.lp(-2, -2, 0, 5, 0, 0));
        c.addView(right, new LinearLayout.LayoutParams(Ui.dp(146), -1));
        return c;
    }

    /** A competition in Tables: its badge small, its name, its sport's icon at the end; compact (the owner, 2026-12-21). */
    private View leagueRow(String league, String sportName) {
        final LinearLayout r = new LinearLayout(hub);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Ui.dp(10), Ui.dp(6), Ui.dp(12), Ui.dp(6));
        ImageView badge = new ImageView(hub);
        badge.setScaleType(ImageView.ScaleType.FIT_CENTER);
        String logo = Sports.LEAGUE_LOGOS.get(league);
        if (logo != null) hub.art.into(badge, logo, Ui.dp(64));
        else {
            badge.setImageResource(SportsPage.mark(sportName));
            badge.setColorFilter(0xFFFFFFFF);
        }
        r.addView(badge, PlayHub.lp(Ui.dp(22), Ui.dp(22), 0, 0, 10, 0));
        TextView n = Ui.text(hub, 11.5f, Ui.semibold, 0xFFFFFFFF);
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.END);
        n.setText(league);
        r.addView(n, new LinearLayout.LayoutParams(0, -2, 1f));
        ImageView sp = new ImageView(hub);
        sp.setImageResource(SportsPage.mark(sportName));
        sp.setColorFilter(0x99FFFFFF);
        r.addView(sp, PlayHub.lp(Ui.dp(13), Ui.dp(13), 8, 0, 0, 0));
        r.setFocusable(true);
        r.setClickable(true);
        final int edge = PlayHub.ringColor(hub);
        r.setBackground(ring(0x14FFFFFF, 0));
        r.setOnFocusChangeListener((v, has) -> {
            GradientDrawable d = ring(has ? 0x33FFFFFF : 0x14FFFFFF, 0);
            d.setCornerRadius(Ui.dpf(10));
            if (has) d.setStroke(Ui.dp(2), edge);
            r.setBackground(d);
        });
        GradientDrawable d = ring(0x14FFFFFF, 0);
        d.setCornerRadius(Ui.dpf(10));
        r.setBackground(d);
        return r;
    }

    private static Sports.League leagueNamed(String name) {
        for (Sports.League x : Sports.LEAGUES) if (x.name.equals(name)) return x;
        return null;
    }

    private String tableFor;

    /** Tables: the competition's name and its table at the right, nothing about the day. */
    private void tableOnly(final String name, final Sports.League league) {
        want = null;
        shown = null;
        hub.main.removeCallbacks(fill);
        if (name.equals(tableFor) && side.getChildCount() > 0) return;
        tableFor = name;
        bigCard = null;
        side.removeAllViews();
        TextView n = Ui.text(hub, 18, Ui.heavy, PlayHub.INK);
        n.setText(name);
        side.addView(n, PlayHub.lp(-1, -2, 4, 4, 0, 6));
        if (league == null) return;
        final LinearLayout box = new LinearLayout(hub);
        box.setOrientation(LinearLayout.VERTICAL);
        side.addView(box, new LinearLayout.LayoutParams(-1, -2));
        SportsTeams.standingsInto(hub, box, league, () -> name.equals(tableFor) && box.isAttachedToWindow());
    }

    private static int num(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (RuntimeException e) {
            return -1;
        }
    }

    private View phoneSide(String name, String shortName, String logo, String record, String score, boolean lost, int redCards) {
        LinearLayout r = new LinearLayout(hub);
        r.setGravity(Gravity.CENTER_VERTICAL);
        ImageView crest = new ImageView(hub);
        crest.setScaleType(ImageView.ScaleType.FIT_CENTER);
        r.addView(crest, PlayHub.lp(Ui.dp(22), Ui.dp(22), 0, 0, 10, 0));
        if (logo != null && !logo.isEmpty()) hub.art.into(crest, logo, Ui.dp(64));
        LinearLayout words = new LinearLayout(hub);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView n = Ui.text(hub, 12, Ui.bold, 0xFFFFFFFF);
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.END);
        n.setText(name.isEmpty() ? shortName : name);
        // its red cards just after the name (the owner, 2026-12-21)
        reds(n, redCards);
        words.addView(n, new LinearLayout.LayoutParams(-2, -2));
        if (!record.isEmpty()) {
            TextView w = Ui.text(hub, 9, Ui.medium, 0xFF9AA0AC);
            w.setText(record);
            words.addView(w);
        }
        r.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView s = Ui.text(hub, 16, Ui.heavy, lost ? 0xFFB3B8C4 : 0xFFFFFFFF);
        s.setText(score);
        r.addView(s);
        r.setLayoutParams(new LinearLayout.LayoutParams(-1, Ui.dp(33)));
        return r;
    }

    /** Little red cards after a name, one per card shown, overlapping a little as on a sports app. */
    static void reds(TextView name, int count) {
        if (count <= 0) return;
        int h = Math.round(name.getTextSize() * 0.82f), w = Math.round(h * 0.68f), step = Math.round(w * 0.55f);
        int n = Math.min(count, 3);
        android.graphics.drawable.Drawable[] cards = new android.graphics.drawable.Drawable[n];
        for (int i = 0; i < n; i++) {
            GradientDrawable c = new GradientDrawable();
            c.setColor(0xFFE5232E);
            c.setCornerRadius(Ui.dpf(1.5f));
            c.setStroke(Math.max(1, Ui.dp(1) / 2), 0x66000000);
            cards[i] = c;
        }
        android.graphics.drawable.LayerDrawable all = new android.graphics.drawable.LayerDrawable(cards);
        for (int i = 0; i < n; i++) all.setLayerInset(i, i * step, 0, (n - 1 - i) * step, 0);
        all.setBounds(0, 0, w + (n - 1) * step, h);
        name.setCompoundDrawables(null, null, all, null);
        name.setCompoundDrawablePadding(Ui.dp(6));
    }

    private static final int NAVY = 0xFF1B2150;

    /**
     * A team's colour fading across into the card's blue: full at the start, half way by the middle, almost
     * gone at the end (the owner, 2026-12-05: blended more, as theirs, not a solid band).
     */
    static GradientDrawable fade(int col) {
        return new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Ui.mix(col, NAVY, 0.08f), Ui.mix(col, NAVY, 0.5f), Ui.mix(col, NAVY, 0.88f)});
    }

    /** A table row's background: its team's colour fading across, else its zone's, faint, else plain. */
    static GradientDrawable band(int color, int zone) {
        if (color != 0) return fade(color);
        int base = zone != 0 ? Ui.mix(zone, 0xFF1A2040, 0.75f) : 0xFF1C2140;
        return new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{base, Ui.mix(base, 0xFF161A2E, 0.6f)});
    }

    /** One side: a band in its colour fading across, the crest, the name and under it the record (and where it plays), the score. */
    private View side(String name, String shortName, String logo, String color, String record, String where, String score, int fallback, int hDp, float size, int redCards) {
        LinearLayout r = new LinearLayout(hub);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Ui.dp(12), 0, Ui.dp(16), 0);
        int col = GamePage.team(color, fallback);
        r.setBackground(sideBg(col));
        ImageView crest = new ImageView(hub);
        crest.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int cs = Math.round(hDp * 0.6f);
        r.addView(crest, PlayHub.lp(Ui.dp(cs), Ui.dp(cs), 0, 0, 12, 0));
        if (logo != null && !logo.isEmpty()) hub.art.into(crest, logo, Ui.dp(cs * 2));
        LinearLayout words = new LinearLayout(hub);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView n = Ui.text(hub, size, Ui.bold, 0xFFFFFFFF);
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.END);
        n.setText(name.isEmpty() ? shortName : name);
        // its red cards just after the name (the owner, 2026-12-21)
        reds(n, redCards);
        words.addView(n, new LinearLayout.LayoutParams(-2, -2));
        String sub = record + (where.isEmpty() ? "" : (record.isEmpty() ? "" : " · ") + where);
        if (!sub.isEmpty()) {
            TextView w = Ui.text(hub, size * 0.62f, Ui.medium, 0xD9FFFFFF);
            w.setText(sub);
            words.addView(w);
        }
        r.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView s = Ui.text(hub, size + 7, Ui.heavy, 0xFFFFFFFF);
        s.setText(score);
        r.addView(s);
        r.setLayoutParams(new LinearLayout.LayoutParams(-1, Ui.dp(hDp)));
        return r;
    }

    /** LIVE and the clock with a bar of how far in; or when it starts; or that it's over; a › on a card. */
    /** The games' LIVE tags in the list, so the one previewing reads PLAYING. */
    private final Map<String, TextView> pills = new HashMap<>();

    private void playing(TextView pill, boolean on) {
        if (on) {
            pill.setText(hub.getString(R.string.board_playing));
            GradientDrawable d = new GradientDrawable();
            d.setCornerRadius(Ui.dpf(8));
            d.setColor(0x335CC8FF);
            d.setStroke(Ui.dp(1), BLUE);
            pill.setBackground(d);
            pill.setTextColor(BLUE);
        } else {
            pill.setText("● LIVE");
            pill.setBackground(PlayHub.pill(0xFFE5304A, 8));
            pill.setTextColor(0xFFFFFFFF);
        }
    }

    private void markPlaying() {
        for (Map.Entry<String, TextView> e : pills.entrySet())
            playing(e.getValue(), previewGame != null && previewGame.id.equals(e.getKey()));
    }

    private View clock(Sports.Game g, float size, boolean arrow) {
        LinearLayout outer = new LinearLayout(hub);
        outer.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout c = new LinearLayout(hub);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(Ui.dp(14), 0, Ui.dp(6), 0);
        TextView pill = Ui.text(hub, size - 1, Ui.bold, 0xFFFFFFFF);
        pill.setPadding(Ui.dp(8), Ui.dp(2), Ui.dp(8), Ui.dp(2));
        TextView t = Ui.text(hub, size + 3, Ui.bold, PlayHub.INK);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        if (g.live()) {
            pill.setText("● LIVE");
            pill.setBackground(PlayHub.pill(0xFFE5304A, 8));
            if (arrow) {
                pills.put(g.id, pill);
                if (previewGame == g) playing(pill, true);
            }
            c.addView(pill, new LinearLayout.LayoutParams(-2, -2));
            t.setText(g.clock);
            c.addView(t, PlayHub.lp(-2, -2, 0, 4, 0, 6));
            int pct = minutePct(g);
            FrameLayout bar = new FrameLayout(hub);
            bar.setBackground(PlayHub.pill(0x40FFFFFF, 2));
            View fill = new View(hub);
            fill.setBackground(PlayHub.pill(0xFFFF5A6E, 2));
            bar.addView(fill, new FrameLayout.LayoutParams(-1, -1));
            fill.setPivotX(0);
            fill.setScaleX(Math.max(0.04f, (pct < 0 ? 50 : pct) / 100f));
            c.addView(bar, new LinearLayout.LayoutParams(-1, Ui.dp(4)));
        } else {
            t.setText(status(g));
            c.addView(t);
        }
        outer.addView(c, new LinearLayout.LayoutParams(0, -2, 1f));
        if (arrow) {
            TextView a = Ui.text(hub, 16, Ui.bold, PlayHub.SOFT);
            a.setText("›");
            outer.addView(a, PlayHub.lp(-2, -2, 0, 0, 10, 0));
        }
        outer.setBackgroundColor(0x14000000);
        return outer;
    }

    /** How far into a soccer game, from its clock ("57'", "90'+7'", "HT"); -1 when it can't tell. */
    private static int minutePct(Sports.Game g) {
        String k = g.clock.trim();
        if (k.equalsIgnoreCase("HT")) return 50;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d{1,3})").matcher(k);
        if (!m.find() || !"Soccer".equals(g.sport)) return -1;
        return Math.min(100, Integer.parseInt(m.group(1)) * 100 / 90);
    }

    private String status(Sports.Game g) {
        if (g.state.equals("post")) return g.clock.isEmpty() ? "FT" : g.clock;
        if (g.startMs <= 0) return g.clock;
        return android.text.format.DateFormat.getTimeFormat(hub).format(new Date(g.startMs));
    }

    // ---- the right: the game in focus, its channels, its table ----------------------------------------

    private final Runnable fill = this::fillSide;
    private Sports.Game want;

    private void showSoon(Sports.Game g) {
        want = g;
        hub.main.removeCallbacks(fill);
        hub.main.postDelayed(fill, 90);
    }

    /** One thread of its own for the right side's lookups, the stale ones skipped (the shared ones queued them up). */
    private static final java.util.concurrent.ExecutorService side1 = java.util.concurrent.Executors.newSingleThreadExecutor();
    /** Reading ahead, apart: what's asked for the game in focus never waits behind it. */
    private static final java.util.concurrent.ExecutorService ahead = java.util.concurrent.Executors.newSingleThreadExecutor();
    private static final Map<String, Integer> counts = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.Set<String> none = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private static MatchInfo infoKept(Sports.Game g, int day) {
        synchronized (infos) {
            // each game's own: ESPN's page for a game has only its two teams' divisions (the owner, 2026-12-21:
            // Nuggets v Clippers showed the Pacific alone, from another game's page)
            return infos.get(g.league + "|" + day + "|" + g.id);
        }
    }

    /** The game in focus, big, at the top of the right side. */
    private View bigOne(Sports.Game g) {
        FrameLayout big = new FrameLayout(hub);
        GradientDrawable bf = new GradientDrawable();
        bf.setColor(0xFF1B2150);
        bf.setCornerRadius(Ui.dpf(22));
        big.setBackground(bf);
        big.setClipToOutline(true);
        // its line drawn over what's inside, so it runs all the way round (the owner, 2026-12-21: only the right side had it)
        GradientDrawable bl = new GradientDrawable();
        bl.setCornerRadius(Ui.dpf(22));
        bl.setStroke(Ui.dp(2), 0x80FFFFFF);
        big.setForeground(bl);
        LinearLayout c = new LinearLayout(hub);
        LinearLayout teams = new LinearLayout(hub);
        teams.setOrientation(LinearLayout.VERTICAL);
        boolean scores = !g.state.equals("pre") && !g.homeScore.isEmpty();
        boolean two = !g.homeId.isEmpty() || !g.awayId.isEmpty();
        // soccer reads home first (its first side is the home one), the rest away first
        boolean soccer = "Soccer".equals(g.sport);
        String first = two ? hub.getString(soccer ? R.string.board_home : R.string.board_away) : "", second = two ? hub.getString(soccer ? R.string.board_away : R.string.board_home) : "";
        if (g.homeId.isEmpty() && g.awayId.isEmpty()) {
            LinearLayout one = new LinearLayout(hub);
            one.setOrientation(LinearLayout.VERTICAL);
            one.setGravity(Gravity.CENTER_VERTICAL);
            one.setPadding(Ui.dp(16), Ui.dp(14), Ui.dp(16), Ui.dp(14));
            one.setBackground(fade(0xFF3A3F6A));
            TextView lgName = Ui.text(hub, 12, Ui.bold, PlayHub.SOFT);
            lgName.setText(g.league);
            one.addView(lgName);
            TextView ev = Ui.text(hub, 18, Ui.heavy, PlayHub.INK);
            ev.setText(g.away);
            ev.setSingleLine(false);
            ev.setMaxLines(2);
            one.addView(ev, PlayHub.lp(-1, -2, 0, 4, 0, 0));
            teams.addView(one, new LinearLayout.LayoutParams(-1, Ui.dp(112)));
        } else {
            teams.addView(side(g.away, g.awayShort, g.awayLogo, g.awayColor, g.awayRecord, first, scores ? g.awayScore : "", 0xFF2A3350, 56, 17, g.awayReds));
            teams.addView(side(g.home, g.homeShort, g.homeLogo, g.homeColor, g.homeRecord, second, scores ? g.homeScore : "", 0xFF4A2440, 56, 17, g.homeReds));
        }
        c.addView(teams, new LinearLayout.LayoutParams(0, -2, 1f));
        c.addView(clock(g, 11, false), new LinearLayout.LayoutParams(Ui.dp(120), -1));
        big.addView(c, PlayHub.match());
        return big;
    }

    private void fillSide() {
        final Sports.Game g = want;
        if (g == null || !root.isAttachedToWindow() && shown != null) return;
        // a game previewing: the right side stays on it (held OK on another changes it)
        if (previewGame != null && g != previewGame) return;
        shown = g;
        // built whole, then put in at once, from what's already known: moving down the games stays smooth (the
        // owner, 2026-12-05: the right side blanked and filled in on each step)
        LinearLayout page = new LinearLayout(hub);
        page.setOrientation(LinearLayout.VERTICAL);
        if (mode == 3) {
            side.removeAllViews();
            networks(g);
            return;
        }
        if (previewGame == g && previewBox != null) {
            if (previewBox.getParent() instanceof android.view.ViewGroup) ((android.view.ViewGroup) previewBox.getParent()).removeView(previewBox);
            page.addView(previewBox, PlayHub.lp(-1, -2, 0, 0, 0, 10));
        }
        View big = bigOne(g);
        bigCard = new Scores.Card(g, big, this::bigOne);
        page.addView(big, new LinearLayout.LayoutParams(-1, -2));
        if (previewGame == g) {
            goalsRow = watching(g);
            page.addView(goalsRow, PlayHub.lp(-1, -2, 0, 10, 0, 0));
        } else {
            final TextView on = Ui.text(hub, 12, Ui.medium, PlayHub.SOFT);
            Integer n = counts.get(g.id);
            on.setText(n != null ? hub.getString(R.string.board_on_channels, n) + "  ·  " + hub.getString(R.string.board_hold_ok)
                    : g.league + (g.networks.isEmpty() ? "" : "  ·  " + TextUtils.join(", ", g.networks)));
            page.addView(on, PlayHub.lp(-1, -2, 4, 8, 0, 10));
            final LinearLayout table = new LinearLayout(hub);
            table.setOrientation(LinearLayout.VERTICAL);
            page.addView(table, new LinearLayout.LayoutParams(-1, -2));
            MatchInfo info = infoKept(g, day);
            Map<String, String> colors = Sports.colorsKept(g.league);
            boolean drawn = info != null && colors != null;
            if (drawn && !info.table.isEmpty()) table(table, g, info, mode == 2, colors);
            if (n == null || !drawn) {
                final int d = day;
                final android.content.Context app = hub.getApplicationContext();
                side1.execute(() -> {
                    if (shown != g) return;
                    Integer count = counts.get(g.id);
                    if (count == null) {
                        try {
                            count = Sports.quick(g, channels(app)).size();
                            counts.put(g.id, count);
                        } catch (RuntimeException e) {
                            Trouble.caught("board channels", e);
                        }
                    }
                    MatchInfo m = info(g, d);
                    final Map<String, String> cols = m != null && !m.table.isEmpty() ? Sports.colors(g.league) : new HashMap<>();
                    final Integer cnt = count;
                    hub.main.post(() -> {
                        if (hub.isDestroyed() || shown != g || previewGame == g) return;
                        if (cnt != null) on.setText(hub.getString(R.string.board_on_channels, cnt) + "  ·  " + hub.getString(R.string.board_hold_ok));
                        if (!drawn && m != null && !m.table.isEmpty()) table(table, g, m, mode == 2, cols);
                    });
                });
            }
        }
        side.removeAllViews();
        side.addView(page, new LinearLayout.LayoutParams(-1, -2));
    }

    private static List<M3u.Channel> channels(android.content.Context app) {
        if (allChannels == null) {
            List<M3u.Channel> all = new ArrayList<>();
            for (M3u.Playlist p : M3u.shown(app)) all.addAll(M3u.channels(app, p));
            allChannels = all;
        }
        return allChannels;
    }

    private static MatchInfo info(Sports.Game g, int day) {
        MatchInfo m = infoKept(g, day);
        if (m != null) return m;
        // asked already and ESPN had none: not again each time the game is stood on
        if (none.contains(g.id)) return null;
        try {
            m = MatchInfo.of(g);
        } catch (RuntimeException e) {
            m = null;
        }
        if (m != null) synchronized (infos) {
            infos.put(g.league + "|" + day + "|" + g.id, m);
        }
        else none.add(g.id);
        return m;
    }

    /** Each competition's table and colours read ahead, the games' counts too, so the right side is ready. */
    private void readAhead(List<Sports.Game> l) {
        final List<Sports.Game> firsts = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Sports.Game g : l) if (seen.add(g.league)) firsts.add(g);
        final List<Sports.Game> all = new ArrayList<>(l);
        final int d = day;
        final android.content.Context app = hub.getApplicationContext();
        ahead.execute(() -> {
            for (Sports.Game g : firsts) {
                if (!root.isAttachedToWindow() && shown != null) return;
                MatchInfo m = info(g, d);
                if (m != null && !m.table.isEmpty()) Sports.colors(g.league);
            }
            try {
                List<M3u.Channel> ch = channels(app);
                for (Sports.Game g : all) if (!counts.containsKey(g.id)) counts.put(g.id, Sports.quick(g, ch).size());
            } catch (RuntimeException e) {
                Trouble.caught("board read ahead", e);
            }
        });
    }

    // ---- held OK: the game previewing at the top of the right side, OK still opens its page ---------------

    private Sports.Game previewGame;
    private FrameLayout previewBox;
    private android.view.TextureView tex;
    private androidx.media3.exoplayer.ExoPlayer pv;
    private List<M3u.Channel> previewOrder = new ArrayList<>();
    private int previewAt;

    private void preview(final Sports.Game g) {
        stopPreview();
        previewGame = g;
        previewOrder = new ArrayList<>();
        previewAt = 0;
        markPlaying();
        if (previewBox == null) {
            // as wide as the right side and 16:9 under it (the owner, 2026-12-05: it took the whole side)
            previewBox = new FrameLayout(hub) {
                @Override
                protected void onMeasure(int w, int h) {
                    int width = View.MeasureSpec.getSize(w);
                    int exact = View.MeasureSpec.makeMeasureSpec(width * 9 / 16, View.MeasureSpec.EXACTLY);
                    super.onMeasure(w, exact);
                }
            };
            previewBox.setBackground(PlayHub.pill(0xFF000000, 20));
            previewBox.setClipToOutline(true);
            tex = new android.view.TextureView(hub);
            previewBox.addView(tex, PlayHub.match());
        }
        want = g;
        fillSide();
        final android.content.Context app = hub.getApplicationContext();
        // the quick look first (the channels named for this game), so it plays in a moment; the whole search
        // after it, for the ones to go on to (the owner, 2026-12-05: black for long, theirs about a second)
        new Thread(() -> {
            final List<M3u.Channel> fast = new ArrayList<>();
            try {
                fast.addAll(quickOrder(g, channels(app)));
            } catch (RuntimeException e) {
                Trouble.caught("board preview", e);
            }
            hub.main.post(() -> {
                if (previewGame != g || hub.isDestroyed() || !previewOrder.isEmpty() || fast.isEmpty()) return;
                previewOrder = fast;
                play();
            });
        }, "board-quick").start();
        side1.execute(() -> {
            List<M3u.Channel> order = new ArrayList<>();
            try {
                for (Sports.Feed f : Sports.feeds(g, channels(app))) order.addAll(f.versions.values());
            } catch (RuntimeException e) {
                Trouble.caught("board preview", e);
            }
            hub.main.post(() -> {
                if (previewGame != g || hub.isDestroyed()) return;
                if (pv != null && !previewOrder.isEmpty()) {
                    // already playing from the quick look: the rest goes after the one playing
                    M3u.Channel now = previewOrder.get(Math.min(previewAt, previewOrder.size() - 1));
                    List<M3u.Channel> next = new ArrayList<>(previewOrder.subList(0, Math.min(previewAt + 1, previewOrder.size())));
                    for (M3u.Channel c : order) if (!c.url.equals(now.url) && !has(next, c)) next.add(c);
                    previewOrder = next;
                    fillSide();
                    return;
                }
                if (order.isEmpty() && !previewOrder.isEmpty()) return;
                previewOrder = order;
                previewAt = 0;
                if (order.isEmpty()) {
                    android.widget.Toast.makeText(hub, hub.getString(R.string.home_no_channel_for_game, g.networks.isEmpty() ? "—" : TextUtils.join(", ", g.networks)), android.widget.Toast.LENGTH_LONG).show();
                    stopPreview();
                    showSoon(g);
                    return;
                }
                play();
            });
        });
    }

    private static boolean has(List<M3u.Channel> l, M3u.Channel c) {
        for (M3u.Channel x : l) if (x.url.equals(c.url)) return true;
        return false;
    }

    /** The quick look's channels as the game's page lists them (this game's own, then the owner's), locked ones last. */
    private static List<M3u.Channel> quickOrder(Sports.Game g, List<M3u.Channel> all) {
        List<M3u.Channel> open = new ArrayList<>(), rest = new ArrayList<>();
        for (Sports.Feed f : Sports.feeds(g, Sports.quick(g, all))) for (M3u.Channel c : f.versions.values()) {
            String n = c.name.toLowerCase(java.util.Locale.ROOT);
            (n.contains("\uD83D\uDD12") || n.contains("premium") ? rest : open).add(c);
        }
        open.addAll(rest);
        return open;
    }

    private void play() {
        if (previewAt >= previewOrder.size() || previewAt >= 6) return;
        final M3u.Channel ch = previewOrder.get(previewAt);
        try {
            PlayVideo.Item it = PlayHub.channelItems(hub.getApplicationContext(), java.util.Collections.singletonList(ch)).get(0);
            final androidx.media3.exoplayer.ExoPlayer p = new androidx.media3.exoplayer.ExoPlayer.Builder(hub, PlayVideo.renderers(hub))
                    .setLoadControl(PlayVideo.loadControl(hub)).build();
            pv = p;
            PlayVideo.preview = p;
            p.setVideoTextureView(tex);
            p.setVolume(1f);
            p.addListener(new androidx.media3.common.Player.Listener() {
                @Override
                public void onPlayerError(androidx.media3.common.PlaybackException e) {
                    if (pv != p) return;
                    // this channel shows nothing: the next one
                    releasePlayer();
                    previewAt++;
                    play();
                    if (previewGame != null) fillSide();
                }
            });
            p.setMediaSource(PlayVideo.source(hub.getApplicationContext(), it));
            p.prepare();
            p.setPlayWhenReady(true);
            // nothing shown in 8 seconds: the next channel
            hub.main.postDelayed(() -> {
                if (pv != p || hub.isDestroyed()) return;
                if (p.getPlaybackState() == androidx.media3.common.Player.STATE_READY) return;
                releasePlayer();
                previewAt++;
                play();
                if (previewGame != null) fillSide();
            }, 8000);
            if (previewGame != null) {
                want = previewGame;
                fillSide();
            }
        } catch (RuntimeException | LinkageError e) {
            Trouble.caught("board preview play", e);
        }
    }

    private void releasePlayer() {
        androidx.media3.exoplayer.ExoPlayer p = pv;
        pv = null;
        if (PlayVideo.preview == p) PlayVideo.preview = null;
        if (p != null) try {
            p.release();
        } catch (RuntimeException ignored) {
        }
    }

    /** Focus on the first game in the list; false when there's none yet. */
    boolean focusFirstGame() {
        View f = list.findViewWithTag(GAME);
        if (f != null) return f.requestFocus();
        wantFirst = android.os.SystemClock.uptimeMillis() + 6_000;
        return false;
    }

    /** Back on the board: a game previewing stops (true), else nothing here. */
    boolean backStops() {
        if (previewGame == null) return false;
        Sports.Game g = previewGame;
        stopPreview();
        want = g;
        fillSide();
        return true;
    }

    private void stopPreview() {
        releasePlayer();
        previewGame = null;
        markPlaying();
    }

    /** Watching on: the channel playing, and the next one it's also on. */
    private View watching(Sports.Game g) {
        LinearLayout row = new LinearLayout(hub);
        // the goals, newest first, when it has some
        List<String> goals = new ArrayList<>();
        for (String s : g.homeGoals) goals.add(s);
        for (String s : g.awayGoals) goals.add(s);
        if (!goals.isEmpty()) {
            LinearLayout box = new LinearLayout(hub);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(Ui.dp(14), Ui.dp(10), Ui.dp(14), Ui.dp(10));
            box.setBackground(ring(0x1FFFFFFF, 0x33FFFFFF));
            TextView h = Ui.text(hub, 10.5f, Ui.bold, PlayHub.SOFT);
            h.setText(hub.getString(R.string.board_scoring));
            box.addView(h);
            for (int i = goals.size() - 1; i >= 0 && i >= goals.size() - 3; i--) {
                TextView t = Ui.text(hub, 11.5f, Ui.medium, PlayHub.INK);
                t.setSingleLine(true);
                t.setEllipsize(TextUtils.TruncateAt.END);
                t.setText(goals.get(i));
                box.addView(t);
            }
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(0, -2, 1f);
            bl.rightMargin = Ui.dp(10);
            row.addView(box, bl);
        }
        LinearLayout w = new LinearLayout(hub);
        w.setOrientation(LinearLayout.VERTICAL);
        w.setPadding(Ui.dp(14), Ui.dp(10), Ui.dp(14), Ui.dp(10));
        w.setBackground(ring(0x1FFFFFFF, 0x33FFFFFF));
        TextView h = Ui.text(hub, 10.5f, Ui.bold, PlayHub.SOFT);
        h.setText(hub.getString(R.string.board_watching_on));
        w.addView(h);
        TextView n = Ui.text(hub, 13, Ui.bold, PlayHub.INK);
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.END);
        n.setText(previewOrder.isEmpty() ? hub.getString(R.string.home_finding_channel) : Countries.shown(hub, previewOrder.get(Math.min(previewAt, previewOrder.size() - 1)).name));
        w.addView(n);
        if (previewAt + 1 < previewOrder.size()) {
            TextView a = Ui.text(hub, 11, Ui.medium, PlayHub.SOFT);
            a.setSingleLine(true);
            a.setEllipsize(TextUtils.TruncateAt.END);
            a.setText(hub.getString(R.string.board_also_on, Countries.shown(hub, previewOrder.get(previewAt + 1).name)));
            w.addView(a);
        }
        row.addView(w, new LinearLayout.LayoutParams(0, -2, 1f));
        return row;
    }

    /** The table: all of it under Tables; else the places round the two sides, with … between. */
    private void table(LinearLayout into, Sports.Game g, MatchInfo info, boolean whole, Map<String, String> colors) {
        TextView h = Ui.text(hub, 15, Ui.heavy, PlayHub.INK);
        h.setText(hub.getString(R.string.board_table, g.league));
        h.setTextSize(13);
        into.addView(h, PlayHub.lp(-1, -2, 4, 0, 0, 6));
        // basketball, hockey, baseball, American football: W L PCT GB, each side's division under its name (the owner,
        // 2026-12-21: the NBA table had football's columns and only one team's division)
        List<MatchInfo.Row> mine = info.tableFor(g);
        boolean us = false;
        java.util.LinkedHashSet<String> groupNames = new java.util.LinkedHashSet<>();
        for (MatchInfo.Row r : mine) {
            if (!r.pct.isEmpty()) us = true;
            groupNames.add(r.group);
        }
        LinearLayout hr = us ? tableRow("", "", hub.getString(R.string.board_team), "", "", "W", "L", "PCT", "GB", 0, 0, false)
                : tableRow("", "", hub.getString(R.string.board_team), "P", "W", "D", "L", "GD", "PTS", 0, 0, false);
        into.addView(hr);
        if (!whole && (us || groupNames.size() > 1)) {
            for (String gn : groupNames) {
                List<MatchInfo.Row> part = new ArrayList<>();
                for (MatchInfo.Row r : mine) if (r.group.equals(gn)) part.add(r);
                if (!gn.isEmpty()) {
                    TextView gh = Ui.text(hub, 10.5f, Ui.heavy, PlayHub.SOFT);
                    gh.setText(gn.toUpperCase(java.util.Locale.ROOT));
                    into.addView(gh, PlayHub.lp(-1, -2, 8, 6, 0, 2));
                }
                // only the places round this game's team in each, as football's (the owner, 2026-12-21: two whole
                // divisions didn't fit, and the second team was below the bottom)
                tableRows(into, g, part, false, colors, us, false);
            }
            return;
        }
        tableRows(into, g, mine, whole, colors, us, !whole);
    }

    private void tableRows(LinearLayout into, Sports.Game g, List<MatchInfo.Row> rows, boolean whole, Map<String, String> colors, boolean us, boolean top) {
        java.util.TreeSet<Integer> keep = new java.util.TreeSet<>();
        int lo = -1, hi = -1;
        for (int i = 0; i < rows.size(); i++) {
            MatchInfo.Row r = rows.get(i);
            if (r.teamId.equals(g.homeId) || r.teamId.equals(g.awayId)) {
                if (lo < 0) lo = i;
                hi = i;
            }
        }
        if (whole) {
            for (int i = 0; i < rows.size(); i++) keep.add(i);
        } else if (lo < 0) {
            // neither side found in it: its top, as much as fits
            for (int i = 0; i < rows.size() && i < 8; i++) keep.add(i);
        } else if (hi - lo <= 6) {
            // the two close: every place between them, and one above and below, eight at most (it fits)
            for (int k = Math.max(0, lo - 1); k <= Math.min(rows.size() - 1, hi + 1) && keep.size() < 9; k++) keep.add(k);
        } else {
            for (int i : new int[]{lo, hi}) for (int k = i - 1; k <= i + 1; k++) if (k >= 0 && k < rows.size()) keep.add(k);
        }
        // the top of the table too, first and second (there's room under it: the owner, 2026-12-05)
        if (top) for (int k = 0; k < 2 && k < rows.size(); k++) keep.add(k);
        int last = -1;
        for (int i : keep) {
            if (last >= 0 && i > last + 1) {
                TextView dots = Ui.text(hub, 12, Ui.bold, PlayHub.FAINT);
                dots.setText("…");
                into.addView(dots, PlayHub.lp(-1, -2, 14, 0, 0, 0));
            }
            last = i;
            MatchInfo.Row r = rows.get(i);
            boolean home = r.teamId.equals(g.homeId), away = r.teamId.equals(g.awayId);
            // each team in its own colour (as the league lists them), the two of this game too
            String hex = colors.get(r.teamId);
            int col = home ? GamePage.team(g.homeColor, 0xFF4A2440) : away ? GamePage.team(g.awayColor, 0xFF2A3350) : hex != null ? GamePage.team(hex, 0) : 0;
            LinearLayout row = us ? tableRow(r.rank, r.logo, r.team, "", "", r.won, r.lost, r.pct, r.gb, col, r.zoneColor, home || away)
                    : tableRow(r.rank, r.logo, r.team, r.played, r.won, r.drawn, r.lost, r.diff, r.points, col, r.zoneColor, home || away);
            into.addView(row, PlayHub.lp(-1, -2, 0, 2, 0, 2));
        }
    }

    private LinearLayout tableRow(String rank, String logo, String team, String p, String w, String d, String l, String gd, String pts, int color, int zone, boolean ours) {
        LinearLayout row = new LinearLayout(hub);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(10), Ui.dp(3), Ui.dp(12), Ui.dp(3));
        boolean head = logo.isEmpty() && rank.isEmpty();
        if (!head) {
            GradientDrawable bg = band(color, zone);
            bg.setCornerRadius(Ui.dpf(12));
            // the game's two teams ringed in the colour chosen for the outline, as the rest (the owner, 2026-12-21)
            if (ours) bg.setStroke(Ui.dp(4), PlayHub.ringColor(hub));
            row.setBackground(bg);
        }
        float s = head ? 9.5f : 11.5f;
        int ink = head ? PlayHub.FAINT : PlayHub.INK;
        row.addView(cell(rank, s, ink, Gravity.START), new LinearLayout.LayoutParams(Ui.dp(28), -2));
        ImageView crest = new ImageView(hub);
        crest.setScaleType(ImageView.ScaleType.FIT_CENTER);
        // larger and from ESPN's full-size crest (the owner, 2026-12-21: pixelated next to another app's)
        row.addView(crest, PlayHub.lp(Ui.dp(head ? 0 : 22), Ui.dp(head ? 0 : 22), 0, 0, head ? 0 : 8, 0));
        if (!logo.isEmpty()) hub.art.into(crest, logo, Ui.dp(88));
        TextView n = cell(team, s, ink, Gravity.START);
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.END);
        if (!head) n.setTypeface(Ui.bold);
        row.addView(n, new LinearLayout.LayoutParams(0, -2, 1f));
        for (String v : new String[]{p, w, d, l}) row.addView(cell(v, s, ink, Gravity.END), new LinearLayout.LayoutParams(Ui.dp(30), -2));
        row.addView(cell(gd, s, ink, Gravity.END), new LinearLayout.LayoutParams(Ui.dp(40), -2));
        TextView pt = cell(pts, s, ink, Gravity.END);
        if (!head) pt.setTypeface(Ui.heavy);
        row.addView(pt, new LinearLayout.LayoutParams(Ui.dp(40), -2));
        return row;
    }

    private TextView cell(String text, float size, int color, int gravity) {
        TextView t = Ui.text(hub, size, Ui.semibold, color);
        t.setText(text == null ? "" : text);
        t.setGravity(gravity);
        return t;
    }

    /** League Networks: where a competition is usually shown, and what ESPN says carries this game. */
    private void networks(Sports.Game g) {
        TextView h = Ui.text(hub, 15, Ui.heavy, PlayHub.INK);
        h.setText(g.league);
        side.addView(h, PlayHub.lp(-1, -2, 4, 0, 0, 8));
        List<String> names = new ArrayList<>(g.networks);
        String[] usual = Usual.BY_LEAGUE.get(g.league);
        if (usual != null) for (String u : usual) if (!names.contains(u)) names.add(u);
        if (names.isEmpty()) {
            side.addView(quiet(hub.getString(R.string.board_no_networks)));
            return;
        }
        // each one the remote can go to (Right from the games): OK plays that network's channel from your list,
        // CH+ / CH- through the rest of them (the owner, 2026-12-05)
        final android.content.Context app = hub.getApplicationContext();
        for (final String n : names) {
            final LinearLayout t = new LinearLayout(hub);
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setPadding(Ui.dp(14), Ui.dp(10), Ui.dp(14), Ui.dp(10));
            t.setBackground(PlayHub.pill(0xFF1C2140, 12));
            TextView name = Ui.text(hub, 14, Ui.semibold, PlayHub.INK);
            name.setText("📡  " + n);
            t.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
            final TextView count = Ui.text(hub, 11.5f, Ui.medium, PlayHub.SOFT);
            t.addView(count);
            t.setFocusable(true);
            t.setClickable(true);
            final GradientDrawable edge = new GradientDrawable();
            edge.setCornerRadius(Ui.dpf(12));
            edge.setStroke(Ui.dp(3), PlayHub.ringColor(hub));
            t.setOnFocusChangeListener((v, has) -> t.setForeground(has ? edge : null));
            final List<M3u.Channel> found = new ArrayList<>();
            final boolean[] done = {false};
            side1.execute(() -> {
                List<M3u.Channel> l;
                try {
                    l = Sports.onNetwork(n, channels(app));
                } catch (RuntimeException e) {
                    l = new ArrayList<>();
                }
                final List<M3u.Channel> got = l;
                hub.main.post(() -> {
                    found.addAll(got);
                    done[0] = true;
                    count.setText(got.isEmpty() ? hub.getString(R.string.board_net_none) : hub.getResources().getQuantityString(R.plurals.board_net_count, got.size(), got.size()) + "  ›");
                });
            });
            t.setOnClickListener(v -> {
                if (!done[0]) return;
                if (found.isEmpty()) {
                    android.widget.Toast.makeText(hub, hub.getString(R.string.board_net_none_long, n), android.widget.Toast.LENGTH_LONG).show();
                    return;
                }
                stopPreview();
                PlayHub.playOptions(hub.act, PlayHub.channelItems(app, found), 0);
            });
            side.addView(t, PlayHub.lp(-1, -2, 0, 0, 0, 6));
        }
    }
}
