package com.noxel3d.mod;

/**
 * Switch for the modding system. While this is false the game does not load mods, the
 * Settings mod controls are hidden, and only the built-in blocks and items are used.
 * The mod code stays in the project; set this to true to bring modding back.
 */
public final class ModFeature {

    public static final boolean ENABLED = false;

    private ModFeature() {}
}
