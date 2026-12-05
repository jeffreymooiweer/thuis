package nl.thuis.launcher;

import static nl.thuis.launcher.HomeContent.*;

import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import androidx.recyclerview.widget.RecyclerView;
import java.util.*;
import org.json.*;

/** Retains catalogue records while RecyclerView only attaches the visible posters. */
final class NativeLibrary {
  private final NativeHome home;
  private JSONObject query = data("op", "browse", "sort", "title", "filter", "all");
  private List<JSONObject> records = new ArrayList<>();
  private final ArrayDeque<Level> trail = new ArrayDeque<>();
  private String pending = "", error = "", restoreId = "";
  private int serial, next = -1, total, lastOffset, restoreThrough;
  private boolean loaded;

  private static final class Level {
    final JSONObject query;
    final List<JSONObject> records;
    final int next, total, offset;
    final String anchor;

    Level(JSONObject q, List<JSONObject> r, int n, int t, int offset, String a) {
      query = q;
      records = r;
      next = n;
      total = t;
      this.offset = offset;
      anchor = a;
    }
  }

  NativeLibrary(NativeHome home, Bundle saved) {
    this.home = home;
    if (saved != null)
      try {
        query = new JSONObject(saved.getString("native.library", "{}"));
        restoreId = saved.getString("native.library.anchor", "");
        restoreThrough = saved.getInt("native.library.offset", 0);
        for (JSONObject level :
            items(new JSONArray(saved.getString("native.library.trail", "[]")))) {
          trail.addLast(
              new Level(
                  level.getJSONObject("query"),
                  null,
                  -1,
                  0,
                  level.optInt("offset"),
                  level.optString("anchor")));
        }
      } catch (JSONException ignored) {
      }
  }

  void save(Bundle out) {
    out.putString("native.library", query.toString());
    out.putString("native.library.anchor", home.focusTag());
    out.putInt("native.library.offset", Math.max(lastOffset, restoreThrough));
    JSONArray history = new JSONArray();
    for (Level level : trail)
      history.put(data("query", level.query, "offset", level.offset, "anchor", level.anchor));
    out.putString("native.library.trail", history.toString());
  }

  private void update(String key, Object value) {
    try {
      query.put(key, value);
    } catch (JSONException ignored) {
    }
  }

  private boolean matches(JSONObject lib) {
    return lib.optString("provider").equals(query.optString("provider"))
        && lib.optString("id").equals(query.optString("libraryId"));
  }

  void ensureSource() {
    List<JSONObject> libraries = home.content.libraries();
    for (JSONObject lib : libraries)
      if (matches(lib)) {
        if (!loaded && pending.isEmpty()) load(0, false);
        return;
      }
    if (!libraries.isEmpty()) {
      choose(libraries.get(0));
      return;
    }
    if (loaded || !pending.isEmpty()) {
      clear();
      query = data("op", "browse", "sort", "title", "filter", "all");
    }
    home.refresh();
  }

  void sourcesChanged() {
    if (home.onLibrary()) ensureSource();
  }

  private void clear() {
    records = new ArrayList<>();
    loaded = false;
    next = -1;
    total = 0;
    lastOffset = 0;
    restoreThrough = 0;
    restoreId = "";
    error = "";
    pending = "";
    trail.clear();
  }

  private void choose(JSONObject lib) {
    clear();
    query =
        data(
            "provider",
            lib.optString("provider"),
            "libraryId",
            lib.optString("id"),
            "name",
            lib.optString("name"),
            "op",
            "browse",
            "sort",
            "title",
            "filter",
            "all");
    home.libraryFocus("library/source");
    load(0, false);
  }

  private void load(int offset, boolean append) {
    if (!query.has("provider")) return;
    if (!append) records = new ArrayList<>();
    lastOffset = offset;
    error = "";
    loaded = false;
    pending = "native_library_" + (++serial);
    JSONObject sent;
    try {
      sent = new JSONObject(query.toString());
      sent.put("requestId", pending).put("lane", "library").put("offset", offset);
    } catch (JSONException e) {
      return;
    }
    home.request("catalog", sent);
    home.refresh();
  }

