package nl.thuis.launcher;
import org.json.*;
import org.junit.*;
import java.util.*;
import static org.junit.Assert.*;
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk=34)
public class PlayerChannelListTest {
    private LiveTvData.Channel channel(String source,String title,String country){return new LiveTvData.Channel(source,country+":"+title,title,"1",country+" | SPORTS","","https://fixture.invalid/live",false).metadata("",country,"");}
    @Test public void numberedInternationalFeedsCollapseButPermanentChannelsStayVisible(){
        List<LiveTvData.Channel> channels=new ArrayList<>();for(String brand:Arrays.asList("Viaplay","ESPN","DAZN","beIN Sports","Sky Sports"))for(int i=10;i<45;i++)channels.add(channel("source",brand+" "+i,"NL"));
        for(String title:Arrays.asList("ESPN 1","ESPN 2","Viaplay TV","Viaplay TV+","Sky Sports F1","Eurosport 1"))channels.add(channel("source",title,"NL"));
        List<PlayerChannelList.Row> rows=PlayerChannelList.rows(channels,new JSONObject());assertEquals(11,rows.size());assertEquals(175,rows.stream().filter(r->r.bundle).mapToInt(r->r.channels.size()).sum());assertEquals(11,PlayerChannelList.zap(rows,"").size());
    }
    @Test public void bundlesRespectSourcesCountriesFavouritesAndManualCorrections()throws Exception {
        List<LiveTvData.Channel> channels=new ArrayList<>();for(String source:Arrays.asList("one","two"))for(String country:Arrays.asList("NL","GB"))for(int i=1;i<=10;i++)channels.add(channel(source,"Viaplay Extra "+i,country));
        JSONObject prefs=new JSONObject().put("favorites",new JSONArray().put(channels.get(0).id)).put("sportsChannels",new JSONObject().put(channels.get(1).id,"regular"));
        List<PlayerChannelList.Row> rows=PlayerChannelList.rows(channels,prefs);assertEquals(6,rows.size());assertEquals(4,rows.stream().filter(r->r.bundle).count());assertFalse(rows.get(0).bundle);assertFalse(rows.get(1).bundle);
        assertEquals(40,PlayerChannelList.rows(channels,prefs.put("compactSports",false)).size());
    }
    @Test public void currentFeedRemainsRepresentativeWithoutDiscardingOtherFeeds(){
        List<LiveTvData.Channel> channels=new ArrayList<>();for(int i=1;i<=80;i++)channels.add(channel("source","Viaplay Extra "+i,"NL"));List<PlayerChannelList.Row> rows=PlayerChannelList.rows(channels,new JSONObject());
        assertEquals(1,rows.size());assertEquals(channels.get(50).id,PlayerChannelList.zap(rows,channels.get(50).id).get(0).id);assertEquals(80,rows.get(0).channels.size());
    }
}
