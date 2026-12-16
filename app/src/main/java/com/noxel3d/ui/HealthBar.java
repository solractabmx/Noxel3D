package com.noxel3d.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.view.View;

/**
 * A bar with a thick black border. The fill shows a value as a share of its maximum.
 * Health is red and labelled; the food and stamina bars use other colours.
 */
public final class HealthBar extends View {

    private static final int EMPTY = 0xFF2B2B2B;
    private static final int BORDER = 0xFF000000;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect bounds = new Rect();
    private int fill = 0xFFD32F2F;
    private boolean label = true;
    private float value = 20f;
    private float maxValue = 20f;

    public HealthBar(Context context) {
        super(context);
        init();
    }

    public HealthBar(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        text.setColor(Color.WHITE);
        text.setTextSize(10f * getResources().getDisplayMetrics().scaledDensity);
        text.setFakeBoldText(true);
        text.setShadowLayer(2f, 0f, 1f, 0xFF000000);
        text.setTextAlign(Paint.Align.CENTER);
    }

    public void setValue(float current, float maximum) {
        maxValue = Math.max(1f, maximum);
        value = Math.max(0f, Math.min(current, maxValue));
        invalidate();
    }

    public void setHealth(int current, int maximum) {
        setValue(current, maximum);
    }

    /** fillColor: the colour of the filled part. showLabel: write "value / max" on the bar. */
    public void setStyle(int fillColor, boolean showLabel) {
        fill = fillColor;
        label = showLabel;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float density = getResources().getDisplayMetrics().density;
        float border = 3f * density;
        int w = getWidth();
        int h = getHeight();

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(BORDER);
        canvas.drawRect(0, 0, w, h, paint);

        float left = border;
        float top = border;
        float right = w - border;
        float bottom = h - border;
        float innerWidth = right - left;

        paint.setColor(EMPTY);
        canvas.drawRect(left, top, right, bottom, paint);

        paint.setColor(fill);
        canvas.drawRect(left, top, left + innerWidth * (value / maxValue), bottom, paint);

        if (label) {
            String s = Math.round(value) + " / " + Math.round(maxValue);
            bounds.set(0, 0, w, h);
            float baseline = bounds.centerY() - (text.descent() + text.ascent()) / 2f;
            canvas.drawText(s, bounds.centerX(), baseline, text);
        }
    }
}
