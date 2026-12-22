package app.lumen.tv;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Play's Live TV, laid out as Vesper's: the countries down the left (their flag, their name and
 * how many channels), favourites and everything above them; the chosen country's groups across
 * the top; its channels as a grid of logos with what's on now from the guide. Only the channels
 * on screen are made (a list can hold 100,000).
 */
final class LivePage {
    /** Search, at the top of the list above Favourites. */
    private static final String FIND = "\u0000find";
    private static final String RECENT = "\u0000recent";
    private static final String FAVS = "\u0000fav", ALL = "\u0000all", OTHER = "\u0000other", HIDDEN = "\u0000hidden", SETTINGS = "\u0000settings";
    /** What you've hidden (OK held): channels by address, folders by name, countries by code; per profile. */
    static final String HID_CH = "live_hidden_channels", HID_GR = "live_hidden_groups", HID_CO = "live_hidden_countries";
    /** Folders brought out to the left column on their own (OK held on one), and the column's own order. */
    static final String PROMOTED = "live_promoted_groups", ORDER = "live_column_order", PROMO = "\u0000g:";
    private Set<String> promoted = new java.util.HashSet<>();
    /** The entry being moved (Move, then Up / Down, OK to leave it), or null. */
    private String moving;
    private List<M3u.Channel> hidden = new ArrayList<>();
    private Set<String> hidCh, hidGr, hidCo;
    private final PlayHub hub;
    private final LinearLayout root, groupRow;
    private final ListView side;
    private final GridView grid;
    private final TextView note;
    private List<M3u.Channel> all = new ArrayList<>();
    /** Countries by code (OTHER for none), each with its groups and their channels, in the list's order. */
    private final Map<String, Map<String, List<M3u.Channel>>> by = new LinkedHashMap<>();
    /** Categories: "\u0000k:Sports" → country code → channels. */
    private final Map<String, Map<String, List<M3u.Channel>>> byKind = new LinkedHashMap<>();
    private static final String KIND = "\u0000k:";
    private final Map<String, Countries.Country> countryOf = new HashMap<>();
    private final List<String> keys = new ArrayList<>();
    private Set<String> favs;
    private String country = ALL, group;
    private List<M3u.Channel> shown = new ArrayList<>();
    /**
     * Copies of one channel (Bein Sport 01 RAW, SD, HD, FHD, 4K) shown as one, their name without the
     * quality; OK on it asks which one (owner, 2026-11-29). Keyed by the copy shown.
     */
    private final Map<M3u.Channel, List<M3u.Channel>> copies = new java.util.HashMap<>();
    private final Map<M3u.Channel, String> copyName = new java.util.HashMap<>();
    static final String GROUP_COPIES = "live_group_copies";
    private static final java.util.regex.Pattern QUAL = java.util.regex.Pattern.compile(
            "(?i)[\\s|:\\-_\\[\\(]*\\b(raw|sd|hd|fhd|uhd|4k|8k|hevc|h\\.?265|1080p?|720p?|2160p?|50 ?fps|60 ?fps|backup|ᴴᴰ|ᶠᴴᴰ)\\b[\\]\\)]*\\s*$");

    /** A channel's name with the quality words at its end taken off ("Bein Sport 01 FHD" → "Bein Sport 01"). */
    /** {@link #baseName} of a channel, worked out once (a list of 100,000, each time a country was picked, held the screen). */
    static String baseOf(M3u.Channel c) {
        String b = c.liveBase;
        if (b == null) c.liveBase = b = baseName(c.name);
        return b;
    }

    static String qualOf(M3u.Channel c) {
        String q = c.liveQual;
        if (q == null) c.liveQual = q = qualityOf(c.name);
        return q;
    }

    private static final Set<String> QUAL_WORDS = new java.util.HashSet<>(java.util.Arrays.asList(
            "raw", "sd", "hd", "fhd", "uhd", "4k", "8k", "hevc", "h265", "h.265", "1080", "1080p", "720", "720p", "2160", "2160p",
            "50fps", "60fps", "backup", "ᴴᴰ", "ᶠᴴᴰ"));

    private static boolean sep(char ch) {
        return Character.isWhitespace(ch) || ch == '|' || ch == ':' || ch == '-' || ch == '_' || ch == '[' || ch == '(' || ch == ']' || ch == ')';
    }

    /** By hand (a regular expression from the end, on 100,000 names, took seconds on a TV): quality words off the end. */
    static String baseName(String name) {
        String n = name.trim();
        int end = n.length();
        while (true) {
            int e = end;
            while (e > 0 && (n.charAt(e - 1) == ']' || n.charAt(e - 1) == ')' || Character.isWhitespace(n.charAt(e - 1)))) e--;
            int b = e;
            while (b > 0 && !sep(n.charAt(b - 1))) b--;
            if (b == e) break;
            String w = n.substring(b, e).toLowerCase(java.util.Locale.ROOT);
            int cut = b;
            if (w.equals("fps")) {
                // "50 fps"
                int pe = b;
                while (pe > 0 && Character.isWhitespace(n.charAt(pe - 1))) pe--;
                int pb = pe;
                while (pb > 0 && !sep(n.charAt(pb - 1))) pb--;
                String p = n.substring(pb, pe);
                if (!(p.equals("50") || p.equals("60"))) break;
                cut = pb;
            } else if (!QUAL_WORDS.contains(w)) break;
            // a word glued to the name ("ESPNHD") isn't one: only after a separator, or at the start
            while (cut > 0 && sep(n.charAt(cut - 1))) cut--;
            if (cut == 0) break;
            end = cut;
        }
        String out = n.substring(0, end).trim();
        return out.isEmpty() ? n : out;
    }

    /** What the copy's name says of its quality ("FHD", "4K"; "·" when nothing). */
    static String qualityOf(String name) {
        String b = baseName(name);
        String q = name.trim().substring(Math.min(b.length(), name.trim().length())).replaceAll("[\\[\\]()|:_\\-]", " ").trim();
        return q.isEmpty() ? "·" : q.toUpperCase(java.util.Locale.ROOT);
    }

    /** The order copies are offered in: the sharpest a TV plays surely first, RAW last. */
    private static int qualityRank(String q) {
        // best first, as Sports' sources: 4K, FHD, HD, plain, SD; 8K and RAW last
        return Sports.versionRank(q.equals("·") ? "" : q);
    }

    private List<M3u.Channel> grouped(List<M3u.Channel> in) {
        copies.clear();
        copyName.clear();
        if (!Prefs.of(hub).getBoolean(GROUP_COPIES, true)) return in;
        Map<String, M3u.Channel> first = new java.util.LinkedHashMap<>();
        List<M3u.Channel> out = new ArrayList<>();
        for (M3u.Channel c : in) {
            String base = baseOf(c);
            String k = c.group + "\n" + base.toLowerCase(java.util.Locale.ROOT);
            M3u.Channel rep = first.get(k);
            if (rep == null) {
                first.put(k, c);
                out.add(c);
                List<M3u.Channel> l = new ArrayList<>();
                l.add(c);
                copies.put(c, l);
                copyName.put(c, base);
            } else copies.get(rep).add(c);
        }
        // one copy: as it was (its own name); more: sorted, the best first, and offered to the player
        final List<M3u.Playlist> lists = M3u.shown(hub);
        final List<Object[]> offer = new ArrayList<>();
        for (int i = 0; i < out.size(); i++) {
            M3u.Channel rep = out.get(i);
            List<M3u.Channel> l = copies.get(rep);
            if (l == null) continue;
            if (l.size() < 2) {
                copies.remove(rep);
                copyName.remove(rep);
                continue;
            }
            Collections.sort(l, (a, b) -> qualityRank(qualOf(a)) - qualityRank(qualOf(b)));
            // the best copy stands for the channel (OK previews it straight away)
            M3u.Channel best = l.get(0);
            if (best != rep) {
                out.set(i, best);
                copies.remove(rep);
                copies.put(best, l);
                copyName.put(best, copyName.remove(rep));
            }
            List<String> labels = new ArrayList<>();
            for (M3u.Channel c : l) labels.add(qualOf(c));
            offer.add(new Object[]{labels, l});
        }
        // the player's Resolution button: its addresses worked out away from the screen
        if (!offer.isEmpty()) hub.net.execute(() -> {
            for (Object[] o : offer) {
                @SuppressWarnings("unchecked") List<String> lb = (List<String>) o[0];
                @SuppressWarnings("unchecked") List<M3u.Channel> ch = (List<M3u.Channel>) o[1];
                PlayVideo.offerVersions(lists, lb, ch);
            }
        });
        return out;
    }

    /** The name a channel shows by: its copies' shared one, else its own. */
    private String label(M3u.Channel c) {
        String g = copyName.get(c);
        return Countries.shown(hub, g != null ? g : c.name);
    }

    /** OK on a channel with copies: which one, then on with it; one copy: straight on. */
    private void chooseCopy(final M3u.Channel c, final ChannelPick then) {
        final List<M3u.Channel> l = copies.get(c);
        if (l == null || l.size() < 2) {
            then.go(c);
            return;
        }
        // the copy already previewing: on with it, no question (OK again: full screen)
        for (M3u.Channel x : l) if (peek.previewing(x)) {
            then.go(x);
            return;
        }
        // no question (owner, 2026-11-29): the best copy; the others are in the player's resolution button
        then.go(l.get(0));
    }

    private interface ChannelPick {
        void go(M3u.Channel c);
    }

