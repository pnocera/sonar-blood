package io.github.pnocera.blood;

import java.util.Set;
import org.junit.jupiter.api.Test;
import org.sonar.api.batch.sensor.highlighting.TypeOfText;
import static org.junit.jupiter.api.Assertions.*;

class AnalysisTest {
    private static Analysis analyze(String source) {
        return new Analysis(new Lexer(source).tokens());
    }

    @Test
    void distinguishesStringsCommentsAndCode() {
        var data = analyze("""
            /// docs
            pub fn greet() -> str {
                /* if /* dbg() */ else */
                let s = "dbg(\\"if\\")" // if true
                r"// text"
            }
            """);
        assertEquals(Set.of(1, 3), data.comments);
        assertEquals(Set.of(2, 4, 5, 6), data.code);
        assertEquals(1, data.complexity);
        assertTrue(data.debug.isEmpty());
    }

    @Test
    void handlesUtf16CrLfAndMultilineLiterals() {
        var tokens = new Lexer("\"🎉\" 123\r\n@hello \"\"\"x\ny\"\"\" r#test 'a' b\"hi\"").tokens();
        assertEquals(4, tokens.get(0).endColumn());
        assertEquals(TypeOfText.CONSTANT, tokens.get(1).style());
        assertEquals(TypeOfText.ANNOTATION, tokens.get(2).style());
        assertEquals(2, tokens.get(2).line());
        assertEquals(3, tokens.get(3).endLine());
        assertEquals("$LIT", tokens.get(3).normalized());
        assertEquals("r#test", tokens.get(4).normalized());
        assertEquals(7, tokens.size());
    }

    @Test
    void computesNestedComplexityAndRecognizesEffects() {
        var data = analyze("""
            pub fn main() needs { Host } fails { E } {
                if a && b {
                    while c { dbg(1) }
                } else { foo() }
            }
            priv fn foo() { bar.dbg() }
            test "only" { dbg(123) }
            """);
        assertEquals(5, data.complexity);
        assertEquals(5, data.cognitive);
        assertEquals(5, data.functions.get(0).score());
        assertEquals(0, data.functions.get(1).score());
        assertEquals(1, data.debug.size());
        assertEquals(3, data.debug.get(0).line());
        assertEquals(Set.of(2, 3, 4, 6), data.executable);
        assertEquals(1, data.references.get(data.functions.get(1).name()).size());
    }

    @Test
    void ignoresAmbiguousNamesAndRecoversFromBrokenSources() {
        assertTrue(analyze("fn a() {} fn a() {}").references.isEmpty());
        assertTrue(analyze("} /*").functions.isEmpty());
        assertTrue(analyze("fn x() { \"unfinished\\").functions.isEmpty());
        assertTrue(analyze("").code.isEmpty());
    }

    @Test
    void handlesNestedMethodsAndSkipsDeclarations() {
        var data = analyze("""
            extern fn log();
            struct S { pub v: u64 }
            impl T for S { fn check() { dbg(1) } }
            pub fn S.number(s: S) -> u64 { s.v }
            """);
        assertEquals(2, data.functions.size());
        assertEquals("check", data.functions.get(0).name().text());
        assertEquals("number", data.functions.get(1).name().text());
        assertEquals(1, data.debug.size());
    }

    @Test
    void countsLogicalRunsAndNestedAlternatives() {
        var data = analyze("fn f() { if a && b && c || d {} else { if e {} } }");
        assertEquals(6, data.cognitive);
        assertEquals(6, data.complexity);
    }
}
