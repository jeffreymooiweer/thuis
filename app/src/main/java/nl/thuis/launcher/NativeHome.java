package nl.thuis.launcher;

import static nl.thuis.launcher.HomeContent.*;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import java.text.DateFormat;
import java.util.*;
import org.json.*;

/**
 * Native entry point for the launcher, app drawer and media catalogue. Positions scale with the TV
 * window.
 */
final class NativeHome extends FrameLayout {
  interface Actions {
    void request(String name, JSONObject data);

    void page(String action, JSONObject data);
  }

  static final int INK = 0xff101113, WHITE = 0xfff5f5f3, MUTED = 0xffaaadb3, GOLD = 0xffeab94d;
  final Activity activity;
  final HomeContent content;
  final HomeArtwork art;
  private final Actions actions;
  private final Handler timer = new Handler(Looper.getMainLooper());
  private final FrameLayout scene, overlay;
  private final ImageView backdrop;
  private final LinearLayout column;
  private final Map<String, String> rowFocus = new HashMap<>();
  private View appHeading;
  private boolean appsFolded;
  private final Map<String, RecyclerView> lists = new LinkedHashMap<>();
  private final Map<String, Integer> positions = new HashMap<>();
  private final String[] routes = {
    "search", "home", "apps", "store", "library", "watchlist", "live", "inputs", "settings"
  };
  private final String[] names = {
    "Zoeken",
    "Start",
    "Apps",
    "App store",
    "Bibliotheek",
    "Mijn kijklijst",
    "Live tv",
    "Ingangen",
    "Instellingen"
  };
  private final int[] navIcons = {
    R.drawable.nav_search,
    R.drawable.nav_home,
    R.drawable.nav_apps,
    R.drawable.nav_store,
    R.drawable.nav_library,
    R.drawable.nav_watchlist,
    R.drawable.nav_live,
    R.drawable.nav_inputs,
    R.drawable.nav_settings
  };
  private LinearLayout rail, hero, shelfColumn;
  private FrameLayout railFrame, intro;
  private TextView heading, meta, summary, play, sourceName, wordTitle, moveHint;
  private ImageView titleArt, sourceLogo;
  private LinearLayout dots;
  private ScrollView scroll;
  private String screen = "home",
      focusKey = "",
      menuReturnFocus = "",
      moving = "",
      focusedRow = "",
      feedKey = "",
      lastRecommendations = "";
  private JSONObject selected, slideItem;
  private List<JSONObject> slides = Collections.emptyList();
  private int slide, slideSerial;
  private boolean active = true,
      rebuilding,
      railOpen,
      quiet,
      foreground = true,
      webReturn,
      refreshOnReturn,
      closed,
      refreshPending,
      railChanging;
  private final Runnable redraw =
      () -> {
        refreshPending = false;
        if (active && !closed) render();
      };
  private final Runnable preview = this::startPreview, hideShelves = () -> quiet(true);
  private final Runnable rotation = this::rotate, feedRefresh = this::requestFeed;
  private final ArrayDeque<String> enrichment = new ArrayDeque<>();
  private String feedRequest = "", enrichmentRequest = "";
  private int feedSerial, enrichmentSerial, thumbnailSerial;
  private String thumbnailRequest = "", thumbnailProgramme = "";
  private final Map<String, Long> sampled = new HashMap<>();
  private final Runnable idleSample = this::sampleIdle;
  private final Runnable enrichNext = this::enrichNext;
  private String previewId = "";
  private long interaction;
  private final NativeLibrary library;
  private List<JSONObject> movingOrder;

