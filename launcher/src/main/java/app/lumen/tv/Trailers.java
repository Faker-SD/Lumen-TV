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

    /** The same picture larger, for a whole screen (the owner, 2026-12-28): at 1080p in H.264, and the best there is up to 1440p. */
    private static final Map<String, String> large = new java.util.concurrent.ConcurrentHashMap<>(), best_ = new java.util.concurrent.ConcurrentHashMap<>();
    /** How many dots across the best of each is. */
    private static final Map<String, Integer> across = new java.util.concurrent.ConcurrentHashMap<>();

    /** Trailer {@code ytId} at 1080p, once {@link #videoUrl} found it; null when it has none. */
    static String largeUrl(String ytId) {
        return ytId == null ? null : large.get(ytId);
    }

    /** The sharpest of it this TV's own chip can play; null when nothing is sharper than {@link #videoUrl}'s. */
    static String sharpUrl(String ytId) {
        return ytId == null ? null : best_.get(ytId);
    }

    static int across(String ytId) {
        Integer n = ytId == null ? null : across.get(ytId);
        return n == null ? 0 : n;
    }

    private static Boolean vp9;

    /** Whether the TV's chip plays VP9 at 1440p (in software it would stutter). */
    private static boolean vp9() {
        if (vp9 != null) return vp9;
        boolean can = false;
        try {
            for (android.media.MediaCodecInfo i : new android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                String n = i.getName().toLowerCase(java.util.Locale.ROOT);
                if (i.isEncoder() || n.startsWith("omx.google.") || n.startsWith("c2.android.") || n.contains(".sw.") || n.contains("ffmpeg")) continue;
                for (String t : i.getSupportedTypes()) {
                    if (!t.equalsIgnoreCase("video/x-vnd.on2.vp9")) continue;
                    android.media.MediaCodecInfo.VideoCapabilities v = i.getCapabilitiesForType(t).getVideoCapabilities();
                    can |= v != null && v.isSizeSupported(2560, 1440);
                }
            }
        } catch (RuntimeException ignored) {
            // not known: H.264 only
        }
        vp9 = can;
        return can;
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
            int bestH = -1, largeW = 0, topW = 0;
            String topIs = "";
            List<VideoStream> only = info.getVideoOnlyStreams();
            for (VideoStream v : only) {
                if (!v.isUrl() || v.getDeliveryMethod() != DeliveryMethod.PROGRESSIVE_HTTP) continue;
                int h = v.getHeight(), w = v.getWidth() > 0 ? v.getWidth() : h * 16 / 9;
                String codec = v.getCodec() == null ? "" : v.getCodec();
                boolean h264 = v.getFormat() == MediaFormat.MPEG_4 && codec.startsWith("avc1");
                // not its HDR (profile 2)
                boolean vp = v.getFormat() == MediaFormat.WEBM && codec.startsWith("vp") && !codec.startsWith("vp9.2") && !codec.startsWith("vp09.02") && vp9();
                if (h264 && w <= 1920 && w > largeW) {
                    largeW = w;
                    large.put(ytId, v.getContent());
                }
                // the widest up to 1440p; of two as wide, VP9, cleaner at YouTube's rates
                if ((h264 || vp) && w <= 2560 && (w > topW || w == topW && vp)) {
                    topW = w;
                    topIs = w + "x" + h + " " + codec;
                    best_.put(ytId, v.getContent());
                }
                if (v.getFormat() != MediaFormat.MPEG_4) continue;
                // 720p at most here: a card is small
                if (h > 720) continue;
                if (h > bestH) {
                    bestH = h;
                    best = v.getContent();
                }
            }
            across.put(ytId, topW);
            Trouble.note("TRAILER", topW == 0 ? "only a small one given, of " + only.size() : topIs + ", of " + only.size());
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
            // a trailer YouTube won't give, or an older TV without what the reader needs: the picture stays. Its page left
            // while it was read isn't trouble
            if (!Thread.currentThread().isInterrupted() && !(e instanceof java.io.InterruptedIOException && !(e instanceof java.net.SocketTimeoutException)))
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
