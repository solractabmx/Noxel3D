package com.noxel3d.world;

import com.noxel3d.content.WaterSettings;

import java.util.List;

/**
 * Terrain per chunk.
 * FLAT: the same layered ground at a fixed height.
 * TERRAIN: heights from fractal Perlin noise, with stone, dirt and grass layers.
 * Both modes get bushes on the grass. Terrain also gets trees, placed by a seeded hash
 * so neighbouring chunks agree on them.
 */
public final class WorldGenerator {

    private static final double TERRAIN_SCALE = 1.0 / 48.0;
    private static final int TERRAIN_BASE = 12;
    private static final double TERRAIN_AMPLITUDE = 9.0;
    private static final int OCTAVES = 5;
    private static final double PERSISTENCE = 0.5;
    private static final double LACUNARITY = 2.0;

    /** Trees whose roots are this close to a chunk edge can still reach into it. */
    private static final int TREE_MARGIN = 3;
    /** Roughly one tree root per this many columns. */
    private static final int TREE_ODDS = 200;
    /** The world is split into cells this size. Each cell has a clump of bushes or none. */
    private static final int BUSH_CELL = 16;
    /** About one cell in this many has a clump. */
    private static final int BUSH_CLUSTER_ODDS = 12;
    /** A clump's bushes lie within this distance of its centre. */
    private static final int BUSH_RADIUS = 2;
    /** Keeps trees and bushes away from the spawn point at column (8, 8). */
    private static final int SPAWN_CLEAR = 4;

    /** Water fills every low place up to this height. */
    public static final int SEA_LEVEL = 12;
    private static final int LAKE_BED = SEA_LEVEL - 3;
    private static final double LAKE_SCALE = 1.0 / 90.0;
    private static final double LAKE_START = 0.18;
    private static final double LAKE_FULL = 0.28;
    private static final double OCEAN_SCALE = 1.0 / 220.0;
    private static final double OCEAN_START = -0.20;
    private static final double OCEAN_FULL = -0.36;
    private static final int RIVER_BED = SEA_LEVEL - 2;
    private static final double RIVER_SCALE = 1.0 / 150.0;
    /** Half-width of a river, in noise units. Smaller means a narrower channel. */
    private static final double RIVER_WIDTH = 0.012;
    /** Water fades in between these distances from the origin, so the spawn point stays dry. */
    private static final double DRY_INNER = 12.0;
    private static final double DRY_OUTER = 28.0;

    private WorldGenerator() {}

    /** Height of the grass surface at block column (x, z). */
    public static int terrainHeight(PerlinNoise noise, int x, int z) {
        double n = noise.fbm(x * TERRAIN_SCALE, z * TERRAIN_SCALE, OCTAVES, PERSISTENCE, LACUNARITY);
        double h = TERRAIN_BASE + n * TERRAIN_AMPLITUDE;
        // Each water feature pulls the ground down to its own bed. Oceans are applied last.
        double dry = dryness(x, z);
        h = h + (RIVER_BED - h) * riverMask(noise, x, z) * dry;
        h = h + (LAKE_BED - h) * lakeMask(noise, x, z) * dry;
        h = h + (oceanBed(noise, x, z) - h) * oceanMask(noise, x, z) * dry;
        return Math.max(World.MIN_Y + 2, Math.min(World.MAX_Y - 12, (int) Math.round(h)));
    }

    /** 0 near the spawn point, rising to 1 far from it. */
    private static double dryness(int x, int z) {
        return smoothstep(DRY_INNER, DRY_OUTER, Math.sqrt((double) x * x + (double) z * z));
    }

    /** Smooth step from a to b. Works whether a is below or above b. */
    private static double smoothstep(double a, double b, double v) {
        double t = Math.max(0.0, Math.min(1.0, (v - a) / (b - a)));
        return t * t * (3.0 - 2.0 * t);
    }

    /**
     * Caves: where two smooth noise fields both cross zero, the ground is hollow. Their zero
     * lines curve, so the tunnels twist and join up. Only well below the surface.
     */
    private static boolean isCave(PerlinNoise noise, int x, int y, int z) {
        double k = WaterSettings.caveScale();
        double dy = WaterSettings.caveY();
        double w = WaterSettings.caveWidth();
        double a = noise.fbm(x * k + y * dy, z * k - y * dy, 2, 0.5, 2.0);
        if (Math.abs(a) >= w) return false;
        double b = noise.fbm(x * k - 900.0 + y * dy, z * k + 400.0 + y * dy, 2, 0.5, 2.0);
        return Math.abs(b) < w;
    }

