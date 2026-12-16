package com.noxel3d.world;

/** One 16 x SIZE_Y x 16 column of blocks at chunk coordinates (cx, cz). */
public final class Chunk {

    public final int cx;
    public final int cz;
    private final byte[] blocks = new byte[World.CHUNK_SIZE * World.SIZE_Y * World.CHUNK_SIZE];

    public Chunk(int cx, int cz) {
        this.cx = cx;
        this.cz = cz;
    }

    /** lx and lz are local coordinates, 0 to CHUNK_SIZE - 1. */
    private boolean modified;

    /** True once a player edit has changed this chunk. Modified chunks are never dropped. */
    public boolean isModified() {
        return modified;
    }

    /** Used by the generator: does not mark the chunk as edited. */
    void setRaw(int lx, int y, int lz, byte type) {
        blocks[index(lx, y, lz)] = type;
    }

    public byte get(int lx, int y, int lz) {
        return blocks[index(lx, y, lz)];
    }

    public void set(int lx, int y, int lz, byte type) {
        blocks[index(lx, y, lz)] = type;
        modified = true;
    }

    private static int index(int lx, int y, int lz) {
        return ((y - World.MIN_Y) * World.CHUNK_SIZE + lz) * World.CHUNK_SIZE + lx;
    }
}
