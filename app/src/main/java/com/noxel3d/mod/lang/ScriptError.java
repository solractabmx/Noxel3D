package com.noxel3d.mod.lang;

/** An error in a .noxel file, with the line it happened on when known. */
public final class ScriptError extends Exception {

    public ScriptError(String message) {
        super(message);
    }

    public ScriptError(String message, int line) {
        super(line > 0 ? "line " + line + ": " + message : message);
    }
}
