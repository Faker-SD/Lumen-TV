package app.lumen.tv;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Settings → Movies → Media, as Vesper's: which of the add-ons' sources are kept and in what order
 * (best quality up to, the smallest and biggest file, no CAM copies, no HEVC or Dolby Vision, at
 * most so many of each quality per add-on), and what Watch does with them (try the first add-on's,
 * the best one, or show the list).
 */
final class SourceRules {
    private SourceRules() { }

    static final String AUTOPLAY = "src_autoplay", CLICK = "film_click", MAX_Q = "src_max_q", AUDIO = "src_audio", SMALLER = "src_smaller",
            RES_OK = "src_res_ok", FIRST_Q = "src_first_q",
            PER_Q = "src_per_quality", MIN_GB = "src_min_gb10", MAX_GB = "src_max_gb", NO_CAM = "src_no_cam", NO_HEVC = "src_no_hevc", NO_DV = "src_no_dv";

    private static final Pattern CAM = Pattern.compile("(?i)\\b(cam|camrip|hdcam|ts|telesync|hdts|tc|telecine|scr|screener|dvdscr|hdtc)\\b");
    private static final Pattern HEVC = Pattern.compile("(?i)\\b(hevc|[hx]\\.?265)\\b");
    private static final Pattern DV = Pattern.compile("(?i)\\b(dv|dovi|dolby ?vision)\\b");
    private static final Pattern SIZE = Pattern.compile("(?i)(\\d+(?:[.,]\\d+)?)\\s*(GB|MB|GiB|MiB)\\b");

    /** Autoplay's "First add-on, best quality": the first add-on's, its sharpest first, however long it takes to open. */
    static final String FIRST_BEST = "firstbest";

    private static final Pattern WAITS = Pattern.compile("(?i)⏳|⬇|uncached|not cached|download");

    /**
     * Which of two of one add-on's sources goes first by "First add-on, best quality" (the owner, 2026-12-26: his first
     * add-on had a 4K and its 1080p played): one still to be fetched by the debrid service last, then one in another
     * language than asked, then the sharpest. 0: as the add-on had them.
     */
    static int sharper(String a, String b, String lang) {
        boolean wa = WAITS.matcher(a).find(), wb = WAITS.matcher(b).find();
        if (wa != wb) return wa ? 1 : -1;
        if (!lang.isEmpty()) {
            boolean oa = another(a, lang), ob = another(b, lang);
            if (oa != ob) return oa ? 1 : -1;
        }
        return quality(b) - quality(a);
    }

    /** Its debrid service hasn't got it yet: opening it would start fetching it. */
    static boolean waits(Stremio.Stream x) {
        return WAITS.matcher(text(x)).find();
    }

    /** It names a language, and not {@code lang}; one that says none is not left for that. */
    private static boolean another(String t, String lang) {
        return PlayerSubs.byName(t) != null && !speaks(t, lang);
    }

    /** 2160, 1080, 720, 480, or 0 when the source doesn't say. */
    static int quality(String t) {
        String s = t.toLowerCase(Locale.ROOT);
        if (s.matches("(?s).*\\b(2160p|4k|uhd)\\b.*")) return 2160;
        if (s.contains("1440p") || s.matches("(?s).*\\b(2k|qhd)\\b.*")) return 1440;
        if (s.contains("1080p") || s.contains("fhd")) return 1080;
        if (s.contains("720p")) return 720;
        if (s.contains("480p") || s.contains("576p") || s.contains("360p") || s.contains("240p") || s.contains("sd ")) return 480;
        return 0;
    }

    /**
     * The file's size in GB, or -1: the smallest size named, as "183 MB / 29 GB" is the episode then its whole
     * season's pack (owner, 2026-12-01: the cap counted the pack and left the episode out).
     */
    static double gb(String t) {
        Matcher m = SIZE.matcher(t);
        double gb = -1;
        while (m.find()) {
            double v = Double.parseDouble(m.group(1).replace(',', '.'));
            double g = m.group(2).toUpperCase(Locale.ROOT).startsWith("M") ? v / 1024 : v;
            if (g > 0 && (gb < 0 || g < gb)) gb = g;
        }
        return gb;
    }

