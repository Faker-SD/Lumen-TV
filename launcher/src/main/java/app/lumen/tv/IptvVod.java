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

    static boolean on(Context c) {
        return Prefs.of(c).getBoolean(ON, false);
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

    private static void read(Context c) {
        List<Stremio.Preview> m = new ArrayList<>(), s = new ArrayList<>();
        final List<long[]> mAdded = new ArrayList<>(), sAdded = new ArrayList<>();
        for (M3u.Playlist p : M3u.lists(c)) {
            if (!p.xtream()) continue;
            JSONArray vod = part(c, p, "get_vod_streams"), ser = part(c, p, "get_series");
            for (int i = 0; vod != null && i < vod.length(); i++) {
                JSONObject o = vod.optJSONObject(i);
                if (o == null || o.optString("stream_id").isEmpty()) continue;
                String ext = o.optString("container_extension", "mp4");
                Stremio.Preview pr = preview("iptv:m:" + p.id + ":" + o.optString("stream_id") + ":" + (ext.isEmpty() ? "mp4" : ext), "movie",
                        o.optString("name"), o.optString("stream_icon"), o.optString("year", ""));
                if (pr == null) continue;
                m.add(pr);
                mAdded.add(new long[]{o.optLong("added", 0), m.size() - 1});
            }
            for (int i = 0; ser != null && i < ser.length(); i++) {
                JSONObject o = ser.optJSONObject(i);
                if (o == null || o.optString("series_id").isEmpty()) continue;
                Stremio.Preview pr = preview("iptv:s:" + p.id + ":" + o.optString("series_id"), "series",
                        o.optString("name"), o.optString("cover"), o.optString("releaseDate", o.optString("year", "")));
                if (pr == null) continue;
                s.add(pr);
                sAdded.add(new long[]{o.optLong("last_modified", 0), s.size() - 1});
            }
        }
        movies = newest(m, mAdded);
        series = newest(s, sAdded);
        readAt = System.currentTimeMillis();
    }

    private static List<Stremio.Preview> newest(List<Stremio.Preview> l, List<long[]> added) {
        Collections.sort(added, (a, b) -> Long.compare(b[0], a[0]));
        List<Stremio.Preview> out = new ArrayList<>();
        for (long[] a : added) out.add(l.get((int) a[1]));
        return out;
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

    /** One list's part: the copy kept on the TV when under a day old, else asked again (one at a time). */
    private static JSONArray part(Context c, M3u.Playlist p, String action) {
        File f = new File(c.getFilesDir(), "vod-" + Integer.toHexString((p.url + "|" + p.user).hashCode()) + "-" + action + ".json");
        if (f.isFile() && System.currentTimeMillis() - f.lastModified() < 24 * 3600_000L) {
            JSONArray kept = readFile(f);
            if (kept != null) return kept;
        }
        try {
            JSONArray a = M3u.xtreamArray(p, action);
            if (a.length() > 0) {
                try (FileOutputStream out = new FileOutputStream(f)) {
                    out.write(a.toString().getBytes(StandardCharsets.UTF_8));
                }
                return a;
            }
        } catch (IOException | RuntimeException e) {
            // no answer: the copy kept, however old (the address isn't logged)
            Trouble.note("VOD", "list didn't answer " + action);
        }
        return readFile(f);
    }

    private static JSONArray readFile(File f) {
        if (!f.isFile()) return null;
        try (FileInputStream in = new FileInputStream(f)) {
            return new JSONArray(new String(PlayNet.read(in, 96 << 20), StandardCharsets.UTF_8));
        } catch (IOException | JSONException e) {
            return null;
        }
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
