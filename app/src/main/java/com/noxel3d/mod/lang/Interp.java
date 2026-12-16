package com.noxel3d.mod.lang;

/** Per-file evaluation state: how to load another file, and how deep the calls go. */
final class Interp {

    interface Resolver {
        Object load(String file, int line) throws ScriptError;
    }

    private static final int MAX_DEPTH = 200;

    final Resolver resolver;
    private int depth;

    Interp(Resolver resolver) {
        this.resolver = resolver;
    }

    void enter(int line) throws ScriptError {
        if (++depth > MAX_DEPTH) {
            depth = 0;
            throw new ScriptError("too many nested calls; does a function call itself forever?", line);
        }
    }

    void exit() {
        if (depth > 0) depth--;
    }
}
