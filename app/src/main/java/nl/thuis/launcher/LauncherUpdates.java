package nl.thuis.launcher;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import org.json.JSONObject;

/** Owned by the foreground launcher. The system handles every installation confirmation. */
final class LauncherUpdates {
    static final int SOURCE_PERMISSION = 806;
    static final long INTERVAL = 60 * 60 * 1000L;
    private static final long RETRY = 30 * 60 * 1000L;
    private final Activity activity;
    private final FrameLayout root;
    private final SharedPreferences prefs;
    private final StoreInstaller installer;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable periodic = this::automatic;
    private final Runnable dismissBanner = this::hideBanner;
    private final Consumer<JSONObject> installListener;
    private final Runnable openSettings;
    private final Consumer<JSONObject> menuState;
    private final UpdateFeed.Source readRelease;
    private final LongSupplier wallTime;
    private final String current;
    private final File directory;
    private UpdateFeed.Release offered;
    private LinearLayout banner;
    private View returnFocus;
    private ViewTreeObserver.OnGlobalFocusChangeListener bannerFocus;
    private boolean homeVisible = true, menuOpen, announceResult;
    private boolean foreground, closed, checking, downloading, awaitingPermission, installing;
    private long channelGeneration;
    private String status = "idle", shown = "";
    private File downloaded;

    LauncherUpdates(Activity activity, FrameLayout root, String version, Runnable openSettings, Consumer<JSONObject> menuState) {
        this(activity, root, version, openSettings, menuState, UpdateFeed::check, System::currentTimeMillis);
    }

    LauncherUpdates(Activity activity, FrameLayout root, String version, Runnable openSettings,
                    Consumer<JSONObject> menuState, UpdateFeed.Source readRelease, LongSupplier wallTime) {
        this.activity = activity;
        this.root = root;
        this.current = version;
        this.openSettings = openSettings;
        this.menuState = menuState;
        this.readRelease = readRelease;
        this.wallTime = wallTime;
        directory = new File(activity.getCacheDir(), "launcher-updates");
        prefs = activity.getSharedPreferences("launcher-updates", Context.MODE_PRIVATE);
        installer = StoreInstaller.get(activity);
        installListener = event -> ui.post(() -> installEvent(event));
        installer.listen(installListener);
        String cached = prefs.getString("version", ""), hash = prefs.getString("sha", "");
        int bytes = prefs.getInt("bytes", 0);
        try {
            if (channel().equals(prefs.getString("offerBranch", "")) && UpdateFeed.matchesChannel(cached, experimental())
                    && UpdateFeed.compare(cached, current) > 0 && hash.matches("[a-f0-9]{64}") &&
                    bytes > 0 && bytes <= UpdateFeed.MAX_APK) offered = new UpdateFeed.Release(cached, hash, bytes);
        } catch (IllegalArgumentException ignored) {}
    }

    private String text(String key, Object... args) { return AppLanguage.text(activity, key, args); }
    private int dp(int size) { return Math.round(size * activity.getResources().getDisplayMetrics().density); }

    void resume() {
        foreground = true;
        StoreInstallReceiver.launcherResumed(activity);
        schedule(4000);
    }

    void pause() {
        foreground = false;
        ui.removeCallbacks(periodic);
        hideBanner();
    }

    private void automatic() {
        if (closed || !foreground || !automaticChecks()) return;
        long now = wallTime.getAsLong();
        long lastCheck = prefs.getLong("lastCheckAt", 0L);
        long interval = prefs.getBoolean("lastCheckFailed", false) ? RETRY : INTERVAL;
        long elapsed = now - lastCheck;
        if (!channel().equals(prefs.getString("offerBranch", "")) || lastCheck <= 0 || elapsed < 0 || elapsed >= interval) {
            if (busy()) schedule(RETRY);
            else check(true);
        }
        else { notifyAvailable(); schedule(interval - elapsed); }
    }

    private void schedule(long delay) {
        ui.removeCallbacks(periodic);
        if (foreground && !closed && automaticChecks()) ui.postDelayed(periodic, Math.max(1000, delay));
    }

    private boolean automaticChecks() { return prefs.getBoolean("automaticChecks", true); }
    private boolean experimental() { return prefs.getBoolean("experimentalUpdates", true); }
    private String channel() { return experimental() ? "dev" : "main"; }

