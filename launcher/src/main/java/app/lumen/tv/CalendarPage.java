package app.lumen.tv;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Your calendar (the owner, 2027-01-01): the month with each day filled by its title's picture, the day in focus told
 * beside it, or day by day. OK on a day goes into its titles; Back comes out to the day. Lumen's own look.
 */
final class CalendarPage {
    private static final int SIDE = 48, GRID = 560, GAP = 5, CARD = 0xFF16171B;

    private final PlayHub hub;
    private final Context app;
    private final FrameLayout page;
    private final LinearLayout top, grid, panel;
    private final TextView title, wait;
    private final ScrollView agenda, panelScroll;
    private final LinearLayout agendaCol, both;
    private final TextView monthPill, agendaPill, todayPill;
    private final Locale lang;
    private final int today;
    private final Map<String, CalendarData.Show> shows = new ConcurrentHashMap<>();
    private TreeMap<Integer, List<CalendarData.Airing>> days = new TreeMap<>();
    private int month, day;
    private boolean byDay, loading = true, mineNone;
    private ExecutorService pool;
    private final List<View> cells = new ArrayList<>();
    private int[] shown = new int[0];
    private Runnable tell;
    private final java.util.function.BooleanSupplier toDay = this::outOfPanel;

    CalendarPage(PlayHub hub) {
        this.hub = hub;
        app = hub.getApplicationContext();
        lang = hub.getResources().getConfiguration().getLocales().get(0);
        today = CalendarData.key(Calendar.getInstance());
        day = today;
        month = CalendarData.month(today, 0);
        page = new FrameLayout(hub);
        page.setBackgroundColor(0xFF07080C);
        LinearLayout col = new LinearLayout(hub);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(SIDE), Ui.dp(30), Ui.dp(SIDE), 0);
        col.setClipChildren(false);
        col.setClipToPadding(false);
        page.addView(col, PlayHub.match());

        top = new LinearLayout(hub);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setClipChildren(false);
        title = Ui.text(hub, 24, Ui.heavy, PlayHub.INK);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(key("\u2039", hub.getString(R.string.cal_month) + " -", () -> go(-1)));
        todayPill = key(hub.getString(R.string.sports_today), null, this::toToday);
        top.addView(todayPill);
        top.addView(key("\u203A", hub.getString(R.string.cal_month) + " +", () -> go(1)));
        View gap = new View(hub);
        top.addView(gap, new LinearLayout.LayoutParams(Ui.dp(18), 1));
        monthPill = key(hub.getString(R.string.cal_month), null, () -> mode(false));
        agendaPill = key(hub.getString(R.string.cal_agenda), null, () -> mode(true));
        top.addView(monthPill);
        top.addView(agendaPill);
        col.addView(top, PlayHub.lp(-1, -2, 0, 0, 0, 10));

