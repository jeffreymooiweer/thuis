package nl.thuis.launcher;

import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;

/** A bounded link-preview lookup, not a broadcast guide or an authenticated provider API. */
final class DutchProgrammeArtwork {
    interface Pages { JSONObject get(String url) throws Exception; }
    private final Pages pages;
    DutchProgrammeArtwork(Pages pages){this.pages=pages;}
    private static final String NPO="https://npo.nl/start/serie/",KIJK="https://www.kijk.nl/programmas/",GUIDE="https://www.tvgids.nl/";
    private static final Map<String,String> GUIDE_PAGES=new LinkedHashMap<>();
    static {
        GUIDE_PAGES.put("RTL Nieuws","nieuws-actualiteiten/rtl-nieuws/lineair");
        GUIDE_PAGES.put("RTL Weer","nieuws-actualiteiten/rtl-weer/lineair");
        GUIDE_PAGES.put("EditieNL","nieuws-actualiteiten/editienl/lineair");
        GUIDE_PAGES.put("RTL Boulevard","amusement/rtl-boulevard/lineair");
        GUIDE_PAGES.put("BEAU","amusement/beau/lineair");
        GUIDE_PAGES.put("Hitster","amusement/hitster/lineair");
        GUIDE_PAGES.put("Nederlands Domste","amusement/nederlands-domste/lineair");
        GUIDE_PAGES.put("Bureau Groningen","informatief/bureau-groningen/lineair");
        GUIDE_PAGES.put("L1 Nieuws","nieuws-actualiteiten/l1-nieuws/lineair");
    }
    static final class Candidate {
        final String url,title,source;
        Candidate(String url,String title,String source){this.url=url;this.title=title;this.source=source;}
    }
    static Candidate candidate(JSONObject programme){
        String country=programme.optString("country");
        if((!country.isEmpty()&&!country.equalsIgnoreCase("NL"))||ProgrammeMetadata.movie(programme))return null;
        String channel=ProgrammeMetadata.channelKey(programme.optString("channelTitle")).replaceFirst("^(netherlands|nederland|nl)","");
        List<String> terms=ProgrammeMetadata.queries(programme);if(terms.isEmpty())return null;
        String title=terms.get(terms.size()-1).replaceFirst("(?iu)\\s*(?:[-–:]\\s*)?\\d{1,2}[.:]\\d{2}\\s*(?:uur)?$","").trim();
        String key=HomeTvData.titleKey(title);
        if(channel.matches("npo[123]|npozapp|npozappelin|nponieuws|npo1extra|npo2extra")){
            if(key.matches("nosjournaal(?:laat|metgebarentaal)?"))title="NOS Journaal";
            if(key.equals("nosstudiosportvoetbal"))title="NOS Studio Sport";
            if(key.equals("firstdatesnederland"))title="First Dates";
            String slug=slug(title);if(slug.isEmpty())return null;
            return new Candidate(NPO+slug,title,"NPO Start");
        }
        if(channel.matches("sbs[69]|net5|veronica")){
            // Keep the explicit edition when the EPG provides it; generic searches use the series artwork.
            String raw=ProgrammeMetadata.clean(programme.optString("title"));
            if(HomeTvData.titleKey(raw).matches("hartvannederland(?:late|vroege|ochtend)editie"))title=raw;
            else if(key.equals("hartvannederland"))title="Hart van Nederland - Late Editie";
            String slug=slug(title);if(slug.isEmpty())return null;
            return new Candidate(KIJK+slug,title,"KIJK / Talpa");
        }
        if(channel.matches("rtl[4578z]")||channel.matches("l1|l1tv|l1televisie|tvlimburg")&&key.equals("l1nieuws"))for(Map.Entry<String,String> entry:GUIDE_PAGES.entrySet()){
            if(channel.startsWith("rtl")&&entry.getKey().equals("L1 Nieuws"))continue;
            if(key.equals(HomeTvData.titleKey(entry.getKey())))return new Candidate(GUIDE+entry.getValue(),entry.getKey(),"TVgids.nl");
        }
        return null;
    }
    private static String slug(String title){String s=Normalizer.normalize(title,Normalizer.Form.NFKD).replaceAll("\\p{M}","").toLowerCase(Locale.ROOT).replaceAll("['’!]","").replaceAll("[^a-z0-9]+","-").replaceAll("^-|-$","");return s.length()>=2&&s.length()<=100?s:"";}
    JSONObject resolve(JSONObject programme)throws Exception{
        Candidate c=candidate(programme);if(c==null)return null;JSONObject page=pages.get(c.url);if(page==null)return null;
        String canonical=page.optString("canonical");if(!canonical.isEmpty()&&!samePage(c.url,canonical))return null;
        JSONArray titles=page.optJSONArray("titles");boolean matched=false;
        for(int i=0;titles!=null&&i<titles.length();i++){
            String title=titles.optString(i).replaceFirst("(?iu)\\s*\\|\\s*NPO Start\\s*$","").trim();
            if(HomeTvData.titleKey(title).equals(HomeTvData.titleKey(c.title)))matched=true;
        }
        String art=page.optString("image");if(!matched||!imageForPage(c.url,art))return null;
        int w=page.optInt("width"),h=page.optInt("height");if(w>0&&h>0&&(w<320||h<160||w/(double)h<1.3||w/(double)h>2.5))return null;
        return new JSONObject().put("art",art).put("artKind","programme").put("metadataSource",c.source).put("metadataUrl",c.url);
    }
    static boolean allowedPage(String value){
        if(value==null||value.length()>300)return false;
        if(value.matches("https://npo\\.nl/start/serie/[a-z0-9-]{2,100}(?:/afleveringen)?/?"))return true;
        if(value.matches("https://www\\.kijk\\.nl/programmas/[a-z0-9-]{2,100}/?"))return true;
        for(String path:GUIDE_PAGES.values())if(sameGuidePath(value,GUIDE+path))return true;
        return false;
    }
    private static String pageKey(String value){return value.replaceFirst("/(?:afleveringen|lineair)/?$","").replaceFirst("/$","");}
    private static boolean sameGuidePath(String a,String b){return a!=null&&pageKey(a).equals(pageKey(b));}
    static boolean samePage(String a,String b){return allowedPage(b)&&pageKey(a).equals(pageKey(b));}
    static boolean image(String value){
        try{URI u=new URI(value);String host=u.getHost();return value.length()<=4096&&"https".equals(u.getScheme())&&u.getRawUserInfo()==null&&u.getPort()==-1&&u.getFragment()==null&&u.getPath()!=null&&u.getPath().length()>5&&Arrays.asList("assets-start.npo.nl","picture-cdn.metadatahub.npox.nl","images.talpa.digital","tvgidsassets.nl").contains(host);}
        catch(Exception e){return false;}
    }
    private static boolean imageForPage(String page,String image){
        if(!image(image))return false;
        String host=URI.create(image).getHost();return page.startsWith(NPO)?host.equals("assets-start.npo.nl")||host.equals("picture-cdn.metadatahub.npox.nl"):page.startsWith(KIJK)?host.equals("images.talpa.digital"):page.startsWith(GUIDE)&&host.equals("tvgidsassets.nl");
    }
    private static final Pattern ATTR=Pattern.compile("([a-zA-Z_:][a-zA-Z0-9_:.-]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))");
    static JSONObject preview(String html)throws Exception{
        // Do not parse scripts, embedded application state, programme lists, videos or account information.
        String clean=html.replaceAll("(?is)<script\\b[^>]*>.*?(?:</script\\s*>|$)","").replaceAll("(?s)<!--.*?(?:-->|$)","");
        Map<String,String> meta=new LinkedHashMap<>();Matcher tags=Pattern.compile("(?is)<meta\\b[^>]*>").matcher(clean);
        while(tags.find()){
            Map<String,String> attrs=new HashMap<>();Matcher a=ATTR.matcher(tags.group());while(a.find())attrs.put(a.group(1).toLowerCase(Locale.ROOT),decode(a.group(2)!=null?a.group(2):a.group(3)!=null?a.group(3):a.group(4)));
            String name=attrs.getOrDefault("property",attrs.getOrDefault("name","")).toLowerCase(Locale.ROOT);if(!meta.containsKey(name))meta.put(name,attrs.getOrDefault("content",""));
        }
        JSONArray titles=new JSONArray();String og=meta.getOrDefault("og:title","");if(!og.isEmpty())titles.put(og);
        Matcher text=Pattern.compile("(?is)<(h1|title)\\b[^>]*>(.*?)</\\1\\s*>").matcher(clean);while(text.find()&&titles.length()<6)titles.put(decode(text.group(2).replaceAll("<[^>]*>","")));
        return new JSONObject().put("titles",titles).put("image",meta.getOrDefault("og:image",meta.getOrDefault("og:image:secure_url","")))
            .put("canonical",meta.getOrDefault("og:url","")).put("width",integer(meta.get("og:image:width"))).put("height",integer(meta.get("og:image:height")));
    }
    private static int integer(String value){try{return Integer.parseInt(value);}catch(Exception e){return 0;}}
    private static String decode(String value){
        Matcher m=Pattern.compile("&#(x[0-9a-fA-F]+|[0-9]+);").matcher(value);StringBuffer b=new StringBuffer();
        while(m.find()){try{String n=m.group(1);int cp=Integer.parseInt(n.startsWith("x")?n.substring(1):n,n.startsWith("x")?16:10);m.appendReplacement(b,Matcher.quoteReplacement(new String(Character.toChars(cp))));}catch(Exception e){m.appendReplacement(b,Matcher.quoteReplacement(m.group()));}}m.appendTail(b);
        return ProgrammeMetadata.clean(b.toString());
    }
    static JSONObject fetch(String requested)throws Exception{
        if(!allowedPage(requested))throw new IOException("Unsupported programme page");String address=requested;
        for(int redirects=0;redirects<3;redirects++){
            HttpURLConnection c=(HttpURLConnection)new URL(address).openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(2500);c.setReadTimeout(3500);
            c.setRequestProperty("User-Agent","Home-Android-TV/0.7 (programme link preview)");c.setRequestProperty("Accept","text/html");c.setRequestProperty("Accept-Language","nl-NL,nl;q=0.9");
            try{int code=c.getResponseCode();if(code==404||code==410||code==403||code==401)return new JSONObject();
                if(code==301||code==302||code==307||code==308){String location=c.getHeaderField("Location");if(location==null)return new JSONObject();String next=new URL(new URL(address),location).toString();if(!samePage(requested,next))return new JSONObject();address=next;continue;}
                if(code!=200)throw new IOException("Programme page temporarily unavailable");String type=c.getContentType();if(type==null||!type.toLowerCase(Locale.ROOT).contains("text/html"))return new JSONObject();
                try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                    byte[] b=new byte[8192];int n;while(out.size()<750000&&(n=in.read(b,0,Math.min(b.length,750000-out.size())))>0)out.write(b,0,n);
                    return preview(new String(out.toByteArray(),StandardCharsets.UTF_8));
                }
            }finally{c.disconnect();}
        }return new JSONObject();
    }
}