    /**
     * The file's size in GB: the add-on's own number for the file when it gives one (a season pack says
     * "84 GB" for the whole pack, its episode 3.47 GB: owner, 2026-12-01), else the smallest size named.
     */
    static double size(Stremio.Stream x) {
        if (x.videoSize > 0) return x.videoSize / 1073741824.0;
        return gb(text(x));
    }

    private static String text(Stremio.Stream x) {
        return x.name + " " + x.title + " " + (x.filename == null ? "" : x.filename);
    }

    /** {@code all}'s sources as the settings say: some left out, the rest in order. Per add-on lists in, one list out. */
    static List<Stremio.Stream> apply(Context c, List<List<Stremio.Stream>> perAddon, boolean best) {
        return apply(c, perAddon, best, false);
    }

    /** {@code sharp}: by add-on, each one's sharpest first ({@link #FIRST_BEST}). */
    static List<Stremio.Stream> apply(Context c, List<List<Stremio.Stream>> perAddon, boolean best, final boolean sharp) {
        SharedPreferences p = Prefs.of(c);
        int maxQ = p.getInt(MAX_Q, 2160), perQ = p.getInt(PER_Q, 0);
        double minGb = p.getInt(MIN_GB, 0) / 10.0, maxGb = p.getInt(MAX_GB, 0);
        boolean noCam = p.getBoolean(NO_CAM, true), noHevc = p.getBoolean(NO_HEVC, false), noDv = p.getBoolean(NO_DV, false), smaller = p.getBoolean(SMALLER, false);
        final String lang = p.getString(AUDIO, "");
        // only these resolutions (as set on the phone: "4k,1080p,720p"; empty: all), and this one first (0: the best)
        java.util.Set<Integer> ok = new java.util.HashSet<>();
        for (String r : p.getString(RES_OK, "").split(",")) {
            int v = r.equals("4k") ? 2160 : r.equals("1080p") ? 1080 : r.equals("720p") ? 720 : r.equals("sd") ? 480 : 0;
            if (v > 0) ok.add(v);
        }
        final int firstQ = p.getInt(FIRST_Q, 0);
        List<Stremio.Stream> out = new ArrayList<>();
        // the resolutions left out only while something else is left: nothing but SD there, SD it is, not
        // "no source" (owner, 2026-12-01: an old series had only 480p)
        for (int pass = 0; pass < 2; pass++) {
        if (pass == 1) {
            if (!out.isEmpty() || ok.isEmpty()) break;
            ok.clear();
        }
        for (List<Stremio.Stream> l : perAddon) {
            Map<Integer, Integer> n = new HashMap<>();
            for (Stremio.Stream x : l) {
                String t = text(x);
                int q = quality(t);
                double g = size(x);
                if (q > maxQ) continue;
                if (!ok.isEmpty() && q > 0 && !ok.contains(q >= 2160 ? 2160 : q >= 1080 ? 1080 : q >= 720 ? 720 : 480)) continue;
                if (noCam && CAM.matcher(t).find()) continue;
                if (noHevc && HEVC.matcher(t).find()) continue;
                if (noDv && DV.matcher(t).find()) continue;
                if (g >= 0 && minGb > 0 && g < minGb) continue;
                if (g >= 0 && maxGb > 0 && g > maxGb) continue;
                if (perQ > 0) {
                    int had = n.containsKey(q) ? n.get(q) : 0;
                    if (had >= perQ) continue;
                    n.put(q, had + 1);
                }
                out.add(x);
            }
        }
        }
        // the language asked for first; then (Best ready stream) the sharpest; then, asked, the smaller of the same quality
        final List<Stremio.Stream> order = new ArrayList<>(out);
        // whose each is, by the add-ons' place in the list
        final Map<Stremio.Stream, Integer> whose = new java.util.IdentityHashMap<>();
        for (int i = 0; i < perAddon.size(); i++) for (Stremio.Stream x : perAddon.get(i)) whose.put(x, i);
        // a TV with no Dolby Vision decoder: those sources last (one showed a green picture), not left out
        final boolean dvLast = !p.contains(NO_DV) && !dvDecoder();
        Collections.sort(out, (a, b) -> {
            // one locked to premium accounts ("🔒", "upgrade to premium") last, whatever else: it never plays
            // here, and the live sports add-on put it first every time (the owner, 2026-12-05)
            boolean pa = locked(text(a)), pb = locked(text(b));
            if (pa != pb) return pa ? 1 : -1;
            // "First add-on in my list": its sources before any other's, whatever the language, resolution or size asked
            // for, which only order each add-on's own (the owner, 2026-12-26: the second in his list always played)
            if (!best) {
                int wa = whose.get(a), wb = whose.get(b);
                if (wa != wb) return wa - wb;
            }
            if (dvLast) {
                boolean da = DV.matcher(text(a)).find(), db = DV.matcher(text(b)).find();
                if (da != db) return da ? 1 : -1;
            }
            if (sharp) {
                int s = sharper(text(a), text(b), lang);
                if (s != 0) return s;
            }
            if (!lang.isEmpty()) {
                boolean la = speaks(text(a), lang), lb = speaks(text(b), lang);
                if (la != lb) return la ? -1 : 1;
            }
            if (firstQ > 0 && !sharp) {
                boolean fa = quality(text(a)) == firstQ, fb = quality(text(b)) == firstQ;
                if (fa != fb) return fa ? -1 : 1;
            }
            if (best) {
                int qa = quality(text(a)), qb = quality(text(b));
                if (qa != qb) return qb - qa;
            }
            if (smaller) {
                int qa = quality(text(a)), qb = quality(text(b));
                double ga = size(a), gb2 = size(b);
                if (qa == qb && ga >= 0 && gb2 >= 0 && ga != gb2) return Double.compare(ga, gb2);
            }
            return order.indexOf(a) - order.indexOf(b);
        });
        return out;
    }

