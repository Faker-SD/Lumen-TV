package app.lumen.tv;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Profiles, as on Apple TV: each person keeps their own app order, hidden apps, folders, tile
 * style, widgets, wallpaper and switches. The first profile uses Aura's original settings, so
 * nothing changes for anyone who never adds one. TV-wide things (Block ads, weather location,
 * updates) are shared by everyone.
 *
 * A profile can be for kids: Settings, the TV's own settings and an app's Hide and Uninstall then
 * ask for the parents' PIN, and hidden apps can't be found by typing either.
 */
final class Profiles {
    static final class Profile {
        final String id;
        String name;
        final int color;
        boolean kids;
        /** A built-in picture's name (as on the PC and the phone: "lorelei_3"), or "" for the initial. */
        String avatar = "";

        Profile(String id, String name, int color) {
            this.id = id;
            this.name = name;
            this.color = color;
        }
    }

    static final String MAIN = "main";
    static final int MAX = 5;
    /** Each new profile takes the next of these colours for its badge. */
    private static final int[] COLORS = {0xFF6E8BFF, 0xFFFF8A65, 0xFF4CD9A0, 0xFFE57BD8, 0xFFFFC857};
    private static volatile String current;
    private static volatile List<Profile> cachedAll;

    private Profiles() { }

    private static SharedPreferences store(Context c) {
        return c.getSharedPreferences("aura_profiles", Context.MODE_PRIVATE);
    }

    /** Read afresh next time (a backup was just restored). */
    static void forget() {
        current = null;
        cachedAll = null;
    }

    static String current(Context c) {
        String id = current;
        if (id == null) id = current = store(c).getString("current", MAIN);
        return id;
    }

    /** The settings file of the profile in use: the main one keeps Aura's original file. */
    static String file(Context c) {
        return file(current(c));
    }

    /** The settings file of profile {@code id}. */
    static String file(String id) {
        return MAIN.equals(id) ? "aura" : "aura_" + id;
    }

    static List<Profile> all(Context c) {
        List<Profile> known = cachedAll;
        if (known != null) {
            List<Profile> copy = new ArrayList<>(known.size());
            for (Profile p : known) {
                copy.add(copy(p));
            }
            return copy;
        }
        List<Profile> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(store(c).getString("list", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Profile p = new Profile(o.getString("id"), o.getString("name"), o.optInt("color", COLORS[0]));
                p.kids = o.optBoolean("kids", false);
                p.avatar = o.optString("avatar", "");
                out.add(p);
            }
        } catch (JSONException ignored) {
        }
        if (out.isEmpty()) out.add(new Profile(MAIN, c.getString(R.string.me), COLORS[0]));
        List<Profile> cache = new ArrayList<>(out.size());
        for (Profile p : out) cache.add(copy(p));
        cachedAll = java.util.Collections.unmodifiableList(cache);
        return out;
    }

    private static Profile copy(Profile p) {
        Profile cp = new Profile(p.id, p.name, p.color);
        cp.kids = p.kids;
        cp.avatar = p.avatar;
        return cp;
    }

    /** The profiles as the Lumen account keeps them, in order: each one's name and picture. */
    static JSONArray forSync(Context c) {
        JSONArray a = new JSONArray();
        try {
            for (Profile p : all(c)) a.put(new JSONObject().put("name", p.name).put("avatar", p.avatar));
        } catch (JSONException ignored) {
        }
        return a;
    }

    /**
     * The account's profiles here, place by place: names and pictures as there, and the ones missing
     * added (owner, 2026-12-03: the same profiles everywhere). None is removed, and a kids' profile
     * stays one: that is set on each TV.
     */
    static boolean take(Context c, JSONArray theirs) {
        List<Profile> list = all(c);
        boolean changed = false;
        for (int i = 0; i < theirs.length() && i < MAX; i++) {
            JSONObject o = theirs.optJSONObject(i);
            if (o == null) continue;
            String name = o.optString("name", "").trim(), avatar = o.optString("avatar", "");
            if (name.isEmpty()) continue;
            if (i < list.size()) {
                Profile old = list.get(i);
                if (old.name.equals(name) && old.avatar.equals(avatar)) continue;
                Profile p = new Profile(old.id, name, old.color);
                p.kids = old.kids;
                p.avatar = avatar;
                list.set(i, p);
            } else {
                Profile p = new Profile(Long.toString(System.currentTimeMillis() + i, 36), name, COLORS[list.size() % COLORS.length]);
                p.avatar = avatar;
                list.add(p);
            }
            changed = true;
        }
        if (changed) save(c, list);
        return changed;
    }

    /** The picture of a built-in avatar, or 0. */
    static int avatarRes(Context c, String avatar) {
        if (avatar == null || avatar.isEmpty() || !avatar.matches("[a-z]+_[0-9]+")) return 0;
        return c.getResources().getIdentifier("av_" + avatar, "drawable", c.getPackageName());
    }

    static String name(Context c) {
        return active(c).name;
    }

    static Profile active(Context c) {
        List<Profile> list = cachedAll != null ? cachedAll : all(c);
        String cur = current(c);
        for (Profile p : list) if (p.id.equals(cur)) return p;
        return new Profile(MAIN, c.getString(R.string.me), COLORS[0]);
    }

