![sonar-blood, dripping red lettering above an animated sonar pulse from SCAN to PASS](assets/banner.svg)

# sonar-blood

Blood support for SonarQube Community Build. Tested with **26.10.0.133078**, SonarScanner CLI **8.1.0** and Blood **0.0.23**. This is an independent server plugin. It does not require SonarLint or a custom scanner build.

## Install

Build with Maven 3.9 and a JDK (tested with JDK 25, Java 17 bytecode).

```sh
mvn clean verify
```

Copy `target/sonar-blood-1.0.0.jar` into the server's `extensions/plugins/` directory, keeping just one version. Restart SonarQube. Check that **Blood** appears under Languages and **Blood Way** under Quality Profiles. To roll back, remove this JAR, restore the previous one if applicable, and restart. Test upgrades on a disposable instance first.

## Analyze

Run the scanner from the Blood package or workspace root. Set the normal `SONAR_HOST_URL` and `SONAR_TOKEN` environment variables. A minimal `sonar-project.properties` is

```properties
sonar.projectKey=blood-example
sonar.sources=.
sonar.exclusions=**/.blood/**,**/target/**
sonar.sourceEncoding=UTF-8
sonar.qualitygate.wait=true
```

Choose one source of semantic diagnostics.

**Run Blood in the scanner** on trusted checkouts with a writable Blood store. Point the scanner to an absolute executable inside its own environment.

```sh
SONAR_BLOOD_CLI="$(command -v blood)" sonar-scanner
```

The sensor runs `blood lint --json --all-errors --dead` once per analyzed module. This command first checks the program. A rejected program yields compiler errors and may prevent lint from running. Blood may sync edits into its store. The sensor never asks it to fix code. It accepts a nonzero diagnostic exit only when the compiler supplies findings. A missing executable, timeout (five minutes) or unusable report fails the analysis.

**Import reports** when the compiler runs in a separate environment. For example, from the same workspace root and revision as the scanner

```sh
set -eu
mkdir -p target
blood lint --json --all-errors --dead > target/blood.json || {
  status=$?
  [ "$status" = 1 ] || exit "$status"
  jq -e '((.findings // []) + (.diagnostics // []) + (.dead.dead // [])) | length > 0' target/blood.json >/dev/null
}
sonar-scanner -Dsonar.blood.reports=target/blood.json
```

Explicit reports take precedence over direct execution. The property also accepts comma-separated paths, including `blood check --json --all-errors` output. Source paths in all reports must be indexed and relative to the analysis root or absolute in the scanner. The scanner logs and skips files outside its index. Diagnostics without a path or with a stale line on an indexed file become project issues. Use one scan per package if independent packages report paths relative to different directories. Only import reports generated for the current checkout. Retain the normal compiler and test gates in CI.

Without either option the plugin applies source-only checks and metrics. Confirm **Blood Way** and **Blood source and compiler diagnostics** in the scanner log. Confirm actual measures and issue locations in the dashboard, especially on the first scan, when a new-code quality gate may have no baseline.

## Scope

- The [rule catalog](src/main/resources/rules.txt) contains 61 active Blood lint rules plus compiler errors, future lint codes, dead definitions, debug calls and cognitive complexity. Copy **Blood Way** to adjust activation or the per-function `threshold` (default 15). Lint configuration in Blood still determines which findings it emits.
- Diagnostics attach to source lines. Direct debug calls and complexity issues point to tokens. String and comment text is excluded from source-only checks. Inline test blocks do not contribute to production function complexity.
- The scanner publishes syntax highlighting, unambiguous same-file function references, code and comment lines, functions, executable lines (when coverage is configured) and duplication tokens. CPD ignores comments and normalizes string literals. Standard Sonar CPD thresholds apply.
- Complexity is a lexical estimate. A function contributes one cyclomatic point plus control constructs and logical operators. Cognitive scoring adds nesting, alternatives and runs of logical operators. Match counts as one decision. Interpolation contents and indirect dispatch are outside this source analysis. The compiler supplies semantic diagnostics. There is no separate interprocedural security engine.
- Pass [generic coverage XML](https://docs.sonarsource.com/sonarqube-community-build/analyzing-source-code/test-coverage/generic-test-data) to `sonar.coverageReportPaths`. The plugin does not infer executed lines from a passing test count. Blood 0.0.23 has no native coverage flag in `blood test --help`.

## Verify

```sh
BLOOD_TEST_CLI="$(command -v blood)" mvn clean verify
```

This enables the integration test against a real compiler. Without that variable the compiler test is skipped. JaCoCo results are under `target/site/jacoco/`. See [the server test procedure](TESTING.md) to verify scanner and server behavior.

## License

[MIT](LICENSE)
