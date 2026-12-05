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
        root.setPadding(Ui.dp(8), Ui.dp(4), Ui.dp(8), 0);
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

    private TextView chip(String text, boolean on, Runnable pick) {
        final TextView b = hub.button(text, false, pick);
        b.setTextSize(12);
        b.setPadding(Ui.dp(14), Ui.dp(7), Ui.dp(14), Ui.dp(7));
        final int rest = on ? 0xE6FFFFFF : 0x1FFFFFFF;
        final int ink = on ? 0xFF15182A : PlayHub.INK;
        b.setBackground(ring(rest, on ? 0 : 0x40FFFFFF));
        b.setTextColor(ink);
        b.setOnFocusChangeListener((v, has) -> {
            b.setBackground(ring(has ? Ui.RING_TOP : rest, has ? 0 : on ? 0 : 0x40FFFFFF));
            b.setTextColor(has ? 0xFF111111 : ink);
        });
        ((LinearLayout.LayoutParams) b.getLayoutParams()).rightMargin = Ui.dp(8);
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
        String[] names = {"☆  " + hub.getString(R.string.board_my_sports), "▦  " + hub.getString(R.string.board_all_events) + (n > 0 ? "  " + n : ""),
                "🏆  " + hub.getString(R.string.board_tables), "📡  " + hub.getString(R.string.board_networks)};
        for (int i = 0; i < names.length; i++) {
            final int m = i;
            modes.addView(chip(names[i], mode == m, () -> {
                mode = m;
                buildModes();
                render();
            }));
        }
        // back to the classic page, to compare
        modes.addView(chip("⇄  " + hub.getString(R.string.board_classic), false, () -> {
            Prefs.of(hub).edit().putString(LOOK, "classic").apply();
            hub.show(PlayHub.SPORTS);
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
            }));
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
        for (final String s : Sports.sportsIn(games)) {
            sportsRow.addView(chip(SportsPage.icon(s) + "  " + SportsPage.nameOf(hub, s), s.equals(sport), () -> {
                sport = s;
                buildSports();
                buildModes();
                render();
            }));
        }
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
        List<Sports.Game> from = mode == 0 ? Teams.games(hub, games) : games;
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
        // live first, then to come, then over
        List<Sports.Game> live = new ArrayList<>(), later = new ArrayList<>(), over = new ArrayList<>();
        for (Sports.Game g : l) (g.live() ? live : g.state.equals("pre") ? later : over).add(g);
        if (!live.isEmpty()) head(hub.getString(R.string.board_live_now), live.size());
        for (Sports.Game g : live) list.addView(card(g), PlayHub.lp(-1, -2, 0, 0, 0, 10));
        if (!later.isEmpty()) head(hub.getString(R.string.board_later), later.size());
        for (Sports.Game g : later) list.addView(card(g), PlayHub.lp(-1, -2, 0, 0, 0, 10));
        if (!over.isEmpty()) head(hub.getString(R.string.board_over), over.size());
        for (Sports.Game g : over) list.addView(card(g), PlayHub.lp(-1, -2, 0, 0, 0, 10));
        Sports.Game top = !live.isEmpty() ? live.get(0) : !later.isEmpty() ? later.get(0) : over.get(0);
        if (shown == null || !l.contains(shown)) showSoon(top);
    }

    private void head(String title, int n) {
        TextView t = Ui.text(hub, 11, Ui.bold, PlayHub.SOFT);
        t.setLetterSpacing(0.14f);
        t.setText(title.toUpperCase(Locale.getDefault()) + "   " + n);
        list.addView(t, PlayHub.lp(-1, -2, 6, 6, 0, 6));
    }

    // ---- a game's card: the two sides in their colours, the score, the clock ---------------------------

    private View card(final Sports.Game g) {
        FrameLayout outer = new FrameLayout(hub);
        outer.setBackground(PlayHub.pill(0xFF161A2E, 16));
        outer.setClipToOutline(true);
        LinearLayout c = new LinearLayout(hub);
        LinearLayout teams = new LinearLayout(hub);
        teams.setOrientation(LinearLayout.VERTICAL);
        boolean scores = !g.state.equals("pre") && !g.homeScore.isEmpty();
        teams.addView(side(g.away, g.awayShort, g.awayLogo, g.awayColor, scores ? g.awayScore : "", 0xFF2A3350, 44, 15));
        teams.addView(side(g.home, g.homeShort, g.homeLogo, g.homeColor, scores ? g.homeScore : "", 0xFF4A2440, 44, 15));
        c.addView(teams, new LinearLayout.LayoutParams(0, -2, 1f));
        c.addView(clock(g, 11), new LinearLayout.LayoutParams(Ui.dp(96), -1));
        outer.addView(c, PlayHub.match());
        outer.setFocusable(true);
        outer.setClickable(true);
        outer.setOnClickListener(v -> hub.push(new GamePage(hub, g).view()));
        // held: straight to its best channel, full screen
        outer.setOnLongClickListener(v -> {
            hub.push(new GamePage(hub, g, true).view());
            return true;
        });
        outer.setOnKeyListener((v, code, e) -> {
            if (code == KeyEvent.KEYCODE_DPAD_CENTER && e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) e.startTracking();
            return false;
        });
        View w = SportsPage.ringed(outer, 16, 1.03f);
        outer.setOnFocusChangeListener(PlayHub.chainFocus(outer.getOnFocusChangeListener(), (v, has) -> {
            if (has) showSoon(g);
        }));
        return w;
    }

    /** One side: a band in its colour fading out, the crest, the name, the score. */
    private View side(String name, String shortName, String logo, String color, String score, int fallback, int hDp, float size) {
        LinearLayout r = new LinearLayout(hub);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Ui.dp(12), 0, Ui.dp(14), 0);
        int col = Ui.mix(GamePage.team(color, fallback), 0xFF000000, 0.1f);
        r.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{col, Ui.mix(col, 0xFF161A2E, 0.55f)}));
        ImageView crest = new ImageView(hub);
        crest.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int cs = Math.round(hDp * 0.62f);
        r.addView(crest, PlayHub.lp(Ui.dp(cs), Ui.dp(cs), 0, 0, 10, 0));
        if (logo != null && !logo.isEmpty()) hub.art.into(crest, logo, Ui.dp(cs * 2));
        TextView n = Ui.text(hub, size, Ui.bold, 0xFFFFFFFF);
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.END);
        n.setText(name.isEmpty() ? shortName : name);
        r.addView(n, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView s = Ui.text(hub, size + 9, Ui.heavy, 0xFFFFFFFF);
        s.setText(score);
        r.addView(s);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.dp(hDp));
        r.setLayoutParams(lp);
        return r;
    }

    /** LIVE and the clock with a bar of how far in; or when it starts; or that it's over. */
    private View clock(Sports.Game g, float size) {
        LinearLayout c = new LinearLayout(hub);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(Ui.dp(12), 0, Ui.dp(12), 0);
        TextView pill = Ui.text(hub, size - 1, Ui.bold, 0xFFFFFFFF);
        pill.setPadding(Ui.dp(8), Ui.dp(2), Ui.dp(8), Ui.dp(2));
        TextView t = Ui.text(hub, size + 3, Ui.bold, PlayHub.INK);
        if (g.live()) {
            pill.setText("● LIVE");
            pill.setBackground(PlayHub.pill(0xFFE5304A, 8));
            c.addView(pill, new LinearLayout.LayoutParams(-2, -2));
            t.setText(g.clock);
            c.addView(t, PlayHub.lp(-2, -2, 0, 4, 0, 4));
            int pct = minutePct(g);
            if (pct >= 0) {
                FrameLayout bar = new FrameLayout(hub);
                bar.setBackground(PlayHub.pill(0x40FFFFFF, 2));
                View fill = new View(hub);
                fill.setBackground(PlayHub.pill(0xFFFF5A6E, 2));
                bar.addView(fill, new FrameLayout.LayoutParams(-1, -1));
                fill.setScaleX(pct / 100f);
                fill.setPivotX(0);
                c.addView(bar, new LinearLayout.LayoutParams(-1, Ui.dp(4)));
            }
        } else {
            t.setText(status(g));
            c.addView(t);
        }
        return c;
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
        big.setBackground(PlayHub.pill(0xFF161A2E, 20));
        big.setClipToOutline(true);
        LinearLayout c = new LinearLayout(hub);
        LinearLayout teams = new LinearLayout(hub);
        teams.setOrientation(LinearLayout.VERTICAL);
        boolean scores = !g.state.equals("pre") && !g.homeScore.isEmpty();
        teams.addView(side(g.away, g.awayShort, g.awayLogo, g.awayColor, scores ? g.awayScore : "", 0xFF2A3350, 74, 21));
        teams.addView(side(g.home, g.homeShort, g.homeLogo, g.homeColor, scores ? g.homeScore : "", 0xFF4A2440, 74, 21));
        c.addView(teams, new LinearLayout.LayoutParams(0, -2, 1f));
        c.addView(clock(g, 13), new LinearLayout.LayoutParams(Ui.dp(120), -1));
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
            hub.main.post(() -> {
                if (hub.isDestroyed() || shown != g) return;
                if (count >= 0) on.setText(hub.getString(R.string.board_on_channels, count) + "  ·  " + hub.getString(R.string.board_hold_ok));
                if (info != null && !info.table.isEmpty()) table(table, g, info, mode == 2);
            });
        });
    }

    /** The table: all of it under Tables; else the places round the two sides, with … between. */
    private void table(LinearLayout into, Sports.Game g, MatchInfo info, boolean whole) {
        TextView h = Ui.text(hub, 15, Ui.heavy, PlayHub.INK);
        h.setText(hub.getString(R.string.board_table, g.league));
        into.addView(h, PlayHub.lp(-1, -2, 4, 0, 0, 6));
        LinearLayout hr = tableRow("", "", hub.getString(R.string.board_team), "P", "W", "D", "L", "GD", "PTS", 0, 0, false);
        into.addView(hr);
        List<MatchInfo.Row> rows = info.table;
        java.util.TreeSet<Integer> keep = new java.util.TreeSet<>();
        for (int i = 0; i < rows.size(); i++) {
            MatchInfo.Row r = rows.get(i);
            if (whole || r.teamId.equals(g.homeId) || r.teamId.equals(g.awayId)) {
                for (int k = whole ? i : i - 1; k <= (whole ? i : i + 1); k++) if (k >= 0 && k < rows.size()) keep.add(k);
            }
        }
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
            int col = home ? GamePage.team(g.homeColor, 0xFF4A2440) : away ? GamePage.team(g.awayColor, 0xFF2A3350) : 0;
            LinearLayout row = tableRow(r.rank, r.logo, r.team, r.played, r.won, r.drawn, r.lost, r.diff, r.points, col, r.zoneColor, home || away);
            into.addView(row, PlayHub.lp(-1, -2, 0, 3, 0, 3));
        }
    }

    private LinearLayout tableRow(String rank, String logo, String team, String p, String w, String d, String l, String gd, String pts, int color, int zone, boolean ours) {
        LinearLayout row = new LinearLayout(hub);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(10), Ui.dp(5), Ui.dp(12), Ui.dp(5));
        boolean head = logo.isEmpty() && rank.isEmpty();
        if (!head) {
            int base = color != 0 ? Ui.mix(color, 0xFF000000, 0.1f) : zone != 0 ? Ui.mix(zone, 0xFF1A2040, 0.7f) : 0xFF1C2140;
            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{base, Ui.mix(base, 0xFF161A2E, 0.5f)});
            bg.setCornerRadius(Ui.dpf(12));
            if (ours) bg.setStroke(Ui.dp(2), 0xFFFFFFFF);
            row.setBackground(bg);
        }
        float s = head ? 10 : 13;
        int ink = head ? PlayHub.FAINT : PlayHub.INK;
        row.addView(cell(rank, s, ink, Gravity.START), new LinearLayout.LayoutParams(Ui.dp(28), -2));
        ImageView crest = new ImageView(hub);
        crest.setScaleType(ImageView.ScaleType.FIT_CENTER);
        row.addView(crest, PlayHub.lp(Ui.dp(head ? 0 : 20), Ui.dp(20), 0, 0, head ? 0 : 8, 0));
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
