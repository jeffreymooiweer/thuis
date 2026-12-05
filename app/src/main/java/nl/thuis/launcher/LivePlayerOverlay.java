package nl.thuis.launcher;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.*;
import android.util.TypedValue;
import android.view.*;
import android.view.accessibility.AccessibilityEvent;
import android.widget.*;
import android.text.TextUtils;
import org.json.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.function.LongSupplier;

/** Native, resolution-independent playback chrome. It never touches the video surface or display mode. */
final class LivePlayerOverlay extends FrameLayout {
    enum Mode { HIDDEN, CONTROLS, CHANNELS, INFO }
    interface Listener {
        void tune(String id);
        void pause();
        void seek(long deltaMs);
        void live();
        void tracks(boolean subtitles);
        default void streams() {}
        void retry();
        void exit();
        void browse(String id);
        void interacted();
    }
    private static final int WHITE=0xfff3f3f7, MUTED=0xffbabac2, MINT=0xff24b893;
    private final FrameLayout scene, controls, browser, info;
    private final Listener listener;
    private final LongSupplier clock;
    private final boolean rtl;
    private final TextView title, subtitle, start, end, status, timelineHint, infoTitle, infoMeta, infoSubtitle, infoBody, infoTags;
    private final ImageView station, infoStation;
    private final ScrollView infoScroll;
    private final Progress timeline;
    private final List<Action> buttons=new ArrayList<>();
    private final List<ChannelRow> rows=new ArrayList<>();
    private final android.util.LruCache<String,Bitmap> logoCache=new android.util.LruCache<>(24);
    private final Set<Integer> pressed=new HashSet<>();
    private List<LiveTvData.Channel> channels=Collections.emptyList();
    private LivePlayerGuide guide=new LivePlayerGuide(null);
    private String playingId="", message="", openBundle="";
    private JSONObject sportsConfig=new JSONObject();
    private List<PlayerChannelList.Row> channelRows=Collections.emptyList(),topRows=Collections.emptyList();
    private int selected, focused=5;
    private boolean canPause, paused, seekable, live, failed, timelineFocused, animations=true;
    private long position, duration;
    private Mode mode=Mode.HIDDEN, infoReturn=Mode.CONTROLS;

