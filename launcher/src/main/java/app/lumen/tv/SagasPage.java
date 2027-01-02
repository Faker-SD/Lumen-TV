package app.lumen.tv;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Every saga (the owner, 2027-01-01: "agrega todas las que puedas"), by kind, those begun first. One kind at a time: a
 * TV's memory doesn't hold two hundred pictures.
 */
final class SagasPage {
    private static final String ON = "on";
    private static final String[] KINDS = {ON, "Superheroes", "Anime", "Action", "Sci-fi and fantasy", "Horror", "Family", "Comedy and romance", "Series"};
    private static final int[] NAMES = {R.string.saga_on, R.string.saga_heroes, R.string.saga_anime, R.string.saga_action, R.string.saga_scifi, R.string.saga_horror, R.string.saga_family, R.string.saga_comedy, R.string.saga_series};
    private static final int ACROSS = 4, GAP = 12;

    private final PlayHub hub;
    private final Context app;
    private final FrameLayout page;
    private final LinearLayout kinds, rows;
    private final ScrollView scroll;
    private final Map<String, View> cards = new HashMap<>();
    private List<SagaRules.Count> all = new ArrayList<>();
    private String kind = "";
    private String drawn = "";

    SagasPage(PlayHub hub) {
        this.hub = hub;
        app = hub.getApplicationContext();
        page = new FrameLayout(hub) {
            @Override
            protected void onVisibilityChanged(View v, int visibility) {
                super.onVisibilityChanged(v, visibility);
                // back from a saga: how far along may have changed
                if (v == this && visibility == VISIBLE && !drawn.isEmpty()) count();
            }
        };
        page.setBackgroundColor(0xFF07080C);
        scroll = hub.scroller();
        page.addView(scroll, PlayHub.match());
        LinearLayout col = new LinearLayout(hub);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(48), Ui.dp(32), Ui.dp(48), Ui.dp(60));
        col.setClipChildren(false);
        col.setClipToPadding(false);
        scroll.addView(col, new FrameLayout.LayoutParams(-1, -2));
        TextView t = Ui.text(hub, 26, Ui.heavy, PlayHub.INK);
        t.setText(R.string.sagas);
        col.addView(t, PlayHub.lp(-2, -2, 0, 0, 0, 14));
        kinds = new LinearLayout(hub);
        kinds.setClipChildren(false);
        for (int i = 0; i < KINDS.length; i++) kinds.addView(key(i));
        // nine kinds and longer words in some languages: the line slides
        Smooth.Horizontal line = new Smooth.Horizontal(hub);
        line.setHorizontalScrollBarEnabled(false);
        line.setClipToPadding(false);
        line.setClipChildren(false);
        line.addView(kinds);
        col.addView(line, PlayHub.lp(-1, -2, 0, 0, 0, 18));
        rows = new LinearLayout(hub);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setClipChildren(false);
        col.addView(rows, new LinearLayout.LayoutParams(-1, -2));
        paint();
        count();
        // what was begun on another device
        hub.net.execute(() -> {
            if (SagaRules.askBegun(app, CalendarData.key(java.util.Calendar.getInstance()))) hub.main.post(() -> {
                if (!hub.isDestroyed()) count();
            });
        });
    }

    View view() {
        return page;
    }

    private void count() {
        hub.net.execute(() -> {
            final List<SagaRules.Count> l = SagaRules.counted(app);
            hub.main.post(() -> {
                all = l;
                // opens on those begun, or the first kind when none is
                if (kind.isEmpty() || kind.equals(ON) && !begun()) kind = begun() ? ON : KINDS[1];
                paint();
                draw();
            });
        });
    }

    private boolean begun() {
        return !all.isEmpty() && all.get(0).begun();
    }

    private TextView key(final int i) {
        final TextView t = Ui.text(hub, 12, Ui.bold, PlayHub.INK);
        t.setText(NAMES[i]);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(13), 0, Ui.dp(13), 0);
        t.setFocusable(true);
        t.setClickable(true);
        t.setOnClickListener(v -> {
            kind = KINDS[i];
            paint();
            draw();
        });
        t.setOnFocusChangeListener((v, has) -> paint());
        t.setLayoutParams(PlayHub.lp(-2, Ui.dp(30), 0, 0, 7, 0));
        return t;
    }

    private void paint() {
        for (int i = 0; i < kinds.getChildCount(); i++) {
            TextView t = (TextView) kinds.getChildAt(i);
            boolean on = KINDS[i].equals(kind);
            t.setBackground(PlayHub.pill(t.isFocused() ? 0xFFFFFFFF : on ? Tint.fill() : 0x24FFFFFF, 15));
            t.setTextColor(t.isFocused() ? 0xFF111111 : PlayHub.INK);
            if (KINDS[i].equals(ON)) t.setVisibility(begun() || t.isFocused() ? View.VISIBLE : View.GONE);
        }
    }

    private void draw() {
        List<SagaRules.Count> l = new ArrayList<>();
        StringBuilder b = new StringBuilder(kind).append(':');
        for (SagaRules.Count n : all) {
            if (kind.equals(ON) ? !n.begun() : !n.saga.group.equals(kind)) continue;
            l.add(n);
            b.append(n.saga.id).append(' ');
        }
        if (!b.toString().equals(drawn)) {
            String on = null;
            for (Map.Entry<String, View> e : cards.entrySet()) if (e.getValue().hasFocus()) on = e.getKey();
            drawn = b.toString();
            if (on != null) {
                for (int i = 0; i < KINDS.length; i++) if (KINDS[i].equals(kind)) kinds.getChildAt(i).requestFocus();
            }
            rows.removeAllViews();
            cards.clear();
            int w = (hub.getResources().getDisplayMetrics().widthPixels - Ui.dp(96) - Ui.dp(GAP) * (ACROSS - 1)) / ACROSS;
            // a screen and a half now, the rest a few rows at a time: a kind can have a hundred (2027-01-01)
            fill(l, 0, on != null ? l.size() : ACROSS * 5, w, drawn);
            if (on != null && cards.containsKey(on)) cards.get(on).requestFocus();
        }
        for (SagaRules.Count n : l) if (cards.containsKey(n.saga.id)) SagaPage.told(hub, cards.get(n.saga.id), n);
    }

    private void fill(final List<SagaRules.Count> l, final int from, final int to, final int w, final String what) {
        if (!what.equals(drawn) || hub.isDestroyed()) return;
        LinearLayout line = null;
        final int end = Math.min(to, l.size());
        for (int i = from; i < end; i++) {
            if (i % ACROSS == 0) {
                line = new LinearLayout(hub);
                line.setClipChildren(false);
                rows.addView(line, PlayHub.lp(-1, -2, 0, 0, 0, GAP));
            }
            View c = SagaPage.tile(hub, l.get(i).saga, Math.round(w / Ui.density));
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(w, w * 9 / 16);
            cl.rightMargin = i % ACROSS == ACROSS - 1 ? 0 : Ui.dp(GAP);
            line.addView(c, cl);
            cards.put(l.get(i).saga.id, c);
            if (from > 0) SagaPage.told(hub, c, l.get(i));
        }
        if (end < l.size()) hub.main.postDelayed(() -> fill(l, end, end + ACROSS * 2, w, what), 60);
    }
}
