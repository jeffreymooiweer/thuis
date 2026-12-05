package nl.thuis.launcher;

import org.json.*;
import java.net.*;
import java.util.*;

/** Pure preview policy. A recap ends at the saved point and never reports playback progress. */
final class PreviewData {
    static final long MAX_RECAP_MS=60000,MAX_TRAILER_MS=180000;
    static final class Window {
        final long start,end;
        Window(long a,long b){start=a;end=b;}
        long length(){return end-start;}
    }
    static Window recap(long offset,long duration){
        if(offset<=0||duration<=0)return null;
        long end=Math.min(offset,duration);return new Window(Math.max(0,end-MAX_RECAP_MS),end);
    }
    static Window trailer(long duration){return new Window(0,duration>0?Math.min(duration,MAX_TRAILER_MS):MAX_TRAILER_MS);}
    static JSONObject plexItem(JSONObject response){JSONObject c=response.optJSONObject("MediaContainer");JSONArray a=c==null?null:c.optJSONArray("Metadata");return a==null?null:a.optJSONObject(0);}
    static String plexPath(JSONObject item){
        String key=item.optString("key");
        if(key.matches("/library/metadata/[0-9]{1,20}"))return key;
        if(key.startsWith("plex://")&&key.length()<1800&&!key.matches("(?s).*[\\r\\n\\\\].*"))return key;
        String id=item.optString("ratingKey");return id.matches("[0-9]{1,20}")?"/library/metadata/"+id:"";
    }
    static JSONObject plexTrailer(JSONObject item){
        JSONObject extras=item.optJSONObject("Extras");JSONArray a=extras==null?null:extras.optJSONArray("Metadata");
        if(a!=null)for(int i=0;i<a.length();i++){JSONObject t=a.optJSONObject(i);if(t!=null&&(t.optInt("extraType")==1||t.optString("subtype").equals("trailer")||t.optString("type").equals("trailer"))&&!plexPath(t).isEmpty())return t;}
        return null;
    }
    static String localTrailerRoute(String provider,String user,String item){
        if(!MediaData.id(user)||!MediaData.id(item)||!Arrays.asList("emby","jellyfin").contains(provider))throw new IllegalArgumentException("Invalid trailer source");
        return provider.equals("emby")?"/Users/"+user+"/Items/"+item+"/LocalTrailers":"/Items/"+item+"/LocalTrailers?UserId="+user;
    }
    static JSONObject localTrailer(JSONArray trailers){
        if(trailers!=null)for(int i=0;i<trailers.length();i++){JSONObject t=trailers.optJSONObject(i);if(t!=null&&MediaData.id(t.optString("Id"))&&(t.optString("Type").equals("Trailer")||t.optString("ExtraType").equals("Trailer")))return t;}return null;
    }
    static String remoteTrailer(JSONObject item){
        JSONArray a=item.optJSONArray("RemoteTrailers");if(a!=null)for(int i=0;i<a.length();i++){JSONObject t=a.optJSONObject(i);String url=t==null?"":t.optString("Url");try{URI u=new URI(url);String path=u.getPath().toLowerCase(Locale.ROOT);if("https".equals(u.getScheme())&&u.getHost()!=null&&u.getUserInfo()==null&&u.getFragment()==null&&(path.endsWith(".mp4")||path.endsWith(".m3u8")||path.endsWith(".webm")))return u.toASCIIString();}catch(Exception ignored){}}return "";
    }
    static boolean sameOrigin(String a,String b){try{URI x=new URI(a),y=new URI(b);return Objects.equals(x.getScheme(),y.getScheme())&&x.getHost()!=null&&x.getHost().equalsIgnoreCase(y.getHost())&&port(x)==port(y);}catch(Exception e){return false;}}
    private static int port(URI u){return u.getPort()>=0?u.getPort():"https".equals(u.getScheme())?443:80;}
    static String encode(String value){try{return URLEncoder.encode(value,"UTF-8");}catch(Exception e){throw new IllegalArgumentException(e);}}
}
