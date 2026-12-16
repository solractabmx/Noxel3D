package com.noxel3d.world;

import java.util.Random;

/**
 * Ken Perlin's improved gradient noise (2002) with the quintic fade curve,
 * a seeded permutation table, and fractal (fBm) octaves.
 * Output is roughly in [-1, 1].
 */
public final class PerlinNoise {

    private static final int[][] GRAD2 = {
            {1, 1}, {-1, 1}, {1, -1}, {-1, -1},
            {1, 0}, {-1, 0}, {0, 1}, {0, -1}
    };

    private final int[] p = new int[512];

    public PerlinNoise(long seed) {
        int[] perm = new int[256];
        for (int i = 0; i < 256; i++) perm[i] = i;
        Random rnd = new Random(seed);
        for (int i = 255; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int t = perm[i];
            perm[i] = perm[j];
            perm[j] = t;
        }
        for (int i = 0; i < 512; i++) p[i] = perm[i & 255];
    }

    /** Stable seed from a world name. */
    public static long seedFromName(String name) {
        long h = 1125899906842597L;
        for (int i = 0; i < name.length(); i++) {
            h = 31 * h + name.charAt(i);
        }
        return h;
    }

    /** 2D improved Perlin noise at (x, y). */
    public double noise(double x, double y) {
        double fx = Math.floor(x);
        double fy = Math.floor(y);
        int xi = ((int) fx) & 255;
        int yi = ((int) fy) & 255;
        double xf = x - fx;
        double yf = y - fy;

        double u = fade(xf);
        double v = fade(yf);

        int aa = p[p[xi] + yi];
        int ab = p[p[xi] + yi + 1];
        int ba = p[p[xi + 1] + yi];
        int bb = p[p[xi + 1] + yi + 1];

        double x1 = lerp(u, grad(aa, xf, yf), grad(ba, xf - 1, yf));
        double x2 = lerp(u, grad(ab, xf, yf - 1), grad(bb, xf - 1, yf - 1));
        return lerp(v, x1, x2);
    }

    /** Fractal noise: several octaves added together, normalized to roughly [-1, 1]. */
    public double fbm(double x, double y, int octaves, double persistence, double lacunarity) {
        double sum = 0;
        double amp = 1;
        double freq = 1;
        double maxAmp = 0;
        for (int i = 0; i < octaves; i++) {
            sum += amp * noise(x * freq, y * freq);
            maxAmp += amp;
            amp *= persistence;
            freq *= lacunarity;
        }
        return sum / maxAmp;
    }

    private static double fade(double t) {
        return t * t * t * (t * (t * 6 - 15) + 10);
    }

    private static double lerp(double t, double a, double b) {
        return a + t * (b - a);
    }

    private static double grad(int hash, double x, double y) {
        int[] g = GRAD2[hash & 7];
        return g[0] * x + g[1] * y;
    }
}
