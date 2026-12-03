package app.lumen.tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;

/**
 * What the home screen's content tabs show as tiles: Live TV (your channels, favourites first),
 * Sports (today's games, live ones first, then your sports channels) and Movies (the first
 * catalogs of your add-ons). Read off the main thread with the pictures fetched and scaled
 * beforehand, so a tile is painted like an app's banner; kept a short while, so switching tabs
 * back and forth is instant.
 */
final class HomeFeeds {
    /** Every content tab's id, and every content tile's tag, starts with this. */
    static final String TAG = "lumen:";
    static final String LIVE = TAG + "live", SPORTS = TAG + "sports", MOVIES = TAG + "movies";
    private static final int LIVE_MAX = 40, SPORT_GAMES = 30, SPORT_CHANNELS = 20, FILM_MAX = 40;
    private static final long FRESH_MS = 5 * 60_000L, SPORTS_FRESH_MS = 60_000L;

    static boolean isTab(String id) {
        return LIVE.equals(id) || SPORTS.equals(id) || MOVIES.equals(id);
    }

    /** One tile. */
    static final class Item {
        /** action, channel, game or film. */
        final String kind, key, title, sub;
        Bitmap art;
        /** action: what it opens (a PlayHub section). */
        int section;
        M3u.Channel channel;
        Sports.Game game;
        Stremio.Preview film;

        Item(String kind, String key, String title, String sub) {
            this.kind = kind;
            this.key = key;
            this.title = title;
            this.sub = sub == null ? "" : sub;
        }

        String tag() {
            return TAG + kind + ":" + key;
        }
    }

    static final class Feed {
        final List<Item> items = new ArrayList<>();
        /** Every channel of the lists, in order: what the player steps through on a channel tile. M3u's own lists, not copies. */
        List<M3u.Channel> channels = new ArrayList<>();
        long at;
    }

    interface Ready {
        void ready(String tab, Feed feed);
    }

    private static final Map<String, Feed> cache = new HashMap<>();
    private static final Map<String, Boolean> loading = new HashMap<>();
    private static ExecutorService worker;
    private static final Handler main = new Handler(Looper.getMainLooper());

    /** What's kept for {@code tab}, or null; asks for it again (once) when missing or stale, {@code then} on the main thread. */
    static synchronized Feed get(Context c, String tab, Ready then) {
        Feed f = cache.get(tab);
        long fresh = SPORTS.equals(tab) ? SPORTS_FRESH_MS : FRESH_MS;
        if ((f == null || System.currentTimeMillis() - f.at > fresh) && !Boolean.TRUE.equals(loading.get(tab))) {
            loading.put(tab, true);
            final Context app = c.getApplicationContext();
            if (worker == null) worker = Compat.pool("home-feeds", 2);
            worker.execute(() -> {
                Feed made;
                try {
                    made = load(app, tab);
                } catch (RuntimeException | OutOfMemoryError e) {
                    made = new Feed();
                    Trouble.caught("home " + tab, e);
                }
                made.at = System.currentTimeMillis();
                final Feed done = made;
                synchronized (HomeFeeds.class) {
                    cache.put(tab, done);
                    loading.put(tab, false);
                }
                main.post(() -> then.ready(tab, done));
            });
        }
        return f;
    }

    /** Forgotten: a list or an add-on changed, or a favourite. */
    static synchronized void forget() {
        cache.clear();
    }

    static synchronized void forget(String tab) {
        cache.remove(tab);
    }

