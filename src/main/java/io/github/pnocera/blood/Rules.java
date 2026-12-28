package io.github.pnocera.blood;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.sonar.api.rule.RuleScope;
import org.sonar.api.rule.Severity;
import org.sonar.api.rules.RuleType;
import org.sonar.api.server.rule.RulesDefinition;
import org.sonar.api.server.rule.RuleParamType;

public final class Rules implements RulesDefinition {
    static final String COMPLEX = "cognitive_complexity";
    static final int LIMIT = 15;
    record Entry(String impact, String title) {}
    static final Map<String, Entry> ALL = load();

    private static Map<String, Entry> load() {
        var stream = Objects.requireNonNull(Rules.class.getResourceAsStream("/rules.txt"));
        Map<String, Entry> rules = new LinkedHashMap<>();
        try (var reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            for (String line : reader.lines().toList()) {
                String[] parts = line.split("[|]", 3);
                if (rules.put(parts[0], new Entry(parts[1], parts[2])) != null) {
                    throw new IllegalStateException("Duplicate Blood rule " + parts[0]);
                }
            }
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        return Map.copyOf(rules);
    }

    @Override
    public void define(Context context) {
        var repo = context.createRepository(BloodPlugin.KEY, BloodPlugin.KEY).setName("Blood");
        ALL.forEach((id, entry) -> {
            boolean bug = entry.impact().equals("bug");
            String severity = switch (entry.impact()) {
                case "minor" -> Severity.MINOR;
                case "bug" -> Severity.CRITICAL;
                default -> Severity.MAJOR;
            };
            var rule = repo.createRule(id).setName(entry.title()).setScope(RuleScope.ALL)
                .setType(bug ? RuleType.BUG : RuleType.CODE_SMELL).setSeverity(severity)
                .setHtmlDescription("<p>" + entry.title() + ".</p><p>" + details(id) + "</p>");
            rule.setDebtRemediationFunction(rule.debtRemediationFunctions().constantPerIssue("10min"));
            if (COMPLEX.equals(id)) {
                rule.createParam("threshold").setType(RuleParamType.INTEGER)
                    .setDescription("Maximum cognitive complexity per function.")
                    .setDefaultValue(Integer.toString(LIMIT));
            }
        });
        repo.done();
    }

    private static String details(String id) {
        return switch (id) {
            case COMPLEX -> "Nested decisions increase the cost of following a function. Extract a helper or use early returns.";
            case "debug_call" -> "A dbg call can print internal values. Remove it or use the application's logging policy.";
            case "dead_code" -> "Verify entry points with <code>blood lint --dead</code> before removing unreachable code.";
            case "compiler_error" -> "Run <code>blood check --all-errors</code> and fix the first reported cause.";
            default -> "Inspect the <code>" + id + "</code> diagnostic and suggested change from <code>blood lint</code>. Run the tests after applying it.";
        };
    }
}
