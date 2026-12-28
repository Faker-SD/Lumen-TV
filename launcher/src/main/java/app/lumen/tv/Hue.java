package app.lumen.tv;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/**
 * A Philips Hue bridge, spoken to over the home's own network as Philips publishes it, no cloud: its round button pressed
 * once gives Lumen a name of its own there. The bridge's certificate is its own, so the one it shows when its button is
 * pressed is kept, and only that one spoken to after. No Android in here, so it's tested against a pretend bridge.
 */
final class Hue {
    /** What pairing gives: Lumen's name at the bridge, a secret, and the bridge's own certificate, known again by it. */
    static final class Pass {
        final String user, pin;

        Pass(String user, String pin) {
            this.user = user;
            this.pin = pin;
        }
    }

    private final String base;
    private final Pass pass;

    /** {@code at}: the bridge's address, a port after it when it isn't the usual one. */
    Hue(String at, Pass pass) {
        this.base = "https://" + at + "/api/" + pass.user;
        this.pass = pass;
    }

    /** The bridges among these addresses. */
    static List<String> find(List<String> hosts) {
        final List<String> found = Collections.synchronizedList(new ArrayList<String>());
        final ExecutorService many = Executors.newFixedThreadPool(32);
        for (final String h : hosts) many.execute(() -> {
            String[] at = h.split(":");
            try (Socket s = new Socket()) {
                s.connect(new InetSocketAddress(at[0], at.length > 1 ? Integer.parseInt(at[1]) : 443), 700);
            } catch (IOException e) {
                return;
            }
            try {
                if (!new JSONObject(ask("GET", "https://" + h + "/api/0/config", null, new String[1], null)).optString("bridgeid").isEmpty()) found.add(h);
            } catch (IOException | JSONException ignored) {
                // something else with a page of its own
            }
        });
        many.shutdown();
        try {
            many.awaitTermination(20, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
        }
        many.shutdownNow();
        return new ArrayList<>(found);
    }

    /** Asks the bridge for a name of Lumen's own, over and over until its button is pressed. */
    static Pass pair(String at, int pressMs, Lutron.Ready ready) throws IOException {
        final boolean[] stop = {false};
        long end = System.nanoTime() + pressMs * 1_000_000L;
        boolean told = false;
        while (!stop[0] && System.nanoTime() < end) {
            String[] shown = new String[1];
            try {
                Object o = new org.json.JSONTokener(ask("POST", "https://" + at + "/api", new JSONObject().put("devicetype", "lumen#app").toString(), shown, null)).nextValue();
                JSONObject r = o instanceof JSONArray ? ((JSONArray) o).optJSONObject(0) : null;
                JSONObject ok = r == null ? null : r.optJSONObject("success");
                if (ok != null && !ok.optString("username").isEmpty()) return new Pass(ok.optString("username"), shown[0]);
                JSONObject bad = r == null ? null : r.optJSONObject("error");
                // 101: its button hasn't been pressed
                if (bad == null || bad.optInt("type") != 101) throw new IOException("refused");
            } catch (JSONException e) {
                throw new IOException("not an answer");
            }
            if (!told && ready != null) ready.press(() -> stop[0] = true);
            told = true;
            try {
                Thread.sleep(1200);
            } catch (InterruptedException e) {
                throw new IOException(e);
            }
        }
        throw stop[0] ? new IOException("stopped") : new SocketTimeoutException("not pressed");
    }

    /** The lights, each with its room. */
    List<Lutron.Light> lights() throws IOException {
        try {
            Map<String, String> rooms = new HashMap<>();
            JSONObject g = read("/groups");
            for (Iterator<String> i = g.keys(); i.hasNext(); ) {
                JSONObject r = g.optJSONObject(i.next());
                JSONArray of = r == null || !r.optString("type").equals("Room") ? null : r.optJSONArray("lights");
                for (int k = 0; of != null && k < of.length(); k++) rooms.put(of.optString(k), r.optString("name"));
            }
            List<Lutron.Light> l = new ArrayList<>();
            JSONObject all = read("/lights");
            for (Iterator<String> i = all.keys(); i.hasNext(); ) {
                String id = i.next();
                JSONObject o = all.optJSONObject(id);
                JSONObject st = o == null ? null : o.optJSONObject("state");
                if (st == null) continue;
                String room = rooms.get(id);
                l.add(new Lutron.Light("h:" + id, (room == null ? "Hue" : room) + " · " + o.optString("name"), st.has("bri")));
            }
            Collections.sort(l, (a, b) -> a.name.compareToIgnoreCase(b.name));
            return l;
        } catch (JSONException e) {
            throw new IOException("not an answer");
        }
    }

    /** The lights' levels now, 0 to 100, in their order; -1 for one the bridge can't reach (its lamp switched off at the wall). */
    int[] levels(List<Lutron.Light> of) throws IOException {
        try {
            JSONObject all = read("/lights");
            int[] v = new int[of.size()];
            for (int i = 0; i < v.length; i++) {
                JSONObject o = all.optJSONObject(of.get(i).zone.substring(2));
                JSONObject st = o == null ? null : o.optJSONObject("state");
                v[i] = st == null || !st.optBoolean("reachable", true) ? -1 : !st.optBoolean("on") ? 0 : st.has("bri") ? Math.max(1, Math.round(st.optInt("bri") * 100f / 254)) : 100;
            }
            return v;
        } catch (JSONException e) {
            throw new IOException("not an answer");
        }
    }

    void set(Map<Lutron.Light, Integer> to, int seconds) throws IOException {
        try {
            for (Map.Entry<Lutron.Light, Integer> e : to.entrySet()) {
                int v = e.getValue();
                JSONObject o = new JSONObject().put("on", v > 0).put("transitiontime", seconds * 10);
                if (v > 0 && e.getKey().dims) o.put("bri", Math.max(1, Math.min(254, Math.round(v * 2.54f))));
                ask("PUT", base + "/lights/" + e.getKey().zone.substring(2) + "/state", o.toString(), null, pass.pin);
            }
        } catch (JSONException e) {
            throw new IOException(e);
        }
    }

    private JSONObject read(String what) throws IOException, JSONException {
        String t = ask("GET", base + what, null, null, pass.pin);
        // an error comes as a list
        if (t.trim().startsWith("[")) throw new IOException("refused");
        return new JSONObject(t);
    }

    /** {@code shown} takes the certificate it showed; with {@code pin}, only that one is spoken to. */
    private static String ask(String method, String url, String body, final String[] shown, final String pin) throws IOException {
        HttpsURLConnection c = (HttpsURLConnection) new URL(url).openConnection(java.net.Proxy.NO_PROXY);
        try {
            SSLContext ctx = SSLContext.getInstance("TLS");
            ctx.init(null, new TrustManager[]{new X509TrustManager() {
                @Override
                public void checkClientTrusted(X509Certificate[] chain, String type) throws CertificateException {
                    throw new CertificateException();
                }

                @Override
                public void checkServerTrusted(X509Certificate[] chain, String type) throws CertificateException {
                    try {
                        String p = Lutron.b64(MessageDigest.getInstance("SHA-256").digest(chain[0].getEncoded()));
                        if (shown != null) shown[0] = p;
                        if (pin != null && !pin.equals(p)) throw new CertificateException("not the bridge paired with");
                    } catch (GeneralSecurityException e) {
                        throw e instanceof CertificateException ? (CertificateException) e : new CertificateException(e);
                    }
                }

                @Override
                public X509Certificate[] getAcceptedIssuers() {
                    return new X509Certificate[0];
                }
            }}, new SecureRandom());
            c.setSSLSocketFactory(ctx.getSocketFactory());
            // reached by number, its certificate in no such name: known by the certificate itself, above
            c.setHostnameVerifier((h, s) -> true);
            c.setConnectTimeout(3000);
            c.setReadTimeout(5000);
            c.setRequestMethod(method);
            if (body != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                c.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
            }
            if (c.getResponseCode() / 100 != 2) throw new IOException("http " + c.getResponseCode());
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            try (InputStream in = c.getInputStream()) {
                for (int n; (n = in.read(b)) > 0 && o.size() < 4_000_000; ) o.write(b, 0, n);
            }
            return new String(o.toByteArray(), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            throw new IOException(e);
        } finally {
            c.disconnect();
        }
    }
}
