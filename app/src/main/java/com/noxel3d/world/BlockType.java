package com.noxel3d.world;

import com.noxel3d.content.BlockBehavior;
import com.noxel3d.content.BlockDef;
import com.noxel3d.content.Behaviours;
import com.noxel3d.content.Content;

/**
 * Ids for the built-in blocks and items, and queries about any block or item. Every
 * answer comes from the content registry, so new blocks need no change here.
 */
public final class BlockType {

    private BlockType() {}

    // Built-in ids. Saves store these numbers, so they must not change.
    public static final byte AIR = 0;
    public static final byte GRASS = 1;
    public static final byte DIRT = 2;
    public static final byte STONE = 3;
    public static final byte UNBREAKABLE = 4;
    public static final byte LOG = 5;
    public static final byte LEAVES = 6;
    public static final byte BUSH = 7;
    public static final byte BLUEBERRY = 8;
    public static final byte PLANKS = 9;
    public static final byte STICK = 10;
    public static final byte DEEPSLATE = 30;
    public static final byte DEEPSLATE_COPPER_ORE = 31;
    public static final byte STONE_COPPER_ORE = 32;
    public static final byte RAW_COPPER = 33;
    public static final byte COBBLESTONE = 34;
    public static final byte STONE_BRICKS = 35;
    public static final byte DEEP_BRICKS = 36;
    public static final byte COPPER_BLOCK = 37;
    public static final byte COAL_ORE = 38;
    public static final byte COAL = 39;
    public static final byte STONE_PICKAXE = 40;
    public static final byte STONE_AXE = 41;
    public static final byte STONE_SHOVEL = 42;
    public static final byte WATER = 11;

    // Built-in atlas tiles.
    public static final int TILE_GRASS_TOP = 0;
    public static final int TILE_GRASS_SIDE = 1;
    public static final int TILE_DIRT = 2;
    public static final int TILE_STONE = 3;
    public static final int TILE_UNBREAKABLE = 4;
    public static final int TILE_LOG_SIDE = 5;
    public static final int TILE_LOG_TOP = 6;
    public static final int TILE_LEAVES = 7;
    public static final int TILE_BUSH = 8;
    public static final int TILE_BLUEBERRY = 9;
    public static final int TILE_PLANKS = 10;
    public static final int TILE_STICK = 11;
    public static final int TILE_DEEPSLATE = 13;
    public static final int TILE_DEEP_COPPER = 14;
    public static final int TILE_STONE_COPPER = 15;
    public static final int TILE_RAW_COPPER = 16;
    public static final int TILE_COBBLESTONE = 17;
    public static final int TILE_STONE_BRICKS = 18;
    public static final int TILE_DEEP_BRICKS = 19;
    public static final int TILE_COPPER_BLOCK = 20;
    public static final int TILE_COAL_ORE = 21;
    public static final int TILE_COAL = 22;
    public static final int TILE_WATER = 12;

    /** Number of 16x16 tiles in the texture atlas. */
    public static final int ATLAS_TILES = 56;

    private static BlockDef def(byte t) {
        return Content.get(t);
    }

    /** Readable name of a block or item, for the debug view. */
    public static String nameOf(byte t) {
        BlockDef d = def(t);
        return d != null ? d.name : "block " + t;
    }

    /** Whether a block can be placed from the inventory. */
    public static boolean isPlaceable(byte t) {
        BlockDef d = def(t);
        return d != null && d.placeable;
    }

    /** Whether a block can be broken at all. */
    public static boolean isBreakable(byte t) {
        BlockDef d = def(t);
        return d != null && d.breakable;
    }

    /** The id of the item a broken block gives, or the block itself if it gives itself. */
    public static byte dropFor(byte type) {
        BlockDef d = def(type);
        return d != null && d.dropItem >= 0 ? (byte) d.dropItem : type;
    }

    /** The atlas tile for one face. Faces: 0 +X, 1 -X, 2 +Y (top), 3 -Y (bottom), 4 +Z, 5 -Z. */
    public static int tileFor(byte type, int face) {
        BlockDef d = def(type);
        return d != null ? d.tiles[face] : TILE_DIRT;
    }

