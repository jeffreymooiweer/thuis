package nl.thuis.launcher;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.*;

/** Bounded, batched detail lookups; failures never hide the already loaded library. */
final class PlexMetadata {
    interface Fetch { JSONObject get(List<String> keys) throws Exception; }
    private static final class Entry {
        final JSONObject value; final long expires;
        Entry(JSONObject value,long expires) { this.value=value;this.expires=expires; }
    }
    private final Map<String,Entry> cache=new LinkedHashMap<String,Entry>(96,.75f,true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String,PlexMetadata.Entry> e) { return size()>128; }
    };
    void clear() { cache.clear(); }
    private static String key(JSONObject m,String field) {
        String key=m.optString(field,"");return key.matches("[0-9]{1,20}")?key:"";
    }
    private static boolean missing(JSONObject m) { return PlexData.first(m,"summary","parentSummary","grandparentSummary").isEmpty(); }
    private JSONObject cached(String key) { Entry entry=cache.get(key);return entry==null?null:entry.value; }
    private void fetch(Set<String> keys,Fetch source,long now) {
        List<String> pending=new ArrayList<>();
        for(String key:keys) { Entry e=cache.get(key);if(!key.isEmpty()&&(e==null||e.expires<=now))pending.add(key); }
        // Each phase is limited to 48 distinct keys, in batches of 24.
        for(int start=0;start<Math.min(48,pending.size());start+=24) {
            List<String> batch=pending.subList(start,Math.min(start+24,Math.min(48,pending.size())));
            try {
                JSONObject response=source.get(new ArrayList<>(batch));
                JSONObject mc=response.optJSONObject("MediaContainer");
                if(mc==null)continue;
                for(String key:batch)cache.put(key,new Entry(null,now+300000));
                JSONArray rows=mc.optJSONArray("Metadata");if(rows==null)continue;
                for(int i=0;i<rows.length();i++) {
                    JSONObject m=rows.optJSONObject(i);if(m==null)continue;String key=key(m,"ratingKey");
                    if(batch.contains(key))cache.put(key,new Entry(m,now+3600000));
                }
            }catch(Exception ignored) { /* Retry on the next refresh; existing summaries survive. */ }
        }
    }
    boolean enrich(JSONObject recent,JSONObject continuing,Fetch source,long now) throws Exception {
        List<JSONObject> missing=new ArrayList<>();Set<String> own=new LinkedHashSet<>();
        for(JSONObject response:new JSONObject[]{recent,continuing}) {
            JSONObject mc=response.optJSONObject("MediaContainer");JSONArray rows=mc==null?null:mc.optJSONArray("Metadata");
            if(rows==null)continue;
            for(int i=0;i<Math.min(rows.length(),24);i++) {
                JSONObject m=rows.optJSONObject(i);
                if(m==null||key(m,"ratingKey").isEmpty()||!Arrays.asList("movie","show","season","episode").contains(m.optString("type"))||!missing(m))continue;
                missing.add(m);own.add(key(m,"ratingKey"));
            }
        }
        fetch(own,source,now);
        Set<String> parents=new LinkedHashSet<>();
        for(JSONObject m:missing) {
            JSONObject detail=cached(key(m,"ratingKey"));
            if(detail!=null&&!missing(detail))continue;
            for(String field:new String[]{"grandparentRatingKey","parentRatingKey"}) {
                String parent=key(m,field);if(parent.isEmpty()&&detail!=null)parent=key(detail,field);
                if(!parent.isEmpty())parents.add(parent);
            }
        }
        fetch(parents,source,now);
        boolean changed=false;
        for(JSONObject m:missing) {
            JSONObject detail=cached(key(m,"ratingKey"));
            List<JSONObject> candidates=new ArrayList<>();if(detail!=null)candidates.add(detail);
            for(String field:new String[]{"grandparentRatingKey","parentRatingKey"}) {
                String parent=key(m,field);if(parent.isEmpty()&&detail!=null)parent=key(detail,field);
                JSONObject p=cached(parent);if(p!=null)candidates.add(p);
            }
            for(JSONObject candidate:candidates) {
                String summary=PlexData.first(candidate,"summary","parentSummary","grandparentSummary");
                if(summary.isEmpty())continue;
                m.put("summary",summary);
                JSONArray genres=m.optJSONArray("Genre");
                if((genres==null||genres.length()==0)&&candidate.optJSONArray("Genre")!=null)m.put("Genre",candidate.getJSONArray("Genre"));
                changed=true;break;
            }
        }
        return changed;
    }
}
