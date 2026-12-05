package nl.thuis.launcher;

import android.content.Context;
import org.json.JSONObject;
import java.io.*;

/** Unknown provider/OS exceptions may contain credentials. Never render or persist them. */
final class RecordingMessages {
    private static JSONObject known;
    static synchronized String safe(Context context,String text){
        if(text==null||text.isEmpty())return "";
        if(known==null)try(InputStream in=context.getAssets().open("recording-messages.json");ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1)out.write(b,0,n);known=new JSONObject(out.toString("UTF-8"));}catch(Exception e){known=new JSONObject();}
        return known.has(text)?text:"Recording failed. Check the source and recording folder.";
    }
}
