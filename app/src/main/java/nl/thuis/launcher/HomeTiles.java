package nl.thuis.launcher;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import androidx.recyclerview.widget.RecyclerView;
import java.util.List;
import org.json.JSONObject;

/** A tile owns its focus border, scaled artwork, accessible label and remote events. */
final class HomeTiles extends RecyclerView.Adapter<HomeTiles.Tile> {
  enum Shape {
    APP,
    LANDSCAPE,
    POSTER
  }

  private final NativeHome home;
  final String row;
  final Shape shape;
  final List<JSONObject> items;
  private final int width, height;

  HomeTiles(
      NativeHome home, String row, Shape shape, List<JSONObject> items, int width, int height) {
    this.home = home;
    this.row = row;
    this.shape = shape;
    this.items = items;
    this.width = width;
    this.height = height;
  }

  @Override
  public int getItemCount() {
    return items.size();
  }

  @Override
  public Tile onCreateViewHolder(ViewGroup parent, int type) {
    return new Tile();
  }

  @Override
  public void onBindViewHolder(Tile tile, int position) {
    tile.bind(items.get(position));
  }

  @Override
  public void onViewRecycled(Tile tile) {
    tile.itemView.animate().cancel();
    tile.itemView.setScaleX(1);
    tile.itemView.setScaleY(1);
    home.art.clear(tile.image);
  }

  final class Tile extends RecyclerView.ViewHolder {
    private final LinearLayout box;
    private final FrameLayout picture;
    final ImageView image;
    private final ImageView badge;
    private final TextView title, info, fallback, flag;
    private final View progress;
    private JSONObject item;

    Tile() {
      super(new LinearLayout(home.activity));
      box = (LinearLayout) itemView;
      int gap = home.u(shape == Shape.APP ? .65f : .58f);
      RecyclerView.LayoutParams layout = new RecyclerView.LayoutParams(width, height);
      layout.setMargins(gap, home.u(.32f), gap, home.u(.35f));
      box.setLayoutParams(layout);
      box.setFocusable(true);
      box.setFocusableInTouchMode(true);
      box.setOrientation(LinearLayout.VERTICAL);
      box.setGravity(shape == Shape.LANDSCAPE ? Gravity.START : Gravity.CENTER_HORIZONTAL);
      box.setClipChildren(false);
      boolean app = shape == Shape.APP;
      int iw = app ? home.u(row.equals("allApps") ? 5.9f : 4.95f) : width;
      int ih = app ? iw : shape == Shape.POSTER ? Math.round(iw * 1.5f) : iw * 9 / 16;
      picture = new FrameLayout(home.activity);
      float radius = app ? iw / 2f : home.u(.75f);
      picture.setBackground(home.round(0xff25272b, radius));
      picture.setClipToOutline(true);
      box.addView(picture, new LinearLayout.LayoutParams(iw, ih));
      fallback = home.text("", app ? 2 : 1.15f, true);
      fallback.setGravity(Gravity.CENTER);
      picture.addView(fallback, new FrameLayout.LayoutParams(-1, -1));
      image = new ImageView(home.activity);
      image.setScaleType(app ? ImageView.ScaleType.FIT_CENTER : ImageView.ScaleType.CENTER_CROP);
      picture.addView(image, new FrameLayout.LayoutParams(-1, -1));
      badge = new ImageView(home.activity);
      badge.setScaleType(ImageView.ScaleType.FIT_CENTER);
      FrameLayout.LayoutParams bp =
          new FrameLayout.LayoutParams(home.u(1.05f), home.u(1.05f), Gravity.TOP | Gravity.START);
      bp.setMarginStart(home.u(.48f));
      bp.topMargin = home.u(.4f);
      picture.addView(badge, bp);
      flag = home.text("", .76f, true);
      flag.setPadding(home.u(.32f), 0, home.u(.32f), 0);
      flag.setBackground(home.round(0xcc15171b, home.u(.24f)));
      picture.addView(flag, bp);
      progress = new View(home.activity);
      progress.setBackgroundColor(NativeHome.GOLD);
      picture.addView(
          progress, new FrameLayout.LayoutParams(1, home.u(.22f), Gravity.BOTTOM | Gravity.START));
      title = home.text("", app ? .88f : shape == Shape.POSTER ? 1.18f : 1.06f, !app);
      title.setMaxLines(1);
      title.setGravity(app || shape == Shape.POSTER ? Gravity.CENTER : Gravity.START);
      box.addView(title, new LinearLayout.LayoutParams(-1, -2));
      info = home.text("", .84f, false);
      info.setTextColor(NativeHome.MUTED);
      if (shape == Shape.POSTER) info.setGravity(Gravity.CENTER);
      if (!app) box.addView(info, new LinearLayout.LayoutParams(-1, -2));
      GradientDrawable stroke = home.round(Color.TRANSPARENT, radius);
      stroke.setStroke(Math.max(2, home.u(.20f)), Color.WHITE);
      StateListDrawable state = new StateListDrawable();
      state.addState(new int[] {android.R.attr.state_focused}, stroke);
      picture.setDuplicateParentStateEnabled(true);
      picture.setForeground(state);
      box.setOnFocusChangeListener(
          (v, focused) -> {
            box.animate().cancel();
            float factor = focused && home.motion() ? 1.025f : 1f;
            if (home.motion()) box.animate().scaleX(factor).scaleY(factor).setDuration(125).start();
            else {
              box.setScaleX(factor);
              box.setScaleY(factor);
            }
            if (focused && item != null) home.tileFocused(row, item);
          });
      box.setOnClickListener(
          v -> {
            if (item != null) home.tileOpened(row, item);
          });
      if (app)
        box.setOnLongClickListener(
            v -> {
              if (item != null) home.moveApp(row, item);
              return true;
            });
    }

