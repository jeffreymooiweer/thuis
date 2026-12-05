package nl.thuis.launcher;

import android.content.Context;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;

/** Maps application-authored failures, never EPG, names or credential-bearing exception details. */
final class LiveTvMessages {
    private static JSONObject dutch;
    private LiveTvMessages() {}
    static synchronized String error(Context context,String message) {
        if(dutch==null) {
            try(InputStream in=context.getAssets().open("live-messages-nl.json");ByteArrayOutputStream out=new ByteArrayOutputStream()) {
                byte[] buffer=new byte[4096];int count;
                while((count=in.read(buffer))!=-1)out.write(buffer,0,count);
                dutch=new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
            }catch(Exception ignored){dutch=new JSONObject();}
        }
        String translated=message==null?"":dutch.optString(message);
        return translated.isEmpty()?context.getString(R.string.live_source_unreachable):AppLanguage.text(context,translated);
    }
}
