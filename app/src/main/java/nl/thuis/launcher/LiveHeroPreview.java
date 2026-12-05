package nl.thuis.launcher;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.*;
import android.view.*;
import android.widget.FrameLayout;
import androidx.media3.common.*;
import org.json.*;
import java.util.concurrent.*;

/** Native live video below the home UI. No tuner is claimed automatically on focus. */
@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
final class LiveHeroPreview implements AutoCloseable {
    private final Activity activity;private final SurfaceView surface;private final PlexClient.Events events;
    private final ExecutorService io=Executors.newSingleThreadExecutor();private final Handler handler=new Handler(Looper.getMainLooper());
    private final LiveFrameCapture capture=new LiveFrameCapture(io);private final HomeTvClient homeTv;
    private LiveSession session;private Player.Listener listener;private int generation;private boolean foreground,closed;private String id="";
    LiveHeroPreview(Activity a,FrameLayout root,PlexClient.Events events,HomeTvClient homeTv){activity=a;this.events=events;this.homeTv=homeTv;surface=new SurfaceView(a);surface.setFocusable(false);surface.setVisibility(View.GONE);root.addView(surface,0,new FrameLayout.LayoutParams(-1,-1));}
    void foreground(boolean value){foreground=value;if(!value)stop();}
    private boolean allowed(){SharedPreferences prefs=activity.getSharedPreferences("thuis",0);return !closed&&foreground&&activity.hasWindowFocus()&&prefs.getBoolean("previews",true)&&!prefs.getBoolean("memorySaving",((ActivityManager)activity.getSystemService(Context.ACTIVITY_SERVICE)).isLowRamDevice());}
    void start(JSONObject q){stop();if(!allowed())return;String request=q.optString("requestId");if(!request.matches("preview_[0-9]{1,12}"))return;id=request;int ticket=generation;
        handler.postDelayed(()->{if(ticket==generation){event("unavailable");stop();}},20000);
        io.execute(()->{LiveConnections.Lease lease=null;try{LiveTvClient client=LiveTvClient.get(activity);LiveTvClient.Playback p=client.playback(q.getString("sourceId"),q.getString("channelId"),q.optString("categoryId"));if(p.inputId!=null)throw new Exception();lease=client.connection(p,false);LiveConnections.Lease held=lease;
            activity.runOnUiThread(()->{if(!allowed()||ticket!=generation){held.close();return;}try{session=new LiveSession(activity,p,held);surface.setVisibility(View.VISIBLE);session.player.setVideoSurfaceView(surface);session.player.setVideoScalingMode(C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING);
                session.player.setVolume(activity.getSharedPreferences("thuis",0).getBoolean("previewSound",true)?.7f:0f);
                listener=new Player.Listener(){boolean captured;public void onRenderedFirstFrame(){if(ticket==generation){handler.removeCallbacksAndMessages(null);event("playing");if(!captured){captured=true;takeThumbnail(q,ticket);}handler.postDelayed(()->{if(ticket==generation){event("ended");stop();}},120000);}}public void onPlayerError(PlaybackException e){if(ticket==generation){event("error");stop();}}public void onPlayWhenReadyChanged(boolean ready,int reason){if(!ready&&reason==Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS&&ticket==generation){event("stopped");stop();}}};session.player.addListener(listener);session.play();
            }catch(Exception e){held.close();event("error");stop();}});
        }catch(Exception e){if(lease!=null)lease.close();activity.runOnUiThread(()->{if(ticket==generation){event("unavailable");stop();}});}});
    }
    String handoff(String source,String channel){if(session==null||!session.playback.channel.source.equals(source)||!session.playback.channel.matches(channel))return "";
        generation++;capture.cancel();handler.removeCallbacksAndMessages(null);session.player.removeListener(listener);session.player.clearVideoSurface();surface.setVisibility(View.GONE);LiveSession selected=session;session=null;id="";return LiveSession.handoff(selected);
    }
    private void event(String state){try{if(!id.isEmpty())events.send("heroPreview",new JSONObject().put("requestId",id).put("status",state));}catch(Exception ignored){}}
    private void takeThumbnail(JSONObject q,int ticket){JSONObject p=homeTv.snapshotProgramme(q);if(p==null||session==null)return;VideoSize size=session.player.getVideoSize();float aspect=size.height>0?size.width*size.pixelWidthHeightRatio/size.height:16f/9f;
        capture.start(surface,aspect,()->ticket==generation&&allowed()&&session!=null&&session.player.isPlaying()&&System.currentTimeMillis()<p.optLong("end"),jpeg->{try{io.execute(()->{JSONObject data=homeTv.saveThumbnail(p,jpeg);if(data!=null)events.send("homeTvThumbnail",data);});}catch(RejectedExecutionException ignored){}});
    }
    void stop(){generation++;capture.cancel();handler.removeCallbacksAndMessages(null);id="";surface.setVisibility(View.GONE);if(session!=null){if(listener!=null)session.player.removeListener(listener);session.close();session=null;}}
    void stop(String request){if(request.equals(id))stop();}
    public void close(){closed=true;stop();io.shutdownNow();}
}
