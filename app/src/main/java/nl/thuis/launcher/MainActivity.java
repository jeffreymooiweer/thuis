package nl.thuis.launcher;

import android.app.Activity;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.webkit.*;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

public final class MainActivity extends Activity {
    @Override protected void attachBaseContext(Context base){super.attachBaseContext(AppLanguage.wrap(base));}
    private final Map<String,MediaClient> mediaClients=new ConcurrentHashMap<>();private MediaRequests mediaRequests;private DiscoveryClient discovery;private RecommendationClient recommendations;private LauncherConfig config;private volatile WebView web;private PlexClient plex;private SharedPreferences prefs;private AppearanceSettings display;
    private FrameLayout root;
    private NativeHome nativeHome;
    private NativeSettings settings;
    private NativeSettings.Menu settingsMenu;
    private LauncherUpdates updates;
    private final Bridge commands = new Bridge();
    private boolean webReady, firstWebStartup;
    private volatile boolean legacyWebScripts;
    private volatile String pendingPage = "";
    private long navigationId, menuOpenedAt, lastMenuMillis;
    private boolean settingsDrawn;
    private int webInstances;
    private boolean nativeBackdrop;
    private android.widget.ProgressBar menuProgress;
    private static final long KEEP_MENU_MS = 90000;
    private final Runnable releaseIdleMenu = () -> { if (pendingPage.isEmpty()) closeWeb(); };
    private final Runnable showMenuProgress = () -> {
        if (pendingPage.isEmpty() || web == null || web.getVisibility() == View.VISIBLE) return;
        if (menuProgress == null) {
            menuProgress = new android.widget.ProgressBar(this);
            menuProgress.setContentDescription(AppLanguage.text(this, "Laden…"));
            int size = Math.round(32 * getResources().getDisplayMetrics().density);
            FrameLayout.LayoutParams layout = new FrameLayout.LayoutParams(size, size, android.view.Gravity.BOTTOM | android.view.Gravity.END);
            layout.setMarginEnd(size);
            layout.bottomMargin = size;
            root.addView(menuProgress, layout);
        }
        menuProgress.bringToFront();
        menuProgress.setVisibility(View.VISIBLE);
    };
    private JSONObject pageData = new JSONObject();
    private final LinkedHashMap<String,JSONObject> webState = new LinkedHashMap<>();
    private final Set<String> changedWebState = new LinkedHashSet<>();
    private ApkMirrorStore appStore;
    private volatile int iconSize=128;private int artWidth=0;private boolean savingMemory=false;private StartupSound startupSound;
    private final ExecutorService io=Executors.newFixedThreadPool(3);
    private final java.util.concurrent.ConcurrentHashMap<String,String> catalogRequests=new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String,ResolveInfo> apps=new ConcurrentHashMap<>();
    private final Map<String,byte[]> icons=new ConcurrentHashMap<>();
    private final Set<String> inputIds=Collections.newSetFromMap(new ConcurrentHashMap<String,Boolean>());
    private volatile boolean ready=false,destroyed=false;
    private boolean resumedOnce=false;private HeroPreview heroPreview;private LiveHeroPreview livePreview;private HomeTvClient homeTv;private LiveThumbnailLoader thumbnailLoader;private boolean previewRequested;
    private final SharedPreferences.OnSharedPreferenceChangeListener filterListener=(p,key)->emit("filter",FilterSettings.snapshot(this));
    private void startFilter(){if(DnsFilterService.otherVpn(this)){message("Er is al een VPN actief. Schakel die uit voordat je het Thuis-filter inschakelt.");return;}Intent consent=android.net.VpnService.prepare(this);if(consent!=null)startActivityForResult(consent,801);else startForegroundService(new Intent(this,DnsFilterService.class).setAction("start"));}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request==LauncherUpdates.SOURCE_PERMISSION && updates!=null){updates.permissionResult();return;}if(request==805&&appStore!=null){appStore.activityResult(result);return;}if(request==804&&result==RESULT_OK&&data!=null){io.execute(()->{try{RecordingManager.get(this).store.chooseTree(data.getData(),data.getFlags());emit("recordings",RecordingManager.get(this).snapshot());}catch(Exception e){message("The recording folder could not be selected.");}});}if(request==801){if(result==RESULT_OK)startForegroundService(new Intent(this,DnsFilterService.class).setAction("start"));else message("Het privacyfilter blijft uit.");}if(request==802&&result==RESULT_OK&&data!=null){final ArrayList<Uri> uris=new ArrayList<>();if(data.getClipData()!=null){for(int i=0;i<Math.min(24,data.getClipData().getItemCount());i++)uris.add(data.getClipData().getItemAt(i).getUri());}else if(data.getData()!=null)uris.add(data.getData());io.execute(()->{int count=0;PhotoStore store=new PhotoStore(this);for(Uri uri:uris)try{store.add(uri);count++;}catch(Exception ignored){}message(count+" foto’s toegevoegd.");emit("dream",DreamSettings.snapshot(this));});}}
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);setTitle(getString(R.string.app_name));appStore=new ApkMirrorStore(this,(type,value)->{emit(type,value);if(type.equals("storeTransfer")&&value.optString("status").equals("installed")&&ready)io.execute(this::enumerateApps);});mediaRequests=new MediaRequests(this);discovery=new DiscoveryClient(this,mediaRequests);homeTv=new HomeTvClient(this,discovery);config=new LauncherConfig(this);config.snapshot();recommendations=new RecommendationClient(this);prefs=getSharedPreferences("thuis",MODE_PRIVATE);plex=new PlexClient(this,this::emit);startupSound=new StartupSound(this);for(String provider:new String[]{"emby","jellyfin"})mediaClients.put(provider,new MediaClient(this,provider,this::emit));
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        root=new FrameLayout(this);root.setBackgroundColor(Color.rgb(16,17,19));setContentView(root);
        nativeHome=new NativeHome(this,new HomeContent(config.snapshot()),new HomeArtwork(this::resource,12*1024*1024),new NativeHome.Actions(){
            public void request(String action,JSONObject data){commands.request(action,data.toString());}
            public void page(String action,JSONObject data){
                if(action.equals("settings"))openSettings("");else openWeb(action,data);
            }
        },saved);
        root.addView(nativeHome,new FrameLayout.LayoutParams(-1,-1));
        try {
            updates = new LauncherUpdates(this, root, getPackageManager().getPackageInfo(getPackageName(), 0).versionName,
                    this::openUpdateSettings, state -> webEvent("launcherUpdateState",state));
        } catch (PackageManager.NameNotFoundException e) {throw new IllegalStateException(e);}
        heroPreview=new HeroPreview(this,root,p->{String provider=p.optString("provider");if(provider.equals("plex"))return plex.preview(p.optString("id"),p.optString("itemId"),p.optString("kind"));MediaClient client=mediaClients.get(provider);return client==null?null:client.preview(p.optString("id"),p.optString("itemId"),p.optString("kind"));},this::emit);
        livePreview=new LiveHeroPreview(this,root,this::emit,homeTv);
        thumbnailLoader=new LiveThumbnailLoader(this,root,homeTv,this::emit);
        io.execute(()->{try{RecordingManager.get(this).reschedule();}catch(Exception ignored){}});
        display=new AppearanceSettings(this,this::updateDisplay);
        FilterSettings.prefs(this).registerOnSharedPreferenceChangeListener(filterListener);
        ready=true;
        JSONObject wizard=config.snapshot().optJSONObject("wizard");
        String status=wizard==null?"new":wizard.optString("status","new");
        String restored=saved==null?"":saved.getString("openWebPage","");
        if(saved!=null && saved.containsKey("settingsFocus")){
            openSettings(saved.getString("settingsFocus",""));
            if(!restored.isEmpty())try{openWeb(restored,new JSONObject(saved.getString("openWebData","{}")));}catch(JSONException ignored){}
        }else if(!restored.isEmpty())try{openWeb(restored,new JSONObject(saved.getString("openWebData","{}")));}catch(JSONException ignored){}
        else if(getIntent().hasExtra("thuis.page"))openRequestedPage();
        else if(status.equals("new")||status.equals("inProgress")){firstWebStartup=saved==null;openWeb("onboarding",new JSONObject());}
        root.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or_,ob)->{if(r-l!=or_-ol||b-t!=ob-ot)updateDisplay();});
        updateDisplay();
        if(web==null&&saved==null)root.post(()->{if(!destroyed&&nativeHome.isActive())nativeHome.startup();});
        io.execute(()->{enumerateApps();plex.restore();for(MediaClient client:mediaClients.values())if(!destroyed)io.execute(client::restore);});
        commands.request("liveTv",HomeContent.data("op","list","requestId","native_sources").toString());
    }
    private void openUpdateSettings(){
        openSettings("helpSettings");
        openWeb("helpSettings",HomeContent.data("settingsParent",settings!=null,"updatesExpanded",true));
    }
    private void openSettings(String focus){
        if(settings!=null || destroyed)return;
        if(updates!=null)updates.homeVisible(false);
        long start=android.os.SystemClock.uptimeMillis();
        try {
            if(settingsMenu==null)try(InputStream in=getAssets().open("settings-menu.json")){
                settingsMenu=new NativeSettings.Menu(in);
            }
            settings=new NativeSettings(nativeHome,settingsMenu,focus,action->{
                if(!pendingPage.isEmpty())return;
                if(action.equals("close"))dismissSettings();
                else if(action.equals("tvSettings"))commands.request(action,"{}");
                else openWeb(action,HomeContent.data("settingsParent",true));
            });
        }catch(IOException|JSONException e){openWeb("settings",new JSONObject());return;}
        nativeHome.active(false);
        nativeHome.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        settingsDrawn=false;
        final NativeSettings panel=settings;
        root.addView(panel,new FrameLayout.LayoutParams(-1,-1));
        panel.show(true);
        panel.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener(){
            public boolean onPreDraw(){
                panel.getViewTreeObserver().removeOnPreDrawListener(this);
                if(settings==panel){settingsDrawn=true;lastMenuMillis=android.os.SystemClock.uptimeMillis()-start;}
                return true;
            }
        });
    }
    private void dismissSettings(){
        if(settings==null)return;
        root.removeView(settings);
        settings=null;
        nativeHome.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        if(pendingPage.isEmpty()){
            nativeHome.active(true);
            if(updates!=null)updates.homeVisible(true);
        }
    }
    private void createWeb(){
        android.content.pm.PackageInfo engine=WebView.getCurrentWebViewPackage();
        try{legacyWebScripts=engine==null||Integer.parseInt(engine.versionName.split("\\.")[0])<108;}catch(RuntimeException ignored){legacyWebScripts=true;}
        web=new WebView(this){
            @Override public boolean dispatchKeyEvent(KeyEvent event){if(event.getAction()==KeyEvent.ACTION_DOWN&&thumbnailLoader!=null)thumbnailLoader.stop();if(event.getKeyCode()==KeyEvent.KEYCODE_BACK){if(event.getAction()==KeyEvent.ACTION_UP)MainActivity.this.onBackPressed();return true;}return super.dispatchKeyEvent(event);}
        };web.setVisibility(View.INVISIBLE);web.setBackgroundColor(Color.TRANSPARENT);web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        webInstances++;
        WebSettings s=web.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setAllowFileAccessFromFileURLs(false);s.setAllowUniversalAccessFromFileURLs(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);s.setMediaPlaybackRequiresUserGesture(true);s.setSupportMultipleWindows(false);s.setJavaScriptCanOpenWindowsAutomatically(false);s.setTextZoom(100);s.setCacheMode(WebSettings.LOAD_DEFAULT);
        WebView.setWebContentsDebuggingEnabled(false);
        web.addJavascriptInterface(new Bridge(web),"ThuisAndroid");
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest req){return true;}
            @Override public boolean shouldOverrideUrlLoading(WebView view,String url){return true;}
            @Override public WebResourceResponse shouldInterceptRequest(WebView view,WebResourceRequest req){return resource(req.getUrl());}
            @Override public boolean onRenderProcessGone(WebView view,RenderProcessGoneDetail detail){
                if(view==web && !destroyed){
                    boolean wasOpen=!pendingPage.isEmpty();
                    if(wasOpen)returnNative(false);else closeWeb();
                    if(wasOpen)message("Dat is niet gelukt. Probeer het opnieuw.");
                }
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient());root.addView(web,new FrameLayout.LayoutParams(-1,-1));
        web.loadUrl("https://thuis.local/index.html");
    }
    private void openWeb(String name,JSONObject data){
        if(destroyed)return;
        if(!pendingPage.isEmpty())returnNative(false);
        if(updates!=null)updates.homeVisible(false);
        root.removeCallbacks(releaseIdleMenu);
        navigationId++;
        menuOpenedAt=android.os.SystemClock.uptimeMillis();
        pendingPage=name;pageData=data;nativeHome.active(false);
        if(web==null)createWeb();
        else {web.setVisibility(View.INVISIBLE);web.onResume();if(webReady)deliverPage();}
        root.postDelayed(showMenuProgress,450);
    }
    private void deliverPage(){
        if(web==null||!webReady||pendingPage.isEmpty())return;
        final WebView target=web;
        final long id=navigationId;
        target.evaluateJavascript("window.__thuis.beginNativePage()",null);
        for(String key:changedWebState){
            JSONObject data=webState.get(key);
            if(data!=null)webEvent(key.split("/")[0],data);
        }
        changedWebState.clear();
        if(firstWebStartup){firstWebStartup=false;webEvent("startup",new JSONObject());}
        target.evaluateJavascript("window.__thuis.openNativePage("+JSONObject.quote(pendingPage)+","+js(pageData)+")",mode->{
            if(id!=navigationId || web!=target)return;
            if(!"true".equals(mode) && !"false".equals(mode)){menuFailed();return;}
            setNativeBackdrop("true".equals(mode));
            target.postVisualStateCallback(id,new WebView.VisualStateCallback(){
                @Override public void onComplete(long frame){
                    if(frame!=navigationId || web!=target)return;
                    target.setVisibility(View.VISIBLE);
                    setNativeBackdrop(nativeBackdrop);
                    target.requestFocus();
                    target.evaluateJavascript("window.__thuis.focusNativePage()",null);
                    hideMenuProgress();
                    lastMenuMillis=android.os.SystemClock.uptimeMillis()-menuOpenedAt;
                }
            });
        });
    }
    private void setNativeBackdrop(boolean show){
        nativeBackdrop=show;
        web.setBackgroundColor(show||!savingMemory?Color.TRANSPARENT:Color.rgb(16,17,19));
        if(web.getVisibility()==View.VISIBLE){
            nativeHome.setVisibility(show?View.VISIBLE:View.INVISIBLE);
            if(settings!=null)settings.setVisibility(View.INVISIBLE);
        }
    }
    private void hideMenuProgress(){
        root.removeCallbacks(showMenuProgress);
        if(menuProgress!=null)menuProgress.setVisibility(View.GONE);
    }
    private void menuFailed(){
        returnNative(false);
        message("Dat is niet gelukt. Probeer het opnieuw.");
    }
    private void returnNative(boolean keepMenu){
        if(pendingPage.isEmpty())return;
        if(updates!=null)updates.closeMenu();
        navigationId++;
        pendingPage="";pageData=new JSONObject();firstWebStartup=false;
        hideMenuProgress();
        if(keepMenu && webReady && web!=null){
            web.evaluateJavascript("window.__thuis.suspendNativePage()",null);
            web.setVisibility(View.GONE);
            web.onPause();
            root.postDelayed(releaseIdleMenu,KEEP_MENU_MS);
        }else closeWeb();
        if(settings==null)nativeHome.active(true);
        else {nativeHome.setVisibility(View.VISIBLE);settings.show(false);}
        if(updates!=null)updates.homeVisible(settings==null);
    }
    private void closeWeb(){
        if(root!=null){root.removeCallbacks(releaseIdleMenu);root.removeCallbacks(showMenuProgress);}
        WebView old=web;web=null;webReady=false;if(old==null)return;
        old.removeJavascriptInterface("ThuisAndroid");old.stopLoading();root.removeView(old);old.destroy();
    }
    private static String js(JSONObject value){return value.toString().replace("\u2028","\\u2028").replace("\u2029","\\u2029");}
    private void webEvent(String kind,JSONObject value){if(web!=null&&webReady&&!pendingPage.isEmpty())web.evaluateJavascript("window.onNativeEvent("+JSONObject.quote(kind)+","+js(value)+")",null);}
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);nativeHome.save(out);if(settings!=null)out.putString("settingsFocus",settings.selectedAction());if(web!=null){out.putString("openWebPage",pendingPage);if(pageData.toString().length()<20000)out.putString("openWebData",pageData.toString());}}
    @Override public void onTrimMemory(int level){super.onTrimMemory(level);if(level>=TRIM_MEMORY_RUNNING_LOW){if(nativeHome!=null)nativeHome.art.trim();if(pendingPage.isEmpty())closeWeb();}}
    private WebResourceResponse resource(Uri uri){
        if(!"https".equals(uri.getScheme())||!"thuis.local".equals(uri.getHost()))return missing();
        try{
            String path=uri.getPath();if(path==null||path.contains("..")||path.contains("\\"))return missing();
            if(path.startsWith("/app-icon/")){
                String pkg=path.substring(10);ResolveInfo app=apps.get(pkg);if(app==null)return missing();
                int size=iconSize;String key=pkg+":"+size;byte[] data=icons.get(key);if(data==null){Drawable drawable=app.loadIcon(getPackageManager());Bitmap b=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(b);drawable.setBounds(0,0,size,size);drawable.draw(canvas);ByteArrayOutputStream out=new ByteArrayOutputStream();b.compress(Bitmap.CompressFormat.PNG,100,out);b.recycle();data=out.toByteArray();icons.put(key,data);}return response("image/png",new ByteArrayInputStream(data));
            }
            if(path.startsWith("/store-art/")){PlexClient.Image image=appStore.image(path.substring(11));return image==null?missing():response(image.mime,new ByteArrayInputStream(image.bytes));}
            if(path.startsWith("/recommendation-art/")){PlexClient.Image image=recommendations.image(path.substring(20));return image==null?missing():response(image.mime,new ByteArrayInputStream(image.bytes));}
            if(path.startsWith("/discovery-art/")){PlexClient.Image image=discovery.image(path.substring(15));return image==null?missing():response(image.mime,new ByteArrayInputStream(image.bytes));}
            if(path.startsWith("/home-tv-art/")){PlexClient.Image image=homeTv.image(path.substring(13));return image==null?missing():response(image.mime,new ByteArrayInputStream(image.bytes));}
            if(path.startsWith("/live-thumbnail/")){PlexClient.Image image=homeTv.thumbnail(path.substring(16));return image==null?missing():response(image.mime,new ByteArrayInputStream(image.bytes));}
            if(path.startsWith("/programme-art/")){PlexClient.Image image=LiveTvClient.get(MainActivity.this).programmeImage(path.substring(15));return image==null?missing():response(image.mime,new ByteArrayInputStream(image.bytes));}
            if(path.startsWith("/live-art/")){String[] parts=path.substring(10).split("/",2);PlexClient.Image image=parts.length==2?LiveTvClient.get(MainActivity.this).logo(parts[0],parts[1]):null;return image==null?missing():response(image.mime,new ByteArrayInputStream(image.bytes));}
            if(path.startsWith("/media-art/")){String[] parts=path.substring(11).split("/",2);MediaClient client=parts.length==2?mediaClients.get(parts[0]):null;PlexClient.Image image=client==null?null:client.image(parts[1]);return image==null?missing():response(image.mime,new ByteArrayInputStream(image.bytes));}
            if(path.startsWith("/plex-art/")){PlexClient.Image image=plex.image(path.substring(10));return image==null?missing():response(image.mime,new ByteArrayInputStream(image.bytes));}
            if(path.equals("/"))path="/index.html";String asset=path.substring(1);
            String mime=asset.endsWith(".html")?"text/html":asset.endsWith(".js")?"text/javascript":asset.endsWith(".css")?"text/css":asset.endsWith(".webp")?"image/webp":asset.endsWith(".png")?"image/png":asset.endsWith(".svg")?"image/svg+xml":asset.endsWith(".json")?"application/json":"application/octet-stream";
            if(legacyWebScripts && asset.endsWith(".js") && (!asset.contains("/") || asset.equals("i18n/languages.js") || asset.equals("i18n/runtime.js") || asset.equals("i18n/bootstrap.js")))asset="legacy/"+asset;
            return response(mime,getAssets().open(asset));
        }catch(Exception e){return missing();}
    }
    private WebResourceResponse response(String type,InputStream in){Map<String,String> headers=new HashMap<>();headers.put("X-Content-Type-Options","nosniff");headers.put("Cache-Control","no-store");return new WebResourceResponse(type,"UTF-8",200,"OK",headers,in);}
    private WebResourceResponse missing(){return new WebResourceResponse("text/plain","UTF-8",404,"Not Found",Collections.singletonMap("Cache-Control","no-store"),new ByteArrayInputStream(new byte[0]));}
    private void emit(String type,JSONObject data){
        if(destroyed||!ready)return;AppLanguage.localizeMessages(this,data);
        runOnUiThread(()->{
            if(destroyed)return;
            if(Arrays.asList("apps","display","library","service","connected","recommendations","liveTv","config").contains(type)){
                String key=type.equals("service")?"service/"+data.optString("provider"):type;
                if(!type.equals("liveTv")||data.has("sources")){
                    webState.put(key,data);
                    if(!webReady||pendingPage.isEmpty())changedWebState.add(key);
                    if(type.equals("connected")||type.equals("library"))webState.remove("disconnected");
                }
            } else if(type.equals("disconnected")){webState.remove("library");webState.remove("connected");webState.put("disconnected",data);if(!webReady||pendingPage.isEmpty())changedWebState.add("disconnected");}
            if(nativeHome!=null)nativeHome.event(type,data);
            if(nativeHome!=null&&nativeHome.isActive()&&(type.equals("toast")||type.equals("error")))android.widget.Toast.makeText(this,data.optString("message"),android.widget.Toast.LENGTH_SHORT).show();
            webEvent(type,data);
        });
    }
    private void message(String text){JSONObject j=new JSONObject();try{j.put("message",text);}catch(Exception ignored){}emit("toast",j);}
    private void updateDisplay(){
        if(display==null||destroyed)return;
        JSONObject data=display.snapshot(root);int width=data.optInt("artWidth",1280);
        boolean saving=data.optBoolean("memorySaving");
        if(artWidth!=width||savingMemory!=saving){artWidth=width;savingMemory=saving;if(web!=null)setNativeBackdrop(nativeBackdrop);iconSize=ImagePolicy.iconSize(saving?1280:data.optInt("uiWidth",width));icons.clear();if(saving&&web!=null)web.clearCache(false);io.execute(()->{plex.setImagePolicy(width,saving);for(MediaClient client:mediaClients.values())client.imagePolicy(width);if(ready)enumerateApps();});}
        emit("display",data);
    }
    private JSONObject preferences(){JSONObject p=new JSONObject();try{p.put("config",config.snapshot());p.put("mode",prefs.getString("mode","mix"));p.put("rotate",prefs.getBoolean("rotate",true));p.put("order",new JSONArray(prefs.getString("appOrder","[]")));}catch(Exception ignored){}return p;}
    private void enumerateApps(){
        PackageManager pm=getPackageManager();Map<String,ResolveInfo> found=new HashMap<>();Set<String> homes=new HashSet<>();
        for(ResolveInfo home:pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),0))homes.add(home.activityInfo.packageName);
        for(String category:new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER,Intent.CATEGORY_LAUNCHER}){
            Intent query=new Intent(Intent.ACTION_MAIN);query.addCategory(category);
            for(ResolveInfo ri:pm.queryIntentActivities(query,0)){String pkg=ri.activityInfo.packageName;if(!pkg.equals(getPackageName())&&!homes.contains(pkg)&&!found.containsKey(pkg))found.put(pkg,ri);}
        }
        apps.clear();apps.putAll(found);JSONArray out=new JSONArray();
        for(Map.Entry<String,ResolveInfo> e:found.entrySet())try{JSONObject a=new JSONObject();a.put("package",e.getKey());a.put("name",e.getValue().loadLabel(pm).toString());a.put("icon","https://thuis.local/app-icon/"+Uri.encode(e.getKey())+"?size="+iconSize);out.put(a);}catch(Exception ignored){}
        JSONObject result=new JSONObject();try{result.put("apps",out);result.put("preferences",preferences());result.put("homeBridgeEnabled",HomeBridgeService.enabled(this));}catch(Exception ignored){}emit("apps",result);
    }
    private void savePreferences(JSONObject p){
        String mode=p.optString("mode",prefs.getString("mode","mix"));if(!Arrays.asList("mix","recent","continue").contains(mode))mode="mix";
        JSONArray order=p.optJSONArray("order"),safe=new JSONArray();Set<String> seen=new HashSet<>();if(order!=null)for(int i=0;i<Math.min(order.length(),150);i++){String id=order.optString(i);if(apps.containsKey(id)&&seen.add(id))safe.put(id);}
        SharedPreferences.Editor edit=prefs.edit().putString("mode",mode).putBoolean("rotate",p.optBoolean("rotate",prefs.getBoolean("rotate",true)));if(order!=null)edit.putString("appOrder",safe.toString());edit.apply();
    }
    private void launchApp(String pkg){
        if(!apps.containsKey(pkg)){message("Deze app is niet beschikbaar op je tv.");return;}
        Intent intent=getPackageManager().getLeanbackLaunchIntentForPackage(pkg);if(intent==null)intent=getPackageManager().getLaunchIntentForPackage(pkg);
        launch(intent,"Deze app kon niet worden geopend.");
    }
    private void launch(Intent intent,String failure){runOnUiThread(()->{try{if(intent==null)throw new ActivityNotFoundException();intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);startActivity(intent);}catch(Exception e){message(failure);}});}
    private void openMedia(String id){try{String url=plex.deepLink(id);Intent intent=new Intent(Intent.ACTION_VIEW,Uri.parse(url));intent.setPackage("com.plexapp.android");launch(intent,"Installeer of open Plex om deze titel te bekijken.");}catch(Exception e){message("Deze titel is niet meer beschikbaar. Vernieuw je bibliotheek.");}}
    private void inputs(){
        JSONArray list=new JSONArray();inputIds.clear();
        try{TvInputManager manager=(TvInputManager)getSystemService(TV_INPUT_SERVICE);if(manager!=null)for(TvInputInfo info:manager.getTvInputList()){
            if(!info.isPassthroughInput())continue;JSONObject row=new JSONObject();row.put("id",info.getId());CharSequence custom=info.loadCustomLabel(this);row.put("name",custom!=null?custom.toString():info.loadLabel(this).toString());inputIds.add(info.getId());list.put(row);
        }}catch(Exception ignored){}
        if(list.length()==0){launch(new Intent(Settings.ACTION_SETTINGS),"De tv-instellingen konden niet worden geopend.");return;}
        JSONObject result=new JSONObject();try{result.put("inputs",list);}catch(Exception ignored){}emit("inputs",result);
    }
    private android.database.ContentObserver listingsObserver;
    private final android.os.Handler listingsHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean listingsChannelsChanged;
    private final Runnable listingsChanged=()->{if(listingsChannelsChanged)LiveTvClient.tunerChannelsChanged();JSONObject data=new JSONObject();try{data.put("channels",listingsChannelsChanged);}catch(Exception ignored){}listingsChannelsChanged=false;emit("tvListingsChanged",data);};
    private void watchTvListings(){
        if(listingsObserver!=null||checkSelfPermission(LiveTvClient.LISTINGS_PERMISSION)!=PackageManager.PERMISSION_GRANTED)return;
        listingsObserver=new android.database.ContentObserver(listingsHandler){@Override public void onChange(boolean self,Uri uri){
            if(listingsObserver!=this)return;
            if(uri==null||uri.getPath()==null||uri.getPath().startsWith("/channel"))listingsChannelsChanged=true;
            listingsHandler.removeCallbacks(listingsChanged);listingsHandler.postDelayed(listingsChanged,750);
        }};
        try{getContentResolver().registerContentObserver(android.media.tv.TvContract.Programs.CONTENT_URI,true,listingsObserver);getContentResolver().registerContentObserver(android.media.tv.TvContract.Channels.CONTENT_URI,true,listingsObserver);}
        catch(RuntimeException e){stopWatchingTvListings();}
    }
    private void stopWatchingTvListings(){listingsHandler.removeCallbacks(listingsChanged);if(listingsObserver!=null){getContentResolver().unregisterContentObserver(listingsObserver);listingsObserver=null;}}
    private void requestTvListings(){
        if(checkSelfPermission(LiveTvClient.LISTINGS_PERMISSION)==PackageManager.PERMISSION_GRANTED){refreshTvListings();return;}
        try{requestPermissions(new String[]{LiveTvClient.LISTINGS_PERMISSION},803);}catch(RuntimeException e){message("Deze tv geeft geen toegang tot de zenderlijst. Gebruik de bestaande tv-app.");}
    }
    private void refreshTvListings(){watchTvListings();io.execute(()->{try{emit("liveTv",new JSONObject().put("sources",LiveTvClient.get(this).snapshot()).put("permissionResult",true));}catch(Exception ignored){}});}
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){super.onRequestPermissionsResult(request,permissions,results);if(request==803){refreshTvListings();if(results.length==0||results[0]!=PackageManager.PERMISSION_GRANTED)message("De bestaande tv-app blijft zonder deze toestemming beschikbaar. Je kunt de toegang wijzigen in de Android-appinstellingen.");}}
    final class Bridge {
        private final WebView owner;
        Bridge(){this(null);}
        Bridge(WebView owner){this.owner=owner;}
        private boolean current(){return owner==null || owner==web && !pendingPage.isEmpty();}
        @JavascriptInterface public String language(){return AppLanguage.snapshot(MainActivity.this).toString();}
        @JavascriptInterface public void request(String action,String raw){
            if(destroyed||!current()||raw==null||raw.length()>32000)return;
            final JSONObject p;try{p=new JSONObject(raw);}catch(Exception e){return;}
            if(action.equals("cancelPin")){plex.cancelPin();return;}
            if(action.equals("ready")){runOnUiThread(()->{
                if(web==null||destroyed||!current())return;if(webReady){io.execute(MainActivity.this::enumerateApps);return;}
                webReady=true;
                webState.put("config",config.snapshot());
                if(display!=null)webState.put("display",display.snapshot(root));
                changedWebState.addAll(webState.keySet());
                deliverPage();
            });return;}
            if(action.equals("nativeHome")){runOnUiThread(()->{if(web==null||!current()||pendingPage.isEmpty())return;String screen=p.optString("screen");boolean route=Arrays.asList("home","apps","library").contains(screen);if(route)dismissSettings();returnNative(true);if(route)nativeHome.route(screen);});return;}
            if(action.equals("nativeBackdrop")){runOnUiThread(()->{if(current()&&web!=null&&!pendingPage.isEmpty())setNativeBackdrop(p.optBoolean("show"));});return;}
            if(action.equals("menuLoadFailed")){runOnUiThread(()->{if(current()&&!pendingPage.isEmpty())menuFailed();});return;}
            if(!ready)return;
            if(action.equals("launcherUpdates")){runOnUiThread(()->{
                if(!destroyed && owner!=null && current() && updates!=null)updates.menuAction(p.optString("op"));
            });return;}
            if(action.equals("store")){appStore.request(p);return;}
            if(action.equals("backgroundThumbnail")){runOnUiThread(()->{if(!previewRequested)thumbnailLoader.start(p);});return;}
            if(action.equals("stopBackgroundThumbnail")){runOnUiThread(()->thumbnailLoader.stop());return;}
            if(action.equals("startLivePreview")){runOnUiThread(()->{thumbnailLoader.stop();previewRequested=true;heroPreview.stop();livePreview.start(p);});return;}
            if(action.equals("playLive")){String source=p.optString("sourceId"),channel=p.optString("channelId");if(!source.matches("(src_|tuner_)[a-f0-9]{32}")||!channel.matches("[a-f0-9]{32}"))return;runOnUiThread(()->{thumbnailLoader.stop();previewRequested=false;String handoff=livePreview.handoff(source,channel);heroPreview.stop();livePreview.stop();launch(new Intent(MainActivity.this,LivePlayerActivity.class).putExtra("sourceId",source).putExtra("channelId",channel).putExtra("categoryId",p.optString("categoryId")).putExtra("liveSession",handoff).putStringArrayListExtra("skipChannels",LivePlayerGuide.skipIds(p.optJSONArray("skipChannels"))),"De tv-speler kon niet worden geopend.");});return;}
            if(action.equals("startPreview")){runOnUiThread(()->{thumbnailLoader.stop();previewRequested=true;livePreview.stop();heroPreview.start(p);});return;}
            if(action.equals("stopPreview")){runOnUiThread(()->{previewRequested=false;heroPreview.stop(p.optString("requestId"));livePreview.stop(p.optString("requestId"));});return;}
            if(action.equals("disconnect")||action.equals("serviceDisconnect")||action.equals("selectServer"))runOnUiThread(()->heroPreview.stop());
            if(action.equals("setLanguage")){String lang=p.optString("locale");if(!AppLanguage.valid(lang))return;try{JSONObject next=config.snapshot();next.put("language",lang);config.save(next);runOnUiThread(()->{if(heroPreview!=null)heroPreview.stop();recreate();});}catch(Exception e){message(AppLanguage.text(MainActivity.this,"De taal kon niet worden opgeslagen. Probeer het opnieuw."));}return;}
            if(action.equals("showKeyboard")){runOnUiThread(()->{web.requestFocus();((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(web,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);});return;}
            if(action.equals("saveConfig")){try{JSONObject saved=config.save(p);runOnUiThread(()->{if(nativeHome!=null){webState.put("config",saved);if(pendingPage.isEmpty())changedWebState.add("config");nativeHome.event("config",saved);}});if(thumbnailLoader!=null)runOnUiThread(()->thumbnailLoader.stop());}catch(Exception e){message("De instellingen konden niet worden opgeslagen.");}return;}
            if(action.equals("catalog")){
                String lane=p.optString("lane"),id=p.optString("requestId");
                if(!lane.matches("library|detail|children|live|live-((index|programs)-)?(plex|emby|jellyfin|(src_|tuner_)[a-f0-9]{32})|(search|match)-(plex|emby|jellyfin)")||!id.matches("[A-Za-z0-9_-]{1,80}"))return;
                catalogRequests.put(lane,id);
            }
            if(action.equals("discovery")&&Arrays.asList("search","detail","credits").contains(p.optString("op"))) {
                String id=p.optString("requestId");if(!id.matches("[A-Za-z0-9_-]{1,80}"))return;
                catalogRequests.put("discovery-"+p.optString("op"),id);
            }
            io.execute(()->{try{switch(action){
                case"homeTv":{JSONObject result;try{result=homeTv.handle(p);}catch(Exception e){result=new JSONObject().put("error","Programme information is temporarily unavailable.");}emit("homeTv",result.put("requestId",p.optString("requestId")));break;}
                case"recordings":{JSONObject result;try{result=RecordingManager.get(MainActivity.this).handle(p);}catch(Exception e){result=new JSONObject().put("error",RecordingMessages.safe(MainActivity.this,e.getMessage()));}emit("recordings",result.put("requestId",p.optString("requestId")));break;}
                case"recordingFolder":runOnUiThread(()->{try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION),804);}catch(Exception e){message("This TV has no folder picker. Choose TV storage instead.");}});break;
                case"recordingAlarms":launch(new Intent("android.settings.REQUEST_SCHEDULE_EXACT_ALARM",Uri.parse("package:"+getPackageName())),"Alarm settings are unavailable on this TV.");break;
                case"playRecording":launch(new Intent(MainActivity.this,RecordedPlayerActivity.class).putExtra("recordingId",p.optString("id")),"This recording could not be opened.");break;
                case"tvMetadataSource":{String url=HomeTvClient.attribution(p.optString("url"));if(!url.isEmpty())launch(new Intent(Intent.ACTION_VIEW,Uri.parse(url)),"This TV has no browser to open the source information.");break;}
                case"tvTrailer":{String key=p.optString("id");if(key.matches("[A-Za-z0-9_-]{11}"))launch(new Intent(Intent.ACTION_VIEW,Uri.parse("https://www.youtube.com/watch?v="+key)),"The trailer could not be opened.");break;}
                case"mediaRequests":{JSONObject result;try{result=mediaRequests.handle(p);}catch(Exception e){result=new JSONObject().put("error",AppMessages.text(MainActivity.this,e.getMessage(),"De aanvraagdienst kon deze actie niet uitvoeren."));}emit("mediaRequests",result.put("requestId",p.optString("requestId")));break;}
                case"discovery":{JSONObject result;try{synchronized(discovery){String lane="discovery-"+p.optString("op");if(Arrays.asList("search","detail","credits").contains(p.optString("op"))&&!p.optString("requestId").equals(catalogRequests.get(lane)))break;result=discovery.handle(p);}}catch(Exception e){result=new JSONObject().put("error",AppMessages.text(MainActivity.this,e.getMessage(),"De catalogus kon deze actie niet uitvoeren."));}emit("discovery",result.put("requestId",p.optString("requestId")));break;}
                case"liveTv":{
                    JSONObject result;String op=p.optString("op"),requestId=p.optString("requestId");
                    try{result=LiveTvClient.get(MainActivity.this).handle(p);}
                    catch(Exception e){result=new JSONObject().put("error",e instanceof java.io.IOException?e.getMessage():"Could not update the TV source. Check its settings.");}
                    emit("liveTv",result.put("requestId",requestId));break;
                }
                case"tvListingsPermission":runOnUiThread(()->requestTvListings());break;
                case"openSystemGuide":launch(LiveTvClient.get(MainActivity.this).systemGuide(p.optString("sourceId")),"Open de tv-app met de tv-knop op je afstandsbediening.");break;
                case"openSystemTv":launch(LiveTvClient.get(MainActivity.this).systemTv(p.optString("sourceId")),"Open de tv-app met de tv-knop op je afstandsbediening.");break;
                case"catalog":{
                    String provider=p.optString("provider"),requestId=p.optString("requestId"),lane=p.optString("lane");JSONObject result;
                    if(!requestId.equals(catalogRequests.get(lane)))break;
                    try{
                        if(provider.matches("(src_|tuner_)[a-f0-9]{32}")){result=LiveTvClient.get(MainActivity.this).guide(new JSONObject(p.toString()).put("sourceId",provider));}
                        else if(provider.equals("plex")){synchronized(plex){if(!requestId.equals(catalogRequests.get(lane)))break;result=plex.catalog(p);}}
                        else{MediaClient client=mediaClients.get(provider);if(client==null)throw new Exception();synchronized(client){if(!requestId.equals(catalogRequests.get(lane)))break;result=client.catalog(p);}}
                    }catch(Exception e){result=new JSONObject().put("error","De gegevens konden niet worden geladen. Controleer je verbinding of open de mediadienst.");}
                    if(requestId.equals(catalogRequests.get(lane))){result.put("requestId",requestId).put("provider",provider);emit("catalog",result);}break;
                }
                case"startPin":plex.startPin();break;case"listServers":plex.listServers();break;case"selectServer":plex.selectServer(p.optString("id"));break;
                case"refresh":plex.refresh();for(MediaClient client:mediaClients.values())io.execute(client::refresh);break;
                case"serviceLogin":{MediaClient client=mediaClients.get(p.optString("provider"));if(client!=null)client.login(p.optString("server"),p.optString("user"),p.optString("password"));break;}
                case"quickConnect":mediaClients.get("jellyfin").quick(p.optString("server"));break;
                case"cancelQuick":mediaClients.get("jellyfin").cancelQuick();break;
                case"serviceDisconnect":{MediaClient client=mediaClients.get(p.optString("provider"));if(client!=null)client.disconnect();break;}case"disconnect":plex.disconnect();break;case"savePreferences":savePreferences(p);break;
                case"filterInfo":emit("filter",FilterSettings.snapshot(MainActivity.this));break;
                case"saveFilter":FilterSettings.save(MainActivity.this,p);if(DnsFilterService.status.equals("active"))startService(new Intent(MainActivity.this,DnsFilterService.class).setAction("reload"));emit("filter",FilterSettings.snapshot(MainActivity.this));break;
                case"startFilter":runOnUiThread(()->startFilter());break;
                case"stopFilter":FilterSettings.prefs(MainActivity.this).edit().putBoolean("requested",false).apply();stopService(new Intent(MainActivity.this,DnsFilterService.class));emit("filter",FilterSettings.snapshot(MainActivity.this));break;
                case"pauseFilter":if(DnsFilterService.status.equals("active"))startService(new Intent(MainActivity.this,DnsFilterService.class).setAction("pause"));break;
                case"recommendations":{Set<String> selected=new HashSet<>();JSONArray values=p.optJSONArray("packages");if(values!=null)for(int i=0;i<Math.min(values.length(),150);i++)if(apps.containsKey(values.optString(i)))selected.add(values.optString(i));emit("recommendations",recommendations.load(selected,apps.keySet()));break;}
                case"openRecommendation":launch(recommendations.target(p.optString("id")),"Deze aanbeveling is niet meer beschikbaar.");break;
                case"dreamInfo":emit("dream",DreamSettings.snapshot(MainActivity.this));break;
                case"saveDream":DreamSettings.save(MainActivity.this,p);emit("dream",DreamSettings.snapshot(MainActivity.this));break;
                case"addPhotos":runOnUiThread(()->{try{Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);startActivityForResult(pick,802);}catch(Exception e){message("Deze tv heeft geen fotokiezer. Voeg foto’s toe via de desktopapp.");}});break;
                case"removePhoto":new PhotoStore(MainActivity.this).remove(p.optString("id"));emit("dream",DreamSettings.snapshot(MainActivity.this));break;
                case"systemScreensaver":DreamSettings.snapshot(MainActivity.this);launch(new Intent(Settings.ACTION_DREAM_SETTINGS),"De instellingen voor schermbeveiliging konden niet worden geopend.");break;
                case"displayInfo":runOnUiThread(()->updateDisplay());break;
                case"saveDisplayPreferences":runOnUiThread(()->display.saveOptions(p));break;
                case"playStartupSound":runOnUiThread(()->{if(hasWindowFocus()&&prefs.getBoolean("startupSound",true))startupSound.play(p.optString("cue","reveal"),p.optBoolean("preview",false));});break;
                case"stopStartupSound":runOnUiThread(()->startupSound.stop());break;
                case"launchApp":launchApp(p.optString("package"));break;case"openMedia":{String provider=p.optString("provider","plex");if(provider.equals("plex"))openMedia(p.optString("id"));else {MediaClient client=mediaClients.get(provider);if(client!=null&&client.hasItem(p.optString("id"))){String link=client.deepLink(p.optString("id"));String pkg=provider.equals("jellyfin")?"org.jellyfin.androidtv":apps.containsKey("com.mb.android")?"com.mb.android":"tv.emby.embyatv";Intent intent=getPackageManager().getLeanbackLaunchIntentForPackage(pkg);if(provider.equals("jellyfin")&&intent!=null&&!link.isEmpty()){intent.setAction(Intent.ACTION_VIEW).setData(Uri.parse(link)).putExtra("ItemId",link);launch(intent,"Open Jellyfin en kies de bijbehorende server.");}else if(!link.isEmpty()&&pkg.equals("com.mb.android")){Intent detail=new Intent(Intent.ACTION_VIEW,Uri.parse(link)).setPackage(pkg);if(detail.resolveActivity(getPackageManager())!=null)launch(detail,"Open Emby om deze titel te bekijken.");else launchApp(pkg);}else launchApp(pkg);}}break;}
                case"tvSettings":launch(new Intent(Settings.ACTION_SETTINGS),"De tv-instellingen konden niet worden geopend.");break;
                case"inputs":inputs();break;case"selectInput":String id=p.optString("id");if(inputIds.contains(id))launch(new Intent(Intent.ACTION_VIEW,TvContract.buildChannelUriForPassthroughInput(id)),"Deze ingang kon niet worden geopend.");break;
                case"stockHome":runOnUiThread(()->{boolean bridge=HomeBridgeService.enabled(MainActivity.this);HomeBridgeService.disable();Intent home=new Intent(Settings.ACTION_HOME_SETTINGS);if(bridge)home=new Intent(Intent.ACTION_MAIN).setComponent(new ComponentName("com.google.android.apps.tv.launcherx","com.google.android.apps.tv.launcherx.home.HomeActivity"));if(home.resolveActivity(getPackageManager())==null)home=new Intent(Settings.ACTION_SETTINGS);launch(home,"Open de instellingen voor standaard-apps of gebruik Herstellen in de desktopapp.");});break;
                case"homeSettings":launch(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),"De toegankelijkheidsinstellingen konden niet worden geopend.");break;
                case"disableHomeBridge":runOnUiThread(()->{HomeBridgeService.disable();message("De Home-koppeling is uitgeschakeld.");});break;
                case"voice":Intent assistant=new Intent(Intent.ACTION_ASSIST);if(assistant.resolveActivity(getPackageManager())==null)assistant=new Intent("android.intent.action.VOICE_ASSIST");launch(assistant,"Gebruik de microfoonknop op je afstandsbediening om met Google te zoeken.");break;
                default:break;
            }}catch(Exception e){message("Dat is niet gelukt. Probeer het opnieuw.");}});
        }
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event){
        if(!pendingPage.isEmpty() && web!=null && web.getVisibility()!=View.VISIBLE){
            int key=event.getKeyCode();
            if(key==KeyEvent.KEYCODE_BACK){if(event.getAction()==KeyEvent.ACTION_UP&&!event.isCanceled())onBackPressed();return true;}
            if(key>=KeyEvent.KEYCODE_DPAD_UP && key<=KeyEvent.KEYCODE_DPAD_CENTER || key==KeyEvent.KEYCODE_ENTER)return true;
        }
        return super.dispatchKeyEvent(event);
    }
    @Override public void onBackPressed(){
        if(updates!=null && updates.dismissFocusedBanner())return;
        if(pendingPage.isEmpty()){if(settings!=null)dismissSettings();else if(nativeHome==null||!nativeHome.back())super.onBackPressed();return;}
        if(web==null||web.getVisibility()!=View.VISIBLE){returnNative(false);return;}
        long id=navigationId;
        web.evaluateJavascript("window.thuisBack ? window.thuisBack() : false",value->{
            if(id==navigationId && !"true".equals(value))returnNative(false);
        });
    }
    @Override protected void onResume(){super.onResume();if(updates!=null)updates.resume();if(nativeHome!=null)nativeHome.foreground(true);watchTvListings();if(appStore!=null)appStore.resume();HomeBridgeService.homeResumed(this);if(heroPreview!=null)heroPreview.foreground(true);if(livePreview!=null)livePreview.foreground(true);if(thumbnailLoader!=null)thumbnailLoader.foreground(true);if(web!=null&&!pendingPage.isEmpty())web.onResume();updateDisplay();if(resumedOnce)LiveTvClient.tunerChannelsChanged();if(ready&&resumedOnce){emit("filter",FilterSettings.snapshot(this));emit("dream",DreamSettings.snapshot(this));emit("resumed",new JSONObject());emit("tvListingsChanged",new JSONObject());io.execute(this::enumerateApps);}resumedOnce=true;}
    @Override protected void onPause(){if(updates!=null)updates.pause();if(nativeHome!=null)nativeHome.foreground(false);stopWatchingTvListings();if(heroPreview!=null)heroPreview.foreground(false);if(livePreview!=null)livePreview.foreground(false);if(thumbnailLoader!=null)thumbnailLoader.foreground(false);previewRequested=false;super.onPause();if(startupSound!=null)startupSound.stop();if(web!=null)web.onPause();plex.cancelPin();for(MediaClient client:mediaClients.values())client.cancelQuick();if(ready)emit("paused",new JSONObject());}
    @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);if(heroPreview!=null&&!focus)heroPreview.stop();if(livePreview!=null&&!focus)livePreview.stop();if(thumbnailLoader!=null&&!focus)thumbnailLoader.stop();if(focus&&ready)emit("previewResume",new JSONObject());}
    private void openRequestedPage(){String page=getIntent().getStringExtra("thuis.page");if("display".equals(page)||"privacy".equals(page)){getIntent().removeExtra("thuis.page");openWeb(page.equals("display")?"displaySettings":"privacyFilter",new JSONObject());}}
    @Override public void dump(String prefix,FileDescriptor fd,PrintWriter writer,String[] args){
        super.dump(prefix,fd,writer,args);
        if(display!=null)writer.println(prefix+"Thuis display: "+display.snapshot(web));
        boolean settingsRoot=settings!=null && pendingPage.isEmpty();
        writer.println(prefix+"Thuis navigation: page="+(settingsRoot?"settings":pendingPage.isEmpty()?"native":pendingPage)+" visible="+(settingsRoot && settingsDrawn || web!=null&&web.getVisibility()==View.VISIBLE)+" webInstances="+webInstances+" lastOpenMs="+lastMenuMillis);
        if(heroPreview!=null)writer.println(prefix+"Thuis preview: "+heroPreview.snapshot());
        if(web!=null)writer.println(prefix+"Thuis view: "+web.getWidth()+"x"+web.getHeight()+" scroll="+web.getScrollX()+","+web.getScrollY());
    }
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);dismissSettings();if(intent.hasExtra("thuis.page")){openRequestedPage();return;}if(!pendingPage.isEmpty())returnNative(false);nativeHome.route("home");}
    @Override protected void onDestroy(){destroyed=true;if(updates!=null)updates.close();if(nativeHome!=null)nativeHome.close();stopWatchingTvListings();if(appStore!=null)appStore.close();FilterSettings.prefs(this).unregisterOnSharedPreferenceChangeListener(filterListener);if(heroPreview!=null)heroPreview.close();if(livePreview!=null)livePreview.close();if(thumbnailLoader!=null)thumbnailLoader.close();if(startupSound!=null)startupSound.close();plex.close();for(MediaClient client:mediaClients.values())client.close();io.shutdownNow();closeWeb();super.onDestroy();}
}
