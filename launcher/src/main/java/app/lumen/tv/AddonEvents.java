package app.lumen.tv;

import android.content.Context;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The live events the add-ons list (a "Live Sports" catalog: "Warriors vs Lakers") that are this game, so its
 * page offers them beside the channels (the owner, 2026-12-04). An event counts when both sides are named in
 * it, not too strictly (isGame).
 */
final class AddonEvents {
    private AddonEvents() {
    }

    /** One add-on's event: the add-on's name and the event. */
    static final class Found {
        final String addon;
        final Stremio.Preview event;

        Found(String addon, Stremio.Preview event) {
            this.addon = addon;
            this.event = event;
        }
    }

    private static final Set<String> SHARED = new HashSet<>(Arrays.asList(
            "united", "city", "town", "county", "club", "real", "athletic", "sporting", "rovers", "wanderers", "albion", "state", "america", "football", "stade", "olympique", "racing"));

    /** Off the main thread: it asks the add-ons (their live catalogs, kept 2 minutes). */
    static List<Found> forGame(Context c, Sports.Game g) {
        List<Found> out = new ArrayList<>();
        if (Sports.norm(g.home).isEmpty() || Sports.norm(g.away).isEmpty()) return out;
        Set<String> seen = new HashSet<>();
        for (Stremio.Addon a : Stremio.installed(c)) {
            for (Stremio.Catalog k : a.catalogs) {
                if (!Stremio.live(a, k) || !k.browsable()) continue;
                List<Stremio.Preview> got;
                try {
                    got = Stremio.catalog(a, k, null, 0);
                } catch (java.io.IOException | RuntimeException e) {
                    continue;
                }
                for (Stremio.Preview p : got) {
                    String t = p.name + " " + p.raw.optString("description", "");
                    if (isGame(t, g.home, g.away, g.homeShort, g.awayShort) && seen.add(a.url + "|" + p.id)) out.add(new Found(a.name, p));
                }
            }
        }
        return out;
    }

    /**
     * Every live event the add-ons list, every catalog asked at once on [pool], none waited for past [ms] (the
     * owner, 2026-12-08: Multi said Finding, then nothing, while the add-ons were asked one after another). One
     * listed without its name (his Sports Streams) is asked for its page, which has it.
     */
    static List<Found> allLive(Context c, java.util.concurrent.ExecutorService pool, long ms) {
        return allLive(Stremio.installed(c), pool, ms);
    }

    private static List<Found> allLive(final List<Stremio.Addon> addons, java.util.concurrent.ExecutorService pool, long ms) {
        final List<Found> out = java.util.Collections.synchronizedList(new ArrayList<>());
        final Set<String> seen = java.util.Collections.synchronizedSet(new HashSet<>());
        List<java.util.concurrent.Future<?>> jobs = new ArrayList<>();
        for (final Stremio.Addon a : addons) {
            for (final Stremio.Catalog k : a.catalogs) {
                if (!Stremio.live(a, k) || !k.browsable()) continue;
                jobs.add(pool.submit(() -> {
                    try {
                        List<Stremio.Preview> l = Stremio.catalog(a, k, null, 0);
                        name(a, l);
                        for (Stremio.Preview p : l) if (seen.add(a.url + "|" + p.id)) out.add(new Found(a.name, p));
                    } catch (java.io.IOException | RuntimeException ignored) {
                    }
                }));
            }
        }
        long end = android.os.SystemClock.elapsedRealtime() + ms;
        for (java.util.concurrent.Future<?> j : jobs) {
            long left = end - android.os.SystemClock.elapsedRealtime();
            if (left <= 0) break;
            try {
                j.get(left, java.util.concurrent.TimeUnit.MILLISECONDS);
            } catch (Exception ignored) {
            }
        }
        synchronized (out) {
            return new ArrayList<>(out);
        }
    }

    /** The names asked for, {name, description} by add-on and event: an event keeps its own, so each is asked once. */
    private static final java.util.Map<String, String[]> NAMES = new java.util.concurrent.ConcurrentHashMap<>();

