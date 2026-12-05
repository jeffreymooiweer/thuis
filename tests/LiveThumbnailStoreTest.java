package nl.thuis.launcher;

import org.json.*;
import java.nio.file.*;
import java.util.*;

public final class LiveThumbnailStoreTest {
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("live-thumbnails-");long[] clock={10000};LiveThumbnailStore store=new LiveThumbnailStore(dir.toFile(),()->clock[0]);byte[] jpeg={(byte)255,(byte)216,(byte)255,(byte)224,1,2,3,4,5,6,7,8};
        JSONObject p=new JSONObject().put("id","programme").put("source","now").put("sourceId","source-a").put("channelId","channel-a").put("start",9000).put("end",11000);
        try{
            String url=store.put(p,jpeg);check(url.startsWith("https://thuis.local/live-thumbnail/"),"Valid frame stored locally");String id=url.substring(url.lastIndexOf('/')+1);
            check(Arrays.equals(jpeg,store.image(id)),"Image reads back without its expiry header");check(new LiveThumbnailStore(dir.toFile(),()->clock[0]).url(p).equals(url),"Frame survives process restart");
            check(store.url(new JSONObject(p.toString()).put("sourceId","source-b")).isEmpty(),"Source isolation");check(store.url(new JSONObject(p.toString()).put("channelId","channel-b")).isEmpty(),"Channel isolation");
            check(store.url(new JSONObject(p.toString()).put("start",9500)).isEmpty(),"Changed programme schedule is a new frame identity");check(store.put(new JSONObject(p.toString()).put("source","today"),jpeg).isEmpty(),"No live frame on a future highlight");
            check(store.put(new JSONObject(p.toString()).put("start",10001),jpeg).isEmpty(),"Cannot capture before scheduled start");check(store.put(p,new byte[400001]).isEmpty(),"Frame size bound");check(store.put(p,new byte[]{0,0,0,0}).isEmpty(),"Only image bytes accepted");check(store.image("../test")==null,"No path traversal");
            clock[0]=11000;check(store.url(p).isEmpty()&&store.image(id)==null,"Frame expires exactly at programme end");check(store.put(p,jpeg).isEmpty(),"Delayed callback cannot restore expired frame");
            clock[0]=10000;for(int i=0;i<50;i++)store.put(new JSONObject(p.toString()).put("channelId","channel-"+i),jpeg);
            try(java.util.stream.Stream<Path> files=Files.list(dir)){check(files.count()<=40,"Cache is bounded across channels");}
            Files.write(dir.resolve(id+".jpg"),new byte[]{0,1,2});check(store.image(id)==null&&!Files.exists(dir.resolve(id+".jpg")),"Corrupt entry discarded");
        }finally{try(java.util.stream.Stream<Path> files=Files.walk(dir)){files.sorted(Comparator.reverseOrder()).forEach(f->{try{Files.delete(f);}catch(Exception ignored){}});}}
        System.out.println("15 live thumbnail cache checks passed");
    }
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
}
