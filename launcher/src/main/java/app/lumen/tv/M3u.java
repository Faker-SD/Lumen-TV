package app.lumen.tv;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Live TV from M3U / M3U8 lists, the format IPTV services and free lists (iptv-org and the like)
 * hand out: {@code #EXTINF} lines with a channel's name, logo and group, then its address. Each
 * list is downloaded to the TV and read from there, so opening Live TV doesn't wait on the
 * network; Refresh fetches it again. Lists and favourites are kept per profile.
 */
final class M3u {
    private static final String KEY = "play_m3u", FAVS = "play_m3u_favs";
    /** Large lists run to tens of megabytes; past this something is wrong. */
    private static final long MAX_BYTES = 120L << 20;
    private static final int MAX_CHANNELS = 150_000;
    private static final Pattern ATTR = Pattern.compile("([A-Za-z0-9_-]+)=\"([^\"]*)\"");

    private M3u() { }

    static final class Playlist {
        /** {@code url}: the list's address, or for Xtream the server ("http://host:port"). */
        final String id, name, url;
        /** "m3u", or "xtream" with its login. */
        final String kind, user, pass;
        /** The guide's (XMLTV) address: typed, or the list's own url-tvg; empty for none (an Xtream server has its own). */
        String epg = "";

        Playlist(String id, String name, String url) {
            this(id, name, url, "m3u", "", "");
        }

        Playlist(String id, String name, String url, String kind, String user, String pass) {
            this.id = id;
            this.name = name;
            this.url = url;
            this.kind = kind == null || kind.isEmpty() ? "m3u" : kind;
            this.user = user == null ? "" : user;
            this.pass = pass == null ? "" : pass;
        }

        boolean xtream() {
            return kind.equals("xtream");
        }

        /** What a list shows of itself: its address, or for Xtream the server and the user (never the password). */
        String where() {
            return xtream() ? "Xtream · " + url + " · " + user : url;
        }
    }

    private static final Map<String, String> NO_HEADERS = java.util.Collections.emptyMap();

    static final class Channel {
        String name = "", url = "", logo = "", group = "", tvgId = "";
        /**
         * What the stream wants sent with it (#EXTVLCOPT http-user-agent / http-referrer, or pipe
         * headers). One shared empty map until a channel has some: a list of 100,000 channels
         * otherwise holds 100,000 empty maps.
         */
        Map<String, String> headers = NO_HEADERS;
        int number;
        /** Its name, words and group as Sports matches them; made the first time they're needed. */
        volatile String[] matchNames;
        /** Its keys as a game's Remove and Move keep them (Sports.byName, Sports.byCard); made once. */
        volatile String nameKey, cardKey;
        volatile boolean cardKeyMade;
        /** Live TV's copies: its name less its quality words, and those words ("FHD"); made once. */
        volatile String liveBase, liveQual;

        void header(String k, String v) {
            if (headers == NO_HEADERS) headers = new LinkedHashMap<>();
            headers.put(k, v);
        }
    }

    // ---- the lists kept on this profile ------------------------------------------------------

    /** Settings → Sources: the lists switched off, to see Lumen as someone with add-ons only does (the owner,
     *  2026-12-21). They stay kept, synced and backed up; only nothing shows or plays from them. */
    static final String OFF = "lists_off";

    static boolean off(Context c) {
        return Prefs.of(c).getBoolean(OFF, false);
    }

    /** The lists as Live TV, Sports, Multi, search and the guide use them: none while switched off. */
    static List<Playlist> shown(Context c) {
        return off(c) ? new ArrayList<>() : lists(c);
    }

    static synchronized List<Playlist> lists(Context c) {
        List<Playlist> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(Prefs.of(c).getString(KEY, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o != null) {
                    Playlist p = new Playlist(o.optString("id"), o.optString("name"), o.optString("url"),
                            o.optString("kind", "m3u"), o.optString("user"), o.optString("pass"));
                    p.epg = o.optString("epg", "");
                    out.add(p);
                }
            }
        } catch (JSONException ignored) {
        }
        return out;
    }

    private static synchronized void save(Context c, List<Playlist> list) {
        JSONArray a = new JSONArray();
        for (Playlist p : list) {
            try {
                JSONObject o = new JSONObject().put("id", p.id).put("name", p.name).put("url", p.url).put("kind", p.kind);
                if (p.xtream()) o.put("user", p.user).put("pass", p.pass);
                if (!p.epg.isEmpty()) o.put("epg", p.epg);
                a.put(o);
            } catch (JSONException ignored) {
            }
        }
        Prefs.of(c).edit().putString(KEY, a.toString()).apply();
    }

    /** Downloads the list at {@code url}, checks it holds channels, and keeps it under {@code name}. */
    static Playlist add(Context c, String url, String name) throws IOException {
        return add(c, url, name, "");
    }

    /** The same with a guide's address ({@code epg}); empty: the list's own url-tvg, if it names one. */
    static Playlist add(Context c, String url, String name, String epg) throws IOException {
        String u = url.trim();
        if (!u.matches("(?i)^(https?|file)://.+")) u = "http://" + u;
        String id = Long.toString(System.currentTimeMillis(), 36);
        File f = file(c, id);
        PlayNet.save(u, f, MAX_BYTES);
        List<Channel> chans;
        try (Reader r = new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8)) {
            chans = parse(r);
        }
        if (chans.isEmpty()) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
            throw new PlayNet.Failed("no channels", 0);
        }
        String n = name == null || name.trim().isEmpty() ? guessName(u) : name.trim();
        Playlist p = new Playlist(id, n, u);
        p.epg = epg != null && !epg.trim().isEmpty() ? epg.trim() : headerGuide(f);
        synchronized (M3u.class) {
            List<Playlist> list = lists(c);
            list.add(p);
            save(c, list);
        }
        return p;
    }

    /** The guide a list names in its first line: #EXTM3U url-tvg="…" (or x-tvg-url); the first of several. */
    static String headerGuide(File f) {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            for (int i = 0; i < 5; i++) {
                String line = r.readLine();
                if (line == null) break;
                if (!line.contains("#EXTM3U")) continue;
                Matcher m = ATTR.matcher(line);
                while (m.find()) {
                    String k = m.group(1).toLowerCase(java.util.Locale.ROOT);
                    if (k.equals("url-tvg") || k.equals("x-tvg-url") || k.equals("tvg-url")) {
                        String v = m.group(2).trim();
                        int comma = v.indexOf(',');
                        return comma > 0 ? v.substring(0, comma).trim() : v;
                    }
                }
            }
        } catch (IOException ignored) {
        }
        return "";
    }

    /** A list's guide address set (empty: none, or the Xtream server's own). */
    static synchronized void setGuide(Context c, String id, String epg) {
        List<Playlist> list = lists(c);
        for (Playlist p : list) if (p.id.equals(id)) p.epg = epg == null ? "" : epg.trim();
        save(c, list);
    }

    /**
     * Each list read again when its copy is older than {@code maxAgeMs}: the event channels are renamed
     * through the day ("Dortmund vs Leverkusen @ Nov 29 7:20 PM"), and a copy hours old has the games
     * before (owner, 2026-11-29). One request a list. True when one was read again. Off the main thread.
     */
    static boolean freshen(Context c, long maxAgeMs) {
        // its own lock, not the lists': reading the lists again can take a minute, and the main thread
        // reads the lists to play a channel (a game page's preview froze the TV: owner, 2026-12-02)
        synchronized (FRESHEN) {
            return freshenNow(c, maxAgeMs);
        }
    }

    private static final Object FRESHEN = new Object();

    private static boolean freshenNow(Context c, long maxAgeMs) {
        boolean any = false;
        for (Playlist p : lists(c)) {
            File f = file(c, p.id);
            if (f.isFile() && System.currentTimeMillis() - f.lastModified() < maxAgeMs) continue;
            try {
                refresh(c, p);
                any = true;
            } catch (IOException | RuntimeException e) {
                Trouble.note("LISTS", "a list couldn't be read again: " + PlayNet.clean(e.getMessage()));
            }
        }
        return any;
    }

    static void refresh(Context c, Playlist p) throws IOException {
        if (p.xtream()) xtreamFetch(c, p);
        else PlayNet.save(p.url, file(c, p.id), MAX_BYTES);
    }

    // ---- Xtream Codes ------------------------------------------------------------------------

    /** What a channel's address holds for an Xtream list: the list and the stream, never the login. */
    static final String XTREAM = "xtream:";

    /** "host:8080", "http://host:8080/", ".../player_api.php?...", ".../get.php?...": the server alone. */
    static String xtreamServer(String typed) {
        String s = typed == null ? "" : typed.trim();
        if (s.isEmpty()) return "";
        if (!s.matches("(?i)^https?://.*")) s = "http://" + s;
        int q = s.indexOf('?');
        if (q >= 0) s = s.substring(0, q);
        s = s.replaceAll("(?i)/(player_api|get|xmltv)\\.php$", "");
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    /** Signs in to check the login, fetches the live channels, and keeps the account as a list. */
    static Playlist addXtream(Context c, String server, String user, String pass, String name) throws IOException {
        return addXtream(c, server, user, pass, name, "");
    }

    static Playlist addXtream(Context c, String server, String user, String pass, String name, String epg) throws IOException {
        String base = xtreamServer(server);
        if (base.isEmpty() || user.trim().isEmpty() || pass.isEmpty()) throw new PlayNet.Failed("server, user and password", 0);
        String id = Long.toString(System.currentTimeMillis(), 36);
        String n = name == null || name.trim().isEmpty() ? guessHost(base) : name.trim();
        Playlist p = new Playlist(id, n, base, "xtream", user.trim(), pass);
        if (epg != null) p.epg = epg.trim();
        JSONObject login = xtreamJson(p, null);
        JSONObject info = login != null ? login.optJSONObject("user_info") : null;
        if (info == null) throw new PlayNet.Failed("not an Xtream server", 0);
        if ("0".equals(info.optString("auth"))) throw new PlayNet.Failed("wrong user or password", 0);
        String status = info.optString("status", "");
        if (!status.isEmpty() && !status.equalsIgnoreCase("Active")) throw new PlayNet.Failed("account " + status, 0);
        xtreamFetch(c, p);
        synchronized (M3u.class) {
            List<Playlist> list = lists(c);
            list.add(p);
            save(c, list);
        }
        return p;
    }

    /** The live channels, by category, written to the list's file as M3U whose addresses are xtream:list:stream. */
    static void xtreamFetch(Context c, Playlist p) throws IOException {
        java.util.Map<String, String> cats = new java.util.HashMap<>();
        JSONArray ca = xtreamArray(p, "get_live_categories");
        for (int i = 0; ca != null && i < ca.length(); i++) {
            JSONObject o = ca.optJSONObject(i);
            if (o != null) cats.put(o.optString("category_id"), o.optString("category_name"));
        }
        // read and written a channel at a time: the answer whole, its JSON and the list put together were held at once,
        // and a large list ran Lumen out of memory (the owner's report, 2026-12-25)
        File f = file(c, p.id), part = new File(f.getPath() + ".part");
        int n = 0;
        java.net.HttpURLConnection h = PlayNet.open(xtreamApi(p, "get_live_streams"), null);
        try (android.util.JsonReader r = new android.util.JsonReader(new java.io.BufferedReader(new InputStreamReader(h.getInputStream(), StandardCharsets.UTF_8), 32 * 1024));
             java.io.Writer w = new java.io.BufferedWriter(new java.io.OutputStreamWriter(new java.io.FileOutputStream(part), StandardCharsets.UTF_8), 32 * 1024)) {
            r.setLenient(true);
            w.write("#EXTM3U\n");
            if (r.peek() == android.util.JsonToken.BEGIN_ARRAY) {
                r.beginArray();
                while (r.hasNext() && n < MAX_CHANNELS) {
                    if (r.peek() != android.util.JsonToken.BEGIN_OBJECT) {
                        r.skipValue();
                        continue;
                    }
                    String stream = "", nm = "", cat = "", epg = "", icon = "";
                    r.beginObject();
                    while (r.hasNext()) {
                        switch (r.nextName()) {
                            case "stream_id": stream = IptvVod.text(r); break;
                            case "name": nm = IptvVod.text(r); break;
                            case "category_id": cat = IptvVod.text(r); break;
                            case "epg_channel_id": epg = IptvVod.text(r); break;
                            case "stream_icon": icon = IptvVod.text(r); break;
                            default: r.skipValue(); break;
                        }
                    }
                    r.endObject();
                    if (stream.isEmpty()) continue;
                    String group = cats.containsKey(cat) ? cats.get(cat) : "";
                    w.write("#EXTINF:-1 tvg-id=\"" + attr(epg) + "\" tvg-logo=\"" + attr(icon) + "\" group-title=\"" + attr(group) + "\","
                            + nm.replace('\n', ' ').replace(",", " ").trim() + "\n" + XTREAM + p.id + ":" + stream + "\n");
                    n++;
                }
            }
        } catch (IOException | RuntimeException e) {
            // cut short or not a list: the one kept from before stays
            //noinspection ResultOfMethodCallIgnored
            part.delete();
            if (e instanceof android.util.MalformedJsonException || e instanceof RuntimeException) throw new PlayNet.Failed("not an Xtream server", 0);
            throw e;
        } finally {
            h.disconnect();
        }
        if (n == 0) {
            //noinspection ResultOfMethodCallIgnored
            part.delete();
            throw new PlayNet.Failed("no channels", 0);
        }
        //noinspection ResultOfMethodCallIgnored
        f.delete();
        if (!part.renameTo(f)) throw new IOException("couldn't keep the list");
    }

    /**
     * A channel's real address, built only now: an Xtream one carries the login, so it is never
     * kept or shown. Anything else is as it is.
     */
    static String resolve(Context c, String url) {
        if (url == null || !url.startsWith(XTREAM)) return url;
        return resolve(lists(c), url);
    }

    /** The same with the lists read once, for many channels at a time. */
    static String resolve(List<Playlist> lists, String url) {
        if (url == null || !url.startsWith(XTREAM)) return url;
        String[] parts = url.substring(XTREAM.length()).split(":", 2);
        if (parts.length < 2) return url;
        for (Playlist p : lists) {
            if (p.id.equals(parts[0]) && p.xtream()) {
                // MPEG-TS, as Vesper asks: every Xtream account may take it, while HLS (.m3u8) is often
                // switched off for the account and turned away (owner's: no channel opened)
                return p.url + "/live/" + Stremio.enc(p.user) + "/" + Stremio.enc(p.pass) + "/" + parts[1] + ".ts";
            }
        }
        return url;
    }

    /** The account's connection limit, as its server last said (0: not known). Read in the background. */
    static int maxConnections(Context c) {
        int m = Prefs.of(c).getInt("xt_max_cons", 0);
        long at = Prefs.of(c).getLong("xt_max_cons_at", 0);
        if (System.currentTimeMillis() - at > 6 * 3600_000L) {
            final Context app = c.getApplicationContext();
            Prefs.of(c).edit().putLong("xt_max_cons_at", System.currentTimeMillis()).apply();
            new SafeThread(() -> {
                for (Playlist p : lists(app)) {
                    if (!p.xtream()) continue;
                    try {
                        JSONObject u = xtreamJson(p, null).optJSONObject("user_info");
                        if (u != null) Prefs.of(app).edit().putInt("xt_max_cons", u.optInt("max_connections", 0)).apply();
                    } catch (IOException | RuntimeException ignored) {
                    }
                    return;
                }
            }, "account").start();
        }
        return m;
    }

    static JSONObject xtreamJson(Playlist p, String action) throws IOException {
        try {
            return new JSONObject(PlayNet.text(xtreamApi(p, action), 64 << 20));
        } catch (JSONException e) {
            throw new PlayNet.Failed("not an Xtream server", 0);
        }
    }

    static JSONArray xtreamArray(Playlist p, String action) throws IOException {
        String body = PlayNet.text(xtreamApi(p, action), 96 << 20).trim();
        try {
            return body.startsWith("[") ? new JSONArray(body) : new JSONArray();
        } catch (JSONException e) {
            throw new PlayNet.Failed("not an Xtream server", 0);
        }
    }

    /** The address of an Xtream action: it holds the password, so it is only ever opened, never kept or logged. */
    static String xtreamUrl(Playlist p, String action) {
        return xtreamApi(p, action);
    }

    private static String xtreamApi(Playlist p, String action) {
        return p.url + "/player_api.php?username=" + Stremio.enc(p.user) + "&password=" + Stremio.enc(p.pass)
                + (action != null ? "&action=" + action : "");
    }

    private static String attr(String s) {
        return s == null ? "" : s.replace('"', '\'').replace('\n', ' ');
    }

    private static String guessHost(String base) {
        String s = base.replaceFirst("(?i)^https?://", "");
        int colon = s.indexOf(':');
        return colon > 0 ? s.substring(0, colon) : s;
    }

    /** A list edited on another device: its name, password and guide (the same address and user). */
    static synchronized void update(Context c, String id, String name, String pass, String epg) {
        List<Playlist> list = lists(c);
        for (int i = 0; i < list.size(); i++) {
            Playlist p = list.get(i);
            if (!p.id.equals(id)) continue;
            Playlist q = new Playlist(p.id, name != null && !name.trim().isEmpty() ? name.trim() : p.name, p.url, p.kind, p.user,
                    p.xtream() && pass != null && !pass.isEmpty() ? pass : p.pass);
            q.epg = epg != null ? epg.trim() : p.epg;
            list.set(i, q);
        }
        save(c, list);
    }

    /** Every list's favourites, as a set of channel addresses (a sync puts them). */
    static void setFavourites(Context c, Set<String> urls) {
        Prefs.of(c).edit().putStringSet(FAVS, new HashSet<>(urls)).apply();
    }

    static synchronized void remove(Context c, String id) {
        List<Playlist> list = lists(c);
        for (int i = list.size() - 1; i >= 0; i--) if (list.get(i).id.equals(id)) list.remove(i);
        save(c, list);
        //noinspection ResultOfMethodCallIgnored
        file(c, id).delete();
    }

    static File file(Context c, String id) {
        File d = new File(c.getFilesDir(), "m3u");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return new File(d, id.replaceAll("[^A-Za-z0-9_-]", "") + ".m3u");
    }

    /**
     * The lists read last, kept while their files don't change: the Live TV and Sports tabs, Play
     * and the player share one copy of each list instead of reading it again each.
     */
    private static final Map<String, Object[]> read = new java.util.HashMap<>();

    /** The channels of a kept list, read from the TV (once, then shared); empty when it isn't there. Don't change it. */
    static List<Channel> channels(Context c, Playlist p) {
        File f = file(c, p.id);
        String stamp = f.lastModified() + ":" + f.length();
        synchronized (read) {
            Object[] kept = read.get(p.id);
            if (kept != null && kept[0].equals(stamp)) {
                @SuppressWarnings("unchecked") List<Channel> l = (List<Channel>) kept[1];
                return l;
            }
        }
        List<Channel> l = readChannels(c, p);
        f = file(c, p.id);
        synchronized (read) {
            // only the lists in use stay: a removed one goes
            java.util.Set<String> ids = new java.util.HashSet<>();
            for (Playlist x : lists(c)) ids.add(x.id);
            read.keySet().retainAll(ids);
            read.put(p.id, new Object[]{f.lastModified() + ":" + f.length(), java.util.Collections.unmodifiableList(l)});
        }
        return java.util.Collections.unmodifiableList(l);
    }

    private static List<Channel> readChannels(Context c, Playlist p) {
        File f = file(c, p.id);
        if (!f.isFile()) {
            try {
                refresh(c, p);
            } catch (IOException e) {
                return new ArrayList<>();
            }
        }
        try (Reader r = new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8)) {
            return parse(r);
        } catch (IOException e) {
            return new ArrayList<>();
        }
    }

    /** The channels played lately, newest first, by address (Live TV → Recent; the owner, 2026-12-03). */
    static java.util.List<String> recent(Context c) {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String u : Prefs.of(c).getString("live_recent", "").split("\n")) if (!u.isEmpty()) out.add(u);
        return out;
    }

    /** A channel played: first in Recent, thirty kept. */
    static void played(Context c, String url) {
        java.util.List<String> l = recent(c);
        l.remove(url);
        l.add(0, url);
        while (l.size() > 30) l.remove(l.size() - 1);
        Prefs.of(c).edit().putString("live_recent", android.text.TextUtils.join("\n", l)).apply();
    }

    static Set<String> favourites(Context c) {
        return new HashSet<>(Prefs.of(c).getStringSet(FAVS, new HashSet<>()));
    }

    /** Adds or takes away a favourite; returns whether it's one now. */
    static boolean toggleFavourite(Context c, String url) {
        Set<String> s = favourites(c);
        boolean now = !s.remove(url);
        if (now) s.add(url);
        Prefs.of(c).edit().putStringSet(FAVS, s).apply();
        return now;
    }

    // ---- reading -----------------------------------------------------------------------------

    /**
     * Reads an M3U list. Tolerant the way players are: no #EXTM3U header, Windows line ends, a
     * BOM, #EXTGRP for the group, #EXTVLCOPT and Kodi's "url|User-Agent=…" for headers.
     */
    static List<Channel> parse(Reader in) throws IOException {
        BufferedReader r = new BufferedReader(in, 64 * 1024);
        List<Channel> out = new ArrayList<>();
        Channel pending = null;
        String groupLine = null;
        for (String line; (line = r.readLine()) != null; ) {
            line = line.trim();
            if (line.startsWith("﻿")) line = line.substring(1).trim();
            if (line.isEmpty()) continue;
            if (line.startsWith("#EXTINF")) {
                pending = info(line);
                groupLine = null;
            } else if (line.startsWith("#EXTGRP:")) {
                groupLine = line.substring(8).trim();
            } else if (line.startsWith("#EXTVLCOPT:")) {
                if (pending == null) pending = new Channel();
                String opt = line.substring(11).trim();
                int eq = opt.indexOf('=');
                if (eq > 0) {
                    String k = opt.substring(0, eq).trim().toLowerCase(java.util.Locale.ROOT), v = opt.substring(eq + 1).trim();
                    if (k.equals("http-user-agent")) pending.header("User-Agent", v);
                    else if (k.equals("http-referrer") || k.equals("http-referer")) pending.header("Referer", v);
                    else if (k.equals("http-origin")) pending.header("Origin", v);
                }
            } else if (line.startsWith("#")) {
                // #EXTM3U, #KODIPROP and the rest: nothing a plain player uses
            } else {
                Channel ch = pending != null ? pending : new Channel();
                pending = null;
                String url = line;
                int bar = url.indexOf('|');
                if (bar > 0) {
                    for (String kv : url.substring(bar + 1).split("&")) {
                        int eq = kv.indexOf('=');
                        if (eq > 0) ch.header(kv.substring(0, eq).trim(), decode(kv.substring(eq + 1).trim()));
                    }
                    url = url.substring(0, bar);
                }
                ch.url = url;
                if (ch.group.isEmpty() && groupLine != null) ch.group = groupLine;
                if (ch.name.isEmpty()) ch.name = guessName(url);
                groupLine = null;
                ch.number = out.size() + 1;
                out.add(ch);
                if (out.size() >= MAX_CHANNELS) break;
            }
        }
        return out;
    }

    /** {@code #EXTINF:-1 tvg-id="x" tvg-logo="…" group-title="News",Channel name}. */
    static Channel info(String line) {
        Channel ch = new Channel();
        // the name follows the last comma outside quotes
        int comma = -1;
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') quoted = !quoted;
            else if (c == ',' && !quoted) comma = i;
        }
        String attrs = comma >= 0 ? line.substring(0, comma) : line;
        ch.name = comma >= 0 ? line.substring(comma + 1).trim() : "";
        Matcher m = ATTR.matcher(attrs);
        while (m.find()) {
            String k = m.group(1).toLowerCase(java.util.Locale.ROOT), v = m.group(2).trim();
            switch (k) {
                case "tvg-logo":
                case "logo":
                    ch.logo = v;
                    break;
                case "group-title":
                    ch.group = v;
                    break;
                case "tvg-id":
                    ch.tvgId = v;
                    break;
                case "tvg-name":
                    if (ch.name.isEmpty()) ch.name = v;
                    break;
                case "user-agent":
                case "http-user-agent":
                    ch.header("User-Agent", v);
                    break;
                case "http-referrer":
                case "referer":
                    ch.header("Referer", v);
                    break;
                default:
                    break;
            }
        }
        return ch;
    }

    /** The groups in the order they first appear. */
    static List<String> groups(List<Channel> all) {
        List<String> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Channel c : all) if (!c.group.isEmpty() && seen.add(c.group)) out.add(c.group);
        return out;
    }

    static String guessName(String url) {
        String s = url;
        int q = s.indexOf('?');
        if (q >= 0) s = s.substring(0, q);
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        int slash = s.lastIndexOf('/');
        String last = slash >= 0 ? s.substring(slash + 1) : s;
        if (last.isEmpty()) last = s;
        int dot = last.lastIndexOf('.');
        if (dot > 0) last = last.substring(0, dot);
        return decode(last);
    }

    private static String decode(String s) {
        try {
            return java.net.URLDecoder.decode(s, "UTF-8");
        } catch (Exception e) {
            return s;
        }
    }
}
