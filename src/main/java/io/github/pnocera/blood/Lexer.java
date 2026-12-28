package io.github.pnocera.blood;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.sonar.api.batch.sensor.highlighting.TypeOfText;

final class Lexer {
    private static final Set<String> KEYWORDS = Set.of(
        "namespace", "pub", "priv", "fn", "let", "mut", "move", "view", "needs", "fails",
        "if", "else", "match", "loop", "while", "for", "in", "continue", "break", "return",
        "struct", "enum", "trait", "impl", "type", "linear", "const", "provide", "fail",
        "test", "assert", "is", "defer", "errdefer", "catch", "try", "extern", "where",
        "use", "as", "true", "false", "service", "effect", "with", "unsafe", "yield");
    private static final Set<String> PAIRS = Set.of(
        "=>", "->", "==", "!=", "<=", ">=", "&&", "||", "??", "..", "+=", "-=", "*=", "/=", "<<", ">>");

    record Token(String text, int line, int column, int endLine, int endColumn, TypeOfText style) {
        boolean comment() {
            return style == TypeOfText.COMMENT || style == TypeOfText.STRUCTURED_COMMENT;
        }

        String normalized() {
            return style == TypeOfText.STRING ? "$LIT" : text;
        }
    }

    private final String source;
    private int pos;
    private int line = 1;
    private int column;

    Lexer(String input) {
        source = input.replace("\r\n", "\n").replace('\r', '\n');
    }

    List<Token> tokens() {
        List<Token> result = new ArrayList<>();
        while (pos < source.length()) {
            if (Character.isWhitespace(current())) {
                advance();
            } else {
                int start = pos;
                int row = line;
                int col = column;
                TypeOfText style = consume();
                result.add(new Token(source.substring(start, pos), row, col, line, column, style));
            }
        }
        return result;
    }

    private TypeOfText consume() {
        if (at("//") || at("/*")) {
            return comment();
        }
        if (at("\"") || at("'") || at("r\"") || at("b\"") || at("b'")) {
            string();
            return TypeOfText.STRING;
        }
        if (at("@")) {
            advance();
            word();
            return TypeOfText.ANNOTATION;
        }
        if (Character.isUnicodeIdentifierStart(current()) || at("_")) {
            int start = pos;
            if (at("r#")) {
                advance();
                advance();
            }
            word();
            return KEYWORDS.contains(source.substring(start, pos)) ? TypeOfText.KEYWORD : null;
        }
        if (Character.isDigit(current())) {
            word();
            return TypeOfText.CONSTANT;
        }
        boolean pair = pos + 1 < source.length() && PAIRS.contains(source.substring(pos, pos + 2));
        advance();
        if (pair) {
            advance();
        }
        return null;
    }

    private TypeOfText comment() {
        boolean docs = at("///") || at("/**");
        if (at("//")) {
            while (pos < source.length() && !at("\n")) {
                advance();
            }
        } else {
            blockComment();
        }
        return docs ? TypeOfText.STRUCTURED_COMMENT : TypeOfText.COMMENT;
    }

    private void blockComment() {
        int depth = 0;
        do {
            if (at("/*")) {
                depth++;
                advance();
            } else if (at("*/")) {
                depth--;
                advance();
            }
            advance();
        } while (pos < source.length() && depth > 0);
    }

    private void string() {
        boolean raw = at("r");
        if (raw || at("b")) {
            advance();
        }
        String delim = at("\"\"\"") ? "\"\"\"" : String.valueOf(current());
        skip(delim);
        while (pos < source.length() && !at(delim)) {
            if (!raw && at("\\")) {
                advance();
            }
            advance();
        }
        if (at(delim)) {
            skip(delim);
        }
    }

    private void skip(String marker) {
        for (int i = 0; i < marker.length(); i++) {
            advance();
        }
    }

    private void word() {
        while (pos < source.length() && Character.isUnicodeIdentifierPart(current())) {
            advance();
        }
    }

    private boolean at(String value) {
        return source.startsWith(value, pos);
    }

    private char current() {
        return source.charAt(pos);
    }

    private void advance() {
        if (pos < source.length()) {
            if (current() == '\n') {
                line++;
                column = 0;
            } else {
                column++;
            }
            pos++;
        }
    }
}
