package nl.thuis.launcher;

import android.content.Context;
import android.os.*;
import androidx.media3.common.*;
import androidx.media3.datasource.*;
import androidx.media3.exoplayer.*;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import java.util.UUID;

/** A player and its one provider connection, transferable without reopening the stream. */
@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
final class LiveSession implements AutoCloseable {
    final ExoPlayer player;final LiveTvClient.Playback playback;final LiveConnections.Lease lease;
    private static LiveSession pending;private static String ticket="";
    private boolean closed;
    private static final Handler handler=new Handler(Looper.getMainLooper());
    LiveSession(Context c,LiveTvClient.Playback p,LiveConnections.Lease l){this(c,p,l,false);}
    LiveSession(Context c,LiveTvClient.Playback p,LiveConnections.Lease l,boolean background){playback=p;lease=l;
        player=new ExoPlayer.Builder(c.getApplicationContext()).setMediaSourceFactory(new DefaultMediaSourceFactory(new DefaultDataSource.Factory(c.getApplicationContext(),()->new LiveHttpDataSource(p.source))))
            .setLoadControl(new DefaultLoadControl.Builder().setBufferDurationsMs(background?1000:5000,background?4000:20000,800,background?800:1800).setTargetBufferBytes((background?2:12)*1024*1024).build()).build();
        player.setVideoChangeFrameRateStrategy(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF);
        player.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),!background);player.setHandleAudioBecomingNoisy(!background);
        if(background){player.setVolume(0);player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO,true).setTrackTypeDisabled(C.TRACK_TYPE_TEXT,true).setMaxVideoSize(1280,720).setForceLowestBitrate(true).build());}
    }
    LiveSession(ExoPlayer player,LiveTvClient.Playback playback,LiveConnections.Lease lease){this.player=player;this.playback=playback;this.lease=lease;}
    void play(){MediaItem.Builder item=new MediaItem.Builder().setUri(playback.channel.stream);String format=playback.source.config.optString("format");if(format.equals("hls"))item.setMimeType(MimeTypes.APPLICATION_M3U8);else if(format.equals("ts"))item.setMimeType(MimeTypes.VIDEO_MP2T);else if(format.equals("dash"))item.setMimeType(MimeTypes.APPLICATION_MPD);player.setMediaItem(item.build());player.prepare();player.play();}
    static String handoff(LiveSession session){if(pending!=null)pending.close();pending=session;ticket=UUID.randomUUID().toString();String id=ticket;handler.postDelayed(()->{if(ticket.equals(id)&&pending!=null){pending.close();pending=null;ticket="";}},5000);return id;}
    static LiveSession take(String id,String source,String channel){if(pending==null||id==null||!ticket.equals(id)||!pending.playback.channel.source.equals(source)||!pending.playback.channel.matches(channel))return null;LiveSession session=pending;pending=null;ticket="";return session;}
    public void close(){if(closed)return;closed=true;try{player.clearVideoSurface();player.release();}finally{lease.close();}}
}
