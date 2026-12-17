package com.noxel3d.inventory;

import com.noxel3d.world.BlockType;

/**
 * 20 slots of stacked blocks and items. The first five are shown on the hotbar.
 * Tools carry a durability and never stack. Written by the GL thread when blocks break,
 * read by the UI thread.
 */
public final class InventoryModel {
    public static final int SLOTS = 20;
    public static final int HOTBAR = 5;
    public static final int MAX_STACK = 64;

    private final byte[] types = new byte[SLOTS];
    private final int[] counts = new int[SLOTS];
    /** Uses left for a tool in each slot. Zero for anything that is not a tool. */
    private final int[] wear = new int[SLOTS];
    private int version;
    private int selected;
    private final boolean creative;

    /** Creative: no collecting, no stack limits; slots hold palette picks that never run out. */
    public InventoryModel(boolean creative) {
        this.creative = creative;
    }

    public boolean isCreative() {
        return creative;
    }

    /** Creative: sets a palette block in a hotbar slot. */
    public synchronized void setPalette(int slot, byte type) {
        if (slot < 0 || slot >= HOTBAR) return;
        types[slot] = type;
        counts[slot] = 1;
        wear[slot] = 0;
        version++;
    }

    /** True if the block fits in a matching stack or an empty slot. */
    public synchronized boolean canAdd(byte type) {
        if (creative) return true;
        for (int i = 0; i < SLOTS; i++) {
            if (counts[i] == 0) return true;
            if (types[i] == type && counts[i] < MAX_STACK && wear[i] == 0) return true;
        }
        return false;
    }

    public synchronized boolean add(byte type) {
        if (creative) return true;
        if (BlockType.durability(type) == 0) {
            for (int i = 0; i < SLOTS; i++) {
                if (counts[i] > 0 && types[i] == type && counts[i] < MAX_STACK && wear[i] == 0) {
                    counts[i]++;
                    version++;
                    return true;
                }
            }
        }
        for (int i = 0; i < SLOTS; i++) {
            if (counts[i] == 0) {
                types[i] = type;
                counts[i] = 1;
                wear[i] = BlockType.durability(type);
                version++;
                return true;
            }
        }
        return false;
    }

    public synchronized byte typeAt(int i) {
        return types[i];
    }

    public synchronized int countAt(int i) {
        return counts[i];
    }

    /** Uses left for the tool in a slot, or 0 if it is not a tool. */
    public synchronized int wearAt(int i) {
        return wear[i];
    }

    public synchronized int version() {
        return version;
    }

    /** Removes one block from the selected slot and returns its type, or -1 if empty. */
    public synchronized int consumeSelected() {
        int i = selected;
        if (counts[i] == 0) return -1;
        if (creative) return types[i];
        byte t = types[i];
        counts[i]--;
        version++;
        return t;
    }

    /** One use of the selected tool. A tool that runs out is removed. */
    public synchronized void wearSelected() {
        if (creative) return;
        int i = selected;
        if (counts[i] == 0 || wear[i] == 0) return;
        wear[i]--;
        if (wear[i] == 0) {
            types[i] = 0;
            counts[i] = 0;
        }
        version++;
    }

    public synchronized byte[] typesCopy() {
        return types.clone();
    }

    public synchronized int[] countsCopy() {
        return counts.clone();
    }

    /** The uses left for each slot's tool, for saving. */
    public synchronized int[] wearCopy() {
        return wear.clone();
    }

    /** Puts back saved durability. Call after restore(). */
    public synchronized void restoreWear(int[] saved) {
        if (saved == null) return;
        for (int i = 0; i < Math.min(SLOTS, saved.length); i++) {
            int max = BlockType.durability(types[i]);
            if (counts[i] > 0 && max > 0) wear[i] = Math.max(0, Math.min(max, saved[i]));
            if (wear[i] == 0 && max > 0) {
                types[i] = 0;
                counts[i] = 0;
            }
        }
        version++;
    }

    /** Survival only: puts back a saved stash. Tools come back with full durability. */
    public synchronized void restore(byte[] savedTypes, int[] savedCounts) {
        if (savedTypes == null || savedCounts == null) return;
        java.util.Arrays.fill(types, (byte) 0);
        java.util.Arrays.fill(counts, 0);
        java.util.Arrays.fill(wear, 0);
        int n = Math.min(SLOTS, Math.min(savedTypes.length, savedCounts.length));
        for (int i = 0; i < n; i++) {
            int count = Math.max(0, Math.min(MAX_STACK, savedCounts[i]));
            if (count == 0) continue;
            byte type = savedTypes[i];
            types[i] = type;
            counts[i] = BlockType.durability(type) > 0 ? 1 : count;
            wear[i] = BlockType.durability(type);
        }
        version++;
    }

    /** Writes one slot directly. Used for picking up and placing stacks. */
    public synchronized void setSlot(int i, byte type, int count) {
        if (i < 0 || i >= SLOTS) return;
        int safeCount = Math.max(0, Math.min(MAX_STACK, count));
        if (safeCount == 0) {
            types[i] = 0;
            counts[i] = 0;
            wear[i] = 0;
        } else {
            if (types[i] != type || counts[i] == 0) wear[i] = BlockType.durability(type);
            types[i] = type;
            counts[i] = BlockType.durability(type) > 0 ? 1 : safeCount;
        }
        version++;
    }

    /** Empties every slot. Used when the player dies. */
    public synchronized void clearAll() {
        for (int i = 0; i < SLOTS; i++) {
            types[i] = 0;
            counts[i] = 0;
            wear[i] = 0;
        }
        version++;
    }

    public synchronized int selected() {
        return selected;
    }

    public synchronized void setSelected(int i) {
        selected = Math.max(0, Math.min(HOTBAR - 1, i));
    }

    /** Block type in the selected hotbar slot, or -1 if it is empty. */
    public synchronized int selectedType() {
        return counts[selected] > 0 ? types[selected] : -1;
    }
}
