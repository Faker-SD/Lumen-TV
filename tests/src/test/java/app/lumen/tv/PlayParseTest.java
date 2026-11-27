package app.lumen.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.StringReader;
import java.util.Arrays;
import java.util.List;

/** Play's readers: M3U lists the way IPTV services write them, and Stremio add-on manifests, streams and details. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, application = AuraApp.class)
public class PlayParseTest {
    @Test
    public void m3uHardCases() throws Exception {
        String list = "﻿#EXTM3U url-tvg=\"http://x/epg.xml\"\r\n"
                + "#EXTINF:-1 tvg-id=\"a.es\" tvg-name=\"A1\" tvg-logo=\"http://l/a.png\" group-title=\"News, Spain\",Antena 3 HD\r\n"
                + "#EXTVLCOPT:http-user-agent=VLC/3.0\r\n#EXTVLCOPT:http-referrer=http://ref/\r\n"
                + "http://s/a.m3u8\r\n\r\n"
                + "#EXTINF:0,Second\n#EXTGRP:Movies\nhttp://s/b.ts|User-Agent=Mozilla%2F5.0&Referer=http://r\n"
                + "http://s/no-extinf/channel.m3u8\n"
                + "#EXTINF:-1 tvg-name=\"Only Tvg Name\",\nrtmp://s/c\n";
        List<M3u.Channel> t = M3u.parse(new StringReader(list));
        assertEquals(4, t.size());
        assertEquals("Antena 3 HD", t.get(0).name);
        assertEquals("News, Spain", t.get(0).group);
        assertEquals("http://l/a.png", t.get(0).logo);
        assertEquals("VLC/3.0", t.get(0).headers.get("User-Agent"));
        assertEquals("http://ref/", t.get(0).headers.get("Referer"));
        assertEquals("Movies", t.get(1).group);
        assertEquals("http://s/b.ts", t.get(1).url);
        assertEquals("Mozilla/5.0", t.get(1).headers.get("User-Agent"));
        assertEquals("channel", t.get(2).name);
        assertEquals(3, t.get(2).number);
        assertEquals("Only Tvg Name", t.get(3).name);
        assertEquals(Arrays.asList("News, Spain", "Movies"), M3u.groups(t));
    }

    @Test
    public void addonAddresses() {
        assertEquals("https://torrentio.strem.fun/manifest.json", Stremio.manifestUrl("stremio://torrentio.strem.fun/manifest.json"));
        assertEquals("https://v3-cinemeta.strem.io/manifest.json", Stremio.manifestUrl("v3-cinemeta.strem.io"));
        assertEquals("https://x.io/conf/manifest.json", Stremio.manifestUrl("https://x.io/conf/"));
        assertNull(Stremio.manifestUrl("hello world"));
        assertEquals("https://x.io/stream/series/tt0903747:1:2.json", Stremio.route("https://x.io", "stream", "series", "tt0903747:1:2", null));
        assertEquals("https://x.io/catalog/movie/top/search=the%20bear.json",
                Stremio.route("https://x.io", "catalog", "movie", "top", Stremio.extra("search", "the bear", "skip", null)));
    }

    @Test
    public void manifestsStreamsAndDetails() throws Exception {
        Stremio.Addon c = new Stremio.Addon(Stremio.CINEMETA, new JSONObject("{\"id\":\"com.linvo.cinemeta\",\"name\":\"Cinemeta\","
                + "\"resources\":[\"catalog\",\"meta\"],\"types\":[\"movie\",\"series\"],\"idPrefixes\":[\"tt\"],"
                + "\"catalogs\":[{\"type\":\"movie\",\"id\":\"top\",\"name\":\"Popular\",\"extra\":[{\"name\":\"search\"},{\"name\":\"skip\"}]},"
                + "{\"type\":\"movie\",\"id\":\"year\",\"extra\":[{\"name\":\"genre\",\"isRequired\":true}]}]}"));
        assertTrue(c.catalogs.get(0).browsable() && c.catalogs.get(0).searchable() && c.catalogs.get(0).pages());
        assertFalse(c.catalogs.get(1).browsable());
        assertTrue(c.serves("meta", "movie", "tt1"));
        assertFalse(c.serves("stream", "movie", "tt1"));
        Stremio.Addon t = new Stremio.Addon("https://t/manifest.json", new JSONObject("{\"id\":\"t\",\"name\":\"T\","
                + "\"resources\":[{\"name\":\"stream\",\"types\":[\"movie\",\"series\"],\"idPrefixes\":[\"tt\",\"kitsu\"]}],\"types\":[\"movie\"]}"));
        assertTrue(t.serves("stream", "series", "tt1:1:1"));
        assertFalse(t.serves("stream", "tv", "tt1"));
        Stremio.Stream s = new Stremio.Stream("T", new JSONObject("{\"name\":\"T 4k\",\"infoHash\":\"ABC\",\"sources\":[\"tracker:udp://tr:80\"]}"));
        assertTrue(s.torrent());
        assertEquals("magnet:?xt=urn:btih:abc&dn=T%204k&tr=udp%3A%2F%2Ftr%3A80", s.magnet());
        Stremio.Meta m = new Stremio.Meta(new JSONObject("{\"id\":\"tt1\",\"name\":\"S\",\"videos\":[{\"id\":\"a\",\"season\":2,\"episode\":1},"
                + "{\"id\":\"b\",\"season\":0,\"episode\":1},{\"id\":\"c\",\"season\":1,\"episode\":1}]}"), "series");
        assertEquals(Arrays.asList(1, 2, 0), m.seasons());
    }
}