    void homeVisible(boolean visible) {
        homeVisible = visible;
        if (visible) ui.post(this::notifyAvailable);
        else hideBanner();
    }

    void closeMenu() { menuOpen = false; }

    void menuAction(JSONObject command) {
        if (closed) return;
        String action = command.optString("op");
        if ("open".equals(action)) {
            menuOpen = true;
            announceResult = false;
            if (offered != null) shown = offered.version;
            hideBanner();
            if (!automaticChecks() || busy() || "error".equals(status) || "cancelled".equals(status) || "permission".equals(status)) render();
            else check(false);
        } else if (menuOpen) {
            switch (action) {
                case "close": closeMenu(); break;
                case "check": check(false); break;
                case "install": prepareInstall(); break;
                case "setAutomatic":
                    if (command.opt("enabled") instanceof Boolean) setAutomaticChecks(command.optBoolean("enabled"));
                    break;
                case "setExperimental":
                    if (command.opt("enabled") instanceof Boolean) setExperimental(command.optBoolean("enabled"));
                    break;
            }
        }
    }

    private void setAutomaticChecks(boolean enabled) {
        if (enabled != automaticChecks()) {
            prefs.edit().putBoolean("automaticChecks", enabled).apply();
            if (!enabled) {
                announceResult = false;
                hideBanner();
            }
            schedule(4000);
        }
        render();
    }

    private void setExperimental(boolean enabled) {
        if (enabled == experimental() || installBusy()) { render(); return; }
        ++channelGeneration;
        checking = false;
        announceResult = false;
        offered = null;
        shown = "";
        status = "idle";
        hideBanner();
        prefs.edit().putBoolean("experimentalUpdates", enabled).remove("offerBranch").remove("lastCheckAt").remove("lastCheckFailed")
                .remove("version").remove("sha").remove("bytes").apply();
        ui.removeCallbacks(periodic);
        if (automaticChecks()) check(false);
        else render();
    }

    private boolean installBusy() { return downloading || installing || awaitingPermission; }
    private boolean busy() { return checking || installBusy(); }

    private void check(boolean automatic) {
        if (closed || busy()) return;
        announceResult = automatic && !menuOpen;
        checking = true;
        status = "checking";
        render();
        final long generation = channelGeneration;
        final boolean selected = experimental();
        worker.execute(() -> {
            try {
                UpdateFeed.Release result = readRelease.check(current, selected);
                ui.post(() -> checked(generation, result, true));
            } catch (Exception e) { ui.post(() -> checked(generation, null, false)); }
        });
    }

    private void checked(long generation, UpdateFeed.Release result, boolean success) {
        if (closed || generation != channelGeneration) return;
        checking = false;
        long pause = success ? INTERVAL : RETRY;
        SharedPreferences.Editor edit = prefs.edit().putString("offerBranch", channel())
                .putLong("lastCheckAt", wallTime.getAsLong()).putBoolean("lastCheckFailed", !success).remove("next");
        if (success) {
            if (banner != null && (result == null || !shown.equals(result.version))) hideBanner();
            offered = result;
            if (result == null) { edit.remove("version").remove("sha").remove("bytes"); }
            else {
                edit.putString("version", result.version).putString("sha", result.sha).putInt("bytes", result.bytes);
                if (!announceResult) shown = result.version;
            }
        }
        edit.apply();
        status = success ? "checked" : "offline";
        render();
        if (success && announceResult) notifyAvailable();
        schedule(pause);
    }

    private void render() {
        if (!menuOpen || closed) return;
        String message;
        switch (status) {
            case "idle": message = offered == null ? "" : text("A new version is available."); break;
            case "checking": message = text("Checking GitHub for updates…"); break;
            case "offline": message = text("Could not check for updates. Check your internet connection and try again."); break;
            case "download": message = text("Downloading and verifying the update…"); break;
            case "install": message = text("Confirm the update on the Android installation screen."); break;
            case "permission": message = text("Allow this app to install updates in Android settings, then return here."); break;
            case "error": message = text("The update could not be installed. You can try again."); break;
            case "cancelled": message = text("Installation cancelled."); break;
            default: message = offered == null ? text("You have the latest version.") : text("A new version is available.");
        }
        menuState.accept(HomeContent.data("installed", current, "available", offered == null ? "" : offered.version,
                "message", message, "busy", busy(), "automaticChecks", automaticChecks(),
                "experimentalUpdates", experimental(), "installBusy", installBusy()));
    }

