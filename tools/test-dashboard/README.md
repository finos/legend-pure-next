# Test dashboard

One page over every test result in the repository. `build.mjs` renders each report under
`test-results/` into `test-results/dashboard.html`, a self-contained file you can open from disk.

```bash
bazel test //...                                 # run the suites (each writes its report among its test outputs)
bazel run //:dashboard                           # gather the last run's reports and render the dashboard
tools/test-dashboard/build.mjs --results <dir> --out <file>
```

`bazel run //:dashboard` runs `tools/bazel/collect-reports.mjs` over the tests the workspace has (Bazel keeps the logs
of a test it no longer has), which replaces its previous collection, then `build.mjs`. A test that ran with no
report of its own (a PDB comparison, a registry check, a usage example) is a `checks` report of one case; the
reports several tests write at one path are one report; a module with no suite reports
0/0 on each host, and a suite a host cannot run reports why (`"notApplicable": "<reason>"`, no case): the board shows
n/a, with the reason on hover. The report of a manual test, which `bazel test //...` leaves out, says so
(`"manual": true`), and the page tags it. Every report names the tests that wrote it (`"targets"`): the `>_` of a box or of
a row of Suites shows the `bazel test` command that runs them, and copies it on a click.

On GitHub, every test job in `.github/workflows/build.yml` converts its JUnit XML and uploads its
`test-results/` as a `dashboard-reports-*` artifact. `publish-gallery` merges them, renders the
dashboard and publishes it to GitHub Pages as `dashboard.html`, next to the translation galleries
(on push to main only, and also when a suite failed).

History carries over between deploys through the site itself: `publish-gallery` downloads the published
`history.json` and `builds.json` (the build step times recorded before Bazel, kept as published through
`merge-builds.mjs`), renders the dashboard (which appends this run's snapshot to `history.json`, latest 60
kept) and publishes both files next to `dashboard.html`. A first deploy, or a reset site, starts them fresh.

The PCT runs that have a translation gallery link to it under their board cell: the Java and JavaScript
translation adapters and Truffle JIT (the Truffle AST gallery). Locally the links point at the galleries
built under `pure/modules/translation/*/build/` (when they exist); `--published` points them at `java.html`,
`javascript.html` and `truffle.html` next to the page, as on GitHub Pages.

- `tools/bazel/collect-steps.mjs` records what was built before the tests (see Before the tests below).
- `index.html` is the page: styles, markup and the script that draws the views.
- `build.mjs` collects the reports, inlines them into the page and keeps `test-results/history.json`.
- `merge-builds.mjs` merges `builds.json` files (see Build time below).
- `surefire.mjs`, called by `build.mjs`, imports JUnit results from `test-results/junit/<module>/TEST-*.xml`,
  where `tools/bazel/collect-reports.mjs` writes those of the Bazel JUnit tests (skip it with
  `--no-surefire`).

## Reports

A test run writes one JSON file at `test-results/<kind>/<group>/<run>.json`:

```json
{ "schema": 1, "suite": "pct", "durationMs": 754,
  "cases": [ { "id": "platform::pure::functions::collection::tests::sort::testSimpleSort_Function_1__Boolean_1_",
               "status": "passed", "durationMs": 15 },
             { "id": "...", "status": "failed", "durationMs": 3,
               "error": { "message": "Assert failure ...", "stack": ["..."] } } ] }
```

| Kind | Group | Run | Written by |
|---|---|---|---|
| `spec` | the specification: `grammar`, `compiler`, `functions`, `pct`, `pdb` (archives against the Java goldens), `pdb-format` (the PDB format's `<<test.Test>>` suite: schema, reader, inflate), `pdb-writer` (the PDB writer's) | `<implementation>@<host>[+<source>]`, e.g. `pure@cli-truffle+inMemory`; the host names the CLI that runs it (`cli-bootstrap`, `cli-truffle`, `cli-truffle-native`, `cli-javascript`; `browser-javascript` is a page in Chrome), and the Java reference is plain `java` | the Pure runners, through `writeSuiteReport` in `pure/specification/runtime/test/testReport.pure` |
| `pure` | Pure code checked on each host: a library (`printer-compiled`, `printer-protocol`) or a module's `<<test.Test>>` suite (`language-java`, `language-javascript`, `translation-shared`, `translation-java`, `translation-javascript`) | `pure@<host>` | the printer corpus runners; each module's `runTests` with a report path |
| `java` | the module | the test class | JUnit |
| `javascript` | the source area | the script | Node test scripts |

Test ids are element paths for Pure tests and corpus-relative paths for fixtures, so the same test
lines up across hosts in the specification matrix.

