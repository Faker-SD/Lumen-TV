package app.lumen.tv;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.Locale;

/**
 * TheSportsDB, free, for the few competitions ESPN does not carry (the owner, 2026-12-23: the Saudi Super Cup), as
 * the PC and the phone have it. A league's path is "tsdb/&lt;its id&gt;"; its days are read and given back in the shape
 * of ESPN's scoreboard, so the rest of Lumen reads them as any other league. TheSportsDB's public key; nothing about
 * the person is sent.
 */
final class TsdbScores {
    private TsdbScores() {
    }

    static final String PREFIX = "tsdb/";

    static boolean is(String path) {
        return path != null && path.startsWith(PREFIX);
    }

    /** {@code date}: yyyymmdd, or a range yyyymmdd-yyyymmdd (its first three days, for the free key's limit). */
    static String board(String path, String date) throws IOException {
        String id = path.substring(PREFIX.length());
        String[] ends = date.split("-");
        java.util.Calendar cal = java.util.Calendar.getInstance();
        try {
            cal.setTime(new java.text.SimpleDateFormat("yyyyMMdd", Locale.US).parse(ends[0]));
        } catch (java.text.ParseException e) {
            throw new IOException("a date it can't read");
        }
        int days = ends.length > 1 ? 3 : 1;
        JSONArray all = new JSONArray();
        java.text.SimpleDateFormat iso = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US);
        for (int k = 0; k < days; k++) {
            String body = PlayNet.text("https://www.thesportsdb.com/api/v1/json/123/eventsday.php?d=" + iso.format(cal.getTime()) + "&l=" + id, 1 << 20);
            try {
                JSONArray ev = asEspn(body).optJSONArray("events");
                for (int i = 0; ev != null && i < ev.length(); i++) all.put(ev.get(i));
            } catch (JSONException ignored) {
                // that day read as none
            }
            cal.add(java.util.Calendar.DAY_OF_YEAR, 1);
        }
        try {
            return new JSONObject().put("events", all).toString();
        } catch (JSONException e) {
            return "{\"events\":[]}";
        }
    }

    /** TheSportsDB's events as ESPN's: the two sides, their scores and badges, and before, on, over or off. */
    static JSONObject asEspn(String body) throws JSONException {
        JSONArray out = new JSONArray();
        JSONArray list = new JSONObject(body).optJSONArray("events");
        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject e = list.optJSONObject(i);
            if (e == null) continue;
            String home = e.optString("strHomeTeam", ""), away = e.optString("strAwayTeam", ""), ts = e.optString("strTimestamp", "");
            if (home.isEmpty() || away.isEmpty() || ts.isEmpty() || "null".equals(ts)) continue;
            String date = ts.endsWith("Z") || ts.contains("+") ? ts : ts + "Z";
            String st = e.isNull("strStatus") ? "" : e.optString("strStatus", "").trim(), up = st.toUpperCase(Locale.US);
            String hs = e.isNull("intHomeScore") ? "" : e.optString("intHomeScore", ""), as = e.isNull("intAwayScore") ? "" : e.optString("intAwayScore", "");
            boolean off = up.matches(".*(POSTPONED|CANCEL|ABANDON).*");
            boolean over = up.equals("FT") || up.equals("AET") || up.equals("PEN") || up.equals("AP") || up.equals("MATCH FINISHED") || up.equals("FINISHED");
            boolean before = !off && !over && (up.isEmpty() || up.equals("NS") || up.equals("NOT STARTED") || up.equals("TBD"));
            String state = off || over ? "post" : before ? "pre" : "in";
            String minute = e.isNull("strProgress") ? "" : e.optString("strProgress", "").trim();
            String detail = off ? "Postponed" : over ? (up.equals("PEN") || up.equals("AP") ? "FT (Pens)" : up.equals("AET") ? "AET" : "FT")
                    : before ? "" : minute.matches("\\d+") ? minute + "'" : st;
            int h = parse(hs), a = parse(as);
            JSONObject c = new JSONObject().put("id", e.optString("idEvent")).put("date", date)
                    .put("status", new JSONObject().put("type", new JSONObject().put("state", state).put("name", off ? "STATUS_POSTPONED" : "").put("shortDetail", detail)))
                    .put("competitors", new JSONArray()
                            .put(side("home", 1, home, before ? "" : hs, e.optString("strHomeTeamBadge", ""), over && h >= 0 && a >= 0 && h > a))
                            .put(side("away", 2, away, before ? "" : as, e.optString("strAwayTeamBadge", ""), over && h >= 0 && a >= 0 && a > h)));
            out.put(new JSONObject().put("id", e.optString("idEvent")).put("name", e.optString("strEvent", home + " vs " + away)).put("date", date)
                    .put("competitions", new JSONArray().put(c)));
        }
        return new JSONObject().put("events", out);
    }

    private static int parse(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (RuntimeException e) {
            return -1;
        }
    }

    private static JSONObject side(String where, int order, String name, String score, String badge, boolean won) throws JSONException {
        JSONObject team = new JSONObject().put("id", "tsdb:" + name).put("displayName", name).put("shortDisplayName", name).put("name", name);
        if (badge != null && badge.startsWith("http")) team.put("logo", badge);
        JSONObject s = new JSONObject().put("homeAway", where).put("order", order).put("winner", won).put("team", team);
        if (!score.isEmpty()) s.put("score", score);
        return s;
    }
}
