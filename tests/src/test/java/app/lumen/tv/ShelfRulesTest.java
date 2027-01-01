package app.lumen.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The Library's lists, by the same rules as the phone's (shelf_test.dart). */
public class ShelfRulesTest {
    private static final int TODAY = 20270114;

    private static ShelfRules.Mark mark(String l, long at) {
        return new ShelfRules.Mark(l, at, "series", "X", "");
    }

    private static CalendarData.Ep ep(int s, int e, String d) {
        return new CalendarData.Ep("x:" + s + ":" + e, s, e, "", "", d);
    }

    @Test
    public void byItselfAndByHand() {
        assertEquals("plan", ShelfRules.of(null, 0, true, false, false));
        assertEquals("watching", ShelfRules.of(null, 5, true, true, false));
        assertEquals("completed", ShelfRules.of(null, 5, true, true, true));
        assertNull(ShelfRules.of(null, 0, false, false, false));
        assertEquals("hold", ShelfRules.of(mark("hold", 10), 5, true, true, false));
        assertEquals("watching", ShelfRules.of(mark("dropped", 10), 11, true, true, false));
        assertEquals("plan", ShelfRules.of(mark("", 10), 5, true, false, false));
        assertNull(ShelfRules.of(mark("off", 10), 5, false, true, true));
        assertEquals("plan", ShelfRules.of(mark("a list of later", 10), 5, true, false, false));
    }

    @Test
    public void toItsEnd() {
        List<CalendarData.Ep> over = new ArrayList<>();
        over.add(ep(0, 9, "2026-12-01"));
        over.add(ep(1, 1, "2001-01-01"));
        over.add(ep(1, 2, "2001-01-08"));
        assertEquals("x:1:2", ShelfRules.lastOut(over, TODAY).id);
        assertTrue(ShelfRules.seenToTheEnd(over, TODAY, Collections.singleton("x:1:2")));
        assertFalse(ShelfRules.seenToTheEnd(over, TODAY, Collections.singleton("x:1:1")));
        over.add(ep(2, 1, "2027-03-01"));
        assertFalse(ShelfRules.seenToTheEnd(over, TODAY, Collections.singleton("x:1:2")));
        assertFalse(ShelfRules.seenToTheEnd(new ArrayList<>(), TODAY, Collections.singleton("x:1:2")));
    }

    @Test
    public void twoDevices() throws Exception {
        Map<String, ShelfRules.Mark> a = new HashMap<>(), b = new HashMap<>();
        a.put("x", mark("hold", 10));
        a.put("y", mark("plan", 3));
        b.put("x", mark("dropped", 12));
        b.put("z", mark("completed", 1));
        Map<String, ShelfRules.Mark> j = ShelfRules.join(a, b);
        assertEquals("dropped", j.get("x").list);
        assertEquals(3, j.size());
        assertTrue(ShelfRules.same(j, ShelfRules.read(new JSONObject(ShelfRules.write(j).toString()))));
        assertFalse(ShelfRules.same(j, b));
        assertTrue(ShelfRules.read(new JSONObject("{\"x\":\"broken\",\"y\":[1]}")).isEmpty());
        // as the phone writes it
        assertEquals("hold", ShelfRules.read(new JSONObject("{\"tt1\":[\"hold\",7,\"series\",\"N\",\"\"]}")).get("tt1").list);
    }

    @Test
    public void onlyFilmsCount() {
        assertTrue(Seen.film("tt0108778"));
        assertTrue(Seen.film("tmdb:55"));
        assertFalse(Seen.film("match-77"));
    }
}
