package com.noxel3d.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import com.noxel3d.engine.render.DebugSnapshot;
import com.noxel3d.world.BlockType;
import com.noxel3d.world.World;

/**
 * Debug map of the real generated world: the top block of every column around the
 * player, shaded by height. Trees and bushes show as their own colours. Spawn (white ring)
 * and origin (red dot) are marked, and the chunk grid is drawn over it. A strip under the
 * map is a height profile through the player.
 */
public final class DebugRadar extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private DebugSnapshot snap;
    private Bitmap bitmap;
    private int[] pixels;

    public DebugRadar(Context context) {
        super(context);
        init();
    }

    public DebugRadar(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        paint.setFilterBitmap(false);
        paint.setStrokeWidth(1f * getResources().getDisplayMetrics().density);
    }

    public void setSnapshot(DebugSnapshot s) {
        snap = s;
        int side = 2 * s.radius + 1;
        if (bitmap == null || bitmap.getWidth() != side) {
            bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
            pixels = new int[side * side];
        }
        for (int i = 0; i < pixels.length; i++) {
            pixels[i] = colorOf(s.tops[i], s.heights[i]);
        }
        bitmap.setPixels(pixels, 0, side, 0, 0, side, side);
        invalidate();
    }

    private static int colorOf(byte top, int h) {
        if (h < 0) return 0xFF000000;                        // not loaded
        int base = BlockType.mapColor(top);
        float shade = 0.45f + 0.55f * (h / (float) World.SIZE_Y);
        int r = (int) (((base >> 16) & 0xFF) * shade);
        int g = (int) (((base >> 8) & 0xFF) * shade);
        int b = (int) ((base & 0xFF) * shade);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (snap == null || bitmap == null) return;
        int side = 2 * snap.radius + 1;
        float mapSize = Math.min(getWidth(), getHeight() * 0.78f);
        float cell = mapSize / side;
        float ox = (getWidth() - mapSize) / 2f;
        float oy = 0f;
        float density = getResources().getDisplayMetrics().density;
        float left = snap.playerX - snap.radius;
        float top = snap.playerZ - snap.radius;

        canvas.drawBitmap(bitmap, null, new android.graphics.RectF(ox, oy, ox + mapSize, oy + mapSize), paint);

        // Chunk grid: a line every 16 blocks.
        paint.setColor(Color.argb(110, 255, 255, 255));
        paint.setStyle(Paint.Style.STROKE);
        for (int x = Math.floorDiv((int) left, World.CHUNK_SIZE) * World.CHUNK_SIZE; x <= left + side; x += World.CHUNK_SIZE) {
            float sx = ox + (x - left) * cell;
            if (sx >= ox && sx <= ox + mapSize) canvas.drawLine(sx, oy, sx, oy + mapSize, paint);
        }
        for (int z = Math.floorDiv((int) top, World.CHUNK_SIZE) * World.CHUNK_SIZE; z <= top + side; z += World.CHUNK_SIZE) {
            float sz = oy + (z - top) * cell;
            if (sz >= oy && sz <= oy + mapSize) canvas.drawLine(ox, sz, ox + mapSize, sz, paint);
        }

        // Spawn: a white ring at (8, 8). Origin: a red dot at (0, 0).
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(Color.WHITE);
        float spx = ox + (8.5f - left) * cell;
        float spz = oy + (8.5f - top) * cell;
        if (spx >= ox && spx <= ox + mapSize && spz >= oy && spz <= oy + mapSize) {
            canvas.drawCircle(spx, spz, cell * 0.6f, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.RED);
        float orx = ox + (0.5f - left) * cell;
        float orz = oy + (0.5f - top) * cell;
        if (orx >= ox && orx <= ox + mapSize && orz >= oy && orz <= oy + mapSize) {
            canvas.drawCircle(orx, orz, cell * 0.35f, paint);
        }

        // Player: cyan square with a yellow facing arrow.
        float pcx = ox + (snap.playerX + 0.5f - left) * cell;
        float pcz = oy + (snap.playerZ + 0.5f - top) * cell;
        paint.setColor(Color.CYAN);
        canvas.drawRect(pcx - cell * 0.4f, pcz - cell * 0.4f, pcx + cell * 0.4f, pcz + cell * 0.4f, paint);
        float dirX = (float) Math.sin(snap.yaw);
        float dirZ = -(float) Math.cos(snap.yaw);
        float tipX = pcx + dirX * cell * 1.8f;
        float tipZ = pcz + dirZ * cell * 1.8f;
        float baseX = pcx - dirX * cell * 0.3f;
        float baseZ = pcz - dirZ * cell * 0.3f;
        float sideX = -dirZ * cell * 0.4f;
        float sideZ = dirX * cell * 0.4f;
        paint.setColor(Color.YELLOW);
        paint.setStyle(Paint.Style.FILL);
        android.graphics.Path arrow = new android.graphics.Path();
        arrow.moveTo(tipX, tipZ);
        arrow.lineTo(baseX + sideX, baseZ + sideZ);
        arrow.lineTo(baseX - sideX, baseZ - sideZ);
        arrow.close();
        canvas.drawPath(arrow, paint);

        // Height profile through the player, along x, under the map.
        float py = oy + mapSize + 8f * density;
        float profileH = Math.max(0f, getHeight() - py);
        int row = snap.radius;
        for (int dx = 0; dx < side; dx++) {
            int idx = row * side + dx;
            int h = snap.heights[idx];
            if (h < 0) continue;
            float barH = profileH * (h + 1) / (float) World.SIZE_Y;
            paint.setColor(colorOf(snap.tops[idx], h));
            paint.setStyle(Paint.Style.FILL);
            float x0 = ox + dx * cell;
            canvas.drawRect(x0, py + profileH - barH, x0 + cell, py + profileH, paint);
        }
    }
}
