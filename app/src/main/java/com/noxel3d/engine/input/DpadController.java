package com.noxel3d.engine.input;

import android.view.MotionEvent;
import android.view.View;

import java.util.function.Consumer;

/** Press-and-hold state for the on-screen D-pad and rise/descend buttons. */
public final class DpadController {

    private volatile boolean forward, back, left, right, rising, falling;

    public void bind(View up, View down, View leftBtn, View rightBtn, View rise, View descend) {
        bindHold(up, pressed -> forward = pressed);
        bindHold(down, pressed -> back = pressed);
        bindHold(leftBtn, pressed -> left = pressed);
        bindHold(rightBtn, pressed -> right = pressed);
        bindHold(rise, pressed -> rising = pressed);
        bindHold(descend, pressed -> falling = pressed);
    }

    /** +1 forward, -1 back, 0 none. */
    public float getForward() {
        return (forward ? 1f : 0f) - (back ? 1f : 0f);
    }

    /** +1 right, -1 left, 0 none. */
    public float getStrafe() {
        return (right ? 1f : 0f) - (left ? 1f : 0f);
    }

    public boolean isJumpHeld() {
        return rising;
    }

    /** +1 rise, -1 descend, 0 none. */
    public float getVertical() {
        return (rising ? 1f : 0f) - (falling ? 1f : 0f);
    }

    private static void bindHold(View view, Consumer<Boolean> setPressed) {
        view.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.setPressed(true);
                    setPressed.accept(true);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.setPressed(false);
                    setPressed.accept(false);
                    return true;
                default:
                    return false;
            }
        });
    }
}
