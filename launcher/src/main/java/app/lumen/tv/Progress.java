package app.lumen.tv;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Continue watching, as Vesper keeps it: a film or an episode watched for more than half a minute
 * is remembered where it was left, newest first, per profile; one watched nearly to the end is
 * done and leaves the list. Movies shows them first; a title's page offers Resume.
 */
final class Progress {
    private static final String KEY = "play_progress";
    private static final int MAX = 30;
    static final long MIN_MS = 30_000;
    /** Settings → Movies → Media: how far into a title it goes on Continue watching. */
    static final String AFTER = "cw_after_ms";

    static long minMs(Context c) {
        return Prefs.of(c).getInt(AFTER, (int) MIN_MS);
    }

    /** What's being watched: enough to show it again and to open it where it was. */
    static final class Entry {
        String type = "", metaId = "", videoId = "", name = "", what = "", poster = "";
        /**
         * The source it played from, by name only, carried to the other devices (the owner, 2026-12-24): its add-on,
         * its release ("b:" binge group or "t:" pack name) and its group ("qxr"), a line each; never its link.
         */
        String src = "";
        long pos, dur, at;

        long left() {
            return Math.max(0, dur - pos);
        }

        float done() {
            return dur > 0 ? Math.min(1f, pos / (float) dur) : 0f;
        }

        JSONObject json() throws JSONException {
            return new JSONObject().put("type", type).put("meta", metaId).put("video", videoId).put("name", name)
                    .put("what", what).put("poster", poster).put("pos", pos).put("dur", dur).put("at", at)
                    .put("src", src.isEmpty() ? null : src);
        }

        static Entry of(JSONObject o) {
            Entry e = new Entry();
            e.type = o.optString("type");
            e.metaId = o.optString("meta");
            e.videoId = o.optString("video");
            e.name = o.optString("name");
            e.what = o.optString("what");
            e.poster = o.optString("poster");
            e.pos = o.optLong("pos");
            e.dur = o.optLong("dur");
            e.at = o.optLong("at");
            e.src = o.optString("src");
            return e;
        }
    }

    private Progress() { }

