package app.lumen.tv;

import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Sports and leagues, as the phone has them (the owner, 2026-12-05): every sport with On / Off, then every
 * competition in the owner's order with On / Off. Right from a row: ▲ and ▼ move it up or down. Saved as it
 * changes, in the same places the board and the classic page read.
 */
final class LeagueEditor {
    private final PlayHub hub;
    private final ScrollView root;
    private final LinearLayout col;
    private final List<String> sports = new ArrayList<>();
    private final List<String> leagues = new ArrayList<>();
    private final Set<String> hiddenSports, offLeagues;

    LeagueEditor(PlayHub hub) {
        this.hub = hub;
        root = hub.scroller();
        col = new LinearLayout(hub);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(120), Ui.dp(30), Ui.dp(120), Ui.dp(60));
        col.setClipChildren(false);
        col.setClipToPadding(false);
        root.addView(col, new FrameLayout.LayoutParams(-1, -2));
        hiddenSports = new HashSet<>(Prefs.of(hub).getStringSet(SportsPage.HIDDEN_SPORTS, new HashSet<>()));
        offLeagues = new HashSet<>(Prefs.of(hub).getStringSet(SportsPage.OFF_LEAGUES, new HashSet<>()));
        // the sports: the owner's order first, then as Lumen lists them
        for (String x : Prefs.of(hub).getString(SportsPage.ORDER, "").split(",")) if (!x.isEmpty() && !sports.contains(x)) sports.add(x);
        for (Sports.League l : Sports.LEAGUES) if (!sports.contains(l.sport)) sports.add(l.sport);
        leagues.addAll(Sports.leaguesInOrder(hub));
        build(null);
        // left: the choices go to the phone and the other TVs now, not at the next sync
        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                final android.content.Context app = hub.getApplicationContext();
                if (LumenSync.signedIn(app)) new SafeThread(() -> LumenSync.sync(app), "sync-leagues").start();
            }
        });
        root.post(() -> {
            View f = PlayHub.firstFocusable(col);
            if (f != null) f.requestFocus();
        });
    }

    View view() {
        return root;
    }

    private void save() {
        Prefs.of(hub).edit()
                .putString(SportsPage.ORDER, TextUtils.join(",", sports))
                .putStringSet(SportsPage.HIDDEN_SPORTS, new HashSet<>(hiddenSports))
                .putStringSet(SportsPage.OFF_LEAGUES, new HashSet<>(offLeagues))
                .putString(Sports.LEAGUE_ORDER, TextUtils.join("\n", leagues))
                .apply();
    }

    private String sportOf(String league) {
        for (Sports.League l : Sports.LEAGUES) if (l.name.equals(league)) return l.sport;
        return "";
    }

    /** Everything drawn again; focus back on {@code tag} (a row's own part) when given. */
    private void build(String tag) {
        col.removeAllViews();
        TextView t = Ui.text(hub, 26, Ui.heavy, PlayHub.INK);
        t.setText(R.string.board_edit_leagues);
        col.addView(t, PlayHub.lp(-1, -2, 0, 0, 0, 4));
        TextView n = Ui.text(hub, 12, Ui.regular, PlayHub.SOFT);
        n.setText(R.string.leagues_edit_note);
        col.addView(n, PlayHub.lp(-1, -2, 0, 0, 0, 14));
        head(R.string.leagues_edit_sports);
        for (int i = 0; i < sports.size(); i++) {
            final String s = sports.get(i);
            col.addView(row("s:" + s, SportsPage.icon(s) + "   " + SportsPage.nameOf(hub, s), !hiddenSports.contains(s), true, () -> {
                if (!hiddenSports.remove(s)) hiddenSports.add(s);
            }, sports, i));
        }
        head(R.string.leagues_edit_leagues);
        for (int i = 0; i < leagues.size(); i++) {
            final String l = leagues.get(i);
            String sp = sportOf(l);
            col.addView(row("l:" + l, (sp.isEmpty() ? "" : SportsPage.icon(sp) + "   ") + l, !offLeagues.contains(l), false, () -> {
                if (!offLeagues.remove(l)) offLeagues.add(l);
            }, leagues, i));
        }
        if (tag != null) {
            View f = col.findViewWithTag(tag);
            if (f != null) f.requestFocus();
        }
    }

    private void head(int text) {
        TextView h = Ui.text(hub, 11, Ui.bold, PlayHub.FAINT);
        h.setLetterSpacing(0.18f);
        h.setText(hub.getString(text).toUpperCase(java.util.Locale.getDefault()));
        col.addView(h, PlayHub.lp(-1, -2, 6, 18, 0, 8));
    }

    private View row(final String key, String label, final boolean on, boolean big, final Runnable flip, final List<String> list, final int at) {
        LinearLayout r = new LinearLayout(hub);
        r.setGravity(Gravity.CENTER_VERTICAL);
        final LinearLayout main = new LinearLayout(hub);
        main.setGravity(Gravity.CENTER_VERTICAL);
        main.setPadding(Ui.dp(16), Ui.dp(big ? 11 : 8), Ui.dp(16), Ui.dp(big ? 11 : 8));
        TextView name = Ui.text(hub, big ? 15 : 13.5f, big ? Ui.bold : Ui.semibold, on ? PlayHub.INK : PlayHub.FAINT);
        name.setText(label);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        main.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
        // the switch: orange when on
        FrameLayout sw = new FrameLayout(hub);
        sw.setBackground(PlayHub.pill(on ? Tint.fill() : 0x33FFFFFF, 12));
        View knob = new View(hub);
        knob.setBackground(PlayHub.pill(on ? 0xFF111111 : 0xFFFFFFFF, 9));
        sw.addView(knob, new FrameLayout.LayoutParams(Ui.dp(18), Ui.dp(18), Gravity.CENTER_VERTICAL | (on ? Gravity.END : Gravity.START)));
        sw.setPadding(Ui.dp(3), 0, Ui.dp(3), 0);
        main.addView(sw, new LinearLayout.LayoutParams(Ui.dp(44), Ui.dp(24)));
        main.setFocusable(true);
        main.setClickable(true);
        main.setTag(key);
        main.setBackground(PlayHub.pill(0x14FFFFFF, 14));
        final GradientDrawable edge = new GradientDrawable();
        edge.setCornerRadius(Ui.dpf(14));
        edge.setStroke(Ui.dp(3), PlayHub.ringColor(hub));
        main.setOnFocusChangeListener((v, has) -> main.setForeground(has ? edge : null));
        main.setOnClickListener(v -> {
            flip.run();
            save();
            build(key);
        });
        r.addView(main, new LinearLayout.LayoutParams(0, -2, 1f));
        r.addView(mover(key, "▲", list, at, -1), PlayHub.lp(Ui.dp(40), Ui.dp(40), 8, 0, 0, 0));
        r.addView(mover(key, "▼", list, at, 1), PlayHub.lp(Ui.dp(40), Ui.dp(40), 6, 0, 0, 0));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = Ui.dp(6);
        r.setLayoutParams(lp);
        return r;
    }

    private View mover(final String key, String sign, final List<String> list, final int at, final int by) {
        final TextView b = Ui.text(hub, 14, Ui.bold, PlayHub.INK);
        b.setText(sign);
        b.setGravity(Gravity.CENTER);
        b.setTag(key + (by < 0 ? "|up" : "|down"));
        boolean can = by < 0 ? at > 0 : at < list.size() - 1;
        b.setAlpha(can ? 1f : 0.3f);
        b.setBackground(PlayHub.pill(0x14FFFFFF, 12));
        b.setFocusable(true);
        b.setClickable(true);
        b.setOnFocusChangeListener((v, has) -> b.setBackground(PlayHub.pill(has ? 0xFFFFFFFF : 0x14FFFFFF, 12)));
        b.setOnFocusChangeListener((v, has) -> {
            b.setBackground(PlayHub.pill(has ? 0xFFFFFFFF : 0x14FFFFFF, 12));
            b.setTextColor(has ? 0xFF111111 : PlayHub.INK);
        });
        b.setOnClickListener(v -> {
            int to = at + by;
            if (to < 0 || to >= list.size()) return;
            String x = list.remove(at);
            list.add(to, x);
            save();
            // focus stays on the same arrow of the row moved, so OK again keeps moving it
            build(key + (by < 0 ? "|up" : "|down"));
        });
        return b;
    }
}
