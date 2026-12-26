package app.lumen.tv;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The spotlight's picture: a size that comes quickly first, and the largest only where the screen can show it. */
public class SpotlightSizesTest {
    private static final String T = "https://image.tmdb.org/t/p/", M = "https://images.metahub.space/background/";

    @Test
    public void quickFirst() {
        for (String s : new String[]{"original", "w1280", "w780"}) assertEquals(T + "w1280/a.jpg", Posters.quickest(T + s + "/a.jpg"));
        for (String s : new String[]{"large", "medium", "small"}) assertEquals(M + "medium/tt1/img", Posters.quickest(M + s + "/tt1/img"));
        assertEquals("https://x.test/p.jpg", Posters.quickest("https://x.test/p.jpg"));
        assertEquals("", Posters.quickest(null));
    }

    @Test
    public void largestOnlyWhereItShows() {
        assertEquals(T + "w1280/a.jpg", Posters.bestFor(T + "original/a.jpg", 1280));
        assertEquals(T + "original/a.jpg", Posters.bestFor(T + "w1280/a.jpg", 1920));
        assertEquals(M + "large/tt1/img", Posters.bestFor(M + "medium/tt1/img", 1280));
        assertEquals("https://x.test/p.jpg", Posters.bestFor("https://x.test/p.jpg", 1920));
    }
}
