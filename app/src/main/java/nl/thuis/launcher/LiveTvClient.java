package nl.thuis.launcher;

import android.content.*;
import android.database.Cursor;
import android.media.tv.*;
import android.net.Uri;
import android.util.Base64;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;

/** Local source registry and bounded guide cache. Secrets stay in the Android keystore. */
final class LiveTvClient {
    private static LiveTvClient instance;
    static synchronized LiveTvClient get(Context context){if(instance==null)instance=new LiveTvClient(context.getApplicationContext());return instance;}
    private final Context context;private final SecretStore secrets;private final Map<String,Source> sources=new LinkedHashMap<>();
    private final LiveTvDiskCache channelCache,logoCache;
    interface Transport {byte[] get(Source source,String url,int max) throws Exception;
        default InputStream guide(Source source,String url)throws Exception{return new ByteArrayInputStream(get(source,url,128*1024*1024));}
    }
    private final Transport transport;
    private static final class TunerChannels {
        final String input; final long generation, loaded; final List<LiveTvData.Channel> list;
        TunerChannels(String input,long generation,List<LiveTvData.Channel> channels){
            this.input=input;this.generation=generation;this.loaded=android.os.SystemClock.elapsedRealtime();
            this.list=Collections.unmodifiableList(channels);
        }
    }
    private final java.util.concurrent.atomic.AtomicLong tunerGeneration=new java.util.concurrent.atomic.AtomicLong();
    private volatile TunerChannels cachedTuner;
    static synchronized void tunerChannelsChanged(){if(instance!=null)instance.invalidateTunerChannels();}
    void invalidateTunerChannels(){tunerGeneration.incrementAndGet();cachedTuner=null;}
    private final TunerGuideLinks tunerLinks;
    private final MediaTekGuide mediaTekGuide;
    private final Map<String,String> tunerInputs=new ConcurrentHashMap<>();
    static final class Source {
        volatile List<LiveTvData.Channel> rawChannels=Collections.emptyList();volatile JSONArray rawPrograms=new JSONArray();
        final JSONObject config;final String id,type,name,cacheScope;volatile List<LiveTvData.Channel> channels=Collections.emptyList();volatile JSONArray programs=new JSONArray();volatile long loaded,guideLoaded,cacheRevision;volatile String warning="",lineupWarning="",categoryId="";XtreamApi xtream;ChannelIndex index;XmlTvGuide xmltv;volatile String guideMethod="";
        final CountryLineupLoader lineupLoader=new CountryLineupLoader();
        Source(JSONObject c){config=c;id=c.optString("id");type=c.optString("type");name=c.optString("name");categoryId=ChannelLineups.settings(c).optString("selected");cacheScope=new JSONArray(Arrays.asList(id,type,c.optString("url"),c.optString("user"),c.optString("password"))).toString();}
    }
    /** One source-local cursor. Each demand fetches at most one provider category. */
    private static final class ChannelIndex {
        final String selection;final List<String> categories;long created=System.currentTimeMillis();final boolean force;int category,cursor;boolean dirty=true;
        final Map<String,String> sent=new LinkedHashMap<>();final Deque<JSONObject> pending=new ArrayDeque<>();
        JSONArray order=new JSONArray(),removed=new JSONArray();
        ChannelIndex(String selection,List<String> categories,boolean force){this.selection=selection;this.categories=categories;this.force=force;}
    }
    static final class Playback {
        final Source source;final LiveTvData.Channel channel;final List<LiveTvData.Channel> channels;final String inputId;
        Playback(Source s,LiveTvData.Channel c,List<LiveTvData.Channel> list,String input){source=s;channel=c;channels=list;inputId=input;}
    }
    private LiveTvClient(Context c){this(c,null,null,null);}
    LiveTvClient(Context c,LiveTvDiskCache channels,LiveTvDiskCache logos,Transport transport){
        mediaTekGuide=new MediaTekGuide(c.getClassLoader());
        context=c;tunerLinks=new TunerGuideLinks(c.getSharedPreferences("tuner-guide-links",Context.MODE_PRIVATE));secrets=new SecretStore(c);this.transport=transport==null?new Transport(){
            public byte[] get(Source source,String url,int max)throws Exception{return fetchNetwork(source,url,max);}
            public InputStream guide(Source source,String url)throws Exception{return openGuide(source,url);}
        }:transport;
        channelCache=channels==null?new LiveTvDiskCache(new File(c.getCacheDir(),"live-tv-v1/channels"),32L*1024*1024,256,3600000,7L*86400000,0,new LiveTvDiskCache.Codec(){
            public byte[] seal(byte[] bytes)throws Exception{return secrets.seal(bytes);}public byte[] open(byte[] bytes)throws Exception{return secrets.open(bytes);}
        }):channels;
        logoCache=logos==null?new LiveTvDiskCache(new File(c.getCacheDir(),"live-tv-v1/logos"),16L*1024*1024,512,7L*86400000,30L*86400000,2L*1024*1024,LiveTvDiskCache.PLAIN):logos;
        try{String saved=secrets.get("live.tv.sources");JSONArray a=new JSONArray(saved.isEmpty()?"[]":saved);for(int i=0;i<Math.min(20,a.length());i++){Source s=new Source(a.getJSONObject(i));sources.put(s.id,s);}}catch(Exception ignored){}
        if(channels==null&&logos==null){List<String> scopes=new ArrayList<>();for(Source s:sources.values())scopes.add(s.cacheScope);channelCache.retainScopes(scopes);logoCache.retainScopes(scopes);}
    }
    static final String LISTINGS_PERMISSION="android.permission.READ_TV_LISTINGS";
    boolean canReadListings(){return context.checkSelfPermission(LISTINGS_PERMISSION)==android.content.pm.PackageManager.PERMISSION_GRANTED;}
    synchronized JSONArray snapshot() throws Exception {JSONArray out=new JSONArray();for(Source s:sources.values())out.put(new JSONObject().put("id",s.id).put("type",s.type).put("name",s.name).put("count",s.channels.size()).put("categoryCount",s.config.optJSONArray("categoryIds")==null?0:s.config.getJSONArray("categoryIds").length()).put("allCategories",s.config.optBoolean("allCategories")).put("configured",true).put("recordingConnections",s.config.optInt("recordingConnections",s.config.optInt("maxConnections",1))));
        tunerInputs.clear();TvInputManager manager=(TvInputManager)context.getSystemService(Context.TV_INPUT_SERVICE);if(manager!=null)for(TvInputInfo info:manager.getTvInputList())if(!info.isPassthroughInput()){
            String id="tuner_"+LiveTvData.hash(info.getId());tunerInputs.put(id,info.getId());out.put(new JSONObject().put("id",id).put("hasSystemGuide",manufacturerGuide(info.getId())!=null).put("type","builtin").put("name",String.valueOf(info.loadLabel(context))).put("needsPermission",!canReadListings()).put("configured",true));}
        return out;
    }
    synchronized Source source(String id) throws IOException {Source s=sources.get(id);if(s==null)throw new IOException("This TV source is no longer connected.");return s;}
    private synchronized void save() throws Exception {JSONArray a=new JSONArray();for(Source s:sources.values())a.put(s.config);secrets.put("live.tv.sources",a.toString());}
    private static final class Draft {
        final Source source,original;final JSONArray categories;final long expires=System.currentTimeMillis()+600000;boolean busy;JSONObject result;
        Draft(Source source,Source original,JSONArray categories){this.source=source;this.original=original;this.categories=categories;}
    }
    private final Map<String,Draft> drafts=new LinkedHashMap<>();
    private XtreamApi xtream(Source s){synchronized(s){if(s.xtream==null)s.xtream=new XtreamApi(s.config,new XtreamApi.Transport(){
        public String get(String url,int max)throws Exception{return new String(fetch(s,url,max),java.nio.charset.StandardCharsets.UTF_8);}
        public String guide(String url,int max)throws Exception{try(InputStream in=transport.guide(s,url);ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>max)throw new IOException("The provider returned an invalid API response.");out.write(b,0,n);}return out.toString("UTF-8");}}
        public String channels(String url,int max,boolean force)throws Exception{
            byte[] data=channelCache.get(s.cacheScope,url,max,force,()->fetch(s,url,max),bytes->{
                JSONArray rows=new JSONArray(new String(bytes,java.nio.charset.StandardCharsets.UTF_8));
                if(rows.length()>LiveTvData.MAX_CHANNELS)throw new IOException("This category contains more than 5,000 channels. Choose a smaller category from this provider.");
            });return new String(data,java.nio.charset.StandardCharsets.UTF_8);
        }
    });return s.xtream;}}
    JSONObject handle(JSONObject q) throws Exception {
        String op=q.optString("op");
        if(Arrays.asList("variantSettings","setVariantSettings","channelVariants","selectVariant","splitVariants","mergeVariants","variantCandidates","resetVariants").contains(op))return variants(q);
        if(op.equals("lineupSettings")||op.equals("setLineupSettings"))return lineupSettings(q);
        if(Arrays.asList("connectionSettings","saveConnectionSettings","refreshEpg").contains(op))return connectionSettings(q);
        if(Arrays.asList("tunerSettings","setTunerFeed","tunerChannels","tunerStations","setTunerStation").contains(op))return tunerSettings(q);
        if(op.equals("add"))return add(q);
        if(op.equals("remove")){remove(q.optString("id"));return new JSONObject().put("sources",snapshot());}
        if(op.equals("xtreamCancel")){synchronized(drafts){drafts.remove(q.optString("sessionId"));}return new JSONObject().put("cancelled",true);}
        if(op.equals("xtreamBrowse")){Source s=source(q.optString("id"));if(!groupingSource(s))throw new IOException("This source has no country list.");if(s.type.equals("iptv"))load(s,false,true);return categoryList(s);}
        if(op.equals("xtreamConnect")||op.equals("xtreamCategories")){
            Source original=null,s;JSONArray categories;
            if(op.equals("xtreamCategories")){original=source(q.optString("id"));if(!original.type.equals("xtream"))throw new IOException("This source does not use the category API.");s=new Source(new JSONObject(original.config.toString()));categories=xtream(s).categories();}
            else{s=new Source(XtreamApi.configuration(q,"src_"+UUID.randomUUID().toString().replace("-","")));categories=xtream(s).inspect();}
            String ticket=UUID.randomUUID().toString();synchronized(drafts){drafts.entrySet().removeIf(e->e.getValue().expires<System.currentTimeMillis());if(drafts.size()>=3)drafts.remove(drafts.keySet().iterator().next());drafts.put(ticket,new Draft(s,original,categories));}
            // Retain incomplete login details only for the short setup session.
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(()->{synchronized(drafts){drafts.remove(ticket);}},600000);
            return new JSONObject().put("sessionId",ticket).put("categories",categories).put("selected",s.config.optJSONArray("categoryIds")==null?new JSONArray():s.config.getJSONArray("categoryIds")).put("allCategories",s.config.optBoolean("allCategories")).put("maxCategories",XtreamApi.MAX_CATEGORIES);
        }
        if(op.equals("xtreamSave")){
            String ticket=q.optString("sessionId");Draft draft;
            synchronized(drafts){draft=drafts.get(ticket);if(draft==null||draft.expires<System.currentTimeMillis())throw new IOException("This setup session expired. Connect again.");if(draft.result!=null)return draft.result;if(draft.busy)throw new IOException("The selected categories are still loading.");draft.busy=true;}
            try{
                JSONArray selected=q.optJSONArray("categories");if(q.optBoolean("allCategories")){selected=new JSONArray();for(int i=0;i<draft.categories.length();i++)selected.put(draft.categories.getJSONObject(i).getString("id"));}
                xtream(draft.source).select(selected,draft.categories);draft.source.config.put("allCategories",q.optBoolean("allCategories"));load(draft.source,true,true);
                synchronized(drafts){if(drafts.get(ticket)!=draft)throw new IOException("This setup session was cancelled.");
                    synchronized(this){Source old=sources.get(draft.source.id);if(old!=draft.original)throw new IOException("This source changed. Reopen its settings.");if(old==null&&sources.size()>=20)throw new IOException("You can connect up to twenty TV sources.");
                        sources.put(draft.source.id,draft.source);try{save();}catch(Exception e){if(old==null)sources.remove(draft.source.id);else sources.put(old.id,old);throw e;}}
                    draft.result=new JSONObject().put("sourceId",draft.source.id).put("sources",snapshot());return draft.result;
                }
            }finally{synchronized(drafts){draft.busy=false;}}
        }
        return new JSONObject().put("sources",snapshot());
    }
    private XmlTvGuide xmltv(Source s)throws Exception {synchronized(s){if(s.xmltv==null)s.xmltv=new XmlTvGuide(new File(context.getCacheDir(),"live-tv-v1/guides"),s.cacheScope+IptvSettings.xmltvUrl(s.config)+IptvSettings.agent(s.config,true),new LiveTvDiskCache.Codec(){public byte[] seal(byte[] b)throws Exception{return secrets.seal(b);}public byte[] open(byte[] b)throws Exception{return secrets.open(b);}});return s.xmltv;}}
    private JSONObject connectionSettings(JSONObject q)throws Exception {
        Source s=source(q.optString("id"));if(!groupingSource(s))throw new IOException("Choose a supported TV source.");
        if(q.optString("op").equals("saveConnectionSettings")){
            Source replacement=new Source(IptvSettings.update(s.config,q));
            synchronized(this){if(sources.get(s.id)!=s)throw new IOException("This source changed. Reopen its settings.");sources.put(s.id,replacement);try{save();}catch(Exception e){sources.put(s.id,s);throw e;}}
            s=replacement;
        }
        if(q.optString("op").equals("refreshEpg")){if(s.xtream!=null)s.xtream.clearGuide();xmltv(s).invalidate();s.guideLoaded=0;s.loaded=0;}
        JSONObject out=IptvSettings.publicSettings(s.config).put("type",s.type).put("guideMethod",s.guideMethod).put("guideUpdated",s.xmltv==null?0:s.xmltv.updated).put("warning",s.warning);
        if(!q.optString("op").equals("connectionSettings"))out.put("sources",snapshot());return out;
    }
    private JSONArray xmltvPrograms(Source s,List<LiveTvData.Channel> visible,boolean refresh)throws Exception {
        String address=IptvSettings.xmltvUrl(s.config);if(address.isEmpty())return new JSONArray();
        // Prefetch metadata for already loaded neighbours, never fetch additional channel lists.
        LinkedHashMap<String,LiveTvData.Channel> candidates=new LinkedHashMap<>();for(LiveTvData.Channel c:visible)candidates.put(c.id,c);for(LiveTvData.Channel c:s.channels)if(candidates.size()<192)candidates.put(c.id,c);
        XmlTvGuide cache=xmltv(s);JSONArray rows=cache.guide(new ArrayList<>(candidates.values()),IptvSettings.refreshMillis(s.config),refresh,()->transport.guide(s,address));s.warning=cache.warning;s.guideMethod="xmltv";return rows;
    }
    private JSONArray sourceCategories(Source s) throws Exception {
        if(s.type.equals("xtream"))return ChannelLineups.categories(s.config);
        Map<String,String> groups=new LinkedHashMap<>();JSONObject prefs=ChannelLineups.settings(s.config);
        for(LiveTvData.Channel c:s.rawChannels)for(String group:c.groups.isEmpty()?Collections.singleton(""):c.groups)groups.putIfAbsent(group,ChannelLineups.country(c,prefs));
        JSONArray out=new JSONArray();for(Map.Entry<String,String> g:groups.entrySet()){String code=ChannelLineups.categoryCountry(g.getKey(),g.getKey(),prefs);if(code.isEmpty()&&(prefs.optJSONObject("countries")==null||!prefs.getJSONObject("countries").has(g.getKey())))code=g.getValue();out.put(new JSONObject().put("id","group:"+LiveTvData.hash(g.getKey())).put("mappingId",g.getKey()).put("name",g.getKey().isEmpty()?"Ungrouped":g.getKey()).put("countryCode",code).put("countryName",ChannelLineups.countryName(code)));}return out;
    }
    private JSONObject categoryList(Source s) throws Exception {JSONArray categories=sourceCategories(s),bundleCategories=categories;if(s.type.equals("iptv")){bundleCategories=new JSONArray();Set<String> seen=new HashSet<>();for(LiveTvData.Channel c:s.rawChannels){String code=ChannelLineups.country(c,ChannelLineups.settings(s.config));if(!code.isEmpty()&&seen.add(code+":"+c.group))bundleCategories.put(new JSONObject().put("countryCode",code));}}JSONArray bundles=ChannelLineups.bundles(bundleCategories);if(s.type.equals("iptv"))bundles.put(new JSONObject().put("id","all").put("name","All countries").put("bundle",true).put("categoryCount",categories.length()));return new JSONObject().put("categories",categories).put("countries",bundles).put("categoryId",s.categoryId);}
    private void rememberLineup(Source s,String id) throws Exception {
        if(id.equals(s.categoryId))return;
        synchronized(this){JSONObject before=ChannelLineups.settings(s.config),prefs=new JSONObject(before.toString());prefs.put("selected",id);s.config.put("channelLineup",prefs);try{if(sources.get(s.id)==s)save();}catch(Exception e){s.config.put("channelLineup",before);throw e;}}
        s.categoryId=id;
    }
    private List<LiveTvData.Channel> loadCategory(Source s,boolean force,String requested) throws Exception {synchronized(s){
        JSONArray ids=s.config.optJSONArray("categoryIds");if(ids==null||ids.length()==0)throw new IOException("Choose your TV categories in source settings.");
        if(force&&s.config.optBoolean("allCategories")){JSONArray categories=xtream(s).categories(),all=new JSONArray();for(int i=0;i<categories.length();i++)all.put(categories.getJSONObject(i).getString("id"));xtream(s).select(all,categories);}
        JSONArray categories=sourceCategories(s);String category=requested.isEmpty()?s.categoryId:requested;
        if(ChannelLineups.categoryIds(categories,category).isEmpty()){if(!requested.isEmpty())throw new IOException("This country or category is no longer enabled. Choose another lineup.");category=ChannelLineups.defaultSelection(categories);}
        if(s.index==null)checkChannelRevision(s);
        if(!force&&s.index!=null&&category.equals(s.index.selection)&&!s.channels.isEmpty())return s.channels;
        if(!force&&category.equals(s.categoryId)&&s.loaded>0&&System.currentTimeMillis()-s.loaded<300000&&!s.rawChannels.isEmpty())return s.channels;
        s.index=null;XtreamApi api=xtream(s);CountryLineupLoader.Result result=s.lineupLoader.load(ChannelLineups.categoryIds(categories,category),force,id->api.channels(id,force));
        rememberLineup(s,category);s.rawChannels=result.channels;s.channels=group(s,result.channels);s.lineupWarning=result.warning();s.loaded=System.currentTimeMillis();return s.channels;
    }}
    private List<LiveTvData.Channel> playlistSelection(Source s,boolean force,String requested) throws Exception {return playlistSelection(s,force,requested,false);}
    private List<LiveTvData.Channel> playlistSelection(Source s,boolean force,String requested,boolean indexOnly) throws Exception {load(s,force,indexOnly);synchronized(s){
        JSONArray categories=sourceCategories(s);String selection=requested.isEmpty()?s.categoryId:requested;
        if(selection.isEmpty())selection="all";
        boolean countryExists=false;for(LiveTvData.Channel c:s.rawChannels)countryExists|=selection.equals(ChannelLineups.COUNTRY+ChannelLineups.country(c,ChannelLineups.settings(s.config)));
        if(!selection.equals("all")&&!countryExists&&ChannelLineups.categoryIds(categories,selection).isEmpty()){if(!requested.isEmpty())throw new IOException("This country or category is no longer available.");selection="all";}
        rememberLineup(s,selection);s.channels=group(s,s.rawChannels);s.programs=ChannelVariants.programs(s.rawPrograms,s.channels);return s.channels;
    }}
    private JSONObject lineupSettings(JSONObject q) throws Exception {
        Source s=source(q.optString("id"));if(!groupingSource(s))throw new IOException("Country lineups are available for IPTV accounts and M3U playlists.");
        if(s.type.equals("iptv"))load(s,false,true);
        JSONObject prefs=new JSONObject(ChannelLineups.settings(s.config).toString());
        if(q.optString("op").equals("setLineupSettings")){
            if(q.has("hideDividers"))prefs.put("hideDividers",q.getBoolean("hideDividers"));
            if(q.has("order")){String order=q.getString("order");if(!Arrays.asList("country","provider").contains(order))throw new IOException("Choose country order or provider order.");prefs.put("order",order);}
            if(q.has("profileCountry"))prefs=CountryChannelOrder.withChoice(prefs,q.getString("profileCountry"),q.optString("profile"));
            if(q.has("category")){String key=q.getString("category"),code=q.optString("country");if(!code.isEmpty()&&!code.equals("none")&&!ChannelLineups.validCountry(code))throw new IOException("Choose a valid country.");boolean found=false;JSONArray cats=sourceCategories(s);for(int i=0;i<cats.length();i++){JSONObject cat=cats.getJSONObject(i);found|=cat.optString("mappingId",cat.optString("id")).equals(key);}if(!found)throw new IOException("This category is no longer available.");JSONObject map=prefs.optJSONObject("countries");if(map==null)map=new JSONObject();if(code.isEmpty())map.remove(key);else map.put(key,code);prefs.put("countries",map);}
            synchronized(this){Object before=s.config.opt("channelLineup");s.config.put("channelLineup",prefs);try{save();}catch(Exception e){s.config.put("channelLineup",before);throw e;}}
            synchronized(s){s.loaded=0;s.index=null;s.channels=group(s,s.rawChannels);s.programs=ChannelVariants.programs(s.rawPrograms,s.channels);}
        }
        JSONArray countries=new JSONArray();List<String> codes=new ArrayList<>(Arrays.asList(Locale.getISOCountries()));codes.sort(Comparator.comparing(ChannelLineups::countryName));for(String code:codes)countries.put(new JSONObject().put("code",code).put("name",ChannelLineups.countryName(code)));
        int hidden=0;for(LiveTvData.Channel c:s.rawChannels)if(ChannelLineups.divider(c))hidden++;
        JSONArray categories=sourceCategories(s);Set<String> profileCountries=new HashSet<>();
        for(int i=0;i<categories.length();i++)profileCountries.add(categories.getJSONObject(i).optString("countryCode"));
        for(LiveTvData.Channel c:s.rawChannels)profileCountries.add(ChannelLineups.country(c,prefs));
        return new JSONObject().put("hideDividers",prefs.optBoolean("hideDividers",true)).put("order",prefs.optString("order","country")).put("hiddenDividers",hidden).put("categories",categories).put("countries",countries).put("mappings",prefs.optJSONObject("countries")==null?new JSONObject():prefs.getJSONObject("countries"))
            .put("countryProfiles",CountryChannelOrder.options(profileCountries,prefs));
    }
    JSONObject add(JSONObject input) throws Exception {
        String type=input.optString("type");if(!Arrays.asList("iptv","hdhomerun","tvheadend").contains(type))throw new IOException("Choose a supported TV source.");
        String name=LiveTvData.clean(input.optString("name"),80),address=LiveTvData.url(input.optString("url")),epg=input.optString("epg").trim();if(!epg.isEmpty())epg=LiveTvData.url(epg);
        if(!type.equals("iptv")){URI u=new URI(address);if(u.getRawQuery()!=null)throw new IOException("Enter the server address without an API or stream query.");address=address.replaceAll("/+$","");}
        String format=input.optString("format","auto");if(!Arrays.asList("auto","hls","ts","dash").contains(format))format="auto";
        String id="src_"+UUID.randomUUID().toString().replace("-","");JSONObject cfg=new JSONObject().put("id",id).put("type",type).put("name",name.isEmpty()?type.equals("iptv")?"IPTV":type.equals("hdhomerun")?"HDHomeRun":"TVHeadend":name).put("url",address).put("epg",epg).put("format",format).put("user",LiveTvData.clean(input.optString("user"),160)).put("password",input.optString("password").substring(0,Math.min(500,input.optString("password").length())));
        synchronized(this){if(sources.size()>=20)throw new IOException("You can connect up to twenty TV sources.");}
        Source s=new Source(IptvSettings.update(cfg,input));load(s,true,true);s.loaded=0;if(s.channels.isEmpty())throw new IOException("The source returned no playable channels. Check the address and access permissions.");
        synchronized(this){sources.put(id,s);try{save();}catch(Exception e){sources.remove(id);throw e;}}
        return new JSONObject().put("sourceId",id).put("sources",snapshot());
    }
    synchronized void remove(String id) throws Exception {Source s=sources.remove(id);if(s==null)return;try{save();}catch(Exception e){sources.put(id,s);throw e;}channelCache.removeScope(s.cacheScope);logoCache.removeScope(s.cacheScope);xmltv(s).remove();}
    private static boolean groupingSource(Source s){return s.type.equals("xtream")||s.type.equals("iptv");}
    private final Map<String,Boolean> decoderSupport=new ConcurrentHashMap<>();
    private boolean supportsVariant(String codec,int height){
        if(codec.isEmpty()&&height==0)return true;String key=codec+":"+height;Boolean cached=decoderSupport.get(key);if(cached!=null)return cached;
        boolean supported=false;try{String mime=codec.equals("hevc")?"video/hevc":"video/avc";
            for(android.media.MediaCodecInfo info:new android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).getCodecInfos())if(!info.isEncoder())for(String type:info.getSupportedTypes())if(type.equalsIgnoreCase(mime)){
                android.media.MediaCodecInfo.VideoCapabilities video=info.getCapabilitiesForType(type).getVideoCapabilities();if(height==0||video!=null&&video.isSizeSupported(height*16/9,height))supported=true;
            }
        }catch(Exception ignored){supported=true;}decoderSupport.put(key,supported);return supported;
    }
    private List<LiveTvData.Channel> group(Source s,List<LiveTvData.Channel> raw){
        if(!groupingSource(s))return raw;
        if(s.type.equals("iptv")&&!s.categoryId.isEmpty()&&!s.categoryId.equals("all")){List<LiveTvData.Channel> selected=new ArrayList<>();for(LiveTvData.Channel c:raw){boolean match=s.categoryId.equals(ChannelLineups.COUNTRY+ChannelLineups.country(c,ChannelLineups.settings(s.config)));for(String g:c.groups)match|=s.categoryId.equals("group:"+LiveTvData.hash(g));if(c.groups.isEmpty())match|=s.categoryId.equals("group:"+LiveTvData.hash(""));if(match)selected.add(c);}raw=selected;}
        return ChannelLineups.organize(raw,s.config,s.categoryId,this::supportsVariant);
    }
    private JSONObject variantSettings(Source s) throws Exception {JSONObject p=ChannelVariants.settings(s.config);return new JSONObject().put("enabled",p.optBoolean("enabled",true)).put("quality",p.optString("quality","auto"));}
    private void storeVariants(Source s,JSONObject settings) throws Exception {
        synchronized(this){Object previous=s.config.opt("channelVariants");s.config.put("channelVariants",settings);try{save();}catch(Exception e){if(previous==null)s.config.remove("channelVariants");else s.config.put("channelVariants",previous);throw e;}}
        synchronized(s){s.channels=group(s,s.rawChannels);s.programs=ChannelVariants.programs(s.rawPrograms,s.channels);if(s.xtream!=null)s.xtream.clearGuide();if(s.index!=null)s.index.dirty=true;}
    }
    private List<LiveTvData.Channel> variantChannels(Source s,String category) throws Exception {if(s.type.equals("xtream"))return loadCategory(s,false,category);return playlistSelection(s,false,category);}
    JSONObject variants(JSONObject q) throws Exception {
        Source s=source(q.optString("id",q.optString("sourceId")));if(!groupingSource(s))throw new IOException("Stream grouping is available for IPTV accounts and M3U playlists.");
        String op=q.optString("op");JSONObject prefs=new JSONObject(ChannelVariants.settings(s.config).toString());
        if(op.equals("variantSettings"))return variantSettings(s);
        if(op.equals("setVariantSettings")){
            if(q.has("enabled"))prefs.put("enabled",q.getBoolean("enabled"));if(q.has("quality")){String quality=q.getString("quality");if(!Arrays.asList("auto","sd","hd","fhd","uhd").contains(quality))throw new IOException("Choose a supported quality preference.");prefs.put("quality",quality);}
            storeVariants(s,prefs);return variantSettings(s).put("sources",snapshot());
        }
        if(op.equals("resetVariants")){prefs.remove("manualGroups");prefs.remove("separate");prefs.remove("preferred");storeVariants(s,prefs);return variantSettings(s).put("sources",snapshot());}
        List<LiveTvData.Channel> channels=variantChannels(s,q.optString("categoryId"));LiveTvData.Channel channel=ChannelVariants.find(channels,q.optString("channelId"));
        if(channel==null)throw new IOException("This channel is no longer available. Refresh the guide.");
        if(op.equals("variantCandidates")){JSONArray out=new JSONArray();String term=q.optString("query").trim().toLowerCase(Locale.ROOT);for(LiveTvData.Channel c:channels)if(!c.id.equals(channel.id)&&c.title.toLowerCase(Locale.ROOT).contains(term)){out.put(c.publicJson());if(out.length()>=60)break;}return new JSONObject().put("channels",out).put("limit",60);}
        if(op.equals("selectVariant")){
            String selected=q.optString("variantId");if(!selected.isEmpty()&&channel.members().stream().noneMatch(c->c.id.equals(selected)))throw new IOException("That stream is no longer available.");
            JSONObject preferred=prefs.optJSONObject("preferred");if(preferred==null)preferred=new JSONObject();if(preferred.length()>=10000&&!preferred.has(channel.id))throw new IOException("Too many saved stream choices. Reset stream choices in source settings.");
            if(selected.isEmpty())preferred.remove(channel.id);else preferred.put(channel.id,selected);prefs.put("preferred",preferred);storeVariants(s,prefs);
            return ChannelVariants.describe(ChannelVariants.find(s.channels,channel.id),prefs,this::supportsVariant);
        }
        if(op.equals("splitVariants")||op.equals("mergeVariants")){
            if(!prefs.optBoolean("enabled",true))throw new IOException("Enable channel grouping in source settings first.");
            Set<String> members=new LinkedHashSet<>();for(LiveTvData.Channel c:channel.members())members.add(c.id);
            LiveTvData.Channel target=null;if(op.equals("mergeVariants")){target=ChannelVariants.find(channels,q.optString("targetId"));if(target==null||target.id.equals(channel.id))throw new IOException("Choose another channel to combine.");for(LiveTvData.Channel c:target.members())members.add(c.id);}
            JSONObject manuals=prefs.optJSONObject("manualGroups");if(manuals==null)manuals=new JSONObject();
            for(String key:ChannelVariants.keys(manuals)){JSONObject m=manuals.optJSONObject(key);if(m==null)continue;Set<String> old=ChannelVariants.strings(m.optJSONArray("members"));old.removeAll(members);if(old.isEmpty())manuals.remove(key);else m.put("members",new JSONArray(old));}
            Set<String> separate=ChannelVariants.strings(prefs.optJSONArray("separate"));
            if(target==null)separate.addAll(members);else{if(manuals.length()>=1000||members.size()>256)throw new IOException("This manual group is too large.");separate.removeAll(members);manuals.put(UUID.randomUUID().toString(),new JSONObject().put("title",channel.title).put("members",new JSONArray(members)));}
            prefs.put("manualGroups",manuals).put("separate",new JSONArray(separate));storeVariants(s,prefs);return new JSONObject().put("saved",true);
        }
        return ChannelVariants.describe(channel,prefs,this::supportsVariant);
    }
    static String auth(Source s,String url){String user=s.config.optString("user");if(s.type.equals("xtream")||user.isEmpty()||!LiveTvData.sameOrigin(s.config.optString("url"),url))return "";return "Basic "+Base64.encodeToString((user+":"+s.config.optString("password")).getBytes(java.nio.charset.StandardCharsets.UTF_8),Base64.NO_WRAP);}
    static HttpURLConnection connect(String address,Map<String,String> headers,Source source) throws IOException {
        String current=LiveTvData.url(address);for(int i=0;i<6;i++){
            HttpURLConnection c=(HttpURLConnection)new URL(current).openConnection();c.setInstanceFollowRedirects(false);boolean scoped=source!=null&&source.type.equals("xtream");c.setConnectTimeout(scoped?5000:10000);c.setReadTimeout(scoped?8000:20000);c.setRequestProperty("User-Agent",source==null?IptvSettings.DEFAULT_AGENT:IptvSettings.agent(source.config,false));
            for(Map.Entry<String,String> e:headers.entrySet())if(!e.getKey().equalsIgnoreCase("Authorization"))c.setRequestProperty(e.getKey(),e.getValue());String auth=source==null?"":auth(source,current);if(!auth.isEmpty())c.setRequestProperty("Authorization",auth);
            int status;try{status=c.getResponseCode();}catch(IOException e){c.disconnect();throw new IOException("The TV source is unreachable.");}
            if(status==301||status==302||status==303||status==307||status==308){String location=c.getHeaderField("Location");c.disconnect();if(location==null)throw new IOException("The TV source returned an invalid redirect.");String next;try{next=LiveTvData.url(new URI(current).resolve(location).toString());}catch(Exception e){throw new IOException("The TV source returned an invalid address.");}if(current.startsWith("https:")&&next.startsWith("http:"))throw new IOException("The source redirects HTTPS to an insecure address.");current=next;continue;}
            if(status<200||status>=300){c.disconnect();throw new IOException(status==401||status==403?"No access to this TV source. Check your credentials and server permissions.":status==503?"The tuner is busy or the channel is unavailable.":"The TV source returned HTTP "+status+".");}return c;
        }throw new IOException("The TV source redirects too many times.");
    }
    private byte[] fetch(Source s,String url,int max) throws Exception {return transport.get(s,url,max);}
    private InputStream openGuide(Source s,String address)throws Exception {
        Map<String,String> headers=new HashMap<>();headers.put("Accept-Encoding","gzip");headers.put("User-Agent",IptvSettings.agent(s.config,true));
        HttpURLConnection c=connect(address,headers,s);c.setReadTimeout(20000);
        try{PushbackInputStream raw=new PushbackInputStream(c.getInputStream(),2);int a=raw.read(),b=raw.read();if(b>=0)raw.unread(b);if(a>=0)raw.unread(a);InputStream decoded=a==31&&b==139?new GZIPInputStream(raw):raw;
            return new FilterInputStream(decoded){public void close()throws IOException{try{super.close();}finally{c.disconnect();}}};
        }catch(Exception e){c.disconnect();throw e;}
    }
    private byte[] fetchNetwork(Source s,String url,int max) throws Exception {HttpURLConnection c=connect(url,Collections.singletonMap("Accept-Encoding","gzip"),s);try{InputStream raw=c.getInputStream();if("gzip".equalsIgnoreCase(c.getContentEncoding())||url.toLowerCase(Locale.ROOT).endsWith(".gz"))raw=new GZIPInputStream(raw);try(InputStream in=raw;ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>max)throw new IOException("This playlist or guide exceeds the size limit.");out.write(b,0,n);}return out.toByteArray();}}finally{c.disconnect();}}
    /** Apply refreshed disk data only at a new list traversal, never halfway through an active cursor. */
    private void checkChannelRevision(Source s){long revision=channelCache.revision(s.cacheScope);if(revision!=s.cacheRevision){s.loaded=0;s.index=null;s.lineupLoader.clear();s.cacheRevision=revision;}}
    private List<LiveTvData.Channel> parseChannels(Source s,byte[] bytes)throws Exception{
        String raw=new String(bytes,java.nio.charset.StandardCharsets.UTF_8),base=s.config.optString("url");
        if(s.type.equals("iptv"))return LiveTvData.playlist(raw,s.id,base);
        if(s.type.equals("hdhomerun"))return LiveTvData.hdhomerun(new JSONArray(raw),s.id);
        JSONObject object=new JSONObject(raw);JSONArray entries=object.optJSONArray("entries");if(entries==null)throw new IOException("The source did not return TV channels.");return LiveTvData.tvheadend(entries,s.id,base);
    }
    private JSONObject json(Source s,String route) throws Exception {return new JSONObject(new String(fetch(s,s.config.optString("url")+route,12000000),"UTF-8"));}
    private void load(Source s,boolean force) throws Exception {load(s,force,false);}
    private void load(Source s,boolean force,boolean skipGuide) throws Exception {synchronized(s){
        if(s.type.equals("xtream")){loadCategory(s,force,"");trimCache(s);return;}
        checkChannelRevision(s);
        if(!force&&System.currentTimeMillis()-s.loaded<300000&&(skipGuide||s.guideLoaded>0))return;String base=s.config.optString("url");
        String route=s.type.equals("iptv")?base:base+(s.type.equals("hdhomerun")?"/lineup.json":"/api/channel/grid?limit=5000");int max=s.type.equals("iptv")?8000000:s.type.equals("hdhomerun")?4000000:12000000;
        byte[] cached=channelCache.get(s.cacheScope,route,max,force,()->fetch(s,route,max),bytes->parseChannels(s,bytes));List<LiveTvData.Channel> channels=parseChannels(s,cached);
        long now=System.currentTimeMillis();JSONArray programs=new JSONArray();s.warning="";
        try{String epg=skipGuide||IptvSettings.mode(s.config).equals("off")?"":s.config.optString("epg");if(!epg.isEmpty())programs=IptvSettings.shift(xmltvPrograms(s,channels,force),s.config);
            else if(!skipGuide&&!IptvSettings.mode(s.config).equals("off")&&s.type.equals("tvheadend")){JSONArray entries=new JSONArray();for(int offset=0;offset<20000;offset+=1000){JSONObject page=json(s,"/api/epg/events/grid?limit=1000&start="+offset+"&sort=start&dir=asc");JSONArray a=page.optJSONArray("entries");if(a==null||a.length()==0)break;boolean beyond=false;for(int i=0;i<a.length();i++){JSONObject row=a.optJSONObject(i);if(row!=null){entries.put(row);if(row.optLong("start")*1000>now+176400000)beyond=true;}}if(beyond||offset+a.length()>=page.optInt("totalCount",a.length()))break;}programs=LiveTvData.tvhPrograms(entries,channels,now-21600000,now+176400000);}
        }catch(Exception e){programs=s.rawPrograms;s.warning="Channels loaded, but the programme guide is temporarily unavailable.";}
        s.rawChannels=Collections.unmodifiableList(channels);s.channels=group(s,channels);s.rawPrograms=programs;s.programs=ChannelVariants.programs(programs,s.channels);s.loaded=now;s.guideLoaded=skipGuide?0:now;trimCache(s);
    }}
    private synchronized void trimCache(Source current){List<Source> cached=new ArrayList<>();for(Source s:sources.values())if(s!=current&&s.loaded>0)cached.add(s);cached.sort((a,b)->Long.compare(b.loaded,a.loaded));for(int i=1;i<cached.size();i++){Source s=cached.get(i);s.programs=new JSONArray();s.rawPrograms=new JSONArray();s.rawChannels=Collections.emptyList();s.channels=Collections.emptyList();s.loaded=0;s.index=null;s.lineupLoader.clear();if(s.xtream!=null)s.xtream.clearGuide();}}
    private String selectedCategory(Source s,String requested)throws Exception {
        JSONArray categories=sourceCategories(s);String selected=requested.isEmpty()?s.categoryId:requested;
        if(ChannelLineups.categoryIds(categories,selected).isEmpty()){
            if(!requested.isEmpty())throw new IOException("This country or category is no longer enabled. Choose another lineup.");
            selected=ChannelLineups.defaultSelection(categories);
        }
        return selected;
    }
    private ChannelIndex beginIndex(Source s,JSONObject q)throws Exception {
        checkChannelRevision(s);
        String selection=selectedCategory(s,q.optString("categoryId"));
        boolean reuse=!q.optBoolean("refresh")&&selection.equals(s.categoryId)&&(s.index!=null?System.currentTimeMillis()-s.index.created<300000:s.loaded>0&&System.currentTimeMillis()-s.loaded<300000);
        List<String> ids=new ArrayList<>(ChannelLineups.categoryIds(sourceCategories(s),selection));
        if(ids.size()>CountryLineupLoader.MAX_CATEGORIES)throw new IOException("Choose a country with fewer than 129 categories.");
        // Primary/general categories first; large event and quality collections can wait for scrolling.
        JSONObject names=s.config.optJSONObject("categoryNames");
        ids.sort(Comparator.comparingInt(id->categoryPriority(names==null?"":names.optString(id))));
        ChannelIndex index=new ChannelIndex(selection,ids,q.optBoolean("refresh"));
        if(reuse){index.category=s.index==null?ids.size():s.index.category;index.created=s.index==null?s.loaded:s.index.created;}
        else{s.rawChannels=Collections.emptyList();s.channels=Collections.emptyList();s.loaded=0;s.lineupWarning="";if(q.optBoolean("refresh"))s.lineupLoader.clear();}
        rememberLineup(s,selection);s.index=index;return index;
    }
    private static int categoryPriority(String name){String n=name.toLowerCase(Locale.ROOT);return n.matches(".*(sport|viaplay|espn|dazn|beins?|event|extra|ppv).*" )?2:n.matches(".*(4k|uhd|hevc|h265|backup).*" )?1:0;}
    private void nextCategory(Source s)throws Exception {
        ChannelIndex index=s.index;if(index==null||index.category>=index.categories.size())return;
        String category=index.categories.get(index.category++);
        try{
            XtreamApi api=xtream(s);CountryLineupLoader.Result result=s.lineupLoader.load(Collections.singletonList(category),index.force,id->api.channels(id,index.force));
            List<LiveTvData.Channel> raw=new ArrayList<>(s.rawChannels);raw.addAll(result.channels);
            if(raw.size()>CountryLineupLoader.MAX_CHANNELS){index.category=index.categories.size();s.lineupWarning="Channel limit reached. Choose fewer categories in source settings.";return;}
            s.rawChannels=ChannelLineups.deduplicate(raw);s.channels=group(s,s.rawChannels);
        }catch(Exception e){s.lineupWarning="Some categories could not be loaded. Refresh to try again; available channels remain usable.";}
        index.dirty=true;if(index.category>=index.categories.size())s.loaded=System.currentTimeMillis();
    }
    private void indexChanges(Source s)throws Exception {
        ChannelIndex i=s.index;if(!i.dirty)return;i.dirty=false;i.pending.clear();i.order=new JSONArray();i.removed=new JSONArray();Set<String> current=new HashSet<>();
        for(LiveTvData.Channel c:s.channels){JSONObject row=c.publicJson();String json=row.toString();current.add(c.id);i.order.put(c.id);if(!json.equals(i.sent.get(c.id)))i.pending.add(row);}
        for(String id:new ArrayList<>(i.sent.keySet()))if(!current.contains(id)){i.removed.put(id);i.sent.remove(id);}
    }
    private JSONObject channelIndex(Source s,JSONObject q)throws Exception {synchronized(s){
        ChannelIndex i=q.optInt("offset")==0?beginIndex(s,q):s.index;
        if(i==null||q.optInt("offset")!=i.cursor)throw new IOException("The channel list changed. Refresh the guide.");
        indexChanges(s);
        if(i.pending.isEmpty()&&i.category<i.categories.size()){nextCategory(s);indexChanges(s);}
        JSONArray channels=new JSONArray();int limit=Math.max(8,Math.min(64,q.optInt("limit",48)));
        while(!i.pending.isEmpty()&&channels.length()<limit){JSONObject row=i.pending.removeFirst();channels.put(row);i.sent.put(row.getString("id"),row.toString());}
        int offset=i.cursor++;boolean more=!i.pending.isEmpty()||i.category<i.categories.size();
        JSONObject out=new JSONObject().put("channels",channels).put("programs",new JSONArray()).put("indexOnly",true).put("incremental",true)
            .put("offset",offset).put("next",more?i.cursor:-1).put("total",s.channels.size()).put("totalKnown",i.category==i.categories.size())
            .put("categoriesLoaded",i.category).put("categoriesTotal",i.categories.size()).put("start",windowStart(q)).put("end",windowStart(q)+10800000)
            .put("sourceName",s.name).put("categoryId",s.categoryId).put("categoryName",ChannelLineups.selectionName(sourceCategories(s),s.categoryId)).put("warning",s.lineupWarning);
        if(i.order.length()>0){out.put("channelOrder",i.order);i.order=new JSONArray();}if(i.removed.length()>0){out.put("removedChannels",i.removed);i.removed=new JSONArray();}
        return out;
    }}
    boolean hasMorePlayerChannels(String sourceId){try{Source s=source(sourceId);synchronized(s){return s.index!=null&&s.index.category<s.index.categories.size();}}catch(Exception e){return false;}}
    List<LiveTvData.Channel> morePlayerChannels(String sourceId)throws Exception {Source s=source(sourceId);synchronized(s){nextCategory(s);return s.channels;}}
    JSONObject guide(JSONObject q) throws Exception {
        String id=q.optString("sourceId");if(id.startsWith("tuner_"))return builtinGuide(id,q);
        Source s=source(id);if(s.type.equals("xtream")&&q.optBoolean("indexOnly")&&q.optBoolean("incremental"))return channelIndex(s,q);List<LiveTvData.Channel> channels;if(s.type.equals("xtream")){channels=loadCategory(s,q.optBoolean("refresh"),q.optString("categoryId"));trimCache(s);}else if(s.type.equals("iptv"))channels=playlistSelection(s,q.optBoolean("refresh"),q.optString("categoryId"),q.optBoolean("indexOnly"));else{load(s,q.optBoolean("refresh"),q.optBoolean("indexOnly"));channels=s.channels;}JSONArray programs=s.programs;
        if((s.type.equals("xtream")||!s.config.optString("epg").isEmpty())&&!q.optBoolean("indexOnly")){JSONObject page=page(channels,new JSONArray(),q);Set<String> ids=new HashSet<>();JSONArray shown=page.getJSONArray("channels");for(int i=0;i<shown.length();i++)ids.add(shown.getJSONObject(i).getString("id"));List<LiveTvData.Channel> visible=new ArrayList<>();for(LiveTvData.Channel c:channels)if(ids.contains(c.id))visible.add(c);
            programs=sourceGuide(s,visible,q.optBoolean("refresh"));}
        JSONObject result=page(channels,q.optBoolean("indexOnly")?new JSONArray():programs,q).put("indexOnly",q.optBoolean("indexOnly")).put("warning",s.warning).put("sourceName",s.name);
        if(groupingSource(s))result.put("categoryId",s.categoryId).put("categoryName",ChannelLineups.selectionName(sourceCategories(s),s.categoryId));return result;
    }
    private JSONArray sourceGuide(Source s,List<LiveTvData.Channel> visible,boolean refresh)throws Exception {
        if(IptvSettings.mode(s.config).equals("off"))return new JSONArray();
        if(s.type.equals("xtream"))return xtreamPrograms(s,visible,refresh);
        if(!s.config.optString("epg").isEmpty()){try{return IptvSettings.shift(xmltvPrograms(s,visible,refresh),s.config);}catch(Exception e){s.warning="The programme guide is unavailable. Check the guide address and source settings.";}}
        return s.programs;
    }
    private JSONArray xtreamPrograms(Source s,List<LiveTvData.Channel> visible,boolean refresh)throws Exception {
        String mode=IptvSettings.mode(s.config);s.warning="";
            JSONArray programs=mode.equals("xmltv")||mode.equals("off")?new JSONArray():xtream(s).guide(visible,refresh);s.guideMethod=mode.equals("off")?"off":"provider";
            boolean fallback=mode.equals("auto")&&(!xtream(s).warning.isEmpty()||programs.length()==0);
            if(mode.equals("xmltv")||fallback)try{programs=IptvSettings.supplement(programs,xmltvPrograms(s,visible,refresh));}catch(Exception e){s.warning="The programme guide is unavailable. Check the guide address and source settings.";}
            else if(!mode.equals("off"))s.warning=xtream(s).warning;
            programs=IptvSettings.shift(programs,s.config);s.programs=programs;s.warning=(s.lineupWarning+" "+s.warning).trim();return programs;
    }
    private static long windowEnd(JSONObject q,long start){return q.optBoolean("homeDay")?java.time.Instant.ofEpochMilli(start).atZone(java.time.ZoneId.systemDefault()).toLocalDate().plusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli():start+10800000;}
    private static long windowStart(JSONObject q){return (System.currentTimeMillis()/1800000)*1800000+Math.max(0,Math.min(48,q.optInt("hours")))*3600000L;}
    private static List<LiveTvData.Channel> requestedChannels(List<LiveTvData.Channel> list,JSONObject q) throws Exception {if(!q.has("channelIds"))return list;JSONArray requested=q.getJSONArray("channelIds");if(requested.length()>24)throw new IOException("Request at most 24 channel guides at a time.");Set<String> ids=new HashSet<>();for(int i=0;i<requested.length();i++)ids.add(requested.getString(i));List<LiveTvData.Channel> out=new ArrayList<>();for(LiveTvData.Channel c:list)if(ids.contains(c.id))out.add(c);return out;}
    private static int guideLimit(JSONObject q){return Math.max(8,Math.min(q.optBoolean("indexOnly")?256:48,q.optInt("limit",8)));}
    private JSONObject page(List<LiveTvData.Channel> list,JSONArray guide,JSONObject q) throws Exception {list=requestedChannels(list,q);if(q.optBoolean("favoritesOnly")){JSONArray ids=q.optJSONArray("favorites");Set<String> selected=new HashSet<>();if(ids!=null)for(int i=0;i<Math.min(ids.length(),500);i++)selected.add(ids.optString(i));List<LiveTvData.Channel> filtered=new ArrayList<>();for(LiveTvData.Channel c:list)if(selected.stream().anyMatch(c::matches))filtered.add(c);list=filtered;}int offset=CatalogData.offset(q),limit=guideLimit(q);long start=windowStart(q),end=windowEnd(q,start);JSONArray channels=new JSONArray(),programs=new JSONArray();Set<String> ids=new HashSet<>();
        for(int i=offset;i<Math.min(list.size(),offset+limit);i++){LiveTvData.Channel c=list.get(i);channels.put(c.publicJson());ids.add(c.id);}
        for(int i=0;i<guide.length();i++){JSONObject p=guide.optJSONObject(i);if(p!=null&&ids.contains(p.optString("channel"))&&p.optLong("end")>start&&p.optLong("start")<end)programs.put(publicProgramme(list.isEmpty()?"":list.get(0).source,p));}
        return new JSONObject().put("channels",channels).put("programs",programs).put("offset",offset).put("total",list.size()).put("next",offset+limit<list.size()?offset+limit:-1).put("start",start).put("end",end);
    }
    private static void validateLogo(byte[] raw)throws IOException{
        if(PlexData.imageMime(raw)==null)throw new IOException("Invalid channel logo.");
        android.graphics.BitmapFactory.Options options=new android.graphics.BitmapFactory.Options();options.inJustDecodeBounds=true;android.graphics.BitmapFactory.decodeByteArray(raw,0,raw.length,options);
        if(options.outWidth<=0||options.outHeight<=0||options.outWidth>2048||options.outHeight>2048)throw new IOException("Invalid channel logo size.");
    }
    PlexClient.Image logo(String sourceId,String channelId){
        if(!sourceId.matches("src_[a-f0-9]{32}")||!channelId.matches("[a-f0-9]{32}"))return null;
        try{Source s=source(sourceId);for(LiveTvData.Channel c:s.channels)if(c.matches(channelId)&&!c.logo.isEmpty()){
            byte[] raw=logoCache.get(s.cacheScope,c.logo,250000,false,()->fetch(s,c.logo,250000),LiveTvClient::validateLogo);
            return new PlexClient.Image(raw,PlexData.imageMime(raw));
        }}catch(Exception ignored){}return null;
    }
    private final Map<String,JSONObject> programmeImages=new ConcurrentHashMap<>();
    JSONObject publicProgramme(String sourceId,JSONObject p)throws Exception {
        JSONObject result=new JSONObject(p.toString());String url=result.optString("art");
        if(!url.isEmpty()&&!url.startsWith("https://thuis.local/")){String key=LiveTvData.hash(sourceId+":"+url);if(programmeImages.size()>2000)programmeImages.clear();programmeImages.put(key,new JSONObject().put("source",sourceId).put("url",url));result.put("art","https://thuis.local/programme-art/"+key);}
        return result;
    }
    PlexClient.Image programmeImage(String key){try{JSONObject p=programmeImages.get(key);if(p==null)return null;String sourceId=p.getString("source"),url=p.getString("url");Source s=sourceId.startsWith("tuner_")?null:source(sourceId);byte[] bytes=logoCache.get(s==null?sourceId:s.cacheScope,"programme:"+url,2000000,false,()->{
            if(s!=null)return fetch(s,url,2000000);
            if(url.startsWith("content://")){try(InputStream in=context.getContentResolver().openInputStream(Uri.parse(url));ByteArrayOutputStream out=new ByteArrayOutputStream()){if(in==null)throw new IOException();byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>2000000)throw new IOException();out.write(b,0,n);}return out.toByteArray();}}
            return fetchNetwork(null,url,2000000);
        },LiveTvClient::validateLogo);return new PlexClient.Image(bytes,PlexData.imageMime(bytes));}catch(Exception e){return null;}}
    /** Only the first two demand pages, never a full country crawl at launcher startup. */
    JSONObject homeGuide(String id,JSONObject config)throws Exception {
        if(!id.startsWith("tuner_")){Source s=source(id);if(s.type.equals("xtream"))synchronized(s){
            // Warm a small channel set without consuming or resetting the guide's scroll cursor.
            if(s.index==null)beginIndex(s,new JSONObject());
            for(int i=0;i<2&&s.channels.size()<24&&s.index.category<s.index.categories.size();i++)nextCategory(s);
        }}
        JSONObject q=new JSONObject().put("sourceId",id).put("limit",48).put("homeDay",true);
        JSONObject index=guide(new JSONObject(q.toString()).put("indexOnly",true));JSONArray all=index.optJSONArray("channels"),ids=new JSONArray();Set<String> hidden=ChannelVariants.strings(config.optJSONArray("hiddenChannels"));
        List<JSONObject> candidates=new ArrayList<>();if(all!=null)for(int i=0;i<all.length();i++){JSONObject c=all.getJSONObject(i);if(!hidden.contains(c.getString("id")))candidates.add(c);}
        Set<String> favourites=ChannelVariants.strings(config.optJSONArray("favorites"));Map<String,Integer> order=new HashMap<>();JSONArray pinned=config.optJSONArray("channelOrder");if(pinned!=null)for(int i=0;i<pinned.length();i++)order.put(pinned.optString(i),i);
        candidates.sort(java.util.Comparator.<JSONObject>comparingInt(c->favourites.contains(c.optString("id"))?0:1).thenComparingInt(c->order.getOrDefault(c.optString("id"),10000)));
        for(JSONObject c:candidates){if(ids.length()==24)break;ids.put(c.getString("id"));}q.put("channelIds",ids);JSONObject feed=guide(q);JSONArray selected=feed.optJSONArray("channels");
        if(!id.startsWith("tuner_")){Source s=source(id);JSONObject prefs=ChannelLineups.settings(s.config);for(int i=0;selected!=null&&i<selected.length();i++){JSONObject c=selected.getJSONObject(i);if(c.optString("country").isEmpty())c.put("country",ChannelLineups.categoryCountry(c.optString("providerCategoryId"),c.optString("group"),prefs));}}
        return feed;
    }
    JSONObject programme(String sourceId,String channelId,String categoryId,long start)throws Exception {
        Playback p=playback(sourceId,channelId,categoryId);JSONArray rows=p.inputId==null?playerPrograms(sourceId,Collections.singletonList(p.channel)):tunerPrograms(sourceId,Collections.singletonList(p.channel),start,start+1);
        for(int i=0;i<rows.length();i++){JSONObject row=rows.getJSONObject(i);if(p.channel.matches(row.optString("channel"))&&row.optLong("start")==start)return new JSONObject(row.toString());}
        throw new IOException("This programme is no longer in the guide. Refresh the guide and try again.");
    }
    LiveConnections.Lease connection(Playback p,boolean recording)throws Exception {
        try(LiveConnections.Foreground ignored=LiveConnections.foreground()){
        int limit=1,active=0;
        if(p.source!=null){limit=Math.max(1,Math.min(8,p.source.config.optInt("recordingConnections",p.source.config.optInt("maxConnections",1))));if(p.source.type.equals("xtream")&&recording){JSONObject info=xtream(p.source).connectionInfo();limit=Math.min(p.source.config.has("recordingConnections")?limit:info.getInt("limit"),info.getInt("limit"));active=info.getInt("active");}}
        else{TvInputManager manager=(TvInputManager)context.getSystemService(Context.TV_INPUT_SERVICE);TvInputInfo info=manager==null?null:manager.getTvInputInfo(p.inputId);if(info!=null)limit=Math.max(1,info.getTunerCount());}
        return LiveConnections.acquire(LiveConnections.account(p),limit,active);
        }
    }
    LiveConnections.Lease backgroundConnection(Playback p,Runnable cancel)throws Exception {
        if(p.source==null||!p.source.type.equals("xtream")||!LiveConnections.idle())return null;
        JSONObject info=xtream(p.source).connectionInfo();
        if(!info.optBoolean("verified")||info.optInt("active",-1)!=0)return null;
        return LiveConnections.background(LiveConnections.account(p),info.getInt("active"),cancel);
    }
    void recordingConnections(String sourceId,int count)throws Exception {if(count<1||count>8)throw new IOException("Choose between one and eight stream connections.");Source s=source(sourceId);s.config.put("recordingConnections",count);save();}
    boolean canRecordTuner(Playback p){if(p.inputId==null)return false;TvInputManager m=(TvInputManager)context.getSystemService(Context.TV_INPUT_SERVICE);TvInputInfo info=m==null?null:m.getTvInputInfo(p.inputId);return info!=null&&info.canRecord();}
    private String input(String id) throws Exception {if(!tunerInputs.containsKey(id))snapshot();String input=tunerInputs.get(id);if(input==null)throw new IOException("This TV tuner is no longer available.");return input;}
    private List<LiveTvData.Channel> builtinChannels(String id) throws Exception {
        String input=input(id);
        long generation=tunerGeneration.get();TunerChannels cached=cachedTuner;
        if(cached!=null && cached.generation==generation && cached.input.equals(input) && canReadListings()
            && android.os.SystemClock.elapsedRealtime()-cached.loaded<30000)return cached.list;
        Uri uri=TvContract.buildChannelsUriForInput(input);
        String[] core={TvContract.Channels._ID,TvContract.Channels.COLUMN_DISPLAY_NAME,TvContract.Channels.COLUMN_DISPLAY_NUMBER};
        String[] dvb={core[0],core[1],core[2],TvContract.Channels.COLUMN_ORIGINAL_NETWORK_ID,
            TvContract.Channels.COLUMN_TRANSPORT_STREAM_ID,TvContract.Channels.COLUMN_SERVICE_ID};
        String[] typed=Arrays.copyOf(dvb,dvb.length+1);
        typed[dvb.length]=TvContract.Channels.COLUMN_TYPE;
        Cursor cursor;
        try { cursor=context.getContentResolver().query(uri,typed,null,null,null); }
        catch (IllegalArgumentException | android.database.sqlite.SQLiteException unsupported) {
            try { cursor=context.getContentResolver().query(uri,dvb,null,null,null); }
            catch (IllegalArgumentException | android.database.sqlite.SQLiteException missingDvb) {
                cursor=context.getContentResolver().query(uri,core,null,null,null);
            }
        }
        List<LiveTvData.Channel> list=new ArrayList<>();
        Set<String> names=new HashSet<>(), repeated=new HashSet<>();
        try (Cursor c=cursor) {
            if(c==null)return list;
            int network=c.getColumnIndex(dvb[3]), transport=c.getColumnIndex(dvb[4]), service=c.getColumnIndex(dvb[5]);
            int type=c.getColumnIndex(TvContract.Channels.COLUMN_TYPE);
            while(list.size()<LiveTvData.MAX_CHANNELS && c.moveToNext()) {
                String row=c.getString(0);
                LiveTvData.Channel channel=new LiveTvData.Channel(id,row,c.getString(1),c.getString(2),"",row,TvContract.buildChannelUri(c.getLong(0)).toString(),false);
                if(type>=0 && !c.isNull(type))channel.tunerType=c.getString(type);
                String name=XmlTvStations.matchName(channel.title);
                if(!names.add(name))repeated.add(name);
                channel.tunerStationKey="row:"+row+":"+channel.title;
                if(network>=0 && transport>=0 && service>=0 && !c.isNull(network) && !c.isNull(transport) && !c.isNull(service)
                    && c.getInt(network)>0 && c.getInt(transport)>0 && c.getInt(service)>0)
                    channel.tunerStationKey="dvb:"+c.getInt(network)+":"+c.getInt(transport)+":"+c.getInt(service);
                list.add(channel);
            }
        }
        for(LiveTvData.Channel channel:list)channel.uniqueTunerName=!repeated.contains(XmlTvStations.matchName(channel.title));
        TunerChannels result=new TunerChannels(input,generation,list);
        if(!list.isEmpty() && canReadListings())cachedTuner=result;
        return result.list;
    }
    private synchronized JSONArray guideFeeds() throws Exception {
        JSONArray available=new JSONArray();
        for(Source s:sources.values())if(!IptvSettings.xmltvUrl(s.config).isEmpty())
            available.put(new JSONObject().put("id",s.id).put("name",s.name));
        return available;
    }
    private TunerGuideLinks.Feed linkedFeed(Source s) throws Exception {
        String address=IptvSettings.xmltvUrl(s.config);
        if(address.isEmpty())throw new IOException("Enter an XMLTV guide address.");
        XmlTvGuide cache=xmltv(s);
        XmlTvGuide.Download download=()->transport.guide(s,address);
        return new TunerGuideLinks.Feed(){
            public XmlTvStations stations() throws Exception {return cache.stations(IptvSettings.refreshMillis(s.config),download);}
            public JSONArray programmes(List<LiveTvData.Channel> stations) throws Exception {
                return IptvSettings.shift(cache.guide(stations,IptvSettings.refreshMillis(s.config),false,download),s.config);
            }
        };
    }
    private JSONObject tunerSettings(JSONObject q) throws Exception {
        String id=q.getString("id"),op=q.getString("op");
        input(id);
        if(op.equals("setTunerFeed")) {
            String feed=q.getString("feed");
            if(!feed.isEmpty() && IptvSettings.xmltvUrl(source(feed).config).isEmpty())throw new IOException("Enter an XMLTV guide address.");
            tunerLinks.select(id,feed);
        }
        JSONObject settings=tunerLinks.settings(id);
        String feed=settings.optString("source");
        if(op.equals("tunerSettings") || op.equals("setTunerFeed")) {
            JSONArray feeds=guideFeeds();
            boolean available=false;
            for(int i=0;i<feeds.length();i++)if(feed.equals(feeds.getJSONObject(i).getString("id")))available=true;
            return new JSONObject().put("feed",available?feed:"").put("feeds",feeds);
        }
        if(!canReadListings())throw new IOException("Allow Thuis to read TV listings to view shared tuner channels and their guide.");
        if(feed.isEmpty() || !feed.equals(q.optString("feed")))throw new IOException("This source changed. Reopen its settings.");
        XmlTvStations index=linkedFeed(source(feed)).stations();
        int offset=Math.max(0,Math.min(16000,q.optInt("offset")));
        String term=XmlTvStations.name(LiveTvData.clean(q.optString("query"),120));
        if(op.equals("tunerStations"))return index.search(term,offset);
        List<LiveTvData.Channel> channels=builtinChannels(id);
        if(op.equals("setTunerStation")) {
            LiveTvData.Channel channel=ChannelVariants.find(channels,q.getString("channel"));
            if(channel==null)throw new IOException("This tuner channel is inaccessible.");
            String station=q.getString("station");
            if(!station.isEmpty() && !index.contains(station))throw new IOException("This source changed. Reopen its settings.");
            tunerLinks.map(id,feed,channel,station);
            return new JSONObject().put("saved",true);
        }
        JSONArray list=new JSONArray(); int found=0;
        for(LiveTvData.Channel channel:channels){
            if(!term.isEmpty() && !XmlTvStations.name(channel.title+" "+channel.number).contains(term))continue;
            if(found++<offset)continue;
            if(list.length()==32)return new JSONObject().put("channels",list).put("next",offset+32);
            list.put(new JSONObject().put("id",channel.id).put("name",channel.title).put("number",channel.number)
                .put("station",TunerGuideLinks.station(settings,channel,index)));
        }
        return new JSONObject().put("channels",list).put("next",-1);
    }
    private TunerGuide.Result tunerSchedule(String id,List<LiveTvData.Channel> visible,long from,long to,int maximum){
        TunerGuide.Result result=new TunerGuide(context.getContentResolver()).read(visible,from,to,maximum);
        String inputId=tunerInputs.get(id);
        if(inputId!=null && inputId.startsWith("com.sony.")){
            try { result.cableWarning=mediaTekGuide.supplement(result.programs,visible,from,to,maximum); }
            catch (JSONException e) { result.failed++; }
        }
        try{
            JSONObject settings=tunerLinks.settings(id);
            String feed=settings.optString("source");
            if(!feed.isEmpty() && !visible.isEmpty()){
                Source s; synchronized(this){s=sources.get(feed);}
                if(s==null)return result;
                TunerGuideLinks.supplement(result.programs,visible,from,to,maximum,settings,linkedFeed(s),s.name);
            }
        }catch(Exception e){result.linkWarning="The linked guide could not be read. Check the guide source.";}
        if(result.programs.length()>0){
            Set<String> covered=new HashSet<>();
            for(int i=0;i<result.programs.length();i++)covered.add(result.programs.optJSONObject(i).optString("channel"));
            result.incomplete=visible.stream().anyMatch(c->!covered.contains(c.id));
        }
        return result;
    }
    private JSONObject builtinGuide(String id,JSONObject q) throws Exception {
        input(id);
        if(!canReadListings())return new JSONObject().put("channels",new JSONArray()).put("programs",new JSONArray()).put("message","Allow Thuis to read TV listings to view shared tuner channels and their guide.").put("needsPermission",true).put("openSystem",true);
        try{
            List<LiveTvData.Channel> list=builtinChannels(id);
            JSONObject out=page(list,new JSONArray(),q).put("indexOnly",q.optBoolean("indexOnly"));
            if(list.isEmpty())return out.put("message","No shared tuner channels were found. Set up channels in the existing TV app; some TVs do not share their listings with other apps.").put("openSystem",true);
            if(q.optBoolean("indexOnly"))return out;
            Set<String> ids=new HashSet<>();JSONArray pageChannels=out.getJSONArray("channels");
            for(int i=0;i<pageChannels.length();i++)ids.add(pageChannels.getJSONObject(i).getString("id"));
            List<LiveTvData.Channel> visible=new ArrayList<>();for(LiveTvData.Channel channel:list)if(ids.contains(channel.id))visible.add(channel);
            TunerGuide.Result result=tunerSchedule(id,visible,out.getLong("start"),out.getLong("end"),2000);
            out=page(list,result.programs,q).put("indexOnly",false).put("guideStatus",result.status());
            if(!visible.isEmpty()&&!result.warning().isEmpty())out.put("warning",result.warning()).put("openSystem",true)
                .put("hasSystemGuide",manufacturerGuide(input(id))!=null).put("retryAfterMs",30000);
            return out;
        }catch(SecurityException e){return new JSONObject().put("channels",new JSONArray()).put("programs",new JSONArray()).put("message","Android restricts the built-in tuner on this TV. You can open the existing TV app here.").put("openSystem",true);}
    }
    Playback playback(String sourceId,String channelId) throws Exception {return playback(sourceId,channelId,"");}
    Playback playback(String sourceId,String channelId,String categoryId) throws Exception {if(sourceId.startsWith("tuner_")){List<LiveTvData.Channel> list=builtinChannels(sourceId);for(LiveTvData.Channel c:list)if(c.id.equals(channelId))return new Playback(null,c,list,input(sourceId));throw new IOException("This tuner channel is inaccessible.");}
        Source s=source(sourceId);List<LiveTvData.Channel> list;if(s.type.equals("xtream"))list=loadCategory(s,false,categoryId);else if(s.type.equals("iptv"))list=playlistSelection(s,false,categoryId);else{if(s.channels.isEmpty())load(s,false,true);list=s.channels;}for(LiveTvData.Channel c:list)if(c.matches(channelId)){if(c.drm)throw new IOException("This channel requires protected playback that this integration does not support.");return new Playback(s,c,list,null);}throw new IOException("This channel is no longer available. Refresh the source.");
    }
    JSONArray channelList(String sourceId) throws Exception {List<LiveTvData.Channel> list;if(sourceId.startsWith("tuner_"))list=builtinChannels(sourceId);else{Source s=source(sourceId);load(s,false);list=s.channels;}JSONArray out=new JSONArray();for(LiveTvData.Channel c:list)out.put(c.publicJson());return out;}
    Map<String,String> nowTitles(String sourceId){Map<String,String> titles=new HashMap<>();try{Source s=source(sourceId);long now=System.currentTimeMillis();JSONArray programs=s.programs;for(int i=0;i<programs.length();i++){JSONObject p=programs.optJSONObject(i);if(p!=null&&p.optLong("start")<=now&&p.optLong("end")>now)titles.put(p.optString("channel"),p.optString("title"));}}catch(Exception ignored){}return titles;}
    JSONObject now(String sourceId,String channelId){try{Source s=source(sourceId);long now=System.currentTimeMillis();for(int i=0;i<s.programs.length();i++){JSONObject p=s.programs.optJSONObject(i);if(p!=null&&p.optString("channel").equals(channelId)&&p.optLong("start")<=now&&p.optLong("end")>now)return p;}}catch(Exception ignored){}return new JSONObject();}
    /** Background-only reads for the native player. Tuner queries are bounded to the visible channels and the playing channel. */
    JSONArray playerPrograms(String sourceId,List<LiveTvData.Channel> visible){
        if(!sourceId.startsWith("tuner_")){try{Source s=source(sourceId);if(s.type.equals("xtream"))return sourceGuide(s,visible,false);load(s,false);return sourceGuide(s,visible,false);}catch(Exception ignored){try{return source(sourceId).programs;}catch(Exception missing){return new JSONArray();}}}
        long now=System.currentTimeMillis();return tunerPrograms(sourceId,visible,now-21600000,now+10800000);
    }
    private JSONArray tunerPrograms(String id,List<LiveTvData.Channel> visible,long from,long to){
        if(!canReadListings())return new JSONArray();
        return tunerSchedule(id,visible,from,to,300).programs;
    }
    android.graphics.Bitmap playerLogo(String sourceId,LiveTvData.Channel channel){
        try{byte[] bytes;
            if(sourceId.startsWith("tuner_")){try(InputStream in=context.getContentResolver().openInputStream(TvContract.buildChannelLogoUri(Long.parseLong(channel.tvg)));ByteArrayOutputStream out=new ByteArrayOutputStream()){
                if(in==null)return null;byte[] buffer=new byte[4096];int n;while((n=in.read(buffer))!=-1){if(out.size()+n>250000)return null;out.write(buffer,0,n);}bytes=out.toByteArray();}}
            else{PlexClient.Image image=logo(sourceId,channel.id);if(image==null)return null;bytes=image.bytes;}
            android.graphics.BitmapFactory.Options o=new android.graphics.BitmapFactory.Options();o.inJustDecodeBounds=true;android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);
            if(o.outWidth<=0||o.outHeight<=0||o.outWidth>2048||o.outHeight>2048)return null;o.inSampleSize=1;while(o.outWidth/o.inSampleSize>384||o.outHeight/o.inSampleSize>256)o.inSampleSize*=2;o.inJustDecodeBounds=false;
            return android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);
        }catch(Exception ignored){return null;}
    }
    private Intent manufacturerGuide(String input) {
        ComponentName service=ComponentName.unflattenFromString(input);
        if(service==null || !service.getPackageName().startsWith("com.sony."))return null;
        String pkg="com.sony.dtv.tvxlauncher.programguide";
        android.content.pm.PackageManager pm=context.getPackageManager();
        Intent guide=pm.getLeanbackLaunchIntentForPackage(pkg);
        return guide!=null?guide:pm.getLaunchIntentForPackage(pkg);
    }
    Intent systemGuide(String id) throws Exception {
        Intent guide=manufacturerGuide(input(id));
        return guide!=null?guide:systemTv(id);
    }
    Intent systemTv(String id) throws Exception {String input=input(id);TvInputManager m=(TvInputManager)context.getSystemService(Context.TV_INPUT_SERVICE);TvInputInfo info=m==null?null:m.getTvInputInfo(input);if(info==null)throw new IOException("The TV tuner is unavailable.");String pkg=info.getServiceInfo().packageName;Intent i=new Intent(Intent.ACTION_VIEW,TvContract.Channels.CONTENT_URI).setPackage(pkg).putExtra(TvInputInfo.EXTRA_INPUT_ID,input);if(i.resolveActivity(context.getPackageManager())!=null)return i;
        i=context.getPackageManager().getLeanbackLaunchIntentForPackage(pkg);if(i!=null)return i;return new Intent(Intent.ACTION_VIEW,TvContract.Channels.CONTENT_URI).putExtra(TvInputInfo.EXTRA_INPUT_ID,input);
    }
}
