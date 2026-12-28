package app.lumen.tv;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The makes whose lights are on the Wi-Fi by themselves, with no hub and no button (the owner, 2026-12-28: "any other one
 * people use?"): Govee, WiZ and LIFX, each with its own small messages over UDP, as they publish them. No Android in here.
 */
abstract class WifiLights {
    /** A light found: its own id, which stays, what to call it, and where it is on the network, which can change. */
    static final class Found {
        final String id, name, host;

        Found(String id, String name, String host) {
            this.id = id;
            this.name = name;
            this.host = host;
        }
    }

    /** The letter its lights' ids begin with, before a colon. */
    final char letter;

    WifiLights(char letter) {
        this.letter = letter;
    }

    /** The lights on this network, each of {@code hosts} asked. */
    abstract Map<String, Found> find(List<String> hosts, int ms) throws IOException;

    /** Each one's level now, by address: 0 when off; one that doesn't answer isn't in it. */
    abstract Map<String, Integer> levels(Iterable<String> hosts) throws IOException;

    abstract void set(Map<String, Integer> to, Map<String, Integer> was, int ms) throws IOException;

    static final WifiLights GOVEE = new WifiLights('g') {
        @Override
        Map<String, Found> find(List<String> hosts, int ms) throws IOException {
            Map<String, Found> m = new LinkedHashMap<>();
            for (Govee.Found f : Govee.find(hosts, ms).values()) m.put(f.id, new Found(f.id, "Govee " + f.model, f.host));
            return m;
        }

        @Override
        Map<String, Integer> levels(Iterable<String> hosts) throws IOException {
            return Govee.levels(hosts);
        }

        @Override
        void set(Map<String, Integer> to, Map<String, Integer> was, int ms) throws IOException {
            Govee.set(to, was, ms);
        }
    };

    /** WiZ (Philips' cheaper ones): JSON on port 38899, answered to whoever asks. They dim down to 10. */
    static final WifiLights WIZ = new WifiLights('w') {
        private static final int PORT = 38899;

        @Override
        Map<String, Found> find(List<String> hosts, int ms) throws IOException {
            final Map<String, Found> found = new LinkedHashMap<>();
            ask(hosts, PORT, json("getPilot", new JSONObject()), 2, ms / 2, -1, (host, b, n) -> {
                JSONObject r = result(b, n);
                if (r != null && !r.optString("mac").isEmpty()) found.put(r.optString("mac"), new Found(r.optString("mac"), "WiZ", host));
                return found.size();
            });
            return found;
        }

        @Override
        Map<String, Integer> levels(Iterable<String> hosts) throws IOException {
            final Map<String, Integer> got = new HashMap<>();
            ask(hosts, PORT, json("getPilot", new JSONObject()), 3, 500, count(hosts), (host, b, n) -> {
                JSONObject r = result(b, n);
                // a plug has no "dimming"
                if (r != null && r.has("state")) got.put(host, r.optBoolean("state") ? Math.max(1, Math.min(100, r.optInt("dimming", 100))) : 0);
                return got.size();
            });
            return got;
        }

        @Override
        void set(Map<String, Integer> to, Map<String, Integer> was, int ms) throws IOException {
            step(to, was, ms, 250, (s, host, v, last) -> {
                try {
                    JSONObject p = new JSONObject();
                    if (v <= 0) {
                        if (!last) return;
                        p.put("state", false);
                    } else p.put("state", true).put("dimming", Math.max(10, v));
                    send(s, host, PORT, json("setPilot", p));
                } catch (JSONException e) {
                    throw new IOException(e);
                }
            });
        }

        private byte[] json(String method, JSONObject params) {
            try {
                return new JSONObject().put("method", method).put("params", params).toString().getBytes(StandardCharsets.UTF_8);
            } catch (JSONException e) {
                throw new IllegalStateException(e);
            }
        }

        private JSONObject result(byte[] b, int n) {
            try {
                return new JSONObject(new String(b, 0, n, StandardCharsets.UTF_8)).optJSONObject("result");
            } catch (JSONException e) {
                return null;
            }
        }
    };

    /** LIFX: its own binary messages on port 56700. It fades by itself, keeping each light's color. */
    static final WifiLights LIFX = new WifiLights('l') {
        private static final int PORT = 56700, GET = 101, STATE = 107, SET_COLOR = 102, SET_POWER = 117;
        /** Each one's color as last read (hue, saturation, kelvin), by address: a brightness is only set along with it. */
        private final Map<String, short[]> colors = new java.util.concurrent.ConcurrentHashMap<>();

        @Override
        Map<String, Found> find(List<String> hosts, int ms) throws IOException {
            final Map<String, Found> found = new LinkedHashMap<>();
            ask(hosts, PORT, message(GET, new byte[0]), 2, ms / 2, -1, (host, b, n) -> {
                if (!state(host, b, n)) return found.size();
                StringBuilder id = new StringBuilder();
                for (int i = 8; i < 14; i++) id.append(String.format(java.util.Locale.ROOT, "%02x", b[i]));
                int end = 48;
                while (end < 80 && b[end] != 0) end++;
                String name = new String(b, 48, end - 48, StandardCharsets.UTF_8).trim();
                found.put(id.toString(), new Found(id.toString(), name.isEmpty() ? "LIFX" : "LIFX " + name, host));
                return found.size();
            });
            return found;
        }

        @Override
        Map<String, Integer> levels(Iterable<String> hosts) throws IOException {
            final Map<String, Integer> got = new HashMap<>();
            ask(hosts, PORT, message(GET, new byte[0]), 3, 500, count(hosts), (host, b, n) -> {
                if (state(host, b, n)) {
                    ByteBuffer x = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
                    int bri = x.getShort(40) & 0xffff, power = x.getShort(46) & 0xffff;
                    got.put(host, power == 0 ? 0 : Math.max(1, Math.round(bri * 100f / 65535)));
                }
                return got.size();
            });
            return got;
        }

        @Override
        void set(Map<String, Integer> to, Map<String, Integer> was, int ms) throws IOException {
            try (DatagramSocket s = new DatagramSocket()) {
                // said three times: a message can be lost
                for (int go = 0; go < 3; go++) {
                    for (Map.Entry<String, Integer> e : to.entrySet()) {
                        int v = e.getValue();
                        short[] c = colors.get(e.getKey());
                        if (v > 0 && c != null) {
                            ByteBuffer p = ByteBuffer.allocate(13).order(ByteOrder.LITTLE_ENDIAN);
                            p.put((byte) 0).putShort(c[0]).putShort(c[1]).putShort((short) Math.round(v * 655.35f)).putShort(c[2]).putInt(ms);
                            send(s, e.getKey(), PORT, message(SET_COLOR, p.array()));
                        }
                        send(s, e.getKey(), PORT, message(SET_POWER, ByteBuffer.allocate(6).order(ByteOrder.LITTLE_ENDIAN).putShort((short) (v > 0 ? 0xffff : 0)).putInt(ms).array()));
                    }
                    if (go < 2) nap(60);
                }
            }
        }

        /** A light's own state heard, its color kept. */
        private boolean state(String host, byte[] b, int n) {
            if (n < 88 || (b[32] & 0xff | (b[33] & 0xff) << 8) != STATE) return false;
            ByteBuffer x = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
            colors.put(host, new short[]{x.getShort(36), x.getShort(38), x.getShort(42)});
            return true;
        }

        private byte[] message(int type, byte[] payload) {
            ByteBuffer m = ByteBuffer.allocate(36 + payload.length).order(ByteOrder.LITTLE_ENDIAN);
            // 1024: its protocol; 0x1000: addressable; 0x2000: for any light, whichever is at that address
            m.putShort((short) m.capacity()).putShort((short) (1024 | 0x1000 | 0x2000)).putInt(0x4c554d45);
            m.position(32);
            return m.putShort((short) type).putShort((short) 0).put(payload).array();
        }
    };

    static final WifiLights[] ALL = {GOVEE, WIZ, LIFX};

    interface Heard {
        /** An answer; how many are in now. */
        int from(String host, byte[] b, int n);
    }

    /** Each host asked, {@code times} over, each time heard for {@code ms}; done early once {@code enough} are in (-1: never). */
    static void ask(Iterable<String> hosts, int port, byte[] what, int times, int ms, int enough, Heard heard) throws IOException {
        byte[] b = new byte[4096];
        int in = 0;
        try (DatagramSocket s = new DatagramSocket()) {
            for (int go = 0; go < times; go++) {
                int n = 0;
                for (String h : hosts) {
                    try {
                        send(s, h, port, what);
                    } catch (IOException ignored) {
                        // no way to that one
                    }
                    // a few at a time: a burst is dropped
                    if (++n % 16 == 0) nap(12);
                }
                long end = System.nanoTime() + ms * 1_000_000L;
                while (true) {
                    int left = (int) ((end - System.nanoTime()) / 1_000_000L);
                    if (left <= 0) break;
                    s.setSoTimeout(left);
                    DatagramPacket p = new DatagramPacket(b, b.length);
                    try {
                        s.receive(p);
                    } catch (SocketTimeoutException e) {
                        break;
                    } catch (IOException e) {
                        // "nobody at that port", said by one of the many asked
                        continue;
                    }
                    in = heard.from(p.getAddress().getHostAddress(), b, p.getLength());
                    if (enough >= 0 && in >= enough) return;
                }
            }
        }
    }

    interface Step {
        void to(DatagramSocket s, String host, int level, boolean last) throws IOException;
    }

    /** Down or up in steps, for a make with no slow way of its own; the last one said three times, as a message can be lost. */
    static void step(Map<String, Integer> to, Map<String, Integer> was, int ms, int each, Step f) throws IOException {
        int steps = Math.max(1, ms / each);
        try (DatagramSocket s = new DatagramSocket()) {
            for (int k = 1; k <= steps + 2; k++) {
                boolean last = k >= steps;
                for (Map.Entry<String, Integer> e : to.entrySet()) {
                    int end = e.getValue(), from = was.containsKey(e.getKey()) ? was.get(e.getKey()) : end;
                    f.to(s, e.getKey(), last ? end : from + (end - from) * k / steps, last);
                }
                if (k < steps + 2) nap(last ? 80 : each);
            }
        }
    }

    static void send(DatagramSocket s, String host, int port, byte[] b) throws IOException {
        s.send(new DatagramPacket(b, b.length, InetAddress.getByName(host), port));
    }

    private static int count(Iterable<String> hosts) {
        int n = 0;
        for (String ignored : hosts) n++;
        return n;
    }

    static void nap(int ms) throws IOException {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            throw new IOException(e);
        }
    }
}
