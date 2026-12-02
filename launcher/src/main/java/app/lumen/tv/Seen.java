package app.lumen.tv;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Iterator;

/**
 * Each episode's place, kept after it's done (Continue watching lets a finished one go): a series' page shows
 * which are watched (✓) and how far the others went, and Watch offers the one after the last (owner,
 * 2026-12-01: Friends at S6 E8 offered S1 E1, and E8 showed nothing).
 */
final class Seen {
    private static final String EPS = "watched_eps", LAST = "watched_last";
    private static final int MAX = 4000;

    private Seen() { }

    private static JSONObject read(Context c, String key) {
        try {
            return new JSONObject(Prefs.of(c).getString(key, "{}"));
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    /** Where an episode (or film) got to; the series' last played. */
    static synchronized void note(Context c, String metaId, String videoId, long pos, long dur) {
        if (videoId == null || videoId.isEmpty() || dur <= 0) return;
        JSONObject eps = read(c, EPS), last = read(c, LAST);
        try {
            eps.remove(videoId);
            eps.put(videoId, new JSONArray().put(pos).put(dur).put(System.currentTimeMillis()));
            if (metaId != null && !metaId.isEmpty()) last.put(metaId, videoId);
        } catch (JSONException ignored) {
            return;
        }
        // the oldest let go past a few thousand
        if (eps.length() > MAX) {
            Iterator<String> it = eps.keys();
            int drop = eps.length() - MAX;
            java.util.List<String> gone = new java.util.ArrayList<>();
            while (it.hasNext() && drop-- > 0) gone.add(it.next());
            for (String k : gone) eps.remove(k);
        }
        Prefs.of(c).edit().putString(EPS, eps.toString()).putString(LAST, last.toString()).apply();
    }

    /** Marked by hand as watched, or not (a title's page, owner 2026-12-01). */
    static synchronized void mark(Context c, String metaId, String videoId, boolean watched) {
        if (watched) {
            note(c, metaId, videoId, 1000, 1000);
            return;
        }
        JSONObject eps = read(c, EPS);
        eps.remove(videoId);
        Prefs.of(c).edit().putString(EPS, eps.toString()).apply();
    }

    /** {pos, dur} or null. */
    static long[] of(Context c, String videoId) {
        JSONArray a = read(c, EPS).optJSONArray(videoId);
        if (a == null) return null;
        return new long[]{a.optLong(0), a.optLong(1)};
    }

    static boolean done(long[] w) {
        return w != null && w[1] > 0 && w[0] > w[1] * 0.92f;
    }

    /** The episode to watch now: the last one played if not done, else the one after it; null when none was. */
    static Stremio.Video next(Context c, Stremio.Meta m) {
        String last = read(c, LAST).optString(m.id, "");
        if (last.isEmpty()) return null;
        java.util.List<Stremio.Video> vs = new java.util.ArrayList<>(m.videos);
        java.util.Collections.sort(vs, (a, b) -> {
            int sa = a.season == 0 ? 9999 : a.season, sb = b.season == 0 ? 9999 : b.season;
            return sa != sb ? sa - sb : a.episode - b.episode;
        });
        for (int i = 0; i < vs.size(); i++) {
            if (!vs.get(i).id.equals(last)) continue;
            if (!done(of(c, last))) return vs.get(i);
            return i + 1 < vs.size() ? vs.get(i + 1) : null;
        }
        return null;
    }
}
