package com.noxel3d.engine.render;

import com.noxel3d.engine.model.Mesh;
import com.noxel3d.engine.model.Models;
import com.noxel3d.world.BlockType;

import java.util.HashMap;
import java.util.Map;

/**
 * Connects items to their 3D models. An item uses the model with the same name as itself
 * (the stick uses "stick"), so adding a model to the data file gives that item a 3D shape.
 * Items with no model are drawn as sprites.
 */
public final class ItemModels {

    private static final Map<Byte, float[]> CACHE = new HashMap<>();

    private ItemModels() {}

    public static boolean has(byte type) {
        return Models.has(BlockType.nameOf(type));
    }

    /** Vertex data: 9 floats per vertex, three vertices per triangle. Empty if there is no model. */
    public static synchronized float[] build(byte type) {
        float[] cached = CACHE.get(type);
        if (cached != null) return cached;
        Mesh mesh = Models.get(BlockType.nameOf(type));
        if (mesh == null) return new float[0];
        float[] out = mesh.toArray();
        CACHE.put(type, out);
        return out;
    }

    /** Size of the model when held in the hand. */
    public static float heldScale(byte type) {
        return Models.heldScale(BlockType.nameOf(type));
    }

    /** Size of the model when lying on the ground. */
    public static float dropScale(byte type) {
        return Models.dropScale(BlockType.nameOf(type));
    }
}
