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
    private final ExecutorService pool = new java.util.concurrent.ThreadPoolExecutor(6, 6, 30, java.util.concurrent.TimeUnit.SECONDS,
            new java.util.concurrent.LinkedBlockingDeque<Runnable>() {
                @Override
                public boolean offer(Runnable r) {
                    return offerFirst(r);
                }
            }, r -> new SafeThread(r, "play-art"));
    private final Handler main = new Handler(Looper.getMainLooper());
    private final LruCache<String, Bitmap> cache;

    Posters() {
        // a sixth of what the app may use, and never more than 48 MB on a big box
        int kb = (int) Math.min(48 * 1024, Runtime.getRuntime().maxMemory() / 1024 / 6);
        cache = new LruCache<String, Bitmap>(kb) {
            @Override
            protected int sizeOf(String key, Bitmap b) {
                return Math.max(1, b.getByteCount() / 1024);
            }
        };
    }

    /** Shows {@code url} in {@code v}, read at about {@code widthPx} wide; clears it while loading. */
    void into(ImageView v, String url, int widthPx) {
        into(v, url, widthPx, false);
    }

    /**
     * {@code keep}: the picture there stays till the new one has come, then fades into it (a big picture changing
     * went black first, a flash the owner saw, 2026-12-23).
     */
    void into(ImageView v, String url, int widthPx, boolean keep) {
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
        if (!keep) v.setImageDrawable(null);
        pool.execute(() -> {
            if (!key.equals(v.getTag())) return;
            // kept on the TV once read: Movies' covers at once the next time, not fetched again
            // (they came in one by one, and again after each film: owner, 2026-11-29)
            Bitmap b = fromDisk(key);
            if (b == null) {
                b = fetch(url, widthPx);
                if (b == null) return;
                toDisk(key, b);
            }
            final Bitmap got = b;
            cache.put(key, got);
            final Bitmap b2 = got;
            main.post(() -> {
                if (!key.equals(v.getTag())) return;
                android.graphics.drawable.Drawable was = v.getDrawable();
                if (keep && was != null) {
                    android.graphics.drawable.TransitionDrawable fade = new android.graphics.drawable.TransitionDrawable(new android.graphics.drawable.Drawable[]{
                            was, new android.graphics.drawable.BitmapDrawable(v.getResources(), b2)});
                    fade.setCrossFadeEnabled(true);
                    v.setImageDrawable(fade);
                    fade.startTransition(220);
                } else v.setImageBitmap(b2);
            });
        });
    }

    /** Where the pictures read are kept (the app's cache folder: Android may clear it when short of room). */
    static volatile java.io.File dir;
    private static final long DISK_MAX = 160L << 20;
    private static final java.util.concurrent.atomic.AtomicInteger written = new java.util.concurrent.atomic.AtomicInteger();

    private static java.io.File fileFor(String key) {
        java.io.File d = dir;
        if (d == null) return null;
        return new java.io.File(d, Integer.toHexString(key.hashCode()) + "_" + Integer.toHexString(key.length()) + ".img");
    }

    /** Whether {@code key} ("address@width") is shown under 900 wide: a wider one keeps full colour, or it bands. */
    static boolean small(String key) {
        try {
            return Integer.parseInt(key.substring(key.lastIndexOf('@') + 1)) < 900;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static Bitmap fromDisk(String key) {
        java.io.File f = fileFor(key);
        if (f == null || !f.isFile()) return null;
        try {
            // a photo again at two bytes a dot, as when it was first fetched: read back from here it took four, so every
            // poster and episode's picture weighed double from the second time on (the owner's report, 2026-12-25)
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            boolean photo = "image/jpeg".equals(o.outMimeType) && small(key);
            o = new BitmapFactory.Options();
            if (photo) o.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
            if (b != null) //noinspection ResultOfMethodCallIgnored
                f.setLastModified(System.currentTimeMillis());
            return b;
        } catch (OutOfMemoryError | RuntimeException e) {
            return null;
        }
    }

    private static void toDisk(String key, Bitmap b) {
        java.io.File f = fileFor(key);
        if (f == null) return;
        try {
            //noinspection ResultOfMethodCallIgnored
            f.getParentFile().mkdirs();
            java.io.File tmp = new java.io.File(f.getPath() + ".tmp");
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(tmp)) {
                boolean see = b.hasAlpha();
                b.compress(see ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG, b.getWidth() >= 900 ? 94 : 88, out);
            }
            //noinspection ResultOfMethodCallIgnored
            tmp.renameTo(f);
        } catch (IOException | RuntimeException e) {
            return;
        }
        if (written.incrementAndGet() % 200 == 0) prune();
    }

    /** Past its room: the ones looked at longest ago go. */
    private static void prune() {
        java.io.File d = dir;
        java.io.File[] all = d == null ? null : d.listFiles();
        if (all == null) return;
        long total = 0;
        for (java.io.File f : all) total += f.length();
        if (total <= DISK_MAX) return;
        java.util.Arrays.sort(all, (x, y) -> Long.compare(x.lastModified(), y.lastModified()));
        for (java.io.File f : all) {
            if (total <= DISK_MAX * 3 / 4) break;
            total -= f.length();
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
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
        // (a picture the whole screen wide keeps full colour: the film's picture behind Loading banded)
        if (opaque && widthPx < 900) o.inPreferredConfig = Bitmap.Config.RGB_565;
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

    /** The pictures held in memory, let go (a film opens); they load again from disk as they're shown. */
    void evict() {
        cache.evictAll();
    }

    void release() {
        pool.shutdownNow();
        cache.evictAll();
    }
}
