package com.noxel3d.engine.render;

import android.opengl.GLES30;
import android.opengl.Matrix;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * First-person player hand: a blocky sleeve and fist in the lower right of the view.
 * Swings when a block is broken, shakes slightly while breaking, and bobs while walking.
 * The selected block is drawn in the fist (see computeHeldMvp).
 */
public final class HandRenderer {

    private static final float HAND_X = 0.3f;
    private static final float HAND_Y = -0.18f;
    private static final float HAND_Z = -0.5f;
    private static final float SWING_DEGREES = 55f;
    private static final float HAND_SCALE = 0.55f;
    /** Radians per frame for one strike: about two strikes a second at 60 fps. */
    private static final float STRIKE_RADIANS_PER_FRAME = 0.21f;
    /** How far the hand drives forward, drops and tilts at the bottom of a strike. */
    private static final float STRIKE_PUSH = 0.035f;
    private static final float STRIKE_DROP = 0.03f;
    private static final float STRIKE_TILT_DEGREES = 22f;
    /** Where the held block sits, in hand space, just in front of the fist. */
    private static final float HELD_OFFSET_Z = -0.24f;

    private static final float[] SKIN = {0.90f, 0.70f, 0.52f};
    private static final float[] SLEEVE = {0.24f, 0.38f, 0.68f};
    private static final float[] SLEEVE_DARK = {0.18f, 0.29f, 0.52f};
    private static final float[] SKIN_SHADE = {0.80f, 0.60f, 0.44f};

    private final float[] model = new float[16];
    private final float[] mvp = new float[16];
    private final float[] heldLocal = new float[16];
    private final float[] heldModel = new float[16];

    private ShaderProgram program;
    private int uMvp;
    private int vao;
    private int vbo;
    private int vertexCount;

    public void init() {
        program = new ShaderProgram(Shaders.SOLID_VERTEX, Shaders.SOLID_FRAGMENT);
        uMvp = program.uniform("uMvp");

        List<Float> v = new ArrayList<>();
        // Sleeve: a blocky arm that runs from the fist down and out, past the bottom-right
        // edge of the view, so the hand is clearly attached to the body.
        for (int k = 0; k < 6; k++) {
            float z0 = k == 0 ? 0f : 0.2f * k - 0.02f;
            float z1 = 0.2f * (k + 1);
            // The first segment sits right at the wrist, so the sleeve stays attached to the fist.
            float ox = 0.04f * k;
            float oy = -0.06f * k;
            float[] c = (k % 2 == 0) ? SLEEVE : SLEEVE_DARK;
            box(v, -0.09f + ox, -0.09f + oy, z0, 0.09f + ox, 0.09f + oy, z1, c);
        }
        // Palm, with four finger segments across the front (-Z) and a thumb on the side.
        box(v, -0.10f, -0.10f, -0.14f, 0.10f, 0.10f, 0.0f, SKIN);
        for (int i = 0; i < 4; i++) {
            float y0 = -0.10f + i * 0.05f;
            box(v, -0.10f, y0 + 0.005f, -0.20f, 0.10f, y0 + 0.045f, -0.14f, SKIN_SHADE);
        }
        box(v, -0.14f, -0.06f, -0.16f, -0.10f, 0.04f, -0.08f, SKIN);

        float[] data = new float[v.size()];
        for (int i = 0; i < data.length; i++) data[i] = v.get(i);
        vertexCount = data.length / 9;

        FloatBuffer fb = ByteBuffer.allocateDirect(data.length * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        fb.put(data);
        fb.position(0);

        int[] ids = new int[2];
        GLES30.glGenVertexArrays(1, ids, 0);
        GLES30.glGenBuffers(1, ids, 1);
        vao = ids[0];
        vbo = ids[1];

        GLES30.glBindVertexArray(vao);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo);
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

    /**
     * hitAmount is 0 when idle and 1 while breaking; it adds a small shake and push.
     * time is the frame counter, used for the shake.
     */
    public void draw(float[] projection, float bob, float swingProgress, float hitAmount, float time) {
        buildModel(bob, swingProgress, hitAmount, time);
        Matrix.multiplyMM(mvp, 0, projection, 0, model, 0);

        // Draw the hand in front of the world.
        GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT);

        program.use();
        GLES30.glUniformMatrix4fv(uMvp, 1, false, mvp, 0);
        GLES30.glBindVertexArray(vao);
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, vertexCount);
        GLES30.glBindVertexArray(0);
    }

    /**
     * Writes the projection-times-model matrix for a unit block (centred on 0.5, 0.5, 0.5
     * in BlockOverlay space) held in front of the fist. Same motion as the hand.
     */
    public void computeHeldMvp(float[] projection, float bob, float swingProgress,
                               float hitAmount, float time, float[] out) {
        buildModel(bob, swingProgress, hitAmount, time);

        Matrix.setIdentityM(heldLocal, 0);
        Matrix.translateM(heldLocal, 0, 0f, 0f, HELD_OFFSET_Z);
        Matrix.translateM(heldLocal, 0, -0.5f, -0.5f, -0.5f);
        Matrix.multiplyMM(heldModel, 0, model, 0, heldLocal, 0);
        Matrix.multiplyMM(out, 0, projection, 0, heldModel, 0);
    }

    private void buildModel(float bob, float swingProgress, float hitAmount, float time) {
        float angle = (float) Math.sin(Math.min(1f, swingProgress) * Math.PI) * SWING_DEGREES;

        // While breaking, the hand strikes: it drives forward and down, then pulls back.
        // Only the forward half of each cycle counts, so the motion reads as a hit.
        float strike = hitAmount * (float) Math.max(0.0, Math.sin(time * STRIKE_RADIANS_PER_FRAME));
        float pushZ = -STRIKE_PUSH * strike;
        float dropY = -STRIKE_DROP * strike;
        float tilt = STRIKE_TILT_DEGREES * strike;

        Matrix.setIdentityM(model, 0);
        Matrix.translateM(model, 0, HAND_X, HAND_Y + bob + dropY, HAND_Z + pushZ);
        Matrix.rotateM(model, 0, angle + tilt, 1f, 0f, 0f);
        Matrix.scaleM(model, 0, HAND_SCALE, HAND_SCALE, HAND_SCALE);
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
