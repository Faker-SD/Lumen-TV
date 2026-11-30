package app.lumen.tv;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Iterator;
import java.util.Locale;

/**
 * Lumen signed in to the owner's Vesper account, and kept in step with it (owner, 2026-11-27:
 * one account for both apps). Signing in on any TV brings in what the account holds; what's
 * added here (lists, guides, add-ons) goes up to it, in Vesper's own shapes, so Vesper takes them
 * in too. Lumen only ever adds to the account's copy: it reads the copy, adds what it lacks and
 * writes it back whole; nothing of Vesper's is removed or changed. The Vesper password is used to
 * sign in only; what's kept (on this TV, in Lumen's own storage) is the session's refresh token.
 */
final class AccountSync {
    private static final String REFRESH = "vs_refresh", USER = "vs_user", EMAIL = "vs_email", PROFILE = "vs_profile", PULLED = "vs_pulled";
    private static final int MAX = 16 << 20;
    private static final Object LOCK = new Object();
    private static String access;
    private static long accessUntil;

    private AccountSync() { }

    private static SharedPreferences sp(Context c) {
        return Prefs.device(c);
    }

    /**
     * Off: Lumen no longer signs in with another app's account (owner, 2026-11-29); its own sign-in
     * is to come. Anyone signed in before is signed out the first time this is asked.
     */
    static final boolean ENABLED = false;

    static boolean signedIn(Context c) {
        if (!ENABLED) {
            if (!sp(c).getString(REFRESH, "").isEmpty()) signOut(c);
            return false;
        }
        return !sp(c).getString(REFRESH, "").isEmpty();
    }

    static String email(Context c) {
        return VesperAccount.shown(sp(c).getString(EMAIL, ""));
    }

    /** The account profile whose add-ons are Lumen's ("" for the first one there). */
    static void setProfile(Context c, String key) {
        sp(c).edit().putString(PROFILE, key == null ? "" : key).apply();
    }

    static void signOut(Context c) {
        synchronized (LOCK) {
            access = null;
            sp(c).edit().remove(REFRESH).remove(USER).remove(EMAIL).remove(PROFILE).remove(PULLED).apply();
        }
    }

    /** Signs in and keeps the session. Throws with a reason in plain words. */
    static void signIn(Context c, String email, String password) throws IOException {
        JSONObject t;
        try {
            t = token("password", new JSONObject().put("email", VesperAccount.login(email)).put("password", password));
        } catch (JSONException e) {
            throw new PlayNet.Failed("the sign-in couldn't be made", 0);
        }
        keep(c, t, email.trim());
    }

    private static void keep(Context c, JSONObject t, String email) throws IOException {
        String a = t.optString("access_token", ""), r = t.optString("refresh_token", "");
        JSONObject u = t.optJSONObject("user");
        String id = u != null ? u.optString("id", "") : sp(c).getString(USER, "");
        if (a.isEmpty() || r.isEmpty() || id.isEmpty()) throw new PlayNet.Failed("that username and password do not match an account", 401);
        synchronized (LOCK) {
            access = a;
            accessUntil = System.currentTimeMillis() + Math.max(60, t.optLong("expires_in", 3600) - 60) * 1000L;
            SharedPreferences.Editor e = sp(c).edit().putString(REFRESH, r).putString(USER, id);
            if (email != null) e.putString(EMAIL, email);
            e.apply();
        }
    }

    /** A fresh access token, from the kept session. */
    private static String access(Context c) throws IOException {
        synchronized (LOCK) {
            if (access != null && System.currentTimeMillis() < accessUntil) return access;
        }
        String r = sp(c).getString(REFRESH, "");
        if (r.isEmpty()) throw new PlayNet.Failed("not signed in", 401);
        JSONObject t;
        try {
            t = token("refresh_token", new JSONObject().put("refresh_token", r));
        } catch (JSONException e) {
            throw new PlayNet.Failed("the account server gave an odd answer", 0);
        } catch (PlayNet.Failed f) {
            // the session ended (signed out elsewhere, or too old): sign in again
            if (f.code == 400 || f.code == 401) signOut(c);
            throw f;
        }
        keep(c, t, null);
        return access;
    }

    // ---- reading and writing the account's copy ----------------------------------------------

    /** The account's copy ({"v":1, "prefs", "sources", "profiles", "keys"}), or null when there's none yet. */
    static JSONObject fetch(Context c) throws IOException {
        String user = sp(c).getString(USER, "");
        HttpURLConnection h = open(VesperAccount.URL + "/rest/v1/vesper_sync?select=data,device&user_id=eq." + Stremio.enc(user), access(c));
        try {
            int code = h.getResponseCode();
            if (code >= 400) throw new PlayNet.Failed("reading the account answered " + code, code);
            JSONArray rows = new JSONArray(read(h.getInputStream()));
            JSONObject row = rows.length() > 0 ? rows.optJSONObject(0) : null;
            return row != null ? row.optJSONObject("data") : null;
        } catch (JSONException e) {
            throw new PlayNet.Failed("the account server gave an odd answer", 0);
        } finally {
            h.disconnect();
        }
    }

