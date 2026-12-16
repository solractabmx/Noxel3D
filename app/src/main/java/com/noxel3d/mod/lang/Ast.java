package com.noxel3d.mod.lang;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The syntax tree. Each node evaluates itself. Values are numbers, text, true/false, lists, records, functions and nothing. */
final class Ast {

    private Ast() {}

    abstract static class Node {
        final int line;

        Node(int line) {
            this.line = line;
        }

        abstract Object eval(Env env, Interp in) throws ScriptError;
    }

    interface Stmt {
        void exec(Env env, Interp in) throws ScriptError;
    }

    static final class Program {
        final List<Stmt> stmts;
        final Node result;

        Program(List<Stmt> stmts, Node result) {
            this.stmts = stmts;
            this.result = result;
        }
    }

    static final class Let implements Stmt {
        final String name;
        final Node value;
        final int line;

        Let(String name, Node value, int line) {
            this.name = name;
            this.value = value;
            this.line = line;
        }

        @Override
        public void exec(Env env, Interp in) throws ScriptError {
            env.define(name, value.eval(env, in), line);
        }
    }

    static final class FnDef implements Stmt {
        final String name;
        final List<String> params;
        final Node body;
        final int line;

        FnDef(String name, List<String> params, Node body, int line) {
            this.name = name;
            this.params = params;
            this.body = body;
            this.line = line;
        }

        @Override
        public void exec(Env env, Interp in) throws ScriptError {
            env.define(name, new UserFn(name, params, body, env), line);
        }
    }

    static final class Num extends Node {
        private final Double value;

        Num(double value, int line) {
            super(line);
            this.value = value;
        }

        @Override
        Object eval(Env env, Interp in) {
            return value;
        }
    }

    static final class Str extends Node {
        private final String value;

        Str(String value, int line) {
            super(line);
            this.value = value;
        }

        @Override
        Object eval(Env env, Interp in) {
            return value;
        }
    }

    static final class Bool extends Node {
        private final Boolean value;

        Bool(boolean value, int line) {
            super(line);
            this.value = value;
        }

        @Override
        Object eval(Env env, Interp in) {
            return value;
        }
    }

    static final class Var extends Node {
        private final String name;

        Var(String name, int line) {
            super(line);
            this.name = name;
        }

        @Override
        Object eval(Env env, Interp in) throws ScriptError {
            return env.get(name, line);
        }
    }

    static final class ListLit extends Node {
        private final List<Node> items;

        ListLit(List<Node> items, int line) {
            super(line);
            this.items = items;
        }

        @Override
        Object eval(Env env, Interp in) throws ScriptError {
            List<Object> out = new ArrayList<>(items.size());
            for (Node n : items) out.add(n.eval(env, in));
            return Collections.unmodifiableList(out);
        }
    }

    static final class MapLit extends Node {
        private final List<String> keys;
        private final List<Node> vals;

        MapLit(List<String> keys, List<Node> vals, int line) {
            super(line);
            this.keys = keys;
            this.vals = vals;
        }

        @Override
        Object eval(Env env, Interp in) throws ScriptError {
            Map<String, Object> m = new LinkedHashMap<>();
            for (int i = 0; i < keys.size(); i++) m.put(keys.get(i), vals.get(i).eval(env, in));
            return Collections.unmodifiableMap(m);
        }
    }

    static final class Neg extends Node {
        private final Node a;

        Neg(Node a, int line) {
            super(line);
            this.a = a;
        }

        @Override
        Object eval(Env env, Interp in) throws ScriptError {
            return -Values.num(a.eval(env, in), line);
        }
    }

    static final class Not extends Node {
        private final Node a;

        Not(Node a, int line) {
            super(line);
            this.a = a;
        }

        @Override
        Object eval(Env env, Interp in) throws ScriptError {
            return !Values.bool(a.eval(env, in), line);
        }
    }

    static final class Bin extends Node {
        private final String op;
        private final Node a;
        private final Node b;

        Bin(String op, Node a, Node b, int line) {
            super(line);
            this.op = op;
            this.a = a;
            this.b = b;
        }

