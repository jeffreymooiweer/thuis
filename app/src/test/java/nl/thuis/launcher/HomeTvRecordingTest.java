package nl.thuis.launcher;

import android.app.AlarmManager;
import android.content.Context;
import android.net.Uri;
import org.json.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.io.*;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,qualifiers="nl-rNL")
public class HomeTvRecordingTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    private Context context;private LiveTvClient client;private RecordingManager recordings;private JSONObject source;
    private final String sourceId="src_aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    private final List<String> calls=new ArrayList<>();private long start,end;
    @Before public void setUp()throws Exception{
        context=RuntimeEnvironment.getApplication();context.getSharedPreferences("recordings",0).edit().clear().commit();new File(context.getFilesDir(),"recordings-v1.json").delete();
        Shadows.shadowOf((AlarmManager)context.getSystemService(Context.ALARM_SERVICE)).setCanScheduleExactAlarms(true);
        start=System.currentTimeMillis()+3600000;end=start+3600000;
        source=new JSONObject().put("id",sourceId).put("name","Fixture").put("type","iptv").put("url","https://provider.test/list.m3u").put("epg","https://provider.test/guide.xml").put("channelLineup",new JSONObject().put("selected","all"));
        client=new LiveTvClient(context,cache(),cache(),(s,url,max)->{calls.add(url);if(url.endsWith(".xml"))return epg().getBytes(StandardCharsets.UTF_8);return ("#EXTM3U\n#EXTINF:-1 tvg-id=\"one\" tvg-country=\"NL\",NPO 1\nhttps://provider.test/one.ts\n#EXTINF:-1 tvg-id=\"two\" tvg-country=\"NL\",NPO 2\nhttps://provider.test/two.ts\n").getBytes(StandardCharsets.UTF_8);});
        LiveTvClient.Source fixture=new LiveTvClient.Source(source);fixture.xmltv=new XmlTvGuide(temp.newFolder(),"fixture-epg",LiveTvDiskCache.PLAIN);
        Field sources=LiveTvClient.class.getDeclaredField("sources");sources.setAccessible(true);((Map<String,LiveTvClient.Source>)sources.get(client)).put(sourceId,fixture);
        Field instance=LiveTvClient.class.getDeclaredField("instance");instance.setAccessible(true);instance.set(null,client);recordings=new RecordingManager(context);
    }
    private LiveTvDiskCache cache()throws Exception{return new LiveTvDiskCache(temp.newFolder(),16000000,100,300000,1000000,0,LiveTvDiskCache.PLAIN,Runnable::run,System::currentTimeMillis);}
    private String date(long ms){return DateTimeFormatter.ofPattern("yyyyMMddHHmmss Z").withZone(ZoneOffset.UTC).format(Instant.ofEpochMilli(ms));}
    private String epg(){return "<tv><programme channel='one' start='"+date(start)+"' stop='"+date(end)+"'><title>Evening film</title><desc>A film.</desc><date>2020</date><category>Film</category><icon src='https://provider.test/private/art.jpg'/></programme><programme channel='two' start='"+date(start)+"' stop='"+date(end)+"'><title>Other film</title></programme></tv>";}
    private JSONObject request(int index)throws Exception{JSONObject guide=client.guide(new JSONObject().put("sourceId",sourceId).put("homeDay",true));JSONArray ch=guide.getJSONArray("channels");return new JSONObject().put("op","schedule").put("sourceId",sourceId).put("channelId",ch.getJSONObject(index).getString("id")).put("start",start/1000*1000);}
    @Test public void scheduleRequiresStorageAndExactAlarmThenPersistsAndCancels()throws Exception{
        JSONObject q=request(0);try{recordings.handle(q);fail();}catch(IOException e){assertTrue(e.getMessage().contains("folder"));}
        recordings.store.chooseInternal();Shadows.shadowOf((AlarmManager)context.getSystemService(Context.ALARM_SERVICE)).setCanScheduleExactAlarms(false);
        try{recordings.handle(q);fail();}catch(IOException e){assertTrue(e.getMessage().contains("alarms"));}
        Shadows.shadowOf((AlarmManager)context.getSystemService(Context.ALARM_SERVICE)).setCanScheduleExactAlarms(true);
        JSONObject result=recordings.handle(q);assertEquals(1,result.getJSONArray("items").length());String id=result.getString("scheduledId");assertEquals(1,recordings.handle(q).getJSONArray("items").length());
        RecordingStore restored=new RecordingStore(context);assertEquals("scheduled",restored.find(id).getString("status"));assertFalse(restored.list().toString().contains("provider.test"));assertFalse(result.toString().contains("account"));
        assertEquals("cancelled",recordings.handle(new JSONObject().put("op","cancel").put("id",id)).getJSONArray("items").getJSONObject(0).getString("status"));
    }
    @Test public void programmeMustComeFromProviderNotForgedBridgeTimes()throws Exception{
        recordings.store.chooseInternal();JSONObject q=request(0);q.put("start",start+120000);try{recordings.handle(q);fail();}catch(IOException e){assertTrue(e.getMessage().contains("guide"));}assertEquals(0,recordings.store.list().length());
    }
    @Test public void overlappingJobsRespectSubscriptionLimit()throws Exception{
        recordings.store.chooseInternal();recordings.handle(request(0));try{recordings.handle(request(1));fail();}catch(IOException e){assertTrue(e.getMessage().contains("overlaps"));}
        source.put("recordingConnections",2);assertEquals(2,recordings.handle(request(1)).getJSONArray("items").length());
    }
    @Test public void livePreviewAndRecordingsShareConnectionBudget()throws Exception{
        LiveTvClient.Playback p=client.playback(sourceId,request(0).getString("channelId"));
        try(LiveConnections.Lease held=client.connection(p,false)){try{client.connection(p,true);fail();}catch(IOException e){assertTrue(e.getMessage().contains("connections"));}}
        try(LiveConnections.Lease held=client.connection(p,true)){assertEquals(1,LiveConnections.used(LiveConnections.account(p)));}
        assertEquals(0,LiveConnections.used(LiveConnections.account(p)));
    }
    @Test public void guidePreservesProgrammeImagesAndHidesPrivateAddresses()throws Exception{
        JSONObject guide=client.guide(new JSONObject().put("sourceId",sourceId));JSONObject p=guide.getJSONArray("programs").getJSONObject(0);
        assertTrue(p.getString("art").startsWith("https://thuis.local/programme-art/"));assertFalse(guide.toString().contains("private/art"));assertEquals("2020",p.getString("year"));assertEquals("Film",p.getString("category"));
    }
    @Test public void midnightAndDstUseLocalCalendarAndNeverMixTomorrow()throws Exception{
        for(String tz:new String[]{"Europe/Amsterdam","America/New_York","Asia/Tokyo","Pacific/Auckland","Africa/Johannesburg"}){
            ZoneId zone=ZoneId.of(tz);long now=ZonedDateTime.of(2026,10,25,18,0,0,0,zone).toInstant().toEpochMilli();JSONArray channels=new JSONArray(),programs=new JSONArray();
            for(int i=0;i<20;i++){String id="c"+i;channels.put(new JSONObject().put("id",id).put("sourceId",sourceId));programs.put(LiveTvData.program(id,"Now "+i,"",now-10000,now+600000));programs.put(LiveTvData.program(id,"Evening "+i,"",now+3600000,now+7200000));programs.put(LiveTvData.program(id,"Tomorrow "+i,"",now+86400000,now+90000000));}
            JSONObject data=HomeTvData.select(channels,programs,Collections.singleton("c15"),now,zone);assertEquals(10,data.getJSONArray("now").length());assertEquals("c15",data.getJSONArray("now").getJSONObject(0).getString("channelId"));assertEquals(12,data.getJSONArray("today").length());assertFalse(data.toString().contains("Tomorrow"));
        }
    }
    @Test public void highlightsDeduplicateTitlesAndDoNotExceedTwoPerChannel()throws Exception{
        long now=ZonedDateTime.now().withHour(8).withMinute(0).toInstant().toEpochMilli();JSONArray ch=new JSONArray().put(new JSONObject().put("id","one").put("sourceId",sourceId)),p=new JSONArray();for(int i=0;i<10;i++)p.put(LiveTvData.program("one","Show "+i,"",now+(i+1)*60000,now+(i+2)*60000));assertEquals(2,HomeTvData.select(ch,p,Collections.emptySet(),now,ZoneId.systemDefault()).getJSONArray("today").length());
    }
    @Test public void ambiguousTitlesNeverGetArbitraryArtwork()throws Exception{
        JSONObject p=new JSONObject().put("title","Godzilla"),a=new JSONObject().put("title","Godzilla").put("type","movie").put("year","1998"),b=new JSONObject().put("title","Godzilla").put("type","movie").put("year","2014");
        assertNull(HomeTvData.match(p,new JSONArray().put(a).put(b)));p.put("year","2014");assertSame(b,HomeTvData.match(p,new JSONArray().put(a).put(b)));assertNull(HomeTvData.match(new JSONObject().put("title","Live nieuws"),new JSONArray().put(a)));
    }
    @Test public void storageFileRoundTripDeletionAndPartialRetention()throws Exception{
        JSONObject row=new JSONObject().put("id","fixture").put("title","A / film").put("status","partial").put("storage","internal");Uri uri=recordings.store.create(row);try(OutputStream out=recordings.store.open(uri)){out.write(new byte[]{1,2,3});}row.put("uri",uri.toString()).put("bytes",3);recordings.store.put(row);
        assertEquals(3,new File(uri.getPath()).length());assertEquals("partial",new RecordingStore(context).find("fixture").getString("status"));recordings.store.remove("fixture");assertFalse(new File(uri.getPath()).exists());
    }
    @Test public void unknownFailureCannotExposeProviderCredentials(){assertEquals("Recording failed. Check the source and recording folder.",RecordingMessages.safe(context,"https://secret-user:secret-pass@provider.test/live"));assertEquals("The folder is not writable.",RecordingMessages.safe(context,"The folder is not writable."));}
    @Test public void rescheduleMarksInterruptedOrMissedJobsAndRevokedAlarms()throws Exception{
        recordings.store.chooseInternal();String id=recordings.handle(request(0)).getString("scheduledId");Shadows.shadowOf((AlarmManager)context.getSystemService(Context.ALARM_SERVICE)).setCanScheduleExactAlarms(false);recordings.reschedule();assertEquals("failed",recordings.store.find(id).getString("status"));
        recordings.store.put(new JSONObject().put("id","interrupted").put("status","recording").put("bytes",188));recordings.store.put(new JSONObject().put("id","missed").put("status","scheduled").put("end",System.currentTimeMillis()-1));recordings.reschedule();assertEquals("interrupted",recordings.store.find("interrupted").getString("status"));assertEquals(188,recordings.store.find("interrupted").getInt("bytes"));assertEquals("missed",recordings.store.find("missed").getString("status"));
    }
    @Test public void metadataAttributionCannotOpenArbitraryExternalAddresses(){assertEquals("https://www.tvmaze.com/shows/42",HomeTvClient.attribution("https://www.tvmaze.com/shows/42"));assertEquals("",HomeTvClient.attribution("https://www.tvmaze.com.evil.test/shows/42"));assertEquals("",HomeTvClient.attribution("intent://anything"));}
    @Test public void dutchSourcesAndImageRedirectsStayWithinPublicHosts(){
        for(String url:new String[]{"https://npo.nl/start/serie/nos-journaal","https://www.kijk.nl/programmas/urk","https://www.tvgids.nl/nieuws-actualiteiten/rtl-nieuws/lineair"})assertEquals(url,HomeTvClient.attribution(url));
        assertEquals("",HomeTvClient.attribution("https://npo.nl/start/serie/news?token=private"));
        String original="https://assets-start.npo.nl/resources/photo.jpg";
        assertTrue(HomeTvClient.imageRedirect(original,original+"?dimensions=640x360"));
        for(String url:new String[]{"http://assets-start.npo.nl/photo.jpg","https://assets-start.npo.nl.evil.test/photo.jpg","https://192.168.1.1/photo.jpg","https://user@assets-start.npo.nl/photo.jpg","https://images.talpa.digital/photo.jpg"})assertFalse(HomeTvClient.imageRedirect(original,url));
    }
    @Test public void metadataCacheRestoresProxyMappingsAndHonoursOptOut()throws Exception{
        DiscoveryClient discovery=new DiscoveryClient(context,new MediaRequests(context));
        JSONObject programme=new JSONObject().put("id","fixture-programme").put("title","Cached show").put("country","NL").put("channelTitle","NPO 1").put("summary","Broadcast-specific text").put("start",123).put("end",456);
        for(String original:new String[]{"https://static.tvmaze.com/uploads/images/original_untouched/1/42.jpg","https://assets-start.npo.nl/resources/programme.jpg?dimensions=1200x675","https://images.talpa.digital/programme.jpg","https://tvgidsassets.nl/upload/r/rtl-nieuws.jpg"}){
        String expected="https://thuis.local/home-tv-art/"+LiveTvData.hash(original);
        for(int restart=0;restart<2;restart++){
            HomeTvClient home=new HomeTvClient(context,discovery);Field offers=HomeTvClient.class.getDeclaredField("offers");offers.setAccessible(true);((Map<String,JSONObject>)offers.get(home)).put("fixture-programme",programme);
            java.lang.reflect.Method key=HomeTvClient.class.getDeclaredMethod("key",JSONObject.class);key.setAccessible(true);
            if(restart==0){Field cache=HomeTvClient.class.getDeclaredField("results");cache.setAccessible(true);((ProgrammeMetadataCache)cache.get(home)).put((String)key.invoke(home,programme),new JSONObject().put("art",original).put("artKind","programme").put("summary","Series description").put("lookupComplete",true));}
            JSONObject result=home.handle(new JSONObject().put("op","enrich").put("id","fixture-programme")).getJSONObject("item");
            assertEquals(expected,result.getString("art"));assertEquals("Broadcast-specific text",result.getString("summary"));assertEquals(123,result.getLong("start"));
            Field images=HomeTvClient.class.getDeclaredField("images");images.setAccessible(true);assertTrue(((Map<?,?>)images.get(home)).containsValue(original));
            home.handle(new JSONObject().put("op","feed").put("sources",new JSONArray()).put("config",new JSONObject().put("homeMetadata",false)));
            ((Map<String,JSONObject>)offers.get(home)).put("fixture-programme",programme);assertEquals(0,home.handle(new JSONObject().put("op","enrich").put("id","fixture-programme")).length());
        }
        }
    }
    @Test public void retryKeepsEarlierPartialRecordingAndRemainsIdempotent()throws Exception{
        recordings.store.chooseInternal();JSONObject q=request(0);String first=recordings.handle(q).getString("scheduledId");JSONObject row=recordings.store.find(first);Uri uri=recordings.store.create(row);try(OutputStream out=recordings.store.open(uri)){out.write(new byte[]{1,2,3});}recordings.store.put(row.put("status","partial").put("bytes",3).put("uri",uri.toString()));
        String second=recordings.handle(q).getString("scheduledId");assertNotEquals(first,second);assertEquals(second,recordings.handle(q).getString("scheduledId"));assertEquals(2,recordings.store.list().length());assertEquals("partial",recordings.store.find(first).getString("status"));assertEquals(3,new File(uri.getPath()).length());
    }
    @Test public void recoveryReadsFileLengthEvenWhenLastProgressWasNotSaved()throws Exception{
        JSONObject row=new JSONObject().put("id","crashed-file").put("title","Fixture").put("storage","internal").put("status","recording");Uri uri=recordings.store.create(row);try(OutputStream out=recordings.store.open(uri)){out.write(new byte[188*3]);}recordings.store.put(row.put("uri",uri.toString()));recordings.reschedule();assertEquals(188*3,recordings.store.find("crashed-file").getInt("bytes"));assertTrue(recordings.snapshot().getJSONArray("items").getJSONObject(0).getBoolean("hasVideo"));
    }
}
