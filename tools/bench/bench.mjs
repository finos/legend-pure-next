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
// limitations under the License.

// How long each step of the build takes (bazel run //:bench): the compiles of the modules to PDBs by every platform, the
// generation of their Java and JavaScript, and every other step running one of our CLIs. The steps and their commands are
// those of the build, as Bazel lists them (bazel aquery). Each runs alone, in a directory of its own holding links to its
// inputs, so that neither the build nor the source tree is written to. See README.md.

import { execFileSync, spawnSync } from "node:child_process";
import { existsSync, mkdirSync, mkdtempSync, readFileSync, readdirSync, realpathSync, rmSync, statSync, symlinkSync, writeFileSync } from "node:fs";
import { cpus, loadavg, tmpdir } from "node:os";
import { dirname, join } from "node:path";
import { parseArgs } from "node:util";

const root = process.env.BUILD_WORKSPACE_DIRECTORY;
if (!root) {
    console.error("run it with bazel run //:bench");
    process.exit(2);
}

const { values: options } = parseArgs({
    options: {
        quick: { type: "boolean", default: false },
        only: { type: "string" },
        runs: { type: "string", default: "1" },
        list: { type: "boolean", default: false },
        out: { type: "string" },
        // For the JVMs of the steps, such as a profiler: --java-options=-XX:StartFlightRecording=filename=/tmp/step.jfr
        "java-options": { type: "string", default: "" },
    },
});

// One small module, one large and one of the legacy layer on each platform, their Java and JavaScript, and a protocol.
const QUICK = new RegExp([
    "^//pure/specification:compiler_compile$",
    "^//pure/extensions/mapping:compile$",
    "^//pure/legacy/modules/core_functions_relation:compile$",
    "^//(bootstrap|platforms)/.*/(specification/compiler/code/compiler-pure|extensions/mapping|legacy/modules/core_functions_relation):recompile$",
    "^//platforms/java:(mapping|module_core_functions_relation)_generated_",
    "^//platforms/javascript:translate_(extensions_mapping_(compiler_compiler|pure|tests)|modules_core_functions_relation(-tests)?)$",
    "protocol_generate$",
].join("|"));

const bazel = (...args) => execFileSync("bazel", args, { cwd: root, encoding: "utf8", maxBuffer: 1 << 30, stdio: ["ignore", "pipe", "pipe"] });
const byId = items => new Map((items ?? []).map(item => [item.id, item]));

// The CLI a command runs, and what for.
const TOOLS = [["pure-truffle-native", "truffle native"], ["pure-truffle", "truffle"], ["pure-bootstrap", "bootstrap"], ["pure-interpreted", "interpreted"], ["pure-java", "java"], ["pure-js", "javascript"]];
const toolOf = command => TOOLS.find(([cli]) => new RegExp(`/${cli}(_/${cli})?\\s+[a-z]`).test(command))?.[1];
const kindOf = command => {
    const called = command.match(/--function "?([^\s"]+)/)?.[1] ?? "";
    return [
        [/\s(compile)\s+(--root \S+\s+)?--base-pdb|\scompile\s[^\n]*--source /, "compile Pure"],
        [/::java::translation::/, "translate to Java"],
        [/::javascript::translation::/, "translate to JavaScript"],
        [/[Pp]rotocol/, "generate a protocol"],
        [/[Ww]riter/, "generate a PDB writer"],
        [/loader::load/, "load the legacy sources"],
    ].find(([pattern], i) => pattern.test(i === 0 ? command : called))?.[1] ?? "other";
};

/** The steps running one of our CLIs: their command, their inputs, and what they write. */
const steps = () => {
    // The recompiles are manual targets, which a wildcard leaves out here (and not in a query).
    const recompiles = bazel("query", 'filter(":recompile$", //...)').trim().split("\n").join(" ");
    const graph = JSON.parse(bazel("aquery", "--output=jsonproto", "--include_commandline", `mnemonic("Genrule", //... + set(${recompiles}))`));
    const [targets, sets, artifacts, fragments] = [graph.targets, graph.depSetOfFiles, graph.artifacts, graph.pathFragments].map(byId);
    const pathOf = id => {
        const fragment = fragments.get(id);
        return fragment.parentId ? `${pathOf(fragment.parentId)}/${fragment.label}` : fragment.label;
    };
    const fileOf = id => pathOf(artifacts.get(id).pathFragmentId);
    const setsBelow = (ids, seen = new Set()) => {
        (ids ?? []).filter(id => !seen.has(id)).forEach(id => {
            seen.add(id);
            setsBelow(sets.get(id).transitiveDepSetIds, seen);
        });
        return seen;
    };
    return graph.actions
        .map(action => ({ action, command: action.arguments?.at(-1) ?? "" }))
        .filter(({ command }) => toolOf(command))
        .map(({ action, command }) => ({
            label: targets.get(action.targetId).label,
            tool: toolOf(command),
            kind: kindOf(command),
            command,
            environment: Object.fromEntries((action.environmentVariables ?? []).map(({ key, value }) => [key, value])),
            inputs: () => [...new Set([...setsBelow(action.inputDepSetIds)].flatMap(id => sets.get(id).directArtifactIds ?? []))].map(fileOf),
            outputs: action.outputIds.map(fileOf),
        }));
};

const link = (from, to) => {
    if (!existsSync(to)) {
        mkdirSync(dirname(to), { recursive: true });
        symlinkSync(from, to);
    }
};
const below = dir => existsSync(dir) ? readdirSync(dir, { recursive: true, withFileTypes: true }).filter(e => e.isFile()).map(e => join(e.parentPath, e.name)) : [];
const secondsIn = (log, phase) => Number(log.match(new RegExp(`Compiled \\S+ in [^\\n]*${phase} ([0-9.]+) s`))?.[1] ?? NaN);

