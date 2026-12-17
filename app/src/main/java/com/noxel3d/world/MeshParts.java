package com.noxel3d.world;

/** CPU-side separated visual layers for one chunk. */
public final class MeshParts {
    public final MeshData terrain;
    public final MeshData objects;

    public MeshParts(MeshData terrain, MeshData objects) {
        if (terrain == null || objects == null) {
            throw new IllegalArgumentException("Mesh layers cannot be null");
        }
        this.terrain = terrain;
        this.objects = objects;
    }
}