    /** A full, opaque block that the player and the world collide with. */
    public static boolean isSolid(byte t) {
        BlockDef d = def(t);
        return d != null && d.render == BlockDef.Render.CUBE && !d.passable;
    }

    /** Drawn as crossed sprites, like a bush. */
    public static boolean isCross(byte t) {
        BlockDef d = def(t);
        return d != null && d.render == BlockDef.Render.CROSS;
    }

    /** Drawn as a flat sprite, such as an item or a bush. */
    public static boolean isSprite(int t) {
        BlockDef d = def((byte) t);
        return d != null && (d.render == BlockDef.Render.CROSS || d.render == BlockDef.Render.SPRITE);
    }

    /** Water: walked through, swum in, and drawn translucent. Not an item. */
    public static boolean isFluid(byte t) {
        BlockDef d = def(t);
        return d != null && d.fluid;
    }

    /** Hides the faces of neighbouring blocks. Leaves and water do not. */
    public static boolean isOpaque(byte t) {
        BlockDef d = def(t);
        return d != null && d.render == BlockDef.Render.CUBE && !d.transparent && !d.passable;
    }

    /** Alpha-tested: light shows through the holes. Leaves are transparent. */
    public static boolean isTransparent(byte t) {
        BlockDef d = def(t);
        return d != null && d.transparent;
    }

    /** Water level 1 to 8 (8 is a source), or 0 if this is not water. */
    public static int fluidLevel(byte t) {
        BlockDef d = def(t);
        return d != null ? d.fluidLevel : 0;
    }

    /** Height of the water surface in its block, from 0 to 1, by level. */
    public static float fluidHeight(byte t) {
        int level = fluidLevel(t);
        return level <= 0 ? 0f : 0.1f + 0.8f * level / 8f;
    }

    /** Uses a tool (its durability), or 0 if it is not a tool. */
    public static int durability(byte t) {
        BlockDef d = def(t);
        return d != null ? d.durability : 0;
    }

    /** How much faster a tool mines a block: its speed if the kind matches, otherwise 1. */
    public static float toolSpeedFor(byte tool, byte block) {
        BlockDef t = def(tool);
        BlockDef b = def(block);
        if (t == null || b == null || t.toolKind == null || !t.toolKind.equals(b.mineKind)) return 1f;
        return t.toolSpeed;
    }

    /** Density compared with water: below 1 floats, above 1 sinks. */
    public static float density(byte t) {
        BlockDef d = def(t);
        return d != null ? d.density : 1.5f;
    }

    /** The material whose sounds this block makes. "default" if it has none. */
    public static String soundKind(byte t) {
        BlockDef d = def(t);
        return d != null ? d.soundKind : "default";
    }

    public static byte fluidForLevel(int level) {
        return Content.fluidForLevel(level);
    }

    /** A plant that needs a solid block under it. */
    public static boolean needsGround(byte t) {
        BlockDef d = def(t);
        return d != null && d.needsGround;
    }

    /** Walking through this block is slowed. */
    public static boolean slowsWalk(byte t) {
        BlockDef d = def(t);
        return d != null && d.slowsWalk;
    }

    /** Food restored by eating this item, or 0 if it is not food. */
    public static float foodValue(byte t) {
        BlockDef d = def(t);
        return d != null ? d.food : 0f;
    }

    /** Colour on the radar, as ARGB. */
    public static int mapColor(byte t) {
        BlockDef d = def(t);
        return d != null ? d.mapColor : 0xFFC8C8C8;
    }

    /** The behaviour run when this block is placed or broken. */
    public static BlockBehavior behaviourOf(byte t) {
        BlockDef d = def(t);
        return d == null ? BlockBehavior.NONE : Behaviours.of(d.behaviour);
    }

    /** The blocks offered in Creative. */
    public static byte[] creativePalette() {
        return Content.creativePalette();
    }

    /** Everything offered in Debug mode. */
    public static byte[] debugPalette() {
        return Content.debugPalette();
    }
}
