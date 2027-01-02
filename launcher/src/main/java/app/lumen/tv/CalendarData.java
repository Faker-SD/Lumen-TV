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
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The calendar's rules, as the phone's and the PC's (calendar_brain.dart): what of yours comes out on which day; and
 * where it's kept between openings. A day is a number, 20270114, so days sort and compare by themselves.
 */
final class CalendarData {
    static final int NONE = 0, PREMIERE = 1, SEASON = 2, FILM = 3;
    private static final int MOST = 200;
    private static final long DAY_MS = 86400000L;

    private CalendarData() { }

    static final class Ep {
        final String id, title, still, released;
        final int season, episode;

        Ep(String id, int season, int episode, String title, String still, String released) {
            this.id = id;
            this.season = season;
            this.episode = episode;
            this.title = title;
            this.still = still;
            this.released = released;
        }
    }

    static final class Show {
        final String id, type, name, poster, back;
        final List<Ep> eps = new ArrayList<>();
        /** When its add-on was last asked; 0: never. */
        long at;

        Show(String id, String type, String name, String poster, String back) {
            this.id = id;
            this.type = type;
            this.name = name;
            this.poster = poster;
            this.back = back;
        }

        boolean film() {
            return type.equals("movie");
        }

        JSONObject json() throws JSONException {
            JSONArray l = new JSONArray();
            for (Ep e : eps) l.put(new JSONArray().put(e.id).put(e.season).put(e.episode).put(e.title).put(e.still).put(e.released));
            return new JSONObject().put("id", id).put("type", type).put("name", name).put("poster", poster).put("back", back).put("at", at).put("eps", l);
        }

        static Show of(JSONObject o) {
            Show s = new Show(o.optString("id"), o.optString("type"), o.optString("name"), o.optString("poster"), o.optString("back"));
            s.at = o.optLong("at");
            JSONArray l = o.optJSONArray("eps");
            for (int i = 0; l != null && i < l.length(); i++) {
                JSONArray e = l.optJSONArray(i);
                if (e != null) s.eps.add(new Ep(e.optString(0), e.optInt(1), e.optInt(2), e.optString(3), e.optString(4), e.optString(5)));
            }
            return s;
        }
    }

    /** One title on one day: an episode, or several of it out together. */
    static final class Airing {
        final Show show;
        final int day;
        final List<Ep> eps;

        Airing(Show show, int day, List<Ep> eps) {
            this.show = show;
            this.day = day;
            this.eps = eps;
        }

        int tag() {
            if (show.film()) return FILM;
            Ep f = eps.get(0);
            return f.episode != 1 ? NONE : f.season == 1 ? PREMIERE : SEASON;
        }

        /** "S2 E4", "S2 E1–E8"; nothing for a film. */
        String code() {
            if (show.film()) return "";
            Ep a = eps.get(0), b = eps.get(eps.size() - 1);
            String one = "S" + a.season + " E" + a.episode;
            if (eps.size() == 1) return one;
            return a.season == b.season ? one + "\u2013E" + b.episode : one + " \u2013 S" + b.season + " E" + b.episode;
        }

        /** The wide picture: the episode's own when it's alone, else the show's. */
        String wide() {
            // an add-on gives an address whether there's a picture at it or not (a series just out had none: the owner,
            // 2027-01-01): the next one is tried then (Posters.fetch)
            java.util.LinkedHashSet<String> l = new java.util.LinkedHashSet<>();
            if (eps.size() == 1) l.add(eps.get(0).still);
            l.add(show.back);
            if (show.id.matches("tt\\d+")) l.add("https://images.metahub.space/background/medium/" + show.id + "/img");
            l.add(show.poster);
            l.remove("");
            StringBuilder b = new StringBuilder();
            for (String u : l) b.append(b.length() == 0 ? "" : " | ").append(u);
            return b.toString();
        }
    }

    // ---- Days --------------------------------------------------------------------------------

