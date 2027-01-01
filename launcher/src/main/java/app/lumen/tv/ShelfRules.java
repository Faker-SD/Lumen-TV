package app.lumen.tv;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Library's lists (the owner, 2027-01-01), by the same rules as the phone's and the PC's (shelf_brain.dart): which
 * list a title of yours is on. They sort themselves; one put on a list by hand stays there till it's watched again.
 */
final class ShelfRules {
    static final String WATCHING = "watching", PLAN = "plan", HOLD = "hold", COMPLETED = "completed", DROPPED = "dropped";
    /** Out of the Library, by hand. */
    static final String OFF = "off";
    static final String[] LISTS = {WATCHING, PLAN, HOLD, COMPLETED, DROPPED};
    private static final String KEY = "shelf_marks";
    private static final int MOST = 2000;

    private ShelfRules() { }

    static final class Mark {
        final String list, type, name, poster;
        final long at;

        Mark(String list, long at, String type, String name, String poster) {
            this.list = list;
            this.at = at;
            this.type = type;
            this.name = name;
            this.poster = poster;
        }

        JSONArray json() {
            return new JSONArray().put(list).put(at).put(type).put(name).put(poster);
        }
    }

    static final class Title {
        final String id, type, name, poster, back, year, list;
        final long at;
        final boolean saved, byHand;
        final Progress.Entry place;

        Title(String id, String type, String name, String poster, String back, String year, String list, long at, boolean saved, boolean byHand, Progress.Entry place) {
            this.id = id;
            this.type = type;
            this.name = name;
            this.poster = poster;
            this.back = back;
            this.year = year;
            this.list = list;
            this.at = at;
            this.saved = saved;
            this.byHand = byHand;
            this.place = place;
        }

        boolean film() {
            return type.equals("movie");
        }
    }

    // ---- The rules ---------------------------------------------------------------------------

    static boolean known(String list) {
        for (String l : LISTS) if (l.equals(list)) return true;
        return false;
    }

    /**
     * The list a title is on, or null when it's on none. {@code at}: when it was last watched (0: never); watched after
     * it was put somewhere by hand, it sorts itself again.
     */
    static String of(Mark mark, long at, boolean saved, boolean started, boolean done) {
        if (mark != null && mark.at >= at) {
            if (mark.list.equals(OFF)) return null;
            if (known(mark.list)) return mark.list;
        }
        return done ? COMPLETED : started ? WATCHING : saved ? PLAN : null;
    }

    /** The last episode out by {@code today}, the specials aside; null when none is out. */
    static CalendarData.Ep lastOut(List<CalendarData.Ep> eps, int today) {
        CalendarData.Ep last = null;
        for (CalendarData.Ep e : eps) {
            if (e.season <= 0) continue;
            int d = CalendarData.airDay(e.released);
            if (d == 0 || d > today) continue;
            if (last == null || e.season > last.season || e.season == last.season && e.episode > last.episode) last = e;
        }
        return last;
    }

    /** A series seen to its end: its last episode out is seen, and no other has a date yet. */
    static boolean seenToTheEnd(List<CalendarData.Ep> eps, int today, Set<String> seen) {
        CalendarData.Ep last = lastOut(eps, today);
        if (last == null || !seen.contains(last.id)) return false;
        for (CalendarData.Ep e : eps) if (e.season > 0 && CalendarData.airDay(e.released) > today) return false;
        return true;
    }

    static Map<String, Mark> read(JSONObject o) {
        Map<String, Mark> out = new HashMap<>();
        if (o == null) return out;
        for (Iterator<String> it = o.keys(); it.hasNext(); ) {
            String id = it.next();
            JSONArray a = o.optJSONArray(id);
            if (a != null && a.length() >= 5) out.put(id, new Mark(a.optString(0), a.optLong(1), a.optString(2), a.optString(3), a.optString(4)));
        }
        return out;
    }

