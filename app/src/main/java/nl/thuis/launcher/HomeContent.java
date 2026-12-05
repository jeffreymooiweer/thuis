package nl.thuis.launcher;

import java.text.Collator;
import java.util.*;
import org.json.*;

/**
 * The same single-layout preference model drives the native Home and the detailed management
 * screens.
 */
final class HomeContent {
  static final List<String> PROVIDERS = Arrays.asList("plex", "emby", "jellyfin");
  static final List<String> DEFAULT_ORDER =
      Arrays.asList(
          "com.plexapp.android",
          "com.netflix.ninja",
          "com.google.android.youtube.tv",
          "com.disney.disneyplus",
          "com.amazon.amazonvideo.livingroom",
          "com.videoland",
          "com.formulaone.production",
          "com.apple.atve.androidtv.appletv",
          "com.spotify.tv.android",
          "com.ziggo.tv");
  JSONObject config,
      display = new JSONObject(),
      recommendations = new JSONObject(),
      feed = new JSONObject();
  JSONArray apps = new JSONArray(), liveSources = new JSONArray();
  final Map<String, JSONObject> services = new LinkedHashMap<>();

  HomeContent(JSONObject config) {
    this.config = config;
  }

  static JSONObject obj(JSONObject parent, String key) {
    JSONObject value = parent.optJSONObject(key);
    return value == null ? new JSONObject() : value;
  }

  static JSONObject data(Object... pairs) {
    JSONObject out = new JSONObject();
    try {
      for (int i = 0; i < pairs.length; i += 2) out.put((String) pairs[i], pairs[i + 1]);
    } catch (JSONException e) {
      throw new IllegalArgumentException(e);
    }
    return out;
  }

  static List<JSONObject> items(JSONArray a) {
    List<JSONObject> list = new ArrayList<>();
    if (a != null)
      for (int i = 0; i < a.length(); i++) {
        JSONObject value = a.optJSONObject(i);
        if (value != null) list.add(value);
      }
    return list;
  }

  static List<String> strings(JSONArray a) {
    List<String> list = new ArrayList<>();
    if (a != null)
      for (int i = 0; i < a.length(); i++) if (a.opt(i) instanceof String) list.add(a.optString(i));
    return list;
  }

  static String first(JSONObject item, String... keys) {
    for (String k : keys) {
      String value = item.optString(k, "");
      if (!value.isEmpty() && !"null".equals(value)) return value;
    }
    return "";
  }

  static String tileId(String row, JSONObject item) {
    return "apps".equals(row) || "allApps".equals(row)
        ? item.optString("package")
        : item.optString("id");
  }

  static String provider(String id) {
    return "plex".equals(id)
        ? "Plex"
        : "emby".equals(id) ? "Emby" : "jellyfin".equals(id) ? "Jellyfin" : id;
  }

  JSONObject home() {
    return obj(config, "home");
  }

  JSONObject slider() {
    return obj(home(), "slider");
  }

  void event(String type, JSONObject value) {
    switch (type) {
      case "apps":
        apps = value.optJSONArray("apps");
        JSONObject saved = obj(value, "preferences").optJSONObject("config");
        if (saved != null) config = saved;
        break;
      case "config":
        config = value;
        break;
      case "display":
        display = value;
        break;
      case "library":
        services.put(
            "plex",
            data(
                "status",
                "connected",
                "name",
                value.optString("serverName"),
                "libraries",
                value.optJSONArray("libraries"),
                "recent",
                value.optJSONArray("recent"),
                "continuing",
                value.optJSONArray("continuing")));
        break;
      case "service":
        String id = value.optString("provider");
        JSONObject existing = services.get(id);
        if (existing == null) existing = new JSONObject();
        try {
          for (Iterator<String> it = value.keys(); it.hasNext(); ) {
            String k = it.next();
            existing.put(k, value.get(k));
          }
        } catch (JSONException ignored) {
        }
        services.put(id, existing);
        break;
      case "disconnected":
        services.remove("plex");
        break;
      case "recommendations":
        recommendations = value;
        break;
      case "liveTv":
        if (value.has("sources")) liveSources = value.optJSONArray("sources");
        break;
      case "homeTv":
        if (value.has("now")) feed = value;
        break;
    }
  }

