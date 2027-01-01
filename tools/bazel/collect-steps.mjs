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

// What had to be built before the tests could run, for the test dashboard: the steps that compile Pure, generate code,
// compile Java and build the native image, each with the time its program last ran, in test-results/preparation.json.
//
//   node tools/bazel/collect-steps.mjs <preparation.json> <rules> <Bazel profile>...
//
// <rules> is a file of the labels the workspace has (`bazel query //...`): a step removed or renamed is forgotten.
// The times come from the profiles Bazel writes (command-*.profile.gz in `bazel info output_base`, or --profile=<file>).
// A step's event also covers its wait for a free processor: only its program is counted. A step taken from a cache runs
// no program, and keeps the time recorded before.

import { existsSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { dirname } from "node:path";
import { fileURLToPath } from "node:url";
import { gunzipSync } from "node:zlib";

const PLATFORMS = [
    [/^(\/\/)?pure\//, "pure"],
    [/^(\/\/)?bootstrap\//, "bootstrap"],
    [/^(\/\/)?platforms\/(java|javascript|truffle)[/:]/, (m) => m[2]],
];

/** The step an event of a profile is, {step, platform, kind}; nothing for what prepares no test run: a check, a gallery, a copy. */
export function stepOf(name, mnemonic) {
    const step = name.replace(/^(Executing genrule|Building|Compiling Java headers) /, "").replace(/ \(.*$/, "");
    const platform = PLATFORMS.map(([pattern, of]) => [step.match(pattern), of]).filter(([match]) => match)
        .map(([match, of]) => typeof of === "string" ? of : of(match))[0];
    const isGenrule = mnemonic === "Genrule";
    const kind = [
        [mnemonic === "Javac" || mnemonic === "Turbine", "javac"],
        [isGenrule && step.endsWith("-native"), "native"],
        [isGenrule && platform === "pure" && /compile$/.test(step), "compile"],
        [isGenrule, "generate"],
    ].find(([applies]) => applies)?.[1];
    const prepares = platform && kind && !/\/test\/|[:_/]gallery|junit_lib|:sources$|:staged$/.test(step);
    return prepares ? { step: mnemonic === "Turbine" ? `${step} (headers)` : step, platform, kind } : undefined;
}

/** The steps whose program ran in a profile: [{step, platform, kind, ms, at}]. */
export function stepsOf(profile) {
    const at = new Date(profile.otherData?.date ?? 0).toISOString();
    const programs = Map.groupBy(profile.traceEvents.filter((e) => e.ph === "X" &&
        (e.name === "subprocess.run" || e.cat === "waiting for response from worker")), (e) => e.tid);
    const ran = profile.traceEvents.filter((e) => e.ph === "X" && e.cat === "action processing").flatMap((e) => {
        const step = stepOf(e.name, e.args?.mnemonic);
        const inside = step ? (programs.get(e.tid) ?? []).filter((p) => p.ts >= e.ts && p.ts < e.ts + e.dur) : [];
        return inside.length ? [{ ...step, ms: inside.reduce((sum, p) => sum + p.dur, 0) / 1000 }] : [];
    });
    return [...Map.groupBy(ran, (s) => s.step).values()]
        .map((same) => ({ ...same[0], ms: Math.round(same.reduce((sum, s) => sum + s.ms, 0)), at }));
}

/** The steps known, each as it last ran, in the order of their names. */
export function latest(steps) {
    return [...Map.groupBy(steps, (s) => s.step).values()]
        .map((same) => same.reduce((a, b) => b.at >= a.at ? b : a))
        .sort((a, b) => a.step.localeCompare(b.step));
}

/** The rule a step belongs to: the step itself, or that of the jar it writes. */
export function ruleOf(step) {
    const jar = step.match(/^(.*)\/lib([^/]+?)(-class|-hjar)?\.jar( \(headers\))?$/);
    return jar ? `//${jar[1]}:${jar[2]}` : step;
}

/** A profile, nothing when it cannot be read: Bazel is still writing that of the command that runs this. */
function readProfile(file) {
    try {
        return [JSON.parse(gunzipSync(readFileSync(file)).toString("utf8"))];
    } catch {
        return [];
    }
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
    const [out, rules, ...profiles] = process.argv.slice(2);
    const existing = new Set(readFileSync(rules, "utf8").split("\n"));
    const known = existsSync(out) ? JSON.parse(readFileSync(out, "utf8")).steps : [];
    const steps = latest([...known, ...profiles.flatMap(readProfile).flatMap(stepsOf)]).filter((s) => existing.has(ruleOf(s.step)));
    mkdirSync(dirname(out), { recursive: true });
    writeFileSync(out, JSON.stringify({ schema: 1, steps }, null, 1) + "\n");
    console.log(`recorded ${steps.length} build steps in ${out}`);
}
