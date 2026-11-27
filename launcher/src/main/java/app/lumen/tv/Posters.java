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
    private final ExecutorService pool = Compat.pool("play-art", 3);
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

    static Bitmap fetch(String url, int widthPx) {
        byte[] data;
        try {
            HttpURLConnection c = PlayNet.open(url, null);
            try (InputStream in = c.getInputStream()) {
                data = PlayNet.read(in, MAX_BYTES);
            } finally {
                c.disconnect();
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, o);
        if (o.outWidth <= 0) return null;
        int sample = 1;
        while (o.outWidth / (sample * 2) >= widthPx) sample *= 2;
        o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        try {
            return BitmapFactory.decodeByteArray(data, 0, data.length, o);
        } catch (OutOfMemoryError e) {
            return null;
        }
    }

    void release() {
        pool.shutdownNow();
        cache.evictAll();
    }
}
