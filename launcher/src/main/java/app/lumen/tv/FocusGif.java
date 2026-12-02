package app.lumen.tv;

import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.util.HashMap;
import java.util.Map;

/**
 * A collection folder's animation, as Nuvio's (owner, 2026-12-01: Netflix's, HBO Max's… played over the cover
 * while it's in focus): its focusGifUrl, when focusGifEnabled. Animated GIF and WebP, on Android 9 and later;
 * the cover alone before that.
 */
final class FocusGif {
    private FocusGif() { }

    /** The last few, kept (a few MB each). */
    /** The kept animations, let go (a film opens). */
    static void drop() {
        BYTES.evictAll();
    }

    private static final android.util.LruCache<String, byte[]> BYTES = new android.util.LruCache<String, byte[]>(24 << 20) {
        @Override
        protected int sizeOf(String k, byte[] v) {
            return v.length;
        }
    };

    /** Over {@code frame} (the cover's box): the animation in focus, the cover again out of it. */
    static void attach(final PlayHub hub, final View card, final FrameLayout frame, final String url) {
        if (url == null || url.isEmpty() || Build.VERSION.SDK_INT < 28) return;
        final ImageView over = new ImageView(hub);
        over.setScaleType(ImageView.ScaleType.CENTER_CROP);
        over.setVisibility(View.GONE);
        frame.addView(over, new FrameLayout.LayoutParams(-1, -1));
        final View.OnFocusChangeListener before = card.getOnFocusChangeListener();
        final boolean[] in = {false};
        card.setOnFocusChangeListener((v, has) -> {
            if (before != null) before.onFocusChange(v, has);
            in[0] = has;
            if (!has) {
                Drawable d = over.getDrawable();
                if (d instanceof Animatable) ((Animatable) d).stop();
                over.setVisibility(View.GONE);
                over.setImageDrawable(null);
                return;
            }
            hub.net.execute(() -> {
                byte[] b = bytes(url);
                if (b == null) return;
                final Drawable d;
                try {
                    d = android.graphics.ImageDecoder.decodeDrawable(android.graphics.ImageDecoder.createSource(java.nio.ByteBuffer.wrap(b)));
                } catch (Exception | OutOfMemoryError e) {
                    return;
                }
                hub.main.post(() -> {
                    if (!in[0] || hub.isDestroyed()) return;
                    over.setImageDrawable(d);
                    over.setVisibility(View.VISIBLE);
                    if (d instanceof Animatable) ((Animatable) d).start();
                });
            });
        });
    }

    private static byte[] bytes(String url) {
        synchronized (BYTES) {
            byte[] b = BYTES.get(url);
            if (b != null) return b;
        }
        HttpURLConnection c = null;
        try {
            Map<String, String> h = new HashMap<>();
            // an image, not the page (Tumblr's .gifv gives a page to a browser)
            h.put("Accept", "image/webp,image/gif,image/*;q=0.8");
            c = PlayNet.open(url, h);
            if (c.getResponseCode() >= 300) return null;
            String type = c.getContentType();
            if (type != null && type.startsWith("text/")) return null;
            try (InputStream in = c.getInputStream()) {
                byte[] b = PlayNet.read(in, 16 << 20);
                synchronized (BYTES) {
                    BYTES.put(url, b);
                }
                return b;
            }
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
