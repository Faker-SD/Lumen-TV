package app.lumen.tv;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.Tracks;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The film player's panels, laid out as Nuvio's: Subtitles (languages, that language's
 * subtitles, and their style, side by side over the picture), Audio tracks and Speed (a list low
 * on the left), and Sources, Episodes and Info (a sheet on the right). Back closes the one open.
 */
final class PlayerPanels {
    static final int SHEET = 0xF2181A1F, CARD = 0xFF22252B, PILL = 0xFF2C2F36, TEXT2 = 0x99FFFFFF;

    private final PlayVideo pv;
    private FrameLayout layer;
    /** The control that opened the panel open now, focused again when it closes. */
    private View from;
    /** Which one is open: "subs", "audio", "speed", "sources", "episodes", "info". */
    private String open = "";

    PlayerPanels(PlayVideo pv) {
        this.pv = pv;
    }

    boolean isOpen() {
        return layer != null;
    }

    String which() {
        return open;
    }

    void close() {
        if (layer == null) return;
        pv.root.removeView(layer);
        layer = null;
        open = "";
        pv.endSample();
        pv.sheetClosed(from);
    }

    void show(String name, View content, FrameLayout.LayoutParams lp, int shade, View first) {
        View f = pv.getCurrentFocus();
        if (layer != null) {
            pv.root.removeView(layer);
        } else from = f;
        open = name;
        layer = new FrameLayout(pv);
        layer.setClickable(true);
        // Subtitles: dark only behind its columns, the picture clear to the right of them
        if (shade == 1) content.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xF2000000, 0xE6000000, 0xCC000000, 0x00000000}));
        else if (shade == 2) layer.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xE6000000, 0x80000000, 0x00000000}));
        layer.addView(content, lp);
        pv.root.addView(layer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        pv.sheetOpened();
        if (first != null) first.post(first::requestFocus);
    }

    // ---- small pieces ----------------------------------------------------------------------------

    private TextView t(float sp, Typeface tf, int color) {
        TextView v = Ui.text(pv, sp, tf, color);
        v.setIncludeFontPadding(false);
        return v;
    }

    static GradientDrawable box(int fill, int stroke, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(Ui.dpf(radiusDp));
        if (stroke != 0) g.setStroke(Ui.dp(2), stroke);
        return g;
    }

    /** A row of a list: blue when it's the one chosen, a light wash in focus (white edge too when both). */
    private static void paintRow(View v, boolean chosen, boolean focus) {
        v.setBackground(box(chosen ? Tint.fill() : focus ? 0x2EFFFFFF : 0, chosen && focus ? 0xFFFFFFFF : 0, 10));
    }

    /** A card of a sheet: its own grey, edged white in focus, blue when it's the one playing. */
    /** An episode's card: the one playing filled in Lumen's orange; in focus, a white outline. */
    private static void paintEpisode(View v, boolean current, boolean focus) {
        v.setBackground(box(current ? Tint.fill() : CARD, focus ? 0xFFFFFFFF : 0, 12));
    }

    private static void paintCard(View v, boolean current, boolean focus) {
        v.setBackground(box(CARD, focus ? 0xFFFFFFFF : current ? Tint.main : 0, 12));
    }

    private void clickable(View v, Runnable click) {
        v.setFocusable(true);
        v.setClickable(true);
        v.setOnClickListener(x -> click.run());
    }

    /** A grey pill (Reload, Close, Reset, On / Off): white in focus. */
    private TextView pill(String text, boolean on, Runnable click) {
        final TextView p = t(12, Ui.semibold, 0xFFFFFFFF);
        p.setText(text);
        p.setGravity(Gravity.CENTER);
        p.setPadding(Ui.dp(12), Ui.dp(7), Ui.dp(12), Ui.dp(7));
        final boolean[] lit = {on};
        p.setTag(lit);
        p.setBackground(box(on ? Tint.fill() : PILL, 0, 10));
        clickable(p, click);
        p.setOnFocusChangeListener((v, has) -> {
            boolean l = ((boolean[]) p.getTag())[0];
            p.setBackground(box(has ? 0xFFFFFFFF : l ? Tint.fill() : PILL, 0, 10));
            p.setTextColor(has ? 0xFF111111 : 0xFFFFFFFF);
        });
        return p;
    }

    private static void lit(TextView p, boolean on) {
        ((boolean[]) p.getTag())[0] = on;
        if (!p.hasFocus()) p.setBackground(box(on ? Tint.fill() : PILL, 0, 10));
    }

    private LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams fill() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams gap(LinearLayout.LayoutParams l, int left, int top) {
        l.leftMargin = Ui.dp(left);
        l.topMargin = Ui.dp(top);
        return l;
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(pv);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private ScrollView scroll(View inside) {
        ScrollView s = new ScrollView(pv);
        s.setVerticalScrollBarEnabled(false);
        s.setFillViewport(false);
        s.setClipToPadding(false);
        s.setPadding(0, Ui.dp(4), 0, Ui.dp(24));
        s.addView(inside, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return s;
    }

    // ---- Subtitles -------------------------------------------------------------------------------

    /** One subtitle to choose: the stream's own track, or an add-on's file. */
    private static final class Opt {
        String lang, title, badge;
        Tracks.Group g;
        int k;
        String[] ext;
        boolean chosen;
    }

    private LinearLayout langCol, subCol;
    private String shownLang;
    private final List<View> langRows = new ArrayList<>();
    private final List<String> langKeys = new ArrayList<>();
    private Map<String, List<Opt>> byLang;

    private List<Opt> gather() {
        List<Opt> out = new ArrayList<>();
        if (pv.player == null) return out;
        for (Tracks.Group g : pv.player.getCurrentTracks().getGroups()) {
            if (g.getType() != C.TRACK_TYPE_TEXT) continue;
            for (int i = 0; i < g.length; i++) {
                if (!g.isTrackSupported(i)) continue;
                Format f = g.getTrackFormat(i);
                Opt o = new Opt();
                o.g = g;
                o.k = i;
                o.lang = PlayerSubs.key(f.language);
                if (o.lang.isEmpty()) {
                    String n = PlayerSubs.byName(f.label);
                    o.lang = n != null ? n : "";
                }
                StringBuilder title = new StringBuilder(f.label != null && !f.label.trim().isEmpty() ? f.label.trim() : PlayerSubs.name(pv, o.lang));
                if ((f.selectionFlags & C.SELECTION_FLAG_FORCED) != 0) title.append(" (").append(pv.getString(R.string.ps_forced)).append(')');
                if ((f.roleFlags & C.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND) != 0 && !title.toString().contains("SDH")) title.append(" (SDH)");
                String kind = subKind(f.sampleMimeType);
                if (!kind.isEmpty() && !title.toString().contains(kind)) title.append(" (").append(kind).append(')');
                o.title = title.toString();
                o.badge = pv.getString(R.string.ps_builtin);
                o.chosen = !pv.subsOff && pv.extChosen == null && g.isTrackSelected(i);
                out.add(o);
            }
        }
        if (pv.extSubs != null) {
            Map<String, Integer> n = new LinkedHashMap<>();
            for (String[] x : PlayerSubs.trim(pv.extSubs, PlayerSubs.most(pv))) {
                Opt o = new Opt();
                o.ext = x;
                o.lang = PlayerSubs.key(x[1]);
                int had = n.containsKey(o.lang) ? n.get(o.lang) : 0;
                n.put(o.lang, had + 1);
                o.title = PlayerSubs.name(pv, o.lang) + "  " + (had + 1);
                o.badge = x[2];
                o.chosen = x[0].equals(pv.extChosen);
                out.add(o);
            }
        }
        return out;
    }

    private static String subKind(String mime) {
        if (mime == null) return "";
        switch (mime) {
            case "application/pgs": return "PGS";
            case "application/x-subrip": return "SRT";
            case "text/x-ssa": return "ASS";
            case "text/vtt": return "VTT";
            case "application/vobsub": return "VobSub";
            case "application/dvbsubs": return "DVB";
            default: return "";
        }
    }

    void subtitles() {
        List<Opt> all = gather();
        byLang = new LinkedHashMap<>();
        for (Opt o : all) {
            List<Opt> l = byLang.get(o.lang);
            if (l == null) byLang.put(o.lang, l = new ArrayList<>());
            l.add(o);
        }
        List<String> langs = PlayerSubs.order(pv, byLang.keySet());
        String current = null;
        for (Opt o : all) if (o.chosen && langs.contains(o.lang)) current = o.lang;
        if (shownLang == null || !langs.contains(shownLang)) shownLang = current != null ? current : langs.isEmpty() ? null : langs.get(0);

        LinearLayout page = column();
        page.setPadding(Ui.dp(36), Ui.dp(28), Ui.dp(70), Ui.dp(16));
        TextView head = t(22, Ui.medium, 0xFFFFFFFF);
        head.setText(R.string.pc_subs);
        page.addView(head);
        LinearLayout cols = new LinearLayout(pv);
        page.addView(cols, gap(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 0, 1f), 0, 14));

        // Languages
        LinearLayout c1 = column();
        c1.addView(header(R.string.ps_languages));
        langCol = column();
        langRows.clear();
        langKeys.clear();
        View none = langRow(pv.getString(R.string.ps_none), -1, null);
        langCol.addView(none, gap(fill(), 0, 0));
        View first = none;
        for (String k : langs) {
            View r = langRow(PlayerSubs.name(pv, k), byLang.get(k).size(), k);
            langCol.addView(r, gap(fill(), 0, 4));
            if (k.equals(shownLang)) first = r;
        }
        if (langs.isEmpty()) {
            TextView e = t(13, Ui.regular, TEXT2);
            e.setText(pv.extSubs == null && pv.extLoading ? R.string.pc_finding_subs : R.string.ps_no_subs);
            e.setPadding(Ui.dp(14), Ui.dp(12), 0, 0);
            langCol.addView(e, fill());
        }
        c1.addView(scroll(langCol), gap(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f), 0, 10));
        cols.addView(c1, new LinearLayout.LayoutParams(Ui.dp(160), ViewGroup.LayoutParams.MATCH_PARENT));

        // That language's subtitles
        LinearLayout c2 = column();
        c2.addView(header(R.string.pc_subs));
        subCol = column();
        c2.addView(scroll(subCol), gap(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f), 0, 10));
        cols.addView(c2, gap(new LinearLayout.LayoutParams(Ui.dp(230), ViewGroup.LayoutParams.MATCH_PARENT), 18, 0));
        fillSubs();

        // Style
        LinearLayout c3 = column();
        c3.addView(header(R.string.ps_style));
        c3.addView(scroll(style()), gap(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f), 0, 10));
        cols.addView(c3, gap(new LinearLayout.LayoutParams(Ui.dp(196), ViewGroup.LayoutParams.MATCH_PARENT), 16, 0));

        // in the Style column, a sample at the right to see it by when the film has no subtitle on screen (the owner,
        // 2026-12-25)
        final View look = c3, whole = page;
        look.getViewTreeObserver().addOnGlobalFocusChangeListener(new android.view.ViewTreeObserver.OnGlobalFocusChangeListener() {
            @Override
            public void onGlobalFocusChanged(View was, View now) {
                if (!look.isAttachedToWindow()) {
                    pv.root.getViewTreeObserver().removeOnGlobalFocusChangeListener(this);
                    return;
                }
                if (look.hasFocus()) pv.sampleSubs(Math.min(whole.getWidth(), pv.root.getWidth() - Ui.dp(220)), Ui.dp(16));
                else pv.endSample();
            }
        });

        // opened again: on the subtitle that's on now, not its language (owner, 2026-12-01)
        if (chosenCard != null) first = chosenCard;
        show("subs", page, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START), 1, first);
    }

    /** The add-ons' subtitles arrived while Subtitles was open: listed now, the same language in focus. */
    void subsArrived() {
        if (!open.equals("subs")) return;
        subtitles();
    }

    private TextView header(int text) {
        TextView h = t(12, Ui.medium, TEXT2);
        h.setText(text);
        return h;
    }

    private View langRow(String name, int count, final String key) {
        final LinearLayout r = new LinearLayout(pv);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Ui.dp(10), Ui.dp(7), Ui.dp(8), Ui.dp(7));
        TextView n = t(13, Ui.semibold, 0xFFFFFFFF);
        n.setText(name);
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.END);
        r.addView(n, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (count > 0) {
            TextView b = t(9.5f, Ui.bold, 0xFFFFFFFF);
            b.setText(String.valueOf(count));
            b.setGravity(Gravity.CENTER);
            b.setMinWidth(Ui.dp(18));
            b.setPadding(Ui.dp(5), Ui.dp(2), Ui.dp(5), Ui.dp(2));
            b.setBackground(box(0x40FFFFFF, 0, 11));
            r.addView(b, wrap());
        }
        langRows.add(r);
        langKeys.add(key);
        paintRow(r, key != null && key.equals(shownLang), false);
        clickable(r, () -> {
            if (key == null) {
                pv.subsOff();
                close();
            } else if (subCol.getChildCount() > 0 && subCol.getChildAt(0).isFocusable()) subCol.getChildAt(0).requestFocus();
        });
        r.setOnFocusChangeListener((v, has) -> {
            if (has && key != null && !key.equals(shownLang)) {
                shownLang = key;
                fillSubs();
                for (int i = 0; i < langRows.size(); i++) paintRow(langRows.get(i), langKeys.get(i) != null && langKeys.get(i).equals(shownLang), langRows.get(i) == r);
                return;
            }
            paintRow(r, key != null && key.equals(shownLang), has);
        });
        return r;
    }

    /** The card of the subtitle on now, when its language is the one listed. */
    private View chosenCard;

    private void fillSubs() {
        subCol.removeAllViews();
        chosenCard = null;
        List<Opt> l = shownLang != null && byLang != null ? byLang.get(shownLang) : null;
        if (l == null) return;
        for (final Opt o : l) {
            final LinearLayout card = new LinearLayout(pv);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(Ui.dp(11), Ui.dp(7), Ui.dp(10), Ui.dp(8));
            LinearLayout txt = column();
            TextView badge = t(9.5f, Ui.semibold, 0xFFFFFFFF);
            badge.setText(o.badge);
            badge.setSingleLine(true);
            badge.setPadding(Ui.dp(6), Ui.dp(2), Ui.dp(6), Ui.dp(2));
            badge.setBackground(box(o.chosen ? 0x40FFFFFF : 0x33FFFFFF, 0, 10));
            txt.addView(badge, wrap());
            TextView name = t(13.5f, o.chosen ? Ui.bold : Ui.medium, 0xFFFFFFFF);
            name.setText(o.title);
            name.setMaxLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            txt.addView(name, gap(wrap(), 0, 5));
            card.addView(txt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (o.chosen) {
                ImageView ok = new ImageView(pv);
                ok.setImageResource(R.drawable.mi_check);
                card.addView(ok, new LinearLayout.LayoutParams(Ui.dp(18), Ui.dp(18)));
            }
            paintRow(card, o.chosen, false);
            if (o.chosen) chosenCard = card;
            clickable(card, () -> {
                // the same one again: its delay kept (-3.5 s stays -3.5 s), only another starts at 0
                final boolean same = o.chosen;
                if (o.ext != null) pv.useExt(o.ext);
                else pv.useTrack(o.g, o.k);
                for (Opt x : byLang.get(shownLang)) x.chosen = x == o;
                if (byLang != null) for (List<Opt> ls : byLang.values()) for (Opt x : ls) if (x != o) x.chosen = false;
                // closed at once, so it shows on the picture whether it's the right one (owner, 2026-11-29);
                // the delay at the top to set it right away, gone by itself after 3 s (owner, 2026-12-01)
                pv.keepSubLang(o.lang);
                if (!same) pv.delayToZero();
                close();
                pv.delayBar();
            });
            card.setOnFocusChangeListener((v, has) -> paintRow(card, o.chosen, has));
            subCol.addView(card, gap(fill(), 0, subCol.getChildCount() == 0 ? 0 : 6));
        }
    }

    private PlayerSubs.Style st;

    private LinearLayout style() {
        st = PlayerSubs.style(pv);
        LinearLayout s = column();
        // Delay
        s.addView(label(R.string.ps_delay), fill());
        LinearLayout delay = new LinearLayout(pv);
        delay.setGravity(Gravity.CENTER_VERTICAL);
        final TextView dv = value(delayText(st.delay));
        // what the delay does, in words under it: "Subtitles 0.5 s later" (owner, 2026-11-29)
        final TextView dw = t(10.5f, Ui.regular, TEXT2);
        dw.setText(delayWords(st.delay));
        delay.addView(step("−", () -> {
            st.delay -= 250;
            changed();
            // straight out of the panel, the delay at the top, to see the lines move
            close();
            pv.delayBar();
        }), wrap());
        delay.addView(dv, gap(new LinearLayout.LayoutParams(Ui.dp(64), Ui.dp(24)), 6, 0));
        delay.addView(step("+", () -> {
            st.delay += 250;
            changed();
            // straight out of the panel, the delay at the top, to see the lines move
            close();
            pv.delayBar();
        }), gap(wrap(), 6, 0));
        delay.addView(pill(pv.getString(R.string.ps_reset), false, () -> {
            st.delay = 0;
            dv.setText(delayText(0));
            dw.setText(delayWords(0));
            changed();
        }), gap(wrap(), 8, 0));
        s.addView(delay, gap(fill(), 0, 6));
        s.addView(dw, gap(fill(), 0, 5));
        // the delay set while watching: the panel goes, the delay at the top of the picture
        s.addView(pill(pv.getString(R.string.ps_delay_adjust), false, () -> {
            close();
            pv.delayBar();
        }), gap(wrap(), 0, 8));
        // Font
        s.addView(label(R.string.ps_font), gap(fill(), 0, 14));
        final LinearLayout font = new LinearLayout(pv);
        font.setGravity(Gravity.CENTER_VERTICAL);
        font.setPadding(Ui.dp(10), Ui.dp(7), Ui.dp(6), Ui.dp(7));
        final TextView fname = t(13, Ui.medium, 0xFFFFFFFF);
        fname.setText(PlayerSubs.FONT_NAMES[st.font % PlayerSubs.FONT_NAMES.length]);
        font.addView(fname, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageView more = new ImageView(pv);
        more.setImageResource(R.drawable.mi_chevron_right);
        more.setColorFilter(TEXT2);
        font.addView(more, new LinearLayout.LayoutParams(Ui.dp(20), Ui.dp(20)));
        paintRow(font, false, false);
        clickable(font, () -> {
            st.font = (st.font + 1) % PlayerSubs.FONT_NAMES.length;
            fname.setText(PlayerSubs.FONT_NAMES[st.font]);
            changed();
        });
        font.setOnFocusChangeListener((v, has) -> paintRow(font, false, has));
        s.addView(font, gap(fill(), 0, 6));
        // Size
        s.addView(label(R.string.ps_font_size), gap(fill(), 0, 12));
        final TextView sv = value(st.size + "sp");
        s.addView(stepper(sv, () -> {
            st.size = Math.max(PlayerSubs.SIZE_MIN, st.size - 2);
            sv.setText(st.size + "sp");
            changed();
        }, () -> {
            st.size = Math.min(PlayerSubs.SIZE_MAX, st.size + 2);
            sv.setText(st.size + "sp");
            changed();
        }), gap(fill(), 0, 10));
        // Height on the screen: lower or higher than where they sit by default (owner, 2026-12-01)
        s.addView(label(R.string.ps_sub_height), gap(fill(), 0, 12));
        final TextView hv = value(heightName(st.pos));
        s.addView(stepper(hv, () -> {
            st.pos = Math.max(PlayerSubs.POS_MIN, st.pos - 1);
            hv.setText(heightName(st.pos));
            changed();
        }, () -> {
            st.pos = Math.min(PlayerSubs.POS_MAX, st.pos + 1);
            hv.setText(heightName(st.pos));
            changed();
        }), gap(fill(), 0, 10));
        // Bold
        s.addView(label(R.string.ps_bold), gap(fill(), 0, 14));
        final TextView[] bold = new TextView[1];
        bold[0] = pill(pv.getString(st.bold ? R.string.ps_on : R.string.ps_off), st.bold, () -> {
            st.bold = !st.bold;
            bold[0].setText(st.bold ? R.string.ps_on : R.string.ps_off);
            lit(bold[0], st.bold);
            changed();
        });
        s.addView(bold[0], gap(wrap(), 0, 10));
        // Color, opacity
        s.addView(label(R.string.ps_color), gap(fill(), 0, 14));
        s.addView(swatches(st.color, i -> st.color = i), gap(fill(), 0, 10));
        s.addView(label(R.string.ps_text_opacity), gap(fill(), 0, 12));
        final TextView av = value(st.alpha + "%");
        s.addView(stepper(av, () -> {
            st.alpha = Math.max(10, st.alpha - 10);
            av.setText(st.alpha + "%");
            changed();
        }, () -> {
            st.alpha = Math.min(100, st.alpha + 10);
            av.setText(st.alpha + "%");
            changed();
        }), gap(fill(), 0, 10));
        // Background
        s.addView(label(R.string.ps_bg_color), gap(fill(), 0, 14));
        s.addView(swatches(st.bg, i -> st.bg = i), gap(fill(), 0, 10));
        s.addView(label(R.string.ps_bg_opacity), gap(fill(), 0, 12));
        final TextView bv = value(st.bgAlpha + "%");
        s.addView(stepper(bv, () -> {
            st.bgAlpha = Math.max(0, st.bgAlpha - 10);
            bv.setText(st.bgAlpha + "%");
            changed();
        }, () -> {
            st.bgAlpha = Math.min(100, st.bgAlpha + 10);
            bv.setText(st.bgAlpha + "%");
            changed();
        }), gap(fill(), 0, 10));
        // Outline
        s.addView(label(R.string.ps_outline), gap(fill(), 0, 14));
        final TextView[] ol = new TextView[1];
        ol[0] = pill(pv.getString(st.outline ? R.string.ps_on : R.string.ps_off), st.outline, () -> {
            st.outline = !st.outline;
            ol[0].setText(st.outline ? R.string.ps_on : R.string.ps_off);
            lit(ol[0], st.outline);
            changed();
        });
        s.addView(ol[0], gap(wrap(), 0, 10));
        s.addView(label(R.string.ps_outline_color), gap(fill(), 0, 12));
        s.addView(swatches(st.outlineColor, i -> st.outlineColor = i), gap(fill(), 0, 10));
        return s;
    }

    private void changed() {
        PlayerSubs.save(pv, st);
        pv.styleChanged();
    }

    private static String delayText(int ms) {
        return ms == 0 ? "0.00 s" : String.format(Locale.ROOT, "%+.2f s", ms / 1000f);
    }

    private String delayWords(int ms) {
        if (ms == 0) return pv.getString(R.string.ps_delay_in_sync);
        String n = String.format(Locale.getDefault(), "%.2f", Math.abs(ms) / 1000f);
        return pv.getString(ms > 0 ? R.string.ps_delay_later : R.string.ps_delay_earlier, n);
    }

    private TextView label(int text) {
        TextView l = t(11, Ui.medium, 0xCCFFFFFF);
        l.setText(text);
        return l;
    }

    private TextView value(String text) {
        TextView v = t(11, Ui.medium, 0xFFFFFFFF);
        v.setText(text);
        v.setGravity(Gravity.CENTER);
        v.setBackground(box(PILL, 0, 10));
        return v;
    }

    private TextView step(String sign, Runnable click) {
        final TextView b = t(13, Ui.semibold, 0xFFFFFFFF);
        b.setText(sign);
        b.setGravity(Gravity.CENTER);
        b.setBackground(box(PILL, 0, 8));
        b.setMinWidth(Ui.dp(28));
        b.setMinHeight(Ui.dp(24));
        b.setMinimumWidth(Ui.dp(28));
        b.setMinimumHeight(Ui.dp(24));
        clickable(b, click);
        b.setOnFocusChangeListener((v, has) -> {
            b.setBackground(box(has ? 0xFFFFFFFF : PILL, 0, 10));
            b.setTextColor(has ? 0xFF111111 : 0xFFFFFFFF);
        });
        return b;
    }

    /** The subtitles' height as shown: where they sit by default, or so many steps lower or higher. */
    private String heightName(int pos) {
        return pos == 0 ? pv.getString(R.string.ps_sub_height_default) : (pos > 0 ? "▲ " + pos : "▼ " + (-pos));
    }

    private LinearLayout stepper(TextView value, Runnable minus, Runnable plus) {
        LinearLayout l = new LinearLayout(pv);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.addView(step("−", minus), wrap());
        l.addView(value, gap(new LinearLayout.LayoutParams(Ui.dp(56), Ui.dp(24)), 6, 0));
        l.addView(step("+", plus), gap(wrap(), 6, 0));
        return l;
    }

    private interface Pick {
        void at(int i);
    }

    /** The ten colors in two rows; the one chosen ringed. */
    private LinearLayout swatches(int chosen, final Pick pick) {
        LinearLayout rows = column();
        final List<View> all = new ArrayList<>();
        final int[] now = {chosen};
        LinearLayout row = null;
        for (int i = 0; i < PlayerSubs.COLORS.length; i++) {
            if (i % 5 == 0) {
                row = new LinearLayout(pv);
                rows.addView(row, gap(wrap(), 0, i == 0 ? 0 : 6));
            }
            final int k = i;
            final View dot = new View(pv);
            dot.setBackground(dot(k, k == now[0]));
            clickable(dot, () -> {
                now[0] = k;
                pick.at(k);
                for (int j = 0; j < all.size(); j++) all.get(j).setBackground(dot(j, j == k));
                changed();
            });
            dot.setOnFocusChangeListener((v, has) -> v.animate().scaleX(has ? 1.22f : 1f).scaleY(has ? 1.22f : 1f).setDuration(100).start());
            all.add(dot);
            row.addView(dot, gap(new LinearLayout.LayoutParams(Ui.dp(15), Ui.dp(15)), i % 5 == 0 ? 2 : 6, 0));
        }
        return rows;
    }

    private static GradientDrawable dot(int i, boolean chosen) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(PlayerSubs.COLORS[i]);
        if (chosen) g.setStroke(Ui.dp(2), i == 0 ? Tint.main : 0xFFFFFFFF);
        else if (i == 9) g.setStroke(Ui.dp(1), 0x40FFFFFF);
        return g;
    }

    // ---- Audio tracks, Speed ---------------------------------------------------------------------

    interface Choose {
        void at(int i);
    }

    /** A list low on the left, as Nuvio's Audio tracks: a bold line and a smaller one each, the chosen one blue. */
    private void list(String name, String title, List<String[]> rows, final int chosen, final Choose choose) {
        LinearLayout page = column();
        page.setPadding(Ui.dp(48), 0, 0, Ui.dp(150));
        TextView head = t(28, Ui.medium, 0xFFFFFFFF);
        head.setText(title);
        page.addView(head);
        LinearLayout items = column();
        View first = null;
        for (int i = 0; i < rows.size(); i++) {
            final int k = i;
            final LinearLayout r = new LinearLayout(pv);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(Ui.dp(16), Ui.dp(10), Ui.dp(14), Ui.dp(10));
            LinearLayout txt = column();
            TextView a = t(16, Ui.bold, 0xFFFFFFFF);
            a.setText(rows.get(i)[0]);
            a.setSingleLine(true);
            a.setEllipsize(TextUtils.TruncateAt.END);
            txt.addView(a, fill());
            if (rows.get(i).length > 1 && rows.get(i)[1] != null && !rows.get(i)[1].isEmpty()) {
                TextView b = t(13, i == chosen ? Ui.semibold : Ui.regular, 0xE6FFFFFF);
                b.setText(rows.get(i)[1]);
                txt.addView(b, gap(fill(), 0, 5));
            }
            r.addView(txt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (i == chosen) {
                ImageView ok = new ImageView(pv);
                ok.setImageResource(R.drawable.mi_check);
                r.addView(ok, new LinearLayout.LayoutParams(Ui.dp(22), Ui.dp(22)));
            }
            paintRow(r, i == chosen, false);
            clickable(r, () -> {
                choose.at(k);
                close();
            });
            r.setOnFocusChangeListener((v, has) -> paintRow(r, k == chosen, has));
            items.addView(r, gap(fill(), 0, i == 0 ? 0 : 4));
            if (i == chosen || first == null) first = r;
        }
        ScrollView sc = scroll(items);
        page.addView(sc, gap(new LinearLayout.LayoutParams(Ui.dp(430), ViewGroup.LayoutParams.WRAP_CONTENT), 0, 16));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START);
        show(name, page, lp, 2, first);
    }

    /** A list to choose from, low on the left, as Audio tracks (the live player's Language). */
    void pick(String name, String title, List<String[]> rows, int chosen, Choose choose) {
        list(name, title, rows, chosen, choose);
    }

    interface Picked extends Choose {
    }

    void audio() {
        final List<String[]> rows = new ArrayList<>();
        final List<Tracks.Group> gs = new ArrayList<>();
        final List<Integer> ks = new ArrayList<>();
        int chosen = -1;
        for (Tracks.Group g : pv.player.getCurrentTracks().getGroups()) {
            if (g.getType() != C.TRACK_TYPE_AUDIO) continue;
            for (int i = 0; i < g.length; i++) {
                if (!g.isTrackSupported(i)) continue;
                Format f = g.getTrackFormat(i);
                String codec = audioName(f), lang = PlayerSubs.key(f.language);
                String top = f.label != null && !f.label.trim().isEmpty() ? f.label.trim() : codec;
                if (top.isEmpty()) top = pv.getString(R.string.pc_track, rows.size() + 1);
                else if (f.label != null && !codec.isEmpty() && !top.toLowerCase(Locale.ROOT).contains(codec.toLowerCase(Locale.ROOT).split(" ")[0])
                        && (f.roleFlags & C.ROLE_FLAG_COMMENTARY) == 0) top = codec + "  ·  " + top;
                if (g.isTrackSelected(i)) chosen = rows.size();
                rows.add(new String[]{top, lang.isEmpty() ? "" : PlayerSubs.name(pv, lang)});
                gs.add(g);
                ks.add(i);
            }
        }
        if (rows.isEmpty()) {
            android.widget.Toast.makeText(pv, R.string.pc_one_audio, android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        list("audio", pv.getString(R.string.ps_audio_tracks), rows, chosen, i -> pv.player.setTrackSelectionParameters(pv.player.getTrackSelectionParameters().buildUpon()
                .setOverrideForType(new androidx.media3.common.TrackSelectionOverride(gs.get(i).getMediaTrackGroup(), ks.get(i))).build()));
    }

    /** "DTS-HD MA 5.1", "Dolby Digital+ 5.1", "AAC Stereo". */
    static String audioName(Format f) {
        String m = f.sampleMimeType == null ? "" : f.sampleMimeType;
        String n;
        switch (m) {
            case "audio/vnd.dts.hd": n = "DTS-HD"; break;
            case "audio/vnd.dts.uhd": n = "DTS:X"; break;
            case "audio/vnd.dts": n = "DTS"; break;
            case "audio/eac3-joc": n = "Dolby Atmos"; break;
            case "audio/eac3": n = "Dolby Digital+"; break;
            case "audio/ac3": n = "Dolby Digital"; break;
            case "audio/ac4": n = "Dolby AC-4"; break;
            case "audio/true-hd": n = "Dolby TrueHD"; break;
            case "audio/mp4a-latm": n = "AAC"; break;
            case "audio/opus": n = "Opus"; break;
            case "audio/flac": n = "FLAC"; break;
            case "audio/mpeg": n = "MP3"; break;
            case "audio/vorbis": n = "Vorbis"; break;
            case "audio/raw": n = "PCM"; break;
            default: n = ""; break;
        }
        String ch = f.channelCount == 1 ? "Mono" : f.channelCount == 2 ? "Stereo" : f.channelCount == 6 ? "5.1" : f.channelCount == 8 ? "7.1" : f.channelCount > 2 ? f.channelCount + " ch" : "";
        return (n + " " + ch).trim();
    }

    void speed() {
        final float[] speeds = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f};
        List<String[]> rows = new ArrayList<>();
        int chosen = 2;
        for (int i = 0; i < speeds.length; i++) {
            rows.add(new String[]{speeds[i] == 1f ? pv.getString(R.string.pc_normal) : String.format(Locale.ROOT, "%sx", speeds[i])});
            if (speeds[i] == pv.speed) chosen = i;
        }
        list("speed", pv.getString(R.string.pc_speed), rows, chosen, i -> pv.setSpeed(speeds[i]));
    }

    // ---- the sheet on the right: Sources, Episodes, Info -----------------------------------------

    private LinearLayout sheet(String title, String under, boolean reload) {
        LinearLayout s = column();
        s.setPadding(Ui.dp(18), Ui.dp(18), Ui.dp(16), 0);
        s.setBackground(new android.graphics.drawable.ColorDrawable(SHEET));
        LinearLayout top = new LinearLayout(pv);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView h = t(20, Ui.medium, 0xFFFFFFFF);
        h.setText(title);
        top.addView(h, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (reload) top.addView(pill(pv.getString(R.string.ps_reload), false, () -> {
            close();
            pv.reload();
        }), wrap());
        top.addView(pill(pv.getString(R.string.ps_close), false, this::close), gap(wrap(), 8, 0));
        s.addView(top, fill());
        if (under != null && !under.isEmpty()) {
            TextView u = t(12, Ui.regular, 0xCCFFFFFF);
            u.setText(under);
            u.setSingleLine(true);
            u.setEllipsize(TextUtils.TruncateAt.END);
            s.addView(u, gap(fill(), 0, 10));
        }
        return s;
    }

    private void showSheet(String name, LinearLayout s, View first) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.dp(320), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END);
        show(name, s, lp, 0, first);
    }

    /** Chips across (All, each add-on; or the seasons): white for the one shown. */
    private TextView chip(String text, boolean on, Runnable click) {
        // the one picked (the season you're in) in the outline colour chosen, strong (owner, 2026-12-01)
        final int pick = PlayHub.ringColor(pv);
        final TextView c = t(11.5f, Ui.semibold, 0xFFFFFFFF);
        c.setText(text);
        c.setSingleLine(true);
        c.setPadding(Ui.dp(12), Ui.dp(6), Ui.dp(12), Ui.dp(6));
        c.setBackground(box(on ? pick : PILL, 0, 20));
        clickable(c, click);
        c.setOnFocusChangeListener((v, has) -> c.setBackground(box(on ? pick : PILL, has ? 0xFFFFFFFF : 0, 20)));
        return c;
    }

    private String sourceFilter;
    /** The game whose other add-ons were asked for its sources, and whether they're being asked now. */
    private static String widenedFor;
    private boolean widening;

    /**
     * A game from an add-on: the same game in the other add-ons (another Live Sports), their sources added to
     * the list under their own add-on's chip, as Movies' sources (the owner, 2026-12-21).
     */
    private void widenGame() {
        final Progress.Entry w = PlayVideo.watching;
        if (w == null || w.metaId.isEmpty() || !pv.gameLike()) return;
        final String name = w.name.isEmpty() ? String.valueOf(PlayVideo.addonGame) : w.name;
        // the event's whole id, and the game: Sports Streams' events, listed without names, all had the same short
        // id and name here, so after one game its others counted as asked already (the owner, 2026-12-21)
        final String id = w.videoId.isEmpty() ? w.metaId : w.videoId;
        final Sports.Game forGame = PlayVideo.addonFor;
        final String key = id + "\n" + name + "\n" + (forGame == null ? "" : forGame.home + "|" + forGame.away);
        if (key.equals(widenedFor) || widening) return;
        // the game its page was for, with the add-ons' events it found; else the two sides read from the name
        final Sports.Game game = PlayVideo.addonFor;
        final List<AddonEvents.Found> known = PlayVideo.addonEvents;
        String home = game == null ? "" : game.home, away = game == null ? "" : game.away;
        final String hs = game == null ? "" : game.homeShort, as = game == null ? "" : game.awayShort;
        if (game == null) {
            String bare = name.replaceAll("^[^:]{1,24}:\\s*", "");
            String[] sides = bare.split("(?i)\\s+(?:vs\\.?|v\\.?|@|at|x|-|–|—)\\s+", 2);
            if (sides.length < 2) return;
            home = sides[0].trim();
            away = sides[1].replaceAll("\\s*[(\\[|].*$", "").replaceAll("\\s+\\d{1,2}[:.]\\d{2}.*$", "").trim();
            if (Sports.norm(home).isEmpty() || Sports.norm(away).isEmpty()) return;
        }
        final String h = home, aw = away;
        widening = true;
        final android.content.Context app = pv.getApplicationContext();
        new SafeThread(() -> {
            final List<PlayVideo.Item> more = new ArrayList<>();
            java.util.concurrent.ExecutorService pool = Compat.pool("player-addons", 6);
            try {
                List<AddonEvents.Found> evs = new ArrayList<>();
                java.util.Set<String> seen = new java.util.HashSet<>();
                seen.add(id);
                if (known != null) for (AddonEvents.Found f : known) if (seen.add(f.event.id)) evs.add(f);
                // asked again too: an add-on that answered late on the game's page
                for (AddonEvents.Found f : AddonEvents.allLive(app, pool, 9000)) {
                    if (seen.contains(f.event.id)) continue;
                    if (AddonEvents.isGame(AddonEvents.nameOf(f) + " " + f.event.raw.optString("description", ""), h, aw, hs, as) && seen.add(f.event.id)) evs.add(f);
                }
                Trouble.note("PLAYER", "other add-ons for this game: " + evs.size() + " events");
                List<Stremio.Addon> installed = Stremio.installed(app);
                List<java.util.concurrent.Future<List<PlayVideo.Item>>> jobs = new ArrayList<>();
                // each event's sources from every add-on that gives sources for it, as Watch asks them: the add-on
                // listing the game often isn't the one with its sources (the owner, 2026-12-21: none came)
                for (final AddonEvents.Found f : evs) for (final Stremio.Addon a : installed) {
                    if (!a.serves("stream", f.event.type, f.event.id)) continue;
                    jobs.add(pool.submit(() -> {
                        List<PlayVideo.Item> got = new ArrayList<>();
                        for (Stremio.Stream x : Stremio.streams(a, f.event.type, f.event.id)) {
                            if (x.url.isEmpty()) continue;
                            // not as a channel: a channel's player has no Sources (the owner, 2026-12-21: picked, the bar lost them)
                            PlayVideo.Item it = new PlayVideo.Item(name, x.url, "", f.addon + "  ·  " + x.name.replace('\n', ' '), false, x.headers);
                            // under the listing add-on's name, so its chip says which of the game's events it is
                            it.addon = f.addon;
                            it.name = x.name;
                            it.desc = x.title;
                            got.add(it);
                        }
                        return got;
                    }));
                }
                for (java.util.concurrent.Future<List<PlayVideo.Item>> j : jobs) {
                    try {
                        more.addAll(j.get(12, java.util.concurrent.TimeUnit.SECONDS));
                    } catch (Exception ignored) {
                        // that add-on left out this time
                    }
                }
            } catch (RuntimeException e) {
                Trouble.caught("player-addons", e);
            } finally {
                pool.shutdownNow();
            }
            pv.runOnUiThread(() -> {
                widening = false;
                // none found: asked again the next time Sources opens
                if (!more.isEmpty()) widenedFor = key;
                if (pv.isFinishing()) return;
                if (!more.isEmpty()) PlayVideo.addSources(more);
                if ("sources".equals(open)) sources();
            });
        }, "player-addons").start();
    }

    void sources() {
        widenGame();
        final List<PlayVideo.Item> q = PlayVideo.queue();
        LinearLayout s = sheet(pv.getString(R.string.pc_sources), pv.episodeLine(), true);
        // the add-ons the sources came from: All, then each
        List<String> addons = new ArrayList<>();
        for (PlayVideo.Item it : q) if (!it.addon.isEmpty() && !addons.contains(it.addon)) addons.add(it.addon);
        if (sourceFilter != null && !addons.contains(sourceFilter)) sourceFilter = null;
        if (addons.size() > 1) {
            HorizontalScrollView hs = new HorizontalScrollView(pv);
            hs.setHorizontalScrollBarEnabled(false);
            LinearLayout chips = new LinearLayout(pv);
            chips.setPadding(0, Ui.dp(4), 0, Ui.dp(4));
            chips.addView(chip(pv.getString(R.string.ps_all), sourceFilter == null, () -> {
                sourceFilter = null;
                sources();
            }), wrap());
            for (final String a : addons) chips.addView(chip(a, a.equals(sourceFilter), () -> {
                sourceFilter = a;
                sources();
            }), gap(wrap(), 8, 0));
            hs.addView(chips);
            s.addView(hs, gap(fill(), 0, 12));
        }
        if (pv.gameLike()) {
            TextView hold = t(10.5f, Ui.semibold, Tint.main);
            hold.setText(R.string.multi_hold_hint);
            s.addView(hold, gap(fill(), 0, 10));
            if (widening) {
                TextView more = t(10.5f, Ui.medium, 0xCCFFFFFF);
                more.setText(R.string.ps_other_addons);
                s.addView(more, gap(fill(), 0, 6));
            }
        }
        LinearLayout cards = column();
        View first = null;
        // the locked ones (🔒, premium not paid for) at the bottom (the owner, 2026-12-21)
        List<Integer> shown = new ArrayList<>(), shut = new ArrayList<>();
        for (int i = 0; i < q.size(); i++) (PlayVideo.locked(q.get(i)) ? shut : shown).add(i);
        shown.addAll(shut);
        for (final int i : shown) {
            final PlayVideo.Item it = q.get(i);
            if (sourceFilter != null && !sourceFilter.equals(it.addon)) continue;
            final int k = i;
            final boolean current = i == pv.at;
            final LinearLayout card = column();
            card.setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(12), Ui.dp(10));
            TextView n = t(13, Ui.bold, 0xFFFFFFFF);
            String nm = it.name.isEmpty() ? it.kicker : it.name.replace('\n', ' ');
            Progress.Entry w = PlayVideo.watching;
            // a source that says nothing of itself (the IPTV's own versions) is never marked: every one matched
            // (the owner, 2026-12-23: LAST PLAYED on all of them)
            boolean last = w != null && !(it.addon.isEmpty() && it.desc.isEmpty()) && PlayVideo.playedLast(pv, w.videoId, w.metaId, it.addon, it.desc, it.pack);
            n.setText(last ? PlayVideo.lastTag(nm) : nm);
            n.setMaxLines(2);
            n.setEllipsize(TextUtils.TruncateAt.END);
            card.addView(n, fill());
            if (!it.desc.isEmpty()) {
                TextView d = t(10.5f, Ui.regular, 0xCCFFFFFF);
                d.setText(it.desc.trim());
                d.setMaxLines(4);
                d.setEllipsize(TextUtils.TruncateAt.END);
                d.setLineSpacing(Ui.dpf(2), 1f);
                card.addView(d, gap(fill(), 0, 6));
            }
            List<String> tags = badges(nm + " " + it.desc, it.bytes);
            if (!tags.isEmpty()) {
                FlowRow row = new FlowRow(pv);
                for (String tg : tags) row.addView(badge(tg));
                card.addView(row, gap(fill(), 0, 7));
            }
            paintCard(card, current, false);
            clickable(card, () -> {
                close();
                pv.switchSource(k);
            });
            // a game: hold OK on a source to watch it in Multi (the owner, 2026-12-07)
            if (pv.gameLike()) card.setOnLongClickListener(v -> {
                close();
                pv.toMulti(k);
                return true;
            });
            card.setOnFocusChangeListener((v, has) -> paintCard(card, current, has));
            cards.addView(card, gap(fill(), 0, cards.getChildCount() == 0 ? 0 : 7));
            if (current || first == null) first = card;
        }
        s.addView(scroll(cards), gap(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f), 0, 16));
        showSheet("sources", s, first);
    }

    private TextView badge(String text) {
        TextView b = t(9, Ui.bold, 0xFFFFFFFF);
        b.setText(text);
        b.setSingleLine(true);
        b.setPadding(Ui.dp(5), Ui.dp(2), Ui.dp(5), Ui.dp(2));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(Ui.dpf(5));
        g.setStroke(Ui.dp(1), 0xB3FFFFFF);
        b.setBackground(g);
        return b;
    }

    private static final String[][] TAGS = {
            {"(?i)\\b(2160p|4k|uhd)\\b", "4K"}, {"(?i)\\b1440p\\b", "1440p"}, {"(?i)\\b1080p\\b", "1080p"}, {"(?i)\\b720p\\b", "720p"}, {"(?i)\\b480p\\b", "480p"},
            {"(?i)\\bremux\\b", "Remux"}, {"(?i)\\bblu-?ray\\b", "BluRay"}, {"(?i)\\bweb-?dl\\b", "WebDL"}, {"(?i)\\bweb-?rip\\b", "WebRip"}, {"(?i)\\bhdtv\\b", "HDTV"},
            {"(?i)\\b(dv|dovi|dolby ?vision)\\b", "DV"}, {"(?i)\\bhdr10\\+", "HDR10+"}, {"(?i)\\bhdr(10)?\\b", "HDR"}, {"(?i)\\bsdr\\b", "SDR"},
            {"(?i)\\b(hevc|[hx]\\.?265)\\b", "HEVC"}, {"(?i)\\b(avc|[hx]\\.?264)\\b", "H.264"}, {"(?i)\\bav1\\b", "AV1"},
            {"(?i)\\batmos\\b", "Atmos"}, {"(?i)\\btrue-?hd\\b", "TrueHD"}, {"(?i)\\bdts-?hd( ?ma)?\\b", "DTS-HD"}, {"(?i)\\bdts(?!-?hd)\\b", "DTS"},
            {"(?i)\\b(ddp|dd\\+|e-?ac-?3|digital\\+)", "Digital+"}, {"(?i)\\b(dd|ac-?3)\\b(?!\\+)", "Digital"}, {"(?i)\\baac\\b", "AAC"},
            {"\\b7\\.1\\b", "7.1"}, {"\\b5\\.1\\b", "5.1"}};
    private static final Pattern SIZE = Pattern.compile("(?i)(\\d+(?:[.,]\\d+)?)\\s*(GB|MB)\\b");

    /** What the source's name and description say about it, as Nuvio's little tags: 1080p, Remux, HEVC, 5.1, size. */
    /** As below, the size the add-on gives for the file itself when it gives one (a pack's episode, not the pack). */
    static List<String> badges(String text, long bytes) {
        List<String> out = badges(text);
        if (bytes <= 0) return out;
        for (int i = out.size() - 1; i >= 0; i--) if (out.get(i).endsWith(" GB") || out.get(i).endsWith(" MB")) out.remove(i);
        double g = bytes / 1073741824.0;
        out.add(g >= 1 ? String.format(Locale.ROOT, "%.2f GB", g) : String.format(Locale.ROOT, "%d MB", Math.round(bytes / 1048576.0)));
        return out;
    }

    static List<String> badges(String text) {
        List<String> out = new ArrayList<>();
        for (String[] t : TAGS) {
            if (out.contains(t[1])) continue;
            if (t[1].equals("HDR") && out.contains("HDR10+")) continue;
            if (Pattern.compile(t[0]).matcher(text).find()) out.add(t[1]);
        }
        Matcher m = SIZE.matcher(text);
        String size = null;
        double least = -1;
        // the smallest size named is the file's ("183 MB / 29 GB": the episode, then its season's pack)
        while (m.find()) {
            double v = Double.parseDouble(m.group(1).replace(',', '.'));
            double g = m.group(2).toUpperCase(Locale.ROOT).startsWith("M") ? v / 1024 : v;
            if (g > 0 && (least < 0 || g < least)) {
                least = g;
                size = m.group(1) + " " + m.group(2).toUpperCase(Locale.ROOT);
            }
        }
        if (size != null) out.add(size);
        return out;
    }

    /** Badges side by side, onto the next line when the card is full. */
    static final class FlowRow extends ViewGroup {
        FlowRow(android.content.Context c) {
            super(c);
        }

        @Override
        protected void onMeasure(int ws, int hs) {
            int max = MeasureSpec.getSize(ws), x = 0, y = 0, line = 0, g = Ui.dp(5);
            for (int i = 0; i < getChildCount(); i++) {
                View c = getChildAt(i);
                c.measure(MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                if (x > 0 && x + c.getMeasuredWidth() > max) {
                    x = 0;
                    y += line + g;
                    line = 0;
                }
                x += c.getMeasuredWidth() + g;
                line = Math.max(line, c.getMeasuredHeight());
            }
            setMeasuredDimension(max, y + line);
        }

        /** Each full line spread across the whole width (Movies' grid: no empty band at the right). */
        boolean justify;

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int max = r - l, x = 0, y = 0, line = 0, g = Ui.dp(5);
            if (justify) {
                int pl = getPaddingLeft(), avail = max - pl - getPaddingRight(), i = 0, yy = getPaddingTop();
                while (i < getChildCount()) {
                    int j = i, w = 0, h = 0;
                    while (j < getChildCount() && (j == i || w + g + getChildAt(j).getMeasuredWidth() <= avail)) {
                        w += (j == i ? 0 : g) + getChildAt(j).getMeasuredWidth();
                        h = Math.max(h, getChildAt(j).getMeasuredHeight());
                        j++;
                    }
                    int n = j - i;
                    float gap = j < getChildCount() && n > 1 ? g + (avail - w) / (float) (n - 1) : g;
                    float xx = pl;
                    for (int k = i; k < j; k++) {
                        View c = getChildAt(k);
                        c.layout(Math.round(xx), yy, Math.round(xx) + c.getMeasuredWidth(), yy + c.getMeasuredHeight());
                        xx += c.getMeasuredWidth() + gap;
                    }
                    yy += h + g;
                    i = j;
                }
                return;
            }
            for (int i = 0; i < getChildCount(); i++) {
                View c = getChildAt(i);
                if (x > 0 && x + c.getMeasuredWidth() > max) {
                    x = 0;
                    y += line + g;
                    line = 0;
                }
                c.layout(x, y, x + c.getMeasuredWidth(), y + c.getMeasuredHeight());
                x += c.getMeasuredWidth() + g;
                line = Math.max(line, c.getMeasuredHeight());
            }
        }
    }

    private int season = -1;

    void episodes() {
        final List<Stremio.Video> vs = pv.series;
        if (vs == null || vs.isEmpty()) return;
        String nowId = pv.watching != null ? pv.watching.videoId : "";
        List<Integer> seasons = new ArrayList<>();
        int nowSeason = -1;
        for (Stremio.Video v : vs) {
            if (!seasons.contains(v.season)) seasons.add(v.season);
            if (v.id.equals(nowId)) nowSeason = v.season;
        }
        java.util.Collections.sort(seasons, (a, b) -> a == 0 ? 1 : b == 0 ? -1 : a - b);
        if (season < 0 || !seasons.contains(season)) season = nowSeason >= 0 ? nowSeason : seasons.get(0);
        // as Lumen on a PC: the season as the title, short chips, the one playing filled orange (owner, 2026-12-02)
        LinearLayout s = sheet(season == 0 ? pv.getString(R.string.ps_specials) : pv.getString(R.string.ps_season, season), null, false);
        HorizontalScrollView hs = new HorizontalScrollView(pv);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = new LinearLayout(pv);
        chips.setPadding(0, Ui.dp(4), 0, Ui.dp(4));
        View seasonChip = null;
        for (final int se : seasons) {
            View c = chip(se == 0 ? pv.getString(R.string.ps_specials) : "S" + se, se == season, () -> {
                season = se;
                episodes();
            });
            chips.addView(c, gap(wrap(), chips.getChildCount() == 0 ? 0 : 8, 0));
            if (se == season) seasonChip = c;
        }
        hs.addView(chips);
        s.addView(hs, gap(fill(), 0, 12));
        // the season you're in shown, not scrolled out of sight
        final View inSeason = seasonChip;
        if (inSeason != null) hs.post(() -> hs.scrollTo(Math.max(0, inSeason.getLeft() - Ui.dp(8)), 0));
        LinearLayout cards = column();
        View first = null;
        for (final Stremio.Video v : vs) {
            if (v.season != season) continue;
            final boolean current = v.id.equals(nowId);
            final LinearLayout card = new LinearLayout(pv);
            card.setPadding(Ui.dp(10), Ui.dp(10), Ui.dp(12), Ui.dp(10));
            FrameLayout pic = new FrameLayout(pv);
            ImageView img = new ImageView(pv);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            img.setBackground(box(0xFF2E3138, 0, 8));
            img.setClipToOutline(true);
            pic.addView(img, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            if (!v.thumbnail.isEmpty()) pv.art.into(img, v.thumbnail, Ui.dp(104));
            TextView se = t(10.5f, Ui.bold, 0xFFFFFFFF);
            se.setText("S" + v.season + " E" + v.episode);
            se.setPadding(Ui.dp(5), Ui.dp(2), Ui.dp(5), Ui.dp(2));
            se.setBackground(box(0xB3000000, 0, 4));
            FrameLayout.LayoutParams sl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START);
            sl.setMargins(Ui.dp(6), 0, 0, Ui.dp(6));
            pic.addView(se, sl);
            // watched: ✓ and a full blue line; begun: the line as far as it went (as on its page, owner 2026-12-01)
            long[] w = Seen.of(pv, v.id);
            boolean done = Seen.done(w);
            if (done) {
                ImageView ok = new ImageView(pv);
                ok.setImageResource(R.drawable.mi_check);
                ok.setColorFilter(0xFFFFFFFF);
                ok.setPadding(Ui.dp(2), Ui.dp(2), Ui.dp(2), Ui.dp(2));
                ok.setBackground(box(Tint.main, 0, 9));
                FrameLayout.LayoutParams ol = new FrameLayout.LayoutParams(Ui.dp(18), Ui.dp(18), Gravity.TOP | Gravity.END);
                ol.setMargins(0, Ui.dp(5), Ui.dp(5), 0);
                pic.addView(ok, ol);
            }
            if (w != null && w[1] > 0) {
                float part = done ? 1f : Math.max(0.04f, Math.min(1f, (float) w[0] / w[1]));
                View track = new View(pv);
                track.setBackgroundColor(0x66000000);
                pic.addView(track, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(3), Gravity.BOTTOM));
                View fillLine = new View(pv);
                fillLine.setBackgroundColor(Tint.main);
                pic.addView(fillLine, new FrameLayout.LayoutParams(Math.round(Ui.dp(104) * part), Ui.dp(3), Gravity.BOTTOM | Gravity.START));
            }
            card.addView(pic, new LinearLayout.LayoutParams(Ui.dp(104), Ui.dp(60)));
            LinearLayout txt = column();
            TextView n = t(12.5f, Ui.bold, 0xFFFFFFFF);
            n.setText(v.title.isEmpty() ? pv.getString(R.string.ps_episode_n, v.episode) : v.episode + ". " + v.title);
            n.setMaxLines(2);
            n.setEllipsize(TextUtils.TruncateAt.END);
            txt.addView(n, fill());
            if (current) {
                TextView pl = t(10.5f, Ui.semibold, 0xFFFFFFFF);
                pl.setText(R.string.ep_playing);
                txt.addView(pl, gap(fill(), 0, 3));
            }
            String date = day(v.released);
            if (!date.isEmpty()) {
                TextView d = t(10.5f, Ui.regular, 0xCCFFFFFF);
                d.setText(date);
                txt.addView(d, gap(fill(), 0, 4));
            }
            if (!v.overview.isEmpty()) {
                TextView o = t(10.5f, Ui.regular, 0xE6FFFFFF);
                o.setText(v.overview);
                o.setMaxLines(2);
                o.setEllipsize(TextUtils.TruncateAt.END);
                txt.addView(o, gap(fill(), 0, 4));
            }
            card.addView(txt, gap(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f), 12, 0));
            paintEpisode(card, current, false);
            clickable(card, () -> {
                if (current) {
                    close();
                    return;
                }
                pv.playEpisode(v);
            });
            card.setOnFocusChangeListener((x, has) -> paintEpisode(card, current, has));
            cards.addView(card, gap(fill(), 0, cards.getChildCount() == 0 ? 0 : 7));
            if (current || first == null) first = card;
        }
        s.addView(scroll(cards), gap(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f), 0, 16));
        showSheet("episodes", s, open.equals("episodes") && seasonChip != null ? seasonChip : first);
    }

    private static String day(String iso) {
        if (iso == null || iso.length() < 10) return "";
        try {
            java.text.SimpleDateFormat in = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
            in.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
            java.util.Date d = in.parse(iso.substring(0, 10));
            java.text.DateFormat out = java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG);
            out.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
            return d == null ? "" : out.format(d);
        } catch (java.text.ParseException e) {
            return "";
        }
    }

    void info() {
        LinearLayout s = sheet(pv.getString(R.string.ps_info), pv.episodeLine(), false);
        LinearLayout rows = column();
        Format video = null, sound = null;
        for (Tracks.Group g : pv.player.getCurrentTracks().getGroups()) {
            for (int i = 0; i < g.length; i++) {
                if (!g.isTrackSelected(i)) continue;
                if (g.getType() == C.TRACK_TYPE_VIDEO && video == null) video = g.getTrackFormat(i);
                if (g.getType() == C.TRACK_TYPE_AUDIO && sound == null) sound = g.getTrackFormat(i);
            }
        }
        PlayVideo.Item it = pv.current();
        infoRow(rows, R.string.pc_sources, it.name.isEmpty() ? it.kicker : it.name.replace('\n', ' ') + (it.addon.isEmpty() ? "" : "  ·  " + it.addon));
        if (video != null) {
            StringBuilder b = new StringBuilder();
            if (video.width > 0) b.append(video.width).append(" × ").append(video.height);
            String codec = videoName(video.sampleMimeType);
            if (!codec.isEmpty()) b.append(b.length() > 0 ? "  ·  " : "").append(codec);
            if (video.frameRate > 0) b.append("  ·  ").append(String.format(Locale.ROOT, "%.3g fps", video.frameRate));
            if (video.bitrate > 0) b.append("  ·  ").append(String.format(Locale.ROOT, "%.1f Mb/s", video.bitrate / 1e6));
            infoRow(rows, R.string.ps_video, b.toString());
        }
        if (sound != null) {
            String lang = PlayerSubs.key(sound.language);
            infoRow(rows, R.string.pc_audio, audioName(sound) + (lang.isEmpty() ? "" : "  ·  " + PlayerSubs.name(pv, lang)));
        }
        List<String> tags = badges(it.name + " " + it.desc, it.bytes);
        for (String tg : tags) if (tg.endsWith("GB") || tg.endsWith("MB")) infoRow(rows, R.string.ps_size, tg);
        View first = rows.getChildCount() > 0 ? rows.getChildAt(0) : null;
        s.addView(scroll(rows), gap(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f), 0, 16));
        showSheet("info", s, first);
    }

    private static String videoName(String mime) {
        if (mime == null) return "";
        switch (mime) {
            case "video/avc": return "H.264";
            case "video/hevc": return "HEVC";
            case "video/av01": return "AV1";
            case "video/x-vnd.on2.vp9": return "VP9";
            case "video/dolby-vision": return "Dolby Vision";
            case "video/mpeg2": return "MPEG-2";
            default: return "";
        }
    }

    private void infoRow(LinearLayout rows, int label, String value) {
        if (value == null || value.isEmpty()) return;
        final LinearLayout r = column();
        r.setPadding(Ui.dp(16), Ui.dp(12), Ui.dp(16), Ui.dp(12));
        TextView l = t(12.5f, Ui.semibold, TEXT2);
        l.setText(label);
        r.addView(l, fill());
        TextView v = t(15, Ui.medium, 0xFFFFFFFF);
        v.setText(value);
        r.addView(v, gap(fill(), 0, 5));
        paintCard(r, false, false);
        r.setFocusable(true);
        r.setOnFocusChangeListener((x, has) -> paintCard(r, false, has));
        rows.addView(r, gap(fill(), 0, rows.getChildCount() == 0 ? 0 : 8));
    }
}
