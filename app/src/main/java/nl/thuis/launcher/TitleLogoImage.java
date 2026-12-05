package nl.thuis.launcher;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.ByteArrayOutputStream;

/** Keep transparent title artwork sharp without decoding an unbounded bitmap. */
final class TitleLogoImage {
    static byte[] prepare(byte[] bytes,int maxWidth){
        Bitmap bitmap=null,scaled=null;
        try{
            BitmapFactory.Options options=new BitmapFactory.Options();options.inJustDecodeBounds=true;
            BitmapFactory.decodeByteArray(bytes,0,bytes.length,options);
            int sample=ImagePolicy.logoSample(options.outWidth,options.outHeight,maxWidth);if(sample==0)return null;
            options.inJustDecodeBounds=false;options.inSampleSize=sample;options.inPreferredConfig=Bitmap.Config.ARGB_8888;
            bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.length,options);if(bitmap==null)return null;
            double ratio=Math.min(1,Math.min((double)maxWidth/bitmap.getWidth(),(double)(maxWidth/2)/bitmap.getHeight()));
            scaled=ratio<1?Bitmap.createScaledBitmap(bitmap,Math.max(1,(int)Math.round(bitmap.getWidth()*ratio)),Math.max(1,(int)Math.round(bitmap.getHeight()*ratio)),true):bitmap;
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            return scaled.compress(Bitmap.CompressFormat.PNG,100,out)?out.toByteArray():null;
        }catch(RuntimeException e){return null;}
        finally{if(scaled!=null&&scaled!=bitmap)scaled.recycle();if(bitmap!=null)bitmap.recycle();}
    }
}
