package app.lumen.tv;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Sports for the home screen's Sports tab: today's games from ESPN's public scoreboard (no key, no
 * account), those being played first with their score, then what starts later, and the channels
 * in your own lists that carry each one. Channels are found by the networks the scoreboard names
 * (ESPN, FOX, TUDN…) and by the teams, since many IPTV lists have a channel per game. The same
 * approach as Vesper's scoreboard and networks.
 */
final class Sports {
    /** A league on ESPN's feed: its path there, the name shown, and the sport. */
    static final class League {
        final String path, name, sport;

        League(String path, String name, String sport) {
            this.path = path;
            this.name = name;
            this.sport = sport;
        }
    }

    /** Vesper's league list (lib/core/brain/teams.dart) for the team sports, with every men's soccer league and cup ESPN keeps. */
    /** League name → its badge (from its scoreboard reply), as they come in. */
    static final java.util.Map<String, String> LEAGUE_LOGOS = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Where a league is from, for grouping the competitions: an ISO country code, "ENG" or "SCO"
     * for England and Scotland, "INT" for internationals and continental cups, "" when it's one of
     * the US leagues or another sport's.
     */
    static String regionOf(League l) {
        if (!l.path.startsWith("soccer/")) return "";
        String slug = l.path.substring("soccer/".length());
        String pre = slug.contains(".") ? slug.substring(0, slug.indexOf('.')) : slug;
        switch (pre) {
            case "eng": return "ENG";
            case "sco": return "SCO";
            case "fifa": case "uefa": case "conmebol": case "concacaf": case "caf": case "afc": case "club": return "INT";
            default: {
                String iso = FIFA_ISO.get(pre);
                return iso != null ? iso : pre.toUpperCase(java.util.Locale.ROOT);
            }
        }
    }

    private static final java.util.Map<String, String> FIFA_ISO = new java.util.HashMap<>();

    static {
        String[] pairs = {"esp", "ES", "ger", "DE", "ita", "IT", "fra", "FR", "usa", "US", "mex", "MX", "ned", "NL", "por", "PT", "tur", "TR",
                "ksa", "SA", "arg", "AR", "bra", "BR", "uru", "UY", "swe", "SE", "sui", "CH", "slv", "SV", "rus", "RU", "per", "PE", "par", "PY",
                "nor", "NO", "kor", "KR", "jpn", "JP", "hon", "HN", "gua", "GT", "gre", "GR", "ecu", "EC", "den", "DK", "crc", "CR", "col", "CO",
                "chn", "CN", "chi", "CL", "bel", "BE", "aut", "AT", "aus", "AU", "can", "CA", "irl", "IE", "wal", "GB", "pol", "PL", "cze", "CZ",
                "ven", "VE", "bol", "BO", "ind", "IN", "idn", "ID", "tha", "TH", "uae", "AE", "qat", "QA", "egy", "EG", "rsa", "ZA", "mar", "MA"};
        for (int i = 0; i + 1 < pairs.length; i += 2) FIFA_ISO.put(pairs[i], pairs[i + 1]);
    }

    static final League[] LEAGUES = {
            new League("football/nfl", "NFL", "Football"),
            new League("football/college-football", "NCAAF", "Football"),
            new League("football/ufl", "UFL", "Football"),
            new League("football/cfl", "CFL", "Football"),
            new League("basketball/nba", "NBA", "Basketball"),
            new League("basketball/mens-college-basketball", "NCAAM", "Basketball"),
            new League("basketball/wnba", "WNBA", "Basketball"),
            new League("basketball/womens-college-basketball", "NCAAW", "Basketball"),
            new League("basketball/nba-development", "G League", "Basketball"),
            new League("basketball/fiba", "FIBA", "Basketball"),
            new League("baseball/mlb", "MLB", "Baseball"),
            new League("baseball/college-baseball", "College Baseball", "Baseball"),
            new League("baseball/world-baseball-classic", "World Baseball Classic", "Baseball"),
            new League("hockey/nhl", "NHL", "Hockey"),
            new League("hockey/mens-college-hockey", "NCAA Hockey", "Hockey"),
            new League("hockey/womens-college-hockey", "NCAA Women's Hockey", "Hockey"),
            new League("soccer/fifa.cwc", "Club World Cup", "Soccer"),
            new League("soccer/uefa.champions", "Champions League", "Soccer"),
            new League("soccer/uefa.europa", "Europa League", "Soccer"),
            new League("soccer/uefa.europa.conf", "Conference League", "Soccer"),
            new League("soccer/eng.1", "Premier League", "Soccer"),
            new League("soccer/esp.1", "LaLiga", "Soccer"),
            new League("soccer/ger.1", "Bundesliga", "Soccer"),
            new League("soccer/ita.1", "Serie A", "Soccer"),
            new League("soccer/fra.1", "Ligue 1", "Soccer"),
            new League("soccer/mex.1", "Liga MX", "Soccer"),
            new League("soccer/usa.1", "MLS", "Soccer"),
            new League("soccer/ned.1", "Eredivisie", "Soccer"),
            new League("soccer/por.1", "Primeira Liga", "Soccer"),
            new League("soccer/sco.1", "Scottish Premiership", "Soccer"),
            new League("soccer/bel.1", "Belgian Pro League", "Soccer"),
            new League("soccer/tur.1", "Süper Lig", "Soccer"),
            new League("soccer/ksa.1", "Saudi Pro League", "Soccer"),
            new League("soccer/gre.1", "Greek Super League", "Soccer"),
            new League("soccer/aut.1", "Austrian Bundesliga", "Soccer"),
            new League("soccer/sui.1", "Swiss Super League", "Soccer"),
            new League("soccer/den.1", "Danish Superliga", "Soccer"),
            new League("soccer/nor.1", "Eliteserien", "Soccer"),
            new League("soccer/swe.1", "Allsvenskan", "Soccer"),
            new League("soccer/rus.1", "Russian Premier League", "Soccer"),
            new League("soccer/eng.2", "Championship", "Soccer"),
            new League("soccer/eng.3", "League One", "Soccer"),
            new League("soccer/eng.4", "League Two", "Soccer"),
            new League("soccer/esp.2", "LaLiga 2", "Soccer"),
            new League("soccer/ger.2", "2. Bundesliga", "Soccer"),
            new League("soccer/ita.2", "Serie B", "Soccer"),
            new League("soccer/fra.2", "Ligue 2", "Soccer"),
            new League("soccer/mex.2", "Liga de Expansión MX", "Soccer"),
            new League("soccer/usa.usl.1", "USL Championship", "Soccer"),
            new League("soccer/eng.fa", "FA Cup", "Soccer"),
            new League("soccer/eng.league_cup", "Carabao Cup", "Soccer"),
            new League("soccer/esp.copa_del_rey", "Copa del Rey", "Soccer"),
            new League("soccer/ger.dfb_pokal", "DFB-Pokal", "Soccer"),
            new League("soccer/ita.coppa_italia", "Coppa Italia", "Soccer"),
            // the super cups and more (the owner, 2026-12-22: the Supercoppa Italiana final wasn't there)
            new League("soccer/ita.super_cup", "Supercoppa Italiana", "Soccer"),
            new League("soccer/esp.super_cup", "Supercopa de España", "Soccer"),
            new League("soccer/uefa.super_cup", "UEFA Super Cup", "Soccer"),
            new League("soccer/fra.super_cup", "Trophée des Champions", "Soccer"),
            new League("soccer/ger.super_cup", "DFL-Supercup", "Soccer"),
            new League("soccer/eng.charity", "Community Shield", "Soccer"),
            // the rest of ESPN's football competitions (the owner, 2026-12-22: more were missing)
            new League("soccer/campeones.cup", "Campeones Cup", "Soccer"),
            new League("soccer/usa.nwsl.cup", "NWSL Challenge Cup", "Soccer"),
            new League("soccer/uefa.wchampions", "Women's Champions League", "Soccer"),
            new League("soccer/ger.playoff.relegation", "Bundesliga Playoff", "Soccer"),
            new League("soccer/eng.w.1", "Women's Super League", "Soccer"),
            new League("soccer/fifa.wcq.ply", "World Cup Qualifying Playoffs", "Soccer"),
            new League("soccer/uefa.champions_qual", "Champions League Qualifying", "Soccer"),
            new League("soccer/eng.w.fa", "Women's FA Cup", "Soccer"),
            new League("soccer/esp.w.1", "Liga F", "Soccer"),
            new League("soccer/fra.w.1", "Première Ligue", "Soccer"),
            new League("soccer/ned.cup", "KNVB Beker", "Soccer"),
            new League("soccer/sco.tennents", "Scottish Cup", "Soccer"),
            new League("soccer/sco.cis", "Scottish League Cup", "Soccer"),
            new League("soccer/ksa.kings.cup", "King's Cup", "Soccer"),
            // not on ESPN: TheSportsDB's, free (the owner, 2026-12-23)
            new League("tsdb/5650", "Saudi Super Cup", "Soccer"),
            new League("soccer/por.taca.portugal", "Taça de Portugal", "Soccer"),
            new League("soccer/caf.nations_qual", "AFCON Qualifying", "Soccer"),
            new League("soccer/concacaf.w.gold", "W Gold Cup", "Soccer"),
            new League("soccer/uefa.weuro", "Women's Euro", "Soccer"),
            new League("soccer/uefa.euro_u21", "Euro U21", "Soccer"),
            new League("soccer/usa.usl.l1", "USL League One", "Soccer"),
            new League("soccer/global.finalissima", "Finalissima", "Soccer"),
            new League("soccer/fifa.world.u20", "U-20 World Cup", "Soccer"),
            new League("soccer/fifa.wwc", "Women's World Cup", "Soccer"),
            new League("soccer/caf.championship", "African Nations Championship", "Soccer"),
            new League("soccer/uefa.europa_qual", "Europa League Qualifying", "Soccer"),
            new League("soccer/uefa.europa.conf_qual", "Conference League Qualifying", "Soccer"),
            new League("soccer/fifa.intercontinental_cup", "Intercontinental Cup", "Soccer"),
            new League("soccer/ned.supercup", "Johan Cruyff Shield", "Soccer"),
            new League("soccer/eng.trophy", "EFL Trophy", "Soccer"),
            new League("soccer/sco.2", "Scottish Championship", "Soccer"),
            new League("soccer/ned.2", "Eerste Divisie", "Soccer"),
            new League("soccer/conmebol.recopa", "Recopa Sudamericana", "Soccer"),
            new League("soccer/arg.supercopa", "Supercopa Argentina", "Soccer"),
            new League("soccer/bra.2", "Série B", "Soccer"),
            new League("soccer/bra.supercopa_do_brazil", "Supercopa do Brasil", "Soccer"),
            new League("soccer/bra.camp.carioca", "Campeonato Carioca", "Soccer"),
            new League("soccer/bra.camp.paulista", "Campeonato Paulista", "Soccer"),
            new League("soccer/ven.1", "Venezuelan Primera División", "Soccer"),
            new League("soccer/bol.1", "Bolivian Liga Profesional", "Soccer"),
            new League("soccer/mex.campeon", "Campeón de Campeones", "Soccer"),
            new League("soccer/concacaf.central.american.cup", "Central American Cup", "Soccer"),
            new League("soccer/global.gulf_cup", "Arabian Gulf Cup", "Soccer"),
            new League("soccer/caf.champions", "CAF Champions League", "Soccer"),
            new League("soccer/caf.confed", "CAF Confederation Cup", "Soccer"),
            new League("soccer/rsa.1", "South African Premiership", "Soccer"),
            new League("soccer/afc.champions", "AFC Champions League Elite", "Soccer"),
            new League("soccer/afc.cup", "AFC Champions League Two", "Soccer"),
            new League("soccer/eng.5", "National League", "Soccer"),
            new League("soccer/arg.2", "Primera Nacional", "Soccer"),
            new League("soccer/ind.1", "Indian Super League", "Soccer"),
            new League("soccer/usa.nwsl", "NWSL", "Soccer"),
            new League("soccer/fra.coupe_de_france", "Coupe de France", "Soccer"),
            new League("soccer/usa.open", "U.S. Open Cup", "Soccer"),
            new League("soccer/mex.copa_mx", "Copa MX", "Soccer"),
            new League("soccer/conmebol.libertadores", "Libertadores", "Soccer"),
            new League("soccer/conmebol.sudamericana", "Sudamericana", "Soccer"),
            new League("soccer/concacaf.champions", "Concacaf Champions Cup", "Soccer"),
            new League("soccer/concacaf.leagues.cup", "Leagues Cup", "Soccer"),
            new League("soccer/arg.1", "Liga Profesional Argentina", "Soccer"),
            new League("soccer/bra.1", "Brasileirão", "Soccer"),
            new League("soccer/bra.copa_do_brazil", "Copa do Brasil", "Soccer"),
            // Argentina's cups (the owner, 2026-12-02: the Copa Argentina final wasn't there)
            new League("soccer/arg.copa", "Copa Argentina", "Soccer"),
            new League("soccer/arg.copa_lpf", "Copa de la Liga", "Soccer"),
            new League("soccer/col.1", "Liga BetPlay", "Soccer"),
            new League("soccer/chi.1", "Primera División de Chile", "Soccer"),
            new League("soccer/per.1", "Liga 1 Perú", "Soccer"),
            new League("soccer/uru.1", "Primera División de Uruguay", "Soccer"),
            new League("soccer/ecu.1", "LigaPro Ecuador", "Soccer"),
            new League("soccer/par.1", "Primera División de Paraguay", "Soccer"),
            new League("soccer/crc.1", "Primera División de Costa Rica", "Soccer"),
            new League("soccer/hon.1", "Liga Nacional de Honduras", "Soccer"),
            new League("soccer/gua.1", "Liga Nacional de Guatemala", "Soccer"),
            new League("soccer/slv.1", "Primera División de El Salvador", "Soccer"),
            new League("soccer/jpn.1", "J1 League", "Soccer"),
            new League("soccer/chn.1", "Chinese Super League", "Soccer"),
            new League("soccer/aus.1", "A-League", "Soccer"),
            new League("tsdb/4689", "K League 1", "Soccer"),
            new League("soccer/uefa.nations", "Nations League", "Soccer"),
            new League("soccer/concacaf.nations.league", "Concacaf Nations League", "Soccer"),
            new League("soccer/caf.nations", "Africa Cup of Nations", "Soccer"),
            new League("soccer/fifa.worldq.uefa", "WC Qualifying UEFA", "Soccer"),
            new League("soccer/fifa.worldq.conmebol", "WC Qualifying CONMEBOL", "Soccer"),
            new League("soccer/fifa.worldq.concacaf", "WC Qualifying Concacaf", "Soccer"),
            new League("soccer/fifa.worldq.caf", "WC Qualifying CAF", "Soccer"),
            new League("soccer/fifa.worldq.afc", "WC Qualifying AFC", "Soccer"),
            new League("soccer/uefa.euro", "Euro", "Soccer"),
            new League("soccer/uefa.euroq", "Euro Qualifying", "Soccer"),
            new League("soccer/conmebol.america", "Copa América", "Soccer"),
            new League("soccer/concacaf.gold", "Gold Cup", "Soccer"),
            new League("soccer/afc.asian.cup", "Asian Cup", "Soccer"),
            new League("soccer/fifa.friendly", "Internationals", "Soccer"),
            new League("soccer/club.friendly", "Club Friendlies", "Soccer"),
            new League("mma/ufc", "UFC", "Fighting"),
            new League("mma/pfl", "PFL", "Fighting"),
            new League("rugby/289234", "Rugby Internationals", "Rugby"),
            new League("rugby/267979", "Premiership Rugby", "Rugby"),
            new League("rugby/180659", "Six Nations", "Rugby"),
            new League("volleyball/womens-college-volleyball", "NCAA Women's Volleyball", "Volleyball"),
            new League("volleyball/mens-college-volleyball", "NCAA Men's Volleyball", "Volleyball"),
            new League("lacrosse/pll", "PLL", "Lacrosse"),
            new League("lacrosse/nll", "NLL", "Lacrosse"),
            new League("australian-football/afl", "AFL", "Aussie rules"),
            // as Vesper has them: tennis draws, golf weeks, race weekends, fight cards, more rugby and cricket
            new League("tennis/atp", "ATP", "Tennis"),
            new League("tennis/wta", "WTA", "Tennis"),
            new League("golf/pga", "PGA Tour", "Golf"),
            new League("golf/lpga", "LPGA", "Golf"),
            new League("golf/eur", "DP World Tour", "Golf"),
            new League("golf/liv", "LIV Golf", "Golf"),
            new League("golf/champions-tour", "PGA Tour Champions", "Golf"),
            new League("racing/f1", "Formula 1", "Racing"),
            new League("racing/nascar-premier", "NASCAR Cup", "Racing"),
            new League("racing/irl", "IndyCar", "Racing"),
            new League("racing/nascar-secondary", "NASCAR Xfinity", "Racing"),
            new League("racing/nascar-truck", "NASCAR Trucks", "Racing"),
            new League("mma/bellator", "Bellator", "Fighting"),
            new League("rugby/164205", "Rugby World Cup", "Rugby"),
            new League("rugby-league/3", "Rugby League", "Rugby"),
            new League("cricket/8048", "IPL", "Cricket"),
            new League("field-hockey/womens-college-field-hockey", "NCAA Field Hockey", "Field hockey"),
    };

