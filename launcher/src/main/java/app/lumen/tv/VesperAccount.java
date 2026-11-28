package app.lumen.tv;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Bringing in what a Vesper account holds: its Live TV sources (Xtream logins and M3U lists) and a
 * profile's add-ons. Vesper keeps each account's copy in its own Supabase project, one row per
 * account that row-level security keeps to its owner; the project's address and its publishable
 * key are the ones Vesper ships with (lib/core/sync/vesper_account.dart). Lumen signs in, reads
 * that row once and adds what's new. It never writes to the account, and the Vesper password is
 * used for the sign-in only, never kept.
 */
final class VesperAccount {
    static final String URL = "https://xafevntlmbnbzbawpcyl.supabase.co";
    static final String KEY = "sb_publishable_pFtDq5qTJAjeYvbfwnRIgA_hl7BPlnG";
    private static final int MAX = 16 << 20;

    private VesperAccount() { }

    /** A Live TV source as the account keeps it. */
    static final class Source {
        String name = "", type = "", host = "", user = "", secret = "", url = "", guide = "";
    }

    /** One profile's add-ons, in its order. */
    static final class Profile {
        String name = "", key = "";
        final List<String> addons = new ArrayList<>();
    }

    static final class Copy {
        final List<Source> sources = new ArrayList<>();
        final List<Profile> profiles = new ArrayList<>();
    }

    /** What an import did, for the message after it. */
    static final class Result {
        int addons, lists, skipped, failed;
        /** What the account itself holds, and why each one that failed did: so the box says plainly. */
        String profile = "";
        int inAccount, profiles, sourcesInAccount;
        final List<String> why = new ArrayList<>();

        /** "The account has 2 profiles; Lumen read 'Faker': 9 add-ons. …" */
        String report(Context c) {
            StringBuilder b = new StringBuilder(c.getString(R.string.acct_report, profiles, profile.isEmpty() ? "—" : profile, inAccount, sourcesInAccount));
            for (int i = 0; i < Math.min(6, why.size()); i++) b.append("\n• ").append(why.get(i));
            return b.toString();
        }
    }

    /** Signs in and reads the account's copy. Throws with a reason in plain words. */
    /**
     * What the account server is given for what was typed: a username (no @) becomes Vesper's
     * address for it on a domain that takes no mail, as Vesper does since 2026-11-24.
     */
    static String login(String typed) {
        String t = typed == null ? "" : typed.trim();
        return t.contains("@") ? t : t.toLowerCase(java.util.Locale.ROOT) + "@" + USERNAME_DOMAIN;
    }

    static final String USERNAME_DOMAIN = "users.vesper.invalid";

    /** How an account is shown: its username, or its email if it was made with one. */
    static String shown(String email) {
        String e = email == null ? "" : email;
        return e.toLowerCase(java.util.Locale.ROOT).endsWith("@" + USERNAME_DOMAIN) ? e.substring(0, e.length() - USERNAME_DOMAIN.length() - 1) : e;
    }

    static Copy fetch(String email, String password) throws IOException {
        JSONObject token;
        try {
            token = new JSONObject(post(URL + "/auth/v1/token?grant_type=password",
                    new JSONObject().put("email", VesperAccount.login(email)).put("password", password).toString()));
        } catch (JSONException e) {
            throw new PlayNet.Failed("the account server gave an odd answer", 0);
        }
        String access = token.optString("access_token", ""), user = token.optJSONObject("user") != null ? token.optJSONObject("user").optString("id", "") : "";
        if (access.isEmpty() || user.isEmpty()) throw new PlayNet.Failed("that username and password do not match an account", 401);
        HttpURLConnection c = (HttpURLConnection) new URL(URL + "/rest/v1/vesper_sync?select=data&user_id=eq." + Stremio.enc(user)).openConnection();
        c.setConnectTimeout(15_000);
        c.setReadTimeout(30_000);
        c.setRequestProperty("apikey", KEY);
        c.setRequestProperty("Authorization", "Bearer " + access);
        c.setRequestProperty("Accept", "application/json");
        try {
            if (c.getResponseCode() >= 400) throw new PlayNet.Failed("reading the account answered " + c.getResponseCode(), c.getResponseCode());
            String body;
            try (InputStream in = c.getInputStream()) {
                body = new String(PlayNet.read(in, MAX), StandardCharsets.UTF_8);
            }
            JSONArray rows = new JSONArray(body);
            JSONObject row = rows.length() > 0 ? rows.optJSONObject(0) : null;
            if (row == null || row.optJSONObject("data") == null) throw new PlayNet.Failed("this account has nothing saved yet: open Vesper signed in once", 0);
            return read(row.optJSONObject("data"));
        } catch (JSONException e) {
            throw new PlayNet.Failed("the account server gave an odd answer", 0);
        } finally {
            c.disconnect();
        }
    }