    static int key(Calendar c) {
        return c.get(Calendar.YEAR) * 10000 + (c.get(Calendar.MONTH) + 1) * 100 + c.get(Calendar.DAY_OF_MONTH);
    }

    /** Noon of [day], so a changed hour never moves it. */
    static Calendar at(int day) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(day / 10000, day / 100 % 100 - 1, day % 100, 12, 0, 0);
        return c;
    }

    static int add(int day, int days) {
        Calendar c = at(day);
        c.add(Calendar.DAY_OF_MONTH, days);
        return key(c);
    }

    /** The first of the month [by] months from [day]'s. */
    static int month(int day, int by) {
        Calendar c = at(day / 100 * 100 + 1);
        c.add(Calendar.MONTH, by);
        return key(c);
    }

    /** Whole days from [today] to [day]. */
    static int daysTo(int day, int today) {
        return (int) Math.round((utc(day) - utc(today)) / (double) DAY_MS);
    }

    private static long utc(int day) {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.ROOT);
        c.clear();
        c.set(day / 10000, day / 100 % 100 - 1, day % 100);
        return c.getTimeInMillis();
    }

    /** The month's weeks as whole rows from [firstWeekday] (Calendar's: 1 Sunday, 2 Monday), the days around it too. */
    static int[] monthDays(int day, int firstWeekday) {
        int one = day / 100 * 100 + 1;
        Calendar c = at(one);
        int lead = (c.get(Calendar.DAY_OF_WEEK) - firstWeekday + 7) % 7;
        int rows = (lead + c.getActualMaximum(Calendar.DAY_OF_MONTH) + 6) / 7;
        int[] out = new int[rows * 7];
        for (int i = 0; i < out.length; i++) out[i] = add(one, i - lead);
        return out;
    }

    private static final Pattern WHEN = Pattern.compile("^(\\d{4})-(\\d{2})-(\\d{2})(?:[T ](\\d{2}):(\\d{2})(?::(\\d{2})(?:\\.\\d+)?)?\\s*(Z|[+-]\\d{2}:?\\d{2})?)?$");

    /**
     * The day something comes out here; 0 when it can't be told. One with its hour is turned to this place's time (a
     * show at 9 pm in New York is written as the next day's 2 am in UTC); one at midnight sharp is only a date.
     */
    static int airDay(String released) {
        Matcher m = WHEN.matcher(released == null ? "" : released.trim());
        if (!m.matches()) return 0;
        int y = Integer.parseInt(m.group(1)), mo = Integer.parseInt(m.group(2)), d = Integer.parseInt(m.group(3));
        if (y < 1900 || mo < 1 || mo > 12 || d < 1 || d > 31) return 0;
        int plain = y * 10000 + mo * 100 + d;
        String zone = m.group(7);
        if (m.group(4) == null || zone == null) return plain;
        int h = Integer.parseInt(m.group(4)), mi = Integer.parseInt(m.group(5));
        int off = 0;
        if (!zone.equals("Z")) {
            String z = zone.replace(":", "");
            off = (Integer.parseInt(z.substring(1, 3)) * 60 + Integer.parseInt(z.substring(3, 5))) * (z.charAt(0) == '-' ? -1 : 1);
        }
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.ROOT);
        c.clear();
        c.set(y, mo - 1, d, h, mi - off, 0);
        if (c.get(Calendar.HOUR_OF_DAY) == 0 && c.get(Calendar.MINUTE) == 0) return key(c);
        Calendar here = Calendar.getInstance();
        here.setTimeInMillis(c.getTimeInMillis());
        return key(here);
    }

    /** Every day's titles, each once a day with all its episodes of that day; the specials (season 0) are left out. */
    static TreeMap<Integer, List<Airing>> airings(Collection<Show> shows) {
        TreeMap<Integer, List<Airing>> out = new TreeMap<>();
        for (Show s : shows) {
            Map<Integer, List<Ep>> days = new HashMap<>();
            for (Ep e : s.eps) {
                if (!s.film() && e.season <= 0) continue;
                int d = airDay(e.released);
                if (d == 0) continue;
                List<Ep> l = days.get(d);
                if (l == null) days.put(d, l = new ArrayList<>());
                l.add(e);
            }
            for (Map.Entry<Integer, List<Ep>> x : days.entrySet()) {
                Collections.sort(x.getValue(), (a, b) -> a.season != b.season ? a.season - b.season : a.episode - b.episode);
                List<Airing> l = out.get(x.getKey());
                if (l == null) out.put(x.getKey(), l = new ArrayList<>());
                l.add(new Airing(s, x.getKey(), x.getValue()));
            }
        }
        // what's new first (a premiere, a new season, a film), then by name
        for (List<Airing> l : out.values()) {
            Collections.sort(l, (a, b) -> {
                int x = a.tag() == NONE ? 1 : 0, y = b.tag() == NONE ? 1 : 0;
                return x != y ? x - y : a.show.name.compareToIgnoreCase(b.show.name);
            });
        }
        return out;
    }

    /** How long its add-on isn't asked again: a day; a week for one with nothing ahead and nothing lately. */
    static long askAgain(Show s, int today) {
        for (Ep e : s.eps) {
            int d = airDay(e.released);
            if (d != 0 && daysTo(d, today) > -120) return DAY_MS;
        }
        return 7 * DAY_MS;
    }

    // ---- What's yours ------------------------------------------------------------------------

    /**
     * My list, the series being watched and those watched, each once, with no dates yet; {@code library}: the films
     * watched too, and what was dropped (the Library says their names). The calendar has none on a kids' profile.
     */
    static List<Show> yours(Context c, boolean library) {
        LinkedHashMap<String, Show> out = new LinkedHashMap<>();
        if (!library && Profiles.kids(c)) return new ArrayList<>();
        JSONArray a = Shelves.library(c);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            String id = o.optString("id"), type = o.optString("type", "movie");
            if (!fits(id, type) || out.containsKey(id)) continue;
            out.put(id, new Show(id, type, o.optString("name", id), o.optString("poster"), o.optString("background")));
        }
        for (Progress.Entry e : Progress.shown(c)) {
            if (e.type == null || e.type.equals("movie") || !fits(e.metaId, e.type) || out.containsKey(e.metaId)) continue;
            out.put(e.metaId, new Show(e.metaId, e.type, e.name, e.poster, ""));
        }
        List<Map.Entry<String, Long>> seen = new ArrayList<>(Seen.titles(c).entrySet());
        Collections.sort(seen, (a1, b1) -> Long.compare(b1.getValue(), a1.getValue()));
        java.util.Set<String> eps = Seen.allDone(c);
        int shows = 0, films = 0;
        for (Map.Entry<String, Long> e : seen) {
            boolean film = Seen.film(e.getKey()) && eps.contains(e.getKey());
            if (out.containsKey(e.getKey()) || (film ? !library || ++films > MOST : ++shows > MOST)) continue;
            out.put(e.getKey(), new Show(e.getKey(), film ? "movie" : "series", "", "", ""));
        }
        if (!library) for (String id : ShelfRules.quiet(c)) out.remove(id);
        return new ArrayList<>(out.values());
    }

    private static boolean fits(String id, String type) {
        return id != null && !id.isEmpty() && !id.startsWith("iptv:") && (type.equals("series") || type.equals("anime") || type.equals("movie"));
    }

    /** Those of {@code mine} whose add-on is asked now: new ones, and those asked long enough ago. */
    static List<Show> toAsk(List<Show> mine, Map<String, Show> had, int today) {
        List<Show> ask = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (Show s : mine) {
            Show h = had.get(s.id);
            // a film watched, not saved: only its name was wanted
            if (h != null && s.film() && s.name.isEmpty()) continue;
            if (h == null || now - h.at > askAgain(h, today) || h.at > now) ask.add(s);
        }
        return ask;
    }

    /** Told off the screen's thread as titles come, about once a second, and when the last has. */
    interface Came {
        void some(boolean last);
    }

    /** Asks for {@code ask} on {@code p}'s threads, each put in {@code shows}; all of it kept at the end. */
    static void askAll(final Context app, java.util.concurrent.ExecutorService p, List<Show> ask, final Map<String, Show> shows, final int today, final Came came) {
        final List<Stremio.Addon> addons = Stremio.installed(app);
        final java.util.concurrent.atomic.AtomicInteger left = new java.util.concurrent.atomic.AtomicInteger(ask.size());
        final long[] told = {System.currentTimeMillis()};
        for (final Show s : ask) {
            try {
                p.execute(() -> {
                    try {
                        Show got = ask(addons, s, today);
                        if (got != null) shows.put(got.id, got);
                    } catch (RuntimeException ignored) {
                        // a title whose add-on answers oddly just has no day
                    }
                    boolean last = left.decrementAndGet() == 0, tell = last;
                    synchronized (told) {
                        long t = System.currentTimeMillis();
                        if (t - told[0] > 900) {
                            told[0] = t;
                            tell = true;
                        }
                    }
                    if (tell) came.some(last);
                    if (last) add(app, shows);
                });
            } catch (java.util.concurrent.RejectedExecutionException gone) {
                return; // the page closed
            }
        }
    }

    /** {@code shows} kept with those there (other profiles' too). */
    static synchronized void add(Context c, Map<String, Show> shows) {
        Map<String, Show> had = read(c);
        had.putAll(shows);
        write(c, had.values());
    }

    /** [mine] with its dates, from its add-on; null when none answers. Off the screen's thread. */
    static Show ask(List<Stremio.Addon> addons, Show mine, int today) {
        Stremio.Meta m = Stremio.meta(addons, mine.type, mine.id);
        if (m == null) return null;
        Show s = new Show(mine.id, mine.type, m.name.isEmpty() ? mine.name : m.name, mine.poster.isEmpty() ? m.poster : mine.poster, m.background.isEmpty() ? mine.back : m.background);
        s.at = System.currentTimeMillis();
        if (s.film()) {
            String r = m.raw.optString("released");
            if (keep(r, today)) s.eps.add(new Ep(s.id, 0, 0, "", "", r));
        } else {
            List<Ep> eps = new ArrayList<>();
            for (Stremio.Video v : m.videos) if (v.episode > 0) eps.add(new Ep(v.id, v.season, v.episode, v.title, v.thumbnail, v.released));
            // its last one out is always kept: whether the series was seen to its end
            Ep last = ShelfRules.lastOut(eps, today);
            for (Ep e : eps) if (e == last || keep(e.released, today)) s.eps.add(e);
        }
        return s;
    }

    /** Only what the calendar can show is kept: a year back and all that's ahead. */
    private static boolean keep(String released, int today) {
        int d = airDay(released);
        return d != 0 && daysTo(d, today) > -370;
    }

    // ---- Kept between openings ---------------------------------------------------------------

    private static File file(Context c) {
        return new File(c.getFilesDir(), "calendar2.json");
    }

    static synchronized Map<String, Show> read(Context c) {
        Map<String, Show> out = new HashMap<>();
        File f = file(c);
        if (!f.exists()) return out;
        try (FileInputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
            JSONArray a = new JSONArray(b.toString("UTF-8"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o != null) out.put(o.optString("id"), Show.of(o));
            }
        } catch (IOException | JSONException ignored) {
            // read again from the add-ons
        }
        return out;
    }

    static synchronized void write(Context c, Collection<Show> shows) {
        File f = file(c), half = new File(f.getPath() + ".new");
        try {
            JSONArray a = new JSONArray();
            for (Show s : shows) a.put(s.json());
            try (FileOutputStream o = new FileOutputStream(half)) {
                o.write(a.toString().getBytes("UTF-8"));
            }
            if (!half.renameTo(f)) half.delete();
        } catch (IOException | JSONException ignored) {
            half.delete();
        }
    }
}
