package com.noxel3d.world;

/** How a world's terrain is generated. */
public enum WorldMode {
    FLAT("flat"),
    TERRAIN("terrain");

    private final String key;

    WorldMode(String key) {
        this.key = key;
    }

    public String key() {
        return key;
    }

    public static WorldMode fromKey(String key) {
        for (WorldMode m : values()) {
            if (m.key.equals(key)) return m;
        }
        return FLAT;
    }
}
