package com.noxel3d.mod.lang;

import java.util.List;

/** A function written with fn in a .noxel file. It remembers the names it was defined beside. */
final class UserFn implements Fn {

    private final String name;
    private final List<String> params;
    private final Ast.Node body;
    private final Env closure;

    UserFn(String name, List<String> params, Ast.Node body, Env closure) {
        this.name = name;
        this.params = params;
        this.body = body;
        this.closure = closure;
    }

    @Override
    public Object call(List<Object> args, Interp in, int line) throws ScriptError {
        if (args.size() != params.size()) {
            throw new ScriptError(name + " takes " + params.size() + " value(s), but got " + args.size(), line);
        }
        Env env = new Env(closure);
        for (int i = 0; i < params.size(); i++) env.define(params.get(i), args.get(i), line);
        in.enter(line);
        try {
            return body.eval(env, in);
        } finally {
            in.exit();
        }
    }

    @Override
    public String name() {
        return name;
    }
}
