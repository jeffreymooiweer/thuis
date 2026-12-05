package nl.thuis.launcher;

import android.app.Activity;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import org.json.*;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BiConsumer;

/** Network, cache and explicitly requested sideloads, isolated from the local WebView. */
final class ApkMirrorStore {
    private static final long CATALOG_TTL=6*60*60*1000L,DETAIL_TTL=24*60*60*1000L,MAX_APK=256L*1024*1024;
    private final Activity activity;private final BiConsumer<String,JSONObject> emit;private final StoreCache cache;private final StoreInstaller installer;
    private final java.util.function.Consumer<JSONObject> installListener=data->{transferState=data.optString("status","idle");send("storeTransfer",data);};private boolean waitingPermission;
    private final ExecutorService catalog=Executors.newSingleThreadExecutor(),downloads=Executors.newSingleThreadExecutor();
    private final Semaphore imageSlots=new Semaphore(2);
    private final Object pageLock=new Object();
    private final Map<String,JSONObject> variants=new ConcurrentHashMap<>();
    private volatile String latest="";private volatile boolean closed,cancelled,downloading;private volatile HttpURLConnection transfer;
    private volatile File readyFile;private volatile JSONObject readySpec;private volatile String transferState="idle";private long nextPageAt;private volatile long blockedUntil;
    ApkMirrorStore(Activity activity,BiConsumer<String,JSONObject> emit){this.activity=activity;this.emit=emit;cache=new StoreCache(new File(activity.getCacheDir(),"store-catalogue"));installer=StoreInstaller.get(activity);installer.listen(installListener);pruneDownloads();}
    private void pruneDownloads(){File root=new File(activity.getCacheDir(),"store-downloads");root.mkdirs();File[] old=root.listFiles();if(old==null)return;Arrays.sort(old,Comparator.comparingLong(File::lastModified).reversed());for(int i=0;i<old.length;i++)if(i>0||System.currentTimeMillis()-old[i].lastModified()>24*60*60*1000L)old[i].delete();}
    void request(JSONObject p){String op=p.optString("op");
        if(op.equals("cancel")){cancelled=true;progress("cancelled",-1);HttpURLConnection c=transfer;if(c!=null)c.disconnect();return;}
        if(op.equals("install")){activity.runOnUiThread(this::install);return;}
        if(op.equals("source")){String url=ApkMirrorData.pageUrl(p.optString("url"));if(!url.isEmpty())activity.runOnUiThread(()->{try{activity.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE));}catch(Exception e){send("store",json("requestId",p.optString("requestId"),"error","browser"));}});return;}
        if(op.equals("status")){if(!installer.snapshot().optString("status").equals("idle"))send("storeTransfer",installer.snapshot());else progress(transferState,-1);return;}
        if(op.equals("download")){startDownload(p.optString("url"),p.optBoolean("install"));return;}
        if(!Arrays.asList("list","detail").contains(op))return;
        String requestId=p.optString("requestId");if(!requestId.matches("[a-zA-Z0-9_-]{1,100}"))return;latest=requestId;
        catalog.execute(()->load(p,requestId));
    }
    private void load(JSONObject p,String id){if(closed||!id.equals(latest))return;JSONObject cached=null;
        try {
            boolean detail=p.optString("op").equals("detail"),tv=p.optBoolean("tv",true),stable=!p.optBoolean("previews");
            String query=p.optString("query").trim();if(query.length()>100)throw new ApkMirrorData.StoreFailure("query");
            String url=detail?ApkMirrorData.pageUrl(p.optString("url")):ApkMirrorData.listUrl(query,tv,p.optInt("page",1));
            if(url.isEmpty()||detail&&!url.contains("/apk/"))throw new ApkMirrorData.StoreFailure("unavailable");
            String key="v2|"+url+"|stable="+stable;cached=cache.get(key);
            long ttl=detail?DETAIL_TTL:CATALOG_TTL;
            if(cached!=null){boolean fresh=System.currentTimeMillis()-cached.optLong("savedAt")<ttl&&!p.optBoolean("refresh");deliver(id,cached,true,!fresh,"");if(fresh)return;}
            String html=page(url);if(!id.equals(latest)||closed)return;
            JSONObject result=detail?ApkMirrorData.detail(html,url,Build.VERSION.SDK_INT,Build.SUPPORTED_ABIS):ApkMirrorData.listing(html,url,tv,stable);
            result.put("op",detail?"detail":"list").put("page",p.optInt("page",1)).put("savedAt",System.currentTimeMillis()).put("deviceAndroid",Build.VERSION.RELEASE);
            cache.put(key,result);deliver(id,result,false,false,"");
        }catch(Exception e){if(!id.equals(latest)||closed)return;String code=code(e);if(cached!=null)deliver(id,cached,true,false,code);else send("store",json("requestId",id,"error",code,"op",p.optString("op")));}
    }
    private void deliver(String id,JSONObject raw,boolean cached,boolean refreshing,String warning){try {
        JSONObject data=new JSONObject(raw.toString());JSONArray vs=data.optJSONArray("variants");if(variants.size()>256)variants.clear();if(vs!=null)for(int i=0;i<vs.length();i++){JSONObject v=vs.getJSONObject(i);int min=v.optInt("minSdk");String reason=min==0?"unknown":min>Build.VERSION.SDK_INT?"android":!ApkMirrorData.supports(v.optString("arch"),Build.SUPPORTED_ABIS)?"arch":"";v.put("compatible",reason.isEmpty()).put("reason",reason);if(v.optBoolean("compatible"))variants.put(v.getString("url"),v);else variants.remove(v.optString("url"));}
        String pkg=data.optString("package");if(!pkg.isEmpty())try{PackageInfo installed=activity.getPackageManager().getPackageInfo(pkg,0);data.put("installedVersion",installed.versionName);data.put("canOpen",activity.getPackageManager().getLeanbackLaunchIntentForPackage(pkg)!=null||activity.getPackageManager().getLaunchIntentForPackage(pkg)!=null);}catch(Exception ignored){}
        localImages(data);data.put("requestId",id).put("cached",cached).put("refreshing",refreshing).put("warning",warning);send("store",data);
    }catch(Exception ignored){send("store",json("requestId",id,"error","changed"));}}
    private void localImages(Object value)throws Exception{
        if(value instanceof JSONObject){JSONObject o=(JSONObject)value;for(Iterator<String> it=o.keys();it.hasNext();){String k=it.next();Object v=o.get(k);if(k.equals("image")&&v instanceof String)o.put(k,localImage((String)v));else if(k.equals("screenshots")&&v instanceof JSONArray){JSONArray list=(JSONArray)v;for(int i=0;i<list.length();i++)list.put(i,localImage(list.optString(i)));}else localImages(v);}}
        else if(value instanceof JSONArray){JSONArray list=(JSONArray)value;for(int i=0;i<list.length();i++)localImages(list.get(i));}
    }
    static String localImage(String raw){String safe=ApkMirrorData.imageUrl(raw);return safe.isEmpty()?"":"https://thuis.local/store-art/"+Base64.getUrlEncoder().withoutPadding().encodeToString(safe.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
    PlexClient.Image image(String key){if(key.length()>2000||closed)return null;
        boolean slot=false;try{
            String url=ApkMirrorData.imageUrl(new String(Base64.getUrlDecoder().decode(key),"UTF-8"));if(url.isEmpty())return null;
            byte[] cached=cache.image(url);if(cached!=null)return new PlexClient.Image(cached,"image/webp");
            imageSlots.acquire();slot=true;if(closed)return null;cached=cache.image(url);if(cached!=null)return new PlexClient.Image(cached,"image/webp");
            HttpURLConnection c=connect(url,1);byte[] bytes;try{bytes=read(c,3*1024*1024);}finally{c.disconnect();}
            BitmapFactory.Options options=new BitmapFactory.Options();options.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,options);
            if(options.outWidth<1||options.outHeight<1||options.outWidth>8192||options.outHeight>8192)return null;
            options.inJustDecodeBounds=false;options.inSampleSize=1;while(Math.max(options.outWidth,options.outHeight)/options.inSampleSize>1024){options.inSampleSize=options.inSampleSize<1?2:options.inSampleSize*2;}
            Bitmap bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.length,options);if(bitmap==null)return null;ByteArrayOutputStream out=new ByteArrayOutputStream();bitmap.compress(Bitmap.CompressFormat.WEBP,88,out);bitmap.recycle();bytes=out.toByteArray();cache.image(url,bytes);return new PlexClient.Image(bytes,"image/webp");
        }catch(Exception e){return null;}finally{if(slot)imageSlots.release();}
    }
    private String page(String url)throws Exception{synchronized(pageLock){
        if(System.currentTimeMillis()<blockedUntil)throw new ApkMirrorData.StoreFailure("blocked");
        long wait=nextPageAt-System.currentTimeMillis();if(wait>0)Thread.sleep(wait);if(closed)throw new InterruptedException();nextPageAt=System.currentTimeMillis()+3000;
        HttpURLConnection c=connect(url,0);try{return new String(read(c,4*1024*1024),"UTF-8");}finally{c.disconnect();}
    }}
    private HttpURLConnection connect(String raw,int kind)throws Exception{
        String url=raw;
        for(int hop=0;hop<6;hop++){
            boolean valid=kind==0?!ApkMirrorData.pageUrl(url).isEmpty():kind==1?!ApkMirrorData.imageUrl(url).isEmpty():ApkMirrorData.downloadUrl(url);
            if(!valid)throw new ApkMirrorData.StoreFailure("changed");
            HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(12000);c.setReadTimeout(20000);c.setRequestProperty("User-Agent","Home-ATV/0.7 (APKMirror catalogue)");c.setRequestProperty("Accept",kind==0?"text/html":kind==1?"image/*":"application/octet-stream");
            int status=c.getResponseCode();if(status==403||status==429){c.disconnect();blockedUntil=System.currentTimeMillis()+10*60*1000L;throw new ApkMirrorData.StoreFailure("blocked");}
            if(status>=300&&status<400){String target=c.getHeaderField("Location");c.disconnect();if(target==null)throw new ApkMirrorData.StoreFailure("changed");url=new URI(url).resolve(target).toASCIIString();continue;}
            if(status!=200){c.disconnect();throw new ApkMirrorData.StoreFailure(status==404?"unavailable":"offline");}return c;
        }throw new ApkMirrorData.StoreFailure("changed");
    }
    private static byte[] read(HttpURLConnection c,int limit)throws Exception{if(c.getContentLengthLong()>limit)throw new ApkMirrorData.StoreFailure("large");try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] buf=new byte[16384];int n;while((n=in.read(buf))!=-1){if(out.size()+n>limit)throw new ApkMirrorData.StoreFailure("large");out.write(buf,0,n);}return out.toByteArray();}}
    private synchronized void startDownload(String url,boolean installAfter){JSONObject variant=variants.get(url);if(downloading||installer.busy()||variant==null){send("storeTransfer",json("status","error","error",downloading||installer.busy()?"busy":"reopen"));return;}
        installer.clearResult();waitingPermission=false;
        downloading=true;cancelled=false;if(readyFile!=null)readyFile.delete();readySpec=null;readyFile=null;pruneDownloads();progress("preparing",-1);
        downloads.execute(()->{
            File file=null;try{
                JSONObject spec=ApkMirrorData.downloadSpec(page(url),url);if(cancelled)throw new InterruptedException();
                String fileUrl=ApkMirrorData.fileLink(page(spec.getString("landing")),spec.getString("landing"));if(cancelled)throw new InterruptedException();
                HttpURLConnection c=connect(fileUrl,2);transfer=c;long length=c.getContentLengthLong();if(length>MAX_APK){c.disconnect();throw new ApkMirrorData.StoreFailure("large");}
                String mime=c.getContentType();if(mime!=null&&mime.toLowerCase(Locale.ROOT).contains("text/")){c.disconnect();throw new ApkMirrorData.StoreFailure("blocked");}
                File root=new File(activity.getCacheDir(),"store-downloads");root.mkdirs();file=new File(root,UUID.randomUUID()+(spec.optBoolean("bundle")?".apkm":".apk"));
                if(root.getUsableSpace()<Math.max(length,64*1024*1024L)+32*1024*1024L){c.disconnect();throw new ApkMirrorData.StoreFailure("space");}
                MessageDigest digest=MessageDigest.getInstance("SHA-256");long count=0,last=0;
                try(InputStream in=c.getInputStream();OutputStream out=new FileOutputStream(file)){byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1){if(cancelled||closed)throw new InterruptedException();count+=n;if(count>MAX_APK)throw new ApkMirrorData.StoreFailure("large");out.write(buf,0,n);digest.update(buf,0,n);long now=System.currentTimeMillis();if(now-last>400){progress("downloading",length>0?(int)(100*count/length):-1);last=now;}}}finally{c.disconnect();transfer=null;}
                StringBuilder hash=new StringBuilder();for(byte b:digest.digest())hash.append(String.format(Locale.ROOT,"%02x",b&255));if(!hash.toString().equals(spec.getString("sha256")))throw new ApkMirrorData.StoreFailure("integrity");
                if(!spec.optBoolean("bundle")){
                    PackageInfo archive=activity.getPackageManager().getPackageArchiveInfo(file.getAbsolutePath(),0);
                    if(archive==null||archive.applicationInfo==null||!archive.packageName.equals(spec.getString("package"))||archive.applicationInfo.minSdkVersion>Build.VERSION.SDK_INT)throw new ApkMirrorData.StoreFailure("incompatible");
                    spec.put("versionCode",Build.VERSION.SDK_INT>=28?archive.getLongVersionCode():archive.versionCode);
                }else try(java.util.zip.ZipFile zip=new java.util.zip.ZipFile(file)){if(zip.getEntry("base.apk")==null)throw new ApkMirrorData.StoreFailure("incompatible");}
                if(cancelled||closed)throw new InterruptedException();readyFile=file;readySpec=spec;progress("ready",100);if(installAfter)activity.runOnUiThread(this::install);
            }catch(Exception e){if(file!=null)file.delete();readyFile=null;readySpec=null;transferState=cancelled?"cancelled":"error";send("storeTransfer",json("status",transferState,"error",cancelled?"":code(e)));}
            finally{downloading=false;transfer=null;}
        });
    }
    private void install(){
        File file=readyFile;JSONObject spec=readySpec;if(file==null||spec==null||!file.isFile()){send("storeTransfer",json("status","error","error","reopen"));return;}
        if(installer.busy())return;
        if(!activity.getPackageManager().canRequestPackageInstalls()){
            waitingPermission=true;progress("permission",100);
            try{activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+activity.getPackageName())));}
            catch(Exception e){waitingPermission=false;send("storeTransfer",json("status","error","error","installer"));}return;
        }
        waitingPermission=false;installer.install(file,spec);
    }
    void activityResult(int result){resume();}
    void resume(){
        installer.recover();
        if(waitingPermission){if(activity.getPackageManager().canRequestPackageInstalls())install();else progress("permission",100);}
        else if(!installer.snapshot().optString("status").equals("idle"))send("storeTransfer",installer.snapshot());
    }
    private void progress(String state,int percent){transferState=state;send("storeTransfer",json("status",state,"percent",percent,"bundle",readySpec!=null&&readySpec.optBoolean("bundle")));}
    private void send(String type,JSONObject data){if(!closed)emit.accept(type,data);}
    private String code(Exception e){return e instanceof ApkMirrorData.StoreFailure?((ApkMirrorData.StoreFailure)e).code:e instanceof InterruptedException?"cancelled":"offline";}
    static JSONObject json(Object... args){JSONObject o=new JSONObject();try{for(int i=0;i<args.length;i+=2)o.put((String)args[i],args[i+1]);}catch(Exception ignored){}return o;}
    void close(){closed=true;installer.unlisten(installListener);cancelled=true;HttpURLConnection c=transfer;if(c!=null)c.disconnect();catalog.shutdownNow();downloads.shutdownNow();}
}
