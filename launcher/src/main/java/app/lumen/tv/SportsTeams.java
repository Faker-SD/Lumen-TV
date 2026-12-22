package app.lumen.tv;

import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Sports on the TV as on the phone (owner, 2026-12-01): teams and competitions found by name, a team's page
 * (Follow, its next games, its last results, its table) and a competition's page (its table, or its ties when
 * it's a cup), all from ESPN's public pages Sports already reads.
 */
final class SportsTeams {
    private SportsTeams() { }

    private static final String SITE = "https://site.api.espn.com/apis/site/v2/sports/";

    /** A team as ESPN's search names it. */
    static final class Team {
        final String id, name, logo, path, league;

        Team(String id, String name, String logo, String path, String league) {
            this.id = id;
            this.name = name;
            this.logo = logo;
            this.path = path;
            this.league = league;
        }
    }

    /** Teams by name (off the main thread). */
    static List<Team> findTeams(String q) {
        List<Team> out = new ArrayList<>();
        if (q.trim().length() < 2) return out;
        try {
            String body = PlayNet.text("https://site.web.api.espn.com/apis/search/v2?limit=12&type=team&query="
                    + java.net.URLEncoder.encode(q.trim(), "UTF-8"), 2 << 20);
            JSONArray rs = new JSONObject(body).optJSONArray("results");
            for (int i = 0; rs != null && i < rs.length(); i++) {
                JSONObject g = rs.optJSONObject(i);
                JSONArray xs = g == null ? null : g.optJSONArray("contents") != null ? g.optJSONArray("contents") : g.optJSONArray("items");
                for (int k = 0; xs != null && k < xs.length(); k++) {
                    JSONObject x = xs.optJSONObject(k);
                    if (x == null || !"team".equals(x.optString("type"))) continue;
                    java.util.regex.Matcher m = java.util.regex.Pattern.compile("t:(\\d+)").matcher(x.optString("uid"));
                    if (!m.find()) continue;
                    JSONObject img = x.optJSONObject("image");
                    out.add(new Team(m.group(1), x.optString("displayName"), img == null ? "" : img.optString("default"),
                            x.optString("sport") + "/" + x.optString("defaultLeagueSlug"), x.optString("subtitle")));
                }
            }
        } catch (Exception e) {
            Trouble.caught("team search", e);
        }
        return out;
    }

    /** Competitions by name. */
    static List<Sports.League> findLeagues(String q) {
        List<Sports.League> out = new ArrayList<>();
        String n = Sports.norm(q);
        if (n.length() < 2) return out;
        for (Sports.League l : Sports.LEAGUES) if (Sports.norm(l.name).contains(n) && !out.contains(l)) out.add(l);
        return out;
    }

    static Sports.League league(String path, String name) {
        for (Sports.League l : Sports.LEAGUES) if (l.path.equals(path)) return l;
        String kind = path.split("/")[0], sport = kind;
        for (Sports.League x : Sports.LEAGUES) if (x.path.startsWith(kind + "/")) sport = x.sport;
        return new Sports.League(path, name == null || name.isEmpty() ? path.substring(path.indexOf('/') + 1).toUpperCase(Locale.ROOT) : name, sport);
    }

    /** A team or competition row: its badge whole (not cropped), its name and a line under it. */
    static View row(PlayHub hub, String title, String sub, String logo, Runnable click) {
        View r = hub.listRow(title, sub, "", click);
        ImageView img = new ImageView(hub);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        ((LinearLayout) r).removeViewAt(0);
        ((LinearLayout) r).addView(img, 0, PlayHub.lp(Ui.dp(40), Ui.dp(40), 0, 0, 16, 0));
        hub.art.into(img, logo == null ? "" : logo, Ui.dp(40));
        return r;
    }

    // ---- a team's page -----------------------------------------------------------------------------

