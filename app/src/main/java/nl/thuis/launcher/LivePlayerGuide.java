package nl.thuis.launcher;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.*;

/** A small, clock-driven guide index. Programme progress is never a DVR seek position. */
final class LivePlayerGuide {
    private final Map<String, List<JSONObject>> channels = new HashMap<>();

    LivePlayerGuide(JSONArray programs) {
        if (programs == null) return;
        for (int i = 0; i < Math.min(programs.length(), LiveTvData.MAX_PROGRAMS); i++) {
            JSONObject p = programs.optJSONObject(i);
            if (p == null || p.optLong("end") <= p.optLong("start")) continue;
            channels.computeIfAbsent(p.optString("channel"), key -> new ArrayList<>()).add(p);
        }
        for (List<JSONObject> rows : channels.values()) rows.sort(Comparator.comparingLong(p -> p.optLong("start")));
    }

    JSONObject now(String channel, long time) {
        JSONObject found = new JSONObject();
        for (JSONObject p : channels.getOrDefault(channel, Collections.emptyList())) {
            if (p.optLong("start") > time) break;
            if (p.optLong("end") > time) found = p;
        }
        return found;
    }

    JSONObject next(String channel, long time) {
        long after = Math.max(time, now(channel, time).optLong("end"));
        for (JSONObject p : channels.getOrDefault(channel, Collections.emptyList())) {
            if (p.optLong("start") >= after && p.optLong("start") > time) return p;
        }
        return new JSONObject();
    }

    /** A snapshot taken on opening playback, never a timer that ends a running event. */
    static ArrayList<String> skipIds(JSONArray values) {
        ArrayList<String> out=new ArrayList<>();if(values!=null)for(int i=0;i<Math.min(4000,values.length());i++){String id=values.optString(i);if(id.matches("[a-f0-9]{32}"))out.add(id);}return out;
    }
    static List<LiveTvData.Channel> zapScope(List<LiveTvData.Channel> channels,Collection<String> skipped,String current) {
        if(skipped==null||skipped.isEmpty())return channels;Set<String> ids=new HashSet<>(skipped);List<LiveTvData.Channel> out=new ArrayList<>();
        for(LiveTvData.Channel c:channels)if(c.matches(current)||!ids.contains(c.id))out.add(c);return out;
    }

    static float progress(JSONObject p, long time) {
        long start = p.optLong("start"), end = p.optLong("end");
        return end <= start ? 0 : Math.max(0, Math.min(1, (float)(time - start) / (end - start)));
    }
}
