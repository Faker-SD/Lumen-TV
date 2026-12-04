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
 * it: their full names, their nicknames or their short names.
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
            "united", "city", "town", "county", "club", "real", "athletic", "sporting", "rovers", "wanderers", "albion", "state", "america", "football"));

    /** Off the main thread: it asks the add-ons (their live catalogs, kept 2 minutes). */
    static List<Found> forGame(Context c, Sports.Game g) {
        List<Found> out = new ArrayList<>();
        List<String> home = names(g.home, g.homeShort), away = names(g.away, g.awayShort);
        if (home.isEmpty() || away.isEmpty()) return out;
        Set<String> seen = new HashSet<>();
        for (Stremio.Addon a : Stremio.installed(c)) {
            for (Stremio.Catalog k : a.catalogs) {
                if (!Stremio.live(k.type) || !k.browsable()) continue;
                List<Stremio.Preview> got;
                try {
                    got = Stremio.catalog(a, k, null, 0);
                } catch (java.io.IOException | RuntimeException e) {
                    continue;
                }
                for (Stremio.Preview p : got) {
                    String t = " " + Sports.norm(p.name + " " + p.raw.optString("description", "")) + " ";
                    if (named(t, home) && named(t, away) && seen.add(a.url + "|" + p.id)) out.add(new Found(a.name, p));
                }
            }
        }
        return out;
    }

    private static boolean named(String text, List<String> side) {
        for (String n : side) if (text.contains(" " + n + " ")) return true;
        return false;
    }

    private static List<String> names(String full, String shortName) {
        String f = Sports.norm(full);
        if (f.isEmpty()) return new ArrayList<>();
        Set<String> out = new LinkedHashSet<>();
        out.add(f);
        String[] w = f.split(" ");
        // the nickname ("warriors"), not a word many teams share ("united", "city")
        if (w.length > 1 && w[w.length - 1].length() >= 4 && !SHARED.contains(w[w.length - 1])) out.add(w[w.length - 1]);
        String s = Sports.norm(shortName);
        if (s.length() >= 4) out.add(s);
        return new ArrayList<>(out);
    }
}