    static final class Game {
        String id = "", league = "", sport = "", home = "", away = "", homeShort = "", awayShort = "";
        /** ESPN's own ids for the two sides (a team followed on the phone is found by its id). */
        String homeId = "", awayId = "";
        String homeScore = "", awayScore = "", clock = "", homeColor = "", awayColor = "", homeLogo = "", awayLogo = "";
        /** Each side's record this season ("1-5-7"), as ESPN gives it. */
        String homeRecord = "", awayRecord = "";
        /** pre, in or post. */
        String state = "pre";
        long startMs;
        final List<String> networks = new ArrayList<>();
        /** Who scored, and when ("L. Messi 23'"), each side's (soccer). */
        final List<String> homeGoals = new ArrayList<>(), awayGoals = new ArrayList<>();
        /** Red cards each side has had (soccer), shown by its name (the owner, 2026-12-21). */
        int homeReds, awayReds;
        /** ESPN's own highlight videos of it: name, picture, address (a video file, played here). */
        final List<String[]> clips = new ArrayList<>();

        /** How it stands now, from a newer reading of the same game. On the main thread. */
        void take(Game n) {
            if (n == this) return;
            homeScore = n.homeScore;
            awayScore = n.awayScore;
            clock = n.clock;
            state = n.state;
            startMs = n.startMs;
            homeReds = n.homeReds;
            awayReds = n.awayReds;
            homeRecord = n.homeRecord;
            awayRecord = n.awayRecord;
            homeGoals.clear();
            homeGoals.addAll(n.homeGoals);
            awayGoals.clear();
            awayGoals.addAll(n.awayGoals);
            if (!n.clips.isEmpty()) {
                clips.clear();
                clips.addAll(n.clips);
            }
        }

        /** Everything of it a card shows that can change, as one text: a card drawn with another is old. */
        String shows() {
            return state + '|' + awayScore + '|' + homeScore + '|' + clock + '|' + startMs + '|' + awayReds + '|' + homeReds
                    + '|' + awayGoals + '|' + homeGoals;
        }

        boolean live() {
            return state.equals("in");
        }

        String title() {
            return away + " vs " + home;
        }
    }

    private Sports() { }

    /** A side's season record ("1-5-7"): its first "records" summary, or "". */
    private static String record(JSONObject side) {
        JSONArray r = side.optJSONArray("records");
        if (r == null || r.length() == 0 || r.optJSONObject(0) == null) return "";
        return r.optJSONObject(0).optString("summary", "");
    }

    private static final Map<String, Map<String, String>> teamColors = new java.util.concurrent.ConcurrentHashMap<>();

    /** The colours already read for a competition, or null (never asks). */
    static Map<String, String> colorsKept(String league) {
        return teamColors.get(league);
    }

    /** Every team's colour in a competition, by its ESPN id (for its table), read once. Off the main thread. */
    static Map<String, String> colors(String league) {
        Map<String, String> got = teamColors.get(league);
        if (got != null) return got;
        Map<String, String> out = new HashMap<>();
        String path = null;
        for (League l : LEAGUES) if (l.name.equals(league)) path = l.path;
        if (path != null) {
            try {
                JSONObject root = new JSONObject(PlayNet.text("https://site.api.espn.com/apis/site/v2/sports/" + path + "/teams", 4 << 20));
                JSONArray sp = root.optJSONArray("sports");
                JSONArray lg = sp != null && sp.optJSONObject(0) != null ? sp.optJSONObject(0).optJSONArray("leagues") : null;
                JSONArray ts = lg != null && lg.optJSONObject(0) != null ? lg.optJSONObject(0).optJSONArray("teams") : null;
                for (int i = 0; ts != null && i < ts.length(); i++) {
                    JSONObject t = ts.optJSONObject(i) == null ? null : ts.optJSONObject(i).optJSONObject("team");
                    if (t != null && !t.optString("color").isEmpty()) out.put(t.optString("id"), t.optString("color"));
                }
            } catch (Exception e) {
                Trouble.caught("team colours", e);
            }
        }
        teamColors.put(league, out);
        return out;
    }

    /** The home side in the "away" (first) place and back: soccer reads home first. */
    private static void homeFirst(Game g) {
        String t;
        t = g.home; g.home = g.away; g.away = t;
        t = g.homeShort; g.homeShort = g.awayShort; g.awayShort = t;
        t = g.homeScore; g.homeScore = g.awayScore; g.awayScore = t;
        t = g.homeColor; g.homeColor = g.awayColor; g.awayColor = t;
        t = g.homeRecord; g.homeRecord = g.awayRecord; g.awayRecord = t;
        t = g.homeLogo; g.homeLogo = g.awayLogo; g.awayLogo = t;
        t = g.homeId; g.homeId = g.awayId; g.awayId = t;
        List<String> x = new ArrayList<>(g.homeGoals);
        g.homeGoals.clear();
        g.homeGoals.addAll(g.awayGoals);
        g.awayGoals.clear();
        g.awayGoals.addAll(x);
        int r = g.homeReds;
        g.homeReds = g.awayReds;
        g.awayReds = r;
    }

    private static final long KEEP_MS = 90_000;
    private static final Map<Integer, List<Game>> cached = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<Integer, Long> cachedAt = new java.util.concurrent.ConcurrentHashMap<>();
    /** One lock a day: Tomorrow no longer waits behind Today (the owner, 2026-12-20: Sports slow to load). */
    private static final Map<Integer, Object> locks = new java.util.concurrent.ConcurrentHashMap<>();
    /** Where ESPN's last answers are kept, so Sports opens with them at once and is then brought up to date. */
    static volatile java.io.File diskDir;

    /** For the owner's order of competitions. */
    private static volatile Context app;

    static void keepOn(Context c) {
        app = c.getApplicationContext();
        if (diskDir == null) diskDir = new java.io.File(c.getApplicationContext().getCacheDir(), "espn");
    }

    private static String dateOf(int offset) {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.add(java.util.Calendar.DAY_OF_YEAR, offset);
        return new java.text.SimpleDateFormat("yyyyMMdd", Locale.US).format(cal.getTime());
    }

    private static java.io.File fileOf(League l, String date) {
        java.io.File d = diskDir;
        return d == null ? null : new java.io.File(new java.io.File(d, date), l.path.replace('/', '_') + ".json");
    }

