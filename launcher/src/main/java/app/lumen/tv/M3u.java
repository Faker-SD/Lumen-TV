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
        final String id, name, url;

        Playlist(String id, String name, String url) {
            this.id = id;
            this.name = name;
            this.url = url;
        }
    }

    static final class Channel {
        String name = "", url = "", logo = "", group = "", tvgId = "";
        /** What the stream wants sent with it (#EXTVLCOPT http-user-agent / http-referrer, or pipe headers). */
        final Map<String, String> headers = new LinkedHashMap<>();
        int number;
    }

    // ---- the lists kept on this profile ------------------------------------------------------

    static synchronized List<Playlist> lists(Context c) {
        List<Playlist> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(Prefs.of(c).getString(KEY, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o != null) out.add(new Playlist(o.optString("id"), o.optString("name"), o.optString("url")));
            }
        } catch (JSONException ignored) {
        }
        return out;
    }

    private static synchronized void save(Context c, List<Playlist> list) {
        JSONArray a = new JSONArray();
        for (Playlist p : list) {
            try {
                a.put(new JSONObject().put("id", p.id).put("name", p.name).put("url", p.url));
            } catch (JSONException ignored) {
            }
        }
        Prefs.of(c).edit().putString(KEY, a.toString()).apply();
    }

    /** Downloads the list at {@code url}, checks it holds channels, and keeps it under {@code name}. */
    static Playlist add(Context c, String url, String name) throws IOException {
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
        synchronized (M3u.class) {
            List<Playlist> list = lists(c);
            list.add(p);
            save(c, list);
        }
        return p;
    }

    static void refresh(Context c, Playlist p) throws IOException {
        PlayNet.save(p.url, file(c, p.id), MAX_BYTES);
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

    /** The channels of a kept list, read from the TV; empty when it isn't there. */
    static List<Channel> channels(Context c, Playlist p) {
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
                    if (k.equals("http-user-agent")) pending.headers.put("User-Agent", v);
                    else if (k.equals("http-referrer") || k.equals("http-referer")) pending.headers.put("Referer", v);
                    else if (k.equals("http-origin")) pending.headers.put("Origin", v);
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
                        if (eq > 0) ch.headers.put(kv.substring(0, eq).trim(), decode(kv.substring(eq + 1).trim()));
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
                    ch.headers.put("User-Agent", v);
                    break;
                case "http-referrer":
                case "referer":
                    ch.headers.put("Referer", v);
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
