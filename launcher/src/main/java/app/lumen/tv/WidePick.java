package app.lumen.tv;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The best wide picture of a title for a whole screen, the same as the phone's and the PC's (wide_pick.dart; the owner,
 * 2027-01-02: an old show's was very small, drawn large). From TMDB, with the person's own key; kept on the TV.
 */
final class WidePick {
    /** Wide enough to look sharp across a screen. */
    static final int ENOUGH = 1920;
    private static final Pattern PATH = Pattern.compile("^/[A-Za-z0-9._-]+$"), YEAR = Pattern.compile("\\d{4}");
    private static final Set<String> ASKED = Collections.synchronizedSet(new HashSet<>());

    final String path;
    final int width;
    private final double liked;

    private WidePick(String path, int width, double liked) {
        this.path = path;
        this.width = width;
        this.liked = liked;
    }

    /** With no words on them, 16:9 or near: the best liked of those wide enough, else the widest; null for none. */
    static WidePick best(JSONArray backdrops) {
        WidePick best = null;
        for (int i = 0; backdrops != null && i < backdrops.length(); i++) {
            JSONObject b = backdrops.optJSONObject(i);
            if (b == null || !b.isNull("iso_639_1")) continue;
            String path = b.optString("file_path", "");
            double w = b.optDouble("width", 0), h = b.optDouble("height", 0);
            if (!PATH.matcher(path).matches() || h <= 0 || w / h < 1.6 || w / h > 2.0) continue;
            // one or two votes say little
            WidePick x = new WidePick(path, (int) w, b.optInt("vote_count") < 2 ? 0 : b.optDouble("vote_average", 0));
            if (best == null) {
                best = x;
                continue;
            }
            boolean a = x.width >= ENOUGH, o = best.width >= ENOUGH;
            if (a != o ? a : a ? x.liked > best.liked || x.liked == best.liked && x.width > best.width : x.width > best.width) best = x;
        }
        return best;
    }

    /** Whether it's worth asking about: an older title's, or one that isn't TMDB's. A new one's is large already. */
    static boolean mayBeSmall(String background, String year) {
        Matcher m = YEAR.matcher(year == null ? "" : year);
        int y = m.find() ? Integer.parseInt(m.group()) : 0;
        return background == null || !background.contains("image.tmdb.org/") || y > 0 && y < 2012;
    }

    private static SharedPreferences kept(Context c) {
        return c.getSharedPreferences("wide", Context.MODE_PRIVATE);
    }

    private static boolean asks(Stremio.Preview p) {
        return p.id.matches("tt\\d+|tmdb:(movie|tv):\\d+") && mayBeSmall(p.raw.optString("background", ""), p.year);
    }

    /** The title's picture: the larger one when it's known, else its own. */
    static String of(Context c, Stremio.Preview p) {
        String own = p.raw.optString("background", "");
        if (!asks(p)) return own;
        String k = kept(c).getString(p.type + "|" + p.id, "");
        return k.isEmpty() ? own : k;
    }

    /** A saga's: "" when not known. */
    static String ofSaga(Context c, SagaRules.Saga s) {
        return kept(c).getString("saga|" + s.picture, "");
    }

    /** Asks about {@code p} once, on a thread of its own; {@code then} on the main one with the larger one. */
    static void ask(Context c, Stremio.Preview p, Then then) {
        if (!asks(p)) return;
        List<String[]> one = new ArrayList<>();
        one.add(new String[]{p.id, p.type});
        ask(c, p.type + "|" + p.id, one, then);
    }

    /** A saga's own title's, else another of its titles', the newest first. */
    static void ask(Context c, SagaRules.Saga s, Then then) {
        List<SagaRules.Title> l = new ArrayList<>(s.titles());
        Collections.sort(l, (a, b) -> (b.id.equals(s.picture) ? 9999 : b.year) - (a.id.equals(s.picture) ? 9999 : a.year));
        List<String[]> all = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (SagaRules.Title t : l) if (seen.add(t.id)) all.add(new String[]{t.id, t.type});
        ask(c, "saga|" + s.picture, all, then);
    }

    interface Then {
        void with(String url);
    }

    private static void ask(Context c, String key, List<String[]> titles, Then then) {
        if (!Tmdb.on(c) || Profiles.kids(c) || !kept(c).getString(key, "").isEmpty() || !ASKED.add(key)) return;
        final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        new SafeThread(() -> {
            WidePick best = null;
            for (int i = 0; i < titles.size() && i < 4; i++) {
                WidePick got = Tmdb.wide(c, titles.get(i)[0], titles.get(i)[1]);
                if (got != null && (best == null || got.width > best.width)) best = got;
                if (best != null && best.width >= ENOUGH) break;
            }
            if (best == null) return;
            final String url = "https://image.tmdb.org/t/p/original" + best.path;
            kept(c).edit().putString(key, url).apply();
            main.post(() -> then.with(url));
        }, "wider picture").start();
    }
}