    /** The account's copy ({@code data}) read: sources, and each profile's add-ons by their place. Pure, for tests. */
    static Copy read(JSONObject data) {
        Copy out = new Copy();
        JSONObject sources = data.optJSONObject("sources");
        JSONArray keys = sources != null ? sources.names() : null;
        for (int i = 0; keys != null && i < keys.length(); i++) {
            JSONObject x = sources.optJSONObject(keys.optString(i));
            if (x == null) continue;
            Source s = new Source();
            s.name = x.optString("name", "");
            s.type = x.optString("type", "");
            s.host = x.optString("host", "");
            s.user = x.optString("username", "");
            s.secret = x.optString("secret", "");
            s.url = str(x, "url");
            s.host = str(x, "host");
            s.user = str(x, "username");
            s.name = str(x, "name");
            JSONArray g = x.optJSONArray("guides");
            if (g != null && g.length() > 0 && !g.isNull(0)) s.guide = g.optString(0, "");
            out.sources.add(s);
        }
        JSONObject profiles = data.optJSONObject("profiles");
        JSONArray pk = profiles != null ? profiles.names() : null;
        for (int i = 0; pk != null && i < pk.length(); i++) {
            JSONObject p = profiles.optJSONObject(pk.optString(i));
            if (p == null) continue;
            Profile pr = new Profile();
            pr.name = p.optString("name", pk.optString(i));
            pr.key = pk.optString(i);
            JSONObject addons = p.optJSONObject("addons");
            JSONArray ak = addons != null ? addons.names() : null;
            final Map<String, Double> pos = new LinkedHashMap<>();
            for (int j = 0; ak != null && j < ak.length(); j++) {
                JSONObject a = addons.optJSONObject(ak.optString(j));
                if (a == null || a.optString("link", "").isEmpty() || a.has("enabled") && !enabled(a.opt("enabled"))) continue;
                pos.put(a.optString("link"), a.optDouble("pos", j));
            }
            pr.addons.addAll(pos.keySet());
            Collections.sort(pr.addons, (x, y) -> Double.compare(pos.get(x), pos.get(y)));
            out.profiles.add(pr);
        }
        return out;
    }

    /** A text field; a JSON null is none, not the word "null". */
    private static String str(JSONObject o, String k) {
        return o.isNull(k) ? "" : o.optString(k, "");
    }

    private static boolean enabled(Object v) {
        if (v instanceof Boolean) return (Boolean) v;
        if (v instanceof Number) return ((Number) v).intValue() != 0;
        return !"0".equals(String.valueOf(v)) && !"false".equals(String.valueOf(v));
    }

    /**
     * Adds what Lumen doesn't have yet: the sources it can play (Xtream and M3U; portals and
     * tuners aren't something it reads) and {@code profile}'s add-ons. Off the main thread.
     */
    static Result bringIn(Context c, Copy copy, Profile profile) {
        Result r = new Result();
        r.profiles = copy.profiles.size();
        r.sourcesInAccount = copy.sources.size();
        if (profile != null) {
            r.profile = profile.name;
            r.inAccount = profile.addons.size();
        }
        List<M3u.Playlist> have = M3u.lists(c);
        for (Source s : copy.sources) {
            try {
                if (s.type.equals("xtream") && !s.secret.isEmpty()) {
                    String server = M3u.xtreamServer(s.host);
                    if (hasXtream(have, server, s.user)) {
                        r.skipped++;
                        continue;
                    }
                    M3u.addXtream(c, server, s.user, s.secret, s.name, s.guide);
                    r.lists++;
                } else if (s.type.equals("m3u") && !s.url.isEmpty()) {
                    if (hasUrl(have, s.url)) {
                        r.skipped++;
                        continue;
                    }
                    M3u.add(c, s.url, s.name, s.guide);
                    r.lists++;
                } else {
                    r.skipped++;
                }
            } catch (IOException | RuntimeException e) {
                r.failed++;
            }
        }
        if (profile != null) {
            List<String> mine = new ArrayList<>();
            for (Stremio.Addon a : Stremio.installed(c)) mine.add(a.url);
            for (String link : profile.addons) {
                if (link.startsWith("vesper://")) {
                    // Vesper's own catalog: here it's Movies' TMDB rows, with the account's key
                    r.skipped++;
                    continue;
                }
                String url = Stremio.manifestUrl(link);
                if (url == null || mine.contains(url)) {
                    r.skipped++;
                    continue;
                }
                try {
                    Stremio.install(c, url);
                    mine.add(url);
                    r.addons++;
                } catch (IOException | RuntimeException e) {
                    r.failed++;
                    String host = url;
                    try {
                        host = new java.net.URL(url).getHost();
                    } catch (java.net.MalformedURLException ignored) {
                    }
                    r.why.add(host + ": " + PlayNet.clean(e.getMessage()));
                }
            }
        }
        HomeFeeds.forget();
        return r;
    }

    private static boolean hasXtream(List<M3u.Playlist> have, String server, String user) {
        for (M3u.Playlist p : have) if (p.xtream() && p.url.equalsIgnoreCase(server) && p.user.equals(user)) return true;
        return false;
    }

    private static boolean hasUrl(List<M3u.Playlist> have, String url) {
        for (M3u.Playlist p : have) if (!p.xtream() && p.url.equals(url.trim())) return true;
        return false;
    }

    private static String post(String url, String json) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15_000);
        c.setReadTimeout(30_000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("apikey", KEY);
        c.setRequestProperty("Content-Type", "application/json");
        try {
            try (OutputStream out = c.getOutputStream()) {
                out.write(json.getBytes(StandardCharsets.UTF_8));
            }
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String body = in == null ? "" : new String(PlayNet.read(in, MAX), StandardCharsets.UTF_8);
            if (code >= 400) {
                String why = "";
                try {
                    JSONObject e = new JSONObject(body);
                    why = e.optString("error_description", e.optString("msg", e.optString("message", "")));
                } catch (JSONException ignored) {
                }
                if (why.contains("Invalid login")) throw new PlayNet.Failed("that username and password do not match an account", code);
                if (why.contains("not confirmed")) throw new PlayNet.Failed("confirm the email Vesper's account server sent first", code);
                throw new PlayNet.Failed("the account server answered " + code, code);
            }
            return body;
        } finally {
            c.disconnect();
        }
    }
}
