package app.lumen.tv;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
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

    static final League[] LEAGUES = {
            new League("football/nfl", "NFL", "Football"),
            new League("basketball/nba", "NBA", "Basketball"),
            new League("baseball/mlb", "MLB", "Baseball"),
            new League("hockey/nhl", "NHL", "Hockey"),
            new League("football/college-football", "NCAAF", "Football"),
            new League("basketball/mens-college-basketball", "NCAAM", "Basketball"),
            new League("soccer/mex.1", "Liga MX", "Soccer"),
            new League("soccer/usa.1", "MLS", "Soccer"),
            new League("soccer/eng.1", "Premier League", "Soccer"),
            new League("soccer/esp.1", "La Liga", "Soccer"),
            new League("soccer/uefa.champions", "Champions League", "Soccer"),
            new League("soccer/uefa.europa", "Europa League", "Soccer"),
            new League("soccer/ita.1", "Serie A", "Soccer"),
            new League("soccer/ger.1", "Bundesliga", "Soccer"),
            new League("soccer/fra.1", "Ligue 1", "Soccer"),
            new League("soccer/conmebol.libertadores", "Libertadores", "Soccer"),
            new League("soccer/fifa.world", "World Cup", "Soccer"),
            new League("basketball/wnba", "WNBA", "Basketball"),
    };

    static final class Game {
        String id = "", league = "", sport = "", home = "", away = "", homeShort = "", awayShort = "";
        String homeScore = "", awayScore = "", clock = "", homeColor = "", awayColor = "";
        /** pre, in or post. */
        String state = "pre";
        long startMs;
        final List<String> networks = new ArrayList<>();

        boolean live() {
            return state.equals("in");
        }

        String title() {
            return away + " vs " + home;
        }
    }

    private Sports() { }

    private static final long KEEP_MS = 60_000;
    private static List<Game> cached;
    private static long cachedAt;

    /** Today's games, at most a minute old: live first, then by start, finished ones last (and only the last few hours). */
    static synchronized List<Game> today() {
        long now = System.currentTimeMillis();
        if (cached != null && now - cachedAt < KEEP_MS) return cached;
        ExecutorService pool = Compat.pool("sports", 6);
        List<Future<List<Game>>> jobs = new ArrayList<>();
        for (League l : LEAGUES) jobs.add(pool.submit(() -> league(l)));
        List<Game> all = new ArrayList<>();
        for (Future<List<Game>> f : jobs) {
            try {
                all.addAll(f.get(15, TimeUnit.SECONDS));
            } catch (Exception ignored) {
                // that league stays out this time
            }
        }
        pool.shutdownNow();
        List<Game> out = new ArrayList<>();
        for (Game g : all) {
            if (g.state.equals("post") && now - g.startMs > 5 * 3600_000L) continue;
            if (g.state.equals("pre") && g.startMs - now > 30 * 3600_000L) continue;
            out.add(g);
        }
        sort(out);
        cached = out;
        cachedAt = now;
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

    private static List<Game> league(League l) throws IOException {
        String url = "https://site.api.espn.com/apis/site/v2/sports/" + l.path + "/scoreboard?limit=200";
        try {
            return parse(l, PlayNet.text(url, 8 << 20));
        } catch (JSONException e) {
            return new ArrayList<>();
        }
    }

    /** One scoreboard reply as games: team games only (two sides). Pure, for tests. */
    static List<Game> parse(League l, String body) throws JSONException {
        List<Game> out = new ArrayList<>();
        JSONArray events = new JSONObject(body).optJSONArray("events");
        for (int i = 0; events != null && i < events.length(); i++) {
            JSONObject e = events.optJSONObject(i);
            JSONArray comps = e != null ? e.optJSONArray("competitions") : null;
            for (int j = 0; comps != null && j < comps.length(); j++) {
                JSONObject c = comps.optJSONObject(j);
                JSONArray sides = c != null ? c.optJSONArray("competitors") : null;
                if (sides == null || sides.length() != 2) continue;
                JSONObject h = side(sides, "home", 0), a = side(sides, "away", 1);
                Game g = new Game();
                g.id = l.name + ":" + c.optString("id", e.optString("id"));
                g.league = l.name;
                g.sport = l.sport;
                g.home = name(h);
                g.away = name(a);
                g.homeShort = shortName(h);
                g.awayShort = shortName(a);
                g.homeScore = h.optString("score", "");
                g.awayScore = a.optString("score", "");
                g.homeColor = color(h);
                g.awayColor = color(a);
                JSONObject status = c.optJSONObject("status");
                if (status == null) status = e.optJSONObject("status");
                JSONObject type = status != null ? status.optJSONObject("type") : null;
                g.state = type != null ? type.optString("state", "pre") : "pre";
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
                if (!g.home.isEmpty() && !g.away.isEmpty()) out.add(g);
            }
        }
        return out;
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
        List<String> nets = new ArrayList<>();
        for (String n : g.networks) {
            String k = norm(n);
            String[] names = ALIASES.get(k);
            if (names != null) Collections.addAll(nets, names);
            else nets.add(k);
        }
        String home = teamWord(g.home), away = teamWord(g.away), league = norm(g.league);
        final Map<M3u.Channel, Integer> score = new HashMap<>();
        for (M3u.Channel c : all) {
            String[] nm = names(c);
            String full = nm[0], cw = nm[1];
            int s = 0;
            boolean h = !home.isEmpty() && words(full, home), a = !away.isEmpty() && words(full, away);
            if (h && a) s += 10;
            else if ((h || a) && (words(full, league) || words(nm[2], league))) s += 6;
            for (String n : nets) {
                if (cw.equals(n)) {
                    s += 5;
                    break;
                }
                if (sameNetwork(cw, n)) {
                    s += 3;
                    break;
                }
            }
            if (s > 0) score.put(c, s);
        }
        List<M3u.Channel> out = new ArrayList<>(score.keySet());
        Collections.sort(out, (x, y) -> score.get(y) - score.get(x));
        return out.size() > 12 ? new ArrayList<>(out.subList(0, 12)) : out;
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
