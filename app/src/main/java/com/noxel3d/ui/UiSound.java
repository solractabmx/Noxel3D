package com.noxel3d.ui;

import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import com.noxel3d.audio.SoundPlayer;

/** Plays the button click when a touch ends on a control the player can press. */
public final class UiSound {

    private UiSound() {}

    public static void onTouch(View root, MotionEvent ev) {
        if (root == null || ev.getActionMasked() != MotionEvent.ACTION_UP) return;
        if (findClickable(root, ev.getRawX(), ev.getRawY()) != null) {
            SoundPlayer.playGroup("ui", "click", 1f);
        }
    }

    /** The deepest clickable, enabled view under the point (screen coordinates), or null. */
    private static View findClickable(View v, float rx, float ry) {
        if (v.getVisibility() != View.VISIBLE) return null;
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        if (rx < loc[0] || ry < loc[1] || rx >= loc[0] + v.getWidth() || ry >= loc[1] + v.getHeight()) {
            return null;
        }
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                View hit = findClickable(group.getChildAt(i), rx, ry);
                if (hit != null) return hit;
            }
        }
        return v.isClickable() && v.isEnabled() ? v : null;
    }
}