A failed case with `"todo": "<reason>"` or `"known": "<reason>"` is an expected failure: the module lists it in its
`expected-failures.json`, and `tools/bazel/expected-failures.mjs` writes the reason in the report. One **to do** is
missing or broken and is to be fixed; a **known** one is so on purpose, and stays. Both are counted apart from the
failures, and neither turns its run red.

Optional report fields: `recordedAt` (ISO time the results were produced; defaults to the file's
modification time), `source` (where the results came from) and `producer` (the tool that wrote the
file).

`bazel run //:dashboard` removes every report under `test-results/`, the JUnit XML in `test-results/junit/` included,
before collecting, so nothing outlives the Bazel logs it came from. `history.json` and `builds.json` stay.

## JUnit results

`surefire.mjs` writes one `java/<module>/<class>.json` per test class, and turns the classes that
run a specification corpus into specification runs:

| JUnit class | Specification run |
|---|---|
| `PureToJsonRoundtripTest` + `GrammarErrorTest` | `spec/grammar/java` |
| `TestPCT` | `spec/pct/java` |
| `CompilerCompiledGraphTest` + `CompilerErrorTest` | `spec/compiler/java` |
| `CompilerCompiledGraphPdbRoundTripTest` | `spec/pdb/java` |

`collect-reports.mjs` names each case in the style of `usePhrasedTestCaseMethodName`, so a parameterized or
dynamic test is recorded under its display name: the corpus path or Pure element path, the same id the Pure
runners report. Only those generated
tests go into a specification run; plain `@Test` methods stay in the class report.

Its reports carry `"producer": "surefire"`. Each import deletes the previous import's reports first and
never overwrites a report another producer wrote.

## What the page does with them

- **Board** has two parts, as CI has two kinds of job per platform, and every grid has the same technology columns.
  **Specification**: platform conformance (`spec` runs filed as `spec/<specification>/`, and the specification's
  printers, which report as `pure` runs), then what is built on the platform and runs with it: the extensions and the legacy
  bridge (`spec` runs filed as `spec/<owner>/<suite>/`, one grid each, with the columns that report on them).
  **Modules**: each module of `pure/modules` on each host (its `pure` report, or its specification suites when it has
  some: `spec/relation/<suite>/`). The grid follows the tree of `pure/modules`: a folder is a heading, its modules sit under it. Which owner is an extension, the legacy bridge or a module is `OWNERS` in
  `index.html`; an owner it does not list shows in the conformance grid. Runs are grouped by technology (Bootstrap, Java,
  Truffle, JavaScript). The column list lives in `TECHS` in `index.html`; a run it doesn't list still gets a column, under
  the technology its host implies.
  A column can list the specifications it applies to (a translation adapter runs only PCT); the grid shows the rest as "n/a" unless a report exists anyway.
  Each cell shows the result, passed over run, and how long its tests took, "of" how long it all took when that is well
  above (by 2 s, and by half): a run also starts its platform, and the in-memory ones compile the sources first. The collector
  takes that time from Bazel (`wholeMs`, in whole seconds).
- **Failures** are grouped by cause: the first line of the error message with element paths,
  resource locations, quoted values and numbers blanked out. The failures to do come after, then the known ones, by reason.
- **Trends** start with **Build time** (the steps recorded before Bazel): one stacked bar per command that ran heavy build steps, then a table giving each step
  a sparkline, its latest and median duration, and the latest against the median of earlier runs (coloured beyond 10% and 200 ms).
  Below, the kind cards and **Test execution time** chart `history.json`, one snapshot per build whose results differ from the last.
  Each snapshot keeps per-kind totals and every report's duration, test and failure counts.

## Before the tests

The end of the Board gives what the build prepares for the tests, which no run's time has: compiling Pure, generating code,
compiling Java, the native image, by platform. `collect-steps.mjs` reads it from the profiles Bazel keeps of its last
commands, into `test-results/preparation.json`: each step with the time its program last ran, without its wait for a
processor. A step taken from a cache keeps the time recorded before. Give the profile of a run that wrote its own elsewhere:
`bazel run //:dashboard -- <file>`. GitHub does not record it: the published page has no such part.

## Build time

Before Bazel, the heavy build steps recorded their duration into `builds.json` (`bootstrap/maven-*`,
`bootstrap/compiler-pdb`, `truffle/maven-*`, `truffle/native-image`, `modules/pdbs`, `javascript/generate`). The
published history is kept and still charted (`STEPS` in `index.html`); nothing records new steps. Bazel reports its
own timings (`bazel test` prints each test's, and `--profile` writes the build's).