    static View teamPage(final PlayHub hub, final Team t) {
        ScrollView sv = hub.scroller();
        final LinearLayout col = hub.column(sv);
        LinearLayout top = new LinearLayout(hub);
        top.setGravity(Gravity.CENTER_VERTICAL);
        ImageView badge = new ImageView(hub);
        badge.setScaleType(ImageView.ScaleType.FIT_CENTER);
        top.addView(badge, new LinearLayout.LayoutParams(Ui.dp(72), Ui.dp(72)));
        hub.art.into(badge, t.logo, Ui.dp(72));
        LinearLayout names = new LinearLayout(hub);
        names.setOrientation(LinearLayout.VERTICAL);
        TextView n = Ui.text(hub, 26, Ui.heavy, PlayHub.INK);
        n.setText(t.name);
        names.addView(n);
        final Sports.League l = league(t.path, t.league);
        TextView sub = Ui.text(hub, 13, Ui.regular, PlayHub.SOFT);
        sub.setText(t.league.isEmpty() ? l.name : t.league);
        names.addView(sub);
        top.addView(names, PlayHub.lp(0, -2, 18, 0, 0, 0));
        ((LinearLayout.LayoutParams) names.getLayoutParams()).weight = 1f;
        col.addView(top, PlayHub.lp(-1, -2, 0, 0, 0, 16));

        LinearLayout buttons = new LinearLayout(hub);
        final TextView[] follow = new TextView[1];
        follow[0] = hub.button(followText(hub, t.id), true, () -> {
            boolean on = !Teams.follows(hub, t.id);
            Teams.follow(hub, t.id, t.name, t.logo, t.path, on);
            follow[0].setText(followText(hub, t.id));
            hub.toast(hub.getString(on ? R.string.team_followed : R.string.team_unfollowed, t.name));
        });
        buttons.addView(follow[0]);
        buttons.addView(hub.button(hub.getString(R.string.team_table), false, () -> hub.push(leaguePage(hub, l))));
        col.addView(buttons, PlayHub.lp(-1, -2, 0, 0, 0, 8));

        final LinearLayout list = new LinearLayout(hub);
        list.setOrientation(LinearLayout.VERTICAL);
        col.addView(list);
        hub.working(hub.getString(R.string.find_looking));
        hub.net.execute(() -> {
            final List<Sports.Game> past = new ArrayList<>(), coming = new ArrayList<>();
            List<String> seen = new ArrayList<>();
            long now = System.currentTimeMillis();
            for (String fx : new String[]{"?fixture=true", ""}) {
                try {
                    String body = PlayNet.text(SITE + t.path + "/teams/" + t.id + "/schedule" + fx, 8 << 20);
                    for (Sports.Game g : Sports.parse(l, body)) {
                        if (seen.contains(g.id)) continue;
                        seen.add(g.id);
                        if (g.state.equals("post")) past.add(g);
                        else if (g.startMs > now - 4 * 3600_000L) coming.add(g);
                    }
                } catch (Exception e) {
                    Trouble.caught("team schedule", e);
                }
            }
            java.util.Collections.sort(coming, (a, b) -> Long.compare(a.startMs, b.startMs));
            java.util.Collections.sort(past, (a, b) -> Long.compare(b.startMs, a.startMs));
            hub.main.post(() -> {
                if (hub.isDestroyed()) return;
                hub.done();
                if (!coming.isEmpty()) {
                    hub.section(list, hub.getString(R.string.team_next));
                    for (int i = 0; i < Math.min(12, coming.size()); i++) list.addView(gameRow(hub, coming.get(i), t.id));
                }
                if (!past.isEmpty()) {
                    hub.section(list, hub.getString(R.string.team_last));
                    for (int i = 0; i < Math.min(10, past.size()); i++) list.addView(gameRow(hub, past.get(i), t.id));
                }
                if (coming.isEmpty() && past.isEmpty()) {
                    TextView e = Ui.text(hub, 13, Ui.regular, PlayHub.SOFT);
                    e.setText(R.string.team_no_games);
                    list.addView(e, PlayHub.lp(-1, -2, 4, 20, 0, 0));
                }
            });
        });
        sv.post(follow[0]::requestFocus);
        return sv;
    }

