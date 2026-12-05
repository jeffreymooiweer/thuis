package nl.thuis.launcher;

import static nl.thuis.launcher.HomeContent.data;
import static org.junit.Assert.*;

import android.app.Activity;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.webkit.*;
import androidx.recyclerview.widget.RecyclerView;
import java.io.*;
import java.nio.file.Files;
import java.time.Duration;
import java.util.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "nl-rNL-w960dp-h540dp-land-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class NativeHomeTest {
  private ActivityController<Activity> controller;
  private Activity activity;
  private NativeHome home;
  private HomeContent model;
  private JSONObject query;
  private String action;
  private JSONObject payload;
  private int width = 1920, height = 1080;

  @Before
  public void setup() throws Exception {
    controller = Robolectric.buildActivity(Activity.class).setup();
    activity = controller.get();
    new LauncherConfig(activity).save(data("language", "nl", "wizard", data("status", "done")));
    model = new HomeContent(new LauncherConfig(activity).snapshot());
    model
        .home()
        .put(
            "slider",
            data("enabled", true, "sources", new JSONArray().put("plex"), "mode", "recent"));
    model
        .home()
        .put(
            "rowOrder", new JSONArray(Arrays.asList("apps", "continue", "recent", "now", "today")));
    model.display = data("animations", false, "previews", false, "memorySaving", true);
    JSONArray apps = new JSONArray();
    for (String name :
        new String[] {
          "Plex", "Netflix", "YouTube", "Disney+", "Prime Video", "Videoland", "Spotify"
        }) apps.put(data("package", "test." + name, "name", name));
    model.event("apps", data("apps", apps));
    JSONArray media = new JSONArray();
    String[][] films = {
      {"Charge", "charge"},
      {"Spring", "spring"},
      {"Wing It!", "wing-it"},
      {"Cosmos Laundromat", "cosmos-laundromat"}
    };
    for (String[] film : films)
      media.put(
          data(
              "id",
              film[1],
              "title",
              film[0],
              "type",
              "movie",
              "libraryId",
              "films",
              "art",
              "art/" + film[1] + ".webp",
              "thumb",
              "art/" + film[1] + ".webp",
              "year",
              "2022",
              "duration",
              7200000,
              "summary",
              "Een film uit je eigen bibliotheek."));
    model.event(
        "library",
        data(
            "libraries",
            new JSONArray().put(data("id", "films", "name", "Films")),
            "recent",
            media,
            "continuing",
            media));
    mount(null);
  }

  private void mount(Bundle saved) {
    home =
        new NativeHome(
            activity,
            model,
            new HomeArtwork(
                uri -> {
                  try {
                    return new WebResourceResponse(
                        "image/webp",
                        null,
                        200,
                        "OK",
                        Collections.emptyMap(),
                        activity.getAssets().open(uri.getPath().substring(1)));
                  } catch (IOException e) {
                    return new WebResourceResponse(
                        "text/plain",
                        null,
                        404,
                        "Not found",
                        Collections.emptyMap(),
                        new ByteArrayInputStream(new byte[0]));
                  }
                },
                8 * 1024 * 1024),
            new NativeHome.Actions() {
              public void request(String name, JSONObject obj) {
                action = name;
                payload = obj;
                if (name.equals("catalog")) query = obj;
              }

              public void page(String name, JSONObject obj) {
                action = name;
                payload = obj;
              }
            },
            saved);
    activity.setContentView(home);
    frames();
  }

  private void frames() {
    for (int i = 0; i < 4; i++) {
      home.measure(
          View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
          View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
      home.layout(0, 0, width, height);
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(35));
    }
  }

  @Test public void visibleDigitalHomeRefreshesSharedProgrammes() throws Exception {
    String source="tuner_aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    model.config.getJSONObject("liveTv").put("homeSource",source).put("homeNow",true);
    model.event("liveTv",data("sources",new JSONArray().put(data("id",source,"name","Digitaal"))));
    home.foreground(true);
    home.event("homeTv",data("requestId",payload.optString("requestId"),"now",new JSONArray(),"today",new JSONArray()));
    action="";home.event("tvListingsChanged",new JSONObject());
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(751));
    assertEquals("homeTv",action);assertEquals("feed",payload.optString("op"));
    home.active(false);action="";home.event("tvListingsChanged",new JSONObject());
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));assertEquals("",action);
  }

  @After
  public void cleanup() {
    if (home != null) home.close();
    controller.pause().stop().destroy();
  }

  @Test
  @Config(sdk = {26, 28})
  public void remoteAppLaunchReturnAndReordering() {
    RecyclerView apps = home.findViewWithTag("row/apps");
    assertNotNull(apps);
    View tile = apps.getChildAt(1);
    assertTrue(tile.requestFocus());
    String anchor = (String) tile.getTag();
    tile.performClick();
    assertEquals("launchApp", action);
    assertEquals(anchor.substring(5), payload.optString("package"));
    home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT));
    View first = apps.getChildAt(0);
    first.requestFocus();
    assertTrue(
        home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT)));
    assertEquals("nav/home", home.findFocus().getTag());
    assertTrue(
        home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)));
    assertEquals(first.getTag(), home.findFocus().getTag());
    assertTrue(
        home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN)));
    frames();
    assertTrue(home.focusTag().startsWith("continue/"));
    assertEquals(0f, apps.getAlpha(), 0f);
    assertTrue(home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_UP)));
    frames();
    assertEquals(first.getTag(), home.findFocus().getTag());
    assertEquals(1f, apps.getAlpha(), 0f);
    first.performLongClick();
    home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT));
    frames();
    home.findViewWithTag(first.getTag()).performClick();
    assertEquals("saveConfig", action);
    assertEquals(
        first.getTag().toString().substring(5), model.home().optJSONArray("apps").optString(1));
    home.findViewWithTag("nav/settings").performClick();
    assertEquals("settings", action);
    home.route("apps");
    frames();
    assertNotNull(home.findViewWithTag("row/allApps"));
    assertTrue(home.back());
    frames();
    assertNotNull(home.findViewWithTag("row/apps"));
  }

  private void response(int offset, int count, int total) {
    assertEquals(offset, query.optInt("offset"));
    JSONArray batch = new JSONArray();
    for (int i = offset; i < offset + count; i++)
      batch.put(
          data(
              "id",
              "plex:" + i,
              "provider",
              "plex",
              "nativeId",
              "" + i,
              "type",
              "movie",
              "title",
              "Film " + i));
    home.event(
        "catalog",
        data(
            "requestId",
            query.optString("requestId"),
            "items",
            batch,
            "next",
            offset + count < total ? offset + count : -1,
            "total",
            total));
    frames();
  }

  @Test
  public void twoThousandRecordsStayVirtualAndKeepFocusAcrossRecreation() {
    home.route("library");
    frames();
    assertEquals("films", query.optString("libraryId"));
    response(0, 1000, 2000);
    home.findViewWithTag("library/more").performClick();
    response(1000, 1000, 2000);
    RecyclerView grid = home.findViewWithTag("row/catalog");
    assertEquals(2000, grid.getAdapter().getItemCount());
    assertTrue(grid.getChildCount() > 0 && grid.getChildCount() < 40);
    grid.scrollToPosition(1554);
    frames();
    View poster = home.findViewWithTag("catalog/plex:1554");
    assertNotNull(poster);
    poster.requestFocus();
    poster.performClick();
    assertEquals("nativeDetail", action);
    assertEquals("plex:1554", payload.optString("id"));
    Bundle state = new Bundle();
    home.save(state);
    home.close();
    query = null;
    mount(state);
    response(0, 1000, 2000);
    response(1000, 1000, 2000);
    grid = home.findViewWithTag("row/catalog");
    assertEquals(2000, grid.getAdapter().getItemCount());
    assertTrue(grid.getChildCount() < 40);
    assertEquals("catalog/plex:1554", home.findFocus().getTag());
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  public void renderNativeHomeAt1080p() throws Exception {
    for (int i = 0; i < 16; i++) {
      Thread.sleep(24);
      frames();
    }
    android.widget.ImageView backdrop = (android.widget.ImageView) home.getChildAt(0);
    assertNotNull("Hero artwork was loaded", backdrop.getDrawable());
    assertEquals("Hero artwork retains its full image opacity", 255, backdrop.getImageAlpha());
    Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
    home.draw(new Canvas(bitmap));
    File dir =
        new File(System.getProperty("thuis.screenshots", "build"), "../native-dev39")
            .getCanonicalFile();
    Files.createDirectories(dir.toPath());
    try (FileOutputStream file = new FileOutputStream(new File(dir, "startscherm.png"))) {
      assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, file));
    }
    long visible = 0;
    for (int y = 0; y < height; y += 8)
      for (int x = 0; x < width; x += 8) if (Color.red(bitmap.getPixel(x, y)) > 60) visible++;
    assertTrue("native Home must paint artwork, controls and captions", visible > 300);
    bitmap.recycle();
  }
}
