package com.noxel3d.engine.render;

import android.opengl.GLES30;

import com.noxel3d.world.BlockType;
import com.noxel3d.world.ChunkMesher;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * Draws one cube with block textures, scaled and tinted. Used for the highlight, the
 * break animation, and dropped items.
 */
final class BlockOverlay {

    private static final int VERTICES = 36;
    /** Room for the largest item model (the blueberry cluster). */
    private static final int MAX_VERTICES = 1500;
    private static final int BYTES = MAX_VERTICES * ChunkMesher.FLOATS_PER_VERTEX * 4;

    private final FloatBuffer buffer = ByteBuffer.allocateDirect(BYTES)
            .order(ByteOrder.nativeOrder()).asFloatBuffer();
    private int vao;
    private int vbo;

    void init() {
        int[] ids = new int[2];
        GLES30.glGenVertexArrays(1, ids, 0);
        GLES30.glGenBuffers(1, ids, 1);
        vao = ids[0];
        vbo = ids[1];

        GLES30.glBindVertexArray(vao);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo);
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, BYTES, null, GLES30.GL_DYNAMIC_DRAW);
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

    /** Draws the block at (x, y, z), centred in that cell. */
    void draw(int tintLoc, byte type, int x, int y, int z, float scale, float tint) {
        drawAt(tintLoc, type, x + 0.5f, y + 0.5f, z + 0.5f, scale, tint);
    }

    /**
     * Draws a flat item (a stick, a berry) as a sprite centred on (cx, cy, cz). It faces
     * the camera along z; with both, a second sprite along x makes a cross.
     */
    void drawSprite(int tintLoc, byte type, float cx, float cy, float cz, float size, boolean both) {
        drawSprite(tintLoc, type, cx, cy, cz, size, both, 1f);
    }

    void drawSprite(int tintLoc, byte type, float cx, float cy, float cz, float size, boolean both, float tint) {
        float h = 0.5f * size;
        float tileU = BlockType.tileFor(type, 0) * (1f / BlockType.ATLAS_TILES);
        buffer.clear();
        putSpriteZ(cx, cy, cz, h, tileU);
        if (both) putSpriteX(cx, cy, cz, h, tileU);
        buffer.flip();

        GLES30.glUniform3f(tintLoc, tint, tint, tint);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo);
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, buffer.remaining() * 4, buffer);
        GLES30.glBindVertexArray(vao);
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, both ? 12 : 6);
        GLES30.glBindVertexArray(0);
    }

    private void putSpriteZ(float cx, float cy, float cz, float h, float tileU) {
        float[][] p = {{cx - h, cy - h, cz}, {cx + h, cy - h, cz}, {cx + h, cy + h, cz}, {cx - h, cy + h, cz}};
        putQuad(p, 0f, 0f, 1f, tileU);
    }

    private void putSpriteX(float cx, float cy, float cz, float h, float tileU) {
        float[][] p = {{cx, cy - h, cz - h}, {cx, cy - h, cz + h}, {cx, cy + h, cz + h}, {cx, cy + h, cz - h}};
        putQuad(p, 1f, 0f, 0f, tileU);
    }

    private void putQuad(float[][] p, float nx, float ny, float nz, float tileU) {
        float[][] uv = {{0f, 1f}, {1f, 1f}, {1f, 0f}, {0f, 0f}};
        for (int idx : ChunkMesher.QUAD_ORDER) {
            buffer.put(p[idx][0]).put(p[idx][1]).put(p[idx][2]);
            buffer.put(nx).put(ny).put(nz);
            buffer.put(uv[idx][0]).put(uv[idx][1]).put(tileU);
        }
    }

    /** Draws a 3D item model (see ItemModels) centred on (cx, cy, cz), scaled by size. */
    void drawModel(int tintLoc, byte type, float cx, float cy, float cz, float size) {
        float[] src = ItemModels.build(type);
        int stride = ChunkMesher.FLOATS_PER_VERTEX;
        int count = src.length / stride;
        buffer.clear();
        for (int i = 0; i < count; i++) {
            int o = i * stride;
            buffer.put(cx + src[o] * size).put(cy + src[o + 1] * size).put(cz + src[o + 2] * size);
            buffer.put(src[o + 3]).put(src[o + 4]).put(src[o + 5]);
            // The shader expects the tile as a fraction of the atlas width.
            buffer.put(src[o + 6]).put(src[o + 7]).put(src[o + 8] / BlockType.ATLAS_TILES);
        }
        buffer.flip();

        GLES30.glUniform3f(tintLoc, 1f, 1f, 1f);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo);
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, buffer.remaining() * 4, buffer);
        GLES30.glBindVertexArray(vao);
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, count);
        GLES30.glBindVertexArray(0);
    }

    /** Draws a cube centred on (cx, cy, cz). */
    void drawAt(int tintLoc, byte type, float cx, float cy, float cz, float scale, float tint) {
        float half = 0.5f * scale;
        float minX = cx - half, maxX = cx + half;
        float minY = cy - half, maxY = cy + half;
        float minZ = cz - half, maxZ = cz + half;

        buffer.clear();
        for (int f = 0; f < 6; f++) {
            int[] n = ChunkMesher.NORMALS[f];
            float tileU = BlockType.tileFor(type, f) * (1f / BlockType.ATLAS_TILES);
            for (int idx : ChunkMesher.QUAD_ORDER) {
                float[] c = ChunkMesher.CORNERS[f][idx];

                float u, v;
                if (n[1] != 0) {
                    u = c[0];
                    v = c[2];
                } else if (n[0] != 0) {
                    u = c[2];
                    v = 1f - c[1];
                } else {
                    u = 1f - c[0];
                    v = 1f - c[1];
                }

                buffer.put(minX + c[0] * (maxX - minX));
                buffer.put(minY + c[1] * (maxY - minY));
                buffer.put(minZ + c[2] * (maxZ - minZ));
                buffer.put(n[0]);
                buffer.put(n[1]);
                buffer.put(n[2]);
                buffer.put(u);
                buffer.put(v);
                buffer.put(tileU);
            }
        }
        buffer.flip();

        GLES30.glUniform3f(tintLoc, tint, tint, tint);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo);
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, buffer.remaining() * 4, buffer);
        GLES30.glBindVertexArray(vao);
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, VERTICES);
        GLES30.glBindVertexArray(0);
    }
}