    private static String followText(PlayHub hub, String id) {
        return hub.getString(Teams.follows(hub, id) ? R.string.team_following : R.string.team_follow);
    }

    /** One game: the other side's badge, both names, and the score or the day and time. */
    private static View gameRow(final PlayHub hub, final Sports.Game g, String us) {
        String when;
        if (g.live()) when = "● " + g.clock;
        else if (g.state.equals("post")) when = g.away + " " + g.awayScore + " – " + g.homeScore + " " + g.home;
        else when = new java.text.SimpleDateFormat("EEE d MMM, HH:mm", Locale.getDefault()).format(new java.util.Date(g.startMs));
        String other = g.homeId.equals(us) ? g.awayLogo : g.homeLogo;
        return row(hub, g.away + "  v  " + g.home, g.league + "  ·  " + when, other, () -> hub.push(new GamePage(hub, g).view()));
    }

    // ---- a competition's page: its table, or its ties ----------------------------------------------

    private static final class Line {
        String id = "", name = "", logo = "", color = "";
        final java.util.Map<String, String> st = new java.util.HashMap<>();
    }

    static View leaguePage(final PlayHub hub, final Sports.League l) {
        ScrollView sv = hub.scroller();
        final LinearLayout col = hub.column(sv);
        LinearLayout top = new LinearLayout(hub);
        top.setGravity(Gravity.CENTER_VERTICAL);
        ImageView badge = new ImageView(hub);
        badge.setScaleType(ImageView.ScaleType.FIT_CENTER);
        top.addView(badge, new LinearLayout.LayoutParams(Ui.dp(56), Ui.dp(56)));
        String logo = Sports.LEAGUE_LOGOS.get(l.name);
        hub.art.into(badge, logo == null ? "" : logo, Ui.dp(56));
        TextView n = Ui.text(hub, 26, Ui.heavy, PlayHub.INK);
        n.setText(l.name);
        top.addView(n, PlayHub.lp(-2, -2, 16, 0, 0, 0));
        col.addView(top, PlayHub.lp(-1, -2, 0, 0, 0, 14));
        final LinearLayout body = new LinearLayout(hub);
        body.setOrientation(LinearLayout.VERTICAL);
        col.addView(body);
        hub.working(hub.getString(R.string.find_looking));
        hub.net.execute(() -> {
            final java.util.LinkedHashMap<String, List<Line>> groups = new java.util.LinkedHashMap<>();
            try {
                JSONObject root = new JSONObject(PlayNet.text("https://site.api.espn.com/apis/v2/sports/" + l.path + "/standings", 8 << 20));
                if (root.optJSONObject("standings") != null) read(root, l.name, groups);
                JSONArray ch = root.optJSONArray("children");
                for (int i = 0; ch != null && i < ch.length(); i++) {
                    JSONObject c = ch.optJSONObject(i);
                    if (c != null) read(c, c.optString("name"), groups);
                }
            } catch (Exception e) {
                Trouble.caught("standings", e);
            }
            // the games: three weeks back and three ahead (a cup's ties, a league's next round)
            final List<Sports.Game> games = new ArrayList<>();
            List<String> seen = new ArrayList<>();
            Calendar c = Calendar.getInstance();
            for (int w = -3; w < 3; w++) {
                Calendar a = (Calendar) c.clone();
                a.add(Calendar.DAY_OF_YEAR, w * 7);
                Calendar b = (Calendar) a.clone();
                b.add(Calendar.DAY_OF_YEAR, 6);
                try {
                    String bd = PlayNet.text(SITE + l.path + "/scoreboard?limit=300&dates=" + day(a) + "-" + day(b), 8 << 20);
                    for (Sports.Game g : Sports.parse(l, bd)) if (!seen.contains(g.id)) {
                        seen.add(g.id);
                        games.add(g);
                    }
                } catch (Exception e) {
                    Trouble.caught("league games", e);
                }
            }
            java.util.Collections.sort(games, (x, y) -> Long.compare(x.startMs, y.startMs));
            hub.main.post(() -> {
                if (hub.isDestroyed()) return;
                hub.done();
                long now = System.currentTimeMillis();
                List<Sports.Game> next = new ArrayList<>(), last = new ArrayList<>();
                for (Sports.Game g : games) {
                    if (!g.state.equals("post") && g.startMs > now - 4 * 3600_000L) next.add(g);
                    else last.add(0, g);
                }
                if (!groups.isEmpty()) {
                    for (java.util.Map.Entry<String, List<Line>> e : groups.entrySet()) table(hub, body, l, groups.size() > 1 ? e.getKey() : null, e.getValue());
                } else {
                    // a cup: its ties, to come first, then the last ones played
                    hub.section(body, hub.getString(R.string.league_knockout));
                    if (next.isEmpty() && last.isEmpty()) {
                        TextView t = Ui.text(hub, 13, Ui.regular, PlayHub.SOFT);
                        t.setText(R.string.league_no_ties);
                        body.addView(t, PlayHub.lp(-1, -2, 4, 0, 0, 0));
                    }
                    ties(hub, body, next.isEmpty() ? last : next);
                }
                if (!groups.isEmpty() && !next.isEmpty()) {
                    hub.section(body, hub.getString(R.string.team_next));
                    for (int i = 0; i < Math.min(10, next.size()); i++) body.addView(gameRow(hub, next.get(i), ""));
                }
                if (!last.isEmpty() && (!groups.isEmpty() || !next.isEmpty())) {
                    hub.section(body, hub.getString(R.string.team_last));
                    for (int i = 0; i < Math.min(10, last.size()); i++) body.addView(gameRow(hub, last.get(i), ""));
                }
                View f = PlayHub.firstFocusable(body);
                if (f != null) f.requestFocus();
            });
        });
        return sv;
    }