  NativeHome(Activity activity, HomeContent model, HomeArtwork art, Actions actions, Bundle saved) {
    super(activity);
    this.activity = activity;
    this.content = model;
    this.art = art;
    this.actions = actions;
    if (saved != null) {
      screen = saved.getString("native.screen", "home");
      focusKey = saved.getString("native.focus", "");
      slide = saved.getInt("native.slide");
    }
    setFocusableInTouchMode(true);
    setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
    backdrop = new ImageView(activity);
    backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
    addView(backdrop, new LayoutParams(-1, -1));
    scene = new FrameLayout(activity);
    addView(scene, new LayoutParams(-1, -1));
    View shade =
        new View(activity) {
          private final android.graphics.Paint paint = new android.graphics.Paint();
          private android.graphics.Shader horizontal, vertical;

          @Override
          protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            if (w == 0 || h == 0) return;
            horizontal =
                new android.graphics.LinearGradient(
                    0,
                    0,
                    w,
                    0,
                    new int[] {0xf50c0e11, 0xc20c0e11, 0x330c0e11, 0x120c0e11},
                    new float[] {0f, .27f, .68f, 1f},
                    android.graphics.Shader.TileMode.CLAMP);
            vertical =
                new android.graphics.LinearGradient(
                    0,
                    h,
                    0,
                    0,
                    new int[] {INK, 0xf5101113, 0x9e101113, 0x00101113, 0x66080a0e},
                    new float[] {0f, .22f, .38f, .69f, 1f},
                    android.graphics.Shader.TileMode.CLAMP);
          }

          @Override
          protected void onDraw(android.graphics.Canvas canvas) {
            paint.setShader(vertical);
            canvas.drawRect(0, 0, getWidth(), getHeight(), paint);
            paint.setShader(horizontal);
            canvas.drawRect(0, 0, getWidth(), getHeight(), paint);
          }
        };
    scene.addView(shade, new LayoutParams(-1, -1));
    column = new LinearLayout(activity);
    column.setOrientation(LinearLayout.VERTICAL);
    scene.addView(column, new LayoutParams(-1, -1));
    overlay = new FrameLayout(activity);
    addView(overlay, new LayoutParams(-1, -1));
    overlay.setClickable(false);
    library = new NativeLibrary(this, saved);
    addOnLayoutChangeListener(
        (v, l, t, r, b, ol, ot, or, ob) -> {
          if (r - l != or - ol || b - t != ob - ot) refresh();
        });
    setBackgroundColor(INK);
    getViewTreeObserver()
        .addOnGlobalFocusChangeListener(
            (old, v) -> {
              if (!active
                  || rebuilding
                  || railChanging
                  || v == null
                  || rail == null
                  || !inside(v, this)) return;
              boolean open = inside(v, rail);
              if (open != railOpen) expandRail(open);
              if (!open && v.getTag() instanceof String) focusKey = (String) v.getTag();
            });
  }

  private static boolean inside(View v, ViewGroup parent) {
    while (v != null) {
      if (v == parent) return true;
      v = v.getParent() instanceof View ? (View) v.getParent() : null;
    }
    return false;
  }

  int u(float percent) {
    int w = getWidth();
    if (w == 0) w = getResources().getDisplayMetrics().widthPixels;
    return Math.max(1, Math.round(w * percent / 100f));
  }

  String tr(String text, Object... args) {
    return AppLanguage.text(activity, text, args);
  }

  String time(long stamp) {
    return DateFormat.getTimeInstance(DateFormat.SHORT, AppLanguage.locale(activity))
        .format(new Date(stamp));
  }

  boolean motion() {
    return content.display.optBoolean("animations", true)
        && !content.display.optBoolean("systemReducedMotion")
        && ValueAnimator.areAnimatorsEnabled();
  }

  TextView text(String value, float size, boolean bold) {
    TextView v = new TextView(activity);
    v.setText(value);
    v.setTextSize(TypedValue.COMPLEX_UNIT_PX, u(size));
    v.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
    v.setTextColor(WHITE);
    v.setEllipsize(TextUtils.TruncateAt.END);
    v.setIncludeFontPadding(false);
    v.setMaxLines(1);
    return v;
  }

  GradientDrawable round(int color, float radius) {
    GradientDrawable b = new GradientDrawable();
    b.setColor(color);
    b.setCornerRadius(radius);
    return b;
  }

  int providerIcon(String id) {
    return "plex".equals(id)
        ? R.drawable.plex_icon
        : "emby".equals(id)
            ? R.drawable.emby_icon
            : "jellyfin".equals(id) ? R.drawable.jellyfin_icon : 0;
  }

  TextView button(String title, String tag, Runnable click) {
    TextView v = text(title, 1.08f, true);
    v.setTag(tag);
    v.setGravity(Gravity.CENTER);
    v.setPaddingRelative(u(.72f), u(.36f), u(.72f), u(.36f));
    v.setFocusable(true);
    v.setFocusableInTouchMode(true);
    v.setOnFocusChangeListener(
        (item, on) -> {
          item.setBackground(on ? round(0x55ffffff, u(.42f)) : null);
          v.setTextColor(on ? Color.WHITE : 0xffced0d4);
        });
    v.setOnClickListener(n -> click.run());
    return v;
  }

  void request(String action, JSONObject payload) {
    actions.request(action, payload);
  }

  void page(String action, JSONObject payload) {
    stopPreview();
    cancelSample();
    actions.page(action, payload);
  }

  void configChanged() {
    request("saveConfig", content.config);
    refresh();
  }

  void refresh() {
    if (!active && !closed) refreshOnReturn = true;
    if (!refreshPending && active && !closed) {
      refreshPending = true;
      postOnAnimation(redraw);
    }
  }

  void save(Bundle state) {
    state.putString("native.screen", screen);
    state.putString("native.focus", focusKey);
    state.putInt("native.slide", slide);
    library.save(state);
  }

  void active(boolean show) {
    if (active == show) return;
    if (show) {
      setVisibility(VISIBLE);
      active = true;
      setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
      webReturn = true;
      View anchor = menuReturnFocus.isEmpty() ? null : findViewWithTag(menuReturnFocus);
      if (anchor != null && anchor.isShown()) anchor.requestFocus();
      else requestFocus();
      menuReturnFocus = "";
      if (refreshOnReturn || column.getChildCount() == 0) refresh();
      refreshOnReturn = false;
      scheduleRotation();
      requestFeed();
    } else {
      View focus = findFocus();
      menuReturnFocus = focus != null && focus.getTag() instanceof String ? (String) focus.getTag() : focusKey;
      active = false;
      refreshOnReturn = refreshPending;
      setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
      stopPreview();
      timer.removeCallbacks(feedRefresh);
      timer.removeCallbacks(enrichNext);
      timer.removeCallbacks(rotation);
      dismissIntro();
    }
  }

  boolean isActive() {
    return active;
  }

  void foreground(boolean on) {
    foreground = on;
    if (!on) cancelSample();
    if (on) {
      if (active) {
        scheduleRotation();
        requestFeed();
      }
    } else {
      stopPreview();
      dismissIntro();
      timer.removeCallbacks(rotation);
      timer.removeCallbacks(feedRefresh);
    }
  }

  void close() {
    closed = true;
    timer.removeCallbacksAndMessages(null);
    removeCallbacks(redraw);
    art.close();
  }

  private void replaceScreen(String name) {
    if (!screen.equals(name)) {
      screen = name;
      focusKey = "";
      selected = null;
      focusedRow = "";
      appsFolded = false;
      stopPreview();
    }
    railOpen = false;
    webReturn = true;
    refresh();
  }

  void route(String name) {
    cancelSample();
    if (name.equals("home") || name.equals("apps") || name.equals("library")) {
      replaceScreen(name);
      if (name.equals("library")) library.ensureSource();
    } else page(name, new JSONObject());
  }

  private void render() {
    if (getWidth() == 0) return;
    rebuilding = true;
    String anchor = focusKey;
    boolean nav = railOpen;
    View old = findFocus();
    String oldNav =
        nav && old != null && old.getTag() instanceof String ? (String) old.getTag() : "nav/home";
    int y = scroll != null && "home".equals(scroll.getTag()) ? scroll.getScrollY() : 0;
    for (Map.Entry<String, RecyclerView> entry : lists.entrySet()) {
      LinearLayoutManager l = (LinearLayoutManager) entry.getValue().getLayoutManager();
      if (l != null) positions.put(entry.getKey(), Math.max(0, l.findFirstVisibleItemPosition()));
    }
    appHeading = null;
    lists.clear();
    column.removeAllViews();
    scroll = null;
    hero = null;
    shelfColumn = null;
    heading = null;
    play = null;
    dots = null;
    moveHint = null;
    if (railFrame != null) overlay.removeView(railFrame);
    column.setPaddingRelative(u(5.4f), 0, u(5.4f), 0);
    LinearLayout bar = new LinearLayout(activity);
    bar.setGravity(Gravity.CENTER_VERTICAL);
    column.addView(bar, new LinearLayout.LayoutParams(-1, u(6.7f)));
    String title =
        screen.equals("apps") ? "Apps" : screen.equals("library") ? "Bibliotheek" : "Start";
    bar.addView(text(tr(title), 1.25f, true), new LinearLayout.LayoutParams(0, -2, 1));
    TextClock clock = new TextClock(activity);
    clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, u(1.13f));
    clock.setTextColor(WHITE);
    bar.addView(clock);
    TextView word =
        text("   │   " + tr("Thuis").toLowerCase(AppLanguage.locale(activity)) + ".", 1.35f, true);
    bar.addView(word);
    backdrop.setAlpha(1f);
    setBackgroundColor(INK);
    if (screen.equals("home")) homeScreen(y);
    else {
      art.clear(backdrop);
      if (screen.equals("apps")) appScreen();
      else library.render(column);
    }
    buildRail();
    railOpen = false;
    if (nav) expandRail(true);
    rebuilding = false;
    if (getVisibility() == VISIBLE) {
      String focus = nav ? oldNav : anchor;
      column.post(
          () -> {
            if (!active || closed || rebuilding || refreshPending) return;
            View exact = findViewWithTag(focus);
            if (exact != null && exact.isShown()) exact.requestFocus();
            else if (webReturn || !hasFocus() || findFocus() == this || findFocus() == null) {
              View first = firstFocusable();
              if (first != null) first.requestFocus();
            }
            webReturn = false;
          });
    }
    scheduleRotation();
  }

  private View firstFocusable() {
    for (RecyclerView list : lists.values())
      if (list.getChildCount() > 0) return list.getChildAt(0);
    if (play != null && play.isShown()) return play;
    for (View v : column.getFocusables(View.FOCUS_FORWARD))
      if (v.isShown() && !(v instanceof RecyclerView)) return v;
    return rail.getChildAt(1);
  }

  private void homeScreen(int oldY) {
    slides = content.hero();
    if (slide >= slides.size()) slide = 0;
    slideItem = slides.isEmpty() ? null : slides.get(slide);
    hero = new LinearLayout(activity);
    hero.setOrientation(LinearLayout.VERTICAL);
    hero.setPadding(0, u(1.45f), 0, 0);
    column.addView(hero, new LinearLayout.LayoutParams(-1, u(24.5f)));
    LinearLayout source = new LinearLayout(activity);
    source.setGravity(Gravity.CENTER_VERTICAL);
    hero.addView(source);
    sourceLogo = new ImageView(activity);
    sourceLogo.setImageResource(R.drawable.plex_logo);
    sourceLogo.setScaleType(ImageView.ScaleType.FIT_START);
    source.addView(sourceLogo, new LinearLayout.LayoutParams(u(5.1f), u(2.4f)));
    sourceName = text("", .95f, true);
    source.addView(sourceName);
    FrameLayout titles = new FrameLayout(activity);
    hero.addView(titles, new LinearLayout.LayoutParams(u(52), u(5.7f)));
    wordTitle = text("", 3.6f, true);
    wordTitle.setGravity(Gravity.CENTER_VERTICAL);
    titles.addView(wordTitle, new LayoutParams(-1, -1));
    titleArt =
        new ImageView(activity) {
          @Override
          public void setImageBitmap(android.graphics.Bitmap bitmap) {
            super.setImageBitmap(bitmap);
            wordTitle.setVisibility(bitmap == null ? VISIBLE : INVISIBLE);
          }
        };
    titleArt.setScaleType(ImageView.ScaleType.FIT_START);
    titles.addView(titleArt, new LayoutParams(u(34), -1));
    meta = text("", 1.02f, false);
    hero.addView(meta);
    summary = text("", 1.02f, false);
    summary.setTextColor(0xffc7c9cd);
    summary.setMaxLines(3);
    summary.setPadding(0, u(.8f), 0, 0);
    hero.addView(summary, new LinearLayout.LayoutParams(u(38), 0, 1));
    LinearLayout buttons = new LinearLayout(activity);
    buttons.setGravity(Gravity.CENTER_VERTICAL);
    hero.addView(buttons, new LinearLayout.LayoutParams(-1, u(4.1f)));
    play = button("", "hero/play", () -> openHero(false));
    buttons.addView(play);
    buttons.addView(button(tr("Meer informatie"), "hero/details", () -> openHero(true)));
    buttons.addView(new View(activity), new LinearLayout.LayoutParams(0, 1, 1));
    dots = new LinearLayout(activity);
    dots.setGravity(Gravity.CENTER_VERTICAL);
    buttons.addView(dots);
    hero.setPadding(0, u(1.45f), 0, u(1.1f));
    updateHero();
    scroll = new ScrollView(activity);
    scroll.setTag("home");
    scroll.setVerticalScrollBarEnabled(false);
    scroll.setClipToPadding(false);
    scroll.setFocusable(false);
    column.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    shelfColumn = new LinearLayout(activity);
    shelfColumn.setOrientation(LinearLayout.VERTICAL);
    shelfColumn.setClipChildren(false);
    scroll.addView(shelfColumn);
    List<String> rows = new ArrayList<>(strings(content.home().optJSONArray("rowOrder")));
    for (String pkg : strings(content.home().optJSONArray("recommendations")))
      if (!rows.contains("app:" + pkg)) rows.add("app:" + pkg);
    JSONObject flags = obj(content.home(), "rows"), tv = obj(content.config, "liveTv");
    for (String row : rows) {
      List<JSONObject> data;
      String label, link = "", action = "";
      HomeTiles.Shape shape = HomeTiles.Shape.LANDSCAPE;
      switch (row) {
        case "apps":
          if (!flags.optBoolean("apps", true)) continue;
          data =
              movingOrder != null
                  ? movingOrder
                  : content.sortedApps(false, AppLanguage.locale(activity));
          label = tr("Je apps");
          shape = HomeTiles.Shape.APP;
          link = tr("Alles bekijken") + "  ›";
          action = "apps";
          break;
        case "continue":
        case "recent":
          if (!flags.optBoolean(row, true)) continue;
          boolean resume = row.equals("continue");
          data = content.mediaRow(resume ? "continuing" : "recent");
          label = tr(resume ? "Verder kijken" : "Recent toegevoegd");
          link = tr(resume ? "Waar je gebleven was" : "Uit je eigen collectie");
          break;
        case "now":
        case "today":
          if (!tv.optBoolean(row.equals("now") ? "homeNow" : "homeToday", true)) continue;
          data = items(content.feed.optJSONArray(row));
          data.removeIf(
              p ->
                  row.equals("now")
                      ? p.optLong("end") <= System.currentTimeMillis()
                      : p.optLong("start") <= System.currentTimeMillis()
                          || first(p, "art", "artFallback").isEmpty());
          label = tr(row.equals("now") ? "Now" : "Today");
          link = tr(row.equals("now") ? "TV guide" : "How highlights are chosen");
          action = row.equals("now") ? "live" : "tvhome:settings";
          break;
        default:
          if (!row.startsWith("app:")) continue;
          String pkg = row.substring(4);
          if (!strings(content.home().optJSONArray("recommendations")).contains(pkg)) continue;
          data = items(content.recommendations.optJSONArray("rows"));
          data.removeIf(v -> !pkg.equals(v.optString("package")));
          label = pkg;
          for (JSONObject a : items(content.apps))
            if (pkg.equals(a.optString("package"))) label = a.optString("name");
      }
      if (data.isEmpty()) continue;
      LinearLayout head = new LinearLayout(activity);
      head.setGravity(Gravity.CENTER_VERTICAL);
      if (row.equals("apps")) appHeading = head;
      shelfColumn.addView(head, new LinearLayout.LayoutParams(-1, u(2.7f)));
      head.addView(text(label, 1.43f, true), new LinearLayout.LayoutParams(0, -2, 1));
      final String target = action;
      if (!link.isEmpty())
        head.addView(
            target.isEmpty()
                ? text(link, .86f, false)
                : button(link, "link/" + row, () -> route(target)));
      boolean apps = shape == HomeTiles.Shape.APP;
      int h = u(apps ? 6.8f : 11.35f);
      RecyclerView list = tiles(row, shape, data, 0, u(apps ? 5.8f : 14.4f), h);
      shelfColumn.addView(list, new LinearLayout.LayoutParams(-1, h + u(.95f)));
    }
    if (lists.isEmpty()) {
      shelfColumn.addView(text(tr("Je apps"), 1.5f, true));
      shelfColumn.addView(
          button(tr("Apps kiezen"), "empty/apps", () -> page("visibleApps", new JSONObject())));
      shelfColumn.addView(button(tr("Instellingen"), "empty/settings", () -> route("settings")));
    }
    if (!moving.isEmpty()) {
      moveHint = text(tr("← → Verplaatsen · OK Opslaan · Terug Annuleren"), 1.1f, true);
      column.addView(moveHint);
    }
    if (appHeading != null) {
      RecyclerView appList = lists.get("apps");
      if (appsFolded) {
        appHeading.setAlpha(0f);
        appList.setAlpha(0f);
        appHeading.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        appList.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
      }
    }
    ScrollView parent = scroll;
    parent.post(
        () -> {
          if (parent == scroll) parent.scrollTo(0, oldY);
        });
  }

  private void updateHero() {
    if (hero == null) return;
    JSONObject item = selected != null ? selected : slideItem;
    hero.setVisibility(item == null ? GONE : VISIBLE);
    if (item == null) {
      art.clear(backdrop);
      return;
    }
    String p = item.optString("provider", "plex"), kind = item.optString("source");
    boolean tv = p.equals("television");
    sourceLogo.setVisibility(p.equals("plex") ? VISIBLE : GONE);
    sourceName.setText(
        (tv
                ? item.optString("channelTitle") + "    "
                : p.equals("plex") ? "    " : provider(p) + "    ")
            + tr(
                kind.equals("continue")
                    ? "Verder kijken"
                    : tv
                        ? (kind.equals("now") ? "Live now" : "Later today")
                        : "Nieuw in je bibliotheek"));
    wordTitle.setText(item.optString("title"));
    wordTitle.setVisibility(VISIBLE);
    art.show(titleArt, item.optString("titleLogo"), 480);
    if (titleArt.getDrawable() != null) wordTitle.setVisibility(INVISIBLE);
    List<String> facts = new ArrayList<>();
    for (String k : new String[] {"subtitle", "year"})
      if (!first(item, k).isEmpty()) facts.add(item.optString(k));
    facts.addAll(strings(item.optJSONArray("genres")));
    long mins = Math.round(item.optLong("duration") / 60000.0);
    if (tv) facts.add(time(item.optLong("start")) + " – " + time(item.optLong("end")));
    else if (mins > 0) facts.add(tr("{0} min", mins));
    if (!first(item, "quality").isEmpty()) facts.add(item.optString("quality"));
    meta.setText(TextUtils.join("  ·  ", facts));
    summary.setText(item.optString("summary"));
    play.setText(
        "▶   "
            + (tv
                ? tr(kind.equals("now") ? "Watch live" : "Programme details")
                : tr("Openen in {0}", provider(p))));
    art.show(
        backdrop,
        first(item, "art", "artFallback", "thumb", "thumbnail"),
        content.display.optInt("artWidth", 1280));
    dots.removeAllViews();
    if (selected == null && slides.size() > 1) {
      dots.addView(button("‹", "slide/prev", () -> changeSlide(-1)));
      for (int i = 0; i < slides.size(); i++) {
        final int index = i;
        TextView dot =
            button(i == slide ? "━" : "•", "slide/" + i, () -> changeSlide(index - slide));
        dot.setContentDescription(slides.get(i).optString("title"));
        dots.addView(dot);
      }
      dots.addView(button("›", "slide/next", () -> changeSlide(1)));
    }
  }

  private void changeSlide(int step) {
    if (slides.isEmpty()) return;
    String key = focusKey;
    slide = Math.floorMod(slide + step, slides.size());
    slideItem = slides.get(slide);
    updateHero();
    if (key.startsWith("slide/")) {
      View v = findViewWithTag(key);
      if (v != null) v.requestFocus();
    }
    if (motion()) {
      hero.setAlpha(.65f);
      hero.animate().alpha(1).setDuration(240).start();
    }
  }

  private void rotate() {
    if (active
        && foreground
        && screen.equals("home")
        && selected == null
        && !railOpen
        && System.currentTimeMillis() - interaction > 14000) changeSlide(1);
    scheduleRotation();
  }

  private void scheduleRotation() {
    timer.removeCallbacks(rotation);
    if (active
        && foreground
        && screen.equals("home")
        && slides.size() > 1
        && content.slider().optBoolean("rotate", true)
        && !content.display.optBoolean("memorySaving")) timer.postDelayed(rotation, 10000);
  }

  private void openHero(boolean details) {
    JSONObject v = selected != null ? selected : slideItem;
    if (v == null) return;
    if (v.optString("provider").equals("television")) {
      if (!details && v.optString("source").equals("now") && v.optBoolean("canPlay")) playTv(v);
      else page("programme", v);
    } else if (details) page("nativeDetail", v);
    else
      request(
          "openMedia",
          data("id", first(v, "nativeId", "id"), "provider", v.optString("provider", "plex")));
  }

  private void playTv(JSONObject v) {
    request(
        "playLive",
        data(
            "sourceId",
            v.optString("sourceId"),
            "channelId",
            v.optString("channelId"),
            "categoryId",
            v.optString("categoryId")));
  }

  private void appScreen() {
    column.addView(text(tr("Alles binnen handbereik"), .94f, false));
    column.addView(text(tr("Je apps"), 3, true));
    column.addView(
        text(
            tr("Al je tv-apps bij elkaar, ook de apps die je op Start hebt verborgen."),
            1.08f,
            false));
    column.addView(
        button(tr("Apps aanpassen"), "apps/options", () -> page("appOptions", new JSONObject())));
    List<JSONObject> data =
        movingOrder != null ? movingOrder : content.sortedApps(true, AppLanguage.locale(activity));
    int width = u(6.75f);
    RecyclerView grid = tiles("allApps", HomeTiles.Shape.APP, data, 8, width, u(8.7f));
    column.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
  }

  RecyclerView tiles(
      String row,
      HomeTiles.Shape shape,
      List<JSONObject> values,
      int columns,
      int width,
      int height) {
    RecyclerView list = new RecyclerView(activity);
    LinearLayoutManager layout =
        columns == 0
            ? new LinearLayoutManager(activity, RecyclerView.HORIZONTAL, false)
            : new GridLayoutManager(activity, columns);
    list.setLayoutManager(layout);
    list.setAdapter(new HomeTiles(this, row, shape, values, width, height));
    list.setHasFixedSize(true);
    list.setItemAnimator(null);
    list.setClipToPadding(false);
    list.setClipChildren(false);
    list.setItemViewCacheSize(2);
    list.setTag("row/" + row);
    lists.put(row, list);
    int start = positions.getOrDefault(row, 0);
    if (!focusKey.isEmpty() && focusKey.startsWith(row + "/")) {
      String id = focusKey.substring(row.length() + 1);
      for (int i = 0; i < values.size(); i++)
        if (id.equals(tileId(row, values.get(i)))) {
          if (i < start || i >= start + (columns == 0 ? 6 : columns * 3)) start = i;
          break;
        }
    }
    if (start > 0 && !values.isEmpty())
      layout.scrollToPositionWithOffset(Math.min(start, values.size() - 1), 0);
    return list;
  }

  private void positionAppShelf(String row) {
    RecyclerView apps = lists.get("apps"), current = lists.get(row);
    if (apps == null || appHeading == null || current == null || scroll == null) return;
    List<String> order = new ArrayList<>(lists.keySet());
    boolean folded =
        content.slider().optBoolean("enabled")
            && order.indexOf(row) > order.indexOf("apps")
            && Arrays.asList("continue", "recent", "now", "today").contains(row);
    if (appsFolded == folded) return;
    appsFolded = folded;
    int a11y =
        folded ? IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS : IMPORTANT_FOR_ACCESSIBILITY_AUTO;
    for (View part : new View[] {appHeading, apps}) {
      part.setImportantForAccessibility(a11y);
      part.animate().cancel();
      if (motion()) part.animate().alpha(folded ? 0f : 1f).setDuration(260).start();
      else part.setAlpha(folded ? 0f : 1f);
    }
    int offset = folded ? apps.getBottom() - appHeading.getTop() : 0;
    if (folded) shelfColumn.setPadding(0, 0, 0, offset);
    if (motion()) scroll.smoothScrollTo(0, offset);
    else scroll.scrollTo(0, offset);
    if (!folded) shelfColumn.setPadding(0, 0, 0, 0);
  }

  private boolean verticalRow(int direction) {
    if (!screen.equals("home") || railOpen || !moving.isEmpty()) return false;
    List<String> rows = new ArrayList<>(lists.keySet());
    for (int i = 0; i < rows.size(); i++) {
      RecyclerView current = lists.get(rows.get(i));
      if (current.getFocusedChild() == null) continue;
      int next = i + direction;
      if (next < 0 || next >= rows.size()) return false;
      String name = rows.get(next);
      RecyclerView dest = lists.get(name);
      String key = rowFocus.get(name);
      View target = key == null ? null : dest.findViewWithTag(key);
      if (target == null && dest.getChildCount() > 0) target = dest.getChildAt(0);
      return target != null && target.requestFocus();
    }
    return false;
  }

  void tileFocused(String row, JSONObject item) {
    if (rebuilding || !active) return;
    focusKey = row + "/" + tileId(row, item);
    rowFocus.put(row, focusKey);
    if (!screen.equals("home")) return;
    focusedRow = row;
    positionAppShelf(row);
    if (row.equals("apps") || row.startsWith("app:") || !content.slider().optBoolean("enabled")) {
      if (selected != null) {
        selected = null;
        updateHero();
      }
      stopPreview();
      return;
    }
    if (selected == null || !selected.optString("id").equals(item.optString("id"))) {
      selected = item;
      stopPreview();
      updateHero();
      if (motion() && hero != null) {
        hero.setAlpha(.8f);
        hero.animate().alpha(1).setDuration(170).start();
      }
    }
    if (foreground
        && !content.display.optBoolean("memorySaving")
        && content.display.optBoolean("previews", true)) {
      timer.removeCallbacks(preview);
      timer.postDelayed(preview, 700);
    }
  }

  void tileOpened(String row, JSONObject item) {
    if (!moving.isEmpty()) {
      finishMove(true);
      return;
    }
    if (row.equals("apps") || row.equals("allApps")) {
      request("launchApp", data("package", item.optString("package")));
    } else if (row.startsWith("app:")) {
      request("openRecommendation", data("id", item.optString("id")));
    } else if (row.equals("now") || row.equals("today")) {
      if (row.equals("now") && item.optBoolean("canPlay")) playTv(item);
      else page("programme", item);
    } else if (row.equals("catalog")) library.openItem(item);
    else page("nativeDetail", item);
  }

  void moveApp(String row, JSONObject item) {
    if (!moving.isEmpty()) return;
    moving = item.optString("package");
    movingOrder = content.sortedApps(row.equals("allApps"), AppLanguage.locale(activity));
    refresh();
  }

  private void finishMove(boolean save) {
    if (save && movingOrder != null) {
      List<String> order = new ArrayList<>();
      for (JSONObject item : movingOrder) order.add(item.optString("package"));
      for (JSONObject item : content.sortedApps(true, AppLanguage.locale(activity)))
        if (!order.contains(item.optString("package"))) order.add(item.optString("package"));
      try {
        content.home().put("apps", new JSONArray(order));
      } catch (JSONException ignored) {
      }
      configChanged();
    }
    moving = "";
    movingOrder = null;
    refresh();
  }

  private void startPreview() {
    if (!active
        || !foreground
        || railOpen
        || selected == null
        || content.display.optBoolean("memorySaving")
        || !content.display.optBoolean("previews", true)) return;
    JSONObject item = selected;
    previewId = "preview_" + (++slideSerial);
    if (focusedRow.equals("now")) {
      request(
          "startLivePreview",
          data(
              "requestId",
              previewId,
              "programmeId",
              item.optString("id"),
              "sourceId",
              item.optString("sourceId"),
              "channelId",
              item.optString("channelId"),
              "categoryId",
              item.optString("categoryId")));
      return;
    }
    if (focusedRow.equals("today")) {
      item = null;
      for (JSONObject v : content.mediaRow("recent"))
        if (v.optString("title").equals(selected.optString("title"))) {
          item = v;
          break;
        }
      if (item == null) return;
    }
    request(
        "startPreview",
        data(
            "requestId",
            previewId,
            "provider",
            item.optString("provider", "plex"),
            "id",
            first(item, "nativeId", "id"),
            "itemId",
            item.optString("id"),
            "kind",
            focusedRow.equals("continue") ? "continue" : "recent"));
  }

  private void quiet(boolean value) {
    if (quiet == value) return;
    quiet = value;
    if (shelfColumn != null) {
      shelfColumn.animate().cancel();
      shelfColumn.animate().alpha(value ? 0 : 1).setDuration(motion() ? 260 : 0).start();
    }
  }

  private void stopPreview() {
    timer.removeCallbacks(preview);
    timer.removeCallbacks(hideShelves);
    quiet(false);
    if (!previewId.isEmpty()) request("stopPreview", data("requestId", previewId));
    previewId = "";
    backdrop.setAlpha(1f);
    setBackgroundColor(INK);
  }

  private void buildRail() {
    railFrame = new FrameLayout(activity);
    overlay.addView(railFrame, new LayoutParams(-2, -2, Gravity.START | Gravity.CENTER_VERTICAL));
    rail = new LinearLayout(activity);
    rail.setOrientation(LinearLayout.VERTICAL);
    rail.setBackground(round(0xb508090b, u(1.8f)));
    railFrame.addView(rail);
    for (int i = 0; i < routes.length; i++) {
      final String name = routes[i];
      LinearLayout b = new LinearLayout(activity);
      b.setTag("nav/" + name);
      b.setFocusable(true);
      b.setFocusableInTouchMode(true);
      b.setGravity(Gravity.CENTER_VERTICAL);
      b.setContentDescription(tr(names[i]));
      b.setOnClickListener(v -> route(name));
      b.setPaddingRelative(u(.62f), 0, 0, 0);
      ImageView icon = new ImageView(activity);
      icon.setImageResource(navIcons[i]);
      icon.setAlpha(name.equals(screen) ? 1 : .72f);
      b.addView(icon, new LinearLayout.LayoutParams(u(1.6f), u(1.6f)));
      TextView label = text(tr(names[i]), 1.17f, true);
      label.setPaddingRelative(u(1.1f), 0, 0, 0);
      b.addView(label);
      label.setVisibility(GONE);
      b.setOnFocusChangeListener(
          (v, on) -> v.setBackground(on ? round(0x44ffffff, u(.42f)) : null));
      rail.addView(b, new LinearLayout.LayoutParams(-1, u(3.12f)));
    }
    sizeRail(false);
  }

  private void sizeRail(boolean open) {
    LayoutParams p =
        new LayoutParams(u(open ? 20.5f : 3.3f), -2, Gravity.START | Gravity.CENTER_VERTICAL);
    p.setMarginStart(u(1.0f));
    railFrame.setLayoutParams(p);
    rail.setPaddingRelative(u(.15f), u(.55f), u(.15f), u(.55f));
    rail.setBackground(round(open ? 0xfa08090b : 0xab08090b, u(open ? 1 : 1.55f)));
    for (int i = 0; i < rail.getChildCount(); i++)
      ((LinearLayout) rail.getChildAt(i)).getChildAt(1).setVisibility(open ? VISIBLE : GONE);
  }

  private void expandRail(boolean open) {
    railChanging = true;
    railOpen = open;
    sizeRail(open);
    if (open) stopPreview();
    railChanging = false;
  }

  private void openRail() {
    View v = rail.findViewWithTag("nav/" + screen);
    if (v != null) v.requestFocus();
  }

  private void leaveRail() {
    View old = findViewWithTag(focusKey);
    if (old == null || !old.isShown()) old = firstFocusable();
    if (old != null) old.requestFocus();
  }

  @Override
  public boolean dispatchKeyEvent(KeyEvent e) {
    if (!active) return false;
    if (e.getAction() == KeyEvent.ACTION_DOWN) {
      cancelSample();
      scheduleSample();
      if (intro != null) dismissIntro();
      interaction = System.currentTimeMillis();
      int k = e.getKeyCode();
      boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
      int left = rtl ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT,
          right = rtl ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT;
      if (quiet) {
        quiet(false);
        if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER) return true;
      }
      if (k == KeyEvent.KEYCODE_DPAD_DOWN && verticalRow(1)
          || k == KeyEvent.KEYCODE_DPAD_UP && verticalRow(-1)) return true;
      if (railOpen && k == right) {
        leaveRail();
        return true;
      }
      if (!moving.isEmpty() && (k == left || k == right)) {
        int i = 0;
        while (i < movingOrder.size() && !moving.equals(movingOrder.get(i).optString("package")))
          i++;
        int j = i + (k == left ? -1 : 1);
        if (j >= 0 && j < movingOrder.size() && i < movingOrder.size()) {
          Collections.swap(movingOrder, i, j);
          refresh();
        }
        return true;
      }
      if (!railOpen && k == left) {
        for (RecyclerView list : lists.values())
          if (list.hasFocus()) {
            View tile = list.getFocusedChild();
            int i = tile == null ? -1 : list.getChildAdapterPosition(tile);
            RecyclerView.LayoutManager l = list.getLayoutManager();
            int cols = l instanceof GridLayoutManager ? ((GridLayoutManager) l).getSpanCount() : 0;
            if (i == 0 || cols > 0 && i >= 0 && i % cols == 0) {
              if (e.getRepeatCount() == 0) openRail();
              return true;
            }
          }
      }
    }
    return super.dispatchKeyEvent(e);
  }

  boolean back() {
    if (intro != null) {
      dismissIntro();
      return true;
    }
    if (!moving.isEmpty()) {
      finishMove(false);
      return true;
    }
    if (quiet) {
      quiet(false);
      return true;
    }
    if (railOpen) {
      leaveRail();
      return true;
    }
    if (screen.equals("library") && library.back()) return true;
    if (!screen.equals("home")) {
      replaceScreen("home");
      return true;
    }
    if (scroll != null && scroll.getScrollY() > 0) {
      scroll.smoothScrollTo(0, 0);
      View v = firstFocusable();
      if (v != null) v.requestFocus();
      return true;
    }
    openRail();
    return true;
  }

  void event(String type, JSONObject value) {
    if (closed) return;
    if (type.equals("tvListingsChanged")) {
      if (active && foreground && content.liveSource().startsWith("tuner_") && feedRequest.isEmpty()) {
        timer.removeCallbacks(feedRefresh);
        timer.postDelayed(feedRefresh, 750);
      }
      return;
    }
    if (type.equals("liveTv") && !value.has("sources")) return;
    if (type.equals("backgroundThumbnail")) {
      if (!thumbnailRequest.isEmpty() && thumbnailRequest.equals(value.optString("requestId"))) {
        sampled.put(
            thumbnailProgramme,
            System.currentTimeMillis()
                + (value.optString("status").equals("busy") ? 120000 : 600000));
        thumbnailRequest = "";
        thumbnailProgramme = "";
        scheduleSample();
      }
      return;
    }
    if (type.equals("catalog")) {
      library.receive(value);
      return;
    }
    if (type.equals("homeTv")) {
      receiveFeed(value);
      return;
    }
    if (type.equals("homeTvThumbnail")) {
      JSONObject p = programme(value.optString("id"));
      if (p != null
          && p.optLong("start") == value.optLong("start")
          && p.optString("channelId").equals(value.optString("channelId")))
        try {
          p.put("thumbnail", value.getString("thumbnail"));
          refresh();
        } catch (JSONException ignored) {
        }
      return;
    }
    if (type.equals("heroPreview")) {
      if (previewId.equals(value.optString("requestId"))) {
        boolean playing = "playing".equals(value.optString("status"));
        backdrop.setAlpha(playing ? 0f : 1f);
        setBackgroundColor(playing ? Color.TRANSPARENT : INK);
        if (playing) {
          timer.removeCallbacks(hideShelves);
          timer.postDelayed(hideShelves, 1800);
        } else quiet(false);
      }
      return;
    }
    if (!Arrays.asList(
            "apps",
            "config",
            "display",
            "library",
            "service",
            "disconnected",
            "recommendations",
            "liveTv",
            "homeTv")
        .contains(type)) return;
    if (type.equals("display") && content.display.toString().equals(value.toString())) return;
    content.event(type, value);
    if (type.equals("apps") || type.equals("config") || type.equals("liveTv")) {
      if (active) {
        String key =
            strings(content.home().optJSONArray("recommendations")).toString()
                + ":"
                + items(content.apps).size();
        if (!key.equals(lastRecommendations)) {
          lastRecommendations = key;
          request(
              "recommendations", data("packages", content.home().optJSONArray("recommendations")));
        }
        String next = content.liveSource() + obj(content.config, "liveTv");
        if (!next.equals(feedKey)) {
          feedKey = next;
          requestFeed();
        }
      }
    }
    if (type.equals("library") || type.equals("service") || type.equals("disconnected"))
      library.sourcesChanged();
    refresh();
  }

  private JSONObject programme(String id) {
    for (String row : new String[] {"now", "today"})
      for (JSONObject item : items(content.feed.optJSONArray(row)))
        if (id.equals(item.optString("id"))) return item;
    return null;
  }

  private void requestFeed() {
    timer.removeCallbacks(feedRefresh);
    timer.removeCallbacks(enrichNext);
    if (!active || closed || !foreground) return;
    String id = content.liveSource();
    enrichment.clear();
    enrichmentRequest = "";
    feedRequest = "";
    if (id.isEmpty()) {
      content.feed = new JSONObject();
      return;
    }
    JSONObject conf = obj(content.config, "liveTv");
    if (conf.optBoolean("homeNow", true) || conf.optBoolean("homeToday", true)) {
      feedRequest = "native_feed_" + (++feedSerial);
      request(
          "homeTv",
          data(
              "op",
              "feed",
              "requestId",
              feedRequest,
              "sources",
              new JSONArray().put(id),
              "config",
              conf));
      timer.postDelayed(feedRefresh, 180000);
    }
  }

  private void receiveFeed(JSONObject value) {
    String id = value.optString("requestId");
    if (id.isEmpty() || !active || closed) return;
    if (id.equals(feedRequest)) {
      feedRequest = "";
      if (!value.has("now")) return;
      content.event("homeTv", value);
      refresh();
      if (obj(content.config, "liveTv").optBoolean("homeMetadata", true)) {
        Set<String> seen = new LinkedHashSet<>();
        for (String row : new String[] {"now", "today"})
          for (JSONObject p : items(value.optJSONArray(row)))
            if (!p.optBoolean("metadataChecked")) seen.add(p.optString("id"));
        enrichment.addAll(seen);
      }
    } else if (id.equals(enrichmentRequest)) {
      enrichmentRequest = "";
      JSONObject extra = value.optJSONObject("item");
      if (extra != null) {
        JSONObject p = programme(extra.optString("id"));
        if (p != null)
          try {
            for (Iterator<String> it = extra.keys(); it.hasNext(); ) {
              String key = it.next();
              p.put(key, extra.get(key));
            }
            if (p == selected) updateHero();
          } catch (JSONException ignored) {
          }
      }
    } else return;
    // Apply the batch in one layout instead of rebuilding each time an individual picture arrives.
    if (enrichment.isEmpty()) {
      scheduleSample();
      refresh();
      return;
    }
    timer.postDelayed(enrichNext, 180);
  }

  private void cancelSample() {
    timer.removeCallbacks(idleSample);
    if (!thumbnailRequest.isEmpty()) {
      sampled.put(thumbnailProgramme, System.currentTimeMillis() + 30000);
      thumbnailRequest = "";
      thumbnailProgramme = "";
      request("stopBackgroundThumbnail", new JSONObject());
    }
  }

  private void scheduleSample() {
    timer.removeCallbacks(idleSample);
    if (active
        && foreground
        && !closed
        && screen.equals("home")
        && !content.display.optBoolean("memorySaving")
        && !content.display.optBoolean("lowRam")) timer.postDelayed(idleSample, 8500);
  }

  private void sampleIdle() {
    JSONObject conf = obj(content.config, "liveTv");
    if (!active
        || !foreground
        || closed
        || !screen.equals("home")
        || railOpen
        || !moving.isEmpty()
        || !previewId.isEmpty()
        || !enrichment.isEmpty()
        || !enrichmentRequest.isEmpty()
        || !feedRequest.isEmpty()
        || !thumbnailRequest.isEmpty()
        || content.display.optBoolean("memorySaving")
        || content.display.optBoolean("lowRam")
        || !conf.optBoolean("homeNow", true)
        || !conf.optBoolean("homePrefetch", true)) return;
    boolean xtream = false;
    for (JSONObject source : items(content.liveSources))
      if (source.optString("id").equals(content.liveSource())
          && source.optString("type").equals("xtream")) xtream = true;
    if (!xtream) return;
    long now = System.currentTimeMillis();
    sampled.values().removeIf(t -> t <= now);
    for (JSONObject p : items(content.feed.optJSONArray("now"))) {
      String id = p.optString("id");
      if (!p.optBoolean("canPlay")
          || !first(p, "art", "artFallback", "thumbnail").isEmpty()
          || p.optLong("end") <= now + 15000
          || sampled.containsKey(id)) continue;
      thumbnailRequest = "thumbnail_" + (++thumbnailSerial);
      thumbnailProgramme = id;
      request(
          "backgroundThumbnail",
          data(
              "requestId",
              thumbnailRequest,
              "programmeId",
              id,
              "sourceId",
              p.optString("sourceId"),
              "channelId",
              p.optString("channelId"),
              "categoryId",
              p.optString("categoryId"),
              "start",
              p.optLong("start")));
      return;
    }
  }

  private void enrichNext() {
    if (closed || !active || !foreground || enrichment.isEmpty() || !enrichmentRequest.isEmpty())
      return;
    enrichmentRequest = "native_art_" + (++enrichmentSerial);
    request(
        "homeTv",
        data("op", "enrich", "requestId", enrichmentRequest, "id", enrichment.removeFirst()));
  }

  void startup() {
    if (!active || intro != null) return;
    intro = new FrameLayout(activity);
    FrameLayout layer = intro;
    boolean animate = motion();
    if (animate) {
      intro.setBackgroundColor(0xff080b10);
      overlay.addView(intro, new LayoutParams(-1, -1));
      View aura = new View(activity);
      GradientDrawable glow =
          new GradientDrawable(
              GradientDrawable.Orientation.TOP_BOTTOM,
              new int[] {0x1bc88b30, 0x0b8b754e, 0x008b754e});
      glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
      glow.setGradientRadius(u(34));
      aura.setBackground(glow);
      intro.addView(aura, new LayoutParams(u(76), u(60), Gravity.CENTER));
      aura.setAlpha(0);
      aura.setScaleX(.5f);
      aura.setScaleY(.5f);
      aura.animate().alpha(.7f).scaleX(1.15f).scaleY(1.15f).setDuration(3000).start();
      LinearLayout mark = new LinearLayout(activity);
      mark.setGravity(Gravity.CENTER_VERTICAL);
      mark.setClipChildren(false);
      intro.addView(mark, new LayoutParams(-2, -2, Gravity.CENTER));
      android.view.animation.PathInterpolator ease =
          new android.view.animation.PathInterpolator(.16f, 1, .3f, 1);
      mark.setScaleX(1.2f);
      mark.setScaleY(1.2f);
      mark.animate().scaleX(1).scaleY(1).setInterpolator(ease).setDuration(1900).start();
      String brand = tr("Thuis").toLowerCase(AppLanguage.locale(activity));
      boolean joined =
          Arrays.asList("ar", "fa", "hi", "bn", "ta", "th").contains(AppLanguage.code(activity));
      java.text.BreakIterator letters =
          java.text.BreakIterator.getCharacterInstance(AppLanguage.locale(activity));
      letters.setText(brand);
      int i = 0;
      for (int from = letters.first(), to = joined ? brand.length() : letters.next();
          to != java.text.BreakIterator.DONE;
          from = to, to = joined ? java.text.BreakIterator.DONE : letters.next()) {
        TextView letter = text(brand.substring(from, to), 12, true);
        letter.setTextColor(0xfff8f5ef);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginEnd(-u(.62f));
        mark.addView(letter, lp);
        letter.setTranslationY(u(12));
        letter.setRotation(7);
        letter.setAlpha(0);
        letter
            .animate()
            .alpha(1)
            .translationY(0)
            .rotation(0)
            .setDuration(1150)
            .setStartDelay(160 + 100 * i++)
            .setInterpolator(ease)
            .start();
      }
      View dot = new View(activity);
      dot.setBackground(round(GOLD, u(1)));
      LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(u(1.55f), u(1.55f));
      dp.setMarginStart(u(1.0f));
      mark.addView(dot, dp);
      dot.setTranslationY(u(3.2f));
      dot.setAlpha(0);
      dot.setScaleX(.25f);
      dot.setScaleY(.25f);
      dot.animate()
          .alpha(1)
          .scaleX(1)
          .scaleY(1)
          .setInterpolator(new android.view.animation.OvershootInterpolator(1.0f))
          .setStartDelay(2000)
          .setDuration(240)
          .start();
      timer.postDelayed(
          () -> {
            if (intro == layer) layer.animate().alpha(0).setDuration(500).start();
          },
          3600);
    }
    if (content.display.optBoolean("startupSound", true)) {
      request("playStartupSound", data("cue", "reveal"));
      timer.postDelayed(
          () -> {
            if (intro == layer) request("playStartupSound", data("cue", "dot"));
          },
          2000);
    }
    timer.postDelayed(
        () -> {
          if (intro == layer) dismissIntro();
        },
        4100);
  }

  private void dismissIntro() {
    if (intro != null) {
      intro.animate().cancel();
      overlay.removeView(intro);
      intro = null;
      request("stopStartupSound", new JSONObject());
    }
  }

  String focusTag() {
    return focusKey;
  }

  void sheet(String title, List<String> labels, List<Runnable> commands) {
    android.app.Dialog dialog =
        new android.app.Dialog(activity, android.R.style.Theme_Material_Dialog_NoActionBar);
    ScrollView scroller = new ScrollView(activity);
    LinearLayout panel = new LinearLayout(activity);
    panel.setOrientation(LinearLayout.VERTICAL);
    panel.setPadding(u(2.4f), u(2.5f), u(2.4f), u(2.5f));
    panel.setBackground(round(0xff17191d, u(1)));
    panel.addView(text(title, 2.1f, true));
    for (int i = 0; i < labels.size(); i++) {
      final Runnable action = commands.get(i);
      TextView option =
          button(
              labels.get(i),
              "option/" + i,
              () -> {
                dialog.dismiss();
                action.run();
              });
      option.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
      panel.addView(option, new LinearLayout.LayoutParams(-1, u(4)));
    }
    panel.addView(button(tr("Terug"), "sheet/back", dialog::dismiss));
    scroller.addView(panel);
    dialog.setContentView(scroller);
    dialog.show();
    android.view.Window w = dialog.getWindow();
    w.setBackgroundDrawableResource(android.R.color.transparent);
    w.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
    w.setLayout(u(40), getHeight() - u(3.4f));
    if (panel.getChildCount() > 1) panel.getChildAt(1).requestFocus();
  }

  void libraryFocus(String key) {
    focusKey = key;
    webReturn = true;
  }

  boolean onLibrary() {
    return active && screen.equals("library");
  }
}
