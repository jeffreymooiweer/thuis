package nl.thuis.launcher;

import org.json.*;
import org.jsoup.Jsoup;
import org.jsoup.nodes.*;
import org.jsoup.select.Elements;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/** Read-only adapter for APKMirror's public HTML. No remote markup or script reaches the UI. */
final class ApkMirrorData {
    static final String ORIGIN="https://www.apkmirror.com";
    static String pageUrl(String raw) {
        try {
            URI u=new URI(ORIGIN+"/").resolve(raw).normalize();
            if(!"https".equals(u.getScheme())||!"www.apkmirror.com".equals(u.getHost())||u.getUserInfo()!=null||u.getPort()!=-1||u.getRawPath().contains("%")||u.getRawPath().contains("\\"))return "";
            if(!u.getPath().equals("/")&&!u.getPath().matches("/apk/[a-zA-Z0-9_+.-]+(/[a-zA-Z0-9_+.-]+){0,5}/?"))return "";
            return u.toASCIIString().split("#",2)[0];
        } catch(Exception e){return "";}
    }
    static String imageUrl(String raw) {
        try {
            URI u=new URI(ORIGIN+"/").resolve(raw);
            if("www.apkmirror.com".equals(u.getHost())&&u.getPath().contains("/ap_resize/")) {
                for(String part:u.getRawQuery().split("&"))if(part.startsWith("src="))return imageUrl(URLDecoder.decode(part.substring(4),"UTF-8"));
            }
            if(!"https".equals(u.getScheme())||u.getUserInfo()!=null||u.getPort()!=-1||!Arrays.asList("www.apkmirror.com","downloadr2.apkmirror.com","download.apkmirror.com").contains(u.getHost()))return "";
            if(!u.getPath().startsWith("/wp-content/uploads/")||!u.getPath().toLowerCase(Locale.ROOT).matches(".*\\.(png|webp|jpg|jpeg)$")||u.getPath().contains("..")||u.getRawPath().contains("%"))return "";
            return new URI(u.getScheme(),null,u.getHost(),-1,u.getPath(),null,null).toASCIIString();
        }catch(Exception e){return "";}
    }
    static boolean downloadUrl(String raw) {
        try {
            URI u=new URI(raw);
            if(!"https".equals(u.getScheme())||u.getPort()!=-1||u.getUserInfo()!=null)return false;
            if("www.apkmirror.com".equals(u.getHost()))return u.getPath().equals("/wp-content/themes/APKMirror/download.php");
            // The exact public APKMirror R2 bucket observed in its signed download redirect.
            // Do not allow arbitrary *.cloudflarestorage.com buckets.
            if("eb5e7388c3df147b74dd2379b7cf8323.r2.cloudflarestorage.com".equals(u.getHost()))return u.getPath().startsWith("/downloadprod/wp-content/uploads/")&&u.getPath().matches(".*\\.(apk|apkm)$")&&!u.getPath().contains("..");
            return Arrays.asList("downloadr2.apkmirror.com","download.apkmirror.com").contains(u.getHost())&&u.getPath().startsWith("/wp-content/uploads/")&&u.getPath().matches(".*\\.(apk|apkm)$")&&!u.getPath().contains("..");
        }catch(Exception e){return false;}
    }
    static String listUrl(String query, boolean tv, int page) {
        try{return ORIGIN+"/?post_type=app_release&searchtype=apk&sortby=date&sort=desc&s="+URLEncoder.encode(query,"UTF-8")+"&page="+Math.max(1,Math.min(page,100))+"&filter=true"+(tv?"&cap%5B%5D=leanback":"");}catch(Exception e){throw new IllegalArgumentException();}
    }
    static String text(Element e){return e==null?"":e.text().trim();}
    static String limited(String value,int limit){return value.length()>limit?value.substring(0,limit):value;}
    static String screenshot(Element img){
        String best=imageUrl(img.attr("src"));int bestWidth=0;
        for(String candidate:img.attr("srcset").split(",")){
            Matcher m=Pattern.compile("^\\s*(https://\\S+)\\s+(\\d+)w\\s*$").matcher(candidate);
            if(m.matches()){int width=Integer.parseInt(m.group(2));String url=imageUrl(m.group(1));if(!url.isEmpty()&&width<=1024&&width>bestWidth){best=url;bestWidth=width;}}
        }return best;
    }
    static String base(String url){Matcher m=Pattern.compile("^(https://www\\.apkmirror\\.com/apk/[^/]+/[^/]+/)").matcher(url);return m.find()?m.group(1):url;}
    static boolean prerelease(String title){return Pattern.compile("(?i)\\b(alpha|beta|canary|nightly|dev preview|rc)(?=\\b|[0-9])").matcher(title).find();}
    static Document document(String html,String url) throws Exception {
        Document d=Jsoup.parse(html,url);
        if(d.selectFirst("#challenge-running, #challenge-form, .cf-error-details")!=null||d.title().matches("(?i).*(Just a moment|Attention Required|Access denied).*"))throw new StoreFailure("blocked");
        return d;
    }
    static JSONObject card(Element row) throws Exception {
        Element a=row.selectFirst(".appRowTitle a[href]");if(a==null)return null;
        String url=pageUrl(a.attr("href"));if(url.isEmpty())return null;
        JSONObject out=new JSONObject().put("url",url).put("appUrl",base(url)).put("title",limited(a.text(),220)).put("developer",limited(text(row.selectFirst(".byDeveloper")).replaceFirst("(?i)^by\\s+",""),120));
        Element img=row.selectFirst("img[src]");out.put("image",imageUrl(img==null?"":img.attr("src")));
        Element info=row.nextElementSibling();if(info!=null&&info.hasClass("infoSlide"))for(Element p:info.select("p")){
            String name=text(p.selectFirst(".infoSlide-name")),value=limited(text(p.selectFirst(".infoSlide-value")),180);
            if(name.equals("Version:"))out.put("version",value);if(name.equals("Uploaded:"))out.put("uploaded",value);if(name.equals("File size:"))out.put("size",value);
        }
        String title=out.getString("title"),version=out.optString("version");
        out.put("name",!version.isEmpty()&&title.endsWith(" "+version)?title.substring(0,title.length()-version.length()-1):title);
        out.put("preview",prerelease(title));out.put("tv",row.selectFirst("[title*=Android TV]")!=null||title.contains("Android TV"));return out;
    }
    static JSONArray cards(Element root,boolean stable) throws Exception {
        JSONArray out=new JSONArray();Set<String> seen=new HashSet<>();if(root==null)return out;
        for(Element row:root.select(".appRow")){
            // Sidebars/related widgets must not leak into a search result list.
            JSONObject item=card(row);if(item==null||stable&&item.optBoolean("preview")||!seen.add(item.optString("appUrl")))continue;
            out.put(item);if(out.length()>=40)break;
        }return out;
    }
    static JSONObject listing(String html,String url,boolean tv,boolean stable) throws Exception {
        Document d=document(html,url);Element main=d.selectFirst("#content");if(main==null)throw new StoreFailure("changed");
        // The main search list precedes sidebar widgets; popular rows come from their named source widget.
        Element first=main.selectFirst(".appRow");Element list=first;
        while(list!=null&&!list.hasClass("listWidget")&&!list.hasClass("searchResults"))list=list.parent();
        if(list==null)list=main.clone();
        if(list!=null&&!list.hasClass("listWidget"))list.select("#sidebar,.listWidget").remove();
        JSONArray items=cards(list,stable);if(tv)for(int i=0;i<items.length();i++)items.getJSONObject(i).put("tv",true);
        JSONObject out=new JSONObject().put("items",items).put("popular",popular(d,stable)).put("sourceUrl",url);
        Element next=d.selectFirst(".wp-pagenavi a.nextpostslink");out.put("hasMore",next!=null);
        if(first==null&&!d.text().matches("(?is).*(no results|no uploads|nothing found|no apps found).*")&&!d.text().contains("No APKs found"))throw new StoreFailure("changed");
        return out;
    }
    static JSONArray popular(Document d,boolean stable) throws Exception {
        for(Element widget:d.select(".listWidget"))if(text(widget.selectFirst(".widgetHeader")).equals("Popular In Last 7 Days"))return cards(widget,stable);
        return new JSONArray();
    }
    static JSONObject detail(String html,String url,int sdk,String[] abis) throws Exception {
        Document d=document(html,url);Element title=d.selectFirst("h1.app-title");if(title==null)throw new StoreFailure("changed");
        JSONObject out=new JSONObject().put("url",url).put("appUrl",base(url)).put("title",limited(title.text(),220)).put("developer",text(d.selectFirst(".dev-title")).replaceFirst("(?i)^by\\s+",""));
        Element header=title.parent().parent(),icon=header.selectFirst("img[src]");out.put("image",imageUrl(icon==null?"":icon.attr("src")));
        Element desc=d.selectFirst("a[name=description]");Element notes=desc==null?null:desc.parent().selectFirst(".notes");String description=text(notes);
        if(notes!=null&&!notes.select("p").isEmpty()){List<String> paragraphs=new ArrayList<>();for(Element p:notes.select("p"))if(!p.text().isEmpty())paragraphs.add(p.text());description=String.join("\n\n",paragraphs);}
        out.put("description",limited(description,6000));
        Element category=d.selectFirst(".play-category");out.put("category",text(category));
        Element play=d.selectFirst("a[href^='https://play.google.com/store/apps/details?id=']");String pkg="";
        if(play!=null){Matcher m=Pattern.compile("[?&]id=([A-Za-z][A-Za-z0-9_.]+)").matcher(play.attr("href"));if(m.find())pkg=m.group(1);}out.put("package",pkg);
        JSONArray shots=new JSONArray();Set<String> seen=new HashSet<>();for(Element img:d.select(".gallery-container img[src]")){String u=screenshot(img);if(!u.isEmpty()&&seen.add(u)){shots.put(u);if(shots.length()==6)break;}}out.put("screenshots",shots);
        JSONArray variants=new JSONArray();for(Element row:d.select(".variants-table .table-row")){
            Elements cells=row.select(".table-cell");Element a=row.selectFirst("a[href*='android-apk-download/']");if(a==null||cells.size()<4)continue;
            String vurl=pageUrl(a.attr("href"));if(vurl.isEmpty())continue;
            String arch=cells.get(1).text(),android=cells.get(2).text(),dpi=cells.get(3).text();int minSdk=androidSdk(android);
            JSONObject v=new JSONObject().put("url",vurl).put("version",a.text()).put("arch",arch).put("android",android).put("dpi",dpi).put("minSdk",minSdk).put("bundle",row.text().contains("BUNDLE")).put("tv",row.selectFirst("[title*=Android TV]")!=null||title.text().contains("Android TV"));
            String reason=minSdk==0?"unknown":minSdk>sdk?"android":!supports(arch,abis)?"arch":"";
            v.put("compatible",reason.isEmpty()).put("reason",reason);variants.put(v);
        }
        out.put("variants",variants);out.put("tv",title.text().contains("Android TV")||header.selectFirst("[title*=Android TV]")!=null||d.selectFirst(".variants-table [title*=Android TV]")!=null);
        // App pages link to releases instead of individual variants.
        JSONArray releases=new JSONArray();for(Element row:d.select(".appRow")){
            JSONObject c=card(row);if(c!=null&&c.optString("appUrl").equals(base(url))&&c.optString("url").contains("-release/")&&!c.optBoolean("preview")){releases.put(c);if(releases.length()>=10)break;}
        }out.put("releases",releases);return out;
    }
    static int androidSdk(String text){Matcher m=Pattern.compile("Android (\\d+)(?:\\.(\\d+))?").matcher(text);if(!m.find())return 0;int major=Integer.parseInt(m.group(1)),minor=m.group(2)==null?0:Integer.parseInt(m.group(2));if(major>=10&&major<=17)return major+19;if(major==9)return 28;if(major==8)return minor==0?26:27;if(major==7)return minor==0?24:25;if(major==6)return 23;if(major==5)return minor==0?21:22;if(major==4)return minor>=4?19:minor==3?18:minor==2?17:16;return 0;}
    static boolean supports(String arch,String[] abis){if(arch.equalsIgnoreCase("universal")||arch.equalsIgnoreCase("noarch"))return true;for(String a:abis)for(String part:arch.split("\\s*\\+\\s*|,\\s*"))if(part.trim().equals(a))return true;return false;}
    static JSONObject downloadSpec(String html,String url) throws Exception {
        Document d=document(html,url);Element button=d.selectFirst("a.downloadButton[href*='/download/?']");if(button==null)throw new StoreFailure("unavailable");
        String landing=pageUrl(button.attr("href"));if(landing.isEmpty())throw new StoreFailure("changed");
        Element safe=d.getElementById("safeDownload");String body=text(safe);int hashes=body.toLowerCase(Locale.ROOT).indexOf("file hashes");
        // The certificate fingerprint is NOT the downloaded file's hash.
        String hash="";if(hashes>=0){Matcher m=Pattern.compile("SHA-256:\\s*([a-fA-F0-9]{64})").matcher(body.substring(hashes));if(m.find())hash=m.group(1).toLowerCase(Locale.ROOT);}
        if(hash.isEmpty())throw new StoreFailure("changed");
        Matcher packageName=Pattern.compile("Package:\\s*([A-Za-z][A-Za-z0-9_.]+)").matcher(d.text());String pkg=packageName.find()?packageName.group(1):"";
        if(pkg.isEmpty())throw new StoreFailure("changed");
        return new JSONObject().put("landing",landing).put("sha256",hash).put("package",pkg).put("bundle",button.text().contains("Bundle"));
    }
    static String fileLink(String html,String url) throws Exception {
        Document d=document(html,url);for(Element a:d.select("a[href]"))try{String link=URI.create(ORIGIN+"/").resolve(a.attr("href")).toString();if(downloadUrl(link))return link;}catch(IllegalArgumentException ignored){}throw new StoreFailure("unavailable");
    }
    static final class StoreFailure extends Exception {final String code;StoreFailure(String code){super(code);this.code=code;}}
}
