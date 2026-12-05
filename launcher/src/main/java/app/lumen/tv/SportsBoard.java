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
    private static final Map<String, MatchInfo> infos = new HashMap<>();

    SportsBoard(PlayHub hub) {
        this.hub = hub;
        root = new LinearLayout(hub);
        // in from the screen's sides a little more (the owner, 2026-12-05: it ran too wide)
        root.setPadding(Ui.dp(30), Ui.dp(4), Ui.dp(30), 0);
        LinearLayout left = new LinearLayout(hub);
        left.setOrientation(LinearLayout.VERTICAL);
        modes = row(left, 0);
        days = row(left, 4);
        sportsRow = row(left, 4);
        ScrollView sv = hub.scroller();
        list = new LinearLayout(hub);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(Ui.dp(4), Ui.dp(6), Ui.dp(10), Ui.dp(40));
        list.setClipChildren(false);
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
        r.setPadding(Ui.dp(2), Ui.dp(3), Ui.dp(30), Ui.dp(3));
        hs.addView(r);
        into.addView(hs, PlayHub.lp(-1, -2, 0, top, 0, 0));
        return r;
    }

    private static final int BLUE = 0xFF5CC8FF;

    /** A pill: outlined at rest, white when it's the one picked, lit in focus; a red number after it when given. */
    private View chip(String text, boolean on, Runnable pick) {
        return chip(text, on, pick, 0, false);
    }

    private View chip(String text, final boolean on, Runnable pick, int count, final boolean plain) {
        final LinearLayout b = new LinearLayout(hub);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setPadding(Ui.dp(plain ? 10 : 12), Ui.dp(5), Ui.dp(12), Ui.dp(5));
        final TextView t = Ui.text(hub, 11.5f, Ui.semibold, PlayHub.INK);
        t.setText(text);
        b.addView(t);
        if (count > 0) {
            TextView n = Ui.text(hub, 10, Ui.bold, 0xFFFFFFFF);
            n.setText(String.valueOf(count));
            n.setGravity(Gravity.CENTER);
            n.setMinWidth(Ui.dp(20));
            n.setPadding(Ui.dp(5), Ui.dp(1), Ui.dp(5), Ui.dp(1));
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
            if (on) bg = plain ? ring(0x00000000, edge) : ring(0xF2FFFFFF, 0);
            else bg = plain ? ring(has ? 0x26FFFFFF : 0x00000000, 0) : ring(has ? 0x33FFFFFF : 0x14FFFFFF, 0x55FFFFFF);
            if (has) bg.setStroke(Ui.dp(3), edge);
            b.setBackground(bg);
            t.setTextColor(on && !plain ? 0xFF10132A : on || has ? 0xFFFFFFFF : plain ? 0xCCFFFFFF : PlayHub.INK);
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
        String[] names = {"☆  " + hub.getString(R.string.board_my_sports), "▦  " + hub.getString(R.string.board_all_events),
                "🏆  " + hub.getString(R.string.board_tables), "📡  " + hub.getString(R.string.board_networks)};
        for (int i = 0; i < names.length; i++) {
            final int m = i;
            modes.addView(chip(names[i], mode == m, () -> {
                mode = m;
                buildModes();
                render();
            }, i == 1 ? live() : 0, false));
        }
        // back to the classic page, to compare: the sign alone
        modes.addView(chip("⇄", false, () -> {
            Prefs.of(hub).edit().putString(LOOK, "classic").apply();
            switched(hub);
        }));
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
        sportsRow.addView(chip("▦  " + hub.getString(R.string.ps_all), sport == null, () -> {
            sport = null;
            buildSports();
            buildModes();
            render();
        }));
        for (final String s : sportOrder()) {
            View c = chip(SportsPage.icon(s) + "  " + SportsPage.nameOf(hub, s), s.equals(sport), () -> {
                sport = s;
                buildSports();
                buildModes();
                render();
            });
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
        for (Sports.Game g : games) if (!off.contains(g.league) && !away.contains(g.sport)) out.add(g);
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
        list.removeAllViews();
        list.addView(quiet(hub.getString(R.string.play_loading)));
        hub.net.execute(() -> {
            if (again) Sports.forget(d);
            final List<Sports.Game> got = Sports.day(d);
            hub.main.post(() -> {
                if (hub.isDestroyed() || mine != gen) return;
                games = got;
                if (sport != null && !Sports.sportsIn(games).contains(sport)) sport = null;
                buildSports();
                buildModes();
                render();
            });
        });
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
        list.removeAllViews();
        List<Sports.Game> l = picked();
        if (mode == 0 && l.isEmpty()) {
            list.addView(quiet(hub.getString(R.string.board_no_teams)));
            return;
        }
        if (l.isEmpty()) {
            list.addView(quiet(Sports.trouble != null ? hub.getString(R.string.sports_trouble, Sports.trouble) : hub.getString(R.string.home_no_games)));
            return;
        }
        if (mode == 2 || mode == 3) {
            // a competition each: its table, or the networks it's usually on, at the right
            List<String> leagues = new ArrayList<>();
            Map<String, Sports.Game> first = new HashMap<>();
            for (Sports.Game g : l) if (!leagues.contains(g.league)) {
                leagues.add(g.league);
                first.put(g.league, g);
            }
            for (final String lg : leagues) {
                final Sports.Game g = first.get(lg);
                View r = hub.listRow(lg, SportsPage.icon(g.sport) + "  " + SportsPage.nameOf(hub, g.sport), "", () -> { });
                r.setOnFocusChangeListener(PlayHub.chainFocus(r.getOnFocusChangeListener(), (v, has) -> {
                    if (has) showSoon(g);
                }));
                list.addView(r, PlayHub.lp(-1, -2, 0, 0, 0, 6));
            }
            return;
        }
        // how many competitions show, and where they're switched on and off
        java.util.Set<String> lg = new java.util.HashSet<>();
        for (Sports.Game g : l) lg.add(g.league);
        list.addView(leaguesBar(lg.size()), PlayHub.lp(-1, -2, 0, 0, 0, 10));
        // live first, then to come, then over
        // the first sport's games first (Soccer's, when it's first), then the next sport's; the competitions in the
        // owner's order inside (the owner, 2026-12-05)
        final List<String> rank = sportOrder();
        final List<String> leagues = Sports.leagueOrder(hub), lumen = Sports.leaguesInOrder(hub);
        final List<Sports.Game> was = new ArrayList<>(l);
        java.util.Collections.sort(l, (a, b) -> {
            int sa = rank.indexOf(a.sport), sb = rank.indexOf(b.sport);
            if (sa != sb) return (sa < 0 ? 999 : sa) - (sb < 0 ? 999 : sb);
            int la = leagues.indexOf(a.league), lb = leagues.indexOf(b.league);
            if (la != lb) return (la < 0 ? 9999 : la) - (lb < 0 ? 9999 : lb);
            la = lumen.indexOf(a.league);
            lb = lumen.indexOf(b.league);
            if (la != lb) return (la < 0 ? 9999 : la) - (lb < 0 ? 9999 : lb);
            return was.indexOf(a) - was.indexOf(b);
        });
        List<Sports.Game> live = new ArrayList<>(), later = new ArrayList<>(), over = new ArrayList<>();
        for (Sports.Game g : l) (g.live() ? live : g.state.equals("pre") ? later : over).add(g);
        if (!live.isEmpty()) head(hub.getString(R.string.board_live_now), live.size());
        for (Sports.Game g : live) list.addView(card(g), PlayHub.lp(-1, -2, 0, 0, 0, 8));
        if (!later.isEmpty()) head(hub.getString(R.string.board_later), later.size());
        for (Sports.Game g : later) list.addView(card(g), PlayHub.lp(-1, -2, 0, 0, 0, 8));
        if (!over.isEmpty()) head(hub.getString(R.string.board_over), over.size());
        for (Sports.Game g : over) list.addView(card(g), PlayHub.lp(-1, -2, 0, 0, 0, 8));
        Sports.Game top = !live.isEmpty() ? live.get(0) : !later.isEmpty() ? later.get(0) : over.get(0);
        if (shown == null || !l.contains(shown)) showSoon(top);
    }

    private void head(String title, int n) {
        LinearLayout r = new LinearLayout(hub);
        r.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = Ui.text(hub, 11.5f, Ui.bold, PlayHub.INK);
        t.setLetterSpacing(0.08f);
        boolean live = title.equals(hub.getString(R.string.board_live_now));
        t.setText((live ? "●  " : "") + title.toUpperCase(Locale.getDefault()));
        if (live) {
            android.text.SpannableString sp = new android.text.SpannableString(t.getText());
            sp.setSpan(new android.text.style.ForegroundColorSpan(0xFFFF4D63), 0, 1, 0);
            t.setText(sp);
        }
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView c = Ui.text(hub, 11, Ui.medium, PlayHub.SOFT);
        c.setText(hub.getResources().getQuantityString(R.plurals.board_games, n, n));
        r.addView(c);
        list.addView(r, PlayHub.lp(-1, -2, 6, 6, 4, 6));
    }

    /** "Showing 58 leagues   Edit League List ›": OK picks which competitions show. */
    private View leaguesBar(int n) {
        final LinearLayout b = new LinearLayout(hub);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setPadding(Ui.dp(14), Ui.dp(9), Ui.dp(14), Ui.dp(9));
        TextView a = Ui.text(hub, 12, Ui.medium, PlayHub.SOFT);
        a.setText(hub.getResources().getQuantityString(R.plurals.board_showing, n, n));
        b.addView(a, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView e = Ui.text(hub, 12.5f, Ui.bold, BLUE);
        e.setText(hub.getString(R.string.board_edit_leagues) + "  ›");
        b.addView(e);
        b.setBackground(ring(0x14FFFFFF, 0x33FFFFFF));
        b.setFocusable(true);
        b.setClickable(true);
        b.setOnFocusChangeListener((v, has) -> b.setBackground(ring(has ? 0x40FFFFFF : 0x14FFFFFF, has ? 0xFFFFFFFF : 0x33FFFFFF)));
        b.setOnClickListener(v -> editLeagues());
        return b;
    }

    /** Every competition of the day, ticked when shown: OK switches one off or on. */
    private void editLeagues() {
        final List<String> all = new ArrayList<>();
        for (Sports.Game g : games) if (!all.contains(g.league)) all.add(g.league);
        java.util.Collections.sort(all);
        final java.util.Set<String> off = new java.util.HashSet<>(Prefs.of(hub).getStringSet(SportsPage.OFF_LEAGUES, new java.util.HashSet<>()));
        boolean[] on = new boolean[all.size()];
        for (int i = 0; i < on.length; i++) on[i] = !off.contains(all.get(i));
        new android.app.AlertDialog.Builder(hub, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(R.string.board_edit_leagues)
                .setMultiChoiceItems(all.toArray(new String[0]), on, (d, w, yes) -> {
                    if (yes) off.remove(all.get(w));
                    else off.add(all.get(w));
                })
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    Prefs.of(hub).edit().putStringSet(SportsPage.OFF_LEAGUES, off).apply();
                    buildModes();
                    render();
                })
                .setNegativeButton(R.string.play_cancel, null)
                .show();
    }

    // ---- a game's card: the competition's badge, the two sides in their colours, the score, the clock -----

    private View card(final Sports.Game g) {
        final FrameLayout outer = new FrameLayout(hub);
        final GradientDrawable frame = new GradientDrawable();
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
        teams.addView(side(g.away, g.awayShort, g.awayLogo, g.awayColor, g.awayRecord, "", scores ? g.awayScore : "", 0xFF2A3350, 40, 13));
        teams.addView(side(g.home, g.homeShort, g.homeLogo, g.homeColor, g.homeRecord, "", scores ? g.homeScore : "", 0xFF4A2440, 40, 13));
        c.addView(teams, new LinearLayout.LayoutParams(0, -2, 1f));
        c.addView(clock(g, 10, true), new LinearLayout.LayoutParams(Ui.dp(96), -1));
        outer.addView(c, PlayHub.match());
        outer.setFocusable(true);
        outer.setClickable(true);
        outer.setOnClickListener(v -> hub.push(new GamePage(hub, g).view()));
        // held: straight to its best channel, full screen
        outer.setOnLongClickListener(v -> {
            hub.push(new GamePage(hub, g, true).view());
            return true;
        });
        // in focus: an orange line round it, drawn over the teams' colours so it's seen (the owner, 2026-12-05), and
        // no growing
        final GradientDrawable edge = new GradientDrawable();
        edge.setCornerRadius(Ui.dpf(18));
        edge.setStroke(Ui.dp(3), PlayHub.ringColor(hub));
        outer.setOnFocusChangeListener((v, has) -> {
            outer.setForeground(has ? edge : null);
            if (has) showSoon(g);
        });
        return outer;
    }

    /** One side: a band in its colour fading across, the crest, the name and under it the record (and where it plays), the score. */
    private View side(String name, String shortName, String logo, String color, String record, String where, String score, int fallback, int hDp, float size) {
        LinearLayout r = new LinearLayout(hub);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Ui.dp(12), 0, Ui.dp(16), 0);
        int col = GamePage.team(color, fallback);
        r.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{Ui.mix(col, 0xFF000000, 0.05f), Ui.mix(col, 0xFF1B2150, 0.6f)}));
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
        words.addView(n);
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
        hub.main.postDelayed(fill, 220);
    }

    private void fillSide() {
        final Sports.Game g = want;
        if (g == null || !root.isAttachedToWindow() && shown != null) return;
        shown = g;
        side.removeAllViews();
        if (mode == 3) {
            networks(g);
            return;
        }
        // the game large
        FrameLayout big = new FrameLayout(hub);
        GradientDrawable bf = new GradientDrawable();
        bf.setColor(0xFF1B2150);
        bf.setCornerRadius(Ui.dpf(22));
        bf.setStroke(Ui.dp(1), 0x40FFFFFF);
        big.setBackground(bf);
        big.setClipToOutline(true);
        LinearLayout c = new LinearLayout(hub);
        LinearLayout teams = new LinearLayout(hub);
        teams.setOrientation(LinearLayout.VERTICAL);
        boolean scores = !g.state.equals("pre") && !g.homeScore.isEmpty();
        boolean two = !g.homeId.isEmpty() || !g.awayId.isEmpty();
        // soccer reads home first (its first side is the home one), the rest away first
        boolean soccer = "Soccer".equals(g.sport);
        String first = two ? hub.getString(soccer ? R.string.board_home : R.string.board_away) : "", second = two ? hub.getString(soccer ? R.string.board_away : R.string.board_home) : "";
        teams.addView(side(g.away, g.awayShort, g.awayLogo, g.awayColor, g.awayRecord, first, scores ? g.awayScore : "", 0xFF2A3350, 56, 17));
        teams.addView(side(g.home, g.homeShort, g.homeLogo, g.homeColor, g.homeRecord, second, scores ? g.homeScore : "", 0xFF4A2440, 56, 17));
        c.addView(teams, new LinearLayout.LayoutParams(0, -2, 1f));
        c.addView(clock(g, 11, false), new LinearLayout.LayoutParams(Ui.dp(120), -1));
        big.addView(c, PlayHub.match());
        side.addView(big, new LinearLayout.LayoutParams(-1, -2));
        final TextView on = Ui.text(hub, 12, Ui.medium, PlayHub.SOFT);
        on.setText(g.league + (g.networks.isEmpty() ? "" : "  ·  " + TextUtils.join(", ", g.networks)));
        side.addView(on, PlayHub.lp(-1, -2, 4, 8, 0, 10));
        final LinearLayout table = new LinearLayout(hub);
        table.setOrientation(LinearLayout.VERTICAL);
        side.addView(table, new LinearLayout.LayoutParams(-1, -2));
        final android.content.Context app = hub.getApplicationContext();
        hub.net.execute(() -> {
            // how many of your channels have it, at a glance
            int n = -1;
            try {
                if (allChannels == null) {
                    List<M3u.Channel> all = new ArrayList<>();
                    for (M3u.Playlist p : M3u.lists(app)) all.addAll(M3u.channels(app, p));
                    allChannels = all;
                }
                n = Sports.quick(g, allChannels).size();
            } catch (RuntimeException e) {
                Trouble.caught("board channels", e);
            }
            MatchInfo m;
            String key = g.league + "|" + day;
            synchronized (infos) {
                m = infos.get(key);
            }
            if (m == null) {
                try {
                    m = MatchInfo.of(g);
                } catch (RuntimeException e) {
                    m = null;
                }
                if (m != null) synchronized (infos) {
                    infos.put(key, m);
                }
            }
            final int count = n;
            final MatchInfo info = m;
            final Map<String, String> colors = m != null && !m.table.isEmpty() ? Sports.colors(g.league) : new HashMap<>();
            hub.main.post(() -> {
                if (hub.isDestroyed() || shown != g) return;
                if (count >= 0) on.setText(hub.getString(R.string.board_on_channels, count) + "  ·  " + hub.getString(R.string.board_hold_ok));
                if (info != null && !info.table.isEmpty()) table(table, g, info, mode == 2, colors);
            });
        });
    }

    /** The table: all of it under Tables; else the places round the two sides, with … between. */
    private void table(LinearLayout into, Sports.Game g, MatchInfo info, boolean whole, Map<String, String> colors) {
        TextView h = Ui.text(hub, 15, Ui.heavy, PlayHub.INK);
        h.setText(hub.getString(R.string.board_table, g.league));
        h.setTextSize(13);
        into.addView(h, PlayHub.lp(-1, -2, 4, 0, 0, 6));
        LinearLayout hr = tableRow("", "", hub.getString(R.string.board_team), "P", "W", "D", "L", "GD", "PTS", 0, 0, false);
        into.addView(hr);
        List<MatchInfo.Row> rows = info.table;
        java.util.TreeSet<Integer> keep = new java.util.TreeSet<>();
        int lo = -1, hi = -1;
        for (int i = 0; i < rows.size(); i++) {
            MatchInfo.Row r = rows.get(i);
            if (r.teamId.equals(g.homeId) || r.teamId.equals(g.awayId)) {
                if (lo < 0) lo = i;
                hi = i;
            }
        }
        if (whole || lo < 0) {
            for (int i = 0; i < rows.size(); i++) keep.add(i);
        } else if (hi - lo <= 6) {
            // the two close: every place between them, and one above and below, eight at most (it fits)
            for (int k = Math.max(0, lo - 1); k <= Math.min(rows.size() - 1, hi + 1) && keep.size() < 9; k++) keep.add(k);
        } else {
            for (int i : new int[]{lo, hi}) for (int k = i - 1; k <= i + 1; k++) if (k >= 0 && k < rows.size()) keep.add(k);
        }
        // the top of the table too, first and second (there's room under it: the owner, 2026-12-05)
        if (!whole) for (int k = 0; k < 2 && k < rows.size(); k++) keep.add(k);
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
            LinearLayout row = tableRow(r.rank, r.logo, r.team, r.played, r.won, r.drawn, r.lost, r.diff, r.points, col, r.zoneColor, home || away);
            into.addView(row, PlayHub.lp(-1, -2, 0, 2, 0, 2));
        }
    }

    private LinearLayout tableRow(String rank, String logo, String team, String p, String w, String d, String l, String gd, String pts, int color, int zone, boolean ours) {
        LinearLayout row = new LinearLayout(hub);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(10), Ui.dp(3), Ui.dp(12), Ui.dp(3));
        boolean head = logo.isEmpty() && rank.isEmpty();
        if (!head) {
            int base = color != 0 ? Ui.mix(color, 0xFF000000, 0.1f) : zone != 0 ? Ui.mix(zone, 0xFF1A2040, 0.7f) : 0xFF1C2140;
            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{base, Ui.mix(base, 0xFF161A2E, 0.5f)});
            bg.setCornerRadius(Ui.dpf(12));
            if (ours) bg.setStroke(Ui.dp(2), 0xFFFFFFFF);
            row.setBackground(bg);
        }
        float s = head ? 9.5f : 11.5f;
        int ink = head ? PlayHub.FAINT : PlayHub.INK;
        row.addView(cell(rank, s, ink, Gravity.START), new LinearLayout.LayoutParams(Ui.dp(28), -2));
        ImageView crest = new ImageView(hub);
        crest.setScaleType(ImageView.ScaleType.FIT_CENTER);
        row.addView(crest, PlayHub.lp(Ui.dp(head ? 0 : 16), Ui.dp(16), 0, 0, head ? 0 : 8, 0));
        if (!logo.isEmpty()) hub.art.into(crest, logo, Ui.dp(40));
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
        for (String n : names) {
            TextView t = Ui.text(hub, 14, Ui.semibold, PlayHub.INK);
            t.setText("📡  " + n);
            t.setPadding(Ui.dp(14), Ui.dp(10), Ui.dp(14), Ui.dp(10));
            t.setBackground(PlayHub.pill(0xFF1C2140, 12));
            side.addView(t, PlayHub.lp(-1, -2, 0, 0, 0, 6));
        }
    }
}
