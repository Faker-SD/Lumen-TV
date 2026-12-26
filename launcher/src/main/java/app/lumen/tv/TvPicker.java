package app.lumen.tv;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * A choice in Lumen's own look, dark with the one in focus orange, in place of Android's grey dialog (the owner,
 * 2026-12-07: "no me gusta ese menú"). The one chosen now has a ✓; OK picks, Back closes.
 */
final class TvPicker {
    /** A game's minute, as on its page. */
    private static final int LIVE = 0xFFFF5A6E;

    private TvPicker() {
    }

    interface Pick {
        void picked(int which);
    }

    static Dialog show(Activity a, String title, String[] items, int checked, Pick pick) {
        return show(a, title, items, checked, checked, pick);
    }

    /** The same, with the item {@code focusAt} in focus as it opens (a list opened again where it was). */
    static Dialog show(Activity a, String title, String[] items, int checked, int focusAt, Pick pick) {
        return show(a, title, items, null, null, checked, focusAt, pick);
    }

    /** The same, each row with its pictures before it (both crests of a game: the owner, 2026-12-08). */
    static Dialog show(Activity a, String title, String[] items, String[][] pics, Posters art, int checked, int focusAt, Pick pick) {
        return show(a, title, items, null, pics, art, checked, focusAt, pick);
    }

    /** The same, each row with its game's minute first, in red (to choose by it: the owner, 2026-12-26). */
    static Dialog show(Activity a, String title, String[] items, String[] clocks, String[][] pics, Posters art, int checked, int focusAt, Pick pick) {
        final Dialog d = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar);
        FrameLayout dim = new FrameLayout(a);
        dim.setBackgroundColor(0x99000000);
        dim.setOnClickListener(v -> d.dismiss());
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(18), Ui.dp(16), Ui.dp(18), Ui.dp(14));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF5161922);
        bg.setCornerRadius(Ui.dpf(22));
        bg.setStroke(Ui.dp(1), 0x33FFFFFF);
        box.setBackground(bg);
        box.setClickable(true);
        if (title != null && !title.isEmpty()) {
            TextView t = Ui.text(a, 15, Ui.bold, 0xFFFFFFFF);
            t.setText(title);
            t.setPadding(Ui.dp(8), 0, Ui.dp(8), Ui.dp(10));
            box.addView(t);
        }
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        View first = null;
        for (int i = 0; i < items.length; i++) {
            final int w = i;
            final LinearLayout row = new LinearLayout(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(14), Ui.dp(9), Ui.dp(14), Ui.dp(9));
            row.setFocusable(true);
            row.setClickable(true);
            final TextView clock = clocks == null ? null : Ui.text(a, 13.5f, Ui.bold, LIVE);
            if (clock != null) {
                clock.setText(clocks[i]);
                clock.setMaxLines(2);
                clock.setGravity(Gravity.CENTER);
                row.addView(clock, PlayHub.lp(Ui.dp(72), -2, 0, 0, Ui.dp(12), 0));
            }
            if (pics != null && art != null && i < pics.length && pics[i] != null) {
                for (String u : pics[i]) {
                    ImageView img = new ImageView(a);
                    img.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    row.addView(img, PlayHub.lp(Ui.dp(26), Ui.dp(26), 0, 0, Ui.dp(6), 0));
                    if (u != null && !u.isEmpty()) art.into(img, u, Ui.dp(52));
                }
                row.addView(new View(a), new LinearLayout.LayoutParams(Ui.dp(6), 1));
            }
            final TextView name = Ui.text(a, 13.5f, Ui.semibold, 0xFFE8EAF0);
            name.setText(items[i]);
            row.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
            final TextView tick = Ui.text(a, 14, Ui.bold, Tint.main);
            tick.setText(i == checked ? "✓" : "");
            row.addView(tick);
            final Runnable paint = () -> {
                boolean has = row.hasFocus();
                GradientDrawable p = new GradientDrawable();
                p.setCornerRadius(Ui.dpf(14));
                p.setColor(has ? Tint.fill() : w == checked ? Tint.a(0x24) : 0x00000000);
                row.setBackground(p);
                name.setTextColor(has ? 0xFFFFFFFF : w == checked ? 0xFFFF8A63 : 0xFFE8EAF0);
                if (clock != null) clock.setTextColor(has ? 0xFFFFFFFF : LIVE);
                tick.setTextColor(has ? 0xFFFFFFFF : Tint.main);
            };
            paint.run();
            row.setOnFocusChangeListener((v, has) -> paint.run());
            row.setOnClickListener(v -> {
                d.dismiss();
                pick.picked(w);
            });
            list.addView(row, PlayHub.lp(-1, -2, 0, 0, 0, 3));
            if (first == null || i == focusAt) first = row;
        }
        ScrollView sv = new ScrollView(a);
        sv.addView(list);
        box.addView(sv, new LinearLayout.LayoutParams(-1, -2));
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(Ui.dp(clocks != null ? 540 : pics != null ? 460 : 380), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        dim.addView(box, bl);
        d.setContentView(dim);
        if (d.getWindow() != null) d.getWindow().setBackgroundDrawable(new ColorDrawable(0));
        final View focus = first;
        d.setOnShowListener(x -> {
            if (focus != null) focus.requestFocus();
        });
        d.show();
        return d;
    }
}
