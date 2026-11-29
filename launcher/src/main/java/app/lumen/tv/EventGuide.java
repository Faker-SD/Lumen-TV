package app.lumen.tv;

import android.content.Context;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Event channels as they are right now, asked of the Xtream server when a game's page opens and
 * the game is on or about to be: an event channel ("SOCCER PPV 105", "MLS 05") is a number the
 * provider gives one game, then another; the list's names and the guide read hours before are
 * often out of date by then. Two light steps, no stream opened:
 * <ol>
 * <li>the names now, of the sport and event folders only (a handful of requests): a channel
 * renamed "MLS 05: Houston vs San Jose" an hour ago is read as such;</li>
 * <li>the listing now of the few event channels that look like this game's (ten at most).</li>
 * </ol>
 */
final class EventGuide {
    private EventGuide() {
    }

    private static final int MAX_FOLDERS = 10, MAX_LISTINGS = 10;
    private static final long KEEP_MS = 10 * 60_000L;
    /** Words of an event channel's name or folder. */
    private static final String[] EVENT = {"ppv", "event", "events", "eventos", "evento", "mls", "apple", "fanatiz", "dazn", "flo", "espn+", "espn plus",
            "peacock", "paramount", "league pass", "game pass", "live event", "fubo", "fox one", "nfl", "nba", "nhl", "mlb", "ncaa", "ufc", "pass"};
    private static final String[] SPORTY = {"sport", "sports", "deportes", "futbol", "football", "soccer", "liga"};

    /** Fresh names by channel address, and when they were read. */
    private static final Map<String, String> fresh = new HashMap<>();
    private static long freshAt;
    /** Listings already asked for, by channel address. */
    private static final Map<String, Long> asked = new HashMap<>();

    /** Whether {@code g} is on now or starts within the hour (only then are event channels set). */
    static boolean near(Sports.Game g) {
        long t = System.currentTimeMillis();
        return g.live() || g.startMs > 0 && g.startMs - t < 60 * 60_000L && t - g.startMs < 4 * 3600_000L;
    }

    /**
     * The channels with their names as the server has them now (the rest as they were), and the
     * listings of the likely ones read into the guide. Off the main thread.
     */
    static List<M3u.Channel> now(Context c, Sports.Game g, List<M3u.Channel> all) {
        Map<String, M3u.Playlist> byId = new HashMap<>();
        for (M3u.Playlist p : M3u.lists(c)) if (p.xtream()) byId.put(p.id, p);
        if (byId.isEmpty() || !near(g)) return all;
        readNames(byId);
        Map<String, String> names;
        synchronized (fresh) {
            names = new HashMap<>(fresh);
        }
        // the channels, renamed where the server renamed them
        List<M3u.Channel> out = new ArrayList<>(all.size());
        List<M3u.Channel> likely = new ArrayList<>();
        List<String> home = Sports.teamKeys(g.home, g.homeShort), away = Sports.teamKeys(g.away, g.awayShort);
        String league = Sports.norm(g.league);
        for (M3u.Channel ch : all) {
            String nm = names.get(ch.url);
            M3u.Channel x = ch;
            if (nm != null && !nm.equals(ch.name)) {
                x = new M3u.Channel();
                x.name = nm;
                x.url = ch.url;
                x.logo = ch.logo;
                x.group = ch.group;
                x.tvgId = ch.tvgId;
                x.headers = ch.headers;
                x.number = ch.number;
            }
            out.add(x);
            if (likely.size() < MAX_LISTINGS && event(x)) {
                String n = Sports.norm(x.name);
                boolean team = false;
                for (String k : home) if (Sports.hasWords(n, k)) team = true;
                for (String k : away) if (Sports.hasWords(n, k)) team = true;
                // a team named, or the league's own event channel ("MLS 05" for an MLS game)
                if (team || Sports.leagueIn(n, league) || Sports.hasWords(n, league)) likely.add(x);
            }
        }
        readListings(byId, likely);
        return out;
    }

