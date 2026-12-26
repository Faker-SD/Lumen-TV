package app.lumen.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** How things play here: what's kept, which sources go last for it, and that no address or title is ever in it. */
public class PlayLogTest {
    private static final long NOW = 1_800_000_000_000L, HOUR = 3_600_000L;

    private static PlayLog.Try one(String addon, String server, int openMs, long ago) {
        PlayLog.Try t = new PlayLog.Try();
        t.at = NOW - ago;
        t.kind = "film";
        t.addon = addon;
        t.server = server;
        t.openMs = openMs;
        return t;
    }

    @Test
    public void aServerThatKeepsFailingIsBad() {
        List<PlayLog.Try> l = new ArrayList<>();
        l.add(one("A", "s1", -1, 3 * HOUR));
        l.add(one("A", "s1", -1, 2 * HOUR));
        assertFalse("two tries say nothing", PlayLog.bad(l, "A", "s1", NOW));
        l.add(one("A", "s1", 2_000, HOUR));
        assertTrue(PlayLog.bad(l, "A", "s1", NOW));
        assertFalse("another server of the same add-on", PlayLog.bad(l, "A", "s2", NOW));
        assertFalse("another add-on", PlayLog.bad(l, "B", "s1", NOW));
        for (int i = 0; i < 4; i++) l.add(one("A", "s1", 1_500, HOUR / 2));
        assertFalse("well again", PlayLog.bad(l, "A", "s1", NOW));
    }

    @Test
    public void slowIsAsBadAndOldIsForgotten() {
        List<PlayLog.Try> l = new ArrayList<>();
        for (int i = 0; i < 3; i++) l.add(one("A", "s", PlayLog.SLOW_MS, HOUR));
        assertTrue(PlayLog.bad(l, "A", "s", NOW));
        List<PlayLog.Try> old = new ArrayList<>();
        for (int i = 0; i < 5; i++) old.add(one("A", "s", -1, 20 * 24 * HOUR));
        assertFalse(PlayLog.bad(old, "A", "s", NOW));
        assertEquals("", PlayLog.summary(old, NOW));
    }

    @Test
    public void keptAndReadBack() {
        PlayLog.Try t = one("My | add\non", "ab12", 2_345, 0);
        t.stops = 2;
        t.stoppedMs = 9_000;
        PlayLog.Try b = PlayLog.Try.of(t.line());
        assertEquals("My   add on", b.addon);
        assertEquals(2_345, b.openMs);
        assertEquals(2, b.stops);
        assertEquals(9_000, b.stoppedMs);
        assertEquals(null, PlayLog.Try.of("rubbish"));
        String s = PlayLog.summary(java.util.Collections.singletonList(b), NOW);
        assertTrue(s, s.startsWith("film: 1 tried, 0 never opened; opened in 2.3 s"));
        assertTrue(s, s.contains("1 stopped to load, 2 times, 4.5 s each"));
        assertFalse("the server isn't told", s.contains("ab12"));
    }

    @Test
    public void aServerIsOnlyANumber() {
        String a = PlayLog.server("http://joe:s3cret@Prov.example.test:8080/live/joe/s3cret/1.ts");
        assertEquals(a, PlayLog.server("https://prov.example.test:8080?x=1"));
        assertFalse(a.contains("prov") || a.contains("joe"));
        assertEquals("", PlayLog.server("xtream:abc:12"));
        assertEquals("", PlayLog.server(null));
    }

    @Test
    public void daysLeftOnAnAccount() {
        assertEquals(3, CheckUp.daysLeft(String.valueOf((NOW + 3 * 24 * HOUR + HOUR) / 1000), NOW));
        assertEquals(0, CheckUp.daysLeft(String.valueOf((NOW - HOUR) / 1000), NOW));
        assertEquals(-1, CheckUp.daysLeft("null", NOW));
        assertEquals(-1, CheckUp.daysLeft("0", NOW));
    }

    @Test
    public void theNewestOfTheTvsOwn() throws Exception {
        String apk = "\"assets\":[{\"name\":\"Lumen.apk\",\"browser_download_url\":\"https://x.test/a.apk\",\"size\":1}]";
        JSONArray all = new JSONArray("[{\"tag_name\":\"mobile-v9.0\"," + apk + "},{\"tag_name\":\"v5.9\"," + apk + "},{\"tag_name\":\"v5.81\",\"prerelease\":true," + apk
                + "},{\"tag_name\":\"v5.99\",\"draft\":true," + apk + "},{\"tag_name\":\"v5.98\",\"assets\":[]}]");
        assertEquals("5.81", Updater.newest(all).version);
        assertEquals(null, Updater.newest(new JSONArray()));
    }
}
