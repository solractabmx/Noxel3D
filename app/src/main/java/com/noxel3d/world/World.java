package com.noxel3d.world;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Infinite voxel world stored as chunks. Chunks are generated on first access.
 * Chunks the player has edited are kept in memory. Every block change is also
 * recorded so it can be sent to other players. Use from the GL thread only,
 * except editsSnapshot() which is safe from other threads.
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
    public boolean isLoaded(int x, int z) {
        return chunks.containsKey(chunkKey(chunkCoord(x), chunkCoord(z)));
    }

    public byte get(int x, int y, int z) {
        if (y < MIN_Y || y > MAX_Y) return BlockType.AIR;
        Chunk c = getChunk(chunkCoord(x), chunkCoord(z));
        return c.get(Math.floorMod(x, CHUNK_SIZE), y, Math.floorMod(z, CHUNK_SIZE));
    }

    /** Water flow. Every change marks its neighbours for re-evaluation. */
    public final FluidFlow flow = new FluidFlow();

    public void set(int x, int y, int z, byte type) {
        if (y < MIN_Y || y > MAX_Y) return;
        if (get(x, y, z) == type) return;
        Chunk c = getChunk(chunkCoord(x), chunkCoord(z));
        c.set(Math.floorMod(x, CHUNK_SIZE), y, Math.floorMod(z, CHUNK_SIZE), type);
        edits.put(encodeKey(x, y, z), type);
        flow.markChanged(x, y, z);
    }

    /** Every block changed by players so far. Safe to call from any thread. */
    public Map<Long, Byte> editsSnapshot() {
        return new HashMap<>(edits);
    }

    public Chunk getChunk(int cx, int cz) {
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
    public void unloadOutside(int cx, int cz, int radius) {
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

    /**
     * Ray test for placing blocks. Returns {hitX, hitY, hitZ, emptyX, emptyY, emptyZ}:
     * the solid block hit and the empty cell just in front of it, or null.
     */
    public int[] raycastPlace(float ox, float oy, float oz, float dx, float dy, float dz, float maxDist) {
        float step = 0.05f;
        boolean hasPrev = false;
        int prevX = 0, prevY = 0, prevZ = 0;
        int lastX = Integer.MIN_VALUE, lastY = 0, lastZ = 0;
        for (float t = 0f; t <= maxDist; t += step) {
            int x = (int) Math.floor(ox + dx * t);
            int y = (int) Math.floor(oy + dy * t);
            int z = (int) Math.floor(oz + dz * t);
            if (x == lastX && y == lastY && z == lastZ) continue;
            lastX = x;
            lastY = y;
            lastZ = z;
            byte hitType = get(x, y, z);
            if (hitType != BlockType.AIR) {
                if (!hasPrev) return null;
                return new int[]{x, y, z, prevX, prevY, prevZ};
            }
            hasPrev = true;
            prevX = x;
            prevY = y;
            prevZ = z;
        }
        return null;
    }

    /** The first non-air block along the ray, water included. Used for tapping. */
    public int[] raycastAny(float ox, float oy, float oz, float dx, float dy, float dz, float maxDist) {
        float step = 0.05f;
        for (float t = 0f; t <= maxDist; t += step) {
            int x = (int) Math.floor(ox + dx * t);
            int y = (int) Math.floor(oy + dy * t);
            int z = (int) Math.floor(oz + dz * t);
            if (get(x, y, z) != BlockType.AIR) return new int[]{x, y, z};
        }
        return null;
    }

    /** Returns the first solid block hit along the ray, or null. */
    public int[] raycastSolid(float ox, float oy, float oz, float dx, float dy, float dz, float maxDist) {
        float step = 0.05f;
        for (float t = 0f; t <= maxDist; t += step) {
            int x = (int) Math.floor(ox + dx * t);
            int y = (int) Math.floor(oy + dy * t);
            int z = (int) Math.floor(oz + dz * t);
            byte type = get(x, y, z);
            if (type != BlockType.AIR && !BlockType.isFluid(type)) return new int[]{x, y, z};
        }
        return null;
    }
}
