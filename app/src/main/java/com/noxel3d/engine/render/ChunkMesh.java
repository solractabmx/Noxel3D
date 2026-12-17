package com.noxel3d.engine.render;

import android.opengl.GLES30;

import com.noxel3d.world.ChunkMesher;
import com.noxel3d.world.MeshData;

/** GPU buffers for one chunk. Create and delete on the GL thread. */
final class ChunkMesh {

    final int cx;
    final int cz;
    final int lodLevel;
    final int requestedLodLevel;
    private final int vao;
    private final int vbo;
    private final int vertexCount;

    ChunkMesh(MeshData mesh, int cx, int cz) {
        this(mesh, cx, cz, 0, 0);
    }

    ChunkMesh(MeshData mesh, int cx, int cz, int lodLevel) {
        this(mesh, cx, cz, lodLevel, lodLevel);
    }

    ChunkMesh(MeshData mesh, int cx, int cz, int lodLevel, int requestedLodLevel) {
        this.cx = cx;
        this.cz = cz;
        this.lodLevel = lodLevel;
        this.requestedLodLevel = requestedLodLevel;
        this.vertexCount = mesh.vertexCount;

        int[] ids = new int[2];
        GLES30.glGenVertexArrays(1, ids, 0);
        GLES30.glGenBuffers(1, ids, 1);
        vao = ids[0];
        vbo = ids[1];

        GLES30.glBindVertexArray(vao);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo);
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, mesh.buffer.limit() * 4, mesh.buffer, GLES30.GL_STATIC_DRAW);

        int stride = ChunkMesher.FLOATS_PER_VERTEX * 4;
        GLES30.glEnableVertexAttribArray(0);
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0);
        GLES30.glEnableVertexAttribArray(1);
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 3 * 4);
        GLES30.glEnableVertexAttribArray(2);
        GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, stride, 6 * 4);
        GLES30.glEnableVertexAttribArray(3);
        GLES30.glVertexAttribPointer(3, 1, GLES30.GL_FLOAT, false, stride, 8 * 4);
        GLES30.glBindVertexArray(0);
    }

    int vertexCount() { return vertexCount; }

    long gpuBytes() {
        return (long) vertexCount * ChunkMesher.FLOATS_PER_VERTEX * 4L;
    }

    void draw() {
        if (vertexCount == 0) return;
        GLES30.glBindVertexArray(vao);
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, vertexCount);
        GLES30.glBindVertexArray(0);
    }

    void delete() {
        GLES30.glDeleteVertexArrays(1, new int[]{vao}, 0);
        GLES30.glDeleteBuffers(1, new int[]{vbo}, 0);
    }
}
