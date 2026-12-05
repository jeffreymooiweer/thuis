package nl.thuis.launcher;

import android.app.*;
import android.content.*;
import android.media.tv.TvRecordingClient;
import android.net.Uri;
import android.os.*;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** User-scheduled recordings, independent of the launcher Activity. */
public final class RecordingService extends Service {
    private static final Map<String,Job> jobs=new ConcurrentHashMap<>();
    private final ExecutorService workers=Executors.newFixedThreadPool(9);
    private final Handler main=new Handler(Looper.getMainLooper());
    private PowerManager.WakeLock wake;
    private RecordingManager manager;
    static final class Job{volatile boolean cancelled,deadlineReached;volatile RecordingStream stream;volatile TvRecordingClient tuner;}
    static void start(Context c){c.startForegroundService(new Intent(c,RecordingService.class));}
    static boolean active(String id){return jobs.containsKey(id);}
    static void cancel(String id){Job j=jobs.get(id);if(j!=null){j.cancelled=true;if(j.stream!=null)j.stream.cancel();}}
    @Override public void onCreate(){super.onCreate();manager=RecordingManager.get(this);NotificationManager n=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);n.createNotificationChannel(new NotificationChannel("recordings",getString(R.string.app_name),NotificationManager.IMPORTANCE_LOW));
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        startForeground(221,new Notification.Builder(this,"recordings").setSmallIcon(android.R.drawable.presence_video_online).setContentTitle(getString(R.string.app_name)).setContentText(AppMessages.text(this,"Recording television","Recording television")).setContentIntent(open).setOngoing(true).build());
        wake=((PowerManager)getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"home:recording");wake.acquire(13L*3600000);
    }
    @Override public int onStartCommand(Intent i,int flags,int startId){workers.execute(()->{try{JSONArray rows=manager.store.list();long now=System.currentTimeMillis();for(int n=0;n<rows.length();n++){JSONObject row=rows.getJSONObject(n);String id=row.getString("id");if(!row.optString("status").equals("scheduled")||row.optLong("start")>now||jobs.containsKey(id))continue;
                if(row.optLong("end")<=now){finish(row,"missed","The TV was unavailable at the scheduled time.",0);continue;}
                Job job=new Job();if(jobs.putIfAbsent(id,job)==null)workers.execute(()->record(row,job));
            }}catch(Exception ignored){}finally{stopIfIdle();}});return START_NOT_STICKY;}
    private void stopIfIdle(){main.postDelayed(()->{if(jobs.isEmpty())stopSelf();},500);}
    private boolean awake(){return ((PowerManager)getSystemService(POWER_SERVICE)).isInteractive()||manager.store.preferences().getBoolean("standby",false);}
    private void record(JSONObject row,Job job){long[] bytes={0};LiveConnections.Lease lease=null;Uri output=null;
        try{
            if(!awake())throw new IOException("The TV is in standby. Enable standby recording or keep the TV awake.");
            if(job.cancelled)return;LiveTvClient client=LiveTvClient.get(this);LiveTvClient.Playback p=client.playback(row.getString("sourceId"),row.getString("channelId"),row.optString("categoryId"));lease=client.connection(p,true);if(job.cancelled)return;if(System.currentTimeMillis()>=row.optLong("end"))throw new IOException("The programme has already ended.");
            if(!p.channel.id.equals(row.getString("channelId"))&&!p.channel.matches(row.getString("channelId")))throw new IOException("This channel is no longer available. Refresh the source.");
            row.put("status","recording").put("actualStart",System.currentTimeMillis());manager.store.put(row);
            if(p.inputId!=null){recordTuner(row,job,p);return;}
            output=manager.store.create(row);row.put("uri",output.toString());manager.store.put(row);final Uri destination=output;
            job.stream=new RecordingStream(url->LiveTvClient.connect(url,Collections.emptyMap(),p.source),new RecordingStream.Control(){long checked;public boolean running(){return !job.cancelled&&System.currentTimeMillis()<row.optLong("end")&&awake();}public void bytes(long total)throws Exception{bytes[0]=total;if(System.currentTimeMillis()-checked>3000){checked=System.currentTimeMillis();manager.store.progress(row.getString("id"),total);if(!manager.store.space(destination))throw new IOException("The recording stopped because the drive is full.");}}});
            // Wall-clock watchdog also disconnects a stalled provider read at the scheduled end.
            Runnable deadline=()->{job.deadlineReached=true;if(job.stream!=null)job.stream.cancel();};main.postDelayed(deadline,Math.max(1,row.optLong("end")-System.currentTimeMillis()));
            try(OutputStream out=manager.store.open(output)){job.stream.record(p.channel.stream,out);}finally{main.removeCallbacks(deadline);}
            if(bytes[0]==0&&!job.cancelled)throw new IOException("No video was received for this recording.");
            finish(row,job.cancelled?"stopped":!awake()?"partial":"completed",!awake()?"The TV entered standby. The saved portion has been kept.":"",bytes[0]);
        }catch(Exception e){boolean ended=job.deadlineReached;String status=job.cancelled?"stopped":ended&&bytes[0]>0?"completed":bytes[0]>0?"partial":"failed";String message=ended&&bytes[0]>0?"":e instanceof IOException?e.getMessage():"Recording failed. Check the source and recording folder.";try{finish(row,status,message,bytes[0]);}catch(Exception ignored){}
        }finally{if(lease!=null)lease.close();if(job.tuner!=null)main.post(job.tuner::release);jobs.remove(row.optString("id"));stopIfIdle();}
    }
    private void recordTuner(JSONObject row,Job job,LiveTvClient.Playback p)throws Exception{
        CountDownLatch stopped=new CountDownLatch(1),tuned=new CountDownLatch(1);String[] failure={""};long end=row.optLong("end");
        main.post(()->{try{job.tuner=new TvRecordingClient(this,"home",new TvRecordingClient.RecordingCallback(){
            @Override public void onTuned(Uri channel){job.tuner.startRecording(null);tuned.countDown();}
            @Override public void onRecordingStopped(Uri uri){try{row.put("uri",uri.toString());manager.store.put(row);}catch(Exception e){failure[0]="The recording location could not be saved.";}stopped.countDown();}
            @Override public void onError(int error){failure[0]="The TV tuner could not record this programme.";stopped.countDown();}
            @Override public void onConnectionFailed(String input){failure[0]="The TV does not share tuner recording.";stopped.countDown();}
            @Override public void onDisconnected(String input){failure[0]="The TV tuner disconnected.";stopped.countDown();}
        },main);job.tuner.tune(p.inputId,Uri.parse(p.channel.stream));}catch(Exception e){failure[0]="The TV does not share tuner recording.";stopped.countDown();}});
        long deadline=System.currentTimeMillis()+20000;while(tuned.getCount()>0&&stopped.getCount()>0&&!job.cancelled&&System.currentTimeMillis()<deadline)tuned.await(100,TimeUnit.MILLISECONDS);if(tuned.getCount()>0&&stopped.getCount()>0)throw new IOException("The tuner did not become ready for recording.");
        while(stopped.getCount()>0&&!job.cancelled&&awake()&&System.currentTimeMillis()<end)stopped.await(250,TimeUnit.MILLISECONDS);
        if(stopped.getCount()>0)main.post(()->{try{if(job.tuner!=null)job.tuner.stopRecording();}catch(Exception e){failure[0]="The tuner could not finish the recording.";stopped.countDown();}});
        if(!stopped.await(15,TimeUnit.SECONDS))throw new IOException("The tuner did not confirm that the recording was saved.");
        if(!failure[0].isEmpty())throw new IOException(failure[0]);finish(row,job.cancelled?"stopped":System.currentTimeMillis()<end?"partial":"completed",System.currentTimeMillis()<end?"The tuner stopped recording early.":"",0);
    }
    private void finish(JSONObject row,String status,String message,long bytes)throws Exception{row.put("status",status).put("message",RecordingMessages.safe(this,message)).put("bytes",bytes).put("finished",System.currentTimeMillis());manager.store.put(row);}
    @Override public void onDestroy(){for(Job j:jobs.values()){j.cancelled=true;if(j.stream!=null)j.stream.cancel();if(j.tuner!=null)j.tuner.release();}workers.shutdownNow();if(wake!=null&&wake.isHeld())wake.release();super.onDestroy();}
    @Override public IBinder onBind(Intent intent){return null;}
}
