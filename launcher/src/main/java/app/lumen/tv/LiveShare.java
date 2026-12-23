package app.lumen.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Live TV the same on every device, as a professional app keeps it (the owner, 2026-12-21: "como Netflix"): each
 * thing on its own, with the time it was changed: a favourite, a hidden channel, a hidden folder or country, the
 * countries' order, a country's name. A change here goes to the account two seconds later; the account's are read
 * every 30 seconds and when Lumen comes forward. The newer change wins, thing by thing, so two devices never undo
 * each other, and one that missed a round sends its changes again on the next. Its own row, "live", read and
 * written by the TV, the phone and the PC alike.
 *
 * Things: "fav:" + channel name key, "hid:" + channel name key, "grp:" + folder, "co:" + country code,
 * "order" (the countries' codes), "cname:" + country code. Each {"v": value or null (taken off), "at": ms}.
 */
final class LiveShare {
    private LiveShare() {
    }

    private static final String STATE = "live_share_state";
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static Context app;
    private static boolean running;
    private static final Object lock = new Object();

    /** Watched: a change to any of these sends it two seconds later. */
    private static final Set<String> WATCHED = new HashSet<>(java.util.Arrays.asList(
            "play_m3u_favs", LivePage.HID_CH, LivePage.HID_GR, LivePage.HID_CO, LivePage.ORDER, Shelves.COUNTRY_NAMES));
    private static SharedPreferences.OnSharedPreferenceChangeListener heard;
    private static boolean applying;

    private static final Runnable soon = () -> run(false);
    private static final Runnable every = new Runnable() {
        @Override
        public void run() {
            LiveShare.run(false);
            main.postDelayed(this, 30_000);
        }
    };

    /** Started once, when Lumen opens. */
    static void start(Context c) {
        if (app != null) return;
        app = c.getApplicationContext();
        heard = (sp, key) -> {
            if (key != null && WATCHED.contains(key) && !applying) {
                main.removeCallbacks(soon);
                main.postDelayed(soon, 2_000);
            }
        };
        Prefs.of(app).registerOnSharedPreferenceChangeListener(heard);
        main.postDelayed(every, 8_000);
    }

    /**
     * How the last round went, with its time, for Settings → Lumen account (the owner, 2026-12-22: the TV's
     * countries never reached the account, and nothing said why).
     */
    static volatile String status = "";

    private static void said(Context c, String what) {
        status = android.text.format.DateFormat.getTimeFormat(c).format(new java.util.Date()) + " · " + what;
    }

    /** Lumen came forward: the others' changes read now. */
    static void now() {
        if (app == null) return;
        main.removeCallbacks(soon);
        main.postDelayed(soon, 500);
    }

    private static void run(boolean unused) {
        final Context c = app;
        if (c == null || !LumenSync.signedIn(c)) return;
        synchronized (lock) {
            if (running) return;
            running = true;
        }
        new SafeThread(() -> {
            try {
                once(c);
            } catch (Throwable e) {
                Trouble.caught("live share", e);
                said(c, "stopped (" + e.getClass().getSimpleName() + ")");
            } finally {
                synchronized (lock) {
                    running = false;
                }
            }
        }, "live-share").start();
    }

    // ---- here ---------------------------------------------------------------------------------

    /** This TV's things as they are now. */
    private static JSONObject here(Context c, Sync3.Index ix) throws JSONException {
        JSONObject o = new JSONObject();
        for (String n : ix.names(M3u.favourites(c))) o.put("fav:" + n, true);
        for (String n : ix.names(LivePage.set(c, LivePage.HID_CH))) o.put("hid:" + n, true);
        for (String g : LivePage.set(c, LivePage.HID_GR)) if (!g.isEmpty()) o.put("grp:" + g, true);
        for (String k : LivePage.set(c, LivePage.HID_CO)) if (!k.isEmpty()) o.put("co:" + k, true);
        JSONArray order = new JSONArray();
        // countries only: the TV's own places (Search, Other, a folder brought out) start with a zero character,
        // which the account refuses, and with it everything sent (the owner, 2026-12-22: "the account didn't keep it")
        for (String k : Prefs.of(c).getString(LivePage.ORDER, "").split("\u0001")) if (!k.isEmpty() && k.charAt(0) != 0) order.put(k);
        if (order.length() > 0) o.put("order", order);
        try {
            JSONObject names = new JSONObject(Prefs.of(c).getString(Shelves.COUNTRY_NAMES, "{}"));
            for (Iterator<String> it = names.keys(); it.hasNext(); ) {
                String k = it.next();
                if (!names.optString(k).isEmpty()) o.put("cname:" + k, names.optString(k));
            }
        } catch (JSONException ignored) {
            // none
        }
        return o;
    }

    /** The things that changed, put here. */
    private static void put(Context c, Sync3.Index ix, JSONObject was, JSONObject now) throws JSONException {
        Set<String> favWere = new LinkedHashSet<>(), favNow = new LinkedHashSet<>(), hidWere = new LinkedHashSet<>(), hidNow = new LinkedHashSet<>();
        Set<String> grp = LivePage.set(c, LivePage.HID_GR), co = LivePage.set(c, LivePage.HID_CO);
        boolean grpChanged = false, coChanged = false, orderChanged = false, namesChanged = false;
        JSONObject names;
        try {
            names = new JSONObject(Prefs.of(c).getString(Shelves.COUNTRY_NAMES, "{}"));
        } catch (JSONException e) {
            names = new JSONObject();
        }
        Set<String> keys = new LinkedHashSet<>();
        for (Iterator<String> it = was.keys(); it.hasNext(); ) keys.add(it.next());
        for (Iterator<String> it = now.keys(); it.hasNext(); ) keys.add(it.next());
        for (String k : keys) {
            Object a = was.opt(k), b = now.opt(k);
            boolean on = b != null && b != JSONObject.NULL;
            if (k.startsWith("fav:")) {
                if (a != null) favWere.add(k.substring(4));
                if (on) favNow.add(k.substring(4));
            } else if (k.startsWith("hid:")) {
                if (a != null) hidWere.add(k.substring(4));
                if (on) hidNow.add(k.substring(4));
            } else if (String.valueOf(a).equals(String.valueOf(b))) {
                continue;
            } else if (k.startsWith("grp:")) {
                grpChanged |= on ? grp.add(k.substring(4)) : grp.remove(k.substring(4));
            } else if (k.startsWith("co:")) {
                coChanged |= on ? co.add(k.substring(3)) : co.remove(k.substring(3));
            } else if (k.equals("order")) {
                orderChanged = true;
            } else if (k.startsWith("cname:")) {
                if (on) names.put(k.substring(6), String.valueOf(b));
                else names.remove(k.substring(6));
                namesChanged = true;
            }
        }
        SharedPreferences.Editor e = Prefs.of(c).edit();
        boolean any = grpChanged || coChanged || orderChanged || namesChanged;
        if (!favWere.equals(favNow)) {
            Set<String> was0 = M3u.favourites(c), now0 = ix.apply(was0, favWere, favNow);
            if (!now0.equals(was0)) {
                M3u.setFavourites(c, now0);
                any = true;
            }
        }
        if (!hidWere.equals(hidNow)) {
            Set<String> was0 = LivePage.set(c, LivePage.HID_CH), now0 = ix.apply(was0, hidWere, hidNow);
            if (!now0.equals(was0)) {
                e.putStringSet(LivePage.HID_CH, new HashSet<>(now0));
                any = true;
            }
        }
        if (!any) return;
        if (grpChanged) e.putStringSet(LivePage.HID_GR, new HashSet<>(grp));
        if (coChanged) e.putStringSet(LivePage.HID_CO, new HashSet<>(co));
        if (orderChanged) {
            JSONArray o = now.optJSONArray("order");
            StringBuilder b = new StringBuilder();
            // the PC names a country by its folders' tag (USA, POR…): this TV's own code for it (US, PT…)
            Set<String> put = new HashSet<>();
            for (int i = 0; o != null && i < o.length(); i++) {
                String k = o.optString(i);
                Countries.Country cc = k.isEmpty() ? null : Countries.byCode(k.toUpperCase(java.util.Locale.ROOT));
                if (cc != null) k = cc.code;
                if (k.isEmpty() || !put.add(k)) continue;
                b.append(b.length() > 0 ? "\u0001" : "").append(k);
            }
            e.putString(LivePage.ORDER, b.toString());
        }
        if (namesChanged) e.putString(Shelves.COUNTRY_NAMES, names.toString());
        e.apply();
        HomeFeeds.forget(HomeFeeds.LIVE);
    }

    // ---- both ---------------------------------------------------------------------------------

    private static void once(Context c) throws JSONException {
        Sync3.Index ix = Sync3.Index.of(c);
        JSONObject state;
        try {
            state = new JSONObject(Prefs.of(c).getString(STATE, "{}"));
        } catch (JSONException e) {
            state = new JSONObject();
        }
        boolean first = state.length() == 0 && !Prefs.of(c).getBoolean(STATE + "_done", false);
        long now = System.currentTimeMillis();
        // what changed here since the last round: stamped now (the first round: as old as can be, so the account's lead)
        JSONObject mine = here(c, ix), was = values(state);
        Set<String> keys = new LinkedHashSet<>();
        for (Iterator<String> it = mine.keys(); it.hasNext(); ) keys.add(it.next());
        for (Iterator<String> it = was.keys(); it.hasNext(); ) keys.add(it.next());
        for (String k : keys) {
            Object a = was.opt(k), b = mine.opt(k);
            if (a == null && b == null) continue;
            if (String.valueOf(a).equals(String.valueOf(b))) continue;
            // a channel this TV doesn't have (another list, or the list not read yet) isn't taken off by not being here
            if (b == null && (k.startsWith("fav:") || k.startsWith("hid:")) && ix.of(k.substring(4)).isEmpty()) continue;
            state.put(k, new JSONObject().put("v", b == null ? JSONObject.NULL : b).put("at", first ? 1 : now));
        }
        JSONObject theirs = LumenSync.liveGet(c);
        if (theirs == null) {
            said(c, "the account wasn't reached");
            // the account not reached: what changed here waits in the state for the next round
            Prefs.of(c).edit().putString(STATE, state.toString()).apply();
            return;
        }
        JSONObject items = theirs.optJSONObject("items");
        if (items == null) items = new JSONObject();
        // thing by thing, the newer wins (a tie: the account's)
        JSONObject merged = new JSONObject();
        Set<String> all = new LinkedHashSet<>();
        for (Iterator<String> it = state.keys(); it.hasNext(); ) all.add(it.next());
        for (Iterator<String> it = items.keys(); it.hasNext(); ) all.add(it.next());
        boolean send = false;
        for (String k : all) {
            JSONObject m = state.optJSONObject(k), t = items.optJSONObject(k);
            JSONObject win = m == null ? t : t == null ? m : m.optLong("at") > t.optLong("at") ? m : t;
            if (win == null) continue;
            merged.put(k, win);
            if (t == null || !String.valueOf(t).equals(String.valueOf(win))) send = true;
        }
        // the account's won where they differ from here: put here
        JSONObject shown = values(merged);
        applying = true;
        try {
            if (!String.valueOf(sorted(shown)).equals(String.valueOf(sorted(mine)))) put(c, ix, mine, shown);
        } finally {
            main.post(() -> applying = false);
        }
        JSONArray order = shown.optJSONArray("order");
        String lead = "";
        for (int i = 0; order != null && i < Math.min(3, order.length()); i++) lead += (i > 0 ? ", " : "") + order.optString(i);
        if (send && !LumenSync.livePut(c, new JSONObject().put("items", clean(merged)))) {
            Prefs.of(c).edit().putString(STATE, merged.toString()).apply();
            said(c, "the account didn't keep it");
            return;
        }
        said(c, (send ? "sent" : "up to date") + (lead.isEmpty() ? "" : " · countries " + lead));
        Prefs.of(c).edit().putString(STATE, merged.toString()).putBoolean(STATE + "_done", true).apply();
    }

    /** What the account can keep: no zero characters, which it refuses along with everything else sent. */
    private static JSONObject clean(JSONObject merged) throws JSONException {
        JSONObject out = new JSONObject();
        for (Iterator<String> it = merged.keys(); it.hasNext(); ) {
            String k = it.next();
            if (k.indexOf(0) >= 0) continue;
            JSONObject e = merged.optJSONObject(k);
            if (e != null && e.opt("v") instanceof JSONArray) {
                JSONArray a = (JSONArray) e.opt("v"), b = new JSONArray();
                for (int i = 0; i < a.length(); i++) if (a.optString(i).indexOf(0) < 0) b.put(a.opt(i));
                e = new JSONObject(e.toString()).put("v", b);
            }
            out.put(k, e != null ? e : merged.opt(k));
        }
        return out;
    }

    /** Each thing's value, those taken off left out. */
    private static JSONObject values(JSONObject state) throws JSONException {
        JSONObject o = new JSONObject();
        for (Iterator<String> it = state.keys(); it.hasNext(); ) {
            String k = it.next();
            JSONObject x = state.optJSONObject(k);
            if (x == null) continue;
            Object v = x.opt("v");
            if (v != null && v != JSONObject.NULL && !Boolean.FALSE.equals(v)) o.put(k, v);
        }
        return o;
    }

    private static String sorted(JSONObject o) {
        List<String> l = new ArrayList<>();
        for (Iterator<String> it = o.keys(); it.hasNext(); ) {
            String k = it.next();
            l.add(k + "=" + o.opt(k));
        }
        java.util.Collections.sort(l);
        return l.toString();
    }
}
