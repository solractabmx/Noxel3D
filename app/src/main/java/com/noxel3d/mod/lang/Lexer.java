package com.noxel3d.mod.lang;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Turns source text into tokens. Comments start with # and run to the end of the line. */
final class Lexer {

    enum Kind { NUM, STR, ID, KW, SYM, EOF }

    static final class Token {
        final Kind kind;
        final String text;
        final double number;
        final int line;

        Token(Kind kind, String text, double number, int line) {
            this.kind = kind;
            this.text = text;
            this.number = number;
            this.line = line;
        }

        boolean is(String s) {
            return (kind == Kind.SYM || kind == Kind.KW) && text.equals(s);
        }
    }

    private static final Set<String> KEYWORDS = new HashSet<>(Arrays.asList(
            "let", "fn", "if", "then", "else", "and", "or", "not", "true", "false", "use"));
    private static final Set<String> TWO_CHAR = new HashSet<>(Arrays.asList("==", "!=", "<=", ">="));
    private static final String ONE_CHAR = "()[]{},:.+-*/%<>=";

    private final String src;
    private int pos;
    private int line = 1;

    private Lexer(String src) {
        this.src = src;
    }

    static List<Token> lex(String src) throws ScriptError {
        return new Lexer(src).run();
    }

    private List<Token> run() throws ScriptError {
        List<Token> out = new ArrayList<>();
        while (true) {
            skipSpaceAndComments();
            if (pos >= src.length()) {
                out.add(new Token(Kind.EOF, "end of file", 0, line));
                return out;
            }
            char c = src.charAt(pos);
            if (Character.isDigit(c)) {
                int start = pos;
                while (pos < src.length() && Character.isDigit(src.charAt(pos))) pos++;
                if (pos + 1 < src.length() && src.charAt(pos) == '.' && Character.isDigit(src.charAt(pos + 1))) {
                    pos++;
                    while (pos < src.length() && Character.isDigit(src.charAt(pos))) pos++;
                }
                String s = src.substring(start, pos);
                out.add(new Token(Kind.NUM, s, Double.parseDouble(s), line));
            } else if (Character.isLetter(c) || c == '_') {
                int start = pos;
                while (pos < src.length() && (Character.isLetterOrDigit(src.charAt(pos)) || src.charAt(pos) == '_')) pos++;
                String s = src.substring(start, pos);
                out.add(new Token(KEYWORDS.contains(s) ? Kind.KW : Kind.ID, s, 0, line));
            } else if (c == '"') {
                out.add(readString());
            } else if (pos + 1 < src.length() && TWO_CHAR.contains(src.substring(pos, pos + 2))) {
                out.add(new Token(Kind.SYM, src.substring(pos, pos + 2), 0, line));
                pos += 2;
            } else if (ONE_CHAR.indexOf(c) >= 0) {
                out.add(new Token(Kind.SYM, String.valueOf(c), 0, line));
                pos++;
            } else {
                throw new ScriptError("unexpected character '" + c + "'", line);
            }
        }
    }

    private void skipSpaceAndComments() {
        while (pos < src.length()) {
            char c = src.charAt(pos);
            if (c == '\n') {
                line++;
                pos++;
            } else if (Character.isWhitespace(c)) {
                pos++;
            } else if (c == '#') {
                while (pos < src.length() && src.charAt(pos) != '\n') pos++;
            } else {
                break;
            }
        }
    }

    private Token readString() throws ScriptError {
        int startLine = line;
        pos++;
        StringBuilder sb = new StringBuilder();
        while (true) {
            if (pos >= src.length() || src.charAt(pos) == '\n') {
                throw new ScriptError("text is not closed with a quote mark", startLine);
            }
            char c = src.charAt(pos++);
            if (c == '"') break;
            if (c == '\\') {
                if (pos >= src.length()) throw new ScriptError("text is not closed with a quote mark", startLine);
                char e = src.charAt(pos++);
                switch (e) {
                    case 'n': sb.append('\n'); break;
                    case 't': sb.append('\t'); break;
                    case '"': sb.append('"'); break;
                    case '\\': sb.append('\\'); break;
                    default: throw new ScriptError("unknown escape \\" + e, line);
                }
            } else {
                sb.append(c);
            }
        }
        return new Token(Kind.STR, sb.toString(), 0, startLine);
    }
}