        both = new LinearLayout(hub);
        both.setClipChildren(false);
        both.setClipToPadding(false);
        col.addView(both, new LinearLayout.LayoutParams(-1, 0, 1));
        grid = new LinearLayout(hub);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setClipChildren(false);
        both.addView(grid, new LinearLayout.LayoutParams(Ui.dp(GRID), -2));
        panelScroll = hub.scroller();
        panelScroll.setClipToPadding(false);
        panel = new LinearLayout(hub);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setClipChildren(false);
        panel.setPadding(Ui.dp(3), Ui.dp(3), Ui.dp(3), Ui.dp(40));
        panelScroll.addView(panel, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(0, -1, 1);
        pl.leftMargin = Ui.dp(24);
        both.addView(panelScroll, pl);

        agenda = hub.scroller();
        agendaCol = new LinearLayout(hub);
        agendaCol.setOrientation(LinearLayout.VERTICAL);
        agendaCol.setClipChildren(false);
        agendaCol.setPadding(Ui.dp(3), Ui.dp(3), Ui.dp(3), Ui.dp(50));
        agenda.addView(agendaCol, new FrameLayout.LayoutParams(-1, -2));
        agenda.setVisibility(View.GONE);
        col.addView(agenda, new LinearLayout.LayoutParams(-1, 0, 1));

        wait = Ui.text(hub, 12, Ui.regular, PlayHub.SOFT);
        wait.setText(R.string.cal_reading);
        FrameLayout.LayoutParams wl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        wl.setMargins(0, 0, Ui.dp(SIDE), Ui.dp(18));
        page.addView(wait, wl);

        page.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                if (hub.pageBack == toDay) hub.pageBack = null;
                if (pool != null) pool.shutdownNow();
                pool = null;
                // left half way: what came is kept for the next time
                if (loading && !shows.isEmpty()) hub.net.execute(() -> {
                    Map<String, CalendarData.Show> had = CalendarData.read(app);
                    had.putAll(shows);
                    CalendarData.write(app, had.values());
                });
            }
        });
        drawMonth();
        tellDay();
        pills();
        // today in focus first, not the keys above it
        page.post(() -> page.post(() -> focusDay(day)));
        load();
    }

    View view() {
        return page;
    }

    // ---- What's on it --------------------------------------------------------------------------

    /** What was kept at once, then the add-ons asked for what's old, four at a time, the page filled as they answer. */
    private void load() {
        final ExecutorService p = pool = Compat.pool("calendar", 4);
        p.execute(() -> {
            final List<CalendarData.Show> mine = CalendarData.yours(app);
            final Map<String, CalendarData.Show> had = CalendarData.read(app);
            final List<CalendarData.Show> ask = new ArrayList<>();
            long now = System.currentTimeMillis();
            for (CalendarData.Show s : mine) {
                CalendarData.Show h = had.get(s.id);
                if (h != null) shows.put(s.id, h);
                if (h == null || now - h.at > CalendarData.askAgain(h, today) || h.at > now) ask.add(s);
            }
            final TreeMap<Integer, List<CalendarData.Airing>> first = CalendarData.airings(shows.values());
            hub.main.post(() -> {
                mineNone = mine.isEmpty();
                fill(first, ask.isEmpty());
            });
            if (ask.isEmpty()) return;
            final List<Stremio.Addon> addons = Stremio.installed(app);
            final AtomicInteger left = new AtomicInteger(ask.size());
            final long[] drawn = {android.os.SystemClock.uptimeMillis()};
            for (final CalendarData.Show s : ask) {
                try {
                    p.execute(() -> {
                        try {
                            CalendarData.Show got = CalendarData.ask(addons, s, today);
                            if (got != null) shows.put(got.id, got);
                        } catch (RuntimeException ignored) {
                            // a title whose add-on answers oddly just has no day
                        }
                        final boolean last = left.decrementAndGet() == 0;
                        boolean draw = last;
                        synchronized (drawn) {
                            long t = android.os.SystemClock.uptimeMillis();
                            if (t - drawn[0] > 900) {
                                drawn[0] = t;
                                draw = true;
                            }
                        }
                        if (!draw) return;
                        final TreeMap<Integer, List<CalendarData.Airing>> d = CalendarData.airings(shows.values());
                        hub.main.post(() -> fill(d, last));
                        if (last) {
                            // those of other profiles stay kept too
                            had.putAll(shows);
                            CalendarData.write(app, had.values());
                        }
                    });
                } catch (java.util.concurrent.RejectedExecutionException gone) {
                    return; // the page closed
                }
            }
        });
    }

    private void fill(TreeMap<Integer, List<CalendarData.Airing>> d, boolean done) {
        if (!page.isAttachedToWindow() && page.getParent() == null) return;
        loading = !done;
        wait.setVisibility(done ? View.GONE : View.VISIBLE);
        // the day's list is made again only when it changed: the card in focus isn't taken away under the remote
        boolean same = names(days.get(day)).equals(names(d.get(day)));
        boolean ahead = !days.tailMap(today).keySet().equals(d.tailMap(today).keySet());
        days = d;
        for (int i = 0; i < cells.size(); i++) paintDay(cells.get(i), shown[i]);
        // under a title's page nothing is made again: Back comes to the same card
        boolean here = page.getVisibility() == View.VISIBLE;
        if (here && !panel.hasFocus() && (!same || d.get(day) == null)) tellDay();
        if (here && byDay && (ahead || days.tailMap(today).isEmpty()) && !agenda.hasFocus()) drawAgenda();
    }

    private static String names(List<CalendarData.Airing> l) {
        StringBuilder b = new StringBuilder();
        for (CalendarData.Airing a : l == null ? Collections.<CalendarData.Airing>emptyList() : l) b.append(a.show.id).append(a.code()).append('\n');
        return b.toString();
    }

    // ---- The month -----------------------------------------------------------------------------

    private void go(int by) {
        month = CalendarData.month(month, by);
        // the day told is one of the month's: today in its own, else its first with something
        int end = CalendarData.month(month, 1);
        if (today >= month && today < end) day = today;
        else {
            Integer d = days.ceilingKey(month);
            day = d != null && d < end ? d : month;
        }
        drawMonth();
        tellDay();
        pills();
        grid.setAlpha(0f);
        grid.setTranslationX(Ui.dp(26) * by);
        grid.animate().alpha(1f).translationX(0).setDuration(220).setInterpolator(Ui.EMPHASIZED).start();
    }

    private void toToday() {
        month = CalendarData.month(today, 0);
        day = today;
        drawMonth();
        tellDay();
        focusDay(today);
        pills();
    }

    private void drawMonth() {
        title.setText(cap(new SimpleDateFormat(DateFormat.getBestDateTimePattern(lang, "MMMMyyyy"), lang).format(CalendarData.at(month).getTime())));
        grid.removeAllViews();
        cells.clear();
        int first = Calendar.getInstance(lang).getFirstDayOfWeek();
        shown = CalendarData.monthDays(month, first);
        LinearLayout names = new LinearLayout(hub);
        SimpleDateFormat wd = new SimpleDateFormat("EEE", lang);
        for (int i = 0; i < 7; i++) {
            TextView t = Ui.caps(hub, 8, PlayHub.FAINT, 0.12f);
            t.setGravity(Gravity.CENTER);
            t.setText(wd.format(CalendarData.at(shown[i]).getTime()).toUpperCase(lang));
            names.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
        grid.addView(names, PlayHub.lp(-1, -2, 0, 0, 0, 6));
        int rows = shown.length / 7;
        int h = rows > 5 ? 61 : 72;
        for (int r = 0; r < rows; r++) {
            LinearLayout row = new LinearLayout(hub);
            row.setClipChildren(false);
            for (int k = 0; k < 7; k++) {
                View c = dayCell(shown[r * 7 + k]);
                LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, Ui.dp(h), 1);
                l.setMargins(k == 0 ? 0 : Ui.dp(GAP), 0, 0, 0);
                row.addView(c, l);
                cells.add(c);
            }
            grid.addView(row, PlayHub.lp(-1, -2, 0, 0, 0, GAP));
        }
    }

    private static final class Cell {
        ImageView pic;
        View shade, dot;
        TextView num, more;
        String url = "";
    }

    /** A day: its first title's picture fills it, its number over it, how many more in the corner. */
    private View dayCell(final int d) {
        final FrameLayout f = new FrameLayout(hub);
        final Cell c = new Cell();
        f.setId(View.generateViewId());
        f.setTag(c);
        f.setBackground(PlayHub.pill(CARD, 9));
        f.setClipToOutline(true);
        c.pic = new ImageView(hub);
        c.pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
        f.addView(c.pic, PlayHub.match());
        c.shade = new View(hub);
        c.shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xB3000000, 0x00000000, 0x59000000}));
        f.addView(c.shade, PlayHub.match());
        c.num = Ui.text(hub, 11, Ui.bold, PlayHub.FAINT);
        c.num.setText(String.valueOf(d % 100));
        if (d == today) {
            c.num.setBackground(PlayHub.pill(Tint.fill(), 8));
            c.num.setPadding(Ui.dp(6), Ui.dp(1), Ui.dp(6), Ui.dp(1));
        }
        FrameLayout.LayoutParams nl = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        nl.setMargins(Ui.dp(6), Ui.dp(4), 0, 0);
        f.addView(c.num, nl);
        c.dot = new View(hub);
        c.dot.setBackground(PlayHub.pill(Tint.main, 4));
        FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(Ui.dp(6), Ui.dp(6), Gravity.TOP | Gravity.END);
        dl.setMargins(0, Ui.dp(8), Ui.dp(7), 0);
        f.addView(c.dot, dl);
        c.more = Ui.text(hub, 9, Ui.bold, PlayHub.INK);
        c.more.setBackground(PlayHub.pill(0xCC000000, 8));
        c.more.setPadding(Ui.dp(5), Ui.dp(1), Ui.dp(5), Ui.dp(1));
        FrameLayout.LayoutParams ml = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        ml.setMargins(0, 0, Ui.dp(5), Ui.dp(5));
        f.addView(c.more, ml);
        final boolean in = d / 100 == month / 100;
        f.setAlpha(in ? 1f : 0.35f);
        f.setFocusable(true);
        f.setClickable(true);
        f.setOnClickListener(v -> {
            if (!in) {
                month = CalendarData.month(d, 0);
                day = d;
                drawMonth();
                tellDay();
                focusDay(d);
                pills();
                return;
            }
            day = d;
            tellDay();
            View card = PlayHub.firstFocusable(panel);
            if (card != null) card.requestFocus();
        });
        f.setOnFocusChangeListener((v, has) -> {
            edge(f, has, d);
            f.animate().scaleX(has ? 1.07f : 1f).scaleY(has ? 1.07f : 1f).setDuration(130).start();
            f.setTranslationZ(has ? Ui.dp(4) : 0);
            if (!has || day == d) return;
            int was = day;
            day = d;
            int at = index(was);
            if (at >= 0) edge(cells.get(at), false, was);
            // told a moment after, so running along the month doesn't draw each day's list
            if (tell != null) grid.removeCallbacks(tell);
            grid.postDelayed(tell = this::tellDay, 110);
            pills();
        });
        paintDay(f, d);
        return f;
    }

    private void paintDay(View v, int d) {
        Cell c = (Cell) v.getTag();
        List<CalendarData.Airing> l = days.get(d);
        boolean any = l != null && !l.isEmpty();
        String url = any ? l.get(0).wide() : "";
        if (!url.equals(c.url)) {
            c.url = url;
            hub.art.into(c.pic, url, Ui.dp(90));
        }
        c.shade.setVisibility(any ? View.VISIBLE : View.GONE);
        boolean special = false;
        if (any) for (CalendarData.Airing a : l) special |= a.tag() != CalendarData.NONE;
        c.dot.setVisibility(special ? View.VISIBLE : View.GONE);
        c.more.setVisibility(any && l.size() > 1 ? View.VISIBLE : View.GONE);
        if (any) c.more.setText("+" + (l.size() - 1));
        c.num.setTextColor(any || d == today ? PlayHub.INK : PlayHub.FAINT);
        StringBuilder say = new StringBuilder(dayName(d));
        if (any) for (CalendarData.Airing a : l) say.append(", ").append(a.show.name);
        v.setContentDescription(say);
        edge(v, v.isFocused(), d);
    }

    /** The outline in focus; white round the day whose titles are being looked at; the accent's round today. */
    private void edge(View v, boolean has, int d) {
        int color = has ? PlayHub.ringColor(hub) : d == day && panel.hasFocus() ? 0xFFFFFFFF : d == today ? Ui.withAlpha(Tint.main, 0xB0) : 0;
        if (color == 0) {
            v.setForeground(null);
            return;
        }
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(Ui.dpf(9));
        g.setStroke(Ui.dp(has ? 2.5f : 1.5f), color);
        v.setForeground(g);
    }

    private int index(int d) {
        for (int i = 0; i < shown.length; i++) if (shown[i] == d) return i;
        return -1;
    }

    private void focusDay(int d) {
        int i = index(d);
        if (i >= 0 && !byDay && i < cells.size()) cells.get(i).requestFocus();
    }

    // ---- The day beside it ---------------------------------------------------------------------

    private void tellDay() {
        panel.removeAllViews();
        panelScroll.scrollTo(0, 0);
        TextView t = Ui.text(hub, 17, Ui.heavy, PlayHub.INK);
        t.setSingleLine(false);
        t.setMaxLines(2);
        t.setText(dayName(day));
        panel.addView(t, PlayHub.lp(-1, -2, 0, 0, 0, 2));
        TextView w = Ui.text(hub, 12, Ui.regular, PlayHub.SOFT);
        w.setText(when(day));
        panel.addView(w, PlayHub.lp(-1, -2, 0, 0, 0, 12));
        List<CalendarData.Airing> l = days.get(day);
        if (l == null || l.isEmpty()) {
            TextView n = Ui.text(hub, 12, Ui.regular, PlayHub.FAINT);
            n.setSingleLine(false);
            n.setText(loading ? R.string.cal_reading : mineNone ? R.string.cal_empty : R.string.cal_nothing_day);
            panel.addView(n, new LinearLayout.LayoutParams(-1, -2));
            return;
        }
        for (CalendarData.Airing a : l) panel.addView(card(a, true), PlayHub.lp(-1, Ui.dp(68), 0, 0, 0, 8));
    }

    /** Back from the day's titles: to the day. */
    private boolean outOfPanel() {
        if (!page.isAttachedToWindow() || !panel.hasFocus()) return false;
        focusDay(day);
        return true;
    }

    /** A title on its day: its picture, what it is, when. */
    private View card(final CalendarData.Airing a, final boolean inPanel) {
        final LinearLayout r = new LinearLayout(hub);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(PlayHub.pill(CARD, 12));
        r.setClipToOutline(true);
        FrameLayout box = new FrameLayout(hub);
        ImageView img = new ImageView(hub);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        img.setBackgroundColor(0xFF22242A);
        box.addView(img, PlayHub.match());
        hub.art.into(img, a.wide(), Ui.dp(120));
        boolean seen = !a.show.film();
        if (seen) for (CalendarData.Ep e : a.eps) seen &= Seen.done(Seen.of(hub, e.id));
        if (seen) {
            TextView ok = Ui.text(hub, 10, Ui.bold, 0xFF34C759);
            ok.setText("\u2713");
            ok.setGravity(Gravity.CENTER);
            ok.setBackground(PlayHub.pill(0xCC000000, 9));
            FrameLayout.LayoutParams ol = new FrameLayout.LayoutParams(Ui.dp(18), Ui.dp(18), Gravity.BOTTOM | Gravity.START);
            ol.setMargins(Ui.dp(5), 0, 0, Ui.dp(5));
            box.addView(ok, ol);
        }
        r.addView(box, new LinearLayout.LayoutParams(Ui.dp(112), -1));
        LinearLayout words = new LinearLayout(hub);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView n = Ui.text(hub, 13, Ui.bold, PlayHub.INK);
        n.setText(a.show.name);
        n.setEllipsize(TextUtils.TruncateAt.END);
        words.addView(n, new LinearLayout.LayoutParams(-1, -2));
        TextView s = Ui.text(hub, 10.5f, Ui.regular, PlayHub.SOFT);
        s.setEllipsize(TextUtils.TruncateAt.END);
        if (a.show.film()) s.setText(R.string.cal_release);
        else {
            String more = a.eps.size() > 1 ? hub.getString(R.string.cal_episodes, a.eps.size()) : a.eps.get(0).title;
            s.setText(more.isEmpty() ? a.code() : a.code() + "  \u00B7  " + more);
        }
        words.addView(s, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout tags = new LinearLayout(hub);
        int tag = a.tag();
        if (tag != CalendarData.NONE) tags.addView(tag(hub.getString(tag == CalendarData.PREMIERE ? R.string.cal_premiere : tag == CalendarData.SEASON ? R.string.cal_new_season : R.string.cal_film), Tint.fill()), PlayHub.lp(-2, -2, 0, 0, 5, 0));
        // beside the month, the day's own line says when already
        if (!inPanel || tag == CalendarData.NONE) tags.addView(tag(when(a.day), 0x26FFFFFF));
        words.addView(tags, PlayHub.lp(-2, -2, 0, 4, 0, 0));
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(0, -2, 1);
        wl.setMargins(Ui.dp(11), 0, Ui.dp(10), 0);
        r.addView(words, wl);
        r.setContentDescription(a.show.name + ", " + s.getText() + ", " + when(a.day));
        r.setFocusable(true);
        r.setClickable(true);
        // Left from any of the day's titles: that day, not the nearest square
        int cell = inPanel ? index(a.day) : -1;
        if (cell >= 0 && cell < cells.size()) r.setNextFocusLeftId(cells.get(cell).getId());
        r.setOnClickListener(v -> open(a));
        r.setOnFocusChangeListener((v, has) -> {
            r.setBackground(PlayHub.pill(has ? 0xFF2A2C33 : CARD, 12));
            if (has) {
                GradientDrawable g = new GradientDrawable();
                g.setCornerRadius(Ui.dpf(12));
                g.setStroke(Ui.dp(2), PlayHub.ringColor(hub));
                r.setForeground(g);
            } else r.setForeground(null);
            if (!inPanel) return;
            if (has) hub.pageBack = toDay;
            else if (hub.pageBack == toDay) hub.pageBack = null;
            int i = index(day);
            // after both have heard: whether the list still has it
            r.post(() -> {
                if (i >= 0 && i < cells.size()) edge(cells.get(i), cells.get(i).isFocused(), shown[i]);
            });
        });
        return r;
    }

    private TextView tag(String s, int color) {
        TextView t = Ui.text(hub, 9, Ui.bold, PlayHub.INK);
        t.setText(s);
        t.setBackground(PlayHub.pill(color, 9));
        t.setPadding(Ui.dp(7), Ui.dp(1.5f), Ui.dp(7), Ui.dp(1.5f));
        return t;
    }

    private void open(CalendarData.Airing a) {
        try {
            org.json.JSONObject o = new org.json.JSONObject().put("id", a.show.id).put("type", a.show.type).put("name", a.show.name).put("poster", a.show.poster);
            if (!a.show.back.isEmpty()) o.put("background", a.show.back);
            hub.details(new Stremio.Preview(o, a.show.type));
        } catch (org.json.JSONException ignored) {
        }
    }

    // ---- Day by day ----------------------------------------------------------------------------

    private void mode(boolean agendaOn) {
        if (byDay == agendaOn) return;
        byDay = agendaOn;
        both.setVisibility(byDay ? View.GONE : View.VISIBLE);
        agenda.setVisibility(byDay ? View.VISIBLE : View.GONE);
        if (byDay) drawAgenda();
        pills();
    }

    /** What's ahead, a day under another, its titles two to a row. */
    private void drawAgenda() {
        agendaCol.removeAllViews();
        agenda.scrollTo(0, 0);
        int lastMonth = 0, rows = 0;
        for (Map.Entry<Integer, List<CalendarData.Airing>> x : days.tailMap(today).entrySet()) {
            int d = x.getKey();
            // what a remote goes through: the next couple of months' worth
            if (rows++ > 90) break;
            if (d / 100 != lastMonth) {
                TextView m = Ui.text(hub, 16, Ui.heavy, PlayHub.INK);
                m.setText(cap(new SimpleDateFormat(DateFormat.getBestDateTimePattern(lang, "MMMMyyyy"), lang).format(CalendarData.at(d).getTime())));
                agendaCol.addView(m, PlayHub.lp(-1, -2, 0, lastMonth == 0 ? 0 : 14, 0, 10));
                lastMonth = d / 100;
            }
            LinearLayout line = new LinearLayout(hub);
            line.setClipChildren(false);
            LinearLayout date = new LinearLayout(hub);
            date.setOrientation(LinearLayout.VERTICAL);
            date.setGravity(Gravity.CENTER_HORIZONTAL);
            TextView w = Ui.caps(hub, 8.5f, d == today ? Tint.main : PlayHub.FAINT, 0.12f);
            w.setText(new SimpleDateFormat("EEE", lang).format(CalendarData.at(d).getTime()).toUpperCase(lang));
            date.addView(w);
            TextView n = Ui.text(hub, 24, Ui.heavy, d == today ? Tint.main : PlayHub.INK);
            n.setText(String.valueOf(d % 100));
            date.addView(n);
            line.addView(date, new LinearLayout.LayoutParams(Ui.dp(54), -2));
            LinearLayout cards = new LinearLayout(hub);
            cards.setOrientation(LinearLayout.VERTICAL);
            cards.setClipChildren(false);
            List<CalendarData.Airing> l = x.getValue();
            for (int i = 0; i < l.size(); i += 2) {
                LinearLayout two = new LinearLayout(hub);
                two.setClipChildren(false);
                two.addView(card(l.get(i), false), new LinearLayout.LayoutParams(0, Ui.dp(68), 1));
                LinearLayout.LayoutParams second = new LinearLayout.LayoutParams(0, Ui.dp(68), 1);
                second.leftMargin = Ui.dp(10);
                two.addView(i + 1 < l.size() ? card(l.get(i + 1), false) : new View(hub), second);
                cards.addView(two, PlayHub.lp(-1, -2, 0, 0, 0, 8));
            }
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, -2, 1);
            cl.leftMargin = Ui.dp(14);
            line.addView(cards, cl);
            agendaCol.addView(line, PlayHub.lp(-1, -2, 0, 0, 0, 4));
        }
        if (rows > 0) return;
        TextView n = Ui.text(hub, 13, Ui.regular, PlayHub.SOFT);
        n.setSingleLine(false);
        n.setText(loading ? R.string.cal_reading : mineNone ? R.string.cal_empty : R.string.cal_none_ahead);
        agendaCol.addView(n, PlayHub.lp(-1, -2, 0, 20, 0, 0));
    }

    // ---- The keys above ------------------------------------------------------------------------

    private TextView key(String s, String say, Runnable go) {
        final TextView t = Ui.text(hub, 12, Ui.bold, PlayHub.INK);
        t.setText(s);
        if (say != null) t.setContentDescription(say);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(14), 0, Ui.dp(14), 0);
        t.setFocusable(true);
        t.setClickable(true);
        t.setOnClickListener(v -> go.run());
        t.setOnFocusChangeListener((v, has) -> pills());
        t.setLayoutParams(PlayHub.lp(-2, Ui.dp(30), 6, 0, 0, 0));
        return t;
    }

    private void pills() {
        if (agendaPill == null) return; // still being made
        for (int i = 0; i < top.getChildCount(); i++) {
            View v = top.getChildAt(i);
            if (!v.isFocusable()) continue;
            boolean on = v == monthPill && !byDay || v == agendaPill && byDay;
            v.setBackground(PlayHub.pill(v.isFocused() ? 0xFFFFFFFF : on ? Tint.fill() : 0x24FFFFFF, 15));
            ((TextView) v).setTextColor(v.isFocused() ? 0xFF111111 : PlayHub.INK);
            // the month's keys are the month's only; Today stays while it has focus
            if (v != monthPill && v != agendaPill) v.setVisibility(byDay || v == todayPill && day == today && month == CalendarData.month(today, 0) && !v.isFocused() ? View.GONE : View.VISIBLE);
        }
        title.setText(byDay ? hub.getString(R.string.menu_calendar) : title.getText());
        if (!byDay) title.setText(cap(new SimpleDateFormat(DateFormat.getBestDateTimePattern(lang, "MMMMyyyy"), lang).format(CalendarData.at(month).getTime())));
    }

    // ---- Words ---------------------------------------------------------------------------------

    private String dayName(int d) {
        return cap(new SimpleDateFormat(DateFormat.getBestDateTimePattern(lang, "EEEEMMMMd"), lang).format(CalendarData.at(d).getTime()));
    }

    private String cap(String s) {
        return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(lang) + s.substring(1);
    }

    private String when(int d) {
        int n = CalendarData.daysTo(d, today);
        if (n == 0) return hub.getString(R.string.sports_today);
        if (n == 1) return hub.getString(R.string.sports_tomorrow);
        if (n == -1) return hub.getString(R.string.cal_yesterday);
        return n > 0 ? hub.getString(R.string.cal_in_days, n) : hub.getString(R.string.cal_days_ago, -n);
    }
}
