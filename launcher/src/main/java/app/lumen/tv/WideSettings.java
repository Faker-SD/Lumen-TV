package app.lumen.tv;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Settings for Live TV and Movies laid out as Vesper's: the whole screen, a list of pages at the
 * left (under small headings), and the page at the right in cards: a heading, then sections of
 * rows, each with what it does under its name and its control at the end (choices side by side,
 * a switch, a value or an arrow to another page).
 */
final class WideSettings {
    /** Fills a page: called with its id, it adds the page's rows. */
    interface Fill {
        void page(String id, WideSettings w);
    }

    interface Toggle {
        void set(boolean on);
    }

    /** Told each row a page has, in place of its being drawn: Settings' search reads the pages this way. */
    interface Reader {
        void row(String section, String tag, String title, String sub);
    }

    Reader reader;
    private String readSection = "";

    /** Every row of page {@code id}, told to {@link #reader}; nothing is drawn. */
    void read(String id) {
        readSection = "";
        safeFill(id);
    }

    private boolean told(String tag, String title, String sub) {
        if (reader == null) return false;
        reader.row(readSection, tag, title, sub == null ? "" : sub);
        return true;
    }

    /** The row {@code tag} in focus, wherever on the page it is: itself, or the first thing to press in it. */
    boolean focusOn(String tag) {
        View v = body.findViewWithTag(tag);
        if (v == null) v = body.findViewWithTag(tag + ":0");
        if (v == null) return false;
        if (v.isFocusable()) return v.requestFocus();
        ArrayList<View> in = new ArrayList<>();
        v.addFocusables(in, View.FOCUS_DOWN);
        return !in.isEmpty() && in.get(0).requestFocus();
    }

    interface Choice {
        void pick(int i);
    }

    private static final int CARD = 0xFF242428, PILL = 0xFF35353A, LINE = 0x14FFFFFF, SOFT = 0x99FFFFFF;

    private final Activity act;
    private final Fill fill;
    final FrameLayout view;
    private final LinearLayout nav, body;
    private final ScrollView scroll;
    private final List<View> navRows = new ArrayList<>();
    private final List<String> navIds = new ArrayList<>();
    private String shown = "";
    /** Rows go into this section's card (Vesper's overview); null: each row is a card of its own. */
    private LinearLayout card;
    private boolean grouped = true;
    private final Runnable showFocused = this::showFocusedNow;
    private String wantFocus;

