package com.noxel3d.content;

import com.noxel3d.world.World;

/**
 * Code that runs when a block is placed or broken. Blocks name a behaviour in their
 * definition, so new behaviours are added here and registered in {@link Behaviours},
 * without changing the game loop.
 */
public interface BlockBehavior {

    /** Does nothing. Used when a block has no behaviour. */
    BlockBehavior NONE = new BlockBehavior() { };

    default void onPlace(World world, int x, int y, int z) { }

    default void onBreak(World world, int x, int y, int z) { }

    /** Called when the player taps this block while holding nothing to place. */
    default void onInteract(World world, int x, int y, int z) { }
}
