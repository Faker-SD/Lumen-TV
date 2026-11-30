package app.lumen.tv;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Your setup in one small file, saved to your phone and brought back after a reinstall or onto
 * another TV: profiles, app order, folders, hidden apps, tiles, widgets, remote buttons, the
 * screensaver's scene, Tonight's pick, the weather's city and the parents' PIN (as its hash, so a
 * kids' profile arrives locked). Android's own backup isn't used (it
 * would carry this TV's debugging key too), and photos stay on the phone they came from.
 *
 * Kept as {"aura": 1, "files": {name: {key: [type, value]}}}, each setting with its type.
 */
final class Backup {
    private static final int VERSION = 1;
    /** This TV's own state, never carried to another: its debugging link, crash history, caches and sign-ins. */
    private static final Set<String> LOCAL = new HashSet<>(Arrays.asList(
            "adb_ok", "adb_open", "keys_lag", "keys_healing", "keys_list", "logs_revoked", "crashes", "safe_at", "setup_note", "welcome_resume",
            "update_ver", "update_seen", "update_told", "listings_asked", "tmdb_session", "tmdb_account", "tmdb_user",
            "pick_made_for", "pick_count", "pick_at", "geo_at", "wx_at", "wx", "saver_prev", "sleepAt", "sleepVol", "sleepSet",
            "sleepEnd", "known_pkgs", "new_pkgs", "welcomed", "keys_wanted", "adb_paired", "adb_tls_port", "set_light",
            "watched", "wx_json", "wx_temp", "wx_code", "wx_day", "wx_f", "tidied_76",
            "home_choice_ignored", "retired_home", "debloated", "orig_home"));

    private Backup() { }

    /** Every settings file Aura keeps: the shared one (also the first profile's), the profile list, each other profile. */
    private static List<String> files(Context c) {
        List<String> out = new java.util.ArrayList<>(Arrays.asList("aura", "aura_profiles"));
        for (Profiles.Profile p : Profiles.all(c)) if (!Profiles.MAIN.equals(p.id)) out.add("aura_" + p.id);
        return out;
    }

    /** For Lumen Mobile: the Live TV lists (with their logins), the add-ons, and where each title was left. */
    static String forPhone(Context c) {
        try {
            JSONArray lists = new JSONArray();
            for (M3u.Playlist p : M3u.lists(c)) {
                lists.put(new JSONObject().put("name", p.name).put("kind", p.kind).put("url", p.url).put("user", p.user).put("pass", p.pass).put("epg", p.epg));
            }
            JSONArray addons = new JSONArray();
            for (Stremio.Addon a : Stremio.installed(c)) addons.put(a.url);
            JSONArray going = new JSONArray();
            for (Progress.Entry e : Progress.all(c)) going.put(e.json());
            Trouble.note("PHONE", "passed to Lumen Mobile: " + lists.length() + " lists, " + addons.length() + " add-ons");
            // Sports: the order the owner moved channels to, and those taken off, by name and card only
            // (never a channel's address: it can hold the login)
            JSONObject orders = new JSONObject();
            for (Map.Entry<String, ?> e : Prefs.of(c).getAll().entrySet()) {
                if (!e.getKey().startsWith(Sports.ORDER) || !(e.getValue() instanceof String)) continue;
                JSONArray keys = new JSONArray();
                for (String k : ((String) e.getValue()).split("\n")) if (k.startsWith("n:") || k.startsWith("k:")) keys.put(k);
                if (keys.length() > 0) orders.put(e.getKey().substring(Sports.ORDER.length()), keys);
            }
            JSONArray off = new JSONArray();
            for (String x : Sports.blocked(c)) {
                String v = x.substring(x.indexOf('\t') + 1);
                if (v.startsWith("n:") || v.startsWith("k:")) off.put(x);
            }
            // the channels given a sport or a competition (Pins), by name and card, not by address
            JSONArray pins = new JSONArray();
            Map<String, Set<String>> pinned = Pins.all(c);
            if (!pinned.isEmpty()) {
                for (M3u.Playlist p : M3u.lists(c)) {
                    for (M3u.Channel ch : M3u.channels(c, p)) {
                        Set<String> tags = pinned.get(ch.url);
                        if (tags == null || tags.isEmpty()) continue;
                        String card = Sports.byCard(ch);
                        pins.put(new JSONObject().put("n", Sports.byName(ch)).put("k", card == null ? "" : card).put("tags", new JSONArray(tags)));
                    }
                }
            }
            JSONObject sports = new JSONObject().put("orders", orders).put("blocked", off).put("pins", pins);
            return new JSONObject().put("lumen", 1).put("lists", lists).put("addons", addons).put("progress", going).put("sports", sports).toString();
        } catch (JSONException e) {
            return "{}";
        }
    }

    static String export(Context c) {
        JSONObject files = new JSONObject();
        try {
            for (String name : files(c)) {
                JSONObject o = new JSONObject();
                for (Map.Entry<String, ?> e : c.getSharedPreferences(name, Context.MODE_PRIVATE).getAll().entrySet()) {
                    if (LOCAL.contains(e.getKey())) continue;
                    Object v = e.getValue();
                    String t = v instanceof Boolean ? "b" : v instanceof Integer ? "i" : v instanceof Long ? "l"
                            : v instanceof Float ? "f" : v instanceof Set ? "S" : "s";
                    o.put(e.getKey(), new JSONArray().put(t).put(v instanceof Set ? new JSONArray((Set<?>) v) : v));
                }
                files.put(name, o);
            }
            return new JSONObject().put("aura", VERSION).put("made", System.currentTimeMillis()).put("files", files).toString(1);
        } catch (JSONException e) {
            return "{}";
        }
    }

    /**
     * Brings a saved setup back; the number of settings restored. Profiles are replaced whole; the
     * shared file keeps this TV's own state and takes everything else from the copy.
     */
    static int restore(Context c, String json) throws JSONException {
        JSONObject root = new JSONObject(json);
        if (root.optInt("aura", 0) < 1) throw new JSONException("not an Lumen backup");
        JSONObject files = root.getJSONObject("files");
        // every entry read first: a file broken halfway must not leave a profile already emptied
        for (Iterator<String> it = files.keys(); it.hasNext(); ) {
            JSONObject o = files.getJSONObject(it.next());
            for (Iterator<String> ks = o.keys(); ks.hasNext(); ) {
                JSONArray tv = o.getJSONArray(ks.next());
                if (tv.length() != 2) throw new JSONException("not a setting");
                // the very reads the second pass makes, so a wrong-typed value fails here, before any change
                switch (tv.getString(0)) {
                    case "b": tv.getBoolean(1); break;
                    case "i": tv.getInt(1); break;
                    case "l": tv.getLong(1); break;
                    case "f": tv.getDouble(1); break;
                    case "S":
                        JSONArray a = tv.getJSONArray(1);
                        for (int i = 0; i < a.length(); i++) a.getString(i);
                        break;
                    default: tv.getString(1);
                }
            }
        }
        int n = 0;
        for (Iterator<String> it = files.keys(); it.hasNext(); ) {
            String name = it.next();
            if (!name.matches("aura(_[a-z0-9]+)?") || name.equals("aura_usage")) continue;
            JSONObject o = files.getJSONObject(name);
            SharedPreferences sp = c.getSharedPreferences(name, Context.MODE_PRIVATE);
            SharedPreferences.Editor ed = sp.edit();
            if (!name.equals("aura")) {
                ed.clear();
            } else {
                for (String existing : sp.getAll().keySet()) {
                    // the parents' PIN goes with the kids' profiles it guards, never taken away by a backup made without one
                    if (!LOCAL.contains(existing) && !Profiles.PIN.equals(existing)) ed.remove(existing);
                }
            }
            for (Iterator<String> ks = o.keys(); ks.hasNext(); ) {
                String k = ks.next();
                if (LOCAL.contains(k)) continue;
                JSONArray tv = o.getJSONArray(k);
                switch (tv.getString(0)) {
                    case "b":
                        ed.putBoolean(k, tv.getBoolean(1));
                        break;
                    case "i":
                        ed.putInt(k, tv.getInt(1));
                        break;
                    case "l":
                        ed.putLong(k, tv.getLong(1));
                        break;
                    case "f":
                        ed.putFloat(k, (float) tv.getDouble(1));
                        break;
                    case "S":
                        Set<String> set = new HashSet<>();
                        JSONArray a = tv.getJSONArray(1);
                        for (int i = 0; i < a.length(); i++) set.add(a.getString(i));
                        ed.putStringSet(k, set);
                        break;
                    default:
                        ed.putString(k, tv.getString(1));
                }
                n++;
            }
            ed.commit();
        }
        // the profile in use and the remote buttons are read once and kept: read afresh
        Profiles.forget();
        HomeKeys.forgetKeys();
        return n;
    }
}
