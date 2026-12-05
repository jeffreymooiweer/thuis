package nl.thuis.launcher;

import android.content.*;
import android.database.*;
import android.media.tv.TvContract;
import android.net.Uri;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowContentResolver;
import java.lang.reflect.Field;
import java.util.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=34)
public class TunerGuideTest {
    private final long now=System.currentTimeMillis();
    private final String source="tuner_aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    private LiveTvData.Channel channel(int id){return new LiveTvData.Channel(source,""+id,"Digital "+id,""+id,"",""+id,"content://android.media.tv/channel/"+id,false);}
    private Map<String,Object> programme(String name,long start,long end){Map<String,Object> p=new HashMap<>();p.put("title",name);p.put("start_time_utc_millis",start);p.put("end_time_utc_millis",end);p.put("short_description","Short summary");p.put("long_description","Full broadcast description");p.put("canonical_genre","NEWS");p.put("episode_title","Evening edition");p.put("episode_display_number","4");return p;}
    private MatrixCursor cursor(String[] columns,Map<String,Object>... rows){MatrixCursor c=new MatrixCursor(columns);for(Map<String,Object> row:rows){Object[] values=new Object[columns.length];for(int i=0;i<columns.length;i++)values[i]=row.get(columns[i]);c.addRow(values);}return c;}
    private TunerGuide.Result read(TunerGuide.Query query)throws Exception{return new TunerGuide(query).read(Arrays.asList(channel(1)),now,now+3600000,2000);}
    @Test public void broadcastMetadataAndTimeWindowArePreserved()throws Exception {
        TunerGuide.Result r=read((uri,cols)->cursor(cols,programme("News",now-60000,now+900000),programme("Later",now+7200000,now+8000000),programme("Invalid",now,now-1)));
        assertEquals("available",r.status());assertEquals(1,r.programs.length());JSONObject p=r.programs.getJSONObject(0);
        assertEquals("Full broadcast description",p.getString("summary"));assertEquals("Evening edition",p.getString("subtitle"));assertEquals("4",p.getString("episode"));assertEquals("NEWS",p.getString("category"));assertEquals(channel(1).id,p.getString("channel"));
    }
    @Test public void missingOemColumnsFallBackToCoreWithoutLosingTheGuide()throws Exception {
        List<String[]> requests=new ArrayList<>();TunerGuide.Result r=read((uri,cols)->{requests.add(cols);if(cols.length>3)throw new IllegalArgumentException("Unknown optional field");return cursor(cols,programme("Broadcast title",now,now+600000));});
        assertEquals(2,requests.size());assertEquals(3,requests.get(1).length);assertEquals("available",r.status());assertEquals("Broadcast title",r.programs.getJSONObject(0).getString("title"));assertEquals(1,r.compatible);
    }
    @Test public void emptyWindowRetriesTheSameChannelAndFiltersLocally()throws Exception {
        List<Uri> calls=new ArrayList<>();TunerGuide.Result r=read((uri,cols)->{calls.add(uri);if(uri.getQueryParameter("start_time")!=null)return cursor(cols);return cursor(cols,programme("Old",now-7200000,now-3600000),programme("Current",now,now+600000));});
        assertEquals(2,calls.size());assertEquals("1",calls.get(1).getQueryParameter("channel"));assertNull(calls.get(1).getQueryParameter("start_time"));assertEquals(1,r.programs.length());assertEquals("Current",r.programs.getJSONObject(0).getString("title"));assertEquals("Full broadcast description",r.programs.getJSONObject(0).getString("summary"));
    }
    @Test public void deniedGuideIsReportedAndNeverRetriedThroughAnotherAuthority()throws Exception {
        int[] calls={0};TunerGuide.Result r=read((uri,cols)->{calls[0]++;throw new SecurityException("OEM private guide");});assertEquals(1,calls[0]);assertEquals("restricted",r.status());assertEquals(TunerGuide.DENIED,r.warning());
    }
    @Test public void noDataAndProviderFailureAreDifferent()throws Exception {
        assertEquals("empty",read((uri,cols)->cursor(cols)).status());assertEquals("error",read((uri,cols)->null).status());
    }
    @Test public void cursorColumnOrderDoesNotMatterAndGoodChannelsSurviveADenial()throws Exception {
        TunerGuide.Result r=new TunerGuide((uri,cols)->{if(uri.getQueryParameter("channel").equals("2"))throw new SecurityException();return cursor(new String[]{"end_time_utc_millis","title","start_time_utc_millis"},programme("One",now,now+600000));}).read(Arrays.asList(channel(1),channel(2)),now,now+3600000,2000);
        assertEquals("partial",r.status());assertEquals(1,r.programs.length());assertEquals("One",r.programs.getJSONObject(0).getString("title"));
    }
    @Test public void cursorWorkAndChannelRequestsAreBounded()throws Exception {
        int[] calls={0};List<LiveTvData.Channel> channels=new ArrayList<>();for(int i=1;i<=100;i++)channels.add(channel(i));
        TunerGuide.Result r=new TunerGuide((uri,cols)->{calls[0]++;MatrixCursor c=cursor(cols);for(int i=0;i<2000;i++){Map<String,Object> p=programme("Programme "+i,now+i*1000,now+(i+1)*1000);Object[] values=new Object[cols.length];for(int k=0;k<cols.length;k++)values[k]=p.get(cols[k]);c.addRow(values);}return c;}).read(channels,now,now+3600000,1100);
        assertEquals(2,calls[0]);assertEquals(1100,r.programs.length());
    }
    @Test public void liveClientIndexDoesNotQueryProgramsAndVisibleIdsUseTheSameGuideReader()throws Exception {
        Context context=RuntimeEnvironment.getApplication();Shadows.shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(LiveTvClient.LISTINGS_PERMISSION);
        List<String> programmeChannels=new ArrayList<>();
        ContentProvider provider=new ContentProvider(){
            @Override public boolean onCreate(){return true;}
            @Override public Cursor query(Uri uri,String[] cols,String sel,String[] args,String sort){assertNull(sel);assertNull(sort);
                if(uri.getPath().equals("/channel")){MatrixCursor c=new MatrixCursor(cols);for(int i=1;i<=60;i++)c.addRow(new Object[]{i,"Digital "+i,""+i});return c;}
                programmeChannels.add(uri.getQueryParameter("channel"));if(cols.length>3)throw new IllegalArgumentException("Unsupported OEM columns");return cursor(cols,programme("Broadcast programme",now,now+3600000));
            }
            @Override public String getType(Uri uri){return null;}
            @Override public Uri insert(Uri uri,ContentValues values){throw new AssertionError("Read-only");}
            @Override public int delete(Uri uri,String s,String[] a){throw new AssertionError("Read-only");}
            @Override public int update(Uri uri,ContentValues v,String s,String[] a){throw new AssertionError("Read-only");}
        };
        ShadowContentResolver.registerProviderInternal(TvContract.AUTHORITY,provider);
        LiveTvClient client=new LiveTvClient(context,null,null,null);Field field=LiveTvClient.class.getDeclaredField("tunerInputs");field.setAccessible(true);((Map<String,String>)field.get(client)).put(source,"sony.example/.DigitalTuner");
        JSONObject index=client.guide(new JSONObject().put("sourceId",source).put("indexOnly",true).put("limit",48));assertEquals(48,index.getJSONArray("channels").length());assertEquals(0,programmeChannels.size());
        String id=channel(32).id;JSONObject guide=client.guide(new JSONObject().put("sourceId",source).put("channelIds",new JSONArray().put(id)));
        assertEquals(Arrays.asList("32","32"),programmeChannels);assertEquals("available",guide.getString("guideStatus"));assertEquals(1,guide.getJSONArray("programs").length());assertEquals(id,guide.getJSONArray("programs").getJSONObject(0).getString("channel"));
        assertEquals("Broadcast programme",client.playerPrograms(source,Arrays.asList(channel(32))).getJSONObject(0).getString("title"));
    }
}
