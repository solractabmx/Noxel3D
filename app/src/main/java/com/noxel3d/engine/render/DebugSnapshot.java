package com.noxel3d.engine.render;

/**
 * The real generated world around the player, copied from the GL thread: the top block
 * and its height for every column in a square of (2 * radius + 1) columns.
 * Columns in chunks that are not loaded have height -1.
 */
public final class DebugSnapshot {

    public final int playerX;
    public final int playerZ;
    public final float yaw;
    public final int radius;
    public final byte[] tops;
    public final int[] heights;

    public DebugSnapshot(int playerX, int playerZ, float yaw, int radius, byte[] tops, int[] heights) {
        this.playerX = playerX;
        this.playerZ = playerZ;
        this.yaw = yaw;
        this.radius = radius;
        this.tops = tops;
        this.heights = heights;
    }
}
