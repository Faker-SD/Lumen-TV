package app.lumen.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The report goes on a public page: nothing in it may say whose lists these are, wherever the words came from. */
public class PublicReportTest {
    private static void gone(String said, String... secrets) {
        String out = PublicReport.clean(said);
        for (String s : secrets) assertFalse(s + " left in: " + out, out.contains(s));
    }

    @Test
    public void nothingOfTheOwnersIsLeft() {
        gone("java.io.FileNotFoundException: http://prov.example.test:8080/live/joe/s3cret/12.ts", "prov", "joe", "s3cret");
        gone("java.net.UnknownHostException: Unable to resolve host \"prov.example.test\": No address associated with hostname", "prov");
        gone("java.net.ConnectException: Failed to connect to prov.example.test/10.2.3.4:8080", "prov", "10.2");
        gone("failed to connect to /192.168.1.20 (port 80) from /192.168.1.7 (port 4000)", "192.168");
        gone("java.io.IOException: unexpected end on prov.example.test:8080", "prov");
        gone("GET /player_api.php?username=joe&password=s3cret", "joe", "s3cret");
        gone("/movie/joe/s3cret/99.mkv", "joe", "s3cret");
        gone("{\"password\":\"hunter2\",\"user\":\"joe\"} Authorization: Bearer abc.def", "hunter2", "joe", "abc.def");
        gone("me@example.test mac 00:1A:79:aa:bb:cc", "me@", "1A:79");
    }

    @Test
    public void whatWentWrongStays() {
        String trace = "java.lang.NullPointerException: Attempt to invoke virtual method 'int android.view.View.getId()' on a null object reference\n"
                + "    at app.lumen.tv.HomeActivity$$ExternalSyntheticLambda3.run(D8$$SyntheticClass:0)\n    at java.lang.Thread.run(Thread.java:920)";
        assertEquals(trace, PublicReport.clean(trace));
        String note = "stale at 12:34:56, 1.5 s; Lumen 5.74; stream error ERROR_CODE_IO http 403";
        assertEquals(note, PublicReport.clean(note));
    }

    @Test
    public void theIssueFitsAndLeavesOutTheOldest() {
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < 60; i++) parts.add("problem " + i + " " + String.join("", Collections.nCopies(30, "```@words ")));
        String url = PublicReport.issue("https://github.com/o/r", "t", "TV: x", parts, s -> s.replace(" ", "%20").replace("\n", "%0A"));
        assertTrue(url.length() <= PublicReport.MOST);
        assertTrue(url.contains("problem%200%20") && !url.contains("problem%2059%20") && url.contains("older%20left%20out"));
        assertEquals("only the block's own two fences", 3, url.split("```", -1).length);
    }
}