    private static void save(League l, String date, String body) {
        java.io.File f = fileOf(l, date);
        if (f == null) return;
        try {
            f.getParentFile().mkdirs();
            java.io.File tmp = new java.io.File(f.getPath() + ".part");
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(tmp)) {
                o.write(body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            if (!tmp.renameTo(f)) tmp.delete();
        } catch (IOException | RuntimeException ignored) {
        }
    }

    /** Days kept on disk older than three days go. */
    private static void prune() {
        java.io.File d = diskDir;
        java.io.File[] days = d == null ? null : d.listFiles();
        if (days == null) return;
        String oldest = dateOf(-3);
        for (java.io.File day : days) {
            if (day.getName().compareTo(oldest) >= 0) continue;
            java.io.File[] in = day.listFiles();
            if (in != null) for (java.io.File f : in) f.delete();
            day.delete();
        }
    }

    /**
     * The games of a day at once, without asking ESPN: the copy in memory, else the one kept on disk from last
     * time (any age); null when there is none. Off the main thread.
     */
    /** The day's games already in memory, or null: no disk, no network, so the main thread may ask. */
    /**
     * A game still "to come" hours after its start: ESPN stopped following it (a friendly: Tijuana v Puebla, 1 pm, said
     * "Scheduled" at 8 pm, the owner, 2026-12-28). It isn't shown. One ESPN calls delayed stays, and tennis, golf and
     * the like longer, whose times are only a guess. Pure, for tests.
     */
    static boolean lost(Game g, long now) {
        if (!g.state.equals("pre") || g.startMs <= 0 || g.clock.toLowerCase(Locale.ROOT).contains("delay")) return false;
        boolean clocked = g.sport.equals("Soccer") || g.sport.equals("Basketball") || g.sport.equals("Hockey") || g.sport.equals("Football");
        return now - g.startMs > (clocked ? 3 : 10) * 3_600_000L;
    }

    static List<Game> inMemory(int offset) {
        return cached.get(offset);
    }

    static List<Game> kept(int offset) {
        List<Game> mem = cached.get(offset);
        if (mem != null) return mem;
        String date = dateOf(offset);
        List<Game> all = new ArrayList<>();
        boolean any = false;
        // four at a time: one after another, over a hundred of them held "Loading" up (the owner, 2026-12-28)
        ExecutorService pool = Compat.pool("sports-kept", 4);
        List<Future<List<Game>>> reads = new ArrayList<>();
        for (final League l : LEAGUES) {
            final java.io.File f = fileOf(l, date);
            if (f != null) reads.add(pool.submit(() -> {
                if (!f.isFile()) return null;
                byte[] b = new byte[(int) f.length()];
                try (java.io.DataInputStream in = new java.io.DataInputStream(new java.io.FileInputStream(f))) {
                    in.readFully(b);
                }
                return parse(l, new String(b, java.nio.charset.StandardCharsets.UTF_8));
            }));
        }
        for (Future<List<Game>> r : reads) {
            try {
                List<Game> got = r.get();
                if (got == null) continue;
                all.addAll(got);
                any = true;
            } catch (java.util.concurrent.ExecutionException ignored) {
                // that one comes from ESPN
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        pool.shutdownNow();
        if (!any) return null;
        List<Game> out = tidy(all, offset);
        // shown now; ESPN is still asked (no time set)
        if (!cached.containsKey(offset)) cached.put(offset, out);
        if (offset == 0 && lastToday == null) lastToday = out;
        return out;
    }

    /** The days either side of [offset] asked in the background, so Yesterday and Tomorrow open at once. */
    static void warmAround(final int offset) {
        new SafeThread(() -> {
            for (int d : new int[]{offset + 1, offset - 1}) {
                Long at = cachedAt.get(d);
                if (at != null && System.currentTimeMillis() - at < KEEP_MS) continue;
                try {
                    day(d);
                } catch (RuntimeException ignored) {
                }
            }
        }, "sports-warm").start();
    }

    /** Asked again next time (the refresh button). */
    static synchronized void forget(int offset) {
        cachedAt.remove(offset);
    }

    /** Today's games: what home's Sports tab shows. On the main thread, the copy at hand: it never waits on ESPN. */
    static List<Game> today() {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            List<Game> l = lastToday;
            return l == null ? new ArrayList<>() : new ArrayList<>(l);
        }
        return day(0);
    }

    /** Today's games as last read, for the main thread (written under the lock, read without it). */
    private static volatile List<Game> lastToday;

    /** Why the last day asked came back with nothing at all, in plain words; null when it answered. */
    static volatile String trouble;

    /** What a failed request was, in plain words: never its address. */
    private static String why(Throwable e) {
        Throwable t = e instanceof java.util.concurrent.ExecutionException && e.getCause() != null ? e.getCause() : e;
        if (t instanceof PlayNet.Failed && t.getMessage() != null && t.getMessage().startsWith("HTTP ")) {
            String code = t.getMessage().substring(5).trim();
            if (code.equals("403")) return "ESPN refused the connection (403)";
            if (code.equals("429")) return "ESPN says too many requests (429)";
            return "ESPN answered " + code;
        }
        if (t instanceof java.net.SocketTimeoutException) return "ESPN took too long to answer";
        if (t instanceof java.net.UnknownHostException) return "ESPN's address couldn't be found";
        if (t instanceof javax.net.ssl.SSLException) return "the secure connection to ESPN failed";
        if (t instanceof java.net.ConnectException) return "ESPN couldn't be reached";
        if (t instanceof IOException) return "the connection to ESPN dropped";
        return "ESPN's answer couldn't be read";
    }

    /**
     * The games of a day ({@code offset} days from today, in the TV's time zone), every league
     * asked at once, at most a minute and a half old: live first, then by start, finished last.
     */
    static List<Game> day(int offset) {
        return day(offset, null);
    }

    /** The first games of a day that had none to show, while the rest are read. */
    interface Part {
        void on(List<Game> some);
    }

    /** The days being read now: a page looks more often then. */
    private static final Set<Integer> reading = java.util.concurrent.ConcurrentHashMap.newKeySet();

    static boolean reading(int offset) {
        return reading.contains(offset);
    }

    /** {@code fresh} put into the same objects of {@code had}, which the pages hold. On the main thread. */
    private static void into(List<Game> had, List<Game> fresh) {
        Map<String, Game> by = new HashMap<>();
        for (Game g : fresh) by.put(g.id, g);
        for (Game g : had) {
            Game n = by.get(g.id);
            if (n != null) g.take(n);
        }
    }

    private static List<League> order(List<Game> had, long now) {
        Context c = app;
        List<String> mine = c == null ? new ArrayList<>() : leaguesInOrder(c);
        Set<String> off = c == null ? new java.util.HashSet<>() : Prefs.of(c).getStringSet(SportsPage.OFF_LEAGUES, new java.util.HashSet<>());
        return inTurn(java.util.Arrays.asList(LEAGUES), had, mine, off, now);
    }

    /**
     * Which competition is asked first: those with a game on, then those with one that day (as last seen), then the
     * rest; each by the owner's order. The ones he switched off go last. Pure, for tests.
     */
    static List<League> inTurn(List<League> all, List<Game> had, List<String> mine, Set<String> off, long now) {
        final Set<String> live = leaguesOn(had, null, now), some = Scores.leagues(had == null ? new ArrayList<>() : had);
        final Map<String, Integer> rank = new HashMap<>();
        for (int i = 0; i < mine.size(); i++) if (!rank.containsKey(mine.get(i))) rank.put(mine.get(i), i);
        final Map<League, Integer> at = new java.util.IdentityHashMap<>();
        for (League l : all) {
            int r = rank.containsKey(l.name) ? rank.get(l.name) : 9_999;
            at.put(l, (off.contains(l.name) ? 3 : live.contains(l.name) ? 0 : some.contains(l.name) ? 1 : 2) * 10_000 + r);
        }
        List<League> out = new ArrayList<>(all);
        Collections.sort(out, (a, b) -> Integer.compare(at.get(a), at.get(b)));
        return out;
    }

    static List<Game> day(int offset, Part part) {
        Object lock = locks.get(offset);
        if (lock == null) {
            locks.putIfAbsent(offset, new Object());
            lock = locks.get(offset);
        }
        synchronized (lock) {
            return dayNow(offset, part);
        }
    }

    /** That competition's games of the same day, as they were. */
    private static void stay(List<Game> had, String league, long about, List<Game> into) {
        if (had != null) for (Game g : had) if (g.league.equals(league) && Math.abs(g.startMs - about) < 30 * 3_600_000L) into.add(g);
    }

    private static List<Game> dayNow(int offset, Part part) {
        long now = System.currentTimeMillis();
        Long at = cachedAt.get(offset);
        if (at != null && now - at < KEEP_MS) return cached.get(offset);
        final String date = dateOf(offset);
        if (offset == 0) prune();
        // a competition that doesn't answer keeps the games it had: with the page reading by itself they'd go in
        // front of the owner's eyes
        final List<Game> had = cached.get(offset);
        final boolean empty = had == null || had.isEmpty();
        final List<League> asked = order(had, now);
        // 24 at a time, those with a game on first; each answer shown as it comes, the slowest holding none (the
        // owner, 2026-12-26: the scores slow to load)
        ExecutorService pool = Compat.pool("sports", 24);
        java.util.concurrent.ExecutorCompletionService<List<Game>> line = new java.util.concurrent.ExecutorCompletionService<>(pool);
        Map<Future<List<Game>>, League> whose = new java.util.IdentityHashMap<>();
        for (League l : asked) whose.put(line.submit(() -> league(l, date)), l);
        List<Game> all = new ArrayList<>();
        int answered = 0, slow = 0;
        String first = null;
        long end = android.os.SystemClock.elapsedRealtime() + 15_000, told = 0;
        reading.add(offset);
        try {
            while (!whose.isEmpty()) {
                long wait = end - android.os.SystemClock.elapsedRealtime();
                Future<List<Game>> f = wait <= 0 ? null : line.poll(wait, TimeUnit.MILLISECONDS);
                if (f == null) break;
                League l = whose.remove(f);
                try {
                    final List<Game> got = f.get();
                    all.addAll(got);
                    answered++;
                    if (!empty) {
                        if (!got.isEmpty()) new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> into(had, got));
                        continue;
                    }
                    // nothing was there to show: the first ones in, then more every little while
                    long at2 = android.os.SystemClock.elapsedRealtime();
                    if (all.isEmpty() || answered < 6 || at2 - told < 700) continue;
                    List<Game> some = tidy(all, offset);
                    if (some.isEmpty()) continue;
                    cached.put(offset, some);
                    if (offset == 0) lastToday = some;
                    if (told == 0 && part != null) part.on(some);
                    told = at2;
                } catch (Exception e) {
                    if (l != null) stay(had, l.name, now + offset * 86_400_000L, all);
                    if (first == null) first = why(e);
                }
            }
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        } finally {
            reading.remove(offset);
        }
        for (League l : whose.values()) {
            slow++;
            stay(had, l.name, now + offset * 86_400_000L, all);
        }
        pool.shutdownNow();
        if (answered == 0) {
            // nothing answered: the games kept stay (none shown is worse than a minute old), asked again next time
            trouble = first != null ? first : slow > 0 ? "ESPN took too long to answer" : "ESPN didn't answer";
            Trouble.note("SPORTS", "no competition answered: " + trouble + " (" + LEAGUES.length + " asked, " + slow + " too slow)");
            List<Game> kept = cached.get(offset);
            if (kept == null) {
                kept = new ArrayList<>();
                cached.put(offset, kept);
            }
            // a minute before ESPN is asked again: each caller waiting 25 s in turn held up the rest (owner, 2026-12-02)
            cachedAt.put(offset, now - KEEP_MS + 60_000);
            return kept;
        }
        trouble = null;
        if (answered < LEAGUES.length / 2) Trouble.note("SPORTS", answered + " of " + LEAGUES.length + " competitions answered" + (first != null ? "; " + first : ""));
        List<Game> out = tidy(all, offset);
        cached.put(offset, out);
        cachedAt.put(offset, now);
        if (offset == 0) lastToday = out;
        return out;
    }

    // ---- the scores by themselves (Scores) ---------------------------------------------------------

    /** When a day was last read whole; 0 when it wasn't. */
    static long readAt(int offset) {
        Long at = cachedAt.get(offset);
        return at == null ? 0 : at;
    }

    /** On now, or due to have begun (ESPN says so a little late); one hours late isn't waited for. Pure, for tests. */
    static boolean on(Game g, long now) {
        return g != null && (g.live() || g.state.equals("pre") && g.startMs > 0 && g.startMs <= now && now - g.startMs < 6 * 3_600_000L);
    }

    /** The competitions with a game on, of [only] when given. Pure, for tests. */
    static Set<String> leaguesOn(List<Game> games, Set<String> only, long now) {
        Set<String> out = new LinkedHashSet<>();
        if (games != null) for (Game g : games) if ((only == null || only.contains(g.league)) && on(g, now)) out.add(g.league);
        return out;
    }

    /** The free feed allows few questions a minute: once in two. */
    private static volatile long freeAt;

    /**
     * Those competitions' games as they stand now, nothing else asked; one that fails is left as it was. [also] is
     * looked for on the day before too (it began before midnight). Off the main thread.
     */
    static void read(Set<String> leagues, int offset, Game also, boolean quick, Part part) {
        List<java.util.concurrent.Callable<List<Game>>> jobs = new ArrayList<>();
        final String date = dateOf(offset), before = dateOf(offset - 1);
        long now = System.currentTimeMillis();
        boolean free = Scores.due(freeAt, now, 120_000);
        for (final League l : LEAGUES) {
            if (!leagues.contains(l.name)) continue;
            if (TsdbScores.is(l.path)) {
                if (!free) continue;
                freeAt = now;
            }
            jobs.add(() -> board(l, date));
            if (also != null && also.league.equals(l.name) && !new java.text.SimpleDateFormat("yyyyMMdd", Locale.US).format(new java.util.Date(also.startMs)).equals(date))
                jobs.add(() -> board(l, before));
        }
        if (jobs.isEmpty()) return;
        // few at a time while a picture previews; else more, and not at the back of the TV's queue
        ExecutorService pool = quick ? Compat.pool("scores-read", 6) : Compat.background("scores-read", 3, android.os.Process.THREAD_PRIORITY_BACKGROUND);
        java.util.concurrent.ExecutorCompletionService<List<Game>> line = new java.util.concurrent.ExecutorCompletionService<>(pool);
        for (java.util.concurrent.Callable<List<Game>> j : jobs) line.submit(j);
        long end = android.os.SystemClock.elapsedRealtime() + 20_000;
        try {
            for (int i = 0; i < jobs.size(); i++) {
                Future<List<Game>> f = line.poll(Math.max(0, end - android.os.SystemClock.elapsedRealtime()), TimeUnit.MILLISECONDS);
                if (f == null) break;
                try {
                    List<Game> got = f.get();
                    if (!got.isEmpty()) part.on(got);
                } catch (java.util.concurrent.ExecutionException ignored) {
                    // that one stays as it was till the next time
                }
            }
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        pool.shutdownNow();
    }

    /** One competition's day, read and not kept on the TV's disk (every half minute would wear it). */
    private static List<Game> board(League l, String date) throws IOException, JSONException {
        return parse(l, TsdbScores.is(l.path) ? TsdbScores.board(l.path, date) : PlayNet.text(address(l, date), 8 << 20));
    }

    /** Games read lately that no day in memory has, by id (a page opened from somewhere else). */
    private static final Map<String, Game> loose = new java.util.concurrent.ConcurrentHashMap<>();

    /** A reading put into the days in memory, the same objects brought up to date. On the main thread. */
    static void keepNew(List<Game> fresh) {
        Map<String, Game> by = new HashMap<>();
        for (Game g : fresh) by.put(g.id, g);
        Set<String> found = new java.util.HashSet<>();
        for (List<Game> day : cached.values()) for (Game g : day) {
            Game n = by.get(g.id);
            if (n == null) continue;
            g.take(n);
            found.add(g.id);
        }
        // one competition at a time now: the others' stay
        if (loose.size() > 200) loose.clear();
        for (Game g : fresh) if (!found.contains(g.id)) loose.put(g.id, g);
    }

    /** That game as last read, or null: from memory. */
    static Game now(String id) {
        for (int d : new int[]{0, -1, 1}) {
            List<Game> day = cached.get(d);
            if (day != null) for (Game g : day) if (g.id.equals(id)) return g;
        }
        return loose.get(id);
    }

    /** One of each game, the finished ones of earlier days left out of today, in order. */
    private static List<Game> tidy(List<Game> all, int offset) {
        // the same game in two competitions' feeds (a cup and its league) once
        Map<String, Game> one = new LinkedHashMap<>();
        for (Game g : all) one.put(g.startMs + "|" + norm(g.home) + "|" + norm(g.away), g);
        List<Game> out = new ArrayList<>();
        // today's games all stay, finished ones too (some played today were gone: owner, 2026-11-29);
        // only a finished one from before today's midnight is left out
        java.util.Calendar mid = java.util.Calendar.getInstance();
        mid.set(java.util.Calendar.HOUR_OF_DAY, 0);
        mid.set(java.util.Calendar.MINUTE, 0);
        mid.set(java.util.Calendar.SECOND, 0);
        mid.set(java.util.Calendar.MILLISECOND, 0);
        long today = mid.getTimeInMillis();
        for (Game g : one.values()) {
            if (offset == 0 && g.state.equals("post") && g.startMs > 0 && g.startMs < today) continue;
            if (lost(g, System.currentTimeMillis())) continue;
            out.add(g);
        }
        sort(out);
        return out;
    }

    /** The sports among {@code games}, by how many games each has, most first. */
    static List<String> sportsIn(List<Game> games) {
        final Map<String, Integer> n = new LinkedHashMap<>();
        for (Game g : games) n.put(g.sport, n.containsKey(g.sport) ? n.get(g.sport) + 1 : 1);
        List<String> out = new ArrayList<>(n.keySet());
        Collections.sort(out, (a, b) -> n.get(b) - n.get(a));
        return out;
    }

    static void sort(List<Game> out) {
        Collections.sort(out, (a, b) -> {
            int ra = rank(a), rb = rank(b);
            if (ra != rb) return Integer.compare(ra, rb);
            return ra == 2 ? Long.compare(b.startMs, a.startMs) : Long.compare(a.startMs, b.startMs);
        });
    }

    private static int rank(Game g) {
        return g.live() ? 0 : g.state.equals("pre") ? 1 : 2;
    }

    /** A competition's games over the next two weeks, one ask (a game page's next games). Off the main thread. */
    static List<Game> ahead(String leagueName) {
        for (League l : LEAGUES) {
            if (!l.name.equals(leagueName)) continue;
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyyMMdd", Locale.US);
            java.util.Calendar cal = java.util.Calendar.getInstance();
            String from = f.format(cal.getTime());
            cal.add(java.util.Calendar.DAY_OF_YEAR, 14);
            try {
                return league(l, from + "-" + f.format(cal.getTime()));
            } catch (IOException | RuntimeException e) {
                return new ArrayList<>();
            }
        }
        return new ArrayList<>();
    }

    private static String address(League l, String date) {
        return "https://site.api.espn.com/apis/site/v2/sports/" + l.path + "/scoreboard?limit=300&dates=" + date;
    }

    private static List<Game> league(League l, String date) throws IOException {
        String url = address(l, date);
        try {
            // a competition ESPN does not carry: TheSportsDB's, in ESPN's shape (the owner, 2026-12-23)
            String body = TsdbScores.is(l.path) ? TsdbScores.board(l.path, date) : PlayNet.text(url, 8 << 20);
            List<Game> got = parse(l, body);
            save(l, date, body);
            return got;
        } catch (JSONException e) {
            return new ArrayList<>();
        }
    }

    /** A game's highlight videos from ESPN's scoreboard: played in Lumen's player, not YouTube (owner, 2026-12-01). */
    private static void clips(JSONArray hs, Game g) {
        for (int k = 0; hs != null && k < hs.length() && g.clips.size() < 12; k++) {
            JSONObject v = hs.optJSONObject(k);
            JSONObject links = v != null ? v.optJSONObject("links") : null;
            JSONObject src = links != null ? links.optJSONObject("source") : null;
            if (src == null) continue;
            String url = "";
            JSONObject hd = src.optJSONObject("HD");
            if (hd != null) url = hd.optString("href", "");
            if (url.isEmpty()) url = src.optString("href", "");
            JSONObject hls = src.optJSONObject("HLS");
            if (url.isEmpty() && hls != null) url = hls.optString("href", hls.optJSONObject("HD") != null ? hls.optJSONObject("HD").optString("href", "") : "");
            if (!url.startsWith("http")) continue;
            g.clips.add(new String[]{v.optString("headline", ""), v.optString("thumbnail", ""), url});
        }
    }

    /** One scoreboard reply as games: team games only (two sides). Pure, for tests. */
    static List<Game> parse(League l, String body) throws JSONException {
        List<Game> out = new ArrayList<>();
        JSONObject root = new JSONObject(body);
        // the league's own badge, for its row among the competitions
        JSONArray ls = root.optJSONArray("leagues");
        JSONObject lg = ls != null ? ls.optJSONObject(0) : null;
        JSONArray logos = lg != null ? lg.optJSONArray("logos") : null;
        String badge = logos != null && logos.optJSONObject(0) != null ? logos.optJSONObject(0).optString("href", "") : "";
        // the badge made for dark backgrounds when there is one, as the phone's (the owner, 2026-12-21: the
        // Premier League's dark badge vanished on the black)
        for (int i = 0; logos != null && i < logos.length(); i++) {
            JSONObject x = logos.optJSONObject(i);
            JSONArray rel = x != null ? x.optJSONArray("rel") : null;
            if (rel != null && rel.toString().contains("\"dark\"") && !x.optString("href", "").isEmpty()) badge = x.optString("href", "");
        }
        if (!badge.isEmpty()) LEAGUE_LOGOS.put(l.name, withSmall(badge));
        JSONArray events = root.optJSONArray("events");
        for (int i = 0; events != null && i < events.length(); i++) {
            JSONObject e = events.optJSONObject(i);
            if (e == null) continue;
            // a tennis draw keeps its matches in groupings; everything else in competitions
            List<JSONObject> all = new ArrayList<>();
            JSONArray groups = e.optJSONArray("groupings");
            for (int k = 0; groups != null && k < groups.length(); k++) {
                JSONArray gc = groups.optJSONObject(k) != null ? groups.optJSONObject(k).optJSONArray("competitions") : null;
                for (int m = 0; gc != null && m < gc.length(); m++) if (gc.optJSONObject(m) != null) all.add(gc.optJSONObject(m));
            }
            JSONArray comps0 = e.optJSONArray("competitions");
            for (int k = 0; comps0 != null && k < comps0.length(); k++) if (comps0.optJSONObject(k) != null) all.add(comps0.optJSONObject(k));
            for (JSONObject c : all) {
                JSONArray sides = c.optJSONArray("competitors");
                if (sides == null || sides.length() < 2) continue;
                // a field (a golf week, a race): one card for the event, its name and the league
                boolean field = sides.length() != 2;
                JSONObject h = field ? new JSONObject() : side(sides, "home", 0), a = field ? new JSONObject() : side(sides, "away", 1);
                Game g = new Game();
                g.id = l.name + ":" + c.optString("id", e.optString("id"));
                g.league = l.name;
                g.sport = l.sport;
                g.home = field ? l.name : name(h);
                g.away = field ? e.optString("name", e.optString("shortName", "")) : name(a);
                g.homeShort = shortName(h);
                g.awayShort = shortName(a);
                g.homeScore = score(h);
                g.awayScore = score(a);
                g.homeId = h.optJSONObject("team") != null ? h.optJSONObject("team").optString("id", "") : "";
                g.awayId = a.optJSONObject("team") != null ? a.optJSONObject("team").optString("id", "") : "";
                g.homeColor = color(h);
                g.awayColor = color(a);
                g.homeRecord = record(h);
                g.awayRecord = record(a);
                g.homeLogo = logo(h);
                g.awayLogo = logo(a);
                JSONObject status = c.optJSONObject("status");
                if (status == null) status = e.optJSONObject("status");
                JSONObject type = status != null ? status.optJSONObject("type") : null;
                g.state = type != null ? type.optString("state", "pre") : "pre";
                // a game put off or called off is not on the boards (the owner, 2026-12-22: a postponed one showed)
                if (type != null && type.optString("name", "").toUpperCase(java.util.Locale.ROOT).matches(".*(POSTPONED|CANCEL).*")) continue;
                clips(c.optJSONArray("highlights"), g);
                if (g.clips.isEmpty()) clips(e.optJSONArray("highlights"), g);
                // a game not begun has no score: blank, not "0 – 0" (read as a draw: owner, 2026-11-29)
                if (g.state.equals("pre")) {
                    g.homeScore = "";
                    g.awayScore = "";
                }
                g.clock = type != null ? type.optString("shortDetail", "") : "";
                g.startMs = time(c.optString("date", e.optString("date")));
                Set<String> nets = new LinkedHashSet<>();
                JSONArray bs = c.optJSONArray("broadcasts");
                for (int k = 0; bs != null && k < bs.length(); k++) {
                    JSONArray names = bs.optJSONObject(k) != null ? bs.optJSONObject(k).optJSONArray("names") : null;
                    for (int m = 0; names != null && m < names.length(); m++) nets.add(names.optString(m));
                }
                JSONArray geo = c.optJSONArray("geoBroadcasts");
                for (int k = 0; geo != null && k < geo.length(); k++) {
                    JSONObject media = geo.optJSONObject(k) != null ? geo.optJSONObject(k).optJSONObject("media") : null;
                    if (media != null && !media.optString("shortName").isEmpty()) nets.add(media.optString("shortName"));
                }
                g.networks.addAll(nets);
                // the goals: ESPN's scoring plays, each to its side
                JSONArray det = c.optJSONArray("details");
                String hid = h.optJSONObject("team") != null ? h.optJSONObject("team").optString("id") : "";
                for (int k = 0; det != null && k < det.length(); k++) {
                    JSONObject d = det.optJSONObject(k);
                    if (d != null && d.optBoolean("redCard", false)) {
                        String rt = d.optJSONObject("team") != null ? d.optJSONObject("team").optString("id") : "";
                        if (rt.equals(hid)) g.homeReds++;
                        else if (!rt.isEmpty()) g.awayReds++;
                    }
                    if (d == null || !d.optBoolean("scoringPlay", false)) continue;
                    JSONArray who = d.optJSONArray("athletesInvolved");
                    JSONObject p0 = who != null ? who.optJSONObject(0) : null;
                    String name = p0 == null ? "" : p0.optString("shortName", p0.optString("displayName", ""));
                    if (name.isEmpty()) continue;
                    String at = d.optJSONObject("clock") != null ? d.optJSONObject("clock").optString("displayValue", "") : "";
                    String mark = d.optBoolean("ownGoal", false) ? " (OG)" : d.optBoolean("penaltyKick", false) ? " (P)" : "";
                    String line = name + (at.isEmpty() ? "" : " " + at) + mark;
                    String tid = d.optJSONObject("team") != null ? d.optJSONObject("team").optString("id") : "";
                    (tid.equals(hid) ? g.homeGoals : g.awayGoals).add(line);
                }
                // soccer as it's said there: the home side first (ESPN lists the away side first)
                if (l.sport.equals("Soccer")) homeFirst(g);
                if (!g.home.isEmpty() && !g.away.isEmpty()) out.add(g);
            }
        }
        return out;
    }

    /** A side's score: a scoreboard gives "2", a team's schedule {value, displayValue: "2"}. */
    private static String score(JSONObject side) {
        JSONObject o = side.optJSONObject("score");
        if (o != null) return o.optString("displayValue", o.optString("value", ""));
        return side.optString("score", "");
    }

    private static JSONObject side(JSONArray sides, String where, int fallback) {
        for (int i = 0; i < sides.length(); i++) {
            JSONObject s = sides.optJSONObject(i);
            if (s != null && where.equals(s.optString("homeAway"))) return s;
        }
        JSONObject s = sides.optJSONObject(fallback);
        return s != null ? s : new JSONObject();
    }

    private static String name(JSONObject side) {
        JSONObject t = side.optJSONObject("team");
        if (t != null) return t.optString("displayName", t.optString("name", ""));
        JSONObject a = side.optJSONObject("athlete");
        return a != null ? a.optString("displayName", "") : "";
    }

    private static String shortName(JSONObject side) {
        JSONObject t = side.optJSONObject("team");
        return t != null ? t.optString("abbreviation", t.optString("shortDisplayName", "")) : "";
    }

    /** ESPN's own resizer first (a small PNG comes quicker), the full one after. */
    static String withSmall(String url) {
        String path = url.startsWith("https://a.espncdn.com/i/") ? url.substring("https://a.espncdn.com".length()) : "";
        return path.isEmpty() ? url : "https://a.espncdn.com/combiner/i?img=" + path + "&w=200&h=200 | " + url;
    }

    private static String logo(JSONObject side) {
        JSONObject t = side.optJSONObject("team");
        if (t != null) {
            if (!t.optString("logo", "").isEmpty()) return withSmall(t.optString("logo"));
            JSONArray ls = t.optJSONArray("logos");
            if (ls != null && ls.optJSONObject(0) != null) return ls.optJSONObject(0).optString("href", "");
        }
        JSONObject a = side.optJSONObject("athlete");
        JSONObject flag = a != null ? a.optJSONObject("flag") : null;
        return flag != null ? flag.optString("href", "") : "";
    }

    private static String color(JSONObject side) {
        JSONObject t = side.optJSONObject("team");
        String c = t != null ? t.optString("color", "") : "";
        return c.matches("[0-9a-fA-F]{6}") ? c : "";
    }

    /** ESPN's "2026-11-27T01:00Z" (minutes only) or with seconds. */
    static long time(String iso) {
        if (iso == null || iso.isEmpty()) return 0;
        String[] fmts = {"yyyy-MM-dd'T'HH:mm'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'"};
        for (String f : fmts) {
            try {
                java.text.SimpleDateFormat d = new java.text.SimpleDateFormat(f, Locale.US);
                d.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
                d.setLenient(false);
                return d.parse(iso).getTime();
            } catch (java.text.ParseException ignored) {
            }
        }
        return 0;
    }

    // ---- which of your channels carry it ---------------------------------------------------

    /** Channel names a network goes by (normalized), from Vesper's networks list, with Spanish-language ones added. */
    private static final Map<String, String[]> ALIASES = new HashMap<>();

    static {
        String[][] a = {
                {"espn", "espn", "espn hd", "espn usa"}, {"espn2", "espn2", "espn 2"}, {"espnu", "espnu", "espn u"},
                {"espnews", "espnews", "espn news"}, {"espn deportes", "espn deportes"},
                {"abc", "abc", "abc east", "abc west"}, {"nbc", "nbc", "nbc east", "nbc west"}, {"cbs", "cbs", "cbs east", "cbs west"},
                {"fox", "fox", "fox east", "fox west"}, {"fs1", "fs1", "fox sports 1", "fox sports one"}, {"fs2", "fs2", "fox sports 2"},
                {"fox deportes", "fox deportes"}, {"tnt", "tnt", "tnt east", "tnt west", "tnt usa"}, {"tbs", "tbs", "tbs east"},
                {"trutv", "trutv", "tru tv"}, {"usa net", "usa network"}, {"nba tv", "nba tv", "nbatv"},
                {"nfl net", "nfl network"}, {"nfl network", "nfl network"}, {"mlb net", "mlb network"}, {"mlb network", "mlb network"},
                {"nhl network", "nhl network"}, {"peacock", "peacock"}, {"prime video", "prime video", "amazon prime"},
                {"cbssn", "cbs sports network", "cbssn"}, {"cbs sports network", "cbs sports network", "cbssn"},
                {"sec network", "sec network"}, {"acc network", "acc network"}, {"big ten network", "big ten network", "btn"},
                {"btn", "big ten network", "btn"}, {"univision", "univision"}, {"unimas", "unimas"}, {"tudn", "tudn"},
                {"telemundo", "telemundo"}, {"universo", "universo"}, {"galavision", "galavision"},
                {"tv azteca", "azteca 7", "azteca deportes"}, {"azteca 7", "azteca 7"}, {"canal 5", "canal 5"},
                {"vix", "vix"}, {"paramount", "paramount"}, {"dazn", "dazn"}, {"apple tv", "apple tv", "mls season pass"},
        };
        for (String[] row : a) {
            String[] names = new String[row.length - 1];
            System.arraycopy(row, 1, names, 0, names.length);
            ALIASES.put(row[0], names);
        }
    }

    /** Lower case, no accents, letters and digits only, single spaces. */
    /**
     * One pass over the characters, no regular expressions: called for every channel of a list
     * that can hold 100,000 (a regex per call there kept the remote waiting past Android's limit).
     * Accented Latin letters lose their accent; anything else not a letter or digit is a space.
     */
    static String norm(String s) {
        if (s == null || s.isEmpty()) return "";
        StringBuilder b = new StringBuilder(s.length());
        boolean space = true;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 'A' && c <= 'Z') c = (char) (c + 32);
            else if (c >= 0xC0) c = plain(c);
            if (c >= 'a' && c <= 'z' || c >= '0' && c <= '9') {
                b.append(c);
                space = false;
            } else if (!space) {
                b.append(' ');
                space = true;
            }
        }
        int n = b.length();
        if (n > 0 && b.charAt(n - 1) == ' ') b.setLength(n - 1);
        return b.toString();
    }

