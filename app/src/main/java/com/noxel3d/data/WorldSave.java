package com.noxel3d.data;

import android.content.Context;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.HashMap;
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
        public java.util.List<float[]> drops = new java.util.ArrayList<>();
    }

    private static final int VERSION = 2;
    private final File file;

    public WorldSave(Context context, String worldName) {
        file = fileFor(context, worldName);
    }

    private static File fileFor(Context context, String worldName) {
        File dir = new File(context.getFilesDir(), "worlds");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return new File(dir, worldName.replaceAll("[^A-Za-z0-9_-]", "_") + ".dat");
    }

    /** Moves a world's saved blocks to its new name. */
    public static void rename(Context context, String oldName, String newName) {
        File from = fileFor(context, oldName);
        if (from.exists()) {
            //noinspection ResultOfMethodCallIgnored
            from.renameTo(fileFor(context, newName));
        }
    }

    /** Deletes a world's saved blocks. */
    public static void delete(Context context, String name) {
        //noinspection ResultOfMethodCallIgnored
        fileFor(context, name).delete();
    }

    public void save(Map<Long, Byte> edits, byte[] types, int[] counts, int[] wear,
                     java.util.List<float[]> drops) throws IOException {
        File tmp = new File(file.getPath() + ".tmp");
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
        if (file.exists()) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(file);
    }

    /** Returns the saved data, or null if there is none or it can't be read. */
    public Data load() {
        if (!file.exists()) return null;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(file)))) {
            int version = in.readInt();
            if (version != 1 && version != 2) return null;
            Data d = new Data();
            int n = in.readInt();
            for (int i = 0; i < n; i++) {
                long key = in.readLong();
                d.edits.put(key, in.readByte());
            }
            d.types = new byte[in.readInt()];
            for (int i = 0; i < d.types.length; i++) d.types[i] = in.readByte();
            d.counts = new int[in.readInt()];
            for (int i = 0; i < d.counts.length; i++) d.counts[i] = in.readInt();
            if (version >= 2) {
                d.wear = new int[in.readInt()];
                for (int i = 0; i < d.wear.length; i++) d.wear[i] = in.readInt();
                int drops = in.readInt();
                for (int i = 0; i < drops; i++) {
                    d.drops.add(new float[]{in.readByte(), in.readInt(), in.readFloat(), in.readFloat(), in.readFloat()});
                }
            }
            return d;
        } catch (IOException e) {
            return null;
        }
    }
}
