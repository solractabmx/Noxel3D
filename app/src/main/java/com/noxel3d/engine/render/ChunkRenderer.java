package com.noxel3d.engine.render;

import com.noxel3d.world.Chunk;
import com.noxel3d.world.ChunkMesher;
import com.noxel3d.world.MeshData;
import com.noxel3d.world.MeshParts;
import com.noxel3d.world.LodCoordinator;
import com.noxel3d.world.World;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Streams terrain and builds CPU meshes asynchronously. World mutations and OpenGL
 * resource creation/deletion remain on the GL thread; workers only capture synchronized
 * immutable snapshots and build CPU-side mesh data.
 */
public final class ChunkRenderer {

    private int renderRadius;
    private static final int BUILDS_PER_FRAME = 2;
    /** Also cap stale/discarded results so they cannot monopolize a frame. */
    private static final int MAX_MESH_RESULTS_PER_FRAME = 8;
    private static final int GENERATED_CHUNKS_PER_FRAME = 4;
    private static final int MESH_REQUESTS_PER_FRAME = 3;
    private static final int UNLOAD_MARGIN = 2;
    private static final float NEAR_ALWAYS = 24f;
    private static final float BEHIND_LIMIT = -0.25f;

    private final World world;
    private final Map<Long, ChunkMesh> meshes = new HashMap<>();
    private final Map<Long, ChunkMesh> objectMeshes = new HashMap<>();
    private final Map<Long, WaterMesh> waters = new HashMap<>();
    /** Requested level for each chunk; prevents repeated retries when safety checks fall back to LOD0. */
    private final Map<Long, Integer> meshRequestedLevels = new HashMap<>();
    private final Map<Long, Long> lod0BaselineVertices = new HashMap<>();
    private int[] hidden;

    private final ThreadPoolExecutor workers = new ThreadPoolExecutor(
            2, 2, 0L, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(64), runnable -> {
                Thread thread = new Thread(runnable, "SolraCraft-WorldWorker");
                thread.setPriority(Thread.NORM_PRIORITY - 1);
                return thread;
            }, new ThreadPoolExecutor.AbortPolicy());

    private final Set<Long> pendingGeneration = ConcurrentHashMap.newKeySet();
    private final ConcurrentLinkedQueue<Chunk> generatedChunks = new ConcurrentLinkedQueue<>();
    private final Set<Long> pendingMeshes = ConcurrentHashMap.newKeySet();
    private final ArrayBlockingQueue<MeshResult> completedMeshes = new ArrayBlockingQueue<>(4);

    // These collections are accessed only from the GL thread.
    private final Set<Long> dirtyMeshes = ConcurrentHashMap.newKeySet();
    /** Chunks whose mesh exceeds the direct-buffer safety ceiling; retried only after an edit. */
    private final Set<Long> oversizedMeshes = ConcurrentHashMap.newKeySet();
    private final Map<Long, Long> meshRevisions = new HashMap<>();
    private long nextMeshRevision;
    private volatile boolean shutDown;
    private final AtomicLong meshBuildNanos = new AtomicLong();
    private final AtomicLong meshBuildSamples = new AtomicLong();
    private final AtomicLong staleMeshResults = new AtomicLong();
    private final AtomicLong lodFallbacks = new AtomicLong();
    private volatile String performanceSnapshot = "Performance monitor warming up...";
    private volatile boolean performanceEnabled;
    private long nextPerformanceUpdateNanos;

    private static final class MeshResult {
        final int cx, cz;
        final long revision;
        final int requestedLevel;
        final int lodLevel;
        final long lod0BaselineVertices;
        final MeshData solid, objects, water;

        MeshResult(int cx, int cz, long revision, int requestedLevel, int lodLevel,
                   long lod0BaselineVertices, MeshData solid, MeshData objects, MeshData water) {
            this.cx = cx;
            this.cz = cz;
            this.revision = revision;
            this.requestedLevel = requestedLevel;
            this.lodLevel = lodLevel;
            this.lod0BaselineVertices = lod0BaselineVertices;
            this.solid = solid;
            this.objects = objects;
            this.water = water;
        }
    }

    public ChunkRenderer(World world, int renderRadius) {
        this.world = world;
        setRenderRadius(renderRadius);
    }

