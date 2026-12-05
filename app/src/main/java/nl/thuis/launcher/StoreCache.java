package nl.thuis.launcher;

import org.json.JSONObject;
import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;

/** Bounded, on-device cache. Stale catalogue data is useful when the source is offline. */
final class StoreCache {
    static final long MAX_AGE=14L*24*60*60*1000, MAX_BYTES=32L*1024*1024;
    private final File root;
    StoreCache(File root){this.root=root;root.mkdirs();trim();}
    static String key(String value){try{byte[] digest=MessageDigest.getInstance("SHA-256").digest(value.getBytes("UTF-8"));StringBuilder out=new StringBuilder();for(byte b:digest)out.append(String.format(Locale.ROOT,"%02x",b&255));return out.toString();}catch(Exception e){throw new IllegalStateException(e);}}
    synchronized JSONObject get(String url){try{File f=new File(root,key(url)+".json");if(!f.isFile()||System.currentTimeMillis()-f.lastModified()>MAX_AGE)return null;return new JSONObject(new String(Files.readAllBytes(f.toPath()),"UTF-8"));}catch(Exception e){return null;}}
    synchronized void put(String url,JSONObject data){try{write(new File(root,key(url)+".json"),data.toString().getBytes("UTF-8"));trim();}catch(Exception ignored){}}
    synchronized byte[] image(String url){try{File f=new File(root,key(url)+".webp");if(!f.isFile()||System.currentTimeMillis()-f.lastModified()>MAX_AGE)return null;return Files.readAllBytes(f.toPath());}catch(Exception e){return null;}}
    synchronized void image(String url,byte[] bytes){try{write(new File(root,key(url)+".webp"),bytes);trim();}catch(Exception ignored){}}
    private void write(File target,byte[] bytes)throws Exception{File tmp=new File(root,target.getName()+".tmp");Files.write(tmp.toPath(),bytes);Files.move(tmp.toPath(),target.toPath(),StandardCopyOption.REPLACE_EXISTING);}
    synchronized void trim(){File[] files=root.listFiles();if(files==null)return;Arrays.sort(files,Comparator.comparingLong(File::lastModified));long size=0;for(File f:files)size+=f.length();long now=System.currentTimeMillis();for(File f:files)if(f.getName().endsWith(".tmp")||now-f.lastModified()>MAX_AGE||size>MAX_BYTES){long bytes=f.length();if(f.delete())size-=bytes;}}
}
