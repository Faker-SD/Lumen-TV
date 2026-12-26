package app.lumen.tv;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * The problem report made fit to be read by anyone (the owner, 2026-12-25: sent as a public issue on GitHub).
 * What went wrong is kept as Android said it, and Android often says where: an address with a login in it, a
 * provider's server, an e-mail. Those go, whatever wrote them; what and where in Lumen stays. Nothing of Android in it.
 */
final class PublicReport {
    private PublicReport() {
    }

    private static final Pattern LINK = Pattern.compile("(?i)\\b[a-z][a-z0-9+.-]{1,20}://[^\\s\"'<>]+");
    private static final Pattern MAIL = Pattern.compile("[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)*");
    /** Android's words for a server it couldn't find or reach. */
    private static final Pattern HOST = Pattern.compile("(?i)\\b(hosts?|hostname|connect to|connection to|server)(\\s+|\\s*[=:]\\s*)(\"[^\"]*\"|'[^']*'|/?[\\w-]+(?:\\.[\\w-]+)+(?:/[0-9a-f.:]+)?|/[0-9a-f.:]+)");
    private static final Pattern SECRET = Pattern.compile("(?i)\\b([\\w-]*(?:pass(?:word|wd)?|pwd|user(?:name)?|token|secret|api[_-]?key|key|auth(?:orization)?|sig(?:nature)?|mac|sn|pin))(\"?\\s*[=:]\\s*\"?)((?:bearer|basic)\\s+)?[^\\s&\",;)}]+");
    private static final Pattern PATH = Pattern.compile("(?i)/(live|movie|series|timeshift)/[^/\\s]+/[^/\\s]+(?:/[^\\s]*)?");
    private static final Pattern IP4 = Pattern.compile("(?<![\\d.])(?:\\d{1,3}\\.){3}\\d{1,3}(?![\\d.]*\\d)");
    /** An IPv6 or a hardware address: four groups or more (a time has three). */
    private static final Pattern IP6 = Pattern.compile("(?i)(?<![\\w:])(?:[0-9a-f]{0,4}:){3,}[0-9a-f]{0,4}(?![\\w:])");
    /** A server's bare name; Android's and Lumen's own packages and classes (a capital in them) are left. */
    private static final Pattern NAME = Pattern.compile("(?<![\\w./$-])(?!(?:com|android|androidx|java|javax|app\\.lumen|libcore|dalvik|kotlin|org\\.json|sun)\\.)(?:[a-z0-9_-]+\\.)+[a-z]{2,18}(?![\\w-]|\\.\\w)(?::\\d{2,5})?");
    /** A long run of letters and digits together: a key or a code, not a word. */
    private static final Pattern CODE = Pattern.compile("(?<![\\w.])(?=[A-Za-z_-]*\\d)(?=[\\d_-]*[A-Za-z])[A-Za-z0-9_-]{20,}(?![\\w.])");

    /** {@code s} with nothing in it that says where its owner's lists and accounts are. */
    static String clean(String s) {
        if (s == null || s.isEmpty()) return "";
        StringBuilder b = new StringBuilder();
        for (String l : s.split("\n", -1)) {
            if (b.length() > 0) b.append('\n');
            // a line of the trace: Lumen's or Android's own code, nothing of the owner's
            b.append(l.matches("\\s*at [\\w.$<>/-]+\\([\\w. :$-]*\\)") ? l : line(l));
        }
        return b.toString();
    }

    private static String line(String l) {
        l = LINK.matcher(l).replaceAll("(link)");
        l = MAIL.matcher(l).replaceAll("(e-mail)");
        l = PATH.matcher(l).replaceAll("/$1/…");
        l = SECRET.matcher(l).replaceAll("$1=…");
        l = HOST.matcher(l).replaceAll("$1 (server)");
        l = IP6.matcher(l).replaceAll("(address)");
        l = IP4.matcher(l).replaceAll("(address)");
        l = NAME.matcher(l).replaceAll("(server)");
        return CODE.matcher(l).replaceAll("(code)");
    }

    /**
     * GitHub turns away an address much past 8,000 letters, and someone not signed in is sent by its sign-in page
     * with this one written inside another, longer by half or more: kept short enough for both.
     */
    static final int MOST = 5_000;

    interface Encode {
        String of(String s);
    }

    /**
     * The address of a new issue, filled in: {@code about} (the TV), then as many of {@code parts} (newest first) as
     * fit, the oldest left out and said so.
     */
    static String issue(String repo, String title, String about, List<String> parts, Encode enc) {
        String head = repo + "/issues/new?title=" + enc.of(title) + "&body=";
        int kept = parts.size();
        String url = head + enc.of(body(about, parts, kept));
        while (url.length() > MOST && kept > 0) url = head + enc.of(body(about, parts, --kept));
        // even the newest alone is too long: as much of it as fits
        if (kept == 0 && !parts.isEmpty()) {
            List<String> one = new ArrayList<>();
            String p = parts.get(0);
            for (int n = Math.min(p.length(), 3_000); n > 100; n = n * 3 / 4) {
                one.clear();
                // never half of a letter made of two
                one.add(p.substring(0, Character.isHighSurrogate(p.charAt(n - 1)) ? n - 1 : n) + "…");
                String cut = head + enc.of(body(about, one, 1) + (parts.size() > 1 ? "\n" + (parts.size() - 1) + " older left out.\n" : ""));
                if (cut.length() <= MOST) return cut;
            }
        }
        return url;
    }

    /** The whole report for the account's server, which takes 60,000 letters: the oldest left out past {@code most}. */
    static String whole(String about, List<String> parts, int most) {
        int kept = parts.size();
        String b = body(about, parts, kept);
        while (b.length() > most && kept > 0) b = body(about, parts, --kept);
        return b.length() > most ? b.substring(0, most) : b;
    }

    private static String body(String about, List<String> parts, int kept) {
        // in a code block, so no @ or # in it calls anyone; nothing inside may close it
        StringBuilder b = new StringBuilder("Sent from the TV's problem report.\n\n```\n").append(about.replace("```", "'''").trim()).append("\n");
        for (int i = 0; i < kept; i++) b.append("\n").append(parts.get(i).replace("```", "'''").trim()).append("\n");
        b.append("```\n");
        if (kept < parts.size()) b.append("\n").append(parts.size() - kept).append(" older left out.\n");
        return b.toString();
    }
}