    /**
     * The block below the soil: stone above the deep level, deepslate at and below it, with
     * copper ore scattered through each. Deterministic, so a world always has the same ores.
     */
    private static byte underground(int wx, int y, int wz, long seed) {
        long h = ((wx * 73856093L) ^ (y * 19349663L) ^ (wz * 83492791L) ^ seed) & 0x7fffffffL;
        if (y <= WaterSettings.deepLevel()) {
            return h % WaterSettings.deepCopperOdds() == 0 ? BlockType.DEEPSLATE_COPPER_ORE : BlockType.DEEPSLATE;
        }
        if (h % WaterSettings.stoneCopperOdds() == 1) return BlockType.STONE_COPPER_ORE;
        if (h % WaterSettings.coalOdds() == 2) return BlockType.COAL_ORE;
        return BlockType.STONE;
    }

    /** Lakes: round basins where a low-frequency noise is high. */
    private static double lakeMask(PerlinNoise noise, int x, int z) {
        double n = noise.fbm(x * LAKE_SCALE + 500.0, z * LAKE_SCALE - 500.0, 3, 0.5, 2.0);
        return smoothstep(LAKE_START, LAKE_FULL, n);
    }

    /** The sea floor under an ocean: shallow in most oceans, much deeper where the deep field is high. */
    private static int oceanBed(PerlinNoise noise, int x, int z) {
        double d = noise.fbm(x * WaterSettings.oceanScale() - 4000.0, z * WaterSettings.oceanScale() + 4000.0, 3, 0.5, 2.0);
        double t = smoothstep(WaterSettings.deepOceanStart(), WaterSettings.deepOceanFull(), d);
        double depth = WaterSettings.oceanDepth() + (WaterSettings.deepOceanDepth() - WaterSettings.oceanDepth()) * t;
        return SEA_LEVEL - (int) Math.round(depth);
    }

    /** Oceans: large low regions where a continent noise is strongly negative. */
    private static double oceanMask(PerlinNoise noise, int x, int z) {
        double c = noise.fbm(x * OCEAN_SCALE + 3000.0, z * OCEAN_SCALE - 3000.0, 3, 0.5, 2.0);
        return smoothstep(OCEAN_START, OCEAN_FULL, c);
    }

    /**
     * Rivers: winding lines. A noise crosses zero along curving lines; close to those lines
     * the ground is carved into a channel.
     */
    private static double riverMask(PerlinNoise noise, int x, int z) {
        double r = Math.abs(noise.fbm(x * RIVER_SCALE + 7000.0, z * RIVER_SCALE - 7000.0, 2, 0.5, 2.0));
        return 1.0 - smoothstep(RIVER_WIDTH, RIVER_WIDTH * 2.0, r);
    }

    public static void generateChunk(Chunk chunk, WorldMode mode, PerlinNoise noise, long seed) {
        int dirtDepth = mode == WorldMode.TERRAIN ? 3 : 1;
        // One height per column, computed once and shared by the terrain, bushes and rules.
        int[] heights = new int[World.CHUNK_SIZE * World.CHUNK_SIZE];
        for (int lx = 0; lx < World.CHUNK_SIZE; lx++) {
            for (int lz = 0; lz < World.CHUNK_SIZE; lz++) {
                int wx = chunk.cx * World.CHUNK_SIZE + lx;
                int wz = chunk.cz * World.CHUNK_SIZE + lz;
                heights[lx * World.CHUNK_SIZE + lz] = mode == WorldMode.TERRAIN
                        ? terrainHeight(noise, wx, wz)
                        : World.SURFACE_Y;
            }
        }
        for (int lx = 0; lx < World.CHUNK_SIZE; lx++) {
            for (int lz = 0; lz < World.CHUNK_SIZE; lz++) {
                int top = heights[lx * World.CHUNK_SIZE + lz];
                int wx = chunk.cx * World.CHUNK_SIZE + lx;
                int wz = chunk.cz * World.CHUNK_SIZE + lz;
                boolean flooded = mode == WorldMode.TERRAIN && top < SEA_LEVEL;

                for (int y = World.MIN_Y; y <= top; y++) {
                    byte type;
                    if (y <= World.MIN_Y + 1) type = BlockType.UNBREAKABLE;
                    else if (y > World.MIN_Y + 1 && isCave(noise, wx, y, wz)) type = BlockType.AIR;
                    else if (y == top) type = flooded ? BlockType.DIRT : BlockType.GRASS;
                    else if (y >= top - dirtDepth) type = BlockType.DIRT;
                    else type = underground(wx, y, wz, seed);
                    chunk.setRaw(lx, y, lz, type);
                }
                for (int y = top + 1; flooded && y <= SEA_LEVEL; y++) {
                    chunk.setRaw(lx, y, lz, BlockType.fluidForLevel(WaterSettings.generatedLevel()));
                }
            }
        }

        if (mode == WorldMode.TERRAIN) {
            placeTrees(chunk, noise, seed);
        }
        placeBushes(chunk, heights, seed);
        applyRules(chunk, seed);
    }

