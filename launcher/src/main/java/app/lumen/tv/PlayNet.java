package app.lumen.tv;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * The network for Play (add-ons and M3U lists): plain GETs with a browser-like agent, redirects
 * followed across http and https (HttpURLConnection alone won't), size limits so one odd answer
 * can't fill a small TV's memory.
 */
final class PlayNet {
    static final String UA = "Mozilla/5.0 (Linux; Android 9; Android TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Safari/537.36";
    private static final int CONNECT_MS = 12_000, READ_MS = 20_000, MAX_HOPS = 6;

    private PlayNet() { }

    /** Thrown with a short reason a person can read. */
    static final class Failed extends IOException {
        final int code;

        Failed(String why, int code) {
            super(why);
            this.code = code;
        }
    }

    /** An error's words as they may be shown: no login from an address in them. */
    static String clean(String why) {
        if (why == null) return null;
        return why.replaceAll("(?i)(password|username)=[^&\\s]*", "$1=…").replaceAll("/(live|movie|series)/[^/\\s]+/[^/\\s]+/", "/$1/…/…/");
    }

    static HttpURLConnection open(String url, Map<String, String> headers) throws IOException {
        return open(url, headers, READ_MS);
    }

    /** {@code readMs}: how long to wait on the server, as for a guide it builds before sending. */
    static HttpURLConnection open(String url, Map<String, String> headers, int readMs) throws IOException {
        String at = url;
        for (int hop = 0; hop < MAX_HOPS; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(at).openConnection();
            c.setConnectTimeout(CONNECT_MS);
            c.setReadTimeout(readMs);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", UA);
            c.setRequestProperty("Accept", "*/*");
            if (headers != null) for (Map.Entry<String, String> h : headers.entrySet()) c.setRequestProperty(h.getKey(), h.getValue());
            int code = c.getResponseCode();
            if (code >= 300 && code < 400) {
                String loc = c.getHeaderField("Location");
                c.disconnect();
                if (loc == null) throw new Failed("redirect without a place", code);
                at = new URL(new URL(at), loc).toString();
                continue;
            }
            if (code >= 400) {
                c.disconnect();
                throw new Failed("HTTP " + code, code);
            }
            return c;
        }
        throw new Failed("too many redirects", 0);
    }

    /** The body as text, up to {@code max} bytes. */
    static String text(String url, int max) throws IOException {
        HttpURLConnection c = open(url, null);
        try (InputStream in = c.getInputStream()) {
            return new String(read(in, max), StandardCharsets.UTF_8);
        } finally {
            c.disconnect();
        }
    }

    /** The same, with request headers. */
    static String text(String url, java.util.Map<String, String> headers, int max) throws IOException {
        HttpURLConnection c = open(url, headers);
        try (InputStream in = c.getInputStream()) {
            return new String(read(in, max), StandardCharsets.UTF_8);
        } finally {
            c.disconnect();
        }
    }

    /** Saved to {@code to} (through a part file), up to {@code max} bytes. */
    static void save(String url, File to, long max) throws IOException {
        File part = new File(to.getPath() + ".part");
        HttpURLConnection c = open(url, null);
        try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(part)) {
            byte[] buf = new byte[32 * 1024];
            long done = 0;
            for (int n; (n = in.read(buf)) > 0; ) {
                done += n;
                if (done > max) throw new Failed("too big", 0);
                out.write(buf, 0, n);
            }
        } catch (IOException e) {
            //noinspection ResultOfMethodCallIgnored
            part.delete();
            throw e;
        } finally {
            c.disconnect();
        }
        if (!part.renameTo(to)) {
            //noinspection ResultOfMethodCallIgnored
            to.delete();
            if (!part.renameTo(to)) throw new IOException("couldn't keep the file");
        }
    }

    static byte[] read(InputStream in, int max) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16 * 1024];
        for (int n; (n = in.read(buf)) > 0; ) {
            if (out.size() + n > max) throw new Failed("too big", 0);
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }
}
