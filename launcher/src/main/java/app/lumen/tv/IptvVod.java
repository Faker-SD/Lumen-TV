package app.lumen.tv;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * The IPTV list's own movies and series (an Xtream list's VOD) as rows in Movies, when chosen in Settings →
 * Movies (owner, 2026-12-01), as the phone has them. Read once a day and kept on the TV; a title's address
 * holds the password, so it's made only to play it, never kept or shown.
 */
final class IptvVod {
    private IptvVod() { }

    /** Settings → Movies: the IPTV's movies and series as rows. */
    static final String ON = "iptv_movies";
    /** Add-ons off: Lumen's catalog and spotlight, the IPTV playing them (on, the default), or the provider's own rows. */
    static final String LUMEN_ROWS = "movies_lumen_rows";
    /** The provider's own Movies: "rows", "grid" or "list" (the owner, 2026-12-23: as the phone and the PC). */
    static final String VIEW = "iptv_view";
    /** The provider's own Movies' order: "new", "az" or "year". */
    static final String SORT = "iptv_sort";

    static boolean lumenRows(Context c) {
        return Prefs.of(c).getBoolean(LUMEN_ROWS, true);
    }
    /** Ids: "iptv:m:<list>:<stream>:<ext>" for a film, "iptv:s:<list>:<series>" for a series. */
    static final String PREFIX = "iptv:";

    /** Settings → Movies: add-ons off for Movies, to see it with the IPTV's own films only (the owner, 2026-12-23). */
    static final String ADDONS_OFF = "movies_addons_off";

    /** Settings → Movies → Languages: the languages kept ("EN", "ES"; "" for no mark); none kept is all. */
    static final String LANGS = "iptv_langs";

    static java.util.Set<String> langs(Context c) {
        return new java.util.HashSet<>(Prefs.of(c).getStringSet(LANGS, new java.util.HashSet<>()));
    }

    static void setLangs(Context c, java.util.Set<String> l) {
        Prefs.of(c).edit().putStringSet(LANGS, new java.util.HashSet<>(l)).apply();
        synchronized (LOCK) {
            movies = null;
        }
    }

    /** Every language the catalog comes in, with how many titles, most first (read when it isn't yet). */
    static java.util.LinkedHashMap<String, Integer> languages(Context c) {
        synchronized (LOCK) {
            if (movies == null || System.currentTimeMillis() - readAt > 6 * 3600_000L) read(c);
            List<Map.Entry<String, Integer>> l = new ArrayList<>(langCounts.entrySet());
            Collections.sort(l, (a, b) -> b.getValue() - a.getValue());
            java.util.LinkedHashMap<String, Integer> out = new java.util.LinkedHashMap<>();
            for (Map.Entry<String, Integer> e : l) out.put(e.getKey(), e.getValue());
            return out;
        }
    }

    /** The provider's categories with titles in the languages kept, in its order: [kind, id, name]. */
    static List<String[]> categories(Context c, boolean wantSeries) {
        synchronized (LOCK) {
            if (movies == null || System.currentTimeMillis() - readAt > 6 * 3600_000L) read(c);
            List<String[]> out = new ArrayList<>();
            for (String[] k : cats) if (k[0].equals(wantSeries ? "s" : "m")) out.add(k);
            return out;
        }
    }

