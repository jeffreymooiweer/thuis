package nl.thuis.launcher;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import java.lang.reflect.*;
import java.util.*;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,qualifiers="nl-rNL")
public class LiveCountryPlaybackTest {
 private LiveTvClient client;private String id="src_aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
 @Before public void setup()throws Exception {Field singleton=LiveTvClient.class.getDeclaredField("instance");singleton.setAccessible(true);singleton.set(null,null);client=LiveTvClient.get(RuntimeEnvironment.getApplication());}
 private void register(LiveTvClient.Source source)throws Exception{Field f=LiveTvClient.class.getDeclaredField("sources");f.setAccessible(true);((Map<String,LiveTvClient.Source>)f.get(client)).put(id,source);}
 @Test public void countryGuideAndPlayerShareTheEntireLineup()throws Exception {
  JSONObject cfg=new JSONObject().put("id",id).put("name","Fixture").put("type","xtream").put("url","https://provider.example").put("user","fixture").put("password","fixture").put("categoryIds",new JSONArray("[\"1\",\"2\"]")).put("categoryNames",new JSONObject("{\"1\":\"NL | GENERAL\",\"2\":\"NL | SPORTS\"}")).put("channelLineup",new JSONObject().put("selected","country:NL"));
  LiveTvClient.Source s=new LiveTvClient.Source(cfg);s.xtream=new XtreamApi(cfg,(url,max)->{if(url.contains("get_short_epg"))return "{\"epg_listings\":[]}";if(url.contains("category_id=1"))return "[{\"stream_id\":1,\"name\":\"NPO 1 HD\"},{\"stream_id\":2,\"name\":\"*** NL GENERAL ***\"}]";return "[{\"stream_id\":3,\"name\":\"ESPN 1 HD\"},{\"stream_id\":4,\"name\":\"NPO 1 FHD\"}]";});register(s);
  JSONObject guide=client.guide(new JSONObject().put("sourceId",id).put("categoryId","country:NL"));assertEquals(2,guide.getInt("total"));assertEquals("country:NL",guide.getString("categoryId"));assertEquals("Netherlands",guide.getString("categoryName"));JSONObject channel=guide.getJSONArray("channels").getJSONObject(0);assertEquals(2,channel.getInt("variantCount"));assertEquals("country:NL",channel.getString("categoryId"));
  LiveTvClient.Playback p=client.playback(id,channel.getString("id"),channel.getString("categoryId"));assertEquals(2,p.channels.size());assertEquals("ESPN 1",p.channels.get(1).title);assertEquals("4",p.channel.tvg);assertEquals("country:NL",p.channel.browseId());
  JSONObject variants=client.variants(new JSONObject().put("op","channelVariants").put("id",id).put("channelId",channel.getString("id")).put("categoryId",channel.getString("categoryId")));assertEquals(2,variants.getJSONArray("variants").length());assertEquals(2,s.channels.size());
 }
 @Test public void mixedM3uCountriesStaySelectableAndCountryPlaybackIsFiltered()throws Exception {
  JSONObject cfg=new JSONObject().put("id",id).put("name","M3U").put("type","iptv").put("channelLineup",new JSONObject().put("selected","country:BE"));LiveTvClient.Source s=new LiveTvClient.Source(cfg);s.rawChannels=LiveTvData.playlist("#EXTM3U\n#EXTINF:-1 tvg-country=\"NL\" group-title=\"General\",NPO 1\nhttps://example.test/1.ts\n#EXTINF:-1 tvg-country=\"BE\" group-title=\"General\",VTM\nhttps://example.test/2.ts",id,"https://example.test/");s.loaded=System.currentTimeMillis();s.guideLoaded=s.loaded;register(s);
  JSONObject browse=client.handle(new JSONObject().put("op","xtreamBrowse").put("id",id));assertEquals(3,browse.getJSONArray("countries").length());JSONObject guide=client.guide(new JSONObject().put("sourceId",id));assertEquals(1,guide.getInt("total"));assertEquals("VTM",guide.getJSONArray("channels").getJSONObject(0).getString("title"));assertEquals("country:BE",guide.getString("categoryId"));
 }
 @Test public void internationalProfileReachesGuidePlayerAndSettings()throws Exception {
  JSONObject cfg=new JSONObject().put("id",id).put("name","Swiss fixture").put("type","xtream").put("url","https://provider.example").put("user","fixture").put("password","fixture")
   .put("categoryIds",new JSONArray("[\"1\",\"2\"]")).put("categoryNames",new JSONObject("{\"1\":\"Suisse | Français\",\"2\":\"Schweiz | Deutsch\"}"))
   .put("channelLineup",new JSONObject().put("selected","country:CH").put("profiles",new JSONObject().put("CH","ch-french")));
  LiveTvClient.Source s=new LiveTvClient.Source(cfg);s.xtream=new XtreamApi(cfg,(url,max)->url.contains("get_short_epg")?"{\"epg_listings\":[]}":url.contains("category_id=1")?"[{\"stream_id\":1,\"name\":\"RTS Un HD\"},{\"stream_id\":2,\"name\":\"RTS Deux HD\"}]":"[{\"stream_id\":3,\"name\":\"SRF 1 HD\"}]");register(s);
  JSONObject guide=client.guide(new JSONObject().put("sourceId",id));assertEquals(3,guide.getInt("total"));JSONObject channel=guide.getJSONArray("channels").getJSONObject(0);assertEquals("RTS Un",channel.getString("title"));
  LiveTvClient.Playback playback=client.playback(id,channel.getString("id"),channel.getString("categoryId"));assertEquals(3,playback.channels.size());assertEquals("country:CH",playback.channel.browseId());assertEquals("SRF 1",playback.channels.get(2).title);
  JSONObject settings=client.handle(new JSONObject().put("op","lineupSettings").put("id",id));JSONArray profiles=settings.getJSONArray("countryProfiles");assertEquals(1,profiles.length());assertEquals("ch-french",profiles.getJSONObject(0).getString("selected"));assertEquals("RTS Un",profiles.getJSONObject(0).getJSONArray("preview").getString(0));assertFalse(settings.toString().contains("password"));
  try{client.handle(new JSONObject().put("op","setLineupSettings").put("id",id).put("profileCountry","CH").put("profile","ca-french"));fail("A foreign profile must be rejected before saving");}catch(java.io.IOException expected){}
  assertEquals("ch-french",s.config.getJSONObject("channelLineup").getJSONObject("profiles").getString("CH"));
 }
 @Test public void channelIndexDoesNotOpenHundredsOfGuideRequests()throws Exception {
  JSONObject cfg=new JSONObject().put("id",id).put("name","Large fixture").put("type","xtream").put("url","https://provider.example").put("user","fixture").put("password","fixture").put("categoryIds",new JSONArray("[\"1\"]")).put("categoryNames",new JSONObject("{\"1\":\"NL | SPORTS\"}")).put("channelLineup",new JSONObject().put("selected","country:NL"));
  java.util.concurrent.atomic.AtomicInteger guides=new java.util.concurrent.atomic.AtomicInteger();JSONArray streams=new JSONArray();for(int i=1;i<=600;i++)streams.put(new JSONObject().put("stream_id",i).put("name","Event "+i));
  LiveTvClient.Source s=new LiveTvClient.Source(cfg);s.xtream=new XtreamApi(cfg,(url,max)->{if(url.contains("get_short_epg")){guides.incrementAndGet();return "{\"epg_listings\":[]}";}return streams.toString();});register(s);
  JSONObject first=client.guide(new JSONObject().put("sourceId",id).put("indexOnly",true).put("limit",256));assertEquals(600,first.getInt("total"));assertEquals(256,first.getJSONArray("channels").length());assertEquals(0,guides.get());assertEquals(256,first.getInt("next"));
  JSONObject next=client.guide(new JSONObject().put("sourceId",id).put("indexOnly",true).put("limit",256).put("offset",256));assertEquals(256,next.getJSONArray("channels").length());assertEquals(0,guides.get());
  JSONArray wanted=new JSONArray().put(next.getJSONArray("channels").getJSONObject(40).getString("id")).put(next.getJSONArray("channels").getJSONObject(41).getString("id"));JSONObject page=client.guide(new JSONObject().put("sourceId",id).put("channelIds",wanted).put("limit",24));assertEquals(2,page.getJSONArray("channels").length());assertEquals(2,guides.get());assertEquals(600,client.playback(id,wanted.getString(0),"country:NL").channels.size());
  JSONArray tooMany=new JSONArray();for(int i=0;i<25;i++)tooMany.put(wanted.getString(0));try{client.guide(new JSONObject().put("sourceId",id).put("channelIds",tooMany));fail("Guide requests must stay bounded");}catch(java.io.IOException expected){}
 }
}
