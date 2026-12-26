package app.lumen.tv;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.List;

/**
 * A short list that opens under a button and closes on the choice made (the owner, 2026-12-26, Search's menus). Its
 * own small window: Up and Down stay in it, Back closes it, and focus is on the button again after.
 */
final class DropList {
    interface Pick {
        void at(int i);
    }

    private static WeakReference<PopupWindow> open = new WeakReference<>(null);

    private DropList() { }

    /** Home pressed, or the page gone: none stays over the next one. */
    static void close() {
        PopupWindow w = open.get();
        open = new WeakReference<>(null);
        try {
            if (w != null && w.isShowing()) w.dismiss();
        } catch (RuntimeException ignored) {
        }
    }

    static void show(final View under, List<String> names, final int now, final Pick pick) {
        close();
        if (!under.isAttachedToWindow()) return;
        Context c = under.getContext();
        final LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(6), Ui.dp(6), Ui.dp(6), Ui.dp(6));
        final ScrollView sv = new ScrollView(c);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(col);
        GradientDrawable back = new GradientDrawable();
        back.setColor(0xFA15161B);
        back.setCornerRadius(Ui.dpf(16));
        back.setStroke(Ui.dp(1), 0x26FFFFFF);
        int row = Ui.dp(32), tall = Math.min(names.size() * row + Ui.dp(12), Ui.dp(330));
        final PopupWindow w = new PopupWindow(sv, Ui.dp(190), tall, true);
        w.setBackgroundDrawable(back);
        w.setOutsideTouchable(true);
        w.setElevation(Ui.dpf(12));
        for (int k = 0; k < names.size(); k++) {
            final int i = k;
            final TextView t = Ui.text(c, 12.5f, k == now ? Ui.bold : Ui.regular, 0xFFFFFFFF);
            t.setText(k == now ? names.get(k) + "  ✓" : names.get(k));
            t.setSingleLine(true);
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setPadding(Ui.dp(12), 0, Ui.dp(12), 0);
            t.setFocusable(true);
            t.setClickable(true);
            t.setOnFocusChangeListener((v, has) -> {
                t.setBackground(has ? PlayHub.pill(Ui.RING_TOP, 11) : null);
                t.setTextColor(has ? 0xFF111111 : 0xFFFFFFFF);
            });
            t.setOnClickListener(v -> {
                close();
                pick.at(i);
            });
            col.addView(t, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, row));
        }
        open = new WeakReference<>(w);
        w.showAsDropDown(under, 0, Ui.dp(6));
        under.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                v.removeOnAttachStateChangeListener(this);
                close();
            }
        });
        // on the one chosen now, seen in the middle of a long list
        sv.post(() -> {
            View t = col.getChildAt(Math.max(0, Math.min(now, col.getChildCount() - 1)));
            if (t == null) return;
            sv.scrollTo(0, Math.max(0, t.getTop() - sv.getHeight() / 2));
            t.requestFocus();
        });
    }
}
