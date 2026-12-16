package com.noxel3d.world;

import java.nio.FloatBuffer;

/** Interleaved vertex data produced by ChunkMesher. */
public final class MeshData {

    public final FloatBuffer buffer;
    public final int vertexCount;

    public MeshData(FloatBuffer buffer, int vertexCount) {
        this.buffer = buffer;
        this.vertexCount = vertexCount;
    }
}
