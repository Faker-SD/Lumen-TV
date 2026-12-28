package app.lumen.tv;

import org.schabi.newpipe.extractor.MediaFormat;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.downloader.Downloader;
import org.schabi.newpipe.extractor.downloader.Request;
import org.schabi.newpipe.extractor.downloader.Response;
import org.schabi.newpipe.extractor.stream.DeliveryMethod;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.VideoStream;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;
import java.util.Map;

/**
 * A title's YouTube trailer as a link Lumen's own player plays, muted, over a card (as Nuvio's; the owner,
 * 2026-12-03). NewPipe's extractor reads YouTube's page for it: no YouTube player, which froze the TV
 * (2026-12-01). Only the picture is wanted, so a video-only stream, the sharpest up to 1080p in MP4.
 */
final class Trailers {
    private Trailers() { }

    private static volatile boolean ready;
    /** Links found, by video id, with when: YouTube's links last some hours; an hour here. */
    private static final Map<String, Object[]> found = new java.util.concurrent.ConcurrentHashMap<>();
    /** Each trailer's sound alone, beside its video-only picture: Volume up turns it on (the owner, 2026-12-03). */
    private static final Map<String, String> sound = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * What a trailer's link is asked with: YouTube gives links for the app NewPipe spoke as (visionOS), and a
     * player saying otherwise was slowed after a few seconds (the trailers stopped, the owner, 2026-12-03).
     */
    static Map<String, String> headers(String url) {
        Map<String, String> h = new java.util.HashMap<>();
        try {
            if (url != null && org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper.isVisionOsStreamingUrl(url))
                h.put("User-Agent", org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper.getVisionOsUserAgent(null));
        } catch (Throwable ignored) {
        }
        return h;
    }

    /** Trailer {@code ytId}'s sound (an M4A), once {@link #videoUrl} found its picture; null when none. */
    static String soundUrl(String ytId) {
        return ytId == null ? null : sound.get(ytId);
    }

    /** The same picture at 1080p (H.264), for a title's page alone, full screen (the owner, 2026-12-28: as sharp as that). */
    private static final Map<String, String> sharp = new java.util.concurrent.ConcurrentHashMap<>();

    /** Trailer {@code ytId} at 1080p, once {@link #videoUrl} found it; null when it has none. */
    static String sharpUrl(String ytId) {
        return ytId == null ? null : sharp.get(ytId);
    }

    private static synchronized void init() {
        if (ready) return;
        NewPipe.init(new Net());
        ready = true;
    }

    private static final Object ONE = new Object();

    static String videoUrl(String ytId) {
        return videoUrl(ytId, () -> false);
    }

    /**
     * The trailer {@code ytId}'s picture as a link; null when YouTube gives none, or when {@code gone} says the
     * card was left meanwhile. One at a time: each reads YouTube's page, heavy, and cards passed over quickly
     * read several together until Lumen ran out of memory (the owner, 2026-12-03). Off the main thread.
     */
    static String videoUrl(String ytId, java.util.function.BooleanSupplier gone) {
        if (ytId == null || ytId.isEmpty()) return null;
        Object[] had = found.get(ytId);
        if (had != null && System.currentTimeMillis() - (Long) had[1] < 3600_000L) return (String) had[0];
        synchronized (ONE) {
            had = found.get(ytId);
            if (had != null) return (String) had[0];
            if (gone.getAsBoolean() || refused.contains(ytId)) return null;
            return read(ytId);
        }
    }

    /** Trailers YouTube won't give without signing in (an age limit, a country): not read again this run. */
    private static final java.util.Set<String> refused = java.util.concurrent.ConcurrentHashMap.newKeySet();

    static boolean refused(String ytId) {
        return refused.contains(ytId);
    }

    private static String read(String ytId) {
        String best = null;
        try {
            init();
            StreamInfo info = StreamInfo.getInfo("https://www.youtube.com/watch?v=" + ytId);
            int bestH = -1;
            List<VideoStream> only = info.getVideoOnlyStreams();
            for (VideoStream v : only) {
                if (!v.isUrl() || v.getDeliveryMethod() != DeliveryMethod.PROGRESSIVE_HTTP) continue;
                if (v.getFormat() != MediaFormat.MPEG_4) continue;
                int h = v.getHeight();
                // 720p at most: YouTube sends a sharper one slower than it plays, and it stopped after a few seconds
                // (the owner, 2026-12-03); a card is small
                if (h > 720) {
                    String codec = v.getCodec();
                    if (h <= 1080 && codec != null && codec.startsWith("avc1")) sharp.put(ytId, v.getContent());
                    continue;
                }
                if (h > bestH) {
                    bestH = h;
                    best = v.getContent();
                }
            }
            if (best != null) {
                int bestA = -1;
                for (org.schabi.newpipe.extractor.stream.AudioStream a : info.getAudioStreams()) {
                    if (!a.isUrl() || a.getDeliveryMethod() != DeliveryMethod.PROGRESSIVE_HTTP || a.getFormat() != MediaFormat.M4A) continue;
                    if (a.getAverageBitrate() > bestA) {
                        bestA = a.getAverageBitrate();
                        sound.put(ytId, a.getContent());
                    }
                }
            }
            // none of those: a stream with sound too (YouTube's are 360p)
            if (best == null) for (VideoStream v : info.getVideoStreams()) {
                if (v.isUrl() && v.getDeliveryMethod() == DeliveryMethod.PROGRESSIVE_HTTP) {
                    best = v.getContent();
                    break;
                }
            }
        } catch (org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException e) {
            // nothing wrong in Lumen: the title's next trailer, else its picture
            refused.add(ytId);
            best = null;
        } catch (Throwable e) {
            // a trailer YouTube won't give, or an older TV without what the reader needs: the picture stays
            Trouble.caught("trailer", e);
            best = null;
        }
        if (best != null) found.put(ytId, new Object[]{best, System.currentTimeMillis()});
        return best;
    }

    /** NewPipe's requests, made with Android's own connection. */
    private static final class Net extends Downloader {
        @Override
        public Response execute(Request r) throws java.io.IOException {
            HttpURLConnection c = (HttpURLConnection) new URL(r.url()).openConnection();
            c.setConnectTimeout(10_000);
            c.setReadTimeout(15_000);
            c.setInstanceFollowRedirects(true);
            c.setRequestMethod(r.httpMethod());
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0");
            for (Map.Entry<String, List<String>> h : r.headers().entrySet()) {
                for (String v : h.getValue()) c.addRequestProperty(h.getKey(), v);
            }
            byte[] send = r.dataToSend();
            if (send != null) {
                c.setDoOutput(true);
                try (OutputStream o = c.getOutputStream()) {
                    o.write(send);
                }
            }
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String body = "";
            if (in != null) {
                try (InputStream i = in) {
                    ByteArrayOutputStream b = new ByteArrayOutputStream();
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = i.read(buf)) > 0) b.write(buf, 0, n);
                    body = b.toString("UTF-8");
                }
            }
            Map<String, List<String>> heads = new java.util.HashMap<>();
            for (Map.Entry<String, List<String>> h : c.getHeaderFields().entrySet()) if (h.getKey() != null) heads.put(h.getKey(), h.getValue());
            String at = c.getURL().toString(), said = c.getResponseMessage();
            c.disconnect();
            return new Response(code, said, heads, body, at);
        }
    }
}