/** Runs a step once: its seconds, the size of what it reads and writes, and the phases a compile prints. */
const run = (step, execroot) => {
    const work = mkdtempSync(join(realpathSync(tmpdir()), "bench-"));
    const [directory, temporary] = [join(work, "execroot"), join(work, "tmp")];
    try {
        mkdirSync(temporary, { recursive: true });
        // The directory a CLI finds its jars in is beside it, and no input of its own in the list.
        step.inputs().flatMap(file => [file, `${file}.runfiles`]).filter(file => existsSync(join(execroot, file)))
            .forEach(file => link(join(execroot, file), join(directory, file)));
        step.outputs.forEach(file => mkdirSync(dirname(join(directory, file)), { recursive: true }));
        const start = process.hrtime.bigint();
        const result = spawnSync("/bin/bash", ["-c", step.command], { cwd: directory, env: { ...step.environment, TMPDIR: temporary, BUILD_KEEP_TMP: "1", JAVA_TOOL_OPTIONS: options["java-options"] }, encoding: "utf8", maxBuffer: 1 << 30 });
        const seconds = Number(process.hrtime.bigint() - start) / 1e9;
        const scratch = readdirSync(temporary).flatMap(name => readdirSync(join(temporary, name)).map(made => join(temporary, name, made)));
        const log = scratch.map(dir => join(dir, "log")).filter(existsSync).map(file => readFileSync(file, "utf8")).join("\n");
        const lines = scratch.flatMap(dir => below(join(dir, "pkg"))).filter(file => file.endsWith(".pure"))
            .reduce((total, file) => total + readFileSync(file, "utf8").split("\n").length - 1, 0);
        const written = step.outputs.map(file => join(directory, file)).filter(existsSync).reduce((total, file) => total + statSync(file).size, 0);
        return { seconds, lines, written, phases: ["parse", "compile", "write"].map(phase => secondsIn(log, phase)), error: result.status === 0 ? null : `${result.stderr}`.trim().slice(-600) };
    } finally {
        rmSync(work, { recursive: true, force: true });
    }
};

const median = values => values.toSorted((a, b) => a - b)[Math.floor((values.length - 1) / 2)];
const shown = seconds => Number.isNaN(seconds) ? "" : seconds.toFixed(1);

const pattern = options.only ? new RegExp(options.only) : null;
const chosen = steps()
    .filter(({ label, kind, tool }) => pattern ? pattern.test(`${label} ${kind} ${tool}`) : !options.quick || QUICK.test(label))
    .toSorted((a, b) => a.kind.localeCompare(b.kind) || a.label.localeCompare(b.label));
if (options.list || chosen.length === 0) {
    chosen.forEach(({ kind, tool, label }) => console.log(`${kind.padEnd(26)}${tool.padEnd(16)}${label}`));
    console.log(`${chosen.length} steps`);
    process.exit(chosen.length ? 0 : 1);
}

console.log(`Building the inputs of ${chosen.length} steps...`);
execFileSync("bazel", ["build", "--noshow_progress", ...new Set(chosen.map(step => step.label))], { cwd: root, stdio: ["ignore", "ignore", "inherit"] });
const execroot = bazel("info", "execution_root").trim();
const load = loadavg()[0];
if (load > cpus().length / 2) {
    console.log(`The machine is busy (load ${load.toFixed(0)} on ${cpus().length} CPUs): these times will be longer than they should.`);
}

const results = chosen.map((step, i) => {
    process.stdout.write(`[${i + 1}/${chosen.length}] ${step.kind}, ${step.tool}: ${step.label} `);
    const runs = Array.from({ length: Number(options.runs) }, () => run(step, execroot));
    const seconds = median(runs.map(r => r.seconds));
    const middle = runs.find(r => r.seconds === seconds);
    const error = runs.find(r => r.error)?.error ?? null;
    console.log(error ? `FAILED\n${error}` : `${shown(seconds)} s`);
    const [parse, compile, write] = middle.phases;
    return { label: step.label, kind: step.kind, tool: step.tool, seconds, runs: runs.map(r => r.seconds), lines: middle.lines, written: middle.written, parse, compile, write, error };
});

const row = cells => cells.map((cell, i) => i < 3 ? String(cell).padStart(9) : String(cell)).join("  ");
Map.groupBy(results.filter(r => !r.error), r => `${r.kind}, ${r.tool}`).forEach((group, title) => {
    console.log(`\n${title}: ${group.length} steps, ${shown(group.reduce((total, r) => total + r.seconds, 0))} s`);
    console.log(row(["seconds", "s/1k lines", "KB", "step"]));
    group.toSorted((a, b) => b.seconds - a.seconds).forEach(r => console.log(row([
        shown(r.seconds), r.lines ? (r.seconds * 1000 / r.lines).toFixed(2) : "", Math.round(r.written / 1024),
        r.label + (Number.isNaN(r.parse) ? "" : `  (parse ${shown(r.parse)}, compile ${shown(r.compile)}, write ${shown(r.write)})`),
    ])));
});

const file = options.out ?? join(root, "test-results", "bench.json");
mkdirSync(dirname(file), { recursive: true });
writeFileSync(file, JSON.stringify({ recordedAt: new Date().toISOString(), load, cpus: cpus().length, results }, null, 1));
console.log(`\nwrote ${file}`);
process.exitCode = results.some(r => r.error) ? 1 : 0;
