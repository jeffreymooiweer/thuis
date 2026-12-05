package nl.thuis.launcher;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;

/** Process-wide stream leases, shared by preview, player and recorder. No URLs leave native code. */
final class LiveConnections {
    private static final Map<String, Set<String>> ACTIVE = new HashMap<>();
    private static final Map<String, Lease> BACKGROUND = new HashMap<>();
    private static int foregroundRequests;
    static String account(LiveTvClient.Playback p) {
        if (p.source == null) return "tuner:" + p.inputId;
        LiveTvClient.Source s = p.source;
        // Two source entries for one subscription must not multiply its allowance.
        return LiveTvData.hash(s.type + ":" + s.config.optString("url") + ":" + s.config.optString("user"));
    }
    /** Reserve priority before checking a provider. A recorder cannot race a new thumbnail job. */
    static Foreground foreground() throws IOException {
        List<Lease> jobs; synchronized(LiveConnections.class){foregroundRequests++;jobs=new ArrayList<>(BACKGROUND.values());}
        Foreground reservation=new Foreground();
        try{for(Lease job:jobs){job.cancel.run();if(!job.released.await(2500,TimeUnit.MILLISECONDS))throw new IOException("The background preview is still closing. Try again.");}return reservation;}
        catch(InterruptedException e){Thread.currentThread().interrupt();reservation.close();throw new IOException("Stream request interrupted.");}
        catch(Exception e){reservation.close();if(e instanceof IOException)throw (IOException)e;throw new IOException("Could not stop the background preview.");}
    }
    static Lease acquire(String account, int limit, int reported) throws IOException {
        try(Foreground ignored=foreground()){synchronized(LiveConnections.class){return claim(account,limit,reported);}}
    }
    private static Lease claim(String account,int limit,int reported)throws IOException {
        Set<String> owners = ACTIVE.getOrDefault(account, new HashSet<>());
        if (Math.max(owners.size(), Math.max(0, reported)) >= Math.max(1, limit))
            throw new IOException("All stream connections are in use. Stop watching or try again later.");
        String token = UUID.randomUUID().toString(); owners.add(token);ACTIVE.put(account,owners);
        return new Lease(account, token);
    }
    /** Missing or nonzero remote counts must never be interpreted as an idle subscription. */
    static synchronized Lease background(String account,int reported,Runnable cancel)throws IOException {
        if(reported!=0||foregroundRequests>0||!ACTIVE.isEmpty())return null;
        Lease lease=claim(account,1,0);lease.cancel=cancel;BACKGROUND.put(account,lease);return lease;
    }
    static synchronized boolean idle(){return foregroundRequests==0&&ACTIVE.isEmpty();}
    static synchronized int used(String account) { return ACTIVE.getOrDefault(account, Collections.emptySet()).size(); }
    static final class Foreground implements AutoCloseable {private boolean closed;public void close(){synchronized(LiveConnections.class){if(!closed){closed=true;foregroundRequests--;}}}}
    static final class Lease implements AutoCloseable {
        final String account, token; boolean closed;
        Runnable cancel;final CountDownLatch released=new CountDownLatch(1);
        Lease(String a, String t) { account=a;token=t; }
        public void close() { synchronized(LiveConnections.class) { if(closed)return;closed=true;Set<String> set=ACTIVE.get(account);if(set!=null){set.remove(token);if(set.isEmpty())ACTIVE.remove(account);}if(BACKGROUND.get(account)==this)BACKGROUND.remove(account);released.countDown(); } }
    }
}
