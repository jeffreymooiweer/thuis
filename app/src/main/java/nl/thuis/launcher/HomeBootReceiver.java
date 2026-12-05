package nl.thuis.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public final class HomeBootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context,Intent intent){
        if(Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())){HomeBridgeService.boot(context);if(FilterSettings.prefs(context).getBoolean("requested",false))context.startForegroundService(new Intent(context,DnsFilterService.class).setAction("start"));}
    }
}
