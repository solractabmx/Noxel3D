package com.noxel3d.world;

/** How the day and night cycle runs in a world. */
public enum TimeMode {
    CYCLE("cycle", "Day and night"),
    DAY_ONLY("dayonly", "Day only"),
    NIGHT_ONLY("night", "Night only");

    private final String key;
    private final String label;

    TimeMode(String key, String label) {
        this.key = key;
        this.label = label;
    }

    public String key() {
        return key;
    }

    public String label() {
        return label;
    }

    public static TimeMode fromKey(String key) {
        for (TimeMode m : values()) {
            if (m.key.equals(key)) return m;
        }
        return CYCLE;
    }
}
