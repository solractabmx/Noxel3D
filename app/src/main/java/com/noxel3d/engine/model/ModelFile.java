package com.noxel3d.engine.model;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads model definitions written in the .model text format (see assets/models/items.model).
 * Blank lines, comments after '#', and "end" lines are ignored. An error names its line.
 */
public final class ModelFile {

    /** One shape inside a model. */
    public static final class Part {
        public final String shape;
        public final float[] size;
        public final float radius;
        public final int lat;
        public final int lon;
        public final float[] at;
        public final float[] rot;
        public final String tile;
        /** Stretch along x, y and z before turning and moving. */
        public final float[] scale;

        Part(String shape, float[] size, float radius, int lat, int lon, float[] at, float[] rot, String tile, float[] scale) {
            this.scale = scale;
            this.shape = shape;
            this.size = size;
            this.radius = radius;
            this.lat = lat;
            this.lon = lon;
            this.at = at;
            this.rot = rot;
            this.tile = tile;
        }
    }

    /** One model: its size multipliers and its parts. */
    public static final class Def {
        public final String name;
        public float held = 1f;
        public float drop = 1f;
        public final List<Part> parts = new ArrayList<>();

        Def(String name) {
            this.name = name;
        }
    }

    private ModelFile() {}

    public static List<Def> parse(String text) {
        List<Def> out = new ArrayList<>();
        Def cur = null;
        String[] lines = text.split("\n");
        for (int i = 0; i < lines.length; i++) {
            int lineNo = i + 1;
            String line = lines[i];
            int hash = line.indexOf('#');
            if (hash >= 0) line = line.substring(0, hash);
            line = line.trim();
            if (line.isEmpty() || line.equals("end")) continue;

            String[] tok = line.split("\\s+");
            String keyword = tok[0];
            if (keyword.equals("model")) {
                if (tok.length != 2) throw error(lineNo, "expected: model <name>");
                cur = new Def(tok[1]);
                out.add(cur);
                continue;
            }
            if (cur == null) throw error(lineNo, "'" + keyword + "' must come after a model line");
            switch (keyword) {
                case "held":
                    cur.held = number(tok, lineNo);
                    break;
                case "drop":
                    cur.drop = number(tok, lineNo);
                    break;
                case "box":
                case "sphere":
                    cur.parts.add(part(keyword, tok, lineNo));
                    break;
                default:
                    throw error(lineNo, "unknown keyword '" + keyword + "'");
            }
        }
        return out;
    }

    private static Part part(String shape, String[] tok, int lineNo) {
        Map<String, String> kv = new HashMap<>();
        for (int i = 1; i < tok.length; i++) {
            int eq = tok[i].indexOf('=');
            if (eq <= 0) throw error(lineNo, "expected key=value, got '" + tok[i] + "'");
            kv.put(tok[i].substring(0, eq), tok[i].substring(eq + 1));
        }
        String tile = kv.get("tile");
        if (tile == null) throw error(lineNo, "every part needs tile=<block name>");
        float[] at = triple(kv.get("at"), new float[]{0, 0, 0}, lineNo);
        float[] rot = triple(kv.get("rot"), new float[]{0, 0, 0}, lineNo);
        float[] scale = triple(kv.get("scale"), new float[]{1, 1, 1}, lineNo);
        try {
            if (shape.equals("box")) {
                float[] size = triple(kv.get("size"), null, lineNo);
                if (size == null) throw error(lineNo, "a box needs size=hx,hy,hz");
                return new Part(shape, size, 0f, 0, 0, at, rot, tile, scale);
            }
            String r = kv.get("r");
            if (r == null) throw error(lineNo, "a sphere needs r=<radius>");
            int lat = kv.containsKey("lat") ? Integer.parseInt(kv.get("lat")) : 6;
            int lon = kv.containsKey("lon") ? Integer.parseInt(kv.get("lon")) : 8;
            if (lat < 2 || lon < 3) throw error(lineNo, "sphere needs lat >= 2 and lon >= 3");
            return new Part(shape, null, Float.parseFloat(r), lat, lon, at, rot, tile, scale);
        } catch (NumberFormatException e) {
            throw error(lineNo, "bad number: " + e.getMessage());
        }
    }

    private static float number(String[] tok, int lineNo) {
        if (tok.length != 2) throw error(lineNo, "expected: " + tok[0] + " <number>");
        try {
            return Float.parseFloat(tok[1]);
        } catch (NumberFormatException e) {
            throw error(lineNo, "bad number: " + tok[1]);
        }
    }

    /** Parses "a,b,c". Returns the fallback when the value is missing. */
    private static float[] triple(String value, float[] fallback, int lineNo) {
        if (value == null) return fallback;
        String[] parts = value.split(",");
        if (parts.length != 3) throw error(lineNo, "expected three numbers separated by commas: " + value);
        float[] out = new float[3];
        try {
            for (int i = 0; i < 3; i++) out[i] = Float.parseFloat(parts[i]);
        } catch (NumberFormatException e) {
            throw error(lineNo, "bad number in: " + value);
        }
        return out;
    }

    private static IllegalArgumentException error(int lineNo, String message) {
        return new IllegalArgumentException("line " + lineNo + ": " + message);
    }
}
