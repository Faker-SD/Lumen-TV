package app.lumen.tv;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * What a game's page shows under its picture (the owner, 2026-12-03, as the phone's): what happened, the
 * line-ups, the teams' numbers and the table, from ESPN's summary of the game (the same feed as the scores).
 */
final class MatchInfo {
    /** One moment: a goal ("goal", "pen", "own"), a card ("yellow", "red") or a change ("sub"). */
    static final class Ev {
        final String kind, minute, teamId, name, second;

        Ev(String kind, String minute, String teamId, String name, String second) {
            this.kind = kind;
            this.minute = minute;
            this.teamId = teamId;
            this.name = name;
            this.second = second;
        }
    }

    static final class Player {
        final String name, jersey, pos;
        final boolean starter;

        Player(String name, String jersey, String pos, boolean starter) {
            this.name = name;
            this.jersey = jersey;
            this.pos = pos;
            this.starter = starter;
        }
    }

    static final class Side {
        final String teamId, name, logo, formation;
        final List<Player> players = new ArrayList<>();
        /** The teams' numbers: label, value ("Possession", "58%"). */
        final List<String[]> stats = new ArrayList<>();

        Side(String teamId, String name, String logo, String formation) {
            this.teamId = teamId;
            this.name = name;
            this.logo = logo;
            this.formation = formation;
        }
    }

    static final class Row {
        final String teamId, team, logo, rank, played, diff, points;
        /** Won, drawn, lost; and the zone it's in (Champions League, relegation): its colour and its name. */
        String won = "", drawn = "", lost = "", zone = "";
        /** Basketball, hockey, baseball, American football: the win share and games behind; and the division it's in. */
        String pct = "", gb = "", group = "";
        int zoneColor;

        Row(String teamId, String team, String logo, String rank, String played, String diff, String points) {
            this.teamId = teamId;
            this.team = team;
            this.logo = logo;
            this.rank = rank;
            this.played = played;
            this.diff = diff;
            this.points = points;
        }
    }

    final List<Ev> events = new ArrayList<>();
    final List<Side> sides = new ArrayList<>();
    /** The two teams' numbers side by side: label, away's, home's. */
    final List<String[]> stats = new ArrayList<>();
    final List<Row> table = new ArrayList<>();
    /** NFL, NBA and the like: each side's leader by category ({teamId, category, name, value}). */
    final List<String[]> leaders = new ArrayList<>();
    String tableName = "", venue = "";

    private MatchInfo() { }

    /** ESPN's league path ("soccer/eng.1") for a game's competition; null when not one of ours. */
    static String path(Sports.Game g) {
        for (Sports.League l : Sports.LEAGUES) if (l.name.equals(g.league)) return l.path;
        return null;
    }

    /** The game's summary, read and sorted; null when ESPN has none. Off the main thread. */
    static MatchInfo of(Sports.Game g) {
        String p = path(g);
        String event = g.id.contains(":") ? g.id.substring(g.id.lastIndexOf(':') + 1) : g.id;
        // a game from the free score feed (TsdbScores) has no ESPN page: asking gave HTTP 400 (the owner's report)
        if (p == null || event.isEmpty() || TsdbScores.is(p)) return null;
        try {
            JSONObject root = new JSONObject(PlayNet.text("https://site.api.espn.com/apis/site/v2/sports/" + p + "/summary?event=" + event, 6 << 20));
            return parse(root, g);
        } catch (PlayNet.Failed e) {
            // ESPN has no page for this one (a golf round, a fight card): nothing to note
            if (e.code != 404) Trouble.caught("match info", e);
            return null;
        } catch (Exception e) {
            Trouble.caught("match info", e);
            return null;
        }
    }

    private static final java.util.regex.Pattern REPLACES = java.util.regex.Pattern.compile("([^.,]+?) replaces ([^.,]+?)(?:[.,]|$)");
    private static final java.util.regex.Pattern ASSIST = java.util.regex.Pattern.compile("Assisted by ([^.]+?)(?: with | following |\\.|$)");

