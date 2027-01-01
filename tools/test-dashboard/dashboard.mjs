#!/usr/bin/env node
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

// The test dashboard from the last test run (bazel run //:dashboard): the reports of the tests that ran
// (tools/bazel/collect-reports.mjs, into test-results/), rendered into
// test-results/dashboard.html (tools/test-dashboard/build.mjs). Both run from the source tree, which build.mjs reads
// the galleries from, with the Node Bazel runs this with.

import { execFileSync } from "node:child_process";
import { existsSync, mkdtempSync, readdirSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";

const root = process.env.BUILD_WORKSPACE_DIRECTORY;
if (!root) {
    console.error("run it with bazel run //:dashboard");
    process.exit(2);
}
const testlogs = execFileSync("bazel", ["info", "bazel-testlogs"], { cwd: root, encoding: "utf8" }).trim();
// Only the tests the workspace has: Bazel keeps the logs of a test it no longer has.
const targets = join(mkdtempSync(join(tmpdir(), "dashboard-")), "targets.txt");
writeFileSync(targets, execFileSync("bazel", ["query", "tests(//...)"], { cwd: root, encoding: "utf8" }));
const run = (script, args) => execFileSync(process.execPath, [join(root, script), ...args], { cwd: root, stdio: "inherit" });

// A collection removes only what the previous one wrote, so a report from anywhere else would stay for good and read as
// a current result. The dashboard shows what Bazel's logs hold and nothing else: every report is removed first. The
// files at the top of test-results (history, build times) are records, not reports, and stay.
const files = dir => existsSync(dir) ? readdirSync(dir, { withFileTypes: true })
    .filter(e => !e.name.startsWith(".") && e.name !== "node_modules")
    .flatMap(e => e.isDirectory() ? files(join(dir, e.name)) : [join(dir, e.name)]) : [];
const results = join(root, "test-results");
const reports = existsSync(results) ? readdirSync(results, { withFileTypes: true })
    .filter(e => e.isDirectory() && !e.name.startsWith("."))
    .flatMap(e => files(join(results, e.name)))
    .filter(f => /\.json$|[\\/]TEST-.+\.xml$/.test(f)) : [];
reports.forEach(f => rmSync(f, { force: true }));

run("tools/bazel/collect-reports.mjs", [testlogs, root, "--targets", targets]);
// What was built before the tests: from the profiles Bazel keeps of its last commands, and those given (that of
// a run that wrote its own elsewhere: --profile).
const base = execFileSync("bazel", ["info", "output_base"], { cwd: root, encoding: "utf8" }).trim();
const rules = join(dirname(targets), "rules.txt");
writeFileSync(rules, execFileSync("bazel", ["query", "//..."], { cwd: root, encoding: "utf8", maxBuffer: 1 << 28 }));
run("tools/bazel/collect-steps.mjs", [join(results, "preparation.json"), rules,
    ...readdirSync(base).filter(f => /^command-.+\.profile\.gz$/.test(f)).map(f => join(base, f)), ...process.argv.slice(2)]);
run("tools/test-dashboard/build.mjs", []);
console.log(`  open ${join(root, "test-results", "dashboard.html")}`);
