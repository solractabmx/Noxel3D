package com.noxel3d.crafting;

import com.noxel3d.inventory.InventoryModel;
import com.noxel3d.world.BlockType;

import java.util.ArrayList;
import java.util.List;

/**
 * All crafting recipes: the built-in ones, plus any added by mods. A grid with one kind of item
 * matches a transform for that item. A grid with several kinds matches a craft when it holds
 * exactly the craft's ingredients and nothing else.
 */
public final class Recipes {

    private Recipes() {}

    private static final List<Recipe> BUILT_IN = com.noxel3d.content.Content.builtinRecipes();

    private static final List<Recipe> ALL = new ArrayList<>(BUILT_IN);

    public static synchronized List<Recipe> all() {
        return new ArrayList<>(ALL);
    }

    public static synchronized void register(Recipe r) {
        ALL.add(r);
    }

    /** Removes the mod recipes, keeping the built-in ones. */
    public static synchronized void resetMods() {
        ALL.clear();
        ALL.addAll(BUILT_IN);
    }

    /** A recipe that matches the grid, and how many times it is made. */
    public static final class Match {
        public final Recipe recipe;
        public final int units;

        Match(Recipe recipe, int units) {
            this.recipe = recipe;
            this.units = units;
        }
    }

    /** The recipe for the grid's contents, or null if nothing matches. */
    public static Match match(InventoryModel grid, int slots) {
        int[] have = new int[256];
        int kinds = 0;
        int total = 0;
        byte single = BlockType.AIR;
        for (int j = 0; j < slots; j++) {
            int c = grid.countAt(j);
            if (c == 0) continue;
            byte t = grid.typeAt(j);
            if (have[t & 0xFF] == 0) kinds++;
            have[t & 0xFF] += c;
            total += c;
            single = t;
        }
        if (kinds == 0) return null;
        if (kinds == 1) {
            Recipe r = findTransform(single);
            if (r != null) return new Match(r, total);
        }
        Recipe craft = findCraft(have, total);
        return craft == null ? null : new Match(craft, 1);
    }

    private static synchronized Recipe findTransform(byte input) {
        for (Recipe r : ALL) {
            if (r.ingredients == null && r.input == input) return r;
        }
        return null;
    }

    private static synchronized Recipe findCraft(int[] have, int total) {
        for (Recipe r : ALL) {
            if (r.ingredients == null) continue;
            int need = 0;
            boolean same = true;
            for (int k = 0; k < r.ingredients.length; k++) {
                need += r.counts[k];
                if (have[r.ingredients[k] & 0xFF] != r.counts[k]) same = false;
            }
            if (same && need == total) return r;
        }
        return null;
    }
}
