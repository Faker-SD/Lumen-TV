package app.lumen.tv;

import android.content.Context;

import org.json.JSONObject;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;

/**
 * Check Lumen (the owner, 2026-12-25): the internet, the Lumen account, each Live TV list and each add-on asked once,
 * and what's wrong said in plain words, so it's plain whether it's the connection, a provider or Lumen. Only servers
 * Lumen already uses are asked, and nothing is sent anywhere. An address is never shown nor kept.
 */
final class CheckUp {
    private CheckUp() { }

    static final int OK = 0, WARN = 1, BAD = 2;

    static final class Line {
        final int how;
        /** "net", "account", "list", "addon" or "room": what kind of thing it is. */
        final String kind, name, said;

        Line(int how, String kind, String name, String said) {
            this.how = how;
            this.kind = kind;
            this.name = name;
            this.said = said;
        }
    }

    interface Told {
        void line(Line l);
    }

    /** Everything asked, each answer told as it comes, in order. Off the main thread. */
    static List<Line> run(final Context c, Told told) {
        List<Line> out = new ArrayList<>();
        Line net = net(c);
        out.add(net);
        told.line(net);
        // with no internet the rest would all say the same
        if (net.how != BAD) {
            List<Callable<Line>> ask = new ArrayList<>();
            ask.add(() -> account(c));
            for (final M3u.Playlist p : M3u.lists(c)) ask.add(() -> list(c, p));
            for (final Stremio.Addon a : Stremio.installed(c)) ask.add(() -> {
                String[] h = addon(c, a);
                return new Line(h[0].equals("ok") ? OK : h[0].equals("empty") ? WARN : BAD, "addon", a.name, h[1]);
            });
            ExecutorService pool = Compat.pool("check-up", 4);
            List<Future<Line>> got = new ArrayList<>();
            for (Callable<Line> x : ask) got.add(pool.submit(x));
            for (Future<Line> f : got) {
                try {
                    Line l = f.get();
                    out.add(l);
                    told.line(l);
                } catch (Exception e) {
                    // one that couldn't be asked is left out; the others go on
                    Trouble.caught("check up", e);
                }
            }
            pool.shutdownNow();
        }
        Line room = room(c);
        out.add(room);
        told.line(room);
        return out;
    }

    /** What it comes to, in one line. */
    static int sum(List<Line> all) {
        int lists = 0, addons = 0;
        boolean account = false, room = false;
        for (Line l : all) {
            if (l.how != BAD) continue;
            if (l.kind.equals("net")) return R.string.cu_sum_net;
            if (l.kind.equals("list")) lists++;
            if (l.kind.equals("addon")) addons++;
            account |= l.kind.equals("account");
            room |= l.kind.equals("room");
        }
        if (lists > 0) return R.string.cu_sum_list;
        if (addons > 0) return R.string.cu_sum_addon;
        if (account) return R.string.cu_sum_account;
        if (room) return R.string.cu_sum_room;
        return R.string.cu_sum_ok;
    }

    private static Line net(Context c) {
        String name = c.getString(R.string.cu_net);
        long best = -1;
        for (String u : new String[]{Brand.repoUrl(), LumenSync.SERVER + "/auth/v1/health"}) {
            long t = android.os.SystemClock.uptimeMillis();
            if (code(u, 8_000) > 0) {
                best = android.os.SystemClock.uptimeMillis() - t;
                break;
            }
        }
        if (best < 0) return new Line(BAD, "net", name, c.getString(R.string.cu_net_none));
        return best > 4_000 ? new Line(WARN, "net", name, c.getString(R.string.cu_net_slow)) : new Line(OK, "net", name, c.getString(R.string.cu_ok));
    }

    private static Line account(Context c) {
        String name = c.getString(R.string.cu_account);
        if (!LumenSync.signedIn(c)) return new Line(WARN, "account", name, c.getString(R.string.cu_account_out));
        return LumenSync.answers(c) ? new Line(OK, "account", name, c.getString(R.string.cu_ok)) : new Line(BAD, "account", name, c.getString(R.string.cu_account_bad));
    }

