package app.lumen.tv;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Lumen on a phone or an iPad sends what it plays here (the owner, 2026-12-08: "share screen" to the TV), on the
 * DLNA renderer's own port. The first time, the TV shows a four-digit code and the phone types it in; after that
 * the phone holds a key of its own and its sends just play. What comes is a channel, a film or a game (one or more
 * ways to it) or several games for Multi, and the TV plays it itself, in its own player.
 * Asks: GET /lumen/hello (the TV's name), POST /lumen/pair (show a code), POST /lumen/pair/done {code} (the key),
 * POST /lumen/play {title, live, multi, items: [{url, name, headers}]} with the key in X-Lumen-Key.
 * The links hold the person's logins: never logged, never kept.
 */
final class LumenSend {
    private LumenSend() {
    }

    private static final String KEYS = "lumen_send_keys";
    private static final SecureRandom RND = new SecureRandom();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile String code;
    private static volatile long codeUntil;

    /** Whether the request was one of these, answered. */
    static boolean handle(Context app, String name, Socket s, String method, String path, Map<String, String> head, InputStream in) throws IOException {
        if (!path.startsWith("/lumen/")) return false;
        if (method.equals("GET") && path.equals("/lumen/hello")) {
            json(s, 200, obj("name", name, "lumen", "1"));
        } else if (method.equals("POST") && path.equals("/lumen/pair")) {
            code = String.format(java.util.Locale.ROOT, "%04d", RND.nextInt(10000));
            codeUntil = android.os.SystemClock.elapsedRealtime() + 120_000;
            final String c = code;
            MAIN.post(() -> PairCode.show(app, c));
            json(s, 200, obj("ok", "1"));
        } else if (method.equals("POST") && path.equals("/lumen/pair/done")) {
            JSONObject b = read(in, head);
            String c = code;
            if (c == null || android.os.SystemClock.elapsedRealtime() > codeUntil || b == null || !c.equals(b.optString("code"))) {
                json(s, 403, obj("error", "code"));
                return true;
            }
            code = null;
            byte[] k = new byte[24];
            RND.nextBytes(k);
            StringBuilder key = new StringBuilder();
            for (byte x : k) key.append(String.format(java.util.Locale.ROOT, "%02x", x));
            Set<String> keys = new HashSet<>(Prefs.device(app).getStringSet(KEYS, new HashSet<>()));
            keys.add(key.toString());
            Prefs.device(app).edit().putStringSet(KEYS, keys).apply();
            MAIN.post(PairCode::done);
            json(s, 200, obj("key", key.toString(), "name", name));
        } else if (method.equals("POST") && path.equals("/lumen/play")) {
            String key = head.get("x-lumen-key");
            if (key == null || !Prefs.device(app).getStringSet(KEYS, new HashSet<>()).contains(key)) {
                json(s, 401, obj("error", "key"));
                return true;
            }
            JSONObject b = read(in, head);
            if (b == null) {
                json(s, 400, obj("error", "body"));
                return true;
            }
            final List<PlayVideo.Item> items = items(b);
            if (items.isEmpty()) {
                json(s, 400, obj("error", "items"));
                return true;
            }
            final boolean multi = b.optBoolean("multi") && items.size() > 1;
            MAIN.post(() -> {
                if (multi) MultiActivity.startMany(app, items);
                else PlayVideo.start(app, items, 0, items.size() > 1);
            });
            json(s, 200, obj("ok", "1"));
        } else {
            Renderer.raw(s, "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n");
        }
        return true;
    }

    private static List<PlayVideo.Item> items(JSONObject b) {
        List<PlayVideo.Item> out = new ArrayList<>();
        String title = b.optString("title", "Lumen");
        boolean live = b.optBoolean("live", true);
        JSONArray l = b.optJSONArray("items");
        if (l == null) return out;
        for (int i = 0; i < l.length() && i < 40; i++) {
            JSONObject o = l.optJSONObject(i);
            if (o == null) continue;
            String url = o.optString("url", "");
            if (!url.startsWith("http://") && !url.startsWith("https://")) continue;
            Map<String, String> h = new HashMap<>();
            JSONObject hj = o.optJSONObject("headers");
            if (hj != null) {
                for (Iterator<String> it = hj.keys(); it.hasNext(); ) {
                    String k = it.next();
                    h.put(k, hj.optString(k));
                }
            }
            String label = o.optString("label", title);
            PlayVideo.Item it = new PlayVideo.Item(label, url, "", o.optString("name", ""), live, h);
            it.name = o.optString("name", "");
            it.desc = o.optString("desc", "");
            out.add(it);
        }
        return out;
    }

    private static JSONObject read(InputStream in, Map<String, String> head) throws IOException {
        try {
            return new JSONObject(new String(Renderer.body(in, head, 512 * 1024), StandardCharsets.UTF_8));
        } catch (JSONException e) {
            return null;
        }
    }

    private static JSONObject obj(String... kv) {
        JSONObject o = new JSONObject();
        try {
            for (int i = 0; i + 1 < kv.length; i += 2) o.put(kv[i], kv[i + 1]);
        } catch (JSONException ignored) {
        }
        return o;
    }

    private static void json(Socket s, int code, JSONObject o) throws IOException {
        byte[] b = o.toString().getBytes(StandardCharsets.UTF_8);
        String status = code == 200 ? "200 OK" : code == 401 ? "401 Unauthorized" : code == 403 ? "403 Forbidden" : "400 Bad Request";
        Renderer.raw(s, "HTTP/1.1 " + status + "\r\nContent-Type: application/json\r\nContent-Length: " + b.length + "\r\nConnection: close\r\n\r\n" + new String(b, StandardCharsets.UTF_8));
    }
}
