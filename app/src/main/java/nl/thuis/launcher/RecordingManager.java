package nl.thuis.launcher;

import android.app.*;
import android.content.*;
import android.os.Build;
import org.json.*;
import java.io.IOException;
import java.util.*;

final class RecordingManager {
    private static RecordingManager instance;
    static synchronized RecordingManager get(Context c){if(instance==null)instance=new RecordingManager(c.getApplicationContext());return instance;}
    final Context context;final RecordingStore store;
    RecordingManager(Context c){context=c;store=new RecordingStore(c);}
    boolean exact(){return Build.VERSION.SDK_INT<31||((AlarmManager)context.getSystemService(Context.ALARM_SERVICE)).canScheduleExactAlarms();}
    JSONObject handle(JSONObject q)throws Exception{
        String op=q.optString("op");
        if(op.equals("delete"))store.remove(q.getString("id"));
        if(op.equals("internal"))store.chooseInternal();
        if(op.equals("standby"))store.preferences().edit().putBoolean("standby",q.optBoolean("enabled")).commit();
        if(op.equals("connections"))LiveTvClient.get(context).recordingConnections(q.getString("sourceId"),q.getInt("count"));
        if(op.equals("schedule"))return schedule(q);
        if(op.equals("cancel")){JSONObject row=store.find(q.getString("id"));String status=row.optString("status");if(!Arrays.asList("scheduled","recording").contains(status))return snapshot();row.put("status","cancelled");store.put(row);cancelAlarm(row.getString("id"));RecordingService.cancel(row.getString("id"));}
        return snapshot();
    }
    synchronized JSONObject schedule(JSONObject q)throws Exception{
        LiveTvClient live=LiveTvClient.get(context);String source=q.optString("sourceId"),channel=q.optString("channelId"),category=q.optString("categoryId");
        JSONObject p=live.programme(source,channel,category,q.optLong("start"));long now=System.currentTimeMillis(),start=p.getLong("start"),end=p.getLong("end");
        if(end<=now||end-start>12L*3600000||start>now+7L*86400000)throw new IOException("Choose an upcoming programme within seven days, lasting at most twelve hours.");
        LiveTvClient.Playback playback=live.playback(source,channel,category);boolean tuner=playback.inputId!=null;
        if(tuner&&!live.canRecordTuner(playback))throw new IOException("This TV does not share tuner recording. Use its own TV app or a network recorder.");
        if(!tuner&&store.location().isEmpty())throw new IOException("Choose a recording folder in Settings first.");
        if(start>now&&!exact())throw new IOException("Allow exact alarms in Android settings before scheduling a recording.");
        String account=LiveConnections.account(playback),id=LiveTvData.hash(source+":"+channel+":"+start);int limit=playback.source==null?1:Math.max(1,playback.source.config.optInt("recordingConnections",playback.source.config.optInt("maxConnections",1)));
        JSONArray existing=store.list();boolean reused=false;for(int i=0;i<existing.length();i++){JSONObject r=existing.getJSONObject(i);if(r.optString("sourceId").equals(source)&&r.optString("channelId").equals(channel)&&r.optLong("start")==start&&Arrays.asList("scheduled","recording").contains(r.optString("status")))return snapshot().put("scheduledId",r.getString("id"));if(r.optString("id").equals(id))reused=true;}
        // Retrying must keep any earlier partial recording, including its file and history.
        if(reused)id=LiveTvData.hash(id+":"+UUID.randomUUID());
        List<long[]> edges=new ArrayList<>();edges.add(new long[]{Math.max(start,now),1});edges.add(new long[]{end,-1});
        for(int i=0;i<existing.length();i++){JSONObject r=existing.getJSONObject(i);if(account.equals(r.optString("account"))&&Arrays.asList("scheduled","recording").contains(r.optString("status"))&&r.optLong("end")>Math.max(start,now)&&r.optLong("start")<end){edges.add(new long[]{Math.max(Math.max(start,now),r.optLong("start")),1});edges.add(new long[]{Math.min(end,r.optLong("end")),-1});}}
        edges.sort(Comparator.<long[]>comparingLong(e->e[0]).thenComparingLong(e->e[1]));int concurrent=0;for(long[] edge:edges){concurrent+=(int)edge[1];if(concurrent>limit)throw new IOException("This overlaps another recording and exceeds the stream limit.");}
        JSONObject row=new JSONObject().put("id",id).put("sourceId",source).put("channelId",channel).put("categoryId",category).put("account",account).put("title",p.getString("title")).put("channelTitle",playback.channel.title).put("start",start).put("end",end).put("status","scheduled").put("storage",store.location()).put("tuner",tuner).put("created",now);
        store.put(row);try{if(start<=now)RecordingService.start(context);else alarm(row);}catch(Exception e){row.put("status","failed").put("message","The recording could not be scheduled. Check alarm access.");store.put(row);throw new IOException("The recording could not be scheduled. Check alarm access.");}
        return snapshot().put("scheduledId",id);
    }
    JSONObject snapshot()throws Exception{
        JSONArray safe=new JSONArray(),rows=store.list();for(int i=0;i<rows.length();i++){JSONObject r=rows.getJSONObject(i);r.put("hasVideo",!r.optString("uri").isEmpty()&&(r.optLong("bytes")>0||r.optBoolean("tuner")));for(String key:new String[]{"account","storage","uri"})r.remove(key);safe.put(r);}
        return new JSONObject().put("items",safe).put("storage",store.location().isEmpty()?"none":store.location().equals("internal")?"internal":"folder").put("freeBytes",context.getFilesDir().getUsableSpace()).put("standby",store.preferences().getBoolean("standby",false)).put("exactAlarms",exact()).put("sources",LiveTvClient.get(context).snapshot());
    }
    private PendingIntent intent(String id){return PendingIntent.getBroadcast(context,0,new Intent(context,RecordingReceiver.class).setAction("nl.thuis.RECORD").setData(android.net.Uri.parse("thuis-recording:"+id)),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
    void alarm(JSONObject r){((AlarmManager)context.getSystemService(Context.ALARM_SERVICE)).setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,r.optLong("start"),intent(r.optString("id")));}
    private void cancelAlarm(String id){((AlarmManager)context.getSystemService(Context.ALARM_SERVICE)).cancel(intent(id));}
    synchronized void reschedule()throws Exception{
        long now=System.currentTimeMillis();JSONArray rows=store.list();boolean due=false;
        for(int i=0;i<rows.length();i++){JSONObject r=rows.getJSONObject(i);if(r.optString("status").equals("recording")&&!RecordingService.active(r.optString("id"))){r.put("bytes",store.savedBytes(r)).put("status","interrupted").put("message","The TV restarted during recording. Any saved part has been kept.");store.put(r);}
            else if(r.optString("status").equals("scheduled")){if(r.optLong("end")<=now){r.put("status","missed").put("message","The TV was unavailable at the scheduled time.");store.put(r);}else if(r.optLong("start")<=now)due=true;else if(exact())alarm(r);else{r.put("status","failed").put("message","The recording could not be scheduled. Check alarm access.");store.put(r);}}}
        if(due)RecordingService.start(context);
    }
}
