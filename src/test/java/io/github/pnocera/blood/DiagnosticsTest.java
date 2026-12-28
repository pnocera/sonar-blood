package io.github.pnocera.blood;

import org.junit.jupiter.api.Test;
import org.sonar.api.config.Configuration;
import static org.mockito.Mockito.*;
import org.sonar.api.server.profile.BuiltInQualityProfilesDefinition;
import org.sonar.api.server.rule.RulesDefinition;
import static org.junit.jupiter.api.Assertions.*;

class DiagnosticsTest {
    @Test
    void registersRulesAndDefaultProfile() {
        var context = new RulesDefinition.Context();
        new Rules().define(context);
        var repo = context.repository("blood");
        assertEquals(66, repo.rules().size());
        assertEquals("15", repo.rule(Rules.COMPLEX).param("threshold").defaultValue());
        var profiles = new BuiltInQualityProfilesDefinition.Context();
        new BloodPlugin.Profile().define(profiles);
        var profile = profiles.profile("blood", "Blood Way");
        assertTrue(profile.isDefault());
        assertEquals(repo.rules().size(), profile.rules().size());
        var config = mock(Configuration.class);
        when(config.getStringArray(BloodPlugin.SUFFIXES)).thenReturn(new String[0], new String[]{".alt"});
        var language = new BloodPlugin.Language(config);
        assertArrayEquals(new String[]{".blood"}, language.getFileSuffixes());
        assertArrayEquals(new String[]{".alt"}, language.getFileSuffixes());
    }

    @Test
    void readsCompilerErrorsWithSpacesAndContext() {
        String report = """
            {"ok":false,"diagnostics":["[check] rejected type_mismatch: unexpected token at end of input\\n --> my dir/a.blood:7:2"]}
            """;
        var first = Diagnostics.parse(report).iterator().next();
        assertEquals("compiler_error", first.rule());
        assertEquals(7, first.line());
        assertEquals("my dir/a.blood", first.file());
        assertFalse(first.message().contains("-->"));
    }

    @Test
    void handlesWarningsWithoutDuplicatingTheDiagnosticView() {
        var issues = Diagnostics.parse("""
            {"findings":[{"rule":"unused_local","span":{"file":"a.blood","line":3},
              "message":"unused","suggestion":"remove"}],"diagnostics":["ignored mirror"],
              "dead":{"dead":[{"name":"foo","file":"a.blood","line":10}],"test_only":[]}}
            """);
        assertEquals(2, issues.size());
        assertTrue(issues.contains(new Diagnostics.Finding("unused_local", "a.blood", 3, "unused — remove")));
        assertTrue(issues.stream().anyMatch(i -> i.rule().equals("dead_code")));
    }

    @Test
    void routesUnknownRulesAndAcceptsCleanReports() {
        var issues = Diagnostics.parse("""
            {"diagnostics":[{"stage":"lint","code":"new_rule","span":{"file":"a.blood","line":1},"message":"review"}]}
            """);
        assertEquals("lint_finding", issues.iterator().next().rule());
        assertTrue(Diagnostics.parse("{\"ok\":true,\"diagnostics\":[]}").isEmpty());
    }

    @Test
    void failsForUnusableReports() {
        for (String invalid : new String[]{"{}", "{\"ok\":false,\"diagnostics\":[]}"}) {
            assertThrows(IllegalArgumentException.class, () -> Diagnostics.parse(invalid));
        }
    }

    @Test
    void keepsErrorsWithoutSourceLocations() {
        var issues = Diagnostics.parse("""
            {"diagnostics":["fatal",{"stage":"lint","code":"unused_local","span":null,"message":"unused"}]}
            """);
        assertEquals(2, issues.size());
        assertTrue(issues.stream().allMatch(f -> f.file().isEmpty()));
    }
}