    private static final java.util.regex.Pattern LOCKED = java.util.regex.Pattern.compile("(?i)🔒|\\bpremium\\b|\\bvip only\\b|members only|\\bupgrade\\b");

    /** A source only premium accounts can play. */
    static boolean locked(String t) {
        return LOCKED.matcher(t).find();
    }

    private static volatile Boolean dv;

    /** Whether this TV can decode Dolby Vision itself. */
    static boolean dvDecoder() {
        Boolean k = dv;
        if (k != null) return k;
        boolean has = false;
        try {
            for (android.media.MediaCodecInfo i : new android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                if (i.isEncoder()) continue;
                for (String t : i.getSupportedTypes()) if (t.equalsIgnoreCase("video/dolby-vision")) has = true;
            }
        } catch (RuntimeException ignored) {
            has = true;
        }
        dv = has;
        return has;
    }

    /** Whether a source says it's in {@code lang} ("es", "en"…): its words, flags or "multi". */
    static boolean speaks(String t, String lang) {
        String k = PlayerSubs.byName(t);
        if (k != null && (k.equals(lang) || k.startsWith(lang + "-"))) return true;
        String s = " " + t.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ") + " ";
        switch (lang) {
            case "es": return s.contains(" esp ") || s.contains(" spa ") || s.contains(" lat ") || s.contains(" castellano ") || t.contains("🇪🇸") || t.contains("🇲🇽");
            case "en": return s.contains(" eng ") || t.contains("🇬🇧") || t.contains("🇺🇸");
            case "pt": return s.contains(" por ") || s.contains(" dublado ") || t.contains("🇧🇷") || t.contains("🇵🇹");
            case "fr": return s.contains(" fre ") || s.contains(" vf ") || s.contains(" vff ") || t.contains("🇫🇷");
            case "de": return s.contains(" ger ") || s.contains(" deu ") || t.contains("🇩🇪");
            case "it": return s.contains(" ita ") || t.contains("🇮🇹");
            default: return s.contains(" " + lang + " ");
        }
    }

    /** The audio languages Media offers: Any, then these. */
    static final String[] LANGS = {"en", "es", "fr", "de", "it", "pt", "ja", "hi", "ru", "uk", "pl", "tr", "ar", "fa", "ko", "zh", "vi", "nl"};
}
