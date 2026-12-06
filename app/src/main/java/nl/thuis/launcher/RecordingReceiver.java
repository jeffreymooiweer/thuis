package nl.thuis.launcher;

import android.content.*;

/** Explicit, private alarm receiver. A CPU wakeup never switches on the panel. */
public final class RecordingReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context,Intent intent){
        PendingResult pending=goAsync();
        new Thread(()->{
            try{
                String action=intent.getAction();
                if(Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)){
                    try{removeLegacyGuideData(context);}
                    finally{RecordingManager.get(context).reschedule();}
                }else if(Intent.ACTION_BOOT_COMPLETED.equals(action)||Intent.ACTION_TIME_CHANGED.equals(action)||Intent.ACTION_TIMEZONE_CHANGED.equals(action)){
                    RecordingManager.get(context).reschedule();
                }else RecordingService.start(context);
            }catch(Exception ignored){}finally{pending.finish();}
        },"home-recording-alarm").start();
    }

    static void removeLegacyGuideData(Context context){
        new SecretStore(context).remove("sony.guide.session");
        context.deleteSharedPreferences("sony-guide-pairing");
        context.deleteSharedPreferences("sony-guide-now");
    }
}
