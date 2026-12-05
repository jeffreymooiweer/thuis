package nl.thuis.launcher;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.view.WindowManager;
import androidx.media3.common.*;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;
import org.json.JSONObject;

/** Playback accepts a durable recording ID, never an arbitrary file path from the WebView. */
@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
public final class RecordedPlayerActivity extends Activity {
    private ExoPlayer player;private PlayerView view;private long position;
    @Override protected void attachBaseContext(Context base){super.attachBaseContext(AppLanguage.wrap(base));}
    @Override public void onCreate(Bundle saved){super.onCreate(saved);if(saved!=null)position=saved.getLong("position");getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);getWindow().getDecorView().setSystemUiVisibility(5894);view=new PlayerView(this);setContentView(view);}
    @Override protected void onResume(){super.onResume();try{JSONObject row=RecordingManager.get(this).store.find(getIntent().getStringExtra("recordingId"));String uri=row.optString("uri");if(uri.isEmpty())throw new Exception();if(row.optBoolean("tuner")){startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(uri)));finish();return;}
        player=new ExoPlayer.Builder(this).build();view.setPlayer(player);player.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).build(),true);player.setMediaItem(MediaItem.fromUri(uri));player.seekTo(position);player.prepare();player.play();view.requestFocus();
        player.addListener(new Player.Listener(){public void onPlayerError(PlaybackException error){failure();}});
    }catch(Exception e){failure();}}
    private void failure(){new AlertDialog.Builder(this).setMessage(AppMessages.text(this,"This recording could not be opened. Reconnect its storage drive.","This recording could not be opened. Reconnect its storage drive.")).setPositiveButton(android.R.string.ok,(d,w)->finish()).setOnCancelListener(d->finish()).show();}
    @Override protected void onPause(){if(player!=null){position=player.getCurrentPosition();view.setPlayer(null);player.release();player=null;}super.onPause();}
    @Override protected void onSaveInstanceState(Bundle out){out.putLong("position",player==null?position:player.getCurrentPosition());super.onSaveInstanceState(out);}
}
