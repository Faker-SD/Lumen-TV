package app.lumen.tv;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;
import java.util.Set;

/**
 * Settings → Movies → Movies rows (the owner, 2026-12-07): each row with its switch at the right, and ▲ ▼ to move
 * it; the list stays open and in place as it changes (a picker closed and opened again at the top).
 */
final class RowsChooser {
    interface Changed {
        void changed(List<String> order, Set<String> hidden);
    }

    private final Activity a;
    private final List<String> order;
    private final java.util.Map<String, String> names;
    private final Set<String> hidden;
    private final Changed changed;
    private LinearLayout list;

    private RowsChooser(Activity a, List<String> order, java.util.Map<String, String> names, Set<String> hidden, Changed changed) {
        this.a = a;
        this.order = order;
        this.names = names;
        this.hidden = hidden;
        this.changed = changed;
    }

    static void show(Activity a, String title, List<String> order, java.util.Map<String, String> names, Set<String> hidden, Changed changed) {
        new RowsChooser(a, order, names, hidden, changed).open(title);
    }

    private void open(String title) {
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
        TextView t = Ui.text(a, 15, Ui.bold, 0xFFFFFFFF);
        t.setText(title);
        t.setPadding(Ui.dp(8), 0, Ui.dp(8), Ui.dp(4));
        box.addView(t);
        TextView how = Ui.text(a, 10.5f, Ui.regular, 0x99FFFFFF);
        how.setText(R.string.rows_how);
        how.setPadding(Ui.dp(8), 0, Ui.dp(8), Ui.dp(10));
        box.addView(how);
        list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(a);
        sv.addView(list);
        box.addView(sv, new LinearLayout.LayoutParams(-1, -2));
        dim.addView(box, new FrameLayout.LayoutParams(Ui.dp(560), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        d.setContentView(dim);
        if (d.getWindow() != null) d.getWindow().setBackgroundDrawable(new ColorDrawable(0));
        build(0, 2);
        d.show();
    }

    /** The lines as the order is now, the key {@code part} (0 ▲, 1 ▼, 2 the switch) of line {@code at} in focus. */
    private void build(int at, int part) {
        list.removeAllViews();
        View focus = null;
        for (int i = 0; i < order.size(); i++) {
            final int k = i;
            final String key = order.get(i);
            LinearLayout line = new LinearLayout(a);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setPadding(Ui.dp(10), Ui.dp(4), Ui.dp(6), Ui.dp(4));
            TextView n = Ui.text(a, 13, Ui.semibold, hidden.contains(key) ? 0x88E8EAF0 : 0xFFE8EAF0);
            String nm = names.get(key);
            n.setText(nm == null || nm.trim().isEmpty() ? a.getString(R.string.rows_no_name) : nm);
            n.setSingleLine(true);
            n.setEllipsize(android.text.TextUtils.TruncateAt.END);
            line.addView(n, new LinearLayout.LayoutParams(0, -2, 1f));
            View up = key("▲", () -> move(k, -1, 0));
            View down = key("▼", () -> move(k, 1, 1));
            final TextView sw = key(hidden.contains(key) ? a.getString(R.string.off) : a.getString(R.string.on), null);
            paintSwitch(sw, !hidden.contains(key), false);
            sw.setOnClickListener(v -> {
                if (!hidden.remove(key)) hidden.add(key);
                boolean on = !hidden.contains(key);
                sw.setText(on ? a.getString(R.string.on) : a.getString(R.string.off));
                paintSwitch(sw, on, sw.hasFocus());
                n.setTextColor(on ? 0xFFE8EAF0 : 0x88E8EAF0);
                changed.changed(order, hidden);
            });
            sw.setOnFocusChangeListener((v, has) -> paintSwitch(sw, !hidden.contains(key), has));
            // its name, changed with the remote's keyboard (the owner, 2026-12-14)
            View pen = key("✎", () -> rename(k, key));
            line.addView(pen, PlayHub.lp(-2, -2, 6, 0, 0, 0));
            line.addView(up, PlayHub.lp(-2, -2, 6, 0, 0, 0));
            line.addView(down, PlayHub.lp(-2, -2, 6, 0, 0, 0));
            line.addView(sw, PlayHub.lp(Ui.dp(64), -2, 10, 0, 0, 0));
            list.addView(line, PlayHub.lp(-1, -2, 0, 0, 0, 2));
            if (i == at) focus = part == 0 ? up : part == 1 ? down : sw;
        }
        final View f = focus;
        if (f != null) list.post(f::requestFocus);
    }

    private void rename(int at, String key) {
        final android.widget.EditText in = new android.widget.EditText(a);
        in.setSingleLine(true);
        String own = Shelves.name(a, key);
        in.setText(own != null ? own : names.get(key) == null ? "" : names.get(key).split("  ·  ")[0]);
        in.setSelection(in.getText().length());
        new android.app.AlertDialog.Builder(a, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(R.string.rows_rename).setView(in)
                .setPositiveButton(R.string.set_save, (d, x) -> {
                    String v = in.getText().toString().trim();
                    Shelves.rename(a, key, v);
                    if (!v.isEmpty()) names.put(key, v);
                    changed.changed(order, hidden);
                    build(at, 2);
                })
                .setNeutralButton(R.string.rows_rename_reset, (d, x) -> {
                    Shelves.rename(a, key, "");
                    changed.changed(order, hidden);
                    build(at, 2);
                })
                .setNegativeButton(R.string.play_cancel, null).show();
    }

    private void move(int k, int by, int part) {
        int j = k + by;
        if (j < 0 || j >= order.size()) return;
        String key = order.remove(k);
        order.add(j, key);
        changed.changed(order, hidden);
        build(j, part);
    }

    private TextView key(String text, Runnable run) {
        final TextView b = Ui.text(a, 12, Ui.bold, 0xFFFFFFFF);
        b.setText(text);
        b.setGravity(Gravity.CENTER);
        b.setPadding(Ui.dp(10), Ui.dp(6), Ui.dp(10), Ui.dp(6));
        b.setFocusable(true);
        b.setClickable(true);
        final Runnable paint = () -> {
            GradientDrawable p = new GradientDrawable();
            p.setCornerRadius(Ui.dpf(14));
            p.setColor(b.hasFocus() ? Tint.fill() : 0x1AFFFFFF);
            b.setBackground(p);
        };
        paint.run();
        b.setOnFocusChangeListener((v, has) -> paint.run());
        if (run != null) b.setOnClickListener(v -> run.run());
        return b;
    }

    private static void paintSwitch(TextView sw, boolean on, boolean focus) {
        GradientDrawable p = new GradientDrawable();
        p.setCornerRadius(Ui.dpf(14));
        p.setColor(on ? 0xFF22C55E : 0x33FFFFFF);
        if (focus) p.setStroke(Ui.dp(3), Tint.main);
        sw.setBackground(p);
    }
}
