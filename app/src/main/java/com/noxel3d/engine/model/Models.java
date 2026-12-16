package com.noxel3d.engine.model;

import android.content.Context;
import android.util.Log;

import com.noxel3d.content.BlockDef;
import com.noxel3d.content.Content;
import com.noxel3d.world.BlockType;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Registry of named models. Models come from the data file in assets/models (see
 * {@link ModelFile}); code can also register one with {@link #define}. A model is built the
 * first time it is asked for, then kept. Internal to the engine: mods cannot reach it.
 */
public final class Models {

    private static final String TAG = "Models";
    private static final String ASSET = "models/items.model";

    private static final Map<String, Consumer<Mesh>> DEFINITIONS = new HashMap<>();
    private static final Map<String, float[]> SCALES = new HashMap<>();
    private static final Map<String, Mesh> BUILT = new HashMap<>();
    private static boolean loaded;

    private Models() {}

    /** Loads the model file from the app's assets. Safe to call more than once. */
    public static synchronized void load(Context context) {
        if (loaded) return;
        loaded = true;
        try (InputStream in = context.getAssets().open(ASSET)) {
            String text = read(in);
            for (ModelFile.Def d : ModelFile.parse(text)) {
                List<ModelFile.Part> parts = d.parts;
                define(d.name, mesh -> buildParts(mesh, parts), d.held, d.drop);
            }
        } catch (IOException | IllegalArgumentException e) {
            // A bad model file must not stop the game: the items fall back to sprites.
            Log.w(TAG, "Could not load " + ASSET + ": " + e.getMessage());
        }
    }

    /** Registers a model under a name, with its size multipliers for the hand and the ground. */
    public static synchronized void define(String name, Consumer<Mesh> builder, float held, float drop) {
        DEFINITIONS.put(name, builder);
        SCALES.put(name, new float[]{held, drop});
        BUILT.remove(name);
    }

    public static synchronized void define(String name, Consumer<Mesh> builder) {
        define(name, builder, 1f, 1f);
    }

    /** The built model for a name, or null if there is none. */
    public static synchronized Mesh get(String name) {
        Mesh built = BUILT.get(name);
        if (built != null) return built;
        Consumer<Mesh> builder = DEFINITIONS.get(name);
        if (builder == null) return null;
        Mesh mesh = new Mesh();
        builder.accept(mesh);
        BUILT.put(name, mesh);
        return mesh;
    }

    public static synchronized boolean has(String name) {
        return DEFINITIONS.containsKey(name);
    }

    public static synchronized float heldScale(String name) {
        float[] s = SCALES.get(name);
        return s == null ? 1f : s[0];
    }

    public static synchronized float dropScale(String name) {
        float[] s = SCALES.get(name);
        return s == null ? 1f : s[1];
    }

    private static void buildParts(Mesh mesh, List<ModelFile.Part> parts) {
        for (ModelFile.Part p : parts) {
            Mesh part = new Mesh();
            if (p.shape.equals("box")) {
                Primitives.box(part, p.size[0], p.size[1], p.size[2], tilesOf(p.tile));
            } else {
                Primitives.sphere(part, p.radius, p.lat, p.lon, tilesOf(p.tile)[0]);
            }
            // Rotate X first, then Y, then Z, then move to the part's place.
            Transform t = new Transform()
                    .translate(p.at[0], p.at[1], p.at[2])
                    .rotateZ(p.rot[2])
                    .rotateY(p.rot[1])
                    .rotateX(p.rot[0])
                    .scale3(p.scale[0], p.scale[1], p.scale[2]);
            mesh.append(part, t);
        }
    }

    /** The six face tiles of a named block. Unknown names fall back to dirt. */
    private static int[] tilesOf(String blockName) {
        BlockDef d = Content.resolve(Content.BUILTIN_NAMESPACE, blockName);
        if (d == null) return BlockDef.same(BlockType.TILE_DIRT);
        return d.tiles.clone();
    }

    private static String read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }
}
