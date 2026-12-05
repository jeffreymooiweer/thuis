package nl.thuis.launcher;

import android.os.Looper;
import android.webkit.ValueCallback;
import android.webkit.WebView;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.Assert.*;

/** Exercises the real JS bridge admission, cancellation and guide response path. No network. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,qualifiers="nl-rNL")
@LooperMode(LooperMode.Mode.PAUSED)
public class MainActivityBridgeTest {
 private static final String SOURCE="src_aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
 private MainActivity activity;
 private MainActivity.Bridge bridge;
 private QueueExecutor executor;
 private final List<JSONObject> responses=new ArrayList<>();
 private final List<String> listingEvents=new ArrayList<>();
 private WebView web;
 private static Field field(Class<?> type,String name)throws Exception{Field f=type.getDeclaredField(name);f.setAccessible(true);return f;}
 @Before public void setup()throws Exception{
  activity=Robolectric.buildActivity(MainActivity.class).get();
  ((ExecutorService)field(MainActivity.class,"io").get(activity)).shutdownNow();
  executor=new QueueExecutor();field(MainActivity.class,"io").set(activity,executor);
  field(MainActivity.class,"ready").set(activity,true);
  field(MainActivity.class,"webReady").set(activity,true);
  field(MainActivity.class,"pendingPage").set(activity,"live");
  web=new WebView(RuntimeEnvironment.getApplication()){
   @Override public void evaluateJavascript(String script,ValueCallback<String> callback){
    if(script.startsWith("window.onNativeEvent(\"tvListingsChanged\","))listingEvents.add(script);
    try{if(script.startsWith("window.onNativeEvent(\"catalog\","))responses.add(new JSONObject(script.substring(script.indexOf(',')+1,script.length()-1)));}catch(JSONException e){throw new AssertionError(e);}
   }
  };
  field(MainActivity.class,"web").set(activity,web);bridge=activity.new Bridge();
  field(LiveTvClient.class,"instance").set(null,null);
 }
 @After public void close()throws Exception{executor.shutdownNow();web.destroy();field(LiveTvClient.class,"instance").set(null,null);}
 private void send(String provider,String lane,String requestId,boolean index,JSONArray channels)throws Exception{
  JSONObject request=new JSONObject().put("provider",provider).put("lane",lane).put("requestId",requestId).put("op","live").put("indexOnly",index).put("limit",index?256:24);
  if(channels!=null)request.put("channelIds",channels);
  bridge.request("catalog",request.toString());
 }
 private void drain(){while(!executor.queue.isEmpty())executor.queue.remove(0).run();Shadows.shadowOf(Looper.getMainLooper()).idle();}
 @Test public void acceptsBothGuideLanesForEverySupportedSource()throws Exception{
  for(String provider:new String[]{"plex","emby","jellyfin",SOURCE,"tuner_bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"}){
   int before=executor.queue.size();send(provider,"live-index-"+provider,"index_"+before,true,null);send(provider,"live-programs-"+provider,"programs_"+before,false,new JSONArray());assertEquals(provider,before+2,executor.queue.size());
  }
 }
 @Test public void newGuideRequestsReachDataAndReturnToJavascript()throws Exception{
  LiveTvClient client=LiveTvClient.get(RuntimeEnvironment.getApplication());
  LiveTvClient.Source source=new LiveTvClient.Source(new JSONObject().put("id",SOURCE).put("type","hdhomerun").put("name","Fixture"));
  LiveTvData.Channel channel=new LiveTvData.Channel(SOURCE,"one","Fixture channel","1","Sport","one","https://example.invalid/one.ts",false);
  source.channels=Collections.singletonList(channel);source.loaded=source.guideLoaded=System.currentTimeMillis();long now=System.currentTimeMillis();
  source.programs=new JSONArray().put(LiveTvData.program(channel.id,"Fixture match","",now-60000,now+3600000));
  ((Map<String,LiveTvClient.Source>)field(LiveTvClient.class,"sources").get(client)).put(SOURCE,source);
  send(SOURCE,"live-index-"+SOURCE,"index_1",true,null);send(SOURCE,"live-programs-"+SOURCE,"programs_1",false,new JSONArray().put(channel.id));drain();
  assertEquals("Both lanes must emit a catalogue response",2,responses.size());
  JSONObject index=responses.get(0),programs=responses.get(1);assertFalse(index.toString(),index.has("error"));assertEquals("index_1",index.getString("requestId"));assertEquals(1,index.getJSONArray("channels").length());assertEquals(0,index.getJSONArray("programs").length());
  assertFalse(programs.toString(),programs.has("error"));assertEquals("programs_1",programs.getString("requestId"));assertEquals("Fixture match",programs.getJSONArray("programs").getJSONObject(0).getString("title"));
 }
 @Test public void aNewIndexOnlyCancelsTheOlderIndexForTheSameSource()throws Exception{
  send("plex","live-index-plex","old_index",true,null);send("plex","live-programs-plex","keep_programmes",false,new JSONArray());send("plex","live-index-plex","new_index",true,null);send("emby","live-index-emby","other_source",true,null);
  drain();Set<String> ids=new HashSet<>();for(JSONObject response:responses)ids.add(response.getString("requestId"));assertEquals(new HashSet<>(Arrays.asList("keep_programmes","new_index","other_source")),ids);
 }
 @Test public void malformedLanesAndRequestIdsCannotBeQueued()throws Exception{
  for(String lane:new String[]{"live-index-unknown","live-programs-src_short","live-index-plex/anything","live-programs-plex-extra"})send("plex",lane,"invalid_lane",true,null);
  send("plex","live-index-plex","bad id",true,null);assertTrue(executor.queue.isEmpty());
 }
 @Test public void broadcastGuideNotificationsAreDebouncedAndStopWithTheObserver()throws Exception{
  Shadows.shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(LiveTvClient.LISTINGS_PERMISSION);
  java.lang.reflect.Method watch=MainActivity.class.getDeclaredMethod("watchTvListings"),stop=MainActivity.class.getDeclaredMethod("stopWatchingTvListings");watch.setAccessible(true);stop.setAccessible(true);watch.invoke(activity);
  android.content.ContentResolver resolver=activity.getContentResolver();
  resolver.notifyChange(android.media.tv.TvContract.Programs.CONTENT_URI,null);
  resolver.notifyChange(android.media.tv.TvContract.Programs.CONTENT_URI,null);
  Shadows.shadowOf(Looper.getMainLooper()).idleFor(800,TimeUnit.MILLISECONDS);
  assertEquals(1,listingEvents.size());assertTrue(listingEvents.get(0).contains("\"channels\":false"));
  resolver.notifyChange(android.media.tv.TvContract.Programs.CONTENT_URI,null);stop.invoke(activity);
  Shadows.shadowOf(Looper.getMainLooper()).idleFor(1000,TimeUnit.MILLISECONDS);assertEquals(1,listingEvents.size());
 }
 private static final class QueueExecutor extends AbstractExecutorService{
  final List<Runnable> queue=new ArrayList<>();boolean closed;
  @Override public void execute(Runnable work){queue.add(work);}
  @Override public void shutdown(){closed=true;}
  @Override public List<Runnable> shutdownNow(){closed=true;queue.clear();return Collections.emptyList();}
  @Override public boolean isShutdown(){return closed;}
  @Override public boolean isTerminated(){return closed;}
  @Override public boolean awaitTermination(long timeout,TimeUnit unit){return closed;}
 }
}
