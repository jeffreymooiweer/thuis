package nl.thuis.launcher;

import org.json.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import java.io.*;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "nl-rNL")
public class LiveTvPersistentCacheTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();
    private static final String ID = "src_aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    private final AtomicLong clock = new AtomicLong(1000000);
    private final Queue<Runnable> refreshes = new ArrayDeque<>();
    private final List<String> calls = Collections.synchronizedList(new ArrayList<>());
    private File channels, logos;
    private boolean offline, updated;
    private String replacementLogo = "";
    @Before public void setup() throws Exception { channels = temp.newFolder(); logos = temp.newFolder(); }
    private LiveTvDiskCache cache(File directory, long fresh) {
        return new LiveTvDiskCache(directory, 16000000, 100, fresh, 1000000, 0, LiveTvDiskCache.PLAIN, refreshes::add, clock::get);
    }
    private byte[] bytes(String s) { return s.getBytes(StandardCharsets.UTF_8); }
    private byte[] fetch(LiveTvClient.Source source, String url, int max) throws Exception {
        calls.add(url); if (offline) throw new IOException("fixture offline");
        if (url.contains("/logo")) return Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jzasAAAAASUVORK5CYII=");
        if (url.contains("get_short_epg")) return bytes("{\"epg_listings\":[]}");
        if (url.contains("get_live_streams")) {
            boolean first = url.contains("category_id=1");
            return bytes(new JSONArray().put(new JSONObject().put("stream_id", first ? 1 : 2)
                .put("name", first ? updated ? "New Channel" : "NPO 1 HD" : "ESPN 1 HD")
                .put("stream_icon", "https://provider.example/logo" + replacementLogo + ".png")).toString());
        }
        if (url.endsWith("epg.xml")) return bytes("<tv></tv>");
        if (source.type.equals("iptv")) return bytes("#EXTM3U\n#EXTINF:-1 tvg-id=\"npo1\" tvg-logo=\"https://provider.example/logo.png\",NPO 1\nhttps://provider.example/private/1.ts\n");
        if (source.type.equals("hdhomerun")) return bytes("[{\"GuideNumber\":\"1\",\"GuideName\":\"NPO 1\",\"URL\":\"http://tuner.example/auto/v1\"}]");
        if (source.type.equals("tvheadend")) return bytes("{\"entries\":[{\"uuid\":\"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa\",\"name\":\"NPO 1\",\"number\":1,\"enabled\":true}]}");
        throw new IOException("Unexpected fixture request");
    }
    private JSONObject config(String type) throws Exception {
        JSONObject cfg = new JSONObject().put("id", ID).put("type", type).put("name", "Fixture").put("url", "https://provider.example")
            .put("user", "fixture").put("password", "fixture-password").put("channelLineup", new JSONObject().put("selected", type.equals("xtream") ? "country:NL" : "all"));
        if (type.equals("xtream")) cfg.put("categoryIds", new JSONArray("[\"1\",\"2\"]")).put("categoryNames", new JSONObject("{\"1\":\"NL | GENERAL\",\"2\":\"NL | SPORTS\"}"));
        if (type.equals("iptv")) cfg.put("epg", "https://provider.example/epg.xml");
        return cfg;
    }
    private LiveTvClient client(JSONObject cfg) throws Exception {
        LiveTvClient client = new LiveTvClient(RuntimeEnvironment.getApplication(), cache(channels, 1000), cache(logos, 10000), this::fetch);
        Field sources = LiveTvClient.class.getDeclaredField("sources"); sources.setAccessible(true);
        ((Map<String, LiveTvClient.Source>) sources.get(client)).put(ID, new LiveTvClient.Source(cfg)); return client;
    }
    private JSONObject index(int offset) throws Exception {
        return new JSONObject().put("sourceId", ID).put("indexOnly", true).put("incremental", true).put("offset", offset).put("limit", 8);
    }
    private long count(String part) { return calls.stream().filter(s -> s.contains(part)).count(); }
    private void refresh() { while (!refreshes.isEmpty()) refreshes.remove().run(); }

    @Test public void restartRestoresOnlyTheRequestedCategoryAndSharesLogosWithPlayer() throws Exception {
        LiveTvClient first = client(config("xtream")); JSONObject page = first.guide(index(0));
        String id = page.getJSONArray("channels").getJSONObject(0).getString("id");
        assertEquals(1, count("get_live_streams")); assertEquals(0, count("get_short_epg")); assertNotNull(first.logo(ID, id));
        assertEquals(1, count("/logo"));
        LiveTvClient second = client(config("xtream")); offline = true;
        JSONObject restored = second.guide(index(0)); assertEquals(page.getJSONArray("channels").toString(), restored.getJSONArray("channels").toString());
        assertNotNull(second.logo(ID, id));
        LiveTvClient.Playback playback = second.playback(ID, id, "country:NL");
        assertNotNull(second.playerLogo(ID, playback.channel));
        assertEquals(1, count("get_live_streams")); assertEquals(1, count("/logo"));
        assertTrue(playback.channel.stream.contains("fixture-password"));
        assertFalse(restored.toString().contains("fixture-password")); assertFalse(restored.toString().contains("https://provider.example"));
    }
    @Test public void scrollingStillFetchesJustOneNewCategoryAndRefreshBypassesDisk() throws Exception {
        LiveTvClient c = client(config("xtream")); JSONObject first = c.guide(index(0));
        c.guide(index(first.getInt("next"))); assertEquals(2, count("get_live_streams")); assertEquals(0, count("get_short_epg"));
        updated = true; JSONObject fresh = c.guide(index(0).put("refresh", true));
        assertEquals("New Channel", fresh.getJSONArray("channels").getJSONObject(0).getString("title")); assertEquals(3, count("get_live_streams"));
        c.guide(index(fresh.getInt("next"))); assertEquals(4, count("get_live_streams"));
    }
    @Test public void backgroundRefreshDoesNotResetAnActiveCursorButUpdatesNextVisit() throws Exception {
        client(config("xtream")).guide(index(0)); clock.addAndGet(1001); updated = true;
        LiveTvClient c = client(config("xtream")); JSONObject stale = c.guide(index(0));
        assertEquals("NPO 1", stale.getJSONArray("channels").getJSONObject(0).getString("title")); assertEquals(1, refreshes.size());
        refresh(); c.guide(index(stale.getInt("next"))); // An active scroll remains valid.
        JSONObject nextVisit = c.guide(index(0));
        assertEquals("New Channel", nextVisit.getJSONArray("channels").getJSONObject(0).getString("title"));
    }
    @Test public void changedLogoUrlAndAccountCannotReuseOldImages() throws Exception {
        LiveTvClient c = client(config("xtream")); JSONObject first = c.guide(index(0)); String id = first.getJSONArray("channels").getJSONObject(0).getString("id");
        assertNotNull(c.logo(ID, id)); replacementLogo = "-v2"; c.guide(index(0).put("refresh", true)); assertNotNull(c.logo(ID, id)); assertEquals(2, count("/logo"));
        LiveTvClient other = client(config("xtream").put("password", "another-account")); other.guide(index(0)); assertNotNull(other.logo(ID, id)); assertEquals(3, count("/logo"));
    }
    @Test public void m3uHdHomeRunAndTvHeadendListsSurviveRestartWithoutProviderRequests() throws Exception {
        for (String type : Arrays.asList("iptv", "hdhomerun", "tvheadend")) {
            offline = false; LiveTvClient c = client(config(type)); JSONObject first = c.guide(index(0)); assertEquals(type, 1, first.getJSONArray("channels").length());
            int before = calls.size(); offline = true; JSONObject restored = client(config(type)).guide(index(0));
            assertEquals(type, first.getJSONArray("channels").toString(), restored.getJSONArray("channels").toString()); assertEquals(type, before, calls.size());
        }
    }
    @Test public void programmeUpdatesDoNotRedownloadAnM3uPlaylist() throws Exception {
        LiveTvClient c = client(config("iptv")); c.guide(index(0)); assertEquals(1, calls.size());
        c.guide(new JSONObject().put("sourceId", ID)); assertEquals(2, calls.size()); assertEquals(1, count("epg.xml"));
        assertEquals("https://provider.example", calls.get(0));
    }
    @Test public void homeFeedWarmsOnlyTwoCategoriesWithoutConsumingGuideCursor() throws Exception {
        LiveTvClient c=client(config("xtream"));JSONObject first=c.guide(index(0));assertEquals(1,count("get_live_streams"));
        JSONObject home=c.homeGuide(ID,new JSONObject());assertEquals(2,home.getJSONArray("channels").length());assertEquals(2,count("get_live_streams"));
        JSONObject continued=c.guide(index(first.getInt("next")));assertEquals(1,continued.getJSONArray("channels").length());assertEquals(2,count("get_live_streams"));
    }
    @Test public void repeatedVisitsDoNotPostponeIndexExpiryForever() throws Exception {
        LiveTvClient c = client(config("xtream")); c.guide(index(0)); LiveTvClient.Source s = c.source(ID);
        Object currentIndex = s.index;Field created = currentIndex.getClass().getDeclaredField("created"); created.setAccessible(true);
        long original = System.currentTimeMillis() - 10000; created.setLong(s.index, original);
        c.guide(index(0)); assertEquals(original, created.getLong(s.index));
        clock.addAndGet(1001); created.setLong(s.index, System.currentTimeMillis() - 300001); s.lineupLoader.clear();
        c.guide(index(0)); assertEquals(1, refreshes.size());
    }
}
