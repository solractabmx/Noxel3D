package com.noxel3d.world;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Infinite voxel world stored as chunks. Chunks are generated on first access.
 * Chunks the player has edited are kept in memory. Every block change is also
 * recorded so it can be sent to other players. World mutation stays on the GL thread;
 * copyChunkRegion() provides a synchronized immutable snapshot for mesh workers.
 */
public final class World {

    public static final int CHUNK_SIZE = 16;
    /** The lowest and highest block heights. The world goes far down, so it can be dug deep. */
    public static final int MIN_Y = -64;
    public static final int MAX_Y = 47;
    /** Number of block heights in a chunk column. */
    public static final int SIZE_Y = MAX_Y - MIN_Y + 1;
    public static final int SURFACE_Y = 5;

    private static final int OFFSET = 1 << 20;
    private static final long MASK21 = 0x1FFFFFL;

    private final Map<Long, Chunk> chunks = new HashMap<>();
    private final Map<Long, Byte> edits = new ConcurrentHashMap<>();
    private final WorldMode mode;
    private final PerlinNoise noise;
    private final long seed;
    private Chunk lastChunk;
    private int lastCx;
    private int lastCz;

    public World(WorldMode mode, long seed) {
        this.mode = mode;
        this.seed = seed;
        this.noise = new PerlinNoise(seed);
    }

    public long seed() {
        return seed;
    }

    public WorldMode mode() {
        return mode;
    }

    /** Grass height at block column (x, z). Flat worlds are the same everywhere. */
    public int surfaceHeight(int x, int z) {
        return mode == WorldMode.TERRAIN ? WorldGenerator.terrainHeight(noise, x, z) : SURFACE_Y;
    }

    public static int chunkCoord(int blockCoord) {
        return Math.floorDiv(blockCoord, CHUNK_SIZE);
    }

    public static long chunkKey(int cx, int cz) {
        return ((long) cx << 32) | (cz & 0xffffffffL);
    }

    public static long encodeKey(int x, int y, int z) {
        return ((long) (x + OFFSET) << 42) | ((long) (z + OFFSET) << 21) | ((long) y & MASK21);
    }

    public static int keyX(long k) {
        return (int) (k >>> 42) - OFFSET;
    }

    public static int keyY(long k) {
        int v = (int) (k & MASK21);
        return v >= (1 << 20) ? v - (1 << 21) : v;
    }

    public static int keyZ(long k) {
        return (int) ((k >>> 21) & MASK21) - OFFSET;
    }

    public int loadedChunkCount() {
        return chunks.size();
    }

    /** Whether the chunk holding (x, z) is loaded. Used by water flow, which must not generate chunks. */
    public synchronized boolean isLoaded(int x, int z) {
        return chunks.containsKey(chunkKey(chunkCoord(x), chunkCoord(z)));
    }

    public byte get(int x, int y, int z) {
        if (y < MIN_Y || y > MAX_Y) return BlockType.AIR;
        Chunk c = getChunk(chunkCoord(x), chunkCoord(z));
        return c.get(Math.floorMod(x, CHUNK_SIZE), y, Math.floorMod(z, CHUNK_SIZE));
    }

    /** Reads an already generated chunk without triggering synchronous terrain generation. */
    public synchronized byte getLoaded(int x, int y, int z) {
        if (y < MIN_Y || y > MAX_Y) return BlockType.AIR;
        Chunk c = chunks.get(chunkKey(chunkCoord(x), chunkCoord(z)));
        if (c == null) return BlockType.AIR;
        return c.get(Math.floorMod(x, CHUNK_SIZE), y, Math.floorMod(z, CHUNK_SIZE));
    }

    /** Water flow. Every change marks its neighbours for re-evaluation. */
    public final FluidFlow flow = new FluidFlow();

    public synchronized void set(int x, int y, int z, byte type) {
        if (y < MIN_Y || y > MAX_Y) return;
        if (get(x, y, z) == type) return;
        Chunk c = getChunk(chunkCoord(x), chunkCoord(z));
        c.set(Math.floorMod(x, CHUNK_SIZE), y, Math.floorMod(z, CHUNK_SIZE), type);
        edits.put(encodeKey(x, y, z), type);
        flow.markChanged(x, y, z);
    }

    /** Number of saved block edits, without allocating a snapshot. */
    public synchronized int editCount() {
        return edits.size();
    }