    private static final String ACCENTED = "àáâãäåāăąçćčďèéêëēęěìíîïīñńňòóôõöøōŕřśšťùúûüūůýÿźżž";
    private static final String PLAIN = "aaaaaaaaacccdeeeeeeeiiiiinnnooooooorrsstuuuuuuyyzzz";

    private static char plain(char c) {
        char l = Character.toLowerCase(c);
        int k = ACCENTED.indexOf(l);
        if (k >= 0) return PLAIN.charAt(k);
        if (l == 'ß') return 's';
        return l >= 'a' && l <= 'z' ? l : ' ';
    }

    private static final java.util.Set<String> REGIONS = new java.util.HashSet<>(java.util.Arrays.asList(
            "us", "usa", "mx", "es", "latam", "lat", "ca", "uk", "ar", "co", "cl"));
    private static final java.util.Set<String> TAGS = new java.util.HashSet<>(java.util.Arrays.asList(
            "hd", "fhd", "uhd", "sd", "4k", "hevc", "h265", "backup", "east", "720p", "1080p", "60fps", "vip"));

    /** A channel name without the tags lists add: "US: ESPN FHD" → "espn". */
    static String channelWords(String name) {
        String[] w = norm(name).split(" ");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < w.length; i++) {
            if (w[i].isEmpty() || i == 0 && w.length > 1 && REGIONS.contains(w[i]) || TAGS.contains(w[i])) continue;
            if (b.length() > 0) b.append(' ');
            b.append(w[i]);
        }
        return b.toString();
    }

    /** A channel's names as matching reads them, worked out once per channel and kept on it. */
    private static String[] names(M3u.Channel c) {
        String[] n = c.matchNames;
        if (n == null) {
            n = new String[]{norm(c.name), channelWords(c.name), norm(c.group)};
            c.matchNames = n;
        }
        return n;
    }

    /** {@code needle} as whole words in {@code hay} (both normalized). */
    /** A listing for another kind of game: a youth or women's side when the league isn't one. */
    private static boolean wrongKind(String title, String league) {
        for (String w : new String[]{"u17", "u18", "u19", "u20", "u21", "u23", "sub 20", "sub 17", "women", "womens", "femenil", "femenino", "feminine"}) {
            if (words(title, w) && !words(league, w)) return true;
        }
        return false;
    }

    /** A channel whose name says sport (ESPN, TUDN, Sky Sports, beIN…). */
    private static boolean sporty(String channelWords) {
        for (String w : new String[]{"sport", "sports", "deportes", "espn", "tudn", "bein", "dazn", "tsn", "fox", "tnt", "sky", "eurosport", "arena", "premier", "liga", "futbol", "football", "golf", "nba", "nfl", "nhl", "mlb"}) {
            if (words(channelWords, w)) return true;
        }
        return false;
    }

    private static boolean words(String hay, String needle) {
        if (needle.isEmpty() || hay.length() < needle.length()) return false;
        for (int at = hay.indexOf(needle); at >= 0; at = hay.indexOf(needle, at + 1)) {
            int end = at + needle.length();
            if ((at == 0 || hay.charAt(at - 1) == ' ') && (end == hay.length() || hay.charAt(end) == ' ')) return true;
        }
        return false;
    }

    /**
     * The channels that most likely carry {@code g}, best first: a channel named for the game (both
     * teams, or one team with the league), then the networks the scoreboard lists.
     */
    static List<M3u.Channel> channelsFor(Game g, List<M3u.Channel> all) {
        final Map<M3u.Channel, Integer> score = scores(g, all);
        List<M3u.Channel> out = new ArrayList<>(score.keySet());
        Collections.sort(out, (x, y) -> score.get(y) - score.get(x));
        return out.size() > MAX_FOUND ? new ArrayList<>(out.subList(0, MAX_FOUND)) : out;
    }

    /** The owner's channels of one network ("Peacock", "TNT Sports"), its own name first, then its numbered ones. */
    static List<M3u.Channel> onNetwork(String network, List<M3u.Channel> all) {
        List<String> nets = new ArrayList<>();
        String k = norm(network);
        String[] names = ALIASES.get(k);
        if (names != null) Collections.addAll(nets, names);
        else nets.add(k);
        List<M3u.Channel> exact = new ArrayList<>(), near = new ArrayList<>();
        for (M3u.Channel c : all) {
            String cw = names(c)[1];
            for (String n : nets) {
                if (cw.equals(n)) {
                    exact.add(c);
                    break;
                }
                if (sameNetwork(cw, n)) {
                    near.add(c);
                    break;
                }
            }
            if (exact.size() + near.size() >= 200) break;
        }
        exact.addAll(near);
        return exact;
    }

    /** Each channel that may carry {@code g}, with how well it matched. */
    private static Map<M3u.Channel, Integer> scores(Game g, List<M3u.Channel> all) {
        List<String> nets = new ArrayList<>();
        for (String n : g.networks) {
            String k = norm(n);
            String[] names = ALIASES.get(k);
            if (names != null) Collections.addAll(nets, names);
            else nets.add(k);
        }
        String league = norm(g.league);
        final String[] usual = Usual.BY_LEAGUE.get(g.league);
        final Map<M3u.Channel, Integer> usualRank = new HashMap<>();
        // each side by every name it goes by: "Houston Dynamo FC" is also "Houston" and "Dynamo"
        final List<String> home = teamKeys(g.home, g.homeShort), away = teamKeys(g.away, g.awayShort);
        // the team's whole name only ("Rosario Central", "Boca Juniors", "Man City"): a word of it alone
        // ("Central") brought thirty Comedy Central channels (owner, 2026-11-29); a word alone counts
        // only in a match's own name with both sides ("Dortmund vs Leverkusen")
        final List<String> homeFull = fullKeys(g.home), awayFull = fullKeys(g.away);
        final Map<M3u.Channel, Integer> score = new HashMap<>();
        int sureCount = 0;
        for (M3u.Channel c : all) {
            String[] nm = names(c);
            String full = nm[0], cw = nm[1];
            int s = 0;
            boolean sure = false;
            boolean listing0 = matchup(c.name);
            boolean h = listing0 ? any(full, home) : any(full, homeFull), a = listing0 ? any(full, away) : any(full, awayFull);
            // an event channel named for a match ("Stan Sport 05: Chelsea v Spurs"): this game's only
            // (owner, 2026-11-29); one named for a team ("EPL: Arsenal"): only a team playing
            boolean listing = listing0;
            // a match named: both of this game's teams, and not another day's ("NEXT | Dortmund vs Bochum |
            // Sat 28 Nov", "Newcastle vs Leverkusen", "Dortmund vs. Inter (2026-12-09)" came up: owner, 2026-11-29)
            if (listing && !(h && a) && !pins.containsKey(c.url)) continue;
            if ((listing || h && a) && otherDay(c.name, g) && !pins.containsKey(c.url)) continue;
            if (h && a) s += 10;
            else if ((h || a) && (leagueIn(full, league) || leagueIn(nm[2], league)
                    || "Premier League".equals(g.league) && (" " + full + " ").contains(" epl "))) s += 6;
            // (a league in the channel's name alone isn't enough: a row of "Liga Argentina" channels
            // came up, none showing this game; the guide has to say so)
            boolean onNet = false;
            for (String n : nets) {
                if (cw.equals(n)) {
                    s += 5;
                    onNet = true;
                    break;
                }
                if (sameNetwork(cw, n)) {
                    s += 3;
                    onNet = true;
                    break;
                }
            }
            // the guide, as Vesper reads it: what the channel lists around the game's time
            // where this competition is usually shown in the US, Mexico and Spain (Usual): worth a
            // try, only on channels of those countries and only when nothing above found it
            // the networks' own channels play when the event feeds don't (owner, 2026-11-28): first
            // Mexico's first, then Spain's, then the US'; and after them what's named for the game
            // (ranked once all are seen: the first twelve by country order, not by where the list has them)
            if (usual != null && !Usual.offTopic(full)) {
                int r = Usual.rank(c, full, g.league, g.sport);
                if (r >= 0) usualRank.put(c, r);
            }
            // the owner's own: given this competition, or this sport
            java.util.Set<String> pin = pins.get(c.url);
            if (pin != null) {
                if (pin.contains(Pins.LEAGUE + g.league)) s += 2000;
                else if (pin.contains(Pins.SPORT + g.sport)) s += 1500;
            }
            if (g.startMs > 0) {
                int best = 0;
                for (String title : Guide.during(c, g.startMs - 15 * 60_000L, g.startMs + 3 * 3600_000L)) {
                    String t = norm(title);
                    boolean named = matchup(title);
                    boolean th = named ? any(t, home) : any(t, homeFull), ta = named ? any(t, away) : any(t, awayFull);
                    boolean tl = leagueIn(t, league);
                    // the guide naming another match, or another day's: not this game's channel
                    if (named && !(th && ta)) continue;
                    // the league alone in the guide (another of its games, its show) no longer counts
                    int x = th && ta ? 12 : (th || ta) && (tl || onNet || sporty(cw)) ? 7 : tl && onNet ? 6 : 0;
                    // the slow questions only for a listing that would count
                    if (x > best && !wrongKind(t, league) && !otherDay(title, g)) best = x;
                }
                s += best;
                if (best >= 12) sure = true;
            }
            // a sure match, as Vesper's: the channel's name has both teams ("Dortmund vs Leverkusen @ 7:20 PM
            // :Viaplay NL 18"), or a match with one of them, or the guide lists this very game: these first,
            // above the networks it's usually on (owner, 2026-11-29)
            if (h && a) sure = true;
            if (sure) {
                s += SURE;
                sureCount++;
            }
            if (s > 0 || usualRank.containsKey(c)) score.put(c, s);
        }
        // the usual networks above all but the owner's pins, strictly by country order; twelve at most
        List<Map.Entry<M3u.Channel, Integer>> u = new ArrayList<>(usualRank.entrySet());
        Collections.sort(u, (x, y) -> x.getValue() - y.getValue());
        // a few of each country's (the home country's Sky Sports in FHD, HD, SD… filled every place,
        // and Mexico's and Spain's never showed: owner, 2026-11-29)
        Map<Integer, Integer> perTier = new HashMap<>();
        int taken = 0;
        // with the game's own channels found, a few of the usual networks only, so they don't push them out
        int perCountry = sureCount >= 3 ? 3 : USUAL_PER_COUNTRY, most = sureCount >= 3 ? 12 : USUAL_MAX;
        for (int i = 0; i < u.size(); i++) {
            M3u.Channel c = u.get(i).getKey();
            int tier = u.get(i).getValue();
            int n = perTier.containsKey(tier) ? perTier.get(tier) : 0;
            Integer had = score.get(c);
            if (had != null && had >= SURE) continue;
            if (n < perCountry && taken < most) {
                perTier.put(tier, n + 1);
                taken++;
                score.put(c, (had == null ? 0 : Math.min(had, 60)) + 1000 - 40 * Math.min(tier, 20));
            } else if (had != null && had <= 0) score.remove(c);
        }
        return score;
    }

    private static final String MONTHS = "jan(?:uary)?|ene(?:ro)?|feb(?:rero|ruary)?|mar(?:ch|zo)?|apr(?:il)?|abr(?:il)?|may(?:o)?|jun(?:e|io)?|jul(?:y|io)?|aug(?:ust)?|ago(?:sto)?|sep(?:t|tember|tiembre)?|oct(?:ober|ubre)?|nov(?:ember|iembre)?|dec(?:ember)?|dic(?:iembre)?";
    private static final java.util.regex.Pattern ISO_DAY = java.util.regex.Pattern.compile("\\b(20\\d\\d)-(\\d\\d)-(\\d\\d)\\b");
    private static final java.util.regex.Pattern MONTH_DAY = java.util.regex.Pattern.compile("(?i)\\b(" + MONTHS + ")\\.?\\s+(\\d{1,2})\\b(?![:.h]\\d)");
    private static final java.util.regex.Pattern DAY_MONTH = java.util.regex.Pattern.compile("(?i)\\b(\\d{1,2})\\s+(" + MONTHS + ")\\b");

    private static int month(String m) {
        switch (m.substring(0, 3).toLowerCase(Locale.ROOT)) {
            case "jan": case "ene": return 1;
            case "feb": return 2;
            case "mar": return 3;
            case "apr": case "abr": return 4;
            case "may": return 5;
            case "jun": return 6;
            case "jul": return 7;
            case "aug": case "ago": return 8;
            case "sep": return 9;
            case "oct": return 10;
            case "nov": return 11;
            default: return 12;
        }
    }

    /**
     * A name or listing that gives a date, and not this game's ("Sat 28 Nov", "Nov 29", "2026-12-09"),
     * a day either side allowed for time zones. False when it gives none.
     */
    static boolean otherDay(String text, Game g) {
        if (g.startMs <= 0 || text == null) return false;
        java.util.List<int[]> said = new ArrayList<>();
        java.util.regex.Matcher m = ISO_DAY.matcher(text);
        while (m.find()) said.add(new int[]{Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3))});
        m = MONTH_DAY.matcher(text);
        while (m.find()) said.add(new int[]{month(m.group(1)), Integer.parseInt(m.group(2))});
        m = DAY_MONTH.matcher(text);
        while (m.find()) said.add(new int[]{month(m.group(2)), Integer.parseInt(m.group(1))});
        if (said.isEmpty()) return false;
        java.util.Calendar k = java.util.Calendar.getInstance();
        for (int d = -1; d <= 1; d++) {
            k.setTimeInMillis(g.startMs + d * 86_400_000L);
            int mo = k.get(java.util.Calendar.MONTH) + 1, day = k.get(java.util.Calendar.DAY_OF_MONTH);
            for (int[] x : said) if (x[0] == mo && x[1] == day) return false;
        }
        return true;
    }

    /** Each channel's match names worked out ahead (Settings' hourly reading, the start): a game's page then finds at once. */
    static void warm(List<M3u.Channel> all) {
        for (M3u.Channel c : all) {
            names(c);
            byName(c);
        }
    }

    /** "Arsenal vs Man City", "Chelsea v Spurs", "Flamengo x Palmeiras", "Lakers @ Celtics": a match named. */
    private static final java.util.regex.Pattern MATCHUP = java.util.regex.Pattern.compile("(?i)(\\bvs\\.?(\\s|$)|\\sv\\.?\\s|\\s@\\s|\\s[x]\\s)");

    /** Whether {@code t} names a match; the expression only for one with a word beginning as it needs (most have none). */
    private static boolean matchup(String t) {
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c != 'v' && c != 'V' && c != 'x' && c != 'X' && c != '@') continue;
            char p = i == 0 ? ' ' : t.charAt(i - 1);
            if (p >= 'a' && p <= 'z' || p >= 'A' && p <= 'Z' || p >= '0' && p <= '9') continue;
            return MATCHUP.matcher(t).find();
        }
        return false;
    }

    /** How many channels a game is offered on at most. 10 points: its own channel; 6: a team and the league; 5 / 3: a network. */
    private static final int MAX_FOUND = 60;
    /** Added to a sure match: above the usual networks (1000 less their tier), below the owner's pins (1500, 2000). */
    private static final int SURE = 1100;

    /** The channels for {@code g} in groups of one channel's versions ("ESPN FHD", "ESPN HD"), best first. */
    static final class Feed {
        final String name, country;
        final int score;
        /** The versions, by their quality word ("FHD", "HD", "RAW"; "" for one with none). */
        final Map<String, M3u.Channel> versions = new LinkedHashMap<>();

        /** The feed as Move and Remove know it (its first version's key). */
        String key() {
            return versions.isEmpty() ? name : versions.values().iterator().next().url;
        }

        /** Its keys for the saved order: its first version's address and its exact name. */
        List<String> keys() {
            List<String> k = new ArrayList<>();
            if (!versions.isEmpty()) {
                M3u.Channel c = versions.values().iterator().next();
                k.add(c.url);
                k.add(byName(c));
                String ck = byCard(c);
                if (ck != null) k.add(ck);
            }
            return k;
        }

        /** Where the owner put it: the place of whichever of its versions the saved order names first; -1 if none. */
        int rankIn(List<String> order) {
            int best = -1;
            for (M3u.Channel c : versions.values()) {
                int i = order.indexOf(c.url);
                if (i < 0) i = order.indexOf(byName(c));
                if (i < 0) {
                    String k = byCard(c);
                    if (k != null) i = order.indexOf(k);
                }
                if (i >= 0 && (best < 0 || i < best)) best = i;
            }
            return best;
        }

        Feed(String name, String country, int score) {
            this.name = name;
            this.country = country;
            this.score = score;
        }
    }

    private static final java.util.List<String> QUALITY = java.util.Arrays.asList(
            "8k", "4k", "uhd", "fhd", "hd", "sd", "raw", "hevc", "h265", "1080p", "720p", "60fps", "50fps", "backup", "vip");

    /** Channels the owner gave a sport or a competition (Pins), by channel address; set before feeds. */
    static volatile java.util.Map<String, java.util.Set<String>> pins = new java.util.HashMap<>();

    /** A channel's language as the owner set it ("url\tes"): a US channel in Spanish, say (owner, 2026-11-29). */
    static final String LANG_OVER = "feed_lang_over";
    static volatile Map<String, String> langOver = new HashMap<>();

    static Map<String, String> langOver(android.content.Context c) {
        Map<String, String> out = new HashMap<>();
        for (String x : Prefs.of(c).getStringSet(LANG_OVER, java.util.Collections.<String>emptySet())) {
            int t = x.lastIndexOf('\t');
            if (t > 0) out.put(x.substring(0, t), x.substring(t + 1));
        }
        langOver = out;
        return out;
    }

    /** {@code lang} ("" back to Lumen's own guess) for every version of {@code f}. */
    static void setLang(android.content.Context c, Feed f, String lang) {
        java.util.Set<String> keep = new java.util.HashSet<>();
        java.util.Set<String> urls = new java.util.HashSet<>();
        for (M3u.Channel ch : f.versions.values()) urls.add(ch.url);
        for (String x : Prefs.of(c).getStringSet(LANG_OVER, java.util.Collections.<String>emptySet())) {
            int t = x.lastIndexOf('\t');
            if (t > 0 && !urls.contains(x.substring(0, t))) keep.add(x);
        }
        if (!lang.isEmpty()) for (String u : urls) keep.add(u + "\t" + lang);
        Prefs.of(c).edit().putStringSet(LANG_OVER, keep).commit();
        langOver(c);
    }

    /** Feeds the owner took off ("league\tkey", or "*\tkey" for every game): never offered again (owner, 2026-11-29). */
    static final String BLOCKED = "feed_blocked";
    static volatile java.util.Set<String> blocked = new java.util.HashSet<>();

    static java.util.Set<String> blocked(android.content.Context c) {
        // by the channel's address only (the first ones were by name, and caught the wrong channels)
        java.util.Set<String> out = new java.util.HashSet<>();
        for (String x : Prefs.of(c).getStringSet(BLOCKED, java.util.Collections.<String>emptySet())) {
            // an address: a web one, or an Xtream channel's own ("xtream:list:number"); not an old name
            String v = x.substring(x.indexOf('\t') + 1);
            if (v.contains("://") || v.startsWith(M3u.XTREAM) || v.startsWith("n:") || v.startsWith("k:")) out.add(x);
        }
        return out;
    }

    /**
     * Takes a feed off: each of its versions by the channel itself (its address), not by its name
     * (event channels rename through the day, and "PPV 010" and "PPV 011" read the same once numbers go).
     */
    /** A feed taken off, put back (in this competition's games and in every game). */
    static void unblock(android.content.Context c, String league, Feed f) {
        java.util.Set<String> b = blocked(c);
        for (M3u.Channel ch : f.versions.values()) {
            b.remove(league + "\t" + ch.url);
            b.remove("*\t" + ch.url);
            b.remove(league + "\t" + byName(ch));
            b.remove("*\t" + byName(ch));
            String k = byCard(ch);
            if (k != null) {
                b.remove(league + "\t" + k);
                b.remove("*\t" + k);
            }
        }
        Prefs.of(c).edit().putStringSet(BLOCKED, b).commit();
        blocked = b;
    }

    static void block(android.content.Context c, String league, Feed f) {
        java.util.Set<String> b = blocked(c);
        String l = league == null ? "*" : league;
        // by the channel itself and by its exact name: a list has the same channel several times over
        // (in its sports, its events, its country), and each copy came back (owner, 2026-11-29)
        for (M3u.Channel ch : f.versions.values()) {
            b.add(l + "\t" + ch.url);
            b.add(l + "\t" + byName(ch));
            String k = byCard(ch);
            if (k != null) b.add(l + "\t" + k);
        }
        Trouble.note("SPORTS", "taken off: " + f.versions.size() + " versions, " + b.size() + " kept");
        Prefs.of(c).edit().putStringSet(BLOCKED, b).commit();
        blocked = b;
    }

    /** A channel by its exact name, every copy of it alike ("n:espn hd"; "PPV 010" and "PPV 011" apart). */
    static String byName(M3u.Channel c) {
        String k = c.nameKey;
        if (k != null) return k;
        // by hand, not a regular expression: every channel of the list goes through here
        String n = c.name.trim().toLowerCase(Locale.ROOT);
        StringBuilder b = new StringBuilder(n.length() + 2).append("n:");
        boolean gap = false;
        for (int i = 0; i < n.length(); i++) {
            char ch = n.charAt(i);
            if (Character.isWhitespace(ch)) {
                gap = true;
                continue;
            }
            if (gap) b.append(' ');
            gap = false;
            b.append(ch);
        }
        c.nameKey = k = b.toString();
        return k;
    }

    /**
     * The names of these cards ("k:espn 2|us" → "espn 2"): a channel's country, some 130 regular expressions, is
     * read only when it has one of them. It was enough to share a word ("sports"), and with 225 channels taken off
     * that was most of the list: 36 to 44 s for a game (the owner's report 9, 2026-12-27).
     */
    private static final class Hints {
        final java.util.Collection<String> from;
        final java.util.Set<String> bases = new java.util.HashSet<>();

        Hints(java.util.Collection<String> keys) {
            from = keys;
            for (String x : keys) {
                int at = x.indexOf("k:");
                if (at < 0) continue;
                bases.add(x.substring(at + 2, x.lastIndexOf('|') > at ? x.lastIndexOf('|') : x.length()));
            }
        }

        boolean may(M3u.Channel c) {
            return !bases.isEmpty() && bases.contains(baseOf(names(c)[0], null));
        }
    }

    private static volatile Hints offHints;

    private static Hints hints(java.util.Collection<String> keys) {
        Hints h = offHints;
        if (h != null && h.from == keys) return h;
        offHints = h = new Hints(keys);
        return h;
    }

    /** A channel's feed: {base name, quality words, country code}, as the game's cards group them. */
    static String[] groupParts(M3u.Channel c) {
        StringBuilder q = new StringBuilder();
        String base = baseOf(norm(c.name), q);
        Countries.Country k = Countries.of(c.name);
        if (k == null) k = Countries.of(c.group);
        return new String[] {base, q.toString(), k != null ? k.code : ""};
    }

    /** A name (normalized) without its region, its quality words (into {@code q}, when given) and its numbers' zeros. */
    private static String baseOf(String name, StringBuilder q) {
        String[] w = name.split(" ");
        StringBuilder base = new StringBuilder();
        for (int i = 0; i < w.length; i++) {
            if (QUALITY.contains(w[i])) {
                if (q != null) q.append(q.length() > 0 ? " " : "").append(w[i].toUpperCase(Locale.ROOT));
            } else if (!(i == 0 && w.length > 1 && REGIONS.contains(w[i]))) base.append(base.length() > 0 ? " " : "").append(noZeros(w[i]));
        }
        return base.toString();
    }

    /** "007" → "7"; a word that isn't all digits as it is. By hand: every channel of the list goes through here. */
    private static String noZeros(String w) {
        if (w.length() < 2 || w.charAt(0) != '0') return w;
        int from = 0;
        for (int i = 0; i < w.length(); i++) {
            char ch = w.charAt(i);
            if (ch < '0' || ch > '9') return w;
            if (ch == '0' && from == i) from++;
        }
        return w.substring(from);
    }

    /**
     * The card a channel lands on ("k:espn|us"): every copy of it alike, whatever its quality, category
     * or spelling ("US: ESPN HD", "ESPN FHD"), the numbers kept ("PPV 10" and "PPV 11" apart).
     */
    static String byCard(M3u.Channel c) {
        if (c.cardKeyMade) return c.cardKey;
        String[] p = groupParts(c);
        c.cardKey = p[0].isEmpty() ? null : "k:" + p[0] + "|" + p[2];
        c.cardKeyMade = true;
        return c.cardKey;
    }

    /** Taken off for {@code league} (or every game), by its address or its exact name. */
    static boolean isBlocked(java.util.Set<String> off, String league, M3u.Channel c) {
        if (off.isEmpty()) return false;
        String n = byName(c);
        if (off.contains(league + "\t" + c.url) || off.contains("*\t" + c.url) || off.contains(league + "\t" + n) || off.contains("*\t" + n)) return true;
        if (!hints(off).may(c)) return false;
        String k = byCard(c);
        return k != null && (off.contains(league + "\t" + k) || off.contains("*\t" + k));
    }

    /** A feed as one key, whatever its quality: its name without quality words or region, and its country. */
    static String feedKey(M3u.Channel c) {
        String[] w = norm(c.name).split(" ");
        StringBuilder base = new StringBuilder();
        for (int i = 0; i < w.length; i++) {
            if (QUALITY.contains(w[i])) continue;
            if (!(i == 0 && w.length > 1 && REGIONS.contains(w[i]))) base.append(base.length() > 0 ? " " : "").append(w[i]);
        }
        Countries.Country k = Countries.of(c.name);
        if (k == null) k = Countries.of(c.group);
        return base + "|" + (k != null ? k.code : "");
    }
    /** At most this many "usually shown there" channels a game. */
    private static final int USUAL_MAX = 36, USUAL_PER_COUNTRY = 9;

    static List<Feed> feeds(Game g, List<M3u.Channel> all) {
        return feeds(g, all, null);
    }

    /** As {@link #feeds(Game, List)}; {@code removed} (when given) gets the feeds the owner took off, to offer back. */
    static List<Feed> feeds(Game g, List<M3u.Channel> all, List<Feed> removed) {
        List<M3u.Channel> gone = new ArrayList<>();
        List<Feed> out = feedsOf(g, all, gone);
        // what was taken off, straight from the list kept (this competition's and every game's):
        // not only those this game's search happened to find again
        java.util.Set<String> off = blocked;
        if (removed != null && !off.isEmpty()) {
            gone.clear();
            for (M3u.Channel c : all) if (isBlocked(off, g.league, c)) gone.add(c);
            Trouble.note("SPORTS", "removed: " + off.size() + " kept, " + gone.size() + " in this list");
        }
        if (removed != null && !gone.isEmpty()) {
            Map<String, Feed> by = new LinkedHashMap<>();
            for (M3u.Channel c : gone) {
                String k = feedKey(c);
                Feed f = by.get(k);
                if (f == null) {
                    Countries.Country co = Countries.of(c.name);
                    if (co == null) co = Countries.of(c.group);
                    by.put(k, f = new Feed(Countries.label(LivePage.baseOf(c)), co != null ? co.code : "", 0));
                }
                String q = LivePage.qualOf(c);
                String qk = q.equals("·") ? "" : q;
                while (f.versions.containsKey(qk)) qk = qk + "·";
                f.versions.put(qk, c);
            }
            for (Feed f : by.values()) sortVersions(f);
            removed.addAll(by.values());
        }
        return out;
    }

    private static List<Feed> feedsOf(Game g, List<M3u.Channel> all, List<M3u.Channel> gone) {
        final Map<M3u.Channel, Integer> sc = scores(g, all);
        // the channels the owner moved in this competition's games: offered in each of its games
        // (moved up in one game, they were gone from the next: owner, 2026-11-29), not one named for another match
        List<String> moved = orders.get(g.league);
        if (moved != null && !moved.isEmpty()) {
            java.util.Set<String> wanted = new java.util.HashSet<>(moved);
            Hints mh = new Hints(moved);
            for (M3u.Channel c : all) {
                if (!wanted.contains(c.url) && !wanted.contains(byName(c)) && !(mh.may(c) && wanted.contains(byCard(c)))) continue;
                if (MATCHUP.matcher(c.name).find() && !sc.containsKey(c)) continue;
                // the ones the owner moved stay first, above all the rest (owner, 2026-11-29)
                Integer was = sc.get(c);
                sc.put(c, Math.max(was == null ? 0 : was, 5000));
            }
        }
        // a US game: the teams' own channels ("NBA Team / Miami Heat") always in, at the top, whatever the guide
        // says or before it has come (owner, 2026-12-01: sometimes there, sometimes not)
        if (usFirst(g)) {
            String lg = norm(g.league), sp = norm(g.sport);
            for (M3u.Channel c : all) {
                if (Countries.divider(c.name) || !teamChannel(g, c.name)) continue;
                String n = norm(c.name + " " + c.group);
                // a channel of the team's league or sport, or a "Team" channel, not a news one or another sport's
                boolean ours = n.contains("team") || (!lg.isEmpty() && n.contains(lg)) || n.contains("nba") || n.contains("nhl")
                        || n.contains("mlb") || n.contains("nfl") || n.contains("wnba") || n.contains("ncaa") || (!sp.isEmpty() && n.contains(sp));
                if (!ours) continue;
                Integer was = sc.get(c);
                sc.put(c, Math.max(was == null ? 0 : was, 6000));
            }
        }
        // the ones taken off set aside first, so they don't fill the places of the rest
        java.util.Set<String> off = blocked;
        List<M3u.Channel> found = new ArrayList<>();
        Map<String, java.util.Set<String>> pinsNow = pins;
        for (M3u.Channel c : sc.keySet()) {
            // one pinned to this competition comes, even taken off before (the owner pinned one back, 2026-12-03)
            java.util.Set<String> t = pinsNow.get(c.url);
            boolean pinnedHere = t != null && t.contains(Pins.LEAGUE + g.league);
            if (!pinnedHere && isBlocked(off, g.league, c)) gone.add(c);
            else found.add(c);
        }
        Collections.sort(found, (x, y) -> sc.get(y) - sc.get(x));
        if (found.size() > MAX_FOUND) found = new ArrayList<>(found.subList(0, MAX_FOUND));
        Map<String, Feed> by = new LinkedHashMap<>();
        for (M3u.Channel c : found) {
            String[] parts = groupParts(c);
            String country = parts[2];
            String key = parts[0] + "|" + country;
            StringBuilder q = new StringBuilder(parts[1]);
            Feed f = by.get(key);
            if (f == null) {
                // shown with the channel's own spelling, less its quality words
                String shownName = c.name.replaceAll("(?i)\\b(8K|4K|UHD|FHD|HD|SD|RAW|HEVC|H265|1080p|720p|60fps|50fps|BACKUP|VIP)\\b", "").replaceAll("\\s{2,}", " ").trim();
                shownName = Countries.label(shownName.isEmpty() ? c.name : shownName);
                by.put(key, f = new Feed(shownName, country, sc.containsKey(c) ? sc.get(c) : 0));
            }
            String qual = q.toString();
            if (!f.versions.containsKey(qual)) f.versions.put(qual, c);
        }
        // a copy whose country can't be told (a "4K" group, say) joins its channel's feed when there's one
        // such feed (beIN Sports 02 4K beside its FHD and HD, not apart)
        Map<String, List<String>> byBase = new LinkedHashMap<>();
        for (String k : by.keySet()) {
            String b = k.substring(0, k.lastIndexOf('|'));
            List<String> l = byBase.get(b);
            if (l == null) byBase.put(b, l = new ArrayList<>());
            l.add(k);
        }
        for (List<String> ks : byBase.values()) {
            if (ks.size() < 2) continue;
            List<String> plain = new ArrayList<>(), named = new ArrayList<>();
            for (String k : ks) (k.endsWith("|") ? plain : named).add(k);
            if (named.size() != 1 || plain.isEmpty()) continue;
            Feed into = by.get(named.get(0));
            for (String k : plain) {
                for (Map.Entry<String, M3u.Channel> v : by.get(k).versions.entrySet()) {
                    String qk = v.getKey();
                    while (into.versions.containsKey(qk)) qk = qk + "·";
                    into.versions.put(qk, v.getValue());
                }
                by.remove(k);
            }
        }
        for (Feed f : by.values()) sortVersions(f);
        List<Feed> out = new ArrayList<>(by.values());
        // US sports (NFL, NBA, MLB, NHL, college, MLS…): the US channels first, the ones sure to carry the game
        // (owner, 2026-12-01); the order found kept among each
        // and before them, the teams' own channels ("NBA Team / Atlanta Hawks"): sure to carry their games
        // (owner, 2026-12-01), both teams' at the very top
        if (usFirst(g)) {
            final List<Feed> was0 = new ArrayList<>(out);
            Collections.sort(out, (a, b) -> {
                int ra = usRank(g, a), rb = usRank(g, b);
                if (ra != rb) return ra - rb;
                return was0.indexOf(a) - was0.indexOf(b);
            });
        }
        // the order the owner moved them to for this competition: those first, in it; the rest after
        final List<String> mine = orders.get(g.league);
        if (mine != null && !mine.isEmpty()) {
            final List<Feed> was = new ArrayList<>(out);
            Collections.sort(out, (a, b) -> {
                int ia = a.rankIn(mine), ib = b.rankIn(mine);
                if (ia >= 0 || ib >= 0) return Integer.compare(ia < 0 ? Integer.MAX_VALUE : ia, ib < 0 ? Integer.MAX_VALUE : ib);
                return was.indexOf(a) - was.indexOf(b);
            });
        }
        // a channel named for this very match ("Live | Villa vs. Palace", a PPV event's) above the ones the owner
        // moved, in the order above: those are only usually showing it (the owner, 2026-12-05), and above the pins
        // too (2026-12-26: the ones put by hand played before THIS GAME's)
        final List<Feed> named = new ArrayList<>();
        {
            final List<String> home = teamKeys(g.home, g.homeShort), away = teamKeys(g.away, g.awayShort);
            List<Feed> match = new ArrayList<>(), other = new ArrayList<>();
            for (Feed f : out) (forThisMatch(g, f, home, away) ? match : other).add(f);
            named.addAll(match);
            if (!match.isEmpty() && !other.isEmpty()) {
                out.clear();
                out.addAll(match);
                out.addAll(other);
            }
        }
        // the channels pinned to this competition above the rest (the owner, 2026-12-03: pinned from Live TV, they were far
        // down under the ones moved), in the order among them above; moved again, the pin's place holds the move
        final List<Feed> pinned = new ArrayList<>(), rest = new ArrayList<>();
        Map<String, java.util.Set<String>> pm = pins;
        for (Feed f : out) {
            if (named.contains(f)) continue;
            boolean p = false;
            // one already in the owner's order goes by it: moved, it stays where it was moved to
            if (mine == null || f.rankIn(mine) < 0) for (M3u.Channel c : f.versions.values()) {
                java.util.Set<String> t = pm.get(c.url);
                if (t != null && t.contains(Pins.LEAGUE + g.league)) {
                    p = true;
                    break;
                }
            }
            (p ? pinned : rest).add(f);
        }
        if (!pinned.isEmpty()) {
            out.clear();
            out.addAll(named);
            out.addAll(pinned);
            out.addAll(rest);
        }
        return out;
    }

    /** A feed whose channel is named for this match: a match in its name ("vs", "v", "@") with both sides, this day's. */
    private static boolean forThisMatch(Game g, Feed f, List<String> home, List<String> away) {
        for (M3u.Channel c : f.versions.values()) {
            if (!MATCHUP.matcher(c.name).find() || otherDay(c.name, g)) continue;
            String full = names(c)[0];
            if (any(full, home) && any(full, away)) return true;
        }
        return false;
    }

    /** 0 a team's own channel, 1 a US one, 2 the rest. */
    private static int usRank(Game g, Feed f) {
        if (teamChannel(g, f.name)) return 0;
        return "US".equals(f.country) ? 1 : 2;
    }

    /** A channel of one of the game's teams: its full name in the channel's ("NBA Team / Miami Heat", "Lakers TV"). */
    static boolean teamChannel(Game g, String channel) {
        String c = norm(channel);
        if (c.isEmpty()) return false;
        for (String t : new String[]{g.home, g.away}) {
            String n = norm(t);
            if (n.length() >= 4 && c.contains(n)) return true;
            // "Team" channels named by the nickname alone (Hawks, Lakers)
            String[] w = n.split(" ");
            String nick = w.length > 1 ? w[w.length - 1] : "";
            if (nick.length() >= 4 && c.contains("team") && c.contains(nick)) return true;
        }
        return false;
    }

    /** A game whose channels are the US's above all: every sport but soccer, and the US's own soccer leagues. */
    static boolean usFirst(Game g) {
        if (g == null) return false;
        if (!"soccer".equals(g.sport)) return true;
        String l = g.league == null ? "" : g.league.toUpperCase(java.util.Locale.ROOT);
        return l.contains("MLS") || l.contains("NWSL") || l.contains("USL");
    }

    /** The competitions in the owner's order (Settings → Live TV → Sports), one name a line; empty: Lumen's own. */
    static final String LEAGUE_ORDER = "league_order";

    static List<String> leagueOrder(android.content.Context c) {
        List<String> out = new ArrayList<>();
        for (String k : Prefs.of(c).getString(LEAGUE_ORDER, "").split("\n")) if (!k.isEmpty()) out.add(k);
        return out;
    }

    /** Every competition, in the order Settings shows them: the owner's, else by the sports column's order, then Lumen's. */
    static List<String> leaguesInOrder(android.content.Context c) {
        List<String> mine = leagueOrder(c), out = new ArrayList<>();
        for (String k : mine) if (!out.contains(k)) out.add(k);
        final List<String> sports = new ArrayList<>();
        for (String x : Prefs.of(c).getString("sports_order", "").split(",")) if (!x.isEmpty()) sports.add(x);
        List<League> rest = new ArrayList<>();
        for (League l : LEAGUES) if (!out.contains(l.name)) rest.add(l);
        final List<League> was = new ArrayList<>(rest);
        Collections.sort(rest, (a, b) -> {
            int sa = sports.indexOf(a.sport), sb = sports.indexOf(b.sport);
            if (sa != sb) return (sa < 0 ? 999 : sa) - (sb < 0 ? 999 : sb);
            return was.indexOf(a) - was.indexOf(b);
        });
        for (League l : rest) if (!out.contains(l.name)) out.add(l.name);
        return out;
    }

    static String sportOf(String league) {
        for (League l : LEAGUES) if (l.name.equals(league)) return l.sport;
        return "";
    }

    /**
     * A feed's versions best first, as the owner asked (2026-11-29): 4K, FHD, HD, the plain one, SD;
     * 8K and RAW last (this TV's decoder turns 8K down, and RAW is often the same picture, unsqueezed).
     */
    static final List<String> VERSION_ORDER = java.util.Arrays.asList("4K", "UHD", "FHD", "HD", "", "SD", "8K", "RAW");

    static void sortVersions(Feed f) {
        List<Map.Entry<String, M3u.Channel>> v = new ArrayList<>(f.versions.entrySet());
        Collections.sort(v, (x, y) -> versionRank(x.getKey()) - versionRank(y.getKey()));
        f.versions.clear();
        for (Map.Entry<String, M3u.Channel> e : v) f.versions.put(e.getKey(), e.getValue());
    }

    static int versionRank(String q) {
        String k = q.replace("·", "").trim().toUpperCase(Locale.ROOT);
        int i = VERSION_ORDER.indexOf(k);
        if (i >= 0) return i;
        for (int j = 0; j < VERSION_ORDER.size(); j++) if (!VERSION_ORDER.get(j).isEmpty() && k.contains(VERSION_ORDER.get(j))) return j;
        return 50;
    }

    /** Each competition's feed order, as the owner moved them (Move, in a game's sources). */
    static final String ORDER = "feed_order:";
    static final java.util.Map<String, List<String>> orders = new java.util.concurrent.ConcurrentHashMap<>();

    static List<String> order(android.content.Context c, String league) {
        String s = Prefs.of(c).getString(ORDER + league, "");
        List<String> out = new ArrayList<>();
        for (String k : s.split("\n")) if (!k.isEmpty()) out.add(k);
        return out;
    }

    static void setOrder(android.content.Context c, String league, List<String> keys) {
        Prefs.of(c).edit().putString(ORDER + league, android.text.TextUtils.join("\n", keys)).commit();
        orders.put(league, new ArrayList<>(keys));
    }

    /** Every competition's order let go (Settings → Live TV → Sports). */
    static int clearOrders(android.content.Context c) {
        android.content.SharedPreferences p = Prefs.of(c);
        android.content.SharedPreferences.Editor e = p.edit();
        int n = 0;
        for (String k : p.getAll().keySet()) if (k.startsWith(ORDER)) {
            e.remove(k);
            n++;
        }
        e.apply();
        orders.clear();
        return n;
    }

    static int ordersKept(android.content.Context c) {
        int n = 0;
        for (String k : Prefs.of(c).getAll().keySet()) if (k.startsWith(ORDER)) n++;
        return n;
    }

    /** Words a channel may add to a network's name and still be it: "ESPN USA", "TUDN Mexico". Never a number (ESPN 2). */
    private static final Set<String> SAME = new java.util.HashSet<>(java.util.Arrays.asList(
            "usa", "us", "tv", "network", "channel", "latino", "latin", "mexico", "mx", "en", "vivo", "live", "hd", "plus", "america"));

    static boolean sameNetwork(String channel, String network) {
        if (!words(channel, network)) return false;
        String rest = (" " + channel + " ").replace(" " + network + " ", " ").trim();
        if (rest.isEmpty()) return true;
        for (String w : rest.split(" ")) if (!SAME.contains(w)) return false;
        return true;
    }

    /** The word a team goes by in channel names: its last word ("Lakers", "America"), or the whole of a short name. */
    /** The ways a team is written: its whole name, without the club letters, its city, its nickname, ESPN's short name. */
    private static final Map<String, String[]> ALSO = new HashMap<>();

    static {
        String[][] a = {{"tottenham hotspur", "spurs", "tottenham"}, {"wolverhampton wanderers", "wolves"}, {"nottingham forest", "forest", "nottm forest"},
                {"crystal palace", "palace"}, {"aston villa", "villa"}, {"brighton hove albion", "brighton"}, {"brighton and hove albion", "brighton"},
                {"west ham united", "west ham"}, {"newcastle united", "newcastle"}, {"leicester city", "leicester"}, {"afc bournemouth", "bournemouth"},
                {"paris saint germain", "psg", "paris sg"}, {"internazionale", "inter", "inter milan"}, {"inter milan", "inter"}, {"atletico madrid", "atletico", "atleti"},
                {"atletico de madrid", "atletico", "atleti"}, {"borussia dortmund", "dortmund", "bvb"}, {"bayern munich", "bayern"}, {"bayern munchen", "bayern"},
                {"real madrid", "madrid"}, {"fc barcelona", "barca", "barcelona"}, {"barcelona", "barca"}, {"sheffield united", "sheffield utd"}, {"leeds united", "leeds"}};
        for (String[] x : a) ALSO.put(x[0], java.util.Arrays.copyOfRange(x, 1, x.length));
    }

    private static final java.util.Set<String> SHARED = new java.util.HashSet<>(java.util.Arrays.asList(
            "borussia", "real", "sporting", "atletico", "athletic", "olympique", "racing", "deportivo", "union", "dynamo", "dinamo",
            "inter", "club", "royal", "red", "west", "new", "san", "santa", "saint", "st", "nacional", "universidad",
            // last words shared by many clubs, or by channels ("Comedy Central", "Sky Cinema City")
            "central", "united", "city", "town", "county", "rovers", "wanderers", "albion", "athletic", "juniors", "junior",
            "sporting", "deportivo", "plate", "sports", "unidos", "ciudad", "rangers", "star", "stars", "fire", "galaxy", "union"));

    /**
     * A first, quick look (a moment, not the whole search): the channels whose name has a word of each
     * team ("Dortmund vs Leverkusen @ 7:20 PM"), and the owner's pinned and moved ones; shown while
     * the rest is worked out (finding took long: owner, 2026-11-29). Plain lower case, no reading
     * of each name.
     */
    static List<M3u.Channel> quick(Game g, List<M3u.Channel> all) {
        List<String> hw = rawWords(g.home), aw = rawWords(g.away);
        java.util.Set<String> keep = new java.util.HashSet<>();
        Map<String, java.util.Set<String>> p = pins;
        if (p != null) for (Map.Entry<String, java.util.Set<String>> e : p.entrySet())
            if (e.getValue().contains(Pins.LEAGUE + g.league) || e.getValue().contains(Pins.SPORT + g.sport)) keep.add(e.getKey());
        List<String> moved = orders.get(g.league);
        if (moved != null) keep.addAll(moved);
        List<M3u.Channel> out = new ArrayList<>();
        if (hw.isEmpty() && aw.isEmpty() && keep.isEmpty()) return out;
        for (M3u.Channel c : all) {
            if (keep.contains(c.url)) {
                out.add(c);
                continue;
            }
            if (hw.isEmpty() || aw.isEmpty()) continue;
            String n = c.name.toLowerCase(Locale.ROOT);
            if (anyIn(n, hw) && anyIn(n, aw)) out.add(c);
            if (out.size() >= 2000) break;
        }
        return out;
    }

    private static boolean anyIn(String n, List<String> words) {
        for (String w : words) if (n.contains(w)) return true;
        return false;
    }

    /** A team's own words in lower case, four letters and more, none shared by many ("dortmund", "leverkusen"). */
    private static List<String> rawWords(String team) {
        List<String> out = new ArrayList<>();
        String n = norm(team);
        for (String w : n.split(" ")) if (w.length() >= 4 && !SHARED.contains(w) && !out.contains(w)) out.add(w);
        return out;
    }

    /** A team by its whole name and its known short names ("Manchester City", "Man City"), no word of it alone. */
    static List<String> fullKeys(String team) {
        List<String> out = new ArrayList<>();
        String n = norm(team);
        if (n.isEmpty()) return out;
        out.add(n);
        List<String> w = new ArrayList<>(java.util.Arrays.asList(n.split(" ")));
        java.util.Set<String> club = new java.util.HashSet<>(java.util.Arrays.asList("fc", "cf", "sc", "ac", "afc", "cd", "club", "de", "the", "ca"));
        while (w.size() > 1 && club.contains(w.get(w.size() - 1))) w.remove(w.size() - 1);
        while (w.size() > 1 && club.contains(w.get(0))) w.remove(0);
        String bare = android.text.TextUtils.join(" ", w);
        // a one-word name left ("Racing", "Arsenal") is the team's name; not one shared by others
        if (!out.contains(bare) && (w.size() > 1 || !SHARED.contains(bare))) out.add(bare);
        if (w.size() > 1 && w.get(0).equals("manchester")) {
            String rest = w.get(w.size() - 1);
            out.add("man " + rest);
            if (rest.equals("united")) {
                out.add("man utd");
                out.add("man u");
            }
        }
        String[] also = ALSO.get(bare);
        if (also != null) for (String x : also) if (!out.contains(x)) out.add(x);
        return out;
    }

    static List<String> teamKeys(String team, String shortName) {
        List<String> out = new ArrayList<>();
        String n = norm(team);
        if (n.isEmpty()) return out;
        out.add(n);
        List<String> w = new ArrayList<>(java.util.Arrays.asList(n.split(" ")));
        java.util.Set<String> club = new java.util.HashSet<>(java.util.Arrays.asList("fc", "cf", "sc", "ac", "afc", "cd", "club", "de", "the"));
        while (w.size() > 1 && club.contains(w.get(w.size() - 1))) w.remove(w.size() - 1);
        while (w.size() > 1 && club.contains(w.get(0))) w.remove(0);
        String bare = android.text.TextUtils.join(" ", w);
        if (!out.contains(bare)) out.add(bare);
        if (w.size() > 1) {
            String last = w.get(w.size() - 1);
            // not a word other things are named with ("Central": Rosario Central, and Comedy Central came up)
            if (last.length() >= 4 && !SHARED.contains(last)) out.add(last);
            String city = android.text.TextUtils.join(" ", w.subList(0, w.size() - 1));
            // not a word many clubs share ("Borussia" is Dortmund's and Mönchengladbach's)
            if (city.length() >= 4 && !SHARED.contains(city)) out.add(city);
        }
        // the short names channels and guides use ("Man City", "Spurs", "Wolves")
        if (w.size() > 1 && w.get(0).equals("manchester")) {
            String rest = w.get(w.size() - 1);
            out.add("man " + rest);
            if (rest.equals("united")) {
                out.add("man utd");
                out.add("man u");
            }
        }
        String[] also = ALSO.get(bare);
        if (also != null) for (String x : also) if (!out.contains(x)) out.add(x);
        String sh = norm(shortName);
        if (sh.length() >= 4 && !out.contains(sh) && !SHARED.contains(sh)) out.add(sh);
        String old = teamWord(team);
        if (!old.isEmpty() && !out.contains(old)) out.add(old);
        return out;
    }

    static boolean hasWords(String hay, String needle) {
        return !needle.isEmpty() && words(hay, needle);
    }

    /** Every word of the league's name in {@code hay}, in any order ("liga profesional argentina" in "argentina liga profesional de futbol"). */
    static boolean leagueIn(String hay, String league) {
        if (league.isEmpty() || hay.isEmpty()) return false;
        if (words(hay, league)) return true;
        int n = 0;
        for (String w : league.split(" ")) {
            if (w.length() < 3 || w.equals("de") || w.equals("del") || w.equals("the") || w.equals("fc")) continue;
            if (!words(hay, w)) return false;
            n++;
        }
        return n >= 2;
    }

    private static boolean any(String hay, List<String> keys) {
        for (String k : keys) if (words(hay, k)) return true;
        return false;
    }

    static String teamWord(String team) {
        String n = norm(team);
        if (n.isEmpty()) return "";
        String[] w = n.split(" ");
        String last = w[w.length - 1];
        // "Los Angeles FC", "Inter Miami CF": the word before the club letters
        if ((last.equals("fc") || last.equals("cf") || last.equals("sc") || last.equals("united") || last.equals("city")) && w.length > 1) {
            return w[w.length - 2] + " " + last;
        }
        return last.length() >= 4 ? last : n;
    }

    private static final String[] SPORT_WORDS = {"sport", "sports", "deporte", "deportes", "espn", "fox sports", "tudn", "dazn",
            "nfl", "nba", "mlb", "nhl", "futbol", "football", "soccer", "liga", "bein", "sky sports", "tnt sports", "golf",
            "tennis", "ufc", "boxing", "f1", "racing", "ppv", "eventos", "events", "match", "gol", "claro sports", "win sports"};

    /** The channels in a list that are about sport, by their group or name; at most {@code max}. */
    static List<M3u.Channel> sportsChannels(List<M3u.Channel> all, int max) {
        List<M3u.Channel> out = new ArrayList<>();
        for (M3u.Channel c : all) {
            String[] nm = names(c);
            String g = nm[2], n = nm[0];
            for (String w : SPORT_WORDS) {
                if (words(g, w) || words(n, w)) {
                    out.add(c);
                    break;
                }
            }
            if (out.size() >= max) break;
        }
        return out;
    }
}
