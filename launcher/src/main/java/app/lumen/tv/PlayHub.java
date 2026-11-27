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
public class PlayHub extends Activity {
    static final String PLAYER = "play_player";
    private static final String[] PLAYERS = {"internal", "ask", "external"};
    private static final String LAST_LIST = "play_m3u_last";
    static final int DISCOVER = 0, SEARCH = 1, LIVE = 2, ADDONS = 3;
    private static final String SECTION = "section", FILM_TYPE = "film_type", FILM_ID = "film_id", FILM_NAME = "film_name", FILM_POSTER = "film_poster";

    /** Play opened at {@code section} (from a tab on home). */
    static Intent at(Context c, int section) {
        return new Intent(c, PlayHub.class).putExtra(SECTION, section);
    }

    /** Play opened on a title's details (a poster on home's Movies tab). */
    static Intent film(Context c, Stremio.Preview p) {
        return at(c, DISCOVER).putExtra(FILM_TYPE, p.type).putExtra(FILM_ID, p.id).putExtra(FILM_NAME, p.name).putExtra(FILM_POSTER, p.poster);
    }
    private static final int ROWS_MAX = 18;
    private static final int INK = 0xFFFFFFFF, SOFT = 0xA6FFFFFF, FAINT = 0x66FFFFFF, ACCENT = 0xFFFF9A5C;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService net = Compat.pool("play-net", 4);
    private Posters art;
    private FrameLayout content;
    private final List<LinearLayout> navs = new ArrayList<>();
    private int section = -1;
    /** Pages opened over the section's own page (details, sources), newest last; each with the view to focus on return. */
    private final Deque<View[]> stack = new ArrayDeque<>();
    private Drop drop;
    private AlertDialog phoneDialog;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Ui.init(this);
        art = new Posters();
        LinearLayout root = new LinearLayout(this);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF141824, 0xFF07080C}));
        root.addView(sidebar(), new LinearLayout.LayoutParams(Ui.dp(200), ViewGroup.LayoutParams.MATCH_PARENT));
        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        setContentView(root);
        final Context app = getApplicationContext();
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
        handle(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handle(intent);
    }

    /** The section asked for, and a title's details over it when one was. */
    private void handle(Intent i) {
        int s = i != null ? i.getIntExtra(SECTION, DISCOVER) : DISCOVER;
        if (s < DISCOVER || s > ADDONS) s = DISCOVER;
        show(s);
        navs.get(s).requestFocus();
        String id = i != null ? i.getStringExtra(FILM_ID) : null;
        if (id != null) {
            try {
                JSONObject o = new JSONObject().put("id", id).put("type", i.getStringExtra(FILM_TYPE))
                        .put("name", i.getStringExtra(FILM_NAME)).put("poster", i.getStringExtra(FILM_POSTER));
                details(new Stremio.Preview(o, i.getStringExtra(FILM_TYPE)));
            } catch (org.json.JSONException ignored) {
            }
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopPhone();
        net.shutdownNow();
        art.release();
        main.removeCallbacksAndMessages(null);
    }

    // ---- frame -------------------------------------------------------------------------------

    private View sidebar() {
        LinearLayout side = new LinearLayout(this);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setPadding(Ui.dp(18), Ui.dp(36), Ui.dp(14), Ui.dp(24));
        side.setBackgroundColor(0x40000000);
        TextView name = Ui.text(this, 22, Ui.heavy, INK);
        name.setText(R.string.play_name);
        side.addView(name, lp(-1, -2, 6, 0, 0, 28));
        int[] icons = {R.drawable.ic_sparkle, R.drawable.ic_search, R.drawable.ic_antenna, R.drawable.ic_box};
        int[] labels = {R.string.play_discover, R.string.play_search, R.string.play_live, R.string.play_addons};
        for (int i = 0; i < icons.length; i++) {
            final int s = i;
            LinearLayout item = new LinearLayout(this);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(12), Ui.dp(10));
            ImageView ic = new ImageView(this);
            ic.setImageResource(icons[i]);
            ic.setColorFilter(INK);
            item.addView(ic, new LinearLayout.LayoutParams(Ui.dp(20), Ui.dp(20)));
            TextView t = Ui.text(this, 14, Ui.semibold, SOFT);
            t.setText(labels[i]);
            item.addView(t, lp(-2, -2, 12, 0, 0, 0));
            focusable(item, () -> show(s));
            side.addView(item, lp(-1, -2, 0, 0, 0, 6));
            navs.add(item);
        }
        return side;
    }

    /** One of the four sections, fresh, with what was opened over the last one closed. */
    private void show(int s) {
        section = s;
        stack.clear();
        content.removeAllViews();
        for (int i = 0; i < navs.size(); i++) {
            TextView t = (TextView) navs.get(i).getChildAt(1);
            t.setTextColor(i == s ? INK : SOFT);
            t.setTypeface(i == s ? Ui.bold : Ui.semibold);
        }
        View page = s == DISCOVER ? discover() : s == SEARCH ? search() : s == LIVE ? live() : addons();
        content.addView(page, match());
    }

    /** A page over the current one; Back returns to where focus was. */
    private void push(View page) {
        View top = content.getChildAt(content.getChildCount() - 1);
        View focus = getCurrentFocus();
        if (top != null) top.setVisibility(View.GONE);
        stack.push(new View[]{page, focus});
        content.addView(page, match());
        page.post(() -> {
            View first = firstFocusable(page);
            if (first != null) first.requestFocus();
        });
    }

    private boolean pop() {
        if (stack.isEmpty()) return false;
        View[] top = stack.pop();
        content.removeView(top[0]);
        View under = content.getChildAt(content.getChildCount() - 1);
        if (under != null) under.setVisibility(View.VISIBLE);
        if (top[1] != null && top[1].isAttachedToWindow()) top[1].requestFocus();
        return true;
    }

    @Override
    public void onBackPressed() {
        if (pop()) return;
        View f = getCurrentFocus();
        if (f != null && section >= 0 && !navs.contains(f)) {
            navs.get(section).requestFocus();
            return;
        }
        super.onBackPressed();
    }

    // ---- Discover ----------------------------------------------------------------------------

    private View discover() {
        ScrollView sv = scroller();
        LinearLayout col = column(sv);
        heading(col, getString(R.string.play_discover), getString(R.string.play_from_addons));
        final Context app = getApplicationContext();
        net.execute(() -> {
            List<Stremio.Addon> list = Stremio.installed(app);
            main.post(() -> {
                if (isDestroyed()) return;
                int rows = 0;
                for (Stremio.Addon a : list) {
                    for (Stremio.Catalog k : a.catalogs) {
                        if (!k.browsable() || rows >= ROWS_MAX) continue;
                        rows++;
                        row(col, a, k, null, (k.name.isEmpty() ? k.id : k.name) + "  ·  " + typeName(k.type) + "  ·  " + a.name);
                    }
                }
                if (rows == 0) empty(col, getString(R.string.play_no_addons), getString(R.string.play_no_addons_body),
                        getString(R.string.play_add_addon), () -> show(ADDONS));
            });
        });
        return sv;
    }

    /** A row of posters from one catalog, filled once it answers and taken away if it has nothing. */
    private void row(LinearLayout col, Stremio.Addon a, Stremio.Catalog k, String search, String title) {
        final LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        TextView t = Ui.caps(this, 8.5f, SOFT, 0.18f);
        t.setText(title.toUpperCase(java.util.Locale.getDefault()));
        block.addView(t, lp(-1, -2, 4, 0, 0, 10));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipToPadding(false);
        hs.setClipChildren(false);
        final LinearLayout strip = new LinearLayout(this);
        strip.setClipChildren(false);
        strip.setPadding(Ui.dp(4), Ui.dp(8), Ui.dp(40), Ui.dp(8));
        TextView wait = Ui.text(this, 12, Ui.regular, FAINT);
        wait.setText(R.string.play_loading);
        strip.addView(wait);
        hs.addView(strip);
        block.addView(hs);
        col.addView(block, lp(-1, -2, 0, 0, 0, 22));
        final int[] state = {0, 0}; // [loaded count, 1 while loading / 2 at the end]
        final Runnable[] more = new Runnable[1];
        more[0] = () -> {
            if (state[1] != 0) return;
            state[1] = 1;
            final int skip = state[0];
            net.execute(() -> {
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
                    for (Stremio.Preview p : items) {
                        final int index = strip.getChildCount();
                        View card = poster(p, () -> details(p));
                        card.setOnFocusChangeListener(chainFocus(card.getOnFocusChangeListener(), (v, has) -> {
                            if (has && index >= strip.getChildCount() - 4 && k.pages()) more[0].run();
                        }));
                        strip.addView(card);
                    }
                    state[0] = skip + items.size();
                    // a catalog without pages, or a short page: nothing more to ask for
                    state[1] = !k.pages() || items.isEmpty() ? 2 : 0;
                });
            });
        };
        more[0].run();
    }

    private View poster(Stremio.Preview p, Runnable click) {
        int w = p.shape.equals("landscape") ? 224 : p.shape.equals("square") ? 140 : 124;
        int h = p.shape.equals("landscape") ? 126 : p.shape.equals("square") ? 140 : 186;
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(6), Ui.dp(6), Ui.dp(6), Ui.dp(6));
        FrameLayout frame = new FrameLayout(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF1C2030);
        bg.setCornerRadius(Ui.dpf(10));
        frame.setBackground(bg);
        frame.setClipToOutline(true);
        TextView fallback = Ui.text(this, 12, Ui.semibold, SOFT);
        fallback.setSingleLine(false);
        fallback.setMaxLines(4);
        fallback.setGravity(Gravity.CENTER);
        fallback.setPadding(Ui.dp(8), 0, Ui.dp(8), 0);
        fallback.setText(p.name);
        frame.addView(fallback, new FrameLayout.LayoutParams(-1, -1));
        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        frame.addView(img, new FrameLayout.LayoutParams(-1, -1));
        art.into(img, p.poster, Ui.dp(w));
        card.addView(frame, new LinearLayout.LayoutParams(Ui.dp(w), Ui.dp(h)));
        TextView name = Ui.text(this, 11, Ui.medium, SOFT);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setText(p.year.isEmpty() ? p.name : p.name + "  ·  " + p.year);
        card.addView(name, new LinearLayout.LayoutParams(Ui.dp(w), -2));
        ((LinearLayout.LayoutParams) name.getLayoutParams()).topMargin = Ui.dp(8);
        card.setFocusable(true);
        card.setClickable(true);
        card.setOnClickListener(v -> click.run());
        GradientDrawable ring = new GradientDrawable();
        ring.setCornerRadius(Ui.dpf(10));
        ring.setColor(Color.TRANSPARENT);
        ring.setStroke(Ui.dp(3), Ui.RING_TOP);
        card.setOnFocusChangeListener((v, has) -> {
            frame.setForeground(has ? ring : null);
            name.setTextColor(has ? INK : SOFT);
            v.animate().scaleX(has ? 1.07f : 1f).scaleY(has ? 1.07f : 1f).setDuration(140).start();
        });
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2);
        l.rightMargin = Ui.dp(10);
        card.setLayoutParams(l);
        return card;
    }

    // ---- Search ------------------------------------------------------------------------------

    private View search() {
        ScrollView sv = scroller();
        LinearLayout col = column(sv);
        heading(col, getString(R.string.play_search), null);
        EditText box = field(getString(R.string.play_search_hint), InputType.TYPE_CLASS_TEXT);
        box.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        col.addView(box, lp(-1, -2, 0, 0, 0, 24));
        final LinearLayout results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        col.addView(results, lp(-1, -2, 0, 0, 0, 0));
        Runnable go = () -> {
            String q = box.getText().toString().trim();
            results.removeAllViews();
            if (q.isEmpty()) return;
            final Context app = getApplicationContext();
            net.execute(() -> {
                List<Stremio.Addon> list = Stremio.installed(app);
                main.post(() -> {
                    if (isDestroyed()) return;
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
        box.setOnEditorActionListener((v, action, e) -> {
            if (action == EditorInfo.IME_ACTION_SEARCH || action == EditorInfo.IME_ACTION_DONE
                    || e != null && e.getKeyCode() == KeyEvent.KEYCODE_ENTER && e.getAction() == KeyEvent.ACTION_DOWN) {
                go.run();
                return true;
            }
            return false;
        });
        return sv;
    }

    private void noteEmptySearch(LinearLayout col) {
        for (int i = 0; i < col.getChildCount(); i++) if ("none".equals(col.getChildAt(i).getTag())) return;
        // only once every row has answered empty
        main.postDelayed(() -> {
            for (int i = 0; i < col.getChildCount(); i++) {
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

    private void details(Stremio.Preview p) {
        FrameLayout page = new FrameLayout(this);
        ImageView back = new ImageView(this);
        back.setScaleType(ImageView.ScaleType.CENTER_CROP);
        back.setAlpha(0.28f);
        page.addView(back, match());
        View shade = new View(this);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xF207080C, 0x8007080C}));
        page.addView(shade, match());
        ScrollView sv = scroller();
        page.addView(sv, match());
        LinearLayout col = column(sv);
        LinearLayout top = new LinearLayout(this);
        col.addView(top, lp(-1, -2, 0, 0, 0, 24));
        FrameLayout pf = new FrameLayout(this);
        GradientDrawable pbg = new GradientDrawable();
        pbg.setColor(0xFF1C2030);
        pbg.setCornerRadius(Ui.dpf(12));
        pf.setBackground(pbg);
        pf.setClipToOutline(true);
        ImageView pi = new ImageView(this);
        pi.setScaleType(ImageView.ScaleType.CENTER_CROP);
        pf.addView(pi, match());
        art.into(pi, p.poster, Ui.dp(180));
        top.addView(pf, new LinearLayout.LayoutParams(Ui.dp(180), Ui.dp(270)));
        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        top.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));
        ((LinearLayout.LayoutParams) info.getLayoutParams()).leftMargin = Ui.dp(32);
        TextView name = Ui.text(this, 30, Ui.heavy, INK);
        name.setSingleLine(false);
        name.setMaxLines(2);
        name.setText(p.name);
        info.addView(name);
        TextView line = Ui.text(this, 12, Ui.semibold, SOFT);
        line.setText(p.year);
        info.addView(line, lp(-1, -2, 0, 10, 0, 0));
        TextView about = Ui.text(this, 13, Ui.regular, SOFT);
        about.setSingleLine(false);
        about.setMaxLines(6);
        about.setLineSpacing(0, 1.2f);
        about.setText(p.raw.optString("description", ""));
        info.addView(about, lp(-1, -2, 0, 14, 0, 0));
        LinearLayout buttons = new LinearLayout(this);
        info.addView(buttons, lp(-1, -2, 0, 22, 0, 0));
        final LinearLayout episodes = new LinearLayout(this);
        episodes.setOrientation(LinearLayout.VERTICAL);
        col.addView(episodes, lp(-1, -2, 0, 0, 0, 0));
        TextView wait = Ui.text(this, 12, Ui.regular, FAINT);
        wait.setText(R.string.play_loading);
        episodes.addView(wait);
        push(page);
        final Context app = getApplicationContext();
        net.execute(() -> {
            Stremio.Meta m = Stremio.meta(Stremio.installed(app), p.type, p.id);
            main.post(() -> {
                if (isDestroyed()) return;
                episodes.removeAllViews();
                String title = m != null ? m.name : p.name;
                if (m != null) {
                    name.setText(m.name);
                    List<String> bits = new ArrayList<>();
                    for (String s : new String[]{m.year, m.runtime, m.genres, m.rating.isEmpty() ? "" : "IMDb " + m.rating}) if (!s.isEmpty()) bits.add(s);
                    line.setText(TextUtils.join("   ·   ", bits));
                    if (!m.description.isEmpty()) about.setText(m.description);
                    if (!m.background.isEmpty()) art.into(back, m.background, Ui.dp(640));
                    if (!m.poster.isEmpty() && p.poster.isEmpty()) art.into(pi, m.poster, Ui.dp(180));
                }
                String poster = m != null && !m.poster.isEmpty() ? m.poster : p.poster;
                boolean hasEpisodes = m != null && !m.videos.isEmpty() && !p.type.equals("movie");
                View first = null;
                if (!hasEpisodes) {
                    first = button(getString(R.string.play_watch_now), true, () -> sources(p.type, p.id, title, poster));
                    buttons.addView(first);
                }
                // Stremio and Nuvio on this TV: the same title there, for torrents and their own players
                if (has("com.stremio.one") || handles("stremio:///detail/" + p.type + "/" + p.id)) {
                    View b = button(getString(R.string.play_open_stremio), false, () -> openUri("stremio:///detail/" + p.type + "/" + p.id));
                    buttons.addView(b);
                    if (first == null) first = b;
                }
                final String nuvio = packageLike("nuvio");
                if (nuvio != null) {
                    View b = button(getString(R.string.play_open_nuvio), false, () -> launchPackage(nuvio));
                    buttons.addView(b);
                    if (first == null) first = b;
                }
                if (hasEpisodes) seasons(episodes, m, title, poster);
                if (first != null) first.requestFocus();
                else if (episodes.getChildCount() > 0) {
                    View f = firstFocusable(episodes);
                    if (f != null) f.requestFocus();
                }
            });
        });
    }

    /** Seasons as a row of buttons; the season chosen lists its episodes below. */
    private void seasons(LinearLayout into, Stremio.Meta m, String title, String poster) {
        List<Integer> seasons = m.seasons();
        HorizontalScrollView hs = new HorizontalScrollView(this);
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

    private void sources(String type, String id, String title, String poster) {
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
                    final List<Stremio.Stream> streams = got;
                    main.post(() -> {
                        if (isDestroyed()) return;
                        boolean firstOnes = list.getChildCount() == 0;
                        for (Stremio.Stream s : streams) {
                            String tag = s.torrent() ? "TORRENT" : !s.ytId.isEmpty() ? "YOUTUBE" : !s.externalUrl.isEmpty() ? "WEB" : "";
                            String head = s.name.replace('\n', ' ') + (tag.isEmpty() ? "" : "   ·   " + tag);
                            list.addView(listRow(head, s.title + (s.addon.equals(s.name) ? "" : "\n" + s.addon), "", () -> playStream(s, title, poster)));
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

    private void playStream(Stremio.Stream s, String title, String poster) {
        if (!s.url.isEmpty()) {
            List<PlayVideo.Item> one = new ArrayList<>();
            one.add(new PlayVideo.Item(title, s.url, "", s.addon, false, s.headers));
            play(one, 0);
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
            new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle(R.string.play_torrent_title)
                    .setMessage(R.string.play_torrent_body)
                    .setItems(items.toArray(new String[0]), (d, w) -> acts.get(w).run())
                    .setNegativeButton(R.string.play_cancel, null)
                    .show();
        }
    }

    private void play(List<PlayVideo.Item> items, int at) {
        play(this, items, at);
    }

    /** Plays {@code items[at]} the way Add-ons → Player says: here, in another app, or asked each time. Home uses it too. */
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
        // made as the player reaches each one: a list of 100,000 channels costs nothing up front
        return new java.util.AbstractList<PlayVideo.Item>() {
            @Override
            public PlayVideo.Item get(int i) {
                M3u.Channel ch = chans.get(i);
                return new PlayVideo.Item(ch.name, M3u.resolve(lists, ch.url), ch.logo, ch.group, true, ch.headers);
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
        List<M3u.Playlist> lists = M3u.lists(app);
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
        col.addView(listRow(getString(R.string.play_vesper_import), getString(R.string.play_vesper_import_sub), "", this::askVesper), lp(-1, -2, 0, 0, 0, 12));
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

    private void fillAddons(LinearLayout into) {
        into.removeAllViews();
        final Context app = getApplicationContext();
        List<Stremio.Addon> list = Stremio.installed(app);
        boolean cinemeta = false;
        for (Stremio.Addon a : list) {
            if (a.url.equals(Stremio.CINEMETA)) cinemeta = true;
            String sub = (a.needsSetup ? getString(R.string.play_needs_setup) + "\n" : "")
                    + (a.description.isEmpty() ? "" : a.description + "\n") + a.gives();
            into.addView(listRow(a.name + (a.version.isEmpty() ? "" : "   v" + a.version), sub, a.logo, () -> {
                String[] items = {getString(R.string.play_move_up), getString(R.string.play_update), getString(R.string.play_remove)};
                new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                        .setTitle(a.name)
                        .setItems(items, (d, w) -> {
                            if (w == 0) {
                                Stremio.raise(app, a.url);
                                fillAddons(into);
                            } else if (w == 1) {
                                installAddon(a.url, () -> fillAddons(into));
                            } else {
                                Stremio.remove(app, a.url);
                                HomeFeeds.forget(HomeFeeds.MOVIES);
                                toast(getString(R.string.play_removed));
                                fillAddons(into);
                            }
                        })
                        .setNegativeButton(R.string.play_cancel, null)
                        .show();
            }));
        }
        if (!cinemeta) {
            into.addView(listRow(getString(R.string.play_suggested), getString(R.string.play_cinemeta), "",
                    () -> installAddon(Stremio.CINEMETA, () -> fillAddons(into))));
        }
    }

    private void fillLists(LinearLayout into) {
        into.removeAllViews();
        final Context app = getApplicationContext();
        for (M3u.Playlist p : M3u.lists(app)) {
            into.addView(listRow(p.name, p.where(), "", () -> {
                String[] items = {getString(R.string.play_update), getString(R.string.play_remove)};
                new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                        .setTitle(p.name)
                        .setItems(items, (d, w) -> {
                            if (w == 0) {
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
                                    main.post(() -> toast(why == null ? getString(R.string.play_updated) : getString(R.string.play_add_failed, why)));
                                });
                            } else {
                                M3u.remove(app, p.id);
                                HomeFeeds.forget();
                                toast(getString(R.string.play_removed));
                                fillLists(into);
                            }
                        })
                        .setNegativeButton(R.string.play_cancel, null)
                        .show();
            }));
        }
    }

    /** The address typed with the TV's keyboard: an add-on ({@code addon}) or an M3U list. */
    private void askUrl(boolean addon) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(20), Ui.dp(8), Ui.dp(20), 0);
        EditText url = new EditText(this);
        url.setHint(addon ? "https://…/manifest.json" : "http://…/lista.m3u");
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        url.setSingleLine(true);
        box.addView(url);
        EditText name = new EditText(this);
        if (!addon) {
            name.setHint(R.string.play_name_hint);
            name.setSingleLine(true);
            box.addView(name);
        }
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(addon ? R.string.play_add_addon : R.string.play_add_m3u)
                .setView(box)
                .setPositiveButton(R.string.play_add, (d, w) -> {
                    String u = url.getText().toString().trim();
                    if (u.isEmpty()) return;
                    if (addon) installAddon(u, this::refreshSection);
                    else addList(u, name.getText().toString(), this::refreshSection);
                })
                .setNegativeButton(R.string.play_cancel, null)
                .show();
        url.requestFocus();
    }

    /** A Vesper account's email and password, typed with the TV's keyboard (or sent from the phone). */
    private void askVesper() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(20), Ui.dp(8), Ui.dp(20), 0);
        TextView why = new TextView(this);
        why.setText(R.string.play_vesper_body);
        why.setPadding(0, 0, 0, Ui.dp(8));
        box.addView(why);
        EditText email = new EditText(this);
        email.setHint(R.string.play_vesper_email);
        email.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        email.setSingleLine(true);
        box.addView(email);
        EditText pass = new EditText(this);
        pass.setHint(R.string.play_xtream_pass);
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pass.setSingleLine(true);
        box.addView(pass);
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(R.string.play_vesper_import)
                .setView(box)
                .setPositiveButton(R.string.play_vesper_go, (d, w) -> importVesper(email.getText().toString(), pass.getText().toString()))
                .setNeutralButton(R.string.play_from_phone, (d, w) -> openPhone())
                .setNegativeButton(R.string.play_cancel, null)
                .show();
        email.requestFocus();
    }

    /** Signs in to Vesper, then (asking which profile when there are several) adds its lists and add-ons here. */
    private void importVesper(String email, String pass) {
        if (email.trim().isEmpty() || pass.isEmpty()) return;
        toast(getString(R.string.play_vesper_signing_in));
        final Context app = getApplicationContext();
        net.execute(() -> {
            VesperAccount.Copy copy = null;
            String err = null;
            try {
                copy = VesperAccount.fetch(email, pass);
            } catch (IOException | RuntimeException e) {
                err = PlayNet.clean(e.getMessage());
            }
            final VesperAccount.Copy got = copy;
            final String why = err;
            main.post(() -> {
                if (isDestroyed()) return;
                if (got == null) {
                    toast(getString(R.string.play_vesper_failed, why));
                    return;
                }
                final List<VesperAccount.Profile> withAddons = new ArrayList<>();
                for (VesperAccount.Profile p : got.profiles) if (!p.addons.isEmpty()) withAddons.add(p);
                if (withAddons.size() > 1) {
                    String[] names = new String[withAddons.size()];
                    for (int i = 0; i < names.length; i++) names[i] = withAddons.get(i).name + "   ·   " + getString(R.string.play_n_addons, withAddons.get(i).addons.size());
                    new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                            .setTitle(R.string.play_vesper_which)
                            .setItems(names, (d, w) -> bringIn(got, withAddons.get(w)))
                            .setNegativeButton(R.string.play_cancel, null)
                            .show();
                } else {
                    bringIn(got, withAddons.isEmpty() ? null : withAddons.get(0));
                }
            });
        });
    }

    private void bringIn(VesperAccount.Copy copy, VesperAccount.Profile profile) {
        toast(getString(R.string.play_adding));
        final Context app = getApplicationContext();
        net.execute(() -> {
            VesperAccount.Result r = VesperAccount.bringIn(app, copy, profile);
            main.post(() -> {
                if (isDestroyed()) return;
                new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                        .setTitle(R.string.play_vesper_done)
                        .setMessage(getString(R.string.play_vesper_result, r.addons, r.lists, r.skipped, r.failed))
                        .setPositiveButton(android.R.string.ok, null)
                        .show();
                refreshSection();
            });
        });
    }

    /** An Xtream Codes account: server, user and password, typed with the TV's keyboard. */
    private void askXtream() {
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
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(R.string.play_add_xtream)
                .setView(box)
                .setPositiveButton(R.string.play_add, (d, w) -> addXtream(server.getText().toString(), user.getText().toString(),
                        pass.getText().toString(), name.getText().toString()))
                .setNegativeButton(R.string.play_cancel, null)
                .show();
        server.requestFocus();
    }

    private void addXtream(String server, String user, String pass, String name) {
        if (server.trim().isEmpty() || user.trim().isEmpty() || pass.isEmpty()) return;
        toast(getString(R.string.play_adding));
        final Context app = getApplicationContext();
        net.execute(() -> {
            String ok = null, err = null;
            try {
                M3u.Playlist p = M3u.addXtream(app, server, user, pass, name);
                ok = p.name;
                Prefs.of(app).edit().putString(LAST_LIST, p.id).apply();
                HomeFeeds.forget();
            } catch (IOException | RuntimeException e) {
                err = PlayNet.clean(e.getMessage());
            }
            final String n = ok, why = err;
            main.post(() -> {
                if (isDestroyed()) return;
                toast(n != null ? getString(R.string.play_added, n) : getString(R.string.play_add_failed, why));
                if (n != null) refreshSection();
            });
        });
    }

    private void refreshSection() {
        if (stack.isEmpty() && section >= 0) show(section);
    }

    private void installAddon(String url, Runnable then) {
        toast(getString(R.string.play_adding));
        final Context app = getApplicationContext();
        net.execute(() -> {
            String ok = null, err = null;
            try {
                ok = Stremio.install(app, url).name;
                HomeFeeds.forget(HomeFeeds.MOVIES);
            } catch (IOException | RuntimeException e) {
                err = PlayNet.clean(e.getMessage());
            }
            final String name = ok, why = err;
            main.post(() -> {
                if (isDestroyed()) return;
                toast(name != null ? getString(R.string.play_added, name) : getString(R.string.play_add_failed, why));
                if (name != null && then != null) then.run();
            });
        });
    }

    private void addList(String url, String name, Runnable then) {
        toast(getString(R.string.play_adding));
        final Context app = getApplicationContext();
        net.execute(() -> {
            String ok = null, err = null;
            try {
                M3u.Playlist p = M3u.add(app, url, name);
                ok = p.name;
                Prefs.of(app).edit().putString(LAST_LIST, p.id).apply();
                HomeFeeds.forget();
            } catch (IOException | RuntimeException e) {
                err = PlayNet.clean(e.getMessage());
            }
            final String n = ok, why = err;
            main.post(() -> {
                if (isDestroyed()) return;
                toast(n != null ? getString(R.string.play_added, n) : getString(R.string.play_add_failed, why));
                if (n != null && then != null) then.run();
            });
        });
    }

    /** A QR code: the phone's page takes an add-on's or a list's address and sends it here. */
    private void openPhone() {
        stopPhone();
        drop = new Drop(this, new Drop.Quiet() {
            @Override
            public void onVesper(String email, String pass) {
                if (phoneDialog != null) phoneDialog.dismiss();
                importVesper(email, pass);
            }

            @Override
            public void onXtream(String server, String user, String pass, String name) {
                if (phoneDialog != null) phoneDialog.dismiss();
                addXtream(server, user, pass, name);
            }

            @Override
            public void onLink(String kind, String url, String name) {
                if (phoneDialog != null) phoneDialog.dismiss();
                if ("m3u".equals(kind)) addList(url, name, PlayHub.this::refreshSection);
                else installAddon(url, PlayHub.this::refreshSection);
            }
        });
        drop.only("/link");
        String url = drop.start();
        LinearLayout box = new LinearLayout(this);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(Ui.dp(24), Ui.dp(20), Ui.dp(24), Ui.dp(12));
        Qr qr = url != null ? Qr.tryEncode(url + "/link") : null;
        if (qr != null) box.addView(new SettingsPanel.Code(this, qr), new LinearLayout.LayoutParams(Ui.dp(180), Ui.dp(180)));
        TextView t = Ui.text(this, 13, Ui.regular, INK);
        t.setSingleLine(false);
        t.setText(url != null ? getString(R.string.play_phone_body) + "\n\n" + url + "/link" : getString(R.string.play_no_network));
        box.addView(t, lp(0, -2, 20, 0, 0, 0));
        ((LinearLayout.LayoutParams) t.getLayoutParams()).weight = 1f;
        phoneDialog = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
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

    private boolean has(String pkg) {
        try {
            getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private boolean handles(String uri) {
        List<ResolveInfo> r = getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_VIEW, Uri.parse(uri)), 0);
        return r != null && !r.isEmpty();
    }

    /** The first app installed whose package name holds {@code word} and that can be opened; null if none. */
    private String packageLike(String word) {
        PackageManager pm = getPackageManager();
        for (android.content.pm.ApplicationInfo ai : pm.getInstalledApplications(0)) {
            if (!ai.packageName.toLowerCase(java.util.Locale.ROOT).contains(word)) continue;
            if (pm.getLeanbackLaunchIntentForPackage(ai.packageName) != null || pm.getLaunchIntentForPackage(ai.packageName) != null) return ai.packageName;
        }
        return null;
    }

    private void launchPackage(String pkg) {
        PackageManager pm = getPackageManager();
        Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
        if (i == null) i = pm.getLaunchIntentForPackage(pkg);
        if (i == null) {
            toast(getString(R.string.play_no_app));
            return;
        }
        startActivity(i);
    }

    private void openUri(String uri) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (ActivityNotFoundException | SecurityException e) {
            toast(getString(R.string.play_no_app));
        }
    }

    // ---- small parts -------------------------------------------------------------------------

    private String typeName(String type) {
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

    private ScrollView scroller() {
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setFillViewport(true);
        sv.setClipChildren(false);
        return sv;
    }

    private LinearLayout column(ScrollView sv) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(40), Ui.dp(36), Ui.dp(40), Ui.dp(60));
        col.setClipChildren(false);
        sv.addView(col, new FrameLayout.LayoutParams(-1, -2));
        return col;
    }

    private void heading(LinearLayout col, String title, String sub) {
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

    private void section(LinearLayout col, String title) {
        TextView t = Ui.caps(this, 8.5f, SOFT, 0.2f);
        t.setText(title.toUpperCase(java.util.Locale.getDefault()));
        col.addView(t, lp(-1, -2, 4, 30, 0, 12));
    }

    private void empty(LinearLayout col, String title, String body, String action, Runnable go) {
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
    private TextView button(String text, boolean strong, Runnable click) {
        TextView b = Ui.text(this, 13, Ui.bold, INK);
        b.setText(text);
        b.setGravity(Gravity.CENTER);
        b.setPadding(Ui.dp(20), Ui.dp(11), Ui.dp(20), Ui.dp(11));
        final int rest = strong ? Ui.withAlpha(ACCENT, 0x55) : 0x24FFFFFF;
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
    private View listRow(String title, String sub, String image, Runnable click) {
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

    /** Focus lights {@code v} on glass; OK runs {@code click}. */
    private void focusable(View v, Runnable click) {
        v.setFocusable(true);
        v.setClickable(true);
        v.setBackground(pill(Color.TRANSPARENT, 12));
        v.setOnClickListener(x -> click.run());
        v.setOnFocusChangeListener((x, has) -> x.setBackground(pill(has ? 0x33FFFFFF : Color.TRANSPARENT, 12)));
    }

    private static GradientDrawable pill(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(Ui.dpf(radiusDp));
        return g;
    }

    private static View.OnFocusChangeListener chainFocus(View.OnFocusChangeListener a, View.OnFocusChangeListener b) {
        return (v, has) -> {
            if (a != null) a.onFocusChange(v, has);
            b.onFocusChange(v, has);
        };
    }

    private static boolean isInside(View v, View parent) {
        for (View x = v; x != null; x = x.getParent() instanceof View ? (View) x.getParent() : null) if (x == parent) return true;
        return false;
    }

    private static View firstFocusable(View v) {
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

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private static FrameLayout.LayoutParams match() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    /** Layout params in px (-1 / -2 for match / wrap) with margins in dp. */
    private static LinearLayout.LayoutParams lp(int w, int h, int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(w, h);
        l.setMargins(Ui.dp(left), Ui.dp(top), Ui.dp(right), Ui.dp(bottom));
        return l;
    }
}
