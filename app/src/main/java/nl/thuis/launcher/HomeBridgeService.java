package nl.thuis.launcher;

import android.accessibilityservice.AccessibilityService;
import android.app.role.RoleManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/** Opt-in HOME compatibility. Reads window identities only, never content or other keys. */
public final class HomeBridgeService extends AccessibilityService {
    private static final String TAG = "ThuisHomeBridge";
    static final String RECOVERY_PACKAGE = "com.google.android.tungsten.setupwraith";
    static final String RECOVERY_ACTIVITY = RECOVERY_PACKAGE + ".RecoveryActivity";
    private static final String GOOGLE_PACKAGE = "com.google.android.apps.tv.launcherx";
    private static final String GOOGLE_ACTIVITY = GOOGLE_PACKAGE + ".home.HomeActivity";
    private static final String HANDLED_BOOT = "homeBridgeHandledBoot";
    private static final String PENDING_BOOT = "homeBridgePendingBoot";
    private static volatile HomeBridgeService instance;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long lastLaunch = -1;
    private int launches, recoveryEvents;
    private String pendingReason, lastReason = "";
    private boolean homeKeyDown, stopping, listening;
    private final Runnable launchPending = () -> {
        String reason = pendingReason;
        pendingReason = null;
        if (reason != null) showHome(reason);
    };
    private final BroadcastReceiver wakeReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { startAfterBoot(); }
    };

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("thuis", MODE_PRIVATE); }
    private static int bootCount(Context c) { return Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT, -1); }

    /** The persisted opt-in is available even before Android binds this service at boot. */
    public static boolean enabled(Context c) {
        if (Settings.Secure.getInt(c.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 0) != 1) return false;
        String setting = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (setting == null) return false;
        ComponentName ours = new ComponentName(c, HomeBridgeService.class);
        for (String name : setting.split(":")) if (ours.equals(ComponentName.unflattenFromString(name))) return true;
        return false;
    }

    static boolean ownsHome(Context c) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                RoleManager roles = c.getSystemService(RoleManager.class);
                if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_HOME)) return roles.isRoleHeld(RoleManager.ROLE_HOME);
            }
            ResolveInfo home = c.getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0);
            return home != null && home.activityInfo != null && c.getPackageName().equals(home.activityInfo.packageName);
        } catch (RuntimeException e) { return false; }
    }

    public static void disable() {
        HomeBridgeService service = instance;
        if (service != null) { service.stopping = true; service.cancelPending(); service.disableSelf(); }
    }

    public static void boot(Context c) {
        if (!enabled(c)) return;
        int boot = bootCount(c);
        // Service binding and BOOT_COMPLETED can arrive in either order. Do not
        // reopen Home if it already appeared earlier in this same boot.
        if (boot >= 0 && prefs(c).getInt(HANDLED_BOOT, -2) == boot) return;
        prefs(c).edit().putInt(PENDING_BOOT, boot).apply();
        HomeBridgeService service = instance;
        if (service != null) service.handler.post(service::startAfterBoot);
    }

    /** Called by the real Activity, so a delayed boot broadcast cannot steal playback. */
    public static void homeResumed(Context c) {
        if (!enabled(c) || !ownsHome(c)) return;
        prefs(c).edit().putInt(HANDLED_BOOT, bootCount(c)).remove(PENDING_BOOT).remove("pendingBootHome").apply();
        HomeBridgeService service = instance;
        if (service != null) service.cancelPending();
    }

    @Override protected void onServiceConnected() {
        instance = this;
        stopping = false;
        if (!listening) {
            IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_ON);
            filter.addAction(Intent.ACTION_USER_PRESENT);
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(wakeReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(wakeReceiver, filter);
            listening = true;
        }
        Log.i(TAG, "Connected; boot=" + bootCount(this) + "; ownsHome=" + ownsHome(this));
        startAfterBoot();
    }

    private void startAfterBoot() {
        int boot = bootCount(this);
        SharedPreferences p = prefs(this);
        if (p.getInt(HANDLED_BOOT, -2) == boot) return;
        if (boot >= 0 || p.contains(PENDING_BOOT)) requestHome("boot");
    }

    private boolean allowed() { return !stopping && enabled(this) && ownsHome(this); }

    private void requestHome(String reason) {
        if (!allowed()) return;
        PowerManager power = getSystemService(PowerManager.class);
        if (power != null && !power.isInteractive()) return;
        pendingReason = reason;
        handler.removeCallbacks(launchPending);
        long delay = lastLaunch < 0 ? 0 : Math.max(0, 400 - (SystemClock.uptimeMillis() - lastLaunch));
        handler.postDelayed(launchPending, delay);
    }

    private void cancelPending() { handler.removeCallbacks(launchPending); pendingReason = null; }

    private void showHome(String reason) {
        if (!allowed()) return;
        PowerManager power = getSystemService(PowerManager.class);
        if (power != null && !power.isInteractive()) return;
        lastLaunch = SystemClock.uptimeMillis();
        Intent intent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            .setClass(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            startActivity(intent);
            launches++;
            lastReason = reason;
            Log.i(TAG, "Opening Home: " + reason);
        } catch (RuntimeException e) {
            // No package mutations or unbounded retry loop. A fresh HOME event can retry.
            Log.w(TAG, "Home launch refused: " + e.getClass().getSimpleName());
        }
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        CharSequence pkg = event.getPackageName(), name = event.getClassName();
        if (getPackageName().contentEquals(pkg == null ? "" : pkg) && MainActivity.class.getName().contentEquals(name == null ? "" : name)) {
            homeResumed(this);
        } else if (RECOVERY_PACKAGE.contentEquals(pkg == null ? "" : pkg) && RECOVERY_ACTIVITY.contentEquals(name == null ? "" : name)) {
            recoveryEvents++;
            requestHome("recovery");
        } else if (GOOGLE_PACKAGE.contentEquals(pkg == null ? "" : pkg) && GOOGLE_ACTIVITY.contentEquals(name == null ? "" : name)) {
            requestHome("google-home");
        }
    }

    @Override protected boolean onKeyEvent(KeyEvent event) {
        if (event.getKeyCode() != KeyEvent.KEYCODE_HOME || !allowed()) return false;
        if (event.getAction() == KeyEvent.ACTION_DOWN) { homeKeyDown = true; return true; }
        if (event.getAction() == KeyEvent.ACTION_UP && homeKeyDown) {
            homeKeyDown = false;
            if (!event.isCanceled()) requestHome("home-key");
            return true;
        }
        return false;
    }

    /** Minimal shell-only diagnostics, exposed by ManagementProvider. No screen data. */
    static Bundle status(Context c) {
        Bundle out = new Bundle();
        HomeBridgeService service = instance;
        out.putInt("protocol", 2);
        out.putBoolean("enabled", enabled(c));
        out.putBoolean("connected", service != null && !service.stopping);
        out.putBoolean("ownsHome", ownsHome(c));
        out.putInt("bootCount", bootCount(c));
        out.putInt("handledBoot", prefs(c).getInt(HANDLED_BOOT, -2));
        out.putInt("launches", service == null ? 0 : service.launches);
        out.putInt("recoveryEvents", service == null ? 0 : service.recoveryEvents);
        out.putString("lastReason", service == null ? "" : service.lastReason);
        return out;
    }

    @Override public void onInterrupt() {}
    @Override public void onDestroy() {
        stopping = true;
        cancelPending();
        if (listening) { unregisterReceiver(wakeReceiver); listening = false; }
        if (instance == this) instance = null;
        super.onDestroy();
    }
}
