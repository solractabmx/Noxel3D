package com.noxel3d.mod;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Log;

import com.noxel3d.crafting.Recipe;
import com.noxel3d.crafting.Recipes;
import com.noxel3d.mod.lang.ScriptError;
import com.noxel3d.mod.lang.ScriptRunner;
import com.noxel3d.world.BlockType;
import com.noxel3d.world.World;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Loads mods from the app's mods folder. A mod is a .noxelmod file (a zip) holding
 * main.noxel, any other .noxel files it uses, and optional PNG images. main.noxel's
 * final value is a list of entries; nested lists are allowed one level deep.
 */
public final class ModLoader {

    public static final String EXTENSION = ".noxelmod";
    private static final String ENTRY = "main.noxel";
    private static final int TEXTURE_SIZE = 16;
    // Protect the app from oversized or highly-compressed mod archives.
    private static final int MAX_ARCHIVE_ENTRIES = 128;
    private static final int MAX_ENTRY_BYTES = 1024 * 1024;
    private static final int MAX_ARCHIVE_BYTES = 8 * 1024 * 1024;
    private static final List<String> KINDS = Arrays.asList(
            "block", "item", "recipe", "texture", "drop", "hardness", "passable", "scatter", "ore");
    private static final List<String> report = new ArrayList<>();

    private ModLoader() {}