    /**
     * The IPTV's films or series whose name has every word typed (the owner, 2026-12-23: with add-ons off, Search
     * finds only these), read from the kept catalog a title at a time; the first 60, in the languages kept.
     */
    static List<Stremio.Preview> search(Context c, String q, boolean wantSeries) {
        final String[] words = q.toLowerCase(java.util.Locale.ROOT).trim().split("\\s+");
        final java.util.Set<String> kept = langs(c);
        final List<Row> found = new ArrayList<>();
        for (M3u.Playlist p : M3u.shown(c)) {
            if (!p.xtream() || found.size() >= 60) continue;
            Take take = r -> {
                if (found.size() >= 60) return;
                String n = r.name.toLowerCase(java.util.Locale.ROOT);
                for (String w : words) if (!w.isEmpty() && !n.contains(w)) return;
                if (!kept.isEmpty() && !kept.contains(VodLang.leading(r.name)) && !kept.contains(VodLang.of(r.name, null))) return;
                r.id = wantSeries ? "iptv:s:" + p.id + ":" + r.id : "iptv:m:" + p.id + ":" + r.id + ":" + (r.ext.isEmpty() ? "mp4" : r.ext);
                found.add(r);
            };
            if (wantSeries) each(part(c, p, "get_series"), "series_id", "cover", "last_modified", take);
            else each(part(c, p, "get_vod_streams"), "stream_id", "stream_icon", "added", take);
        }
        reading = false;
        List<Stremio.Preview> out = new ArrayList<>();
        for (Row r : found) {
            Stremio.Preview pr = preview(r.id, wantSeries ? "series" : "movie", r.name, r.poster, r.year);
            if (pr != null) out.add(pr);
        }
        return out;
    }

