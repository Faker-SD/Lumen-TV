package app.lumen.tv;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Live TV's clean-up (the button beside the magnifier): every country, its folders and their
 * channels, each shown or hidden with OK on its switch; OK on the name goes one level in. What's
 * hidden here is what OK held hides, and Live TV reads it again on the way back.
 */
final class CleanPage {
    private final PlayHub hub;
    private final Map<String, Map<String, List<M3u.Channel>>> tree = new LinkedHashMap<>();
    private final Map<String, Countries.Country> countries = new LinkedHashMap<>();

    CleanPage(PlayHub hub) {
        this.hub = hub;
    }

    /** The countries, read off the main thread. */
    View view() {
        ScrollView sv = hub.scroller();
        final LinearLayout col = hub.column(sv);
        head(col, hub.getString(R.string.clean_title), hub.getString(R.string.clean_hint));
        final TextView wait = Ui.text(hub, 13, Ui.regular, PlayHub.SOFT);
        wait.setText(R.string.play_loading);
        col.addView(wait);
        final Context app = hub.getApplicationContext();
        hub.net.execute(() -> {
            Set<String> up = LivePage.set(app, LivePage.PROMOTED);
            Map<String, Map<String, List<M3u.Channel>>> t = new LinkedHashMap<>();
            Map<String, Countries.Country> cs = new LinkedHashMap<>();
            for (M3u.Playlist p : M3u.lists(app)) {
                for (M3u.Channel c : M3u.channels(app, p)) {
                    if (Countries.divider(c.name)) continue;
                    String code = LivePage.codeOf(c, up);
                    if (!cs.containsKey(code)) cs.put(code, Countries.of(c.group.isEmpty() ? c.name : c.group));
                    Map<String, List<M3u.Channel>> g = t.get(code);
                    if (g == null) t.put(code, g = new LinkedHashMap<>());
                    List<M3u.Channel> l = g.get(c.group);
                    if (l == null) g.put(c.group, l = new ArrayList<>());
                    l.add(c);
                }
            }
            List<String> codes = new ArrayList<>(t.keySet());
            final Map<String, Map<String, List<M3u.Channel>>> tt = t;
            java.util.Collections.sort(codes, (a, b) -> size(tt.get(b)) - size(tt.get(a)));
            hub.main.post(() -> {
                if (hub.isDestroyed()) return;
                col.removeView(wait);
                for (String code : codes) {
                    tree.put(code, tt.get(code));
                    countries.put(code, cs.get(code));
                    final String k = code;
                    Countries.Country co = cs.get(code);
                    col.addView(row(name(code), size(tt.get(code)), co != null ? co.flagUrl() : "", LivePage.HID_CO, code, () -> hub.push(groups(k))));
                }
                View f = PlayHub.firstFocusable(col);
                if (f != null) f.requestFocus();
            });
        });
        return sv;
    }

    private View groups(final String code) {
        ScrollView sv = hub.scroller();
        LinearLayout col = hub.column(sv);
        head(col, name(code), hub.getString(R.string.clean_hint));
        for (final Map.Entry<String, List<M3u.Channel>> e : tree.get(code).entrySet()) {
            String g = e.getKey();
            if (g.isEmpty()) {
                // channels without a folder: listed one by one here
                for (M3u.Channel c : e.getValue()) col.addView(row(Countries.shown(hub, c.name), -1, c.logo, LivePage.HID_CH, c.url, null));
                continue;
            }
            col.addView(row(Countries.label(g), e.getValue().size(), "", LivePage.HID_GR, g, () -> hub.push(channels(g, e.getValue()))));
        }
        sv.post(() -> {
            View f = PlayHub.firstFocusable(col);
            if (f != null) f.requestFocus();
        });
        return sv;
    }

    private View channels(String group, List<M3u.Channel> list) {
        ScrollView sv = hub.scroller();
        LinearLayout col = hub.column(sv);
        head(col, Countries.label(group), hub.getString(R.string.clean_hint_channels));
        for (M3u.Channel c : list) col.addView(row(Countries.shown(hub, c.name), -1, c.logo, LivePage.HID_CH, c.url, null));
        sv.post(() -> {
            View f = PlayHub.firstFocusable(col);
            if (f != null) f.requestFocus();
        });
        return sv;
    }

