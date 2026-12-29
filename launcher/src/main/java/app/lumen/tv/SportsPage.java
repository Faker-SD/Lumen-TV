package app.lumen.tv;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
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

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Play's Sports, the way Vesper lays it out: a sport at a time or all of them, today, tomorrow
 * or the day after, and the games as cards (the two teams' colours meeting on a slant, their
 * badges, the score, a red pill with the clock while it's on), going down the page: live now,
 * then what's still to come, then what's over. OK on a game finds the channel of yours that
 * carries it, in the background.
 */
final class SportsPage {
    private static final int COLS = 4;
    private final PlayHub hub;
    private final LinearLayout root;
    private final LinearLayout col, sportsRow, daysRow, body;
    private final TextView note;
    /** null: every sport. */
    private String sport;
    private int day;
    private boolean liveOnly;
    static final String TEAMS_ROW = "sports_teams_row";
    private List<Sports.Game> games = new ArrayList<>();
    private int gen;

    SportsPage(PlayHub hub) {
        this.hub = hub;
        // the sports down the left, as Vesper's sidebar; the day and the games on the right
        root = new LinearLayout(hub);
        ScrollView side = hub.scroller();
        // no strip of its own: the sports float over the page, as Vesper's
        sportsRow = new LinearLayout(hub);
        sportsRow.setOrientation(LinearLayout.VERTICAL);
        sportsRow.setPadding(Ui.dp(8), Ui.dp(8), Ui.dp(8), Ui.dp(40));
        side.addView(sportsRow, new FrameLayout.LayoutParams(-1, -2));
        root.addView(side, new LinearLayout.LayoutParams(Ui.dp(74), -1));
        ScrollView main = hub.scroller();
        root.addView(main, new LinearLayout.LayoutParams(0, -1, 1f));
        col = hub.column(main);
        // the days right at the top
        col.setPadding(col.getPaddingLeft(), Ui.dp(6), col.getPaddingRight(), col.getPaddingBottom());
        LinearLayout head = new LinearLayout(hub);
        head.setGravity(Gravity.CENTER_VERTICAL);
        // one slim row: the days, how many games, refresh (the tab above already says Sports)
        daysRow = chipRow(head);
        note = Ui.text(hub, 11, Ui.regular, PlayHub.FAINT);
        head.addView(note, PlayHub.lp(-2, -2, 12, 0, 0, 0));
        TextView again = hub.button("↻", false, () -> load(true));
        again.setTextSize(12);
        again.setPadding(Ui.dp(12), Ui.dp(5), Ui.dp(12), Ui.dp(5));
        head.addView(again, PlayHub.lp(-2, -2, 10, 0, 0, 0));
        // the new look (the board), to compare (the owner, 2026-12-05)
        // every look behind one key (the owner, 2026-12-08)
        TextView look = hub.button("Look", false, () -> SportsBoard.lookMenu(hub));
        look.setTextSize(12);
        look.setPadding(Ui.dp(12), Ui.dp(5), Ui.dp(12), Ui.dp(5));
        head.addView(look, PlayHub.lp(-2, -2, 8, 0, 0, 0));
        col.addView(head, PlayHub.lp(-1, -2, 0, 0, 0, 4));
        body = new LinearLayout(hub);
        stages = new Stages(body);
        body.setOrientation(LinearLayout.VERTICAL);
        col.addView(body, PlayHub.lp(-1, -2, 0, 8, 0, 0));
        buildDays();
        load(false);
        new Scores.Watch(root) {
            @Override
            int day() {
                return day;
            }

            @Override
            boolean whole() {
                return true;
            }

            @Override
            java.util.Set<String> only() {
                return Scores.leagues(dayGames());
            }

            @Override
            void look() {
                bringScores();
            }
        };
    }

    View view() {
        return root;
    }

    private LinearLayout chipRow(LinearLayout into) {
        HorizontalScrollView hs = new Smooth.Horizontal(hub);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipToPadding(false);
        LinearLayout row = new LinearLayout(hub);
        row.setPadding(0, Ui.dp(3), Ui.dp(40), Ui.dp(3));
        hs.addView(row);
        into.addView(hs, new LinearLayout.LayoutParams(0, -2, 1f));
        return row;
    }

    /** A filter chip: lit when chosen, ivory when focused. */
    private TextView chip(String text, boolean on, Runnable pick) {
        TextView b = hub.button(text, false, pick);
        b.setTextSize(11);
        b.setPadding(Ui.dp(12), Ui.dp(5), Ui.dp(12), Ui.dp(5));
        final int rest = on ? 0x4DFFFFFF : 0x1AFFFFFF;
        b.setBackground(PlayHub.pill(rest, 18));
        b.setOnFocusChangeListener((v, has) -> {
            b.setBackground(PlayHub.pill(has ? Ui.RING_TOP : rest, 18));
            b.setTextColor(has ? 0xFF111111 : PlayHub.INK);
        });
        ((LinearLayout.LayoutParams) b.getLayoutParams()).rightMargin = Ui.dp(8);
        return b;
    }

    private void buildDays() {
        daysRow.removeAllViews();
        String[] names = {hub.getString(R.string.sports_today), hub.getString(R.string.sports_tomorrow), null};
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_YEAR, 2);
        names[2] = new java.text.SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(c.getTime());
        for (int i = 0; i < names.length; i++) {
            final int d = i;
            daysRow.addView(chip(names[i], day == d, () -> {
                if (d != 0) liveOnly = false;
                day = d;
                buildDays();
                load(false);
            }));
        }
    }

    /** The left column: live now, everything, then each sport with its games' count. */
    private void buildSports() {
        sportsRow.removeAllViews();
        // the magnifier first: search games and channels, the column's only other thing (owner, 2026-11-27)
        sportsRow.addView(side("🔍", -1, false, PlayHub.INK, () -> hub.push(hub.findSports()), null, "find"));
        int live = 0;
        for (Sports.Game g : games) if (g.live()) live++;
        // All: every sport and every game again, after Live or a sport was chosen (owner, 2026-12-01)
        sportsRow.addView(side("All", -1, !liveOnly && sport == null, PlayHub.INK, () -> {
            liveOnly = false;
            sport = null;
            buildSports();
            render();
            toFirstGame();
        }, null, "all"));
        if (day == 0) sportsRow.addView(side("🔴", live, liveOnly && sport == null, 0xFFE5304A, () -> {
            // chosen again: back to every game
            liveOnly = !(liveOnly && sport == null);
            sport = null;
            buildSports();
            render();
            toFirstGame();
        }, null, "live"));
        List<Sports.Game> shown = dayGames();
        final java.util.Set<String> away = hiddenSports();
        for (final String s : ordered(Sports.sportsIn(shown))) {
            if (away.contains(s)) continue;
            int n = 0;
            for (Sports.Game g : shown) if (g.sport.equals(s)) n++;
            sportsRow.addView(side(icon(s), n, s.equals(sport), PlayHub.INK, () -> {
                // chosen again: back to every sport
                sport = s.equals(sport) ? null : s;
                liveOnly = false;
                buildSports();
                render();
                toFirstGame();
            }, () -> moveMenu(s), s));
        }
        // at the bottom: Sports' settings (sports shown, each one's competitions, the rest in Settings)
        sportsRow.addView(side("", -1, false, PlayHub.INK, () -> hub.push(sportsSettings()), null, "settings"));
    }

    // ---- Sports' settings: the sports shown, each sport's competitions -----------------------------

    private View sportsSettings() {
        android.widget.ScrollView sv = hub.scroller();
        LinearLayout col = hub.column(sv);
        TextView t = Ui.text(hub, 18, Ui.bold, PlayHub.INK);
        t.setText(hub.getString(R.string.home_tab_sports) + "  ·  " + hub.getString(R.string.sp_settings));
        col.addView(t, PlayHub.lp(-1, -2, 4, 0, 0, 4));
        TextView hint = Ui.text(hub, 11.5f, Ui.regular, PlayHub.FAINT);
        hint.setText(R.string.sp_settings_hint);
        col.addView(hint, PlayHub.lp(-1, -2, 4, 0, 0, 14));
        // every sport Lumen knows, and any with games today
        java.util.LinkedHashSet<String> all = new java.util.LinkedHashSet<>();
        all.addAll(ordered(Sports.sportsIn(games)));
        for (Sports.League l : Sports.LEAGUES) all.add(l.sport);
        for (final String s : all) {
            LinearLayout line = new LinearLayout(hub);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.addView(sportToggle(s), new LinearLayout.LayoutParams(0, -2, 1f));
            boolean has = false;
            for (Sports.League l : Sports.LEAGUES) if (l.sport.equals(s)) has = true;
            if (has) {
                TextView c = hub.button(hub.getString(R.string.comp_title) + "  ›", false, () -> hub.push(competitions(s)));
                c.setTextSize(11.5f);
                LinearLayout.LayoutParams cl = (LinearLayout.LayoutParams) c.getLayoutParams();
                cl.leftMargin = Ui.dp(10);
                cl.rightMargin = 0;
                line.addView(c);
            }
            col.addView(line, PlayHub.lp(-1, -2, 0, 0, Ui.dp(0), 8));
        }
        // Your teams on Sports: off unless wanted (owner, 2026-12-01)
        final TextView teams = hub.button("", false, null);
        final Runnable said = () -> teams.setText(hub.getString(R.string.sports_your_teams) + ":  " + hub.getString(Prefs.of(hub).getBoolean(TEAMS_ROW, false) ? R.string.on : R.string.off));
        teams.setOnClickListener(v -> {
            Prefs.of(hub).edit().putBoolean(TEAMS_ROW, !Prefs.of(hub).getBoolean(TEAMS_ROW, false)).apply();
            said.run();
            render();
        });
        said.run();
        col.addView(teams, PlayHub.lp(-2, -2, 0, 16, 0, 0));
        TextView more = hub.button(hub.getString(R.string.sp_more_settings), false, () -> hub.settings("sports"));
        col.addView(more, PlayHub.lp(-2, -2, 0, 16, 0, 0));
        return sv;
    }

    /** A sport, shown in the column or not. */
    private View sportToggle(final String s) {
        final LinearLayout r = new LinearLayout(hub);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Ui.dp(12), Ui.dp(8), Ui.dp(12), Ui.dp(8));
        r.setFocusable(true);
        r.setClickable(true);
        SportIcon ic = new SportIcon(hub, s, 0xFFFFFFFF);
        r.addView(ic, new LinearLayout.LayoutParams(Ui.dp(22), Ui.dp(22)));
        TextView n = Ui.text(hub, 13, Ui.semibold, PlayHub.INK);
        n.setText(sportName(s));
        r.addView(n, PlayHub.lp(0, -2, 12, 0, 8, 0));
        ((LinearLayout.LayoutParams) n.getLayoutParams()).weight = 1f;
        final FrameLayout track = new FrameLayout(hub);
        final View knob = new View(hub);
        knob.setBackground(PlayHub.pill(0xFFFFFFFF, 9));
        track.addView(knob, new FrameLayout.LayoutParams(Ui.dp(18), Ui.dp(18), Gravity.CENTER_VERTICAL));
        r.addView(track, new LinearLayout.LayoutParams(Ui.dp(40), Ui.dp(22)));
        final Runnable paint = () -> {
            boolean on = !hiddenSports().contains(s);
            track.setBackground(PlayHub.pill(on ? 0xFFF2B33D : 0x40FFFFFF, 11));
            FrameLayout.LayoutParams kl = (FrameLayout.LayoutParams) knob.getLayoutParams();
            kl.gravity = Gravity.CENTER_VERTICAL | (on ? Gravity.END : Gravity.START);
            kl.leftMargin = kl.rightMargin = Ui.dp(2);
            knob.requestLayout();
        };
        paint.run();
        r.setOnClickListener(v -> {
            java.util.Set<String> h = hiddenSports();
            if (!h.remove(s)) h.add(s);
            Prefs.of(hub).edit().putStringSet(HIDDEN_SPORTS, h).apply();
            if (h.contains(s) && s.equals(sport)) sport = null;
            paint.run();
            buildSports();
            render();
        });
        r.setBackground(PlayHub.pill(0x1FFFFFFF, 12));
        r.setOnFocusChangeListener((v, has) -> r.setBackground(has ? ring(0x4DFFFFFF) : PlayHub.pill(0x1FFFFFFF, 12)));
        return r;
    }

    /** After a sport is chosen: the first of its games has focus, not the page's top. */
    private void toFirstGame() {
        body.post(() -> {
            View f = PlayHub.firstFocusable(body);
            if (f != null) f.requestFocus();
        });
    }

    // ---- the sports' order: yours (OK held: up, to the top), then the most games first ----------

    static final String ORDER = "sports_order", HIDDEN_SPORTS = "sports_hidden";

    /** Sports put away (OK held, Hide): not in the column, their games not shown. */
    java.util.Set<String> hiddenSports() {
        return new java.util.HashSet<>(Prefs.of(hub).getStringSet(HIDDEN_SPORTS, new java.util.HashSet<>()));
    }

    private List<String> savedOrder() {
        List<String> out = new ArrayList<>();
        for (String x : Prefs.of(hub).getString(ORDER, "").split(",")) if (!x.isEmpty()) out.add(x);
        return out;
    }

    /**
     * Left at the games' left edge: onto the sport being shown in the column (Soccer, say), not the
     * one beside wherever the page has scrolled to. False when Left still has somewhere to go.
     */
    boolean leftToSport(View f) {
        if (f == null || !isIn(f, body)) return false;
        View next = android.view.FocusFinder.getInstance().findNextFocus(body, f, View.FOCUS_LEFT);
        if (next != null) return false;
        String tag = sport != null ? sport : liveOnly ? "live" : null;
        View row = tag != null ? sportsRow.findViewWithTag(tag) : null;
        if (row == null && sportsRow.getChildCount() > 1) row = sportsRow.getChildAt(1);
        if (row == null) return false;
        row.requestFocus();
        return true;
    }

    private static boolean isIn(View v, View in) {
        for (View x = v; x != null; x = x.getParent() instanceof View ? (View) x.getParent() : null) if (x == in) return true;
        return false;
    }

    private List<String> ordered(List<String> byCount) {
        final List<String> mine = savedOrder();
        List<String> out = new ArrayList<>(byCount);
        java.util.Collections.sort(out, (a, b) -> {
            int ia = mine.indexOf(a), ib = mine.indexOf(b);
            if (ia < 0 && ib < 0) return byCount.indexOf(a) - byCount.indexOf(b);
            if (ia < 0) return 1;
            if (ib < 0) return -1;
            return ia - ib;
        });
        return out;
    }

    private void moveMenu(final String s) {
        final boolean anyHidden = !hiddenSports().isEmpty();
        String[] items = anyHidden
                ? new String[]{hub.getString(R.string.live_move), hub.getString(R.string.sports_move_top), hub.getString(R.string.sports_order_reset), hub.getString(R.string.sports_hide), hub.getString(R.string.sports_show_hidden), hub.getString(R.string.comp_title)}
                : new String[]{hub.getString(R.string.live_move), hub.getString(R.string.sports_move_top), hub.getString(R.string.sports_order_reset), hub.getString(R.string.sports_hide), hub.getString(R.string.comp_title)};
        new android.app.AlertDialog.Builder(hub.act, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(icon(s) + "  " + sportName(s))
                .setItems(items, (d, w) -> {
                    if (w == items.length - 1) {
                        hub.push(competitions(s));
                        return;
                    }
                    if (w == 3 || w == 4) {
                        java.util.Set<String> h = hiddenSports();
                        if (w == 3) h.add(s);
                        else h.clear();
                        Prefs.of(hub).edit().putStringSet(HIDDEN_SPORTS, h).apply();
                        if (w == 3 && s.equals(sport)) sport = null;
                        buildSports();
                        render();
                        View first = PlayHub.firstFocusable(sportsRow);
                        if (first != null) first.requestFocus();
                        return;
                    }
                    if (w == 0) {
                        startMove(s);
                        return;
                    }
                    if (w == 2) {
                        Prefs.of(hub).edit().remove(ORDER).apply();
                    } else {
                        // what's on the screen now is the order to move within
                        List<String> now = ordered(Sports.sportsIn(byDay()));
                        for (String x : savedOrder()) if (!now.contains(x)) now.add(x);
                        int i = now.indexOf(s);
                        if (i > 0) {
                            now.remove(i);
                            now.add(w == 1 ? 0 : i - 1, s);
                        }
                        StringBuilder b = new StringBuilder();
                        for (String x : now) b.append(b.length() > 0 ? "," : "").append(x);
                        Prefs.of(hub).edit().putString(ORDER, b.toString()).apply();
                    }
                    buildSports();
                    View row = sportsRow.findViewWithTag(s);
                    if (row != null) row.requestFocus();
                })
                .setNegativeButton(R.string.play_cancel, null)
                .show();
    }

    /** The sport being moved: Up / Down carry it along the column, OK (or Back) leaves it there. */
    private String moving;

    private void startMove(final String s) {
        moving = s;
        buildSports();
        focusRow(s);
        hub.toast(hub.getString(R.string.move_how));
        hub.grab = code -> {
            if (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) {
                List<String> now = shownOrder();
                int i = now.indexOf(moving), j = i + (code == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1);
                if (i >= 0 && j >= 0 && j < now.size()) {
                    now.remove(i);
                    now.add(j, moving);
                    for (String x : savedOrder()) if (!now.contains(x)) now.add(x);
                    StringBuilder b = new StringBuilder();
                    for (String x : now) b.append(b.length() > 0 ? "," : "").append(x);
                    Prefs.of(hub).edit().putString(ORDER, b.toString()).apply();
                    buildSports();
                    focusRow(moving);
                }
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_BACK
                    || code == KeyEvent.KEYCODE_BUTTON_A) {
                String was = moving;
                moving = null;
                hub.grab = null;
                buildSports();
                focusRow(was);
                return true;
            }
            return true;
        };
    }

    /** The sports in the column as it stands (the hidden ones left out). */
    private List<String> shownOrder() {
        List<String> out = new ArrayList<>(ordered(Sports.sportsIn(byDay())));
        out.removeAll(hiddenSports());
        return out;
    }

    private void focusRow(String tag) {
        View row = sportsRow.findViewWithTag(tag);
        if (row != null) row.requestFocus();
    }

    /** Each sport's picture, in place of its name. */
    /** A sport's icon, the same as the phone's (the owner, 2026-12-21). */
    static int mark(String s) {
        switch (s) {
            case "Soccer": return R.drawable.mi_sports_soccer;
            case "Basketball": return R.drawable.mi_sports_basketball;
            case "Football": return R.drawable.mi_sports_football;
            case "Baseball": return R.drawable.mi_sports_baseball;
            case "Hockey": case "Field hockey": case "Lacrosse": return R.drawable.mi_sports_hockey;
            case "Fighting": return R.drawable.mi_sports_mma;
            case "Volleyball": return R.drawable.mi_sports_volleyball;
            case "Tennis": return R.drawable.mi_sports_tennis;
            case "Golf": return R.drawable.mi_sports_golf;
            case "Racing": return R.drawable.mi_sports_motorsports;
            case "Rugby": case "Aussie rules": return R.drawable.mi_sports_rugby;
            case "Cricket": return R.drawable.mi_sports_cricket;
            default: return R.drawable.mi_emoji_events;
        }
    }

    static String icon(String s) {
        switch (s) {
            case "Soccer": return "⚽";
            case "Basketball": return "🏀";
            case "Football": return "🏈";
            case "Baseball": return "⚾";
            case "Hockey": return "🏒";
            case "Fighting": return "🥊";
            case "Volleyball": return "🏐";
            case "Lacrosse": return "🥍";
            case "Tennis": return "🎾";
            case "Golf": return "⛳";
            case "Racing": return "🏎️";
            case "Rugby": return "🏉";
            case "Aussie rules": return "🏉";
            case "Field hockey": return "🏑";
            case "Cricket": return "🏏";
            default: return "🏅";
        }
    }

    /** A row of the left column: the sport's picture, its count under it, lit when chosen. */
    private View side(String icon, int count, boolean on, int color, Runnable pick, Runnable hold, String tag) {
        LinearLayout r = new LinearLayout(hub);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setGravity(Gravity.CENTER);
        r.setPadding(Ui.dp(4), Ui.dp(7), Ui.dp(4), Ui.dp(6));
        r.setTag(tag);
        // a line drawing of the sport, one weight, white (Live now's red)
        final int ink = "live".equals(tag) ? 0xFFFF4D5E : on ? 0xFFFFFFFF : 0xBFFFFFFF;
        final SportIcon n = new SportIcon(hub, tag, ink);
        r.addView(n, new LinearLayout.LayoutParams(Ui.dp(26), Ui.dp(26)));
        TextView c = Ui.text(hub, 9.5f, on ? Ui.bold : Ui.medium, on ? color : PlayHub.FAINT);
        boolean mv = tag.equals(moving);
        c.setText(mv ? "▲▼" : count < 0 ? "" : String.valueOf(count));
        r.addView(c, PlayHub.lp(-2, -2, 0, 2, 0, 0));
        final int rest = mv ? Ui.withAlpha(Tint.light(), 0x66) : on ? 0x33FFFFFF : Color.TRANSPARENT;
        r.setBackground(PlayHub.pill(rest, 14));
        r.setFocusable(true);
        r.setClickable(true);
        r.setOnClickListener(v -> pick.run());
        if (hold != null) r.setOnLongClickListener(v -> {
            hold.run();
            return true;
        });
        r.setOnFocusChangeListener((v, has) -> {
            r.setBackground(PlayHub.pill(has ? (mv ? Tint.light() : Ui.RING_TOP) : rest, 14));
            n.color(has ? 0xFF111111 : ink);
            c.setTextColor(has ? 0x99111111 : on ? color : PlayHub.FAINT);
        });
        r.setLayoutParams(PlayHub.lp(-1, -2, 0, 0, 0, 4));
        return r;
    }

    private String sportName(String s) {
        return nameOf(hub, s);
    }

    static String nameOf(android.content.Context hub, String s) {
        switch (s) {
            case "Soccer": return hub.getString(R.string.sport_soccer);
            case "Basketball": return hub.getString(R.string.sport_basketball);
            case "Football": return hub.getString(R.string.sport_football);
            case "Baseball": return hub.getString(R.string.sport_baseball);
            case "Hockey": return hub.getString(R.string.sport_hockey);
            case "Fighting": return hub.getString(R.string.sport_fighting);
            default: return s;
        }
    }

    /** The day's games, the switched-off competitions out (Live now or not: the column's own). */
    private List<Sports.Game> dayGames() {
        final java.util.Set<String> off = Prefs.of(hub).getStringSet(OFF_LEAGUES, java.util.Collections.<String>emptySet());
        List<Sports.Game> out = new ArrayList<>();
        for (Sports.Game g : games) if (!off.contains(g.league) && !Sports.lost(g, System.currentTimeMillis())) out.add(g);
        return out;
    }

    private List<Sports.Game> byDay() {
        // competitions switched off (in a sport's Competitions) leave with their games
        final java.util.Set<String> off = Prefs.of(hub).getStringSet(OFF_LEAGUES, java.util.Collections.<String>emptySet());
        List<Sports.Game> out = new ArrayList<>();
        for (Sports.Game g : games) if ((!liveOnly || g.live()) && !off.contains(g.league)) out.add(g);
        return out;
    }

    // ---- a sport's competitions: each on or off, grouped by country, with its badge ----------

    static final String OFF_LEAGUES = "sports_off_leagues";

    private View competitions(final String sport) {
        android.widget.ScrollView sv = hub.scroller();
        LinearLayout col = hub.column(sv);
        TextView t = Ui.text(hub, 18, Ui.bold, PlayHub.INK);
        t.setText(sportName(sport) + "  ·  " + hub.getString(R.string.comp_title));
        col.addView(t, PlayHub.lp(-1, -2, 4, 0, 0, 4));
        TextView hint = Ui.text(hub, 11.5f, Ui.regular, PlayHub.FAINT);
        hint.setText(R.string.comp_hint);
        col.addView(hint, PlayHub.lp(-1, -2, 4, 0, 0, 14));
        // grouped: country by country (England, Spain…), internationals, then the rest
        java.util.LinkedHashMap<String, List<Sports.League>> groups = new java.util.LinkedHashMap<>();
        List<String> order = new ArrayList<>();
        for (Sports.League l : Sports.LEAGUES) {
            if (!l.sport.equals(sport)) continue;
            String r = Sports.regionOf(l);
            if (!groups.containsKey(r)) {
                groups.put(r, new ArrayList<>());
                order.add(r);
            }
            groups.get(r).add(l);
        }
        final java.util.Set<String> off = new java.util.HashSet<>(Prefs.of(hub).getStringSet(OFF_LEAGUES, new java.util.HashSet<>()));
        for (String r : order) {
            if (!r.isEmpty()) {
                TextView h = Ui.text(hub, 13, Ui.bold, PlayHub.INK);
                h.setText(regionName(r));
                col.addView(h, PlayHub.lp(-1, -2, 4, 10, 0, 6));
            }
            List<Sports.League> ls = groups.get(r);
            LinearLayout row = null;
            for (int i = 0; i < ls.size(); i++) {
                if (i % 2 == 0) {
                    row = new LinearLayout(hub);
                    col.addView(row, PlayHub.lp(-1, -2, 0, 0, 0, 6));
                }
                View cell = compRow(ls.get(i), off);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
                lp.rightMargin = i % 2 == 0 ? Ui.dp(8) : 0;
                row.addView(cell, lp);
                if (i == ls.size() - 1 && i % 2 == 0) row.addView(new View(hub), new LinearLayout.LayoutParams(0, 1, 1f));
            }
        }
        sv.post(() -> {
            View f = PlayHub.firstFocusable(col);
            if (f != null) f.requestFocus();
        });
        return sv;
    }

    private String regionName(String r) {
        switch (r) {
            case "ENG": return hub.getString(R.string.comp_england);
            case "SCO": return hub.getString(R.string.comp_scotland);
            case "INT": return hub.getString(R.string.comp_international);
            default: {
                String n = new java.util.Locale("", r).getDisplayCountry();
                return n.isEmpty() || n.equals(r) ? r : n;
            }
        }
    }

    /** One competition: its badge, its name, and its switch (OK turns it on or off). */
    private View compRow(final Sports.League l, final java.util.Set<String> off) {
        final LinearLayout r = new LinearLayout(hub);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Ui.dp(12), Ui.dp(8), Ui.dp(12), Ui.dp(8));
        r.setFocusable(true);
        r.setClickable(true);
        android.widget.ImageView badge = new android.widget.ImageView(hub);
        badge.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        r.addView(badge, new LinearLayout.LayoutParams(Ui.dp(26), Ui.dp(26)));
        String logo = Sports.LEAGUE_LOGOS.get(l.name);
        hub.art.into(badge, logo != null ? logo : "", Ui.dp(26));
        TextView n = Ui.text(hub, 12.5f, Ui.semibold, PlayHub.INK);
        n.setText(l.name);
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.END);
        r.addView(n, PlayHub.lp(0, -2, 10, 0, 8, 0));
        ((LinearLayout.LayoutParams) n.getLayoutParams()).weight = 1f;
        final FrameLayout track = new FrameLayout(hub);
        final View knob = new View(hub);
        knob.setBackground(PlayHub.pill(0xFFFFFFFF, 9));
        track.addView(knob, new FrameLayout.LayoutParams(Ui.dp(18), Ui.dp(18), Gravity.CENTER_VERTICAL));
        r.addView(track, new LinearLayout.LayoutParams(Ui.dp(40), Ui.dp(22)));
        final Runnable paint = () -> {
            boolean on = !off.contains(l.name);
            track.setBackground(PlayHub.pill(on ? 0xFFF2B33D : 0x40FFFFFF, 11));
            ((FrameLayout.LayoutParams) knob.getLayoutParams()).gravity = Gravity.CENTER_VERTICAL | (on ? Gravity.END : Gravity.START);
            ((FrameLayout.LayoutParams) knob.getLayoutParams()).leftMargin = Ui.dp(2);
            ((FrameLayout.LayoutParams) knob.getLayoutParams()).rightMargin = Ui.dp(2);
            knob.requestLayout();
        };
        paint.run();
        r.setOnClickListener(v -> {
            if (!off.remove(l.name)) off.add(l.name);
            Prefs.of(hub).edit().putStringSet(OFF_LEAGUES, new java.util.HashSet<>(off)).apply();
            paint.run();
            buildSports();
            render();
        });
        r.setBackground(PlayHub.pill(0x1FFFFFFF, 12));
        r.setOnFocusChangeListener((v, has) -> {
            r.setBackground(PlayHub.pill(has ? 0x4DFFFFFF : 0x1FFFFFFF, 12));
            if (has) {
                r.setBackground(ring(0x4DFFFFFF));
            }
        });
        return r;
    }

    private static android.graphics.drawable.GradientDrawable ring(int fill) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setCornerRadius(Ui.dpf(12));
        g.setColor(fill);
        g.setStroke(Ui.dp(2), Ui.RING_TOP);
        return g;
    }

    private void load(boolean again) {
        final int mine = ++gen;
        final int d = day;
        note.setText(R.string.play_loading);
        // its own thread, not behind Movies' loads; the games kept from last time shown at once, then ESPN's
        // fresh ones; the days either side asked after (the owner, 2026-12-20: Today said Loading, Tomorrow slow)
        new SafeThread(() -> {
            if (again) Sports.forget(d);
            final List<Sports.Game> quick = again ? null : Sports.kept(d);
            if (quick != null && !quick.isEmpty()) hub.main.post(() -> {
                if (hub.isDestroyed() || mine != gen) return;
                show(quick);
            });
            // nothing to show yet: the first ones in, the rest joining as they come
            final List<Sports.Game> got = Sports.day(d, some -> hub.main.post(() -> {
                if (!hub.isDestroyed() && mine == gen) show(some);
            }));
            Sports.warmAround(d);
            if (got == quick) return;
            hub.main.post(() -> {
                if (hub.isDestroyed() || mine != gen) return;
                show(got);
            });
        }, "sports-day").start();
    }

    /** The day laid out now, when; and that a game began or ended since (as the board). */
    private int drawnDay = Integer.MIN_VALUE;
    private long drawnAt;
    private boolean owed, owedNow;
    private final Stages stages;
    private long wantFirst;

    private void show(List<Sports.Game> got) {
        // this day is on the screen already: only what changed
        if (drawnDay == day && !cards.isEmpty() && !got.isEmpty()) {
            note.setText("");
            owedNow = true;
            bringScores();
            owedNow = false;
            return;
        }
        int at = -1;
        View f = hub.getCurrentFocus();
        while (f != null && f.getParent() instanceof View && f.getParent() != body) f = (View) f.getParent();
        if (f != null && f.getParent() == body) at = body.indexOfChild(f);
        Object[] was = Scores.focused(hub.getCurrentFocus(), cards);
        games = got;
        if (day != 0) liveOnly = false;
        if (sport != null && !Sports.sportsIn(byDay()).contains(sport)) sport = null;
        note.setText("");
        buildSports();
        render();
        // on the same game, wherever it is now; else the same row
        if (at >= 0 && !(was != null && stages.until(() -> Scores.focus(was, cards))) && body.getChildCount() > 0) {
            View back = body.getChildAt(Math.min(at, body.getChildCount() - 1));
            if (back != null) back.requestFocus();
        }
    }

    /** The games' cards on the page, to bring up to date in place (Scores). */
    private final List<Scores.Card> cards = new ArrayList<>();

    private View kept(Sports.Game g, Scores.Card.Make how) {
        return kept(g, how, g.state);
    }

    private View kept(Sports.Game g, Scores.Card.Make how, String state) {
        View v = how.make(g);
        cards.add(new Scores.Card(g, v, how, state));
        return v;
    }

    /** The scores as last read shown: only the cards that changed; the page laid out again when a game begins or ends. */
    private void bringScores() {
        List<Sports.Game> now = Sports.inMemory(day);
        if (now == null || now.isEmpty() || games.isEmpty()) return;
        boolean[] moved = new boolean[1];
        games = Scores.bring(games, now, moved);
        if (!moved[0]) for (Scores.Card c : cards) if (!c.state.equals(c.g.state)) moved[0] = true;
        moved[0] |= owed;
        // still being read: not laid out again for each competition that answers
        owed = moved[0] && !owedNow && Sports.reading(day) && android.os.SystemClock.uptimeMillis() - drawnAt < Scores.AGAIN_MS;
        if (owed || !moved[0]) {
            Scores.redraw(root, cards);
            return;
        }
        Object[] was = Scores.focused(hub.getCurrentFocus(), cards);
        // the sports' counts too, unless they're being gone through
        if (!sportsRow.hasFocus()) buildSports();
        render();
        if (was != null && !stages.until(() -> Scores.focus(was, cards))) focusFirstGame();
    }

    private void render() {
        stages.clear();
        body.removeAllViews();
        cards.clear();
        drawnDay = day;
        drawnAt = android.os.SystemClock.uptimeMillis();
        owed = false;
        List<Sports.Game> live = new ArrayList<>(), later = new ArrayList<>(), over = new ArrayList<>();
        final java.util.Set<String> away = hiddenSports();
        for (Sports.Game g : byDay()) {
            if (sport != null && !g.sport.equals(sport) || away.contains(g.sport)) continue;
            (g.live() ? live : g.state.equals("pre") ? later : over).add(g);
        }
        if (live.isEmpty() && later.isEmpty() && over.isEmpty()) {
            TextView t = Ui.text(hub, 14, Ui.regular, PlayHub.SOFT);
            // nothing came from ESPN at all: say why, rather than that there are no games
            String why = Sports.trouble;
            if (why != null) t.setText(hub.getString(R.string.sports_trouble, why));
            else t.setText(R.string.home_no_games);
            body.addView(t);
            return;
        }
        // as ESPN's: the scores strip up top; then what's on now in big cards, each competition on its own row
        // Live now in the column's order: your first sport's games first
        final List<String> rank = ordered(Sports.sportsIn(dayGames()));
        // the owner's order of competitions, when there is one, above the sports' (Premier League first, say)
        final java.util.Map<String, Integer> leagues = Scores.places(Sports.leagueOrder(hub)), lumen = Scores.places(Sports.leaguesInOrder(hub));
        java.util.Collections.sort(live, (a, b) -> {
            if (!leagues.isEmpty()) {
                int la = Scores.place(leagues, a.league), lb = Scores.place(leagues, b.league);
                if (la != lb) return (la < 0 ? 9999 : la) - (lb < 0 ? 9999 : lb);
            }
            int sa = rank.indexOf(a.sport), sb = rank.indexOf(b.sport);
            if (sa != sb) return sa - sb;
            // within a sport, the big competitions first (Premier League, LaLiga before Scotland, Belgium, Greece)
            int la = Scores.place(lumen, a.league), lb = Scores.place(lumen, b.league);
            return (la < 0 ? 9999 : la) - (lb < 0 ? 9999 : lb);
        });
        // the teams followed on the phone first: each one's game today, or its next one (only that sport's under a sport)
        if (day == 0 && Prefs.of(hub).getBoolean(TEAMS_ROW, false)) {
            List<Sports.Game> mine = Teams.games(hub, games);
            List<Sports.Game> shown = new ArrayList<>();
            for (Sports.Game g : mine) if ((sport == null || g.sport.equals(sport)) && !away.contains(g.sport)) shown.add(g);
            if (!shown.isEmpty()) {
                // small: the scores strip's cells, not the big cards (they took too much room)
                head(hub.getString(R.string.sports_your_teams), shown.size(), "", false);
                ticker(shown);
            }
            if (Teams.any(hub)) Teams.loadNext(hub, () -> {
                if (!hub.isDestroyed()) render();
            });
        }
        bigRow(live);
        // then each competition on its own row with all of its games of the day: live ones (with their
        // score) first, then those still to come, then those over, so nothing's far down (owner, 2026-11-28)
        List<Sports.Game> all = new ArrayList<>(live);
        all.addAll(later);
        all.addAll(over);
        byLeague(all, false);
        // a screen's worth now, the rest behind
        stages.go(10);
        if (android.os.SystemClock.uptimeMillis() < wantFirst && root.hasFocus() && !body.hasFocus()) focusFirstGame();
        wantFirst = 0;
    }

    /** ESPN's scores strip: every game of the day in a small cell (who, the score, the time), OK opens it. */
    private void ticker(List<Sports.Game> list) {
        if (list.isEmpty()) return;
        Smooth.Horizontal hs = new Smooth.Horizontal(hub);
        hs.setClipToPadding(false);
        hs.setClipChildren(false);
        LinearLayout row = new LinearLayout(hub);
        row.setPadding(Ui.dp(2), Ui.dp(2), Ui.dp(40), Ui.dp(4));
        hs.addView(row);
        for (int i = 0; i < Math.min(40, list.size()); i++) row.addView(kept(list.get(i), this::cell), PlayHub.lp(Ui.dp(132), -2, 0, 0, 6, 0));
        body.addView(hs, PlayHub.lp(-1, -2, 0, 0, 0, 8));
    }

    private View cell(final Sports.Game g) {
        final LinearLayout c = new LinearLayout(hub);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(Ui.dp(10), Ui.dp(6), Ui.dp(10), Ui.dp(6));
        final int rest = 0xFF14171F;
        c.setBackground(PlayHub.pill(rest, 8));
        TextView st = Ui.text(hub, 9, Ui.bold, g.live() ? 0xFFFF4D5E : PlayHub.FAINT);
        st.setSingleLine(true);
        st.setEllipsize(TextUtils.TruncateAt.END);
        st.setText((g.live() ? "● " : "") + status(g));
        c.addView(st);
        boolean scores = !g.state.equals("pre") && !g.homeScore.isEmpty();
        for (int i = 0; i < 2; i++) {
            LinearLayout r = new LinearLayout(hub);
            r.setGravity(Gravity.CENTER_VERTICAL);
            ImageView b = new ImageView(hub);
            b.setScaleType(ImageView.ScaleType.FIT_CENTER);
            r.addView(b, new LinearLayout.LayoutParams(Ui.dp(14), Ui.dp(14)));
            hub.art.into(b, i == 0 ? g.awayLogo : g.homeLogo, Ui.dp(28));
            TextView n = Ui.text(hub, 11, Ui.bold, PlayHub.INK);
            n.setSingleLine(true);
            String sh = i == 0 ? g.awayShort : g.homeShort;
            n.setText(sh.isEmpty() ? (i == 0 ? g.away : g.home) : sh);
            r.addView(n, PlayHub.lp(0, -2, 6, 0, 0, 0));
            ((LinearLayout.LayoutParams) n.getLayoutParams()).weight = 1f;
            TextView sc = Ui.text(hub, 11.5f, Ui.heavy, PlayHub.INK);
            sc.setText(scores ? (i == 0 ? g.awayScore : g.homeScore) : "");
            r.addView(sc);
            c.addView(r, PlayHub.lp(-1, -2, 0, 3, 0, 0));
        }
        c.setFocusable(true);
        c.setClickable(true);
        c.setOnClickListener(v -> hub.push(new GamePage(hub, g).view()));
        c.setOnFocusChangeListener((v, has) -> {
            GradientDrawable d = PlayHub.pill(has ? 0xFF262B38 : rest, 8);
            if (has) d.setStroke(Ui.dp(2), Ui.RING_TOP);
            c.setBackground(d);
        });
        return c;
    }

    /** Live now: large cards, the teams' colours, crests, the score and Watch now. */
    private void bigRow(List<Sports.Game> list) {
        bigRow(list, hub.getString(R.string.sports_live_now));
    }

    private void bigRow(List<Sports.Game> list, String title) {
        if (list.isEmpty()) return;
        head(title, list.size(), "", true);
        Smooth.Horizontal hs = new Smooth.Horizontal(hub);
        hs.setClipToPadding(false);
        hs.setClipChildren(false);
        LinearLayout row = new LinearLayout(hub);
        row.setClipChildren(false);
        row.setPadding(Ui.dp(2), Ui.dp(4), Ui.dp(40), Ui.dp(8));
        hs.addView(row);
        for (final Sports.Game g : list) {
            final String state = g.state;
            stages.add(() -> {
                LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(Ui.dp(290), Ui.dp(178));
                l.rightMargin = Ui.dp(12);
                row.addView(kept(g, this::big, state), l);
            });
        }
        hs.setTag("bigrow");
        body.addView(hs, PlayHub.lp(-1, -2, 0, 0, 0, 10));
    }

    /** Down into Sports: the first game of Live now (not the magnifier), else the first game there is (owner, 2026-12-01). */
    boolean focusFirstGame() {
        if (body == null) return false;
        View row = body.findViewWithTag("bigrow");
        View f = row != null ? PlayHub.firstFocusable(row) : PlayHub.firstFocusable(body);
        if (f == null) {
            wantFirst = android.os.SystemClock.uptimeMillis() + 6_000;
            return false;
        }
        f.requestFocus();
        return true;
    }

    private View big(final Sports.Game g) {
        FrameLayout f = new FrameLayout(hub);
        f.setClipToOutline(true);
        f.setBackground(PlayHub.pill(0xFF1A1D26, 16));
        int away = Ui.mix(team(g.awayColor, 0xFF2A3350), 0xFF000000, 0.1f), home = Ui.mix(team(g.homeColor, 0xFF4A2440), 0xFF000000, 0.1f);
        f.addView(new Banner(hub, away, home), PlayHub.match());
        View shade = new View(hub);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x00000000, 0x33000000, 0xCC000000}));
        f.addView(shade, PlayHub.match());
        LinearLayout crests = new LinearLayout(hub);
        crests.setGravity(Gravity.CENTER_VERTICAL);
        crests.addView(badge(g.awayLogo, g.awayShort, 62, 52), new LinearLayout.LayoutParams(0, Ui.dp(72), 1f));
        crests.addView(badge(g.homeLogo, g.homeShort, 62, 52), new LinearLayout.LayoutParams(0, Ui.dp(72), 1f));
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        cl.topMargin = Ui.dp(16);
        f.addView(crests, cl);
        TextView pill = Ui.text(hub, 9.5f, Ui.bold, 0xFFFFFFFF);
        pill.setPadding(Ui.dp(8), Ui.dp(3), Ui.dp(8), Ui.dp(3));
        pill.setText((g.live() ? "● " : "") + status(g));
        pill.setBackground(PlayHub.pill(g.live() ? 0xFFE5304A : 0xCC0E1118, 10));
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        pl.setMargins(Ui.dp(10), Ui.dp(10), 0, 0);
        f.addView(pill, pl);
        LinearLayout info = new LinearLayout(hub);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(Ui.dp(12), 0, Ui.dp(12), Ui.dp(10));
        info.addView(side(g.away, g.awayScore, false));
        info.addView(side(g.home, g.homeScore, false), PlayHub.lp(-1, -2, 0, 2, 0, 0));
        LinearLayout foot = new LinearLayout(hub);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        TextView go = Ui.text(hub, 10.5f, Ui.bold, 0xFF0B2A12);
        go.setText("▶  " + hub.getString(R.string.sports_watch_now));
        go.setPadding(Ui.dp(10), Ui.dp(4), Ui.dp(10), Ui.dp(4));
        go.setBackground(PlayHub.pill(0xFFB8F36A, 10));
        foot.addView(go);
        TextView lg = Ui.text(hub, 9.5f, Ui.medium, PlayHub.SOFT);
        lg.setSingleLine(true);
        lg.setEllipsize(TextUtils.TruncateAt.END);
        lg.setText("   " + g.league + (g.networks.isEmpty() ? "" : "  ·  " + TextUtils.join(", ", g.networks)));
        foot.addView(lg, new LinearLayout.LayoutParams(0, -2, 1f));
        info.addView(foot, PlayHub.lp(-1, -2, 0, 6, 0, 0));
        f.addView(info, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        f.setFocusable(true);
        f.setClickable(true);
        f.setOnClickListener(v -> hub.push(new GamePage(hub, g).view()));
        return ringed(f, 16, 1.04f);
    }

    /** Games split by competition, each its own row under its badge and name, in the leagues' order. */
    private void byLeague(List<Sports.Game> list, boolean over) {
        if (list.isEmpty()) return;
        java.util.LinkedHashMap<String, List<Sports.Game>> by = new java.util.LinkedHashMap<>();
        for (Sports.League l : Sports.LEAGUES) by.put(l.name, new ArrayList<>());
        for (Sports.Game g : list) {
            List<Sports.Game> x = by.get(g.league);
            if (x == null) by.put(g.league, x = new ArrayList<>());
            x.add(g);
        }
        if (over) {
            TextView t = Ui.text(hub, 15, Ui.heavy, PlayHub.SOFT);
            t.setText(hub.getString(R.string.sports_over));
            body.addView(t, PlayHub.lp(-1, -2, 4, 18, 0, 2));
        }
        // the competitions in the column's sport order (Soccer first when it's first there), each
        // sport's in Lumen's own order within it
        final List<String> rank = ordered(Sports.sportsIn(dayGames()));
        List<java.util.Map.Entry<String, List<Sports.Game>>> rows = new ArrayList<>();
        for (java.util.Map.Entry<String, List<Sports.Game>> e : by.entrySet()) if (!e.getValue().isEmpty()) rows.add(e);
        final java.util.Map<String, Integer> leagues = Scores.places(Sports.leagueOrder(hub)), lumen = Scores.places(Sports.leaguesInOrder(hub));
        java.util.Collections.sort(rows, (a, b) -> {
            if (!leagues.isEmpty()) {
                int la = Scores.place(leagues, a.getKey()), lb = Scores.place(leagues, b.getKey());
                if (la != lb) return (la < 0 ? 9999 : la) - (lb < 0 ? 9999 : lb);
            }
            int ra = rank.indexOf(a.getValue().get(0).sport), rb = rank.indexOf(b.getValue().get(0).sport);
            if (ra != rb) return (ra < 0 ? 999 : ra) - (rb < 0 ? 999 : rb);
            int la = Scores.place(lumen, a.getKey()), lb = Scores.place(lumen, b.getKey());
            return (la < 0 ? 9999 : la) - (lb < 0 ? 9999 : lb);
        });
        // each row with the cards a screen shows, one row after another; then the rest of each
        List<Runnable> rest = new ArrayList<>();
        for (final java.util.Map.Entry<String, List<Sports.Game>> e : rows) {
            if (e.getValue().isEmpty()) continue;
            final LinearLayout row = new LinearLayout(hub);
            final List<Sports.Game> of = e.getValue();
            for (int i = 0; i < of.size(); i++) {
                final int k = i;
                final Sports.Game g = of.get(i);
                final String state = g.state;
                Runnable one = () -> {
                    if (k == 0) {
                        String logo = Sports.LEAGUE_LOGOS.get(e.getKey());
                        head(e.getKey(), of.size(), logo != null ? logo : "", false);
                        Smooth.Horizontal hs = new Smooth.Horizontal(hub);
                        hs.setClipToPadding(false);
                        hs.setClipChildren(false);
                        row.setClipChildren(false);
                        row.setPadding(Ui.dp(2), Ui.dp(4), Ui.dp(40), Ui.dp(6));
                        hs.addView(row);
                        body.addView(hs, PlayHub.lp(-1, -2, 0, 0, 0, 4));
                    }
                    LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(Ui.dp(CARD_W), -2);
                    l.rightMargin = Ui.dp(12);
                    row.addView(kept(g, this::card, state), l);
                };
                if (i < 5) stages.add(one);
                else rest.add(one);
            }
        }
        for (Runnable r : rest) stages.add(r);
    }

    /** A row's heading: a dot for Live now, or the competition's badge, its name and how many. */
    private void head(String title, int n, String logo, boolean live) {
        LinearLayout head = new LinearLayout(hub);
        head.setGravity(Gravity.CENTER_VERTICAL);
        if (live) {
            View dot = new View(hub);
            dot.setBackground(PlayHub.pill(0xFFFF4D5E, 4));
            head.addView(dot, PlayHub.lp(Ui.dp(8), Ui.dp(8), 4, 0, 8, 0));
        } else if (!logo.isEmpty()) {
            ImageView b = new ImageView(hub);
            b.setScaleType(ImageView.ScaleType.FIT_CENTER);
            head.addView(b, PlayHub.lp(Ui.dp(20), Ui.dp(20), 4, 0, 8, 0));
            hub.art.into(b, logo, Ui.dp(40));
        }
        TextView t = Ui.text(hub, live ? 16 : 14, Ui.heavy, PlayHub.INK);
        t.setText(title);
        head.addView(t);
        TextView c = Ui.text(hub, 11, Ui.medium, PlayHub.FAINT);
        c.setText("   " + n);
        head.addView(c);
        body.addView(head, PlayHub.lp(-1, -2, 4, 12, 0, 6));
    }

    /** A row of cards, sideways, as a sports app's (Live now, Starting soon, Finished). */
    private void section(String title, List<Sports.Game> list) {
        if (list.isEmpty()) return;
        LinearLayout head = new LinearLayout(hub);
        head.setGravity(Gravity.CENTER_VERTICAL);
        if (title.equals(hub.getString(R.string.sports_live_now))) {
            View dot = new View(hub);
            dot.setBackground(PlayHub.pill(0xFF35D07F, 4));
            head.addView(dot, PlayHub.lp(Ui.dp(7), Ui.dp(7), 4, 0, 8, 0));
        }
        TextView t = Ui.text(hub, 14, Ui.bold, PlayHub.INK);
        t.setText(title);
        head.addView(t);
        TextView n = Ui.text(hub, 11, Ui.medium, PlayHub.FAINT);
        n.setText("  " + list.size());
        head.addView(n);
        body.addView(head, PlayHub.lp(-1, -2, 4, 12, 0, 8));
        Smooth.Horizontal hs = new Smooth.Horizontal(hub);
        hs.setClipToPadding(false);
        hs.setClipChildren(false);
        LinearLayout row = new LinearLayout(hub);
        row.setClipChildren(false);
        row.setPadding(Ui.dp(2), Ui.dp(4), Ui.dp(40), Ui.dp(6));
        hs.addView(row);
        for (int i = 0; i < list.size(); i++) {
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(Ui.dp(CARD_W), -2);
            l.rightMargin = Ui.dp(12);
            row.addView(kept(list.get(i), this::card), l);
        }
        body.addView(hs, PlayHub.lp(-1, -2, 0, 0, 0, 6));
    }

    private static final int CARD_W = 196;

    // ---- the game up top --------------------------------------------------------------------

    private List<Sports.Game> star = new ArrayList<>();
    private int starAt;
    private FrameLayout heroBox;
    private final Runnable turn = new Runnable() {
        @Override
        public void run() {
            if (hub.isDestroyed() || heroBox == null || !heroBox.isAttachedToWindow()) return;
            // only while nobody is on it
            if (!heroBox.hasFocus() && star.size() > 1) {
                starAt = (starAt + 1) % star.size();
                fillHero();
            }
            heroBox.postDelayed(this, 9_000);
        }
    };

    private void hero(List<Sports.Game> games) {
        star = new ArrayList<>(games);
        starAt = 0;
        heroBox = new FrameLayout(hub);
        heroBox.setClipToOutline(true);
        heroBox.setBackground(PlayHub.pill(0xFF141826, 16));
        body.addView(heroBox, PlayHub.lp(-1, Ui.dp(178), 0, 4, 0, 4));
        fillHero();
        heroBox.removeCallbacks(turn);
        heroBox.postDelayed(turn, 9_000);
        final View box = heroBox;
        box.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                box.removeCallbacks(turn);
                if (box == heroBox) box.postDelayed(turn, 9_000);
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                box.removeCallbacks(turn);
            }
        });
    }

    private void fillHero() {
        final Sports.Game g = star.get(starAt);
        boolean keep = heroBox.hasFocus();
        heroBox.removeAllViews();
        int away = Ui.mix(team(g.awayColor, 0xFF2A3350), 0xFF000000, 0.35f), home = Ui.mix(team(g.homeColor, 0xFF4A2440), 0xFF000000, 0.35f);
        heroBox.addView(new Banner(hub, away, home), PlayHub.match());
        View shade = new View(hub);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x33000000, 0x8C000000, 0xD9000000}));
        heroBox.addView(shade, PlayHub.match());
        LinearLayout col = new LinearLayout(hub);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(Ui.dp(20), Ui.dp(12), Ui.dp(20), Ui.dp(10));
        TextView league = Ui.text(hub, 10.5f, Ui.semibold, PlayHub.SOFT);
        league.setText(g.league + (g.networks.isEmpty() ? "" : "   ·   " + TextUtils.join(", ", g.networks)));
        league.setSingleLine(true);
        league.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(league);
        LinearLayout mid = new LinearLayout(hub);
        mid.setGravity(Gravity.CENTER_VERTICAL);
        mid.addView(heroTeam(g.awayLogo, g.awayShort, g.away), new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout score = new LinearLayout(hub);
        score.setOrientation(LinearLayout.VERTICAL);
        score.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView big = Ui.text(hub, 30, Ui.heavy, PlayHub.INK);
        boolean scores = !g.state.equals("pre") && !g.homeScore.isEmpty();
        big.setText(scores ? g.awayScore + "  –  " + g.homeScore : "vs");
        score.addView(big);
        TextView st = Ui.text(hub, 11, Ui.bold, g.live() ? 0xFFFF5A6E : PlayHub.SOFT);
        st.setText((g.live() ? "● LIVE   " : "") + status(g));
        score.addView(st, PlayHub.lp(-2, -2, 0, 2, 0, 0));
        mid.addView(score, new LinearLayout.LayoutParams(Ui.dp(170), -2));
        mid.addView(heroTeam(g.homeLogo, g.homeShort, g.home), new LinearLayout.LayoutParams(0, -2, 1f));
        col.addView(mid, PlayHub.lp(-1, -2, 0, 6, 0, 0));
        LinearLayout buttons = new LinearLayout(hub);
        buttons.setGravity(Gravity.CENTER);
        TextView watch = hub.button(hub.getString(R.string.sports_hero_watch), true, () -> hub.push(new GamePage(hub, g).view()));
        watch.setTextSize(12);
        buttons.addView(watch);
        if (star.size() > 1) {
            TextView next = hub.button(hub.getString(R.string.sports_hero_next), false, () -> {
                starAt = (starAt + 1) % star.size();
                fillHero();
            });
            next.setTextSize(12);
            buttons.addView(next);
        }
        col.addView(buttons, PlayHub.lp(-1, -2, 0, 8, 0, 0));
        heroBox.addView(col, PlayHub.match());
        // which one of them, as dots in the corner
        if (star.size() > 1) {
            LinearLayout dots = new LinearLayout(hub);
            for (int i = 0; i < star.size(); i++) {
                View d = new View(hub);
                d.setBackground(PlayHub.pill(i == starAt ? Tint.main : 0x55FFFFFF, 3));
                dots.addView(d, PlayHub.lp(Ui.dp(i == starAt ? 16 : 6), Ui.dp(6), 0, 0, 5, 0));
            }
            FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
            dl.setMargins(0, 0, Ui.dp(16), Ui.dp(14));
            heroBox.addView(dots, dl);
        }
        if (keep) {
            View f = buttons.getChildAt(buttons.getChildCount() - 1);
            if (f != null) f.requestFocus();
        }
    }

    private View heroTeam(String logo, String shortName, String name) {
        LinearLayout t = new LinearLayout(hub);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        View b = badge(logo, shortName, 64, 54);
        t.addView(b, new LinearLayout.LayoutParams(Ui.dp(64), Ui.dp(64)));
        TextView n = Ui.text(hub, 13, Ui.bold, PlayHub.INK);
        n.setGravity(Gravity.CENTER);
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.END);
        n.setText(name);
        t.addView(n, PlayHub.lp(-1, -2, 0, 4, 0, 0));
        return t;
    }

    // ---- a game's card ------------------------------------------------------------------------

    private static int team(String hex, int fallback) {
        try {
            return hex == null || hex.isEmpty() ? fallback : 0xFF000000 | Integer.parseInt(hex, 16);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /** The two teams' colours meeting on a slant, as on Vesper's cards. */
    static final class Banner extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final int left, right;

        Banner(Context c, int left, int right) {
            super(c);
            this.left = left;
            this.right = right;
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (SportsBoard.rows) {
                // dark, each side's colour a strip at its own edge (the owner, 2026-12-08)
                p.setColor(SportsBoard.DARK);
                c.drawRect(0, 0, w, h, p);
                int s = Ui.dp(6);
                p.setColor(SportsBoard.lift(left));
                c.drawRect(0, 0, s, h, p);
                p.setColor(SportsBoard.lift(right));
                c.drawRect(w - s, 0, w, h, p);
                return;
            }
            p.setColor(right);
            c.drawRect(0, 0, w, h, p);
            path.reset();
            path.moveTo(0, 0);
            path.lineTo(w * 0.6f, 0);
            path.lineTo(w * 0.4f, h);
            path.lineTo(0, h);
            path.close();
            p.setColor(left);
            c.drawPath(path, p);
        }
    }

    private View card(Sports.Game g) {
        // a FrameLayout holds the focus ring: its foreground works on every Android, a LinearLayout's only from 6.0
        FrameLayout outer = new FrameLayout(hub);
        LinearLayout card = new LinearLayout(hub);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF1A1D26);
        bg.setCornerRadius(Ui.dpf(12));
        outer.setBackground(bg);
        outer.setClipToOutline(true);
        outer.addView(card, PlayHub.match());
        // the banner: colours, the badges, the pill
        FrameLayout top = new FrameLayout(hub);
        int away = Ui.mix(team(g.awayColor, 0xFF2A3350), 0xFF000000, 0.15f), home = Ui.mix(team(g.homeColor, 0xFF4A2440), 0xFF000000, 0.15f);
        top.addView(new Banner(hub, away, home), PlayHub.match());
        LinearLayout badges = new LinearLayout(hub);
        badges.setGravity(Gravity.CENTER_VERTICAL);
        badges.addView(badge(g.awayLogo, g.awayShort), new LinearLayout.LayoutParams(0, -1, 1f));
        badges.addView(badge(g.homeLogo, g.homeShort), new LinearLayout.LayoutParams(0, -1, 1f));
        top.addView(badges, PlayHub.match());
        TextView pill = Ui.text(hub, 9.5f, Ui.bold, 0xFFFFFFFF);
        pill.setPadding(Ui.dp(8), Ui.dp(3), Ui.dp(8), Ui.dp(3));
        pill.setText(status(g));
        pill.setBackground(PlayHub.pill(g.live() ? 0xFFE5304A : 0x99000000, 10));
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        pl.setMargins(Ui.dp(10), Ui.dp(10), 0, 0);
        top.addView(pill, pl);
        card.addView(top, new LinearLayout.LayoutParams(-1, Ui.dp(62)));
        // the teams and the score
        LinearLayout info = new LinearLayout(hub);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(Ui.dp(10), Ui.dp(7), Ui.dp(10), Ui.dp(7));
        boolean scores = !g.state.equals("pre") && !g.homeScore.isEmpty();
        int a = num(g.awayScore), h = num(g.homeScore);
        info.addView(side(g.away, scores ? g.awayScore : "", g.state.equals("post") && a > h));
        info.addView(side(g.home, scores ? g.homeScore : "", g.state.equals("post") && h > a), PlayHub.lp(-1, -2, 0, 3, 0, 0));
        TextView foot = Ui.text(hub, 9, Ui.medium, PlayHub.FAINT);
        foot.setEllipsize(TextUtils.TruncateAt.END);
        foot.setText(g.league + (g.networks.isEmpty() ? "" : "   " + TextUtils.join(", ", g.networks)));
        info.addView(foot, PlayHub.lp(-1, -2, 0, 5, 0, 0));
        card.addView(info);
        outer.setFocusable(true);
        outer.setClickable(true);
        outer.setOnClickListener(v -> watch(g));
        return ringed(outer, 12, 1.05f);
    }

    /**
     * A card in a frame a little bigger than it: the focus ring drawn round the outside of the card,
     * not over its edge (it cut into the card's corners and changed its shape, owner 2026-11-28).
     */
    static View ringed(final View card, float radiusDp, final float grow) {
        final FrameLayout w = new FrameLayout(card.getContext());
        // as Movies' posters (owner, 2026-12-01): an outline just outside the card in focus, in the colour chosen
        // for it; the card stays its size (growing, the game page's cards were cut)
        int pad = Ui.dp(4);
        w.setPadding(pad, pad, pad, pad);
        w.setClipToPadding(false);
        w.setClipChildren(false);
        w.addView(card, new FrameLayout.LayoutParams(-1, -1));
        final GradientDrawable ring = new GradientDrawable();
        ring.setCornerRadius(Ui.dpf(radiusDp + 4));
        ring.setColor(Color.TRANSPARENT);
        ring.setStroke(Ui.dp(3), PlayHub.ringColor(card.getContext()));
        final View.OnFocusChangeListener before = card.getOnFocusChangeListener();
        card.setOnFocusChangeListener((v, has) -> {
            if (before != null) before.onFocusChange(v, has);
            w.setForeground(has ? ring : null);
        });
        return w;
    }


    private View badge(String logo, String shortName) {
        return badge(logo, shortName, 42, 32);
    }

    private View badge(String logo, String shortName, int ring, int pic) {
        FrameLayout f = new FrameLayout(hub);
        TextView ab = Ui.text(hub, ring > 50 ? 20 : 15, Ui.heavy, 0xE6FFFFFF);
        ab.setGravity(Gravity.CENTER);
        ab.setText(shortName);
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(Ui.dp(ring), Ui.dp(ring), Gravity.CENTER);
        View circle = new View(hub);
        GradientDrawable o = new GradientDrawable();
        o.setShape(GradientDrawable.OVAL);
        o.setColor(0x33000000);
        circle.setBackground(o);
        f.addView(circle, cl);
        f.addView(ab, new FrameLayout.LayoutParams(Ui.dp(ring), Ui.dp(ring), Gravity.CENTER));
        if (logo != null && !logo.isEmpty()) {
            ImageView img = new ImageView(hub);
            img.setScaleType(ImageView.ScaleType.FIT_CENTER);
            f.addView(img, new FrameLayout.LayoutParams(Ui.dp(pic), Ui.dp(pic), Gravity.CENTER));
            hub.art.into(img, logo, Ui.dp(pic * 2));
            ab.setVisibility(View.INVISIBLE);
            img.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> ab.setVisibility(img.getDrawable() == null ? View.VISIBLE : View.INVISIBLE));
        }
        return f;
    }

    private View side(String name, String score, boolean won) {
        LinearLayout r = new LinearLayout(hub);
        r.setGravity(Gravity.CENTER_VERTICAL);
        TextView n = Ui.text(hub, 11.5f, won ? Ui.bold : Ui.semibold, PlayHub.INK);
        n.setEllipsize(TextUtils.TruncateAt.END);
        n.setText(name);
        r.addView(n, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView s = Ui.text(hub, 12.5f, Ui.heavy, PlayHub.INK);
        s.setText(score);
        r.addView(s, PlayHub.lp(-2, -2, 10, 0, 0, 0));
        return r;
    }

    private static int num(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** "● 7:33 - 1st" while on, "7:00 PM" (or "Sat 7:00 PM") before, the feed's own word after. */
    private String status(Sports.Game g) {
        if (g.live()) return "● " + g.clock;
        if (g.state.equals("post")) return g.clock.isEmpty() ? "FT" : g.clock;
        if (g.startMs <= 0) return g.clock;
        DateFormat t = android.text.format.DateFormat.getTimeFormat(hub);
        String time = t.format(new Date(g.startMs));
        Calendar c = Calendar.getInstance(), s = Calendar.getInstance();
        s.setTimeInMillis(g.startMs);
        if (c.get(Calendar.DAY_OF_YEAR) == s.get(Calendar.DAY_OF_YEAR) && c.get(Calendar.YEAR) == s.get(Calendar.YEAR)) return time;
        return new java.text.SimpleDateFormat("EEE", Locale.getDefault()).format(new Date(g.startMs)) + " " + time;
    }

    // ---- where it's on --------------------------------------------------------------------

    /** A game chosen: its own page, with where to watch it. */
    private void watch(Sports.Game g) {
        hub.push(new GamePage(hub, g).view());
    }
}
