package nl.thuis.launcher;

import org.json.*;
import java.io.IOException;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;

/** Category-scoped IPTV API. Only public channel/programme data leaves the native layer. */
final class XtreamApi {
    static final int MAX_CATEGORIES=2000, MAX_CACHED_CHANNELS=96;
    interface Transport {
        String get(String url,int maxBytes) throws Exception;
        default String guide(String url,int maxBytes) throws Exception {return get(url,maxBytes);}
        default String channels(String url,int maxBytes,boolean force) throws Exception {return get(url,maxBytes);}
    }
    private static final ExecutorService GUIDE_IO=new ThreadPoolExecutor(3,3,30,TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(96),r->{Thread t=new Thread(r,"thuis-guide");t.setDaemon(true);return t;});
    private final JSONObject config;
    private final Transport transport;
    private final LinkedHashMap<String,Entry> cache=new LinkedHashMap<>(16,.75f,true);
    private static final class Entry {volatile JSONArray programs=new JSONArray();volatile long checked;volatile boolean failed;}
    volatile String warning="";private volatile long guideRetryAfter;
    XtreamApi(JSONObject config,Transport transport){this.config=config;this.transport=transport;}
    private static final class Country {final String code,name,iso3;final Pattern words;Country(String code){Locale locale=new Locale("",code);this.code=code;name=locale.getDisplayCountry(Locale.ENGLISH);iso3=locale.getISO3Country();List<String> labels=new ArrayList<>();labels.add(name);labels.addAll(Arrays.asList(ChannelOrderData.countryAliases(code)));labels.sort((a,b)->Integer.compare(b.length(),a.length()));List<String> quoted=new ArrayList<>();for(String label:labels)quoted.add(Pattern.quote(label));words=Pattern.compile("(?iu)(?<![\\p{L}\\p{N}])(?:"+String.join("|",quoted)+")(?![\\p{L}\\p{N}])");}}
    private static final List<Country> COUNTRIES=new ArrayList<>();
    static {for(String code:Locale.getISOCountries())COUNTRIES.add(new Country(code));COUNTRIES.sort((a,b)->Integer.compare(b.name.length(),a.name.length()));}
    static JSONObject category(String id,String name) throws Exception {
        JSONObject out=new JSONObject().put("id",id).put("name",name);Country found=null;
        // Country labels are provider data, not a standard field. Unknown labels remain searchable.
        int longest=0;for(Country c:COUNTRIES){Matcher m=c.words.matcher(name);while(m.find())if(m.end()-m.start()>longest){longest=m.end()-m.start();found=c;}}
        if(found==null){String[] parts=name.toUpperCase(Locale.ROOT).split("[|:┃│/]");for(String part:parts){String token=part.trim().replaceAll("^[^A-Z]+|[^A-Z]+$","");if(token.equals("UK"))token="GB";for(Country c:COUNTRIES)if(token.equals(c.code)||token.equals(c.iso3)){found=c;break;}if(found!=null)break;}}
        if(found!=null)out.put("countryCode",found.code).put("countryName",found.name);return out;
    }

