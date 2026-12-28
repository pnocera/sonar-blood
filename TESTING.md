# Server acceptance test

Use an isolated SonarQube Community Build 26.10.0.133078 with the plugin installed. Use a disposable project key. The scanner should run as an unprivileged user with access to Blood 0.0.23. Keep the same server and project between scans so the first clean scan establishes a baseline.

1. Run `blood new sample`, enter the directory, and use the properties in the README. For this fixture add `sonar.inclusions=**/*.blood`. Scan using `SONAR_BLOOD_CLI`. Expect zero open issues. Check that the dashboard lists two files, that the source viewer highlights `pub fn` and that the call to `greet` references its declaration.
2. Insert the following two lines at the start of the generated `greet` body.

   ```blood
   let unused: u64 = 42
   dbg("hi")
   ```

   Append a private definition on its own line.

   ```blood
   priv fn dead() -> bool { if true { true } else { false } }
   ```

   Scan again. Verify `blood:unused_local`, `blood:debug_call` and `blood:dead_code` at the three changed lines. Expect three functions and cyclomatic complexity four. Verify a failing new-issues gate.
3. Replace `42` with `"bad"`. Save `blood check --json --all-errors` output to a report. Expect a nonzero compiler status. Scan using the report option. Verify a `blood:compiler_error` at the changed line. Lint findings may disappear while the program is invalid.
4. To check the coverage importer, use the following synthetic fixture with `-Dsonar.coverageReportPaths=coverage.xml`. For different source layout, adjust the four line numbers. Expect 50 percent coverage. These are sample hit counts, not a measurement from the compiler.

   ```xml
   <coverage version="1">
     <file path="main.blood">
       <lineToCover lineNumber="4" covered="true"/>
       <lineToCover lineNumber="5" covered="false"/>
       <lineToCover lineNumber="10" covered="true"/>
       <lineToCover lineNumber="16" covered="false"/>
     </file>
   </coverage>
   ```

5. Restore the original generated file. Regenerate reports or use direct execution. Check that all three findings and the compiler error are closed and the gate passes.
6. In a separate source-only project, create two files with differently named functions that each initialize a counter, execute the same 35 successive additions, and return the counter. Verify two duplicated blocks. Keep these files outside the compiler fixture.

For automated checks, query the server APIs `api/issues/search`, `api/measures/component`, `api/sources/lines` and `api/qualitygates/project_status` after processing has completed. Check the actual findings even if the scanner exits successfully.
