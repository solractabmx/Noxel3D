package com.noxel3d.content;

import android.content.Context;

import com.noxel3d.crafting.Recipe;
import com.noxel3d.world.BlockType;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * The block and item registry. Built-in blocks and recipes come from text files in
 * assets/content; mods add to the same registry. Block ids stay stable because saves depend
 * on them: built-ins are 0 to 63, mod blocks 64 to 79, and mod items 80 to 95.
 */
public final class Content {

    public static final int BLOCK_SLOTS = 16;
    public static final int ITEM_SLOTS = 16;
    public static final int BLOCK_ID_BASE = 64;
    public static final int ITEM_ID_BASE = 80;
    /** Atlas tiles 0 to 22 are built-in, then mod blocks, then mod items. */
    public static final int BLOCK_TILE_BASE = 23;
    public static final int ITEM_TILE_BASE = BLOCK_TILE_BASE + BLOCK_SLOTS;
    public static final String BUILTIN_NAMESPACE = "noxel";

    private static final String BLOCKS_ASSET = "content/blocks.txt";
    private static final String RECIPES_ASSET = "content/recipes.txt";
    private static final String WATER_ASSET = "content/water.txt";
    private static final String SOUNDS_ASSET = "sounds/sounds.txt";

    /** Ids the game code refers to by name. The content file must define each of them. */
    private static final byte[] REQUIRED = {
            BlockType.AIR, BlockType.GRASS, BlockType.DIRT, BlockType.STONE, BlockType.UNBREAKABLE,
            BlockType.LOG, BlockType.LEAVES, BlockType.BUSH, BlockType.BLUEBERRY, BlockType.PLANKS,
            BlockType.STICK, BlockType.WATER
    };

    private static final Map<Byte, BlockDef> BY_ID = new LinkedHashMap<>();
    /** Indexed by id (as unsigned) for fast lookups. Written only at startup and when mods load. */
    private static final BlockDef[] BY_ARRAY = new BlockDef[256];
    /** Block id for each water level 1 to 8. */
    private static final byte[] FLUID_BY_LEVEL = new byte[9];
    private static final Map<String, BlockDef> BY_KEY = new HashMap<>();
    private static final List<Recipe> BUILTIN_RECIPES = new ArrayList<>();
    private static int blockCount;
    private static int itemCount;
    private static String blocksText;
    private static String recipesText;
    private static boolean loaded;

    private Content() {}

    /** Reads the built-in blocks and recipes from the app's assets. Safe to call more than once. */
    public static synchronized void load(Context context) {
        if (loaded) return;
        try {
            blocksText = readAsset(context, BLOCKS_ASSET);
            recipesText = readAsset(context, RECIPES_ASSET);
            WaterSettings.load(readAsset(context, WATER_ASSET));
            SoundEffects.load(readAsset(context, SOUNDS_ASSET));
            WaterSettings.loadWorld(readAsset(context, "content/world.txt"));
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read built-in content: " + e.getMessage(), e);
        }
        loaded = true;
        reset();
    }

    /** Removes all mod content and reloads the built-in blocks, items and recipes. */
    public static synchronized void reset() {
        BY_ID.clear();
        BY_KEY.clear();
        java.util.Arrays.fill(BY_ARRAY, null);
        java.util.Arrays.fill(FLUID_BY_LEVEL, (byte) 0);
        BUILTIN_RECIPES.clear();
        blockCount = 0;
        itemCount = 0;
        if (!loaded) return;

        for (BlockDef d : BlockFile.parse(blocksText)) register(d);
        for (BlockDef d : BY_ID.values()) {
            if (d.dropName == null) continue;
            BlockDef target = BY_KEY.get(BUILTIN_NAMESPACE + ":" + d.dropName);
            if (target == null) {
                throw new IllegalStateException(d.name + " drops an unknown block: " + d.dropName);
            }
            d.dropItem = target.id;
        }
        BUILTIN_RECIPES.addAll(parseRecipes(recipesText));
        verifyRequired();
    }

    static synchronized void register(BlockDef def) {
        BY_ID.put(def.id, def);
        BY_ARRAY[def.id & 0xFF] = def;
        if (def.fluidLevel > 0) FLUID_BY_LEVEL[def.fluidLevel] = def.id;
        BY_KEY.put(def.key, def);
    }

    /** The block id for a water level 1 to 8, or air if there is none. */
    public static byte fluidForLevel(int level) {
        return level < 1 || level > 8 ? BlockType.AIR : FLUID_BY_LEVEL[level];
    }

    /** The definition for an id, or null. Not locked: it is called once per block in hot loops. */
    public static BlockDef get(byte id) {
        return BY_ARRAY[id & 0xFF];
    }

    public static synchronized BlockDef byKey(String key) {
        return BY_KEY.get(key);
    }

    public static synchronized List<BlockDef> all() {
        return new ArrayList<>(BY_ID.values());
    }