    private static Feed load(Context c, String tab) {
        Feed f = new Feed();
        int artW = 360;
        if (LIVE.equals(tab)) {
            List<M3u.Playlist> lists = M3u.lists(c);
            if (lists.isEmpty()) {
                Item add = new Item("action", "addlist", c.getString(R.string.home_add_channels), c.getString(R.string.home_add_channels_sub));
                add.section = PlayHub.ADDONS;
                f.items.add(add);
                return f;
            }
            f.channels = allChannels(c, lists);
            Item all = new Item("action", "alllive", c.getString(R.string.play_all), c.getString(R.string.play_n_channels, f.channels.size()));
            all.section = PlayHub.LIVE;
            f.items.add(all);
            Set<String> favs = M3u.favourites(c);
            List<M3u.Channel> shown = new ArrayList<>();
            for (M3u.Channel ch : f.channels) if (favs.contains(ch.url) && shown.size() < LIVE_MAX) shown.add(ch);
            for (M3u.Channel ch : f.channels) {
                if (shown.size() >= LIVE_MAX) break;
                if (!favs.contains(ch.url)) shown.add(ch);
            }
            for (M3u.Channel ch : shown) f.items.add(channelItem(ch, favs.contains(ch.url) ? "★  " + ch.group : ch.group, artW));
        } else if (SPORTS.equals(tab)) {
            f.channels = allChannels(c, M3u.lists(c));
            Item every = new Item("action", "allsports", c.getString(R.string.home_all_sports), c.getString(R.string.home_all_sports_sub));
            every.section = PlayHub.SPORTS;
            f.items.add(every);
            // the teams followed on the phone first (today's game or the next one), then today's
            List<Sports.Game> games = new ArrayList<>(Teams.games(c, Sports.today()));
            for (Sports.Game g : Sports.today()) if (!games.contains(g)) games.add(g);
            for (int i = 0; i < games.size() && i < SPORT_GAMES; i++) {
                Sports.Game g = games.get(i);
                Item it = new Item("game", g.id, g.title(), g.league);
                it.game = g;
                f.items.add(it);
            }
            for (M3u.Channel ch : Sports.sportsChannels(f.channels, SPORT_CHANNELS)) f.items.add(channelItem(ch, ch.group, artW));
            if (f.items.size() == 1) {
                Item none = new Item("action", "nosports", c.getString(R.string.home_no_games), c.getString(R.string.home_no_games_sub));
                none.section = PlayHub.LIVE;
                f.items.add(none);
            }
        } else if (MOVIES.equals(tab)) {
            Item every = new Item("action", "allmovies", c.getString(R.string.home_all_movies), c.getString(R.string.play_from_addons));
            every.section = PlayHub.DISCOVER;
            f.items.add(every);
            Item search = new Item("action", "search", c.getString(R.string.play_search), c.getString(R.string.play_from_addons));
            search.section = PlayHub.SEARCH;
            f.items.add(search);
            List<Stremio.Addon> addons = Stremio.installed(c);
            if (addons.isEmpty()) {
                try {
                    Stremio.seed(c);
                } catch (java.io.IOException ignored) {
                }
                addons = Stremio.installed(c);
            }
            Map<String, Stremio.Preview> seen = new LinkedHashMap<>();
            // the first catalogs of each kind: popular films, then popular series, then the rest
            List<Object[]> rows = new ArrayList<>();
            for (Stremio.Addon a : addons) for (Stremio.Catalog k : a.catalogs) if (k.browsable()) rows.add(new Object[]{a, k});
            Collections.sort(rows, (x, y) -> Integer.compare(kindRank(((Stremio.Catalog) x[1]).type), kindRank(((Stremio.Catalog) y[1]).type)));
            // as the phone ordered Movies' rows (its first ones here), without the ones it took off
            final List<String> keys = new ArrayList<>();
            for (Object[] r : rows) keys.add(((Stremio.Addon) r[0]).url + "|" + ((Stremio.Catalog) r[1]).type + "|" + ((Stremio.Catalog) r[1]).id);
            final List<String> phone = new ArrayList<>();
            for (String k : Shelves.layout(c)) {
                String t = Shelves.mine(k, keys);
                if (t != null) phone.add(t);
            }
            final java.util.Set<String> off = new java.util.HashSet<>();
            for (String k : Shelves.off(c)) {
                String t = Shelves.mine(k, keys);
                if (t != null) off.add(t);
            }
            if (!phone.isEmpty()) {
                List<Object[]> kept = new ArrayList<>();
                for (Object[] r : rows) if (!off.contains(((Stremio.Addon) r[0]).url + "|" + ((Stremio.Catalog) r[1]).type + "|" + ((Stremio.Catalog) r[1]).id)) kept.add(r);
                Collections.sort(kept, (x, y) -> {
                    int a = phone.indexOf(((Stremio.Addon) x[0]).url + "|" + ((Stremio.Catalog) x[1]).type + "|" + ((Stremio.Catalog) x[1]).id);
                    int b = phone.indexOf(((Stremio.Addon) y[0]).url + "|" + ((Stremio.Catalog) y[1]).type + "|" + ((Stremio.Catalog) y[1]).id);
                    return (a < 0 ? 9999 : a) - (b < 0 ? 9999 : b);
                });
                rows = kept;
            }
            int per = rows.size() <= 1 ? FILM_MAX : FILM_MAX / Math.min(rows.size(), 3);
            for (int r = 0; r < rows.size() && r < 3 && seen.size() < FILM_MAX; r++) {
                try {
                    List<Stremio.Preview> got = Stremio.catalog((Stremio.Addon) rows.get(r)[0], (Stremio.Catalog) rows.get(r)[1], null, 0);
                    int n = 0;
                    for (Stremio.Preview p : got) {
                        if (n >= per || seen.size() >= FILM_MAX) break;
                        if (seen.put(p.type + p.id, p) == null) n++;
                    }
                } catch (java.io.IOException | RuntimeException ignored) {
                    // that catalog sits this one out
                }
            }
            for (Stremio.Preview p : seen.values()) {
                Item it = new Item("film", p.type + ":" + p.id, p.name, p.year);
                it.film = p;
                it.art = Posters.fetch(p.poster, artW / 2);
                f.items.add(it);
            }
        }
        return f;
    }

    /** One list as it is (shared, no copy); several joined into one, the only copy then. */
    private static List<M3u.Channel> allChannels(Context c, List<M3u.Playlist> lists) {
        if (lists.size() == 1) return M3u.channels(c, lists.get(0));
        List<M3u.Channel> all = new ArrayList<>();
        for (M3u.Playlist p : lists) all.addAll(M3u.channels(c, p));
        return all;
    }

    private static int kindRank(String type) {
        return type.equals("movie") ? 0 : type.equals("series") ? 1 : 2;
    }

    private static Item channelItem(M3u.Channel ch, String sub, int artW) {
        Item it = new Item("channel", Integer.toHexString(ch.url.hashCode()) + ":" + ch.number, ch.name, sub);
        it.channel = ch;
        if (!ch.logo.isEmpty()) it.art = Posters.fetch(ch.logo, artW / 2);
        return it;
    }
}
