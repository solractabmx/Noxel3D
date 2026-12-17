package com.noxel3d.data;

import android.content.Context;
import android.content.SharedPreferences;

/** Player preferences. Stored on the device and shared by every world. */
public final class GameSettings {

    private static final String PREFS = "noxel3d_settings";
    private static final float[] LOOK_SCALE = {0.6f, 1.0f, 1.6f};
    private static final float[] FLY_SCALE = {0.5f, 1.0f, 2.0f};

    private final SharedPreferences prefs;

    public GameSettings(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** 0 Low, 1 Normal, 2 High. */
    public int lookLevel() {
        return Math.max(0, Math.min(2, prefs.getInt("look", 1)));
    }

    public void setLookLevel(int level) {
        prefs.edit().putInt("look", Math.max(0, Math.min(2, level))).apply();
    }

    public float lookScale() {
        return LOOK_SCALE[lookLevel()];
    }

    /** 0 Slow, 1 Normal, 2 Fast. */
    public int flyLevel() {
        return Math.max(0, Math.min(2, prefs.getInt("fly", 1)));
    }

    public void setFlyLevel(int level) {
        prefs.edit().putInt("fly", Math.max(0, Math.min(2, level))).apply();
    }

    public float flyScale() {
        return FLY_SCALE[flyLevel()];
    }

    /** App language: Spanish is the default; English is optional. */
    public String language() {
        String value = prefs.getString("language", "es");
        return "en".equals(value) ? "en" : "es";
    }

    public void setLanguage(String language) {
        prefs.edit().putString("language", "en".equals(language) ? "en" : "es").apply();
    }

    public boolean showFps() {
        return prefs.getBoolean("fps", true);
    }

    public void setShowFps(boolean on) {
        prefs.edit().putBoolean("fps", on).apply();
    }

    /** Lighting: directional light and shading on, or flat shading off. Default on. */
    public boolean lighting() {
        return prefs.getBoolean("lighting", true);
    }

    public void setLighting(boolean on) {
        prefs.edit().putBoolean("lighting", on).apply();
    }

    /** 2 Near, 3 Balanced, 4 Far chunks. */
    public int renderDistance() { int value = prefs.getInt("render_distance", 0);
        return value == 0 ? 0 : Math.max(2, Math.min(4, value)); }
    public void setRenderDistance(int chunks) { prefs.edit().putInt("render_distance", chunks == 0 ? 0 : Math.max(2, Math.min(4, chunks))).apply(); }

    /** Detailed performance overlay is opt-in and remembered across worlds. */
    public boolean showPerformanceMonitor() {
        return prefs.getBoolean("performance_monitor", false);
    }

    public void setShowPerformanceMonitor(boolean show) {
        prefs.edit().putBoolean("performance_monitor", show).apply();
    }

    public boolean haptics() {
        return prefs.getBoolean("haptics", true);
    }

    public void setHaptics(boolean on) {
        prefs.edit().putBoolean("haptics", on).apply();
    }
}
