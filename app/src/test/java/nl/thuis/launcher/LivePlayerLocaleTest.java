package nl.thuis.launcher;
import android.app.Activity;
import android.content.Context;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.json.*;
import java.io.*;
import java.util.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,qualifiers="ar-w960dp-h540dp-land-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class LivePlayerLocaleTest {
 @Test public void arabicOverlayMirrorsControlsAndKeepsPhysicalSeekDirection()throws Exception{
  Activity activity=Robolectric.buildActivity(Activity.class).setup().get();new LauncherConfig(activity).save(new JSONObject().put("language","ar"));Context c=AppLanguage.wrap(activity);final long[] seek={0};final int[] exits={0};
  LivePlayerOverlay ui=new LivePlayerOverlay(c,new LivePlayerOverlay.Listener(){public void tune(String id){}public void pause(){}public void seek(long d){seek[0]=d;}public void live(){}public void tracks(boolean b){}public void retry(){}public void exit(){exits[0]++;}public void browse(String id){}public void interacted(){}},()->1700000000000L);
  FrameLayout root=new FrameLayout(c);root.setBackgroundColor(0xff151820);root.addView(ui,new FrameLayout.LayoutParams(-1,-1));activity.setContentView(root);ui.setAnimations(false);LiveTvData.Channel channel=new LiveTvData.Channel("demo","one","Example TV","1","NL","one","https://example.invalid/live",false);ui.setChannels(Arrays.asList(channel),channel.id);ui.setPlayback(true,false,true,true,20000,100000);layout(root,1280,720);ui.showControls();layout(root,1280,720);
  ViewGroup scene=(ViewGroup)ui.getChildAt(0),controls=(ViewGroup)scene.getChildAt(0);assertEquals(0,scene.getLeft());assertEquals(View.LAYOUT_DIRECTION_RTL,ui.getLayoutDirection());assertEquals("Latin provider titles align to the RTL reading edge",Gravity.RIGHT,((TextView)controls.getChildAt(1)).getGravity()&Gravity.HORIZONTAL_GRAVITY_MASK);List<View> actions=new ArrayList<>();for(int i=0;i<controls.getChildCount();i++){View v=controls.getChildAt(i);if(v.getClass().getSimpleName().equals("Action"))actions.add(v);}assertEquals("All control positions are available to compare",9,actions.size());assertTrue("RTL controls must run right to left: "+actions.get(0).getLeft()+" / "+actions.get(1).getLeft(),actions.get(0).getLeft()>actions.get(1).getLeft());
  // The overlay consumes remote input and exposes its selected action independently
  // of window focus, which is not assigned by Robolectric's synthetic TV window.
  assertTrue(actions.get(5).isSelected());key(ui,KeyEvent.KEYCODE_DPAD_LEFT);assertTrue(actions.get(8).isSelected());assertFalse(actions.get(5).isSelected());assertTrue(actions.get(8).getLeft()<actions.get(5).getLeft());for(int i=0;i<20;i++)key(ui,KeyEvent.KEYCODE_DPAD_LEFT);assertTrue("RTL end stops without wrapping",actions.get(8).isSelected());key(ui,KeyEvent.KEYCODE_DPAD_CENTER);assertEquals(1,exits[0]);key(ui,KeyEvent.KEYCODE_DPAD_RIGHT);assertTrue(actions.get(5).isSelected());key(ui,KeyEvent.KEYCODE_DPAD_UP);key(ui,KeyEvent.KEYCODE_DPAD_RIGHT);assertEquals(10000,seek[0]);
  for(int width:new int[]{1280,1920,3840}){layout(root,width,width*9/16);assertEquals(0,scene.getLeft());assertEquals(width/1920f,scene.getScaleX(),.001f);}
  ui.showControls();layout(root,1920,1080);File dir=new File(System.getProperty("thuis.screenshots","build"),"../i18n").getCanonicalFile();java.nio.file.Files.createDirectories(dir.toPath());Bitmap image=Bitmap.createBitmap(1920,1080,Bitmap.Config.ARGB_8888);root.draw(new Canvas(image));try(FileOutputStream output=new FileOutputStream(new File(dir,"native-ar.png"))){image.compress(Bitmap.CompressFormat.PNG,100,output);}image.recycle();
  activity.getSharedPreferences("thuis",0).edit().clear().commit();activity.finish();
 }
 private static void layout(View view,int w,int h){view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));view.layout(0,0,w,h);}
 private static void key(LivePlayerOverlay ui,int code){ui.handleKey(new KeyEvent(KeyEvent.ACTION_DOWN,code));ui.handleKey(new KeyEvent(KeyEvent.ACTION_UP,code));}
}
