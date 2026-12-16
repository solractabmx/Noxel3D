package com.noxel3d.engine.model;

import android.opengl.Matrix;

/**
 * Moves, turns and scales a model. Calls chain like OpenGL: the call made last is applied
 * to the model first, so {@code new Transform().rotateZ(40).translate(0, 1, 0)} moves the
 * model up and then turns it. Angles are in degrees.
 */
public final class Transform {

    private final float[] m = new float[16];

    public Transform() {
        Matrix.setIdentityM(m, 0);
    }

    public Transform translate(float x, float y, float z) {
        Matrix.translateM(m, 0, x, y, z);
        return this;
    }

    public Transform rotateX(float degrees) {
        Matrix.rotateM(m, 0, degrees, 1f, 0f, 0f);
        return this;
    }

    public Transform rotateY(float degrees) {
        Matrix.rotateM(m, 0, degrees, 0f, 1f, 0f);
        return this;
    }

    public Transform rotateZ(float degrees) {
        Matrix.rotateM(m, 0, degrees, 0f, 0f, 1f);
        return this;
    }

    public Transform scale(float s) {
        Matrix.scaleM(m, 0, s, s, s);
        return this;
    }

    /** Stretches along each axis by its own amount. */
    public Transform scale3(float x, float y, float z) {
        Matrix.scaleM(m, 0, x, y, z);
        return this;
    }

    /** The 4 x 4 matrix, column-major, as OpenGL expects. */
    public float[] matrix() {
        return m;
    }

    /** Multiplies a point (w = 1) or a direction (w = 0) by a matrix. */
    static void multiply(float[] m, float x, float y, float z, float w, float[] out) {
        out[0] = m[0] * x + m[4] * y + m[8] * z + m[12] * w;
        out[1] = m[1] * x + m[5] * y + m[9] * z + m[13] * w;
        out[2] = m[2] * x + m[6] * y + m[10] * z + m[14] * w;
        out[3] = m[3] * x + m[7] * y + m[11] * z + m[15] * w;
    }
}
