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

// node --test tools/bazel/collect-steps.test.mjs

import assert from "node:assert/strict";
import { test } from "node:test";
import { latest, ruleOf, stepOf, stepsOf } from "./collect-steps.mjs";

const action = (name, mnemonic, tid, ts, dur) => ({ ph: "X", cat: "action processing", name, args: { mnemonic }, tid, ts, dur });
const program = (tid, ts, dur) => ({ ph: "X", cat: "general information", name: "subprocess.run", tid, ts, dur });
const profile = (...traceEvents) => ({ otherData: { date: "2026-12-31T10:00:00.000Z" }, traceEvents });

test("a step is told by its platform and by what it does", () => {
    assert.deepEqual(stepOf("Executing genrule //pure/extensions/mapping:compile", "Genrule"),
        { step: "//pure/extensions/mapping:compile", platform: "pure", kind: "compile" });
    assert.deepEqual(stepOf("Executing genrule //platforms/javascript:translate_pure_pdb_pdb", "Genrule"),
        { step: "//platforms/javascript:translate_pure_pdb_pdb", platform: "javascript", kind: "generate" });
    assert.deepEqual(stepOf("Building platforms/java/liblegacy.jar (1 source jar)", "Javac"),
        { step: "platforms/java/liblegacy.jar", platform: "java", kind: "javac" });
    assert.equal(stepOf("Executing genrule //platforms/truffle/cli:pure-truffle-native", "Genrule").kind, "native");
    assert.equal(stepOf("Compiling Java headers platforms/java/liblegacy-hjar.jar (1 source jar)", "Turbine").step, "platforms/java/liblegacy-hjar.jar (headers)");
});

test("a check, a gallery and a copy prepare no test run", () => {
    assert.equal(stepOf("Executing genrule //platforms/java/test/legacy:recompile", "Genrule"), undefined);
    assert.equal(stepOf("Executing genrule //platforms/java:gallery", "Genrule"), undefined);
    assert.equal(stepOf("Copying file pure/specification/m3.pure", "CopyFile"), undefined);
    assert.equal(stepOf("Testing //platforms/java/test/legacy:test_pure", "TestRunner"), undefined);
});

test("the wait for a processor is not counted, nor the program of another step", () => {
    const steps = stepsOf(profile(
        action("Executing genrule //pure/legacy:compile", "Genrule", 1, 0, 48_000_000), program(1, 25_000_000, 23_000_000),
        action("Executing genrule //pure/extensions/mapping:compile", "Genrule", 2, 0, 9_000_000), program(2, 1_000_000, 8_000_000)));
    assert.deepEqual(steps.map((s) => [s.step, s.ms]), [["//pure/legacy:compile", 23000], ["//pure/extensions/mapping:compile", 8000]]);
});

test("a step taken from a cache ran no program", () => {
    assert.deepEqual(stepsOf(profile(action("Executing genrule //pure/legacy:compile", "Genrule", 1, 0, 20_000))), []);
});

test("a step is kept as it last ran", () => {
    const step = (ms, at) => ({ step: "//pure/legacy:compile", platform: "pure", kind: "compile", ms, at });
    assert.deepEqual(latest([step(30, "2026-12-31"), step(20, "2026-12-30")]), [step(30, "2026-12-31")]);
    assert.deepEqual(latest([step(20, "2026-12-30"), step(30, "2026-12-31")]), [step(30, "2026-12-31")]);
});

test("a step belongs to a rule, a jar to the one that writes it", () => {
    assert.equal(ruleOf("//pure/legacy:compile"), "//pure/legacy:compile");
    assert.equal(ruleOf("platforms/java/liblegacy.jar"), "//platforms/java:legacy");
    assert.equal(ruleOf("platforms/java/pure/libengine-class.jar"), "//platforms/java/pure:engine");
    assert.equal(ruleOf("platforms/java/liblegacy-hjar.jar (headers)"), "//platforms/java:legacy");
});