    private void notifyAvailable() {
        if (!foreground || !homeVisible || !automaticChecks() || offered == null || closed || menuOpen || banner != null ||
                shown.equals(offered.version) || prefs.getString("dismissed", "").equals(offered.version)) return;
        showBanner(offered.version);
    }

    private void showBanner(String version) {
        shown = version;
        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setClickable(true);
        bar.setFocusable(false);
        bar.setPadding(dp(14), dp(10), dp(14), dp(8));
        GradientDrawable surface = rounded(0xff222429, 10);
        surface.setStroke(dp(1), 0xff51545b);
        bar.setBackground(surface);
        bar.setElevation(dp(6));
        TextView label = new TextView(activity);
        label.setTextColor(Color.WHITE);
        label.setTextSize(16);
        label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        label.setText(text("Launcher update available: {0}", version));
        bar.addView(label, new LinearLayout.LayoutParams(-1, -2));
        Button view = bannerButton("View update"), later = bannerButton("Later");
        view.setOnClickListener(v -> { hideBanner(); openSettings.run(); });
        later.setOnClickListener(v -> {prefs.edit().putString("dismissed", version).apply(); hideBanner();});
        LinearLayout actions = new LinearLayout(activity);
        LinearLayout.LayoutParams actionsLayout = new LinearLayout.LayoutParams(-1, -2);
        actionsLayout.topMargin = dp(6);
        bar.addView(actions, actionsLayout);
        actions.addView(view, new LinearLayout.LayoutParams(0, -2, 1.4f));
        LinearLayout.LayoutParams secondary = new LinearLayout.LayoutParams(0, -2, 1);
        secondary.setMarginStart(dp(6));
        actions.addView(later, secondary);
        int margin = dp(18);
        int width = root.getWidth() > 0 ? root.getWidth() : activity.getResources().getDisplayMetrics().widthPixels;
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                Math.min(dp(304), Math.max(1, width - 2 * margin)), -2, Gravity.TOP | Gravity.RIGHT);
        params.topMargin = margin;
        params.rightMargin = margin;
        banner = bar;
        returnFocus = activity.getCurrentFocus();
        root.addView(bar, params);
        label.announceForAccessibility(label.getText());
        bannerFocus = (old, next) -> {
            if (next == view || next == later) {
                if (old != view && old != later && old != null) returnFocus = old;
                ui.removeCallbacks(dismissBanner);
            } else if (old == view || old == later) {
                ui.postDelayed(dismissBanner, 16000);
            }
        };
        root.getViewTreeObserver().addOnGlobalFocusChangeListener(bannerFocus);
        ui.postDelayed(dismissBanner, 16000);
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    private Button bannerButton(String key) {
        Button button = new Button(activity);
        button.setText(text(key));
        button.setAllCaps(false);
        button.setTextSize(14);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(dp(38));
        button.setMinimumHeight(dp(38));
        button.setPadding(dp(6), dp(4), dp(6), dp(4));
        StateListDrawable background = new StateListDrawable();
        background.addState(new int[]{android.R.attr.state_focused}, rounded(0xffffd477, 6));
        background.addState(new int[]{android.R.attr.state_pressed}, rounded(0xffffd477, 6));
        background.addState(new int[0], rounded(0xff373a40, 6));
        button.setBackgroundTintList(null);
        button.setBackground(background);
        button.setTextColor(new android.content.res.ColorStateList(
                new int[][]{{android.R.attr.state_focused}, {android.R.attr.state_pressed}, {}},
                new int[]{0xff151618, 0xff151618, Color.WHITE}));
        return button;
    }

    boolean dismissFocusedBanner() {
        if (banner == null || !banner.hasFocus()) return false;
        hideBanner();
        return true;
    }

