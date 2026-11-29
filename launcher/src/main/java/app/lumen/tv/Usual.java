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
    /** Per league, its networks by country: [0] Mexico, [1] Spain, [2] United States. */
    static final Map<String, String[][]> BY_COUNTRY = new HashMap<>();
    static final String[] ORDER = {"MX", "ES", "US"};

    private static void put(String league, String[] mx, String[] es, String[] us) {
        BY_COUNTRY.put(league, new String[][]{mx, es, us});
        java.util.LinkedHashSet<String> all = new java.util.LinkedHashSet<>();
        for (String[] k : new String[][]{mx, es, us}) all.addAll(java.util.Arrays.asList(k));
        BY_LEAGUE.put(league, all.toArray(new String[0]));
    }

    private static String[] of(String... n) {
        return n;
    }

    // 2026-27 rights as reported (Goal, Claro Sports, Récord, Publimetro, Digital Trends, the
    // leagues' own pages, looked up 2026-11-28); networks' channel names as IPTV lists write them
    static {
        put("Liga MX", of("tudn", "canal 5", "las estrellas", "azteca 7", "azteca deportes", "fox sports", "fox", "vix", "caliente"), of(),
                of("tudn", "univision", "unimas", "telemundo", "universo", "fox deportes", "estrella tv", "cbs sports golazo", "cbssn"));
        put("Liga de Expansión MX", of("tudn", "fox sports", "claro sports", "vix"), of(), of("tudn", "fox deportes"));
        put("Copa MX", of("tudn", "fox sports", "vix"), of(), of("tudn", "fox deportes"));
        put("MLS", of("apple"), of("apple"), of("fox", "fs1", "fox sports", "fox deportes", "tudn", "unimas", "univision", "apple"));
        put("Premier League", of("fox", "fox sports", "tnt sports", "hbo max", "max", "caliente"), of("dazn"),
                of("nbc", "usa network", "peacock", "telemundo", "universo"));
        put("LaLiga", of("sky sports", "canal 5", "izzi"), of("movistar laliga", "m laliga", "laliga tv", "dazn laliga", "dazn"),
                of("espn", "espn 2", "espn deportes", "abc"));
        put("LaLiga 2", of("sky sports"), of("laliga hypermotion", "movistar"), of("espn", "espn deportes"));
        put("Copa del Rey", of("sky sports"), of("movistar", "la 1", "tve"), of("espn", "espn deportes"));
        put("Champions League", of("fox", "fox sports", "tnt sports", "hbo max", "max", "caliente"), of("m liga de campeones", "liga de campeones", "movistar"),
                of("paramount", "cbs", "cbssn", "tudn", "unimas", "vix", "dazn"));
        put("Europa League", of("fox sports", "fox", "espn", "disney", "claro sports"), of("m liga de campeones", "liga de campeones", "movistar"),
                of("paramount", "cbssn", "dazn", "tudn"));
        put("Conference League", of("espn", "fox sports", "claro sports"), of("m liga de campeones", "movistar"), of("paramount", "cbssn"));
        put("Serie A", of("espn", "disney"), of("dazn"), of("cbs", "cbssn", "paramount", "fox deportes", "dazn", "telemundo"));
        put("Bundesliga", of("sky sports", "fox"), of("dazn"), of("usa network", "telemundo", "universo", "peacock", "espn"));
        put("Ligue 1", of("fox", "fox one", "caliente"), of("movistar", "tv5"), of("bein", "bein sports"));
        put("Liga Profesional Argentina", of("espn", "fanatiz"), of(), of("fanatiz", "tyc"));
        put("Libertadores", of("espn", "fox sports"), of(), of("bein", "fox deportes"));
        put("Concacaf Champions Cup", of("tudn", "fox sports", "vix"), of(), of("fox", "fs1", "fox deportes", "tudn"));
        put("NFL", of("espn", "fox", "fox sports", "canal 5", "azteca 7"), of("dazn", "movistar"), of("nfl network", "redzone", "cbs", "fox", "nbc", "espn", "abc", "prime"));
        put("NBA", of("espn", "fox sports"), of("movistar", "dazn"), of("espn", "abc", "nba tv", "nbc", "peacock", "prime"));
        put("MLB", of("espn", "fox sports", "sky sports"), of("dazn"), of("mlb network", "fox", "fs1", "espn", "tbs", "apple"));
        put("NHL", of("espn", "sky sports"), of("movistar"), of("espn", "abc", "tnt", "tbs", "nhl network", "trutv"));
    }

    /** Where {@code c} is from, of the three ("MX", "ES", "US"), or null: its name's prefix, else its group. */
    static String country(M3u.Channel c) {
        String n = c.name.trim().toUpperCase(java.util.Locale.ROOT);
        java.util.regex.Matcher m = PREFIX.matcher(n);
        if (m.lookingAt()) {
            String p = m.group(1);
            return p.startsWith("U") ? "US" : p.startsWith("M") ? "MX" : "ES";
        }
        Countries.Country k = Countries.of(c.group);
        if (k == null) return null;
        return k.code.equals("US") || k.code.equals("MX") || k.code.equals("ES") ? k.code : null;
    }

    /** The rank (0 first) of {@code c} among {@code league}'s usual networks: Mexico's, then Spain's, then the US'. -1: none. */
    static int rank(M3u.Channel c, String full, String league) {
        String[][] by = BY_COUNTRY.get(league);
        if (by == null) return -1;
        String where = null;
        boolean looked = false;
        for (int i = 0; i < 3; i++) {
            for (String u : by[i]) {
                if (!full.contains(u) || !own(c.name, u)) continue;
                if (!looked) {
                    where = country(c);
                    looked = true;
                }
                if (ORDER[i].equals(where)) return i;
            }
        }
        return -1;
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

}
