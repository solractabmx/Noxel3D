package com.noxel3d.engine.render;

import com.noxel3d.world.ChunkMesher;
import com.noxel3d.world.MeshData;
import com.noxel3d.world.World;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Keeps meshes for chunks around the player. Builds the nearest missing chunks
 * first, a few per frame, and frees the ones that fall out of range.
 */
public final class ChunkRenderer {

    public static final int RENDER_RADIUS = 4;
    private static final int BUILDS_PER_FRAME = 2;
    private static final int UNLOAD_MARGIN = 2;
    /** Chunks closer than this are always drawn, so nothing pops in next to you. */
    private static final float NEAR_ALWAYS = 24f;
    /** Chunks whose direction is more than about 105 degrees behind the view are skipped. */
    private static final float BEHIND_LIMIT = -0.25f;

    private final World world;
    private final Map<Long, ChunkMesh> meshes = new HashMap<>();
    private final java.util.Map<Long, WaterMesh> waters = new java.util.HashMap<>();
    private int[] hidden;

    /** Worker threads only generate CPU-side block data; all World publication and GL work stays here. */
    private final ThreadPoolExecutor generationPool = new ThreadPoolExecutor(
            2, 2, 0L, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(64), runnable -> {
                Thread thread = new Thread(runnable, "SolraCraft-ChunkGen");
                thread.setPriority(Thread.NORM_PRIORITY - 1);
                return thread;
            }, new ThreadPoolExecutor.AbortPolicy());
    private final Set<Long> pendingGeneration = ConcurrentHashMap.newKeySet();
    private final ConcurrentLinkedQueue<com.noxel3d.world.Chunk> generatedChunks =
            new ConcurrentLinkedQueue<>();

    public ChunkRenderer(World world) {
        this.world = world;
    }

    /** Hides one block from the mesh (it is drawn separately). Pass null to show it again. */
    public void setHidden(int[] pos) {
        int[] old = hidden;
        hidden = pos;
        if (old != null) rebuildFor(old[0], old[2]);
        if (pos != null) rebuildFor(pos[0], pos[2]);
    }

    /** Rebuilds the chunk holding block column (x, z), plus any neighbor it touches. */
    public void rebuildFor(int x, int z) {
        int cx = World.chunkCoord(x);
        int cz = World.chunkCoord(z);
        int lx = Math.floorMod(x, World.CHUNK_SIZE);
        int lz = Math.floorMod(z, World.CHUNK_SIZE);

        rebuild(cx, cz);
        if (lx == 0) rebuild(cx - 1, cz);
        if (lx == World.CHUNK_SIZE - 1) rebuild(cx + 1, cz);
        if (lz == 0) rebuild(cx, cz - 1);
        if (lz == World.CHUNK_SIZE - 1) rebuild(cx, cz + 1);
    }

    private void rebuild(int cx, int cz) {
        long key = World.chunkKey(cx, cz);
        ChunkMesh old = meshes.get(key);
        if (old == null) return;
        old.delete();
        meshes.put(key, new ChunkMesh(ChunkMesher.build(world, cx, cz, hidden), cx, cz));
        putWater(key, cx, cz);
    }

    public void update(int playerCx, int playerCz) {
        publishGenerated(playerCx, playerCz);
        requestNearbyChunks(playerCx, playerCz);

        int built = 0;
        for (int ring = 0; ring <= RENDER_RADIUS && built < BUILDS_PER_FRAME; ring++) {
            for (int dz = -ring; dz <= ring && built < BUILDS_PER_FRAME; dz++) {
                for (int dx = -ring; dx <= ring && built < BUILDS_PER_FRAME; dx++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                    int cx = playerCx + dx;
                    int cz = playerCz + dz;
                    long key = World.chunkKey(cx, cz);
                    if (meshes.containsKey(key) || !hasMeshingNeighborhood(cx, cz)) continue;

                    MeshData data = ChunkMesher.build(world, cx, cz, hidden);
                    meshes.put(key, new ChunkMesh(data, cx, cz));
                    putWater(key, cx, cz);
                    built++;
                }
            }
        }

        Iterator<ChunkMesh> it = meshes.values().iterator();
        while (it.hasNext()) {
            ChunkMesh m = it.next();
            if (Math.abs(m.cx - playerCx) > RENDER_RADIUS + UNLOAD_MARGIN
                    || Math.abs(m.cz - playerCz) > RENDER_RADIUS + UNLOAD_MARGIN) {
                m.delete();
                it.remove();
                removeWater(m.cx, m.cz);
            }
        }

        world.unloadOutside(playerCx, playerCz, RENDER_RADIUS + UNLOAD_MARGIN + 1);
    }

