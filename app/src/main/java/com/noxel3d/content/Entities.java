package com.noxel3d.content;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Registry of entity kinds. No entities are spawned yet; this is where a future mob or
 * item-entity type is declared, and the spawning code will read from here.
 */
public final class Entities {

    private static final Map<String, EntityDef> BY_KEY = new LinkedHashMap<>();

    private Entities() {}

    public static synchronized void register(EntityDef def) {
        BY_KEY.put(def.key, def);
    }

    public static synchronized EntityDef get(String key) {
        return BY_KEY.get(key);
    }

    public static synchronized List<EntityDef> all() {
        return new ArrayList<>(BY_KEY.values());
    }
}
