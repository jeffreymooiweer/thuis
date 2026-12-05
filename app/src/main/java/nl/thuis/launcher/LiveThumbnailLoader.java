package nl.thuis.launcher;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.FrameLayout;
import androidx.media3.common.*;
import org.json.*;
import java.io.ByteArrayOutputStream;
import java.util.concurrent.*;

/** Low priority, foreground-Home-only snapshots. Unknown provider capacity is a hard skip. */
@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
final class LiveThumbnailLoader implements AutoCloseable {
    private final Activity activity;private final FrameLayout container;private final TextureView texture;
    private final Handler main=new Handler(Looper.getMainLooper());private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final HomeTvClient home;private final PlexClient.Events events;
    private boolean foreground,closed;private Job job;private long nextStart;
    private static final class Job {final String id;final JSONObject programme;volatile boolean cancelled;volatile LiveConnections.Lease lease;LiveSession session;boolean capturing;
        Job(String id,JSONObject p){this.id=id;programme=p;}}
    LiveThumbnailLoader(Activity activity,FrameLayout root,HomeTvClient home,PlexClient.Events events){
        this.activity=activity;this.home=home;this.events=events;container=new FrameLayout(activity);texture=new TextureView(activity);texture.setFocusable(false);
        container.addView(texture,new FrameLayout.LayoutParams(-1,-1));
        // The decoder renders into a texture behind an opaque cover. It never becomes a visible/HDR overlay.
        View cover=new View(activity);cover.setBackgroundColor(Color.rgb(16,17,19));container.addView(cover,new FrameLayout.LayoutParams(-1,-1));
        container.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);container.setVisibility(View.GONE);root.addView(container,0,new FrameLayout.LayoutParams(640,360));
    }
    void foreground(boolean on){foreground=on;if(!on)stop();}
    private boolean allowed(){
        if(closed||!foreground||!activity.hasWindowFocus())return false;
        ActivityManager am=(ActivityManager)activity.getSystemService(Context.ACTIVITY_SERVICE);
        if(am==null||am.isLowRamDevice()||activity.getSharedPreferences("thuis",0).getBoolean("memorySaving",false))return false;
        try{JSONObject tv=new LauncherConfig(activity).snapshot().optJSONObject("liveTv");return tv!=null&&tv.optBoolean("homeNow",true)&&tv.optBoolean("homePrefetch",true);}catch(Exception e){return false;}
    }
    void start(JSONObject q){
        String id=q.optString("requestId");if(!id.matches("thumbnail_[0-9]{1,12}"))return;
        JSONObject p=home.snapshotProgramme(q);
        if(job!=null||p==null||!allowed()||SystemClock.elapsedRealtime()<nextStart||!LiveConnections.idle()){event(id,"skipped");return;}
        JSONObject cached=home.cachedThumbnail(p);if(cached!=null){events.send("homeTvThumbnail",cached);event(id,"saved");return;}
        Job current=new Job(id,p);job=current;nextStart=SystemClock.elapsedRealtime()+15000;
        main.postDelayed(()->{if(job==current)finish(current,"unavailable");},12000);
        io.execute(()->{
            LiveConnections.Lease lease=null;
            try{
                LiveTvClient client=LiveTvClient.get(activity);
                LiveTvClient.Playback playback=client.playback(p.getString("sourceId"),p.getString("channelId"),p.optString("categoryId"));
                if(current.cancelled)return;
                lease=client.backgroundConnection(playback,()->{current.cancelled=true;if(Looper.myLooper()==Looper.getMainLooper())finish(current,"cancelled");else main.post(()->finish(current,"cancelled"));});
                current.lease=lease;
                if(current.cancelled){if(lease!=null)lease.close();return;}
                LiveConnections.Lease held=lease;
                main.post(()->{
                    if(held==null){finish(current,"busy");return;}
                    if(job!=current||current.cancelled||!allowed()){held.close();finish(current,"cancelled");return;}
                    try{
                        container.setVisibility(View.VISIBLE);current.session=new LiveSession(activity,playback,held,true);
                        current.session.player.setVideoTextureView(texture);
                        current.session.player.addListener(new Player.Listener(){
                            public void onRenderedFirstFrame(){if(job==current&&!current.capturing){current.capturing=true;main.postDelayed(()->capture(current,0),700);}}
                            public void onPlayerError(PlaybackException e){finish(current,"unavailable");}
                        });current.session.play();
                    }catch(Exception e){held.close();finish(current,"unavailable");}
                });
            }catch(Exception e){if(lease!=null)lease.close();main.post(()->finish(current,"unavailable"));}
        });
    }
    private void capture(Job current,int attempt){
        if(job!=current||current.cancelled||!allowed()||current.programme.optLong("end")<=System.currentTimeMillis()){finish(current,"cancelled");return;}
        Format format=current.session.player.getVideoFormat();
        // Protected and HDR formats use ordinary programme artwork or the existing visible-preview path.
        if(format==null||format.drmInitData!=null||ColorInfo.isTransferHdr(format.colorInfo)||MimeTypes.VIDEO_DOLBY_VISION.equals(format.sampleMimeType)){finish(current,"unavailable");return;}
        VideoSize size=current.session.player.getVideoSize();float ratio=size.height>0?size.width*size.pixelWidthHeightRatio/size.height:0;
        if(ratio<1.3||ratio>2.5){finish(current,"unavailable");return;}
        Bitmap image;try{image=texture.getBitmap(640,Math.round(640/ratio));}catch(RuntimeException e){finish(current,"unavailable");return;}
        if(image==null||!LiveFrameCapture.useful(image)){if(image!=null)image.recycle();if(attempt<2)main.postDelayed(()->capture(current,attempt+1),700);else finish(current,"unavailable");return;}
        // Release the provider connection before JPEG compression or cache IO.
        current.session.close();current.session=null;container.setVisibility(View.GONE);
        io.execute(()->{
            JSONObject data=null;try{if(!current.cancelled){ByteArrayOutputStream bytes=new ByteArrayOutputStream();if(image.compress(Bitmap.CompressFormat.JPEG,85,bytes))data=home.saveThumbnail(current.programme,bytes.toByteArray());}}finally{image.recycle();}
            JSONObject saved=data;main.post(()->{if(job!=current||current.cancelled)return;if(saved!=null)events.send("homeTvThumbnail",saved);finish(current,saved==null?"unavailable":"saved");});
        });
    }
    private void event(String id,String status){try{events.send("backgroundThumbnail",new JSONObject().put("requestId",id).put("status",status));}catch(Exception ignored){}}
    private void finish(Job current,String status){
        current.cancelled=true;
        if(current.session!=null){current.session.close();current.session=null;}else if(current.lease!=null)current.lease.close();
        if(job!=current)return;job=null;main.removeCallbacksAndMessages(null);container.setVisibility(View.GONE);event(current.id,status);
    }
    void stop(){if(job!=null)finish(job,"cancelled");}
    public void close(){closed=true;stop();io.shutdownNow();}
}
