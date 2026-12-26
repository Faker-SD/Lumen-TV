package app.lumen.tv;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Lumen's own account (Supabase), as Lumen Mobile has it: the same username and password, the same
 * Continue watching, add-ons, MDBList key and Sports choices on the TV and the phone. The lists go up
 * locked with the owner's sync code (AES-GCM, the key by PBKDF2-SHA256), so the server never reads them.
 * Kept on this TV only (device prefs); the server's words never reach the screen.
 */
final class LumenSync {
    private LumenSync() {
    }

    static final String SERVER = "https://npykamabzkusungzcsbr.supabase.co";
    static final String KEY = "sb_publishable_gACX6Pq2vMChACXQleOkkg_6F54ty5u";
    private static final String DOMAIN = "users.lumentv.app";

    private static SharedPreferences p(Context c) {
        return Prefs.device(c);
    }

    static boolean signedIn(Context c) {
        return !p(c).getString("lumen_refresh", "").isEmpty();
    }

    static String user(Context c) {
        String e = p(c).getString("lumen_email", "");
        return e.endsWith("@" + DOMAIN) ? e.substring(0, e.length() - DOMAIN.length() - 1) : e;
    }

    static String code(Context c) {
        return p(c).getString("lumen_code", "");
    }

    static void signOut(Context c) {
        SharedPreferences.Editor e = p(c).edit().remove("lumen_refresh").remove("lumen_access").remove("lumen_email").remove("lumen_expires")
                .remove("lumen_lists_seen").remove("lumen_lists_plain");
        // the account's copy kept here goes too (another account may sign in next)
        for (String k : p(c).getAll().keySet()) if (k.startsWith("rc:") || k.startsWith("rcat:")) e.remove(k);
        e.apply();
    }

    /** What Lumen keeps of a profile's settings when it starts clean: what makes them Play's (Movies, Live TV, add-ons). */
    static final String[] PLAY_KEYS = {"play_", "movies_", "live_", "iptv", "xt_", "epg", "guide", "m3u", "mdblist", "tmdb",
            "cw_", "rc:", "rcat:", "lumen_lists", "lumen_b:", "lumen_bases", "no_resume_addons", "film_only", "trailer_in", "pick_",
            "tv_langs_sent", "ls_prof_", "ph_collections", "ph_country", "ph_library", "ph_movies", "ph_player", "ph_resume"};

    /**
     * Out of the account and Lumen's Play clean on this TV, as just put on (the owner, 2026-12-14: signed out,
     * everything stayed): add-ons, Live TV lists, Movies rows, Continue watching and the other profiles go. Sports
     * stays (scores, leagues, teams), and so does the home screen with its apps. Lumen opens again after.
     */
    static void signOutClean(Context c) {
        // what was watched here goes up first, so signing in again finds it (the owner, 2026-12-22: episodes of
        // Friends were gone after signing out and in); a sync that can't reach the account doesn't hold it up
        final Context app = c.getApplicationContext();
        new SafeThread(() -> {
            try {
                if (signedIn(app)) sync(app);
            } catch (RuntimeException ignored) {
            }
            signOut(app);
            clean(app);
        }, "sign-out").start();
    }