    interface Still {
        boolean on();
    }

    /**
     * A competition's standings as they are now, into {@code into}: Tables shows each one's table whether or not it
     * plays today (the owner, 2026-12-21). {@code still} says whether it's still wanted when the reply comes.
     */
    static void standingsInto(final PlayHub hub, final LinearLayout into, final Sports.League l, final Still still) {
        TextView wait = Ui.text(hub, 12, Ui.regular, PlayHub.SOFT);
        wait.setText(R.string.play_loading);
        into.addView(wait, PlayHub.lp(-1, -2, 4, 6, 0, 0));
        hub.net.execute(() -> {
            final java.util.LinkedHashMap<String, List<Line>> groups = new java.util.LinkedHashMap<>();
            try {
                JSONObject root = new JSONObject(PlayNet.text("https://site.api.espn.com/apis/v2/sports/" + l.path + "/standings", 8 << 20));
                if (root.optJSONObject("standings") != null) read(root, l.name, groups);
                JSONArray ch = root.optJSONArray("children");
                for (int i = 0; ch != null && i < ch.length(); i++) {
                    JSONObject c = ch.optJSONObject(i);
                    if (c != null) read(c, c.optString("name"), groups);
                }
            } catch (Exception e) {
                Trouble.caught("standings", e);
            }
            hub.main.post(() -> {
                if (hub.isDestroyed() || !still.on()) return;
                into.removeView(wait);
                if (groups.isEmpty()) {
                    TextView t = Ui.text(hub, 12, Ui.regular, PlayHub.SOFT);
                    t.setText(R.string.league_no_table);
                    into.addView(t, PlayHub.lp(-1, -2, 4, 6, 0, 0));
                    return;
                }
                for (java.util.Map.Entry<String, List<Line>> e : groups.entrySet()) table(hub, into, l, groups.size() > 1 ? e.getKey() : null, e.getValue());
            });
        });
    }

