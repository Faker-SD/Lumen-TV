package app.lumen.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.junit.Test;

/** The larger picture chosen, the same as the phone's (wide_pick_test.dart). */
public class WidePickTest {
    private static String b(String n, int w, double v, String lang) {
        return "{\"file_path\":\"/" + n + ".jpg\",\"width\":" + w + ",\"height\":" + w * 9 / 16 + ",\"vote_average\":" + v + ",\"vote_count\":9,\"iso_639_1\":" + (lang == null ? "null" : "\"" + lang + "\"") + "}";
    }

    @Test
    public void theBestLikedOfTheLargeElseTheWidest() throws Exception {
        assertEquals("/b.jpg", WidePick.best(new JSONArray("[" + b("small", 1280, 9, null) + "," + b("a", 1920, 5, null) + "," + b("b", 3840, 7, null) + "," + b("words", 3840, 10, "en") + "]")).path);
        WidePick w = WidePick.best(new JSONArray("[" + b("s", 720, 9, null) + "," + b("m", 1280, 2, null) + "]"));
        assertEquals("/m.jpg", w.path);
        assertEquals(1280, w.width);
        assertNull(WidePick.best(null));
    }

    @Test
    public void onlyWhatMayBeSmallIsAskedAbout() {
        assertFalse(WidePick.mayBeSmall("https://image.tmdb.org/t/p/original/x.jpg", "2024"));
        assertTrue(WidePick.mayBeSmall("https://image.tmdb.org/t/p/original/x.jpg", "1986"));
        assertTrue(WidePick.mayBeSmall("https://images.metahub.space/background/medium/tt1/img", "2024"));
    }
}
