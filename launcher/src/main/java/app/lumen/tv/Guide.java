package app.lumen.tv;

import android.content.Context;
import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;

/**
 * The TV guide (EPG) for a channel list, from an XMLTV address: the list's own (an M3U's
 * url-tvg), one typed in Add-ons, or an Xtream server's (built from the login when it's needed,
 * never kept). It's read as it downloads, gzipped or not, and only what's on now and over the
 * next hours is kept, for the channels the list has: a guide of a few hundred megabytes becomes
 * a small file on the TV, read again only when it's half a day old.
 */
final class Guide {
    private static final long FRESH_MS = 3600_000L, AHEAD_MS = 10 * 3600_000L;
    private static final long MAX_BYTES = 600L << 20;

    static final class Show {
        final long start, stop;
        final String title;

        Show(long start, long stop, String title) {
            this.start = start;
            this.stop = stop;
            this.title = title;
        }
    }

    private Guide() { }

    /** By channel id (tvg-id, lower case): its shows in order. */
    private static final Map<String, List<Show>> shows = new HashMap<>();
    private static final Set<String> loaded = new HashSet<>();

    /** The address to read for {@code p}: its own, or an Xtream server's guide. Empty when it has none. */
    static String address(M3u.Playlist p) {
        if (!p.epg.isEmpty()) return p.epg;
        if (p.xtream()) return p.url + "/xmltv.php?username=" + Stremio.enc(p.user) + "&password=" + Stremio.enc(p.pass);
        return "";
    }

    private static File file(Context c, String id) {
        File d = new File(c.getFilesDir(), "guide");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return new File(d, id.replaceAll("[^A-Za-z0-9_-]", "") + ".v2.tsv");
    }

    /** The titles the guide lists on {@code ch} between {@code from} and {@code to} (ms); empty when it knows nothing. */
    static List<String> during(M3u.Channel ch, long from, long to) {
        List<String> out = new java.util.ArrayList<>();
        List<Show> l = listFor(ch);
        if (l == null) return out;
        for (Show s : l) if (s.stop > from && s.start < to) out.add(s.title);
        return out;
    }

    /** Guide channel ids by the display names the list's channels have (norm'd). */
    private static final Map<String, String> byName = new HashMap<>();

    /** A channel's listings: by its id; else by its name, as the guide names it. */
    private static List<Show> listFor(M3u.Channel ch) {
        synchronized (shows) {
            // the server's listing read a moment ago (event channels, EventGuide): the newest word
            List<Show> ev = shows.get(EV + ch.url);
            if (ev != null && !ev.isEmpty()) return ev;
            List<Show> l = ch.tvgId.isEmpty() ? null : shows.get(ch.tvgId.toLowerCase(Locale.ROOT));
            if (l != null && !l.isEmpty()) return l;
            // by name: worked out once when the guide was read (link), not channel by channel here
            String id = linked.get(ch.name);
            if (id != null && shows.get(id) != null) return shows.get(id);
            // the server's own listing for this channel (event channels, EventGuide)
            return shows.get(EV + ch.url);
        }
    }

    private static final String EV = "\u0000ev:";

    /** An event channel's listings as its server gave them (EventGuide). */
    static void putEvent(String channelUrl, List<Show> l) {
        synchronized (shows) {
            shows.put(EV + channelUrl, l);
        }
    }

    /** List channel names tied to a guide channel by name (no id of theirs in the guide). */
    private static final Map<String, String> linked = new HashMap<>();

    /** Once per guide read, off the main thread: each of the list's channels its guide channel by name. */
    private static void link(Context c, M3u.Playlist p) {
        Map<String, String> names;
        synchronized (shows) {
            if (byName.isEmpty()) return;
            names = new HashMap<>(byName);
        }
        Map<String, String> out = new HashMap<>();
        for (M3u.Channel ch : M3u.channels(c, p)) {
            if (!ch.tvgId.isEmpty()) {
                List<Show> l;
                synchronized (shows) {
                    l = shows.get(ch.tvgId.toLowerCase(Locale.ROOT));
                }
                if (l != null && !l.isEmpty()) continue;
            }
            String id = names.get(key(ch.name));
            if (id != null) out.put(ch.name, id);
        }
        synchronized (shows) {
            linked.putAll(out);
        }
    }