    static synchronized List<Entry> all(Context c) {
        List<Entry> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(Prefs.of(c).getString(KEY, "[]"));
            for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) != null) out.add(Entry.of(a.optJSONObject(i)));
        } catch (JSONException ignored) {
        }
        return out;
    }

    /** What Continue watching shows here: not the phone's IPTV movies and series ("iptv:…"), which the TV can't open yet. */
    static List<Entry> shown(Context c) {
        List<Entry> out = all(c);
        for (int i = out.size() - 1; i >= 0; i--) if (out.get(i).metaId.startsWith("iptv:")) out.remove(i);
        return out;
    }

    /** The title's place, if it has one (any of its episodes, the latest). */
    static Entry of(Context c, String metaId) {
        for (Entry e : all(c)) if (e.metaId.equals(metaId)) return e;
        return null;
    }

    /** The add-ons (by address) whose films and events stay out of Continue watching, shared with the other devices. */
    static final String NO_RESUME = "no_resume_addons";

    static java.util.Set<String> keptOutSet(Context c) {
        return new java.util.HashSet<>(Prefs.of(c).getStringSet(NO_RESUME, new java.util.HashSet<>()));
    }

    static void setKeptOut(Context c, String url, boolean out) {
        java.util.Set<String> s = keptOutSet(c);
        if (out) s.add(url);
        else s.remove(url);
        Prefs.of(c).edit().putStringSet(NO_RESUME, s).apply();
    }

    /** Whether what the add-on named {@code addonName} plays is kept out of Continue watching. */
    static boolean keptOut(Context c, String addonName) {
        if (addonName == null || addonName.isEmpty()) return false;
        java.util.Set<String> s = keptOutSet(c);
        if (s.isEmpty()) return false;
        for (Stremio.Addon a : Stremio.installed(c)) if (s.contains(a.url) && (addonName.equals(a.name) || addonName.startsWith(a.name))) return true;
        return false;
    }

    /** Past 92 %: that episode or film is done. */
    static boolean finished(Entry e) {
        return e.dur > 0 && e.pos > e.dur * 0.92f;
    }

    /**
     * Done, and gone from the row: a film. A series stays, its page offering the next episode: one finished with
     * no next episode known yet (left in the credits) had gone from the row (the owner, 2026-12-07: Friends, Boy
     * Meets World).
     */
    private static boolean goes(String type, long pos, long dur) {
        boolean done = dur > 0 && pos > dur * 0.92f;
        return done && !(type.equals("series") || type.equals("anime"));
    }

    /** Where {@code e} is now: first in the list; past 92 % a film is done and goes. */
    static synchronized void save(Context c, Entry e) {
        if (e.metaId.isEmpty() || e.pos < minMs(c)) return;
        List<Entry> list = all(c);
        for (int i = list.size() - 1; i >= 0; i--) if (list.get(i).metaId.equals(e.metaId)) {
            // the source named before stays, till another plays
            if (e.src.isEmpty()) e.src = list.get(i).src;
            list.remove(i);
        }
        if (!goes(e.type, e.pos, e.dur)) {
            e.at = System.currentTimeMillis();
            list.add(0, e);
        }
        while (list.size() > MAX) list.remove(list.size() - 1);
        JSONArray a = new JSONArray();
        for (Entry x : list) {
            try {
                a.put(x.json());
            } catch (JSONException ignored) {
            }
        }
        Prefs.of(c).edit().putString(KEY, a.toString()).apply();
    }

    /** Continue watching as a sync put it together, latest first, as they are (their times kept). */
    static synchronized void replace(Context c, List<JSONObject> entries) {
        JSONArray a = new JSONArray();
        for (JSONObject o : entries) {
            if (!goes(o.optString("type"), o.optLong("pos"), o.optLong("dur")) && a.length() < MAX) a.put(o);
        }
        Prefs.of(c).edit().putString(KEY, a.toString()).apply();
    }

    static synchronized void clear(Context c) {
        Prefs.of(c).edit().remove(KEY).apply();
    }

    static synchronized void forget(Context c, String metaId) {
        Entry gone = new Entry();
        gone.metaId = metaId;
        gone.pos = Long.MAX_VALUE;
        gone.dur = 1;
        save(c, gone);
    }

    /**
     * An episode just finished: the next one goes first in Continue watching, from its start (owner, 2026-12-01:
     * the finished one stayed, and the next one, left after two seconds, wasn't there).
     */
    static synchronized void upNext(Context c, Entry next) {
        if (next == null || next.metaId.isEmpty()) return;
        List<Entry> list = all(c);
        String src = next.src;
        for (int i = list.size() - 1; i >= 0; i--) if (list.get(i).metaId.equals(next.metaId)) {
            if (src.isEmpty()) src = list.get(i).src;
            list.remove(i);
        }
        Entry e = new Entry();
        e.src = src;
        e.type = next.type;
        e.metaId = next.metaId;
        e.videoId = next.videoId;
        e.name = next.name;
        e.what = next.what;
        e.poster = next.poster;
        e.pos = 0;
        e.dur = 0;
        e.at = System.currentTimeMillis();
        list.add(0, e);
        while (list.size() > MAX) list.remove(list.size() - 1);
        JSONArray a = new JSONArray();
        for (Entry x : list) {
            try {
                a.put(x.json());
            } catch (JSONException ignored) {
            }
        }
        Prefs.of(c).edit().putString(KEY, a.toString()).apply();
    }

    /** "1h 35m left", "19m left"; "Up next" for an episode not begun. */
    static String left(Context c, Entry e) {
        if (e.dur <= 0 || finished(e)) return c.getString(R.string.cw_up_next);
        long m = Math.max(1, e.left() / 60_000);
        String t = m >= 60 ? (m / 60) + "h " + (m % 60) + "m" : m + "m";
        return c.getString(R.string.cw_left, t);
    }
}
