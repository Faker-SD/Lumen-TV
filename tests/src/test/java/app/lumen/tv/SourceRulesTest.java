package app.lumen.tv;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** "First add-on, best quality" (the owner, 2026-12-26: his first add-on had a 4K and its 1080p played). */
public class SourceRulesTest {
    private static String first(String lang, String... names) {
        List<String> l = new ArrayList<>(Arrays.asList(names));
        Collections.sort(l, (a, b) -> SourceRules.sharper(a, b, lang));
        return String.join(" | ", l);
    }

    @Test public void theSharpestFirstTheRestAsTheyWere() {
        assertEquals("4K b | 2160p c | 1080p a | 720p d", first("", "1080p a", "4K b", "2160p c", "720p d"));
    }

    @Test public void oneStillToFetchGoesLast() {
        assertEquals("1080p ⚡ | [RD download] 2160p", first("", "[RD download] 2160p", "1080p ⚡"));
    }

    @Test public void anotherLanguageGoesAfterOneThatSaysNoneDoesNot() {
        assertEquals("4K | 1080p English | 2160p French", first("en", "2160p French", "1080p English", "4K"));
    }
}
