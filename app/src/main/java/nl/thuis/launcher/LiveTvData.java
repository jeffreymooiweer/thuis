package nl.thuis.launcher;

import org.json.*;
import java.io.*;
import java.net.URI;
import java.security.MessageDigest;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.*;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.*;
import org.xml.sax.ext.DefaultHandler2;

/** Pure data parsing. Stream addresses never form part of a public channel. */
final class LiveTvData {
    static final int MAX_CHANNELS=5000, MAX_PROGRAMS=16000;
    static String clean(String s,int max){s=s==null?"":s.replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]","").trim();return s.length()>max?s.substring(0,max):s;}
    private static final char[] HEX="0123456789abcdef".toCharArray();
    static String hash(String value){
        try{
            byte[] digest=MessageDigest.getInstance("SHA-256").digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            char[] id=new char[32];
            for(int i=0;i<16;i++){int b=digest[i]&255;id[i*2]=HEX[b>>>4];id[i*2+1]=HEX[b&15];}
            return new String(id);
        }catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    static String url(String value) throws IOException {
        try{URI u=new URI(value.trim());if(!Arrays.asList("http","https").contains(u.getScheme())||u.getHost()==null||u.getRawUserInfo()!=null||u.getFragment()!=null||value.length()>4096)throw new Exception();return u.toASCIIString();}
        catch(Exception e){throw new IOException("Use a complete HTTP or HTTPS address without a username in the URL.");}
    }
    static boolean sameOrigin(String a,String b){try{URI x=new URI(a),y=new URI(b);return x.getScheme().equals(y.getScheme())&&x.getHost().equalsIgnoreCase(y.getHost())&&port(x)==port(y);}catch(Exception e){return false;}}
    private static int port(URI u){return u.getPort()>=0?u.getPort():"https".equals(u.getScheme())?443:80;}
    static final class Channel {
        final String source,id,title,number,group,tvg,stream,logo,categoryId;final boolean drm;
        String tunerStationKey="", tunerType=""; boolean uniqueTunerName;
        String epgId="",country="",language="",variantId="",lineupId="",lineupNumber="";
        List<Channel> variants=Collections.emptyList();
        Set<String> aliases=new LinkedHashSet<>();
        Set<String> groups=new LinkedHashSet<>();
        Channel(String source,String key,String title,String number,String group,String tvg,String stream,boolean drm){this(source,key,title,number,group,tvg,stream,drm,"");}
        Channel(String source,String key,String title,String number,String group,String tvg,String stream,boolean drm,String logo){this(source,key,title,number,group,tvg,stream,drm,logo,"");}
        Channel(String source,String key,String title,String number,String group,String tvg,String stream,boolean drm,String logo,String categoryId){this.categoryId=categoryId;this.logo=logo;this.source=source;this.id=hash(source+":"+key);this.title=clean(title,180);this.number=clean(number,16);this.group=clean(group,100);if(!this.group.isEmpty())groups.add(this.group);this.tvg=clean(tvg,240);this.stream=stream;this.drm=drm;}
        Channel metadata(String epg,String country,String language){this.epgId=clean(epg,240);this.country=clean(country,80);this.language=clean(language,80);return this;}
        Channel(Channel c){source=c.source;id=c.id;title=c.title;number=c.number;group=c.group;tvg=c.tvg;stream=c.stream;logo=c.logo;categoryId=c.categoryId;drm=c.drm;epgId=c.epgId;country=c.country;language=c.language;variantId=c.variantId;lineupId=c.lineupId;lineupNumber=c.lineupNumber;variants=c.variants;aliases=new LinkedHashSet<>(c.aliases);groups=new LinkedHashSet<>(c.groups);}
        String displayNumber(){return lineupNumber.isEmpty()?number:lineupNumber;}
        String browseId(){return lineupId.isEmpty()?categoryId:lineupId;}
        List<Channel> members(){return variants.isEmpty()?Collections.singletonList(this):variants;}
        boolean matches(String value){return id.equals(value)||aliases.contains(value);}
        JSONObject publicJson() throws JSONException{return new JSONObject().put("id",id).put("sourceId",source).put("title",title).put("number",displayNumber()).put("providerNumber",number).put("country",ChannelVariants.country(country)).put("language",language).put("group",group).put("groups",new JSONArray(groups)).put("categoryId",browseId()).put("providerCategoryId",categoryId).put("canPlay",!drm&&!stream.isEmpty()).put("drm",drm).put("logo",logo.isEmpty()?"":"https://thuis.local/live-art/"+source+"/"+id).put("variantCount",members().size()).put("selectedVariantId",variantId.isEmpty()?id:variantId).put("aliases",new JSONArray(aliases));}
    }
    static List<Channel> playlist(String text,String source,String base) throws IOException {
        List<Channel> out=new ArrayList<>();Map<String,String> attrs=new HashMap<>();String title="",group="";boolean info=false;
        Pattern attr=Pattern.compile("([\\w-]+)\\s*=\\s*\"([^\"]*)\"");Map<String,Channel> seen=new HashMap<>();Set<String> channelKeys=new HashSet<>();
        String[] lines=text.replace("\uFEFF","").split("\\r?\\n");if(lines.length==0||!lines[0].trim().startsWith("#EXTM3U"))throw new IOException("This address does not contain an M3U playlist.");
        for(String raw:lines){String line=raw.trim();if(line.length()>8192)continue;
            if(line.startsWith("#EXTINF:")){attrs.clear();Matcher m=attr.matcher(line);while(m.find())attrs.put(m.group(1).toLowerCase(Locale.ROOT),m.group(2));int comma=commaOutsideQuotes(line);title=comma>=0?line.substring(comma+1):attrs.getOrDefault("tvg-name","");info=true;group=attrs.getOrDefault("group-title","");}
            else if(line.startsWith("#EXTGRP:"))group=line.substring(8);
            else if(!line.isEmpty()&&!line.startsWith("#")&&info){info=false;try{String stream=url(new URI(base).resolve(line).toString());String tvg=attrs.getOrDefault("tvg-id","");if(seen.containsKey(tvg+":"+stream)){if(!group.isEmpty())seen.get(tvg+":"+stream).groups.add(clean(group,100));continue;}String key=tvg.isEmpty()?"url:"+stream:"tvg:"+tvg;if(!channelKeys.add(key))key+=":"+hash(stream);out.add(new Channel(source,key,title.isEmpty()?attrs.getOrDefault("tvg-name","Channel "+(out.size()+1)):title,attrs.getOrDefault("tvg-chno",String.valueOf(out.size()+1)),group,tvg,stream,false,safeLogo(base,attrs.getOrDefault("tvg-logo",""))).metadata(tvg,attrs.getOrDefault("tvg-country",""),attrs.getOrDefault("tvg-language","")));seen.put(tvg+":"+stream,out.get(out.size()-1));}catch(Exception ignored){}if(out.size()>=MAX_CHANNELS)break;}
        }return out;
    }
    private static String safeLogo(String base,String value){try{return value.isEmpty()?"":url(new URI(base).resolve(value).toString());}catch(Exception e){return "";}}
    private static int commaOutsideQuotes(String s){boolean quoted=false;for(int i=0;i<s.length();i++){if(s.charAt(i)=='"')quoted=!quoted;if(s.charAt(i)==','&&!quoted)return i;}return -1;}
    static List<Channel> hdhomerun(JSONArray rows,String source) throws Exception {
        List<Channel> out=new ArrayList<>();Set<String> seen=new HashSet<>();for(int i=0;i<Math.min(MAX_CHANNELS,rows.length());i++){JSONObject r=rows.optJSONObject(i);if(r==null)continue;try{String stream=url(r.optString("URL")),number=r.optString("GuideNumber",String.valueOf(i+1));boolean drm=r.optInt("DRM")==1||r.optString("Tags").toLowerCase(Locale.ROOT).contains("drm");if(seen.add(number))out.add(new Channel(source,number,r.optString("GuideName","Channel "+number),number,"",number,stream,drm));}catch(IOException ignored){}}return out;
    }
    static List<Channel> tvheadend(JSONArray rows,String source,String base) throws Exception {
        List<Channel> out=new ArrayList<>();if(rows==null)return out;for(int i=0;i<Math.min(MAX_CHANNELS,rows.length());i++){JSONObject r=rows.optJSONObject(i);if(r==null||!r.optBoolean("enabled",true))continue;String uuid=r.optString("uuid");if(!uuid.matches("[a-fA-F0-9]{32}"))continue;out.add(new Channel(source,uuid,r.optString("name","Channel"),r.optString("number",String.valueOf(i+1)),"",uuid,base+"/stream/channel/"+uuid,false,safeLogo(base,r.optString("icon"))));}return out;
    }
    private static final Pattern XML_TIME=Pattern.compile("^(\\d{14})(?:\\s*([+-]\\d{4}|Z))?.*$");
    private static final DateTimeFormatter XML_DATE=DateTimeFormatter.ofPattern("yyyyMMddHHmmss",Locale.ROOT);
    static long xmlTime(String input){try{String s=input.trim();Matcher m=XML_TIME.matcher(s);if(!m.matches())return 0;LocalDateTime t=LocalDateTime.parse(m.group(1),XML_DATE);String z=m.group(2);ZoneOffset offset=z==null||z.equals("Z")?ZoneOffset.UTC:ZoneOffset.of(z);return t.toInstant(offset).toEpochMilli();}catch(Exception e){return 0;}}
    static JSONArray xmltv(byte[] data,List<Channel> channels,long from,long to) throws Exception {return xmltv(new ByteArrayInputStream(data),channels,from,to);}
    /** Ignore a plain XMLTV document declaration without loading its external DTD. Internal subsets stay forbidden. */
    static InputStream xmltvDocument(InputStream data)throws IOException {
        byte[] head=new byte[65536];int length=0,n;while(length<head.length&&(n=data.read(head,length,head.length-length))!=-1){if(n==0)continue;length+=n;}
        String text=new String(head,0,length,java.nio.charset.StandardCharsets.ISO_8859_1);int at=text.startsWith("ï»¿")?3:0;boolean declared=false;
        while(at<length){while(at<length&&Character.isWhitespace(text.charAt(at)))at++;
            if(text.startsWith("<?",at)){int end=text.indexOf("?>",at+2);if(end<0)break;at=end+2;continue;}
            if(text.startsWith("<!--",at)){int end=text.indexOf("-->",at+4);if(end<0)break;at=end+3;continue;}
            if(!text.startsWith("<!DOCTYPE",at))break;
            int end=at+9;char quote=0;for(;end<length;end++){char c=text.charAt(end);if(quote!=0){if(c==quote)quote=0;}else if(c=='\''||c=='"')quote=c;else if(c=='[')throw new IOException("The guide contains unsupported XML entities.");else if(c=='>')break;}
            if(end==length||declared)throw new IOException("The guide contains an invalid document declaration.");
            String literal="(?:\"[^\"]*\"|'[^']*')";
            if(!text.substring(at,end+1).matches("<!DOCTYPE\\s+tv(?:\\s+(?:SYSTEM\\s+"+literal+"|PUBLIC\\s+"+literal+"\\s+"+literal+"))?\\s*>"))throw new IOException("The guide contains an invalid document declaration.");
            for(int i=at;i<=end;i++)if(head[i]!='\n'&&head[i]!='\r')head[i]=' ';declared=true;at=end+1;
        }
        return new SequenceInputStream(new ByteArrayInputStream(head,0,length),data);
    }
    static JSONArray xmltv(InputStream data,List<Channel> channels,long from,long to) throws Exception {
        return xmltv(data,channels,from,to,null);
    }
    static JSONArray xmltv(InputStream data,List<Channel> channels,long from,long to,XmlTvStations stations) throws Exception {
        Map<String,List<Channel>> mapping=new HashMap<>();for(Channel c:channels){String key=c.epgId.isEmpty()?c.tvg:c.epgId;if(!key.isEmpty())mapping.computeIfAbsent(key,k->new ArrayList<>()).add(c);}
        JSONArray out=new JSONArray();SAXParserFactory f=SAXParserFactory.newInstance();f.setNamespaceAware(false);f.setFeature("http://xml.org/sax/features/external-general-entities",false);f.setFeature("http://xml.org/sax/features/external-parameter-entities",false);
        XMLReader reader=f.newSAXParser().getXMLReader();reader.setEntityResolver((publicId,systemId)->{throw new SAXException("External XML content is not allowed.");});
        DefaultHandler2 handler=new DefaultHandler2(){String stationId, stationLabel; boolean readingName; StringBuilder stationText; boolean root;public void startDTD(String name,String publicId,String systemId)throws SAXException{throw new SAXException("The guide contains unsupported XML entities.");}String channel="",field="",title="",summary="",subtitle="",episode="",category="",rating="",episodeSystem="",art="",year="",language="",episodeNs="",imageType="",imageOrientation="";long start,end;StringBuilder content=new StringBuilder();boolean active,inRating,inCredits;
            public void startElement(String uri,String local,String q,Attributes a)throws SAXException{if(!root){root=true;if(!q.equals("tv"))throw new SAXException("This address does not contain an XMLTV guide.");}
                if(stations!=null && q.equals("channel")){stationId=a.getValue("id");stationLabel="";}
                if(stationId!=null && q.equals("display-name")){readingName=true;stationText=new StringBuilder();}
                if(q.equals("programme")){channel=a.getValue("channel");active=mapping.containsKey(channel)&&out.length()<MAX_PROGRAMS;if(active){start=xmlTime(String.valueOf(a.getValue("start")));end=xmlTime(String.valueOf(a.getValue("stop")));active=end>from&&start<to&&end>start;}title="";summary="";subtitle="";episode="";category="";rating="";art="";year="";language="";episodeNs="";inRating=false;inCredits=false;}if(active&&q.equals("credits"))inCredits=true;if(active&&q.equals("icon")&&!inRating&&!inCredits&&art.isEmpty())art=safeLogo("",String.valueOf(a.getValue("src")));if(active&&q.equals("rating"))inRating=true;if(active&&!inCredits&&(q.equals("title")||q.equals("desc")||q.equals("sub-title")||q.equals("category")||q.equals("date")||(q.equals("image")&&!inRating)||q.equals("episode-num")||(inRating&&q.equals("value")))){field=q;content.setLength(0);if(q.equals("title")&&title.isEmpty()&&a.getValue("lang")!=null)language=clean(a.getValue("lang"),20);if(q.equals("image")){imageType=String.valueOf(a.getValue("type"));imageOrientation=String.valueOf(a.getValue("orient"));}if(q.equals("episode-num"))episodeSystem=String.valueOf(a.getValue("system"));}}
            public void characters(char[] c,int start,int length){
                if(readingName && stationText.length()<180)stationText.append(c,start,Math.min(length,180-stationText.length()));
                if(active&&!field.isEmpty()&&content.length()<2400)content.append(c,start,Math.min(length,2400-content.length()));}
            public void endElement(String uri,String local,String q) throws SAXException {
                if(readingName && q.equals("display-name")){String label=clean(stationText.toString(),180);if(!label.isEmpty()){stations.add(stationId,label);if(stationLabel.isEmpty())stationLabel=label;}readingName=false;}
                if(stationId!=null && q.equals("channel")){if(stationLabel.isEmpty())stations.add(stationId,stationId);stationId=null;}
                if(active&&q.equals(field)){if(q.equals("title")&&title.isEmpty())title=clean(content.toString(),200);if(q.equals("desc")&&summary.isEmpty())summary=clean(content.toString(),2000);if(q.equals("sub-title")&&subtitle.isEmpty())subtitle=clean(content.toString(),200);if(q.equals("date")&&year.isEmpty()&&content.toString().matches("[0-9]{4}.*"))year=content.toString().substring(0,4);if(q.equals("category")&&category.isEmpty())category=clean(content.toString(),100);if(q.equals("value")&&rating.isEmpty())rating=clean(content.toString(),40);if(q.equals("episode-num")&&episodeSystem.equals("onscreen"))episode=clean(content.toString(),80);if(q.equals("episode-num")&&episodeSystem.equals("xmltv_ns"))episodeNs=clean(content.toString(),80);if(q.equals("image")&&(art.isEmpty()||imageType.equals("backdrop")||imageOrientation.equals("L"))){String url=safeLogo("",content.toString().trim());if(!url.isEmpty())art=url;}field="";}if(q.equals("rating"))inRating=false;if(q.equals("credits"))inCredits=false;if(q.equals("programme")){if(active)try{for(Channel c:mapping.get(channel))if(out.length()<MAX_PROGRAMS)out.put(episodeMetadata(program(c.id,title,summary,start,end).put("subtitle",subtitle).put("episode",episode).put("category",category).put("rating",rating).put("art",art).put("year",year).put("language",language),episodeNs.isEmpty()?"onscreen":"xmltv_ns",episodeNs.isEmpty()?episode:episodeNs));}catch(Exception e){throw new SAXException(e);}active=false;field="";}}
        };reader.setContentHandler(handler);reader.setErrorHandler(handler);reader.setProperty("http://xml.org/sax/properties/lexical-handler",handler);reader.parse(new InputSource(xmltvDocument(data)));return out;
    }
    static JSONObject episodeMetadata(JSONObject p,String system,String text)throws Exception {
        if(system.equals("xmltv_ns")){String[] parts=text.split("\\.",-1);if(parts.length>=2){for(int i=0;i<2;i++){String n=parts[i].trim().split("/",-1)[0].trim();if(n.matches("[0-9]{1,4}"))p.put(i==0?"seasonNumber":"episodeNumber",Integer.parseInt(n)+1);}}}
        else{java.util.regex.Matcher m=java.util.regex.Pattern.compile("(?i)S([0-9]{1,3})\\s*E([0-9]{1,4})").matcher(text);if(m.find())p.put("seasonNumber",Integer.parseInt(m.group(1))).put("episodeNumber",Integer.parseInt(m.group(2)));}return p;
    }
    static JSONObject program(String channel,String title,String summary,long start,long end) throws JSONException {return new JSONObject().put("id",hash(channel+":"+start)).put("channel",channel).put("title",clean(title,200)).put("summary",clean(summary,2000)).put("start",start).put("end",end);}
    static JSONArray tvhPrograms(JSONArray raw,List<Channel> channels,long from,long to) throws Exception {Map<String,String> ids=new HashMap<>();for(Channel c:channels)ids.put(c.tvg,c.id);JSONArray out=new JSONArray();if(raw!=null)for(int i=0;i<Math.min(MAX_PROGRAMS,raw.length());i++){JSONObject p=raw.optJSONObject(i);if(p==null)continue;String ch=ids.get(p.optString("channelUuid"));long start=p.optLong("start")*1000,end=p.optLong("stop")*1000;if(ch!=null&&end>from&&start<to&&end>start)out.put(program(ch,p.optString("title"),p.optString("description",p.optString("summary")),start,end).put("subtitle",clean(p.optString("subtitle"),200)).put("episode",clean(p.optString("episodeOnscreen"),80)).put("eventId",p.optLong("eventId")).put("art",safeLogo("",p.optString("image"))));}return out;}
}
