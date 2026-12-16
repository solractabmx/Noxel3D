package com.noxel3d.crafting;

/**
 * A recipe. A transform turns one input into output, for each unit of input. A craft takes a
 * set of ingredients from the grid, all of them and nothing else, and makes output.
 */
public final class Recipe {

    /** For a transform: the input. For a craft: air. */
    public final byte input;
    public final byte output;
    public final int outputPerInput;
    /** Craft only: the ingredient ids and how many of each. Null for a transform. */
    public final byte[] ingredients;
    public final int[] counts;

    public Recipe(byte input, byte output, int outputPerInput) {
        this(input, output, outputPerInput, null, null);
    }

    public Recipe(byte output, int amount, byte[] ingredients, int[] counts) {
        this((byte) 0, output, amount, ingredients, counts);
    }

    private Recipe(byte input, byte output, int outputPerInput, byte[] ingredients, int[] counts) {
        this.input = input;
        this.output = output;
        this.outputPerInput = outputPerInput;
        this.ingredients = ingredients;
        this.counts = counts;
    }
}
