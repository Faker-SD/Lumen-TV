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
        // not said at all: what's here stays (an account's settings with no Movies arrangement in them made every
        // catalog come back, the owner, 2026-12-03); said empty: none
        if (prefs.opt("movies_layout") == null) layout = p.getString(LAYOUT, "");
        if (prefs.opt("movies_off") == null) off = p.getString(OFF, "");
        // none in the account: the ones pasted on this TV stay
        if (prefs.opt("collections") == null) cols = p.getString(COLLECTIONS, "");
        if (prefs.opt("movies_row_names") == null) names = p.getString(NAMES, "");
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

    /**
     * Which of this TV's row keys {@code k} (another device's) is: the same, else the same add-on link read
     * loosely (no scheme, no ?…, no /manifest.json or slash at the end, any case), else the only row with that
     * type and list; null when none.
     */
    static String mine(String k, List<String> keys) {
        if (keys.contains(k) || !k.contains("|")) return keys.contains(k) ? k : null;
        String want = loose(k);
        for (String t : keys) if (t.contains("|") && loose(t).equals(want)) return t;
        String tail = k.substring(k.indexOf('|'));
        String only = null;
        for (String t : keys) {
            if (!t.contains("|") || !t.substring(t.indexOf('|')).equals(tail)) continue;
            if (only != null) return null;
            only = t;
        }
        return only;
    }

    /** Each key read loosely once: add-on links can be thousands of characters long (their settings inside). */
    private static final java.util.Map<String, String> LOOSE = new java.util.concurrent.ConcurrentHashMap<>();

    private static String loose(String k) {
        String had = LOOSE.get(k);
        if (had != null) return had;
        if (LOOSE.size() > 2000) LOOSE.clear();
        String v = looseNow(k);
        LOOSE.put(k, v);
        return v;
    }

    private static String looseNow(String k) {
        int bar = k.indexOf('|');
        String u = k.substring(0, bar).trim().toLowerCase(java.util.Locale.ROOT);
        int q = u.indexOf('?');
        if (q >= 0) u = u.substring(0, q);
        int sch = u.indexOf("://");
        if (sch > 0 && u.substring(0, sch).matches("[a-z]+")) u = u.substring(sch + 3);
        boolean again = true;
        while (again) {
            again = false;
            if (u.endsWith("/")) { u = u.substring(0, u.length() - 1); again = true; }
            if (u.endsWith("/manifest.json")) { u = u.substring(0, u.length() - "/manifest.json".length()); again = true; }
        }
        return u + k.substring(bar);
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
            if (o.has(k)) return o.optString(k);
            // another device's key for the same row: its add-on link written another way (the PC's has https:// and
            // /manifest.json; the owner, 2026-12-21: the order came across from the PC, the names didn't)
            if (!tvKey.contains("|")) return null;
            String want = loose(tvKey);
            for (java.util.Iterator<String> it = o.keys(); it.hasNext(); ) {
                String x = it.next();
                String bare = x.startsWith("cat:") ? x.substring(4) : x;
                if (bare.contains("|") && loose(bare).equals(want)) return o.optString(x);
            }
            return null;
        } catch (JSONException e) {
            return null;
        }
    }

    /** Rows renamed on this TV and not yet in the account. */
    static final String NAMES_NEW = "ph_movies_names_new";

    /** A row's own name (empty: back to its catalog's), set on this TV by the remote or the phone's page. */
    static void rename(Context c, String tvKey, String name) {
        try {
            JSONObject o = new JSONObject(Prefs.of(c).getString(NAMES, "{}"));
            String k = tvKey.startsWith("col:") || !tvKey.contains("|") ? tvKey : "cat:" + tvKey;
            // the same row under another device's key goes, so the old name doesn't come back
            if (tvKey.contains("|")) {
                String want = loose(tvKey);
                for (java.util.Iterator<String> it = o.keys(); it.hasNext(); ) {
                    String x = it.next();
                    String bare = x.startsWith("cat:") ? x.substring(4) : x;
                    if (!x.equals(k) && bare.contains("|") && loose(bare).equals(want)) it.remove();
                }
            }
            if (name == null || name.trim().isEmpty()) o.remove(k);
            else o.put(k, name.trim());
            Prefs.of(c).edit().putString(NAMES, o.toString()).putBoolean(NAMES_NEW, true).apply();
        } catch (JSONException ignored) {
        }
    }

    /** Pasted on this TV and not yet in the account: given to it at the next sync. */
    static final String COLLECTIONS_NEW = "ph_collections_new";

    /**
     * Nuvio's copied collections text, sent from the phone's page (the owner, 2026-12-14: a TV whose account has no
     * phone): added to this TV's, one with the same id replaced. False when it isn't one.
     */
    static boolean paste(Context c, String text) {
        try {
            Object j = new org.json.JSONTokener(text.trim()).nextValue();
            if (j instanceof JSONObject && ((JSONObject) j).optJSONArray("collections") != null) j = ((JSONObject) j).optJSONArray("collections");
            if (j instanceof JSONObject && ((JSONObject) j).optJSONArray("folders") != null) j = new JSONArray().put(j);
            if (!(j instanceof JSONArray) || ((JSONArray) j).length() == 0) return false;
            JSONArray got = (JSONArray) j;
            List<JSONObject> all = collections(c);
            for (int i = 0; i < got.length(); i++) {
                JSONObject col = got.optJSONObject(i);
                if (col == null || col.optJSONArray("folders") == null) return false;
                if (col.optString("id").isEmpty()) col.put("id", "c-" + System.currentTimeMillis() + "-" + i);
                boolean replaced = false;
                for (int k = 0; k < all.size(); k++) {
                    if (all.get(k).optString("id").equals(col.optString("id"))) {
                        all.set(k, col);
                        replaced = true;
                    }
                }
                if (!replaced) all.add(col);
            }
            JSONArray out = new JSONArray();
            for (JSONObject o : all) out.put(o);
            Prefs.of(c).edit().putString(COLLECTIONS, out.toString()).putBoolean(COLLECTIONS_NEW, true).commit();
            return true;
        } catch (JSONException e) {
            return false;
        }
    }

    /** This profile's collections: its own, or the ones Lumen starts with (Discover, Platform Streaming, Genres, Decades). */
    static List<JSONObject> collections(Context c) {
        if (starting(c)) return start(c);
        List<JSONObject> out = new ArrayList<>();
        if (unset(c)) return out;
        try {
            String raw = Prefs.of(c).getString(COLLECTIONS, "[]").trim();
            // the PC's own keeping, {"v":1,"list":[…]}, read as the list in it
            out = list(raw.startsWith("{") ? new JSONObject(raw).optJSONArray("list") : new JSONArray(raw));
        } catch (JSONException ignored) {
        }
        return out;
    }

    private static List<JSONObject> list(JSONArray a) {
        List<JSONObject> out = new ArrayList<>();
        for (int i = 0; a != null && i < a.length(); i++) if (a.optJSONObject(i) != null) out.add(a.optJSONObject(i));
        return out;
    }

    // ---- the collections Lumen starts with (the owner, 2026-12-26) -----------------------------------

    /** The notice about them, sent away. */
    static final String START_NOTE_OFF = "col_start_note_off";
    /** In every starting folder's cover: a picture of Lumen's own, in its assets (tools/collections/make.py). */
    static final String OURS = "lumen:";

    /** No collections ever chosen here or on the account. All of them taken off is a choice: "[]". */
    static boolean unset(Context c) {
        return Prefs.of(c).getString(COLLECTIONS, "").trim().isEmpty();
    }

    /** The starting ones show: none chosen, and a TMDB key to fill them. Never on a kids' profile (Horror, Crime). */
    static boolean starting(Context c) {
        return unset(c) && Tmdb.on(c) && !Profiles.kids(c);
    }

    /** They would show with a TMDB key: what the one notice says, until it's sent away. */
    static boolean offered(Context c) {
        return unset(c) && !Tmdb.on(c) && !Profiles.kids(c) && !Prefs.of(c).getBoolean(START_NOTE_OFF, false);
    }

    private static String startText;

    private static List<JSONObject> start(Context c) {
        try {
            if (startText == null) {
                try (java.io.InputStream in = c.getAssets().open("collections/start.json")) {
                    startText = new String(PlayNet.read(in, 1 << 20), java.nio.charset.StandardCharsets.UTF_8);
                }
            }
            return list(new JSONArray(startText));
        } catch (IOException | JSONException e) {
            Trouble.caught("starting collections", e);
            return new ArrayList<>();
        }
    }

    static List<JSONObject> folders(JSONObject col) {
        List<JSONObject> out = new ArrayList<>();
        JSONArray a = col.optJSONArray("folders");
        for (int i = 0; a != null && i < a.length(); i++) if (a.optJSONObject(i) != null) out.add(a.optJSONObject(i));
        return out;
    }

    /** A folder's titles, its sources mixed one by one, a page at a time. Off the main thread. */
    static List<Stremio.Preview> titles(Context c, JSONObject folder, int page) {
        return titles(c, folder, page, null);
    }

    /**
     * A folder's titles, page {@code page}; {@code skips} (one a source, kept by the caller) says how many of
     * each add-on's catalog came already, so the next page asks from there (add-ons give 20 a page or 100).
     */
    static List<Stremio.Preview> titles(Context c, JSONObject folder, int page, int[] skips) {
        final List<Stremio.Addon> addons = Stremio.installed(c);
        final JSONArray src = folder.optJSONArray("sources");
        int n = src == null ? 0 : src.length();
        // every source asked at once, not one after another (the owner, 2026-12-14: five seconds a page)
        @SuppressWarnings("unchecked") final List<Stremio.Preview>[] each = new List[n];
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(Math.max(1, Math.min(n, 4)));
        List<java.util.concurrent.Future<?>> asked = new ArrayList<>();
        for (int i0 = 0; i0 < n; i0++) {
            final int i = i0;
            asked.add(pool.submit(() -> each[i] = one(c, addons, src.optJSONObject(i), i, page, skips)));
        }
        for (java.util.concurrent.Future<?> f : asked) {
            try {
                f.get(20, java.util.concurrent.TimeUnit.SECONDS);
            } catch (Exception ignored) {
                f.cancel(true);
            }
        }
        pool.shutdownNow();
        List<List<Stremio.Preview>> got = new ArrayList<>();
        for (List<Stremio.Preview> l : each) if (l != null) got.add(l);
        return mix(got);
    }

    /** One source of a folder, page {@code page}; null when it has none here. */
    private static List<Stremio.Preview> one(Context c, List<Stremio.Addon> addons, JSONObject s, int i, int page, int[] skips) {
        if (s == null) return null;
        try {
            if ("tmdb".equals(s.optString("provider"))) {
                if (!Tmdb.on(c)) return null;
                return Tmdb.list(c, discover(s), page);
            }
            String id = s.optString("addonId"), name = s.optString("addonName").trim();
            Stremio.Addon a = null;
            for (Stremio.Addon x : addons) if (x.id.equals(id)) a = x;
            if (a == null) for (Stremio.Addon x : addons) if (!name.isEmpty() && x.name.trim().equals(name)) a = x;
            if (a == null) return null;
            Stremio.Catalog k = new Stremio.Catalog(s.optString("type", "movie"), s.optString("catalogId"), s.optString("catalogName"));
            int skip = skips != null && i < skips.length ? skips[i] : (page - 1) * 100;
            if (skips != null && i < skips.length && skips[i] < 0) return null;
            List<Stremio.Preview> l = Stremio.catalog(a, k, null, skip);
            if (skips != null && i < skips.length) skips[i] = l.isEmpty() ? -1 : skip + l.size();
            return l;
        } catch (IOException | RuntimeException ignored) {
            return null;
        }
    }

    /** The sources' titles mixed one by one, each once. */
    private static List<Stremio.Preview> mix(List<List<Stremio.Preview>> got) {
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

    /**
     * Why a folder came back empty, in plain words (the owner, 2026-12-14: "nothing in the folder", and no idea what
     * was missing): a TMDB folder with no TMDB key here, or the add-ons it takes from not on this TV. Null when its
     * sources are all here (they answered empty, then).
     */
    static String whyEmpty(Context c, JSONObject folder) {
        List<Stremio.Addon> addons = Stremio.installed(c);
        JSONArray src = folder.optJSONArray("sources");
        boolean tmdb = false;
        Set<String> missing = new LinkedHashSet<>();
        for (int i = 0; src != null && i < src.length(); i++) {
            JSONObject s = src.optJSONObject(i);
            if (s == null) continue;
            if ("tmdb".equals(s.optString("provider"))) {
                if (!Tmdb.on(c)) tmdb = true;
                continue;
            }
            String id = s.optString("addonId"), name = s.optString("addonName").trim();
            boolean here = false;
            for (Stremio.Addon x : addons) if (x.id.equals(id) || !name.isEmpty() && x.name.trim().equals(name)) here = true;
            if (!here) missing.add(name.isEmpty() ? id : name);
        }
        StringBuilder b = new StringBuilder();
        if (tmdb) b.append(c.getString(R.string.shelf_needs_tmdb));
        if (!missing.isEmpty()) {
            if (b.length() > 0) b.append("\n\n");
            b.append(c.getString(R.string.shelf_needs_addons, android.text.TextUtils.join(", ", missing)));
        }
        return b.length() == 0 ? null : b.toString();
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

    // ---- the phone's player settings, as the TV's own --------------------------------------------

    /** A language as the phone names it ("English", "Spanish (Latin America)") → the TV's code ("en", "es-419"). */
    static String code(String name) {
        if (name == null || name.isEmpty()) return "";
        if (name.equals("Spanish (Latin America)")) return "es-419";
        if (name.equals("Portuguese (Brazil)")) return "pt-BR";
        String base = name.split(" \\(")[0];
        for (String two : java.util.Locale.getISOLanguages()) {
            if (new java.util.Locale(two).getDisplayLanguage(java.util.Locale.ENGLISH).equalsIgnoreCase(base)) return two;
        }
        return "";
    }

    /** The resolutions shown, set on the TV, go to the account as the phone keeps them (not undone by its old ones). */
    static void giveRes(Context c, JSONObject prefs) {
        android.content.SharedPreferences p = Prefs.of(c);
        String now = p.getString(SourceRules.RES_OK, "");
        String sent = p.getString("tv_res_sent", null);
        if (sent == null) {
            p.edit().putString("tv_res_sent", now).apply();
            return;
        }
        if (now.equals(sent)) return;
        JSONArray a = new JSONArray();
        for (String k : (now.isEmpty() ? "4k,1080p,720p,sd" : now).split(",")) if (!k.isEmpty()) a.put(k);
        try {
            prefs.put("pp_res", a);
            JSONObject seen = new JSONObject(p.getString("ph_player_seen", "{}"));
            seen.put("pp_res", a);
            p.edit().putString("tv_res_sent", now).putString("ph_player_seen", seen.toString()).apply();
        } catch (JSONException ignored) {
        }
    }

    /** The subtitle languages as last sent from here or taken from the phone. */
    private static final String LANGS_SENT = "tv_langs_sent";

    /**
     * The subtitle languages chosen on the TV go to the account too (owner, 2026-12-01: chosen on one TV, a new
     * TV listed every language), as the phone names them ("English", "Spanish (Latin America)").
     */
    static void giveLangs(Context c, JSONObject prefs) {
        android.content.SharedPreferences p = Prefs.of(c);
        String now = p.getString(PlayerSubs.LANGS, "");
        String sent = p.getString(LANGS_SENT, null);
        if (sent == null && now.isEmpty()) {
            p.edit().putString(LANGS_SENT, "").apply();
            return;
        }
        if (now.equals(sent)) return;
        JSONArray names = new JSONArray();
        for (String k : now.split(",")) {
            k = k.trim();
            if (k.isEmpty()) continue;
            String n = k.equals("es-419") ? "Spanish (Latin America)" : k.equals("pt-BR") ? "Portuguese (Brazil)"
                    : new java.util.Locale(k.split("-")[0]).getDisplayLanguage(java.util.Locale.ENGLISH);
            if (!n.isEmpty()) names.put(n);
        }
        try {
            prefs.put("sub_shown_langs", names);
            prefs.put("sub_hidden_langs", new JSONArray());
        } catch (JSONException ignored) {
            return;
        }
        p.edit().putString(LANGS_SENT, now).apply();
    }

    /** What the phone set for films (sources, sound and subtitle languages), taken when it changes there. */
    static void takePlayer(Context c, JSONObject prefs) {
        // Continue watching plays at once: taken when the phone changes it (the TV's own switch kept otherwise)
        if (prefs.has("resume_at_once")) {
            String r = String.valueOf(prefs.optBoolean("resume_at_once"));
            if (!r.equals(Prefs.of(c).getString("ph_resume_seen", ""))) Prefs.of(c).edit().putString("ph_resume_seen", r).putBoolean(PlayHub.RESUME_NOW, prefs.optBoolean("resume_at_once")).apply();
        }
        String[] keys = {"pp_maxgb", "pp_per_res", "pp_small_first", "pp_res", "pp_first", "audio_lang", "audio_lang2", "audio_lang3", "sub_shown_langs", "sub_per_lang"};
        JSONObject now = new JSONObject();
        try {
            for (String k : keys) if (prefs.has(k)) now.put(k, prefs.get(k));
        } catch (JSONException e) {
            return;
        }
        android.content.SharedPreferences p = Prefs.of(c);
        if (now.length() == 0 || now.toString().equals(p.getString("ph_player_seen", ""))) return;
        // only what changed there, each on its own (owner, 2026-12-01: the TV's subtitle languages sent up made
        // the whole set look new, and the phone's old resolutions undid SD switched on here)
        JSONObject seen;
        try {
            seen = new JSONObject(p.getString("ph_player_seen", "{}"));
        } catch (JSONException x) {
            seen = new JSONObject();
        }
        for (String k : keys) if (now.has(k) && String.valueOf(now.opt(k)).equals(String.valueOf(seen.opt(k)))) now.remove(k);
        android.content.SharedPreferences.Editor e = p.edit();
        try {
            for (String k : keys) if (now.has(k)) seen.put(k, now.get(k));
        } catch (JSONException ignored) {
        }
        e.putString("ph_player_seen", seen.toString());
        if (now.has("pp_maxgb")) e.putInt(SourceRules.MAX_GB, now.optInt("pp_maxgb"));
        if (now.has("pp_per_res")) e.putInt(SourceRules.PER_Q, now.optInt("pp_per_res"));
        if (now.has("pp_small_first")) e.putBoolean(SourceRules.SMALLER, now.optBoolean("pp_small_first"));
        if (now.has("pp_res")) {
            JSONArray a = now.optJSONArray("pp_res");
            StringBuilder b = new StringBuilder();
            for (int i = 0; a != null && i < a.length(); i++) b.append(b.length() > 0 ? "," : "").append(a.optString(i));
            e.putString(SourceRules.RES_OK, b.toString());
            e.putString("tv_res_sent", b.toString());
        }
        if (now.has("pp_first")) {
            String f = now.optString("pp_first");
            e.putInt(SourceRules.FIRST_Q, f.equals("4k") ? 2160 : f.equals("1080p") ? 1080 : f.equals("720p") ? 720 : 0);
        }
        if (now.has("audio_lang")) e.putString(PlayVideo.AUDIO_LANG, code(now.optString("audio_lang")));
        if (now.has("audio_lang2")) e.putString(PlayVideo.AUDIO_LANG + "2", code(now.optString("audio_lang2")));
        if (now.has("audio_lang3")) e.putString(PlayVideo.AUDIO_LANG + "3", code(now.optString("audio_lang3")));
        if (now.has("sub_shown_langs")) {
            JSONArray a = now.optJSONArray("sub_shown_langs");
            StringBuilder b = new StringBuilder();
            for (int i = 0; a != null && i < a.length(); i++) {
                String k = code(a.optString(i));
                if (!k.isEmpty()) b.append(b.length() > 0 ? "," : "").append(k);
            }
            e.putString(PlayerSubs.LANGS, b.toString());
            e.putString(LANGS_SENT, b.toString());
        }
        if (now.has("sub_per_lang")) e.putInt(PlayerSubs.MOST, now.optInt("sub_per_lang"));
        e.apply();
    }

    // ---- Live TV: the phone's country order and the names it gave countries ----------------------

    static final String COUNTRY_NAMES = "ph_country_names";

    /** A country's name as the phone gave it ("NA" → "North America"), or null. */
    static String countryName(Context c, String code) {
        try {
            String n = new JSONObject(Prefs.of(c).getString(COUNTRY_NAMES, "{}")).optString(code, "");
            return n.isEmpty() ? null : n;
        } catch (JSONException e) {
            return null;
        }
    }

    static final String LIBRARY = "ph_library";

    /** The phone's My list (its library part: each title as the phone keeps it). */
    /**
     * My list, put together with the account's by title: one saved or taken off on the TV (owner, 2026-12-01:
     * Save on a title's page) or on the phone since the last sync wins. Returns what the account should have
     * when it differs from what it has, else null; its base goes into {@code bases}.
     */
    static JSONArray takeLibrary(Context c, Object remote, java.util.Map<String, String> bases) {
        JSONArray mine = library(c), theirs = remote instanceof JSONArray ? (JSONArray) remote : null;
        java.util.Map<String, JSONObject> byId = new java.util.LinkedHashMap<>();
        java.util.Set<String> mineIds = new java.util.LinkedHashSet<>(), theirIds = new java.util.LinkedHashSet<>();
        for (int i = 0; theirs != null && i < theirs.length(); i++) {
            JSONObject o = theirs.optJSONObject(i);
            // the phone keeps each title as JSON text: read it too (its titles were left out)
            if (o == null) {
                try {
                    o = new JSONObject(theirs.optString(i, ""));
                } catch (org.json.JSONException e) {
                    o = null;
                }
            }
            if (o == null || o.optString("id").isEmpty()) continue;
            theirIds.add(o.optString("id"));
            byId.put(o.optString("id"), o);
        }
        for (int i = 0; i < mine.length(); i++) {
            JSONObject o = mine.optJSONObject(i);
            if (o == null || o.optString("id").isEmpty()) continue;
            mineIds.add(o.optString("id"));
            if (!byId.containsKey(o.optString("id"))) byId.put(o.optString("id"), o);
        }
        java.util.Set<String> ids = theirs == null ? mineIds : Sync3.set(Sync3.baseSet(c, "library"), mineIds, theirIds);
        JSONArray out = new JSONArray();
        for (String id : ids) if (byId.containsKey(id)) out.put(byId.get(id));
        Prefs.of(c).edit().putString(LIBRARY, out.toString()).apply();
        bases.put("library", Sync3.array(ids).toString());
        return theirs == null ? (ids.isEmpty() ? null : out) : ids.equals(theirIds) ? null : out;
    }

    static JSONArray library(Context c) {
        try {
            return new JSONArray(Prefs.of(c).getString(LIBRARY, "[]"));
        } catch (JSONException e) {
            return new JSONArray();
        }
    }

    static boolean saved(Context c, String id) {
        JSONArray a = library(c);
        for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) != null && id.equals(a.optJSONObject(i).optString("id"))) return true;
        return false;
    }

    /** Saved to My list on the TV, or taken off; the next sync takes it to the phone. */
    static void save(Context c, JSONObject item, boolean on) {
        JSONArray a = library(c), out = new JSONArray();
        String id = item.optString("id");
        if (on) out.put(item);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && !id.equals(o.optString("id"))) out.put(o);
        }
        Prefs.of(c).edit().putString(LIBRARY, out.toString()).apply();
    }
}
