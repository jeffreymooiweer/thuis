package nl.thuis.launcher;

import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

public final class IptvGuideTest {
    static int checks;static void check(boolean value){checks++;if(!value)throw new AssertionError("IPTV guide assertion "+checks);}
    interface Work{void run()throws Exception;}
    static void rejects(Work action)throws Exception{try{action.run();throw new AssertionError("Expected rejection");}catch(IOException expected){check(!expected.getMessage().contains("private-password"));}}
    static InputStream bytes(String text){return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));}
    static String programme(String channel,String title){long now=System.currentTimeMillis();DateTimeFormatter f=DateTimeFormatter.ofPattern("yyyyMMddHHmmss Z").withZone(ZoneOffset.UTC);return "<programme channel='"+channel+"' start='"+f.format(Instant.ofEpochMilli(now-1800000))+"' stop='"+f.format(Instant.ofEpochMilli(now+1800000))+"'><title>"+title+"</title></programme>";}
    public static void main(String[] args)throws Exception {
        JSONObject before=new JSONObject().put("type","xtream").put("url","https://provider.test").put("user","user +").put("password","private-password").put("categoryIds",new JSONArray("[103,104]"));
        check(IptvSettings.mode(before).equals("auto"));check(IptvSettings.agent(before,true).equals(IptvSettings.DEFAULT_AGENT));
        JSONObject saved=IptvSettings.update(before,new JSONObject().put("userAgent","IPTVSmartersPro").put("epgUserAgent","EPG-reader").put("epgMode","xmltv").put("epgOffsetMinutes",60).put("epgRefreshHours",3));
        check(saved.getJSONArray("categoryIds").length()==2&&saved.getString("password").equals(before.getString("password")));check(!before.has("userAgent"));check(IptvSettings.agent(saved,true).equals("EPG-reader"));check(IptvSettings.agent(saved,false).equals("IPTVSmartersPro"));
        check(IptvSettings.xmltvUrl(saved).contains("username=user+%2B"));check(!IptvSettings.publicSettings(saved).toString().contains("private-password"));
        saved=IptvSettings.update(saved,new JSONObject().put("epg","https://guide.test/feed.xml?key=private-password"));
        check(IptvSettings.publicSettings(saved).getBoolean("epgConfigured"));check(!IptvSettings.publicSettings(saved).toString().contains("private-password"));
        check(IptvSettings.update(saved,new JSONObject().put("epg","")).getString("epg").equals(saved.getString("epg")));check(!IptvSettings.update(saved,new JSONObject().put("clearEpg",true)).has("epg"));
        for(JSONObject bad:new JSONObject[]{new JSONObject().put("userAgent","bad\r\nInjected: yes"),new JSONObject().put("epg","file:///private-password"),new JSONObject().put("epgRefreshHours",0),new JSONObject().put("epgOffsetMinutes",721),new JSONObject().put("epgMode","broken")})rejects(()->IptvSettings.update(before,bad));
        LiveTvData.Channel channel=new LiveTvData.Channel("source","one","One","1","NL","873","",false).metadata("npo1.nl","NL","");
        LiveTvData.Channel second=new LiveTvData.Channel("source","two","Two","2","NL","874","",false).metadata("npo2.nl","NL","");
        String doc="<tv>"+programme("npo1.nl","News &amp; weather")+programme("npo2.nl","Second")+"</tv>";
        JSONArray rows=LiveTvData.xmltv(bytes(doc),Arrays.asList(channel),0,Long.MAX_VALUE);check(rows.length()==1);check(rows.getJSONObject(0).getString("channel").equals(channel.id));
        long start=rows.getJSONObject(0).getLong("start");check(IptvSettings.shift(rows,saved).getJSONObject(0).getLong("start")==start+3600000);check(rows.getJSONObject(0).getLong("start")==start);
        JSONArray fallback=LiveTvData.xmltv(bytes(doc),Arrays.asList(channel,second),0,Long.MAX_VALUE);check(IptvSettings.supplement(rows,fallback).length()==2);
        for(String bad:new String[]{"<html>Provider error</html>","<!DOCTYPE tv [<!ENTITY x SYSTEM 'file:///secret'>]><tv/>","<tv><programme>"}){boolean rejected=false;try{LiveTvData.xmltv(bytes(bad),Arrays.asList(channel),0,Long.MAX_VALUE);}catch(Exception e){rejected=true;}check(rejected);}
        for(String header:new String[]{"<!DOCTYPE tv SYSTEM \"xmltv.dtd\">","<!DOCTYPE tv PUBLIC '-//XMLTV//DTD XMLTV 1.0//EN' 'https://invalid.test/never-fetch.dtd'>","<!DOCTYPE tv>","<?xml version='1.0'?><!-- harmless <!DOCTYPE note> --><!DOCTYPE tv SYSTEM 'xmltv.dtd'>"})check(LiveTvData.xmltv(bytes(header+doc),Arrays.asList(channel),0,Long.MAX_VALUE).length()==1);
        boolean entityRejected=false;try{LiveTvData.xmltv(bytes("<!DOCTYPE tv [<!ENTITY x 'expansion'>]><tv/>"),Arrays.asList(channel),0,Long.MAX_VALUE);}catch(Exception e){entityRejected=true;}check(entityRejected);
        File dir=Files.createTempDirectory("guide-cache-test").toFile();AtomicInteger downloads=new AtomicInteger();XmlTvGuide cache=new XmlTvGuide(dir,"secret scope",LiveTvDiskCache.PLAIN);
        XmlTvGuide.Download get=()->{downloads.incrementAndGet();return bytes(doc);};
        check(cache.guide(Arrays.asList(channel),3600000,false,get).length()==1);check(downloads.get()==1);
        check(cache.guide(Arrays.asList(second),3600000,false,get).length()==1&&downloads.get()==1);
        XmlTvGuide restarted=new XmlTvGuide(dir,"secret scope",LiveTvDiskCache.PLAIN);check(restarted.guide(Arrays.asList(channel),3600000,false,get).length()==1&&downloads.get()==1);
        restarted.invalidate();check(restarted.guide(Arrays.asList(channel),3600000,false,()->bytes("<html>DB failed</html>")).length()==1);check(!restarted.warning.isEmpty());
        ExecutorService pool=Executors.newFixedThreadPool(3);cache.invalidate();List<Future<Integer>> jobs=new ArrayList<>();for(int i=0;i<3;i++)jobs.add(pool.submit(()->cache.guide(Arrays.asList(channel),3600000,false,get).length()));for(Future<Integer> f:jobs)check(f.get()==1);check(downloads.get()==2);pool.shutdown();
        // A valid matching programme after >16 MB of unrelated metadata is not lost or fully buffered.
        String filler="<programme channel='unrelated'><desc>"+String.join("",Collections.nCopies(3000,"x"))+"</desc></programme>";
        Enumeration<InputStream> parts=new Enumeration<InputStream>(){int i;public boolean hasMoreElements(){return i<6002;}public InputStream nextElement(){int n=i++;return bytes(n==0?"<tv>":n==6001?programme("npo1.nl","Late programme")+"</tv>":filler);}};
        check(LiveTvData.xmltv(new SequenceInputStream(parts),Arrays.asList(channel),0,Long.MAX_VALUE).getJSONObject(0).getString("title").equals("Late programme"));
        rejects(()->{try(InputStream in=XmlTvGuide.bounded(bytes("12345"),4,System.currentTimeMillis()+1000)){while(in.read()!=-1){}}});
        cache.remove();for(File f:dir.listFiles())f.delete();dir.delete();System.out.println("IPTV settings and streaming XMLTV: "+checks+" checks passed.");
    }
}
