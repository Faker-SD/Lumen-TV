package app.lumen.tv;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Sagas (the owner, 2027-01-01), by the same rules as the phone's and the PC's (saga_brain.dart): a family of films and
 * series in the order they came out, or in the story's own, and how far along you are. The list is assets/sagas.json,
 * the same file in the three (tools/dev/sagas.py writes it).
 */
final class SagaRules {
    private SagaRules() { }

    /** A stop on the way: a film, a whole series (season 0) or one of its seasons. */
    static final class Title {
        final String key, id, type, name;
        final int year, season;

        Title(String key, String id, String type, String name, int year, int season) {
            this.key = key;
            this.id = id;
            this.type = type;
            this.name = name;
            this.year = year;
            this.season = season;
        }

        boolean film() {
            return type.equals("movie");
        }

        String poster() {
            return "https://images.metahub.space/poster/medium/" + id + "/img";
        }

        String wide() {
            return "https://images.metahub.space/background/medium/" + id + "/img";
        }
    }

    static final class Chapter {
        final String name;
        final List<Title> titles = new ArrayList<>();

        Chapter(String name) {
            this.name = name;
        }

        String years() {
            int a = 9999, b = 0;
            for (Title t : titles) {
                a = Math.min(a, t.year);
                b = Math.max(b, t.year);
            }
            return a == b ? String.valueOf(a) : a + " \u2013 " + b;
        }
    }

    static final class Route {
        final String name;
        final List<Chapter> chapters = new ArrayList<>();

        Route(String name) {
            this.name = name;
        }

        List<Title> titles() {
            List<Title> l = new ArrayList<>();
            for (Chapter c : chapters) l.addAll(c.titles);
            return l;
        }
    }

    static final class Saga {
        final String id, name, picture, group;
        final int color;
        final List<Route> routes = new ArrayList<>();

        Saga(String id, String name, String picture, int color, String group) {
            this.group = group;
            this.id = id;
            this.name = name;
            this.picture = picture;
            this.color = color;
        }

        List<Title> titles() {
            return routes.get(0).titles();
        }

        String wide() {
            return "https://images.metahub.space/background/medium/" + picture + "/img";
        }
    }

    static List<Saga> parse(String json) throws JSONException {
        List<Saga> out = new ArrayList<>();
        JSONArray a = new JSONArray(json);
        for (int i = 0; i < a.length(); i++) {
            JSONObject s = a.getJSONObject(i), ts = s.getJSONObject("titles");
            Map<String, Title> t = new HashMap<>();
            for (Iterator<String> it = ts.keys(); it.hasNext(); ) {
                String k = it.next();
                JSONObject o = ts.getJSONObject(k);
                t.put(k, new Title(k, o.getString("id"), o.getString("type"), o.getString("name"), o.getInt("year"), o.optInt("season")));
            }
            Saga g = new Saga(s.getString("id"), s.getString("name"), s.getString("picture"), 0xFF000000 | Integer.parseInt(s.getString("color"), 16), s.optString("group"));
            JSONArray rs = s.getJSONArray("routes");
            for (int r = 0; r < rs.length(); r++) {
                Route way = new Route(rs.getJSONObject(r).getString("name"));
                JSONArray cs = rs.getJSONObject(r).getJSONArray("chapters");
                for (int c = 0; c < cs.length(); c++) {
                    Chapter ch = new Chapter(cs.getJSONObject(c).getString("name"));
                    JSONArray ks = cs.getJSONObject(c).getJSONArray("titles");
                    for (int k = 0; k < ks.length(); k++) if (t.containsKey(ks.getString(k))) ch.titles.add(t.get(ks.getString(k)));
                    way.chapters.add(ch);
                }
                g.routes.add(way);
            }
            out.add(g);
        }
        return out;
    }