    static JSONObject write(Map<String, Mark> m) throws JSONException {
        JSONObject o = new JSONObject();
        for (Map.Entry<String, Mark> e : m.entrySet()) o.put(e.getKey(), e.getValue().json());
        return o;
    }

    /** This device's and the account's together, the later word on each title; the newest kept. */
    static Map<String, Mark> join(Map<String, Mark> mine, Map<String, Mark> theirs) {
        Map<String, Mark> out = new HashMap<>(theirs);
        for (Map.Entry<String, Mark> e : mine.entrySet()) {
            Mark t = out.get(e.getKey());
            if (t == null || e.getValue().at > t.at) out.put(e.getKey(), e.getValue());
        }
        if (out.size() <= MOST) return out;
        List<Map.Entry<String, Mark>> l = new ArrayList<>(out.entrySet());
        Collections.sort(l, (a, b) -> Long.compare(b.getValue().at, a.getValue().at));
        Map<String, Mark> few = new HashMap<>();
        for (int i = 0; i < MOST; i++) few.put(l.get(i).getKey(), l.get(i).getValue());
        return few;
    }

    static boolean same(Map<String, Mark> a, Map<String, Mark> b) {
        if (a.size() != b.size()) return false;
        for (Map.Entry<String, Mark> e : a.entrySet()) {
            Mark x = b.get(e.getKey());
            if (x == null || x.at != e.getValue().at || !x.list.equals(e.getValue().list)) return false;
        }
        return true;
    }

    // ---- Kept on this TV ---------------------------------------------------------------------

    static synchronized Map<String, Mark> marks(Context c) {
        try {
            return read(new JSONObject(Prefs.of(c).getString(KEY, "{}")));
        } catch (JSONException e) {
            return new HashMap<>();
        }
    }

    private static synchronized void keep(Context c, Map<String, Mark> m) {
        try {
            Prefs.of(c).edit().putString(KEY, write(m).toString()).apply();
        } catch (JSONException ignored) {
        }
    }

    /** Put on {@code list} by hand; "" to sort itself again, {@link #OFF} out of the Library. */
    static void put(Context c, String id, String type, String name, String poster, String list) {
        Map<String, Mark> m = marks(c);
        m.put(id, new Mark(list, System.currentTimeMillis(), type, name, poster));
        keep(c, m);
        boolean saved = Shelves.saved(c, id);
        if (!(list.equals(PLAN) && !saved) && !(list.equals(OFF) && saved)) return;
        try {
            Shelves.save(c, new JSONObject().put("id", id).put("type", type).put("name", name).put("poster", poster), list.equals(PLAN));
        } catch (JSONException ignored) {
        }
    }

    /** Save on a title's page, pressed: saved, it's back in the Library; taken off, it isn't planned any more. */
    static void bookmark(Context c, String id, boolean on) {
        Map<String, Mark> m = marks(c);
        Mark was = m.get(id);
        if (was == null || !was.list.equals(on ? OFF : PLAN)) return;
        m.put(id, new Mark("", System.currentTimeMillis(), was.type, was.name, was.poster));
        keep(c, m);
    }

    /**
     * The account's row "shelf" put here and this TV's added: {"v": {title id: [list, when, type, name, poster]}}. The
     * row to send, or null when the account has it all.
     */
    static JSONObject share(Context c, Object remote) throws JSONException {
        JSONObject r = remote instanceof JSONObject ? (JSONObject) remote : null;
        if (remote instanceof String) {
            try {
                r = new JSONObject((String) remote);
            } catch (JSONException ignored) {
            }
        }
        Map<String, Mark> theirs = read(r == null ? null : r.optJSONObject("v")), mine = marks(c), all = join(mine, theirs);
        if (!same(all, mine)) keep(c, all);
        return same(all, theirs) ? null : new JSONObject().put("v", write(all));
    }

