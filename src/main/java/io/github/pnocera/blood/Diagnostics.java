package io.github.pnocera.blood;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Pattern;

final class Diagnostics {
    record Finding(String rule, String file, int line, String message) {}

    private static final Pattern LOCATION = Pattern.compile("(?:-->| at) (.+?\\.blood):(\\d+):(\\d+)");
    private final Set<Finding> findings = new LinkedHashSet<>();

    static Set<Finding> parse(String json) {
        var parser = new Diagnostics();
        JsonObject report = JsonParser.parseString(json).getAsJsonObject();
        boolean lint = report.has("findings");
        if (!lint && !report.has("diagnostics")) {
            throw new IllegalArgumentException("Expected Blood check or lint JSON");
        }
        JsonArray entries = report.getAsJsonArray(lint ? "findings" : "diagnostics");
        entries.forEach(parser::read);
        if (report.has("ok") && !report.get("ok").getAsBoolean() && parser.findings.isEmpty()) {
            throw new IllegalArgumentException("Blood failed without a diagnostic");
        }
        if (report.has("dead")) {
            report.getAsJsonObject("dead").getAsJsonArray("dead").forEach(parser::dead);
        }
        return parser.findings;
    }

    private void read(JsonElement entry) {
        if (entry.isJsonPrimitive()) {
            String message = entry.getAsString();
            int arrow = message.lastIndexOf("-->");
            var location = LOCATION.matcher(arrow < 0 ? message : message.substring(arrow));
            if (!location.find()) {
                findings.add(new Finding("compiler_error", "", 0, message.lines().findFirst().orElse("Blood error")));
                return;
            }
            findings.add(new Finding("compiler_error", location.group(1), Integer.parseInt(location.group(2)),
                message.lines().findFirst().orElseThrow()));
            return;
        }
        var diagnostic = entry.getAsJsonObject();
        var span = diagnostic.get("span");
        String code = field(diagnostic, "rule", field(diagnostic, "code", ""));
        String rule = Rules.ALL.containsKey(code) ? code : fallback(diagnostic);
        String suggestion = field(diagnostic, "suggestion", field(diagnostic, "fix", ""));
        String message = diagnostic.get("message").getAsString();
        if (!suggestion.isBlank()) {
            message += " — " + suggestion;
        }
        if ("lint_finding".equals(rule)) {
            message = "[" + code + "] " + message;
        }
        findings.add(at(rule, span != null && span.isJsonObject() ? span.getAsJsonObject() : null, message));
    }

    private static String fallback(JsonObject diagnostic) {
        return diagnostic.has("rule") || "lint".equals(field(diagnostic, "stage", ""))
            ? "lint_finding" : "compiler_error";
    }

    private static String field(JsonObject object, String name, String fallback) {
        var value = object.get(name);
        return value == null || value.isJsonNull() ? fallback : value.getAsString();
    }

    private void dead(JsonElement entry) {
        var item = entry.getAsJsonObject();
        findings.add(at("dead_code", item, "Unreachable definition " + item.get("name").getAsString()));
    }

    private static Finding at(String rule, JsonObject span, String message) {
        if (span == null || !span.has("file") || !span.has("line")) {
            return new Finding(rule, "", 0, message);
        }
        return new Finding(rule, span.get("file").getAsString(), span.get("line").getAsInt(), message);
    }
}
