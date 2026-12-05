package nl.thuis.launcher;
import org.json.*;
import java.util.*;

final class MediaData {
    interface Artwork {String get(String item,String type,String tag);}
    static boolean id(String value){return value!=null&&value.matches("[A-Za-z0-9_-]{1,120}");}
    static JSONArray items(JSONArray raw,String provider,String connection,String library,String source,Artwork art) throws Exception {
        JSONArray out=new JSONArray();if(raw==null)return out;
        for(int i=0;i<Math.min(raw.length(),48);i++){
            JSONObject r=raw.optJSONObject(i);if(r==null||!id(r.optString("Id")))continue;String item=r.getString("Id"),type=r.optString("Type");if(!Arrays.asList("Movie","Episode","Series","Season","BoxSet","Folder").contains(type))continue;
            JSONObject user=r.optJSONObject("UserData");if(user==null)user=new JSONObject();
            String title=r.optString("Name"),subtitle="";if(type.equals("Episode")){title=r.optString("SeriesName",title);subtitle="S"+r.optInt("ParentIndexNumber",1)+" · A"+r.optInt("IndexNumber",1)+" · "+r.optString("Name");}
            JSONObject tags=r.optJSONObject("ImageTags");if(tags==null)tags=new JSONObject();JSONArray backdrops=r.optJSONArray("BackdropImageTags");String backdropId=item,backdropTag=backdrops==null?"":backdrops.optString(0);
            if(backdropTag.isEmpty()){backdropId=r.optString("ParentBackdropItemId");JSONArray parent=r.optJSONArray("ParentBackdropImageTags");backdropTag=parent==null?"":parent.optString(0);}
            String picture=id(backdropId)&&!backdropTag.isEmpty()?art.get(backdropId,"Backdrop/0",backdropTag):tags.has("Primary")?art.get(item,"Primary",tags.optString("Primary")):"";
            String poster="";
            if(type.equals("Season")&&tags.has("Primary"))poster=art.get(item,"Primary",tags.optString("Primary"));
            else if(type.equals("Episode")||type.equals("Season")){
                String series=r.optString("SeriesId"),tag=r.optString("SeriesPrimaryImageTag");
                if(id(series)&&!tag.isEmpty())poster=art.get(series,"Primary",tag);
            }else if(tags.has("Primary"))poster=art.get(item,"Primary",tags.optString("Primary"));
            JSONObject m=new JSONObject().put("id",provider+":"+connection+":"+item).put("nativeId",item).put("provider",provider).put("libraryId",library).put("source",source).put("title",title).put("subtitle",subtitle).put("type",type.toLowerCase(Locale.ROOT));
            m.put("externalIds",MediaIdentity.ids(r,false));
            m.put("itemTitle",r.optString("Name")).put("parentId",r.optString("ParentId")).put("seriesId",r.optString("SeriesId")).put("watched",user.optBoolean("Played")).put("childCount",r.optInt("ChildCount",r.optInt("RecursiveItemCount"))).put("contentRating",r.optString("OfficialRating")).put("rating",r.optDouble("CommunityRating",0));
            m.put("summary",r.optString("Overview").replaceAll("<[^>]*>","").trim()).put("year",r.optInt("ProductionYear")>0?String.valueOf(r.optInt("ProductionYear")):"").put("genres",r.optJSONArray("Genres")==null?new JSONArray():r.optJSONArray("Genres"));
            long duration=Math.max(0,r.optLong("RunTimeTicks")/10000),offset=Math.max(0,user.optLong("PlaybackPositionTicks")/10000);m.put("duration",duration).put("viewOffset",Math.min(duration,offset)).put("art",picture).put("thumb",type.equals("Episode")&&tags.has("Primary")?art.get(item,"Primary",tags.optString("Primary")):picture).put("posterArt",poster);
            String quality=VideoQuality.service(r);if(!quality.isEmpty())m.put("quality",quality);out.put(m);
            m.put("titleLogo",titleLogo(r,art));
        }return out;
    }
    static String titleLogo(JSONObject item,Artwork art){
        String type=item.optString("Type"),id=item.optString("Id"),tag="";
        JSONObject tags=item.optJSONObject("ImageTags");if(tags!=null)tag=tags.optString("Logo","");
        if(type.equals("Episode")||type.equals("Season")){
            String parent=item.optString("ParentLogoItemId");
            id=id(parent)?parent:item.optString("SeriesId");tag=item.optString("ParentLogoImageTag","");
        }
        if(!Arrays.asList("Movie","Episode","Series","Season","BoxSet").contains(type)||!id(id))return "";
        return art.get(id,"Logo",tag.equals("null")?"":tag);
    }
    static JSONArray fair(List<JSONArray> lists,int max) throws Exception {JSONArray out=new JSONArray();Set<String> seen=new HashSet<>();for(int i=0;i<48&&out.length()<max;i++)for(JSONArray a:lists){JSONObject m=a.optJSONObject(i);if(m!=null&&seen.add(m.getString("id"))){out.put(m);if(out.length()==max)break;}}return out;}
}
