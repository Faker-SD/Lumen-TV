package app.lumen.tv;

import android.content.Context;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * What an event channel ("SOCCER PPV 132", "MLS 07", "(Apple) (MLS) 009") is showing, asked of the
 * Xtream server itself, channel by channel (its short guide). Such channels are numbered, each a
 * different game, and the big guide often leaves them out: the server's own listing for each is how
 * the one showing this game is told from the rest. Read for a game's page, two at a time, a hundred at most, and
 * kept half an hour. Only listings are asked for: no stream is opened.
 */
final class EventGuide {
    private EventGuide() {
    }

    private static final long KEEP_MS = 30 * 60_000L;
    private static final int MAX = 100;
    /** Words of an event channel's name. */
    private static final String[] EVENT = {"ppv", "event", "events", "eventos", "evento", "mls", "apple", "fanatiz", "dazn", "flo", "espn+", "espn plus",
            "peacock", "paramount", "league pass", "game pass", "nfl", "nba", "nhl", "mlb", "ncaa", "ufc", "fight", "boxing", "live event", "match", "sec+", "b1g", "big ten",
            "fubo", "fox one", "tsn+", "sportsnet+", "victory", "willow", "rugby pass", "motogp", "wnba"};

    /** Per stream: when read, and its listings. */
    private static final Map<String, Object[]> kept = new HashMap<>();

    /** The listings of the event channels that may show {@code g}, read now where not kept; into the guide. */
    static void read(Context c, Sports.Game g, List<M3u.Channel> all) {
        List<M3u.Playlist> lists = M3u.lists(c);
        Map<String, M3u.Playlist> byId = new HashMap<>();
        for (M3u.Playlist p : lists) if (p.xtream()) byId.put(p.id, p);
        if (byId.isEmpty()) return;
        // only for a game on now or about to start: listings for later aren't asked of the server
        long at = System.currentTimeMillis();
        if (g.startMs > 0 && (g.startMs - at > 45 * 60_000L || at - g.startMs > 4 * 3600_000L)) return;
        String sport = Sports.norm(g.sport), league = Sports.norm(g.league);
        List<M3u.Channel> want = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (M3u.Channel ch : all) {
            if (!ch.url.startsWith("xtream:")) continue;
            String n = Sports.norm(ch.name) + " " + Sports.norm(ch.group);
            boolean event = false;
            for (String w : EVENT) if (Sports.hasWords(n, w)) {
                event = true;
                break;
            }
            if (!event && !Sports.hasWords(n, sport) && !Sports.leagueIn(n, league)) continue;
            synchronized (kept) {
                Object[] k = kept.get(ch.url);
                if (k != null && now - (Long) k[0] < KEEP_MS) continue;
            }
            want.add(ch);
            if (want.size() >= MAX) break;
        }
        if (want.isEmpty()) return;
        ExecutorService pool = Executors.newFixedThreadPool(2);
        for (final M3u.Channel ch : want) {
            pool.execute(() -> {
                String[] parts = ch.url.substring("xtream:".length()).split(":", 2);
                M3u.Playlist p = parts.length == 2 ? byId.get(parts[0]) : null;
                if (p == null) return;
                List<Guide.Show> shows = new ArrayList<>();
                try {
                    JSONObject o = M3u.xtreamJson(p, "get_short_epg&stream_id=" + parts[1] + "&limit=6");
                    JSONArray l = o.optJSONArray("epg_listings");
                    for (int i = 0; l != null && i < l.length(); i++) {
                        JSONObject x = l.optJSONObject(i);
                        if (x == null) continue;
                        long st = x.optLong("start_timestamp", 0) * 1000, sp = x.optLong("stop_timestamp", 0) * 1000;
                        String t = text(x.optString("title", ""));
                        if (st > 0 && sp > st && !t.isEmpty()) shows.add(new Guide.Show(st, sp, t));
                    }
                } catch (Exception ignored) {
                }
                synchronized (kept) {
                    kept.put(ch.url, new Object[]{System.currentTimeMillis(), shows});
                }
                Guide.putEvent(ch.url, shows);
            });
        }
        pool.shutdown();
        try {
            pool.awaitTermination(60, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
        }
        pool.shutdownNow();
        int with = 0;
        synchronized (kept) {
            for (M3u.Channel ch : want) {
                Object[] k = kept.get(ch.url);
                if (k != null && !((List<?>) k[1]).isEmpty()) with++;
            }
        }
        Trouble.note("GUIDE", "event channels: " + want.size() + " asked, " + with + " with listings");
    }

    /** Xtream sends listing titles in Base64; some servers plain. */
    private static String text(String s) {
        if (s.isEmpty()) return s;
        try {
            String d = new String(Base64.decode(s, Base64.DEFAULT), StandardCharsets.UTF_8).trim();
            // decoded into readable words: that was it
            if (!d.isEmpty() && d.matches("[\\p{L}\\p{N}\\p{P}\\p{Zs}\\p{S}]+")) return d;
        } catch (IllegalArgumentException ignored) {
        }
        return s.trim();
    }

    static String lower(String s) {
        return s.toLowerCase(Locale.ROOT);
    }
}
