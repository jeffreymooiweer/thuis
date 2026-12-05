package nl.thuis.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.*;
import java.util.*;

/** Only non-secret settings cross the WebView bridge or enter configuration exports. */
final class LauncherConfig {
    static final String LANGUAGES="en,nl,de,fr,es,it,pt,pt-BR,da,sv,nb,fi,is,pl,cs,sk,hu,ro,bg,hr,sl,sr,el,tr,ru,uk,ar,he,fa,hi,bn,ta,id,ms,th,vi,ja,ko,zh-Hans,zh-Hant,et,lv,lt,ca,af,sw";
    private final SharedPreferences prefs;private final boolean legacy;
    // Plex creates clientId before anyone signs in. It is not evidence of completed setup.
    LauncherConfig(Context context){prefs=context.getSharedPreferences("thuis",Context.MODE_PRIVATE);legacy=prefs.contains("mode")||prefs.contains("appOrder");}
    synchronized JSONObject snapshot(){
        try {String saved=prefs.getString("config_v2","");if(!saved.isEmpty())return normalize(new JSONObject(saved));
            String previous=prefs.getString("config_v1","");if(!previous.isEmpty())return save(new JSONObject(previous));
            boolean existing=legacy;
            JSONObject slider=new JSONObject().put("enabled",existing).put("sources",existing?new JSONArray().put("plex"):new JSONArray()).put("mode",prefs.getString("mode","mix")).put("rotate",prefs.getBoolean("rotate",true));
            JSONObject home=new JSONObject().put("apps",new JSONArray(prefs.getString("appOrder","[]"))).put("slider",slider);
            return save(new JSONObject().put("version",2).put("home",home).put("wizard",new JSONObject().put("status",existing?"done":"new")));
        }catch(Exception e){throw new IllegalStateException("Could not load settings.",e);}
    }
    synchronized JSONObject save(JSONObject input) throws Exception {JSONObject clean=normalize(input);if(!prefs.edit().putString("config_v2",clean.toString()).remove("config_v1").commit())throw new Exception("Could not save settings.");return clean;}
    static JSONObject object(JSONObject in,String key){JSONObject o=in.optJSONObject(key);return o==null?new JSONObject():o;}
    static String option(String v,String fallback,String... allowed){return Arrays.asList(allowed).contains(v)?v:fallback;}
    static JSONArray strings(JSONArray input,int max,String... allowed){JSONArray out=new JSONArray();Set<String> used=new HashSet<>();if(input!=null)for(int i=0;i<input.length()&&out.length()<max;i++){Object raw=input.opt(i);if(!(raw instanceof String))continue;String s=(String)raw;if(s.length()<=160&&used.add(s)&&(allowed.length==0||Arrays.asList(allowed).contains(s)))out.put(s);}return out;}
    static JSONObject sportsChannels(JSONObject input) throws Exception {JSONObject out=new JSONObject();for(Iterator<String> it=input.keys();it.hasNext()&&out.length()<500;){String k=it.next(),v=input.optString(k);if(k.length()<=160&&Arrays.asList("event","regular").contains(v))out.put(k,v);}return out;}
    static JSONObject normalize(JSONObject input) throws Exception {
        JSONObject out=new JSONObject().put("version",2),w=object(input,"wizard");
        JSONArray previous=input.optJSONArray("profiles");boolean legacy=input.optInt("version")!=2&&previous!=null;
        int step=Math.max(0,Math.min(6,w.optInt("step",0)));
        if(w.optInt("revision",1)<2){if(legacy&&step>=5)step--;step=step==0?0:step<=2?1:step==3?5:6;}
        out.put("wizard",new JSONObject().put("status",option(w.optString("status"),"new","new","inProgress","later","done")).put("step",step).put("revision",2));
        out.put("preserve",strings(input.has("preserve")?input.optJSONArray("preserve"):new JSONArray("[\"cast\",\"google\",\"voice\",\"liveTV\"]"),4,"cast","google","voice","liveTV"));
        out.put("protectedApps",strings(input.optJSONArray("protectedApps"),150));out.put("debloatPreset",option(input.optString("debloatPreset"),"light","light","balanced","advanced","custom"));
        JSONObject p=object(input,"home");
        // Import only the selected layout from older settings; discard identity fields.
        if(legacy){
            p=previous.optJSONObject(0);if(p==null)p=new JSONObject();String active=input.optString("activeProfile");
            if(!active.isEmpty())for(int i=0;i<Math.min(8,previous.length());i++){
                JSONObject candidate=previous.optJSONObject(i);
                if(candidate!=null&&active.equals(candidate.optString("id"))){p=candidate;break;}
            }
        }
        JSONObject s=object(p,"slider"),rows=object(p,"rows"),libraries=new JSONObject(),rawLibraries=object(p,"libraries");
        for(String provider:new String[]{"plex","emby","jellyfin"})if(rawLibraries.optJSONArray(provider)!=null)libraries.put(provider,strings(rawLibraries.optJSONArray(provider),150));
        JSONObject home=new JSONObject().put("apps",strings(p.optJSONArray("apps"),150)).put("hiddenApps",strings(p.optJSONArray("hiddenApps"),150)).put("recommendations",strings(p.optJSONArray("recommendations"),150)).put("libraries",libraries);
        Set<String> rowIds=new LinkedHashSet<>();JSONArray requestedRows=strings(p.optJSONArray("rowOrder"),150);
        for(int i=0;i<requestedRows.length();i++){String id=requestedRows.optString(i);if(Arrays.asList("apps","continue","recent","now","today").contains(id)||id.matches("app:[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+"))rowIds.add(id);}
        rowIds.addAll(Arrays.asList("apps","continue","recent","now","today"));home.put("rowOrder",new JSONArray(rowIds));
        home.put("slider",new JSONObject().put("enabled",s.optBoolean("enabled",false)).put("sources",strings(s.optJSONArray("sources"),3,"plex","emby","jellyfin")).put("mode",option(s.optString("mode"),"mix","mix","recent","continue")).put("rotate",s.optBoolean("rotate",true)));
        home.put("rows",new JSONObject().put("apps",rows.optBoolean("apps",true)).put("recent",rows.optBoolean("recent",true)).put("continue",rows.optBoolean("continue",true)));
        JSONObject tv=object(input,"liveTv");out.put("liveTv",new JSONObject().put("homeSource",tv.optString("homeSource").matches("(src_|tuner_)[a-f0-9]{32}")?tv.optString("homeSource"):"").put("homeNow",tv.optBoolean("homeNow",true)).put("homeToday",tv.optBoolean("homeToday",true)).put("homeMetadata",tv.optBoolean("homeMetadata",true)).put("homePrefetch",tv.optBoolean("homePrefetch",true)).put("providers",strings(tv.has("providers")?tv.optJSONArray("providers"):new JSONArray("[\"plex\",\"emby\",\"jellyfin\"]"),3,"plex","emby","jellyfin")).put("hiddenSources",strings(tv.optJSONArray("hiddenSources"),30)).put("apps",tv.optJSONArray("apps")==null?JSONObject.NULL:strings(tv.optJSONArray("apps"),150)).put("favorites",strings(tv.optJSONArray("favorites"),500)).put("hiddenChannels",strings(tv.optJSONArray("hiddenChannels"),500)).put("channelOrder",strings(tv.optJSONArray("channelOrder"),500)).put("compactSports",tv.optBoolean("compactSports",true)).put("sportsZap",option(tv.optString("sportsZap"),"all","all","scheduled")).put("sportsChannels",sportsChannels(object(tv,"sportsChannels"))));
        String language=input.optString("language","auto");out.put("language",language.equals("auto")||Arrays.asList(LANGUAGES.split(",")).contains(language)?language:"auto");out.put("home",home);return out;
    }
}
