package com.noxel3d.world;

/**
 * Conservative coordination gate for terrain LOD across a 3x3 chunk neighborhood.
 *
 * A coarse level is allowed only when all eight neighbors have passed the
 * conservative boundary eligibility check. Neighbor levels may differ because
 * each coarse mesh keeps a full-resolution perimeter band. Otherwise the caller
 * must keep the center chunk at LOD0.
 *
 * This class does not build meshes, inspect or mutate world data, or select
 * distance thresholds. It is deliberately a small, deterministic safety gate.
 */
public final class LodCoordinator {

    public static final int LOD0 = 0;
    public static final int LOD1 = 1;
    public static final int LOD2 = 2;

    /** Eight neighbors in any fixed order: N, NE, E, SE, S, SW, W, NW. */
    public static final int NEIGHBOR_COUNT = 8;

    private LodCoordinator() {}

    /**
     * Resolves a requested level against the complete neighborhood.
     * Mixed neighbor levels are safe because every coarse mesh retains a full-resolution
     * edge band and computes its own boundary walls from the atomic neighborhood snapshot.
     *
     * @param centerLevel requested level for the center chunk (0, 1, or 2)
     * @param neighborLevels requested levels for all eight neighbors
     * @param neighborEligible whether each neighbor's touching boundary passed validation
     * @return centerLevel when all eight boundaries are eligible; otherwise LOD0
     */
    public static int resolveLevel(int centerLevel,
                                   int[] neighborLevels,
                                   boolean[] neighborEligible) {
        if (!isValidLevel(centerLevel) || centerLevel == LOD0) return LOD0;
        if (neighborLevels == null || neighborEligible == null
                || neighborLevels.length != NEIGHBOR_COUNT
                || neighborEligible.length != NEIGHBOR_COUNT) {
            return LOD0;
        }

        for (int i = 0; i < NEIGHBOR_COUNT; i++) {
            if (!neighborEligible[i] || !isValidLevel(neighborLevels[i])) {
                return LOD0;
            }
        }
        return centerLevel;
    }

    public static boolean isValidLevel(int level) {
        return level == LOD0 || level == LOD1 || level == LOD2;
    }

    /** Maps a resolved level to its surface sampling step. LOD0 has no coarse step. */
    public static int stepForLevel(int level) {
        if (level == LOD1) return 2;
        if (level == LOD2) return 4;
        return 1;
    }
}
