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

    /** From the account's sports part: the phone's followed teams ("id\tname\tlogo") and their paths. */
    static void take(Context c, JSONObject sports) {
        JSONArray t = sports.optJSONArray("sports_teams");
        String paths = sports.optString("team_paths", "");
        String now = t == null ? "" : t.toString();
        android.content.SharedPreferences p = Prefs.of(c);
        if (now.equals(p.getString(TEAMS, "")) && paths.equals(p.getString(PATHS, ""))) return;
        p.edit().putString(TEAMS, now).putString(PATHS, paths).apply();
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
