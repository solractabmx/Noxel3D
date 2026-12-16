package com.noxel3d.engine.input;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Touch state shared between the UI thread (writes) and the GL thread (reads).
 * holding: finger is down and has not dragged to look around.
 * tap: a short touch was released without dragging.
 */
public final class ActionController {

    private volatile boolean holding;
    private final AtomicBoolean tap = new AtomicBoolean(false);
    private final AtomicBoolean place = new AtomicBoolean(false);
    private volatile long lastLookNanos;
    private static final long LOOK_GRACE_NS = 120_000_000L;

    /** Called by touch when the camera is dragged. */
    public void markLook() {
        lastLookNanos = System.nanoTime();
    }

    /** True while the camera was dragged very recently. */
    public boolean isLooking() {
        return System.nanoTime() - lastLookNanos < LOOK_GRACE_NS;
    }

    public void setHolding(boolean value) {
        holding = value;
    }

    public boolean isHolding() {
        return holding;
    }

    public void requestTap() {
        tap.set(true);
    }

    /** A short tap on the 3D view asks to place the selected block. */
    public void requestPlace() {
        place.set(true);
    }

    public boolean consumePlace() {
        return place.getAndSet(false);
    }

    public boolean consumeTap() {
        return tap.getAndSet(false);
    }
}