    /** Every block changed by players so far. Safe to call from any thread. */
    public synchronized Map<Long, Byte> editsSnapshot() {
        return new HashMap<>(edits);
    }

    /** Generates detached chunk data. Safe for worker threads: it does not access the loaded-chunk map. */
    public Chunk generateChunkData(int cx, int cz) {
        Chunk chunk = new Chunk(cx, cz);
        WorldGenerator.generateChunk(chunk, mode, noise, seed);
        return chunk;
    }

    /** Publishes worker-generated data. Call only from the GL/world thread. */
    public synchronized void installGeneratedChunk(Chunk generated) {
        if (generated == null) return;
        long key = chunkKey(generated.cx, generated.cz);
        if (!chunks.containsKey(key)) {
            chunks.put(key, generated);
            lastChunk = null;
        }
    }

    /** Whether an already loaded chunk has player edits; does not generate terrain. */
    public synchronized boolean isChunkModified(int cx, int cz) {
        Chunk chunk = chunks.get(chunkKey(cx, cz));
        return chunk != null && chunk.isModified();
    }

    /** True when the chunk data is already available without triggering generation. */
    public synchronized boolean hasChunk(int cx, int cz) {
        return chunks.containsKey(chunkKey(cx, cz));
    }

    /**
     * Copies one chunk and its one-block border under the world lock.
     * Layout matches ChunkMesher's padded snapshot; missing columns are treated as air.
     */
    /** Immutable block data for a 3x3 neighborhood, captured under one world lock. */
    public static final class ChunkNeighborhoodData {
        public final byte[][] regions;
        public final boolean[] modified;

        private ChunkNeighborhoodData(byte[][] regions, boolean[] modified) {
            this.regions = regions;
            this.modified = modified;
        }
    }

    public synchronized byte[] copyChunkRegion(int cx, int cz) {
        return copyChunkRegionLocked(cx, cz);
    }

