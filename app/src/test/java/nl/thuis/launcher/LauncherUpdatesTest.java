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
            .put("assets",new JSONArray().put(new JSONObject().put("state","uploaded")
                .put("name",name).put("size",3).put("digest","sha256:"+HASH)
                .put("browser_download_url","https://github.com/" + UpdateFeed.PROJECT + "/releases/download/" + tag + "/" + name)));
    }
    @Test public void releasesAreComparedNumericallyIncludingPreviewsAndStable() throws Exception {
        JSONArray releases = new JSONArray().put(release("0.7.0-dev101")).put(release("0.7.0-dev9"))
            .put(release("0.8.0-dev1").put("draft",true)).put(release("0.7.0-dev100"));
        assertEquals("0.7.0-dev101",UpdateFeed.select(releases,"0.7.0-dev99").version);
        assertNull(UpdateFeed.select(releases,"0.7.0-dev101"));
        releases.put(release("0.7.0"));
        assertEquals("0.7.0",UpdateFeed.select(releases,"0.7.0-dev101").version);
        assertNull(UpdateFeed.select(releases,"0.7.0"));
    }
    @Test public void unrelatedAndIncompleteAssetsAreNotUpdates() throws Exception {
        for (String field : new String[]{"digest","browser_download_url","name","size","state"}) {
            JSONObject item = release("0.8.0");
            item.getJSONArray("assets").getJSONObject(0).put(field,"bad");
            assertNull(field,UpdateFeed.select(new JSONArray().put(item),"0.7.0"));
        }
        assertNull(UpdateFeed.select(new JSONArray().put(release("0.8.0").put("published_at","")),"0.7.0"));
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
        saved.edit().putString("version", "0.7.0-dev41").putString("sha", HASH).putInt("bytes", 3)
            .putLong("next", System.currentTimeMillis() + LauncherUpdates.INTERVAL).commit();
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
