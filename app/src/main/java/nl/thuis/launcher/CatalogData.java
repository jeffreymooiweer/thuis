package nl.thuis.launcher;

import org.json.*;
import java.net.*;
import java.util.*;

/** Read-only catalog protocol. Never accepts an arbitrary URL from the WebView. */
final class CatalogData {
    static final int PAGE=48;
    static String encode(String s) throws Exception {return URLEncoder.encode(s,"UTF-8");}
    static int offset(JSONObject q){return Math.max(0,Math.min(100000,q.optInt("offset",0)));}
    static boolean number(String s){return s!=null&&s.matches("[0-9]{1,18}");}
    static String requiredNumber(String s) throws Exception {if(!number(s))throw new Exception("Invalid library or title.");return s;}
    static String text(JSONObject q,String field,int max){String s=q.optString(field,"").trim();return s.length()>max?s.substring(0,max):s;}
    static String sort(JSONObject q,boolean plex){String s=q.optString("sort","title"),name="titleSort",direction="asc";
        if(s.equals("recent")){name="addedAt";direction="desc";}else if(s.equals("year")){name="year";direction="desc";}else if(s.equals("rating")){name="rating";direction="desc";}
        if(q.optBoolean("descending",false))direction=direction.equals("asc")?"desc":"asc";
        if(plex)return name+":"+direction;
        return (name.equals("addedAt")?"DateCreated":name.equals("year")?"ProductionYear":name.equals("rating")?"CommunityRating":"SortName")+"&SortOrder="+(direction.equals("asc")?"Ascending":"Descending");
    }
    static String plexQuery(JSONObject q) throws Exception {String s="X-Plex-Container-Start="+offset(q)+"&X-Plex-Container-Size="+PAGE+"&sort="+encode(sort(q,true));
        if(q.optString("filter").equals("unwatched"))s+="&unwatched=1";
        String genre=text(q,"genre",120);if(!genre.isEmpty())s+="&genre="+encode(genre);
        String year=text(q,"year",4);if(year.matches("[0-9]{4}"))s+="&year="+year;
        return s;
    }
    static JSONObject page(JSONArray items,int total,int offset,int rawCount) throws Exception {
        // Advance by server entries, not by supported/filtered items, to avoid duplicates or loops.
        return new JSONObject().put("items",items).put("total",Math.max(items.length(),total)).put("offset",offset).put("next",rawCount>0&&offset+rawCount<total?offset+rawCount:-1);
    }
    static JSONArray directories(JSONObject container) throws Exception {
        JSONArray out=new JSONArray(),directories=container.optJSONArray("Directory"),metadata=container.optJSONArray("Metadata");
        if(directories!=null)for(int i=0;i<Math.min(500,directories.length());i++)if(directories.optJSONObject(i)!=null)out.put(directories.getJSONObject(i));
        // PMS JSON also places folder Directory nodes under Metadata, without a media type.
        if(metadata!=null)for(int i=0;i<Math.min(500,metadata.length());i++){
            JSONObject row=metadata.optJSONObject(i);if(row==null)continue;String type=row.optString("type");
            if((type.isEmpty()||type.equals("folder"))&&!row.optString("key").isEmpty())out.put(row);
        }
        return out;
    }
    static boolean folderRoute(String route,String library){
        if(!number(library)||route==null||route.length()>2048)return false;
        try{URI u=new URI(route);if(u.isAbsolute()||u.getRawAuthority()!=null||u.getFragment()!=null)return false;
            if(u.getPath().matches("/library/metadata/[0-9]{1,18}(,[0-9]{1,18}){0,47}(/children)?"))return u.getRawQuery()==null;
            if(!("/library/sections/"+library+"/folder").equals(u.getPath()))return false;
            String query=u.getRawQuery();if(query==null)return true;
            for(String p:query.split("&")){String[] kv=p.split("=",2);if(kv.length!=2||!Arrays.asList("parent","location","includeCollections").contains(kv[0])||!kv[1].matches("[0-9]+"))return false;}
            return true;
        }catch(Exception e){return false;}
    }
    static String epgProvider(JSONObject response){JSONObject mc=response.optJSONObject("MediaContainer");JSONArray list=mc==null?null:mc.optJSONArray("MediaProvider");if(list!=null)for(int i=0;i<list.length();i++){JSONObject p=list.optJSONObject(i);String id=p==null?"":p.optString("identifier");if(id.matches("tv\\.plex\\.providers\\.epg\\.(cloud|xmltv|custom):[0-9]+"))return "/"+id;}return "";}
    static JSONArray plexPrograms(JSONObject response,long start,long end) throws Exception {
        JSONArray out=new JSONArray();JSONObject mc=response.optJSONObject("MediaContainer");JSONArray list=mc==null?null:mc.optJSONArray("Metadata");if(list==null)return out;
        for(int i=0;i<Math.min(600,list.length());i++){JSONObject r=list.optJSONObject(i);if(r==null)continue;JSONArray media=r.optJSONArray("Media");if(media==null)continue;
            for(int j=0;j<Math.min(20,media.length());j++){JSONObject m=media.optJSONObject(j);if(m==null)continue;long begins=m.optLong("beginsAt")*1000,ends=m.optLong("endsAt")*1000;if(ends<=start||begins>=end||ends<=begins)continue;
                out.put(new JSONObject().put("id",r.optString("ratingKey")+":"+begins+":"+m.optString("channelIdentifier")).put("title",r.optString("grandparentTitle",r.optString("title","Programme"))).put("subtitle",r.optString("title")).put("summary",r.optString("summary")).put("start",begins).put("end",ends).put("channel",m.optString("channelIdentifier",m.optString("gridKey"))).put("channelNumber",m.optString("channelVcn")));
            }
        }return out;
    }
    static long date(String value){try{return java.time.Instant.parse(value).toEpochMilli();}catch(Exception e){return 0;}}
    static JSONArray servicePrograms(JSONArray list,long start,long end) throws Exception {JSONArray out=new JSONArray();if(list==null)return out;for(int i=0;i<Math.min(600,list.length());i++){JSONObject r=list.optJSONObject(i);if(r==null)continue;long a=date(r.optString("StartDate")),b=date(r.optString("EndDate"));if(b<=start||a>=end||b<=a)continue;out.put(new JSONObject().put("id",r.optString("Id")).put("channel",r.optString("ChannelId")).put("title",r.optString("Name","Programme")).put("subtitle",r.optString("EpisodeTitle")).put("summary",r.optString("Overview").replaceAll("<[^>]*>","")).put("start",a).put("end",b));}return out;}
}
