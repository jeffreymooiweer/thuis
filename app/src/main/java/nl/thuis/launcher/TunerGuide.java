package nl.thuis.launcher;

import android.content.ContentResolver;
import android.database.Cursor;
import android.database.sqlite.SQLiteException;
import android.media.tv.TvContract;
import android.net.Uri;
import org.json.*;
import java.util.*;

/** Reads broadcast listings shared by the TV. Never changes provider data or access rules. */
final class TunerGuide {
    interface Query {Cursor get(Uri uri,String[] columns);}
    private final Query query;
    private static final String TITLE=TvContract.Programs.COLUMN_TITLE;
    private static final String START=TvContract.Programs.COLUMN_START_TIME_UTC_MILLIS;
    private static final String END=TvContract.Programs.COLUMN_END_TIME_UTC_MILLIS;
    private static final String[] CORE={TITLE,START,END};
    private static final String[] DETAILS={TITLE,START,END,
        TvContract.Programs.COLUMN_SHORT_DESCRIPTION,TvContract.Programs.COLUMN_LONG_DESCRIPTION,
        TvContract.Programs.COLUMN_POSTER_ART_URI,TvContract.Programs.COLUMN_CANONICAL_GENRE,
        TvContract.Programs.COLUMN_EPISODE_TITLE,TvContract.Programs.COLUMN_EPISODE_DISPLAY_NUMBER};
    static final String EMPTY="Geen programma-informatie";
    static final String DENIED="The TV allows channel playback but restricts access to its programme guide. Open the TV's own guide to check the broadcast listings.";
    static final String FAILED="The TV's programme guide could not be read. Try refreshing the guide or open the TV's own guide.";
    static final String PARTIAL="Some tuner programmes could not be read. The available programme information is shown.";
    static final class Result {
        final JSONArray programs=new JSONArray();int denied,failed,read,compatible; boolean incomplete; String linkWarning="",cableWarning="";
        String status(){
            if(programs.length()>0)return denied+failed>0||incomplete?"partial":"available";
            if(denied>0||DENIED.equals(cableWarning))return "restricted";
            return failed>0||FAILED.equals(cableWarning)?"error":"empty";
        }
        String warning(){if(!linkWarning.isEmpty())return linkWarning;switch(status()){case"restricted":return DENIED;case"error":return FAILED;case"partial":return PARTIAL;case"empty":return cableWarning.isEmpty()?EMPTY:cableWarning;default:return "";}}
    }
    TunerGuide(ContentResolver resolver){this((uri,columns)->resolver.query(uri,columns,null,null,null));}
    TunerGuide(Query query){this.query=query;}
    Result read(List<LiveTvData.Channel> channels,long from,long to,int maximum){
        Result result=new Result();if(to<=from)return result;
        Set<String> seen=new HashSet<>();
        for(LiveTvData.Channel channel:channels.subList(0,Math.min(48,channels.size()))){
            if(result.programs.length()>=maximum)break;
            try{
                long id=Long.parseLong(channel.tvg);
                Uri window=TvContract.buildProgramsUriForChannel(id,from,to);
                JSONArray rows;String[] projection=DETAILS;
                try{rows=rows(window,DETAILS,channel.id,from,to,maximum-result.programs.length());}
                catch(IllegalArgumentException|SQLiteException e){
                    // Optional columns differ between OEM provider versions. Retain the standard core.
                    projection=CORE;rows=rows(window,projection,channel.id,from,to,maximum-result.programs.length());result.compatible++;
                }
                if(rows.length()==0){
                    // Some TV providers do not implement the time-window URI correctly. Read only
                    // this channel through the same public API and filter its bounded cursor here.
                    rows=rows(TvContract.buildProgramsUriForChannel(id),projection,channel.id,from,to,maximum-result.programs.length());result.compatible++;
                }
                for(int i=0;i<rows.length();i++){JSONObject p=rows.getJSONObject(i);if(seen.add(p.getString("id")))result.programs.put(p);}
                result.read++;
            }catch(SecurityException e){result.denied++;}
            catch(RuntimeException|JSONException e){result.failed++;}
            catch(Exception e){result.failed++;}
        }
        return result;
    }
    private JSONArray rows(Uri uri,String[] columns,String channel,long from,long to,int maximum)throws Exception {
        JSONArray out=new JSONArray();
        try(Cursor cursor=query.get(uri,columns)){
            if(cursor==null)throw new IllegalStateException("No tuner cursor");
            int title=cursor.getColumnIndexOrThrow(TITLE),start=cursor.getColumnIndexOrThrow(START),end=cursor.getColumnIndexOrThrow(END);
            int scanned=0;
            while(scanned++<1024&&out.length()<maximum&&cursor.moveToNext()){
                try{
                    long a=cursor.getLong(start),b=cursor.getLong(end);
                    String name=cursor.getString(title);
                    if(name==null||name.trim().isEmpty()||b<=a||b<=from||a>=to)continue;
                    String summary=value(cursor,TvContract.Programs.COLUMN_LONG_DESCRIPTION);
                    if(summary.isEmpty())summary=value(cursor,TvContract.Programs.COLUMN_SHORT_DESCRIPTION);
                    out.put(LiveTvData.program(channel,name,summary,a,b)
                        .put("art",value(cursor,TvContract.Programs.COLUMN_POSTER_ART_URI))
                        .put("category",value(cursor,TvContract.Programs.COLUMN_CANONICAL_GENRE))
                        .put("subtitle",value(cursor,TvContract.Programs.COLUMN_EPISODE_TITLE))
                        .put("episode",value(cursor,TvContract.Programs.COLUMN_EPISODE_DISPLAY_NUMBER)));
                }catch(NumberFormatException|JSONException ignored){/* One malformed programme must not discard its neighbours. */}
            }
        }
        return out;
    }
    private static String value(Cursor c,String column){int index=c.getColumnIndex(column);return index<0||c.isNull(index)?"":c.getString(index);}
}
