package app.lumen.tv;

import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;
import java.util.Map;

/**
 * Play quicker (the owner, 2026-12-22, as on the phone and the PC): the best three sources are asked at once for
 * their first byte, and when the best hasn't answered within 1.2 s, the first that did goes first. Nothing is kept
 * or logged of them (a link can hold a password). Called off the main thread.
 */
final class SourceRace {
    private SourceRace() {
    }

    static void order(List<PlayVideo.Item> links) {
        final int n = Math.min(3, links.size());
        if (n < 2) return;
        final long[] at = new long[n];
        final long start = android.os.SystemClock.uptimeMillis();
        Thread[] ts = new Thread[n];
        for (int i = 0; i < n; i++) {
            final int k = i;
            final PlayVideo.Item it = links.get(i);
            ts[i] = new Thread(() -> {
                if (answers(it)) at[k] = android.os.SystemClock.uptimeMillis();
            }, "race");
            ts[i].start();
        }
        try {
            // the best one's grace
            ts[0].join(1_200);
            if (at[0] > 0) return;
            // the others, 3 s more at most
            long until = start + 4_000;
            while (android.os.SystemClock.uptimeMillis() < until) {
                int first = -1;
                for (int i = 1; i < n; i++) if (at[i] > 0 && (first < 0 || at[i] < at[first])) first = i;
                if (first > 0) {
                    links.add(0, links.remove(first));
                    return;
                }
                if (at[0] > 0) return;
                Thread.sleep(50);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static boolean answers(PlayVideo.Item it) {
        return answers(it.url, it.headers);
    }

    /** Its first byte asked for: whether it answers, and its server is awake when the player asks. */
    static boolean answers(String url, Map<String, String> headers) {
        HttpURLConnection h = null;
        try {
            if (url == null || !url.startsWith("http")) return false;
            h = (HttpURLConnection) new URL(url).openConnection();
            h.setConnectTimeout(4_000);
            h.setReadTimeout(4_000);
            h.setInstanceFollowRedirects(true);
            h.setRequestProperty("Range", "bytes=0-0");
            if (headers != null) for (Map.Entry<String, String> e : headers.entrySet()) h.setRequestProperty(e.getKey(), e.getValue());
            int code = h.getResponseCode();
            return code > 0 && code < 400;
        } catch (Exception e) {
            return false;
        } finally {
            if (h != null) h.disconnect();
        }
    }
}
