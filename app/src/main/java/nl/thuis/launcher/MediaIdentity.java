package nl.thuis.launcher;

import org.json.*;
import java.util.*;

/** External identifiers are scoped to movies/series; an episode ID is never a series ID. */
final class MediaIdentity {
    static String type(String type) {
        if ("movie".equalsIgnoreCase(type)) return "movie";
        return Arrays.asList("tv", "show", "series").contains(type.toLowerCase(Locale.ROOT)) ? "tv" : "";
    }
    static JSONObject ids(JSONObject raw, boolean plex) throws Exception {
        JSONObject out = new JSONObject();
        if (type(raw.optString(plex ? "type" : "Type")).isEmpty()) return out;
        if (plex) {
            addGuid(out, raw.optString("guid"));
            JSONArray a = raw.optJSONArray("Guid");
            for (int i=0; a!=null && i<Math.min(12,a.length()); i++) {
                JSONObject row=a.optJSONObject(i); if(row!=null)addGuid(out,row.optString("id"));
            }
        } else {
            JSONObject ids=raw.optJSONObject("ProviderIds");
            if(ids!=null){Iterator<String> keys=ids.keys();while(keys.hasNext()){String key=keys.next();add(out,key.toLowerCase(Locale.ROOT),ids.optString(key));}}
        }
        return out;
    }
    private static void addGuid(JSONObject out,String value)throws Exception {
        for(String provider:new String[]{"tmdb","imdb","tvdb"}) {
            String prefix=provider+"://";
            if(value.startsWith(prefix))add(out,provider,value.substring(prefix.length()));
        }
        for(String[] legacy:new String[][]{{"com.plexapp.agents.themoviedb://","tmdb"},{"com.plexapp.agents.imdb://","imdb"},{"com.plexapp.agents.thetvdb://","tvdb"}})
            if(value.startsWith(legacy[0]))add(out,legacy[1],value.substring(legacy[0].length()).split("\\?",2)[0]);
    }
    static void add(JSONObject out,String provider,String value)throws Exception {
        if ((provider.equals("tmdb")||provider.equals("tvdb")) && value.matches("[1-9][0-9]{0,11}"))out.put(provider,value);
        if(provider.equals("imdb")&&value.matches("tt[0-9]{5,12}"))out.put(provider,value);
    }
    static boolean matches(JSONObject candidate,JSONObject target) {
        String type=type(candidate.optString("type"));
        if(type.isEmpty()||!type.equals(type(target.optString("type"))))return false;
        JSONObject a=candidate.optJSONObject("externalIds"),b=target.optJSONObject("externalIds");
        if(a==null||b==null)return false;
        for(String key:new String[]{"tmdb","imdb","tvdb"})
            if(!a.optString(key).isEmpty()&&!b.optString(key).isEmpty())return a.optString(key).equals(b.optString(key));
        return false;
    }
    static JSONObject target(JSONObject q)throws Exception {
        JSONObject raw=q.optJSONObject("target");if(raw==null)throw new java.io.IOException("Choose a catalogue title.");
        String[] key=DiscoveryApi.key(raw.optString("catalogKey")).split(":");if(key[0].equals("person"))throw new java.io.IOException("Choose a movie or series.");
        JSONObject ids=new JSONObject().put("tmdb",key[1]),other=raw.optJSONObject("externalIds");
        if(other!=null)for(String name:new String[]{"imdb","tvdb"})add(ids,name,other.optString(name));
        return new JSONObject().put("type",key[0]).put("externalIds",ids).put("title",DiscoveryApi.text(raw,120,"title")).put("originalTitle",DiscoveryApi.text(raw,120,"originalTitle"));
    }
    static boolean selected(JSONObject item,JSONArray libraries) {
        if(libraries==null||libraries.length()==0)return true;
        for(int i=0;i<libraries.length();i++)if(libraries.optString(i).equals(item.optString("libraryId")))return true;
        return false;
    }
}