  void receive(JSONObject value) {
    if (pending.isEmpty() || !pending.equals(value.optString("requestId"))) return;
    pending = "";
    loaded = true;
    error = value.optString("error", "");
    if (error.isEmpty()) {
      Set<String> seen = new HashSet<>();
      for (JSONObject item : records) seen.add(item.optString("id"));
      List<JSONObject> added = items(value.optJSONArray("items"));
      String firstAdded = "";
      for (JSONObject item : added)
        if (seen.add(item.optString("id"))) {
          records.add(item);
          if (firstAdded.isEmpty()) firstAdded = item.optString("id");
        }
      next = value.optInt("next", -1);
      if (next <= lastOffset) next = -1;
      total = value.optInt("total", records.size());
      if (next >= 0 && next <= restoreThrough) {
        load(next, true);
        return;
      }
      restoreThrough = 0;
      if (!restoreId.isEmpty()) {
        home.libraryFocus(restoreId);
        restoreId = "";
      } else if (lastOffset > 0 && home.focusTag().equals("library/more") && !firstAdded.isEmpty())
        home.libraryFocus("catalog/" + firstAdded);
    }
    home.refresh();
  }

  void render(LinearLayout column) {
    ensureAfterRestore();
    TextView eyebrow = home.text(home.tr("Je bibliotheek"), .94f, false);
    eyebrow.setTextColor(NativeHome.MUTED);
    column.addView(eyebrow);
    column.addView(home.text(home.tr("Bibliotheek"), 3, true));
    LinearLayout tools = new LinearLayout(home.activity);
    tools.setGravity(Gravity.CENTER_VERTICAL);
    column.addView(tools, new LinearLayout.LayoutParams(-1, home.u(3.35f)));
    tools.addView(
        home.button(
            query.has("provider")
                ? query.optString("name") + "  ·  " + provider(query.optString("provider")) + "  ⌄"
                : home.tr("Kies een bibliotheek"),
            "library/source",
            this::sources));
    if (!query.has("provider")) {
      column.addView(
          home.text(
              home.tr("Koppel Plex, Emby of Jellyfin om hier door je films en series te bladeren."),
              1.2f,
              false));
      column.addView(
          home.button(
              home.tr("Mediadiensten"),
              "library/services",
              () -> home.page("services", new JSONObject())));
      return;
    }
    add(tools, "Alle titels", "all", () -> mode("browse"));
    add(tools, "Collecties", "collections", () -> mode("collections"));
    add(tools, "Filter", "filter", this::filters);
    add(tools, "Sorteren", "sort", this::sort);
    add(tools, "Meer ···", "options", this::more);
    tools.addView(new View(home.activity), new LinearLayout.LayoutParams(0, 1, 1));
    tools.addView(
        home.text(
            pending.isEmpty() ? home.tr("{0} titels", total) : home.tr("Laden…"), .95f, false));
    if (!trail.isEmpty())
      column.addView(home.button("‹  " + query.optString("pathTitle"), "library/up", this::back));
    if (!error.isEmpty()) {
      column.addView(home.text(error, 1.1f, false));
      column.addView(
          home.button(
              home.tr("Opnieuw proberen"),
              "library/retry",
              () -> load(lastOffset, !records.isEmpty())));
    } else if (loaded && records.isEmpty()) {
      column.addView(home.text(home.tr("Hier staan nog geen titels"), 1.35f, true));
      column.addView(home.button(home.tr("Alle titels"), "library/reset", () -> mode("browse")));
    }
    RecyclerView grid =
        home.tiles("catalog", HomeTiles.Shape.POSTER, records, 6, home.u(13.45f), home.u(23.9f));
    column.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
    if (next >= 0 && pending.isEmpty())
      column.addView(home.button(home.tr("Meer laden"), "library/more", () -> load(next, true)));
  }

  private void ensureAfterRestore() {
    if (!loaded && pending.isEmpty() && !home.content.libraries().isEmpty()) ensureSource();
  }

  private void add(LinearLayout tools, String title, String id, Runnable action) {
    tools.addView(home.button(home.tr(title), "library/" + id, action));
  }

