package app.lumen.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Layout;
import android.text.TextPaint;
import android.util.TypedValue;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Subtitles for the film player: which languages are listed (Settings → Movies, as Vesper's
 * Subtitle languages: only the ones chosen, in their order, and at most so many from the add-ons
 * per language), how they look (the Style column), an add-on's file read here (SRT, VTT) so it
 * can be moved earlier or later, and the text drawn with an outline.
 */
final class PlayerSubs {
    private PlayerSubs() { }

    // ---- languages -------------------------------------------------------------------------------

    /** The languages chosen, in order ("en,es-419,es"); none chosen lists every language. */
    static final String LANGS = "sub_langs";
    /** At most this many add-on subtitles per language; 0 lists all. */
    static final String MOST = "sub_most";
    /** The languages Settings offers, the usual ones first. */
    static final String[] CHOICES = {"en", "es", "es-419", "pt", "pt-BR", "fr", "de", "it", "ja", "ko", "zh", "ru", "ar", "hi", "tr", "pl",
            "nl", "sv", "no", "da", "fi", "el", "he", "cs", "hu", "ro", "uk", "th", "vi", "id", "ms", "hr", "sr", "bg"};

    static List<String> chosen(Context c) {
        String s = Prefs.of(c).getString(LANGS, "");
        List<String> out = new ArrayList<>();
        for (String x : s.split(",")) if (!x.trim().isEmpty()) out.add(x.trim());
        return out;
    }

    static void choose(Context c, List<String> langs) {
        StringBuilder b = new StringBuilder();
        for (String x : langs) b.append(b.length() > 0 ? "," : "").append(x);
        Prefs.of(c).edit().putString(LANGS, b.toString()).apply();
    }

    static int most(Context c) {
        return Prefs.of(c).getInt(MOST, 0);
    }

    private static final Map<String, String> TO2 = new HashMap<>();

    static {
        for (String two : Locale.getISOLanguages()) {
            try {
                TO2.put(new Locale(two).getISO3Language(), two);
            } catch (RuntimeException ignored) {
            }
        }
        String[][] older = {{"fre", "fr"}, {"ger", "de"}, {"chi", "zh"}, {"dut", "nl"}, {"cze", "cs"}, {"gre", "el"}, {"rum", "ro"}, {"per", "fa"},
                {"alb", "sq"}, {"arm", "hy"}, {"baq", "eu"}, {"bur", "my"}, {"geo", "ka"}, {"ice", "is"}, {"mac", "mk"}, {"mao", "mi"}, {"may", "ms"},
                {"slo", "sk"}, {"tib", "bo"}, {"wel", "cy"}, {"scc", "sr"}, {"scr", "hr"}, {"iw", "he"}, {"in", "id"}, {"nob", "no"}, {"nb", "no"}};
        for (String[] o : older) TO2.put(o[0], o[1]);
    }

    /** A track's or an add-on's language as one key ("en", "es-419", "pt-BR"); "" when it says none. */
    static String key(String code) {
        if (code == null) return "";
        String c = code.trim().toLowerCase(Locale.ROOT).replace('_', '-');
        if (c.isEmpty() || c.equals("und") || c.equals("unknown") || c.equals("mis") || c.equals("zxx")) return "";
        switch (c) {
            case "pob": case "pb": case "pt-br": case "por-br": case "ptbr": return "pt-BR";
            case "spl": case "ea": case "es-la": case "spa-la": case "es-419": case "lat": case "es-mx": case "es-us": case "es-ar": case "es-co": case "es-cl": return "es-419";
            default: break;
        }
        String[] p = c.split("-", 2);
        String base = p[0];
        if (base.length() == 3 && TO2.containsKey(base)) base = TO2.get(base);
        else if (base.length() > 3) {
            // a name instead of a code ("English", "Español")
            String byName = byName(c);
            return byName != null ? byName : "";
        }
        if (TO2.containsKey(base)) base = TO2.get(base);
        if (p.length > 1) {
            String r = p[1];
            if (base.equals("es") && !r.equals("es")) return "es-419";
            if (base.equals("pt") && r.equals("br")) return "pt-BR";
        }
        return base;
    }