    private static void placeTrees(Chunk chunk, PerlinNoise noise, long seed) {
        int baseX = chunk.cx * World.CHUNK_SIZE;
        int baseZ = chunk.cz * World.CHUNK_SIZE;

        for (int tx = baseX - TREE_MARGIN; tx < baseX + World.CHUNK_SIZE + TREE_MARGIN; tx++) {
            for (int tz = baseZ - TREE_MARGIN; tz < baseZ + World.CHUNK_SIZE + TREE_MARGIN; tz++) {
                if (!isTreeRoot(tx, tz, seed)) continue;

                int h = terrainHeight(noise, tx, tz);
                if (h < SEA_LEVEL) continue;
                long r = hash(tx, tz, seed ^ 0x5DEECE66DL);
                int trunk = 4 + (int) (r & 3L) % 3;   // 4 to 6 blocks
                int top = h + trunk;
                if (top + 2 > World.MAX_Y) continue;

                // Canopy: three layers, wider at the bottom, corners trimmed on the top.
                for (int dy = -2; dy <= 1; dy++) {
                    int radius = dy == 1 ? 1 : 2;
                    for (int dx = -radius; dx <= radius; dx++) {
                        for (int dz = -radius; dz <= radius; dz++) {
                            boolean corner = Math.abs(dx) == radius && Math.abs(dz) == radius;
                            if (corner && (dy == 1 || ((r >> (dx + dz + 4)) & 1L) == 0L)) continue;
                            setIfInChunk(chunk, tx + dx, top + dy, tz + dz, BlockType.LEAVES, true);
                        }
                    }
                }

                // Trunk, placed last so it stays visible through the leaves.
                for (int y = h + 1; y <= top; y++) {
                    setIfInChunk(chunk, tx, y, tz, BlockType.LOG, false);
                }
            }
        }
    }

    /** Bushes sit on grass, in the air above it, and never on a tree or in the spawn area. */
    private static void placeBushes(Chunk chunk, int[] heights, long seed) {
        for (int lx = 0; lx < World.CHUNK_SIZE; lx++) {
            for (int lz = 0; lz < World.CHUNK_SIZE; lz++) {
                int wx = chunk.cx * World.CHUNK_SIZE + lx;
                int wz = chunk.cz * World.CHUNK_SIZE + lz;
                int top = heights[lx * World.CHUNK_SIZE + lz];
                if (top + 1 > World.MAX_Y) continue;
                if (chunk.get(lx, top, lz) != BlockType.GRASS) continue;
                if (chunk.get(lx, top + 1, lz) != BlockType.AIR) continue;
                if (Math.abs(wx - 8) <= SPAWN_CLEAR && Math.abs(wz - 8) <= SPAWN_CLEAR) continue;
                if (bushHere(wx, wz, seed)) {
                    chunk.setRaw(lx, top + 1, lz, BlockType.BUSH);
                }
            }
        }
    }

