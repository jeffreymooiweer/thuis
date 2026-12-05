package nl.thuis.launcher;

import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.junit.rules.TemporaryFolder;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class LiveBackgroundPriorityTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    private final List<LiveConnections.Lease> leases=new ArrayList<>();
    private LiveConnections.Lease track(LiveConnections.Lease lease){if(lease!=null)leases.add(lease);return lease;}
    @After public void cleanup(){for(LiveConnections.Lease l:leases)l.close();assertTrue(LiveConnections.idle());}
    @Test public void remoteUsageAndUnknownUsageNeverOpenBackgroundStreams()throws Exception{
        for(int active:new int[]{-1,1,2,10})assertNull(LiveConnections.background("remote",active,()->{}));
        assertTrue(LiveConnections.idle());
    }
    @Test public void existingWatchingOrRecordingAlwaysPreventsSamplingEvenOnAnotherSource()throws Exception{
        track(LiveConnections.acquire("recording",2,0));assertNull(LiveConnections.background("same",0,()->{}));
        assertNull(LiveConnections.background("another-subscription",0,()->{}));
    }
    @Test public void foregroundClosesBackgroundBeforeGrantingTheSingleConnection()throws Exception{
        AtomicReference<LiveConnections.Lease> thumbnail=new AtomicReference<>();AtomicBoolean stopped=new AtomicBoolean();
        thumbnail.set(track(LiveConnections.background("one",0,()->{stopped.set(true);thumbnail.get().close();})));
        assertEquals(1,LiveConnections.used("one"));LiveConnections.Lease watching=track(LiveConnections.acquire("one",1,0));
        assertTrue(stopped.get());assertNotNull(watching);assertEquals(1,LiveConnections.used("one"));
        assertNull(LiveConnections.background("one",0,()->{}));
    }
    @Test public void priorityReservationCoversTheProviderStatusRequest()throws Exception{
        try(LiveConnections.Foreground pending=LiveConnections.foreground()){
            assertNull(LiveConnections.background("one",0,()->{}));
            track(LiveConnections.acquire("one",1,0));
        }
        assertEquals(1,LiveConnections.used("one"));
    }
    @Test public void delayedDecoderReleaseCompletesBeforeARecorderAcquiresItsSlot()throws Exception{
        AtomicReference<LiveConnections.Lease> thumbnail=new AtomicReference<>();CountDownLatch cancel=new CountDownLatch(1);
        thumbnail.set(track(LiveConnections.background("one",0,cancel::countDown)));ExecutorService worker=Executors.newSingleThreadExecutor();
        try{Future<LiveConnections.Lease> recording=worker.submit(()->LiveConnections.acquire("one",1,0));
            assertTrue(cancel.await(1,TimeUnit.SECONDS));assertFalse(recording.isDone());assertNull(LiveConnections.background("two",0,()->{}));
            thumbnail.get().close();assertNotNull(track(recording.get(1,TimeUnit.SECONDS)));assertEquals(1,LiveConnections.used("one"));
        }finally{worker.shutdownNow();}
    }
    @Test public void anExternalStreamStillBlocksAConnectionAfterPreemption()throws Exception{
        try{LiveConnections.acquire("remote",1,1);fail();}catch(java.io.IOException expected){}
        assertTrue(LiveConnections.idle());assertNotNull(track(LiveConnections.background("local",0,()->{})));
    }
    @Test public void statusRequiresExplicitAuthenticatedNumericCounts()throws Exception{
        JSONObject valid=new JSONObject().put("auth",1).put("status","Active").put("active_cons","0").put("max_connections","1");
        assertTrue(XtreamApi.verifiedConnections(valid));
        for(String key:new String[]{"active_cons","max_connections","auth"}){JSONObject missing=new JSONObject(valid.toString());missing.remove(key);assertFalse(XtreamApi.verifiedConnections(missing));}
        for(Object count:new Object[]{-1,"unknown",true,JSONObject.NULL})assertFalse(XtreamApi.verifiedConnections(new JSONObject(valid.toString()).put("active_cons",count)));
        assertFalse(XtreamApi.verifiedConnections(new JSONObject(valid.toString()).put("status","Expired")));
        assertFalse(XtreamApi.verifiedConnections(new JSONObject(valid.toString()).put("max_connections","0")));
    }
    @Test public void backgroundChecksFreshProviderStatusAndNeverGuessesForAPlaylist()throws Exception{
        AtomicInteger active=new AtomicInteger(0),calls=new AtomicInteger();
        LiveTvDiskCache cache=new LiveTvDiskCache(temp.newFolder(),1000000,10,1000,10000,0,LiveTvDiskCache.PLAIN,Runnable::run,System::currentTimeMillis);
        LiveTvClient client=new LiveTvClient(RuntimeEnvironment.getApplication(),cache,cache,(s,url,max)->{
            assertTrue(url.contains("/player_api.php?"));assertFalse(url.contains("/live/"));calls.incrementAndGet();
            return new JSONObject().put("user_info",new JSONObject().put("auth",1).put("status","Active").put("active_cons",active.get()).put("max_connections",1)).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        });
        LiveTvClient.Source source=new LiveTvClient.Source(new JSONObject().put("id","src_aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa").put("type","xtream").put("url","https://provider.test").put("user","fixture").put("password","fixture"));
        LiveTvData.Channel channel=new LiveTvData.Channel(source.id,"one","NPO 1","1","","one","https://provider.test/live/one.ts",false);
        LiveTvClient.Playback playback=new LiveTvClient.Playback(source,channel,Collections.singletonList(channel),null);
        LiveConnections.Lease first=track(client.backgroundConnection(playback,()->{}));assertNotNull(first);first.close();
        active.set(1);assertNull(client.backgroundConnection(playback,()->{}));assertEquals(2,calls.get());
        LiveTvClient.Source playlist=new LiveTvClient.Source(new JSONObject().put("id","src_bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb").put("type","iptv").put("url","https://provider.test/list.m3u"));
        assertNull(client.backgroundConnection(new LiveTvClient.Playback(playlist,channel,Collections.singletonList(channel),null),()->{}));assertEquals(2,calls.get());
    }
    @Test public void homeRowPreferencesRoundTripWithoutReenablingHiddenRows()throws Exception{
        JSONObject input=new JSONObject("{home:{rowOrder:['today','app:com.example.video','apps','today','invalid'],rows:{apps:false,continue:false}},liveTv:{homeNow:false,homePrefetch:false}}");
        JSONObject clean=LauncherConfig.normalize(input);assertEquals("[\"today\",\"app:com.example.video\",\"apps\",\"continue\",\"recent\",\"now\"]",clean.getJSONObject("home").getJSONArray("rowOrder").toString());
        assertFalse(clean.getJSONObject("home").getJSONObject("rows").getBoolean("apps"));assertFalse(clean.getJSONObject("liveTv").getBoolean("homePrefetch"));
        assertEquals(clean.toString(),LauncherConfig.normalize(clean).toString());
    }
}
