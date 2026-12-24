package app.lumen.tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadataRetriever;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Left / Right in a film: a small picture of the place it would go to, and its time, over the dot; the film moves
 * there once the keys rest (the owner, 2026-12-23: as other apps show it). Light for a TV with little memory: one
 * picture at a time, the nearest key frame and small, only the newest asked for, 20 kept at most, all let go
 * when the film closes. Too little memory left, or a picture slower than 3 s or not given: only the time, as before.
 * Settings → Player → "Picture while moving", off unless chosen (the owner's TV, 2026-12-24: "too slow", and the
 * picture froze; a second reader may hold the TV's video decoder). Nothing about the link is kept or logged.
 */
final class SeekPeek {
    static final String ON = "pl_peek";

    interface Go {
        void to(long ms);
    }

    private final Context c;
    private final FrameLayout root;
    /** The time line, for where the picture sits over it. */
    private final View line;
    private final String url;
    private final Map<String, String> headers;
    private final Go go;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService one = Executors.newSingleThreadExecutor();
    private final Map<Long, Bitmap> kept = new LinkedHashMap<Long, Bitmap>(24, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, Bitmap> e) {
            return size() > 20;
        }
    };

    private LinearLayout box;
    private ImageView pic;
    private TextView time;
    private long pending = -1;
    private volatile long wanted = -1;
    private volatile boolean asking, broken, closed;
    /** Pictures not given in a row; three, and it stops trying for this film. */
    private int misses;
    private MediaMetadataRetriever mmr;

    SeekPeek(Context c, FrameLayout root, View line, String url, Map<String, String> headers, Go go) {
        this.c = c;
        this.root = root;
        this.line = line;
        this.url = url;
        this.headers = headers;
        this.go = go;
    }

    String url() {
        return url;
    }

    static boolean on(Context c) {
        return Prefs.of(c).getBoolean(ON, false);
    }

    /** Where the keys have taken it, not yet gone to; -1 when none. */
    long pending() {
        return pending;
    }

    private final Runnable commit = this::goThere;

    private void goThere() {
        long to = pending;
        pending = -1;
        hide();
        if (to >= 0) go.to(to);
    }

    /** The keys moved it to {@code to} of {@code dur}. */
    void move(long to, long dur) {
        if (closed) return;
        pending = to;
        show(to, dur);
        main.removeCallbacks(commit);
        main.postDelayed(commit, 800);
        if (broken || Build.VERSION.SDK_INT < 27) return;
        long key = to / 10_000;
        Bitmap b = kept.get(key);
        if (b != null) {
            pic.setImageBitmap(b);
            pic.setVisibility(View.VISIBLE);
            return;
        }
        wanted = to;
        if (!asking) ask();
    }

    private void ask() {
        if (closed || broken) return;
        final long to = wanted;
        if (to < 0) return;
        asking = true;
        wanted = -1;
        one.execute(() -> {
            Bitmap b = null;
            long t0 = 0;
            boolean slow = false;
            try {
                if (lowMemory()) {
                    broken = true;
                    Trouble.note("seek picture", "off, little memory left");
                } else {
                    // opening the link is allowed its time (a first look at the file); each picture then 3 s
                    if (mmr == null) {
                        mmr = new MediaMetadataRetriever();
                        mmr.setDataSource(url, headers == null ? new java.util.HashMap<>() : headers);
                    }
                    t0 = SystemClock.uptimeMillis();
                    b = mmr.getScaledFrameAtTime(to * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 256, 144);
                    slow = SystemClock.uptimeMillis() - t0 > 3000;
                }
            } catch (Throwable e) {
                broken = true;
                Trouble.note("seek picture", "this link gives none (" + e.getClass().getSimpleName() + ")");
            }
            if (slow) {
                broken = true;
                Trouble.note("seek picture", "off, too slow");
            } else if (b == null && !broken && ++misses >= 3) {
                broken = true;
                Trouble.note("seek picture", "off, none given");
            } else if (b != null) misses = 0;
            final Bitmap got = b;
            main.post(() -> {
                asking = false;
                if (closed) return;
                if (got != null) {
                    kept.put(to / 10_000, got);
                    if (pending >= 0 && pending / 10_000 == to / 10_000 && pic != null) {
                        pic.setImageBitmap(got);
                        pic.setVisibility(View.VISIBLE);
                    }
                }
                if (broken) {
                    if (pic != null && got == null) pic.setVisibility(View.GONE);
                    letGo();
                } else if (wanted >= 0) ask();
            });
        });
    }

    private static boolean lowMemory() {
        Runtime r = Runtime.getRuntime();
        long free = r.maxMemory() - (r.totalMemory() - r.freeMemory());
        return free < 48L * 1024 * 1024;
    }

    private void show(long to, long dur) {
        if (box == null) {
            box = new LinearLayout(c);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setGravity(Gravity.CENTER_HORIZONTAL);
            pic = new ImageView(c);
            pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xFF000000);
            bg.setCornerRadius(Ui.dpf(8));
            bg.setStroke(Ui.dp(2), 0xCCFFFFFF);
            pic.setBackground(bg);
            pic.setClipToOutline(true);
            pic.setPadding(Ui.dp(2), Ui.dp(2), Ui.dp(2), Ui.dp(2));
            pic.setVisibility(View.GONE);
            box.addView(pic, new LinearLayout.LayoutParams(Ui.dp(224), Ui.dp(126)));
            time = Ui.text(c, 14, Ui.bold, 0xFFFFFFFF);
            time.setPadding(Ui.dp(10), Ui.dp(3), Ui.dp(10), Ui.dp(3));
            GradientDrawable tb = new GradientDrawable();
            tb.setColor(0xE6000000);
            tb.setCornerRadius(Ui.dpf(6));
            time.setBackground(tb);
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
            tl.topMargin = Ui.dp(6);
            box.addView(time, tl);
            box.setElevation(Ui.dpf(6));
            root.addView(box, new FrameLayout.LayoutParams(-2, -2));
        }
        time.setText(PlayVideo.time(to));
        if (broken) pic.setVisibility(View.GONE);
        box.setVisibility(View.VISIBLE);
        // placed once laid out, the bar shown by then (from a hidden bar it sat off the screen: the owner, 2026-12-23)
        box.post(() -> {
            if (box == null) return;
            int w = box.getWidth(), sw = root.getWidth();
            float x, top;
            if (line != null && line.isShown() && line.getWidth() > 0) {
                int[] at = new int[2], r = new int[2];
                line.getLocationInWindow(at);
                root.getLocationInWindow(r);
                x = at[0] - r[0] + line.getWidth() * Math.min(1f, (float) to / Math.max(1, dur));
                top = at[1] - r[1];
            } else {
                x = sw / 2f;
                top = root.getHeight() - Ui.dp(120);
            }
            box.setTranslationX(Math.max(Ui.dp(16), Math.min(sw - w - Ui.dp(16), x - w / 2f)));
            box.setTranslationY(Math.max(Ui.dp(16), top - box.getHeight() - Ui.dp(14)));
        });
    }

    private void hide() {
        if (box != null) box.setVisibility(View.GONE);
    }

    /** The link's reader let go (it holds a connection and some memory); the pictures kept stay. */
    private void letGo() {
        one.execute(() -> {
            MediaMetadataRetriever m = mmr;
            mmr = null;
            if (m != null) {
                try {
                    m.release();
                } catch (Throwable ignored) {
                }
            }
        });
    }

    /** Back, or the film closing: nothing pending goes, everything let go. */
    void cancel() {
        main.removeCallbacks(commit);
        pending = -1;
        hide();
    }

    void close() {
        closed = true;
        cancel();
        letGo();
        one.shutdown();
        kept.clear();
        if (box != null && box.getParent() != null) root.removeView(box);
        box = null;
        pic = null;
    }
}
