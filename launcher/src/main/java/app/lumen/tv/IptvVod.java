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

/**
 * The IPTV list's own movies and series (an Xtream list's VOD) as rows in Movies, when chosen in Settings →
 * Movies (owner, 2026-12-01), as the phone has them. Read once a day and kept on the TV; a title's address
 * holds the password, so it's made only to play it, never kept or shown.
 */
final class IptvVod {
    private IptvVod() { }

    /** Settings → Movies: the IPTV's movies and series as rows. */
    static final String ON = "iptv_movies";
    /** Ids: "iptv:m:<list>:<stream>:<ext>" for a film, "iptv:s:<list>:<series>" for a series. */
    static final String PREFIX = "iptv:";

    /** Settings → Movies: add-ons off for Movies, to see it with the IPTV's own films only (the owner, 2026-12-23). */
    static final String ADDONS_OFF = "movies_addons_off";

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
    private static List<Stremio.Preview> movies, series;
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
        String id = "", name = "", poster = "", year = "", ext = "";
    }

    // A catalog is read a title at a time from the file, and only the newest are kept: read whole, as it was,
    // a big list's catalog filled the TV's memory and Android closed Lumen, mid-game (owner, 2026-12-02).
    private static void read(Context c) {
        java.util.PriorityQueue<Row> m = new java.util.PriorityQueue<>(KEEP + 1, (a, b) -> Long.compare(a.added, b.added));
        java.util.PriorityQueue<Row> s = new java.util.PriorityQueue<>(KEEP + 1, (a, b) -> Long.compare(a.added, b.added));
        List<String> mIds = new ArrayList<>(), sIds = new ArrayList<>();
        for (M3u.Playlist p : M3u.shown(c)) {
            if (!p.xtream()) continue;
            each(part(c, p, "get_vod_streams"), "stream_id", "stream_icon", "added", r -> {
                r.id = "iptv:m:" + p.id + ":" + r.id + ":" + (r.ext.isEmpty() ? "mp4" : r.ext);
                keep(m, r);
            });
            each(part(c, p, "get_series"), "series_id", "cover", "last_modified", r -> {
                r.id = "iptv:s:" + p.id + ":" + r.id;
                keep(s, r);
            });
        }
        movies = newest(m, "movie");
        series = newest(s, "series");
        readAt = System.currentTimeMillis();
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
        try (android.util.JsonReader r = new android.util.JsonReader(new java.io.InputStreamReader(
                new java.io.BufferedInputStream(new FileInputStream(f), 1 << 16), StandardCharsets.UTF_8))) {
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
                    else r.skipValue();
                }
                r.endObject();
                row.year = rel.isEmpty() ? yr : rel;
                if (!row.id.isEmpty()) take.row(row);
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
        try {
            PlayNet.save(M3u.xtreamUrl(p, action), f, 96L << 20);
        } catch (IOException | RuntimeException e) {
            // no answer: the copy kept, however old (the address isn't logged)
            Trouble.note("VOD", "list didn't answer " + action);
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
