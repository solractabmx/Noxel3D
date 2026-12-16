package com.noxel3d.mod.lang;

import java.util.List;

/** A built-in function written in Java. */
final class Native implements Fn {

    interface Body {
        Object apply(List<Object> args, Interp in, int line) throws ScriptError;
    }

    private final String name;
    private final int arity;
    private final Body body;

    Native(String name, int arity, Body body) {
        this.name = name;
        this.arity = arity;
        this.body = body;
    }

    @Override
    public Object call(List<Object> args, Interp in, int line) throws ScriptError {
        if (arity >= 0 && args.size() != arity) {
            throw new ScriptError(name + " takes " + arity + " value(s), but got " + args.size(), line);
        }
        return body.apply(args, in, line);
    }

    @Override
    public String name() {
        return name;
    }
}