    private static final Map<String, String> keys = new HashMap<>();

    /** A channel name's key, worked out once per name (many thousand channels, many times). */
    static String keyOf(String name) {
        synchronized (keys) {
            String k = keys.get(name);
            if (k != null) return k;
        }
        String k = key(name);
        synchronized (keys) {
            if (keys.size() > 200_000) keys.clear();
            keys.put(name, k);
        }
        return k;
    }

    /** A channel name as both sides write it: no country prefix, no quality, no accents or signs. */
    static String key(String name) {
        if (name == null) return "";
        String n = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
        n = n.replaceFirst("^\\s*[a-z]{2,3}\\s*[:|\\-]\\s*", "");
        n = n.replaceAll("\\b(8k|4k|uhd|fhd|hd|sd|raw|hevc|h265|1080p|720p|50fps|60fps|backup|vip)\\b", " ");
        n = n.replaceAll("[^a-z0-9]+", " ").trim().replaceAll("\\s+", " ");
        return n;
    }

    /** How many channels the guides in memory list, and how many of those by name. */
    static int[] counts() {
        synchronized (shows) {
            return new int[]{shows.size(), byName.size()};
        }
    }

    /** A channel's shows overlapping {@code from}..{@code to}, in order (Live TV's preview panel). */
    static List<Show> shows(M3u.Channel ch, long from, long to) {
        List<Show> out = new java.util.ArrayList<>();
        List<Show> l = listFor(ch);
        if (l == null) return out;
        for (Show s : l) if (s.stop > from && s.start < to) out.add(s);
        return out;
    }

    /** Whether any guide is in memory. */
    static boolean any() {
        synchronized (shows) {
            return !shows.isEmpty();
        }
    }

    /** What's on now on {@code ch}, and next; null when the guide doesn't know it. Off the main thread for the first call of a list. */
    static Show[] now(M3u.Channel ch) {
        List<Show> l = listFor(ch);
        if (l == null) return null;
        long t = System.currentTimeMillis();
        for (int i = 0; i < l.size(); i++) {
            Show s = l.get(i);
            if (s.stop > t && s.start <= t) return new Show[]{s, i + 1 < l.size() ? l.get(i + 1) : null};
        }
        return null;
    }

    /** Readies the guides of every list: read from the TV, fetched again when old. Off the main thread. */
    static synchronized void ready(Context c) {
        for (M3u.Playlist p : M3u.lists(c)) {
            // a guide that just failed isn't asked again each time Live TV opens: once an hour
            Long bad;
            synchronized (failedAt) {
                bad = failedAt.get(p.id);
            }
            if (bad != null && System.currentTimeMillis() - bad < 3600_000L && !file(c, p.id).isFile()) continue;
            boolean wait = bad != null && System.currentTimeMillis() - bad < 3600_000L;
            try {
                if (!ready(c, p, false, wait)) continue;
                synchronized (failedAt) {
                    failedAt.remove(p.id);
                }
            } catch (IOException | RuntimeException e) {
                synchronized (failedAt) {
                    failedAt.put(p.id, System.currentTimeMillis());
                }
                Trouble.note("GUIDE", "a guide couldn't be read: " + PlayNet.clean(e.getMessage()));
            }
        }
    }

    private static final java.util.Map<String, Long> failedAt = new java.util.HashMap<>();

    /** {@code p}'s guide in memory; {@code again}: fetched now whatever its age. */
    static void ready(Context c, M3u.Playlist p, boolean again) throws IOException {
        ready(c, p, again, false);
    }

    /** {@code wait}: not fetched now even when old (it failed a moment ago). False when the old copy was used because fetching failed. */
    private static boolean ready(Context c, M3u.Playlist p, boolean again, boolean wait) throws IOException {
        // the guide added for the list, and the Xtream server's own as well: with one added, only that
        // one was read (348 channels with listings; Vesper reads the server's: owner, 2026-11-29)
        boolean ok = readyOne(c, p, address(p), p.id, FRESH_MS, again, wait);
        if (!p.epg.isEmpty() && p.xtream()) {
            String own = p.url + "/xmltv.php?username=" + Stremio.enc(p.user) + "&password=" + Stremio.enc(p.pass);
            try {
                // the server builds it whole each time (minutes on a big account): every six hours, not each hour
                readyOne(c, p, own, p.id + "_own", 6 * FRESH_MS, again, wait);
            } catch (IOException | RuntimeException e) {
                Trouble.note("GUIDE", "the server's own guide couldn't be read: " + PlayNet.clean(e.getMessage()));
            }
        }
        return ok;
    }

