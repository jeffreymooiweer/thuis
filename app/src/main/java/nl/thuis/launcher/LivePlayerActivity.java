package nl.thuis.launcher;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.media.tv.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.media3.common.*;
import androidx.media3.exoplayer.*;
import androidx.media3.datasource.*;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.PlayerView;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;

/** Isolated native playback. No display-mode, HDR, window-size or global compositor overrides. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class LivePlayerActivity extends Activity {
    @Override protected void attachBaseContext(Context base){super.attachBaseContext(AppLanguage.wrap(base));}
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ExecutorService io=Executors.newSingleThreadExecutor(), artwork=Executors.newSingleThreadExecutor();
    private final Map<String,Long> failedLogos=new ConcurrentHashMap<>();
    private FrameLayout root;
    private LivePlayerOverlay overlay;
    private PlayerView video;
    private TvView tuner;
    private ExoPlayer player;private LiveSession adopted;private LiveConnections.Lease connection;
    private LiveTvClient client;
    private LiveTvClient.Playback current;
    private String sourceId,channelId,previousId="",digits="";
    private volatile int generation,artworkRevision;
    private volatile boolean foreground;
    private boolean loading,guideLoading,guideAgain,lineupLoading;
    private Dialog dialog;
    private final Runnable hide=()->{if(!loading&&dialog==null&&!overlay.keepsControls()&&overlay.mode()==LivePlayerOverlay.Mode.CONTROLS)overlay.hide();};
    private final Runnable numberTune=()->{String n=digits;digits="";if(current!=null)for(LiveTvData.Channel c:current.channels)if(c.displayNumber().equals(n)){tune(c.id);return;}overlay.setMessage(getString(R.string.live_channel_not_found,n),false);overlay.showControls();};
    private final Runnable guideRefresh=this::refreshGuide;
    private final Runnable tick=new Runnable(){int seconds;public void run(){if(!foreground)return;updatePlayback();if(overlay.mode()!=LivePlayerOverlay.Mode.HIDDEN)overlay.tick();if(++seconds%30==0)refreshGuide();handler.postDelayed(this,1000);}};

    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);setTitle(getString(R.string.app_name));sourceId=getIntent().getStringExtra("sourceId");channelId=getIntent().getStringExtra("channelId");client=LiveTvClient.get(this);
        getWindow().getDecorView().setSystemUiVisibility(5894);getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        root=new FrameLayout(this);root.setBackgroundColor(Color.BLACK);setContentView(root);
        video=new PlayerView(this);video.setUseController(false);video.setKeepContentOnPlayerReset(false);root.addView(video,new FrameLayout.LayoutParams(-1,-1));
        overlay=new LivePlayerOverlay(this,new LivePlayerOverlay.Listener(){
            public void tune(String id){LivePlayerActivity.this.tune(id);}
            public void pause(){togglePause();}
            public void seek(long delta){if(player!=null&&player.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)&&player.isCurrentMediaItemSeekable()){player.seekTo(Math.max(0,Math.min(player.getDuration(),player.getCurrentPosition()+delta)));updatePlayback();}}
            public void live(){if(player!=null&&player.isCurrentMediaItemLive()&&player.isCommandAvailable(Player.COMMAND_SEEK_TO_DEFAULT_POSITION)){player.seekToDefaultPosition();player.play();updatePlayback();}}
            public void tracks(boolean subtitles){LivePlayerActivity.this.tracks(subtitles?C.TRACK_TYPE_TEXT:C.TRACK_TYPE_AUDIO);}
            public void streams(){chooseStream();}
            public void retry(){LivePlayerActivity.this.tune(channelId);}
            public void exit(){finish();}
            public void browse(String id){refreshLineup();artworkRevision++;handler.removeCallbacks(guideRefresh);handler.postDelayed(guideRefresh,180);}
            public void interacted(){scheduleHide();}
        });
        SharedPreferences prefs=getSharedPreferences("thuis",MODE_PRIVATE);
        overlay.setAnimations(prefs.getBoolean("animations",true)&&!prefs.getBoolean("memorySaving",false));
        try{overlay.setSportsConfig(new JSONObject(prefs.getString("config_v2","{}")).optJSONObject("liveTv"));}catch(JSONException ignored){}
        root.addView(overlay,new FrameLayout.LayoutParams(-1,-1));
    }
    @Override protected void onResume(){super.onResume();foreground=true;LiveSession transfer=LiveSession.take(getIntent().getStringExtra("liveSession"),sourceId,channelId);if(transfer!=null){adopted=transfer;current=transfer.playback;player=transfer.player;player.setVolume(1f);overlay.setChannels(displayChannels(current.channels),channelId);video.setPlayer(player);listenStream(++generation);ready(generation);refreshGuide();}else tune(channelId);handler.post(tick);}
    @Override protected void onPause(){foreground=false;generation++;handler.removeCallbacksAndMessages(null);digits="";if(dialog!=null){dialog.dismiss();dialog=null;}release();super.onPause();}
    @Override protected void onDestroy(){generation++;release();io.shutdownNow();artwork.shutdownNow();super.onDestroy();}
    private void release(){if(player!=null){video.setPlayer(null);if(adopted!=null){adopted.close();adopted=null;}else player.release();player=null;}if(connection!=null){connection.close();connection=null;}if(tuner!=null){tuner.reset();root.removeView(tuner);tuner=null;}if(video!=null)video.setVisibility(View.VISIBLE);}
    private void scheduleHide(){handler.removeCallbacks(hide);if(foreground)handler.postDelayed(hide,6000);}
    private void tune(String next){
        if(!foreground||next==null||sourceId==null)return;
        if(!next.equals(channelId))previousId=channelId;channelId=next;int ticket=++generation;artworkRevision++;
        handler.removeCallbacks(hide);release();loading=true;overlay.setPlayback(false,false,false,false,0,0);overlay.setMessage(getString(R.string.live_opening),false);overlay.showControls();
        io.execute(()->{if(ticket!=generation||!foreground)return;try{LiveTvClient.Playback selected=client.playback(sourceId,next,getIntent().getStringExtra("categoryId")==null?"":getIntent().getStringExtra("categoryId"));LiveConnections.Lease acquired=client.connection(selected,false);runOnUiThread(()->{if(ticket!=generation||!foreground){acquired.close();return;}connection=acquired;current=selected;channelId=selected.channel.id;overlay.setChannels(displayChannels(selected.channels),channelId);if(selected.inputId!=null)startTuner(selected,ticket);else startStream(selected,ticket);refreshGuide();});}
            catch(Exception e){runOnUiThread(()->{if(ticket==generation&&foreground)failure(LiveTvMessages.error(this,e.getMessage()));});}});
    }
    /** Keep the player's channel order aligned with the guide, including hidden channels. */
    private List<LiveTvData.Channel> displayChannels(List<LiveTvData.Channel> input){
        input=LivePlayerGuide.zapScope(input,getIntent().getStringArrayListExtra("skipChannels"),channelId);
        try{JSONObject config=new JSONObject(getSharedPreferences("thuis",MODE_PRIVATE).getString("config_v2","{}")),tv=config.optJSONObject("liveTv");if(tv==null)return input;
            Set<String> hidden=new HashSet<>();JSONArray h=tv.optJSONArray("hiddenChannels"),o=tv.optJSONArray("channelOrder");if(h!=null)for(int i=0;i<h.length();i++)hidden.add(h.optString(i));Map<String,Integer> order=new HashMap<>();if(o!=null)for(int i=0;i<o.length();i++)order.put(o.optString(i),i);
            List<LiveTvData.Channel> result=new ArrayList<>();for(LiveTvData.Channel c:input)if(!hidden.stream().anyMatch(c::matches)||c.id.equals(channelId))result.add(c);result.sort(Comparator.comparingInt(c->c.aliases.stream().mapToInt(id->order.getOrDefault(id,Integer.MAX_VALUE)).min().orElse(order.getOrDefault(c.id,Integer.MAX_VALUE))));return result;
        }catch(Exception ignored){return input;}
    }
    private void ready(int ticket){if(ticket!=generation||!foreground)return;loading=false;overlay.setMessage("",false);updatePlayback();scheduleHide();}
    private void updatePlayback(){if(overlay==null)return;boolean ready=player!=null&&player.getPlaybackState()==Player.STATE_READY;overlay.setPlayback(ready&&player.isCommandAvailable(Player.COMMAND_PLAY_PAUSE),player!=null&&!player.getPlayWhenReady(),ready&&player.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)&&player.isCurrentMediaItemSeekable(),ready&&player.isCurrentMediaItemLive(),ready?player.getCurrentPosition():0,ready?player.getDuration():0);}
    private void togglePause(){if(player!=null&&player.isCommandAvailable(Player.COMMAND_PLAY_PAUSE)){if(player.getPlayWhenReady())player.pause();else player.play();updatePlayback();scheduleHide();}}
    private void startStream(LiveTvClient.Playback p,int ticket){try{
        boolean saving=getSharedPreferences("thuis",MODE_PRIVATE).getBoolean("memorySaving",((ActivityManager)getSystemService(ACTIVITY_SERVICE)).isLowRamDevice());
        DefaultLoadControl buffers=new DefaultLoadControl.Builder().setBufferDurationsMs(10000,30000,1200,2500).setTargetBufferBytes((saving?8:24)*1024*1024).setPrioritizeTimeOverSizeThresholds(false).build();
        DataSource.Factory http=()->new LiveHttpDataSource(p.source);DefaultMediaSourceFactory factory=new DefaultMediaSourceFactory(new DefaultDataSource.Factory(this,http));
        player=new ExoPlayer.Builder(this).setMediaSourceFactory(factory).setLoadControl(buffers).build();video.setPlayer(player);
        player.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),true);player.setHandleAudioBecomingNoisy(true);
        listenStream(ticket);
        MediaItem.Builder item=new MediaItem.Builder().setUri(p.channel.stream);String format=p.source.config.optString("format","auto");if(format.equals("hls"))item.setMimeType(MimeTypes.APPLICATION_M3U8);else if(format.equals("dash"))item.setMimeType(MimeTypes.APPLICATION_MPD);else if(format.equals("ts"))item.setMimeType(MimeTypes.VIDEO_MP2T);
        player.setMediaItem(item.build());player.prepare();player.play();
    }catch(Exception e){failure(getString(R.string.live_player_failed));}}
    private void listenStream(int ticket){
        player.addListener(new Player.Listener(){
            @Override public void onPlaybackStateChanged(int state){if(ticket!=generation||!foreground)return;if(state==Player.STATE_READY)ready(ticket);if(state==Player.STATE_ENDED)failure(getString(R.string.live_broadcast_stopped));}
            @Override public void onEvents(Player source,Player.Events events){if(ticket==generation&&foreground)updatePlayback();}
            @Override public void onPlayerError(PlaybackException error){if(ticket==generation&&foreground)failure(getString(R.string.live_play_error,error.errorCode));}
        });
    }
    private void startTuner(LiveTvClient.Playback p,int ticket){
        video.setVisibility(View.GONE);tuner=new TvView(this);root.addView(tuner,0,new FrameLayout.LayoutParams(-1,-1));
        tuner.setCallback(new TvView.TvInputCallback(){
            @Override public void onVideoAvailable(String input){ready(ticket);}
            @Override public void onConnectionFailed(String input){if(ticket==generation&&foreground)tunerFailure();}
            @Override public void onDisconnected(String input){if(ticket==generation&&foreground)tunerFailure();}
            @Override public void onVideoUnavailable(String input,int reason){if(ticket==generation&&foreground){overlay.setMessage(getString(R.string.live_waiting_tuner),false);overlay.showControls();}}
        });
        try{tuner.tune(p.inputId,Uri.parse(p.channel.stream));tuner.setStreamVolume(1f);handler.postDelayed(()->{if(ticket==generation&&loading&&foreground)tunerFailure();},15000);}catch(Exception e){tunerFailure();}
    }
    private void tunerFailure(){failure(getString(R.string.live_tuner_no_video));if(dialog!=null)return;
        dialog=new AlertDialog.Builder(this,R.style.LiveTvDialogTheme).setTitle(getString(R.string.live_tuner)).setMessage(getString(R.string.live_tuner_check))
            .setPositiveButton(getString(R.string.live_open_tv_app),(d,w)->{try{startActivity(client.systemTv(sourceId));finish();}catch(Exception e){overlay.setMessage(getString(R.string.live_open_tv_remote),false);}}).setNegativeButton(getString(R.string.live_to_guide),(d,w)->finish()).create();watchDialog();
    }
    private void failure(String message){loading=false;overlay.setMessage(message==null?getString(R.string.live_source_unreachable):message,true);}
    private void refreshLineup(){refreshLineup(null);}
    private void refreshLineup(Runnable after){
        if(!foreground||current==null||lineupLoading||(after==null&&!overlay.nearChannelEnd())||!client.hasMorePlayerChannels(sourceId))return;
        lineupLoading=true;int ticket=generation;
        io.execute(()->{try{List<LiveTvData.Channel> added=client.morePlayerChannels(sourceId);handler.post(()->{
            if(foreground&&ticket==generation){current=new LiveTvClient.Playback(current.source,current.channel,added,current.inputId);overlay.setChannels(displayChannels(added),channelId);refreshGuide();}
        });}catch(Exception ignored){}finally{handler.post(()->{lineupLoading=false;if(foreground&&ticket==generation){if(after!=null)after.run();else if(overlay.mode()==LivePlayerOverlay.Mode.CHANNELS)refreshLineup();}});}});
    }
    private void refreshGuide(){
        if(!foreground||current==null)return;if(guideLoading){guideAgain=true;return;}guideLoading=true;guideAgain=false;
        int ticket=generation,revision=artworkRevision;
        List<LiveTvData.Channel> visible=overlay.visibleChannels();
        if(current!=null&&!visible.contains(current.channel))visible.add(current.channel);
        List<LiveTvData.Channel> missing=new ArrayList<>();for(LiveTvData.Channel c:visible)if(!overlay.hasLogo(c.id))missing.add(c);
        artwork.execute(()->{
            try{
                JSONArray programs=client.playerPrograms(sourceId,visible);
                handler.post(()->{if(foreground&&ticket==generation&&revision==artworkRevision)overlay.setPrograms(programs);});
                for(LiveTvData.Channel c:missing){
                    if(Thread.currentThread().isInterrupted()||!foreground||ticket!=generation||revision!=artworkRevision)break;
                    if(System.currentTimeMillis()-failedLogos.getOrDefault(c.id,0L)<30000)continue;
                    Bitmap image=client.playerLogo(sourceId,c);
                    if(image!=null)handler.post(()->{if(foreground&&ticket==generation)overlay.putLogo(c.id,image);});
                    else{if(failedLogos.size()>64)failedLogos.clear();failedLogos.put(c.id,System.currentTimeMillis());}
                }
            }finally{handler.post(()->{guideLoading=false;if(foreground&&guideAgain)refreshGuide();});}
        });
    }
    private void watchDialog(){dialog.setOnDismissListener(d->{dialog=null;scheduleHide();});dialog.show();}
    private void chooseStream(){
        if(current==null||current.source==null||current.channel.members().size()<2)return;
        final int ticket=generation;final LiveTvData.Channel channel=current.channel;handler.removeCallbacks(hide);
        io.execute(()->{try{JSONObject q=new JSONObject().put("op","channelVariants").put("id",sourceId).put("channelId",channel.id).put("categoryId",channel.browseId());JSONObject result=client.variants(q);JSONArray choices=result.getJSONArray("variants");
            List<String> labels=new ArrayList<>(),ids=new ArrayList<>();labels.add(getString(R.string.live_auto_quality));ids.add("");int selected=0;
            for(int i=0;i<choices.length();i++){JSONObject v=choices.getJSONObject(i);labels.add(v.getString("name")+(v.optBoolean("supported")?"":getString(R.string.live_compatibility_unknown)));ids.add(v.getString("id"));if(v.getString("id").equals(result.optString("preferred")))selected=i+1;}
            final int checked=selected;handler.post(()->{if(!foreground||generation!=ticket)return;dialog=new LiveChoiceDialog(this,getString(R.string.live_choose_stream)+" · "+channel.title,labels,checked,index->{io.execute(()->{try{q.put("op","selectVariant").put("variantId",ids.get(index));client.variants(q);handler.post(()->{if(foreground&&generation==ticket)tune(channel.id);});}catch(Exception e){handler.post(()->{if(foreground&&generation==ticket)overlay.setMessage(getString(R.string.live_stream_save_failed),false);});}});
            });watchDialog();});
        }catch(Exception e){handler.post(()->{if(foreground&&generation==ticket){overlay.setMessage(getString(R.string.live_streams_unavailable),false);scheduleHide();}});}});
    }
    private void tracks(int type){
        if(player==null){overlay.setMessage(getString(R.string.live_tuner_tracks),false);return;}
        List<String> labels=new ArrayList<>();List<TrackSelectionOverride> overrides=new ArrayList<>();labels.add(getString(type==C.TRACK_TYPE_TEXT?R.string.live_off:R.string.live_auto));overrides.add(null);int checked=0;
        for(Tracks.Group group:player.getCurrentTracks().getGroups())if(group.getType()==type)for(int i=0;i<group.length;i++)if(group.isTrackSupported(i)){Format f=group.getTrackFormat(i);labels.add((f.label!=null?f.label:f.language!=null?Locale.forLanguageTag(f.language).getDisplayLanguage(AppLanguage.locale(this)):getString(R.string.live_track_number,labels.size()))+(f.channelCount>0?getString(R.string.live_audio_channels,f.channelCount):""));overrides.add(new TrackSelectionOverride(group.getMediaTrackGroup(),i));if(group.isTrackSelected(i))checked=labels.size()-1;}
        if(labels.size()==1){overlay.setMessage(getString(type==C.TRACK_TYPE_TEXT?R.string.live_no_subtitles:R.string.live_no_audio),false);return;}
        dialog=new LiveChoiceDialog(this,getString(type==C.TRACK_TYPE_TEXT?R.string.live_subtitles:R.string.live_audio),labels,checked,i->{if(player==null)return;TrackSelectionParameters.Builder b=player.getTrackSelectionParameters().buildUpon().clearOverridesOfType(type).setTrackTypeDisabled(type,type==C.TRACK_TYPE_TEXT&&i==0);if(i>0)b.setOverrideForType(overrides.get(i));player.setTrackSelectionParameters(b.build());});watchDialog();
    }
    private void zap(int delta){if(current==null)return;List<LiveTvData.Channel> channels=overlay.zapChannels();if(channels.isEmpty())return;int i=0;while(i<channels.size()&&!channels.get(i).matches(channelId))i++;if(client.hasMorePlayerChannels(sourceId)){if(delta>0&&i>=channels.size()-1){refreshLineup(()->zap(delta));return;}if(delta<0&&i==0)return;}for(int n=1;n<=channels.size();n++){LiveTvData.Channel c=channels.get((i+delta*n+channels.size()*2)%channels.size());if(!c.drm){tune(c.id);return;}}}
    @Override public boolean dispatchKeyEvent(KeyEvent e){
        if(dialog!=null)return super.dispatchKeyEvent(e);int key=e.getKeyCode();boolean down=e.getAction()==KeyEvent.ACTION_DOWN;
        if(key>=KeyEvent.KEYCODE_0&&key<=KeyEvent.KEYCODE_9){if(down&&e.getRepeatCount()==0){digits+=String.valueOf(key-KeyEvent.KEYCODE_0);if(digits.length()>6)digits=digits.substring(digits.length()-6);overlay.showControls();overlay.setMessage(getString(R.string.live_channel_number,digits),false);handler.removeCallbacks(numberTune);handler.postDelayed(numberTune,1200);}return true;}
        if(key==KeyEvent.KEYCODE_CHANNEL_UP||key==KeyEvent.KEYCODE_CHANNEL_DOWN){if(down)zap(key==KeyEvent.KEYCODE_CHANNEL_UP?1:-1);return true;}
        if(key==KeyEvent.KEYCODE_LAST_CHANNEL){if(down&&e.getRepeatCount()==0&&!previousId.isEmpty())tune(previousId);return true;}
        if(key==KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE||key==KeyEvent.KEYCODE_MEDIA_PAUSE||key==KeyEvent.KEYCODE_MEDIA_PLAY){if(down&&e.getRepeatCount()==0&&player!=null){if(key==KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)togglePause();else if(key==KeyEvent.KEYCODE_MEDIA_PLAY)player.play();else player.pause();overlay.showControls();updatePlayback();}return true;}
        return overlay!=null&&overlay.handleKey(e)||super.dispatchKeyEvent(e);
    }
    @Override public void onBackPressed(){if(overlay!=null&&overlay.mode()!=LivePlayerOverlay.Mode.HIDDEN)overlay.hide();else finish();}
}
