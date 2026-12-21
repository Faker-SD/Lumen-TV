package app.lumen.tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;

/** Painters for card artwork: TV banners, generated icon cards and the Index card. */
final class Tiles {
    interface Painter {
        void paint(Canvas c, int w, int h);
    }

    /**
     * Lifted logos by package and size, the last few dozen used; null marks a banner that had
     * nothing to lift. Lifted no wider than {@link #MARK_PX} and scaled up to draw: a mark is a
     * flat shape, which scales without a trace, and at the switcher's size each one was over a
     * megabyte, kept for good.
     */
    private static final Map<String, Bitmap> LOGOS = new java.util.LinkedHashMap<String, Bitmap>(32, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Bitmap> eldest) {
            return size() > 40;
        }
    };
    // sharper logos (the owner, 2026-12-21: they looked low quality): lifted larger, a small TV keeping 320
    private static final int MARK_PX = 640;
    /**
     * Logos being lifted, each with what waits on it; main thread only. A lift costs a weak TV tens of
     * milliseconds, a row of new tiles hundreds: a card's are lifted on {@link #LIFTER}, never as focus moves.
     */
    private static final Map<String, List<Runnable>> LIFTING = new HashMap<>();
    // just below the screen's priority: the logos are waited for, but never at a frame's expense
    private static final ExecutorService LIFTER = Compat.background("logos", android.os.Process.THREAD_PRIORITY_DEFAULT + 4);
    private static final Handler main = new Handler(Looper.getMainLooper());
    /**
     * What runs once a logo the painter at work on this thread had to leave out lands (see
     * {@link #paint}); taken by the first logo left out.
     */
    private static final ThreadLocal<Runnable> WAITING = new ThreadLocal<>();

    static void trim() {
        synchronized (LOGOS) {
            LOGOS.clear();
        }
    }

    /** Keeps the {@code n} logos used last and lets the rest go (Light mode, behind a video). */
    static void cap(int n) {
        synchronized (LOGOS) {
            java.util.Iterator<String> it = LOGOS.keySet().iterator();
            for (int drop = LOGOS.size() - n; drop > 0 && it.hasNext(); drop--) {
                it.next();
                it.remove();
            }
        }
    }

    /**
     * Paints {@code p}, on the main thread; false when a logo it needs isn't lifted yet. That logo is
     * left out and lifted behind the screen, and {@code then} runs on the main thread once it's there.
     */
    static boolean paint(Painter p, Canvas c, int w, int h, Runnable then) {
        WAITING.set(then);
        try {
            p.paint(c, w, h);
            return WAITING.get() != null;
        } finally {
            WAITING.remove();
        }
    }

    private Tiles() { }

    /** Your own picture for an app (see {@link Art}), filling the tile in every look. */
    static Painter picture(Bitmap b) {
        // made once, not on every redraw of a tile that grows and glints as focus passes
        final android.graphics.Matrix m = new android.graphics.Matrix();
        final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        return (c, w, h) -> {
            float k = Math.max(w / (float) b.getWidth(), h / (float) b.getHeight());
            m.setScale(k, k);
            m.postTranslate((w - b.getWidth() * k) / 2f, (h - b.getHeight() * k) / 2f);
            c.drawBitmap(b, m, p);
        };
    }

    /** An app's tile art in a look ({@link Prefs#TILE_STYLES}); your own picture, where there is one, in any look. */
    static Painter forStyle(AppRepo.App a, String style) {
        if (a.art != null) return picture(a.art);
        if (style.equals("tvos")) return tvos(a);
        return style.equals("glass") ? glass(a) : style.equals("vivid") ? vivid(a) : style.equals("midnight") ? midnight(a)
                : style.equals("duo") ? duo(a) : style.equals("edge") ? edge(a) : app(a);
    }

    static Painter app(AppRepo.App a) {
        return (c, w, h) -> {
            Drawable b = a.banner();
            if (b != null) banner(c, b, w, h);
            else icon(c, a.icon(), a.color, w, h);
        };
    }

    /** The "All apps" card: warm charcoal, a fine grid glyph and the app count in tracked capitals. */
    static Painter index(Context ctx, int count) {
        return (c, w, h) -> {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
            p.setShader(new LinearGradient(0, 0, w, h, 0xFF34302B, 0xFF151412, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(new RadialGradient(w * 0.25f, -h * 0.3f, w, 0x26FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            Drawable d = ctx.getDrawable(R.drawable.ic_apps).mutate();
            d.setTint(0xF2FFFFFF);
            int s = Math.round(h * 0.30f), cy = Math.round(h * 0.40f);
            d.setBounds((w - s) / 2, cy - s / 2, (w + s) / 2, cy + s / 2);
            d.draw(c);
            Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
            t.setTypeface(Ui.semibold);
            t.setTextSize(h * 0.105f);
            t.setLetterSpacing(0.28f);
            t.setColor(0xB3FFFFFF);
            t.setTextAlign(Paint.Align.CENTER);
            c.drawText(Words.count(R.plurals.n_apps_caps, count), w / 2f, h * 0.80f, t);
        };
    }

    /**
     * For glass tiles: the app's logo lifted off its banner as a white mark (the banner's flat
     * background keyed out), or, when the banner has no flat background to key, the app's own icon.
     */
    static Painter glass(AppRepo.App a) {
        return (c, w, h) -> mark(c, a, w, h);
    }

    /**
     * Vivid: the app's own colour as a rich, saturated gradient, lit from the top left, with its
     * white mark on it, the way app icons look on iOS. Opaque, painted once: as cheap as a tile gets.
     */
    /**
     * Apple TV (tvOS): each app keeps its own original banner, finished with tvOS's top-lit
     * dimensional gloss; an app with only an icon is made a banner of its own ({@link #badge}).
     */
    static Painter tvos(AppRepo.App a) {
        return (c, w, h) -> {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG | Paint.FILTER_BITMAP_FLAG);
            Drawable bn = a.banner();
            if (bn != null) {
                banner(c, bn, w, h);
                p.setShader(new RadialGradient(w * 0.30f, -h * 0.35f, w * 0.90f, 0x24FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, w, h, p);
                p.setShader(new LinearGradient(0, h * 0.65f, 0, h, 0x00000000, 0x22000000, Shader.TileMode.CLAMP));
                c.drawRect(0, h * 0.65f, w, h, p);
                return;
            }
            badge(c, a, w, h, p);
        };
    }

    /**
     * An app with no TV banner of its own, made into one as TV apps draw theirs: a deep pane in the
     * app's colour, lit from the top left, its icon crisp in a rounded square on the left and its
     * name set beside it, in up to two lines.
     */
    private static void badge(Canvas c, AppRepo.App a, int w, int h, Paint p) {
        int[] ground = ground(a.color);
        p.setShader(new LinearGradient(0, 0, w, h, ground[0], ground[1], Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(new RadialGradient(w * 0.18f, -h * 0.25f, w * 0.85f, 0x2EFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
        int s = Math.round(h * 0.48f);
        float x = w * 0.085f, y = (h - s) / 2f, rad = s * 0.225f;
        Drawable ic = a.icon();
        if (ic != null) {
            Drawable d = ic.getConstantState() != null ? ic.getConstantState().newDrawable().mutate() : ic;
            Paint sh = new Paint(Paint.ANTI_ALIAS_FLAG);
            sh.setColor(0x40000000);
            sh.setMaskFilter(new BlurMaskFilter(Math.max(1f, h * 0.035f), BlurMaskFilter.Blur.NORMAL));
            c.drawRoundRect(new RectF(x, y + h * 0.02f, x + s, y + s + h * 0.02f), rad, rad, sh);
            Bitmap ib = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
            d.setBounds(0, 0, s, s);
            d.draw(new Canvas(ib));
            BitmapShader bs = new BitmapShader(ib, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            Matrix m = new Matrix();
            m.setTranslate(x, y);
            bs.setLocalMatrix(m);
            p.setShader(bs);
            c.drawRoundRect(new RectF(x, y, x + s, y + s), rad, rad, p);
            p.setShader(null);
            ib.recycle();
        }
        // the name, beside the icon and centred on it: one line if it fits, else two, made smaller to fit
        android.text.TextPaint tp = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        tp.setColor(0xFFFFFFFF);
        tp.setTypeface(Ui.semibold);
        tp.setShadowLayer(h * 0.03f, 0, h * 0.01f, 0x59000000);
        float tx = x + s + w * 0.06f;
        String[] lines = TopShelf.lines(a.label, tp, w - tx - w * 0.06f, h * 0.16f, h * 0.14f, h * 0.12f);
        Paint.FontMetrics fm = tp.getFontMetrics();
        float lh = tp.getFontSpacing() * 0.92f, top = (h - lh * lines.length) / 2f;
        for (int k = 0; k < lines.length; k++) c.drawText(lines[k], tx, top + k * lh + (lh - fm.descent - fm.ascent) / 2f, tp);
    }


    static Painter vivid(AppRepo.App a) {
        return (c, w, h) -> {
            // one solid colour, the app's own (the owner, 2026-12-21: the light from above showed as rings)
            int base = saturate(a.color, 1.25f, 0.62f);
            c.drawColor(Ui.mix(base, 0xFF000000, 0.18f));
            mark(c, a, w, h);
        };
    }

    /**
     * Midnight: near-black, with a faint glow of the app's colour rising from below and its white
     * mark. Calm in a dark room, and kind to OLED screens.
     */
    /**
     * A switcher card for an app whose screen can't be pictured (a protected video plays full
     * screen): what's on it instead, laid out as the paused player would show it. The episode's
     * still, edge to edge, darkening towards the bottom, its title and line, and how far in you are.
     */
    static Painter screen(Bitmap art, String title, String line, float progress) {
        return (c, w, h) -> {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
            c.drawColor(0xFF0B0C0F);
            float s = Math.max(w / (float) art.getWidth(), h / (float) art.getHeight());
            Matrix m = new Matrix();
            m.setScale(s, s);
            m.postTranslate((w - art.getWidth() * s) / 2f, (h - art.getHeight() * s) / 2f);
            c.drawBitmap(art, m, p);
            p.setShader(new LinearGradient(0, h * 0.42f, 0, h, 0x00000000, 0xD9000000, Shader.TileMode.CLAMP));
            c.drawRect(0, h * 0.42f, w, h, p);
            p.setShader(null);
            float x = w * 0.055f, room = w * 0.89f;
            android.text.TextPaint t = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
            t.setTypeface(Ui.semibold);
            t.setTextSize(h * 0.068f);
            t.setColor(0xF2FFFFFF);
            if (title != null) {
                c.drawText(android.text.TextUtils.ellipsize(title, t, room, android.text.TextUtils.TruncateAt.END).toString(), x, h * 0.83f, t);
            }
            if (line != null && !line.isEmpty()) {
                t.setTypeface(Ui.regular);
                t.setTextSize(h * 0.044f);
                t.setColor(0xB3FFFFFF);
                c.drawText(android.text.TextUtils.ellipsize(line, t, room, android.text.TextUtils.TruncateAt.END).toString(), x, h * 0.895f, t);
            }
            if (progress > 0f) {
                float y = h * 0.94f, bh = Math.max(2f, h * 0.011f);
                p.setColor(0x40FFFFFF);
                c.drawRoundRect(x, y, x + room, y + bh, bh, bh, p);
                p.setColor(0xF2FFFFFF);
                c.drawRoundRect(x, y, x + room * Math.min(1f, progress), y + bh, bh, bh, p);
            }
        };
    }

    /**
     * A switcher card with no picture of the app: its launch screen, as tvOS shows one. Near-black,
     * a low glow of the app's colour rising from below, and its icon large in the middle.
     */
    static Painter launch(AppRepo.App a) {
        return (c, w, h) -> {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
            p.setShader(new LinearGradient(0, 0, 0, h, 0xFF1A1C21, 0xFF0B0C0F, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            int glow = saturate(a.color, 1.15f, 0.75f);
            p.setShader(new RadialGradient(w * 0.5f, h * 1.15f, w * 0.7f, Ui.withAlpha(glow, 0x5C), Ui.withAlpha(glow, 0), Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            Drawable ic = a.icon();
            if (ic == null) return;
            int s = Math.round(h * 0.3f);
            float l = (w - s) / 2f, t = (h - s) / 2f;
            c.save();
            Path round = new Path();
            round.addRoundRect(new RectF(l, t, l + s, t + s), s * 0.22f, s * 0.22f, Path.Direction.CW);
            c.clipPath(round);
            // a copy: the icon's own bounds belong to the views already showing it
            Drawable d = ic.getConstantState() != null ? ic.getConstantState().newDrawable().mutate() : ic;
            d.setBounds(Math.round(l), Math.round(t), Math.round(l) + s, Math.round(t) + s);
            d.draw(c);
            c.restore();
        };
    }

    /**
     * Two-tone: the tile cut on a slant, the app's colour bright above and deep below, two flat colours with a
     * clean line between them and no blending, so nothing bands; its white mark over both.
     */
    static Painter duo(AppRepo.App a) {
        return (c, w, h) -> {
            int base = saturate(a.color, 1.2f, 0.6f);
            c.drawColor(Ui.mix(base, 0xFF000000, 0.55f));
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(Ui.mix(base, 0xFF000000, 0.1f));
            Path cut = new Path();
            cut.moveTo(0, 0);
            cut.lineTo(w, 0);
            cut.lineTo(w, h * 0.38f);
            cut.lineTo(0, h * 0.72f);
            cut.close();
            c.drawPath(cut, p);
            mark(c, a, w, h);
        };
    }

    /**
     * Outline: black, the app's colour as a bright line round the inside and a band along the bottom, and its
     * white mark in the middle. Calm, and sharp on any screen.
     */
    static Painter edge(AppRepo.App a) {
        return (c, w, h) -> {
            int col = saturate(a.color, 1.3f, 0.62f);
            c.drawColor(0xFF09090B);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(col);
            c.drawRect(0, h - h * 0.07f, w, h, p);
            p.setStyle(Paint.Style.STROKE);
            float sw = Math.max(2f, h * 0.022f);
            p.setStrokeWidth(sw);
            float r = h * 0.12f;
            c.drawRoundRect(sw / 2f, sw / 2f, w - sw / 2f, h - sw / 2f, r, r, p);
            mark(c, a, w, h);
        };
    }

    static Painter midnight(AppRepo.App a) {
        return (c, w, h) -> {
            // one solid colour, the app's own darkened (the owner, 2026-12-21: the glow from below showed as rings)
            int glow = saturate(a.color, 1.2f, 0.7f);
            c.drawColor(Ui.mix(glow, 0xFF07080B, 0.45f));
            mark(c, a, w, h);
        };
    }

    /**
     * A folder: up to four of its apps' icons in a 2x2 grid of small rounded squares, the way an
     * Apple TV folder shows what's inside. {@code pane} paints an opaque ground (for non-glass styles).
     */
    static Painter folder(java.util.List<AppRepo.App> apps, boolean pane) {
        return (c, w, h) -> {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
            if (pane) {
                p.setShader(new LinearGradient(0, 0, w * 0.6f, h, 0xFF2A2E36, 0xFF121419, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, w, h, p);
                p.setShader(null);
            }
            int s = Math.round(h * 0.32f), gap = Math.round(h * 0.06f);
            float x0 = (w - 2 * s - gap) / 2f, y0 = (h - 2 * s - gap) / 2f;
            for (int i = 0; i < 4; i++) {
                float x = x0 + (i % 2) * (s + gap), y = y0 + (i / 2) * (s + gap);
                Drawable d = i < apps.size() ? apps.get(i).icon() : null;
                if (d == null) {
                    p.setColor(0x1FFFFFFF);
                    c.drawRoundRect(x, y, x + s, y + s, s * 0.24f, s * 0.24f, p);
                    continue;
                }
                d = d.getConstantState() != null ? d.getConstantState().newDrawable().mutate() : d;
                Bitmap ib = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
                d.setBounds(0, 0, s, s);
                d.draw(new Canvas(ib));
                BitmapShader sh = new BitmapShader(ib, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                Matrix m = new Matrix();
                m.setTranslate(x, y);
                sh.setLocalMatrix(m);
                p.setShader(sh);
                c.drawRoundRect(x, y, x + s, y + s, s * 0.24f, s * 0.24f, p);
                p.setShader(null);
                // drawn: the small copy of the icon isn't needed any more
                ib.recycle();
            }
        };
    }

    /**
     * A badge's ground from the app's colour, light at the top left to deep at the bottom right: its
     * hue in a rich, held saturation; a near-grey colour on clean graphite; and yellow-greens (where
     * darkening turns a colour to mud) calmed toward graphite.
     */
    static int[] ground(int color) {
        float[] hsv = new float[3];
        android.graphics.Color.colorToHSV(color, hsv);
        if (hsv[1] < 0.18f) return new int[]{0xFF3C4048, 0xFF1C1E23};
        float sat = Math.max(0.42f, Math.min(0.72f, hsv[1]));
        if (hsv[0] >= 45f && hsv[0] <= 100f) sat *= 0.22f;
        return new int[]{android.graphics.Color.HSVToColor(new float[]{hsv[0], sat, 0.40f}),
                android.graphics.Color.HSVToColor(new float[]{hsv[0], Math.min(1f, sat * 1.1f), 0.17f})};
    }

    /** The colour made livelier: saturation scaled, brightness at least {@code minValue}. */
    private static int saturate(int color, float sat, float minValue) {
        float[] hsv = new float[3];
        android.graphics.Color.colorToHSV(color, hsv);
        hsv[1] = Math.min(1f, hsv[1] * sat);
        hsv[2] = Math.max(minValue, hsv[2]);
        return android.graphics.Color.HSVToColor(hsv);
    }

    /** A lifted mark's ivory: white with the faintest warmth, like the focus ring. */
    private static final int MARK = 0xFCFBF8;

    /**
     * The app's mark in white, as the glass look shows every app: lifted off its banner, else off its
     * icon. Failing both, the icon itself, in full colour.
     */
    private static void mark(Canvas c, AppRepo.App a, int w, int h) {
        // a pane not laid out yet (or hidden, as the widgets are in the tvOS style) has nothing to draw into
        if (w <= 0 || h <= 0) return;
        // lifted at a modest size whatever the pane's, and scaled up to fit it
        int lw = Math.min(w, Ui.light ? 320 : MARK_PX), lh = Math.max(1, Math.round(h * lw / (float) w));
        float k = w / (float) lw;
        String key = a.pkg + "@" + lw + "x" + lh;
        Bitmap logo;
        boolean known;
        synchronized (LOGOS) {
            known = LOGOS.containsKey(key);
            logo = LOGOS.get(key);
        }
        if (!known) {
            Runnable then = WAITING.get();
            if (then != null) {
                WAITING.remove();
                liftLater(key, a, lw, lh, then);
                return;
            }
            logo = lifted(a, lw, lh);
            synchronized (LOGOS) {
                LOGOS.put(key, logo);
            }
        }
        if (logo != null) {
            c.save();
            c.scale(k, k);
            if (logo.getWidth() == lw && logo.getHeight() == lh) {
                // a banner's mark: a little breathing room, so no mark touches the pane's rounded edge
                c.scale(0.8f, 0.8f, lw / 2f, lh / 2f);
                c.drawBitmap(logo, 0, 0, new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG));
            } else {
                c.drawBitmap(logo, (lw - logo.getWidth()) / 2f, (lh - logo.getHeight()) / 2f, new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG));
            }
            c.restore();
            return;
        }
        Drawable ic = a.icon();
        if (ic != null) {
            // nothing clean to lift (a photograph, a pale badge with dark detail): the icon as it is
            Drawable icon = ic.getConstantState() != null ? ic.getConstantState().newDrawable().mutate() : ic;
            int s = Math.round(h * 0.60f);
            Bitmap ib = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
            icon.setBounds(0, 0, s, s);
            icon.draw(new Canvas(ib));
            float x = (w - s) / 2f, y = (h - s) / 2f;
            BitmapShader sh = new BitmapShader(ib, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            Matrix m = new Matrix();
            m.setTranslate(x, y);
            sh.setLocalMatrix(m);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            p.setShader(sh);
            c.drawRoundRect(x, y, x + s, y + s, s * 0.24f, s * 0.24f, p);
            p.setShader(null);
            ib.recycle();
        }
    }

    /** Lifts {@code key}'s logo on {@link #LIFTER}, once however many wait on it. Main thread. */
    private static void liftLater(String key, AppRepo.App a, int w, int h, Runnable then) {
        List<Runnable> waiting = LIFTING.get(key);
        if (waiting == null) {
            waiting = new ArrayList<>();
            LIFTING.put(key, waiting);
            LIFTER.execute(() -> {
                Bitmap logo = null;
                try {
                    logo = lifted(a, w, h);
                } catch (OutOfMemoryError e) {
                    // no room just now: the icon stands in until the logos are next let go
                } finally {
                    land(key, logo);
                }
            });
        }
        waiting.add(then);
    }

    /** {@code key}'s logo kept, on the main thread, and what waited on it run. */
    private static void land(String key, Bitmap logo) {
        main.post(() -> {
            synchronized (LOGOS) {
                LOGOS.put(key, logo);
            }
            List<Runnable> waiting = LIFTING.remove(key);
            if (waiting != null) for (Runnable r : waiting) r.run();
        });
    }

    /** The app's mark at {@code w}x{@code h} over its shadow: off its banner, else off its icon; null when neither has one. */
    private static Bitmap lifted(AppRepo.App a, int w, int h) {
        Drawable banner = a.banner();
        Bitmap lifted = banner != null ? lift(banner, w, h) : null;
        if (lifted == null) {
            Drawable icon = a.icon();
            if (icon != null) lifted = liftIcon(icon, h);
        }
        return lifted != null ? withShadow(lifted) : null;
    }

    /**
     * The mark over a faint, soft shadow of itself, baked in once: it keeps the white legible where
     * the glass is pale (a bright sky, or a pane lit by focus) and costs nothing to draw.
     */
    private static Bitmap withShadow(Bitmap mark) {
        Paint blur = new Paint(Paint.ANTI_ALIAS_FLAG);
        blur.setMaskFilter(new BlurMaskFilter(Ui.dpf(2.5f), BlurMaskFilter.Blur.NORMAL));
        int[] off = new int[2];
        Bitmap shadow = mark.extractAlpha(blur, off);
        Bitmap out = Bitmap.createBitmap(mark.getWidth(), mark.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        p.setColor(0x30000000);
        c.drawBitmap(shadow, off[0], off[1] + Ui.dpf(1), p);
        c.drawBitmap(mark, 0, 0, null);
        shadow.recycle();
        mark.recycle();
        return out;
    }

    /**
     * A banner's mark: its ground keyed out (see {@link #key}). Null when the banner is a photograph
     * (a busy edge) or nothing on it makes a clean mark.
     */
    private static Bitmap lift(Drawable d, int w, int h) {
        if (w < 16 || h < 16) return null;
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        banner(new Canvas(b), d, w, h);
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        // a flat or graded ground changes slowly from one border pixel to the next; a photograph doesn't
        long step = 0;
        int steps = 0;
        for (int x = 1; x < w; x++) {
            step += colorStep(px[x], px[x - 1]) + colorStep(px[(h - 1) * w + x], px[(h - 1) * w + x - 1]);
            steps += 2;
        }
        for (int y = 1; y < h; y++) {
            step += colorStep(px[y * w], px[(y - 1) * w]) + colorStep(px[y * w + w - 1], px[(y - 1) * w + w - 1]);
            steps += 2;
        }
        if (step / (double) steps > 14.0) {
            b.recycle();
            return null;
        }
        int[] out = key(px, w, 1, 1, w - 2, h - 2);
        if (out == null) {
            b.recycle();
            return null;
        }
        b.setPixels(out, 0, w, 0, 0, w, h);
        return b;
    }

    /**
     * An icon's mark, for an app whose banner gave none: a glyph standing on transparency (Kodi) as
     * its silhouette; a badge's symbol keyed off its ground, flat or graded (JioHotstar's star); a dark
     * badge with light lettering as a white badge with the lettering cut out of it (Sony LIV). Null
     * for the rest, which keep their colours. Square; the caller centres it.
     */
    private static Bitmap liftIcon(Drawable d, int h) {
        int s = Math.round(h * 0.86f);
        if (s < 16) return null;
        Drawable copy = d.getConstantState() != null ? d.getConstantState().newDrawable().mutate() : d;
        Bitmap b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        copy.setBounds(0, 0, s, s);
        copy.draw(new Canvas(b));
        int[] px = new int[s * s];
        b.getPixels(px, 0, s, 0, 0, s, s);
        // the opaque shape's bounds, and how much of them it fills: a badge (square, squircle or disc,
        // padded or not) fills most of them; a glyph standing on transparency, much less
        int l = s, t = s, rt = -1, bm = -1, opaque = 0;
        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                if ((px[y * s + x] >>> 24) <= 128) continue;
                opaque++;
                l = Math.min(l, x);
                rt = Math.max(rt, x);
                t = Math.min(t, y);
                bm = Math.max(bm, y);
            }
        }
        if (opaque == 0) {
            b.recycle();
            return null;
        }
        float fill = opaque / (float) ((rt - l + 1) * (bm - t + 1)), size;
        if (fill < 0.7f) {
            // a glyph: its silhouette, with any near-black detail cut out of it
            for (int i = 0; i < px.length; i++) {
                int p = px[i];
                float a = (p >>> 24) / 255f * smooth((Math.max(r(p), Math.max(g(p), bl(p))) / 255f - 0.08f) / 0.27f);
                px[i] = a <= 0f ? 0 : (Math.round(a * 248) << 24) | MARK;
            }
            size = 0.6f;
        } else {
            // a badge: its ground sampled on a frame well inside the shape, clear of rounded corners
            int ix = Math.max(2, Math.round((rt - l) * 0.16f)), iy = Math.max(2, Math.round((bm - t) * 0.16f));
            int x0 = l + ix, y0 = t + iy, x1 = rt - ix, y1 = bm - iy;
            if (x1 - x0 < 8 || y1 - y0 < 8) {
                b.recycle();
                return null;
            }
            int[] keyed = key(px, s, x0, y0, x1, y1);
            if (keyed != null) {
                px = keyed;
                size = 0.86f;
            } else {
                float ground = 0f;
                for (int x = x0; x <= x1; x++) ground += luma(px[y0 * s + x]) + luma(px[y1 * s + x]);
                if (ground / (2 * (x1 - x0 + 1)) >= 0.22f) {
                    b.recycle();
                    return null;
                }
                // a dark badge with light lettering: the badge in white, the lettering cut out of it,
                // its corners rounded (some badges are drawn square and leave that to the launcher)
                float rr = Math.min(rt - l, bm - t) * 0.22f;
                for (int i = 0; i < px.length; i++) {
                    int p = px[i], x = i % s, y = i / s;
                    float dx = Math.max(0f, Math.max(l + rr - x, x - (rt - rr))), dy = Math.max(0f, Math.max(t + rr - y, y - (bm - rr)));
                    float corner = Ui.clamp(rr - (float) Math.sqrt(dx * dx + dy * dy) + 0.5f, 0f, 1f);
                    float a = corner * (p >>> 24) / 255f * (1f - smooth((luma(p) - 0.32f) / 0.4f));
                    px[i] = a <= 0f ? 0 : (Math.round(a * 248) << 24) | MARK;
                }
                size = 0.62f;
            }
        }
        b.setPixels(px, 0, s, 0, 0, s, s);
        int out = Math.round(h * size);
        if (out == s) return b;
        Bitmap scaled = Bitmap.createScaledBitmap(b, out, out, true);
        if (scaled != b) b.recycle();
        return scaled;
    }

    /**
     * Keys the ground out of the frame (x0, y0)-(x1, y1) of {@code px}, {@code w} wide: one flat colour
     * or a smooth gradient, carried in from the frame's edges (a Coons patch). What differs from it
     * becomes the ivory mark, its opacity following how much it differs, so lettering keeps its soft
     * edges; outside the frame, nothing. Null when what's left is no logo: too little or too much of
     * it, running off the edge, or a soft wash (a swoosh keyed off a gradient) instead of a clean shape.
     */
    private static int[] key(int[] px, int w, int x0, int y0, int x1, int y1) {
        int c00 = px[y0 * w + x0], c10 = px[y0 * w + x1], c01 = px[y1 * w + x0], c11 = px[y1 * w + x1];
        int[] out = new int[px.length];
        int kept = 0, soft = 0, edge = 0;
        for (int y = y0; y <= y1; y++) {
            float v = (y - y0) / (float) Math.max(1, y1 - y0);
            int left = px[y * w + x0], right = px[y * w + x1];
            for (int x = x0; x <= x1; x++) {
                float u = (x - x0) / (float) Math.max(1, x1 - x0);
                float k00 = (1 - u) * (1 - v), k10 = u * (1 - v), k01 = (1 - u) * v, k11 = u * v;
                int top = px[y0 * w + x], bot = px[y1 * w + x], p = px[y * w + x];
                int dr = r(p) - clampByte((1 - u) * r(left) + u * r(right) + (1 - v) * r(top) + v * r(bot)
                        - (k00 * r(c00) + k10 * r(c10) + k01 * r(c01) + k11 * r(c11)));
                int dg = g(p) - clampByte((1 - u) * g(left) + u * g(right) + (1 - v) * g(top) + v * g(bot)
                        - (k00 * g(c00) + k10 * g(c10) + k01 * g(c01) + k11 * g(c11)));
                int db = bl(p) - clampByte((1 - u) * bl(left) + u * bl(right) + (1 - v) * bl(top) + v * bl(bot)
                        - (k00 * bl(c00) + k10 * bl(c10) + k01 * bl(c01) + k11 * bl(c11)));
                float a = smooth((float) (Math.sqrt(dr * dr + dg * dg + db * db) - 36) / 58f) * (p >>> 24) / 255f;
                if (a <= 0f) continue;
                if (a > 0.5f) {
                    kept++;
                    if (x < x0 + 3 || x > x1 - 3 || y < y0 + 3 || y > y1 - 3) edge++;
                }
                if (a > 0.3f && a < 0.7f) soft++;
                out[y * w + x] = (Math.round(a * 248) << 24) | MARK;
            }
        }
        float cover = kept / (float) ((x1 - x0 + 1) * (y1 - y0 + 1));
        if (cover < 0.008f || cover > 0.55f || edge > (x1 - x0 + y1 - y0) * 0.45f || soft > kept * 0.14f) return null;
        // a busy picture keys into specks, lone pixels with hardly a neighbour: no logo, so no mark
        int specks = 0;
        for (int y = y0 + 1; y < y1; y++) {
            for (int x = x0 + 1; x < x1; x++) {
                if ((out[y * w + x] >>> 24) <= 124) continue;
                int near = ((out[y * w + x - 1] >>> 24) > 124 ? 1 : 0) + ((out[y * w + x + 1] >>> 24) > 124 ? 1 : 0)
                        + ((out[(y - 1) * w + x] >>> 24) > 124 ? 1 : 0) + ((out[(y + 1) * w + x] >>> 24) > 124 ? 1 : 0);
                if (near <= 1) specks++;
            }
        }
        return specks > kept * 0.06f ? null : out;
    }

    private static float smooth(float x) {
        if (x <= 0f) return 0f;
        if (x >= 1f) return 1f;
        return x * x * (3 - 2 * x);
    }

    private static float luma(int c) {
        return (0.2126f * r(c) + 0.7152f * g(c) + 0.0722f * bl(c)) / 255f;
    }

    private static int r(int c) { return (c >> 16) & 255; }
    private static int g(int c) { return (c >> 8) & 255; }
    private static int bl(int c) { return c & 255; }
    private static int clampByte(float v) { return Math.max(0, Math.min(255, Math.round(v))); }
    private static int colorStep(int a, int b) {
        return (Math.abs(r(a) - r(b)) + Math.abs(g(a) - g(b)) + Math.abs(bl(a) - bl(b))) / 3;
    }

    /** Watch's colour: the light its tile casts, and the one its Top Shelf's cards are tinted in. */
    static final int WATCH = 0xFFFF7A45;

    /**
     * Watch's tile, Aura's own: an ember's light out of the dark at one corner, a play mark in a
     * ring, its name, and {@code tag} (BETA) at the top right. Opaque, so it costs a frame no more than an app's banner does.
     */
    static Painter watch(String label, String tag) {
        return (c, w, h) -> {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
            p.setShader(new LinearGradient(0, 0, w, h, 0xFF2B1410, 0xFF0B0A0E, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(new android.graphics.RadialGradient(w * 0.92f, h * 0.05f, w * 0.85f,
                    new int[]{Ui.withAlpha(WATCH, 0xC8), Ui.withAlpha(0xFFE0453A, 0x50), 0x00000000}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);
            // the play mark in its ring, top left where an input's glyph sits
            float r = h * 0.155f;
            playMark(c, p, w * 0.09f + r, h * 0.22f + r, r, Math.max(1.5f, h * 0.022f));
            Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
            t.setTypeface(Ui.heavy);
            t.setTextSize(h * 0.2f);
            t.setColor(0xFFFFFFFF);
            t.setLetterSpacing(-0.02f);
            c.drawText(label, w * 0.09f, h * 0.80f, t);
            // what it still is (BETA), top right where a live input says LIVE: clear glass, not a colour
            tag(c, tag, w, h, 0x33FFFFFF);
        };
    }

    /** Play's colour: a deep violet, beside Watch's ember. */
    static final int PLAY = 0xFF7C5CFF;

    /**
     * Play's tile: violet light from the top right, a play mark, its name and what's inside
     * (add-ons, live TV) under it. Opaque like Watch's.
     */
    static Painter play(String label, String sub) {
        return (c, w, h) -> {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
            p.setShader(new LinearGradient(0, 0, w, h, 0xFF17122E, 0xFF09090F, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(new android.graphics.RadialGradient(w * 0.9f, h * 0.05f, w * 0.85f,
                    new int[]{Ui.withAlpha(PLAY, 0xC0), Ui.withAlpha(0xFF2EC5FF, 0x40), 0x00000000}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);
            float r = h * 0.155f;
            playMark(c, p, w * 0.09f + r, h * 0.2f + r, r, Math.max(1.5f, h * 0.022f));
            Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
            t.setTypeface(Ui.heavy);
            t.setTextSize(h * 0.2f);
            t.setColor(0xFFFFFFFF);
            t.setLetterSpacing(-0.02f);
            c.drawText(label, w * 0.09f, h * 0.74f, t);
            t.setTypeface(Ui.semibold);
            t.setTextSize(h * 0.085f);
            t.setLetterSpacing(0f);
            t.setColor(0xB3FFFFFF);
            c.drawText(sub, w * 0.09f, h * 0.88f, t);
        };
    }

    // ---- the home screen's content tabs (HomeFeeds) -----------------------------------------

    /** Text cut to fit {@code max} px, with an ellipsis. */
    private static String fit(Paint t, String s, float max) {
        if (s == null) return "";
        if (t.measureText(s) <= max) return s;
        int n = t.breakText(s, true, max - t.measureText("…"), null);
        return s.substring(0, Math.max(0, n)) + "…";
    }

    private static Paint words(android.graphics.Typeface face, float size, int color) {
        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
        t.setTypeface(face);
        t.setTextSize(size);
        t.setColor(color);
        return t;
    }

    /** A channel: its logo on dark glass (or its name, large, without one), the name and group under it. */
    static Painter channel(String name, String group, Bitmap logo) {
        return (c, w, h) -> {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
            p.setShader(new LinearGradient(0, 0, w, h, 0xFF1D2233, 0xFF0C0E15, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);
            float pad = w * 0.07f;
            if (logo != null && logo.getWidth() > 0) {
                float boxW = w - pad * 2, boxH = h * 0.5f;
                float s = Math.min(boxW / logo.getWidth(), boxH / logo.getHeight());
                float lw = logo.getWidth() * s, lh = logo.getHeight() * s;
                p.setFilterBitmap(true);
                c.drawBitmap(logo, null, new RectF((w - lw) / 2f, h * 0.1f + (boxH - lh) / 2f, (w + lw) / 2f, h * 0.1f + (boxH + lh) / 2f), p);
            } else {
                Paint big = words(Ui.heavy, h * 0.2f, 0xFFFFFFFF);
                big.setTextAlign(Paint.Align.CENTER);
                c.drawText(fit(big, name, w - pad * 2), w / 2f, h * 0.44f, big);
            }
            Paint t = words(Ui.semibold, h * 0.1f, 0xFFFFFFFF);
            c.drawText(fit(t, name, w - pad * 2), pad, h * 0.8f, t);
            Paint g = words(Ui.medium, h * 0.075f, 0x99FFFFFF);
            c.drawText(fit(g, group, w - pad * 2), pad, h * 0.92f, g);
        };
    }

    private static int team(String hex, int fallback) {
        try {
            return hex == null || hex.isEmpty() ? fallback : 0xFF000000 | Integer.parseInt(hex, 16);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /** A game: the two teams' colours meeting, the league, LIVE (red) or the start time, the teams and the score. */
    static Painter game(Sports.Game g, String liveWord, String when) {
        return (c, w, h) -> {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
            int a = Ui.mix(team(g.awayColor, 0xFF2A3350), 0xFF000000, 0.45f), b = Ui.mix(team(g.homeColor, 0xFF3A2440), 0xFF000000, 0.45f);
            if (SportsBoard.rows) {
                // dark, a strip in each side's colour at the left beside its name (the owner, 2026-12-08)
                p.setColor(SportsBoard.DARK);
                c.drawRect(0, 0, w, h, p);
                float s = Math.max(4, w * 0.018f);
                p.setColor(SportsBoard.lift(team(g.awayColor, 0xFF2A3350)));
                c.drawRect(0, 0, s, h * 0.54f, p);
                p.setColor(SportsBoard.lift(team(g.homeColor, 0xFF3A2440)));
                c.drawRect(0, h * 0.54f, s, h, p);
            } else {
                p.setShader(new LinearGradient(0, 0, w, h, a, b, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, w, h, p);
            }
            p.setShader(new LinearGradient(0, 0, 0, h, 0x33000000, 0xB3000000, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);
            float pad = w * 0.07f;
            Paint lg = words(Ui.bold, h * 0.08f, 0xCCFFFFFF);
            lg.setLetterSpacing(0.12f);
            c.drawText(fit(lg, g.league.toUpperCase(java.util.Locale.ROOT), w * 0.55f), pad, h * 0.17f, lg);
            if (g.live()) tag(c, liveWord, w, h, 0xFFE5304A);
            else tag(c, when, w, h, 0x40FFFFFF);
            boolean scores = !g.state.equals("pre") && !g.homeScore.isEmpty();
            Paint nm = words(Ui.bold, h * 0.135f, 0xFFFFFFFF);
            Paint sc = words(Ui.heavy, h * 0.15f, 0xFFFFFFFF);
            sc.setTextAlign(Paint.Align.RIGHT);
            float nameMax = w - pad * 2 - (scores ? sc.measureText("888") + pad * 0.5f : 0);
            String away = g.away.length() > 16 && !g.awayShort.isEmpty() ? g.awayShort : g.away;
            String home = g.home.length() > 16 && !g.homeShort.isEmpty() ? g.homeShort : g.home;
            c.drawText(fit(nm, away, nameMax), pad, h * 0.44f, nm);
            c.drawText(fit(nm, home, nameMax), pad, h * 0.64f, nm);
            if (scores) {
                c.drawText(g.awayScore, w - pad, h * 0.445f, sc);
                c.drawText(g.homeScore, w - pad, h * 0.645f, sc);
            }
            Paint ck = words(Ui.medium, h * 0.085f, 0xB3FFFFFF);
            String foot = g.live() || g.state.equals("post") ? g.clock : (g.networks.isEmpty() ? g.clock : android.text.TextUtils.join(" · ", g.networks));
            c.drawText(fit(ck, foot, w - pad * 2), pad, h * 0.88f, ck);
        };
    }

    /** A film or series: its poster at the left, blurred-looking colour from it behind, the name beside. */
    static Painter film(String name, String year, Bitmap poster) {
        return (c, w, h) -> {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
            int tone = poster != null ? Ui.tone(poster, 0xFF1C2030) : 0xFF1C2030;
            p.setShader(new LinearGradient(0, 0, w, h, Ui.mix(tone, 0xFF000000, 0.35f), Ui.mix(tone, 0xFF000000, 0.8f), Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);
            float pw = 0;
            if (poster != null && poster.getHeight() > 0) {
                pw = h * poster.getWidth() / (float) poster.getHeight();
                pw = Math.min(pw, w * 0.45f);
                p.setFilterBitmap(true);
                c.drawBitmap(poster, null, new RectF(0, 0, pw, h), p);
            }
            float x = pw + w * 0.06f, max = w - x - w * 0.05f;
            Paint t = words(Ui.bold, h * 0.12f, 0xFFFFFFFF);
            // the name over up to three lines
            String rest = name == null ? "" : name;
            float y = h * 0.3f;
            for (int line = 0; line < 3 && !rest.isEmpty(); line++) {
                int n = t.breakText(rest, true, max, null);
                if (n < rest.length() && line < 2) {
                    int sp = rest.lastIndexOf(' ', n);
                    if (sp > 0) n = sp;
                }
                String part = line == 2 ? fit(t, rest, max) : rest.substring(0, n);
                c.drawText(part.trim(), x, y, t);
                rest = n < rest.length() ? rest.substring(n).trim() : "";
                y += h * 0.15f;
            }
            if (year != null && !year.isEmpty()) {
                Paint s = words(Ui.medium, h * 0.085f, 0xB3FFFFFF);
                c.drawText(fit(s, year, max), x, h * 0.88f, s);
            }
        };
    }

    /** An action at the head of a tab (All channels, Search, Add a list): a mark in a ring, its name and a line under it. */
    static Painter action(String label, String sub, int color) {
        return (c, w, h) -> {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
            p.setShader(new LinearGradient(0, 0, w, h, Ui.mix(color, 0xFF000000, 0.55f), 0xFF0A0A10, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);
            float r = h * 0.14f;
            playMark(c, p, w * 0.09f + r, h * 0.18f + r, r, Math.max(1.5f, h * 0.02f));
            Paint t = words(Ui.heavy, h * 0.16f, 0xFFFFFFFF);
            c.drawText(fit(t, label, w * 0.84f), w * 0.09f, h * 0.74f, t);
            Paint s = words(Ui.semibold, h * 0.08f, 0xB3FFFFFF);
            c.drawText(fit(s, sub, w * 0.84f), w * 0.09f, h * 0.88f, s);
        };
    }

    /** A tile's tag at its top right (LIVE, BETA): white capitals on a capsule of {@code fill}. */
    private static void tag(Canvas c, String word, int w, int h, int fill) {
        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
        t.setTypeface(Ui.bold);
        t.setTextSize(h * 0.085f);
        t.setLetterSpacing(0.18f);
        float tw = t.measureText(word), ph = h * 0.15f, pw = tw + h * 0.16f, px = w - pw - w * 0.06f, py = h * 0.1f;
        t.setColor(fill);
        c.drawRoundRect(px, py, px + pw, py + ph, ph / 2f, ph / 2f, t);
        t.setColor(0xFFFFFFFF);
        c.drawText(word, px + h * 0.08f, py + ph * 0.72f, t);
    }

    /** Watch's mark: a white play triangle in a ring {@code r} across its radius, centred on ({@code cx}, {@code cy}). Leaves {@code p} filling. */
    static void playMark(Canvas c, Paint p, float cx, float cy, float r, float stroke) {
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(stroke);
        p.setColor(0xE6FFFFFF);
        c.drawCircle(cx, cy, r, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFFFFFFF);
        android.graphics.Path tri = new android.graphics.Path();
        tri.moveTo(cx - r * 0.30f, cy - r * 0.46f);
        tri.lineTo(cx + r * 0.50f, cy);
        tri.lineTo(cx - r * 0.30f, cy + r * 0.46f);
        tri.close();
        c.drawPath(tri, p);
    }

    /** A live HDMI source on glass: the glyph of what's plugged in, its name and a red LIVE tag. */
    static Painter input(Context ctx, String label, int glyph) {
        return (c, w, h) -> {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            Drawable d = ctx.getDrawable(glyph).mutate();
            d.setTint(0xFFFFFFFF);
            int s = Math.round(h * 0.30f), x = Math.round(w * 0.09f), y = Math.round(h * 0.22f);
            d.setBounds(x, y, x + s, y + s);
            d.draw(c);
            Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
            t.setTypeface(Ui.heavy);
            t.setTextSize(h * 0.2f);
            t.setColor(0xFFFFFFFF);
            t.setLetterSpacing(-0.02f);
            c.drawText(label, x, h * 0.80f, t);
            // LIVE tag, top right
            tag(c, Words.get(R.string.live), w, h, 0xFFE5304A);
        };
    }

    private static void banner(Canvas c, Drawable d, int w, int h) {
        c.drawColor(0xFF1E1C1A);
        Drawable copy = d.getConstantState() != null ? d.getConstantState().newDrawable().mutate() : d;
        int iw = copy.getIntrinsicWidth(), ih = copy.getIntrinsicHeight();
        if (iw > 0 && ih > 0) {
            float s = Math.max(w / (float) iw, h / (float) ih);
            int dw = Math.round(iw * s), dh = Math.round(ih * s);
            copy.setBounds((w - dw) / 2, (h - dh) / 2, (w - dw) / 2 + dw, (h - dh) / 2 + dh);
        } else {
            copy.setBounds(0, 0, w, h);
        }
        copy.draw(c);
    }

    private static void icon(Canvas c, Drawable icon, int color, int w, int h) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        p.setShader(new LinearGradient(0, 0, w * 0.6f, h, Ui.mix(color, 0xFF000000, 0.35f), Ui.mix(color, 0xFF000000, 0.8f),
                Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        if (icon == null) return;
        Drawable copy = icon.getConstantState() != null ? icon.getConstantState().newDrawable().mutate() : icon;
        int s = Math.round(h * 0.58f);
        copy.setBounds((w - s) / 2, (h - s) / 2, (w + s) / 2, (h + s) / 2);
        copy.draw(c);
    }
}
