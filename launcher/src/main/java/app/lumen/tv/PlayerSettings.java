package app.lumen.tv;

import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * The player's own settings, from the key on its bar (the owner, 2026-12-23: as the other app keeps them in its
 * player, all of them, and easy to read): a panel at the right, in parts (languages, subtitles, controls and the
 * clock, skipping, episodes, picture, sound). OK on a line moves it to its next choice, at once; the same settings
 * Settings → Movies keeps, and a few of the player's own.
 */
final class PlayerSettings {
    private PlayerSettings() {
    }

    /** Left / Right: the picture stops while the keys move it, and plays on once there (off: it plays on). */
    static final String SEEK_PAUSE = "pl_seek_pause";
    static final String SKIP_BACK = "pl_skip_back", SKIP_FWD = "pl_skip_fwd", REWIND = "pl_rewind", ASPECT = "pl_aspect",
            KEEP_ASPECT = "pl_keep_aspect", CLOCK = "pl_clock", CLOCK_POS = "pl_clock_pos", CLOCK_SIZE = "pl_clock_size";

    /** One line: its name, its choices' names, which is on now, and what picking one does. */
    private static final class Line {
        final String name;
        final String[] choices;
        int at;
        final PlayerPanels.Choose set;

        Line(String name, String[] choices, int at, PlayerPanels.Choose set) {
            this.name = name;
            this.choices = choices;
            this.at = Math.max(0, Math.min(choices.length - 1, at));
            this.set = set;
        }
    }

    /** A line that opens something (Edit buttons). */
    private static final class Action {
        final String name;
        final Runnable go;

        Action(String name, Runnable go) {
            this.name = name;
            this.go = go;
        }
    }

    /** The bar's keys that can be chosen, in the bar's order, and those on as Lumen starts. */
    static final String[] KEYS = {"prev", "next", "back10", "fwd10", "subs", "audio", "sources", "episodes", "multi", "restart", "speed", "size", "info", "light", "report", "more"};
    private static final String DEFAULT_KEYS = "prev,next,subs,audio,sources,episodes,multi,restart,report,more";
    static final String BAR = "pl_bar";

    static java.util.Set<String> barKeys(android.content.Context c) {
        java.util.Set<String> on = new java.util.HashSet<>(java.util.Arrays.asList(Prefs.of(c).getString(BAR, DEFAULT_KEYS).split(",")));
        // newer than the keys someone may have chosen: there unless taken away
        if (!on.contains("nolight")) on.add("light");
        return on;
    }

