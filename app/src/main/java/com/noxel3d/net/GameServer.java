package com.noxel3d.net;

import com.noxel3d.world.BlockType;
import com.noxel3d.world.World;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Map;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Host side of LAN play. Accepts players, sends them the world's edits, relays
 * positions, and rebroadcasts block changes. The host itself is player id 0.
 */
public final class GameServer {

    private static final int HOST_ID = 0;
    /** Hard cap: each accepted peer owns a dedicated socket thread. */
    private static final int MAX_CONNECTIONS = 8;
    /** Bounded edits queued while a joining peer receives its initial snapshot. */
    private static final int MAX_PENDING_SYNC_BLOCKS = 8_192;

    private final MultiplayerSession session;
    private final World world;
    private final String worldName;
    private final String modeKey;
    private final long seed;
    private final String hostName;
    private final Map<Integer, ClientConn> clients = new ConcurrentHashMap<>();
    /** Includes both fully connected peers and peers currently receiving a snapshot. */
    private final Set<ClientConn> allClients = ConcurrentHashMap.newKeySet();
    private final AtomicInteger nextId = new AtomicInteger(1);
    private final AtomicInteger activeConnections = new AtomicInteger();
    private volatile boolean running;
    private ServerSocket serverSocket;

    public GameServer(MultiplayerSession session, World world, String worldName,
                      String modeKey, long seed, String hostName) {
        this.session = session;
        this.world = world;
        this.worldName = worldName;
        this.modeKey = modeKey;
        this.seed = seed;
        this.hostName = hostName;
    }

