package nl.thuis.launcher;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.View;
import org.json.JSONObject;

/** Visual preferences only. Android owns the window size and display mode. */
final class AppearanceSettings {
    private final Activity activity;
    private final SharedPreferences prefs;
    private final Runnable changed;

    AppearanceSettings(Activity activity, Runnable changed) {
        this.activity = activity;
        this.changed = changed;
        prefs = activity.getSharedPreferences("thuis", Context.MODE_PRIVATE);
        // Discard the old experimental choice on upgrade. It is never applied.
        prefs.edit().remove("uiResolution").apply();
    }

    void saveOptions(JSONObject options) {
        SharedPreferences.Editor edit = prefs.edit();
        for (String key : new String[]{"memorySaving", "animations", "startupSound", "previews", "previewSound"})
            if (options.opt(key) instanceof Boolean) edit.putBoolean(key, options.optBoolean(key));
        edit.apply();
        changed.run();
    }

    JSONObject snapshot(View view) {
        JSONObject out = new JSONObject();
        try {
            DisplayMetrics metrics = activity.getResources().getDisplayMetrics();
            int width = view != null && view.getWidth() > 0 ? view.getWidth() : metrics.widthPixels;
            int height = view != null && view.getHeight() > 0 ? view.getHeight() : metrics.heightPixels;
            boolean systemLowRam = ((ActivityManager)activity.getSystemService(Context.ACTIVITY_SERVICE)).isLowRamDevice();
            boolean saving = prefs.getBoolean("memorySaving", systemLowRam);
            out.put("uiWidth", width); out.put("uiHeight", height);
            out.put("artWidth", ImagePolicy.imageWidth(width, height, saving));
            out.put("lowRam", saving); out.put("memorySaving", saving);
            out.put("animations", prefs.getBoolean("animations", true));
            out.put("startupSound", prefs.getBoolean("startupSound", true));
            out.put("previews", prefs.getBoolean("previews", true));
            out.put("previewSound", prefs.getBoolean("previewSound", true));
            out.put("systemReducedMotion", Settings.Global.getFloat(activity.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f);
        } catch (Exception ignored) { }
        return out;
    }
}