    /** Edit buttons: each key of the bar on or off, at once on the bar. */
    private static void editButtons(final PlayVideo pv) {
        final int[] names = {R.string.plb_prev, R.string.plb_next, R.string.plb_back, R.string.plb_fwd, R.string.pc_subs, R.string.plb_audio, R.string.plb_sources, R.string.plb_episodes,
                R.string.plb_multi, R.string.plb_restart, R.string.pc_speed, R.string.ps_size, R.string.ps_info, R.string.lt_title, R.string.didnt_work, R.string.plb_more};
        final String[] labels = new String[KEYS.length];
        final boolean[] on = new boolean[KEYS.length];
        java.util.Set<String> now = barKeys(pv);
        for (int i = 0; i < KEYS.length; i++) {
            labels[i] = pv.getString(names[i]);
            on[i] = now.contains(KEYS[i]);
        }
        new android.app.AlertDialog.Builder(pv, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(R.string.pls_edit_buttons)
                .setMultiChoiceItems(labels, on, (d, i, v) -> on[i] = v)
                .setPositiveButton(android.R.string.ok, (d, x) -> {
                    StringBuilder b = new StringBuilder();
                    for (int i = 0; i < KEYS.length; i++) if (on[i]) b.append(b.length() == 0 ? "" : ",").append(KEYS[i]);
                    for (int i = 0; i < KEYS.length; i++) if (!on[i] && KEYS[i].equals("light")) b.append(b.length() == 0 ? "" : ",").append("nolight");
                    Prefs.of(pv).edit().putString(BAR, b.toString()).apply();
                    pv.barChanged();
                })
                .setNeutralButton(R.string.pls_reset_buttons, (d, x) -> {
                    Prefs.of(pv).edit().remove(BAR).apply();
                    pv.barChanged();
                })
                .setNegativeButton(R.string.play_cancel, null).show();
    }

    static void open(final PlayVideo pv) {
        final SharedPreferences sp = Prefs.of(pv);
        final String[] codes = new String[SourceRules.LANGS.length + 1];
        final String[] langs = new String[codes.length];
        codes[0] = "";
        langs[0] = pv.getString(R.string.ws_automatic);
        for (int i = 0; i < SourceRules.LANGS.length; i++) {
            codes[i + 1] = SourceRules.LANGS[i];
            langs[i + 1] = PlayerSubs.name(pv, SourceRules.LANGS[i]);
        }
        final String[] onOff = {pv.getString(R.string.off), pv.getString(R.string.on)};
        final PlayerSubs.Style st = PlayerSubs.style(pv);

        List<Object> all = new ArrayList<>();
        // Languages
        all.add(pv.getString(R.string.pls_languages));
        all.add(new Line(pv.getString(R.string.ws_audio_lang), langs, idx(codes, sp.getString(PlayVideo.AUDIO_LANG, "")), k -> sp.edit().putString(PlayVideo.AUDIO_LANG, codes[k]).apply()));
        all.add(new Line(pv.getString(R.string.ws_audio_lang2), langs, idx(codes, sp.getString(PlayVideo.AUDIO_LANG + "2", "")), k -> sp.edit().putString(PlayVideo.AUDIO_LANG + "2", codes[k]).apply()));
        all.add(new Line(pv.getString(R.string.ws_sub_lang), langs, idx(codes, sp.getString(PlayVideo.SUB_LANG, "")), k -> sp.edit().putString(PlayVideo.SUB_LANG, codes[k]).apply()));
        all.add(new Line(pv.getString(R.string.ws_sub_lang2), langs, idx(codes, sp.getString(PlayVideo.SUB_LANG + "2", "")), k -> sp.edit().putString(PlayVideo.SUB_LANG + "2", codes[k]).apply()));
        all.add(new Line(pv.getString(R.string.ws_sub_auto), onOff, sp.getBoolean(PlayVideo.SUB_AUTO, false) ? 1 : 0, k -> sp.edit().putBoolean(PlayVideo.SUB_AUTO, k == 1).apply()));
        all.add(new Line(pv.getString(R.string.ws_sub_forced), onOff, sp.getBoolean(PlayVideo.SUB_FORCED, false) ? 1 : 0, k -> sp.edit().putBoolean(PlayVideo.SUB_FORCED, k == 1).apply()));
        all.add(new Line(pv.getString(R.string.ws_sub_sdh), onOff, sp.getBoolean(PlayVideo.SUB_SDH, false) ? 1 : 0, k -> sp.edit().putBoolean(PlayVideo.SUB_SDH, k == 1).apply()));
        all.add(new Line(pv.getString(R.string.set_builtin_subs), onOff, sp.getBoolean(PlayVideo.BUILTIN_SUBS, true) ? 1 : 0, k -> sp.edit().putBoolean(PlayVideo.BUILTIN_SUBS, k == 1).apply()));
        // Subtitles' look: on the film at once
        all.add(pv.getString(R.string.pc_subs));
        final int[] sizes = {18, 22, 26, 32, 40, 48};
        all.add(new Line(pv.getString(R.string.ws_sub_size), new String[]{pv.getString(R.string.pls_tiny), pv.getString(R.string.pls_small), pv.getString(R.string.pls_normal), pv.getString(R.string.pls_large), pv.getString(R.string.pls_larger), pv.getString(R.string.pls_huge)},
                nearest(sizes, st.size), k -> sub(pv, s -> s.size = sizes[k])));
        final String[] colorNames = {pv.getString(R.string.pls_white), pv.getString(R.string.pls_yellow), pv.getString(R.string.pls_cyan), pv.getString(R.string.pls_red), pv.getString(R.string.pls_green)};
        all.add(new Line(pv.getString(R.string.ws_sub_color), colorNames, Math.min(4, st.color), k -> sub(pv, s -> s.color = k)));
        final int[] bgs = {0, 25, 50, 75, 100};
        all.add(new Line(pv.getString(R.string.ws_sub_box), new String[]{pv.getString(R.string.off), "25%", "50%", "75%", "100%"}, nearest(bgs, st.bgAlpha), k -> sub(pv, s -> s.bgAlpha = bgs[k])));
        final int[] poss = {0, 4, 8, 14, 20};
        all.add(new Line(pv.getString(R.string.ws_sub_pos), new String[]{pv.getString(R.string.pls_lowest), pv.getString(R.string.pls_low), pv.getString(R.string.pls_normal), pv.getString(R.string.pls_higher), pv.getString(R.string.pls_highest)},
                nearest(poss, st.pos), k -> sub(pv, s -> s.pos = poss[k])));
        all.add(new Line(pv.getString(R.string.ws_sub_font), new String[]{"Lumen", "Sans", "Serif", "Mono", "Condensed"}, st.font, k -> sub(pv, s -> s.font = k)));
        all.add(new Line(pv.getString(R.string.pls_bold), onOff, st.bold ? 1 : 0, k -> sub(pv, s -> s.bold = k == 1)));
        all.add(new Line(pv.getString(R.string.pls_outline), onOff, st.outline ? 1 : 0, k -> sub(pv, s -> s.outline = k == 1)));
        // Controls and the clock
        all.add(pv.getString(R.string.pls_controls));
        final int[] hides = {3000, 4000, 6000, 10000, 15000};
        all.add(new Line(pv.getString(R.string.pls_controls_hide), new String[]{"3 s", "4 s", "6 s", "10 s", "15 s"}, nearest(hides, sp.getInt(PlayVideo.HIDE_MS, 4000)), k -> sp.edit().putInt(PlayVideo.HIDE_MS, hides[k]).apply()));
        all.add(new Action(pv.getString(R.string.pls_edit_buttons), () -> editButtons(pv)));
        all.add(new Line(pv.getString(R.string.pls_clock), new String[]{pv.getString(R.string.off), pv.getString(R.string.pls_clock_time), pv.getString(R.string.pls_clock_left), pv.getString(R.string.pls_clock_ends), pv.getString(R.string.pls_clock_all)},
                sp.getInt(CLOCK, 0), k -> {
                    sp.edit().putInt(CLOCK, k).apply();
                    clock(pv);
                }));
        all.add(new Line(pv.getString(R.string.pls_clock_pos), new String[]{pv.getString(R.string.pls_top_right), pv.getString(R.string.pls_top_left), pv.getString(R.string.pls_bottom_right)}, sp.getInt(CLOCK_POS, 0), k -> {
            sp.edit().putInt(CLOCK_POS, k).apply();
            clock(pv);
        }));
        all.add(new Line(pv.getString(R.string.pls_clock_size), new String[]{pv.getString(R.string.pls_small), pv.getString(R.string.pls_normal), pv.getString(R.string.pls_large)}, sp.getInt(CLOCK_SIZE, 1), k -> {
            sp.edit().putInt(CLOCK_SIZE, k).apply();
            clock(pv);
        }));
        // Skipping
        all.add(pv.getString(R.string.pls_skip));
        final int[] steps = {5, 10, 15, 30, 60};
        final String[] stepNames = {"5 s", "10 s", "15 s", "30 s", "60 s"};
        all.add(new Line(pv.getString(R.string.pls_skip_back), stepNames, nearest(steps, sp.getInt(SKIP_BACK, 10)), k -> sp.edit().putInt(SKIP_BACK, steps[k]).apply()));
        all.add(new Line(pv.getString(R.string.pls_skip_fwd), stepNames, nearest(steps, sp.getInt(SKIP_FWD, 10)), k -> sp.edit().putInt(SKIP_FWD, steps[k]).apply()));
        final int[] rewinds = {0, 3, 5, 10, 30};
        all.add(new Line(pv.getString(R.string.pls_rewind), new String[]{pv.getString(R.string.off), "3 s", "5 s", "10 s", "30 s"}, nearest(rewinds, sp.getInt(REWIND, 0)), k -> sp.edit().putInt(REWIND, rewinds[k]).apply()));
        all.add(new Line(pv.getString(R.string.pls_seek_pause), onOff, sp.getBoolean(SEEK_PAUSE, false) ? 1 : 0, k -> sp.edit().putBoolean(SEEK_PAUSE, k == 1).apply()));
        all.add(new Line(pv.getString(R.string.set_skip_mode), new String[]{pv.getString(R.string.set_skip_button), pv.getString(R.string.set_skip_auto), pv.getString(R.string.set_next_off)},
                sp.getInt(Segments.MODE, 0), k -> sp.edit().putInt(Segments.MODE, k).apply()));
        // Episodes
        all.add(pv.getString(R.string.pls_episodes));
        all.add(new Line(pv.getString(R.string.set_next_mode), new String[]{pv.getString(R.string.set_next_auto), pv.getString(R.string.set_next_ask_c), pv.getString(R.string.set_next_off)},
                sp.getInt(PlayVideo.NEXT_MODE, 0), k -> sp.edit().putInt(PlayVideo.NEXT_MODE, k).apply()));
        all.add(new Line(pv.getString(R.string.set_still), new String[]{pv.getString(R.string.set_next_off), pv.getString(R.string.set_still_1), pv.getString(R.string.set_still_2), pv.getString(R.string.set_still_3)},
                sp.getInt(PlayVideo.STILL_AFTER, 2), k -> sp.edit().putInt(PlayVideo.STILL_AFTER, k).apply()));
        // Picture and sound
        all.add(pv.getString(R.string.pls_picture));
        all.add(new Line(pv.getString(R.string.pls_aspect), new String[]{pv.getString(R.string.pc_fit), pv.getString(R.string.pc_fill), pv.getString(R.string.pc_stretch)}, sp.getInt(ASPECT, 0), k -> sp.edit().putInt(ASPECT, k).apply()));
        all.add(new Line(pv.getString(R.string.pls_keep_aspect), onOff, sp.getBoolean(KEEP_ASPECT, true) ? 1 : 0, k -> sp.edit().putBoolean(KEEP_ASPECT, k == 1).apply()));
        all.add(new Line(pv.getString(R.string.pls_passthrough), onOff, sp.getBoolean(PlayVideo.PASSTHROUGH, false) ? 1 : 0, k -> sp.edit().putBoolean(PlayVideo.PASSTHROUGH, k == 1).apply()));

        pv.panels.show("player-settings", page(pv, all), new FrameLayout.LayoutParams(Ui.dp(460), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END), 0x66000000, null);
    }

    /** The panel: easy to read, the line in focus lit in Lumen's colour, its choice on the right. */
    private static View page(final PlayVideo pv, List<Object> all) {
        ScrollView sv = new ScrollView(pv);
        sv.setBackgroundColor(0xF5101216);
        sv.setFillViewport(true);
        LinearLayout col = new LinearLayout(pv);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(26), Ui.dp(24), Ui.dp(22), Ui.dp(30));
        TextView head = Ui.text(pv, 22, Ui.bold, 0xFFFFFFFF);
        head.setText(R.string.pls_title);
        col.addView(head);
        View first = null;
        // on the lines that change how subtitles look, a sample over the film (the owner, 2026-12-25)
        boolean looks = false;
        for (Object o : all) {
            if (o instanceof String) {
                looks = o.equals(pv.getString(R.string.pc_subs));
                TextView h = Ui.caps(pv, 11, 0x99FFFFFF, 0.12f);
                h.setText((String) o);
                h.setPadding(Ui.dp(10), Ui.dp(20), 0, Ui.dp(6));
                col.addView(h);
                continue;
            }
            if (o instanceof Action) {
                final Action a = (Action) o;
                final LinearLayout row = new LinearLayout(pv);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(Ui.dp(12), Ui.dp(11), Ui.dp(12), Ui.dp(11));
                TextView name = Ui.text(pv, 14.5f, Ui.semibold, 0xFFFFFFFF);
                name.setText(a.name);
                row.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
                TextView arrow = Ui.text(pv, 16, Ui.semibold, 0xCCFFFFFF);
                arrow.setText("\u203A");
                row.addView(arrow);
                row.setFocusable(true);
                row.setClickable(true);
                row.setOnFocusChangeListener((v, has) -> row.setBackground(PlayHub.pill(has ? Tint.main : 0x00000000, 12)));
                row.setOnClickListener(v -> a.go.run());
                LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-1, -2);
                alp.bottomMargin = Ui.dp(2);
                col.addView(row, alp);
                if (first == null) first = row;
                continue;
            }
            final Line l = (Line) o;
            final LinearLayout row = new LinearLayout(pv);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(12), Ui.dp(11), Ui.dp(12), Ui.dp(11));
            final TextView name = Ui.text(pv, 14.5f, Ui.semibold, 0xFFFFFFFF);
            name.setText(l.name);
            row.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
            final TextView value = Ui.text(pv, 13.5f, Ui.regular, 0xCCFFFFFF);
            value.setText(l.choices[l.at]);
            value.setGravity(Gravity.END);
            row.addView(value, new LinearLayout.LayoutParams(Ui.dp(150), -2));
            row.setFocusable(true);
            row.setClickable(true);
            row.setBackground(PlayHub.pill(0x00000000, 12));
            final boolean look = looks;
            row.setOnFocusChangeListener((v, has) -> {
                if (has && look) pv.sampleSubs(Ui.dp(40), Ui.dp(480));
                else pv.endSample();
                row.setBackground(PlayHub.pill(has ? Tint.main : 0x00000000, 12));
                value.setTextColor(has ? 0xFFFFFFFF : 0xCCFFFFFF);
            });
            row.setOnClickListener(v -> {
                l.at = (l.at + 1) % l.choices.length;
                value.setText(l.choices[l.at]);
                l.set.at(l.at);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = Ui.dp(2);
            col.addView(row, lp);
            if (first == null) first = row;
        }
        TextView note = Ui.text(pv, 12, Ui.regular, 0x88FFFFFF);
        note.setText(R.string.pls_note);
        note.setPadding(Ui.dp(10), Ui.dp(18), 0, 0);
        col.addView(note);
        sv.addView(col);
        final View f = first;
        if (f != null) sv.post(f::requestFocus);
        return sv;
    }

