package nl.thuis.launcher;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.ContextWrapper;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.media.tv.TvContract;
import android.net.Uri;
import android.os.SystemClock;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowContentResolver;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class MediaTekGuideTest {
    private static final String INPUT = "com.sony.dtv.test/.DigitalTuner";
    private static final String SOURCE = "tuner_" + LiveTvData.hash(INPUT);
    private static final long BASE = 1_800_000_000L;
    private static int lookups, queries;
    private static long requestedStart, requestedDuration;
    private static RuntimeException failure;
    private static List<EventInfo> events;

    // Only the two read operations and model accessors are exposed by this fixture.
    public static class Cable { public static final String DB_CAB = "test-cable"; }
    public static class Channels {
        public ChannelInfo getChannelInfoByTriplet(String db, int network, int transport, int service) {
            assertEquals(Cable.DB_CAB, db);
            lookups++;
            if (failure != null) throw failure;
            return network == 100 && transport == 2 && service == 44 ? new ChannelInfo() : null;
        }
    }
    public static class ChannelInfo { public int getChannelId() { return 9841; } }
    public static class Schedule {
        public List<EventInfo> getEventListByChannelId(String db, int station, long start, long duration) {
            assertEquals(Cable.DB_CAB, db);
            assertEquals(9841, station);
            queries++;
            requestedStart = start;
            requestedDuration = duration;
            return events;
        }
    }
    public static class EventInfo {
        private final String name;
        private final long start, length;
        EventInfo(String name, long start, long length) { this.name = name; this.start = start; this.length = length; }
        public String getEventTitle() { return name; }
        public String getEventDetail() { return "Cable description"; }
        public long getStartTime() { return start; }
        public long getDuration() { return length; }
    }
    private final ClassLoader library = new ClassLoader(MediaTekGuideTest.class.getClassLoader()) {
        @Override public Class<?> loadClass(String name) throws ClassNotFoundException {
            switch (name) {
                case "com.mediatek.twoworlds.tv.common.MtkTvChCommon": return Cable.class;
                case "com.mediatek.twoworlds.tv.MtkTvChannelList": return Channels.class;
                case "com.mediatek.twoworlds.tv.model.MtkTvChannelInfo": return ChannelInfo.class;
                case "com.mediatek.twoworlds.tv.MtkTvEvent": return Schedule.class;
                case "com.mediatek.twoworlds.tv.model.MtkTvEventInfo": return EventInfo.class;
                default: return super.loadClass(name);
            }
        }
    };

    @Before public void resetFixture() {
        queries = lookups = 0;
        failure = null;
        events = new ArrayList<>();
    }

    @Test public void updateClearsOnlyTheRetiredGuideData() {
        Context context = RuntimeEnvironment.getApplication();
        android.content.SharedPreferences secrets = context.getSharedPreferences("secrets", Context.MODE_PRIVATE);
        secrets.edit().putString("sony.guide.session", "old").putString("another-source", "keep").commit();
        context.getSharedPreferences("sony-guide-pairing", Context.MODE_PRIVATE).edit().putString("client", "old").commit();
        context.getSharedPreferences("sony-guide-now", Context.MODE_PRIVATE).edit().putString("station", "old").commit();
        for (int i = 0; i < 2; i++) {
            RecordingReceiver.removeLegacyGuideData(context);
            assertFalse(secrets.contains("sony.guide.session"));
            assertEquals("keep", secrets.getString("another-source", ""));
            assertTrue(context.getSharedPreferences("sony-guide-pairing", Context.MODE_PRIVATE).getAll().isEmpty());
            assertTrue(context.getSharedPreferences("sony-guide-now", Context.MODE_PRIVATE).getAll().isEmpty());
        }
    }

    private static LiveTvData.Channel station(String type, String key) {
        LiveTvData.Channel c = new LiveTvData.Channel(SOURCE, "7", "Digital", "1", "", "7",
                TvContract.buildChannelUri(7).toString(), false);
        c.tunerType = type;
        c.tunerStationKey = key;
        return c;
    }
    private final LiveTvData.Channel cable = station(TvContract.Channels.TYPE_DVB_C, "dvb:100:2:44");

    @Test public void supplementsOnlyGapsAndPassesUtcSecondsAndMiddlewareChannelId() throws Exception {
        MediaTekGuide guide = new MediaTekGuide(library);
        long from = BASE * 1000 + 500, to = (BASE + 3_600) * 1000 + 200;
        JSONArray rows = new JSONArray().put(LiveTvData.program(cable.id, "Android listing", "", from, (BASE + 600) * 1000));
        events = Arrays.asList(null, new EventInfo("Overlap", BASE, 700), new EventInfo(" ", BASE + 600, 60),
                new EventInfo("Unknown duration", BASE + 600, 604065), new EventInfo("Invalid", BASE + 600, -1),
                new EventInfo("Overflow", BASE + 600, Long.MAX_VALUE), new EventInfo("Earlier", BASE - 10, 10),
                new EventInfo("Future film", BASE + 600, 1800), new EventInfo("Duplicate", BASE + 600, 1800),
                new EventInfo("Evening", BASE + 2400, 3600), new EventInfo("Later", BASE + 8000, 1800));
        guide.supplement(rows, Collections.singletonList(cable), from, to, 10);
        assertEquals(1, queries);
        assertEquals(BASE, requestedStart);
        assertEquals(3601, requestedDuration);
        assertEquals(3, rows.length());
        assertFalse(rows.getJSONObject(0).has("guideSource"));
        JSONObject film = rows.getJSONObject(1);
        assertEquals("Future film", film.getString("title"));
        assertEquals("Cable description", film.getString("summary"));
        assertEquals(MediaTekGuide.SOURCE, film.getString("guideSource"));
        assertEquals((BASE + 600) * 1000, film.getLong("start"));
        assertEquals((BASE + 2400) * 1000, film.getLong("end"));
        guide.supplement(rows, Collections.singletonList(cable), from, to, 10);
        assertEquals(1, queries);
    }

    @Test public void unrelatedInputsMalformedKeysAndUnmatchedStationsDoNotReadEvents() throws Exception {
        MediaTekGuide guide = new MediaTekGuide(library);
        List<LiveTvData.Channel> channels = Arrays.asList(station("TYPE_DVB_T", "dvb:100:2:44"),
                station("TYPE_DVB_C", "row:7:Digital"), station("TYPE_DVB_C", "dvb:100:0:44"),
                station("TYPE_DVB_C", "dvb:100:2:65536"), station("TYPE_DVB_C2", "dvb:100:2:45"));
        guide.supplement(new JSONArray(), channels, BASE * 1000, (BASE + 60) * 1000, 10);
        assertEquals(1, lookups);
        assertEquals(0, queries);
    }

    @Test public void absentOrRestrictedLibraryPreservesRowsAndHonoursDenial() throws Exception {
        List<LiveTvData.Channel> stations = Collections.singletonList(cable);
        JSONArray rows = new JSONArray().put(LiveTvData.program(cable.id, "Saved", "", 0, 10));
        MediaTekGuide absent = new MediaTekGuide(getClass().getClassLoader());
        assertEquals(TunerGuide.FAILED, absent.supplement(rows, stations, 0, 120000, 10));
        MediaTekGuide blocked = new MediaTekGuide(library);
        failure = new SecurityException();
        assertEquals(TunerGuide.DENIED, blocked.supplement(rows, stations, 0, 120000, 10));
        assertEquals(TunerGuide.DENIED, blocked.supplement(rows, stations, 0, 120000, 10));
        assertEquals(1, lookups);
        assertEquals(1, rows.length());
        assertEquals("Saved", rows.getJSONObject(0).getString("title"));
    }

    @Test public void transientFirmwareFailureCanRecoverOnLaterRead() throws Exception {
        MediaTekGuide guide = new MediaTekGuide(library);
        List<LiveTvData.Channel> stations = Collections.singletonList(cable);
        JSONArray rows = new JSONArray();
        failure = new IllegalStateException();
        assertEquals(TunerGuide.FAILED, guide.supplement(rows, stations, 0, 90000, 10));
        failure = null;
        events.add(new EventInfo("Recovered", 20, 200));
        guide.supplement(rows, stations, 0, 90000, 10);
        assertEquals(1, lookups);
        SystemClock.sleep(61000);
        guide.supplement(rows, stations, 0, 90000, 10);
        assertEquals(2, lookups);
        assertEquals("Recovered", rows.getJSONObject(0).getString("title"));
    }

    @Test public void gridPlayerAndDetailsShareListingsWithoutOpeningTvOrWritingToProvider() throws Exception {
        Context context = new ContextWrapper(RuntimeEnvironment.getApplication()) {
            @Override public ClassLoader getClassLoader() { return library; }
            @Override public void startActivity(android.content.Intent intent) { throw new AssertionError("Unexpected launch"); }
        };
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(LiveTvClient.LISTINGS_PERMISSION);
        ShadowContentResolver.registerProviderInternal(TvContract.AUTHORITY, new ContentProvider() {
            public boolean onCreate() { return true; }
            public Cursor query(Uri uri, String[] columns, String selection, String[] args, String sort) {
                MatrixCursor cursor = new MatrixCursor(columns);
                if ("/channel".equals(uri.getPath())) {
                    MatrixCursor.RowBuilder row = cursor.newRow();
                    row.add("_id", 7).add("display_name", "Digital").add("display_number", "1")
                            .add("original_network_id", 100).add("transport_stream_id", 2).add("service_id", 44)
                            .add("type", TvContract.Channels.TYPE_DVB_C);
                } else {
                    assertEquals("/program", uri.getPath());
                    assertEquals("7", uri.getQueryParameter("channel"));
                }
                return cursor;
            }
            public String getType(Uri uri) { return null; }
            public Uri insert(Uri u, ContentValues v) { throw new AssertionError("Unexpected write"); }
            public int update(Uri u, ContentValues v, String s, String[] a) { throw new AssertionError("Unexpected write"); }
            public int delete(Uri u, String s, String[] a) { throw new AssertionError("Unexpected write"); }
        });
        LiveTvClient client = new LiveTvClient(context, null, null, null);
        Field inputs = LiveTvClient.class.getDeclaredField("tunerInputs");
        inputs.setAccessible(true);
        @SuppressWarnings("unchecked") Map<String,String> tuners = (Map<String,String>) inputs.get(client);
        tuners.put(SOURCE, INPUT);
        JSONObject page = new JSONObject().put("sourceId", SOURCE).put("indexOnly", true);
        JSONObject index = client.guide(page);
        String id = index.getJSONArray("channels").getJSONObject(0).getString("id");
        long start = index.getLong("start") / 1000;
        assertEquals(0, lookups);
        events.add(new EventInfo("Current show", start, 1800));
        events.add(new EventInfo("Next show", start + 1800, 3600));
        JSONObject grid = client.guide(page.put("indexOnly", false));
        assertEquals("available", grid.getString("guideStatus"));
        assertEquals(2, grid.getJSONArray("programs").length());
        assertEquals(MediaTekGuide.SOURCE, grid.getJSONArray("programs").getJSONObject(1).getString("guideSource"));
        assertEquals("Next show", client.programme(SOURCE, id, "", (start + 1800) * 1000).getString("title"));
        LiveTvClient.Playback target = client.playback(SOURCE, id);
        assertEquals(TvContract.buildChannelUri(7).toString(), target.channel.stream);
        assertEquals(2, client.playerPrograms(SOURCE, Collections.singletonList(target.channel)).length());
        events.clear();
        assertEquals("empty", client.guide(page).getString("guideStatus"));
        failure = new SecurityException();
        assertEquals("restricted", client.guide(page).getString("guideStatus"));
    }
}
