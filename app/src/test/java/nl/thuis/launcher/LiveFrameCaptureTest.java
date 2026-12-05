package nl.thuis.launcher;

import android.graphics.*;
import android.os.Looper;
import android.view.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.IntConsumer;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LiveFrameCaptureTest {
    private SurfaceView surface;private final List<byte[]> saved=new ArrayList<>();
    @Before public void setUp(){surface=new SurfaceView(RuntimeEnvironment.getApplication());}
    private void waitFor(long milliseconds){Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(milliseconds));}
    private static void paint(Bitmap b){Canvas c=new Canvas(b);c.drawColor(Color.BLUE);Paint p=new Paint();p.setColor(Color.YELLOW);c.drawRect(0,0,b.getWidth()/2f,b.getHeight(),p);}
    @Test public void existingFrameIsScaledAndSavedOnce(){int[] copies={0};LiveFrameCapture capture=new LiveFrameCapture(Runnable::run,(s,b,done,h)->{copies[0]++;assertEquals(640,b.getWidth());assertEquals(360,b.getHeight());paint(b);done.accept(PixelCopy.SUCCESS);});capture.start(surface,16f/9f,()->true,saved::add);waitFor(500);assertEquals(0,copies[0]);waitFor(250);assertEquals(1,copies[0]);assertEquals(1,saved.size());assertEquals("image/jpeg",PlexData.imageMime(saved.get(0)));waitFor(10000);assertEquals(1,copies[0]);}
    @Test public void protectedOrInvalidSurfaceIsNotRetried(){int[] copies={0};LiveFrameCapture capture=new LiveFrameCapture(Runnable::run,(s,b,done,h)->{copies[0]++;done.accept(PixelCopy.ERROR_SOURCE_INVALID);});capture.start(surface,16f/9f,()->true,saved::add);waitFor(10000);assertEquals(1,copies[0]);assertTrue(saved.isEmpty());}
    @Test public void blackFramesRetryOnlyTwice(){int[] copies={0};LiveFrameCapture capture=new LiveFrameCapture(Runnable::run,(s,b,done,h)->{copies[0]++;b.eraseColor(Color.BLACK);done.accept(PixelCopy.SUCCESS);});capture.start(surface,16f/9f,()->true,saved::add);waitFor(10000);assertEquals(3,copies[0]);assertTrue(saved.isEmpty());}
    @Test public void emptyBufferCanRecoverWithoutStartingAnotherStream(){int[] copies={0};LiveFrameCapture capture=new LiveFrameCapture(Runnable::run,(s,b,done,h)->{if(++copies[0]==1)done.accept(PixelCopy.ERROR_SOURCE_NO_DATA);else{paint(b);done.accept(PixelCopy.SUCCESS);}});capture.start(surface,16f/9f,()->true,saved::add);waitFor(3000);assertEquals(2,copies[0]);assertEquals(1,saved.size());}
    @Test public void navigationDiscardsAnInFlightFrame(){IntConsumer[] callback={null};Bitmap[] image={null};LiveFrameCapture capture=new LiveFrameCapture(Runnable::run,(s,b,done,h)->{paint(b);image[0]=b;callback[0]=done;});capture.start(surface,16f/9f,()->true,saved::add);waitFor(700);capture.cancel();callback[0].accept(PixelCopy.SUCCESS);waitFor(100);assertTrue(saved.isEmpty());assertTrue(image[0].isRecycled());}
    @Test public void cancelledQueuedCopyStillRecyclesItsBitmap(){Bitmap[] image={null};LiveFrameCapture capture=new LiveFrameCapture(Runnable::run,(s,b,done,h)->{paint(b);image[0]=b;h.postDelayed(()->done.accept(PixelCopy.SUCCESS),100);});capture.start(surface,16f/9f,()->true,saved::add);waitFor(700);capture.cancel();waitFor(100);assertTrue(saved.isEmpty());assertTrue(image[0].isRecycled());}
    @Test public void backgroundOrProgrammeBoundaryDiscardsFrame(){IntConsumer[] callback={null};AtomicBoolean current=new AtomicBoolean(true);LiveFrameCapture capture=new LiveFrameCapture(Runnable::run,(s,b,done,h)->{paint(b);callback[0]=done;});capture.start(surface,16f/9f,current::get,saved::add);waitFor(700);current.set(false);callback[0].accept(PixelCopy.SUCCESS);waitFor(100);assertTrue(saved.isEmpty());}
    @Test public void cancelBeforeFirstCopyDoesNothing(){LiveFrameCapture capture=new LiveFrameCapture(Runnable::run,(s,b,done,h)->fail("Copy after cancel"));capture.start(surface,16f/9f,()->true,saved::add);capture.cancel();waitFor(1000);assertTrue(saved.isEmpty());}
}
