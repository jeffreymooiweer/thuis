package nl.thuis.launcher;

import org.json.JSONObject;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.LongSupplier;

/** Programme-scoped stills, never a recording or another connection to the TV provider. */
final class LiveThumbnailStore {
    private static final Object LOCK=new Object();
    private static final int MAGIC=0x54484d31,MAX_IMAGE=400000,MAX_FILES=40;
    private static final long MAX_BYTES=8L*1024*1024;
    private final File directory;private final LongSupplier clock;
    LiveThumbnailStore(File directory){this(directory,System::currentTimeMillis);}
    LiveThumbnailStore(File directory,LongSupplier clock){this.directory=directory;this.clock=clock;}
    private boolean current(JSONObject p){long now=clock.getAsLong(),start=p.optLong("start"),end=p.optLong("end");return "now".equals(p.optString("source"))&&!p.optString("sourceId").isEmpty()&&!p.optString("channelId").isEmpty()&&start>0&&start<=now&&end>now&&end-start<=86400000;}
    private String key(JSONObject p){return LiveTvData.hash(p.optString("sourceId")+"|"+p.optString("channelId")+"|"+p.optLong("start")+"|"+p.optLong("end"));}
    String url(JSONObject p){synchronized(LOCK){if(!current(p)||read(key(p))==null)return "";return "https://thuis.local/live-thumbnail/"+key(p);}}
    String put(JSONObject p,byte[] jpeg){synchronized(LOCK){
        if(!current(p)||jpeg==null||jpeg.length<4||jpeg.length>MAX_IMAGE||!"image/jpeg".equals(PlexData.imageMime(jpeg)))return "";
        File temp=null;try{if(!directory.isDirectory()&&!directory.mkdirs())return "";String id=key(p);temp=File.createTempFile("frame-",".tmp",directory);
            try(DataOutputStream out=new DataOutputStream(new FileOutputStream(temp))){out.writeInt(MAGIC);out.writeLong(p.getLong("end"));out.writeInt(jpeg.length);out.write(jpeg);}
            Files.move(temp.toPath(),new File(directory,id+".jpg").toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);prune();return "https://thuis.local/live-thumbnail/"+id;
        }catch(Exception e){return "";}finally{if(temp!=null)temp.delete();}
    }}
    byte[] image(String id){synchronized(LOCK){return read(id);}}
    private byte[] read(String id){if(!id.matches("[a-f0-9]{32}"))return null;File file=new File(directory,id+".jpg");try(DataInputStream in=new DataInputStream(new FileInputStream(file))){
        if(file.length()>MAX_IMAGE+16||in.readInt()!=MAGIC||in.readLong()<=clock.getAsLong())throw new IOException();int count=in.readInt();if(count<4||count>MAX_IMAGE||file.length()!=count+16)throw new IOException();byte[] bytes=new byte[count];in.readFully(bytes);if(!"image/jpeg".equals(PlexData.imageMime(bytes)))throw new IOException();return bytes;
    }catch(Exception e){file.delete();return null;}}
    private void prune(){File[] files=directory.listFiles((dir,name)->name.endsWith(".jpg"));if(files==null)return;List<File> kept=new ArrayList<>();long bytes=0;
        for(File file:files){if(read(file.getName().replace(".jpg",""))==null)continue;kept.add(file);bytes+=file.length();}kept.sort(Comparator.comparingLong(File::lastModified));int count=kept.size();for(File file:kept){if(count<=MAX_FILES&&bytes<=MAX_BYTES)break;bytes-=file.length();count--;file.delete();}
    }
}
