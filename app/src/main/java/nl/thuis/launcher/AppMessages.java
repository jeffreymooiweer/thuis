package nl.thuis.launcher;

import android.content.Context;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Only known application failures may reach the UI; network exception details stay private. */
final class AppMessages {
    private static JSONObject messages;
    private static final Set<String> translated=new HashSet<>();
    private AppMessages() {}
    static synchronized String text(Context context,String value,String fallback) {
        if(messages==null) {
            try(InputStream in=context.getAssets().open("app-messages-nl.json");ByteArrayOutputStream out=new ByteArrayOutputStream()) {
                byte[] buffer=new byte[4096];int size;
                while((size=in.read(buffer))!=-1)out.write(buffer,0,size);
                messages=new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
                Iterator<String> keys=messages.keys();while(keys.hasNext())translated.add(messages.getString(keys.next()));
            }catch(Exception ignored){messages=new JSONObject();}
        }
        if(value==null||value.isEmpty())return AppLanguage.text(context,fallback);
        String known=messages.optString(value);if(!known.isEmpty())return AppLanguage.text(context,known);
        if(translated.contains(value))return AppLanguage.message(context,value);
        if(value.matches("De (aanvraagdienst|catalogus) gaf HTTP-fout [1-5][0-9]{2}"))return AppLanguage.message(context,value+". Probeer het opnieuw.");
        return AppLanguage.text(context,fallback);
    }
}
