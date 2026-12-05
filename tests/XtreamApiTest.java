package nl.thuis.launcher;
import org.json.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

public final class XtreamApiTest {
    private static int checks;
    private static synchronized void check(boolean ok){checks++;if(!ok)throw new AssertionError("Xtream assertion "+checks);}
    private interface Work {void run() throws Exception;}
    private static void rejects(Work work)throws Exception {boolean rejected=false;try{work.run();}catch(IOException e){rejected=true;check(!e.getMessage().contains("secret"));}check(rejected);}
    private static JSONObject input()throws Exception{return new JSONObject().put("url","https://provider.test/sub/player_api.php/").put("user","a user+name").put("password","secret/p&ss").put("name","My TV");}
    private static String b64(String s){return Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8));}
    public static void main(String[] args)throws Exception {
        check(XtreamApi.category("103","EU | NETHERLANDS GENERAL").getString("countryCode").equals("NL"));
        check(XtreamApi.category("1","UK | Entertainment").getString("countryCode").equals("GB"));
        check(XtreamApi.category("2","USA | Sports").getString("countryCode").equals("US"));
        check(!XtreamApi.category("3","VIP | Sport events").has("countryCode"));
        JSONObject cfg=XtreamApi.configuration(input(),"src_test");
        check(cfg.getString("url").equals("https://provider.test/sub"));
        rejects(()->XtreamApi.configuration(input().put("url","https://provider.test?password=secret"),"x"));
        rejects(()->XtreamApi.configuration(input().put("user",""),"x"));
        rejects(()->XtreamApi.configuration(input().put("password",""),"x"));
        List<String> requests=Collections.synchronizedList(new ArrayList<>());AtomicInteger guides=new AtomicInteger();
        XtreamApi api=new XtreamApi(cfg,(url,max)->{
            requests.add(url);check(url.contains("username=a%20user%2Bname&password=secret%2Fp%26ss"));
            if(url.contains("get_live_categories"))return "[{\"category_id\":103,\"category_name\":\"Netherlands\"},{\"category_id\":104,\"category_name\":\"News\"},{\"category_id\":103},{\"category_id\":\"../bad\"}]";
            if(url.contains("get_live_streams")){check(url.contains("category_id="));return "[{\"stream_id\":873,\"name\":\"NPO 1\",\"num\":1,\"stream_type\":\"live\",\"stream_icon\":\"https://images.test/npo.png\"},{\"stream_id\":874,\"name\":\"NPO 2\",\"num\":2},{\"stream_id\":\"../bad\"},{\"stream_id\":999,\"stream_type\":\"movie\"}]";}
            if(url.contains("get_short_epg")){guides.incrementAndGet();check(max<=1000000);return new JSONObject().put("epg_listings",new JSONArray().put(new JSONObject().put("title",b64("Nieuws & weer")).put("description",b64("A description")).put("start_timestamp",1793347200L).put("stop_timestamp",1793350800L))).toString();}
            return "{\"user_info\":{\"auth\":1,\"status\":\"Active\",\"allowed_output_formats\":[\"ts\",\"m3u8\"]},\"server_info\":{\"timezone\":\"Europe/Amsterdam\"}}";
        });
        JSONArray cats=api.inspect();check(cats.length()==2);check(cfg.optString("format").equals("ts"));
        check(cfg.optString("timezone").equals("Europe/Amsterdam"));
        rejects(()->api.select(new JSONArray(),cats));rejects(()->api.select(new JSONArray().put("missing"),cats));
        JSONArray tooMany=new JSONArray();for(int i=0;i<XtreamApi.MAX_CATEGORIES+1;i++)tooMany.put("103");rejects(()->api.select(tooMany,cats));
        api.select(new JSONArray().put("103").put("103").put("104"),cats);
        check(cfg.getJSONArray("categoryIds").length()==2);
        rejects(()->api.channels("999"));
        List<LiveTvData.Channel> channels=api.channels();check(channels.size()==2);
        check(channels.get(0).stream.equals("https://provider.test/sub/live/a%20user%2Bname/secret%2Fp%26ss/873.ts"));
        check(channels.get(0).group.equals("Netherlands"));
        check(channels.get(0).categoryId.equals("103"));check(requests.stream().noneMatch(s->s.contains("category_id=104")));
        check(!channels.get(0).publicJson().toString().contains("secret"));
        check(channels.get(0).id.equals(api.channels().get(0).id));
        JSONArray programs=api.guide(Collections.singletonList(channels.get(0)),false);
        check(programs.length()==1);check(programs.getJSONObject(0).getString("title").equals("Nieuws & weer"));
        check(programs.getJSONObject(0).getLong("start")==1793347200000L);check(guides.get()==1);
        api.guide(Collections.singletonList(channels.get(0)),false);check(guides.get()==1);
        api.guide(channels,false);check(guides.get()==2);
        api.guide(channels,true);check(guides.get()==4);
        check(requests.stream().noneMatch(s->s.contains("get.php")||s.contains("xmltv.php")));
        check(requests.stream().filter(s->s.contains("get_short_epg")).allMatch(s->s.contains("stream_id=")&&s.contains("limit=50")));
        JSONObject raw=new JSONObject().put("epg_listings",new JSONArray()
            .put(new JSONObject().put("title",b64("Fallback time")).put("start","2026-10-30 10:00:00").put("end","2026-10-30 11:00:00"))
            .put(new JSONObject().put("start","2026-10-30 10:00:00").put("end","2026-10-30 11:00:00"))
            .put(new JSONObject().put("start_timestamp",5).put("stop_timestamp",4)));
        JSONArray fallback=XtreamApi.programs(raw,channels.get(0),"Europe/Amsterdam");check(fallback.length()==1);
        check(fallback.getJSONObject(0).getLong("start")==java.time.Instant.parse("2026-10-30T09:00:00Z").toEpochMilli());
        XtreamApi denied=new XtreamApi(cfg,(url,max)->"{\"user_info\":{\"auth\":0}}");rejects(denied::inspect);
        XtreamApi expired=new XtreamApi(cfg,(url,max)->"{\"user_info\":{\"auth\":1,\"status\":\"Expired\"}}");rejects(expired::inspect);
        JSONObject hlsCfg=XtreamApi.configuration(input(),"src_other");
        XtreamApi hls=new XtreamApi(hlsCfg,(url,max)->url.contains("get_live_categories")?"[{\"category_id\":103,\"category_name\":\"Netherlands\"}]":url.contains("get_live_streams")?"[{\"stream_id\":873}]":"{\"user_info\":{\"auth\":1,\"allowed_output_formats\":[\"m3u8\"]}}");
        hls.inspect();hls.select(new JSONArray().put("103"),cats);check(hls.channels().get(0).stream.endsWith(".m3u8"));
        AtomicInteger failingCalls=new AtomicInteger();XtreamApi failing=new XtreamApi(cfg,(url,max)->{failingCalls.incrementAndGet();throw new IOException("Offline");});
        check(failing.guide(channels,false).length()==0);check(!failing.warning.isEmpty());check(failingCalls.get()>=1&&failingCalls.get()<=2);int attempts=failingCalls.get();
        failing.guide(channels,false);check(failingCalls.get()==attempts);
        for(int batch=0;batch<3;batch++){List<LiveTvData.Channel> many=new ArrayList<>();for(int i=1;i<=40;i++){String id=String.valueOf(1000+batch*40+i);many.add(new LiveTvData.Channel("src_test",id,id,id,"",id,"",false));}api.guide(many,false);}
        check(api.cachedChannels()==XtreamApi.MAX_CACHED_CHANNELS);api.clearGuide();check(api.cachedChannels()==0);
        JSONArray oversized=new JSONArray();for(int i=1;i<=5001;i++)oversized.put(new JSONObject().put("stream_id",i));
        XtreamApi large=new XtreamApi(cfg,(url,max)->oversized.toString());rejects(large::channels);
        System.out.println("Xtream API: "+checks+" assertions passed.");
    }
}