    /**
     * A search of the names' index: quick, and a film the IPTV has several times (languages, 4K) is one poster,
     * the version in a language kept standing for it (the owner, 2026-12-23: the other versions are offered at
     * Play). Off the main thread.
     */
    static List<Stremio.Preview> find(Context c, String q, boolean wantSeries) {
        final String[] words = bare(q).split("\\s+");
        final java.util.Set<String> kept = langs(c);
        java.util.LinkedHashMap<String, String[]> best = new java.util.LinkedHashMap<>();
        for (M3u.Playlist p : M3u.shown(c)) {
            if (!p.xtream()) continue;
            File idx = index(c, p, wantSeries);
            if (idx == null) continue;
            try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(new FileInputStream(idx), StandardCharsets.UTF_8), 1 << 16)) {
                String line;
                lines:
                while ((line = r.readLine()) != null) {
                    int tab = line.indexOf('\t');
                    if (tab <= 0) continue;
                    String b = line.substring(0, tab);
                    for (String w : words) if (!w.isEmpty() && !b.contains(w)) continue lines;
                    String[] f = line.split("\t", -1);
                    if (f.length < 6) continue;
                    String[] had = best.get(b);
                    if (had == null) {
                        if (best.size() >= 60) continue;
                        best.put(b, f);
                    } else if (rank(f[2], kept) < rank(had[2], kept)) best.put(b, f);
                }
            } catch (IOException e) {
                Trouble.note("VOD", "the names' index couldn't be read");
            }
        }
        List<Stremio.Preview> out = new ArrayList<>();
        for (String[] f : best.values()) {
            Stremio.Preview pr = preview(f[1], wantSeries ? "series" : "movie", f[3], f[4], f[5]);
            if (pr != null) out.add(pr);
        }
        return out;
    }

    /** A name without the provider's marks: "EN - Dune (2021) 4K" is "dune". */
    static String bare(String name) {
        String n = name == null ? "" : name;
        n = n.replaceFirst("^\\s*[\\[(|]?\\s*[A-Za-z]{2,7}\\s*[\\])|:\\-\u2013]+\\s*", "");
        n = n.replaceAll("\\[[^\\]]*\\]", " ").replaceAll("\\((19|20)\\d\\d\\)", " ")
                .replaceAll("(?i)\\b(MULTI(-?SUB)?|DUB(BED)?|SUB(BED)?|4K|UHD|FHD|1080P|720P|HDR|HEVC|H\\.?265|VOSTFR|VF)\\b", " ");
        return n.toLowerCase(java.util.Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").replaceFirst("^the ", "").trim();
    }

    /**
     * The IPTV's own copies of a title of Lumen's catalogs (the owner, 2026-12-23: Lumen's rows, the IPTV plays):
     * every one whose name, without the provider's marks, is the same; those in a language kept first. Each is
     * [id ("iptv:m:…" / "iptv:s:…"), language ("EN", "" unmarked), the provider's own name]. Looked up in a small index
     * of names kept on the TV (made once from the catalog, a few seconds), so a lookup is quick. Off the main thread.
     */
    static List<String[]> copies(Context c, String name, boolean wantSeries) {
        final String want = bare(name);
        List<String[]> out = new ArrayList<>();
        if (want.isEmpty()) return out;
        final java.util.Set<String> kept = langs(c);
        for (M3u.Playlist p : M3u.shown(c)) {
            if (!p.xtream()) continue;
            File idx = index(c, p, wantSeries);
            if (idx == null) continue;
            try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(new FileInputStream(idx), StandardCharsets.UTF_8), 1 << 16)) {
                String line;
                String head = want + "\t";
                while ((line = r.readLine()) != null) {
                    if (!line.startsWith(head)) continue;
                    String[] f = line.split("\t", -1);
                    if (f.length >= 4) out.add(new String[]{f[1], f[2], f[3]});
                }
            } catch (IOException e) {
                Trouble.note("VOD", "the names' index couldn't be read");
            }
        }
        // a language kept first, then English, then the rest as the provider has them
        java.util.Collections.sort(out, (a, b) -> Integer.compare(rank(a[1], kept), rank(b[1], kept)));
        return out;
    }

    private static int rank(String lang, java.util.Set<String> kept) {
        if (!kept.isEmpty() && kept.contains(lang)) return 0;
        if (kept.isEmpty() && "EN".equals(lang)) return 0;
        if (lang.isEmpty()) return 2;
        return kept.isEmpty() || kept.contains(lang) ? 1 : 3;
    }

    /** Each list's names index made now if it isn't there or is older than the catalog. Off the main thread. */
    static void warm(Context c) {
        // one at a time: Movies made again twice (a setting turned off and on) made two, both reading the catalog
        if (!WARMING.compareAndSet(false, true)) return;
        try {
        for (M3u.Playlist p : M3u.shown(c)) {
            if (!p.xtream()) continue;
            index(c, p, false);
            index(c, p, true);
        }
        } finally {
            WARMING.set(false);
        }
    }

    private static final java.util.concurrent.atomic.AtomicBoolean WARMING = new java.util.concurrent.atomic.AtomicBoolean();

    /** One list's names index, made again when its catalog file is newer: "bare\tid\tlang\tname" per line. */
    private static synchronized File index(Context c, M3u.Playlist p, final boolean wantSeries) {
        File src = part(c, p, wantSeries ? "get_series" : "get_vod_streams");
        if (src == null || !src.isFile()) return null;
        File idx = new File(c.getFilesDir(), src.getName() + ".names2");
        if (idx.isFile() && idx.lastModified() >= src.lastModified()) return idx;
        File tmp = new File(c.getFilesDir(), src.getName() + ".names.tmp");
        final Map<String, String> cats = new java.util.HashMap<>();
        try {
            org.json.JSONArray a = new org.json.JSONArray(small(part(c, p, wantSeries ? "get_series_categories" : "get_vod_categories")));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o != null) cats.put(o.optString("category_id"), o.optString("category_name", ""));
            }
        } catch (JSONException | IOException | RuntimeException ignored) {
        }
        try (java.io.Writer w = new java.io.BufferedWriter(new java.io.OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8), 1 << 16)) {
            final java.io.Writer out = w;
            each(src, wantSeries ? "series_id" : "stream_id", wantSeries ? "cover" : "stream_icon", wantSeries ? "last_modified" : "added", r -> {
                String id = wantSeries ? "iptv:s:" + p.id + ":" + r.id : "iptv:m:" + p.id + ":" + r.id + ":" + (r.ext.isEmpty() ? "mp4" : r.ext);
                String clean = r.name.replace('\t', ' ').replace('\n', ' ');
                try {
                    out.write(bare(r.name) + "\t" + id + "\t" + VodLang.of(r.name, cats.get(r.cat)) + "\t" + clean + "\t" + r.poster.replace('\t', ' ') + "\t" + r.year + "\n");
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            });
        } catch (IOException | RuntimeException e) {
            Trouble.note("VOD", "the names' index couldn't be made");
            return null;
        } finally {
            reading = false;
        }
        if (!tmp.renameTo(idx)) return null;
        return idx;
    }

    /** One category's newest titles. */
    static List<Stremio.Preview> inCategory(Context c, String kindAndId) {
        synchronized (LOCK) {
            List<Stremio.Preview> l = catTitles.get(kindAndId);
            return l == null ? new ArrayList<>() : new ArrayList<>(l);
        }
    }

    static boolean on(Context c) {
        return Prefs.of(c).getBoolean(ON, false) || addonsOff(c);
    }

    static boolean addonsOff(Context c) {
        return Prefs.of(c).getBoolean(ADDONS_OFF, false);
    }

    static boolean is(String id) {
        return id != null && id.startsWith(PREFIX);
    }

    private static final Object LOCK = new Object();

    /** How far a read is, for the row's "loading" line (the owner, 2026-12-23: how much, out of 100%). */
    private static volatile int stepAt, readPct, readCount;
    private static volatile boolean fetching, reading;

    /** "Downloading…", "Reading movies 45% · 31,208 titles", or "" when nothing is being read. */
    static String progress(Context c) {
        if (fetching) return c.getString(R.string.iptv_fetching);
        if (!reading) return "";
        return c.getString(stepAt == 0 ? R.string.iptv_reading_movies : R.string.iptv_reading_series, readPct, String.format(java.util.Locale.getDefault(), "%,d", readCount));
    }
    private static List<Stremio.Preview> movies, series;
    private static Map<String, Integer> langCounts = new java.util.HashMap<>();
    /** [kind "m" or "s", category id, name], in the provider's order; and each one's newest titles. */
    private static List<String[]> cats = new ArrayList<>();
    private static Map<String, List<Stremio.Preview>> catTitles = new java.util.HashMap<>();
    /** The category rows at most, and the titles in each. */
    // a TV holds 24 rows of posters at most (PlayHub.MAX_ROWS): 30 of each, 40 posters each, froze it (the owner,
    // 2026-12-23); a few of each, the newest 20 in each
    private static final int CATS = 8, KEEP_CAT = 20;
    private static long readAt;

    /** The newest first, off the main thread; empty when off, no Xtream list, or no answer. */
    static List<Stremio.Preview> titles(Context c, boolean wantSeries) {
        if (!on(c)) return new ArrayList<>();
        synchronized (LOCK) {
            if (movies == null || System.currentTimeMillis() - readAt > 6 * 3600_000L) read(c);
            return new ArrayList<>(wantSeries ? series : movies);
        }
    }

    /** The newest kept of each kind: the rows show 60, and a whole catalog is tens of thousands. */
    private static final int KEEP = 120;

    /** One title as read: only what a poster needs, and when it was added. */
    private static final class Row {
        long added;
        String id = "", name = "", poster = "", year = "", ext = "", cat = "";
    }

    // A catalog is read a title at a time from the file, and only the newest are kept: read whole, as it was,
    // a big list's catalog filled the TV's memory and Android closed Lumen, mid-game (owner, 2026-12-02).
    private static void read(Context c) {
        java.util.PriorityQueue<Row> m = new java.util.PriorityQueue<>(KEEP + 1, (a, b) -> Long.compare(a.added, b.added));
        java.util.PriorityQueue<Row> s = new java.util.PriorityQueue<>(KEEP + 1, (a, b) -> Long.compare(a.added, b.added));
        final java.util.Set<String> kept = langs(c);
        final Map<String, Integer> counts = new java.util.HashMap<>();
        final List<String[]> order = new ArrayList<>();
        final Map<String, String> names = new java.util.HashMap<>();
        final Map<String, java.util.PriorityQueue<Row>> byCat = new java.util.HashMap<>();
        for (M3u.Playlist p : M3u.shown(c)) {
            if (!p.xtream()) continue;
            for (String[] k : new String[][]{{"m", "get_vod_categories"}, {"s", "get_series_categories"}}) {
                try {
                    org.json.JSONArray a = new org.json.JSONArray(small(part(c, p, k[1])));
                    for (int i = 0; i < a.length(); i++) {
                        JSONObject o = a.optJSONObject(i);
                        if (o == null) continue;
                        String id = k[0] + ":" + p.id + ":" + o.optString("category_id");
                        names.put(id, o.optString("category_name", "").trim());
                        order.add(new String[]{k[0], id, o.optString("category_name", "").trim()});
                    }
                } catch (JSONException | IOException | RuntimeException e) {
                    Trouble.note("VOD", "categories couldn't be read");
                }
            }
            stepAt = 0;
            final File vodFile = part(c, p, "get_vod_streams");
            reading = true;
            each(vodFile, "stream_id", "stream_icon", "added", r -> {
                r.id = "iptv:m:" + p.id + ":" + r.id + ":" + (r.ext.isEmpty() ? "mp4" : r.ext);
                if (!wanted(r, "m:" + p.id + ":" + r.cat, names, kept, counts)) return;
                keep(m, r);
                keepIn(byCat, "m:" + p.id + ":" + r.cat, r);
            });
            stepAt = 1;
            reading = false;
            final File seriesFile = part(c, p, "get_series");
            reading = true;
            each(seriesFile, "series_id", "cover", "last_modified", r -> {
                r.id = "iptv:s:" + p.id + ":" + r.id;
                if (!wanted(r, "s:" + p.id + ":" + r.cat, names, kept, counts)) return;
                keep(s, r);
                keepIn(byCat, "s:" + p.id + ":" + r.cat, r);
            });
        }
        reading = false;
        movies = newest(m, "movie");
        series = newest(s, "series");
        langCounts = counts;
        List<String[]> rows = new ArrayList<>();
        Map<String, List<Stremio.Preview>> titles = new java.util.HashMap<>();
        int nm = 0, ns = 0;
        for (String[] k : order) {
            java.util.PriorityQueue<Row> q = byCat.get(k[1]);
            if (q == null || q.isEmpty() || titles.containsKey(k[1])) continue;
            if (k[0].equals("m") ? nm++ >= CATS : ns++ >= CATS) continue;
            rows.add(k);
            titles.put(k[1], newest(q, k[0].equals("m") ? "movie" : "series"));
        }
        cats = rows;
        catTitles = titles;
        readAt = System.currentTimeMillis();
    }

    /** In a language kept (each one counted for the list to pick from, whether kept or not). */
    private static boolean wanted(Row r, String cat, Map<String, String> names, java.util.Set<String> kept, Map<String, Integer> counts) {
        String l = VodLang.of(r.name, names.get(cat));
        counts.put(l, (counts.containsKey(l) ? counts.get(l) : 0) + 1);
        return kept.isEmpty() || kept.contains(l);
    }

    private static void keepIn(Map<String, java.util.PriorityQueue<Row>> byCat, String cat, Row r) {
        java.util.PriorityQueue<Row> q = byCat.get(cat);
        if (q == null) {
            q = new java.util.PriorityQueue<>(KEEP_CAT + 1, (a, b) -> Long.compare(a.added, b.added));
            byCat.put(cat, q);
        }
        q.add(r);
        if (q.size() > KEEP_CAT) q.poll();
    }

    /** A small kept file (a list's categories) as text; "[]" when there's none. */
    private static String small(File f) throws IOException {
        if (f == null || !f.isFile() || f.length() > (8L << 20)) return "[]";
        byte[] b = new byte[(int) f.length()];
        try (FileInputStream in = new FileInputStream(f)) {
            int n = 0;
            while (n < b.length) {
                int k = in.read(b, n, b.length - n);
                if (k < 0) break;
                n += k;
            }
        }
        return new String(b, StandardCharsets.UTF_8);
    }

    private static void keep(java.util.PriorityQueue<Row> q, Row r) {
        q.add(r);
        if (q.size() > KEEP) q.poll();
    }

    private static List<Stremio.Preview> newest(java.util.PriorityQueue<Row> q, String type) {
        List<Row> rows = new ArrayList<>(q);
        Collections.sort(rows, (a, b) -> Long.compare(b.added, a.added));
        List<Stremio.Preview> out = new ArrayList<>();
        for (Row r : rows) {
            Stremio.Preview pr = preview(r.id, type, r.name, r.poster, r.year);
            if (pr != null) out.add(pr);
        }
        return out;
    }

    private interface Take {
        void row(Row r);
    }

    /** Each title of a kept catalog file, read as a stream: the file is never held whole. */
    private static void each(File f, String idKey, String posterKey, String addedKey, Take take) {
        if (f == null || !f.isFile()) return;
        final long size = Math.max(1, f.length());
        final long[] done = {0};
        readPct = 0;
        readCount = 0;
        java.io.InputStream counted;
        try {
            counted = new java.io.FilterInputStream(new FileInputStream(f)) {
                @Override
                public int read(byte[] b, int off, int len) throws IOException {
                    int n = super.read(b, off, len);
                    if (n > 0) {
                        done[0] += n;
                        readPct = (int) Math.min(99, done[0] * 100 / size);
                    }
                    return n;
                }
            };
        } catch (IOException e) {
            return;
        }
        try (android.util.JsonReader r = new android.util.JsonReader(new java.io.InputStreamReader(
                new java.io.BufferedInputStream(counted, 1 << 16), StandardCharsets.UTF_8))) {
            r.setLenient(true);
            if (r.peek() != android.util.JsonToken.BEGIN_ARRAY) return;
            r.beginArray();
            while (r.hasNext()) {
                if (r.peek() != android.util.JsonToken.BEGIN_OBJECT) {
                    r.skipValue();
                    continue;
                }
                Row row = new Row();
                String rel = "", yr = "";
                r.beginObject();
                while (r.hasNext()) {
                    String k = r.nextName();
                    if (k.equals(idKey)) row.id = text(r);
                    else if (k.equals("name")) row.name = text(r);
                    else if (k.equals(posterKey)) row.poster = text(r);
                    else if (k.equals("year")) yr = text(r);
                    else if (k.equals("releaseDate")) rel = text(r);
                    else if (k.equals("container_extension")) row.ext = text(r);
                    else if (k.equals(addedKey)) row.added = parseLong(text(r));
                    else if (k.equals("category_id")) row.cat = text(r);
                    else r.skipValue();
                }
                r.endObject();
                row.year = rel.isEmpty() ? yr : rel;
                if (!row.id.isEmpty()) {
                    readCount++;
                    take.row(row);
                }
            }
        } catch (IOException | RuntimeException e) {
            Trouble.note("VOD", "a kept catalog couldn't be read");
        }
    }

    /** A value as text, whatever the server wrote it as; empty for null or a list. */
    private static String text(android.util.JsonReader r) throws IOException {
        switch (r.peek()) {
            case STRING:
            case NUMBER:
                return r.nextString();
            case BOOLEAN:
                return Boolean.toString(r.nextBoolean());
            case NULL:
                r.nextNull();
                return "";
            default:
                r.skipValue();
                return "";
        }
    }

    private static long parseLong(String s) {
        try {
            return Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static Stremio.Preview preview(String id, String type, String name, String poster, String year) {
        try {
            String y = year.length() >= 4 ? year.substring(0, 4) : year;
            return new Stremio.Preview(new JSONObject().put("id", id).put("type", type).put("name", name.trim())
                    .put("poster", poster).put("releaseInfo", y), type);
        } catch (JSONException e) {
            return null;
        }
    }

    /** One list's part, as a file on the TV: kept a day, else saved again straight to the file (never held whole). */
    private static File part(Context c, M3u.Playlist p, String action) {
        File f = new File(c.getFilesDir(), "vod-" + Integer.toHexString((p.url + "|" + p.user).hashCode()) + "-" + action + ".json");
        if (f.isFile() && System.currentTimeMillis() - f.lastModified() < 24 * 3600_000L) return f;
        fetching = true;
        try {
            PlayNet.save(M3u.xtreamUrl(p, action), f, 96L << 20);
        } catch (IOException | RuntimeException e) {
            // no answer: the copy kept, however old (the address isn't logged)
            Trouble.note("VOD", "list didn't answer " + action);
        } finally {
            fetching = false;
        }
        return f;
    }

    private static M3u.Playlist list(Context c, String id) {
        for (M3u.Playlist p : M3u.lists(c)) if (p.id.equals(id) && p.xtream()) return p;
        return null;
    }

    /** A film's address, made now to play it. */
    static String movieUrl(Context c, String id) {
        String[] b = id.split(":");
        if (b.length < 5) return null;
        M3u.Playlist p = list(c, b[2]);
        if (p == null) return null;
        return p.url + "/movie/" + Stremio.enc(p.user) + "/" + Stremio.enc(p.pass) + "/" + b[3] + "." + b[4];
    }

    /** One episode of a series. */
    static final class Ep {
        final String id, title, ext, picture, plot;
        final int season, episode;

        Ep(String id, String title, String ext, String picture, String plot, int season, int episode) {
            this.id = id;
            this.title = title;
            this.ext = ext;
            this.picture = picture;
            this.plot = plot;
            this.season = season;
            this.episode = episode;
        }
    }

    /** A series' episodes, season by season (off the main thread). */
    static List<Ep> episodes(Context c, String id) {
        List<Ep> out = new ArrayList<>();
        String[] b = id.split(":");
        if (b.length < 4) return out;
        M3u.Playlist p = list(c, b[2]);
        if (p == null) return out;
        try {
            JSONObject info = new JSONObject(PlayNet.text(p.url + "/player_api.php?username=" + Stremio.enc(p.user) + "&password="
                    + Stremio.enc(p.pass) + "&action=get_series_info&series_id=" + b[3], 32 << 20));
            JSONObject eps = info.optJSONObject("episodes");
            JSONArray names = eps != null ? eps.names() : null;
            for (int i = 0; names != null && i < names.length(); i++) {
                JSONArray l = eps.optJSONArray(names.optString(i));
                for (int k = 0; l != null && k < l.length(); k++) {
                    JSONObject e = l.optJSONObject(k);
                    if (e == null) continue;
                    JSONObject in = e.optJSONObject("info");
                    out.add(new Ep(e.optString("id"), e.optString("title"), e.optString("container_extension", "mp4"),
                            in != null ? in.optString("movie_image", "") : "", in != null ? in.optString("plot", "") : "",
                            e.optInt("season", parse(names.optString(i))), e.optInt("episode_num", k + 1)));
                }
            }
        } catch (IOException | JSONException | RuntimeException e) {
            Trouble.note("VOD", "series didn't answer");
        }
        Collections.sort(out, (x, y) -> x.season != y.season ? x.season - y.season : x.episode - y.episode);
        return out;
    }

    private static int parse(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** An episode's address, made now to play it. */
    static String episodeUrl(Context c, String seriesId, Ep e) {
        String[] b = seriesId.split(":");
        if (b.length < 4) return null;
        M3u.Playlist p = list(c, b[2]);
        if (p == null) return null;
        return p.url + "/series/" + Stremio.enc(p.user) + "/" + Stremio.enc(p.pass) + "/" + e.id + "." + (e.ext.isEmpty() ? "mp4" : e.ext);
    }
}
