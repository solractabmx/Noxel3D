package com.noxel3d.engine.model;

import java.util.Arrays;

/**
 * A list of triangles in the game's vertex format: position, normal, texture coordinates and
 * atlas tile, 9 floats per vertex. Internal to the engine.
 */
public final class Mesh {

    public static final int FLOATS_PER_VERTEX = 9;

    private float[] data = new float[FLOATS_PER_VERTEX * 36];
    private int vertices;

    public int vertexCount() {
        return vertices;
    }

    public void vertex(float x, float y, float z, float nx, float ny, float nz,
                       float u, float v, float tile) {
        ensure(FLOATS_PER_VERTEX);
        int o = vertices * FLOATS_PER_VERTEX;
        data[o] = x;
        data[o + 1] = y;
        data[o + 2] = z;
        data[o + 3] = nx;
        data[o + 4] = ny;
        data[o + 5] = nz;
        data[o + 6] = u;
        data[o + 7] = v;
        data[o + 8] = tile;
        vertices++;
    }

    /** One triangle. Each corner has a position, a normal, and texture coordinates {u, v}. */
    public void triangle(float[] a, float[] na, float[] ta,
                         float[] b, float[] nb, float[] tb,
                         float[] c, float[] nc, float[] tc, int tile) {
        vertex(a[0], a[1], a[2], na[0], na[1], na[2], ta[0], ta[1], tile);
        vertex(b[0], b[1], b[2], nb[0], nb[1], nb[2], tb[0], tb[1], tile);
        vertex(c[0], c[1], c[2], nc[0], nc[1], nc[2], tc[0], tc[1], tile);
    }

    /** Adds another mesh, moved by a transform. Normals are turned with the same rotation. */
    public void append(Mesh other, Transform t) {
        float[] m = t.matrix();
        float[] out = new float[4];
        for (int i = 0; i < other.vertices; i++) {
            int o = i * FLOATS_PER_VERTEX;
            float[] d = other.data;
            Transform.multiply(m, d[o], d[o + 1], d[o + 2], 1f, out);
            float px = out[0], py = out[1], pz = out[2];
            Transform.multiply(m, d[o + 3], d[o + 4], d[o + 5], 0f, out);
            float len = (float) Math.sqrt(out[0] * out[0] + out[1] * out[1] + out[2] * out[2]);
            if (len == 0f) len = 1f;
            vertex(px, py, pz, out[0] / len, out[1] / len, out[2] / len,
                    d[o + 6], d[o + 7], d[o + 8]);
        }
    }

    /** A copy of the vertex data, ready to upload. */
    public float[] toArray() {
        return Arrays.copyOf(data, vertices * FLOATS_PER_VERTEX);
    }

    private void ensure(int more) {
        int needed = (vertices + 1) * FLOATS_PER_VERTEX;
        if (needed > data.length) {
            data = Arrays.copyOf(data, Math.max(needed, data.length * 2));
        }
    }
}
