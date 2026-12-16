package com.noxel3d.content;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Named block behaviours. A block refers to one by name. */
public final class Behaviours {

    private static final Map<String, BlockBehavior> BY_NAME = new HashMap<>();

    private Behaviours() {}

    public static synchronized void register(String name, BlockBehavior behaviour) {
        BY_NAME.put(name, behaviour);
    }

    /** The behaviour with this name, or {@link BlockBehavior#NONE} if there is none. */
    public static synchronized BlockBehavior of(String name) {
        BlockBehavior b = name == null ? null : BY_NAME.get(name);
        return b == null ? BlockBehavior.NONE : b;
    }

    public static synchronized List<String> names() {
        return new ArrayList<>(BY_NAME.keySet());
    }
}
