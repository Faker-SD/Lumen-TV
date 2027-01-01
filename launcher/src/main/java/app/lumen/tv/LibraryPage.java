package app.lumen.tv;

import android.app.AlertDialog;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;

/**
 * The Library (the owner, 2027-01-01): everything of yours on its list, each title moved by itself as it's watched
 * (ShelfRules), or by hand with OK held on it. Its lists on top, their posters under them.
 */
final class LibraryPage {
    private static final int STEP = 56;
    private static final int[] NAMES = {R.string.shelf_watching, R.string.shelf_plan, R.string.shelf_hold, R.string.shelf_completed, R.string.shelf_dropped};
    private static final int[] EMPTY = {R.string.shelf_none_watching, R.string.shelf_none_plan, R.string.shelf_none_hold, R.string.shelf_none_completed, R.string.shelf_none_dropped};

    private final PlayHub hub;
    private final Context app;
    private final FrameLayout page;
    private final ScrollView scroll;
    private final LinearLayout lists, rows;
    private final int today = CalendarData.key(Calendar.getInstance());
    private final Map<String, CalendarData.Show> known = new ConcurrentHashMap<>();
    private final Map<String, View> cards = new HashMap<>();
    private List<ShelfRules.Title> all = new ArrayList<>();
    /** The list shown: one of ShelfRules', or "" for all of them. */
    private String list = ShelfRules.WATCHING;
    /** 0: films and series, 1: films, 2: series. */
    private int kind;
    private boolean chosen, loading;
    private int most = STEP;
    private String drawn = "";
    private ExecutorService pool;

