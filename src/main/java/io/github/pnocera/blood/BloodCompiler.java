package io.github.pnocera.blood;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.TimeUnit;

final class BloodCompiler {
    private BloodCompiler() {}

    // Only the scanner operator can opt into execution. Never resolve a binary from project properties.
    static Set<Diagnostics.Finding> run(Path binary, Path base, Path work) throws IOException {
        if (!binary.isAbsolute() || !Files.isRegularFile(binary) || !Files.isExecutable(binary)) {
            throw new IllegalArgumentException("SONAR_BLOOD_CLI must point to an absolute Blood executable");
        }
        Path report = Files.createTempFile(work, "blood-", ".json");
        try {
            var builder = new ProcessBuilder(binary.toString(), "lint", "--json", "--all-errors", "--dead")
                .directory(base.toFile()).redirectOutput(report.toFile()).redirectError(ProcessBuilder.Redirect.INHERIT);
            builder.environment().remove("SONAR_TOKEN");
            builder.environment().remove("SONAR_SCANNER_JSON_PARAMS");
            int status = waitFor(builder.start());
            return decode(status, Files.readString(report));
        } finally {
            Files.deleteIfExists(report);
        }
    }

    private static int waitFor(Process process) {
        try {
            if (!process.waitFor(5, TimeUnit.MINUTES)) {
                throw new IllegalStateException("Blood analysis exceeded five minutes");
            }
            return process.exitValue();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Blood analysis interrupted", ex);
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }

    static Set<Diagnostics.Finding> decode(int status, String json) {
        if (status != 0 && status != 1) {
            throw new IllegalStateException("Blood process failed with status " + status);
        }
        var result = Diagnostics.parse(json);
        if (status != 0 && result.isEmpty()) {
            throw new IllegalStateException("Blood returned no usable diagnostics");
        }
        return result;
    }
}
