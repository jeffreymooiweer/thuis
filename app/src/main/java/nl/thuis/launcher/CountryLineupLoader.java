package nl.thuis.launcher;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;

/** Bounded metadata-only category fetches, independent of the account's playback slots. */
final class CountryLineupLoader {
    interface Fetcher { List<LiveTvData.Channel> load(String category) throws Exception; }
    static final int MAX_CHANNELS=20000,MAX_CATEGORIES=128;
    private static final ThreadPoolExecutor IO=new ThreadPoolExecutor(3,3,30,TimeUnit.SECONDS,new ArrayBlockingQueue<>(256),r->{Thread t=new Thread(r,"thuis-lineup");t.setDaemon(true);return t;});
    private static final class Page {final List<LiveTvData.Channel> channels;final long at=System.currentTimeMillis();Page(List<LiveTvData.Channel> c){channels=c;}}
    private final LinkedHashMap<String,Page> cache=new LinkedHashMap<>(16,.75f,true);
    static final class Result {final List<LiveTvData.Channel> channels;final int failed;Result(List<LiveTvData.Channel> c,int f){channels=c;failed=f;}String warning(){return failed==0?"":failed+" categories could not be loaded. Refresh to try again; the available channels are shown.";}}
    synchronized void clear(){cache.clear();}
    synchronized Result load(List<String> ids,boolean force,Fetcher fetcher) throws Exception {return load(ids,force,fetcher,45000);}
    synchronized Result load(List<String> ids,boolean force,Fetcher fetcher,long timeoutMs) throws Exception {
        if(ids.isEmpty())throw new IOException("Choose an available country or category.");
        if(ids.size()>MAX_CATEGORIES)throw new IOException("This country has more than 128 categories. Choose fewer categories in source settings.");
        Map<String,Future<List<LiveTvData.Channel>>> jobs=new LinkedHashMap<>();Map<String,List<LiveTvData.Channel>> pages=new LinkedHashMap<>();int failed=0;
        for(String id:ids){Page hit=cache.get(id);if(!force&&hit!=null&&System.currentTimeMillis()-hit.at<300000)pages.put(id,hit.channels);else try{jobs.put(id,IO.submit(()->fetcher.load(id)));}catch(RejectedExecutionException e){failed++;}}
        long deadline=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        try{for(Map.Entry<String,Future<List<LiveTvData.Channel>>> job:jobs.entrySet())try{List<LiveTvData.Channel> channels=job.getValue().get(Math.max(1,deadline-System.nanoTime()),TimeUnit.NANOSECONDS);pages.put(job.getKey(),channels);cache.put(job.getKey(),new Page(channels));}catch(InterruptedException e){Thread.currentThread().interrupt();throw e;}catch(Exception e){failed++;}}
        finally{for(Future<?> f:jobs.values())if(!f.isDone())f.cancel(true);IO.purge();trim();}
        if(pages.isEmpty())throw new IOException("This country's channels could not be loaded. Check the connection and try again.");
        List<LiveTvData.Channel> raw=new ArrayList<>();for(String id:ids)if(pages.containsKey(id)){raw.addAll(pages.get(id));if(raw.size()>MAX_CHANNELS)throw new IOException("This lineup exceeds 20,000 streams. Choose fewer categories in source settings.");}
        return new Result(ChannelLineups.deduplicate(raw),failed);
    }
    private void trim(){int count=0;for(Page p:cache.values())count+=p.channels.size();Iterator<Page> it=cache.values().iterator();while(it.hasNext()&&(count>MAX_CHANNELS||cache.size()>MAX_CATEGORIES)){count-=it.next().channels.size();it.remove();}}
}
