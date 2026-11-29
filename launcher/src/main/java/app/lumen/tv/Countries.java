package app.lumen.tv;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The country an IPTV group is from, read from its name the way Vesper does it
 * (lib/core/data/explore_data.dart): a tag before the name ("AR| BEIN", "US: SPORTS", "[MX]
 * NOTICIAS") or a word in it ("MEXICO", "LATINO", "ARABIC"). ESPN's flag pictures go with them.
 */
final class Countries {
    static final class Country {
        final String code, name, flag;

        Country(String code, String name, String flag) {
            this.code = code;
            this.name = name;
            this.flag = flag;
        }

        /** The flag: flagcdn's (by ISO code), ESPN's if that won't come. */
        String flagUrl() {
            if (flag == null) return "";
            String iso = code.equals("UK") ? "gb" : code.equals("ARG") ? "ar" : code.length() == 2 ? code.toLowerCase(java.util.Locale.ROOT) : "";
            String espn = "https://a.espncdn.com/i/teamlogos/countries/500/" + flag + ".png";
            return iso.isEmpty() ? espn : "https://flagcdn.com/w80/" + iso + ".png | " + espn;
        }
    }

    private static final String[][] FIRST = {
            {"US", "United States", "usa"}, {"UK", "United Kingdom", "eng"}, {"CA", "Canada", "can"}, {"MX", "México", "mex"},
            {"LAT", "Latinoamérica", null}, {"CO", "Colombia", "col"}, {"CL", "Chile", "chi"}, {"PE", "Perú", "per"},
            {"VE", "Venezuela", "ven"}, {"EC", "Ecuador", "ecu"}, {"UY", "Uruguay", "uru"}, {"PY", "Paraguay", "par"},
            {"BO", "Bolivia", "bol"}, {"CR", "Costa Rica", "crc"}, {"PA", "Panamá", "pan"}, {"HN", "Honduras", "hon"},
            {"GT", "Guatemala", "gua"}, {"SV", "El Salvador", "slv"}, {"NI", "Nicaragua", "nca"}, {"DO", "República Dominicana", "dom"},
            {"PR", "Puerto Rico", "pur"}, {"CU", "Cuba", "cub"}, {"ES", "España", "esp"}, {"FR", "France", "fra"},
            {"DE", "Deutschland", "ger"}, {"IT", "Italia", "ita"}, {"PT", "Portugal", "por"}, {"BR", "Brasil", "bra"},
            {"ARG", "Argentina", "arg"}, {"NL", "Nederland", "ned"}, {"BE", "Belgium", "bel"}, {"CH", "Switzerland", "sui"},
            {"AT", "Austria", "aut"}, {"PL", "Polska", "pol"}, {"TR", "Türkiye", "tur"}, {"GR", "Greece", "gre"},
            {"RO", "Romania", "rou"}, {"AL", "Albania", "alb"}, {"EXYU", "Ex-Yugoslavia", null}, {"RU", "Russia", "rus"},
            {"SE", "Sweden", "swe"}, {"NO", "Norway", "nor"}, {"DK", "Denmark", "den"}, {"FI", "Finland", "fin"},
            {"IE", "Ireland", "irl"}, {"AR", "Arabic", null}, {"IN", "India", "ind"}, {"PK", "Pakistan", "pak"},
            {"AF", "Africa", null}, {"AU", "Australia", "aus"}, {"ASIA", "Asia", null}, {"INT", "International", null},
            {"JP", "Japan", "jpn"}, {"KR", "Korea", "kor"}, {"CN", "China", "chn"}, {"PH", "Philippines", "phi"},
            {"IR", "Iran", "irn"}, {"IL", "Israel", "isr"}, {"SA", "Saudi Arabia", "ksa"}, {"EG", "Egypt", "egy"},
            {"MA", "Morocco", "mar"}, {"DZ", "Algeria", "alg"}, {"TN", "Tunisia", "tun"}, {"NG", "Nigeria", "nga"},
            {"ZA", "South Africa", "rsa"}, {"HU", "Hungary", "hun"}, {"CZ", "Czechia", "cze"}, {"BG", "Bulgaria", "bul"},
            {"UA", "Ukraine", "ukr"}, {"CRB", "Caribbean", null}, {"HT", "Haiti", "hai"}, {"JM", "Jamaica", "jam"},
    };

    private static final String[][] WORDS = {
            {"USA", "US"}, {"UNITED STATES", "US"}, {"ENGLAND", "UK"}, {"BRITISH", "UK"}, {"UNITED KINGDOM", "UK"}, {"CANADA", "CA"},
            {"MEXICO", "MX"}, {"MÉXICO", "MX"}, {"LATINO", "LAT"}, {"LATIN", "LAT"}, {"LATAM", "LAT"}, {"SPAIN", "ES"}, {"ESPAÑA", "ES"}, {"ESPANA", "ES"},
            {"FRANCE", "FR"}, {"GERMANY", "DE"}, {"DEUTSCH", "DE"}, {"ITALY", "IT"}, {"ITALIA", "IT"}, {"PORTUGAL", "PT"}, {"BRASIL", "BR"}, {"BRAZIL", "BR"},
            {"ARGENTINA", "ARG"}, {"NETHERLANDS", "NL"}, {"HOLLAND", "NL"}, {"DUTCH", "NL"}, {"BELGIUM", "BE"}, {"SWISS", "CH"}, {"AUSTRIA", "AT"},
            {"POLAND", "PL"}, {"POLSKA", "PL"}, {"TURKEY", "TR"}, {"TURK", "TR"}, {"GREECE", "GR"}, {"ROMANIA", "RO"}, {"ALBANIA", "AL"},
            {"RUSSIA", "RU"}, {"SWEDEN", "SE"}, {"NORWAY", "NO"}, {"DENMARK", "DK"}, {"FINLAND", "FI"}, {"IRELAND", "IE"},
            {"COLOMBIA", "CO"}, {"CHILE", "CL"}, {"PERU", "PE"}, {"PERÚ", "PE"}, {"VENEZUELA", "VE"}, {"ECUADOR", "EC"}, {"URUGUAY", "UY"},
            {"PARAGUAY", "PY"}, {"BOLIVIA", "BO"}, {"COSTA RICA", "CR"}, {"PANAMA", "PA"}, {"PANAMÁ", "PA"}, {"HONDURAS", "HN"},
            {"GUATEMALA", "GT"}, {"EL SALVADOR", "SV"}, {"NICARAGUA", "NI"}, {"DOMINICANA", "DO"}, {"DOMINICAN", "DO"}, {"PUERTO RICO", "PR"},
            {"CUBA", "CU"}, {"ARABIC", "AR"}, {"ARAB", "AR"}, {"INDIA", "IN"}, {"HINDI", "IN"}, {"PAKISTAN", "PK"}, {"AFRICA", "AF"},
            {"AUSTRALIA", "AU"}, {"ASIA", "ASIA"}, {"JAPAN", "JP"}, {"KOREA", "KR"}, {"CHINA", "CN"}, {"PHILIPPINES", "PH"}, {"IRAN", "IR"},
            {"ISRAEL", "IL"}, {"EGYPT", "EG"}, {"MOROCCO", "MA"}, {"NIGERIA", "NG"}, {"HUNGARY", "HU"}, {"CZECH", "CZ"}, {"BULGARIA", "BG"},
            {"UKRAINE", "UA"}, {"CARIBBEAN", "CRB"}, {"HAITI", "HT"}, {"JAMAICA", "JM"},
    };

    private static final String[][] ALIAS = {
            {"GB", "UK"}, {"EN", "UK"}, {"USA", "US"}, {"SP", "ES"}, {"GER", "DE"}, {"ITA", "IT"}, {"POR", "PT"}, {"BRA", "BR"},
            {"NED", "NL"}, {"TUR", "TR"}, {"ARA", "AR"}, {"KSA", "SA"}, {"CARIB", "CRB"}, {"CAR", "CRB"}, {"MENA", "AR"}, {"AFR", "AF"},
            {"YU", "EXYU"}, {"LA", "LAT"}, {"LATAM", "LAT"}, {"LATINO", "LAT"}, {"COL", "CO"}, {"CHI", "CL"}, {"PER", "PE"},
            {"VEN", "VE"}, {"ECU", "EC"}, {"URU", "UY"}, {"PAR", "PY"}, {"BOL", "BO"}, {"CRC", "CR"}, {"DOM", "DO"}, {"MEX", "MX"},
            {"FRA", "FR"}, {"ESP", "ES"}, {"JPN", "JP"}, {"KOR", "KR"},
    };

    /** Regions that give way to a country named after them (LAT| MEXICO is México). */
    private static final java.util.Set<String> BROAD = new java.util.HashSet<>(java.util.Arrays.asList("LAT", "INT", "ASIA", "AF", "CRB"));
    private static final Pattern TAG = Pattern.compile("^\\s*[\\[(|#]*\\s*([A-Za-z]{2,6})\\s*[\\])|:\\-–]");
    private static final Map<String, Country> CODES = new LinkedHashMap<>();
    private static final Map<String, String> ALIASES = new HashMap<>();
    private static final List<Object[]> WORD_LIST = new ArrayList<>();
    private static final Map<String, Country> SEEN = new HashMap<>();

    static {
        for (String[] c : FIRST) CODES.put(c[0], new Country(c[0], c[1], c[2]));
        for (String[] a : ALIAS) ALIASES.put(a[0], a[1]);
        for (String[] w : WORDS) WORD_LIST.add(new Object[]{Pattern.compile("(?<![\\p{L}])" + Pattern.quote(w[0]) + "(?![\\p{L}])"), w[1]});
        for (Country c : CODES.values()) WORD_LIST.add(new Object[]{Pattern.compile("(?<![\\p{L}])" + Pattern.quote(c.name.toUpperCase(Locale.ROOT)) + "(?![\\p{L}])"), c.code});
    }

    private Countries() { }

    static Country byCode(String t) {
        String c = ALIASES.containsKey(t) ? ALIASES.get(t) : t;
        return CODES.get(c);
    }

    /** The country a group says it's from; null when it says none. Remembered per group name. */
    static Country of(String group) {
        if (group == null || group.isEmpty()) return null;
        synchronized (SEEN) {
            if (SEEN.containsKey(group)) return SEEN.get(group);
        }
        Country c = read(group);
        synchronized (SEEN) {
            if (SEEN.size() < 400_000) SEEN.put(group, c);
        }
        return c;
    }

    private static Country read(String group) {
        Matcher m = TAG.matcher(group);
        Country found = null;
        if (m.find()) {
            found = byCode(m.group(1).toUpperCase(Locale.ROOT));
            if (found != null && !BROAD.contains(found.code)) return found;
        }
        String up = group.toUpperCase(Locale.ROOT);
        for (Object[] w : WORD_LIST) {
            if (!((Pattern) w[0]).matcher(up).find()) continue;
            Country c = CODES.get((String) w[1]);
            if (c != null && !BROAD.contains(c.code)) return c;
            if (found == null) found = c;
        }
        return found;
    }

    /** The group's name without its country tag: "AR| BEIN SPORTS" reads "BEIN SPORTS". */
    static String label(String group) {
        Matcher m = TAG.matcher(group);
        if (m.find() && byCode(m.group(1).toUpperCase(Locale.ROOT)) != null) {
            String rest = group.substring(m.end()).trim();
            return rest.isEmpty() ? group : rest;
        }
        return group;
    }

    /** A list's divider rather than a channel: "###### ARABIC ######", "===== SPORTS =====". */
    static boolean divider(String name) {
        String n = name.trim();
        if (n.length() < 3) return false;
        char a = n.charAt(0), z = n.charAt(n.length() - 1);
        return (a == '#' || a == '=' || a == '*' || a == '-' || a == '~') && (z == '#' || z == '=' || z == '*' || z == '-' || z == '~')
                && n.startsWith(String.valueOf(a) + a) ;
    }

    private static final Pattern PREFIX = Pattern.compile("^\\s*[\\[(|]?\\s*([A-Za-zÀ-ÿ]{2,4}|[A-Za-zÀ-ÿ]{4,12})\\s*[\\])|:\\-–]+\\s*(.+)$");
    private static final Map<String, String> PLAIN = new java.util.concurrent.ConcurrentHashMap<>();

    /** Settings → Live TV: the country taken off channel names (on unless switched off). */
    static final String CLEAN = "live_clean_names";

    static String shown(android.content.Context c, String name) {
        return Prefs.of(c).getBoolean(CLEAN, true) ? plain(name) : name;
    }

    /** A channel's name without the country it's filed under ("US: CNN" → "CNN"), once the list says which country. */
    static String plain(String name) {
        if (name == null || name.isEmpty()) return "";
        String hit = PLAIN.get(name);
        if (hit != null) return hit;
        String out = name;
        Matcher m = PREFIX.matcher(name);
        if (m.matches() && !m.group(2).trim().isEmpty()) {
            String t = m.group(1).trim();
            if (byCode(t.toUpperCase(Locale.ROOT)) != null || of(t) != null) out = m.group(2).trim();
        }
        if (PLAIN.size() < 200_000) PLAIN.put(name, out);
        return out;
    }

    private static final Pattern QUALITY = Pattern.compile("(?i)\\b(8K|4K|UHD|FHD|HD|SD|1080p|720p|2160p)\\b");

    /** The quality a channel's name says (FHD, HD…), or "". */
    static String quality(String name) {
        Matcher m = QUALITY.matcher(name == null ? "" : name);
        if (!m.find()) return "";
        String q = m.group(1).toUpperCase(Locale.ROOT);
        return q.equals("1080P") ? "FHD" : q.equals("720P") ? "HD" : q.equals("2160P") ? "4K" : q;
    }
}
