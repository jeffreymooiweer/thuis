package nl.thuis.launcher;

import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.LongSupplier;

/** Small persistent result cache. Failed requests never become durable negative matches. */
final class ProgrammeMetadataCache {
    private final File directory;private final LongSupplier clock;
    ProgrammeMetadataCache(File directory){this(directory,System::currentTimeMillis);}
    ProgrammeMetadataCache(File directory,LongSupplier clock){this.directory=directory;this.clock=clock;}
    synchronized JSONObject get(String key){try{
        File file=new File(directory,LiveTvDiskCache.hash(key)+".json");if(!file.isFile()||file.length()>65536)return null;
        JSONObject entry=new JSONObject(new String(Files.readAllBytes(file.toPath()),StandardCharsets.UTF_8));long age=clock.getAsLong()-entry.getLong("saved");JSONObject value=entry.getJSONObject("value");
        long ttl=value.optString("art").isEmpty()?3600000L:7L*86400000;if(age<0||age>30L*86400000)return null;
        value.put("cacheFresh",age<ttl);return value;
    }catch(Exception ignored){return null;}}
    synchronized void put(String key,JSONObject value){if(!value.optBoolean("lookupComplete"))return;File temp=null;try{
        directory.mkdirs();byte[] bytes=new JSONObject().put("saved",clock.getAsLong()).put("value",value).toString().getBytes(StandardCharsets.UTF_8);if(bytes.length>65536)return;
        temp=File.createTempFile("metadata-",".tmp",directory);Files.write(temp.toPath(),bytes);Path target=new File(directory,LiveTvDiskCache.hash(key)+".json").toPath();
        try{Files.move(temp.toPath(),target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}catch(AtomicMoveNotSupportedException e){Files.move(temp.toPath(),target,StandardCopyOption.REPLACE_EXISTING);}
        File[] files=directory.listFiles((d,n)->n.endsWith(".json"));if(files==null)return;Arrays.sort(files,Comparator.comparingLong(File::lastModified));long total=0;for(File f:files)total+=f.length();for(int i=0;i<files.length&&(files.length-i>256||total>4L*1024*1024);i++){long size=files[i].length();if(files[i].delete())total-=size;}
    }catch(Exception ignored){}finally{if(temp!=null)temp.delete();}}
}