    private static boolean event(M3u.Channel ch) {
        String n = Sports.norm(ch.name) + " " + Sports.norm(ch.group);
        for (String w : EVENT) if (Sports.hasWords(n, w)) return true;
        return false;
    }

    /** Step 1: the sport and event folders' channels, with their names now. */
    private static void readNames(Map<String, M3u.Playlist> byId) {
        synchronized (fresh) {
            if (System.currentTimeMillis() - freshAt < KEEP_MS) return;
            freshAt = System.currentTimeMillis();
        }
        for (M3u.Playlist p : byId.values()) {
            try {
                JSONArray cats = M3u.xtreamArray(p, "get_live_categories");
                int asked = 0;
                for (int i = 0; cats != null && i < cats.length() && asked < MAX_FOLDERS; i++) {
                    JSONObject o = cats.optJSONObject(i);
                    if (o == null) continue;
                    String n = Sports.norm(o.optString("category_name"));
                    boolean want = false;
                    for (String w : EVENT) if (Sports.hasWords(n, w)) want = true;
                    for (String w : SPORTY) if (Sports.hasWords(n, w)) want = true;
                    if (!want) continue;
                    asked++;
                    JSONArray l = M3u.xtreamArray(p, "get_live_streams&category_id=" + o.optString("category_id"));
                    synchronized (fresh) {
                        for (int k = 0; l != null && k < l.length(); k++) {
                            JSONObject s = l.optJSONObject(k);
                            if (s == null || s.optString("stream_id").isEmpty()) continue;
                            fresh.put("xtream:" + p.id + ":" + s.optString("stream_id"), s.optString("name", "").replace('\n', ' ').replace(",", " ").trim());
                        }
                    }
                }
                Trouble.note("GUIDE", "event channels: names read from " + asked + " folders");
            } catch (Exception e) {
                Trouble.note("GUIDE", "event channels: names not read");
            }
        }
    }

    /** Step 2: what each likely event channel is showing now, as its server lists it. */
    private static void readListings(Map<String, M3u.Playlist> byId, List<M3u.Channel> likely) {
        int with = 0, n = 0;
        long t = System.currentTimeMillis();
        for (M3u.Channel ch : likely) {
            synchronized (asked) {
                Long at = asked.get(ch.url);
                if (at != null && t - at < KEEP_MS) continue;
                asked.put(ch.url, t);
            }
            String[] parts = ch.url.substring("xtream:".length()).split(":", 2);
            M3u.Playlist p = parts.length == 2 ? byId.get(parts[0]) : null;
            if (p == null) continue;
            n++;
            List<Guide.Show> shows = new ArrayList<>();
            try {
                JSONObject o = M3u.xtreamJson(p, "get_short_epg&stream_id=" + parts[1] + "&limit=4");
                JSONArray l = o.optJSONArray("epg_listings");
                for (int i = 0; l != null && i < l.length(); i++) {
                    JSONObject x = l.optJSONObject(i);
                    if (x == null) continue;
                    long st = x.optLong("start_timestamp", 0) * 1000, sp = x.optLong("stop_timestamp", 0) * 1000;
                    String title = text(x.optString("title", ""));
                    if (st > 0 && sp > st && !title.isEmpty()) shows.add(new Guide.Show(st, sp, title));
                }
            } catch (Exception ignored) {
            }
            if (!shows.isEmpty()) {
                with++;
                Guide.putEvent(ch.url, shows);
            }
        }
        if (n > 0) Trouble.note("GUIDE", "event channels: " + n + " listings asked, " + with + " answered");
    }

    /** Xtream sends listing titles in Base64; some servers plain. */
    private static String text(String s) {
        if (s.isEmpty()) return s;
        try {
            String d = new String(Base64.decode(s, Base64.DEFAULT), StandardCharsets.UTF_8).trim();
            if (!d.isEmpty() && d.matches("[\\p{L}\\p{N}\\p{P}\\p{Zs}\\p{S}]+")) return d;
        } catch (IllegalArgumentException ignored) {
        }
        return s.trim();
    }
}
