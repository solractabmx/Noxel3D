package com.noxel3d.data;

import android.content.Context;
import android.content.SharedPreferences;

import com.noxel3d.world.TimeMode;
import com.noxel3d.world.WorldMode;

import java.util.ArrayList;
import java.util.List;

/** Saves each world as "name<TAB>mode<TAB>time". Older entries use defaults for missing fields. */
public final class WorldStore {

    private static final String PREFS = "noxel3d_worlds";
    private static final String KEY = "worlds";
    private static final String LINE = "\n";
    private static final String FIELD = "\t";

    private final SharedPreferences prefs;

    public WorldStore(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static String clean(String name) {
        return name.replace("\n", " ").replace("\t", " ").trim();
    }

    public List<String> list() {
        List<String> names = new ArrayList<>();
        for (String entry : entries()) {
            names.add(entry.split(FIELD, -1)[0]);
        }
        return names;
    }

    public WorldMode modeOf(String name) {
        String[] parts = find(name);
        if (parts == null || parts.length < 2) return WorldMode.FLAT;
        return WorldMode.fromKey(parts[1]);
    }

    public TimeMode timeOf(String name) {
        String[] parts = find(name);
        if (parts == null || parts.length < 3) return TimeMode.CYCLE;
        return TimeMode.fromKey(parts[2]);
    }

    /** Returns false if the name is empty or already used. */
    public boolean add(String name, WorldMode mode) {
        String clean = clean(name);
        if (clean.isEmpty() || list().contains(clean)) return false;
        List<String> all = entries();
        all.add(clean + FIELD + mode.key() + FIELD + TimeMode.CYCLE.key() + FIELD + "survival");
        write(all);
        return true;
    }

    public void setTime(String name, TimeMode time) {
        List<String> all = entries();
        for (int i = 0; i < all.size(); i++) {
            String[] parts = all.get(i).split(FIELD, -1);
            if (parts[0].equals(name)) {
                String[] f = new String[4];
                f[0] = name;
                f[1] = parts.length > 1 ? parts[1] : WorldMode.FLAT.key();
                f[2] = time.key();
                f[3] = parts.length > 3 ? parts[3] : "survival";
                all.set(i, String.join(FIELD, f));
            }
        }
        write(all);
    }

    /** Returns false if the new name is empty or already used. */
    public boolean rename(String oldName, String newName) {
        String clean = clean(newName);
        if (clean.isEmpty() || list().contains(clean)) return false;
        List<String> all = entries();
        for (int i = 0; i < all.size(); i++) {
            String[] parts = all.get(i).split(FIELD, -1);
            if (parts[0].equals(oldName)) {
                parts[0] = clean;
                all.set(i, String.join(FIELD, parts));
            }
        }
        write(all);
        return true;
    }

    public void delete(String name) {
        List<String> all = entries();
        all.removeIf(e -> e.split(FIELD, -1)[0].equals(name));
        write(all);
    }

    /** The mode the world was last played in: true for Creative, false for Survival. */
    public boolean isCreative(String name) {
        String[] parts = find(name);
        return parts != null && parts.length > 3 && "creative".equals(parts[3]);
    }

    public void setCreative(String name, boolean creative) {
        List<String> all = entries();
        for (int i = 0; i < all.size(); i++) {
            String[] parts = all.get(i).split(FIELD, -1);
            if (parts[0].equals(name)) {
                String[] f = new String[4];
                f[0] = parts[0];
                f[1] = parts.length > 1 ? parts[1] : WorldMode.FLAT.key();
                f[2] = parts.length > 2 ? parts[2] : TimeMode.CYCLE.key();
                f[3] = creative ? "creative" : "survival";
                all.set(i, String.join(FIELD, f));
            }
        }
        write(all);
    }

    private String[] find(String name) {
        for (String entry : entries()) {
            String[] parts = entry.split(FIELD, -1);
            if (parts[0].equals(name)) return parts;
        }
        return null;
    }

    private void write(List<String> all) {
        prefs.edit().putString(KEY, String.join(LINE, all)).apply();
    }

    private List<String> entries() {
        List<String> out = new ArrayList<>();
        String raw = prefs.getString(KEY, "");
        if (!raw.isEmpty()) {
            for (String s : raw.split(LINE)) {
                if (!s.isEmpty()) out.add(s);
            }
        }
        return out;
    }
}
