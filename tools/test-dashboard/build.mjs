#!/usr/bin/env node
// Copyright 2026 Goldman Sachs
// ©2026 JP Morgan Chase & Co. All rights reserved.
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

// tools/test-dashboard/build.mjs - renders every test report under test-results/ into one
// self-contained page, test-results/dashboard.html (see README.md).
//
// Reports are one JSON file per suite run at test-results/<kind>/<group>/<run>.json, written by
// the Pure runners (pure/specification/runtime/test/testReport.pure):
//   { "schema": 1, "suite": "pct", "durationMs": 754,
//     "cases": [ { "id": "...", "status": "passed" | "failed" | "skipped", "durationMs": 15,
//                  "error": { "message": "...", "stack": ["..."] }, "todo" or "known": "why it is expected to fail" } ] }
//
// Each build also appends a summary snapshot to test-results/history.json when the results
// changed since the previous one; the Trends view charts those snapshots.
//
// JUnit results are imported first, from the XML collect-reports.mjs writes in the surefire layout (surefire.mjs).
//
// Usage: tools/test-dashboard/build.mjs [--results <dir>] [--out <file>] [--no-surefire] [--published]   (or: bazel run //:dashboard)
//   --published: the page sits next to the galleries on the published site (java.html, javascript.html, truffle.html).

import { createHash } from "node:crypto";
import { execFileSync } from "node:child_process";
import { existsSync, mkdirSync, readFileSync, readdirSync, statSync, writeFileSync } from "node:fs";
import { dirname, join, relative, resolve, sep } from "node:path";
import { fileURLToPath } from "node:url";
import { importSurefire } from "./surefire.mjs";

const HISTORY_LIMIT = 60;
const PLACEHOLDER = "__DASHBOARD_DATA__";
const toolDir = dirname(fileURLToPath(import.meta.url));
const repoRoot = resolve(toolDir, "..", "..");

function option(name, fallback) {
  const i = process.argv.indexOf(name);
  return i >= 0 && process.argv[i + 1] ? resolve(process.argv[i + 1]) : fallback;
}
const resultsDir = option("--results", join(repoRoot, "test-results"));
const outFile = option("--out", join(resultsDir, "dashboard.html"));
const historyFile = join(resultsDir, "history.json");
// The translation galleries a PCT run links to: [run, gallery built in the repository, its name on the published site].
//
// A gallery belongs to the PLATFORM RUN of whichever host renders it, so all
// three hang off their backend's own platform column rather than off a variant
// beside it. Each is rendered by that platform's runtime: the Java gallery by
// the Java platform, the javascript translation module's by `pure-js`, the
// truffle one by `pure-truffle` — the gallery's package says which module
// owns it, not which host runs it.
const GALLERIES = [
  // Each gallery is rendered by, and lands in, the platform whose host supplies its pass/fail column.
  ["java@platform", "platforms/java/build/java-platform-gallery.html", "java.html"],
  ["pure@cli-javascript", "platforms/javascript/build/javascript-translation-gallery.html", "javascript.html"],
  ["pure@cli-truffle", "platforms/truffle/build/truffle-translation-gallery.html", "truffle.html"]
];
// Heavy build steps, as recorded before Bazel (builds.json, kept as published).
const buildsFile = join(resultsDir, "builds.json");

function walk(dir) {
  return readdirSync(dir, { withFileTypes: true }).flatMap(e => e.isDirectory() ? walk(join(dir, e.name)) : [join(dir, e.name)]);
}

// Reports sit at least one directory deep (<kind>/.../<run>.json); top-level files such as
// history.json are not reports.
function readReports() {
  if (!existsSync(resultsDir)) return [];
  return walk(resultsDir)
    .filter(file => file.endsWith(".json") && relative(resultsDir, file).includes(sep))
    .sort()
    .flatMap(file => {
      const path = relative(resultsDir, file).split(sep).join("/").replace(/\.json$/, "");
      try {
        const report = JSON.parse(readFileSync(file, "utf8"));
        if (report.schema !== 1 || !Array.isArray(report.cases)) throw new Error("expected schema 1 with a cases array");
        const recordedAt = report.recordedAt ?? statSync(file).mtime.toISOString();
        return [{ path, suite: report.suite ?? "", durationMs: report.durationMs ?? 0, ...(report.wholeMs === undefined ? {} : { wholeMs: report.wholeMs }), recordedAt, cases: report.cases, targets: report.targets ?? [], ...(report.manual ? { manual: true } : {}), ...(report.notApplicable ? { notApplicable: report.notApplicable } : {}) }];
      } catch (e) {
        console.warn(`skipped ${relative(process.cwd(), file)}: ${e.message}`);
        return [];
      }
    });
}

// The legacy modules in the order of their dependencies, as their module.json files say: each after those it is built on,
// the ones built on as many levels by name.
function legacyModules() {
  const dirs = ["pure/legacy/platform", "pure/legacy/loader/test", ...(existsSync(join(repoRoot, "pure/legacy/modules"))
    ? readdirSync(join(repoRoot, "pure/legacy/modules")).map(name => `pure/legacy/modules/${name}`) : [])];
  const dependencies = Object.fromEntries(dirs.map(dir => join(repoRoot, dir, "module.json")).filter(existsSync)
    .map(file => JSON.parse(readFileSync(file, "utf8"))).map(m => [m.name, m.dependencies ?? []]));
  const level = name => 1 + Math.max(-1, ...dependencies[name].filter(d => dependencies[d]).map(level));
  return Object.keys(dependencies).sort((a, b) => level(a) - level(b) || a.localeCompare(b));
}

