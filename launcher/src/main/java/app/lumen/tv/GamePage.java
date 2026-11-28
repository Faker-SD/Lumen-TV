package app.lumen.tv;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A game's page, the way Vesper shows one: the teams, their badges, the league and a red clock
 * while it's on; under it, where to watch it. Each channel of yours that may carry it is one card,
 * its versions together ("RAW", "FHD", "HD", "SD"), its country, and how sure the match is. A
 * version's button plays it; the player then steps through the others with CH+ / CH-.
 */
final class GamePage {
    private final PlayHub hub;
    private final Sports.Game g;
    private final ScrollView root;
    private final LinearLayout list;
    private final TextView note;

    GamePage(PlayHub hub, Sports.Game g) {
        this.hub = hub;
        this.g = g;
        root = hub.scroller();
        LinearLayout col = hub.column(root);
        col.addView(header(), PlayHub.lp(-1, -2, 0, 0, 0, 22));
        TextView h = Ui.text(hub, 12, Ui.bold, PlayHub.SOFT);
        h.setLetterSpacing(0.16f);
        h.setText(hub.getString(R.string.home_where_game).toUpperCase(java.util.Locale.getDefault()));
        col.addView(h, PlayHub.lp(-1, -2, 4, 0, 0, 4));
        note = Ui.text(hub, 12, Ui.regular, PlayHub.FAINT);
        note.setText(R.string.home_finding_channel);
        col.addView(note, PlayHub.lp(-1, -2, 4, 0, 0, 12));
        list = new LinearLayout(hub);
        list.setOrientation(LinearLayout.VERTICAL);
        col.addView(list, new LinearLayout.LayoutParams(Ui.dp(620), -2));
        find();
    }

    View view() {
        return root;
    }

