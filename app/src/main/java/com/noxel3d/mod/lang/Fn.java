package com.noxel3d.mod.lang;

import java.util.List;

/** A function value: either written in the language, or built in. */
interface Fn {
    Object call(List<Object> args, Interp in, int line) throws ScriptError;

    String name();
}
