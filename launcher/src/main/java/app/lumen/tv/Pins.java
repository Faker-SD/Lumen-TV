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

    static void clear(Context c, String channelUrl) {
        prefs(c).edit().remove(channelUrl).apply();
    }

    /** Every pinned channel and its tags. */
    @SuppressWarnings("unchecked")
    static Map<String, Set<String>> all(Context c) {
        return (Map<String, Set<String>>) (Map<String, ?>) prefs(c).getAll();
    }
}
