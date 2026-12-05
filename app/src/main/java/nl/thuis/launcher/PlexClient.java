package nl.thuis.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;

final class PlexClient {
    interface Events {void send(String type,JSONObject data);}
    static final class Image {final byte[] bytes;final String mime;Image(byte[] b,String m){bytes=b;mime=m;}}
    private static final class Art {final String url,token;final int logoWidth;Art(String u,String t){this(u,t,0);}Art(String u,String t,int w){url=u;token=t;logoWidth=w;}}
    private final Context context;private final SharedPreferences prefs;private final SecretStore secrets;private final Events events;
    private final ScheduledExecutorService poller=Executors.newSingleThreadScheduledExecutor();
    private final Map<String,JSONObject> servers=new ConcurrentHashMap<>(),items=new ConcurrentHashMap<>();
    private final Map<String,Art> artwork=new ConcurrentHashMap<>();
    private final ArtworkFailures logoFailures=new ArtworkFailures();
    private final Map<String,String> catalogFolders=new ConcurrentHashMap<>();
    private final String clientId;private final File images,libraryCache;
    private volatile int pinGeneration=0;private volatile String base="",serverId="",serverName="",serverToken="";private volatile boolean refreshing=false;
    private ScheduledFuture<?> pollTask;
    private final Object pinLock=new Object();
    private volatile int imageWidth=1280;
    private volatile boolean memorySaving=false;
    private final PlexMetadata metadata=new PlexMetadata();private JSONArray libraries=new JSONArray();
    PlexClient(Context c,Events e){
        context=c;events=e;prefs=c.getSharedPreferences("thuis",Context.MODE_PRIVATE);secrets=new SecretStore(c);
        String id=prefs.getString("clientId","");if(id.isEmpty()){id=UUID.randomUUID().toString();prefs.edit().putString("clientId",id).apply();}clientId=id;
        images=new File(c.getCacheDir(),"art");images.mkdirs();libraryCache=new File(c.getCacheDir(),"library.json");
    }
    private static JSONObject obj(String key,Object value){JSONObject j=new JSONObject();try{j.put(key,value);}catch(Exception ignored){}return j;}
    private void error(String message){events.send("error",obj("message",message));}
    synchronized void restore(){
        try{
            JSONObject s=new JSONObject(secrets.get("server").isEmpty()?"{}":secrets.get("server"));
            base=s.optString("base");serverId=s.optString("id");serverName=s.optString("name");serverToken=s.optString("token");
            if(!base.isEmpty()&&PlexData.allowedConnection(base)&&!serverToken.isEmpty()){
                events.send("connected",obj("serverName",serverName));
                if(libraryCache.exists()){
                    try{JSONObject cache=new JSONObject(new String(read(new FileInputStream(libraryCache),4000000),"UTF-8"));
                        if(serverId.equals(cache.optString("serverId")))publish(cache.getJSONObject("recent"),cache.getJSONObject("continuing"),"Je opgeslagen bibliotheek vernieuwen…");
                    }catch(Exception ignored){}
                }
                refresh();
            }else if(!secrets.get("account").isEmpty())listServers();
        }catch(Exception e){error("De opgeslagen Plex-koppeling kon niet worden geopend. Koppel Plex opnieuw.");}
    }
    void cancelPin(){synchronized(pinLock){pinGeneration++;if(pollTask!=null){pollTask.cancel(false);pollTask=null;}}}
    private void expirePin(int generation){synchronized(pinLock){if(generation!=pinGeneration)return;cancelPin();events.send("pinExpired",new JSONObject());}}
    void startPin(){
        final int generation;synchronized(pinLock){cancelPin();generation=pinGeneration;}
        try{
            JSONObject p=json("https://plex.tv/api/v2/pins","POST","",new byte[0]);
            final String id=p.optString("id"),code=p.optString("code");
            if(!id.matches("[0-9]+")||code.isEmpty())throw new IOException("Invalid PIN");
            final long deadline=System.currentTimeMillis()+Math.min(300,Math.max(30,p.optInt("expiresIn",300)))*1000L;
            synchronized(pinLock){
            if(generation!=pinGeneration)return;events.send("pin",obj("code",code));
            pollTask=poller.scheduleWithFixedDelay(()->{
                if(generation!=pinGeneration)return;
                if(System.currentTimeMillis()>deadline){expirePin(generation);return;}
                try{
                    JSONObject status=json("https://plex.tv/api/v2/pins/"+id,"GET","",null);
                    String token=status.optString("authToken","");
                    if(!token.isEmpty()&&!token.equals("null")){
                        synchronized(PlexClient.this){
                            synchronized(pinLock){if(generation!=pinGeneration)return;secrets.put("account",token);cancelPin();}
                            listServers();
                        }
                    }
                }catch(HttpFailure e){if(e.status==404||e.status==410)expirePin(generation);}
                catch(Exception ignored){/* A transient connection loss does not invalidate a PIN. */}
            },3,3,TimeUnit.SECONDS);
            }
        }catch(Exception e){if(generation==pinGeneration)error("Plex is niet bereikbaar. Controleer je internetverbinding en probeer het opnieuw.");}
    }
    synchronized void listServers(){
        try{
            String token=secrets.get("account");if(token.isEmpty()){error("Koppel eerst je Plex-account.");return;}
            JSONArray all=new JSONArray(text("https://plex.tv/api/v2/resources?includeHttps=1&includeRelay=0","GET",token,null));servers.clear();
            for(int i=0;i<all.length();i++){
                JSONObject s=all.optJSONObject(i);if(s==null||!s.optString("provides").contains("server"))continue;
                String id=s.optString("clientIdentifier");if(id.matches("[A-Za-z0-9_-]+")&&!s.optString("accessToken").isEmpty())servers.put(id,s);
            }
            if(servers.size()==1){selectServer(servers.keySet().iterator().next());return;}
            events.send("servers",obj("servers",serverList()));
        }catch(HttpFailure e){error(e.status==401?"Je Plex-sessie is verlopen. Ontkoppel Plex en koppel opnieuw.":"Plex kon je servers niet ophalen. Probeer het opnieuw.");}
        catch(Exception e){error("Je Plex-servers zijn niet bereikbaar. Controleer je verbinding en probeer het opnieuw.");}
    }
    JSONArray serverList(){JSONArray list=new JSONArray();for(Map.Entry<String,JSONObject> entry:servers.entrySet())try{JSONObject s=entry.getValue(),safe=new JSONObject();safe.put("id",entry.getKey());safe.put("name",s.optString("name","Plex"));safe.put("owned",s.optBoolean("owned",false));list.put(safe);}catch(Exception ignored){}return list;}
    synchronized void selectServer(String id){
        JSONObject s=servers.get(id);if(s==null){error("Kies opnieuw een Plex-server.");return;}
        try{
            JSONArray connections=s.optJSONArray("connections");List<JSONObject> ordered=new ArrayList<>();
            if(connections!=null)for(int i=0;i<connections.length();i++){JSONObject c=connections.optJSONObject(i);if(c!=null&&!c.optBoolean("relay",false)&&PlexData.allowedConnection(c.optString("uri")))ordered.add(c);}
            Collections.sort(ordered,(a,b)->Integer.compare(rank(a),rank(b)));
            String selected="",token=s.optString("accessToken");
            for(JSONObject c:ordered){String candidate=c.optString("uri").replaceAll("/+$","");try{JSONObject identity=json(candidate+"/identity","GET",token,null);JSONObject mc=identity.optJSONObject("MediaContainer");if(mc!=null&&id.equals(mc.optString("machineIdentifier"))){selected=candidate;break;}}catch(Exception ignored){}}
            if(selected.isEmpty()){JSONObject e=obj("message","De Plex-server is niet bereikbaar. Zet hem aan en controleer het netwerk.");e.put("servers",serverList());events.send("error",e);return;}
            JSONObject saved=new JSONObject();saved.put("id",id);saved.put("name",s.optString("name","Plex"));saved.put("base",selected);saved.put("token",token);secrets.put("server",saved.toString());
            boolean changed=!serverId.equals(id);base=selected;serverId=id;serverName=s.optString("name","Plex");serverToken=token;
            if(changed){libraryCache.delete();artwork.clear();items.clear();metadata.clear();clearImages();}
            events.send("connected",obj("serverName",serverName));refresh();
        }catch(Exception e){error("Deze Plex-server kon niet worden gekoppeld. Probeer het opnieuw.");}
    }
    private static int rank(JSONObject c){boolean https=c.optString("uri").startsWith("https:");return https?(c.optBoolean("local")?0:1):2;}
    synchronized void refresh(){
        if(refreshing||base.isEmpty()||serverToken.isEmpty())return;refreshing=true;
        try{
            try{JSONArray sections=json(base+"/library/sections","GET",serverToken,null).getJSONObject("MediaContainer").optJSONArray("Directory");JSONArray list=new JSONArray();if(sections!=null)for(int i=0;i<sections.length();i++){JSONObject s=sections.getJSONObject(i);if(Arrays.asList("movie","show").contains(s.optString("type")))list.put(new JSONObject().put("id",s.optString("key")).put("name",s.optString("title","Bibliotheek")).put("type",s.optString("type")));}libraries=list;}catch(Exception ignored){}
            JSONObject recent=null,cont=null;String warning="";
            try{recent=json(base+"/library/recentlyAdded?X-Plex-Container-Start=0&X-Plex-Container-Size=24","GET",serverToken,null);}catch(Exception e){warning="Recent toegevoegde titels konden niet worden vernieuwd.";}
            try{cont=json(base+"/library/onDeck?X-Plex-Container-Start=0&X-Plex-Container-Size=24","GET",serverToken,null);}catch(Exception e){warning=warning.isEmpty()?"Verder kijken kon niet worden vernieuwd.":"De bibliotheek kon niet worden vernieuwd.";}
            JSONObject cache=null;if(libraryCache.exists())try{cache=new JSONObject(new String(read(new FileInputStream(libraryCache),4000000),"UTF-8"));}catch(Exception ignored){}
            if(recent==null&&cont==null){error("Je Plex-server is tijdelijk niet bereikbaar. Je apps blijven beschikbaar.");return;}
            if(recent==null)recent=cache!=null?cache.optJSONObject("recent"):empty();if(cont==null)cont=cache!=null?cache.optJSONObject("continuing"):empty();
            if(recent==null)recent=empty();if(cont==null)cont=empty();
            publish(recent,cont,warning);
            if(metadata.enrich(recent,cont,keys->json(base+"/library/metadata/"+String.join(",",keys),"GET",serverToken,null),System.currentTimeMillis()))publish(recent,cont,warning);
            JSONObject saved=new JSONObject();saved.put("serverId",serverId);saved.put("recent",recent);saved.put("continuing",cont);
            File tmp=new File(context.getCacheDir(),"library.tmp");try(FileOutputStream out=new FileOutputStream(tmp)){out.write(saved.toString().getBytes("UTF-8"));}if(!tmp.renameTo(libraryCache))tmp.delete();
        }catch(Exception e){error("Plex gaf geen bruikbare bibliotheekgegevens terug. Probeer het later opnieuw.");}
        finally{refreshing=false;}
    }
    private static JSONObject empty() throws Exception {return new JSONObject("{\"MediaContainer\":{\"Metadata\":[]}}");}
    synchronized void setImagePolicy(int width,boolean saving){
        boolean changed=memorySaving!=saving;memorySaving=saving;
        width=Math.max(320,Math.min(saving?1280:3840,width));if(imageWidth==width&&!changed)return;imageWidth=width;
        if(saving)pruneImages();
        // Re-publish saved metadata with new rendition URLs; no extra server library query.
        if(!base.isEmpty()&&libraryCache.exists())try{
            JSONObject cache=new JSONObject(new String(read(new FileInputStream(libraryCache),4000000),"UTF-8"));
            if(serverId.equals(cache.optString("serverId")))publish(cache.getJSONObject("recent"),cache.getJSONObject("continuing"),"");
        }catch(Exception ignored){}
    }
    private void publish(JSONObject recent,JSONObject continuing,String warning) throws Exception {
        JSONArray r=PlexData.items(recent,serverId,"recent",this::artUrl,this::cardArtUrl,this::posterArtUrl,this::logoUrl),c=PlexData.items(continuing,serverId,"continue",this::artUrl,this::cardArtUrl,this::posterArtUrl,this::logoUrl);
        for(JSONArray array:new JSONArray[]{r,c})for(int i=0;i<array.length();i++){JSONObject m=array.getJSONObject(i);items.put(m.getString("id"),m);}
        JSONObject data=new JSONObject();data.put("libraries",libraries);data.put("serverName",serverName);data.put("recent",r);data.put("continuing",c);data.put("warning",warning);events.send("library",data);
    }

