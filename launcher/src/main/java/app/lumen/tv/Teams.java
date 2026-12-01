package app.lumen.tv;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The teams followed on the phone (Lumen sync brings them), and each one's next game, from ESPN's team
 * schedule (fixture=true: the games to come) in the competitions the phone found it plays in.
 */
final class Teams {
    private static final String TEAMS = "ph_teams", PATHS = "ph_team_paths";
    private static final Map<String, Sports.Game> NEXT = new ConcurrentHashMap<>();
    private static volatile long readAt;
    private static volatile boolean reading;

    private Teams() { }

    /**
     * The account's sports part and the TV's followed teams, put together: a team followed or let go on
     * either side since the last sync wins (Follow is on the TV too now, owner 2026-12-01). The result goes
     * back into {@code sports} for the account, and its base into {@code bases}.
     */
    static void merge(Context c, JSONObject sports, boolean there, Map<String, String> bases) {
        android.content.SharedPreferences p = Prefs.of(c);
        java.util.Set<String> mine = entries(c);
        java.util.Set<String> theirs = Sync3.strings(sports.opt("sports_teams"));
        java.util.Set<String> base = Sync3.baseSet(c, "teams");
        // before the first sync that keeps a base, the TV's copy is the phone's own: the account's wins
        if (base == null) base = mine;
        java.util.Set<String> out = there ? Sync3.set(base, mine, theirs) : mine;
        JSONObject pm = obj(p.getString(PATHS, "{}")), pt = obj(sports.optString("team_paths", "{}")), paths = new JSONObject();
        for (String e : out) {
            String id = e.split("\t")[0];
            Object v = mine.contains(e) && !theirs.contains(e) ? pm.opt(id) : pt.opt(id);
            if (v == null) v = pm.opt(id) != null ? pm.opt(id) : pt.opt(id);
            try {
                if (v != null) paths.put(id, v);
            } catch (JSONException ignored) {
            }
        }
        String now = Sync3.array(out).toString();
        if (!now.equals(p.getString(TEAMS, "")) || !paths.toString().equals(p.getString(PATHS, ""))) {
            p.edit().putString(TEAMS, now).putString(PATHS, paths.toString()).apply();
            readAt = 0;
        }
        try {
            sports.put("sports_teams", Sync3.array(out));
            sports.put("team_paths", paths.toString());
        } catch (JSONException ignored) {
        }
        bases.put("teams", now);
    }

    private static JSONObject obj(String s) {
        try {
            return new JSONObject(s == null || s.isEmpty() ? "{}" : s);
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    /** The followed teams as the phone keeps them: "id\tname\tlogo". */
    private static java.util.Set<String> entries(Context c) {
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        try {
            JSONArray a = new JSONArray(Prefs.of(c).getString(TEAMS, "[]"));
            for (int i = 0; i < a.length(); i++) if (!a.optString(i).isEmpty()) out.add(a.optString(i));
        } catch (JSONException ignored) {
        }
        return out;
    }

    static boolean follows(Context c, String id) {
        return ids(c).contains(id);
    }

    /** Follow or let go of a team on the TV; the next sync takes it to the phone. */
    static void follow(Context c, String id, String name, String logo, String path, boolean on) {
        java.util.Set<String> now = entries(c);
        java.util.Iterator<String> it = now.iterator();
        while (it.hasNext()) if (it.next().split("\t")[0].equals(id)) it.remove();
        if (on) now.add(id + "\t" + name + "\t" + (logo == null ? "" : logo));
        android.content.SharedPreferences p = Prefs.of(c);
        JSONObject paths = obj(p.getString(PATHS, "{}"));
        if (on && path != null && !path.isEmpty()) {
            JSONArray a = paths.optJSONArray(id);
            if (a == null) a = new JSONArray();
            boolean has = false;
            for (int i = 0; i < a.length(); i++) if (a.optString(i).equals(path)) has = true;
            if (!has) a.put(path);
            try {
                paths.put(id, a);
            } catch (JSONException ignored) {
            }
        } else if (!on) {
            paths.remove(id);
        }
        p.edit().putString(TEAMS, Sync3.array(now).toString()).putString(PATHS, paths.toString()).apply();
        if (!on) NEXT.remove(id);
        readAt = 0;
    }

    static boolean any(Context c) {
        return !ids(c).isEmpty();
    }

    private static List<String> ids(Context c) {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(Prefs.of(c).getString(TEAMS, "[]"));
            for (int i = 0; i < a.length(); i++) {
                String id = a.optString(i).split("\t")[0];
                if (!id.isEmpty()) out.add(id);
            }
        } catch (JSONException ignored) {
        }
        return out;
    }

    private static List<String> paths(Context c, String id) {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONObject(Prefs.of(c).getString(PATHS, "{}")).optJSONArray(id);
            for (int i = 0; a != null && i < a.length(); i++) out.add(a.optString(i));
        } catch (JSONException ignored) {
        }
        return out;
    }

    /** Each followed team's game: today's (from {@code today}) not over, else its next one; live first, then soonest. */
    static List<Sports.Game> games(Context c, List<Sports.Game> today) {
        List<Sports.Game> out = new ArrayList<>();
        for (String id : ids(c)) {
            Sports.Game pick = null;
            for (Sports.Game g : today == null ? new ArrayList<Sports.Game>() : today) {
                if ((g.homeId.equals(id) || g.awayId.equals(id)) && !g.state.equals("post")) {
                    pick = g;
                    break;
                }
            }
            if (pick == null) pick = NEXT.get(id);
            if (pick != null && !out.contains(pick)) out.add(pick);
        }
        java.util.Collections.sort(out, (a, b) -> a.live() != b.live() ? (a.live() ? -1 : 1) : Long.compare(a.startMs, b.startMs));
        return out;
    }

    /** The next games read again (at most every three hours), then {@code done} on the main thread. */
    static void loadNext(final PlayHub hub, final Runnable done) {
        if (reading || System.currentTimeMillis() - readAt < 3 * 3600_000L) return;
        reading = true;
        final Context c = hub.getApplicationContext();
        hub.net.execute(() -> {
            long now = System.currentTimeMillis();
            try {
                for (String id : ids(c)) {
                    Sports.Game best = null;
                    for (String path : paths(c, id)) {
                        Sports.League l = null;
                        for (Sports.League x : Sports.LEAGUES) if (x.path.equals(path)) l = x;
                        if (l == null) {
                            String kind = path.split("/")[0];
                            String sport = kind;
                            for (Sports.League x : Sports.LEAGUES) if (x.path.startsWith(kind + "/")) sport = x.sport;
                            l = new Sports.League(path, path.substring(path.indexOf('/') + 1).toUpperCase(java.util.Locale.ROOT), sport);
                        }
                        try {
                            String body = PlayNet.text("https://site.api.espn.com/apis/site/v2/sports/" + path + "/teams/" + id + "/schedule?fixture=true", 8 << 20);
                            for (Sports.Game g : Sports.parse(l, body)) {
                                if (!g.homeId.equals(id) && !g.awayId.equals(id)) continue;
                                if (g.state.equals("post") || g.startMs < now - 4 * 3600_000L) continue;
                                if (best == null || g.startMs < best.startMs) best = g;
                            }
                        } catch (Exception ignored) {
                        }
                    }
                    if (best != null) NEXT.put(id, best);
                    else NEXT.remove(id);
                }
            } finally {
                readAt = System.currentTimeMillis();
                reading = false;
            }
            hub.main.post(done);
        });
    }
}