    /** A series' episodes out by {@code today}, by season, the specials aside. */
    static TreeMap<Integer, List<String>> seasonsOut(List<CalendarData.Ep> eps, int today) {
        List<CalendarData.Ep> l = new ArrayList<>();
        for (CalendarData.Ep e : eps) {
            if (e.season <= 0 || e.episode <= 0) continue;
            int d = CalendarData.airDay(e.released);
            // one with no date at all is taken as out: some add-ons give none
            if (d == 0 ? e.released.isEmpty() : d <= today) l.add(e);
        }
        Collections.sort(l, (a, b) -> a.season != b.season ? a.season - b.season : a.episode - b.episode);
        TreeMap<Integer, List<String>> out = new TreeMap<>();
        for (CalendarData.Ep e : l) {
            List<String> s = out.get(e.season);
            if (s == null) out.put(e.season, s = new ArrayList<>());
            s.add(e.id);
        }
        return out;
    }

    /** The episodes of a stop: its season's, or all of them. */
    static List<String> episodes(Title t, Map<Integer, List<String>> out) {
        List<String> l = new ArrayList<>();
        if (out == null) return l;
        if (t.season > 0) return out.containsKey(t.season) ? out.get(t.season) : l;
        for (List<String> s : out.values()) l.addAll(s);
        return l;
    }

    /** How far through a stop, 0 to 1; a season is done once its last episode is seen. */
    static float done(Title t, Set<String> seen, Map<Integer, List<String>> out, float part) {
        if (t.film()) return seen.contains(t.id) ? 1f : Math.max(0f, Math.min(0.99f, part));
        List<String> l = episodes(t, out);
        if (l.isEmpty()) return 0f;
        if (seen.contains(l.get(l.size() - 1))) return 1f;
        int n = 0;
        for (String e : l) if (seen.contains(e)) n++;
        return Math.min(0.99f, n / (float) l.size());
    }

