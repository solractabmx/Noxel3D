package com.noxel3d.world;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Water flow. A water cell's level comes from its neighbours: water falling from above keeps
 * the cell full, and water spreads sideways losing one level per block. Cells whose supply
 * has gone recede. Sources (level 8) never change. Only cells marked as changed are checked,
 * and a limited number per step, so flow never stalls a frame.
 */
public final class FluidFlow {

    private static final int SOURCE = 8;
    private static final int FALLING = 7;
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private final Set<Long> pending = new HashSet<>();

    /** Marks a changed cell and its six neighbours for re-evaluation. */
    public void markChanged(int x, int y, int z) {
        add(x, y, z);
        add(x + 1, y, z);
        add(x - 1, y, z);
        add(x, y + 1, z);
        add(x, y - 1, z);
        add(x, y, z + 1);
        add(x, y, z - 1);
    }

    private void add(int x, int y, int z) {
        if (y >= World.MIN_Y && y <= World.MAX_Y) pending.add(key(x, y, z));
    }

    /** Runs one flow step over up to maxCells marked cells. Returns the cells that changed. */
    public Set<Long> tick(World w, int maxCells) {
        Set<Long> changed = new HashSet<>();
        if (maxCells <= 0 || pending.isEmpty()) return changed;
        // Remove only the work budget before evaluating: evaluate() may enqueue neighbours,
        // so iterating the live set while applying changes would cause concurrent modification.
        List<Long> batch = new ArrayList<>(Math.min(pending.size(), maxCells));
        java.util.Iterator<Long> iterator = pending.iterator();
        while (iterator.hasNext() && batch.size() < maxCells) {
            batch.add(iterator.next());
            iterator.remove();
        }
        for (long k : batch) {
            evaluate(w, keyX(k), keyY(k), keyZ(k), changed);
        }
        return changed;
    }

    private void evaluate(World w, int x, int y, int z, Set<Long> changed) {
        if (!w.isLoaded(x, z)) return;
        byte type = w.get(x, y, z);
        int level = BlockType.fluidLevel(type);
        if (level == SOURCE) return;
        if (level == 0) {
            // Air can fill with water from its neighbours.
            if (type == BlockType.AIR) {
                int want = supply(w, x, y, z, 0);
                if (want > 0) {
                    w.set(x, y, z, BlockType.fluidForLevel(want));
                    changed.add(key(x, y, z));
                }
            }
            return;
        }
        int want = supply(w, x, y, z, level);
        if (want == 0) {
            w.set(x, y, z, BlockType.AIR);
            changed.add(key(x, y, z));
        } else if (want != level) {
            w.set(x, y, z, BlockType.fluidForLevel(want));
            changed.add(key(x, y, z));
        }
    }

    /**
     * The level this cell should have, from the water around it. 0 means none. A neighbour at
     * the same level keeps this cell at that level, so a lake of finite water stays in place.
     */
    private static int supply(World w, int x, int y, int z, int self) {
        if (loadedLevel(w, x, y + 1, z) > 0) return FALLING;
        int best = 0;
        for (int[] d : SIDES) {
            int n = loadedLevel(w, x + d[0], y, z + d[1]);
            if (n == SOURCE) best = Math.max(best, FALLING);
            else if (n > 1) best = Math.max(best, n - 1);
            if (self > 0 && n == self) best = Math.max(best, self);
        }
        return best;
    }

    /** The water level at a cell, or 0 if its chunk is not loaded (it is treated as empty). */
    private static int loadedLevel(World w, int x, int y, int z) {
        return w.isLoaded(x, z) ? BlockType.fluidLevel(w.get(x, y, z)) : 0;
    }

    public static long key(int x, int y, int z) {
        return ((long) (x & 0xFFFFFF) << 40) | ((long) (z & 0xFFFFFF) << 16) | (y & 0xFFFF);
    }

    public static int keyX(long k) {
        return (int) (((k >>> 40) & 0xFFFFFFL) << 40 >> 40);
    }

    public static int keyY(long k) {
        return (int) (short) (k & 0xFFFF);
    }

    public static int keyZ(long k) {
        return (int) (((k >>> 16) & 0xFFFFFFL) << 40 >> 40);
    }
}
