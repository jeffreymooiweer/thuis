package nl.thuis.launcher;

import android.app.Activity;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.Assert.*;

/** Real Android view rendering and remote-key tests on the host. No ADB or TV connection. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,qualifiers="nl-rNL-w960dp-h540dp-land-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class LivePlayerOverlayTest {
    private Activity activity;
    private LivePlayerOverlay ui;
    private Events events;
    private final AtomicLong clock=new AtomicLong(1793307300000L);
    private final List<LiveTvData.Channel> channels=new ArrayList<>();
    private FrameLayout root;
    private static class Events implements LivePlayerOverlay.Listener {
        int tunes,pauses,lives,retries,exits,audio,subtitles,streams;long seek;String selected="";
        public void tune(String id){tunes++;selected=id;}public void pause(){pauses++;}public void live(){lives++;}public void retry(){retries++;}public void exit(){exits++;}
        public void streams(){streams++;}
        public void seek(long delta){seek+=delta;}public void tracks(boolean sub){if(sub)subtitles++;else audio++;}public void browse(String id){}public void interacted(){}
    }
    @Before public void setUp()throws Exception {
        activity=Robolectric.buildActivity(Activity.class).setup().get();events=new Events();
        root=new FrameLayout(activity);root.setBackgroundColor(0xff151820);activity.setContentView(root);
        ui=new LivePlayerOverlay(activity,events,clock::get);ui.setAnimations(false);root.addView(ui,new FrameLayout.LayoutParams(-1,-1));
        String[] stations={"ONE","TWO","THREE","FOUR","FIVE","SIX","SEVEN"};String[] titles={"The smartest mind","News at night","Life next door","The late show","First responders","Inside the game","Night cinema"};
        JSONArray programs=new JSONArray();long now=clock.get();
        for(int i=0;i<stations.length;i++){LiveTvData.Channel ch=new LiveTvData.Channel("demo","ch"+i,stations[i],""+(i+1),"","","https://example.invalid/stream",false);channels.add(ch);
            programs.put(LiveTvData.program(ch.id,titles[i],"An evening of stories, conversations and unexpected discoveries. Tonight, the guests look back on the moments that changed their lives.",now-900000,now+2700000).put("subtitle","Episode 3").put("category","Entertainment").put("rating","12"));
            programs.put(LiveTvData.program(ch.id,i==3?"After hours":"Up next on "+stations[i],"",now+2700000,now+5400000));
            Bitmap logo=Bitmap.createBitmap(240,160,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(logo);Paint p=new Paint(3);p.setColor(new int[]{0xffee393c,0xff23b7e5,0xff25cd77,0xffff891c,0xffff2449,0xffb85bf5,0xffdfc74c}[i]);c.drawRoundRect(22,48,218,112,8,8,p);p.setColor(Color.WHITE);p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(33);p.setTextAlign(Paint.Align.CENTER);c.drawText(stations[i],120,92,p);ui.putLogo(ch.id,logo);
        }
        ui.setChannels(channels,channels.get(3).id);ui.setPrograms(programs);ui.setPlayback(true,false,false,true,0,0);layout(1920,1080);
    }
    @After public void clean(){activity.finish();}
    private void layout(int w,int h){root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));root.layout(0,0,w,h);}
    private void key(int k){assertTrue(ui.handleKey(new KeyEvent(KeyEvent.ACTION_DOWN,k)));assertTrue(ui.handleKey(new KeyEvent(KeyEvent.ACTION_UP,k)));layout(root.getWidth(),root.getHeight());}
    private void center(){key(KeyEvent.KEYCODE_DPAD_CENTER);}
    private boolean hasText(View v,String part){if(v instanceof TextView&&((TextView)v).getText().toString().contains(part))return true;if(v instanceof android.view.ViewGroup){android.view.ViewGroup g=(android.view.ViewGroup)v;for(int i=0;i<g.getChildCount();i++)if(hasText(g.getChildAt(i),part))return true;}return false;}
    private int count(View v){int total=1;if(v instanceof android.view.ViewGroup){android.view.ViewGroup g=(android.view.ViewGroup)v;for(int i=0;i<g.getChildCount();i++)total+=count(g.getChildAt(i));}return total;}
    @Test public void remoteOpensStreamChoiceForGroupedChannel(){
        LiveTvData.Channel a=new LiveTvData.Channel("demo","a","News HD","1","NL","1","https://example.invalid/a",false);
        LiveTvData.Channel b=new LiveTvData.Channel("demo","b","News FHD","1","NL","2","https://example.invalid/b",false);
        List<LiveTvData.Channel> grouped=ChannelVariants.group(Arrays.asList(a,b),new JSONObject(),ChannelVariants.ANY);
        ui.setChannels(grouped,grouped.get(0).id);ui.showControls();key(KeyEvent.KEYCODE_DPAD_RIGHT);center();assertEquals(1,events.streams);assertEquals(0,events.exits);
    }
    @Test public void remoteSkipsStreamChoiceWhenThereIsOnlyOneStream(){ui.showControls();key(KeyEvent.KEYCODE_DPAD_RIGHT);center();assertEquals(0,events.streams);assertEquals(1,events.exits);}
    @Test public void horizontalControlsStopAtBothEdgesWithoutWrappingOrActing(){
        ui.showControls();for(int i=0;i<20;i++)key(KeyEvent.KEYCODE_DPAD_LEFT);
        assertTrue(find(ui,"Informatie",false).isSelected());assertEquals(0,events.exits);assertEquals(0,events.pauses);
        for(int i=0;i<20;i++)key(KeyEvent.KEYCODE_DPAD_RIGHT);
        assertTrue(find(ui,"Terug naar gids",false).isSelected());assertEquals(0,events.exits);
        key(KeyEvent.KEYCODE_DPAD_LEFT);assertTrue("Unavailable retry and stream buttons are skipped",find(ui,"Pauzeren",false).isSelected());
    }
    @Test public void firstOkOnlyRevealsControls(){center();assertEquals(LivePlayerOverlay.Mode.CONTROLS,ui.mode());assertEquals(0,events.pauses);center();assertEquals(1,events.pauses);}
    @Test public void browseDoesNotZapUntilConfirmation(){key(KeyEvent.KEYCODE_DPAD_UP);key(KeyEvent.KEYCODE_DPAD_DOWN);key(KeyEvent.KEYCODE_DPAD_DOWN);assertEquals(channels.get(5).id,ui.selectedChannel());assertEquals(0,events.tunes);center();assertEquals(1,events.tunes);assertEquals(channels.get(5).id,events.selected);}
    @Test public void selectingPlayingChannelOnlyClosesBrowser(){ui.showChannels();center();assertEquals(0,events.tunes);assertEquals(LivePlayerOverlay.Mode.CONTROLS,ui.mode());}
    @Test public void infoRestoresBrowsedChannel(){ui.showChannels();key(KeyEvent.KEYCODE_DPAD_DOWN);String selected=ui.selectedChannel();key(KeyEvent.KEYCODE_DPAD_RIGHT);assertEquals(LivePlayerOverlay.Mode.INFO,ui.mode());assertTrue(hasText(ui,"First responders"));key(KeyEvent.KEYCODE_BACK);assertEquals(LivePlayerOverlay.Mode.CHANNELS,ui.mode());assertEquals(selected,ui.selectedChannel());assertEquals(0,events.tunes);}
    @Test public void backFirstClosesOverlayThenExits(){ui.showControls();key(KeyEvent.KEYCODE_BACK);assertEquals(LivePlayerOverlay.Mode.HIDDEN,ui.mode());assertEquals(0,events.exits);key(KeyEvent.KEYCODE_BACK);assertEquals(1,events.exits);}
    @Test public void plainLiveStreamDoesNotExposeSeeking(){ui.showControls();key(KeyEvent.KEYCODE_DPAD_UP);assertEquals(LivePlayerOverlay.Mode.CHANNELS,ui.mode());key(KeyEvent.KEYCODE_DPAD_RIGHT);assertEquals(0,events.seek);assertTrue(hasText(ui,"Uitzending · Live"));}
    @Test public void seekOnlyUsesAvailableBuffer(){ui.setPlayback(true,false,true,true,30000,90000);ui.showControls();key(KeyEvent.KEYCODE_DPAD_UP);key(KeyEvent.KEYCODE_DPAD_RIGHT);assertEquals(10000,events.seek);key(KeyEvent.KEYCODE_DPAD_LEFT);assertEquals(0,events.seek);key(KeyEvent.KEYCODE_DPAD_DOWN);center();assertEquals(1,events.pauses);}
    @Test public void holdingOkDoesNotRepeatAnAction(){ui.showControls();assertTrue(ui.handleKey(new KeyEvent(0,0,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER,0)));assertTrue(ui.handleKey(new KeyEvent(0,0,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER,1)));ui.handleKey(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_CENTER));assertEquals(1,events.pauses);}
    @Test public void errorOffersWorkingRetryAndStaysVisible(){ui.setMessage("The source is unreachable.",true);assertEquals(LivePlayerOverlay.Mode.CONTROLS,ui.mode());assertTrue(ui.keepsControls());center();assertEquals(1,events.retries);}
    @Test public void pauseKeepsControlsVisible(){ui.setPlayback(true,true,false,true,0,0);assertTrue(ui.keepsControls());ui.setPlayback(true,false,false,true,0,0);assertFalse(ui.keepsControls());}
    @Test public void protectedChannelDoesNotAttemptPlayback(){List<LiveTvData.Channel> list=new ArrayList<>(channels);list.add(new LiveTvData.Channel("demo","drm","Protected","8","","","https://example.invalid/drm",true));ui.setChannels(list,channels.get(6).id);ui.showChannels();key(KeyEvent.KEYCODE_DPAD_DOWN);center();assertEquals(0,events.tunes);assertTrue(hasText(ui,"beveiligde weergave"));}
    @Test public void unknownGuideHasHonestFallback(){ui.setPrograms(new JSONArray());key(KeyEvent.KEYCODE_INFO);assertTrue(hasText(ui,"geen programmabeschrijving"));assertTrue(hasText(ui,"FOUR"));}
    @Test public void guideRollsOverWithoutRetuning(){ui.showControls();clock.addAndGet(2700001);ui.tick();assertTrue(hasText(ui,"After hours"));assertEquals(0,events.tunes);}
    @Test public void hugeChannelListUsesOnlySevenRows(){List<LiveTvData.Channel> many=new ArrayList<>();for(int i=0;i<5000;i++)many.add(new LiveTvData.Channel("demo","n"+i,"Channel "+i,""+i,"","","https://example.invalid/a",false));int before=count(ui);ui.setChannels(many,many.get(2500).id);ui.showChannels();for(int i=0;i<50;i++)key(KeyEvent.KEYCODE_DPAD_DOWN);assertEquals(many.get(2550).id,ui.selectedChannel());assertEquals(7,ui.visibleChannels().size());assertEquals(before,count(ui));}
    @Test public void listBoundariesDoNotWrapUnexpectedly(){ui.setChannels(channels,channels.get(0).id);ui.showChannels();key(KeyEvent.KEYCODE_DPAD_UP);assertEquals(channels.get(0).id,ui.selectedChannel());for(int i=0;i<12;i++)key(KeyEvent.KEYCODE_DPAD_DOWN);assertEquals(channels.get(6).id,ui.selectedChannel());}
    @Test public void emptyGuideStillAllowsExit(){ui.setChannels(Collections.emptyList(),"");ui.showChannels();assertEquals(LivePlayerOverlay.Mode.HIDDEN,ui.mode());key(KeyEvent.KEYCODE_BACK);assertEquals(1,events.exits);}
    @Test public void disabledPauseDoesNotReceiveOk(){ui.setPlayback(false,false,false,false,0,0);ui.showControls();center();assertEquals(0,events.pauses);assertEquals(LivePlayerOverlay.Mode.INFO,ui.mode());}
    @Test public void rapidBrowseAndHideRevealAnimationsRemainStable(){ui.setAnimations(true);ui.showChannels();for(int i=0;i<3;i++)key(KeyEvent.KEYCODE_DPAD_DOWN);org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(240));assertEquals(channels.get(6).id,ui.selectedChannel());key(KeyEvent.KEYCODE_BACK);center();org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(300));assertEquals(LivePlayerOverlay.Mode.CONTROLS,ui.mode());assertEquals(View.VISIBLE,ui.getVisibility());assertEquals(1f,ui.getAlpha(),.01f);assertEquals(0,events.pauses);}
    @Test public void longProgrammeDescriptionScrolls(){try{String text=String.join(" ",Collections.nCopies(70,"A longer programme description."));ui.setPrograms(new JSONArray().put(LiveTvData.program(channels.get(3).id,"A very long programme title that should stay inside the information panel without spilling over its edge",text,clock.get()-1000,clock.get()+5000)));key(KeyEvent.KEYCODE_INFO);key(KeyEvent.KEYCODE_DPAD_DOWN);org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(500));assertTrue(findScroll(ui).getScrollY()>0);key(KeyEvent.KEYCODE_BACK);assertEquals(LivePlayerOverlay.Mode.CONTROLS,ui.mode());}catch(Exception e){throw new AssertionError(e);}}
    private ScrollView findScroll(View v){if(v instanceof ScrollView)return (ScrollView)v;if(v instanceof android.view.ViewGroup){android.view.ViewGroup g=(android.view.ViewGroup)v;for(int i=0;i<g.getChildCount();i++){ScrollView found=findScroll(g.getChildAt(i));if(found!=null)return found;}}return null;}
    @Test public void renderAtFourViewportSizes()throws Exception {
        // Background represents a running broadcast, not a video-decoder test.
        ImageView backdrop=new ImageView(activity);backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);try(InputStream in=activity.getAssets().open("art/spring.webp")){backdrop.setImageBitmap(BitmapFactory.decodeStream(in));}root.addView(backdrop,0,new FrameLayout.LayoutParams(-1,-1));
        File out=new File(System.getProperty("thuis.screenshots"));assertTrue(out.isDirectory()||out.mkdirs());
        for(int width:new int[]{960,1280,1920,3840}){int height=width*9/16;layout(width,height);ui.showControls();layout(width,height);capture(out,"controls-"+width);ui.showChannels();layout(width,height);capture(out,"channels-"+width);key(KeyEvent.KEYCODE_DPAD_RIGHT);layout(width,height);capture(out,"information-"+width);assertEquals(0,events.tunes);}
    }
    @Test public void selectedIconHasOneContextHintWithoutButtonCaptions(){ui.showControls();layout(1920,1080);View pause=find(ui,"Pauzeren",false),info=find(ui,"Informatie",false);assertNotNull(pause);assertTrue(pause.isSelected());assertFalse(info.isSelected());assertTrue(hasText(ui,"Pauzeren"));assertEquals(1,((android.view.ViewGroup)pause).getChildCount());assertNull(find(ui,"Informatie",true));key(KeyEvent.KEYCODE_DPAD_LEFT);assertTrue(find(ui,"Zenders",false).isSelected());assertFalse(pause.isSelected());assertTrue(hasText(ui,"Zenders"));assertNull(find(ui,"Pauzeren",true));}
    @Test public void compactControlsAndBrowseArrowsAreNotClipped(){ui.showControls();layout(1920,1080);View action=find(ui,"Terug naar gids",false);android.graphics.Rect visible=new android.graphics.Rect();assertTrue(action.getGlobalVisibleRect(visible));assertEquals(action.getWidth(),visible.width());View title=find(ui,"The late show",true);assertTrue(title.getGlobalVisibleRect(visible));assertTrue("Title leaves more of the video visible",visible.top>=790);ui.showChannels();layout(1920,1080);for(String name:new String[]{"Vorige zender","Volgende zender"}){View arrow=find(ui,name,false);assertNotNull(arrow);assertTrue(arrow.getGlobalVisibleRect(visible));assertEquals(arrow.getHeight(),visible.height());}}
    @Test public void sportsBundleOpensAndBackReturnsWithoutTuning()throws Exception {
        List<LiveTvData.Channel> many=new ArrayList<>(channels);for(int i=1;i<=80;i++)many.add(new LiveTvData.Channel("demo","event"+i,"Viaplay Extra "+i,""+(i+7),"NL | SPORTS","","https://fixture.invalid/live",false));
        ui.setChannels(many,channels.get(6).id);ui.showChannels();key(KeyEvent.KEYCODE_DPAD_DOWN);assertTrue(hasText(ui,"80 zenders · OK om te openen"));assertEquals(8,ui.zapChannels().size());center();assertEquals(0,events.tunes);assertEquals(80,ui.zapChannels().size());key(KeyEvent.KEYCODE_DPAD_DOWN);assertEquals(many.get(8).id,ui.selectedChannel());key(KeyEvent.KEYCODE_BACK);assertEquals(LivePlayerOverlay.Mode.CHANNELS,ui.mode());assertEquals(8,ui.zapChannels().size());assertTrue(hasText(ui,"80 zenders · OK om te openen"));
        File out=new File(System.getProperty("thuis.screenshots"));out.mkdirs();layout(1920,1080);capture(out,"sports-bundle");center();key(KeyEvent.KEYCODE_DPAD_DOWN);center();assertEquals(1,events.tunes);assertEquals(many.get(8).id,events.selected);
    }
    @Test public void loadingMoreChannelsKeepsBrowsedSelection(){ui.showChannels();key(KeyEvent.KEYCODE_DPAD_DOWN);String selected=ui.selectedChannel();List<LiveTvData.Channel> extended=new ArrayList<>(channels);extended.add(0,new LiveTvData.Channel("demo","new","Earlier channel","0","","","https://fixture.invalid/live",false));ui.setChannels(extended,channels.get(3).id);assertEquals(selected,ui.selectedChannel());}
    private View find(View v,String value,boolean text){if(v.getVisibility()!=View.VISIBLE)return null;if(text&&v instanceof TextView&&value.contentEquals(((TextView)v).getText()))return v;if(!text&&value.equals(v.getContentDescription()))return v;if(v instanceof android.view.ViewGroup){android.view.ViewGroup g=(android.view.ViewGroup)v;for(int i=0;i<g.getChildCount();i++){View found=find(g.getChildAt(i),value,text);if(found!=null)return found;}}return null;}
    @Test public void alignedTextStaysWithinItsView(){ui.showControls();layout(1920,1080);inspectText(ui);ui.showChannels();layout(1920,1080);inspectText(ui);key(KeyEvent.KEYCODE_DPAD_RIGHT);inspectText(ui);}
    private void inspectText(View v){if(v.getVisibility()!=View.VISIBLE)return;if(v instanceof TextView){TextView t=(TextView)v;if(t.getLayout()!=null&&t.getText().length()>0){android.text.Layout l=t.getLayout();assertTrue("Text layout must fit: "+t.getText(),l.getWidth()<=t.getWidth());}}if(v instanceof android.view.ViewGroup){android.view.ViewGroup g=(android.view.ViewGroup)v;for(int i=0;i<g.getChildCount();i++)inspectText(g.getChildAt(i));}}
    private void capture(File out,String name)throws Exception {Bitmap image=Bitmap.createBitmap(root.getWidth(),root.getHeight(),Bitmap.Config.ARGB_8888);root.draw(new Canvas(image));try(FileOutputStream stream=new FileOutputStream(new File(out,name+".png"))){assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,stream));}assertNotEquals(Color.TRANSPARENT,image.getPixel(root.getWidth()/2,root.getHeight()/2));image.recycle();}
}