    private void hideBanner() {
        ui.removeCallbacks(dismissBanner);
        if (banner == null) return;
        View restore = banner.hasFocus() ? returnFocus : null;
        root.getViewTreeObserver().removeOnGlobalFocusChangeListener(bannerFocus);
        root.removeView(banner);
        banner = null;
        bannerFocus = null;
        returnFocus = null;
        if (restore != null && restore.isShown()) restore.requestFocus();
    }

    private void prepareInstall() {
        if (closed || busy() || offered == null) return;
        if (installer.busy()) {status = "error"; render(); return;}
        if (!activity.getPackageManager().canRequestPackageInstalls()) {
            status = "permission"; awaitingPermission = true; render();
            try {
                activity.startActivityForResult(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + activity.getPackageName())), SOURCE_PERMISSION);
            } catch (RuntimeException e) { awaitingPermission = false; status = "error"; render(); }
            return;
        }
        UpdateFeed.Release release = offered;
        downloading = true; status = "download"; render();
        worker.execute(() -> {
            File tmp = null;
            try {
                if (!directory.isDirectory() && !directory.mkdirs() && !directory.isDirectory()) throw new IOException();
                tmp = File.createTempFile("update-", ".apk", directory);
                UpdateFeed.download(release, tmp);
                verifyArchive(activity, tmp, release.version);
                File complete = tmp;
                ui.post(() -> install(complete));
            } catch (Exception e) {
                if (tmp != null) tmp.delete();
                ui.post(() -> {if (!closed) {downloading = false; status = "error"; render();}});
            }
        });
    }

    void permissionResult() {
        if (!awaitingPermission) return;
        awaitingPermission = false;
        if (activity.getPackageManager().canRequestPackageInstalls()) prepareInstall();
        else {status = "permission"; render();}
    }

    private void install(File file) {
        downloading = false;
        if (closed) {file.delete(); return;}
        if (!foreground) {file.delete(); status = "cancelled"; render(); return;}
        downloaded = file;
        installing = true; status = "install"; render();
        if (!installer.install(file, ApkMirrorStore.json("package", activity.getPackageName())))
            finishInstall("error");
    }

    private void installEvent(JSONObject event) {
        if (closed || !installing || !activity.getPackageName().equals(event.optString("package"))) return;
        String phase = event.optString("status");
        if (phase.equals("installed") || phase.equals("cancelled") || phase.equals("error")) finishInstall(phase);
    }

    private void finishInstall(String phase) {
        installing = false; status = phase;
        if (downloaded != null) {downloaded.delete(); downloaded = null;}
        render();
    }

    @SuppressWarnings("deprecation")
    static void verifyArchive(Context context, File apk, String version) throws Exception {
        PackageManager pm = context.getPackageManager();
        // Android 9 and some newer releases only parse archive certificates when the legacy flag is also set.
        int flags = PackageManager.GET_SIGNATURES;
        if (Build.VERSION.SDK_INT >= 28) flags |= PackageManager.GET_SIGNING_CERTIFICATES;
        PackageInfo running = pm.getPackageInfo(context.getPackageName(), flags);
        PackageInfo candidate = pm.getPackageArchiveInfo(apk.getAbsolutePath(), flags);
        if (candidate == null || !context.getPackageName().equals(candidate.packageName) ||
                !version.equals(candidate.versionName) || candidate.applicationInfo == null ||
                candidate.applicationInfo.minSdkVersion > Build.VERSION.SDK_INT ||
                androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(candidate) <=
                androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(running)) throw new IOException("Wrong update");
        Signature[] before = running.signatures, after = candidate.signatures;
        if (Build.VERSION.SDK_INT >= 28) {
            if (running.signingInfo == null || candidate.signingInfo == null) throw new IOException("Missing publisher");
            before = running.signingInfo.getApkContentsSigners();
            after = candidate.signingInfo.getApkContentsSigners();
        }
        if (!sameSigner(before, after)) throw new IOException("Wrong publisher");
    }

    static boolean sameSigner(Signature[] old, Signature[] next) {
        return old != null && old.length > 0 && next != null && next.length == old.length &&
            new HashSet<>(Arrays.asList(old)).equals(new HashSet<>(Arrays.asList(next)));
    }

    void close() {
        closed = true; pause();
        closeMenu();
        installer.unlisten(installListener);
        worker.shutdownNow();
    }
}
