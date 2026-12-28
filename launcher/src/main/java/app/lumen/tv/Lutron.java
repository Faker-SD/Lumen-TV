package app.lumen.tv;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Principal;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import javax.net.ssl.KeyManager;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509ExtendedKeyManager;
import javax.net.ssl.X509TrustManager;

/**
 * A Lutron Smart Hub (Caseta, RA2 Select, RadioRA 3) spoken to over the home's own network, no cloud: one JSON object a
 * line over TLS, both sides with a certificate. The messages are as pylutron-caseta has them (Apache License 2.0). No
 * Android in here, so it's tested against a pretend hub.
 */
final class Lutron implements Closeable {
    static final int PAIR_PORT = 8083, PORT = 8081;
    /** The hub's button: this long to press it. */
    static final int PRESS_MS = 180_000;

    /** What pairing gives, kept to come back with: Lumen's key, its certificate from the hub, and who signed the hub's own. */
    static final class Pass {
        final String key, cert, ca;

        Pass(String key, String cert, String ca) {
            this.key = key;
            this.cert = cert;
            this.ca = ca;
        }
    }

    /** A light: its zone's number, its name with its room, and whether it dims or only goes on and off. */
    static final class Light {
        final String zone, name;
        final boolean dims;

        Light(String zone, String name, boolean dims) {
            this.zone = zone;
            this.name = name;
            this.dims = dims;
        }
    }

    private final SSLSocket s;
    private final InputStream in;
    private final OutputStream out;
    private int asked;

    private Lutron(SSLSocket s) throws IOException {
        this.s = s;
        in = new java.io.BufferedInputStream(s.getInputStream());
        out = s.getOutputStream();
    }

    // ---- pairing -------------------------------------------------------------------------------

