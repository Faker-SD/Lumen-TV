package app.lumen.tv;

import android.content.Context;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What Search's menus narrow to: a kind, a service, a genre, a holiday and a year, all at once, as the PC's (the
 * owner, 2026-12-26). With a TMDB key each is asked of TMDB; without one, the add-ons' own lists answer kind,
 * genre or holiday, and the year is kept from what they give.
 */
final class FilmFilter {
    /** Name, TMDB's numbers for it (its plans too), whether it has films. */
    static final Object[][] SERVICES = {
            {"Netflix", "8|1796", true}, {"Disney+", "337", true}, {"HBO Max", "1899|384", true}, {"Prime Video", "9|119", true},
            {"Apple TV+", "350", true}, {"Hulu", "15", true}, {"Paramount+", "531|2303|2616", true}, {"Peacock", "386|387", true},
            {"Crunchyroll", "283", false},
    };
    static final String ANIME = "Anime";

    /** "movie", "series" or null for both. */
    String type;
    /** A name of {@link #SERVICES}, or null. */
    String service;
    /** A {@link Picks.Genre}'s id, {@link #ANIME}, or (no TMDB key) an add-on's own genre name; null for any. */
    String genre;
    /** One of {@link Holidays}, or null. */
    String holiday;
    /** "2019", "1990s", or null. */
    String year;

    boolean any() {
        return type == null && service == null && genre == null && holiday == null && year == null;
    }

    void clear() {
        type = service = genre = holiday = year = null;
    }

    /** Each year back to 2000, then whole decades. */
    static List<String> years(int now) {
        List<String> out = new ArrayList<>();
        for (int y = now; y >= 2000; y--) out.add(String.valueOf(y));
        for (int d = 1990; d >= 1920; d -= 10) out.add(d + "s");
        return out;
    }

    /** The first and last year a choice stands for. */
    static int[] span(String year) {
        int from = Integer.parseInt(year.substring(0, 4));
        return new int[]{from, year.endsWith("s") ? from + 9 : from};
    }

    /** Whether a title's own year line ("2019", "2019–2023") starts within the year chosen. */
    static boolean fits(String line, String year) {
        if (year == null) return true;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\d{4}").matcher(line == null ? "" : line);
        if (!m.find()) return false;
        int y = Integer.parseInt(m.group());
        int[] s = span(year);
        return y >= s[0] && y <= s[1];
    }

    /** TMDB's settings for one kind, {@code keys} the holiday's keywords; null when that kind has none of what was chosen. */
    Map<String, String> params(boolean tv, String keys) {
        if (type != null && !type.equals(tv ? "series" : "movie")) return null;
        Map<String, String> q = new LinkedHashMap<>();
        q.put("sort_by", "popularity.desc");
        if (service != null) {
            for (Object[] s : SERVICES) {
                if (!s[0].equals(service)) continue;
                if (!tv && !(Boolean) s[2]) return null;
                q.put("with_watch_providers", (String) s[1]);
                q.put("watch_region", "{region}");
            }
        }
        if (ANIME.equals(genre)) {
            q.put("with_genres", "16");
            q.put("with_original_language", "ja");
        } else if (genre != null) {
            int n = 0;
            for (Picks.Genre g : Picks.GENRES) if (g.id.equals(genre)) n = tv ? g.show : g.film;
            if (n == 0) return null;
            q.put("with_genres", String.valueOf(n));
        }
        if (holiday != null) q.put("with_keywords", keys);
        if (year != null) {
            int[] s = span(year);
            String by = tv ? "first_air_date" : "primary_release_date";
            q.put(by + ".gte", s[0] + "-01-01");
            q.put(by + ".lte", s[1] + "-12-31");
        }
        return q;
    }

    FilmFilter copy() {
        FilmFilter f = new FilmFilter();
        f.type = type;
        f.service = service;
        f.genre = genre;
        f.holiday = holiday;
        f.year = year;
        return f;
    }

    /** Page {@code page} from TMDB, films and series in turn. Off the main thread. */
    List<Stremio.Preview> tmdb(Context c, int page) throws IOException {
        String keys = holiday == null ? null : Holidays.keywords(c, holiday);
        // the holiday isn't a keyword TMDB knows: nothing, not every film there is
        if (holiday != null && keys.isEmpty()) return new ArrayList<>();
        List<List<Stremio.Preview>> each = new ArrayList<>();
        IOException bad = null;
        for (int i = 0; i < 2; i++) {
            Map<String, String> q = params(i == 1, keys);
            if (q == null) continue;
            String[] kv = new String[q.size() * 2];
            int k = 0;
            for (Map.Entry<String, String> e : q.entrySet()) {
                kv[k++] = e.getKey();
                kv[k++] = e.getValue();
            }
            try {
                each.add(Tmdb.list(c, new Tmdb.List_(0, i == 1 ? "series" : "movie", i == 1 ? "/discover/tv" : "/discover/movie", kv), page));
            } catch (IOException e) {
                bad = e;
            }
        }
        if (each.isEmpty() && bad != null) throw bad;
        return turns(each);
    }

    /** The lists taken in turn, each title once. */
    static List<Stremio.Preview> turns(List<List<Stremio.Preview>> each) {
        List<Stremio.Preview> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; ; i++) {
            boolean more = false;
            for (List<Stremio.Preview> l : each) {
                if (i >= l.size()) continue;
                more = true;
                if (seen.add(l.get(i).id)) out.add(l.get(i));
            }
            if (!more) return out;
        }
    }

    static int thisYear() {
        return Calendar.getInstance().get(Calendar.YEAR);
    }
}
