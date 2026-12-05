package nl.thuis.launcher;

import android.app.Activity;
import android.content.Intent;
import android.provider.Settings;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.io.*;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
public class ApkMirrorStoreTest {
    Activity activity;ApkMirrorStore store;List<JSONObject> events;
    @Before public void start(){activity=Robolectric.buildActivity(Activity.class).setup().get();events=Collections.synchronizedList(new ArrayList<>());store=new ApkMirrorStore(activity,(type,event)->events.add(event));}
    @After public void stop(){store.close();activity.finish();}
    void field(String key,Object value)throws Exception{Field f=ApkMirrorStore.class.getDeclaredField(key);f.setAccessible(true);f.set(store,value);}
    @Test public void cannotDownloadAnUnreviewedOrIncompatibleVariant()throws Exception{
        store.request(new JSONObject().put("op","download").put("url","https://www.apkmirror.com/apk/example/test/unknown/"));
        assertEquals("reopen",events.get(0).getString("error"));
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
    }
    @Test public void cachedCatalogueCanBeReadWithoutANetworkRequest()throws Exception{
        String url=ApkMirrorData.listUrl("cached-fixture",true,1);
        StoreCache cache=new StoreCache(new File(activity.getCacheDir(),"store-catalogue"));cache.put("v2|"+url+"|stable=true",new JSONObject().put("op","list").put("items",new JSONArray()).put("savedAt",System.currentTimeMillis()));
        // Any network request would be rejected; a fresh cache entry must still work.
        field("blockedUntil",System.currentTimeMillis()+600000L);
        store.request(new JSONObject().put("op","list").put("query","cached-fixture").put("requestId","cache_test"));
        long until=System.currentTimeMillis()+2000;while(events.isEmpty()&&System.currentTimeMillis()<until)Thread.sleep(10);
        assertFalse(events.isEmpty());assertTrue(events.get(0).getBoolean("cached"));assertFalse(events.get(0).optBoolean("refreshing"));assertFalse(events.get(0).has("error"));
    }
    @Test public void explicitInstallDoesNotContinueWhilePermissionIsDenied()throws Exception{
        File root=new File(activity.getCacheDir(),"store-downloads");root.mkdirs();File apk=new File(root,"test.apk");Files.write(apk.toPath(),new byte[]{1});
        field("readyFile",apk);field("readySpec",new JSONObject().put("bundle",false).put("package","test.package"));
        store.request(new JSONObject().put("op","status"));assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
        store.request(new JSONObject().put("op","install"));org.robolectric.shadows.ShadowLooper.runUiThreadTasks();
        Intent intent=Shadows.shadowOf(activity).getNextStartedActivity();assertNotNull(intent);assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,intent.getAction());assertEquals("package:nl.thuis.launcher",intent.getDataString());
        store.resume();assertNull(Shadows.shadowOf(activity).getNextStartedActivity());assertEquals("permission",events.get(events.size()-1).getString("status"));
    }
    @Test public void bundleUsesHomesInstallPermissionWithoutExternalHelper()throws Exception{
        File root=new File(activity.getCacheDir(),"store-downloads");root.mkdirs();File apk=new File(root,"test.apkm");Files.write(apk.toPath(),new byte[]{1});
        field("readyFile",apk);field("readySpec",new JSONObject().put("bundle",true).put("package","example.app"));store.request(new JSONObject().put("op","install"));org.robolectric.shadows.ShadowLooper.runUiThreadTasks();
        Intent intent=Shadows.shadowOf(activity).getNextStartedActivity();assertNotNull(intent);assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,intent.getAction());assertEquals("package:nl.thuis.launcher",intent.getDataString());
        assertEquals("permission",events.get(events.size()-1).getString("status"));
    }
}
