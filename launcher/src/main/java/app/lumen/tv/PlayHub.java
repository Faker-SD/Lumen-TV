package app.lumen.tv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Play: add-ons and live TV in one full screen, opened from its tile on home.
 * <ul>
 * <li><b>Discover</b>: the catalogs of your add-ons, a row each (Cinemeta's popular films and series to begin with).</li>
 * <li><b>Search</b>: every add-on catalog that takes a search.</li>
 * <li><b>Live TV</b>: your M3U lists, by group, with favourites; Up and Down change channel while one plays.</li>
 * <li><b>Add-ons</b>: install Stremio / Nuvio add-ons by address (typed, or sent from a phone), M3U lists, the player.</li>
 * </ul>
 * A title opens its details (seasons and episodes for a series), then the sources every add-on
 * found for it. Links play here or in another player; torrents go to Stremio or a torrent app.
 */
final class PlayHub extends android.content.ContextWrapper {
    /** Where the panel lives: home itself, or {@link PlayScreen} for the Play tile. */
    interface Host {
        /** All apps (or Back past the first page): the panel goes away. */
        void close();

        /** Home's Settings, on one of its pages (Movies' own, from Movies' menu). */
        default void settings(String page) {
        }

        /** Movies covers the whole screen, opaque: what's under it (home's drifting photograph) can stop drawing. */
        default void opaque(boolean on) {
        }
    }

    // ---- Movies' own menu: Left at the edge, as Vesper's (Home, Search, Library, Settings) ---------

    private LinearLayout menu;
    private final List<View> menuRows = new ArrayList<>();
    private View calendarRow, sagasRow;

    /**
     * The menu, made once; home places it over the left of the screen. As Nuvio's (owner, 2026-12-01): a glass
     * panel, the profile up top, then Home, Discover, Search, Library and Settings with their names, the one in
     * focus on a blue pill.
     */
    View menuView() {
        if (menu != null) return menu;
        menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout pillBox = new LinearLayout(this);
        pillBox.setOrientation(LinearLayout.VERTICAL);
        pillBox.setPadding(Ui.dp(10), Ui.dp(16), Ui.dp(10), Ui.dp(16));
        // black glass (owner, 2026-12-01)
        GradientDrawable glass = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xEB0B0C10, 0xEB050506});
        glass.setCornerRadius(Ui.dpf(28));
        glass.setStroke(Ui.dp(1), 0x26FFFFFF);
        pillBox.setBackground(glass);
        // as tall as what's in it, in the middle of the side (the owner, 2026-12-05)
        menu.addView(pillBox, lp(Ui.dp(200), -2, 18, 40, 0, 40));
        // the profile: its colour and first letter, its name; drawn again each time the menu opens, so a profile
        // changed by the account (its name, its picture) shows (the owner, 2026-12-22: "Me" with an M)
        LinearLayout who = new LinearLayout(this);
        who.setGravity(Gravity.CENTER_VERTICAL);
        whoBox = who;
        drawWho();
        pillBox.addView(who, lp(-1, -2, 8, 0, 0, 18));
        final LinearLayout menuInner = pillBox;
        // no Home here: Movies is home already (the owner, 2026-12-14)
        menuInner.addView(menuRow(R.drawable.ic_search, R.string.menu_search, () -> {
            closeMenu();
            push(search());
        }));
        menuInner.addView(menuRow(R.drawable.ic_library, R.string.menu_library, () -> {
            closeMenu();
            push(new LibraryPage(this).view());
        }));
        // your series' coming episodes, by day (the owner, 2027-01-01); a kids' profile keeps no list, so has none
        calendarRow = menuRow(R.drawable.ic_calendar, R.string.menu_calendar, () -> {
            closeMenu();
            push(new CalendarPage(this).view());
        });
        menuInner.addView(calendarRow);
        // every saga and anime in order (the owner, 2027-01-01: a key of its own; the row is for who wants it)
        sagasRow = menuRow(R.drawable.ic_sagas, R.string.sagas, () -> {
            closeMenu();
            push(new SagasPage(this).view());
        });
        menuInner.addView(sagasRow);
        menuInner.addView(menuRow(R.drawable.ic_settings, R.string.menu_settings, () -> {
            // after the key that pressed it is done, focus back in Movies first (opened in the middle of it, with
            // focus nowhere, Settings came up half drawn over Movies: the owner, 2026-12-05)
            leaveMenu();
            content.post(() -> host.settings("movies"));
        }));
        menu.setVisibility(View.GONE);
        return menu;
    }

    private View menuRow(int icon, int label, Runnable click) {
        final LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Ui.dp(14), 0, Ui.dp(14), 0);
        final ImageView ic = new ImageView(this);
        ic.setImageResource(icon);
        ic.setColorFilter(INK);
        r.addView(ic, new LinearLayout.LayoutParams(Ui.dp(18), Ui.dp(18)));
        final TextView t = Ui.text(this, 13, Ui.semibold, INK);
        t.setText(label);
        r.addView(t, lp(-2, -2, 12, 0, 0, 0));
        r.setContentDescription(getString(label));
        r.setFocusable(true);
        r.setClickable(true);
        r.setOnClickListener(v -> click.run());
        // in focus: a see-through pill, the icon and name in the outline's colour (a solid one hid it all)
        r.setOnFocusChangeListener((v, has) -> {
            r.setBackground(has ? pill(0x29FFFFFF, 26) : null);
            ic.setColorFilter(has ? ringColor(this) : INK);
            t.setTextColor(has ? ringColor(this) : INK);
        });
        r.setLayoutParams(lp(-1, Ui.dp(42), 0, 3, 0, 3));
        menuRows.add(r);
        return r;
    }

    /**
     * Discover, as Nuvio's: a kind (Movies, Series) and one of the add-ons' catalogs to choose, its titles in
     * rows of posters below.
     */
    private View browse() {
        final ScrollView sv = scroller();
        final LinearLayout col = column(sv);
        heading(col, getString(R.string.menu_discover), null);
        fillBrowse(col);
        sv.post(() -> {
            View f = firstFocusable(col);
            if (f != null) f.requestFocus();
        });
        return sv;
    }

    /** Discover's kind, catalogs and titles, into {@code col} (Search has them under its box, before typing). */
    /**
     * Before anything is typed: a menu each for kind, service, genre, holiday and year, as the PC's, and the titles
     * that are all of them under it, more as you go down (the owner, 2026-12-26: a long line of genres, and once one
     * was chosen the line couldn't be gone back to).
     */
    private void fillBrowse(final LinearLayout col) {
        final Context app = getApplicationContext();
        // TMDB answers every menu; without a key (or on a kids' profile) the add-ons' own lists do, with no services
        final boolean all = Tmdb.on(app) && !Profiles.kids(app);
        // the first film catalog and the first series one, those with genres first
        Object[] mv = null, sr = null;
        for (int pass = 0; pass < 2; pass++) {
            for (Stremio.Addon a : Stremio.installed(app)) {
                for (Stremio.Catalog k : a.catalogs) {
                    if (!k.browsable() || pass == 0 && k.genres.isEmpty()) continue;
                    if (mv == null && k.type.equals("movie")) mv = new Object[]{a, k};
                    if (sr == null && k.type.equals("series")) sr = new Object[]{a, k};
                }
            }
        }
        final Object[] films = mv, shows = sr;
        final List<String> genres = new ArrayList<>();
        if (all) {
            for (Picks.Genre g : Picks.GENRES) genres.add(g.id);
            genres.add(FilmFilter.ANIME);
        } else {
            if (films != null) genres.addAll(((Stremio.Catalog) films[1]).genres);
            if (shows != null) for (String g : ((Stremio.Catalog) shows[1]).genres) if (!genres.contains(g)) genres.add(g);
        }
        final List<String> services = new ArrayList<>();
        if (all) for (Object[] x : FilmFilter.SERVICES) services.add((String) x[0]);
        final List<String> holidays = Holidays.upcoming(java.util.Calendar.getInstance());
        final List<String> years = FilmFilter.years(FilmFilter.thisYear());
        final FilmFilter pick = new FilmFilter();

        final LinearLayout bar = new LinearLayout(this);
        bar.setClipChildren(false);
        bar.setPadding(Ui.dp(2), Ui.dp(4), 0, Ui.dp(4));
        col.addView(bar, lp(-1, -2, 0, 0, 0, 12));
        final LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        col.addView(grid);
        final int[] gen = {0};
        final Runnable load = () -> {
            final int mine = ++gen[0];
            browseGrid(grid, bar, pick.copy(), all, films, shows, () -> mine == gen[0]);
        };
        // made once and only relabelled, so focus stays on the one just used
        final TextView[] pills = new TextView[6];
        final Runnable paint = () -> {
            browsePill(pills[0], pick.type == null ? getString(R.string.genre_all) : typeName(pick.type), pick.type != null);
            browsePill(pills[1], pick.service == null ? getString(R.string.find_service) : pick.service, pick.service != null);
            browsePill(pills[2], pick.genre == null ? getString(R.string.find_genre) : genreName(pick.genre), pick.genre != null);
            browsePill(pills[3], pick.holiday == null ? getString(R.string.find_holiday) : getString(Holidays.name(pick.holiday)), pick.holiday != null);
            browsePill(pills[4], pick.year == null ? getString(R.string.find_year) : yearName(pick.year), pick.year != null);
            pills[5].setVisibility(pick.any() ? View.GONE : View.VISIBLE);
        };
        for (int i = 0; i < pills.length; i++) {
            final int at = i;
            final TextView c = pills[i] = Ui.text(this, 12, Ui.bold, INK);
            c.setId(View.generateViewId());
            c.setPadding(Ui.dp(14), Ui.dp(7), Ui.dp(14), Ui.dp(7));
            c.setFocusable(true);
            c.setClickable(true);
            if (i == 1 && services.isEmpty() || i == 2 && genres.isEmpty()) c.setVisibility(View.GONE);
            c.setOnClickListener(v -> {
                if (at == 5) {
                    pills[0].requestFocus();
                    pick.clear();
                    paint.run();
                    load.run();
                    return;
                }
                // the values, and their names under "Any"
                final List<String> values = at == 0 ? java.util.Arrays.asList("movie", "series") : at == 1 ? services : at == 2 ? genres : at == 3 ? holidays : years;
                List<String> names = new ArrayList<>();
                names.add(getString(at == 0 ? R.string.genre_all : R.string.any_genre_short));
                for (String x : values) names.add(at == 0 ? typeName(x) : at == 1 ? x : at == 2 ? genreName(x) : at == 3 ? getString(Holidays.name(x)) : yearName(x));
                String was = at == 0 ? pick.type : at == 1 ? pick.service : at == 2 ? pick.genre : at == 3 ? pick.holiday : pick.year;
                DropList.show(c, names, was == null ? 0 : values.indexOf(was) + 1, k -> {
                    String x = k == 0 ? null : values.get(k - 1);
                    if (at == 0) pick.type = x;
                    else if (at == 1) pick.service = x;
                    else if (at == 2) pick.genre = x;
                    else if (at == 3) pick.holiday = x;
                    else pick.year = x;
                    // the add-ons answer a genre or a holiday, not the two at once
                    if (!all && x != null && at == 2) pick.holiday = null;
                    if (!all && x != null && at == 3) pick.genre = null;
                    paint.run();
                    load.run();
                });
            });
            bar.addView(c, lp(-2, -2, 0, 0, 8, 0));
        }
        pills[5].setText(R.string.find_clear);
        browsePill(pills[5], null, false);
        paint.run();
        load.run();
    }

    /** A menu's button: what it's set to, a mark that it opens, light in focus and tinted while it narrows. */
    private void browsePill(final TextView c, String name, boolean on) {
        if (name != null) c.setText(name + "  \u25BE");
        final int rest = on ? Tint.fill() : 0x24FFFFFF;
        View.OnFocusChangeListener look = (v, has) -> {
            c.setBackground(pill(has ? Ui.RING_TOP : rest, 17));
            c.setTextColor(has ? 0xFF111111 : INK);
        };
        c.setOnFocusChangeListener(look);
        look.onFocusChange(c, c.isFocused());
    }

    private String genreName(String g) {
        for (Picks.Genre x : Picks.GENRES) if (x.id.equals(g)) return getString(x.name);
        return g;
    }

    private String yearName(String y) {
        return y.endsWith("s") ? getString(R.string.find_decade, y.substring(0, 4)) : y;
    }

    interface Still {
        boolean on();
    }

    /** Search's titles for what its menus say, in rows of posters, a page more each time the last rows are near. */
    private void browseGrid(final LinearLayout grid, final LinearLayout bar, final FilmFilter f, final boolean all, final Object[] films, final Object[] shows, final Still still) {
        final Context app = getApplicationContext();
        grid.removeAllViews();
        final TextView wait = Ui.text(this, 13, Ui.regular, FAINT);
        wait.setText(R.string.play_loading);
        grid.addView(wait);
        final int per = Math.max(3, (getResources().getDisplayMetrics().widthPixels - Ui.dp(100)) / Ui.dp(posterW(this) + 8));
        final java.util.Set<String> seen = new java.util.HashSet<>();
        final int[] page = {0}, count = {0}, skips = {0, 0};
        final boolean[] busy = {false}, end = {false};
        final Runnable[] more = {null};
        more[0] = () -> {
            if (busy[0] || end[0] || !still.on()) return;
            busy[0] = true;
            final int pg = ++page[0];
            net.execute(() -> {
                List<Stremio.Preview> l;
                boolean failed = false, last = false;
                try {
                    if (all) l = f.tmdb(app, pg);
                    else {
                        List<List<Stremio.Preview>> two = new ArrayList<>();
                        for (int i = 0; i < 2; i++) {
                            String t = i == 0 ? "movie" : "series";
                            if (f.type != null && !f.type.equals(t)) continue;
                            List<Stremio.Preview> x = f.holiday != null ? (pg == 1 ? Holidays.find(app, t, f.holiday) : new ArrayList<>()) : fetch(i == 0 ? films : shows, f.genre, skips[i]);
                            skips[i] += x.size();
                            two.add(x);
                        }
                        l = FilmFilter.turns(two);
                        last = l.isEmpty();
                    }
                } catch (java.io.IOException | RuntimeException e) {
                    l = new ArrayList<>();
                    failed = true;
                }
                final List<Stremio.Preview> got = new ArrayList<>();
                for (Stremio.Preview p : l) if (all || FilmFilter.fits(p.year, f.year)) got.add(p);
                final boolean bad = failed, done = last || pg >= 20 || all && l.isEmpty();
                main.post(() -> {
                    busy[0] = false;
                    if (isDestroyed() || !still.on()) return;
                    if (done || bad) end[0] = true;
                    for (final Stremio.Preview p : got) {
                        if (!seen.add(p.id)) continue;
                        if (count[0] == 0) grid.removeAllViews();
                        if (count[0] % per == 0) {
                            LinearLayout line = new LinearLayout(this);
                            line.setClipChildren(false);
                            grid.addView(line, lp(-1, -2, 0, 0, 0, 10));
                        }
                        final int row = count[0] / per;
                        View v = poster(p, () -> picked(p), true);
                        // Up from the first line is always the menus
                        if (row == 0) v.setNextFocusUpId(bar.getChildAt(0).getId());
                        v.setOnFocusChangeListener(chainFocus(v.getOnFocusChangeListener(), (x, has) -> {
                            if (has && row >= (count[0] - 1) / per - 3) more[0].run();
                        }));
                        ((LinearLayout) grid.getChildAt(grid.getChildCount() - 1)).addView(v);
                        count[0]++;
                    }
                    if (count[0] == 0 && end[0]) wait.setText(bad ? R.string.find_failed : R.string.play_no_results);
                    // under three lines (a year without TMDB leaves few of each page): the next page at once
                    if (!end[0] && count[0] < per * 3) more[0].run();
                });
            });
        };
        more[0].run();
    }

    /** Where the source played last is among {@code links}: its very words, its file, its release; -1 if gone. */
    static int resumeAt(List<PlayVideo.Item> links, String was, String rel) {
        String[] w = was.split("\n", 2);
        String addon = w[0], desc = w.length > 1 ? w[1] : "", file = desc.split("\n", 2)[0].trim();
        String[] r = rel.split("\n", 2);
        String name = r[0], group = r.length > 1 ? r[1] : "";
        for (int pass = 0; pass < 4; pass++) {
            for (int i = 0; i < links.size(); i++) {
                PlayVideo.Item it = links.get(i);
                boolean same = addon.equals(it.addon);
                String f = it.desc == null ? "" : it.desc.split("\n", 2)[0].trim();
                boolean hit = pass == 0 ? same && desc.equals(it.desc)
                        : pass == 1 ? same && !file.isEmpty() && file.equals(f)
                        : pass == 2 ? same && !group.isEmpty() && group.equals(it.rel) && name.equals(it.name)
                        : !file.isEmpty() && file.length() > 12 && file.equals(f);
                if (hit) return i;
            }
        }
        return -1;
    }

    /** One catalog's titles past the first {@code skip}, of a genre when it has that one; none when it hasn't. */
    private static List<Stremio.Preview> fetch(Object[] at, String genre, int skip) {
        if (at == null) return new ArrayList<>();
        Stremio.Catalog k = (Stremio.Catalog) at[1];
        if (genre != null && !k.genres.contains(genre)) return new ArrayList<>();
        try {
            return Stremio.catalog((Stremio.Addon) at[0], k, null, skip, genre);
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }


    boolean menuOpen() {
        return menu != null && menu.getVisibility() == View.VISIBLE;
    }

    /** Left at Movies' edge: the menu slides in, focus on Home. */

    private LinearLayout whoBox;

    /** The profile at the top of the menu, as it is now. */
    private void drawWho() {
        LinearLayout who = whoBox;
        if (who == null) return;
        who.removeAllViews();
        Profiles.Profile pr = Profiles.active(this);
        // the profile's own picture when it has one chosen (the owner, 2026-12-05), else its colour and letter
        int face = pr.avatar.isEmpty() ? 0 : Profiles.avatarRes(this, pr.avatar);
        if (face != 0) {
            ImageView av = new ImageView(this);
            av.setImageResource(face);
            av.setScaleType(ImageView.ScaleType.CENTER_CROP);
            av.setBackground(pill(pr.color, 18));
            av.setClipToOutline(true);
            who.addView(av, new LinearLayout.LayoutParams(Ui.dp(30), Ui.dp(30)));
        } else {
            TextView dot = Ui.text(this, 15, Ui.heavy, 0xFFFFFFFF);
            dot.setGravity(Gravity.CENTER);
            dot.setText(pr.name.isEmpty() ? "L" : pr.name.substring(0, 1).toUpperCase(java.util.Locale.getDefault()));
            dot.setBackground(pill(pr.color, 18));
            who.addView(dot, new LinearLayout.LayoutParams(Ui.dp(30), Ui.dp(30)));
        }
        TextView wn = Ui.text(this, 14.5f, Ui.heavy, INK);
        wn.setText(pr.name);
        wn.setSingleLine(true);
        who.addView(wn, lp(-2, -2, 12, 0, 0, 0));
    }

    boolean openMenu() {
        drawWho();
        if (!whole || section != DISCOVER || menu == null) return false;
        // where focus was, to go back to it on Right (the owner, 2026-12-22: it went back to Continue watching)
        View was = getCurrentFocus();
        if (was != null && !isInside(was, menu)) beforeMenu = new java.lang.ref.WeakReference<>(was);
        menu.setVisibility(View.VISIBLE);
        menu.setTranslationX(-Ui.dpf(60));
        menu.setAlpha(0f);
        menu.animate().translationX(0f).alpha(1f).setDuration(180).start();
        if (calendarRow != null) calendarRow.setVisibility(Profiles.kids(getApplicationContext()) ? View.GONE : View.VISIBLE);
        if (sagasRow != null) sagasRow.setVisibility(Profiles.kids(getApplicationContext()) ? View.GONE : View.VISIBLE);
        menuRows.get(0).requestFocus();
        return true;
    }

    void closeMenu() {
        if (!menuOpen()) return;
        menu.setVisibility(View.GONE);
    }

    private java.lang.ref.WeakReference<View> beforeMenu;

    /** Right or Back from the menu: back into Movies where it was. */
    void leaveMenu() {
        closeMenu();
        View back = beforeMenu == null ? null : beforeMenu.get();
        beforeMenu = null;
        if (back != null && back.isAttachedToWindow() && back.isShown() && back.requestFocus()) return;
        View f = stack.isEmpty() ? null : stack.peek()[1];
        if (!focusContent() && f != null) f.requestFocus();
    }

    /** An actor's films and series (Wikidata), newest first, in rows of posters. */
    View actorPage(final String name, String photo) {
        final ScrollView sv = scroller();
        final LinearLayout col = column(sv);
        heading(col, name, null);
        final TextView wait = Ui.text(this, 13, Ui.regular, FAINT);
        wait.setText(R.string.play_loading);
        col.addView(wait);
        net.execute(() -> {
            final List<Stremio.Preview> got = Wiki.actor(name);
            main.post(() -> {
                if (isDestroyed()) return;
                if (got.isEmpty()) {
                    wait.setText(R.string.actor_none);
                    return;
                }
                col.removeView(wait);
                grid(col, got);
            });
        });
        return sv;
    }

    /** Posters in rows, as many across as fit. */
    private void grid(LinearLayout col, List<Stremio.Preview> l) {
        int per = Math.max(3, (getResources().getDisplayMetrics().widthPixels - Ui.dp(100)) / Ui.dp(posterW(this) + 8));
        LinearLayout line = null;
        for (int i = 0; i < l.size(); i++) {
            if (i % per == 0) {
                line = new LinearLayout(this);
                line.setClipChildren(false);
                col.addView(line, lp(-1, -2, 0, 0, 0, 10));
            }
            final Stremio.Preview p = l.get(i);
            line.addView(poster(p, () -> picked(p), true));
        }
    }

    final Activity act;
    private final Host host;
    /** Inside home, under home's tabs: no tabs of its own. */
    private final boolean embedded;
    private final LinearLayout root;
    private boolean closed;
    static final String PLAYER = "play_player";
    private static final String[] PLAYERS = {"internal", "ask", "external"};
    private static final String LAST_LIST = "play_m3u_last";
    static final int DISCOVER = 0, SEARCH = 1, LIVE = 2, ADDONS = 3, SPORTS = 4;
    static final String FILM_ONLY = "film_only";
    /** Opened for one title (from home's Movies): Back from its page closes the screen. */
    private boolean filmOnly;
    private static final String SECTION = "section", FILM_TYPE = "film_type", FILM_ID = "film_id", FILM_NAME = "film_name", FILM_POSTER = "film_poster", FILM_BACK = "film_back", FILM_LOGO = "film_logo", FILM_IMDB = "film_imdb";

    /** Play opened at {@code section} (from a tab on home). */
    static final String PHONE = "play_phone";

    static Intent at(Context c, int section) {
        return new Intent(c, PlayScreen.class).putExtra(SECTION, section);
    }

    /** Play opened on a title's details (a poster on home's Movies tab). */
    static Intent film(Context c, Stremio.Preview p) {
        return at(c, DISCOVER).putExtra(FILM_TYPE, p.type).putExtra(FILM_ID, p.id).putExtra(FILM_NAME, p.name).putExtra(FILM_POSTER, p.poster)
                .putExtra(FILM_BACK, p.raw.optString("background"));
    }
    private static final int ROWS_MAX = 18;
    static final int INK = 0xFFFFFFFF, SOFT = 0xA6FFFFFF, FAINT = 0x66FFFFFF;
    /** dp: a poster's width in the rows, as Vesper's (its height half as much again). */
    static final int POSTER_W = 112;
    static final String POSTER_KEY = "movies_poster_w", NAMES_KEY = "movies_poster_names";
    /** Settings → Movies → Look, as Vesper's: accent, pure black, the banner, Continue watching's shape, corners, films not out yet. */
    static final String ACCENT_KEY = "movies_accent", PURE_KEY = "movies_pure_black", BANNER_KEY = "movies_banner",
            CW_KEY = "movies_cw", RESUME_NOW = "resume_at_once", CORNERS_KEY = "movies_corners", SOON_KEY = "movies_hide_soon";
    static final int[] ACCENTS = {0xFFFFFFFF, 0xFFE53935, 0xFF1E88E5, 0xFF8E24AA, 0xFF43A047, 0xFFFB8C00, 0xFFD81B60};

    static int accent(Context c) {
        int i = Prefs.of(c).getInt(ACCENT_KEY, 0);
        return ACCENTS[Math.max(0, Math.min(ACCENTS.length - 1, i))];
    }

    /** Five corners now (Sharp, Subtle, Classic, Rounded, Pill: the owner, 2026-12-05); the three before read into them. */
    static final String CORNERS5_KEY = "movies_corners5";
    static final float[] CORNER_DP = {0, 4, 8, 14, 24};

    static int cornerLevel(Context c) {
        android.content.SharedPreferences sp = Prefs.of(c);
        if (sp.contains(CORNERS5_KEY)) return Math.max(0, Math.min(4, sp.getInt(CORNERS5_KEY, 2)));
        int old = sp.getInt(CORNERS_KEY, 1);
        return old == 0 ? 0 : old == 2 ? 3 : 2;
    }

    static float corners(Context c) {
        return Ui.dpf(CORNER_DP[cornerLevel(c)]);
    }

    /** How Movies is laid out: "modern" (the spotlight, then rows), "grid" (the rows as grids, no spotlight) or
     *  "classic" (rows of wide cards, no spotlight). */
    static final String VIEW_KEY = "movies_view", LANDSCAPE_KEY = "movies_landscape";

    static String view(Context c) {
        return Prefs.of(c).getString(VIEW_KEY, "modern");
    }

    /** Wide cards everywhere: chosen, or the classic view's own. */
    static boolean landscape(Context c) {
        // the classic view: posters as before (its wide cards everywhere made it slow: the owner, 2026-12-05)
        return Prefs.of(c).getBoolean(LANDSCAPE_KEY, false);
    }

    /** "changes" (one after another), "still" (the first only) or "off". */
    static String banner(Context c) {
        // the grid view has none; the classic one, as Movies was before the views: the spotlight fixed at the top
        // following the title in focus (the owner, 2026-12-05)
        if (view(c).equals("grid")) return "off";
        // the classic view: as Movies first was, the spotlight turning by itself at the top, gone as you go down
        // (the owner, 2026-12-05)
        if (view(c).equals("classic")) {
            String b = Prefs.of(c).getString(BANNER_KEY, "changes");
            return b.equals("follow") ? "changes" : b;
        }
        return Prefs.of(c).getString(BANNER_KEY, "changes");
    }

    /** Settings → Movies: the posters' width (dp). */
    static int posterW(Context c) {
        return Math.max(70, Math.min(160, Prefs.of(c).getInt(POSTER_KEY, POSTER_W)));
    }

    /** Continue watching's own size (small there, large elsewhere, say: owner 2026-12-01); the rows' own when unset. */
    static final String CW_POSTER_KEY = "movies_cw_poster_w";

    static int cwPosterW(Context c) {
        return Math.max(70, Math.min(160, Prefs.of(c).getInt(CW_POSTER_KEY, posterW(c))));
    }

    /** A poster made at this size instead of the rows' own (Continue watching's). */
    int posterOverride;

    /** Up to home's tabs from the page: back at its top, so Movies' spotlight is seen (owner, 2026-12-01). */
    void toTop() {
        // off the rows: the spotlight turns by itself again (the owner, 2026-12-26: only while nothing's stood on)
        if (followHero != null && section == DISCOVER && stack.isEmpty()) {
            followedAt = 0;
            followWhat = null;
            main.removeCallbacks(followNow);
            main.removeCallbacks(sharpNow);
        }
        if (content == null || content.getChildCount() == 0) return;
        final View top = content.getChildAt(content.getChildCount() - 1);
        final ScrollView sv = top instanceof ScrollView ? (ScrollView) top : findScroll(top);
        if (sv == null) return;
        // gliding up, and once more a moment later (the focus leaving the rows moved it back, owner 2026-12-01)
        if (sv instanceof Smooth.Vertical) {
            ((Smooth.Vertical) sv).glideTo(0);
            main.postDelayed(() -> {
                if (sv.getScrollY() != 0) ((Smooth.Vertical) sv).glideTo(0);
            }, 620);
        } else {
            sv.smoothScrollTo(0, 0);
        }
    }

    private static ScrollView findScroll(View v) {
        if (v instanceof ScrollView) return (ScrollView) v;
        if (!(v instanceof ViewGroup)) return null;
        ViewGroup g = (ViewGroup) v;
        for (int i = 0; i < g.getChildCount(); i++) {
            ScrollView s = findScroll(g.getChildAt(i));
            if (s != null) return s;
        }
        return null;
    }

    /** Settings changed how Movies look: its page made again, now if it's up (it was kept as it was). */
    /** Lumen's colour changed: the pages kept are made again, the one showing now too. */
    void recolour() {
        forget();
        main.post(() -> {
            if (!isDestroyed() && stack.isEmpty()) show(section);
        });
    }

    void looksChanged() {
        forget();
        if (section == DISCOVER && stack.isEmpty()) {
            // the old page's pictures let go first: the new one made beside them ran out of memory (the owner,
            // 2026-12-23: Lumen closed after add-ons were turned back off); and said at once, not a still page
            dropAllPictures();
            picturesOut = 0;
            if (content != null) {
                content.removeAllViews();
                TextView wait = Ui.text(this, 16, Ui.regular, FAINT);
                wait.setText(R.string.play_loading);
                wait.setGravity(Gravity.CENTER);
                content.addView(wait, new FrameLayout.LayoutParams(-1, -1));
            }
            main.post(() -> {
                if (!isDestroyed()) show(DISCOVER);
            });
        }
    }

    final Handler main = new Handler(Looper.getMainLooper());
    final ExecutorService net = Compat.pool("play-net", 4);
    /** The IPTV list's movies and series, apart from [net], so a slow catalog never holds up Sports (owner, 2026-12-02). */
    final ExecutorService vod = Compat.pool("play-vod", 1);
    /** Search, on its own: never behind a slow catalog, guide or ESPN. */
    final ExecutorService find = Compat.pool("play-find", 4);
    /** The words Search is showing now: older searches still waiting are dropped. */
    static volatile String searchNow = "";
    /** One guide read at a time for search. */
    private static final java.util.concurrent.atomic.AtomicBoolean GUIDE_ASKED = new java.util.concurrent.atomic.AtomicBoolean();
    Posters art;
    private FrameLayout content;
    private int section = -1;
    /** Pages opened over the section's own page (details, sources), newest last; each with the view to focus on return. */
    private final Deque<View[]> stack = new ArrayDeque<>();
    private Drop drop;
    private AlertDialog phoneDialog;

    /**
     * Play's screens in {@code a}'s window. {@code overPhoto}: home's photograph shows through, under
     * a shade that keeps the words legible; otherwise a dark background of its own.
     */
    PlayHub(Activity a, Host h, boolean overPhoto) {
        super(a);
        act = a;
        host = h;
        embedded = overPhoto;
        SportsBoard.readCards(a);
        LumenSync.progressHeard.add(syncedProgress);
        Ui.init(a);
        if (Posters.dir == null) Posters.dir = new java.io.File(a.getCacheDir(), "posters");
        Posters.assets = a.getApplicationContext().getAssets();
        art = new Posters();
        // a film opening: the card previews stop and the posters held go (Mem)
        Mem.add(this, () -> {
            quiet();
            art.evict();
            // the posters on screen let go too: the cache's going freed nothing while the cards still held them
            // (the owner, 2026-12-23: out of memory, 1.6 GB, during a film, Movies' rows behind it)
            dropAllPictures();
        });
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        if (Scrim.solid) root.setBackgroundColor(0xFF000000);
        else root.setBackground(overPhoto
                ? new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x0007090E, 0x6607090E, 0xA607090E})
                : new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF121520, 0xFF07080C}));
        // on home, home's own tabs are above it: only the two icons here
        bar = overPhoto ? iconsBar() : topBar();
        root.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(overPhoto ? 44 : 72)));
        // at the top while a list, a login or an add-on is being brought in: what's happening, until it's done
        busy = new LinearLayout(this);
        busy.setGravity(Gravity.CENTER_VERTICAL);
        busy.setPadding(Ui.dp(18), Ui.dp(7), Ui.dp(18), Ui.dp(7));
        busy.setBackground(pill(Ui.withAlpha(Tint.light(), 0x40), 16));
        android.widget.ProgressBar spin = new android.widget.ProgressBar(this);
        spin.setIndeterminate(true);
        busy.addView(spin, new LinearLayout.LayoutParams(Ui.dp(18), Ui.dp(18)));
        busyText = Ui.text(this, 12.5f, Ui.semibold, INK);
        busy.addView(busyText, lp(-2, -2, 10, 0, 0, 0));
        busy.setVisibility(View.GONE);
        LinearLayout.LayoutParams bl = lp(-2, -2, 0, 2, 0, 6);
        bl.gravity = Gravity.CENTER_HORIZONTAL;
        root.addView(busy, bl);
        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        final Context app = getApplicationContext();
        // signed in to the account: what's new there comes in, now and then
        if (AccountSync.pullDue(app)) main.postDelayed(() -> {
            if (!isDestroyed()) syncNow(false);
        }, 4_000);
        // Cinemeta, the first time: a screen with something on it before any other add-on
        net.execute(() -> {
            boolean added = false;
            try {
                added = Stremio.seed(app);
            } catch (IOException ignored) {
            }
            if (added) main.post(() -> {
                if (!isDestroyed() && section == DISCOVER && stack.isEmpty()) show(DISCOVER);
            });
        });
    }

    View view() {
        return root;
    }

    boolean isDestroyed() {
        return closed || act.isDestroyed();
    }

    View getCurrentFocus() {
        return act.getCurrentFocus();
    }

    /** {@code section} on show, its tab in focus. */
    void open(int s) {
        if (s < DISCOVER || s > SPORTS) s = DISCOVER;
        if (s != section || !stack.isEmpty()) show(s);
        View f = firstFocusable(content);
        if (f != null) f.requestFocus();
        else if (navFor(s) != null) navFor(s).requestFocus();
    }

    /** The section asked for, and a title's details over it when one was. */
    void handle(Intent i) {
        int s = i != null ? i.getIntExtra(SECTION, DISCOVER) : DISCOVER;
        if (s < DISCOVER || s > SPORTS) s = DISCOVER;
        filmOnly = i != null && i.getBooleanExtra(FILM_ONLY, false);
        // a title opened from home's Movies: its page alone, full screen, no Movies / Live TV bar
        if (bar != null) bar.setVisibility(filmOnly ? View.GONE : View.VISIBLE);
        if (filmOnly) {
            root.setBackgroundColor(0xFF050506);
            section = s;
        } else {
            show(s);
            navFor(s).requestFocus();
        }
        if (i != null && i.getBooleanExtra(PHONE, false)) main.postDelayed(this::openPhone, 300);
        if (i != null && i.getBooleanExtra(CLEAN_EXTRA, false)) main.post(() -> push(new CleanPage(this).view()));
        String id = i != null ? i.getStringExtra(FILM_ID) : null;
        if (id != null) {
            // a title's own screen opened again for another: the pages of the last one go first, so Back from this
            // one closes the screen (it went to a series opened from Continue watching before: owner, 2026-12-05)
            if (filmOnly) while (pop()) {
                // each closed
            }
            try {
                JSONObject o = new JSONObject().put("id", id).put("type", i.getStringExtra(FILM_TYPE))
                        .put("name", i.getStringExtra(FILM_NAME)).put("poster", i.getStringExtra(FILM_POSTER));
                // the spotlight's own picture comes with it: left behind, the page stretched the poster over the screen
                // while it found another (the owner's film, 2026-12-28)
                String wideOne = i.getStringExtra(FILM_BACK);
                if (wideOne != null && !wideOne.isEmpty()) o.put("background", wideOne);
                String logoOne = i.getStringExtra(FILM_LOGO);
                if (logoOne != null && !logoOne.isEmpty()) o.put("logo", logoOne);
                String imdbOne = i.getStringExtra(FILM_IMDB);
                if (imdbOne != null && !imdbOne.isEmpty()) o.put("imdb_id", imdbOne);
                final Progress.Entry go = playOnPage;
                playOnPage = null;
                final boolean plays = go != null && id.equals(go.metaId);
                // about to play: the Loading from the first frame, the page building under it (the owner, 2026-12-24)
                if (plays) {
                    PlayVideo.coverWhat = go.what == null ? "" : go.what;
                    showLoading(PlayVideo.coverFor(go));
                    // the screen's own start comes next and took every Loading away (picturesBack): this one stays
                    nextAt = SystemClock.uptimeMillis();
                }
                details(new Stremio.Preview(o, i.getStringExtra(FILM_TYPE)));
                if (plays) {
                    loadingOnTop();
                    main.post(this::loadingOnTop);
                    final long wanted = playOnPageAt;
                    main.postDelayed(() -> {
                        if (isDestroyed()) return;
                        // Back on home's Loading before this screen came: its page only
                        if (cancelledAt > wanted) hideLoading();
                        else watch(go);
                    }, 250);
                }
            } catch (org.json.JSONException ignored) {
            }
        }
    }

    /** Gone for good: its threads end and its pictures go. */
    /**
     * The account brought another device's Continue watching (the owner, 2026-12-07: episodes on the phone, the
     * TV still on the one before): its row read again in place, without the page made again.
     */
    private final Runnable syncedProgress = () -> main.post(() -> {
        if (!isDestroyed()) refreshContinue();
    });

    void release() {
        LumenSync.progressHeard.remove(syncedProgress);
        Mem.remove(this);
        // the film moment's players too: left playing, each kept a video decoder the TV has few of
        try {
            androidx.media3.exoplayer.ExoPlayer pp = peekPlayer;
            hidePeekCard();
            dropPre();
            // at once: the delayed let-go is cancelled with everything else below
            if (pp != null) pp.release();
        } catch (RuntimeException ignored) {
        }
        closed = true;
        stopPhone();
        net.shutdownNow();
        find.shutdownNow();
        vod.shutdownNow();
        art.release();
        main.removeCallbacksAndMessages(null);
    }

    // ---- frame -------------------------------------------------------------------------------

    /** The tabs' sections, in order: All apps (home) first. */
    private static final int[] TABS = {-1, LIVE, SPORTS, DISCOVER};
    private TabStrip strip;

    /**
     * Home's own tabs across the top (All apps, Live TV, Sports, Movies), the same glass capsule:
     * this is home's screen with other content. All apps, with OK, goes back to the apps; resting on
     * another tab shows it. Search and the add-ons and lists are icons at the right.
     */
    private View topBar() {
        FrameLayout bar = new FrameLayout(this);
        strip = new TabStrip(this, 10.5f, 13, 6, new TabStrip.Listener() {
            @Override
            public void pick(int k) {
                if (k == 0) host.close();
                else if (k > 0 && k < TABS.length && TABS[k] != section) show(TABS[k]);
            }

            @Override
            public void hold(int k, View tab) {
            }

            @Override
            public boolean picksOnRest(int k) {
                // resting on All apps doesn't leave: OK does
                return k != 0;
            }
        });
        List<String> titles = new ArrayList<>();
        for (int r : new int[]{R.string.cat_all_apps, R.string.home_tab_live, R.string.home_tab_sports, R.string.home_tab_movies}) titles.add(getString(r));
        strip.set(titles);
        FrameLayout.LayoutParams sl = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        sl.topMargin = Ui.dp(18);
        bar.addView(strip, sl);
        LinearLayout icons = new LinearLayout(this);
        icons.setGravity(Gravity.CENTER_VERTICAL);
        // Live TV's clean-up, beside the magnifier (only on Live TV)
        cleanIcon = icon(R.drawable.ic_tune, CLEAN);
        cleanIcon.setVisibility(section == LIVE ? View.VISIBLE : View.GONE);
        icons.addView(cleanIcon);
        icons.addView(icon(R.drawable.ic_search, SEARCH));
        icons.addView(icon(R.drawable.ic_settings, ADDONS));
        FrameLayout.LayoutParams il = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        il.rightMargin = Ui.dp(40);
        il.topMargin = Ui.dp(20);
        bar.addView(icons, il);
        return bar;
    }

    /** Inside home: search and the add-ons at the right, nothing else (home's tabs are above). */
    private View iconsBar() {
        FrameLayout bar = new FrameLayout(this);
        LinearLayout icons = new LinearLayout(this);
        icons.setGravity(Gravity.CENTER_VERTICAL);
        // Live TV's clean-up, beside the magnifier (only on Live TV)
        cleanIcon = icon(R.drawable.ic_tune, CLEAN);
        cleanIcon.setVisibility(section == LIVE ? View.VISIBLE : View.GONE);
        icons.addView(cleanIcon);
        icons.addView(icon(R.drawable.ic_search, SEARCH));
        cogIcon = icon(R.drawable.ic_settings, ADDONS);
        icons.addView(cogIcon);
        FrameLayout.LayoutParams il = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_VERTICAL | Gravity.END);
        il.rightMargin = Ui.dp(40);
        bar.addView(icons, il);
        barIcons = icons;
        return bar;
    }

    /** Inside home: the section a home tab chose, focus left where it is (on the tab). */
    void showSection(int s) {
        section(s);
        if (s == SPORTS) Scores.wake();
        // let go for a film while this was put away (All apps up): back with it
        postersAgain();
    }

    private void section(int s) {
        boolean stale = s == DISCOVER && watchedSince;
        if (stale) watchedSince = false;
        if (s == section && stack.isEmpty() && !stale) {
            // back on Movies from All apps: its rows from their first card again
            if (s == DISCOVER && content != null) Smooth.Horizontal.resetAll(content);
            return;
        }
        // something was opened since: Continue watching alone read again, the page as it was (all of it was made again
        // before, empty for a second: the owner, 2026-12-28)
        if (stale && s == section && stack.isEmpty() && refreshContinue()) {
            Smooth.Horizontal.resetAll(content);
            return;
        }
        // a tab seen a moment ago: its page as it was, at once (moving between tabs stays smooth)
        Object[] k = kept.get(s);
        // Sports longer: it reads its own scores, and is drawn again for a new day (the owner, 2026-12-26)
        if (k != null && (s == SPORTS ? today() == sportsDay : SystemClock.uptimeMillis() - (Long) k[0] < (s == DISCOVER ? KEEP_MOVIES_MS : KEEP_PAGE_MS))) {
            restore(s, (View) k[1]);
            if (stale) refreshContinue();
            return;
        }
        show(s);
    }

    private SportsBoard sportsBoard;
    private int sportsDay;

    private static int today() {
        java.util.Calendar c = java.util.Calendar.getInstance();
        return c.get(java.util.Calendar.YEAR) * 1000 + c.get(java.util.Calendar.DAY_OF_YEAR);
    }

    private View board() {
        sportsPage = null;
        Sports.keepOn(this);
        sportsBoard = new SportsBoard(this);
        return sportsBoard.view();
    }

    /** Movies', Live TV's and Sports' pages, kept a few minutes for coming back to. */
    private final android.util.SparseArray<Object[]> kept = new android.util.SparseArray<>();
    private static final long KEEP_PAGE_MS = 5 * 60_000L;
    /** Movies much longer: its rows change by the day, and made again they came in under the eyes (2026-12-28). */
    private static final long KEEP_MOVIES_MS = 3 * 3_600_000L;

    /** Pages kept are built again next time (Settings changed how they look, say). */
    void forget() {
        kept.clear();
    }

    private void restore(int s, View page) {
        // Movies come back to from another tab: every row from its first card again (the owner, 2026-12-05); moving
        // between its own rows keeps each one's place
        if (s == DISCOVER) Smooth.Horizontal.resetAll(page);
        section = s;
        liveChanged = false;
        if (cleanIcon != null) cleanIcon.setVisibility(s == LIVE ? View.VISIBLE : View.GONE);
        icons();
        paintBack();
        stack.clear();
        inset();
        uncover();
        content.removeAllViews();
        int k = tabIndex(s);
        if (k >= 0 && strip != null) strip.choose(k, true);
        if (page.getParent() instanceof ViewGroup) ((ViewGroup) page.getParent()).removeView(page);
        // a page opened over it had put it out of sight, and only Back brought it out: Home came to a black screen till
        // Movies was made again a while later (the owner, 2027-01-01, twice)
        page.setVisibility(View.VISIBLE);
        content.addView(page, match());
        // Home from a page over it, a moment after a film: dark till its posters' turn came (the owner, 2027-01-01)
        if (!waitingPics.isEmpty()) Trouble.note("MEM", "a page back with " + waitingPics.size() + " pictures still out");
        picturesFirst(page);
    }

    /** Down from home's tabs: into the content, its first thing in focus. */
    boolean focusContent() {
        // the classic page's games (not one left from before the board took its place: focus went nowhere, and Down
        // from the tabs seemed stuck: the owner, 2026-12-05)
        if (section == SPORTS && stack.isEmpty() && sportsPage != null && sportsPage.view().isAttachedToWindow() && sportsPage.focusFirstGame()) return true;
        // the board: its first game, not the buttons over the list (the owner, 2026-12-05)
        if (section == SPORTS && stack.isEmpty() && sportsBoard != null && sportsBoard.view().isAttachedToWindow() && sportsBoard.focusFirstGame()) return true;
        // Movies: the first card of the first row (Continue watching's first), its row back at its start; Down
        // from the tabs had landed on the fifth, under the tab (the owner, 2026-12-21)
        if (section == DISCOVER && stack.isEmpty()) {
            if (firstCard()) return true;
            // the page still coming: its first card once it's there
            wantFirstCard = true;
            // only for a moment: a page made again much later doesn't take focus from wherever it went since
            main.postDelayed(() -> wantFirstCard = false, 6000);
        }
        View f = firstFocusable(content);
        if (f == null) return wantFirstCard && section == DISCOVER;
        f.requestFocus();
        return true;
    }

    /** Set when Down came before Movies' rows: the first card takes focus as soon as they're there. */
    private boolean wantFirstCard;

    /** The first row's first card in focus, that row scrolled back to its start; false when there's no row yet. */
    private boolean firstCard() {
        HorizontalScrollView hs = firstRow(content);
        if (hs == null || hs.getChildCount() == 0 || !(hs.getChildAt(0) instanceof ViewGroup)) return false;
        ViewGroup strip = (ViewGroup) hs.getChildAt(0);
        for (int i = 0; i < strip.getChildCount(); i++) {
            View card = firstFocusable(strip.getChildAt(i));
            if (card == null) continue;
            wantFirstCard = false;
            hs.scrollTo(0, 0);
            card.requestFocus();
            return true;
        }
        return false;
    }

    private static HorizontalScrollView firstRow(View v) {
        if (v == null || v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof HorizontalScrollView) return (HorizontalScrollView) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                HorizontalScrollView h = firstRow(g.getChildAt(i));
                if (h != null) return h;
            }
        }
        return null;
    }

    /** Whether a page that has just loaded may take focus: always on its own screen, inside home only when focus is already in it. */
    boolean mayTakeFocus() {
        return !embedded || contains(getCurrentFocus());
    }

    /** Whether {@code v} is in the page itself, not the icons above it. */
    boolean inPage(View v) {
        for (View x = v; x != null; x = x.getParent() instanceof View ? (View) x.getParent() : null) if (x == content) return true;
        return false;
    }

    boolean contains(View v) {
        return isInside(v, root);
    }

    int section() {
        return section;
    }

    private static int tabIndex(int sec) {
        for (int i = 0; i < TABS.length; i++) if (TABS[i] == sec) return i;
        return -1;
    }

    private boolean isTop(View f) {
        if (strip != null && strip.focused() >= 0) return true;
        for (View v : iconBy) if (v == f) return true;
        return false;
    }

    private View icon(int drawable, final int sec) {
        FrameLayout f = new FrameLayout(this);
        ImageView ic = new ImageView(this);
        ic.setImageResource(drawable);
        ic.setColorFilter(INK);
        f.addView(ic, new FrameLayout.LayoutParams(Ui.dp(20), Ui.dp(20), Gravity.CENTER));
        f.setFocusable(true);
        f.setClickable(true);
        f.setBackground(pill(0x1FFFFFFF, 20));
        f.setOnClickListener(v -> {
            if (sec == CLEAN) {
                push(new CleanPage(this).view());
                return;
            }
            // the magnifier searches what's on show: games in Sports, channels in Live TV, films elsewhere
            if (sec == SEARCH && embedded) {
                push(section == SPORTS ? findPage(SPORTS) : section == LIVE ? findPage(LIVE) : search());
            } else {
                show(sec);
            }
        });
        f.setOnFocusChangeListener((v, has) -> {
            f.setBackground(pill(has ? Ui.RING_TOP : 0x1FFFFFFF, 20));
            ic.setColorFilter(has ? 0xFF111111 : INK);
        });
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(Ui.dp(40), Ui.dp(40));
        l.leftMargin = Ui.dp(10);
        f.setLayoutParams(l);
        if (sec >= 0 && sec < iconBy.length) iconBy[sec] = f;
        return f;
    }

    private final View[] iconBy = new View[5];

    /** What focus goes back to for {@code s}: its tab, or its icon. */
    private View navFor(int s) {
        int k = tabIndex(s);
        if (k >= 0) return strip != null ? strip.tab(k) : null;
        return iconBy[s];
    }

    /** One of the four sections, fresh, with what was opened over the last one closed. */
    /** Over the whole screen (Movies, Sports): black, its icons up on the tabs' line, room left for them. */
    private boolean whole;

    private View bar;

    void setWhole(boolean w) {
        whole = w;
        root.setPadding(0, 0, 0, 0);
        // the page runs up under the icons (and home's tabs), as Nuvio's spotlight does; the icons stay above it
        bar.setTranslationZ(w ? Ui.dpf(8) : 0f);
        inset();
        paintBack();
        // Movies and Sports: no magnifier, no cog; their settings are in home's Settings
        icons();
    }

    /** Live TV keeps its clean-up, search and cog even full screen. */
    private View cogIcon;
    /** Opened from Settings → Live TV → Clean up the list: straight to it. */
    static final String CLEAN_EXTRA = "lumen_clean";

    private void icons() {
        // full screen none of them: Live TV's search is the top of its list now (the magnifier left
        // half hidden under the clock, owner 2026-11-28)
        if (barIcons != null) barIcons.setVisibility(whole ? View.INVISIBLE : View.VISIBLE);
        // Live TV full screen keeps the magnifier alone: clean-up and the cog live in Settings → Live TV
        boolean lone = whole && section == LIVE;
        if (cleanIcon != null) cleanIcon.setVisibility(section == LIVE && !lone ? View.VISIBLE : View.GONE);
        if (cogIcon != null) cogIcon.setVisibility(lone ? View.GONE : View.VISIBLE);
        // full screen, the clock sits in the top right corner: the icons stand clear to its left
        if (barIcons != null) {
            // full screen the clock sits in the top right corner: the icons, smaller, just under it
            boolean under = whole && section == LIVE;
            barIcons.setTranslationX(0);
            barIcons.setPivotX(barIcons.getWidth() > 0 ? barIcons.getWidth() : Ui.dp(140));
            barIcons.setPivotY(0);
            barIcons.setScaleX(under ? 0.78f : 1f);
            barIcons.setScaleY(under ? 0.78f : 1f);
            barIcons.setTranslationY(under ? Ui.dp(30) : 0);
            final View bi = barIcons;
            bi.post(() -> bi.setPivotX(bi.getWidth()));
        }
    }

    private View barIcons;

    /** Only Movies' own page runs up under the icons (its spotlight); every other page starts below them. */
    private void inset() {
        if (content == null || !(content.getLayoutParams() instanceof LinearLayout.LayoutParams)) return;
        // the icons' strip itself steps aside: a negative margin left the page short of the bottom
        // (LinearLayout never counts a weighted child's negative margins), a black band under the posters
        LinearLayout.LayoutParams cl = (LinearLayout.LayoutParams) content.getLayoutParams();
        if (cl.topMargin != 0) {
            cl.topMargin = 0;
            content.setLayoutParams(cl);
        }
        boolean under = whole && section == DISCOVER && stack.isEmpty();
        if (!filmOnly) bar.setVisibility(under ? View.GONE : View.VISIBLE);
        // Movies is opaque from edge to edge: home's photograph drifting under it (every frame, at every
        // press of the remote) was the lag moving through the rows
        if (embedded) host.opaque(whole && section == DISCOVER);
    }

    private void paintBack() {
        if (!embedded) return;
        // the Black wallpaper: every section on solid black, the same black as the top (the owner, 2026-12-21)
        if (Scrim.solid) root.setBackgroundColor(0xFF000000);
        else if (whole && section == DISCOVER) root.setBackgroundColor(Prefs.of(this).getBoolean(PURE_KEY, false) ? 0xFF000000 : 0xFF050506);
        else root.setBackground(section == DISCOVER || section == SEARCH ? new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xE6050506, 0xFA050506, 0xFF050506})
                : new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x0007090E, 0x6607090E, 0xA607090E}));
    }

    /** The clean-up button (Live TV only), and whether it changed what Live TV shows. */
    private View cleanIcon;
    boolean liveChanged;
    static final int CLEAN = -7;

    void show(int s) {
        // the lists' and add-ons' own page is gone (owner, 2026-11-28): it all lives in Settings now
        if (s == ADDONS) {
            host.settings(section == LIVE || section == SPORTS ? "live" : "movies");
            return;
        }
        section = s;
        liveChanged = false;
        if (cleanIcon != null) cleanIcon.setVisibility(s == LIVE ? View.VISIBLE : View.GONE);
        icons();
        // Movies on black, as Vesper's (the posters carry the colour); the rest over home's picture
        paintBack();
        stack.clear();
        // after the pages are cleared: Movies' own page runs up under the tabs
        inset();
        uncover();
        final Object[] had = s == DISCOVER ? kept.get(DISCOVER) : null;
        content.removeAllViews();
        int k = tabIndex(s);
        if (k >= 0 && strip != null) strip.choose(k, true);
        if (s == SPORTS) sportsDay = today();
        View page = s == DISCOVER ? discover() : s == SEARCH ? search() : s == LIVE ? (livePage = new LivePage(this)).view() : s == SPORTS ? (SportsBoard.on(this) ? board() : (sportsPage = new SportsPage(this)).view()) : addons();
        content.addView(page, match());
        if (s == DISCOVER || s == LIVE || s == SPORTS) kept.put(s, new Object[]{SystemClock.uptimeMillis(), page});
        if (s == DISCOVER && whole) cover(had == null ? null : (View) had[1]);
    }

    // ---- Movies being made, never seen half made (the owner, 2026-12-28: for a second no posters, no spotlight, what
    //      there was pushed up to the top) ------------------------------------------------------------------

    /** Drawn over Movies till its first row is there with its pictures: the page as it was, else quiet blocks in its shape. */
    private View coverPage;
    private android.graphics.drawable.Drawable coverBlocks;
    private int coverTurn;

    private void cover(View old) {
        final int mine = ++coverTurn;
        if (old != null && old.getWidth() > 0 && old.getWidth() == content.getWidth()) {
            if (old.getParent() instanceof ViewGroup) ((ViewGroup) old.getParent()).removeView(old);
            old.setVisibility(View.VISIBLE);
            coverPage = old;
            content.getOverlay().add(old);
        } else {
            coverBlocks = new Blocks(posterW(this), landscape(this));
            android.util.DisplayMetrics m = getResources().getDisplayMetrics();
            coverBlocks.setBounds(0, 0, content.getWidth() > 0 ? content.getWidth() : m.widthPixels, content.getHeight() > 0 ? content.getHeight() : m.heightPixels);
            content.getOverlay().add(coverBlocks);
        }
        final long till = SystemClock.uptimeMillis() + (coverPage != null ? 4000 : 2500);
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (mine != coverTurn) return;
                if (SystemClock.uptimeMillis() < till && !moviesReady()) {
                    main.postDelayed(this, 80);
                    return;
                }
                final View page = coverPage;
                final android.graphics.drawable.Drawable blocks = coverBlocks;
                android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(1f, 0f);
                a.setDuration(200);
                a.addUpdateListener(x -> {
                    float f = (Float) x.getAnimatedValue();
                    if (page != null) page.setAlpha(f);
                    if (blocks != null) blocks.setAlpha(Math.round(255 * f));
                });
                a.start();
                main.postDelayed(() -> {
                    if (mine == coverTurn) uncover();
                }, 230);
            }
        }, 80);
    }

    private void uncover() {
        coverTurn++;
        if (coverPage != null) {
            content.getOverlay().remove(coverPage);
            coverPage.setAlpha(1f);
        }
        if (coverBlocks != null) content.getOverlay().remove(coverBlocks);
        coverPage = null;
        coverBlocks = null;
    }

    /** Movies' first row laid out with the pictures that show, and the spotlight over it. */
    private boolean moviesReady() {
        if (discoverCol == null) return false;
        // nothing to wait for on it (no add-ons yet, the provider's grid): what's there shows
        HorizontalScrollView hs = firstRow(discoverCol);
        if (hs == null) return discoverCol.getChildCount() > 0 && discoverCol.getHeight() > 0 && firstFocusable(discoverCol) != null;
        if (hs.getHeight() <= 0 || !(hs.getChildAt(0) instanceof ViewGroup) || ((ViewGroup) hs.getChildAt(0)).getChildCount() == 0) return false;
        if (followHero != null && followHero.getChildCount() == 0) return false;
        if (screenBack != null && screenBack.getDrawable() == null) return false;
        ViewGroup row = (ViewGroup) hs.getChildAt(0);
        for (int i = 0; i < Math.min(5, row.getChildCount()); i++) if (waits(row.getChildAt(i))) return false;
        return true;
    }

    /** Whether a picture of {@code v} is still coming. */
    private static boolean waits(View v) {
        if (v instanceof ImageView) return v.getVisibility() == View.VISIBLE && v.getTag() instanceof String && ((String) v.getTag()).startsWith("http") && ((ImageView) v).getDrawable() == null;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) if (waits(((ViewGroup) v).getChildAt(i))) return true;
        return false;
    }

    /** The shape of Movies on its black: a name and two lines, then a row of posters at the foot. */
    private static final class Blocks extends android.graphics.drawable.Drawable {
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final int poster;
        private final boolean wide;
        private int alpha = 255;

        Blocks(int poster, boolean wide) {
            this.poster = poster;
            this.wide = wide;
        }

        private void box(android.graphics.Canvas c, float x, float y, float w, float h, float r) {
            c.drawRoundRect(new android.graphics.RectF(x, y, x + w, y + h), r, r, p);
        }

        @Override
        public void draw(android.graphics.Canvas c) {
            android.graphics.Rect b = getBounds();
            p.setColor(Color.argb(alpha, 5, 5, 6));
            c.drawRect(b, p);
            p.setColor(Color.argb(alpha * 0x16 / 255, 255, 255, 255));
            float x = b.left + Ui.dpf(48), ph = Ui.dpf(poster) * (wide ? 9f / 16f : 1.5f), top = b.bottom - Ui.dpf(62) - ph;
            box(c, x, top - Ui.dpf(178), Ui.dpf(230), Ui.dpf(56), Ui.dpf(10));
            box(c, x, top - Ui.dpf(104), Ui.dpf(330), Ui.dpf(12), Ui.dpf(6));
            box(c, x, top - Ui.dpf(82), Ui.dpf(270), Ui.dpf(12), Ui.dpf(6));
            box(c, x, top - Ui.dpf(30), Ui.dpf(120), Ui.dpf(14), Ui.dpf(7));
            for (float at = x; at < b.right; at += Ui.dpf(poster + 14)) box(c, at, top, Ui.dpf(poster), ph, Ui.dpf(10));
        }

        @Override
        public void setAlpha(int a) {
            alpha = a;
            invalidateSelf();
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter f) {
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    // ---- Watch: the first source that plays ---------------------------------------------------

    // not 41, which is Home's question (HomeRole.REQUEST): coming back from a film with that number showed
    // "Press Home on the remote and choose Lumen" out of nowhere (the owner, 2026-12-06)
    private static final int REQ_SOURCES = 4721;
    private String[] pending;
    /** The title Watch last looked up, for a source then chosen by hand from the list. */
    private Progress.Entry pendingEntry;

    /**
     * Watch on a title or an episode: every add-on asked at once, their links in the add-ons'
     * order; the player tries the first, then the next, and when none plays the sources show to
     * choose from. With no link at all (torrents only, say) the sources show straight away.
     */
    private View loadingView;

    private void showLoading(String img) {
        hideLoading();
        View top = act.getWindow().getDecorView();
        if (!(top instanceof ViewGroup)) return;
        loadingView = PlayVideo.loadingCover(act, art, img);
        ((ViewGroup) top).addView(loadingView, new ViewGroup.LayoutParams(-1, -1));
        main.removeCallbacks(loadingTimeout);
        main.postDelayed(loadingTimeout, 30_000);
    }

    /** The Loading up from the press itself, [what] under it, before what to play is found; the Watch after it keeps it. */
    void finding(String what) {
        PlayVideo.coverWhat = what;
        showLoading(null);
        heldLoading = loadingView;
    }

    private View heldLoading;

    /** The add-on a live event is of: once it has answered, the others aren't waited for. */
    String liveFrom;

    /** A source search that never answers: its Loading (only the latest one) not left covering the screen. */
    private final Runnable loadingTimeout = () -> {
        if (loadingView != null) Trouble.note("PLAY", "Loading 30 s with nothing found: put away");
        Lights.notComing(getApplicationContext());
        hideLoading();
    };

    void hideLoading() {
        View v = loadingView;
        loadingView = null;
        if (v != null && v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
    }

    void watch(String type, String id, String title, String poster) {
        Progress.Entry e = new Progress.Entry();
        e.type = type;
        e.metaId = id.contains(":") ? id.substring(0, id.indexOf(':')) : id;
        e.videoId = id;
        e.name = title;
        e.poster = poster;
        watch(e);
    }

    /** Watch, remembered in Continue watching as {@code e} (and opened at its place, when it has one). */
    void watch(final Progress.Entry w) {
        // downloaded: from the TV itself, no sources asked
        Downloads.D got = Downloads.of(this, w.metaId, w.videoId);
        if (got != null && Downloads.state(this, got).done() && new java.io.File(got.file).isFile()) {
            playDownload(got);
            return;
        }
        watch(w, false);
    }

    /** {@code w} downloaded to the TV: its sources found as Watch finds them, the first one kept. */
    void download(final Progress.Entry w) {
        watch(w, true);
    }

    private void playDownload(Downloads.D d) {
        Progress.Entry e = Progress.of(this, d.metaId);
        if (e == null || !d.videoId.equals(e.videoId)) e = d.entry();
        PlayVideo.Item it = new PlayVideo.Item(d.name + (d.what.isEmpty() ? "" : "  ·  " + d.what), android.net.Uri.fromFile(new java.io.File(d.file)).toString(),
                "", getString(R.string.dl_on_tv), false, new java.util.HashMap<>());
        List<PlayVideo.Item> one = new ArrayList<>();
        one.add(it);
        PlayVideo.startSources(act, one, REQ_SOURCES, e);
    }

    private void watch(final Progress.Entry w, final boolean save) {
        final boolean held = !save && loadingView != null && loadingView == heldLoading;
        heldLoading = null;
        final String from = liveFrom;
        liveFrom = null;
        if (!held) PlayVideo.coverWhat = w.what == null ? "" : w.what;
        // add-ons off: a title of Lumen's rows plays from the IPTV, its own copy found by its name
        if (!save && IptvVod.addonsOff(getApplicationContext()) && !IptvVod.is(w.metaId)) {
            iptvWatch(w);
            return;
        }
        final String type = w.type, id = w.videoId, title = w.what.isEmpty() ? w.name : w.name + "  ·  " + w.what, poster = w.poster;
        askedAt = SystemClock.uptimeMillis();
        // the film's picture full screen with Loading while its sources are asked (owner, 2026-11-29)
        if (held) {
            main.removeCallbacks(loadingTimeout);
            main.postDelayed(loadingTimeout, 30_000);
        } else if (!save) showLoading(PlayVideo.coverFor(w));
        else toast(getString(R.string.dl_finding));
        final Context app = getApplicationContext();
        net.execute(() -> {
            List<Stremio.Addon> give = new ArrayList<>();
            for (Stremio.Addon a : Stremio.installed(app)) if (a.serves("stream", type, id)) give.add(a);
            // each add-on on its own thread, its answers kept in the add-ons' order
            final List<List<Stremio.Stream>> per = new ArrayList<>();
            List<java.util.concurrent.Callable<List<Stremio.Stream>>> jobs = new ArrayList<>();
            for (Stremio.Addon a : give) jobs.add(() -> {
                try {
                    List<Stremio.Stream> early = Stremio.readied(a, type, id);
                    return early != null ? early : Stremio.streams(a, type, id);
                } catch (IOException | RuntimeException x) {
                    // which add-on, and why in a few words (never its address: it can hold a key)
                    Trouble.note("SOURCES", a.name + ": " + (x instanceof PlayNet.Failed ? x.getMessage() : x.getClass().getSimpleName()));
                    throw x;
                }
            });
            ExecutorService pool = Compat.pool("play-watch", 4);
            // not held up by the slowest add-on (the owner, 2026-12-22: "que cargue todo más rápido"): once one has
            // a source, the others get 2.5 s more; 20 s at most in all, as before
            List<java.util.concurrent.Future<List<Stremio.Stream>>> fs = new ArrayList<>();
            for (java.util.concurrent.Callable<List<Stremio.Stream>> j : jobs) fs.add(pool.submit(j));
            long end = SystemClock.uptimeMillis() + 20_000, soon = Long.MAX_VALUE;
            // resuming: the add-on it played from last is waited for too, slow as it may be just after Lumen starts
            int mine = -1;
            String lastFile = w.pos > 0 ? Prefs.of(app).getString("last_file:" + id, null) : null;
            if (lastFile != null) {
                String la = lastFile.split("\n", 2)[0];
                for (int i = 0; i < give.size(); i++) if (give.get(i).name.equals(la)) mine = i;
            }
            // the last episode's add-on and release, which goes first whatever the settings say
            final String[] kept4 = type.equals("series") && !save ? keptRelease(app, w.metaId) : null;
            final String how = Prefs.of(app).getString(SourceRules.AUTOPLAY, "first");
            int its = -1;
            for (int i = 0; from != null && i < give.size(); i++) if (give.get(i).name.equals(from)) its = i;
            try {
                while (true) {
                    long now = SystemClock.uptimeMillis();
                    // a game's event: its own add-on's sources are enough (the player's Sources asks the others)
                    if (its >= 0 && fs.get(its).isDone()) {
                        try {
                            if (!fs.get(its).get().isEmpty()) break;
                        } catch (Exception ignored) {
                        }
                    }
                    // the one to play is here already: the others aren't waited for (the owner, 2026-12-28); the player's
                    // Sources asks them when he wants another
                    if (!save && enough(app, fs, give, how, lastFile, kept4)) break;
                    // "any": an add-on has sources and every add-on above it in your order has answered, so the
                    // first in your list is waited for, not cut by a quicker one below it (the owner, 2026-12-24:
                    // Selection, first in the list, never came)
                    boolean all = true, any = false, above = true;
                    for (java.util.concurrent.Future<List<Stremio.Stream>> f : fs) {
                        if (!f.isDone()) {
                            all = false;
                            above = false;
                            continue;
                        }
                        try {
                            if (above && !f.isCancelled() && !f.get().isEmpty()) any = true;
                        } catch (Exception ignored) {
                        }
                    }
                    if (any && soon == Long.MAX_VALUE) soon = now + 2_500;
                    boolean mineDone = mine < 0 || fs.get(mine).isDone();
                    if (all || now >= end || now >= soon && mineDone) break;
                    Thread.sleep(60);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            for (java.util.concurrent.Future<List<Stremio.Stream>> f : fs) {
                try {
                    per.add(f.isDone() && !f.isCancelled() ? f.get() : new ArrayList<>());
                } catch (Exception e) {
                    per.add(new ArrayList<>());
                }
            }
            pool.shutdownNow();
            final List<PlayVideo.Item> links = new ArrayList<>();
            // Settings → Movies → Media: some sources left out, the rest in order; Off, I pick: the list
            final String auto = Prefs.of(app).getString(SourceRules.AUTOPLAY, "first");
            {
                List<Stremio.Stream> kept = SourceRules.apply(app, per, auto.equals("best"), auto.equals(SourceRules.FIRST_BEST));
                per.clear();
                per.add(kept);
            }
            final String not = PlayVideo.nextNot;
            PlayVideo.nextNot = "";
            for (List<Stremio.Stream> l : per) {
                for (Stremio.Stream x : l) {
                    if (x.url.isEmpty() || x.url.equals(not)) continue;
                    PlayVideo.Item it = new PlayVideo.Item(title, x.url, "", x.addon + "  ·  " + x.name.replace('\n', ' '), false, x.headers);
                    it.addon = x.addon;
                    it.name = x.name;
                    it.desc = x.title;
                    it.bytes = x.videoSize;
                    it.pack = packOf(x);
                    it.rel = PlayVideo.relOf(x.filename, x.title, x.name);
                    it.subs = x.subs;
                    links.add(it);
                }
            }
            main.post(() -> {
                if (isDestroyed()) return;
                if (save) {
                    if (links.isEmpty()) {
                        toast(getString(R.string.dl_no_source));
                        return;
                    }
                    try {
                        Downloads.start(app, w, links.get(0));
                        long free = Downloads.free(app);
                        toast(getString(R.string.dl_started, Downloads.size(free)));
                        refreshDownloads();
                    } catch (RuntimeException e) {
                        Trouble.caught("download", e);
                        toast(getString(R.string.dl_refused));
                    }
                    return;
                }
                // the locked ones (a premium add-on's not paid for) last, so the first tried is one that plays
                // a server that keeps failing on this TV after the rest; only where Lumen picks the best, never over
                // "First add-on in my list" (the owner, 2026-12-25)
                if (auto.equals("best")) PlayLog.badLast(app, links);
                PlayVideo.lockedLast(links);
                // an episode: the same release (season pack) the last one played from, first (owner, 2026-12-01); under
                // "First add-on in my list", only your first add-on's (the owner, 2026-12-24)
                boolean sameRelease = false;
                // the source you watched the last episode from wins over "First add-on in my list", from any add-on (the owner,
                // 2026-12-25: the TV still changed it); that rule picks only when nothing was kept
                // the latest from any device (Continue watching's "src") first, else what this TV kept
                if (type.equals("series")) {
                    Progress.Entry had = Progress.of(app, w.metaId);
                    String[] sp = had == null ? new String[0] : had.src.split("\n", -1);
                    if (sp.length == 3 && !sp[0].isEmpty()) {
                        for (int pass = 0; pass < 2 && !sameRelease; pass++) {
                            for (int i = 0; i < links.size(); i++) {
                                PlayVideo.Item it = links.get(i);
                                if (!it.addon.equals(sp[0])) continue;
                                boolean hit = pass == 0 ? !sp[1].isEmpty() && sp[1].equals(it.pack)
                                        : !sp[2].isEmpty() && sp[2].equals(it.rel);
                                if (hit) {
                                    if (i > 0) links.add(0, links.remove(i));
                                    sameRelease = true;
                                    break;
                                }
                            }
                        }
                    }
                }
                String pk = type.equals("series") && !sameRelease ? Prefs.of(app).getString("pack:" + w.metaId, null) : null;
                if (pk != null) {
                    for (int i = 0; i < links.size(); i++) {
                        PlayVideo.Item it = links.get(i);
                        if (!it.pack.isEmpty() && (it.addon + "\n" + it.pack).equals(pk)) {
                            if (i > 0) links.add(0, links.remove(i));
                            sameRelease = true;
                            break;
                        }
                    }
                }
                // no pack: the same add-on's file from the same group ("...-QxR"), as the last episode's (the owner,
                // 2026-12-24: the next episode took another source)
                String rel = type.equals("series") && !sameRelease ? Prefs.of(app).getString("rel:" + w.metaId, null) : null;
                if (rel != null) {
                    for (int i = 0; i < links.size(); i++) {
                        PlayVideo.Item it = links.get(i);
                        String g = it.rel;
                        if (!g.isEmpty() && (it.addon + "\n" + g).equals(rel)) {
                            if (i > 0) links.add(0, links.remove(i));
                            sameRelease = true;
                            break;
                        }
                    }
                }
                if (type.equals("series") && !sameRelease) {
                    Progress.Entry had2 = Progress.of(app, w.metaId);
                    if (had2 != null && !had2.src.isEmpty())
                        Trouble.note("SOURCES", "the last episode's source (" + had2.src.split("\n", -1)[0] + ", " + (had2.src.split("\n", -1).length == 3 ? had2.src.split("\n", -1)[2] : "") + ") not among " + links.size() + "; the first played");
                }
                // Resume: the source it played from last, first, when it's still there; found again even when its
                // add-on words it a little differently this time (seeders, a mark), else told (the owner, 2026-12-25:
                // Continue watching played a 4K film from another add-on after Lumen restarted)
                String was = Prefs.of(app).getString("last_file:" + id, null);
                if (was != null && w.pos > 0 && !links.isEmpty()) {
                    int at = resumeAt(links, was, Prefs.of(app).getString("last_rel:" + id, ""));
                    if (at > 0) links.add(0, links.remove(at));
                    else if (at < 0) {
                        Trouble.note("SOURCES", "resuming: the last source (" + was.split("\n", -1)[0] + ") not among " + links.size() + "; another played");
                        main.post(() -> toast(getString(R.string.last_source_gone)));
                    }
                }
                if (id.equals(goingOn)) {
                    goingOn = "";
                    Trouble.note("NEXT", links.size() + " sources in " + (SystemClock.uptimeMillis() - askedAt) + " ms" + (cancelledAt > askedAt ? ", left with Back" : ""));
                    // none: asked once more, not left on the series' page
                    if (links.isEmpty() && cancelledAt <= askedAt) {
                        main.postDelayed(() -> {
                            if (!isDestroyed() && cancelledAt <= askedAt) watch(w);
                        }, 1500);
                        return;
                    }
                }
                pending = new String[]{type, id, title, poster};
                pendingEntry = w;
                // the best three asked at once, and one whose server is awake goes first when the best is slow
                // (as the phone and the PC); not when resuming, where the same source as last time leads
                // nor for an episode whose release was found: the race would put another before it
                // nor under "First add-on in my list": your first add-on's source plays, not a quicker one (the owner,
                // 2026-12-24: Selection, first, lost to the second)
                if (!save && !sameRelease && w.pos <= 0 && auto.equals("best") && links.size() > 1) {
                    final List<PlayVideo.Item> race = links;
                    net.execute(() -> {
                        SourceRace.order(race);
                        main.post(() -> go(race, auto, type, id, title, poster, w));
                    });
                    return;
                }
                go(links, auto, type, id, title, poster, w);
            });
        });
    }

    /** {add-on, pack, release} of the last episode played of a series, from any device else this TV; null when none's kept. */
    private static String[] keptRelease(Context app, String metaId) {
        Progress.Entry had = Progress.of(app, metaId);
        String[] sp = had == null ? new String[0] : had.src.split("\n", -1);
        if (sp.length == 3 && !sp[0].isEmpty() && (!sp[1].isEmpty() || !sp[2].isEmpty())) return sp;
        String[] pk = Prefs.of(app).getString("pack:" + metaId, "").split("\n", 2), rel = Prefs.of(app).getString("rel:" + metaId, "").split("\n", 2);
        if (pk.length == 2) return new String[]{pk[0], pk[1], rel.length == 2 && rel[0].equals(pk[0]) ? rel[1] : ""};
        return rel.length == 2 ? new String[]{rel[0], "", rel[1]} : null;
    }

    /**
     * Whether the source that will play has come, so nothing more need be waited for: resuming, last time's file; an episode,
     * the last one's release; else, under "First add-on", two that play from the first add-on that has any, every one above
     * it having answered.
     */
    private static boolean enough(Context app, List<java.util.concurrent.Future<List<Stremio.Stream>>> fs, List<Stremio.Addon> give, String how, String lastFile, String[] release) {
        if (lastFile != null) {
            String[] f = lastFile.split("\n", 2);
            for (Stremio.Stream x : of(fs, give, f[0])) if (f.length == 2 && !x.url.isEmpty() && x.title.equals(f[1])) return true;
            return false;
        }
        if (release != null) {
            for (Stremio.Stream x : of(fs, give, release[0])) {
                if (x.url.isEmpty()) continue;
                if (release[1].isEmpty() ? release[2].equals(PlayVideo.relOf(x.filename, x.title, x.name)) : release[1].equals(packOf(x))) return true;
            }
            return false;
        }
        if (!how.equals("first") && !how.equals(SourceRules.FIRST_BEST)) return false;
        for (java.util.concurrent.Future<List<Stremio.Stream>> f : fs) {
            if (!f.isDone()) return false;
            List<Stremio.Stream> l = got(f);
            int n = 0;
            if (!l.isEmpty()) for (Stremio.Stream x : SourceRules.apply(app, java.util.Collections.singletonList(l), false, false))
                if (!x.url.isEmpty() && !SourceRules.locked(x.name + " " + x.title)) n++;
            if (n >= 2) return true;
            // one alone: the others may still be needed after it
            if (n == 1) return false;
        }
        return false;
    }

    private static List<Stremio.Stream> of(List<java.util.concurrent.Future<List<Stremio.Stream>>> fs, List<Stremio.Addon> give, String addon) {
        for (int i = 0; i < fs.size(); i++) if (give.get(i).name.equals(addon) && fs.get(i).isDone()) return got(fs.get(i));
        return new ArrayList<>();
    }

    private static List<Stremio.Stream> got(java.util.concurrent.Future<List<Stremio.Stream>> f) {
        try {
            return f.isCancelled() ? new ArrayList<>() : f.get();
        } catch (InterruptedException | java.util.concurrent.ExecutionException e) {
            return new ArrayList<>();
        }
    }

    /** {@code id}'s sources asked now, Play being near; not with add-ons off, nor for the IPTV's own titles. */
    void soon(String type, String id) {
        Context app = getApplicationContext();
        if (id == null || id.isEmpty() || Stremio.live(type) || IptvVod.is(id) || IptvVod.addonsOff(app)) return;
        // not on the page's own threads: it waits for the add-ons
        new SafeThread(() -> {
            Stremio.ready(app, type, id);
            wake(app, type, id);
        }, "soon").start();
    }

    private static volatile String woken = "";

    /**
     * The one Play will open asked for its first byte too, so a debrid link is already worked out when the player asks (the
     * best quality took longer to open: the owner, 2026-12-28). Only one its service has ready, never one it would have to
     * fetch; and only where the settings say which it is.
     */
    private static void wake(Context app, String type, String id) {
        if (id.equals(woken)) return;
        woken = id;
        String how = Prefs.of(app).getString(SourceRules.AUTOPLAY, "first"), last = Prefs.of(app).getString("last_file:" + id, null);
        boolean first = how.equals("first") || how.equals(SourceRules.FIRST_BEST);
        for (Stremio.Addon a : Stremio.installed(app)) {
            if (!a.serves("stream", type, id)) continue;
            String[] f = last == null ? null : last.split("\n", 2);
            if (f != null ? !f[0].equals(a.name) : !first) continue;
            List<Stremio.Stream> l = Stremio.peek(a, type, id);
            if (l.isEmpty()) continue;
            if (f == null) l = SourceRules.apply(app, java.util.Collections.singletonList(l), false, how.equals(SourceRules.FIRST_BEST));
            for (Stremio.Stream x : l) {
                if (x.url.isEmpty() || f != null && (f.length < 2 || !x.title.equals(f[1]))) continue;
                if (!SourceRules.locked(x.name + " " + x.title) && !SourceRules.waits(x)) SourceRace.answers(x.url, x.headers);
                return;
            }
            if (f == null && !l.isEmpty()) return;
        }
    }

    private Runnable restSoon;

    /** A card of Continue watching rested on: its sources asked, so Resume has them. */
    private void restOn(Progress.Entry e, boolean has) {
        if (restSoon != null) main.removeCallbacks(restSoon);
        restSoon = has ? () -> soon(e.type, e.videoId) : null;
        if (has) main.postDelayed(restSoon, 700);
    }

    private void go(List<PlayVideo.Item> links, String auto, String type, String id, String title, String poster, Progress.Entry w) {
        if (isDestroyed()) return;
        // Back left its Loading meanwhile: nothing opens
        if (cancelledAt > askedAt) {
            hideLoading();
            return;
        }
        {
            {
                // gone once the player is up over it (or the sources page in its place)
                main.postDelayed(this::hideLoading, links.isEmpty() || auto.equals("pick") ? 0 : 1200);
                if (links.isEmpty() || auto.equals("pick")) {
                    Lights.notComing(act);
                    sources(type, id, title, poster);
                } else if (Prefs.of(this).getString(PLAYER, "internal").equals("external")) {
                    external(act, links.get(0));
                } else {
                    PlayVideo.startSources(act, links, REQ_SOURCES, w);
                }
            }
        }
    }

    /**
     * The release a source belongs to, the same for every episode of a season pack: the add-on's binge group, else
     * the torrent's name (the description's first line, the episode's own file name left out).
     */
    static String packOf(Stremio.Stream x) {
        if (!x.bingeGroup.isEmpty()) return "b:" + x.bingeGroup;
        String first = x.title.split("\n")[0].trim();
        if (first.isEmpty() || x.filename.isEmpty() || first.equals(x.filename)) return "";
        // a line naming one episode (S05E10) isn't a pack's
        if (first.matches("(?i).*\\bS\\d{1,2}E\\d{1,3}\\b.*")) return "";
        return "t:" + first;
    }

    /** The player's answer, passed on by the activity it came back to. */
    /** Something was watched: Movies' Continue watching is out of date until it's built again. */
    private boolean watchedSince;

    /** The next episode being found; asked for once more by itself when nothing came. */
    private String goingOn = "";

    private void goOn(Progress.Entry n) {
        PlayVideo.nextUp = null;
        nextAt = SystemClock.uptimeMillis();
        goingOn = n.videoId;
        watch(n);
    }

    void result(int request, int result) {
        if (request == REQ_SOURCES) watchedSince = true;
        // ⏭ in the player: the next episode, its sources found as Watch finds them
        Progress.Entry n = request == REQ_SOURCES ? PlayVideo.takeHanded() : null;
        if (n != null) {
            goOn(n);
            return;
        }
        // none of the first sources played: all of them, to choose from
        if (request == REQ_SOURCES && result == PlayVideo.NONE_PLAYED && pending != null) {
            toast(getString(R.string.play_none_played));
            sources(pending[0], pending[1], pending[2], pending[3]);
        }
    }

    /** A page over the current one; Back returns to where focus was. */
    /** {@code page} in the place of the page on top (one game for another): the one left goes, not kept under it. */
    void replace(View page) {
        if (!stack.isEmpty()) {
            View[] top = stack.pop();
            content.removeView(top[0]);
            stack.push(new View[]{page, top[1]});
            content.addView(page, match());
            page.post(() -> {
                View first = firstFocusable(page);
                if (first != null) first.requestFocus();
            });
            return;
        }
        push(page);
    }

    void push(View page) {
        View top = content.getChildAt(content.getChildCount() - 1);
        View focus = getCurrentFocus();
        uncover();
        if (top != null) top.setVisibility(View.GONE);
        stack.push(new View[]{page, focus});
        inset();
        content.addView(page, match());
        page.post(() -> {
            View first = firstFocusable(page);
            if (first != null) first.requestFocus();
        });
    }

    /** [page], on top, left as Back leaves it. */
    void leave(View page) {
        if (!stack.isEmpty() && stack.peek()[0] == page) {
            hideLoading();
            pop();
        }
    }

    private boolean pop() {
        if (stack.isEmpty()) return false;
        View[] top = stack.pop();
        content.removeView(top[0]);
        inset();
        View under = content.getChildAt(content.getChildCount() - 1);
        if (under != null) under.setVisibility(View.VISIBLE);
        picturesFirst(under);
        if (top[1] != null && top[1].isAttachedToWindow() && top[1].getVisibility() == View.VISIBLE) top[1].requestFocus();
        else if (under != null) {
            // what opened it was made again meanwhile (Sports' cards, each minute): the page's first, not nowhere
            // (focus nowhere, the next Back went out to All apps: owner, 2026-11-29)
            View first = firstFocusable(under);
            if (first != null) first.requestFocus();
        }
        // back on Live TV after the clean-up changed it: read again
        if (stack.isEmpty() && section == LIVE && liveChanged) {
            show(LIVE);
            content.post(() -> {
                View first = firstFocusable(content);
                if (first != null) first.requestFocus();
            });
            return true;
        }
        // back on Movies after watching: Continue watching shows where it was left
        if (stack.isEmpty() && section == DISCOVER && watchedSince) {
            watchedSince = false;
            if (refreshContinue()) return true;
            show(DISCOVER);
            content.post(() -> {
                View first = firstFocusable(content);
                if (first != null) first.requestFocus();
            });
        }
        return true;
    }

    /** Back: the page opened last closes, then focus goes up to the tabs; false when it's time to leave. */
    /** A page's own Back, asked first (a title's trailer full screen: Back shows its page, the owner, 2026-12-05). */
    java.util.function.BooleanSupplier pageBack;

    /**
     * When Back last left a Loading, on any screen of Lumen's: what was asked before it opens nothing after (the
     * owner, 2026-12-24: back on the menu, the film came up two seconds later anyway).
     */
    static volatile long cancelledAt;
    /** When the title now being found was asked for. */
    private long askedAt;
    private static volatile long playOnPageAt;

    /** A title's Loading is up. */
    boolean loading() {
        return loadingView != null;
    }

    boolean back() {
        // Back while a title is being found: left, nothing opens after (the owner, 2026-12-23)
        if (loadingView != null) {
            hideLoading();
            cancelledAt = SystemClock.uptimeMillis();
            Lights.notComing(act);
            return true;
        }
        java.util.function.BooleanSupplier own = pageBack;
        if (own != null && own.getAsBoolean()) return true;
        if (filmOnly && stack.size() <= 1) return false;
        if (pop()) return true;
        // the board with a game previewing: Back stops it there, not out to the tabs (the owner, 2026-12-05)
        if (section == SPORTS && sportsBoard != null && sportsBoard.view().isAttachedToWindow() && sportsBoard.backStops()) return true;
        View f = getCurrentFocus();
        View nav = section >= 0 ? navFor(section) : null;
        // inside home there's no tab of its own: home puts focus back on its tab
        if (f != null && nav != null && !isTop(f)) {
            nav.requestFocus();
            return true;
        }
        return false;
    }

    // ---- Discover ----------------------------------------------------------------------------

    /** "follow": the spotlight stays at the top and shows the title in focus (the owner, 2026-12-05, as Nuvio's). */
    private FrameLayout followHero;
    /** When focus last came to a title (0: none yet on this page); the spotlight turns only till then. */
    private long followedAt;
    /** The modern layout's whole-screen place for the trailer of the title in focus. */
    private FrameLayout followStage;
    private Stremio.Preview followWhat;
    /** A Continue watching title as the spotlight shows it: its picture and logo (IMDb ids), its name, how far. */
    private Stremio.Preview cwPreview(Progress.Entry e) {
        JSONObject o = new JSONObject();
        try {
            o.put("id", e.metaId).put("type", e.type).put("name", e.name).put("poster", e.poster)
                    .put("releaseInfo", (e.what.isEmpty() ? "" : e.what + " · ") + Progress.left(this, e));
            if (e.metaId.startsWith("tt")) o.put("background", "https://images.metahub.space/background/medium/" + e.metaId + "/img")
                    .put("logo", "https://images.metahub.space/logo/medium/" + e.metaId + "/img");
            else if (!e.poster.isEmpty()) o.put("background", e.poster);
        } catch (org.json.JSONException ignored) {
        }
        return new Stremio.Preview(o, e.type);
    }

    /** In the modern layout: {@code p} in the spotlight a moment after focus rests, its trailer behind after the wait. */
    void followTitle(Stremio.Preview p) {
        if (followHero == null || section != DISCOVER) return;
        followWhat = p;
        followedAt = SystemClock.uptimeMillis();
        followSoon(p);
        main.removeCallbacks(stageNow);
        hidePeekCard();
        long wait = peekWait();
        if (wait > 0) main.postDelayed(stageNow, wait);
    }

    /** The trailer of the title in the spotlight, behind everything (a card that doesn't open: Continue watching's). */
    private final Runnable stageNow = this::stageTrailer;

    private void stageTrailer() {
        final Stremio.Preview p = followWhat;
        if (p == null || followStage == null || !followStage.isAttachedToWindow()) return;
        hidePeekCard();
        final int ticket = ++peekTicket;
        final Context app = getApplicationContext();
        net.execute(() -> {
            final String[] t = trailerLink(app, p.raw, p.type, p.id, () -> ticket != peekTicket);
            if (ticket != peekTicket) return;
            // the whole screen behind the rows: at 1080p, and its page carries that very one on
            final String yt = t[0], big = Perf.lowEnd(app) ? null : Trailers.largeUrl(yt), link = big != null ? big : t[1];
            if (link == null) return;
            final PlayVideo.Item tr = new PlayVideo.Item(p.name, link, "", "", false, Trailers.headers(link));
            final String snd = Trailers.soundUrl(yt);
            main.post(() -> {
                if (ticket != peekTicket || followWhat != p) return;
                peekSound = snd;
                playPeek(followStage, tr, null, 0);
                peekTrailerId = p.id;
            });
        });
    }

    /** In the modern layout: a collection's folder in focus, its own picture the whole screen's, its name over it. */
    void followFolder(String cover, String title) {
        if (followHero == null || section != DISCOVER) return;
        main.removeCallbacks(followNow);
        main.removeCallbacks(stageNow);
        main.removeCallbacks(sharpNow);
        followWhat = null;
        followedAt = SystemClock.uptimeMillis();
        hidePeekCard();
        // one of Lumen's own: its colours without its words
        if (screenBack != null && cover != null && cover.startsWith(Shelves.OURS)) art.into(screenBack, Shelves.OURS + "bg/" + cover.substring(Shelves.OURS.length()), 960, true);
        else if (screenBack != null && cover != null && !cover.isEmpty()) art.into(screenBack, cover, Math.min(1280, getResources().getDisplayMetrics().widthPixels));
        followHero.removeAllViews();
        TextView t = Ui.text(this, 34, Ui.heavy, INK);
        t.setText(title);
        t.setShadowLayer(Ui.dpf(8), 0, 0, 0xCC000000);
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        tl.setMargins(Ui.dp(48), 0, Ui.dp(40), Ui.dp(30));
        followHero.addView(t, tl);
        followHero.setVisibility(View.VISIBLE);
    }

    private final Runnable followNow = () -> {
        if (followHero != null && followWhat != null && followHero.isAttachedToWindow()) {
            List<Stremio.Preview> one = new ArrayList<>();
            one.add(followWhat);
            fillHero(followHero, one, 0);
            followHero.setVisibility(View.VISIBLE);
        }
    };

    /** The title shown a moment after focus rests: almost at once when its picture is already here. */
    private void followSoon(Stremio.Preview p) {
        main.removeCallbacks(followNow);
        main.postDelayed(followNow, art.has(Posters.quickest(WidePick.of(this, p)), heroWidth()) ? 90 : 170);
    }

    // ---- what's beside the title in focus, read before it's reached (the owner, 2026-12-26: a picture came
    //      quickly only the second time) --------------------------------------------------------------------

    /** Each poster's title, to know which come next. */
    private final java.util.Map<View, Stremio.Preview> cardOf = new java.util.WeakHashMap<>();

    private void readAround(View card) {
        art.forgetAhead();
        if (!(card.getParent() instanceof ViewGroup)) return;
        ViewGroup strip = (ViewGroup) card.getParent();
        int at = strip.indexOfChild(card);
        // the next two, the one before, then the row under this one
        List<Stremio.Preview> near = new ArrayList<>();
        for (int i : new int[]{at + 1, at + 2, at - 1}) if (i >= 0 && i < strip.getChildCount()) near.add(cardOf.get(strip.getChildAt(i)));
        near.add(cardUnder(strip));
        // every picture first, their words after
        for (Stremio.Preview p : near) if (p != null) art.ahead(Posters.quickest(WidePick.of(this, p)), heroWidth());
        for (Stremio.Preview p : near) readAhead(p);
    }

    /** The first title of the row under this one, or null. */
    private Stremio.Preview cardUnder(View strip) {
        View v = strip;
        for (int up = 0; up < 6 && v.getParent() instanceof ViewGroup; up++) {
            ViewGroup in = (ViewGroup) v.getParent();
            if (in instanceof LinearLayout && ((LinearLayout) in).getOrientation() == LinearLayout.VERTICAL) {
                for (int i = in.indexOfChild(v) + 1; i < in.getChildCount(); i++) {
                    View f = firstFocusable(in.getChildAt(i));
                    if (f != null) return cardOf.get(f);
                }
            }
            v = in;
        }
        return null;
    }

    /** A title's picture, its details and its logo read quietly, so the spotlight has them when it comes to it. */
    private void readAhead(final Stremio.Preview p) {
        if (p == null) return;
        art.ahead(Posters.quickest(WidePick.of(this, p)), heroWidth());
        final String key = p.type + ":" + p.id;
        JSONObject had = heroMeta.get(key);
        if (had != null) {
            art.ahead(logoOf(p, had), Ui.dp(700));
            return;
        }
        if (p.id.startsWith("folder:")) return;
        final Context app = getApplicationContext();
        art.ahead(() -> {
            final JSONObject got = heroDetails(app, p);
            if (got == null) return;
            main.post(() -> {
                if (isDestroyed()) return;
                // asked for by the spotlight itself meanwhile: that one stays
                if (!heroMeta.containsKey(key)) heroMeta.put(key, got);
                art.ahead(logoOf(p, got), Ui.dp(700));
            });
        });
    }

    private static String logoOf(Stremio.Preview p, JSONObject o) {
        String logo = o.optString("logo", "");
        if (logo.isEmpty()) logo = p.raw.optString("logo", "");
        return logo.isEmpty() && p.id.startsWith("tt") ? "https://images.metahub.space/logo/medium/" + p.id + "/img" : logo;
    }

    /** The title the spotlight shows now. */
    private Stremio.Preview heroShown;

    // ---- the spotlight's logo, going on into the title's page: the same drawing, size and place, so it doesn't move and
    //      no plain letters come first (the owner, 2026-12-28) ----------------------------------------------------

    private ImageView heroLogo;
    private String heroLogoId;
    /** What a page opening takes, once: whose it is, the picture, and where it was on the screen: x, y, width, height. */
    static String logoId;
    static android.graphics.Bitmap logoPic;
    static int[] logoAt;

    private void carryLogo(Stremio.Preview p) {
        logoId = null;
        logoPic = null;
        final ImageView v = heroLogo;
        if (v == null || !p.id.equals(heroLogoId) || !v.isShown() || v.getWidth() <= 0 || v.getHeight() <= 0
                || !(v.getDrawable() instanceof android.graphics.drawable.BitmapDrawable)) return;
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        logoAt = new int[]{at[0], at[1], v.getWidth(), v.getHeight()};
        logoPic = ((android.graphics.drawable.BitmapDrawable) v.getDrawable()).getBitmap();
        logoId = p.id;
    }

    /** The largest picture there is, once a title has been stayed on: over the quick one, the same picture sharper. */
    private final Runnable sharpNow = this::sharpen;

    /** The ratings of the title stayed on, read before its page asks for them (the owner, 2026-12-28: they came last). */
    private final Runnable rateNow = this::rateAhead;

    /** The title stayed on has a small picture: a larger one asked for, and over it when it comes (2027-01-02). */
    private final Runnable wideNow = this::widen;

    private void widen() {
        final Stremio.Preview p = heroShown;
        if (p == null || isDestroyed()) return;
        WidePick.ask(getApplicationContext(), p, url -> {
            if (heroShown != p || screenBack == null || !screenBack.isAttachedToWindow() || isDestroyed()) return;
            main.removeCallbacks(sharpNow);
            art.into(screenBack, Posters.bestFor(url, heroWidth()), heroWidth(), true);
        });
    }

    private void rateAhead() {
        final Stremio.Preview p = heroShown;
        if (p == null || isDestroyed()) return;
        final Context app = getApplicationContext();
        if (Mdblist.key(app).isEmpty()) return;
        JSONObject o = heroMeta.get(p.type + ":" + p.id);
        final String id = imdbOf(p, o != null ? o : p.raw);
        if (id.isEmpty() || Mdblist.here(id) != null) return;
        // on its own: behind the pictures of every title beside it, it came after the page had opened
        new SafeThread(() -> Mdblist.ratings(app, id, p.type), "ratings ahead").start();
    }

    /** A title's IMDb id, from its own or its details; "" when not known yet. */
    static String imdbOf(Stremio.Preview p, JSONObject o) {
        for (String id : new String[]{p.id, o.optString("imdb_id"), o.optString("id")}) if (id.startsWith("tt")) return id;
        return "";
    }

    private void sharpen() {
        if (heroShown == null || screenBack == null || !screenBack.isAttachedToWindow()) return;
        String bg = WidePick.of(this, heroShown);
        if ((Posters.quickest(bg) + "@" + heroWidth()).equals(screenBack.getTag())) art.into(screenBack, Posters.bestFor(bg, heroWidth()), heroWidth(), true);
    }

    private View discover() {
        ScrollView sv = scroller();
        LinearLayout col = column(sv);
        final Context app = getApplicationContext();
        // the modern view: the spotlight fixed at the top showing the title in focus, the rows moving under it
        // (the owner, 2026-12-05, as Nuvio's); or as chosen under the banner
        // add-ons off for Movies: the IPTV's own rows and its Continue watching, nothing else (the owner, 2026-12-23)
        final boolean onlyIptv = IptvVod.addonsOff(app);
        // with TMDB, Lumen's own rows and spotlight even with add-ons off: the IPTV plays them (the owner, 2026-12-23)
        final boolean lumenRows = !onlyIptv || Tmdb.on(app) && IptvVod.lumenRows(app);
        // the names' index made ahead, so the first Play and search are quick
        // on a thread of its own: on the IPTV's worker it held the rows back, "Loading" with no percent (the owner,
        // 2026-12-23)
        if (onlyIptv) new SafeThread(() -> IptvVod.warm(app)).start();
        final boolean follow = (banner(app).equals("follow") || view(app).equals("modern") && !banner(app).equals("off"))
                && !Shelves.off(app).contains("hero") && lumenRows;
        followHero = follow ? new FrameLayout(this) : null;
        followedAt = 0;
        fitted = null;
        net.execute(() -> {
            List<Stremio.Addon> list = onlyIptv ? new ArrayList<>() : Stremio.installed(app);
            final List<Progress.Entry> going = new ArrayList<>(Progress.shown(app));
            // add-ons off with Lumen's rows: what was watched from them stays (played from the IPTV)
            if (onlyIptv && !lumenRows) going.removeIf(e -> !IptvVod.is(e.metaId));
            main.post(() -> {
                if (isDestroyed()) return;
                int rows = 0;
                // up top, as Nuvio and Vesper: one title large (its picture, logo, what it is, Play, More info)
                final FrameLayout heroBox = follow ? followHero : new FrameLayout(this);
                // as Nuvio's: the spotlight takes the screen's top three fifths, edge to edge
                if (!follow) col.addView(heroBox, lp(-1, Ui.dp(heroH()), -(whole ? EDGE_WHOLE : 40), -36, whole ? 0 : -40, 14));
                heroBox.setVisibility(View.GONE);
                if (!going.isEmpty() && !Shelves.off(app).contains("continue")) continueRow(col, going);
                // Down pressed before the rows were there: the first card, once they're laid out
                if (wantFirstCard) col.post(() -> {
                    if (wantFirstCard && !isDestroyed() && section == DISCOVER) firstCard();
                });
                // downloads are for the phone and tablet app, not the TV (owner, 2026-11-29)
                if (Downloads.ON_THIS_DEVICE) downloadsRow(col);
                // where the spotlight's picture ends: at the first catalog row (Popular movies)
                topEnd = going.isEmpty() ? heroBox : col.getChildAt(col.getChildCount() - 1);
                // the first catalog add-on (Cinemeta) as Vesper's rows: popular films, popular series, then the rest of it
                List<Object[]> leadRows = new ArrayList<>(), more = new ArrayList<>();
                Stremio.Addon lead = null;
                for (Stremio.Addon a : list) {
                    for (Stremio.Catalog k : a.catalogs) {
                        if (!k.browsable()) continue;
                        if (lead == null) lead = a;
                        (a == lead ? leadRows : more).add(new Object[]{a, k});
                    }
                }
                java.util.Collections.sort(leadRows, (x, y) -> {
                    Stremio.Catalog a = (Stremio.Catalog) x[1], b = (Stremio.Catalog) y[1];
                    int r = Integer.compare(rank(a.name), rank(b.name));
                    return r != 0 ? r : Integer.compare(kind(a.type), kind(b.type));
                });
                // with the Vesper account's TMDB key: Vesper's own rows, as its Home has them; the add-ons' after.
                // Each row has a key: OK held on a poster moves the row, or hides it (as Vesper's Customize)
                boolean tmdb = Tmdb.on(app) && lumenRows;
                final List<String> keys = new ArrayList<>();
                final java.util.Map<String, Runnable> build = new java.util.HashMap<>();
                // each row's name, kept for Settings → Movies → Movies rows (the owner, 2026-12-07)
                final java.util.Map<String, String> names = new java.util.LinkedHashMap<>();
                if (tmdb) {
                    if (!banner(app).equals("off") && !Shelves.off(app).contains("hero")) tmdbHero(heroBox);
                    for (final Tmdb.List_ r : Tmdb.ROWS) {
                        final String key = "tmdb:" + getResources().getResourceEntryName(r.title);
                        keys.add(key);
                        names.put(key, named(key, getString(r.title)));
                        build.put(key, () -> tmdbRow(col, r, key));
                    }
                    more.addAll(0, leadRows);
                    leadRows.clear();
                } else if (!leadRows.isEmpty() && !banner(app).equals("off") && !Shelves.off(app).contains("hero")) movieHero(heroBox, (Stremio.Addon) leadRows.get(0)[0], (Stremio.Catalog) leadRows.get(0)[1]);
                for (final Object[] r : leadRows) {
                    final Stremio.Catalog k = (Stremio.Catalog) r[1];
                    final String key = ((Stremio.Addon) r[0]).url + "|" + k.type + "|" + k.id;
                    keys.add(key);
                    names.put(key, named(key, rowTitle(k)) + "  ·  " + ((Stremio.Addon) r[0]).name + kindName(k.type));
                    build.put(key, () -> row(col, (Stremio.Addon) r[0], k, null, named(key, rowTitle(k)), key));
                }
                for (final Object[] r : more) {
                    final Stremio.Catalog k = (Stremio.Catalog) r[1];
                    final String key = ((Stremio.Addon) r[0]).url + "|" + k.type + "|" + k.id;
                    if (keys.contains(key)) continue;
                    keys.add(key);
                    names.put(key, named(key, (k.name.isEmpty() ? k.id : k.name) + "  ·  " + ((Stremio.Addon) r[0]).name) + kindName(k.type));
                    build.put(key, () -> row(col, (Stremio.Addon) r[0], k, null, named(key, (k.name.isEmpty() ? k.id : k.name) + "  ·  " + ((Stremio.Addon) r[0]).name), key));
                }
                // the phone's collections, each a row of folders, where its order puts them
                final boolean starting = Shelves.starting(app);
                int lead2 = 0;
                for (final JSONObject cl : onlyIptv ? new ArrayList<JSONObject>() : Shelves.collections(app)) {
                    final String key = "col:" + cl.optString("id");
                    if (keys.contains(key)) continue;
                    // the starting ones: Discover and Platform Streaming first, Genres and Decades a few rows down
                    if (starting) keys.add(Math.min(keys.size(), lead2 < 2 ? lead2 : lead2 + 3), key);
                    else keys.add(key);
                    lead2++;
                    names.put(key, named(key, cl.optString("title", "").replace("\u200e", "").trim()));
                    build.put(key, () -> collectionRow(col, cl, key));
                }
                // the sagas: films and series in order, and how far along (the owner, 2027-01-01)
                if (!onlyIptv && !Profiles.kids(app) && Prefs.of(app).getBoolean(SAGAS_ROW, false)) {
                    keys.add(Math.min(keys.size(), starting ? 2 : 1), SAGAS);
                    names.put(SAGAS, named(SAGAS, getString(R.string.sagas)));
                    build.put(SAGAS, () -> sagas(col));
                }
                // someone new, with no TMDB key: one card says what a free one brings
                if (!onlyIptv && Shelves.offered(app)) {
                    keys.add(Math.min(keys.size(), 1), "col:setup");
                    names.put("col:setup", getString(R.string.col_start_title));
                    build.put("col:setup", () -> startNote(col));
                }
                // the IPTV's own movies and series, when chosen in Settings → Movies (owner, 2026-12-01)
                // the provider's own rows only where Lumen's aren't (no TMDB key): its catalogs' names aren't Lumen's
                if (IptvVod.on(app) && !(onlyIptv && tmdb)) {
                    for (final String key : new String[]{"iptv:movies", "iptv:series"}) {
                        keys.add(key);
                        names.put(key, getString(key.endsWith("series") ? R.string.iptv_row_series : R.string.iptv_row_movies));
                        // Lumen's catalog off: the provider's own, as rows, a grid or a list (the owner, 2026-12-23)
                        build.put(key, () -> {
                            String v = Prefs.of(app).getString(IptvVod.VIEW, "rows");
                            if (onlyIptv && key.endsWith("movies")) iptvViewBar(col, v);
                            if (onlyIptv && !v.equals("rows")) iptvAll(col, key.endsWith("series"), v.equals("list"));
                            else iptvRow(col, key.endsWith("series"), key);
                        });
                    }
                }
                keepRowNames(names);
                // add-ons off: the IPTV's rows always, even ones hidden before in Movies rows (the owner, 2026-12-23:
                // Movies said "No add-ons yet" with nothing of the IPTV's)
                rowKeys = onlyIptv ? new ArrayList<>(keys) : orderRows(keys);
                for (String key : rowKeys) {
                    if (rows++ >= ROWS_MAX * 3) break;
                    build.get(key).run();
                }
                if (rows == 0 && onlyIptv) empty(col, getString(R.string.iptv_none_title), getString(R.string.iptv_none_body),
                        getString(R.string.iptv_none_settings), () -> host.settings("movies"));
                else if (rows == 0) empty(col, getString(R.string.play_no_addons), getString(R.string.play_no_addons_body),
                        getString(R.string.play_add_addon), () -> show(ADDONS));
            });
        });
        if (follow) {
            // the spotlight fixed at the top, the rows moving under it
            topEnd = null;
            LinearLayout page = new LinearLayout(this);
            page.setOrientation(LinearLayout.VERTICAL);
            // as tall as leaves the row under it room for its posters, their names and years, whole (the owner,
            // 2026-12-05: Continue watching's lines were cut at the foot of the screen)
            float screenDp = getResources().getDisplayMetrics().heightPixels / Ui.dpf(1);
            int rowDp = Math.round(Math.max(posterW(this), cwPosterW(this)) * (landscape(this) ? 1f : 1.5f)) + 128;
            int heroDp = Math.max(200, Math.min(Math.round(heroH() * 0.9f), Math.round(screenDp - rowDp)));
            page.addView(followHero, lp(-1, Ui.dp(heroDp), -(whole ? EDGE_WHOLE : 40), -36, whole ? 0 : -40, 4));
            // the rows placed by Up and Down alone (a row at a time under the spotlight), never nudged as focus
            // moves along one: that nudge was the names and years going up and down
            if (sv instanceof Smooth.Vertical) ((Smooth.Vertical) sv).manual = true;
            // the row in focus always ends at the very foot of the screen, its names at the edge (the owner,
            // 2026-12-05): the spotlight takes the rest, fitted once the first row is laid out
            sv.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
                // (not the page before, drawn over this one while it's made)
                if (!sv.isAttachedToWindow() || sv.getRootView() != content.getRootView() || !isInside(sv, content)) return;
                // the row fitted grew once its posters came: fitted again (some sat a little high)
                if (fitted != null) {
                    if (fitted.getHeight() != fittedH && fitted.getHeight() > 0) fitRow(fitted);
                    return;
                }
                for (int i = 0; i < col.getChildCount(); i++) {
                    View b0 = col.getChildAt(i);
                    java.util.ArrayList<View> fs = new java.util.ArrayList<>();
                    if (b0.getVisibility() == View.VISIBLE && b0 instanceof ViewGroup) b0.addFocusables(fs, View.FOCUS_DOWN);
                    if (!fs.isEmpty() && b0.getHeight() > 0) {
                        fitRow(b0);
                        break;
                    }
                }
            });
            // whatever way focus reaches a row (Up from a collection went by Android's own search, the row left
            // where the collection had put it: the owner, 2026-12-07), that row is fitted to the foot
            sv.getViewTreeObserver().addOnGlobalFocusChangeListener((was, now) -> {
                if (now == null || !sv.isAttachedToWindow() || !isInside(now, col)) return;
                View row = now;
                while (row.getParent() instanceof View && row.getParent() != col) row = (View) row.getParent();
                if (row.getParent() == col && row != fitted) fitRow(row);
            });
            page.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
            if (!whole || !view(this).equals("modern")) {
                screenBack = null;
                return page;
            }
            // over the whole screen, its picture the whole screen's, top to bottom, behind the words and the rows
            // (the owner, 2026-12-05: in a box it looked cut, theirs is whole), changing with the title in focus
            FrameLayout full = new FrameLayout(this);
            screenBack = new ImageView(this);
            screenBack.setScaleType(ImageView.ScaleType.CENTER_CROP);
            full.addView(screenBack, match());
            // where a title's trailer plays, over its picture, the whole screen (the owner, 2026-12-05, as Nuvio's:
            // the card opens, the trailer is behind everything)
            followStage = new FrameLayout(this);
            full.addView(followStage, match());
            View shade = new View(this);
            shade.setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                    new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x00050506, 0x1A050506, 0x99050506, 0xE6050506}),
                    new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xD9050506, 0x66050506, 0x00050506})}));
            full.addView(shade, match());
            full.addView(page, match());
            return full;
        }
        if (!whole) {
            screenBack = null;
            return sv;
        }
        // full screen, as Nuvio: the spotlight's picture fills the whole screen behind the rows,
        // darker towards the bottom and the left where the words are, so no part of it is bare black
        // the picture runs edge to edge from the top down to where Popular movies starts (owner,
        // 2026-11-28), fading into the black there, and scrolls with the page
        FrameLayout page = new FrameLayout(this);
        final FrameLayout layer = new FrameLayout(this);
        screenBack = new ImageView(this);
        screenBack.setScaleType(ImageView.ScaleType.CENTER_CROP);
        layer.addView(screenBack, match());
        // the two fades in one view, drawn once (fewer full-screen layers: lighter on a TV)
        View shade = new View(this);
        shade.setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x00050506, 0x00050506, 0x66050506, 0xFF050506}),
                new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xB3050506, 0x4D050506, 0x00050506})}));
        layer.addView(shade, match());
        page.addView(layer, new FrameLayout.LayoutParams(-1, 0, Gravity.TOP));
        page.addView(sv, match());
        final LinearLayout c = col;
        final android.view.ViewTreeObserver.OnGlobalLayoutListener sized = () -> {
            View end = topEnd;
            int h = end == null || end.getParent() != c || end.getVisibility() == View.GONE ? 0 : end.getBottom();
            FrameLayout.LayoutParams l = (FrameLayout.LayoutParams) layer.getLayoutParams();
            if (l.height != h) {
                l.height = h;
                layer.setLayoutParams(l);
            }
        };
        final android.view.ViewTreeObserver.OnScrollChangedListener scrolled = () -> layer.setTranslationY(-sv.getScrollY());
        // only while on screen: a page left behind mustn't stay held by the window (and its pictures with it)
        page.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                v.getViewTreeObserver().addOnGlobalLayoutListener(sized);
                v.getViewTreeObserver().addOnScrollChangedListener(scrolled);
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                v.getViewTreeObserver().removeOnGlobalLayoutListener(sized);
                v.getViewTreeObserver().removeOnScrollChangedListener(scrolled);
            }
        });
        return page;
    }

    /** Back to the tab's own page: whatever was opened over it (a game, its preview) goes. */
    void dropPages() {
        if (stack.isEmpty()) return;
        Object[] k = kept.get(section);
        if (k != null) restore(section, (View) k[1]);
        else show(section);
    }

    /** Live TV's search for channels (the list's top row). */
    void findChannels() {
        push(findPage(LIVE));
    }

    /**
     * Back from the full screen with focus nowhere (the game page's list made again meanwhile): onto the page on
     * top, not out to home's apps (the owner, 2026-12-05: Back from a game went to the start of the app).
     */
    boolean refocus() {
        View under = content == null ? null : content.getChildAt(content.getChildCount() - 1);
        // a page that names where focus goes back to (a game: its picture), else its first thing
        View first = under != null && under.getTag() instanceof View && ((View) under.getTag()).isShown() ? (View) under.getTag()
                : under == null ? null : firstFocusable(under);
        if (first == null) return false;
        first.requestFocus();
        return true;
    }

    /** The tab's own page in view (no game, search or list opened over it). */
    boolean atTop() {
        return stack.isEmpty();
    }

    private LivePage livePage;

    /** Nothing previewing out of sight (All apps, another app): its connection let go. */
    /**
     * How long a card or the spotlight waits before its moment of film: longer just after a film closed, so the
     * film's decoder is let go before another starts (the owner, 2026-12-24: after a film, home stopped drawing
     * while the remote still moved its focus, on two onn TVs).
     */
    private long peekWait() {
        long wait = Prefs.of(this).getInt(PEEK_MS, PEEK_DEFAULT);
        if (wait <= 0) return wait;
        long since = SystemClock.uptimeMillis() - PlayVideo.closedAt;
        return since < 10_000 ? Math.max(wait, 10_000 - since) : wait;
    }

    void quiet() {
        // put away: the film moment playing over a card, and the one being readied, stop
        try {
            hidePeekCard();
            dropPre();
        } catch (RuntimeException ignored) {
        }
        if (livePage != null) livePage.quiet();
    }

    /** The Sports page shown last, for Left back onto its sport. */
    private SportsPage sportsPage;

    /** Left on Sports' games at their edge: onto the sport chosen in the column. */
    boolean leftToSport(View f) {
        return section == SPORTS && stack.isEmpty() && sportsPage != null && sportsPage.leftToSport(f);
    }

    /** Movies' rows (the spotlight first), for Up / Down a row at a time. */
    private LinearLayout discoverCol;

    /**
     * Up / Down on Movies' page: to the row above or below the one in focus, onto its card nearest
     * across. False when it isn't Movies' page, or there's no row that way (Up from the top: the tabs).
     */
    boolean rowStep(View f, boolean down) {
        LinearLayout col = discoverCol;
        if (section != DISCOVER || !stack.isEmpty() || col == null || f == null || !col.isAttachedToWindow()) return false;
        View block = f;
        while (block != null && block.getParent() != col) block = block.getParent() instanceof View ? (View) block.getParent() : null;
        if (block == null) return false;
        // a poster or line that says which is under or over it (the provider's Grid and List): that one, not the
        // next block (the owner, 2026-12-23: Down went to Series, Up to the top)
        int nid = down ? f.getNextFocusDownId() : f.getNextFocusUpId();
        if (nid != View.NO_ID) {
            View n = col.findViewById(nid);
            if (n != null && n.isShown()) {
                n.requestFocus();
                return true;
            }
        }
        // in a grid: the line under or over first, inside it
        for (View x = f; x != null && x != block; x = x.getParent() instanceof View ? (View) x.getParent() : null) {
            if (x instanceof PlayerPanels.FlowRow) {
                View n = android.view.FocusFinder.getInstance().findNextFocus((ViewGroup) x, f, down ? View.FOCUS_DOWN : View.FOCUS_UP);
                if (n != null) {
                    n.requestFocus();
                    return true;
                }
                break;
            }
        }
        int i = col.indexOfChild(block);
        int[] at = new int[2];
        f.getLocationOnScreen(at);
        int x = at[0] + f.getWidth() / 2;
        for (int j = i + (down ? 1 : -1); j >= 0 && j < col.getChildCount(); j += down ? 1 : -1) {
            View b = col.getChildAt(j);
            if (b.getVisibility() != View.VISIBLE || !(b instanceof ViewGroup)) continue;
            java.util.ArrayList<View> all = new java.util.ArrayList<>();
            b.addFocusables(all, View.FOCUS_DOWN);
            if (all.isEmpty()) continue;
            // the nearest across that's on screen; else the first on screen; else the first
            View best = null, firstShown = null;
            int bestD = Integer.MAX_VALUE, w = getResources().getDisplayMetrics().widthPixels;
            for (View v : all) {
                v.getLocationOnScreen(at);
                boolean shown = at[0] + v.getWidth() > 0 && at[0] < w;
                if (!shown) continue;
                if (firstShown == null) firstShown = v;
                int d = Math.abs(at[0] + v.getWidth() / 2 - x);
                if (d < bestD) {
                    bestD = d;
                    best = v;
                }
            }
            View go = best != null ? best : firstShown != null ? firstShown : all.get(0);
            go.requestFocus(down ? View.FOCUS_DOWN : View.FOCUS_UP);
            // the spotlight fixed at the top: the row gone to put right under it, one row at a time (the owner,
            // 2026-12-05, as Nuvio's)
            if (followHero != null) fitRow(b);
            return true;
        }
        return false;
    }

    /** The row the modern layout last fitted to the foot of the screen. */
    private View fitted;
    private int fittedH;

    /**
     * The modern layout: {@code b} (a row, its name above it when it has one) put at the top of the page under the
     * spotlight, and the spotlight as tall as leaves it exactly room, so its posters' names touch the screen's foot
     * and nothing of the next row shows.
     */
    private void fitRow(final View b) {
        if (followHero == null || !(b.getParent() instanceof ViewGroup) || !(b.getParent().getParent() instanceof ScrollView)) return;
        fitted = b;
        fittedH = b.getHeight();
        final ViewGroup c = (ViewGroup) b.getParent();
        final ScrollView sv = (ScrollView) c.getParent();
        int i = c.indexOfChild(b);
        View top = i > 0 && c.getChildAt(i - 1) instanceof TextView ? c.getChildAt(i - 1) : b;
        // the room under the last line of the posters' names (the strip's padding) left off
        int rowH = b.getBottom() - top.getTop() - Ui.dp(18);
        View page = (View) sv.getParent();
        int pageH = page.getHeight();
        // room below the last rows, so they too go up under the spotlight: the collections, last, couldn't, and the
        // row before them showed over the spotlight (the owner, 2026-12-07)
        if (c.getPaddingBottom() < pageH) c.setPadding(c.getPaddingLeft(), c.getPaddingTop(), c.getPaddingRight(), pageH);
        ViewGroup.LayoutParams hl = followHero.getLayoutParams();
        int mt = hl instanceof ViewGroup.MarginLayoutParams ? ((ViewGroup.MarginLayoutParams) hl).topMargin + ((ViewGroup.MarginLayoutParams) hl).bottomMargin : 0;
        // each row at the foot by its own height, as it was (the owner, 2026-12-21: the other way looked worse)
        // never so short that what it's about loses its lines
        int want = Math.max(Ui.dp(250), pageH - rowH - mt);
        if (Math.abs(hl.height - want) > 2) {
            final int from = hl.height;
            android.animation.ValueAnimator va = android.animation.ValueAnimator.ofInt(from, want);
            va.setDuration(220);
            va.setInterpolator(new android.view.animation.DecelerateInterpolator());
            va.addUpdateListener(an -> {
                followHero.getLayoutParams().height = (int) an.getAnimatedValue();
                followHero.requestLayout();
                // the row kept at its place as the spotlight grows or shrinks over it: its name was left above the
                // screen after a collection (the owner, 2026-12-21)
                sv.post(() -> {
                    if (fitted == b) sv.scrollTo(0, Math.max(0, top.getTop()));
                });
            });
            va.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(android.animation.Animator an) {
                    sv.post(() -> {
                        if (fitted == b) sv.smoothScrollTo(0, Math.max(0, top.getTop()));
                    });
                }
            });
            va.start();
        }
        // where the row stands once laid out again, not where it stood before the spotlight changed
        sv.post(() -> sv.smoothScrollTo(0, Math.max(0, top.getTop())));
    }

    /**
     * Left / Right in Movies' grid: the title before or after in the catalog, across the end of a line onto the
     * next (the owner, 2026-12-05: Right at a line's end jumped about); at the very first or last, it stays.
     */
    boolean gridStep(View f, boolean right) {
        if (f == null || !(f.getParent() instanceof PlayerPanels.FlowRow)) return false;
        PlayerPanels.FlowRow g = (PlayerPanels.FlowRow) f.getParent();
        if (!g.justify) return false;
        int i = g.indexOfChild(f) + (right ? 1 : -1);
        if (i >= 0 && i < g.getChildCount()) g.getChildAt(i).requestFocus(right ? View.FOCUS_RIGHT : View.FOCUS_LEFT);
        // at the first, Left still opens the menu
        return i >= 0 || right;
    }

    /** Movies full screen: the spotlight's picture, behind the whole page. */
    private ImageView screenBack;
    private View topEnd;

    // ---- Movies' rows: your order, and the ones you hid (OK held on a poster) ----------------------

    private static final String ROW_ORDER = "movies_row_order", ROW_HIDDEN = "movies_row_hidden";
    private List<String> rowKeys = new ArrayList<>();

    private static final String ROW_NAMES = "movies_row_names", ROW_KNOWN = "movies_row_known";

    /** A catalog's kind after its name, so two of the same name (films, series) tell apart. */
    private String kindName(String type) {
        return type.equals("movie") ? "  ·  " + getString(R.string.rows_films) : type.equals("series") ? "  ·  " + getString(R.string.rows_series) : "";
    }

    /** Every row's name as Movies last had them, for Settings → Movies → Movies rows. */
    private void keepRowNames(java.util.Map<String, String> names) {
        JSONObject o = new JSONObject();
        try {
            for (java.util.Map.Entry<String, String> e : names.entrySet()) o.put(e.getKey(), e.getValue());
        } catch (JSONException ignored) {
        }
        Prefs.of(this).edit().putString(ROW_NAMES, o.toString()).apply();
    }

    /**
     * An add-on's catalog not seen before comes in hidden, to be switched on in Settings → Movies → Movies rows (the
     * owner, 2026-12-07: rows he never put there). The first time, every row there is known and stays as it is.
     */
    private void hideNewRows(List<String> keys) {
        android.content.SharedPreferences sp = Prefs.of(this);
        java.util.Set<String> known = new java.util.HashSet<>(sp.getStringSet(ROW_KNOWN, java.util.Collections.<String>emptySet()));
        java.util.Set<String> hidden = new java.util.HashSet<>(sp.getStringSet(ROW_HIDDEN, java.util.Collections.<String>emptySet()));
        boolean first = known.isEmpty(), changed = false;
        List<String> phone = Shelves.layout(this);
        // the rows the phone's layout places, found once: asked again for every new row, for every one of the
        // phone's, it froze a Fire TV Stick on Movies (the owner, 2026-12-14: "Lumen stopped answering")
        java.util.Set<String> placedRows = null;
        for (String k : keys) {
            if (known.add(k)) {
                changed = true;
                // one he put on this TV himself shows (the owner, 2026-12-14: four added, none in Movies)
                if (first || !k.contains("|") || fromHere(k)) continue;
                if (placedRows == null) {
                    placedRows = new java.util.HashSet<>();
                    for (String x : phone) {
                        String t = Shelves.mine(x, keys);
                        if (t != null) placedRows.add(t);
                    }
                }
                // an add-on's catalog only; one the phone's layout already places is left to it
                if (!placedRows.contains(k)) hidden.add(k);
            }
        }
        if (changed) sp.edit().putStringSet(ROW_KNOWN, known).putStringSet(ROW_HIDDEN, hidden).apply();
    }

    /** Settings → Movies → Movies rows: each row with its switch, and ▲ ▼ to move it, in a list that stays open. */
    void rowsChooser(final Runnable after) {
        final java.util.Map<String, String> names = new java.util.LinkedHashMap<>();
        try {
            JSONObject o = new JSONObject(Prefs.of(this).getString(ROW_NAMES, "{}"));
            java.util.Iterator<String> it = o.keys();
            while (it.hasNext()) {
                String k = it.next();
                names.put(k, o.optString(k, ""));
            }
        } catch (JSONException ignored) {
        }
        if (names.isEmpty()) {
            toast(getString(R.string.rows_open_movies));
            return;
        }
        final java.util.Set<String> hidden = new java.util.HashSet<>(Prefs.of(this).getStringSet(ROW_HIDDEN, java.util.Collections.<String>emptySet()));
        List<String> order = fullOrder(new ArrayList<>(names.keySet()), hidden);
        RowsChooser.show(act, getString(R.string.set_movie_rows), order, names, hidden, (o, h) -> {
            // the order here is the TV's own from now on, before the phone's
            Prefs.of(this).edit().putString(ROW_ORDER, android.text.TextUtils.join("\n", o)).putBoolean(ROW_OWN, true)
                    .putStringSet(ROW_HIDDEN, new java.util.HashSet<>(h)).apply();
            // Movies built again once the keys rest, not at every press: ▲ held down built it over and over and Lumen
            // ran out of memory and started again (the owner, 2026-12-14)
            main.removeCallbacks(rowsSettled);
            rowsAfter = after;
            main.postDelayed(rowsSettled, 1500);
        });
    }

    private Runnable rowsAfter;
    private final Runnable rowsSettled = () -> {
        looksChanged();
        if (rowsAfter != null) rowsAfter.run();
    };

    /** How many rows show, of all there are, for Settings. */
    String rowsShown() {
        try {
            JSONObject o = new JSONObject(Prefs.of(this).getString(ROW_NAMES, "{}"));
            java.util.Set<String> hidden = Prefs.of(this).getStringSet(ROW_HIDDEN, java.util.Collections.<String>emptySet());
            int all = o.length(), on = 0;
            java.util.Iterator<String> it = o.keys();
            while (it.hasNext()) if (!hidden.contains(it.next())) on++;
            return all == 0 ? "" : getString(R.string.rows_shown, on, all);
        } catch (JSONException e) {
            return "";
        }
    }

    /** Set once the rows were ordered in Settings → Movies → Movies rows: the TV's order goes before the phone's. */
    private static final String ROW_OWN = "movies_row_order_own";

    /** Every row in order, the hidden ones too; {@code hidden} gets the ones the phone took off. */
    private List<String> fullOrder(List<String> keys, java.util.Set<String> hidden) {
        List<String> out = new ArrayList<>();
        String[] mine = Prefs.of(this).getString(ROW_ORDER, "").split("\n");
        boolean own = Prefs.of(this).getBoolean(ROW_OWN, false);
        if (own) for (String k : mine) if (keys.contains(k) && !out.contains(k)) out.add(k);
        // the phone's order and the rows it took off, when it has set them (Lumen sync)
        List<String> phone = Shelves.layout(this);
        if (!phone.isEmpty()) {
            // read loosely: another device can write an add-on's link a little otherwise (a slash, its
            // /manifest.json, its ?…), and a row taken off there stayed here (the owner, 2026-12-03)
            for (String k : Shelves.off(this)) {
                String t = Shelves.mine(k, keys);
                if (t != null && !own) hidden.add(t);
            }
            java.util.Set<String> his = new java.util.HashSet<>();
            for (String k : phone) {
                String t = Shelves.mine(k, keys);
                if (t != null) his.add(t);
                if (t != null && !out.contains(t)) out.add(t);
            }
            // the phone's rows and no others (the owner, 2026-12-07: synced from the iPhone, the TV kept every other
            // row on): one the phone hasn't got (the TV's own, an add-on only here) hidden, until set on here
            // (a collection and an add-on's catalog put on this TV itself excepted: the owner, 2026-12-14)
            if (!own) for (String k : keys) if (!his.contains(k) && !k.startsWith("col:") && !k.equals(SAGAS) && !fromHere(k)) hidden.add(k);
        }
        for (String k : mine) if (keys.contains(k) && !out.contains(k)) out.add(k);
        // new to an order already made: near the top, where it's found, not under everything
        if (keys.contains(SAGAS) && !out.contains(SAGAS) && !out.isEmpty()) out.add(1, SAGAS);
        for (String k : keys) if (!out.contains(k)) out.add(k);
        return out;
    }

    private List<String> orderRows(List<String> keys) {
        hideNewRows(keys);
        java.util.Set<String> hidden = new java.util.HashSet<>(Prefs.of(this).getStringSet(ROW_HIDDEN, java.util.Collections.<String>emptySet()));
        List<String> out = fullOrder(keys, hidden);
        // every row in order, shown or not: for the phone's page of Movies rows
        Prefs.of(this).edit().putString(ROW_FULL, android.text.TextUtils.join("\n", out)).apply();
        out.removeAll(hidden);
        // a TV's memory holds this many rows of posters at most: a layout from another device with every
        // list on (the PC's 89, owner 2026-12-03: "ran out of memory") keeps its first ones
        if (out.size() > MAX_ROWS) out = new ArrayList<>(out.subList(0, MAX_ROWS));
        return out;
    }

    private static final int MAX_ROWS = 24;
    private static final String ROW_FULL = "movies_row_full";

    /** Movies' rows for the phone's page: [{key, name, own, on}] in order (the owner, 2026-12-14). */
    static org.json.JSONArray rowsForPhone(Context c) {
        org.json.JSONArray out = new org.json.JSONArray();
        try {
            JSONObject names = new JSONObject(Prefs.of(c).getString(ROW_NAMES, "{}"));
            java.util.Set<String> hidden = Prefs.of(c).getStringSet(ROW_HIDDEN, java.util.Collections.<String>emptySet());
            List<String> order = new ArrayList<>();
            for (String k : Prefs.of(c).getString(ROW_FULL, "").split("\n")) if (!k.isEmpty() && names.has(k)) order.add(k);
            java.util.Iterator<String> it = names.keys();
            while (it.hasNext()) {
                String k = it.next();
                if (!order.contains(k)) order.add(k);
            }
            for (String k : order) {
                String own = Shelves.name(c, k);
                out.put(new JSONObject().put("key", k).put("name", names.optString(k)).put("own", own == null ? "" : own).put("on", !hidden.contains(k)));
            }
        } catch (JSONException ignored) {
        }
        return out;
    }

    /** The phone's page saved: the order, which show, and names given; the TV's own from now on. */
    static void rowsFromPhone(Context c, org.json.JSONArray rows) {
        List<String> order = new ArrayList<>();
        java.util.Set<String> hidden = new java.util.HashSet<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject r = rows.optJSONObject(i);
            if (r == null || r.optString("key").isEmpty()) continue;
            String k = r.optString("key");
            order.add(k);
            if (!r.optBoolean("on", true)) hidden.add(k);
            String own = Shelves.name(c, k), want = r.optString("own", "").trim();
            if (!want.equals(own == null ? "" : own)) Shelves.rename(c, k, want);
        }
        Prefs.of(c).edit().putString(ROW_ORDER, android.text.TextUtils.join("\n", order)).putBoolean(ROW_OWN, true)
                .putStringSet(ROW_HIDDEN, hidden).putString(ROW_FULL, android.text.TextUtils.join("\n", order)).apply();
        HomeFeeds.forget(HomeFeeds.MOVIES);
    }

    /**
     * OK held on a title in Movies: what to do with the title (the owner, 2027-01-01: it was all about moving the row,
     * "para una película no me importa moverla"): its page, planned, watched, another of the Library's lists. The row's
     * own things are behind the last line, where there's a row ({@code key}).
     */
    private void titleMenu(final Stremio.Preview p, final String key) {
        final boolean kept = !p.id.startsWith("iptv:") && (p.type.equals("movie") || p.type.equals("series") || p.type.equals("anime")) && !Profiles.kids(getApplicationContext());
        if (kept && p.id.startsWith("tmdb:")) {
            asImdb(p, q -> {
                if (!q.id.startsWith("tmdb:")) titleMenu(q, key);
                else titleMenuOn(q, key, false, null, false);
            });
            return;
        }
        final Context app = getApplicationContext();
        net.execute(() -> {
            ShelfRules.Title is = null;
            boolean seen = false;
            if (kept) {
                for (ShelfRules.Title t : ShelfRules.all(app, CalendarData.read(app), CalendarData.key(java.util.Calendar.getInstance()))) if (t.id.equals(p.id)) is = t;
                seen = Seen.done(Seen.of(app, p.id));
            }
            final String list = is == null ? null : is.list;
            final boolean was = seen;
            main.post(() -> {
                if (!isDestroyed()) titleMenuOn(p, key, kept, list, was);
            });
        });
    }

    private void titleMenuOn(final Stremio.Preview p, final String key, boolean kept, final String list, final boolean seen) {
        final android.app.Dialog d = new android.app.Dialog(act, android.R.style.Theme_Translucent_NoTitleBar);
        LinearLayout box = menuBox(p.name, list == null ? getString(R.string.cw_choose) : getString(R.string.title_on_list, LibraryPage.name(this, list)));
        View first = menuRow(box, getString(R.string.cw_details), () -> {
            d.dismiss();
            hidePeekCard();
            details(p);
        });
        if (kept) {
            final String plan = LibraryPage.name(this, ShelfRules.PLAN);
            final boolean planned = ShelfRules.PLAN.equals(list);
            menuRow(box, getString(planned ? R.string.title_plan_off : R.string.title_plan, plan), () -> {
                d.dismiss();
                ShelfRules.put(this, p.id, p.type, p.name, p.poster, planned ? ShelfRules.OFF : ShelfRules.PLAN);
                notice(planned ? getString(R.string.lib_unsaved) : plan);
            });
            if (p.type.equals("movie")) menuRow(box, getString(seen ? R.string.saga_unmark : R.string.cw_mark_watched), () -> {
                d.dismiss();
                Seen.mark(this, p.id, p.id, !seen);
                if (!seen) Progress.forget(this, p.id);
                notice(getString(seen ? R.string.ep_mark_unwatched : R.string.ep_mark_watched));
                if (!seen && !refreshContinue()) watchedSince = true;
            });
            menuRow(box, getString(R.string.title_lists), () -> {
                d.dismiss();
                LibraryPage.move(this, p.id, p.type, p.name, p.poster, null);
            });
        }
        if (key != null && rowKeys.contains(key)) menuRow(box, getString(R.string.title_row), () -> {
            d.dismiss();
            rowMenu(key);
        });
        showMenu(d, box, first);
    }

    private void rowMenu(final String key) {
        final int i = rowKeys.indexOf(key);
        if (i < 0) return;
        String[] items = {getString(R.string.row_up), getString(R.string.row_down), getString(R.string.move_top), getString(R.string.move_bottom),
                getString(R.string.row_hide), getString(R.string.row_reset)};
        new AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(R.string.row_title)
                .setItems(items, (d, w) -> {
                    List<String> o = new ArrayList<>(rowKeys);
                    if (w == 4) {
                        java.util.Set<String> h = new java.util.HashSet<>(Prefs.of(this).getStringSet(ROW_HIDDEN, new java.util.HashSet<>()));
                        h.add(key);
                        Prefs.of(this).edit().putStringSet(ROW_HIDDEN, h).apply();
                    } else if (w == 5) {
                        Prefs.of(this).edit().remove(ROW_ORDER).remove(ROW_HIDDEN).apply();
                    } else {
                        o.remove(key);
                        int j = w == 0 ? Math.max(0, i - 1) : w == 1 ? Math.min(o.size(), i + 1) : w == 2 ? 0 : o.size();
                        o.add(j, key);
                        Prefs.of(this).edit().putString(ROW_ORDER, android.text.TextUtils.join("\n", o)).apply();
                    }
                    show(DISCOVER);
                })
                .setNegativeButton(R.string.play_cancel, null)
                .show();
    }

    /** A row's name as the phone gave it (Customize there), else its own. */
    private String named(String key, String own) {
        String n = Shelves.name(this, key);
        return n == null ? own : n;
    }

    /** The one notice about the starting collections: what they are, and how to have them. OK: its choices. */
    private void startNote(LinearLayout col) {
        View r = listRow(getString(R.string.col_start_title), getString(R.string.col_start_sub), Shelves.OURS + "latest-movies", () -> {
            final String[] pick = {getString(R.string.col_start_phone), getString(R.string.col_start_type), getString(R.string.col_start_no)};
            new android.app.AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle(R.string.col_start_how)
                    .setItems(pick, (d, w) -> {
                        if (w == 0) openPhone();
                        else if (w == 1) typeTmdbKey();
                        else {
                            Prefs.of(this).edit().putBoolean(Shelves.START_NOTE_OFF, true).apply();
                            looksChanged();
                        }
                    }).show();
        });
        col.addView(r, lp(-1, -2, 0, 0, 40, 22));
    }

    private void typeTmdbKey() {
        final android.widget.EditText in = new android.widget.EditText(act);
        in.setSingleLine(true);
        in.setHint(R.string.ws_tmdb_hint);
        new android.app.AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(R.string.ws_tmdb_key).setMessage(R.string.col_start_steps).setView(in)
                .setPositiveButton(R.string.set_save, (d, x) -> {
                    Tmdb.setKey(this, in.getText().toString().trim());
                    if (Tmdb.on(this)) looksChanged();
                })
                .setNegativeButton(R.string.play_cancel, null).show();
    }

    /** A collection from the phone: its name, then its folders' covers; OK opens a folder's titles. */
    private void collectionRow(LinearLayout col, final JSONObject cl, String key) {
        List<JSONObject> fs = Shelves.folders(cl);
        if (fs.isEmpty()) return;
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        String title = named(key, cl.optString("title", "").replace("\u200e", "").trim());
        if (!title.isEmpty()) {
            TextView t = rowTitleView();
            t.setText(title);
            block.addView(t, lp(-1, -2, 4, 0, 0, 8));
        }
        HorizontalScrollView hs = new Smooth.Horizontal(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipToPadding(false);
        hs.setClipChildren(false);
        LinearLayout strip = new LinearLayout(this);
        strip.setClipChildren(false);
        // with no name over it, only the room a card needs to grow in focus
        strip.setPadding(Ui.dp(4), Ui.dp(title.isEmpty() ? 8 : 14), Ui.dp(40), Ui.dp(22));
        // a poster growing in focus draws into the padding (its name and time under it were cut)
        strip.setClipToPadding(false);
        for (final JSONObject f : fs) {
            JSONObject o = new JSONObject();
            try {
                boolean poster = "POSTER".equalsIgnoreCase(f.optString("tileShape"));
                o.put("id", "folder:" + f.optString("id")).put("name", f.optString("title")).put("poster", f.optString("coverImageUrl", ""))
                        .put("posterShape", poster ? "poster" : "landscape");
            } catch (org.json.JSONException ignored) {
            }
            final View card = poster(new Stremio.Preview(o, "movie"), () -> push(folderPage(f)), f.optBoolean("hideTitle", false) && !f.optString("coverImageUrl", "").isEmpty() ? false : true);
            // a folder is a door, not a title: it grows in focus (to see where one is), but no title's card
            // opens over it after a while (owner, 2026-12-01)
            final View.OnFocusChangeListener grows = card.getOnFocusChangeListener();
            final String cover = f.optString("coverImageUrl", ""), fname = f.optString("title");
            card.setOnFocusChangeListener((v, has) -> {
                if (grows != null) grows.onFocusChange(v, has);
                main.removeCallbacks(peekCard);
                dropPre();
                // the modern layout: its own picture behind everything (the owner, 2026-12-05)
                if (has) followFolder(cover, fname);
            });
            // its animation in focus, as Nuvio's (Netflix's, HBO Max's…)
            if (f.optBoolean("focusGifEnabled", false) && card instanceof LinearLayout && ((LinearLayout) card).getChildAt(0) instanceof FrameLayout)
                FocusGif.attach(this, card, (FrameLayout) ((LinearLayout) card).getChildAt(0), f.optString("focusGifUrl", ""));
            strip.addView(card);
        }
        hs.addView(strip);
        block.addView(hs);
        block.setTag("collection");
        col.addView(block, lp(-1, -2, 0, 0, 0, 22));
    }

    private static final String SAGAS = "sagas";
    /** The sagas as a row in Movies too, off at first: they're in its menu (Settings, Movies). */
    static final String SAGAS_ROW = "movies_sagas_row";
    /** Switched in Settings: one hidden before among the rows shows again. */
    void sagasRowSet(boolean on) {
        java.util.Set<String> h = new java.util.HashSet<>(Prefs.of(this).getStringSet(ROW_HIDDEN, java.util.Collections.<String>emptySet()));
        if (on && h.remove(SAGAS)) Prefs.of(this).edit().putStringSet(ROW_HIDDEN, h).apply();
        looksChanged();
    }

    /** The sagas' row counted again (a saga's page closed). */
    Runnable sagaRow;

    private void sagas(LinearLayout col) {
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        String title = named(SAGAS, getString(R.string.sagas));
        if (!title.isEmpty()) {
            TextView t = rowTitleView();
            t.setText(title);
            block.addView(t, lp(-1, -2, 4, 0, 0, 8));
        }
        HorizontalScrollView hs = new Smooth.Horizontal(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipToPadding(false);
        hs.setClipChildren(false);
        final LinearLayout strip = new LinearLayout(this);
        strip.setClipChildren(false);
        strip.setClipToPadding(false);
        strip.setPadding(Ui.dp(4), Ui.dp(title.isEmpty() ? 8 : 14), Ui.dp(40), Ui.dp(22));
        final int w = 196;
        // its room kept while its cards are made
        strip.setMinimumHeight(Ui.dp(w * 9 / 16f + 36));
        hs.addView(strip);
        block.addView(hs);
        block.setTag("collection");
        col.addView(block, lp(-1, -2, 0, 0, 0, 22));
        SagaPage.fill(this, strip, w);
        sagaRow = () -> {
            if (strip.getParent() != null) SagaPage.fill(this, strip, w);
        };
    }

    /** A collection's folder opened: its titles in rows of posters, more as you go down. */
    private View folderPage(final JSONObject f) {
        final ScrollView sv = new ScrollView(this);
        final LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(40), Ui.dp(30), Ui.dp(40), Ui.dp(40));
        col.setClipChildren(false);
        TextView t = Ui.text(this, 26, Ui.heavy, INK);
        t.setText(f.optString("title"));
        col.addView(t, lp(-1, -2, 0, 0, 0, 16));
        final TextView wait = Ui.text(this, 13, Ui.regular, FAINT);
        wait.setText(Tmdb.on(this) ? getString(R.string.play_loading) : getString(R.string.shelf_needs_tmdb));
        col.addView(wait);
        sv.addView(col);
        final Context app = getApplicationContext();
        // more as you go down (owner, 2026-12-01: it stopped at the first page)
        org.json.JSONArray src = f.optJSONArray("sources");
        final int[] skips = new int[src == null ? 0 : src.length()];
        final int[] page = {0};
        final boolean[] busyMore = {false}, end = {false};
        final java.util.Set<String> seen = new java.util.HashSet<>();
        final int per = Math.max(3, (getResources().getDisplayMetrics().widthPixels - Ui.dp(80)) / Ui.dp(posterW(this) + 8));
        final LinearLayout[] line = {null};
        final int[] inLine = {0};
        final Runnable more = new Runnable() {
            @Override
            public void run() {
                if (busyMore[0] || end[0]) return;
                busyMore[0] = true;
                final int pg = ++page[0];
                net.execute(() -> {
                    final List<Stremio.Preview> got = Shelves.titles(app, f, pg, skips);
                    final String why = pg == 1 && got.isEmpty() ? Shelves.whyEmpty(app, f) : null;
                    main.post(() -> {
                        busyMore[0] = false;
                        if (isDestroyed()) return;
                        int added = 0;
                        for (final Stremio.Preview p : got) {
                            if (!seen.add(p.id)) continue;
                            if (line[0] == null || inLine[0] >= per) {
                                line[0] = new LinearLayout(PlayHub.this);
                                line[0].setClipChildren(false);
                                line[0].setClipToPadding(false);
                                col.addView(line[0], lp(-1, -2, 0, 0, 0, 10));
                                inLine[0] = 0;
                            }
                            line[0].addView(poster(p, () -> picked(p), Prefs.of(PlayHub.this).getBoolean(NAMES_KEY, true)));
                            inLine[0]++;
                            added++;
                        }
                        if (pg == 1) {
                            if (added == 0) wait.setText(why != null ? why : getString(R.string.shelf_empty));
                            else {
                                col.removeView(wait);
                                // the first title in focus: the page opened empty, and focus had landed wherever
                                // Android put it, often the third line's fourth (the owner, 2026-12-21)
                                sv.post(() -> {
                                    if (!sv.isAttachedToWindow() || sv.getVisibility() != View.VISIBLE) return;
                                    View first = firstFocusable(col);
                                    if (first != null) {
                                        first.requestFocus();
                                        sv.scrollTo(0, 0);
                                    }
                                });
                            }
                        }
                        if (added == 0 || pg >= 30) end[0] = true;
                        // kept two screens ahead, so going down never waits on a page (the owner, 2026-12-14: it
                        // stopped at the end, five seconds)
                        if (!end[0]) sv.post(() -> {
                            if (sv.getScrollY() + sv.getHeight() * 3 > col.getHeight()) run();
                        });
                    });
                });
            }
        };
        more.run();
        sv.getViewTreeObserver().addOnScrollChangedListener(() -> {
            View last = col.getChildAt(col.getChildCount() - 1);
            if (last != null && sv.getScrollY() + sv.getHeight() * 3 > last.getBottom()) more.run();
        });
        // focus in the last three lines asks for more too (a TV moves by focus, the scroll follows)
        col.getViewTreeObserver().addOnGlobalFocusChangeListener((was, now) -> {
            if (now == null) return;
            for (int i = Math.max(0, col.getChildCount() - 3); i < col.getChildCount(); i++) {
                if (isInside(now, col.getChildAt(i))) {
                    more.run();
                    return;
                }
            }
        });
        return sv;
    }

    private static final int HERO_H = 340;

    private int heroH() {
        float screen = getResources().getDisplayMetrics().heightPixels / Ui.dpf(1);
        // the classic view: a little lower, so Continue watching sits higher and the picture ends under it, before
        // the next row (the owner, 2026-12-05, from the TV not updated)
        float part = whole ? (view(this).equals("classic") ? 0.5f : 0.62f) : 0.55f;
        return Math.max(260, Math.round(screen * part));
    }
    static final int EDGE_WHOLE = 26;

    /** A row's title, as Nuvio's and Vesper's: bold, larger, a little arrow after it. */
    private TextView rowTitleView() {
        TextView t = Ui.text(this, 17, Ui.heavy, INK);
        t.setCompoundDrawablePadding(Ui.dp(8));
        // a row given no name (an invisible mark, as Nuvio does it): no line kept for it either
        t.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence x, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence x, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(android.text.Editable e) {
                String v = e.toString().replace("\u200e", "");
                int dot = v.indexOf("  ·  ");
                boolean none = (dot >= 0 ? v.substring(0, dot) : v).trim().isEmpty();
                t.setVisibility(none ? View.GONE : View.VISIBLE);
            }
        });
        return t;
    }

    /** Vesper's spotlight buttons: Play white with dark words, More info glass; the ring when in focus. */
    /**
     * A spotlight button in a colour, a white line round it in focus so it's seen where one is (owner,
     * 2026-12-01: More info, Library and Search the colour of Play, Library in gold).
     */
    private void colour(final View b, final int c, final float radius) {
        final boolean light = (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)) > 170;
        final int ink = light ? 0xFF0A0A0A : INK;
        if (b instanceof TextView) ((TextView) b).setTextColor(ink);
        if (b instanceof ImageView) ((ImageView) b).setColorFilter(ink);
        b.setBackground(pill(c, radius));
        b.setOnFocusChangeListener((v, has) -> {
            GradientDrawable g = pill(has ? Ui.mix(c, 0xFFFFFFFF, 0.18f) : c, radius);
            if (has) g.setStroke(Ui.dp(2), 0xFFFFFFFF);
            b.setBackground(g);
            v.animate().scaleX(has ? 1.06f : 1f).scaleY(has ? 1.06f : 1f).setDuration(140).start();
        });
    }

    /** The hero from TMDB's trending: the week's titles, each with its logo when TMDB has one. */
    private void tmdbHero(final FrameLayout box) {
        final Context app = getApplicationContext();
        net.execute(() -> {
            final List<Stremio.Preview> picks = new ArrayList<>();
            try {
                for (Stremio.Preview p : Tmdb.list(app, Tmdb.HERO, 1)) {
                    if (picks.size() >= Tmdb.HERO_COUNT) break;
                    if (p.raw.optString("background", "").isEmpty()) continue;
                    String logo = Tmdb.logo(app, p.id);
                    try {
                        if (!logo.isEmpty()) p.raw.put("logo", logo);
                    } catch (org.json.JSONException ignored) {
                    }
                    picks.add(p);
                }
            } catch (IOException | RuntimeException e) {
                return;
            }
            if (picks.isEmpty()) return;
            main.post(() -> {
                if (isDestroyed()) return;
                box.setVisibility(View.VISIBLE);
                // the spotlight came after the rows: the page back to its top, so it's seen whole
                for (android.view.ViewParent v = box.getParent(); v != null; v = v.getParent()) {
                    if (v instanceof ScrollView) {
                        final ScrollView sv = (ScrollView) v;
                        if (sv.getScrollY() < Ui.dp(HERO_H + 260)) sv.post(() -> sv.scrollTo(0, 0));
                        break;
                    }
                }
                final int[] at = {0};
                final boolean follows = box == followHero;
                if (!follows || followWhat == null) fillHero(box, picks, 0);
                if (follows && picks.size() > 1) readAhead(picks.get(1));
                final Runnable turn = new Runnable() {
                    @Override
                    public void run() {
                        if (isDestroyed() || !box.isAttachedToWindow()) return;
                        // it turns also with a button on it in focus (owner, 2026-12-01: it never moved, as
                        // Play has focus when Movies opens); the same button stays in focus
                        // the spotlight that shows the title in focus turns too once the remote has rested
                        // 12 s (the owner, 2026-12-22: it showed one or two and stopped)
                        // once down in the rows it shows the title in focus and stays on it: it turns only at the
                        // start, before a title had focus, or with the spotlight's own buttons in focus (the owner,
                        // 2026-12-23: it moved on while he was on a film)
                        boolean turn = follows ? (followedAt == 0 || box.hasFocus()) && peekPlayer == null : banner(PlayHub.this).equals("changes");
                        if (turn && picks.size() > 1) {
                            at[0] = (at[0] + 1) % picks.size();
                            fillHero(box, picks, at[0]);
                            if (follows) readAhead(picks.get((at[0] + 1) % picks.size()));
                        }
                        box.postDelayed(this, 10_000);
                    }
                };
                box.postDelayed(turn, 10_000);
                // the page kept and shown again: the spotlight turns again
                box.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                    @Override
                    public void onViewAttachedToWindow(View v) {
                        box.removeCallbacks(turn);
                        box.postDelayed(turn, 10_000);
                    }

                    @Override
                    public void onViewDetachedFromWindow(View v) {
                        box.removeCallbacks(turn);
                    }
                });
            });
        });
    }

    /** A row of Vesper's catalog, a page at a time as it's scrolled. */
    /** The IPTV list's newest movies or series in a row; OK plays a film, or lists a series' episodes. */
    private void iptvRow(LinearLayout col, final boolean series, final String key) {
        final LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        TextView t = rowTitleView();
        t.setText(named(key, getString(series ? R.string.iptv_row_series : R.string.iptv_row_movies)));
        block.addView(t, lp(-1, -2, 4, 0, 0, 8));
        HorizontalScrollView hs = new Smooth.Horizontal(this);
        hs.setClipToPadding(false);
        hs.setClipChildren(false);
        final LinearLayout strip = new LinearLayout(this);
        strip.setClipChildren(false);
        strip.setPadding(Ui.dp(4), Ui.dp(14), Ui.dp(40), Ui.dp(22));
        strip.setClipToPadding(false);
        TextView wait = Ui.text(this, 12, Ui.regular, FAINT);
        wait.setText(R.string.iptv_loading);
        strip.addView(wait);
        // how far it is, every half second while it reads (the owner, 2026-12-23)
        final Runnable tick = new Runnable() {
            @Override
            public void run() {
                if (isDestroyed() || wait.getParent() == null) return;
                String p = IptvVod.progress(PlayHub.this);
                wait.setText(p.isEmpty() ? getString(R.string.iptv_loading) : getString(R.string.iptv_loading_short) + "  " + p);
                main.postDelayed(this, 500);
            }
        };
        main.postDelayed(tick, 500);
        hs.addView(strip);
        block.addView(hs);
        col.addView(block, lp(-1, -2, 0, 0, 0, 22));
        final Context app = getApplicationContext();
        // its own worker: reading a big catalog can take a while, and Sports' games and the rest share net
        vod.execute(() -> {
            final List<Stremio.Preview> got = IptvVod.titles(app, series);
            // the provider's own catalogs, a row each under this one, in the languages kept (the owner, 2026-12-23)
            final List<String[]> cs = IptvVod.categories(app, series);
            final List<List<Stremio.Preview>> inCs = new ArrayList<>();
            for (String[] k : cs) inCs.add(IptvVod.inCategory(app, k[1]));
            main.post(() -> {
                if (isDestroyed()) return;
                strip.removeAllViews();
                if (got.isEmpty()) {
                    // add-ons off and nothing came: said, not an empty screen (the owner, 2026-12-23)
                    if (IptvVod.addonsOff(app) && !series) {
                        TextView none = Ui.text(PlayHub.this, 14, Ui.regular, FAINT);
                        none.setText(R.string.iptv_none_body);
                        strip.addView(none);
                        return;
                    }
                    col.removeView(block);
                    return;
                }
                noPeek = true;
                fillIptv(strip, sorted(got), key);
                focusFirstOf(strip);
                int at = col.indexOfChild(block) + 1;
                for (int n = 0; n < cs.size() && at > 0 && col.getChildCount() < MAX_ROWS + 4; n++) {
                    if (inCs.get(n).isEmpty()) continue;
                    col.addView(iptvCatRow(cs.get(n)[2], inCs.get(n), key), at++, lp(-1, -2, 0, 0, 0, 22));
                }
                noPeek = false;
            });
        });
    }

    /** After the view is changed: the first title in focus, not the tabs at the top (the owner, 2026-12-23). */
    private boolean focusIptvFirst;

    /** One small key at the top of the provider's own Movies: how they show, Rows, Grid or List, in a short list. */
    private void iptvViewBar(LinearLayout col, final String now) {
        LinearLayout bar = new LinearLayout(this);
        bar.setPadding(Ui.dp(4), 0, 0, Ui.dp(10));
        final String[] keys = {"rows", "grid", "list"};
        final String[] names = {getString(R.string.iptv_view_rows), getString(R.string.iptv_view_grid), getString(R.string.iptv_view_list)};
        int at = java.util.Arrays.asList(keys).indexOf(now);
        TextView b = button("\u25A6  " + names[Math.max(0, at)] + "  \u25BE", false, () -> new android.app.AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                .setSingleChoiceItems(names, Math.max(0, at), (d, k) -> {
                    d.dismiss();
                    if (keys[k].equals(now)) return;
                    Prefs.of(this).edit().putString(IptvVod.VIEW, keys[k]).apply();
                    focusIptvFirst = true;
                    looksChanged();
                }).show());
        small(b);
        bar.addView(b);
        // as the phone has them at the top (the owner, 2026-12-23): search, the order, the languages kept
        bar.addView(small(button("\u2315  " + getString(R.string.iptv_key_search), false, () -> show(SEARCH))));
        final String[] sorts = {"new", "az", "year"};
        final String[] sortNames = {getString(R.string.iptv_sort_new), getString(R.string.iptv_sort_az), getString(R.string.iptv_sort_year)};
        final int so = Math.max(0, java.util.Arrays.asList(sorts).indexOf(Prefs.of(this).getString(IptvVod.SORT, "new")));
        bar.addView(small(button("\u21C5  " + sortNames[so] + "  \u25BE", false, () -> new android.app.AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                .setSingleChoiceItems(sortNames, so, (d, k) -> {
                    d.dismiss();
                    if (k == so) return;
                    Prefs.of(this).edit().putString(IptvVod.SORT, sorts[k]).apply();
                    focusIptvFirst = true;
                    looksChanged();
                }).show())));
        java.util.Set<String> kept = IptvVod.langs(this);
        bar.addView(small(button("\u2691  " + (kept.isEmpty() ? getString(R.string.set_iptv_langs_all) : android.text.TextUtils.join(", ", kept)), !kept.isEmpty(), this::iptvLanguages)));
        col.addView(bar, lp(-1, -2, 0, 0, 0, 0));
    }

    private TextView small(TextView b) {
        b.setTextSize(11);
        b.setPadding(Ui.dp(14), Ui.dp(7), Ui.dp(14), Ui.dp(7));
        return b;
    }

    /** The provider's films in the order chosen at the top: newest (as they come), by name, by year. */
    private List<Stremio.Preview> sorted(List<Stremio.Preview> l) {
        String how = Prefs.of(this).getString(IptvVod.SORT, "new");
        List<Stremio.Preview> out = new ArrayList<>(l);
        if (how.equals("az")) java.util.Collections.sort(out, (a, b) -> withoutMark(a.name).compareToIgnoreCase(withoutMark(b.name)));
        else if (how.equals("year")) java.util.Collections.sort(out, (a, b) -> b.year.compareTo(a.year));
        return out;
    }

    /** The languages kept, chosen from the top of the provider's Movies, as in Settings → Movies. */
    private void iptvLanguages() {
        toast(getString(R.string.iptv_langs_wait));
        final Context app = getApplicationContext();
        net.execute(() -> {
            final java.util.LinkedHashMap<String, Integer> all = IptvVod.languages(app);
            main.post(() -> {
                if (isDestroyed()) return;
                if (all.isEmpty()) {
                    toast(getString(R.string.iptv_langs_none));
                    return;
                }
                final String[] codes = all.keySet().toArray(new String[0]);
                final String[] labels = new String[codes.length];
                final boolean[] on = new boolean[codes.length];
                final java.util.Set<String> now = IptvVod.langs(app);
                for (int i = 0; i < codes.length; i++) {
                    labels[i] = (codes[i].isEmpty() ? "" : codes[i] + "  \u00b7  ") + VodLang.name(this, codes[i]) + "  (" + all.get(codes[i]) + ")";
                    on[i] = now.contains(codes[i]);
                }
                new android.app.AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                        .setTitle(R.string.iptv_langs_title)
                        .setMultiChoiceItems(labels, on, (d, i, v) -> on[i] = v)
                        .setPositiveButton(android.R.string.ok, (d, x) -> {
                            java.util.Set<String> keep = new java.util.HashSet<>();
                            for (int i = 0; i < codes.length; i++) if (on[i]) keep.add(codes[i]);
                            IptvVod.setLangs(app, keep);
                            looksChanged();
                        })
                        .setNeutralButton(R.string.set_iptv_langs_all, (d, x) -> {
                            IptvVod.setLangs(app, new java.util.HashSet<>());
                            looksChanged();
                        })
                        .setNegativeButton(R.string.play_cancel, null).show();
            });
        });
    }

    /** The first title of a list just laid out in focus, once, after the view was changed. */
    private void focusFirstOf(ViewGroup g) {
        if (!focusIptvFirst) return;
        focusIptvFirst = false;
        g.post(() -> {
            View f = firstFocusable(g);
            if (f != null) f.requestFocus();
        });
    }

    /** "EN - Dune (2021) 4K" as "Dune (2021) 4K": the provider's language mark said apart. */
    private static String withoutMark(String name) {
        return name == null ? "" : name.replaceFirst("^\\s*[\\[(|]?\\s*[A-Za-z]{2,7}\\s*[\\])|:\\-\u2013]+\\s*", "").trim();
    }

    /** All the newest of the provider's films or series at once: posters filling the screen's width (Grid), or one under another with its poster, name, language and year (List). */
    private void iptvAll(LinearLayout col, final boolean series, final boolean list) {
        final LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        TextView t = rowTitleView();
        t.setText(getString(series ? R.string.iptv_row_series : R.string.iptv_row_movies));
        block.addView(t, lp(-1, -2, 4, 0, 0, 8));
        final TextView wait = Ui.text(this, 12, Ui.regular, FAINT);
        wait.setText(R.string.iptv_loading);
        block.addView(wait);
        col.addView(block, lp(-1, -2, 0, 0, 0, 22));
        // how far it is, as the rows say it (the owner, 2026-12-23)
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (isDestroyed() || wait.getParent() == null) return;
                String pr = IptvVod.progress(PlayHub.this);
                wait.setText(pr.isEmpty() ? getString(R.string.iptv_loading) : getString(R.string.iptv_loading_short) + "  " + pr);
                main.postDelayed(this, 500);
            }
        }, 500);
        final Context app = getApplicationContext();
        vod.execute(() -> {
            final List<Stremio.Preview> got = sorted(IptvVod.titles(app, series));
            main.post(() -> {
                if (isDestroyed()) return;
                block.removeView(wait);
                if (got.isEmpty()) {
                    col.removeView(block);
                    return;
                }
                if (list) {
                    View before = null;
                    for (int i = 0; i < got.size() && i < 80; i++) {
                        final Stremio.Preview p = got.get(i);
                        String lang = VodLang.of(p.name, null);
                        String sub = (lang.isEmpty() ? "" : lang) + (p.year.isEmpty() ? "" : (lang.isEmpty() ? "" : "  \u00b7  ") + p.year);
                        View line = iptvLine(withoutMark(p.name), sub, p.poster, () -> details(p));
                        // one at a time up and down, never jumping past one (the owner, 2026-12-23)
                        line.setId(View.generateViewId());
                        if (before != null) {
                            before.setNextFocusDownId(line.getId());
                            line.setNextFocusUpId(before.getId());
                        }
                        line.setNextFocusLeftId(line.getId());
                        line.setNextFocusRightId(line.getId());
                        before = line;
                        block.addView(line);
                    }
                    focusFirstOf(block);
                    return;
                }
                // as many posters a line as the screen's width holds (the owner, 2026-12-23: the whole screen)
                // a poster's real width, its margins too, measured: the lines were half the screen
                boolean named = Prefs.of(this).getBoolean(NAMES_KEY, true);
                View probe = poster(got.get(0), () -> { }, named);
                probe.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
                int each = probe.getMeasuredWidth();
                if (probe.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                    ViewGroup.MarginLayoutParams m = (ViewGroup.MarginLayoutParams) probe.getLayoutParams();
                    each += m.leftMargin + m.rightMargin;
                }
                if (each <= 0) each = Ui.dp(posterW(this)) + Ui.dp(22);
                int width = col.getWidth() > 0 ? col.getWidth() : getResources().getDisplayMetrics().widthPixels - Ui.dp(120);
                final int across = Math.max(4, (width - Ui.dp(8)) / each);
                final int most = Math.min(got.size(), Math.min(72, across * 8));
                final View[] cells = new View[most];
                LinearLayout line = null;
                for (int i = 0; i < most; i++) {
                    if (i % across == 0) {
                        line = new LinearLayout(this);
                        line.setClipChildren(false);
                        line.setPadding(Ui.dp(4), Ui.dp(10), 0, Ui.dp(10));
                        block.addView(line);
                    }
                    final Stremio.Preview p = got.get(i);
                    View c = poster(p, () -> details(p), named);
                    c.setId(View.generateViewId());
                    cells[i] = c;
                    line.addView(c);
                }
                // the arrows go one poster at a time: up and down to the one right above or below (they jumped)
                for (int i = 0; i < most; i++) {
                    if (i - across >= 0) cells[i].setNextFocusUpId(cells[i - across].getId());
                    if (i + across < most) cells[i].setNextFocusDownId(cells[i + across].getId());
                    else if (i % across != (most - 1) % across && most - 1 >= (i / across + 1) * across) cells[i].setNextFocusDownId(cells[most - 1].getId());
                    if (i % across > 0) cells[i].setNextFocusLeftId(cells[i - 1].getId());
                    if (i % across < across - 1 && i + 1 < most) cells[i].setNextFocusRightId(cells[i + 1].getId());
                }
                focusFirstOf(block);
            });
        });
    }

    /** One title in List: a wide card, its poster, its name large, its language and year under it. */
    private View iptvLine(String title, String sub, String poster, Runnable click) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(16), Ui.dp(10));
        row.setBackground(pill(0x1AFFFFFF, 14));
        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        img.setBackground(pill(0x22FFFFFF, 8));
        row.addView(img, lp(Ui.dp(56), Ui.dp(84), 0, 0, 18, 0));
        if (poster != null && !poster.isEmpty()) art.into(img, poster, Ui.dp(112));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView tt = Ui.text(this, 17, Ui.semibold, INK);
        tt.setMaxLines(2);
        tt.setText(title);
        words.addView(tt);
        if (!sub.isEmpty()) {
            TextView s2 = Ui.text(this, 12.5f, Ui.regular, SOFT);
            s2.setText(sub);
            words.addView(s2, lp(-1, -2, 0, 4, 0, 0));
        }
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
        focusable(row, click);
        row.setLayoutParams(lp(-1, -2, 0, 0, 40, 10));
        return row;
    }

    private void fillIptv(LinearLayout strip, List<Stremio.Preview> got, final String key) {
        for (int i = 0; i < got.size() && i < 30; i++) {
            final Stremio.Preview p = got.get(i);
            View card = poster(p, () -> details(p), Prefs.of(PlayHub.this).getBoolean(NAMES_KEY, true));
            card.setOnLongClickListener(v -> {
                titleMenu(p, key);
                return true;
            });
            strip.addView(card);
        }
    }

    /** One of the provider's catalogs as a row: its name, its newest titles. */
    private View iptvCatRow(String name, List<Stremio.Preview> got, String key) {
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        TextView t = rowTitleView();
        t.setText(name);
        block.addView(t, lp(-1, -2, 4, 0, 0, 8));
        HorizontalScrollView hs = new Smooth.Horizontal(this);
        hs.setClipToPadding(false);
        hs.setClipChildren(false);
        LinearLayout strip = new LinearLayout(this);
        strip.setClipChildren(false);
        strip.setPadding(Ui.dp(4), Ui.dp(14), Ui.dp(40), Ui.dp(22));
        strip.setClipToPadding(false);
        fillIptv(strip, got, key);
        hs.addView(strip);
        block.addView(hs);
        return block;
    }

    /**
     * A title of Lumen's rows played from the IPTV: its copy in the language kept (English when none is chosen)
     * plays at once; the other versions are in the player's Sources, and in Versions on its page (the owner,
     * 2026-12-23). Back during the wait leaves it: nothing opens after.
     */
    private void iptvWatch(final Progress.Entry w) {
        iptvFind(w, found -> iptvPlay(w, found, 0));
    }

    /** Versions on a title's page: the IPTV's copies of it to pick, the one picked playing first. */
    void iptvVersions(final Progress.Entry w) {
        iptvFind(w, found -> {
            hideLoading();
            String[] labels = new String[found.size()];
            for (int i = 0; i < labels.length; i++) labels[i] = versionLabel(found.get(i));
            new android.app.AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle(R.string.iptv_versions)
                    .setItems(labels, (d, k) -> {
                        showLoading(PlayVideo.coverFor(w));
                        iptvPlay(w, found, k);
                    })
                    .setNegativeButton(R.string.play_cancel, null).show();
        });
    }

    private String versionLabel(String[] c) {
        return (c[1].isEmpty() ? "" : VodLang.name(this, c[1]) + "  ·  ") + c[2];
    }

    private void iptvFind(final Progress.Entry w, final java.util.function.Consumer<List<String[]>> then) {
        showLoading(PlayVideo.coverFor(w));
        final View mine = loadingView;
        final Context app = getApplicationContext();
        final boolean series = "series".equals(w.type) || w.videoId.split(":").length >= 3;
        net.execute(() -> {
            final List<String[]> found = IptvVod.copies(app, w.name, series);
            main.post(() -> {
                if (isDestroyed() || loadingView != mine || mine == null) return;
                if (found.isEmpty()) {
                    hideLoading();
                    toast(getString(R.string.iptv_not_there));
                    return;
                }
                then.accept(found);
            });
        });
    }

    /** The copies played, [first] first: a film's every version in the player's Sources; a series' episode from each copy that has it (a few). */
    private void iptvPlay(final Progress.Entry w, final List<String[]> found, final int first) {
        final View mine = loadingView;
        final Context app = getApplicationContext();
        final boolean series = "series".equals(w.type) || w.videoId.split(":").length >= 3;
        final List<String[]> order = new ArrayList<>();
        order.add(found.get(first));
        for (int i = 0; i < found.size(); i++) if (i != first) order.add(found.get(i));
        net.execute(() -> {
            final List<PlayVideo.Item> items = new ArrayList<>();
            String[] v = w.videoId.split(":");
            int season = v.length >= 3 ? parseInt(v[v.length - 2]) : -1, number = v.length >= 3 ? parseInt(v[v.length - 1]) : -1;
            int asked = 0;
            for (String[] c : order) {
                String url = null;
                if (!series) url = IptvVod.movieUrl(app, c[0]);
                else if (asked++ < 4) {
                    for (IptvVod.Ep e : IptvVod.episodes(app, c[0])) {
                        if (e.season == season && e.episode == number) {
                            url = IptvVod.episodeUrl(app, c[0], e);
                            break;
                        }
                    }
                }
                if (url != null) items.add(new PlayVideo.Item(w.what.isEmpty() ? w.name : w.name + "  ·  " + w.what, url, "", versionLabel(c), false, new java.util.HashMap<>()));
            }
            main.post(() -> {
                if (isDestroyed() || loadingView != mine || mine == null) return;
                if (items.isEmpty()) {
                    hideLoading();
                    toast(getString(series ? R.string.iptv_no_episode : R.string.iptv_not_there));
                    return;
                }
                PlayVideo.startSources(act, items, REQ_SOURCES, w);
                // the player is up: the cover behind it goes, so Back from the film isn't Loading (the owner, 2026-12-23)
                main.postDelayed(PlayHub.this::hideLoading, 1500);
            });
        });
    }

    private static int parseInt(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** An IPTV title: a film plays at once; a series' episodes in a list, season by season. */
    private void iptvOpen(final Stremio.Preview p) {
        final Context app = getApplicationContext();
        if (p.type.equals("movie")) {
            net.execute(() -> {
                final String url = IptvVod.movieUrl(app, p.id);
                main.post(() -> {
                    if (isDestroyed()) return;
                    if (url == null) {
                        toast(getString(R.string.iptv_gone));
                        return;
                    }
                    List<PlayVideo.Item> one = new ArrayList<>();
                    one.add(new PlayVideo.Item(p.name, url, "", p.name, false, new java.util.HashMap<>()));
                    PlayVideo.startChosen(act, one, REQ_SOURCES, null);
                });
            });
            return;
        }
        final ScrollView sv = new ScrollView(this);
        final LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(40), Ui.dp(30), Ui.dp(40), Ui.dp(40));
        TextView t = Ui.text(this, 26, Ui.heavy, INK);
        t.setText(p.name);
        col.addView(t, lp(-1, -2, 0, 0, 0, 16));
        final TextView wait = Ui.text(this, 13, Ui.regular, FAINT);
        wait.setText(R.string.play_loading);
        col.addView(wait);
        sv.addView(col);
        push(sv);
        net.execute(() -> {
            final List<IptvVod.Ep> eps = IptvVod.episodes(app, p.id);
            main.post(() -> {
                if (isDestroyed()) return;
                col.removeView(wait);
                if (eps.isEmpty()) {
                    TextView none = Ui.text(this, 13, Ui.regular, FAINT);
                    none.setText(R.string.iptv_no_episodes);
                    col.addView(none);
                    return;
                }
                int season = -1;
                for (final IptvVod.Ep e : eps) {
                    if (e.season != season) {
                        season = e.season;
                        TextView h = Ui.text(this, 18, Ui.bold, INK);
                        h.setText(getString(R.string.play_season, season));
                        col.addView(h, lp(-1, -2, 0, 18, 0, 8));
                    }
                    String name = "E" + e.episode + (e.title.isEmpty() ? "" : "   " + e.title);
                    col.addView(listRow(name, e.plot, e.picture, () -> net.execute(() -> {
                        final String url = IptvVod.episodeUrl(app, p.id, e);
                        main.post(() -> {
                            if (isDestroyed() || url == null) return;
                            List<PlayVideo.Item> one = new ArrayList<>();
                            one.add(new PlayVideo.Item(p.name + "  ·  S" + e.season + " E" + e.episode, url, "", p.name, false, new java.util.HashMap<>()));
                            PlayVideo.startChosen(act, one, REQ_SOURCES, null);
                        });
                    })));
                }
                View first = firstFocusable(col);
                if (first != null) first.requestFocus();
            });
        });
    }

    private void tmdbRow(LinearLayout col, final Tmdb.List_ r, final String key) {
        final LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        TextView t = rowTitleView();
        t.setText(r.title);
        block.addView(t, lp(-1, -2, 4, 0, 0, 8));
        HorizontalScrollView hs = new Smooth.Horizontal(this);
        hs.setClipToPadding(false);
        hs.setClipChildren(false);
        final LinearLayout strip = new LinearLayout(this);
        strip.setClipChildren(false);
        strip.setPadding(Ui.dp(4), Ui.dp(14), Ui.dp(40), Ui.dp(22));
        // a poster growing in focus draws into the padding (its name and time under it were cut)
        strip.setClipToPadding(false);
        TextView wait = Ui.text(this, 12, Ui.regular, FAINT);
        wait.setText(R.string.play_loading);
        strip.addView(wait);
        hs.addView(strip);
        block.addView(hs);
        col.addView(block, lp(-1, -2, 0, 0, 0, 22));
        final Context app = getApplicationContext();
        final int[] state = {0, 0}; // [pages read, 1 while loading / 2 at the end]
        final Runnable[] more = new Runnable[1];
        more[0] = () -> {
            if (state[1] != 0 || state[0] >= 5) return;
            state[1] = 1;
            final int page = state[0] + 1;
            net.execute(() -> {
                List<Stremio.Preview> got;
                try {
                    got = Tmdb.list(app, r, page);
                } catch (IOException | RuntimeException e) {
                    got = new ArrayList<>();
                }
                final List<Stremio.Preview> items = got;
                main.post(() -> {
                    if (isDestroyed()) return;
                    if (page == 1) strip.removeAllViews();
                    if (items.isEmpty() && page == 1) {
                        col.removeView(block);
                        return;
                    }
                    for (Stremio.Preview p : items) {
                        final int index = strip.getChildCount();
                        View card = poster(p, () -> picked(p), Prefs.of(PlayHub.this).getBoolean(NAMES_KEY, true));
                        card.setOnFocusChangeListener(chainFocus(card.getOnFocusChangeListener(), (v, has) -> {
                            if (has && index >= strip.getChildCount() - 4) more[0].run();
                        }));
                        if (key != null) card.setOnLongClickListener(v -> {
                            titleMenu(p, key);
                            return true;
                        });
                        strip.addView(card);
                    }
                    state[0] = page;
                    state[1] = items.isEmpty() ? 2 : 0;
                });
            });
        };
        more[0].run();
    }

    /** What's done with a title once it has its IMDb id (no java.util.function before Android 7). */
    interface Took {
        void take(Stremio.Preview p);
    }

    /** A TMDB title as add-ons know it (its IMDb id), then {@code then} with it; a word when it has none. */
    private void asImdb(final Stremio.Preview p, final Took then) {
        if (!p.id.startsWith("tmdb:")) {
            then.take(p);
            return;
        }
        final Context app = getApplicationContext();
        net.execute(() -> {
            String id = null;
            try {
                id = Tmdb.imdb(app, p.id);
            } catch (IOException | RuntimeException ignored) {
            }
            final String imdb = id;
            main.post(() -> {
                if (isDestroyed()) return;
                if (imdb == null) {
                    toast(getString(R.string.tmdb_no_imdb));
                    return;
                }
                try {
                    org.json.JSONObject o = new org.json.JSONObject(p.raw.toString()).put("id", imdb);
                    then.take(new Stremio.Preview(o, p.type));
                } catch (org.json.JSONException ignored) {
                }
            });
        });
    }

    /** The title up top: the first row's first few, each a moment, Play and More info under it. */
    private void movieHero(final FrameLayout box, final Stremio.Addon a, final Stremio.Catalog k) {
        net.execute(() -> {
            List<Stremio.Preview> got;
            try {
                got = Stremio.catalog(a, k, null, 0);
            } catch (IOException | RuntimeException e) {
                return;
            }
            final List<Stremio.Preview> picks = new ArrayList<>();
            for (Stremio.Preview p : got) {
                if (picks.size() >= Tmdb.HERO_COUNT) break;
                if (!p.raw.optString("background", "").isEmpty()) picks.add(p);
            }
            if (picks.isEmpty()) return;
            main.post(() -> {
                if (isDestroyed()) return;
                box.setVisibility(View.VISIBLE);
                // the spotlight came after the rows: the page back to its top, so it's seen whole
                for (android.view.ViewParent v = box.getParent(); v != null; v = v.getParent()) {
                    if (v instanceof ScrollView) {
                        final ScrollView sv = (ScrollView) v;
                        if (sv.getScrollY() < Ui.dp(HERO_H + 260)) sv.post(() -> sv.scrollTo(0, 0));
                        break;
                    }
                }
                final int[] at = {0};
                // following the title in focus: that one only, never a turn of others (the owner, 2026-12-05)
                final boolean follows = box == followHero;
                if (!follows || followWhat == null) fillHero(box, picks, 0);
                if (follows && picks.size() > 1) readAhead(picks.get(1));
                Runnable turn = new Runnable() {
                    @Override
                    public void run() {
                        if (isDestroyed() || !box.isAttachedToWindow()) return;
                        // it turns also with a button on it in focus (owner, 2026-12-01: it never moved, as
                        // Play has focus when Movies opens); the same button stays in focus
                        // the spotlight that shows the title in focus turns too once the remote has rested
                        // 12 s (the owner, 2026-12-22: it showed one or two and stopped)
                        boolean turn = follows ? (followedAt == 0 || box.hasFocus()) && peekPlayer == null : banner(PlayHub.this).equals("changes");
                        if (turn && picks.size() > 1) {
                            at[0] = (at[0] + 1) % picks.size();
                            fillHero(box, picks, at[0]);
                            if (follows) readAhead(picks.get((at[0] + 1) % picks.size()));
                        }
                        box.postDelayed(this, 10_000);
                    }
                };
                box.postDelayed(turn, 10_000);
            });
        });
    }

    /** The spotlight's picture at the screen's width (a small TV kept to 1280, for its memory). */
    int heroWidth() {
        // never past 1920 (a 4K TV reports 3840: 33 MB a picture), and 1280 where Lumen has 256 MB or less to use
        // (the owner's TV, 2026-12-22: "148 of 256 MB in use" as a film opened, and the remote stuck)
        int w = Math.min(1920, getResources().getDisplayMetrics().widthPixels);
        boolean small = Perf.light(this) || Runtime.getRuntime().maxMemory() <= (256L << 20);
        return small ? Math.min(1280, w) : Math.max(w, 1280);
    }

    private void fillHero(FrameLayout box, final List<Stremio.Preview> picks, final int at) {
        final Stremio.Preview p = picks.get(at);
        boolean keep = box.hasFocus();
        // the button in focus (Search, Play, More info, Library) stays in focus as it turns
        View had = keep ? getCurrentFocus() : null;
        final int keepAt = had != null && had.getParent() instanceof ViewGroup ? ((ViewGroup) had.getParent()).indexOfChild(had) : 1;
        box.removeAllViews();
        // the largest picture there is, drawn at the screen's own width (the owner, 2026-12-22: the best resolution)
        final String any = WidePick.of(this, p);
        final String bg = Posters.bestFor(any, heroWidth());
        heroShown = p;
        main.removeCallbacks(rateNow);
        main.postDelayed(rateNow, 250);
        main.removeCallbacks(wideNow);
        main.postDelayed(wideNow, 900);
        if (whole && screenBack != null) {
            main.removeCallbacks(sharpNow);
            // the quick one first, the largest once it's stayed on (the owner, 2026-12-26: it came late, or not at
            // all before he moved on); the largest at once when it's here already
            if (art.has(bg, heroWidth())) art.into(screenBack, bg, heroWidth(), true);
            else {
                art.into(screenBack, Posters.quickest(any), heroWidth(), true);
                if (!bg.equals(Posters.quickest(any))) main.postDelayed(sharpNow, 1200);
            }
        } else {
        ImageView back = new ImageView(this);
        back.setScaleType(ImageView.ScaleType.CENTER_CROP);
        box.addView(back, match());
        art.into(back, bg, heroWidth());
        // the picture fades to black at the left and the bottom, where the words are
        View left = new View(this);
        left.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xF2050506, 0x99050506, 0x00050506}));
        box.addView(left, match());
        View bottom = new View(this);
        bottom.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x00050506, 0x00050506, 0xFF050506}));
        box.addView(bottom, match());
        }
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.BOTTOM);
        col.setPadding(Ui.dp(48), Ui.dp(60), Ui.dp(40), Ui.dp(30));
        String logo = p.raw.optString("logo", "");
        final boolean rich = box == followHero;
        // the title's logo, not its name in letters (the owner, 2026-12-05): metahub's when the add-on gives none
        if (logo.isEmpty() && rich && p.id.startsWith("tt")) logo = "https://images.metahub.space/logo/medium/" + p.id + "/img";
        if (rich) {
            richHero(box, col, p, logo);
            return;
        }
        if (!logo.isEmpty()) {
            ImageView lg = new ImageView(this);
            lg.setScaleType(ImageView.ScaleType.FIT_START);
            lg.setAdjustViewBounds(true);
            col.addView(lg, new LinearLayout.LayoutParams(Ui.dp(380), Ui.dp(100)));
            art.into(lg, logo, Ui.dp(640));
        } else {
            TextView t = Ui.text(this, 30, Ui.heavy, INK);
            t.setText(p.name);
            col.addView(t);
        }
        // Movie · Genre · Year   IMDb 7.8
        StringBuilder what = new StringBuilder(getString(p.type.equals("series") ? R.string.hero_series : R.string.hero_movie));
        org.json.JSONArray gs = p.raw.optJSONArray("genres");
        if (gs == null) gs = p.raw.optJSONArray("genre");
        if (gs != null && gs.length() > 0) what.append("  ·  ").append(gs.optString(0));
        if (!p.year.isEmpty()) what.append("  ·  ").append(p.year);
        LinearLayout meta = new LinearLayout(this);
        meta.setGravity(Gravity.CENTER_VERTICAL);
        TextView w = Ui.text(this, 14, Ui.medium, 0xD9FFFFFF);
        w.setText(what);
        meta.addView(w);
        String imdb = p.raw.optString("imdbRating", "");
        if (!imdb.isEmpty()) {
            TextView r = Ui.text(this, 14, Ui.heavy, 0xFFF5C518);
            r.setText("   IMDb " + imdb);
            meta.addView(r);
        }
        col.addView(meta, lp(-2, -2, 0, 10, 0, 0));
        String about = p.raw.optString("description", "");
        if (!about.isEmpty()) {
            TextView d = Ui.text(this, 13.5f, Ui.regular, 0xE6FFFFFF);
            d.setLineSpacing(Ui.dpf(2), 1f);
            d.setMaxLines(3);
            d.setEllipsize(TextUtils.TruncateAt.END);
            d.setText(about);
            col.addView(d, lp(Ui.dp(560), -2, 0, 10, 0, 0));
        }
        // no buttons on the spotlight (owner, 2026-12-01): Search, Library and Settings are in the menu on the left;
        // Up from the first row goes to the tabs, the page back at its top so the spotlight shows
        box.addView(col, match());
        LinearLayout dots = new LinearLayout(this);
        for (int i = 0; i < picks.size(); i++) {
            View d = new View(this);
            d.setBackground(pill(i == at ? Tint.main : 0x55FFFFFF, 2));
            dots.addView(d, lp(Ui.dp(i == at ? 18 : 8), Ui.dp(3), 0, 0, 5, 0));
        }
        FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        dl.setMargins(0, 0, Ui.dp(46), Ui.dp(26));
        // following the title in focus: no turning, so no marks for it (the owner, 2026-12-05)
        if (box != followHero) box.addView(dots, dl);
    }

    /** Each title's full details, read once for the modern layout's spotlight. */
    private final java.util.Map<String, JSONObject> heroMeta = new java.util.HashMap<>();

    /** A title's full details for the spotlight: the add-ons', what the list had, its logo and age rating. Off the main thread. */
    private static JSONObject heroDetails(Context app, final Stremio.Preview p) {
        // a TMDB title: by its IMDb id for the add-ons' details, its logo and rating from TMDB
        String id = p.id;
        String tmdbLogo = "";
        if (id.startsWith("tmdb:")) {
            tmdbLogo = Tmdb.logo(app, id);
            try {
                String im = Tmdb.imdb(app, id);
                if (im != null) id = im;
            } catch (IOException | RuntimeException ignored) {
            }
        }
        Stremio.Meta m = null;
        try {
            if (id.startsWith("tt") || !id.startsWith("tmdb:")) m = Stremio.meta(Stremio.installed(app), p.type, id);
        } catch (RuntimeException ignored) {
        }
        JSONObject got0;
        try {
            got0 = new JSONObject((m != null ? m.raw : p.raw).toString());
            // what the list had and the details lack (TMDB's description, its rating)
            java.util.Iterator<String> it = p.raw.keys();
            while (it.hasNext()) {
                String k = it.next();
                if (got0.optString(k, "").isEmpty()) got0.put(k, p.raw.opt(k));
            }
            if (got0.optString("logo", "").isEmpty() || !tmdbLogo.isEmpty()) {
                if (!tmdbLogo.isEmpty()) got0.put("logo", tmdbLogo);
                else if (id.startsWith("tt")) got0.put("logo", "https://images.metahub.space/logo/medium/" + id + "/img");
            }
            String[] r = Tmdb.rating(app, p.id.startsWith("tmdb:") ? p.id : id, p.type);
            if (r != null) got0.put("certification", r[0]).put("status", r[1]);
        } catch (org.json.JSONException e) {
            return null;
        }
        return got0;
    }

    /**
     * The modern layout's spotlight, as Nuvio's: the logo large, "Movie • Genre • 2h 25m • July 28, 2026", the
     * rating and IMDb, and four lines of what it's about (the owner, 2026-12-05); the details read when the list
     * lacks them, then drawn again.
     */
    private void richHero(final FrameLayout box, LinearLayout col, final Stremio.Preview p, String logo) {
        JSONObject full = heroMeta.get(p.type + ":" + p.id);
        JSONObject o = full != null ? full : p.raw;
        if (full == null && !p.id.startsWith("folder:")) {
            heroMeta.put(p.type + ":" + p.id, p.raw);
            final Context app = getApplicationContext();
            net.execute(() -> {
                final JSONObject got = heroDetails(app, p);
                if (got == null) return;
                main.post(() -> {
                    heroMeta.put(p.type + ":" + p.id, got);
                    // whichever way it came to the spotlight, standing on it or by its own turn
                    if (heroShown == p && box.isAttachedToWindow()) {
                        List<Stremio.Preview> one = new ArrayList<>();
                        one.add(p);
                        fillHero(box, one, 0);
                    }
                });
            });
        }
        if (!o.optString("logo", "").isEmpty()) logo = o.optString("logo");
        col.setPadding(Ui.dp(48), Ui.dp(24), Ui.dp(40), Ui.dp(10));
        if (!logo.isEmpty()) {
            final ImageView lg = new ImageView(this);
            lg.setScaleType(ImageView.ScaleType.FIT_START);
            lg.setAdjustViewBounds(true);
            // small, in the corner, as Nuvio's (the owner, 2026-12-05: it took half the screen), so what it's about
            // has room for its lines
            // a little bigger, so a round or square one isn't tiny (the owner, 2026-12-05)
            lg.setMaxHeight(Ui.dp(84));
            lg.setMaxWidth(Ui.dp(280));
            lg.setMinimumHeight(Ui.dp(60));
            col.addView(lg, new LinearLayout.LayoutParams(-2, -2));
            final TextView nameIn = Ui.text(this, 24, Ui.heavy, INK);
            nameIn.setMaxLines(2);
            nameIn.setText(p.name);
            nameIn.setVisibility(View.GONE);
            col.addView(nameIn);
            art.into(lg, logo, Ui.dp(700));
            heroLogo = lg;
            heroLogoId = p.id;
            // no logo there after all: the name instead
            lg.postDelayed(() -> {
                if (lg.getDrawable() == null) {
                    lg.setVisibility(View.GONE);
                    nameIn.setVisibility(View.VISIBLE);
                }
            }, 4000);
        } else {
            // the details (and so the logo) still coming: the name smaller, never half the screen
            TextView t = Ui.text(this, 24, Ui.heavy, INK);
            t.setText(p.name);
            t.setMaxLines(2);
            col.addView(t, lp(Ui.dp(620), -2, 0, 0, 0, 0));
        }
        List<String> bits = new ArrayList<>();
        bits.add(getString(p.type.equals("series") ? R.string.hero_series : R.string.hero_movie));
        org.json.JSONArray gs = o.optJSONArray("genres");
        if (gs == null) gs = o.optJSONArray("genre");
        if (gs != null && gs.length() > 0) bits.add(gs.optString(0));
        String rt = runtimeText(o.optString("runtime", ""));
        if (!rt.isEmpty()) bits.add(rt);
        String date = dateText(o.optString("released", ""));
        // no date (the owner, 2026-12-05): a series' years only
        if (p.type.equals("series") && !o.optString("releaseInfo", "").isEmpty()) bits.add(o.optString("releaseInfo"));
        else if (!p.type.equals("series")) {
            // the year only (the owner, 2026-12-05)
            String yr = o.optString("year", "");
            if (yr.isEmpty() && o.optString("released", "").length() >= 4) yr = o.optString("released").substring(0, 4);
            if (yr.isEmpty() && p.year.length() >= 4) yr = p.year.substring(0, 4);
            if (!yr.isEmpty()) bits.add(yr);
        }
        TextView w = Ui.text(this, 12, Ui.semibold, 0xF2FFFFFF);
        w.setText(TextUtils.join("  •  ", bits));
        w.setShadowLayer(Ui.dpf(6), 0, 0, 0x99000000);
        col.addView(w, lp(-2, -2, 0, 8, 0, 0));
        LinearLayout chips = new LinearLayout(this);
        chips.setGravity(Gravity.CENTER_VERTICAL);
        String cert = o.optString("certification", o.optString("mpaa", ""));
        String status = o.optString("status", "").toUpperCase(java.util.Locale.getDefault());
        if (!cert.isEmpty() || !status.isEmpty()) {
            TextView c = Ui.text(this, 11, Ui.bold, INK);
            c.setText(cert.isEmpty() ? status : status.isEmpty() ? cert : cert + "  |  " + status);
            c.setPadding(Ui.dp(7), Ui.dp(2), Ui.dp(7), Ui.dp(2));
            GradientDrawable cb = new GradientDrawable();
            cb.setCornerRadius(Ui.dpf(6));
            cb.setStroke(Ui.dp(2), 0xE6FFFFFF);
            c.setBackground(cb);
            chips.addView(c, lp(-2, -2, 0, 0, 10, 0));
        }
        String imdb = o.optString("imdbRating", "");
        if (!imdb.isEmpty()) {
            TextView badge = Ui.text(this, 9.5f, Ui.heavy, 0xFF111111);
            badge.setText("IMDb");
            badge.setPadding(Ui.dp(5), Ui.dp(1), Ui.dp(5), Ui.dp(1));
            badge.setBackground(pill(0xFFF5C518, 3));
            chips.addView(badge);
            TextView r = Ui.text(this, 12, Ui.bold, INK);
            r.setText(" " + imdb);
            chips.addView(r);
        }
        if (chips.getChildCount() > 0) col.addView(chips, lp(-2, -2, 0, 7, 0, 0));
        String about = o.optString("description", "");
        if (!about.isEmpty()) {
            TextView d = Ui.text(this, 12.5f, Ui.regular, 0xF2FFFFFF);
            // more than one line (a text is one line unless told: it showed a few words only)
            d.setSingleLine(false);
            d.setLineSpacing(Ui.dpf(2), 1f);
            d.setMaxLines(4);
            d.setMinLines(Math.min(4, 1 + about.length() / 55));
            d.setEllipsize(TextUtils.TruncateAt.END);
            d.setShadowLayer(Ui.dpf(6), 0, 0, 0x99000000);
            d.setText(about);
            // on the left only, a third of the screen (the owner, 2026-12-05: it ran to the middle)
            col.addView(d, lp(Ui.dp(360), -2, 0, 8, 0, 0));
        }
        box.addView(col, match());
    }

    /** "145 min" or "2h 25min" as "2h 25m". */
    private static String runtimeText(String r) {
        if (r == null || r.isEmpty()) return "";
        java.util.regex.Matcher h = java.util.regex.Pattern.compile("(\\d+)\\s*h").matcher(r), m = java.util.regex.Pattern.compile("(\\d+)\\s*m").matcher(r);
        int mins = (h.find() ? Integer.parseInt(h.group(1)) * 60 : 0) + (m.find() ? Integer.parseInt(m.group(1)) : 0);
        if (mins == 0) {
            java.util.regex.Matcher n = java.util.regex.Pattern.compile("(\\d+)").matcher(r);
            if (n.find()) mins = Integer.parseInt(n.group(1));
        }
        if (mins <= 0) return "";
        return mins >= 60 ? (mins / 60) + "h " + (mins % 60) + "m" : mins + "m";
    }

    /** An ISO date as "July 28, 2026". */
    private static String dateText(String iso) {
        if (iso == null || iso.length() < 10) return "";
        try {
            java.util.Date d = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).parse(iso.substring(0, 10));
            return d == null ? "" : java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG).format(d);
        } catch (java.text.ParseException e) {
            return "";
        }
    }

    /** Continue watching: what was left part way, newest first, each where it was. */
    /** Continue watching's row on Movies' page, to be read again in place (not the whole page). */
    private LinearLayout cwStrip;
    private View cwTitle, cwScroll;

    private void continueRow(LinearLayout col, List<Progress.Entry> going) {
        TextView t = rowTitleView();
        t.setText(R.string.cw_title);
        col.addView(t, lp(-1, -2, 4, 0, 0, 8));
        cwTitle = t;
        HorizontalScrollView hs = new Smooth.Horizontal(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipToPadding(false);
        hs.setClipChildren(false);
        LinearLayout strip = new LinearLayout(this);
        strip.setClipChildren(false);
        // less room under it (the owner, 2026-12-03: a wide gap down to the collections)
        strip.setPadding(Ui.dp(4), Ui.dp(14), Ui.dp(40), Ui.dp(14));
        // a poster growing in focus draws into the padding (its name and time under it were cut)
        strip.setClipToPadding(false);
        hs.addView(strip);
        col.addView(hs, lp(-1, -2, 0, 0, 0, 8));
        cwStrip = strip;
        cwScroll = hs;
        fillContinue(strip, going);
    }

    private void fillContinue(final LinearLayout strip, List<Progress.Entry> going) {
        strip.removeAllViews();
        for (final Progress.Entry e : going) {
            try {
                JSONObject o = new JSONObject().put("id", e.metaId).put("type", e.type).put("name", e.name).put("poster", e.poster)
                        .put("releaseInfo", (e.what.isEmpty() ? "" : e.what + " · ") + Progress.left(this, e));
                if (e.metaId.startsWith("tt")) o.put("background", "https://images.metahub.space/background/medium/" + e.metaId + "/img")
                        .put("logo", "https://images.metahub.space/logo/medium/" + e.metaId + "/img");
                Stremio.Preview p = new Stremio.Preview(o, e.type);
                // Settings → Movies → Continue watching: Wide (the episode's picture, time left, a blue line:
                // the default now, owner 2026-12-01) or Poster
                if (Prefs.of(this).getString(CW_KEY, "wide").equals("wide")) {
                    final View wide = ContinueCards.card(this, e, () -> watchOverPage(p, e));
                    wide.setTag("cw:" + e.metaId);
                    // the modern layout: the spotlight and its trailer behind for this one too (the owner, 2026-12-05)
                    final View inner = ((FrameLayout) wide).getChildAt(0);
                    final Stremio.Preview big = cwPreview(e);
                    cardOf.put(wide, big);
                    cardOf.put(inner, big);
                    inner.setOnFocusChangeListener(chainFocus(inner.getOnFocusChangeListener(), (v, has) -> {
                        restOn(e, has);
                        if (has) {
                            followTitle(big);
                            readAround(wide);
                        }
                        else if (followHero != null) hidePeekCard();
                    }));
                    ((FrameLayout) wide).getChildAt(0).setOnLongClickListener(v -> {
                        cwMenu(p, e, strip, wide);
                        return true;
                    });
                    strip.addView(wide);
                    continue;
                }
                // its page first, then it plays: Back from the player lands on the title's page, with
                // its cast, not on Movies' top (owner, 2026-11-29)
                posterOverride = cwPosterW(this);
                noPeek = true;
                View card = poster(p, () -> watchOverPage(p, e), true);
                noPeek = false;
                posterOverride = 0;
                // how far along, under the cover
                View bar = new View(this);
                GradientDrawable track = new GradientDrawable();
                track.setColor(0x40FFFFFF);
                track.setCornerRadius(Ui.dpf(2));
                LinearLayout c = (LinearLayout) card;
                FrameLayout under = new FrameLayout(this);
                under.setBackground(track);
                View fill = new View(this);
                fill.setBackground(pill(Tint.main, 2)); // blue, as the wide cards' (owner, 2026-12-01)
                under.addView(fill, new FrameLayout.LayoutParams(Math.round(Ui.dp(cwPosterW(this)) * e.done()), -1));
                c.addView(under, 1, lp(Ui.dp(cwPosterW(this)), Ui.dp(4), 0, 6, 0, 0));
                card.setTag("cw:" + e.metaId);
                card.setOnFocusChangeListener(chainFocus(card.getOnFocusChangeListener(), (v, has) -> restOn(e, has)));
                // OK held: take it off Continue watching (owner, 2026-11-29)
                card.setOnLongClickListener(v -> {
                    cwMenu(p, e, strip, card);
                    return true;
                });
                strip.addView(card);
            } catch (org.json.JSONException ignored) {
            }
        }
    }

    /**
     * OK held on Continue watching: what to do with it, in a dark card over the page as Nuvio's (owner, 2026-12-01):
     * its page, a source picked by hand, from the start, watched, or off the row.
     */
    private void cwMenu(final Stremio.Preview p, final Progress.Entry e, final LinearLayout strip, final View card) {
        final android.app.Dialog d = new android.app.Dialog(act, android.R.style.Theme_Translucent_NoTitleBar);
        LinearLayout box = menuBox(e.name + (e.what.isEmpty() ? "" : "  ·  " + e.what.split(" ·")[0]), getString(R.string.cw_choose));
        final String title = e.what.isEmpty() ? e.name : e.name + "  ·  " + e.what;
        View first = menuRow(box, getString(R.string.cw_details), () -> {
            d.dismiss();
            hidePeekCard();
            details(p);
        });
        menuRow(box, getString(R.string.cw_play_manual), () -> {
            d.dismiss();
            pendingEntry = e;
            sources(e.type, e.videoId, title, e.poster);
        });
        menuRow(box, getString(R.string.cw_from_start), () -> {
            d.dismiss();
            Progress.Entry z = new Progress.Entry();
            z.type = e.type;
            z.metaId = e.metaId;
            z.videoId = e.videoId;
            z.name = e.name;
            z.what = e.what;
            z.poster = e.poster;
            watch(z);
        });
        menuRow(box, getString(R.string.cw_mark_watched), () -> {
            d.dismiss();
            Seen.mark(this, e.metaId, e.videoId, true);
            Progress.forget(this, e.metaId);
            cwGone(strip, card);
        });
        menuRow(box, getString(R.string.cw_remove), () -> {
            d.dismiss();
            Progress.forget(this, e.metaId);
            cwGone(strip, card);
        });
        showMenu(d, box, first);
    }

    /** A dark card over the page: what it's about, and a line under it. */
    private LinearLayout menuBox(String title, String under) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(26), Ui.dp(24), Ui.dp(26), Ui.dp(22));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF21A1F27);
        bg.setCornerRadius(Ui.dpf(26));
        bg.setStroke(Ui.dp(1), 0x33FFFFFF);
        box.setBackground(bg);
        TextView t = Ui.text(this, 22, Ui.heavy, INK);
        t.setText(title);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        box.addView(t);
        TextView sub = Ui.text(this, 13, Ui.medium, SOFT);
        sub.setText(under);
        box.addView(sub, lp(-1, -2, 0, 4, 0, 14));
        return box;
    }

    private void showMenu(android.app.Dialog d, LinearLayout box, View first) {
        FrameLayout outer = new FrameLayout(this);
        outer.setBackgroundColor(0x99000000);
        outer.addView(box, new FrameLayout.LayoutParams(Ui.dp(520), -2, Gravity.CENTER));
        d.setContentView(outer);
        d.setCancelable(true);
        d.show();
        first.requestFocus();
        box.setAlpha(0f);
        box.setScaleX(0.96f);
        box.setScaleY(0.96f);
        box.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(180).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
    }

    /** One choice in that card: a soft pill, white in focus. */
    private View menuRow(LinearLayout box, String text, Runnable go) {
        final TextView r = Ui.text(this, 15, Ui.bold, INK);
        r.setText(text);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Ui.dp(22), 0, Ui.dp(22), 0);
        r.setFocusable(true);
        r.setClickable(true);
        r.setBackground(pill(0x1AFFFFFF, 24));
        r.setOnFocusChangeListener((v, has) -> {
            r.setBackground(pill(has ? 0xFFFFFFFF : 0x1AFFFFFF, 24));
            r.setTextColor(has ? 0xFF111111 : INK);
        });
        r.setOnClickListener(v -> go.run());
        box.addView(r, lp(-1, Ui.dp(50), 0, 0, 0, 8));
        return r;
    }

    /** A card taken off Continue watching: focus to its neighbour, the row gone when it was the last. */
    private void cwGone(LinearLayout strip, View card) {
        int at = strip.indexOfChild(card);
        strip.removeView(card);
        if (strip.getChildCount() == 0) {
            if (cwTitle != null) cwTitle.setVisibility(View.GONE);
            if (cwScroll != null) cwScroll.setVisibility(View.GONE);
            View f = firstFocusable(content);
            if (f != null) f.requestFocus();
        } else strip.getChildAt(Math.max(0, Math.min(at, strip.getChildCount() - 1))).requestFocus();
    }

    private static int rank(String name) {
        String n = name.toLowerCase(java.util.Locale.ROOT);
        return n.contains("trend") ? 0 : n.contains("popular") || n.equals("top") ? 1 : n.contains("new") || n.contains("latest") ? 2 : n.contains("feature") ? 3 : 4;
    }

    private static int kind(String type) {
        return type.equals("movie") ? 0 : type.equals("series") ? 1 : 2;
    }

    /** "Popular movies", "Popular series", as Vesper names its rows; the catalog's own name otherwise. */
    private String rowTitle(Stremio.Catalog k) {
        boolean film = k.type.equals("movie"), show = k.type.equals("series");
        if (!film && !show) return (k.name.isEmpty() ? k.id : k.name) + "  ·  " + typeName(k.type);
        switch (rank(k.name)) {
            case 0: return getString(film ? R.string.row_trending_movies : R.string.row_trending_series);
            case 1: return getString(film ? R.string.row_popular_movies : R.string.row_popular_series);
            case 2: return getString(film ? R.string.row_new_movies : R.string.row_new_series);
            case 3: return getString(film ? R.string.row_featured_movies : R.string.row_featured_series);
            default: return k.name + "  ·  " + typeName(k.type);
        }
    }

    /** A row of posters from one catalog, filled once it answers and taken away if it has nothing. */
    private void row(LinearLayout col, Stremio.Addon a, Stremio.Catalog k, String search, String title) {
        row(col, a, k, search, title, null);
    }

    private void row(LinearLayout col, Stremio.Addon a, Stremio.Catalog k, String search, String title, final String key) {
        final LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        TextView t = rowTitleView();
        t.setText(title);
        block.addView(t, lp(-1, -2, 4, 0, 0, 8));
        // the grid view: the row's titles in lines, two of them, nothing to scroll along (the owner, 2026-12-05)
        final boolean grid = view(this).equals("grid") && search == null;
        final ViewGroup strip = grid ? new PlayerPanels.FlowRow(this) : new LinearLayout(this);
        if (grid) ((PlayerPanels.FlowRow) strip).justify = true;
        strip.setClipChildren(false);
        strip.setPadding(Ui.dp(4), Ui.dp(14), Ui.dp(grid ? 4 : 40), Ui.dp(22));
        // a poster growing in focus draws into the padding (its name and time under it were cut)
        strip.setClipToPadding(false);
        TextView wait = Ui.text(this, 12, Ui.regular, FAINT);
        wait.setText(R.string.play_loading);
        strip.addView(wait);
        if (grid) {
            block.addView(strip, new LinearLayout.LayoutParams(-1, -2));
        } else {
            HorizontalScrollView hs = new Smooth.Horizontal(this);
            hs.setHorizontalScrollBarEnabled(false);
            hs.setClipToPadding(false);
            hs.setClipChildren(false);
            hs.addView(strip);
            block.addView(hs);
        }
        // the grid: every title of the catalog in lines, more as you reach the last line (the owner, 2026-12-05)
        final int gridMax = Integer.MAX_VALUE;
        col.addView(block, lp(-1, -2, 0, 0, 0, 22));
        final int[] state = {0, 0}; // [loaded count, 1 while loading / 2 at the end]
        final Runnable[] more = new Runnable[1];
        more[0] = () -> {
            if (state[1] != 0) return;
            state[1] = 1;
            final int skip = state[0];
            (search != null ? find : net).execute(() -> {
                // a search typed past since: not asked at all, so the newest words aren't left waiting behind the
                // older ones (the owner, 2026-12-24: after four or five letters everything went empty)
                if (search != null && !search.equals(searchNow)) return;
                List<Stremio.Preview> got;
                try {
                    got = Stremio.catalog(a, k, search, skip);
                } catch (IOException | RuntimeException e) {
                    got = new ArrayList<>();
                }
                final List<Stremio.Preview> items = got;
                main.post(() -> {
                    if (isDestroyed()) return;
                    if (skip == 0) strip.removeAllViews();
                    if (items.isEmpty() && skip == 0) {
                        col.removeView(block);
                        if (search != null) noteEmptySearch(col);
                        return;
                    }
                    // a catalog page can hold a hundred: twenty-four shown, the rest as you move along
                    final int total = items.size();
                    final List<Stremio.Preview> held = new ArrayList<>(items);
                    final Runnable[] batch = new Runnable[1];
                    batch[0] = () -> {
                        int n = Math.min(Math.min(ROW_BATCH, held.size()), gridMax - strip.getChildCount());
                        for (int j = 0; j < n; j++) {
                            final Stremio.Preview p = held.remove(0);
                            final int index = strip.getChildCount();
                            View card = poster(p, () -> picked(p), Prefs.of(PlayHub.this).getBoolean(NAMES_KEY, true));
                            card.setOnFocusChangeListener(chainFocus(card.getOnFocusChangeListener(), (v, has) -> {
                                if (!has || index < strip.getChildCount() - (grid ? 16 : 12)) return;
                                if (!held.isEmpty()) batch[0].run();
                                else if (k.pages()) more[0].run();
                            }));
                            if (key != null) card.setOnLongClickListener(v -> {
                                titleMenu(p, key);
                                return true;
                            });
                            strip.addView(card);
                        }
                    };
                    batch[0].run();
                    state[0] = skip + total;
                    // a catalog without pages, or a short page: nothing more to ask for
                    state[1] = !k.pages() || items.isEmpty() ? 2 : 0;
                });
            });
        };
        more[0].run();
    }

    private static final int ROW_BATCH = 24;

    /** A poster at a size that stays sharp on a TV: metahub's and TMDB's bigger ones in place of the small. */
    static String sharper(String url) {
        if (url == null) return "";
        return url.replace("/poster/small/", "/poster/medium/")
                .replaceAll("image\\.tmdb\\.org/t/p/w(92|154|185)/", "image.tmdb.org/t/p/w342/");
    }

    View poster(Stremio.Preview p, Runnable click) {
        return poster(p, click, true);
    }

    /** A poster; {@code named}: its name and year under it (search), or the cover alone (Movies' rows, as Vesper). */
    View poster(Stremio.Preview p, Runnable click, boolean named) {
        int pw = posterOverride > 0 ? posterOverride : posterW(this);
        // wide cards everywhere (Look → Landscape, or the classic view): the film's backdrop, 16:9
        String backdrop = p.raw == null ? "" : p.raw.optString("background", "");
        if (backdrop.isEmpty() && p.id.startsWith("tt")) backdrop = "https://images.metahub.space/background/medium/" + p.id + "/img";
        boolean wide = p.shape.equals("landscape") || landscape(this) && !backdrop.isEmpty() && posterOverride == 0;
        int w = wide ? pw * 9 / 5 : p.shape.equals("square") ? pw * 108 / 100 : pw;
        int h = wide ? pw : p.shape.equals("square") ? pw * 108 / 100 : pw * 3 / 2;
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(2), Ui.dp(4), Ui.dp(2), Ui.dp(4));
        FrameLayout frame = new FrameLayout(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF1C2030);
        bg.setCornerRadius(corners(this));
        frame.setBackground(bg);
        frame.setClipToOutline(true);
        TextView fallback = Ui.text(this, 12, Ui.semibold, SOFT);
        fallback.setSingleLine(false);
        fallback.setMaxLines(4);
        fallback.setGravity(Gravity.CENTER);
        fallback.setPadding(Ui.dp(8), 0, Ui.dp(8), 0);
        fallback.setText(p.name);
        frame.addView(fallback, new FrameLayout.LayoutParams(-1, -1));
        // the name stands in only until the picture comes: a see-through cover showed it through (the owner,
        // 2026-12-22: "Prime V" under the Prime Video folder's picture)
        ImageView img = new ImageView(this) {
            @Override
            public void setImageDrawable(android.graphics.drawable.Drawable d) {
                super.setImageDrawable(d);
                fallback.setVisibility(d == null ? View.VISIBLE : View.INVISIBLE);
            }
        };
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        frame.addView(img, new FrameLayout.LayoutParams(-1, -1));
        art.into(img, wide && !p.shape.equals("landscape") ? backdrop : sharper(p.poster), Ui.dp(w));
        card.addView(frame, new LinearLayout.LayoutParams(Ui.dp(w), Ui.dp(h)));
        if (wide && !p.shape.equals("landscape")) {
            // its name on the picture, as there's no poster to say it
            TextView over = Ui.text(this, 11.5f, Ui.bold, INK);
            over.setText(p.name);
            over.setSingleLine(true);
            over.setEllipsize(TextUtils.TruncateAt.END);
            over.setShadowLayer(Ui.dpf(4), 0, 0, 0xCC000000);
            over.setPadding(Ui.dp(8), 0, Ui.dp(8), Ui.dp(6));
            frame.addView(over, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        }
        // the name, and the year under it in grey, as Vesper's rows
        TextView name = Ui.text(this, 12, Ui.semibold, INK);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setText(p.name);
        card.addView(name, new LinearLayout.LayoutParams(Ui.dp(w), -2));
        ((LinearLayout.LayoutParams) name.getLayoutParams()).topMargin = Ui.dp(8);
        TextView year = Ui.text(this, 10.5f, Ui.regular, FAINT);
        year.setSingleLine(true);
        year.setEllipsize(TextUtils.TruncateAt.END);
        year.setText(p.year);
        card.addView(year, new LinearLayout.LayoutParams(Ui.dp(w), -2));
        ((LinearLayout.LayoutParams) year.getLayoutParams()).topMargin = Ui.dp(2);
        if (!named) {
            name.setVisibility(View.GONE);
            year.setVisibility(View.GONE);
        }
        // the modern layout: no year under the posters, the spotlight says it (the owner, 2026-12-05)
        if (p.year.isEmpty() || followHero != null && section == DISCOVER && posterOverride == 0) year.setVisibility(View.GONE);
        card.setFocusable(true);
        card.setClickable(true);
        // held: what to do with it, wherever it is (a folder, a search, an actor's films); rows and lists set their own
        if (!Stremio.live(p.type)) card.setOnLongClickListener(v -> {
            titleMenu(p, null);
            return true;
        });
        card.setOnClickListener(v -> {
            // its trailer, playing, kept for the page it opens (the card let it go first, so it never came)
            carryTrailer(p);
            hidePeekCard();
            dropPre();
            click.run();
        });
        GradientDrawable ring = new GradientDrawable();
        ring.setCornerRadius(corners(this));
        ring.setColor(Color.TRANSPARENT);
        ring.setStroke(Ui.dp(3), Ui.RING_TOP);
        // Continue watching's posters open no film card (owner, 2026-12-01)
        // Continue watching's too in the modern layout: its trailer behind (the owner, 2026-12-05)
        final boolean peeks = !noPeek || followHero != null;
        card.setOnFocusChangeListener((v, has) -> {
            // the spotlight following the title in focus, a moment after it stops (not each poster passed)
            if (has && followHero != null && section == DISCOVER) {
                followWhat = p;
                // said here too: without it the spotlight went on turning over the film stood on (the owner's
                // video, 2026-12-26: Proxies and Jumanji came up, ten seconds apart)
                followedAt = SystemClock.uptimeMillis();
                followSoon(p);
                readAround(v);
            }
            // resting on a title in Movies' rows: its card opens over it, as Vesper's (owner, 2026-11-29)
            main.removeCallbacks(peekCard);
            // also inside a folder or search pushed over Movies (owner, 2026-12-01)
            if (has && peeks && section == DISCOVER && !filmOnly) {
                peekFor = v;
                peekWhat = p;
                long wait = peekWait();
                if (wait > 0) {
                    main.postDelayed(peekCard, wait);
                    // its moment of film asked for now, ready when the card comes (owner, 2026-12-01)
                    prePeek(p);
                }
            } else if (!has) {
                hidePeekCard();
                dropPre();
            }
            // no frame (owner, 2026-11-28): the poster in focus grows and comes forward
            name.setTextColor(INK);
            // no shadow (a TV's graphics chip drew one per move, and the rows lagged): only the scale
            // as Nuvio's (owner, 2026-12-01): an outline round the poster in focus, in the colour chosen; the
            // poster stays its size
            v.setOutlineProvider(null);
            GradientDrawable edge = new GradientDrawable();
            edge.setCornerRadius(corners(this));
            edge.setColor(Color.TRANSPARENT);
            edge.setStroke(Ui.dp(3), ringColor(this));
            frame.setForeground(has ? edge : null);
            if (!has) unwide(v);
        });
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2);
        l.rightMargin = Ui.dp(6);
        card.setLayoutParams(l);
        cardOf.put(card, p);
        return card;
    }

    // ---- the card over a title rested on ----------------------------------------------------------

    private View peekFor, peekView;
    /** Set while Continue watching's posters are made: no film card on them. */
    private boolean noPeek;
    private Stremio.Preview peekWhat;
    private final Runnable peekCard = this::showPeekCard;

    /** Settings → Movies → Look: how long on a title before its card opens (0: never). */
    static final String PEEK_MS = "movies_peek_ms";
    /** How long a title's page is left alone before its trailer plays, full screen (ms; 0: never). */
    static final String PAGE_TRAILER = "movies_page_trailer";
    static final int PAGE_TRAILER_DEFAULT = 5_000;
    /** The card over a title comes after 5 seconds resting on it, unless set (owner, 2026-12-01: it came too soon). */
    static final int PEEK_DEFAULT = 5_000;
    private androidx.media3.exoplayer.ExoPlayer peekPlayer;
    private int peekTicket;

    private void hidePeekCard() {
        main.removeCallbacks(peekCard);
        peekTicket++;
        final android.webkit.WebView wv = peekWeb;
        peekWeb = null;
        if (wv != null) {
            wv.animate().alpha(0f).setDuration(200).start();
            main.postDelayed(() -> {
                try {
                    if (wv.getParent() instanceof ViewGroup) ((ViewGroup) wv.getParent()).removeView(wv);
                    wv.destroy();
                } catch (RuntimeException ignored) {
                }
            }, 260);
        }
        final androidx.media3.exoplayer.ExoPlayer pp = peekPlayer;
        peekPlayer = null;
        peekTrailerId = null;
        if (pp != null && PlayVideo.preview == pp) PlayVideo.preview = null;
        // let go once its picture has faded, not at once (a hard cut)
        if (pp != null) main.postDelayed(() -> {
            try {
                pp.release();
            } catch (RuntimeException ignored) {
            }
        }, 260);
        peekView = null;
        HomeKeys.trailer(this, false);
        if (widened != null) unwide(widened);
        final FrameLayout stage = followStage;
        if (stage != null && stage.getChildCount() > 0) {
            for (int i = 0; i < stage.getChildCount(); i++) stage.getChildAt(i).animate().alpha(0f).setDuration(200).start();
            main.postDelayed(() -> {
                if (peekPlayer == null) stage.removeAllViews();
            }, 260);
        }
    }

    /** Its picture across, its name, IMDb, year, length and what it's about; OK still opens its page. */
    /** Settings → Movies → Look: the outline's colour round the poster in focus (blue unless chosen). */
    static final String RING_KEY = "movies_ring";
    static final int[] RINGS = {Tint.ORANGE, 0xFFFFFFFF, 0xFFF2B33D, 0xFFE5304A, 0xFF22C55E, 0xFF9B59B6};

    static int ringColor(Context c) {
        // the first choice is Lumen's own colour, whichever it is now
        int r = Prefs.of(c).getInt(RING_KEY, RINGS[0]);
        return r == RINGS[0] ? Tint.main : r;
    }

    /** The poster opened out in its place: its old width, and how its lines were, to put back. */
    private Runnable unwideNow;
    private View widened;

    private void unwide(View card) {
        if (widened != card || unwideNow == null) return;
        Runnable r = unwideNow;
        unwideNow = null;
        widened = null;
        r.run();
    }

    /**
     * Resting on a title, as Nuvio's (owner, 2026-12-01): the poster opens out where it is into its wide
     * picture with its logo, the titles after it moving along, and what it is and what it's about under it;
     * a moment of the film plays over the picture.
     */
    private void showPeekCard() {
        hidePeekCard();
        final View at = peekFor;
        Stremio.Preview p = peekWhat;
        if (at == null || p == null || !at.isAttachedToWindow() || !at.hasFocus() || isDestroyed()) return;
        if (!(at instanceof LinearLayout) || !(((LinearLayout) at).getChildAt(0) instanceof FrameLayout)) return;
        final LinearLayout cardL = (LinearLayout) at;
        final FrameLayout frame0 = (FrameLayout) cardL.getChildAt(0);
        JSONObject o = p.raw;
        String back = o.optString("background", "");
        if (back.isEmpty() && p.id.startsWith("tt")) back = "https://images.metahub.space/background/medium/" + p.id + "/img";
        if (back.isEmpty()) back = p.poster;
        final int w0 = frame0.getLayoutParams().width, h0 = frame0.getLayoutParams().height;
        final int w1 = Math.max(w0, h0 * 16 / 9);
        // the wide picture over the poster, the logo (or the name) at its foot
        final FrameLayout pic = new FrameLayout(this);
        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        pic.addView(img, new FrameLayout.LayoutParams(-1, -1));
        art.into(img, back, w1);
        View fade = new View(this);
        fade.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xE6000000, 0x00000000}));
        pic.addView(fade, new FrameLayout.LayoutParams(-1, h0 / 2, Gravity.BOTTOM));
        String logo = o.optString("logo", "");
        if (logo.isEmpty() && p.id.startsWith("tt")) logo = "https://images.metahub.space/logo/medium/" + p.id + "/img";
        final TextView nm = Ui.text(this, 18, Ui.heavy, 0xFFFFFFFF);
        nm.setText(p.name);
        nm.setSingleLine(true);
        nm.setEllipsize(TextUtils.TruncateAt.END);
        FrameLayout.LayoutParams nl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        nl.setMargins(Ui.dp(14), 0, Ui.dp(14), Ui.dp(12));
        final ImageView lg = new ImageView(this);
        lg.setScaleType(ImageView.ScaleType.FIT_START);
        lg.setAdjustViewBounds(true);
        FrameLayout.LayoutParams ll = new FrameLayout.LayoutParams(w1 / 2, h0 / 4, Gravity.BOTTOM | Gravity.START);
        ll.setMargins(Ui.dp(14), 0, 0, Ui.dp(12));
        pic.addView(lg, ll);
        pic.addView(nm, nl);
        if (!logo.isEmpty()) {
            nm.setVisibility(View.INVISIBLE);
            art.into(lg, logo, w1 / 2);
            // no logo after all: the name
            main.postDelayed(() -> {
                if (lg.getDrawable() == null) nm.setVisibility(View.VISIBLE);
            }, 2500);
        }
        pic.setAlpha(0f);
        frame0.addView(pic, new FrameLayout.LayoutParams(-1, -1));
        pic.animate().alpha(1f).setDuration(220).start();
        // what it is, and what it's about, under it in place of its name and year
        // the card keeps its height, so the row never moves up or down as it opens (the owner, 2026-12-05: the
        // year under the posters went full and short): the lines under it only take the room its name and year
        // had; none had any (names off), or the spotlight already says it all: they stay as they are
        int keepH = 0;
        for (int i = 1; i < cardL.getChildCount(); i++) {
            View c = cardL.getChildAt(i);
            if (c.getVisibility() != View.VISIBLE) continue;
            keepH += c.getHeight();
            if (c.getLayoutParams() instanceof LinearLayout.LayoutParams) keepH += ((LinearLayout.LayoutParams) c.getLayoutParams()).topMargin;
        }
        final boolean words = keepH > 0 && followHero == null;
        final java.util.List<View> lines = new ArrayList<>();
        final java.util.List<Integer> was = new ArrayList<>();
        if (words) for (int i = 1; i < cardL.getChildCount(); i++) {
            View c = cardL.getChildAt(i);
            lines.add(c);
            was.add(c.getVisibility());
            c.setVisibility(View.GONE);
        }
        final LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        List<String> bits = new ArrayList<>();
        bits.add(getString(p.type.equals("series") ? R.string.hero_series : R.string.hero_movie));
        org.json.JSONArray gs = o.optJSONArray("genres");
        if (gs == null) gs = o.optJSONArray("genre");
        if (gs != null && gs.length() > 0) bits.add(gs.optString(0));
        if (!p.year.isEmpty()) bits.add(p.year);
        if (!o.optString("imdbRating", "").isEmpty()) bits.add("IMDb " + o.optString("imdbRating"));
        TextView meta = Ui.text(this, 11.5f, Ui.semibold, 0xD9FFFFFF);
        meta.setText(TextUtils.join("  ·  ", bits));
        meta.setSingleLine(true);
        info.addView(meta, new LinearLayout.LayoutParams(w1, -2));
        final TextView ab = Ui.text(this, 11.5f, Ui.regular, SOFT);
        ab.setSingleLine(false);
        ab.setMaxLines(2);
        ab.setEllipsize(TextUtils.TruncateAt.END);
        String about = o.optString("description", "");
        ab.setText(about);
        info.addView(ab, new LinearLayout.LayoutParams(w1, -2));
        ((LinearLayout.LayoutParams) meta.getLayoutParams()).topMargin = Ui.dp(8);
        ((LinearLayout.LayoutParams) ab.getLayoutParams()).topMargin = Ui.dp(3);
        if (words) cardL.addView(info, new LinearLayout.LayoutParams(-2, keepH));
        if (about.isEmpty()) {
            final String mt = p.type, mid = p.id;
            final Context ctx = getApplicationContext();
            net.execute(() -> {
                String d = "";
                try {
                    Stremio.Meta m = Stremio.meta(Stremio.installed(ctx), mt, mid);
                    if (m != null) d = m.description;
                } catch (RuntimeException ignored) {
                }
                final String said = d;
                if (!said.isEmpty()) main.post(() -> ab.setText(said));
            });
        }
        // it opens out, the titles after it moving along
        final android.animation.ValueAnimator grow = android.animation.ValueAnimator.ofInt(w0, w1);
        grow.setDuration(280);
        grow.setInterpolator(new android.view.animation.DecelerateInterpolator());
        grow.addUpdateListener(an -> {
            frame0.getLayoutParams().width = (int) an.getAnimatedValue();
            frame0.requestLayout();
        });
        grow.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator an) {
                at.requestRectangleOnScreen(new android.graphics.Rect(0, 0, at.getWidth(), at.getHeight()), false);
            }
        });
        grow.start();
        widened = at;
        // in a grid (no row to scroll), a card near the right edge would open out past it: it and the titles
        // before it slide left by as much, and back as it closes (the owner, 2026-12-03)
        final List<View> slid = new ArrayList<>();
        boolean scrolls = false;
        for (android.view.ViewParent vp = at.getParent(); vp != null; vp = vp.getParent()) if (vp instanceof HorizontalScrollView) scrolls = true;
        if (!scrolls && at.getParent() instanceof ViewGroup) {
            int[] xy = new int[2], rxy = new int[2];
            at.getLocationOnScreen(xy);
            ViewGroup row0 = (ViewGroup) at.getParent();
            row0.getLocationOnScreen(rxy);
            int screen = getResources().getDisplayMetrics().widthPixels;
            // the row's own right edge, where it cut the card off (still cut once it slid by the screen's alone)
            int edge = Math.min(screen - Ui.dp(24), rxy[0] + row0.getWidth() - row0.getPaddingRight());
            int over = xy[0] + (at.getWidth() - w0) + w1 - edge;
            if (over > 0) {
                ViewGroup row = row0;
                row.setClipChildren(false);
                row.setClipToPadding(false);
                if (row.getParent() instanceof ViewGroup) ((ViewGroup) row.getParent()).setClipChildren(false);
                // the row as wide as the card needs, or the card was cut where the row ended (a black strip, the
                // owner, 2026-12-03); back to its width as it closes
                final ViewGroup.LayoutParams rl = row.getLayoutParams();
                final int wasW = rl.width;
                rl.width = row.getWidth() + over + Ui.dp(8);
                row.requestLayout();
                rowBack = () -> {
                    rl.width = wasW;
                    row.requestLayout();
                };
                for (int i = 0; i <= row.indexOfChild(at); i++) {
                    View v = row.getChildAt(i);
                    v.animate().translationX(-over).setDuration(280).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
                    slid.add(v);
                }
            }
        }
        // put back softly (owner, 2026-12-01: it shut hard): the picture and its film fade as it narrows
        unwideNow = () -> {
            grow.cancel();
            cardL.removeView(info);
            for (int i = 0; i < lines.size(); i++) lines.get(i).setVisibility(was.get(i));
            pic.animate().alpha(0f).setDuration(220).withEndAction(() -> frame0.removeView(pic)).start();
            final android.animation.ValueAnimator shrink = android.animation.ValueAnimator.ofInt(frame0.getLayoutParams().width, w0);
            shrink.setDuration(240);
            shrink.setInterpolator(new android.view.animation.DecelerateInterpolator());
            // the row under it moved back by as much as it narrows, so the poster now in focus (after it in the
            // row) stays where it is, rather than sliding left and back (the owner, 2026-12-05: "va brincando")
            HorizontalScrollView hsv0 = null;
            for (android.view.ViewParent vp = cardL.getParent(); vp != null; vp = vp.getParent())
                if (vp instanceof HorizontalScrollView) {
                    hsv0 = (HorizontalScrollView) vp;
                    break;
                }
            final HorizontalScrollView hsv = hsv0;
            final int[] prevW = {frame0.getLayoutParams().width};
            shrink.addUpdateListener(an -> {
                int nw = (int) an.getAnimatedValue();
                int d = prevW[0] - nw;
                prevW[0] = nw;
                frame0.getLayoutParams().width = nw;
                frame0.requestLayout();
                View f = getCurrentFocus();
                if (hsv != null && d != 0 && f != null && f != cardL && cardL.getParent() instanceof ViewGroup && f.getParent() == cardL.getParent()) {
                    ViewGroup strip = (ViewGroup) cardL.getParent();
                    if (strip.indexOfChild(f) > strip.indexOfChild(cardL)) hsv.scrollBy(-d, 0);
                }
            });
            shrink.start();
            for (View v : slid) v.animate().translationX(0f).setDuration(240).withEndAction(() -> {
                if (rowBack != null) {
                    rowBack.run();
                    rowBack = null;
                }
            }).start();
        };
        final View card = pic;
        peekView = card;
        // a moment of the film itself over the picture, muted, from one of its sources (a sharp but
        // light one), as Vesper plays its trailer there (owner, 2026-11-29: "something of the film")
        final int ticket = ++peekTicket;
        // the title's YouTube trailer first, as Nuvio's (the owner, 2026-12-03), read by NewPipe and played in
        // Lumen's own player (YouTube's embedded one froze the app, 2026-12-01); none: a moment of the film
        final String type = p.type, id = p.id, name = p.name;
        final JSONObject raw0 = p.raw;
        final Context app = getApplicationContext();
        net.execute(() -> {
            final String[] t = trailerLink(app, raw0, type, id, () -> ticket != peekTicket);
            if (ticket != peekTicket) return;
            // behind the whole screen in the modern layout: at 1080p, and its page carries that very one on
            final String yt = t[0], big = followStage == null || Perf.lowEnd(app) ? null : Trailers.largeUrl(yt), link = big != null ? big : t[1];
            if (link != null) {
                final PlayVideo.Item tr = new PlayVideo.Item(name, link, "", "", false, Trailers.headers(link));
                final String snd = Trailers.soundUrl(yt);
                main.post(() -> {
                    if (ticket == peekTicket && peekView == card) {
                        dropPre();
                        peekSound = snd;
                        playPeek(pic, tr, null, 0);
                        peekTrailerId = id;
                    }
                });
                return;
            }
            if (!type.equals("movie")) return;
            main.post(() -> {
                if (ticket != peekTicket || peekView != card) return;
                // made while resting on it: on at once
                if (prePlayer != null && id.equals(preId)) {
                    androidx.media3.exoplayer.ExoPlayer pp = prePlayer;
                    prePlayer = null;
                    preId = null;
                    playPeek(pic, null, pp, 0);
                    return;
                }
                net.execute(() -> {
                    final PlayVideo.Item it = peekPick(app, type, id, name, () -> ticket != peekTicket);
                    final String lang = it == null ? null : Tmdb.originalLanguage(app, id, type);
                    if (it != null) main.post(() -> {
                        if (ticket == peekTicket && peekView == card) {
                            peekLang = lang;
                            playPeek(pic, it, null, 8 * 60_000L);
                        }
                    });
                });
            });
        });
    }

    /** A source for the card's moment of film: the sharpest up to 1080p (owner, 2026-12-01: the biggest), never 4K. */
    private static PlayVideo.Item peekPick(Context app, String type, String id, String name, java.util.function.BooleanSupplier gone) {
        PlayVideo.Item pick = null;
        try {
            List<List<Stremio.Stream>> per = new ArrayList<>();
            for (Stremio.Addon a : Stremio.installed(app)) {
                if (gone.getAsBoolean()) return null;
                if (!a.serves("stream", type, id)) continue;
                List<Stremio.Stream> got;
                try {
                    got = Stremio.streams(a, type, id);
                } catch (Exception ignored) {
                    continue;
                }
                per.add(got);
                // the first add-on with a link that plays as it is; one giving only torrents (no link) stopped
                // the search, and the moment of film never came (the owner, 2026-12-03)
                boolean playable = false;
                for (Stremio.Stream st : got) if (st.url.startsWith("http")) { playable = true; break; }
                if (playable) break;
            }
            int best = -1;
            for (List<Stremio.Stream> l : per) for (Stremio.Stream st : l) {
                if (!st.url.startsWith("http")) continue;
                int q = SourceRules.quality(st.name + " " + st.title);
                int rank = q == 1080 ? 4 : q == 720 ? 3 : q == 1440 ? 2 : q > 0 && q < 2160 ? 1 : q == 0 ? 1 : 0;
                if (rank > best) {
                    best = rank;
                    pick = new PlayVideo.Item(name, st.url, "", "", false, st.headers);
                }
            }
        } catch (RuntimeException e) {
            Trouble.caught("card preview", e);
        }
        return pick;
    }

    /** Resting on a film: its source found and its player filling, hidden, before its card comes. */
    private androidx.media3.exoplayer.ExoPlayer prePlayer;
    private String preId;
    private int preTicket;

    /** The trailer found while resting on a title (its YouTube id), for its card. */
    private String preYt, preYtFor;
    private android.webkit.WebView peekWeb;

    private void prePeek(final Stremio.Preview p) {
        dropPre();
        if (p == null || p.id.startsWith("folder:")) return;
        final int ticket = ++preTicket;
        final Context app = getApplicationContext();
        net.execute(() -> {
            if (!p.type.equals("movie") || ticket != preTicket) return;
            final PlayVideo.Item it = peekPick(app, p.type, p.id, p.name, () -> ticket != preTicket);
            if (it == null) return;
            final String lang = Tmdb.originalLanguage(app, p.id, p.type);
            main.post(() -> {
                if (ticket != preTicket || isDestroyed()) return;
                try {
                    androidx.media3.exoplayer.ExoPlayer pp = peekPlayer(this);
                    pp.setVolume(0f);
                    if (lang != null) pp.setTrackSelectionParameters(pp.getTrackSelectionParameters().buildUpon().setPreferredAudioLanguage(lang).build());
                    // some minutes in: past the studio logos
                    pp.setMediaSource(PlayVideo.source(this, it), 8 * 60_000L);
                    pp.prepare();
                    pp.setPlayWhenReady(false);
                    prePlayer = pp;
                    preId = p.id;
                } catch (RuntimeException | LinkageError e) {
                    Trouble.caught("card preview", e);
                }
            });
        });
    }

    private void dropPre() {
        preTicket++;
        androidx.media3.exoplayer.ExoPlayer pp = prePlayer;
        prePlayer = null;
        preId = null;
        if (pp != null) {
            try {
                pp.release();
            } catch (RuntimeException ignored) {
            }
        }
    }

    static androidx.media3.exoplayer.ExoPlayer peekPlayer(Context c) {
        return new androidx.media3.exoplayer.ExoPlayer.Builder(c, PlayVideo.renderers(c))
                .setLoadControl(new androidx.media3.exoplayer.DefaultLoadControl.Builder().setBufferDurationsMs(6_000, 20_000, 2_500, 4_000).setTargetBufferBytes(24 << 20).setPrioritizeTimeOverSizeThresholds(false).build())
                .build();
    }

    private String peekSound;
    /** The title whose YouTube trailer the card plays: opened, its page carries the trailer on. */
    private String peekTrailerId;
    /**
     * A trailer carried from a card into its title's page, playing on, with no loading (the owner, 2026-12-03);
     * a static, for the page may open in its own screen.
     */
    static androidx.media3.exoplayer.ExoPlayer carried;
    static String carriedId;
    /** Opening a title while its card plays the trailer: 0 the trailer full screen as it was, 1 the same with its sound on, 2 its page only. */
    static final String TRAILER_IN = "trailer_in";

    /** Its card's trailer kept for the title's page, before the card lets its player go. */
    private void carryTrailer(Stremio.Preview p) {
        if (peekPlayer == null || p == null || !p.id.equals(peekTrailerId)) return;
        int how = Prefs.of(this).getInt(TRAILER_IN, 0);
        if (how == 2) return;
        if (carried != null) {
            try {
                carried.release();
            } catch (RuntimeException ignored) {
            }
        }
        carried = peekPlayer;
        carriedId = p.id;
        if (how == 1) carried.setVolume(1f);
        peekPlayer = null;
        peekTrailerId = null;
    }
    /** A grid row widened for a card opening out at its edge: put back. */
    private Runnable rowBack;
    /** The language the film was made in, for its moment's sound; null: as the file has it. */
    private String peekLang;

    /** A trailer that came to its end: it fades into the picture under it, and its player goes. */
    private void peekOver(final androidx.media3.exoplayer.ExoPlayer pp, final View tv) {
        peekPlayer = null;
        peekTrailerId = null;
        if (PlayVideo.preview == pp) PlayVideo.preview = null;
        HomeKeys.trailer(this, false);
        tv.animate().alpha(0f).setDuration(500).start();
        main.postDelayed(() -> {
            try {
                pp.release();
            } catch (RuntimeException ignored) {
            }
            if (tv.getParent() instanceof ViewGroup) ((ViewGroup) tv.getParent()).removeView(tv);
        }, 560);
    }

    private void playPeek(FrameLayout pic, PlayVideo.Item it, androidx.media3.exoplayer.ExoPlayer ready, long fromMs) {
        // the modern layout: behind everything, the whole screen, not in the card; a collection's folder opened over
        // Movies plays it in the card, where it's seen (the owner, 2026-12-07: it played behind the folder)
        if (followStage != null && followStage.isAttachedToWindow() && followHero != null
                && followHero.getParent() instanceof View && isInside(pic, (View) followHero.getParent())) {
            followStage.removeAllViews();
            pic = followStage;
        }
        try {
            android.view.TextureView tv = new android.view.TextureView(this);
            tv.setAlpha(0f);
            pic.addView(tv, Math.min(1, pic.getChildCount()), new FrameLayout.LayoutParams(-1, -1));
            final androidx.media3.exoplayer.ExoPlayer pp = ready != null ? ready : peekPlayer(this);
            peekPlayer = pp;
            pp.setVideoTextureView(tv);
            pp.setVolume(0f);
            pp.addListener(new androidx.media3.common.Player.Listener() {
                @Override
                public void onRenderedFirstFrame() {
                    if (peekPlayer == pp) tv.animate().alpha(1f).setDuration(300).start();
                    // black bands baked into the trailer (a wide film in a 16:9 file): zoomed past them, so it fills
                    // the screen (the owner, 2026-12-05)
                    // looked at again every few seconds: a trailer often opens on a full picture and its bands come later
                    // (the owner, 2026-12-22: a black band over the top while it played)
                    for (int k = 1; k <= 12; k++) tv.postDelayed(() -> cropBands(tv), 1500L + (k - 1) * 4000L);
                }

                private int tries;

                @Override
                public void onVideoSizeChanged(androidx.media3.common.VideoSize z) {
                    shape(tv, z, true);
                }

                @Override
                public void onPlaybackStateChanged(int state) {
                    if (state == androidx.media3.common.Player.STATE_ENDED && peekPlayer == pp) peekOver(pp, tv);
                }

                @Override
                public void onPlayerError(androidx.media3.common.PlaybackException e) {
                    if (peekPlayer != pp) return;
                    // a moment's link dropping after a while (the owner, 2026-12-24: in a collection it stopped):
                    // taken up again where it was, three times, before the picture comes back
                    if (++tries <= 3) {
                        tv.postDelayed(() -> {
                            if (peekPlayer != pp) return;
                            try {
                                pp.prepare();
                                pp.setPlayWhenReady(true);
                            } catch (RuntimeException ignored) {
                            }
                        }, 1500);
                        return;
                    }
                    tv.setVisibility(View.GONE);
                }
            });
            if (ready == null) {
                // a film: some minutes in, past the studio logos; a trailer: from its start, its sound beside
                // it (YouTube gives the two apart), muted until Volume up
                androidx.media3.exoplayer.source.MediaSource src = PlayVideo.source(this, it);
                String lang = peekLang;
                peekLang = null;
                if (lang != null) pp.setTrackSelectionParameters(pp.getTrackSelectionParameters().buildUpon().setPreferredAudioLanguage(lang).build());
                String snd = peekSound;
                peekSound = null;
                if (snd != null) src = new androidx.media3.exoplayer.source.MergingMediaSource(src,
                        PlayVideo.source(this, new PlayVideo.Item(it.title, snd, "", "", false, Trailers.headers(snd))));
                pp.setMediaSource(src, fromMs);
                // played once: at its end the title's picture comes back (the owner, 2026-12-26; it started over before)
                pp.prepare();
            }
            // Volume up on the remote: its sound on (the owner, 2026-12-03)
            PlayVideo.preview = pp;
            HomeKeys.trailer(this, true);
            pp.setPlayWhenReady(true);
        } catch (RuntimeException | LinkageError e) {
            Trouble.caught("card preview", e);
        }
    }

    /** {@code tv} in its film's own shape (it fills its view otherwise, a wide one drawn tall): whole, or filling with {@code cover}. */
    static void shape(android.view.TextureView tv, androidx.media3.common.VideoSize z, boolean cover) {
        if (z == null || z.width <= 0 || z.height <= 0) return;
        View box = tv.getParent() instanceof View ? (View) tv.getParent() : tv;
        float w = box.getWidth(), h = box.getHeight();
        if (w <= 0 || h <= 0) {
            w = tv.getResources().getDisplayMetrics().widthPixels;
            h = tv.getResources().getDisplayMetrics().heightPixels;
        }
        float k = z.width * z.pixelWidthHeightRatio / z.height / (w / h);
        // a hair's difference isn't worth a line of black
        if (Math.abs(k - 1f) < 0.01f) k = 1f;
        boolean wide = k > 1f;
        tv.setScaleX(cover ? wide ? k : 1f : wide ? 1f : k);
        tv.setScaleY(cover ? wide ? 1f : 1f / k : wide ? 1f / k : 1f);
    }

    /** Zooms {@code tv} past black bands at its top and bottom, judged from a small copy of its picture. */
    static void cropBands(android.view.TextureView tv) {
        try {
            if (!tv.isAvailable() || !tv.isAttachedToWindow()) return;
            android.graphics.Bitmap bm = tv.getBitmap(48, 27);
            if (bm == null) return;
            int band = 0;
            for (int y = 0; y < 27 / 2; y++) {
                boolean dark = true;
                // the top band alone decides: the bottom is under the page's shade, and words there (a title, "in
                // theaters") kept it from counting as a band
                for (int x = 0; x < 48 && dark; x += 3) {
                    int c1 = bm.getPixel(x, y);
                    if (Color.red(c1) + Color.green(c1) + Color.blue(c1) > 54) dark = false;
                }
                if (!dark) break;
                band = y + 1;
            }
            bm.recycle();
            if (band < 2 || band > 6) return;
            float sc = 27f / (27f - 2f * band);
            // only ever closer, never back out (a dark scene for a moment isn't a band going)
            if (sc > tv.getScaleX() + 0.01f) tv.animate().scaleX(sc).scaleY(sc).setDuration(300).start();
        } catch (RuntimeException ignored) {
        }
    }

    /** A title's trailer that YouTube gives: {its YouTube id, its link}, the link null with none. Up to three of its
     *  trailers are asked, past those with an age limit; with {@code sharpest}, past soft ones too, and the widest is
     *  taken. Off the main thread. */
    static String[] trailerLink(Context app, JSONObject raw, String type, String id, java.util.function.BooleanSupplier gone) {
        return trailerLink(app, raw, type, id, gone, false);
    }

    static String[] trailerLink(Context app, JSONObject raw, String type, String id, java.util.function.BooleanSupplier gone, boolean sharpest) {
        String[] got = {null, null};
        java.util.Set<String> ids = new java.util.LinkedHashSet<>(), asked = new java.util.HashSet<>();
        trailersOf(raw, ids);
        String imdb = id.startsWith("tt") ? id : raw.optString("imdb_id");
        int place = 0, failed = 0;
        while (asked.size() < 5 && failed < 3 && !gone.getAsBoolean()) {
            String yt = null;
            for (String x : ids) if (!asked.contains(x)) {
                yt = x;
                break;
            }
            if (yt == null) {
                // its own list used up: the add-ons' details, then TMDB's, then Cinemeta's. Many titles come with none, or
                // only with one YouTube won't give (the owner, 2026-12-28: some films had it and others not)
                if (got[1] != null || place == 3) break;
                place++;
                try {
                    if (place == 1) {
                        Stremio.Meta m = Stremio.meta(Stremio.installed(app), type, id);
                        if (m != null) {
                            trailersOf(m.raw, ids);
                            if (!imdb.startsWith("tt")) imdb = m.raw.optString("imdb_id", m.id);
                        }
                    } else if (place == 2) {
                        for (String x : Tmdb.trailers(app, imdb.startsWith("tt") ? imdb : id, type)) if (!Trailers.refused(x)) ids.add(x);
                    } else if (imdb.startsWith("tt")) {
                        trailersOf(new JSONObject(PlayNet.text("https://v3-cinemeta.strem.io/meta/" + ("series".equals(type) ? "series" : "movie") + "/" + imdb + ".json",
                                java.util.Collections.<String, String>emptyMap(), 4 << 20)).getJSONObject("meta"), ids);
                    }
                } catch (java.io.IOException | org.json.JSONException | RuntimeException ignored) {
                    // the next place
                }
                continue;
            }
            String link = Trailers.videoUrl(yt, gone);
            // a moment's trouble: that one once more
            if (link == null && !Trailers.refused(yt) && !gone.getAsBoolean()) {
                failed++;
                link = Trailers.videoUrl(yt, gone);
            }
            asked.add(yt);
            if (link == null) continue;
            if (got[1] == null || Trailers.across(yt) > Trailers.across(got[0]) * 5 / 4) got = new String[]{yt, link};
            if (!sharpest || Trailers.across(got[0]) >= 1700 || asked.size() >= 3) break;
        }
        if (got[1] == null && !gone.getAsBoolean()) {
            int no = 0;
            for (String x : asked) if (Trailers.refused(x)) no++;
            Trouble.note("TRAILER", "none: " + ids.size() + " listed, " + asked.size() + " asked, " + no + " refused by YouTube, " + failed + " failed" + (Tmdb.on(app) ? "" : ", no TMDB key"));
        }
        return got;
    }

    private static void trailersOf(JSONObject raw, java.util.Set<String> out) {
        for (String[] k : new String[][]{{"trailerStreams", "ytId"}, {"trailers", "source"}}) {
            org.json.JSONArray a = raw.optJSONArray(k[0]);
            for (int i = 0; a != null && i < a.length(); i++) {
                JSONObject t = a.optJSONObject(i);
                String yt = t == null ? "" : t.optString(k[1]);
                if (!yt.isEmpty() && !Trailers.refused(yt)) out.add(yt);
            }
        }
    }

    // ---- Search ------------------------------------------------------------------------------

    boolean embedded() {
        return embedded;
    }

    void settings(String page) {
        host.settings(page);
    }

    View findSports() {
        return findPage(SPORTS);
    }

    /** Search over Sports' games (today to the day after) or Live TV's channels, as typed. */
    private View findPage(final int what) {
        ScrollView sv = scroller();
        LinearLayout col = column(sv);
        // the channel in focus previewed at the right, as in Live TV (owner, 2026-11-29): OK previews it, OK again full screen
        if (livePage != null) livePage.quiet();
        final LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.HORIZONTAL);
        page.addView(sv, new LinearLayout.LayoutParams(0, -1, 1f));
        final Peek peek = new Peek(this);
        page.addView(peek.view, new LinearLayout.LayoutParams(Ui.dp(360), -1));
        page.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                peek.away();
            }
        });
        final Runnable[] chTyped = new Runnable[1];
        final int[] chN = {0};
        final String[] chAsked = {""};
        // small and high: a short title and a narrow box at the top (the owner, 2026-12-21)
        col.setPadding(col.getPaddingLeft(), Ui.dp(8), col.getPaddingRight(), col.getPaddingBottom());
        TextView fh = Ui.text(this, 15, Ui.heavy, INK);
        fh.setText(R.string.find_channels);
        col.addView(fh, lp(-1, -2, 0, 0, 0, 6));
        EditText box = field(getString(what == SPORTS ? R.string.find_sports_hint : R.string.find_channels_hint), InputType.TYPE_CLASS_TEXT);
        box.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        box.setTextSize(13);
        box.setPadding(Ui.dp(14), Ui.dp(7), Ui.dp(14), Ui.dp(7));
        box.setBackground(pill(0x1FFFFFFF, 18));
        box.setOnFocusChangeListener((v, has) -> v.setBackground(pill(has ? 0x40FFFFFF : 0x1FFFFFFF, 18)));
        col.addView(box, lp(Ui.dp(320), -2, 0, 0, 0, 12));
        final LinearLayout results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        col.addView(results, lp(-1, -2, 0, 0, 0, 0));
        final Context app = getApplicationContext();
        Runnable go = () -> {
            final String q = Sports.norm(box.getText().toString().trim());
            final int ask = ++chN[0];
            results.removeAllViews();
            if (q.isEmpty()) return;
            working(getString(R.string.find_looking));
            find.execute(() -> {
                final List<Sports.Game> games = new ArrayList<>();
                final List<M3u.Channel> chans = new ArrayList<>();
                final java.util.Map<M3u.Channel, String> listed = new java.util.HashMap<>();
                // the guide too, as Vesper's search: a channel whose guide lists it (the game on now or later
                // today), first; then the channels by name; then (in Sports) the games
                // the guide is never waited on: by name at once, and the guide's listings once it's read
                // (a guide that didn't answer left the search on Looking: owner, 2026-12-02)
                if (!Guide.any() && GUIDE_ASKED.compareAndSet(false, true)) {
                    new SafeThread(() -> {
                        try {
                            Guide.ready(app);
                        } catch (RuntimeException e) {
                            Trouble.caught("guide for search", e);
                        } finally {
                            GUIDE_ASKED.set(false);
                        }
                    }, "guide").start();
                }
                final long now = System.currentTimeMillis();
                final List<M3u.Channel> byGuide = new ArrayList<>(), byName = new ArrayList<>();
                final java.util.Map<M3u.Channel, Long> startOf = new java.util.HashMap<>();
                java.text.DateFormat hm = android.text.format.DateFormat.getTimeFormat(app);
                for (M3u.Playlist p : M3u.shown(app)) {
                    for (M3u.Channel c : M3u.channels(app, p)) {
                        if (Countries.divider(c.name)) continue;
                        if (byName.size() < 200 && Sports.norm(c.name).contains(q)) byName.add(c);
                        if (byGuide.size() >= 120 || q.length() < 3) continue;
                        for (Guide.Show sh : Guide.shows(c, now, now + 12 * 3600_000L)) {
                            if (!Sports.norm(sh.title).contains(q)) continue;
                            byGuide.add(c);
                            startOf.put(c, sh.start <= now ? 0L : sh.start);
                            listed.put(c, (sh.start <= now ? getString(R.string.find_guide_now) : hm.format(new java.util.Date(sh.start))) + "  ·  " + sh.title);
                            break;
                        }
                    }
                }
                java.util.Collections.sort(byGuide, (x, y) -> Long.compare(startOf.get(x), startOf.get(y)));
                chans.addAll(byGuide);
                for (M3u.Channel c : byName) if (!listed.containsKey(c)) chans.add(c);
                Trouble.note("FIND", byGuide.size() + " by the guide, " + byName.size() + " by name");
                // in Sports: teams (ESPN's search) and competitions by name too, first (owner, 2026-12-01)
                final List<SportsTeams.Team> teams = what == SPORTS ? SportsTeams.findTeams(box.getText().toString()) : new ArrayList<>();
                final List<Sports.League> comps = what == SPORTS ? SportsTeams.findLeagues(q) : new ArrayList<>();
                if (what == SPORTS) {
                    for (int d = 0; d < 3; d++) {
                        for (Sports.Game g : Sports.day(d)) {
                            if (Sports.norm(g.home + " " + g.away + " " + g.league + " " + g.homeShort + " " + g.awayShort).contains(q)) games.add(g);
                        }
                    }
                    Sports.sort(games);
                }
                main.post(() -> {
                    if (isDestroyed()) return;
                    done();
                    // a newer name typed meanwhile has the results
                    if (ask != chN[0]) return;
                    if (games.isEmpty() && chans.isEmpty() && teams.isEmpty() && comps.isEmpty()) {
                        TextView t = Ui.text(this, 13, Ui.regular, SOFT);
                        t.setText(R.string.find_nothing);
                        results.addView(t);
                        return;
                    }
                    if (!teams.isEmpty()) section(results, getString(R.string.find_teams));
                    for (final SportsTeams.Team tm : teams) {
                        results.addView(SportsTeams.row(this, tm.name + (Teams.follows(this, tm.id) ? "  ★" : ""), tm.league, tm.logo,
                                () -> push(SportsTeams.teamPage(this, tm))));
                    }
                    if (!comps.isEmpty()) section(results, getString(R.string.find_comps));
                    for (final Sports.League l : comps) {
                        results.addView(SportsTeams.row(this, l.name, SportsPage.nameOf(this, l.sport), Sports.LEAGUE_LOGOS.get(l.name),
                                () -> push(SportsTeams.leaguePage(this, l))));
                    }
                    if ((!teams.isEmpty() || !comps.isEmpty()) && !chans.isEmpty()) section(results, getString(R.string.find_channels));
                    for (int i = 0; i < chans.size(); i++) {
                        final int at = i;
                        final M3u.Channel c = chans.get(i);
                        String said = listed.get(c);
                        View row = listRow(Countries.shown(app, c.name), said != null ? said : Countries.label(c.group), c.logo, () -> {
                            // OK: its preview at the right; OK on the one previewing: full screen with its player
                            // in Recent from its first moment, found by search too (the owner, 2026-12-03)
                            M3u.played(app, c.url);
                            if (!peek.previewing(c) && Prefs.of(this).getBoolean(LivePage.PREVIEW_FIRST, true)) {
                                peek.preview(c);
                                return;
                            }
                            List<PlayVideo.Item> items = channelItems(app, chans);
                            if (Prefs.of(this).getString(PLAYER, "internal").equals("internal")) peek.handTo(c, items.get(at).url);
                            else peek.away();
                            play(act, items, at);
                        });
                        flagOn(row, c);
                        row.setOnFocusChangeListener(chainFocus(row.getOnFocusChangeListener(), (v, has) -> {
                            if (has) peek.focus(c);
                        }));
                        // hold OK: give it a sport or a competition, as in Live TV
                        row.setOnLongClickListener(v -> {
                            Pins.menu(act, c);
                            return true;
                        });
                        results.addView(row);
                    }
                    for (final Sports.Game g : games) {
                        String when = g.live() ? "● " + g.clock : g.state.equals("post") ? g.awayScore + " – " + g.homeScore + "  ·  " + g.clock
                                : new java.text.SimpleDateFormat("EEE d MMM, HH:mm", java.util.Locale.getDefault()).format(new java.util.Date(g.startMs));
                        results.addView(listRow(g.away + "  v  " + g.home, g.league + "  ·  " + when, g.homeLogo,
                                () -> push(new GamePage(this, g).view())));
                    }
                });
            });
        };
        box.setOnEditorActionListener((v, action, e) -> {
            if (action == EditorInfo.IME_ACTION_SEARCH || action == EditorInfo.IME_ACTION_DONE
                    || e != null && e.getKeyCode() == KeyEvent.KEYCODE_ENTER && e.getAction() == KeyEvent.ACTION_DOWN) {
                main.removeCallbacks(chTyped[0]);
                go.run();
                keyboardAway(box);
                return true;
            }
            return false;
        });
        // the channels come as the name is typed, a moment after the last key (the owner, 2026-12-03), as Movies'
        chTyped[0] = () -> {
            String q = box.getText().toString().trim();
            if (!q.equals(chAsked[0])) {
                chAsked[0] = q;
                go.run();
            }
        };
        box.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence t, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence t, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(android.text.Editable e) {
                main.removeCallbacks(chTyped[0]);
                String q = e.toString().trim();
                if (q.isEmpty() || q.length() >= 2) main.postDelayed(chTyped[0], 600);
            }
        });
        box.post(box::requestFocus);
        return page;
    }

    /** The on-screen keyboard put away; the box keeps its words. */
    private void keyboardAway(EditText box) {
        android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(box.getWindowToken(), 0);
    }

    private View search() {
        return search(null);
    }

    /** Movies' search with {@code said} in it and looked for at once (said to the remote's microphone). */
    void searchFor(String said) {
        push(search(said));
    }

    private View search(final String said) {
        final String[] lastAsked = {""};
        ScrollView sv = scroller();
        LinearLayout col = column(sv);
        // small, at the top, no big title: more titles fit under it (the owner, 2026-12-21); higher still, and it
        // says films and series, which is what it finds
        col.setPadding(col.getPaddingLeft(), Ui.dp(6), col.getPaddingRight(), col.getPaddingBottom());
        EditText box = field(getString(R.string.search_films_hint), InputType.TYPE_CLASS_TEXT);
        box.setTextSize(13);
        box.setPadding(Ui.dp(14), Ui.dp(7), Ui.dp(14), Ui.dp(7));
        box.setBackground(pill(0x1FFFFFFF, 18));
        box.setOnFocusChangeListener((v, has) -> v.setBackground(pill(has ? 0x40FFFFFF : 0x1FFFFFFF, 18)));
        box.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        // not the screen's whole width (owner, 2026-12-01): a box to press
        // a microphone beside the box: with the keyboard up, the remote's own goes to the keyboard and nothing was
        // heard (the owner, 2026-12-14)
        LinearLayout boxRow = new LinearLayout(this);
        boxRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
        boxRow.addView(box, new LinearLayout.LayoutParams(Ui.dp(300), -2));
        android.widget.ImageView mic = new android.widget.ImageView(this);
        mic.setImageResource(R.drawable.ic_mic);
        mic.setColorFilter(0xFFFFFFFF);
        mic.setPadding(Ui.dp(8), Ui.dp(8), Ui.dp(8), Ui.dp(8));
        mic.setBackground(pill(0x33FFFFFF, 23));
        mic.setFocusable(true);
        mic.setContentDescription(getString(R.string.voice_say_title));
        mic.setOnFocusChangeListener((v, has) -> v.setBackground(pill(has ? Tint.fill() : 0x33FFFFFF, 23)));
        mic.setOnClickListener(v -> {
            keyboardAway(box);
            try {
                act.startActivityForResult(new android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                        .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, getString(R.string.voice_say_title)), HomeActivity.REQ_LISTEN);
            } catch (RuntimeException e) {
                say(getString(R.string.voice_say_title), true);
            }
        });
        boxRow.addView(mic, lp(Ui.dp(34), Ui.dp(34), 8, 0, 0, 0));
        col.addView(boxRow, lp(-1, -2, 0, 0, 0, 12));
        final LinearLayout results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        col.addView(results, lp(-1, -2, 0, 0, 0, 0));
        // before anything is typed: Discover, as Nuvio's (a kind, a catalog, its titles; owner 2026-12-01: Search
        // and Discover one and the same)
        final Runnable popular = () -> {
            results.removeAllViews();
            // add-ons off: nothing of theirs before typing either
            if (!IptvVod.addonsOff(getApplicationContext())) fillBrowse(results);
            // add-ons off: the newest films there are, to start from (the owner, 2026-12-23)
            else if (Tmdb.on(getApplicationContext())) tmdbRow(results, Tmdb.HERO, "search:new");
        };
        popular.run();
        final int[] asked = {0};
        Runnable go = () -> {
            String q = box.getText().toString().trim();
            searchNow = q;
            final int mine = ++asked[0];
            results.removeAllViews();
            // which search the list is showing: a "Nothing found" meant for an older one doesn't come in
            results.setTag(mine);
            if (q.isEmpty()) {
                popular.run();
                return;
            }
            final Context app = getApplicationContext();
            // add-ons off: the IPTV's own films and series, nothing else (the owner, 2026-12-23)
            if (IptvVod.addonsOff(app)) {
                // said while it looks, not a black page (the owner, 2026-12-23)
                final TextView looking = Ui.text(this, 14, Ui.regular, FAINT);
                looking.setText(R.string.iptv_searching);
                results.addView(looking, lp(-2, -2, 4, 8, 0, 0));
                find.execute(() -> {
                    final List<Stremio.Preview> films = IptvVod.find(app, q, false), shows = IptvVod.find(app, q, true);
                    main.post(() -> {
                        if (isDestroyed() || mine != asked[0]) return;
                        results.removeView(looking);
                        if (!films.isEmpty()) results.addView(iptvCatRow(getString(R.string.iptv_row_movies), films, "iptv:movies"), lp(-1, -2, 0, 0, 0, 22));
                        if (!shows.isEmpty()) results.addView(iptvCatRow(getString(R.string.iptv_row_series), shows, "iptv:series"), lp(-1, -2, 0, 0, 0, 22));
                        if (films.isEmpty() && shows.isEmpty()) noteEmptySearch(results);
                    });
                });
                return;
            }
            find.execute(() -> {
                List<Stremio.Addon> list = Stremio.installed(app);
                main.post(() -> {
                    // a newer word typed meanwhile has the results
                    if (isDestroyed() || mine != asked[0]) return;
                    int n = 0;
                    for (Stremio.Addon a : list) {
                        for (Stremio.Catalog k : a.catalogs) {
                            if (!k.searchable()) continue;
                            n++;
                            row(results, a, k, q, typeName(k.type) + "  ·  " + a.name);
                        }
                    }
                    if (n == 0) noteEmptySearch(results);
                });
            });
        };
        // the results come as the words are typed, a moment after the last key (the owner, 2026-12-03), and
        // Search on the keyboard puts the keyboard away
        final Runnable typed = () -> {
            if (!box.getText().toString().trim().equals(lastAsked[0])) {
                lastAsked[0] = box.getText().toString().trim();
                go.run();
            }
        };
        box.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence t, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence t, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(android.text.Editable e) {
                main.removeCallbacks(typed);
                String q = e.toString().trim();
                if (q.isEmpty() || q.length() >= 2) main.postDelayed(typed, 650);
            }
        });
        box.setOnEditorActionListener((v, action, e) -> {
            if (action == EditorInfo.IME_ACTION_SEARCH || action == EditorInfo.IME_ACTION_DONE
                    || e != null && e.getKeyCode() == KeyEvent.KEYCODE_ENTER && e.getAction() == KeyEvent.ACTION_DOWN) {
                main.removeCallbacks(typed);
                lastAsked[0] = box.getText().toString().trim();
                go.run();
                keyboardAway(box);
                return true;
            }
            return false;
        });
        if (said != null && !said.trim().isEmpty()) {
            box.setText(said.trim());
            box.setSelection(box.length());
            main.removeCallbacks(typed);
            lastAsked[0] = said.trim();
            go.run();
        }
        return sv;
    }

    private void noteEmptySearch(LinearLayout col) {
        for (int i = 0; i < col.getChildCount(); i++) if ("none".equals(col.getChildAt(i).getTag())) return;
        final Object which = col.getTag();
        // only once every row has answered empty, once, and for the search still showing (it came twice, over
        // rows still filling: the owner, 2026-12-14)
        main.postDelayed(() -> {
            if (which != col.getTag() && (which == null || !which.equals(col.getTag()))) return;
            for (int i = 0; i < col.getChildCount(); i++) {
                if ("none".equals(col.getChildAt(i).getTag())) return;
                View v = col.getChildAt(i);
                if (v instanceof LinearLayout && !"none".equals(v.getTag())) return;
            }
            TextView t = Ui.text(this, 14, Ui.regular, SOFT);
            t.setTag("none");
            t.setText(R.string.play_no_results);
            col.addView(t);
        }, 300);
    }

    // ---- a title -----------------------------------------------------------------------------

    /** A poster chosen: its page, or (Settings → Media → Clicking a film: Play it) a film straight away. */
    void picked(Stremio.Preview p) {
        if ("movie".equals(p.type) && Prefs.of(this).getString(SourceRules.CLICK, "page").equals("play")) {
            asImdb(p, q -> watch(q.type, q.id, q.name, q.poster));
            return;
        }
        details(p);
    }

    /** The title to play once its page (opened from Continue watching) is up. */
    private static volatile Progress.Entry playOnPage;

    void watchOverPage(Stremio.Preview p, Progress.Entry e) {
        hidePeekCard();
        dropPre();
        // one picture from the first frame to the film: the show's wide one (as its page and the player have it),
        // its logo and name with it (the owner, 2026-12-24: a picture, then another)
        String wide = p.raw == null ? "" : p.raw.optString("background", "");
        final String cover = !wide.isEmpty() ? wide : PlayVideo.coverFor(e);
        if (cover != null) {
            PlayVideo.cover = cover;
            PlayVideo.coverId = e.metaId;
            PlayVideo.coverLogo = p.raw == null ? null : p.raw.optString("logo", null);
            PlayVideo.coverName = e.name;
            PlayVideo.coverRating = null;
        }
        PlayVideo.coverWhat = e.what == null ? "" : e.what;
        // an episode finished, left in its credits: the next one is found, Loading up meanwhile, and played (the
        // owner, 2026-12-24: Friends waited on its page)
        if (Progress.finished(e) && "series".equals(e.type) && e.videoId.contains(":")) {
            showLoading(cover);
            final long asked = SystemClock.uptimeMillis();
            final Context app = getApplicationContext();
            net.execute(() -> {
                Progress.Entry n = null;
                try {
                    Stremio.Meta m = Stremio.meta(Stremio.installed(app), e.type, e.metaId);
                    if (m != null) {
                        List<Stremio.Video> vs = new ArrayList<>(m.videos);
                        java.util.Collections.sort(vs, (a, b) -> a.season != b.season ? (a.season == 0 ? 1 : b.season == 0 ? -1 : a.season - b.season) : a.episode - b.episode);
                        for (int i = 0; i < vs.size() - 1; i++) {
                            if (!vs.get(i).id.equals(e.videoId)) continue;
                            Stremio.Video v = vs.get(i + 1);
                            n = new Progress.Entry();
                            n.type = e.type;
                            n.metaId = e.metaId;
                            n.videoId = v.id;
                            n.name = e.name;
                            n.what = "S" + v.season + " E" + v.episode;
                            n.poster = e.poster;
                            n.src = e.src;
                            break;
                        }
                    }
                } catch (RuntimeException ignored) {
                }
                final Progress.Entry next = n;
                main.post(() -> {
                    if (isDestroyed() || cancelledAt > asked) return;
                    if (next != null) watchOverPage(p, next);
                    else {
                        hideLoading();
                        details(p);
                    }
                });
            });
            return;
        }
        if (Progress.finished(e)) {
            details(p);
            return;
        }
        // its Loading at once, over the page opening under it (the owner, 2026-12-24, twice: the page showed a moment
        // first, as it was put over the Loading); kept on top while the page builds
        // it plays at once either way, over the title's page, so Back from the player lands on the page with its
        // episodes, not on Movies (the owner, 2026-12-03: "plays at once" had played with no page under it)
        if (embedded) {
            playOnPage = e;
            playOnPageAt = SystemClock.uptimeMillis();
        }
        showLoading(cover);
        details(p);
        loadingOnTop();
        main.post(this::loadingOnTop);
        main.postDelayed(this::loadingOnTop, 120);
        if (embedded) {
            // the title's own screen opens over home with its own Loading: this one isn't left behind it
            main.postDelayed(this::hideLoading, 2000);
            return;
        }
        main.postDelayed(() -> {
            if (!isDestroyed()) watch(e);
        }, 250);
    }

    /** The Loading over whatever was put over it since. */
    private void loadingOnTop() {
        View v = loadingView;
        if (v != null && v.getParent() != null) v.bringToFront();
    }

    void details(Stremio.Preview p) {
        if (IptvVod.is(p.id)) {
            hidePeekCard();
            // with TMDB: its page as Lumen's titles have it (the picture, the score, the story, Play), Play from the IPTV
            if (Tmdb.on(this) && IptvVod.addonsOff(this)) {
                final Context app = getApplicationContext();
                net.execute(() -> {
                    Stremio.Preview found = null;
                    try {
                        found = Tmdb.find(app, IptvVod.bare(p.name), p.year, "series".equals(p.type));
                    } catch (IOException | RuntimeException ignored) {
                    }
                    final Stremio.Preview f = found;
                    main.post(() -> {
                        if (isDestroyed()) return;
                        if (f == null) iptvOpen(p);
                        else details(f);
                    });
                });
                return;
            }
            iptvOpen(p);
            return;
        }
        if (p.id.startsWith("tmdb:")) {
            asImdb(p, this::details);
            return;
        }
        // an add-on's live event or channel (not a film or a series): straight to playing it, no page with Watch
        // first (the owner, 2026-12-05)
        if (Stremio.live(p.type) && !p.type.isEmpty()) {
            hidePeekCard();
            watch(p.type, p.id, p.name, p.poster);
            return;
        }
        // its trailer playing on the card goes on into its page, not started again
        carryTrailer(p);
        carryLogo(p);
        // inside home the panel is a box under the tabs: a title's page opens full screen instead
        if (embedded) {
            watchedSince = true;
            // the spotlight shows this one when Back comes here (the owner, 2026-12-23: another film was there)
            if (followHero != null) {
                followWhat = p;
                followedAt = SystemClock.uptimeMillis();
                followNow.run();
            }
            JSONObject known = heroMeta.get(p.type + ":" + p.id);
            Intent open = film(this, p).putExtra(FILM_ONLY, true).putExtra(FILM_LOGO, logoOf(p, known != null ? known : p.raw))
                    .putExtra(FILM_IMDB, imdbOf(p, known != null ? known : p.raw));
            // about to play (Continue watching): a fresh title screen, its Loading in its first frame; brought back,
            // it showed the last title's page a moment first (the owner, 2026-12-24, three times)
            if (playOnPage != null) open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            act.startActivity(open);
            // its page opens at once on black, its picture coming, not one picture blended into the next
            act.overridePendingTransition(0, 0);
            return;
        }
        if (followHero != null) {
            followWhat = p;
            followedAt = SystemClock.uptimeMillis();
        }
        push(new DetailsPage(this, p).view());
        if (followHero != null) main.post(followNow);
    }

    private int picturesOut, picturesHeld;

    private static boolean onScreen(View v) {
        return v.isAttachedToWindow() && v.isShown() && v.getGlobalVisibleRect(new android.graphics.Rect());
    }

    private void dropAllPictures() {
        // added to what was already out: counted from nothing, a second film or episode played before coming back found
        // nothing left to let go, said none were out, and they never came back (the owner, 2026-12-28)
        picturesHeld = 0;
        // another film before the last one's were all back: those still waiting count as out
        picturesOut += waitingPics.size();
        waitingPics.clear();
        main.removeCallbacks(picsStep);
        if (root != null) dropPictures(root);
        Trouble.note("MEM", "posters let go behind the film: " + picturesOut + ", kept: " + picturesHeld);
    }

    /** Every poster this screen shows, let go; each keeps its address in its tag (Posters.into), to come back. */
    private void dropPictures(View v) {
        if (v instanceof ImageView) {
            Object t = v.getTag();
            if (t instanceof String && ((String) t).startsWith("http") && ((String) t).lastIndexOf('@') > 0 && ((ImageView) v).getDrawable() != null) {
                // the dozen or so on the screen itself stay, a few MB: Back from the film found them gone (the owner,
                // 2026-12-28); the hundreds out of sight are what weighs
                android.graphics.drawable.Drawable d = ((ImageView) v).getDrawable();
                if (d instanceof android.graphics.drawable.BitmapDrawable && !Perf.lowEnd(this) && onScreen(v)) {
                    art.hold((String) t, ((android.graphics.drawable.BitmapDrawable) d).getBitmap());
                    picturesHeld++;
                    return;
                }
                ((ImageView) v).setImageDrawable(null);
                picturesOut++;
            }
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) dropPictures(g.getChildAt(i));
        }
    }

    /** Back on screen after a film: its posters again. */
    /** When another episode was asked for from the player: its Loading stays over the page as the page comes back. */
    private long nextAt;

    void picturesBack() {
        // back from a film: no Loading left over the page; but going on to another episode it stays, not the
        // series' page between (the owner, 2026-12-23, a video: the page with Resume showed before the next one)
        if (SystemClock.uptimeMillis() - nextAt > 2000) hideLoading();
        Mem.noteAll("back from " + Mem.playing);
        postersAgain();
        Scores.wake();
        // the player's answer comes right after this; if it doesn't, what it left to play is taken here
        main.postDelayed(() -> {
            if (isDestroyed()) return;
            Progress.Entry n = PlayVideo.takeHanded();
            if (n == null) return;
            Trouble.note("NEXT", "the player's answer never came; gone on from the page");
            goOn(n);
        }, 900);
    }

    /** The posters let go, back: those in view at once, the rest little by little. */
    void postersAgain() {
        if (picturesOut > 0 && root != null) {
            picturesOut = 0;
            // a few at a time, not all at once: tens of posters decoded together, the moment the player let go, could
            // leave the TV short and stuck (the owner, 2026-12-23: frozen after an episode)
            // the page on top first, then the one under it: Movies' hundred and more went before them, and Back came to
            // the sagas with no pictures (the owner, 2027-01-01)
            List<ImageView> all = new ArrayList<>();
            for (int i = content == null ? -1 : content.getChildCount() - 1; i >= 0; i--) gatherPictures(content.getChildAt(i), all);
            gatherPictures(root, all);
            waitingPics.clear();
            waitingPics.addAll(new java.util.LinkedHashSet<>(all));
            // those in view first and at once, before the first frame back; the rest little by little
            bringSeen();
            main.removeCallbacks(picsStep);
            main.postDelayed(picsStep, 400);
        }
    }

    /** Let go for a film and not back yet, the soonest wanted first. */
    private final List<ImageView> waitingPics = new ArrayList<>();
    private final Runnable picsStep = new Runnable() {
        @Override
        public void run() {
            if (isDestroyed() || waitingPics.isEmpty()) return;
            for (int n = 0; n < 4 && !waitingPics.isEmpty(); n++) bringPictures(waitingPics.remove(0));
            main.postDelayed(this, 120);
        }
    };

    private void bringSeen() {
        for (java.util.Iterator<ImageView> i = waitingPics.iterator(); i.hasNext(); ) {
            ImageView v = i.next();
            if (!onScreen(v)) continue;
            bringPictures(v);
            i.remove();
        }
    }

    /** {@code page} is on show now: what of it is still waiting goes before everything else, what's in view at once. */
    private void picturesFirst(final View page) {
        if (waitingPics.isEmpty() || page == null) return;
        List<ImageView> its = new ArrayList<>();
        for (ImageView v : waitingPics) if (isInside(v, page)) its.add(v);
        waitingPics.removeAll(its);
        waitingPics.addAll(0, its);
        bringSeen();
        // once more when it's laid out: put back in its place, nothing of it is in view before that
        page.post(this::bringSeen);
    }

    private void gatherPictures(View v, List<ImageView> into) {
        if (v instanceof ImageView) {
            if (v.getTag() instanceof String && ((ImageView) v).getDrawable() == null) into.add((ImageView) v);
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) gatherPictures(g.getChildAt(i), into);
        }
    }

    /** The posters let go for a film, back from the TV's own copies. */
    private void bringPictures(View v) {
        if (v instanceof ImageView) {
            Object t = v.getTag();
            if (t instanceof String && ((ImageView) v).getDrawable() == null) {
                String k = (String) t;
                int at = k.lastIndexOf('@');
                if (k.startsWith("http") && at > 0) {
                    try {
                        art.into((ImageView) v, k.substring(0, at), Integer.parseInt(k.substring(at + 1)));
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) bringPictures(g.getChildAt(i));
        }
    }

    /** Something left Continue watching from a page over Movies: its row is read again on the way back. */
    void continueChanged() {
        watchedSince = true;
    }

    /** Back from home's Movies after a title's own screen: Continue watching read again. */
    void cameBack() {
        picturesBack();
        // back from a film: a moment later, what holds the screen noted, and something given focus if nothing
        // has it (the owner, 2026-12-24: frozen after a film, on two TVs, while no hang was noted)
        main.postDelayed(() -> {
            if (isDestroyed()) return;
            boolean win = act.hasWindowFocus();
            View f = getCurrentFocus();
            if (!win) Trouble.note("FOCUS", "back from a film: another window holds the screen");
            else if (f == null) {
                Trouble.note("FOCUS", "back from a film: nothing had focus");
                View first = firstFocusable(root);
                if (first != null) first.requestFocus();
            }
        }, 3000);
        if (!embedded || !watchedSince || section != DISCOVER || !stack.isEmpty()) return;
        watchedSince = false;
        // Continue watching read again in its row; the page, and the title in focus, left as they were
        // (the whole page was made again, the covers came again and focus went to the top: owner, 2026-11-29)
        if (refreshContinue()) return;
        // the provider's own Movies (no Lumen catalog): left as it was, its titles and focus (the owner, 2026-12-23:
        // all of it loaded again after each film)
        if (IptvVod.addonsOff(this) && !IptvVod.lumenRows(this)) return;
        View f = getCurrentFocus();
        boolean inside = f != null && contains(f);
        show(DISCOVER);
        if (inside) content.post(() -> {
            View first = firstFocusable(content);
            if (first != null) first.requestFocus();
        });
    }

    // ---- Downloads: the films kept on the TV, a row under Continue watching ----------------------

    private LinearLayout dlStrip;
    private View dlTitle, dlScroll;
    private final Runnable dlTick = new Runnable() {
        @Override
        public void run() {
            if (dlStrip == null || !dlStrip.isAttachedToWindow()) return;
            boolean coming = paintDownloads();
            if (coming) main.postDelayed(this, 2_000);
        }
    };

    private void downloadsRow(LinearLayout col) {
        TextView t = rowTitleView();
        t.setText(R.string.dl_title);
        col.addView(t, lp(-1, -2, 4, 0, 0, 8));
        HorizontalScrollView hs = new Smooth.Horizontal(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipToPadding(false);
        hs.setClipChildren(false);
        LinearLayout strip = new LinearLayout(this);
        strip.setClipChildren(false);
        strip.setPadding(Ui.dp(4), Ui.dp(14), Ui.dp(40), Ui.dp(22));
        // a poster growing in focus draws into the padding (its name and time under it were cut)
        strip.setClipToPadding(false);
        hs.addView(strip);
        col.addView(hs, lp(-1, -2, 0, 0, 0, 22));
        dlStrip = strip;
        dlTitle = t;
        dlScroll = hs;
        fillDownloads();
    }

    void refreshDownloads() {
        if (dlStrip != null && dlStrip.isAttachedToWindow()) fillDownloads();
    }

    private void fillDownloads() {
        final LinearLayout strip = dlStrip;
        strip.removeAllViews();
        List<Downloads.D> all = Downloads.all(this);
        for (final Downloads.D d : all) {
            try {
                JSONObject o = new JSONObject().put("id", d.metaId).put("type", d.type).put("name", d.name).put("poster", d.poster).put("releaseInfo", "");
                Stremio.Preview p = new Stremio.Preview(o, d.type);
                final View card = poster(p, () -> {
                    Downloads.State st = Downloads.state(this, d);
                    if (st.done()) playDownload(d);
                    else toast(st.failed() ? getString(R.string.dl_failed) : getString(R.string.dl_coming, st.percent()));
                }, true);
                card.setTag(d);
                card.setOnLongClickListener(v -> {
                    new AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                            .setTitle(d.name)
                            .setItems(new String[]{getString(R.string.dl_delete)}, (x, w) -> {
                                Downloads.remove(this, d);
                                fillDownloads();
                                View first = strip.getChildCount() > 0 ? strip.getChildAt(0) : firstFocusable(content);
                                if (first != null) first.requestFocus();
                            })
                            .setNegativeButton(R.string.play_cancel, null)
                            .show();
                    return true;
                });
                strip.addView(card);
            } catch (org.json.JSONException ignored) {
            }
        }
        boolean any = strip.getChildCount() > 0;
        dlTitle.setVisibility(any ? View.VISIBLE : View.GONE);
        dlScroll.setVisibility(any ? View.VISIBLE : View.GONE);
        main.removeCallbacks(dlTick);
        if (any && paintDownloads()) main.postDelayed(dlTick, 2_000);
    }

    /** Each card's line under it: how far it's come, or that it's here. True while one is still coming. */
    private boolean paintDownloads() {
        boolean coming = false;
        for (int i = 0; i < dlStrip.getChildCount(); i++) {
            View v = dlStrip.getChildAt(i);
            if (!(v.getTag() instanceof Downloads.D) || !(v instanceof LinearLayout)) continue;
            Downloads.State st = Downloads.state(this, (Downloads.D) v.getTag());
            LinearLayout c = (LinearLayout) v;
            TextView year = c.getChildCount() > 2 && c.getChildAt(2) instanceof TextView ? (TextView) c.getChildAt(2) : null;
            if (year == null) continue;
            String line = st.done() ? getString(R.string.dl_ready, Downloads.size(st.total))
                    : st.failed() ? getString(R.string.dl_failed)
                    : getString(R.string.dl_coming, st.percent()) + (st.total > 0 ? "  ·  " + Downloads.size(st.total) : "");
            year.setText(line);
            year.setVisibility(View.VISIBLE);
            if (!st.done() && !st.failed()) coming = true;
        }
        return coming;
    }

    /** Continue watching read again into its row, in place; false when the page has no such row to fill. */
    private boolean refreshContinue() {
        final LinearLayout strip = cwStrip;
        if (strip == null || !strip.isAttachedToWindow()) return false;
        final Context app = getApplicationContext();
        net.execute(() -> {
            final List<Progress.Entry> going = Progress.shown(app);
            main.post(() -> {
                if (isDestroyed() || !strip.isAttachedToWindow()) return;
                View f = getCurrentFocus();
                boolean inRow = f != null && isInside(f, strip);
                Object was = inRow ? f.getTag() : null;
                fillContinue(strip, going);
                boolean any = strip.getChildCount() > 0;
                if (cwTitle != null) cwTitle.setVisibility(any ? View.VISIBLE : View.GONE);
                if (cwScroll != null) cwScroll.setVisibility(any ? View.VISIBLE : View.GONE);
                if (!inRow) return;
                View to = null;
                for (int i = 0; i < strip.getChildCount() && was != null; i++) if (was.equals(strip.getChildAt(i).getTag())) to = strip.getChildAt(i);
                if (to == null && any) to = strip.getChildAt(0);
                if (to != null) to.requestFocus();
                else {
                    View first = firstFocusable(content);
                    if (first != null) first.requestFocus();
                }
            });
        });
        return true;
    }

    /** Seasons as a row of buttons; the season chosen lists its episodes below. */
    private void seasons(LinearLayout into, Stremio.Meta m, String title, String poster) {
        List<Integer> seasons = m.seasons();
        HorizontalScrollView hs = new Smooth.Horizontal(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, Ui.dp(4), Ui.dp(40), Ui.dp(4));
        hs.addView(row);
        into.addView(hs, lp(-1, -2, 0, 0, 0, 16));
        final LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        into.addView(list, lp(-1, -2, 0, 0, 0, 0));
        for (int s : seasons) {
            final int season = s;
            String label = s == 0 ? getString(R.string.play_specials) : getString(R.string.play_season, s);
            row.addView(button(label, false, () -> {
                list.removeAllViews();
                for (Stremio.Video v : m.videos) {
                    if (v.season != season) continue;
                    String ep = (v.episode > 0 ? getString(R.string.play_episode, v.episode) + "   " : "") + (v.title.isEmpty() ? "" : v.title);
                    String when = v.released.length() >= 10 ? v.released.substring(0, 10) : v.released;
                    list.addView(listRow(ep.trim().isEmpty() ? v.id : ep, v.overview.isEmpty() ? when : when + (when.isEmpty() ? "" : "  ·  ") + v.overview,
                            v.thumbnail, () -> sources(m.type, v.id, title + "  ·  " + (season > 0 ? "S" + season + " " : "") + ep.trim(), poster)));
                }
            }));
        }
        // the first real season open from the start
        if (row.getChildCount() > 0) row.getChildAt(0).performClick();
    }

    // ---- sources -----------------------------------------------------------------------------

    void sources(String type, String id, String title, String poster) {
        ScrollView sv = scroller();
        LinearLayout col = column(sv);
        heading(col, getString(R.string.play_sources), title);
        TextView status = Ui.text(this, 12, Ui.regular, FAINT);
        col.addView(status, lp(-1, -2, 0, 0, 0, 14));
        final LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        col.addView(list, lp(-1, -2, 0, 0, 0, 0));
        push(sv);
        final Context app = getApplicationContext();
        net.execute(() -> {
            List<Stremio.Addon> all = Stremio.installed(app), give = new ArrayList<>();
            for (Stremio.Addon a : all) if (a.serves("stream", type, id)) give.add(a);
            main.post(() -> {
                if (isDestroyed()) return;
                if (give.isEmpty()) {
                    status.setText(R.string.play_no_stream_addons);
                    list.addView(button(getString(R.string.play_add_addon), true, () -> show(ADDONS)));
                    list.getChildAt(0).requestFocus();
                    return;
                }
                status.setText(getString(R.string.play_finding, give.size()));
            });
            if (give.isEmpty()) return;
            final AtomicInteger left = new AtomicInteger(give.size()), found = new AtomicInteger();
            for (Stremio.Addon a : give) {
                net.execute(() -> {
                    List<Stremio.Stream> got;
                    try {
                        got = Stremio.streams(a, type, id);
                    } catch (IOException | RuntimeException e) {
                        got = new ArrayList<>();
                    }
                    final List<Stremio.Stream> streams = SourceRules.apply(app, java.util.Collections.singletonList(got), false);
                    main.post(() -> {
                        if (isDestroyed()) return;
                        boolean firstOnes = list.getChildCount() == 0;
                        for (Stremio.Stream s : streams) {
                            String tag = s.torrent() ? "TORRENT" : !s.ytId.isEmpty() ? "YOUTUBE" : !s.externalUrl.isEmpty() ? "WEB" : "";
                            String head = s.name.replace('\n', ' ') + (tag.isEmpty() ? "" : "   ·   " + tag);
                            String metaId = id.contains(":") ? id.substring(0, id.indexOf(':')) : id;
                            boolean last = PlayVideo.playedLast(app, id, metaId, s.addon, s.title, packOf(s));
                            View row = listRow(last ? PlayVideo.lastTag(head) : head, s.title + (s.addon.equals(s.name) ? "" : "\n" + s.addon), "", () -> playStream(s, title, poster, type, id));
                            // the one played last, first (the owner, 2026-12-06)
                            if (last) list.addView(row, 0);
                            else list.addView(row);
                        }
                        found.addAndGet(streams.size());
                        int n = left.decrementAndGet();
                        status.setText(n > 0 ? getString(R.string.play_finding, n) + "   " + getString(R.string.play_found, found.get())
                                : found.get() == 0 ? getString(R.string.play_no_sources) : getString(R.string.play_found, found.get()));
                        // focus on the first source once there is one, if it's still on this page's heading
                        if (firstOnes && list.getChildCount() > 0 && !isInside(getCurrentFocus(), list)) list.getChildAt(0).requestFocus();
                    });
                });
            }
        });
    }

    private void playStream(Stremio.Stream s, String title, String poster, String type, String id) {
        if (!s.url.isEmpty()) {
            List<PlayVideo.Item> one = new ArrayList<>();
            PlayVideo.Item it = new PlayVideo.Item(title, s.url, "", s.addon, false, s.headers);
            it.addon = s.addon;
            it.name = s.name;
            it.desc = s.title;
            it.bytes = s.videoSize;
            it.pack = packOf(s);
            it.rel = PlayVideo.relOf(s.filename, s.title, s.name);
            it.subs = s.subs;
            one.add(it);
            // in Lumen's player: remembered as the title it is, so subtitles and episodes are found for it
            Progress.Entry e = pendingEntry != null && id.equals(pendingEntry.videoId) ? pendingEntry : null;
            if (e == null) {
                e = new Progress.Entry();
                e.type = type;
                e.metaId = id.contains(":") ? id.substring(0, id.indexOf(':')) : id;
                e.videoId = id;
                int dot = title.indexOf("  ·  ");
                e.name = dot > 0 ? title.substring(0, dot) : title;
                e.what = dot > 0 ? title.substring(dot + 5) : "";
                e.poster = poster == null ? "" : poster;
            }
            if (Prefs.of(this).getString(PLAYER, "internal").equals("internal")) PlayVideo.startChosen(act, one, REQ_SOURCES, e);
            else play(one, 0);
        } else if (!s.ytId.isEmpty()) {
            openUri("https://www.youtube.com/watch?v=" + s.ytId);
        } else if (!s.externalUrl.isEmpty()) {
            openUri(s.externalUrl);
        } else if (s.torrent()) {
            List<String> items = new ArrayList<>();
            List<Runnable> acts = new ArrayList<>();
            final String stremio = packageLike("stremio");
            if (stremio != null) {
                items.add(getString(R.string.play_open_stremio));
                acts.add(() -> launchPackage(stremio));
            }
            items.add(getString(R.string.play_open_torrent_app));
            acts.add(() -> openUri(s.magnet()));
            new AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle(R.string.play_torrent_title)
                    .setMessage(R.string.play_torrent_body)
                    .setItems(items.toArray(new String[0]), (d, w) -> acts.get(w).run())
                    .setNegativeButton(R.string.play_cancel, null)
                    .show();
        }
    }

    void play(List<PlayVideo.Item> items, int at) {
        play(act, items, at);
    }

    /** Plays {@code items[at]} the way Add-ons → Player says: here, in another app, or asked each time. Home uses it too. */
    /** A game's ways to watch: in Lumen's player Up and Down move between them. */
    static void playOptions(Activity a, List<PlayVideo.Item> items, int at) {
        if (items.isEmpty()) return;
        if (!Prefs.of(a).getString(PLAYER, "internal").equals("internal")) {
            play(a, items, at);
            return;
        }
        PlayVideo.start(a, items, at, true);
    }

    static void play(Activity a, List<PlayVideo.Item> items, int at) {
        if (items.isEmpty()) return;
        String how = Prefs.of(a).getString(PLAYER, "internal");
        if (how.equals("external")) {
            external(a, items.get(at));
        } else if (how.equals("ask")) {
            new AlertDialog.Builder(a, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle(R.string.play_how_title)
                    .setItems(new String[]{a.getString(R.string.play_player_internal), a.getString(R.string.play_player_external)}, (d, w) -> {
                        if (w == 0) PlayVideo.start(a, items, at);
                        else external(a, items.get(at));
                    })
                    .show();
        } else {
            PlayVideo.start(a, items, at);
        }
    }

    /** Channels as the player takes them: Xtream addresses built now, with the login, and never kept. */
    static List<PlayVideo.Item> channelItems(Context c, final List<M3u.Channel> chans) {
        final List<M3u.Playlist> lists = M3u.lists(c);
        Sports.langOver(c);
        // made as the player reaches each one: a list of 100,000 channels costs nothing up front
        return new java.util.AbstractList<PlayVideo.Item>() {
            @Override
            public PlayVideo.Item get(int i) {
                M3u.Channel ch = chans.get(i);
                // what's on now and next, from the guide, where it knows the channel
                Guide.Show[] on = Guide.now(ch);
                String kicker = on == null ? ch.group : on[1] == null ? on[0].title
                        : c.getString(R.string.play_now_next, on[0].title, on[1].title);
                PlayVideo.Item it = new PlayVideo.Item(Countries.shown(c, ch.name), M3u.resolve(lists, ch.url), ch.logo, kicker, true, ch.headers);
                // its language, from its full name and group (the shown name has lost its country)
                it.lang = GamePage.languageOf(ch.name, ch.group, ch.url);
                return it;
            }

            @Override
            public int size() {
                return chans.size();
            }
        };
    }

    private static void external(Activity a, PlayVideo.Item it) {
        try {
            a.startActivity(PlayVideo.external(it));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(a, R.string.play_no_player, Toast.LENGTH_SHORT).show();
        }
    }

    // ---- Live TV -----------------------------------------------------------------------------

    private View live() {
        final LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(Ui.dp(40), Ui.dp(36), Ui.dp(40), Ui.dp(20));
        final Context app = getApplicationContext();
        List<M3u.Playlist> lists = M3u.shown(app);
        if (lists.isEmpty()) {
            heading(page, getString(R.string.play_live), null);
            empty(page, getString(R.string.play_no_lists), getString(R.string.play_no_lists_body), getString(R.string.play_add_m3u), () -> askUrl(false));
            page.addView(button(getString(R.string.play_add_xtream), false, this::askXtream), lp(-2, -2, 0, 10, 0, 0));
            page.addView(button(getString(R.string.play_from_phone), false, () -> openPhone()), lp(-2, -2, 0, 10, 0, 0));
            return page;
        }
        String lastId = Prefs.of(app).getString(LAST_LIST, lists.get(0).id);
        M3u.Playlist chosen = lists.get(0);
        for (M3u.Playlist p : lists) if (p.id.equals(lastId)) chosen = p;
        final M3u.Playlist list = chosen;
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView h = Ui.text(this, 26, Ui.heavy, INK);
        h.setText(R.string.play_live);
        head.addView(h, new LinearLayout.LayoutParams(-2, -2));
        final TextView count = Ui.text(this, 12, Ui.regular, FAINT);
        count.setText(R.string.play_loading);
        head.addView(count, lp(-2, -2, 16, 0, 0, 0));
        head.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        // more than one list: a button each, the chosen one lit
        if (lists.size() > 1) {
            for (M3u.Playlist p : lists) {
                head.addView(button(p.name, p.id.equals(list.id), () -> {
                    Prefs.of(app).edit().putString(LAST_LIST, p.id).apply();
                    show(LIVE);
                }));
            }
        }
        head.addView(button(getString(R.string.play_manage), false, () -> show(ADDONS)));
        page.addView(head, lp(-1, -2, 0, 0, 0, 16));
        TextView tip = Ui.text(this, 11, Ui.regular, FAINT);
        tip.setText(R.string.play_hold_fav);
        page.addView(tip, lp(-1, -2, 0, 0, 0, 12));
        LinearLayout body = new LinearLayout(this);
        page.addView(body, new LinearLayout.LayoutParams(-1, 0, 1f));
        final ListView groups = listView(), chans = listView();
        body.addView(groups, new LinearLayout.LayoutParams(Ui.dp(240), -1));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, -1, 1f);
        cl.leftMargin = Ui.dp(16);
        body.addView(chans, cl);
        net.execute(() -> {
            List<M3u.Channel> all = M3u.channels(app, list);
            List<String> gs = M3u.groups(all);
            main.post(() -> {
                if (isDestroyed()) return;
                if (all.isEmpty()) {
                    count.setText(R.string.play_list_unreadable);
                    return;
                }
                count.setText(getString(R.string.play_n_channels, all.size()));
                final List<String> names = new ArrayList<>();
                names.add(getString(R.string.play_all));
                names.add("★  " + getString(R.string.play_favourites));
                names.addAll(gs);
                final ChannelAdapter ca = new ChannelAdapter(all);
                chans.setAdapter(ca);
                groups.setAdapter(new TextAdapter(names));
                final Runnable[] pick = new Runnable[1];
                final int[] wanted = {0};
                pick[0] = () -> ca.filter(wanted[0] == 0 ? null : wanted[0] == 1 ? "\u0000fav" : names.get(wanted[0]));
                groups.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                    @Override
                    public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                        wanted[0] = position;
                        main.removeCallbacks(pick[0]);
                        main.postDelayed(pick[0], 220);
                    }

                    @Override
                    public void onNothingSelected(AdapterView<?> parent) {
                    }
                });
                groups.setOnItemClickListener((parent, view, position, id) -> {
                    wanted[0] = position;
                    main.removeCallbacks(pick[0]);
                    pick[0].run();
                    chans.requestFocus();
                });
                chans.setOnItemClickListener((parent, view, position, id) -> play(channelItems(app, ca.shown), position));
                chans.setOnItemLongClickListener((parent, view, position, id) -> {
                    favourite(ca, position);
                    return true;
                });
                chans.setOnKeyListener((v, code, e) -> {
                    if (code == KeyEvent.KEYCODE_MENU && e.getAction() == KeyEvent.ACTION_UP) {
                        favourite(ca, chans.getSelectedItemPosition());
                        return true;
                    }
                    return false;
                });
                groups.requestFocus();
            });
        });
        return page;
    }

    private void favourite(ChannelAdapter ca, int position) {
        if (position < 0 || position >= ca.shown.size()) return;
        boolean now = M3u.toggleFavourite(this, ca.shown.get(position).url);
        HomeFeeds.forget(HomeFeeds.LIVE);
        ca.favs = M3u.favourites(this);
        ca.notifyDataSetChanged();
        toast(getString(now ? R.string.play_fav_added : R.string.play_fav_removed));
    }

    private ListView listView() {
        ListView lv = new ListView(this);
        lv.setDivider(null);
        lv.setDividerHeight(0);
        lv.setVerticalScrollBarEnabled(false);
        lv.setItemsCanFocus(false);
        lv.setCacheColorHint(Color.TRANSPARENT);
        lv.setSelector(pill(0x2EFFFFFF, 10));
        lv.setDrawSelectorOnTop(false);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x1AFFFFFF);
        bg.setCornerRadius(Ui.dpf(14));
        lv.setBackground(bg);
        lv.setPadding(Ui.dp(6), Ui.dp(6), Ui.dp(6), Ui.dp(6));
        lv.setClipToPadding(false);
        return lv;
    }

    private final class TextAdapter extends BaseAdapter {
        final List<String> items;

        TextAdapter(List<String> items) {
            this.items = items;
        }

        @Override
        public int getCount() {
            return items.size();
        }

        @Override
        public Object getItem(int i) {
            return items.get(i);
        }

        @Override
        public long getItemId(int i) {
            return i;
        }

        @Override
        public View getView(int i, View convert, ViewGroup parent) {
            TextView t = convert instanceof TextView ? (TextView) convert : Ui.text(PlayHub.this, 13, Ui.semibold, INK);
            t.setPadding(Ui.dp(14), Ui.dp(12), Ui.dp(14), Ui.dp(12));
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setText(items.get(i));
            return t;
        }
    }

    private final class ChannelAdapter extends BaseAdapter {
        final List<M3u.Channel> all;
        List<M3u.Channel> shown;
        Set<String> favs;

        ChannelAdapter(List<M3u.Channel> all) {
            this.all = all;
            shown = all;
            favs = M3u.favourites(PlayHub.this);
        }

        /** null: all; "\0fav": favourites; else one group. */
        void filter(String group) {
            if (group == null) {
                shown = all;
            } else {
                List<M3u.Channel> out = new ArrayList<>();
                boolean fav = group.equals("\u0000fav");
                for (M3u.Channel c : all) if (fav ? favs.contains(c.url) : group.equals(c.group)) out.add(c);
                shown = out;
            }
            notifyDataSetChanged();
        }

        @Override
        public int getCount() {
            return shown.size();
        }

        @Override
        public Object getItem(int i) {
            return shown.get(i);
        }

        @Override
        public long getItemId(int i) {
            return i;
        }

        @Override
        public View getView(int i, View convert, ViewGroup parent) {
            LinearLayout row;
            if (convert instanceof LinearLayout) {
                row = (LinearLayout) convert;
            } else {
                row = new LinearLayout(PlayHub.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(Ui.dp(12), Ui.dp(8), Ui.dp(12), Ui.dp(8));
                TextView num = Ui.text(PlayHub.this, 11, Ui.semibold, FAINT);
                num.setGravity(Gravity.END);
                row.addView(num, new LinearLayout.LayoutParams(Ui.dp(40), -2));
                ImageView logo = new ImageView(PlayHub.this);
                logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
                row.addView(logo, lp(Ui.dp(64), Ui.dp(36), 12, 0, 12, 0));
                LinearLayout col = new LinearLayout(PlayHub.this);
                col.setOrientation(LinearLayout.VERTICAL);
                TextView name = Ui.text(PlayHub.this, 14, Ui.semibold, INK);
                name.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(name);
                TextView group = Ui.text(PlayHub.this, 10.5f, Ui.regular, FAINT);
                group.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(group, lp(-1, -2, 0, 3, 0, 0));
                row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
            }
            M3u.Channel c = shown.get(i);
            ((TextView) row.getChildAt(0)).setText(String.valueOf(c.number));
            art.into((ImageView) row.getChildAt(1), c.logo, Ui.dp(64));
            LinearLayout col = (LinearLayout) row.getChildAt(2);
            ((TextView) col.getChildAt(0)).setText(favs.contains(c.url) ? "★  " + c.name : c.name);
            ((TextView) col.getChildAt(1)).setText(c.group);
            return row;
        }
    }

    // ---- Add-ons, lists and the player -------------------------------------------------------

    private View addons() {
        ScrollView sv = scroller();
        LinearLayout col = column(sv);
        heading(col, getString(R.string.play_addons), getString(R.string.play_addons_hint));
        LinearLayout actions = new LinearLayout(this);
        actions.addView(button(getString(R.string.play_add_addon), true, () -> askUrl(true)));
        actions.addView(button(getString(R.string.play_from_phone), false, this::openPhone));
        col.addView(actions, lp(-1, -2, 0, 0, 0, 18));
        // a Vesper account: its lists and a profile's add-ons, brought in at once
        if (!AccountSync.ENABLED) {
            // no other app's account here any more
        } else if (AccountSync.signedIn(this)) {
            col.addView(listRow(getString(R.string.acct_title), getString(R.string.acct_signed_in, AccountSync.email(this)), "", this::accountMenu), lp(-1, -2, 0, 0, 0, 12));
        } else {
            col.addView(listRow(getString(R.string.acct_sign_in), getString(R.string.acct_sign_in_sub), "", this::askVesper), lp(-1, -2, 0, 0, 0, 12));
        }
        final LinearLayout addonList = new LinearLayout(this);
        addonList.setOrientation(LinearLayout.VERTICAL);
        col.addView(addonList, lp(-1, -2, 0, 0, 0, 0));
        section(col, getString(R.string.play_m3u_lists));
        LinearLayout m3uActions = new LinearLayout(this);
        m3uActions.addView(button(getString(R.string.play_add_m3u), false, () -> askUrl(false)));
        m3uActions.addView(button(getString(R.string.play_add_xtream), false, this::askXtream));
        m3uActions.addView(button(getString(R.string.play_from_phone), false, this::openPhone));
        col.addView(m3uActions, lp(-1, -2, 0, 0, 0, 14));
        final LinearLayout lists = new LinearLayout(this);
        lists.setOrientation(LinearLayout.VERTICAL);
        col.addView(lists, lp(-1, -2, 0, 0, 0, 0));
        section(col, getString(R.string.play_player));
        final TextView[] playerRow = new TextView[1];
        View pr = listRow(getString(R.string.play_player), playerName(), "", () -> {
            String now = Prefs.of(this).getString(PLAYER, "internal");
            int i = java.util.Arrays.asList(PLAYERS).indexOf(now);
            Prefs.of(this).edit().putString(PLAYER, PLAYERS[(i + 1) % PLAYERS.length]).apply();
            playerRow[0].setText(playerName());
        });
        playerRow[0] = (TextView) ((LinearLayout) ((LinearLayout) pr).getChildAt(1)).getChildAt(1);
        col.addView(pr);
        fillAddons(addonList);
        fillLists(lists);
        return sv;
    }

    private String playerName() {
        String now = Prefs.of(this).getString(PLAYER, "internal");
        return getString(now.equals("ask") ? R.string.play_player_ask : now.equals("external") ? R.string.play_player_external : R.string.play_player_internal);
    }

    /** An add-on's menu: Move up, Update, Remove; {@code then} after a change. */
    void addonMenu(final Stremio.Addon a, final Runnable then) {
        final Context app = getApplicationContext();
                final boolean out = Progress.keptOutSet(app).contains(a.url);
                String[] items = {getString(R.string.play_move_up), getString(R.string.play_update),
                        getString(out ? R.string.addon_cw_in : R.string.addon_cw_out), getString(R.string.play_remove)};
                new AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                        .setTitle(a.name)
                        .setItems(items, (d, w) -> {
                            if (w == 0) {
                                Stremio.raise(app, a.url);
                                then.run();
                            } else if (w == 1) {
                                installAddon(a.url, () -> then.run());
                            } else if (w == 2) {
                                // what it plays kept out of Continue watching, or let back in (the owner, 2026-12-04)
                                Progress.setKeptOut(app, a.url, !out);
                                if (LumenSync.signedIn(app)) new SafeThread(() -> LumenSync.sync(app), "sync").start();
                                then.run();
                            } else {
                                Stremio.remove(app, a.url);
                                HomeFeeds.forget(HomeFeeds.MOVIES);
                                toast(getString(R.string.play_removed));
                                then.run();
                            }
                        })
                        .setNegativeButton(R.string.play_cancel, null)
                        .show();
    }

    private void fillAddons(LinearLayout into) {
        into.removeAllViews();
        final Context app = getApplicationContext();
        List<Stremio.Addon> list = Stremio.all(app);
        boolean cinemeta = false;
        for (Stremio.Addon a : list) {
            if (a.url.equals(Stremio.CINEMETA)) cinemeta = true;
            final boolean addonOn = Stremio.isOn(app, a.url);
            String sub = (addonOn ? "" : getString(R.string.addon_is_off) + "\n") + (a.needsSetup ? getString(R.string.play_needs_setup) + "\n" : "")
                    + (Progress.keptOutSet(app).contains(a.url) ? getString(R.string.addon_cw_off_note) + "\n" : "")
                    + (a.description.isEmpty() ? "" : a.description + "\n") + a.gives();
            View row = listRow(a.name + (a.version.isEmpty() ? "" : "   v" + a.version), sub, a.picture(), () -> addonMenu(a, () -> fillAddons(into)));
            into.addView(row);
            // its own switch at the end, reached with right (the owner, 2026-12-20: a switch, not a menu item)
            final View sw = new View(this);
            sw.setBackground(WideSettings.switchLook(addonOn));
            sw.setFocusable(true);
            sw.setClickable(true);
            final FrameLayout hold = new FrameLayout(this);
            hold.setPadding(Ui.dp(6), Ui.dp(6), Ui.dp(6), Ui.dp(6));
            hold.addView(sw, new FrameLayout.LayoutParams(Ui.dp(44), Ui.dp(24)));
            sw.setOnFocusChangeListener((v, has) -> hold.setBackground(has ? pill(0x55FFFFFF, 14) : null));
            final String url = a.url;
            sw.setOnClickListener(v -> {
                Stremio.setOn(app, url, !Stremio.isOn(app, url));
                HomeFeeds.forget(HomeFeeds.MOVIES);
                fillAddons(into);
                View back = into.findViewWithTag("sw:" + url);
                if (back != null) back.requestFocus();
            });
            sw.setTag("sw:" + url);
            ((LinearLayout) row).addView(hold, new LinearLayout.LayoutParams(Ui.dp(56), Ui.dp(36)));
            if (!addonOn) {
                for (int i = 0; i < ((LinearLayout) row).getChildCount() - 1; i++) ((LinearLayout) row).getChildAt(i).setAlpha(0.55f);
            }
            // how many catalogs, how many show in Movies, and whether it answers: green yes, amber empty, red no
            // and why (the owner, 2026-12-14: some loaded and some didn't, and nothing said which)
            try {
                LinearLayout words = (LinearLayout) ((LinearLayout) row).getChildAt(1);
                final TextView health = Ui.text(this, 13, Ui.bold, SOFT);
                health.setPadding(0, Ui.dp(6), 0, 0);
                int rows = 0, shown = 0;
                java.util.Set<String> hid = Prefs.of(app).getStringSet(ROW_HIDDEN, java.util.Collections.<String>emptySet());
                for (Stremio.Catalog k : a.catalogs) {
                    if (k.required.contains("search")) continue;
                    rows++;
                    if (!hid.contains(a.url + "|" + k.type + "|" + k.id)) shown++;
                }
                final String counts = rows == 0 ? getString(R.string.addon_no_rows) : getString(R.string.addon_rows, rows, shown);
                health.setText("●  " + getString(R.string.addon_checking) + "   ·   " + counts);
                words.addView(health);
                find.execute(() -> {
                    final String[] h = CheckUp.addon(getApplicationContext(), a);
                    main.post(() -> {
                        if (isDestroyed()) return;
                        health.setTextColor(h[0].equals("ok") ? 0xFF4ADE80 : h[0].equals("empty") ? 0xFFFBBF24 : 0xFFFF6B6B);
                        health.setText("●  " + h[1] + "   ·   " + counts);
                    });
                });
            } catch (RuntimeException ignored) {
                // a row laid out otherwise: no health line
            }
        }
        if (!cinemeta) {
            into.addView(listRow(getString(R.string.play_suggested), getString(R.string.play_cinemeta), "",
                    () -> installAddon(Stremio.CINEMETA, () -> fillAddons(into))));
        }
    }

    /** A list's menu: Update, Guide, Remove; {@code then} after a change. */
    void listMenu(final M3u.Playlist p, final Runnable then) {
        final Context app = getApplicationContext();
                // change it (its address and login come from the phone, never typed here), read it again, its guide,
                // remove it, asked once more (the owner, 2026-12-21: a list already there should be editable)
                String[] items = {getString(R.string.play_edit_list), getString(R.string.play_update), getString(R.string.play_guide), getString(R.string.play_remove)};
                TvPicker.show(act, p.name, items, 0, w0 -> {
                            final int w = w0 - 1;
                            if (w0 == 0) {
                                openPhone();
                            } else if (w == 0) {
                                toast(getString(R.string.play_updating));
                                net.execute(() -> {
                                    String err = null;
                                    try {
                                        M3u.refresh(app, p);
                                    } catch (IOException e) {
                                        err = e.getMessage();
                                    }
                                    final String why = PlayNet.clean(err);
                                    HomeFeeds.forget();
                                    main.post(() -> {
                                        toast(why == null ? getString(R.string.play_updated) : getString(R.string.play_add_failed, why));
                                        then.run();
                                    });
                                });
                            } else if (w == 1) {
                                askGuide(p, then);
                            } else {
                                TvPicker.show(act, getString(R.string.play_remove_ask, p.name), new String[]{getString(R.string.play_remove), getString(R.string.play_cancel)}, 1, c -> {
                                    if (c != 0) return;
                                    M3u.remove(app, p.id);
                                    HomeFeeds.forget();
                                    toast(getString(R.string.play_removed));
                                    then.run();
                                });
                            }
                        });
    }

    private void fillLists(LinearLayout into) {
        into.removeAllViews();
        final Context app = getApplicationContext();
        for (M3u.Playlist p : M3u.lists(app)) {
            String guide = Guide.address(p).isEmpty() ? "" : "\n" + getString(R.string.play_guide) + ": " + (p.epg.isEmpty() ? "Xtream" : PlayNet.clean(p.epg));
            into.addView(listRow(p.name, p.where() + guide, "", () -> listMenu(p, () -> fillLists(into))));
        }
    }

    /** The address typed with the TV's keyboard: an add-on ({@code addon}) or an M3U list. */
    void askUrl(boolean addon) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(20), Ui.dp(8), Ui.dp(20), 0);
        EditText url = new EditText(this);
        url.setHint(addon ? "https://…/manifest.json" : "http://…/lista.m3u");
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        url.setSingleLine(true);
        box.addView(url);
        EditText name = new EditText(this);
        EditText guide = new EditText(this);
        if (!addon) {
            name.setHint(R.string.play_name_hint);
            name.setSingleLine(true);
            box.addView(name);
        }
        new AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(addon ? R.string.play_add_addon : R.string.play_add_m3u)
                .setView(scrolling(box))
                .setPositiveButton(R.string.play_add, (d, w) -> {
                    String u = url.getText().toString().trim();
                    if (u.isEmpty()) return;
                    if (addon) installAddon(u, this::refreshSection);
                    else addList(u, name.getText().toString(), guide.getText().toString(), this::refreshSection);
                })
                .setNegativeButton(R.string.play_cancel, null)
                .show();
        url.requestFocus();
    }

    /** A Vesper account's email and password, typed with the TV's keyboard (or sent from the phone). */
    void askVesper() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(20), Ui.dp(8), Ui.dp(20), 0);
        TextView why = new TextView(this);
        why.setText(R.string.play_vesper_body);
        why.setPadding(0, 0, 0, Ui.dp(8));
        box.addView(why);
        EditText email = new EditText(this);
        email.setHint(R.string.play_vesper_email);
        email.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        email.setSingleLine(true);
        box.addView(email);
        EditText pass = new EditText(this);
        pass.setHint(R.string.play_xtream_pass);
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pass.setSingleLine(true);
        box.addView(pass);
        new AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(R.string.play_vesper_import)
                .setView(scrolling(box))
                .setPositiveButton(R.string.play_vesper_go, (d, w) -> importVesper(email.getText().toString(), pass.getText().toString()))
                .setNeutralButton(R.string.play_from_phone, (d, w) -> openPhone())
                .setNegativeButton(R.string.play_cancel, null)
                .show();
        email.requestFocus();
    }

    /**
     * Signs in to the Vesper account (kept, on this TV), then (asking which profile when there are
     * several) brings in what it holds, and sends up what's here that it lacks.
     */
    private void importVesper(String email, String pass) {
        if (email.trim().isEmpty() || pass.isEmpty()) {
            say(getString(R.string.vesper_need_both), true);
            return;
        }
        working(getString(R.string.play_vesper_signing_in));
        final Context app = getApplicationContext();
        net.execute(() -> {
            VesperAccount.Copy copy = null;
            String err = null;
            try {
                AccountSync.signIn(app, email, pass);
                org.json.JSONObject data = AccountSync.fetch(app);
                org.json.JSONObject keys = data != null ? data.optJSONObject("keys") : null;
                if (keys != null) Tmdb.setKey(app, keys.optString("tmdb", ""));
                copy = data != null ? VesperAccount.read(data) : new VesperAccount.Copy();
            } catch (IOException | RuntimeException e) {
                err = PlayNet.clean(e.getMessage());
            }
            final VesperAccount.Copy got = copy;
            final String why = err;
            main.post(() -> {
                if (isDestroyed()) return;
                done();
                if (got == null) {
                    // said in a box that stays, with the reason: a toast went by unseen
                    say(getString(R.string.play_vesper_failed, why), true);
                    return;
                }
                final List<VesperAccount.Profile> withAddons = new ArrayList<>();
                for (VesperAccount.Profile p : got.profiles) if (!p.addons.isEmpty()) withAddons.add(p);
                if (withAddons.size() > 1) {
                    String[] names = new String[withAddons.size()];
                    for (int i = 0; i < names.length; i++) names[i] = withAddons.get(i).name + "   ·   " + getString(R.string.play_n_addons, withAddons.get(i).addons.size());
                    new AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                            .setTitle(R.string.play_vesper_which)
                            .setItems(names, (d, w) -> {
                                AccountSync.setProfile(app, withAddons.get(w).key);
                                bringIn(got, withAddons.get(w));
                            })
                            .setCancelable(false)
                            .show();
                } else {
                    VesperAccount.Profile only = withAddons.isEmpty() ? (got.profiles.isEmpty() ? null : got.profiles.get(0)) : withAddons.get(0);
                    if (only != null) AccountSync.setProfile(app, only.key);
                    bringIn(got, only);
                }
            });
        });
    }

    /** Signed in: sync now, or sign out (what's here stays). */
    void accountMenu() {
        String[] items = {getString(R.string.acct_sync_now), getString(R.string.acct_sign_out)};
        new AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(getString(R.string.acct_title) + "  ·  " + AccountSync.email(this))
                .setItems(items, (d, w) -> {
                    if (w == 0) syncNow(true);
                    else {
                        AccountSync.signOut(this);
                        toast(getString(R.string.acct_signed_out));
                        refreshSection();
                    }
                })
                .setNegativeButton(R.string.play_cancel, null)
                .show();
    }

    /** Down from the account what's new, then up what it lacks. {@code loud}: a bar while it runs, and the result. */
    void syncNow(final boolean loud) {
        if (!AccountSync.signedIn(this)) return;
        if (loud) working(getString(R.string.acct_syncing));
        final Context app = getApplicationContext();
        final boolean hadKey = Tmdb.on(app);
        net.execute(() -> {
            VesperAccount.Result r = null;
            int up = 0;
            String err = null;
            try {
                r = AccountSync.pull(app);
                up = AccountSync.push(app);
            } catch (IOException | RuntimeException e) {
                err = PlayNet.clean(e.getMessage());
            }
            final VesperAccount.Result got = r;
            final int sent = up;
            final String why = err;
            main.post(() -> {
                if (isDestroyed()) return;
                if (loud) {
                    done();
                    if (why != null) say(getString(R.string.play_vesper_failed, why), true);
                    else say(getString(R.string.acct_synced, got.addons + got.lists, sent) + "\n\n" + got.report(PlayHub.this), true);
                }
                if (got != null && got.addons + got.lists > 0 || !hadKey && Tmdb.on(app)) refreshSection();
            });
        });
    }

    private void bringIn(VesperAccount.Copy copy, VesperAccount.Profile profile) {
        working(getString(R.string.busy_vesper));
        final Context app = getApplicationContext();
        net.execute(() -> {
            VesperAccount.Result r = VesperAccount.bringIn(app, copy, profile);
            int sent = 0;
            try {
                sent = AccountSync.push(app);
            } catch (IOException | RuntimeException ignored) {
            }
            final int up = sent;
            main.post(() -> {
                if (isDestroyed()) return;
                done();
                new AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                        .setTitle(R.string.play_vesper_done)
                        .setMessage(getString(R.string.play_vesper_result, r.addons, r.lists, r.skipped, r.failed) + "\n\n" + r.report(PlayHub.this) + "\n\n" + getString(R.string.acct_sent, up))
                        .setPositiveButton(android.R.string.ok, null)
                        .show();
                refreshSection();
            });
        });
    }

    /** A guide's address sent from the phone: for the list it was asked for, else the only list, else the one chosen. */
    private String guideFor;

    private void guideFromPhone(final String url) {
        final List<M3u.Playlist> lists = M3u.lists(this);
        if (lists.isEmpty()) {
            say(getString(R.string.play_no_lists), true);
            return;
        }
        M3u.Playlist target = null;
        for (M3u.Playlist p : lists) if (p.id.equals(guideFor)) target = p;
        if (target == null && lists.size() == 1) target = lists.get(0);
        if (target != null) {
            setGuideNow(target, url);
            return;
        }
        String[] names = new String[lists.size()];
        for (int i = 0; i < names.length; i++) names[i] = lists.get(i).name;
        new AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(R.string.guide_which_list)
                .setItems(names, (d, w) -> setGuideNow(lists.get(w), url))
                .setNegativeButton(R.string.play_cancel, null)
                .show();
    }

    private void setGuideNow(final M3u.Playlist p, String url) {
        final Context app = getApplicationContext();
        M3u.setGuide(app, p.id, url);
        working(getString(R.string.set_guides_going));
        net.execute(() -> {
            String err = null;
            for (M3u.Playlist x : M3u.lists(app)) {
                if (!x.id.equals(p.id)) continue;
                try {
                    Guide.ready(app, x, true);
                } catch (IOException | RuntimeException e) {
                    err = PlayNet.clean(e.getMessage());
                }
            }
            final String why = err;
            main.post(() -> {
                if (isDestroyed()) return;
                done();
                say(why == null ? getString(R.string.play_guide_saved) + "  ·  " + p.name : getString(R.string.play_add_failed, why), why != null);
                AccountSync.pushSoon(app);
                refreshSection();
            });
        });
    }

    /** A list's guide (XMLTV) address: typed, or emptied for the list's own (or the Xtream server's). */
    /** A list's guide: only from the phone, by the QR (owner, 2026-11-27), for this list. */
    void askGuide(M3u.Playlist p, Runnable then) {
        guideFor = p.id;
        openPhone();
    }

    /** An Xtream Codes account: server, user and password, typed with the TV's keyboard. */
    void askXtream() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(20), Ui.dp(8), Ui.dp(20), 0);
        EditText server = new EditText(this);
        server.setHint(R.string.play_xtream_server);
        server.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        server.setSingleLine(true);
        box.addView(server);
        EditText user = new EditText(this);
        user.setHint(R.string.play_xtream_user);
        user.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        user.setSingleLine(true);
        box.addView(user);
        EditText pass = new EditText(this);
        pass.setHint(R.string.play_xtream_pass);
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pass.setSingleLine(true);
        box.addView(pass);
        EditText name = new EditText(this);
        name.setHint(R.string.play_name_hint);
        name.setSingleLine(true);
        box.addView(name);
        EditText guide = new EditText(this);
        new AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(R.string.play_add_xtream)
                .setView(scrolling(box))
                .setPositiveButton(R.string.play_add, (d, w) -> addXtream(server.getText().toString(), user.getText().toString(),
                        pass.getText().toString(), name.getText().toString(), guide.getText().toString()))
                .setNegativeButton(R.string.play_cancel, null)
                .show();
        server.requestFocus();
    }

    /** A dialog's fields in a scroll: on a TV the last ones (the guide) fell below the screen. */
    private View scrolling(View box) {
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        return sv;
    }

    private void addXtream(String server, String user, String pass, String name) {
        addXtream(server, user, pass, name, "");
    }

    private void addXtream(String server, String user, String pass, String name, String epg) {
        if (server.trim().isEmpty() || user.trim().isEmpty() || pass.isEmpty()) return;
        working(getString(R.string.busy_list));
        final Context app = getApplicationContext();
        net.execute(() -> {
            String ok = null, err = null;
            try {
                M3u.Playlist p = M3u.addXtream(app, server, user, pass, name, epg);
                ok = p.name;
                Prefs.of(app).edit().putString(LAST_LIST, p.id).apply();
                HomeFeeds.forget();
            } catch (IOException | RuntimeException e) {
                err = PlayNet.clean(e.getMessage());
            }
            final String n = ok, why = err;
            main.post(() -> {
                if (isDestroyed()) return;
                done();
                say(n != null ? getString(R.string.play_added, n) : getString(R.string.play_add_failed, why), n == null);
                if (n != null) {
                    refreshSection();
                    AccountSync.pushSoon(app);
                }
            });
        });
    }

    /** A result: a toast when it went well, a box to read and close when it didn't. */
    private void say(String text, boolean problem) {
        if (!problem) {
            toast(text);
            return;
        }
        new AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                .setMessage(text)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    private void refreshSection() {
        if (stack.isEmpty() && section >= 0 && section != ADDONS) show(section);
        if (changed != null) changed.run();
    }

    /** Run after a list, an add-on or the account changed (Settings draws its page again). */
    Runnable changed;

    /** Several add-ons sent from the phone at once: each installed in turn, one summary at the end. */
    private void installMany(final List<String> urls) {
        if (urls.size() == 1) {
            installAddon(urls.get(0), this::refreshSection);
            return;
        }
        working(getString(R.string.busy_addons, urls.size()));
        final Context app = getApplicationContext();
        net.execute(() -> {
            final List<String> added = new ArrayList<>(), failed = new ArrayList<>();
            for (String u : urls) {
                try {
                    Stremio.Addon a = Stremio.install(app, u);
                    addedHere(app, a.url);
                    added.add(a.name);
                } catch (IOException | RuntimeException e) {
                    failed.add(u + "  —  " + PlayNet.clean(e.getMessage()));
                }
            }
            HomeFeeds.forget(HomeFeeds.MOVIES);
            main.post(() -> {
                if (isDestroyed()) return;
                done();
                StringBuilder b = new StringBuilder(getString(R.string.addons_many_done, added.size(), urls.size()));
                if (!added.isEmpty()) b.append("\n\n").append(android.text.TextUtils.join("\n", added));
                if (!failed.isEmpty()) b.append("\n\n").append(getString(R.string.addons_many_failed)).append("\n").append(android.text.TextUtils.join("\n", failed));
                say(b.toString(), true);
                if (!added.isEmpty()) {
                    AccountSync.pushSoon(app);
                    refreshSection();
                }
            });
        });
    }

    /** Add-ons put on this TV by hand (not brought by the account): their catalogs show in Movies straight away. */
    static final String ADDED_HERE = "play_added_here";

    static void addedHere(Context c, String url) {
        java.util.Set<String> s = new java.util.HashSet<>(Prefs.of(c).getStringSet(ADDED_HERE, java.util.Collections.<String>emptySet()));
        s.add(url);
        Prefs.of(c).edit().putStringSet(ADDED_HERE, s).apply();
    }

    private boolean fromHere(String key) {
        int bar = key.indexOf('|');
        return bar > 0 && Prefs.of(this).getStringSet(ADDED_HERE, java.util.Collections.<String>emptySet()).contains(key.substring(0, bar));
    }

    void installAddon(String url, Runnable then) {
        working(getString(R.string.busy_addon));
        final Context app = getApplicationContext();
        net.execute(() -> {
            String ok = null, err = null;
            try {
                Stremio.Addon a = Stremio.install(app, url);
                addedHere(app, a.url);
                ok = a.name;
                HomeFeeds.forget(HomeFeeds.MOVIES);
            } catch (IOException | RuntimeException e) {
                err = PlayNet.clean(e.getMessage());
            }
            final String name = ok, why = err;
            main.post(() -> {
                if (isDestroyed()) return;
                done();
                say(name != null ? getString(R.string.play_added, name) : getString(R.string.play_add_failed, why), name == null);
                if (name != null) AccountSync.pushSoon(app);
                if (name != null && then != null) then.run();
            });
        });
    }

    private void addList(String url, String name, Runnable then) {
        addList(url, name, "", then);
    }

    private void addList(String url, String name, String epg, Runnable then) {
        working(getString(R.string.busy_list));
        final Context app = getApplicationContext();
        net.execute(() -> {
            String ok = null, err = null;
            try {
                M3u.Playlist p = M3u.add(app, url, name, epg);
                ok = p.name;
                Prefs.of(app).edit().putString(LAST_LIST, p.id).apply();
                HomeFeeds.forget();
            } catch (IOException | RuntimeException e) {
                err = PlayNet.clean(e.getMessage());
            }
            final String n = ok, why = err;
            main.post(() -> {
                if (isDestroyed()) return;
                done();
                say(n != null ? getString(R.string.play_added, n) : getString(R.string.play_add_failed, why), n == null);
                if (n != null) AccountSync.pushSoon(app);
                if (n != null && then != null) then.run();
            });
        });
    }

    /** A QR code: the phone's page takes an add-on's or a list's address and sends it here. */
    void openPhone() {
        openPhone("/link");
    }

    /** The phone's page at {@code page} ("/link", or "/rows" for Movies rows straight away). */
    void openPhone(final String page) {
        stopPhone();
        drop = new Drop(this, new Drop.Quiet() {
            @Override
            public void onChanged() {
                // rows saved on the phone (or keys): Movies built again with them (the owner, 2026-12-14: saved, and
                // the TV still showed the old order)
                looksChanged();
            }

            @Override
            public void onVesper(String email, String pass) {
                if (phoneDialog != null) phoneDialog.dismiss();
                importVesper(email, pass);
            }

            @Override
            public void onXtream(String server, String user, String pass, String name, String epg) {
                if (phoneDialog != null) phoneDialog.dismiss();
                addXtream(server, user, pass, name, epg);
            }

            @Override
            public void onList(String url, String name, String epg) {
                if (phoneDialog != null) phoneDialog.dismiss();
                addList(url, name, epg, PlayHub.this::refreshSection);
            }

            @Override
            public void onLink(String kind, String url, String name) {
                if (phoneDialog != null) phoneDialog.dismiss();
                if ("m3u".equals(kind)) addList(url, name, PlayHub.this::refreshSection);
                else if ("guide".equals(kind)) guideFromPhone(url);
                else installMany(java.util.Arrays.asList(url.split("\n")));
            }
        });
        // the rows page too, reached from the link page or straight from Settings → Media (the owner, 2026-12-14: it
        // answered nothing, a download)
        drop.only("/link", "/rows", "/rows.json");
        String url = drop.start();
        LinearLayout box = new LinearLayout(this);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(Ui.dp(24), Ui.dp(20), Ui.dp(24), Ui.dp(12));
        Qr qr = url != null ? Qr.tryEncode(url + page) : null;
        if (qr != null) box.addView(new SettingsPanel.Code(this, qr), new LinearLayout.LayoutParams(Ui.dp(180), Ui.dp(180)));
        TextView t = Ui.text(this, 13, Ui.regular, INK);
        t.setSingleLine(false);
        t.setText(url != null ? getString(page.equals("/rows") ? R.string.rows_phone_body : R.string.play_phone_body) + "\n\n" + url + page : getString(R.string.play_no_network));
        box.addView(t, lp(0, -2, 20, 0, 0, 0));
        ((LinearLayout.LayoutParams) t.getLayoutParams()).weight = 1f;
        phoneDialog = new AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(R.string.play_phone_title)
                .setView(box)
                .setNegativeButton(R.string.play_cancel, null)
                .setOnDismissListener(d -> stopPhone())
                .show();
    }

    private void stopPhone() {
        if (drop != null) drop.stop();
        drop = null;
    }

    // ---- other apps --------------------------------------------------------------------------

    boolean has(String pkg) {
        try {
            getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    boolean handles(String uri) {
        List<ResolveInfo> r = getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_VIEW, Uri.parse(uri)), 0);
        return r != null && !r.isEmpty();
    }

    /** The first app installed whose package name holds {@code word} and that can be opened; null if none. */
    String packageLike(String word) {
        PackageManager pm = getPackageManager();
        for (android.content.pm.ApplicationInfo ai : pm.getInstalledApplications(0)) {
            if (!ai.packageName.toLowerCase(java.util.Locale.ROOT).contains(word)) continue;
            if (pm.getLeanbackLaunchIntentForPackage(ai.packageName) != null || pm.getLaunchIntentForPackage(ai.packageName) != null) return ai.packageName;
        }
        return null;
    }

    void launchPackage(String pkg) {
        PackageManager pm = getPackageManager();
        Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
        if (i == null) i = pm.getLaunchIntentForPackage(pkg);
        if (i == null) {
            toast(getString(R.string.play_no_app));
            return;
        }
        startActivity(i);
    }

    void openUri(String uri) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (ActivityNotFoundException | SecurityException e) {
            toast(getString(R.string.play_no_app));
        }
    }

    // ---- small parts -------------------------------------------------------------------------

    String typeName(String type) {
        switch (type) {
            case "movie":
                return getString(R.string.play_type_movie);
            case "series":
                return getString(R.string.play_type_series);
            case "tv":
            case "channel":
                return getString(R.string.play_type_tv);
            default:
                return type;
        }
    }

    ScrollView scroller() {
        ScrollView sv = new Smooth.Vertical(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setFillViewport(true);
        sv.setClipChildren(false);
        return sv;
    }

    LinearLayout column(ScrollView sv) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        // over the whole screen (Movies, Sports) the page goes nearer the edges
        int side = whole ? EDGE_WHOLE : 40;
        col.setPadding(Ui.dp(side), Ui.dp(36), Ui.dp(whole ? 0 : 40), Ui.dp(60));
        col.setClipChildren(false);
        // the spotlight reaches into the padding, to the screen's edges
        col.setClipToPadding(false);
        discoverCol = col;
        sv.addView(col, new FrameLayout.LayoutParams(-1, -2));
        return col;
    }

    void heading(LinearLayout col, String title, String sub) {
        TextView t = Ui.text(this, 26, Ui.heavy, INK);
        t.setText(title);
        col.addView(t, lp(-1, -2, 0, 0, 0, sub == null ? 22 : 6));
        if (sub != null && !sub.isEmpty()) {
            TextView s = Ui.text(this, 13, Ui.regular, SOFT);
            s.setSingleLine(false);
            s.setMaxLines(2);
            s.setText(sub);
            col.addView(s, lp(-1, -2, 0, 0, 0, 24));
        }
    }

    void section(LinearLayout col, String title) {
        TextView t = Ui.caps(this, 8.5f, SOFT, 0.2f);
        t.setText(title.toUpperCase(java.util.Locale.getDefault()));
        col.addView(t, lp(-1, -2, 4, 30, 0, 12));
    }

    void empty(LinearLayout col, String title, String body, String action, Runnable go) {
        TextView t = Ui.text(this, 18, Ui.bold, INK);
        t.setText(title);
        col.addView(t, lp(-1, -2, 0, 20, 0, 8));
        TextView b = Ui.text(this, 13, Ui.regular, SOFT);
        b.setSingleLine(false);
        b.setText(body);
        col.addView(b, lp(-1, -2, 0, 0, 0, 18));
        View btn = button(action, true, go);
        col.addView(btn, new LinearLayout.LayoutParams(-2, -2));
    }

    private EditText field(String hint, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(type);
        e.setSingleLine(true);
        e.setTextColor(INK);
        e.setHintTextColor(FAINT);
        e.setTextSize(16);
        e.setPadding(Ui.dp(18), Ui.dp(14), Ui.dp(18), Ui.dp(14));
        e.setBackground(pill(0x1FFFFFFF, 14));
        e.setOnFocusChangeListener((v, has) -> v.setBackground(pill(has ? 0x40FFFFFF : 0x1FFFFFFF, 14)));
        return e;
    }

    /** A pill button: glass at rest, ivory when focused. */
    TextView button(String text, boolean strong, Runnable click) {
        TextView b = Ui.text(this, 13, Ui.bold, INK);
        b.setText(text);
        b.setGravity(Gravity.CENTER);
        b.setPadding(Ui.dp(20), Ui.dp(11), Ui.dp(20), Ui.dp(11));
        final int rest = strong ? Ui.withAlpha(Tint.light(), 0x55) : 0x24FFFFFF;
        b.setBackground(pill(rest, 22));
        b.setFocusable(true);
        b.setClickable(true);
        b.setOnClickListener(v -> click.run());
        b.setOnFocusChangeListener((v, has) -> {
            b.setBackground(pill(has ? Ui.RING_TOP : rest, 22));
            b.setTextColor(has ? 0xFF111111 : INK);
        });
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2);
        l.rightMargin = Ui.dp(12);
        b.setLayoutParams(l);
        return b;
    }

    /** A row in a list: an optional picture, a title and a few lines under it. */
    View listRow(CharSequence title, String sub, String image, Runnable click) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(14), Ui.dp(12), Ui.dp(14), Ui.dp(12));
        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if (image != null && !image.isEmpty()) {
            row.addView(img, lp(Ui.dp(96), Ui.dp(54), 0, 0, 16, 0));
            art.into(img, image, Ui.dp(96));
        } else {
            row.addView(img, new LinearLayout.LayoutParams(0, 0));
        }
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView t = Ui.text(this, 14, Ui.semibold, INK);
        t.setSingleLine(false);
        t.setMaxLines(2);
        t.setText(title);
        col.addView(t);
        TextView s = Ui.text(this, 11.5f, Ui.regular, SOFT);
        s.setSingleLine(false);
        s.setMaxLines(4);
        s.setLineSpacing(0, 1.15f);
        s.setText(sub == null ? "" : sub.trim());
        s.setVisibility(sub == null || sub.trim().isEmpty() ? View.GONE : View.VISIBLE);
        col.addView(s, lp(-1, -2, 0, 4, 0, 0));
        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        focusable(row, click);
        row.setLayoutParams(lp(-1, -2, 0, 0, 0, 6));
        return row;
    }

    /**
     * A channel row's country, as Vesper shows it: its flag on the corner of the logo (or before the
     * name when there's no logo), so a search's many "ESPN 1" can be told apart (owner, 2026-11-29).
     */
    void flagOn(View row, M3u.Channel c) {
        Countries.Country k = Countries.of(c.name);
        if (k == null) k = Countries.of(c.group);
        String url = k != null ? k.flagUrl() : "";
        if (url.isEmpty() || !(row instanceof LinearLayout)) return;
        LinearLayout r = (LinearLayout) row;
        View img = r.getChildAt(0);
        // the same flag pictures as Live TV's rows
        ImageView f = new ImageView(this);
        f.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.into(f, url, Ui.dp(36));
        if (img instanceof ImageView && img.getLayoutParams().width > 0) {
            ViewGroup.LayoutParams il = img.getLayoutParams();
            r.removeViewAt(0);
            FrameLayout box = new FrameLayout(this);
            box.addView(img, new FrameLayout.LayoutParams(-1, -1));
            FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams(Ui.dp(22), Ui.dp(15), Gravity.BOTTOM | Gravity.END);
            fl.setMargins(0, 0, Ui.dp(2), Ui.dp(2));
            box.addView(f, fl);
            r.addView(box, 0, il);
        } else {
            r.addView(f, 1, lp(Ui.dp(24), Ui.dp(16), 0, 0, 12, 0));
        }
    }

    /** Focus lights {@code v} on glass; OK runs {@code click}. */
    void focusable(View v, Runnable click) {
        v.setFocusable(true);
        v.setClickable(true);
        v.setBackground(pill(Color.TRANSPARENT, 12));
        v.setOnClickListener(x -> click.run());
        v.setOnFocusChangeListener((x, has) -> x.setBackground(pill(has ? 0x33FFFFFF : Color.TRANSPARENT, 12)));
    }

    static GradientDrawable pill(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(Ui.dpf(radiusDp));
        return g;
    }

    static View.OnFocusChangeListener chainFocus(View.OnFocusChangeListener a, View.OnFocusChangeListener b) {
        return (v, has) -> {
            if (a != null) a.onFocusChange(v, has);
            b.onFocusChange(v, has);
        };
    }

    static boolean isInside(View v, View parent) {
        for (View x = v; x != null; x = x.getParent() instanceof View ? (View) x.getParent() : null) if (x == parent) return true;
        return false;
    }

    static View firstFocusable(View v) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v.isFocusable()) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View f = firstFocusable(g.getChildAt(i));
                if (f != null) return f;
            }
        }
        return null;
    }

    /**
     * Move mode (a sport, a country being moved, as the apps are): while set it has the remote's
     * keys first; true when it used one. Cleared by itself when the move ends.
     */
    interface Grab {
        boolean key(int code);
    }

    Grab grab;

    /** The hosts (home, Play's own screen) offer each key press here first. */
    boolean grabbed(KeyEvent e) {
        if (grab == null) return false;
        if (e.getAction() != KeyEvent.ACTION_DOWN) return true;
        return grab.key(e.getKeyCode());
    }

    private LinearLayout busy;
    private TextView busyText;
    private int busyJobs;

    /** "Loading the list…" at the top, until {@link #done} (one call each). */
    void working(String what) {
        busyJobs++;
        busyText.setText(what);
        busy.setVisibility(View.VISIBLE);
    }

    void done() {
        busyJobs = Math.max(0, busyJobs - 1);
        if (busyJobs == 0) busy.setVisibility(View.GONE);
    }

    void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private TextView noticeView;
    private final Runnable noticeAway = () -> {
        if (noticeView != null) noticeView.animate().alpha(0f).setDuration(220).start();
    };

    /**
     * What a button just did, said small at the very top of the screen for two seconds ("Saved to Library",
     * "Taken off Continue watching"…; the owner, 2026-12-03).
     */
    void notice(String text) {
        if (isDestroyed()) return;
        View decor = act.getWindow().getDecorView();
        if (!(decor instanceof FrameLayout)) {
            toast(text);
            return;
        }
        if (noticeView == null || noticeView.getParent() != decor) {
            noticeView = Ui.text(this, 13, Ui.semibold, 0xFFFFFFFF);
            noticeView.setPadding(Ui.dp(18), Ui.dp(8), Ui.dp(18), Ui.dp(8));
            noticeView.setBackground(pill(0xE6202430, 18));
            noticeView.setElevation(Ui.dpf(12));
            FrameLayout.LayoutParams l = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            l.topMargin = Ui.dp(18);
            ((FrameLayout) decor).addView(noticeView, l);
        }
        noticeView.setText(text);
        noticeView.animate().cancel();
        noticeView.setAlpha(0f);
        noticeView.animate().alpha(1f).setDuration(160).start();
        main.removeCallbacks(noticeAway);
        main.postDelayed(noticeAway, 2000);
    }

    static FrameLayout.LayoutParams match() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    /** Layout params in px (-1 / -2 for match / wrap) with margins in dp. */
    static LinearLayout.LayoutParams lp(int w, int h, int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(w, h);
        l.setMargins(Ui.dp(left), Ui.dp(top), Ui.dp(right), Ui.dp(bottom));
        return l;
    }
}
