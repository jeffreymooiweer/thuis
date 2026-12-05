package nl.thuis.launcher;

import android.app.PendingIntent;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Build;
import org.json.JSONObject;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** The owner's APK Installer session workflow, integrated with Home's store UI.
 * Every APKM part goes into one atomic Android session. Signatures are never modified. */
final class StoreInstaller {
    static final String ACTION="nl.thuis.launcher.STORE_INSTALL_RESULT";
    private static StoreInstaller instance;
    private final Context context;private final SharedPreferences prefs;
    private final ExecutorService work=Executors.newSingleThreadExecutor();
    private final List<Consumer<JSONObject>> listeners=new CopyOnWriteArrayList<>();
    private volatile boolean preparing;
    static synchronized StoreInstaller get(Context context){if(instance==null)instance=new StoreInstaller(context.getApplicationContext());return instance;}
    StoreInstaller(Context context){this.context=context;this.prefs=context.getSharedPreferences("store-installer",Context.MODE_PRIVATE);}
    void listen(Consumer<JSONObject> listener){listeners.add(listener);}
    void unlisten(Consumer<JSONObject> listener){listeners.remove(listener);}
    JSONObject snapshot(){return ApkMirrorStore.json("status",prefs.getString("status","idle"),"error",prefs.getString("error",""),"package",prefs.getString("package",""),"session",prefs.getInt("session",-1),"percent",prefs.getInt("percent",-1));}
    void recover(){
        String status=prefs.getString("status","idle");int id=prefs.getInt("session",-1);
        if(!preparing&&(status.equals("installing")||status.equals("confirm"))&&(id<0||context.getPackageManager().getPackageInstaller().getSessionInfo(id)==null)){
            prefs.edit().putInt("session",-1).remove("nonce").commit();update("error","installInterrupted",-1);
        }
    }
    boolean busy(){String status=prefs.getString("status","idle");return preparing||status.equals("installing")||status.equals("confirm");}
    synchronized void clearResult(){if(!busy())prefs.edit().clear().commit();}
    private void update(String status,String error,int percent){prefs.edit().putString("status",status).putString("error",error).putInt("percent",percent).commit();JSONObject value=snapshot();for(Consumer<JSONObject> l:listeners)l.accept(value);}
    synchronized boolean install(File source,JSONObject spec){
        if(busy())return false;preparing=true;
        prefs.edit().clear().putString("package",spec.optString("package")).commit();update("installing","",0);
        work.execute(()->stage(source,spec));return true;
    }
    private void stage(File source,JSONObject spec){
        PackageInstaller installer=context.getPackageManager().getPackageInstaller();int id=-1;boolean committed=false;
        File staging=new File(context.getCacheDir(),"store-staging/"+UUID.randomUUID());
        try{
            String expected=spec.optString("package");
            String folder=context.getPackageName().equals(expected) && source!=null && new File(context.getCacheDir(),"launcher-updates").getCanonicalFile().equals(source.getCanonicalFile().getParentFile()) ? "launcher-updates" : "store-downloads";
            File root=new File(context.getCacheDir(),folder).getCanonicalFile();
            if(source==null||!source.isFile()||!root.equals(source.getCanonicalFile().getParentFile()))throw new ApkArchive.Failure("archive");
            if(!expected.matches("[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+"))throw new ApkArchive.Failure("archive");
            List<File> parts=spec.optBoolean("bundle")?ApkArchive.unpack(source,staging,root.getUsableSpace(),()->Thread.currentThread().isInterrupted()):Collections.singletonList(source);
            PackageInfo info=context.getPackageManager().getPackageArchiveInfo(parts.get(0).getAbsolutePath(),0);
            if(info==null||info.applicationInfo==null||!expected.equals(info.packageName)||info.applicationInfo.minSdkVersion>Build.VERSION.SDK_INT)throw new ApkArchive.Failure("incompatible");
            long version=Build.VERSION.SDK_INT>=28?info.getLongVersionCode():info.versionCode;long size=0;for(File part:parts)size+=part.length();
            if(root.getUsableSpace()<size+16L*1024*1024)throw new ApkArchive.Failure("space");
            PackageInstaller.SessionParams params=new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            params.setAppPackageName(expected);params.setSize(size);params.setInstallReason(PackageManager.INSTALL_REASON_USER);
            if(Build.VERSION.SDK_INT>=31)params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
            id=installer.createSession(params);String nonce=UUID.randomUUID().toString();
            prefs.edit().putInt("session",id).putString("nonce",nonce).putLong("version",version).commit();
            try(PackageInstaller.Session session=installer.openSession(id)){
                long written=0,last=0;
                for(int i=0;i<parts.size();i++){
                    File part=parts.get(i);String name=i==0?"base.apk":String.format(Locale.ROOT,"split-%03d.apk",i);
                    try(InputStream in=new FileInputStream(part);OutputStream out=session.openWrite(name,0,part.length())){
                        byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1){out.write(b,0,n);written+=n;long now=System.currentTimeMillis();if(now-last>400){update("installing","",(int)(100*written/Math.max(1,size)));last=now;}}session.fsync(out);
                    }
                }
                Intent result=new Intent(context,StoreInstallReceiver.class).setAction(ACTION).setData(callbackUri(id,nonce));
                int flags=PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=31?PendingIntent.FLAG_MUTABLE:0);
                PendingIntent callback=PendingIntent.getBroadcast(context,id,result,flags);
                session.commit(callback.getIntentSender());committed=true;
            }
        }catch(Exception e){update("error",e instanceof ApkArchive.Failure?((ApkArchive.Failure)e).code:"installer",-1);}
        finally{if(!committed&&id>=0)try{installer.abandonSession(id);}catch(Exception ignored){}ApkArchive.clean(staging);preparing=false;}
    }
    private void abandon(int id){try{context.getPackageManager().getPackageInstaller().abandonSession(id);}catch(Exception ignored){}prefs.edit().putInt("session",-1).remove("nonce").commit();}
    static Uri callbackUri(int id,String nonce){return Uri.parse("home-install://session/"+id+"/"+nonce);}
    void result(Intent result){
        int session=prefs.getInt("session",-1);String nonce=prefs.getString("nonce","");
        if(!ACTION.equals(result.getAction())||session<0||nonce.isEmpty()||!callbackUri(session,nonce).equals(result.getData())||result.getIntExtra(PackageInstaller.EXTRA_SESSION_ID,-1)!=session)return;
        int status=result.getIntExtra(PackageInstaller.EXTRA_STATUS,PackageInstaller.STATUS_FAILURE);
        if(status==PackageInstaller.STATUS_PENDING_USER_ACTION){
            Intent confirm=result.getParcelableExtra(Intent.EXTRA_INTENT);if(confirm==null){abandon(session);update("error","installer",-1);return;}
            update("confirm","",100);
            try{context.startActivity(new Intent(confirm).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));}catch(Exception e){abandon(session);update("error","installer",-1);}
        }else{
            String phase=status==PackageInstaller.STATUS_SUCCESS?"installed":status==PackageInstaller.STATUS_FAILURE_ABORTED?"cancelled":"error";
            String error=status==PackageInstaller.STATUS_FAILURE_STORAGE?"space":status==PackageInstaller.STATUS_FAILURE_INCOMPATIBLE?"incompatible":status==PackageInstaller.STATUS_FAILURE_INVALID?"archive":status==PackageInstaller.STATUS_FAILURE_CONFLICT?"conflict":status==PackageInstaller.STATUS_FAILURE_BLOCKED?"installBlocked":status==PackageInstaller.STATUS_FAILURE_TIMEOUT?"installTimeout":status==PackageInstaller.STATUS_SUCCESS||status==PackageInstaller.STATUS_FAILURE_ABORTED?"":"installer";
            prefs.edit().putInt("session",-1).remove("nonce").commit();update(phase,error,100);
        }
    }
}
