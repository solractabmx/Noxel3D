package com.noxel3d.engine.input;

import android.view.MotionEvent;
import android.view.View;

import com.noxel3d.engine.camera.Camera;

/**
 * Drag to look around. Holding the finger down keeps a break going while you look,
 * as long as the crosshair stays on the same block. A tap without dragging is a tap.
 */
public final class TouchLookController implements View.OnTouchListener {

    private static final float MOVE_SLOP_PX = 14f;

    private final Camera camera;
    private final ActionController actions;
    /** Only the break button may start a break by holding. The 3D view only looks. */
    private final boolean holdBreaks;

    private float lastX, lastY, downX, downY;
    private boolean pressed;
    private boolean moved;

    public TouchLookController(Camera camera, ActionController actions, boolean holdBreaks) {
        this.camera = camera;
        this.actions = actions;
        this.holdBreaks = holdBreaks;
    }

    @Override
    public boolean onTouch(View v, MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = lastX = e.getX();
                downY = lastY = e.getY();
                pressed = true;
                moved = false;
                if (holdBreaks) actions.setHolding(true);
                return true;

            case MotionEvent.ACTION_MOVE:
                if (!pressed) return true;
                float dx = e.getX() - lastX;
                float dy = e.getY() - lastY;
                if (!moved) {
                    float dist = (float) Math.hypot(e.getX() - downX, e.getY() - downY);
                    if (dist > MOVE_SLOP_PX) moved = true;
                }
                if (moved) {
                    camera.look(dx, dy);
                    if (dx != 0f || dy != 0f) actions.markLook();
                }
                lastX = e.getX();
                lastY = e.getY();
                return true;

            case MotionEvent.ACTION_UP:
                if (!holdBreaks && pressed && !moved) actions.requestPlace();
                if (holdBreaks) actions.setHolding(false);
                pressed = false;
                return true;

            case MotionEvent.ACTION_CANCEL:
                if (holdBreaks) actions.setHolding(false);
                pressed = false;
                return true;

            default:
                return false;
        }
    }
}
