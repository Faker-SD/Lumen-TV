package app.lumen.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * How well things play on this TV (the owner, 2026-12-25): how long each source took to open, how often it stopped to
 * load, and whether it failed. Kept on the TV, the last {@link #MOST}; in a report only as sums and add-ons' names,
 * never what was watched nor any address. The same numbers put a source that keeps failing here after the others
 * ({@link #badLast}).
 */
final class PlayLog {
    private PlayLog() { }

    static final int MOST = 80;
    private static final String KEY = "play_log";
    /** Older than this says little of how a source does now. */
    private static final long FRESH_MS = 14 * 86_400_000L;
    /** So long to open is as good as failing. */
    static final int SLOW_MS = 12_000;

    /** One source tried: what kind of thing, whose it was, and how it went. */
    static final class Try {
        /** When (wall clock); "film", "channel" or "event"; the add-on's name; its server, as a number only. */
        long at;
        String kind = "", addon = "", server = "";
        /** To its first picture, or -1: it never came. */
        int openMs = -1;
        int stops;
        long stoppedMs;

        boolean failed() {
            return openMs < 0;
        }

        String line() {
            return at + "|" + kind + "|" + addon.replace('|', ' ').replace('\n', ' ') + "|" + server + "|" + openMs + "|" + stops + "|" + stoppedMs;
        }

        static Try of(String line) {
            String[] p = line.split("\\|", -1);
            if (p.length != 7) return null;
            Try t = new Try();
            try {
                t.at = Long.parseLong(p[0]);
                t.kind = p[1];
                t.addon = p[2];
                t.server = p[3];
                t.openMs = Integer.parseInt(p[4]);
                t.stops = Integer.parseInt(p[5]);
                t.stoppedMs = Long.parseLong(p[6]);
            } catch (NumberFormatException e) {
                return null;
            }
            return t;
        }
    }

    // ---- while something plays (the main thread) -----------------------------------------------

    private static volatile Try now;
    private static String nowUrl = "";
    private static long askedAt, stoppedAt, movedAt;

    /** {@code url} is asked for. The same one asked again (a retry) goes on as the same try. */
    static void asked(Context c, String kind, String addon, String url) {
        if (now != null && nowUrl.equals(url)) return;
        left(c);
        now = new Try();
        now.at = System.currentTimeMillis();
        now.kind = kind;
        now.addon = addon == null ? "" : addon;
        now.server = server(url);
        nowUrl = url;
        askedAt = SystemClock.uptimeMillis();
        stoppedAt = 0;
    }

    /** It plays: the first time, how long it took; after that, the end of a stop. */
    static void playing() {
        if (now == null) return;
        long t = SystemClock.uptimeMillis();
        if (now.openMs < 0) now.openMs = (int) Math.min(600_000, t - askedAt);
        else if (stoppedAt > 0) {
            now.stops++;
            now.stoppedMs += t - stoppedAt;
        }
        stoppedAt = 0;
    }

    /** Moved by hand: the load that follows isn't a stop. */
    static void moved() {
        movedAt = SystemClock.uptimeMillis();
        stoppedAt = 0;
    }

    /** It stopped to load by itself. */
    static void loading() {
        long t = SystemClock.uptimeMillis();
        if (now == null || now.openMs < 0 || stoppedAt > 0 || t - movedAt < 3_000) return;
        stoppedAt = t;
    }

    /** This source given up on. */
    static void gaveUp(Context c) {
        if (now != null && now.openMs >= 0 && stoppedAt > 0) playing();
        keep(c);
    }

    /** The player closed, or went on to another. Left before it opened, sooner than a person waits: says nothing. */
    static void left(Context c) {
        if (now == null) return;
        if (now.openMs < 0 && SystemClock.uptimeMillis() - askedAt < 10_000) {
            now = null;
            nowUrl = "";
            return;
        }
        gaveUp(c);
    }

    private static void keep(Context c) {
        final Try t = now;
        now = null;
        nowUrl = "";
        if (t == null) return;
        SharedPreferences p = Prefs.device(c);
        List<String> all = lines(p.getString(KEY, ""));
        all.add(t.line());
        while (all.size() > MOST) all.remove(0);
        StringBuilder b = new StringBuilder();
        for (String l : all) b.append(b.length() > 0 ? "\n" : "").append(l);
        p.edit().putString(KEY, b.toString()).apply();
    }

    /** Something is on, or being opened. */
    static boolean busy() {
        return now != null;
    }

    /** What's on right now, for the report sent from the player. */
    static String nowText() {
        if (now == null) return "nothing asked for";
        return now.kind + (now.addon.isEmpty() ? "" : " from " + now.addon)
                + (now.openMs < 0 ? ", not open after " + secs(SystemClock.uptimeMillis() - askedAt) : ", opened in " + secs(now.openMs))
                + (now.stops > 0 || stoppedAt > 0 ? ", stopped to load " + (now.stops + (stoppedAt > 0 ? 1 : 0)) + " times" : "")
                + (stoppedAt > 0 ? ", loading for " + secs(SystemClock.uptimeMillis() - stoppedAt) : "");
    }

    // ---- what it all says ----------------------------------------------------------------------

    /** A server's name as a number: the same one is known again, and it can't be read. */
    static String server(String url) {
        if (url == null) return "";
        int from = url.indexOf("://");
        if (from < 0) return "";
        int to = url.length();
        for (char ch : new char[]{'/', '?', '#'}) {
            int k = url.indexOf(ch, from + 3);
            if (k >= 0) to = Math.min(to, k);
        }
        String host = url.substring(from + 3, to);
        host = host.substring(host.lastIndexOf('@') + 1).toLowerCase(Locale.ROOT);
        return Integer.toHexString(host.hashCode());
    }

    private static List<String> lines(String s) {
        List<String> out = new ArrayList<>();
        for (String l : s.split("\n")) if (!l.isEmpty()) out.add(l);
        return out;
    }

    static List<Try> all(Context c) {
        List<Try> out = new ArrayList<>();
        for (String l : lines(Prefs.device(c).getString(KEY, ""))) {
            Try t = Try.of(l);
            if (t != null) out.add(t);
        }
        return out;
    }

    /**
     * Whether an add-on's server does badly here: of its last six tries in two weeks, three at least, half of them
     * never opened or took as long as failing does.
     */
    static boolean bad(List<Try> all, String addon, String server, long nowMs) {
        int n = 0, wrong = 0;
        for (int i = all.size() - 1; i >= 0 && n < 6; i--) {
            Try t = all.get(i);
            if (!t.addon.equals(addon) || !t.server.equals(server) || nowMs - t.at > FRESH_MS) continue;
            n++;
            if (t.failed() || t.openMs >= SLOW_MS) wrong++;
        }
        return n >= 3 && wrong * 2 >= n;
    }

    /** {@code links} with those from servers that do badly here after the rest, each part in its own order. */
    static void badLast(Context c, List<PlayVideo.Item> links) {
        List<Try> all = all(c);
        if (all.size() < 3 || links.size() < 2) return;
        long now = System.currentTimeMillis();
        List<PlayVideo.Item> good = new ArrayList<>(), bad = new ArrayList<>();
        java.util.Map<String, Boolean> known = new java.util.HashMap<>();
        for (PlayVideo.Item it : links) {
            String s = server(it.url), k = it.addon + "\n" + s;
            Boolean b = known.get(k);
            if (b == null) known.put(k, b = bad(all, it.addon, s, now));
            (b ? bad : good).add(it);
        }
        if (bad.isEmpty() || good.isEmpty()) return;
        links.clear();
        links.addAll(good);
        links.addAll(bad);
    }

    /** For the report: each kind's sums, then each add-on's, the worst first. "" with nothing played yet. */
    static String summary(List<Try> all, long nowMs) {
        StringBuilder b = new StringBuilder();
        for (String kind : new String[]{"film", "channel", "event"}) {
            List<Try> l = new ArrayList<>();
            for (Try t : all) if (t.kind.equals(kind) && nowMs - t.at < FRESH_MS) l.add(t);
            if (!l.isEmpty()) b.append(sums(kind, l)).append('\n');
        }
        java.util.Map<String, List<Try>> by = new java.util.TreeMap<>();
        for (Try t : all) {
            if (t.addon.isEmpty() || nowMs - t.at >= FRESH_MS) continue;
            List<Try> l = by.get(t.addon);
            if (l == null) by.put(t.addon, l = new ArrayList<>());
            l.add(t);
        }
        for (java.util.Map.Entry<String, List<Try>> e : by.entrySet()) b.append("  ").append(sums(e.getKey(), e.getValue())).append('\n');
        return b.toString();
    }

    private static String sums(String name, List<Try> l) {
        List<Integer> open = new ArrayList<>();
        int failed = 0, stopped = 0;
        long stops = 0, ms = 0;
        for (Try t : l) {
            if (t.failed()) failed++;
            else open.add(t.openMs);
            if (t.stops > 0) stopped++;
            stops += t.stops;
            ms += t.stoppedMs;
        }
        Collections.sort(open);
        return name + ": " + l.size() + " tried, " + failed + " never opened"
                + (open.isEmpty() ? "" : "; opened in " + secs(open.get(open.size() / 2)) + " as a rule, " + secs(open.get(open.size() - 1)) + " at worst")
                + (stops == 0 ? "" : "; " + stopped + " stopped to load, " + stops + " times, " + secs(ms / stops) + " each");
    }

    private static String secs(long ms) {
        return String.format(Locale.ROOT, "%.1f s", ms / 1000f);
    }
}
