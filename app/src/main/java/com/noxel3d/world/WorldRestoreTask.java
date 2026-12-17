package com.noxel3d.world;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Restores saved block edits one chunk at a time. Terrain generation runs on a
 * worker; publishing chunks and applying edits happen on the renderer's GL thread.
 */
public final class WorldRestoreTask {

    public interface Listener {
        void onFinished(boolean completed);
    }

    /** Schedules a world mutation on the renderer's owning thread. */
    public interface Dispatcher {
        boolean post(Runnable task);
    }

    private final World world;
    private final Dispatcher dispatcher;
    private final Map<Long, Byte> source;
    private final Listener listener;
    private volatile boolean cancelled;
    private Thread worker;

    public WorldRestoreTask(World world, Dispatcher dispatcher, Map<Long, Byte> edits,
                            Listener listener) {
        this.world = world;
        this.dispatcher = dispatcher;
        this.source = edits;
        this.listener = listener;
    }

    public synchronized void start() {
        if (worker != null) throw new IllegalStateException("restore already started");
        worker = new Thread(this::run, "solracraft-world-restore");
        worker.setDaemon(true);
        worker.start();
    }

    public void cancel() {
        cancelled = true;
        Thread t;
        synchronized (this) {
            t = worker;
        }
        if (t != null) t.interrupt();
    }

    /** Applies at most 256 edits per UI callback, keeping large chunks responsive. */
    private boolean postChunkBatch(Chunk generated, List<Long> edits, int start,
                                   CountDownLatch done, boolean installChunk) {
        return dispatcher.post(() -> {
            if (cancelled) {
                done.countDown();
                return;
            }
            try {
                int end = Math.min(start + 256, edits.size());
                synchronized (world) {
                    if (installChunk) world.installGeneratedChunk(generated);
                    for (int i = start; i < end; i++) {
                        Long key = edits.get(i);
                        Byte type = source.get(key);
                        if (type != null) {
                            world.set(World.keyX(key), World.keyY(key), World.keyZ(key), type);
                        }
                    }
                }
                if (end < edits.size()) {
                    if (!postChunkBatch(generated, edits, end, done, false)) {
                        cancelled = true;
                        done.countDown();
                    }
                } else {
                    done.countDown();
                }
            } catch (RuntimeException error) {
                cancelled = true;
                android.util.Log.e("SolraCraft", "Could not apply saved chunk edits", error);
                done.countDown();
            }
        });
    }

    private void run() {
        boolean completed = false;
        try {
            Map<Long, List<Long>> byChunk = new HashMap<>();
            for (Map.Entry<Long, Byte> entry : source.entrySet()) {
                if (cancelled) return;
                long key = entry.getKey();
                int x = World.keyX(key);
                int y = World.keyY(key);
                int z = World.keyZ(key);
                long chunkKey = World.chunkKey(World.chunkCoord(x), World.chunkCoord(z));
                List<Long> list = byChunk.get(chunkKey);
                if (list == null) {
                    list = new ArrayList<>();
                    byChunk.put(chunkKey, list);
                }
                list.add(entry.getKey());
            }

            for (Map.Entry<Long, List<Long>> group : byChunk.entrySet()) {
                if (cancelled) return;
                int cx = (int) (group.getKey() >> 32);
                int cz = (int) (long) group.getKey();
                Chunk generated = world.generateChunkData(cx, cz);
                CountDownLatch applied = new CountDownLatch(1);
                if (!postChunkBatch(generated, group.getValue(), 0, applied, true)) return;
                while (!cancelled && !applied.await(250, TimeUnit.MILLISECONDS)) {
                    // Wait for the main/world thread without blocking its frame loop.
                }
                if (cancelled) return;
            }
            completed = true;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException error) {
            android.util.Log.e("SolraCraft", "World restoration failed", error);
        } finally {
            if (!cancelled && listener != null) {
                final boolean result = completed;
                dispatcher.post(() -> listener.onFinished(result));
            }
        }
    }
}
