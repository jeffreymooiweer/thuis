package nl.thuis.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.os.Build;
import android.util.Log;

/** Handles installer callbacks and Android's protected replacement broadcast. */
public final class StoreInstallReceiver extends BroadcastReceiver {
    private static final int NOTICE = 807;
    @Override public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) reopenUpdatedLauncher(context);
        else StoreInstaller.get(context).result(intent);
    }

    static void reopenUpdatedLauncher(Context context) {
        SharedPreferences session = context.getSharedPreferences("store-installer", Context.MODE_PRIVATE);
        if (!context.getPackageName().equals(session.getString("package", ""))) return;
        try {
            long installed = androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(
                    context.getPackageManager().getPackageInfo(context.getPackageName(), 0));
            if (session.getLong("version", -1) != installed || session.getLong("reopenedVersion", -1) == installed) return;
            if (!session.edit().putLong("reopenedVersion", installed).commit()) return;
            Intent open = new Intent(Intent.ACTION_MAIN).setClass(context, MainActivity.class)
                    .addCategory(Intent.CATEGORY_LAUNCHER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            // Some TVs restrict starting an activity from a background receiver. Its notification
            // opens the same activity with OK and is removed as soon as the launcher resumes.
            if (Build.VERSION.SDK_INT >= 29) try {
                NotificationManager manager = context.getSystemService(NotificationManager.class);
                String name = context.getString(R.string.app_name);
                String channel = "launcher-updates";
                manager.createNotificationChannel(new NotificationChannel(channel, name, NotificationManager.IMPORTANCE_DEFAULT));
                Notification.Builder notice = new Notification.Builder(context, channel)
                        .setSmallIcon(R.drawable.icon).setContentTitle(name).setContentText(AppLanguage.text(context,"Open app"))
                        .setContentIntent(PendingIntent.getActivity(context, NOTICE, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                        .setAutoCancel(true).setLocalOnly(true).extend(new Notification.TvExtender());
                manager.notify(NOTICE, notice.build());
            } catch (RuntimeException e) { Log.w("ThuisUpdates", "Update notification unavailable", e); }
            try { context.startActivity(open); }
            catch (RuntimeException e) { Log.w("ThuisUpdates", "Android deferred reopening the updated launcher", e); }
        } catch (PackageManager.NameNotFoundException ignored) {}
    }

    static void launcherResumed(Context context) {
        if (Build.VERSION.SDK_INT >= 29) context.getSystemService(NotificationManager.class).cancel(NOTICE);
    }
}
