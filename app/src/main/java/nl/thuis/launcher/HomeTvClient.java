package nl.thuis.launcher;

import android.content.Context;
import org.json.*;
import java.net.*;
import java.io.*;
import java.time.ZoneId;
import java.util.*;

/** Small home-page feed. EPG first, optional catalogue enrichment afterwards. */
final class HomeTvClient {
    private final LiveTvClient live; private final DiscoveryClient discovery;private final LiveTvDiskCache artwork;private final Map<String,String> images=new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String,JSONObject> offers=new LinkedHashMap<>();
    private final LiveThumbnailStore thumbnails;
    private final Context context;private final ProgrammeMetadataResolver resolver;private final ProgrammeMetadataCache results;private final LiveTvDiskCache apiCache;private volatile boolean metadataEnabled=true;private final java.util.concurrent.atomic.AtomicLong feedVersion=new java.util.concurrent.atomic.AtomicLong();
    HomeTvClient(Context context, DiscoveryClient discovery){this.context=context.getApplicationContext();thumbnails=new LiveThumbnailStore(new File(context.getCacheDir(),"live-thumbnails"));live=LiveTvClient.get(context);this.discovery=discovery;resolver=new ProgrammeMetadataResolver(discovery::handle,this::maze,System::nanoTime,new DutchProgrammeArtwork(this::dutchPage));results=new ProgrammeMetadataCache(new File(context.getCacheDir(),"home-tv-metadata"));apiCache=new LiveTvDiskCache(new File(context.getCacheDir(),"home-tv-api"),8L*1024*1024,256,86400000,7L*86400000,262144,LiveTvDiskCache.PLAIN);artwork=new LiveTvDiskCache(new File(context.getCacheDir(),"home-tv-art"),20L*1024*1024,100,7L*86400000,30L*86400000,2000000,LiveTvDiskCache.PLAIN);}
    static String attribution(String value){return value.matches("https://www\\.tvmaze\\.com/shows/[0-9]+")||value.matches("https://www\\.themoviedb\\.org/(movie|tv)/[0-9]+")||DutchProgrammeArtwork.allowedPage(value)?value:"";}
    JSONObject handle(JSONObject q)throws Exception {
        if(q.optString("op").equals("enrich"))return enrich(q.optString("id"),q.optBoolean("artFailed"));
        long generation=feedVersion.incrementAndGet();JSONArray sources=q.optJSONArray("sources"),channels=new JSONArray(),programmes=new JSONArray(),warnings=new JSONArray();
        JSONObject config=q.optJSONObject("config");if(config==null)config=new JSONObject();
        metadataEnabled=config.optBoolean("homeMetadata",true);
        for(int i=0;sources!=null&&i<Math.min(3,sources.length());i++){
            String id=sources.optString(i);if(!id.matches("(src_|tuner_)[a-f0-9]{32}"))continue;
            try{JSONObject data=live.homeGuide(id,config);JSONArray ch=data.optJSONArray("channels"),pr=data.optJSONArray("programs");
                if(ch!=null)for(int n=0;n<ch.length();n++)channels.put(ch.get(n));
                if(pr!=null)for(int n=0;n<pr.length();n++)programmes.put(pr.get(n));
                if(data.optBoolean("needsPermission")||!data.optString("warning").isEmpty())warnings.put(id);
            }catch(Exception e){warnings.put(id);}
        }
        JSONObject result=HomeTvData.select(channels,programmes,ChannelVariants.strings(config.optJSONArray("favorites")),System.currentTimeMillis(),ZoneId.systemDefault());
        synchronized(offers){if(generation!=feedVersion.get())return result;offers.clear();for(String row:new String[]{"now","today"}){JSONArray list=result.getJSONArray(row);for(int i=0;i<list.length();i++){JSONObject item=list.getJSONObject(i);if(config.optBoolean("homeMetadata",true)){JSONObject hit=null;try{hit=results.get(key(item));}catch(Exception ignored){}if(hit!=null){item=publicMetadata(ProgrammeMetadata.merge(item,hit)).put("metadataChecked",hit.optBoolean("cacheFresh"));}}item.put("thumbnail",thumbnails.url(item));list.put(i,item);offers.put(item.getString("id"),item);}}}
        return result.put("warnings",warnings).put("scopeChannels",channels.length()).put("bounded",true);
    }
    private JSONObject enrich(String id,boolean artFailed)throws Exception {
        if(!metadataEnabled)return new JSONObject();
        long generation=feedVersion.get();JSONObject original; synchronized(offers){original=offers.get(id);if(original==null)return new JSONObject();original=new JSONObject(original.toString());}
        if(artFailed)original.put("art","").put("artFailed",true);
        String locale=AppLanguage.locale(context).toLanguageTag(),key=key(original);
        JSONObject extra=results.get(key);if(artFailed||extra==null||!extra.optBoolean("cacheFresh")){
            JSONObject resolved=resolver.resolve(original,locale);results.put(key,resolved);
            if(extra==null||!resolved.optString("art").isEmpty())extra=resolved;
        }
        JSONObject result=publicMetadata(ProgrammeMetadata.merge(original,extra)).put("metadataChecked",true).put("thumbnail",thumbnails.url(original));
        synchronized(offers){if(!metadataEnabled||generation!=feedVersion.get()||!offers.containsKey(id))return new JSONObject();offers.put(id,result);}
        return new JSONObject().put("item",result);
    }
    private String key(JSONObject p)throws Exception{return discovery.metadataScope()+"|"+ProgrammeMetadata.cacheKey(p,AppLanguage.locale(context).toLanguageTag());}
    JSONObject snapshotProgramme(JSONObject request){synchronized(offers){try{JSONObject p=offers.get(request.optString("programmeId"));long now=System.currentTimeMillis();if(p==null||!p.optString("source").equals("now")||!p.optString("sourceId").equals(request.optString("sourceId"))||!p.optString("channelId").equals(request.optString("channelId"))||p.optLong("start")>now||p.optLong("end")<=now)return null;return new JSONObject(p.toString());}catch(Exception e){return null;}}}
    JSONObject cachedThumbnail(JSONObject p){try{String url=thumbnails.url(p);return url.isEmpty()?null:new JSONObject().put("id",p.getString("id")).put("sourceId",p.getString("sourceId")).put("channelId",p.getString("channelId")).put("start",p.getLong("start")).put("end",p.getLong("end")).put("thumbnail",url);}catch(Exception e){return null;}}
    JSONObject saveThumbnail(JSONObject p,byte[] jpeg){try{String url=thumbnails.put(p,jpeg);if(url.isEmpty())return null;return new JSONObject().put("id",p.getString("id")).put("sourceId",p.getString("sourceId")).put("channelId",p.getString("channelId")).put("start",p.getLong("start")).put("end",p.getLong("end")).put("thumbnail",url);}catch(Exception e){return null;}}
    PlexClient.Image thumbnail(String id){byte[] data=thumbnails.image(id);return data==null?null:new PlexClient.Image(data,"image/jpeg");}
    private JSONObject publicMetadata(JSONObject item)throws Exception {
        for(String field:new String[]{"art","artFallback"}){String url=item.optString(field);if(publicImage(url)){String imageId=LiveTvData.hash(url);if(images.size()>512)images.clear();images.put(imageId,url);item.put(field,"https://thuis.local/home-tv-art/"+imageId);}}
        return item;
    }
    static boolean publicImage(String url){return url!=null&&(url.matches("https://static\\.tvmaze\\.com/uploads/images/[A-Za-z0-9/_.-]+")||DutchProgrammeArtwork.image(url));}
    static boolean imageRedirect(String original,String next){try{return publicImage(next)&&new URI(original).getHost().equals(new URI(next).getHost());}catch(Exception e){return false;}}
    private static HttpURLConnection connectImage(String url)throws Exception{
        if(!publicImage(url))throw new IOException();String address=url;
        for(int i=0;i<3;i++){
            HttpURLConnection c=(HttpURLConnection)new URL(address).openConnection();c.setConnectTimeout(3000);c.setReadTimeout(5000);c.setInstanceFollowRedirects(false);c.setRequestProperty("User-Agent","Home-Android-TV/0.7 (programme artwork)");
            try{int code=c.getResponseCode();if(code==200)return c;
                if(code==301||code==302||code==307||code==308){String location=c.getHeaderField("Location");String next=location==null?"":new URL(new URL(address),location).toString();if(imageRedirect(url,next)){address=next;c.disconnect();continue;}}
                throw new IOException("Programme image unavailable");
            }catch(Exception e){c.disconnect();throw e;}
        }throw new IOException("Programme image redirect limit");
    }
    PlexClient.Image image(String id){try{String url=images.get(id);if(url==null)return null;byte[] data=artwork.get("programme",url,2000000,false,()->{HttpURLConnection c=connectImage(url);try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>2000000)throw new IOException();out.write(b,0,n);}return out.toByteArray();}finally{c.disconnect();}},bytes->{if(PlexData.imageMime(bytes)==null)throw new IOException();android.graphics.BitmapFactory.Options o=new android.graphics.BitmapFactory.Options();o.inJustDecodeBounds=true;android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);if(o.outWidth<=0||o.outHeight<=0||(long)o.outWidth*o.outHeight>8000000)throw new IOException();});return new PlexClient.Image(data,PlexData.imageMime(data));}catch(Exception e){return null;}}
    private JSONObject dutchPage(String url)throws Exception {
        if(!DutchProgrammeArtwork.allowedPage(url))throw new IOException();
        byte[] data=apiCache.get("dutch-preview-v1",url,65536,false,()->DutchProgrammeArtwork.fetch(url).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8),bytes->new JSONObject(new String(bytes,java.nio.charset.StandardCharsets.UTF_8)));
        return new JSONObject(new String(data,java.nio.charset.StandardCharsets.UTF_8));
    }
    private Object maze(String path)throws Exception {
        if(!path.matches("/(?:search/shows\\?q=.+|shows/[0-9]+/(?:akas|images|episodebynumber\\?season=[0-9]+&number=[0-9]+)|lookup/shows\\?(?:imdb=tt[0-9]+|thetvdb=[0-9]+))"))throw new IOException();
        byte[] response=apiCache.get("tvmaze-v2",path,2000000,false,()->fetchMaze(path),bytes->{Object parsed=new JSONTokener(new String(bytes,java.nio.charset.StandardCharsets.UTF_8)).nextValue();if(!(parsed instanceof JSONObject)&&!(parsed instanceof JSONArray)&&parsed!=JSONObject.NULL)throw new IOException();});
        Object parsed=new JSONTokener(new String(response,java.nio.charset.StandardCharsets.UTF_8)).nextValue();return parsed==JSONObject.NULL?null:parsed;
    }
    private static final Object RATE_LOCK=new Object();private static long lastMazeCall;
    private static byte[] fetchMaze(String path)throws Exception {
        synchronized(RATE_LOCK){long wait=350-(android.os.SystemClock.elapsedRealtime()-lastMazeCall);if(wait>0)Thread.sleep(wait);lastMazeCall=android.os.SystemClock.elapsedRealtime();}
        String address="https://api.tvmaze.com"+path;
        for(int redirect=0;redirect<2;redirect++){
            HttpURLConnection c=(HttpURLConnection)new URL(address).openConnection();c.setConnectTimeout(3000);c.setReadTimeout(4500);c.setInstanceFollowRedirects(false);c.setRequestProperty("User-Agent","Home-Android-TV/0.7 (programme metadata)");
            try{int status=c.getResponseCode();if(status==404)return "null".getBytes(java.nio.charset.StandardCharsets.UTF_8);
                if(status==301&&path.startsWith("/lookup/")){String location=c.getHeaderField("Location");if(location!=null&&location.matches("https://api\\.tvmaze\\.com/shows/[0-9]+")){address=location;continue;}}
                if(status!=200)throw new IOException("Programme metadata temporarily unavailable");
                try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>2000000)throw new IOException();out.write(b,0,n);}return out.toByteArray();}
            }finally{c.disconnect();}
        }throw new IOException();
    }
}
