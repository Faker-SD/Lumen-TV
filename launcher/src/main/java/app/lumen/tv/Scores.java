package app.lumen.tv;

import android.view.View;
import android.view.ViewGroup;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The scores brought up to date by themselves while Sports or a game's page is on the screen (the owner, 2026-12-26:
 * "que se refresquen como una página normal de deportes"). Every half minute only the competitions with a game on are
 * read again, and only the cards whose numbers changed are drawn again, inside the same card: what's in focus, the
 * scrolling and the picture previewing stay as they are. Nothing is asked with a player or another app over Lumen.
 */
final class Scores {
    /** Between readings while something is on; and of the whole day, for games added or taken off. */
    static final long LIVE_MS = 15_000, DAY_MS = 5 * 60_000L;
    /** The same with a picture previewing beside them, or on a small TV. */
    static final long CALM_MS = 30_000;
    /** How often a page looks whether something new is there: from memory, nothing asked. */
    private static final long LOOK_MS = 5_000;

    /** One reading at a time; when each day was last read here. */
    private static volatile boolean busy;
    private static final java.util.Map<Integer, Long> liveAt = new java.util.concurrent.ConcurrentHashMap<>(), dayAt = new java.util.concurrent.ConcurrentHashMap<>();

    private Scores() { }

    /** The pages on now, to be told something new is there. On the main thread. */
    private static final Set<Watch> on = new java.util.HashSet<>();

    /**
     * Every page showing scores looks now, not at its next turn: a reading came, or the page is in view again (it waited
     * up to five seconds for each: the owner, 2026-12-28).
     */
    static void wake() {
        for (Watch w : new ArrayList<>(on)) {
            w.page.removeCallbacks(w);
            w.page.post(w);
        }
    }

    /** A page's clock: it runs only while the page is what's on the screen. */
    abstract static class Watch implements Runnable, View.OnAttachStateChangeListener {
        private final View page;

        Watch(View page) {
            this.page = page;
            page.addOnAttachStateChangeListener(this);
            if (page.isAttachedToWindow()) onViewAttachedToWindow(page);
        }

        /** The day shown (0 today). */
        abstract int day();

        /** The competitions to read, or null for every one with a game on. */
        Set<String> only() {
            return null;
        }

        /** A game shown that the day's list may not have, or null. */
        Sports.Game also() {
            return null;
        }

        /** Whether the whole day may be read again too now (not while a picture previews: it could stutter). */
        abstract boolean whole();

        /** What's in memory compared with what's drawn; on the main thread, every few seconds. */
        abstract void look();

        @Override
        public void onViewAttachedToWindow(View v) {
            page.removeCallbacks(this);
            on.add(this);
            // the first look soon: back from a game, its card shows the score it has now
            page.postDelayed(this, 150);
        }

        @Override
        public void onViewDetachedFromWindow(View v) {
            on.remove(this);
            page.removeCallbacks(this);
        }

        @Override
        public void run() {
            page.removeCallbacks(this);
            // while the day is being read its scores come one competition after another
            page.postDelayed(this, Sports.reading(day()) ? 700 : LOOK_MS);
            if (!page.isShown() || page.getWindowVisibility() != View.VISIBLE) return;
            try {
                look();
                AddonEvents.warm(page.getContext());
                ask(day(), only(), also(), whole(), Perf.lowEnd(page.getContext()));
            } catch (RuntimeException e) {
                Trouble.caught("scores", e);
            }
        }
    }

    /** Reads what's due, behind the screen. */
    private static void ask(final int day, final Set<String> only, final Sports.Game also, final boolean whole, final boolean small) {
        if (busy || day > 0) return;
        final long now = System.currentTimeMillis();
        final boolean all = whole && due(Math.max(at(dayAt, day), Sports.readAt(day)), now, DAY_MS);
        final Set<String> on = Sports.leaguesOn(Sports.inMemory(day), only, now);
        if (Sports.on(also, now)) on.add(also.league);
        if (!all && (on.isEmpty() || !due(at(liveAt, day), now, whole && !small ? LIVE_MS : CALM_MS))) return;
        busy = true;
        liveAt.put(day, now);
        if (all) dayAt.put(day, now);
        final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        new SafeThread(() -> {
            try {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                if (all) {
                    Sports.forget(day);
                    Sports.day(day);
                } else {
                    // each competition's shown as it answers, the slowest holding none
                    Sports.read(on, day, also, whole && !small, some -> main.post(() -> {
                        Sports.keepNew(some);
                        wakeSoon(main);
                    }));
                }
            } finally {
                busy = false;
            }
        }, "scores").start();
    }

    private static final Runnable WAKE = Scores::wake;

    /** Those that come together drawn together. */
    private static void wakeSoon(android.os.Handler main) {
        main.removeCallbacksAndMessages(WAKE);
        main.postAtTime(WAKE, WAKE, android.os.SystemClock.uptimeMillis() + 60);
    }

    private static long at(java.util.Map<Integer, Long> m, int day) {
        Long t = m.get(day);
        return t == null ? 0 : t;
    }

    static Set<String> leagues(List<Sports.Game> games) {
        Set<String> out = new java.util.HashSet<>();
        for (Sports.Game g : games) out.add(g.league);
        return out;
    }

    /** Pure, for tests; a clock set back counts as due. */
    static boolean due(long last, long now, long every) {
        return now - last >= every || now < last;
    }

    /** A game's card on the screen: what it showed when drawn, and how it's drawn again. */
    static final class Card {
        interface Make {
            View make(Sports.Game g);
        }

