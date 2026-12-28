package io.github.pnocera.blood;

import io.github.pnocera.blood.Lexer.Token;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class Analysis {
    private static final Set<String> CONTROL = Set.of("if", "while", "for", "loop", "catch", "match");
    private static final Set<String> LOGICAL = Set.of("&&", "||", "??");
    private static final Set<String> EXEC = Set.of(
        "let", "if", "while", "for", "loop", "match", "return", "break", "continue", "fail",
        "assert", "defer", "errdefer", "try", "catch", "provide", "=", "?", "+=", "-=", "*=", "/=");
    record Function(Token name, int score) {}

    final Set<Integer> code = new HashSet<>();
    final Set<Integer> comments = new HashSet<>();
    final Set<Integer> executable = new HashSet<>();
    final List<Token> debug = new ArrayList<>();
    final List<Function> functions = new ArrayList<>();
    final Map<Token, List<Token>> references = new HashMap<>();
    private final Map<String, List<Token>> declarations = new HashMap<>();
    private final Map<String, List<Token>> calls = new HashMap<>();
    private final Deque<Boolean> blocks = new ArrayDeque<>();
    private boolean decision;
    private int nesting;
    private int functionStart;
    private Token function;
    private boolean test;
    private boolean body;
    private int bodyDepth;
    private String previous = "";
    private String logicalRun = "";
    int complexity;
    int cognitive;

    Analysis(List<Token> tokens) {
        List<Token> syntax = tokens.stream().filter(t -> !t.comment()).toList();
        tokens.forEach(this::lines);
        comments.removeAll(code);
        for (int i = 0; i < syntax.size(); i++) {
            Token token = syntax.get(i);
            String next = i + 1 < syntax.size() ? syntax.get(i + 1).text() : "";
            visit(token, next);
            previous = token.text();
        }
        declarations.forEach((name, defs) -> {
            if (defs.size() == 1) {
                references.put(defs.get(0), calls.getOrDefault(name, List.of()));
            }
        });
    }

    private void lines(Token token) {
        var set = token.comment() ? comments : code;
        for (int row = token.line(); row <= token.endLine(); row++) {
            set.add(row);
        }
    }

    private void visit(Token token, String next) {
        String text = token.text();
        if (!body && text.equals(";")) {
            function = null;
        } else if (!body && previous.equals("fn") && identifier(text)) {
            function = token;
        } else if (!body && function != null && previous.equals(".") && next.equals("(")) {
            function = token;
        } else if (!body && previous.equals("test") && text.startsWith("\"")) {
            test = true;
        } else if (text.equals("{")) {
            openBlock();
        } else if (text.equals("}")) {
            closeBlock();
        } else if (body && !test) {
            expression(token, next);
        }
    }

    private void openBlock() {
        if (!body && (function != null || test) && !previous.equals("needs") && !previous.equals("fails")
                && !previous.equals("ensures")) {
            bodyDepth = blocks.size();
            body = true;
            if (!test) {
                declarations.computeIfAbsent(function.text(), key -> new ArrayList<>()).add(function);
                complexity++;
                functionStart = cognitive;
            }
        }
        logicalRun = "";
        blocks.push(decision);
        if (decision) {
            nesting++;
            decision = false;
        }
    }

    private void closeBlock() {
        if (!blocks.isEmpty() && blocks.pop()) {
            nesting--;
        }
        decision = false;
        if (blocks.size() == bodyDepth && body) {
            if (function != null) {
                functions.add(new Function(function, cognitive - functionStart));
            }
            function = null;
            body = false;
            test = false;
        }
    }

    private void expression(Token token, String next) {
        String text = token.text();
        boolean call = next.equals("(") && identifier(text) && token.style() == null;
        if (EXEC.contains(text) || call) {
            executable.add(token.line());
        }
        if (call && !previous.equals(".")) {
            calls.computeIfAbsent(text, key -> new ArrayList<>()).add(token);
            if (text.equals("dbg")) {
                debug.add(token);
            }
        }
        if (CONTROL.contains(text)) {
            decision = true;
            logicalRun = "";
            cognitive += previous.equals("else") ? 1 : 1 + nesting;
            complexity++;
        } else if (LOGICAL.contains(text)) {
            complexity++;
            if (!logicalRun.equals(text)) {
                cognitive++;
                logicalRun = text;
            }
        } else if (text.equals("else") && !next.equals("if")) {
            cognitive++;
            decision = true;
        } else if (EXEC.contains(text) || text.equals(",") || text.equals(";")) {
            logicalRun = "";
        }
    }

    private static boolean identifier(String text) {
        return Character.isUnicodeIdentifierStart(text.charAt(0)) || text.startsWith("_");
    }
}
