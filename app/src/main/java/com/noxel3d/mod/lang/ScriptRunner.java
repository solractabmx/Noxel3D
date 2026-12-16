package com.noxel3d.mod.lang;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Runs the .noxel files of one mod. A file's value is its final expression. Files are
 * loaded with use "name.noxel" and each one runs once.
 */
public final class ScriptRunner {

    private final Map<String, String> sources;
    private final Consumer<String> log;
    private final Map<String, Object> cache = new HashMap<>();
    private final Set<String> loading = new HashSet<>();

    /** sources maps file names (such as "main.noxel") to their text. */
    public ScriptRunner(Map<String, String> sources, Consumer<String> log) {
        this.sources = sources;
        this.log = log;
    }

    /** Runs a file and returns its value as plain Java lists, maps, numbers, text and booleans. */
    public Object run(String file) throws ScriptError {
        return load(file, 0);
    }

    Object load(String file, int line) throws ScriptError {
        if (cache.containsKey(file)) return cache.get(file);
        if (loading.contains(file)) throw new ScriptError("'" + file + "' uses itself in a loop", line);
        String text = sources.get(file);
        if (text == null) throw new ScriptError("there is no file '" + file + "' in this mod", line);

        loading.add(file);
        try {
            Ast.Program program = new Parser(Lexer.lex(text)).parseProgram();
            Env env = Builtins.base(log);
            Interp in = new Interp((f, l) -> load(f, l));
            for (Ast.Stmt s : program.stmts) s.exec(env, in);
            Object value = program.result == null ? null : program.result.eval(env, in);
            cache.put(file, value);
            return value;
        } catch (ScriptError e) {
            throw new ScriptError(file + ", " + e.getMessage());
        } finally {
            loading.remove(file);
        }
    }
}
