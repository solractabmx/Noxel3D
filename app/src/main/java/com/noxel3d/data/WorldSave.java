package com.noxel3d.data;

import android.content.Context;
import android.system.Os;

import com.noxel3d.inventory.InventoryModel;
import com.noxel3d.world.World;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Saves one world's block edits and survival inventory in the app's private storage. */
public final class WorldSave {

    public static final class Data {
        public final Map<Long, Byte> edits = new HashMap<>();
        public byte[] types;
        public int[] counts;
        /** Uses left for tools in each slot; null in older saves. */
        public int[] wear;
        /** Dropped items: {type, count, x, y, z}. Empty in older saves. */
        public List<float[]> drops = new java.util.ArrayList<>();
    }

    private static final int VERSION = 2;
    private static final int MAX_FILE_BYTES = 64 * 1024 * 1024;
    private static final int MAX_EDITS = 1_000_000;
    private static final int MAX_DROPS = 96;
    private static final float MAX_WORLD_COORDINATE = 10_000_000f;
    private final File file;

    public WorldSave(Context context, String worldName) {
        file = fileFor(context, worldName);
    }

    private static File fileFor(Context context, String worldName) {
        File dir = new File(context.getFilesDir(), "worlds");
        if (!dir.exists() && !dir.mkdirs() && !dir.isDirectory()) {
            throw new IllegalStateException("Cannot create world save directory");
        }
        return new File(dir, worldName.replaceAll("[^A-Za-z0-9_-]", "_") + ".dat");
    }

    /** Moves a world's saved blocks to its new name. */
    public static void rename(Context context, String oldName, String newName) {
        File from = fileFor(context, oldName);
        File to = fileFor(context, newName);
        if (from.exists() && !from.equals(to)) {
            //noinspection ResultOfMethodCallIgnored
            from.renameTo(to);
        }
    }

    /** Deletes a world's saved blocks. */
    public static void delete(Context context, String name) {
        //noinspection ResultOfMethodCallIgnored
        fileFor(context, name).delete();
    }

