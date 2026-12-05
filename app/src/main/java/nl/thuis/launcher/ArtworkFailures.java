package nl.thuis.launcher;

import java.util.LinkedHashMap;
import java.util.Map;

/** Avoid requesting absent title logos again on every slide or detail visit. */
final class ArtworkFailures {
    private final Map<String,Long> retryAfter=new LinkedHashMap<String,Long>(64,.75f,true){
        @Override protected boolean removeEldestEntry(Map.Entry<String,Long> entry){return size()>128;}
    };
    synchronized boolean blocked(String id,long now){Long until=retryAfter.get(id);if(until==null)return false;if(until<=now){retryAfter.remove(id);return false;}return true;}
    synchronized void missing(String id,long now){retryAfter.put(id,now+300000);}
    synchronized void clear(){retryAfter.clear();}
}