    /** The folder mods are installed into. Created if missing. */
    public static File modsDir(Context context) {
        File dir = new File(context.getFilesDir(), "mods");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    /** One line per mod from the last load: loaded, or the error. */
    public static synchronized List<String> report() {
        return new ArrayList<>(report);
    }

    /** Forgets all mods, then loads every .noxelmod in the mods folder. */
    public static synchronized void loadAll(Context context) {
        ModRegistry.reset();
        Recipes.resetMods();
        report.clear();
        File[] files = modsDir(context).listFiles();
        if (files == null) return;
        Arrays.sort(files);
        for (File f : files) {
            String name = f.getName();
            if (!name.endsWith(EXTENSION)) continue;
            try {
                loadOne(modId(name), f);
                report.add("Loaded " + name);
            } catch (IOException e) {
                report.add(name + ": could not read the file");
            } catch (ScriptError e) {
                report.add(name + ": " + e.getMessage());
            } catch (RuntimeException e) {
                report.add(name + ": " + e);
            }
        }
    }

    private static String modId(String fileName) {
        String base = fileName.substring(0, fileName.length() - EXTENSION.length());
        return base.replaceAll("[^A-Za-z0-9_-]", "_");
    }

    private static void loadOne(String mod, File file) throws IOException, ScriptError {
        Map<String, String> sources = readSources(file);
        Map<String, byte[]> images = readImages(file);
        if (!sources.containsKey(ENTRY)) throw new ScriptError("the mod has no " + ENTRY);

        ScriptRunner runner = new ScriptRunner(sources, msg -> Log.i("noxelmod", mod + ": " + msg));
        Object result = runner.run(ENTRY);
        if (!(result instanceof List)) {
            throw new ScriptError(ENTRY + " must end with a list of entries");
        }
        List<Object> decls = flatten((List<?>) result);

        // Blocks and items first, so everything else can name them.
        for (Object d : decls) {
            Map<?, ?> m = record(d);
            String kind = kind(m);
            if (!KINDS.contains(kind)) throw new ScriptError("unknown entry kind '" + kind + "'");
            if (kind.equals("block")) ModRegistry.add(mod, text(m, "id"), rgb(m), false);
            else if (kind.equals("item")) ModRegistry.add(mod, text(m, "id"), rgb(m), true);
        }
        for (Object d : decls) {
            Map<?, ?> m = record(d);
            switch (kind(m)) {
                case "block":
                case "item":
                    break;
                case "recipe":
                    addRecipe(mod, m);
                    break;
                case "texture":
                    addTexture(mod, m, images);
                    break;
                case "drop":
                    addDrop(mod, m);
                    break;
                case "hardness":
                    addHardness(mod, m);
                    break;
                case "passable":
                    addPassable(mod, m);
                    break;
                default:
                    addRule(mod, m);
                    break;
            }
        }
        ModRegistry.markMod(mod);
    }

    private static void addRecipe(String mod, Map<?, ?> m) throws ScriptError {
        int input = any(mod, text(m, "input"));
        int output = any(mod, text(m, "output"));
        Recipes.register(new Recipe((byte) input, (byte) output, (int) number(m, "perInput")));
    }

    private static void addTexture(String mod, Map<?, ?> m, Map<String, byte[]> images) throws ScriptError {
        int id = own(mod, text(m, "name"));
        String file = text(m, "file");
        byte[] data = images.get(file);
        if (data == null) throw new ScriptError("there is no image '" + file + "' in this mod");
        ModRegistry.setTexture((byte) id, decodeImage(data, file));
    }

    private static void addDrop(String mod, Map<?, ?> m) throws ScriptError {
        int block = any(mod, text(m, "block"));
        int item = any(mod, text(m, "item"));
        int count = (int) number(m, "count");
        if (count < 1) throw new ScriptError("drop: the count must be 1 or more");
        ModRegistry.setDrop((byte) block, (byte) item, count);
    }

    private static void addHardness(String mod, Map<?, ?> m) throws ScriptError {
        int block = any(mod, text(m, "block"));
        double factor = number(m, "factor");
        if (factor <= 0) throw new ScriptError("hardness: the factor must be more than 0");
        ModRegistry.setHardness((byte) block, (float) factor);
    }

    private static void addPassable(String mod, Map<?, ?> m) throws ScriptError {
        int block = any(mod, text(m, "block"));
        ModRegistry.setPassable((byte) block, flag(m, "yes"));
    }

    /** scatter and ore: where a block may generate in the world. */
    private static void addRule(String mod, Map<?, ?> m) throws ScriptError {
        String kind = kind(m);
        int block = any(mod, text(m, "block"));
        if (!BlockType.isPlaceable((byte) block)) {
            throw new ScriptError(kind + ": '" + text(m, "block") + "' is not a block that can be placed");
        }
        int target = any(mod, text(m, "target"));
        int oneIn = (int) number(m, "oneIn");
        int minY = (int) number(m, "minY");
        int maxY = (int) number(m, "maxY");
        if (oneIn < 1) throw new ScriptError(kind + ": the chance must be 1 in 1 or more");
        if (minY < World.MIN_Y || maxY > World.MAX_Y || minY > maxY) {
            throw new ScriptError(kind + ": heights must go from " + World.MIN_Y + " to " + World.MAX_Y);
        }
        ModRegistry.addRule(new ModRegistry.Rule(kind, (byte) block, (byte) target, oneIn, minY, maxY));
    }

    /** A block or item made by this mod. */
    private static int own(String mod, String name) throws ScriptError {
        int id = ModRegistry.resolve(mod, name);
        if (id < ModRegistry.BLOCK_ID_BASE) {
            throw new ScriptError("'" + name + "' is not a block or item made by this mod");
        }
        return id;
    }

    /** Any block or item name: from this mod, another mod, or built in. */
    private static int any(String mod, String name) throws ScriptError {
        int id = ModRegistry.resolve(mod, name);
        if (id < 0) throw new ScriptError("unknown block or item '" + name + "'");
        return id;
    }

    /** Decodes a PNG and scales it to a 16x16 texture (ARGB, nearest-neighbour). */
    private static int[] decodeImage(byte[] data, String file) throws ScriptError {
        Bitmap bitmap = BitmapFactory.decodeByteArray(data, 0, data.length);
        if (bitmap == null) throw new ScriptError("'" + file + "' is not a PNG image");
        Bitmap scaled = Bitmap.createScaledBitmap(bitmap, TEXTURE_SIZE, TEXTURE_SIZE, false);
        int[] pixels = new int[TEXTURE_SIZE * TEXTURE_SIZE];
        scaled.getPixels(pixels, 0, TEXTURE_SIZE, 0, 0, TEXTURE_SIZE, TEXTURE_SIZE);
        bitmap.recycle();
        if (scaled != bitmap) scaled.recycle();
        return pixels;
    }

    /** One level of nesting: a list inside the list counts as its items. */
    private static List<Object> flatten(List<?> items) {
        List<Object> out = new ArrayList<>();
        for (Object x : items) {
            if (x instanceof List) out.addAll((List<?>) x);
            else out.add(x);
        }
        return out;
    }

    private static Map<?, ?> record(Object d) throws ScriptError {
        if (d instanceof Map) return (Map<?, ?>) d;
        throw new ScriptError("every entry must be made with a builtin such as block(), item() or recipe()");
    }

    private static String kind(Map<?, ?> m) throws ScriptError {
        return text(m, "kind");
    }

    private static String text(Map<?, ?> m, String key) throws ScriptError {
        Object v = m.get(key);
        if (v instanceof String) return (String) v;
        throw new ScriptError("'" + key + "' must be text");
    }

    private static double number(Map<?, ?> m, String key) throws ScriptError {
        Object v = m.get(key);
        if (v instanceof Double) return (Double) v;
        throw new ScriptError("'" + key + "' must be a number");
    }

    private static boolean flag(Map<?, ?> m, String key) throws ScriptError {
        Object v = m.get(key);
        if (v instanceof Boolean) return (Boolean) v;
        throw new ScriptError("'" + key + "' must be true or false");
    }

    private static int rgb(Map<?, ?> m) throws ScriptError {
        return Integer.parseInt(text(m, "color").substring(1), 16);
    }

    /** Every .noxel file in the zip, keyed by file name without folders. */
    private static Map<String, String> readSources(File file) throws IOException {
        Map<String, String> out = new HashMap<>();
        int entries = 0;
        int totalBytes = 0;
        try (ZipInputStream zin = new ZipInputStream(new FileInputStream(file))) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                if (++entries > MAX_ARCHIVE_ENTRIES) throw new IOException("mod archive has too many entries");
                String name = e.getName();
                if (!e.isDirectory()) {
                    byte[] data = readBounded(zin, MAX_ENTRY_BYTES);
                    totalBytes += data.length;
                    if (totalBytes > MAX_ARCHIVE_BYTES) throw new IOException("mod archive is too large when unpacked");
                    if (name.endsWith(".noxel")) {
                        String bare = name.substring(name.lastIndexOf('/') + 1);
                        out.put(bare, new String(data, StandardCharsets.UTF_8));
                    }
                }
                zin.closeEntry();
            }
        }
        return out;
    }

    /** Every non-script file in the zip (images), keyed by file name without folders. */
    private static Map<String, byte[]> readImages(File file) throws IOException {
        Map<String, byte[]> out = new HashMap<>();
        int entries = 0;
        int totalBytes = 0;
        try (ZipInputStream zin = new ZipInputStream(new FileInputStream(file))) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                if (++entries > MAX_ARCHIVE_ENTRIES) throw new IOException("mod archive has too many entries");
                String name = e.getName();
                if (!e.isDirectory()) {
                    byte[] data = readBounded(zin, MAX_ENTRY_BYTES);
                    totalBytes += data.length;
                    if (totalBytes > MAX_ARCHIVE_BYTES) throw new IOException("mod archive is too large when unpacked");
                    if (!name.endsWith(".noxel")) {
                        String bare = name.substring(name.lastIndexOf('/') + 1);
                        out.put(bare, data);
                    }
                }
                zin.closeEntry();
            }
        }
        return out;
    }

    private static byte[] readBounded(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) != -1) {
            if (bytes.size() + n > maxBytes) throw new IOException("mod archive entry exceeds the size limit");
            bytes.write(buf, 0, n);
        }
        return bytes.toByteArray();
    }
}
