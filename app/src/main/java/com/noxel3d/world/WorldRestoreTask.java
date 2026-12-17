package com.noxel3d.world;

import android.os.Handler;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Restores saved block edits one chunk at a time. Terrain generation runs on a
 * worker; publishing chunks and applying edits happen on the UI/world thread.
 */
public final class WorldRestoreTask {

    public interface Listener {
        void onFinished(boolean completed);
    }

    private static final class Edit {
        final int x, y, z;
        final byte type;

        Edit(int x, int y, int z, byte type) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.type = type;
        }
    }

    private final World world;
    private final Handler handler;
    private final Map<Long, Byte> source;
    private final Listener listener;
    private volatile boolean cancelled;
    private Thread worker;

    public WorldRestoreTask(World world, Handler handler, Map<Long, Byte> edits,
                            Listener listener) {
        this.world = world;
        this.handler = handler;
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

    private void run() {
        boolean completed = false;
        try {
            Map<Long, List<Edit>> byChunk = new HashMap<>();
            for (Map.Entry<Long, Byte> entry : source.entrySet()) {
                if (cancelled) return;
                long key = entry.getKey();
                int x = World.keyX(key);
                int y = World.keyY(key);
                int z = World.keyZ(key);
                long chunkKey = World.chunkKey(World.chunkCoord(x), World.chunkCoord(z));
                List<Edit> list = byChunk.get(chunkKey);
                if (list == null) {
                    list = new ArrayList<>();
                    byChunk.put(chunkKey, list);
                }
                list.add(new Edit(x, y, z, entry.getValue()));
            }

            for (Map.Entry<Long, List<Edit>> group : byChunk.entrySet()) {
                if (cancelled) return;
                int cx = (int) (group.getKey() >> 32);
                int cz = (int) (long) group.getKey();
                Chunk generated = world.generateChunkData(cx, cz);
                CountDownLatch applied = new CountDownLatch(1);
                boolean posted = handler.post(() -> {
                    try {
                        if (!cancelled) {
                            world.installGeneratedChunk(generated);
                            for (Edit edit : group.getValue()) {
                                world.set(edit.x, edit.y, edit.z, edit.type);
                            }
                        }
                    } finally {
                        applied.countDown();
                    }
                });
                if (!posted) return;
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
                handler.post(() -> listener.onFinished(result));
            }
        }
    }
}