    static MatchInfo parse(JSONObject root, Sports.Game g) {
        MatchInfo m = new MatchInfo();
        JSONArray kes = root.optJSONArray("keyEvents");
        for (int i = 0; kes != null && i < kes.length(); i++) {
            JSONObject e = kes.optJSONObject(i);
            if (e == null) continue;
            JSONObject ty = e.optJSONObject("type");
            String type = ((ty == null ? "" : ty.optString("text") + " " + ty.optString("type"))).toLowerCase(java.util.Locale.ROOT);
            String text = e.optString("text");
            JSONObject clock = e.optJSONObject("clock"), team = e.optJSONObject("team");
            String minute = clock == null ? "" : clock.optString("displayValue");
            String teamId = team == null ? "" : team.optString("id");
            List<String> who = new ArrayList<>();
            JSONArray ps = e.optJSONArray("participants");
            for (int k = 0; ps != null && k < ps.length(); k++) {
                JSONObject a = ps.optJSONObject(k) == null ? null : ps.optJSONObject(k).optJSONObject("athlete");
                if (a != null && !a.optString("displayName").isEmpty()) who.add(a.optString("displayName"));
            }
            boolean scoring = e.optBoolean("scoringPlay");
            String kind;
            if (type.contains("substitution")) kind = "sub";
            else if (type.contains("own")) kind = "own";
            else if (type.contains("penalty") && (type.contains("scored") || scoring)) kind = "pen";
            else if (type.contains("goal") || scoring) kind = "goal";
            else if (type.contains("red")) kind = "red";
            else if (type.contains("yellow")) kind = "yellow";
            else continue;
            if (type.contains("missed") || type.contains("saved")) continue;
            String name = who.isEmpty() ? "" : who.get(0), second = "";
            if (kind.equals("sub")) {
                java.util.regex.Matcher r = REPLACES.matcher(text);
                if (r.find()) {
                    name = r.group(1).trim().replaceFirst("^Substitution\\s*,?\\s*[^.]*\\.\\s*", "");
                    second = r.group(2).trim();
                } else if (who.size() > 1) second = who.get(1);
            } else if (kind.equals("goal") || kind.equals("pen")) {
                java.util.regex.Matcher a = ASSIST.matcher(text);
                if (a.find()) second = a.group(1).trim();
                else if (who.size() > 1) second = who.get(1);
                if (kind.equals("pen")) second = second.isEmpty() ? "pen" : "pen · " + second;
            } else if (kind.equals("own")) second = "og";
            if (name.isEmpty()) continue;
            m.events.add(new Ev(kind, minute, teamId, name, second));
        }
        // newest first
        java.util.Collections.reverse(m.events);
        JSONArray rosters = root.optJSONArray("rosters");
        for (int i = 0; rosters != null && i < rosters.length(); i++) {
            JSONObject r = rosters.optJSONObject(i);
            if (r == null) continue;
            JSONObject t = r.optJSONObject("team");
            if (t == null) continue;
            JSONArray logos = t.optJSONArray("logos");
            String logo = logos != null && logos.length() > 0 && logos.optJSONObject(0) != null ? logos.optJSONObject(0).optString("href") : "";
            Side s = new Side(t.optString("id"), t.optString("displayName"), logo, r.optString("formation"));
            JSONArray rs = r.optJSONArray("roster");
            for (int k = 0; rs != null && k < rs.length(); k++) {
                JSONObject p = rs.optJSONObject(k);
                if (p == null) continue;
                JSONObject a = p.optJSONObject("athlete"), pos = p.optJSONObject("position");
                if (a == null) continue;
                s.players.add(new Player(a.optString("displayName"), p.optString("jersey"), pos == null ? "" : pos.optString("abbreviation").toUpperCase(java.util.Locale.ROOT), p.optBoolean("starter")));
            }
            if (!s.players.isEmpty()) m.sides.add(s);
        }
        // the teams' numbers: ESPN gives each team's, away first or home first by its own order
        JSONObject box = root.optJSONObject("boxscore");
        JSONArray bt = box == null ? null : box.optJSONArray("teams");
        if (bt != null && bt.length() == 2) {
            List<java.util.LinkedHashMap<String, String>> two = new ArrayList<>();
            String[] ids = new String[2];
            for (int i = 0; i < 2; i++) {
                JSONObject t = bt.optJSONObject(i);
                java.util.LinkedHashMap<String, String> st = new java.util.LinkedHashMap<>();
                JSONArray ss = t == null ? null : t.optJSONArray("statistics");
                for (int k = 0; ss != null && k < ss.length(); k++) {
                    JSONObject s = ss.optJSONObject(k);
                    if (s == null) continue;
                    String label = s.optString("label", s.optString("name"));
                    if (!label.isEmpty() && !s.optString("displayValue").isEmpty()) st.put(label, s.optString("displayValue"));
                }
                two.add(st);
                JSONObject team = t == null ? null : t.optJSONObject("team");
                ids[i] = team == null ? "" : team.optString("id");
            }
            int away = ids[1].equals(g.awayId) ? 1 : 0, home = 1 - away;
            for (java.util.Map.Entry<String, String> e : two.get(away).entrySet()) {
                String h = two.get(home).get(e.getKey());
                if (h != null) m.stats.add(new String[]{e.getKey(), e.getValue(), h});
            }
        }
        // the table: the group with one of the two sides
        List<JSONObject> groups = new ArrayList<>();
        walk(root.opt("standings"), groups);
        // both sides' groups, each team's division when they're in two (the owner, 2026-12-21: the NBA table showed
        // one side's division only, the other team missing)
        // every group kept (a division each, in the NBA): the board keeps one copy per league, and a game in other
        // divisions showed the first game's (the owner, 2026-12-21); tableFor picks this game's
        List<JSONObject> picked = groups;
        for (JSONObject group : picked) {
            String gname = group.optString("header", group.optString("name"));
            if (m.tableName.isEmpty()) m.tableName = gname;
            JSONArray es = group.optJSONObject("standings").optJSONArray("entries");
            for (int k = 0; es != null && k < es.length(); k++) {
                JSONObject e = es.optJSONObject(k);
                if (e == null) continue;
                java.util.Map<String, String> st = new java.util.HashMap<>();
                JSONArray ss = e.optJSONArray("stats");
                for (int j = 0; ss != null && j < ss.length(); j++) {
                    JSONObject s = ss.optJSONObject(j);
                    if (s != null) st.put(s.optString("name"), s.optString("displayValue"));
                }
                String logo = bestLogo(e.optJSONArray("logo"));
                Object team = e.opt("team");
                String name = team instanceof JSONObject ? ((JSONObject) team).optString("displayName") : String.valueOf(team);
                String rank = st.containsKey("rank") && !st.get("rank").isEmpty() ? st.get("rank") : String.valueOf(k + 1);
                Row row = new Row(e.optString("id"), name, logo, rank, val(st, "gamesPlayed"), val(st, "pointDifferential"), val(st, "points"));
                row.won = val(st, "wins");
                row.drawn = val(st, "ties");
                row.lost = val(st, "losses");
                row.pct = val(st, "winPercent");
                row.gb = val(st, "gamesBehind");
                row.group = gname;
                // the zone the place is in, as the league colours it (the owner, 2026-12-05)
                JSONObject note = e.optJSONObject("note");
                if (note != null) {
                    row.zone = note.optString("description");
                    try {
                        String c = note.optString("color");
                        if (!c.isEmpty()) row.zoneColor = android.graphics.Color.parseColor(c.startsWith("#") ? c : "#" + c);
                    } catch (IllegalArgumentException ignored) {
                        // no colour
                    }
                }
                m.table.add(row);
            }
        }
        JSONObject gi = root.optJSONObject("gameInfo");
        JSONObject venue = gi == null ? null : gi.optJSONObject("venue");
        if (venue != null) m.venue = venue.optString("fullName");
        // the game's leaders (passing, rushing, receiving yards; points, rebounds, assists), each side's first
        JSONArray lt = root.optJSONArray("leaders");
        for (int i = 0; lt != null && i < lt.length(); i++) {
            JSONObject side = lt.optJSONObject(i);
            if (side == null) continue;
            JSONObject team = side.optJSONObject("team");
            String teamId = team == null ? "" : team.optString("id");
            JSONArray cats = side.optJSONArray("leaders");
            for (int k = 0; cats != null && k < cats.length(); k++) {
                JSONObject c = cats.optJSONObject(k);
                JSONArray top = c == null ? null : c.optJSONArray("leaders");
                JSONObject first = top == null || top.length() == 0 ? null : top.optJSONObject(0);
                JSONObject ath = first == null ? null : first.optJSONObject("athlete");
                if (ath == null) continue;
                m.leaders.add(new String[]{teamId, c.optString("displayName", c.optString("name")), ath.optString("displayName"), first.optString("displayValue")});
            }
        }
        beats(root, m);
        return m;
    }

