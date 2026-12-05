package nl.thuis.launcher;

import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The first Settings panel can be drawn and operated before starting Chromium. */
final class NativeSettings extends FrameLayout {
  interface Listener {
    void select(String action);
  }

  static final class Menu {
    final JSONArray rows;
    final JSONObject names;

    Menu(InputStream asset) throws IOException, JSONException {
      ByteArrayOutputStream bytes = new ByteArrayOutputStream();
      byte[] buffer = new byte[2048];
      for (int n; (n = asset.read(buffer)) != -1; ) bytes.write(buffer, 0, n);
      JSONObject menu = new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
      rows = menu.getJSONArray("rows");
      names = menu.getJSONObject("names");
    }
  }

  private final NativeHome home;
  private final String language;
  private final Listener listener;
  private final ArrayList<View> buttons = new ArrayList<>();
  private final LinearLayout list;
  private final ScrollView panel;
  private View selected;

  NativeSettings(NativeHome home, Menu menu, String focus, Listener listener) throws JSONException {
    super(home.getContext());
    this.home = home;
    language = AppLanguage.code(getContext());
    this.listener = listener;
    setLayoutDirection(home.getLayoutDirection());
    setClickable(true);
    setBackgroundColor(0x99000000);
    int margin = home.u(1.7f);
    boolean narrow = home.getWidth() > 0 && home.getWidth() * 3 <= home.getHeight() * 4;
    LayoutParams bounds = new LayoutParams(home.u(narrow ? 60 : 38), -1, Gravity.END);
    bounds.setMargins(margin, margin, margin, margin);
    panel = new ScrollView(getContext());
    panel.setVerticalScrollBarEnabled(false);
    panel.setClipToOutline(true);
    panel.setOverScrollMode(OVER_SCROLL_NEVER);
    GradientDrawable background = home.round(0xff08090b, home.u(1));
    background.setStroke(home.u(.06f), 0xff303135);
    panel.setBackground(background);
    addView(panel, bounds);
    list = new LinearLayout(getContext());
    list.setOrientation(LinearLayout.VERTICAL);
    list.setPaddingRelative(home.u(2.3f), home.u(2.5f), home.u(2.3f), home.u(2.5f));
    panel.addView(list);
    String brand = tr("Thuis").toUpperCase(getResources().getConfiguration().getLocales().get(0));
    TextView eyebrow = label(brand, .8f, 0xff8f939b, true);
    eyebrow.setLetterSpacing(.15f);
    addLine(eyebrow, 0);
    TextView title = label(tr("Instellingen"), narrow ? 3f : 2f, NativeHome.WHITE, true);
    title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    if (Build.VERSION.SDK_INT >= 28) {
      title.setAccessibilityHeading(true);
      setAccessibilityPaneTitle(title.getText());
    }
    addLine(title, 1);
    addLine(
        label(tr("Maak Thuis passend voor jou."), narrow ? 1.8f : 1.08f, 0xffa6aab2, false), 1.1f);
    for (int i = 0; i < menu.rows.length(); i++) {
      JSONArray row = menu.rows.getJSONArray(i);
      String action = row.getString(0);
      String value = action.equals("languageSettings") ? menu.names.getString(language) : "›";
      addRow(action, tr(row.getString(1)), tr(row.getString(2)), value, narrow, i == 0);
    }
    TextView close = home.button(tr("Sluiten"), "settings/close", () -> listener.select("close"));
    close.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
    close.setMinHeight(home.u(3));
    addButton(close, "close");
    addLine(close, 1.1f);
    for (int i = 0; i < buttons.size(); i++) {
      View button = buttons.get(i);
      button.setNextFocusUpId(buttons.get(Math.max(0, i - 1)).getId());
      button.setNextFocusDownId(buttons.get(Math.min(buttons.size() - 1, i + 1)).getId());
      button.setNextFocusLeftId(button.getId());
      button.setNextFocusRightId(button.getId());
    }
    selected = findViewWithTag("settings/" + focus);
    if (selected == null) selected = buttons.get(0);
  }

  private String tr(String key) {
    return AppLanguage.inLanguage(getContext(), language, key);
  }

  private TextView label(String value, float size, int color, boolean medium) {
    TextView text = home.text(value, size, medium);
    text.setMaxLines(Integer.MAX_VALUE);
    text.setEllipsize(null);
    text.setTextColor(color);
    return text;
  }

  private void addLine(View child, float gap) {
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
    if (gap > 0) lp.topMargin = home.u(gap);
    list.addView(child, lp);
  }

  private void addButton(View button, String action) {
    button.setId(View.generateViewId());
    button.setTag("settings/" + action);
    button.setFocusable(true);
    button.setFocusableInTouchMode(true);
    button.setOnClickListener(
        v -> {
          selected = v;
          listener.select(action);
        });
    buttons.add(button);
  }

  private void addRow(
      String action, String name, String description, String value, boolean narrow, boolean first) {
    FrameLayout row = new FrameLayout(getContext());
    row.setMinimumHeight(home.u(narrow ? 6 : 4.2f));
    addButton(row, action);
    LinearLayout body = new LinearLayout(getContext());
    body.setGravity(Gravity.CENTER_VERTICAL);
    body.setPaddingRelative(home.u(.7f), home.u(.7f), home.u(.7f), home.u(.7f));
    row.addView(body, new LayoutParams(-1, -2, Gravity.CENTER_VERTICAL));
    LinearLayout copy = new LinearLayout(getContext());
    copy.setOrientation(LinearLayout.VERTICAL);
    body.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
    TextView title = label(name, narrow ? 1.8f : 1.15f, 0xffd4d6db, false);
    TextView detail = label(description, narrow ? 1.4f : .87f, 0xff91969f, false);
    copy.addView(title);
    detail.setPadding(0, home.u(.28f), 0, 0);
    copy.addView(detail);
    TextView end = label(value, .95f, 0xff969ca5, false);
    end.setMaxLines(1);
    end.setMaxWidth(home.u(11));
    end.setEllipsize(TextUtils.TruncateAt.END);
    end.setPaddingRelative(home.u(.65f), 0, 0, 0);
    body.addView(end);
    row.setContentDescription(name + ", " + description + (value.equals("›") ? "" : ", " + value));
    body.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    View stripe = new View(getContext());
    stripe.setBackground(home.round(Color.WHITE, home.u(.14f)));
    stripe.setVisibility(INVISIBLE);
    row.addView(
        stripe,
        new LayoutParams(home.u(.14f), home.u(2.6f), Gravity.START | Gravity.CENTER_VERTICAL));
    row.setOnFocusChangeListener(
        (v, on) -> {
          if (on) selected = v;
          stripe.setVisibility(on ? VISIBLE : INVISIBLE);
          row.setBackground(on ? home.round(0xff141517, home.u(.5f)) : null);
          title.setTextColor(on ? Color.WHITE : 0xffd4d6db);
          detail.setTextColor(on ? 0xffb8bec8 : 0xff91969f);
        });
    addLine(row, first ? 1.5f : .15f);
  }

  String selectedAction() {
    return ((String) selected.getTag()).substring("settings/".length());
  }

  void show(boolean animate) {
    setVisibility(VISIBLE);
    selected.requestFocus();
    if (animate && home.motion()) {
      panel.setTranslationX(home.u(1.1f) * (getLayoutDirection() == LAYOUT_DIRECTION_RTL ? -1 : 1));
      panel
          .animate()
          .translationX(0)
          .setDuration(230)
          .setInterpolator(new PathInterpolator(.2f, .7f, .2f, 1f))
          .start();
    }
  }
}