    void bind(JSONObject value) {
      item = value;
      String name = HomeContent.first(item, "title", "name");
      title.setText(name);
      fallback.setText(shape == Shape.APP && !name.isEmpty() ? name.substring(0, 1) : name);
      String key = HomeContent.tileId(row, item);
      if (shape == Shape.APP) {
        boolean store = key.equals("com.android.vending");
        picture.setBackground(
            home.round(store ? 0xfff5f6f8 : 0xff25272b, picture.getLayoutParams().width / 2f));
        int pad = store ? Math.round(picture.getLayoutParams().width * .15f) : 0;
        image.setPadding(pad, pad, pad, pad);
      }
      box.setTag(row + "/" + key);
      String url =
          shape == Shape.APP
              ? item.optString("icon")
              : shape == Shape.POSTER
                  ? HomeContent.first(item, "posterArt", "cardArt", "art", "thumb")
                  : HomeContent.first(item, "cardArt", "art", "artFallback", "thumbnail", "thumb");
      image.setScaleType(
          shape == Shape.APP || shape == Shape.POSTER && !item.has("posterArt")
              ? ImageView.ScaleType.FIT_CENTER
              : ImageView.ScaleType.CENTER_CROP);
      home.art.show(image, url, shape == Shape.APP ? 128 : Math.min(480, width));
      String sub =
          (row.equals("now") || row.equals("today"))
              ? item.optString("channelTitle")
                  + " · "
                  + home.time(item.optLong("start"))
                  + " – "
                  + home.time(item.optLong("end"))
              : HomeContent.first(item, "subtitle", "channelTitle", "year");
      info.setText(sub);
      box.setContentDescription(sub.isEmpty() ? name : name + ", " + sub);
      int icon = home.providerIcon(item.optString("provider"));
      badge.setVisibility(icon == 0 || shape == Shape.APP ? View.GONE : View.VISIBLE);
      if (icon != 0) badge.setImageResource(icon);
      boolean tv = row.equals("now") || row.equals("today");
      flag.setVisibility(tv || item.optBoolean("watched") ? View.VISIBLE : View.GONE);
      if (tv || item.optBoolean("watched")) {
        flag.setText(
            tv ? (row.equals("now") ? home.tr("LIVE") : home.time(item.optLong("start"))) : "✓");
        FrameLayout.LayoutParams fp = (FrameLayout.LayoutParams) flag.getLayoutParams();
        fp.width = -2;
        fp.height = -2;
        flag.setLayoutParams(fp);
      }
      double fraction =
          row.equals("now")
              ? (System.currentTimeMillis() - item.optLong("start"))
                  / (double) Math.max(1, item.optLong("end") - item.optLong("start"))
              : row.equals("continue")
                  ? item.optDouble("viewOffset", 0) / Math.max(1, item.optDouble("duration", 0))
                  : 0;
      progress.setVisibility(fraction > 0 ? View.VISIBLE : View.GONE);
      if (fraction > 0) {
        FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) progress.getLayoutParams();
        p.width = (int) (width * Math.min(1, fraction));
        progress.setLayoutParams(p);
      }
    }
  }
}
