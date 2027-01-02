package app.lumen.tv;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A saga (the owner, 2027-01-01): its titles along one line, chapter by chapter, in the order they came out or the
 * story's own, and the next one to see. Lumen's own look.
 */
final class SagaPage {
    private static final int SIDE = 48, POSTER = 104, GAP = 14, CARD = 0xFF1B1C21, OFF = 0x40FFFFFF;

    private final PlayHub hub;
    private final Context app;
    private final SagaRules.Saga s;
    private final FrameLayout page;
    private final ScrollView scroll;
    private final LinearLayout marks, routes, rows;
    private final TextView go, count;
    private final int ink;
    private final Map<String, View> cards = new HashMap<>();
    private int route;
    private Map<String, Float> done = new LinkedHashMap<>();
    private SagaRules.Title next;
    private ExecutorService pool;
    private boolean first = true;

    SagaPage(PlayHub hub, SagaRules.Saga s) {
        this.hub = hub;
        this.s = s;
        app = hub.getApplicationContext();
        ink = inkOn(s.color);
        page = new FrameLayout(hub) {
            @Override
            protected void onVisibilityChanged(View v, int visibility) {
                super.onVisibilityChanged(v, visibility);
                // back from a title's page: it may have been watched there
                if (v == this && visibility == VISIBLE && !done.isEmpty()) post(SagaPage.this::count);
            }
        };
        page.setBackgroundColor(0xFF07080C);
        ImageView back = new ImageView(hub);
        back.setScaleType(ImageView.ScaleType.CENTER_CROP);
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(Ui.dp(640), Ui.dp(360), Gravity.TOP | Gravity.END);
        page.addView(back, bl);
        // the largest there is, of the saga's other titles too (the owner, 2027-01-02: an old show's was very small)
        final String wider = WidePick.ofSaga(hub, s);
        hub.art.into(back, Posters.bestFor(wider.isEmpty() ? s.wide() : wider, Ui.dp(640)), Ui.dp(640));
        WidePick.ask(hub.getApplicationContext(), s, url -> {
            if (!hub.isDestroyed()) hub.art.into(back, Posters.bestFor(url, Ui.dp(640)), Ui.dp(640), true);
        });
        View side = new View(hub);
        side.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xFF07080C, 0xB007080C, 0x2007080C}));
        page.addView(side, new FrameLayout.LayoutParams(Ui.dp(640), Ui.dp(360), Gravity.TOP | Gravity.END));
        View under = new View(hub);
        under.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x0007080C, 0x6007080C, 0xFF07080C}));
        page.addView(under, new FrameLayout.LayoutParams(Ui.dp(640), Ui.dp(361), Gravity.TOP | Gravity.END));

        scroll = hub.scroller();
        page.addView(scroll, PlayHub.match());
        // its picture goes up with the page
        scroll.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            back.setTranslationY(-y);
            side.setTranslationY(-y);
            under.setTranslationY(-y);
        });
        LinearLayout col = new LinearLayout(hub);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, Ui.dp(54), 0, Ui.dp(60));
        col.setClipChildren(false);
        col.setClipToPadding(false);
        scroll.addView(col, new FrameLayout.LayoutParams(-1, -2));
        TextView name = Ui.text(hub, 38, Ui.heavy, PlayHub.INK);
        name.setText(s.name);
        name.setSingleLine(false);
        name.setMaxLines(2);
        name.setShadowLayer(Ui.dpf(8), 0, 0, 0xCC000000);
        col.addView(name, PlayHub.lp(Ui.dp(560), -2, SIDE, 0, 0, 14));
        go = Ui.text(hub, 14, Ui.bold, ink);
        go.setGravity(Gravity.CENTER);
        go.setEllipsize(TextUtils.TruncateAt.END);
        go.setMaxWidth(Ui.dp(460));
        go.setPadding(Ui.dp(20), 0, Ui.dp(22), 0);
        go.setFocusable(true);
        go.setClickable(true);
        go.setOnClickListener(v -> {
            if (next != null) open(next);
        });
        go.setOnFocusChangeListener((v, has) -> paintGo());
        col.addView(go, PlayHub.lp(-2, Ui.dp(38), SIDE, 0, 0, 16));
        marks = new LinearLayout(hub);
        col.addView(marks, PlayHub.lp(Ui.dp(470), Ui.dp(5), SIDE, 0, 0, 7));
        LinearLayout said = new LinearLayout(hub);
        count = Ui.text(hub, 12, Ui.bold, PlayHub.SOFT);
        said.addView(count);
        TextView hint = Ui.text(hub, 12, Ui.regular, PlayHub.FAINT);
        hint.setText(R.string.saga_hint);
        said.addView(hint, PlayHub.lp(-2, -2, 16, 0, 0, 0));
        col.addView(said, PlayHub.lp(-2, -2, SIDE, 0, 0, 0));
        routes = new LinearLayout(hub);
        routes.setClipChildren(false);
        if (s.routes.size() > 1) {
            for (int i = 0; i < s.routes.size(); i++) routes.addView(way(i));
            col.addView(routes, PlayHub.lp(-2, -2, SIDE, 18, 0, 0));
        }
        rows = new LinearLayout(hub);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setClipChildren(false);
        col.addView(rows, new LinearLayout.LayoutParams(-1, -2));

        page.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                if (pool != null) pool.shutdownNow();
                pool = null;
                // the row says how far along you are now (and the page of them all, when it's back)
                if (hub.sagaRow != null) hub.sagaRow.run();
            }
        });
        paintGo();
        count();
        load();
    }

    View view() {
        return page;
    }

    static int inkOn(int c) {
        double l = 0.2126 * (c >> 16 & 255) + 0.7152 * (c >> 8 & 255) + 0.0722 * (c & 255);
        return l > 150 ? 0xFF111111 : 0xFFFFFFFF;
    }

    // ---- What's seen ---------------------------------------------------------------------------

    /** Counted off the screen's thread, then shown. */
    private void count() {
        final List<SagaRules.Title> l = s.routes.get(route).titles();
        hub.net.execute(() -> {
            Set<String> seen = Seen.allDone(app);
            final Map<String, Float> d = SagaRules.done(app, l, seen);
            hub.main.post(() -> show(d));
        });
    }

    /** Its series' seasons asked, and each title checked to be the one meant, four at a time. */
    private void load() {
        final ExecutorService p = pool = Compat.pool("saga", 4);
        final int today = CalendarData.key(Calendar.getInstance());
        p.execute(() -> {
            List<SagaRules.Title> ask = SagaRules.toAsk(app, s);
            if (ask.isEmpty()) return;
            final List<Stremio.Addon> addons = Stremio.installed(app);
            final AtomicInteger left = new AtomicInteger(ask.size());
            final boolean[] news = {false};
            for (final SagaRules.Title t : ask) {
                try {
                    p.execute(() -> {
                        boolean n = false;
                        try {
                            n = SagaRules.ask(app, addons, t, today);
                        } catch (RuntimeException ignored) {
                            // an odd answer: its poster shows, and nothing is known of its episodes
                        }
                        if (n) news[0] = true;
                        // told at the end, and at each series: there are few
                        if (n || left.get() == 1 && news[0]) hub.main.post(() -> {
                            if (pool != null) count();
                        });
                        left.decrementAndGet();
                    });
                } catch (java.util.concurrent.RejectedExecutionException gone) {
                    return; // the page closed
                }
            }
        });
    }

    private void show(Map<String, Float> d) {
        boolean same = !first && d.equals(done);
        if (same) return;
        // the same titles: only their marks change, and the card in focus stays
        String on = null;
        for (Map.Entry<String, View> e : cards.entrySet()) if (e.getValue().hasFocus()) on = e.getKey();
        done = d;
        next = null;
        List<SagaRules.Title> l = new ArrayList<>();
        for (SagaRules.Title t : s.routes.get(route).titles()) {
            if (!d.containsKey(t.key)) continue;
            l.add(t);
            if (next == null && d.get(t.key) < 1f) next = t;
        }
        int seen = SagaRules.count(d);
        count.setText(hub.getString(R.string.saga_count, seen, l.size()));
        if (next == null) go.setText(R.string.saga_all_seen);
        else go.setText("\u25B6  " + hub.getString(seen == 0 && d.get(next.key) == 0 ? R.string.saga_start : R.string.saga_continue) + " \u00B7 " + next.name + (next.season > 0 ? " S" + next.season : ""));
        marks.removeAllViews();
        for (int i = 0; i < l.size(); i++) {
            LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(0, -1, 1);
            ml.leftMargin = i == 0 ? 0 : Ui.dp(l.size() > 25 ? 2 : 4);
            marks.addView(bar(d.get(l.get(i).key)), ml);
        }
        paintRoutes();
        int y = scroll.getScrollY();
        if (on != null) go.requestFocus();
        draw(l);
        if (on != null && cards.containsKey(on)) {
            cards.get(on).requestFocus();
            scroll.scrollTo(0, y);
        } else if (first) page.post(go::requestFocus);
        first = false;
    }

    /** A bar filled up to {@code f}. */
    private View bar(float f) {
        LinearLayout b = new LinearLayout(hub);
        b.setBackground(PlayHub.pill(OFF, 3));
        b.setClipToOutline(true);
        View in = new View(hub);
        in.setBackgroundColor(s.color);
        b.addView(in, new LinearLayout.LayoutParams(0, -1, f));
        b.addView(new View(hub), new LinearLayout.LayoutParams(0, -1, 1f - f));
        return b;
    }

    private void paintGo() {
        boolean has = go.isFocused();
        GradientDrawable g = new GradientDrawable();
        g.setColor(s.color);
        g.setCornerRadius(Ui.dpf(19));
        if (has) g.setStroke(Ui.dp(2.5f), 0xFFFFFFFF);
        go.setBackground(g);
        go.animate().scaleX(has ? 1.04f : 1f).scaleY(has ? 1.04f : 1f).setDuration(120).start();
    }

    // ---- The orders ----------------------------------------------------------------------------

    private TextView way(final int i) {
        final TextView t = Ui.text(hub, 12, Ui.bold, PlayHub.INK);
        t.setText(i == 0 ? R.string.saga_release : R.string.saga_story);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(15), 0, Ui.dp(15), 0);
        t.setFocusable(true);
        t.setClickable(true);
        t.setOnClickListener(v -> {
            if (route == i) return;
            route = i;
            paintRoutes();
            done = new LinkedHashMap<>();
            count();
        });
        t.setOnFocusChangeListener((v, has) -> paintRoutes());
        t.setLayoutParams(PlayHub.lp(-2, Ui.dp(30), 0, 0, 8, 0));
        return t;
    }

    private void paintRoutes() {
        for (int i = 0; i < routes.getChildCount(); i++) {
            TextView t = (TextView) routes.getChildAt(i);
            t.setBackground(PlayHub.pill(t.isFocused() ? 0xFFFFFFFF : i == route ? s.color : 0x24FFFFFF, 15));
            t.setTextColor(t.isFocused() ? 0xFF111111 : i == route ? ink : PlayHub.INK);
        }
    }

    // ---- The line ------------------------------------------------------------------------------

    private void draw(List<SagaRules.Title> all) {
        rows.removeAllViews();
        cards.clear();
        int n = 0;
        for (SagaRules.Chapter c : s.routes.get(route).chapters) {
            n++;
            List<SagaRules.Title> l = new ArrayList<>();
            int seen = 0;
            for (SagaRules.Title t : c.titles) {
                if (!done.containsKey(t.key)) continue;
                l.add(t);
                if (done.get(t.key) >= 1f) seen++;
            }
            if (l.isEmpty()) continue;
            TextView k = Ui.caps(hub, 9, light(s.color), 0.14f);
            k.setText(hub.getString(R.string.saga_chapter, n));
            rows.addView(k, PlayHub.lp(-2, -2, SIDE, 24, 0, 1));
            LinearLayout head = new LinearLayout(hub);
            head.setGravity(Gravity.BOTTOM);
            TextView t = Ui.text(hub, 19, Ui.heavy, PlayHub.INK);
            t.setText(c.name);
            head.addView(t);
            TextView y = Ui.text(hub, 12, Ui.bold, PlayHub.FAINT);
            y.setText(c.years() + "   " + seen + "/" + l.size());
            head.addView(y, PlayHub.lp(-2, -2, 12, 0, 0, 2));
            rows.addView(head, PlayHub.lp(-2, -2, SIDE, 0, 0, 0));
            final HorizontalScrollView hs = new Smooth.Horizontal(hub);
            hs.setClipToPadding(false);
            hs.setClipChildren(false);
            LinearLayout strip = new LinearLayout(hub);
            strip.setClipChildren(false);
            strip.setClipToPadding(false);
            strip.setPadding(Ui.dp(SIDE), Ui.dp(10), Ui.dp(SIDE), Ui.dp(6));
            for (int i = 0; i < l.size(); i++) strip.addView(stop(l.get(i), all.indexOf(l.get(i)) + 1, i == l.size() - 1), new LinearLayout.LayoutParams(Ui.dp(POSTER + GAP), -2));
            hs.addView(strip);
            rows.addView(hs, new LinearLayout.LayoutParams(-1, -2));
            final int at = next == null ? -1 : l.indexOf(next);
            if (at > 1) hs.post(() -> hs.scrollTo(Ui.dp((at - 1) * (POSTER + GAP)), 0));
        }
    }

    /** The saga's colour, light enough to be read as letters. */
    private static int light(int c) {
        int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
        return 0xFF000000 | (r + (255 - r) * 35 / 100) << 16 | (g + (255 - g) * 35 / 100) << 8 | (b + (255 - b) * 35 / 100);
    }

    private String line(SagaRules.Title t) {
        return t.season > 0 ? hub.getString(R.string.saga_season, t.season) + " \u00B7 " + t.year : String.valueOf(t.year);
    }

    /** A title on the line: its number in a dot, the line filled up to where you are, its poster under it. */
    private View stop(final SagaRules.Title t, int n, boolean last) {
        float d = done.get(t.key);
        final boolean full = d >= 1f, now = t == next;
        LinearLayout box = new LinearLayout(hub);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setClipChildren(false);
        LinearLayout way = new LinearLayout(hub);
        way.setGravity(Gravity.CENTER_VERTICAL);
        TextView dot = Ui.text(hub, full ? 10 : 8.5f, Ui.bold, full ? ink : PlayHub.INK);
        dot.setGravity(Gravity.CENTER);
        dot.setText(full ? "\u2713" : String.valueOf(n));
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(full ? s.color : CARD);
        g.setStroke(Ui.dp(1.5f), full || now ? s.color : OFF);
        dot.setBackground(g);
        way.addView(dot, new LinearLayout.LayoutParams(Ui.dp(20), Ui.dp(20)));
        if (!last) {
            View road = new View(hub);
            road.setBackgroundColor(full ? s.color : OFF);
            way.addView(road, new LinearLayout.LayoutParams(0, Ui.dp(2.5f), 1));
        }
        box.addView(way, PlayHub.lp(-1, 20, 0, 0, 0, 6));
        way.getLayoutParams().height = Ui.dp(20);

        final FrameLayout f = new FrameLayout(hub);
        f.setBackground(PlayHub.pill(CARD, 9));
        f.setClipToOutline(true);
        TextView none = Ui.text(hub, 11, Ui.bold, PlayHub.SOFT);
        none.setSingleLine(false);
        none.setMaxLines(4);
        none.setGravity(Gravity.CENTER);
        none.setPadding(Ui.dp(8), 0, Ui.dp(8), 0);
        none.setText(t.name);
        f.addView(none, PlayHub.match());
        ImageView img = new ImageView(hub);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        f.addView(img, PlayHub.match());
        hub.art.into(img, t.poster(), Ui.dp(POSTER));
        if (t.season > 0) {
            TextView se = Ui.text(hub, 10, Ui.bold, PlayHub.INK);
            se.setText("S" + t.season);
            se.setBackground(PlayHub.pill(0xCC000000, 7));
            se.setPadding(Ui.dp(6), Ui.dp(1), Ui.dp(6), Ui.dp(1));
            FrameLayout.LayoutParams sl = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
            sl.setMargins(0, Ui.dp(5), Ui.dp(5), 0);
            f.addView(se, sl);
        }
        if (now) {
            TextView u = Ui.text(hub, 9, Ui.bold, ink);
            u.setText(hub.getString(d > 0 ? R.string.saga_keep : R.string.saga_next).toUpperCase(hub.getResources().getConfiguration().getLocales().get(0)));
            u.setGravity(Gravity.CENTER);
            u.setBackgroundColor(s.color);
            f.addView(u, new FrameLayout.LayoutParams(-1, Ui.dp(18), Gravity.BOTTOM));
        } else if (d > 0 && !full) f.addView(bar(d), new FrameLayout.LayoutParams(-1, Ui.dp(4), Gravity.BOTTOM));
        f.setForeground(edge(false, now));
        f.setFocusable(true);
        f.setClickable(true);
        f.setContentDescription(t.name + ", " + line(t));
        f.setOnClickListener(v -> open(t));
        f.setOnLongClickListener(v -> {
            hold(t, full);
            return true;
        });
        f.setOnFocusChangeListener((v, has) -> {
            f.setForeground(edge(has, now));
            f.animate().scaleX(has ? 1.06f : 1f).scaleY(has ? 1.06f : 1f).setDuration(130).start();
            f.setTranslationZ(has ? Ui.dp(4) : 0);
        });
        cards.put(t.key, f);
        box.addView(f, new LinearLayout.LayoutParams(Ui.dp(POSTER), Ui.dp(POSTER * 1.5f)));
        TextView name = Ui.text(hub, 11, Ui.bold, full ? PlayHub.SOFT : PlayHub.INK);
        name.setText(t.name);
        name.setSingleLine(false);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        box.addView(name, new LinearLayout.LayoutParams(Ui.dp(POSTER), -2));
        ((LinearLayout.LayoutParams) name.getLayoutParams()).topMargin = Ui.dp(8);
        TextView y = Ui.text(hub, 10, Ui.regular, PlayHub.FAINT);
        y.setText(line(t));
        box.addView(y, new LinearLayout.LayoutParams(Ui.dp(POSTER), -2));
        return box;
    }

    private GradientDrawable edge(boolean has, boolean now) {
        if (!has && !now) return null;
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(Ui.dpf(9));
        g.setStroke(Ui.dp(2.5f), has ? PlayHub.ringColor(hub) : s.color);
        return g;
    }

    private void open(SagaRules.Title t) {
        try {
            hub.picked(new Stremio.Preview(new JSONObject().put("id", t.id).put("type", t.type).put("name", t.name).put("poster", t.poster()).put("background", t.wide()).put("releaseInfo", String.valueOf(t.year)), t.type));
        } catch (JSONException ignored) {
        }
    }

    private void hold(final SagaRules.Title t, final boolean seen) {
        final boolean can = SagaRules.known(app, t);
        List<String> say = new ArrayList<>();
        if (can) say.add(hub.getString(seen ? R.string.saga_unmark : R.string.saga_mark));
        say.add(hub.getString(R.string.saga_open));
        new AlertDialog.Builder(hub.act, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(t.season > 0 ? t.name + " S" + t.season : t.name)
                .setItems(say.toArray(new String[0]), (x, i) -> {
                    if (!can || i == 1) open(t);
                    else hub.net.execute(() -> {
                        SagaRules.mark(app, t, !seen);
                        hub.main.post(() -> {
                            hub.continueChanged();
                            count();
                        });
                    });
                })
                .setNegativeButton(R.string.play_cancel, null)
                .show();
    }

    // ---- Movies' row ---------------------------------------------------------------------------

    private static final int ROW = 18;

    /**
     * The sagas as a row of wide cards in {@code strip}: those begun first, each its picture, its name and how far along
     * you are; at the end, all of them. A row's worth only: two hundred pictures at once are too many for a TV.
     */
    static void fill(final PlayHub hub, final LinearLayout strip, final int w) {
        final Context app = hub.getApplicationContext();
        hub.net.execute(() -> {
            final List<SagaRules.Count> l = SagaRules.counted(app);
            hub.main.post(() -> {
                List<SagaRules.Count> row = l.subList(0, Math.min(ROW, l.size()));
                StringBuilder b = new StringBuilder();
                for (SagaRules.Count n : row) b.append(n.saga.id).append(' ');
                // the same ones in the same order: only what's counted changes, and the card in focus stays
                if (!b.toString().equals(strip.getTag())) {
                    String on = null;
                    for (int i = 0; i < strip.getChildCount(); i++) {
                        View c = strip.getChildAt(i);
                        if (c.hasFocus() && c.getTag() instanceof Parts) on = ((Parts) c.getTag()).id;
                    }
                    strip.setTag(b.toString());
                    strip.removeAllViews();
                    View back = null;
                    for (SagaRules.Count n : row) {
                        View c = tile(hub, n.saga, w);
                        if (n.saga.id.equals(on)) back = c;
                        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(Ui.dp(w), Ui.dp(w * 9 / 16f));
                        cl.rightMargin = Ui.dp(12);
                        strip.addView(c, cl);
                    }
                    if (l.size() > row.size()) strip.addView(more(hub, l.size()), new LinearLayout.LayoutParams(Ui.dp(w * 0.7f), Ui.dp(w * 9 / 16f)));
                    if (back != null) back.requestFocus();
                }
                for (int i = 0; i < row.size(); i++) told(hub, strip.getChildAt(i), row.get(i));
            });
        });
    }

    /** What of a card changes. */
    static final class Parts {
        String id;
        TextView said;
        View in, out;
    }

    /** How far along, on a saga's card. */
    static void told(PlayHub hub, View card, SagaRules.Count n) {
        Parts p = (Parts) card.getTag();
        p.said.setText(n.seen == 0 ? hub.getString(R.string.saga_titles, n.all) : n.seen + "/" + n.all);
        float f = n.all == 0 ? 0 : n.seen / (float) n.all;
        p.in.setLayoutParams(new LinearLayout.LayoutParams(0, -1, f));
        p.out.setLayoutParams(new LinearLayout.LayoutParams(0, -1, 1f - f));
    }

    private static View more(final PlayHub hub, int all) {
        final TextView t = Ui.text(hub, 14, Ui.bold, PlayHub.INK);
        t.setSingleLine(false);
        t.setGravity(Gravity.CENTER);
        t.setText(hub.getString(R.string.saga_see_all) + "\n" + all);
        t.setBackground(PlayHub.pill(CARD, 12));
        t.setFocusable(true);
        t.setClickable(true);
        t.setOnClickListener(v -> hub.push(new SagasPage(hub).view()));
        t.setOnFocusChangeListener((v, has) -> {
            t.setBackground(PlayHub.pill(has ? 0xFFFFFFFF : CARD, 12));
            t.setTextColor(has ? 0xFF111111 : PlayHub.INK);
        });
        return t;
    }

    static View tile(final PlayHub hub, final SagaRules.Saga s, int w) {
        final FrameLayout f = new FrameLayout(hub);
        f.setBackground(PlayHub.pill(CARD, 12));
        f.setClipToOutline(true);
        ImageView img = new ImageView(hub);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        f.addView(img, PlayHub.match());
        hub.art.into(img, s.wide(), Ui.dp(w));
        View shade = new View(hub);
        int dark = 0xF0000000 | (s.color >> 16 & 255) * 28 / 100 << 16 | (s.color >> 8 & 255) * 28 / 100 << 8 | (s.color & 255) * 28 / 100;
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0, dark & 0x60FFFFFF, dark}));
        f.addView(shade, PlayHub.match());
        LinearLayout words = new LinearLayout(hub);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView name = Ui.text(hub, 13, Ui.heavy, PlayHub.INK);
        name.setText(s.name);
        name.setEllipsize(TextUtils.TruncateAt.END);
        words.addView(name, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout line = new LinearLayout(hub);
        line.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout bar = new LinearLayout(hub);
        bar.setBackground(PlayHub.pill(OFF, 2));
        bar.setClipToOutline(true);
        View in = new View(hub), out = new View(hub);
        in.setBackgroundColor(s.color);
        bar.addView(in, new LinearLayout.LayoutParams(0, -1, 0));
        bar.addView(out, new LinearLayout.LayoutParams(0, -1, 1));
        line.addView(bar, new LinearLayout.LayoutParams(0, Ui.dp(3.5f), 1));
        TextView n = Ui.text(hub, 10, Ui.bold, 0xCCFFFFFF);
        line.addView(n, PlayHub.lp(-2, -2, 8, 0, 0, 0));
        words.addView(line, PlayHub.lp(-1, -2, 0, 4, 0, 0));
        FrameLayout.LayoutParams wl = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        wl.setMargins(Ui.dp(11), 0, Ui.dp(11), Ui.dp(9));
        f.addView(words, wl);
        Parts parts = new Parts();
        parts.id = s.id;
        parts.said = n;
        parts.in = in;
        parts.out = out;
        f.setTag(parts);
        f.setContentDescription(s.name);
        f.setFocusable(true);
        f.setClickable(true);
        f.setOnClickListener(v -> hub.push(new SagaPage(hub, s).view()));
        f.setOnFocusChangeListener((v, has) -> {
            GradientDrawable g = null;
            if (has) {
                g = new GradientDrawable();
                g.setCornerRadius(Ui.dpf(12));
                g.setStroke(Ui.dp(2.5f), PlayHub.ringColor(hub));
                // the modern layout: its own picture behind everything, as a collection's folder
                hub.followFolder(s.wide(), s.name);
            }
            f.setForeground(g);
            f.animate().scaleX(has ? 1.06f : 1f).scaleY(has ? 1.06f : 1f).setDuration(130).start();
            f.setTranslationZ(has ? Ui.dp(4) : 0);
        });
        return f;
    }
}