    /** The built-in recipes, as loaded from assets/content/recipes.txt. */
    public static synchronized List<Recipe> builtinRecipes() {
        return new ArrayList<>(BUILTIN_RECIPES);
    }

    /** Whether this definition was added by a mod. */
    public static boolean isMod(BlockDef def) {
        return def.id >= BLOCK_ID_BASE;
    }

    /**
     * Looks up a name used in a mod: "mod:name", a name from mod {@code mod}, or a
     * built-in name such as "log". Returns null if there is no such block or item.
     */
    public static synchronized BlockDef resolve(String mod, String name) {
        if (name.contains(":")) return BY_KEY.get(name);
        BlockDef own = BY_KEY.get(mod + ":" + name);
        return own != null ? own : BY_KEY.get(BUILTIN_NAMESPACE + ":" + name);
    }

    /** Adds a mod block or item with a flat colour. Throws if the name is taken or the slots are full. */
    public static synchronized BlockDef createMod(String mod, String name, int rgb, boolean item) {
        String key = mod + ":" + name;
        if (BY_KEY.containsKey(key)) throw new IllegalStateException("'" + name + "' is defined twice");
        byte id;
        int tile;
        if (item) {
            if (itemCount >= ITEM_SLOTS) {
                throw new IllegalStateException("all " + ITEM_SLOTS + " mod item slots are used");
            }
            id = (byte) (ITEM_ID_BASE + itemCount);
            tile = ITEM_TILE_BASE + itemCount;
            itemCount++;
        } else {
            if (blockCount >= BLOCK_SLOTS) {
                throw new IllegalStateException("all " + BLOCK_SLOTS + " mod block slots are used");
            }
            id = (byte) (BLOCK_ID_BASE + blockCount);
            tile = BLOCK_TILE_BASE + blockCount;
            blockCount++;
        }
        BlockDef def = new BlockDef(id, key, name, item,
                item ? BlockDef.Render.SPRITE : BlockDef.Render.CUBE, BlockDef.same(tile));
        def.mapColor = 0xFF000000 | (rgb & 0xFFFFFF);
        def.placeable = !item;
        def.creativePalette = !item;
        def.debugPalette = true;
        register(def);
        return def;
    }

    /** The blocks offered in Creative: built-in and mod blocks that are flagged for it. */
    public static synchronized byte[] creativePalette() {
        return ids(d -> d.creativePalette);
    }

    /** Everything offered in Debug mode. */
    public static synchronized byte[] debugPalette() {
        return ids(d -> d.debugPalette);
    }

    private static byte[] ids(Predicate<BlockDef> keep) {
        List<Byte> out = new ArrayList<>();
        for (BlockDef d : BY_ID.values()) {
            if (keep.test(d)) out.add(d.id);
        }
        byte[] result = new byte[out.size()];
        for (int i = 0; i < result.length; i++) result[i] = out.get(i);
        return result;
    }

    private static List<Recipe> parseRecipes(String text) {
        List<Recipe> out = new ArrayList<>();
        String[] lines = text.split("\n");
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            int hash = line.indexOf('#');
            if (hash >= 0) line = line.substring(0, hash);
            line = line.trim();
            if (line.isEmpty()) continue;
            String[] t = line.split("\\s+");
            try {
                out.add(t[0].equals("craft") ? parseCraft(t) : parseTransform(t));
            } catch (RuntimeException e) {
                throw new IllegalArgumentException("recipes line " + (i + 1) + ": " + e.getMessage());
            }
        }
        return out;
    }

    private static Recipe parseTransform(String[] t) {
        if (t.length != 4 || !t[0].equals("recipe")) {
            throw new IllegalArgumentException("expected: recipe <input> <output> <count>");
        }
        return new Recipe(idOf(t[1]), idOf(t[2]), Integer.parseInt(t[3]));
    }

    private static Recipe parseCraft(String[] t) {
        if (t.length < 5 || !t[2].equals("=") || (t.length - 3) % 2 != 0) {
            throw new IllegalArgumentException("expected: craft <output> = <name> <count> ...");
        }
        int n = (t.length - 3) / 2;
        byte[] ids = new byte[n];
        int[] counts = new int[n];
        for (int k = 0; k < n; k++) {
            ids[k] = idOf(t[3 + 2 * k]);
            counts[k] = Integer.parseInt(t[4 + 2 * k]);
        }
        return new Recipe(idOf(t[1]), 1, ids, counts);
    }

    private static byte idOf(String name) {
        BlockDef d = BY_KEY.get(BUILTIN_NAMESPACE + ":" + name);
        if (d == null) throw new IllegalArgumentException("unknown block name '" + name + "'");
        return d.id;
    }

    private static void verifyRequired() {
        for (byte id : REQUIRED) {
            if (!BY_ID.containsKey(id)) {
                throw new IllegalStateException("built-in block id " + id + " is missing from " + BLOCKS_ASSET);
            }
        }
    }

    private static String readAsset(Context context, String path) throws IOException {
        try (InputStream in = context.getAssets().open(path)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
