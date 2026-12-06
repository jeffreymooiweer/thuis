package nl.thuis.launcher;

import static org.junit.Assert.*;
import android.app.Activity;
import android.content.SharedPreferences;
import android.content.pm.Signature;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URL;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class LauncherUpdatesTest {
    private static final String HASH = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
    private JSONObject release(String version) throws Exception {
        String tag = "v" + version, name = "Thuis-" + version + ".apk";
        return new JSONObject().put("tag_name", tag).put("published_at", "2026-12-01T00:00:00Z")
            .put("draft",false).put("prerelease",version.contains("-dev")).put("target_commitish",version.contains("-dev")?"dev":"main")
            .put("assets",new JSONArray().put(new JSONObject().put("state","uploaded")
                .put("name",name).put("size",3).put("digest","sha256:"+HASH)
                .put("browser_download_url","https://github.com/" + UpdateFeed.PROJECT + "/releases/download/" + tag + "/" + name)));
    }
    @Test public void releasesAreComparedNumericallyIncludingPreviewsAndStable() throws Exception {
        assertTrue(UpdateFeed.compare("0.7.1-dev101","0.7.1-dev99")>0);
        assertTrue(UpdateFeed.compare("0.7.1","0.7.1-dev101")>0);
        assertTrue(UpdateFeed.compare("0.7.1-dev48","0.7.0")>0);
        assertEquals(0, UpdateFeed.compare("0.7.0","0.7.0"));
        for (boolean experimental : new boolean[]{true,false}) {
            String version = experimental ? "0.7.1-dev48" : "0.7.0";
            assertEquals(version,UpdateFeed.published(release(version),version,experimental).version);
            assertThrows(IOException.class,()->UpdateFeed.published(release(version),version,!experimental));
            for (String field : new String[]{"draft","prerelease","target_commitish","tag_name","published_at"}) {
                JSONObject wrong=release(version);
                wrong.put(field,field.equals("draft")?true:field.equals("prerelease")?!experimental:"");
                assertThrows(field,IOException.class,()->UpdateFeed.published(wrong,version,experimental));
            }
        }
    }
    @Test public void unrelatedAndIncompleteAssetsAreNotUpdates() throws Exception {
        for (String field : new String[]{"digest","browser_download_url","name","size","state"}) {
            JSONObject item = release("0.8.0");
            item.getJSONArray("assets").getJSONObject(0).put(field,"bad");
            assertThrows(field,IOException.class,()->UpdateFeed.published(item,"0.8.0",false));
        }
        assertFalse(UpdateFeed.trustedDownload(new URL("http://github.com/example")));
        assertFalse(UpdateFeed.trustedDownload(new URL("https://github.com.example.org/test")));
        assertTrue(UpdateFeed.trustedDownload(new URL("https://release-assets.githubusercontent.com/download")));
    }
    @Test public void downloadRequiresBothExactLengthAndDigest() throws Exception {
        UpdateFeed.Release target=new UpdateFeed.Release("0.8.0",HASH,3);
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        UpdateFeed.verifyCopy(new ByteArrayInputStream(new byte[]{97,98,99}),out,target);
        assertEquals("abc",out.toString("UTF-8"));
        for (byte[] bytes : new byte[][]{{97,98},{97,98,100},{97,98,99,100}}) {
            assertThrows(IOException.class,()->UpdateFeed.verifyCopy(new ByteArrayInputStream(bytes),new ByteArrayOutputStream(),target));
        }
    }
    @Test public void updatingRequiresTheInstalledPublishersSignature() {
        Signature github=new Signature(new byte[]{1}), other=new Signature(new byte[]{2});
        assertTrue(LauncherUpdates.sameSigner(new Signature[]{github},new Signature[]{github}));
        assertFalse(LauncherUpdates.sameSigner(new Signature[]{github},new Signature[]{other}));
        assertFalse(LauncherUpdates.sameSigner(new Signature[0],new Signature[0]));
    }

    @Test @LooperMode(LooperMode.Mode.PAUSED)
    public void automaticPreferenceSurvivesRestartAndKeepsManualChecksAvailable() throws Exception {
        ActivityController<Activity> screen = Robolectric.buildActivity(Activity.class).setup();
        Activity activity = screen.get();
        FrameLayout root = new FrameLayout(activity);
        activity.setContentView(root);
        SharedPreferences prefs = activity.getSharedPreferences("launcher-updates", 0);
        prefs.edit().putString("offerBranch", "dev").putString("version", "0.7.0-dev49").putString("sha", HASH).putInt("bytes", 3)
                .putLong("lastCheckAt", System.currentTimeMillis()).commit();
        List<JSONObject> states = new ArrayList<>();
        AtomicInteger requests = new AtomicInteger();
        UpdateFeed.Source feed = (installed, experimental) -> {
            requests.incrementAndGet();
            return new UpdateFeed.Release("0.7.0-dev49", HASH, 3);
        };
        LauncherUpdates updates = new LauncherUpdates(activity, root, "0.7.0-dev48", () -> {}, states::add, feed, System::currentTimeMillis);
        try {
            updates.resume();
            updates.menuAction(HomeContent.data("op", "open"));
            assertTrue(states.get(0).getBoolean("automaticChecks"));
            updates.menuAction(HomeContent.data("op", "setAutomatic", "enabled", false));
            assertFalse(states.get(states.size()-1).getBoolean("automaticChecks"));
            awaitCheck(states);
            assertEquals(1, requests.get());
            updates.closeMenu();
            updates.homeVisible(true);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(0, root.getChildCount());
            updates.close();

            states.clear();
            prefs.edit().remove("lastCheckAt").commit();
            updates = new LauncherUpdates(activity, root, "0.7.0-dev48", () -> {}, states::add, feed, System::currentTimeMillis);
            updates.resume();
            updates.homeVisible(true);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofHours(7));
            assertEquals(0, root.getChildCount());
            updates.menuAction(HomeContent.data("op", "open"));
            assertFalse(states.get(0).getBoolean("busy"));
            assertFalse(states.get(0).getBoolean("automaticChecks"));
            assertEquals(1, requests.get());

            updates.menuAction(HomeContent.data("op", "check"));
            assertTrue(states.get(states.size()-1).getBoolean("busy"));
            awaitCheck(states);
            assertEquals(2, requests.get());
            assertFalse(states.get(states.size()-1).getBoolean("automaticChecks"));
            assertEquals("0.7.0-dev49", states.get(states.size()-1).getString("available"));
            assertTrue(prefs.getLong("lastCheckAt", 0) > 0);
            assertFalse(prefs.getBoolean("lastCheckFailed", true));

            prefs.edit().remove("lastCheckAt").commit();
            updates.menuAction(HomeContent.data("op", "setAutomatic", "enabled", true));
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4));
            awaitCheck(states);
            assertTrue(states.get(states.size()-1).getBoolean("automaticChecks"));
            assertEquals(3, requests.get());
        } finally {
            updates.close();
            screen.pause().stop().destroy();
        }
    }

    @Test @LooperMode(LooperMode.Mode.PAUSED)
    public void elapsedTimeAcrossShortVisitsCountsTowardTheHourlyCheck() throws Exception {
        ActivityController<Activity> screen = Robolectric.buildActivity(Activity.class).setup();
        Activity activity = screen.get();
        SharedPreferences prefs = activity.getSharedPreferences("launcher-updates", 0);
        // dev48 stored its next deadline, including after a failed check, without the check time.
        prefs.edit().putString("offerBranch", "dev")
                .putLong("next", System.currentTimeMillis() + Duration.ofHours(5).toMillis()).commit();
        CountDownLatch first = new CountDownLatch(1), finishFirst = new CountDownLatch(1), overdue = new CountDownLatch(1);
        AtomicInteger requests = new AtomicInteger();
        List<JSONObject> states = new ArrayList<>();
        long wallTimeAtBoot = System.currentTimeMillis() - android.os.SystemClock.elapsedRealtime();
        LauncherUpdates updates = new LauncherUpdates(activity, new FrameLayout(activity), "0.7.1-dev49",
                () -> {}, states::add, (installed, experimental) -> {
                    if (requests.incrementAndGet() == 1) {
                        first.countDown();
                        assertTrue(finishFirst.await(3, TimeUnit.SECONDS));
                    }
                    else overdue.countDown();
                    return null;
                }, () -> wallTimeAtBoot + android.os.SystemClock.elapsedRealtime());
        org.robolectric.shadows.ShadowLooper main = Shadows.shadowOf(Looper.getMainLooper());
        try {
            updates.resume();
            main.idleFor(Duration.ofSeconds(4));
            assertTrue(first.await(3, TimeUnit.SECONDS));
            // Opening during the in-flight check observes it without starting another.
            updates.menuAction(HomeContent.data("op", "open"));
            finishFirst.countDown();
            awaitCheck(states);
            assertFalse(prefs.contains("next"));
            assertEquals(1, requests.get());
            updates.closeMenu();
            assertTrue(prefs.getLong("lastCheckAt", 0) > 0);
            updates.pause();
            main.idleFor(Duration.ofMinutes(40));
            updates.resume();
            main.idleFor(Duration.ofSeconds(4));
            main.idleFor(Duration.ofMinutes(2));
            assertEquals(1, requests.get());
            updates.pause();
            main.idleFor(Duration.ofMinutes(17));
            updates.resume();
            main.idleFor(Duration.ofSeconds(4));
            assertEquals(1, requests.get());
            updates.pause();
            main.idleFor(Duration.ofMinutes(1));
            updates.resume();
            main.idleFor(Duration.ofSeconds(4));
            assertTrue("Should check on return after one hour", overdue.await(3, TimeUnit.SECONDS));
            assertEquals(2, requests.get());
        } finally {
            finishFirst.countDown();
            updates.close();
            screen.pause().stop().destroy();
        }
    }

    @Test @LooperMode(LooperMode.Mode.PAUSED)
    public void changingBranchDiscardsLateOffersAndKeepsBothPreferences() throws Exception {
        ActivityController<Activity> screen = Robolectric.buildActivity(Activity.class).setup();
        Activity activity = screen.get();
        FrameLayout root = new FrameLayout(activity);
        SharedPreferences prefs = activity.getSharedPreferences("launcher-updates",0);
        List<JSONObject> states = new ArrayList<>();
        List<Boolean> branches = java.util.Collections.synchronizedList(new ArrayList<>());
        CountDownLatch finishDev = new CountDownLatch(1);
        UpdateFeed.Source feed = (installed, experimental) -> {
            branches.add(experimental);
            if (experimental) finishDev.await(4,TimeUnit.SECONDS);
            return new UpdateFeed.Release(experimental?"0.7.1-dev49":"0.7.1",HASH,3);
        };
        LauncherUpdates updates = new LauncherUpdates(activity,root,"0.7.0",()->{},states::add,feed,System::currentTimeMillis);
        try {
            updates.menuAction(HomeContent.data("op","open"));
            assertTrue(states.get(0).getBoolean("experimentalUpdates"));
            updates.menuAction(HomeContent.data("op","setExperimental","enabled",false));
            finishDev.countDown();
            awaitCheck(states);
            assertEquals(java.util.Arrays.asList(true,false),branches);
            assertEquals("main",prefs.getString("offerBranch",""));
            assertEquals("0.7.1",prefs.getString("version",""));
            for (JSONObject state : states) assertNotEquals("0.7.1-dev49",state.optString("available"));
            updates.menuAction(HomeContent.data("op","setAutomatic","enabled",false));
            updates.close();
            states.clear();
            updates = new LauncherUpdates(activity,root,"0.7.0",()->{},states::add,feed,System::currentTimeMillis);
            updates.menuAction(HomeContent.data("op","open"));
            assertFalse(states.get(0).getBoolean("experimentalUpdates"));
            assertEquals("0.7.1",states.get(0).getString("available"));
            updates.menuAction(HomeContent.data("op","setExperimental","enabled",true));
            assertEquals("",states.get(states.size()-1).getString("available"));
            assertFalse(prefs.contains("version"));
            assertEquals(2,branches.size());
            updates.menuAction(HomeContent.data("op","check"));
            awaitCheck(states);
            assertEquals(java.util.Arrays.asList(true,false,true),branches);
            assertEquals("dev",prefs.getString("offerBranch",""));
        } finally {
            finishDev.countDown();
            updates.close();
            screen.pause().stop().destroy();
        }
    }

    @Test public void aSelfUpdateReopensOnceOnlyForTheNewlyInstalledVersion() throws Exception {
        ActivityController<Activity> screen=Robolectric.buildActivity(Activity.class).setup();
        Activity activity=screen.get();
        SharedPreferences session=activity.getSharedPreferences("store-installer",0);
        long version=androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(
                activity.getPackageManager().getPackageInfo(activity.getPackageName(),0));
        session.edit().putString("package","some.other.app").putLong("version",version).commit();
        StoreInstallReceiver.reopenUpdatedLauncher(activity);
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
        session.edit().putString("package",activity.getPackageName()).putLong("version",version+1).commit();
        StoreInstallReceiver.reopenUpdatedLauncher(activity);
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
        session.edit().putLong("version",version).commit();
        StoreInstallReceiver.reopenUpdatedLauncher(activity);
        assertEquals(MainActivity.class.getName(),Shadows.shadowOf(activity).getNextStartedActivity().getComponent().getClassName());
        StoreInstallReceiver.reopenUpdatedLauncher(activity);
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
        screen.pause().stop().destroy();
    }

    private static void awaitCheck(List<JSONObject> states) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (states.get(states.size()-1).optBoolean("busy") && System.nanoTime() < deadline) {
            Thread.sleep(5);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
        }
        assertFalse("The update check did not finish", states.get(states.size()-1).optBoolean("busy"));
    }

    @Test @LooperMode(LooperMode.Mode.PAUSED)
    public void reminderPreservesFocusAndLaterOnlyDismissesThatVersion() {
        ActivityController<Activity> screen = Robolectric.buildActivity(Activity.class).setup();
        Activity activity = screen.get();
        FrameLayout root = new FrameLayout(activity);
        Button tile = new Button(activity);
        tile.setFocusableInTouchMode(true);
        root.addView(tile);
        activity.setContentView(root);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertTrue(tile.requestFocus());
        assertSame(tile, root.findFocus());
        SharedPreferences saved = activity.getSharedPreferences("launcher-updates", 0);
        saved.edit().putString("offerBranch", "dev").putString("version", "0.7.0-dev41").putString("sha", HASH).putInt("bytes", 3)
            .putLong("lastCheckAt", System.currentTimeMillis()).commit();
        int[] opens = {0};
        LauncherUpdates updates = new LauncherUpdates(activity, root, "0.7.0-dev40", () -> opens[0]++, s -> {});
        try {
            updates.resume();
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4));
            LinearLayout banner = (LinearLayout)root.getChildAt(1);
            assertNotNull(banner);
            assertTrue(((TextView)banner.getChildAt(0)).getText().toString().contains("0.7.0-dev41"));
            int width = 1280, height = 720;
            root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
            root.layout(0,0,width,height);
            FrameLayout.LayoutParams placement = (FrameLayout.LayoutParams)banner.getLayoutParams();
            assertEquals(Gravity.TOP | Gravity.RIGHT, placement.gravity);
            assertEquals(placement.topMargin,banner.getTop());
            assertEquals(width-placement.rightMargin,banner.getRight());
            assertTrue(banner.getWidth() > 0 && banner.getWidth() < width/2);
            assertTrue(banner.getHeight() > 0 && banner.getHeight() < height/3);
            assertEquals(255,Color.alpha(((GradientDrawable)banner.getBackground()).getColor().getDefaultColor()));
            assertSame(tile, root.findFocus());
            LinearLayout actions = (LinearLayout)banner.getChildAt(1);
            assertTrue(actions.getChildAt(0).isFocusable());
            assertTrue(actions.getChildAt(1).requestFocus());
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(18));
            assertEquals(2, root.getChildCount());
            assertTrue(actions.getChildAt(1).performClick());
            assertEquals(1, root.getChildCount());
            assertSame(tile,root.findFocus());
            updates.close();

            updates = new LauncherUpdates(activity, root, "0.7.0-dev40", () -> opens[0]++, s -> {});
            updates.resume();
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4));
            assertEquals(1, root.getChildCount());
            updates.close();

            saved.edit().putString("version", "0.7.0-dev42").commit();
            updates = new LauncherUpdates(activity, root, "0.7.0-dev40", () -> opens[0]++, s -> {});
            updates.homeVisible(false);
            updates.resume();
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4));
            assertEquals(1, root.getChildCount());
            updates.homeVisible(true);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(2, root.getChildCount());
            banner = (LinearLayout)root.getChildAt(1);
            assertTrue(((TextView)banner.getChildAt(0)).getText().toString().contains("0.7.0-dev42"));
            ((LinearLayout)banner.getChildAt(1)).getChildAt(0).performClick();
            assertEquals(1, opens[0]);
            assertEquals(1, root.getChildCount());
        } finally {
            updates.close();
            screen.pause().stop().destroy();
        }
    }
}
