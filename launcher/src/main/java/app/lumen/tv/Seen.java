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

    /** Several at once: a season seen by hand. What was already as asked keeps its day. */
    static synchronized void markAll(Context c, String metaId, java.util.List<String> ids, boolean watched) {
        JSONObject eps = read(c, EPS), last = read(c, LAST);
        long now = System.currentTimeMillis();
        try {
            for (int i = 0; i < ids.size(); i++) {
                JSONArray a = eps.optJSONArray(ids.get(i));
                if ((a != null && done(new long[]{a.optLong(0), a.optLong(1)})) == watched) continue;
                eps.remove(ids.get(i));
                if (watched) eps.put(ids.get(i), new JSONArray().put(1000).put(1000).put(now - ids.size() + i));
            }
            if (watched && !ids.isEmpty()) last.put(metaId, ids.get(ids.size() - 1));
        } catch (JSONException ignored) {
            return;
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

    /**
     * The account's row "seen" put here and this TV's added (the owner, 2026-12-22: Friends watched here showed
     * nothing watched on the PC): {"v": {video id: [title id, "movie" or "series", when]}}. A ✓ comes for each
     * one finished on another device; the "last played" of a title is left as it is when it has one. The row to
     * send, or null when the account has them all.
     */
    static synchronized JSONObject share(Context c, Object remote) throws JSONException {
        JSONObject theirs = null;
        if (remote instanceof JSONObject) theirs = ((JSONObject) remote).optJSONObject("v");
        else if (remote instanceof String) {
            try {
                theirs = new JSONObject((String) remote).optJSONObject("v");
            } catch (JSONException ignored) {
            }
        }
        if (theirs == null) theirs = new JSONObject();
        JSONObject eps = read(c, EPS), last = read(c, LAST);
        boolean changed = false;
        for (Iterator<String> it = theirs.keys(); it.hasNext(); ) {
            String k = it.next();
            JSONArray th = theirs.optJSONArray(k), mine = eps.optJSONArray(k);
            if (th == null || k.isEmpty() || mine != null && done(new long[]{mine.optLong(0), mine.optLong(1)})) continue;
            eps.remove(k);
            eps.put(k, new JSONArray().put(1000).put(1000).put(th.optLong(2)));
            String meta = th.optString(0, "");
            if (!meta.isEmpty() && !last.has(meta)) last.put(meta, k);
            changed = true;
        }
        if (changed) Prefs.of(c).edit().putString(EPS, eps.toString()).putString(LAST, last.toString()).apply();
        JSONObject all = new JSONObject(theirs.toString());
        boolean more = false;
        for (Iterator<String> it = eps.keys(); it.hasNext(); ) {
            String k = it.next();
            JSONArray a = eps.optJSONArray(k);
            if (a == null || all.has(k) || !done(new long[]{a.optLong(0), a.optLong(1)})) continue;
            String[] mt = titleOf(k);
            all.put(k, new JSONArray().put(mt[0]).put(mt[1]).put(a.optLong(2)));
            more = true;
        }
        return more ? new JSONObject().put("v", all) : null;
    }

    /** An episode's title and kind from its id ("tt0108778:6:8" is tt0108778's, a series'); a film's is its own. */
    static String[] titleOf(String id) {
        String[] p = id.split(":");
        int n = p.length;
        if (n >= 3 && p[n - 1].matches("\\d+") && p[n - 2].matches("\\d+")) {
            return new String[]{id.substring(0, id.length() - p[n - 1].length() - p[n - 2].length() - 2), "series"};
        }
        return new String[]{id, "movie"};
    }

    /** Every episode and film finished, by its id. */
    static java.util.Set<String> allDone(Context c) {
        java.util.Set<String> out = new java.util.HashSet<>();
        JSONObject eps = read(c, EPS);
        for (Iterator<String> it = eps.keys(); it.hasNext(); ) {
            String k = it.next();
            JSONArray a = eps.optJSONArray(k);
            if (a != null && done(new long[]{a.optLong(0), a.optLong(1)})) out.add(k);
        }
        return out;
    }

    /**
     * Every title with something finished, and when that was last. Only ids an add-on can say the name of: a live
     * event or a channel played isn't a film that was watched.
     */
    static java.util.Map<String, Long> titles(Context c) {
        java.util.Map<String, Long> out = new java.util.HashMap<>();
        JSONObject eps = read(c, EPS);
        for (Iterator<String> it = eps.keys(); it.hasNext(); ) {
            String k = it.next();
            JSONArray a = eps.optJSONArray(k);
            if (a == null || !done(new long[]{a.optLong(0), a.optLong(1)})) continue;
            String[] t = titleOf(k);
            if (t[0].startsWith("iptv:") || t[1].equals("movie") && !film(t[0])) continue;
            Long had = out.get(t[0]);
            if (had == null || had < a.optLong(2)) out.put(t[0], a.optLong(2));
        }
        return out;
    }

    /** An id a film can have (IMDb's or TMDB's). */
    static boolean film(String id) {
        return id.matches("tt\\d+|tmdb:\\d+");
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