    /** Requests terrain generation in distance order, including a one-chunk border for meshing. */
    private void requestNearbyChunks(int playerCx, int playerCz) {
        for (int ring = 0; ring <= RENDER_RADIUS + 1; ring++) {
            for (int dz = -ring; dz <= ring; dz++) {
                for (int dx = -ring; dx <= ring; dx++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                    requestChunk(playerCx + dx, playerCz + dz);
                }
            }
        }
    }

    private void requestChunk(int cx, int cz) {
        if (world.hasChunk(cx, cz)) return;
        long key = World.chunkKey(cx, cz);
        if (!pendingGeneration.add(key)) return;
        try {
            generationPool.execute(() -> {
                try {
                    generatedChunks.add(world.generateChunkData(cx, cz));
                } catch (RuntimeException error) {
                    pendingGeneration.remove(key);
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException full) {
            pendingGeneration.remove(key);
        }
    }

    /** Installs completed chunks on the render thread and discards work that fell far behind. */
    private void publishGenerated(int playerCx, int playerCz) {
        com.noxel3d.world.Chunk chunk;
        int keepRadius = RENDER_RADIUS + UNLOAD_MARGIN + 1;
        while ((chunk = generatedChunks.poll()) != null) {
            long dx = Math.abs((long) chunk.cx - playerCx);
            long dz = Math.abs((long) chunk.cz - playerCz);
            if (dx <= keepRadius && dz <= keepRadius) {
                world.installGeneratedChunk(chunk);
            }
            pendingGeneration.remove(World.chunkKey(chunk.cx, chunk.cz));
        }
    }

    /** Mesh builders read the center and all eight neighboring chunk columns. */
    private boolean hasMeshingNeighborhood(int cx, int cz) {
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                if (!world.hasChunk(cx + dx, cz + dz)) return false;
            }
        }
        return true;
    }

    /**
     * Draws the chunks around the player. Chunks well behind the camera are skipped.
     * (camX, camZ) is the eye position, (fwdX, fwdZ) the horizontal look direction.
     */
    public void draw(float camX, float camZ, float fwdX, float fwdZ) {
        for (ChunkMesh m : meshes.values()) {
            float dx = m.cx * World.CHUNK_SIZE + World.CHUNK_SIZE * 0.5f - camX;
            float dz = m.cz * World.CHUNK_SIZE + World.CHUNK_SIZE * 0.5f - camZ;
            float d2 = dx * dx + dz * dz;
            if (d2 > NEAR_ALWAYS * NEAR_ALWAYS) {
                float dot = (dx * fwdX + dz * fwdZ) / (float) Math.sqrt(d2);
                if (dot < BEHIND_LIMIT) continue;
            }
            m.draw();
        }
    }

    private void putWater(long key, int cx, int cz) {
        WaterMesh old = waters.put(key, new WaterMesh(ChunkMesher.buildWater(world, cx, cz), cx, cz));
        if (old != null) old.delete();
    }

    private void removeWater(int cx, int cz) {
        WaterMesh w = waters.remove(World.chunkKey(cx, cz));
        if (w != null) w.delete();
    }

    /** Draws the water surfaces. Call after the solid chunks, with blending on and depth writes off. */
    public void drawWater(float camX, float camZ, float fwdX, float fwdZ) {
        for (WaterMesh w : waters.values()) {
            float dx = w.cx * World.CHUNK_SIZE + World.CHUNK_SIZE * 0.5f - camX;
            float dz = w.cz * World.CHUNK_SIZE + World.CHUNK_SIZE * 0.5f - camZ;
            float d2 = dx * dx + dz * dz;
            if (d2 > NEAR_ALWAYS * NEAR_ALWAYS) {
                float dot = (dx * fwdX + dz * fwdZ) / (float) Math.sqrt(d2);
                if (dot < BEHIND_LIMIT) continue;
            }
            w.draw();
        }
    }

    /** Coordinates {cx, cz} of every chunk that has a mesh. */
    public List<int[]> loadedCoords() {
        List<int[]> out = new ArrayList<>(meshes.size());
        for (ChunkMesh m : meshes.values()) out.add(new int[]{m.cx, m.cz});
        return out;
    }

    /** Number of block meshes on the GPU right now (for the debug view). */
    public int loadedChunks() {
        return meshes.size();
    }

    public void release() {
        generationPool.shutdownNow();
        generatedChunks.clear();
        pendingGeneration.clear();
        for (ChunkMesh m : meshes.values()) {
            m.delete();
        }
        meshes.clear();
        for (WaterMesh w : waters.values()) w.delete();
        waters.clear();
    }
}