    private static Line list(Context c, M3u.Playlist p) {
        try {
            if (p.xtream()) {
                JSONObject o = M3u.xtreamJson(p, null).optJSONObject("user_info");
                if (o == null) return new Line(BAD, "list", p.name, c.getString(R.string.cu_list_down));
                if ("0".equals(o.optString("auth"))) return new Line(BAD, "list", p.name, c.getString(R.string.cu_list_login));
                String status = o.optString("status", "");
                if (status.equalsIgnoreCase("Expired")) return new Line(BAD, "list", p.name, c.getString(R.string.cu_list_expired));
                if (!status.isEmpty() && !status.equalsIgnoreCase("Active")) return new Line(BAD, "list", p.name, c.getString(R.string.cu_list_off));
                long left = daysLeft(o.optString("exp_date", ""), System.currentTimeMillis());
                if (left >= 0 && left <= 7) return new Line(WARN, "list", p.name, c.getString(R.string.cu_list_soon, left));
                int most = o.optInt("max_connections", 0), on = o.optInt("active_cons", 0);
                if (most > 0 && on >= most) return new Line(WARN, "list", p.name, c.getString(R.string.cu_list_full, on, most));
                return new Line(OK, "list", p.name, c.getString(R.string.cu_ok));
            }
            // one kept on the TV itself has no server to ask
            if (!p.url.startsWith("http")) return new Line(OK, "list", p.name, c.getString(R.string.cu_ok));
            int code = code(p.url, 20_000);
            return new Line(code >= 200 && code < 400 ? OK : BAD, "list", p.name, c.getString(said(code)));
        } catch (PlayNet.Failed e) {
            return new Line(BAD, "list", p.name, c.getString(said(e.code)));
        } catch (IOException | RuntimeException e) {
            return new Line(BAD, "list", p.name, c.getString(R.string.cu_list_down));
        }
    }

    static int said(int code) {
        if (code >= 200 && code < 400) return R.string.cu_ok;
        if (code == 401) return R.string.cu_list_login;
        if (code == 403 || code == 456 || code == 458 || code == 429) return R.string.cu_list_refused;
        if (code == 404 || code == 410) return R.string.cu_list_gone;
        return R.string.cu_list_down;
    }

    /** Whole days till {@code exp} (seconds since 1970, as an Xtream server says it); -1: it doesn't say, or never ends. */
    static long daysLeft(String exp, long nowMs) {
        try {
            long at = Long.parseLong(exp.trim()) * 1000;
            return at <= 0 ? -1 : Math.max(0, (at - nowMs) / 86_400_000L);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static Line room(Context c) {
        long free = c.getFilesDir().getUsableSpace() >> 20;
        String name = c.getString(R.string.cu_room);
        return free < 200 ? new Line(BAD, "room", name, c.getString(R.string.cu_room_none, free))
                : free < 500 ? new Line(WARN, "room", name, c.getString(R.string.cu_room_low, free)) : new Line(OK, "room", name, c.getString(R.string.cu_room_ok, free));
    }

    /** What {@code url}'s server answers, its page left unread; 0 when it doesn't. */
    private static int code(String url, int ms) {
        HttpURLConnection h = null;
        try {
            h = (HttpURLConnection) new java.net.URL(url).openConnection();
            h.setConnectTimeout(ms);
            h.setReadTimeout(ms);
            h.setInstanceFollowRedirects(true);
            h.setRequestProperty("User-Agent", PlayNet.UA);
            return h.getResponseCode();
        } catch (IOException | RuntimeException e) {
            return 0;
        } finally {
            if (h != null) h.disconnect();
        }
    }

    /** Asked of an add-on now: {"ok"|"empty"|"bad", in plain words}. Off the main thread. */
    static String[] addon(Context c0, Stremio.Addon a) {
        if (a.needsSetup) return new String[]{"bad", c0.getString(R.string.addon_h_setup)};
        java.net.HttpURLConnection c = null;
        try {
            c = (java.net.HttpURLConnection) new java.net.URL(a.url).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            c.setInstanceFollowRedirects(true);
            int code = c.getResponseCode();
            if (code == 401 || code == 403) return new String[]{"bad", c0.getString(R.string.addon_h_refused)};
            if (code == 404 || code == 410) return new String[]{"bad", c0.getString(R.string.addon_h_gone)};
            if (code >= 500) return new String[]{"bad", c0.getString(R.string.addon_h_server)};
            if (code >= 400) return new String[]{"bad", c0.getString(R.string.addon_h_refused)};
        } catch (java.net.SocketTimeoutException e) {
            return new String[]{"bad", c0.getString(R.string.addon_h_slow)};
        } catch (java.net.UnknownHostException e) {
            return new String[]{"bad", c0.getString(R.string.addon_h_nohost)};
        } catch (IOException | RuntimeException e) {
            return new String[]{"bad", c0.getString(R.string.addon_h_server)};
        } finally {
            if (c != null) c.disconnect();
        }
        // it answers; its first catalog asked too, for whether Movies' rows get titles from it
        for (Stremio.Catalog k : a.catalogs) {
            if (k.required.contains("search") || !k.required.isEmpty()) continue;
            try {
                return Stremio.catalog(a, k, null, 0).isEmpty() ? new String[]{"empty", c0.getString(R.string.addon_h_empty)}
                        : new String[]{"ok", c0.getString(R.string.addon_h_ok)};
            } catch (IOException | RuntimeException e) {
                return new String[]{"bad", c0.getString(R.string.addon_h_rows_fail)};
            }
        }
        return new String[]{"ok", c0.getString(R.string.addon_h_ok_streams)};
    }
}
