package nl.thuis.launcher;

import android.content.Context;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.util.AtomicFile;
import org.json.*;
import java.io.*;
import java.util.*;

/** Durable schedules and user-selected storage; never stores stream URLs or passwords. */
final class RecordingStore {
    private final Context context; private final AtomicFile file; private JSONArray rows;
    RecordingStore(Context c){context=c.getApplicationContext();file=new AtomicFile(new File(c.getFilesDir(),"recordings-v1.json"));try{rows=new JSONArray(new String(file.readFully(),"UTF-8"));}catch(FileNotFoundException e){rows=new JSONArray();}catch(Exception e){throw new IllegalStateException("The recording list could not be read. Existing files have been kept.",e);}}
    synchronized JSONArray list()throws Exception{return new JSONArray(rows.toString());}
    synchronized JSONObject find(String id)throws Exception{for(int i=0;i<rows.length();i++)if(rows.getJSONObject(i).optString("id").equals(id))return new JSONObject(rows.getJSONObject(i).toString());throw new IOException("This recording is no longer available.");}
    synchronized void progress(String id,long bytes)throws Exception{JSONObject current=find(id);current.put("bytes",bytes);put(current);}
    long savedBytes(JSONObject row){try{String value=row.optString("uri");if(value.startsWith("file:"))return new File(Uri.parse(value).getPath()).length();if(!value.isEmpty()&&!row.optBoolean("tuner"))try(android.database.Cursor c=context.getContentResolver().query(Uri.parse(value),new String[]{android.provider.OpenableColumns.SIZE},null,null,null)){if(c!=null&&c.moveToFirst()&&!c.isNull(0))return c.getLong(0);}}catch(Exception ignored){}return row.optLong("bytes");}
    synchronized void put(JSONObject row)throws Exception{
        JSONArray next=new JSONArray(rows.toString());boolean found=false;for(int i=0;i<next.length();i++)if(next.getJSONObject(i).getString("id").equals(row.getString("id"))){next.put(i,new JSONObject(row.toString()));found=true;break;}if(!found){if(next.length()>=300)throw new IOException("The recording list is full. Remove an old entry first.");next.put(row);}
        FileOutputStream out=null;try{out=file.startWrite();out.write(next.toString().getBytes("UTF-8"));file.finishWrite(out);rows=next;}catch(Exception e){if(out!=null)file.failWrite(out);throw e;}
    }
    synchronized void remove(String id)throws Exception{
        JSONObject row=find(id);if(Arrays.asList("scheduled","recording").contains(row.optString("status")))throw new IOException("Stop or cancel this recording first.");
        String value=row.optString("uri");if(!value.isEmpty()){Uri uri=Uri.parse(value);if("file".equals(uri.getScheme())){File target=new File(uri.getPath()),root=new File(context.getFilesDir(),"recordings");if(!target.getCanonicalPath().startsWith(root.getCanonicalPath()+File.separator))throw new IOException("The recording location is invalid.");if(target.exists()&&!target.delete())throw new IOException("The recording file could not be deleted. Reconnect the drive.");}else if(!row.optBoolean("tuner")){try{if(!DocumentsContract.deleteDocument(context.getContentResolver(),uri))throw new IOException("The recording file could not be deleted. Reconnect the drive.");}catch(FileNotFoundException ignored){}}else throw new IOException("Manage tuner recordings in the TV's own recording app.");}
        JSONArray next=new JSONArray();for(int i=0;i<rows.length();i++)if(!id.equals(rows.getJSONObject(i).optString("id")))next.put(rows.getJSONObject(i));FileOutputStream out=null;try{out=file.startWrite();out.write(next.toString().getBytes("UTF-8"));file.finishWrite(out);rows=next;}catch(Exception e){if(out!=null)file.failWrite(out);throw e;}
    }
    android.content.SharedPreferences preferences(){return context.getSharedPreferences("recordings",0);}
    String location(){return preferences().getString("storage","");}
    void chooseInternal(){preferences().edit().putString("storage","internal").commit();}
    void chooseTree(Uri uri,int flags)throws Exception{
        if(uri==null||!"content".equals(uri.getScheme())||!DocumentsContract.isTreeUri(uri))throw new IOException("Choose a recording folder.");
        int access=flags&(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION|android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        if((access&android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)==0)throw new IOException("The folder is not writable.");
        context.getContentResolver().takePersistableUriPermission(uri,access);preferences().edit().putString("storage",uri.toString()).commit();
    }
    static String filename(JSONObject row){String title=row.optString("title","Recording").replaceAll("[^\\p{L}\\p{N} ._-]","_").trim();if(title.length()>70)title=title.substring(0,70);return title+"-"+row.optString("id")+".ts";}
    Uri create(JSONObject row)throws Exception{
        String location=row.optString("storage");if(location.equals("internal")){File dir=new File(context.getFilesDir(),"recordings");if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("The recording folder is not writable.");if(dir.getUsableSpace()<256L*1024*1024)throw new IOException("There is not enough space to record.");File target=new File(dir,filename(row));if(!target.createNewFile())throw new IOException("This recording file already exists.");return Uri.fromFile(target);}
        if(location.isEmpty())throw new IOException("Choose a recording folder in Settings first.");
        Uri tree=Uri.parse(location),root=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));Uri target=DocumentsContract.createDocument(context.getContentResolver(),root,"video/mp2t",filename(row));if(target==null)throw new IOException("The recording folder is unavailable. Reconnect the drive.");return target;
    }
    OutputStream open(Uri uri)throws Exception{if("file".equals(uri.getScheme()))return new FileOutputStream(uri.getPath());OutputStream out=context.getContentResolver().openOutputStream(uri,"w");if(out==null)throw new IOException("The recording folder is not writable.");return out;}
    boolean space(Uri uri){return !"file".equals(uri.getScheme())||new File(uri.getPath()).getParentFile().getUsableSpace()>128L*1024*1024;}
}
