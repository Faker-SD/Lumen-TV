package app.lumen.tv;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What a channel carries (Sports, News, Movies…), read from its folder's name and then its own,
 * with Vesper's words (lib/core/data/explore_data.dart). Live TV shows each as a category across
 * every country. Nothing that fits: Entertainment. Adult folders are in no category.
 */
final class Kinds {
    static final String[] ORDER = {"Sports", "News", "Entertainment", "Movies", "Kids", "Music", "Documentary", "PPV"};

    private static final String[][] WORDS = {
            {"Adult", "adult", "xxx", "porn", "+18", "18+"},
            {"Kids", "kids", "enfant", "infantil", "cartoon", "junior", "disney", "nick", "kinder", "bambini", "niños", "ninos", "baby"},
            {"PPV", "ppv", "pay per view", "events", "eventos"},
            {"Sports", "sport", "deport", "espn", "bein", "dazn", "eurosport", "tsn", "sky sport", "nba", "nfl", "nhl", "mlb", "golf", "tennis",
                    "cricket", "rugby", "soccer", "futbol", "fútbol", "football", "calcio", "liga", "ligue", "premier", "bundesliga", "uefa",
                    "champions", "f1", "formula", "nascar", "ufc", "boxing", "wwe", "fight", "mma", "tudn", "tyc", "fox sports", "tnt sports", "win sports"},
            {"News", "news", "noticias", "nachrichten", "actualit", "cnn", "notic", "24h", "info"},
            {"Movies", "cinema", "cine", "movie", "film", "kino", "hbo", "premiere", "peliculas", "películas", "cinemax", "starz", "showtime", "tcm"},
            {"Music", "music", "musique", "musica", "música", "mtv", "radio", "vh1"},
            {"Documentary", "docu", "nature", "history", "discovery", "national geo", "nat geo", "animal planet", "documental"},
    };

    private static final Map<String, String> CACHE = new ConcurrentHashMap<>();

    private Kinds() { }

    /** The channel's category, or null for an adult one. */
    static String of(M3u.Channel c) {
        String g = c.group == null ? "" : c.group;
        String k = g.isEmpty() ? null : read(g);
        if (k == null) k = read(c.name);
        if (k == null) k = "Entertainment";
        return k.equals("Adult") ? null : k;
    }

    /** The kind a name says, or null when it says none. */
    private static String read(String name) {
        String hit = CACHE.get(name);
        if (hit != null) return hit.isEmpty() ? null : hit;
        String low = " " + name.toLowerCase(Locale.ROOT).replaceAll("[|\\[\\]():_\\-]", " ") + " ";
        String out = "";
        for (String[] w : WORDS) {
            for (int i = 1; i < w.length && out.isEmpty(); i++) {
                String x = w[i];
                // short words whole only ("f1", "nba"), longer ones anywhere ("deportes")
                if (x.length() <= 3 ? low.contains(" " + x + " ") : low.contains(x)) out = w[0];
            }
            if (!out.isEmpty()) break;
        }
        if (CACHE.size() < 100_000) CACHE.put(name, out);
        return out.isEmpty() ? null : out;
    }

    static int name(String k) {
        switch (k) {
            case "Sports": return R.string.kind_sports;
            case "News": return R.string.kind_news;
            case "Movies": return R.string.kind_movies;
            case "Kids": return R.string.kind_kids;
            case "Music": return R.string.kind_music;
            case "Documentary": return R.string.kind_docs;
            case "PPV": return R.string.kind_ppv;
            default: return R.string.kind_entertainment;
        }
    }

    static String icon(String k) {
        switch (k) {
            case "Sports": return "⚽";
            case "News": return "📰";
            case "Movies": return "🎬";
            case "Kids": return "🧸";
            case "Music": return "🎵";
            case "Documentary": return "🌍";
            case "PPV": return "🎟";
            default: return "📺";
        }
    }
}
