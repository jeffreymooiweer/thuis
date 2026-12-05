package nl.thuis.launcher;

import android.content.*;

/** Explicit, private alarm receiver. A CPU wakeup never switches on the panel. */
public final class RecordingReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context,Intent intent){PendingResult pending=goAsync();new Thread(()->{try{if(Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())||Intent.ACTION_TIME_CHANGED.equals(intent.getAction())||Intent.ACTION_TIMEZONE_CHANGED.equals(intent.getAction())||Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction()))RecordingManager.get(context).reschedule();else RecordingService.start(context);}catch(Exception ignored){}finally{pending.finish();}},"home-recording-alarm").start();}
}