    private static void put(Context c, JSONObject data) throws IOException {
        String user = sp(c).getString(USER, "");
        HttpURLConnection h = open(VesperAccount.URL + "/rest/v1/vesper_sync?on_conflict=user_id", access(c));
        try {
            h.setRequestMethod("POST");
            h.setDoOutput(true);
            h.setRequestProperty("Content-Type", "application/json");
            h.setRequestProperty("Prefer", "resolution=merge-duplicates,return=minimal");
            String body = new JSONObject().put("user_id", user).put("data", data).put("device", "lumen-tv")
                    .put("updated_at", iso(System.currentTimeMillis())).toString();
            try (OutputStream o = h.getOutputStream()) {
                o.write(body.getBytes(StandardCharsets.UTF_8));
            }
            int code = h.getResponseCode();
            if (code >= 400) throw new PlayNet.Failed("saving to the account answered " + code, code);
        } catch (JSONException e) {
            throw new PlayNet.Failed("the account copy couldn't be made", 0);
        } finally {
            h.disconnect();
        }
    }

    /** What the account holds, into Lumen (only what's new here). Off the main thread. */
    static VesperAccount.Result pull(Context c) throws IOException {
        JSONObject data = fetch(c);
        sp(c).edit().putLong(PULLED, System.currentTimeMillis()).apply();
        if (data == null) return new VesperAccount.Result();
        JSONObject keys = data.optJSONObject("keys");
        if (keys != null) Tmdb.setKey(c, keys.optString("tmdb", ""));
        VesperAccount.Copy copy = VesperAccount.read(data);
        return VesperAccount.bringIn(c, copy, profileOf(c, copy));
    }

    /** Pulled more than six hours ago (or never): due again. */
    static boolean pullDue(Context c) {
        // the TMDB key not here yet (signed in before Lumen read it): now
        return signedIn(c) && (!Tmdb.on(c) || System.currentTimeMillis() - sp(c).getLong(PULLED, 0) > 6 * 3600_000L);
    }

    private static VesperAccount.Profile profileOf(Context c, VesperAccount.Copy copy) {
        String want = sp(c).getString(PROFILE, "");
        // the one chosen, while it has add-ons; else the one that has them (Vesper sends only its open profile's)
        for (VesperAccount.Profile p : copy.profiles) if (p.key.equals(want) && !p.addons.isEmpty()) return p;
        for (VesperAccount.Profile p : copy.profiles) if (!p.addons.isEmpty()) return p;
        return copy.profiles.isEmpty() ? null : copy.profiles.get(0);
    }

    /**
     * Lumen's lists, guides and add-ons, up to the account: each one it doesn't hold yet added in
     * Vesper's shape (a source by the key Vesper gives it; an add-on by its address's hash, in the
     * chosen profile), everything already there left exactly as it was. Off the main thread.
     */
    static int push(Context c) throws IOException {
        synchronized (AccountSync.class) {
            JSONObject data = fetch(c);
            try {
                if (data == null) data = new JSONObject().put("v", 1).put("prefs", new JSONObject()).put("sources", new JSONObject())
                        .put("profiles", new JSONObject()).put("keys", new JSONObject());
                int added = 0;
                JSONObject sources = data.optJSONObject("sources");
                if (sources == null) data.put("sources", sources = new JSONObject());
                for (M3u.Playlist p : M3u.lists(c)) {
                    if (has(sources, p)) continue;
                    JSONObject s = new JSONObject().put("name", p.name);
                    JSONArray guides = new JSONArray();
                    if (!p.epg.isEmpty()) guides.put(p.epg);
                    if (p.xtream()) {
                        s.put("type", "xtream").put("host", p.url).put("username", p.user).put("url", JSONObject.NULL).put("secret", p.pass);
                    } else {
                        s.put("type", "m3u").put("host", JSONObject.NULL).put("username", JSONObject.NULL).put("url", p.url);
                    }
                    s.put("guides", guides);
                    String key = hex("SHA-1", s.optString("type") + "|" + (p.xtream() ? p.url : "") + "|" + (p.xtream() ? p.user : "") + "|" + (p.xtream() ? "" : p.url)).substring(0, 16);
                    sources.put(key, s);
                    added++;
                }
                JSONObject profiles = data.optJSONObject("profiles");
                if (profiles == null) data.put("profiles", profiles = new JSONObject());
                String pk = sp(c).getString(PROFILE, "");
                if (pk.isEmpty() || profiles.optJSONObject(pk) == null) {
                    Iterator<String> it = profiles.keys();
                    pk = it.hasNext() ? it.next() : "lumen";
                }
                JSONObject prof = profiles.optJSONObject(pk);
                if (prof == null) profiles.put(pk, prof = new JSONObject().put("name", "Lumen"));
                JSONObject addons = prof.optJSONObject("addons");
                if (addons == null) prof.put("addons", addons = new JSONObject());
                double pos = 0;
                java.util.Set<String> bases = new java.util.HashSet<>();
                for (Iterator<String> it = addons.keys(); it.hasNext(); ) {
                    JSONObject a = addons.optJSONObject(it.next());
                    if (a == null) continue;
                    pos = Math.max(pos, a.optDouble("pos", 0));
                    bases.add(base(a.optString("link")));
                }
                for (Stremio.Addon a : Stremio.installed(c)) {
                    String b = base(a.url);
                    if (b.isEmpty() || bases.contains(b)) continue;
                    pos += 1;
                    addons.put(hex("SHA-256", b), new JSONObject().put("link", b).put("pos", pos).put("enabled", 1).put("added_at", System.currentTimeMillis() / 1000));
                    bases.add(b);
                    added++;
                }
                if (added > 0) put(c, data);
                return added;
            } catch (JSONException e) {
                throw new PlayNet.Failed("the account copy couldn't be made", 0);
            }
        }
    }