    private static boolean readyOne(Context c, M3u.Playlist p, String url, String key, long freshMs, boolean again, boolean wait) throws IOException {
        if (url.isEmpty()) return true;
        File f = file(c, key);
        boolean fresh = f.isFile() && System.currentTimeMillis() - f.lastModified() < freshMs;
        boolean ok = true;
        if ((!fresh && !wait) || again) {
            try {
                fetch(c, p, url, f);
            } catch (IOException e) {
                // the copy from before still shows what's on, while the new one won't come
                if (again || !f.isFile()) throw e;
                synchronized (failedAt) {
                    failedAt.put(p.id, System.currentTimeMillis());
                }
                Trouble.note("GUIDE", "a guide couldn't be read: " + PlayNet.clean(e.getMessage()));
                ok = false;
            }
        }
        if (!f.isFile()) return ok;
        synchronized (loaded) {
            if (loaded.contains(key + f.lastModified()) && !again) return ok;
            loaded.add(key + f.lastModified());
        }
        readFile(f);
        link(c, p);
        return ok;
    }

    private static void readFile(File f) throws IOException {
        Map<String, List<Show>> got = new HashMap<>();
        long t = System.currentTimeMillis();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            for (String line; (line = r.readLine()) != null; ) {
                if (line.startsWith("#N\t")) {
                    String[] n = line.split("\t", 3);
                    if (n.length == 3) synchronized (shows) {
                        byName.put(n[1], n[2]);
                    }
                    continue;
                }
                String[] x = line.split("\t", 4);
                if (x.length < 4) continue;
                long start = Long.parseLong(x[1]), stop = Long.parseLong(x[2]);
                if (stop < t) continue;
                List<Show> l = got.get(x[0]);
                if (l == null) got.put(x[0], l = new ArrayList<>());
                l.add(new Show(start, stop, x[3]));
            }
        } catch (NumberFormatException e) {
            throw new IOException("guide file unreadable");
        }
        synchronized (shows) {
            shows.putAll(got);
        }
    }

    /** Downloads and reads the XMLTV, keeping now and the next hours of the list's own channels, written as id, start, stop, title. */
    private static void fetch(Context c, M3u.Playlist p, String url, File to) throws IOException {
        Set<String> want = new HashSet<>(), wantNames = new HashSet<>();
        for (M3u.Channel ch : M3u.channels(c, p)) {
            if (!ch.tvgId.isEmpty()) want.add(ch.tvgId.toLowerCase(Locale.ROOT));
            // and by name, as Vesper links them: a channel whose id the guide doesn't use (or has none)
            String k = key(ch.name);
            if (!k.isEmpty()) wantNames.add(k);
        }
        if (want.isEmpty() && wantNames.isEmpty()) return;
        // the guide's channels kept: by id, or by a display name one of the list's channels has
        Set<String> keep = new HashSet<>(want);
        File part = new File(to.getPath() + ".part");
        java.util.Map<String, String> h = new java.util.HashMap<>();
        // asked as the player the live channels go as: some servers turn a browser's name away
        h.put("User-Agent", PlayVideo.liveAgent(c));
        // an Xtream server builds its whole guide before the first byte: minutes on a big account (as
        // Vesper waits); twenty seconds lost it every time
        HttpURLConnection con = PlayNet.open(url, h, 180_000);
        long now = System.currentTimeMillis(), until = now + AHEAD_MS;
        int kept = 0;
        try (InputStream raw = new Limit(new BufferedInputStream(con.getInputStream(), 64 * 1024), MAX_BYTES);
             Writer out = new OutputStreamWriter(new FileOutputStream(part), StandardCharsets.UTF_8)) {
            InputStream in = gunzipIfNeeded(raw);
            XmlPullParser x = Xml.newPullParser();
            String chan = null, title = null, gid = null;
            long start = 0, stop = 0;
            boolean inTitle = false, inName = false;
            int ev;
            try {
                x.setInput(in, null);
                ev = x.getEventType();
            } catch (XmlPullParserException e) {
                throw new IOException("not a guide (XMLTV)");
            }
            for (; ev != XmlPullParser.END_DOCUMENT; ) {
                if (ev == XmlPullParser.START_TAG) {
                    String n = x.getName();
                    if ("channel".equals(n)) {
                        gid = x.getAttributeValue(null, "id");
                    } else if ("display-name".equals(n) && gid != null) {
                        inName = true;
                    } else if ("programme".equals(n)) {
                        chan = x.getAttributeValue(null, "channel");
                        start = time(x.getAttributeValue(null, "start"));
                        stop = time(x.getAttributeValue(null, "stop"));
                        title = null;
                    } else if ("title".equals(n) && chan != null && title == null) {
                        inTitle = true;
                    }
                } else if (ev == XmlPullParser.TEXT && inTitle) {
                    title = x.getText();
                } else if (ev == XmlPullParser.TEXT && inName) {
                    String k = key(x.getText());
                    if (wantNames.contains(k)) {
                        String id = gid.toLowerCase(Locale.ROOT);
                        keep.add(id);
                        out.write("#N\t" + k + "\t" + id + "\n");
                    }
                } else if (ev == XmlPullParser.END_TAG) {
                    String n = x.getName();
                    if ("title".equals(n)) inTitle = false;
                    else if ("display-name".equals(n)) inName = false;
                    else if ("channel".equals(n)) gid = null;
                    else if ("programme".equals(n)) {
                        if (chan != null && title != null && stop > now && start < until && keep.contains(chan.toLowerCase(Locale.ROOT))) {
                            out.write(chan.toLowerCase(Locale.ROOT) + "\t" + start + "\t" + stop + "\t" + title.replace('\t', ' ').replace('\n', ' ').trim() + "\n");
                            kept++;
                        }
                        chan = null;
                    }
                }
                // a guide cut off or broken partway (too long, a bad character, the server hung up):
                // what was read up to there is kept rather than all of it lost
                try {
                    ev = x.next();
                } catch (XmlPullParserException | IOException e) {
                    if (kept == 0) throw new IOException(e instanceof XmlPullParserException ? "not a guide (XMLTV)" : "the guide stopped coming");
                    break;
                }
            }
        } catch (IOException e) {
            //noinspection ResultOfMethodCallIgnored
            part.delete();
            throw e;
        } finally {
            con.disconnect();
        }
        if (kept == 0) {
            //noinspection ResultOfMethodCallIgnored
            part.delete();
            throw new IOException("the guide has nothing for these channels");
        }
        //noinspection ResultOfMethodCallIgnored
        to.delete();
        if (!part.renameTo(to)) throw new IOException("couldn't keep the guide");
    }

    private static InputStream gunzipIfNeeded(InputStream in) throws IOException {
        in.mark(2);
        int a = in.read(), b = in.read();
        in.reset();
        return a == 0x1f && b == 0x8b ? new BufferedInputStream(new GZIPInputStream(in, 64 * 1024), 64 * 1024) : in;
    }

    /** XMLTV's "20261127180000 +0000" (the zone may be missing, then UTC). */
    static long time(String s) {
        if (s == null || s.length() < 14) return 0;
        String zone = s.length() >= 20 ? s.substring(15).trim() : "+0000";
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US);
            return f.parse(s.substring(0, 14) + " " + (zone.matches("[+-]\\d{4}") ? zone : "+0000")).getTime();
        } catch (ParseException e) {
            return 0;
        }
    }

    /** At most {@code max} bytes: a guide that never ends doesn't fill the TV. */
    private static final class Limit extends java.io.FilterInputStream {
        private long left;

        Limit(InputStream in, long max) {
            super(in);
            left = max;
        }

        @Override
        public int read() throws IOException {
            if (left <= 0) return -1;
            int b = super.read();
            if (b >= 0) left--;
            return b;
        }

        @Override
        public int read(byte[] buf, int off, int len) throws IOException {
            if (left <= 0) return -1;
            int n = super.read(buf, off, (int) Math.min(len, left));
            if (n > 0) left -= n;
            return n;
        }
    }
}