    /** Whether what an add-on says of an id is the title meant: about the same year, or a word of its name. */
    static boolean same(Title t, String name, String year) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\d{4}").matcher(year == null ? "" : year);
        if (!m.find()) return true;
        int y = Integer.parseInt(m.group());
        if (Math.abs(y - t.year) <= 1 || !t.film() && y <= t.year) return true;
        List<String> mine = words(t.name);
        for (String w : words(name)) if (mine.contains(w)) return true;
        return false;
    }

    private static List<String> words(String s) {
        List<String> l = new ArrayList<>();
        for (String w : s.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) if (w.length() > 3) l.add(w);
        return l;
    }

    // ---- On this TV --------------------------------------------------------------------------

    private static volatile List<Saga> all;
    /** Each series' episodes out, by season, as its add-on last said them, and when. */
    private static Map<String, TreeMap<Integer, List<String>>> seasons;
    private static final Map<String, Long> at = new HashMap<>();
    /** Ids that turned out to be another title, and those looked at since Lumen started. */
    private static final Set<String> wrong = Collections.synchronizedSet(new java.util.HashSet<String>()), checked = Collections.synchronizedSet(new java.util.HashSet<String>());

    /** The list. Off the screen's thread the first time. */
    static synchronized List<Saga> all(Context c) {
        if (all != null) return all;
        try (InputStream in = c.getAssets().open("sagas.json")) {
            all = parse(text(in));
        } catch (IOException | JSONException e) {
            Trouble.caught("sagas", e);
            all = new ArrayList<>();
        }
        return all;
    }

    private static String text(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
        return b.toString("UTF-8");
    }

    private static synchronized Map<String, TreeMap<Integer, List<String>>> seasons(Context c) {
        if (seasons != null) return seasons;
        seasons = new HashMap<>();
        File f = new File(c.getFilesDir(), "saga_seasons.json");
        if (!f.exists()) return seasons;
        try (FileInputStream in = new FileInputStream(f)) {
            JSONObject o = new JSONObject(text(in));
            for (Iterator<String> it = o.keys(); it.hasNext(); ) {
                String id = it.next();
                JSONObject s = o.getJSONObject(id).getJSONObject("s");
                TreeMap<Integer, List<String>> m = new TreeMap<>();
                for (Iterator<String> k = s.keys(); k.hasNext(); ) {
                    String n = k.next();
                    List<String> l = new ArrayList<>();
                    for (int i = 0; i < s.getJSONArray(n).length(); i++) l.add(s.getJSONArray(n).getString(i));
                    m.put(Integer.parseInt(n), l);
                }
                seasons.put(id, m);
                at.put(id, o.getJSONObject(id).optLong("at"));
            }
        } catch (IOException | JSONException | NumberFormatException ignored) {
            // asked anew
        }
        return seasons;
    }

    private static synchronized void keep(Context c) {
        File f = new File(c.getFilesDir(), "saga_seasons.json"), half = new File(f.getPath() + ".new");
        try {
            JSONObject o = new JSONObject();
            for (Map.Entry<String, TreeMap<Integer, List<String>>> e : seasons(c).entrySet()) {
                JSONObject s = new JSONObject();
                for (Map.Entry<Integer, List<String>> x : e.getValue().entrySet()) s.put(String.valueOf(x.getKey()), new JSONArray(x.getValue()));
                o.put(e.getKey(), new JSONObject().put("at", at.containsKey(e.getKey()) ? at.get(e.getKey()) : 0L).put("s", s));
            }
            try (FileOutputStream out = new FileOutputStream(half)) {
                out.write(o.toString().getBytes("UTF-8"));
            }
            if (!half.renameTo(f)) half.delete();
        } catch (IOException | JSONException e) {
            half.delete();
        }
    }

    private static synchronized List<String> episodesOf(Context c, Title t) {
        return new ArrayList<>(episodes(t, seasons(c).get(t.id)));
    }

    /** Whether it can be marked by hand: a film, or a season whose episodes are known. */
    static boolean known(Context c, Title t) {
        return t.film() || !episodesOf(c, t).isEmpty();
    }

    /** How far through each of {@code l}, by key, in order; those that turned out another title left out. */
    static LinkedHashMap<String, Float> done(Context c, List<Title> l, Set<String> seen) {
        return done(c, l, seen, going(c));
    }

    /** Where each title was left, read once for all the sagas. */
    static Map<String, Progress.Entry> going(Context c) {
        Map<String, Progress.Entry> going = new HashMap<>();
        for (Progress.Entry e : Progress.all(c)) going.put(e.metaId, e);
        return going;
    }

    static LinkedHashMap<String, Float> done(Context c, List<Title> l, Set<String> seen, Map<String, Progress.Entry> going) {
        LinkedHashMap<String, Float> out = new LinkedHashMap<>();
        for (Title t : l) {
            if (wrong.contains(t.id)) continue;
            float part = 0;
            if (t.film() && !seen.contains(t.id)) {
                Progress.Entry p = going.get(t.id);
                if (p != null && p.dur > 0 && !Progress.finished(p)) part = p.pos / (float) p.dur;
            }
            synchronized (SagaRules.class) {
                out.put(t.key, done(t, seen, seasons(c).get(t.id), part));
            }
        }
        return out;
    }

    /** A saga and how far along: {seen, all}. */
    static final class Count {
        final Saga saga;
        final int seen, all;
        /** An episode of one of its series seen, its season whole or not. */
        boolean touched;

        Count(Saga saga, int seen, int all) {
            this.saga = saga;
            this.seen = seen;
            this.all = all;
        }

        boolean begun() {
            return (seen > 0 || touched) && seen < all;
        }
    }

    /** All of them counted, those begun and not seen whole first. Off the screen's thread. */
    static List<Count> counted(Context c) {
        Set<String> seen = Seen.allDone(c);
        Map<String, Progress.Entry> going = going(c);
        Set<String> had = seasonsSeen(seen);
        List<Count> on = new ArrayList<>(), rest = new ArrayList<>();
        for (Saga s : all(c)) {
            Map<String, Float> d = done(c, s.titles(), seen, going);
            Count n = new Count(s, count(d), d.size());
            for (Title t : s.titles()) n.touched |= !t.film() && had.contains(t.season > 0 ? t.id + ":" + t.season : t.id);
            (n.begun() ? on : rest).add(n);
        }
        on.addAll(rest);
        return on;
    }

    /** The series and the seasons something was watched of, from the episodes' ids: "tt0108778", "tt0108778:8". */
    static Set<String> seasonsSeen(Set<String> episodes) {
        Set<String> out = new java.util.HashSet<>();
        for (String e : episodes) {
            int b = e.lastIndexOf(':'), a = b < 0 ? -1 : e.lastIndexOf(':', b - 1);
            if (a <= 0 || !e.substring(a + 1).matches("\\d+:\\d+")) continue;
            out.add(e.substring(0, a));
            out.add(e.substring(0, a) + ":" + Integer.parseInt(e.substring(a + 1, b)));
        }
        return out;
    }

    /**
     * The seasons of every series begun, asked without its saga being opened (watched on another device, this TV doesn't
     * know them): how far along shows then too. True when something came. Off the screen's thread.
     */
    static boolean askBegun(Context c, int today) {
        Set<String> had = seasonsSeen(Seen.allDone(c)), done = new java.util.HashSet<>();
        List<Stremio.Addon> addons = null;
        boolean news = false;
        for (Saga s : all(c)) for (Title t : s.titles()) {
            if (t.film() || !had.contains(t.id) || !done.add(t.id)) continue;
            synchronized (SagaRules.class) {
                seasons(c);
                Long was = at.get(t.id);
                if (was != null && System.currentTimeMillis() - was < 24 * 3600_000L) continue;
            }
            if (addons == null) addons = Stremio.installed(c);
            try {
                news |= ask(c, addons, t, today);
            } catch (RuntimeException ignored) {
                // an odd answer: nothing is known of its seasons
            }
        }
        return news;
    }

    static int count(Map<String, Float> done) {
        int n = 0;
        for (float f : done.values()) if (f >= 1f) n++;
        return n;
    }

    /** Those of a saga to ask the add-ons of now: its series once a day, its films once since Lumen started. */
    static List<Title> toAsk(Context c, Saga s) {
        Map<String, Title> l = new LinkedHashMap<>();
        synchronized (SagaRules.class) {
            seasons(c);
            for (Title t : s.titles()) {
                Long was = at.get(t.id);
                if (!checked.contains(t.id) || !t.film() && (was == null || System.currentTimeMillis() - was > 86400000L)) l.put(t.id, t);
            }
        }
        return new ArrayList<>(l.values());
    }

    /** One asked of the add-ons: whether it's the title meant, and a series' seasons. Off the screen's thread. */
    static boolean ask(Context c, List<Stremio.Addon> addons, Title t, int today) {
        Stremio.Meta m = Stremio.meta(addons, t.type, t.id);
        if (m == null) return false;
        checked.add(t.id);
        if (!same(t, m.name, m.year)) {
            wrong.add(t.id);
            return true;
        }
        if (t.film()) return false;
        List<CalendarData.Ep> eps = new ArrayList<>();
        for (Stremio.Video v : m.videos) eps.add(new CalendarData.Ep(v.id, v.season, v.episode, "", "", v.released == null ? "" : v.released));
        synchronized (SagaRules.class) {
            seasons(c).put(t.id, seasonsOut(eps, today));
            at.put(t.id, System.currentTimeMillis());
        }
        keep(c);
        return true;
    }

    /** Seen or not, by hand: a film, or every episode out of a season. */
    static void mark(Context c, Title t, boolean seen) {
        List<String> ids = t.film() ? Collections.singletonList(t.id) : episodesOf(c, t);
        Seen.markAll(c, t.id, ids, seen);
        if (!seen) return;
        // seen: off Continue watching too, as from its own page (the owner, 2027-01-01); a series only when the episode
        // it was left at is one of these
        for (Progress.Entry e : Progress.all(c)) {
            if (!e.metaId.equals(t.id) || !t.film() && !ids.contains(e.videoId)) continue;
            Progress.forget(c, t.id);
            break;
        }
    }
}
