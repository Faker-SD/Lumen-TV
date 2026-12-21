package app.lumen.tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import java.util.List;

/**
 * Settings' small pictures at the left (the owner, 2026-12-21: "que me enseñe cómo se vería"): the home screen with
 * the wallpaper and the tiles as chosen now, or a sports card in the look chosen now. Drawn once, still.
 */
final class SettingsPreview {
    private SettingsPreview() { }

    /** The home screen: the wallpaper (or solid black) under a row of three of your apps in the tile look chosen. */
    static View home(Context c, List<AppRepo.App> apps, Backdrop backdrop) {
        final Bitmap wall = Prefs.on(c, Prefs.BLACK) || backdrop == null ? null : backdrop.picture();
        final String style = Prefs.tileStyle(c);
        final java.util.List<AppRepo.App> some = new java.util.ArrayList<>();
        if (apps != null) for (AppRepo.App a : apps) if (some.size() < 3) some.add(a);
        return new View(c) {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);

            @Override
            protected void onDraw(Canvas cv) {
                int w = getWidth(), h = getHeight();
                float r = Ui.dpf(14);
                android.graphics.Path clip = new android.graphics.Path();
                clip.addRoundRect(new RectF(0, 0, w, h), r, r, android.graphics.Path.Direction.CW);
                cv.save();
                cv.clipPath(clip);
                cv.drawColor(0xFF000000);
                if (wall != null && !wall.isRecycled()) {
                    float k = Math.max(w / (float) wall.getWidth(), h / (float) wall.getHeight());
                    android.graphics.Matrix m = new android.graphics.Matrix();
                    m.setScale(k, k);
                    m.postTranslate((w - wall.getWidth() * k) / 2f, (h - wall.getHeight() * k) / 2f);
                    cv.drawBitmap(wall, m, p);
                }
                // the row of tiles across the lower half
                float gap = w * 0.04f, tw = (w - gap * 4) / 3f, th = tw * 9 / 16f, y = h * 0.52f;
                for (int i = 0; i < some.size(); i++) {
                    float x = gap + i * (tw + gap);
                    Bitmap b = Bitmap.createBitmap(Math.max(1, (int) tw), Math.max(1, (int) th), Bitmap.Config.ARGB_8888);
                    Canvas bc = new Canvas(b);
                    try {
                        Tiles.forStyle(some.get(i), style).paint(bc, b.getWidth(), b.getHeight());
                    } catch (RuntimeException ignored) {
                    }
                    android.graphics.Path t = new android.graphics.Path();
                    float tr = th * 0.14f;
                    t.addRoundRect(new RectF(x, y, x + tw, y + th), tr, tr, android.graphics.Path.Direction.CW);
                    cv.save();
                    cv.clipPath(t);
                    cv.drawBitmap(b, x, y, p);
                    cv.restore();
                    b.recycle();
                }
                cv.restore();
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Ui.dpf(1));
                p.setColor(0x40FFFFFF);
                cv.drawRoundRect(new RectF(0, 0, w, h), r, r, p);
                p.setStyle(Paint.Style.FILL);
            }
        };
    }

    /** A game's card in the look chosen: as on the phone, dark with colour strips, or in the teams' colours. */
    static View sport(Context c) {
        final String cards = Prefs.of(c).getString(SportsBoard.CARDS, "phone");
        final boolean board = SportsBoard.on(c);
        return new View(c) {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override
            protected void onDraw(Canvas cv) {
                int w = getWidth(), h = getHeight();
                cv.drawColor(0xFF000000);
                float pad = w * 0.06f, cw = board ? w * 0.56f : w - pad * 2, ch = h * 0.34f;
                String[][] games = {{"Arsenal", "3", "Chelsea", "1"}, {"Real Madrid", "2", "Barcelona", "2"}};
                int[][] colours = {{0xFFE0262B, 0xFF1C4AA8}, {0xFFE6E6E6, 0xFFA2214B}};
                for (int i = 0; i < 2; i++) {
                    float x = pad, y = pad + i * (ch + h * 0.06f);
                    RectF card = new RectF(x, y, x + cw, y + ch);
                    float r = ch * 0.16f;
                    android.graphics.Path clip = new android.graphics.Path();
                    clip.addRoundRect(card, r, r, android.graphics.Path.Direction.CW);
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
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(Ui.dpf(1));
                    p.setColor(0x40FFFFFF);
                    cv.drawRoundRect(card, r, r, p);
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(0xFFFFFFFF);
                    p.setTextSize(ch * 0.2f);
                    p.setTypeface(Ui.bold);
                    for (int k = 0; k < 2; k++) {
                        float ty = y + ch * (k == 0 ? 0.38f : 0.78f);
                        p.setTextAlign(Paint.Align.LEFT);
                        cv.drawText(games[i][k * 2], x + ch * 0.3f, ty, p);
                        p.setTextAlign(Paint.Align.RIGHT);
                        cv.drawText(games[i][k * 2 + 1], x + cw - ch * 0.25f, ty, p);
                    }
                }
                if (board) {
                    // the board: the game in focus large at the right
                    float x = pad + cw + w * 0.04f, bw = w - x - pad;
                    p.setColor(0xFF1B2150);
                    RectF big = new RectF(x, pad, x + bw, pad + ch * 1.3f);
                    cv.drawRoundRect(big, ch * 0.16f, ch * 0.16f, p);
                    p.setColor(0x33FFFFFF);
                    for (int k = 0; k < 4; k++) cv.drawRoundRect(new RectF(x, pad + ch * 1.45f + k * ch * 0.22f, x + bw, pad + ch * 1.6f + k * ch * 0.22f), 6, 6, p);
                }
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Ui.dpf(1));
                p.setColor(0x40FFFFFF);
                float r = Ui.dpf(14);
                cv.drawRoundRect(new RectF(0, 0, w, h), r, r, p);
                p.setStyle(Paint.Style.FILL);
            }
        };
    }
}
