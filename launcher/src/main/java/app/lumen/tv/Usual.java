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
    /** Per league, its networks by country: [0] Mexico, [1] Spain, [2] United States, [3] its own country. */
    static final Map<String, String[][]> BY_COUNTRY = new HashMap<>();
    /** Per league, its own country's code ("AR", "IT", "GB", "DE", "FR"), for [3]. */
    static final Map<String, String> HOME = new HashMap<>();
    static final String[] ORDER = {"MX", "ES", "US"};

    private static void put(String league, String[] mx, String[] es, String[] us) {
        BY_COUNTRY.put(league, new String[][]{mx, es, us, of(), of()});
        java.util.LinkedHashSet<String> all = new java.util.LinkedHashSet<>();
        for (String[] k : new String[][]{mx, es, us}) all.addAll(java.util.Arrays.asList(k));
        BY_LEAGUE.put(league, all.toArray(new String[0]));
    }

    /** The league's own country's networks too, after the three (Argentina's for the Liga Profesional…). */
    private static void home(String league, String code, String... names) {
        String[][] by = BY_COUNTRY.get(league);
        if (by == null) return;
        by[3] = names;
        HOME.put(league, code);
        java.util.LinkedHashSet<String> all = new java.util.LinkedHashSet<>(java.util.Arrays.asList(BY_LEAGUE.get(league)));
        all.addAll(java.util.Arrays.asList(names));
        BY_LEAGUE.put(league, all.toArray(new String[0]));
    }

    /** Italy's networks for the competition, after Spain's (owner, 2026-11-29). */
    private static void italy(String league, String... names) {
        String[][] by = BY_COUNTRY.get(league);
        if (by == null) return;
        by[4] = names;
        java.util.LinkedHashSet<String> all = new java.util.LinkedHashSet<>(java.util.Arrays.asList(BY_LEAGUE.get(league)));
        all.addAll(java.util.Arrays.asList(names));
        BY_LEAGUE.put(league, all.toArray(new String[0]));
    }

    /** Further countries' networks, after the five: {country code ("*": any), names…} (owner, 2026-11-29: "Germany or wherever"). */
    static final Map<String, java.util.List<String[]>> ELSEWHERE = new HashMap<>();

    private static void elsewhere(String league, String code, String... names) {
        java.util.List<String[]> l = ELSEWHERE.get(league);
        if (l == null) ELSEWHERE.put(league, l = new java.util.ArrayList<>());
        String[] x = new String[names.length + 1];
        x[0] = code;
        System.arraycopy(names, 0, x, 1, names.length);
        l.add(x);
        String[] had = BY_LEAGUE.get(league);
        java.util.LinkedHashSet<String> all = new java.util.LinkedHashSet<>(had == null ? java.util.Collections.<String>emptyList() : java.util.Arrays.asList(had));
        all.addAll(java.util.Arrays.asList(names));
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
        // 2026 (Gestión, Goal, looked up 2026-11-29): Mexico ESPN and Disney+, Spain Movistar+'s Liga de Campeones
        // and Fanatiz, the US Fanatiz, TyC Sports Internacional and Fubo Sports
        put("Liga Profesional Argentina", of("espn", "espn 2", "espn 3", "espn 4", "disney"),
                of("liga de campeones", "m+ liga de campeones", "movistar liga de campeones", "fanatiz"),
                of("fanatiz", "tyc sports", "tyc", "fubo sports"));
        put("Libertadores", of("espn", "fox sports"), of(), of("bein", "fox deportes"));
        put("Concacaf Champions Cup", of("tudn", "fox sports", "vix"), of(), of("fox", "fs1", "fox deportes", "tudn"));
        put("NFL", of("espn", "fox", "fox sports", "canal 5", "azteca 7"), of("dazn", "movistar"), of("nfl network", "redzone", "cbs", "fox", "nbc", "espn", "abc", "prime"));
        put("NBA", of("espn", "fox sports"), of("movistar", "dazn"), of("espn", "abc", "nba tv", "nbc", "peacock", "prime"));
        put("MLB", of("espn", "fox sports", "sky sports"), of("dazn"), of("mlb network", "fox", "fs1", "espn", "tbs", "apple"));
        put("NHL", of("espn", "sky sports"), of("movistar"), of("espn", "abc", "tnt", "tbs", "nhl network", "trutv"));
        // and at home, last of the four
        home("Liga Profesional Argentina", "AR", "espn premium", "tnt sports premium", "tnt sports", "espn", "tyc sports", "tv publica");
        put("Libertadores", of("espn", "fox sports"), of(), of("bein", "fox deportes"));
        home("Libertadores", "AR", "espn", "fox sports", "telefe");
        home("Serie A", "IT", "dazn", "sky sport", "sky sport calcio", "sky sport uno");
        home("Coppa Italia", "IT", "mediaset", "italia 1", "canale 5");
        home("Premier League", "GB", "sky sports", "sky sports premier league", "sky sports main event", "tnt sports");
        home("Championship", "GB", "sky sports", "sky sports football");
        home("FA Cup", "GB", "bbc", "itv", "tnt sports");
        home("Bundesliga", "DE", "sky", "sky sport", "sky bundesliga", "dazn");
        home("Ligue 1", "FR", "ligue 1", "ligue 1+", "bein sports", "bein");
        home("LaLiga", "ES", "movistar laliga", "dazn laliga", "laliga tv");
        home("Liga MX", "MX", "tudn", "canal 5", "azteca 7", "fox");
        home("MLS", "US", "fox", "fs1", "apple");
        // Italy, 2026-27 (Calcio e Finanza, UEFA, looked up 2026-11-29): Sky Sport has the Premier League,
        // the Bundesliga and the UEFA cups (Prime Video Wednesday's best Champions game), DAZN LaLiga
        italy("Premier League", "sky sport", "sky sport calcio", "sky sport uno", "sky sport 24", "now");
        italy("Bundesliga", "sky sport", "sky sport calcio", "sky sport uno");
        italy("LaLiga", "dazn", "dazn 1", "dazn 2");
        italy("Champions League", "sky sport", "sky sport calcio", "sky sport uno", "prime video", "amazon prime");
        italy("Europa League", "sky sport", "sky sport calcio", "sky sport uno");
        italy("Conference League", "sky sport", "sky sport calcio", "sky sport uno");
        italy("NBA", "sky sport nba", "sky sport");
        italy("NFL", "dazn");

        // Liga Profesional Argentina, abroad (Wikipedia's list of its broadcasters, Live Soccer TV,
        // Matchcast, looked up 2026-11-29): Germany Sportdigital and Sport1, Italy Sportitalia,
        // Portugal Sport TV, France beIN; the rest of Latin America ESPN and TyC Sports Internacional;
        // the US ViX too
        italy("Liga Profesional Argentina", "sportitalia");
        elsewhere("Liga Profesional Argentina", "US", "vix");
        elsewhere("Liga Profesional Argentina", "DE", "sportdigital", "sportdigital fussball", "sport1");
        elsewhere("Liga Profesional Argentina", "AT", "sportdigital", "sportdigital fussball", "sport1");
        elsewhere("Liga Profesional Argentina", "CH", "sportdigital", "sportdigital fussball");
        elsewhere("Liga Profesional Argentina", "PT", "sport tv", "sport tv 1", "sport tv 2", "sport tv 3");
        elsewhere("Liga Profesional Argentina", "FR", "bein sports", "bein");
        for (String k : new String[]{"UY", "CL", "CO", "PE", "EC", "PY", "BO", "VE"})
            elsewhere("Liga Profesional Argentina", k, "espn", "espn 2", "espn 3", "espn 4", "espn 5", "disney");
        elsewhere("Liga Profesional Argentina", "*", "tyc sports internacional", "tyc sports int", "afa play");

        // Brasileirão 2026 (Lance!, Meio & Mensagem, Goal, Sportcal, Azteca Deportes, looked up
        // 2026-11-29): Brazil Globo, SporTV, Premiere, Record, CazéTV, ge tv, Prime Video; Mexico
        // Azteca Deportes and Fanatiz; the US Fanatiz; the UK Premier Sports; Portugal Canal 11;
        // Poland Polsat Sport; Globo Internacional anywhere
        put("Brasileirão", of("azteca deportes", "azteca 7", "fanatiz"), of(), of("fanatiz"));
        home("Brasileirão", "BR", "premiere", "sportv", "globo", "tv globo", "record", "record tv", "cazetv", "caze tv", "ge tv", "prime video", "amazon prime");
        elsewhere("Brasileirão", "GB", "premier sports", "premier sports 1", "premier sports 2");
        elsewhere("Brasileirão", "PT", "canal 11");
        elsewhere("Brasileirão", "PL", "polsat sport");
        elsewhere("Brasileirão", "*", "globo internacional", "tv globo internacional", "globo int");
        put("Copa do Brasil", of("fanatiz"), of(), of("fanatiz"));
        home("Copa do Brasil", "BR", "premiere", "sportv", "globo", "tv globo", "prime video", "amazon prime");
        elsewhere("Copa do Brasil", "*", "globo internacional", "tv globo internacional");
        put("Copa Argentina", of("espn", "fox sports"), of(), of("tyc sports", "tyc sports internacional", "fanatiz"));
        home("Copa Argentina", "AR", "tyc sports", "tv publica", "espn premium", "tnt sports");
        elsewhere("Copa Argentina", "*", "tyc sports internacional", "tyc sports int");
        put("Copa de la Liga", of("espn", "espn 2", "disney"), of(), of("fanatiz", "tyc sports"));
        home("Copa de la Liga", "AR", "espn premium", "tnt sports premium", "tnt sports", "espn");
    }

    /** Where {@code c} is from, of the three ("MX", "ES", "US"), or null: its name's prefix, else its group. */
    static String country(M3u.Channel c) {
        String n = c.name.trim().toUpperCase(java.util.Locale.ROOT);
        java.util.regex.Matcher m = PREFIX.matcher(n);
        if (m.lookingAt()) {
            switch (m.group(1)) {
                case "US": case "USA": return "US";
                case "MX": case "MEX": return "MX";
                case "ES": case "ESP": return "ES";
                case "AR": case "ARG": return "AR";
                case "IT": case "ITA": return "IT";
                case "UK": case "GB": return "GB";
                case "DE": case "GER": return "DE";
                case "FR": case "FRA": return "FR";
                case "PT": case "POR": return "PT";
                case "BR": case "BRA": return "BR";
                default: break;
            }
        }
        Countries.Country k = Countries.of(c.group);
        if (k == null) return null;
        return k.code.equals("UK") ? "GB" : k.code;
    }

    /**
     * The rank (0 first) of {@code c} among {@code league}'s usual networks, or -1. Soccer: the
     * league's own country first (Argentina's for the Liga Profesional), then Mexico, the US, Spain.
     * Other sports, played mostly in the US: the US first, then Mexico, Spain (owner, 2026-11-28).
     */
    static int rank(M3u.Channel c, String full, String league, String sport) {
        String[][] by = BY_COUNTRY.get(league);
        if (by == null) return -1;
        String home = HOME.get(league);
        // tiers: [country code, index in by]
        java.util.List<Object[]> tiers = new java.util.ArrayList<>();
        if ("Soccer".equals(sport)) {
            if (home != null) tiers.add(new Object[]{home, 3});
            tiers.add(new Object[]{"MX", 0});
            tiers.add(new Object[]{"US", 2});
            tiers.add(new Object[]{"ES", 1});
            if (!"IT".equals(home)) tiers.add(new Object[]{"IT", 4});
        } else {
            tiers.add(new Object[]{"US", 2});
            tiers.add(new Object[]{"MX", 0});
            tiers.add(new Object[]{"ES", 1});
            if (!"IT".equals(home)) tiers.add(new Object[]{"IT", 4});
            if (home != null) tiers.add(new Object[]{home, 3});
        }
        java.util.List<String[]> extra = ELSEWHERE.get(league);
        String where = null;
        boolean looked = false;
        int all = tiers.size() + (extra == null ? 0 : extra.size());
        for (int t = 0; t < all; t++) {
            String want;
            String[] names;
            int from;
            if (t < tiers.size()) {
                want = (String) tiers.get(t)[0];
                names = by[(Integer) tiers.get(t)[1]];
                from = 0;
            } else {
                names = extra.get(t - tiers.size());
                want = names[0];
                from = 1;
            }
            for (int i = from; i < names.length; i++) {
                String u = names[i];
                if (!full.contains(u) || !own(c.name, u)) continue;
                if (want.equals("*")) return t;
                if (!looked) {
                    where = country(c);
                    looked = true;
                }
                if (want.equals(where)) return t;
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

    private static final java.util.regex.Pattern PREFIX = java.util.regex.Pattern.compile("(USA|US|MEX|MX|ESP|ES|ARG|AR|ITA|IT|UK|GB|GER|DE|FRA|FR|POR|PT|BRA|BR)\\b");

}
