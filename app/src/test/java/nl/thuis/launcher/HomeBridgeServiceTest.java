package nl.thuis.launcher;

import android.app.role.RoleManager;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import java.time.Duration;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ServiceController;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=31)
@LooperMode(LooperMode.Mode.PAUSED)
public class HomeBridgeServiceTest {
    private Context context;
    private ServiceController<HomeBridgeService> controller;
    private HomeBridgeService service;
    private RoleManager roles;
    @Before public void setup() {
        context=RuntimeEnvironment.getApplication();
        context.getSharedPreferences("thuis",0).edit().clear().commit();
        Settings.Global.putInt(context.getContentResolver(),Settings.Global.BOOT_COUNT,12);
        Settings.Secure.putInt(context.getContentResolver(),Settings.Secure.ACCESSIBILITY_ENABLED,1);
        Settings.Secure.putString(context.getContentResolver(),Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,"com.example.mapper/.Keys:nl.thuis.launcher/.HomeBridgeService");
        roles=context.getSystemService(RoleManager.class);
        Shadows.shadowOf(roles).addAvailableRole(RoleManager.ROLE_HOME);
        Shadows.shadowOf(roles).addHeldRole(RoleManager.ROLE_HOME);
        Shadows.shadowOf(context.getSystemService(PowerManager.class)).setIsInteractive(true);
        controller=Robolectric.buildService(HomeBridgeService.class).create();service=controller.get();
    }
    @After public void close() {controller.destroy();}
    private void drain() {Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));}
    private Intent launched() {return Shadows.shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity();}
    private void confirmHome() {HomeBridgeService.homeResumed(context);}
    private void recovery() {event(HomeBridgeService.RECOVERY_PACKAGE,HomeBridgeService.RECOVERY_ACTIVITY);}
    private void event(String pkg,String activity) {
        AccessibilityEvent e=AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
        e.setPackageName(pkg);e.setClassName(activity);service.onAccessibilityEvent(e);e.recycle();
    }
    private void assertHome(Intent intent) {
        assertNotNull(intent);assertEquals(MainActivity.class.getName(),intent.getComponent().getClassName());
        assertEquals(Intent.ACTION_MAIN,intent.getAction());assertTrue(intent.hasCategory(Intent.CATEGORY_HOME));
    }
    @Test public void broadcastBeforeServiceBindingIsRemembered() {
        new HomeBootReceiver().onReceive(context,new Intent(Intent.ACTION_BOOT_COMPLETED));
        assertNull(launched());assertTrue(HomeBridgeService.enabled(context));
        service.onServiceConnected();drain();assertHome(launched());assertNull(launched());
        confirmHome();assertEquals(12,HomeBridgeService.status(context).getInt("handledBoot"));
    }
    @Test public void serviceBeforeBootBroadcastDoesNotReopenHomeAfterUserLeaves() {
        service.onServiceConnected();drain();assertHome(launched());confirmHome();
        new HomeBootReceiver().onReceive(context,new Intent(Intent.ACTION_BOOT_COMPLETED));
        drain();assertNull(launched());
        service.onServiceConnected();drain();assertNull(launched());
        context.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON));drain();assertNull(launched());
    }
    @Test public void aNewBootIsHandledEvenIfTheBroadcastWasMissed() {
        confirmHome();Settings.Global.putInt(context.getContentResolver(),Settings.Global.BOOT_COUNT,13);
        service.onServiceConnected();drain();assertHome(launched());
    }
    @Test public void recoveryStormIsCoalescedAndHomeConfirmationCancelsQueuedLaunch() {
        confirmHome();service.onServiceConnected();drain();assertNull(launched());
        for(int i=0;i<40;i++)recovery();drain();assertHome(launched());assertNull(launched());
        recovery();confirmHome();drain();assertNull(launched());
        assertEquals(40+1,HomeBridgeService.status(context).getInt("recoveryEvents"));
    }
    @Test public void onlyExactHomeWindowsAreRedirected() {
        confirmHome();service.onServiceConnected();drain();
        event(HomeBridgeService.RECOVERY_PACKAGE,HomeBridgeService.RECOVERY_PACKAGE+".MainActivity");
        event("com.google.android.apps.tv.launcherx","com.google.android.apps.tv.launcherx.settings.SettingsActivity");
        event("com.android.tv.settings","com.android.tv.settings.MainSettings");
        event("com.netflix.ninja","com.netflix.ninja.MainActivity");drain();assertNull(launched());
        recovery();drain();assertHome(launched());
        event("com.google.android.apps.tv.launcherx","com.google.android.apps.tv.launcherx.home.HomeActivity");drain();assertHome(launched());
    }
    @Test public void optingOutOrChangingDefaultStopsRedirectsAndQueuedWork() {
        confirmHome();service.onServiceConnected();recovery();
        Shadows.shadowOf(roles).removeHeldRole(RoleManager.ROLE_HOME);
        Shadows.shadowOf(roles).addAvailableRole(RoleManager.ROLE_HOME);
        drain();assertNull(launched());
        assertFalse(service.onKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_HOME)));
        Shadows.shadowOf(roles).addHeldRole(RoleManager.ROLE_HOME);
        Settings.Secure.putString(context.getContentResolver(),Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,"com.example.mapper/.Keys");
        recovery();HomeBridgeService.boot(context);drain();assertNull(launched());assertFalse(HomeBridgeService.enabled(context));
    }
    @Test public void homeKeyIsHandledButOtherKeysAndCancelledPressesAreNotOpened() {
        confirmHome();service.onServiceConnected();drain();
        assertFalse(service.onKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_VOLUME_UP)));
        assertTrue(service.onKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_HOME)));
        KeyEvent cancelled=new KeyEvent(0,1,KeyEvent.ACTION_UP,KeyEvent.KEYCODE_HOME,0,0,0,0,KeyEvent.FLAG_CANCELED);
        assertTrue(service.onKeyEvent(cancelled));drain();assertNull(launched());
        assertTrue(service.onKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_HOME)));
        assertTrue(service.onKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_HOME)));
        drain();assertHome(launched());assertEquals("home-key",HomeBridgeService.status(context).getString("lastReason"));
    }
    @Test public void bootWhileScreenOffWaitsForWakeAndDoesNotWakeTheTv() {
        PowerManager power=context.getSystemService(PowerManager.class);Shadows.shadowOf(power).setIsInteractive(false);
        HomeBridgeService.boot(context);service.onServiceConnected();drain();assertNull(launched());assertFalse(power.isInteractive());
        Shadows.shadowOf(power).setIsInteractive(true);context.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON));drain();assertHome(launched());
    }
    @Test public void destroyingServiceCancelsDeferredLaunch() {
        confirmHome();service.onServiceConnected();recovery();service.onDestroy();drain();assertNull(launched());
        assertFalse(HomeBridgeService.status(context).getBoolean("connected"));
    }
}
