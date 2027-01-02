package app.lumen.tv;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Vesper's own catalog (lib/core/addons/vesper_catalog.dart): Movies' rows straight from TMDB with
 * the TMDB key the Vesper account carries (its "keys" → "tmdb", synced to Lumen on sign-in), so
 * Lumen's Movies shows what Vesper's Home does. A title is opened by its IMDb id, as add-ons know it.
 */
final class Tmdb {
    static final String KEY = "tmdb_key";
    private static final String BASE = "https://api.themoviedb.org/3";
    private static final String IMG = "https://image.tmdb.org/t/p/";
    private static final Map<String, String> IMDB = new ConcurrentHashMap<>();

    /** One row: its title (a string resource), kind and path, with extra parameters. */
    static final class List_ {
        final int title;
        final String type, path;
        final Map<String, String> params;

        List_(int title, String type, String path, String... kv) {
            this.title = title;
            this.type = type;
            this.path = path;
            params = new HashMap<>();
            for (int i = 0; i + 1 < kv.length; i += 2) params.put(kv[i], kv[i + 1]);
        }
    }

    /**
     * The spotlight, the same on the TV, the phone and the PC (the owner, 2026-12-22): the most watched films
     * that came out in the last 60 days, 10 of them.
     */
    static final int HERO_DAYS = 60, HERO_COUNT = 10;
    static final List_ HERO = new List_(R.string.row_trending_movies, "movie", "/discover/movie", "sort_by", "popularity.desc",
            "primary_release_date.gte", "{since}", "primary_release_date.lte", "{today}", "vote_count.gte", "20");

