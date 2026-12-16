package com.noxel3d.engine.model;

/** Basic shapes, built into a {@link Mesh}. Internal to the engine. */
public final class Primitives {

    private Primitives() {}

    /**
     * A box centred on the origin with half-sizes hx, hy, hz. tiles holds the atlas tile for each
     * face, in the order +X, -X, +Y (top), -Y (bottom), +Z, -Z.
     */
    public static void box(Mesh mesh, float hx, float hy, float hz, int[] tiles) {
        float[][][] faces = {
                {{hx, -hy, -hz}, {hx, hy, -hz}, {hx, hy, hz}, {hx, -hy, hz}},
                {{-hx, -hy, hz}, {-hx, hy, hz}, {-hx, hy, -hz}, {-hx, -hy, -hz}},
                {{-hx, hy, -hz}, {-hx, hy, hz}, {hx, hy, hz}, {hx, hy, -hz}},
                {{-hx, -hy, hz}, {-hx, -hy, -hz}, {hx, -hy, -hz}, {hx, -hy, hz}},
                {{-hx, -hy, hz}, {hx, -hy, hz}, {hx, hy, hz}, {-hx, hy, hz}},
                {{hx, -hy, -hz}, {-hx, -hy, -hz}, {-hx, hy, -hz}, {hx, hy, -hz}}
        };
        float[][] normals = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        float[][] uv = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
        for (int f = 0; f < 6; f++) {
            float[][] p = faces[f];
            float[] n = normals[f];
            mesh.triangle(p[0], n, uv[0], p[1], n, uv[1], p[2], n, uv[2], tiles[f]);
            mesh.triangle(p[0], n, uv[0], p[2], n, uv[2], p[3], n, uv[3], tiles[f]);
        }
    }

    /** A sphere centred on the origin, with lat rings of latitude and lon segments of longitude. */
    public static void sphere(Mesh mesh, float radius, int lat, int lon, int tile) {
        for (int i = 0; i < lat; i++) {
            for (int j = 0; j < lon; j++) {
                float[] p00 = point(radius, i, j, lat, lon);
                float[] p10 = point(radius, i + 1, j, lat, lon);
                float[] p11 = point(radius, i + 1, j + 1, lat, lon);
                float[] p01 = point(radius, i, j + 1, lat, lon);
                float[] t00 = {(float) j / lon, (float) i / lat};
                float[] t10 = {(float) j / lon, (float) (i + 1) / lat};
                float[] t11 = {(float) (j + 1) / lon, (float) (i + 1) / lat};
                float[] t01 = {(float) (j + 1) / lon, (float) i / lat};
                mesh.triangle(p00, normal(p00), t00, p10, normal(p10), t10, p11, normal(p11), t11, tile);
                mesh.triangle(p00, normal(p00), t00, p11, normal(p11), t11, p01, normal(p01), t01, tile);
            }
        }
    }

    private static float[] point(float r, int i, int j, int lat, int lon) {
        double theta = Math.PI * i / lat;
        double phi = 2 * Math.PI * j / lon;
        return new float[]{
                r * (float) (Math.sin(theta) * Math.cos(phi)),
                r * (float) Math.cos(theta),
                r * (float) (Math.sin(theta) * Math.sin(phi))
        };
    }

    /** On a sphere centred on the origin, the normal is the point itself, scaled to length 1. */
    private static float[] normal(float[] p) {
        float len = (float) Math.sqrt(p[0] * p[0] + p[1] * p[1] + p[2] * p[2]);
        if (len == 0f) return new float[]{0f, 1f, 0f};
        return new float[]{p[0] / len, p[1] / len, p[2] / len};
    }
}