    LivePlayerOverlay(Context context, Listener listener) { this(context,listener,System::currentTimeMillis); }
    LivePlayerOverlay(Context context, Listener listener, LongSupplier clock) {
        super(context); this.listener=listener; this.clock=clock;rtl=context.getResources().getConfiguration().getLayoutDirection()==View.LAYOUT_DIRECTION_RTL;
        setLayoutDirection(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);setClipChildren(false); setFocusable(true);
        scene=new FrameLayout(context); scene.setPivotX(0); scene.setPivotY(0);
        FrameLayout.LayoutParams sceneBounds=new FrameLayout.LayoutParams(1920,1080,Gravity.TOP|Gravity.LEFT);addView(scene,sceneBounds);
        controls=panel(null);
        View shade=new View(context);shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0x00000000,0xb0000000,0xf0000000}));place(controls,shade,0,714,1920,366);
        browser=panel(new GradientDrawable((rtl?GradientDrawable.Orientation.RIGHT_LEFT:GradientDrawable.Orientation.LEFT_RIGHT),new int[]{0xed06070a,0xb006070a,0x1006070a}));
        info=panel(new ColorDrawable(0x99000000));

        title=label(38,true,WHITE); place(controls,title,96,798,1530,50);
        subtitle=label(24,false,WHITE); place(controls,subtitle,96,852,1000,34);
        status=label(22,false,MUTED); place(controls,status,96,752,1728,38);
        start=label(22,false,WHITE); start.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL); place(controls,start,96,900,480,32);
        end=label(22,false,WHITE); end.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL); place(controls,end,1344,900,480,32);
        timeline=new Progress(context);timeline.setFocusableInTouchMode(true);place(controls,timeline,96,932,1728,30);
        timelineHint=label(18,false,MUTED); timelineHint.setGravity(Gravity.END|Gravity.CENTER_VERTICAL); place(controls,timelineHint,1150,852,674,34);
        action(getContext().getString(R.string.live_information),"info",96,()->showInfo(false));
        action(getContext().getString(R.string.live_go_live),"live",224,listener::live);
        action(getContext().getString(R.string.live_subtitles),"subtitles",352,()->listener.tracks(true));
        action(getContext().getString(R.string.live_audio),"audio",480,()->listener.tracks(false));
        action(getContext().getString(R.string.live_channels),"channels",608,this::showChannels);
        action(getContext().getString(R.string.live_pause),"pause",912,listener::pause);
        action(getContext().getString(R.string.live_choose_stream),"streams",1136,listener::streams);
        action(getContext().getString(R.string.live_retry),"retry",1376,listener::retry);
        action(getContext().getString(R.string.live_to_guide),"back",1536,listener::exit);
        station=new ImageView(context); station.setScaleType(ImageView.ScaleType.FIT_CENTER); place(controls,station,1728,978,96,54);
        for(int i=-3;i<=3;i++){ChannelRow row=new ChannelRow(context,i);rows.add(row);place(browser,row,0,0,1120,216);}
        TextView browseHint=label(18,false,MUTED);browseHint.setText(getContext().getString(R.string.live_browse_hint));place(browser,browseHint,80,1030,1150,28);
        FrameLayout card=new FrameLayout(context);card.setBackground(round(0xff34353f,18,0,0));place(info,card,384,294,1152,492);
        infoTitle=label(48,true,WHITE);place(card,infoTitle,64,60,1024,70);
        infoStation=new ImageView(context);infoStation.setScaleType(ImageView.ScaleType.FIT_CENTER);place(card,infoStation,64,158,90,64);
        infoSubtitle=label(27,true,WHITE);place(card,infoSubtitle,196,158,880,42);
        infoMeta=label(24,false,MUTED);place(card,infoMeta,196,204,880,40);
        infoScroll=new ScrollView(context);infoScroll.setFillViewport(false);infoScroll.setVerticalScrollBarEnabled(true);place(card,infoScroll,64,266,1024,116);
        infoBody=label(25,false,WHITE);infoBody.setSingleLine(false);infoBody.setEllipsize(null);infoBody.setLineSpacing(4,1);infoBody.setGravity(Gravity.TOP|(rtl?Gravity.RIGHT:Gravity.LEFT));
        infoScroll.addView(infoBody,new ScrollView.LayoutParams(-1,-2));
        infoTags=label(24,true,MUTED);place(card,infoTags,64,408,770,38);
        TextView close=label(22,false,MUTED);close.setText(getContext().getString(R.string.live_close_hint));close.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);place(card,close,820,408,268,38);
        info.setFocusable(true);info.setContentDescription(getContext().getString(R.string.live_info_accessibility));
        setVisibility(INVISIBLE);render();
    }
    private FrameLayout panel(Drawable background){FrameLayout v=new FrameLayout(getContext());v.setBackground(background);scene.addView(v,new FrameLayout.LayoutParams(1920,1080));return v;}
    private void place(FrameLayout parent,View v,int x,int y,int w,int h){FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(w,h);p.gravity=Gravity.TOP|Gravity.LEFT;int parentWidth=parent instanceof ChannelRow?1120:parent instanceof Action?96:parent.getLayoutParams()==null?1920:parent.getLayoutParams().width;boolean transport=parent==controls&&(y==900||y==932);p.leftMargin=rtl&&!transport?Math.max(0,parentWidth-x-w):x;p.topMargin=y;parent.addView(v,p);}
    private TextView label(int size,boolean bold,int color){TextView t=new TextView(getContext());t.setTextSize(TypedValue.COMPLEX_UNIT_PX,size);t.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));t.setTextColor(color);t.setGravity((rtl?Gravity.RIGHT:Gravity.LEFT)|Gravity.CENTER_VERTICAL);t.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);t.setMaxLines(1);t.setHorizontallyScrolling(false);t.setEllipsize(TextUtils.TruncateAt.END);t.setIncludeFontPadding(false);return t;}
    private static GradientDrawable round(int color,int radius,int stroke,int strokeColor){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(radius);if(stroke>0)d.setStroke(stroke,strokeColor);return d;}
    @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){super.onSizeChanged(w,h,oldw,oldh);float scale=Math.min(w/1920f,h/1080f);scene.setScaleX(scale);scene.setScaleY(scale);scene.setTranslationX((w-1920*scale)/2);scene.setTranslationY((h-1080*scale)/2);}
    void setAnimations(boolean enabled){animations=enabled;}
    Mode mode(){return mode;}
    String selectedChannel(){PlayerChannelList.Row row=selectedRow();return row==null?"":row.channels.get(0).id;}
    void setSportsConfig(JSONObject config){sportsConfig=config==null?new JSONObject():config;rebuildRows(playingId);render();}
    private void rebuildRows(String anchor){topRows=PlayerChannelList.rows(channels,sportsConfig);channelRows=topRows;
        if(!openBundle.isEmpty()){PlayerChannelList.Row bundle=null;for(PlayerChannelList.Row row:topRows)if(row.key.equals(openBundle))bundle=row;
            if(bundle==null)openBundle="";else{channelRows=new ArrayList<>();for(LiveTvData.Channel c:bundle.channels)channelRows.add(new PlayerChannelList.Row(c));}}
        selected=rowIndex(anchor);
    }
    private int rowIndex(String id){for(int i=0;i<channelRows.size();i++)if(channelRows.get(i).key.equals(id)||channelRows.get(i).contains(id))return i;return 0;}
    private PlayerChannelList.Row selectedRow(){return channelRows.isEmpty()?null:channelRows.get(Math.min(selected,channelRows.size()-1));}
    private void closeBundle(){String anchor=openBundle;openBundle="";rebuildRows(anchor);render();notifyBrowse();}
    List<LiveTvData.Channel> zapChannels(){return PlayerChannelList.zap(channelRows,playingId);}
    boolean nearChannelEnd(){return openBundle.isEmpty()&&selected>=channelRows.size()-5;}
    List<LiveTvData.Channel> visibleChannels(){List<LiveTvData.Channel> out=new ArrayList<>();if(channels.isEmpty())return out;
        if(mode!=Mode.CHANNELS&&mode!=Mode.INFO){out.add(playing());return out;}
        for(int i=Math.max(0,selected-3);i<Math.min(channelRows.size(),selected+4);i++){PlayerChannelList.Row row=channelRows.get(i);if(!row.bundle)out.add(row.channels.get(0));}
        return out;
    }
    void setChannels(List<LiveTvData.Channel> value,String playing){String before=selectedRow()==null?"":selectedRow().key;channels=value==null?Collections.emptyList():value;playingId=playing;rebuildRows(mode==Mode.CHANNELS?before:playing);render();}
    void setPrograms(JSONArray programs){guide=new LivePlayerGuide(programs);render();}
    boolean hasLogo(String id){return logoCache.get(id)!=null;}
    void putLogo(String id,Bitmap image){if(image!=null){logoCache.put(id,image);render();}}
    void setPlayback(boolean pause,boolean isPaused,boolean seek,boolean isLive,long pos,long length){canPause=pause;paused=isPaused;seekable=seek&&length>0;live=isLive;position=Math.max(0,pos);duration=Math.max(0,length);renderControls();}
    void setMessage(String value,boolean error){message=value==null?"":value;failed=error;if(error){show(Mode.CONTROLS);focus(7);}render();}
    void tick(){render();}
    boolean keepsControls(){return failed||paused;}
    void showControls(){show(Mode.CONTROLS);focus(canPause?5:0);}
    void hide(){show(Mode.HIDDEN);}
    void showChannels(){if(channels.isEmpty())return;rebuildRows(playingId);show(Mode.CHANNELS);notifyBrowse();}
    private void showInfo(boolean browsing){infoReturn=browsing?Mode.CHANNELS:Mode.CONTROLS;if(!browsing)selected=rowIndex(playingId);show(Mode.INFO);infoScroll.scrollTo(0,0);info.requestFocus();notifyBrowse();}
    private void show(Mode next){
        animate().cancel();mode=next;
        if(next==Mode.HIDDEN&&animations&&getVisibility()==VISIBLE){animate().alpha(0).setDuration(180).withEndAction(()->{if(mode==Mode.HIDDEN){setVisibility(INVISIBLE);render();}}).start();listener.interacted();return;}
        setAlpha(1);setVisibility(next==Mode.HIDDEN?INVISIBLE:VISIBLE);render();if(next==Mode.CHANNELS)rows.get(3).requestFocus();
        if(next!=Mode.HIDDEN&&animations){setAlpha(.4f);animate().alpha(1).setDuration(160).start();}listener.interacted();
    }
    private int indexOf(String id){for(int i=0;i<channels.size();i++)if(channels.get(i).matches(id))return i;return 0;}
    private LiveTvData.Channel selected(){PlayerChannelList.Row row=selectedRow();return row==null?null:row.channels.get(0);}
    private LiveTvData.Channel playing(){return channels.isEmpty()?null:channels.get(indexOf(playingId));}
    private String title(LiveTvData.Channel c,JSONObject p){return p.optString("title").isEmpty()?c==null?getContext().getString(R.string.live_tv):c.title:p.optString("title");}
    private String time(long millis){return millis<=0?"":new SimpleDateFormat("HH:mm",AppLanguage.locale(getContext())).format(new Date(millis));}
    private String join(String... values){StringJoiner out=new StringJoiner(" · ");for(String v:values)if(v!=null&&!v.trim().isEmpty())out.add(v);return out.toString();}
    private void render(){controls.setVisibility(mode==Mode.CONTROLS?VISIBLE:GONE);browser.setVisibility(mode==Mode.CHANNELS?VISIBLE:GONE);info.setVisibility(mode==Mode.INFO?VISIBLE:GONE);renderControls();if(mode==Mode.CHANNELS)renderChannels(0);if(mode==Mode.INFO)renderInfo();}
    private void renderControls(){LiveTvData.Channel c=playing();JSONObject p=guide.now(playingId,clock.getAsLong());title.setText(title(c,p));subtitle.setText(join(p.optString("subtitle"),p.optString("episode")));if(subtitle.getText().length()==0)subtitle.setText(c==null?"":join(c.displayNumber(),c.title));status.setText(message);status.setTextColor(failed?0xffffc493:MUTED);
        float progress=seekable?(duration==0?0:(float)position/duration):LivePlayerGuide.progress(p,clock.getAsLong());timeline.value=Math.max(0,Math.min(1,progress));timeline.interactive=seekable;timeline.setFocusable(seekable);if(!seekable&&timelineFocused)focus(canPause?5:0);timeline.selected=timelineFocused;timeline.invalidate();
        if(seekable){start.setText(elapsed(position));end.setText(elapsed(duration));timelineHint.setText(live?getContext().getString(R.string.live_buffer_seek):getContext().getString(R.string.live_seek));}else{start.setText(time(p.optLong("start")));end.setText(time(p.optLong("end")));timelineHint.setText(p.length()==0?"Live":getContext().getString(R.string.live_progress));}
        timeline.setContentDescription(seekable?getContext().getString(R.string.live_seek_accessibility):getContext().getString(R.string.live_progress_accessibility));
        station.setImageBitmap(c==null?null:logoCache.get(c.id));station.setContentDescription(c==null?"":c.title);
        buttons.get(5).setContentDescription(paused?getContext().getString(R.string.live_play):getContext().getString(R.string.live_pause));buttons.get(5).icon.setImageDrawable(new Symbol(paused?"play":"pause"));
        enable(1,seekable&&live);enable(5,canPause);buttons.get(6).setVisibility(c!=null&&c.members().size()>1?VISIBLE:GONE);buttons.get(7).setVisibility(failed?VISIBLE:GONE);highlightFocus();
    }
    private String elapsed(long ms){long seconds=Math.max(0,ms/1000);return String.format(Locale.ROOT,"%d:%02d",seconds/60,seconds%60);}
    private void enable(int index,boolean enabled){Action a=buttons.get(index);a.setEnabled(enabled);a.setFocusable(enabled);a.setAlpha(enabled?1:.28f);if(!enabled&&focused==index&&mode==Mode.CONTROLS)focus(0);}
    private void renderChannels(int direction){long now=clock.getAsLong();for(int r=0;r<rows.size();r++){ChannelRow row=rows.get(r);int offset=r-3,index=selected+offset;if(index<0||index>=channelRows.size()){row.setVisibility(INVISIBLE);continue;}row.setVisibility(VISIBLE);PlayerChannelList.Row entry=channelRows.get(index);LiveTvData.Channel c=entry.channels.get(0);JSONObject p=guide.now(c.id,now),next=guide.next(c.id,now);row.bind(entry,p,next,offset==0);int y=offset<0?490+offset*118:offset==0?490:666+(offset-1)*118;FrameLayout.LayoutParams place=(FrameLayout.LayoutParams)row.getLayoutParams();if(place.topMargin!=y-24){place.topMargin=y-24;row.setLayoutParams(place);}if(direction!=0){row.animate().cancel();row.setTranslationY(0);if(animations){row.setTranslationY(direction*28);row.animate().translationY(0).setDuration(180).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();}}}}
    private void renderInfo(){LiveTvData.Channel c=infoReturn==Mode.CHANNELS?selected():playing();JSONObject p=guide.now(c==null?"":c.id,clock.getAsLong());infoTitle.setText(title(c,p));infoSubtitle.setText(join(p.optString("subtitle"),p.optString("episode")));if(infoSubtitle.getText().length()==0)infoSubtitle.setText(c==null?getContext().getString(R.string.live_tv):c.title);String date=p.optLong("start")>0?new SimpleDateFormat("EEE d MMM · HH:mm",AppLanguage.locale(getContext())).format(new Date(p.optLong("start"))):"";infoMeta.setText(join(c==null?"":c.title,date,time(p.optLong("end"))));infoBody.setText(p.optString("summary").isEmpty()?getContext().getString(R.string.live_no_description):p.optString("summary"));infoTags.setText(join(p.optString("rating"),p.optString("category")));infoStation.setImageBitmap(c==null?null:logoCache.get(c.id));infoStation.setContentDescription(c==null?"":c.title);}
    private void notifyBrowse(){listener.browse(selectedChannel());}
    private void browse(int delta){if(channelRows.isEmpty())return;int before=selected;selected=Math.max(0,Math.min(channelRows.size()-1,selected+delta));if(before!=selected){renderChannels(delta);rows.get(3).requestFocus();rows.get(3).sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_SELECTED);notifyBrowse();}}
    private void selectChannel(){PlayerChannelList.Row row=selectedRow();if(row!=null&&row.bundle){openBundle=row.key;rebuildRows(row.channels.get(0).id);render();notifyBrowse();return;}LiveTvData.Channel c=selected();if(c==null)return;if(c.drm){setMessage(getContext().getString(R.string.live_drm_unavailable),true);return;}if(!c.id.equals(playingId))listener.tune(c.id);else showControls();}
    private void action(String label,String symbol,int x,Runnable callback){int index=buttons.size();Action a=new Action(label,symbol,callback,index);buttons.add(a);place(controls,a,x,972,96,76);}
    private void focus(int index){timelineFocused=false;focused=index;buttons.get(index).requestFocus();highlightFocus();timeline.selected=false;timeline.invalidate();}
    private void highlightFocus(){if(message.isEmpty()&&mode==Mode.CONTROLS)status.setText(timelineFocused?getContext().getString(R.string.live_seek):buttons.get(focused).getContentDescription());for(int i=0;i<buttons.size();i++){Action a=buttons.get(i);boolean selected=mode==Mode.CONTROLS&&!timelineFocused&&i==focused;a.setSelected(selected);a.icon.setAlpha(selected?1f:.66f);a.icon.setScaleX(selected?1.14f:1);a.icon.setScaleY(selected?1.14f:1);a.setBackground(selected?round(0x22ffffff,38,0,0):null);}}
    private void moveFocus(int delta){for(int index=focused+delta;index>=0&&index<buttons.size();index+=delta){if(buttons.get(index).isEnabled()&&buttons.get(index).getVisibility()==VISIBLE){focus(index);return;}}}

    boolean handleKey(KeyEvent e){int k=e.getKeyCode();boolean key=k==KeyEvent.KEYCODE_DPAD_UP||k==KeyEvent.KEYCODE_DPAD_DOWN||k==KeyEvent.KEYCODE_DPAD_LEFT||k==KeyEvent.KEYCODE_DPAD_RIGHT||k==KeyEvent.KEYCODE_DPAD_CENTER||k==KeyEvent.KEYCODE_ENTER||k==KeyEvent.KEYCODE_BACK||k==KeyEvent.KEYCODE_INFO||k==KeyEvent.KEYCODE_MENU||k==KeyEvent.KEYCODE_GUIDE;
        if(!key)return false;if(e.getAction()==KeyEvent.ACTION_UP)return pressed.remove(k);if(e.getAction()!=KeyEvent.ACTION_DOWN)return false;pressed.add(k);listener.interacted();boolean enter=k==KeyEvent.KEYCODE_DPAD_CENTER||k==KeyEvent.KEYCODE_ENTER;if(enter&&e.getRepeatCount()>0)return true;
        if(k==KeyEvent.KEYCODE_BACK){if(mode==Mode.HIDDEN)listener.exit();else if(mode==Mode.INFO){show(infoReturn);if(infoReturn==Mode.CONTROLS)focus(0);}else if(mode==Mode.CHANNELS&&!openBundle.isEmpty())closeBundle();else hide();return true;}
        if(k==KeyEvent.KEYCODE_GUIDE){showChannels();return true;}if(k==KeyEvent.KEYCODE_INFO){if(mode==Mode.CHANNELS&&selectedRow()!=null&&selectedRow().bundle)selectChannel();else showInfo(mode==Mode.CHANNELS);return true;}
        if(mode==Mode.HIDDEN){if(k==KeyEvent.KEYCODE_DPAD_UP||k==KeyEvent.KEYCODE_DPAD_DOWN)showChannels();else showControls();return true;}
        if(mode==Mode.INFO){if(k==KeyEvent.KEYCODE_DPAD_DOWN)infoScroll.smoothScrollBy(0,76);if(k==KeyEvent.KEYCODE_DPAD_UP)infoScroll.smoothScrollBy(0,-76);return true;}
        if(mode==Mode.CHANNELS){if(k==KeyEvent.KEYCODE_DPAD_UP)browse(-1);else if(k==KeyEvent.KEYCODE_DPAD_DOWN)browse(1);else if(k==(rtl?KeyEvent.KEYCODE_DPAD_LEFT:KeyEvent.KEYCODE_DPAD_RIGHT)){if(selectedRow()!=null&&selectedRow().bundle)selectChannel();else showInfo(true);}else if(k==(rtl?KeyEvent.KEYCODE_DPAD_RIGHT:KeyEvent.KEYCODE_DPAD_LEFT)){if(!openBundle.isEmpty())closeBundle();else showControls();}else if(enter)selectChannel();return true;}
        if(k==KeyEvent.KEYCODE_DPAD_UP){if(seekable&&!timelineFocused){timelineFocused=true;timeline.selected=true;timeline.invalidate();timeline.requestFocus();highlightFocus();}else showChannels();}
        else if(k==KeyEvent.KEYCODE_DPAD_DOWN){if(timelineFocused)focus(focused);else showChannels();}
        else if(k==KeyEvent.KEYCODE_DPAD_LEFT||k==KeyEvent.KEYCODE_DPAD_RIGHT){int delta=k==KeyEvent.KEYCODE_DPAD_RIGHT?1:-1;if(timelineFocused&&seekable)listener.seek(delta*10000L);else moveFocus(rtl?-delta:delta);}
        else if(enter){if(timelineFocused)focus(focused);else if(buttons.get(focused).isEnabled())buttons.get(focused).performClick();}
        return true;
    }
    @Override protected void onDetachedFromWindow(){animate().cancel();for(ChannelRow r:rows)r.animate().cancel();logoCache.evictAll();pressed.clear();super.onDetachedFromWindow();}

    private final class Action extends FrameLayout {
        final ImageView icon;
        Action(String label,String symbol,Runnable callback,int index){super(LivePlayerOverlay.this.getContext());setFocusable(true);setFocusableInTouchMode(true);setClickable(true);setContentDescription(label);icon=new ImageView(getContext());icon.setImageDrawable(new Symbol(symbol));icon.setAlpha(.66f);place(this,icon,28,18,40,40);setClipChildren(false);setOnClickListener(v->{listener.interacted();callback.run();});setOnFocusChangeListener((v,on)->{if(on){focused=index;timelineFocused=false;}highlightFocus();});}
    }
    private final class ChannelRow extends FrameLayout {
        final ImageView logo;final TextView name,next,fallback;final ImageView up,down;final Progress progress;final FrameLayout art;LiveTvData.Channel channel;
        ChannelRow(Context context,int offset){super(context);art=new FrameLayout(context);place(this,art,80,26,184,126);logo=new ImageView(context);logo.setScaleType(ImageView.ScaleType.FIT_CENTER);place(art,logo,20,20,144,86);fallback=label(25,true,WHITE);fallback.setGravity(Gravity.CENTER);place(art,fallback,10,18,164,90);name=label(36,true,MUTED);place(this,name,292,22,790,58);progress=new Progress(context);place(this,progress,292,98,480,6);next=label(22,false,MUTED);place(this,next,292,116,790,34);up=new ImageView(context);up.setImageDrawable(new Symbol("up"));up.setAlpha(.6f);up.setContentDescription(getContext().getString(R.string.live_previous_channel));place(this,up,157,-10,28,28);down=new ImageView(context);down.setImageDrawable(new Symbol("down"));down.setAlpha(.6f);down.setContentDescription(getContext().getString(R.string.live_next_channel));place(this,down,157,164,28,28);setClipChildren(false);setFocusable(offset==0);setFocusableInTouchMode(offset==0);setClickable(offset==0);setOnClickListener(v->selectChannel());for(int i=0;i<getChildCount();i++){FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)getChildAt(i).getLayoutParams();p.topMargin+=24;getChildAt(i).setLayoutParams(p);}}
        void bind(PlayerChannelList.Row entry,JSONObject p,JSONObject following,boolean active){LiveTvData.Channel c=entry.channels.get(0);channel=c;boolean hasLogo=!entry.bundle&&logoCache.get(c.id)!=null;logo.setImageBitmap(entry.bundle?null:logoCache.get(c.id));fallback.setText(entry.bundle?entry.title:c.title);fallback.setVisibility(hasLogo?GONE:VISIBLE);art.setScaleX(active?1:.65f);art.setScaleY(active?1:.65f);art.setBackground(active?round(0x66000000,26,4,WHITE):null);name.setText(entry.bundle?entry.title:title(c,p));name.setTextSize(TypedValue.COMPLEX_UNIT_PX,active?44:28);name.setTextColor(active?WHITE:MUTED);name.setTranslationY(active?12:24);progress.value=LivePlayerGuide.progress(p,clock.getAsLong());progress.invalidate();progress.setVisibility(active&&!entry.bundle&&p.length()>0?VISIBLE:INVISIBLE);next.setVisibility(active?VISIBLE:INVISIBLE);next.setText(entry.bundle?entry.channels.size()+getContext().getString(R.string.live_bundle_hint):c.drm?getContext().getString(R.string.live_protected_channel):following.length()>0?join(time(following.optLong("start")),following.optString("title")):p.length()==0?getContext().getString(R.string.live_no_programme):join(c.displayNumber(),c.title));up.setVisibility(active&&selected>0?VISIBLE:INVISIBLE);down.setVisibility(active&&selected<channelRows.size()-1?VISIBLE:INVISIBLE);setContentDescription(entry.bundle?entry.title+", "+entry.channels.size()+getContext().getString(R.string.live_bundle_accessibility):join(c.displayNumber(),c.title,p.optString("title"),active?getContext().getString(R.string.live_watch_hint):""));}
    }
    private static final class Progress extends View {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);float value;boolean interactive,selected;
        Progress(Context c){super(c);}
        @Override protected void onDraw(Canvas canvas){float h=Math.min(12,getHeight()),y=(getHeight()-h)/2f;paint.setColor(0xff56565e);canvas.drawRoundRect(0,y,getWidth(),y+h,h/2,h/2,paint);paint.setColor(MINT);canvas.drawRoundRect(0,y,getWidth()*value,y+h,h/2,h/2,paint);if(interactive){float x=Math.max(18,Math.min(getWidth()-18,getWidth()*value));if(selected){paint.setColor(0x66ffffff);canvas.drawCircle(x,getHeight()/2f,19,paint);}paint.setColor(WHITE);canvas.drawCircle(x,getHeight()/2f,selected?12:8,paint);}}
    }
    private static final class Symbol extends Drawable {
        private final String type;private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        Symbol(String type){this.type=type;}
        @Override public void draw(Canvas c){c.save();c.translate(getBounds().left,getBounds().top);c.scale(getBounds().width()/48f,getBounds().height()/48f);p.setColor(WHITE);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(3);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
            switch(type){case "up":c.drawLine(9,31,24,16,p);c.drawLine(24,16,39,31,p);break;case "down":c.drawLine(9,17,24,32,p);c.drawLine(24,32,39,17,p);break;case "info":c.drawCircle(24,24,21,p);c.drawLine(24,22,24,34,p);c.drawCircle(24,14,1,p);break;
                case "streams":c.drawLine(5,10,43,10,p);c.drawLine(5,24,43,24,p);c.drawLine(5,38,43,38,p);p.setStyle(Paint.Style.FILL);c.drawCircle(16,10,5,p);c.drawCircle(32,24,5,p);c.drawCircle(22,38,5,p);break;
                case "pause":p.setStyle(Paint.Style.FILL);c.drawRoundRect(12,8,19,40,2,2,p);c.drawRoundRect(29,8,36,40,2,2,p);break;
                case "play":p.setStyle(Paint.Style.FILL);Path play=new Path();play.moveTo(15,7);play.lineTo(39,24);play.lineTo(15,41);play.close();c.drawPath(play,p);break;
                case "live":case "retry":c.drawArc(4,4,44,44,35,300,false,p);c.drawLine(37,4,40,15,p);c.drawLine(40,15,29,15,p);p.setStyle(Paint.Style.FILL);p.setTextSize(type.equals("live")?11:20);p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextAlign(Paint.Align.CENTER);c.drawText(type.equals("live")?"LIVE":"↻",24,29,p);break;
                case "subtitles":c.drawRoundRect(3,7,45,41,5,5,p);c.drawLine(10,20,16,20,p);c.drawLine(23,20,38,20,p);c.drawLine(10,29,27,29,p);c.drawLine(34,29,38,29,p);break;
                case "audio":Path speaker=new Path();speaker.moveTo(5,18);speaker.lineTo(13,18);speaker.lineTo(23,9);speaker.lineTo(23,39);speaker.lineTo(13,30);speaker.lineTo(5,30);speaker.close();c.drawPath(speaker,p);c.drawArc(22,12,36,36,-60,120,false,p);c.drawArc(20,5,46,43,-60,120,false,p);break;
                case "channels":for(int y=8;y<=40;y+=16){c.drawCircle(6,y,1,p);c.drawLine(15,y,42,y,p);}break;
                default:c.drawLine(37,24,9,24,p);c.drawLine(9,24,21,12,p);c.drawLine(9,24,21,36,p);
            }c.restore();}
        @Override public void setAlpha(int a){p.setAlpha(a);}@Override public void setColorFilter(ColorFilter f){p.setColorFilter(f);}@Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
}
