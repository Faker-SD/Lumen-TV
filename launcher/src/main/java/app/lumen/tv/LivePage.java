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
    private static final String FAVS = "\u0000fav", ALL = "\u0000all", OTHER = "\u0000other";
    private final PlayHub hub;
    private final LinearLayout root, groupRow;
    private final ListView side;
    private final GridView grid;
    private final TextView note;
    private List<M3u.Channel> all = new ArrayList<>();
    /** Countries by code (OTHER for none), each with its groups and their channels, in the list's order. */
    private final Map<String, Map<String, List<M3u.Channel>>> by = new LinkedHashMap<>();
    private final Map<String, Countries.Country> countryOf = new HashMap<>();
    private final List<String> keys = new ArrayList<>();
    private Set<String> favs;
    private String country = ALL, group;
    private List<M3u.Channel> shown = new ArrayList<>();

    LivePage(PlayHub hub) {
        this.hub = hub;
        root = new LinearLayout(hub);
        side = list();
        side.setBackgroundColor(0x33000000);
        root.addView(side, new LinearLayout.LayoutParams(Ui.dp(230), -1));
        LinearLayout right = new LinearLayout(hub);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setPadding(Ui.dp(28), Ui.dp(16), Ui.dp(28), 0);
        root.addView(right, new LinearLayout.LayoutParams(0, -1, 1f));
        LinearLayout head = new LinearLayout(hub);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = Ui.text(hub, 24, Ui.heavy, PlayHub.INK);
        t.setText(R.string.play_live);
        head.addView(t);
        note = Ui.text(hub, 12, Ui.regular, PlayHub.FAINT);
        note.setText(R.string.play_loading);
        head.addView(note, PlayHub.lp(-2, -2, 16, 0, 0, 0));
        right.addView(head, PlayHub.lp(-1, -2, 0, 0, 0, 10));
        HorizontalScrollView hs = new HorizontalScrollView(hub);
        hs.setHorizontalScrollBarEnabled(false);
        groupRow = new LinearLayout(hub);
        groupRow.setPadding(0, Ui.dp(3), Ui.dp(40), Ui.dp(3));
        hs.addView(groupRow);
        right.addView(hs, PlayHub.lp(-1, -2, 0, 0, 0, 10));
        grid = new GridView(hub);
        grid.setNumColumns(4);
        grid.setHorizontalSpacing(Ui.dp(14));
        grid.setVerticalSpacing(Ui.dp(14));
        grid.setSelector(PlayHub.pill(Color.TRANSPARENT, 12));
        grid.setDrawSelectorOnTop(true);
        grid.setClipToPadding(false);
        grid.setPadding(Ui.dp(4), Ui.dp(6), Ui.dp(4), Ui.dp(40));
        grid.setVerticalScrollBarEnabled(false);
        grid.setSelector(ring());
        right.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1f));
        load();
    }

    View view() {
        return root;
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
        lv.setSelector(PlayHub.pill(0x40FFFFFF, 12));
        lv.setPadding(Ui.dp(10), Ui.dp(14), Ui.dp(10), Ui.dp(30));
        lv.setClipToPadding(false);
        return lv;
    }

    private void load() {
        final Context app = hub.getApplicationContext();
        hub.net.execute(() -> {
            List<M3u.Channel> got = new ArrayList<>();
            for (M3u.Playlist p : M3u.lists(app)) for (M3u.Channel c : M3u.channels(app, p)) if (!Countries.divider(c.name)) got.add(c);
            // the countries and their groups, read once
            Map<String, Map<String, List<M3u.Channel>>> map = new LinkedHashMap<>();
            Map<String, Countries.Country> cs = new HashMap<>();
            for (M3u.Channel c : got) {
                Countries.Country k = Countries.of(c.group.isEmpty() ? c.name : c.group);
                String code = k != null ? k.code : OTHER;
                if (k != null) cs.put(code, k);
                Map<String, List<M3u.Channel>> groups = map.get(code);
                if (groups == null) map.put(code, groups = new LinkedHashMap<>());
                String g = c.group.isEmpty() ? "" : c.group;
                List<M3u.Channel> l = groups.get(g);
                if (l == null) groups.put(g, l = new ArrayList<>());
                l.add(c);
            }
            final Set<String> f = M3u.favourites(app);
            hub.main.post(() -> {
                if (hub.isDestroyed()) return;
                all = got;
                favs = f;
                by.clear();
                by.putAll(map);
                countryOf.clear();
                countryOf.putAll(cs);
                if (all.isEmpty()) {
                    note.setText(R.string.play_no_lists);
                    shown = new ArrayList<>();
                    grid.setAdapter(new Channels());
                    hub.toast(hub.getString(R.string.play_no_lists_body));
                    return;
                }
                note.setText(hub.getString(R.string.play_n_channels, all.size()));
                buildSide();
                pick(ALL, null);
                // inside home, focus stays on home's tab until Down
                if (hub.mayTakeFocus()) side.requestFocus();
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

    private int count(String code) {
        int n = 0;
        Map<String, List<M3u.Channel>> g = by.get(code);
        if (g != null) for (List<M3u.Channel> l : g.values()) n += l.size();
        return n;
    }

    private void buildSide() {
        keys.clear();
        keys.add(FAVS);
        keys.add(ALL);
        List<String> codes = new ArrayList<>(by.keySet());
        codes.remove(OTHER);
        // the countries with the most channels first, as the list's own order would be arbitrary
        Collections.sort(codes, (a, b) -> count(b) - count(a));
        keys.addAll(codes);
        if (by.containsKey(OTHER)) keys.add(OTHER);
        side.setAdapter(new Side());
        side.setOnItemClickListener((p, v, i, id) -> {
            pick(keys.get(i), null);
            grid.requestFocus();
        });
        side.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int i, long id) {
                final String k = keys.get(i);
                hub.main.removeCallbacks(later);
                later = () -> pick(k, null);
                hub.main.postDelayed(later, 250);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        grid.setOnItemClickListener((p, v, i, id) -> PlayHub.play(hub.act, PlayHub.channelItems(hub.getApplicationContext(), shown), i));
        grid.setOnItemLongClickListener((p, v, i, id) -> {
            favourite(i);
            return true;
        });
        grid.setOnKeyListener((v, code, e) -> {
            if (code == KeyEvent.KEYCODE_MENU && e.getAction() == KeyEvent.ACTION_UP) {
                favourite(grid.getSelectedItemPosition());
                return true;
            }
            return false;
        });
    }

    private Runnable later = () -> { };

    private void favourite(int i) {
        if (i < 0 || i >= shown.size()) return;
        boolean now = M3u.toggleFavourite(hub, shown.get(i).url);
        favs = M3u.favourites(hub);
        HomeFeeds.forget(HomeFeeds.LIVE);
        ((BaseAdapter) grid.getAdapter()).notifyDataSetChanged();
        ((BaseAdapter) side.getAdapter()).notifyDataSetChanged();
        hub.toast(hub.getString(now ? R.string.play_fav_added : R.string.play_fav_removed));
    }

    /** A country (or favourites, or everything) and one of its groups (null: all of them). */
    private void pick(String key, String g) {
        boolean newCountry = !key.equals(country) || groupRow.getChildCount() == 0;
        country = key;
        group = g;
        List<M3u.Channel> out = new ArrayList<>();
        if (key.equals(FAVS)) {
            for (M3u.Channel c : all) if (favs.contains(c.url)) out.add(c);
        } else if (key.equals(ALL)) {
            out = g == null ? all : new ArrayList<>();
        } else {
            Map<String, List<M3u.Channel>> groups = by.get(key);
            if (groups != null) {
                if (g != null && groups.containsKey(g)) out.addAll(groups.get(g));
                else for (List<M3u.Channel> l : groups.values()) out.addAll(l);
            }
        }
        shown = out;
        grid.setAdapter(new Channels());
        if (newCountry) groups(key);
        else styleGroups();
    }

    private void groups(String key) {
        groupRow.removeAllViews();
        Map<String, List<M3u.Channel>> groups = key.equals(FAVS) || key.equals(ALL) ? null : by.get(key);
        if (groups == null || groups.size() < 2) return;
        groupRow.addView(chip(hub.getString(R.string.play_all), null));
        for (String g : groups.keySet()) groupRow.addView(chip(g.isEmpty() ? "—" : Countries.label(g) + "  " + groups.get(g).size(), g));
        styleGroups();
    }

    private TextView chip(String text, final String g) {
        TextView b = hub.button(text, false, () -> pick(country, g));
        b.setTextSize(12);
        b.setPadding(Ui.dp(14), Ui.dp(7), Ui.dp(14), Ui.dp(7));
        b.setTag(g == null ? ALL : g);
        ((LinearLayout.LayoutParams) b.getLayoutParams()).rightMargin = Ui.dp(8);
        return b;
    }

    private void styleGroups() {
        for (int i = 0; i < groupRow.getChildCount(); i++) {
            final TextView b = (TextView) groupRow.getChildAt(i);
            final boolean on = (group == null ? ALL : group).equals(b.getTag());
            final int rest = on ? 0x4DFFFFFF : 0x1AFFFFFF;
            b.setBackground(PlayHub.pill(rest, 18));
            b.setOnFocusChangeListener((v, has) -> {
                b.setBackground(PlayHub.pill(has ? Ui.RING_TOP : rest, 18));
                b.setTextColor(has ? 0xFF111111 : PlayHub.INK);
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
                row.setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(12), Ui.dp(10));
                ImageView flag = new ImageView(hub);
                flag.setScaleType(ImageView.ScaleType.FIT_CENTER);
                row.addView(flag, PlayHub.lp(Ui.dp(26), Ui.dp(18), 0, 0, 12, 0));
                TextView n = Ui.text(hub, 13.5f, Ui.semibold, PlayHub.INK);
                n.setEllipsize(TextUtils.TruncateAt.END);
                row.addView(n, new LinearLayout.LayoutParams(0, -2, 1f));
                TextView c = Ui.text(hub, 11, Ui.medium, PlayHub.FAINT);
                row.addView(c);
            }
            String k = keys.get(i);
            ImageView flag = (ImageView) row.getChildAt(0);
            TextView n = (TextView) row.getChildAt(1), c = (TextView) row.getChildAt(2);
            int count;
            if (k.equals(FAVS)) {
                n.setText("★  " + hub.getString(R.string.play_favourites));
                int f = 0;
                for (M3u.Channel ch : all) if (favs.contains(ch.url)) f++;
                count = f;
                hub.art.into(flag, "", 0);
            } else if (k.equals(ALL)) {
                n.setText(hub.getString(R.string.play_all));
                count = all.size();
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
            n.setTypeface(k.equals(country) ? Ui.bold : Ui.semibold);
            c.setText(String.valueOf(count));
            return row;
        }
    }

    // ---- the channels -------------------------------------------------------------------------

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
            LinearLayout card;
            if (convert instanceof LinearLayout) {
                card = (LinearLayout) convert;
            } else {
                card = new LinearLayout(hub);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setPadding(Ui.dp(10), Ui.dp(10), Ui.dp(10), Ui.dp(10));
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(0xFF1C2030);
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
            big.setText(c.logo.isEmpty() ? c.name : "");
            ((TextView) card.getChildAt(1)).setText((favs.contains(c.url) ? "★ " : "") + c.name);
            Guide.Show[] now = Guide.now(c);
            ((TextView) card.getChildAt(2)).setText(now != null ? now[0].title : Countries.label(c.group));
            return card;
        }
    }
}
