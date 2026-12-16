package com.noxel3d.engine.render;

import android.opengl.GLES30;
import android.opengl.Matrix;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * A glowing sun that follows the time of day. The disc is a camera-facing quad placed
 * far away in the sun's direction, so it stays in the sky and never moves with the player.
 * Drawn first, with depth testing off, so the world covers it.
 */
final class SunRenderer {

    private static final float DISTANCE = 180f;
    private static final float SIZE = 22f;

    private final float[] mvp = new float[16];
    private final FloatBuffer buffer = ByteBuffer.allocateDirect(6 * 5 * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer();
    private ShaderProgram program;
    private int uMvp;
    private int uAlpha;
    private int vao;
    private int vbo;

    /** Quad corners in disc space, which double as texture coordinates. */
    private static final float[][] QUAD = {
            {-1, -1}, {1, -1}, {1, 1}, {-1, -1}, {1, 1}, {-1, 1}
    };

    void init() {
        program = new ShaderProgram(Shaders.SUN_VERTEX, Shaders.SUN_FRAGMENT);
        uMvp = program.uniform("uMvp");
        uAlpha = program.uniform("uAlpha");

        int[] ids = new int[2];
        GLES30.glGenVertexArrays(1, ids, 0);
        GLES30.glGenBuffers(1, ids, 1);
        vao = ids[0];
        vbo = ids[1];

        GLES30.glBindVertexArray(vao);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo);
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, 6 * 5 * 4, null, GLES30.GL_DYNAMIC_DRAW);
        int stride = 5 * 4;
        GLES30.glEnableVertexAttribArray(0);
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0);
        GLES30.glEnableVertexAttribArray(1);
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, stride, 3 * 4);
        GLES30.glBindVertexArray(0);
    }

    /**
     * (dirX, dirY, dirZ) is the unit direction to the sun. brightness 0..1 fades it at night.
     */
    void draw(float[] projection, float[] view, float camX, float camY, float camZ,
              float dirX, float dirY, float dirZ, float brightness) {
        if (brightness <= 0.01f || dirY < -0.2f) return;

        // Camera right and up vectors in world space (rows of the view rotation).
        float rx = view[0], ry = view[4], rz = view[8];
        float ux = view[1], uy = view[5], uz = view[9];

        float cx = camX + dirX * DISTANCE;
        float cy = camY + dirY * DISTANCE;
        float cz = camZ + dirZ * DISTANCE;

        buffer.clear();
        for (float[] q : QUAD) {
            float a = q[0] * SIZE;
            float b = q[1] * SIZE;
            buffer.put(cx + rx * a + ux * b);
            buffer.put(cy + ry * a + uy * b);
            buffer.put(cz + rz * a + uz * b);
            buffer.put(q[0]);
            buffer.put(q[1]);
        }
        buffer.flip();

        Matrix.multiplyMM(mvp, 0, projection, 0, view, 0);

        GLES30.glDisable(GLES30.GL_DEPTH_TEST);
        GLES30.glEnable(GLES30.GL_BLEND);
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA);

        program.use();
        GLES30.glUniformMatrix4fv(uMvp, 1, false, mvp, 0);
        GLES30.glUniform1f(uAlpha, brightness);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo);
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, 6 * 5 * 4, buffer);
        GLES30.glBindVertexArray(vao);
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 6);
        GLES30.glBindVertexArray(0);

        GLES30.glDisable(GLES30.GL_BLEND);
        GLES30.glEnable(GLES30.GL_DEPTH_TEST);
    }
}
