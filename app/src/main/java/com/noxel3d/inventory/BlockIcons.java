package com.noxel3d.inventory;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LightingColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Shader;

import com.noxel3d.engine.render.TextureAtlas;
import com.noxel3d.world.BlockType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Item icons from the same textures as the world. Blocks are drawn as isometric cubes;
 * the bush and blueberry are flat 2D sprites. Icons are built once and cached.
 */
public final class BlockIcons {

    private static final int SIZE = 128;
    private static Bitmap atlas;
    private static final Map<Byte, Bitmap> cache = new HashMap<>();

    private BlockIcons() {}

    public static synchronized Bitmap icon(byte type) {
        Bitmap cached = cache.get(type);
        if (cached != null) return cached;

        ensureAtlas();
        Bitmap out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        if (com.noxel3d.engine.render.ItemModels.has(type)) {
            drawModel(c, type);
        } else if (BlockType.isSprite(type)) {
            drawSprite(c, BlockType.tileFor(type, 0));
        } else {
            // Top face: brightest. Right face (+X): medium. Left face (+Z): darkest.
            drawFace(c, BlockType.tileFor(type, 2), 1.0f,
                    new float[]{15.5f, 36, 64, 8, 112.5f, 36, 64, 64});
            drawFace(c, BlockType.tileFor(type, 4), 0.6f,
                    new float[]{15.5f, 36, 64, 64, 64, 120, 15.5f, 92});
            drawFace(c, BlockType.tileFor(type, 0), 0.8f,
                    new float[]{64, 64, 112.5f, 36, 112.5f, 92, 64, 120});
        }

        cache.put(type, out);
        return out;
    }

    private static void ensureAtlas() {
        if (atlas == null) {
            atlas = Bitmap.createBitmap(TextureAtlas.pixelsForIcons(),
                    TextureAtlas.WIDTH, TextureAtlas.HEIGHT, Bitmap.Config.ARGB_8888);
        }
    }

    /**
     * A 3D model drawn as flat-shaded triangles, back to front. The view is turned a little
     * so the shape reads as solid. Each triangle takes the item's colour, shaded by its angle to the light.
     */
    private static void drawModel(Canvas c, byte type) {
        float[] m = com.noxel3d.engine.render.ItemModels.build(type);
        float yaw = (float) Math.toRadians(35), pitch = (float) Math.toRadians(-20);
        float cyw = (float) Math.cos(yaw), syw = (float) Math.sin(yaw);
        float cpt = (float) Math.cos(pitch), spt = (float) Math.sin(pitch);
        float[] light = normalise(0.4f, 0.8f, 0.6f);
        int base = BlockType.mapColor(type);
        float scale = SIZE * 0.9f;

        List<float[]> tris = new ArrayList<>();
        for (int i = 0; i + 27 <= m.length; i += 27) {
            float[][] p = new float[3][];
            float[][] n = new float[3][];
            for (int k = 0; k < 3; k++) {
                int o = i + k * 9;
                p[k] = rotate(m[o], m[o + 1], m[o + 2], cyw, syw, cpt, spt);
                n[k] = rotate(m[o + 3], m[o + 4], m[o + 5], cyw, syw, cpt, spt);
            }
            // Back-facing triangles are hidden.
            float[] fn = normalise(n[0][0] + n[1][0] + n[2][0], n[0][1] + n[1][1] + n[2][1], n[0][2] + n[1][2] + n[2][2]);
            if (fn[2] <= 0f) continue;
            float lit = Math.max(0f, fn[0] * light[0] + fn[1] * light[1] + fn[2] * light[2]);
            float shade = 0.45f + 0.55f * lit;
            float depth = (p[0][2] + p[1][2] + p[2][2]) / 3f;
            tris.add(new float[]{
                    SIZE / 2f + p[0][0] * scale, SIZE / 2f - p[0][1] * scale,
                    SIZE / 2f + p[1][0] * scale, SIZE / 2f - p[1][1] * scale,
                    SIZE / 2f + p[2][0] * scale, SIZE / 2f - p[2][1] * scale,
                    depth, shade});
        }
        tris.sort((a, b) -> Float.compare(a[6], b[6]));

        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStyle(Paint.Style.FILL);
        paint.setStrokeWidth(0.6f);
        for (float[] t : tris) {
            int r = Math.min(255, Math.round(((base >> 16) & 0xFF) * t[7]));
            int g = Math.min(255, Math.round(((base >> 8) & 0xFF) * t[7]));
            int b = Math.min(255, Math.round((base & 0xFF) * t[7]));
            paint.setColor(Color.rgb(r, g, b));
            paint.setStyle(Paint.Style.FILL_AND_STROKE);
            paint.setStrokeJoin(Paint.Join.ROUND);
            Path path = new Path();
            path.moveTo(t[0], t[1]);
            path.lineTo(t[2], t[3]);
            path.lineTo(t[4], t[5]);
            path.close();
            c.drawPath(path, paint);
        }
    }

    private static float[] rotate(float x, float y, float z, float cyw, float syw, float cpt, float spt) {
        float x1 = x * cyw + z * syw;
        float z1 = -x * syw + z * cyw;
        float y2 = y * cpt - z1 * spt;
        float z2 = y * spt + z1 * cpt;
        return new float[]{x1, y2, z2};
    }

    private static float[] normalise(float x, float y, float z) {
        float len = (float) Math.sqrt(x * x + y * y + z * z);
        if (len == 0f) return new float[]{0f, 0f, 1f};
        return new float[]{x / len, y / len, z / len};
    }

    /** A flat sprite, scaled up with hard pixel edges. */
    private static void drawSprite(Canvas c, int tile) {
        int x0 = tile * TextureAtlas.TILE;
        Paint p = new Paint();
        p.setFilterBitmap(false);
        c.drawBitmap(atlas, new Rect(x0, 0, x0 + TextureAtlas.TILE, TextureAtlas.TILE),
                new Rect(10, 10, SIZE - 10, SIZE - 10), p);
    }

    /** Maps one atlas tile onto a parallelogram (dst holds 4 corners, x y pairs). */
    private static void drawFace(Canvas c, int tile, float shade, float[] dst) {
        float x0 = tile * TextureAtlas.TILE;
        float[] src = {x0, 0, x0 + TextureAtlas.TILE, 0,
                x0 + TextureAtlas.TILE, TextureAtlas.TILE, x0, TextureAtlas.TILE};

        Matrix m = new Matrix();
        m.setPolyToPoly(src, 0, dst, 0, 4);

        BitmapShader shader = new BitmapShader(atlas, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        shader.setLocalMatrix(m);

        Paint p = new Paint();
        p.setShader(shader);
        p.setFilterBitmap(false);
        int v = Math.round(255 * shade);
        p.setColorFilter(new LightingColorFilter(Color.rgb(v, v, v), 0));

        Path path = new Path();
        path.moveTo(dst[0], dst[1]);
        path.lineTo(dst[2], dst[3]);
        path.lineTo(dst[4], dst[5]);
        path.lineTo(dst[6], dst[7]);
        path.close();
        c.drawPath(path, p);
    }
}
