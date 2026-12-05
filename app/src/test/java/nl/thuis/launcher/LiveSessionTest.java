package nl.thuis.launcher;

import android.os.Looper;
import androidx.media3.exoplayer.ExoPlayer;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.Collections;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
@LooperMode(LooperMode.Mode.PAUSED)
public class LiveSessionTest {
    private LiveSession session;private LiveTvClient.Playback playback;private int releases,starts;
    @Before public void setup()throws Exception{
        LiveTvClient.Source source=new LiveTvClient.Source(new JSONObject().put("id","src_aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa").put("type","iptv").put("url","https://fixture.test"));
        LiveTvData.Channel channel=new LiveTvData.Channel(source.id,"one","NPO 1","1","","one","https://fixture.test/live.ts",false);
        playback=new LiveTvClient.Playback(source,channel,Collections.singletonList(channel),null);
        ExoPlayer player=(ExoPlayer)Proxy.newProxyInstance(ExoPlayer.class.getClassLoader(),new Class[]{ExoPlayer.class},(p,m,a)->{if(m.getName().equals("release"))releases++;if(m.getName().equals("prepare")||m.getName().equals("play"))starts++;if(m.getReturnType()==boolean.class)return false;if(m.getReturnType()==int.class)return 0;if(m.getReturnType()==long.class)return 0L;if(m.getReturnType()==float.class)return 0f;return null;});
        session=new LiveSession(player,playback,LiveConnections.acquire(LiveConnections.account(playback),1,0));
    }
    @After public void close(){session.close();Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(6));}
    @Test public void handoffTransfersSamePlayerAndLeaseWithoutStartingAnotherStream(){
        String ticket=LiveSession.handoff(session);assertEquals(1,LiveConnections.used(LiveConnections.account(playback)));
        assertNull(LiveSession.take(ticket,playback.channel.source,"wrong-channel"));
        LiveSession taken=LiveSession.take(ticket,playback.channel.source,playback.channel.id);assertSame(session,taken);assertSame(session.player,taken.player);assertEquals(0,starts);assertEquals(0,releases);
        assertNull(LiveSession.take(ticket,playback.channel.source,playback.channel.id));Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(6));assertEquals(0,releases);
        taken.close();taken.close();assertEquals(1,releases);assertEquals(0,LiveConnections.used(LiveConnections.account(playback)));
    }
    @Test public void failedActivityLaunchExpiresTransferAndReleasesConnection(){LiveSession.handoff(session);Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(6));assertEquals(1,releases);assertEquals(0,LiveConnections.used(LiveConnections.account(playback)));}
}
