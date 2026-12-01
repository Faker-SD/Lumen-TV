package app.lumen.tv;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the phone set for Movies, kept here by Lumen sync: its rows' order, the ones it took off, the names it
 * gave them, and its collections (Nuvio's own form: each a row of folders, each folder a mix of add-on
 * catalogs and TMDB "discover" lists). Movies on the TV shows them as the phone does.
 */
final class Shelves {
    static final String LAYOUT = "ph_movies_layout", OFF = "ph_movies_off", NAMES = "ph_movies_names", COLLECTIONS = "ph_collections";

    private Shelves() { }

    /** Taken from the account's settings (the phone's prefs part); true when something changed. */
    static boolean take(Context c, JSONObject prefs) {
        android.content.SharedPreferences p = Prefs.of(c);
        String layout = String.valueOf(prefs.opt("movies_layout")), off = String.valueOf(prefs.opt("movies_off"));
        String names = prefs.optString("movies_row_names", ""), cols = prefs.optString("collections", "");
        if (prefs.opt("movies_layout") == null) layout = "";
        if (prefs.opt("movies_off") == null) off = "";
        boolean changed = !layout.equals(p.getString(LAYOUT, "")) || !off.equals(p.getString(OFF, ""))
                || !names.equals(p.getString(NAMES, "")) || !cols.equals(p.getString(COLLECTIONS, ""));
        if (changed) p.edit().putString(LAYOUT, layout).putString(OFF, off).putString(NAMES, names).putString(COLLECTIONS, cols).apply();
        return changed;
    }

    private static List<String> strings(String json) {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) out.add(a.optString(i));
        } catch (JSONException ignored) {
        }
        return out;
    }

    /** The phone's row order, in the TV's own keys ("cat:url|type|id" → "url|type|id"); empty: none set. */
    static List<String> layout(Context c) {
        List<String> out = new ArrayList<>();
        for (String k : strings(Prefs.of(c).getString(LAYOUT, ""))) out.add(k.startsWith("cat:") ? k.substring(4) : k);
        return out;
    }

    static Set<String> off(Context c) {
        Set<String> out = new HashSet<>();
        for (String k : strings(Prefs.of(c).getString(OFF, ""))) out.add(k.startsWith("cat:") ? k.substring(4) : k);
        return out;
    }

    /** A row's name as the phone gave it, or null (an empty one: no name over the row). */
    static String name(Context c, String tvKey) {
        try {
            JSONObject o = new JSONObject(Prefs.of(c).getString(NAMES, "{}"));
            String k = tvKey.startsWith("col:") || !tvKey.contains("|") ? tvKey : "cat:" + tvKey;
            return o.has(k) ? o.optString(k) : null;
        } catch (JSONException e) {
            return null;
        }
    }

    static List<JSONObject> collections(Context c) {
        List<JSONObject> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(Prefs.of(c).getString(COLLECTIONS, "[]"));
            for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) != null) out.add(a.optJSONObject(i));
        } catch (JSONException ignored) {
        }
        return out;
    }

    static List<JSONObject> folders(JSONObject col) {
        List<JSONObject> out = new ArrayList<>();
        JSONArray a = col.optJSONArray("folders");
        for (int i = 0; a != null && i < a.length(); i++) if (a.optJSONObject(i) != null) out.add(a.optJSONObject(i));
        return out;
    }

    /** A folder's titles, its sources mixed one by one, a page at a time. Off the main thread. */
    static List<Stremio.Preview> titles(Context c, JSONObject folder, int page) {
        List<List<Stremio.Preview>> got = new ArrayList<>();
        List<Stremio.Addon> addons = Stremio.installed(c);
        JSONArray src = folder.optJSONArray("sources");
        for (int i = 0; src != null && i < src.length(); i++) {
            JSONObject s = src.optJSONObject(i);
            if (s == null) continue;
            try {
                if ("tmdb".equals(s.optString("provider"))) {
                    if (!Tmdb.on(c)) continue;
                    got.add(Tmdb.list(c, discover(s), page));
                } else {
                    String id = s.optString("addonId"), name = s.optString("addonName").trim();
                    Stremio.Addon a = null;
                    for (Stremio.Addon x : addons) if (x.id.equals(id)) a = x;
                    if (a == null) for (Stremio.Addon x : addons) if (!name.isEmpty() && x.name.trim().equals(name)) a = x;
                    if (a == null) continue;
                    Stremio.Catalog k = new Stremio.Catalog(s.optString("type", "movie"), s.optString("catalogId"), s.optString("catalogName"));
                    got.add(Stremio.catalog(a, k, null, (page - 1) * 100));
                }
            } catch (IOException | RuntimeException ignored) {
            }
        }
        List<Stremio.Preview> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (int k = 0; ; k++) {
            boolean any = false;
            for (List<Stremio.Preview> l : got) {
                if (k >= l.size()) continue;
                any = true;
                if (seen.add(l.get(k).id)) out.add(l.get(k));
            }
            if (!any) break;
        }
        return out;
    }

    /** A Nuvio "TMDB discover" source as one of Lumen's TMDB lists. */
    private static Tmdb.List_ discover(JSONObject s) {
        boolean tv = "TV".equalsIgnoreCase(s.optString("mediaType"));
        JSONObject f = s.optJSONObject("filters");
        if (f == null) f = new JSONObject();
        Map<String, String> q = new HashMap<>();
        String sort = s.optString("sortBy", "popularity.desc");
        if (tv) sort = sort.replace("primary_release_date", "first_air_date");
        q.put("sort_by", sort);
        put(q, f, "withGenres", "with_genres");
        put(q, f, "withoutGenres", "without_genres");
        put(q, f, "releaseDateGte", tv ? "first_air_date.gte" : "primary_release_date.gte");
        put(q, f, "releaseDateLte", tv ? "first_air_date.lte" : "primary_release_date.lte");
        put(q, f, "voteAverageGte", "vote_average.gte");
        put(q, f, "voteAverageLte", "vote_average.lte");
        put(q, f, "voteCountGte", "vote_count.gte");
        put(q, f, "withOriginalLanguage", "with_original_language");
        put(q, f, "withOriginCountry", "with_origin_country");
        put(q, f, "withKeywords", "with_keywords");
        put(q, f, "withoutKeywords", "without_keywords");
        put(q, f, "withCompanies", "with_companies");
        put(q, f, "withoutCompanies", "without_companies");
        put(q, f, "withNetworks", "with_networks");
        put(q, f, "year", tv ? "first_air_date_year" : "primary_release_year");
        put(q, f, "watchRegion", "watch_region");
        put(q, f, "withWatchProviders", "with_watch_providers");
        put(q, f, "withoutWatchProviders", "without_watch_providers");
        String[] kv = new String[q.size() * 2];
        int i = 0;
        for (Map.Entry<String, String> e : q.entrySet()) {
            kv[i++] = e.getKey();
            kv[i++] = e.getValue();
        }
        return new Tmdb.List_(0, tv ? "series" : "movie", tv ? "/discover/tv" : "/discover/movie", kv);
    }

    private static void put(Map<String, String> q, JSONObject f, String from, String to) {
        if (f.isNull(from) || !f.has(from)) return;
        String v = f.optString(from, "");
        if (!v.isEmpty()) q.put(to, v);
    }
}
