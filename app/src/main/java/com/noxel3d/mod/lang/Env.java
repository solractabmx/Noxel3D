package com.noxel3d.mod.lang;

import java.util.HashMap;
import java.util.Map;

/** Names and their values. Names cannot be changed once defined. */
final class Env {

    private final Map<String, Object> vars = new HashMap<>();
    private final Env parent;

    Env(Env parent) {
        this.parent = parent;
    }

    Object get(String name, int line) throws ScriptError {
        for (Env e = this; e != null; e = e.parent) {
            if (e.vars.containsKey(name)) return e.vars.get(name);
        }
        throw new ScriptError("unknown name '" + name + "'", line);
    }

    void define(String name, Object value, int line) throws ScriptError {
        if (vars.containsKey(name)) throw new ScriptError("'" + name + "' is already defined", line);
        vars.put(name, value);
    }
}