    /**
     * Serializes writes for this world and atomically replaces the previous save.
     * A failed write leaves the previous file untouched.
     */
    public synchronized void save(Map<Long, Byte> edits, byte[] types, int[] counts, int[] wear,
                                  List<float[]> drops) throws IOException {
        validateForWrite(edits, types, counts, wear, drops);
        File tmp = new File(file.getPath() + ".tmp");
        try {
            try (FileOutputStream fos = new FileOutputStream(tmp);
                 DataOutputStream out = new DataOutputStream(new BufferedOutputStream(fos))) {
                out.writeInt(VERSION);
                out.writeInt(edits.size());
                for (Map.Entry<Long, Byte> e : edits.entrySet()) {
                    out.writeLong(e.getKey());
                    out.writeByte(e.getValue());
                }
                out.writeInt(types.length);
                for (byte t : types) out.writeByte(t);
                out.writeInt(counts.length);
                for (int c : counts) out.writeInt(c);
                out.writeInt(wear.length);
                for (int w : wear) out.writeInt(w);
                out.writeInt(drops.size());
                for (float[] d : drops) {
                    out.writeByte((int) d[0]);
                    out.writeInt((int) d[1]);
                    out.writeFloat(d[2]);
                    out.writeFloat(d[3]);
                    out.writeFloat(d[4]);
                }
                out.flush();
                fos.getFD().sync();
            }
            if (tmp.length() > MAX_FILE_BYTES) {
                throw new IOException("World save exceeds the maximum allowed size");
            }
            // Same-directory rename is atomic on the Android/Linux filesystems we support.
            Os.rename(tmp.getAbsolutePath(), file.getAbsolutePath());
        } catch (Exception e) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            if (e instanceof IOException) throw (IOException) e;
            throw new IOException("Could not atomically replace world save", e);
        }
    }

    private static void validateForWrite(Map<Long, Byte> edits, byte[] types, int[] counts,
                                         int[] wear, List<float[]> drops) throws IOException {
        if (edits == null || edits.size() > MAX_EDITS) throw new IOException("Invalid block edit count");
        for (Long key : edits.keySet()) {
            if (key == null || World.keyY(key) < World.MIN_Y || World.keyY(key) > World.MAX_Y) {
                throw new IOException("Invalid block edit coordinate");
            }
        }
        if (types == null || counts == null || wear == null
                || types.length != InventoryModel.SLOTS
                || counts.length != InventoryModel.SLOTS
                || wear.length != InventoryModel.SLOTS) {
            throw new IOException("Invalid inventory data");
        }
        for (int i = 0; i < counts.length; i++) {
            if (counts[i] < 0 || counts[i] > InventoryModel.MAX_STACK || wear[i] < 0 || wear[i] > 100_000) {
                throw new IOException("Invalid inventory slot " + i);
            }
        }
        if (drops == null || drops.size() > MAX_DROPS) throw new IOException("Invalid dropped item count");
        for (float[] d : drops) {
            if (d == null || d.length < 5 || !Float.isFinite(d[0]) || !Float.isFinite(d[1])
                    || !Float.isFinite(d[2]) || !Float.isFinite(d[3]) || !Float.isFinite(d[4])
                    || d[1] < 1 || d[1] > 64
                    || Math.abs(d[2]) > MAX_WORLD_COORDINATE
                    || Math.abs(d[3]) > MAX_WORLD_COORDINATE
                    || Math.abs(d[4]) > MAX_WORLD_COORDINATE) {
                throw new IOException("Invalid dropped item data");
            }
        }
    }

    /** Returns the saved data, or null if there is none or it can't be read safely. */
    public synchronized Data load() {
        if (!file.isFile() || file.length() < 8 || file.length() > MAX_FILE_BYTES) return null;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(file)))) {
            int version = in.readInt();
            if (version != 1 && version != VERSION) return null;
            Data d = new Data();
            int n = in.readInt();
            if (n < 0 || n > MAX_EDITS) return null;
            for (int i = 0; i < n; i++) {
                long key = in.readLong();
                int y = World.keyY(key);
                if (y < World.MIN_Y || y > World.MAX_Y) return null;
                d.edits.put(key, in.readByte());
            }
            int typeLength = in.readInt();
            if (typeLength != InventoryModel.SLOTS) return null;
            d.types = new byte[typeLength];
            for (int i = 0; i < d.types.length; i++) d.types[i] = in.readByte();

            int countLength = in.readInt();
            if (countLength != InventoryModel.SLOTS) return null;
            d.counts = new int[countLength];
            for (int i = 0; i < d.counts.length; i++) {
                d.counts[i] = in.readInt();
                if (d.counts[i] < 0 || d.counts[i] > InventoryModel.MAX_STACK) return null;
            }
            if (version >= 2) {
                int wearLength = in.readInt();
                if (wearLength != InventoryModel.SLOTS) return null;
                d.wear = new int[wearLength];
                for (int i = 0; i < d.wear.length; i++) {
                    d.wear[i] = in.readInt();
                    if (d.wear[i] < 0 || d.wear[i] > 100_000) return null;
                }
                int dropCount = in.readInt();
                if (dropCount < 0 || dropCount > MAX_DROPS) return null;
                for (int i = 0; i < dropCount; i++) {
                    float type = in.readByte();
                    int count = in.readInt();
                    float x = in.readFloat();
                    float y = in.readFloat();
                    float z = in.readFloat();
                    if (count < 1 || count > 64 || !Float.isFinite(x) || !Float.isFinite(y)
                            || !Float.isFinite(z) || Math.abs(x) > MAX_WORLD_COORDINATE
                            || Math.abs(y) > MAX_WORLD_COORDINATE
                            || Math.abs(z) > MAX_WORLD_COORDINATE) return null;
                    d.drops.add(new float[]{type, count, x, y, z});
                }
            }
            if (in.read() != -1) return null;
            return d;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