    /**
     * Atomically copies the center chunk and its eight neighbors. Array index is
     * (dz + 1) * 3 + (dx + 1), so the center is index 4.
     */
    public synchronized ChunkNeighborhoodData copyChunkNeighborhood(int cx, int cz) {
        byte[][] regions = new byte[9][];
        boolean[] modified = new boolean[9];
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                int index = (dz + 1) * 3 + dx + 1;
                int nx = cx + dx;
                int nz = cz + dz;
                Chunk chunk = chunks.get(chunkKey(nx, nz));
                if (chunk == null) {
                    throw new IllegalStateException("LOD neighborhood is incomplete");
                }
                modified[index] = chunk.isModified();
                regions[index] = copyChunkRegionLocked(nx, nz);
            }
        }
        return new ChunkNeighborhoodData(regions, modified);
    }

    /** Caller must hold this World monitor. */
    private byte[] copyChunkRegionLocked(int cx, int cz) {
        final int width = CHUNK_SIZE + 2;
        final int depth = CHUNK_SIZE + 2;
        final int height = SIZE_Y + 2;
        final int originX = cx * CHUNK_SIZE;
        final int originZ = cz * CHUNK_SIZE;
        byte[] copy = new byte[width * height * depth];

        for (int py = 0; py < height; py++) {
            int y = py - 1 + MIN_Y;
            if (y < MIN_Y || y > MAX_Y) continue;
            for (int pz = 0; pz < depth; pz++) {
                int z = originZ + pz - 1;
                int chunkZ = chunkCoord(z);
                for (int px = 0; px < width; px++) {
                    int x = originX + px - 1;
                    Chunk chunk = chunks.get(chunkKey(chunkCoord(x), chunkZ));
                    if (chunk == null) continue;
                    int index = (py * depth + pz) * width + px;
                    copy[index] = chunk.get(Math.floorMod(x, CHUNK_SIZE), y,
                            Math.floorMod(z, CHUNK_SIZE));
                }
            }
        }
        return copy;
    }

    public synchronized Chunk getChunk(int cx, int cz) {
        if (lastChunk != null && cx == lastCx && cz == lastCz) return lastChunk;
        long key = chunkKey(cx, cz);
        Chunk c = chunks.get(key);
        if (c == null) {
            c = new Chunk(cx, cz);
            WorldGenerator.generateChunk(c, mode, noise, seed);
            chunks.put(key, c);
        }
        lastChunk = c;
        lastCx = cx;
        lastCz = cz;
        return c;
    }

    /** Drops chunk data farther than radius chunks, except chunks the player has edited. */
    public synchronized void unloadOutside(int cx, int cz, int radius) {
        if (radius < 0) throw new IllegalArgumentException("radius must be >= 0");
        lastChunk = null;
        Iterator<Chunk> it = chunks.values().iterator();
        while (it.hasNext()) {
            Chunk c = it.next();
            long dx = Math.abs((long) c.cx - (long) cx);
            long dz = Math.abs((long) c.cz - (long) cz);
            if ((dx > radius || dz > radius) && !c.isModified()) {
                it.remove();
            }
        }
    }

    /** DDA ray traversal modes. */
    private static final int RAY_ANY = 0;
    private static final int RAY_SOLID = 1;
    private static final int RAY_PLACE = 2;

    /**
     * Traverses voxel boundaries instead of sampling every 0.05 world units.
     * Direction is not normalized here, preserving the old maxDist parameter semantics.
     */
    private int[] raycast(float ox, float oy, float oz,
                          float dx, float dy, float dz,
                          float maxDist, int mode) {
        if (!Float.isFinite(ox) || !Float.isFinite(oy) || !Float.isFinite(oz)
                || !Float.isFinite(dx) || !Float.isFinite(dy) || !Float.isFinite(dz)
                || !Float.isFinite(maxDist) || maxDist < 0f
                || (dx == 0f && dy == 0f && dz == 0f)) {
            return null;
        }

        int x = (int) Math.floor(ox);
        int y = (int) Math.floor(oy);
        int z = (int) Math.floor(oz);
        int stepX = dx > 0f ? 1 : dx < 0f ? -1 : 0;
        int stepY = dy > 0f ? 1 : dy < 0f ? -1 : 0;
        int stepZ = dz > 0f ? 1 : dz < 0f ? -1 : 0;

        double deltaX = stepX == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dx);
        double deltaY = stepY == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dy);
        double deltaZ = stepZ == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dz);
        double maxX = stepX > 0 ? (x + 1.0 - ox) / dx
                : stepX < 0 ? (ox - x) / -dx : Double.POSITIVE_INFINITY;
        double maxY = stepY > 0 ? (y + 1.0 - oy) / dy
                : stepY < 0 ? (oy - y) / -dy : Double.POSITIVE_INFINITY;
        double maxZ = stepZ > 0 ? (z + 1.0 - oz) / dz
                : stepZ < 0 ? (oz - z) / -dz : Double.POSITIVE_INFINITY;

        int prevX = x, prevY = y, prevZ = z;
        boolean first = true;
        while (true) {
            byte type = getLoaded(x, y, z);
            boolean hit = type != BlockType.AIR
                    && (mode != RAY_SOLID || !BlockType.isFluid(type));
            if (hit) {
                if (mode == RAY_PLACE) {
                    if (first) return null;
                    return new int[]{x, y, z, prevX, prevY, prevZ};
                }
                return new int[]{x, y, z};
            }

            first = false;
            prevX = x;
            prevY = y;
            prevZ = z;

            double next = Math.min(maxX, Math.min(maxY, maxZ));
            if (next > maxDist || Double.isInfinite(next)) return null;

            // Advance one axis per iteration; this also checks edge/corner-adjacent cells.
            if (maxX <= maxY && maxX <= maxZ) {
                x += stepX;
                maxX += deltaX;
            } else if (maxY <= maxZ) {
                y += stepY;
                maxY += deltaY;
            } else {
                z += stepZ;
                maxZ += deltaZ;
            }
        }
    }

    /** Ray test for placing blocks. Returns hit cell and previous empty cell. */
    public int[] raycastPlace(float ox, float oy, float oz, float dx, float dy, float dz, float maxDist) {
        return raycast(ox, oy, oz, dx, dy, dz, maxDist, RAY_PLACE);
    }

    /** First non-air block along the ray, water included. */
    public int[] raycastAny(float ox, float oy, float oz, float dx, float dy, float dz, float maxDist) {
        return raycast(ox, oy, oz, dx, dy, dz, maxDist, RAY_ANY);
    }

    /** First solid block along the ray, excluding fluids. */
    public int[] raycastSolid(float ox, float oy, float oz, float dx, float dy, float dz, float maxDist) {
        return raycast(ox, oy, oz, dx, dy, dz, maxDist, RAY_SOLID);
    }

}