    /**
     * Asks {@code host} for a certificate of Lumen's own. {@code ready} is told once the hub waits for its button, with
     * what closes the wait. Blocks till it's pressed.
     */
    static Pass pair(String host, int port, int pressMs, Ready ready) throws IOException {
        try {
            KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
            g.initialize(2048);
            KeyPair mine = g.generateKeyPair();
            List<X509Certificate> makers = new ArrayList<>();
            for (String m : LutronKeys.MAKERS) makers.add(cert(m));
            PrivateKey shared = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(pkcs8(un64(LutronKeys.KEY))));
            Lutron c = open(host, port, shared, cert(LutronKeys.CERT), makers);
            try {
                if (ready != null) ready.press(c);
                c.s.setSoTimeout(pressMs);
                while (true) {
                    JSONObject m = c.line();
                    JSONObject h = m.optJSONObject("Header"), b = m.optJSONObject("Body");
                    if (h == null || b == null || !h.optString("ContentType").startsWith("status;")) continue;
                    JSONObject st = b.optJSONObject("Status");
                    JSONArray can = st == null ? null : st.optJSONArray("Permissions");
                    boolean pressed = false;
                    for (int i = 0; can != null && i < can.length(); i++) pressed |= "PhysicalAccess".equals(can.optString(i));
                    if (pressed) break;
                }
                c.s.setSoTimeout(10_000);
                c.send(new JSONObject()
                        .put("Header", new JSONObject().put("RequestType", "Execute").put("Url", "/pair").put("ClientTag", "get-cert"))
                        .put("Body", new JSONObject().put("CommandType", "CSR").put("Parameters", new JSONObject()
                                .put("CSR", pem("CERTIFICATE REQUEST", request(mine))).put("DisplayName", "Lumen")
                                .put("DeviceUID", "000000000000").put("Role", "Admin"))));
                while (true) {
                    JSONObject m = c.line();
                    JSONObject h = m.optJSONObject("Header");
                    if (h == null || !"get-cert".equals(h.optString("ClientTag"))) continue;
                    JSONObject got = m.getJSONObject("Body").getJSONObject("SigningResult");
                    return new Pass(b64(mine.getPrivate().getEncoded()), got.getString("Certificate"), got.getString("RootCertificate"));
                }
            } finally {
                c.close();
            }
        } catch (GeneralSecurityException | JSONException e) {
            throw new IOException(e);
        }
    }

    interface Ready {
        /** The hub waits for its button; {@code wait} closed gives up. */
        void press(Closeable wait);
    }

    // ---- once paired ---------------------------------------------------------------------------

    static Lutron connect(String host, int port, Pass p) throws IOException {
        try {
            List<X509Certificate> makers = new ArrayList<>();
            makers.add(cert(p.ca));
            // RadioRA 3's own certificate is signed by Lutron's root, whatever it answered as its root
            for (String m : LutronKeys.MAKERS) makers.add(cert(m));
            Lutron c = open(host, port, KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(un64(p.key))), cert(p.cert), makers);
            c.s.setSoTimeout(6000);
            return c;
        } catch (GeneralSecurityException e) {
            throw new IOException(e);
        }
    }

    /** The lights: dimmers and switches, not the shades, the fans or the remotes. */
    List<Light> lights() throws IOException {
        List<Light> l = new ArrayList<>();
        JSONArray all = list("/device", "Devices");
        for (int i = 0; all != null && i < all.length(); i++) {
            JSONObject d = all.optJSONObject(i);
            JSONArray z = d == null ? null : d.optJSONArray("LocalZones");
            if (z == null || z.length() == 0) continue;
            int kind = kind(d.optString("DeviceType"));
            if (kind == 0) continue;
            JSONArray full = d.optJSONArray("FullyQualifiedName");
            StringBuilder name = new StringBuilder();
            for (int k = 0; full != null && k < full.length(); k++) name.append(k == 0 ? "" : " · ").append(full.optString(k));
            l.add(new Light(id(z.optJSONObject(0)), name.length() == 0 ? d.optString("Name") : name.toString(), kind == 2));
        }
        if (!l.isEmpty()) return l;
        // the bigger systems (RadioRA 3) list them by room
        JSONArray rooms = list("/area", "Areas");
        for (int i = 0; rooms != null && i < rooms.length(); i++) {
            JSONObject r = rooms.optJSONObject(i);
            JSONArray zs = r == null ? null : list("/area/" + id(r) + "/associatedzone", "Zones");
            for (int k = 0; zs != null && k < zs.length(); k++) {
                JSONObject z = zs.optJSONObject(k);
                int kind = z == null ? 0 : kind(z.optString("ControlType"));
                if (kind != 0) l.add(new Light(id(z), r.optString("Name") + " · " + z.optString("Name"), kind == 2));
            }
        }
        return l;
    }

    /** 2 a dimmer, 1 a switch, 0 not a light. */
    static int kind(String type) {
        String t = type.toLowerCase(Locale.ROOT);
        if (t.contains("shade") || t.contains("fan") || t.contains("blind") || t.contains("drape") || t.contains("keypad") || t.contains("pico") || t.contains("remote")) return 0;
        if (t.contains("dimm") || t.equals("whitetune") || t.equals("powpak0-10v")) return 2;
        return t.contains("switch") ? 1 : 0;
    }

    /** The lights' levels now, 0 to 100, in their order; -1 where the hub doesn't say. All asked at once. */
    int[] levels(List<Light> of) throws IOException {
        List<String> tags = new ArrayList<>();
        for (Light l : of) tags.add(put("ReadRequest", "/zone/" + l.zone + "/status", null));
        Map<String, JSONObject> got = wait(tags);
        int[] v = new int[of.size()];
        for (int i = 0; i < v.length; i++) {
            JSONObject b = got.get(tags.get(i));
            JSONObject st = b == null ? null : b.optJSONObject("ZoneStatus");
            v[i] = st == null ? -1 : (int) Math.round(st.optDouble("Level", -1));
        }
        return v;
    }

    /** Each light to its level, together, taking {@code seconds} when it dims. */
    void set(Map<Light, Integer> to, int seconds) throws IOException {
        List<String> tags = new ArrayList<>();
        List<Light> dimmed = new ArrayList<>();
        for (Map.Entry<Light, Integer> e : to.entrySet()) {
            if (!e.getKey().dims) continue;
            dimmed.add(e.getKey());
            tags.add(put("CreateRequest", "/zone/" + e.getKey().zone + "/commandprocessor", dimmed(e.getValue(), seconds)));
        }
        List<String> plain = new ArrayList<>();
        for (Map.Entry<Light, Integer> e : to.entrySet()) if (!e.getKey().dims) plain.add(put("CreateRequest", "/zone/" + e.getKey().zone + "/commandprocessor", go(e.getValue())));
        Map<String, JSONObject> got = wait(tags);
        // one that won't dim with a time: put there plainly
        for (int i = 0; i < tags.size(); i++) if (got.get(tags.get(i)) == null) plain.add(put("CreateRequest", "/zone/" + dimmed.get(i).zone + "/commandprocessor", go(to.get(dimmed.get(i)))));
        wait(plain);
    }

    private static JSONObject dimmed(int level, int seconds) throws IOException {
        try {
            return new JSONObject().put("Command", new JSONObject().put("CommandType", "GoToDimmedLevel")
                    .put("DimmedLevelParameters", new JSONObject().put("Level", level)
                            .put("FadeTime", String.format(Locale.ROOT, "00:%02d:%02d", seconds / 60, seconds % 60))));
        } catch (JSONException e) {
            throw new IOException(e);
        }
    }

    private static JSONObject go(int level) throws IOException {
        try {
            return new JSONObject().put("Command", new JSONObject().put("CommandType", "GoToLevel")
                    .put("Parameter", new JSONArray().put(new JSONObject().put("Type", "Level").put("Value", level))));
        } catch (JSONException e) {
            throw new IOException(e);
        }
    }

    /** Asked now and then, so the line stays open through a film; what the hub said by itself meanwhile is read away. */
    void ping() throws IOException {
        ask("ReadRequest", "/server/1/status/ping", null);
    }

    @Override
    public void close() {
        try {
            s.close();
        } catch (IOException ignored) {
        }
    }

    // ---- the lines -----------------------------------------------------------------------------

    private JSONArray list(String url, String of) throws IOException {
        JSONObject b = ask("ReadRequest", url, null);
        return b == null ? null : b.optJSONArray(of);
    }

    /** The answer's body (an empty one for a "done" that says no more); null when the hub refuses it. */
    private JSONObject ask(String what, String url, JSONObject body) throws IOException {
        String tag = put(what, url, body);
        return wait(Collections.singletonList(tag)).get(tag);
    }

    /** Sent, its answer not waited for: its tag. */
    private String put(String what, String url, JSONObject body) throws IOException {
        try {
            String tag = "lumen-" + ++asked;
            JSONObject o = new JSONObject().put("CommuniqueType", what).put("Header", new JSONObject().put("ClientTag", tag).put("Url", url));
            if (body != null) o.put("Body", body);
            send(o);
            return tag;
        } catch (JSONException e) {
            throw new IOException(e);
        }
    }

    /** The answers to all of these, by tag; one refused isn't in it. */
    private Map<String, JSONObject> wait(List<String> tags) throws IOException {
        Map<String, JSONObject> got = new HashMap<>();
        Set<String> left = new HashSet<>(tags);
        while (!left.isEmpty()) {
            JSONObject m = line();
            JSONObject h = m.optJSONObject("Header");
            String tag = h == null ? "" : h.optString("ClientTag");
            if (!left.remove(tag) || !h.optString("StatusCode", "200").startsWith("2")) continue;
            JSONObject b = m.optJSONObject("Body");
            got.put(tag, b == null ? new JSONObject() : b);
        }
        return got;
    }

    private void send(JSONObject o) throws IOException {
        // the same text on every hub: a "/" isn't written "\/"
        out.write((o.toString().replace("\\/", "/") + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    private JSONObject line() throws IOException {
        while (true) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            int c;
            while ((c = in.read()) != '\n') {
                if (c < 0) throw new IOException("the hub closed the line");
                if (b.size() > 4_000_000) throw new IOException("too long an answer");
                b.write(c);
            }
            String t = new String(b.toByteArray(), StandardCharsets.UTF_8).trim();
            if (t.isEmpty()) continue;
            try {
                return new JSONObject(t);
            } catch (JSONException e) {
                throw new IOException("not an answer");
            }
        }
    }

    private static String id(JSONObject o) {
        String h = o == null ? "" : o.optString("href");
        return h.substring(h.lastIndexOf('/') + 1);
    }

    // ---- TLS and certificates ------------------------------------------------------------------

    private static Lutron open(String host, int port, final PrivateKey key, final X509Certificate cert, final List<X509Certificate> makers) throws IOException {
        Socket plain = new Socket();
        try {
            plain.connect(new InetSocketAddress(host, port), 4000);
            plain.setSoTimeout(10_000);
            SSLContext ctx = SSLContext.getInstance("TLS");
            ctx.init(new KeyManager[]{new Mine(key, cert)}, new TrustManager[]{new Theirs(makers)}, new SecureRandom());
            SSLSocket t = (SSLSocket) ctx.getSocketFactory().createSocket(plain, host, port, true);
            List<String> ok = new ArrayList<>();
            for (String p : t.getSupportedProtocols()) if (p.equals("TLSv1.2") || p.equals("TLSv1.3")) ok.add(p);
            t.setEnabledProtocols(ok.toArray(new String[0]));
            t.startHandshake();
            return new Lutron(t);
        } catch (GeneralSecurityException e) {
            close(plain);
            throw new IOException(e);
        } catch (IOException | RuntimeException e) {
            close(plain);
            throw e;
        }
    }

    private static void close(Socket s) {
        try {
            s.close();
        } catch (IOException ignored) {
        }
    }

    /**
     * The hub is a Lutron, or the one paired with: its certificate signed by one of {@code makers}. Its name isn't checked
     * (it's reached by number), nor its dates (a hub's clock can be off).
     */
    private static final class Theirs implements X509TrustManager {
        private final List<X509Certificate> makers;

        Theirs(List<X509Certificate> makers) {
            this.makers = makers;
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String auth) throws CertificateException {
            if (chain == null || chain.length == 0) throw new CertificateException("no certificate");
            for (int i = 0; i < chain.length; i++) {
                for (X509Certificate m : makers) if (chain[i].equals(m) || signed(chain[i], m)) return;
                if (i + 1 >= chain.length || !signed(chain[i], chain[i + 1]) || chain[i + 1].getBasicConstraints() < 0) break;
            }
            throw new CertificateException("not a Lutron hub");
        }

        private static boolean signed(X509Certificate c, X509Certificate by) {
            try {
                if (!c.getIssuerX500Principal().equals(by.getSubjectX500Principal())) return false;
                c.verify(by.getPublicKey());
                return true;
            } catch (GeneralSecurityException | RuntimeException e) {
                return false;
            }
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String auth) throws CertificateException {
            throw new CertificateException();
        }

        @Override
        public X509Certificate[] getAcceptedIssuers() {
            return makers.toArray(new X509Certificate[0]);
        }
    }

    private static final class Mine extends X509ExtendedKeyManager {
        private final PrivateKey key;
        private final X509Certificate cert;

        Mine(PrivateKey key, X509Certificate cert) {
            this.key = key;
            this.cert = cert;
        }

        @Override
        public String[] getClientAliases(String type, Principal[] issuers) {
            return new String[]{"lumen"};
        }

        @Override
        public String chooseClientAlias(String[] type, Principal[] issuers, Socket s) {
            return "lumen";
        }

        @Override
        public String chooseEngineClientAlias(String[] type, Principal[] issuers, SSLEngine e) {
            return "lumen";
        }

        @Override
        public String[] getServerAliases(String type, Principal[] issuers) {
            return null;
        }

        @Override
        public String chooseServerAlias(String type, Principal[] issuers, Socket s) {
            return null;
        }

        @Override
        public X509Certificate[] getCertificateChain(String alias) {
            return new X509Certificate[]{cert};
        }

        @Override
        public PrivateKey getPrivateKey(String alias) {
            return key;
        }
    }

    /** A request for a certificate in the name "Lumen" (PKCS #10), written out by hand: Android has nothing for it. */
    static byte[] request(KeyPair k) throws GeneralSecurityException {
        byte[] sha256Rsa = {0x06, 0x09, 0x2a, (byte) 0x86, 0x48, (byte) 0x86, (byte) 0xf7, 0x0d, 0x01, 0x01, 0x0b};
        byte[] cn = {0x06, 0x03, 0x55, 0x04, 0x03};
        byte[] name = der(0x30, der(0x31, der(0x30, cn, der(0x0c, "Lumen".getBytes(StandardCharsets.UTF_8)))));
        byte[] info = der(0x30, der(0x02, new byte[]{0}), name, k.getPublic().getEncoded(), der(0xa0));
        Signature sig = Signature.getInstance("SHA256withRSA");
        sig.initSign(k.getPrivate());
        sig.update(info);
        return der(0x30, info, der(0x30, sha256Rsa, new byte[]{0x05, 0x00}), der(0x03, new byte[]{0}, sig.sign()));
    }

    /** An RSA key as PKCS #1 has it, in the wrapping Java reads (PKCS #8). */
    private static byte[] pkcs8(byte[] rsa) {
        byte[] alg = {0x30, 0x0d, 0x06, 0x09, 0x2a, (byte) 0x86, 0x48, (byte) 0x86, (byte) 0xf7, 0x0d, 0x01, 0x01, 0x01, 0x05, 0x00};
        return der(0x30, der(0x02, new byte[]{0}), alg, der(0x04, rsa));
    }

    private static byte[] der(int tag, byte[]... parts) {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        for (byte[] p : parts) body.write(p, 0, p.length);
        int n = body.size();
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(tag);
        if (n >= 0x100) {
            o.write(0x82);
            o.write(n >> 8);
        } else if (n >= 0x80) o.write(0x81);
        o.write(n & 0xff);
        o.write(body.toByteArray(), 0, n);
        return o.toByteArray();
    }

    /** From PEM or bare base64. */
    private static X509Certificate cert(String text) throws GeneralSecurityException {
        String t = text;
        int b = t.indexOf("-----BEGIN CERTIFICATE-----");
        if (b >= 0) {
            int e = t.indexOf("-----END", b);
            if (e < 0) throw new CertificateException("cut short");
            t = t.substring(b + 27, e);
        }
        return (X509Certificate) CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(un64(t)));
    }

    private static String pem(String what, byte[] der) {
        String b = b64(der);
        StringBuilder s = new StringBuilder("-----BEGIN ").append(what).append("-----\n");
        for (int i = 0; i < b.length(); i += 64) s.append(b, i, Math.min(b.length(), i + 64)).append('\n');
        return s.append("-----END ").append(what).append("-----\n").toString();
    }

    private static final String B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";

    // java.util.Base64 is only there from Android 8, and Android's own isn't there in a test
    static String b64(byte[] d) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < d.length; i += 3) {
            int v = (d[i] & 0xff) << 16 | (i + 1 < d.length ? (d[i + 1] & 0xff) << 8 : 0) | (i + 2 < d.length ? d[i + 2] & 0xff : 0);
            s.append(B64.charAt(v >> 18)).append(B64.charAt(v >> 12 & 63)).append(i + 1 < d.length ? B64.charAt(v >> 6 & 63) : '=').append(i + 2 < d.length ? B64.charAt(v & 63) : '=');
        }
        return s.toString();
    }

    static byte[] un64(String t) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        int v = 0, bits = 0;
        for (int i = 0; i < t.length(); i++) {
            int k = B64.indexOf(t.charAt(i));
            if (k < 0) continue;
            v = v << 6 | k;
            bits += 6;
            if (bits >= 8) {
                bits -= 8;
                o.write(v >> bits & 0xff);
            }
        }
        return o.toByteArray();
    }
}
