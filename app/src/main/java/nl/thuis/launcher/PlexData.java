package nl.thuis.launcher;

import org.json.JSONArray;
import org.json.JSONObject;
import java.net.URI;
import java.net.URLEncoder;
import java.util.HashSet;
import java.util.Set;

/** Parsing and URI policy kept independent of Android for fixture-based verification. */
final class PlexData {
    interface Artwork {String url(String path);}
    static JSONArray items(JSONObject response,String serverId,String source,Artwork artwork) throws Exception {
        return items(response,serverId,source,artwork,artwork);
    }
    static JSONArray items(JSONObject response,String serverId,String source,Artwork artwork,Artwork cardArtwork) throws Exception {
        return items(response,serverId,source,artwork,cardArtwork,cardArtwork);
    }
    static JSONArray items(JSONObject response,String serverId,String source,Artwork artwork,Artwork cardArtwork,Artwork posterArtwork) throws Exception {
        return items(response,serverId,source,artwork,cardArtwork,posterArtwork,null);
    }
    static JSONArray items(JSONObject response,String serverId,String source,Artwork artwork,Artwork cardArtwork,Artwork posterArtwork,Artwork logoArtwork) throws Exception {
        JSONArray result=new JSONArray();JSONObject container=response.optJSONObject("MediaContainer");
        if(container==null)throw new Exception("Ongeldig antwoord van de Plex-server.");
        JSONArray meta=container.optJSONArray("Metadata");if(meta==null)return result;
        Set<String> seen=new HashSet<>();
        for(int i=0;i<meta.length()&&result.length()<(source.equals("catalog")?48:24);i++){
            JSONObject m=meta.optJSONObject(i);if(m==null)continue;
            String type=m.optString("type"),key=m.optString("ratingKey");
            if(!key.matches("[0-9]+")||!seen.add(key)||!(type.equals("movie")||type.equals("show")||type.equals("season")||type.equals("episode")||type.equals("collection")))continue;
            JSONObject o=new JSONObject();o.put("externalIds",MediaIdentity.ids(m,true));o.put("libraryId",m.optString("librarySectionID",container.optString("librarySectionID")));o.put("id",serverId+":"+key);o.put("ratingKey",key);o.put("type",type);o.put("source",source);
            String title=m.optString("title","Zonder titel"),subtitle="";
            if(type.equals("episode")){
                title=m.optString("grandparentTitle",title);
                subtitle="S"+m.optInt("parentIndex",1)+" · A"+m.optInt("index",1)+" — "+m.optString("title");
            }else if(type.equals("season")){
                title=m.optString("parentTitle",title);subtitle=m.optString("title");
            }
            o.put("itemTitle",m.optString("title"));o.put("watched",m.optInt("viewCount")>0||(m.optInt("leafCount")>0&&m.optInt("viewedLeafCount")>=m.optInt("leafCount")));o.put("childCount",m.optInt("childCount",m.optInt("leafCount")));o.put("contentRating",m.optString("contentRating"));o.put("rating",m.optDouble("rating",0));o.put("addedAt",m.optLong("addedAt"));o.put("title",title);o.put("subtitle",subtitle);o.put("year",m.optInt("year",0)>0?Integer.toString(m.optInt("year")):"");
            o.put("summary",first(m,"summary","parentSummary","grandparentSummary"));o.put("duration",Math.max(0,m.optLong("duration",0)));o.put("viewOffset",Math.max(0,m.optLong("viewOffset",0)));
            o.put("grandparentRatingKey",m.optString("grandparentRatingKey",""));o.put("parentRatingKey",m.optString("parentRatingKey",""));
            String art=first(m,"grandparentArt","parentArt","art","thumb"),thumb=first(m,"thumb","parentThumb","grandparentThumb","art");
            o.put("art",artwork.url(art));o.put("thumb",artwork.url(thumb));
            o.put("cardArt",cardArtwork.url(art.isEmpty()?thumb:art));
            String poster=type.equals("episode")?first(m,"grandparentThumb","parentThumb"):first(m,"thumb","parentThumb","grandparentThumb");
            o.put("posterArt",poster.isEmpty()?"":posterArtwork.url(poster));
            String logo=logoPath(m);o.put("titleLogo",logoArtwork==null||logo.isEmpty()?"":logoArtwork.url(logo));
            JSONArray tags=new JSONArray(),g=m.optJSONArray("Genre");if(g!=null)for(int j=0;j<Math.min(g.length(),3);j++){JSONObject t=g.optJSONObject(j);if(t!=null&&!t.optString("tag").isEmpty())tags.put(t.optString("tag"));}o.put("genres",tags);
            String quality=VideoQuality.plex(m);if(!quality.isEmpty())o.put("quality",quality);
            result.put(o);
        }
        return result;
    }
    static String first(JSONObject m,String... names){for(String n:names){String s=m.optString(n,"").trim();if(!s.isEmpty()&&!s.equalsIgnoreCase("null"))return s;}return "";}
    // A series heading must use the show's logo, not an episode or season image.
    static String logoPath(JSONObject item){
        String type=item.optString("type"),field=type.equals("episode")?"grandparentRatingKey":type.equals("season")?"parentRatingKey":"ratingKey";
        if(!java.util.Arrays.asList("movie","show","season","episode","collection").contains(type))return "";
        String key=item.optString(field,"");return key.matches("[0-9]{1,20}")?"/library/metadata/"+key+"/clearLogo":"";
    }
    static boolean allowedConnection(String raw){
        try{
            URI u=new URI(raw);String host=u.getHost();
            if(host==null||u.getRawUserInfo()!=null||u.getRawQuery()!=null||u.getRawFragment()!=null)return false;
            String path=u.getPath();if(path!=null&&!path.isEmpty()&&!path.equals("/"))return false;
            if("https".equalsIgnoreCase(u.getScheme()))return true;
            return "http".equalsIgnoreCase(u.getScheme())&&privateIpv4(host);
        }catch(Exception e){return false;}
    }
    static boolean privateIpv4(String host){
        String[] p=host.split("\\.");if(p.length!=4)return false;int[] a=new int[4];
        try{for(int i=0;i<4;i++){if(!p[i].matches("[0-9]{1,3}"))return false;a[i]=Integer.parseInt(p[i]);if(a[i]>255)return false;}}catch(Exception e){return false;}
        return a[0]==10||(a[0]==192&&a[1]==168)||(a[0]==172&&a[1]>=16&&a[1]<=31);
    }
    static boolean allowedArt(String path){return path!=null&&path.startsWith("/library/")&&!path.contains("..")&&!path.contains("\\")&&!path.contains("://")&&!path.contains("#");}
    static String imageMime(byte[] b){
        if(b==null||b.length<12)return null;
        if((b[0]&255)==255&&(b[1]&255)==216&&(b[2]&255)==255)return "image/jpeg";
        if((b[0]&255)==137&&b[1]==80&&b[2]==78&&b[3]==71&&b[4]==13&&b[5]==10&&b[6]==26&&b[7]==10)return "image/png";
        if(b[0]=='R'&&b[1]=='I'&&b[2]=='F'&&b[3]=='F'&&b[8]=='W'&&b[9]=='E'&&b[10]=='B'&&b[11]=='P')return "image/webp";
        if(b[0]=='G'&&b[1]=='I'&&b[2]=='F'&&b[3]=='8'&&(b[4]=='7'||b[4]=='9')&&b[5]=='a')return "image/gif";
        return null;
    }
    static String deepLink(String server,JSONObject item) throws Exception {
        if(!server.matches("[A-Za-z0-9_-]+"))throw new Exception("Invalid server.");
        String key=item.optString("ratingKey"),type=item.optString("type");
        if(!key.matches("[0-9]+"))throw new Exception("Invalid title.");
        // Current Plex Android personal-library detail routes. No account credentials in intents.
        boolean tv=type.equals("show")||type.equals("season")||type.equals("episode");
        if(type.equals("season")&&item.optString("parentRatingKey").matches("[0-9]+"))key=item.optString("parentRatingKey");
        return "plex://libraries/"+server+"/unmatched/"+(tv?"tv/":"")+URLEncoder.encode("/library/metadata/"+key,"UTF-8");
    }
}