    private interface Edit {
        void on(PlayerSubs.Style s);
    }

    /** A change to the subtitles' look, kept and shown on the film at once. */
    private static void sub(PlayVideo pv, Edit e) {
        PlayerSubs.Style s = PlayerSubs.style(pv);
        e.on(s);
        PlayerSubs.save(pv, s);
        pv.styleChanged();
    }

    private static int idx(String[] all, String v) {
        return Math.max(0, java.util.Arrays.asList(all).indexOf(v));
    }

    private static int nearest(int[] all, int v) {
        int best = 0;
        for (int i = 0; i < all.length; i++) if (Math.abs(all[i] - v) < Math.abs(all[best] - v)) best = i;
        return best;
    }

    // ---- the clock over the film: the time, what's left, when it ends (as the other app has it) ----

    private static final String CLOCK_TAG = "pl-clock";

    /** The clock over the film, as set: put up, changed or taken away. */
    static void clock(final PlayVideo pv) {
        if (pv.root == null) return;
        View had = pv.root.findViewWithTag(CLOCK_TAG);
        if (had != null) pv.root.removeView(had);
        final SharedPreferences sp = Prefs.of(pv);
        final int mode = sp.getInt(CLOCK, 0);
        if (mode == 0) return;
        final TextView t = Ui.text(pv, new float[]{13, 16, 20}[Math.max(0, Math.min(2, sp.getInt(CLOCK_SIZE, 1)))], Ui.semibold, 0xFFFFFFFF);
        t.setTag(CLOCK_TAG);
        t.setPadding(Ui.dp(12), Ui.dp(6), Ui.dp(12), Ui.dp(6));
        GradientDrawable bg = PlayHub.pill(0x99000000, 14);
        t.setBackground(bg);
        int pos = sp.getInt(CLOCK_POS, 0);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, pos == 1 ? Gravity.TOP | Gravity.START : pos == 2 ? Gravity.BOTTOM | Gravity.END : Gravity.TOP | Gravity.END);
        lp.setMargins(Ui.dp(28), Ui.dp(22), Ui.dp(28), Ui.dp(22));
        pv.root.addView(t, lp);
        final DateFormat hm = android.text.format.DateFormat.getTimeFormat(pv);
        final Runnable tick = new Runnable() {
            @Override
            public void run() {
                if (t.getParent() == null || pv.isFinishing()) return;
                long now = System.currentTimeMillis();
                long left = 0;
                if (pv.player != null && pv.player.getDuration() > 0) left = Math.max(0, pv.player.getDuration() - pv.player.getCurrentPosition());
                String time = hm.format(new Date(now));
                String leftS = left > 0 ? pv.getString(R.string.cw_left, (left / 60_000) >= 60 ? (left / 3_600_000) + "h " + ((left / 60_000) % 60) + "m" : Math.max(1, left / 60_000) + "m") : "";
                String ends = left > 0 ? pv.getString(R.string.pls_ends_at, hm.format(new Date(now + left))) : "";
                String s;
                switch (mode) {
                    case 2: s = leftS.isEmpty() ? time : leftS; break;
                    case 3: s = ends.isEmpty() ? time : ends; break;
                    case 4: s = time + (leftS.isEmpty() ? "" : "  \u00b7  " + leftS) + (ends.isEmpty() ? "" : "  \u00b7  " + ends); break;
                    default: s = time; break;
                }
                t.setText(s);
                t.postDelayed(this, 15_000);
            }
        };
        tick.run();
    }
}
