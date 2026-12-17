package com.noxel3d.world;

import java.util.Arrays;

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

    /**
     * Conservative gate for a future surface-only terrain LOD.
     *
     * This deliberately accepts only untouched chunks whose complete columns are
     * continuous from the world floor to a simple natural surface. Any cave, ore,
     * fluid, tree, plant, custom block, overhang, or unknown block rejects the chunk.
     * It does not build or activate an LOD mesh.
     */
    public static boolean isSafeForSurfaceLod(Snapshot snapshot, boolean modified) {
        if (snapshot == null || modified) return false;
        for (int lx = 0; lx < World.CHUNK_SIZE; lx++) {
            for (int lz = 0; lz < World.CHUNK_SIZE; lz++) {
                boolean reachedAir = false;
                byte topBlock = BlockType.AIR;
                for (int y = World.MIN_Y; y <= World.MAX_Y; y++) {
                    byte block = snapshot.get(snapshot.originX + lx, y, snapshot.originZ + lz);
                    if (block == BlockType.AIR) {
                        reachedAir = true;
                        continue;
                    }
                    // A solid block after air means a cave roof, floating block, or overhang.
                    if (reachedAir) return false;
                    if (BlockType.isFluid(block) || BlockType.isCross(block)
                            || block == BlockType.LOG || block == BlockType.LEAVES) return false;
                    if (block != BlockType.UNBREAKABLE && block != BlockType.STONE
                            && block != BlockType.DIRT && block != BlockType.GRASS) return false;
                    topBlock = block;
                    if ((y == World.MIN_Y || y == World.MIN_Y + 1)
                            && block != BlockType.UNBREAKABLE) return false;
                }
                // Only natural grassland or dry dirt shoreline is eligible.
                if (!reachedAir || (topBlock != BlockType.GRASS && topBlock != BlockType.DIRT)) return false;
            }
        }
        return true;
    }

    /** hidden may be null. */
    public static MeshData build(World world, int cx, int cz, int[] hidden) {
        return build(snapshot(world, cx, cz), cx, cz, hidden);
    }

    /**
     * Builds visually separated terrain and built-in vegetation/object geometry.
     * Visibility still considers all neighboring blocks, including blocks emitted
     * into the other mesh, so this is a lossless layer split rather than an LOD.
     */
    public static MeshParts buildSeparated(Snapshot snapshot, int cx, int cz, int[] hidden) {
        int originX = cx * World.CHUNK_SIZE, originZ = cz * World.CHUNK_SIZE;
        byte[] blocks = snapshot.blocks.clone();
        if (hidden != null) {
            int hx = hidden[0] - originX + 1, hy = hidden[1] - World.MIN_Y + 1, hz = hidden[2] - originZ + 1;
            if (hx >= 0 && hx < W && hy >= 0 && hy < H && hz >= 0 && hz < D) {
                blocks[index(hx, hy, hz)] = BlockType.AIR;
            }
        }
        int terrainQuads = countGreedyFaces(blocks, false);
        int objectQuads = countGreedyFaces(blocks, true);
        int objectVertices = Math.addExact(Math.multiplyExact(objectQuads, 6), countCrossVertices(blocks));
        int terrainVertices = Math.multiplyExact(terrainQuads, 6);
        long totalBytes = ((long) terrainVertices + objectVertices) * FLOATS_PER_VERTEX * 4L;
        if (totalBytes > MAX_MESH_BYTES) {
            throw new IllegalStateException("Chunk mesh exceeds " + MAX_MESH_BYTES + " bytes");
        }
        FloatBuffer terrain = allocateMeshBuffer((long) terrainVertices * FLOATS_PER_VERTEX);
        FloatBuffer objects = allocateMeshBuffer((long) objectVertices * FLOATS_PER_VERTEX);
        emitGreedyFaces(terrain, blocks, originX, originZ, false);
        emitGreedyFaces(objects, blocks, originX, originZ, true);
        emitCrossBlocks(objects, blocks, originX, originZ);
        terrain.flip();
        objects.flip();
        return new MeshParts(new MeshData(terrain, terrainVertices),
                new MeshData(objects, objectVertices));
    }

    private static boolean isObjectBlock(byte block) {
        return block == BlockType.LOG || block == BlockType.LEAVES || BlockType.isCross(block);
    }

    /** Counts only faces belonging to the requested visual layer. */
    private static int countGreedyFaces(byte[] blocks, boolean objects) {
        int count = 0;
        for (int face = 0; face < 6; face++) {
            int slices = face == 2 || face == 3 ? World.SIZE_Y : World.CHUNK_SIZE;
            int height = face == 2 || face == 3 ? World.CHUNK_SIZE : World.SIZE_Y;
            int[] mask = new int[World.CHUNK_SIZE * height];
            for (int slice = 0; slice < slices; slice++) {
                fillFaceMask(blocks, face, slice, mask, objects);
                count += consumeGreedyMask(mask, World.CHUNK_SIZE, height, null, face, slice, 0, 0, false);
            }
        }
        return count;
    }

    /** Legacy combined-layer helper retained for existing callers. */
    private static int countGreedyFaces(byte[] blocks) {
        return Math.addExact(countGreedyFaces(blocks, false), countGreedyFaces(blocks, true));
    }

    /** Emits faces belonging to one visual layer. */
    private static void emitGreedyFaces(FloatBuffer fb, byte[] blocks, int originX, int originZ, boolean objects) {
        for (int face = 0; face < 6; face++) {
            int slices = face == 2 || face == 3 ? World.SIZE_Y : World.CHUNK_SIZE;
            int height = face == 2 || face == 3 ? World.CHUNK_SIZE : World.SIZE_Y;
            int[] mask = new int[World.CHUNK_SIZE * height];
            for (int slice = 0; slice < slices; slice++) {
                fillFaceMask(blocks, face, slice, mask, objects);
                consumeGreedyMask(mask, World.CHUNK_SIZE, height, fb, face, slice, originX, originZ, true);
            }
        }
    }

    /** Legacy combined-layer helper retained for existing callers. */
    private static void emitGreedyFaces(FloatBuffer fb, byte[] blocks, int originX, int originZ) {
        emitGreedyFaces(fb, blocks, originX, originZ, false);
        emitGreedyFaces(fb, blocks, originX, originZ, true);
    }

    /** -1 means hidden; otherwise the atlas tile identifies merge-compatible faces. */
    private static void fillFaceMask(byte[] blocks, int face, int slice, int[] mask, boolean objects) {
        Arrays.fill(mask, -1);
        int width = World.CHUNK_SIZE, height = face == 2 || face == 3 ? World.CHUNK_SIZE : World.SIZE_Y;
        for (int v = 0; v < height; v++) for (int u = 0; u < width; u++) {
            int lx, ly, lz;
            if (face == 0 || face == 1) { lx = slice; ly = v; lz = u; }
            else if (face == 2 || face == 3) { lx = u; ly = slice; lz = v; }
            else { lx = u; ly = v; lz = slice; }
            int at = index(lx + 1, ly + 1, lz + 1);
            byte block = blocks[at];
            if (block == BlockType.AIR || BlockType.isFluid(block) || BlockType.isCross(block)
                    || isObjectBlock(block) != objects) continue;
            int offset;
            switch (face) {
                case 0: offset = 1; break;
                case 1: offset = -1; break;
                case 2: offset = W * D; break;
                case 3: offset = -W * D; break;
                case 4: offset = W; break;
                default: offset = -W;
            }
            byte neighbor = blocks[at + offset];
            if (seeThrough(neighbor) && !(neighbor == block && BlockType.isTransparent(block)))
                mask[v * width + u] = BlockType.tileFor(block, face);
        }
    }

    /** Greedily merges equal atlas tiles into rectangles. */
    private static int consumeGreedyMask(int[] mask, int width, int height, FloatBuffer fb,
                                         int face, int slice, int originX, int originZ, boolean emit) {
        int quads = 0;
        for (int v = 0; v < height; v++) for (int u = 0; u < width; u++) {
            int tile = mask[v * width + u];
            if (tile < 0) continue;
            int rw = 1;
            while (u + rw < width && mask[v * width + u + rw] == tile) rw++;
            int rh = 1;
            boolean extend = true;
            while (v + rh < height && extend) {
                for (int x = 0; x < rw; x++) if (mask[(v + rh) * width + u + x] != tile) { extend = false; break; }
                if (extend) rh++;
            }
            if (emit) emitGreedyFace(fb, face, slice, u, v, rw, rh, tile, originX, originZ);
            for (int y = 0; y < rh; y++) Arrays.fill(mask, (v + y) * width + u, (v + y) * width + u + rw, -1);
            quads++;
        }
        return quads;
    }

    private static void emitGreedyFace(FloatBuffer fb, int face, int slice, int u, int v,
                                       int rw, int rh, int tile, int originX, int originZ) {
        float planeX = originX + slice, planeY = World.MIN_Y + slice, planeZ = originZ + slice;
        if (face == 0) planeX += 1f;
        if (face == 2) planeY += 1f;
        if (face == 4) planeZ += 1f;
        float tileU = tile * (1f / BlockType.ATLAS_TILES);
        for (int idx : QUAD_ORDER) {
            float[] c = CORNERS[face][idx];
            float x, y, z, tu, tv;
            if (face == 0 || face == 1) {
                x = planeX; y = World.MIN_Y + v + c[1] * rh; z = originZ + u + c[2] * rw;
                tu = c[2] * rw; tv = (1f - c[1]) * rh;
            } else if (face == 2 || face == 3) {
                x = originX + u + c[0] * rw; y = planeY; z = originZ + v + c[2] * rh;
                tu = c[0] * rw; tv = c[2] * rh;
            } else {
                x = originX + u + c[0] * rw; y = World.MIN_Y + v + c[1] * rh; z = planeZ;
                tu = (1f - c[0]) * rw; tv = (1f - c[1]) * rh;
            }
            int[] n = NORMALS[face];
            fb.put(x).put(y).put(z).put(n[0]).put(n[1]).put(n[2]).put(tu).put(tv).put(tileU);
        }
    }

    private static void emitCrossBlocks(FloatBuffer fb, byte[] blocks, int originX, int originZ) {
        for (int x = 0; x < World.CHUNK_SIZE; x++)
            for (int y = 0; y < World.SIZE_Y; y++)
                for (int z = 0; z < World.CHUNK_SIZE; z++)
                    if (BlockType.isCross(blocks[index(x + 1, y + 1, z + 1)]))
                        emitBush(fb, originX + x, World.MIN_Y + y, originZ + z);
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
