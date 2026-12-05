package nl.thuis.launcher;
import org.json.*;import java.util.*;
/** Validate the entire non-secret backup before the first persistent mutation. */
final class BackupData {
 static JSONObject normalize(JSONObject input) throws Exception {
  if(!"thuis-backup".equals(input.optString("format"))||input.optInt("version")!=1)throw new IllegalArgumentException("Invalid backup");
  JSONObject config=input.getJSONObject("config");
  if(config.optInt("version")==1){JSONArray profiles=config.getJSONArray("profiles");if(profiles.length()<1||profiles.length()>8)throw new IllegalArgumentException();for(int i=0;i<profiles.length();i++)profiles.getJSONObject(i);}
  else if(config.optInt("version")==2)config.getJSONObject("home");
  else throw new IllegalArgumentException();
  JSONObject out=new JSONObject().put("format","thuis-backup").put("version",1).put("config",LauncherConfig.normalize(config));
  JSONObject display=new JSONObject(),raw=optional(input,"display");for(String key:new String[]{"memorySaving","animations","startupSound","previews","previewSound"})if(raw.has(key)){if(!(raw.get(key) instanceof Boolean))throw new IllegalArgumentException();display.put(key,raw.getBoolean(key));}out.put("display",display);
  JSONObject dream=new JSONObject();raw=optional(input,"screensaver");if(raw.has("sources")){JSONArray sources=raw.getJSONArray("sources");if(sources.length()>3)throw new IllegalArgumentException();for(int i=0;i<sources.length();i++)if(!(sources.get(i) instanceof String)||!Arrays.asList("plex","emby","jellyfin").contains(sources.getString(i)))throw new IllegalArgumentException();dream.put("sources",LauncherConfig.strings(sources,3,"plex","emby","jellyfin"));}
  if(raw.has("seconds")){Object seconds=raw.get("seconds");if(!(seconds instanceof Number)||!Arrays.asList(20,30,60,120).contains(seconds))throw new IllegalArgumentException();dream.put("seconds",seconds);}if(raw.has("clock")){if(!(raw.get("clock") instanceof Boolean))throw new IllegalArgumentException();dream.put("clock",raw.getBoolean("clock"));}out.put("screensaver",dream);
  JSONObject privacy=new JSONObject();raw=optional(input,"privacy");if(raw.has("mode")){String mode=raw.getString("mode");if(!Arrays.asList("basic","extended").contains(mode))throw new IllegalArgumentException();privacy.put("mode",mode);}for(String key:new String[]{"block","allow"})if(raw.has(key)){Object value=raw.get(key);if(!(value instanceof String)||((String)value).length()>12000)throw new IllegalArgumentException();Set<String> domains=new TreeSet<>();for(String domain:((String)value).split("[\\s,;]+"))if(!domain.isEmpty())domains.add(DnsWire.normalize(domain));if(domains.size()>500)throw new IllegalArgumentException();privacy.put(key,String.join("\n",domains));}out.put("privacy",privacy);
  return out;
 }
 private static JSONObject optional(JSONObject input,String key) throws Exception {return input.has(key)?input.getJSONObject(key):new JSONObject();}
}
