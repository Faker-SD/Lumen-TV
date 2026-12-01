package app.lumen.tv;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Three ways, as Lumen Mobile syncs: what the account held at this TV's last sync (the base), what the TV
 * has, what the account has. Added on any device stays; taken off on any device goes (owner, 2026-11-29).
 * With no base yet, the TV's is taken as it is: the TV started the account.
 */
final class Sync3 {
    private Sync3() {
    }

    private static SharedPreferences p(Context c) {
        return Prefs.device(c);
    }

    /** "Bring everything from…": this sync takes the account's as it is (another device's, just put there). */
    static volatile boolean takeAll;

    static Set<String> set(Set<String> base, Set<String> mine, Set<String> theirs) {
        if (takeAll) return new LinkedHashSet<>(theirs);
        // the first sync on this device: nothing taken away anywhere, both put together (owner, 2026-12-01: a new
        // TV's empty first sync emptied the phone)
        if (base == null) {
            Set<String> out = new LinkedHashSet<>(mine);
            out.addAll(theirs);
            return out;
        }
        Set<String> out = new LinkedHashSet<>();
        for (String x : mine) if (theirs.contains(x) || !base.contains(x)) out.add(x);
        for (String x : theirs) if (!mine.contains(x) && !base.contains(x)) out.add(x);
        return out;
    }

    static Set<String> strings(Object o) {
        Set<String> out = new LinkedHashSet<>();
        if (o instanceof JSONArray) for (int i = 0; i < ((JSONArray) o).length(); i++) out.add(((JSONArray) o).optString(i));
        return out;
    }

    static JSONArray array(Collection<String> s) {
        return new JSONArray(new ArrayList<>(s));
    }

    /** The base of a part, or null before the first sync that keeps one. */
    static String base(Context c, String part) {
        return p(c).getString("lumen_b:" + part, null);
    }

    static Set<String> baseSet(Context c, String part) {
        String s = base(c, part);
        if (s == null) return null;
        try {
            return strings(new JSONArray(s));
        } catch (org.json.JSONException e) {
            return null;
        }
    }

    /**
     * Once after this update: every base forgotten, so the next sync puts this device's and the account's together
     * and takes nothing away. What the empty first sync took off the account comes back from any device that
     * still has it.
     */
    static void forgetBasesOnce(Context c) {
        SharedPreferences sp = p(c);
        if (sp.getBoolean("lumen_bases_v2", false)) return;
        SharedPreferences.Editor e = sp.edit();
        for (String k : sp.getAll().keySet()) if (k.startsWith("lumen_b:")) e.remove(k);
        e.putBoolean("lumen_bases_v2", true).commit();
    }

    static void keep(Context c, Map<String, String> bases) {
        SharedPreferences.Editor e = p(c).edit();
        for (Map.Entry<String, String> b : bases.entrySet()) e.putString("lumen_b:" + b.getKey(), b.getValue());
        e.apply();
    }

    /** Every channel of every list by its keys (Sports.byName, Sports.byCard): the phone knows channels by these. */
    static final class Index {
        final Map<String, List<String>> urls = new HashMap<>();
        final Map<String, String> nameOf = new HashMap<>(), cardOf = new HashMap<>();

        private static Index last;
        private static String lastKey = "";

        /** Made again only when a list changed (read again, added, taken off). */
        static synchronized Index of(Context c) {
            StringBuilder k = new StringBuilder();
            for (M3u.Playlist pl : M3u.lists(c)) {
                java.io.File f = M3u.file(c, pl.id);
                k.append(pl.id).append(':').append(f.lastModified()).append(':').append(f.length()).append(';');
            }
            if (last == null || !lastKey.equals(k.toString())) {
                last = new Index(c);
                lastKey = k.toString();
            }
            return last;
        }

        private Index(Context c) {
            for (M3u.Playlist pl : M3u.lists(c)) {
                for (M3u.Channel ch : M3u.channels(c, pl)) {
                    String n = Sports.byName(ch);
                    nameOf.put(ch.url, n);
                    add(n, ch.url);
                    String k = Sports.byCard(ch);
                    if (k != null) {
                        add(k, ch.url);
                        cardOf.put(ch.url, k);
                    }
                }
            }
        }

        private void add(String key, String url) {
            List<String> l = urls.get(key);
            if (l == null) urls.put(key, l = new ArrayList<>());
            l.add(url);
        }

        List<String> of(String key) {
            List<String> l = urls.get(key);
            return l == null ? new ArrayList<String>() : l;
        }

        /** A set of channel addresses as the phone keeps it: by exact name. */
        Set<String> names(Set<String> addresses) {
            Set<String> out = new LinkedHashSet<>();
            for (String u : addresses) {
                String n = nameOf.get(u);
                if (n != null) out.add(n);
            }
            return out;
        }

        /** The addresses, changed as the names went: those whose name went, out; every copy of those that came, in. */
        Set<String> apply(Set<String> addresses, Set<String> namesWere, Set<String> namesNow) {
            Set<String> out = new LinkedHashSet<>();
            for (String u : addresses) {
                String n = nameOf.get(u);
                if (n == null || namesNow.contains(n) || !namesWere.contains(n)) out.add(u);
            }
            for (String n : namesNow) if (!namesWere.contains(n)) out.addAll(of(n));
            return out;
        }
    }

    static boolean same(Object a, Object b) {
        return String.valueOf(a).equals(String.valueOf(b));
    }

    /** A JSON value as text for comparing, null for none. */
    static String text(JSONObject o, String k) {
        Object v = o == null ? null : o.opt(k);
        return v == null ? null : v.toString();
    }
}
