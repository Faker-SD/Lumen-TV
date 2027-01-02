package app.lumen.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The sagas' rules and list, the same as the phone's (saga_test.dart). */
public class SagaRulesTest {
    private static SagaRules.Title title(String id, String type, String name, int year, int season) {
        return new SagaRules.Title(id + ":" + season, id, type, name, year, season);
    }

    private static CalendarData.Ep ep(int s, int e, String d) {
        return new CalendarData.Ep("x:" + s + ":" + e, s, e, "", "", d);
    }

    private static List<SagaRules.Saga> list() throws Exception {
        File f = new File("launcher/src/main/assets/sagas.json");
        if (!f.exists()) f = new File("../launcher/src/main/assets/sagas.json");
        return SagaRules.parse(new String(Files.readAllBytes(f.toPath()), "UTF-8"));
    }

    @Test
    public void theList() throws Exception {
        List<SagaRules.Saga> l = list();
        assertTrue(l.size() > 200);
        for (SagaRules.Saga s : l) {
            assertTrue(s.id, Arrays.asList("Superheroes", "Anime", "Action", "Sci-fi and fantasy", "Horror", "Family", "Comedy and romance", "Series").contains(s.group));
            Set<String> all = new HashSet<>();
            for (SagaRules.Title t : s.titles()) assertTrue(s.id, all.add(t.key));
            for (SagaRules.Route r : s.routes) {
                Set<String> his = new HashSet<>();
                for (SagaRules.Title t : r.titles()) his.add(t.key);
                assertEquals(s.id, all, his);
                for (SagaRules.Chapter c : r.chapters) assertFalse(c.years().isEmpty());
            }
        }
    }

    @Test
    public void seasons() {
        Map<Integer, List<String>> out = SagaRules.seasonsOut(Arrays.asList(ep(0, 1, "2020-01-01"), ep(1, 2, "2020-01-08"), ep(1, 1, "2020-01-01"), ep(2, 1, "2021-01-01"), ep(2, 2, "2027-05-01")), 20270114);
        assertEquals(Arrays.asList("x:1:1", "x:1:2"), out.get(1));
        assertEquals(Collections.singletonList("x:2:1"), out.get(2));
        SagaRules.Title one = title("x", "series", "X", 2020, 1), whole = title("x", "series", "X", 2020, 0);
        assertEquals(0.5f, SagaRules.done(one, Collections.singleton("x:1:1"), out, 0), 0.001f);
        assertEquals(1f, SagaRules.done(one, Collections.singleton("x:1:2"), out, 0), 0.001f);
        assertEquals(1 / 3f, SagaRules.done(whole, Collections.singleton("x:1:1"), out, 0), 0.001f);
        assertEquals(0f, SagaRules.done(whole, Collections.singleton("x:1:1"), null, 0), 0.001f);
        SagaRules.Title film = title("tt1", "movie", "F", 2000, 0);
        assertEquals(1f, SagaRules.done(film, Collections.singleton("tt1"), null, 0), 0.001f);
        assertEquals(0.99f, SagaRules.done(film, Collections.<String>emptySet(), null, 1), 0.001f);
    }

    @Test
    public void anotherTitle() {
        SagaRules.Title t = title("tt1", "movie", "The Matrix Reloaded", 2003, 0);
        assertTrue(SagaRules.same(t, "Matrix recargado", "2003"));
        assertTrue(SagaRules.same(t, "The Matrix Reloaded", "2010"));
        assertFalse(SagaRules.same(t, "Cooking at home", "2010"));
        assertTrue(SagaRules.same(t, "Anything", ""));
        assertTrue(SagaRules.same(title("a", "series", "Breaking Bad", 2012, 5), "Otra", "2008-2013"));
    }

    @Test
    public void anEpisodeSaysItsSeriesAndItsSeason() {
        java.util.Set<String> had = SagaRules.seasonsSeen(new java.util.HashSet<>(Arrays.asList("tt0108778:8:5", "tt0075148", "iptv:x", "kitsu:12:3")));
        assertEquals(new java.util.HashSet<>(Arrays.asList("tt0108778", "tt0108778:8", "kitsu", "kitsu:12")), had);
    }
}
