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

// node --test tools/bazel/expected-failures.test.mjs

import { test } from "node:test";
import assert from "node:assert/strict";
import { checkExpectedFailures, withReasons } from "./expected-failures.mjs";

const report = (statuses) => ({ cases: Object.entries(statuses).map(([id, status]) => ({ id, status })) });
const problems = (expected, statuses, host = "java/platform") => checkExpectedFailures(expected, "unit", host, report(statuses)).problems;

test("failing exactly the expected tests is no problem", () => {
    assert.deepEqual(problems({ unit: [{ kind: "todo", reason: "r", tests: ["b"] }] }, { a: "passed", b: "failed" }), []);
});

test("a failure not listed is a problem, naming the test", () => {
    assert.deepEqual(problems({ unit: [{ kind: "todo", reason: "r", tests: ["b"] }] }, { a: "failed", b: "failed" }), ["fails, and is not an expected failure: a"]);
});

test("a listed test that passes is a problem", () => {
    assert.match(problems({ unit: [{ kind: "todo", reason: "r", tests: ["b"] }] }, { b: "passed" }).join(), /is 'passed': remove it/);
});

test("a listed test the suite does not have is a problem", () => {
    assert.match(problems({ unit: [{ kind: "todo", reason: "r", tests: ["gone"] }] }, { b: "passed" }).join(), /is not in the suite: .*gone/);
});

test("a group is for the hosts it names, or a variant of one", () => {
    const expected = { unit: [{ kind: "todo", reason: "r", hosts: ["java", "truffle/jit"], tests: ["b"] }] };
    assert.deepEqual(problems(expected, { b: "failed" }), []);
    assert.deepEqual(problems(expected, { b: "failed" }, "truffle/jit"), []);
    assert.deepEqual(problems(expected, { b: "failed" }, "truffle/native"), ["fails, and is not an expected failure: b"]);
    assert.deepEqual(problems(expected, { b: "passed" }, "javascript/cli"), []);
});

test("the expected failures of another suite say nothing of this one", () => {
    assert.deepEqual(problems({ pct: [{ kind: "todo", reason: "r", tests: ["b"] }] }, { b: "failed" }), ["fails, and is not an expected failure: b"]);
});

test("an expected failure has its reason in the report under its kind, and nothing else changes", () => {
    const expected = { unit: [{ kind: "todo", reason: "no database", tests: ["b", "c"] }, { kind: "known", reason: "immutable", tests: ["d"] }] };
    assert.deepEqual(withReasons(expected, "unit", "java/platform", report({ a: "failed", b: "failed", c: "passed", d: "failed" })).cases,
        [{ id: "a", status: "failed" }, { id: "b", status: "failed", todo: "no database" }, { id: "c", status: "passed" }, { id: "d", status: "failed", known: "immutable" }]);
});

test("a group of another kind, or of none, is a problem", () => {
    assert.match(problems({ unit: [{ reason: "r", tests: ["b"] }] }, { b: "failed" }).join(), /'todo' or 'known', not 'undefined': r/);
});

test("the failures to do and the known ones are counted apart", () => {
    const expected = { unit: [{ kind: "todo", reason: "r", tests: ["a", "b"] }, { kind: "known", reason: "s", tests: ["c"] }] };
    const { todo, known } = checkExpectedFailures(expected, "unit", "java/platform", report({ a: "failed", b: "failed", c: "failed" }));
    assert.deepEqual([todo, known], [2, 1]);
});
