package com.noxel3d.world;

import com.noxel3d.inventory.InventoryModel;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Items on the ground. They fall, settle on a block, bob, and go into the inventory
 * when the player walks close after a short delay. Items of the same type dropped near
 * each other merge into one stack, so a pile is one item to update and draw.
 */
public final class DroppedItems {

    private static final float GRAVITY = 14f;
    /** Half the drawn size of an item cube. */
    private static final float RENDER_HALF = 0.14f;
    /** Height of an item's centre above the top of the block it rests on (clears the bob). */
    private static final float GROUND_OFFSET = 0.24f;
    private static final float PICKUP_DELAY = 0.8f;
    private static final float PICKUP_RADIUS = 1.4f;
    private static final float PICKUP_HEIGHT = 1.5f;
    private static final float BOB = 0.04f;
    private static final float MERGE_RADIUS = 1.2f;
    private static final int MAX_ITEMS = 96;
    private static final int MAX_STACK = 64;

    public static final class Item {
        public final byte type;
        public int count;
        public float x, y, z;
        float vx, vy, vz;
        float age;
        boolean grounded;
        float baseY;

        Item(byte type, int count) {
            this.type = type;
            this.count = count;
        }
    }

    private final List<Item> items = new ArrayList<>();

    /** A copy of every dropped item, for saving: {type, count, x, y, z}. */
    public synchronized List<float[]> snapshot() {
        List<float[]> out = new ArrayList<>();
        for (Item it : items) out.add(new float[]{it.type, it.count, it.x, it.y, it.z});
        return out;
    }

    public List<Item> items() {
        return items;
    }

    public synchronized void spawn(byte type, int count, float x, float y, float z) {
        spawn(type, count, x, y, z, 0f, 2f, 0f);
    }

    public synchronized void spawn(byte type, int count, float x, float y, float z, float vx, float vy, float vz) {
        // Merge into a nearby item of the same type, so piles stay one item.
        for (Item it : items) {
            if (it.type != type || it.count + count > MAX_STACK) continue;
            float dx = it.x - x;
            float dz = it.z - z;
            float dy = it.y - y;
            if (dx * dx + dz * dz <= MERGE_RADIUS * MERGE_RADIUS && Math.abs(dy) <= MERGE_RADIUS) {
                it.count += count;
                return;
            }
        }

        if (items.size() >= MAX_ITEMS) items.remove(0);
        Item it = new Item(type, count);
        it.x = x;
        it.y = y;
        it.z = z;
        it.vx = vx;
        it.vy = vy;
        it.vz = vz;
        items.add(it);
    }

    public synchronized void update(World world, float dt) {
        Iterator<Item> iter = items.iterator();
        while (iter.hasNext()) {
            Item it = iter.next();
            it.age += dt;
            if (it.y < -20f) {
                iter.remove();
                continue;
            }

            if (it.grounded) {
                // Falls again if the block it rests on is broken.
                int support = (int) Math.floor(it.baseY - GROUND_OFFSET - 0.01f);
                int sx = (int) Math.floor(it.x);
                int sz = (int) Math.floor(it.z);
                if (!world.isLoaded(sx, sz)) continue;
                if (solid(world.getLoaded(sx, support, sz))) {
                    it.y = it.baseY + (float) Math.sin(it.age * 3.0) * BOB;
                    continue;
                }
                it.grounded = false;
                it.vx = 0f;
                it.vy = 0f;
                it.vz = 0f;
            }

            int wx = (int) Math.floor(it.x), wy = (int) Math.floor(it.y), wz = (int) Math.floor(it.z);
            // Do not force chunk generation from the per-frame dropped-item simulation.
            // Keep items stationary until their chunk is streamed back in.
            if (!world.isLoaded(wx, wz)) continue;
            if (BlockType.isFluid(world.getLoaded(wx, wy, wz))) {
                it.grounded = false;
                if (BlockType.density(it.type) < 1f) {
                    // Floats: a spring pulls it gently up to just below the surface.
                    float target = surfaceAbove(world, wx, wy, wz) - com.noxel3d.content.WaterSettings.floatDepth();
                    it.vy += (target - it.y) * com.noxel3d.content.WaterSettings.buoyancy() * dt;
                } else {
                    // Sinks, slowly, up to a limit, until it reaches the bed.
                    it.vy = Math.max(it.vy - GRAVITY * 0.15f * dt, -com.noxel3d.content.WaterSettings.sinkSpeed());
                }
                it.vy *= Math.max(0f, 1f - com.noxel3d.content.WaterSettings.waterDrag() * dt);
            } else {
                it.vy -= GRAVITY * dt;
            }
            it.x += it.vx * dt;
            it.y += it.vy * dt;
            it.z += it.vz * dt;
            float damp = Math.max(0f, 1f - 3f * dt);
            it.vx *= damp;
            it.vz *= damp;

            int bx = (int) Math.floor(it.x);
            int by = (int) Math.floor(it.y - GROUND_OFFSET - 0.01f);
            int bz = (int) Math.floor(it.z);
            if (it.vy <= 0f && world.isLoaded(bx, bz) && solid(world.getLoaded(bx, by, bz))) {
                it.grounded = true;
                it.baseY = by + 1 + GROUND_OFFSET;
                it.y = it.baseY;
                it.vx = 0f;
                it.vy = 0f;
                it.vz = 0f;
            }
        }
    }

    /** Puts items into the inventory when the player is close, after the pickup delay. */
    public void pickup(float px, float py, float pz, InventoryModel inv) {
        Iterator<Item> iter = items.iterator();
        while (iter.hasNext()) {
            Item it = iter.next();
            if (it.age < PICKUP_DELAY) continue;
            float dx = it.x - px;
            float dz = it.z - pz;
            float dy = it.y - py;
            if (dx * dx + dz * dz > PICKUP_RADIUS * PICKUP_RADIUS || Math.abs(dy) > PICKUP_HEIGHT) continue;

            int added = 0;
            for (int k = 0; k < it.count; k++) {
                if (inv.add(it.type)) added++;
                else break;
            }
            it.count -= added;
            if (it.count <= 0) iter.remove();
        }
    }

    /** True if an item lies in the block cell (x, y, z). Blocks are not placed there. */
    public boolean occupies(int x, int y, int z) {
        for (Item it : items) {
            if (it.x + RENDER_HALF > x && it.x - RENDER_HALF < x + 1
                    && it.y + RENDER_HALF > y && it.y - RENDER_HALF < y + 1
                    && it.z + RENDER_HALF > z && it.z - RENDER_HALF < z + 1) {
                return true;
            }
        }
        return false;
    }

    /** The height of the water surface above a water cell, following the column up. */
    private static float surfaceAbove(World w, int x, int y, int z) {
        int top = y;
        while (top + 1 <= World.MAX_Y && BlockType.isFluid(w.getLoaded(x, top + 1, z))) top++;
        return top + BlockType.fluidHeight(w.getLoaded(x, top, z));
    }

    private static boolean solid(byte t) {
        return BlockType.isSolid(t);
    }
}
