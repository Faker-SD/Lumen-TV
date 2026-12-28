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
    static final String START = "start", PAUSE = "pause", BACK = "back", GAMES = "games", FROM = "from", UNTIL = "until";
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

    static boolean paired(Context c) {
        return can() && !prefs(c).getString("pass", "").isEmpty();
    }

    // ---- the film ------------------------------------------------------------------------------

    private static final ScheduledExecutorService LINE = Executors.newSingleThreadScheduledExecutor(r -> new SafeThread(r, "lights"));
    private static final Object LOCK = new Object();
    /** The player that has the lights: one closing after the next has begun changes nothing. */
    private static Object owner;
    private static int want = IDLE;
    /** Counts the changes asked for: an older one waiting its turn is dropped. */
    private static int turn;
    // only on LINE: what the lights are at now, and how they were before
    private static int at = IDLE;
    private static Map<Lutron.Light, Integer> before;

    /**
     * A film opening, or going on after a pause. Told as it opens, not once it plays: the lights go down with Loading (the
     * owner, 2026-12-27: they took too long).
     */
    static void playing(Context c, Object player, boolean film) {
        if (!paired(c) || !film && !prefs(c).getBoolean(GAMES, false)) return;
        synchronized (LOCK) {
            // the hours count for a film starting, not for one already on
            if (want == IDLE && owner == null && !inHours(c)) return;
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
        synchronized (LOCK) {
            if (owner != player) return;
            owner = null;
        }
        to(c, IDLE, 1500);
    }

    private static void to(Context c, final int state, long in) {
        final int mine;
        synchronized (LOCK) {
            if (want == state) return;
            want = state;
            mine = ++turn;
        }
        later(c.getApplicationContext(), state, mine, in, 2);
    }

    private static void later(final Context app, final int state, final int mine, long in, final int tries) {
        LINE.schedule(() -> {
            synchronized (LOCK) {
                if (mine != turn) return;
            }
            try {
                apply(app, state);
            } catch (IOException | GeneralSecurityException | RuntimeException e) {
                // no reason on screen over a film: Settings → Lights says it when tried there
                Trouble.note("LIGHTS", "not reached: " + e.getClass().getSimpleName());
                // the room isn't left dark for one missed answer
                if (tries > 0) later(app, state, mine, 2000, tries - 1);
            }
        }, in, TimeUnit.MILLISECONDS);
    }

    private static void apply(Context c, int state) throws IOException, GeneralSecurityException {
        if (state == at) return;
        SharedPreferences p = prefs(c);
        if (state == IDLE && before == null) {
            at = IDLE;
            return;
        }
        if (state == IDLE && !p.getBoolean(BACK, true)) {
            before = null;
            at = IDLE;
            return;
        }
        for (int go = 0; ; go++) {
            boolean kept = line != null;
            try {
                if (line == null) line = connect(c);
                put(c, line, state);
                break;
            } catch (IOException e) {
                hangUp();
                // a line kept open that had died: once more on a new one, at once
                if (!kept || go > 0) throw e;
            }
        }
        at = state;
        if (state == IDLE) {
            were = before;
            wereAt = android.os.SystemClock.uptimeMillis();
            before = null;
        }
        tend(c);
    }

    private static void put(Context c, Lutron l, int state) throws IOException {
        SharedPreferences p = prefs(c);
        if (before == null) {
            // the last film left a moment ago, the lights still on their way up: how they were before that one
            if (were != null && android.os.SystemClock.uptimeMillis() - wereAt < 8000) before = were;
            else {
                List<Lutron.Light> of = chosen(c);
                int[] v = l.levels(of);
                Map<Lutron.Light, Integer> now = new LinkedHashMap<>();
                for (int i = 0; i < v.length; i++) if (v[i] > 0) now.put(of.get(i), v[i]);
                before = now;
            }
        }
        Map<Lutron.Light, Integer> to = new LinkedHashMap<>();
        for (Map.Entry<Lutron.Light, Integer> e : before.entrySet()) {
            int v = level(state, e.getValue(), e.getKey().dims, p.getInt(START, 0), p.getInt(PAUSE, 20));
            if (v >= 0) to.put(e.getKey(), v);
        }
        l.set(to, state == PLAYING ? 2 : 1);
    }

    /** The line to the hub, kept open while a film's on, so a pause or the end shows at once. Only on LINE. */
    private static Lutron line;
    private static Map<Lutron.Light, Integer> were;
    private static long wereAt;
    private static int tending;

    /** The line looked after: a word every 45 seconds with a film on, hung up a little after. */
    private static void tend(final Context c) {
        final int mine = ++tending;
        LINE.schedule(() -> {
            if (mine != tending || line == null) return;
            if (at == IDLE) {
                hangUp();
                return;
            }
            try {
                line.ping();
            } catch (IOException e) {
                hangUp();
                try {
                    line = connect(c);
                } catch (IOException | GeneralSecurityException | RuntimeException ignored) {
                    // tried again when there's something to do
                    return;
                }
            }
            tend(c);
        }, 45, TimeUnit.SECONDS);
    }

    private static void hangUp() {
        if (line != null) line.close();
        line = null;
    }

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

    /** Settings → Try it: down as for a film, and back after a few seconds. Null when it went well. */
    static Exception tryIt(Context c) {
        try (Lutron l = connect(c)) {
            SharedPreferences p = prefs(c);
            Map<Lutron.Light, Integer> now = new LinkedHashMap<>();
            List<Lutron.Light> of = chosen(c);
            int[] v = l.levels(of);
            for (int i = 0; i < v.length; i++) now.put(of.get(i), Math.max(0, v[i]));
            Map<Lutron.Light, Integer> to = new LinkedHashMap<>();
            // one that's off is lit, so there's something to see
            for (Map.Entry<Lutron.Light, Integer> e : now.entrySet())
                to.put(e.getKey(), e.getValue() == 0 ? (e.getKey().dims ? 40 : 100) : Math.max(0, level(PLAYING, e.getValue(), e.getKey().dims, p.getInt(START, 0), 0)));
            l.set(to, 1);
            Thread.sleep(4000);
            l.set(now, 1);
            return null;
        } catch (IOException | GeneralSecurityException | InterruptedException | RuntimeException e) {
            return e;
        }
    }

    // ---- the lights ----------------------------------------------------------------------------

    /** Every light the hub has, as last read. */
    static List<Lutron.Light> all(Context c) {
        List<Lutron.Light> l = new ArrayList<>();
        for (String s : prefs(c).getString("lights", "").split("\n")) {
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

    /** The hub's lights read again. */
    static void read(Context c) throws IOException, GeneralSecurityException {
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
        prefs(c).edit().clear().apply();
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
            // the router gave it another number: found again, and only the one it paired with lets Lumen in
            for (String h : find(c, 4000)) {
                if (h.equals(host)) continue;
                try {
                    Lutron l = Lutron.connect(h, Lutron.PORT, p);
                    prefs(c).edit().putString("host", h).apply();
                    return l;
                } catch (IOException ignored) {
                }
            }
            throw e;
        }
    }

    /**
     * The Lutron hubs on this network: as they call themselves, and when none is heard (behind a Wi-Fi repeater they often
     * aren't: the owner's is) each address of the TV's own network knocked on at the hub's own door.
     */
    static List<String> find(Context c, long ms) {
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
        if (found.isEmpty()) knock(found);
        synchronized (found) {
            return new ArrayList<>(found);
        }
    }

    private static void knock(final Set<String> found) {
        final ExecutorService many = Executors.newFixedThreadPool(32);
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback() || n.isPointToPoint()) continue;
                for (InterfaceAddress a : n.getInterfaceAddresses()) {
                    if (!(a.getAddress() instanceof Inet4Address) || !a.getAddress().isSiteLocalAddress()) continue;
                    byte[] own = a.getAddress().getAddress();
                    for (int i = 1; i < 255; i++) {
                        if (i == (own[3] & 0xff)) continue;
                        final String h = (own[0] & 0xff) + "." + (own[1] & 0xff) + "." + (own[2] & 0xff) + "." + i;
                        many.execute(() -> {
                            // both of its doors: something else at home may have one of them
                            if (answers(h, Lutron.PAIR_PORT) && answers(h, Lutron.PORT)) found.add(h);
                        });
                    }
                }
            }
        } catch (IOException | RuntimeException ignored) {
        }
        many.shutdown();
        try {
            many.awaitTermination(15, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
        }
        many.shutdownNow();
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
