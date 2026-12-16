package com.noxel3d.content;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * The sound table, read from assets/sounds/sounds.txt. Lines with three words name a file
 * ("material event file"); lines with two words set a value ("name value"). A block's material
 * and an action pick the file; unknown materials fall back to "default".
 */
public final class SoundEffects {

    private static final Map<String, String> FILES = new HashMap<>();
    private static final Set<String> KINDS = new HashSet<>();
    private static final Map<String, Float> SETTINGS = new HashMap<>();

    private SoundEffects() {}

    static synchronized void load(String text) {
        FILES.clear();
        KINDS.clear();
        SETTINGS.clear();
        for (String raw : text.split("\\n")) {
            int hash = raw.indexOf('#');
            String line = (hash >= 0 ? raw.substring(0, hash) : raw).trim();
            if (line.isEmpty()) continue;
            String[] t = line.split("\\s+");
            if (t.length == 2) {
                SETTINGS.put(t[0], Float.parseFloat(t[1]));
            } else if (t.length == 3) {
                FILES.put(t[0] + "/" + t[1], t[2]);
                KINDS.add(t[0]);
            } else {
                throw new IllegalArgumentException("sounds.txt: expected 'name value' or 'material event file', got '" + line + "'");
            }
        }
        if (!KINDS.contains("default")) throw new IllegalStateException("sounds.txt needs a 'default' material");
        for (String key : new String[]{"volume", "idle_after", "step_interval", "bird_min", "bird_max", "wind_volume"}) {
            if (!SETTINGS.containsKey(key)) throw new IllegalStateException("sounds.txt is missing '" + key + "'");
        }
    }

    /** The file to play for a material and an action. Falls back to the default material. */
    public static synchronized String fileFor(String material, String event) {
        String file = FILES.get(material + "/" + event);
        return file != null ? file : FILES.get("default/" + event);
    }

    /** The file for a sound that is not tied to a material, such as "ui click" or "ambient wind". */
    public static synchronized String file(String group, String event) {
        return FILES.get(group + "/" + event);
    }

    public static synchronized boolean hasMaterial(String material) {
        return KINDS.contains(material);
    }

    public static synchronized Set<String> files() {
        return new HashSet<>(FILES.values());
    }

    /** A value from the table, such as "step_interval". */
    public static synchronized float setting(String name) {
        Float v = SETTINGS.get(name);
        if (v == null) throw new IllegalStateException("sounds.txt has no '" + name + "'");
        return v;
    }

    public static float volume() {
        return setting("volume");
    }
}