    private static String day(Calendar c) {
        return String.format(Locale.ROOT, "%04d%02d%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    private static void read(JSONObject g, String name, java.util.Map<String, List<Line>> into) {
        JSONObject st = g.optJSONObject("standings");
        JSONArray es = st == null ? null : st.optJSONArray("entries");
        List<Line> rows = new ArrayList<>();
        for (int i = 0; es != null && i < es.length(); i++) {
            JSONObject e = es.optJSONObject(i);
            if (e == null) continue;
            JSONObject t = e.optJSONObject("team");
            if (t == null) continue;
            Line r = new Line();
            r.id = t.optString("id");
            r.name = t.optString("shortDisplayName", t.optString("displayName"));
            JSONArray logos = t.optJSONArray("logos");
            if (logos != null && logos.optJSONObject(0) != null) r.logo = logos.optJSONObject(0).optString("href");
            JSONObject note = e.optJSONObject("note");
            if (note != null) r.color = note.optString("color");
            JSONArray ss = e.optJSONArray("stats");
            for (int k = 0; ss != null && k < ss.length(); k++) {
                JSONObject s = ss.optJSONObject(k);
                if (s != null) r.st.put(s.optString("name"), s.optString("displayValue", s.optString("value")));
            }
            rows.add(r);
        }
        if (rows.isEmpty()) return;
        java.util.Collections.sort(rows, (a, b) -> Integer.compare(num(a.st.get("rank")), num(b.st.get("rank"))));
        into.put(name == null || name.isEmpty() ? String.valueOf(into.size() + 1) : name, rows);
    }

    private static int num(String s) {
        try {
            return s == null ? 999 : (int) Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return 999;
        }
    }

    /** A table: position, badge, team, then the columns its sport counts by; OK on a team opens its page. */
    private static void table(final PlayHub hub, LinearLayout into, final Sports.League l, String title, List<Line> rows) {
        if (title != null) hub.section(into, title);
        boolean soccer = false;
        for (Line r : rows) if (r.st.containsKey("points")) soccer = true;
        final String[] cols = soccer ? new String[]{"PL", "W", "D", "L", "GD", "PTS"} : new String[]{"GP", "W", "L", "PCT", "GB"};
        into.addView(line(hub, "#", hub.getString(R.string.board_team), "", cols, null, true, null));
        for (int i = 0; i < rows.size(); i++) {
            final Line r = rows.get(i);
            String[] vals = new String[cols.length];
            for (int k = 0; k < cols.length; k++) vals[k] = val(r, cols[k]);
            String pos = r.st.containsKey("rank") ? String.valueOf(num(r.st.get("rank"))) : String.valueOf(i + 1);
            into.addView(line(hub, pos, r.name, r.logo, vals, r.color, false,
                    () -> hub.push(teamPage(hub, new Team(r.id, r.name, r.logo, l.path, l.name)))));
        }
    }

    private static String val(Line r, String k) {
        java.util.Map<String, String> s = r.st;
        switch (k) {
            case "PL":
            case "GP": return orEmpty(s.get("gamesPlayed"));
            case "W": return orEmpty(s.get("wins"));
            case "D": return orEmpty(s.get("ties"));
            case "L": return orEmpty(s.get("losses"));
            case "GD": return orEmpty(s.get("pointDifferential"));
            case "PTS": return orEmpty(s.get("points"));
            case "PCT": return orEmpty(s.get("winPercent"));
            case "GB": return orEmpty(s.get("gamesBehind"));
            default: return "";
        }
    }

    private static String orEmpty(String s) {
        return s == null ? "" : s;
    }

    private static View line(PlayHub hub, String pos, String name, String logo, String[] vals, String color, boolean head, Runnable click) {
        LinearLayout r = new LinearLayout(hub);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Ui.dp(10), Ui.dp(head ? 4 : 7), Ui.dp(10), Ui.dp(head ? 4 : 7));
        int ink = head ? PlayHub.SOFT : PlayHub.INK;
        // the position, with the competition's mark (Champions League places, relegation…) beside it
        View mark = new View(hub);
        int mc = 0;
        try {
            if (color != null && !color.isEmpty()) mc = 0xFF000000 | Integer.parseInt(color.replace("#", ""), 16);
        } catch (NumberFormatException ignored) {
        }
        mark.setBackground(PlayHub.pill(mc, 2));
        r.addView(mark, PlayHub.lp(Ui.dp(4), Ui.dp(20), 0, 0, 8, 0));
        TextView p = Ui.text(hub, 13, Ui.bold, ink);
        p.setText(pos);
        p.setGravity(Gravity.CENTER);
        r.addView(p, new LinearLayout.LayoutParams(Ui.dp(30), -2));
        ImageView b = new ImageView(hub);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        r.addView(b, PlayHub.lp(Ui.dp(head ? 0 : 26), Ui.dp(26), 8, 0, 12, 0));
        if (!head) hub.art.into(b, logo, Ui.dp(26));
        TextView t = Ui.text(hub, 14, head ? Ui.bold : Ui.semibold, ink);
        t.setText(name);
        t.setSingleLine(true);
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        for (int i = 0; i < vals.length; i++) {
            TextView v = Ui.text(hub, 13.5f, head || i == vals.length - 1 ? Ui.bold : Ui.regular, ink);
            v.setText(vals[i]);
            v.setGravity(Gravity.CENTER);
            r.addView(v, new LinearLayout.LayoutParams(Ui.dp(52), -2));
        }
        if (click != null) hub.focusable(r, click);
        r.setLayoutParams(PlayHub.lp(-1, -2, 0, 0, 0, 2));
        return r;
    }