    static JSONObject configuration(JSONObject input,String id) throws Exception {
        String base=LiveTvData.url(input.optString("url").trim()).replaceAll("/+$","");
        URI uri=new URI(base);
        if(uri.getRawQuery()!=null)throw new IOException("Enter the server URL only, without a playlist or login query.");
        base=base.replaceFirst("/(player_api\\.php|get\\.php|xmltv\\.php)$","");
        String user=input.optString("user").trim(),password=input.optString("password");
        if(user.isEmpty()||password.isEmpty()||user.length()>160||password.length()>500)
            throw new IOException("Enter your provider username and password.");
        String name=LiveTvData.clean(input.optString("name"),80);
        return IptvSettings.update(new JSONObject().put("id",id).put("type","xtream").put("name",name.isEmpty()?"IPTV":name)
            .put("url",base).put("user",user).put("password",password).put("format","ts"),input);
    }
    private static String encode(String s){try{return URLEncoder.encode(s,"UTF-8").replace("+","%20");}catch(Exception e){throw new IllegalStateException(e);}}
    private String route(String action,String extra){return config.optString("url")+"/player_api.php?username="+encode(config.optString("user"))+"&password="+encode(config.optString("password"))+(action.isEmpty()?"":"&action="+action)+extra;}
    private Object request(String action,String extra,int max) throws Exception {
        try{return new JSONTokener(transport.get(route(action,extra),max)).nextValue();}
        catch(JSONException e){throw new IOException("The provider returned an invalid API response.");}
    }
    JSONArray inspect() throws Exception {
        Object raw=request("","",1000000);
        JSONObject info=raw instanceof JSONObject?((JSONObject)raw).optJSONObject("user_info"):null;
        if(info==null||info.optInt("auth")!=1)throw new IOException("Login failed. Check your provider username and password.");
        String status=info.optString("status");
        if(!status.isEmpty()&&!status.equalsIgnoreCase("Active"))throw new IOException("This IPTV account is not active. Check your subscription with the provider.");
        config.put("maxConnections",Math.max(1,Math.min(32,info.optInt("max_connections",1))));
        JSONArray formats=info.optJSONArray("allowed_output_formats");
        if(formats!=null&&formats.length()>0){boolean ts=false,hls=false;for(int i=0;i<formats.length();i++){ts|=formats.optString(i).equals("ts");hls|=formats.optString(i).equals("m3u8");}
            if(!ts&&!hls)throw new IOException("This account does not offer a supported live stream format.");config.put("format",ts?"ts":"hls");}
        JSONObject server=((JSONObject)raw).optJSONObject("server_info");
        if(server!=null)try{config.put("timezone",ZoneId.of(server.optString("timezone")).getId());}catch(Exception ignored){}
        return categories();
    }
    JSONObject connectionInfo() throws Exception {
        Object raw=request("","",1000000);JSONObject info=raw instanceof JSONObject?((JSONObject)raw).optJSONObject("user_info"):null;
        if(info==null||info.optInt("auth")!=1)throw new IOException("Could not check the provider connection limit.");
        return new JSONObject().put("verified",verifiedConnections(info)).put("limit",Math.max(1,Math.min(32,info.optInt("max_connections",1)))).put("active",Math.max(0,info.optInt("active_cons")));
    }
    static boolean verifiedConnections(JSONObject info){return info!=null&&info.optInt("auth")==1&&info.optString("active_cons").matches("[0-9]{1,6}")&&info.optString("max_connections").matches("[0-9]{1,3}")&&info.optInt("max_connections")>0&&(!info.has("status")||info.optString("status").equalsIgnoreCase("Active"));}
    JSONArray categories() throws Exception {
        Object raw=request("get_live_categories","",2000000);
        if(!(raw instanceof JSONArray))throw new IOException("The provider did not return live TV categories.");
        JSONArray rows=(JSONArray)raw,out=new JSONArray();Set<String> seen=new HashSet<>();
        if(rows.length()>2000)throw new IOException("This provider returned too many categories.");
        for(int i=0;i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(row==null)continue;String id=row.optString("category_id");
            if(id.matches("[0-9]{1,18}")&&seen.add(id))out.put(category(id,LiveTvData.clean(row.optString("category_name","Category "+id),120)));}
        if(out.length()==0)throw new IOException("This account has no live TV categories.");return out;
    }
    void select(JSONArray requested,JSONArray allowed) throws Exception {
        if(requested==null||requested.length()==0)throw new IOException("Choose at least one category.");
        if(requested.length()>MAX_CATEGORIES)throw new IOException("Choose up to "+MAX_CATEGORIES+" categories at a time.");
        Map<String,String> available=new HashMap<>();for(int i=0;i<allowed.length();i++){JSONObject c=allowed.getJSONObject(i);available.put(c.getString("id"),c.getString("name"));}
        JSONArray selected=new JSONArray();JSONObject names=new JSONObject();Set<String> seen=new HashSet<>();
        for(int i=0;i<requested.length();i++){String id=requested.optString(i);if(!available.containsKey(id))throw new IOException("A selected category is no longer available. Reopen the category list.");if(seen.add(id)){selected.put(id);names.put(id,available.get(id));}}
        config.put("categoryIds",selected).put("categoryNames",names);
    }
    List<LiveTvData.Channel> channels() throws Exception {
        JSONArray selected=config.optJSONArray("categoryIds");return channels(selected==null?"":selected.optString(0));
    }
    List<LiveTvData.Channel> channels(String category) throws Exception {
        return channels(category,false);
    }
    List<LiveTvData.Channel> channels(String category,boolean force) throws Exception {
        JSONArray categories=config.optJSONArray("categoryIds");JSONObject names=config.optJSONObject("categoryNames");
        if(categories==null||categories.length()==0||categories.length()>MAX_CATEGORIES)throw new IOException("Choose the live TV categories to load.");
        boolean selected=false;for(int i=0;i<categories.length();i++)selected|=categories.optString(i).equals(category);
        if(!selected||!category.matches("[0-9]{1,18}"))throw new IOException("Choose one of your enabled categories.");
        List<LiveTvData.Channel> out=new ArrayList<>();Set<String> seen=new HashSet<>();
            Object raw=new JSONTokener(transport.channels(route("get_live_streams","&category_id="+category),8000000,force)).nextValue();
            if(!(raw instanceof JSONArray))throw new IOException("The provider did not return channels for this category.");
            JSONArray rows=(JSONArray)raw;
            for(int j=0;j<rows.length();j++){JSONObject row=rows.optJSONObject(j);if(row==null)continue;String id=row.optString("stream_id");
                if(!id.matches("[1-9][0-9]{0,17}")||!row.optString("stream_type","live").equals("live")||!seen.add(id))continue;
                if(out.size()>=LiveTvData.MAX_CHANNELS)throw new IOException("This category contains more than 5,000 channels. Choose a smaller category from this provider.");
                String logo="";try{if(!row.optString("stream_icon").isEmpty())logo=LiveTvData.url(new URI(config.getString("url")+"/").resolve(row.getString("stream_icon")).toString());}catch(Exception ignored){}
                String stream=config.getString("url")+"/live/"+encode(config.getString("user"))+"/"+encode(config.getString("password"))+"/"+id+(config.optString("format").equals("hls")?".m3u8":".ts");
                out.add(new LiveTvData.Channel(config.getString("id"),"xtream:"+id,row.optString("name","Channel "+id),row.optString("num",String.valueOf(out.size()+1)),names==null?"":names.optString(category),id,stream,false,logo,category).metadata(row.isNull("epg_channel_id")?"":row.optString("epg_channel_id"),row.optString("country"),row.optString("language")));
            }
        return out;
    }
    private Entry entry(String channel){synchronized(cache){Entry e=cache.get(channel);if(e==null){e=new Entry();cache.put(channel,e);while(cache.size()>MAX_CACHED_CHANNELS)cache.remove(cache.keySet().iterator().next());}return e;}}
    private void loadGuide(LiveTvData.Channel channel,boolean force) {
        Entry e=entry(channel.id);
        synchronized(e){long now=System.currentTimeMillis();if(!force&&now-e.checked<(e.failed?30000:300000))return;
            if(!force&&now<guideRetryAfter){e.failed=true;return;}
            try{Object raw=new JSONTokener(transport.guide(route("get_short_epg","&stream_id="+channel.tvg+"&limit=50"),1000000)).nextValue();
                if(!(raw instanceof JSONObject)||!((JSONObject)raw).has("epg_listings"))throw new IOException("Guide unavailable");
                e.programs=programs((JSONObject)raw,channel,config.optString("timezone","UTC"));e.failed=false;
            }catch(Exception ignored){e.failed=true;guideRetryAfter=System.currentTimeMillis()+300000;}finally{e.checked=System.currentTimeMillis();}
        }
    }
    JSONArray guide(List<LiveTvData.Channel> visible,boolean force) {
        List<Future<?>> jobs=new ArrayList<>();warning="";Set<String> ids=new HashSet<>();
        for(LiveTvData.Channel c:visible){if(ids.size()>=48)break;if(!c.tvg.matches("[1-9][0-9]{0,17}")||!ids.add(c.id))continue;
            try{jobs.add(GUIDE_IO.submit(()->loadGuide(c,force)));}catch(RejectedExecutionException e){warning="Some programme information is temporarily unavailable.";}}
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(15);
        for(Future<?> f:jobs)try{f.get(Math.max(1,deadline-System.nanoTime()),TimeUnit.NANOSECONDS);}catch(Exception e){f.cancel(true);warning="Some programme information is temporarily unavailable.";}
        JSONArray out=new JSONArray();for(LiveTvData.Channel c:visible){Entry e; synchronized(cache){e=cache.get(c.id);}if(e==null)continue;
            // A slow provider must not keep the caller waiting after the page deadline.
            JSONArray programs=e.programs;for(int i=0;i<programs.length();i++)out.put(programs.optJSONObject(i));if(e.failed)warning="Some programme information is temporarily unavailable.";}
        return out;
    }
    void clearGuide(){guideRetryAfter=0;synchronized(cache){cache.clear();}}
    int cachedChannels(){synchronized(cache){return cache.size();}}
    static JSONArray programs(JSONObject raw,LiveTvData.Channel channel,String timezone) throws Exception {
        JSONArray rows=raw.optJSONArray("epg_listings"),out=new JSONArray();Set<Long> starts=new HashSet<>();if(rows==null)return out;
        for(int i=0;i<Math.min(rows.length(),100);i++){JSONObject row=rows.optJSONObject(i);if(row==null)continue;
            long start=timestamp(row,"start_timestamp","start",timezone),end=timestamp(row,row.has("stop_timestamp")?"stop_timestamp":"end_timestamp",row.has("end")?"end":"stop",timezone);
            if(start<=0||end<=start||!starts.add(start))continue;
            JSONObject program=LiveTvData.program(channel.id,decode(row.optString("title")),decode(row.optString("description")),start,end).put("category",LiveTvData.clean(row.optString("category"),100));
            for(String field:new String[]{"backdrop","image","cover","movie_image"}){String art=safeArtwork(row.optString(field));if(!art.isEmpty()){program.put("art",art);break;}}
            String year=row.optString("year");if(year.matches("(?:19|20)[0-9]{2}"))program.put("year",year);
            for(String field:new String[]{"season","episode"})if(row.optInt(field,-1)>=0)program.put(field.equals("season")?"seasonNumber":"episodeNumber",row.optInt(field));
            program.put("subtitle",LiveTvData.clean(decode(row.optString("sub_title")),200));out.put(program);
        }return out;
    }
    private static String safeArtwork(String value){try{return value.isEmpty()?"":LiveTvData.url(value);}catch(Exception e){return "";}}
    private static long timestamp(JSONObject row,String epoch,String text,String timezone){
        long value=row.optLong(epoch);if(value>0&&value<100000000000L)return value*1000;
        try{return LocalDateTime.parse(row.optString(text),DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss",Locale.ROOT)).atZone(ZoneId.of(timezone)).toInstant().toEpochMilli();}catch(Exception e){return 0;}
    }
    private static String decode(String text){if(text.isEmpty())return "";try{
        byte[] raw=Base64.getDecoder().decode(text);String decoded=StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(raw)).toString();
        if(!decoded.matches("(?s).*[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F].*"))return decoded;
    }catch(Exception ignored){}return text;}
}