    /** After something is added here: up to the account, quietly, when signed in. */
    static void pushSoon(final Context c) {
        if (!signedIn(c)) return;
        final Context app = c.getApplicationContext();
        new SafeThread(() -> {
            try {
                push(app);
            } catch (IOException | RuntimeException ignored) {
            }
        }, "account-push").start();
    }

    /** The account already holds this list: the same server and user, or the same address. */
    private static boolean has(JSONObject sources, M3u.Playlist p) {
        for (Iterator<String> it = sources.keys(); it.hasNext(); ) {
            JSONObject s = sources.optJSONObject(it.next());
            if (s == null) continue;
            if (p.xtream()) {
                if ("xtream".equals(s.optString("type")) && M3u.xtreamServer(str(s, "host")).equalsIgnoreCase(p.url) && str(s, "username").equals(p.user)) return true;
            } else if ("m3u".equals(s.optString("type")) && str(s, "url").trim().equals(p.url.trim())) {
                return true;
            }
        }
        return false;
    }

    private static String str(JSONObject o, String k) {
        return o.isNull(k) ? "" : o.optString(k, "");
    }

    /** An add-on's base address, as Vesper keys it: no manifest.json, no trailing slash, scheme in lower case. */
    static String base(String link) {
        String s = link == null ? "" : link.trim();
        if (s.toLowerCase(Locale.ROOT).startsWith("stremio://")) s = "https://" + s.substring("stremio://".length());
        int hash = s.indexOf('#');
        if (hash >= 0) s = s.substring(0, hash);
        int q = s.indexOf('?');
        String query = q >= 0 ? s.substring(q) : "";
        if (q >= 0) s = s.substring(0, q);
        if (s.toLowerCase(Locale.ROOT).endsWith("/manifest.json")) s = s.substring(0, s.length() - "/manifest.json".length());
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        int colon = s.indexOf("://");
        if (colon <= 0) return "";
        return s.substring(0, colon).toLowerCase(Locale.ROOT) + s.substring(colon) + (query.length() > 1 ? query : "");
    }

    // ---- plumbing ----------------------------------------------------------------------------

    private static JSONObject token(String grant, JSONObject body) throws IOException {
        HttpURLConnection h = open(VesperAccount.URL + "/auth/v1/token?grant_type=" + grant, null);
        try {
            h.setRequestMethod("POST");
            h.setDoOutput(true);
            h.setRequestProperty("Content-Type", "application/json");
            try (OutputStream o = h.getOutputStream()) {
                o.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            int code = h.getResponseCode();
            String text = read(code >= 400 ? h.getErrorStream() : h.getInputStream());
            if (code >= 400) {
                String why = "";
                try {
                    JSONObject e = new JSONObject(text);
                    why = e.optString("error_description", e.optString("msg", e.optString("message", "")));
                } catch (JSONException ignored) {
                }
                if (why.contains("Invalid login")) throw new PlayNet.Failed("that username and password do not match an account", code);
                if (why.contains("not confirmed")) throw new PlayNet.Failed("the account isn't confirmed yet on the account server", code);
                throw new PlayNet.Failed("the account server answered " + code, code);
            }
            return new JSONObject(text);
        } catch (JSONException e) {
            throw new PlayNet.Failed("the account server gave an odd answer", 0);
        } finally {
            h.disconnect();
        }
    }

    private static HttpURLConnection open(String url, String bearer) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(15_000);
        h.setReadTimeout(30_000);
        h.setRequestProperty("apikey", VesperAccount.KEY);
        h.setRequestProperty("Accept", "application/json");
        if (bearer != null) h.setRequestProperty("Authorization", "Bearer " + bearer);
        return h;
    }

    private static String read(InputStream in) throws IOException {
        if (in == null) return "";
        try (InputStream i = in) {
            return new String(PlayNet.read(i, MAX), StandardCharsets.UTF_8);
        }
    }

    private static String hex(String algo, String s) {
        try {
            byte[] d = MessageDigest.getInstance(algo).digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder();
            for (byte x : d) b.append(String.format(Locale.ROOT, "%02x", x & 0xff));
            return b.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            return Integer.toHexString(s.hashCode());
        }
    }

    private static String iso(long ms) {
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT);
        f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        return f.format(new java.util.Date(ms));
    }
}
