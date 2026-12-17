package com.noxel3d.net;

import com.noxel3d.world.World;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.HashMap;
import java.util.Map;

/**
 * Joining player. connect() reads the world info and edits, then a background
 * thread reads updates and posts them to the session.
 */
public final class GameClient {

    private final MultiplayerSession session;
    private Socket socket;
    private DataInputStream in;
    private DataOutputStream out;

    public int myId;
    public String worldName = "World";
    public String modeKey = "flat";
    public long seed;
    public final Map<Long, Byte> edits = new HashMap<>();

    public GameClient(MultiplayerSession session) {
        this.session = session;
    }

    public void connect(String host, int port, String playerName) throws IOException {
        socket = new Socket();
        socket.setTcpNoDelay(true);
        socket.connect(new InetSocketAddress(host, port), 5000);
        // Large but bounded worlds may need longer than the handshake timeout to arrive.
        socket.setSoTimeout(60_000);
        in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
        out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));

        out.writeByte(Protocol.C_HELLO);
        String safeName = playerName == null ? "Player" : playerName.trim();
        if (safeName.isEmpty()) safeName = "Player";
        if (safeName.length() > 24) safeName = safeName.substring(0, 24);
        out.writeUTF(safeName);
        out.writeInt(Protocol.VERSION);
        out.flush();

        if (in.readByte() != Protocol.S_WELCOME) throw new IOException("unexpected reply from host");
        myId = in.readInt();
        worldName = in.readUTF();
        modeKey = in.readUTF();
        seed = in.readLong();
        int count = in.readInt();
        int batchCount = in.readInt();
        if (count < 0 || count > Protocol.MAX_SYNC_EDITS
                || batchCount < 0
                || batchCount != (count + Protocol.MAX_SYNC_BATCH_EDITS - 1)
                        / Protocol.MAX_SYNC_BATCH_EDITS) {
            close();
            throw new IOException("invalid initial world snapshot header");
        }
        int received = 0;
        for (int batch = 0; batch < batchCount; batch++) {
            if (in.readByte() != Protocol.S_WORLD_BATCH) {
                close();
                throw new IOException("missing world snapshot batch");
            }
            int batchIndex = in.readInt();
            int entries = in.readInt();
            int expected = Math.min(Protocol.MAX_SYNC_BATCH_EDITS, count - received);
            if (batchIndex != batch || entries != expected || entries <= 0) {
                close();
                throw new IOException("invalid world snapshot batch");
            }
            for (int i = 0; i < entries; i++) {
                int x = in.readInt();
                int y = in.readInt();
                int z = in.readInt();
                byte t = in.readByte();
                if (x < -(1 << 20) || x >= (1 << 20)
                        || z < -(1 << 20) || z >= (1 << 20)
                        || y < World.MIN_Y || y > World.MAX_Y) {
                    close();
                    throw new IOException("invalid block coordinate in world snapshot");
                }
                long key = World.encodeKey(x, y, z);
                if (edits.put(key, t) != null) {
                    close();
                    throw new IOException("duplicate block in world snapshot");
                }
            }
            received += entries;
        }
        if (received != count || edits.size() != count) {
            close();
            throw new IOException("incomplete initial world snapshot");
        }

        session.setClient(this);
        Thread t = new Thread(this::readLoop, "noxel-client-read");
        t.setDaemon(true);
        t.start();
    }

    private void readLoop() {
        try {
            while (true) {
                byte type = in.readByte();
                if (type == Protocol.S_PING) {
                    // the host is still there
                } else if (type == Protocol.S_PLAYER_JOIN) {
                    final int id = in.readInt();
                    final String name = in.readUTF();
                    session.post(() -> session.players().join(id, name));
                } else if (type == Protocol.S_PLAYER_POS) {
                    final int id = in.readInt();
                    final float x = in.readFloat();
                    final float y = in.readFloat();
                    final float z = in.readFloat();
                    final float yaw = in.readFloat();
                    final float pitch = in.readFloat();
                    if (!Protocol.validPose(x, y, z, yaw, pitch)) throw new IOException("invalid player pose");
                    session.post(() -> session.players().pose(id, x, y, z, yaw, pitch));
                } else if (type == Protocol.S_PLAYER_LEAVE) {
                    final int id = in.readInt();
                    session.post(() -> session.players().leave(id));
                } else if (type == Protocol.S_BLOCK) {
                    final int x = in.readInt();
                    final int y = in.readInt();
                    final int z = in.readInt();
                    final byte t = in.readByte();
                    session.post(() -> {
                        MultiplayerSession.BlockHandler h = session.blockHandler();
                        if (h != null) h.setBlock(x, y, z, t);
                    });
                } else {
                    throw new IOException("unknown message " + type);
                }
            }
        } catch (IOException e) {
            // disconnected, or no message from the host for too long
        } finally {
            close();
            session.post(() -> session.players().clear());
        }
    }

    public synchronized void sendPose(float x, float y, float z, float yaw, float pitch) {
        send(o -> {
            o.writeByte(Protocol.C_POS);
            o.writeFloat(x);
            o.writeFloat(y);
            o.writeFloat(z);
            o.writeFloat(yaw);
            o.writeFloat(pitch);
        });
    }

    public synchronized void sendBreak(int x, int y, int z) {
        send(o -> {
            o.writeByte(Protocol.C_BREAK);
            o.writeInt(x);
            o.writeInt(y);
            o.writeInt(z);
        });
    }

    private void send(Protocol.Writer w) {
        if (out == null) return;
        try {
            w.write(out);
            out.flush();
        } catch (IOException e) {
            close();
        }
    }

    public void close() {
        try {
            if (socket != null) socket.close();
        } catch (IOException ignored) {
            // already closed
        }
    }
}
