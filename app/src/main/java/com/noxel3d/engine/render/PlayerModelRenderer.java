package com.noxel3d.engine.render;

import android.opengl.GLES30;
import android.opengl.Matrix;

import com.noxel3d.net.Protocol;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;

/** Draws other players as blocky figures. Feet at y, facing -Z at yaw 0. */
final class PlayerModelRenderer {

    private static final float[][] SHIRTS = {
            {0.85f, 0.25f, 0.25f},
            {0.25f, 0.55f, 0.90f},
            {0.30f, 0.80f, 0.35f},
            {0.95f, 0.75f, 0.20f},
            {0.70f, 0.35f, 0.85f},
            {0.20f, 0.75f, 0.75f},
    };
    private static final float[] SKIN = {0.90f, 0.72f, 0.55f};
    private static final float[] PANTS = {0.20f, 0.22f, 0.35f};
    private static final float[] SHOE = {0.14f, 0.12f, 0.12f};
    private static final float[] BELT = {0.22f, 0.15f, 0.09f};
    private static final float[] HAIR = {0.28f, 0.18f, 0.10f};
    private static final float[] EYE = {0.10f, 0.10f, 0.14f};
    private static final float[] MOUTH = {0.55f, 0.25f, 0.25f};

    private final int[] vaos = new int[SHIRTS.length];
    private final int[] vbos = new int[SHIRTS.length];
    private final int[] counts = new int[SHIRTS.length];
    private final float[] model = new float[16];
    private final float[] mvp = new float[16];

    void init() {
        for (int c = 0; c < SHIRTS.length; c++) {
            float[] shirt = SHIRTS[c];
            List<Float> v = new ArrayList<>();
            // legs and shoes
            box(v, -0.24f, 0.12f, -0.12f, -0.01f, 0.75f, 0.12f, PANTS);
            box(v, 0.01f, 0.12f, -0.12f, 0.24f, 0.75f, 0.12f, PANTS);
            box(v, -0.25f, 0f, -0.14f, -0.01f, 0.12f, 0.15f, SHOE);
            box(v, 0.01f, 0f, -0.14f, 0.25f, 0.12f, 0.15f, SHOE);
            // belt
            box(v, -0.255f, 0.72f, -0.135f, 0.255f, 0.78f, 0.135f, BELT);
            // torso
            box(v, -0.25f, 0.75f, -0.13f, 0.25f, 1.40f, 0.13f, shirt);
            // arms: sleeves, then hands
            box(v, -0.45f, 0.80f, -0.10f, -0.25f, 1.40f, 0.10f, shirt);
            box(v, 0.25f, 0.80f, -0.10f, 0.45f, 1.40f, 0.10f, shirt);
            box(v, -0.45f, 0.60f, -0.10f, -0.25f, 0.80f, 0.10f, SKIN);
            box(v, 0.25f, 0.60f, -0.10f, 0.45f, 0.80f, 0.10f, SKIN);
            // head, with hair on top and a face on the front (-Z)
            box(v, -0.25f, 1.40f, -0.25f, 0.25f, 1.85f, 0.25f, SKIN);
            box(v, -0.27f, 1.72f, -0.27f, 0.27f, 1.87f, 0.27f, HAIR);
            box(v, -0.15f, 1.52f, -0.258f, -0.07f, 1.62f, -0.25f, EYE);
            box(v, 0.07f, 1.52f, -0.258f, 0.15f, 1.62f, -0.25f, EYE);
            box(v, -0.08f, 1.42f, -0.258f, 0.08f, 1.46f, -0.25f, MOUTH);

            float[] data = new float[v.size()];
            for (int i = 0; i < data.length; i++) data[i] = v.get(i);
            counts[c] = data.length / 9;

            FloatBuffer fb = ByteBuffer.allocateDirect(data.length * 4)
                    .order(ByteOrder.nativeOrder()).asFloatBuffer();
            fb.put(data);
            fb.position(0);

            int[] ids = new int[2];
            GLES30.glGenVertexArrays(1, ids, 0);
            GLES30.glGenBuffers(1, ids, 1);
            vaos[c] = ids[0];
            vbos[c] = ids[1];

            GLES30.glBindVertexArray(vaos[c]);
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbos[c]);
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.length * 4, fb, GLES30.GL_STATIC_DRAW);
            int stride = 9 * 4;
            GLES30.glEnableVertexAttribArray(0);
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0);
            GLES30.glEnableVertexAttribArray(1);
            GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 3 * 4);
            GLES30.glEnableVertexAttribArray(2);
            GLES30.glVertexAttribPointer(2, 3, GLES30.GL_FLOAT, false, stride, 6 * 4);
            GLES30.glBindVertexArray(0);
        }
    }

    /** vp is projection * view. The caller must have the solid program in use. */
    void draw(int uMvpLoc, float[] vp, float x, float y, float z, float yawRad, int colorIndex) {
        Matrix.setIdentityM(model, 0);
        Matrix.translateM(model, 0, x, y, z);
        Matrix.rotateM(model, 0, (float) Math.toDegrees(yawRad), 0f, 1f, 0f);
        Matrix.multiplyMM(mvp, 0, vp, 0, model, 0);
        GLES30.glUniformMatrix4fv(uMvpLoc, 1, false, mvp, 0);

        int c = Math.floorMod(colorIndex, SHIRTS.length);
        GLES30.glBindVertexArray(vaos[c]);
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, counts[c]);
        GLES30.glBindVertexArray(0);
    }

    private static void box(List<Float> v, float x0, float y0, float z0,
                            float x1, float y1, float z1, float[] c) {
        quad(v, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1, 1, 0, 0, c);
        quad(v, x0, y0, z1, x0, y1, z1, x0, y1, z0, x0, y0, z0, -1, 0, 0, c);
        quad(v, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, 0, 1, 0, c);
        quad(v, x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1, 0, -1, 0, c);
        quad(v, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, 0, 0, 1, c);
        quad(v, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, 0, 0, -1, c);
    }

    private static void quad(List<Float> v,
                             float ax, float ay, float az,
                             float bx, float by, float bz,
                             float cx, float cy, float cz,
                             float dx, float dy, float dz,
                             float nx, float ny, float nz, float[] c) {
        float[][] p = {{ax, ay, az}, {bx, by, bz}, {cx, cy, cz}, {dx, dy, dz}};
        int[] order = {0, 1, 2, 0, 2, 3};
        for (int i : order) {
            v.add(p[i][0]);
            v.add(p[i][1]);
            v.add(p[i][2]);
            v.add(nx);
            v.add(ny);
            v.add(nz);
            v.add(c[0]);
            v.add(c[1]);
            v.add(c[2]);
        }
    }
}
