package com.noxel3d.content;

import java.util.HashMap;
import java.util.Map;

/** Water settings, read from assets/content/water.txt. Nothing about water is fixed in code. */
public final class WaterSettings {

    private static final Map<String, String> VALUES = new HashMap<>();

    private WaterSettings() {}

    static synchronized void load(String text) {
        VALUES.clear();
        parseInto(text);
    }

    /** Adds the values of another settings file (world.txt) to the table, keeping the water values. */
    static synchronized void loadWorld(String text) {
        parseInto(text);
    }

    private static void parseInto(String text) {
        for (String raw : text.split("\n")) {
            int hash = raw.indexOf('#');
            String line = (hash >= 0 ? raw.substring(0, hash) : raw).trim();
            if (line.isEmpty()) continue;
            String[] tok = line.split("\\s+");
            if (tok.length < 2) throw new IllegalArgumentException("water.txt: no value for '" + tok[0] + "'");
            // The value is every token after the key; any words after it are a mistake in the file.
            StringBuilder value = new StringBuilder();
            for (int i = 1; i < tok.length; i++) {
                if (i > 1) value.append(' ');
                value.append(tok[i]);
            }
            VALUES.put(tok[0], value.toString());
        }
    }

    private static synchronized String raw(String key) {
        String v = VALUES.get(key);
        if (v == null) throw new IllegalStateException("water.txt is missing '" + key + "'");
        return v;
    }

    public static float flowInterval() { return Float.parseFloat(raw("flow_interval")); }
    public static int flowCells() { return Integer.parseInt(raw("flow_cells")); }
    public static float waveHeight() { return Float.parseFloat(raw("wave_height")); }
    public static float waveLength() { return Float.parseFloat(raw("wave_length")); }
    public static float waveSpeed() { return Float.parseFloat(raw("wave_speed")); }
    public static float topAlpha() { return Float.parseFloat(raw("top_alpha")); }
    public static float sideAlpha() { return Float.parseFloat(raw("side_alpha")); }
    public static float specular() { return Float.parseFloat(raw("specular")); }
    public static float buoyancy() { return Float.parseFloat(raw("float_spring")); }
    public static float waterDrag() { return Float.parseFloat(raw("water_drag")); }
    public static float sinkSpeed() { return Float.parseFloat(raw("sink_speed")); }
    public static float floatDepth() { return Float.parseFloat(raw("float_depth")); }

    public static int deepLevel() { return Integer.parseInt(raw("deep_level")); }
    public static int stoneCopperOdds() { return Integer.parseInt(raw("stone_copper_odds")); }
    public static int deepCopperOdds() { return Integer.parseInt(raw("deep_copper_odds")); }

    public static float caveScale() { return Float.parseFloat(raw("cave_scale")); }
    public static float caveY() { return Float.parseFloat(raw("cave_y")); }
    public static float caveWidth() { return Float.parseFloat(raw("cave_width")); }

    public static int oceanDepth() { return Integer.parseInt(raw("ocean_depth")); }
    public static int deepOceanDepth() { return Integer.parseInt(raw("deep_ocean_depth")); }
    public static float oceanScale() { return Float.parseFloat(raw("ocean_scale")); }
    public static float deepOceanStart() { return Float.parseFloat(raw("deep_ocean_start")); }
    public static float deepOceanFull() { return Float.parseFloat(raw("deep_ocean_full")); }

    public static int coalOdds() { return Integer.parseInt(raw("coal_odds")); }

    public static int generatedLevel() { return Integer.parseInt(raw("generated_level")); }
    public static float[] light() { return vector(raw("light")); }
    public static float[] tint() { return colour(raw("tint")); }
    public static float[] underwater() { return colour(raw("underwater")); }

    private static float[] vector(String text) {
        String[] p = text.split("\\s+");
        return new float[]{Float.parseFloat(p[0]), Float.parseFloat(p[1]), Float.parseFloat(p[2])};
    }

    private static float[] colour(String hex) {
        int c = Integer.parseInt(hex, 16);
        return new float[]{((c >> 16) & 0xFF) / 255f, ((c >> 8) & 0xFF) / 255f, (c & 0xFF) / 255f};
    }
}
