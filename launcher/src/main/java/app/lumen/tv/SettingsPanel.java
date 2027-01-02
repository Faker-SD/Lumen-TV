package app.lumen.tv;

import android.app.Activity;
import android.content.Intent;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.List;
import java.util.Scanner;

/**
 * Aura's settings on the same frosted veil as Control Center: the title set large on the left, a
 * list of choices on the right where OK cycles each value. Hidden apps open as a second page in
 * the same list; Back steps out of it, then closes.
 */
final class SettingsPanel {
    interface Host {
        Backdrop backdrop();

        List<AppRepo.App> apps();

        void applied(String what);

        /** Light mode about to go off on a small TV: a word of warning first; {@code turnOff} if they go ahead. */
        void warnLightOff(Runnable turnOff);

        void open(Intent intent, View from);

        /** Movies and Live TV's hub: its dialogs (add a list, the phone's code, the add-ons) open from here. */
        PlayHub hub();

        boolean type(String text);

        void hud(int icon, String text);

        /** Who's watching, in place of Settings. */
        void whoIsWatching();
    }

    final FrameLayout panel;
    final GlassFrame veil;
    private final Activity act;
    /** The request code for the beat glow's sound permission, answered in HomeActivity. */
    static final int BEAT_ASK = 42;
    private final Host host;
    private final LinearLayout head, rows;
    private final ScrollView scroll;
    private final TextView title, note, help;
    private final EditText city;
    /** The page on show: "" for the main list, else "apps", "widgets", "wallpaper", "drop" or "updates". */
    private String page = "";
    private boolean confirmClear;
    /** The photo whose removal waits for a second OK. */
    private String confirmPhoto;
    /** The profile whose removal waits for a second OK. */
    private String confirmProfile;
    /** Remove Aura waits for a second OK. */
    private boolean confirmRemove;
    /** "Checking…" while Block ads confirms the filter works; null otherwise. */
    private String shieldNote;
    /** What the text field is for: "city", "dns", "profile" or "tmdb". */
    private String inputFor = "city";
    /** Speeds measured by Find the fastest, by hostname; -1 when unreachable. */
    private final java.util.Map<String, Long> probed = new java.util.HashMap<>();
    private final java.util.Set<String> blocksAds = new java.util.HashSet<>();
    private boolean probing;
    private Updater.Release release;
    private String updateState = "", updateNote = "";
    // set up on this TV: the last connection's result, and how far setup got
    private String adbState = "", setupNote = "";
    private boolean setupRunning, confirmAdbOff;
    // remote buttons: waiting for a press; the button pressed, waiting for its app; a removal waiting for a second OK
    private boolean teachingKey;
    private int[] newKey;
    private String confirmKey;
    private Drop drop;
    private View dropCard;
    private TextView dropTitle, dropSub;
    private HomeActivity.Meter dropMeter;
    private LinearLayout dropThumbs;
    /** The Photos page's thumbnails while it's open, the forty last shown: one let go leaves its row's picture too. */
    private final java.util.LinkedHashMap<String, android.graphics.Bitmap> thumbs = new java.util.LinkedHashMap<String, android.graphics.Bitmap>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(java.util.Map.Entry<String, android.graphics.Bitmap> eldest) {
            if (size() <= THUMBS_KEPT) return false;
            View row = SettingsPanel.this.rows.findViewWithTag("p:" + eldest.getKey());
            View iv = row != null ? row.findViewWithTag("thumb") : null;
            if (iv instanceof android.widget.ImageView) ((android.widget.ImageView) iv).setImageDrawable(null);
            return true;
        }
    };
    private static final int THUMBS_KEPT = 40;

    SettingsPanel(Activity a, Host h) {
        act = a;
        host = h;
        panel = HomeActivity.flat(a);
        veil = new GlassFrame(a, h.backdrop(), 0, 0.5f);
        veil.edgeLight = false;
        panel.addView(veil, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // the whole screen dark under the list, so what was open behind (Movies' spotlight, a page) doesn't show
        // through around it (the owner, 2026-12-21: Movies showed behind Settings, odd)
        View shade = new View(a);
        shade.setBackgroundColor(0xF00A0B0F);
        panel.addView(shade, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        head = new LinearLayout(a) {
            @Override
            public boolean hasOverlappingRendering() {
                return false;
            }
        };
        head.setOrientation(LinearLayout.VERTICAL);
        // the large icon over the title: the row in focus on the main page, the page's own beyond it
        hero = new FrameLayout(a);
        heroBg = new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0, 0});
        heroBg.setCornerRadius(Ui.dpf(18));
        hero.setBackground(heroBg);
        heroGlyph = new android.widget.ImageView(a);
        heroGlyph.setColorFilter(0xFFFFFFFF);
        hero.addView(heroGlyph, new FrameLayout.LayoutParams(Ui.dp(34), Ui.dp(34), Gravity.CENTER));
        LinearLayout.LayoutParams hel = new LinearLayout.LayoutParams(Ui.dp(68), Ui.dp(68));
        hel.bottomMargin = Ui.dp(20);
        head.addView(hero, hel);
        // in the icon's place, for the rows that change how something looks: a small picture of it as it will be
        // (the owner, 2026-12-21)
        preview = new FrameLayout(a);
        preview.setVisibility(View.GONE);
        LinearLayout.LayoutParams pvl = new LinearLayout.LayoutParams(Ui.dp(300), Ui.dp(169));
        pvl.bottomMargin = Ui.dp(18);
        head.addView(preview, 0, pvl);
        TextView kicker = Ui.caps(a, 8, 0x99FFFFFF, 0.3f);
        kicker.setText("LUMEN");
        head.addView(kicker);
        title = Ui.text(a, 52, Ui.heavy, 0xFFFFFFFF);
        title.setIncludeFontPadding(true);
        title.setLetterSpacing(-0.04f);
        head.addView(title, lp(0, 4));
        note = Ui.text(a, 12.5f, Ui.regular, 0xA6FFFFFF);
        note.setSingleLine(false);
        // German runs long: a fifth line, and an ellipsis rather than a sentence cut mid-word
        note.setMaxLines(5);
        note.setEllipsize(android.text.TextUtils.TruncateAt.END);
        note.setMaxWidth(Ui.dp(280));
        note.setLineSpacing(Ui.dpf(3), 1f);
        head.addView(note, lp(0, 12));
        // what the row in focus does, in a sentence: tvOS Settings' way of explaining itself
        help = Ui.text(a, 14, Ui.medium, 0xF2FFFFFF);
        help.setSingleLine(false);
        help.setMaxLines(5);
        help.setEllipsize(TextUtils.TruncateAt.END);
        help.setMaxWidth(Ui.dp(280));
        help.setLineSpacing(Ui.dpf(4), 1f);
        help.setMinLines(4);
        head.addView(help, lp(0, 26));
        // the list at the left, close to the edge, and the picture of what it changes at the right, as Live TV's and
        // Movies' settings: no large "Settings" (the owner, 2026-12-21)
        kicker.setVisibility(View.GONE);
        title.setVisibility(View.GONE);
        note.setVisibility(View.GONE);
        FrameLayout.LayoutParams hl = new FrameLayout.LayoutParams(Ui.dp(300), ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.END | Gravity.CENTER_VERTICAL);
        hl.rightMargin = Ui.dp(70);
        panel.addView(head, hl);

        LinearLayout right = new LinearLayout(a);
        rightCol = right;
        right.setOrientation(LinearLayout.VERTICAL);
        city = new EditText(a);
        city.setSingleLine(true);
        city.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        city.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        city.setHint(act.getString(R.string.type_a_city_then_ok));
        city.setTextColor(0xFFFFFFFF);
        city.setHintTextColor(0x66FFFFFF);
        city.setTextSize(13);
        city.setTypeface(Ui.medium);
        city.setPadding(Ui.dp(14), Ui.dp(8), Ui.dp(14), Ui.dp(8));
        android.graphics.drawable.GradientDrawable field = new android.graphics.drawable.GradientDrawable();
        field.setColor(0x1FFFFFFF);
        field.setCornerRadius(Ui.dpf(14));
        field.setStroke(Math.max(1, Ui.hair()), 0x40FFFFFF);
        city.setBackground(field);
        city.setVisibility(View.GONE);
        city.setOnEditorActionListener((v, id, e) -> {
            // the same field takes a city for the weather or a hostname for Block ads
            if ("dns".equals(inputFor)) setCustomDns(city.getText().toString().trim());
            else if ("profile".equals(inputFor)) addProfile(city.getText().toString().trim());
            else if (inputFor != null && inputFor.startsWith("rename:")) renameProfile(inputFor.substring(7), city.getText().toString().trim());
            else if ("tmdb".equals(inputFor)) setTmdbKey(city.getText().toString().trim());
            else if ("pin".equals(inputFor)) setPin(city.getText().toString().trim());
            else if ("find".equals(inputFor)) {
                // the keyboard's search key: down to what was found
                hideKeyboard();
                focusFirst();
            }
            else findCity(city.getText().toString().trim());
            return true;
        });
        city.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(android.text.Editable e) {
                if (!page.equals("find") || !"find".equals(inputFor) || findText.contentEquals(e)) return;
                findText = e.toString();
                fillFound();
            }
        });
        right.addView(city, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(40)));
        // rows fade in and out by themselves at the list's top and bottom edges: Android's own
        // fading edge, with rows allowed past the padding, drew a hard line and sliced the row there
        scroll = new ScrollView(a) {
            @Override
            protected int computeScrollDeltaToGetChildRectOnScreen(android.graphics.Rect r) {
                // a focused row is always brought clear of the faded edge
                android.graphics.Rect m = new android.graphics.Rect(r);
                m.top -= Ui.dp(EDGE);
                m.bottom += Ui.dp(EDGE);
                return super.computeScrollDeltaToGetChildRectOnScreen(m);
            }

            @Override
            protected void onScrollChanged(int l, int t, int oldl, int oldt) {
                super.onScrollChanged(l, t, oldl, oldt);
                fadeEdges();
                wantThumbs();
            }
        };
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setVerticalFadingEdgeEnabled(false);
        scroll.setClipToPadding(false);
        // room on every side for a focused row to grow into, so it's never clipped
        scroll.setPadding(Ui.dp(14), Ui.dp(8), Ui.dp(14), Ui.dp(8));
        scroll.setClipChildren(false);
        rows = new LinearLayout(a) {
            @Override
            public boolean hasOverlappingRendering() {
                return false;
            }
        };
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setClipChildren(false);
        // rows come, go and hide as pages build, and each time the list is laid out again
        rows.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            regroup();
            fadeEdges();
            wantThumbs();
        });
        scroll.addView(rows, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        right.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        // tall enough that the whole main list fits without scrolling: no row is ever cut at an edge
        // 13 rows of 35 dp with 4 dp between, and room to grow, inside a 540 dp-tall TV screen
        FrameLayout.LayoutParams rl = new FrameLayout.LayoutParams(Ui.dp(440), Ui.dp(532), Gravity.START | Gravity.CENTER_VERTICAL);
        rl.leftMargin = Ui.dp(36);
        panel.addView(right, rl);
        panel.setVisibility(View.GONE);
    }

    /** Fills and submits the panel's text field if it's currently open. */
    boolean typeIntoField(String text) {
        if (!isOpen() || city.getVisibility() != View.VISIBLE || text == null || text.isEmpty()) return false;
        city.setText(text);
        city.setSelection(city.length());
        city.onEditorAction(EditorInfo.IME_ACTION_SEARCH);
        return true;
    }

    private boolean open;
    private String builtPage = "";
    private View rightCol;
    /** Live TV's and Movies' settings, the whole screen as Vesper's; which of the two it is. */
    private WideSettings wide;
    private String wideFor;

    // ---- the magnifier: any setting by words near its name (the owner, 2026-12-25) ----------------------

    /** A setting there is: the page it's on, the part of Live TV's or Movies' ("" none), and its row. */
    private static final class Found {
        final String page, part, section, tag, name, sub;

        Found(String page, String part, String section, String tag, String name, String sub) {
            this.page = page;
            this.part = part;
            this.section = section;
            this.tag = tag;
            this.name = name;
            this.sub = sub;
        }
    }

    /** While the pages are being read for the search: rows go here in place of the screen. */
    private List<Found> reading;
    private String readingSection = "", findText = "", foundPage;
    private int foundAt;
    private List<Found> allFound = new java.util.ArrayList<>();
    private List<Loose.Entry> findIn = new java.util.ArrayList<>();
    private static final java.util.Map<String, Integer> PAGE_NAMES = new java.util.HashMap<>();

    static {
        PAGE_NAMES.put("", R.string.settings);
        PAGE_NAMES.put("more", R.string.set_general);
        PAGE_NAMES.put("home", R.string.set_all_apps);
        PAGE_NAMES.put("sports", R.string.home_tab_sports);
        PAGE_NAMES.put("lights", R.string.lt_title);
        PAGE_NAMES.put("wallpaper", R.string.wallpaper);
        PAGE_NAMES.put("widgets", R.string.widgets);
        PAGE_NAMES.put("keys", R.string.remote_buttons);
        PAGE_NAMES.put("shield", R.string.block_ads);
        PAGE_NAMES.put("picks", R.string.tonights_pick);
        PAGE_NAMES.put("tv", R.string.set_up_on_this_tv);
        PAGE_NAMES.put("live", R.string.play_live);
        PAGE_NAMES.put("movies", R.string.home_tab_movies);
        PAGE_NAMES.put("live:sources", R.string.ws_sources);
        PAGE_NAMES.put("live:channels", R.string.ws_channels);
        PAGE_NAMES.put("live:guide", R.string.ws_guide);
        PAGE_NAMES.put("movies:iptv", R.string.ws_iptv);
        PAGE_NAMES.put("movies:look", R.string.ws_look);
        PAGE_NAMES.put("movies:addons", R.string.play_addons);
        PAGE_NAMES.put("movies:media", R.string.ws_media);
        PAGE_NAMES.put("movies:services", R.string.ws_services);
        PAGE_NAMES.put("movies:player", R.string.ws_player);
        PAGE_NAMES.put("movies:general", R.string.ws_system);
    }

    /** "Movies › Player". */
    private String whereIs(Found f) {
        String p = act.getString(PAGE_NAMES.get(f.page));
        return f.part.isEmpty() ? p : p + " › " + act.getString(PAGE_NAMES.get(f.page + ":" + f.part));
    }

    private void openFind() {
        readAll();
        foundPage = null;
        findText = "";
        showFind();
        slidePage(false);
        city.requestFocus();
        keyboardFor(city);
    }

    private void showFind() {
        inputFor = "find";
        city.setHint(act.getString(R.string.find_setting_hint));
        city.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        city.setText(findText);
        city.setSelection(city.length());
        city.setVisibility(View.VISIBLE);
        page = "find";
        build();
    }

    /**
     * Every setting there is now, read off the pages themselves as they'd be drawn: a setting added to a page is
     * found with nothing more to write, and one this TV or this profile hasn't is not offered.
     */
    private void readAll() {
        List<Found> all = new java.util.ArrayList<>();
        String was = page;
        reading = all;
        try {
            for (String p : new String[]{"", "more", "home", "sports", "lights", "wallpaper", "widgets", "keys", "shield", "picks", "tv", "live", "movies"}) {
                // only a page this profile can get to
                boolean there = p.isEmpty();
                for (Found f : all) there |= f.tag.equals(p);
                if (!there) continue;
                page = p;
                readingSection = "";
                try {
                    build();
                } catch (RuntimeException e) {
                    Trouble.caught("settings search " + p, e);
                }
                if (!p.equals("live") && !p.equals("movies")) continue;
                for (String key : new java.util.TreeSet<>(PAGE_NAMES.keySet())) {
                    if (!key.startsWith(p + ":")) continue;
                    final String in = p, part = key.substring(p.length() + 1);
                    WideSettings w = new WideSettings(act, "", this::fillWide);
                    w.reader = (section, tag, name, sub) -> all.add(new Found(in, part, section, tag, name, sub));
                    w.read(part);
                }
            }
        } finally {
            reading = null;
            page = was;
        }
        allFound = all;
        findIn = entries(all, new java.util.HashMap<>());
        // each one's name in English and in Spanish too, whichever the TV speaks: read off the main thread
        final java.util.Set<String> names = new java.util.HashSet<>();
        for (Found f : all) {
            names.add(f.name);
            names.add(f.section);
        }
        final android.content.Context app = act.getApplicationContext(), here = act;
        new SafeThread(() -> {
            final java.util.Map<String, String> also = inOtherWords(app, here, names);
            act.runOnUiThread(() -> {
                if (allFound != all) return;
                findIn = entries(all, also);
                if (isOpen() && page.equals("find") && !findText.isEmpty()) fillFound();
            });
        }, "settings words").start();
    }

    private List<Loose.Entry> entries(List<Found> all, java.util.Map<String, String> also) {
        List<Loose.Entry> out = new java.util.ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            Found f = all.get(i);
            String more = also.get(f.name), sec = also.get(f.section);
            out.add(new Loose.Entry(String.valueOf(i), f.name + (more == null ? "" : " " + more),
                    f.section + " " + (sec == null ? "" : sec + " ") + whereIs(f) + " " + f.sub));
        }
        return out;
    }

    /** Lumen's texts among {@code names}, each with the same text in English and in Spanish. */
    private static java.util.Map<String, String> inOtherWords(android.content.Context app, android.content.Context here, java.util.Set<String> names) {
        java.util.Map<String, String> out = new java.util.HashMap<>();
        android.content.res.Resources[] langs = new android.content.res.Resources[2];
        String[] codes = {"en", "es"};
        for (int i = 0; i < 2; i++) {
            android.content.res.Configuration c = new android.content.res.Configuration(app.getResources().getConfiguration());
            c.setLocale(new java.util.Locale(codes[i]));
            langs[i] = app.createConfigurationContext(c).getResources();
        }
        for (java.lang.reflect.Field f : R.string.class.getFields()) {
            try {
                int id = f.getInt(null);
                String now = here.getString(id);
                if (!names.contains(now)) continue;
                String had = out.get(now);
                out.put(now, (had == null ? "" : had + " ") + langs[0].getString(id) + " " + langs[1].getString(id));
            } catch (IllegalAccessException | RuntimeException ignored) {
                // a text with no such name here: found by the TV's own language alone
            }
        }
        return out;
    }

    /** What comes nearest to the words typed, the nearest first, each saying where it is. */
    private void fillFound() {
        rows.removeAllViews();
        scroll.scrollTo(0, 0);
        List<String> hits = Loose.find(findIn, findText, 12);
        if (hits.isEmpty()) {
            section(act.getString(findText.trim().isEmpty() ? R.string.find_setting_how : R.string.find_setting_none));
            return;
        }
        java.util.Set<String> said = new java.util.HashSet<>();
        for (String h : hits) {
            final int at = Integer.parseInt(h);
            final Found f = allFound.get(at);
            // the same row on two pages is two places; twice on one page is one
            if (!said.add(f.page + "|" + f.part + "|" + f.name)) continue;
            Integer id = HELP.get(f.tag);
            rowHelp.put("find:" + at, !f.sub.isEmpty() ? f.sub : id == null ? "" : act.getString(id));
            add(f.name, whereIs(f), "find:" + at, () -> openFound(at));
        }
    }

    /** The page a setting lives on, with it in focus; Back returns to the search. */
    private void openFound(int at) {
        final Found f = allFound.get(at);
        hideKeyboard();
        city.setVisibility(View.GONE);
        foundPage = f.page;
        foundAt = at;
        go(f.page);
        if (f.part.isEmpty()) {
            focusTag(f.tag);
            return;
        }
        openPart(f.part);
        wide.view.post(() -> {
            if (wide != null) wide.focusOn(f.tag);
        });
    }

    /** One part of Live TV's or Movies' settings, in the list's place at the left, the preview still beside it. */
    private void openPart(String id) {
        hideWide();
        wideFor = page + ":" + id;
        wide = new WideSettings(act, "", this::fillWide);
        wide.plain();
        rightCol.setVisibility(View.INVISIBLE);
        FrameLayout.LayoutParams l = new FrameLayout.LayoutParams(Ui.dp(520), Ui.dp(532), Gravity.START | Gravity.CENTER_VERTICAL);
        l.leftMargin = Ui.dp(36);
        panel.addView(wide.view, l);
        wide.show(id);
        wide.view.post(wide::focusBody);
        // the section's preview beside it the whole time, drawn again as a choice changes it (the owner, 2026-12-21)
        // the player's own page: how the subtitles will look (the owner, 2026-12-25)
        final String kind = page.equals("live") ? "live" : id.equals("player") ? "subs" : "movies";
        previewKind = "";
        preview(kind);
        wide.changed = () -> {
            previewKind = "";
            preview(kind);
        };
    }

    private void hideWide() {
        if (wide == null) return;
        panel.removeView(wide.view);
        wide = null;
        wideFor = null;
        head.setVisibility(View.VISIBLE);
        rightCol.setVisibility(View.VISIBLE);
    }

    /** A Live TV or Movies settings page, row by row. */
    /** The place of the value nearest {@code v}. */
    private static int nearest(int[] all, int v) {
        int best = 0;
        for (int i = 1; i < all.length; i++) if (Math.abs(all[i] - v) < Math.abs(all[best] - v)) best = i;
        return best;
    }

    private void fillWide(String id, WideSettings w) {
        final android.content.SharedPreferences sp = Prefs.of(act);
        final PlayHub hub = host.hub();
        // a list, an add-on or the account changed through the hub's dialogs: this page again
        hub.changed = () -> {
            if (wide != null) wide.refresh();
        };
        switch (id) {
            case "overview":
                w.heading(act.getString(R.string.ws_overview), act.getString(R.string.ws_overview_sub));
                w.section(act.getString(R.string.ws_library));
                w.link("o:sources", R.drawable.mi_dns, act.getString(R.string.ws_sources), act.getString(R.string.ws_sources_sub), () -> wideGo("sources"));
                w.link("o:channels", R.drawable.mi_list, act.getString(R.string.ws_channels), act.getString(R.string.ws_channels_sub), () -> wideGo("channels"));
                w.link("o:guide", R.drawable.mi_event_note, act.getString(R.string.ws_guide), act.getString(R.string.ws_guide_sub), () -> wideGo("guide"));
                if (AccountSync.ENABLED) w.link("o:account", R.drawable.mi_dashboard, act.getString(R.string.acct_title), act.getString(R.string.ws_account_sub), () -> wideGo("account"));
                w.section(act.getString(R.string.ws_watching));
                w.link("o:playback", R.drawable.mi_play_circle, act.getString(R.string.ws_playback), act.getString(R.string.ws_playback_sub), () -> wideGo("playback"));
                w.link("o:sports", R.drawable.mi_emoji_events, act.getString(R.string.home_tab_sports), act.getString(R.string.ws_sports_sub), () -> wideGo("sports"));
                w.section(act.getString(R.string.ws_help));
                w.link("o:advanced", R.drawable.mi_tune, act.getString(R.string.ws_advanced), act.getString(R.string.ws_advanced_sub), () -> wideGo("advanced"));
                break;
            case "sources": {
                w.heading(act.getString(R.string.ws_sources), act.getString(R.string.ws_sources_sub));
                List<M3u.Playlist> lists = M3u.lists(act);
                // off: Lumen as for someone with add-ons only, Sports going straight to them (the owner, 2026-12-21)
                if (!lists.isEmpty()) w.toggle(M3u.OFF, act.getString(R.string.ws_lists_on), act.getString(R.string.ws_lists_on_sub), !M3u.off(act), on -> {
                    sp.edit().putBoolean(M3u.OFF, !on).apply();
                    HomeFeeds.forget(HomeFeeds.LIVE);
                    SportsBoard.forgetChannels();
                    host.hub().recolour();
                });
                if (!lists.isEmpty()) w.section(act.getString(R.string.play_m3u_lists));
                for (final M3u.Playlist pl : lists) {
                    String guide = Guide.address(pl).isEmpty() ? act.getString(R.string.ws_no_guide) : act.getString(pl.epg.isEmpty() ? R.string.ws_own_guide : R.string.ws_added_guide);
                    w.link("pl:" + pl.id, R.drawable.mi_dns, pl.name, ("xtream".equals(pl.kind) ? "Xtream" : "M3U") + "  ·  " + guide, () -> hub.listMenu(pl, w::refresh));
                }
                // everything comes from the phone: the code at once (owner, 2026-11-28)
                w.buttons("srcadd", new String[]{act.getString(R.string.ws_add_source)}, new Runnable[]{hub::openPhone});
                w.note(act.getString(R.string.ws_phone_note));
                break;
            }
            case "channels": {
                w.heading(act.getString(R.string.ws_channels), act.getString(R.string.ws_channels_sub));
                w.section(act.getString(R.string.ws_which_show));
                final int hid = LivePage.hiddenCount(act);
                w.button("lhidden", act.getString(R.string.live_hidden), act.getString(R.string.ws_hidden_sub),
                        hid == 0 ? act.getString(R.string.ws_nothing_hidden) : act.getString(R.string.set_hidden_show, hid), act.getString(R.string.ws_show_all), () -> {
                            if (hid == 0) return;
                            LivePage.showAll(act);
                            host.hud(R.drawable.ic_check, act.getString(R.string.live_shown_done));
                            w.refresh();
                        });
                w.button("cleanlist", act.getString(R.string.set_clean_list), act.getString(R.string.set_clean_list_sub), null, act.getString(R.string.ws_clean_up), () -> {
                    View from = act.getCurrentFocus();
                    host.open(PlayHub.at(act, PlayHub.LIVE).putExtra(PlayHub.CLEAN_EXTRA, true), from != null ? from : rows);
                });
                w.section(act.getString(R.string.ws_how_they_look));
                // the phone's layout at the top, or the countries in a column as before (the owner, 2026-12-21)
                w.choices(LivePage.LAYOUT, act.getString(R.string.live_layout_title), null, new String[]{act.getString(R.string.live_layout_top), act.getString(R.string.live_layout_side)},
                        LivePage.layout(act).equals("top") ? 0 : 1, i -> {
                            sp.edit().putString(LivePage.LAYOUT, i == 0 ? "top" : "side").apply();
                            HomeFeeds.forget(HomeFeeds.LIVE);
                            // Live TV made again in the layout picked
                            host.hub().recolour();
                        });
                final boolean asList = LivePage.isList(act);
                w.choices(LivePage.VIEW, act.getString(R.string.set_live_view), act.getString(R.string.ws_view_sub), new String[]{act.getString(R.string.set_view_list), act.getString(R.string.set_view_grid)}, asList ? 0 : 1,
                        i -> sp.edit().putString(LivePage.VIEW, i == 0 ? "list" : "grid").apply());
                w.toggle(Countries.CLEAN, act.getString(R.string.set_clean_names), act.getString(R.string.ws_clean_names_sub), sp.getBoolean(Countries.CLEAN, true), on -> {
                    sp.edit().putBoolean(Countries.CLEAN, on).apply();
                    HomeFeeds.forget(HomeFeeds.LIVE);
                });
                w.toggle(LivePage.GROUP_COPIES, act.getString(R.string.ws_group_copies), act.getString(R.string.ws_group_copies_sub), sp.getBoolean(LivePage.GROUP_COPIES, true),
                        on -> sp.edit().putBoolean(LivePage.GROUP_COPIES, on).apply());
                w.toggle(LivePage.PREVIEW_FIRST, act.getString(R.string.ws_preview_ok), act.getString(R.string.ws_preview_ok_sub), sp.getBoolean(LivePage.PREVIEW_FIRST, true),
                        on -> sp.edit().putBoolean(LivePage.PREVIEW_FIRST, on).apply());
                break;
            }
            case "guide": {
                w.heading(act.getString(R.string.ws_guide), act.getString(R.string.ws_guide_sub));
                w.section(act.getString(R.string.ws_guide_sources));
                for (final M3u.Playlist pl : M3u.lists(act)) {
                    // the guide itself, as its address reads (logins hidden): its own (Xtream's) or the one added
                    String addr = Guide.address(pl);
                    String g = addr.isEmpty() ? act.getString(R.string.ws_no_guide)
                            : act.getString(pl.epg.isEmpty() ? R.string.ws_own_guide : R.string.ws_added_guide) + "\n" + shortGuide(addr);
                    // each list's guide as a row of its own, plainly there (the owner, 2026-12-21: they didn't show)
                    w.link("g:" + pl.id, R.drawable.mi_event_note, pl.name, g, () -> hub.askGuide(pl, w::refresh));
                }
                w.section(act.getString(R.string.ws_guide));
                int[] cnt = Guide.counts();
                w.action("gcover", 0, act.getString(R.string.ws_coverage), act.getString(R.string.ct_guide, cnt[0], cnt[1]), "", () -> { });
                w.button("guides", act.getString(R.string.ws_refresh_all), act.getString(R.string.ws_refresh_all_sub), null, act.getString(R.string.ws_refresh), () -> {
                    host.hud(R.drawable.ic_info, act.getString(R.string.set_guides_going));
                    final android.content.Context app = act.getApplicationContext();
                    new SafeThread(() -> {
                        for (M3u.Playlist pl : M3u.lists(app)) {
                            try {
                                M3u.refresh(app, pl);
                            } catch (java.io.IOException | RuntimeException ignored) {
                            }
                            try {
                                Guide.ready(app, pl, true);
                            } catch (java.io.IOException | RuntimeException ignored) {
                            }
                        }
                        HomeFeeds.forget();
                    }, "guides").start();
                });
                break;
            }
            case "account":
                w.heading(act.getString(R.string.acct_title), act.getString(R.string.ws_account_sub));
                if (AccountSync.signedIn(act)) w.button("acct", act.getString(R.string.acct_title), act.getString(R.string.acct_signed_in, AccountSync.email(act)), null, act.getString(R.string.ws_manage), hub::accountMenu);
                else w.button("acct", act.getString(R.string.acct_sign_in), act.getString(R.string.acct_sign_in_sub), null, act.getString(R.string.acct_sign_in), hub::askVesper);
                break;
            case "playback": {
                w.heading(act.getString(R.string.ws_playback), act.getString(R.string.ws_playback_sub));
                w.section(act.getString(R.string.ws_starting));
                final String[] ways = {"internal", "external", "ask"};
                w.choices(PlayHub.PLAYER, act.getString(R.string.set_player), null,
                        new String[]{act.getString(R.string.play_player_internal), act.getString(R.string.play_player_external), act.getString(R.string.set_player_ask)},
                        Math.max(0, java.util.Arrays.asList(ways).indexOf(sp.getString(PlayHub.PLAYER, "internal"))), i -> sp.edit().putString(PlayHub.PLAYER, ways[i]).apply());
                final int[] bufs = {1500, 3000, 5000, 10000};
                w.choices(PlayVideo.BUFFER_MS, act.getString(R.string.ws_buffer), act.getString(R.string.ws_buffer_sub), new String[]{act.getString(R.string.pc_normal), "3 s", "5 s", "10 s"},
                        indexOf(bufs, sp.getInt(PlayVideo.BUFFER_MS, 1500)), i -> sp.edit().putInt(PlayVideo.BUFFER_MS, bufs[i]).apply());
                w.toggle(PlayVideo.SHIFT, act.getString(R.string.ws_shift), act.getString(R.string.ws_shift_sub), sp.getBoolean(PlayVideo.SHIFT, true),
                        on -> sp.edit().putBoolean(PlayVideo.SHIFT, on).apply());
                hideControlsRow(w, sp);
                w.section(act.getString(R.string.ws_sound));
                w.toggle(GamePage.SOUND, act.getString(R.string.set_preview_sound), act.getString(R.string.ws_preview_sound_sub), sp.getBoolean(GamePage.SOUND, false),
                        on -> sp.edit().putBoolean(GamePage.SOUND, on).apply());
                passRow(w, sp, "pass");
                break;
            }
            case "sports": {
                w.heading(act.getString(R.string.home_tab_sports), act.getString(R.string.set_sports_note));
                w.section(act.getString(R.string.home_tab_sports));
                w.toggle(GamePage.AUTO, act.getString(R.string.ws_auto_preview), act.getString(R.string.ws_auto_preview_sub), sp.getBoolean(GamePage.AUTO, true),
                        on -> sp.edit().putBoolean(GamePage.AUTO, on).apply());
                w.toggle("sp_sound", act.getString(R.string.set_preview_sound), act.getString(R.string.ws_preview_sound_sub), sp.getBoolean(GamePage.SOUND, false),
                        on -> sp.edit().putBoolean(GamePage.SOUND, on).apply());
                // with no lists: a game opens its first add-on straight away (off: its page, the add-ons on it)
                w.toggle(GamePage.ADDON_AUTO, act.getString(R.string.ws_addon_auto), act.getString(R.string.ws_addon_auto_sub), sp.getBoolean(GamePage.ADDON_AUTO, false),
                        on -> sp.edit().putBoolean(GamePage.ADDON_AUTO, on).apply());
                w.toggle(GamePage.BACK_SPORTS, act.getString(R.string.ws_back_sports), act.getString(R.string.ws_back_sports_sub), sp.getBoolean(GamePage.BACK_SPORTS, false),
                        on -> sp.edit().putBoolean(GamePage.BACK_SPORTS, on).apply());
                int hs = sp.getStringSet("sports_hidden", java.util.Collections.<String>emptySet()).size();
                w.button("shidden", act.getString(R.string.set_sports_hidden), null, hs == 0 ? act.getString(R.string.set_none) : act.getString(R.string.set_hidden_show, hs), act.getString(R.string.ws_show_all), () -> {
                    sp.edit().remove("sports_hidden").apply();
                    w.refresh();
                });
                int off = sp.getStringSet("sports_off_leagues", java.util.Collections.<String>emptySet()).size();
                w.button("scomps", act.getString(R.string.set_comps_off), null, off == 0 ? act.getString(R.string.set_none) : act.getString(R.string.set_comps_on_all, off), act.getString(R.string.ws_show_all), () -> {
                    sp.edit().remove("sports_off_leagues").apply();
                    w.refresh();
                });
                final int gone = Sports.blocked(act).size();
                w.button("sblocked", act.getString(R.string.ws_feeds_removed), act.getString(R.string.ws_feeds_removed_sub),
                        gone == 0 ? act.getString(R.string.set_none) : String.valueOf(gone), act.getString(R.string.ws_show_all), () -> {
                            sp.edit().remove(Sports.BLOCKED).apply();
                            Sports.blocked = new java.util.HashSet<>();
                            w.refresh();
                        });
                final int kept = Sports.ordersKept(act);
                w.button("sfeedorder", act.getString(R.string.ws_feed_order), act.getString(R.string.ws_feed_order_sub),
                        kept == 0 ? act.getString(R.string.set_none) : String.valueOf(kept), act.getString(R.string.ws_reset), () -> {
                            Sports.clearOrders(act);
                            w.refresh();
                        });
                w.button("sorder", act.getString(R.string.set_sports_order), null, null, act.getString(R.string.ws_reset), () -> {
                    sp.edit().remove("sports_order").apply();
                    host.hud(R.drawable.ic_check, act.getString(R.string.sports_order_reset));
                });
                // the competitions in the owner's order: Live now's big cards and the rows follow it
                w.section(act.getString(R.string.ws_league_order));
                w.button("lreset", act.getString(R.string.ws_league_order), act.getString(R.string.ws_league_order_sub), null, act.getString(R.string.ws_reset), () -> {
                    sp.edit().remove(Sports.LEAGUE_ORDER).apply();
                    w.refresh();
                });
                List<String[]> ls = new java.util.ArrayList<>();
                for (String l : Sports.leaguesInOrder(act)) ls.add(new String[]{l, l, SportsPage.nameOf(act, Sports.sportOf(l))});
                w.orderList("lg", ls, ids -> sp.edit().putString(Sports.LEAGUE_ORDER, android.text.TextUtils.join("\n", ids)).apply());
                break;
            }
            case "advanced": {
                w.heading(act.getString(R.string.ws_advanced), act.getString(R.string.ws_advanced_sub));
                w.section(act.getString(R.string.ws_server));
                w.button("ctest", act.getString(R.string.ct_title), act.getString(R.string.ct_sub), null, act.getString(R.string.ws_test), () -> {
                    host.hud(R.drawable.ic_info, act.getString(R.string.ct_going));
                    final android.content.Context app = act.getApplicationContext();
                    new SafeThread(() -> {
                        final String out = ChannelTest.run(app);
                        act.runOnUiThread(() -> {
                            if (act.isFinishing()) return;
                            new android.app.AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                                    .setTitle(R.string.ct_title).setMessage(out).setPositiveButton(android.R.string.ok, null).show();
                        });
                    }, "channel test").start();
                });
                final String own = sp.getString(PlayVideo.OWN_AGENT, "").trim();
                w.button("ua", act.getString(R.string.ua_title), null, own.isEmpty() ? act.getString(R.string.ua_auto) : own, act.getString(R.string.ws_change), () -> {
                    final android.widget.EditText in = new android.widget.EditText(act);
                    in.setSingleLine(true);
                    in.setText(own);
                    in.setHint("VLC/3.0.20 LibVLC/3.0.20");
                    new android.app.AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                            .setTitle(R.string.ua_title).setMessage(R.string.ua_body).setView(in)
                            .setPositiveButton(android.R.string.ok, (d, x) -> {
                                sp.edit().putString(PlayVideo.OWN_AGENT, in.getText().toString().trim()).apply();
                                w.refresh();
                            })
                            .setNeutralButton(R.string.ua_auto, (d, x) -> {
                                sp.edit().remove(PlayVideo.OWN_AGENT).apply();
                                w.refresh();
                            })
                            .setNegativeButton(R.string.play_cancel, null).show();
                });
                break;
            }
            case "iptv": {
                // the IPTV's own films and the add-ons, on or off, first in Movies' settings (the owner, 2026-12-23:
                // not inside Look)
                w.heading(act.getString(R.string.ws_iptv), act.getString(R.string.ws_iptv_sub));
                // the IPTV's own movies and series as rows (owner, 2026-12-01), as the phone offers it
                w.toggle(IptvVod.ON, act.getString(R.string.set_iptv_movies), act.getString(R.string.set_iptv_movies_sub), sp.getBoolean(IptvVod.ON, false),
                        on -> {
                            sp.edit().putBoolean(IptvVod.ON, on).apply();
                            if (hub != null) hub.looksChanged();
                        });
                // add-ons off for Movies, to see it as someone with no add-ons would (the owner, 2026-12-23)
                w.toggle(IptvVod.ADDONS_OFF, act.getString(R.string.set_movies_addons), act.getString(R.string.set_movies_addons_sub), !IptvVod.addonsOff(act),
                        on -> {
                            sp.edit().putBoolean(IptvVod.ADDONS_OFF, !on).apply();
                            if (hub != null) hub.looksChanged();
                        });
                // add-ons off: Lumen's catalog, or the provider's own Movies (the owner, 2026-12-23)
                if (IptvVod.addonsOff(act))
                    w.toggle(IptvVod.LUMEN_ROWS, act.getString(R.string.set_lumen_rows), act.getString(R.string.set_lumen_rows_sub), IptvVod.lumenRows(act),
                            on -> {
                                sp.edit().putBoolean(IptvVod.LUMEN_ROWS, on).apply();
                                if (hub != null) hub.looksChanged();
                            });
                // OpenSubtitles' free subtitles built in, when no add-on gives subtitles (the owner, 2026-12-23)
                w.toggle(PlayVideo.BUILTIN_SUBS, act.getString(R.string.set_builtin_subs), act.getString(R.string.set_builtin_subs_sub), sp.getBoolean(PlayVideo.BUILTIN_SUBS, true),
                        on -> sp.edit().putBoolean(PlayVideo.BUILTIN_SUBS, on).apply());
                // keep only some languages of the IPTV's films (the owner, 2026-12-23: EN, ES, FR…)
                final java.util.Set<String> keptLangs = IptvVod.langs(act);
                StringBuilder kl = new StringBuilder();
                for (String l : keptLangs) kl.append(kl.length() == 0 ? "" : ", ").append(l.isEmpty() ? "—" : l);
                w.button("iptvlangs", act.getString(R.string.set_iptv_langs), act.getString(R.string.set_iptv_langs_sub),
                        keptLangs.isEmpty() ? act.getString(R.string.set_iptv_langs_all) : kl.toString(), act.getString(R.string.set_iptv_langs_pick), () -> {
                    host.hud(R.drawable.ic_info, act.getString(R.string.iptv_langs_wait));
                    final android.content.Context app = act.getApplicationContext();
                    new SafeThread(() -> {
                        final java.util.LinkedHashMap<String, Integer> all = IptvVod.languages(app);
                        act.runOnUiThread(() -> {
                            if (act.isFinishing()) return;
                            if (all.isEmpty()) {
                                host.hud(R.drawable.ic_info, act.getString(R.string.iptv_langs_none));
                                return;
                            }
                            final String[] codes = all.keySet().toArray(new String[0]);
                            final String[] labels = new String[codes.length];
                            final boolean[] on = new boolean[codes.length];
                            final java.util.Set<String> now = IptvVod.langs(app);
                            for (int i = 0; i < codes.length; i++) {
                                labels[i] = (codes[i].isEmpty() ? "" : codes[i] + "  ·  ") + VodLang.name(act, codes[i]) + "  (" + all.get(codes[i]) + ")";
                                on[i] = now.contains(codes[i]);
                            }
                            new android.app.AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                                    .setTitle(R.string.iptv_langs_title)
                                    .setMultiChoiceItems(labels, on, (d, i, v) -> on[i] = v)
                                    .setPositiveButton(android.R.string.ok, (d, x) -> {
                                        java.util.Set<String> keep = new java.util.HashSet<>();
                                        for (int i = 0; i < codes.length; i++) if (on[i]) keep.add(codes[i]);
                                        IptvVod.setLangs(app, keep);
                                        w.refresh();
                                        if (hub != null) hub.looksChanged();
                                    })
                                    .setNeutralButton(R.string.set_iptv_langs_all, (d, x) -> {
                                        IptvVod.setLangs(app, new java.util.HashSet<>());
                                        w.refresh();
                                        if (hub != null) hub.looksChanged();
                                    })
                                    .setNegativeButton(R.string.play_cancel, null).show();
                        });
                    }, "iptv languages").start();
                });
                break;
            }
            case "look": {
                w.heading(act.getString(R.string.ws_look), act.getString(R.string.ws_look_sub));
                w.singleCards();
                // beside it, Movies in small with these choices: a choice shows at once (the owner, 2026-12-05)
                {
                    android.widget.LinearLayout pv = new android.widget.LinearLayout(act);
                    pv.setOrientation(android.widget.LinearLayout.VERTICAL);
                    android.widget.TextView pt = Ui.text(act, 11, Ui.bold, 0x99FFFFFF);
                    pt.setLetterSpacing(0.16f);
                    pt.setText(act.getString(R.string.ws_preview).toUpperCase(java.util.Locale.getDefault()));
                    pv.addView(pt);
                    android.widget.LinearLayout.LayoutParams ll = new android.widget.LinearLayout.LayoutParams(-1, -2);
                    ll.topMargin = Ui.dp(8);
                    pv.addView(new LookPreview(act), ll);
                    w.side(pv);
                }
                // how Movies is laid out, each choice a little drawing (the owner, 2026-12-05)
                {
                    final String[] views = {"modern", "grid", "classic"};
                    w.pictures(PlayHub.VIEW_KEY, act.getString(R.string.ws_view), act.getString(R.string.ws_view_sub),
                            new String[]{act.getString(R.string.view_modern), act.getString(R.string.view_grid), act.getString(R.string.view_classic)},
                            new View[]{new LookPreview.Sketch(act, "modern"), new LookPreview.Sketch(act, "grid"), new LookPreview.Sketch(act, "classic")},
                            Math.max(0, java.util.Arrays.asList(views).indexOf(PlayHub.view(act))), i -> {
                                sp.edit().putString(PlayHub.VIEW_KEY, views[i]).apply();
                                hub.looksChanged();
                            });
                    w.toggle(PlayHub.LANDSCAPE_KEY, act.getString(R.string.ws_landscape), act.getString(R.string.ws_landscape_sub), sp.getBoolean(PlayHub.LANDSCAPE_KEY, false), on -> {
                        sp.edit().putBoolean(PlayHub.LANDSCAPE_KEY, on).apply();
                        hub.looksChanged();
                    });
                }
                w.dots(PlayHub.ACCENT_KEY, act.getString(R.string.set_accent), act.getString(R.string.ws_accent_sub),
                        new int[]{0xFFFFFFFF, 0xFFE53935, 0xFF1E88E5, 0xFF8E24AA, 0xFF43A047, 0xFFFB8C00, 0xFFD81B60},
                        Math.max(0, Math.min(6, sp.getInt(PlayHub.ACCENT_KEY, 0))), i -> sp.edit().putInt(PlayHub.ACCENT_KEY, i).apply());
                w.toggle(PlayHub.PURE_KEY, act.getString(R.string.set_pure_black), act.getString(R.string.ws_pure_sub), sp.getBoolean(PlayHub.PURE_KEY, false),
                        on -> sp.edit().putBoolean(PlayHub.PURE_KEY, on).apply());
                final String[] banners = {"changes", "still", "follow", "off"};
                w.choices(PlayHub.BANNER_KEY, act.getString(R.string.set_banner), act.getString(R.string.ws_banner_sub),
                        new String[]{act.getString(R.string.banner_changes), act.getString(R.string.banner_still), act.getString(R.string.banner_follow), act.getString(R.string.off)},
                        Math.max(0, java.util.Arrays.asList(banners).indexOf(PlayHub.banner(act))), i -> sp.edit().putString(PlayHub.BANNER_KEY, banners[i]).apply());
                w.choices(PlayHub.CW_KEY, act.getString(R.string.cw_title), act.getString(R.string.ws_cw_sub), new String[]{act.getString(R.string.cw_wide), act.getString(R.string.cw_poster)},
                        sp.getString(PlayHub.CW_KEY, "wide").equals("wide") ? 0 : 1, i -> sp.edit().putString(PlayHub.CW_KEY, i == 0 ? "wide" : "poster").apply());
                {
                    // the card over a title rested on, as Vesper's "Info card on hover"
                    final int[] ms = {0, 1_000, 1_500, 2_000, 3_000, 5_000, 8_000, 10_000};
                    int had = sp.getInt(PlayHub.PEEK_MS, PlayHub.PEEK_DEFAULT), at = 5;
                    for (int k = 0; k < ms.length; k++) if (ms[k] == had) at = k;
                    w.choices(PlayHub.PEEK_MS, act.getString(R.string.ws_peek), act.getString(R.string.ws_peek_sub),
                            new String[]{act.getString(R.string.off), "1 s", "1.5 s", "2 s", "3 s", "5 s", "8 s", "10 s"}, at, i -> sp.edit().putInt(PlayHub.PEEK_MS, ms[i]).apply());
                }
                {
                    // a title's page left alone: its trailer, full screen (the owner, 2026-12-28)
                    final int[] ms = {0, 3_000, 5_000, 8_000, 12_000};
                    int had = sp.getInt(PlayHub.PAGE_TRAILER, PlayHub.PAGE_TRAILER_DEFAULT), at = 2;
                    for (int k = 0; k < ms.length; k++) if (ms[k] == had) at = k;
                    w.choices(PlayHub.PAGE_TRAILER, act.getString(R.string.set_page_trailer), act.getString(R.string.set_page_trailer_sub),
                            new String[]{act.getString(R.string.off), "3 s", "5 s", "8 s", "12 s"}, at, i -> sp.edit().putInt(PlayHub.PAGE_TRAILER, ms[i]).apply());
                }
                // six widths, as Nuvio's (the owner, 2026-12-05): Compact to Large
                final int[] sizes = {84, 96, 112, 124, 138, 152};
                final String[] widths = {act.getString(R.string.w_compact), act.getString(R.string.w_dense), act.getString(R.string.w_standard),
                        act.getString(R.string.w_balanced), act.getString(R.string.w_comfort), act.getString(R.string.w_large)};
                w.choices(PlayHub.POSTER_KEY, act.getString(R.string.set_poster_size), null, widths, nearest(sizes, PlayHub.posterW(act)), i -> {
                    sp.edit().putInt(PlayHub.POSTER_KEY, sizes[i]).apply();
                    hub.looksChanged();
                });
                w.choices(PlayHub.CW_POSTER_KEY, act.getString(R.string.set_cw_size), null, widths, nearest(sizes, PlayHub.cwPosterW(act)), i -> {
                    sp.edit().putInt(PlayHub.CW_POSTER_KEY, sizes[i]).apply();
                    hub.looksChanged();
                });
                w.toggle(PlayHub.NAMES_KEY, act.getString(R.string.set_poster_names), null, sp.getBoolean(PlayHub.NAMES_KEY, true), on -> {
                    sp.edit().putBoolean(PlayHub.NAMES_KEY, on).apply();
                    hub.looksChanged();
                });
                w.choices(PlayHub.CORNERS5_KEY, act.getString(R.string.set_corners), null,
                        new String[]{act.getString(R.string.c_sharp), act.getString(R.string.c_subtle), act.getString(R.string.c_classic),
                                act.getString(R.string.c_rounded), act.getString(R.string.c_pill)},
                        PlayHub.cornerLevel(act), i -> {
                            sp.edit().putInt(PlayHub.CORNERS5_KEY, i).apply();
                            hub.looksChanged();
                        });
                // the outline round the poster in focus, as Nuvio's (owner, 2026-12-01)
                w.choices(PlayHub.RING_KEY, act.getString(R.string.set_ring), null,
                        new String[]{act.getString(R.string.col_blue), act.getString(R.string.col_white), act.getString(R.string.col_gold), act.getString(R.string.col_red), act.getString(R.string.col_green), act.getString(R.string.col_purple)},
                        Math.max(0, indexOf(PlayHub.RINGS, PlayHub.ringColor(act))), i -> {
                            sp.edit().putInt(PlayHub.RING_KEY, PlayHub.RINGS[i]).apply();
                            hub.looksChanged();
                        });
                w.toggle(PlayHub.SOON_KEY, act.getString(R.string.set_hide_soon), act.getString(R.string.ws_soon_sub), sp.getBoolean(PlayHub.SOON_KEY, true),
                        on -> sp.edit().putBoolean(PlayHub.SOON_KEY, on).apply());
                // every row of Movies, shown or not, and an add-on's new ones come in hidden (the owner, 2026-12-07)
                if (hub != null) w.button("mrows", act.getString(R.string.set_movie_rows), act.getString(R.string.set_movie_rows_sub), hub.rowsShown(),
                        act.getString(R.string.ws_manage), () -> hub.rowsChooser(w::refresh));
                // the sagas have a key in Movies' menu; a row too for who wants it (the owner, 2027-01-01)
                w.toggle(PlayHub.SAGAS_ROW, act.getString(R.string.set_sagas_row), act.getString(R.string.set_sagas_row_sub), sp.getBoolean(PlayHub.SAGAS_ROW, false), on -> {
                    sp.edit().putBoolean(PlayHub.SAGAS_ROW, on).apply();
                    if (hub != null) hub.sagasRowSet(on);
                });
                // opening a title while its card plays the trailer (the owner, 2026-12-03)
                w.choices(PlayHub.TRAILER_IN, act.getString(R.string.set_trailer_in), act.getString(R.string.set_trailer_in_sub),
                        new String[]{act.getString(R.string.set_trailer_in_as), act.getString(R.string.set_trailer_in_loud), act.getString(R.string.set_trailer_in_page)},
                        Math.max(0, Math.min(2, sp.getInt(PlayHub.TRAILER_IN, 0))), i -> sp.edit().putInt(PlayHub.TRAILER_IN, i).apply());
                w.toggle(PlayHub.RESUME_NOW, act.getString(R.string.set_resume_now), act.getString(R.string.set_resume_now_sub), sp.getBoolean(PlayHub.RESUME_NOW, false),
                        on -> sp.edit().putBoolean(PlayHub.RESUME_NOW, on).apply());
                w.choices(PlayVideo.NEXT_MODE, act.getString(R.string.set_next_mode), null,
                        new String[]{act.getString(R.string.set_next_auto), act.getString(R.string.set_next_ask_c), act.getString(R.string.set_next_off)},
                        Math.max(0, Math.min(2, sp.getInt(PlayVideo.NEXT_MODE, 0))), i -> sp.edit().putInt(PlayVideo.NEXT_MODE, i).apply());
                // asleep: after episodes on their own, it stops and asks (the owner, 2026-12-07); off by default (2026-12-23)
                w.choices(PlayVideo.STILL_AFTER, act.getString(R.string.set_still), act.getString(R.string.set_still_sub),
                        new String[]{act.getString(R.string.set_next_off), act.getString(R.string.set_still_1), act.getString(R.string.set_still_2), act.getString(R.string.set_still_3)},
                        Math.max(0, Math.min(3, sp.getInt(PlayVideo.STILL_AFTER, 2))), i -> sp.edit().putInt(PlayVideo.STILL_AFTER, i).apply());
                // the intro, recap and outro of an episode (IntroDB, as Nuvio): a Skip button, skipped by itself, or nothing
                w.choices(Segments.MODE, act.getString(R.string.set_skip_mode), act.getString(R.string.set_skip_mode_sub),
                        new String[]{act.getString(R.string.set_skip_button), act.getString(R.string.set_skip_auto), act.getString(R.string.set_next_off)},
                        Math.max(0, Math.min(2, sp.getInt(Segments.MODE, 0))), i -> sp.edit().putInt(Segments.MODE, i).apply());
                break;
            }
            case "addons": {
                w.heading(act.getString(R.string.play_addons), act.getString(R.string.ws_addons_sub));
                w.buttons("addadd", new String[]{act.getString(R.string.play_add_addon)}, new Runnable[]{hub::openPhone});
                w.note(act.getString(R.string.ws_phone_note));
                w.section(act.getString(R.string.ws_your_addons));
                boolean cinemeta = false;
                // every add-on, on or off, each with its own switch (the owner, 2026-12-20: one turned off went away)
                for (final Stremio.Addon a : Stremio.all(act)) {
                    if (a.url.equals(Stremio.CINEMETA)) cinemeta = true;
                    final boolean on = Stremio.isOn(act, a.url);
                    String sub = (on ? "" : act.getString(R.string.addon_off_short) + "  ·  ") + (a.needsSetup ? act.getString(R.string.play_needs_setup) + "  ·  " : "") + a.gives();
                    w.addon("ad:" + a.url, hub.art, a.picture(), a.name + (a.version.isEmpty() ? "" : "   v" + a.version), sub, on, v -> {
                        Stremio.setOn(act, a.url, v);
                        HomeFeeds.forget(HomeFeeds.MOVIES);
                    }, () -> hub.addonMenu(a, w::refresh));
                }
                if (!cinemeta) w.button("cinemeta", act.getString(R.string.play_suggested), act.getString(R.string.play_cinemeta), null, act.getString(R.string.play_add),
                        () -> hub.installAddon(Stremio.CINEMETA, w::refresh));
                if (AccountSync.ENABLED) w.section(act.getString(R.string.acct_title));
                if (!AccountSync.ENABLED) {
                } else if (AccountSync.signedIn(act)) w.button("macct", act.getString(R.string.acct_title), act.getString(R.string.acct_signed_in, AccountSync.email(act)), null, act.getString(R.string.ws_manage), hub::accountMenu);
                else w.button("macct", act.getString(R.string.acct_sign_in), act.getString(R.string.acct_sign_in_sub), null, act.getString(R.string.acct_sign_in), hub::askVesper);
                break;
            }
            case "media": {
                w.heading(act.getString(R.string.ws_media), act.getString(R.string.ws_media_sub));
                // Movies' rows here too, first: catalogs and collections moved up and down (the owner, 2026-12-14:
                // he looked for it in Media)
                w.button("mrows2", act.getString(R.string.set_movie_rows), act.getString(R.string.set_movie_rows_sub), hub.rowsShown(),
                        act.getString(R.string.ws_manage), () -> hub.rowsChooser(w::refresh));
                w.button("mrowsphone", act.getString(R.string.rows_phone), act.getString(R.string.rows_phone_sub), "",
                        act.getString(R.string.ws_keys_phone_go), () -> hub.openPhone("/rows"));
                w.section(act.getString(R.string.ws_starting));
                final String[] autos = {"first", SourceRules.FIRST_BEST, "best", "pick"};
                w.choices(SourceRules.AUTOPLAY, act.getString(R.string.ws_autoplay), act.getString(R.string.ws_autoplay_sub),
                        new String[]{act.getString(R.string.ws_auto_first), act.getString(R.string.ws_auto_first_best), act.getString(R.string.ws_auto_best), act.getString(R.string.ws_auto_pick)},
                        Math.max(0, java.util.Arrays.asList(autos).indexOf(sp.getString(SourceRules.AUTOPLAY, "first"))), i -> sp.edit().putString(SourceRules.AUTOPLAY, autos[i]).apply());
                w.choices(SourceRules.CLICK, act.getString(R.string.ws_click), act.getString(R.string.ws_click_sub), new String[]{act.getString(R.string.ws_click_page), act.getString(R.string.ws_click_play)},
                        sp.getString(SourceRules.CLICK, "page").equals("play") ? 1 : 0, i -> sp.edit().putString(SourceRules.CLICK, i == 1 ? "play" : "page").apply());
                final int[] tries = {1, 2, 3, 5};
                w.choices(PlayVideo.TRIED_KEY, act.getString(R.string.set_sources_tried), act.getString(R.string.ws_tried_sub), new String[]{"1", "2", "3", "5"},
                        Math.max(0, indexOf(tries, PlayVideo.sourcesTried(act))), i -> sp.edit().putInt(PlayVideo.TRIED_KEY, tries[i]).apply());
                w.section(act.getString(R.string.ws_picking));
                final int[] qs = {2160, 1080, 720};
                w.choices(SourceRules.MAX_Q, act.getString(R.string.ws_max_q), act.getString(R.string.ws_max_q_sub), new String[]{"4K", "1080p", "720p"},
                        Math.max(0, indexOf(qs, sp.getInt(SourceRules.MAX_Q, 2160))), i -> sp.edit().putInt(SourceRules.MAX_Q, qs[i]).apply());
                final String[] langs = new String[SourceRules.LANGS.length + 1];
                langs[0] = act.getString(R.string.ws_any);
                for (int i = 0; i < SourceRules.LANGS.length; i++) langs[i + 1] = PlayerSubs.name(act, SourceRules.LANGS[i]);
                w.choices(SourceRules.AUDIO, act.getString(R.string.ws_prefer_audio), act.getString(R.string.ws_prefer_audio_sub), langs,
                        java.util.Arrays.asList(SourceRules.LANGS).indexOf(sp.getString(SourceRules.AUDIO, "")) + 1,
                        i -> sp.edit().putString(SourceRules.AUDIO, i == 0 ? "" : SourceRules.LANGS[i - 1]).apply());
                w.toggle(SourceRules.SMALLER, act.getString(R.string.ws_smaller), act.getString(R.string.ws_smaller_sub), sp.getBoolean(SourceRules.SMALLER, false),
                        on -> sp.edit().putBoolean(SourceRules.SMALLER, on).apply());
                // the resolutions shown, as on the phone (owner, 2026-12-01: it was only there)
                w.section(act.getString(R.string.ws_res_shown));
                final String[] resKeys = {"4k", "1080p", "720p", "sd"};
                final String[] resNames = {"4K", "1080p", "720p", "SD (480p, 360p…)"};
                for (int ri = 0; ri < resKeys.length; ri++) {
                    final String rk = resKeys[ri];
                    java.util.Set<String> okNow = new java.util.HashSet<>(java.util.Arrays.asList(sp.getString(SourceRules.RES_OK, "").split(",")));
                    okNow.remove("");
                    w.toggle("res:" + rk, resNames[ri], null, okNow.isEmpty() || okNow.contains(rk), on -> {
                        java.util.Set<String> ok = new java.util.LinkedHashSet<>();
                        for (String x : sp.getString(SourceRules.RES_OK, "").split(",")) if (!x.isEmpty()) ok.add(x);
                        if (ok.isEmpty()) ok.addAll(java.util.Arrays.asList(resKeys));
                        if (on) ok.add(rk);
                        else ok.remove(rk);
                        // all of them, or none: every resolution
                        StringBuilder b = new StringBuilder();
                        if (ok.size() < resKeys.length && !ok.isEmpty()) for (String x : resKeys) if (ok.contains(x)) b.append(b.length() > 0 ? "," : "").append(x);
                        sp.edit().putString(SourceRules.RES_OK, b.toString()).apply();
                    });
                }
                final int[] firsts = {0, 2160, 1080, 720};
                w.choices(SourceRules.FIRST_Q, act.getString(R.string.ws_first_q), act.getString(R.string.ws_first_q_sub), new String[]{act.getString(R.string.ws_auto_best), "4K", "1080p", "720p"},
                        Math.max(0, indexOf(firsts, sp.getInt(SourceRules.FIRST_Q, 0))), i -> sp.edit().putInt(SourceRules.FIRST_Q, firsts[i]).apply());
                w.section(act.getString(R.string.ws_how_many));
                final int[] per = {0, 1, 2, 3, 5, 10};
                w.choices(SourceRules.PER_Q, act.getString(R.string.ws_per_q), act.getString(R.string.ws_per_q_sub), new String[]{act.getString(R.string.set_sub_most_all), "1", "2", "3", "5", "10"},
                        Math.max(0, indexOf(per, sp.getInt(SourceRules.PER_Q, 0))), i -> sp.edit().putInt(SourceRules.PER_Q, per[i]).apply());
                w.section(act.getString(R.string.ps_size));
                final int[] mins = {0, 5, 10, 20};
                w.choices(SourceRules.MIN_GB, act.getString(R.string.ws_min_gb), act.getString(R.string.ws_min_gb_sub), new String[]{act.getString(R.string.ws_no_limit), "0.5 GB", "1 GB", "2 GB"},
                        Math.max(0, indexOf(mins, sp.getInt(SourceRules.MIN_GB, 0))), i -> sp.edit().putInt(SourceRules.MIN_GB, mins[i]).apply());
                final int[] maxs = {0, 5, 10, 20, 30, 40, 50, 100};
                w.choices(SourceRules.MAX_GB, act.getString(R.string.ws_max_gb), act.getString(R.string.ws_max_gb_sub), new String[]{act.getString(R.string.ws_no_limit), "5 GB", "10 GB", "20 GB", "30 GB", "40 GB", "50 GB", "100 GB"},
                        Math.max(0, indexOf(maxs, sp.getInt(SourceRules.MAX_GB, 0))), i -> sp.edit().putInt(SourceRules.MAX_GB, maxs[i]).apply());
                w.section(act.getString(R.string.ws_leave_out));
                w.toggle(SourceRules.NO_CAM, act.getString(R.string.ws_no_cam), act.getString(R.string.ws_no_cam_sub), sp.getBoolean(SourceRules.NO_CAM, true), on -> sp.edit().putBoolean(SourceRules.NO_CAM, on).apply());
                w.toggle(SourceRules.NO_HEVC, act.getString(R.string.ws_no_hevc), act.getString(R.string.ws_no_hevc_sub), sp.getBoolean(SourceRules.NO_HEVC, false), on -> sp.edit().putBoolean(SourceRules.NO_HEVC, on).apply());
                w.toggle(SourceRules.NO_DV, act.getString(R.string.ws_no_dv), act.getString(R.string.ws_no_dv_sub), sp.getBoolean(SourceRules.NO_DV, false), on -> sp.edit().putBoolean(SourceRules.NO_DV, on).apply());
                w.section(act.getString(R.string.pc_subs));
                final List<String> subLangs = PlayerSubs.chosen(act);
                StringBuilder ln = new StringBuilder();
                for (String k : subLangs) ln.append(ln.length() > 0 ? ", " : "").append(PlayerSubs.name(act, k));
                w.button(PlayerSubs.LANGS, act.getString(R.string.set_sub_langs), act.getString(R.string.set_sub_langs_hint),
                        subLangs.isEmpty() ? act.getString(R.string.set_sub_langs_all) : ln.toString(), act.getString(R.string.ws_arrange), this::chooseSubLangs);
                final int[] mosts = {0, 1, 2, 3, 5, 10};
                w.choices(PlayerSubs.MOST, act.getString(R.string.set_sub_most), act.getString(R.string.ws_sub_most_sub), new String[]{act.getString(R.string.set_sub_most_all), "1", "2", "3", "5", "10"},
                        Math.max(0, indexOf(mosts, PlayerSubs.most(act))), i -> sp.edit().putInt(PlayerSubs.MOST, mosts[i]).apply());
                w.section(act.getString(R.string.cw_title));
                final int[] afters = {10_000, 30_000, 60_000, 120_000, 300_000};
                w.choices(Progress.AFTER, act.getString(R.string.ws_cw_after), act.getString(R.string.ws_cw_after_sub), new String[]{"10 s", "30 s", "1 min", "2 min", "5 min"},
                        Math.max(0, indexOf(afters, (int) Progress.minMs(act))), i -> sp.edit().putInt(Progress.AFTER, afters[i]).apply());
                break;
            }
            case "lumen": {
                w.heading(act.getString(R.string.ls_title), act.getString(R.string.ls_sub));
                w.section(act.getString(R.string.ls_title));
                final boolean inNow = LumenSync.signedIn(act);
                w.button("lumenacct", act.getString(R.string.ls_title), act.getString(R.string.ls_sub),
                        inNow ? LumenSync.user(act) : act.getString(R.string.ws_not_set), act.getString(inNow ? R.string.ls_sync_now : R.string.ls_sign_in), () -> {
                            if (LumenSync.signedIn(act)) {
                                final android.content.Context app = act.getApplicationContext();
                                new SafeThread(() -> {
                                    final String err = LumenSync.sync(app);
                                    act.runOnUiThread(() -> android.widget.Toast.makeText(act, err == null ? act.getString(R.string.ls_synced) : err, android.widget.Toast.LENGTH_LONG).show());
                                }, "sync").start();
                                return;
                            }
                            final android.widget.LinearLayout box = new android.widget.LinearLayout(act);
                            box.setOrientation(android.widget.LinearLayout.VERTICAL);
                            box.setPadding(Ui.dp(20), Ui.dp(8), Ui.dp(20), 0);
                            final android.widget.EditText user = new android.widget.EditText(act), pass = new android.widget.EditText(act), code = new android.widget.EditText(act);
                            user.setSingleLine(true);
                            user.setHint(R.string.ls_user);
                            pass.setSingleLine(true);
                            pass.setHint(R.string.ls_pass);
                            pass.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
                            code.setSingleLine(true);
                            code.setHint(R.string.ls_code);
                            code.setText(LumenSync.code(act));
                            box.addView(user);
                            box.addView(pass);
                            new android.app.AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                                    .setTitle(R.string.ls_title).setView(box)
                                    .setPositiveButton(R.string.ls_sign_in, (d, x) -> {
                                        final String u = user.getText().toString(), pw = pass.getText().toString(), cd = code.getText().toString();
                                        final android.content.Context app = act.getApplicationContext();
                                        new SafeThread(() -> {
                                            String err = LumenSync.signIn(app, u, pw, false);
                                            if (err == null) {
                                                LumenSync.keepOldCode(app, cd); // the lists' key comes from the password now (2026-12-22)
                                                err = LumenSync.sync(app);
                                            }
                                            final String said = err;
                                            act.runOnUiThread(() -> {
                                                android.widget.Toast.makeText(act, said == null ? act.getString(R.string.ls_synced) : said, android.widget.Toast.LENGTH_LONG).show();
                                                w.refresh();
                                            });
                                        }, "sign-in").start();
                                    })
                                    .setNeutralButton(R.string.ls_create, (d, x) -> {
                                        final String u = user.getText().toString(), pw = pass.getText().toString(), cd = code.getText().toString();
                                        final android.content.Context app = act.getApplicationContext();
                                        new SafeThread(() -> {
                                            String err = LumenSync.signIn(app, u, pw, true);
                                            if (err == null) {
                                                LumenSync.keepOldCode(app, cd); // the lists' key comes from the password now (2026-12-22)
                                                err = LumenSync.sync(app);
                                            }
                                            final String said = err;
                                            act.runOnUiThread(() -> {
                                                android.widget.Toast.makeText(act, said == null ? act.getString(R.string.ls_synced) : said, android.widget.Toast.LENGTH_LONG).show();
                                                w.refresh();
                                            });
                                        }, "sign-in").start();
                                    })
                                    .setNegativeButton(R.string.play_cancel, null).show();
                        });
                // signed out already (before this cleared it): Lumen cleared here all the same (the owner, 2026-12-14)
                if (!inNow) w.button("lumenclean", act.getString(R.string.ls_clean_title), act.getString(R.string.ls_clean_sub), "", act.getString(R.string.ls_clean_title), () ->
                    new android.app.AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                            .setTitle(R.string.ls_clean_title).setMessage(R.string.ls_clean_only_body)
                            .setPositiveButton(R.string.ls_clean_title, (d, x) -> LumenSync.clean(act))
                            .setNegativeButton(R.string.play_cancel, null).show());
                if (inNow) w.button("lumenout", act.getString(R.string.ls_sign_out), "", "", act.getString(R.string.ls_sign_out), () ->
                    new android.app.AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                            .setTitle(R.string.ls_sign_out).setMessage(R.string.ls_clean_body)
                            .setPositiveButton(R.string.ls_sign_out, (d, x) -> LumenSync.signOutClean(act))
                            .setNegativeButton(R.string.play_cancel, null).show());
                break;
            }
            case "services": {
                w.heading(act.getString(R.string.ws_services), act.getString(R.string.ws_services_sub));
                // both keys typed on the phone: the code takes it to the page, Keys tab (the owner, 2026-12-14)
                w.button("keysphone", act.getString(R.string.ws_keys_phone), act.getString(R.string.ws_keys_phone_sub), "",
                        act.getString(R.string.ws_keys_phone_go), hub::openPhone);
                w.section("TMDB");
                final String key = Tmdb.key(act);
                w.button("tmdbkey", act.getString(R.string.ws_tmdb_key), act.getString(R.string.ws_tmdb_sub), key == null || key.isEmpty() ? act.getString(R.string.ws_not_set) : act.getString(R.string.ws_set),
                        act.getString(R.string.ws_change), () -> {
                            final android.widget.EditText in = new android.widget.EditText(act);
                            in.setSingleLine(true);
                            in.setHint(R.string.ws_tmdb_hint);
                            new android.app.AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                                    .setTitle(R.string.ws_tmdb_key).setView(in)
                                    .setPositiveButton(R.string.set_save, (d, x) -> {
                                        Tmdb.setKey(act, in.getText().toString().trim());
                                        // Movies made again with it: its rows and the starting collections
                                        host.hub().looksChanged();
                                        w.refresh();
                                    })
                                    .setNegativeButton(R.string.play_cancel, null).show();
                        });
                w.section("MDBList");
                final String mk = Mdblist.key(act);
                // never the whole key on screen: its end only
                w.button("mdblistkey", act.getString(R.string.ws_mdblist_key), act.getString(R.string.ws_mdblist_sub), mk.isEmpty() ? act.getString(R.string.ws_not_set)
                                : "…" + mk.substring(Math.max(0, mk.length() - 4)),
                        act.getString(R.string.ws_change), () -> {
                            final android.widget.EditText in = new android.widget.EditText(act);
                            in.setSingleLine(true);
                            in.setText(mk);
                            new android.app.AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                                    .setTitle(R.string.ws_mdblist_key).setView(in)
                                    .setPositiveButton(R.string.set_save, (d, x) -> {
                                        Mdblist.setKey(act, in.getText().toString().trim());
                                        w.refresh();
                                    })
                                    .setNegativeButton(R.string.play_cancel, null).show();
                        });
                break;
            }
            case "player": {
                w.heading(act.getString(R.string.ws_player), act.getString(R.string.ws_player_sub));
                w.section(act.getString(R.string.ws_playing));
                final String[] ways = {"internal", "external", "ask"};
                w.choices(PlayHub.PLAYER, act.getString(R.string.set_player), null,
                        new String[]{act.getString(R.string.play_player_internal), act.getString(R.string.play_player_external), act.getString(R.string.set_player_ask)},
                        Math.max(0, java.util.Arrays.asList(ways).indexOf(sp.getString(PlayHub.PLAYER, "internal"))), i -> sp.edit().putString(PlayHub.PLAYER, ways[i]).apply());
                hideControlsRow(w, sp);
                w.section(act.getString(R.string.ws_sound));
                final String[] codes = new String[SourceRules.LANGS.length + 1];
                final String[] names = new String[codes.length];
                codes[0] = "";
                names[0] = act.getString(R.string.ws_automatic);
                for (int i = 0; i < SourceRules.LANGS.length; i++) {
                    codes[i + 1] = SourceRules.LANGS[i];
                    names[i + 1] = PlayerSubs.name(act, SourceRules.LANGS[i]);
                }
                w.choices(PlayVideo.AUDIO_LANG, act.getString(R.string.ws_audio_lang), act.getString(R.string.ws_audio_lang_sub), names,
                        Math.max(0, java.util.Arrays.asList(codes).indexOf(sp.getString(PlayVideo.AUDIO_LANG, ""))), i -> sp.edit().putString(PlayVideo.AUDIO_LANG, codes[i]).apply());
                // a second language for each (the owner, 2026-12-05)
                w.choices(PlayVideo.AUDIO_LANG + "2", act.getString(R.string.ws_audio_lang2), act.getString(R.string.ws_audio_lang2_sub), names,
                        Math.max(0, java.util.Arrays.asList(codes).indexOf(sp.getString(PlayVideo.AUDIO_LANG + "2", ""))), i -> sp.edit().putString(PlayVideo.AUDIO_LANG + "2", codes[i]).apply());
                passRow(w, sp, "mpass");
                w.section(act.getString(R.string.pc_subs));
                w.choices(PlayVideo.SUB_LANG, act.getString(R.string.ws_sub_lang), act.getString(R.string.ws_sub_lang_sub), names,
                        Math.max(0, java.util.Arrays.asList(codes).indexOf(sp.getString(PlayVideo.SUB_LANG, ""))), i -> sp.edit().putString(PlayVideo.SUB_LANG, codes[i]).apply());
                w.choices(PlayVideo.SUB_LANG + "2", act.getString(R.string.ws_sub_lang2), act.getString(R.string.ws_sub_lang2_sub), names,
                        Math.max(0, java.util.Arrays.asList(codes).indexOf(sp.getString(PlayVideo.SUB_LANG + "2", ""))), i -> sp.edit().putString(PlayVideo.SUB_LANG + "2", codes[i]).apply());
                w.toggle(PlayVideo.SUB_FORCED, act.getString(R.string.ws_sub_forced), act.getString(R.string.ws_sub_forced_sub), sp.getBoolean(PlayVideo.SUB_FORCED, false),
                        on -> sp.edit().putBoolean(PlayVideo.SUB_FORCED, on).apply());
                w.toggle(PlayVideo.SUB_SDH, act.getString(R.string.ws_sub_sdh), act.getString(R.string.ws_sub_sdh_sub), sp.getBoolean(PlayVideo.SUB_SDH, false),
                        on -> sp.edit().putBoolean(PlayVideo.SUB_SDH, on).apply());
                w.toggle(PlayVideo.SUB_AUTO, act.getString(R.string.ws_sub_auto), act.getString(R.string.ws_sub_auto_sub), sp.getBoolean(PlayVideo.SUB_AUTO, false),
                        on -> sp.edit().putBoolean(PlayVideo.SUB_AUTO, on).apply());
                final PlayerSubs.Style st = PlayerSubs.style(act);
                String[] fonts = new String[PlayerSubs.FONT_NAMES.length];
                for (int i = 0; i < fonts.length; i++) fonts[i] = act.getString(PlayerSubs.FONT_NAMES[i]);
                w.choices("sub_font", act.getString(R.string.ws_sub_font), null, fonts, st.font, i -> {
                    st.font = i;
                    PlayerSubs.save(act, st);
                });
                w.stepper("sub_size", act.getString(R.string.ws_sub_size), null, String.valueOf(st.size), () -> {
                    st.size = Math.max(PlayerSubs.SIZE_MIN, st.size - 2);
                    PlayerSubs.save(act, st);
                }, () -> {
                    st.size = Math.min(PlayerSubs.SIZE_MAX, st.size + 2);
                    PlayerSubs.save(act, st);
                });
                w.dots("sub_color", act.getString(R.string.ws_sub_color), null, PlayerSubs.COLORS, st.color, i -> {
                    st.color = i;
                    PlayerSubs.save(act, st);
                });
                w.dots("sub_outline_color", act.getString(R.string.ps_outline_color), null, PlayerSubs.COLORS, st.outlineColor, i -> {
                    st.outlineColor = i;
                    PlayerSubs.save(act, st);
                });
                w.choices("sub_edge", act.getString(R.string.ws_sub_edge), act.getString(R.string.ws_sub_edge_sub),
                        new String[]{act.getString(R.string.ps_none), act.getString(R.string.ws_thin), act.getString(R.string.set_medium), act.getString(R.string.ws_thick)},
                        st.outline ? st.edge : 0, i -> {
                            st.outline = i > 0;
                            st.edge = i;
                            PlayerSubs.save(act, st);
                        });
                final int[] boxes = {0, 25, 50, 75};
                w.choices("sub_bg_alpha", act.getString(R.string.ws_sub_box), act.getString(R.string.ws_sub_box_sub), new String[]{act.getString(R.string.off), "25%", "50%", "75%"},
                        Math.max(0, indexOf(boxes, st.bgAlpha)), i -> {
                            st.bgAlpha = boxes[i];
                            st.bg = 9;
                            PlayerSubs.save(act, st);
                        });
                w.stepper("sub_pos", act.getString(R.string.ws_sub_pos), act.getString(R.string.ws_sub_pos_sub), st.pos == 0 ? act.getString(R.string.ws_bottom) : st.pos + "%", () -> {
                    st.pos = Math.max(0, st.pos - 2);
                    PlayerSubs.save(act, st);
                }, () -> {
                    st.pos = Math.min(40, st.pos + 2);
                    PlayerSubs.save(act, st);
                });
                w.section(act.getString(R.string.ws_reset_section));
                w.button("preset", act.getString(R.string.ws_reset_play), act.getString(R.string.ws_reset_play_sub), null, act.getString(R.string.ws_reset), () -> {
                    PlayerSubs.reset(act);
                    sp.edit().remove(PlayVideo.HIDE_MS).remove(PlayVideo.BUFFER_MS).remove(PlayVideo.AUDIO_LANG).remove(PlayVideo.SUB_LANG).remove(PlayVideo.SUB_AUTO)
                            .remove(PlayVideo.PASSTHROUGH).apply();
                    host.hud(R.drawable.ic_check, act.getString(R.string.ws_reset_done));
                    w.refresh();
                });
                break;
            }
            case "general": {
                w.heading(act.getString(R.string.ws_system), act.getString(R.string.ws_system_sub));
                w.section(act.getString(R.string.ws_cache));
                final int cw = Progress.all(act).size();
                w.button("cw", act.getString(R.string.ws_clear_cw), act.getString(R.string.ws_cw_clear_sub), cw == 0 ? act.getString(R.string.set_none) : String.valueOf(cw), act.getString(R.string.ws_clear), () -> {
                    if (cw == 0) return;
                    Progress.clear(act);
                    host.hud(R.drawable.ic_check, act.getString(R.string.set_cw_cleared));
                    w.refresh();
                });
                w.button("posters", act.getString(R.string.ws_clear_posters), act.getString(R.string.ws_clear_posters_sub), null, act.getString(R.string.ws_clear), () -> {
                    clearCache(act.getCacheDir());
                    host.hud(R.drawable.ic_check, act.getString(R.string.ws_cleared));
                });
                w.section(act.getString(R.string.ws_updates));
                w.button("upd", act.getString(R.string.ws_check_updates), "Lumen " + version(), null, act.getString(R.string.ws_check), () -> go("updates"));
                // Lumen closed and opened again, for when something seems stuck (the owner, 2026-12-14)
                w.button("restart", act.getString(R.string.ws_restart), act.getString(R.string.ws_restart_sub), null, act.getString(R.string.ws_restart_go), () -> {
                    android.content.Intent i = act.getPackageManager().getLaunchIntentForPackage(act.getPackageName());
                    if (i != null) {
                        i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK);
                        act.startActivity(i);
                    }
                    Runtime.getRuntime().exit(0);
                });
                break;
            }
            default:
                break;
        }
    }

    /** A guide's address to show: no login in it, no long query, just where it is and the file. */
    private static String shortGuide(String url) {
        String c = PlayNet.clean(url);
        int q = c.indexOf('?');
        String base = q > 0 ? c.substring(0, q) : c;
        return base.replaceFirst("^https?://", "");
    }

    private static int indexOf(int[] a, int v) {
        for (int i = 0; i < a.length; i++) if (a[i] == v) return i;
        return 0;
    }

    /** How long the player's controls stay up (shared by Live TV's and Movies' pages). */
    private void hideControlsRow(WideSettings w, final android.content.SharedPreferences sp) {
        final int[] hides = {1500, 3000, 4000, 6000, 10000};
        w.choices(PlayVideo.HIDE_MS, act.getString(R.string.ws_hide_controls), act.getString(R.string.ws_hide_controls_sub), new String[]{"1.5 s", "3 s", "4 s", "6 s", "10 s"},
                indexOf(hides, sp.getInt(PlayVideo.HIDE_MS, 4000)), i -> sp.edit().putInt(PlayVideo.HIDE_MS, hides[i]).apply());
    }

    private void passRow(WideSettings w, final android.content.SharedPreferences sp, String tag) {
        boolean on = sp.getBoolean(PlayVideo.PASSTHROUGH, false);
        w.toggle(tag, act.getString(R.string.set_passthrough), act.getString(on ? R.string.set_passthrough_on : R.string.set_passthrough_off), on,
                v -> sp.edit().putBoolean(PlayVideo.PASSTHROUGH, v).apply());
    }

    /** Saved pictures and pages, let go (they come back as they're needed). */
    private static void clearCache(java.io.File dir) {
        java.io.File[] fs = dir == null ? null : dir.listFiles();
        if (fs == null) return;
        for (java.io.File f : fs) {
            if (f.isDirectory()) clearCache(f);
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    private String version() {
        try {
            return act.getPackageManager().getPackageInfo(act.getPackageName(), 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    /** An overview row: its page shown, and its name at the left lit. */
    private void wideGo(String id) {
        if (wide == null) return;
        wide.show(id);
        wide.focusBody();
    }

    boolean isOpen() {
        return open && panel.getVisibility() == View.VISIBLE;
    }

    void open() {
        open = true;
        foundPage = null;
        if (page.equals("find")) city.setVisibility(View.GONE);
        page = "";
        entry = null;
        disarm();
        tvHomeCache = null;
        // a fresh visit starts at the top, not where the last one was scrolled to
        builtPage = "";
        scroll.scrollTo(0, 0);
        panel.animate().cancel();
        veil.animate().cancel();
        build();
        // the list comes in 24 dp from the right as the title slides in; LOW does it all in 200 ms
        boolean low = Ui.light;
        panel.setVisibility(View.VISIBLE);
        if (low) {
            // Light mode: frost arrives opaque on frame 0 as Home stops drawing behind it
            veil.setAlpha(1f);
            panel.setAlpha(1f);
        } else {
            veil.setAlpha(1f);
            panel.setAlpha(0f);
            panel.animate().alpha(1f).setStartDelay(0).setDuration(260).setInterpolator(Ui.SOFT).start();
        }
        head.setAlpha(0f);
        head.setTranslationX(-Ui.dp(20));
        head.animate().alpha(1f).translationX(0f).setStartDelay(low ? 0 : 40).setDuration(low ? Ui.LOW_SHEET_IN : 460).setInterpolator(Ui.EMPHASIZED).start();
        rows.setAlpha(0f);
        rows.setTranslationX(Ui.dp(24));
        rows.setTranslationY(0f);
        rows.animate().alpha(1f).translationX(0f).setStartDelay(low ? 0 : 40).setDuration(low ? Ui.LOW_SHEET_IN : Ui.DUR_PANEL).setInterpolator(Ui.EMPHASIZED).start();
        focusFirst();
    }

    /** The first row that takes focus: section labels don't. */
    private void focusFirst() {
        for (int i = 0; i < rows.getChildCount(); i++) if (rows.getChildAt(i).isFocusable() && rows.getChildAt(i).requestFocus()) return;
    }

    /**
     * Opened straight on {@code at} (a widget's "Choose cards" opens Widgets, the remote's profile
     * button Profiles): Back from that page leaves Settings, back to where you were, rather than
     * up to a main list you never saw. Pages further in still lead back to it first.
     */
    void open(String at) {
        open();
        // the problem report: its QR code and the phone page with Copy and Open a GitHub issue
        if (at.equals("trouble")) openTrouble();
        else if (at.equals("check")) openCheck();
        else go(at);
        entry = at;
    }

    /** The page Settings was opened straight on, or null. */
    private String entry;

    /** Straight to one page, as when Android's screensaver settings hand over to Aura. */
    void show(String p) {
        if (page.equals("find")) city.setVisibility(View.GONE);
        foundPage = null;
        go(p);
    }

    /** Opens straight to the app picker for a held remote button. */
    void openKeyPicker(int code, int scan) {
        newKey = new int[]{code, scan};
        open("keys");
    }

    /** Redraws the page on show, after something outside changed what it says. */
    void refresh() {
        catsEmpty.clear();
        if (isOpen()) build();
    }

    void close() {
        open = false;
        authToken = null;
        thumbs.clear();
        stopDrop();
        // closed while waiting for a remote button: the next press stays an ordinary one
        if (teachingKey || newKey != null) {
            teachingKey = false;
            newKey = null;
            HomeKeys.stopTeaching();
        }
        hideKeyboard();
        panel.animate().alpha(0f).setStartDelay(0).setDuration(Ui.CLOSE).setInterpolator(Ui.SOFT)
                .withEndAction(() -> {
                    if (!open) {
                        panel.setVisibility(View.GONE);
                        hideWide();
                    }
                }).start();
    }

    /** Back leaves the city field, then the hidden-apps page; returns false when the panel should close. */
    boolean back() {
        if (page.equals("find")) {
            city.setVisibility(View.GONE);
            hideKeyboard();
            page = "";
            build();
            slidePage(true);
            focusTag("find");
            return true;
        }
        if (foundPage != null && page.equals(foundPage) && city.getVisibility() != View.VISIBLE && newKey == null && !teachingKey) {
            // opened from the search: back to what it found
            foundPage = null;
            hideWide();
            showFind();
            slidePage(true);
            focusTag("find:" + foundAt);
            return true;
        }
        if (city.getVisibility() == View.VISIBLE) {
            city.setVisibility(View.GONE);
            hideKeyboard();
            build();
            return true;
        }
        if (wide != null) {
            // from a part back to Live TV's or Movies' list, on the part's row
            String part = wideFor != null && wideFor.contains(":") ? wideFor.substring(wideFor.indexOf(':') + 1) : "";
            hideWide();
            build();
            focusTag("wp:" + part);
            return true;
        }
        if (page.equals(entry) && !(page.equals("keys") && (newKey != null || teachingKey))) return false;
        if (page.equals("photos")) {
            // the photo list sits under From your phone, whose code stays on
            confirmPhoto = null;
            // the "Your photos" row is gone once the last one is removed: focus the first row instead
            go("drop");
            focusTag("photos");
            return true;
        }
        if (page.equals("widgets")) {
            go("home");
            focusTag("widgets");
            return true;
        }
        if (page.equals("cats")) {
            go("home");
            focusTag("cats");
            return true;
        }
        if (page.equals("debloat")) {
            dbConfirm = null;
            go("tv");
            focusTag("debloat");
            return true;
        }
        if (page.equals("cat")) {
            go("cats");
            focusTag("cat:" + catId);
            return true;
        }
        if (page.equals("sources")) {
            go("wallpaper");
            focusTag("sources");
            return true;
        }
        if (page.equals("monkeyphone")) {
            stopDrop();
            go("lights");
            focusTag("lt:alexa");
            return true;
        }
        if (page.equals("unsplashphone")) {
            stopDrop();
            go("sources");
            focusTag("src:unsplash");
            return true;
        }
        if (page.equals("art")) {
            // opened from an app's tile: back to the home screen, not Settings
            stopDrop();
            return false;
        }
        if (page.equals("pair")) {
            stopDrop();
            go("tv");
            focusTag("adb:pair");
            return true;
        }
        if (page.equals("genres") || page.equals("tmdbphone") || page.equals("tmdbauth")) {
            String was = page;
            if (was.equals("tmdbphone")) stopDrop();
            authToken = null;
            go("picks");
            focusTag(was.equals("genres") ? "pk:genres" : was.equals("tmdbphone") ? "pk:phone" : "pk:auth");
            return true;
        }
        if (page.equals("keys")) {
            if (newKey != null || teachingKey) {
                newKey = null;
                teachingKey = false;
                HomeKeys.stopTeaching();
                build();
                focusTag("keys:add");
                return true;
            }
            go("home");
            focusTag("keys");
            return true;
        }
        if (!page.isEmpty()) {
            String was = page;
            if (was.equals("drop") || was.equals("backup") || was.equals("trouble")) stopDrop();
            disarm();
            // a page General leads to: back to General, on its row (the owner, 2026-12-21)
            boolean underMore = java.util.Arrays.asList("wallpaper", "drop", "apps", "picks", "shield", "tv", "backup").contains(was);
            page = underMore ? "more" : "";
            build();
            // back on the main list, on the row that led to the page
            slidePage(true);
            focusTag(was.equals("apps") ? "hidden" : was);
            return true;
        }
        return false;
    }

    /**
     * Every "Press OK again" is forgotten. One armed on a page and left there must not fire on a
     * single press next time the page is seen, least of all Remove Aura or a profile's removal.
     */
    private void disarm() {
        confirmRetire = confirmRemove = confirmAdbOff = confirmSignOut = confirmClear = confirmClearTrouble = confirmCatDelete = false;
        confirmProfile = confirmPhoto = confirmKey = dbConfirm = null;
    }

    /** The keyboard for a field just shown, unless it was hidden again before this ran: on a TV it would take the remote. */
    private void keyboardFor(View v) {
        v.post(() -> {
            if (v.getVisibility() != View.VISIBLE || !v.hasFocus()) return;
            Compat.keyboard(v, true);
        });
    }

    /**
     * A setting with a few values: a list to pick one from, the one now marked, not OK stepping through them one by
     * one (the owner, 2026-12-21: going to another colour took passing every one).
     */
    private void choose(String title, String[] names, int at, TvPicker.Pick then) {
        TvPicker.show(act, title, names, Math.max(0, Math.min(names.length - 1, at)), then);
    }

    /** Where Background's list stands now: the photographs, a wallpaper, or a plain colour. */
    private int currentBg(int fondos) {
        if (Prefs.on(act, Prefs.BLACK)) return 1 + fondos + Math.max(0, Backdrop.solidIndex(act));
        String[] fc = Fondos.chosen(act);
        if (fc != null) for (int k = 0; k < fondos; k++) if (Fondos.ALL[k] == fc) return 1 + k;
        return 0;
    }

    /** Hidden ones brought back: one picked, or all of them, said as it's done. */
    private void bringBack(String title, final String key, final List<String> names, final String tag) {
        final String[] items = new String[names.size() + 1];
        items[0] = act.getString(R.string.set_show_them_all);
        for (int i = 0; i < names.size(); i++) items[i + 1] = act.getString(R.string.set_show_one, names.get(i));
        choose(title, items, 0, pw -> {
            android.content.SharedPreferences p = Prefs.of(act);
            java.util.Set<String> set = new java.util.HashSet<>(p.getStringSet(key, java.util.Collections.<String>emptySet()));
            if (pw == 0) set.clear();
            else set.remove(names.get(pw - 1));
            p.edit().putStringSet(key, set).apply();
            host.hud(R.drawable.ic_check, pw == 0 ? act.getString(R.string.set_shown_all) : act.getString(R.string.set_shown_one, names.get(pw - 1)));
            build();
            focusTag(tag);
        });
    }

    private String[] strs(int[] ids) {
        String[] out = new String[ids.length];
        for (int i = 0; i < ids.length; i++) out[i] = act.getString(ids[i]);
        return out;
    }

    /** Live TV's and Movies' player: Lumen's own, another app, or ask each time. */
    private void playerRow() {
        final String[] ways = {"internal", "external", "ask"};
        final int[] names = {R.string.play_player_internal, R.string.play_player_external, R.string.set_player_ask};
        String how = Prefs.of(act).getString(PlayHub.PLAYER, "internal");
        int at = Math.max(0, java.util.Arrays.asList(ways).indexOf(how));
        add(act.getString(R.string.set_player), act.getString(names[at]), PlayHub.PLAYER, () -> choose(act.getString(R.string.set_player), strs(names), at, w -> {
            Prefs.of(act).edit().putString(PlayHub.PLAYER, ways[w]).apply();
            build();
            focusTag(PlayHub.PLAYER);
        }));
    }

    /** Play's own page for a section (the lists and add-ons), from here. */
    private void openPlay(int section) {
        View from = act.getCurrentFocus();
        host.open(PlayHub.at(act, section), from != null ? from : rows);
    }

    private void go(String p) {
        disarm();
        if (page.equals("lights") && !p.equals("lights")) stopLights();
        // found on the main list, then somewhere else opened by hand: Back is its own again
        if ("".equals(foundPage) && !p.isEmpty()) foundPage = null;
        if (p.equals("tv")) tvHomeCache = null;
        if (p.equals("home") || p.equals("cats")) catsEmpty.clear();
        if (p.equals("apps")) inputNames.clear();
        boolean back = p.isEmpty() || page.equals("photos") && p.equals("drop")
                || (page.equals("widgets") || page.equals("keys") || page.equals("cats")) && p.equals("home")
                || page.equals("cat") && p.equals("cats")
                || page.equals("debloat") && p.equals("tv")
                || page.equals("pair") && p.equals("tv")
                || (page.equals("genres") || page.equals("tmdbphone") || page.equals("tmdbauth")) && p.equals("picks");
        page = p;
        build();
        slidePage(back);
        for (int i = 0; i < rows.getChildCount(); i++) {
            if (rows.getChildAt(i).isFocusable()) {
                rows.getChildAt(i).requestFocus();
                break;
            }
        }
    }

    // ---- pages -------------------------------------------------------------------------------

    /** A page pushed slides 24 dp in from the right, a page left from the left, in 200 ms on both tiers. */
    private void slidePage(boolean back) {
        if (!isOpen()) return;
        rows.setAlpha(0f);
        rows.setTranslationY(0f);
        rows.setTranslationX(Ui.dp(back ? -24 : 24));
        rows.animate().alpha(1f).translationX(0f).setStartDelay(0).setDuration(200).setInterpolator(Ui.EMPHASIZED).start();
    }

    /** Hidden inputs' names, asked of the TV once a visit to Hidden apps: each is a call into Android. */
    private final java.util.Map<String, String> inputNames = new java.util.HashMap<>();

    private void build() {
        // Live TV and Movies: in this same list, as Sports is, not a screen of their own (the owner, 2026-12-21:
        // "it should stay in Lumen's menu"); each part opens in the list's place (openPart)
        hideWide();
        String keep = focusedTag();
        final int sy = scroll.getScrollY();
        final boolean samePage = page.equals(builtPage);
        builtPage = page;
        rows.removeAllViews();
        if (!page.equals("photos")) thumbs.clear();
        note.setMaxLines(page.equals("updates") ? 18 : 4);
        // the release notes have the whole column to themselves
        help.setVisibility(page.equals("updates") ? View.GONE : View.VISIBLE);
        // the page's note only where it's the page's content (the release notes): no large heading otherwise
        note.setVisibility(page.equals("updates") ? View.VISIBLE : View.GONE);
        help.setText("");
        // a page shows its own icon over its title; the main page's follows the row in focus
        hero(page);
        if (page.equals("find")) {
            fillFound();
        } else if (page.equals("live")) {
            // only what's Live TV's own: no Lumen account, no Sports, no Playback (Movies has the player)
            add(act.getString(R.string.ws_sources), act.getString(R.string.set_n_lists, M3u.lists(act).size()), "wp:sources", () -> openPart("sources"));
            add(act.getString(R.string.ws_channels), act.getString(R.string.ws_channels_sub), "wp:channels", () -> openPart("channels"));
            add(act.getString(R.string.ws_guide), act.getString(R.string.ws_guide_sub), "wp:guide", () -> openPart("guide"));
        } else if (page.equals("movies")) {
            add(act.getString(R.string.ws_iptv), act.getString(IptvVod.addonsOff(act) ? R.string.ws_iptv_only : R.string.ws_iptv_both), "wp:iptv", () -> openPart("iptv"));
            add(act.getString(R.string.ws_look), "", "wp:look", () -> openPart("look"));
            add(act.getString(R.string.play_addons), act.getString(R.string.play_n_addons, Stremio.installed(act).size()), "wp:addons", () -> openPart("addons"));
            add(act.getString(R.string.ws_media), "", "wp:media", () -> openPart("media"));
            add(act.getString(R.string.ws_services), "", "wp:services", () -> openPart("services"));
            add(act.getString(R.string.ws_player), "", "wp:player", () -> openPart("player"));
            add(act.getString(R.string.ws_system), "", "wp:general", () -> openPart("general"));
        } else if (page.equals("apps")) {
            Ui.fit(title, act.getString(R.string.apps), Ui.dp(300), 52, 30);
            note.setText(act.getString(R.string.hidden_apps_leave_your_grid));
            // inputs hidden from home first (hold OK on an input's tile), by their name on this TV
            android.media.tv.TvInputManager tim = (android.media.tv.TvInputManager) act.getSystemService(android.content.Context.TV_INPUT_SERVICE);
            for (String h : Prefs.hidden(act)) {
                if (!h.startsWith("input:")) continue;
                String name = inputNames.get(h);
                if (name == null) {
                    android.media.tv.TvInputInfo info;
                    try {
                        info = tim == null ? null : tim.getTvInputInfo(h.substring(6));
                    } catch (RuntimeException e) {
                        info = null;
                    }
                    name = info != null ? String.valueOf(info.loadLabel(act)) : act.getString(R.string.an_input);
                    inputNames.put(h, name);
                }
                add(name, act.getString(R.string.hidden_ok_shows_it), h, () -> {
                    Prefs.hide(act, h, false);
                    host.applied("inputs");
                    build();
                });
            }
            for (AppRepo.App a : host.apps()) {
                boolean hidden = Prefs.hidden(act).contains(a.pkg);
                add(a.label, hidden ? act.getString(R.string.hidden) : act.getString(R.string.shown), "app:" + a.pkg, () -> {
                    Prefs.hide(act, a.pkg, !Prefs.hidden(act).contains(a.pkg));
                    host.applied("apps");
                    build();
                });
            }
        } else if (page.equals("home")) {
            Ui.fit(title, act.getString(R.string.home_screen), Ui.dp(300), 52, 30);
            note.setText(act.getString(R.string.how_your_apps_look_and));
            boolean tvos = Prefs.tvos(act);
            section(act.getString(R.string.look));
            // the two styles: Aura's own (sidebar, widgets, apps) or Apple TV's (apps alone on a dock)
            add(act.getString(R.string.style), tvos ? act.getString(R.string.tvos_apps_on_a_dock) : act.getString(R.string.aura_widgets_and_sidebar), "layout", () -> {
                Prefs.of(act).edit().putString(Prefs.LAYOUT, Prefs.tvos(act) ? "aura" : "tvos").remove(Prefs.TILE_STYLE).remove(Prefs.NAME_MODE).apply();
                host.applied("layout");
                build();
                focusTag("layout");
            });
            // the categories are All Apps' tabs: those it really shows, as one with nothing in it isn't one
            int shown = 0;
            for (Categories.Cat k : Categories.all(act)) if (!k.hidden && !catEmpty(k)) shown++;
            add(act.getString(R.string.categories), act.getResources().getQuantityString(R.plurals.n_tabs, shown, shown), "cats", () -> go("cats"));
            if (tvos) add(act.getString(R.string.sidebar), Prefs.dockSidebar(act) ? act.getString(R.string.slides_in_from_the_left) : act.getString(R.string.hidden_up_for_the_top), "dockside", () -> {
                Prefs.of(act).edit().putBoolean(Prefs.DOCK_SIDEBAR, !Prefs.dockSidebar(act)).apply();
                host.applied("layout");
                build();
                focusTag("dockside");
            });
            int si = java.util.Arrays.asList(Prefs.TILE_STYLES).indexOf(Prefs.tileStyle(act));
            add(act.getString(R.string.tiles), act.getString(Prefs.TILE_NAMES[Math.max(0, si)]), "tiles", () -> choose(act.getString(R.string.tiles), strs(Prefs.TILE_NAMES), si, w -> {
                // the grid changes straight away behind the panel
                Prefs.of(act).edit().putString(Prefs.TILE_STYLE, Prefs.TILE_STYLES[w]).apply();
                host.applied("tiles");
                build();
                focusTag("tiles");
            }));
            int gi = Math.max(0, Prefs.gridCols(act) - 5);
            add(act.getString(R.string.app_size), act.getString(Prefs.GRID_NAMES[gi]), "grid", () -> choose(act.getString(R.string.app_size), strs(Prefs.GRID_NAMES), gi, w -> {
                // the grid is laid out again behind the panel
                Prefs.of(act).edit().putInt(Prefs.GRID, Prefs.GRID_COLS[w]).apply();
                host.applied("apps");
                build();
                focusTag("grid");
            }));
            // the tvOS home is two rows, the rest in All Apps: only the Aura style's grid goes further
            if (!tvos) toggle(act.getString(R.string.apps_beyond_two_rows), Prefs.GRID_PAGES, act.getString(R.string.pages_to_the_side), act.getString(R.string.scroll_down), "apps");
            int ni = Math.max(0, java.util.Arrays.asList(Prefs.NAME_MODES).indexOf(Prefs.nameMode(act)));
            add(act.getString(R.string.app_names), act.getString(Prefs.NAME_LABELS[ni]), "names", () -> choose(act.getString(R.string.app_names), strs(Prefs.NAME_LABELS), ni, w -> {
                String next = Prefs.NAME_MODES[w];
                Prefs.of(act).edit().putString(Prefs.NAME_MODE, next).putBoolean(Prefs.NAMES_ALWAYS, "always".equals(next)).apply();
                host.applied("names");
                build();
                focusTag("names");
            }));
            toggle(act.getString(R.string.parallax_icons), Prefs.PARALLAX, act.getString(R.string.on), act.getString(R.string.off), "parallax");
            section(act.getString(R.string.what_shows));
            int hiddenW = Prefs.hiddenWidgets(act).size();
            boolean wShown = (!tvos || Prefs.dockWidgets(act)) && hiddenW < 3;
            // the plainest home: your apps and the wall, no widgets and no app cards (continue
            // watching, an app's rows); the two rows below still change each on its own
            boolean only = !wShown && !Prefs.on(act, Prefs.TOP_SHELF);
            add(act.getString(R.string.only_apps), only ? act.getString(R.string.on_nothing_but_your_apps) : act.getString(R.string.off), "onlyapps", () -> {
                boolean on = !only;
                android.content.SharedPreferences.Editor e = Prefs.of(act).edit().putBoolean(Prefs.TOP_SHELF, !on);
                if (tvos) e.putBoolean(Prefs.DOCK_WIDGETS, !on);
                if (!tvos || !on) {
                    java.util.Set<String> s = new java.util.HashSet<>();
                    if (on) java.util.Collections.addAll(s, HomeActivity.WIDGET_IDS);
                    e.putStringSet(Prefs.WIDGETS_HIDDEN, s);
                }
                e.apply();
                host.applied("shelf");
                host.applied("widgets");
                build();
                focusTag("onlyapps");
            });
            add(act.getString(R.string.widgets), !wShown ? act.getString(R.string.hidden_clean) : hiddenW == 0 ? act.getString(R.string.all_shown) : act.getString(R.string.n_of_3_shown, 3 - hiddenW), "widgets", () -> go("widgets"));
            // an app's own cards above it when it has focus (JioHotstar's rows, YouTube's videos); off for only apps
            toggle(tvos ? act.getString(R.string.app_cards) : act.getString(R.string.top_shelf), Prefs.TOP_SHELF, act.getString(R.string.on), act.getString(R.string.hidden_clean), "shelf");
            // Tonight's pick and Watch: films and series to choose from, not offered in a kids' profile.
            // Watch is a tile among the apps; switched off, nothing of it runs or is kept
            if (!Profiles.kids(act)) {
                toggle(act.getString(R.string.tonights_pick), Prefs.PICKS, act.getString(R.string.shown), act.getString(R.string.hidden_clean), "picks");
                toggle(act.getString(R.string.watch), Prefs.WATCH, act.getString(R.string.beta), act.getString(R.string.off), "watch");
                toggle(act.getString(R.string.play_setting), Prefs.PLAY, act.getString(R.string.on), act.getString(R.string.off), "play");
            }
            toggle(act.getString(R.string.live_picture_on_input_tiles), Prefs.INPUT_PREVIEW, act.getString(R.string.on), act.getString(R.string.off), "inputs");
            section(act.getString(R.string.speed));
            // stillness for slow TVs; Auto decides from the TV's memory and chip
            String lm = Perf.mode(act);
            add(act.getString(R.string.light_mode), lm.equals("auto") ? act.getString(R.string.auto_value, Perf.lowEnd(act) ? act.getString(R.string.on_for_this_tv) : act.getString(R.string.off_for_this_tv)) : lm.equals("on") ? act.getString(R.string.on) : act.getString(R.string.off), "light", () -> {
                String[] lnames = {act.getString(R.string.auto_value, Perf.lowEnd(act) ? act.getString(R.string.on_for_this_tv) : act.getString(R.string.off_for_this_tv)),
                        act.getString(R.string.on), act.getString(R.string.off)};
                choose(act.getString(R.string.light_mode), lnames, java.util.Arrays.asList(Perf.MODES).indexOf(Perf.mode(act)), w -> {
                String next = Perf.MODES[w];
                Runnable set = () -> {
                    Perf.set(act, next);
                    host.applied("light");
                    build();
                    focusTag("light");
                };
                // off on a TV that needs it: asked once more, kindly, before the stutter comes back
                if (next.equals("off") && Perf.lowEnd(act)) host.warnLightOff(set);
                else set.run();
                });
            });
            section(act.getString(R.string.remote));
            // switched by Aura where setup allowed it; elsewhere, Android's own Accessibility screen does it
            // how late the TV hands over remote releases while Aura watches the keys: some firmware adds a lot
            int lag = Prefs.device(act).getInt("keys_lag", 0);
            add(act.getString(R.string.home_button_in_apps), HomeKeys.on(act) ? act.getString(R.string.homekeys_on) + (lag >= 150 ? " · " + act.getString(R.string.remote_ms_late, lag) : "") : act.getString(R.string.off), "homekeys", () -> {
                if (!HomeKeys.set(act, !HomeKeys.on(act))) {
                    host.open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), panel);
                    return;
                }
                build();
                focusTag("homekeys");
            });
            // where Android sends Home to another launcher, the service can send it to Aura instead
            if (HomeKeys.on(act) && !HomeRole.held(act)) {
                add(act.getString(R.string.home_goes_to), HomeKeys.takeover(act) ? "Lumen" : HomeRole.other(act), "takeover", () -> {
                    HomeKeys.setTakeover(act, !HomeKeys.takeover(act));
                    build();
                    focusTag("takeover");
                });
            }
            // pictures need the service above, and Android 11
            if (android.os.Build.VERSION.SDK_INT >= 30 && HomeKeys.on(act)) {
                add(act.getString(R.string.pictures_in_the_switcher), Previews.on(act) ? act.getString(R.string.apps_as_you_left_them) : act.getString(R.string.off), "previews", () -> {
                    Previews.set(act, !Previews.on(act));
                    host.hud(R.drawable.ic_check, Previews.on(act) ? act.getString(R.string.kept_only_on_this_tv) : act.getString(R.string.pictures_deleted));
                    build();
                    focusTag("previews");
                });
            }
            if (HomeKeys.on(act)) {
                int n = HomeKeys.keys(act).size();
                add(act.getString(R.string.remote_buttons), n == 0 ? act.getString(R.string.give_a_button_an_app) : act.getResources().getQuantityString(R.plurals.buttons_with_apps, n, n), "keys", () -> go("keys"));
            }
        } else if (page.equals("profiles")) {
            Ui.fit(title, act.getString(R.string.profiles), Ui.dp(300), 52, 30);
            note.setText(act.getString(R.string.everyone_gets_their_own_app));
            String cur = Profiles.current(act);
            for (Profiles.Profile pr : Profiles.all(act)) {
                add(pr.name, pr.id.equals(cur) ? act.getString(R.string.in_use) : act.getString(R.string.switch_word), "pr:" + pr.id, () -> {
                    if (pr.id.equals(Profiles.current(act))) return;
                    Profiles.use(act, pr.id);
                    host.hud(R.drawable.ic_check, act.getString(R.string.hello_name, pr.name));
                    host.applied("profile");
                });
            }
            if (Profiles.all(act).size() < Profiles.MAX) add(act.getString(R.string.add_a_profile), act.getString(R.string.type_a_name), "pr:add", this::askProfile);
            // each one's name can change, the first one's too (the owner, 2026-12-14)
            for (Profiles.Profile pr : Profiles.all(act)) add(act.getString(R.string.profile_rename, pr.name), act.getString(R.string.type_a_name), "pr:ren:" + pr.id, () -> askRename(pr));
            // a profile for kids: grown-up things (Settings, hiding, uninstalling) ask for the parents' PIN
            for (Profiles.Profile pr : Profiles.all(act)) {
                if (Profiles.MAIN.equals(pr.id)) continue;
                add(act.getString(R.string.name_is_for_kids, pr.name), pr.kids ? act.getString(R.string.on_pin_for_grown_up) : act.getString(R.string.off), "pr:kids:" + pr.id, () -> {
                    if (!pr.kids && !Profiles.hasPin(act)) {
                        pinFor = pr.id;
                        askPin();
                        return;
                    }
                    Profiles.setKids(act, pr.id, !pr.kids);
                    build();
                    focusTag("pr:kids:" + pr.id);
                });
            }
            // a kids profile restored from a backup onto a TV with no PIN yet: the row is still the way to set one
            boolean anyKids = false;
            for (Profiles.Profile pr : Profiles.all(act)) anyKids |= pr.kids;
            if (Profiles.hasPin(act) || anyKids) add(act.getString(R.string.parents_pin), act.getString(Profiles.hasPin(act) ? R.string.change : R.string.set_one), "pr:pin", () -> {
                pinFor = null;
                askPin();
            });
            for (Profiles.Profile pr : Profiles.all(act)) {
                if (Profiles.MAIN.equals(pr.id)) continue;
                add(act.getString(R.string.remove_name, pr.name), ("pr:del:" + pr.id).equals(confirmProfile) ? act.getString(R.string.press_ok_again) : "", "pr:del:" + pr.id, () -> {
                    String tag = "pr:del:" + pr.id;
                    if (!tag.equals(confirmProfile)) {
                        confirmProfile = tag;
                        build();
                        return;
                    }
                    confirmProfile = null;
                    boolean wasCurrent = pr.id.equals(Profiles.current(act));
                    Profiles.remove(act, pr.id);
                    host.hud(R.drawable.ic_check, act.getString(R.string.name_removed, pr.name));
                    if (wasCurrent) host.applied("profile");
                    else {
                        build();
                        focusTag("pr:" + Profiles.current(act));
                    }
                });
            }
        } else if (page.equals("widgets")) {
            Ui.fit(title, act.getString(R.string.widgets), Ui.dp(300), 52, 30);
            note.setText(act.getString(R.string.widgets_note_1) + " "
                    + act.getString(R.string.widgets_note_2));
            boolean tvos = Prefs.tvos(act);
            java.util.Set<String> hidden = Prefs.hiddenWidgets(act);
            boolean anyOn = (!tvos || Prefs.dockWidgets(act)) && hidden.size() < HomeActivity.WIDGET_IDS.length;
            add(act.getString(R.string.show_widgets), anyOn ? act.getString(R.string.on) : act.getString(R.string.hidden_clean), "w:all", () -> {
                if (tvos) {
                    boolean turnOn = !anyOn;
                    Prefs.of(act).edit().putBoolean(Prefs.DOCK_WIDGETS, turnOn).apply();
                    if (turnOn && hidden.size() >= HomeActivity.WIDGET_IDS.length) {
                        Prefs.of(act).edit().putStringSet(Prefs.WIDGETS_HIDDEN, new java.util.HashSet<>()).apply();
                    }
                } else {
                    java.util.Set<String> s = new java.util.HashSet<>();
                    if (anyOn) java.util.Collections.addAll(s, HomeActivity.WIDGET_IDS);
                    Prefs.of(act).edit().putStringSet(Prefs.WIDGETS_HIDDEN, s).apply();
                }
                host.applied("widgets");
                build();
                focusTag("w:all");
            });
            for (int i : Prefs.widgetOrder(act)) {
                String id = HomeActivity.WIDGET_IDS[i];
                boolean shown = (!tvos || Prefs.dockWidgets(act)) && !hidden.contains(id);
                add(act.getString(HomeActivity.WIDGET_NAMES[i]), shown ? act.getString(R.string.shown) : act.getString(R.string.hidden), "w:" + id, () -> {
                    if (tvos && !Prefs.dockWidgets(act)) {
                        Prefs.of(act).edit().putBoolean(Prefs.DOCK_WIDGETS, true).apply();
                        Prefs.hideWidget(act, id, false);
                    } else {
                        Prefs.hideWidget(act, id, !Prefs.hiddenWidgets(act).contains(id));
                    }
                    host.applied("widgets");
                    build();
                    focusTag("w:" + id);
                });
            }
            toggle(act.getString(R.string.stack_pages), Prefs.STACK_AUTO, act.getString(R.string.turn_on_their_own), act.getString(R.string.stay_put), "stack");
            // the stack's extras: today's releases come from the country's schedule, not your account
            toggle(act.getString(R.string.new_today_on_your_apps), Prefs.STACK_NEW, act.getString(R.string.in_the_stack), act.getString(R.string.left_out), "cards");
            toggle(act.getString(R.string.suggested_apps), Prefs.STACK_APPS, act.getString(R.string.in_the_stack), act.getString(R.string.left_out), "cards");
            // cards turned down from the stack (hold OK on a card): all back at once
            int declined = Taste.declinedCount(act);
            if (declined > 0) add(act.getString(R.string.cards_you_turned_down), act.getString(R.string.n_ok_brings_them_back, declined), "w:forgive", () -> {
                Taste.forgive(act);
                host.applied("widgets");
                host.hud(R.drawable.ic_check, act.getString(R.string.theyre_back_in_the_stack));
                build();
            });
            add(act.getString(R.string.original_order), "", "w:reset", () -> {
                Prefs.setWidgetOrder(act, java.util.Arrays.asList(0, 1, 2));
                host.applied("widgets");
                build();
            });
        } else if (page.equals("shield")) {
            Ui.fit(title, act.getString(R.string.block_ads), Ui.dp(300), 52, 30);
            note.setText(act.getString(R.string.ad_and_tracker_servers_get));
            add(act.getString(R.string.block_ads), shieldNote != null ? shieldNote : Shield.on(act) ? act.getString(R.string.on) : act.getString(R.string.off), "shield:on", this::toggleShield);
            String current = Shield.host(act);
            boolean custom = true;
            for (String[] f : Shield.FILTERS) {
                if (f[0].equals(current)) custom = false;
                add(f[1], filterValue(f[0], Shield.about(act, f[0]), current), "dns:" + f[0], () -> pickFilter(f[0], f[1]));
            }
            add(act.getString(R.string.your_own_dns), custom ? filterValue(current, current, current) : act.getString(R.string.type_a_hostname), "dns:custom", this::askDns);
            add(act.getString(R.string.find_the_fastest), probing ? act.getString(R.string.measuring) : "", "dns:probe", this::findFastest);
            add(act.getString(R.string.wi_fi_dns_settings), act.getString(R.string.if_this_tv_ignores_private), "dns:wifi",
                    () -> host.open(new Intent(Settings.ACTION_WIFI_SETTINGS), panel));
        } else if (page.equals("live")) {
            Ui.fit(title, act.getString(R.string.play_live), Ui.dp(300), 52, 30);
            note.setText(act.getString(R.string.set_live_note));
            add(act.getString(R.string.set_lists), act.getString(R.string.set_n_lists, M3u.lists(act).size()), "lists", () -> openPlay(PlayHub.ADDONS));
            add(act.getString(R.string.set_guide_phone), act.getString(R.string.set_guide_phone_sub), "guidephone", () -> {
                View from = act.getCurrentFocus();
                host.open(PlayHub.at(act, PlayHub.ADDONS).putExtra(PlayHub.PHONE, true), from != null ? from : rows);
            });
            // the list's clean-up (was the tune icon beside the magnifier)
            add(act.getString(R.string.set_clean_list), act.getString(R.string.set_clean_list_sub), "cleanlist", () -> {
                View from = act.getCurrentFocus();
                host.open(PlayHub.at(act, PlayHub.LIVE).putExtra(PlayHub.CLEAN_EXTRA, true), from != null ? from : rows);
            });
            final boolean asList = LivePage.isList(act);
            add(act.getString(R.string.set_live_view), act.getString(asList ? R.string.set_view_list : R.string.set_view_grid), LivePage.VIEW, () -> {
                Prefs.of(act).edit().putString(LivePage.VIEW, asList ? "grid" : "list").apply();
                build();
                focusTag(LivePage.VIEW);
            });
            boolean clean = Prefs.of(act).getBoolean(Countries.CLEAN, true);
            add(act.getString(R.string.set_clean_names), act.getString(clean ? R.string.set_clean_on : R.string.off), Countries.CLEAN, () -> {
                Prefs.of(act).edit().putBoolean(Countries.CLEAN, !clean).apply();
                HomeFeeds.forget(HomeFeeds.LIVE);
                build();
                focusTag(Countries.CLEAN);
            });
            int hid = LivePage.hiddenCount(act);
            add(act.getString(R.string.live_hidden), hid == 0 ? act.getString(R.string.set_none) : act.getString(R.string.set_hidden_show, hid), "lhidden", () -> {
                if (hid == 0) return;
                LivePage.showAll(act);
                host.hud(R.drawable.ic_check, act.getString(R.string.live_shown_done));
                build();
                focusTag("lhidden");
            });
            add(act.getString(R.string.set_guides_now), act.getString(R.string.set_guides_sub), "guides", () -> {
                host.hud(R.drawable.ic_info, act.getString(R.string.set_guides_going));
                final android.content.Context app = act.getApplicationContext();
                new SafeThread(() -> {
                    for (M3u.Playlist pl : M3u.lists(app)) {
                        try {
                            Guide.ready(app, pl, true);
                        } catch (java.io.IOException | RuntimeException ignored) {
                        }
                    }
                }, "guides").start();
            });
            // Dolby sent to the TV as it is, or decoded here (steady: no black blinks as the TV changes mode)
            final boolean pass = Prefs.of(act).getBoolean(PlayVideo.PASSTHROUGH, false);
            add(act.getString(R.string.set_passthrough), act.getString(pass ? R.string.set_passthrough_on : R.string.set_passthrough_off), "pass", () -> {
                Prefs.of(act).edit().putBoolean(PlayVideo.PASSTHROUGH, !pass).apply();
                build();
                focusTag("pass");
            });
            // the player's name Lumen gives the server, as another app that works gives it
            final String own = Prefs.of(act).getString(PlayVideo.OWN_AGENT, "").trim();
            add(act.getString(R.string.ua_title), own.isEmpty() ? act.getString(R.string.ua_auto) : own, "ua", () -> {
                final android.widget.EditText in = new android.widget.EditText(act);
                in.setSingleLine(true);
                in.setText(own);
                in.setHint("VLC/3.0.20 LibVLC/3.0.20");
                new android.app.AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                        .setTitle(R.string.ua_title).setMessage(R.string.ua_body).setView(in)
                        .setPositiveButton(android.R.string.ok, (d, w) -> {
                            Prefs.of(act).edit().putString(PlayVideo.OWN_AGENT, in.getText().toString().trim()).apply();
                            build();
                            focusTag("ua");
                        })
                        .setNeutralButton(R.string.ua_auto, (d, w) -> {
                            Prefs.of(act).edit().remove(PlayVideo.OWN_AGENT).apply();
                            build();
                            focusTag("ua");
                        })
                        .setNegativeButton(R.string.play_cancel, null).show();
            });
            // what the server accepts: the account's answer, then one channel asked each way
            add(act.getString(R.string.ct_title), act.getString(R.string.ct_sub), "ctest", () -> {
                host.hud(R.drawable.ic_info, act.getString(R.string.ct_going));
                final android.content.Context app = act.getApplicationContext();
                new SafeThread(() -> {
                    final String out = ChannelTest.run(app);
                    act.runOnUiThread(() -> {
                        if (act.isFinishing()) return;
                        new android.app.AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                                .setTitle(R.string.ct_title).setMessage(out).setPositiveButton(android.R.string.ok, null).show();
                    });
                }, "channel test").start();
            });
            boolean sound = Prefs.of(act).getBoolean(GamePage.SOUND, false);
            add(act.getString(R.string.set_preview_sound), act.getString(sound ? R.string.on : R.string.set_muted), GamePage.SOUND, () -> {
                Prefs.of(act).edit().putBoolean(GamePage.SOUND, !sound).apply();
                build();
                focusTag(GamePage.SOUND);
            });
            boolean zap = Prefs.of(act).getBoolean(PlayVideo.UPDOWN, false);
            add(act.getString(R.string.set_updown), act.getString(zap ? R.string.set_updown_zap : R.string.set_updown_info), PlayVideo.UPDOWN, () -> {
                Prefs.of(act).edit().putBoolean(PlayVideo.UPDOWN, !zap).apply();
                build();
                focusTag(PlayVideo.UPDOWN);
            });
            playerRow();
        } else if (page.equals("sports")) {
            Ui.fit(title, act.getString(R.string.home_tab_sports), Ui.dp(300), 52, 30);
            note.setText(act.getString(R.string.set_sports_note));
            final android.content.SharedPreferences sp = Prefs.of(act);
            // how Sports looks, changed here with a picture of it at the left (the owner, 2026-12-21)
            section(act.getString(R.string.set_look));
            final boolean board = SportsBoard.on(act);
            add(act.getString(R.string.sl_page), act.getString(board ? R.string.sl_board : R.string.sl_classic), "sp:page", () -> {
                sp.edit().putString(SportsBoard.LOOK, board ? "classic" : "board").apply();
                build();
                focusTag("sp:page");
            });
            final String cards = sp.getString(SportsBoard.CARDS, "phone");
            final String[] cardKeys = {"phone", "rows", "colours"};
            final int[] cardNames = {R.string.sl_cards_phone, R.string.sl_cards_rows, R.string.sl_cards_colours};
            final int ci = Math.max(0, java.util.Arrays.asList(cardKeys).indexOf(cards));
            add(act.getString(R.string.sl_cards), act.getString(cardNames[ci]), "sp:cards", () -> choose(act.getString(R.string.sl_cards), strs(cardNames), ci, w -> {
                String next = cardKeys[w];
                sp.edit().putString(SportsBoard.CARDS, next).apply();
                SportsBoard.readCards(act);
                build();
                focusTag("sp:cards");
            }));
            final String[] sortKeys = {"mine", "time", "late", "league", "teams"};
            final int[] sortNames = {R.string.sort_mine, R.string.sort_time, R.string.sort_late, R.string.sort_league, R.string.sort_teams};
            final int so = Math.max(0, java.util.Arrays.asList(sortKeys).indexOf(sp.getString(SportsBoard.SORT, "mine")));
            add(act.getString(R.string.board_sort), act.getString(sortNames[so]), "sp:sort", () -> choose(act.getString(R.string.board_sort), strs(sortNames), so, w -> {
                sp.edit().putString(SportsBoard.SORT, sortKeys[w]).apply();
                build();
                focusTag("sp:sort");
            }));
            section(act.getString(R.string.sl_game));
            final boolean auto = sp.getBoolean(GamePage.AUTO, true);
            add(act.getString(R.string.ws_auto_preview), act.getString(auto ? R.string.on : R.string.off), "sp:auto", () -> {
                sp.edit().putBoolean(GamePage.AUTO, !auto).apply();
                build();
                focusTag("sp:auto");
            });
            // only on the wide page before, which Sports here doesn't open (the owner, 2026-12-27: it didn't show)
            final boolean straight = sp.getBoolean(GamePage.ADDON_AUTO, false);
            rowHelp.put(GamePage.ADDON_AUTO, act.getString(R.string.ws_addon_auto_sub));
            add(act.getString(R.string.ws_addon_auto), act.getString(straight ? R.string.on : R.string.off), GamePage.ADDON_AUTO, () -> {
                sp.edit().putBoolean(GamePage.ADDON_AUTO, !straight).apply();
                build();
                focusTag(GamePage.ADDON_AUTO);
            });
            final boolean skip = sp.getBoolean(GamePage.BACK_SPORTS, false);
            rowHelp.put(GamePage.BACK_SPORTS, act.getString(R.string.ws_back_sports_sub));
            add(act.getString(R.string.ws_back_sports), act.getString(skip ? R.string.on : R.string.off), GamePage.BACK_SPORTS, () -> {
                sp.edit().putBoolean(GamePage.BACK_SPORTS, !skip).apply();
                build();
                focusTag(GamePage.BACK_SPORTS);
            });
            section(act.getString(R.string.sl_lists));
            // each list asks which to bring back, not all at once with no word (the owner, 2026-12-21)
            final List<String> hidSports = new java.util.ArrayList<>(sp.getStringSet("sports_hidden", java.util.Collections.<String>emptySet()));
            add(act.getString(R.string.set_sports_hidden), hidSports.isEmpty() ? act.getString(R.string.set_none) : act.getString(R.string.set_hidden_show, hidSports.size()), "shidden", () -> {
                if (hidSports.isEmpty()) {
                    host.hud(R.drawable.ic_info, act.getString(R.string.set_nothing_hidden));
                    return;
                }
                bringBack(act.getString(R.string.set_sports_hidden), "sports_hidden", hidSports, "shidden");
            });
            final List<String> offComps = new java.util.ArrayList<>(sp.getStringSet("sports_off_leagues", java.util.Collections.<String>emptySet()));
            add(act.getString(R.string.set_comps_off), offComps.isEmpty() ? act.getString(R.string.set_none) : act.getString(R.string.set_comps_on_all, offComps.size()), "scomps", () -> {
                if (offComps.isEmpty()) {
                    host.hud(R.drawable.ic_info, act.getString(R.string.set_nothing_hidden));
                    return;
                }
                bringBack(act.getString(R.string.set_comps_off), "sports_off_leagues", offComps, "scomps");
            });
            // the sports in order: the list as it is now, the one picked goes first (it did nothing to be seen)
            final List<String> sportsNow = new java.util.ArrayList<>();
            for (String x : sp.getString("sports_order", "").split(",")) if (!x.isEmpty() && !sportsNow.contains(x)) sportsNow.add(x);
            for (String lg : Sports.leaguesInOrder(act)) {
                String spo = Sports.sportOf(lg);
                if (!spo.isEmpty() && !sportsNow.contains(spo)) sportsNow.add(spo);
            }
            final String[] sportNames = new String[sportsNow.size()];
            for (int i = 0; i < sportNames.length; i++) sportNames[i] = SportsPage.nameOf(act, sportsNow.get(i));
            add(act.getString(R.string.set_sports_order), TextUtils.join(", ", java.util.Arrays.copyOf(sportNames, Math.min(3, sportNames.length))) + (sportNames.length > 3 ? "…" : ""), "sorder",
                    () -> choose(act.getString(R.string.set_sports_first), sportNames, 0, pw -> {
                        List<String> now = new java.util.ArrayList<>(sportsNow);
                        String first = now.remove(pw);
                        now.add(0, first);
                        sp.edit().putString("sports_order", TextUtils.join(",", now)).apply();
                        build();
                        focusTag("sorder");
                    }));
            boolean sound = Prefs.of(act).getBoolean(GamePage.SOUND, false);
            add(act.getString(R.string.set_preview_sound), act.getString(sound ? R.string.on : R.string.set_muted), GamePage.SOUND, () -> {
                Prefs.of(act).edit().putBoolean(GamePage.SOUND, !sound).apply();
                build();
                focusTag(GamePage.SOUND);
            });
        } else if (page.equals("movies")) {
            Ui.fit(title, act.getString(R.string.home_tab_movies), Ui.dp(300), 52, 30);
            note.setText(act.getString(R.string.set_movies_note));
            // Look, as Vesper's Settings → Look
            section(act.getString(R.string.set_look));
            final android.content.SharedPreferences mp = Prefs.of(act);
            final int[] accNames = {R.string.acc_white, R.string.acc_red, R.string.acc_blue, R.string.acc_purple, R.string.acc_green, R.string.acc_orange, R.string.acc_pink};
            final int acc = Math.max(0, Math.min(accNames.length - 1, mp.getInt(PlayHub.ACCENT_KEY, 0)));
            add(act.getString(R.string.set_accent), act.getString(accNames[acc]), PlayHub.ACCENT_KEY, () -> choose(act.getString(R.string.set_accent), strs(accNames), acc, w -> {
                mp.edit().putInt(PlayHub.ACCENT_KEY, w).apply();
                build();
                focusTag(PlayHub.ACCENT_KEY);
            }));
            final boolean pure = mp.getBoolean(PlayHub.PURE_KEY, false);
            add(act.getString(R.string.set_pure_black), act.getString(pure ? R.string.on : R.string.off), PlayHub.PURE_KEY, () -> {
                mp.edit().putBoolean(PlayHub.PURE_KEY, !pure).apply();
                build();
                focusTag(PlayHub.PURE_KEY);
            });
            final String[] banners = {"changes", "still", "follow", "off"};
            final int[] bannerNames = {R.string.banner_changes, R.string.banner_still, R.string.banner_follow, R.string.off};
            final int bi = Math.max(0, java.util.Arrays.asList(banners).indexOf(PlayHub.banner(act)));
            add(act.getString(R.string.set_banner), act.getString(bannerNames[bi]), PlayHub.BANNER_KEY, () -> choose(act.getString(R.string.set_banner), strs(bannerNames), bi, w -> {
                mp.edit().putString(PlayHub.BANNER_KEY, banners[w]).apply();
                build();
                focusTag(PlayHub.BANNER_KEY);
            }));
            final boolean wide = mp.getString(PlayHub.CW_KEY, "wide").equals("wide");
            add(act.getString(R.string.cw_title), act.getString(wide ? R.string.cw_wide : R.string.cw_poster), PlayHub.CW_KEY, () -> {
                mp.edit().putString(PlayHub.CW_KEY, wide ? "poster" : "wide").apply();
                build();
                focusTag(PlayHub.CW_KEY);
            });
            final int[] cornerNames = {R.string.corners_square, R.string.corners_soft, R.string.corners_round};
            final int ci = Math.max(0, Math.min(2, mp.getInt(PlayHub.CORNERS_KEY, 1)));
            add(act.getString(R.string.set_corners), act.getString(cornerNames[ci]), PlayHub.CORNERS_KEY, () -> choose(act.getString(R.string.set_corners), strs(cornerNames), ci, w -> {
                mp.edit().putInt(PlayHub.CORNERS_KEY, w).apply();
                build();
                focusTag(PlayHub.CORNERS_KEY);
            }));
            final boolean soon = mp.getBoolean(PlayHub.SOON_KEY, true);
            add(act.getString(R.string.set_hide_soon), act.getString(soon ? R.string.on : R.string.off), PlayHub.SOON_KEY, () -> {
                mp.edit().putBoolean(PlayHub.SOON_KEY, !soon).apply();
                build();
                focusTag(PlayHub.SOON_KEY);
            });
            section(act.getString(R.string.set_media));
            if (AccountSync.ENABLED) add(act.getString(R.string.acct_title), AccountSync.signedIn(act) ? AccountSync.email(act) : act.getString(R.string.acct_sign_in), "maccount", () -> openPlay(PlayHub.ADDONS));
            add(act.getString(R.string.play_addons), act.getString(R.string.play_n_addons, Stremio.installed(act).size()), "addons", () -> openPlay(PlayHub.ADDONS));
            final int[] sizes = {92, 112, 132};
            final int[] names = {R.string.set_small, R.string.set_medium, R.string.set_large};
            int w = PlayHub.posterW(act), at = 1;
            for (int i = 0; i < sizes.length; i++) if (sizes[i] == w) at = i;
            final int now = at;
            add(act.getString(R.string.set_poster_size), act.getString(names[now]), PlayHub.POSTER_KEY, () -> choose(act.getString(R.string.set_poster_size), strs(names), now, pw -> {
                Prefs.of(act).edit().putInt(PlayHub.POSTER_KEY, sizes[pw]).apply();
                build();
                focusTag(PlayHub.POSTER_KEY);
            }));
            boolean named = Prefs.of(act).getBoolean(PlayHub.NAMES_KEY, true);
            add(act.getString(R.string.set_poster_names), act.getString(named ? R.string.shown : R.string.hidden_clean), PlayHub.NAMES_KEY, () -> {
                Prefs.of(act).edit().putBoolean(PlayHub.NAMES_KEY, !named).apply();
                build();
                focusTag(PlayHub.NAMES_KEY);
            });
            final int[] tries = {1, 2, 3, 5};
            int t = PlayVideo.sourcesTried(act), ti = 2;
            for (int i = 0; i < tries.length; i++) if (tries[i] == t) ti = i;
            final int tnow = ti;
            add(act.getString(R.string.set_sources_tried), act.getString(R.string.set_n_sources, t), PlayVideo.TRIED_KEY, () -> {
                String[] tn = new String[tries.length];
                for (int i = 0; i < tries.length; i++) tn[i] = act.getString(R.string.set_n_sources, tries[i]);
                choose(act.getString(R.string.set_sources_tried), tn, tnow, pw -> {
                    Prefs.of(act).edit().putInt(PlayVideo.TRIED_KEY, tries[pw]).apply();
                    build();
                    focusTag(PlayVideo.TRIED_KEY);
                });
            });
            // subtitles, as Vesper's: only the languages chosen, in their order, and so many per language
            final List<String> subLangs = PlayerSubs.chosen(act);
            StringBuilder ln = new StringBuilder();
            for (String k : subLangs) ln.append(ln.length() > 0 ? ", " : "").append(PlayerSubs.name(act, k));
            add(act.getString(R.string.set_sub_langs), subLangs.isEmpty() ? act.getString(R.string.set_sub_langs_all) : ln.toString(), PlayerSubs.LANGS, this::chooseSubLangs);
            final int[] mosts = {0, 1, 2, 3, 5, 10};
            int most = PlayerSubs.most(act), mi = 0;
            for (int i = 0; i < mosts.length; i++) if (mosts[i] == most) mi = i;
            final int mnow = mi;
            add(act.getString(R.string.set_sub_most), most == 0 ? act.getString(R.string.set_sub_most_all) : act.getString(R.string.set_sub_most_n, most), PlayerSubs.MOST, () -> {
                String[] mn = new String[mosts.length];
                for (int i = 0; i < mosts.length; i++) mn[i] = mosts[i] == 0 ? act.getString(R.string.set_sub_most_all) : act.getString(R.string.set_sub_most_n, mosts[i]);
                choose(act.getString(R.string.set_sub_most), mn, mnow, pw -> {
                    Prefs.of(act).edit().putInt(PlayerSubs.MOST, mosts[pw]).apply();
                    build();
                    focusTag(PlayerSubs.MOST);
                });
            });
            int cw = Progress.all(act).size();
            add(act.getString(R.string.cw_title), cw == 0 ? act.getString(R.string.set_none) : act.getString(R.string.set_cw_clear, cw), "cw", () -> {
                if (cw == 0) return;
                Progress.clear(act);
                host.hud(R.drawable.ic_check, act.getString(R.string.set_cw_cleared));
                build();
                focusTag("cw");
            });
            playerRow();
        } else if (page.equals("wallpaper")) {
            Ui.fit(title, act.getString(R.string.wallpaper), Ui.dp(300), 52, 30);
            note.setText(act.getString(R.string.photographs_that_follow_the_sky));
            // one choice for what's behind everything: the photographs, one of Lumen's wallpapers, or one plain
            // colour (the owner, 2026-12-21: Pure black apart from the wallpaper picked was confusing)
            final List<String> bgNames = new java.util.ArrayList<>();
            bgNames.add(act.getString(R.string.photographs));
            for (String[] f : Fondos.ALL) bgNames.add(f[1]);
            for (int id : Backdrop.SOLID_NAMES) bgNames.add(act.getString(id));
            final int fondos = Fondos.ALL.length;
            final int bgAt = currentBg(fondos);
            add(act.getString(R.string.wall_background), bgNames.get(bgAt), "photos", () -> choose(act.getString(R.string.wall_background),
                    bgNames.toArray(new String[0]), bgAt, pw -> {
                android.content.SharedPreferences.Editor ed = Prefs.of(act).edit();
                if (pw == 0) ed.putBoolean(Prefs.BLACK, false).putString(Fondos.KEY, "");
                else if (pw <= fondos) ed.putBoolean(Prefs.BLACK, false).putString(Fondos.KEY, Fondos.ALL[pw - 1][0]);
                else ed.putBoolean(Prefs.BLACK, true).putString(Fondos.KEY, "").putInt(Backdrop.SOLID, pw - 1 - fondos);
                ed.apply();
                host.applied("photos");
                build();
                focusTag("photos");
                // the preview again once the new picture is on (it stayed as it was: the owner, 2026-12-21)
                panel.postDelayed(this::previewAgain, 900);
                panel.postDelayed(this::previewAgain, 2500);
            }));
            if (!Prefs.on(act, Prefs.BLACK)) {
                String[] fondo = Fondos.chosen(act);
                if (fondo != null && fondo[3] != null && android.os.Build.VERSION.SDK_INT >= 21) {
                    toggle(act.getString(R.string.fondo_moving), Fondos.MOVE, act.getString(R.string.on), act.getString(R.string.fondo_still), "photos");
                }
            }
            if (!Prefs.on(act, Prefs.BLACK) && Fondos.chosen(act) == null) {
                toggle(act.getString(R.string.fresh_hd_photographs), Prefs.DAILY, act.getString(R.string.on), act.getString(R.string.off), "daily");
                if (Prefs.on(act, Prefs.DAILY)) {
                    List<String> on = Gallery.sources(act);
                    add(act.getString(R.string.photo_sources), on.isEmpty() ? act.getString(R.string.none_northern_lights_only) : act.getString(R.string.n_on, on.size()), "sources", () -> go("sources"));
                }
                toggle(act.getString(R.string.sky_moments), Prefs.MOMENTS, act.getString(R.string.on), act.getString(R.string.off), "moments");
                // how soft the photograph sits behind the grid while browsing
                toggle(act.getString(R.string.photo_sharpness), Prefs.PHOTO_SHARP, act.getString(R.string.sharp), act.getString(R.string.soft), "sharp");
            }
            // while a song plays and home rests: Apple's aerial videos behind a fuller player (Android 7+)
            if (android.os.Build.VERSION.SDK_INT >= 24) {
                add(act.getString(R.string.music_scenes), act.getString(R.string.with_data, act.getString(Prefs.on(act, Prefs.SCENES) ? R.string.music_scenes_on : R.string.off)), Prefs.SCENES, () -> {
                    Prefs.set(act, Prefs.SCENES, !Prefs.on(act, Prefs.SCENES));
                    // they stream: said once more as they come on, not only in small print
                    if (Prefs.on(act, Prefs.SCENES)) host.hud(R.drawable.ic_info, act.getString(R.string.aerials_use_data));
                    build();
                    focusTag(Prefs.SCENES);
                });
                if (Prefs.on(act, Prefs.SCENES)) {
                    // which aerials: all of them, or only landscapes, cities, space or underwater
                    final List<String> kinds = java.util.Arrays.asList(Aerials.KINDS);
                    add(act.getString(R.string.scenes_up), act.getString(Aerials.KIND_NAMES[kinds.indexOf(Aerials.kind(act))]), Prefs.SCENE_KIND, () -> choose(act.getString(R.string.scenes_up), strs(Aerials.KIND_NAMES), kinds.indexOf(Aerials.kind(act)), w -> {
                        Prefs.of(act).edit().putString(Prefs.SCENE_KIND, kinds.get(w)).apply();
                        build();
                        focusTag(Prefs.SCENE_KIND);
                    }));
                    boolean can = BeatGlow.allowed(act);
                    add(act.getString(R.string.beat_glow), !can ? act.getString(R.string.beat_glow_needs)
                            : Prefs.on(act, Prefs.BEAT) ? act.getString(R.string.on) : act.getString(R.string.off), Prefs.BEAT, () -> {
                        // reading the TV's sound needs a permission: setup grants it, or Android asks here
                        if (!BeatGlow.allowed(act)) act.requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, BEAT_ASK);
                        else Prefs.set(act, Prefs.BEAT, !Prefs.on(act, Prefs.BEAT));
                        build();
                        focusTag(Prefs.BEAT);
                    });
                }
            }
            // the screensaver's scene: the photographs, the quotes, or both by turns
            final List<String> modes = java.util.Arrays.asList(Prefs.SAVERS);
            String mode = Prefs.saver(act);
            String saverText = act.getString(Prefs.SAVER_NAMES[modes.indexOf(mode)])
                    + (mode.equals("auto") ? " · " + act.getString(Prefs.aerialSaver(act, mode) ? R.string.photos_aerials_quotes_by_turns
                    : R.string.photographs_and_quotes_by_turns) : "");
            add(act.getString(R.string.screensaver), Prefs.aerialSaver(act, mode) ? act.getString(R.string.with_data, saverText) : saverText, Prefs.SAVER, () -> {
                // aerials need Android 7: older TVs aren't offered them
                final List<String> can = new java.util.ArrayList<>();
                List<String> cn = new java.util.ArrayList<>();
                for (int i = 0; i < modes.size(); i++) {
                    if (android.os.Build.VERSION.SDK_INT < 24 && modes.get(i).startsWith("aerial")) continue;
                    can.add(modes.get(i));
                    cn.add(act.getString(Prefs.SAVER_NAMES[i]));
                }
                choose(act.getString(R.string.screensaver), cn.toArray(new String[0]), can.indexOf(Prefs.saver(act)), w -> {
                    String next = can.get(w);
                    Prefs.of(act).edit().putString(Prefs.SAVER, next).apply();
                    if (next.startsWith("aerial")) host.hud(R.drawable.ic_info, act.getString(R.string.aerials_use_data));
                    build();
                    focusTag(Prefs.SAVER);
                });
            });
            // Auto can take the aerials into its turns: asked for, as they stream
            if (mode.equals("auto") && android.os.Build.VERSION.SDK_INT >= 24) {
                boolean in = Prefs.on(act, Prefs.AERIALS_AUTO);
                add(act.getString(R.string.aerials_in_auto), act.getString(R.string.with_data, act.getString(in ? R.string.on : R.string.off)), Prefs.AERIALS_AUTO, () -> {
                    Prefs.set(act, Prefs.AERIALS_AUTO, !Prefs.on(act, Prefs.AERIALS_AUTO));
                    if (Prefs.on(act, Prefs.AERIALS_AUTO)) host.hud(R.drawable.ic_info, act.getString(R.string.aerials_use_data));
                    build();
                    focusTag(Prefs.AERIALS_AUTO);
                });
            }
            // on a hotspot or a capped plan the aerials stand aside unless you say otherwise
            if (android.os.Build.VERSION.SDK_INT >= 24 && (Prefs.aerialSaver(act, mode) || Prefs.on(act, Prefs.SCENES))) {
                toggle(act.getString(R.string.aerials_on_metered), Prefs.AERIALS_METERED, act.getString(R.string.on), act.getString(R.string.skipped_photos_show_instead), "saver");
            }
            // the TV's own screensaver settings, here instead of three menus deep in Android's
            if (Ambient.canSet(act)) {
                boolean mine = Ambient.chosen(act);
                add(act.getString(R.string.aura_as_the_screensaver), mine ? act.getString(R.string.on) : act.getString(R.string.off_another_one_is_chosen), "saver:use", () -> {
                    if (!Ambient.choose(act, !Ambient.chosen(act))) host.hud(R.drawable.ic_info, act.getString(R.string.the_tv_didnt_allow_that));
                    build();
                    focusTag("saver:use");
                });
                if (mine) {
                    add(act.getString(R.string.starts_after), Ambient.span(Ambient.startMs(act)), "saver:start", () -> {
                        Ambient.next(act, true, Ambient.startMs(act));
                        build();
                        focusTag("saver:start");
                    });
                }
                int off = Ambient.offMs(act);
                add(act.getString(R.string.tv_turns_off_after), (mine && off >= 0 && off < Ambient.startMs(act) ? act.getString(R.string.span_before_the_screensaver, Ambient.span(off)) : act.getString(R.string.span_without_use, Ambient.span(off))), "saver:off", () -> {
                    Ambient.next(act, false, Ambient.offMs(act));
                    build();
                    focusTag("saver:off");
                });
            } else {
                add(act.getString(R.string.aura_as_the_screensaver), Ambient.chosen(act) ? act.getString(R.string.on) : act.getString(android.os.Build.VERSION.SDK_INT >= 31 ? R.string.set_up_on_this_tv : R.string.choose_it_in_androids_settings), "saver:use", () -> {
                    // Google TV lists only its own there since Android 12: Lumen's comes with the setup instead
                    if (android.os.Build.VERSION.SDK_INT >= 31) {
                        go("tv");
                        return;
                    }
                    try {
                        host.open(new Intent(Settings.ACTION_DREAM_SETTINGS), panel);
                    } catch (RuntimeException e) {
                        host.open(new Intent(Settings.ACTION_SETTINGS), panel);
                    }
                });
            }
            add(act.getString(R.string.preview_the_screensaver), "", "saver:preview", () -> {
                try {
                    act.startActivity(new Intent(Intent.ACTION_MAIN).setClassName("com.android.systemui", "com.android.systemui.Somnambulator")
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (RuntimeException e) {
                    host.hud(R.drawable.ic_info, act.getString(R.string.this_tv_cant_preview_it));
                }
            });
        } else if (page.equals("updates")) {
            Ui.fit(title, act.getString(R.string.updates), Ui.dp(300), 52, 30);
            String mine = Updater.installed(act);
            switch (updateState) {
                case "checking":
                    note.setText(act.getString(R.string.looking_for_a_newer_aura));
                    break;
                case "available":
                case "downloading":
                    note.setText((installHint != null && !Updater.allowed(act) ? installHint + "\n\n" : "")
                            + act.getString(R.string.aura_version_is_out, release.version) + "\n\n" + release.notes);
                    break;
                case "error":
                    note.setText(updateNote);
                    break;
                default:
                    note.setText(act.getString(R.string.you_have_the_latest_aura));
            }
            add(act.getString(R.string.installed), mine, "u:mine", () -> { });
            if (release != null && (updateState.equals("available") || updateState.equals("downloading"))) {
                add(act.getString(R.string.install_name, release.version), updateState.equals("downloading") ? updateNote
                        : String.format(java.util.Locale.ROOT, "%.1f MB", release.size / 1048576f), "u:install", this::installUpdate);
            }
            if (!updateState.equals("checking") && !updateState.equals("downloading")) add(act.getString(R.string.check_again), "", "u:check", this::checkUpdate);
            // new versions some days before everyone, to find what's wrong with them first (the owner, 2026-12-25)
            final boolean early = Updater.early(act);
            rowHelp.put("u:early", act.getString(R.string.upd_early_help));
            add(act.getString(R.string.upd_early), act.getString(early ? R.string.upd_early_on : R.string.upd_early_off), "u:early", () -> {
                Prefs.device(act).edit().putBoolean(Updater.EARLY, !early).apply();
                checkUpdate();
            });
            // the way round a TV whose installer won't take Aura's own updates (seen on Fire TV)
            final Intent downloader = updateState.equals("error")
                    ? act.getPackageManager().getLaunchIntentForPackage("com.esaba.downloader") : null;
            if (downloader != null) add(act.getString(R.string.open_downloader), act.getString(R.string.type_the_code_4172997), "u:downloader",
                    () -> host.open(downloader.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), panel));
        } else if (page.equals("drop")) {
            Ui.fit(title, act.getString(R.string.from_your_phone), Ui.dp(300), 52, 30);
            note.setText(act.getString(R.string.point_your_phones_camera_at));
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(200));
            cl.bottomMargin = Ui.dp(8);
            // the page may have been left open past the phone page's idle time: a card again, with
            // the code the page still serves, rather than nothing to add
            if (dropCard == null) dropCard = dropCard(drop != null ? drop.url() : null);
            rows.addView(dropCard, cl);
            toggle(act.getString(R.string.show), Prefs.MINE_ONLY, act.getString(R.string.only_your_photos), act.getString(R.string.everything), "photos");
            int n = Mine.count(act), keeps = Mine.keep(act);
            if (n > 0) add(act.getString(R.string.your_photos), act.getString(R.string.n_of_m_on_the_tv, n, keeps), "photos", () -> {
                confirmPhoto = null;
                confirmClear = false;
                go("photos");
            });
            // how many the TV keeps before the phone page says it's full: as far as its storage allows
            add(act.getString(R.string.keep_up_to), act.getResources().getQuantityString(R.plurals.n_photos, keeps, keeps), "keep", () -> {
                // the next step up that the storage has room for, else round to the smallest
                int ceiling = Mine.keepCeiling(act), cur = Mine.keep(act), next = Mine.KEEP_CHOICES[0];
                for (int choice : Mine.KEEP_CHOICES) {
                    if (choice > cur && choice <= ceiling) {
                        next = choice;
                        break;
                    }
                }
                Mine.setKeep(act, next);
                build();
                focusTag("keep");
            });
        } else if (page.equals("photos")) {
            Ui.fit(title, act.getString(R.string.your_photos), Ui.dp(300), 52, 30);
            note.setText(act.getString(R.string.everything_sent_from_your_phone));
            org.json.JSONArray list = Mine.list(act);
            for (int i = 0; i < list.length(); i++) {
                org.json.JSONObject o = list.optJSONObject(i);
                final String id = o.optString("id");
                add(o.optString("title") + (o.optBoolean("gif") ? "  ·  " + act.getString(R.string.gif) : ""), id.equals(confirmPhoto) ? act.getString(R.string.press_ok_again) : act.getString(R.string.remove),
                        "p:" + id, thumbs.get(id), () -> {
                            if (!id.equals(confirmPhoto)) {
                                confirmPhoto = id;
                                build();
                                return;
                            }
                            confirmPhoto = null;
                            thumbs.remove(id);
                            Mine.remove(act, id);
                            host.applied("photos");
                            build();
                            if (Mine.count(act) == 0) back();
                            else if (act.getCurrentFocus() == null || act.getCurrentFocus().getParent() != rows) go("photos");
                        });
            }
            if (list.length() > 1) add(act.getString(R.string.remove_all), confirmClear ? act.getString(R.string.press_ok_again) : act.getResources().getQuantityString(R.plurals.n_photos, list.length(), list.length()), "clear", () -> {
                if (!confirmClear) {
                    confirmClear = true;
                    build();
                    return;
                }
                confirmClear = false;
                thumbs.clear();
                Mine.clear(act);
                host.applied("photos");
                back();
            });
        } else if (page.equals("picks")) {
            buildPicks();
        } else if (page.equals("genres")) {
            Ui.fit(title, act.getString(R.string.genres), Ui.dp(300), 52, 30);
            note.setText(act.getString(R.string.picks_come_from_any_of));
            java.util.Set<String> g = Picks.genres(act);
            add(act.getString(R.string.any_genre), g.isEmpty() ? act.getString(R.string.on) : "", "g:any", () -> {
                Picks.setGenres(act, new java.util.HashSet<>());
                tasteChanged();
            });
            for (Picks.Genre x : Picks.GENRES) {
                add(act.getString(x.name), g.contains(x.id) ? act.getString(R.string.on) : act.getString(R.string.off), "g:" + x.id, () -> {
                    java.util.Set<String> now = Picks.genres(act);
                    if (!now.remove(x.id)) now.add(x.id);
                    Picks.setGenres(act, now);
                    tasteChanged();
                });
            }
        } else if (page.equals("pair")) {
            Ui.fit(title, act.getString(R.string.wireless_debugging), Ui.dp(300), 52, 30);
            note.setText(act.getString(R.string.in_developer_options_switch_on));
            if (keyCard != null) rows.addView(keyCard, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(200)));
            add(act.getString(R.string.developer_options), "", "pair:dev", () -> host.open(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS), panel));
        } else if (page.equals("lumen")) {
            Ui.fit(title, act.getString(R.string.ls_title), Ui.dp(300), 52, 30);
            boolean in = LumenSync.signedIn(act);
            if (in) {
                StringBuilder who = new StringBuilder();
                for (String[] d : LumenSync.devices) who.append("\n•  ").append(d[0]);
                note.setText(act.getString(R.string.ls_connected, LumenSync.user(act), Math.max(1, LumenSync.devices.size())) + who);
                long last = Prefs.device(act).getLong("lumen_synced", 0);
                add(act.getString(R.string.ls_sync_now), last == 0 ? "" : act.getString(R.string.ls_last,
                        android.text.format.DateFormat.getTimeFormat(act).format(new java.util.Date(last))), "lumen:sync", () -> {
                    final android.content.Context app = act.getApplicationContext();
                    host.hud(R.drawable.ic_info, act.getString(R.string.ls_syncing));
                    new SafeThread(() -> {
                        final String err = LumenSync.sync(app);
                        act.runOnUiThread(() -> {
                            host.hud(err == null ? R.drawable.ic_check : R.drawable.ic_info, err == null ? act.getString(R.string.ls_synced) : err);
                            if (isOpen() && "lumen".equals(page)) build();
                        });
                    }, "sync").start();
                });
                // how Live TV's sharing last went: favourites, hidden channels, the countries' order
                add("Live TV shared", LiveShare.status.isEmpty() ? "not yet" : LiveShare.status, "lumen:live", () -> {
                    LiveShare.now();
                    host.hud(R.drawable.ic_info, act.getString(R.string.ls_syncing));
                    act.getWindow().getDecorView().postDelayed(() -> {
                        if (isOpen() && "lumen".equals(page)) build();
                    }, 4000);
                });
                add(act.getString(R.string.ls_sign_out), "", "lumen:out", () ->
                    new android.app.AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                            .setTitle(R.string.ls_sign_out).setMessage(R.string.ls_clean_body)
                            .setPositiveButton(R.string.ls_sign_out, (d, x) -> LumenSync.signOutClean(act))
                            .setNegativeButton(R.string.play_cancel, null).show());
            } else {
                note.setText(act.getString(R.string.ls_scan_note));
                if (keyCard != null) rows.addView(keyCard, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(200)));
                add(act.getString(R.string.ls_here), "", "lumen:here", this::lumenByHand);
                add(act.getString(R.string.ls_clean_title), act.getString(R.string.ls_clean_sub), "lumen:clean", () ->
                    new android.app.AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                            .setTitle(R.string.ls_clean_title).setMessage(R.string.ls_clean_only_body)
                            .setPositiveButton(R.string.ls_clean_title, (d, x) -> LumenSync.clean(act))
                            .setNegativeButton(R.string.play_cancel, null).show());
            }
        } else if (page.equals("mobile")) {
            Ui.fit(title, act.getString(R.string.mob_title), Ui.dp(300), 52, 30);
            note.setText(mobileCode != null ? act.getString(R.string.mob_note, mobileCode) : act.getString(R.string.connect_the_tv_to_wi));
            if (keyCard != null) rows.addView(keyCard, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(200)));
        } else if (page.equals("backup")) {
            Ui.fit(title, act.getString(R.string.your_setup), Ui.dp(300), 52, 30);
            note.setText(act.getString(R.string.save_your_profiles_app_order));
            if (keyCard != null) rows.addView(keyCard, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(200)));
        } else if (page.equals("lights")) {
            fillLights();
        } else if (page.equals("monkeyphone")) {
            Ui.fit(title, "Alexa", Ui.dp(300), 52, 30);
            if (keyCard != null) rows.addView(keyCard, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(200)));
        } else if (page.equals("check")) {
            Ui.fit(title, act.getString(R.string.cu_title), Ui.dp(300), 52, 30);
            boolean over = checked != null;
            // what it comes to, first; then each thing asked, the ones with something wrong marked
            add(over ? act.getString(CheckUp.sum(checked)) : act.getString(R.string.cu_going), "", "check:sum", () -> { });
            int k = 0;
            for (CheckUp.Line l : checking) {
                String tag = "check:" + k++;
                rowHelp.put(tag, l.name + ": " + l.said);
                add((l.how == CheckUp.OK ? "✓  " : l.how == CheckUp.WARN ? "!  " : "✕  ") + l.name, l.said, tag, () -> host.hud(l.how == CheckUp.OK ? R.drawable.ic_check : R.drawable.ic_info, l.name + ": " + l.said));
            }
            if (over) add(act.getString(R.string.check_again), "", "check:again", this::openCheck);
        } else if (page.equals("trouble")) {
            Ui.fit(title, act.getString(R.string.problem_reports), Ui.dp(300), 52, 30);
            boolean any = false;
            for (Trouble.Item i : troubles) any |= i.problem;
            note.setText((any ? "" : act.getString(R.string.nothing_has_gone_wrong) + "\n\n") + act.getString(R.string.when_something_goes_wrong_aura));
            if (keyCard != null) rows.addView(keyCard, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(200)));
            // the same in all three apps (the owner, 2026-12-25): the code beside it then goes straight to GitHub
            final boolean in = LumenSync.signedIn(act);
            rowHelp.put("trouble:send", act.getString(in ? R.string.send_report_help : R.string.send_report_sign));
            add(act.getString(R.string.send_report), !in ? act.getString(R.string.send_report_sign_short) : reportSaid == 0 ? "" : act.getString(reportSaid), "trouble:send", this::sendReport);
            // his account's alone: nobody else sees it, nor sends anything by itself (the owner, 2026-12-28)
            if (in && AutoReport.mine(act)) {
                final boolean auto = AutoReport.on(act);
                rowHelp.put("trouble:auto", act.getString(R.string.auto_report_help));
                add(act.getString(R.string.auto_report), act.getString(auto ? R.string.auto_report_on : R.string.auto_report_off), "trouble:auto", () -> {
                    AutoReport.set(act, !auto);
                    build();
                    focusTag("trouble:auto");
                });
            }
            // the problems themselves, the same one once: OK says the error; the whole of it is on the phone
            int shown = 0;
            for (Trouble.Item i : troubles) {
                if (!i.problem || shown == 6) continue;
                // where in Lumen first, so it shows before the message runs out of room
                String whole = (i.place().isEmpty() ? "" : i.place() + " · ") + i.first();
                String said = whole.length() > 140 ? whole.substring(0, 139) + "…" : whole;
                add(Trouble.title(act, i), i.seen(), "trouble:" + shown++, () -> host.hud(R.drawable.ic_info, said.isEmpty() ? i.kind : said));
            }
            if (!troubles.isEmpty()) add(act.getString(R.string.clear_them), confirmClearTrouble ? act.getString(R.string.press_ok_again) : "", "trouble:clear", () -> {
                if (!confirmClearTrouble) {
                    confirmClearTrouble = true;
                    build();
                    focusTag("trouble:clear");
                    return;
                }
                confirmClearTrouble = false;
                Trouble.clear(act);
                troubles = new java.util.ArrayList<>();
                host.hud(R.drawable.ic_check, act.getString(R.string.problem_reports_cleared));
                build();
            });
        } else if (page.equals("art")) {
            Ui.fit(title, artLabel, Ui.dp(300), 52, 30);
            note.setText(act.getString(R.string.your_own_picture_for_its));
            if (keyCard != null) rows.addView(keyCard, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(200)));
            if (Art.has(act, artPkg)) add(act.getString(R.string.use_the_apps_own), "", "art:reset", () -> {
                Art.remove(act, artPkg);
                host.hud(R.drawable.ic_check, act.getString(R.string.name_has_its_own_art_again, artLabel));
                host.applied("art");
                build();
            });
        } else if (page.equals("sources")) {
            Ui.fit(title, act.getString(R.string.photo_sources), Ui.dp(300), 52, 30);
            note.setText(act.getString(R.string.where_the_walls_photographs_come));
            toggle("Windows Spotlight", Prefs.SRC_SPOTLIGHT, act.getString(R.string.on), act.getString(R.string.off), "sources");
            toggle("Bing", Prefs.SRC_BING, act.getString(R.string.on), act.getString(R.string.off), "sources");
            toggle("Wikimedia Commons", Prefs.SRC_WIKIMEDIA, act.getString(R.string.on), act.getString(R.string.off), "sources");
            toggle(act.getString(R.string.wallhaven_nature), Prefs.SRC_WALLHAVEN, act.getString(R.string.on), act.getString(R.string.off), "sources");
            if (Gallery.unsplashKey(act).isEmpty()) {
                add("Unsplash", act.getString(R.string.needs_a_key_send_it), "src:unsplash", this::openUnsplashDrop);
            } else {
                toggle("Unsplash", Prefs.SRC_UNSPLASH, act.getString(R.string.on), act.getString(R.string.off), "sources");
                add(act.getString(R.string.unsplash_key), act.getString(R.string.saved_send_a_new_one), "src:key", this::openUnsplashDrop);
            }
        } else if (page.equals("unsplashphone")) {
            Ui.fit(title, act.getString(R.string.unsplash_key), Ui.dp(300), 52, 30);
            note.setText(act.getString(R.string.scan_the_code_then_paste));
            if (keyCard != null) rows.addView(keyCard, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(200)));
        } else if (page.equals("tmdbphone")) {
            Ui.fit(title, act.getString(R.string.tmdb_key), Ui.dp(300), 52, 30);
            note.setText(act.getString(R.string.scan_the_code_then_paste_2));
            if (keyCard != null) rows.addView(keyCard, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(200)));
        } else if (page.equals("tmdbauth")) {
            Ui.fit(title, act.getString(R.string.tmdb_account), Ui.dp(300), 52, 30);
            note.setText(act.getString(R.string.scan_the_code_sign_in));
            if (authCard != null) rows.addView(authCard, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(200)));
        } else if (page.equals("cats")) {
            Ui.fit(title, act.getString(R.string.categories), Ui.dp(300), 52, 30);
            note.setText(act.getString(R.string.categories_note));
            for (Categories.Cat k : Categories.all(act)) {
                final String id = k.id;
                add(Categories.name(act, k), k.hidden ? act.getString(R.string.hidden) : catEmpty(k) ? act.getString(R.string.empty_not_shown) : act.getString(Categories.sortName(k.sort)), "cat:" + id, () -> {
                    catId = id;
                    confirmCatDelete = false;
                    go("cat");
                });
            }
        } else if (page.equals("cat")) {
            buildCategory();
        } else if (page.equals("debloat")) {
            buildDebloat();
        } else if (page.equals("tv")) {
            buildTv();
        } else if (page.equals("keys")) {
            buildKeys();
        } else {
            // the main list short (the owner, 2026-12-21): the account, Live TV, Movies, Sports, All apps, then one
            // "General" page with the rest of the TV's settings, and Lumen's own at the foot
            final boolean more = page.equals("more");
            Ui.fit(title, act.getString(more ? R.string.set_general : R.string.settings), Ui.dp(300), 52, 30);
            Weather.Now w = Weather.now(act);
            note.setText(act.getString(more ? R.string.set_general_note : R.string.changes_apply_at_once_everything));
            if (!more) {
            // any setting by a word near its name (the owner, 2026-12-25)
            add(act.getString(R.string.find_setting), "", "find", this::openFind);
            // the Lumen account first of all (owner, 2026-11-29)
            add(act.getString(R.string.ls_title), LumenSync.signedIn(act)
                    ? act.getString(R.string.ls_on_as, LumenSync.user(act), Math.max(1, LumenSync.devices.size()))
                    : act.getString(R.string.ls_off), "lumen", this::openLumen);
            // who's watching, right under the account, to change it from the top (owner, 2026-12-03)
            add(act.getString(R.string.profile), Profiles.name(act), "profiles", host::whoIsWatching);
            // no "The same on all my devices": everything is (the owner, 2026-12-22)
            // the one setting that makes the others work, first and set apart (not in a kids' profile)
            // Set up on this TV left the top of Settings (owner, 2026-11-28): it stays under This TV
            // only while Android still sends Home to another launcher: Android asks, or (Google TV,
            // Fire TV, which keep Home whatever is chosen) the Home button service takes it over
            // once Home opens Lumen the row goes: nothing to change (the owner, 2026-12-21)
            if (!HomeRole.held(act) && !(HomeKeys.on(act) && HomeKeys.takeover(act))) {
                boolean taken = false;
                add(act.getString(R.string.home_button), taken ? act.getString(R.string.opens_aura) : act.getString(R.string.opens_name_ok_to_change, HomeRole.other(act)), "role", () -> {
                    // where only setup can take Home over, straight to the page that does it
                    if (HomeRole.needsSetup(act) && !HomeKeys.set(act, true) && !HomeRole.byHand(act)) {
                        go("tv");
                        return;
                    }
                    String m = HomeRole.make(act);
                    if (m != null) host.hud(m.equals(act.getString(R.string.home_now_opens_aura)) || m.equals(act.getString(R.string.home_already_opens_aura))
                            ? R.drawable.ic_check : R.drawable.ic_info, m);
                    build();
                    focusTag("role");
                });
            }
            // Live TV and Movies, as Vesper's settings have them, here with everything else
            if (!Profiles.kids(act)) {
                section(act.getString(R.string.set_play_section));
                add(act.getString(R.string.play_live), act.getString(R.string.set_n_lists, M3u.lists(act).size()), "live", () -> go("live"));
                add(act.getString(R.string.home_tab_movies), act.getString(R.string.play_n_addons, Stremio.installed(act).size()), "movies", () -> go("movies"));
                add(act.getString(R.string.home_tab_sports), act.getString(R.string.set_sports_sub), "sports", () -> go("sports"));
                if (Lights.can()) add(act.getString(R.string.lt_title), act.getString(Lights.any(act) ? R.string.on : R.string.lt_row), "lights", () -> go("lights"));
                // All apps' own look, apart (the owner, 2026-12-21)
                add(act.getString(R.string.set_all_apps), act.getString(R.string.name_tiles, act.getString(Prefs.TILE_NAMES[Math.max(0, java.util.Arrays.asList(Prefs.TILE_STYLES).indexOf(Prefs.tileStyle(act)))])), "home", () -> go("home"));
                if (AccountSync.ENABLED) add(act.getString(R.string.acct_title), AccountSync.signedIn(act) ? AccountSync.email(act) : act.getString(R.string.acct_sign_in), "account", () -> {
                    go("live");
                    wideGo("account");
                });
            }
            // everything else in one page
            add(act.getString(R.string.set_general), act.getString(R.string.set_general_sub), "more", () -> go("more"));
            }
            if (more) {
            section(act.getString(R.string.you));
            // Lumen's own colour, orange unless another is picked: everything orange takes it (the owner, 2026-12-21)
            add(act.getString(R.string.tint_title), act.getString(Tint.NAMES[Tint.index()]), "tint", () -> choose(act.getString(R.string.tint_title), strs(Tint.NAMES), Tint.index(), pw -> {
                Tint.set(act, Tint.COLOURS[pw]);
                host.applied("tint");
                build();
                focusTag("tint");
            }));
            add(act.getString(R.string.wallpaper), Prefs.on(act, Prefs.BLACK) ? act.getString(Backdrop.SOLID_NAMES[Backdrop.solidIndex(act)]) : Fondos.name(act), "wallpaper", () -> go("wallpaper"));
            int mine = Mine.count(act);
            add(act.getString(R.string.from_your_phone), mine > 0 ? act.getString(R.string.n_of_m_on_the_tv, mine, Mine.keep(act)) : act.getString(R.string.photos_gifs_apps), "drop", this::openDrop);
            toggle(act.getString(R.string.play_from_phones_pcs), Prefs.DLNA, act.getString(R.string.on_dlna), act.getString(R.string.off), "dlna");
            section(act.getString(R.string.home_screen_2));
            add(act.getString(R.string.hidden_apps), String.valueOf(Prefs.hidden(act).size()), "hidden", () -> go("apps"));
            if (!Profiles.kids(act)) add(act.getString(R.string.tonights_pick), !Prefs.on(act, Prefs.PICKS) ? act.getString(R.string.off) : Picks.tmdb(act) ? picksSummary() : act.getString(R.string.shows_value, Picks.genreSummary(act)),
                    "picks", () -> go("picks"));
            toggle(act.getString(R.string.weather), Prefs.WEATHER, act.getString(R.string.on), act.getString(R.string.off), "weather");
            boolean manual = Prefs.device(act).getBoolean("geo_manual", false);
            String place = w != null && !w.city.isEmpty() ? w.city : act.getString(R.string.not_found_yet);
            add(act.getString(R.string.weather_city), manual ? place : act.getString(R.string.auto_value, place), "city", this::askCity);
            // Auto by the TV's country, or set: OK goes round the three
            String u = Weather.unit(act);
            add(act.getString(R.string.temperature), u.equals("c") ? act.getString(R.string.celsius_c) : u.equals("f") ? act.getString(R.string.fahrenheit_f)
                    : act.getString(R.string.auto_value, Weather.fahrenheit(act) ? "°F" : "°C"), "wx:unit", () -> choose(act.getString(R.string.temperature),
                    new String[]{act.getString(R.string.auto_value, Weather.fahrenheit(act) ? "°F" : "°C"), act.getString(R.string.celsius_c), act.getString(R.string.fahrenheit_f)},
                    java.util.Arrays.asList(Weather.UNITS).indexOf(Weather.unit(act)), wi -> {
                String next = Weather.UNITS[wi];
                Prefs.device(act).edit().putString(Weather.UNIT, next).apply();
                // fetched again in the new unit straight away (temperatures and wind alike)
                host.applied("weather");
                build();
                focusTag("wx:unit");
            }));
            if (manual) add(act.getString(R.string.use_my_connections_city), "", "auto", () -> {
                Prefs.device(act).edit().putBoolean("geo_manual", false).putLong("geo_at", 0).putLong("wx_at", 0).apply();
                host.applied("weather");
                build();
            });
            section(act.getString(R.string.this_tv));
            // Private DNS arrived with Android 9: older TVs don't get the row at all
            if (android.os.Build.VERSION.SDK_INT >= 28) add(act.getString(R.string.block_ads), Shield.on(act) ? act.getString(R.string.on_value, Shield.name(act)) : act.getString(R.string.off), "shield", () -> go("shield"));
            if (!Profiles.kids(act)) add(act.getString(R.string.set_up_on_this_tv), act.getString(Adb.on(act) ? R.string.setup_card_done_pill : R.string.setup_card_start), "tv", () -> go("tv"));
            add(act.getString(R.string.animations), animLabel(), "anim", this::cycleAnim);
            add(act.getString(R.string.android_settings), "", "android", () -> host.open(new Intent(Settings.ACTION_SETTINGS), panel));
            add(act.getString(R.string.your_setup), act.getString(R.string.save_to_your_phone_or), "backup", this::openBackup);
            }
            if (!more) {
            section("LUMEN");
            rowHelp.put("check", act.getString(R.string.cu_help));
            add(act.getString(R.string.cu_title), act.getString(R.string.cu_sub), "check", this::openCheck);
            int problems = Trouble.count(act);
            add(act.getString(R.string.problem_reports), problems == 0 ? act.getString(R.string.none_lately) : act.getResources().getQuantityString(R.plurals.n_notes_read_on_your_phone, problems, problems),
                    "trouble", this::openTrouble);
            String waiting = Updater.pending(act);
            add(act.getString(R.string.updates), waiting != null ? act.getString(R.string.aura_version_is_ready, waiting) : act.getString(R.string.version_name, Updater.installed(act)), "updates", () -> {
                // opening it counts as seen: the red dots go
                Updater.seen(act);
                host.applied("update");
                go("updates");
                checkUpdate();
            });
            if (reading == null && Updater.unseen(act)) {
                View dot = HomeActivity.redDot(act);
                dot.setVisibility(View.VISIBLE);
                FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(Ui.dp(7), Ui.dp(7), Gravity.START | Gravity.CENTER_VERTICAL);
                dl.leftMargin = Ui.dp(5);
                ((FrameLayout) rows.getChildAt(rows.getChildCount() - 1)).addView(dot, dl);
            }
            // Lumen closed and opened again, above taking it off the TV (the owner, 2026-12-14)
            add(act.getString(R.string.ws_restart), act.getString(R.string.ws_restart_sub), "restart", () -> {
                android.content.Intent i = act.getPackageManager().getLaunchIntentForPackage(act.getPackageName());
                if (i != null) {
                    i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    act.startActivity(i);
                }
                Runtime.getRuntime().exit(0);
            });
            add(act.getString(R.string.remove_aura), confirmRemove ? act.getString(R.string.press_ok_again) : act.getString(R.string.puts_the_tv_back_first), "remove", this::removeAura);
            }
        }
        if (keep != null) {
            boolean kept = false;
            for (int i = 0; i < rows.getChildCount(); i++) if (keep.equals(rows.getChildAt(i).getTag())) kept = rows.getChildAt(i).requestFocus();
            if (!kept && isOpen()) focusFirst();
        }
        if (samePage && sy > 0) scroll.post(() -> scroll.scrollTo(0, sy));
        else if (!samePage && sy > 0) scroll.scrollTo(0, 0);
    }

    // ---- tonight's pick -------------------------------------------------------------------------

    private boolean picksBusy, picksAgain, confirmSignOut;
    private View keyCard, authCard;
    private String authToken;
    private final Runnable picksLater = this::refreshPicks;

    /** "Trending this week · films and shows", "Your TMDB watchlist", "Top rated · shows". */
    private String picksSummary() {
        String src = Picks.source(act);
        if (src.equals("watchlist")) return act.getString(R.string.your_tmdb_watchlist);
        String what = act.getString(Picks.KIND_WORDS[java.util.Arrays.asList(Picks.KINDS).indexOf(Picks.kind(act))]);
        return act.getString(Picks.SOURCE_NAMES[java.util.Arrays.asList(Picks.SOURCES).indexOf(src)]) + " · " + what;
    }

    /** Where picks come from, what kind, which genres, how good, how new: OK on each changes it. */
    private void buildPicks() {
        Ui.fit(title, act.getString(R.string.tonights_pick), Ui.dp(300), 52, 30);
        boolean tmdb = Picks.tmdb(act), on = Prefs.on(act, Prefs.PICKS);
        note.setText(tmdb ? act.getString(R.string.films_and_shows_from_tmdb)
                : act.getString(R.string.top_rated_shows_from_tvmaze));
        add(act.getString(R.string.tonights_pick), on ? act.getString(R.string.on) : act.getString(R.string.off), Prefs.PICKS, () -> {
            Prefs.set(act, Prefs.PICKS, !Prefs.on(act, Prefs.PICKS));
            host.applied("picks");
            build();
        });
        if (on) {
            String src = Picks.source(act);
            if (tmdb) {
                add(act.getString(R.string.from), act.getString(Picks.SOURCE_NAMES[java.util.Arrays.asList(Picks.SOURCES).indexOf(src)]), "pk:src", () -> {
                    final List<String> can = new java.util.ArrayList<>(java.util.Arrays.asList("top", "trending"));
                    if (Picks.signedIn(act)) can.add("watchlist");
                    String[] cn = new String[can.size()];
                    for (int i = 0; i < cn.length; i++) cn[i] = act.getString(Picks.SOURCE_NAMES[java.util.Arrays.asList(Picks.SOURCES).indexOf(can.get(i))]);
                    choose(act.getString(R.string.from), cn, can.indexOf(Picks.source(act)), w -> {
                        Prefs.device(act).edit().putString(Picks.SOURCE, can.get(w)).apply();
                        tasteChanged();
                    });
                });
                int k = java.util.Arrays.asList(Picks.KINDS).indexOf(Picks.kind(act));
                add(act.getString(R.string.films_or_shows), act.getString(Picks.KIND_NAMES[k]), "pk:kind", () -> choose(act.getString(R.string.films_or_shows), strs(Picks.KIND_NAMES), k, w -> {
                    Prefs.device(act).edit().putString(Picks.KIND, Picks.KINDS[w]).apply();
                    tasteChanged();
                }));
            }
            // your watchlist is yours as it is: no filters on it
            if (!src.equals("watchlist")) {
                add(act.getString(R.string.genres), Picks.genreSummary(act), "pk:genres", () -> go("genres"));
                // trending is what's popular this week, whatever it's rated
                if (src.equals("top")) {
                    float r = Picks.rating(act);
                    add(act.getString(R.string.rated_at_least), String.format(java.util.Locale.getDefault(), "★ %.1f", r), "pk:rating", () -> {
                        int at = 0;
                        String[] rn = new String[Picks.RATINGS.length];
                        for (int i = 0; i < Picks.RATINGS.length; i++) {
                            if (Math.abs(Picks.RATINGS[i] - r) < 0.01f) at = i;
                            rn[i] = String.format(java.util.Locale.getDefault(), "★ %.1f", Picks.RATINGS[i]);
                        }
                        choose(act.getString(R.string.rated_at_least), rn, at, w -> {
                            Prefs.device(act).edit().putFloat(Picks.RATING, Picks.RATINGS[w]).apply();
                            tasteChanged();
                        });
                    });
                }
                int e = java.util.Arrays.asList(Picks.ERAS).indexOf(Picks.era(act));
                add(act.getString(R.string.years), act.getString(Picks.ERA_NAMES[e]), "pk:era", () -> choose(act.getString(R.string.years), strs(Picks.ERA_NAMES), e, w -> {
                    Prefs.device(act).edit().putString(Picks.ERA, Picks.ERAS[w]).apply();
                    tasteChanged();
                }));
                if (tmdb && src.equals("top")) {
                    add(act.getString(R.string.only_whats_on_my_apps), Picks.myApps(act) ? act.getString(R.string.on) : act.getString(R.string.off), "pk:apps", () -> {
                        Prefs.device(act).edit().putBoolean(Picks.MY_APPS, !Picks.myApps(act)).apply();
                        tasteChanged();
                    });
                }
            }
            int n = Picks.count(act);
            add(act.getString(R.string.find_new_picks), picksBusy ? act.getString(R.string.finding) : n == 0 ? act.getString(R.string.none_match_try_fewer_limits) : n > 0 ? act.getString(R.string.n_ready, n) : "",
                    "pk:now", this::refreshPicks);
        }
        add(act.getString(R.string.tmdb_key), tmdb ? act.getString(R.string.set_ok_to_change) : act.getString(R.string.optional_free_at_themoviedb_org), "pk:key", this::askTmdb);
        add(act.getString(R.string.paste_the_key_from_your), "", "pk:phone", this::openKeyDrop);
        if (tmdb) {
            add(act.getString(R.string.tmdb_account), !Picks.signedIn(act) ? act.getString(R.string.sign_in_for_your_watchlist)
                    : confirmSignOut ? act.getString(R.string.press_ok_again_to_sign) : act.getString(R.string.signed_in_as, Picks.user(act)), "pk:auth", () -> {
                if (!Picks.signedIn(act)) {
                    signIn();
                    return;
                }
                if (!confirmSignOut) {
                    confirmSignOut = true;
                    build();
                    return;
                }
                confirmSignOut = false;
                Picks.signOut(act);
                host.hud(R.drawable.ic_check, act.getString(R.string.signed_out_of_tmdb));
                tasteChanged();
            });
        }
    }

    /** A change of taste: the pool is made again a moment after the last change, not after each press. */
    private void tasteChanged() {
        rows.removeCallbacks(picksLater);
        rows.postDelayed(picksLater, 1200);
        build();
    }

    /** The pool made again now, off the main thread; then the home screen and Control Center follow. */
    private void refreshPicks() {
        rows.removeCallbacks(picksLater);
        if (picksBusy) {
            picksAgain = true;
            return;
        }
        picksBusy = true;
        if (isOpen()) build();
        final android.content.Context app = act.getApplicationContext();
        new SafeThread(() -> {
            boolean ok;
            try {
                ok = Picks.refresh(app, true);
            } catch (Exception e) {
                ok = false;
            }
            final boolean done = ok;
            act.runOnUiThread(() -> {
                picksBusy = false;
                if (picksAgain) {
                    picksAgain = false;
                    refreshPicks();
                    return;
                }
                host.applied("picks");
                int n = Picks.count(act);
                host.hud(done && n > 0 ? R.drawable.ic_check : R.drawable.ic_info, !done
                        ? act.getString(R.string.couldnt_reach_try_again, Picks.tmdb(act) ? "TMDB" : "TVmaze")
                        : n == 0 ? act.getString(R.string.nothing_matches_all_that_try) : act.getResources().getQuantityString(R.plurals.n_picks_to_your_taste, n, n));
                if (isOpen() && (page.equals("picks") || page.equals("genres"))) build();
            });
        }, "picks").start();
    }

    private void askTmdb() {
        inputFor = "tmdb";
        city.setHint(act.getString(R.string.your_tmdb_api_key_then));
        city.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        city.setText(Picks.key(act));
        city.selectAll();
        city.setVisibility(View.VISIBLE);
        city.requestFocus();
        keyboardFor(city);
    }

    /** A key typed here or pasted on the phone: checked with TMDB before it's kept. */
    private void setTmdbKey(String key) {
        hideKeyboard();
        city.setVisibility(View.GONE);
        String k = key.replaceAll("\\s+", "");
        if (k.isEmpty() || k.equals(Picks.key(act))) {
            if (k.isEmpty() && Picks.tmdb(act)) {
                Picks.setKey(act, "");
                host.hud(R.drawable.ic_check, act.getString(R.string.tmdb_key_removed_shows_from));
                tasteChanged();
            }
            build();
            return;
        }
        host.hud(R.drawable.ic_info, act.getString(R.string.checking_the_key_with_tmdb));
        new SafeThread(() -> {
            boolean ok = Picks.check(k);
            act.runOnUiThread(() -> {
                if (!ok) {
                    host.hud(R.drawable.ic_info, act.getString(R.string.tmdb_didnt_accept_that_key));
                    build();
                    return;
                }
                Picks.setKey(act, k);
                host.hud(R.drawable.ic_check, act.getString(R.string.tmdb_key_works_films_trending));
                if (page.equals("tmdbphone")) {
                    stopDrop();
                    go("picks");
                }
                tasteChanged();
                focusTag("pk:key");
            });
        }, "tmdb-check").start();
    }

    /** The phone's page for an Unsplash key, behind a QR code: the key goes straight to the TV, no typing. */
    private void openUnsplashDrop() {
        keepDrop = false;
        stopDrop();
        drop = new Drop(act, new Drop.Quiet() {
            @Override
            public void onKey(String text) {
                if (!text.isEmpty()) setUnsplashKey(text.trim());
            }
        });
        drop.unsplashKey = true;
        drop.only("/key");
        String url = drop.start();
        keyCard = qrCard(url == null ? null : url + "/key", url != null ? act.getString(R.string.scan_with_your_phone) : act.getString(R.string.not_connected),
                url != null ? act.getString(R.string.paste_your_unsplash_key) : act.getString(R.string.no_network), url != null ? act.getString(R.string.same_wi_fi_no_app) : act.getString(R.string.connect_the_tv_to_wi));
        go("unsplashphone");
    }

    /** Checks the key with Unsplash, then keeps it on this TV and switches Unsplash on. */
    private void setUnsplashKey(String k) {
        host.hud(R.drawable.ic_info, act.getString(R.string.checking_the_key_with_unsplash));
        final android.content.Context app = act.getApplicationContext();
        new SafeThread(() -> {
            boolean ok = Gallery.checkUnsplash(k);
            act.runOnUiThread(() -> {
                if (!ok) {
                    host.hud(R.drawable.ic_info, act.getString(R.string.unsplash_didnt_accept_that_key));
                    return;
                }
                Prefs.device(app).edit().putString(Prefs.UNSPLASH_KEY, k).apply();
                Prefs.set(act, Prefs.SRC_UNSPLASH, true);
                host.hud(R.drawable.ic_check, act.getString(R.string.unsplash_key_works_its_photographs));
                host.applied("sources");
                if (page.equals("unsplashphone")) {
                    stopDrop();
                    go("sources");
                }
                focusTag(Prefs.SRC_UNSPLASH);
            });
        }, "unsplash-check").start();
    }

    /** The phone's page for the key, behind a QR code, open while this page is. */
    private void openKeyDrop() {
        keepDrop = false;
        stopDrop();
        drop = new Drop(act, new Drop.Quiet() {
            @Override
            public void onKey(String text) {
                if (!text.isEmpty()) setTmdbKey(text);
            }
        });
        drop.only("/key");
        String url = drop.start();
        keyCard = qrCard(url == null ? null : url + "/key", url != null ? act.getString(R.string.scan_with_your_phone) : act.getString(R.string.not_connected),
                url != null ? act.getString(R.string.paste_your_tmdb_key) : act.getString(R.string.no_network), url != null ? act.getString(R.string.same_wi_fi_no_app) : act.getString(R.string.connect_the_tv_to_wi));
        go("tmdbphone");
    }

    /** Wireless debugging's code, typed on the phone while the TV's pairing dialog stays open. */
    private void openPair() {
        keepDrop = false;
        stopDrop();
        drop = new Drop(act, new Drop.Quiet() {
            @Override
            public void onPairCode(String code) {
                host.hud(R.drawable.ic_info, act.getString(R.string.pairing_with_the_tv));
                new SafeThread(() -> {
                    String r = Adb.pair(act, code);
                    act.runOnUiThread(() -> {
                        adbState = r;
                        host.hud(r.equals(Adb.OK) || r.equals(Adb.OPEN_DOOR) ? R.drawable.ic_check : R.drawable.ic_info,
                                r.equals(Adb.OK) || r.equals(Adb.OPEN_DOOR) ? act.getString(R.string.paired_and_connected) : r.equals(Adb.DENIED)
                                        ? act.getString(R.string.that_code_didnt_match_send) : act.getString(R.string.no_pairing_dialog_found_open));
                        if (Adb.on(act) && page.equals("pair")) {
                            stopDrop();
                            go("tv");
                            focusTag("adb:setup");
                        }
                    });
                }, "pair").start();
            }
        });
        drop.only("/pair");
        String url = drop.start();
        keyCard = qrCard(url == null ? null : url + "/pair", url != null ? act.getString(R.string.scan_with_your_phone) : act.getString(R.string.not_connected),
                url != null ? act.getString(R.string.type_the_pairing_code) : act.getString(R.string.no_network), url != null ? act.getString(R.string.same_wi_fi_no_app) : act.getString(R.string.connect_the_tv_to_wi));
        go("pair");
    }

    /** What Lumen Mobile types to bring this TV's lists, add-ons and Continue watching over. */
    private String mobileCode;

    /** To Lumen Mobile on the same Wi-Fi: its address and code, typed in the app (owner, 2026-11-29). */
    /** The Lumen account's page: signed in, who and which devices; else a QR code Lumen Mobile scans to sign this TV in. */
    private void openLumen() {
        keepDrop = false;
        stopDrop();
        keyCard = null;
        if (!LumenSync.signedIn(act)) {
            drop = new Drop(act, new Drop.Quiet() {
                @Override
                public void onPair(org.json.JSONObject a) {
                    final String u = a.optString("user"), pw = a.optString("pass"), cd = a.optString("code");
                    // "Create a new account" on the phone's page (the owner, 2026-12-14: a new one only said it didn't match)
                    final boolean make = a.optBoolean("make", false);
                    final android.content.Context app = act.getApplicationContext();
                    // at once: the phone's sign-in arrived (the owner, 2026-12-22: nothing showed till it was all done)
                    act.runOnUiThread(() -> host.hud(R.drawable.ic_info, "Got it from your phone · signing in…"));
                    new SafeThread(() -> {
                        String err = LumenSync.signIn(app, u, pw, make);
                        if (err == null) {
                            LumenSync.keepOldCode(app, cd); // the lists' key comes from the password now (2026-12-22)
                            act.runOnUiThread(() -> host.hud(R.drawable.ic_check, "Signed in · bringing your things…"));
                            err = LumenSync.sync(app);
                        }
                        final String said = err;
                        act.runOnUiThread(() -> {
                            host.hud(said == null ? R.drawable.ic_check : R.drawable.ic_info, said == null ? act.getString(R.string.ls_synced) : said);
                            if (said == null) {
                                stopDropNow();
                                openLumen();
                            }
                        });
                    }, "pair").start();
                }
            });
            drop.only("/pair", "/account");
            String url = drop.start();
            // a page on the phone (the owner, 2026-12-03): Open in the Lumen app, which signs the TV in, or the
            // username and password typed there; Lumen Mobile's own scanner reads it too
            keyCard = url == null ? null : qrCard(url + "/account",
                    act.getString(R.string.ls_scan_kicker), act.getString(R.string.ls_scan_head), android.os.Build.MODEL);
        } else {
            final android.content.Context app = act.getApplicationContext();
            new SafeThread(() -> {
                LumenSync.sync(app);
                act.runOnUiThread(() -> {
                    if (isOpen() && "lumen".equals(page)) build();
                });
            }, "sync").start();
        }
        go("lumen");
    }

    /** Signed in with the remote: username, password and the sync code typed on the TV. */

    private void lumenByHand() {
        final android.widget.LinearLayout box = new android.widget.LinearLayout(act);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(20), Ui.dp(8), Ui.dp(20), 0);
        final android.widget.EditText user = new android.widget.EditText(act), pass = new android.widget.EditText(act), code = new android.widget.EditText(act);
        user.setSingleLine(true);
        user.setHint(R.string.ls_user);
        pass.setSingleLine(true);
        pass.setHint(R.string.ls_pass);
        pass.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        code.setSingleLine(true);
        code.setHint(R.string.ls_code);
        box.addView(user);
        box.addView(pass);
        new android.app.AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(R.string.ls_title).setView(box)
                .setPositiveButton(R.string.ls_sign_in, (d, x) -> {
                    final String u = user.getText().toString(), pw = pass.getText().toString(), cd = code.getText().toString();
                    final android.content.Context app = act.getApplicationContext();
                    new SafeThread(() -> {
                        String err = LumenSync.signIn(app, u, pw, false);
                        if (err == null) {
                            LumenSync.keepOldCode(app, cd); // the lists' key comes from the password now (2026-12-22)
                            err = LumenSync.sync(app);
                        }
                        final String said = err;
                        act.runOnUiThread(() -> {
                            host.hud(said == null ? R.drawable.ic_check : R.drawable.ic_info, said == null ? act.getString(R.string.ls_synced) : said);
                            if (said == null) openLumen();
                        });
                    }, "sign-in").start();
                })
                .setNeutralButton(R.string.ls_create, (d, x) -> {
                    final String u = user.getText().toString(), pw = pass.getText().toString(), cd = code.getText().toString();
                    final android.content.Context app = act.getApplicationContext();
                    new SafeThread(() -> {
                        String err = LumenSync.signIn(app, u, pw, true);
                        if (err == null) {
                            LumenSync.keepOldCode(app, cd); // the lists' key comes from the password now (2026-12-22)
                            err = LumenSync.sync(app);
                        }
                        final String said = err;
                        act.runOnUiThread(() -> {
                            host.hud(said == null ? R.drawable.ic_check : R.drawable.ic_info, said == null ? act.getString(R.string.ls_synced) : said);
                            if (said == null) openLumen();
                        });
                    }, "sign-in").start();
                })
                .setNegativeButton(R.string.play_cancel, null).show();
    }

    /** Save or bring back your setup, from the phone, behind a QR code. */
    private void openBackup() {
        keepDrop = false;
        stopDrop();
        drop = new Drop(act, new Drop.Quiet() {
            @Override
            public void onRestored(int count) {
                host.hud(R.drawable.ic_check, act.getResources().getQuantityString(R.plurals.setup_is_back, count, count));
                stopDrop();
                // every profile, order and choice read afresh
                host.applied("profile");
                if (isOpen()) go("");
            }
        });
        drop.only("/backup", "/backup.json", "/restore");
        String url = drop.start();
        keyCard = qrCard(url == null ? null : url + "/backup", url != null ? act.getString(R.string.scan_with_your_phone) : act.getString(R.string.not_connected),
                url != null ? act.getString(R.string.save_or_bring_back) : act.getString(R.string.no_network), url != null ? act.getString(R.string.same_wi_fi_no_app) : act.getString(R.string.connect_the_tv_to_wi));
        go("backup");
    }

    private boolean confirmClearTrouble;
    /** What the Problem reports page lists: read once as it opens. */
    /** Check Lumen's answers so far, and all of them once it's over (null: still asking). */
    private java.util.List<CheckUp.Line> checking = new java.util.ArrayList<>(), checked;
    private int checkTurn;

    private void openCheck() {
        final int turn = ++checkTurn;
        checking = new java.util.ArrayList<>();
        checked = null;
        if (page.equals("check")) build();
        else go("check");
        final android.content.Context app = act.getApplicationContext();
        new SafeThread(() -> {
            final java.util.List<CheckUp.Line> all = CheckUp.run(app, l -> act.runOnUiThread(() -> {
                if (turn != checkTurn) return;
                checking.add(l);
                if (page.equals("check")) build();
            }));
            act.runOnUiThread(() -> {
                if (turn != checkTurn) return;
                checked = all;
                if (page.equals("check")) build();
            });
        }, "check up").start();
    }

    // ---- the lights ----------------------------------------------------------------------------

    /** What the search for the Lutron hub is at, a string; 0 nothing going on. */
    private int lightsAt;
    /** Which row it's about: "find" the Lutron hub, "hue", or "wifi". */
    private String lightsFor = "find";
    /** One search or trial at a time; what waits for the hub's button, closed when the page is left. */
    private int lightsTurn;
    private java.io.Closeable lightsWait;
    private static final int[] LT_START = {0, 5, 10, 20, Lights.LEAVE}, LT_PAUSE = {Lights.LEAVE, 10, 20, 40, Lights.AS_WERE};

    /** The room's lights with a film (the owner, 2026-12-27): the hub found and paired, which lights, and what they do. */
    private void fillLights() {
        Ui.fit(title, act.getString(R.string.lt_title), Ui.dp(300), 52, 30);
        final android.content.SharedPreferences lp = Lights.prefs(act);
        boolean busy = lightsAt == R.string.lt_looking || lightsAt == R.string.lt_press || lightsAt == R.string.lt_hue_press;
        java.util.List<Lutron.Light> all = Lights.all(act);
        if (!all.isEmpty() || Lights.alexa(act)) {
            // all of it off and on, nothing forgotten (the owner, 2026-12-28)
            final boolean lit = lp.getBoolean(Lights.ON, true);
            rowHelp.put("lt:on", act.getString(R.string.lt_on_sub));
            add(act.getString(R.string.lt_on), act.getString(lit ? R.string.on : R.string.off), "lt:on", null, () -> {
                lp.edit().putBoolean(Lights.ON, !lit).apply();
                build();
                focusTag("lt:on");
            }, lit);
        }
        if (!all.isEmpty()) section(act.getString(R.string.lt_which));
        for (final Lutron.Light l : all) {
            final boolean on = Lights.uses(act, l);
            final String tag = "lt:z" + l.zone;
            if (Lights.wifi(l)) rowHelp.put(tag, act.getString(R.string.lt_blinks));
            add(l.name, act.getString(on ? R.string.on : R.string.off), tag, null, () -> {
                Lights.use(act, l, !on);
                build();
                focusTag(tag);
                // it changes for a moment, to see which it is
                if (!on && Lights.wifi(l)) new SafeThread(() -> Lights.blink(act.getApplicationContext(), l), "lights blink").start();
            }, on);
        }
        section(act.getString(R.string.lt_add));
        if (!Lights.paired(act)) hubRow("find", R.string.lt_find, R.string.lt_how, busy);
        if (!Lights.hue(act)) hubRow("hue", R.string.lt_hue, R.string.lt_hue_how, busy);
        rowHelp.put("lt:wifi", act.getString(R.string.lt_wifi_how));
        add(act.getString(R.string.lt_wifi), lightsAt == R.string.lt_looking && lightsFor.equals("wifi") ? act.getString(lightsAt) : "", "lt:wifi", () -> {
            final int[] n = {0};
            if (lightsAt == R.string.lt_looking || lightsAt == R.string.lt_press || lightsAt == R.string.lt_hue_press || lightsAt == R.string.lt_trying) return;
            lightsFor = "wifi";
            lightsWork(R.string.lt_looking, "lt:wifi", () -> {
                n[0] = Lights.findWifi(act.getApplicationContext());
                act.runOnUiThread(() -> host.hud(n[0] > 0 ? R.drawable.ic_check : R.drawable.ic_info,
                        n[0] > 0 ? act.getString(R.string.lt_wifi_found, n[0]) : act.getString(R.string.lt_wifi_none)));
            });
        });
        fillAlexa();
        if (all.isEmpty() && !Lights.alexa(act)) return;
        section(act.getString(R.string.lt_what));
        if (!all.isEmpty()) {
            lightsLevel(R.string.lt_start, Lights.START, LT_START, lp.getInt(Lights.START, 0));
            lightsLevel(R.string.lt_pause, Lights.PAUSE, LT_PAUSE, lp.getInt(Lights.PAUSE, 20));
        }
        final int from = lp.getInt(Lights.FROM, -1);
        rowHelp.put("lt:from", act.getString(R.string.lt_from_sub));
        add(act.getString(R.string.lt_from), from < 0 ? act.getString(R.string.lt_always) : hour(from), "lt:from", () -> {
            final String[] says = new String[25];
            says[0] = act.getString(R.string.lt_always);
            // from noon on first: that's where the evening is
            for (int i = 0; i < 24; i++) says[i + 1] = hour((i + 12) % 24);
            choose(act.getString(R.string.lt_from), says, from < 0 ? 0 : (from + 12) % 24 + 1, w -> {
                lp.edit().putInt(Lights.FROM, w == 0 ? -1 : (w - 1 + 12) % 24).apply();
                build();
                focusTag("lt:from");
            });
        });
        if (from >= 0) {
            final int until = lp.getInt(Lights.UNTIL, 6);
            add(act.getString(R.string.lt_until), hour(until), "lt:until", () -> {
                final String[] says = new String[24];
                for (int i = 0; i < 24; i++) says[i] = hour(i);
                choose(act.getString(R.string.lt_until), says, until, w -> {
                    lp.edit().putInt(Lights.UNTIL, w).apply();
                    build();
                    focusTag("lt:until");
                });
            });
        }
        final boolean back = lp.getBoolean(Lights.BACK, true), games = lp.getBoolean(Lights.GAMES, false);
        if (!all.isEmpty()) add(act.getString(R.string.lt_back), act.getString(back ? R.string.on : R.string.off), "lt:back", null, () -> {
            lp.edit().putBoolean(Lights.BACK, !back).apply();
            build();
            focusTag("lt:back");
        }, back);
        add(act.getString(R.string.lt_games), act.getString(games ? R.string.on : R.string.off), "lt:games", null, () -> {
            lp.edit().putBoolean(Lights.GAMES, !games).apply();
            build();
            focusTag("lt:games");
        }, games);
        if (all.isEmpty()) return;
        rowHelp.put("lt:try", act.getString(R.string.lt_try_sub));
        // two rows said the same, one for these lights and one for Alexa (the owner, 2027-01-01)
        add(act.getString(R.string.lt_try) + (Lights.paired(act) && !Lights.hue(act) ? " \u00B7 Lutron" : " \u00B7 " + act.getString(R.string.lt_title)), lightsAt == R.string.lt_trying ? act.getString(lightsAt) : "", "lt:try", () -> {
            boolean any = false;
            for (Lutron.Light l : Lights.all(act)) any |= Lights.uses(act, l);
            if (!any) {
                host.hud(R.drawable.ic_info, act.getString(R.string.lt_pick));
                return;
            }
            lightsWork(R.string.lt_trying, "lt:try", () -> {
                Exception e = Lights.tryIt(act.getApplicationContext());
                if (e != null) throw e;
            });
        });
        if (!Lights.paired(act) && !Lights.hue(act)) return;
        section(act.getString(R.string.lt_box));
        add(act.getString(R.string.lt_read), "", "lt:read", () -> lightsWork(R.string.lt_trying, "lt:read", () -> Lights.read(act.getApplicationContext())));
        if (Lights.paired(act)) forgetRow(R.string.lt_forget, "lt:forget", "lt:find", () -> Lights.forget(act));
        if (Lights.hue(act)) forgetRow(R.string.lt_hue_forget, "lt:hforget", "lt:hue", () -> Lights.forgetHue(act));
    }

    /** An hour as this TV writes it: 6:00 PM, or 18:00. */
    private String hour(int h) {
        java.util.Calendar k = java.util.Calendar.getInstance();
        k.set(java.util.Calendar.HOUR_OF_DAY, h);
        k.set(java.util.Calendar.MINUTE, 0);
        return android.text.format.DateFormat.getTimeFormat(act).format(k.getTime());
    }

    private void forgetRow(int name, String tag, String then, Runnable forget) {
        add(act.getString(name), "", tag, () -> new android.app.AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(name).setMessage(R.string.lt_forget_body)
                .setPositiveButton(name, (d, x) -> {
                    forget.run();
                    lightsSay(0, then);
                })
                .setNegativeButton(R.string.play_cancel, null).show());
    }

    /** A hub with a button, looked for: Lutron's or Hue's. */
    private void hubRow(final String which, int name, int how, boolean busy) {
        final boolean its = lightsFor.equals(which);
        final String tag = "lt:" + which;
        rowHelp.put(tag, act.getString(lightsAt != 0 && its ? lightsAt : how));
        add(act.getString(busy && its ? R.string.lt_stop : name), lightsAt == 0 || !its ? "" : act.getString(lightsAt), tag, () -> {
            boolean on = lightsAt == R.string.lt_looking || lightsAt == R.string.lt_press || lightsAt == R.string.lt_hue_press;
            if (on) stopLights();
            if (on && lightsFor.equals(which)) lightsSay(0, tag);
            else {
                lightsFor = which;
                pairLights(which.equals("hue"));
            }
        });
    }

    /** The rest of the house, through the person's own Alexa routines ({@link Monkey}). */
    private void fillAlexa() {
        section("Alexa");
        rowHelp.put("lt:alexa", act.getString(R.string.lt_alexa_how));
        if (!Lights.alexa(act)) {
            if (LumenSync.signedIn(act)) {
                rowHelp.put("lt:amine", act.getString(R.string.lt_alexa_mine_sub));
                add(act.getString(R.string.lt_alexa_mine), lightsAt == R.string.lt_trying ? act.getString(lightsAt) : "", "lt:amine", this::takeAlexa);
            }
            add(act.getString(R.string.lt_alexa), "", "lt:alexa", this::openMonkey);
            return;
        }
        final java.util.List<Monkey.Button> all = Lights.buttons(act);
        final int[] names = {R.string.lt_start, R.string.lt_pause, R.string.lt_end};
        final String[] says = new String[all.size() + 1];
        says[0] = act.getString(R.string.lt_nothing);
        for (int i = 0; i < all.size(); i++) says[i + 1] = all.get(i).name;
        for (int k = 0; k < 3; k++) {
            final String key = Lights.MOMENTS[k], now = Lights.prefs(act).getString(key, "");
            final int name = names[k];
            int at = 0;
            for (int i = 0; i < all.size(); i++) if (all.get(i).id.equals(now)) at = i + 1;
            final int sel = at;
            rowHelp.put("lt:" + key, act.getString(all.isEmpty() ? R.string.lt_alexa_empty : R.string.lt_alexa_pick));
            add(act.getString(name), says[at], "lt:" + key, () -> choose(act.getString(name), says, sel, w -> {
                Lights.prefs(act).edit().putString(key, w == 0 ? "" : all.get(w - 1).id).apply();
                final android.content.Context app = act.getApplicationContext();
                new SafeThread(() -> LumenSync.alexaKeep(app), "alexa keep").start();
                build();
                focusTag("lt:" + key);
            }));
        }
        rowHelp.put("lt:atry", act.getString(R.string.lt_alexa_try_sub));
        add(act.getString(R.string.lt_try) + " \u00B7 Alexa", "", "lt:atry", () -> lightsWork(R.string.lt_trying, "lt:atry", () -> Lights.tryAlexa(act.getApplicationContext())));
        add(act.getString(R.string.lt_alexa_read), "", "lt:aread", () -> lightsWork(R.string.lt_trying, "lt:aread", () -> {
            Lights.readAlexa(act.getApplicationContext());
            LumenSync.alexaKeep(act.getApplicationContext());
        }));
        add(act.getString(R.string.lt_alexa_forget), "", "lt:aforget", () -> {
            Lights.forgetAlexa(act);
            lightsSay(0, "lt:alexa");
        });
    }

    /** The Alexa connected on another device, from the account: nothing to paste. */
    private void takeAlexa() {
        final android.content.Context app = act.getApplicationContext();
        lightsWork(R.string.lt_trying, "lt:amine", () -> {
            int say = R.string.lt_alexa_done;
            try {
                org.json.JSONObject a = LumenSync.alexaGet(app);
                if (a == null) say = R.string.lt_alexa_locked;
                else if (a.optString("token").isEmpty()) say = R.string.lt_alexa_none;
                else Lights.alexa(app, a.optString("token"), new String[]{a.optString("start"), a.optString("pause"), a.optString("end")});
            } catch (Monkey.Refused e) {
                say = R.string.lt_alexa_old;
            } catch (java.io.IOException e) {
                say = R.string.lt_alexa_lost2;
            }
            final int end = say;
            act.runOnUiThread(() -> host.hud(end == R.string.lt_alexa_done ? R.drawable.ic_check : R.drawable.ic_info, act.getString(end)));
        });
    }

    /** Voice Monkey's token, pasted on the phone behind a QR code, with the steps to get it. */
    private void openMonkey() {
        keepDrop = false;
        stopDrop();
        drop = new Drop(act, new Drop.Quiet() {
            @Override
            public void onKey(String text) {
                final String token = text.trim();
                if (token.isEmpty() || token.length() > 1000 || token.contains(" ")) return;
                final android.content.Context app = act.getApplicationContext();
                new SafeThread(() -> {
                    int bad = 0;
                    try {
                        Lights.alexa(app, token);
                        LumenSync.alexaKeep(app);
                    } catch (Monkey.Refused e) {
                        bad = R.string.lt_alexa_refused;
                    } catch (Exception e) {
                        bad = R.string.lt_alexa_lost;
                        Trouble.note("LIGHTS", "alexa: " + e.getClass().getSimpleName());
                    }
                    final int why = bad;
                    act.runOnUiThread(() -> {
                        host.hud(why == 0 ? R.drawable.ic_check : R.drawable.ic_info, act.getString(why == 0 ? R.string.lt_alexa_done : why));
                        if (why != 0 || !page.equals("monkeyphone")) return;
                        stopDrop();
                        go("lights");
                        focusTag("lt:va_start");
                    });
                }, "alexa check").start();
            }
        });
        drop.monkeyKey = true;
        drop.only("/key");
        String url = drop.start();
        keyCard = qrCard(url == null ? null : url + "/key", act.getString(url != null ? R.string.scan_with_your_phone : R.string.not_connected),
                act.getString(url != null ? R.string.lt_alexa_scan : R.string.no_network), act.getString(url != null ? R.string.same_wi_fi_no_app : R.string.connect_the_tv_to_wi));
        go("monkeyphone");
    }

    private void lightsLevel(int name, final String key, final int[] values, int now) {
        final String[] says = new String[values.length];
        int k = 0;
        for (int i = 0; i < values.length; i++) {
            if (values[i] == now) k = i;
            says[i] = act.getString(values[i] == Lights.LEAVE ? R.string.lt_leave : values[i] == Lights.AS_WERE ? R.string.lt_as_were : values[i] == 0 ? R.string.off : R.string.lt_percent, values[i]);
        }
        final int at = k;
        add(act.getString(name), says[k], "lt:" + key, () -> choose(act.getString(name), says, at, w -> {
            Lights.prefs(act).edit().putInt(key, values[w]).apply();
            build();
            focusTag("lt:" + key);
        }));
    }

    private interface Work {
        void run() throws Exception;
    }

    private void lightsWork(int saying, final String tag, final Work w) {
        if (lightsAt == R.string.lt_trying || lightsAt == R.string.lt_looking) return;
        final int turn = ++lightsTurn;
        lightsSay(saying, tag);
        new SafeThread(() -> {
            int bad = 0;
            Lights.asked();
            try {
                w.run();
            } catch (Exception e) {
                bad = Lights.say(e);
                Trouble.note("LIGHTS", "settings: " + e.getClass().getSimpleName());
            }
            final int why = bad;
            act.runOnUiThread(() -> {
                if (turn != lightsTurn) return;
                if (why != 0) host.hud(R.drawable.ic_info, act.getString(why));
                lightsSay(0, tag);
            });
        }, "lights try").start();
    }

    private void pairLights(final boolean hue) {
        final String tag = hue ? "lt:hue" : "lt:find";
        final int press = hue ? R.string.lt_hue_press : R.string.lt_press;
        final int turn = ++lightsTurn;
        final android.content.Context app = act.getApplicationContext();
        lightsSay(R.string.lt_looking, tag);
        new SafeThread(() -> {
            int end = hue ? R.string.lt_hue_none : R.string.lt_not_found;
            for (String h : hue ? Lights.findHue() : Lights.find(app, 5000)) {
                if (turn != lightsTurn) return;
                final boolean[] asked = {false};
                try {
                    Lutron.Ready ready = wait -> {
                        asked[0] = true;
                        act.runOnUiThread(() -> {
                            if (turn != lightsTurn) {
                                shut(wait);
                                return;
                            }
                            lightsWait = wait;
                            lightsSay(press, tag);
                            host.hud(R.drawable.ic_info, act.getString(press));
                        });
                    };
                    if (hue) Lights.pairHue(app, h, ready);
                    else Lights.pair(app, h, ready);
                    end = 0;
                    break;
                } catch (java.net.SocketTimeoutException e) {
                    end = asked[0] ? R.string.lt_not_pressed : R.string.lt_refused;
                } catch (Exception e) {
                    end = R.string.lt_refused;
                    if (turn == lightsTurn) Trouble.note("LIGHTS", "pairing: " + e.getClass().getSimpleName());
                }
            }
            final int over = end;
            act.runOnUiThread(() -> {
                if (turn != lightsTurn) return;
                lightsWait = null;
                host.hud(over == 0 ? R.drawable.ic_check : R.drawable.ic_info, act.getString(over == 0 ? R.string.lt_done : over));
                lightsSay(over, tag);
            });
        }, "lights pair").start();
    }

    private void lightsSay(int what, String tag) {
        lightsAt = what;
        if (!isOpen() || !page.equals("lights")) return;
        build();
        focusTag(tag);
    }

    /** The search given up: the page left, or Stop. */
    private void stopLights() {
        lightsTurn++;
        lightsAt = 0;
        shut(lightsWait);
        lightsWait = null;
    }

    private static void shut(final java.io.Closeable c) {
        if (c == null) return;
        new SafeThread(() -> {
            try {
                c.close();
            } catch (java.io.IOException ignored) {
            }
        }, "lights stop").start();
    }

    private java.util.List<Trouble.Item> troubles = new java.util.ArrayList<>();

    /** What went wrong lately, read on the phone behind a QR code (see {@link Trouble}). */
    private void openTrouble() {
        keepDrop = false;
        stopDrop();
        confirmClearTrouble = false;
        troubles = Trouble.items(act);
        // the same link every time, and still there for two hours after (the owner, 2026-12-25: refreshing the page
        // half an hour later, the code had changed): its own server, the report alone, its token kept on this TV
        sendingReport = false;
        reportSaid = 0;
        reportCard();
        go("trouble");
    }

    /** The report couldn't be sent from here: the code leads to GitHub, not to the report's page. */
    private boolean sendingReport;
    /** What Send report's row says: it's going, it went, it didn't; 0 nothing. */
    private int reportSaid;

    /** Sent from the TV itself with the Lumen account; it says first, once, that anyone can read it. */
    private void sendReport() {
        if (!LumenSync.signedIn(act)) {
            host.hud(R.drawable.ic_info, act.getString(R.string.send_report_sign));
            openLumen();
            return;
        }
        if (reportSaid == R.string.send_report_going) return;
        final android.content.SharedPreferences d = Prefs.device(act);
        if (!d.getBoolean("report_public_ok", false)) {
            if (reportSaid != R.string.send_report_public) {
                sayReport(R.string.send_report_public);
                return;
            }
            d.edit().putBoolean("report_public_ok", true).apply();
        }
        sayReport(R.string.send_report_going);
        final android.content.Context app = act.getApplicationContext();
        new SafeThread(() -> {
            boolean sent;
            try {
                sent = Trouble.send(app);
            } catch (RuntimeException e) {
                sent = false;
            }
            final boolean ok = sent;
            act.runOnUiThread(() -> {
                if (act.isFinishing()) return;
                host.hud(ok ? R.drawable.ic_check : R.drawable.ic_info, act.getString(ok ? R.string.send_report_sent : R.string.send_report_failed));
                if (!page.equals("trouble") || !isOpen()) {
                    reportSaid = 0;
                    return;
                }
                // not taken (no internet, the server away): the code to scan, as a way round
                sendingReport = !ok;
                // those sent are gone from the list
                if (ok) troubles = Trouble.items(act);
                confirmClearTrouble = false;
                reportCard();
                sayReport(ok ? R.string.send_report_sent : R.string.send_report_scan);
            });
        }, "send report").start();
    }

    private void sayReport(int what) {
        reportSaid = what;
        build();
        focusTag("trouble:send");
    }

    private void reportCard() {
        String url = reportLink(act);
        keyCard = qrCard(url == null ? null : url + (sendingReport ? "/report/send" : "/report"), url != null ? act.getString(R.string.scan_with_your_phone) : act.getString(R.string.not_connected),
                url == null ? act.getString(R.string.no_network) : act.getString(sendingReport ? R.string.send_report : R.string.read_the_report),
                url != null ? act.getString(R.string.same_wi_fi_no_app) : act.getString(R.string.connect_the_tv_to_wi));
    }

    private String artPkg, artLabel = "";

    /** An app's own picture, from the phone: opened from its tile's menu. */
    void art(String pkg, String label) {
        keepDrop = false;
        stopDrop();
        artPkg = pkg;
        artLabel = label;
        drop = new Drop(act, new Drop.Quiet() {
            @Override
            public void onArt(String p) {
                host.hud(R.drawable.ic_check, act.getString(R.string.new_picture_for, artLabel));
                host.applied("art");
                if (page.equals("art")) build();
            }
        });
        drop.artFor = pkg;
        drop.only("/art");
        String url = drop.start();
        keyCard = qrCard(url == null ? null : url + "/art", url != null ? act.getString(R.string.scan_with_your_phone) : act.getString(R.string.not_connected),
                url != null ? act.getString(R.string.choose_a_picture) : act.getString(R.string.no_network), url != null ? act.getString(R.string.same_wi_fi_no_app) : act.getString(R.string.connect_the_tv_to_wi));
        go("art");
    }

    /** Signing in to TMDB: a token, approved on the phone from a QR code, then a session kept on the TV. */
    private void signIn() {
        authToken = null;
        authCard = qrCard(null, act.getString(R.string.one_moment), act.getString(R.string.asking_tmdb), "");
        go("tmdbauth");
        final android.content.Context app = act.getApplicationContext();
        new SafeThread(() -> {
            String t;
            try {
                t = Picks.requestToken(app);
            } catch (Exception e) {
                t = null;
            }
            final String token = t;
            act.runOnUiThread(() -> {
                if (!page.equals("tmdbauth")) return;
                if (token == null) {
                    host.hud(R.drawable.ic_info, act.getString(R.string.couldnt_reach_tmdb_check_the));
                    back();
                    return;
                }
                authToken = token;
                authCard = qrCard(Picks.approveUrl(token), act.getString(R.string.scan_with_your_phone), act.getString(R.string.approve_aura_on_tmdb), act.getString(R.string.waiting_for_you_to_approve));
                build();
                waitForApproval(token, 0);
            });
        }, "tmdb-token").start();
    }

    /** Asks every three seconds whether the token was approved, for five minutes at most. */
    private void waitForApproval(String token, int tries) {
        final android.content.Context app = act.getApplicationContext();
        rows.postDelayed(() -> {
            if (!token.equals(authToken) || !isOpen()) return;
            new SafeThread(() -> {
                boolean ok;
                try {
                    ok = Picks.finishSignIn(app, token);
                } catch (org.json.JSONException e) {
                    ok = false;
                }
                final boolean done = ok;
                act.runOnUiThread(() -> {
                    if (!token.equals(authToken)) return;
                    if (done) {
                        authToken = null;
                        host.hud(R.drawable.ic_check, act.getString(R.string.signed_in_as, Picks.user(act)) + " · " + act.getString(R.string.picks_from_your_watchlist));
                        go("picks");
                        tasteChanged();
                        focusTag("pk:auth");
                    } else if (tries < 100) {
                        waitForApproval(token, tries + 1);
                    }
                });
            }, "tmdb-session").start();
        }, 3000);
    }

    /** A QR code with what it's for beside it. */
    private View qrCard(String url, String kicker, String head, String sub) {
        LinearLayout card = new LinearLayout(act);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(Ui.dp(2), 0, 0, 0);
        Qr qr = url != null ? Qr.tryEncode(url) : null;
        View code = qr != null ? new Code(act, qr) : new View(act);
        card.addView(code, new LinearLayout.LayoutParams(Ui.dp(184), Ui.dp(184)));
        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView k = Ui.caps(act, 7.5f, 0x99FFFFFF, 0.28f);
        k.setText(kicker);
        col.addView(k);
        TextView t = Ui.text(act, 15, Ui.semibold, 0xFFFFFFFF);
        t.setSingleLine(false);
        t.setMaxLines(2);
        t.setText(head);
        col.addView(t, lp(0, 14));
        TextView s = Ui.text(act, 12, Ui.regular, 0xA6FFFFFF);
        s.setSingleLine(false);
        s.setMaxLines(3);
        s.setText(sub);
        col.addView(s, lp(0, 6));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cl.leftMargin = Ui.dp(20);
        card.addView(col, cl);
        return card;
    }


    /**
     * Everything Aura changed is handed back (Home, the screensaver, Block ads, its Home button and
     * standby admin), then Android's own uninstall asks. Without this, an app holding a device
     * admin can't be uninstalled at all: Android's settings refuse.
     */
    private void removeAura() {
        if (Safety.originalDisabled(act) && !Adb.on(act)) {
            confirmRemove = false;
            host.hud(R.drawable.ic_info, act.getString(R.string.connect_in_set_up_on));
            go("tv");
            return;
        }
        if (!confirmRemove) {
            confirmRemove = true;
            build();
            return;
        }
        confirmRemove = false;
        final android.content.Context app = act.getApplicationContext();
        Power.setSleep(app, 0);
        if (Shield.allowed(app) && Shield.on(app)) Shield.set(app, false);
        if (Ambient.canSet(app) && Ambient.chosen(app)) Ambient.choose(app, false);
        HomeKeys.setTakeover(app, false);
        // without the secure-settings permission the service can only be switched off over debugging
        final boolean keysOn = HomeKeys.on(app) && !HomeKeys.set(app, false);
        android.app.admin.DevicePolicyManager dpm = Compat.svc(app, android.app.admin.DevicePolicyManager.class);
        android.content.ComponentName admin = new android.content.ComponentName(app, SleepAdmin.class);
        if (dpm != null && dpm.isAdminActive(admin)) dpm.removeActiveAdmin(admin);
        host.hud(R.drawable.ic_info, act.getString(R.string.handing_the_tv_back));
        new SafeThread(() -> {
            if (Adb.on(app)) Safety.restoreHome(app, keysOn);
            // a moment for Android to let go of the admin before it's asked to uninstall
            android.os.SystemClock.sleep(800);
            act.runOnUiThread(() -> {
                try {
                    act.startActivity(new Intent(Intent.ACTION_DELETE, android.net.Uri.parse("package:" + act.getPackageName()))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (RuntimeException e) {
                    host.hud(R.drawable.ic_info, act.getString(R.string.uninstall_aura_in_androids_settings));
                }
            });
        }, "remove").start();
    }

    /** Remote buttons: press one, pick an app; the list of those given so far, each removable. */
    private void buildKeys() {
        Ui.fit(title, act.getString(R.string.remote_buttons), Ui.dp(300), 52, 30);
        if (newKey != null) {
            final String id = HomeKeys.id(newKey[0], newKey[1]);
            note.setText(act.getString(R.string.which_app_should_open, HomeKeys.keyName(id)));
            // Lumen's own tabs first: the remote's YouTube or Netflix button straight to Movies, say
            for (final String[] tab : tabTargets()) {
                add(tab[1], act.getString(R.string.key_lumen_tab), "ka:" + tab[0], () -> {
                    HomeKeys.give(act, newKey[0], newKey[1], tab[0]);
                    host.hud(R.drawable.ic_check, act.getString(R.string.key_opens_app, HomeKeys.keyName(id), tab[1]));
                    newKey = null;
                    build();
                    focusTag("key:" + id);
                });
            }
            for (AppRepo.App a : host.apps()) {
                add(a.label, "", "ka:" + a.pkg, () -> {
                    HomeKeys.give(act, newKey[0], newKey[1], a.pkg);
                    host.hud(R.drawable.ic_check, act.getString(R.string.key_opens_app, HomeKeys.keyName(id), a.label));
                    newKey = null;
                    build();
                    focusTag("key:" + id);
                });
            }
            return;
        }
        note.setText(teachingKey ? act.getString(R.string.press_the_button_on_the)
                : act.getString(R.string.give_any_button_on_the));
        for (java.util.Map.Entry<String, String> k : HomeKeys.keys(act).entrySet()) {
            final String tag = "key:" + k.getKey(), id = k.getKey();
            add(HomeKeys.keyName(id), tag.equals(confirmKey) ? act.getString(R.string.press_ok_again_to_remove) : appLabel(k.getValue()), tag, () -> {
                if (!tag.equals(confirmKey)) {
                    confirmKey = tag;
                    build();
                    return;
                }
                confirmKey = null;
                HomeKeys.forget(act, id);
                build();
                focusTag("keys:add");
            });
        }
        add(act.getString(R.string.add_a_button), teachingKey ? act.getString(R.string.press_it_now) : "", "keys:add", this::teachKey);
    }

    /** Lumen's tabs a button can open: what's kept, and its name. */
    private String[][] tabTargets() {
        return new String[][]{
                {HomeKeys.TAB + HomeFeeds.MOVIES, act.getString(R.string.home_tab_movies)},
                {HomeKeys.TAB + HomeFeeds.SPORTS, act.getString(R.string.home_tab_sports)},
                {HomeKeys.TAB + HomeFeeds.LIVE, act.getString(R.string.home_tab_live)},
                {HomeKeys.TAB + Categories.ALL, act.getString(R.string.key_all_apps)}};
    }

    private String appLabel(String pkg) {
        for (String[] t : tabTargets()) if (t[0].equals(pkg)) return "Lumen · " + t[1];
        for (AppRepo.App a : host.apps()) if (a.pkg.equals(pkg)) return a.label;
        return pkg;
    }

    /**
     * Which category rows have no apps, by id: worked out once a visit to Home screen or Categories
     * (each asks Android about every app, and those pages are drawn again on every OK), and again
     * after a change from outside (an app installed or removed, another profile).
     */
    private final java.util.Map<String, Boolean> catsEmpty = new java.util.HashMap<>();

    /** Whether a category row would have no apps on home right now (All apps always has them). */
    private boolean catEmpty(Categories.Cat k) {
        if (k.id.equals(Categories.ALL)) return false;
        Boolean known = catsEmpty.get(k.id);
        if (known != null) return known;
        java.util.Set<String> hidden = Prefs.hidden(act);
        List<String> installed = new java.util.ArrayList<>();
        for (AppRepo.App a : host.apps()) if (!hidden.contains(a.pkg)) installed.add(a.pkg);
        boolean empty = Categories.members(act, k, AppRepo.order(Prefs.of(act)), installed).isEmpty();
        catsEmpty.put(k.id, empty);
        return empty;
    }

    /** Listens for the next button (Home button in apps does the listening), for thirty seconds. */
    private void teachKey() {
        if (teachingKey) return;
        boolean ok = HomeKeys.teach((code, scan) -> act.runOnUiThread(() -> {
            if (!teachingKey) return;
            teachingKey = false;
            newKey = new int[]{code, scan};
            if (page.equals("keys")) go("keys");
        }));
        if (!ok) {
            host.hud(R.drawable.ic_info, act.getString(R.string.switch_on_home_button_in));
            return;
        }
        teachingKey = true;
        build();
        rows.postDelayed(() -> {
            if (!teachingKey) return;
            teachingKey = false;
            HomeKeys.stopTeaching();
            if (page.equals("keys")) build();
        }, 30_000);
    }

    /** Set up on this TV: connect to the TV's own debugging port, then grant what a PC would. */
    private void buildTv() {
        Ui.fit(title, act.getString(R.string.set_up_on_this_tv), Ui.dp(300), 52, 30);
        note.setText(adbNote());
        add(act.getString(R.string.connect), adbState.equals("asking") ? act.getString(R.string.waiting_for_you) : Adb.on(act) ? act.getString(R.string.connected) : act.getString(R.string.not_connected_2), "adb:connect", this::adbConnect);
        if (setupNote.isEmpty()) setupNote = Prefs.device(act).getString("setup_note", "");
        if (Adb.on(act)) add(act.getString(R.string.free_up_memory), act.getString(R.string.free_up_memory_sub), "debloat", () -> {
            dbMem = null;
            dbFound = null;
            go("debloat");
        });
        if (Adb.on(act)) add(act.getString(R.string.switch_everything_on), setupNote.isEmpty() ? act.getResources().getQuantityString(R.plurals.n_extras, Adb.setup(act).length, Adb.setup(act).length) : setupNote, "adb:setup", this::adbSetup);
        // the TV's own home screen, switched off (never Google TV's or Xiaomi's), or back on: Google TV's
        // in its own words, any other by its name
        Object[] home = tvHomeInfo();
        String tvHome = Adb.on(act) ? (String) home[0] : null;
        if (tvHome != null) {
            boolean gtv = tvHome.equals(Safety.GOOGLE_TV_HOME);
            String name = (String) home[1];
            if ((Boolean) home[2]) {
                add(act.getString(R.string.retire_tv_home_row, name), act.getString(confirmRetire ? R.string.press_ok_again : R.string.retire_tv_home_sub),
                        "adb:gtv", () -> retireGoogleHome(true));
            } else {
                add(gtv ? act.getString(R.string.bring_back_google_tv_home) : act.getString(R.string.bring_back_tv_home_row, name),
                        act.getString(gtv ? R.string.restores_voice_search_side_panel : R.string.bring_back_tv_home_sub), "adb:gtv", () -> retireGoogleHome(false));
            }
        }
        // newer TVs without plain network debugging: wireless debugging, paired with a code typed on the phone
        if (!Adb.on(act) && Adb.wireless()) add(act.getString(R.string.use_wireless_debugging), act.getString(R.string.pair_with_a_code), "adb:pair", this::openPair);
        // the open door shuts with a setting Aura may change once setup has granted it
        if (Adb.on(act) && Adb.unguarded(act) && Compat.granted(act, android.Manifest.permission.WRITE_SECURE_SETTINGS)) {
            add(act.getString(R.string.turn_network_debugging_off), confirmAdbOff ? act.getString(R.string.press_ok_again) : act.getString(R.string.closes_the_open_door), "adb:off", this::adbOff);
        }
        // the page Developer options are on, or About while they're off (pressing Build seven times there
        // switches them on); the TV's Settings when this TV has no such page. Checked first, as opening
        // one closes Settings and swallows any failure. Fire TV hides them behind its own name in About
        boolean dev = Adb.devOptionsOn(act), fire = Trouble.fireTv(act);
        String want = dev ? Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS : Settings.ACTION_DEVICE_INFO_SETTINGS;
        final String devPage = HomeRole.real(act, new Intent(want)) ? want : Settings.ACTION_SETTINGS;
        String devSays = !dev ? act.getString(fire ? R.string.off_fire_press_name_7 : R.string.off_about_press_build_7)
                : act.getString(devPage.equals(Settings.ACTION_SETTINGS) ? R.string.android_settings : fire ? R.string.adb_debugging_is_here : R.string.usb_debugging_is_here);
        add(act.getString(R.string.developer_options), devSays, "adb:dev", () -> host.open(new Intent(devPage), panel));
        Intent xray = new Intent().setClassName("com.amazon.ssm", "com.amazon.ssm.ControlPanel");
        if (Compat.resolves(act, xray)) {
            add(act.getString(R.string.system_xray), act.getString(R.string.cpu_memory_and_network_overlay), "adb:xray",
                    () -> host.open(xray.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), panel));
        }
    }

    /**
     * Free up memory: the apps the TV came with and what each uses now (both read once a visit, off
     * the main thread: asking Android for every installed app took a good part of a second on a
     * slow TV, and this page is drawn again on every OK), the app asking for a second OK, a change under way.
     */
    private java.util.Map<String, Integer> dbMem;
    private List<Debloat.Found> dbFound;
    private String dbConfirm;
    private boolean dbBusy, dbReading;

    private void buildDebloat() {
        Ui.fit(title, act.getString(R.string.free_up_memory), Ui.dp(300), 52, 30);
        note.setText(act.getString(R.string.debloat_note));
        if ((dbMem == null || dbFound == null) && !dbReading) {
            dbReading = true;
            final android.content.Context app = act.getApplicationContext();
            new SafeThread(() -> {
                List<Debloat.Found> f;
                try {
                    f = Debloat.present(app);
                } catch (RuntimeException e) {
                    // the list of apps too large for Android to hand over (older TVs): nothing to offer this time
                    Trouble.caught("free up memory", e);
                    f = new java.util.ArrayList<>();
                }
                final List<Debloat.Found> found = f;
                final java.util.Map<String, Integer> m = Debloat.memory();
                act.runOnUiThread(() -> {
                    dbFound = found;
                    dbMem = m;
                    dbReading = false;
                    if (page.equals("debloat")) {
                        // the list arrives: redrawn, focus kept on its row
                        View fv = act.getCurrentFocus();
                        Object t = fv != null ? fv.getTag() : null;
                        build();
                        if (t instanceof String) focusTag((String) t);
                    }
                });
            }, "debloat-read").start();
        }
        if (dbFound == null) return;
        List<Debloat.Found> found = dbFound;
        if (found.isEmpty()) {
            note.setText(act.getString(R.string.debloat_nothing));
            return;
        }
        final List<String> offer = new java.util.ArrayList<>(), off = new java.util.ArrayList<>();
        for (Debloat.Found f : found) {
            if (f.on && f.item.recommended) offer.add(f.pkg);
            if (!f.on) off.add(f.pkg);
        }
        if (!offer.isEmpty()) {
            add(act.getString(R.string.switch_off_recommended), act.getResources().getQuantityString(R.plurals.n_apps, offer.size(), offer.size()),
                    "db:all", () -> runDebloat(offer, true, "db:all"));
        }
        section(act.getString(R.string.apps_it_came_with));
        for (final Debloat.Found f : found) {
            String tag = "db:" + f.pkg;
            Integer mb = dbMem != null ? dbMem.get(f.pkg) : null;
            String value = f.pkg.equals(dbConfirm) ? act.getString(R.string.press_ok_again)
                    : f.on ? act.getString(R.string.on) + (mb != null && mb > 0 ? " · " + act.getString(R.string.n_mb, mb) : "") : act.getString(R.string.off);
            rowHelp.put(tag, act.getString(f.item.what) + (f.item.lose != 0 ? "\n\n" + act.getString(f.item.lose) : ""));
            add(f.label, value, tag, () -> {
                // what you'd notice going is said first, and asked twice
                if (f.on && f.item.lose != 0 && !f.pkg.equals(dbConfirm)) {
                    dbConfirm = f.pkg;
                    build();
                    focusTag(tag);
                    return;
                }
                dbConfirm = null;
                runDebloat(java.util.Collections.singletonList(f.pkg), f.on, tag);
            });
        }
        if (!off.isEmpty()) add(act.getString(R.string.turn_all_back_on), "", "db:on", () -> runDebloat(off, false, "db:on"));
    }

    /** Switches these apps off (or on) one by one over debugging, then says how it went. */
    private void runDebloat(List<String> pkgs, boolean switchOff, String focus) {
        if (dbBusy) return;
        dbBusy = true;
        host.hud(R.drawable.ic_info, act.getString(switchOff ? R.string.switching_off : R.string.switching_on));
        final android.content.Context app = act.getApplicationContext();
        new SafeThread(() -> {
            int done = 0;
            boolean reached = true;
            for (String pkg : pkgs) {
                Boolean ok = Debloat.set(app, pkg, switchOff);
                if (ok == null) {
                    reached = false;
                    break;
                }
                if (ok) done++;
            }
            final int n = done;
            final boolean r = reached;
            act.runOnUiThread(() -> {
                dbBusy = false;
                dbMem = null;
                dbFound = null;
                host.hud(r && n > 0 ? R.drawable.ic_check : R.drawable.ic_info, !r ? act.getString(R.string.couldnt_reach_the_tvs_debugging)
                        : n == 0 ? act.getString(R.string.android_didnt_allow_that_change)
                        : act.getResources().getQuantityString(switchOff ? R.plurals.n_apps_off : R.plurals.n_apps_on, n, n));
                // an app switched off (or on) leaves home's rows (or comes back)
                if (n > 0) host.applied("apps");
                if (page.equals("debloat")) {
                    build();
                    focusTag(focus);
                }
            });
        }, "debloat").start();
    }

    /** The category row open in Settings, and Delete pressed once. */
    private String catId;
    private boolean confirmCatDelete;

    /** One category row: shown or not, its order, its place on home; your own can be deleted. */
    private void buildCategory() {
        Categories.Cat k = Categories.find(Categories.all(act), catId);
        if (k == null) {
            Ui.fit(title, act.getString(R.string.categories), Ui.dp(300), 52, 30);
            note.setText("");
            return;
        }
        final String id = k.id;
        Ui.fit(title, Categories.name(act, k), Ui.dp(300), 52, 30);
        note.setText(act.getString(k.id.equals(Categories.ALL) ? R.string.category_all_note
                : k.auto != null ? R.string.category_auto_note : R.string.category_own_note));
        Runnable changed = () -> {
            host.applied("apps");
            build();
        };
        // All apps stays: hidden, every app outside the other rows (and every folder) would be out of reach
        if (!k.id.equals(Categories.ALL)) add(act.getString(R.string.show_in_all_apps), k.hidden ? act.getString(R.string.off) : act.getString(R.string.on), "c:show", () -> {
            Categories.setHidden(act, id, !k.hidden);
            changed.run();
            focusTag("c:show");
        });
        if (!k.id.equals(Categories.ALL)) {
            add(act.getString(R.string.sort_by), act.getString(Categories.sortName(k.sort)), "c:sort", () -> {
                Categories.nextSort(act, id);
                changed.run();
                focusTag("c:sort");
            });
        }
        add(act.getString(R.string.move_up), "", "c:up", () -> {
            Categories.move(act, id, -1);
            changed.run();
            focusTag("c:up");
        });
        add(act.getString(R.string.move_down), "", "c:down", () -> {
            Categories.move(act, id, 1);
            changed.run();
            focusTag("c:down");
        });
        if (!Categories.builtIn(k)) {
            add(act.getString(R.string.delete_category), confirmCatDelete ? act.getString(R.string.press_ok_again) : "", "c:del", () -> {
                if (!confirmCatDelete) {
                    confirmCatDelete = true;
                    build();
                    focusTag("c:del");
                    return;
                }
                confirmCatDelete = false;
                Categories.delete(act, id);
                host.applied("apps");
                go("cats");
            });
        }
    }

    private void toggle(String label, String key, String onText, String offText, String what) {
        boolean on = Prefs.on(act, key);
        add(label, on ? onText : offText, key, null, () -> {
            Prefs.set(act, key, !Prefs.on(act, key));
            host.applied(what);
            build();
            // rebuilding the app grid (tiles, names) takes focus away: stay on the row you pressed
            focusTag(key);
        }, on);
    }

    private void focusTag(String tag) {
        for (int i = 0; i < rows.getChildCount(); i++) if (tag.equals(rows.getChildAt(i).getTag())) rows.getChildAt(i).requestFocus();
    }

    // ---- from your phone ---------------------------------------------------------------------

    // ---- animation speed ------------------------------------------------------------------------

    private static final String[] ANIM_KEYS = {Settings.Global.WINDOW_ANIMATION_SCALE,
            Settings.Global.TRANSITION_ANIMATION_SCALE, Settings.Global.ANIMATOR_DURATION_SCALE};

    private float animScale() {
        return Settings.Global.getFloat(act.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
    }

    private String animLabel() {
        float s = animScale();
        return s <= 0f ? act.getString(R.string.off) : s < 0.75f ? act.getString(R.string.fast) : s > 1.25f ? act.getString(R.string.slow) : act.getString(R.string.normal);
    }

    /**
     * The whole TV's animation speed, the developer-options trick: Normal, Fast (half as long:
     * every app and menu feels quicker), or Off. Aura's own motion follows the same setting.
     */
    private void cycleAnim() {
        if (!Shield.allowed(act)) {
            host.hud(R.drawable.ic_info, act.getString(R.string.connect_in_set_up_on_2));
            go("tv");
            return;
        }
        float s = animScale(), next = s > 0.75f ? 0.5f : s > 0f ? 0f : 1f;
        try {
            for (String k : ANIM_KEYS) Settings.Global.putFloat(act.getContentResolver(), k, next);
        } catch (SecurityException e) {
            host.hud(R.drawable.ic_info, act.getString(R.string.the_tv_didnt_allow_that));
            return;
        }
        host.hud(R.drawable.ic_bolt, next == 0.5f ? act.getString(R.string.everything_moves_twice_as_fast) : next == 0f ? act.getString(R.string.animations_off) : act.getString(R.string.animations_back_to_normal));
        build();
    }

    // ---- set up on this TV ----------------------------------------------------------------------

    private boolean confirmRetire;

    /** Switches the TV's own home screen off, or back on, over ADB. */
    private void retireGoogleHome(boolean retire) {
        if (retire && !confirmRetire) {
            confirmRetire = true;
            build();
            focusTag("adb:gtv");
            return;
        }
        confirmRetire = false;
        final android.content.Context app = act.getApplicationContext();
        new SafeThread(() -> {
            final boolean gtv = Safety.GOOGLE_TV_HOME.equals(Safety.tvHome(app));
            final String name = Safety.tvHomeName(app);
            Boolean took = Safety.retireTvHome(app, retire);
            act.runOnUiThread(() -> {
                if (took == null) {
                    host.hud(R.drawable.ic_info, act.getString(R.string.couldnt_reach_the_tvs_debugging));
                } else if (!took) {
                    host.hud(R.drawable.ic_info, act.getString(R.string.android_didnt_allow_that_change));
                } else if (retire) {
                    host.hud(R.drawable.ic_check, act.getString(R.string.tv_home_retired, name));
                } else {
                    host.hud(R.drawable.ic_check, gtv ? act.getString(R.string.google_tv_home_is_back) : act.getString(R.string.tv_home_back, name));
                }
                tvHomeCache = null;
                if (page.equals("tv")) {
                    build();
                    focusTag("adb:gtv");
                }
            });
        }, "gtv-home").start();
    }

    /**
     * The TV's own home screen ({@code {package, name, switched on}}), asked of Android once a
     * visit to the page: it is drawn a dozen times while debugging is set up, and each of the
     * three questions was several calls into Android.
     */
    private Object[] tvHomeCache;

    private Object[] tvHomeInfo() {
        if (tvHomeCache == null) {
            String pkg = Safety.tvHome(act);
            tvHomeCache = new Object[]{pkg, pkg != null ? Safety.tvHomeName(act) : "", pkg != null && Safety.tvHomeOn(act)};
        }
        return tvHomeCache;
    }

    private String adbNote() {
        if (confirmRetire) return act.getString(R.string.retire_tv_home_confirm, (String) tvHomeInfo()[1]);
        String s = adbState.isEmpty() && Adb.on(act) ? Adb.unguarded(act) ? Adb.OPEN_DOOR : Adb.OK : adbState;
        switch (s) {
            case "asking":
                return act.getString(R.string.if_android_asks_on_the);
            case Adb.OK:
                return act.getString(R.string.aura_is_connected_to_this);
            case Adb.OPEN_DOOR:
                return act.getString(R.string.careful_this_tv_let_aura);
            case Adb.OFF:
                return act.getString(Trouble.fireTv(act) ? R.string.fire_debugging_no_answer : R.string.debugging_is_off_in_developer);
            case Adb.DENIED:
                return act.getString(R.string.android_didnt_let_aura_in);
            case Adb.FAILED:
                return act.getString(R.string.couldnt_reach_the_tvs_debugging_2);
            default:
                return (HomeRole.keepsHome(act) && !HomeRole.held(act) ? act.getString(R.string.keeps_the_home_button, HomeRole.otherAtStart(act)) + " " : "")
                        + act.getString(R.string.aura_switches_on_its_extras);
        }
    }

    private void adbConnect() {
        if (adbState.equals("asking") || setupRunning) return;
        adbState = "asking";
        build();
        new SafeThread(() -> {
            String r = Adb.connect(act);
            act.runOnUiThread(() -> {
                adbState = r;
                if (r.equals(Adb.OK)) host.hud(R.drawable.ic_check, act.getString(R.string.connected_to_this_tv));
                else if (r.equals(Adb.OPEN_DOOR)) host.hud(R.drawable.ic_info, act.getString(R.string.connected_but_the_tv_never));
                if (page.equals("tv")) {
                    build();
                    focusTag(Adb.on(act) ? "adb:setup" : "adb:connect");
                }
            });
        }, "adb-connect", () -> {
            adbState = "";
            if (page.equals("tv")) build();
        }).start();
    }

    /** Runs the setup steps one by one, the row counting along; a step that fails is named. */
    private void adbSetup() {
        if (setupRunning) return;
        setupRunning = true;
        setupNote = act.getString(R.string.n_of_m, 0, Adb.setup(act).length);
        build();
        Adb.runSetup(act, new Adb.Progress() {
            @Override
            public void step(int i, int n, String name) {
                final String now = act.getString(R.string.n_of_m, i + 1, n) + " · " + (name.equals(act.getString(R.string.adb_speed)) ? act.getString(R.string.compiling_about_a_minute) : name);
                act.runOnUiThread(() -> {
                    setupNote = now;
                    if (page.equals("tv")) build();
                });
            }

            @Override
            public void restarting(int ok, int n, List<String> failed) {
                Prefs.device(act).edit().putString("setup_note", failed.isEmpty() ? act.getString(R.string.done_all_n, n)
                        : act.getString(R.string.n_of_m, ok, n) + " · " + act.getString(R.string.not_list, TextUtils.join(", ", failed))).commit();
            }

            @Override
            public void done(int ok, int n, List<String> failed) {
                act.runOnUiThread(() -> {
                    setupRunning = false;
                    setupNote = ok == n ? act.getString(R.string.done_all_n, ok) : act.getString(R.string.n_of_m, ok, n) + " · " + act.getString(R.string.not_list, TextUtils.join(", ", failed));
                    Prefs.device(act).edit().putString("setup_note", setupNote).apply();
                    host.hud(R.drawable.ic_check, ok == n ? act.getString(R.string.everything_is_switched_on) : act.getString(R.string.n_of_m_switched_on, ok, n));
                    if (page.equals("tv")) {
                        build();
                        focusTag("adb:setup");
                    }
                });
            }
        });
    }

    /** Debugging off for the whole TV: nothing on the Wi-Fi gets in, Aura's own link included. */
    private void adbOff() {
        if (!confirmAdbOff) {
            confirmAdbOff = true;
            build();
            return;
        }
        confirmAdbOff = false;
        try {
            Settings.Global.putInt(act.getContentResolver(), Settings.Global.ADB_ENABLED, 0);
        } catch (SecurityException e) {
            host.hud(R.drawable.ic_info, act.getString(R.string.the_tv_didnt_allow_that));
            return;
        }
        Prefs.device(act).edit().putBoolean("adb_ok", false).putBoolean("adb_open", false).apply();
        adbState = "";
        host.hud(R.drawable.ic_check, act.getString(R.string.network_debugging_off_the_door));
        build();
        focusTag("adb:connect");
    }

    // ---- block ads ----------------------------------------------------------------------------

    /** "In use", else the speed measured here (and whether it blocks), else what it's for. */
    private String filterValue(String host, String about, String current) {
        Long ms = probed.get(host);
        String speed = ms == null ? null : ms < 0 ? act.getString(R.string.unreachable) : ms + " ms" + (blocksAds.contains(host) ? "" : " · " + act.getString(R.string.no_blocking));
        if (host.equals(current)) return act.getString(R.string.in_use) + (speed != null ? "  ·  " + speed : "");
        return speed != null ? speed : about;
    }

    private void pickFilter(String hostname, String name) {
        if (shieldNote != null) return;
        boolean was = Shield.on(act);
        Shield.choose(act, hostname);
        if (!was) {
            host.hud(R.drawable.ic_check, act.getString(R.string.name_chosen, name) + "  ·  " + act.getString(R.string.switch_block_ads_on_to_use));
            build();
            return;
        }
        // already blocking: the TV moves to the new filter now, and it's checked like a fresh switch-on
        checkShield(name);
    }

    private void askDns() {
        inputFor = "dns";
        city.setHint(act.getString(R.string.a_dns_over_tls_hostname));
        city.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        city.setText("");
        city.setVisibility(View.VISIBLE);
        city.requestFocus();
        keyboardFor(city);
    }

    /** A hostname you typed: tried from the TV first, so a typo can never cut the internet. */
    private void setCustomDns(String hostname) {
        if (hostname.isEmpty()) return;
        hideKeyboard();
        city.setVisibility(View.GONE);
        String h = hostname.replaceFirst("^(tls|https)://", "").replaceAll("/.*$", "").toLowerCase(java.util.Locale.ROOT);
        host.hud(R.drawable.ic_info, act.getString(R.string.trying_name, h));
        new SafeThread(() -> {
            Shield.Probe p = Shield.probe(h);
            act.runOnUiThread(() -> {
                if (p == null) {
                    host.hud(R.drawable.ic_info, act.getString(R.string.couldnt_reach_for_private_dns, h));
                    build();
                    return;
                }
                probed.put(h, p.ms);
                if (p.blocks) blocksAds.add(h);
                pickFilter(h, h);
                build();
            });
        }, "dns-custom").start();
    }

    /** Measures every filter from this TV and moves focus to the fastest one that blocks ads. */
    private void findFastest() {
        if (probing) return;
        probing = true;
        build();
        new SafeThread(() -> {
            String best = null;
            long bestMs = Long.MAX_VALUE;
            for (String[] f : Shield.FILTERS) {
                Shield.Probe p = Shield.probe(f[0]);
                final long ms = p == null ? -1 : p.ms;
                final boolean blocks = p != null && p.blocks;
                act.runOnUiThread(() -> {
                    probed.put(f[0], ms);
                    if (blocks) blocksAds.add(f[0]);
                    if (page.equals("shield")) build();
                });
                if (p != null && p.blocks && p.ms < bestMs) {
                    bestMs = p.ms;
                    best = f[1];
                }
            }
            final String b = best;
            final long bm = bestMs;
            act.runOnUiThread(() -> {
                probing = false;
                host.hud(R.drawable.ic_check, b != null ? act.getString(R.string.fastest_from_this_tv, b) + "  ·  " + bm + " ms" : act.getString(R.string.none_of_the_filters_answered));
                if (page.equals("shield")) build();
                for (String[] f : Shield.FILTERS) if (f[1].equals(b)) focusTag("dns:" + f[0]);
            });
        }, "dns-probe", () -> {
            probing = false;
            if (page.equals("shield")) build();
        }).start();
    }

    private void toggleShield() {
        if (shieldNote != null) return;
        if (!Shield.allowed(act)) {
            host.hud(R.drawable.ic_info, act.getString(R.string.connect_in_set_up_on_3));
            go("tv");
            return;
        }
        if (Shield.on(act)) {
            Shield.set(act, false);
            host.hud(R.drawable.ic_check, act.getString(R.string.ads_are_no_longer_blocked));
            build();
            return;
        }
        if (!Shield.set(act, true)) {
            host.hud(R.drawable.ic_info, act.getString(R.string.this_tv_didnt_allow_it));
            build();
            return;
        }
        checkShield(Shield.name(act));
    }

    /** Confirms the TV is online through the filter; if not, tries another reachable filter or switches back. */
    private void checkShield(String name) {
        shieldNote = act.getString(R.string.checking);
        build();
        new SafeThread(() -> {
            String used = name;
            String tried = Shield.host(act);
            boolean ok = Shield.verify(act), port853 = ok;
            if (!ok) {
                for (String[] f : Shield.FILTERS) {
                    if (f[0].equals(tried)) continue;
                    Shield.Probe p = Shield.probe(f[0]);
                    if (p != null && p.blocks) {
                        port853 = true;
                        Shield.choose(act, f[0]);
                        Shield.set(act, true);
                        used = f[1];
                        if (Shield.verify(act)) ok = true;
                        break;
                    }
                }
            }
            // never leave the TV without internet: switch straight back if no filter works
            if (!ok) {
                Shield.choose(act, tried);
                Shield.set(act, false);
            }
            final boolean done = ok, dot = port853;
            final String who = used;
            act.runOnUiThread(() -> {
                shieldNote = null;
                host.hud(done ? R.drawable.ic_check : R.drawable.ic_info, done ? act.getString(R.string.blocking_ads_with, who)
                        : dot ? act.getString(R.string.this_tv_ignores_private_dns)
                        : act.getString(R.string.couldnt_reach_port_853, name));
                build();
            });
        }, "shield", () -> {
            // unchecked is as bad as broken: the TV could be left without internet
            if (Shield.on(act)) Shield.set(act, false);
            shieldNote = null;
            build();
        }).start();
    }

    // ---- updates ------------------------------------------------------------------------------

    private void checkUpdate() {
        updateState = "checking";
        build();
        new SafeThread(() -> {
            Updater.Release r = null;
            String state;
            try {
                r = Updater.latest(act);
                state = r != null && Updater.newer(r.version, Updater.installed(act)) ? "available" : "latest";
            } catch (Exception e) {
                state = "error";
            }
            final Updater.Release found = r;
            final String s = state;
            // what the page just found counts too: home's dot and message stay in step
            if (found != null) Prefs.device(act).edit().putString("update_ver", found.version).apply();
            act.runOnUiThread(() -> {
                release = found;
                updateState = s;
                updateNote = act.getString(R.string.couldnt_reach_github_check_the);
                if (page.equals("updates")) build();
            });
        }, "update-check").start();
    }

    private void installUpdate() {
        if (release == null || updateState.equals("downloading")) return;
        if (!Updater.allowed(act)) {
            // Android asks once whether Aura may install apps. Fire TV keeps the switch in its
            // Developer options, under a name of its own, and has no "Special app access" page
            boolean fire = Trouble.fireTv(act);
            // the update stays offered: back from allowing it, Install is right there
            installHint = fire
                    ? act.getString(R.string.fire_tv_asks_once_whether)
                    : act.getString(R.string.android_asks_once_whether_aura);
            build();
            boolean opened = false;
            for (Intent i : new Intent[]{
                    new Intent("android.settings.MANAGE_UNKNOWN_APP_SOURCES", android.net.Uri.parse("package:" + act.getPackageName())),
                    new Intent("android.settings.MANAGE_UNKNOWN_APP_SOURCES"),
                    new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
                    fire ? new Intent("amazon.intent.action.MAINSETTINGS")
                            .setClassName("com.amazon.tv.launcher", "com.amazon.tv.launcher.ui.MainSettingsActivity") : null}) {
                if (opened || i == null) continue;
                android.content.pm.ResolveInfo ri = act.getPackageManager().resolveActivity(i, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY);
                String cls = ri != null && ri.activityInfo != null ? ri.activityInfo.name : null;
                if (cls == null || cls.contains("Dummy") || cls.contains("CTS")) continue;
                try {
                    HomeKeys.letTvHomePass();
                    act.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    opened = true;
                } catch (RuntimeException ignored) {
                }
            }
            if (!opened) host.hud(R.drawable.ic_info, fire ? act.getString(R.string.my_fire_tv_developer_options) : act.getString(R.string.settings_apps_special_app_access));
            return;
        }
        final Updater.Release r = release;
        updateState = "downloading";
        updateNote = act.getString(R.string.starting);
        build();
        new SafeThread(() -> {
            try {
                Updater.install(act, r, (done, total) -> {
                    String t = total > 0 ? act.getString(R.string.downloading_percent, Math.round(100f * done / total)) : act.getString(R.string.downloading);
                    act.runOnUiThread(() -> {
                        if (t.equals(updateNote)) return;
                        updateNote = t;
                        if (page.equals("updates")) build();
                    });
                });
                act.runOnUiThread(() -> {
                    updateState = "available";
                    updateNote = "";
                    if (page.equals("updates")) build();
                    // the TV's installer should answer within seconds; one that never does (seen on
                    // Fire TV) or that refuses gets a way round it rather than a button that does nothing
                    rows.removeCallbacks(installerSilent);
                    rows.postDelayed(installerSilent, 25_000);
                });
            } catch (Exception e) {
                Trouble.caught("update", e);
                act.runOnUiThread(() -> {
                    updateState = "error";
                    updateNote = act.getString(R.string.the_download_stopped_part_way);
                    if (page.equals("updates")) build();
                });
            }
        }, "update", () -> {
            // an Error (out of memory on a big download) rather than an Exception: same answer
            updateState = "error";
            updateNote = act.getString(R.string.the_download_stopped_part_way);
            if (page.equals("updates")) build();
        }).start();
    }

    /** How to let Aura install updates on this TV, shown above the notes once Android said no. */
    private String installHint;

    /** After an update was handed to the installer: no answer, or a refusal, and the Downloader way is offered. */
    private final Runnable installerSilent = () -> {
        String why = Updater.refused;
        if (Updater.answeredAt != 0 && why == null) return;
        updateState = "error";
        // a field's lambda: the panel's own act, set by the time this runs
        Activity a = SettingsPanel.this.act;
        updateNote = (why != null ? a.getString(R.string.tv_wouldnt_install_it, why) : a.getString(R.string.the_tvs_installer_didnt_answer))
                + "\n\n" + a.getString(R.string.install_it_with_downloader);
        Trouble.note("UPDATE", why != null ? "refused: " + why : "the installer never answered");
        if (page.equals("updates")) build();
    };

    private boolean keepDrop;
    private final Runnable stopDropIdle = this::dropIdle;

    /** The phone page has been idle a while: closed, unless it's still the page on screen. */
    private void dropIdle() {
        // still on the phone page (typing from the phone sets this timer even there): the page
        // keeps its card and its code, and waits another while
        if (isOpen() && (page.equals("drop") || page.equals("photos")) && drop != null) {
            rows.postDelayed(stopDropIdle, 10 * 60_000L);
            return;
        }
        stopDropNow();
    }

    private void openDrop() {
        disarm();
        page = "drop";
        rows.removeCallbacks(stopDropIdle);
        if (keepDrop && drop != null && dropCard != null) {
            if (dropCard.getParent() instanceof ViewGroup) ((ViewGroup) dropCard.getParent()).removeView(dropCard);
            build();
            focusTag(Prefs.MINE_ONLY);
            return;
        }
        stopDropNow();
        keepDrop = true;
        drop = new Drop(act, new Drop.Listener() {
            @Override
            public void onProgress(String name, long done, long total, int index, int count) {
                dropTitle.setText(count > 1 ? act.getString(R.string.receiving_n_of_m, index + 1, count) : act.getString(R.string.receiving_name, shorten(name)));
                dropSub.setText(Math.round(100f * done / total) + "%  ·  " + act.getString(R.string.x_of_y, mb(done), mb(total)));
                dropMeter.setVisibility(View.VISIBLE);
                dropMeter.set(done / (float) total);
            }

            @Override
            public void onAdded(JSONObject e, int index, int count) {
                host.backdrop().show(e.optString("path"));
                dropTitle.setText(act.getString(R.string.name_is_on_your_wall, e.optString("place")));
                int n = Mine.count(act);
                dropSub.setText(index + 1 < count ? act.getString(R.string.more_on_the_way) : act.getResources().getQuantityString(R.plurals.n_photos_from_your_phone, n, n));
                if (index + 1 >= count) dropMeter.setVisibility(View.INVISIBLE);
                thumb(e.optString("id"));
                build();
            }

            @Override
            public void onFailed(String name, String why) {
                dropTitle.setText(act.getString(R.string.couldnt_add, shorten(name)));
                dropSub.setText(why);
                dropMeter.setVisibility(View.INVISIBLE);
            }

            @Override
            public void onChanged() {
                host.applied("photos");
                // a photo removed from the phone leaves the card here too
                for (int i = dropThumbs.getChildCount() - 1; i >= 0; i--) {
                    Object id = dropThumbs.getChildAt(i).getTag();
                    if (id instanceof String && !Mine.thumb(act, (String) id).isFile()) dropThumbs.removeViewAt(i);
                }
                int n = Mine.count(act);
                dropTitle.setText(n == 0 ? act.getString(R.string.waiting_for_your_phone) : act.getString(R.string.removed_from_your_wall));
                dropSub.setText(n == 0 ? act.getString(R.string.same_wi_fi_no_app) : act.getResources().getQuantityString(R.plurals.n_photos_from_your_phone, n, n));
                build();
            }

            @Override
            public boolean onType(String text) {
                if (keepDrop) {
                    rows.removeCallbacks(stopDropIdle);
                    rows.postDelayed(stopDropIdle, 10 * 60_000L);
                }
                if (dropTitle != null && isOpen() && page.equals("drop")) {
                    dropTitle.setText(act.getString(R.string.typed_from_your_phone));
                    dropSub.setText(act.getString(R.string.quoted, shorten(text)));
                }
                return host.type(text);
            }

            @Override
            public void onApk(String name) {
                dropTitle.setText(act.getString(R.string.install_name_q, shorten(name.replaceFirst("(?i)\\.apk$", ""))));
                dropSub.setText(act.getString(R.string.confirm_on_the_tv_to));
                dropMeter.setVisibility(View.INVISIBLE);
            }

            @Override
            public void onShut() {
                // the page closed itself: said here, or the phone just stops reaching the TV
                keepDrop = false;
                dropTitle.setText(act.getString(R.string.drop_shut));
                dropSub.setText(act.getString(R.string.drop_shut_new_code));
                dropMeter.setVisibility(View.INVISIBLE);
            }
        });
        dropCard = dropCard(drop.start());
        build();
        focusTag(Prefs.MINE_ONLY);
    }

    private static Drop reportDrop;
    private static final android.os.Handler REPORT = new android.os.Handler(android.os.Looper.getMainLooper());
    private static final Runnable REPORT_STOP = () -> {
        if (reportDrop != null) reportDrop.stop();
        reportDrop = null;
    };

    /** The problem report's link, its server opened (or kept) for two hours more. */
    static String reportLink(android.content.Context c) {
        android.content.SharedPreferences d = Prefs.device(c);
        String token = d.getString("report_token", null);
        if (token == null) {
            token = Drop.newToken();
            d.edit().putString("report_token", token).apply();
        }
        if (reportDrop == null || reportDrop.url() == null) {
            if (reportDrop != null) reportDrop.stop();
            reportDrop = new Drop(c, new Drop.Quiet(), token);
            reportDrop.only("/report", "/report.txt", "/report/send");
            if (reportDrop.start() == null) {
                reportDrop = null;
                return null;
            }
        }
        REPORT.removeCallbacks(REPORT_STOP);
        REPORT.postDelayed(REPORT_STOP, 2 * 3600_000L);
        return reportDrop.url();
    }

    private void stopDrop() {
        if (keepDrop && drop != null) {
            rows.removeCallbacks(stopDropIdle);
            rows.postDelayed(stopDropIdle, 10 * 60_000L);
            return;
        }
        stopDropNow();
    }

    /** Settings is going away for good (a profile switch, Aura closing): no phone page stays open. */
    void shutDrop() {
        stopDropNow();
    }

    private void stopDropNow() {
        keepDrop = false;
        rows.removeCallbacks(stopDropIdle);
        dropCard = null;
        if (drop != null) drop.stop();
        drop = null;
    }

    /** The code to scan beside what's happening: waiting, a progress bar, then what just arrived. */
    private View dropCard(String url) {
        LinearLayout card = new LinearLayout(act);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(Ui.dp(2), 0, 0, 0);
        Qr qr = url != null ? Qr.tryEncode(url) : null;
        View code = qr != null ? new Code(act, qr) : new View(act);
        card.addView(code, new LinearLayout.LayoutParams(Ui.dp(184), Ui.dp(184)));

        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView kicker = Ui.caps(act, 7.5f, 0x99FFFFFF, 0.28f);
        kicker.setText(url != null ? act.getString(R.string.scan_with_your_camera) : act.getString(R.string.not_connected));
        col.addView(kicker);
        TextView addr = Ui.text(act, 11.5f, Ui.medium, 0x8CFFFFFF);
        addr.setText(url != null ? act.getString(R.string.or_open, url.replaceFirst("^http://", "")) : act.getString(R.string.connect_the_tv_to_wi));
        addr.setSingleLine(false);
        addr.setMaxLines(2);
        col.addView(addr, lp(0, 6));
        dropTitle = Ui.text(act, 15, Ui.semibold, 0xFFFFFFFF);
        dropTitle.setEllipsize(TextUtils.TruncateAt.END);
        dropTitle.setText(url != null ? act.getString(R.string.waiting_for_your_phone) : act.getString(R.string.no_network));
        col.addView(dropTitle, lp(0, 22));
        dropSub = Ui.text(act, 12, Ui.regular, 0xA6FFFFFF);
        dropSub.setEllipsize(TextUtils.TruncateAt.END);
        dropSub.setText(url != null ? act.getString(R.string.same_wi_fi_no_app) : "");
        col.addView(dropSub, lp(0, 6));
        dropMeter = new HomeActivity.Meter(act);
        dropMeter.setVisibility(View.INVISIBLE);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(4));
        ml.topMargin = Ui.dp(10);
        col.addView(dropMeter, ml);
        dropThumbs = new LinearLayout(act);
        col.addView(dropThumbs, lp(0, 12));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cl.leftMargin = Ui.dp(20);
        card.addView(col, cl);
        return card;
    }

    /** The newest arrivals, three at most, newest on the left. */
    private void thumb(String id) {
        android.graphics.Bitmap b = Mine.smallThumb(act, id);
        if (b == null) return;
        android.widget.ImageView iv = new android.widget.ImageView(act);
        iv.setTag(id);
        iv.setImageBitmap(b);
        iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        iv.setClipToOutline(true);
        iv.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), Ui.dpf(8));
            }
        });
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(Ui.dp(64), Ui.dp(36));
        l.rightMargin = Ui.dp(8);
        dropThumbs.addView(iv, 0, l);
        while (dropThumbs.getChildCount() > 3) dropThumbs.removeViewAt(3);
        iv.setAlpha(0f);
        iv.setTranslationY(Ui.dp(8));
        iv.animate().alpha(1f).translationY(0f).setDuration(420).setInterpolator(Ui.EMPHASIZED).start();
    }

    private String shorten(String name) {
        String n = name == null || name.isEmpty() ? act.getString(R.string.a_photo) : name;
        return n.length() > 24 ? n.substring(0, 21) + "…" : n;
    }

    private String mb(long bytes) {
        return android.text.format.Formatter.formatShortFileSize(act, bytes);
    }

    /** A QR code drawn dark on a white card with its quiet zone, crisp at any size. */
    static final class Code extends View {
        private final Qr qr;
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path path = new android.graphics.Path();
        private int built = -1;

        Code(android.content.Context c, Qr q) {
            super(c);
            qr = q;
        }

        @Override
        protected void onDraw(android.graphics.Canvas c) {
            float w = Math.min(getWidth(), getHeight());
            p.setColor(0xFFFFFFFF);
            c.drawRoundRect(0, 0, w, w, Ui.dpf(18), Ui.dpf(18), p);
            if (built != (int) w) {
                built = (int) w;
                path.reset();
                // a quiet zone of three modules on each side, whole pixels per module so edges stay sharp
                int quiet = 3, cells = qr.size + quiet * 2;
                float m = (float) Math.floor(w / cells), off = (w - m * qr.size) / 2f;
                for (int y = 0; y < qr.size; y++) {
                    for (int x = 0; x < qr.size; x++) {
                        if (qr.at(x, y)) path.addRect(off + x * m, off + y * m, off + (x + 1) * m, off + (y + 1) * m,
                                android.graphics.Path.Direction.CW);
                    }
                }
            }
            p.setColor(0xFF0B0E16);
            p.setAntiAlias(false);
            c.drawPath(path, p);
            p.setAntiAlias(true);
        }
    }

    private String focusedTag() {
        View f = rows.getFocusedChild();
        return f != null && f.isFocused() ? (String) f.getTag() : null;
    }

    /** One choice: its name on the left, its value on the right; OK changes it. */
    /** Subtitle languages: the ones checked are listed in the player, in the order they were checked. */
    private void chooseSubLangs() {
        final List<String> order = new java.util.ArrayList<>(PlayerSubs.chosen(act));
        final List<String> keys = new java.util.ArrayList<>(order);
        for (String k : PlayerSubs.CHOICES) if (!keys.contains(k)) keys.add(k);
        String[] names = new String[keys.size()];
        boolean[] on = new boolean[keys.size()];
        for (int i = 0; i < keys.size(); i++) {
            names[i] = PlayerSubs.name(act, keys.get(i));
            on[i] = order.contains(keys.get(i));
        }
        new android.app.AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(act.getString(R.string.set_sub_langs) + "  ·  " + act.getString(R.string.set_sub_langs_hint))
                .setMultiChoiceItems(names, on, (d, w, checked) -> {
                    String k = keys.get(w);
                    order.remove(k);
                    if (checked) order.add(k);
                })
                .setPositiveButton(R.string.set_save, (d, w) -> {
                    PlayerSubs.choose(act, order);
                    build();
                    focusTag(PlayerSubs.LANGS);
                })
                .setNegativeButton(R.string.play_cancel, null)
                .show();
    }

    private void add(String label, String value, String tag, Runnable run) {
        add(label, value, tag, null, run);
    }

    private static final int EDGE = 36;

    /**
     * Rows near the list's top or bottom edge fade with how far they still are inside it, and are gone
     * by the time they'd meet the edge: no hard line, no sliced row. An edge with nothing beyond it
     * (the list's very top or end) doesn't fade.
     */
    private void fadeEdges() {
        if (scroll == null || rows == null) return;
        int h = scroll.getHeight(), y = scroll.getScrollY();
        if (h <= 0) return;
        int max = Math.max(0, rows.getHeight() + scroll.getPaddingTop() + scroll.getPaddingBottom() - h);
        float e = Ui.dpf(EDGE);
        for (int i = 0; i < rows.getChildCount(); i++) {
            View c = rows.getChildAt(i);
            float top = rows.getTop() + c.getTop() - y, bottom = top + c.getHeight();
            float a = 1f;
            if (y > 0) a = Math.min(a, top / e);
            if (y < max) a = Math.min(a, (h - bottom) / e);
            float next = Math.max(0f, Math.min(1f, a));
            if (c.getAlpha() != next) c.setAlpha(next);
        }
    }

    /**
     * The Photos page reads thumbnails only for the rows on screen and half a screen either side, one
     * at a time behind the screen; a row further off keeps its blank until it comes near. Decoding
     * every photo as the page was drawn held sixty full-size thumbnails, and as many threads.
     */
    private void wantThumbs() {
        if (scroll == null || rows == null || !page.equals("photos") || !isOpen()) return;
        for (int i = 0; i < rows.getChildCount(); i++) {
            View r = rows.getChildAt(i);
            Object tag = r.getTag();
            if (!(tag instanceof String) || !((String) tag).startsWith("p:") || !near(r)) continue;
            String id = ((String) tag).substring(2);
            if (thumbs.get(id) == null) readThumb(id);
        }
    }

    private boolean near(View row) {
        int h = scroll.getHeight(), y = scroll.getScrollY() - rows.getTop();
        return row.getBottom() >= y - h / 2 && row.getTop() <= y + h + h / 2;
    }

    private final java.util.Set<String> thumbsReading = new java.util.HashSet<>();
    private java.util.concurrent.ExecutorService thumbReader;

    private void readThumb(String id) {
        if (!thumbsReading.add(id)) return;
        if (thumbReader == null) thumbReader = Compat.background("photo-thumbs", android.os.Process.THREAD_PRIORITY_BACKGROUND);
        final android.content.Context app = act.getApplicationContext();
        thumbReader.execute(() -> {
            final android.graphics.Bitmap read = Mine.smallThumb(app, id);
            act.runOnUiThread(() -> {
                thumbsReading.remove(id);
                View row = rows.findViewWithTag("p:" + id);
                // scrolled far past while it was read: kept, it would push out a picture on screen
                if (read == null || !isOpen() || !page.equals("photos") || row == null || !near(row)) return;
                thumbs.put(id, read);
                View iv = row.findViewWithTag("thumb");
                if (iv instanceof android.widget.ImageView) ((android.widget.ImageView) iv).setImageBitmap(read);
            });
        });
    }

    // ---- the look of the list: rows grouped on cards, an icon to each on the main page --------------

    /** The colours of the icon tiles, Apple's system colours as tvOS Settings uses them. */
    private static final int BLUE = 0xFF2F7BFF, TEAL = 0xFF34AADC, INDIGO = 0xFF5E5CE6, VIOLET = 0xFF8E6CFF, ORANGE = 0xFFFF9F0A,
            GREEN = 0xFF30D158, PINK = 0xFFFF375F, RED = 0xFFFF453A, GREY = 0xFF8E8E93;
    /** A row's tag → its glyph and colour; also a page's name → the icon its title shows. */
    private static final java.util.Map<String, int[]> ICONS = new java.util.HashMap<>();

    static {
        icon(BLUE, R.drawable.ic_bolt, "tv");
        icon(GREEN, R.drawable.ic_home, "role");
        icon(BLUE, R.drawable.ic_person, "profiles");
        icon(TEAL, R.drawable.ic_photo, "wallpaper");
        icon(INDIGO, R.drawable.ic_phone, "drop", "photos");
        icon(VIOLET, R.drawable.ic_cast, Prefs.DLNA);
        icon(BLUE, R.drawable.ic_apps, "home");
        icon(GREY, R.drawable.ic_hide, "hidden", "apps");
        icon(ORANGE, R.drawable.ic_star, "picks");
        icon(TEAL, R.drawable.ic_w_partly, Prefs.WEATHER);
        icon(GREEN, R.drawable.ic_place, "city", "auto");
        icon(ORANGE, R.drawable.ic_w_sun, "wx:unit");
        icon(GREEN, R.drawable.ic_shield, "shield");
        icon(PINK, R.drawable.ic_sparkle, "anim");
        icon(GREY, R.drawable.ic_settings, "android", "");
        icon(INDIGO, R.drawable.ic_box, "backup");
        icon(ORANGE, R.drawable.ic_info, "trouble");
        icon(GREEN, R.drawable.ic_check, "check");
        icon(BLUE, R.drawable.ic_download, "updates");
        icon(RED, R.drawable.ic_trash, "remove");
        // every row of the main list with its icon, so they all line up (the owner, 2026-12-21)
        icon(GREEN, R.drawable.ic_w_cloud, "lumen");
        icon(INDIGO, R.drawable.ic_laptop, "mirror");
        icon(RED, R.drawable.mi_live_tv, "live");
        icon(ORANGE, R.drawable.mi_video_library, "movies");
        icon(GREEN, R.drawable.mi_sports_soccer, "sports");
        icon(ORANGE, R.drawable.mi_lightbulb, "lights");
        icon(GREY, R.drawable.mi_tune, "more");
        icon(TEAL, R.drawable.mi_refresh, "restart");
        icon(BLUE, R.drawable.ic_person, "account");
        icon(GREY, R.drawable.mi_search, "find");
        // Live TV's and Movies' parts, in the same list (the owner, 2026-12-21)
        icon(BLUE, R.drawable.mi_dns, "wp:sources");
        icon(GREEN, R.drawable.mi_list, "wp:channels");
        icon(ORANGE, R.drawable.mi_event_note, "wp:guide");
        icon(ORANGE, R.drawable.mi_video_library, "wp:iptv");
        icon(PINK, R.drawable.mi_palette, "wp:look");
        icon(VIOLET, R.drawable.mi_extension, "wp:addons");
        icon(RED, R.drawable.mi_play_arrow, "wp:media");
        icon(TEAL, R.drawable.mi_tune, "wp:services");
        icon(INDIGO, R.drawable.mi_play_circle, "wp:player");
        icon(GREY, R.drawable.mi_settings, "wp:general");
    }

    private static void icon(int color, int res, String... tags) {
        for (String t : tags) ICONS.put(t, new int[]{res, color});
    }

    private final FrameLayout hero;
    private final FrameLayout preview;
    private String previewKind = "";

    /** The preview for the row in focus: the home screen, the wallpaper or a sports card, as chosen now. */
    private void preview(String tag) {
        String kind = tag == null ? "" : tag.equals("tiles") || tag.equals("home") || tag.equals("grid") || tag.equals("layout") || tag.equals("apps:look") ? "home"
                : tag.equals("wallpaper") || tag.equals("photos") ? "wall"
                : tag.startsWith("sp:") || tag.equals("sports") ? "sport"
                : tag.equals("subs") || tag.equals("wp:player") ? "subs"
                : tag.equals("live") || tag.equals("wp:sources") || tag.equals("wp:channels") || tag.equals("wp:guide") ? "live"
                : tag.equals("movies") || tag.startsWith("wp:") ? "movies" : "";
        if (kind.isEmpty()) {
            if (preview.getVisibility() != View.GONE) {
                preview.setVisibility(View.GONE);
                hero.setVisibility(View.VISIBLE);
            }
            previewKind = "";
            return;
        }
        previewKind = kind;
        preview.removeAllViews();
        View pic = kind.equals("sport") ? SettingsPreview.sport(act) : kind.equals("live") ? SettingsPreview.live(act)
                : kind.equals("subs") ? SubPreview.card(act, 169)
                : kind.equals("movies") ? SettingsPreview.movies(act) : SettingsPreview.home(act, host.apps(), host.backdrop());
        preview.addView(pic, new FrameLayout.LayoutParams(-1, -1));
        preview.setVisibility(View.VISIBLE);
        hero.setVisibility(View.GONE);
    }

    /** Drawn again after a choice changed what it shows. */
    private void previewAgain() {
        String k = previewKind;
        previewKind = "";
        if (!k.isEmpty()) preview(k.equals("home") ? "home" : k.equals("wall") ? "wallpaper" : k.equals("sport") ? "sports" : k);
    }
    private final android.graphics.drawable.GradientDrawable heroBg;
    private final android.widget.ImageView heroGlyph;
    private int[] heroShown;

    /** The large icon beside the list shows {@code tag}'s; one with none of its own keeps what was there. */
    private void hero(String tag) {
        int[] ic = ICONS.get(tag);
        if (ic == null || ic == heroShown) return;
        boolean first = heroShown == null;
        heroShown = ic;
        heroBg.setColors(shade(ic[1]));
        heroGlyph.setImageResource(ic[0]);
        if (Ui.light || first || !isOpen()) return;
        // HIGH: the new icon settles in from a touch smaller, its glyph fading up
        hero.animate().cancel();
        hero.setScaleX(0.9f);
        hero.setScaleY(0.9f);
        hero.animate().scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(Ui.CTRL_POP_CURVE).start();
        heroGlyph.animate().cancel();
        heroGlyph.setAlpha(0.2f);
        heroGlyph.animate().alpha(1f).setDuration(180).setInterpolator(Ui.SOFT).start();
    }

    /** A row that sits on a card (a choice); cards, QR codes and the like stand alone. */
    private static boolean onCard(View v) {
        return v != null && v.getBackground() instanceof Segment;
    }

    /** An icon tile's colours: light at the top to deep at the foot, as tvOS Settings draws them. */
    private static int[] shade(int color) {
        return new int[]{Ui.mix(color, 0xFFFFFFFF, 0.15f), Ui.mix(color, 0xFF000000, 0.25f)};
    }

    /**
     * Each run of rows between two labels is one card: the first rounded at the top, the last at the
     * foot, a hairline between each two. A row in focus lifts off it white, as tvOS Settings does.
     */
    private void regroup() {
        List<View> shown = new java.util.ArrayList<>();
        for (int i = 0; i < rows.getChildCount(); i++) if (rows.getChildAt(i).getVisibility() != View.GONE) shown.add(rows.getChildAt(i));
        for (int k = 0; k < shown.size(); k++) {
            View c = shown.get(k);
            if (!onCard(c)) continue;
            boolean top = k == 0 || !onCard(shown.get(k - 1));
            boolean bottom = k == shown.size() - 1 || !onCard(shown.get(k + 1));
            ((Segment) c.getBackground()).set(top, bottom);
        }
    }

    /** A row's share of its card: rounded where the card begins or ends, a hairline under it otherwise. */
    static final class Segment extends android.graphics.drawable.Drawable {
        private final android.graphics.Paint fill = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG),
                hair = new android.graphics.Paint();
        private final android.graphics.Path path = new android.graphics.Path();
        private final float[] radii = new float[8];
        private final android.graphics.RectF box = new android.graphics.RectF();
        private static final int FILL = 0x1AFFFFFF, HAIR = 0x14FFFFFF;
        private boolean top = true, bottom = true;

        Segment() {
            fill.setColor(FILL);
            hair.setColor(HAIR);
        }

        void set(boolean top, boolean bottom) {
            if (top == this.top && bottom == this.bottom) return;
            this.top = top;
            this.bottom = bottom;
            onBoundsChange(getBounds());
            invalidateSelf();
        }

        @Override
        protected void onBoundsChange(android.graphics.Rect b) {
            float r = Ui.dpf(16);
            java.util.Arrays.fill(radii, 0, 4, top ? r : 0f);
            java.util.Arrays.fill(radii, 4, 8, bottom ? r : 0f);
            box.set(b);
            path.reset();
            path.addRoundRect(box, radii, android.graphics.Path.Direction.CW);
        }

        @Override
        public void draw(android.graphics.Canvas c) {
            if (Ui.light && !top && !bottom) c.drawRect(box, fill);
            else if (Ui.light && top && bottom) {
                float r = Ui.dpf(16);
                c.drawRoundRect(box, r, r, fill);
            } else c.drawPath(path, fill);
            if (!bottom) {
                android.graphics.Rect b = getBounds();
                c.drawRect(b.left + Ui.dp(16), b.bottom - Math.max(1, Ui.hair()), b.right - Ui.dp(16), b.bottom, hair);
            }
        }

        /** The row over it is lit by {@code f}, 0 to 1: this piece of the card fades as the row turns white. */
        void lit(float f) {
            setAlpha(Math.round(255 * (1f - f)));
            invalidateSelf();
        }

        @Override
        public void setAlpha(int a) {
            fill.setAlpha(Math.round((FILL >>> 24) * a / 255f));
            hair.setAlpha(Math.round((HAIR >>> 24) * a / 255f));
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter f) {
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    /** On or off, as a switch: green when on. Its off track darkens as the row it's in lights white. */
    static final class Switch extends View {
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final boolean on;
        private float lit;

        Switch(android.content.Context c, boolean on) {
            super(c);
            this.on = on;
        }

        void lit(float f) {
            lit = f;
            invalidate();
        }

        @Override
        protected void onDraw(android.graphics.Canvas c) {
            float w = getWidth(), h = getHeight(), r = h / 2f;
            p.setColor(on ? GREEN : Ui.mix(0x3DFFFFFF, 0x2915171B, lit));
            c.drawRoundRect(0, 0, w, h, r, r, p);
            p.setColor(0xFFFFFFFF);
            float k = r - Ui.dpf(2);
            c.drawCircle(on ? w - r : r, r, k, p);
        }
    }

    private void add(String label, String value, String tag, android.graphics.Bitmap thumb, Runnable run) {
        add(label, value, tag, thumb, run, null);
    }

    /** {@code sw}, when not null: the row is a switch, on or off. */
    private void add(String label, String value, String tag, android.graphics.Bitmap thumb, Runnable run, Boolean sw) {
        if (reading != null) {
            if (!tag.equals("find")) reading.add(new Found(page, "", readingSection, tag, label, ""));
            return;
        }
        Pad p = new Pad(act, null, 16, 0f);
        p.row = true;
        // at rest the card behind it shows through; focused, it lights white over it
        p.plainColor = 0;
        p.edgeLight = false;
        p.focusScale = 1.03f;
        p.setTag(tag);
        final Segment card = new Segment();
        p.setBackground(card);
        // lit, the row is a white pill a little larger than its place on the card: its piece of the
        // card goes as it lights, or it grew with the row and its square corners stood out round the pill's
        p.fillListener = card::lit;
        LinearLayout r = new LinearLayout(act);
        r.setGravity(Gravity.CENTER_VERTICAL);
        boolean picture = thumb != null || tag.startsWith("p:");
        int[] ic = (page.isEmpty() || page.equals("more") || page.equals("live") || page.equals("movies")) && !picture ? ICONS.get(tag) : null;
        r.setPadding(Ui.dp(picture ? 6 : ic != null ? 9 : 16), 0, Ui.dp(16), 0);
        if (ic != null) {
            // its icon on a small tile of its own colour, as on the main list of tvOS Settings
            FrameLayout tile = new FrameLayout(act);
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, shade(ic[1]));
            bg.setCornerRadius(Ui.dpf(7));
            tile.setBackground(bg);
            android.widget.ImageView g = new android.widget.ImageView(act);
            g.setImageResource(ic[0]);
            g.setColorFilter(0xFFFFFFFF);
            tile.addView(g, new FrameLayout.LayoutParams(Ui.dp(15), Ui.dp(15), Gravity.CENTER));
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(Ui.dp(24), Ui.dp(24));
            tl.rightMargin = Ui.dp(11);
            r.addView(tile, tl);
        }
        if (picture) {
            android.widget.ImageView iv = new android.widget.ImageView(act);
            iv.setTag("thumb");
            if (thumb != null) iv.setImageBitmap(thumb);
            iv.setBackgroundColor(0x14FFFFFF);
            iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            iv.setClipToOutline(true);
            iv.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View v, android.graphics.Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), Ui.dpf(7));
                }
            });
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(Ui.dp(50), Ui.dp(28));
            tl.rightMargin = Ui.dp(12);
            r.addView(iv, tl);
        }
        TextView name = p.tint(Ui.text(act, 13.5f, Ui.semibold, 0xFFFFFFFF), 1f);
        name.setText(label);
        Ui.shrinkToWidth(name, 11f);
        r.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        // a switch says On or Off by itself: the word only stays when it says more ("On · DLNA")
        boolean plain = sw != null && (value.equals(act.getString(R.string.on)) || value.equals(act.getString(R.string.off)));
        if (!value.isEmpty() && !plain) {
            TextView v = p.tint(Ui.text(act, 12, Ui.medium, 0xFFFFFFFF), 0.7f);
            v.setText(value);
            v.setEllipsize(TextUtils.TruncateAt.END);
            v.setMaxWidth(Ui.dp(sw != null ? 130 : 170));
            Ui.shrinkToWidth(v, 10f);
            r.addView(v);
        }
        if (sw != null) {
            Switch s = new Switch(act, sw);
            s.setContentDescription(value);
            LinearLayout.LayoutParams swl = new LinearLayout.LayoutParams(Ui.dp(30), Ui.dp(18));
            swl.leftMargin = Ui.dp(10);
            r.addView(s, swl);
            p.fillListener = f -> {
                card.lit(f);
                s.lit(f);
            };
        }
        p.addView(r, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        p.onClick = run;
        p.setOnFocusChangeListener((v, has) -> {
            if (has) explain(tag);
        });
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(36));
        // on a card with the row above it, it sits right under it; the first of a card leaves a gap
        View above = rows.getChildCount() > 0 ? rows.getChildAt(rows.getChildCount() - 1) : null;
        l.topMargin = onCard(above) ? 0 : Ui.dp(4);
        rows.addView(p, l);
    }

    /** A quiet label over a group of rows; never focused, so the remote moves straight past it. */
    private void section(String name) {
        if (reading != null) {
            readingSection = name;
            return;
        }
        TextView t = Ui.caps(act, 8, 0xA6FFFFFF, 0.28f);
        t.setText(name);
        t.setPadding(Ui.dp(16), 0, 0, 0);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        l.topMargin = Ui.dp(rows.getChildCount() == 0 ? 2 : 18);
        l.bottomMargin = Ui.dp(3);
        rows.addView(t, l);
    }

    /** The focused row's sentence beside the list, faded across; rows that need none leave it empty. */
    private void explain(String tag) {
        if (page.isEmpty()) hero(tag);
        preview(tag);
        Integer id = HELP.get(tag);
        String text = rowHelp.containsKey(tag) ? rowHelp.get(tag) : id == null ? "" : act.getString(id);
        if (text.contentEquals(help.getText())) return;
        final String next = text;
        help.animate().cancel();
        // LOW swaps the sentence at once: a fade on every step of a held Down costs frames there
        if (Ui.light) {
            help.setAlpha(1f);
            help.setText(next);
            return;
        }
        help.animate().alpha(0f).setDuration(90).setStartDelay(0).withEndAction(() -> {
            help.setText(next);
            help.animate().alpha(1f).setDuration(180).setStartDelay(0).setInterpolator(Ui.SOFT).start();
        }).start();
    }

    private static final java.util.Map<String, Integer> HELP = new java.util.HashMap<>();
    /** Sentences for rows made on the fly (each app on Free up memory), by tag. */
    private final java.util.Map<String, String> rowHelp = new java.util.HashMap<>();

    static {
        // Settings
        HELP.put("role", R.string.help_role);
        // what each row of Wallpaper does, said beside it (the owner, 2026-12-21: what are Music scenes, Beat glow…)
        HELP.put("photos", R.string.help_background);
        HELP.put(Prefs.DAILY, R.string.help_daily);
        HELP.put(Prefs.MOMENTS, R.string.help_moments);
        HELP.put(Prefs.PHOTO_SHARP, R.string.help_sharp);
        HELP.put(Prefs.SCENES, R.string.help_scenes);
        HELP.put(Prefs.SCENE_KIND, R.string.help_scene_kind);
        HELP.put(Prefs.BEAT, R.string.help_beat);
        HELP.put(Prefs.SAVER, R.string.help_saver);
        HELP.put(Prefs.AERIALS_AUTO, R.string.help_aerials_auto);
        HELP.put(Fondos.MOVE, R.string.help_fondo_move);
        HELP.put("profiles", R.string.help_profiles);
        HELP.put("wallpaper", R.string.help_wallpaper);
        HELP.put("drop", R.string.help_drop);
        HELP.put("home", R.string.help_home);
        HELP.put("hidden", R.string.help_hidden);
        HELP.put("picks", R.string.help_picks);
        HELP.put(Prefs.WEATHER, R.string.help_weather);
        HELP.put("city", R.string.help_city);
        HELP.put("auto", R.string.help_auto);
        HELP.put("shield", R.string.help_shield);
        HELP.put("anim", R.string.help_anim);
        HELP.put("tv", R.string.help_tv);
        HELP.put("android", R.string.help_android);
        HELP.put("w:forgive", R.string.help_w_forgive);
        HELP.put("wx:unit", R.string.help_wx_unit);
        HELP.put("trouble", R.string.help_trouble);
        HELP.put("backup", R.string.help_backup);
        HELP.put("updates", R.string.help_updates);
        HELP.put("remove", R.string.help_remove);
        // Home screen
        HELP.put("layout", R.string.help_layout);
        HELP.put("dockside", R.string.help_dockside);
        HELP.put("tiles", R.string.help_tiles);
        HELP.put("grid", R.string.help_grid);
        HELP.put(Prefs.GRID_PAGES, R.string.help_grid_pages);
        HELP.put("names", R.string.help_names);
        HELP.put(Prefs.PARALLAX, R.string.help_parallax);
        HELP.put("onlyapps", R.string.help_onlyapps);
        HELP.put("widgets", R.string.help_widgets);
        HELP.put(Prefs.TOP_SHELF, R.string.help_top_shelf);
        HELP.put(Prefs.PICKS, R.string.help_picks_shown);
        HELP.put(Prefs.WATCH, R.string.help_watch);
        HELP.put(Prefs.PLAY, R.string.help_play);
        HELP.put(Prefs.INPUT_PREVIEW, R.string.help_input_preview);
        HELP.put("light", R.string.help_light);
        HELP.put("homekeys", R.string.help_homekeys);
        HELP.put("takeover", R.string.help_takeover);
        HELP.put("previews", R.string.help_previews);
        HELP.put("keys", R.string.help_keys);
    }

    // ---- weather city ------------------------------------------------------------------------

    /** A kids' profile waiting for the PIN to be set before it's switched on. */
    private String pinFor;

    private void askPin() {
        inputFor = "pin";
        city.setHint(act.getString(R.string.a_pin_of_4_to));
        city.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        city.setText("");
        city.setVisibility(View.VISIBLE);
        city.requestFocus();
        keyboardFor(city);
    }

    private void setPin(String pin) {
        hideKeyboard();
        city.setVisibility(View.GONE);
        if (!pin.matches("[0-9]{4,8}")) {
            host.hud(R.drawable.ic_info, act.getString(R.string.n_4_to_8_digits));
            build();
            return;
        }
        Profiles.setPin(act, pin);
        if (pinFor != null) Profiles.setKids(act, pinFor, true);
        host.hud(R.drawable.ic_check, pinFor != null ? act.getString(R.string.kids_profile_on_remember_the) : act.getString(R.string.pin_changed));
        String tag = pinFor != null ? "pr:kids:" + pinFor : "pr:pin";
        pinFor = null;
        build();
        focusTag(tag);
    }

    /** The field again, this time for a new profile's name. */
    private void askProfile() {
        inputFor = "profile";
        city.setHint(act.getString(R.string.a_name_then_ok));
        city.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        city.setText("");
        city.setVisibility(View.VISIBLE);
        city.requestFocus();
        keyboardFor(city);
    }

    private void askRename(Profiles.Profile pr) {
        inputFor = "rename:" + pr.id;
        city.setHint(act.getString(R.string.a_name_then_ok));
        city.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        city.setText(pr.name);
        city.setSelection(city.getText().length());
        city.setVisibility(View.VISIBLE);
        city.requestFocus();
        keyboardFor(city);
    }

    private void renameProfile(String id, String name) {
        hideKeyboard();
        city.setVisibility(View.GONE);
        inputFor = "city";
        if (!name.isEmpty()) {
            Profiles.rename(act, id, name.length() > 18 ? name.substring(0, 18) : name);
            host.hud(R.drawable.ic_check, act.getString(R.string.hello_name, name));
            if (LumenSync.signedIn(act)) new SafeThread(() -> LumenSync.sync(act.getApplicationContext()), "sync").start();
        }
        build();
        focusTag("pr:ren:" + id);
    }

    private void addProfile(String name) {
        hideKeyboard();
        city.setVisibility(View.GONE);
        if (name.isEmpty()) {
            build();
            return;
        }
        Profiles.Profile pr = Profiles.add(act, name.length() > 18 ? name.substring(0, 18) : name);
        if (pr == null) {
            host.hud(R.drawable.ic_info, act.getString(R.string.five_profiles_at_most));
            build();
            return;
        }
        Profiles.use(act, pr.id);
        host.hud(R.drawable.ic_check, act.getString(R.string.hello_name, pr.name) + "  ·  " + act.getString(R.string.same_addons_own_cw));
        host.applied("profile");
        if (isOpen()) {
            build();
            focusTag("pr:" + pr.id);
        }
    }

    private void askCity() {
        inputFor = "city";
        city.setHint(act.getString(R.string.type_a_city_then_ok));
        city.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        city.setText("");
        city.setVisibility(View.VISIBLE);
        city.requestFocus();
        keyboardFor(city);
    }

    /** Open-Meteo's free geocoder (no key) turns the name into coordinates. */
    private void findCity(String name) {
        if (name.isEmpty()) return;
        hideKeyboard();
        new SafeThread(() -> {
            String found = null;
            try {
                HttpURLConnection con = (HttpURLConnection) new URL("https://geocoding-api.open-meteo.com/v1/search?count=1&name="
                        + URLEncoder.encode(name, "UTF-8")).openConnection();
                con.setConnectTimeout(10_000);
                con.setReadTimeout(10_000);
                try (InputStream in = con.getInputStream(); Scanner s = new Scanner(in, "UTF-8").useDelimiter("\\A")) {
                    JSONObject r = new JSONObject(s.hasNext() ? s.next() : "{}").getJSONArray("results").getJSONObject(0);
                    found = r.optString("name");
                    Prefs.device(act).edit().putBoolean("geo_manual", true).putFloat("geo_lat", (float) r.getDouble("latitude"))
                            .putFloat("geo_lon", (float) r.getDouble("longitude")).putString("wx_city", found)
                            .putLong("wx_at", 0).apply();
                    Weather.placeSun(act);
                } finally {
                    con.disconnect();
                }
            } catch (Exception ignored) {
            }
            final String f = found;
            act.runOnUiThread(() -> {
                city.setVisibility(View.GONE);
                host.hud(R.drawable.ic_place, f != null ? act.getString(R.string.weather_now_follows, f) : act.getString(R.string.couldnt_find, name));
                if (f != null) host.applied("weather");
                build();
                // back on the row it was typed from, not the top of the list
                focusTag("city");
            });
        }, "geocode").start();
    }

    private void hideKeyboard() {
        Compat.svc(act, InputMethodManager.class).hideSoftInputFromWindow(city.getWindowToken(), 0);
    }

    private static LinearLayout.LayoutParams lp(int left, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.leftMargin = Ui.dp(left);
        p.topMargin = Ui.dp(top);
        return p;
    }
}
