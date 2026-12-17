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

    /** Immutable padded block snapshot copied under the World lock before CPU meshing. */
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

    /** Immutable 3x3 snapshot captured atomically by World. */
    public static final class NeighborhoodSnapshot {
        private final Snapshot[] snapshots;
        private final boolean[] modified;

        private NeighborhoodSnapshot(Snapshot[] snapshots, boolean[] modified) {
            this.snapshots = snapshots;
            this.modified = modified;
        }

        public Snapshot center() {
            return snapshots[4];
        }

        public Snapshot neighbor(int dx, int dz) {
            if (dx < -1 || dx > 1 || dz < -1 || dz > 1 || (dx == 0 && dz == 0)) {
                throw new IllegalArgumentException("Invalid LOD neighbor offset");
            }
            return snapshots[(dz + 1) * 3 + dx + 1];
        }

        public boolean centerModified() {
            return modified[4];
        }
    }

    /** Captures all nine chunks and modification flags under one World lock. */
    public static NeighborhoodSnapshot snapshotNeighborhood(World world, int cx, int cz) {
        World.ChunkNeighborhoodData data = world.copyChunkNeighborhood(cx, cz);
        Snapshot[] snapshots = new Snapshot[9];
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                int index = (dz + 1) * 3 + dx + 1;
                snapshots[index] = new Snapshot(
                        (cx + dx) * World.CHUNK_SIZE,
                        (cz + dz) * World.CHUNK_SIZE,
                        data.regions[index]);
            }
        }
        return new NeighborhoodSnapshot(snapshots, data.modified);
    }

    /**
     * Conservative gate for the center chunk's surface-only terrain LOD.
     *
     * This accepts only unmodified chunks whose complete columns are continuous
     * from the world floor to a simple natural surface. Any cave, ore, fluid, tree,
     * plant, custom block, overhang, or unknown block rejects the chunk.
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

    /**
     * Checks only the edge columns of a neighbor that touch this chunk. Its interior
     * may contain edits without affecting this chunk's stitched boundary.
     */
    public static boolean isSafeForLodBoundary(Snapshot neighbor, int dx, int dz) {
        if (neighbor == null || dx < -1 || dx > 1 || dz < -1 || dz > 1
                || (dx == 0 && dz == 0)) return false;
        int size = World.CHUNK_SIZE;
        if (dx != 0 && dz != 0) {
            int x = neighbor.originX + (dx < 0 ? size - 1 : 0);
            int z = neighbor.originZ + (dz < 0 ? size - 1 : 0);
            return isSafeSurfaceColumn(neighbor, x, z);
        }
        if (dx != 0) {
            int x = neighbor.originX + (dx < 0 ? size - 1 : 0);
            for (int i = 0; i < size; i++) {
                if (!isSafeSurfaceColumn(neighbor, x, neighbor.originZ + i)) return false;
            }
            return true;
        }
        int z = neighbor.originZ + (dz < 0 ? size - 1 : 0);
        for (int i = 0; i < size; i++) {
            if (!isSafeSurfaceColumn(neighbor, neighbor.originX + i, z)) return false;
        }
        return true;
    }

    private static boolean isSafeSurfaceColumn(Snapshot snapshot, int x, int z) {
        try {
            int topY = findSurfaceY(snapshot, x, z);
            byte top = snapshot.get(x, topY, z);
            return top == BlockType.GRASS || top == BlockType.DIRT;
        } catch (IllegalStateException unsafe) {
            return false;
        }
    }

    /**
     * Builds the coarse top surface for a chunk already approved by the renderer's
     * neighborhood gate. step=2 is LOD1; step=4 is LOD2. The result is CPU-only;
     * ChunkRenderer publishes it on the GL thread after revision checks.
     */
    public static MeshData buildSurfaceLod(Snapshot snapshot, int cx, int cz, int step, boolean modified) {
        if (snapshot == null) throw new IllegalArgumentException("Snapshot is required");
        if (!isSafeForSurfaceLod(snapshot, modified)) {
            throw new IllegalStateException("Chunk is not eligible for surface LOD");
        }
        if (step != 2 && step != 4) throw new IllegalArgumentException("LOD step must be 2 or 4");

        final int size = World.CHUNK_SIZE;
        final int points = size + 1;
        int[][] heights = new int[points][points];
        byte[][] tops = new byte[points][points];
        int originX = cx * size;
        int originZ = cz * size;

        // A grid vertex at the far edge belongs to the last column INSIDE this chunk.
        // Sampling x=16/z=16 directly would accidentally read the neighboring chunk.
        for (int x = 0; x < points; x++) {
            for (int z = 0; z < points; z++) {
                int sampleX = originX + Math.min(x, size - 1);
                int sampleZ = originZ + Math.min(z, size - 1);
                int topY = findSurfaceY(snapshot, sampleX, sampleZ);
                byte top = snapshot.get(sampleX, topY, sampleZ);
                if (top != BlockType.GRASS && top != BlockType.DIRT) {
                    throw new IllegalStateException("LOD surface sample is not natural terrain");
                }
                heights[x][z] = topY + 1;
                tops[x][z] = top;
            }
        }

        // Keep a full-resolution border band around every chunk edge. Coarse cells
        // are emitted only in the interior, where their edges align to this band.
        // The extra capacity also reserves the maximum four sides of transition walls.
        int maxVertices = size * size * 6 + size * 4 * 6;
        FloatBuffer fb = allocateMeshBuffer((long) maxVertices * FLOATS_PER_VERTEX);

        for (int x = 0; x < size; x++) {
            for (int z = 0; z < size; z++) {
                boolean border = x < step || z < step
                        || x >= size - step || z >= size - step;
                if (border) {
                    emitSurfaceCell(fb, originX, originZ, x, z, x + 1, z + 1,
                            heights, tops);
                } else if (x % step == 0 && z % step == 0) {
                    emitSurfaceCell(fb, originX, originZ, x, z,
                            Math.min(size - step, x + step),
                            Math.min(size - step, z + step), heights, tops);
                }
            }
        }

        // Bridge vertical differences to adjacent chunks. If a segment changes
        // which side is higher halfway along, refuse LOD for this chunk rather
        // than emit an ambiguous or potentially cracked transition.
        emitBoundaryWalls(fb, snapshot, originX, originZ, heights, tops);
        fb.flip();
        return new MeshData(fb, fb.limit() / FLOATS_PER_VERTEX);
    }

    private static int findSurfaceY(Snapshot snapshot, int x, int z) {
        boolean reachedAir = false;
        int topY = World.MIN_Y - 1;
        byte topBlock = BlockType.AIR;
        for (int y = World.MIN_Y; y <= World.MAX_Y; y++) {
            byte block = snapshot.get(x, y, z);
            if (block == BlockType.AIR) {
                reachedAir = true;
                continue;
            }
            if (reachedAir) {
                throw new IllegalStateException("LOD boundary contains a cave or overhang");
            }
            if (block != BlockType.UNBREAKABLE && block != BlockType.STONE
                    && block != BlockType.DIRT && block != BlockType.GRASS) {
                throw new IllegalStateException("LOD boundary contains a special block");
            }
            if ((y == World.MIN_Y || y == World.MIN_Y + 1)
                    && block != BlockType.UNBREAKABLE) {
                throw new IllegalStateException("LOD boundary has an unsafe world base");
            }
            topY = y;
            topBlock = block;
        }
        if (!reachedAir || (topBlock != BlockType.GRASS && topBlock != BlockType.DIRT)) {
            throw new IllegalStateException("LOD boundary surface is not natural terrain");
        }
        return topY;
    }

    private static void emitSurfaceCell(FloatBuffer fb, int originX, int originZ,
                                        int x0, int z0, int x1, int z1,
                                        int[][] heights, byte[][] tops) {
        float[] p00 = {originX + x0, heights[x0][z0], originZ + z0};
        float[] p01 = {originX + x0, heights[x0][z1], originZ + z1};
        float[] p11 = {originX + x1, heights[x1][z1], originZ + z1};
        float[] p10 = {originX + x1, heights[x1][z0], originZ + z0};

        emitSurfaceTriangle(fb, p00, p01, p11,
                tops[x0][z0], tops[x0][z1], tops[x1][z1], x0, z0, x1, z1);
        emitSurfaceTriangle(fb, p00, p11, p10,
                tops[x0][z0], tops[x1][z1], tops[x1][z0], x0, z0, x1, z1);
    }

    private static void emitBoundaryWalls(FloatBuffer fb, Snapshot snapshot,
                                          int originX, int originZ,
                                          int[][] heights, byte[][] tops) {
        int size = World.CHUNK_SIZE;

        // At a corner, the two edge transitions and the diagonal neighbor must
        // agree on the lower endpoint. Otherwise their wall polygons would meet
        // with different heights and could leave a rasterization crack.
        validateLodCorners(snapshot, originX, originZ, heights);

        for (int i = 0; i < size; i++) {
            // West (-X): the neighbor is one block outside this chunk.
            emitBoundaryWall(fb, originX, originZ + i, false, 1,
                    heights[0][i], heights[0][i + 1],
                    tops[0][i], tops[0][i + 1],
                    surfaceHeight(snapshot, originX - 1, originZ + i),
                    surfaceHeight(snapshot, originX - 1, originZ + i + 1));
            // East (+X).
            emitBoundaryWall(fb, originX + size, originZ + i, false, 0,
                    heights[size][i], heights[size][i + 1],
                    tops[size][i], tops[size][i + 1],
                    surfaceHeight(snapshot, originX + size, originZ + i),
                    surfaceHeight(snapshot, originX + size, originZ + i + 1));
            // North (-Z).
            emitBoundaryWall(fb, originX + i, originZ, true, 5,
                    heights[i][0], heights[i + 1][0],
                    tops[i][0], tops[i + 1][0],
                    surfaceHeight(snapshot, originX + i, originZ - 1),
                    surfaceHeight(snapshot, originX + i + 1, originZ - 1));
            // South (+Z).
            emitBoundaryWall(fb, originX + i, originZ + size, true, 4,
                    heights[i][size], heights[i + 1][size],
                    tops[i][size], tops[i + 1][size],
                    surfaceHeight(snapshot, originX + i, originZ + size),
                    surfaceHeight(snapshot, originX + i + 1, originZ + size));
        }
    }

    private static int surfaceHeight(Snapshot snapshot, int x, int z) {
        return findSurfaceY(snapshot, x, z) + 1;
    }

    private static void validateLodCorners(Snapshot snapshot, int originX, int originZ,
                                           int[][] heights) {
        int size = World.CHUNK_SIZE;
        // Northwest: west edge, north edge, and the diagonal NW column.
        validateLodCorner(snapshot, heights[0][0],
                originX - 1, originZ,
                originX, originZ - 1,
                originX - 1, originZ - 1);
        // Northeast.
        validateLodCorner(snapshot, heights[size][0],
                originX + size, originZ,
                originX + size - 1, originZ - 1,
                originX + size, originZ - 1);
        // Southwest.
        validateLodCorner(snapshot, heights[0][size],
                originX - 1, originZ + size - 1,
                originX, originZ + size,
                originX - 1, originZ + size);
        // Southeast.
        validateLodCorner(snapshot, heights[size][size],
                originX + size, originZ + size - 1,
                originX + size - 1, originZ + size,
                originX + size, originZ + size);
    }

    private static void validateLodCorner(Snapshot snapshot, int ownHeight,
                                          int sideAX, int sideAZ, int sideBX, int sideBZ,
                                          int diagonalX, int diagonalZ) {
        int sideA = surfaceHeight(snapshot, sideAX, sideAZ);
        int sideB = surfaceHeight(snapshot, sideBX, sideBZ);
        int diagonal = surfaceHeight(snapshot, diagonalX, diagonalZ);
        if (sideA != sideB || sideA != diagonal) {
            throw new IllegalStateException("LOD corner neighbors disagree; keep chunk at LOD0");
        }
        if (ownHeight < World.MIN_Y || ownHeight > World.MAX_Y + 1) {
            throw new IllegalStateException("LOD corner height is outside world bounds");
        }
    }

    private static void emitBoundaryWall(FloatBuffer fb, int planeX, int planeZ,
                                         boolean alongX, int face,
                                         int ownA, int ownB, byte blockA, byte blockB,
                                         int neighborA, int neighborB) {
        int diffA = ownA - neighborA;
        int diffB = ownB - neighborB;
        if (diffA <= 0 && diffB <= 0) return;

        float ax = planeX;
        float az = planeZ;
        float bx = alongX ? planeX + 1f : planeX;
        float bz = alongX ? planeZ : planeZ + 1f;
        float[] lowA = {ax, neighborA, az};
        float[] highA = {ax, ownA, az};
        float[] lowB = {bx, neighborB, bz};
        float[] highB = {bx, ownB, bz};

        if (diffA >= 0 && diffB >= 0) {
            emitWallQuad(fb, lowA, highA, highB, lowB, face, blockA, blockB);
            return;
        }

        // The two terrain profiles cross inside this one-block edge segment.
        // Split at their exact linear intersection and emit only the triangle
        // belonging to the side on which this chunk is higher.
        float t = (float) diffA / (float) (diffA - diffB);
        float ix = ax + (bx - ax) * t;
        float iz = az + (bz - az) * t;
        float iy = neighborA + (neighborB - neighborA) * t;
        float[] intersection = {ix, iy, iz};
        if (diffA > 0) {
            emitWallTriangle(fb, lowA, highA, intersection, face,
                    blockA, blockA, blockB);
        } else {
            emitWallTriangle(fb, intersection, highB, lowB, face,
                    blockA, blockB, blockB);
        }
    }

    private static void emitWallQuad(FloatBuffer fb, float[] lowA, float[] highA,
                                     float[] highB, float[] lowB, int face,
                                     byte blockA, byte blockB) {
        if (face == 1 || face == 4) {
            emitWallVertex(fb, lowA, face, blockA, 0f, 1f);
            emitWallVertex(fb, lowB, face, blockB, 1f, 1f);
            emitWallVertex(fb, highB, face, blockB, 1f, 0f);
            emitWallVertex(fb, lowA, face, blockA, 0f, 1f);
            emitWallVertex(fb, highB, face, blockB, 1f, 0f);
            emitWallVertex(fb, highA, face, blockA, 0f, 0f);
        } else {
            emitWallVertex(fb, lowA, face, blockA, 0f, 1f);
            emitWallVertex(fb, highA, face, blockA, 0f, 0f);
            emitWallVertex(fb, highB, face, blockB, 1f, 0f);
            emitWallVertex(fb, lowA, face, blockA, 0f, 1f);
            emitWallVertex(fb, highB, face, blockB, 1f, 0f);
            emitWallVertex(fb, lowB, face, blockB, 1f, 1f);
        }
    }

    private static void emitWallTriangle(FloatBuffer fb, float[] a, float[] b, float[] c,
                                         int face, byte blockA, byte blockB, byte blockC) {
        if (face == 1 || face == 4) {
            emitWallVertex(fb, a, face, blockA, 0f, 1f);
            emitWallVertex(fb, c, face, blockC, 1f, 0f);
            emitWallVertex(fb, b, face, blockB, 0f, 0f);
        } else {
            emitWallVertex(fb, a, face, blockA, 0f, 1f);
            emitWallVertex(fb, b, face, blockB, 0f, 0f);
            emitWallVertex(fb, c, face, blockC, 1f, 0f);
        }
    }

    private static void emitWallVertex(FloatBuffer fb, float[] p, int face,
                                       byte block, float u, float v) {
        int[] normal = NORMALS[face];
        int tile = BlockType.tileFor(block, face);
        fb.put(p[0]).put(p[1]).put(p[2]);
        fb.put(normal[0]).put(normal[1]).put(normal[2]);
        fb.put(u).put(v);
        fb.put(tile * (1f / BlockType.ATLAS_TILES));
    }

    private static void emitSurfaceTriangle(FloatBuffer fb, float[] a, float[] b, float[] c,
                                            byte blockA, byte blockB, byte blockC,
                                            int x0, int z0, int x1, int z1) {
        float abx = b[0] - a[0], aby = b[1] - a[1], abz = b[2] - a[2];
        float acx = c[0] - a[0], acy = c[1] - a[1], acz = c[2] - a[2];
        float nx = aby * acz - abz * acy;
        float ny = abz * acx - abx * acz;
        float nz = abx * acy - aby * acx;
        float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (length < 0.000001f) {
            nx = 0f; ny = 1f; nz = 0f;
        } else {
            nx /= length; ny /= length; nz /= length;
        }
        emitSurfaceVertex(fb, a, nx, ny, nz, blockA, a[0], a[2]);
        emitSurfaceVertex(fb, b, nx, ny, nz, blockB, b[0], b[2]);
        emitSurfaceVertex(fb, c, nx, ny, nz, blockC, c[0], c[2]);
    }

    private static void emitSurfaceVertex(FloatBuffer fb, float[] p, float nx, float ny, float nz,
                                          byte block, float u, float v) {
        int tile = BlockType.tileFor(block, 2);
        fb.put(p[0]).put(p[1]).put(p[2]);
        fb.put(nx).put(ny).put(nz);
        fb.put(u).put(v);
        fb.put(tile * (1f / BlockType.ATLAS_TILES));
    }

    /** hidden may be null. */
    public static MeshData build(World world, int cx, int cz, int[] hidden) {
        return build(snapshot(world, cx, cz), cx, cz, hidden);
    }

    /**
     * Compatibility entry point that combines the separated terrain and object
     * layers into the single mesh expected by older callers.
     */
    public static MeshData build(Snapshot snapshot, int cx, int cz, int[] hidden) {
        MeshParts parts = buildSeparated(snapshot, cx, cz, hidden);
        long totalVertices = (long) parts.terrain.vertexCount + parts.objects.vertexCount;
        if (totalVertices > Integer.MAX_VALUE) {
            throw new IllegalStateException("Chunk mesh vertex count overflow");
        }
        FloatBuffer combined = allocateMeshBuffer(totalVertices * FLOATS_PER_VERTEX);
        combined.put(parts.terrain.buffer.duplicate());
        combined.put(parts.objects.buffer.duplicate());
        combined.flip();
        return new MeshData(combined, (int) totalVertices);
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

    /** Each crossed plant is emitted as two quads (six vertices each). */
    private static int countCrossVertices(byte[] blocks) {
        int count = 0;
        for (int x = 0; x < World.CHUNK_SIZE; x++) {
            for (int y = 0; y < World.SIZE_Y; y++) {
                for (int z = 0; z < World.CHUNK_SIZE; z++) {
                    if (BlockType.isCross(blocks[index(x + 1, y + 1, z + 1)])) {
                        count = Math.addExact(count, 12);
                    }
                }
            }
        }
        return count;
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