    synchronized JSONObject catalog(JSONObject q) throws Exception {
        if(base.isEmpty()||serverToken.isEmpty())throw new IOException("Koppel eerst Plex.");
        String op=q.optString("op","browse"),lib=q.optString("libraryId"),id=q.optString("id"),route="";int start=CatalogData.offset(q);
        if(op.equals("live"))return liveCatalog(q);
        if(op.equals("match"))return matchCatalog(q);
        if(op.equals("search")){
            String term=CatalogData.text(q,"query",120);if(term.isEmpty())return CatalogData.page(new JSONArray(),0,0,0);
            JSONObject mc=json(base+"/hubs/search?query="+Uri.encode(term)+"&limit=24&includeGuids=1","GET",serverToken,null).getJSONObject("MediaContainer");
            JSONArray hubs=mc.optJSONArray("Hub"),all=new JSONArray();Set<String> seen=new HashSet<>();
            if(hubs!=null)for(int i=0;i<hubs.length();i++){JSONObject hub=hubs.optJSONObject(i);if(hub==null)continue;JSONArray a=catalogItems(hub);for(int j=0;j<a.length();j++){JSONObject m=a.getJSONObject(j);if(seen.add(m.getString("id")))all.put(m);}}
            return CatalogData.page(all,all.length(),0,all.length()).put("limited",true);
        }
        if(op.equals("detail")||op.equals("children")){
            String key=CatalogData.requiredNumber(id);String itemId=q.optString("itemId");if(!itemId.isEmpty()&&!itemId.equals("plex:"+serverId+":"+key))throw new IOException("Deze titel hoort bij een andere server.");JSONObject known=items.get(serverId+":"+key);
            route=op.equals("detail")?"/library/metadata/"+key:"/library/"+(known!=null&&known.optString("type").equals("collection")?"collections/":"metadata/")+key+"/children";
        }else{
            CatalogData.requiredNumber(lib);boolean found=false;for(int i=0;i<libraries.length();i++)if(lib.equals(libraries.getJSONObject(i).optString("id")))found=true;if(!found)throw new IOException("Bibliotheek niet beschikbaar.");
            String root="/library/sections/"+lib;
            if(op.equals("folders")){route=id.isEmpty()?root+"/folder":catalogFolders.get(id);if(!CatalogData.folderRoute(route,lib))throw new IOException("Deze map is niet meer beschikbaar.");}
            else if(op.equals("genres"))route=root+"/genre";
            else if(op.equals("collections"))route=root+"/collections";
            else if(op.equals("browse"))route=root+"/all";
            else throw new IOException("Onbekende bibliotheekweergave.");
        }
        route+=(route.contains("?")?"&":"?")+(op.equals("children")?"X-Plex-Container-Start="+start+"&X-Plex-Container-Size=48":CatalogData.plexQuery(q))+"&includeGuids=1";
        JSONObject mc=json(base+route,"GET",serverToken,null).getJSONObject("MediaContainer");
        JSONArray out=catalogItems(mc),directories=CatalogData.directories(mc);
        if(directories!=null)for(int i=0;i<Math.min(500,directories.length());i++){
            JSONObject d=directories.optJSONObject(i);if(d==null)continue;String key=d.optString("key");
            if(op.equals("genres")){if(key.length()<160)out.put(new JSONObject().put("id",key).put("title",d.optString("title")).put("type","genre").put("provider","plex").put("libraryId",lib));}
            else if(op.equals("folders")){if(!key.startsWith("/"))key="/library/sections/"+lib+"/"+key;if(!CatalogData.folderRoute(key,lib))continue;String opaque=hash(serverId+":"+key);catalogFolders.put(opaque,key);out.put(new JSONObject().put("id",opaque).put("title",d.optString("title","Map")).put("type","folder").put("provider","plex").put("libraryId",lib));}
        }
        JSONArray raw=mc.optJSONArray("Metadata");int count=(raw==null?0:raw.length())+(mc.optJSONArray("Directory")==null?0:mc.optJSONArray("Directory").length());
        JSONObject page=CatalogData.page(out,mc.optInt("totalSize",mc.optInt("size",count)),start,count);
        if(op.equals("detail")&&raw!=null&&raw.length()>0&&out.length()>0){JSONObject r=raw.getJSONObject(0),item=out.getJSONObject(0);JSONArray cast=new JSONArray(),roles=r.optJSONArray("Role");if(roles!=null)for(int i=0;i<Math.min(16,roles.length());i++){JSONObject a=roles.optJSONObject(i);if(a!=null)cast.put(new JSONObject().put("name",a.optString("tag")).put("role",a.optString("role")));}for(String kind:new String[]{"Director","Writer","Producer"}){JSONArray people=r.optJSONArray(kind);if(people!=null)for(int j=0;j<Math.min(6,people.length());j++){JSONObject person=people.optJSONObject(j);if(person!=null)cast.put(new JSONObject().put("name",person.optString("tag")).put("role",kind.equals("Director")?"Director":kind.equals("Writer")?"Scenario":"Production"));}}item.put("cast",cast);JSONArray tracks=new JSONArray(),med=r.optJSONArray("Media");if(med!=null)for(int i=0;i<Math.min(4,med.length());i++){JSONObject m=med.optJSONObject(i);if(m==null)continue;String line=PlexData.first(m,"videoResolution")+" · "+m.optString("videoCodec")+" · "+m.optString("audioCodec")+" "+m.optInt("audioChannels")+" kanalen";tracks.put(line);}item.put("versions",tracks);}
        return page;
    }
    private JSONArray catalogItems(JSONObject mc) throws Exception {
        JSONArray a=PlexData.items(new JSONObject().put("MediaContainer",mc),serverId,"catalog",this::artUrl,this::cardArtUrl,this::posterArtUrl,this::logoUrl);
        for(int i=0;i<a.length();i++){JSONObject m=a.getJSONObject(i);String nativeKey=m.getString("id");m.put("provider","plex").put("nativeId",nativeKey).put("id","plex:"+nativeKey);items.put(nativeKey,m);}return a;
    }
    private JSONObject matchCatalog(JSONObject q)throws Exception {
        JSONObject target=MediaIdentity.target(q);JSONArray selected=q.optJSONArray("libraryIds"),out=new JSONArray();Set<String> seen=new HashSet<>();
        String tmdb=target.getJSONObject("externalIds").getString("tmdb");
        JSONObject raw=json(base+"/library/all?guid="+Uri.encode("tmdb://"+tmdb)+"&type="+(target.getString("type").equals("movie")?1:2)+"&includeGuids=1&X-Plex-Container-Size=48","GET",serverToken,null);
        JSONArray direct=catalogItems(raw.getJSONObject("MediaContainer"));
        for(int i=0;i<direct.length();i++){JSONObject m=direct.getJSONObject(i);if(MediaIdentity.matches(m,target)&&MediaIdentity.selected(m,selected)&&seen.add(m.getString("id")))out.put(m);}
        if(out.length()==0)for(String field:new String[]{"title","originalTitle"}) {
            String term=target.optString(field);if(term.isEmpty()||(field.equals("originalTitle")&&term.equals(target.optString("title"))))continue;
            JSONArray list=catalog(new JSONObject().put("op","search").put("query",term)).getJSONArray("items");
            for(int i=0;i<list.length();i++){JSONObject m=list.getJSONObject(i);if(MediaIdentity.matches(m,target)&&MediaIdentity.selected(m,selected)&&seen.add(m.getString("id")))out.put(m);}
            if(out.length()>0)break;
        }
        // No title-only guesses: older agents and bounded searches may not expose a matching ID.
        return new JSONObject().put("items",out).put("checked",true).put("complete",false);
    }
    private JSONObject liveCatalog(JSONObject q) throws Exception {
        String provider=CatalogData.epgProvider(json(base+"/media/providers","GET",serverToken,null));
        JSONObject out=new JSONObject().put("channels",new JSONArray()).put("programs",new JSONArray());if(provider.isEmpty())return out.put("message","This Plex server has no Live TV & DVR source.");
        JSONArray raw=json(base+provider+"/lineups/dvr/channels","GET",serverToken,null).getJSONObject("MediaContainer").optJSONArray("Channel");if(raw==null)return out;
        if(q.has("channelIds")){JSONArray requested=q.getJSONArray("channelIds");if(requested.length()>24)throw new java.io.IOException("Too many channel guides requested.");Set<String> ids=new HashSet<>();for(int i=0;i<requested.length();i++)ids.add(requested.getString(i));JSONArray filtered=new JSONArray();for(int i=0;i<raw.length();i++){JSONObject c=raw.getJSONObject(i);if(ids.contains(c.optString("id",c.optString("gridKey"))))filtered.put(c);}raw=filtered;}
        int offset=CatalogData.offset(q),last=Math.min(raw.length(),offset+(q.optBoolean("indexOnly")?256:24));JSONArray channels=new JSONArray(),programs=new JSONArray();
        long start=(System.currentTimeMillis()/1800000)*1800000+Math.max(0,Math.min(48,q.optInt("hours",0)))*3600000L,end=start+10800000L;
        String date=java.time.Instant.ofEpochMilli(start).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString();
        String endDate=java.time.Instant.ofEpochMilli(end-1).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString();
        int failed=0;
        for(int i=offset;i<last;i++){JSONObject c=raw.getJSONObject(i);String key=c.optString("gridKey");if(key.isEmpty()||key.length()>500)continue;JSONArray entries;
            try{entries=q.optBoolean("indexOnly")?new JSONArray():CatalogData.plexPrograms(json(base+provider+"/grid?channelGridKey="+Uri.encode(key)+"&date="+date,"GET",serverToken,null),start,end);
                if(!q.optBoolean("indexOnly")&&!date.equals(endDate)){JSONArray following=CatalogData.plexPrograms(json(base+provider+"/grid?channelGridKey="+Uri.encode(key)+"&date="+endDate,"GET",serverToken,null),start,end);Set<String> seen=new HashSet<>();for(int j=0;j<entries.length();j++)seen.add(entries.getJSONObject(j).optString("id"));for(int j=0;j<following.length();j++){JSONObject entry=following.getJSONObject(j);if(seen.add(entry.optString("id")))entries.put(entry);}}
            }catch(Exception e){entries=new JSONArray();failed++;}
            channels.put(new JSONObject().put("id",c.optString("id",key)).put("number",c.optString("vcn")).put("title",c.optString("title",c.optString("callSign","Zender"))));
            for(int j=0;j<entries.length();j++){JSONObject entry=entries.getJSONObject(j);entry.put("channel",c.optString("id",key)).put("id",c.optString("id",key)+":"+entry.optString("id"));programs.put(entry);}
        }
        return out.put("channels",channels).put("programs",programs).put("total",raw.length()).put("offset",offset).put("next",last<raw.length()?last:-1).put("start",start).put("end",end).put("warning",failed>0?"Guide information is unavailable for some channels.":"");
    }
    private String artUrl(String path){return artUrl(path,imageWidth);}
    private String logoUrl(String path){
        if(!path.matches("/library/metadata/[0-9]{1,20}/clearLogo"))return "";
        try{
            int width=ImagePolicy.logoWidth(imageWidth);
            // Daily identity allows a changed server logo to replace a cached one.
            String id=hash(serverId+":"+path+":logo-v1:"+width+":"+(System.currentTimeMillis()/86400000));
            artwork.put(id,new Art(base+path,serverToken,width));return "https://thuis.local/plex-art/"+id;
        }catch(Exception e){return "";}
    }
    private String cardArtUrl(String path){return artUrl(path,ImagePolicy.cardWidth(imageWidth));}
    private String posterArtUrl(String path){int width=Math.min(640,ImagePolicy.cardWidth(imageWidth));return artUrl(path,width,width*3/2);}
    private String artUrl(String path,int width){return artUrl(path,width,(width*9+15)/16);}
    private String artUrl(String path,int width,int height){
        if(!PlexData.allowedArt(path))return "";
        try{String id=hash(serverId+":"+path+":"+width+"x"+height);String url=base+"/photo/:/transcode?width="+width+"&height="+height+"&minSize=1&upscale=0&url="+Uri.encode(path);artwork.put(id,new Art(url,serverToken));return "https://thuis.local/plex-art/"+id;}catch(Exception e){return "";}
    }
    Image image(String id){
        if(!id.matches("[a-f0-9]{64}")||serverToken.isEmpty())return null;Art a=artwork.get(id);File f=new File(images,id);
        try{
            if(f.exists()){f.setLastModified(System.currentTimeMillis());byte[] b=read(new FileInputStream(f),10000000);String mime=PlexData.imageMime(b);if(mime!=null)return new Image(b,mime);f.delete();}
            if(a==null||a.logoWidth>0&&logoFailures.blocked(id,System.currentTimeMillis()))return null;HttpURLConnection c=connection(a.url,"GET",a.token);c.setRequestProperty("Accept",a.logoWidth>0?"image/png,image/webp,image/*":"image/jpeg");
            try{
                int code=c.getResponseCode();if(code!=200){if(a.logoWidth>0)logoFailures.missing(id,System.currentTimeMillis());return null;}
                byte[] b=read(c.getInputStream(),10000000);
                if(a.logoWidth>0){b=PlexData.imageMime(b)==null?null:TitleLogoImage.prepare(b,a.logoWidth);if(b==null){logoFailures.missing(id,System.currentTimeMillis());return null;}}
                String mime=PlexData.imageMime(b);if(mime==null)return null;File tmp=File.createTempFile("art-",".tmp",images);try(FileOutputStream out=new FileOutputStream(tmp)){out.write(b);}if(!tmp.renameTo(f))tmp.delete();pruneImages();return new Image(b,mime);
            }finally{c.disconnect();}
        }catch(Exception e){if(a!=null&&a.logoWidth>0)logoFailures.missing(id,System.currentTimeMillis());return null;}
    }
    synchronized PreviewStream preview(String id,String itemId,String kind) throws Exception {
        JSONObject known=items.get(id);
        if(known==null||!itemId.equals("plex:"+id)||base.isEmpty()||serverToken.isEmpty())return null;
        final String target=base,auth=serverToken;
        String key=known.optString("ratingKey");if(!key.matches("[0-9]{1,20}"))return null;
        JSONObject raw=PreviewData.plexItem(json(target+"/library/metadata/"+key+"?includeExtras=1","GET",auth,null));if(raw==null)return null;
        PreviewData.Window window;
        if(kind.equals("continue")){
            if(!Arrays.asList("movie","episode").contains(raw.optString("type")))return null;
            window=PreviewData.recap(raw.optLong("viewOffset"),raw.optLong("duration"));
        }else{
            JSONObject trailer=PreviewData.plexTrailer(raw);
            if(trailer==null&&Arrays.asList("episode","season").contains(raw.optString("type"))){String parent=raw.optString(raw.optString("type").equals("episode")?"grandparentRatingKey":"parentRatingKey");if(parent.matches("[0-9]{1,20}")){JSONObject show=PreviewData.plexItem(json(target+"/library/metadata/"+parent+"?includeExtras=1","GET",auth,null));if(show!=null)trailer=PreviewData.plexTrailer(show);}}
            if(trailer==null)return null;raw=trailer;window=PreviewData.trailer(raw.optLong("duration"));
        }
        if(window==null)return null;String path=PreviewData.plexPath(raw);if(path.isEmpty())return null;
        String session="thuis-preview-"+UUID.randomUUID();
        Map<String,String> headers=new HashMap<>();headers.put("X-Plex-Token",auth);headers.put("X-Plex-Client-Identifier",clientId+"-preview");headers.put("X-Plex-Product","Thuis Preview");headers.put("X-Plex-Platform","Android");
        PreviewMedia.Source original=PreviewMedia.plex(raw,source->PreviewCapabilities.supports(context,source));
        if(original!=null)return new PreviewStream(target+original.path,original.mime,target,headers,window.start,window.end,null,original.range);
        // A short 720p H.264 rendition avoids decoding the original 4K file while browsing.
        // This is a media rendition, never a display-mode or window-resolution change.
        String route="/video/:/transcode/universal/start.m3u8?path="+Uri.encode(path)+"&mediaIndex=0&partIndex=0&protocol=hls&directPlay=0&directStream=0&fastSeek=0&subtitleSize=100&subtitles=none&videoCodec=h264&audioCodec=aac&audioChannels=2&videoResolution=1280x720&maxVideoBitrate=2500&videoQuality=60&offset="+String.format(Locale.ROOT,"%.3f",window.start/1000.0)+"&session="+session;
        // Plex HLS retains the full media timeline. Its offset only sets EXT-X-START;
        // clip using the original timestamps, never [0, length] for a resumed item.
        return new PreviewStream(target+route,"application/x-mpegURL",target,headers,window.start,window.end,()->{try{text(target+"/video/:/transcode/universal/stop?session="+session,"GET",auth,null);}catch(Exception ignored){}});
    }
    JSONObject item(String id){return items.get(id);}
    String deepLink(String id) throws Exception {JSONObject m=items.get(id);if(m==null)throw new Exception("Deze titel is niet meer beschikbaar.");return PlexData.deepLink(serverId,m);}
    synchronized void disconnect(){cancelPin();secrets.clear();base="";serverId="";serverName="";serverToken="";servers.clear();items.clear();catalogFolders.clear();artwork.clear();metadata.clear();libraryCache.delete();clearImages();events.send("disconnected",new JSONObject());}
    private void clearImages(){logoFailures.clear();File[] fs=images.listFiles();if(fs!=null)for(File f:fs)f.delete();}
    private synchronized void pruneImages(){File[] fs=images.listFiles();if(fs==null)return;long total=0;for(File f:fs)total+=f.length();if(total<(memorySaving?20000000:80000000))return;Arrays.sort(fs,Comparator.comparingLong(File::lastModified));for(File f:fs){total-=f.length();f.delete();if(total<(memorySaving?15000000:60000000))break;}}
    void close(){cancelPin();poller.shutdownNow();}
    private static String hash(String s) throws Exception {byte[] b=MessageDigest.getInstance("SHA-256").digest(s.getBytes("UTF-8"));StringBuilder out=new StringBuilder();for(byte v:b)out.append(String.format(Locale.US,"%02x",v&255));return out.toString();}
    private HttpURLConnection connection(String url,String method,String token) throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();c.setConnectTimeout(7000);c.setReadTimeout(12000);c.setInstanceFollowRedirects(false);c.setRequestMethod(method);
        c.setRequestProperty("Accept","application/json");c.setRequestProperty("X-Plex-Client-Identifier",clientId);c.setRequestProperty("X-Plex-Product","Thuis Launcher");c.setRequestProperty("X-Plex-Version","0.4.0");c.setRequestProperty("X-Plex-Platform","Android");c.setRequestProperty("X-Plex-Device","TV");c.setRequestProperty("X-Plex-Device-Name","Thuis TV");
        if(!token.isEmpty())c.setRequestProperty("X-Plex-Token",token);return c;
    }
    private String text(String url,String method,String token,byte[] body) throws Exception {
        HttpURLConnection c=connection(url,method,token);
        try{if(body!=null){c.setDoOutput(true);c.setRequestProperty("Content-Type","application/x-www-form-urlencoded");try(OutputStream out=c.getOutputStream()){out.write(body);}}
            int status=c.getResponseCode();if(status<200||status>=300)throw new HttpFailure(status);
            return new String(read(c.getInputStream(),4000000),"UTF-8");
        }finally{c.disconnect();}
    }
    private JSONObject json(String url,String method,String token,byte[] body) throws Exception{return new JSONObject(text(url,method,token,body));}
    private static byte[] read(InputStream source,int limit) throws IOException {try(InputStream in=source;ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){if(out.size()+n>limit)throw new IOException("Response too large");out.write(buf,0,n);}return out.toByteArray();}}
    private static final class HttpFailure extends IOException {final int status;HttpFailure(int s){super("Plex HTTP "+s);status=s;}}
}
