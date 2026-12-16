package com.noxel3d.mod.lang;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds the syntax tree. Operators from lowest to highest precedence:
 * or, and, not, comparisons, + -, * / %, unary -, then calls, indexing and fields.
 */
final class Parser {

    private final List<Lexer.Token> toks;
    private int p;

    Parser(List<Lexer.Token> toks) {
        this.toks = toks;
    }

    private Lexer.Token peek() {
        return toks.get(p);
    }

    private Lexer.Token next() {
        return toks.get(p++);
    }

    private boolean at(String s) {
        return peek().is(s);
    }

    private ScriptError err(String msg) {
        return new ScriptError(msg, peek().line);
    }

    private static String describe(Lexer.Token t) {
        return t.kind == Lexer.Kind.EOF ? "the end of the file" : "'" + t.text + "'";
    }

    private void expect(String s) throws ScriptError {
        if (!at(s)) throw err("expected '" + s + "' but found " + describe(peek()));
        p++;
    }

    private String expectName() throws ScriptError {
        if (peek().kind != Lexer.Kind.ID) throw err("expected a name but found " + describe(peek()));
        return next().text;
    }

    Ast.Program parseProgram() throws ScriptError {
        List<Ast.Stmt> stmts = new ArrayList<>();
        Ast.Node result = null;
        while (peek().kind != Lexer.Kind.EOF) {
            if (at("let")) {
                stmts.add(parseLet());
            } else if (at("fn")) {
                stmts.add(parseFn());
            } else {
                result = parseExpr();
                if (peek().kind != Lexer.Kind.EOF) {
                    throw err("the final value must come last, but " + describe(peek()) + " follows it");
                }
            }
        }
        return new Ast.Program(stmts, result);
    }

    private Ast.Stmt parseLet() throws ScriptError {
        int line = next().line;
        String name = expectName();
        expect("=");
        return new Ast.Let(name, parseExpr(), line);
    }

    private Ast.Stmt parseFn() throws ScriptError {
        int line = next().line;
        String name = expectName();
        expect("(");
        List<String> params = new ArrayList<>();
        if (!at(")")) {
            params.add(expectName());
            while (at(",")) {
                next();
                params.add(expectName());
            }
        }
        expect(")");
        for (int i = 0; i < params.size(); i++) {
            for (int j = 0; j < i; j++) {
                if (params.get(i).equals(params.get(j))) {
                    throw new ScriptError("parameter '" + params.get(i) + "' is used twice", line);
                }
            }
        }
        expect("=");
        return new Ast.FnDef(name, params, parseExpr(), line);
    }

    Ast.Node parseExpr() throws ScriptError {
        Ast.Node left = parseAnd();
        while (at("or")) {
            int line = next().line;
            left = new Ast.Bin("or", left, parseAnd(), line);
        }
        return left;
    }

    private Ast.Node parseAnd() throws ScriptError {
        Ast.Node left = parseNot();
        while (at("and")) {
            int line = next().line;
            left = new Ast.Bin("and", left, parseNot(), line);
        }
        return left;
    }

    private Ast.Node parseNot() throws ScriptError {
        if (at("not")) {
            int line = next().line;
            return new Ast.Not(parseNot(), line);
        }
        return parseCompare();
    }

    private Ast.Node parseCompare() throws ScriptError {
        Ast.Node left = parseAdd();
        if (at("==") || at("!=") || at("<") || at("<=") || at(">") || at(">=")) {
            Lexer.Token op = next();
            left = new Ast.Bin(op.text, left, parseAdd(), op.line);
        }
        return left;
    }

    private Ast.Node parseAdd() throws ScriptError {
        Ast.Node left = parseMul();
        while (at("+") || at("-")) {
            Lexer.Token op = next();
            left = new Ast.Bin(op.text, left, parseMul(), op.line);
        }
        return left;
    }

    private Ast.Node parseMul() throws ScriptError {
        Ast.Node left = parseUnary();
        while (at("*") || at("/") || at("%")) {
            Lexer.Token op = next();
            left = new Ast.Bin(op.text, left, parseUnary(), op.line);
        }
        return left;
    }

    private Ast.Node parseUnary() throws ScriptError {
        if (at("-")) {
            int line = next().line;
            return new Ast.Neg(parseUnary(), line);
        }
        return parsePostfix();
    }

    private Ast.Node parsePostfix() throws ScriptError {
        Ast.Node e = parsePrimary();
        while (true) {
            if (at("(")) {
                int line = peek().line;
                e = new Ast.Call(e, parseArgs(), line);
            } else if (at("[")) {
                int line = next().line;
                Ast.Node index = parseExpr();
                expect("]");
                e = new Ast.Index(e, index, line);
            } else if (at(".")) {
                int line = next().line;
                e = new Ast.Field(e, expectName(), line);
            } else {
                return e;
            }
        }
    }

    private List<Ast.Node> parseArgs() throws ScriptError {
        expect("(");
        List<Ast.Node> args = new ArrayList<>();
        if (!at(")")) {
            args.add(parseExpr());
            while (at(",")) {
                next();
                args.add(parseExpr());
            }
        }
        expect(")");
        return args;
    }

    private Ast.Node parsePrimary() throws ScriptError {
        Lexer.Token t = peek();
        switch (t.kind) {
            case NUM:
                next();
                return new Ast.Num(t.number, t.line);
            case STR:
                next();
                return new Ast.Str(t.text, t.line);
            case ID:
                next();
                return new Ast.Var(t.text, t.line);
            case KW:
                if (t.text.equals("true") || t.text.equals("false")) {
                    next();
                    return new Ast.Bool(t.text.equals("true"), t.line);
                }
                if (t.text.equals("if")) {
                    next();
                    Ast.Node c = parseExpr();
                    expect("then");
                    Ast.Node a = parseExpr();
                    expect("else");
                    Ast.Node b = parseExpr();
                    return new Ast.If(c, a, b, t.line);
                }
                if (t.text.equals("use")) {
                    next();
                    if (peek().kind != Lexer.Kind.STR) throw err("'use' needs a file name in quotes");
                    return new Ast.Use(next().text, t.line);
                }
                break;
            case SYM:
                if (t.text.equals("(")) {
                    next();
                    Ast.Node e = parseExpr();
                    expect(")");
                    return e;
                }
                if (t.text.equals("[")) return parseList();
                if (t.text.equals("{")) return parseMap();
                break;
            default:
                break;
        }
        throw err("expected a value but found " + describe(t));
    }

    private Ast.Node parseList() throws ScriptError {
        int line = next().line;
        List<Ast.Node> items = new ArrayList<>();
        if (!at("]")) {
            items.add(parseExpr());
            while (at(",")) {
                next();
                items.add(parseExpr());
            }
        }
        expect("]");
        return new Ast.ListLit(items, line);
    }

    private Ast.Node parseMap() throws ScriptError {
        int line = next().line;
        List<String> keys = new ArrayList<>();
        List<Ast.Node> vals = new ArrayList<>();
        if (!at("}")) {
            keys.add(parseKey());
            expect(":");
            vals.add(parseExpr());
            while (at(",")) {
                next();
                keys.add(parseKey());
                expect(":");
                vals.add(parseExpr());
            }
        }
        expect("}");
        return new Ast.MapLit(keys, vals, line);
    }

    private String parseKey() throws ScriptError {
        if (peek().kind == Lexer.Kind.ID || peek().kind == Lexer.Kind.STR) return next().text;
        throw err("expected a field name but found " + describe(peek()));
    }
}
