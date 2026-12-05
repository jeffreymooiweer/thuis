package nl.thuis.launcher;

import org.json.*;
import java.io.IOException;
import java.net.URLEncoder;
import java.util.*;

/** Per-source connection preferences. Never returns an authenticated guide URL to the UI. */
final class IptvSettings {
    static final String DEFAULT_AGENT="Thuis/0.7 AndroidTV";
    static String mode(JSONObject c){return c.optString("epgMode","auto");}
    static String agent(JSONObject c,boolean guide){String value=guide?c.optString("epgUserAgent"):"";if(value.isEmpty())value=c.optString("userAgent");return value.isEmpty()?DEFAULT_AGENT:value;}
    static long refreshMillis(JSONObject c){return c.optInt("epgRefreshHours",6)*3600000L;}
    static JSONObject update(JSONObject previous,JSONObject input)throws Exception {
        JSONObject c=new JSONObject(previous.toString());
        for(String key:new String[]{"userAgent","epgUserAgent"})if(input.has(key)){
            String value=input.getString(key);if(value.length()>512||!value.matches("[\\x20-\\x7E]*"))throw new IOException("Use a User-Agent of at most 512 plain characters, without line breaks.");c.put(key,value.trim());
        }
        if(input.has("epgMode")){String mode=input.getString("epgMode");if(!Arrays.asList("auto","provider","xmltv","off").contains(mode)||mode.equals("provider")&&!c.optString("type").equals("xtream"))throw new IOException("Choose a supported guide mode.");c.put("epgMode",mode);}
        // Empty fields preserve stored URLs (which can contain provider credentials).
        if(input.optBoolean("clearEpg"))c.remove("epg");
        if(input.has("epg")&&!input.optString("epg").trim().isEmpty())c.put("epg",LiveTvData.url(input.getString("epg").trim()));
        if(input.has("epgRefreshHours")){int hours=input.getInt("epgRefreshHours");if(!Arrays.asList(1,3,6,12,24).contains(hours))throw new IOException("Choose a supported guide refresh interval.");c.put("epgRefreshHours",hours);}
        if(input.has("epgOffsetMinutes")){int minutes=input.getInt("epgOffsetMinutes");if(minutes < -720 || minutes > 720)throw new IOException("Guide time correction must be between minus and plus 12 hours.");c.put("epgOffsetMinutes",minutes);}
        if(mode(c).equals("xmltv")&&xmltvUrl(c).isEmpty())throw new IOException("Enter an XMLTV guide address.");
        return c;
    }
    static JSONObject publicSettings(JSONObject c)throws Exception{return new JSONObject().put("userAgent",c.optString("userAgent")).put("epgUserAgent",c.optString("epgUserAgent")).put("epgMode",mode(c)).put("epgConfigured",!c.optString("epg").isEmpty()).put("epgRefreshHours",c.optInt("epgRefreshHours",6)).put("epgOffsetMinutes",c.optInt("epgOffsetMinutes",0));}
    static String xmltvUrl(JSONObject c)throws Exception {
        if(!c.optString("epg").isEmpty())return c.getString("epg");
        if(!c.optString("type").equals("xtream"))return "";
        return c.getString("url")+"/xmltv.php?username="+URLEncoder.encode(c.getString("user"),"UTF-8")+"&password="+URLEncoder.encode(c.getString("password"),"UTF-8");
    }
    static JSONArray shift(JSONArray rows,JSONObject c)throws Exception {
        long offset=c.optInt("epgOffsetMinutes",0)*60000L;if(offset==0)return rows;JSONArray out=new JSONArray();
        for(int i=0;i<rows.length();i++){JSONObject p=new JSONObject(rows.getJSONObject(i).toString());p.put("start",p.getLong("start")+offset).put("end",p.getLong("end")+offset);out.put(p);}return out;
    }
    /** Fill only missing channel schedules; never duplicate a successful provider schedule. */
    static JSONArray supplement(JSONArray primary,JSONArray fallback){Set<String> channels=new HashSet<>();JSONArray out=new JSONArray();for(int i=0;i<primary.length();i++){JSONObject p=primary.optJSONObject(i);if(p!=null){channels.add(p.optString("channel"));out.put(p);}}for(int i=0;i<fallback.length();i++){JSONObject p=fallback.optJSONObject(i);if(p!=null&&!channels.contains(p.optString("channel")))out.put(p);}return out;}
}
