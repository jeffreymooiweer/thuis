package nl.thuis.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.BitmapFactory;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;

/** Own-account catalogue access. Tokens stay native; artwork is proxied from one fixed CDN. */
final class DiscoveryClient {
    private final SecretStore secrets;
    private final SharedPreferences prefs;
    private final MediaRequests requests;
    private final File cache;
    private DiscoveryApi cached;
    private RequestApi.Transport cachedTransport;
    private String cachedSource="",tmdbToken="";
    private DiscoveryApi.TmdbHttp tmdb;
    DiscoveryClient(Context context,MediaRequests requests) {
        secrets=new SecretStore(context);prefs=context.getSharedPreferences("discovery",Context.MODE_PRIVATE);this.requests=requests;
        cache=new File(context.getCacheDir(),"discovery-art");cache.mkdirs();
    }
    String metadataScope()throws Exception {String source=chosen();return source+":"+LiveTvDiskCache.hash(source.equals("tmdb")?secrets.get("discovery.tmdb"):secrets.get("requests."+source));}
    private String chosen()throws Exception {
        String mode=prefs.getString("source","auto");if(mode.equals("off"))return "";
        boolean hasTmdb=!secrets.get("discovery.tmdb").isEmpty();
        for(String id:mode.equals("auto")?new String[]{"overseerr","tmdb","ombi"}:new String[]{mode})
            if(id.equals("tmdb")?hasTmdb:requests.connected(id))return id;
        return "";
    }
    private JSONObject status()throws Exception {
        JSONArray services=new JSONArray();for(String id:new String[]{"overseerr","ombi"})services.put(new JSONObject().put("id",id).put("connected",requests.connected(id)));
        return new JSONObject().put("source",chosen()).put("mode",prefs.getString("source","auto")).put("tmdbConnected",!secrets.get("discovery.tmdb").isEmpty()).put("services",services);
    }
    synchronized JSONObject handle(JSONObject q)throws Exception {
        String op=q.optString("op");
        if(op.equals("status"))return status();
        if(op.equals("setSource")){String mode=q.optString("source");if(!Arrays.asList("auto","overseerr","ombi","tmdb","off").contains(mode))throw new IOException("Kies een catalogusbron.");prefs.edit().putString("source",mode).commit();return status();}
        if(op.equals("connectTmdb")) {
            String token=q.optString("token").trim();DiscoveryApi.TmdbHttp http=new DiscoveryApi.TmdbHttp(token);
            http.call("GET","/3/configuration",null);secrets.put("discovery.tmdb",token);prefs.edit().putString("source","tmdb").commit();return status();
        }
        if(op.equals("disconnectTmdb")){secrets.remove("discovery.tmdb");tmdb=null;tmdbToken="";cached=null;if(prefs.getString("source","auto").equals("tmdb"))prefs.edit().putString("source","auto").commit();return status();}
        String source=chosen();if(source.isEmpty())return status().put("items",new JSONArray()).put("next",-1).put("unconfigured",true);
        RequestApi.Transport transport;
        if(source.equals("tmdb")){String token=secrets.get("discovery.tmdb");if(tmdb==null||!token.equals(tmdbToken)){tmdb=new DiscoveryApi.TmdbHttp(token);tmdbToken=token;}transport=tmdb;}
        else transport=requests.catalogTransport(source);
        if(cached==null||!source.equals(cachedSource)||transport!=cachedTransport){cached=new DiscoveryApi(source,transport,this::art);cachedSource=source;cachedTransport=transport;}
        if(op.equals("search"))return cached.search(q.optString("query"),q.optInt("page",1),q.optString("language","en"));
        if(op.equals("detail"))return new JSONObject().put("item",cached.detail(q.optString("id"),q.optString("language","en")));
        if(op.equals("episode"))return new JSONObject().put("item",cached.episode(q.optString("id"),q.optInt("season",-1),q.optInt("episode",0),q.optString("language","en")));
        if(op.equals("credits"))return cached.credits(q.optString("id"),q.optInt("offset",0));
        throw new IOException("Onbekende catalogusactie.");
    }
    private String art(String path,boolean backdrop) {
        String safe=DiscoveryApi.imagePath(path);return safe.isEmpty()?"":"https://thuis.local/discovery-art/"+(backdrop?"w780":"w342")+safe;
    }
    PlexClient.Image image(String path) {
        if(!path.matches("(w342|w780)/[A-Za-z0-9_-]{1,160}\\.(jpg|png|webp)"))return null;
        File file=new File(cache,path.replace('/','_'));
        try {
            if(file.exists()) {byte[] bytes=read(new FileInputStream(file));String mime=PlexData.imageMime(bytes);if(mime!=null){file.setLastModified(System.currentTimeMillis());return new PlexClient.Image(bytes,mime);}file.delete();}
            HttpURLConnection c=(HttpURLConnection)new URL("https://image.tmdb.org/t/p/"+path).openConnection();c.setConnectTimeout(5000);c.setReadTimeout(8000);c.setInstanceFollowRedirects(false);
            try {
                if(c.getResponseCode()!=200)return null;byte[] bytes=read(c.getInputStream());String mime=PlexData.imageMime(bytes);if(mime==null)return null;
                BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,bounds);if(bounds.outWidth<=0||bounds.outHeight<=0||(long)bounds.outWidth*bounds.outHeight>4000000)return null;
                File temp=File.createTempFile("image-",".tmp",cache);try(FileOutputStream out=new FileOutputStream(temp)){out.write(bytes);}if(!temp.renameTo(file))temp.delete();prune();return new PlexClient.Image(bytes,mime);
            } finally {c.disconnect();}
        } catch(Exception ignored){return null;}
    }
    private static byte[] read(InputStream input)throws IOException {
        try(InputStream in=input;ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>3000000)throw new IOException("Image too large");out.write(b,0,n);}return out.toByteArray();}
    }
    private synchronized void prune(){File[] files=cache.listFiles();if(files==null)return;Arrays.sort(files,Comparator.comparingLong(File::lastModified));long total=0;for(File f:files)total+=f.length();for(File f:files){if(total<=18000000)break;long length=f.length();if(f.delete())total-=length;}}
}