    LibraryPage(PlayHub hub) {
        this.hub = hub;
        app = hub.getApplicationContext();
        page = new FrameLayout(hub) {
            @Override
            protected void onVisibilityChanged(View v, int visibility) {
                super.onVisibilityChanged(v, visibility);
                // back from a title's page: it may have been watched, saved or moved there
                if (v == this && visibility == VISIBLE && !drawn.isEmpty()) post(() -> again(null));
            }
        };
        page.setBackgroundColor(0xFF07080C);
        scroll = hub.scroller();
        page.addView(scroll, PlayHub.match());
        LinearLayout col = new LinearLayout(hub);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(48), Ui.dp(32), Ui.dp(40), Ui.dp(60));
        col.setClipChildren(false);
        col.setClipToPadding(false);
        scroll.addView(col, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout head = new LinearLayout(hub);
        head.setGravity(Gravity.BOTTOM);
        TextView t = Ui.text(hub, 26, Ui.heavy, PlayHub.INK);
        t.setText(R.string.menu_library);
        head.addView(t);
        TextView hint = Ui.text(hub, 11, Ui.regular, PlayHub.FAINT);
        hint.setText(R.string.shelf_hint);
        head.addView(hint, PlayHub.lp(-2, -2, 16, 0, 0, 3));
        col.addView(head, PlayHub.lp(-1, -2, 0, 0, 0, 14));
        lists = new LinearLayout(hub);
        lists.setGravity(Gravity.CENTER_VERTICAL);
        lists.setClipChildren(false);
        col.addView(lists, PlayHub.lp(-1, -2, 0, 0, 0, 16));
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
                // left half way: what came is kept for the next time
                if (loading && !known.isEmpty()) hub.net.execute(() -> CalendarData.add(app, known));
            }
        });
        all = ShelfRules.all(app, known, today);
        keys();
        draw();
        load();
    }

    View view() {
        return page;
    }

    // ---- What's in it ---------------------------------------------------------------------------

    private void load() {
        final ExecutorService p = pool = Compat.pool("library", 4);
        loading = true;
        p.execute(() -> {
            final List<CalendarData.Show> mine = CalendarData.yours(app, true);
            final Map<String, CalendarData.Show> had = CalendarData.read(app);
            for (CalendarData.Show s : mine) if (had.containsKey(s.id)) known.put(s.id, had.get(s.id));
            final List<CalendarData.Show> ask = CalendarData.toAsk(mine, had, today);
            fresh(ask.isEmpty());
            if (!ask.isEmpty()) CalendarData.askAll(app, p, ask, known, today, this::fresh);
        });
    }

    /** Sorted again off the screen's thread, then shown. */
    private void fresh(final boolean last) {
        final List<ShelfRules.Title> l = ShelfRules.all(app, known, today);
        hub.main.post(() -> {
            if (last) loading = false;
            // under a title's page nothing is made again: it is when it's back
            if (pool == null || page.getVisibility() != View.VISIBLE) return;
            show(l, null);
        });
    }

    private void again(String focus) {
        show(ShelfRules.all(app, known, today), focus);
    }

    private static String say(List<ShelfRules.Title> l) {
        StringBuilder b = new StringBuilder();
        for (ShelfRules.Title t : l) b.append(t.id).append(t.list).append(t.name).append(t.place == null ? "" : t.place.what + t.place.pos).append('\n');
        return b.toString();
    }

    /** {@code focus}: the title to stand on after (null: the one in focus, or where it was). */
    private void show(List<ShelfRules.Title> l, String focus) {
        if (say(l).equals(drawn)) return;
        String on = focus;
        int at = 0;
        boolean inRows = rows.hasFocus() || focus != null;
        if (inRows) {
            List<ShelfRules.Title> was = shown();
            for (int i = 0; i < was.size(); i++) {
                View c = cards.get(was.get(i).id);
                if (focus != null ? was.get(i).id.equals(focus) : c != null && c.hasFocus()) {
                    at = i;
                    on = was.get(i).id;
                }
            }
        }
        int y = scroll.getScrollY();
        // a place to keep the remote while the posters are made again
        if (rows.hasFocus()) lists.getChildAt(0).requestFocus();
        all = l;
        keys();
        draw();
        if (!inRows) return;
        List<ShelfRules.Title> now = shown();
        View c = on == null ? null : cards.get(on);
        if (c == null && !now.isEmpty()) c = cards.get(now.get(Math.min(at, Math.min(now.size(), most) - 1)).id);
        if (c == null) return;
        c.requestFocus();
        scroll.scrollTo(0, y);
    }

    private boolean fits(ShelfRules.Title t) {
        return kind == 0 || (kind == 1) == t.film();
    }

    private int count(String l) {
        int n = 0;
        for (ShelfRules.Title t : all) if (fits(t) && (l.isEmpty() || t.list.equals(l))) n++;
        return n;
    }

    /** The list shown now: what's being watched, or all of it when nothing is, till one is chosen. */
    private String at() {
        return !chosen && count(list) == 0 ? "" : list;
    }

    private List<ShelfRules.Title> shown() {
        String at = at();
        List<ShelfRules.Title> l = new ArrayList<>();
        for (ShelfRules.Title t : all) if (fits(t) && (at.isEmpty() || t.list.equals(at))) l.add(t);
        return l;
    }

    // ---- The lists above ------------------------------------------------------------------------

    private void keys() {
        if (lists.getChildCount() == 0) {
            lists.addView(key(() -> pick("")));
            for (final String s : ShelfRules.LISTS) lists.addView(key(() -> pick(s)));
            View gap = new View(hub);
            lists.addView(gap, new LinearLayout.LayoutParams(Ui.dp(14), 1));
            lists.addView(key(() -> {
                kind = (kind + 1) % 3;
                most = STEP;
                keys();
                draw();
            }));
        }
        String at = at();
        for (int i = 0; i < lists.getChildCount(); i++) {
            if (!(lists.getChildAt(i) instanceof TextView)) continue;
            TextView t = (TextView) lists.getChildAt(i);
            boolean on;
            if (i == lists.getChildCount() - 1) {
                t.setText(kind == 0 ? R.string.shelf_both : kind == 1 ? R.string.rows_films : R.string.rows_series);
                on = kind != 0;
            } else {
                String l = i == 0 ? "" : ShelfRules.LISTS[i - 1];
                int n = count(l);
                String s = hub.getString(i == 0 ? R.string.shelf_all : NAMES[i - 1]);
                t.setText(n > 0 ? s + "  " + n : s);
                on = l.equals(at);
            }
            t.setBackground(PlayHub.pill(t.isFocused() ? 0xFFFFFFFF : on ? Tint.fill() : 0x24FFFFFF, 15));
            t.setTextColor(t.isFocused() ? 0xFF111111 : PlayHub.INK);
        }
    }

    private TextView key(Runnable go) {
        TextView t = Ui.text(hub, 12, Ui.bold, PlayHub.INK);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(13), 0, Ui.dp(13), 0);
        t.setFocusable(true);
        t.setClickable(true);
        t.setOnClickListener(v -> go.run());
        t.setOnFocusChangeListener((v, has) -> keys());
        t.setLayoutParams(PlayHub.lp(-2, Ui.dp(30), 0, 0, 7, 0));
        return t;
    }

    private void pick(String l) {
        list = l;
        chosen = true;
        most = STEP;
        keys();
        draw();
    }

    // ---- The posters ----------------------------------------------------------------------------

    private void draw() {
        drawn = say(all);
        rows.removeAllViews();
        cards.clear();
        String at = at();
        List<ShelfRules.Title> l = shown();
        if (l.isEmpty()) {
            TextView n = Ui.text(hub, 14, Ui.regular, PlayHub.SOFT);
            n.setSingleLine(false);
            int what = R.string.shelf_none_all;
            for (int i = 0; i < ShelfRules.LISTS.length; i++) if (ShelfRules.LISTS[i].equals(at)) what = EMPTY[i];
            n.setText(what);
            rows.addView(n, PlayHub.lp(-1, -2, 0, 20, 0, 0));
            return;
        }
        int w = PlayHub.posterW(hub);
        int per = Math.max(3, (hub.getResources().getDisplayMetrics().widthPixels - Ui.dp(92)) / Ui.dp(w + 10));
        LinearLayout line = null;
        int n = Math.min(most, l.size());
        int had = hub.posterOverride;
        // posters always, standing, with their line under them, whatever Movies' rows are set to
        hub.posterOverride = w;
        try {
            for (int i = 0; i < n; i++) {
                if (i % per == 0) {
                    line = new LinearLayout(hub);
                    line.setClipChildren(false);
                    rows.addView(line, PlayHub.lp(-1, -2, 0, 0, 0, 10));
                }
                final ShelfRules.Title t = l.get(i);
                View c = card(t, at.isEmpty());
                if (c == null) continue;
                line.addView(c);
                cards.put(t.id, c);
            }
        } finally {
            hub.posterOverride = had;
        }
        if (n >= l.size()) return;
        final int next = n;
        View more = hub.button(hub.getString(R.string.shelf_more), false, () -> {
            most += STEP;
            lists.getChildAt(0).requestFocus();
            draw();
            List<ShelfRules.Title> now = shown();
            View c = next < now.size() ? cards.get(now.get(next).id) : null;
            if (c != null) c.requestFocus();
        });
        rows.addView(more, PlayHub.lp(-2, -2, 0, 8, 0, 0));
    }

    private View card(final ShelfRules.Title t, boolean among) {
        try {
            JSONObject o = new JSONObject().put("id", t.id).put("type", t.type).put("name", t.name).put("poster", t.poster);
            if (!t.back.isEmpty()) o.put("background", t.back);
            final Stremio.Preview p = new Stremio.Preview(new JSONObject(o.toString()).put("releaseInfo", line(t, among)), t.type);
            final Stremio.Preview opens = new Stremio.Preview(o.put("releaseInfo", t.year), t.type);
            View c = hub.poster(p, () -> hub.picked(opens), true);
            c.setOnLongClickListener(v -> {
                move(hub, t.id, t.type, t.name, t.poster, () -> again(t.id));
                return true;
            });
            return c;
        } catch (JSONException e) {
            return null;
        }
    }

    /** Under its name: its list among all of them; where you are in it among those watched; else its year. */
    private String line(ShelfRules.Title t, boolean among) {
        if (t.list.equals(ShelfRules.WATCHING)) {
            if (t.place == null) return hub.getString(R.string.shelf_up_to_date);
            return (t.place.what.isEmpty() ? "" : t.place.what + " · ") + Progress.left(hub, t.place);
        }
        if (among) return name(hub, t.list);
        return !t.year.isEmpty() ? t.year : hub.getString(t.film() ? R.string.shelf_movie : R.string.shelf_series);
    }

    private static String name(Context c, String list) {
        for (int i = 0; i < ShelfRules.LISTS.length; i++) if (ShelfRules.LISTS[i].equals(list)) return c.getString(NAMES[i]);
        return "";
    }

    // ---- Moved by hand --------------------------------------------------------------------------

    /** Which list a title goes on; {@code after}: once it's moved. */
    static void move(final PlayHub hub, final String id, final String type, final String title, final String poster, final Runnable after) {
        ShelfRules.Title is = null;
        Map<String, CalendarData.Show> known = CalendarData.read(hub.getApplicationContext());
        for (ShelfRules.Title t : ShelfRules.all(hub, known, CalendarData.key(Calendar.getInstance()))) if (t.id.equals(id)) is = t;
        final List<String> to = new ArrayList<>(), say = new ArrayList<>();
        int at = -1;
        for (String l : ShelfRules.LISTS) {
            if (is != null && is.list.equals(l)) at = to.size();
            to.add(l);
            say.add(name(hub, l));
        }
        if (is != null && is.byHand) {
            to.add("");
            say.add(hub.getString(R.string.shelf_self));
        }
        if (is != null) {
            to.add(ShelfRules.OFF);
            say.add(hub.getString(R.string.shelf_off));
        }
        new AlertDialog.Builder(hub.act, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(title)
                .setSingleChoiceItems(say.toArray(new String[0]), at, (d, i) -> {
                    d.dismiss();
                    ShelfRules.put(hub, id, type, title, poster, to.get(i));
                    hub.notice(say.get(i));
                    if (after != null) after.run();
                })
                .setNegativeButton(R.string.play_cancel, null)
                .show();
    }
}