    /** Those of [l] listed without a name get it from their page, eight at a time (one after another, sixty took longer
     *  than the game's page waited), none waited for past 6 s. */
    private static void name(final Stremio.Addon a, List<Stremio.Preview> l) {
        List<java.util.concurrent.Callable<Void>> asks = new ArrayList<>();
        for (final Stremio.Preview p : l) {
            if (!p.name.trim().isEmpty() && !p.name.equals(p.id)) continue;
            final String key = a.url + "|" + p.id;
            String[] had = NAMES.get(key);
            if (had != null) {
                put(p, had);
                continue;
            }
            asks.add(() -> {
                Stremio.Meta m = Stremio.meta(java.util.Collections.singletonList(a), p.type, p.id);
                if (m == null || m.name.trim().isEmpty()) return null;
                String[] got = {m.name, m.description == null ? "" : m.description};
                NAMES.put(key, got);
                put(p, got);
                return null;
            });
        }
        if (asks.isEmpty()) return;
        if (NAMES.size() > 2000) NAMES.clear();
        java.util.concurrent.ExecutorService pool = Compat.pool("event-names", 8);
        try {
            pool.invokeAll(asks, 6, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            pool.shutdownNow();
        }
    }

    private static void put(Stremio.Preview p, String[] n) {
        synchronized (p.raw) {
            try {
                p.raw.put("name", n[0]);
                if (p.raw.optString("description", "").isEmpty()) p.raw.put("description", n[1]);
            } catch (org.json.JSONException ignored) {
            }
        }
    }

    private static volatile long warmedAt;

    /**
     * The add-ons' live events read ahead, names and all, while Sports is on screen, so a game pressed finds them kept
     * (the owner, 2026-12-27: faster). Again once what's kept has gone old (two minutes).
     */
    static void warm(final Context c) {
        long now = android.os.SystemClock.elapsedRealtime();
        if (warmedAt != 0 && now - warmedAt < 125_000) return;
        warmedAt = now;
        final Context app = c.getApplicationContext();
        Thread t = new SafeThread(() -> {
            java.util.concurrent.ExecutorService pool = Compat.pool("events-ahead", 3);
            try {
                allLive(app, pool, 15_000);
            } finally {
                pool.shutdownNow();
            }
        }, "events ahead");
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    /** An event's name: its own, else the one its page gave. */
    static String nameOf(Found f) {
        String n = f.event.raw.optString("name", "").trim();
        if (n.isEmpty()) n = f.event.raw.optString("title", "").trim();
        if (n.isEmpty()) n = f.event.raw.optString("description", "").trim();
        return n.isEmpty() ? f.event.name : n;
    }

    /** The live events that are this game, from [allLive]. */
    static List<Found> forGame(Context c, final Sports.Game g, java.util.concurrent.ExecutorService pool, long ms) {
        return forGame(Stremio.installed(c), g, pool, ms);
    }

    /**
     * The game's event from the first add-on, in the owner's order, that has something to play for it; the ones after it
     * aren't waited for. Its sources are kept for the Watch that comes next. Null when none does.
     */
    static Found first(Context c, final Sports.Game g, java.util.concurrent.ExecutorService pool, long ms) {
        for (Stremio.Addon a : Stremio.installed(c)) {
            boolean live = false;
            for (Stremio.Catalog k : a.catalogs) live |= Stremio.live(a, k) && k.browsable();
            if (!live) continue;
            for (Found f : forGame(java.util.Collections.singletonList(a), g, pool, ms)) {
                try {
                    List<Stremio.Stream> l = Stremio.streams(a, f.event.type, f.event.id);
                    boolean plays = false;
                    for (Stremio.Stream x : l) plays |= !x.url.isEmpty();
                    if (!plays) continue;
                    Stremio.keepReady(a, f.event.type, f.event.id, l);
                    return f;
                } catch (java.io.IOException | RuntimeException ignored) {
                    // the next one
                }
            }
        }
        return null;
    }

    private static List<Found> forGame(List<Stremio.Addon> addons, final Sports.Game g, java.util.concurrent.ExecutorService pool, long ms) {
        List<Found> out = new ArrayList<>();
        if (Sports.norm(g.home).isEmpty() || Sports.norm(g.away).isEmpty()) return out;
        for (Found f : allLive(addons, pool, ms)) {
            String t = nameOf(f) + " " + f.event.raw.optString("description", "");
            if (isGame(t, g.home, g.away, g.homeShort, g.awayShort)) out.add(f);
        }
        return out;
    }

    private static final Set<String> GENERIC = new HashSet<>(Arrays.asList(
            "fc", "cf", "sc", "ac", "afc", "cd", "ud", "sd", "ss", "as", "us", "de", "del", "la", "le", "the", "and", "club", "football", "calcio", "team"));
    private static final Set<String> BETWEEN = new HashSet<>(Arrays.asList("vs", "versus", "contra", "live", "today", "tonight"));
    private static final java.util.Map<String, String[]> OTHER = new java.util.HashMap<>();

    static {
        OTHER.put("athletic club", new String[]{"bilbao", "athletic bilbao"});
        OTHER.put("paris saint germain", new String[]{"psg"});
        OTHER.put("internazionale", new String[]{"inter", "inter milan"});
        OTHER.put("manchester united", new String[]{"man utd", "man united"});
        OTHER.put("manchester city", new String[]{"man city"});
        OTHER.put("wolverhampton wanderers", new String[]{"wolves"});
        OTHER.put("tottenham hotspur", new String[]{"spurs"});
        OTHER.put("bayern munich", new String[]{"bayern munchen"});
        OTHER.put("borussia dortmund", new String[]{"bvb"});
        OTHER.put("borussia monchengladbach", new String[]{"gladbach"});
        OTHER.put("atletico madrid", new String[]{"atleti"});
        OTHER.put("sporting cp", new String[]{"sporting lisbon"});
        OTHER.put("nottingham forest", new String[]{"forest"});
        OTHER.put("sheffield wednesday", new String[]{"wednesday"});
    }

    /**
     * Whether an add-on's event names this game, not too strictly (the owner, 2026-12-06: "Athletic Bilbao vs
     * Real Madrid" is the game ESPN calls Athletic Club v Real Madrid). A side is named by its full name, a
     * well-known other name, its short name, or any word of its name that's its own (four letters or more, not
     * one many clubs share, not in the other side's name), where before only its last word counted. A word
     * followed by a club word the team doesn't have ("Manchester City" for Manchester United) doesn't count.
     * The same as the phone's and the PC's eventIsGame.
     */
    static boolean isGame(String event, String home, String away, String homeShort, String awayShort) {
        String t = " " + Sports.norm(event) + " ";
        String h = Sports.norm(home), a = Sports.norm(away);
        if (h.isEmpty() || a.isEmpty()) return false;
        Set<String> hw = new HashSet<>(Arrays.asList(h.split(" "))), aw = new HashSet<>(Arrays.asList(a.split(" ")));
        Set<String> both = new HashSet<>(hw);
        both.retainAll(aw);
        return named(t, h, hw, homeShort, both) && named(t, a, aw, awayShort, both);
    }

    private static boolean named(String t, String full, Set<String> words, String shortName, Set<String> both) {
        Set<String> strong = new LinkedHashSet<>();
        strong.add(full);
        String[] o = OTHER.get(full);
        if (o != null) strong.addAll(Arrays.asList(o));
        String s = Sports.norm(shortName);
        if (s.length() >= 4) strong.add(s);
        for (String w : words) if (w.length() >= 4 && !SHARED.contains(w) && !GENERIC.contains(w) && !both.contains(w)) strong.add(w);
        String[] mine = full.split(" ");
        String[] tokens = t.trim().split(" ");
        for (String n : strong) {
            if (n.contains(" ")) {
                int at = t.indexOf(" " + n + " ");
                while (at >= 0) {
                    String rest = t.substring(at + n.length() + 2);
                    int sp = rest.indexOf(' ');
                    if (after(n, sp < 0 ? rest : rest.substring(0, sp), mine, words)) return true;
                    at = t.indexOf(" " + n + " ", at + 1);
                }
                continue;
            }
            // one word, or one spelled a little apart: "Rennes" for Rennais, "Brest" for Brestois
            for (int j = 0; j < tokens.length; j++) {
                if ((tokens[j].equals(n) || near(n, tokens[j])) && after(n, j + 1 < tokens.length ? tokens[j + 1] : "", mine, words)) return true;
            }
        }
        return false;
    }

    /** A word of the name's start counts when what follows it is the name's next word, a short tag or the end. */
    private static boolean after(String n, String next, String[] mine, Set<String> words) {
        if (SHARED.contains(next) && !words.contains(next)) return false;
        int i = Arrays.asList(mine).indexOf(n);
        return i < 0 || i == mine.length - 1 || next.equals(mine[i + 1]) || next.length() <= 3 || BETWEEN.contains(next);
    }

    /** Two spellings of one name: the same start, four letters or more and most of the shorter word. */
    private static boolean near(String a, String b) {
        if (a.length() < 4 || b.length() < 4) return false;
        int k = 0;
        while (k < a.length() && k < b.length() && a.charAt(k) == b.charAt(k)) k++;
        int shorter = Math.min(a.length(), b.length());
        return k >= 4 && k * 10 >= shorter * 6;
    }
}