    WideSettings(Activity a, String title, Fill f) {
        act = a;
        fill = f;
        view = new FrameLayout(a);
        // the same ground as the rest of Settings, not a warm one of its own (the owner, 2026-12-21: it looked like
        // another app)
        if (Scrim.solid) view.setBackgroundColor(0xFF000000);
        else view.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF101219, 0xFF08090D, 0xFF050506}));
        view.setClickable(true);
        LinearLayout two = new LinearLayout(a);
        two.setPadding(Ui.dp(28), Ui.dp(26), Ui.dp(28), 0);
        view.addView(two, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // the pages
        LinearLayout left = new LinearLayout(a);
        left.setOrientation(LinearLayout.VERTICAL);
        TextView t = Ui.text(a, 26, Ui.heavy, 0xFFFFFFFF);
        t.setText(title);
        left.addView(t);
        nav = new LinearLayout(a);
        nav.setOrientation(LinearLayout.VERTICAL);
        ScrollView ns = new ScrollView(a);
        ns.setVerticalScrollBarEnabled(false);
        ns.setClipToPadding(false);
        ns.setPadding(0, Ui.dp(6), 0, Ui.dp(24));
        ns.addView(nav);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        nl.topMargin = Ui.dp(14);
        left.addView(ns, nl);
        two.addView(left, new LinearLayout.LayoutParams(Ui.dp(196), ViewGroup.LayoutParams.MATCH_PARENT));
        leftCol = left;
        twoRow = two;
        // the page
        body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        scroll = new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setPadding(Ui.dp(4), Ui.dp(4), Ui.dp(4), Ui.dp(40));
        scroll.addView(body, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        bl.leftMargin = Ui.dp(26);
        two.addView(scroll, bl);
        // beside the page, for a page that shows how it will look (Movies → Look: the owner, 2026-12-05)
        side = new FrameLayout(a);
        side.setVisibility(View.GONE);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(Ui.dp(330), ViewGroup.LayoutParams.WRAP_CONTENT);
        sl.leftMargin = Ui.dp(22);
        sl.topMargin = Ui.dp(40);
        two.addView(side, sl);
    }

    private final FrameLayout side;
    private View leftCol;
    private LinearLayout twoRow;
    private boolean plain;

    /**
     * One page alone, in Settings' own list's place: no list of pages at the left, no title, no ground of its own
     * (the owner, 2026-12-21: Live TV and Movies should stay in Lumen's settings, as Sports does).
     */
    void plain() {
        plain = true;
        leftCol.setVisibility(View.GONE);
        view.setBackground(null);
        twoRow.setPadding(0, 0, 0, 0);
        ((LinearLayout.LayoutParams) scroll.getLayoutParams()).leftMargin = 0;
    }
    private View sideWanted;

    /** A view beside this page, kept still while the page scrolls (a preview of what it changes). */
    void side(View v) {
        sideWanted = v;
    }

    private void applySide() {
        side.removeAllViews();
        // alone in Settings' list: Settings' own preview is beside it already
        if (sideWanted == null || plain) {
            side.setVisibility(View.GONE);
            return;
        }
        side.addView(sideWanted, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        side.setVisibility(View.VISIBLE);
    }

    // ---- the pages at the left -------------------------------------------------------------------

    void navHeading(String name) {
        TextView h = Ui.text(act, 10.5f, Ui.medium, SOFT);
        h.setText(name);
        h.setPadding(Ui.dp(10), Ui.dp(14), 0, Ui.dp(4));
        nav.addView(h);
    }

    void navItem(final String id, int icon, String name) {
        final LinearLayout r = new LinearLayout(act);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Ui.dp(10), Ui.dp(7), Ui.dp(10), Ui.dp(7));
        ImageView i = new ImageView(act);
        i.setImageResource(icon);
        i.setColorFilter(0xE6FFFFFF);
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(Ui.dp(16), Ui.dp(16));
        il.rightMargin = Ui.dp(10);
        r.addView(i, il);
        TextView n = Ui.text(act, 13, Ui.medium, 0xFFFFFFFF);
        n.setText(name);
        n.setSingleLine(true);
        r.addView(n);
        r.setFocusable(true);
        r.setClickable(true);
        r.setOnClickListener(v -> {
            show(id);
            focusBody();
        });
        r.setOnFocusChangeListener((v, has) -> {
            // a page opens on OK only, not by moving over it: going down the list landed on pages not meant (the
            // owner, 2026-12-14)
            paintNav();
        });
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        l.topMargin = Ui.dp(2);
        nav.addView(r, l);
        navRows.add(r);
        navIds.add(id);
    }

    private void showFocusedNow() {
        View f = act.getCurrentFocus();
        int i = navRows.indexOf(f);
        if (i >= 0 && !navIds.get(i).equals(shown)) show(navIds.get(i));
    }

    private void paintNav() {
        for (int i = 0; i < navRows.size(); i++) {
            View r = navRows.get(i);
            boolean on = navIds.get(i).equals(shown), focus = r.hasFocus();
            r.setBackground(focus ? box(0x40FFFFFF, 10) : on ? box(0x24FFFFFF, 10) : null);
        }
    }

    // ---- the page --------------------------------------------------------------------------------

    /** Shows page {@code id}, built afresh. */
    void show(String id) {
        shown = id;
        body.removeAllViews();
        card = null;
        grouped = true;
        sideWanted = null;
        safeFill(id);
        applySide();
        paintNav();
        scroll.scrollTo(0, 0);
    }

    /** Told after the page is built again (a value changed): Settings' preview beside it follows. */
    Runnable changed;

    /** The same page built again (a value changed), the row in focus kept. */
    void refresh() {
        View f = act.getCurrentFocus();
        wantFocus = f != null && isIn(f, body) && f.getTag() instanceof String ? (String) f.getTag() : null;
        final int y = scroll.getScrollY();
        body.removeAllViews();
        card = null;
        grouped = true;
        sideWanted = null;
        safeFill(shown);
        applySide();
        if (changed != null) changed.run();
        scroll.post(() -> scroll.scrollTo(0, y));
        if (wantFocus != null) {
            View v = body.findViewWithTag(wantFocus);
            if (v != null) v.requestFocus();
        }
    }

    /** A page built; a row that fails is noted (Problem reports) rather than leaving the page blank. */
    private void safeFill(String id) {
        try {
            fill.page(id, this);
        } catch (RuntimeException e) {
            Trouble.caught("settings page " + id, e);
        }
    }

    /** Pages with nothing to change go from the list at the left (and their heading, when it's left alone). */
    void prune() {
        String was = shown;
        for (int i = navIds.size() - 1; i >= 0; i--) {
            body.removeAllViews();
            card = null;
            grouped = true;
            safeFill(navIds.get(i));
            ArrayList<View> f = new ArrayList<>();
            body.addFocusables(f, View.FOCUS_DOWN);
            if (f.isEmpty()) {
                nav.removeView(navRows.get(i));
                navRows.remove(i);
                navIds.remove(i);
            }
        }
        // a heading with no pages under it
        for (int i = nav.getChildCount() - 1; i >= 0; i--) {
            View v = nav.getChildAt(i);
            if (navRows.contains(v)) continue;
            View next = i + 1 < nav.getChildCount() ? nav.getChildAt(i + 1) : null;
            if (next == null || !navRows.contains(next)) nav.removeView(v);
        }
        body.removeAllViews();
        shown = was;
    }

    String shown() {
        return shown;
    }

    void focusNav() {
        int i = navIds.indexOf(shown);
        if (i >= 0) navRows.get(i).requestFocus();
        else if (!navRows.isEmpty()) navRows.get(0).requestFocus();
    }

    void focusBody() {
        ArrayList<View> all = new ArrayList<>();
        body.addFocusables(all, View.FOCUS_DOWN);
        if (!all.isEmpty()) all.get(0).requestFocus();
    }

    /** Back: from the page to its name at the left; from there, out (false). */
    boolean back() {
        if (plain) return false;
        View f = act.getCurrentFocus();
        if (f != null && isIn(f, body)) {
            focusNav();
            return true;
        }
        return false;
    }

    private static boolean isIn(View v, View parent) {
        for (View p = v; p != null; p = p.getParent() instanceof View ? (View) p.getParent() : null) if (p == parent) return true;
        return false;
    }

    /** Each row a card of its own from here on (the Look page's way), not one card per section. */
    void singleCards() {
        if (reader != null) return;
        grouped = false;
        card = null;
    }

    void heading(String title, String sub) {
        if (reader != null) return;
        TextView t = Ui.text(act, 21, Ui.bold, 0xFFFFFFFF);
        t.setText(title);
        body.addView(t);
        if (sub != null && !sub.isEmpty()) {
            TextView s = Ui.text(act, 12, Ui.regular, SOFT);
            s.setText(sub);
            s.setSingleLine(false);
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            l.topMargin = Ui.dp(4);
            body.addView(s, l);
        }
    }

    void section(String name) {
        if (reader != null) {
            readSection = name;
            return;
        }
        TextView h = Ui.text(act, 13, Ui.medium, 0xCCFFFFFF);
        h.setText(name);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        l.topMargin = Ui.dp(18);
        l.bottomMargin = Ui.dp(8);
        body.addView(h, l);
        card = null;
    }

    /** The card a new row goes in: this section's (one for all its rows), or a card of its own. */
    private LinearLayout holder() {
        if (grouped && card != null) {
            View line = new View(act);
            line.setBackgroundColor(LINE);
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(1)));
            l.leftMargin = Ui.dp(14);
            card.addView(line, l);
            return card;
        }
        LinearLayout c = new LinearLayout(act);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(box(CARD, 12));
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        l.topMargin = grouped || body.getChildCount() == 0 ? 0 : Ui.dp(7);
        body.addView(c, l);
        if (grouped) card = c;
        return c;
    }

    /** A row: its icon (or none), its name and what it does, then {@code end}. */
    private LinearLayout row(String tag, int icon, String title, String sub, View end, boolean focusable) {
        final LinearLayout r = new LinearLayout(act);
        r.setTag(tag);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(Ui.dp(50));
        r.setPadding(Ui.dp(14), Ui.dp(9), Ui.dp(14), Ui.dp(9));
        if (icon != 0) {
            ImageView i = new ImageView(act);
            i.setImageResource(icon);
            i.setColorFilter(0xCCFFFFFF);
            LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(Ui.dp(17), Ui.dp(17));
            il.rightMargin = Ui.dp(13);
            r.addView(i, il);
        }
        LinearLayout words = new LinearLayout(act);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView n = Ui.text(act, 13.5f, Ui.medium, 0xFFFFFFFF);
        n.setText(title);
        n.setEllipsize(TextUtils.TruncateAt.END);
        words.addView(n);
        words.setMinimumWidth(Ui.dp(180));
        if (sub != null && !sub.isEmpty()) {
            TextView s = Ui.text(act, 11, Ui.regular, SOFT);
            s.setText(sub);
            s.setSingleLine(false);
            s.setMaxLines(2);
            s.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sl.topMargin = Ui.dp(2);
            words.addView(s, sl);
        }
        r.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (end != null) {
            ViewGroup.LayoutParams own = end.getLayoutParams();
            LinearLayout.LayoutParams el = own != null ? new LinearLayout.LayoutParams(own.width, own.height)
                    : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            el.leftMargin = Ui.dp(12);
            r.addView(end, el);
        }
        if (focusable) {
            r.setFocusable(true);
            r.setClickable(true);
            r.setOnFocusChangeListener((v, has) -> r.setBackground(has ? box(0x2EFFFFFF, 12) : null));
        }
        holder().addView(r, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return r;
    }

    private ImageView chevron() {
        ImageView c = new ImageView(act);
        c.setImageResource(R.drawable.mi_chevron_right);
        c.setColorFilter(SOFT);
        c.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(18), Ui.dp(18)));
        return c;
    }

    /** A row that opens another page (or does something else that leads on): an arrow at its end. */
    void link(String tag, int icon, String title, String sub, Runnable go) {
        if (told(tag, title, sub)) return;
        LinearLayout r = row(tag, icon, title, sub, chevron(), true);
        r.setOnClickListener(v -> go.run());
    }

    /** A row that does something on OK, its value said at the end. */
    void action(String tag, int icon, String title, String sub, String value, Runnable run) {
        if (told(tag, title, sub)) return;
        View end;
        if (value != null && !value.isEmpty()) {
            TextView v = Ui.text(act, 12, Ui.medium, 0xCCFFFFFF);
            v.setText(value);
            v.setSingleLine(true);
            v.setEllipsize(TextUtils.TruncateAt.END);
            v.setMaxWidth(Ui.dp(220));
            end = v;
        } else end = chevron();
        LinearLayout r = row(tag, icon, title, sub, end, true);
        r.setOnClickListener(v -> run.run());
    }

    /**
     * An add-on (the owner, 2026-12-20): its picture, name and what it gives; at its end a switch of its own, reached
     * with right, that turns it on or off in its place; OK on the row opens its menu (move, update, remove).
     */
    void addon(String tag, Posters art, String picture, String title, String sub, final boolean on, final Toggle t, Runnable menu) {
        if (told(tag, title, sub)) return;
        final View sw = new View(act);
        sw.setBackground(switchLook(on));
        sw.setTag(tag + ":on");
        sw.setFocusable(true);
        sw.setClickable(true);
        LinearLayout.LayoutParams swl = new LinearLayout.LayoutParams(Ui.dp(44), Ui.dp(24));
        sw.setLayoutParams(swl);
        FrameLayout hold = new FrameLayout(act);
        hold.setPadding(Ui.dp(6), Ui.dp(6), Ui.dp(6), Ui.dp(6));
        hold.addView(sw);
        hold.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(56), Ui.dp(36)));
        sw.setOnFocusChangeListener((v, has) -> hold.setBackground(has ? box(0x55FFFFFF, 14) : null));
        sw.setOnClickListener(v -> {
            t.set(!on);
            // the page made again keeps the focus on this switch (its tag)
            refresh();
        });
        LinearLayout r = row(tag, 0, title, sub, hold, true);
        if (picture != null && !picture.isEmpty()) {
            ImageView i = new ImageView(act);
            i.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(Ui.dp(40), Ui.dp(40));
            il.rightMargin = Ui.dp(13);
            r.addView(i, 0, il);
            art.into(i, picture, Ui.dp(40));
        } else {
            ImageView i = new ImageView(act);
            i.setImageResource(R.drawable.mi_extension);
            i.setColorFilter(0xCCFFFFFF);
            LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(Ui.dp(40), Ui.dp(22));
            il.rightMargin = Ui.dp(13);
            r.addView(i, 0, il);
        }
        if (!on) r.setAlpha(0.6f);
        r.setOnClickListener(v -> menu.run());
    }

    /** A switch, as Vesper's: white with the dot at the right when on. OK flips it. */
    void toggle(String tag, String title, String sub, final boolean on, final Toggle t) {
        if (told(tag, title, sub)) return;
        View sw = new View(act);
        sw.setBackground(switchLook(on));
        sw.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(40), Ui.dp(22)));
        LinearLayout r = row(tag, 0, title, sub, sw, true);
        r.setOnClickListener(v -> {
            t.set(!on);
            refresh();
        });
    }

    static android.graphics.drawable.Drawable switchLook(boolean on) {
        GradientDrawable track = new GradientDrawable();
        track.setCornerRadius(Ui.dpf(11));
        track.setColor(on ? Tint.fill() : 0xFF3A3A3F);
        GradientDrawable knob = new GradientDrawable();
        knob.setShape(GradientDrawable.OVAL);
        knob.setColor(on ? 0xFFFFFFFF : 0xFF8A8A90);
        android.graphics.drawable.LayerDrawable l = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{track, knob});
        int pad = Ui.dp(3), size = Ui.dp(16);
        if (on) l.setLayerInset(1, Ui.dp(40) - pad - size, pad, pad, pad);
        else l.setLayerInset(1, pad, pad, Ui.dp(40) - pad - size, pad);
        return l;
    }

    /** Choices side by side at the row's end (Small · Medium · Large): the chosen one white. */
    /**
     * Choices as pictures, each a small drawing of what it gives (Movies' views: the owner, 2026-12-05), its name
     * under it, a tick on the one chosen.
     */
    void pictures(final String tag, String title, String sub, String[] labels, View[] drawings, int chosen, final Choice c) {
        if (told(tag, title, sub)) return;
        LinearLayout box = holder();
        LinearLayout in = new LinearLayout(act);
        in.setOrientation(LinearLayout.VERTICAL);
        in.setPadding(Ui.dp(14), Ui.dp(10), Ui.dp(14), Ui.dp(12));
        TextView t = Ui.text(act, 13.5f, Ui.medium, 0xFFFFFFFF);
        t.setText(title);
        in.addView(t);
        if (sub != null && !sub.isEmpty()) {
            TextView st = Ui.text(act, 11, Ui.regular, SOFT);
            st.setText(sub);
            in.addView(st);
        }
        LinearLayout cards = new LinearLayout(act);
        for (int i = 0; i < labels.length; i++) {
            final int k = i;
            final boolean on = i == chosen;
            final LinearLayout card = new LinearLayout(act);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER_HORIZONTAL);
            card.setPadding(Ui.dp(8), Ui.dp(8), Ui.dp(8), Ui.dp(6));
            card.setTag(tag + ":" + i);
            GradientDrawable bg = box(0xFF1A1A1E, 12);
            if (on) bg.setStroke(Ui.dp(2), 0xFF5CC8FF);
            card.setBackground(bg);
            card.addView(drawings[i], new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(62)));
            TextView n = Ui.text(act, 11.5f, on ? Ui.bold : Ui.medium, 0xFFFFFFFF);
            n.setText((on ? "✓ " : "") + labels[i]);
            LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            nl.topMargin = Ui.dp(6);
            card.addView(n, nl);
            card.setFocusable(true);
            card.setClickable(true);
            card.setOnClickListener(v -> {
                c.pick(k);
                refresh();
            });
            card.setOnFocusChangeListener((v, has) -> {
                GradientDrawable g = box(has ? 0xFF33333A : 0xFF1A1A1E, 12);
                g.setStroke(Ui.dp(2), has ? Tint.main : on ? 0xFF5CC8FF : 0x00000000);
                card.setBackground(g);
            });
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            cl.leftMargin = i == 0 ? 0 : Ui.dp(8);
            cards.addView(card, cl);
        }
        LinearLayout.LayoutParams ccl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ccl.topMargin = Ui.dp(10);
        in.addView(cards, ccl);
        box.addView(in);
    }

    void choices(final String tag, String title, String sub, String[] labels, int chosen, final Choice c) {
        if (told(tag, title, sub)) return;
        LinearLayout pills = new LinearLayout(act);
        pills.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < labels.length; i++) {
            final int k = i;
            final boolean on = i == chosen;
            final TextView p = Ui.text(act, 11.5f, Ui.medium, 0xFFFFFFFF);
            p.setText(labels[i]);
            p.setSingleLine(true);
            p.setPadding(Ui.dp(11), Ui.dp(6), Ui.dp(11), Ui.dp(6));
            p.setBackground(box(on ? Tint.fill() : PILL, 999));
            p.setTag(tag + ":" + i);
            p.setFocusable(true);
            p.setClickable(true);
            p.setOnClickListener(v -> {
                c.pick(k);
                refresh();
            });
            p.setOnFocusChangeListener((v, has) -> {
                GradientDrawable g = box(on ? Tint.fill() : has ? 0xFF5A5A62 : PILL, 999);
                if (has) g.setStroke(Ui.dp(2), 0xFFFFFFFF);
                p.setBackground(g);
            });
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            l.leftMargin = i == 0 ? 0 : Ui.dp(6);
            pills.addView(p, l);
        }
        int chars = 0;
        for (String l : labels) chars += l.length();
        if (labels.length > 4 || chars > 22) {
            // many or long choices: under the words, wrapping onto more lines (beside them, they left
            // the row's name no room, and it showed blank)
            PlayerPanels.FlowRow flow = new PlayerPanels.FlowRow(act);
            List<View> kids = new ArrayList<>();
            for (int i = 0; i < pills.getChildCount(); i++) kids.add(pills.getChildAt(i));
            pills.removeAllViews();
            for (View k : kids) flow.addView(k);
            LinearLayout r = row(tag, 0, title, sub, null, false);
            LinearLayout words = (LinearLayout) r.getChildAt(0);
            LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            fl.topMargin = Ui.dp(8);
            words.addView(flow, fl);
            return;
        }
        row(tag, 0, title, sub, pills, false);
    }

    /** A pill to press at the row's end ("Review", "Clean up"), its value said before it. */
    void button(String tag, String title, String sub, String value, String label, Runnable run) {
        if (told(tag, title, sub)) return;
        LinearLayout end = new LinearLayout(act);
        end.setGravity(Gravity.CENTER_VERTICAL);
        if (value != null && !value.isEmpty()) {
            TextView v = Ui.text(act, 11.5f, Ui.medium, SOFT);
            v.setText(value);
            v.setSingleLine(true);
            v.setEllipsize(TextUtils.TruncateAt.END);
            v.setMaxWidth(Ui.dp(200));
            LinearLayout.LayoutParams vl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            vl.rightMargin = Ui.dp(10);
            end.addView(v, vl);
        }
        end.addView(pill(tag, label, run));
        row(tag + ":row", 0, title, sub, end, false);
    }

    /** Pills in a line of their own, under the cards ("Add a source", "Add with your phone"). */
    void buttons(String tag, String[] labels, Runnable[] runs) {
        if (reader != null) {
            for (int i = 0; i < labels.length; i++) told(tag + ":" + i, labels[i], "");
            return;
        }
        LinearLayout l = new LinearLayout(act);
        for (int i = 0; i < labels.length; i++) {
            LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pl.rightMargin = Ui.dp(8);
            l.addView(pill(tag + ":" + i, labels[i], runs[i]), pl);
        }
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ll.topMargin = Ui.dp(10);
        body.addView(l, ll);
        card = null;
    }

    /** − value + at the row's end. */
    void stepper(String tag, String title, String sub, String value, Runnable minus, Runnable plus) {
        if (told(tag, title, sub)) return;
        LinearLayout end = new LinearLayout(act);
        end.setGravity(Gravity.CENTER_VERTICAL);
        end.setBackground(box(PILL, 10));
        end.addView(pill(tag + ":-", "−", () -> {
            minus.run();
            refresh();
        }));
        TextView v = Ui.text(act, 12, Ui.medium, 0xFFFFFFFF);
        v.setText(value);
        v.setGravity(Gravity.CENTER);
        end.addView(v, new LinearLayout.LayoutParams(Ui.dp(84), ViewGroup.LayoutParams.WRAP_CONTENT));
        end.addView(pill(tag + ":+", "+", () -> {
            plus.run();
            refresh();
        }));
        row(tag, 0, title, sub, end, false);
    }

    interface Ordered {
        void saved(List<String> ids);
    }

    /**
     * A list to put in order, as the apps' Move: OK on a row picks it up (edged in the accent), Up and
     * Down carry it, OK leaves it there; the order is saved at each step.
     */
    void orderList(final String tag, final List<String[]> items, final Ordered saved) {
        if (reader != null) return;
        final LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        body.addView(box, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card = null;
        final View[] moving = {null};
        for (final String[] it : items) {
            final LinearLayout r = new LinearLayout(act);
            r.setTag(tag + ":" + it[0]);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(Ui.dp(14), Ui.dp(9), Ui.dp(14), Ui.dp(9));
            r.setBackground(box(CARD, 12));
            TextView n = Ui.text(act, 13.5f, Ui.medium, 0xFFFFFFFF);
            n.setText(it[1]);
            r.addView(n, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (it.length > 2 && it[2] != null) {
                TextView sub = Ui.text(act, 11, Ui.regular, SOFT);
                sub.setText(it[2]);
                r.addView(sub);
            }
            r.setFocusable(true);
            r.setClickable(true);
            r.setOnFocusChangeListener((v, has) -> paintOrder(r, has, moving[0] == r));
            r.setOnClickListener(v -> {
                moving[0] = moving[0] == r ? null : r;
                paintOrder(r, true, moving[0] == r);
                if (moving[0] == null) save(box, tag, saved);
            });
            r.setOnKeyListener((v, code, e) -> {
                if (moving[0] != r) return false;
                if (code != android.view.KeyEvent.KEYCODE_DPAD_UP && code != android.view.KeyEvent.KEYCODE_DPAD_DOWN) {
                    return code == android.view.KeyEvent.KEYCODE_DPAD_LEFT || code == android.view.KeyEvent.KEYCODE_DPAD_RIGHT;
                }
                if (e.getAction() != android.view.KeyEvent.ACTION_DOWN) return true;
                int i = box.indexOfChild(r), to = code == android.view.KeyEvent.KEYCODE_DPAD_UP ? i - 1 : i + 1;
                if (to < 0 || to >= box.getChildCount()) return true;
                ViewGroup.LayoutParams lp = r.getLayoutParams();
                box.removeView(r);
                box.addView(r, to, lp);
                r.requestFocus();
                save(box, tag, saved);
                return true;
            });
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            l.topMargin = box.getChildCount() == 0 ? 0 : Ui.dp(6);
            box.addView(r, l);
        }
    }

    private static void paintOrder(View r, boolean focus, boolean moving) {
        GradientDrawable g = box(moving ? 0xFF2C3346 : focus ? 0xFF35353C : CARD, 12);
        if (moving) g.setStroke(Ui.dp(2), Tint.main);
        else if (focus) g.setStroke(Ui.dp(2), 0xFFFFFFFF);
        r.setBackground(g);
        r.animate().scaleX(moving ? 1.02f : 1f).scaleY(moving ? 1.02f : 1f).setDuration(100).start();
    }

    private static void save(LinearLayout box, String tag, Ordered saved) {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < box.getChildCount(); i++) {
            Object t = box.getChildAt(i).getTag();
            if (t instanceof String) ids.add(((String) t).substring(tag.length() + 1));
        }
        saved.saved(ids);
    }

    /** A line of small print under the cards. */
    void note(String text) {
        if (reader != null) return;
        TextView t = Ui.text(act, 11, Ui.regular, SOFT);
        t.setText(text);
        t.setSingleLine(false);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        l.topMargin = Ui.dp(10);
        body.addView(t, l);
        card = null;
    }

    private TextView pill(String tag, String label, final Runnable run) {
        final TextView p = Ui.text(act, 12, Ui.semibold, 0xFFFFFFFF);
        p.setText(label);
        p.setSingleLine(true);
        p.setGravity(Gravity.CENTER);
        p.setMinWidth(Ui.dp(34));
        p.setPadding(Ui.dp(14), Ui.dp(7), Ui.dp(14), Ui.dp(7));
        p.setBackground(box(PILL, 999));
        p.setTag(tag);
        p.setFocusable(true);
        p.setClickable(true);
        p.setOnClickListener(v -> run.run());
        p.setOnFocusChangeListener((v, has) -> {
            p.setBackground(box(has ? 0xFFFFFFFF : PILL, 999));
            p.setTextColor(has ? 0xFF111111 : 0xFFFFFFFF);
        });
        return p;
    }

    /** Colours to choose from at the row's end (the accent): the chosen one ringed. */
    void dots(final String tag, String title, String sub, int[] colors, int chosen, final Choice c) {
        if (told(tag, title, sub)) return;
        LinearLayout row = new LinearLayout(act);
        row.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < colors.length; i++) {
            final int k = i;
            final View d = new View(act);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(colors[i]);
            if (i == chosen) g.setStroke(Ui.dp(3), colors[i] == 0xFFFFFFFF ? Tint.main : 0xFFFFFFFF);
            d.setBackground(g);
            d.setTag(tag + ":" + i);
            d.setFocusable(true);
            d.setClickable(true);
            d.setOnClickListener(v -> {
                c.pick(k);
                refresh();
            });
            d.setOnFocusChangeListener((v, has) -> v.animate().scaleX(has ? 1.25f : 1f).scaleY(has ? 1.25f : 1f).setDuration(100).start());
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(Ui.dp(22), Ui.dp(22));
            l.leftMargin = i == 0 ? 0 : Ui.dp(8);
            row.addView(d, l);
        }
        row(tag, 0, title, sub, row, false);
    }

    private static GradientDrawable box(int color, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(Ui.dpf(r));
        return g;
    }
}
