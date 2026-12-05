package nl.thuis.launcher;

import static nl.thuis.launcher.HomeContent.data;
import static org.junit.Assert.*;

import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "nl-rNL-land")
@LooperMode(LooperMode.Mode.PAUSED)
public class NativeEntryTest {
  private <T> T find(View root, Class<T> cls) {
    if (cls.isInstance(root)) return cls.cast(root);
    if (root instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) root;
      for (int i = 0; i < group.getChildCount(); i++) {
        T child = find(group.getChildAt(i), cls);
        if (child != null) return child;
      }
    }
    return null;
  }

  @Test
  public void menusKeepHomePaintedAndReuseOneWebViewUntilMemoryIsNeeded() throws Exception {
    new LauncherConfig(RuntimeEnvironment.getApplication())
        .save(data("language", "nl", "wizard", data("status", "done")));
    ActivityController<MainActivity> controller =
        Robolectric.buildActivity(MainActivity.class).setup();
    try {
      MainActivity activity = controller.get();
      View root = activity.getWindow().getDecorView();
      NativeHome home = find(root, NativeHome.class);
      assertNotNull(home);
      assertTrue(home.isActive());
      assertNull(find(root, WebView.class));
      home.route("settings");
      NativeSettings settings = find(root, NativeSettings.class);
      assertNotNull(settings);
      assertNull(find(root, WebView.class));
      assertFalse(home.isActive());
      for (String action :
          new String[] {
            "languageSettings",
            "homeLayout",
            "services",
            "displaySettings",
            "screensaverSettings",
            "tvSettings",
            "advancedSettings",
            "helpSettings",
            "close"
          }) assertNotNull(settings.findViewWithTag("settings/" + action));
      View help = settings.findViewWithTag("settings/helpSettings");
      help.performClick();
      WebView sheet = find(root, WebView.class);
      assertNotNull(sheet);
      assertEquals(View.VISIBLE, settings.getVisibility());
      assertEquals(View.INVISIBLE, sheet.getVisibility());
      activity.onBackPressed();
      assertFalse(activity.isFinishing());
      assertEquals("helpSettings", settings.selectedAction());
      assertNull(find(root, WebView.class));
      help.performClick();
      sheet = find(root, WebView.class);
      MainActivity.Bridge bridge = activity.new Bridge();
      bridge.request("ready", "{}");
      Shadows.shadowOf(Looper.getMainLooper()).idle();
      bridge.request("nativeHome", "{}");
      Shadows.shadowOf(Looper.getMainLooper()).idle();
      assertSame(sheet, find(root, WebView.class));
      assertEquals(View.GONE, sheet.getVisibility());
      assertSame(settings, find(root, NativeSettings.class));
      assertEquals("helpSettings", settings.selectedAction());
      assertFalse(home.isActive());
      activity.onBackPressed();
      assertNull(find(root, NativeSettings.class));
      assertTrue(home.isActive());
      home.route("settings");
      find(root, NativeSettings.class).findViewWithTag("settings/displaySettings").performClick();
      assertSame(sheet, find(root, WebView.class));
      bridge.request("nativeHome", "{}");
      Shadows.shadowOf(Looper.getMainLooper()).idle();
      activity.onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW);
      assertNull(find(root, WebView.class));
    } finally {
      controller.pause().stop().destroy();
    }
  }

  @Test
  public void aNewInstallationStartsWithTheOriginalWizard() {
    RuntimeEnvironment.getApplication().getSharedPreferences("thuis", 0).edit().clear().commit();
    ActivityController<MainActivity> controller =
        Robolectric.buildActivity(MainActivity.class).setup();
    try {
      View root = controller.get().getWindow().getDecorView();
      assertNotNull(find(root, WebView.class));
      assertFalse(find(root, NativeHome.class).isActive());
    } finally {
      controller.pause().stop().destroy();
    }
  }
}
