package nl.thuis.launcher;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import java.util.List;
import java.util.function.IntConsumer;

/** A remote-friendly Thuis sheet; no platform spinner, radio list or display-mode change. */
final class LiveChoiceDialog extends Dialog {
    private View initial;
    private final float scale;
    private final int height;
    LiveChoiceDialog(Context context,String title,List<String> labels,int checked,IntConsumer choose){
        super(context);requestWindowFeature(Window.FEATURE_NO_TITLE);
        scale=context.getResources().getDisplayMetrics().widthPixels/1920f;
        height=Math.min(px(850),px(220+labels.size()*80));
        LinearLayout panel=new LinearLayout(context);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(px(42),px(36),px(42),px(26));panel.setBackground(shape(0xff202125,20));
        TextView heading=text(context,title,36);heading.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));heading.setPadding(0,0,0,px(24));panel.addView(heading);
        ScrollView scroll=new ScrollView(context);scroll.setFillViewport(false);LinearLayout options=new LinearLayout(context);options.setOrientation(LinearLayout.VERTICAL);scroll.addView(options);panel.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        for(int i=0;i<labels.size();i++){
            final int index=i;TextView item=text(context,(i==checked?"✓  ":"     ")+labels.get(i),29);item.setTag("live-choice-"+i);item.setContentDescription(labels.get(i)+(i==checked?", "+context.getString(R.string.live_selected):""));item.setSelected(i==checked);item.setMinHeight(px(78));item.setGravity(Gravity.CENTER_VERTICAL);item.setPadding(px(18),px(16),px(18),px(16));focus(item);item.setOnClickListener(v->{dismiss();choose.accept(index);});options.addView(item,new LinearLayout.LayoutParams(-1,-2));if(i==checked)initial=item;
        }
        TextView back=text(context,context.getString(R.string.live_back),28);back.setTag("live-choice-back");back.setMinHeight(px(74));back.setGravity(Gravity.CENTER_VERTICAL);back.setPadding(px(18),px(12),px(18),0);focus(back);back.setOnClickListener(v->dismiss());panel.addView(back);if(initial==null)initial=options.getChildCount()>0?options.getChildAt(0):back;
        setContentView(panel);setCanceledOnTouchOutside(true);
    }
    private int px(float value){return Math.round(value*scale);}
    private GradientDrawable shape(int color,int radius){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(px(radius));return g;}
    private TextView text(Context c,String value,float size){TextView v=new TextView(c);v.setText(value);v.setTextColor(0xffc5c6cb);v.setTextSize(TypedValue.COMPLEX_UNIT_PX,size*scale);v.setFontFeatureSettings("kern");return v;}
    private void focus(TextView v){v.setFocusable(true);v.setFocusableInTouchMode(true);v.setClickable(true);v.setOnFocusChangeListener((view,on)->{v.setTextColor(on?Color.WHITE:0xffc5c6cb);v.setShadowLayer(on?px(10):0,0,0,0x66ffffff);v.setBackground(on?shape(0x14ffffff,8):null);});}
    @Override protected void onStart(){super.onStart();Window w=getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.setDimAmount(.62f);w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);w.setLayout(px(760),height);w.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);WindowManager.LayoutParams p=w.getAttributes();p.x=px(50);w.setAttributes(p);w.getDecorView().setSystemUiVisibility(5894);}initial.requestFocus();}
}
