package com.noxel3d.mod.lang;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The built-in names every .noxel file can use. Block, item and recipe build the
 * records the game reads: they check their input, and nothing else happens until the
 * mod is loaded.
 */
final class Builtins {

    private Builtins() {}

    static Env base(Consumer<String> log) throws ScriptError {
        Env e = new Env(null);

        // Text and numbers
        def(e, "str", 1, (a, in, l) -> Values.show(a.get(0)));
        def(e, "len", 1, (a, in, l) -> {
            Object v = a.get(0);
            if (v instanceof List) return (double) ((List<?>) v).size();
            if (v instanceof String) return (double) ((String) v).length();
            if (v instanceof Map) return (double) ((Map<?, ?>) v).size();
            throw new ScriptError("len needs a list, text or record, not " + Values.kind(v), l);
        });
        def(e, "min", 2, (a, in, l) -> Math.min(Values.num(a.get(0), l), Values.num(a.get(1), l)));
        def(e, "max", 2, (a, in, l) -> Math.max(Values.num(a.get(0), l), Values.num(a.get(1), l)));
        def(e, "abs", 1, (a, in, l) -> Math.abs(Values.num(a.get(0), l)));
        def(e, "floor", 1, (a, in, l) -> Math.floor(Values.num(a.get(0), l)));

        // Lists
        def(e, "range", 1, (a, in, l) -> {
            int n = (int) Values.num(a.get(0), l);
            if (n < 0 || n > 1000) throw new ScriptError("range takes a whole number from 0 to 1000", l);
            List<Object> out = new ArrayList<>(n);
            for (int i = 0; i < n; i++) out.add((double) i);
            return out;
        });
        def(e, "map", 2, (a, in, l) -> {
            Fn f = fn(a.get(0), l);
            List<Object> out = new ArrayList<>();
            for (Object x : list(a.get(1), l)) out.add(f.call(Collections.singletonList(x), in, l));
            return out;
        });
        def(e, "filter", 2, (a, in, l) -> {
            Fn f = fn(a.get(0), l);
            List<Object> out = new ArrayList<>();
            for (Object x : list(a.get(1), l)) {
                if (Values.bool(f.call(Collections.singletonList(x), in, l), l)) out.add(x);
            }
            return out;
        });
        def(e, "append", 2, (a, in, l) -> {
            List<Object> out = new ArrayList<>(list(a.get(0), l));
            out.add(a.get(1));
            return out;
        });
        def(e, "sum", 1, (a, in, l) -> {
            double total = 0;
            for (Object x : list(a.get(0), l)) total += Values.num(x, l);
            return total;
        });
        def(e, "get", 2, (a, in, l) -> {
            Object c = a.get(0);
            if (c instanceof List) {
                List<?> list = (List<?>) c;
                int k = (int) Values.num(a.get(1), l);
                if (k < 0 || k >= list.size()) throw new ScriptError("index " + k + " is outside the list", l);
                return list.get(k);
            }
            if (c instanceof Map && a.get(1) instanceof String) {
                Map<?, ?> m = (Map<?, ?>) c;
                if (!m.containsKey(a.get(1))) throw new ScriptError("no field '" + a.get(1) + "'", l);
                return m.get(a.get(1));
            }
            throw new ScriptError("get needs a list with a number, or a record with a name", l);
        });

        // Output for the mod log (shown in the Android log, not in the game)
        def(e, "log", 1, (a, in, l) -> {
            log.accept(Values.show(a.get(0)));
            return null;
        });

        // Declarations
        def(e, "block", 2, (a, in, l) -> declaration("block", a, l));
        def(e, "item", 2, (a, in, l) -> declaration("item", a, l));
        def(e, "recipe", 3, (a, in, l) -> {
            String input = Values.text(a.get(0), l);
            String output = Values.text(a.get(1), l);
            double perInput = Values.num(a.get(2), l);
            if (perInput < 1 || perInput != Math.floor(perInput)) {
                throw new ScriptError("recipe: the amount per input must be a whole number, 1 or more", l);
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("kind", "recipe");
            m.put("input", input);
            m.put("output", output);
            m.put("perInput", perInput);
            return Collections.unmodifiableMap(m);
        });
        def(e, "texture", 2, (a, in, l) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("kind", "texture");
            m.put("name", Values.text(a.get(0), l));
            m.put("file", Values.text(a.get(1), l));
            return Collections.unmodifiableMap(m);
        });
        def(e, "drop", 3, (a, in, l) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("kind", "drop");
            m.put("block", Values.text(a.get(0), l));
            m.put("item", Values.text(a.get(1), l));
            m.put("count", whole(a.get(2), l, "drop"));
            return Collections.unmodifiableMap(m);
        });
        def(e, "hardness", 2, (a, in, l) -> {
            double factor = Values.num(a.get(1), l);
            if (factor <= 0) throw new ScriptError("hardness: the factor must be more than 0", l);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("kind", "hardness");
            m.put("block", Values.text(a.get(0), l));
            m.put("factor", factor);
            return Collections.unmodifiableMap(m);
        });
        def(e, "passable", 2, (a, in, l) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("kind", "passable");
            m.put("block", Values.text(a.get(0), l));
            m.put("yes", Values.bool(a.get(1), l));
            return Collections.unmodifiableMap(m);
        });
        // scatter(block, on, one_in, min_y, max_y): place block on top of "on", about 1 in one_in times
        def(e, "scatter", 5, (a, in, l) -> generation("scatter", a, l));
        // ore(block, inside, one_in, min_y, max_y): replace "inside" with block, about 1 in one_in times
        def(e, "ore", 5, (a, in, l) -> generation("ore", a, l));
        return e;
    }

    private static Map<String, Object> declaration(String kind, List<Object> a, int line) throws ScriptError {
        String id = Values.text(a.get(0), line);
        String color = Values.text(a.get(1), line);
        if (!id.matches("[a-z][a-z0-9_]*")) {
            throw new ScriptError(kind + ": the name must use lowercase letters, digits and _, and start with a letter", line);
        }
        if (!color.matches("#[0-9a-fA-F]{6}")) {
            throw new ScriptError(kind + ": the colour must look like #rrggbb", line);
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("kind", kind);
        m.put("id", id);
        m.put("color", color);
        return Collections.unmodifiableMap(m);
    }

    private static double whole(Object v, int line, String what) throws ScriptError {
        double d = Values.num(v, line);
        if (d < 1 || d != Math.floor(d)) throw new ScriptError(what + ": a whole number, 1 or more", line);
        return d;
    }

    private static Map<String, Object> generation(String kind, List<Object> a, int line) throws ScriptError {
        String block = Values.text(a.get(0), line);
        String target = Values.text(a.get(1), line);
        double oneIn = whole(a.get(2), line, kind);
        double minY = Values.num(a.get(3), line);
        double maxY = Values.num(a.get(4), line);
        if (minY > maxY) throw new ScriptError(kind + ": the lowest height is above the highest", line);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("kind", kind);
        m.put("block", block);
        m.put("target", target);
        m.put("oneIn", oneIn);
        m.put("minY", minY);
        m.put("maxY", maxY);
        return Collections.unmodifiableMap(m);
    }

    private static Fn fn(Object v, int line) throws ScriptError {
        if (v instanceof Fn) return (Fn) v;
        throw new ScriptError("expected a function but got " + Values.kind(v), line);
    }

    private static List<?> list(Object v, int line) throws ScriptError {
        if (v instanceof List) return (List<?>) v;
        throw new ScriptError("expected a list but got " + Values.kind(v), line);
    }

    private static void def(Env e, String name, int arity, Native.Body body) throws ScriptError {
        e.define(name, new Native(name, arity, body), 0);
    }
}