    /** A language named in words ("English SDH", "Español latino"): its key, or null. */
    static String byName(String words) {
        if (words == null) return null;
        String w = " " + words.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}]+", " ") + " ";
        if (w.contains(" latino ") || w.contains(" latin american ") || w.contains(" latinoamerica")) return "es-419";
        if (w.contains(" brazil") || w.contains(" brasil")) return "pt-BR";
        for (String k : CHOICES) {
            Locale l = locale(k);
            String en = l.getDisplayLanguage(Locale.ENGLISH).toLowerCase(Locale.ROOT), own = l.getDisplayLanguage(l).toLowerCase(Locale.ROOT);
            if ((!en.isEmpty() && w.contains(" " + en + " ")) || (!own.isEmpty() && w.contains(" " + own + " "))) return k.contains("-") ? k.substring(0, 2) : k;
        }
        return null;
    }

    private static Locale locale(String key) {
        String[] p = key.split("-", 2);
        return p.length > 1 ? new Locale(p[0], p[1]) : new Locale(p[0]);
    }

    /** A key's name, in the TV's language: "Español (Latinoamérica)". */
    static String name(Context c, String key) {
        if (key == null || key.isEmpty()) return c.getString(R.string.ps_unknown);
        Locale l = locale(key);
        String n = key.contains("-") ? l.getDisplayName() : l.getDisplayLanguage();
        if (n.isEmpty() || n.equalsIgnoreCase(key)) return key.toUpperCase(Locale.ROOT);
        return n.substring(0, 1).toUpperCase(Locale.getDefault()) + n.substring(1);
    }

    /** Keys in listing order: the chosen ones in their order (only them when any are), else the TV's first, then by name. */
    static List<String> order(final Context c, java.util.Collection<String> present) {
        List<String> want = chosen(c);
        List<String> out = new ArrayList<>();
        if (!want.isEmpty()) {
            // "es" takes "es-419" and "es-ES" too: Spanish chosen, Latin American Spanish shows (owner, 2026-12-01)
            for (String k : want) {
                if (present.contains(k) && !out.contains(k)) out.add(k);
                for (String x : present) if (x.startsWith(k + "-") && !out.contains(x) && !want.contains(x)) out.add(x);
            }
            return out;
        }
        final String mine = Locale.getDefault().getLanguage();
        List<String> rest = new ArrayList<>();
        for (String k : present) if (!k.isEmpty()) rest.add(k);
        Collections.sort(rest, (a, b) -> {
            boolean ma = a.startsWith(mine), mb = b.startsWith(mine);
            if (ma != mb) return ma ? -1 : 1;
            return name(c, a).compareToIgnoreCase(name(c, b));
        });
        out.addAll(rest);
        if (present.contains("")) out.add("");
        return out;
    }

    // ---- how they look ---------------------------------------------------------------------------

    /** The swatches, as Nuvio's: white, yellow, cyan, red, mint, purple, orange, green, blue, black. */
    static final int[] COLORS = {0xFFFFFFFF, 0xFFFFD600, 0xFF00E5FF, 0xFFFF5A5F, 0xFF00E676, 0xFF9B59B6, 0xFFFF7A1A, 0xFF22C55E, 0xFF3D7EFF, 0xFF000000};
    static final int[] FONT_NAMES = {R.string.ps_font_default, R.string.ps_font_medium, R.string.ps_font_serif, R.string.ps_font_mono, R.string.ps_font_condensed};
    static final int SIZE_MIN = 14, SIZE_MAX = 56, SIZE_DEFAULT = 26;

    /** How far the subtitles go down (below where they sit by default) and up, in steps of 1% of the screen. */
    static final int POS_MIN = -5, POS_MAX = 30;

    static final class Style {
        int delay, font, size = SIZE_DEFAULT, color, alpha = 100, bg = 9, bgAlpha, outlineColor = 9;
        boolean bold, outline = true;
        /** How thick the outline is: 0 none, 1 thin, 2 medium, 3 thick; how far up the picture, in percent (0: the bottom). */
        int edge = 2, pos;

        Typeface face() {
            Typeface base;
            switch (font) {
                case 1: base = Typeface.create("sans-serif-medium", Typeface.NORMAL); break;
                case 2: base = Typeface.SERIF; break;
                case 3: base = Typeface.MONOSPACE; break;
                case 4: base = Typeface.create("sans-serif-condensed", Typeface.NORMAL); break;
                default: base = Ui.semibold != null ? Ui.semibold : Typeface.DEFAULT; break;
            }
            return bold ? Typeface.create(base, Typeface.BOLD) : base;
        }
    }

    static Style style(Context c) {
        SharedPreferences p = Prefs.of(c);
        Style s = new Style();
        s.delay = p.getInt("sub_delay", 0);
        s.font = p.getInt("sub_font", 0);
        s.size = p.getInt("sub_size", SIZE_DEFAULT);
        s.bold = p.getBoolean("sub_bold", false);
        s.color = p.getInt("sub_color", 0);
        s.alpha = p.getInt("sub_alpha", 100);
        s.bg = p.getInt("sub_bg", 9);
        s.bgAlpha = p.getInt("sub_bg_alpha", 0);
        s.outline = p.getBoolean("sub_outline", true);
        s.outlineColor = p.getInt("sub_outline_color", 9);
        s.edge = p.getInt("sub_edge", s.outline ? 2 : 0);
        if (!s.outline) s.edge = 0;
        s.pos = p.getInt("sub_pos", 0);
        return s;
    }

    /** Everything about subtitles back to how it started (Settings → Player → Reset). */
    static void reset(Context c) {
        SharedPreferences.Editor e = Prefs.of(c).edit();
        for (String k : new String[]{"sub_delay", "sub_font", "sub_size", "sub_bold", "sub_color", "sub_alpha", "sub_bg", "sub_bg_alpha", "sub_outline", "sub_outline_color", "sub_edge", "sub_pos"}) e.remove(k);
        e.apply();
    }

    static void save(Context c, Style s) {
        Prefs.of(c).edit().putInt("sub_delay", s.delay).putInt("sub_font", s.font).putInt("sub_size", s.size).putBoolean("sub_bold", s.bold)
                .putInt("sub_color", s.color).putInt("sub_alpha", s.alpha).putInt("sub_bg", s.bg).putInt("sub_bg_alpha", s.bgAlpha)
                .putBoolean("sub_outline", s.outline).putInt("sub_outline_color", s.outlineColor)
                .putInt("sub_edge", s.outline ? Math.max(1, s.edge) : 0).putInt("sub_pos", s.pos).apply();
    }

    static int withAlpha(int color, int percent) {
        return (Math.max(0, Math.min(255, Math.round(percent * 2.55f))) << 24) | (color & 0xFFFFFF);
    }

    /** {@code t} drawn as {@code s} says. */
    static void apply(Style s, Outlined t) {
        t.setTypeface(s.face());
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, s.size);
        t.setTextColor(withAlpha(COLORS[s.color % COLORS.length], s.alpha));
        t.outline = s.outline && s.edge > 0 ? withAlpha(COLORS[s.outlineColor % COLORS.length], s.alpha) : 0;
        t.edge = s.edge <= 1 ? 13f : s.edge == 2 ? 7f : 4.5f;
        t.setShadowLayer(s.outline ? 0 : Ui.dpf(3), 0, s.outline ? 0 : Ui.dpf(1), s.outline ? 0 : 0xCC000000);
        if (s.bgAlpha > 0) {
            GradientDrawable g = new GradientDrawable();
            g.setColor(withAlpha(COLORS[s.bg % COLORS.length], s.bgAlpha));
            g.setCornerRadius(Ui.dpf(4));
            t.setBackground(g);
            t.setPadding(Ui.dp(10), Ui.dp(3), Ui.dp(10), Ui.dp(3));
        } else {
            t.setBackground(null);
            t.setPadding(Ui.dp(6), 0, Ui.dp(6), 0);
        }
        t.invalidate();
    }

    /** Subtitle text with an outline around the letters, drawn under the letters themselves. */
    static final class Outlined extends TextView {
        int outline;
        /** The outline's width: the letters' size over this. */
        float edge = 7f;

        Outlined(Context c) {
            super(c);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            Layout l = getLayout();
            if (outline != 0 && l != null && getText().length() > 0) {
                TextPaint p = getPaint();
                int was = p.getColor();
                Paint.Style st = p.getStyle();
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeJoin(Paint.Join.ROUND);
                p.setStrokeWidth(Math.max(1.5f, getTextSize() / edge));
                p.setColor(outline);
                canvas.save();
                canvas.translate(getCompoundPaddingLeft(), getExtendedPaddingTop());
                l.draw(canvas);
                canvas.restore();
                p.setStyle(st);
                p.setStrokeWidth(0);
                p.setColor(was);
            }
            super.onDraw(canvas);
        }
    }

    // ---- an add-on's file, read here ---------------------------------------------------------------

    static final class Line {
        final long from, to;
        final String text;

        Line(long from, long to, String text) {
            this.from = from;
            this.to = to;
            this.text = text;
        }
    }

    private static final Pattern TIME = Pattern.compile("(?:(\\d+):)?(\\d{1,2}):(\\d{2})[,.](\\d{1,3})\\s*-->\\s*(?:(\\d+):)?(\\d{1,2}):(\\d{2})[,.](\\d{1,3})");

    /** The file at {@code url}, read as SRT or VTT; null when it is neither (ASS goes to the player). */
    static List<Line> load(String url) throws IOException {
        HttpURLConnection h = PlayNet.open(url, null, 20_000);
        byte[] raw;
        try (InputStream in = h.getInputStream()) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                b.write(buf, 0, n);
                if (b.size() > 6 << 20) break;
            }
            raw = b.toByteArray();
        } finally {
            h.disconnect();
        }
        if (raw.length > 2 && (raw[0] & 0xFF) == 0x1F && (raw[1] & 0xFF) == 0x8B) {
            try (InputStream z = new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(raw))) {
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int n;
                while ((n = z.read(buf)) > 0) b.write(buf, 0, n);
                raw = b.toByteArray();
            }
        }
        return parse(decode(raw));
    }

    /** UTF-8 when it is, else Windows-1252 (many Spanish files are). */
    static String decode(byte[] raw) {
        int start = raw.length >= 3 && (raw[0] & 0xFF) == 0xEF && (raw[1] & 0xFF) == 0xBB && (raw[2] & 0xFF) == 0xBF ? 3 : 0;
        try {
            return Charset.forName("UTF-8").newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(raw, start, raw.length - start)).toString();
        } catch (CharacterCodingException e) {
            return new String(raw, Charset.forName("windows-1252"));
        }
    }

    static List<Line> parse(String s) {
        String[] lines = s.replace("\r\n", "\n").replace('\r', '\n').split("\n");
        List<Line> out = new ArrayList<>();
        for (int i = 0; i < lines.length; i++) {
            Matcher m = TIME.matcher(lines[i]);
            if (!m.find()) continue;
            long from = ms(m.group(1), m.group(2), m.group(3), m.group(4)), to = ms(m.group(5), m.group(6), m.group(7), m.group(8));
            StringBuilder t = new StringBuilder();
            int j = i + 1;
            for (; j < lines.length && !lines[j].trim().isEmpty(); j++) {
                if (TIME.matcher(lines[j]).find()) break;
                String x = clean(lines[j]);
                if (!x.isEmpty()) t.append(t.length() > 0 ? "\n" : "").append(x);
            }
            i = j - 1;
            if (t.length() > 0 && to > from) out.add(new Line(from, to, t.toString()));
        }
        if (out.isEmpty()) return null;
        Collections.sort(out, (a, b) -> Long.compare(a.from, b.from));
        return out;
    }

    private static long ms(String h, String m, String s, String f) {
        String frac = (f + "00").substring(0, 3);
        return ((h != null ? Long.parseLong(h) : 0) * 3600 + Long.parseLong(m) * 60 + Long.parseLong(s)) * 1000 + Long.parseLong(frac);
    }

    private static String clean(String x) {
        return x.replaceAll("<[^>]*>", "").replaceAll("\\{\\\\[^}]*\\}", "").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&nbsp;", " ").replace("&quot;", "\"").trim();
    }

    /** The text showing at {@code t}, or "". */
    static String at(List<Line> all, long t) {
        if (all == null || all.isEmpty()) return "";
        int lo = 0, hi = all.size() - 1, last = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (all.get(mid).from <= t) {
                last = mid;
                lo = mid + 1;
            } else hi = mid - 1;
        }
        if (last < 0) return "";
        StringBuilder b = new StringBuilder();
        for (int i = last; i >= 0 && i > last - 8; i--) {
            Line l = all.get(i);
            if (l.from <= t && t < l.to) b.insert(0, b.length() > 0 ? l.text + "\n" : l.text);
        }
        return b.toString();
    }

    /** Keeps only {@code most} per language (0: all), in their order. */
    static List<String[]> trim(List<String[]> subs, int most) {
        if (most <= 0) return subs;
        Map<String, Integer> n = new HashMap<>();
        List<String[]> out = new ArrayList<>();
        for (String[] x : subs) {
            String k = key(x[1]);
            int had = n.containsKey(k) ? n.get(k) : 0;
            if (had >= most) continue;
            n.put(k, had + 1);
            out.add(x);
        }
        return out;
    }

    static List<String> list(String... x) {
        return new ArrayList<>(Arrays.asList(x));
    }
}
