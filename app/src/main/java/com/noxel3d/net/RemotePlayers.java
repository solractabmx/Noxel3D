package com.noxel3d.net;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/** Other players' positions. Only touched on the GL thread. */
public final class RemotePlayers {

    public static final class Player {
        public final int id;
        public String name;
        public float x, y, z, yaw;
        float tx, ty, tz, tyaw;
        boolean hasPose;

        Player(int id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    private static final float SMOOTHING = 0.35f;

    private final Map<Integer, Player> players = new LinkedHashMap<>();

    public void join(int id, String name) {
        Player p = players.get(id);
        if (p == null) {
            players.put(id, new Player(id, name));
        } else {
            p.name = name;
        }
    }

    public void pose(int id, float x, float y, float z, float yaw, float pitch) {
        Player p = players.get(id);
        if (p == null) {
            p = new Player(id, "Player " + id);
            players.put(id, p);
        }
        p.tx = x;
        p.ty = y;
        p.tz = z;
        p.tyaw = yaw;
        if (!p.hasPose) {
            p.x = x;
            p.y = y;
            p.z = z;
            p.yaw = yaw;
            p.hasPose = true;
        }
    }

    public void leave(int id) {
        players.remove(id);
    }

    public void clear() {
        players.clear();
    }

    /** Moves each drawn position a little toward its latest network position. */
    public void update() {
        for (Player p : players.values()) {
            p.x += (p.tx - p.x) * SMOOTHING;
            p.y += (p.ty - p.y) * SMOOTHING;
            p.z += (p.tz - p.z) * SMOOTHING;
            p.yaw += (p.tyaw - p.yaw) * SMOOTHING;
        }
    }

    public Collection<Player> all() {
        return players.values();
    }
}