    /** Dropped, or out of the Library, and not watched since: nothing of theirs on the calendar. */
    static Set<String> quiet(Context c) {
        Map<String, Long> seen = Seen.titles(c);
        Map<String, Long> going = new HashMap<>();
        for (Progress.Entry e : Progress.all(c)) going.put(e.metaId, e.at);
        Set<String> out = new HashSet<>();
        for (Map.Entry<String, Mark> e : marks(c).entrySet()) {
            Mark m = e.getValue();
            if (!m.list.equals(DROPPED) && !m.list.equals(OFF)) continue;
            Long a = seen.get(e.getKey()), b = going.get(e.getKey());
            if (m.at >= (a == null ? 0 : a) && m.at >= (b == null ? 0 : b)) out.add(e.getKey());
        }
        return out;
    }

    private static String first(String... l) {
        for (String s : l) if (s != null && !s.isEmpty() && !s.equals("null")) return s;
        return "";
    }

    /** Everything of yours, the last touched first; {@code known}: what the add-ons said of each (CalendarData). */
    static List<Title> all(Context c, Map<String, CalendarData.Show> known, int today) {
        Map<String, Progress.Entry> going = new LinkedHashMap<>();
        for (Progress.Entry e : Progress.shown(c)) going.put(e.metaId, e);
        final Map<String, JSONObject> saved = new LinkedHashMap<>();
        final Map<String, Integer> order = new HashMap<>();
        JSONArray a = Shelves.library(c);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            order.put(o.optString("id"), saved.size());
            saved.put(o.optString("id"), o);
        }
        Map<String, Long> seen = Seen.titles(c);
        Set<String> eps = Seen.allDone(c);
        Map<String, Mark> marks = marks(c);
        Set<String> ids = new LinkedHashSet<>(going.keySet());
        ids.addAll(saved.keySet());
        ids.addAll(seen.keySet());
        ids.addAll(marks.keySet());
        List<Title> out = new ArrayList<>();
        for (String id : ids) {
            if (id.isEmpty() || id.startsWith("iptv:")) continue;
            Progress.Entry p = going.get(id);
            JSONObject s = saved.get(id);
            Mark m = marks.get(id);
            CalendarData.Show k = known.get(id);
            Long w = seen.get(id);
            String type = first(s == null ? "" : s.optString("type"), p == null ? "" : p.type, k == null ? "" : k.type, m == null ? "" : m.type);
            if (!type.equals("movie") && !type.equals("series") && !type.equals("anime")) continue;
            String name = first(s == null ? "" : s.optString("name"), p == null ? "" : p.name, k == null ? "" : k.name, m == null ? "" : m.name);
            // watched on another device, and its add-on hasn't said what it is yet
            if (name.isEmpty()) continue;
            boolean film = type.equals("movie");
            boolean part = p != null && p.pos > 0 && !Progress.finished(p);
            boolean done = !part && (film ? w != null : k != null && seenToTheEnd(k.eps, today, eps));
            long at = Math.max(p == null ? 0 : p.at, w == null ? 0 : w);
            String list = of(m, at, s != null, p != null || w != null, done);
            if (list == null) continue;
            boolean hand = m != null && !m.list.isEmpty() && m.at >= at;
            out.add(new Title(id, type, name, first(s == null ? "" : s.optString("poster"), p == null ? "" : p.poster, k == null ? "" : k.poster, m == null ? "" : m.poster),
                    first(s == null ? "" : s.optString("background"), k == null ? "" : k.back), s == null ? "" : s.optString("releaseInfo"), list, hand ? m.at : at, s != null, hand, p));
        }
        // the saved ones keep their own order among those never watched
        Collections.sort(out, (x, y) -> {
            if (x.at != y.at) return Long.compare(y.at, x.at);
            Integer i = order.get(x.id), j = order.get(y.id);
            return Integer.compare(i == null ? 1 << 20 : i, j == null ? 1 << 20 : j);
        });
        return out;
    }
}
