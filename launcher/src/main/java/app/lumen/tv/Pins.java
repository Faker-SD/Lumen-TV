package app.lumen.tv;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Channels the owner gave a sport or a competition (Live TV, hold OK on a channel): offered on
 * that sport's or competition's game pages, high up. Kept on the TV, by channel.
 */
final class Pins {
    private Pins() {
    }

    static final String SPORT = "sport:", LEAGUE = "league:";
    private static final String FILE = "lumen_pins";

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    static Set<String> of(Context c, String channelUrl) {
        return new HashSet<>(prefs(c).getStringSet(channelUrl, new HashSet<String>()));
    }

    static void add(Context c, String channelUrl, String tag) {
        Set<String> s = of(c, channelUrl);
        s.add(tag);
        prefs(c).edit().putStringSet(channelUrl, s).apply();
    }

    /** One tag off a channel (another device took it off). */
    static void remove(Context c, String channelUrl, String tag) {
        Set<String> s = of(c, channelUrl);
        if (!s.remove(tag)) return;
        if (s.isEmpty()) prefs(c).edit().remove(channelUrl).apply();
        else prefs(c).edit().putStringSet(channelUrl, s).apply();
    }

    static void clear(Context c, String channelUrl) {
        prefs(c).edit().remove(channelUrl).apply();
    }

    /** Hold OK on a channel anywhere (search too): a sport, then a competition or the whole sport; or taken off. */
    static void menu(final android.app.Activity a, final M3u.Channel c) {
        final java.util.List<String> sports = new java.util.ArrayList<>();
        for (Sports.League l : Sports.LEAGUES) if (!sports.contains(l.sport)) sports.add(l.sport);
        final java.util.List<String> labels = new java.util.ArrayList<>();
        for (String sp : sports) labels.add(SportsPage.nameOf(a, sp));
        final boolean has = !of(a, c.url).isEmpty();
        if (has) labels.add(a.getString(R.string.pin_remove_all));
        new android.app.AlertDialog.Builder(a, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(a.getString(R.string.pin_add) + "  ·  " + Countries.shown(a, c.name))
                .setItems(labels.toArray(new String[0]), (d, w) -> {
                    if (w >= sports.size()) {
                        clear(a, c.url);
                        android.widget.Toast.makeText(a, R.string.pin_removed, android.widget.Toast.LENGTH_SHORT).show();
                        return;
                    }
                    final String sp = sports.get(w);
                    final java.util.List<String> l2 = new java.util.ArrayList<>();
                    final java.util.List<String> tags = new java.util.ArrayList<>();
                    l2.add(a.getString(R.string.pin_whole_sport, SportsPage.nameOf(a, sp)));
                    tags.add(SPORT + sp);
                    for (Sports.League lg : Sports.LEAGUES) {
                        if (!lg.sport.equals(sp)) continue;
                        l2.add(lg.name);
                        tags.add(LEAGUE + lg.name);
                    }
                    new android.app.AlertDialog.Builder(a, android.R.style.Theme_Material_Dialog_Alert)
                            .setTitle(SportsPage.nameOf(a, sp))
                            .setItems(l2.toArray(new String[0]), (d2, w2) -> {
                                add(a, c.url, tags.get(w2));
                                // first in that competition's games, above the ones moved; it can be moved from there
                                if (tags.get(w2).startsWith(LEAGUE)) {
                                    String lg = tags.get(w2).substring(LEAGUE.length());
                                    java.util.List<String> o = Sports.order(a, lg);
                                    o.remove(c.url);
                                    o.add(0, c.url);
                                    Sports.setOrder(a, lg, o);
                                }
                                android.widget.Toast.makeText(a, a.getString(R.string.pin_added, Countries.shown(a, c.name), l2.get(w2)), android.widget.Toast.LENGTH_LONG).show();
                            })
                            .show();
                })
                .show();
    }

    /** Every pinned channel and its tags. */
    @SuppressWarnings("unchecked")
    static Map<String, Set<String>> all(Context c) {
        return (Map<String, Set<String>>) (Map<String, ?>) prefs(c).getAll();
    }
}
