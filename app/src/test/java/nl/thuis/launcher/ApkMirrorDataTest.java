package nl.thuis.launcher;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.json.*;
import java.nio.file.*;
import java.io.*;
import java.util.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
public class ApkMirrorDataTest {
    String fixture(String name)throws Exception{return new String(Files.readAllBytes(Paths.get("../tests/fixtures/apkmirror/"+name+".html")),"UTF-8");}
    String release="https://www.apkmirror.com/apk/van-group/sweet-tv-android-tv/sweet-tv-android-tv-3-61-0-release/";
    @Test public void realSearchKeepsSidebarOutAndDeduplicatesApps()throws Exception {
        JSONObject list=ApkMirrorData.listing(fixture("search"),ApkMirrorData.listUrl("Android TV",false,1),false,true);
        JSONArray apps=list.getJSONArray("items");assertEquals(9,apps.length());assertTrue(list.getBoolean("hasMore"));
        for(int i=0;i<apps.length();i++){assertFalse(apps.getJSONObject(i).getString("title").contains("CapCut"));assertTrue(apps.getJSONObject(i).getString("image").startsWith("https://downloadr2.apkmirror.com/wp-content/uploads/"));}
        assertTrue(list.getJSONArray("popular").length()>4);
    }
    @Test public void numberedPrereleasesAreRecognised(){assertTrue(ApkMirrorData.prerelease("Kodi 23.0-ALPHA1"));assertTrue(ApkMirrorData.prerelease("App 2.0-beta3"));assertFalse(ApkMirrorData.prerelease("Alphabet TV 2.0"));}
    @Test public void tvFilterAndPreviewsHaveHonestScope()throws Exception {
        JSONObject list=ApkMirrorData.listing(fixture("tv"),ApkMirrorData.listUrl("",true,1),true,true);
        assertTrue(list.getJSONArray("items").length()>2);for(int i=0;i<list.getJSONArray("items").length();i++){JSONObject app=list.getJSONArray("items").getJSONObject(i);assertFalse(app.getBoolean("preview"));assertTrue(app.getBoolean("tv"));}
        assertTrue(ApkMirrorData.listing(fixture("tv"),ApkMirrorData.listUrl("",true,1),true,false).getJSONArray("items").length()>list.getJSONArray("items").length());
    }
    @Test public void realDetailUsesTvVariantsGalleryDescription()throws Exception {
        JSONObject detail=ApkMirrorData.detail(fixture("release"),release,29,new String[]{"armeabi-v7a"});
        assertTrue(detail.getString("description").contains("SWEET.TV"));assertEquals("tv.sweet.tvplayer",detail.getString("package"));
        assertEquals(6,detail.getJSONArray("screenshots").length());assertTrue(detail.getJSONArray("screenshots").getString(0).contains("1024x576"));assertEquals(1,detail.getJSONArray("variants").length());
        JSONObject variant=detail.getJSONArray("variants").getJSONObject(0);assertTrue(variant.getBoolean("compatible"));assertTrue(variant.getBoolean("bundle"));assertEquals(21,variant.getInt("minSdk"));assertTrue(detail.getString("image").startsWith("https://"));
        assertFalse(ApkMirrorData.detail(fixture("release"),release,29,new String[]{"x86"}).getJSONArray("variants").getJSONObject(0).getBoolean("compatible"));
    }
    @Test public void fileHashIsNotCertificateFingerprint()throws Exception {
        JSONObject spec=ApkMirrorData.downloadSpec(fixture("variant"),release+"sweet-tv-android-tv-3-61-0-android-apk-download/");
        assertEquals("f2075dc9d27a5a9186a753c8763b957f033581de30f89516a5e52887b8ce9c49",spec.getString("sha256"));assertEquals("tv.sweet.tvplayer",spec.getString("package"));assertTrue(spec.getBoolean("bundle"));
        assertTrue(ApkMirrorData.fileLink(fixture("download-page"),spec.getString("landing")).startsWith("https://www.apkmirror.com/wp-content/themes/APKMirror/download.php?"));
    }
    @Test public void redirectsAndImageReferencesCannotEscapeSource(){
        for(String bad:new String[]{"http://www.apkmirror.com/apk/test/","https://www.apkmirror.com.evil.test/apk/test/","https://evil.test/","file:///etc/passwd","https://user@www.apkmirror.com/apk/test/","https://www.apkmirror.com:8443/apk/test/","https://www.apkmirror.com/apk/%2e%2e/","javascript:alert(1)"})assertEquals(bad,"",ApkMirrorData.pageUrl(bad));
        assertEquals("",ApkMirrorData.imageUrl("https://www.apkmirror.com/wp-content/themes/APKMirror/ap_resize/ap_resize.php?src=http%3A%2F%2F192.168.1.1%2Ftest.png"));
        assertFalse(ApkMirrorData.downloadUrl("https://evil.test/test.apk"));assertFalse(ApkMirrorData.downloadUrl("http://downloadr2.apkmirror.com/wp-content/uploads/test.apk"));
        assertTrue(ApkMirrorData.downloadUrl("https://downloadr2.apkmirror.com/wp-content/uploads/2026/01/test.apk?x=1"));
        assertTrue(ApkMirrorData.downloadUrl("https://eb5e7388c3df147b74dd2379b7cf8323.r2.cloudflarestorage.com/downloadprod/wp-content/uploads/2026/test.apkm?signature=example"));
        assertFalse(ApkMirrorData.downloadUrl("https://other.r2.cloudflarestorage.com/downloadprod/wp-content/uploads/2026/test.apkm"));
        String search=ApkMirrorData.listUrl("TV & games",true,1);assertEquals(search,ApkMirrorData.pageUrl(search));
    }
    @Test public void unknownMarkupAndBotChecksFailClosed()throws Exception {
        try{ApkMirrorData.listing("<html><title>Just a moment...</title></html>",ApkMirrorData.ORIGIN,true,true);fail();}catch(ApkMirrorData.StoreFailure e){assertEquals("blocked",e.code);}
        try{ApkMirrorData.detail("<html>Changed</html>",release,29,new String[]{"arm64-v8a"});fail();}catch(ApkMirrorData.StoreFailure e){assertEquals("changed",e.code);}
        assertFalse(ApkMirrorData.supports("arm64-v8a",new String[]{"armeabi-v7a"}));assertEquals(27,ApkMirrorData.androidSdk("Android 8.1+"));assertEquals(0,ApkMirrorData.androidSdk("Unknown"));
    }
    @Test public void emptySearchDoesNotBorrowSidebarResults()throws Exception{
        String html="<div id='content'><div class='listWidget'>No APKs found</div></div><aside id='sidebar'><div class='listWidget'><h5 class='widgetHeader'>Popular In Last 7 Days</h5><div class='appRow'><h5 class='appRowTitle'><a href='/apk/example/popular/'>Popular app</a></h5></div></div></aside>";
        JSONObject result=ApkMirrorData.listing(html,ApkMirrorData.listUrl("missing",true,1),true,true);assertEquals(0,result.getJSONArray("items").length());assertEquals(1,result.getJSONArray("popular").length());
    }
    @Test public void cacheSurvivesRestartAndExpires()throws Exception {
        File dir=Files.createTempDirectory("home-store-test").toFile();StoreCache cache=new StoreCache(dir);cache.put("test",new JSONObject().put("savedAt",123).put("items",new JSONArray()));
        assertEquals(123,new StoreCache(dir).get("test").getLong("savedAt"));assertNull(cache.get("absent"));
        for(File f:dir.listFiles())f.setLastModified(System.currentTimeMillis()-StoreCache.MAX_AGE-1000);assertNull(cache.get("test"));cache.trim();assertEquals(0,dir.listFiles().length);dir.delete();
    }
    @Test public void companionAppHasAnActualReleaseRoute()throws Exception {
        JSONObject detail=ApkMirrorData.detail(fixture("helper"),"https://www.apkmirror.com/apk/apkmirror/apkmirror-installer-official/",29,new String[]{"armeabi-v7a"});
        assertEquals("com.apkmirror.helper.prod",detail.getString("package"));assertTrue(detail.getJSONArray("releases").length()>0);
        assertTrue(detail.getJSONArray("releases").getJSONObject(0).getString("url").contains("apkmirror-installer-official-2-0-3"));
    }
    @Test public void writeBrowserEvidenceFromActualSource()throws Exception {
        JSONObject data=new JSONObject().put("list",ApkMirrorData.listing(fixture("search"),ApkMirrorData.listUrl("Android TV",true,1),true,true)).put("detail",ApkMirrorData.detail(fixture("release"),release,29,new String[]{"armeabi-v7a"}));
        Path out=Paths.get("../test-results/store/source-data.json");Files.createDirectories(out.getParent());Files.write(out,data.toString(2).getBytes("UTF-8"));
    }
}
