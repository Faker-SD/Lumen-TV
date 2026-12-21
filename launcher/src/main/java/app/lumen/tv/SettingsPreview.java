package app.lumen.tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

import java.util.List;

/**
 * Settings' small pictures at the right (the owner, 2026-12-21: "que me enseñe cómo se vería"): a whole screen of the
 * place the row in focus sets, drawn small: the home screen with your wallpaper and your tiles, Live TV, Movies or
 * Sports as they look. Drawn once, still.
 */
final class SettingsPreview {
    private SettingsPreview() { }


    /** A small screen: black, rounded, a fine line round it; {@code d} draws what's on it. */
    private abstract static class Screen extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);

        Screen(Context c) {
            super(c);
        }

        abstract void d(Canvas c, float w, float h);

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), r = Ui.dpf(14);
            Path clip = new Path();
            clip.addRoundRect(new RectF(0, 0, w, h), r, r, Path.Direction.CW);
            c.save();
            c.clipPath(clip);
            c.drawColor(0xFF000000);
            d(c, w, h);
            c.restore();
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Ui.dpf(1));
            p.setColor(0x4DFFFFFF);
            c.drawRoundRect(new RectF(0.5f, 0.5f, w - 0.5f, h - 0.5f), r, r, p);
            p.setStyle(Paint.Style.FILL);
        }

        void box(Canvas c, float l, float t, float r, float b, float rad, int color) {
            p.setShader(null);
            p.setColor(color);
            c.drawRoundRect(new RectF(l, t, r, b), rad, rad, p);
        }

        void text(Canvas c, String s, float x, float y, float size, int color, boolean bold, Paint.Align a) {
            p.setShader(null);
            p.setColor(color);
            p.setTextSize(size);
            p.setTypeface(bold ? Ui.bold : Ui.medium);
            p.setTextAlign(a);
            c.drawText(s, x, y, p);
        }

        /** Home's tabs at the top, the one picked lit. */
        void tabs(Canvas c, float w, float h, int on) {
            float tw = w * 0.36f, x = (w - tw) / 2, y = h * 0.035f, th = h * 0.07f;
            box(c, x, y, x + tw, y + th, th / 2, 0x33FFFFFF);
            float cell = tw / 4;
            box(c, x + cell * on + 2, y + 2, x + cell * (on + 1) - 2, y + th - 2, th / 2, 0x55FFFFFF);
            String[] n = {"All apps", "Sports", "Movies", "Live TV"};
            for (int i = 0; i < 4; i++) text(c, n[i], x + cell * i + cell / 2, y + th * 0.68f, th * 0.42f, 0xFFFFFFFF, i == on, Paint.Align.CENTER);
        }
    }

    /** The home screen: the wallpaper (or solid black), home's tabs, a greeting and two rows of your apps as chosen. */
    static View home(Context c, List<AppRepo.App> apps, Backdrop backdrop) {
        final Bitmap wall = Prefs.on(c, Prefs.BLACK) || backdrop == null ? null : backdrop.picture();
        final String style = Prefs.tileStyle(c);
        final java.util.List<AppRepo.App> some = new java.util.ArrayList<>();
        if (apps != null) for (AppRepo.App a : apps) if (some.size() < 8) some.add(a);
        return new Screen(c) {
            @Override
            void d(Canvas cv, float w, float h) {
                if (wall != null && !wall.isRecycled()) {
                    float k = Math.max(w / wall.getWidth(), h / wall.getHeight());
                    android.graphics.Matrix m = new android.graphics.Matrix();
                    m.setScale(k, k);
                    m.postTranslate((w - wall.getWidth() * k) / 2f, (h - wall.getHeight() * k) / 2f);
                    cv.drawBitmap(wall, m, p);
                }
                tabs(cv, w, h, 0);
                text(cv, "Good afternoon", w * 0.05f, h * 0.24f, h * 0.075f, 0xFFFFFFFF, true, Paint.Align.LEFT);
                text(cv, "Monday, 21 December", w * 0.05f, h * 0.31f, h * 0.04f, 0xB3FFFFFF, false, Paint.Align.LEFT);
                float gap = w * 0.025f, tw = (w - w * 0.1f - gap * 3) / 4f, th = tw * 9 / 16f;
                for (int i = 0; i < some.size(); i++) {
                    float x = w * 0.05f + (i % 4) * (tw + gap), y = h * 0.42f + (i / 4) * (th + gap * 1.4f);
                    Bitmap b = Bitmap.createBitmap(Math.max(1, (int) tw), Math.max(1, (int) th), Bitmap.Config.ARGB_8888);
                    try {
                        Tiles.forStyle(some.get(i), style).paint(new Canvas(b), b.getWidth(), b.getHeight());
                    } catch (RuntimeException ignored) {
                    }
                    Path t = new Path();
                    float tr = th * 0.14f;
                    t.addRoundRect(new RectF(x, y, x + tw, y + th), tr, tr, Path.Direction.CW);
                    cv.save();
                    cv.clipPath(t);
                    cv.drawBitmap(b, x, y, p);
                    cv.restore();
                    b.recycle();
                    if (i == 0) {
                        p.setStyle(Paint.Style.STROKE);
                        p.setStrokeWidth(Ui.dpf(1.5f));
                        p.setColor(0xFFFFFFFF);
                        cv.drawRoundRect(new RectF(x, y, x + tw, y + th), tr, tr, p);
                        p.setStyle(Paint.Style.FILL);
                    }
                }
            }
        };
    }

    /** Live TV: the countries as cards at the left, Channels with its count, the categories as pills, the channels as lines. */
    static View live(Context c) {
        return new Screen(c) {
            @Override
            void d(Canvas cv, float w, float h) {
                tabs(cv, w, h, 3);
                int[] flags = {0xFF006847, 0xFFB22234, 0xFFAA151B, 0xFF0055A4, 0xFF009C3B};
                String[] countries = {"México", "USA", "España", "France", "Brasil"};
                float lx = w * 0.03f, lw = w * 0.24f, y0 = h * 0.15f, rh = h * 0.1f;
                for (int i = 0; i < countries.length; i++) {
                    float y = y0 + i * (rh + h * 0.02f);
                    box(cv, lx, y, lx + lw, y + rh, rh * 0.25f, i == 0 ? Tint.a(0x40) : 0x14FFFFFF);
                    box(cv, lx + rh * 0.2f, y + rh * 0.28f, lx + rh * 0.2f + rh * 0.62f, y + rh * 0.72f, 2, flags[i]);
                    text(cv, countries[i], lx + rh * 1.05f, y + rh * 0.64f, rh * 0.36f, 0xFFFFFFFF, i == 0, Paint.Align.LEFT);
                }
                float x = lx + lw + w * 0.03f;
                text(cv, "Channels", x, h * 0.21f, h * 0.06f, 0xFFFFFFFF, true, Paint.Align.LEFT);
                box(cv, x + w * 0.17f, h * 0.16f, x + w * 0.3f, h * 0.22f, h * 0.03f, Tint.a(0x40));
                text(cv, "4,210", x + w * 0.235f, h * 0.205f, h * 0.035f, Tint.main, true, Paint.Align.CENTER);
                String[] pills = {"All", "Sports", "News", "Movies"};
                float px = x;
                for (int i = 0; i < pills.length; i++) {
                    float pw = w * 0.085f;
                    box(cv, px, h * 0.26f, px + pw, h * 0.32f, h * 0.03f, i == 0 ? Tint.main : 0x1FFFFFFF);
                    text(cv, pills[i], px + pw / 2, h * 0.303f, h * 0.03f, 0xFFFFFFFF, i == 0, Paint.Align.CENTER);
                    px += pw + w * 0.012f;
                }
                String[] names = {"ESPN", "Fox Sports", "TUDN", "Azteca 7", "Canal 5"};
                String[] on = {"SportsCenter", "Premier League", "Liga MX", "Noticias", "Película"};
                // Squares, when that's the view picked: three across, the logo over the name
                if (!LivePage.isList(getContext())) {
                    float gw = (w * 0.97f - x - w * 0.02f * 2) / 3f, gh = h * 0.2f;
                    for (int i = 0; i < 6; i++) {
                        float gx = x + (i % 3) * (gw + w * 0.02f), gy = h * 0.36f + (i / 3) * (gh + h * 0.03f);
                        box(cv, gx, gy, gx + gw, gy + gh, h * 0.03f, i == 0 ? Tint.a(0x33) : 0x0FFFFFFF);
                        box(cv, gx + gw * 0.3f, gy + gh * 0.14f, gx + gw * 0.7f, gy + gh * 0.56f, h * 0.015f, 0xFF181B22);
                        text(cv, names[i % names.length], gx + gw / 2, gy + gh * 0.82f, h * 0.032f, 0xFFFFFFFF, true, Paint.Align.CENTER);
                    }
                    return;
                }
                for (int i = 0; i < names.length; i++) {
                    float y = h * 0.36f + i * h * 0.12f, r = w * 0.97f;
                    box(cv, x, y, r, y + h * 0.105f, h * 0.025f, 0x0FFFFFFF);
                    box(cv, x + w * 0.01f, y + h * 0.015f, x + w * 0.1f, y + h * 0.09f, h * 0.015f, 0xFF181B22);
                    text(cv, names[i], x + w * 0.115f, y + h * 0.048f, h * 0.036f, 0xFFFFFFFF, true, Paint.Align.LEFT);
                    text(cv, on[i], x + w * 0.115f, y + h * 0.085f, h * 0.028f, 0x8AFFFFFF, false, Paint.Align.LEFT);
                    box(cv, r - w * 0.14f, y + h * 0.07f, r - w * 0.02f, y + h * 0.078f, 2, 0x33FFFFFF);
                    box(cv, r - w * 0.14f, y + h * 0.07f, r - w * 0.14f + w * 0.12f * (0.25f + 0.15f * i), y + h * 0.078f, 2, 0xFFFFFFFF);
                }
            }
        };
    }

    /** Movies: the spotlight with its title and lines, and a row of posters under it. */
    static View movies(Context c) {
        return new Screen(c) {
            @Override
            void d(Canvas cv, float w, float h) {
                p.setShader(new LinearGradient(0, 0, w, h, new int[]{0xFF3A1F12, 0xFF8A3B1A, 0xFF1A0E0A}, null, Shader.TileMode.CLAMP));
                cv.drawRect(0, 0, w, h * 0.72f, p);
                p.setShader(new LinearGradient(0, h * 0.35f, 0, h * 0.75f, 0x00000000, 0xFF000000, Shader.TileMode.CLAMP));
                cv.drawRect(0, 0, w, h * 0.75f, p);
                p.setShader(new LinearGradient(0, 0, w * 0.6f, 0, 0xCC000000, 0x00000000, Shader.TileMode.CLAMP));
                cv.drawRect(0, 0, w, h * 0.75f, p);
                p.setShader(null);
                tabs(cv, w, h, 2);
                text(cv, "THE FILM", w * 0.05f, h * 0.36f, h * 0.1f, 0xFFF2B33D, true, Paint.Align.LEFT);
                text(cv, "Movie  •  Action  •  2h 9m  •  2024", w * 0.05f, h * 0.43f, h * 0.035f, 0xE6FFFFFF, false, Paint.Align.LEFT);
                for (int i = 0; i < 3; i++) box(cv, w * 0.05f, h * (0.47f + i * 0.04f), w * (i == 2 ? 0.3f : 0.42f), h * (0.49f + i * 0.04f), 2, 0x66FFFFFF);
                int[] posters = {0xFFE07A2E, 0xFF7A3FBF, 0xFF2F7DE0, 0xFFD93A4A, 0xFF2EA37A, 0xFFE0C02E, 0xFF5A5F73};
                float pw = w * 0.115f, ph = pw * 1.45f, y = h - ph - h * 0.04f;
                for (int i = 0; i < posters.length; i++) {
                    float x = w * 0.05f + i * (pw + w * 0.015f);
                    p.setShader(new LinearGradient(0, y, 0, y + ph, posters[i], Ui.mix(posters[i], 0xFF000000, 0.55f), Shader.TileMode.CLAMP));
                    cv.drawRoundRect(new RectF(x, y, x + pw, y + ph), pw * 0.1f, pw * 0.1f, p);
                    p.setShader(null);
                    if (i == 0) {
                        p.setStyle(Paint.Style.STROKE);
                        p.setStrokeWidth(Ui.dpf(1.5f));
                        p.setColor(Tint.main);
                        cv.drawRoundRect(new RectF(x, y, x + pw, y + ph), pw * 0.1f, pw * 0.1f, p);
                        p.setStyle(Paint.Style.FILL);
                    }
                }
            }
        };
    }

    /** Sports as it is set now: the keys and days, the games' cards in the look chosen, and on the board the big score and the table. */
    static View sport(Context c) {
        final String cards = Prefs.of(c).getString(SportsBoard.CARDS, "phone");
        final boolean board = SportsBoard.on(c);
        return new Screen(c) {
            @Override
            void d(Canvas cv, float w, float h) {
                tabs(cv, w, h, 1);
                float x0 = w * 0.04f, chip = h * 0.055f;
                String[] keys = {"All Events", "Tables", "Multi", "Look"};
                float kx = x0;
                for (int i = 0; i < keys.length; i++) {
                    float kw = w * (i == 0 ? 0.11f : 0.075f);
                    box(cv, kx, h * 0.14f, kx + kw, h * 0.14f + chip, chip / 2, i == 0 ? Tint.main : 0x26FFFFFF);
                    text(cv, keys[i], kx + kw / 2, h * 0.14f + chip * 0.68f, chip * 0.45f, 0xFFFFFFFF, i == 0, Paint.Align.CENTER);
                    kx += kw + w * 0.01f;
                }
                String[] days = {"Yesterday", "Today", "Tomorrow", "Wed 23"};
                kx = x0;
                for (int i = 0; i < days.length; i++) {
                    float kw = w * 0.085f;
                    if (i == 1) {
                        p.setStyle(Paint.Style.STROKE);
                        p.setColor(Tint.main);
                        p.setStrokeWidth(Ui.dpf(1));
                        cv.drawRoundRect(new RectF(kx, h * 0.215f, kx + kw, h * 0.215f + chip), chip / 2, chip / 2, p);
                        p.setStyle(Paint.Style.FILL);
                    }
                    text(cv, days[i], kx + kw / 2, h * 0.215f + chip * 0.68f, chip * 0.45f, 0xFFFFFFFF, i == 1, Paint.Align.CENTER);
                    kx += kw + w * 0.008f;
                }
                String[][] games = {{"Arsenal", "3", "Chelsea", "1"}, {"Real Madrid", "2", "Barcelona", "2"}, {"Lakers", "98", "Celtics", "101"}};
                int[][] colours = {{0xFFE0262B, 0xFF1C4AA8}, {0xFFE6E6E6, 0xFFA2214B}, {0xFF6A2C91, 0xFF007A33}};
                float cw = board ? w * 0.5f : w - x0 * 2, ch = h * 0.19f;
                for (int i = 0; i < 3; i++) {
                    float x = x0, y = h * 0.31f + i * (ch + h * 0.025f);
                    RectF card = new RectF(x, y, x + cw, y + ch);
                    float r = ch * 0.16f;
                    Path clip = new Path();
                    clip.addRoundRect(card, r, r, Path.Direction.CW);
                    cv.save();
                    cv.clipPath(clip);
                    if (cards.equals("colours")) {
                        p.setColor(Ui.mix(colours[i][0], 0xFF000000, 0.35f));
                        cv.drawRect(x, y, x + cw, y + ch / 2, p);
                        p.setColor(Ui.mix(colours[i][1], 0xFF000000, 0.35f));
                        cv.drawRect(x, y + ch / 2, x + cw, y + ch, p);
                    } else {
                        p.setColor(cards.equals("phone") ? 0xFF171A21 : 0xFF15171F);
                        cv.drawRect(card, p);
                        float sw = cards.equals("phone") ? ch * 0.05f : ch * 0.08f;
                        p.setColor(colours[i][0]);
                        cv.drawRect(x, y, x + sw, y + ch / 2, p);
                        p.setColor(colours[i][1]);
                        cv.drawRect(x, y + ch / 2, x + sw, y + ch, p);
                    }
                    cv.restore();
                    for (int k = 0; k < 2; k++) {
                        float ty = y + ch * (k == 0 ? 0.4f : 0.8f);
                        p.setColor(colours[i][k]);
                        cv.drawCircle(x + ch * 0.28f, ty - ch * 0.08f, ch * 0.11f, p);
                        text(cv, games[i][k * 2], x + ch * 0.5f, ty, ch * 0.2f, 0xFFFFFFFF, true, Paint.Align.LEFT);
                        text(cv, games[i][k * 2 + 1], x + cw - ch * 0.25f, ty, ch * 0.22f, 0xFFFFFFFF, true, Paint.Align.RIGHT);
                    }
                }
                if (board) {
                    // the game in focus, large, and the competition's table under it
                    float x = x0 + cw + w * 0.03f, bw = w - x - x0, by = h * 0.31f, bh = ch * 1.25f;
                    box(cv, x, by, x + bw, by + bh, bh * 0.14f, 0xFF171A21);
                    box(cv, x + bw * 0.68f, by, x + bw, by + bh, bh * 0.14f, 0xFF2B3A9E);
                    text(cv, "Arsenal   3", x + bw * 0.06f, by + bh * 0.4f, bh * 0.16f, 0xFFFFFFFF, true, Paint.Align.LEFT);
                    text(cv, "Chelsea   1", x + bw * 0.06f, by + bh * 0.78f, bh * 0.16f, 0xFFFFFFFF, true, Paint.Align.LEFT);
                    box(cv, x + bw * 0.73f, by + bh * 0.25f, x + bw * 0.93f, by + bh * 0.42f, bh * 0.08f, 0xFFE5304A);
                    text(cv, "LIVE", x + bw * 0.83f, by + bh * 0.37f, bh * 0.11f, 0xFFFFFFFF, true, Paint.Align.CENTER);
                    text(cv, "67'", x + bw * 0.73f, by + bh * 0.66f, bh * 0.16f, 0xFFFFFFFF, true, Paint.Align.LEFT);
                    int[] rows = {0xFF1C4AA8, 0xFFE0262B, 0xFF6A2C91, 0xFF007A33, 0xFFE0C02E};
                    for (int i = 0; i < rows.length; i++) {
                        float ry = by + bh + h * 0.04f + i * h * 0.065f;
                        p.setShader(new LinearGradient(x, 0, x + bw, 0, rows[i], 0x22FFFFFF, Shader.TileMode.CLAMP));
                        cv.drawRoundRect(new RectF(x, ry, x + bw, ry + h * 0.05f), h * 0.025f, h * 0.025f, p);
                        p.setShader(null);
                        text(cv, (i + 1) + "", x + bw * 0.04f, ry + h * 0.037f, h * 0.03f, 0xFFFFFFFF, true, Paint.Align.LEFT);
                    }
                }
            }
        };
    }
}
