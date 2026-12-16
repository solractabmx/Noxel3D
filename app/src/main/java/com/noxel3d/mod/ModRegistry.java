package com.noxel3d.mod;

import com.noxel3d.content.BlockDef;
import com.noxel3d.content.Content;
import com.noxel3d.mod.lang.ScriptError;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The mod-facing side of the content registry. Blocks and items live in
 * {@link Content}; this class keeps the mod list and the world-generation rules, and
 * forwards everything else.
 */
public final class ModRegistry {

    public static final int BLOCK_SLOTS = Content.BLOCK_SLOTS;
    public static final int ITEM_SLOTS = Content.ITEM_SLOTS;
    public static final int BLOCK_ID_BASE = Content.BLOCK_ID_BASE;
    public static final int ITEM_ID_BASE = Content.ITEM_ID_BASE;
    public static final int BLOCK_TILE_BASE = Content.BLOCK_TILE_BASE;
    public static final int ITEM_TILE_BASE = Content.ITEM_TILE_BASE;
    public static final int MOD_TILES = BLOCK_SLOTS + ITEM_SLOTS;

    /** A mod block or item, as seen by the texture atlas. pixels is its 16x16 ARGB texture, or null. */
    public static final class Entry {
        public final byte id;
        public final String name;
        public final String full;
        public final int r;
        public final int g;
        public final int b;
        public final boolean item;
        public final int tile;
        public int[] pixels;

        Entry(BlockDef d) {
            this.id = d.id;
            this.name = d.name;
            this.full = d.key;
            this.r = (d.mapColor >> 16) & 0xFF;
            this.g = (d.mapColor >> 8) & 0xFF;
            this.b = d.mapColor & 0xFF;
            this.item = d.item;
            this.tile = d.tiles[0];
            this.pixels = d.pixels;
        }
    }

    /** A world-generation rule. kind is "scatter" (on top of target) or "ore" (inside target). */
    public static final class Rule {
        public final String kind;
        public final byte block;
        public final byte target;
        public final int oneIn;
        public final int minY;
        public final int maxY;

        public Rule(String kind, byte block, byte target, int oneIn, int minY, int maxY) {
            this.kind = kind;
            this.block = block;
            this.target = target;
            this.oneIn = oneIn;
            this.minY = minY;
            this.maxY = maxY;
        }
    }

    private static final Set<String> MODS = new LinkedHashSet<>();
    private static final List<Rule> RULES = new ArrayList<>();

    private ModRegistry() {}

    public static synchronized void reset() {
        Content.reset();
        MODS.clear();
        RULES.clear();
    }

    public static synchronized void markMod(String mod) {
        MODS.add(mod);
    }

    public static synchronized List<String> mods() {
        return new ArrayList<>(MODS);
    }

    /** Adds a block or item from mod {@code mod}. Returns its id. */
    public static synchronized byte add(String mod, String name, int rgb, boolean item) throws ScriptError {
        try {
            return Content.createMod(mod, name, rgb, item).id;
        } catch (IllegalStateException e) {
            throw new ScriptError(e.getMessage());
        }
    }

    public static synchronized void setTexture(byte id, int[] argb) {
        BlockDef d = Content.get(id);
        if (d != null) d.pixels = argb;
    }

    /** When {@code block} is broken, {@code count} of {@code item} drop instead. */
    public static synchronized void setDrop(byte block, byte item, int count) {
        BlockDef d = Content.get(block);
        if (d != null) {
            d.dropItem = item;
            d.dropCount = count;
        }
    }

    /** Multiplies the time to break the block: 2 takes twice as long, 0.5 half as long. */
    public static synchronized void setHardness(byte block, float factor) {
        BlockDef d = Content.get(block);
        if (d != null) d.hardness = factor;
    }

    /** A passable block can be walked through and does not hide the blocks behind it. */
    public static synchronized void setPassable(byte block, boolean yes) {
        BlockDef d = Content.get(block);
        if (d != null) d.passable = yes;
    }

    public static synchronized void addRule(Rule rule) {
        RULES.add(rule);
    }

    public static synchronized List<Rule> rules() {
        return new ArrayList<>(RULES);
    }

    /** The item a block drops instead of itself, or -1 for no change. */
    public static synchronized int dropItem(byte block) {
        BlockDef d = Content.get(block);
        return d == null ? -1 : d.dropItem;
    }

    public static synchronized int dropCount(byte block) {
        BlockDef d = Content.get(block);
        return d == null ? 1 : d.dropCount;
    }

    public static synchronized float breakFactor(byte block) {
        BlockDef d = Content.get(block);
        return d == null ? 1f : d.hardness;
    }

    public static synchronized boolean isPassable(byte block) {
        BlockDef d = Content.get(block);
        return d != null && d.passable;
    }

    /** Every block and item added by mods. */
    public static synchronized List<Entry> entries() {
        List<Entry> out = new ArrayList<>();
        for (BlockDef d : Content.all()) {
            if (Content.isMod(d)) out.add(new Entry(d));
        }
        return out;
    }

    public static synchronized Entry entryOf(byte id) {
        BlockDef d = Content.get(id);
        return d != null && Content.isMod(d) ? new Entry(d) : null;
    }

    /** The atlas tile for a mod block or item, or -1 for built-in types. */
    public static synchronized int tileOf(byte id) {
        BlockDef d = Content.get(id);
        return d != null && Content.isMod(d) ? d.tiles[0] : -1;
    }

    public static synchronized boolean isItem(byte id) {
        BlockDef d = Content.get(id);
        return d != null && d.item;
    }

    public static synchronized String nameOf(byte id) {
        BlockDef d = Content.get(id);
        return d == null ? null : d.name;
    }

    /**
     * The id for a name used by a mod: "mod:name", a name from the same mod, or a
     * built-in name such as "log" or "stone". Returns -1 if there is no such block or item.
     */
    public static synchronized int resolve(String mod, String name) {
        BlockDef d = Content.resolve(mod, name);
        return d == null ? -1 : d.id;
    }
}
