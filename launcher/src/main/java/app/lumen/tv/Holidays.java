package app.lumen.tv;

import android.content.Context;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Holidays beside the genres in Search (the owner, 2026-12-25: "Christmas, Halloween and all those"): no add-on
 * has them as a genre, so each is a few words looked for in your add-ons' search, films and series apart.
 */
final class Holidays {
    private static final String MARK = "holiday:";

    /** id, month (1-12), day of its date, the words looked for. */
    private static final Object[][] ALL = {
            {"christmas", 12, 25, new String[]{"christmas", "santa", "xmas"}},
            {"newyear", 1, 1, new String[]{"new year's eve", "new year"}},
            {"valentine", 2, 14, new String[]{"valentine"}},
            {"easter", 4, 5, new String[]{"easter"}},
            {"july4", 7, 4, new String[]{"independence day", "fourth of july", "4th of july"}},
            {"halloween", 10, 31, new String[]{"halloween", "trick or treat"}},
            {"muertos", 11, 2, new String[]{"day of the dead", "dia de los muertos"}},
            {"thanksgiving", 11, 25, new String[]{"thanksgiving"}},
            {"hanukkah", 12, 14, new String[]{"hanukkah", "chanukah"}},
    };

    private Holidays() { }

    static boolean is(String g) {
        return g != null && g.startsWith(MARK);
    }

    static int name(String g) {
        switch (g.substring(MARK.length())) {
            case "christmas": return R.string.holiday_christmas;
            case "newyear": return R.string.holiday_newyear;
            case "valentine": return R.string.holiday_valentine;
            case "easter": return R.string.holiday_easter;
            case "july4": return R.string.holiday_july4;
            case "halloween": return R.string.holiday_halloween;
            case "muertos": return R.string.holiday_muertos;
            case "thanksgiving": return R.string.holiday_thanksgiving;
            default: return R.string.holiday_hanukkah;
        }
    }

    /** Every holiday, the next one first (its own day still counts as next), then on around the year. */
    static List<String> upcoming(Calendar now) {
        int today = now.get(Calendar.DAY_OF_YEAR);
        List<Object[]> l = new ArrayList<>();
        for (Object[] h : ALL) l.add(h);
        java.util.Collections.sort(l, (x, y) -> Integer.compare(until(x, today), until(y, today)));
        List<String> out = new ArrayList<>();
        for (Object[] h : l) out.add(MARK + h[0]);
        return out;
    }

    private static int until(Object[] h, int today) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.MONTH, (Integer) h[1] - 1);
        c.set(Calendar.DAY_OF_MONTH, (Integer) h[2]);
        int d = c.get(Calendar.DAY_OF_YEAR) - today;
        return d < 0 ? d + 366 : d;
    }

    /** A holiday's films (or series): each word looked for in the first add-on that searches that kind, merged. */
    static List<Stremio.Preview> find(Context app, String type, String g) {
        String id = g.substring(MARK.length());
        String[] words = new String[0];
        for (Object[] h : ALL) if (h[0].equals(id)) words = (String[]) h[3];
        List<Stremio.Preview> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Stremio.Addon a : Stremio.installed(app)) {
            for (Stremio.Catalog k : a.catalogs) {
                if (!k.searchable() || !k.type.equals(type)) continue;
                for (String w : words) {
                    try {
                        for (Stremio.Preview p : Stremio.catalog(a, k, w, 0)) if (seen.add(p.id)) out.add(p);
                    } catch (Exception ignored) {
                    }
                }
                return out;
            }
        }
        return out;
    }
}
