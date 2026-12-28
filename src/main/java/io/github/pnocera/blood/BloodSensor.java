package io.github.pnocera.blood;

import io.github.pnocera.blood.Lexer.Token;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.LoggerFactory;
import org.sonar.api.batch.fs.InputComponent;
import org.sonar.api.batch.fs.InputFile;
import org.sonar.api.batch.fs.TextRange;
import org.sonar.api.batch.sensor.Sensor;
import org.sonar.api.batch.sensor.SensorContext;
import org.sonar.api.batch.sensor.SensorDescriptor;
import org.sonar.api.measures.CoreMetrics;
import org.sonar.api.measures.FileLinesContextFactory;
import org.sonar.api.measures.Metric;
import org.sonar.api.rule.RuleKey;

public final class BloodSensor implements Sensor {
    private final FileLinesContextFactory lineFactory;

    public BloodSensor(FileLinesContextFactory lineFactory) {
        this.lineFactory = lineFactory;
    }

    @Override
    public void describe(SensorDescriptor descriptor) {
        descriptor.name("Blood source and compiler diagnostics").onlyOnLanguage(BloodPlugin.KEY);
    }

    @Override
    public void execute(SensorContext context) {
        var fs = context.fileSystem();
        Map<Path, InputFile> files = new HashMap<>();
        try {
            for (InputFile file : fs.inputFiles(fs.predicates().hasLanguage(BloodPlugin.KEY))) {
                if (context.isCancelled()) {
                    return;
                }
                files.put(file.path().toAbsolutePath().normalize(), file);
                analyze(context, file);
            }
            importReports(context, files, fs.baseDir().toPath().toAbsolutePath().normalize());
        } catch (IOException ex) {
            throw new UncheckedIOException("Cannot read Blood source or report", ex);
        }
    }

    private static void importReports(SensorContext context, Map<Path, InputFile> files, Path base) throws IOException {
        Set<Diagnostics.Finding> findings = new HashSet<>();
        String[] reports = context.config().getStringArray(BloodPlugin.REPORTS);
        String cli = System.getenv("SONAR_BLOOD_CLI");
        if (reports.length == 0 && cli != null && !cli.isBlank()) {
            findings.addAll(BloodCompiler.run(Path.of(cli), base, context.fileSystem().workDir().toPath()));
        }
        for (String report : reports) {
            findings.addAll(Diagnostics.parse(Files.readString(base.resolve(report).normalize())));
        }
        for (var finding : findings) {
            InputFile file = files.get(base.resolve(finding.file()).normalize());
            if (file == null && !finding.file().isBlank()) {
                LoggerFactory.getLogger(BloodSensor.class).warn("Skipping unindexed Blood source {}", finding.file());
                continue;
            }
            if (file == null || finding.line() < 1 || finding.line() > file.lines()) {
                String location = finding.file().isEmpty() ? "" : finding.file() + ":" + finding.line() + " ";
                issue(context, context.project(), finding.rule(), null, location + finding.message());
                continue;
            }
            issue(context, file, finding.rule(), file.selectLine(finding.line()), finding.message());
        }
    }

    private void analyze(SensorContext context, InputFile file) throws IOException {
        var tokens = new Lexer(file.contents()).tokens();
        var data = new Analysis(tokens);
        boolean main = file.type() == InputFile.Type.MAIN;
        publishTokens(context, file, tokens, main);
        var symbols = context.newSymbolTable().onFile(file);
        data.references.forEach((name, refs) -> {
            var symbol = symbols.newSymbol(range(file, name));
            refs.forEach(ref -> symbol.newReference(range(file, ref)));
        });
        symbols.save();
        if (main) {
            metrics(context, file, data);
            checks(context, file, data);
        }
    }

    private static void publishTokens(SensorContext context, InputFile file, List<Token> tokens, boolean main) {
        var highlight = context.newHighlighting().onFile(file);
        var cpd = context.newCpdTokens().onFile(file);
        for (var token : tokens) {
            if (token.style() != null) {
                highlight.highlight(range(file, token), token.style());
            }
            if (main && !token.comment()) {
                cpd.addToken(range(file, token), token.normalized());
            }
        }
        highlight.save();
        if (main) {
            cpd.save();
        }
    }

    private static TextRange range(InputFile file, Token token) {
        return file.newRange(token.line(), token.column(), token.endLine(), token.endColumn());
    }

    private void metrics(SensorContext context, InputFile file, Analysis data) {
        measure(context, file, CoreMetrics.NCLOC, data.code.size());
        measure(context, file, CoreMetrics.COMMENT_LINES, data.comments.size());
        measure(context, file, CoreMetrics.FUNCTIONS, data.functions.size());
        measure(context, file, CoreMetrics.COMPLEXITY, data.complexity);
        measure(context, file, CoreMetrics.COGNITIVE_COMPLEXITY, data.cognitive);
        var lines = lineFactory.createFor(file);
        data.code.forEach(n -> lines.setIntValue(CoreMetrics.NCLOC_DATA_KEY, n, 1));
        if (context.config().hasKey("sonar.coverageReportPaths")) {
            data.executable.forEach(n -> lines.setIntValue(CoreMetrics.EXECUTABLE_LINES_DATA_KEY, n, 1));
        }
        lines.save();
    }

    private static void measure(SensorContext context, InputFile file, Metric<Integer> metric, int value) {
        context.<Integer>newMeasure().on(file).forMetric(metric).withValue(value).save();
    }

    private static void checks(SensorContext context, InputFile file, Analysis data) {
        data.debug.forEach(token -> issue(context, file, "debug_call", range(file, token), "Remove this dbg call."));
        var active = context.activeRules().find(RuleKey.of(BloodPlugin.KEY, Rules.COMPLEX));
        if (active == null) {
            return;
        }
        String setting = active.param("threshold");
        int limit = setting == null ? Rules.LIMIT : Integer.parseInt(setting);
        for (var fn : data.functions) {
            if (fn.score() > limit) {
                issue(context, file, Rules.COMPLEX, range(file, fn.name()),
                    "Reduce cognitive complexity from " + fn.score() + " to " + limit + " or less.");
            }
        }
    }

    private static void issue(SensorContext context, InputComponent component, String id, TextRange range, String message) {
        var key = RuleKey.of(BloodPlugin.KEY, id);
        if (context.activeRules().find(key) != null) {
            var issue = context.newIssue().forRule(key);
            var location = issue.newLocation().on(component).message(message);
            if (range != null) {
                location.at(range);
            }
            issue.at(location).save();
        }
    }
}
