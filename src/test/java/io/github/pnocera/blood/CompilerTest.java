package io.github.pnocera.blood;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class CompilerTest {
    @Test
    @EnabledIfEnvironmentVariable(named = "BLOOD_TEST_CLI", matches = ".+")
    void checksRealCompilerAndCleansUp(@TempDir Path root) throws IOException {
        var binary = Path.of(System.getenv("BLOOD_TEST_CLI"));
        Path work = Files.createDirectory(root.resolve("work"));
        Files.writeString(root.resolve("package.blood"), """
            Package {
                name: "sample"
                version: "0.1.0"
                entry: "sample.main"
            }
            """);
        var source = root.resolve("main.blood");
        Files.writeString(source, "namespace sample\npub fn main() -> u8 { 0 }\n");
        assertTrue(BloodCompiler.run(binary, root, work).isEmpty());
        Files.writeString(source, "namespace sample\npub fn main() -> u8 { let n: u64 = 42\n0 }\n");
        var warning = BloodCompiler.run(binary, root, work);
        assertTrue(warning.stream().anyMatch(f -> f.rule().equals("unused_local") && f.line() == 2));
        Files.writeString(source, "namespace sample\npub fn main() -> u8 { \"bad\" }\n");
        var error = BloodCompiler.run(binary, root, work).iterator().next();
        assertEquals("compiler_error", error.rule());
        assertEquals(2, error.line());
        try (var files = Files.list(work)) {
            assertEquals(0, files.count());
        }
    }
}