    /** GL-thread only: changes streaming, meshing and unload radius together. */
    public void setRenderRadius(int radius) {
        renderRadius = Math.max(2, Math.min(4, radius));
    }

    /** Hides one block from the mesh (it is drawn separately). Pass null to show it again. */
    public void setHidden(int[] pos) {
        int[] old = hidden;
        hidden = pos == null ? null : pos.clone();
        if (old != null) rebuildFor(old[0], old[2]);
        if (pos != null) rebuildFor(pos[0], pos[2]);
    }

    /** Marks the affected chunk and any horizontal neighbor sharing its border as dirty. */
    public void rebuildFor(int x, int z) {
        int cx = World.chunkCoord(x);
        int cz = World.chunkCoord(z);
        int lx = Math.floorMod(x, World.CHUNK_SIZE);
        int lz = Math.floorMod(z, World.CHUNK_SIZE);
        markDirty(cx, cz);
        if (lx == 0) markDirty(cx - 1, cz);
        if (lx == World.CHUNK_SIZE - 1) markDirty(cx + 1, cz);
        if (lz == 0) markDirty(cx, cz - 1);
        if (lz == World.CHUNK_SIZE - 1) markDirty(cx, cz + 1);
        // Diagonal chunks share the four corner columns used by LOD seam validation.
        if (lx == 0 && lz == 0) markDirty(cx - 1, cz - 1);
        if (lx == 0 && lz == World.CHUNK_SIZE - 1) markDirty(cx - 1, cz + 1);
        if (lx == World.CHUNK_SIZE - 1 && lz == 0) markDirty(cx + 1, cz - 1);
        if (lx == World.CHUNK_SIZE - 1 && lz == World.CHUNK_SIZE - 1) markDirty(cx + 1, cz + 1);
    }

    private void markDirty(int cx, int cz) {
        long key = World.chunkKey(cx, cz);
        oversizedMeshes.remove(key);
        meshRevisions.put(key, ++nextMeshRevision);
        dirtyMeshes.add(key);
    }

    public String performanceSnapshot() { return performanceSnapshot; }
    public void setPerformanceEnabled(boolean enabled) { performanceEnabled = enabled; }

    public void update(int playerCx, int playerCz) {
        if (shutDown) return;

        publishGenerated(playerCx, playerCz);
        requestNearbyChunks(playerCx, playerCz);
        publishCompletedMeshes(playerCx, playerCz);
        requestNearbyMeshes(playerCx, playerCz);

        Iterator<ChunkMesh> it = meshes.values().iterator();
        while (it.hasNext()) {
            ChunkMesh mesh = it.next();
            if (Math.abs((long) mesh.cx - playerCx) > renderRadius + UNLOAD_MARGIN
                    || Math.abs((long) mesh.cz - playerCz) > renderRadius + UNLOAD_MARGIN) {
                mesh.delete();
                it.remove();
                removeWater(mesh.cx, mesh.cz);
                removeObjectMesh(mesh.cx, mesh.cz);
                long key = World.chunkKey(mesh.cx, mesh.cz);
                dirtyMeshes.remove(key);
                oversizedMeshes.remove(key);
                meshRevisions.remove(key);
                meshRequestedLevels.remove(key);
                lod0BaselineVertices.remove(key);
            }
        }

        world.unloadOutside(playerCx, playerCz, renderRadius + UNLOAD_MARGIN + 1);
        publishPerformanceSnapshot();
    }

