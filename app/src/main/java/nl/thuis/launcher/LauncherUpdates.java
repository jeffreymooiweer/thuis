package nl.thuis.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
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
import org.json.JSONObject;

/** Owned by the foreground launcher. The system handles every installation confirmation. */
final class LauncherUpdates {
    static final int SOURCE_PERMISSION = 806;
    static final long INTERVAL = 6 * 60 * 60 * 1000L;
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
    private final String current;
    private final File directory;
    private UpdateFeed.Release offered;
    private AlertDialog dialog;
    private LinearLayout banner;
    private boolean foreground, closed, checking, downloading, awaitingPermission, installing;
    private String status = "idle", shown = "";
    private File downloaded;

    LauncherUpdates(Activity activity, FrameLayout root, String version) {
        this.activity = activity;
        this.root = root;
        this.current = version;
        directory = new File(activity.getCacheDir(), "launcher-updates");
        prefs = activity.getSharedPreferences("launcher-updates", Context.MODE_PRIVATE);
        installer = StoreInstaller.get(activity);
        installListener = event -> ui.post(() -> installEvent(event));
        installer.listen(installListener);
        String cached = prefs.getString("version", ""), hash = prefs.getString("sha", "");
        int bytes = prefs.getInt("bytes", 0);
        try {
            if (UpdateFeed.compare(cached, current) > 0 && hash.matches("[a-f0-9]{64}") &&
                    bytes > 0 && bytes <= UpdateFeed.MAX_APK) offered = new UpdateFeed.Release(cached, hash, bytes);
        } catch (IllegalArgumentException ignored) {}
    }

    private String text(String key, Object... args) { return AppLanguage.text(activity, key, args); }
    private int dp(int size) { return Math.round(size * activity.getResources().getDisplayMetrics().density); }

    void resume() {
        foreground = true;
        ui.removeCallbacks(periodic);
        ui.postDelayed(periodic, 4000);
    }

    void pause() {
        foreground = false;
        ui.removeCallbacks(periodic);
        hideBanner();
    }

    private void automatic() {
        if (closed || !foreground) return;
        long now = System.currentTimeMillis();
        long next = prefs.getLong("next", 0L);
        if (next <= now || next > now + INTERVAL) check();
        else { notifyAvailable(); schedule(next - now); }
    }

    private void schedule(long delay) {
        ui.removeCallbacks(periodic);
        if (foreground && !closed) ui.postDelayed(periodic, Math.max(1000, delay));
    }

