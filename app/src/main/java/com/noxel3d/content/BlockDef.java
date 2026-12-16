package com.noxel3d.content;

/**
 * Everything the game knows about one block or item. Built-in and mod content use this
 * same shape, so adding a block means adding data, not editing switch statements.
 */
public final class BlockDef {

    /** How a block is drawn. NONE is air. CUBE is a full block. CROSS is two crossed sprites. SPRITE is a flat item. */
    public enum Render { NONE, CUBE, CROSS, SPRITE }

    public final byte id;
    /** Unique key, such as "noxel:log" or "mymod:ruby". */
    public final String key;
    /** Short name used in the debug view and in mod scripts. */
    public final String name;
    public final boolean item;
    public final Render render;
    /** Atlas tile per face, in the order +X, -X, +Y (top), -Y (bottom), +Z, -Z. */
    public final int[] tiles = new int[6];

    public boolean placeable;
    public boolean breakable = true;
    public boolean passable;
    public boolean slowsWalk;
    /** A plant: it breaks when the block below it is removed. */
    public boolean needsGround;
    /** Alpha-tested: does not hide the faces of its neighbours. */
    public boolean transparent;
    /** A liquid such as water. */
    public boolean fluid;
    /** Water level 1 to 8 (8 is a source), or 0 for anything that is not water. */
    public int fluidLevel;
    /** The material whose sounds this block makes when placed or broken. */
    public String soundKind = "default";
    /** Density compared with water: below 1 floats, above 1 sinks. */
    public float density = 1.5f;
    /** For a tool: the block kind it mines (pickaxe, axe or shovel), or null. */
    public String toolKind;
    /** For a tool: how many times faster than normal it mines its kind of block. */
    public float toolSpeed = 1f;
    /** For a tool: how many blocks it can break before it breaks. 0 means it is not a tool. */
    public int durability;
    /** The tool kind this block is mined fastest with, or null. */
    public String mineKind;
    public boolean creativePalette;
    public boolean debugPalette;
    /** The item this block drops when broken, or -1 to drop itself. */
    public int dropItem = -1;
    /** Name of the block to drop, read from the content file and resolved after loading. */
    public String dropName;
    public int dropCount = 1;
    /** Multiplies the time to break. 2 is twice as slow, 0.5 is twice as fast. */
    public float hardness = 1f;
    /** Food restored when this item is eaten. Zero means it is not food. */
    public float food;
    /** Colour on the radar, as ARGB. */
    public int mapColor = 0xFFC8C8C8;
    /** Name of a registered BlockBehavior, or null for none. */
    public String behaviour;
    /** Mod texture, 16x16 ARGB, or null for a flat colour. */
    public int[] pixels;

    public BlockDef(byte id, String key, String name, boolean item, Render render, int[] faces) {
        this.id = id;
        this.key = key;
        this.name = name;
        this.item = item;
        this.render = render;
        System.arraycopy(faces, 0, tiles, 0, 6);
    }

    /** The same tile on all six faces. */
    public static int[] same(int tile) {
        return new int[]{tile, tile, tile, tile, tile, tile};
    }
}
