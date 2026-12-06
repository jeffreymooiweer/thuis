package nl.thuis.launcher;

import android.content.SharedPreferences;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/** A tuner always owns playback and programme IDs. A linked XMLTV feed can fill schedule gaps. */
final class TunerGuideLinks {
    interface Feed {
        XmlTvStations stations() throws Exception;
        JSONArray programmes(List<LiveTvData.Channel> stations) throws Exception;
    }
    private final SharedPreferences preferences;
    TunerGuideLinks(SharedPreferences preferences) { this.preferences = preferences; }
    synchronized JSONObject settings(String tuner) throws Exception {
        return new JSONObject(preferences.getString(tuner,"{}"));
    }
    private void save(String tuner, JSONObject settings) throws Exception {
        if (!preferences.edit().putString(tuner,settings.toString()).commit()) throw new IOException("Could not save the connection.");
    }
    synchronized void select(String tuner, String source) throws Exception {
        if (!source.equals(settings(tuner).optString("source"))) save(tuner,new JSONObject().put("source",source));
    }
    synchronized void map(String tuner, String source, LiveTvData.Channel channel, String station) throws Exception {
        JSONObject settings = settings(tuner);
        if (!source.equals(settings.optString("source")) || source.isEmpty()) throw new IOException("This source changed. Reopen its settings.");
        JSONObject entries = settings.optJSONObject("stations");
        if (entries == null) entries = new JSONObject();
        if (station.isEmpty()) entries.remove(channel.tunerStationKey);
        else entries.put(channel.tunerStationKey,station);
        save(tuner,settings.put("stations",entries));
    }
    static String station(JSONObject settings, LiveTvData.Channel channel, XmlTvStations index) {
        JSONObject entries = settings.optJSONObject("stations");
        if (entries != null && entries.has(channel.tunerStationKey)) {
            String pinned = entries.optString(channel.tunerStationKey);
            return index.contains(pinned) ? pinned : "";
        }
        return channel.uniqueTunerName ? index.match(channel.title) : "";
    }
    private static boolean overlaps(JSONObject p, long from, long to) {
        return p.optLong("end") > from && p.optLong("start") < to;
    }
    static boolean conflicts(List<JSONObject> schedule, long start, long end) {
        for (JSONObject entry : schedule) if (overlaps(entry,start,end)) return true;
        return false;
    }
    static boolean covers(List<JSONObject> schedule, long from, long to) {
        schedule.sort((a,b) -> Long.compare(a.optLong("start"),b.optLong("start")));
        long cursor = from;
        for (JSONObject p : schedule) {
            if (p.optLong("start") > cursor) break;
            cursor = Math.max(cursor,p.optLong("end"));
        }
        return cursor >= to;
    }
    static int supplement(JSONArray broadcast, List<LiveTvData.Channel> visible, long from, long to,
                          int maximum, JSONObject settings, Feed feed, String sourceName) throws Exception {
        Map<String,List<JSONObject>> schedules = new HashMap<>();
        for (LiveTvData.Channel channel : visible) schedules.put(channel.id,new ArrayList<>());
        for (int i=0; i<broadcast.length(); i++) {
            JSONObject row=broadcast.getJSONObject(i);
            List<JSONObject> schedule=schedules.get(row.optString("channel"));
            if (schedule!=null) schedule.add(row);
        }
        XmlTvStations index=null;
        Map<String,List<LiveTvData.Channel>> targets=new HashMap<>();
        List<LiveTvData.Channel> wanted=new ArrayList<>();
        for (LiveTvData.Channel channel : visible) {
            if (broadcast.length()>=maximum || covers(schedules.get(channel.id),from,to)) continue;
            if (index==null) index=feed.stations();
            String station=station(settings,channel,index);
            if (station.isEmpty()) continue;
            LiveTvData.Channel xml=new LiveTvData.Channel("xmltv",station,station,"","",station,"",false);
            if (!targets.containsKey(xml.id)) { wanted.add(xml); targets.put(xml.id,new ArrayList<>()); }
            targets.get(xml.id).add(channel);
        }
        if (wanted.isEmpty()) return 0;
        JSONArray rows=feed.programmes(wanted);
        int added=0;
        for (int i=0; i<rows.length() && broadcast.length()<maximum; i++) {
            JSONObject row=rows.getJSONObject(i);
            long start=row.optLong("start"), end=row.optLong("end");
            List<LiveTvData.Channel> matched=targets.get(row.optString("channel"));
            if (matched==null || end<=start || !overlaps(row,from,to) || row.optString("title").trim().isEmpty()) continue;
            for (LiveTvData.Channel channel : matched) {
                List<JSONObject> schedule=schedules.get(channel.id);
                if (conflicts(schedule,start,end)) continue;
                JSONObject mapped=new JSONObject(row.toString()).put("channel",channel.id)
                    .put("id",LiveTvData.hash(channel.id+":"+start)).put("guideSource",sourceName);
                broadcast.put(mapped); schedule.add(mapped); added++;
                if (broadcast.length()>=maximum) break;
            }
        }
        return added;
    }
}
