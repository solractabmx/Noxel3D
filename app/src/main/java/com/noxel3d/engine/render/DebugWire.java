package com.noxel3d.engine.render;

import android.opengl.GLES30;

import com.noxel3d.world.World;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.List;

/**
 * Debug wireframe: the edges of every loaded chunk, yellow, and the chunk you stand in,
 * cyan. Uses the vertex-coloured solid program. The solid program must be in use.
 */
final class DebugWire {

    private static final int MAX_CHUNKS = 128;
    private static final int VERTS_PER_CHUNK = 24;
    private static final int FLOATS = MAX_CHUNKS * VERTS_PER_CHUNK * 9;

    private final FloatBuffer buffer = ByteBuffer.allocateDirect(FLOATS * 4)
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
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, FLOATS * 4, null, GLES30.GL_DYNAMIC_DRAW);
        int stride = 9 * 4;
        GLES30.glEnableVertexAttribArray(0);
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0);
        GLES30.glEnableVertexAttribArray(1);
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 3 * 4);
        GLES30.glEnableVertexAttribArray(2);
        GLES30.glVertexAttribPointer(2, 3, GLES30.GL_FLOAT, false, stride, 6 * 4);
        GLES30.glBindVertexArray(0);
    }

    void draw(int uMvpLoc, float[] vp, List<int[]> chunks, int pcx, int pcz) {
        buffer.clear();
        int count = 0;
        for (int[] c : chunks) {
            if (count / VERTS_PER_CHUNK >= MAX_CHUNKS) break;
            boolean here = c[0] == pcx && c[1] == pcz;
            float r = here ? 0.2f : 1f;
            float g = here ? 1f : 0.9f;
            float b = here ? 1f : 0.2f;
            float x0 = c[0] * World.CHUNK_SIZE;
            float x1 = x0 + World.CHUNK_SIZE;
            float z0 = c[1] * World.CHUNK_SIZE;
            float z1 = z0 + World.CHUNK_SIZE;
            float y0 = 0f;
            float y1 = World.MAX_Y + 1;

            // Bottom and top rectangles, and the four vertical corners.
            edge(x0, y0, z0, x1, y0, z0, r, g, b); count += 2;
            edge(x1, y0, z0, x1, y0, z1, r, g, b); count += 2;
            edge(x1, y0, z1, x0, y0, z1, r, g, b); count += 2;
            edge(x0, y0, z1, x0, y0, z0, r, g, b); count += 2;
            edge(x0, y1, z0, x1, y1, z0, r, g, b); count += 2;
            edge(x1, y1, z0, x1, y1, z1, r, g, b); count += 2;
            edge(x1, y1, z1, x0, y1, z1, r, g, b); count += 2;
            edge(x0, y1, z1, x0, y1, z0, r, g, b); count += 2;
            edge(x0, y0, z0, x0, y1, z0, r, g, b); count += 2;
            edge(x1, y0, z0, x1, y1, z0, r, g, b); count += 2;
            edge(x1, y0, z1, x1, y1, z1, r, g, b); count += 2;
            edge(x0, y0, z1, x0, y1, z1, r, g, b); count += 2;
        }
        buffer.flip();

        GLES30.glUniformMatrix4fv(uMvpLoc, 1, false, vp, 0);
        GLES30.glDisable(GLES30.GL_CULL_FACE);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo);
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, buffer.remaining() * 4, buffer);
        GLES30.glBindVertexArray(vao);
        GLES30.glDrawArrays(GLES30.GL_LINES, 0, count);
        GLES30.glBindVertexArray(0);
    }

    private void edge(float ax, float ay, float az, float bx, float by, float bz,
                      float r, float g, float b) {
        put(ax, ay, az, r, g, b);
        put(bx, by, bz, r, g, b);
    }

    private void put(float x, float y, float z, float r, float g, float b) {
        buffer.put(x).put(y).put(z);
        buffer.put(0f).put(0f).put(0f);
        buffer.put(r).put(g).put(b);
    }
}