    void open() {
        if (closed) return;
        hideBanner();
        if (dialog == null) {
            AlertDialog panel = new AlertDialog.Builder(activity, R.style.LiveTvDialogTheme)
                .setTitle(text("Launcher updates")).setMessage("")
                .setPositiveButton(text("Check now"), null)
                .setNeutralButton(text("Check now"), null)
                .setNegativeButton(android.R.string.cancel, null).create();
            dialog = panel;
            panel.setOnDismissListener(ignored -> { if (dialog == panel) dialog = null; });
            panel.setOnShowListener(ignored -> {
                panel.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                    if (offered == null) check(); else prepareInstall();
                });
                panel.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> check());
                render();
            });
            panel.show();
        }
        if (!downloading && !installing && !awaitingPermission) check();
        else render();
    }

    private void check() {
        if (closed || checking || downloading || installing || awaitingPermission) return;
        checking = true;
        status = "checking";
        render();
        worker.execute(() -> {
            try {
                UpdateFeed.Release result = UpdateFeed.check(current);
                ui.post(() -> checked(result, true));
            } catch (Exception e) { ui.post(() -> checked(null, false)); }
        });
    }

    private void checked(UpdateFeed.Release result, boolean success) {
        if (closed) return;
        checking = false;
        long pause = success ? INTERVAL : RETRY;
        SharedPreferences.Editor edit = prefs.edit().putLong("next", System.currentTimeMillis() + pause);
        if (success) {
            offered = result;
            if (result == null) { hideBanner(); edit.remove("version").remove("sha").remove("bytes"); }
            else edit.putString("version", result.version).putString("sha", result.sha).putInt("bytes", result.bytes);
        }
        edit.apply();
        status = success ? "checked" : "offline";
        render();
        if (success) notifyAvailable();
        schedule(pause);
    }

    private void render() {
        if (dialog == null || !dialog.isShowing() || dialog.getButton(AlertDialog.BUTTON_POSITIVE) == null) return;
        String message;
        switch (status) {
            case "checking": message = text("Checking GitHub for updates…"); break;
            case "offline": message = text("Could not check for updates. Check your internet connection and try again."); break;
            case "download": message = text("Downloading and verifying the update…"); break;
            case "install": message = text("Confirm the update on the Android installation screen."); break;
            case "permission": message = text("Allow this app to install updates in Android settings, then return here."); break;
            case "error": message = text("The update could not be installed. You can try again."); break;
            case "cancelled": message = text("Installation cancelled."); break;
            default: message = offered == null ? text("You have the latest version.") : text("A new version is available.");
        }
        if (offered != null) message += "\n" + text("Available version: {0}", offered.version);
        dialog.setMessage(text("Installed version: {0}", current) + "\n\n" + message);
        boolean busy = checking || downloading || installing || awaitingPermission;
        Button apply = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        apply.setText(text(offered == null ? "Check now" : "Install update"));
        apply.setEnabled(!busy);
        Button check = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        check.setVisibility(offered == null ? View.GONE : View.VISIBLE);
        check.setEnabled(!busy);
    }

    private void notifyAvailable() {
        if (!foreground || offered == null || closed || dialog != null || banner != null ||
                shown.equals(offered.version) || prefs.getString("dismissed", "").equals(offered.version)) return;
        showBanner(offered.version);
    }

    private void showBanner(String version) {
        shown = version;
        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(18), dp(6), dp(8), dp(6));
        GradientDrawable surface = new GradientDrawable();
        surface.setColor(0xff292b30); surface.setCornerRadius(dp(10));
        bar.setBackground(surface);
        bar.setElevation(dp(8));
        TextView label = new TextView(activity);
        label.setTextColor(Color.WHITE);
        label.setTextSize(15);
        label.setText(text("Launcher update available: {0}", version));
        bar.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        Button view = new Button(activity), later = new Button(activity);
        view.setText(text("View update")); later.setText(text("Later"));
        view.setTextColor(0xffffd477); later.setTextColor(Color.WHITE);
        view.setAllCaps(false); later.setAllCaps(false);
        view.setOnClickListener(v -> open());
        later.setOnClickListener(v -> {prefs.edit().putString("dismissed", version).apply(); hideBanner();});
        bar.addView(view); bar.addView(later);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                Math.min(dp(660), activity.getResources().getDisplayMetrics().widthPixels - dp(36)), -2,
                Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        params.bottomMargin = dp(18);
        banner = bar;
        root.addView(bar, params);
        bar.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        bar.announceForAccessibility(label.getText());
        View.OnFocusChangeListener focused = (v, has) -> {
            ui.removeCallbacks(dismissBanner);
            if (!has) ui.post(() -> { if (banner == bar && !bar.hasFocus()) ui.postDelayed(dismissBanner, 16000); });
        };
        view.setOnFocusChangeListener(focused); later.setOnFocusChangeListener(focused);
        ui.postDelayed(dismissBanner, 16000);
    }

    private void hideBanner() {
        ui.removeCallbacks(dismissBanner);
        if (banner != null) { root.removeView(banner); banner = null; }
    }

    private void prepareInstall() {
        if (checking || downloading || installing || awaitingPermission || offered == null) return;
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
        if (dialog != null) dialog.dismiss();
        installer.unlisten(installListener);
        worker.shutdownNow();
    }
}
