package com.noxel3d.mod.lang;

import java.util.List;
import java.util.Map;

/** Helpers for checking and printing values. */
final class Values {

    private Values() {}

    static String show(Object v) {
        if (v == null) return "nothing";
        if (v instanceof Double) return fmt((Double) v);
        if (v instanceof String) return (String) v;
        if (v instanceof Boolean) return ((Boolean) v) ? "true" : "false";
        if (v instanceof Fn) return "<function " + ((Fn) v).name() + ">";
        if (v instanceof List) {
            StringBuilder sb = new StringBuilder("[");
            boolean first = true;
            for (Object x : (List<?>) v) {
                if (!first) sb.append(", ");
                sb.append(show(x));
                first = false;
            }
            return sb.append("]").toString();
        }
        if (v instanceof Map) {
            StringBuilder sb = new StringBuilder("{");
            boolean first = true;
            for (Map.Entry<?, ?> e : ((Map<?, ?>) v).entrySet()) {
                if (!first) sb.append(", ");
                sb.append(e.getKey()).append(": ").append(show(e.getValue()));
                first = false;
            }
            return sb.append("}").toString();
        }
        return String.valueOf(v);
    }

    static String fmt(double d) {
        if (d == Math.rint(d) && Math.abs(d) < 1e15) return Long.toString((long) d);
        return Double.toString(d);
    }

    static double num(Object v, int line) throws ScriptError {
        if (v instanceof Double) return (Double) v;
        throw new ScriptError("expected a number but got " + kind(v), line);
    }

    static boolean bool(Object v, int line) throws ScriptError {
        if (v instanceof Boolean) return (Boolean) v;
        throw new ScriptError("expected true or false but got " + kind(v), line);
    }

    static String text(Object v, int line) throws ScriptError {
        if (v instanceof String) return (String) v;
        throw new ScriptError("expected text but got " + kind(v), line);
    }

    static boolean equal(Object a, Object b) {
        return a == null ? b == null : a.equals(b);
    }

    static String kind(Object v) {
        if (v == null) return "nothing";
        if (v instanceof Double) return "a number";
        if (v instanceof String) return "text";
        if (v instanceof Boolean) return "true or false";
        if (v instanceof List) return "a list";
        if (v instanceof Map) return "a record";
        if (v instanceof Fn) return "a function";
        return "an unknown value";
    }
}
