package app.lumen.tv;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The language a provider marks a film or series with (the owner, 2026-12-23: keep only English, Spanish…): from
 * the start of its name ("EN - Dune", "[AR] Dune", "|FR| Dune"), else from its category ("EN| NETFLIX", "SPANISH
 * MOVIES"). Two letters, the same as on the phone; "" when nothing says.
 */
final class VodLang {
    private VodLang() { }

    private static final Map<String, String> CODES = new HashMap<>();
    private static final Map<String, String> WORDS = new LinkedHashMap<>();
    static final Map<String, String> NAMES = new HashMap<>();

    static {
        CODES.put("EN", "EN");
        CODES.put("ENG", "EN");
        CODES.put("UK", "EN");
        CODES.put("US", "EN");
        CODES.put("GB", "EN");
        CODES.put("ES", "ES");
        CODES.put("SPA", "ES");
        CODES.put("ESP", "ES");
        CODES.put("LAT", "ES");
        CODES.put("LATINO", "ES");
        CODES.put("LATAM", "ES");
        CODES.put("MX", "ES");
        CODES.put("CAST", "ES");
        CODES.put("FR", "FR");
        CODES.put("FRA", "FR");
        CODES.put("VF", "FR");
        CODES.put("VOSTFR", "FR");
        CODES.put("DE", "DE");
        CODES.put("GER", "DE");
        CODES.put("GE", "DE");
        CODES.put("IT", "IT");
        CODES.put("ITA", "IT");
        CODES.put("PT", "PT");
        CODES.put("POR", "PT");
        CODES.put("BR", "PT");
        CODES.put("PTBR", "PT");
        CODES.put("AR", "AR");
        CODES.put("ARA", "AR");
        CODES.put("ARAB", "AR");
        CODES.put("NL", "NL");
        CODES.put("NED", "NL");
        CODES.put("DUT", "NL");
        CODES.put("TR", "TR");
        CODES.put("TUR", "TR");
        CODES.put("PL", "PL");
        CODES.put("POL", "PL");
        CODES.put("RU", "RU");
        CODES.put("RUS", "RU");
        CODES.put("IN", "HI");
        CODES.put("HI", "HI");
        CODES.put("HIN", "HI");
        CODES.put("SE", "SV");
        CODES.put("SV", "SV");
        CODES.put("SWE", "SV");
        CODES.put("NO", "NO");
        CODES.put("NOR", "NO");
        CODES.put("DK", "DA");
        CODES.put("DA", "DA");
        CODES.put("FI", "FI");
        CODES.put("FIN", "FI");
        CODES.put("GR", "EL");
        CODES.put("EL", "EL");
        CODES.put("RO", "RO");
        CODES.put("ROM", "RO");
        CODES.put("AL", "SQ");
        CODES.put("ALB", "SQ");
        CODES.put("SQ", "SQ");
        CODES.put("EX", "YU");
        CODES.put("EXYU", "YU");
        CODES.put("YU", "YU");
        CODES.put("HR", "YU");
        CODES.put("RS", "YU");
        CODES.put("BA", "YU");
        CODES.put("HU", "HU");
        CODES.put("HUN", "HU");
        CODES.put("CZ", "CS");
        CODES.put("CS", "CS");
        CODES.put("SK", "SK");
        CODES.put("KR", "KO");
        CODES.put("KO", "KO");
        CODES.put("KOR", "KO");
        CODES.put("JP", "JA");
        CODES.put("JA", "JA");
        CODES.put("JAP", "JA");
        CODES.put("CN", "ZH");
        CODES.put("ZH", "ZH");
        CODES.put("CHI", "ZH");
        CODES.put("PK", "UR");
        CODES.put("UR", "UR");
        CODES.put("IR", "FA");
        CODES.put("FA", "FA");
        CODES.put("PER", "FA");
        CODES.put("KU", "KU");
        CODES.put("KUR", "KU");
        CODES.put("IL", "HE");
        CODES.put("HE", "HE");
        CODES.put("BG", "BG");
        CODES.put("UA", "UK");
        CODES.put("UKR", "UK");
        CODES.put("TH", "TH");
        CODES.put("VN", "VI");
        CODES.put("VI", "VI");
        CODES.put("ID", "ID");
        CODES.put("PH", "TL");
        CODES.put("BN", "BN");
        CODES.put("TA", "TA");
        CODES.put("TE", "TE");
        CODES.put("MULTI", "MULTI");
        CODES.put("MULTISUB", "MULTI");
        WORDS.put("english", "EN");
        WORDS.put("spanish", "ES");
        WORDS.put("español", "ES");
        WORDS.put("espanol", "ES");
        WORDS.put("castellano", "ES");
        WORDS.put("latino", "ES");
        WORDS.put("french", "FR");
        WORDS.put("français", "FR");
        WORDS.put("francais", "FR");
        WORDS.put("german", "DE");
        WORDS.put("deutsch", "DE");
        WORDS.put("italian", "IT");
        WORDS.put("italiano", "IT");
        WORDS.put("portugu", "PT");
        WORDS.put("brasil", "PT");
        WORDS.put("brazil", "PT");
        WORDS.put("arabic", "AR");
        WORDS.put("عربي", "AR");
        WORDS.put("dutch", "NL");
        WORDS.put("nederland", "NL");
        WORDS.put("turk", "TR");
        WORDS.put("polish", "PL");
        WORDS.put("polski", "PL");
        WORDS.put("russian", "RU");
        WORDS.put("hindi", "HI");
        WORDS.put("bollywood", "HI");
        WORDS.put("swedish", "SV");
        WORDS.put("norweg", "NO");
        WORDS.put("danish", "DA");
        WORDS.put("finnish", "FI");
        WORDS.put("greek", "EL");
        WORDS.put("romanian", "RO");
        WORDS.put("albanian", "SQ");
        WORDS.put("shqip", "SQ");
        WORDS.put("hungarian", "HU");
        WORDS.put("czech", "CS");
        WORDS.put("korean", "KO");
        WORDS.put("k-drama", "KO");
        WORDS.put("japanese", "JA");
        WORDS.put("anime", "JA");
        WORDS.put("chinese", "ZH");
        WORDS.put("urdu", "UR");
        WORDS.put("pakistan", "UR");
        WORDS.put("persian", "FA");
        WORDS.put("farsi", "FA");
        WORDS.put("kurdish", "KU");
        WORDS.put("hebrew", "HE");
        WORDS.put("bulgarian", "BG");
        WORDS.put("ukrainian", "UK");
        WORDS.put("thai", "TH");
        WORDS.put("vietnam", "VI");
        WORDS.put("indonesia", "ID");
        WORDS.put("filipino", "TL");
        WORDS.put("tagalog", "TL");
        WORDS.put("bengali", "BN");
        WORDS.put("bangla", "BN");
        WORDS.put("tamil", "TA");
        WORDS.put("telugu", "TE");
        WORDS.put("multi", "MULTI");
        NAMES.put("EN", "English");
        NAMES.put("ES", "Spanish");
        NAMES.put("FR", "French");
        NAMES.put("DE", "German");
        NAMES.put("IT", "Italian");
        NAMES.put("PT", "Portuguese");
        NAMES.put("AR", "Arabic");
        NAMES.put("NL", "Dutch");
        NAMES.put("TR", "Turkish");
        NAMES.put("PL", "Polish");
        NAMES.put("RU", "Russian");
        NAMES.put("HI", "Hindi");
        NAMES.put("SV", "Swedish");
        NAMES.put("NO", "Norwegian");
        NAMES.put("DA", "Danish");
        NAMES.put("FI", "Finnish");
        NAMES.put("EL", "Greek");
        NAMES.put("RO", "Romanian");
        NAMES.put("SQ", "Albanian");
        NAMES.put("YU", "Ex-Yu");
        NAMES.put("HU", "Hungarian");
        NAMES.put("CS", "Czech");
        NAMES.put("SK", "Slovak");
        NAMES.put("KO", "Korean");
        NAMES.put("JA", "Japanese");
        NAMES.put("ZH", "Chinese");
        NAMES.put("UR", "Urdu");
        NAMES.put("FA", "Persian");
        NAMES.put("KU", "Kurdish");
        NAMES.put("HE", "Hebrew");
        NAMES.put("BG", "Bulgarian");
        NAMES.put("UK", "Ukrainian");
        NAMES.put("TH", "Thai");
        NAMES.put("VI", "Vietnamese");
        NAMES.put("ID", "Indonesian");
        NAMES.put("TL", "Filipino");
        NAMES.put("BN", "Bengali");
        NAMES.put("TA", "Tamil");
        NAMES.put("TE", "Telugu");
        NAMES.put("MULTI", "Multi");
    }

    private static final Pattern LEAD = Pattern.compile("^\\s*[\\[(|]?\\s*([A-Za-z]{2,7})\\s*[\\])|:\\-\u2013]+\\s*");

    /** The language a mark at the start of [s] gives, "" when none. */
    static String leading(String s) {
        if (s == null) return "";
        Matcher m = LEAD.matcher(s);
        if (!m.find()) return "";
        String c = CODES.get(m.group(1).toUpperCase(Locale.US));
        return c == null ? "" : c;
    }

    /** A title's language: its own mark, else its category's. */
    static String of(String name, String category) {
        String l = leading(name);
        if (!l.isEmpty()) return l;
        l = leading(category);
        if (!l.isEmpty()) return l;
        if (category == null) return "";
        String c = category.toLowerCase(Locale.ROOT);
        for (Map.Entry<String, String> e : WORDS.entrySet()) if (c.contains(e.getKey())) return e.getValue();
        return "";
    }

    static String name(android.content.Context c, String code) {
        if (code.isEmpty()) return c.getString(R.string.iptv_lang_none);
        String n = NAMES.get(code);
        return n == null ? code : n;
    }
}
