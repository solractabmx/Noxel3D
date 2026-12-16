package com.noxel3d.engine.camera;

import android.opengl.Matrix;

import java.util.Locale;

/**
 * Eye position and look direction. Edit mode moves it with fly(); Play mode
 * sets it from WalkPhysics. Touch threads call look(); the GL thread reads.
 */
public final class Camera {

    private static final float MOVE_SPEED = 0.08f;
    private static final float LOOK_SENSITIVITY = 0.005f;
    private static final float PITCH_LIMIT = 1.5f;

    private float x, y, z;
    private float lookScale = 1f;
    private float flyScale = 1f;

    public synchronized void setLookScale(float s) {
        lookScale = s;
    }

    public synchronized void setFlySpeedScale(float s) {
        flyScale = s;
    }
    private float yaw;
    private float pitch = -0.35f;

    public Camera(float x, float y, float z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    /** Free-fly: forward follows the look direction, strafe is horizontal, vertical is world up/down. */
    public synchronized void fly(float forward, float strafe, float vertical) {
        float cp = (float) Math.cos(pitch);
        float sp = (float) Math.sin(pitch);
        float cy = (float) Math.cos(yaw);
        float sy = (float) Math.sin(yaw);

        float fx = sy * cp, fy = sp, fz = -cy * cp;
        float rx = cy, rz = sy;

        float dx = fx * forward + rx * strafe;
        float dy = fy * forward + vertical;
        float dz = fz * forward + rz * strafe;

        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len > 1e-4f) {
            x += dx / len * MOVE_SPEED * flyScale;
            y += dy / len * MOVE_SPEED * flyScale;
            z += dz / len * MOVE_SPEED * flyScale;
        }
    }

    public synchronized void setPosition(float nx, float ny, float nz) {
        x = nx;
        y = ny;
        z = nz;
    }

    /** Pixel deltas from a drag gesture. Dragging right turns right; dragging up looks up. */
    public synchronized void look(float dxPixels, float dyPixels) {
        yaw += dxPixels * LOOK_SENSITIVITY * lookScale;
        pitch -= dyPixels * LOOK_SENSITIVITY * lookScale;
        pitch = Math.max(-PITCH_LIMIT, Math.min(PITCH_LIMIT, pitch));
    }

    public synchronized float getX() {
        return x;
    }

    public synchronized float getY() {
        return y;
    }

    /** Writes the unit look direction into out[0..2]. */
    public synchronized void getLook(float[] out) {
        float cp = (float) Math.cos(pitch);
        out[0] = (float) Math.sin(yaw) * cp;
        out[1] = (float) Math.sin(pitch);
        out[2] = -(float) Math.cos(yaw) * cp;
    }

    public synchronized float getZ() {
        return z;
    }

    public synchronized float getPitch() {
        return pitch;
    }

    public synchronized float getYaw() {
        return yaw;
    }

    public synchronized void viewMatrix(float[] out) {
        float cp = (float) Math.cos(pitch);
        float lookX = x + (float) Math.sin(yaw) * cp;
        float lookY = y + (float) Math.sin(pitch);
        float lookZ = z - (float) Math.cos(yaw) * cp;
        Matrix.setLookAtM(out, 0, x, y, z, lookX, lookY, lookZ, 0f, 1f, 0f);
    }

    /** Just the position, for the normal in-game readout. */
    public synchronized String coordsText() {
        return String.format(Locale.US, "X %.1f  Y %.1f  Z %.1f", x, y, z);
    }

    public synchronized String statusText() {
        return String.format(Locale.US, "X %.1f  Y %.1f  Z %.1f\nOrigin  0, 0, 0", x, y, z);
    }
}
