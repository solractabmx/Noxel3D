package com.noxel3d;

import android.app.Activity;
import android.view.View;
import android.view.WindowInsets;

/** Keeps content clear of the status and navigation bars now that Android 15+ draws edge-to-edge. */
final class WindowInsets2 {

    private WindowInsets2() {}

    static void apply(Activity activity) {
        activity.getWindow().setDecorFitsSystemWindows(false);
        View content = activity.findViewById(android.R.id.content);
        content.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
    }
}