    public void start() throws IOException {
        serverSocket = new ServerSocket(Protocol.GAME_PORT);
        running = true;
        Thread t = new Thread(this::acceptLoop, "noxel-accept");
        t.setDaemon(true);
        Thread keep = new Thread(this::keepAliveLoop, "noxel-keepalive");
        keep.setDaemon(true);
        keep.start();
        t.start();
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket s = serverSocket.accept();
                if (activeConnections.incrementAndGet() > MAX_CONNECTIONS) {
                    activeConnections.decrementAndGet();
                    s.close();
                    continue;
                }
                try {
                    s.setTcpNoDelay(true);
                    // Prevent idle peers from occupying all connection slots before handshaking.
                    s.setSoTimeout(10_000);
                    Thread t = new Thread(new ClientConn(s), "noxel-client");
                    t.setDaemon(true);
                    t.start();
                } catch (IOException setupError) {
                    activeConnections.decrementAndGet();
                    try { s.close(); } catch (IOException ignored) { }
                }
            } catch (IOException e) {
                if (!running) break;
            }
        }
    }

    public void stop() {
        running = false;
        try {
            if (serverSocket != null) serverSocket.close();
        } catch (IOException ignored) {
            // already closed
        }
        for (ClientConn c : allClients) c.close();
        allClients.clear();
        clients.clear();
    }

    /** Sends one player's pose to everyone else. The host uses id 0. */
    /** Every two seconds the host tells the players it is still there. */
    private void keepAliveLoop() {
        while (running) {
            try {
                Thread.sleep(2000);
                broadcast(o -> o.writeByte(Protocol.S_PING), -1);
            } catch (InterruptedException e) {
                return;
            } catch (RuntimeException e) {
                // nobody is connected, or a socket closed; try again next time
            }
        }
    }

    public void broadcastPose(int id, float x, float y, float z, float yaw, float pitch) {
        broadcast(o -> {
            o.writeByte(Protocol.S_PLAYER_POS);
            o.writeInt(id);
            o.writeFloat(x);
            o.writeFloat(y);
            o.writeFloat(z);
            o.writeFloat(yaw);
            o.writeFloat(pitch);
        }, -1);
    }

    public void broadcastBlock(int x, int y, int z, byte type) {
        for (ClientConn c : allClients) c.sendBlock(x, y, z, type);
    }

    private void broadcast(Protocol.Writer w, int exceptId) {
        for (ClientConn c : clients.values()) {
            if (c.id != exceptId) c.send(w);
        }
    }

    private void sendWelcome(ClientConn c, Map<Long, Byte> edits) {
        final int total = edits.size();
        final int batches = (total + Protocol.MAX_SYNC_BATCH_EDITS - 1)
                / Protocol.MAX_SYNC_BATCH_EDITS;
        c.send(o -> {
            o.writeByte(Protocol.S_WELCOME);
            o.writeInt(c.id);
            o.writeUTF(worldName);
            o.writeUTF(modeKey);
            o.writeLong(seed);
            o.writeInt(total);
            o.writeInt(batches);
        });

        java.util.Iterator<Map.Entry<Long, Byte>> iterator = edits.entrySet().iterator();
        for (int batch = 0; batch < batches; batch++) {
            final int batchIndex = batch;
            final int entries = Math.min(Protocol.MAX_SYNC_BATCH_EDITS,
                    total - batch * Protocol.MAX_SYNC_BATCH_EDITS);
            c.send(o -> {
                o.writeByte(Protocol.S_WORLD_BATCH);
                o.writeInt(batchIndex);
                o.writeInt(entries);
                for (int i = 0; i < entries; i++) {
                    Map.Entry<Long, Byte> e = iterator.next();
                    o.writeInt(World.keyX(e.getKey()));
                    o.writeInt(World.keyY(e.getKey()));
                    o.writeInt(World.keyZ(e.getKey()));
                    o.writeByte(e.getValue());
                }
            });
        }
        c.send(o -> {
            o.writeByte(Protocol.S_PLAYER_JOIN);
            o.writeInt(HOST_ID);
            o.writeUTF(hostName);
        });
    }

    private final class ClientConn implements Runnable {
        private final Socket socket;
        private final Object syncLock = new Object();
        private final List<BlockUpdate> pendingBlocks = new ArrayList<>();
        private boolean syncing = true;
        private boolean syncOverflow;
        private int id;
        private DataOutputStream out;

        private final class BlockUpdate {
            final int x, y, z;
            final byte type;

            BlockUpdate(int x, int y, int z, byte type) {
                this.x = x;
                this.y = y;
                this.z = z;
                this.type = type;
            }
        }

        /** Queues live edits until the snapshot is complete, preserving their order. */
        void sendBlock(int x, int y, int z, byte type) {
            synchronized (syncLock) {
                if (syncing) {
                    if (pendingBlocks.size() >= MAX_PENDING_SYNC_BLOCKS) {
                        syncOverflow = true;
                        close();
                    } else {
                        pendingBlocks.add(new BlockUpdate(x, y, z, type));
                    }
                    return;
                }
                sendBlockNow(x, y, z, type);
            }
        }

        private void sendBlockNow(int x, int y, int z, byte type) {
            send(o -> {
                o.writeByte(Protocol.S_BLOCK);
                o.writeInt(x);
                o.writeInt(y);
                o.writeInt(z);
                o.writeByte(type);
            });
        }

        /** Flushes edits made during transfer before live updates are sent directly. */
        boolean finishSync() {
            synchronized (syncLock) {
                if (syncOverflow || socket.isClosed()) return false;
                for (BlockUpdate update : pendingBlocks) {
                    sendBlockNow(update.x, update.y, update.z, update.type);
                    if (socket.isClosed()) return false;
                }
                pendingBlocks.clear();
                syncing = false;
                return true;
            }
        }

        ClientConn(Socket socket) {
            this.socket = socket;
        }

        void send(Protocol.Writer w) {
            DataOutputStream o = out;
            if (o == null) return;
            synchronized (o) {
                try {
                    w.write(o);
                    o.flush();
                } catch (IOException e) {
                    close();
                }
            }
        }

        void close() {
            try {
                socket.close();
            } catch (IOException ignored) {
                // already closed
            }
        }

        @Override
        public void run() {
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()))) {
                out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));

                if (in.readByte() != Protocol.C_HELLO) return;
                String name = in.readUTF();
                if (in.readInt() != Protocol.VERSION) return;
                socket.setSoTimeout(0);
                if (name.length() > 24) name = name.substring(0, 24);
                // Start buffering live block changes before taking the snapshot so
                // edits made during a large transfer cannot be lost.
                allClients.add(this);

                if (world.editCount() > Protocol.MAX_SYNC_EDITS) {
                    // Avoid allocating a large copy just to reject an oversized world.
                    return;
                }
                Map<Long, Byte> initialEdits = world.editsSnapshot();
                if (initialEdits.size() > Protocol.MAX_SYNC_EDITS) {
                    // Keep the complete transfer bounded even though it is split into packets.
                    return;
                }
                id = nextId.getAndIncrement();
                sendWelcome(this, initialEdits);
                if (!finishSync()) return;

                for (ClientConn other : clients.values()) {
                    final int oid = other.id;
                    final String oname = other.name;
                    send(o -> {
                        o.writeByte(Protocol.S_PLAYER_JOIN);
                        o.writeInt(oid);
                        o.writeUTF(oname);
                    });
                }
                clients.put(id, this);
                this.name = name;

                final int myId = id;
                final String myName = name;
                broadcast(o -> {
                    o.writeByte(Protocol.S_PLAYER_JOIN);
                    o.writeInt(myId);
                    o.writeUTF(myName);
                }, myId);
                session.post(() -> session.players().join(myId, myName));

                while (running) {
                    byte type = in.readByte();
                    if (type == Protocol.C_POS) {
                        final float x = in.readFloat();
                        final float y = in.readFloat();
                        final float z = in.readFloat();
                        final float yaw = in.readFloat();
                        final float pitch = in.readFloat();
                        if (!Protocol.validPose(x, y, z, yaw, pitch)) return;
                        broadcast(o -> {
                            o.writeByte(Protocol.S_PLAYER_POS);
                            o.writeInt(myId);
                            o.writeFloat(x);
                            o.writeFloat(y);
                            o.writeFloat(z);
                            o.writeFloat(yaw);
                            o.writeFloat(pitch);
                        }, myId);
                        session.post(() -> session.players().pose(myId, x, y, z, yaw, pitch));
                    } else if (type == Protocol.C_BREAK) {
                        final int bx = in.readInt();
                        final int by = in.readInt();
                        final int bz = in.readInt();
                        session.post(() -> {
                            MultiplayerSession.BlockHandler h = session.blockHandler();
                            if (h != null && h.applyBreak(bx, by, bz)) {
                                broadcastBlock(bx, by, bz, BlockType.AIR);
                            }
                        });
                    } else {
                        return;
                    }
                }
            } catch (IOException e) {
                // player disconnected
            } finally {
                activeConnections.decrementAndGet();
                allClients.remove(this);
                if (id != 0) {
                    clients.remove(id);
                    final int leaving = id;
                    broadcast(o -> {
                        o.writeByte(Protocol.S_PLAYER_LEAVE);
                        o.writeInt(leaving);
                    }, leaving);
                    session.post(() -> session.players().leave(leaving));
                }
                close();
            }
        }

        private String name = "";
    }
}
