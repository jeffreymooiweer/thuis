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
public class ProgressiveChannelIndexTest {
    private LiveTvClient client;private final String id="src_aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    private final List<String> requests=new ArrayList<>();private boolean broken;
    @Before public void setup()throws Exception {
        Field singleton=LiveTvClient.class.getDeclaredField("instance");singleton.setAccessible(true);singleton.set(null,null);client=LiveTvClient.get(RuntimeEnvironment.getApplication());
        JSONObject cfg=new JSONObject().put("id",id).put("name","Fixture").put("type","xtream").put("url","https://fixture.invalid").put("user","fixture").put("password","fixture")
            .put("categoryIds",new JSONArray("[\"2\",\"1\",\"3\"]")).put("categoryNames",new JSONObject("{\"1\":\"NL | GENERAL\",\"2\":\"NL | SPORTS\",\"3\":\"NL | EXTRA\"}"))
            .put("channelLineup",new JSONObject().put("selected","country:NL"));
        LiveTvClient.Source source=new LiveTvClient.Source(cfg);source.xtream=new XtreamApi(cfg,(url,max)->{
            if(url.contains("get_short_epg")){requests.add("epg");return "{\"epg_listings\":[]}";}
            String category=url.substring(url.indexOf("category_id=")+12);requests.add(category);
            if(category.equals("2")&&broken)throw new java.io.IOException("Fixture failure");
            JSONArray rows=new JSONArray();if(category.equals("1")){for(int n=1;n<=90;n++)rows.put(new JSONObject().put("stream_id",n).put("name",n==1?"NPO 1 HD":"Public "+n));}
            else if(category.equals("2")){rows.put(new JSONObject().put("stream_id",101).put("name","NPO 1 FHD"));for(int n=102;n<=181;n++)rows.put(new JSONObject().put("stream_id",n).put("name","Viaplay Extra "+n));}
            else rows.put(new JSONObject().put("stream_id",999).put("name","Regional channel"));return rows.toString();
        });Field sources=LiveTvClient.class.getDeclaredField("sources");sources.setAccessible(true);((Map<String,LiveTvClient.Source>)sources.get(client)).put(id,source);
    }
    private JSONObject index(int offset)throws Exception{return client.guide(new JSONObject().put("sourceId",id).put("indexOnly",true).put("incremental",true).put("offset",offset).put("limit",48));}
    @Test public void firstVisibleChannelsDoNotWaitForSportCategoriesOrEpg()throws Exception {
        JSONObject first=index(0);assertEquals(Arrays.asList("1"),requests);assertEquals(48,first.getJSONArray("channels").length());assertFalse(first.getBoolean("totalKnown"));
        String channel=first.getJSONArray("channels").getJSONObject(0).getString("id");
        assertEquals(90,client.playback(id,channel,"country:NL").channels.size());assertEquals(Arrays.asList("1"),requests);
        client.guide(new JSONObject().put("sourceId",id).put("channelIds",new JSONArray().put(channel)));assertEquals(Arrays.asList("1","epg"),requests);
        JSONObject second=index(first.getInt("next"));assertEquals(42,second.getJSONArray("channels").length());assertEquals(Arrays.asList("1","epg"),requests);
        JSONObject third=index(second.getInt("next"));assertEquals(Arrays.asList("1","epg","2"),requests);assertEquals(2,third.getInt("categoriesLoaded"));
    }
    @Test public void incrementalVariantsRemainUniqueAndOrderedAndWarmReopenDoesNotFetch()throws Exception {
        Map<String,JSONObject> rows=new LinkedHashMap<>();JSONArray order=new JSONArray();int next=0;JSONObject data;
        do{data=index(next);for(int i=0;i<data.optJSONArray("channels").length();i++){JSONObject c=data.getJSONArray("channels").getJSONObject(i);rows.put(c.getString("id"),c);}JSONArray removed=data.optJSONArray("removedChannels");if(removed!=null)for(int i=0;i<removed.length();i++)rows.remove(removed.getString(i));if(data.has("channelOrder"))order=data.getJSONArray("channelOrder");next=data.getInt("next");}while(next>=0);
        assertEquals(171,rows.size());assertEquals(171,order.length());assertEquals("NPO 1",rows.get(order.getString(0)).getString("title"));assertEquals(2,rows.get(order.getString(0)).getInt("variantCount"));
        assertEquals(Arrays.asList("1","2","3"),requests);assertTrue(data.getBoolean("totalKnown"));index(0);assertEquals(Arrays.asList("1","2","3"),requests);
    }
    @Test public void playerCanExtendCountryWithoutFetchingEverything()throws Exception {
        JSONObject first=index(0);String channel=first.getJSONArray("channels").getJSONObject(0).getString("id");assertTrue(client.hasMorePlayerChannels(id));
        List<LiveTvData.Channel> more=client.morePlayerChannels(id);assertEquals(Arrays.asList("1","2"),requests);assertEquals(170,more.size());assertTrue(client.hasMorePlayerChannels(id));assertEquals(170,client.playback(id,channel).channels.size());
        client.morePlayerChannels(id);assertFalse(client.hasMorePlayerChannels(id));assertEquals(Arrays.asList("1","2","3"),requests);
    }
    @Test public void failedCategoryPreservesVisibleChannelsAndRefreshRetries()throws Exception {
        broken=true;JSONObject data=index(0);do{data=index(data.getInt("next"));}while(data.getInt("next")>=0);assertEquals(91,data.getInt("total"));assertFalse(data.getString("warning").isEmpty());
        broken=false;data=client.guide(new JSONObject().put("sourceId",id).put("indexOnly",true).put("incremental",true).put("refresh",true));while(data.getInt("next")>=0)data=index(data.getInt("next"));assertEquals(171,data.getInt("total"));assertEquals("",data.getString("warning"));
    }
}
