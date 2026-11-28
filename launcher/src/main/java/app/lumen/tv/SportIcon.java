package app.lumen.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/**
 * Sports' own small line drawings (a ball, a stick, a flag), one stroke weight, no colour but the
 * one given: Sports' left column, minimal in place of the coloured emoji.
 */
final class SportIcon extends View {
    private final String sport;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF r = new RectF();

    SportIcon(Context c, String sport, int color) {
        super(c);
        this.sport = sport;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(Ui.dpf(1.7f));
        p.setColor(color);
    }

    void color(int c) {
        p.setColor(c);
        invalidate();
    }

    /** Vesper's sport icons (Material Icons, rounded), the same sport to the same picture. */
    static int material(String sport) {
        switch (sport) {
            case "live": return R.drawable.mi_live_tv;
            case "find": return R.drawable.mi_search;
            case "settings": return R.drawable.mi_settings;
            case "Football": return R.drawable.mi_sports_football;
            case "Basketball": return R.drawable.mi_sports_basketball;
            case "Baseball": return R.drawable.mi_sports_baseball;
            case "Hockey":
            case "Field hockey": return R.drawable.mi_sports_hockey;
            case "Soccer": return R.drawable.mi_sports_soccer;
            case "Tennis": return R.drawable.mi_sports_tennis;
            case "Golf": return R.drawable.mi_sports_golf;
            case "Racing": return R.drawable.mi_sports_motorsports;
            case "Motorcycling": return R.drawable.mi_two_wheeler;
            case "Fighting":
            case "Boxing":
            case "MMA": return R.drawable.mi_sports_mma;
            case "Rugby":
            case "Aussie rules": return R.drawable.mi_sports_rugby;
            case "Cricket": return R.drawable.mi_sports_cricket;
            case "Volleyball": return R.drawable.mi_sports_volleyball;
            case "Cycling": return R.drawable.mi_directions_bike;
            case "Swimming": return R.drawable.mi_pool;
            case "Skiing": return R.drawable.mi_downhill_skiing;
            case "Athletics": return R.drawable.mi_directions_run;
            case "Darts": return R.drawable.mi_track_changes;
            case "Wrestling": return R.drawable.mi_sports_kabaddi;
            default: return R.drawable.mi_emoji_events;
        }
    }

    private android.graphics.drawable.Drawable icon;

    @Override
    protected void onDraw(Canvas c) {
        if (icon == null) icon = getContext().getDrawable(material(sport)).mutate();
        if (icon != null) {
            int w = getWidth(), h = getHeight(), s = Math.min(w, h);
            icon.setBounds((w - s) / 2, (h - s) / 2, (w + s) / 2, (h + s) / 2);
            icon.setColorFilter(p.getColor(), android.graphics.PorterDuff.Mode.SRC_IN);
            icon.draw(c);
            return;
        }
        drawLines(c);
    }