    private static void save(Context c, List<Profile> list) {
        JSONArray a = new JSONArray();
        List<Profile> cache = new ArrayList<>(list.size());
        try {
            for (Profile p : list) {
                a.put(new JSONObject().put("id", p.id).put("name", p.name).put("color", p.color).put("kids", p.kids).put("avatar", p.avatar));
                cache.add(copy(p));
            }
        } catch (JSONException ignored) {
        }
        cachedAll = java.util.Collections.unmodifiableList(cache);
        store(c).edit().putString("list", a.toString()).apply();
    }

    /** A new profile named {@code name}; returns it, or null when there are already {@link #MAX}. */
    static Profile add(Context c, String name) {
        List<Profile> list = all(c);
        if (list.size() >= MAX) return null;
        Profile p = new Profile(Long.toString(System.currentTimeMillis(), 36), name, COLORS[list.size() % COLORS.length]);
        list.add(p);
        save(c, list);
        sharePlay(c, file(c), file(p.id));
        return p;
    }

    /** What a new profile doesn't take from the one that made it: where each was in its films, its own list. */
    private static final String[] OWN = {"play_progress", "cw_", "ph_library", "ph_resume", "rc:", "rcat:", "ls_prof_", "lumen_"};

    /**
     * A new profile starts with the same add-ons, Live TV lists, Movies rows and keys as the one that made it; only
     * Continue watching (and its own list) start empty (the owner, 2026-12-14: a new one began from nothing).
     */
    private static void sharePlay(Context c, String fromFile, String toFile) {
        SharedPreferences from = c.getSharedPreferences(fromFile, Context.MODE_PRIVATE);
        SharedPreferences.Editor to = c.getSharedPreferences(toFile, Context.MODE_PRIVATE).edit();
        for (java.util.Map.Entry<String, ?> e : from.getAll().entrySet()) {
            String k = e.getKey();
            boolean play = false;
            for (String w : LumenSync.PLAY_KEYS) if (k.startsWith(w)) play = true;
            for (String w : OWN) if (k.startsWith(w)) play = false;
            if (!play) continue;
            Object v = e.getValue();
            if (v instanceof String) to.putString(k, (String) v);
            else if (v instanceof Boolean) to.putBoolean(k, (Boolean) v);
            else if (v instanceof Integer) to.putInt(k, (Integer) v);
            else if (v instanceof Long) to.putLong(k, (Long) v);
            else if (v instanceof Float) to.putFloat(k, (Float) v);
            else if (v instanceof java.util.Set) {
                @SuppressWarnings("unchecked") java.util.Set<String> set = (java.util.Set<String>) v;
                to.putStringSet(k, new java.util.HashSet<>(set));
            }
        }
        to.commit();
    }

    /** A profile's new name (the main one too). */
    static void rename(Context c, String id, String name) {
        List<Profile> list = all(c);
        for (Profile p : list) if (p.id.equals(id)) p.name = name;
        save(c, list);
    }

    static void use(Context c, String id) {
        current = id;
        store(c).edit().putString("current", id).apply();
    }

    /** The profile in use is a kids' one: grown-up things ask for the PIN. */
    static boolean kids(Context c) {
        List<Profile> list = cachedAll != null ? cachedAll : all(c);
        String cur = current(c);
        for (Profile p : list) if (p.id.equals(cur)) return p.kids;
        return false;
    }

    static void setKids(Context c, String id, boolean on) {
        List<Profile> list = all(c);
        for (Profile p : list) if (p.id.equals(id)) p.kids = on;
        save(c, list);
    }

    // ---- the parents' PIN, kept only as a hash ---------------------------------------------------

    /** Where the PIN's hash is kept, in the shared settings (a backup carries it: {@link Backup}). */
    static final String PIN = "parent_pin";

    static boolean hasPin(Context c) {
        return !c.getSharedPreferences("aura", Context.MODE_PRIVATE).getString(PIN, "").isEmpty();
    }

    static void setPin(Context c, String pin) {
        c.getSharedPreferences("aura", Context.MODE_PRIVATE).edit().putString(PIN, hash(pin)).apply();
    }

    static boolean pinOk(Context c, String pin) {
        return hash(pin).equals(c.getSharedPreferences("aura", Context.MODE_PRIVATE).getString(PIN, "-"));
    }

    private static String hash(String pin) {
        StringBuilder s = new StringBuilder();
        for (byte b : Spake2.sha(("aura-pin:" + pin).getBytes(java.nio.charset.StandardCharsets.UTF_8), "SHA-256")) s.append(String.format("%02x", b));
        return s.toString();
    }

    /**
     * Back to one profile as on a new TV (the owner, 2026-12-14: Start Lumen clean left his name and picture): the
     * others gone with their settings, the main one with the default name and picture, no PIN.
     */
    static void reset(Context c) {
        for (Profile p : all(c)) if (!MAIN.equals(p.id)) remove(c, p.id);
        c.getSharedPreferences("aura_profiles", Context.MODE_PRIVATE).edit().clear().commit();
        c.getSharedPreferences("aura", Context.MODE_PRIVATE).edit().remove(PIN).commit();
        forget();
    }

    /** Removes a profile and its settings; the main one stays. */
    static void remove(Context c, String id) {
        if (MAIN.equals(id)) return;
        List<Profile> list = all(c);
        for (int i = list.size() - 1; i >= 0; i--) if (list.get(i).id.equals(id)) list.remove(i);
        save(c, list);
        c.getSharedPreferences("aura_" + id, Context.MODE_PRIVATE).edit().clear().apply();
        // its Most used counts go with it (see Categories.usage)
        c.getSharedPreferences("aura_" + id + "_launches", Context.MODE_PRIVATE).edit().clear().apply();
        if (id.equals(current(c))) use(c, MAIN);
    }
}
