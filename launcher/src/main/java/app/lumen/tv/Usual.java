package app.lumen.tv;

import java.util.HashMap;
import java.util.Map;

/**
 * Where each competition is usually shown in the United States, Mexico and Spain (2025-26 rights,
 * looked up 2026-11-28), as the owner pinned Liga MX to the channels he knew carry it. A channel of
 * those countries whose name holds one of these is offered on that competition's games as worth a
 * try, below the sure ones and a few at most. Rights change: this is a starting point, the owner's
 * own pins come first.
 */
final class Usual {
    private Usual() {
    }

    static final Map<String, String[]> BY_LEAGUE = new HashMap<>();

    private static void put(String league, String... names) {
        BY_LEAGUE.put(league, names);
    }

    static {
        put("Liga MX", "tudn", "univision", "unimas", "telemundo", "universo", "fox deportes", "azteca 7", "azteca deportes", "canal 5", "vix",
                "caliente", "estrella tv", "cbs sports golazo", "golazo", "cbssn", "fox sports");
        put("Liga de Expansión MX", "tudn", "fox sports", "vix", "claro sports");
        put("Copa MX", "tudn", "fox sports", "vix");
        put("MLS", "apple", "mls season pass", "mls pass");
        put("Premier League", "nbc", "usa network", "peacock", "telemundo", "universo", "tnt sports", "hbo max", "fox", "caliente", "dazn");
        put("LaLiga", "espn", "espn deportes", "abc", "sky sports", "canal 5", "izzi", "movistar laliga", "m laliga", "laliga tv", "dazn laliga");
        put("LaLiga 2", "espn", "laliga hypermotion", "movistar", "sky sports");
        put("Copa del Rey", "espn", "movistar", "sky sports");
        put("Champions League", "paramount", "cbs", "cbssn", "tudn", "unimas", "vix", "dazn", "tnt sports", "hbo max", "fox", "caliente",
                "liga de campeones", "m liga de campeones", "movistar");
        put("Europa League", "paramount", "cbs", "cbssn", "tudn", "vix", "tnt sports", "hbo max", "fox", "caliente", "movistar", "liga de campeones");
        put("Conference League", "paramount", "cbs", "tnt sports", "hbo max", "fox", "caliente", "movistar");
        put("Serie A", "cbs", "cbssn", "paramount", "fox deportes", "dazn", "espn", "disney");
        put("Bundesliga", "espn", "usa network", "telemundo", "sky sports", "fox", "dazn");
        put("Ligue 1", "bein", "fox", "caliente", "tv5", "fox one");
        put("Liga Profesional Argentina", "tnt sports", "espn premium", "tyc", "fanatiz");
        put("NFL", "nfl network", "nfl redzone", "redzone", "cbs", "fox", "nbc", "espn", "abc", "prime");
        put("NBA", "espn", "abc", "nba tv", "nbc", "peacock", "prime", "nba league pass");
        put("MLB", "mlb network", "fox", "fs1", "espn", "tbs", "apple", "mlb tv");
        put("NHL", "espn", "abc", "tnt", "tbs", "nhl network", "trutv", "sportsnet");
    }

    /** Words a network's own channel may add to its name ("ESPN 2", "FOX Sports 1 MX", "TUDN USA"). */
    private static final java.util.Set<String> TAIL = new java.util.HashSet<>(java.util.Arrays.asList(
            "mx", "us", "usa", "es", "esp", "mexico", "espana", "spain", "east", "west", "este", "oeste", "plus", "premium", "sports", "sport", "deportes",
            "network", "channel", "tv", "en", "vivo", "live", "1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "hd", "fhd", "uhd", "4k"));

    /**
     * The network's own channel, not one of its numbered event feeds: "VIX" or "ViX 2", never
     * "VIX: Costa Rica vs Brasil" (a row of those, none this game, owner 2026-11-28).
     */
    static boolean own(String channelName, String network) {
        String k = Guide.keyOf(channelName), n = network;
        if (n.isEmpty() || !(k.equals(n) || k.startsWith(n + " "))) return false;
        for (String w : k.substring(n.length()).trim().split(" ")) {
            if (w.isEmpty()) continue;
            if (!TAIL.contains(w)) return false;
        }
        return true;
    }

    /** A channel of a network that isn't its sport side ("FOX News", "CBS 2 Local", "NBC Kids"). */
    static boolean offTopic(String name) {
        for (String w : new String[]{"news", "noticias", "business", "kids", "movies", "cine", "life", "local", "weather", "music", "comedy", "drama", "novelas"}) {
            if (name.contains(w)) return true;
        }
        return false;
    }

    private static final java.util.regex.Pattern PREFIX = java.util.regex.Pattern.compile("(US|USA|MX|MEX|ES|ESP)\\b");

    /** The channel's country, when it's one of the three: from its name's prefix ("US: ESPN"), else its group. */
    static boolean ours(M3u.Channel c) {
        String n = c.name.trim().toUpperCase(java.util.Locale.ROOT);
        if (PREFIX.matcher(n).lookingAt()) return true;
        Countries.Country k = Countries.of(c.group);
        return k != null && (k.code.equals("US") || k.code.equals("MX") || k.code.equals("ES"));
    }
}