    private void drawLines(Canvas c) {
        float w = getWidth(), h = getHeight(), s = Math.min(w, h), cx = w / 2f, cy = h / 2f, rad = s * 0.38f;
        path.reset();
        p.setStyle(Paint.Style.STROKE);
        switch (sport) {
            case "live":
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(cx, cy, s * 0.16f, p);
                p.setStyle(Paint.Style.STROKE);
                c.drawCircle(cx, cy, s * 0.32f, p);
                break;
            case "find":
                c.drawCircle(cx - s * 0.06f, cy - s * 0.06f, s * 0.24f, p);
                c.drawLine(cx + s * 0.11f, cy + s * 0.11f, cx + s * 0.3f, cy + s * 0.3f, p);
                break;
            case "Soccer": {
                c.drawCircle(cx, cy, rad, p);
                // the middle patch and its seams
                float k = rad * 0.38f;
                for (int i = 0; i < 5; i++) {
                    double a = Math.toRadians(-90 + i * 72);
                    float x = cx + (float) Math.cos(a) * k, y = cy + (float) Math.sin(a) * k;
                    if (i == 0) path.moveTo(x, y);
                    else path.lineTo(x, y);
                    c.drawLine(x, y, cx + (float) Math.cos(a) * rad * 0.78f, cy + (float) Math.sin(a) * rad * 0.78f, p);
                }
                path.close();
                p.setStyle(Paint.Style.FILL);
                c.drawPath(path, p);
                break;
            }
            case "Basketball":
                c.drawCircle(cx, cy, rad, p);
                c.drawLine(cx - rad, cy, cx + rad, cy, p);
                c.drawLine(cx, cy - rad, cx, cy + rad, p);
                r.set(cx - rad * 1.6f, cy - rad, cx - rad * 0.4f, cy + rad);
                c.drawArc(r, -60, 120, false, p);
                r.set(cx + rad * 0.4f, cy - rad, cx + rad * 1.6f, cy + rad);
                c.drawArc(r, 120, 120, false, p);
                break;
            case "Baseball":
            case "Cricket":
                c.drawCircle(cx, cy, rad, p);
                r.set(cx - rad * 1.7f, cy - rad, cx - rad * 0.35f, cy + rad);
                c.drawArc(r, -50, 100, false, p);
                r.set(cx + rad * 0.35f, cy - rad, cx + rad * 1.7f, cy + rad);
                c.drawArc(r, 130, 100, false, p);
                break;
            case "Tennis":
                c.drawCircle(cx, cy, rad, p);
                r.set(cx - rad * 2f, cy - rad * 1.1f, cx - rad * 0.15f, cy + rad * 1.1f);
                c.drawArc(r, -40, 80, false, p);
                r.set(cx + rad * 0.15f, cy - rad * 1.1f, cx + rad * 2f, cy + rad * 1.1f);
                c.drawArc(r, 140, 80, false, p);
                break;
            case "Volleyball":
                c.drawCircle(cx, cy, rad, p);
                for (int i = 0; i < 3; i++) {
                    c.save();
                    c.rotate(i * 120, cx, cy);
                    r.set(cx - rad * 0.2f, cy - rad * 1.6f, cx + rad * 1.8f, cy + rad * 0.2f);
                    c.drawArc(r, 120, 75, false, p);
                    c.restore();
                }
                break;
            case "Football":
            case "Rugby":
            case "Aussie rules":
                c.save();
                c.rotate(-35, cx, cy);
                r.set(cx - rad * 1.1f, cy - rad * 0.62f, cx + rad * 1.1f, cy + rad * 0.62f);
                c.drawOval(r, p);
                c.drawLine(cx - rad * 0.4f, cy, cx + rad * 0.4f, cy, p);
                for (int i = -1; i <= 1; i++) c.drawLine(cx + i * rad * 0.2f, cy - rad * 0.14f, cx + i * rad * 0.2f, cy + rad * 0.14f, p);
                c.restore();
                break;
            case "Hockey":
            case "Field hockey":
                path.moveTo(cx - rad * 0.2f, cy - rad);
                path.lineTo(cx + rad * 0.15f, cy + rad * 0.55f);
                path.quadTo(cx + rad * 0.25f, cy + rad * 0.85f, cx + rad * 0.75f, cy + rad * 0.75f);
                c.drawPath(path, p);
                if (sport.equals("Hockey")) {
                    r.set(cx - rad * 0.95f, cy + rad * 0.55f, cx - rad * 0.2f, cy + rad * 0.9f);
                    p.setStyle(Paint.Style.FILL);
                    c.drawRoundRect(r, rad * 0.15f, rad * 0.15f, p);
                } else {
                    c.drawCircle(cx - rad * 0.55f, cy + rad * 0.7f, rad * 0.16f, p);
                }
                break;
            case "Lacrosse":
                c.drawLine(cx - rad * 0.8f, cy + rad, cx + rad * 0.15f, cy - rad * 0.1f, p);
                r.set(cx, cy - rad, cx + rad * 0.9f, cy + rad * 0.1f);
                c.drawOval(r, p);
                break;
            case "Golf":
                c.drawLine(cx - rad * 0.3f, cy + rad, cx - rad * 0.3f, cy - rad, p);
                path.moveTo(cx - rad * 0.3f, cy - rad);
                path.lineTo(cx + rad * 0.7f, cy - rad * 0.65f);
                path.lineTo(cx - rad * 0.3f, cy - rad * 0.3f);
                p.setStyle(Paint.Style.FILL);
                c.drawPath(path, p);
                p.setStyle(Paint.Style.STROKE);
                c.drawLine(cx - rad * 0.8f, cy + rad, cx + rad * 0.4f, cy + rad, p);
                break;
            case "Racing": {
                c.drawLine(cx - rad * 0.8f, cy + rad, cx - rad * 0.8f, cy - rad, p);
                float x0 = cx - rad * 0.8f, y0 = cy - rad, q = rad * 0.4f;
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 4; i++) for (int j = 0; j < 3; j++) if ((i + j) % 2 == 0) c.drawRect(x0 + i * q, y0 + j * q, x0 + (i + 1) * q, y0 + (j + 1) * q, p);
                p.setStyle(Paint.Style.STROKE);
                c.drawRect(x0, y0, x0 + 4 * q, y0 + 3 * q, p);
                break;
            }
            case "Fighting":
                r.set(cx - rad * 0.75f, cy - rad * 0.9f, cx + rad * 0.65f, cy + rad * 0.45f);
                c.drawRoundRect(r, rad * 0.5f, rad * 0.5f, p);
                r.set(cx - rad * 0.55f, cy + rad * 0.45f, cx + rad * 0.45f, cy + rad);
                c.drawRoundRect(r, rad * 0.15f, rad * 0.15f, p);
                c.drawLine(cx + rad * 0.65f, cy - rad * 0.1f, cx + rad * 0.95f, cy - rad * 0.35f, p);
                break;
            default:
                // a medal: any other sport
                c.drawCircle(cx, cy + rad * 0.3f, rad * 0.55f, p);
                c.drawLine(cx - rad * 0.5f, cy - rad, cx, cy - rad * 0.25f, p);
                c.drawLine(cx + rad * 0.5f, cy - rad, cx, cy - rad * 0.25f, p);
        }
    }
}
