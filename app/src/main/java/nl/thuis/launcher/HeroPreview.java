package nl.thuis.launcher;

import android.app.*;
import android.content.*;
import android.graphics.Matrix;
import android.os.*;
import android.view.*;
import android.widget.FrameLayout;
import androidx.media3.common.*;
import androidx.media3.exoplayer.*;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import org.json.JSONObject;
import java.util.concurrent.*;

/** One bounded background player, released on every focus/lifecycle change. */
@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
final class HeroPreview implements AutoCloseable {
    interface Resolver {PreviewStream resolve(JSONObject request) throws Exception;}
    private final Activity activity;private final FrameLayout root;private final TextureView texture;private SurfaceView hdrSurface;private final Resolver resolver;private final PlexClient.Events events;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ThreadPoolExecutor io=new ThreadPoolExecutor(1,1,0L,TimeUnit.MILLISECONDS,new LinkedBlockingQueue<>());
    private final ExecutorService cleanup=Executors.newSingleThreadExecutor();
    private Future<?> pending;private ExoPlayer player;private PreviewStream stream;private int generation;private boolean foreground;private volatile boolean closed;private String requestId="",lastStatus="idle";private VideoSize size=VideoSize.UNKNOWN;
    HeroPreview(Activity a,FrameLayout root,Resolver resolver,PlexClient.Events events){
        activity=a;this.root=root;this.resolver=resolver;this.events=events;texture=new TextureView(a);texture.setOpaque(false);texture.setAlpha(0);texture.setFocusable(false);root.addView(texture,0,new FrameLayout.LayoutParams(-1,-1));
        texture.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or_,ob)->fit());
    }
    void foreground(boolean value){foreground=value;if(!value)stop();}
    private boolean allowed(){SharedPreferences prefs=activity.getSharedPreferences("thuis",0);return !closed&&foreground&&activity.hasWindowFocus()&&prefs.getBoolean("previews",true)&&!prefs.getBoolean("memorySaving",((ActivityManager)activity.getSystemService(Context.ACTIVITY_SERVICE)).isLowRamDevice());}
    void start(JSONObject request){
        stop();String id=request.optString("requestId"),kind=request.optString("kind");if(!id.matches("preview_[0-9]{1,12}")||!(kind.equals("continue")||kind.equals("recent")))return;requestId=id;
        if(!allowed()){event("unavailable");return;}
        final int ticket=generation;handler.postDelayed(()->finish(ticket,"error"),20000);
        pending=io.submit(()->{PreviewStream result=null;try{if(!Thread.currentThread().isInterrupted())result=resolver.resolve(request);}catch(Exception ignored){}
            final PreviewStream selected=result;if(closed){if(selected!=null)selected.close();return;}activity.runOnUiThread(()->{if(ticket!=generation||!allowed()){dispose(selected);return;}if(selected==null){finish(ticket,"unavailable");return;}play(selected,ticket);});});
    }
    private void play(PreviewStream selected,int ticket){
        stream=selected;try{
            boolean hdr=!selected.dynamicRange.equals("sdr");
            DefaultLoadControl buffer=new DefaultLoadControl.Builder().setBufferDurationsMs(3000,10000,700,1200).setTargetBufferBytes((hdr?12:4)*1024*1024).setPrioritizeTimeOverSizeThresholds(false).build();
            player=new ExoPlayer.Builder(activity).setLoadControl(buffer).setMediaSourceFactory(new DefaultMediaSourceFactory(()->new PreviewHttpDataSource(selected))).build();
            if(hdr){if(hdrSurface==null){hdrSurface=new SurfaceView(activity);hdrSurface.setFocusable(false);hdrSurface.setContentDescription(null);root.addView(hdrSurface,0,new FrameLayout.LayoutParams(-1,-1));}hdrSurface.setVisibility(View.VISIBLE);player.setVideoSurfaceView(hdrSurface);player.setVideoScalingMode(C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING);}
            else player.setVideoTextureView(texture);
            player.setVideoChangeFrameRateStrategy(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF);
            boolean sound=activity.getSharedPreferences("thuis",0).getBoolean("previewSound",true);player.setVolume(sound?.7f:0f);
            player.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),sound);player.setHandleAudioBecomingNoisy(true);
            player.addListener(new Player.Listener(){
                @Override public void onRenderedFirstFrame(){if(ticket!=generation||!allowed())return;if(!hdr)texture.setAlpha(1);event("playing");handler.removeCallbacksAndMessages(null);handler.postDelayed(()->finish(ticket,"ended"),selected.endMs-selected.startMs+5000);}
                @Override public void onVideoSizeChanged(VideoSize next){size=next;fit();}
                @Override public void onPlaybackStateChanged(int state){if(state==Player.STATE_ENDED)finish(ticket,"ended");}
                @Override public void onPlayerError(PlaybackException error){finish(ticket,"error");}
                @Override public void onPlayWhenReadyChanged(boolean ready,int reason){if(!ready&&reason==Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS)finish(ticket,"stopped");}
            });
            MediaItem item=new MediaItem.Builder().setUri(selected.url).setMimeType(selected.mime).setClippingConfiguration(new MediaItem.ClippingConfiguration.Builder().setStartPositionMs(selected.startMs).setEndPositionMs(selected.endMs).build()).build();
            // Position zero is relative to the clipped item, not the manifest's
            // default position (which Plex can round to a segment boundary).
            player.setMediaItem(item,0L);player.prepare();player.play();
        }catch(Exception e){finish(ticket,"error");}
    }
    private void fit(){if(size.width<=0||size.height<=0||texture.getWidth()==0||texture.getHeight()==0)return;float ratio=size.width*size.pixelWidthHeightRatio/size.height,view=(float)texture.getWidth()/texture.getHeight();Matrix matrix=new Matrix();matrix.setScale(Math.max(1,ratio/view),Math.max(1,view/ratio),texture.getWidth()/2f,texture.getHeight()/2f);texture.setTransform(matrix);}
    private void finish(int ticket,String status){if(ticket!=generation)return;event(status);requestId="";stop();}
    private void event(String status){if(requestId.isEmpty())return;lastStatus=status;try{events.send("heroPreview",new JSONObject().put("requestId",requestId).put("status",status));}catch(Exception ignored){}}
    JSONObject snapshot(){JSONObject out=new JSONObject();try{out.put("status",lastStatus).put("active",player!=null).put("surface",stream!=null&&!stream.dynamicRange.equals("sdr")?"SurfaceView":"TextureView").put("dynamicRange",stream==null?"none":stream.dynamicRange).put("videoWidth",size.width).put("videoHeight",size.height).put("positionMs",player==null?0:player.getCurrentPosition()).put("clipLengthMs",stream==null?0:stream.endMs-stream.startMs);Format f=player==null?null:player.getVideoFormat();if(f!=null){out.put("videoMime",f.sampleMimeType).put("codecs",f.codecs);if(f.colorInfo!=null)out.put("colorTransfer",f.colorInfo.colorTransfer).put("colorSpace",f.colorInfo.colorSpace);}}catch(Exception ignored){}return out;}
    void stop(String id){if(id.equals(requestId))stop();}
    void stop(){generation++;handler.removeCallbacksAndMessages(null);if(pending!=null){pending.cancel(true);pending=null;io.purge();}event("stopped");requestId="";texture.setAlpha(0);size=VideoSize.UNKNOWN;if(player!=null){ExoPlayer old=player;player=null;old.clearVideoSurface();old.release();}if(hdrSurface!=null)hdrSurface.setVisibility(View.GONE);PreviewStream old=stream;stream=null;dispose(old);}
    private void dispose(PreviewStream value){if(value!=null){try{cleanup.execute(value::close);}catch(RejectedExecutionException ignored){Thread late=new Thread(value::close,"thuis-preview-cleanup");late.setDaemon(true);late.start();}}}
    @Override public void close(){closed=true;foreground=false;stop();io.shutdownNow();cleanup.shutdown();}
}