    /** Lumen's Play clean on this TV without an account in it (signed out before this cleared anything). */
    static void clean(Context c) {
        signOut(c);
        for (Profiles.Profile pr : Profiles.all(c)) {
            SharedPreferences sp = c.getSharedPreferences(Profiles.file(pr.id), Context.MODE_PRIVATE);
            SharedPreferences.Editor e = sp.edit();
            for (String k : sp.getAll().keySet()) {
                for (String w : PLAY_KEYS) {
                    if (k.startsWith(w)) {
                        e.remove(k);
                        break;
                    }
                }
            }
            e.commit();
        }
        Profiles.reset(c);
        // the device's own copy of the account's things
        SharedPreferences d = Prefs.device(c);
        SharedPreferences.Editor e = d.edit();
        for (String k : d.getAll().keySet()) if (k.startsWith("rc:") || k.startsWith("rcat:") || k.startsWith("lumen_lists") || k.startsWith("lumen_b")) e.remove(k);
        e.commit();
        // opened afresh, so nothing held in memory stays
        android.content.Intent i = c.getPackageManager().getLaunchIntentForPackage(c.getPackageName());
        if (i != null) {
            i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK);
            c.startActivity(i);
        }
        Runtime.getRuntime().exit(0);
    }

    // ---- the web -------------------------------------------------------------------------------

    private static final class Reply {
        int code;
        String body = "";
    }

    private static Reply call(String method, String path, String token, String body, Map<String, String> more) {
        Reply r = new Reply();
        HttpURLConnection h = null;
        try {
            h = (HttpURLConnection) new URL(SERVER + path).openConnection();
            h.setRequestMethod(method);
            h.setConnectTimeout(15_000);
            h.setReadTimeout(20_000);
            h.setRequestProperty("apikey", KEY);
            h.setRequestProperty("Content-Type", "application/json");
            if (token != null) h.setRequestProperty("Authorization", "Bearer " + token);
            if (more != null) for (Map.Entry<String, String> e : more.entrySet()) h.setRequestProperty(e.getKey(), e.getValue());
            if (body != null) {
                h.setDoOutput(true);
                try (OutputStream o = h.getOutputStream()) {
                    o.write(body.getBytes(StandardCharsets.UTF_8));
                }
            }
            r.code = h.getResponseCode();
            InputStream in = r.code >= 400 ? h.getErrorStream() : h.getInputStream();
            if (in != null) {
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
                in.close();
                r.body = b.toString("UTF-8");
            }
        } catch (Exception e) {
            r.code = -1;
        } finally {
            if (h != null) h.disconnect();
        }
        return r;
    }

    private static void keep(Context c, JSONObject j) {
        SharedPreferences.Editor e = p(c).edit();
        e.putString("lumen_access", j.optString("access_token", ""));
        if (!j.optString("refresh_token", "").isEmpty()) e.putString("lumen_refresh", j.optString("refresh_token"));
        e.putLong("lumen_expires", System.currentTimeMillis() + j.optLong("expires_in", 3600) * 1000 - 60_000);
        JSONObject u = j.optJSONObject("user");
        if (u != null && !u.optString("email", "").isEmpty()) e.putString("lumen_email", u.optString("email"));
        e.commit();
    }

    /** Null when signed in, else why not, in plain words. Off the main thread. */
    static String signIn(Context c, String user, String pass, boolean make) {
        String u = user == null ? "" : user.trim().toLowerCase(java.util.Locale.ROOT);
        if (!u.matches("[a-z0-9._-]{3,30}")) return "A username is 3 to 30 letters, numbers, dots, dashes or underscores.";
        String body;
        try {
            body = new JSONObject().put("email", u + "@" + DOMAIN).put("password", pass).toString();
        } catch (org.json.JSONException e) {
            return "That didn't work.";
        }
        Reply r = call("POST", make ? "/auth/v1/signup" : "/auth/v1/token?grant_type=password", null, body, null);
        if (r.code < 0) return "Couldn't reach the Lumen server. Check the TV's connection.";
        String b = r.body.toLowerCase(java.util.Locale.ROOT);
        if (r.code >= 300) {
            if (b.contains("invalid")) return "That username and password don't match an account. New? Choose Create a new account.";
            if (b.contains("already")) return "That username is taken. Sign in instead.";
            if (b.contains("not confirmed")) return "The Lumen server still asks to confirm by email (Supabase: turn off Confirm email).";
            return "The Lumen server didn't take that (" + r.code + ").";
        }
        try {
            JSONObject j = new JSONObject(r.body);
            if (j.optString("access_token", "").isEmpty()) return "The Lumen server still asks to confirm by email (Supabase: turn off Confirm email).";
            keep(c, j);
            p(c).edit().putString("lumen_email", u + "@" + DOMAIN).commit();
            takeListCode(c, u + "@" + DOMAIN, pass);
            return null;
        } catch (org.json.JSONException e) {
            return "The Lumen server answered oddly.";
        }
    }

    static void setCode(Context c, String code) {
        p(c).edit().putString("lumen_code", code == null ? "" : code.trim()).commit();
    }

    /**
     * The key the Live TV lists are locked with, from the account's email and password: the same as the PC's and the
     * phone's (the owner, 2026-12-22: no sync code to type). The server never has the password, so it can't open them.
     */
    static String listCodeFor(String login, String pass) {
        try {
            byte[] h = java.security.MessageDigest.getInstance("SHA-256").digest(("lumen-lists|" + login.trim().toLowerCase(java.util.Locale.ROOT) + "|" + pass).getBytes(StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder();
            for (byte x : h) b.append(String.format(java.util.Locale.ROOT, "%02x", x & 0xff));
            return b.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            return "";
        }
    }

    /** A sync code from before (the phone's, say), kept aside to open lists still locked with it. */
    static void keepOldCode(Context c, String code) {
        String cd = code == null ? "" : code.trim();
        if (cd.length() >= 6 && !cd.equals(code(c))) p(c).edit().putString("lumen_code_old", cd).commit();
    }

    /** Keeps the lists' key from the password just typed; a sync code here before stays aside to lock them again. */
    private static void takeListCode(Context c, String login, String pass) {
        String code = listCodeFor(login, pass), had = code(c);
        if (code.isEmpty()) return;
        SharedPreferences.Editor e = p(c).edit().putString("lumen_code", code);
        if (!had.isEmpty() && !had.equals(code)) e.putString("lumen_code_old", had);
        e.commit();
    }

    private static String token(Context c) {
        SharedPreferences s = p(c);
        if (System.currentTimeMillis() < s.getLong("lumen_expires", 0) && !s.getString("lumen_access", "").isEmpty()) return s.getString("lumen_access", "");
        String refresh = s.getString("lumen_refresh", "");
        if (refresh.isEmpty()) return null;
        try {
            Reply r = call("POST", "/auth/v1/token?grant_type=refresh_token", null, new JSONObject().put("refresh_token", refresh).toString(), null);
            if (r.code >= 300 || r.code < 0) return null;
            keep(c, new JSONObject(r.body));
            return p(c).getString("lumen_access", null);
        } catch (Exception e) {
            return null;
        }
    }

    /** Whether the account answers with this TV signed in to it. Off the main thread. */
    static boolean answers(Context c) {
        String t = token(c);
        if (t == null) return false;
        Reply r = call("GET", "/auth/v1/user", t, null, null);
        return r.code >= 200 && r.code < 300;
    }

    /** The account as reports name it ("TV report [1a2b3c4d]"), or "" signed out: a piece of a sum of its number. */
    static String shortName(Context c) {
        try {
            String[] p = p(c).getString("lumen_access", "").split("\\.");
            if (p.length < 2) return "";
            String id = new JSONObject(new String(android.util.Base64.decode(p[1], android.util.Base64.URL_SAFE), StandardCharsets.UTF_8)).optString("sub");
            if (id.isEmpty()) return "";
            byte[] d = java.security.MessageDigest.getInstance("MD5").digest(id.getBytes(StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 4; i++) b.append(String.format(java.util.Locale.ROOT, "%02x", d[i]));
            return b.toString();
        } catch (Exception e) {
            return "";
        }
    }

    /**
     * A problem report sent as it is, with nothing to scan or sign (the owner, 2026-12-25): the account's server
     * opens the public issue with a key only it holds (tools/server/reports.sql). False when it didn't take it.
     * Off the main thread.
     */
    static boolean sendReport(Context c, String title, String body) {
        String t = token(c);
        if (t == null) return false;
        try {
            Reply r = call("POST", "/rest/v1/rpc/lumen_report", t, new JSONObject().put("app", "TV").put("title", title).put("body", body).toString(), null);
            return r.code >= 200 && r.code < 300;
        } catch (org.json.JSONException e) {
            return false;
        }
    }

    // ---- the lock ------------------------------------------------------------------------------

    /** PBKDF2-HMAC-SHA256, one 32-byte block (the phone's cryptography package gives the same). */
    private static byte[] derive(String code, byte[] salt) throws Exception {
        javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new javax.crypto.spec.SecretKeySpec(code.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] first = new byte[salt.length + 4];
        System.arraycopy(salt, 0, first, 0, salt.length);
        first[first.length - 1] = 1;
        byte[] u = mac.doFinal(first), t = u.clone();
        for (int i = 1; i < 120_000; i++) {
            u = mac.doFinal(u);
            for (int k = 0; k < t.length; k++) t[k] ^= u[k];
        }
        return t;
    }

    static JSONObject lock(String plain, String code) throws Exception {
        java.security.SecureRandom rnd = new java.security.SecureRandom();
        byte[] salt = new byte[16], iv = new byte[12];
        rnd.nextBytes(salt);
        rnd.nextBytes(iv);
        javax.crypto.Cipher ci = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
        ci.init(javax.crypto.Cipher.ENCRYPT_MODE, new javax.crypto.spec.SecretKeySpec(derive(code, salt), "AES"), new javax.crypto.spec.GCMParameterSpec(128, iv));
        byte[] out = ci.doFinal(plain.getBytes(StandardCharsets.UTF_8));
        return new JSONObject().put("v", "1").put("salt", b64(salt)).put("iv", b64(iv)).put("data", b64(out));
    }

    private static String b64(byte[] b) {
        return android.util.Base64.encodeToString(b, android.util.Base64.NO_WRAP);
    }

    // ---- the parts -----------------------------------------------------------------------------

    /** The lists as the phone takes them (as To your phone gives them). */
    private static JSONArray lists(Context c) throws org.json.JSONException {
        JSONArray lists = new JSONArray();
        for (M3u.Playlist pl : M3u.lists(c)) {
            lists.put(new JSONObject().put("name", pl.name).put("kind", pl.kind).put("url", pl.url).put("user", pl.user).put("pass", pl.pass).put("epg", pl.epg));
        }
        return lists;
    }

    /** The devices on the account, as the last sync saw them: "Lumen TV · Chromecast", "iPhone"… with when last seen. */
    static volatile List<String[]> devices = new ArrayList<>();
    /** The other devices' copies of their things, as the last sync saw them: {id, name, kind, at}. */
    static volatile List<String[]> copies = new ArrayList<>();

    static String deviceId(Context c) {
        String id = p(c).getString("lumen_device", "");
        if (id.isEmpty()) {
            id = java.util.UUID.randomUUID().toString();
            p(c).edit().putString("lumen_device", id).apply();
        }
        return id;
    }

    /**
     * "Bring everything from…": another device's things (its copy from its last sync) put on the account as they
     * are, then taken here whole: what's only on this TV goes. The other devices take it at their next sync.
     */
    static synchronized String takeFrom(Context c, String id) {
        String t = token(c);
        if (t == null) return "Sign in again on the TV: the session ended.";
        Reply r = call("GET", "/rest/v1/lumen_state?select=value&key=eq.snap:" + id, t, null, null);
        if (r.code < 0) return "Couldn't reach the Lumen server.";
        if (r.code >= 300) return "The Lumen server didn't answer (" + r.code + ").";
        try {
            JSONArray rows = new JSONArray(r.body);
            JSONObject snap = rows.length() > 0 ? rows.getJSONObject(0).optJSONObject("value") : null;
            JSONObject parts = snap == null ? null : snap.optJSONObject("parts");
            if (parts == null) return "That device hasn't kept a copy yet: sync it once, then try again.";
            JSONArray up = new JSONArray();
            java.util.Iterator<String> it = parts.keys();
            while (it.hasNext()) {
                String k = it.next();
                up.put(row(k, parts.get(k)));
            }
            if (snap.optJSONObject("lists") != null) up.put(row("lists", snap.getJSONObject("lists")));
            // another TV's: its own settings too, once its things are here
            tvFrom = snap.optJSONObject("tv");
            Map<String, String> more = new HashMap<>();
            more.put("Prefer", "resolution=merge-duplicates,return=minimal");
            Reply w = call("POST", "/rest/v1/lumen_state?on_conflict=user_id,key", t, up.toString(), more);
            if (w.code < 0 || w.code >= 300) return "The Lumen server didn't keep the changes (" + w.code + ").";
        } catch (Exception e) {
            Trouble.caught("take from", e);
            return "That device's copy couldn't be read. Try again.";
        }
        Sync3.takeAll = true;
        String err;
        try {
            err = sync(c);
        } finally {
            Sync3.takeAll = false;
        }
        if (err == null && tvFrom != null) takeTvSettings(c, tvFrom);
        return err;
    }

    /** The TV's own settings worth taking to another TV: how Movies look, sources, subtitles, episodes' ends. */
    private static final String[] TV_KEYS = {"movies_", "src_", "sub_", "audio_lang", "next_mode", "ctl_hide_ms", "play_buffer_ms",
            "film_click", "cw_after_ms", "sports_teams_row", "sports_hidden", "sports_off_leagues", "live_shift", "resume_at_once"};
    /** Not the delay (each title's own) nor the wallpaper sources. */
    private static final java.util.Set<String> TV_SKIP = new java.util.HashSet<>(java.util.Arrays.asList(
            "sub_delay", "src_bing", "src_spotlight", "src_unsplash", "src_wallhaven", "src_wikimedia"));

    private static boolean tvKey(String k) {
        if (TV_SKIP.contains(k)) return false;
        for (String x : TV_KEYS) if (k.startsWith(x)) return true;
        return false;
    }

    private static JSONObject tvSettings(Context c) throws org.json.JSONException {
        JSONObject out = new JSONObject();
        for (Map.Entry<String, ?> e : Prefs.of(c).getAll().entrySet()) {
            if (!tvKey(e.getKey())) continue;
            Object v = e.getValue();
            String t = v instanceof Integer ? "i" : v instanceof Long ? "l" : v instanceof Boolean ? "b" : v instanceof Float ? "f" : v instanceof String ? "s" : v instanceof Set ? "set" : null;
            if (t == null) continue;
            out.put(e.getKey(), new JSONObject().put("t", t).put("v", v instanceof Set ? new JSONArray((Set<?>) v) : v));
        }
        return out;
    }

    private static JSONObject tvFrom;

    private static void takeTvSettings(Context c, JSONObject tv) {
        SharedPreferences.Editor e = Prefs.of(c).edit();
        java.util.Iterator<String> it = tv.keys();
        while (it.hasNext()) {
            String k = it.next();
            if (!tvKey(k)) continue;
            JSONObject x = tv.optJSONObject(k);
            if (x == null) continue;
            switch (x.optString("t")) {
                case "i": e.putInt(k, x.optInt("v")); break;
                case "l": e.putLong(k, x.optLong("v")); break;
                case "b": e.putBoolean(k, x.optBoolean("v")); break;
                case "f": e.putFloat(k, (float) x.optDouble("v")); break;
                case "s": e.putString(k, x.optString("v")); break;
                case "set": {
                    Set<String> v = new java.util.HashSet<>();
                    JSONArray a = x.optJSONArray("v");
                    for (int i = 0; a != null && i < a.length(); i++) v.add(a.optString(i));
                    e.putStringSet(k, v);
                    break;
                }
                default: break;
            }
        }
        e.apply();
        tvFrom = null;
    }

    /**
     * The account's parts from their times: only those changed since the last sync are downloaded, the rest come
     * from the copy kept here (owner, 2026-12-01: the free plan's 5 GB of downloads a month). Null when the
     * server didn't answer.
     */
    private static JSONArray rows(Context c, String t, JSONArray times) throws org.json.JSONException {
        SharedPreferences sp = p(c);
        Map<String, String> at = new HashMap<>();
        List<String> fresh = new ArrayList<>();
        for (int i = 0; i < times.length(); i++) {
            String k = times.getJSONObject(i).getString("key"), u = times.getJSONObject(i).optString("updated_at");
            at.put(k, u);
            if (!u.equals(sp.getString("rcat:" + k, null)) || sp.getString("rc:" + k, null) == null) fresh.add(k);
        }
        SharedPreferences.Editor e = sp.edit();
        Map<String, Object> got = new HashMap<>();
        for (int i = 0; i < fresh.size(); i += 40) {
            StringBuilder in = new StringBuilder();
            for (String k : fresh.subList(i, Math.min(fresh.size(), i + 40))) in.append(in.length() > 0 ? "," : "").append('"').append(k.replace("\"", "")).append('"');
            String q;
            try {
                q = java.net.URLEncoder.encode(in.toString(), "UTF-8").replace("+", "%20");
            } catch (java.io.UnsupportedEncodingException x) {
                return null;
            }
            Reply g = call("GET", "/rest/v1/lumen_state?select=key,value,updated_at&key=in.(" + q + ")", t, null, null);
            if (g.code < 0 || g.code >= 300) return null;
            JSONArray a = new JSONArray(g.body);
            for (int j = 0; j < a.length(); j++) {
                JSONObject o = a.getJSONObject(j);
                String k = o.getString("key");
                Object v = o.opt("value");
                got.put(k, v);
                e.putString("rc:" + k, String.valueOf(v instanceof JSONObject || v instanceof JSONArray ? v.toString() : JSONObject.wrap(v)));
                e.putString("rcat:" + k, o.optString("updated_at"));
            }
        }
        // gone from the account: gone from the copy here too
        for (String k : sp.getAll().keySet()) {
            if (k.startsWith("rc:") && !at.containsKey(k.substring(3))) e.remove(k);
            if (k.startsWith("rcat:") && !at.containsKey(k.substring(5))) e.remove(k);
        }
        e.apply();
        JSONArray out = new JSONArray();
        for (Map.Entry<String, String> x : at.entrySet()) {
            Object v = got.containsKey(x.getKey()) ? got.get(x.getKey()) : parse(sp.getString("rc:" + x.getKey(), null));
            out.put(new JSONObject().put("key", x.getKey()).put("value", v == null ? JSONObject.NULL : v));
        }
        return out;
    }

    private static Object parse(String s) {
        if (s == null) return null;
        try {
            return new org.json.JSONTokener(s).nextValue();
        } catch (org.json.JSONException e) {
            return null;
        }
    }

    /** Both ways, as on the phone; null when done, else why not. Off the main thread. */
    /** Told when a sync changed Continue watching here (home's and Play's pages read their row again). */
    static final java.util.Set<Runnable> progressHeard = new java.util.concurrent.CopyOnWriteArraySet<>();

    static synchronized String sync(Context c) {
        String t = token(c);
        if (t == null) return signedIn(c) ? "Sign in again on the TV: the session ended." : null;
        Reply r = call("GET", "/rest/v1/lumen_state?select=key,updated_at&key=not.like.snap:*", t, null, null);
        if (r.code < 0) return "Couldn't reach the Lumen server.";
        if (r.code >= 300) return "The Lumen server didn't answer (" + r.code + ").";
        try {
            Map<String, Object> remote = new HashMap<>();
            JSONArray rows = rows(c, t, new JSONArray(r.body));
            if (rows == null) return "Couldn't reach the Lumen server.";
            List<String[]> seen = new ArrayList<>(), snaps = new ArrayList<>();
            for (int i = 0; i < rows.length(); i++) {
                String k = rows.getJSONObject(i).getString("key");
                Object v = rows.getJSONObject(i).opt("value");
                remote.put(k, v);
                // each device's copy isn't read with the rest (it would be downloaded at every sync): only when chosen
                if (k.startsWith("device:") && v instanceof JSONObject && !k.equals("device:" + deviceId(c)))
                    snaps.add(new String[]{k.substring(7), ((JSONObject) v).optString("name"), ((JSONObject) v).optString("kind"), String.valueOf(((JSONObject) v).optLong("at"))});
                if (k.startsWith("device:") && v instanceof JSONObject && !k.equals("device:" + deviceId(c)))
                    seen.add(new String[]{((JSONObject) v).optString("name"), ((JSONObject) v).optString("kind"), String.valueOf(((JSONObject) v).optLong("at"))});
            }
            JSONArray up = new JSONArray();
            // this TV on the account, for the phone to show
            String me = "Lumen TV · " + android.os.Build.MODEL;
            seen.add(0, new String[]{me, "tv", String.valueOf(System.currentTimeMillis())});
            devices = seen;
            copies = snaps;
            boolean all = Sync3.takeAll;
            // taking another device's: the phone's choices taken again even if seen before
            if (all) Prefs.of(c).edit().remove("ph_player_seen").remove("ph_resume_seen").remove("ph_country_order_seen").apply();
            up.put(row("device:" + deviceId(c), new JSONObject().put("name", me).put("kind", "tv").put("at", System.currentTimeMillis())));
            SharedPreferences s = p(c);

            Sync3.forgetBasesOnce(c);
            Map<String, String> bases = new HashMap<>();
            Sync3.Index index = null;

            // Continue watching, by title: taken off on a device goes (unless watched since), else the later
            Map<String, JSONObject> mineP = new java.util.LinkedHashMap<>(), theirsP = new java.util.LinkedHashMap<>();
            for (Progress.Entry e : Progress.all(c)) mineP.put(e.metaId, e.json());
            Object rp = remote.get("progress");
            if (rp instanceof JSONArray) {
                JSONArray a = (JSONArray) rp;
                for (int i = 0; i < a.length(); i++) {
                    Object x = a.opt(i);
                    JSONObject o = x instanceof JSONObject ? (JSONObject) x : new JSONObject(String.valueOf(x));
                    theirsP.put(o.optString("meta"), o);
                }
            }
            String bp = Sync3.base(c, "progress");
            JSONObject baseP = bp == null ? null : new JSONObject(bp);
            List<JSONObject> merged = new ArrayList<>();
            // the first time too: what the account has comes here (nothing taken away)
            Set<String> metas = new java.util.LinkedHashSet<>(all && rp instanceof JSONArray ? new java.util.HashSet<String>() : mineP.keySet());
            metas.addAll(theirsP.keySet());
            if (all && rp instanceof JSONArray) {
                mineP.keySet().retainAll(new java.util.HashSet<String>());
                baseP = null;
            }
            for (String k : metas) {
                JSONObject mi = mineP.get(k), ti = theirsP.get(k);
                // an episode or film already finished here isn't brought back from the account
                if (mi == null && ti != null && !all && Seen.done(Seen.of(c, ti.optString("video")))) continue;
                if (baseP != null && baseP.has(k)) {
                    long at = baseP.optLong(k);
                    if (mi == null && (ti == null || ti.optLong("at") <= at)) continue;
                    if (ti == null && mi.optLong("at") <= at) continue;
                }
                merged.add(mi == null ? ti : ti == null ? mi : mi.optLong("at") >= ti.optLong("at") ? mi : ti);
            }
            java.util.Collections.sort(merged, (a, b) -> Long.compare(b.optLong("at"), a.optLong("at")));
            // written only when it changed: a write here made the TV's pages build again (a game left for All apps)
            boolean progressChanged = merged.size() != mineP.size();
            for (JSONObject o : merged) {
                JSONObject m = mineP.get(o.optString("meta"));
                if (m == null || m.optLong("at") != o.optLong("at")) progressChanged = true;
            }
            if (progressChanged) {
                Progress.replace(c, merged);
                for (Runnable heard : progressHeard) heard.run();
            }
            JSONArray asText = new JSONArray();
            JSONObject newBaseP = new JSONObject();
            for (JSONObject o : merged) {
                asText.put(o.toString());
                newBaseP.put(o.optString("meta"), o.optLong("at"));
            }
            if (rp == null || !asText.toString().equals(String.valueOf(rp))) up.put(row("progress", asText));
            // every film and episode finished, on every device: a ✓ everywhere (Seen.share)
            try {
                JSONObject seenUp = Seen.share(c, remote.get("seen"));
                if (seenUp != null) up.put(row("seen", seenUp));
            } catch (org.json.JSONException e) {
                Trouble.caught("seen", e);
            }
            bases.put("progress", newBaseP.toString());

            // add-ons: put on and taken off as on the other devices
            Set<String> mineA = new java.util.LinkedHashSet<>();
            for (Stremio.Addon a : Stremio.installed(c)) mineA.add(a.url);
            Object ra = remote.get("addons");
            Set<String> addons = ra instanceof JSONArray ? Sync3.set(Sync3.baseSet(c, "addons"), mineA, Sync3.strings(ra)) : mineA;
            Set<String> addonsBase = new java.util.LinkedHashSet<>(addons);
            boolean addMore = false;
            android.content.SharedPreferences bad = Prefs.device(c);
            for (String u : addons) {
                if (mineA.contains(u) || u.isEmpty()) continue;
                // one that answered "not an add-on" isn't asked again for a day (it was asked at every sync)
                String badKey = "addon_bad_" + Integer.toHexString(u.hashCode());
                if (System.currentTimeMillis() - bad.getLong(badKey, 0) < 24 * 3600_000L) {
                    addonsBase.remove(u);
                    continue;
                }
                try {
                    Stremio.install(c, u);
                } catch (Exception x) {
                    if ("not an add-on".equals(x.getMessage())) bad.edit().putLong(badKey, System.currentTimeMillis()).apply();
                    // why, in a few words (never its address: it can hold a key)
                    Trouble.note("ADDON", "an add-on didn't install: " + (x instanceof PlayNet.Failed ? x.getMessage() : x.getClass().getSimpleName()));
                    addMore = true;
                    addonsBase.remove(u); // tried again next time
                }
            }
            for (String u : mineA) if (!addons.contains(u)) Stremio.remove(c, u);
            JSONArray addonsUp = Sync3.array(addons);
            if (ra == null || !addonsUp.toString().equals(String.valueOf(ra))) up.put(row("addons", addonsUp));
            bases.put("addons", Sync3.array(addonsBase).toString());

            // the settings: the MDBList key, favourites, hidden channels and folders (the phone's other settings kept)
            Object rs = remote.get("prefs");
            JSONObject prefs = rs instanceof JSONObject ? new JSONObject(rs.toString()) : new JSONObject();
            String theirs = prefs.optString("mdblist_key", "");
            if (!theirs.isEmpty() && !theirs.equals(Mdblist.key(c))) Mdblist.setKey(c, theirs);
            else if (!Mdblist.key(c).isEmpty()) prefs.put("mdblist_key", Mdblist.key(c));
            // the TMDB key (for collections built on TMDB) and what the phone set for Movies: its rows and collections
            String tmdbTheirs = prefs.optString("tmdb_key", "");
            if (!tmdbTheirs.isEmpty() && !tmdbTheirs.equals(Tmdb.key(c))) Tmdb.setKey(c, tmdbTheirs);
            else if (!Tmdb.key(c).isEmpty() && tmdbTheirs.isEmpty()) prefs.put("tmdb_key", Tmdb.key(c));
            // "The same on all my devices" off: Movies' rows and collections and Sports' order stay this TV's own
            final boolean mirror = true; // always the same on every device (the owner, 2026-12-22)
            // "Sync from…" a device: its Movies as it has them, even kept apart here (the owner, 2026-12-03)
            // collections pasted on this TV go up to the account first, so taking the account's doesn't undo them
            if (Prefs.of(c).getBoolean(Shelves.COLLECTIONS_NEW, false)) {
                prefs.put("collections", Prefs.of(c).getString(Shelves.COLLECTIONS, "[]"));
                Prefs.of(c).edit().remove(Shelves.COLLECTIONS_NEW).apply();
            }
            if (Prefs.of(c).getBoolean(Shelves.NAMES_NEW, false)) {
                prefs.put("movies_row_names", Prefs.of(c).getString(Shelves.NAMES, "{}"));
                Prefs.of(c).edit().remove(Shelves.NAMES_NEW).apply();
            }
            if (mirror || Sync3.takeAll) Shelves.take(c, prefs);
            Shelves.takePlayer(c, prefs);
            Shelves.giveLangs(c, prefs);
            Shelves.giveRes(c, prefs);
            // Live TV's countries' order and names: LiveShare's now, thing by thing (the owner, 2026-12-21)
            JSONArray libUp = Shelves.takeLibrary(c, remote.get("library"), bases);
            if (libUp != null) up.put(row("library", libUp));
            index = Sync3.Index.of(c);
            Set<String> favUrls = M3u.favourites(c), hidUrls = LivePage.set(c, LivePage.HID_CH);
            Set<String> favWere = index.names(favUrls), hidWere = index.names(hidUrls);
            // favourites, hidden channels and folders: LiveShare's now, thing by thing and at once (the owner,
            // 2026-12-21); still written here as they are, for an older Lumen on another device
            Set<String> favs = favWere;
            Set<String> hid = hidWere;
            Set<String> grWere = LivePage.set(c, LivePage.HID_GR);
            Set<String> groups = grWere;
            if (!favs.equals(favWere)) M3u.setFavourites(c, index.apply(favUrls, favWere, favs));
            Set<String> hidNow = hid.equals(hidWere) ? hidUrls : index.apply(hidUrls, hidWere, hid);
            if (!hidNow.equals(hidUrls) || !groups.equals(grWere))
                Prefs.of(c).edit().putStringSet(LivePage.HID_CH, new java.util.HashSet<>(hidNow)).putStringSet(LivePage.HID_GR, new java.util.HashSet<>(groups)).apply();
            // the add-ons kept out of Continue watching, as on the phone and the computer
            {
                Set<String> outWere = Progress.keptOutSet(c);
                Set<String> out = rs == null ? outWere : Sync3.set(Sync3.baseSet(c, "noresume"), outWere, Sync3.strings(prefs.opt(Progress.NO_RESUME)));
                if (!out.equals(outWere)) Prefs.of(c).edit().putStringSet(Progress.NO_RESUME, new java.util.HashSet<>(out)).apply();
                prefs.put(Progress.NO_RESUME, Sync3.array(out));
                bases.put("noresume", Sync3.array(out).toString());
            }
            prefs.put("live_favs", Sync3.array(favs)).put("live_hidden", Sync3.array(hid)).put("live_hidden_groups", Sync3.array(groups));
            if (rs == null || !prefs.toString().equals(rs.toString())) up.put(row("prefs", prefs));
            // the profiles, the same on every device (owner, 2026-12-03): each one's name and picture, place by place;
            // the account's taken when they changed there, this TV's sent when they changed here
            {
                android.content.SharedPreferences dp = Prefs.device(c);
                Object rProf = remote.get("profiles");
                String theirsProf = rProf instanceof JSONArray ? rProf.toString() : null;
                String mineProf = Profiles.forSync(c).toString();
                if (theirsProf != null && !theirsProf.equals(dp.getString("ls_prof_seen", "")) && !theirsProf.equals(mineProf)) {
                    Profiles.take(c, (JSONArray) rProf);
                    mineProf = Profiles.forSync(c).toString();
                    dp.edit().putString("ls_prof_seen", theirsProf).putString("ls_prof_sent", mineProf).apply();
                } else if (!mineProf.equals(dp.getString("ls_prof_sent", ""))) {
                    // the first time only remembered: a PC's or a phone's profiles lead over a TV's plain "Me"
                    if (dp.contains("ls_prof_sent")) up.put(row("profiles", new JSONArray(mineProf)));
                    dp.edit().putString("ls_prof_sent", mineProf).putString("ls_prof_seen", theirsProf == null ? mineProf : theirsProf).apply();
                }
            }
            bases.put("favs", Sync3.array(favs).toString());
            bases.put("hidden", Sync3.array(hid).toString());
            bases.put("groups", Sync3.array(groups).toString());
            if (!favs.equals(favWere) || !hid.equals(hidWere) || !groups.equals(grWere)) HomeFeeds.forget(HomeFeeds.LIVE);

            // Sports: feeds taken off, each competition's order, channels given to a sport or competition
            Object rsp = remote.get("sports");
            JSONObject sports = rsp instanceof JSONObject ? new JSONObject(rsp.toString()) : new JSONObject();
            // the teams followed on the phone, and the competitions each plays in, for Your teams here
            Teams.merge(c, sports, rsp != null, bases);
            Set<String> allOff = new HashSet<>(Sports.blocked(c)), offWere = new java.util.LinkedHashSet<>();
            for (String x : allOff) {
                String v = x.substring(x.indexOf('\t') + 1);
                if (v.startsWith("n:") || v.startsWith("k:")) offWere.add(x);
            }
            Set<String> off = rsp == null ? offWere : Sync3.set(Sync3.baseSet(c, "blocked"), offWere, Sync3.strings(sports.opt("sports_blocked")));
            if (!off.equals(offWere)) {
                for (String x : offWere) {
                    if (off.contains(x)) continue;
                    // put back: every copy of it, by address too
                    allOff.remove(x);
                    int tab = x.indexOf('\t');
                    for (String u : index.of(x.substring(tab + 1))) allOff.remove(x.substring(0, tab) + "\t" + u);
                }
                allOff.addAll(off);
                Prefs.of(c).edit().putStringSet(Sports.BLOCKED, allOff).commit();
                Sports.blocked = allOff;
            }
            sports.put("sports_blocked", Sync3.array(off));
            bases.put("blocked", Sync3.array(off).toString());

            // the competitions switched off and their order, the same as the phone's "Sports and leagues" (the owner,
            // 2026-12-05: taken off on one, off on the other). The phone keeps them as sports_hidden and league_order
            if (mirror) {
                Set<String> lgOffMine = new java.util.LinkedHashSet<>(Prefs.of(c).getStringSet(SportsPage.OFF_LEAGUES, new HashSet<>()));
                Set<String> lgOff = rsp == null ? lgOffMine : Sync3.set(Sync3.baseSet(c, "leaguesOff"), lgOffMine, Sync3.strings(sports.opt("sports_hidden")));
                if (!lgOff.equals(lgOffMine)) Prefs.of(c).edit().putStringSet(SportsPage.OFF_LEAGUES, new HashSet<>(lgOff)).commit();
                sports.put("sports_hidden", Sync3.array(lgOff));
                bases.put("leaguesOff", Sync3.array(lgOff).toString());
                String lgMine = Sync3.array(Sports.leagueOrder(c)).toString();
                JSONArray theirsArr = sports.optJSONArray("league_order");
                String lgTheirs = theirsArr == null ? null : theirsArr.toString(), lgBase = Sync3.base(c, "leagueOrder"), lgRes;
                if (lgTheirs == null) lgRes = lgMine;
                else if (all) lgRes = lgTheirs;
                else if (lgBase == null) lgRes = Sports.leagueOrder(c).isEmpty() ? lgTheirs : lgMine;
                else if (Sync3.same(lgMine, lgBase)) lgRes = lgTheirs;
                else lgRes = lgMine;
                if (!Sync3.same(lgRes, lgMine)) {
                    List<String> l = new ArrayList<>(Sync3.strings(new JSONArray(lgRes)));
                    Prefs.of(c).edit().putString(Sports.LEAGUE_ORDER, android.text.TextUtils.join("\n", l)).commit();
                }
                sports.put("league_order", new JSONArray(lgRes));
                bases.put("leagueOrder", lgRes);
            }

            Map<String, String> ordWere = new HashMap<>(), ordTheirs = new HashMap<>();
            for (Map.Entry<String, ?> e : Prefs.of(c).getAll().entrySet()) {
                if (!e.getKey().startsWith(Sports.ORDER) || !(e.getValue() instanceof String)) continue;
                JSONArray ks = new JSONArray();
                for (String k : ((String) e.getValue()).split("\n")) if (k.startsWith("n:") || k.startsWith("k:")) ks.put(k);
                if (ks.length() > 0) ordWere.put(e.getKey().substring(Sports.ORDER.length()), ks.toString());
            }
            java.util.Iterator<String> it = sports.keys();
            while (it.hasNext()) {
                String k = it.next();
                if (k.startsWith("sports_order:") && sports.optJSONArray(k) != null) ordTheirs.put(k.substring("sports_order:".length()), sports.optJSONArray(k).toString());
            }
            String bo = Sync3.base(c, "orders");
            JSONObject baseO = bo == null ? null : new JSONObject(bo), newBaseO = new JSONObject();
            Set<String> leagues = new java.util.LinkedHashSet<>(ordWere.keySet());
            leagues.addAll(ordTheirs.keySet());
            if (!mirror) leagues.clear();
            for (String lg : leagues) {
                String m = ordWere.get(lg), t2 = ordTheirs.get(lg), b = Sync3.text(baseO, lg), res;
                if (all && rsp != null) res = t2;
                else if (baseO == null) res = m != null ? m : t2;
                else if (Sync3.same(m, b)) res = t2;
                else if (Sync3.same(t2, b)) res = m;
                else res = m;
                if (!Sync3.same(res, m)) {
                    List<String> l = new ArrayList<>();
                    if (res != null) for (String k : Sync3.strings(new JSONArray(res))) l.add(k);
                    if (l.isEmpty()) Prefs.of(c).edit().remove(Sports.ORDER + lg).commit();
                    else Sports.setOrder(c, lg, l);
                }
                if (res == null) sports.remove("sports_order:" + lg);
                else {
                    sports.put("sports_order:" + lg, new JSONArray(res));
                    newBaseO.put(lg, new JSONArray(res));
                }
            }
            bases.put("orders", mirror || bo == null ? newBaseO.toString() : bo);

            Set<String> pinsWere = new java.util.LinkedHashSet<>();
            for (Map.Entry<String, Set<String>> e : Pins.all(c).entrySet()) {
                String n = index.nameOf.get(e.getKey());
                if (n == null) continue;
                List<String> keys = new ArrayList<>();
                keys.add(n);
                String card = index.cardOf.get(e.getKey());
                if (card != null) keys.add(card);
                for (String tg : e.getValue()) for (String k : keys) pinsWere.add(k + "\t" + tg);
            }
            Set<String> pins = rsp == null ? pinsWere : Sync3.set(Sync3.baseSet(c, "pins"), pinsWere, Sync3.strings(sports.opt("sports_pins")));
            for (String x : pins) {
                if (pinsWere.contains(x)) continue;
                int tab = x.indexOf('\t');
                if (tab > 0) for (String u : index.of(x.substring(0, tab))) Pins.add(c, u, x.substring(tab + 1));
            }
            for (String x : pinsWere) {
                if (pins.contains(x)) continue;
                int tab = x.indexOf('\t');
                if (tab > 0) for (String u : index.of(x.substring(0, tab))) Pins.remove(c, u, x.substring(tab + 1));
            }
            sports.put("sports_pins", Sync3.array(pins));

            // the channels' languages set by hand (a US channel in Spanish): by name, as the phone keeps them
            Set<String> langWere = new java.util.LinkedHashSet<>();
            Map<String, String> over = Sports.langOver(c);
            for (Map.Entry<String, String> e : over.entrySet()) {
                String n = index.nameOf.get(e.getKey());
                if (n == null) continue;
                langWere.add(n + "\t" + e.getValue());
                String card = index.cardOf.get(e.getKey());
                if (card != null) langWere.add(card + "\t" + e.getValue());
            }
            Set<String> langs = rsp == null ? langWere : Sync3.set(Sync3.baseSet(c, "langs"), langWere, Sync3.strings(sports.opt("feed_lang_over")));
            if (!langs.equals(langWere)) {
                Map<String, String> now = new HashMap<>(over);
                for (String x : langWere) {
                    if (langs.contains(x)) continue;
                    int tab = x.lastIndexOf('\t');
                    for (String u : index.of(x.substring(0, tab))) if (x.substring(tab + 1).equals(now.get(u))) now.remove(u);
                }
                for (String x : langs) {
                    if (langWere.contains(x)) continue;
                    int tab = x.lastIndexOf('\t');
                    if (tab > 0) for (String u : index.of(x.substring(0, tab))) now.put(u, x.substring(tab + 1));
                }
                Set<String> keep = new HashSet<>();
                for (Map.Entry<String, String> e : now.entrySet()) keep.add(e.getKey() + "\t" + e.getValue());
                Prefs.of(c).edit().putStringSet(Sports.LANG_OVER, keep).commit();
                Sports.langOver(c);
            }
            sports.put("feed_lang_over", Sync3.array(langs));
            bases.put("langs", Sync3.array(langs).toString());
            bases.put("pins", Sync3.array(pins).toString());
            if (rsp == null || !sports.toString().equals(rsp.toString())) up.put(row("sports", sports));

            // the lists, locked with the sync code: added, edited and taken off as on the other devices
            JSONObject listsBox = remote.get("lists") instanceof JSONObject ? (JSONObject) remote.get("lists") : null;
            String code = code(c);
            if (code.length() >= 6) {
                Object rl = remote.get("lists");
                JSONArray theirsL = null;
                boolean readable = true, relockL = false;
                if (rl instanceof JSONObject) {
                    // opened once per change: the code's key takes a moment to work out
                    String seenL = ((JSONObject) rl).optString("iv") + ((JSONObject) rl).optString("data");
                    String plain = seenL.equals(s.getString("lumen_lists_seen", "")) ? s.getString("lumen_lists_plain", null) : null;
                    if (plain == null) {
                        plain = unlock((JSONObject) rl, code);
                        // still locked with the sync code used before: opened with it, locked again with the key below
                        String was = s.getString("lumen_code_old", "");
                        if (plain == null && was.length() >= 6 && !was.equals(code)) {
                            plain = unlock((JSONObject) rl, was);
                            relockL = plain != null;
                        }
                        if (plain != null) s.edit().putString("lumen_lists_seen", seenL).putString("lumen_lists_plain", plain).apply();
                    }
                    if (plain == null) readable = false;
                    else theirsL = new JSONArray(plain);
                }
                if (readable) {
                    Map<String, JSONObject> mineL = byList(lists(c)), tl = theirsL == null ? null : byList(theirsL);
                    String bl = Sync3.base(c, "lists");
                    Map<String, JSONObject> baseL = bl == null ? null : byList(new JSONArray(bl));
                    Map<String, JSONObject> res = new java.util.LinkedHashMap<>();
                    if (tl == null) res.putAll(mineL);
                    else if (all) res.putAll(tl);
                    else {
                        Set<String> ids = new java.util.LinkedHashSet<>(mineL.keySet());
                        ids.addAll(tl.keySet());
                        for (String id : ids) {
                            JSONObject mi = mineL.get(id), ti = tl.get(id), r2;
                            if (baseL == null) r2 = mi != null ? mi : ti; // the first time: none taken away
                            else {
                                JSONObject bi = baseL.get(id);
                                if (Sync3.same(mi, bi)) r2 = ti;
                                else if (Sync3.same(ti, bi)) r2 = mi;
                                else r2 = mi != null ? mi : ti;
                            }
                            if (r2 != null) res.put(id, r2);
                        }
                    }
                    Map<String, JSONObject> resBase = new java.util.LinkedHashMap<>(res);
                    for (M3u.Playlist pl : M3u.lists(c)) {
                        String id = pl.url + "|" + pl.user;
                        JSONObject want = res.get(id);
                        if (want == null) M3u.remove(c, pl.id);
                        else if (!Sync3.same(want, mineL.get(id))) M3u.update(c, pl.id, want.optString("name"), want.optString("pass"), want.optString("epg"));
                    }
                    for (Map.Entry<String, JSONObject> e : res.entrySet()) {
                        if (mineL.containsKey(e.getKey())) continue;
                        JSONObject l = e.getValue();
                        try {
                            if ("xtream".equals(l.optString("kind")))
                                M3u.addXtream(c, l.optString("url"), l.optString("user"), l.optString("pass"), l.optString("name"), l.optString("epg"));
                            else M3u.add(c, l.optString("url"), l.optString("name"), l.optString("epg"));
                        } catch (Exception ignored) {
                            resBase.remove(e.getKey()); // tried again next time
                            addMore = true;
                        }
                    }
                    JSONArray resArr = new JSONArray(), baseArr = new JSONArray();
                    for (JSONObject o : res.values()) resArr.put(o);
                    for (JSONObject o : resBase.values()) baseArr.put(o);
                    boolean push = relockL || (tl == null ? !res.isEmpty() : !sameLists(res, tl));
                    if (push) {
                        JSONObject locked = lock(resArr.toString(), code);
                        listsBox = locked;
                        up.put(row("lists", locked));
                        s.edit().putString("lumen_lists_seen", locked.optString("iv") + locked.optString("data")).putString("lumen_lists_plain", resArr.toString()).apply();
                    }
                    if (tl != null || !res.isEmpty()) bases.put("lists", baseArr.toString());
                }
            }

            // this TV's things as they are now, for "Bring everything from…" on another device (owner, 2026-12-01)
            JSONObject parts = new JSONObject().put("progress", asText).put("addons", addonsUp).put("prefs", prefs).put("sports", sports);
            parts.put("library", Shelves.library(c));
            JSONObject snap = new JSONObject().put("name", me).put("kind", "tv").put("at", System.currentTimeMillis()).put("parts", parts);
            // and this TV's own settings (how Movies look, sources, subtitles, the end of an episode), for another
            // TV that syncs from this one (owner, 2026-12-01)
            snap.put("tv", tvSettings(c));
            if (listsBox != null) snap.put("lists", listsBox);
            up.put(row("snap:" + deviceId(c), snap));
            if (up.length() > 0) {
                Map<String, String> more = new HashMap<>();
                more.put("Prefer", "resolution=merge-duplicates,return=representation");
                Reply w = call("POST", "/rest/v1/lumen_state?on_conflict=user_id,key&select=key,updated_at", t, up.toString(), more);
                if (w.code < 0 || w.code >= 300) return "The Lumen server didn't keep the changes (" + w.code + ").";
                // what was just put there, kept here with the server's time, so the next sync doesn't download it
                try {
                    Map<String, String> when = new HashMap<>();
                    JSONArray back = new JSONArray(w.body);
                    for (int i = 0; i < back.length(); i++) when.put(back.getJSONObject(i).optString("key"), back.getJSONObject(i).optString("updated_at"));
                    SharedPreferences.Editor ce = p(c).edit();
                    for (int i = 0; i < up.length(); i++) {
                        String k = up.getJSONObject(i).optString("key");
                        if (k.startsWith("snap:")) continue;
                        Object v = up.getJSONObject(i).opt("value");
                        ce.putString("rc:" + k, v instanceof JSONObject || v instanceof JSONArray ? v.toString() : String.valueOf(JSONObject.wrap(v)));
                        if (when.containsKey(k)) ce.putString("rcat:" + k, when.get(k));
                        else ce.remove("rcat:" + k);
                    }
                    ce.apply();
                } catch (org.json.JSONException ignored) {
                }
            }
            Sync3.keep(c, bases); // only once the account has them
            s.edit().putLong("lumen_synced", System.currentTimeMillis()).apply();
            // a sync that went well is no problem: only an add-on that didn't install is noted
            if (addMore) Trouble.note("SYNC", "synced: " + up.length() + " parts up, an add-on didn't install");
            return null;
        } catch (Exception e) {
            Trouble.caught("sync", e);
            return "The sync didn't finish. Try again.";
        }
    }

    /** The lists by address and user, each as the phone keeps one (the same fields, the same order). */
    private static Map<String, JSONObject> byList(JSONArray a) throws org.json.JSONException {
        Map<String, JSONObject> out = new java.util.LinkedHashMap<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            JSONObject l = new JSONObject();
            for (String k : new String[]{"name", "kind", "url", "user", "pass", "epg"}) l.put(k, o.optString(k, ""));
            if (!"xtream".equals(l.optString("kind"))) l.put("kind", "m3u");
            out.put(l.optString("url") + "|" + l.optString("user"), l);
        }
        return out;
    }

    private static boolean sameLists(Map<String, JSONObject> a, Map<String, JSONObject> b) {
        if (!a.keySet().equals(b.keySet())) return false;
        for (Map.Entry<String, JSONObject> e : a.entrySet()) if (!Sync3.same(e.getValue(), b.get(e.getKey()))) return false;
        return true;
    }

    /** The lists as the account keeps them, opened with the sync code; null when it's another code. */
    static String unlock(JSONObject j, String code) {
        try {
            byte[] salt = android.util.Base64.decode(j.optString("salt"), android.util.Base64.DEFAULT);
            byte[] iv = android.util.Base64.decode(j.optString("iv"), android.util.Base64.DEFAULT);
            byte[] data = android.util.Base64.decode(j.optString("data"), android.util.Base64.DEFAULT);
            javax.crypto.Cipher ci = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
            ci.init(javax.crypto.Cipher.DECRYPT_MODE, new javax.crypto.spec.SecretKeySpec(derive(code, salt), "AES"), new javax.crypto.spec.GCMParameterSpec(128, iv));
            return new String(ci.doFinal(data), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    /** Live TV's shared things (LiveShare): the account's copy, null when it couldn't be read, empty when none yet. */
    static JSONObject liveGet(Context c) {
        String t = token(c);
        if (t == null) return null;
        Reply r = call("GET", "/rest/v1/lumen_state?select=value&key=eq.live", t, null, null);
        if (r.code < 0 || r.code >= 300) return null;
        try {
            JSONArray a = new JSONArray(r.body);
            JSONObject v = a.length() == 0 ? null : a.getJSONObject(0).optJSONObject("value");
            return v == null ? new JSONObject() : v;
        } catch (org.json.JSONException e) {
            return null;
        }
    }

    /** Live TV's shared things up to the account; true when it kept them. */
    static boolean livePut(Context c, JSONObject value) {
        String t = token(c);
        if (t == null) return false;
        try {
            Map<String, String> more = new HashMap<>();
            more.put("Prefer", "resolution=merge-duplicates,return=minimal");
            Reply w = call("POST", "/rest/v1/lumen_state?on_conflict=user_id,key", t, new JSONArray().put(row("live", value)).toString(), more);
            return w.code >= 0 && w.code < 300;
        } catch (org.json.JSONException e) {
            return false;
        }
    }

    private static JSONObject row(String key, Object value) throws org.json.JSONException {
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US);
        f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        return new JSONObject().put("key", key).put("value", value).put("updated_at", f.format(new java.util.Date()));
    }
}
