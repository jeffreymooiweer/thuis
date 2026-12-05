package nl.thuis.launcher;

import android.os.Looper;
import android.view.KeyEvent;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import java.lang.reflect.*;
import java.time.Duration;
import static org.junit.Assert.*;

/** Tests Activity/overlay wiring with a fake player; it does not simulate codecs or a tuner. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,qualifiers="nl-rNL-w960dp-h540dp-land-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class LivePlayerActivityTest {
    private ActivityController<LivePlayerActivity> controller;
    private LivePlayerActivity activity;
    private LivePlayerOverlay overlay;
    private boolean playing=true,seekable;
    private int released;
    private long position=30000;
    @Before public void setup()throws Exception {
        // No sourceId/channelId: no network or tuner session can be opened.
        controller=Robolectric.buildActivity(LivePlayerActivity.class).setup();activity=controller.get();
        overlay=(LivePlayerOverlay)field("overlay").get(activity);overlay.setAnimations(false);
        ExoPlayer fake=(ExoPlayer)Proxy.newProxyInstance(ExoPlayer.class.getClassLoader(),new Class<?>[]{ExoPlayer.class},(p,m,a)->{
            switch(m.getName()){
                case "getPlaybackState":return Player.STATE_READY;
                case "getPlayWhenReady":return playing;
                case "isCommandAvailable":return true;
                case "isCurrentMediaItemSeekable":return seekable;
                case "isCurrentMediaItemLive":return true;
                case "getCurrentPosition":return position;
                case "getDuration":return 90000L;
                case "pause":playing=false;return null;
                case "play":playing=true;return null;
                case "seekTo":position=(Long)a[0];return null;
                case "seekToDefaultPosition":position=90000;return null;
                case "release":released++;return null;
                case "toString":return "Local fake player";
                default:if(m.getReturnType()==boolean.class)return false;if(m.getReturnType()==int.class)return 0;if(m.getReturnType()==long.class)return 0L;if(m.getReturnType()==float.class)return 0f;return null;
            }
        });field("player").set(activity,fake);invoke("updatePlayback");
    }
    private Field field(String name)throws Exception{Field f=LivePlayerActivity.class.getDeclaredField(name);f.setAccessible(true);return f;}
    private void invoke(String name)throws Exception{Method m=LivePlayerActivity.class.getDeclaredMethod(name);m.setAccessible(true);m.invoke(activity);}
    private void key(int key){activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,key));activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,key));}
    @After public void close(){controller.pause().stop().destroy();}
    @Test public void centerRevealDoesNotPauseUntilSecondPress(){key(KeyEvent.KEYCODE_DPAD_CENTER);assertTrue(playing);assertEquals(LivePlayerOverlay.Mode.CONTROLS,overlay.mode());key(KeyEvent.KEYCODE_DPAD_CENTER);assertFalse(playing);}
    @Test public void playbackControlsHideAfterInactivity(){overlay.showControls();Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(6200));assertEquals(LivePlayerOverlay.Mode.HIDDEN,overlay.mode());}
    @Test public void pausedPlaybackKeepsControls(){key(KeyEvent.KEYCODE_MEDIA_PAUSE);Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(6200));assertFalse(playing);assertEquals(LivePlayerOverlay.Mode.CONTROLS,overlay.mode());key(KeyEvent.KEYCODE_MEDIA_PLAY);assertTrue(playing);}
    @Test public void remoteSeekingIsBoundedToTheActualStreamBuffer()throws Exception {seekable=true;invoke("updatePlayback");overlay.showControls();key(KeyEvent.KEYCODE_DPAD_UP);for(int i=0;i<10;i++)key(KeyEvent.KEYCODE_DPAD_LEFT);assertEquals(0,position);for(int i=0;i<12;i++)key(KeyEvent.KEYCODE_DPAD_RIGHT);assertEquals(90000,position);}
    @Test public void leavingReleasesPlayerExactlyOnce()throws Exception {controller.pause();assertEquals(1,released);assertNull(field("player").get(activity));controller.resume();assertEquals(1,released);}
    @Test public void errorsStayVisibleAndBackCanCloseThem(){overlay.setMessage("Source unavailable",true);Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(6200));assertEquals(LivePlayerOverlay.Mode.CONTROLS,overlay.mode());key(KeyEvent.KEYCODE_BACK);assertEquals(LivePlayerOverlay.Mode.HIDDEN,overlay.mode());}
}
