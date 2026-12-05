package app.lumen.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/**
 * Movies in small, as the Look settings now have it (the owner, 2026-12-05: "que me enseñe cómo se vería"): the
 * spotlight or none, Continue watching wide or as posters, the posters' size, names under them, their corners, the
 * outline round the one in focus, the accent and pure black. Drawn from the settings each time, so a choice shows
 * at once.
 */
final class LookPreview extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    /** How much smaller than the screen (960 dp across) it's drawn. */
    private float k = 0.3f;

    LookPreview(Context c) {
        super(c);
    }

    /** A setting changed (a switch, which doesn't build the page again): drawn again. */
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener changed = (sp, key) -> postInvalidate();

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        Prefs.of(getContext()).registerOnSharedPreferenceChangeListener(changed);
    }

    @Override
    protected void onDetachedFromWindow() {
        Prefs.of(getContext()).unregisterOnSharedPreferenceChangeListener(changed);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onMeasure(int w, int h) {
        int width = MeasureSpec.getSize(w);
        // a TV's shape
        setMeasuredDimension(width, width * 9 / 16);
    }

    @Override
    protected void onDraw(Canvas c) {
        Context ctx = getContext();
        float w = getWidth(), h = getHeight();
        k = w / Ui.dpf(960);
        boolean pure = Prefs.of(ctx).getBoolean(PlayHub.PURE_KEY, false);
        String banner = PlayHub.banner(ctx);
        String view = PlayHub.view(ctx);
        boolean wideAll = PlayHub.landscape(ctx);
        boolean cwWide = Prefs.of(ctx).getString(PlayHub.CW_KEY, "wide").equals("wide");
        boolean names = Prefs.of(ctx).getBoolean(PlayHub.NAMES_KEY, true);
        float corner = PlayHub.corners(ctx) * k * 1.6f;
        int ring = PlayHub.ringColor(ctx), accent = PlayHub.accent(ctx);
        float pw = Ui.dpf(PlayHub.posterW(ctx)) * k, cww = Ui.dpf(PlayHub.cwPosterW(ctx)) * k;
        float edge = Ui.dpf(10) * k * 3;

        // the screen
        p.setShader(null);
        p.setColor(pure ? 0xFF000000 : 0xFF0E1020);
        r.set(0, 0, w, h);
        c.drawRoundRect(r, Ui.dpf(10), Ui.dpf(10), p);
        c.save();
        c.clipRect(0, 0, w, h);
        float y = edge;
        // the spotlight: a picture fading into the page, a title and a line under it
        if (!"off".equals(banner)) {
            float bh = h * 0.42f;
            p.setShader(new LinearGradient(0, 0, w, bh, 0xFF4A3B6B, 0xFF1D4E6E, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, bh, p);
            p.setShader(new LinearGradient(0, bh * 0.4f, 0, bh, 0x00000000, pure ? 0xFF000000 : 0xFF0E1020, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, bh, p);
            p.setShader(null);
            p.setColor(0xFFFFFFFF);
            r.set(edge, bh * 0.45f, edge + w * 0.28f, bh * 0.45f + h * 0.05f);
            c.drawRoundRect(r, 3, 3, p);
            p.setColor(0x99FFFFFF);
            r.set(edge, bh * 0.45f + h * 0.08f, edge + w * 0.4f, bh * 0.45f + h * 0.105f);
            c.drawRoundRect(r, 2, 2, p);
            // its button, in the accent
            p.setColor(accent);
            r.set(edge, bh * 0.45f + h * 0.14f, edge + w * 0.09f, bh * 0.45f + h * 0.19f);
            c.drawRoundRect(r, h, h, p);
            y = bh + h * 0.02f;
        }
        // Continue watching: wide cards or posters, a line of how far along in the accent
        y = label(c, edge, y, w * 0.22f);
        float cw = cwWide ? cww * 1.78f : cww, ch = cwWide ? cww : cww * 1.5f;
        float x = edge;
        for (int i = 0; i < 6 && x < w; i++) {
            card(c, x, y, cw, ch, corner, i == 0 ? ring : 0, 0xFF2B3150 + i * 0x00060A12);
            p.setColor(0x40FFFFFF);
            c.drawRect(x + cw * 0.06f, y + ch - ch * 0.08f, x + cw * 0.94f, y + ch - ch * 0.06f, p);
            p.setColor(accent);
            c.drawRect(x + cw * 0.06f, y + ch - ch * 0.08f, x + cw * (0.2f + 0.12f * (i % 4)), y + ch - ch * 0.06f, p);
            if (names) nameLines(c, x, y + ch, cw);
            x += cw + Ui.dpf(8) * k * 2;
        }
        y += ch + (names ? h * 0.07f : h * 0.03f);
        // the rows of posters (in lines, in the grid view), their size and corners, wide when chosen
        float cardW = wideAll ? pw * 1.8f : pw, ph = wideAll ? pw : pw * 1.5f;
        int lines = view.equals("grid") ? 2 : 1;
        for (int rowN = 0; rowN < 2 && y < h; rowN++) {
            y = label(c, edge, y, w * (rowN == 0 ? 0.16f : 0.2f));
            for (int line = 0; line < lines && y < h; line++) {
                x = edge;
                for (int i = 0; i < 12 && x + cardW <= w - edge * 0.3f; i++) {
                    card(c, x, y, cardW, ph, corner, 0, 0xFF3A2F4E + ((i + rowN * 3) % 8) * 0x00080406);
                    if (names) nameLines(c, x, y + ph, cardW);
                    x += cardW + Ui.dpf(8) * k * 2;
                }
                y += ph + (names ? h * 0.06f : h * 0.025f);
            }
        }
        c.restore();
    }

    private float label(Canvas c, float x, float y, float len) {
        p.setShader(null);
        p.setColor(0xCCFFFFFF);
        r.set(x, y, x + len, y + getHeight() * 0.03f);
        c.drawRoundRect(r, 2, 2, p);
        return y + getHeight() * 0.055f;
    }

    private void card(Canvas c, float x, float y, float w, float h, float corner, int ring, int fill) {
        p.setShader(new LinearGradient(x, y, x + w, y + h, fill, 0xFF15182A, Shader.TileMode.CLAMP));
        r.set(x, y, x + w, y + h);
        c.drawRoundRect(r, corner, corner, p);
        p.setShader(null);
        if (ring != 0) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(2f, Ui.dpf(2) * k * 2));
            p.setColor(ring);
            c.drawRoundRect(r, corner, corner, p);
            p.setStyle(Paint.Style.FILL);
        }
    }

    private void nameLines(Canvas c, float x, float y, float w) {
        p.setShader(null);
        p.setColor(0xB3FFFFFF);
        float hh = getHeight();
        r.set(x, y + hh * 0.012f, x + w * 0.8f, y + hh * 0.03f);
        c.drawRoundRect(r, 2, 2, p);
    }

    /** A small drawing of one of Movies' views, for its choice. */
    static final class Sketch extends View {
        private final String kind;
        private final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF b = new RectF();

        Sketch(Context c, String kind) {
            super(c);
            this.kind = kind;
            q.setColor(0xFFB8BCC8);
        }

        private void box(Canvas c, float l, float t, float r, float bt) {
            b.set(l, t, r, bt);
            c.drawRoundRect(b, 3, 3, q);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), g = w * 0.03f;
            if (kind.equals("modern")) {
                box(c, g, g, w - g, h * 0.62f);
                float cw = (w - g * 5) / 4;
                for (int i = 0; i < 4; i++) box(c, g + i * (cw + g), h * 0.7f, g + i * (cw + g) + cw, h - g);
            } else if (kind.equals("grid")) {
                float cw = (w - g * 6) / 5, ch = (h - g * 4) / 3;
                for (int r = 0; r < 3; r++) for (int i = 0; i < 5; i++)
                    box(c, g + i * (cw + g), g + r * (ch + g), g + i * (cw + g) + cw, g + r * (ch + g) + ch * (r == 2 ? 0.6f : 1f));
            } else {
                float cw = (w - g * 5) / 4, ch = (h - g * 4) / 3;
                for (int r = 0; r < 3; r++) for (int i = 0; i < 4; i++)
                    box(c, g + i * (cw + g), g + r * (ch + g), g + i * (cw + g) + cw, g + r * (ch + g) + ch);
            }
        }
    }
}