    /** Requests terrain generation in distance order, including the border needed by meshing. */
    private void requestNearbyChunks(int playerCx, int playerCz) {
        for (int ring = 0; ring <= renderRadius + 1; ring++) {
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
            workers.execute(() -> {
                try {
                    Chunk generated = world.generateChunkData(cx, cz);
                    if (!shutDown && !Thread.currentThread().isInterrupted()) {
                        generatedChunks.add(generated);
                    }
                } catch (RuntimeException error) {
                    pendingGeneration.remove(key);
                    android.util.Log.e("SolraCraft", "Chunk generation failed: " + cx + "," + cz, error);
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException full) {
            pendingGeneration.remove(key);
        }
    }

    /** Publishes generated block data only on the GL/world thread. */
    private void publishGenerated(int playerCx, int playerCz) {
        Chunk chunk;
        int keepRadius = renderRadius + UNLOAD_MARGIN + 1;
        int published = 0;
        while (published < GENERATED_CHUNKS_PER_FRAME
                && (chunk = generatedChunks.poll()) != null) {
            long dx = Math.abs((long) chunk.cx - playerCx);
            long dz = Math.abs((long) chunk.cz - playerCz);
            if (dx <= keepRadius && dz <= keepRadius) {
                world.installGeneratedChunk(chunk);
            }
            pendingGeneration.remove(World.chunkKey(chunk.cx, chunk.cz));
            published++;
        }
    }

    /** Schedules asynchronous mesh work; workers capture synchronized immutable world snapshots. */
    private void requestNearbyMeshes(int playerCx, int playerCz) {
        int requested = 0;
        for (int ring = 0; ring <= renderRadius && requested < MESH_REQUESTS_PER_FRAME; ring++) {
            for (int dz = -ring; dz <= ring && requested < MESH_REQUESTS_PER_FRAME; dz++) {
                for (int dx = -ring; dx <= ring && requested < MESH_REQUESTS_PER_FRAME; dx++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                    int cx = playerCx + dx, cz = playerCz + dz;
                    long key = World.chunkKey(cx, cz);
                    int requestedLevel = requestedLodLevel(ring, renderRadius);
                    Integer previousLevel = meshRequestedLevels.put(key, requestedLevel);
                    if (previousLevel != null && previousLevel != requestedLevel) {
                        // Invalidate an in-flight result if the camera crossed an LOD band.
                        markDirty(cx, cz);
                    }
                    if (!world.hasChunk(cx, cz) || !hasMeshingNeighborhood(cx, cz)
                            || oversizedMeshes.contains(key)) continue;
                    if (meshes.containsKey(key) && !dirtyMeshes.contains(key)
                            && meshes.get(key).requestedLodLevel == requestedLevel) continue;
                    if (requestMesh(cx, cz, requestedLevel, playerCx, playerCz)) requested++;
                }
            }
        }
    }

    private static int requestedLodLevel(int ring, int radius) {
        if (ring < 2) return LodCoordinator.LOD0;
        if (radius >= 3 && ring >= radius) return LodCoordinator.LOD2;
        return LodCoordinator.LOD1;
    }

    private boolean requestMesh(int cx, int cz, int requestedLevel, int playerCx, int playerCz) {
        long key = World.chunkKey(cx, cz);
        if (!pendingMeshes.add(key)) return false;

        Long currentRevision = meshRevisions.get(key);
        if (currentRevision == null) {
            currentRevision = ++nextMeshRevision;
            meshRevisions.put(key, currentRevision);
        }
        final long revision = currentRevision;
        final int radiusSnapshot = renderRadius;
        final int[] hiddenSnapshot = hidden == null ? null : hidden.clone();

        try {
            workers.execute(() -> {
                long buildStarted = System.nanoTime();
                try {
                    // For coarse LOD, capture all nine chunks atomically so the center,
                    // edge profiles and diagonal corners describe the same world revision.
                    ChunkMesher.Snapshot snapshot;
                    ChunkMesher.NeighborhoodSnapshot neighborhood = null;
                    if (requestedLevel > LodCoordinator.LOD0) {
                        neighborhood = ChunkMesher.snapshotNeighborhood(world, cx, cz);
                        snapshot = neighborhood.center();
                    } else {
                        snapshot = ChunkMesher.snapshot(world, cx, cz);
                    }

                    int resolvedLod = LodCoordinator.LOD0;
                    if (neighborhood != null && !neighborhood.centerModified()
                            && ChunkMesher.isSafeForSurfaceLod(snapshot, false)) {
                        int[] neighborLevels = new int[LodCoordinator.NEIGHBOR_COUNT];
                        boolean[] neighborEligible = new boolean[LodCoordinator.NEIGHBOR_COUNT];
                        int index = 0;
                        for (int dz = -1; dz <= 1; dz++) {
                            for (int dx = -1; dx <= 1; dx++) {
                                if (dx == 0 && dz == 0) continue;
                                int neighborRing = Math.max(Math.abs(cx + dx - playerCx),
                                        Math.abs(cz + dz - playerCz));
                                neighborLevels[index] = requestedLodLevel(neighborRing, radiusSnapshot);
                                neighborEligible[index] = ChunkMesher.isSafeForLodBoundary(
                                        neighborhood.neighbor(dx, dz), dx, dz);
                                index++;
                            }
                        }
                        resolvedLod = LodCoordinator.resolveLevel(
                                requestedLevel, neighborLevels, neighborEligible);
                    }

                    MeshParts parts = ChunkMesher.buildSeparated(snapshot, cx, cz, hiddenSnapshot);
                    MeshData solid = parts.terrain;
                    if (resolvedLod != LodCoordinator.LOD0) {
                        try {
                            solid = ChunkMesher.buildSurfaceLod(snapshot, cx, cz,
                                    LodCoordinator.stepForLevel(resolvedLod), false);
                        } catch (IllegalStateException unsafeTransition) {
                            // Any uncertain seam keeps the full-resolution mesh.
                            resolvedLod = LodCoordinator.LOD0;
                            solid = parts.terrain;
                        }
                    }
                    MeshData objects = parts.objects;
                    MeshData water = ChunkMesher.buildWater(snapshot, cx, cz);
                    long lod0BaselineVertices = (long) parts.terrain.vertexCount
                            + objects.vertexCount + water.vertexCount;
                    if (performanceEnabled) {
                        meshBuildNanos.addAndGet(System.nanoTime() - buildStarted);
                        meshBuildSamples.incrementAndGet();
                    }
                    if (performanceEnabled && requestedLevel > LodCoordinator.LOD0 && resolvedLod == LodCoordinator.LOD0) {
                        lodFallbacks.incrementAndGet();
                    }
                    if (!shutDown && !Thread.currentThread().isInterrupted()) {
                        if (!completedMeshes.offer(new MeshResult(cx, cz, revision,
                                requestedLevel, resolvedLod, lod0BaselineVertices, solid, objects, water))) {
                            pendingMeshes.remove(key);
                            dirtyMeshes.add(key);
                        }
                    } else {
                        pendingMeshes.remove(key);
                    }
                } catch (RuntimeException error) {
                    pendingMeshes.remove(key);
                    if (error instanceof IllegalStateException
                            && error.getMessage() != null
                            && error.getMessage().startsWith("Chunk mesh exceeds ")) {
                        oversizedMeshes.add(key);
                        dirtyMeshes.remove(key);
                        android.util.Log.w("SolraCraft", "Chunk mesh skipped because it exceeds the memory limit: " + cx + "," + cz);
                    } else {
                        dirtyMeshes.add(key);
                        android.util.Log.e("SolraCraft", "Chunk meshing failed: " + cx + "," + cz, error);
                    }
                }
            });
            dirtyMeshes.remove(key);
            return true;
        } catch (java.util.concurrent.RejectedExecutionException full) {
            pendingMeshes.remove(key);
            dirtyMeshes.add(key);
            return false;
        }
    }

    /** Uploads at most a few finished meshes per frame; this is the only GPU upload path. */
    private void publishCompletedMeshes(int playerCx, int playerCz) {
        int uploaded = 0;
        int processed = 0;
        MeshResult result;
        int keepRadius = renderRadius + UNLOAD_MARGIN;
        while (uploaded < BUILDS_PER_FRAME && processed < MAX_MESH_RESULTS_PER_FRAME
                && (result = completedMeshes.poll()) != null) {
            processed++;
            long key = World.chunkKey(result.cx, result.cz);
            long dx = Math.abs((long) result.cx - playerCx);
            long dz = Math.abs((long) result.cz - playerCz);
            long currentRevision = meshRevisions.getOrDefault(key, -1L);

            if (result.revision != currentRevision) {
                if (performanceEnabled) staleMeshResults.incrementAndGet();
                pendingMeshes.remove(key);
                if (dx <= keepRadius && dz <= keepRadius) dirtyMeshes.add(key);
                else dirtyMeshes.remove(key);
                continue;
            }
            if (dx > keepRadius || dz > keepRadius || !hasMeshingNeighborhood(result.cx, result.cz)) {
                pendingMeshes.remove(key);
                dirtyMeshes.remove(key);
                continue;
            }

            if (meshRequestedLevels.getOrDefault(key, LodCoordinator.LOD0) != result.requestedLevel) {
                pendingMeshes.remove(key);
                dirtyMeshes.add(key);
                continue;
            }
            lod0BaselineVertices.put(key, result.lod0BaselineVertices);
            ChunkMesh newSolid = new ChunkMesh(result.solid, result.cx, result.cz,
                    result.lodLevel, result.requestedLevel);
            ChunkMesh newObjects = new ChunkMesh(result.objects, result.cx, result.cz);
            WaterMesh newWater = new WaterMesh(result.water, result.cx, result.cz);
            ChunkMesh oldSolid = meshes.put(key, newSolid);
            ChunkMesh oldObjects = objectMeshes.put(key, newObjects);
            WaterMesh oldWater = waters.put(key, newWater);
            if (oldSolid != null) oldSolid.delete();
            if (oldObjects != null) oldObjects.delete();
            if (oldWater != null) oldWater.delete();
            pendingMeshes.remove(key);
            dirtyMeshes.remove(key);
            uploaded++;
        }
    }

    private void publishPerformanceSnapshot() {
        if (!performanceEnabled) return;
        long now = System.nanoTime();
        if (now < nextPerformanceUpdateNanos) return;
        nextPerformanceUpdateNanos = now + 500_000_000L;
        int lod0 = 0, lod1 = 0, lod2 = 0;
        long vertices = 0L, baselineVertices = 0L;
        long gpuBytes = 0L;
        for (ChunkMesh mesh : meshes.values()) {
            if (mesh.lodLevel == 0) lod0++;
            else if (mesh.lodLevel == 1) lod1++;
            else if (mesh.lodLevel == 2) lod2++;
            vertices += mesh.vertexCount();
            baselineVertices += lod0BaselineVertices.getOrDefault(World.chunkKey(mesh.cx, mesh.cz), (long) mesh.vertexCount());
            gpuBytes += mesh.gpuBytes();
            ChunkMesh objects = objectMeshes.get(World.chunkKey(mesh.cx, mesh.cz));
            if (objects != null) { vertices += objects.vertexCount(); gpuBytes += objects.gpuBytes(); }
            WaterMesh water = waters.get(World.chunkKey(mesh.cx, mesh.cz));
            if (water != null) { vertices += water.vertexCount(); gpuBytes += water.gpuBytes(); }
        }
        double reduction = baselineVertices <= 0L ? 0d : (1d - (double) vertices / baselineVertices) * 100d;
        long samples = meshBuildSamples.get();
        double avgMs = samples == 0 ? 0d : meshBuildNanos.get() / 1_000_000d / samples;
        performanceSnapshot = String.format(java.util.Locale.US,
                "SOLRACRAFT PERFORMANCE\nFPS: see counter  |  frame budget: 16.7 ms\nChunks: %d  (LOD0 %d / LOD1 %d / LOD2 %d)\nVertices: %,d  |  LOD vertex reduction: %.1f%%\nMesh memory: %.2f MB (GPU buffer estimate)\nPending: chunks %d / meshes %d / results %d\nMesh build average: %.2f ms\nStale results: %d  |  LOD fallbacks: %d\nRender radius: %d chunks",
                meshes.size(), lod0, lod1, lod2, vertices, reduction, gpuBytes / 1048576d,
                pendingGeneration.size(), pendingMeshes.size(), completedMeshes.size(),
                avgMs, staleMeshResults.get(), lodFallbacks.get(), renderRadius);
    }

    /** Mesh builders need the center and all eight neighboring chunk columns. */
    private boolean hasMeshingNeighborhood(int cx, int cz) {
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                if (!world.hasChunk(cx + dx, cz + dz)) return false;
            }
        }
        return true;
    }

    public void draw(float camX, float camZ, float fwdX, float fwdZ) {
        int playerCx = World.chunkCoord((int) Math.floor(camX));
        int playerCz = World.chunkCoord((int) Math.floor(camZ));
        for (ChunkMesh mesh : meshes.values()) {
            // Chunks in the unload margin are retained for smooth movement, but
            // must not be submitted to the GPU outside the active render radius.
            if (Math.abs((long) mesh.cx - playerCx) > renderRadius
                    || Math.abs((long) mesh.cz - playerCz) > renderRadius) continue;

            float dx = mesh.cx * World.CHUNK_SIZE + World.CHUNK_SIZE * 0.5f - camX;
            float dz = mesh.cz * World.CHUNK_SIZE + World.CHUNK_SIZE * 0.5f - camZ;
            float d2 = dx * dx + dz * dz;
            if (d2 > NEAR_ALWAYS * NEAR_ALWAYS) {
                float dot = (dx * fwdX + dz * fwdZ) / (float) Math.sqrt(d2);
                if (dot < BEHIND_LIMIT) continue;
            }
            mesh.draw();
            ChunkMesh objects = objectMeshes.get(World.chunkKey(mesh.cx, mesh.cz));
            if (objects != null) objects.draw();
        }
    }

    private void removeObjectMesh(int cx, int cz) {
        ChunkMesh objects = objectMeshes.remove(World.chunkKey(cx, cz));
        if (objects != null) objects.delete();
    }

    private void removeWater(int cx, int cz) {
        WaterMesh water = waters.remove(World.chunkKey(cx, cz));
        if (water != null) water.delete();
    }

    private final List<WaterMesh> waterDrawOrder = new ArrayList<>();

    public void drawWater(float camX, float camZ, float fwdX, float fwdZ) {
        int playerCx = World.chunkCoord((int) Math.floor(camX));
        int playerCz = World.chunkCoord((int) Math.floor(camZ));
        waterDrawOrder.clear();
        // Keep the unload margin in memory, but sort and draw only visible-range water.
        for (WaterMesh water : waters.values()) {
            if (Math.abs((long) water.cx - playerCx) <= renderRadius
                    && Math.abs((long) water.cz - playerCz) <= renderRadius) {
                waterDrawOrder.add(water);
            }
        }
        waterDrawOrder.sort((a, b) -> {
            float adx = a.cx * World.CHUNK_SIZE + World.CHUNK_SIZE * 0.5f - camX;
            float adz = a.cz * World.CHUNK_SIZE + World.CHUNK_SIZE * 0.5f - camZ;
            float bdx = b.cx * World.CHUNK_SIZE + World.CHUNK_SIZE * 0.5f - camX;
            float bdz = b.cz * World.CHUNK_SIZE + World.CHUNK_SIZE * 0.5f - camZ;
            return Float.compare(bdx * bdx + bdz * bdz, adx * adx + adz * adz);
        });
        for (WaterMesh water : waterDrawOrder) {
            float dx = water.cx * World.CHUNK_SIZE + World.CHUNK_SIZE * 0.5f - camX;
            float dz = water.cz * World.CHUNK_SIZE + World.CHUNK_SIZE * 0.5f - camZ;
            float d2 = dx * dx + dz * dz;
            if (d2 > NEAR_ALWAYS * NEAR_ALWAYS) {
                float dot = (dx * fwdX + dz * fwdZ) / (float) Math.sqrt(d2);
                if (dot < BEHIND_LIMIT) continue;
            }
            water.draw();
        }
    }

    public List<int[]> loadedCoords() {
        List<int[]> out = new ArrayList<>(meshes.size());
        for (ChunkMesh mesh : meshes.values()) out.add(new int[]{mesh.cx, mesh.cz});
        return out;
    }

    public int loadedChunks() {
        return meshes.size();
    }

    /** Called when EGL replaces the context: old GPU handles are invalid, workers remain alive. */
    public void onContextLost() {
        meshes.clear();
        objectMeshes.clear();
        waters.clear();
        lod0BaselineVertices.clear();
        waterDrawOrder.clear();
    }

    /** Stops background work when the owning Activity is destroyed. */
    public void shutdown() {
        if (shutDown) return;
        shutDown = true;
        workers.shutdownNow();
        generatedChunks.clear();
        completedMeshes.clear();
        pendingGeneration.clear();
        pendingMeshes.clear();
        dirtyMeshes.clear();
        oversizedMeshes.clear();
        meshRequestedLevels.clear();
    }

    /** Backward-compatible final release. Do not use for EGL context recreation. */
    public void release() {
        shutdown();
    }
}
