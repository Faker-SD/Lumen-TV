package app.lumen.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;
import java.util.TreeMap;

/** The calendar's rules: which day, what stands out, whole weeks. The same as the phone's calendar_test.dart. */
public class CalendarDataTest {
    private TimeZone was;

    @Before
    public void zone() {
        was = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"));
    }

    @After
    public void back() {
        TimeZone.setDefault(was);
    }

    private static CalendarData.Show show(String id, String type, Object[]... eps) {
        CalendarData.Show s = new CalendarData.Show(id, type, id, "p", "b");
        for (Object[] e : eps) s.eps.add(new CalendarData.Ep(id + ":" + e[0] + ":" + e[1], (int) e[0], (int) e[1], "", "", (String) e[2]));
        return s;
    }

    @Test
    public void dayItComesOut() {
        assertEquals(20270114, CalendarData.airDay("2027-01-14"));
        assertEquals(20270114, CalendarData.airDay("2027-01-14T00:00:00.000Z"));
        // 9 pm in New York on the 14th
        assertEquals(20270114, CalendarData.airDay("2027-01-15T02:00:00.000Z"));
        assertEquals(20270114, CalendarData.airDay("2027-01-14T21:00:00-05:00"));
        assertEquals(0, CalendarData.airDay(""));
        assertEquals(0, CalendarData.airDay("soon"));
        assertEquals(0, CalendarData.airDay(null));
    }

    @Test
    public void togetherAndFirst() {
        List<CalendarData.Show> l = new ArrayList<>();
        l.add(show("a", "series", new Object[]{2, 4, "2027-01-14"}, new Object[]{0, 1, "2027-01-14"}));
        l.add(show("z", "series", new Object[]{1, 2, "2027-01-14"}, new Object[]{1, 1, "2027-01-14"}));
        l.add(show("f", "movie", new Object[]{0, 0, "2027-02-03"}));
        TreeMap<Integer, List<CalendarData.Airing>> d = CalendarData.airings(l);
        List<CalendarData.Airing> day = d.get(20270114);
        assertEquals(2, day.size());
        assertEquals("z", day.get(0).show.id);
        assertEquals(CalendarData.PREMIERE, day.get(0).tag());
        assertEquals("S1 E1\u2013E2", day.get(0).code());
        assertEquals("S2 E4", day.get(1).code());
        assertEquals(CalendarData.NONE, day.get(1).tag());
        assertEquals(CalendarData.FILM, d.get(20270203).get(0).tag());
    }

    @Test
    public void wholeWeeks() {
        int[] m = CalendarData.monthDays(20270114, 1);
        assertEquals(42, m.length);
        assertEquals(20261227, m[0]);
        assertEquals(20270206, m[41]);
        assertEquals(20261228, CalendarData.monthDays(20270114, 2)[0]);
        // the month the clocks change
        int[] mar = CalendarData.monthDays(20270301, 1);
        for (int i = 1; i < mar.length; i++) assertEquals(1, CalendarData.daysTo(mar[i], mar[i - 1]));
        assertEquals(20270101, CalendarData.month(20261231, 1));
        assertEquals(20261201, CalendarData.month(20270114, -1));
    }

    @Test
    public void keptTheSame() throws Exception {
        CalendarData.Show s = show("a", "series", new Object[]{2, 4, "2027-01-14"});
        s.at = 77;
        CalendarData.Show b = CalendarData.Show.of(new org.json.JSONObject(s.json().toString()));
        assertEquals(77, b.at);
        assertEquals("a:2:4", b.eps.get(0).id);
        assertEquals("2027-01-14", b.eps.get(0).released);
        assertTrue(CalendarData.askAgain(s, 20270101) < CalendarData.askAgain(show("o", "series", new Object[]{1, 1, "2020-01-01"}), 20270101));
        assertFalse(b.film());
    }
}