    private void head(LinearLayout col, String title, String hint) {
        TextView t = Ui.text(hub, 18, Ui.bold, PlayHub.INK);
        t.setText(title);
        col.addView(t, PlayHub.lp(-1, -2, 4, 0, 0, 4));
        TextView h = Ui.text(hub, 11.5f, Ui.regular, PlayHub.FAINT);
        h.setText(hint);
        col.addView(h, PlayHub.lp(-1, -2, 4, 0, 0, 14));
    }

    private String name(String code) {
        if (code.startsWith(LivePage.PROMO)) return Countries.label(code.substring(LivePage.PROMO.length()));
        if (code.equals("\u0000other")) return hub.getString(R.string.live_other);
        Countries.Country co = countries.get(code);
        if (co == null) co = Countries.byCode(code);
        return co != null ? co.name : code;
    }

    private static int size(Map<String, List<M3u.Channel>> g) {
        int n = 0;
        if (g != null) for (List<M3u.Channel> l : g.values()) n += l.size();
        return n;
    }

    /** A line: its picture, name and count (OK goes in, when it has more inside), and its Shown / Hidden switch. */
    private View row(String label, int count, String pic, final String key, final String value, final Runnable open) {
        LinearLayout r = new LinearLayout(hub);
        r.setGravity(Gravity.CENTER_VERTICAL);
        final TextView name = Ui.text(hub, 13, Ui.semibold, PlayHub.INK);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setText(label + (count >= 0 ? "   ·   " + count : "") + (open != null ? "   ›" : ""));
        LinearLayout left = new LinearLayout(hub);
        left.setGravity(Gravity.CENTER_VERTICAL);
        left.setPadding(Ui.dp(12), Ui.dp(9), Ui.dp(12), Ui.dp(9));
        if (!pic.isEmpty()) {
            ImageView iv = new ImageView(hub);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            left.addView(iv, new LinearLayout.LayoutParams(Ui.dp(28), Ui.dp(20)));
            hub.art.into(iv, pic, Ui.dp(56));
        }
        left.addView(name, PlayHub.lp(0, -2, pic.isEmpty() ? 0 : 10, 0, 0, 0));
        ((LinearLayout.LayoutParams) name.getLayoutParams()).weight = 1f;
        left.setFocusable(open != null);
        left.setClickable(open != null);
        left.setBackground(PlayHub.pill(0x14FFFFFF, 12));
        if (open != null) {
            left.setOnClickListener(v -> open.run());
            left.setOnFocusChangeListener((v, has) -> left.setBackground(PlayHub.pill(has ? 0x4DFFFFFF : 0x14FFFFFF, 12)));
        }
        r.addView(left, new LinearLayout.LayoutParams(0, -2, 1f));
        final TextView sw = Ui.text(hub, 12, Ui.bold, PlayHub.INK);
        sw.setGravity(Gravity.CENTER);
        sw.setPadding(Ui.dp(14), Ui.dp(9), Ui.dp(14), Ui.dp(9));
        sw.setFocusable(true);
        sw.setClickable(true);
        final Runnable paint = () -> {
            boolean hidden = LivePage.set(hub, key).contains(value);
            sw.setText(hidden ? R.string.clean_hidden : R.string.clean_shown);
            sw.setTag(hidden);
            boolean f = sw.isFocused();
            sw.setTextColor(f ? 0xFF111111 : hidden ? PlayHub.FAINT : PlayHub.INK);
            sw.setBackground(PlayHub.pill(f ? Ui.RING_TOP : hidden ? 0x14FFFFFF : 0x4D7BE495, 12));
            name.setAlpha(hidden ? 0.45f : 1f);
        };
        sw.setOnFocusChangeListener((v, has) -> paint.run());
        sw.setOnClickListener(v -> {
            Set<String> s = LivePage.set(hub, key);
            if (!s.remove(value)) s.add(value);
            Prefs.of(hub).edit().putStringSet(key, s).apply();
            HomeFeeds.forget(HomeFeeds.LIVE);
            hub.liveChanged = true;
            paint.run();
        });
        paint.run();
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(Ui.dp(112), -2);
        sl.leftMargin = Ui.dp(8);
        r.addView(sw, sl);
        r.setLayoutParams(PlayHub.lp(-1, -2, 0, 0, 0, 6));
        return r;
    }
}
