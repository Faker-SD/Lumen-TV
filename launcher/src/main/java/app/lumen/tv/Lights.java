package app.lumen.tv;

import android.annotation.TargetApi;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * The room's lights go down when a film starts, up a little when it's paused, and back as they were when it's left (the
 * owner, 2026-12-27: his living room is Lutron). Settings → Lights. Straight to the Lutron hub on the home's network
 * ({@link Lutron}); nothing goes out to the internet. Kept for the TV, not for a profile, and never backed up or synced.
 *
 * A light that was off stays off, and none is ever put brighter than it was.
 */
@TargetApi(23)
final class Lights {
    static final String ON = "on", START = "start", PAUSE = "pause", BACK = "back", GAMES = "games", FROM = "from", UNTIL = "until";
    /** Left as they are. */
    static final int LEAVE = -1;
    /** While paused: as they were before the film. */
    static final int AS_WERE = 101;

    private static final int IDLE = 0, PLAYING = 1, PAUSED = 2;

    private Lights() { }

    static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("lights", Context.MODE_PRIVATE);
    }

    /** The key is kept in Android's own keystore, which can hold it from Android 6. */
    static boolean can() {
        return android.os.Build.VERSION.SDK_INT >= 23;
    }

    /** A Lutron hub paired with. */
    static boolean paired(Context c) {
        return can() && !prefs(c).getString("pass", "").isEmpty();
    }

    /** Any light known, of any make. */
    static boolean any(Context c) {
        return paired(c) || hue(c) || alexa(c) || !prefs(c).getString("govee", "").isEmpty();
    }

    // ---- the film ------------------------------------------------------------------------------

    private static final Object LOCK = new Object();
    /** The player that has the lights: one closing after the next has begun changes nothing. */
    private static Object owner;
    private static int want = IDLE;
    /** Counts the changes asked for: an older one waiting its turn is dropped. */
    private static int turn;

    /**
     * A film opening, or going on after a pause. Told as it opens, not once it plays: the lights go down with Loading (the
     * owner, 2026-12-27: they took too long).
     */
    static void playing(Context c, Object player, boolean film) {
        if (!prefs(c).getBoolean(ON, true) || !any(c) || !film && !prefs(c).getBoolean(GAMES, false)) return;
        synchronized (LOCK) {
            // the hours count for a film starting, not for one already on
            if (want == IDLE && owner == null && !inHours(c)) {
                Trouble.note("LIGHTS", "a film outside the hours set: left as they are");
                return;
            }
            owner = player;
        }
        to(c, PLAYING, 0);
    }

    /** The hours he wants it (he, 2026-12-27: "from 6 in the evening, when it's dark"); {@code -1} from: always. */
    private static boolean inHours(Context c) {
        return inHours(java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY), prefs(c).getInt(FROM, -1), prefs(c).getInt(UNTIL, 6));
    }

    static boolean inHours(int now, int from, int until) {
        if (from < 0 || from == until) return true;
        return from < until ? now >= from && now < until : now >= from || now < until;
    }

    static void paused(Context c, Object player) {
        synchronized (LOCK) {
            if (owner != player) return;
        }
        to(c, PAUSED, 0);
    }

    /** Its player closed. A moment's wait: the next episode's may be opening. */
    static void over(Context c, Object player) {
        over(c, player, false);
    }

    /**
     * {@code next}: another episode is being found, which can take a while; the room stays as it is till it plays (they
     * came up and went down again between two: the owner, 2026-12-28). {@link #notComing} when nothing plays after all.
     */
    static void over(Context c, Object player, boolean next) {
        synchronized (LOCK) {
            if (owner != player) return;
            owner = null;
        }
        to(c, IDLE, next ? 40_000 : 1500);
    }

    /** The episode waited for isn't opening: the lights back now. */
    static void notComing(Context c) {
        final int mine;
        synchronized (LOCK) {
            if (owner != null || want != IDLE) return;
            mine = ++turn;
        }
        for (Make m : MAKES) m.later(c.getApplicationContext(), IDLE, mine, 0, 0);
    }

    private static void to(Context c, final int state, long in) {
        final int mine;
        synchronized (LOCK) {
            if (want == state) return;
            want = state;
            mine = ++turn;
        }
        for (Make m : MAKES) m.later(c.getApplicationContext(), state, mine, in, 0);
    }

    /**
     * How long till it's tried again after {@code tried} misses, -1 no more: about two minutes in all. Three quick tries
     * and it gave up for the whole film, the hub still waking or the Wi-Fi just back: the first episode went on with the
     * lights up, the next one put them down (the owner, 2026-12-29).
     */
    static long again(int tried) {
        long[] wait = {2000, 2000, 5000, 10_000, 20_000, 30_000, 45_000};
        return tried < wait.length ? wait[tried] : -1;
    }

    /** One make's lights, each make on its own thread: one that's slow or gone doesn't hold the other back. */
    private abstract static class Make {
        final ScheduledExecutorService line = Executors.newSingleThreadScheduledExecutor(r -> new SafeThread(r, "lights"));
        // only on its thread: what its lights are at now, and how they were before
        int at = IDLE;
        private Map<Lutron.Light, Integer> before, were;
        private long wereAt;
        /** Put up by hand during the film: a pause and going on leave them so, till they're put down or it's left. */
        boolean hand;
        /** How high each was when put down by hand. */
        private final Map<String, Integer> last = new java.util.HashMap<>();

        /** What each of {@code of} is at, and the level the film (or its pause) has it at, and how high it was last up, 0 when it wasn't: {@code [now, film, low, was]}. */
        int[][] look(Context c, List<Lutron.Light> of) throws IOException, GeneralSecurityException {
            SharedPreferences p = prefs(c);
            int start = p.getInt(START, 0), pause = p.getInt(PAUSE, 20);
            int[] now = levels(c, of);
            int[][] r = new int[of.size()][];
            for (int i = 0; i < r.length; i++) {
                Lutron.Light l = of.get(i);
                Integer b = before == null || at == IDLE ? null : before.get(l);
                int film = b == null ? 0 : Math.max(0, level(PLAYING, b, l.dims, start, pause));
                // in a pause too: the key goes up to that same level, so there it puts them down
                int low = film;
                // during a film, as they were before it; with none on, as last put down by hand
                Integer k = at == IDLE ? last.get(l.zone) : null;
                r[i] = new int[]{now[i], film, low, b != null && lit(b, low) ? b : k != null && lit(k, low) ? k : 0};
            }
            return r;
        }

        /** Up as they were before the film, or down as the film has them. */
        void byHand(Context c, List<Lutron.Light> of, int[][] now, boolean up, boolean known) throws IOException, GeneralSecurityException {
            Map<Lutron.Light, Integer> to = new LinkedHashMap<>(), was = new LinkedHashMap<>();
            for (int i = 0; i < now.length; i++) {
                Lutron.Light l = of.get(i);
                if (now[i][0] < 0) continue;
                if (!up && lit(now[i][0], now[i][2])) last.put(l.zone, now[i][0]);
                int v = up ? upTo(now[i][3], known, now[i][2], l.dims, prefs(c).getInt(PAUSE, 20)) : now[i][1];
                // one he had off before the film stays off, unless they all were
                if (v < 0) continue;
                to.put(l, v);
                was.put(l, now[i][0]);
            }
            if (!to.isEmpty()) set(c, to, was, 1);
            hand = up && at != IDLE;
        }

        abstract boolean mine(Lutron.Light l);

        /** Its line opened ahead of the player's key, when it has one to keep. */
        void near(Context c) {
        }

        abstract int[] levels(Context c, List<Lutron.Light> of) throws IOException, GeneralSecurityException;

        /** To their levels; {@code was} is where each is thought to be now. */
        abstract void set(Context c, Map<Lutron.Light, Integer> to, Map<Lutron.Light, Integer> was, int seconds) throws IOException, GeneralSecurityException;

        void later(final Context app, final int state, final int mine, long in, final int tried) {
            line.schedule(() -> {
                synchronized (LOCK) {
                    if (mine != turn) return;
                }
                try {
                    apply(app, state);
                } catch (IOException | GeneralSecurityException | RuntimeException e) {
                    // no reason on screen over a film: Settings → Lights says it when tried there
                    Trouble.note("LIGHTS", "not reached, try " + (tried + 1) + ": " + e.getClass().getSimpleName());
                    // the room isn't left dark for one missed answer
                    long next = again(tried);
                    if (next >= 0) later(app, state, mine, next, tried + 1);
                }
            }, in, TimeUnit.MILLISECONDS);
        }

        void apply(Context c, int state) throws IOException, GeneralSecurityException {
            if (state == at) return;
            if (hand && state != IDLE) {
                at = state;
                return;
            }
            final boolean up = hand;
            hand = false;
            SharedPreferences p = prefs(c);
            if (state == IDLE && (before == null || !p.getBoolean(BACK, true))) {
                before = null;
                at = IDLE;
                return;
            }
            if (before == null) {
                // the last film left a moment ago, the lights still on their way up: how they were before that one
                if (were != null && android.os.SystemClock.uptimeMillis() - wereAt < 8000) before = were;
                else {
                    List<Lutron.Light> of = new ArrayList<>();
                    for (Lutron.Light x : chosen(c)) if (mine(x)) of.add(x);
                    Map<Lutron.Light, Integer> now = new LinkedHashMap<>();
                    if (!of.isEmpty()) {
                        int[] v = levels(c, of);
                        int said = 0;
                        for (int i = 0; i < v.length; i++) {
                            if (v[i] >= 0) said++;
                            if (v[i] > 0) now.put(of.get(i), v[i]);
                        }
                        // none said how it is: that isn't "all off", which left them up for the whole film; asked again
                        if (said == 0) throw new IOException("no level said");
                        Trouble.note("LIGHTS", "a film: " + now.size() + " on of " + of.size() + ", " + said + " answered");
                    }
                    before = now;
                }
            }
            int start = p.getInt(START, 0), pause = p.getInt(PAUSE, 20);
            Map<Lutron.Light, Integer> to = new LinkedHashMap<>(), was = new LinkedHashMap<>();
            for (Map.Entry<Lutron.Light, Integer> e : before.entrySet()) {
                int v = level(state, e.getValue(), e.getKey().dims, start, pause), w = level(at, e.getValue(), e.getKey().dims, start, pause);
                if (v < 0) continue;
                to.put(e.getKey(), v);
                // put up by hand they're at a pause's level
                if (up) w = level(PAUSED, e.getValue(), e.getKey().dims, start, pause);
                was.put(e.getKey(), w < 0 ? e.getValue() : w);
            }
            if (!to.isEmpty()) set(c, to, was, state == PLAYING ? 2 : 1);
            at = state;
            if (state == IDLE) {
                were = before;
                wereAt = android.os.SystemClock.uptimeMillis();
                before = null;
            }
        }
    }

    private static final Make LUTRON = new Make() {
        /** The line to the hub, kept open while a film's on, so a pause or the end shows at once. */
        private Lutron hub;
        private int tending;

        @Override
        boolean mine(Lutron.Light l) {
            return l.zone.indexOf(':') < 0;
        }

        @Override
        int[] levels(Context c, List<Lutron.Light> of) throws IOException, GeneralSecurityException {
            boolean kept = hub != null;
            try {
                if (hub == null) hub = connect(c);
                int[] v = hub.levels(of);
                tend(c);
                return v;
            } catch (IOException e) {
                hangUp();
                // a line kept open that had died: once more on a new one, at once
                if (kept) return levels(c, of);
                throw e;
            }
        }

        @Override
        void set(Context c, Map<Lutron.Light, Integer> to, Map<Lutron.Light, Integer> was, int seconds) throws IOException, GeneralSecurityException {
            boolean kept = hub != null;
            try {
                if (hub == null) hub = connect(c);
                hub.set(to, seconds);
                tend(c);
            } catch (IOException e) {
                hangUp();
                if (!kept) throw e;
                set(c, to, was, seconds);
            }
        }

        /** The line looked after: a word every 45 seconds with a film on, hung up a little after. */
        private void tend(final Context c) {
            final int mine = ++tending;
            line.schedule(() -> {
                if (mine != tending || hub == null) return;
                if (at == IDLE && watching == null) {
                    hangUp();
                    return;
                }
                try {
                    hub.ping();
                    tend(c);
                } catch (IOException e) {
                    // a new one when there's something to do
                    hangUp();
                }
            }, 45, TimeUnit.SECONDS);
        }

        @Override
        void near(Context c) {
            if (hub != null) return;
            boolean any = false;
            for (Lutron.Light l : chosen(c)) any |= mine(l);
            if (!any) return;
            try {
                hub = connect(c);
                tend(c);
            } catch (IOException | GeneralSecurityException e) {
                Trouble.note("LIGHTS", "not ready for the player's key: " + e.getClass().getSimpleName());
            }
        }

        private void hangUp() {
            if (hub != null) hub.close();
            hub = null;
        }
    };

    /** A make with its lights on the Wi-Fi by themselves ({@link WifiLights}). */
    private static final class Wifi extends Make {
        private final WifiLights of;
        private long lookedAt = -600_000;

        Wifi(WifiLights of) {
            this.of = of;
        }

        /** Looked for again, the router may have given them other numbers; true when it had. */
        private boolean look(Context c) throws IOException {
            lookedAt = android.os.SystemClock.uptimeMillis();
            Map<String, String> now = new LinkedHashMap<>();
            for (WifiLights.Found f : of.find(neighbours(), 1500).values()) now.put(of.letter + ":" + f.id, f.host);
            return keepHosts(c, now);
        }

        @Override
        boolean mine(Lutron.Light l) {
            return l.zone.startsWith(of.letter + ":");
        }

        @Override
        int[] levels(Context c, List<Lutron.Light> l) throws IOException {
            Map<String, String> where = hosts(c);
            Map<String, Integer> got = of.levels(at(where, l));
            if (got.isEmpty()) {
                if (look(c)) got = of.levels(at(where = hosts(c), l));
            } else if (got.size() < l.size() && android.os.SystemClock.uptimeMillis() - lookedAt > 600_000) {
                // one didn't answer (unplugged, or given another number): looked for after, the others not held up by it
                line.schedule(() -> {
                    try {
                        look(c);
                    } catch (IOException ignored) {
                    }
                }, 5, TimeUnit.SECONDS);
            }
            int[] v = new int[l.size()];
            for (int i = 0; i < v.length; i++) {
                Integer x = got.get(where.get(l.get(i).zone));
                v[i] = x == null ? -1 : x;
            }
            return v;
        }

        @Override
        void set(Context c, Map<Lutron.Light, Integer> to, Map<Lutron.Light, Integer> was, int seconds) throws IOException {
            Map<String, String> where = hosts(c);
            Map<String, Integer> t = new LinkedHashMap<>(), w = new LinkedHashMap<>();
            for (Map.Entry<Lutron.Light, Integer> e : to.entrySet()) {
                String h = where.get(e.getKey().zone);
                if (h == null) continue;
                t.put(h, e.getValue());
                if (was.get(e.getKey()) != null) w.put(h, was.get(e.getKey()));
            }
            of.set(t, w, seconds * 1000);
        }

        private static List<String> at(Map<String, String> where, List<Lutron.Light> l) {
            List<String> a = new ArrayList<>();
            for (Lutron.Light x : l) if (where.get(x.zone) != null) a.add(where.get(x.zone));
            return a;
        }
    }

    private static final Make HUE = new Make() {
        @Override
        boolean mine(Lutron.Light l) {
            return l.zone.startsWith("h:");
        }

        @Override
        int[] levels(Context c, List<Lutron.Light> of) throws IOException, GeneralSecurityException {
            try {
                return bridge(c).levels(of);
            } catch (IOException e) {
                // the router gave it another number: found again, and only the one paired with is spoken to
                String was = prefs(c).getString("hue_host", "");
                for (String h : Hue.find(neighbours())) {
                    if (h.equals(was)) continue;
                    prefs(c).edit().putString("hue_host", h).apply();
                    try {
                        return bridge(c).levels(of);
                    } catch (IOException ignored) {
                        prefs(c).edit().putString("hue_host", was).apply();
                    }
                }
                throw e;
            }
        }

        @Override
        void set(Context c, Map<Lutron.Light, Integer> to, Map<Lutron.Light, Integer> was, int seconds) throws IOException, GeneralSecurityException {
            bridge(c).set(to, seconds);
        }
    };

    /** Alexa's routines: no levels to read or set, only the button for each moment. */
    private static final Make ALEXA = new Make() {
        @Override
        boolean mine(Lutron.Light l) {
            return false;
        }

        @Override
        int[] levels(Context c, List<Lutron.Light> of) {
            return new int[of.size()];
        }

        @Override
        void set(Context c, Map<Lutron.Light, Integer> to, Map<Lutron.Light, Integer> was, int seconds) {
        }

        @Override
        void apply(Context c, int state) throws IOException, GeneralSecurityException {
            if (state == at) return;
            if (hand && state != IDLE && at != IDLE) {
                at = state;
                return;
            }
            hand = false;
            // no button for a pause (two are enough): nothing said then, nor again as it goes on
            if (state == PAUSED && prefs(c).getString(MOMENTS[1], "").isEmpty()) return;
            press(c, state == PLAYING ? 0 : state == PAUSED ? 1 : 2);
            at = state;
        }
    };

    private static final Make[] MAKES = {LUTRON, HUE, new Wifi(WifiLights.GOVEE), new Wifi(WifiLights.WIZ), new Wifi(WifiLights.LIFX), ALEXA};

    /** What a light that was at {@code was} goes to; -1 to leave it. */
    static int level(int state, int was, boolean dims, int start, int pause) {
        if (state == IDLE) return was;
        int v = state == PLAYING ? start : pause;
        if (v == LEAVE) return -1;
        if (v >= AS_WERE) return was;
        // a switch: off for the film; on in a pause that asks for any light
        if (!dims) return state == PLAYING ? (v < 100 ? 0 : was) : v > 0 ? was : 0;
        return Math.min(was, v);
    }

    // ---- the player's own key ------------------------------------------------------------------

    /** Whether the player has something to put up and down: a light picked, or Alexa's two routines. */
    static boolean key(Context c) {
        return can() && (!chosen(c).isEmpty() || alexaKey(c));
    }

    private static boolean alexaKey(Context c) {
        return alexa(c) && !prefs(c).getString(MOMENTS[0], "").isEmpty() && !prefs(c).getString(MOMENTS[2], "").isEmpty();
    }

    /** The player that's open: the box's line is kept for its key, so a press is answered at once. */
    private static volatile Object watching;

    static void near(Context c, Object player) {
        if (watching == player || !key(c)) return;
        watching = player;
        final Context app = c.getApplicationContext();
        // after the film's own, which opens it too
        LUTRON.line.schedule(() -> {
            if (watching == player) LUTRON.near(app);
        }, 1500, TimeUnit.MILLISECONDS);
    }

    static void far(Object player) {
        if (watching == player) watching = null;
    }

    /** Clearly over what the film has it at (a dimmer's answer can be a point or two off). */
    static boolean lit(int now, int low) {
        return now > low + 3;
    }

    /**
     * Where a light goes up to: the level of a pause, as set (the owner, 2027-01-01: "como cuando uno para una película,
     * no al 100"), never over what it was; as it was when a pause leaves them alone. One that was off is left (-1), unless
     * none of them is known to have been on.
     */
    static int upTo(int was, boolean known, int low, boolean dims, int pause) {
        if (was <= 0 && known) return -1;
        int from = was > 0 ? was : 100, v = level(PAUSED, from, dims, 0, pause);
        return v >= 0 && lit(v, low) ? v : from;
    }

    /**
     * The player's light key (the owner, 2027-01-01: "para prender la luz ahí mismo"): up when the room is as the film
     * has it, down when it's lit. 1 up, 0 down, -1 nothing answered, -2 the Lutron box isn't there, -3 it doesn't let
     * Lumen in. Not on the screen's thread.
     */
    static int byHand(final Context c) {
        asked();
        final List<Lutron.Light> all = chosen(c);
        Map<Make, List<Lutron.Light>> of = new LinkedHashMap<>();
        for (Make m : MAKES) for (Lutron.Light x : all) if (m.mine(x)) {
            if (!of.containsKey(m)) of.put(m, new ArrayList<>());
            of.get(m).add(x);
        }
        Map<Make, java.util.concurrent.Future<int[][]>> asked = new LinkedHashMap<>();
        for (Map.Entry<Make, List<Lutron.Light>> e : of.entrySet()) asked.put(e.getKey(), e.getKey().line.submit(() -> e.getKey().look(c, e.getValue())));
        Map<Make, int[][]> got = new LinkedHashMap<>();
        boolean lit = false, said = false, some = false;
        final Throwable[] why = {null};
        for (Map.Entry<Make, java.util.concurrent.Future<int[][]>> e : asked.entrySet()) {
            int[][] r = wait(e.getValue(), why);
            if (r == null) continue;
            got.put(e.getKey(), r);
            for (int[] x : r) {
                said |= x[0] >= 0;
                lit |= lit(x[0], x[2]);
                some |= x[0] >= 0 && x[3] > 0;
            }
        }
        final boolean alexa = alexaKey(c);
        // Alexa doesn't say how the lights are: the other way from the last press
        final boolean up = said ? !lit : !ALEXA.hand, known = some;
        List<java.util.concurrent.Future<Boolean>> done = new ArrayList<>();
        for (Map.Entry<Make, int[][]> e : got.entrySet()) done.add(e.getKey().line.submit(() -> {
            e.getKey().byHand(c, of.get(e.getKey()), e.getValue(), up, known);
            return true;
        }));
        boolean any = false;
        if (!said) done.clear();
        if (alexa) done.add(ALEXA.line.submit(() -> {
            press(c, up ? 2 : 0);
            ALEXA.hand = up;
            return true;
        }));
        for (java.util.concurrent.Future<Boolean> f : done) any |= wait(f, why) != null;
        return any ? up ? 1 : 0 : why[0] instanceof Gone ? -2 : why[0] instanceof Refused ? -3 : -1;
    }

    private static <T> T wait(java.util.concurrent.Future<T> f, Throwable[] said) {
        try {
            // a box that moved is looked for all over the network first
            return f.get(40, TimeUnit.SECONDS);
        } catch (InterruptedException | java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
            f.cancel(false);
            Throwable why = e.getCause() == null ? e : e.getCause();
            if (said[0] == null) said[0] = why;
            Trouble.note("LIGHTS", "the player's key: " + why.getClass().getSimpleName());
            return null;
        }
    }

    /** Settings → Try it: those picked down as for a film, and back after a few seconds. Null when it went well. */
    static Exception tryIt(Context c) {
        return show(c, chosen(c), 3000);
    }

    /** One light changed for a moment, to see which it is: most on the Wi-Fi have no name. */
    static Exception blink(Context c, Lutron.Light l) {
        return show(c, Collections.singletonList(l), 600);
    }

    private static Exception show(final Context c, List<Lutron.Light> all, final int ms) {
        final int start = prefs(c).getInt(START, 0);
        List<java.util.concurrent.Future<Exception>> done = new ArrayList<>();
        for (final Make m : MAKES) {
            final List<Lutron.Light> of = new ArrayList<>();
            for (Lutron.Light x : all) if (m.mine(x)) of.add(x);
            if (of.isEmpty()) continue;
            done.add(m.line.submit(() -> {
                try {
                    int[] v = m.levels(c, of);
                    Map<Lutron.Light, Integer> now = new LinkedHashMap<>(), to = new LinkedHashMap<>();
                    boolean none = true;
                    for (int i = 0; i < v.length; i++) {
                        if (v[i] < 0) continue;
                        none = false;
                        now.put(of.get(i), v[i]);
                        // one that's off is lit, so there's something to see
                        to.put(of.get(i), v[i] == 0 ? (of.get(i).dims ? 40 : 100) : Math.max(0, level(PLAYING, v[i], of.get(i).dims, start, 0)));
                    }
                    if (none) return new IOException("no answer");
                    m.set(c, to, now, 1);
                    Thread.sleep(ms);
                    m.set(c, now, to, 1);
                    return null;
                } catch (IOException | GeneralSecurityException | InterruptedException | RuntimeException e) {
                    return e;
                }
            }));
        }
        Exception bad = null;
        for (java.util.concurrent.Future<Exception> f : done) {
            try {
                Exception e = f.get();
                if (e != null) bad = e;
            } catch (InterruptedException | java.util.concurrent.ExecutionException e) {
                bad = e;
            }
        }
        return bad;
    }

    // ---- the lights ----------------------------------------------------------------------------

    /** Every light known, as last read: the hubs', then those on the Wi-Fi. */
    static List<Lutron.Light> all(Context c) {
        List<Lutron.Light> l = new ArrayList<>();
        for (String s : (prefs(c).getString("lights", "") + prefs(c).getString("hue_lights", "") + prefs(c).getString("govee", "")).split("\n")) {
            String[] f = s.split("\t", 3);
            if (f.length == 3) l.add(new Lutron.Light(f[0], f[2], f[1].equals("1")));
        }
        return l;
    }

    static boolean uses(Context c, Lutron.Light l) {
        return prefs(c).getStringSet("use", Collections.<String>emptySet()).contains(l.zone);
    }

    static void use(Context c, Lutron.Light l, boolean on) {
        Set<String> s = new HashSet<>(prefs(c).getStringSet("use", Collections.<String>emptySet()));
        if (on) s.add(l.zone);
        else s.remove(l.zone);
        prefs(c).edit().putStringSet("use", s).apply();
    }

    private static List<Lutron.Light> chosen(Context c) {
        List<Lutron.Light> l = new ArrayList<>();
        for (Lutron.Light x : all(c)) if (uses(c, x)) l.add(x);
        return l;
    }

    /** The hubs' lights read again. */
    static void read(Context c) throws IOException, GeneralSecurityException {
        if (hue(c)) keepHue(c, bridge(c).lights());
        if (!paired(c)) return;
        try (Lutron l = connect(c)) {
            keep(c, l.lights());
        }
    }

    private static void keep(Context c, List<Lutron.Light> l) {
        StringBuilder b = new StringBuilder();
        for (Lutron.Light x : l) b.append(x.zone).append('\t').append(x.dims ? '1' : '0').append('\t').append(x.name.replace('\t', ' ').replace('\n', ' ')).append('\n');
        prefs(c).edit().putString("lights", b.toString()).apply();
    }

    static void forget(Context c) {
        prefs(c).edit().remove("pass").remove("host").remove("lights").apply();
    }

    // ---- Alexa ---------------------------------------------------------------------------------

    /** The button for each moment, started, paused and over: where its id is kept. */
    static final String[] MOMENTS = {"va_start", "va_pause", "va_end"};

    static boolean alexa(Context c) {
        return can() && !prefs(c).getString("va", "").isEmpty();
    }

    /** Voice Monkey's token, tried, then kept locked; the buttons with it, each at the moment its name says. */
    static void alexa(Context c, String token) throws IOException, GeneralSecurityException {
        List<Monkey.Button> b = Monkey.buttons(Monkey.AT, token);
        prefs(c).edit().putString("va", lock(token)).commit();
        keepButtons(c, b);
    }

    /** The same from the phone, with the button it has for each moment. */
    static void alexa(Context c, String token, String[] at) throws IOException, GeneralSecurityException {
        SharedPreferences.Editor e = prefs(c).edit();
        for (int k = 0; k < 3; k++) e.putString(MOMENTS[k], at[k]);
        alexa(c, token);
        // an empty one is "nothing at that moment", not one to be guessed
        e.apply();
    }

    /** The token and the button for each moment, for the account (locked there); null with none, or when it can't be read. */
    static org.json.JSONObject alexaOf(Context c) {
        if (!alexa(c)) return null;
        try {
            SharedPreferences p = prefs(c);
            return new org.json.JSONObject().put("token", unlock(p.getString("va", ""))).put("start", p.getString(MOMENTS[0], ""))
                    .put("pause", p.getString(MOMENTS[1], "")).put("end", p.getString(MOMENTS[2], ""));
        } catch (Exception e) {
            return null;
        }
    }

    static void readAlexa(Context c) throws IOException, GeneralSecurityException {
        keepButtons(c, Monkey.buttons(Monkey.AT, unlock(prefs(c).getString("va", ""))));
    }

    private static void keepButtons(Context c, List<Monkey.Button> of) {
        StringBuilder s = new StringBuilder();
        Set<String> ids = new HashSet<>();
        for (Monkey.Button b : of) {
            ids.add(b.id);
            s.append(b.id).append('\t').append(b.name.replace('\t', ' ').replace('\n', ' ')).append('\n');
        }
        SharedPreferences.Editor e = prefs(c).edit().putString("va_all", s.toString());
        for (int k = 0; k < 3; k++) if (!ids.contains(prefs(c).getString(MOMENTS[k], ""))) e.putString(MOMENTS[k], Monkey.named(of, k));
        e.apply();
    }

    static List<Monkey.Button> buttons(Context c) {
        List<Monkey.Button> l = new ArrayList<>();
        for (String s : prefs(c).getString("va_all", "").split("\n")) {
            int k = s.indexOf('\t');
            if (k > 0) l.add(new Monkey.Button(s.substring(0, k), s.substring(k + 1)));
        }
        return l;
    }

    private static void press(Context c, int moment) throws IOException, GeneralSecurityException {
        String id = prefs(c).getString(MOMENTS[moment], "");
        if (id.isEmpty() || !alexa(c)) return;
        Monkey.press(Monkey.AT, unlock(prefs(c).getString("va", "")), id);
    }

    /** Settings → Try it: the start's routine, and the end's some seconds after. */
    static void tryAlexa(Context c) throws IOException, GeneralSecurityException, InterruptedException {
        press(c, 0);
        Thread.sleep(7000);
        press(c, 2);
    }

    static void forgetAlexa(Context c) {
        SharedPreferences.Editor e = prefs(c).edit().remove("va").remove("va_all");
        for (String m : MOMENTS) e.remove(m);
        e.apply();
    }

    // ---- on the Wi-Fi: Govee, WiZ, LIFX ----------------------------------------------------------

    /** One with no hub, found on the Wi-Fi by itself. */
    static boolean wifi(Lutron.Light l) {
        for (WifiLights w : WifiLights.ALL) if (l.zone.startsWith(w.letter + ":")) return true;
        return false;
    }

    /** They're looked for, all makes at once, and kept beside those known (one unplugged just now isn't forgotten): how many answered. */
    static int findWifi(Context c) {
        final List<String> near = neighbours();
        final List<java.util.concurrent.Future<Map<String, WifiLights.Found>>> asked = new ArrayList<>();
        ExecutorService pool = Executors.newFixedThreadPool(WifiLights.ALL.length);
        for (final WifiLights w : WifiLights.ALL) asked.add(pool.submit(() -> w.find(near, 3000)));
        pool.shutdown();
        Map<String, String> where = new LinkedHashMap<>(), names = new LinkedHashMap<>();
        for (Lutron.Light l : all(c)) if (wifi(l)) names.put(l.zone, l.name);
        for (int k = 0; k < asked.size(); k++) {
            Map<String, WifiLights.Found> got;
            try {
                got = asked.get(k).get();
            } catch (InterruptedException | java.util.concurrent.ExecutionException e) {
                continue;
            }
            for (WifiLights.Found f : got.values()) {
                String id = WifiLights.ALL[k].letter + ":" + f.id, name = f.name;
                where.put(id, f.host);
                if (names.containsKey(id)) continue;
                for (int n = 2; names.containsValue(name); n++) name = f.name + " (" + n + ")";
                names.put(id, name);
            }
        }
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> e : names.entrySet()) b.append(line(e.getKey(), true, e.getValue()));
        // kept where the Govee ones were, the first of them
        prefs(c).edit().putString("govee", b.toString()).apply();
        keepHosts(c, where);
        return where.size();
    }

    private static String line(String id, boolean dims, String name) {
        return id + "\t" + (dims ? '1' : '0') + "\t" + name.replace('\t', ' ').replace('\n', ' ') + "\n";
    }

    private static Map<String, String> hosts(Context c) {
        Map<String, String> m = new LinkedHashMap<>();
        for (String s : prefs(c).getString("govee_at", "").split("\n")) {
            int k = s.indexOf('\t');
            if (k > 0) m.put(s.substring(0, k), s.substring(k + 1));
        }
        return m;
    }

    /** Where these are now, beside where the others were; true when one had moved. The makes look on threads of their own. */
    private static synchronized boolean keepHosts(Context c, Map<String, String> now) {
        Map<String, String> m = hosts(c);
        boolean moved = false;
        for (Map.Entry<String, String> e : now.entrySet()) moved |= !e.getValue().equals(m.put(e.getKey(), e.getValue()));
        if (!moved) return false;
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> e : m.entrySet()) b.append(e.getKey()).append('\t').append(e.getValue()).append('\n');
        prefs(c).edit().putString("govee_at", b.toString()).commit();
        return true;
    }

    // ---- Philips Hue ---------------------------------------------------------------------------

    static boolean hue(Context c) {
        return can() && !prefs(c).getString("hue", "").isEmpty();
    }

    static List<String> findHue() {
        return Hue.find(neighbours());
    }

    static void pairHue(Context c, String host, Lutron.Ready ready) throws IOException, GeneralSecurityException {
        Hue.Pass p = Hue.pair(host, Lutron.PRESS_MS, ready);
        List<Lutron.Light> l = new Hue(host, p).lights();
        prefs(c).edit().putString("hue_host", host).putString("hue", lock(p.user + "\n" + p.pin)).commit();
        keepHue(c, l);
    }

    private static Hue bridge(Context c) throws IOException, GeneralSecurityException {
        String[] f = unlock(prefs(c).getString("hue", "")).split("\n", 2);
        if (f.length < 2) throw new IOException("not paired");
        return new Hue(prefs(c).getString("hue_host", ""), new Hue.Pass(f[0], f[1]));
    }

    private static void keepHue(Context c, List<Lutron.Light> l) {
        StringBuilder b = new StringBuilder();
        for (Lutron.Light x : l) b.append(line(x.zone, x.dims, x.name));
        prefs(c).edit().putString("hue_lights", b.toString()).apply();
    }

    static void forgetHue(Context c) {
        prefs(c).edit().remove("hue").remove("hue_host").remove("hue_lights").apply();
    }

    // ---- the hub -------------------------------------------------------------------------------

    /** Pairs with the hub at {@code host}, then reads its lights. */
    static void pair(Context c, String host, Lutron.Ready ready) throws IOException, GeneralSecurityException {
        Lutron.Pass p = Lutron.pair(host, Lutron.PAIR_PORT, Lutron.PRESS_MS, ready);
        List<Lutron.Light> l;
        try (Lutron hub = Lutron.connect(host, Lutron.PORT, p)) {
            l = hub.lights();
        }
        prefs(c).edit().putString("host", host).putString("pass", lock(p.key + "\n\n" + p.cert.trim() + "\n\n" + p.ca.trim())).commit();
        keep(c, l);
    }

    private static Lutron connect(Context c) throws IOException, GeneralSecurityException {
        String[] f = unlock(prefs(c).getString("pass", "")).split("\n\n", 3);
        if (f.length < 3) throw new IOException("not paired");
        Lutron.Pass p = new Lutron.Pass(f[0], f[1], f[2]);
        String host = prefs(c).getString("host", "");
        try {
            return Lutron.connect(host, Lutron.PORT, p);
        } catch (IOException e) {
            // there, and it doesn't let Lumen in: looking for it again changes nothing
            boolean refused = e instanceof javax.net.ssl.SSLException;
            // the router gave it another number: found again, and only the one it paired with lets Lumen in. The same
            // number too: behind a repeater it can miss the first knock, and it was passed over (the owner, 2027-01-01)
            // looked for and not there a moment ago: not again at every try of every film, 250 addresses each time
            long now = android.os.SystemClock.uptimeMillis();
            if (now - missedAt < (now - askedAt < 60_000 ? 45_000 : 600_000) && !answers(host, Lutron.PORT)) throw new Gone();
            List<String> there = findNow(c, host);
            for (String h : there) {
                try {
                    Lutron l = Lutron.connect(h, Lutron.PORT, p);
                    prefs(c).edit().putString("host", h).apply();
                    return l;
                } catch (IOException x) {
                    refused = x instanceof javax.net.ssl.SSLException;
                }
            }
            if (refused) throw new Refused();
            if (there.isEmpty()) {
                missedAt = android.os.SystemClock.uptimeMillis();
                throw new Gone();
            }
            throw e;
        }
    }

    /** When the box was last looked for all over and not found, and when someone last pressed for it. */
    private static volatile long missedAt = -600_000, askedAt = -600_000;

    /** Someone is waiting for the lights: a box not found a while ago is looked for again. */
    static void asked() {
        askedAt = android.os.SystemClock.uptimeMillis();
    }

    /** What to say when they weren't reached. */
    static int say(Throwable e) {
        return e instanceof Gone ? R.string.lt_key_gone : e instanceof Refused ? R.string.lt_key_refused : R.string.lt_lost;
    }

    /** The box isn't on the network; it's there and doesn't let Lumen in. */
    private static final class Gone extends IOException {
    }

    private static final class Refused extends IOException {
    }

    /** The boxes there, soon: listened for and knocked for at the same time; {@code first}, where it was, asked on its own. */
    private static List<String> findNow(final Context c, String first) {
        if (!first.isEmpty() && answers(first, Lutron.PORT)) return Collections.singletonList(first);
        final Set<String> found = Collections.synchronizedSet(new LinkedHashSet<String>());
        Thread k = new SafeThread(() -> knock(found), "lights knock");
        k.start();
        found.addAll(heard(c, 4000));
        try {
            if (found.isEmpty()) k.join(16_000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        synchronized (found) {
            return new ArrayList<>(found);
        }
    }

    /**
     * The Lutron hubs on this network: as they call themselves, and when none is heard (behind a Wi-Fi repeater they often
     * aren't: the owner's is) each address of the TV's own network knocked on at the hub's own door.
     */
    static List<String> find(Context c, long ms) {
        Set<String> found = Collections.synchronizedSet(new LinkedHashSet<>(heard(c, ms)));
        if (found.isEmpty()) knock(found);
        synchronized (found) {
            return new ArrayList<>(found);
        }
    }

    /** Those that say they're there. */
    private static List<String> heard(Context c, long ms) {
        final Set<String> found = Collections.synchronizedSet(new LinkedHashSet<String>());
        final NsdManager nsd = (NsdManager) c.getApplicationContext().getSystemService(Context.NSD_SERVICE);
        final CountDownLatch done = new CountDownLatch(1);
        if (nsd != null) {
            NsdManager.DiscoveryListener l = new NsdManager.DiscoveryListener() {
                @Override
                public void onServiceFound(NsdServiceInfo i) {
                    try {
                        nsd.resolveService(i, new NsdManager.ResolveListener() {
                            @Override
                            public void onResolveFailed(NsdServiceInfo x, int error) {
                            }

                            @Override
                            public void onServiceResolved(NsdServiceInfo x) {
                                InetAddress a = x.getHost();
                                if (!(a instanceof Inet4Address)) return;
                                found.add(a.getHostAddress());
                                done.countDown();
                            }
                        });
                    } catch (RuntimeException ignored) {
                    }
                }

                @Override
                public void onServiceLost(NsdServiceInfo i) {
                }

                @Override
                public void onDiscoveryStarted(String t) {
                }

                @Override
                public void onDiscoveryStopped(String t) {
                }

                @Override
                public void onStartDiscoveryFailed(String t, int error) {
                    done.countDown();
                }

                @Override
                public void onStopDiscoveryFailed(String t, int error) {
                }
            };
            try {
                nsd.discoverServices("_lutron._tcp", NsdManager.PROTOCOL_DNS_SD, l);
                done.await(ms, TimeUnit.MILLISECONDS);
            } catch (InterruptedException | RuntimeException ignored) {
            }
            try {
                nsd.stopServiceDiscovery(l);
            } catch (RuntimeException ignored) {
            }
        }
        synchronized (found) {
            return new ArrayList<>(found);
        }
    }

    private static void knock(final Set<String> found) {
        final ExecutorService many = Executors.newFixedThreadPool(32);
        // both of its doors: something else at home may have one of them
        for (final String h : neighbours()) many.execute(() -> {
            if (answers(h, Lutron.PAIR_PORT) && answers(h, Lutron.PORT)) found.add(h);
        });
        many.shutdown();
        try {
            many.awaitTermination(15, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
        }
        many.shutdownNow();
    }

    /** Every other address of the TV's own home network. */
    private static List<String> neighbours() {
        List<String> l = new ArrayList<>();
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback() || n.isPointToPoint()) continue;
                for (InterfaceAddress a : n.getInterfaceAddresses()) {
                    if (!(a.getAddress() instanceof Inet4Address) || !a.getAddress().isSiteLocalAddress()) continue;
                    byte[] own = a.getAddress().getAddress();
                    for (int i = 1; i < 255; i++)
                        if (i != (own[3] & 0xff)) l.add((own[0] & 0xff) + "." + (own[1] & 0xff) + "." + (own[2] & 0xff) + "." + i);
                }
            }
        } catch (IOException | RuntimeException ignored) {
        }
        return l;
    }

    private static boolean answers(String host, int port) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(host, port), 700);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    // ---- the key, locked by Android's keystore ---------------------------------------------------

    private static SecretKey vault() throws GeneralSecurityException, IOException {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        KeyStore.Entry e = ks.getEntry("lumen_lights", null);
        if (e instanceof KeyStore.SecretKeyEntry) return ((KeyStore.SecretKeyEntry) e).getSecretKey();
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder("lumen_lights", KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return g.generateKey();
    }

    private static String lock(String text) throws GeneralSecurityException, IOException {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, vault());
        return Lutron.b64(c.getIV()) + ":" + Lutron.b64(c.doFinal(text.getBytes(StandardCharsets.UTF_8)));
    }

    private static String unlock(String kept) throws GeneralSecurityException, IOException {
        int k = kept.indexOf(':');
        if (k < 0) return "";
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, vault(), new GCMParameterSpec(128, Lutron.un64(kept.substring(0, k))));
        return new String(c.doFinal(Lutron.un64(kept.substring(k + 1))), StandardCharsets.UTF_8);
    }
}
