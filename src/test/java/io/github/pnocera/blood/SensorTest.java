package io.github.pnocera.blood;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sonar.api.Plugin;
import org.sonar.api.batch.fs.InputFile;
import org.sonar.api.batch.fs.TextRange;
import org.sonar.api.batch.rule.ActiveRule;
import org.sonar.api.batch.sensor.SensorContext;
import org.sonar.api.batch.sensor.SensorDescriptor;
import org.sonar.api.batch.sensor.issue.NewIssue;
import org.sonar.api.measures.FileLinesContextFactory;
import org.sonar.api.rule.RuleKey;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class SensorTest {
    @TempDir Path root;
    private final SensorContext context = mock(SensorContext.class, RETURNS_DEEP_STUBS);
    private final InputFile file = mock(InputFile.class);
    private final FileLinesContextFactory lines = mock(FileLinesContextFactory.class, RETURNS_DEEP_STUBS);
    private final BloodSensor sensor = new BloodSensor(lines);

    @BeforeEach
    void configure() throws IOException {
        var fs = context.fileSystem();
        when(fs.baseDir()).thenReturn(root.toFile());
        when(fs.inputFiles(any())).thenReturn(List.of(file));
        when(file.path()).thenReturn(root.resolve("main.blood"));
        when(file.lines()).thenReturn(2);
        when(file.type()).thenReturn(InputFile.Type.MAIN);
        when(file.contents()).thenReturn("pub fn f() { if true { dbg(1) } }\nf()");
        when(file.newRange(anyInt(), anyInt(), anyInt(), anyInt())).thenReturn(mock(TextRange.class));
        when(context.config().getStringArray(BloodPlugin.REPORTS)).thenReturn(new String[]{"lint.json"});
        Files.writeString(root.resolve("lint.json"), """
            {"findings":[{"rule":"unused_local","span":{"file":"main.blood","line":1},"message":"unused"}]}
            """);
    }

    @Test
    void publishesOnlyActiveRulesAndHonorsThreshold() {
        var active = mock(ActiveRule.class);
        when(active.param("threshold")).thenReturn("0");
        var rules = context.activeRules();
        when(rules.find(any())).thenReturn(active);
        when(rules.find(RuleKey.of("blood","debug_call"))).thenReturn(null);
        var issue = mock(NewIssue.class, RETURNS_DEEP_STUBS);
        when(context.newIssue()).thenReturn(issue);
        sensor.execute(context);
        verify(issue).forRule(RuleKey.of("blood", "unused_local"));
        verify(issue).forRule(RuleKey.of("blood", Rules.COMPLEX));
        verify(issue, never()).forRule(RuleKey.of("blood", "debug_call"));
        verify(context).newCpdTokens();
        verify(context).newHighlighting();
        verify(lines).createFor(file);
    }

    @Test
    void skipsMetricsOnTests() {
        when(file.type()).thenReturn(InputFile.Type.TEST);
        sensor.execute(context);
        verifyNoInteractions(lines);
        verify(context).newHighlighting();
    }

    @Test
    void reportsStaleLinesAtProjectLevelAndRejectsMissingReports() throws IOException {
        when(file.lines()).thenReturn(0);
        sensor.execute(context);
        verify(context).project();
        Files.delete(root.resolve("lint.json"));
        assertThrows(UncheckedIOException.class, () -> sensor.execute(context));
    }

    @Test
    void registersAndStopsOnCancellation() {
        new BloodPlugin().define(mock(Plugin.Context.class));
        sensor.describe(mock(SensorDescriptor.class, RETURNS_SELF));
        when(context.isCancelled()).thenReturn(true);
        sensor.execute(context);
        verifyNoInteractions(file);
    }

    @Test
    void checksProcessResult() {
        assertTrue(BloodCompiler.decode(0, "{\"findings\":[]}").isEmpty());
        assertThrows(IllegalStateException.class, () -> BloodCompiler.decode(1, "{\"findings\":[]}"));
        assertThrows(IllegalStateException.class, () -> BloodCompiler.decode(2, ""));
        Path relative = Path.of("blood");
        assertThrows(IllegalArgumentException.class, () -> BloodCompiler.run(relative, root, root));
    }

    @Test
    void skipsFilesOutsideScannerScope() throws IOException {
        Files.writeString(root.resolve("lint.json"), """
            {"findings":[{"rule":"unused_local","span":{"file":"vendor/x.blood","line":2},"message":"unused"}]}
            """);
        sensor.execute(context);
        verify(context, never()).project();
        verify(context.newIssue(), never()).forRule(RuleKey.of("blood", "unused_local"));
    }
}