    /** A day as TMDB wants it, [by] days from today. */
    static String day(int by) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.add(java.util.Calendar.DAY_OF_YEAR, by);
        return new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(c.getTime());
    }

    static final List_[] ROWS = {
            new List_(R.string.row_trending_movies, "movie", "/trending/movie/week"),
            new List_(R.string.row_trending_series, "series", "/trending/tv/week"),
            new List_(R.string.row_popular_movies, "movie", "/movie/popular"),
            new List_(R.string.row_popular_series, "series", "/tv/popular"),
            new List_(R.string.tmdb_cinemas, "movie", "/movie/now_playing", "region", "{region}"),
            new List_(R.string.tmdb_new_episodes, "series", "/tv/on_the_air"),
            new List_(R.string.tmdb_top_movies, "movie", "/movie/top_rated"),
            new List_(R.string.tmdb_top_series, "series", "/tv/top_rated"),
            new List_(R.string.tmdb_netflix, "movie", "/discover/movie", "with_watch_providers", "8", "watch_region", "{region}", "sort_by", "popularity.desc"),
            new List_(R.string.tmdb_netflix_series, "series", "/discover/tv", "with_watch_providers", "8", "watch_region", "{region}", "sort_by", "popularity.desc"),
            new List_(R.string.tmdb_disney, "movie", "/discover/movie", "with_watch_providers", "337", "watch_region", "{region}", "sort_by", "popularity.desc"),
            new List_(R.string.tmdb_max, "series", "/discover/tv", "with_watch_providers", "1899", "watch_region", "{region}", "sort_by", "popularity.desc"),
            new List_(R.string.tmdb_prime, "movie", "/discover/movie", "with_watch_providers", "9", "watch_region", "{region}", "sort_by", "popularity.desc"),
            new List_(R.string.tmdb_anime, "series", "/discover/tv", "with_genres", "16", "with_original_language", "ja", "sort_by", "popularity.desc"),
            new List_(R.string.tmdb_family, "movie", "/discover/movie", "with_genres", "10751", "sort_by", "popularity.desc"),
            new List_(R.string.tmdb_docs, "movie", "/discover/movie", "with_genres", "99", "sort_by", "popularity.desc"),
    };

    private Tmdb() { }

    static String key(Context c) {
        return Prefs.device(c).getString(KEY, "").trim();
    }

    static boolean on(Context c) {
        return !key(c).isEmpty();
    }

    static void setKey(Context c, String k) {
        if (k == null || k.trim().isEmpty()) return;
        Prefs.device(c).edit().putString(KEY, k.trim()).apply();
    }

    private static JSONObject get(Context c, String path, Map<String, String> params) throws IOException {
        String k = key(c);
        boolean token = k.startsWith("eyJ");
        Locale l = Locale.getDefault();
        String region = l.getCountry().isEmpty() ? "US" : l.getCountry();
        StringBuilder u = new StringBuilder(BASE).append(path).append("?language=").append(l.getLanguage()).append(l.getCountry().isEmpty() ? "" : "-" + l.getCountry());
        if (params != null) for (Map.Entry<String, String> e : params.entrySet()) u.append('&').append(e.getKey()).append('=').append(Stremio.enc(e.getValue().replace("{region}", region).replace("{today}", day(0)).replace("{since}", day(-HERO_DAYS))));
        if (!token) u.append("&api_key=").append(Stremio.enc(k));
        Map<String, String> h = new HashMap<>();
        h.put("Accept", "application/json");
        if (token) h.put("Authorization", "Bearer " + k);
        try {
            return new JSONObject(PlayNet.text(u.toString(), h, 4 << 20));
        } catch (JSONException e) {
            throw new IOException("TMDB gave an odd answer");
        }
    }

    /** A row's titles, as Movies' posters ("tmdb:movie:123"). */
    static List<Stremio.Preview> list(Context c, List_ r, int page) throws IOException {
        Map<String, String> p = new HashMap<>(r.params);
        p.put("page", String.valueOf(Math.max(1, page)));
        p.put("include_adult", "false");
        JSONArray res = get(c, r.path, p).optJSONArray("results");
        List<Stremio.Preview> out = new ArrayList<>();
        for (int i = 0; res != null && i < res.length(); i++) {
            JSONObject x = res.optJSONObject(i);
            if (x == null || x.optString("poster_path", "").isEmpty()) continue;
            // Settings → Movies: films not out yet leave the rows (on unless switched off)
            if (r.type.equals("movie") && Prefs.of(c).getBoolean(PlayHub.SOON_KEY, true) && !r.path.contains("upcoming")) {
                String d = x.optString("release_date", "");
                if (d.length() >= 10 && d.compareTo(new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new java.util.Date())) > 0) continue;
            }
            out.add(preview(x, r.type));
        }
        return out;
    }

    /** The numbers of the keywords that are exactly one of {@code words}. Off the main thread. */
    static java.util.Set<String> keywords(Context c, List<String> words) throws IOException {
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        for (String w : words) {
            Map<String, String> p = new HashMap<>();
            p.put("query", w);
            JSONArray res = get(c, "/search/keyword", p).optJSONArray("results");
            for (int i = 0; res != null && i < res.length(); i++) {
                JSONObject x = res.optJSONObject(i);
                if (x != null && words.contains(x.optString("name").toLowerCase(Locale.ROOT).replace('\u2019', '\'').trim())) out.add(String.valueOf(x.optLong("id")));
            }
        }
        return out;
    }

    static Stremio.Preview preview(JSONObject x, String type) {
        boolean tv = type.equals("series");
        JSONObject o = new JSONObject();
        try {
            String date = x.optString(tv ? "first_air_date" : "release_date", "");
            o.put("id", "tmdb:" + (tv ? "tv" : "movie") + ":" + x.optLong("id"))
                    .put("type", type)
                    .put("name", x.optString(tv ? "name" : "title", x.optString("name", "")))
                    .put("poster", IMG + "w342" + x.optString("poster_path"))
                    .put("releaseInfo", date.length() >= 4 ? date.substring(0, 4) : "")
                    .put("description", x.optString("overview", ""));
            if (!x.optString("backdrop_path", "").isEmpty()) o.put("background", IMG + "w1280" + x.optString("backdrop_path"));
            double v = x.optDouble("vote_average", 0);
            if (v > 0) o.put("imdbRating", String.format(Locale.ROOT, "%.1f", v));
        } catch (JSONException ignored) {
        }
        return new Stremio.Preview(o, type);
    }

    /** A title by its name (and year), as TMDB's first answer ("tmdb:movie:123"); null when none. Off the main thread. */
    static Stremio.Preview find(Context c, String name, String year, boolean series) throws IOException {
        Map<String, String> p = new HashMap<>();
        p.put("query", name);
        if (year != null && year.length() >= 4) p.put(series ? "first_air_date_year" : "year", year.substring(0, 4));
        JSONArray res = get(c, series ? "/search/tv" : "/search/movie", p).optJSONArray("results");
        JSONObject x = res == null || res.length() == 0 ? null : res.optJSONObject(0);
        return x == null ? null : preview(x, series ? "series" : "movie");
    }

    /** TMDB's "recommendations" for a title known by its IMDb id (with the account's key), or empty. Off the main thread. */
    static List<Stremio.Preview> like(Context c, String imdb, String type) {
        List<Stremio.Preview> out = new ArrayList<>();
        if (!on(c) || imdb == null || !imdb.startsWith("tt")) return out;
        boolean tv = "series".equals(type);
        try {
            Map<String, String> q = new HashMap<>();
            q.put("external_source", "imdb_id");
            JSONArray found = get(c, "/find/" + imdb, q).optJSONArray(tv ? "tv_results" : "movie_results");
            JSONObject first = found == null ? null : found.optJSONObject(0);
            if (first == null) return out;
            JSONArray res = get(c, "/" + (tv ? "tv" : "movie") + "/" + first.optLong("id") + "/recommendations", null).optJSONArray("results");
            for (int i = 0; res != null && i < res.length() && out.size() < 20; i++) {
                JSONObject x = res.optJSONObject(i);
                if (x != null && !x.optString("poster_path", "").isEmpty()) out.add(preview(x, type));
            }
        } catch (IOException | RuntimeException ignored) {
        }
        return out;
    }

    private static final Map<String, String> ORIGINAL = new ConcurrentHashMap<>();

    /**
     * The language a title was made in ("en", "ja"), by its IMDb id; null when not known. A card's moment of the
     * film plays in it (the owner, 2026-12-03: an English film's moment came in French). Off the main thread.
     */
    static String originalLanguage(Context c, String imdb, String type) {
        if (!on(c) || imdb == null || !imdb.startsWith("tt")) return null;
        String hit = ORIGINAL.get(imdb);
        if (hit != null) return hit.isEmpty() ? null : hit;
        String lang = "";
        try {
            Map<String, String> q = new HashMap<>();
            q.put("external_source", "imdb_id");
            JSONArray found = get(c, "/find/" + imdb, q).optJSONArray("series".equals(type) ? "tv_results" : "movie_results");
            JSONObject first = found == null ? null : found.optJSONObject(0);
            if (first != null) lang = first.optString("original_language", "");
        } catch (IOException | RuntimeException ignored) {
        }
        ORIGINAL.put(imdb, lang);
        return lang.isEmpty() ? null : lang;
    }

    /** The IMDb id a TMDB title has (what add-ons and Cinemeta know it by), or null. Off the main thread. */
    static String imdb(Context c, String tmdbId) throws IOException {
        String hit = IMDB.get(tmdbId);
        if (hit != null) return hit;
        String[] p = tmdbId.split(":");
        if (p.length < 3) return null;
        String id = get(c, "/" + p[1] + "/" + p[2] + "/external_ids", null).optString("imdb_id", "");
        if (id.isEmpty()) return null;
        IMDB.put(tmdbId, id);
        return id;
    }

    /** The cast with their faces (TMDB's credits), for a title known by its IMDb id; null when TMDB has none. Off the main thread. */
    static JSONArray cast(Context c, String imdbId, String type) {
        if (!on(c) || imdbId == null || !imdbId.startsWith("tt")) return null;
        try {
            Map<String, String> p = new HashMap<>();
            p.put("external_source", "imdb_id");
            JSONObject f = get(c, "/find/" + imdbId, p);
            boolean tv = "series".equals(type);
            JSONArray r = f.optJSONArray(tv ? "tv_results" : "movie_results");
            if (r == null || r.length() == 0) return null;
            long id = r.optJSONObject(0).optLong("id");
            return get(c, "/" + (tv ? "tv" : "movie") + "/" + id + "/credits", null).optJSONArray("cast");
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** YouTube's ids of a title's trailers, the official ones first, then teasers; empty with no key or none. Off the main thread. */
    static List<String> trailers(Context c, String id, String type) {
        List<String> out = new ArrayList<>();
        if (!on(c) || id == null) return out;
        try {
            String at;
            String[] p = id.split(":");
            if (id.startsWith("tmdb:") && p.length >= 3) at = "/" + p[1] + "/" + p[2];
            else {
                if (!id.startsWith("tt")) return out;
                boolean tv = "series".equals(type);
                Map<String, String> q = new HashMap<>();
                q.put("external_source", "imdb_id");
                JSONArray found = get(c, "/find/" + id, q).optJSONArray(tv ? "tv_results" : "movie_results");
                JSONObject first = found == null ? null : found.optJSONObject(0);
                if (first == null) return out;
                at = "/" + (tv ? "tv" : "movie") + "/" + first.optLong("id");
            }
            Map<String, String> q = new HashMap<>();
            q.put("include_video_language", Locale.getDefault().getLanguage() + ",en,null");
            JSONArray v = get(c, at + "/videos", q).optJSONArray("results");
            for (int turn = 0; turn < 3; turn++) for (int i = 0; v != null && i < v.length(); i++) {
                JSONObject x = v.optJSONObject(i);
                if (x == null || !"YouTube".equals(x.optString("site")) || x.optString("key").isEmpty()) continue;
                boolean trailer = "Trailer".equals(x.optString("type"));
                int rank = trailer && x.optBoolean("official") ? 0 : trailer ? 1 : "Teaser".equals(x.optString("type")) ? 2 : 3;
                if (rank == turn && !out.contains(x.optString("key"))) out.add(x.optString("key"));
            }
        } catch (IOException | RuntimeException ignored) {
            // the other places are asked
        }
        return out;
    }

    /** The title's logo (a picture of its name), best in the device's language, else English; "" for none. */
    static String logo(Context c, String tmdbId) {
        String[] p = tmdbId.split(":");
        if (p.length < 3) return "";
        try {
            Map<String, String> q = new HashMap<>();
            q.put("include_image_language", Locale.getDefault().getLanguage() + ",en,null");
            JSONArray logos = get(c, "/" + p[1] + "/" + p[2] + "/images", q).optJSONArray("logos");
            JSONObject best = null;
            for (int i = 0; logos != null && i < logos.length(); i++) {
                JSONObject l = logos.optJSONObject(i);
                if (l == null) continue;
                if (best == null || Locale.getDefault().getLanguage().equals(l.optString("iso_639_1")) && !Locale.getDefault().getLanguage().equals(best.optString("iso_639_1"))) best = l;
            }
            return best != null ? IMG + "original" + best.optString("file_path") : "";
        } catch (IOException | RuntimeException e) {
            return "";
        }
    }

    /** A title's best wide picture, by its IMDb id or a TMDB one; null when there's none. Off the main thread. */
    static WidePick wide(Context c, String id, String type) {
        try {
            boolean tv = "series".equals(type) || id.startsWith("tmdb:tv:");
            String tid;
            if (id.startsWith("tmdb:")) tid = id.substring(id.lastIndexOf(':') + 1);
            else {
                Map<String, String> p = new HashMap<>();
                p.put("external_source", "imdb_id");
                JSONArray r = get(c, "/find/" + id, p).optJSONArray(tv ? "tv_results" : "movie_results");
                if (r == null || r.length() == 0) return null;
                tid = String.valueOf(r.optJSONObject(0).optLong("id"));
            }
            Map<String, String> q = new HashMap<>();
            q.put("include_image_language", "null");
            return WidePick.best(get(c, (tv ? "/tv/" : "/movie/") + tid + "/images", q).optJSONArray("backdrops"));
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** A title's US rating ("PG-13") and its status ("Released", "Ended"), from TMDB; for a TMDB id or an IMDb one. */
    static String[] rating(Context c, String id, String type) {
        if (!on(c) || id == null) return null;
        try {
            boolean tv = "series".equals(type) || id.startsWith("tmdb:tv:");
            String tid;
            if (id.startsWith("tmdb:")) {
                String[] p = id.split(":");
                if (p.length < 3) return null;
                tid = p[2];
            } else if (id.startsWith("tt")) {
                Map<String, String> p = new HashMap<>();
                p.put("external_source", "imdb_id");
                JSONArray r = get(c, "/find/" + id, p).optJSONArray(tv ? "tv_results" : "movie_results");
                if (r == null || r.length() == 0) return null;
                tid = String.valueOf(r.optJSONObject(0).optLong("id"));
            } else return null;
            Map<String, String> q = new HashMap<>();
            q.put("append_to_response", tv ? "content_ratings" : "release_dates");
            JSONObject d = get(c, "/" + (tv ? "tv" : "movie") + "/" + tid, q);
            String cert = "";
            JSONArray rs = tv ? (d.optJSONObject("content_ratings") != null ? d.optJSONObject("content_ratings").optJSONArray("results") : null)
                    : (d.optJSONObject("release_dates") != null ? d.optJSONObject("release_dates").optJSONArray("results") : null);
            for (int i = 0; rs != null && i < rs.length() && cert.isEmpty(); i++) {
                JSONObject r = rs.optJSONObject(i);
                if (r == null || !"US".equals(r.optString("iso_3166_1"))) continue;
                if (tv) cert = r.optString("rating", "");
                else {
                    JSONArray ds = r.optJSONArray("release_dates");
                    for (int k = 0; ds != null && k < ds.length() && cert.isEmpty(); k++) cert = ds.optJSONObject(k).optString("certification", "");
                }
            }
            return new String[]{cert, d.optString("status", "")};
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