  List<JSONObject> sortedApps(boolean all, Locale locale) {
    List<JSONObject> out = items(apps);
    List<String> order = strings(home().optJSONArray("apps"));
    if (order.isEmpty()) order = DEFAULT_ORDER;
    Map<String, Integer> rank = new HashMap<>();
    for (int i = 0; i < order.size(); i++) rank.put(order.get(i), i);
    Set<String> hidden = new HashSet<>(strings(home().optJSONArray("hiddenApps")));
    if (!all) out.removeIf(v -> hidden.contains(v.optString("package")));
    Collator collator = Collator.getInstance(locale);
    out.sort(
        Comparator.comparingInt((JSONObject v) -> rank.getOrDefault(v.optString("package"), 999))
            .thenComparing(v -> v.optString("name"), collator));
    return out;
  }

  List<JSONObject> libraries() {
    List<JSONObject> out = new ArrayList<>();
    for (String p : PROVIDERS) {
      JSONObject service = services.get(p);
      if (service == null || "disconnected".equals(service.optString("status"))) continue;
      List<String> selected = strings(obj(home(), "libraries").optJSONArray(p));
      for (JSONObject lib : items(service.optJSONArray("libraries")))
        if (selected.isEmpty() || selected.contains(lib.optString("id")))
          out.add(data("provider", p, "id", lib.optString("id"), "name", lib.optString("name")));
    }
    return out;
  }

  private List<JSONObject> media(String provider, String key) {
    List<JSONObject> out = new ArrayList<>();
    JSONObject s = services.get(provider);
    if (s == null || "disconnected".equals(s.optString("status"))) return out;
    List<String> libs = strings(obj(home(), "libraries").optJSONArray(provider));
    for (JSONObject raw : items(s.optJSONArray(key))) {
      if (!libs.isEmpty() && !libs.contains(raw.optString("libraryId"))) continue;
      try {
        JSONObject item = new JSONObject(raw.toString());
        if (!item.has("nativeId")) {
          item.put("nativeId", item.optString("id"));
          if (!item.optString("id").startsWith(provider + ":"))
            item.put("id", provider + ":" + item.optString("id"));
        }
        item.put("provider", provider)
            .put("source", key.equals("continuing") ? "continue" : "recent");
        out.add(item);
      } catch (JSONException ignored) {
      }
    }
    return out;
  }

  private static List<JSONObject> fair(List<List<JSONObject>> groups, int limit) {
    List<JSONObject> out = new ArrayList<>();
    Set<String> seen = new HashSet<>();
    int n = 0;
    for (List<JSONObject> group : groups) n = Math.max(n, group.size());
    for (int i = 0; i < n; i++)
      for (List<JSONObject> group : groups)
        if (i < group.size()) {
          JSONObject x = group.get(i);
          if (seen.add(x.optString("id"))) out.add(x);
          if (out.size() == limit) return out;
        }
    return out;
  }

  List<JSONObject> mediaRow(String key) {
    Set<String> order = new LinkedHashSet<>(strings(slider().optJSONArray("sources")));
    order.addAll(PROVIDERS);
    List<List<JSONObject>> groups = new ArrayList<>();
    for (String p : order) groups.add(media(p, key));
    return fair(groups, 24);
  }

  List<JSONObject> hero() {
    if (!slider().optBoolean("enabled")) return Collections.emptyList();
    List<List<JSONObject>> groups = new ArrayList<>();
    for (String p : strings(slider().optJSONArray("sources"))) {
      List<JSONObject> recent = media(p, "recent"), resume = media(p, "continuing");
      String mode = slider().optString("mode", "mix");
      List<JSONObject> list;
      if (mode.equals("continue")) list = resume;
      else if (mode.equals("recent")) list = recent;
      else {
        Set<String> seen = new HashSet<>();
        for (JSONObject x : resume) seen.add(x.optString("id"));
        recent.removeIf(x -> seen.contains(x.optString("id")));
        list = fair(Arrays.asList(recent, resume), Integer.MAX_VALUE);
      }
      List<JSONObject> art = new ArrayList<>(list);
      art.removeIf(x -> first(x, "art", "thumb").isEmpty());
      groups.add(art.isEmpty() ? list : art);
    }
    return fair(groups, 8);
  }

  String liveSource() {
    JSONObject settings = obj(config, "liveTv");
    String chosen = settings.optString("homeSource");
    Set<String> hidden = new HashSet<>(strings(settings.optJSONArray("hiddenSources")));
    for (JSONObject source : items(liveSources)) {
      String id = source.optString("id");
      if (!hidden.contains(id) && (chosen.isEmpty() || chosen.equals(id))) return id;
    }
    return "";
  }
}
