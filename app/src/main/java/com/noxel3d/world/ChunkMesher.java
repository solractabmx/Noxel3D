package com.noxel3d.world;

import java.util.List;

import java.util.ArrayList;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * Meshes one chunk. Copies the chunk and a one-block border into a flat array, then
 * emits cube faces wherever the neighbour is see-through (air or bush), and two crossed
 * sprites for each bush. A "hidden" block is treated as air.
 * Vertex layout (9 floats): pos xyz, normal xyz, uv xy, tileU.
 */
public final class ChunkMesher {

    public static final int FLOATS_PER_VERTEX = 9;
    /** Hard ceiling for one CPU-side mesh buffer (keeps pathological chunks from exhausting direct memory). */
    private static final int MAX_MESH_BYTES = 4 * 1024 * 1024;

    public static final int[][] NORMALS = {
            {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
    };

    public static final float[][][] CORNERS = {
            {{1, 0, 0}, {1, 1, 0}, {1, 1, 1}, {1, 0, 1}}, // +X
            {{0, 0, 1}, {0, 1, 1}, {0, 1, 0}, {0, 0, 0}}, // -X
            {{0, 1, 0}, {0, 1, 1}, {1, 1, 1}, {1, 1, 0}}, // +Y
            {{0, 0, 1}, {0, 0, 0}, {1, 0, 0}, {1, 0, 1}}, // -Y
            {{0, 0, 1}, {1, 0, 1}, {1, 1, 1}, {0, 1, 1}}, // +Z
            {{1, 0, 0}, {0, 0, 0}, {0, 1, 0}, {1, 1, 0}}, // -Z
    };

    public static final int[] QUAD_ORDER = {0, 1, 2, 0, 2, 3};

    /** Padded array size: the chunk plus one block on every side. */
    private static final int W = World.CHUNK_SIZE + 2;
    private static final int H = World.SIZE_Y + 2;
    private static final int D = W;

    private ChunkMesher() {}

    /** Immutable padded block snapshot captured on the world/render thread. */
    public static final class Snapshot {
        private final int originX;
        private final int originZ;
        private final byte[] blocks;
        private Snapshot(int originX, int originZ, byte[] blocks) {
            this.originX = originX; this.originZ = originZ; this.blocks = blocks;
        }
        private byte get(int x, int y, int z) {
            int px = x - originX + 1, py = y - World.MIN_Y + 1, pz = z - originZ + 1;
            if (px < 0 || px >= W || py < 0 || py >= H || pz < 0 || pz >= D) return BlockType.AIR;
            return blocks[index(px, py, pz)];
        }
    }

    /** Copies the chunk plus a one-block border before handing data to worker threads. */
    public static Snapshot snapshot(World world, int cx, int cz) {
        int originX = cx * World.CHUNK_SIZE;
        int originZ = cz * World.CHUNK_SIZE;
        return new Snapshot(originX, originZ, world.copyChunkRegion(cx, cz));
    }

    /** hidden may be null. */
    public static MeshData build(World world, int cx, int cz, int[] hidden) {
        return build(snapshot(world, cx, cz), cx, cz, hidden);
    }

    /** CPU-only mesh build from immutable data; safe on worker threads. */
    public static MeshData build(Snapshot snapshot, int cx, int cz, int[] hidden) {
        int originX = cx * World.CHUNK_SIZE;
        int originZ = cz * World.CHUNK_SIZE;
        byte[] b = snapshot.blocks.clone();

        if (hidden != null) {
            int hx = hidden[0] - originX + 1;
            int hy = hidden[1] - World.MIN_Y + 1;
            int hz = hidden[2] - originZ + 1;
            if (hx >= 0 && hx < W && hy >= 0 && hy < H && hz >= 0 && hz < D) {
                b[index(hx, hy, hz)] = BlockType.AIR;
            }
        }

        int[] offsets = new int[6];
        for (int f = 0; f < 6; f++) {
            int[] n = NORMALS[f];
            offsets[f] = (n[1] * D + n[2]) * W + n[0];
        }

        int verts = 0;
        for (int lx = 0; lx < World.CHUNK_SIZE; lx++) {
            for (int ly = World.MIN_Y; ly <= World.MAX_Y; ly++) {
                for (int lz = 0; lz < World.CHUNK_SIZE; lz++) {
                    int i = index(lx + 1, ly - World.MIN_Y + 1, lz + 1);
                    byte t = b[i];
                    if (t == BlockType.AIR || BlockType.isFluid(t)) continue;
                    if (BlockType.isCross(t)) {
                        verts += 12;
                        continue;
                    }
                    for (int f = 0; f < 6; f++) {
                        byte nb = b[i + offsets[f]];
                        if (seeThrough(nb) && !(nb == t && BlockType.isTransparent(t))) verts += 6;
                    }
                }
            }
        }

        long floatCount = (long) verts * FLOATS_PER_VERTEX;
        FloatBuffer fb = allocateMeshBuffer(floatCount);

        for (int lx = 0; lx < World.CHUNK_SIZE; lx++) {
            for (int ly = World.MIN_Y; ly <= World.MAX_Y; ly++) {
                for (int lz = 0; lz < World.CHUNK_SIZE; lz++) {
                    int i = index(lx + 1, ly - World.MIN_Y + 1, lz + 1);
                    byte block = b[i];
                    if (block == BlockType.AIR || BlockType.isFluid(block)) continue;
                    int x = originX + lx;
                    int z = originZ + lz;
                    if (BlockType.isCross(block)) {
                        emitBush(fb, x, ly, z);
                        continue;
                    }
                    for (int f = 0; f < 6; f++) {
                        byte nb = b[i + offsets[f]];
                        if (seeThrough(nb) && !(nb == block && BlockType.isTransparent(block))) {
                            emitFace(fb, x, ly, z, f, block);
                        }
                    }
                }
            }
        }

        fb.flip();
        return new MeshData(fb, verts);
    }

    /** Allocates a bounded native-order direct buffer without int-overflowing byte sizes. */
    private static FloatBuffer allocateMeshBuffer(long floatCount) {
        if (floatCount < 0L || floatCount > MAX_MESH_BYTES / 4L) {
            throw new IllegalStateException("Chunk mesh exceeds " + MAX_MESH_BYTES + " bytes");
        }
        int capacity = (int) floatCount;
        return ByteBuffer.allocateDirect(Math.max(1, capacity) * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
    }

    /** Air and bushes do not hide the faces next to them. */
    private static boolean seeThrough(byte t) {
        return !BlockType.isOpaque(t);
    }

    /** Water surfaces as their own mesh, drawn translucent. Only faces that meet air are drawn. */
    public static MeshData buildWater(World world, int cx, int cz) {
        return buildWater(snapshot(world, cx, cz), cx, cz);
    }

    /** CPU-only water mesh build from immutable data. */
    public static MeshData buildWater(Snapshot snapshot, int cx, int cz) {
        int originX = cx * World.CHUNK_SIZE;
        int originZ = cz * World.CHUNK_SIZE;
        int faceCount = 0;

        // First pass counts visible faces without allocating one object per face.
        for (int lx = 0; lx < World.CHUNK_SIZE; lx++) {
            for (int ly = World.MIN_Y; ly <= World.MAX_Y; ly++) {
                for (int lz = 0; lz < World.CHUNK_SIZE; lz++) {
                    int x = originX + lx, y = ly, z = originZ + lz;
                    byte t = snapshot.get(x, y, z);
                    if (!BlockType.isFluid(t)) continue;
                    for (int f = 0; f < 6; f++) {
                        int[] n = NORMALS[f];
                        byte nb = snapshot.get(x + n[0], y + n[1], z + n[2]);
                        if (BlockType.isFluid(nb) || BlockType.isOpaque(nb)) continue;
                        if (f != 2 && f != 3) {
                            int sx = x + n[0], sz = z + n[2];
                            boolean drop = !BlockType.isOpaque(snapshot.get(sx, y - 1, sz))
                                    && !BlockType.isOpaque(snapshot.get(sx, y - 2, sz));
                            if (!drop) continue;
                        }
                        faceCount++;
                    }
                }
            }
        }

        long floatCount = (long) faceCount * 6L * FLOATS_PER_VERTEX;
        FloatBuffer fb = allocateMeshBuffer(floatCount);

        // Second pass emits directly into the final buffer.
        for (int lx = 0; lx < World.CHUNK_SIZE; lx++) {
            for (int ly = World.MIN_Y; ly <= World.MAX_Y; ly++) {
                for (int lz = 0; lz < World.CHUNK_SIZE; lz++) {
                    int x = originX + lx, y = ly, z = originZ + lz;
                    byte t = snapshot.get(x, y, z);
                    if (!BlockType.isFluid(t)) continue;
                    for (int f = 0; f < 6; f++) {
                        int[] n = NORMALS[f];
                        byte nb = snapshot.get(x + n[0], y + n[1], z + n[2]);
                        if (BlockType.isFluid(nb) || BlockType.isOpaque(nb)) continue;
                        if (f != 2 && f != 3) {
                            int sx = x + n[0], sz = z + n[2];
                            boolean drop = !BlockType.isOpaque(snapshot.get(sx, y - 1, sz))
                                    && !BlockType.isOpaque(snapshot.get(sx, y - 2, sz));
                            if (!drop) continue;
                        }
                        emitWaterFace(fb, snapshot, x, y, z, f, t);
                    }
                }
            }
        }
        fb.flip();
        return new MeshData(fb, faceCount * 6);
    }

    /**
     * Height of the water surface at a corner: the average of the water cells that touch it,
     * so the surface slopes smoothly between levels. A cell with water above it counts as full.
     */
    private static float cornerHeight(Snapshot w, int gx, int y, int gz, byte self) {
        float sum = 0f;
        int n = 0;
        for (int dx = -1; dx <= 0; dx++) {
            for (int dz = -1; dz <= 0; dz++) {
                byte t = w.get(gx + dx, y, gz + dz);
                if (!BlockType.isFluid(t)) continue;
                sum += BlockType.isFluid(w.get(gx + dx, y + 1, gz + dz)) ? 1f : BlockType.fluidHeight(t);
                n++;
            }
        }
        return n == 0 ? BlockType.fluidHeight(self) : sum / n;
    }

    private static void emitWaterFace(FloatBuffer fb, Snapshot world, int x, int y, int z, int f, byte block) {
        int[] n = NORMALS[f];
        float tileU = BlockType.tileFor(block, f) * (1f / BlockType.ATLAS_TILES);
        for (int idx : QUAD_ORDER) {
            float[] c = CORNERS[f][idx];
            float u, v;
            if (n[1] != 0) {
                u = c[0];
                v = c[2];
            } else if (n[0] != 0) {
                u = c[2];
                v = 1f - c[1];
            } else {
                u = 1f - c[0];
                v = 1f - c[1];
            }
            float h = c[1] == 0f ? 0f : cornerHeight(world, x + (int) c[0], y, z + (int) c[2], block);
            fb.put(x + c[0]);
            fb.put(y + h);
            fb.put(z + c[2]);
            fb.put(n[0]);
            fb.put(n[1]);
            fb.put(n[2]);
            fb.put(u);
            fb.put(v);
            fb.put(tileU);
        }
    }

    private static int index(int px, int py, int pz) {
        return (py * D + pz) * W + px;
    }

    private static void emitFace(FloatBuffer fb, int x, int y, int z, int f, byte block) {
        int[] n = NORMALS[f];
        float tileU = BlockType.tileFor(block, f) * (1f / BlockType.ATLAS_TILES);

        for (int idx : QUAD_ORDER) {
            float[] c = CORNERS[f][idx];

            float u, v;
            if (n[1] != 0) {
                u = c[0];
                v = c[2];
            } else if (n[0] != 0) {
                u = c[2];
                v = 1f - c[1];
            } else {
                u = 1f - c[0];
                v = 1f - c[1];
            }

            fb.put(x + c[0]);
            fb.put(y + c[1]);
            fb.put(z + c[2]);
            fb.put(n[0]);
            fb.put(n[1]);
            fb.put(n[2]);
            fb.put(u);
            fb.put(v);
            fb.put(tileU);
        }
    }

    /** Two crossed quads per bush, so it reads as a plant from any side. */
    private static void emitBush(FloatBuffer fb, int x, int y, int z) {
        float tileU = BlockType.TILE_BUSH * (1f / BlockType.ATLAS_TILES);
        emitSprite(fb, x, y, z, new float[][]{{0f, 0f, 0f}, {1f, 0f, 1f}, {1f, 1f, 1f}, {0f, 1f, 0f}}, tileU);
        emitSprite(fb, x, y, z, new float[][]{{1f, 0f, 0f}, {0f, 0f, 1f}, {0f, 1f, 1f}, {1f, 1f, 0f}}, tileU);
    }

    /**
     * One quad. corners: bottom-left, bottom-right, top-right, top-left, each as an offset
     * inside the block. The sprite is visible from both sides.
     */
    private static void emitSprite(FloatBuffer fb, int x, int y, int z, float[][] corners, float tileU) {
        float[][] uv = {{0f, 1f}, {1f, 1f}, {1f, 0f}, {0f, 0f}};
        for (int idx : QUAD_ORDER) {
            fb.put(x + corners[idx][0]);
            fb.put(y + corners[idx][1]);
            fb.put(z + corners[idx][2]);
            fb.put(0f);
            fb.put(1f);
            fb.put(0f);
            fb.put(uv[idx][0]);
            fb.put(uv[idx][1]);
            fb.put(tileU);
        }
    }
}