    /** Applies the scatter and ore rules from mods. Each rule gets its own hash salt. */
    private static void applyRules(Chunk chunk, long seed) {
        List<com.noxel3d.mod.ModRegistry.Rule> rules = com.noxel3d.mod.ModRegistry.rules();
        if (rules.isEmpty()) return;
        int baseX = chunk.cx * World.CHUNK_SIZE;
        int baseZ = chunk.cz * World.CHUNK_SIZE;
        for (int r = 0; r < rules.size(); r++) {
            com.noxel3d.mod.ModRegistry.Rule rule = rules.get(r);
            long salt = seed ^ (0x6A09E667F3BCC909L * (r + 1));
            for (int lx = 0; lx < World.CHUNK_SIZE; lx++) {
                for (int lz = 0; lz < World.CHUNK_SIZE; lz++) {
                    int wx = baseX + lx;
                    int wz = baseZ + lz;
                    if (rule.kind.equals("scatter")) {
                        int top = -1;
                        for (int y = World.MAX_Y; y >= World.MIN_Y; y--) {
                            if (chunk.get(lx, y, lz) != BlockType.AIR) {
                                top = y;
                                break;
                            }
                        }
                        int y = top + 1;
                        if (top >= World.MIN_Y && y <= World.MAX_Y && y >= rule.minY && y <= rule.maxY
                                && chunk.get(lx, top, lz) == rule.target
                                && chunk.get(lx, y, lz) == BlockType.AIR
                                && Math.floorMod(hash3(wx, y, wz, salt), (long) rule.oneIn) == 0L) {
                            chunk.setRaw(lx, y, lz, rule.block);
                        }
                    } else {
                        int top = Math.min(rule.maxY, World.MAX_Y);
                        for (int y = rule.minY; y <= top; y++) {
                            if (chunk.get(lx, y, lz) == rule.target
                                    && Math.floorMod(hash3(wx, y, wz, salt), (long) rule.oneIn) == 0L) {
                                chunk.setRaw(lx, y, lz, rule.block);
                            }
                        }
                    }
                }
            }
        }
    }

    private static long hash3(int x, int y, int z, long salt) {
        return hash(x, z, salt ^ (y * 0x2545F4914F6CDD1DL));
    }

    /** True if column (wx, wz) is part of a bush clump. Same answer in every chunk. */
    private static boolean bushHere(int wx, int wz, long seed) {
        int cellX = Math.floorDiv(wx, BUSH_CELL);
        int cellZ = Math.floorDiv(wz, BUSH_CELL);
        long ch = hash(cellX, cellZ, seed ^ 0xB05BL);
        if (Math.floorMod(ch, BUSH_CLUSTER_ODDS) != 0) return false;

        int cx = cellX * BUSH_CELL + (int) Math.floorMod(ch >>> 8, (long) BUSH_CELL);
        int cz = cellZ * BUSH_CELL + (int) Math.floorMod(ch >>> 20, (long) BUSH_CELL);
        int dx = wx - cx;
        int dz = wz - cz;
        if (dx * dx + dz * dz > BUSH_RADIUS * BUSH_RADIUS) return false;
        return Math.floorMod(hash(wx, wz, seed ^ 0xB05CL), 3L) != 0;
    }

    private static void setIfInChunk(Chunk chunk, int wx, int y, int wz, byte type, boolean onlyIfAir) {
        int lx = wx - chunk.cx * World.CHUNK_SIZE;
        int lz = wz - chunk.cz * World.CHUNK_SIZE;
        if (lx < 0 || lx >= World.CHUNK_SIZE || lz < 0 || lz >= World.CHUNK_SIZE) return;
        if (y < World.MIN_Y || y > World.MAX_Y) return;
        if (onlyIfAir && chunk.get(lx, y, lz) != BlockType.AIR) return;
        chunk.setRaw(lx, y, lz, type);
    }

    private static boolean isTreeRoot(int x, int z, long seed) {
        if (Math.abs(x - 8) <= SPAWN_CLEAR && Math.abs(z - 8) <= SPAWN_CLEAR) return false;
        return Math.floorMod(hash(x, z, seed), TREE_ODDS) == 0;
    }

    /** Stable 64-bit hash of a column and the world seed (SplitMix64 style). */
    private static long hash(int x, int z, long seed) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL);
        h ^= h >>> 33;
        h *= 0xFF51AFD7ED558CCDL;
        h ^= h >>> 33;
        h *= 0xC4CEB9FE1A85EC53L;
        h ^= h >>> 33;
        return h;
    }
}
