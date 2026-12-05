package nl.thuis.launcher;
import android.content.*;
import org.json.*;
import java.util.*;
final class FilterSettings {
 private static JSONArray entries=new JSONArray();
 static synchronized JSONArray logSnapshot(Context c){SharedPreferences p=prefs(c);if(p.getLong("logUntil",0)<=System.currentTimeMillis()){entries=new JSONArray();p.edit().remove("log").remove("logUntil").apply();}try{return new JSONArray(entries.toString());}catch(Exception e){return new JSONArray();}}
 static synchronized void log(Context c,String domain,boolean blocked){if(prefs(c).getLong("logUntil",0)<=System.currentTimeMillis()){entries=new JSONArray();return;}try{JSONArray next=new JSONArray();for(int i=Math.max(0,entries.length()-99);i<entries.length();i++)next.put(entries.get(i));next.put(new JSONObject().put("domain",domain).put("blocked",blocked));entries=next;}catch(Exception ignored){}}
 static synchronized void clearLog(){entries=new JSONArray();}
 static final String[] BASIC={"doubleclick.net","googlesyndication.com","googletagservices.com"};
 static final String[] EXTENDED={"app-measurement.com","crashlytics.com"};
 static SharedPreferences prefs(Context c){return c.getSharedPreferences("privacy",0);}
 static Set<String> domains(String raw){Set<String> out=new HashSet<>();for(String s:raw.split("[\\s,;]+")){if(s.trim().isEmpty())continue;out.add(DnsWire.normalize(s));if(out.size()>500)throw new IllegalArgumentException("Maximum 500 domains per list.");}return out;}
 static String clean(String raw){List<String> list=new ArrayList<>(domains(raw));Collections.sort(list);return String.join("\n",list);}
 static Set<String> block(Context c){SharedPreferences p=prefs(c);Set<String> list=domains(p.getString("block",""));if(!p.getString("mode","basic").equals("off"))list.addAll(Arrays.asList(BASIC));if(p.getString("mode","basic").equals("extended"))list.addAll(Arrays.asList(EXTENDED));return list;}
 static Set<String> allow(Context c){return domains(prefs(c).getString("allow",""));}
 static JSONObject snapshot(Context c){JSONObject o=new JSONObject();SharedPreferences p=prefs(c);if(p.getLong("logUntil",0)<=System.currentTimeMillis())p.edit().remove("log").remove("logUntil").apply();String raw=p.getString("message","");String message=AppMessages.text(c,raw,"");if(DnsFilterService.status.equals("off")&&(raw.startsWith("DNS-filter actief")||raw.startsWith("Vijf minuten gepauzeerd")||raw.startsWith("DNS filter active")||raw.startsWith("Paused for five minutes")))message=AppLanguage.text(c,"Het filter staat uit.");try{o.put("mode",p.getString("mode","basic")).put("block",p.getString("block","")).put("allow",p.getString("allow","")).put("status",DnsFilterService.status).put("message",message).put("queries",p.getLong("queries",0)).put("blocked",p.getLong("blocked",0)).put("logging",p.getLong("logUntil",0)>System.currentTimeMillis()).put("log",logSnapshot(c));}catch(Exception ignored){}return o;}
 static void save(Context c,JSONObject data){SharedPreferences.Editor e=prefs(c).edit();if(data.has("mode")){String mode=data.optString("mode");if(!Arrays.asList("basic","extended").contains(mode))throw new IllegalArgumentException("Invalid filter mode");e.putString("mode",mode);}for(String key:new String[]{"block","allow"})if(data.has(key))e.putString(key,clean(data.optString(key)));if(data.has("logging")){clearLog();e.putLong("logUntil",data.optBoolean("logging")?System.currentTimeMillis()+600000:0).remove("log");}e.apply();}
}
