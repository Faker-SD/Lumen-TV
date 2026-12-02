package app.lumen.tv;

import org.json.JSONObject;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * An episode's intro, recap and outro times from IntroDB (introdb.app), the community list Nuvio reads: a
 * Skip button over the picture while one plays (owner, 2026-12-01). Only the title's IMDb number and the
 * season and episode are sent; no key, no account.
 */
final class Segments {
    private Segments() { }

    /** Settings → Movies: 0 a Skip button to press, 1 skipped by itself, 2 nothing. */
    static final String MODE = "skip_mode";

    /** One stretch to skip: what it is (intro, recap, outro) and where, in ms. */
    static final class Part {
        final String kind;
        final long from, to;

        Part(String kind, long from, long to) {
            this.kind = kind;
            this.from = from;
            this.to = to;
        }
    }

    private static final Map<String, Part[]> KEPT = new ConcurrentHashMap<>();
    private static final Part[] NONE = new Part[0];

    /**
     * The parts for "tt0108778:5:10" (an episode) or "tt0108778" (a film), off the main thread; empty when
     * none are known or it can't be asked. Kept for the session.
     */
    static Part[] of(String videoId) {
        if (videoId == null || !videoId.startsWith("tt")) return NONE;
        Part[] k = KEPT.get(videoId);
        if (k != null) return k;
        String[] bits = videoId.split(":");
        String url;
        if (bits.length >= 3) {
            if (!bits[1].matches("\\d+") || !bits[2].matches("\\d+")) return NONE;
            url = "https://api.introdb.app/segments?imdb_id=" + bits[0] + "&season=" + bits[1] + "&episode=" + bits[2];
        } else {
            if (!bits[0].matches("tt\\d+")) return NONE;
            url = "https://api.introdb.app/segments?imdb_id=" + bits[0] + "&is_movie=true";
        }
        Part[] out = NONE;
        try {
            JSONObject o = new JSONObject(PlayNet.text(url, 64 * 1024));
            java.util.List<Part> l = new java.util.ArrayList<>();
            for (String kind : new String[]{"recap", "intro", "outro"}) {
                JSONObject s = o.optJSONObject(kind);
                if (s == null) continue;
                long a = s.has("start_ms") ? s.optLong("start_ms") : Math.round(s.optDouble("start_sec", -1) * 1000);
                long b = s.has("end_ms") ? s.optLong("end_ms") : Math.round(s.optDouble("end_sec", -1) * 1000);
                if (a >= 0 && b > a + 2000) l.add(new Part(kind, a, b));
            }
            out = l.toArray(NONE);
        } catch (Exception e) {
            // not known there, or no answer: no Skip button, nothing said (the address isn't logged)
            return NONE;
        }
        KEPT.put(videoId, out);
        return out;
    }
}