    /** A cup's ties: four a row, each its two badges and short names, the day or the score. */
    private static void ties(final PlayHub hub, LinearLayout into, List<Sports.Game> gs) {
        LinearLayout row = null;
        int n = Math.min(24, gs.size());
        for (int i = 0; i < n; i++) {
            if (i % 4 == 0) {
                row = new LinearLayout(hub);
                into.addView(row, PlayHub.lp(-1, -2, 0, 0, 0, 10));
            }
            final Sports.Game g = gs.get(i);
            LinearLayout box = new LinearLayout(hub);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setGravity(Gravity.CENTER_HORIZONTAL);
            box.setPadding(Ui.dp(8), Ui.dp(12), Ui.dp(8), Ui.dp(12));
            LinearLayout badges = new LinearLayout(hub);
            badges.setGravity(Gravity.CENTER);
            for (String lg : new String[]{g.awayLogo, g.homeLogo}) {
                ImageView im = new ImageView(hub);
                im.setScaleType(ImageView.ScaleType.FIT_CENTER);
                badges.addView(im, PlayHub.lp(Ui.dp(34), Ui.dp(34), 10, 0, 10, 0));
                hub.art.into(im, lg, Ui.dp(34));
            }
            box.addView(badges);
            TextView names = Ui.text(hub, 13, Ui.bold, PlayHub.INK);
            names.setText(shortOf(g.awayShort, g.away) + "   " + shortOf(g.homeShort, g.home));
            names.setGravity(Gravity.CENTER);
            box.addView(names, PlayHub.lp(-1, -2, 0, 6, 0, 0));
            TextView when = Ui.text(hub, 12, Ui.regular, PlayHub.SOFT);
            when.setGravity(Gravity.CENTER);
            when.setText(g.state.equals("pre") ? new java.text.SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(new java.util.Date(g.startMs))
                    : g.live() ? "● " + g.awayScore + " – " + g.homeScore : g.awayScore + " – " + g.homeScore);
            box.addView(when, PlayHub.lp(-1, -2, 0, 2, 0, 0));
            hub.focusable(box, () -> hub.push(new GamePage(hub, g).view()));
            box.setBackground(PlayHub.pill(0x1FFFFFFF, 14));
            final LinearLayout bx = box;
            box.setOnFocusChangeListener((v, has) -> bx.setBackground(PlayHub.pill(has ? 0x4DFFFFFF : 0x1FFFFFFF, 14)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            lp.rightMargin = Ui.dp(10);
            row.addView(box, lp);
        }
        if (row != null) for (int k = n % 4; k != 0 && k < 4; k++) row.addView(new View(hub), new LinearLayout.LayoutParams(0, 1, 1f));
    }

    private static String shortOf(String s, String full) {
        if (s != null && !s.isEmpty()) return s;
        return full.length() > 3 ? full.substring(0, 3).toUpperCase(Locale.ROOT) : full;
    }
}
