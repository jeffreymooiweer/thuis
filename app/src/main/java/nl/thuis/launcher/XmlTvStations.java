package nl.thuis.launcher;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** Station identities belong to one XMLTV feed. Region, language and time-shift suffixes matter. */
final class XmlTvStations {
    private static final int LIMIT = 16000;
    private static final Pattern SPACES = Pattern.compile("[\\s\\p{Zs}]+");
    private static final Pattern QUALITY = Pattern.compile(" (?:sd|hd|fhd|uhd|4k)$");
    private final Map<String,String> labels = new LinkedHashMap<>();
    private final Map<String,String> uniqueNames = new LinkedHashMap<>();
    boolean truncated;

    static String name(String value) {
        return SPACES.matcher(value.toLowerCase(Locale.ROOT)).replaceAll(" ").trim();
    }

    static String matchName(String value) { return QUALITY.matcher(name(value)).replaceFirst(""); }
    void add(String id, String label) {
        if (id == null || id.trim().isEmpty() || id.length() > 240) return;
        if (!labels.containsKey(id) && labels.size() >= LIMIT) { truncated = true; return; }
        if (label.isEmpty()) label = id;
        if (!labels.containsKey(id)) labels.put(id, label);
        String key = matchName(label);
        if (!uniqueNames.containsKey(key) && uniqueNames.size() >= LIMIT*2) { truncated=true; return; }
        String previous = uniqueNames.get(key);
        uniqueNames.put(key, previous == null || previous.equals(id) ? id : "");
    }

    String match(String channelName) {
        return truncated ? "" : uniqueNames.getOrDefault(matchName(channelName), "");
    }
    boolean contains(String id) { return labels.containsKey(id); }
    JSONObject search(String query, int offset) throws Exception {
        String term = name(query);
        JSONArray stations = new JSONArray();
        int found = 0;
        for (Map.Entry<String,String> entry : labels.entrySet()) {
            if (!term.isEmpty() && !name(entry.getValue()).contains(term) && !name(entry.getKey()).contains(term)) continue;
            if (found++ < offset) continue;
            if (stations.length() == 32) return new JSONObject().put("stations",stations).put("next",offset+32);
            stations.put(new JSONObject().put("id",entry.getKey()).put("name",entry.getValue()));
        }
        return new JSONObject().put("stations",stations).put("next",-1);
    }
}