        final Sports.Game g;
        final View at;
        private final Make make;
        private String drawn;
        /** Live, to come or over when the page was laid out: its place in the list. */
        final String state;

        Card(Sports.Game g, View at, Make make) {
            this(g, at, make, g.state);
        }

        /** {@code state}: as the page was laid out, the card itself drawn a moment later. */
        Card(Sports.Game g, View at, Make make, String state) {
            this.g = g;
            this.at = at;
            this.make = make;
            drawn = g.shows();
            this.state = state;
        }

        boolean old() {
            return !drawn.equals(g.shows());
        }

        /** Its inside made again and put in the same card, so focus never moves. */
        void draw() {
            drawn = g.shows();
            swap(inner(at), inner(make.make(g)));
        }
    }

    /** The cards whose numbers changed drawn again, one a frame or so: a day with many on never holds the screen. */
    static void redraw(View page, List<Card> cards) {
        int n = 0;
        for (final Card c : cards) {
            if (!c.old()) continue;
            page.postDelayed(() -> {
                if (c.at.isAttachedToWindow() && c.old()) c.draw();
            }, 40L * n++);
        }
    }

    /** The card itself inside its focus ring's frame. */
    static View inner(View v) {
        if (v.isFocusable() || !(v instanceof ViewGroup)) return v;
        ViewGroup g = (ViewGroup) v;
        for (int i = 0; i < g.getChildCount(); i++) {
            View f = inner(g.getChildAt(i));
            if (f.isFocusable()) return f;
        }
        return v;
    }

    /** What's inside [fresh] in place of what's inside [old]; [old] itself stays, with its focus and its clicks. */
    static void swap(View old, View fresh) {
        if (!(old instanceof ViewGroup) || !(fresh instanceof ViewGroup)) return;
        ViewGroup o = (ViewGroup) old, f = (ViewGroup) fresh;
        o.removeAllViews();
        while (f.getChildCount() > 0) {
            View c = f.getChildAt(0);
            ViewGroup.LayoutParams lp = c.getLayoutParams();
            f.removeViewAt(0);
            o.addView(c, lp);
        }
    }

    /** While a day is being read, how long between two layings out of its page. */
    static final long AGAIN_MS = 2_500;

    /** Each name's place in {@code names}, for sorting: looked up, not searched for. */
    static java.util.Map<String, Integer> places(List<String> names) {
        java.util.Map<String, Integer> m = new java.util.HashMap<>();
        for (int i = 0; i < names.size(); i++) if (!m.containsKey(names.get(i))) m.put(names.get(i), i);
        return m;
    }

    static int place(java.util.Map<String, Integer> places, String name) {
        Integer i = places.get(name);
        return i == null ? 9_999 : i;
    }

    /** What the owner chose of how Sports is laid out, as one text: come back to with another, it's drawn again. */
    static String choices(android.content.Context c) {
        android.content.SharedPreferences p = Prefs.of(c);
        StringBuilder s = new StringBuilder();
        for (String k : new String[]{SportsPage.ORDER, Sports.LEAGUE_ORDER, SportsBoard.SORT, SportsBoard.CARDS, Teams.TEAMS}) s.append(p.getString(k, "")).append('\u0001');
        for (String k : new String[]{SportsPage.OFF_LEAGUES, SportsPage.HIDDEN_SPORTS}) s.append(new java.util.TreeSet<>(p.getStringSet(k, new java.util.HashSet<>()))).append('\u0001');
        return s.append(p.getBoolean(SportsPage.TEAMS_ROW, false)).toString();
    }

    /** The card in focus: {its game's id, which of that game's cards}, or null. */
    static Object[] focused(View focus, List<Card> cards) {
        if (focus == null) return null;
        java.util.Map<String, Integer> n = new java.util.HashMap<>();
        for (Card c : cards) {
            Integer k = n.get(c.g.id);
            n.put(c.g.id, k == null ? 1 : k + 1);
            if (inner(c.at) == focus) return new Object[]{c.g.id, k == null ? 0 : k};
        }
        return null;
    }

    /** Back on that game after the page was drawn again; false when it's no longer there. */
    static boolean focus(Object[] was, List<Card> cards) {
        if (was == null) return false;
        Card hit = null;
        int k = 0;
        for (Card c : cards) if (c.g.id.equals(was[0]) && k++ <= (Integer) was[1]) hit = c;
        return hit != null && inner(hit.at).requestFocus();
    }

    /**
     * The games shown brought up to what's in memory: the same objects kept (a card, a preview, a page hold on to
     * them), new ones in, gone ones out. {@code moved[0]} is set when the page has to be laid out again (a game
     * begun, over, new or gone). Pure, for tests.
     */
    static List<Sports.Game> bring(List<Sports.Game> shown, List<Sports.Game> now, boolean[] moved) {
        java.util.Map<String, Sports.Game> had = new java.util.HashMap<>();
        for (Sports.Game g : shown) had.put(g.id, g);
        List<Sports.Game> out = new ArrayList<>(now.size());
        int same = 0;
        for (Sports.Game n : now) {
            Sports.Game g = had.get(n.id);
            if (g == null) {
                out.add(n);
                continue;
            }
            same++;
            if (g != n) {
                if (!g.state.equals(n.state)) moved[0] = true;
                g.take(n);
            }
            out.add(g);
        }
        if (same != shown.size() || same != now.size()) moved[0] = true;
        return out;
    }
}
