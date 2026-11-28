package app.lumen.tv;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.util.concurrent.ExecutorService;

/**
 * Posters, logos and backgrounds for Play: fetched a few at a time, scaled down to the size
 * they're shown at as they're read, and kept in a small memory cache. A view that moved on to
 * another picture meanwhile is left alone.
 */
final class Posters {
    private static final int MAX_BYTES = 6 << 20;
    /** Newest first: what's on screen now comes before what scrolled past (and dead logo hosts don't hold up the rest). */
    private final ExecutorService pool = new java.util.concurrent.ThreadPoolExecutor(4, 4, 30, java.util.concurrent.TimeUnit.SECONDS,
            new java.util.concurrent.LinkedBlockingDeque<Runnable>() {
                @Override
                public boolean offer(Runnable r) {
                    return offerFirst(r);
                }
            }, r -> new SafeThread(r, "play-art"));
    private final Handler main = new Handler(Looper.getMainLooper());
    private final LruCache<String, Bitmap> cache;

    Posters() {
        // an eighth of what the app may use, and never more than 24 MB on a big box
        int kb = (int) Math.min(24 * 1024, Runtime.getRuntime().maxMemory() / 1024 / 8);
        cache = new LruCache<String, Bitmap>(kb) {
            @Override
            protected int sizeOf(String key, Bitmap b) {
                return Math.max(1, b.getByteCount() / 1024);
            }
        };
    }

    /** Shows {@code url} in {@code v}, read at about {@code widthPx} wide; clears it while loading. */
    void into(ImageView v, String url, int widthPx) {
        final String key = url + "@" + widthPx;
        v.setTag(key);
        if (url == null || url.isEmpty() || !(url.startsWith("http://") || url.startsWith("https://"))) {
            v.setImageDrawable(null);
            return;
        }
        Bitmap hit = cache.get(key);
        if (hit != null) {
            v.setImageBitmap(hit);
            return;
        }
        v.setImageDrawable(null);
        pool.execute(() -> {
            if (!key.equals(v.getTag())) return;
            Bitmap b = fetch(url, widthPx);
            if (b == null) return;
            cache.put(key, b);
            main.post(() -> {
                if (key.equals(v.getTag())) v.setImageBitmap(b);
            });
        });
    }

    /**
     * Some picture servers (ESPN's among them) turn away a browser's name that comes without a
     * browser's other signs: a plain app's name is asked first, then a browser's. {@code url} may
     * hold more than one address, split by " | ", tried in turn.
     */
    private static final String[] AGENTS = {"Lumen/" + "1" + " (Linux; Android TV)", PlayNet.UA};

    static Bitmap fetch(String url, int widthPx) {
        for (String one : url.split(" \\| ")) {
            for (String agent : AGENTS) {
                int[] code = {0};
                Bitmap b = fetchOnce(one.trim(), widthPx, agent, code);
                if (b != null) return b;
                // only a refusal is worth asking again under another name; a dead host isn't
                if (code[0] < 400 || code[0] >= 500) break;
            }
        }
        return null;
    }

    private static Bitmap fetchOnce(String url, int widthPx, String agent, int[] code) {
        byte[] data;
        try {
            java.util.Map<String, String> h = new java.util.HashMap<>();
            h.put("User-Agent", agent);
            h.put("Accept", "image/webp,image/png,image/*;q=0.9,*/*;q=0.5");
            HttpURLConnection c = PlayNet.open(url, h);
            try (InputStream in = c.getInputStream()) {
                data = PlayNet.read(in, MAX_BYTES);
            } finally {
                c.disconnect();
            }
        } catch (PlayNet.Failed e) {
            code[0] = e.code;
            return null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
        if (data == null || data.length == 0) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, o);
        if (o.outWidth <= 0) return null;
        int sample = 1;
        // a little wider than shown (a card grows in focus), and never more: a metahub poster read whole
        // was 2 MB, a hundred to a row, and Android closed Lumen for it
        int want = widthPx * 5 / 4;
        while (o.outWidth / (sample * 2) >= want) sample *= 2;
        boolean opaque = "image/jpeg".equals(o.outMimeType);
        o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        // photos have no see-through parts: half the memory (logos, PNGs, keep theirs)
        if (opaque) o.inPreferredConfig = Bitmap.Config.RGB_565;
        try {
            Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length, o);
            if (b != null && b.getWidth() > want * 5 / 4) {
                Bitmap small = Bitmap.createScaledBitmap(b, want, Math.max(1, Math.round(b.getHeight() * (want / (float) b.getWidth()))), true);
                if (small != b) b.recycle();
                b = small;
            }
            return b;
        } catch (OutOfMemoryError e) {
            return null;
        }
    }

    void release() {
        pool.shutdownNow();
        cache.evictAll();
    }
}