    LivePage(PlayHub hub) {
        this.hub = hub;
        root = new LinearLayout(hub);
        // as the phone's Live TV (the owner, 2026-12-21): black, the countries as cards with their flags, the
        // categories as pills, the channels as lines with what's on and until when
        root.setBackgroundColor(0xFF000000);
        side = list();
        side.setDividerHeight(Ui.dp(6));
        root.addView(side, new LinearLayout.LayoutParams(Ui.dp(240), -1));
        LinearLayout right = new LinearLayout(hub);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setPadding(Ui.dp(28), Ui.dp(16), Ui.dp(28), 0);
        root.addView(right, new LinearLayout.LayoutParams(0, -1, 1f));
        LinearLayout head = new LinearLayout(hub);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = Ui.text(hub, 24, Ui.heavy, PlayHub.INK);
        t.setText(R.string.live_channels_title);
        t.setLetterSpacing(-0.02f);
        head.addView(t);
        note = Ui.text(hub, 11, Ui.semibold, Tint.main);
        note.setText(R.string.play_loading);
        note.setPadding(Ui.dp(9), Ui.dp(3), Ui.dp(9), Ui.dp(3));
        note.setBackground(PlayHub.pill(Tint.a(0x26), 10));
        head.addView(note, PlayHub.lp(-2, -2, 14, 0, 0, 0));
        right.addView(head, PlayHub.lp(-1, -2, 0, 0, 0, 10));
        // the phone's layout (the owner, 2026-12-21): Countries, Categories, Favorites at the top, the cards of the
        // one picked under them (each country with its flag and how many channels), its categories as pills, the
        // channels; the column at the left stays for the look before it (Settings → Live TV → Channels)
        top = layout(hub).equals("top");
        tabsRow = new LinearLayout(hub);
        cards = new LinearLayout(hub);
        cards.setPadding(Ui.dp(2), Ui.dp(4), Ui.dp(40), Ui.dp(4));
        cards.setClipChildren(false);
        if (top) {
            side.setVisibility(View.GONE);
            right.addView(tabsRow, PlayHub.lp(-1, -2, 0, 0, 0, 8));
            HorizontalScrollView cs = new Smooth.Horizontal(hub);
            cs.setHorizontalScrollBarEnabled(false);
            cs.setClipToPadding(false);
            cs.setClipChildren(false);
            cs.addView(cards);
            right.addView(cs, PlayHub.lp(-1, -2, 0, 0, 0, 8));
        }
        HorizontalScrollView hs = new Smooth.Horizontal(hub);
        hs.setHorizontalScrollBarEnabled(false);
        groupRow = new LinearLayout(hub);
        groupRow.setPadding(0, Ui.dp(3), Ui.dp(40), Ui.dp(3));
        hs.addView(groupRow);
        right.addView(hs, PlayHub.lp(-1, -2, 0, 0, 0, 10));
        grid = new GridView(hub);
        // Settings → Live TV → View: a list as Vesper's (number, logo with its flag, what's on, until when), or squares
        listMode = isList(hub);
        grid.setNumColumns(listMode ? 1 : 3);
        grid.setHorizontalSpacing(Ui.dp(14));
        grid.setVerticalSpacing(Ui.dp(listMode ? 4 : 14));
        grid.setSelector(PlayHub.pill(Color.TRANSPARENT, 12));
        grid.setDrawSelectorOnTop(true);
        grid.setClipToPadding(false);
        grid.setPadding(Ui.dp(4), Ui.dp(6), Ui.dp(4), Ui.dp(40));
        grid.setVerticalScrollBarEnabled(false);
        grid.setSelector(ring());
        // at the right, as Vesper's: the channel in focus previewed, its guide under it
        peek = new Peek(hub);
        if (top) {
            // as the computer's (the owner, 2026-12-21): the tabs, the countries and their categories across the whole
            // width, and only under them the channels at the left and the preview at the right
            LinearLayout split = new LinearLayout(hub);
            split.addView(grid, new LinearLayout.LayoutParams(0, -1, 1f));
            LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(0, -1, 1.1f);
            pl.leftMargin = Ui.dp(14);
            split.addView(peek.view, pl);
            right.addView(split, new LinearLayout.LayoutParams(-1, 0, 1f));
        } else {
            right.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1f));
            root.addView(peek.view, new LinearLayout.LayoutParams(Ui.dp(360), -1));
        }
        // Settings → View changed while this page is built: the list (or squares) at once
        Prefs.of(hub).registerOnSharedPreferenceChangeListener(viewChanged);
        // the chosen row glides to the middle, as a TV's guide does, instead of the grid jumping a row at its edge
        grid.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int i, long id) {
                if (grid.hasFocus() && i >= 0 && i < shown.size()) peek.focus(shown.get(i));
                if (view == null || grid.getHeight() == 0) return;
                int mid = (grid.getHeight() - view.getHeight()) / 2;
                if (Math.abs(view.getTop() - mid) > view.getHeight() / 2) grid.smoothScrollToPositionFromTop(i, mid, 220);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        load();
    }

    View view() {
        if (frame == null) {
            // while the lists are read: only a quiet loader in the middle, then the whole page at once (the owner,
            // 2026-12-21: the empty page with "Loading…" and a half hint looked bad)
            frame = new FrameLayout(hub);
            frame.setBackgroundColor(0xFF000000);
            frame.addView(root, new FrameLayout.LayoutParams(-1, -1));
            loader = new LinearLayout(hub);
            loader.setOrientation(LinearLayout.VERTICAL);
            loader.setGravity(Gravity.CENTER);
            android.widget.ProgressBar pb = new android.widget.ProgressBar(hub);
            pb.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Tint.main));
            loader.addView(pb, new LinearLayout.LayoutParams(Ui.dp(34), Ui.dp(34)));
            TextView w = Ui.text(hub, 12, Ui.medium, PlayHub.SOFT);
            w.setText(R.string.live_loading_channels);
            loader.addView(w, PlayHub.lp(-2, -2, 0, 12, 0, 0));
            frame.addView(loader, new FrameLayout.LayoutParams(-1, -1));
            if (all == null || all.isEmpty()) root.setAlpha(0f);
            else loader.setVisibility(View.GONE);
        }
        return frame;
    }

    private FrameLayout frame;
    private LinearLayout loader;

    /** The page in, all of it at once, the loader gone. */
    private void ready() {
        if (loader != null) loader.setVisibility(View.GONE);
        if (root.getAlpha() < 1f) root.animate().alpha(1f).setDuration(180).start();
    }

    void quiet() {
        if (peek != null) peek.away();
    }

    private static GradientDrawable ring() {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(Ui.dpf(12));
        g.setColor(Color.TRANSPARENT);
        g.setStroke(Ui.dp(3), Ui.RING_TOP);
        return g;
    }

    private ListView list() {
        ListView lv = new ListView(hub);
        lv.setDivider(null);
        lv.setDividerHeight(0);
        lv.setVerticalScrollBarEnabled(false);
        lv.setItemsCanFocus(false);
        lv.setCacheColorHint(Color.TRANSPARENT);
        // where the focus is, plainly: a lit ring, as on the channels
        GradientDrawable sel = new GradientDrawable();
        sel.setCornerRadius(Ui.dpf(12));
        sel.setColor(0x3DFFFFFF);
        sel.setStroke(Ui.dp(2), Ui.RING_TOP);
        lv.setSelector(sel);
        lv.setDrawSelectorOnTop(false);
        lv.setPadding(Ui.dp(10), Ui.dp(14), Ui.dp(10), Ui.dp(30));
        lv.setClipToPadding(false);
        return lv;
    }

    private void load() {
        final Context app = hub.getApplicationContext();
        hub.net.execute(() -> {
            List<M3u.Channel> got = new ArrayList<>(), away = new ArrayList<>();
            final Set<String> hc = set(app, HID_CH), hg = set(app, HID_GR), hco = set(app, HID_CO), up = set(app, PROMOTED);
            for (M3u.Playlist p : M3u.shown(app)) {
                for (M3u.Channel c : M3u.channels(app, p)) {
                    if (Countries.divider(c.name)) continue;
                    boolean off = hc.contains(c.url) || (!c.group.isEmpty() && hg.contains(c.group));
                    if (!off && !hco.isEmpty()) off = hco.contains(codeOf(c, up));
                    (off ? away : got).add(c);
                }
            }
            // the countries and their groups, read once
            Map<String, Map<String, List<M3u.Channel>>> map = new LinkedHashMap<>();
            Map<String, Countries.Country> cs = new HashMap<>();
            for (M3u.Channel c : got) {
                String code = codeOf(c, up);
                if (!code.startsWith(PROMO) && !code.equals(OTHER)) cs.put(code, Countries.of(c.group.isEmpty() ? c.name : c.group));
                Map<String, List<M3u.Channel>> groups = map.get(code);
                if (groups == null) map.put(code, groups = new LinkedHashMap<>());
                String g = c.group.isEmpty() ? "" : c.group;
                List<M3u.Channel> l = groups.get(g);
                if (l == null) groups.put(g, l = new ArrayList<>());
                l.add(c);
            }
            // categories (Sports, News…) across every country, each split by country for its chips
            Map<String, Map<String, List<M3u.Channel>>> kinds = new LinkedHashMap<>();
            for (String k : Kinds.ORDER) kinds.put(KIND + k, new LinkedHashMap<>());
            for (M3u.Channel c : got) {
                String k = Kinds.of(c);
                if (k == null) continue;
                String code = codeOf(c, up);
                Map<String, List<M3u.Channel>> byc = kinds.get(KIND + k);
                List<M3u.Channel> l = byc.get(code);
                if (l == null) byc.put(code, l = new ArrayList<>());
                l.add(c);
            }
            for (String k : Kinds.ORDER) if (kinds.get(KIND + k).isEmpty()) kinds.remove(KIND + k);
            final Set<String> f = M3u.favourites(app);
            hub.main.post(() -> {
                if (hub.isDestroyed()) return;
                all = got;
                hidden = away;
                hidCh = hc;
                hidGr = hg;
                hidCo = hco;
                promoted = up;
                favs = f;
                by.clear();
                by.putAll(map);
                byKind.clear();
                byKind.putAll(kinds);
                countryOf.clear();
                countryOf.putAll(cs);
                ready();
                if (all.isEmpty() && hidden.isEmpty()) {
                    note.setText(R.string.play_no_lists);
                    shown = new ArrayList<>();
                    grid.setAdapter(new Channels());
                    hub.toast(hub.getString(R.string.play_no_lists_body));
                    return;
                }
                note.setText(hub.getString(R.string.play_n_channels, all.size()));
                final String was = country;
                buildSide();
                pick(keys.contains(was) ? was : ALL, null);
                // inside home, focus stays on home's tab until Down
                if (top) {
                    // a country first, as the phone's (the one before, if there was one)
                    if (!keys.contains(was) || was.equals(ALL)) for (String k : keys) if (tabOf(k) == 0) {
                        pick(k, null);
                        break;
                    }
                    tab = tabOf(country);
                    buildTop();
                }
                if (hub.mayTakeFocus()) focusSide();
                // the guides, when the lists have them: what's on comes under each channel once read
                hub.net.execute(() -> {
                    Guide.ready(app);
                    hub.main.post(() -> {
                        if (!hub.isDestroyed() && grid.getAdapter() != null) ((BaseAdapter) grid.getAdapter()).notifyDataSetChanged();
                    });
                });
            });
        });
    }

    private Map<String, List<M3u.Channel>> groupsOf(String key) {
        return key.startsWith(KIND) ? byKind.get(key) : by.get(key);
    }

    private int count(String code) {
        int n = 0;
        Map<String, List<M3u.Channel>> g = groupsOf(code);
        if (g != null) for (List<M3u.Channel> l : g.values()) n += l.size();
        return n;
    }

    private void buildSide() {
        keys.clear();
        keys.add(FIND);
        keys.add(FAVS);
        // under Favourites: the channels played lately (the owner, 2026-12-03)
        keys.add(RECENT);
        keys.add(ALL);
        keys.addAll(byKind.keySet());
        List<String> codes = new ArrayList<>(by.keySet());
        codes.remove(OTHER);
        // the countries with the most channels first, as the list's own order would be arbitrary
        final List<String> mine = new ArrayList<>(java.util.Arrays.asList(Prefs.of(hub).getString(ORDER, "").split("\u0001")));
        Collections.sort(codes, (a, b) -> {
            int ia = mine.indexOf(a), ib = mine.indexOf(b);
            if (ia >= 0 && ib >= 0) return ia - ib;
            if (ia >= 0) return -1;
            if (ib >= 0) return 1;
            return count(b) - count(a);
        });
        keys.addAll(codes);
        if (by.containsKey(OTHER)) keys.add(OTHER);
        if (!hidden.isEmpty()) keys.add(HIDDEN);
        // at the very bottom: Live TV's settings in home's Settings
        if (hub.embedded()) keys.add(SETTINGS);
        side.setAdapter(new Side());
        side.setOnItemClickListener((p, v, i, id) -> {
            if (keys.get(i).equals(SETTINGS)) {
                hub.settings("live");
                return;
            }
            if (keys.get(i).equals(FIND)) {
                hub.findChannels();
                return;
            }
            pick(keys.get(i), null);
            grid.requestFocus();
        });
        side.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int i, long id) {
                final String k = keys.get(i);
                hub.main.removeCallbacks(later);
                if (k.equals(SETTINGS) || k.equals(FIND)) return;
                // only while the list still has focus: a country picked late, after Right into the
                // channels, swapped the grid from under the focus
                later = () -> {
                    if (side.hasFocus()) pick(k, null);
                };
                hub.main.postDelayed(later, 250);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        // into the channels before the country under focus was shown: shown first, so they're its own
        grid.setOnFocusChangeListener((v, has) -> {
            // the channels' ring only while they have focus: it stayed on, and the countries looked unlit
            grid.setSelector(has ? ring() : PlayHub.pill(Color.TRANSPARENT, 12));
            // out to the countries: the preview stays on (it goes with the page, or with OK on another)
            if (!has) return;
            int sel = grid.getSelectedItemPosition();
            if (sel >= 0 && sel < shown.size()) peek.focus(shown.get(sel));
            hub.main.removeCallbacks(later);
            int at = top ? -1 : side.getSelectedItemPosition();
            if (at >= 0 && at < keys.size() && !keys.get(at).equals(country) && !keys.get(at).equals(FIND) && !keys.get(at).equals(SETTINGS)) {
                pick(keys.get(at), null);
                grid.setSelection(0);
            }
        });
        grid.setOnItemClickListener((p, v, i, id) -> {
            if (i < 0 || i >= shown.size()) return;
            // copies of one channel: which resolution first, then as any other channel
            chooseCopy(shown.get(i), c -> {
                // OK: first its preview at the right; OK on the one previewing: full screen
                // in Recent from its preview on (the owner, 2026-12-03)
                M3u.played(hub, c.url);
                if (!peek.previewing(c) && Prefs.of(hub).getBoolean(PREVIEW_FIRST, true)) {
                    peek.preview(c);
                    return;
                }
                // the list played through (CH+ / CH-) with the copy chosen in its place
                List<M3u.Channel> list = new ArrayList<>(shown);
                list.set(i, c);
                List<PlayVideo.Item> items = PlayHub.channelItems(hub.getApplicationContext(), list);
                // the channel previewing: the full screen takes its player (one connection, not two)
                if (Prefs.of(hub).getString(PlayHub.PLAYER, "internal").equals("internal")) peek.handTo(c, items.get(i).url);
                else peek.away();
                PlayHub.play(hub.act, items, i);
            });
        });
        grid.setOnItemLongClickListener((p, v, i, id) -> {
            channelMenu(i);
            return true;
        });
        grid.setOnKeyListener((v, code, e) -> {
            if (code == KeyEvent.KEYCODE_MENU && e.getAction() == KeyEvent.ACTION_UP) {
                channelMenu(grid.getSelectedItemPosition());
                return true;
            }
            return false;
        });
        side.setOnItemLongClickListener((p, v, i, id) -> {
            countryMenu(keys.get(i));
            return true;
        });
    }

    private Runnable later = () -> { };

    // ---- the top layout: tabs, cards, as the phone's --------------------------------------------

    static final String LAYOUT = "live_layout";

    static String layout(Context c) {
        return Prefs.of(c).getString(LAYOUT, "top");
    }

    private final boolean top;
    private final LinearLayout tabsRow, cards;
    /** 0 the countries, 1 the categories, 2 favourites and the rest. */
    private int tab;

    private int tabOf(String k) {
        if (k.equals(ALL) || k.startsWith(KIND)) return 1;
        if (k.equals(FAVS) || k.equals(RECENT) || k.equals(HIDDEN)) return 2;
        if (k.equals(FIND) || k.equals(SETTINGS)) return -1;
        return 0;
    }

    /** Focus where the countries are: the card picked in the top layout, the column otherwise. */
    private void focusSide() {
        if (!top) {
            side.requestFocus();
            return;
        }
        View on = cards.findViewWithTag(country);
        if (on == null && cards.getChildCount() > 0) on = cards.getChildAt(0);
        if (on != null) on.requestFocus();
        else if (tabsRow.getChildCount() > 0) tabsRow.getChildAt(0).requestFocus();
    }

    private void buildTop() {
        if (!top) return;
        tabsRow.removeAllViews();
        // Search first, then Countries, Categories, Favorites, then Customize (the owner, 2026-12-21)
        tabsRow.addView(topKey(R.drawable.mi_search, hub.getString(R.string.live_find_channels), false, hub::findChannels), PlayHub.lp(-2, -2, 0, 0, 8, 0));
        int[] names = {R.string.live_tab_countries, R.string.live_tab_categories, R.string.live_tab_favourites};
        int[] icons = {R.drawable.mi_language, R.drawable.mi_live_tv, R.drawable.ic_star};
        for (int i = 0; i < 3; i++) {
            final int t = i;
            tabsRow.addView(topKey(icons[i], hub.getString(names[i]), tab == i, () -> {
                tab = t;
                buildTop();
                // its first card shown at once
                for (String k : keys) if (tabOf(k) == t) {
                    pick(k, null);
                    buildCards();
                    break;
                }
                View b = tabsRow.getChildAt(t + 1);
                if (b != null) b.requestFocus();
            }), PlayHub.lp(-2, -2, 0, 0, 8, 0));
        }
        // which countries show, and which groups inside each
        tabsRow.addView(topKey(R.drawable.mi_tune, hub.getString(R.string.live_customize), false, this::customize), PlayHub.lp(-2, -2, 6, 0, 0, 0));
        // Multi: two places, each a channel by name or one carrying a game on now (the owner, 2026-12-21)
        tabsRow.addView(topKey(R.drawable.mi_grid_view, hub.getString(R.string.multi), false, () -> {
            peek.away();
            MultiActivity.startLive(hub.act);
        }), PlayHub.lp(-2, -2, 6, 0, 0, 0));
        buildCards();
    }

    private View topKey(int icon, String text, final boolean on, final Runnable run) {
        final LinearLayout b = new LinearLayout(hub);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setPadding(Ui.dp(11), Ui.dp(4), Ui.dp(13), Ui.dp(4));
        final ImageView ic = new ImageView(hub);
        ic.setImageResource(icon);
        b.addView(ic, PlayHub.lp(Ui.dp(12), Ui.dp(12), 0, 0, 6, 0));
        final TextView t = Ui.text(hub, 10, Ui.semibold, PlayHub.INK);
        t.setText(text);
        b.addView(t);
        final int edge = PlayHub.ringColor(hub);
        final Runnable paint = () -> {
            boolean has = b.hasFocus();
            GradientDrawable d = new GradientDrawable();
            d.setCornerRadius(Ui.dpf(18));
            d.setColor(on ? Tint.a(0x33) : has ? 0x26FFFFFF : 0x0FFFFFFF);
            d.setStroke(Ui.dp(has ? 2 : 1), has ? edge : on ? Tint.main : 0x1FFFFFFF);
            b.setBackground(d);
            ic.setColorFilter(on ? Tint.main : 0xCCFFFFFF);
        };
        paint.run();
        b.setFocusable(true);
        b.setClickable(true);
        b.setOnClickListener(v -> run.run());
        b.setOnFocusChangeListener((v, has) -> paint.run());
        return b;
    }

    /** The picked tab's cards: a country's flag, name and count; a category's or Favourites' name and count. */
    private void buildCards() {
        cards.removeAllViews();
        for (final String k : keys) {
            if (tabOf(k) != tab) continue;
            cards.addView(card(k), PlayHub.lp(Ui.dp(100), Ui.dp(68), 0, 0, 8, 0));
        }
    }

    private View card(final String k) {
        final LinearLayout c = new LinearLayout(hub);
        c.setTag(k);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER);
        c.setPadding(Ui.dp(6), Ui.dp(5), Ui.dp(6), Ui.dp(5));
        Countries.Country co = countryOf.get(k);
        if (co != null && co.flag != null) {
            ImageView flag = new ImageView(hub);
            flag.setScaleType(ImageView.ScaleType.CENTER_CROP);
            flag.setClipToOutline(true);
            flag.setBackground(PlayHub.pill(0x00000000, 3));
            hub.art.into(flag, co.flagUrl(), Ui.dp(64));
            c.addView(flag, new LinearLayout.LayoutParams(Ui.dp(26), Ui.dp(18)));
        } else {
            // a region with no flag: its part of the globe (the owner, 2026-12-22)
            String region = regionMark(k);
            TextView mark = Ui.text(hub, region != null ? 16 : 13, Ui.bold, PlayHub.INK);
            mark.setGravity(Gravity.CENTER);
            if (region != null) mark.setText(region);
            else mark.setText(k.equals(FAVS) ? "★" : k.equals(RECENT) ? "⟲" : k.equals(HIDDEN) ? "⊘" : k.equals(ALL) ? "▦"
                    : k.startsWith(KIND) ? Kinds.icon(k.substring(KIND.length())) : k.startsWith(PROMO) ? "▸" : "🌐");
            c.addView(mark, new LinearLayout.LayoutParams(-2, Ui.dp(region != null ? 22 : 18)));
        }
        TextView n = Ui.text(hub, 10, Ui.bold, PlayHub.INK);
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.END);
        n.setGravity(Gravity.CENTER);
        n.setText(k.equals(moving) ? "◀ " + name(k) + " ▶" : name(k));
        n.setTag(NAME);
        c.addView(n, PlayHub.lp(-1, -2, 0, 4, 0, 0));
        int count = k.equals(FAVS) || k.equals(RECENT) ? -1 : k.equals(ALL) ? all.size() : k.equals(HIDDEN) ? hidden.size() : count(k);
        if (count >= 0) {
            TextView cn = Ui.text(hub, 8.5f, Ui.medium, PlayHub.SOFT);
            cn.setGravity(Gravity.CENTER);
            cn.setText(hub.getString(R.string.live_n_channels, count));
            c.addView(cn, PlayHub.lp(-1, -2, 0, 1, 0, 0));
        }
        final int edge = PlayHub.ringColor(hub);
        final Runnable paint = () -> {
            boolean on = k.equals(country), has = c.hasFocus();
            GradientDrawable d = new GradientDrawable();
            d.setCornerRadius(Ui.dpf(14));
            d.setColor(k.equals(moving) ? Ui.withAlpha(Tint.light(), 0x66) : on ? Tint.a(0x2E) : has ? 0x1FFFFFFF : 0x0DFFFFFF);
            d.setStroke(Ui.dp(has || on ? 2 : 1), has ? edge : on ? Tint.main : 0x1AFFFFFF);
            c.setBackground(d);
        };
        paint.run();
        c.setFocusable(true);
        c.setClickable(true);
        c.setOnClickListener(v -> {
            pick(k, null);
            repaintCards();
            grid.requestFocus();
        });
        c.setOnLongClickListener(v -> {
            countryMenu(k);
            return true;
        });
        // a country is picked with OK, not by passing over it (the owner, 2026-12-21)
        c.setOnFocusChangeListener((v, has) -> paint.run());
        return c;
    }

    // ---- Customize: the countries shown, and the groups inside each ------------------------------

    /**
     * Customize (the owner, 2026-12-21): every country in the order Live TV shows them, its flag, its name and a
     * switch; OK turns it on or off, the arrows at its right move it up or down, holding OK edits its groups.
     */
    private void customize() {
        final android.app.Dialog d = new android.app.Dialog(hub.act, android.R.style.Theme_Translucent_NoTitleBar);
        final LinearLayout box = new LinearLayout(hub);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(22), Ui.dp(18), Ui.dp(22), Ui.dp(14));
        box.setBackground(PlayHub.pill(0xF2141519, 18));
        TextView t = Ui.text(hub, 18, Ui.heavy, PlayHub.INK);
        t.setText(R.string.live_customize);
        box.addView(t);
        TextView sub = Ui.text(hub, 11, Ui.regular, PlayHub.SOFT);
        sub.setText(R.string.live_customize_how);
        box.addView(sub, PlayHub.lp(-1, -2, 0, 2, 0, 10));
        final LinearLayout list = new LinearLayout(hub);
        list.setOrientation(LinearLayout.VERTICAL);
        android.widget.ScrollView sv = new android.widget.ScrollView(hub);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(list);
        box.addView(sv, new LinearLayout.LayoutParams(-1, Ui.dp(380)));
        final Runnable[] fill = {null};
        final String[] focusOn = {null};
        fill[0] = () -> {
            list.removeAllViews();
            final List<String> codes = customOrder();
            final Set<String> hco = set(hub, HID_CO);
            for (int i = 0; i < codes.size(); i++) {
                final String code = codes.get(i);
                final int at = i;
                LinearLayout line = new LinearLayout(hub);
                line.setGravity(Gravity.CENTER_VERTICAL);
                final LinearLayout row = new LinearLayout(hub);
                row.setTag("c:" + code);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(Ui.dp(10), Ui.dp(6), Ui.dp(10), Ui.dp(6));
                ImageView flag = new ImageView(hub);
                flag.setScaleType(ImageView.ScaleType.CENTER_CROP);
                flag.setClipToOutline(true);
                flag.setBackground(PlayHub.pill(0x00000000, 3));
                Countries.Country co = countryOf.get(code);
                if (co == null) co = Countries.byCode(code);
                hub.art.into(flag, co != null ? co.flagUrl() : "", Ui.dp(48));
                row.addView(flag, PlayHub.lp(Ui.dp(28), Ui.dp(19), 0, 0, 12, 0));
                TextView n = Ui.text(hub, 13, Ui.semibold, PlayHub.INK);
                n.setText(countryName(code));
                row.addView(n, new LinearLayout.LayoutParams(0, -2, 1f));
                final boolean on = !hco.contains(code);
                View sw = new View(hub);
                sw.setBackground(WideSettings.switchLook(on));
                row.addView(sw, new LinearLayout.LayoutParams(Ui.dp(38), Ui.dp(22)));
                row.setFocusable(true);
                row.setClickable(true);
                row.setBackground(PlayHub.pill(0x00000000, 10));
                row.setOnFocusChangeListener((v, has) -> v.setBackground(PlayHub.pill(has ? 0x26FFFFFF : 0x00000000, 10)));
                row.setOnClickListener(v -> {
                    Set<String> s2 = set(hub, HID_CO);
                    if (on) s2.add(code);
                    else s2.remove(code);
                    // its folders with it, so the phone and the PC (which hide a country by its folders) do the same
                    // (the owner, 2026-12-21)
                    Set<String> g2 = set(hub, HID_GR);
                    for (String g : folderNames(code)) {
                        if (on) g2.add(g);
                        else g2.remove(g);
                    }
                    Prefs.of(hub).edit().putStringSet(HID_CO, s2).putStringSet(HID_GR, g2).apply();
                    focusOn[0] = "c:" + code;
                    fill[0].run();
                });
                row.setOnLongClickListener(v -> {
                    groupChoices(code, 0);
                    return true;
                });
                line.addView(row, new LinearLayout.LayoutParams(0, -2, 1f));
                for (final int by : new int[]{-1, 1}) {
                    TextView arrow = Ui.text(hub, 13, Ui.bold, PlayHub.SOFT);
                    arrow.setText(by < 0 ? "▲" : "▼");
                    arrow.setGravity(Gravity.CENTER);
                    arrow.setTag((by < 0 ? "u:" : "d:") + code);
                    arrow.setFocusable(true);
                    arrow.setClickable(true);
                    arrow.setBackground(PlayHub.pill(0x14FFFFFF, 14));
                    arrow.setOnFocusChangeListener((v, has) -> v.setBackground(PlayHub.pill(has ? Tint.fill() : 0x14FFFFFF, 14)));
                    arrow.setOnClickListener(v -> {
                        int to = at + by;
                        if (to < 0 || to >= codes.size()) return;
                        List<String> now = new ArrayList<>(codes);
                        now.add(to, now.remove(at));
                        StringBuilder b2 = new StringBuilder();
                        for (String x : now) b2.append(b2.length() > 0 ? "\u0001" : "").append(x);
                        Prefs.of(hub).edit().putString(ORDER, b2.toString()).apply();
                        focusOn[0] = (by < 0 ? "u:" : "d:") + code;
                        fill[0].run();
                    });
                    line.addView(arrow, PlayHub.lp(Ui.dp(30), Ui.dp(28), 6, 0, 0, 0));
                }
                list.addView(line, PlayHub.lp(-1, -2, 0, 0, 0, 3));
            }
            list.post(() -> {
                View f = focusOn[0] == null ? (list.getChildCount() > 0 ? ((ViewGroup) list.getChildAt(0)).getChildAt(0) : null) : list.findViewWithTag(focusOn[0]);
                if (f != null) f.requestFocus();
            });
        };
        fill[0].run();
        FrameLayout outer = new FrameLayout(hub);
        outer.setBackgroundColor(0x99000000);
        outer.addView(box, new FrameLayout.LayoutParams(Ui.dp(520), -2, Gravity.CENTER));
        d.setContentView(outer);
        d.setCancelable(true);
        // closed: Live TV in the new order and choices
        d.setOnDismissListener(x -> {
            HomeFeeds.forget(HomeFeeds.LIVE);
            reload();
        });
        d.show();
    }

    /** The countries in the order Live TV shows them, the hidden ones after them. */
    private List<String> customOrder() {
        List<String> out = new ArrayList<>();
        for (String k : keys) if (tabOf(k) == 0 && !k.startsWith(PROMO) && !k.equals(OTHER)) out.add(k);
        List<String> mine = java.util.Arrays.asList(Prefs.of(hub).getString(ORDER, "").split("\u0001"));
        // the saved order first (a country moved here), then the rest as shown
        List<String> sorted = new ArrayList<>();
        for (String m : mine) if (out.contains(m) || set(hub, HID_CO).contains(m)) if (!sorted.contains(m)) sorted.add(m);
        for (String k : out) if (!sorted.contains(k)) sorted.add(k);
        for (String k : set(hub, HID_CO)) if (!sorted.contains(k)) sorted.add(k);
        return sorted;
    }

    private void countryChoices(final String code) {
        final boolean off = set(hub, HID_CO).contains(code);
        String[] items = {hub.getString(off ? R.string.live_show_country : R.string.live_hide_country_short, countryName(code)), hub.getString(R.string.live_its_groups)};
        TvPicker.show(hub.act, countryName(code), items, 0, w -> {
            if (w == 0) {
                change(HID_CO, code, !off);
                hub.main.postDelayed(this::customize, 300);
            } else groupChoices(code, 0);
        });
    }

    /** A country's folders: those shown, and those hidden that are its. */
    private List<String> folderNames(String code) {
        final List<String> gs = new ArrayList<>();
        Map<String, List<M3u.Channel>> groups = by.get(code);
        if (groups != null) for (String g : groups.keySet()) if (!g.isEmpty()) gs.add(g);
        for (String g : set(hub, HID_GR)) {
            Countries.Country k = Countries.of(g);
            if (k != null && k.code.equals(code) && !gs.contains(g)) gs.add(g);
        }
        return gs;
    }

    private void groupChoices(final String code, int at) {
        final Set<String> hg = set(hub, HID_GR);
        final List<String> gs = new ArrayList<>();
        Map<String, List<M3u.Channel>> groups = by.get(code);
        if (groups != null) for (String g : groups.keySet()) if (!g.isEmpty()) gs.add(g);
        for (String g : hg) {
            Countries.Country k = Countries.of(g);
            if (k != null && k.code.equals(code) && !gs.contains(g)) gs.add(g);
        }
        if (gs.isEmpty()) {
            hub.toast(hub.getString(R.string.live_no_groups));
            return;
        }
        String[] items = new String[gs.size()];
        for (int i = 0; i < items.length; i++) items[i] = (hg.contains(gs.get(i)) ? "✕  " : "✓  ") + Countries.label(gs.get(i));
        TvPicker.show(hub.act, countryName(code), items, Math.min(at, items.length - 1), w -> {
            String g = gs.get(w);
            change(HID_GR, g, !set(hub, HID_GR).contains(g));
            hub.main.postDelayed(() -> groupChoices(code, w), 300);
        });
    }

    private void repaintCards() {
        for (int i = 0; i < cards.getChildCount(); i++) {
            View v = cards.getChildAt(i);
            View.OnFocusChangeListener l = v.getOnFocusChangeListener();
            GradientDrawable d = new GradientDrawable();
            boolean on = country.equals(v.getTag()), has = v.hasFocus();
            d.setCornerRadius(Ui.dpf(14));
            d.setColor(on ? Tint.a(0x2E) : has ? 0x1FFFFFFF : 0x0DFFFFFF);
            d.setStroke(Ui.dp(has || on ? 2 : 1), has ? PlayHub.ringColor(hub) : on ? Tint.main : 0x1AFFFFFF);
            v.setBackground(d);
        }
    }

    /** A card's name: a country's, a category's, Favourites and the rest. */
    private String name(String k) {
        if (k.equals(FAVS)) return hub.getString(R.string.play_favourites);
        if (k.equals(RECENT)) return hub.getString(R.string.live_recent);
        if (k.equals(ALL)) return hub.getString(R.string.play_all);
        if (k.equals(HIDDEN)) return hub.getString(R.string.live_hidden);
        if (k.equals(OTHER)) return hub.getString(R.string.live_other);
        if (k.startsWith(KIND)) return hub.getString(Kinds.name(k.substring(KIND.length())));
        return countryName(k);
    }

    private void favourite(int i) {
        if (i < 0 || i >= shown.size()) return;
        boolean now = M3u.toggleFavourite(hub, shown.get(i).url);
        favs = M3u.favourites(hub);
        HomeFeeds.forget(HomeFeeds.LIVE);
        ((BaseAdapter) grid.getAdapter()).notifyDataSetChanged();
        ((BaseAdapter) side.getAdapter()).notifyDataSetChanged();
        hub.toast(hub.getString(now ? R.string.play_fav_added : R.string.play_fav_removed));
    }

    // ---- hiding: OK held on a channel, a folder or a country ----------------------------------

    static Set<String> set(Context c, String key) {
        return new java.util.HashSet<>(Prefs.of(c).getStringSet(key, new java.util.HashSet<>()));
    }

    private void change(String key, String value, boolean hide) {
        Set<String> s = set(hub, key);
        if (hide) s.add(value);
        else s.remove(value);
        Prefs.of(hub).edit().putStringSet(key, s).apply();
        HomeFeeds.forget(HomeFeeds.LIVE);
        hub.toast(hub.getString(key.equals(PROMOTED) ? (hide ? R.string.live_promoted_done : R.string.live_shown_done)
                : hide ? R.string.live_hidden_done : R.string.live_shown_done));
        reload();
    }

    private void reload() {
        note.setText(R.string.play_loading);
        load();
        hub.main.postDelayed(() -> {
            if (!hub.isDestroyed()) {
                if (shown.isEmpty()) focusSide();
                else grid.requestFocus();
            }
        }, 400);
    }

    private String countryName(String code) {
        if (code.startsWith(PROMO)) return Countries.label(code.substring(PROMO.length()));
        String mine = Shelves.countryName(hub, code);
        if (mine != null) return mine;
        Countries.Country co = countryOf.get(code);
        if (co == null) co = Countries.byCode(code);
        return co != null ? co.name : code.equals(OTHER) ? hub.getString(R.string.live_other) : code;
    }

    private String codeOf(M3u.Channel c) {
        return codeOf(c, promoted);
    }

    /** Where a channel sits in the left column: a folder brought out on its own, else its country, else Other. */
    static String codeOf(M3u.Channel c, Set<String> up) {
        if (!c.group.isEmpty() && up.contains(c.group)) return PROMO + c.group;
        Countries.Country k = Countries.of(c.group.isEmpty() ? c.name : c.group);
        return k != null ? k.code : OTHER;
    }

    private void channelMenu(int i) {
        if (i < 0 || i >= shown.size()) return;
        final M3u.Channel c = shown.get(i);
        final List<String> labels = new ArrayList<>();
        final List<Runnable> acts = new ArrayList<>();
        final String code = codeOf(c);
        if (country.equals(HIDDEN)) {
            if (hidCh.contains(c.url)) {
                labels.add(hub.getString(R.string.live_show_channel));
                acts.add(() -> change(HID_CH, c.url, false));
            }
            if (!c.group.isEmpty() && hidGr.contains(c.group)) {
                labels.add(hub.getString(R.string.live_show_group, Countries.label(c.group)));
                acts.add(() -> change(HID_GR, c.group, false));
            }
            if (hidCo.contains(code)) {
                labels.add(hub.getString(R.string.live_show_country, countryName(code)));
                acts.add(() -> change(HID_CO, code, false));
            }
            labels.add(hub.getString(R.string.live_show_all));
            acts.add(this::showAll);
        } else {
            labels.add(hub.getString(favs.contains(c.url) ? R.string.play_fav_removed : R.string.live_fav));
            final int at = i;
            acts.add(() -> favourite(at));
            labels.add(hub.getString(R.string.live_hide_channel));
            acts.add(() -> change(HID_CH, c.url, true));
            if (!c.group.isEmpty()) {
                labels.add(hub.getString(R.string.live_hide_group, Countries.label(c.group)));
                acts.add(() -> change(HID_GR, c.group, true));
            }
            labels.add(hub.getString(R.string.live_hide_country, countryName(code)));
            acts.add(() -> change(HID_CO, code, true));
            // offered on the game pages of a sport or a competition (owner, 2026-11-28)
            labels.add(hub.getString(R.string.pin_add));
            acts.add(() -> pinMenu(c));
            if (!Pins.of(hub, c.url).isEmpty()) {
                labels.add(hub.getString(R.string.pin_remove_all));
                acts.add(() -> {
                    Pins.clear(hub, c.url);
                    android.widget.Toast.makeText(hub, R.string.pin_removed, android.widget.Toast.LENGTH_SHORT).show();
                });
            }
        }
        menu(c.name, labels, acts);
    }

    /** A sport, then one of its competitions (or the whole sport), for {@code c} to be offered on. */
    private void pinMenu(final M3u.Channel c) {
        final List<String> sports = new ArrayList<>();
        for (Sports.League l : Sports.LEAGUES) if (!sports.contains(l.sport)) sports.add(l.sport);
        final List<String> labels = new ArrayList<>();
        final List<Runnable> acts = new ArrayList<>();
        for (final String sp : sports) {
            labels.add(SportsPage.nameOf(hub, sp));
            acts.add(() -> {
                final List<String> l2 = new ArrayList<>();
                final List<Runnable> a2 = new ArrayList<>();
                l2.add(hub.getString(R.string.pin_whole_sport, SportsPage.nameOf(hub, sp)));
                a2.add(() -> pinned(c, Pins.SPORT + sp, SportsPage.nameOf(hub, sp)));
                for (final Sports.League lg : Sports.LEAGUES) {
                    if (!lg.sport.equals(sp)) continue;
                    l2.add(lg.name);
                    a2.add(() -> pinned(c, Pins.LEAGUE + lg.name, lg.name));
                }
                menu(hub.getString(R.string.pin_add), l2, a2);
            });
        }
        menu(hub.getString(R.string.pin_add), labels, acts);
    }

    private void pinned(M3u.Channel c, String tag, String name) {
        Pins.pin(hub, c, tag);
        android.widget.Toast.makeText(hub, hub.getString(R.string.pin_added, Countries.shown(hub, c.name), name), android.widget.Toast.LENGTH_LONG).show();
    }

    private void countryMenu(final String k) {
        final List<String> labels = new ArrayList<>();
        final List<Runnable> acts = new ArrayList<>();
        if (k.equals(HIDDEN)) {
            labels.add(hub.getString(R.string.live_show_all));
            acts.add(this::showAll);
        } else if (!k.equals(FAVS) && !k.equals(RECENT) && !k.equals(ALL) && !k.startsWith(KIND)) {
            labels.add(hub.getString(R.string.live_move));
            acts.add(() -> startMove(k));
            labels.add(hub.getString(R.string.move_top));
            acts.add(() -> sendSide(k, true));
            labels.add(hub.getString(R.string.move_bottom));
            acts.add(() -> sendSide(k, false));
            // its folders (Other's, say): one brought out to the column on its own
            final Map<String, List<M3u.Channel>> gs = groupsOf(k);
            if (gs != null && !k.startsWith(PROMO) && !gs.isEmpty() && !(gs.size() == 1 && gs.containsKey(""))) {
                labels.add(hub.getString(R.string.live_promote_pick));
                acts.add(() -> {
                    final List<String> names = new ArrayList<>();
                    for (String g : gs.keySet()) if (!g.isEmpty()) names.add(g);
                    String[] shown = new String[names.size()];
                    for (int i = 0; i < shown.length; i++) shown[i] = Countries.label(names.get(i)) + "   ·   " + gs.get(names.get(i)).size();
                    new android.app.AlertDialog.Builder(hub.act, android.R.style.Theme_Material_Dialog_Alert)
                            .setTitle(R.string.live_promote_pick)
                            .setItems(shown, (d, w) -> {
                                country = PROMO + names.get(w);
                                change(PROMOTED, names.get(w), true);
                            })
                            .setNegativeButton(R.string.play_cancel, null)
                            .show();
                });
            }
            if (k.startsWith(PROMO)) {
                labels.add(hub.getString(R.string.live_put_back));
                acts.add(() -> change(PROMOTED, k.substring(PROMO.length()), false));
            }
            labels.add(hub.getString(R.string.live_hide_country, countryName(k)));
            acts.add(() -> change(HID_CO, k, true));
        } else {
            return;
        }
        menu(k.equals(HIDDEN) ? hub.getString(R.string.live_hidden) : countryName(k), labels, acts);
    }

    private void groupMenu(final String g) {
        if (g == null || g.isEmpty()) return;
        List<String> labels = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        // a folder (from Other, say) out to the left column, on its own
        labels.add(hub.getString(R.string.live_promote, Countries.label(g)));
        acts.add(() -> {
            country = PROMO + g;
            change(PROMOTED, g, true);
        });
        labels.add(hub.getString(R.string.live_move));
        acts.add(() -> startChipMove(g));
        labels.add(hub.getString(R.string.move_first));
        acts.add(() -> sendChip(g, true));
        labels.add(hub.getString(R.string.move_last));
        acts.add(() -> sendChip(g, false));
        labels.add(hub.getString(R.string.live_hide_group, Countries.label(g)));
        acts.add(() -> change(HID_GR, g, true));
        menu(Countries.label(g), labels, acts);
    }

    // ---- the column's order: all the way up or down; the folders' order within a country ---------

    private void saveSide() {
        StringBuilder b = new StringBuilder();
        for (String x : keys) if (!x.equals(FAVS) && !x.equals(RECENT) && !x.equals(ALL) && !x.equals(HIDDEN) && !x.startsWith(KIND)) b.append(b.length() > 0 ? "\u0001" : "").append(x);
        Prefs.of(hub).edit().putString(ORDER, b.toString()).apply();
    }

    private void sendSide(String k, boolean top) {
        int first = 0, last = keys.size() - 1;
        while (first < keys.size() && (keys.get(first).equals(FIND) || keys.get(first).equals(FAVS) || keys.get(first).equals(RECENT) || keys.get(first).equals(ALL) || keys.get(first).startsWith(KIND))) first++;
        if (last >= 0 && keys.get(last).equals(HIDDEN)) last--;
        keys.remove(k);
        keys.add(top ? first : Math.min(keys.size(), last), k);
        saveSide();
        // the phone's layout: its cards, in the new order
        if (this.top) {
            // once the menu has given the focus back
            hub.main.postDelayed(() -> cardsAgain(k), 200);
            return;
        }
        ((BaseAdapter) side.getAdapter()).notifyDataSetChanged();
        focusSide();
        side.setSelection(keys.indexOf(k));
    }

    private static final String GROUP_ORDER = "live_group_order";

    /** A country's folders in your order (the list's own for the rest). */
    private List<String> groupOrder(String key, java.util.Collection<String> names) {
        List<String> mine = new ArrayList<>();
        try {
            org.json.JSONArray a = new org.json.JSONObject(Prefs.of(hub).getString(GROUP_ORDER, "{}")).optJSONArray(key);
            for (int i = 0; a != null && i < a.length(); i++) mine.add(a.optString(i));
        } catch (org.json.JSONException ignored) {
        }
        List<String> out = new ArrayList<>();
        for (String x : mine) if (names.contains(x)) out.add(x);
        for (String x : names) if (!out.contains(x)) out.add(x);
        return out;
    }

    private void saveGroupOrder(String key, List<String> order) {
        try {
            org.json.JSONObject o = new org.json.JSONObject(Prefs.of(hub).getString(GROUP_ORDER, "{}"));
            o.put(key, new org.json.JSONArray(order));
            Prefs.of(hub).edit().putString(GROUP_ORDER, o.toString()).apply();
        } catch (org.json.JSONException ignored) {
        }
    }

    private void sendChip(String g, boolean first) {
        Map<String, List<M3u.Channel>> gs = groupsOf(country);
        if (gs == null) return;
        List<String> order = groupOrder(country, gs.keySet());
        order.remove(g);
        order.add(first ? 0 : order.size(), g);
        saveGroupOrder(country, order);
        groups(country);
        View b = groupRow.findViewWithTag(g);
        if (b != null) b.requestFocus();
    }

    /** A folder chip carried along its row: Left / Right, OK (or Back) leaves it. */
    private void startChipMove(final String g) {
        hub.toast(hub.getString(R.string.move_how_side));
        final View start = groupRow.findViewWithTag(g);
        if (start != null) start.requestFocus();
        hub.grab = code -> {
            if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                Map<String, List<M3u.Channel>> gs = groupsOf(country);
                if (gs == null) return true;
                List<String> order = groupOrder(country, gs.keySet());
                int i = order.indexOf(g), j = i + (code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1);
                if (i >= 0 && j >= 0 && j < order.size()) {
                    order.remove(i);
                    order.add(j, g);
                    saveGroupOrder(country, order);
                    groups(country);
                }
                View b = groupRow.findViewWithTag(g);
                if (b != null) {
                    b.requestFocus();
                    b.setBackground(PlayHub.pill(Ui.withAlpha(Tint.light(), 0xCC), 18));
                }
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_BUTTON_A) {
                hub.grab = null;
                groups(country);
                View b = groupRow.findViewWithTag(g);
                if (b != null) b.requestFocus();
                return true;
            }
            return true;
        };
    }

    // ---- moving an entry of the left column, as the apps move ---------------------------------

    private void startMove(final String k) {
        if (top) {
            startCardMove(k);
            return;
        }
        moving = k;
        ((BaseAdapter) side.getAdapter()).notifyDataSetChanged();
        focusSide();
        side.setSelection(keys.indexOf(k));
        hub.toast(hub.getString(R.string.move_how));
        hub.grab = code -> {
            if (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) {
                int i = keys.indexOf(moving), j = i + (code == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1);
                // Favourites and All stay first, Hidden last
                if (j >= 3 && j < keys.size() && !keys.get(j).equals(HIDDEN)) {
                    keys.remove(i);
                    keys.add(j, moving);
                    ((BaseAdapter) side.getAdapter()).notifyDataSetChanged();
                    side.setSelection(j);
                }
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_BACK
                    || code == KeyEvent.KEYCODE_BUTTON_A) {
                StringBuilder b = new StringBuilder();
                for (String x : keys) if (!x.equals(FAVS) && !x.equals(RECENT) && !x.equals(ALL) && !x.equals(HIDDEN)) b.append(b.length() > 0 ? "\u0001" : "").append(x);
                Prefs.of(hub).edit().putString(ORDER, b.toString()).apply();
                int at = keys.indexOf(moving);
                moving = null;
                hub.grab = null;
                ((BaseAdapter) side.getAdapter()).notifyDataSetChanged();
                side.setSelection(at);
                return true;
            }
            // nothing else while moving
            return true;
        };
    }

    /**
     * The phone's layout: a country's card carried along its row, Left / Right, OK or Back leaves it, the order kept
     * and shared (the owner, 2026-12-22: Move did nothing there, the column it moved being hidden).
     */
    private void startCardMove(final String k) {
        // after the menu has closed and given the focus back: the card held stays in place, in focus, and only
        // the cards beside it change places (the owner, 2026-12-22: drawing the row again lost the focus, the
        // row went back to its start and the arrows went on to other cards)
        hub.main.postDelayed(() -> {
            final View v = cards.findViewWithTag(k);
            if (v == null) return;
            moving = k;
            v.requestFocus();
            markMoving(v, true);
            hub.toast(hub.getString(R.string.move_how_side));
            hub.grab = code -> {
                if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    int ci = cards.indexOfChild(v), ni = ci + (code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1);
                    View nb = ni >= 0 && ni < cards.getChildCount() ? cards.getChildAt(ni) : null;
                    Object nk = nb == null ? null : nb.getTag();
                    if (nk instanceof String && !nk.equals(FAVS) && !nk.equals(RECENT) && !nk.equals(ALL) && !nk.equals(HIDDEN)
                            && !nk.equals(FIND) && !((String) nk).startsWith(KIND)) {
                        int i = keys.indexOf(k), j = keys.indexOf(nk);
                        if (i >= 0 && j >= 0) java.util.Collections.swap(keys, i, j);
                        // the neighbour goes to the other side; the card held never leaves the row
                        cards.removeView(nb);
                        cards.addView(nb, ci);
                    }
                    v.requestFocus();
                    v.post(() -> showCard(v));
                    return true;
                }
                if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_BUTTON_A) {
                    saveSide();
                    moving = null;
                    hub.grab = null;
                    markMoving(v, false);
                    v.requestFocus();
                    return true;
                }
                return true;
            };
        }, 200);
    }

    /** A card being moved: ◀ its name ▶, lit; or as it was. */
    private void markMoving(View v, boolean on) {
        View n = v.findViewWithTag(NAME);
        String k = (String) v.getTag();
        if (n instanceof TextView) ((TextView) n).setText(on ? "◀ " + name(k) + " ▶" : name(k));
        View.OnFocusChangeListener l = v.getOnFocusChangeListener();
        if (l != null) l.onFocusChange(v, v.hasFocus());
    }

    /** The row scrolled just enough to show the card. */
    private void showCard(View b) {
        View row = (View) cards.getParent();
        int left = b.getLeft(), right = b.getRight(), pad = Ui.dp(24);
        if (left < row.getScrollX()) row.scrollTo(Math.max(0, left - pad), 0);
        else if (right > row.getScrollX() + row.getWidth()) row.scrollTo(right - row.getWidth() + pad, 0);
    }

    private static final Object NAME = new Object();

    /** A region's picture where a country has its flag: the Americas, the islands, Africa, Asia, the world. */
    static String regionMark(String code) {
        switch (code) {
            case "LAT": return "\uD83C\uDF0E";
            case "CRB": return "\uD83C\uDFDD\uFE0F";
            case "AF": case "EXYU": return "\uD83C\uDF0D";
            case "AR": return "\uD83D\uDD4C";
            case "ASIA": return "\uD83C\uDF0F";
            case "INT": return "\uD83C\uDF10";
            default: return null;
        }
    }

    /**
     * The cards drawn again where the row was, the focus on k's card and the row scrolled only as far as it needs
     * (the owner, 2026-12-22: Move went back to the start of the row and the focus to the card after).
     */
    private void cardsAgain(final String k) {
        final View row = (View) cards.getParent();
        final int x = row.getScrollX();
        buildCards();
        row.scrollTo(x, 0);
        final View b = cards.findViewWithTag(k);
        if (b == null) return;
        b.requestFocus();
        cards.post(() -> {
            row.scrollTo(x, 0);
            b.requestFocus();
            android.graphics.Rect r = new android.graphics.Rect();
            b.getDrawingRect(r);
            cards.offsetDescendantRectToMyCoords(b, r);
            if (r.left < row.getScrollX()) row.scrollTo(Math.max(0, r.left - Ui.dp(24)), 0);
            else if (r.right > row.getScrollX() + row.getWidth()) row.scrollTo(r.right - row.getWidth() + Ui.dp(24), 0);
        });
    }

    static int hiddenCount(Context c) {
        return set(c, HID_CH).size() + set(c, HID_GR).size() + set(c, HID_CO).size();
    }

    static void showAll(Context c) {
        Prefs.of(c).edit().remove(HID_CH).remove(HID_GR).remove(HID_CO).apply();
        HomeFeeds.forget(HomeFeeds.LIVE);
    }

    private void showAll() {
        Prefs.of(hub).edit().remove(HID_CH).remove(HID_GR).remove(HID_CO).apply();
        HomeFeeds.forget(HomeFeeds.LIVE);
        hub.toast(hub.getString(R.string.live_shown_done));
        country = ALL;
        reload();
    }

    private void menu(String title, List<String> labels, final List<Runnable> acts) {
        new android.app.AlertDialog.Builder(hub.act, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(title)
                .setItems(labels.toArray(new String[0]), (d, w) -> acts.get(w).run())
                .setNegativeButton(R.string.play_cancel, null)
                .show();
    }

    /** A country (or favourites, or everything) and one of its groups (null: all of them). */
    private void pick(String key, String g) {
        boolean newCountry = !key.equals(country) || groupRow.getChildCount() == 0;
        country = key;
        group = g;
        List<M3u.Channel> out = new ArrayList<>();
        if (key.equals(HIDDEN)) {
            out = hidden;
        } else if (key.equals(FAVS)) {
            for (M3u.Channel c : all) if (favs.contains(c.url)) out.add(c);
        } else if (key.equals(RECENT)) {
            Map<String, M3u.Channel> byUrl = new java.util.HashMap<>();
            for (M3u.Channel c : all) byUrl.put(c.url, c);
            for (String u : M3u.recent(hub)) if (byUrl.containsKey(u)) out.add(byUrl.get(u));
        } else if (key.equals(ALL)) {
            out = g == null ? all : new ArrayList<>();
        } else {
            Map<String, List<M3u.Channel>> groups = groupsOf(key);
            if (groups != null) {
                if (g != null && groups.containsKey(g)) out.addAll(groups.get(g));
                else for (String gg : key.startsWith(KIND) ? new ArrayList<>(groups.keySet()) : groupOrder(key, groups.keySet())) out.addAll(groups.get(gg));
            }
        }
        shown = key.equals(HIDDEN) ? out : grouped(out);
        grid.setAdapter(new Channels());
        if (newCountry) groups(key);
        else styleGroups();
    }

    private void groups(String key) {
        groupRow.removeAllViews();
        Map<String, List<M3u.Channel>> groups = key.equals(FAVS) || key.equals(RECENT) || key.equals(ALL) || key.equals(HIDDEN) ? null : groupsOf(key);
        if (groups == null || groups.isEmpty() || groups.size() < 2 && !key.equals(OTHER)) return;
        groupRow.addView(chip(hub.getString(R.string.play_all), null));
        if (key.startsWith(KIND)) {
            // a category: its countries as the chips, the most channels first
            List<String> cs = new ArrayList<>(groups.keySet());
            Collections.sort(cs, (a, b) -> groups.get(b).size() - groups.get(a).size());
            for (String code : cs) groupRow.addView(chip((code.equals(OTHER) ? "🌐" : countryName(code)) + "  " + groups.get(code).size(), code));
        } else {
            for (String g : groupOrder(key, groups.keySet())) groupRow.addView(chip(g.isEmpty() ? "—" : Countries.label(g) + "  " + groups.get(g).size(), g));
        }
        styleGroups();
    }

    private TextView chip(String text, final String g) {
        // as the computer's in the top layout: smaller, the names as words (France Hd, not FRANCE HD)
        TextView b = hub.button(top ? nice(text) : text, false, () -> pick(country, g));
        b.setTextSize(top ? 10f : 11.5f);
        b.setPadding(Ui.dp(top ? 10 : 13), Ui.dp(top ? 4 : 6), Ui.dp(top ? 10 : 13), Ui.dp(top ? 4 : 6));
        b.setTag(g == null ? ALL : g);
        b.setOnLongClickListener(v -> {
            groupMenu(g);
            return true;
        });
        ((LinearLayout.LayoutParams) b.getLayoutParams()).rightMargin = Ui.dp(8);
        return b;
    }

    private static String nice(String s) {
        StringBuilder b = new StringBuilder();
        for (String w : s.split(" ")) {
            if (b.length() > 0) b.append(' ');
            b.append(w.length() <= 1 ? w : w.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + w.substring(1).toLowerCase(java.util.Locale.ROOT));
        }
        return b.toString();
    }

    private void styleGroups() {
        for (int i = 0; i < groupRow.getChildCount(); i++) {
            final TextView b = (TextView) groupRow.getChildAt(i);
            final boolean on = (group == null ? ALL : group).equals(b.getTag());
            // the phone's pills: the one picked orange, the rest dark with a line round
            final GradientDrawable rest = new GradientDrawable();
            rest.setCornerRadius(Ui.dpf(18));
            rest.setColor(on ? Tint.fill() : 0x0FFFFFFF);
            if (!on) rest.setStroke(Ui.dp(1), 0x33FFFFFF);
            b.setBackground(rest);
            b.setTextColor(0xFFFFFFFF);
            b.setOnFocusChangeListener((v, has) -> {
                if (has) {
                    GradientDrawable f = new GradientDrawable();
                    f.setCornerRadius(Ui.dpf(18));
                    f.setColor(on ? Tint.fill() : 0x33FFFFFF);
                    f.setStroke(Ui.dp(2), 0xFFFFFFFF);
                    b.setBackground(f);
                } else b.setBackground(rest);
            });
        }
    }

    // ---- the left column ----------------------------------------------------------------------

    private final class Side extends BaseAdapter {
        @Override
        public int getCount() {
            return keys.size();
        }

        @Override
        public Object getItem(int i) {
            return keys.get(i);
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
                row = new LinearLayout(hub);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(Ui.dp(10), Ui.dp(6), Ui.dp(10), Ui.dp(6));
                ImageView flag = new ImageView(hub);
                flag.setScaleType(ImageView.ScaleType.CENTER_CROP);
                flag.setClipToOutline(true);
                flag.setBackground(PlayHub.pill(0x00000000, 4));
                row.addView(flag, PlayHub.lp(Ui.dp(30), Ui.dp(20), 0, 0, 12, 0));
                TextView n = Ui.text(hub, 12, Ui.semibold, PlayHub.INK);
                n.setSingleLine(true);
                n.setEllipsize(TextUtils.TruncateAt.END);
                row.addView(n, new LinearLayout.LayoutParams(0, -2, 1f));
                TextView c = Ui.text(hub, 10, Ui.semibold, PlayHub.SOFT);
                c.setPadding(Ui.dp(7), Ui.dp(1), Ui.dp(7), Ui.dp(1));
                row.addView(c);
            }
            String k = keys.get(i);
            ImageView flag = (ImageView) row.getChildAt(0);
            TextView n = (TextView) row.getChildAt(1), c = (TextView) row.getChildAt(2);
            int count;
            if (k.equals(FIND)) {
                n.setText("⌕  " + hub.getString(R.string.live_find_channels));
                count = -1;
                hub.art.into(flag, "", 0);
            } else if (k.equals(FAVS)) {
                n.setText("★  " + hub.getString(R.string.play_favourites));
                int f = 0;
                for (M3u.Channel ch : all) if (favs.contains(ch.url)) f++;
                count = f;
                hub.art.into(flag, "", 0);
            } else if (k.equals(RECENT)) {
                n.setText("⟲  " + hub.getString(R.string.live_recent));
                int f = 0;
                java.util.Set<String> have = new java.util.HashSet<>();
                for (M3u.Channel ch : all) have.add(ch.url);
                for (String u : M3u.recent(hub)) if (have.contains(u)) f++;
                count = f;
                hub.art.into(flag, "", 0);
            } else if (k.equals(ALL)) {
                n.setText(hub.getString(R.string.play_all));
                count = all.size();
                hub.art.into(flag, "", 0);
            } else if (k.equals(SETTINGS)) {
                n.setText("⚙  " + hub.getString(R.string.menu_settings));
                count = -1;
                hub.art.into(flag, "", 0);
            } else if (k.startsWith(KIND)) {
                n.setText(Kinds.icon(k.substring(KIND.length())) + "  " + hub.getString(Kinds.name(k.substring(KIND.length()))));
                count = count(k);
                hub.art.into(flag, "", 0);
            } else if (k.startsWith(PROMO)) {
                n.setText("▸  " + countryName(k));
                count = count(k);
                hub.art.into(flag, "", 0);
            } else if (k.equals(HIDDEN)) {
                n.setText("⊘  " + hub.getString(R.string.live_hidden));
                count = hidden.size();
                hub.art.into(flag, "", 0);
            } else if (k.equals(OTHER)) {
                n.setText(R.string.live_other);
                count = count(k);
                hub.art.into(flag, "", 0);
            } else {
                Countries.Country co = countryOf.get(k);
                n.setText(co != null ? co.name : k);
                count = count(k);
                hub.art.into(flag, co != null ? co.flagUrl() : "", Ui.dp(32));
            }
            boolean on = k.equals(country);
            n.setTypeface(on ? Ui.bold : Ui.semibold);
            c.setText(k.equals(moving) ? "▲▼" : (count < 0 ? "" : String.valueOf(count)));
            c.setBackground(count < 0 ? null : PlayHub.pill(on ? Tint.a(0x40) : 0x14FFFFFF, 8));
            c.setTextColor(on ? Tint.main : PlayHub.SOFT);
            flag.setVisibility(flag.getDrawable() == null && !(countryOf.containsKey(k)) ? View.GONE : View.VISIBLE);
            // a card each, as the phone's countries; the one picked lit orange
            GradientDrawable card = new GradientDrawable();
            card.setCornerRadius(Ui.dpf(12));
            card.setColor(k.equals(moving) ? Ui.withAlpha(Tint.light(), 0x66) : on ? Tint.a(0x26) : 0x0DFFFFFF);
            card.setStroke(Ui.dp(1), on ? Tint.main : 0x1AFFFFFF);
            row.setBackground(card);
            return row;
        }
    }

    // ---- the channels -------------------------------------------------------------------------

    /** One channel as a line of the list: number, logo (its flag on the corner), name and what's on, quality, until when. */
    private View line(int i, View convert) {
        LinearLayout row;
        if (convert instanceof LinearLayout && "line".equals(convert.getTag())) {
            row = (LinearLayout) convert;
        } else {
            row = new LinearLayout(hub);
            row.setTag("line");
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(6), Ui.dp(4), Ui.dp(12), Ui.dp(4));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0x0AFFFFFF);
            bg.setCornerRadius(Ui.dpf(12));
            row.setBackground(bg);
            TextView num = Ui.text(hub, 11, Ui.medium, PlayHub.FAINT);
            num.setGravity(Gravity.END);
            row.addView(num, new LinearLayout.LayoutParams(Ui.dp(34), -2));
            FrameLayout pic = new FrameLayout(hub);
            ImageView logo = new ImageView(hub);
            logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
            // the phone's logo box: wide, dark, the logo inside it
            GradientDrawable lb = new GradientDrawable();
            lb.setColor(0xFF181B22);
            lb.setCornerRadius(Ui.dpf(8));
            logo.setBackground(lb);
            logo.setPadding(Ui.dp(5), Ui.dp(5), Ui.dp(5), Ui.dp(5));
            pic.addView(logo, new FrameLayout.LayoutParams(Ui.dp(56), Ui.dp(34)));
            TextView letter = Ui.text(hub, 14, Ui.bold, PlayHub.SOFT);
            letter.setGravity(Gravity.CENTER);
            pic.addView(letter, new FrameLayout.LayoutParams(Ui.dp(56), Ui.dp(34)));
            ImageView flag = new ImageView(hub);
            flag.setScaleType(ImageView.ScaleType.CENTER_CROP);
            pic.addView(flag, new FrameLayout.LayoutParams(Ui.dp(18), Ui.dp(12), Gravity.BOTTOM | Gravity.END));
            LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(Ui.dp(58), Ui.dp(36));
            pl.leftMargin = Ui.dp(4);
            row.addView(pic, pl);
            LinearLayout mid = new LinearLayout(hub);
            mid.setOrientation(LinearLayout.VERTICAL);
            TextView name = Ui.text(hub, 12.5f, Ui.bold, PlayHub.INK);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            mid.addView(name);
            TextView on = Ui.text(hub, 10.5f, Ui.regular, 0x8AFFFFFF);
            on.setSingleLine(true);
            on.setEllipsize(TextUtils.TruncateAt.END);
            mid.addView(on, PlayHub.lp(-1, -2, 0, 2, 0, 0));
            LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(0, -2, 1f);
            ml.leftMargin = Ui.dp(12);
            row.addView(mid, ml);
            // its quality in orange, as the phone writes the copies
            TextView q = Ui.text(hub, 10, Ui.heavy, Tint.main);
            q.setPadding(Ui.dp(4), Ui.dp(2), Ui.dp(4), Ui.dp(2));
            row.addView(q, PlayHub.lp(-2, -2, 10, 0, 0, 0));
            LinearLayout when = new LinearLayout(hub);
            when.setOrientation(LinearLayout.VERTICAL);
            TextView until = Ui.text(hub, 10.5f, Ui.medium, 0xB3FFFFFF);
            until.setGravity(Gravity.END);
            when.addView(until);
            android.widget.ProgressBar bar = new android.widget.ProgressBar(hub, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(1000);
            bar.setProgressDrawable(barDrawable());
            when.addView(bar, PlayHub.lp(-1, Ui.dp(3), 0, 4, 0, 0));
            row.addView(when, PlayHub.lp(Ui.dp(78), -2, 12, 0, 0, 0));
        }
        M3u.Channel c = shown.get(i);
        TextView num = (TextView) row.getChildAt(0);
        num.setText(c.number > 0 ? String.valueOf(c.number) : "");
        num.setVisibility(c.number > 0 ? View.VISIBLE : View.GONE);
        FrameLayout pic = (FrameLayout) row.getChildAt(1);
        ImageView logo = (ImageView) pic.getChildAt(0);
        TextView letter = (TextView) pic.getChildAt(1);
        ImageView flag = (ImageView) pic.getChildAt(2);
        String plain = label(c);
        hub.art.into(logo, c.logo, Ui.dp(92));
        letter.setText(c.logo.isEmpty() && !plain.isEmpty() ? plain.substring(0, 1).toUpperCase(java.util.Locale.ROOT) : "");
        Countries.Country co = countryOf.get(codeOf(c));
        String f = co != null ? co.flagUrl() : "";
        flag.setVisibility(f.isEmpty() ? View.GONE : View.VISIBLE);
        hub.art.into(flag, f, Ui.dp(36));
        LinearLayout mid = (LinearLayout) row.getChildAt(2);
        ((TextView) mid.getChildAt(0)).setText((favs.contains(c.url) ? "★ " : "") + plain);
        Guide.Show[] now = Guide.now(c);
        ((TextView) mid.getChildAt(1)).setText(now != null ? now[0].title : Countries.label(c.group));
        TextView q = (TextView) row.getChildAt(3);
        String qual = Countries.quality(c.name);
        q.setText(qual);
        q.setVisibility(qual.isEmpty() ? View.GONE : View.VISIBLE);
        LinearLayout when = (LinearLayout) row.getChildAt(4);
        android.widget.ProgressBar bar = (android.widget.ProgressBar) when.getChildAt(1);
        if (now != null && now[0].stop > now[0].start) {
            long t = System.currentTimeMillis();
            ((TextView) when.getChildAt(0)).setText(hub.getString(R.string.live_until, android.text.format.DateFormat.getTimeFormat(hub).format(new java.util.Date(now[0].stop))));
            bar.setProgress((int) Math.max(0, Math.min(1000, (t - now[0].start) * 1000 / (now[0].stop - now[0].start))));
            when.setVisibility(View.VISIBLE);
        } else {
            // nothing to show: its room given to the name (names were cut short: "BEIN NE…")
            when.setVisibility(View.GONE);
        }
        return row;
    }

    private static android.graphics.drawable.Drawable barDrawable() {
        GradientDrawable track = new GradientDrawable();
        track.setColor(0x33FFFFFF);
        track.setCornerRadius(Ui.dpf(2));
        GradientDrawable fill = new GradientDrawable();
        fill.setColor(0xFFFFFFFF);
        fill.setCornerRadius(Ui.dpf(2));
        android.graphics.drawable.LayerDrawable l = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                track, new android.graphics.drawable.ClipDrawable(fill, Gravity.START, android.graphics.drawable.ClipDrawable.HORIZONTAL)});
        l.setId(0, android.R.id.background);
        l.setId(1, android.R.id.progress);
        return l;
    }

    static final String VIEW = "live_view";
    private boolean listMode;
    private Peek peek;
    /** OK previews at the right first (on), or goes straight to full screen. */
    static final String PREVIEW_FIRST = "live_preview_first";
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener viewChanged = new android.content.SharedPreferences.OnSharedPreferenceChangeListener() {
        @Override
        public void onSharedPreferenceChanged(android.content.SharedPreferences p, String key) {
            if (!VIEW.equals(key) || grid == null) return;
            listMode = isList(hub);
            grid.setNumColumns(listMode ? 1 : 3);
            grid.setVerticalSpacing(Ui.dp(listMode ? 6 : 14));
            android.widget.ListAdapter a = grid.getAdapter();
            grid.setAdapter(null);
            grid.setAdapter(a);
        }
    };

    static boolean isList(Context c) {
        // once: the list, as the phone's, even where squares had been chosen (the owner, 2026-12-21: no difference seen)
        android.content.SharedPreferences p = Prefs.of(c);
        if (!p.getBoolean("live_view_list_once", false)) p.edit().putBoolean("live_view_list_once", true).putString(VIEW, "list").apply();
        // a list unless squares were chosen, as the phone (the owner, 2026-12-21)
        return !"grid".equals(Prefs.of(c).getString(VIEW, "list"));
    }

    private final class Channels extends BaseAdapter {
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
            if (listMode) return line(i, convert);
            LinearLayout card;
            if (convert instanceof LinearLayout) {
                card = (LinearLayout) convert;
            } else {
                card = new LinearLayout(hub);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setPadding(Ui.dp(10), Ui.dp(10), Ui.dp(10), Ui.dp(10));
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(0xFF181B22);
                bg.setCornerRadius(Ui.dpf(12));
                card.setBackground(bg);
                FrameLayout box = new FrameLayout(hub);
                ImageView logo = new ImageView(hub);
                logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
                box.addView(logo, new FrameLayout.LayoutParams(-1, -1));
                TextView big = Ui.text(hub, 14, Ui.heavy, PlayHub.SOFT);
                big.setGravity(Gravity.CENTER);
                big.setSingleLine(false);
                big.setMaxLines(2);
                box.addView(big, new FrameLayout.LayoutParams(-1, -1));
                // the country's flag in the corner, when the channels shown aren't one country's
                ImageView flag = new ImageView(hub);
                flag.setScaleType(ImageView.ScaleType.CENTER_CROP);
                FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams(Ui.dp(20), Ui.dp(14), Gravity.TOP | Gravity.END);
                box.addView(flag, fl);
                card.addView(box, new LinearLayout.LayoutParams(-1, Ui.dp(58)));
                TextView name = Ui.text(hub, 12, Ui.semibold, PlayHub.INK);
                name.setEllipsize(TextUtils.TruncateAt.END);
                card.addView(name, PlayHub.lp(-1, -2, 0, 8, 0, 0));
                TextView on = Ui.text(hub, 10.5f, Ui.regular, PlayHub.FAINT);
                on.setEllipsize(TextUtils.TruncateAt.END);
                card.addView(on, PlayHub.lp(-1, -2, 0, 3, 0, 0));
            }
            M3u.Channel c = shown.get(i);
            FrameLayout box = (FrameLayout) card.getChildAt(0);
            ImageView logo = (ImageView) box.getChildAt(0);
            TextView big = (TextView) box.getChildAt(1);
            hub.art.into(logo, c.logo, Ui.dp(120));
            ImageView flag = (ImageView) box.getChildAt(2);
            boolean mixed = !countryOf.containsKey(country) && !country.startsWith(PROMO) && !country.equals(OTHER);
            Countries.Country co = mixed ? countryOf.get(codeOf(c)) : null;
            String f = co != null ? co.flagUrl() : "";
            flag.setVisibility(f.isEmpty() ? View.GONE : View.VISIBLE);
            hub.art.into(flag, f, Ui.dp(40));
            String plain = label(c);
            big.setText(c.logo.isEmpty() ? plain : "");
            ((TextView) card.getChildAt(1)).setText((favs.contains(c.url) ? "★ " : "") + plain);
            Guide.Show[] now = Guide.now(c);
            ((TextView) card.getChildAt(2)).setText(now != null ? now[0].title : Countries.label(c.group));
            return card;
        }
    }
}