    /**
     * Soccer: each side's goals, shots and corners through the game from ESPN's commentary, for the momentum
     * chart (the owner, 2026-12-21: soccer shows momentum, not game leaders), as Lumen for Windows draws it.
     */
    private static void beats(JSONObject root, MatchInfo m) {
        java.util.Map<String, Boolean> away = new java.util.HashMap<>();
        JSONObject header = root.optJSONObject("header");
        JSONArray comps = header == null ? null : header.optJSONArray("competitions");
        JSONObject comp = comps == null ? null : comps.optJSONObject(0);
        JSONArray cs = comp == null ? null : comp.optJSONArray("competitors");
        for (int i = 0; cs != null && i < cs.length(); i++) {
            JSONObject c = cs.optJSONObject(i);
            JSONObject t = c == null ? null : c.optJSONObject("team");
            if (t != null) away.put(t.optString("displayName"), "away".equals(c.optString("homeAway")));
        }
        JSONArray com = root.optJSONArray("commentary");
        for (int i = 0; com != null && i < com.length(); i++) {
            JSONObject c = com.optJSONObject(i);
            JSONObject play = c == null ? null : c.optJSONObject("play");
            if (play == null) continue;
            JSONObject ty = play.optJSONObject("type"), team = play.optJSONObject("team"), clock = play.optJSONObject("clock");
            String kind = ty == null ? "" : ty.optString("type");
            double w;
            switch (kind) {
                case "goal":
                case "penalty---scored":
                    w = 4;
                    break;
                case "shot-on-target":
                    w = 3;
                    break;
                case "shot-off-target":
                case "shot-blocked":
                case "shot-hit-woodwork":
                    w = 2;
                    break;
                case "corner-awarded":
                    w = 1;
                    break;
                default:
                    continue;
            }
            Boolean a = team == null ? null : away.get(team.optString("displayName"));
            JSONObject time = c.optJSONObject("time");
            double sec = clock != null && clock.has("value") ? clock.optDouble("value", -1) : time != null ? time.optDouble("value", -1) : -1;
            if (a == null || sec < 0) continue;
            m.beats.add(new double[]{sec / 60.0, a ? w : -w});
        }
    }