  private void sources() {
    List<JSONObject> libraries = home.content.libraries();
    List<String> labels = new ArrayList<>();
    List<Runnable> actions = new ArrayList<>();
    for (JSONObject lib : libraries) {
      labels.add(lib.optString("name") + "  ·  " + provider(lib.optString("provider")));
      actions.add(() -> choose(lib));
    }
    labels.add(home.tr("Diensten beheren"));
    actions.add(() -> home.page("services", new JSONObject()));
    home.sheet(home.tr("Bibliotheek kiezen"), labels, actions);
  }

  private void mode(String value) {
    trail.clear();
    update("op", value);
    for (String key : new String[] {"id", "genre", "year", "pathTitle"}) query.remove(key);
    update("filter", "all");
    home.libraryFocus("library/source");
    load(0, false);
  }

  private void filters() {
    List<String> labels =
        Arrays.asList(home.tr("Alles"), home.tr("Niet bekeken"), home.tr("Genre"), home.tr("Jaar"));
    home.sheet(
        home.tr("Filter"),
        labels,
        Arrays.asList(
            () -> mode("browse"),
            () -> {
              update("op", "browse");
              update("filter", "unwatched");
              load(0, false);
            },
            () -> mode("genres"),
            () -> {
              EditText input = new EditText(home.activity);
              input.setInputType(InputType.TYPE_CLASS_NUMBER);
              input.setSingleLine();
              input.setText(query.optString("year"));
              new android.app.AlertDialog.Builder(home.activity)
                  .setTitle(home.tr("Jaar"))
                  .setView(input)
                  .setNegativeButton(home.tr("Terug"), null)
                  .setPositiveButton(
                      home.tr("Toepassen"),
                      (d, w) -> {
                        String y = input.getText().toString();
                        if (y.isEmpty() || y.matches("[0-9]{4}")) {
                          update("year", y);
                          update("op", "browse");
                          load(0, false);
                        }
                      })
                  .show();
            }));
  }

  private void sort() {
    List<String> labels = new ArrayList<>();
    List<Runnable> actions = new ArrayList<>();
    for (String[] option :
        new String[][] {
          {"title", "Titel"},
          {"recent", "Recent toegevoegd"},
          {"year", "Jaar"},
          {"rating", "Beoordeling"}
        }) {
      boolean current = query.optString("sort", "title").equals(option[0]);
      labels.add(
          home.tr(option[1]) + (current ? (query.optBoolean("descending") ? " ↓" : " ↑") : ""));
      actions.add(
          () -> {
            update("descending", current && !query.optBoolean("descending"));
            update("sort", option[0]);
            load(0, false);
          });
    }
    home.sheet(home.tr("Sorteren"), labels, actions);
  }

  private void more() {
    home.sheet(
        home.tr("Meer bibliotheekopties"),
        Arrays.asList(
            home.tr("Mappen bekijken"), home.tr("Vernieuwen"), home.tr("Diensten beheren")),
        Arrays.asList(
            () -> mode("folders"),
            () -> load(0, false),
            () -> home.page("services", new JSONObject())));
  }

  void openItem(JSONObject item) {
    String type = item.optString("type");
    if (!Arrays.asList("folder", "genre", "boxset", "collection").contains(type)) {
      home.page("nativeDetail", item);
      return;
    }
    trail.push(
        new Level(query, records, next, total, lastOffset, "catalog/" + item.optString("id")));
    try {
      query = new JSONObject(query.toString());
    } catch (JSONException e) {
      return;
    }
    update("pathTitle", item.optString("title"));
    if (type.equals("genre")) {
      update("op", "browse");
      update("genre", item.optString("id"));
      query.remove("id");
    } else {
      update("op", type.equals("folder") ? "folders" : "children");
      String id = first(item, "ratingKey", "nativeId", "id");
      update("id", id.substring(id.lastIndexOf(':') + 1));
    }
    home.libraryFocus("library/up");
    load(0, false);
  }

  boolean back() {
    if (trail.isEmpty()) return false;
    Level last = trail.pop();
    pending = "";
    loaded = true;
    error = "";
    query = last.query;
    next = last.next;
    total = last.total;
    lastOffset = last.offset;
    home.libraryFocus(last.anchor);
    if (last.records == null) {
      restoreThrough = last.offset;
      restoreId = last.anchor;
      load(0, false);
    } else {
      records = last.records;
      home.refresh();
    }
    return true;
  }
}
