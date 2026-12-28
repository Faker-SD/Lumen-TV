package app.lumen.tv;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Alexa, by way of Voice Monkey (voicemonkey.io): a button of the person's own there starts the Alexa routine they tied to
 * it (the owner, 2026-12-27: everything at home is in Alexa). Only the button's id goes, with the person's own token: never
 * what plays. Amazon lets no app speak to Alexa by itself.
 */
final class Monkey {
    /** The token isn't taken: mistyped, or taken back on their site. */
    static final class Refused extends IOException {
        Refused() {
            super("token refused");
        }
    }

    static final class Button {
        final String id, name;

        Button(String id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    static final String AT = "https://api-v3.voicemonkey.io";
    /** The words that say which button is which: started, paused, over. */
    private static final String[][] WORDS = {{"start", "begin", "empie", "empez", "comen", "começ", "inici", "play"}, {"paus"}, {"end", "over", "stop", "termin", "final", "fin "}};

    private Monkey() { }

    /** The person's Routine Triggers. */
    static List<Button> buttons(String at, String token) throws IOException {
        try {
            JSONArray l = ask(at + "/devices", token, null).optJSONArray("data");
            List<Button> b = new ArrayList<>();
            for (int i = 0; l != null && i < l.length(); i++) {
                JSONObject d = l.optJSONObject(i);
                if (d != null && d.optString("capability").equals("routines") && !d.optString("id").isEmpty()) b.add(new Button(d.optString("id"), d.optString("name", d.optString("id"))));
            }
            return b;
        } catch (JSONException e) {
            throw new IOException("not an answer");
        }
    }

    static void press(String at, String token, String id) throws IOException {
        try {
            ask(at + "/trigger", token, new JSONObject().put("device", id));
        } catch (JSONException e) {
            throw new IOException("not an answer");
        }
    }

    /** The button named for moment {@code k} (0 started, 1 paused, 2 over); "" when none is. */
    static String named(List<Button> of, int k) {
        for (Button b : of) for (String w : WORDS[k]) if ((b.name.toLowerCase(Locale.ROOT) + " ").contains(w)) return b.id;
        return "";
    }

    private static JSONObject ask(String url, String token, JSONObject body) throws IOException, JSONException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(8000);
            c.setReadTimeout(10_000);
            // in the header, not the address: addresses end up in logs
            c.setRequestProperty("Authorization", "Bearer " + token);
            if (body != null) {
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                c.getOutputStream().write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            int code = c.getResponseCode();
            if (code == 401 || code == 403) throw new Refused();
            if (code / 100 != 2) throw new IOException("http " + code);
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            try (InputStream in = c.getInputStream()) {
                for (int n; (n = in.read(b)) > 0 && o.size() < 1_000_000; ) o.write(b, 0, n);
            }
            return new JSONObject(new String(o.toByteArray(), StandardCharsets.UTF_8));
        } finally {
            c.disconnect();
        }
    }
}
