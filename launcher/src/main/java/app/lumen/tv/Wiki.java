package app.lumen.tv;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Wikidata (free, no key), as the phone uses it: a film's series (Rocky → II…, Creed) and an actor's films
 * and series. Only the film's IMDb id or the actor's name is asked. Off the main thread.
 */
final class Wiki {
    private Wiki() { }

    private static JSONArray ask(String q) {
        try {
            Map<String, String> h = new HashMap<>();
            h.put("User-Agent", "LumenTV/1.0 (personal media app)");
            h.put("Accept", "application/sparql-results+json");
            String body = PlayNet.text("https://query.wikidata.org/sparql?format=json&query=" + Stremio.enc(q), h, 4 << 20);
            return new JSONObject(body).getJSONObject("results").getJSONArray("bindings");
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    private static String v(JSONObject b, String k) {
        JSONObject o = b.optJSONObject(k);
        return o == null ? "" : o.optString("value", "");
    }

    private static Stremio.Preview preview(String id, String type, String name, String date) {
        JSONObject o = new JSONObject();
        try {
            o.put("id", id).put("type", type).put("name", name)
                    .put("poster", "https://images.metahub.space/poster/medium/" + id + "/img")
                    .put("releaseInfo", date.length() >= 4 ? date.substring(0, 4) : "");
        } catch (JSONException ignored) {
        }
        return new Stremio.Preview(o, type);
    }

    /** The other films of the same film series, oldest first (the film's item first, then its series: one query for both is slow). */
    /** The cast in billing order, as the phone has it (owner, 2026-12-01: the TV showed three, without faces). */
    static List<String> cast(String imdb) {
        List<String> out = new ArrayList<>();
        if (imdb == null || !imdb.matches("tt\\d+")) return out;
        JSONArray rows = ask("SELECT ?name (MIN(?o) AS ?ord) WHERE { ?film wdt:P345 \"" + imdb + "\". ?film p:P161 ?st. ?st ps:P161 ?p. "
                + "OPTIONAL{?st pq:P1545 ?o} ?p rdfs:label ?name. FILTER(lang(?name)=\"en\" || lang(?name)=\"mul\") } GROUP BY ?name ORDER BY ?ord LIMIT 40");
        for (int i = 0; rows != null && i < rows.length(); i++) {
            String n = v(rows.optJSONObject(i), "name");
            if (!n.isEmpty() && !out.contains(n)) out.add(n);
        }
        return out;
    }

    static List<Stremio.Preview> sequels(String imdb) {
        List<Stremio.Preview> out = new ArrayList<>();
        if (imdb == null || !imdb.matches("tt\\d+")) return out;
        JSONArray f = ask("SELECT ?f WHERE { ?f wdt:P345 \"" + imdb + "\" } LIMIT 1");
        String item = f.length() == 0 ? "" : v(f.optJSONObject(0), "f");
        item = item.substring(item.lastIndexOf('/') + 1);
        if (!item.matches("Q\\d+")) return out;
        JSONArray rows = ask("SELECT ?imdb (SAMPLE(?l) AS ?name) (MIN(?d) AS ?date) WHERE { wd:" + item + " wdt:P179 ?s. ?s wdt:P31/wdt:P279* wd:Q24856. "
                + "?other wdt:P179 ?s; wdt:P345 ?imdb; rdfs:label ?l. FILTER(lang(?l)=\"en\" || lang(?l)=\"mul\") OPTIONAL{?other wdt:P577 ?d} } "
                + "GROUP BY ?imdb ORDER BY ?date LIMIT 40");
        for (int i = 0; i < rows.length(); i++) {
            JSONObject b = rows.optJSONObject(i);
            String id = v(b, "imdb");
            if (id.startsWith("tt") && !id.equals(imdb)) out.add(preview(id, "movie", v(b, "name"), v(b, "date")));
        }
        return out;
    }

    /** An actor's films and series, newest first (the films, then the series). */
    static List<Stremio.Preview> actor(String name) {
        List<Stremio.Preview> films = new ArrayList<>(), shows = new ArrayList<>();
        String n = name.replace("\"", "").replace("\\", "").trim();
        if (n.isEmpty()) return films;
        JSONArray rows = ask("SELECT ?imdb (SAMPLE(?l) AS ?name) (MIN(?d) AS ?date) (MAX(?s) AS ?series) WHERE { "
                + "VALUES ?pl { \"" + n + "\"@en \"" + n + "\"@mul } ?p rdfs:label ?pl; wdt:P31 wd:Q5. ?film wdt:P161 ?p; wdt:P345 ?imdb; rdfs:label ?l. "
                + "FILTER(lang(?l)=\"en\" || lang(?l)=\"mul\") FILTER NOT EXISTS{?film wdt:P31 wd:Q21191270} FILTER NOT EXISTS{?film wdt:P31 wd:Q3464665} "
                + "OPTIONAL{?film wdt:P577 ?d} BIND(IF(EXISTS{?film wdt:P31/wdt:P279* wd:Q5398426},1,0) AS ?s) } GROUP BY ?imdb ORDER BY DESC(?date) LIMIT 120");
        for (int i = 0; i < rows.length(); i++) {
            JSONObject b = rows.optJSONObject(i);
            String id = v(b, "imdb");
            if (!id.startsWith("tt")) continue;
            boolean series = "1".equals(v(b, "series"));
            (series ? shows : films).add(preview(id, series ? "series" : "movie", v(b, "name"), v(b, "date")));
        }
        films.addAll(shows);
        return films;
    }
}