        @Override
        Object eval(Env env, Interp in) throws ScriptError {
            if (op.equals("and")) {
                if (!Values.bool(a.eval(env, in), line)) return false;
                return Values.bool(b.eval(env, in), line);
            }
            if (op.equals("or")) {
                if (Values.bool(a.eval(env, in), line)) return true;
                return Values.bool(b.eval(env, in), line);
            }
            Object x = a.eval(env, in);
            Object y = b.eval(env, in);
            switch (op) {
                case "+":
                    if (x instanceof Double && y instanceof Double) return (Double) x + (Double) y;
                    if (x instanceof String || y instanceof String) return Values.show(x) + Values.show(y);
                    throw new ScriptError("'+' adds two numbers or joins text, not "
                            + Values.kind(x) + " and " + Values.kind(y), line);
                case "-":
                    return Values.num(x, line) - Values.num(y, line);
                case "*":
                    return Values.num(x, line) * Values.num(y, line);
                case "/": {
                    double d = Values.num(y, line);
                    if (d == 0) throw new ScriptError("division by zero", line);
                    return Values.num(x, line) / d;
                }
                case "%": {
                    double d = Values.num(y, line);
                    if (d == 0) throw new ScriptError("division by zero", line);
                    return Values.num(x, line) % d;
                }
                case "==":
                    return Values.equal(x, y);
                case "!=":
                    return !Values.equal(x, y);
                default:
                    return compare(x, y);
            }
        }

        private boolean compare(Object x, Object y) throws ScriptError {
            int c;
            if (x instanceof Double && y instanceof Double) {
                c = Double.compare((Double) x, (Double) y);
            } else if (x instanceof String && y instanceof String) {
                c = ((String) x).compareTo((String) y);
            } else {
                throw new ScriptError("can only compare two numbers or two texts, not "
                        + Values.kind(x) + " and " + Values.kind(y), line);
            }
            switch (op) {
                case "<": return c < 0;
                case "<=": return c <= 0;
                case ">": return c > 0;
                default: return c >= 0;
            }
        }
    }

    static final class If extends Node {
        private final Node cond;
        private final Node yes;
        private final Node no;

        If(Node cond, Node yes, Node no, int line) {
            super(line);
            this.cond = cond;
            this.yes = yes;
            this.no = no;
        }

        @Override
        Object eval(Env env, Interp in) throws ScriptError {
            return Values.bool(cond.eval(env, in), line) ? yes.eval(env, in) : no.eval(env, in);
        }
    }

    static final class Call extends Node {
        private final Node callee;
        private final List<Node> args;

        Call(Node callee, List<Node> args, int line) {
            super(line);
            this.callee = callee;
            this.args = args;
        }

        @Override
        Object eval(Env env, Interp in) throws ScriptError {
            Object f = callee.eval(env, in);
            if (!(f instanceof Fn)) throw new ScriptError("only functions can be called, not " + Values.kind(f), line);
            List<Object> values = new ArrayList<>(args.size());
            for (Node n : args) values.add(n.eval(env, in));
            return ((Fn) f).call(values, in, line);
        }
    }

    static final class Index extends Node {
        private final Node target;
        private final Node index;

        Index(Node target, Node index, int line) {
            super(line);
            this.target = target;
            this.index = index;
        }

        @Override
        Object eval(Env env, Interp in) throws ScriptError {
            Object t = target.eval(env, in);
            Object i = index.eval(env, in);
            if (t instanceof List) {
                List<?> list = (List<?>) t;
                int k = (int) Values.num(i, line);
                if (k < 0 || k >= list.size()) {
                    throw new ScriptError("index " + k + " is outside the list (it has " + list.size() + " items)", line);
                }
                return list.get(k);
            }
            if (t instanceof Map && i instanceof String) {
                Map<?, ?> m = (Map<?, ?>) t;
                if (!m.containsKey(i)) throw new ScriptError("no field '" + i + "'", line);
                return m.get(i);
            }
            throw new ScriptError("only lists and records can be indexed, not " + Values.kind(t), line);
        }
    }

    static final class Field extends Node {
        private final Node target;
        private final String name;

        Field(Node target, String name, int line) {
            super(line);
            this.target = target;
            this.name = name;
        }

        @Override
        Object eval(Env env, Interp in) throws ScriptError {
            Object t = target.eval(env, in);
            if (t instanceof Map) {
                Map<?, ?> m = (Map<?, ?>) t;
                if (m.containsKey(name)) return m.get(name);
                throw new ScriptError("no field '" + name + "'", line);
            }
            throw new ScriptError("'.' reads a record's field, but this is " + Values.kind(t), line);
        }
    }

    static final class Use extends Node {
        private final String file;

        Use(String file, int line) {
            super(line);
            this.file = file;
        }

        @Override
        Object eval(Env env, Interp in) throws ScriptError {
            return in.resolver.load(file, line);
        }
    }
}
