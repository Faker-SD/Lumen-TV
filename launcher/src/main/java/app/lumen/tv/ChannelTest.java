package app.lumen.tv;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What the owner's server accepts, found on their own TV when they ask (Settings → Live TV → Test
 * channels): the account's own answer (status, connections in use of how many, formats it serves),
 * then one channel asked each way in turn (ending × player name), one at a time, a few bytes and
 * closed. The way that answers is kept for every channel. Nothing of the address (it holds the
 * password) is written anywhere: only codes and names.
 */
final class ChannelTest {
    private ChannelTest() {
    }

    static String run(Context c) {
        StringBuilder r = new StringBuilder();
        M3u.Playlist xt = null;
        for (M3u.Playlist p : M3u.lists(c)) if (p.xtream()) {
            xt = p;
            break;
        }
        if (xt == null) return c.getString(R.string.ct_no_xtream);
        // 1. the account, as the server describes it
        String[] formats = {"ts", "m3u8"};
        try {
            JSONObject info = M3u.xtreamJson(xt, null).optJSONObject("user_info");
            if (info != null) {
                String status = info.optString("status", "?");
                String act = info.optString("active_cons", "?"), max = info.optString("max_connections", "?");
                JSONArray f = info.optJSONArray("allowed_output_formats");
                StringBuilder fs = new StringBuilder();
                for (int i = 0; f != null && i < f.length(); i++) fs.append(fs.length() > 0 ? ", " : "").append(f.optString(i));
                r.append(c.getString(R.string.ct_account, status, act, max, fs.length() > 0 ? fs : "?")).append("\n");
                if (f != null && f.length() > 0) {
                    java.util.List<String> keep = new java.util.ArrayList<>();
                    for (String x : formats) for (int i = 0; i < f.length(); i++) if (x.equalsIgnoreCase(f.optString(i))) keep.add(x);
                    if (!keep.isEmpty()) formats = keep.toArray(new String[0]);
                }
                try {
                    if (Integer.parseInt(act) >= Integer.parseInt(max) && Integer.parseInt(max) > 0) {
                        r.append("\n").append(c.getString(R.string.ct_all_in_use, act, max));
                        return r.toString();
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        } catch (IOException | RuntimeException e) {
            r.append(c.getString(R.string.ct_account_unknown)).append("\n");
        }
        // 2. one channel, each way
        List<M3u.Channel> chans = M3u.channels(c, xt);
        if (chans.isEmpty()) return r.append(c.getString(R.string.ct_no_channels)).toString();
        M3u.Channel ch = chans.get(0);
        for (M3u.Channel x : chans) if (x.name.toLowerCase(java.util.Locale.ROOT).contains("news") || x.name.toLowerCase(java.util.Locale.ROOT).contains("noticias")) {
            ch = x;
            break;
        }
        String base = M3u.resolve(c, ch.url);
        r.append("\n").append(c.getString(R.string.ct_trying, Countries.shown(c, ch.name))).append("\n");
        String wonExt = null;
        int wonAgent = -1;
        for (int a = 0; a < PlayVideo.LIVE_AGENTS.length && wonExt == null; a++) {
            for (String ext : formats) {
                String url = base.replaceFirst("\\.(ts|m3u8)$", "." + ext);
                String agent = PlayVideo.LIVE_AGENTS[a];
                String said = ask(c, url, agent);
                r.append("·  .").append(ext).append("  ").append(agent.split("/")[0]).append("  →  ").append(said).append("\n");
                if (said.equals(c.getString(R.string.ct_ok))) {
                    wonExt = ext;
                    wonAgent = a;
                    break;
                }
                try {
                    Thread.sleep(1200);
                } catch (InterruptedException e) {
                    return r.toString();
                }
            }
        }
        if (wonExt != null) {
            Prefs.of(c).edit().putString(PlayVideo.LIVE_EXT, wonExt).putInt(PlayVideo.AGENT_KEY, wonAgent).putBoolean("live_way_ok", true).apply();
            PlayVideo.liveAgent = wonAgent;
            r.append("\n").append(c.getString(R.string.ct_won, "." + wonExt, PlayVideo.LIVE_AGENTS[wonAgent].split("/")[0]));
            Trouble.note("PLAY", "channel test: ." + wonExt + " as " + PlayVideo.LIVE_AGENTS[wonAgent].split("/")[0]);
        } else {
            r.append("\n").append(c.getString(R.string.ct_none));
            Trouble.note("PLAY", "channel test: no way answered");
        }
        return r.toString();
    }

    /** One request: a few bytes of the stream, then closed. What it got, in a word. */
    private static String ask(Context c, String url, String agent) {
        Map<String, String> h = new HashMap<>();
        h.put("User-Agent", agent);
        HttpURLConnection con = null;
        try {
            con = PlayNet.open(url, h, 8_000);
            try (InputStream in = con.getInputStream()) {
                byte[] b = new byte[2048];
                int n = in.read(b);
                if (n <= 0) return c.getString(R.string.ct_empty);
                String head = new String(b, 0, Math.min(n, 16), "ISO-8859-1");
                // an HLS list, or MPEG-TS (0x47 sync byte)
                if (head.startsWith("#EXTM3U") || b[0] == 0x47) return c.getString(R.string.ct_ok);
                return c.getString(R.string.ct_not_video);
            }
        } catch (PlayNet.Failed e) {
            return e.code > 0 ? c.getString(R.string.ct_refused, e.code) : c.getString(R.string.ct_failed);
        } catch (SocketTimeoutException e) {
            return c.getString(R.string.ct_silent);
        } catch (IOException | RuntimeException e) {
            return c.getString(R.string.ct_failed);
        } finally {
            if (con != null) con.disconnect();
        }
    }
}