    private View header() {
        LinearLayout h = new LinearLayout(hub);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setPadding(Ui.dp(18), Ui.dp(16), Ui.dp(22), Ui.dp(16));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{
                Ui.mix(team(g.awayColor, 0xFF2A3350), 0xFF000000, 0.35f), Ui.mix(team(g.homeColor, 0xFF4A2440), 0xFF000000, 0.35f)});
        bg.setCornerRadius(Ui.dpf(16));
        h.setBackground(bg);
        h.addView(badge(g.awayLogo), new LinearLayout.LayoutParams(Ui.dp(56), Ui.dp(56)));
        h.addView(badge(g.homeLogo), PlayHub.lp(Ui.dp(56), Ui.dp(56), 8, 0, 0, 0));
        LinearLayout words = new LinearLayout(hub);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView t = Ui.text(hub, 22, Ui.heavy, PlayHub.INK);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setText(g.away + "  v  " + g.home);
        words.addView(t);
        LinearLayout line = new LinearLayout(hub);
        line.setGravity(Gravity.CENTER_VERTICAL);
        TextView league = Ui.text(hub, 13, Ui.semibold, PlayHub.SOFT);
        league.setText(g.league);
        line.addView(league);
        if (g.live()) {
            TextView live = Ui.text(hub, 10, Ui.bold, 0xFFFFFFFF);
            live.setText(hub.getString(R.string.home_live_tag));
            live.setPadding(Ui.dp(7), Ui.dp(2), Ui.dp(7), Ui.dp(2));
            live.setBackground(PlayHub.pill(0xFFE5304A, 8));
            line.addView(live, PlayHub.lp(-2, -2, 12, 0, 0, 0));
        }
        TextView clock = Ui.text(hub, 13, Ui.medium, PlayHub.SOFT);
        clock.setText(g.clock + (g.networks.isEmpty() ? "" : "   ·   " + TextUtils.join(", ", g.networks)));
        line.addView(clock, PlayHub.lp(-2, -2, 10, 0, 0, 0));
        words.addView(line, PlayHub.lp(-1, -2, 0, 6, 0, 0));
        h.addView(words, PlayHub.lp(0, -2, 18, 0, 0, 0));
        ((LinearLayout.LayoutParams) words.getLayoutParams()).weight = 1f;
        if (!g.state.equals("pre") && !g.homeScore.isEmpty()) {
            TextView score = Ui.text(hub, 30, Ui.heavy, PlayHub.INK);
            score.setText(g.awayScore + " – " + g.homeScore);
            h.addView(score);
        }
        return h;
    }

    private static int team(String hex, int fallback) {
        try {
            return hex == null || hex.isEmpty() ? fallback : 0xFF000000 | Integer.parseInt(hex, 16);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private View badge(String logo) {
        FrameLayout f = new FrameLayout(hub);
        GradientDrawable o = new GradientDrawable();
        o.setShape(GradientDrawable.OVAL);
        o.setColor(0x40000000);
        f.setBackground(o);
        ImageView img = new ImageView(hub);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        f.addView(img, new FrameLayout.LayoutParams(Ui.dp(40), Ui.dp(40), Gravity.CENTER));
        hub.art.into(img, logo, Ui.dp(64));
        return f;
    }

    private void find() {
        final Context app = hub.getApplicationContext();
        hub.net.execute(() -> {
            List<M3u.Channel> all = new ArrayList<>();
            for (M3u.Playlist p : M3u.lists(app)) all.addAll(M3u.channels(app, p));
            final List<Sports.Feed> feeds = Sports.feeds(g, all);
            hub.main.post(() -> {
                if (hub.isDestroyed()) return;
                if (feeds.isEmpty()) {
                    String nets = TextUtils.join(", ", g.networks);
                    note.setText(nets.isEmpty() ? hub.getString(R.string.home_no_channel_no_net) : hub.getString(R.string.home_no_channel_for_game, nets));
                    return;
                }
                note.setText(hub.getString(R.string.game_n_feeds, feeds.size()));
                // every version of every feed, in order: what CH+ / CH- step through once one plays
                final List<M3u.Channel> order = new ArrayList<>();
                for (Sports.Feed f : feeds) order.addAll(f.versions.values());
                View first = null;
                for (Sports.Feed f : feeds) {
                    View c = card(f, order);
                    list.addView(c, PlayHub.lp(-1, -2, 0, 0, 0, 10));
                    if (first == null) first = c.findViewWithTag("first");
                }
                if (first != null) first.requestFocus();
            });
        });
    }

    private View card(Sports.Feed f, List<M3u.Channel> order) {
        LinearLayout c = new LinearLayout(hub);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(Ui.dp(16), Ui.dp(12), Ui.dp(16), Ui.dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF1A1D26);
        bg.setCornerRadius(Ui.dpf(12));
        c.setBackground(bg);
        LinearLayout top = new LinearLayout(hub);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView n = Ui.text(hub, 14.5f, Ui.bold, PlayHub.INK);
        n.setEllipsize(TextUtils.TruncateAt.END);
        n.setText(f.name);
        top.addView(n, new LinearLayout.LayoutParams(0, -2, 1f));
        if (!f.country.isEmpty()) {
            TextView k = Ui.text(hub, 10, Ui.bold, PlayHub.SOFT);
            k.setText(f.country);
            k.setPadding(Ui.dp(7), Ui.dp(2), Ui.dp(7), Ui.dp(2));
            k.setBackground(PlayHub.pill(0x26FFFFFF, 6));
            top.addView(k, PlayHub.lp(-2, -2, 10, 0, 0, 0));
        }
        c.addView(top);
        TextView sure = Ui.text(hub, 11.5f, Ui.regular, f.score >= 10 ? 0xFF7BE495 : PlayHub.FAINT);
        sure.setText(f.score >= 10 ? R.string.game_very_likely : f.score >= 5 ? R.string.game_likely : R.string.game_maybe);
        c.addView(sure, PlayHub.lp(-1, -2, 0, 4, 0, 10));
        LinearLayout chips = new LinearLayout(hub);
        boolean firstOne = true;
        for (Map.Entry<String, M3u.Channel> v : f.versions.entrySet()) {
            final M3u.Channel ch = v.getValue();
            String label = "▶  " + (v.getKey().isEmpty() ? hub.getString(R.string.play_watch_now) : v.getKey());
            TextView b = hub.button(label, firstOne, () -> {
                int at = Math.max(0, order.indexOf(ch));
                PlayHub.play(hub.act, PlayHub.channelItems(hub.getApplicationContext(), order), at);
            });
            b.setTextSize(12);
            b.setPadding(Ui.dp(16), Ui.dp(8), Ui.dp(16), Ui.dp(8));
            if (firstOne) b.setTag("first");
            firstOne = false;
            chips.addView(b);
        }
        c.addView(chips);
        return c;
    }
}
