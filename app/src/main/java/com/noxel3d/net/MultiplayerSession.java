package com.noxel3d.net;

import com.noxel3d.world.BlockType;
import com.noxel3d.world.World;

import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Connects the network threads to the GL thread. Network code posts work with
 * post(); the renderer runs it in drain() once per frame.
 */
public final class MultiplayerSession {

    /** World changes from the network, applied on the GL thread. */
    public interface BlockHandler {
        void setBlock(int x, int y, int z, byte type);

        /** Host only: breaks the block if allowed. Returns true if it was broken. */
        boolean applyBreak(int x, int y, int z);
    }

    private final ConcurrentLinkedQueue<Runnable> queue = new ConcurrentLinkedQueue<>();
    private final RemotePlayers players = new RemotePlayers();
    private GameServer server;
    private GameClient client;
    private BlockHandler handler;
    private int localId;

    public void post(Runnable r) {
        queue.add(r);
    }

    /** GL thread only. */
    public void drain() {
        Runnable r;
        while ((r = queue.poll()) != null) {
            r.run();
        }
    }

    public void setServer(GameServer s) {
        server = s;
        localId = 0;
    }

    public void setClient(GameClient c) {
        client = c;
        localId = c.myId;
    }

    public boolean isHost() {
        return server != null;
    }

    public void setBlockHandler(BlockHandler h) {
        handler = h;
    }

    public BlockHandler blockHandler() {
        return handler;
    }

    public RemotePlayers players() {
        return players;
    }

    public int localId() {
        return localId;
    }

    /** Sends this player's feet position and facing. */
    public void sendPose(float x, float y, float z, float yaw, float pitch) {
        if (server != null) {
            server.broadcastPose(0, x, y, z, yaw, pitch);
        } else if (client != null) {
            client.sendPose(x, y, z, yaw, pitch);
        }
    }

    /** Called after this player breaks a block locally. */
    public void sendBreak(int x, int y, int z) {
        if (server != null) {
            server.broadcastBlock(x, y, z, BlockType.AIR);
        } else if (client != null) {
            client.sendBreak(x, y, z);
        }
    }

    /** Applies the world's earlier edits (from the host) on the GL thread. */
    public void enqueueEdits(Map<Long, Byte> edits) {
        for (Map.Entry<Long, Byte> e : edits.entrySet()) {
            final int x = World.keyX(e.getKey());
            final int y = World.keyY(e.getKey());
            final int z = World.keyZ(e.getKey());
            final byte t = e.getValue();
            post(() -> {
                if (handler != null) handler.setBlock(x, y, z, t);
            });
        }
    }

    public void close() {
        if (server != null) server.stop();
        if (client != null) client.close();
        players.clear();
    }
}
