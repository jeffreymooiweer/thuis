package nl.thuis.launcher;

import android.graphics.Bitmap;
import android.os.*;
import android.view.*;
import java.io.ByteArrayOutputStream;
import java.util.concurrent.Executor;
import java.util.function.*;

/** Copy only an already-playing, unprotected surface. Generation checks discard channel changes. */
final class LiveFrameCapture {
    interface Copier {void copy(SurfaceView source,Bitmap destination,IntConsumer complete,Handler handler);}
    private final Handler handler=new Handler(Looper.getMainLooper());private final Executor io;private final Copier copier;
    private int generation;
    LiveFrameCapture(Executor io){this(io,(source,destination,complete,handler)->PixelCopy.request(source.getHolder().getSurface(),destination,complete::accept,handler));}
    LiveFrameCapture(Executor io,Copier copier){this.io=io;this.copier=copier;}
    void start(SurfaceView surface,float aspect,BooleanSupplier current,Consumer<byte[]> saved){cancel();int ticket=generation;
        int height=Math.round(640/Math.max(1.3f,Math.min(2.4f,Float.isFinite(aspect)&&aspect>0?aspect:16f/9f)));
        attempt(surface,height,ticket,current,saved,0);
    }
    // Keep PixelCopy completion callbacks alive: a cancelled copy still owns a bitmap to recycle.
    void cancel(){generation++;}
    private void attempt(SurfaceView surface,int height,int ticket,BooleanSupplier current,Consumer<byte[]> saved,int attempt){handler.postDelayed(()->{
        if(ticket!=generation||!current.getAsBoolean())return;
        Bitmap bitmap=Bitmap.createBitmap(640,height,Bitmap.Config.ARGB_8888);
        try{copier.copy(surface,bitmap,result->{
            if(ticket!=generation||!current.getAsBoolean()){bitmap.recycle();return;}
            if(result!=PixelCopy.SUCCESS){bitmap.recycle();if(attempt<2&&(result==PixelCopy.ERROR_SOURCE_NO_DATA||result==PixelCopy.ERROR_TIMEOUT))attempt(surface,height,ticket,current,saved,attempt+1);return;}
            try{io.execute(()->{byte[] data=null;try{if(useful(bitmap)){ByteArrayOutputStream out=new ByteArrayOutputStream();if(bitmap.compress(Bitmap.CompressFormat.JPEG,85,out))data=out.toByteArray();}}finally{bitmap.recycle();}
                byte[] jpeg=data;handler.post(()->{if(ticket!=generation||!current.getAsBoolean())return;if(jpeg!=null)saved.accept(jpeg);else if(attempt<2)attempt(surface,height,ticket,current,saved,attempt+1);});
            });}catch(RuntimeException e){bitmap.recycle();}
        },handler);}catch(IllegalArgumentException|IllegalStateException e){bitmap.recycle();}
    },attempt==0?700:1000);}
    static boolean useful(Bitmap image){int min=255,max=0,bright=0,total=0;for(int y=2;y<image.getHeight();y+=12)for(int x=2;x<image.getWidth();x+=12){int c=image.getPixel(x,y),l=(((c>>16)&255)*54+((c>>8)&255)*183+(c&255)*19)>>8;min=Math.min(min,l);max=Math.max(max,l);if(l>18)bright++;total++;}return max-min>12&&bright>total/30;}
}
