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

// Whether a suite fails exactly the tests it is expected to fail (run-suite.sh):
//
//   expected-failures.mjs <expected-failures.json> <suite> <host>/<variant> <report.json>
//
// The expected failures of a module, by suite, each group with its kind, why, and the tests, by the id its report gives them:
//
//   { "unit": [{ "kind": "todo", "reason": "Next has no database", "hosts": ["java", "truffle/jit"], "tests": ["my::testA__Boolean_1_"] }] }
//
// 'kind' is 'todo', what is missing or broken and is to be fixed, or 'known', what is so on purpose and stays.
// 'hosts' (a host, or one variant of it) is left out when every host fails them. A test failing that is not listed is
// an error; so is a listed one that passes or that the suite no longer has, so the list only shrinks.
//
// The reason of each expected failure is written in the report, as 'todo' or 'known', where the dashboard reads it.

import { readFileSync, writeFileSync } from "node:fs";

const KINDS = ["todo", "known"];
const concerns = (group, host) => !group.hosts || group.hosts.some((h) => host === h || host.startsWith(h + "/"));
const groupsOf = (expected, suite, host) => (expected[suite] ?? []).filter((g) => concerns(g, host));

/** The report, each failed case that is an expected failure with its reason, under its kind. */
export function withReasons(expected, suite, host, report) {
    const reasons = new Map(groupsOf(expected, suite, host).flatMap((g) => g.tests.map((id) => [id, { [g.kind]: g.reason }])));
    return { ...report, cases: report.cases.map((c) => (c.status === "failed" && reasons.has(c.id) ? { ...c, ...reasons.get(c.id) } : c)) };
}

export function checkExpectedFailures(expected, suite, host, report) {
    const groups = groupsOf(expected, suite, host);
    const listed = new Set(groups.flatMap((g) => g.tests));
    const statuses = new Map(report.cases.map((c) => [c.id, c.status]));
    const failed = report.cases.filter((c) => c.status === "failed").map((c) => c.id);
    const count = (kind) => new Set(groups.filter((g) => g.kind === kind).flatMap((g) => g.tests)).size;
    return {
        todo: count("todo"),
        known: count("known"),
        problems: [
            ...groups.filter((g) => !KINDS.includes(g.kind)).map((g) => `the kind of a group is 'todo' or 'known', not '${g.kind}': ${g.reason}`),
            ...failed.filter((id) => !listed.has(id)).map((id) => `fails, and is not an expected failure: ${id}`),
            ...[...listed].filter((id) => statuses.has(id) && statuses.get(id) !== "failed").map((id) => `is '${statuses.get(id)}': remove it from the expected failures: ${id}`),
            ...[...listed].filter((id) => !statuses.has(id)).map((id) => `is not in the suite: remove it from the expected failures: ${id}`),
        ],
    };
}

// Run with its arguments, and not imported by its test.
if (process.argv.length === 6) {
    const [expectedPath, suite, host, reportPath] = process.argv.slice(2);
    const read = (path) => JSON.parse(readFileSync(path, "utf8"));
    const [expected, report] = [read(expectedPath), read(reportPath)];
    writeFileSync(reportPath, JSON.stringify(withReasons(expected, suite, host, report)));
    const { todo, known, problems } = checkExpectedFailures(expected, suite, host, report);
    if (problems.length > 0) {
        console.error(`${problems.length} differences from the expected failures of '${suite}' on ${host} (${expectedPath}):`);
        problems.forEach((p) => console.error("  " + p));
        process.exit(1);
    }
    console.log(`${todo} failures to do, ${known} known, and no other`);
}
