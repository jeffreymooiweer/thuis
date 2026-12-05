package nl.thuis.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Only Android's explicit, session-specific PendingIntent can deliver installation results. */
public final class StoreInstallReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context,Intent intent){StoreInstaller.get(context).result(intent);}
}
