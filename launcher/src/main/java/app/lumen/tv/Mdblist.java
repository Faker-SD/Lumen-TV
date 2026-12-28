package app.lumen.tv;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A film's ratings from MDBList with the owner's own key (Settings → Services): TMDB, IMDb,
 * Rotten Tomatoes, Popcorn, Metacritic, Letterboxd; and its age rating. As Lumen Mobile has them.
 */
final class Mdblist {
    static final String KEY = "mdblist_key";

    private Mdblist() {
    }

    static String key(Context c) {
        return Prefs.device(c).getString(KEY, "").trim();
    }

    static void setKey(Context c, String k) {
        Prefs.device(c).edit().putString(KEY, k == null ? "" : k.trim()).apply();
    }

    private static String num(double d) {
        return d == Math.rint(d) ? String.valueOf((long) d) : String.format(java.util.Locale.US, "%.1f", d);
    }

    /** Those read since Lumen opened, and those being read: a page opening on a title rested on has them at once (2026-12-28). */
    private static final Map<String, java.util.concurrent.FutureTask<Map<String, String>>> read = new java.util.concurrent.ConcurrentHashMap<>();

    /** The ones of {@code imdbId} already here; null when they aren't. */
    static Map<String, String> here(String imdbId) {
        java.util.concurrent.FutureTask<Map<String, String>> f = imdbId == null ? null : read.get(imdbId);
        if (f == null || !f.isDone()) return null;
        try {
            return f.get();
        } catch (Exception e) {
            return null;
        }
    }

    /** Source → value ("RT" → "94%"), "Rated" too; empty without a key or an answer. Asked once. Off the main thread. */
    static Map<String, String> ratings(final Context c, final String imdbId, final String type) {
        if (key(c).isEmpty() || imdbId == null || !imdbId.startsWith("tt")) return new LinkedHashMap<>();
        java.util.concurrent.FutureTask<Map<String, String>> mine = new java.util.concurrent.FutureTask<>(() -> ask(c, imdbId, type));
        java.util.concurrent.FutureTask<Map<String, String>> f = read.putIfAbsent(imdbId, mine);
        if (f == null) {
            f = mine;
            mine.run();
        }
        try {
            Map<String, String> got = f.get();
            // no answer isn't kept: asked again the next time
            if (got.isEmpty()) read.remove(imdbId, f);
            return got;
        } catch (Exception e) {
            read.remove(imdbId, f);
            return new LinkedHashMap<>();
        }
    }

    private static Map<String, String> ask(Context c, String imdbId, String type) {
        Map<String, String> out = new LinkedHashMap<>();
        String key = key(c);
        if (key.isEmpty() || imdbId == null || !imdbId.startsWith("tt")) return out;
        String kind = "series".equals(type) ? "show" : "movie";
        String k = android.net.Uri.encode(key);
        JSONObject j = null;
        for (String u : new String[]{"https://api.mdblist.com/imdb/" + kind + "/" + imdbId + "?apikey=" + k, "https://mdblist.com/api/?apikey=" + k + "&i=" + imdbId}) {
            try {
                JSONObject x = new JSONObject(PlayNet.text(u, 1 << 20));
                if (x.optJSONArray("ratings") != null) {
                    j = x;
                    break;
                }
            } catch (Exception ignored) {
                // the other address, or none
            }
        }
        if (j == null) return out;
        JSONArray rs = j.optJSONArray("ratings");
        for (int i = 0; rs != null && i < rs.length(); i++) {
            JSONObject r = rs.optJSONObject(i);
            if (r == null) continue;
            double v = r.optDouble("value", 0);
            if (!(v > 0)) continue;
            switch (r.optString("source")) {
                case "tmdb": out.put("TMDB", v > 10 ? num(Math.round(v) / 10.0) : num(v)); break;
                case "imdb": out.put("IMDb", num(v)); break;
                case "tomatoes": out.put("RT", num(v) + "%"); break;
                case "popcorn": out.put("Popcorn", num(v) + "%"); break;
                case "metacritic": out.put("Metacritic", num(v)); break;
                case "letterboxd": out.put("Letterboxd", num(v)); break;
                default: break;
            }
        }
        String cert = j.optString("certification", "");
        if (!cert.isEmpty() && !"null".equals(cert)) out.put("Rated", cert);
        return out;
    }

    /** An actor's picture from Wikipedia (free, no key): a person's page only; "" when none. Off the main thread. */
    static String face(String name) {
        if (name == null || name.isEmpty()) return "";
        try {
            JSONObject j = new JSONObject(PlayNet.text("https://en.wikipedia.org/api/rest_v1/page/summary/" + android.net.Uri.encode(name.replace(' ', '_')), 1 << 18));
            String what = j.optString("description", "").toLowerCase(java.util.Locale.ROOT);
            JSONObject t = j.optJSONObject("thumbnail");
            if (t == null || !what.matches(".*(actor|actress|comedian|singer|director|model|presenter|player|musician|rapper|wrestler|personality).*")) return "";
            return t.optString("source", "");
        } catch (Exception e) {
            return "";
        }
    }
}
