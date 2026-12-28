package app.lumen.tv;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Govee lights with "LAN Control" on in Govee's own app, spoken to over the home's network as Govee publishes it (its WLAN
 * guide): small JSON messages over UDP, no account and no cloud. Asked for on port 4001, told on 4003, they answer on 4002.
 * No Android in here, so it's tested against pretend lights.
 */
final class Govee {
    /** A light found: its own id, which stays, and its model; where it is on the network can change. */
    static final class Found {
        final String id, model, host;

        Found(String id, String model, String host) {
            this.id = id;
            this.model = model;
            this.host = host;
        }
    }

    private static final int ASK = 4001, ANSWER = 4002, TELL = 4003;

    private Govee() { }

    /**
     * The lights on this network, heard for {@code ms}: asked for all together, and at each of {@code hosts} too, since a
     * message to everyone often doesn't get through a Wi-Fi repeater.
     */
    static Map<String, Found> find(List<String> hosts, int ms) throws IOException {
        Map<String, Found> found = new LinkedHashMap<>();
        try (DatagramSocket s = socket()) {
            byte[] ask = message("scan", put("account_topic", "reserve"));
            for (int go = 0; go < 2; go++) {
                try {
                    send(s, "239.255.255.250", ASK, ask);
                } catch (IOException ignored) {
                    // no way out for it on this network: each address on its own
                }
                int n = 0;
                for (String h : hosts) {
                    try {
                        send(s, h, ASK, ask);
                    } catch (IOException ignored) {
                    }
                    // a few at a time: a burst is dropped
                    if (++n % 16 == 0) hear(s, 15, found, null, 0);
                }
                hear(s, ms / 2, found, null, 0);
            }
        }
        return found;
    }

    /** Each one's level now, by address: 0 when off, else its brightness; one that doesn't answer isn't in it. */
    static Map<String, Integer> levels(Iterable<String> hosts) throws IOException {
        Map<String, Integer> got = new HashMap<>();
        try (DatagramSocket s = socket()) {
            byte[] ask = message("devStatus", new JSONObject());
            for (int go = 0; go < 3; go++) {
                int left = 0;
                for (String h : hosts) {
                    if (got.containsKey(h)) continue;
                    left++;
                    send(s, h, TELL, ask);
                }
                if (left == 0) break;
                hear(s, 500, null, got, got.size() + left);
            }
        }
        return got;
    }

    /** Each to its level, by address, stepping there over {@code ms} from {@code was}: they have no slow way of their own. */
    static void set(Map<String, Integer> to, Map<String, Integer> was, int ms) throws IOException {
        int steps = Math.max(1, ms / 200);
        try (DatagramSocket s = socket()) {
            for (int k = 1; k <= steps; k++) {
                for (Map.Entry<String, Integer> e : to.entrySet()) {
                    int end = e.getValue(), from = was.containsKey(e.getKey()) ? was.get(e.getKey()) : end;
                    int v = from + (end - from) * k / steps;
                    // lit first, or a brightness told to one that's off is lost
                    if (k == 1 && from == 0 && end > 0) turn(s, e.getKey(), true);
                    if (v > 0) send(s, e.getKey(), TELL, message("brightness", put("value", v)));
                }
                if (k < steps) nap(200);
            }
            // said three times at the end: a message can be lost and no one answers these
            for (int go = 0; go < 3; go++) {
                nap(80);
                for (Map.Entry<String, Integer> e : to.entrySet()) {
                    turn(s, e.getKey(), e.getValue() > 0);
                    if (e.getValue() > 0) send(s, e.getKey(), TELL, message("brightness", put("value", e.getValue())));
                }
            }
        }
    }

    private static void turn(DatagramSocket s, String host, boolean on) throws IOException {
        send(s, host, TELL, message("turn", put("value", on ? 1 : 0)));
    }

    private static void hear(DatagramSocket s, int ms, Map<String, Found> found, Map<String, Integer> levels, int enough) throws IOException {
        long end = System.nanoTime() + ms * 1_000_000L;
        byte[] b = new byte[4096];
        while (true) {
            int left = (int) ((end - System.nanoTime()) / 1_000_000L);
            if (left <= 0) return;
            s.setSoTimeout(left);
            DatagramPacket p = new DatagramPacket(b, b.length);
            try {
                s.receive(p);
            } catch (SocketTimeoutException e) {
                return;
            }
            try {
                JSONObject m = new JSONObject(new String(b, 0, p.getLength(), StandardCharsets.UTF_8)).getJSONObject("msg");
                JSONObject d = m.optJSONObject("data");
                String host = p.getAddress().getHostAddress();
                if (d == null) continue;
                if (found != null && m.optString("cmd").equals("scan") && !d.optString("device").isEmpty())
                    found.put(d.optString("device"), new Found(d.optString("device"), d.optString("sku", "light"), host));
                if (levels != null && m.optString("cmd").equals("devStatus")) {
                    levels.put(host, d.optInt("onOff") == 0 ? 0 : Math.max(1, Math.min(100, d.optInt("brightness", 100))));
                    if (levels.size() >= enough) return;
                }
            } catch (JSONException ignored) {
                // something else's
            }
        }
    }

    /** They only answer to this port; another program at it for a moment is waited for. */
    private static DatagramSocket socket() throws IOException {
        DatagramSocket s = new DatagramSocket(null);
        s.setReuseAddress(true);
        try {
            s.bind(new InetSocketAddress(ANSWER));
            return s;
        } catch (IOException e) {
            s.close();
            throw e;
        }
    }

    private static void send(DatagramSocket s, String host, int port, byte[] b) throws IOException {
        s.send(new DatagramPacket(b, b.length, InetAddress.getByName(host), port));
    }

    private static JSONObject put(String k, Object v) {
        try {
            return new JSONObject().put(k, v);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] message(String cmd, JSONObject data) throws IOException {
        try {
            return new JSONObject().put("msg", new JSONObject().put("cmd", cmd).put("data", data)).toString().getBytes(StandardCharsets.UTF_8);
        } catch (JSONException e) {
            throw new IOException(e);
        }
    }

    private static void nap(int ms) throws IOException {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            throw new IOException(e);
        }
    }
}
