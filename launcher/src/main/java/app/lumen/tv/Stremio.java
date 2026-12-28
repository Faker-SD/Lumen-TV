package app.lumen.tv;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Add-ons in Stremio's open protocol, the same ones Stremio and Nuvio install: each is a web
 * address serving a {@code manifest.json} and then catalogs, details ("meta") and streams as plain
 * JSON. Nothing runs on the TV but these requests: an add-on is its address and its manifest,
 * kept per profile. Cinemeta (Stremio's own catalog of films and series) is there from the start,
 * so the screen has something to show before any other add-on is added.
 *
 * <p>Protocol: https://github.com/Stremio/stremio-addon-sdk/blob/master/docs/protocol.md
 */
final class Stremio {
    static final String CINEMETA = "https://v3-cinemeta.strem.io/manifest.json";
    private static final String KEY = "play_addons", SEEDED = "play_addons_seeded";
    private static final int MAX_JSON = 4 << 20;

    private Stremio() { }

    // ---- what an add-on is -------------------------------------------------------------------

    static final class Catalog {
        final String type, id, name;
        /** Extras it can take (search, skip, genre) and the ones it must have. */
        final List<String> extras = new ArrayList<>(), required = new ArrayList<>();
        final List<String> genres = new ArrayList<>();

        Catalog(String type, String id, String name) {
            this.type = type;
            this.id = id;
            this.name = name;
        }

        boolean searchable() {
            return extras.contains("search");
        }

        /** Shown as a row by itself: it needs nothing (search, a genre) to answer. */
        boolean browsable() {
            for (String r : required) if (!r.equals("skip")) return false;
            return true;
        }

        boolean pages() {
            return extras.contains("skip");
        }
    }

    static final class Resource {
        final String name;
        /** Empty: the add-on's own types and prefixes apply. */
        final List<String> types = new ArrayList<>(), prefixes = new ArrayList<>();

        Resource(String name) {
            this.name = name;
        }
    }

    static final class Addon {
        /** The manifest's address, as installed. */
        final String url;
        final JSONObject manifest;
        final String id, name, version, description, logo;
        final List<String> types = new ArrayList<>(), prefixes = new ArrayList<>();
        final List<Catalog> catalogs = new ArrayList<>();
        final List<Resource> resources = new ArrayList<>();
        final boolean needsSetup, configurable;

        /** Its picture for a list: its logo, else its background, made whole when the add-on gives it from its own
         *  address ("/logo.png"); a drawing the TV can't show (SVG) passed over (the owner, 2026-12-20: no pictures). */
        String picture() {
            for (String k : new String[]{"logo", "background", "icon"}) {
                String u = manifest.optString(k, "").trim();
                if (u.isEmpty() || u.toLowerCase(java.util.Locale.ROOT).contains(".svg") || u.startsWith("data:image/svg")) continue;
                if (u.startsWith("//")) u = "https:" + u;
                else if (u.startsWith("/")) {
                    try {
                        java.net.URL b = new java.net.URL(url);
                        u = b.getProtocol() + "://" + b.getAuthority() + u;
                    } catch (Exception e) {
                        continue;
                    }
                } else if (!u.startsWith("http") && !u.startsWith("data:")) {
                    try {
                        u = new java.net.URL(new java.net.URL(url), u).toString();
                    } catch (Exception e) {
                        continue;
                    }
                }
                return u;
            }
            return "";
        }

        Addon(String url, JSONObject m) {
            this.url = url;
            manifest = m;
            id = m.optString("id", url);
            name = m.optString("name", id);
            version = m.optString("version", "");
            description = m.optString("description", "");
            logo = m.optString("logo", "");
            strings(m.optJSONArray("types"), types);
            strings(m.optJSONArray("idPrefixes"), prefixes);
            JSONArray cs = m.optJSONArray("catalogs");
            for (int i = 0; cs != null && i < cs.length(); i++) {
                JSONObject c = cs.optJSONObject(i);
                if (c == null || c.optString("type").isEmpty() || c.optString("id").isEmpty()) continue;
                Catalog k = new Catalog(c.optString("type"), c.optString("id"), c.optString("name", c.optString("id")));
                JSONArray ex = c.optJSONArray("extra");
                if (ex != null) {
                    for (int j = 0; j < ex.length(); j++) {
                        JSONObject e = ex.optJSONObject(j);
                        if (e == null) continue;
                        String n = e.optString("name");
                        if (n.isEmpty()) continue;
                        k.extras.add(n);
                        if (e.optBoolean("isRequired")) k.required.add(n);
                        if (n.equals("genre")) strings(e.optJSONArray("options"), k.genres);
                    }
                }
                // the older way of saying the same
                strings(c.optJSONArray("extraSupported"), k.extras);
                strings(c.optJSONArray("extraRequired"), k.required);
                k.extras.addAll(k.required);
                catalogs.add(k);
            }
            JSONArray rs = m.optJSONArray("resources");
            for (int i = 0; rs != null && i < rs.length(); i++) {
                Object o = rs.opt(i);
                if (o instanceof String) {
                    resources.add(new Resource((String) o));
                } else if (o instanceof JSONObject) {
                    JSONObject r = (JSONObject) o;
                    Resource res = new Resource(r.optString("name"));
                    strings(r.optJSONArray("types"), res.types);
                    strings(r.optJSONArray("idPrefixes"), res.prefixes);
                    resources.add(res);
                }
            }
            JSONObject hints = m.optJSONObject("behaviorHints");
            needsSetup = hints != null && hints.optBoolean("configurationRequired");
            configurable = hints != null && hints.optBoolean("configurable");
        }

        /** Where its routes start: the manifest's address without {@code /manifest.json}. */
        String base() {
            return baseOf(url);
        }

        /** It answers {@code resource} for things of {@code type} whose id is {@code id} (null: any id). */
        boolean serves(String resource, String type, String id) {
            for (Resource r : resources) {
                if (!r.name.equals(resource)) continue;
                List<String> ts = r.types.isEmpty() ? types : r.types;
                List<String> ps = r.prefixes.isEmpty() ? prefixes : r.prefixes;
                if (!ts.isEmpty() && !ts.contains(type)) continue;
                if (id == null || ps.isEmpty()) return true;
                for (String p : ps) if (id.startsWith(p)) return true;
            }
            return false;
        }

        /** What it gives, for its line in the list: "Catalogs · Streams · Films, Series". */
        String gives() {
            List<String> r = new ArrayList<>();
            for (Resource x : resources) if (!r.contains(x.name)) r.add(x.name);
            StringBuilder b = new StringBuilder();
            for (String s : r) b.append(b.length() > 0 ? " · " : "").append(s);
            if (!types.isEmpty()) {
                b.append(b.length() > 0 ? "  —  " : "");
                for (int i = 0; i < types.size(); i++) b.append(i > 0 ? ", " : "").append(types.get(i));
            }
            return b.toString();
        }
    }

    /** A title in a catalog: enough for its poster. */
    static final class Preview {
        final String id, type, name, poster, shape, year;
        final JSONObject raw;

        Preview(JSONObject o, String fallbackType) {
            raw = o;
            id = o.optString("id");
            type = o.optString("type", fallbackType);
            name = o.optString("name", id);
            poster = o.optString("poster", "");
            shape = o.optString("posterShape", "poster");
            year = o.optString("releaseInfo", "");
        }
    }

    /** One episode (or, for a channel, one video). */
    static final class Video {
        final String id, title, released, thumbnail, overview, runtime, rating;
        final int season, episode;

        Video(JSONObject o) {
            runtime = o.optString("runtime", "");
            rating = o.optString("rating", o.optString("imdbRating", ""));
            id = o.optString("id");
            title = o.optString("title", o.optString("name", ""));
            released = o.optString("released", "");
            thumbnail = o.optString("thumbnail", "");
            overview = o.optString("overview", o.optString("description", ""));
            season = o.optInt("season", 0);
            episode = o.optInt("episode", o.optInt("number", 0));
        }
    }

    /** A title's details. */
    static final class Meta {
        final String id, type, name, poster, background, logo, description, year, rating, runtime, genres;
        final List<Video> videos = new ArrayList<>();
        /** All the add-on said, for what only some give (cast, directors, trailers). */
        final JSONObject raw;

        Meta(JSONObject o, String fallbackType) {
            raw = o;
            id = o.optString("id");
            type = o.optString("type", fallbackType);
            name = o.optString("name", id);
            poster = o.optString("poster", "");
            background = o.optString("background", "");
            logo = o.optString("logo", "");
            description = o.optString("description", "");
            year = o.optString("releaseInfo", o.optString("year", ""));
            rating = o.optString("imdbRating", "");
            runtime = o.optString("runtime", "");
            List<String> g = new ArrayList<>();
            strings(o.optJSONArray("genres"), g);
            if (g.isEmpty()) strings(o.optJSONArray("genre"), g);
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < g.size() && i < 3; i++) b.append(i > 0 ? ", " : "").append(g.get(i));
            genres = b.toString();
            JSONArray vs = o.optJSONArray("videos");
            for (int i = 0; vs != null && i < vs.length(); i++) {
                JSONObject v = vs.optJSONObject(i);
                if (v != null && !v.optString("id").isEmpty()) videos.add(new Video(v));
            }
            Collections.sort(videos, (a, b2) -> a.season != b2.season ? Integer.compare(a.season, b2.season) : Integer.compare(a.episode, b2.episode));
        }

        /** The seasons it has, in order; specials (season 0) last. */
        List<Integer> seasons() {
            List<Integer> s = new ArrayList<>();
            for (Video v : videos) if (!s.contains(v.season)) s.add(v.season);
            if (s.remove(Integer.valueOf(0))) s.add(0);
            return s;
        }
    }

    /** A way to play something, as one add-on found it. */
    static final class Stream {
        final String addon, name, title, url, ytId, infoHash, externalUrl, filename;
        final int fileIdx;
        /** The file's own size (bytes, 0 not said) and the add-on's group for the same release across episodes. */
        final long videoSize;
        final String bingeGroup;
        final List<String> trackers = new ArrayList<>();
        final java.util.Map<String, String> headers = new java.util.LinkedHashMap<>();
        /** Subtitles the stream itself carries ({url, lang, add-on}), as Nuvio shows them. */
        final List<String[]> subs = new ArrayList<>();

        Stream(String addon, JSONObject o) {
            this.addon = addon;
            name = o.optString("name", addon);
            title = o.optString("description", o.optString("title", ""));
            url = o.optString("url", "");
            ytId = o.optString("ytId", "");
            infoHash = o.optString("infoHash", "").toLowerCase(Locale.ROOT);
            externalUrl = o.optString("externalUrl", "");
            fileIdx = o.optInt("fileIdx", -1);
            JSONArray src = o.optJSONArray("sources");
            for (int i = 0; src != null && i < src.length(); i++) {
                String s = src.optString(i);
                if (s.startsWith("tracker:")) trackers.add(s.substring(8));
            }
            JSONArray sb = o.optJSONArray("subtitles");
            for (int i = 0; sb != null && i < sb.length(); i++) {
                JSONObject x = sb.optJSONObject(i);
                if (x != null && !x.optString("url", "").isEmpty()) subs.add(new String[]{x.optString("url"), x.optString("lang", x.optString("id", "")), addon});
            }
            JSONObject hints = o.optJSONObject("behaviorHints");
            filename = hints != null ? hints.optString("filename", "") : "";
            videoSize = hints != null ? hints.optLong("videoSize", 0) : 0;
            bingeGroup = hints != null ? hints.optString("bingeGroup", "") : "";
            JSONObject proxy = hints != null ? hints.optJSONObject("proxyHeaders") : null;
            JSONObject req = proxy != null ? proxy.optJSONObject("request") : null;
            if (req != null) {
                JSONArray names = req.names();
                for (int i = 0; names != null && i < names.length(); i++) headers.put(names.optString(i), req.optString(names.optString(i)));
            }
        }

        boolean torrent() {
            return url.isEmpty() && !infoHash.isEmpty();
        }

        /** A magnet link for a torrent stream, with the trackers it named. */
        String magnet() {
            StringBuilder b = new StringBuilder("magnet:?xt=urn:btih:").append(infoHash);
            String dn = !filename.isEmpty() ? filename : name;
            b.append("&dn=").append(enc(dn));
            for (String t : trackers) b.append("&tr=").append(enc(t));
            return b.toString();
        }
    }

    // ---- the add-ons kept on this profile ----------------------------------------------------

    /** The add-ons installed, in their order; Cinemeta the first time. */
    /** The add-ons that are on (the ones switched off in Settings are left out everywhere: the owner, 2026-12-20). */
    static synchronized List<Addon> installed(Context c) {
        java.util.Set<String> off = offSet(c);
        List<Addon> out = new ArrayList<>();
        for (Addon a : all(c)) if (!off.contains(a.url)) out.add(a);
        return out;
    }

    private static final String OFF = "play_addons_off";

    /** The add-ons switched off: kept, in their place, but not asked for anything. */
    static java.util.Set<String> offSet(Context c) {
        return new java.util.HashSet<>(Prefs.of(c).getStringSet(OFF, java.util.Collections.emptySet()));
    }

    static boolean isOn(Context c, String url) {
        return !offSet(c).contains(url);
    }

    static synchronized void setOn(Context c, String url, boolean on) {
        java.util.Set<String> s = offSet(c);
        if (on) s.remove(url);
        else s.add(url);
        Prefs.of(c).edit().putStringSet(OFF, s).apply();
    }

    /** Every add-on, on or off, in order. */
    static synchronized List<Addon> all(Context c) {
        SharedPreferences sp = Prefs.of(c);
        List<Addon> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp.getString(KEY, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o != null && o.optJSONObject("manifest") != null) out.add(new Addon(o.optString("url"), o.optJSONObject("manifest")));
            }
        } catch (JSONException ignored) {
        }
        return out;
    }

    /** Cinemeta once, in the background, the first time the screen opens on this profile; true when it was added now. */
    static boolean seed(Context c) throws IOException {
        if (Prefs.of(c).getBoolean(SEEDED, false)) return false;
        install(c, CINEMETA);
        Prefs.of(c).edit().putBoolean(SEEDED, true).apply();
        return true;
    }

    static synchronized void save(Context c, List<Addon> list) {
        JSONArray a = new JSONArray();
        for (Addon x : list) {
            try {
                a.put(new JSONObject().put("url", x.url).put("manifest", x.manifest));
            } catch (JSONException ignored) {
            }
        }
        Prefs.of(c).edit().putString(KEY, a.toString()).apply();
    }

    /**
     * Fetches the manifest at {@code typed} (a manifest's address, a stremio:// link, or the
     * add-on's address without /manifest.json) and keeps it; one already there is updated in place.
     */
    /** OpenSubtitles' own free subtitles add-on (no account), used when none of the person's gives subtitles. */
    static final String OPEN_SUBS = "https://opensubtitles-v3.strem.io/manifest.json";
    private static volatile Addon openSubs;

    /** That add-on, read once (not installed: it isn't in the list of add-ons). Off the main thread. */
    static Addon openSubs() throws IOException {
        // read without holding Stremio's lock: the add-ons' list, wanted on the screen's thread, never waits on it
        Addon had = openSubs;
        if (had != null) return had;
        try {
            return openSubs = new Addon(OPEN_SUBS, new JSONObject(PlayNet.text(OPEN_SUBS, MAX_JSON)));
        } catch (JSONException e) {
            throw new PlayNet.Failed("not an add-on", 0);
        }
    }

    static Addon install(Context c, String typed) throws IOException {
        String url = manifestUrl(typed);
        if (url == null) throw new PlayNet.Failed("not an address", 0);
        JSONObject m;
        try {
            m = new JSONObject(PlayNet.text(url, MAX_JSON));
        } catch (JSONException e) {
            throw new PlayNet.Failed("not an add-on", 0);
        }
        if (m.optString("id").isEmpty() || m.optJSONArray("resources") == null) throw new PlayNet.Failed("not an add-on", 0);
        Addon a = new Addon(url, m);
        synchronized (Stremio.class) {
            List<Addon> list = all(c);
            boolean replaced = false;
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i).url.equals(url)) {
                    list.set(i, a);
                    replaced = true;
                }
            }
            if (!replaced) list.add(a);
            save(c, list);
        }
        return a;
    }

    static synchronized void remove(Context c, String url) {
        List<Addon> list = all(c);
        for (int i = list.size() - 1; i >= 0; i--) if (list.get(i).url.equals(url)) list.remove(i);
        save(c, list);
    }

    /** Moves an add-on one place earlier: its streams and catalogs come first. */
    static synchronized void raise(Context c, String url) {
        List<Addon> list = all(c);
        for (int i = 1; i < list.size(); i++) {
            if (list.get(i).url.equals(url)) {
                Collections.swap(list, i, i - 1);
                break;
            }
        }
        save(c, list);
    }

    // ---- addresses ---------------------------------------------------------------------------

    /** What someone typed or pasted, as a manifest's https address; null when it can't be one. */
    static String manifestUrl(String typed) {
        if (typed == null) return null;
        String s = typed.trim();
        if (s.isEmpty() || s.contains(" ")) return null;
        if (s.startsWith("stremio://")) s = "https://" + s.substring("stremio://".length());
        if (!s.startsWith("http://") && !s.startsWith("https://")) s = "https://" + s;
        int q = s.indexOf('?');
        String query = q >= 0 ? s.substring(q) : "";
        if (q >= 0) s = s.substring(0, q);
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        if (!s.endsWith("/manifest.json")) s = s + "/manifest.json";
        // just a scheme and nothing else isn't an address
        if (s.length() <= "https:///manifest.json".length()) return null;
        return s + query;
    }

    static String baseOf(String manifestUrl) {
        String s = manifestUrl;
        int q = s.indexOf('?');
        if (q >= 0) s = s.substring(0, q);
        if (s.endsWith("/manifest.json")) s = s.substring(0, s.length() - "/manifest.json".length());
        return s;
    }

    /** {@code base}/{@code resource}/{@code type}/{@code id}[/{@code extra}].json, each part encoded. */
    static String route(String base, String resource, String type, String id, String extra) {
        // ids keep their colons (tt0903747:1:2), as Stremio itself sends them
        StringBuilder b = new StringBuilder(base).append('/').append(resource).append('/').append(enc(type)).append('/').append(enc(id).replace("%3A", ":"));
        if (extra != null && !extra.isEmpty()) b.append('/').append(extra);
        return b.append(".json").toString();
    }

    /** "search=the%20bear&skip=100": a catalog's extras, as its route takes them. */
    static String extra(String... pairs) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            if (pairs[i + 1] == null || pairs[i + 1].isEmpty()) continue;
            b.append(b.length() > 0 ? "&" : "").append(pairs[i]).append('=').append(enc(pairs[i + 1]));
        }
        return b.toString();
    }

    static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            return s;
        }
    }

    // ---- asking add-ons ----------------------------------------------------------------------

    /** Catalog pages kept a while (a search never): Movies opens and comes back at once. */
    private static final java.util.Map<String, Object[]> pages = new java.util.HashMap<>();
    private static final long PAGE_MS = 20 * 60_000L, DISK_MS = 6 * 3600_000L;
    /** Where pages are kept between runs; set by Play. */
    static volatile java.io.File pageDir;

    static List<Preview> catalog(Addon a, Catalog k, String search, int skip) throws IOException {
        return catalog(a, k, search, skip, null);
    }

    /** A catalog's page, of one genre when {@code genre} is given (one of the catalog's own). */
    static List<Preview> catalog(Addon a, Catalog k, String search, int skip, String genre) throws IOException {
        String ex = genre != null && !genre.isEmpty()
                ? extra("genre", genre, "skip", skip > 0 ? String.valueOf(skip) : null)
                : extra("search", search, "skip", skip > 0 ? String.valueOf(skip) : null);
        String url = route(a.base(), "catalog", k.type, k.id, ex);
        // a live catalog (events, channels): its games come and go, so kept 2 minutes, never from the disk
        // (the owner, 2026-12-04, had to update the add-on by hand to see them again)
        JSONObject o = search != null ? json(url) : page(url, live(a, k));
        List<Preview> out = new ArrayList<>();
        JSONArray metas = o.optJSONArray("metas");
        for (int i = 0; metas != null && i < metas.length(); i++) {
            JSONObject m = metas.optJSONObject(i);
            if (m != null && !m.optString("id").isEmpty()) out.add(new Preview(m, k.type));
        }
        return out;
    }

    /** The details from the first add-on that has them for this id; null when none does. */
    static Meta meta(List<Addon> addons, String type, String id) {
        for (Addon a : addons) {
            if (!a.serves("meta", type, id)) continue;
            try {
                JSONObject m = json(route(a.base(), "meta", type, id, null)).optJSONObject("meta");
                if (m != null) return new Meta(m, type);
            } catch (IOException ignored) {
            }
        }
        return null;
    }

    /** An add-on's subtitles for a title ({@code subtitles} resource): url, language. */
    static List<String[]> subtitles(Addon a, String type, String id) throws IOException {
        List<String[]> out = new ArrayList<>();
        JSONArray arr = json(route(a.base(), "subtitles", type, id, null)).optJSONArray("subtitles");
        for (int i = 0; arr != null && i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null || o.optString("url", "").isEmpty()) continue;
            out.add(new String[]{o.optString("url"), o.optString("lang", o.optString("id", "")), a.name});
        }
        return out;
    }

    static List<Stream> streams(Addon a, String type, String id) throws IOException {
        JSONArray s = json(route(a.base(), "stream", type, id, null)).optJSONArray("streams");
        List<Stream> out = new ArrayList<>();
        for (int i = 0; s != null && i < s.length(); i++) {
            JSONObject o = s.optJSONObject(i);
            if (o == null) continue;
            Stream x = new Stream(a.name, o);
            if (!x.url.isEmpty() || !x.infoHash.isEmpty() || !x.externalUrl.isEmpty() || !x.ytId.isEmpty()) out.add(x);
        }
        return out;
    }

    /**
     * Sources asked for before they're wanted: {when, the asking}. A title's page opened, a card of Continue watching
     * rested on, the next episode: Play joins an asking still on, so it never starts over (the owner, 2026-12-28: "a bit
     * quicker when I press play or resume"). Links go stale.
     */
    private static final java.util.Map<String, Object[]> readied = new java.util.concurrent.ConcurrentHashMap<>();
    private static final long READY_MS = 10 * 60_000L;

    private static String readyKey(Addon a, String type, String id) {
        return a.url + "\n" + type + "\n" + id;
    }

    private static boolean fresh(Object[] r) {
        return r != null && android.os.SystemClock.elapsedRealtime() - (Long) r[0] <= READY_MS;
    }

    /** {@code a}'s sources just asked for, for the Watch about to want them ({@link #readied}). */
    static void keepReady(Addon a, String type, String id, final List<Stream> l) {
        java.util.concurrent.FutureTask<List<Stream>> f = new java.util.concurrent.FutureTask<>(() -> l);
        f.run();
        readied.put(readyKey(a, type, id), new Object[]{android.os.SystemClock.elapsedRealtime(), f});
    }

    /** {@code id}'s sources asked of each add-on quietly, kept for {@link #readied}; not again while they're fresh. */
    static void ready(final Context app, final String type, final String id) {
        for (java.util.Iterator<Object[]> i = readied.values().iterator(); i.hasNext(); ) if (!fresh(i.next())) i.remove();
        // a few titles' worth, no more: links are of no use kept
        if (readied.size() > 60) readied.clear();
        for (final Addon a : installed(app)) {
            if (!a.serves("stream", type, id)) continue;
            final String key = readyKey(a, type, id);
            if (readied.containsKey(key)) continue;
            final java.util.concurrent.FutureTask<List<Stream>> f = new java.util.concurrent.FutureTask<>(() -> streams(a, type, id));
            readied.put(key, new Object[]{android.os.SystemClock.elapsedRealtime(), f});
            new SafeThread(() -> {
                f.run();
                try {
                    if (!f.get().isEmpty()) return;
                } catch (InterruptedException | java.util.concurrent.ExecutionException ignored) {
                    // asked again when it's wanted, and noted then
                }
                readied.remove(key);
            }, "sources ready").start();
        }
    }

    /** The same, left for Play to take; empty when none was asked or none came. */
    @SuppressWarnings("unchecked")
    static List<Stream> peek(Addon a, String type, String id) {
        Object[] r = readied.get(readyKey(a, type, id));
        if (!fresh(r)) return new ArrayList<>();
        try {
            return ((java.util.concurrent.Future<List<Stream>>) r[1]).get(20, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException | java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
            return new ArrayList<>();
        }
    }

    /** What {@code a} gave for {@code id} a little before, once, waited for when it's still answering; null: ask it. */
    @SuppressWarnings("unchecked")
    static List<Stream> readied(Addon a, String type, String id) {
        Object[] r = readied.remove(readyKey(a, type, id));
        if (!fresh(r)) return null;
        try {
            List<Stream> l = ((java.util.concurrent.Future<List<Stream>>) r[1]).get(20, java.util.concurrent.TimeUnit.SECONDS);
            return l.isEmpty() ? null : l;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
            return null;
        }
    }

    /** A catalog of live things (an add-on's events or channels), not films or series. */
    static boolean live(String type) {
        return !type.equals("movie") && !type.equals("series") && !type.equals("anime");
    }

    /** A catalog of live things that come and go: any kind but films and series, and a film or series kind too when
     *  its name, id or its add-on's name says live, sports, events or channels (the owner, 2026-12-15: two Live Sports
     *  add-ons weren't read again; some list their games as films). */
    static boolean live(Addon a, Catalog k) {
        if (live(k.type)) return true;
        String w = " " + (a.name + " " + k.name + " " + k.id).toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", " ") + " ";
        return LIVE_WORDS.matcher(w).find();
    }

    private static final java.util.regex.Pattern LIVE_WORDS =
            java.util.regex.Pattern.compile(" (live|sports?|events?|channels?|tv|ppv|deportes|vivo|matches|games) ");

    private static final long LIVE_MS = 2 * 60_000L;

    private static JSONObject page(String url, boolean live) throws IOException {
        long now = System.currentTimeMillis();
        synchronized (pages) {
            Object[] kept = pages.get(url);
            if (kept != null && now - (Long) kept[0] < (live ? LIVE_MS : PAGE_MS)) return (JSONObject) kept[1];
        }
        java.io.File dir = live ? null : pageDir, f = dir == null ? null : new java.io.File(dir, "cat-" + Integer.toHexString(url.hashCode()) + ".json");
        JSONObject o = null;
        if (f != null && f.isFile() && now - f.lastModified() < DISK_MS) {
            try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
                o = new JSONObject(new String(PlayNet.read(in, MAX_JSON), "UTF-8"));
                // read from the last run: shown now, asked again in the background for next time
                final java.io.File ff = f;
                if (now - f.lastModified() > PAGE_MS) new Thread(() -> fresh(url, ff), "catalog").start();
            } catch (IOException | JSONException | RuntimeException e) {
                o = null;
            }
        }
        if (o == null) o = fresh(url, f);
        if (o == null) throw new PlayNet.Failed("no answer", 0);
        synchronized (pages) {
            if (pages.size() > 80) pages.clear();
            pages.put(url, new Object[]{now, o});
        }
        return o;
    }

    private static JSONObject fresh(String url, java.io.File f) {
        try {
            String t = PlayNet.text(url, MAX_JSON);
            JSONObject o = new JSONObject(t);
            if (f != null) {
                try (java.io.FileOutputStream out = new java.io.FileOutputStream(f)) {
                    out.write(t.getBytes("UTF-8"));
                } catch (IOException ignored) {
                }
            }
            return o;
        } catch (IOException | JSONException e) {
            return null;
        }
    }

    private static JSONObject json(String url) throws IOException {
        try {
            return new JSONObject(PlayNet.text(url, MAX_JSON));
        } catch (JSONException e) {
            throw new PlayNet.Failed("bad answer", 0);
        }
    }

    private static void strings(JSONArray a, List<String> into) {
        for (int i = 0; a != null && i < a.length(); i++) {
            String s = a.optString(i, "");
            if (!s.isEmpty() && !into.contains(s)) into.add(s);
        }
    }
}
