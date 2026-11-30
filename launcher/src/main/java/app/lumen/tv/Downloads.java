package app.lumen.tv;

import android.app.DownloadManager;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.os.StatFs;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Films and episodes kept on the TV to watch without the network, as Vesper's Downloads (owner,
 * 2026-11-29). Android's own download service does the work (it goes on with Lumen closed, and
 * resumes after a dropped connection); Lumen keeps which title each file is, in the profile's
 * settings. Files live in Lumen's own folder on the TV, so they go if Lumen is uninstalled.
 */
final class Downloads {
    private Downloads() {
    }

    private static final String KEY = "downloads";
    /** Off on the TV: downloading is for the phone and tablet app to come (owner, 2026-11-29). */
    static final boolean ON_THIS_DEVICE = false;

    static final class D {
        long id;
        String type = "", metaId = "", videoId = "", name = "", what = "", poster = "", file = "", source = "";

        Progress.Entry entry() {
            Progress.Entry e = new Progress.Entry();
            e.type = type;
            e.metaId = metaId;
            e.videoId = videoId;
            e.name = name;
            e.what = what;
            e.poster = poster;
            return e;
        }

        JSONObject json() throws JSONException {
            return new JSONObject().put("id", id).put("type", type).put("meta", metaId).put("video", videoId).put("name", name)
                    .put("what", what).put("poster", poster).put("file", file).put("source", source);
        }

        static D of(JSONObject o) {
            D d = new D();
            d.id = o.optLong("id");
            d.type = o.optString("type");
            d.metaId = o.optString("meta");
            d.videoId = o.optString("video");
            d.name = o.optString("name");
            d.what = o.optString("what");
            d.poster = o.optString("poster");
            d.file = o.optString("file");
            d.source = o.optString("source");
            return d;
        }
    }

    /** Where a download stands: Android's status, how much has come, of how much. */
    static final class State {
        int status;
        long got, total;

        boolean done() {
            return status == DownloadManager.STATUS_SUCCESSFUL;
        }

        boolean failed() {
            return status == DownloadManager.STATUS_FAILED;
        }

        int percent() {
            return total > 0 ? (int) Math.min(100, got * 100 / total) : 0;
        }
    }

    static synchronized List<D> all(Context c) {
        List<D> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(Prefs.of(c).getString(KEY, "[]"));
            for (int i = 0; i < a.length(); i++) out.add(D.of(a.getJSONObject(i)));
        } catch (JSONException ignored) {
        }
        return out;
    }

    private static void save(Context c, List<D> l) {
        JSONArray a = new JSONArray();
        for (D d : l) {
            try {
                a.put(d.json());
            } catch (JSONException ignored) {
            }
        }
        Prefs.of(c).edit().putString(KEY, a.toString()).commit();
    }

    static D of(Context c, String metaId, String videoId) {
        for (D d : all(c)) if (d.metaId.equals(metaId) && d.videoId.equals(videoId)) return d;
        return null;
    }

    private static File dir(Context c) {
        File d = c.getExternalFilesDir(Environment.DIRECTORY_MOVIES);
        if (d == null) d = new File(c.getFilesDir(), "movies");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    /** Free room where the films go, in bytes. */
    static long free(Context c) {
        try {
            return new StatFs(dir(c).getPath()).getAvailableBytes();
        } catch (RuntimeException e) {
            return -1;
        }
    }

    /** {@code w} started downloading from {@code it}'s address; the record kept. Throws when Android refuses it. */
    static synchronized D start(Context c, Progress.Entry w, PlayVideo.Item it) {
        D had = of(c, w.metaId, w.videoId);
        if (had != null) return had;
        String path = Uri.parse(it.url).getPath();
        String low = path == null ? "" : path.toLowerCase(Locale.ROOT);
        String ext = low.endsWith(".mp4") ? ".mp4" : low.endsWith(".avi") ? ".avi" : low.endsWith(".webm") ? ".webm" : ".mkv";
        String base = (w.name + (w.what.isEmpty() ? "" : " " + w.what)).replaceAll("[^A-Za-z0-9 ._-]", "").trim();
        if (base.isEmpty()) base = "film";
        if (base.length() > 80) base = base.substring(0, 80);
        File to = new File(dir(c), base + " " + Long.toString(System.currentTimeMillis() % 100000) + ext);
        DownloadManager.Request r = new DownloadManager.Request(Uri.parse(it.url));
        r.setTitle(w.name + (w.what.isEmpty() ? "" : " · " + w.what));
        r.setDestinationUri(Uri.fromFile(to));
        r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE);
        r.addRequestHeader("User-Agent", PlayNet.UA);
        for (Map.Entry<String, String> h : it.headers.entrySet()) r.addRequestHeader(h.getKey(), h.getValue());
        DownloadManager dm = (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE);
        D d = new D();
        d.id = dm.enqueue(r);
        d.type = w.type;
        d.metaId = w.metaId;
        d.videoId = w.videoId;
        d.name = w.name;
        d.what = w.what;
        d.poster = w.poster;
        d.file = to.getPath();
        d.source = it.kicker == null ? "" : it.kicker;
        List<D> l = all(c);
        l.add(0, d);
        save(c, l);
        return d;
    }

    static State state(Context c, D d) {
        State s = new State();
        DownloadManager dm = (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE);
        try (Cursor k = dm.query(new DownloadManager.Query().setFilterById(d.id))) {
            if (k != null && k.moveToFirst()) {
                s.status = k.getInt(k.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                s.got = k.getLong(k.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
                s.total = k.getLong(k.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                return s;
            }
        } catch (RuntimeException ignored) {
        }
        // Android no longer knows it: the file there means it came
        File f = new File(d.file);
        s.status = f.isFile() && f.length() > 0 ? DownloadManager.STATUS_SUCCESSFUL : DownloadManager.STATUS_FAILED;
        s.got = s.total = f.length();
        return s;
    }

    /** Stopped if it's coming, its file deleted, the record gone. */
    static synchronized void remove(Context c, D d) {
        DownloadManager dm = (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE);
        try {
            dm.remove(d.id);
        } catch (RuntimeException ignored) {
        }
        //noinspection ResultOfMethodCallIgnored
        new File(d.file).delete();
        List<D> l = all(c);
        for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).id == d.id) l.remove(i);
        save(c, l);
    }

    static String size(long b) {
        if (b <= 0) return "";
        double g = b / 1073741824.0;
        return g >= 1 ? String.format(Locale.getDefault(), "%.1f GB", g) : String.format(Locale.getDefault(), "%d MB", b >> 20);
    }
}
