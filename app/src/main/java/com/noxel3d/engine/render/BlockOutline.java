package com.noxel3d.engine.render;

import android.opengl.GLES30;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * Thin dark outline around the block under the crosshair. Uses the vertex-coloured
 * solid program. The 12 cube edges are drawn as lines, slightly larger than the block.
 */
final class BlockOutline {

    private static final float GROW = 0.004f;
    private float r = 0.02f, g = 0.02f, b = 0.02f;
    private static final int FLOATS = 12 * 2 * 9;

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

    /** Draws the outline of block (x, y, z) in colour (cr, cg, cb). The solid program must be in use. */
    void draw(int uMvpLoc, float[] vp, int x, int y, int z, float cr, float cg, float cb) {
        r = cr;
        g = cg;
        b = cb;
        float x0 = x - GROW, x1 = x + 1 + GROW;
        float y0 = y - GROW, y1 = y + 1 + GROW;
        float z0 = z - GROW, z1 = z + 1 + GROW;

        buffer.clear();
        // Corners are numbered by bits: 1 = x, 2 = y, 4 = z. Edges join corners that differ by one bit.
        for (int a = 0; a < 8; a++) {
            for (int b = a + 1; b < 8; b++) {
                if (Integer.bitCount(a ^ b) != 1) continue;
                vertex(coord(a, 1, x0, x1), coord(a, 2, y0, y1), coord(a, 4, z0, z1));
                vertex(coord(b, 1, x0, x1), coord(b, 2, y0, y1), coord(b, 4, z0, z1));
            }
        }
        buffer.flip();

        GLES30.glUniformMatrix4fv(uMvpLoc, 1, false, vp, 0);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo);
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, FLOATS * 4, buffer);
        GLES30.glBindVertexArray(vao);
        GLES30.glDrawArrays(GLES30.GL_LINES, 0, 24);
        GLES30.glBindVertexArray(0);
    }

    private void vertex(float px, float py, float pz) {
        buffer.put(px).put(py).put(pz);
        buffer.put(0f).put(0f).put(0f);
        buffer.put(r).put(g).put(b);
    }

    private static float coord(int corner, int bit, float lo, float hi) {
        return (corner & bit) != 0 ? hi : lo;
    }
}