    /** Soccer's beats for momentum: {minute, weight}, away's weight above nothing, home's below. */
    final List<double[]> beats = new ArrayList<>();

    /** The curve from -1 (home pressing) to 1 (away pressing), a point each half minute from kickoff to {@code end}. */
    static float[] momentum(List<double[]> beats, double end) {
        int n = (int) Math.ceil(end / 0.5) + 1;
        float[] out = new float[n];
        double top = 0;
        for (int i = 0; i < n; i++) {
            double t = i * 0.5, v = 0;
            for (double[] b : beats) {
                double d = (t - b[0]) / 2.5;
                if (Math.abs(d) > 3) continue;
                v += Math.exp(-d * d / 2) * b[1];
            }
            out[i] = (float) v;
            top = Math.max(top, Math.abs(v));
        }
        if (top > 0) for (int i = 0; i < n; i++) out[i] /= top;
        return out;
    }

    /** The table's groups with one of {@code g}'s sides in them (each team's division), else the first group. */
    List<Row> tableFor(Sports.Game g) {
        java.util.LinkedHashSet<String> want = new java.util.LinkedHashSet<>();
        for (Row r : table) if (r.teamId.equals(g.homeId) || r.teamId.equals(g.awayId)) want.add(r.group);
        if (want.isEmpty() && !table.isEmpty()) want.add(table.get(0).group);
        List<Row> out = new ArrayList<>();
        for (Row r : table) if (want.contains(r.group)) out.add(r);
        return out;
    }

    /** The largest of a team's crests, at ESPN's full size, not a small resized one (the owner, 2026-12-21: the
     *  table's crests looked pixelated). */
    static String bestLogo(JSONArray logos) {
        String best = "";
        int most = -1;
        for (int i = 0; logos != null && i < logos.length(); i++) {
            JSONObject l = logos.optJSONObject(i);
            if (l == null || l.optString("href").isEmpty()) continue;
            JSONArray rel = l.optJSONArray("rel");
            boolean dark = rel != null && rel.toString().contains("dark");
            int w = l.optInt("width", 0) - (dark ? 1 : 0);
            if (w > most) {
                most = w;
                best = l.optString("href");
            }
        }
        java.util.regex.Matcher c = java.util.regex.Pattern.compile("combiner/i\\?img=([^&]+)").matcher(best);
        if (c.find()) best = "https://a.espncdn.com" + android.net.Uri.decode(c.group(1));
        return best;
    }

    private static String val(java.util.Map<String, String> m, String k) {
        String v = m.get(k);
        return v == null ? "" : v;
    }

    private static void walk(Object o, List<JSONObject> out) {
        if (!(o instanceof JSONObject)) return;
        JSONObject m = (JSONObject) o;
        JSONObject st = m.optJSONObject("standings");
        if (st != null && st.optJSONArray("entries") != null && st.optJSONArray("entries").length() > 0) out.add(m);
        for (String k : new String[]{"groups", "children"}) {
            JSONArray a = m.optJSONArray(k);
            for (int i = 0; a != null && i < a.length(); i++) walk(a.opt(i), out);
        }
    }
}