function git(...args) {
  try {
    return execFileSync("git", args, { cwd: repoRoot, encoding: "utf8", stdio: ["ignore", "pipe", "ignore"] }).trim();
  } catch {
    return null;
  }
}

// An expected failure (tools/bazel/expected-failures.mjs), to do or known, is counted apart: only the others are failures.
const failedStatus = c => c.status !== "passed" && c.status !== "skipped";
const isKnown = c => failedStatus(c) && !!c.known;
const isTodo = c => failedStatus(c) && !!c.todo;
const isFailed = c => failedStatus(c) && !c.known && !c.todo;

function snapshotOf(reports, meta) {
  const kinds = {};
  // Per report, so the Trends view can chart each run's execution time.
  const runs = {};
  for (const r of reports) {
    runs[r.path] = { tests: r.cases.length, failed: r.cases.filter(isFailed).length, durationMs: r.durationMs };
    const k = kinds[r.path.split("/")[0]] ??= { tests: 0, failed: 0, todo: 0, known: 0, skipped: 0, durationMs: 0 };
    k.tests += r.cases.length;
    k.failed += r.cases.filter(isFailed).length;
    k.todo += r.cases.filter(isTodo).length;
    k.known += r.cases.filter(isKnown).length;
    k.skipped += r.cases.filter(c => c.status === "skipped").length;
    k.durationMs += r.durationMs;
  }
  // Durations are part of the fingerprint: re-rendering the same reports adds nothing, re-running the tests does.
  const fingerprint = createHash("sha1").update(JSON.stringify(reports.map(r => [r.path, r.durationMs, r.cases.map(c => [c.id, c.status, ...(isKnown(c) ? ["known"] : isTodo(c) ? ["todo"] : [])])]))).digest("hex");
  return { at: meta.generatedAt, commit: meta.commit, dirty: meta.dirty, fingerprint, kinds, runs };
}

function updateHistory(snapshot) {
  let snapshots = [];
  try {
    snapshots = JSON.parse(readFileSync(historyFile, "utf8")).snapshots ?? [];
  } catch {
    // no history yet
  }
  const last = snapshots.at(-1);
  if (last?.fingerprint !== snapshot.fingerprint) snapshots.push(snapshot);
  // Same results, recorded before snapshots carried per-run durations: upgrade it in place.
  else if (!last.runs) snapshots[snapshots.length - 1] = snapshot;
  snapshots = snapshots.slice(-HISTORY_LIMIT);
  writeFileSync(historyFile, JSON.stringify({ schema: 1, snapshots }, null, 2) + "\n");
  return snapshots;
}

if (!process.argv.includes("--no-surefire")) {
  const imported = importSurefire(repoRoot, resultsDir);
  console.log(`imported ${imported.classes} JUnit classes from surefire, ${imported.specs.length} as specification runs`);
  for (const path of imported.kept) console.warn(`kept ${path}.json: it was written by another producer`);
}
const collected = readReports();
// A suite a platform cannot run reports why, and no case: a cell of the board, not a report.
const reports = collected.filter(r => !r.notApplicable);
const notApplicable = Object.fromEntries(collected.filter(r => r.notApplicable).map(r => [r.path, r.notApplicable]));
const meta = {
  branch: git("rev-parse", "--abbrev-ref", "HEAD"),
  commit: git("rev-parse", "--short", "HEAD"),
  dirty: (git("status", "--porcelain") ?? "") !== "",
  generatedAt: new Date().toISOString()
};
const history = reports.length ? updateHistory(snapshotOf(reports, meta)) : [];
let builds = [];
try {
  builds = JSON.parse(readFileSync(buildsFile, "utf8")).steps ?? [];
} catch {
  // no build steps recorded yet
}

// What was built before the tests (tools/bazel/collect-steps.mjs); none on a machine that did not record it.
const preparationFile = join(resultsDir, "preparation.json");
const preparation = existsSync(preparationFile) ? JSON.parse(readFileSync(preparationFile, "utf8")).steps : [];

const pieces = readFileSync(join(toolDir, "index.html"), "utf8").split(PLACEHOLDER);
if (pieces.length !== 2) throw new Error(`index.html must contain ${PLACEHOLDER} exactly once`);
// "<" is escaped so no report text (say, an error message quoting "</script>") can end the data block early.
// Links only to galleries that exist: next to the page when published, in the repository otherwise.
const published = process.argv.includes("--published");
const galleries = Object.fromEntries(GALLERIES.flatMap(([run, built, site]) => {
  const target = published ? join(dirname(outFile), site) : join(repoRoot, built);
  return existsSync(target) ? [[run, relative(dirname(outFile), target).split(sep).join("/")]] : [];
}));
const data = JSON.stringify({ meta, reports, notApplicable, history, builds, preparation, galleries, legacyModules: legacyModules() }).replace(/</g, "\\u003c");
mkdirSync(dirname(outFile), { recursive: true });
writeFileSync(outFile, pieces[0] + data + pieces[1]);

const tests = reports.reduce((a, r) => a + r.cases.length, 0);
const failed = reports.reduce((a, r) => a + r.cases.filter(isFailed).length, 0);
const todo = reports.reduce((a, r) => a + r.cases.filter(isTodo).length, 0);
const known = reports.reduce((a, r) => a + r.cases.filter(isKnown).length, 0);
console.log(`wrote ${relative(process.cwd(), outFile)}: ${reports.length} reports, ${tests} tests, ${failed} failed, ${todo} to do, ${known} known`);
