package app.lumen.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The Sports tab's scoreboard reading and channel finding, and Xtream logins kept out of addresses and errors. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, application = AuraApp.class)
public class SportsXtreamTest {
    private static M3u.Channel ch(String name, String group) {
        M3u.Channel c = new M3u.Channel();
        c.name = name;
        c.group = group;
        c.url = "http://x/" + name.hashCode();
        return c;
    }

    @Test
    public void scoreboardAndChannels() throws Exception {
        String body = "{\"events\":[{\"id\":\"401\",\"competitions\":[{\"id\":\"401\",\"date\":\"2026-11-28T01:30Z\","
                + "\"status\":{\"type\":{\"state\":\"in\",\"shortDetail\":\"Q3 4:12\"}},\"broadcasts\":[{\"names\":[\"ESPN\",\"ESPN Deportes\"]}],"
                + "\"competitors\":[{\"homeAway\":\"home\",\"score\":\"88\",\"team\":{\"displayName\":\"Los Angeles Lakers\",\"abbreviation\":\"LAL\"}},"
                + "{\"homeAway\":\"away\",\"score\":\"91\",\"team\":{\"displayName\":\"Boston Celtics\",\"abbreviation\":\"BOS\"}}]}]}]}";
        List<Sports.Game> g = Sports.parse(new Sports.League("basketball/nba", "NBA", "Basketball"), body);
        assertEquals(1, g.size());
        assertTrue(g.get(0).live());
        assertEquals("91", g.get(0).awayScore);
        List<M3u.Channel> list = Arrays.asList(ch("US: ESPN FHD", "Sports"), ch("ESPN 2", "Sports"), ch("ESPN Deportes HD", "Latino"),
                ch("NBA 01: Celtics vs Lakers", "NBA"), ch("CNN", "News"));
        List<String> names = new ArrayList<>();
        for (M3u.Channel c : Sports.channelsFor(g.get(0), list)) names.add(c.name);
        assertEquals("NBA 01: Celtics vs Lakers", names.get(0));
        assertTrue(names.contains("US: ESPN FHD") && names.contains("ESPN Deportes HD"));
        assertFalse(names.contains("ESPN 2") || names.contains("CNN"));
    }

    /** The channel named for the game before the ones the owner pinned or moved, which stay after it (2026-12-26). */
    @Test
    public void thisGameFirst() {
        Sports.Game g = new Sports.Game();
        g.league = "Premier League";
        g.sport = "soccer";
        g.home = "Aston Villa";
        g.away = "Leeds United";
        g.state = "in";
        g.startMs = System.currentTimeMillis() - 30 * 60_000L;
        M3u.Channel pinned = ch("UK: SKY SPORTS MAIN EVENT", "UK"), moved = ch("UK: TNT SPORTS 1", "UK");
        List<M3u.Channel> list = Arrays.asList(pinned, moved, ch("PPV 07: Aston Villa vs Leeds United", "PPV"), ch("PPV 08: Chelsea vs Everton", "PPV"));
        Sports.pins = java.util.Collections.singletonMap(pinned.url, java.util.Collections.singleton(Pins.LEAGUE + g.league));
        Sports.orders.put(g.league, Arrays.asList(moved.url));
        try {
            List<String> names = new ArrayList<>();
            for (Sports.Feed f : Sports.feeds(g, list)) names.add(f.name);
            assertTrue(names.toString(), names.get(0).contains("Aston Villa vs Leeds"));
            assertTrue(names.toString(), names.toString().contains("SKY SPORTS") && names.toString().contains("TNT SPORTS"));
            assertFalse(names.toString(), names.toString().contains("Everton"));
        } finally {
            Sports.pins = new java.util.HashMap<>();
            Sports.orders.remove(g.league);
        }
    }

    @Test
    public void xtreamLoginStaysOut() {
        assertEquals("http://h:80", M3u.xtreamServer("http://h:80/get.php?username=a&password=b"));
        List<M3u.Playlist> lists = Arrays.asList(new M3u.Playlist("abc", "Mine", "http://h:8080", "xtream", "me", "secret"));
        assertEquals("http://h:8080/live/me/secret/123.m3u8", M3u.resolve(lists, "xtream:abc:123"));
        assertFalse(lists.get(0).where().contains("secret"));
        assertFalse(PlayNet.clean("http://h/player_api.php?username=me&password=secret").contains("secret"));
        assertFalse(PlayNet.clean("http://h/live/me/secret/1.m3u8").contains("secret"));
    }
}
