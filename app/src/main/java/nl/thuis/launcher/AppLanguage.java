package nl.thuis.launcher;

import android.content.Context;
import android.content.res.Configuration;
import android.os.LocaleList;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/** App-only locale. Never changes the TV's system language or provider metadata. */
final class AppLanguage {
    private static final Map<String,JSONObject> packs=new LinkedHashMap<String,JSONObject>(4,.75f,true){protected boolean removeEldestEntry(Map.Entry<String,JSONObject> e){return size()>3;}};
    static boolean valid(String code){return code!=null&&(code.equals("auto")||Arrays.asList(LauncherConfig.LANGUAGES.split(",")).contains(code));}
    static String preference(Context c){try{String code=new JSONObject(c.getSharedPreferences("thuis",0).getString("config_v2","{}")).optString("language","auto");return valid(code)?code:"auto";}catch(Exception ignored){return "auto";}}
    static String resolve(String tags){for(String tag:tags.split(",")){Locale l=Locale.forLanguageTag(tag.replace('_','-'));String base=l.getLanguage(),code=l.toLanguageTag();if(base.equals("zh"))return l.getScript().equals("Hant")||Arrays.asList("TW","HK","MO").contains(l.getCountry())?"zh-Hant":"zh-Hans";if(base.equals("pt")&&l.getCountry().equals("BR"))return "pt-BR";if(base.equals("no"))return "nb";if(valid(code)&&!code.equals("auto"))return code;if(valid(base)&&!base.equals("auto"))return base;}return "en";}
    static String code(Context c){String pref=preference(c);return pref.equals("auto")?resolve(LocaleList.getDefault().toLanguageTags()):pref;}
    static Locale locale(Context c){String code=code(c);for(String tag:LocaleList.getDefault().toLanguageTags().split(",")){Locale candidate=Locale.forLanguageTag(tag);String base=candidate.getLanguage();if((base.equals(Locale.forLanguageTag(code).getLanguage())||base.equals("no")&&code.equals("nb"))&&resolve(tag).equals(code))return candidate;}return Locale.forLanguageTag(code);}
    static Context wrap(Context base){Configuration config=new Configuration(base.getResources().getConfiguration());Locale l=locale(base);config.setLocales(new LocaleList(l));config.setLayoutDirection(l);return base.createConfigurationContext(config);}
    static JSONObject snapshot(Context c){JSONObject value=new JSONObject();try{JSONArray system=new JSONArray();for(String tag:LocaleList.getDefault().toLanguageTags().split(","))system.put(tag);value.put("preference",preference(c)).put("systemLanguages",system).put("locale",code(c));}catch(Exception ignored){}return value;}
    static synchronized JSONObject pack(Context c,String code){if(packs.containsKey(code))return packs.get(code);JSONObject value=new JSONObject();try(InputStream in=c.getAssets().open("i18n/"+code+".json");ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);value=new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));}catch(Exception ignored){}packs.put(code,value);return value;}
    static String text(Context c,String source,Object... args){return inLanguage(c,code(c),source,args);}
    static String inLanguage(Context c,String code,String source,Object... args){JSONObject selected=pack(c,code),english=pack(c,"en");Object value=selected.opt(source);if(value==null)value=english.opt(source);String translated=value instanceof String?(String)value:source;for(int i=0;i<args.length;i++)translated=translated.replace("{"+i+"}",String.valueOf(args[i]));return translated;}
    static String message(Context c,String source){if(source==null)return "";JSONObject english=pack(c,"en");if(english.has(source))return text(c,source);
        // Only authored message templates are matched. Never apply this to title/EPG/name fields.
        for(MessageTemplate template:templates(c)){Matcher match=template.pattern.matcher(source);if(!match.matches())continue;Object[] values=new Object[template.count];for(int i=0;i<template.order.size();i++)values[template.order.get(i)]=match.group(i+1);return text(c,template.key,values);}
        return source;
    }
    private static List<MessageTemplate> messageTemplates;
    private static final class MessageTemplate {
        final String key;final Pattern pattern;final List<Integer> order=new ArrayList<>();final int count;
        MessageTemplate(String key){this.key=key;Matcher slots=Pattern.compile("\\{(\\d+)\\}").matcher(key);StringBuilder p=new StringBuilder("^");int end=0,max=-1;while(slots.find()){p.append(Pattern.quote(key.substring(end,slots.start()))).append("(.+?)");int n=Integer.parseInt(slots.group(1));order.add(n);max=Math.max(max,n);end=slots.end();}p.append(Pattern.quote(key.substring(end))).append('$');pattern=Pattern.compile(p.toString(),Pattern.DOTALL);count=max+1;}
    }
    private static synchronized List<MessageTemplate> templates(Context c){if(messageTemplates==null){messageTemplates=new ArrayList<>();JSONObject english=pack(c,"en");for(Iterator<String> it=english.keys();it.hasNext();){String key=it.next();if(key.contains("{0}")&&key.length()>=12)messageTemplates.add(new MessageTemplate(key));}messageTemplates.sort((a,b)->Integer.compare(b.key.length(),a.key.length()));}return messageTemplates;}
    static void localizeMessages(Context c,JSONObject data){for(String key:new String[]{"error","message","warning"}){Object value=data.opt(key);if(value instanceof String)try{data.put(key,message(c,(String)value));}catch(JSONException ignored){}}}
}
