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

// tools/test-dashboard/surefire.mjs - turns the JUnit results collect-reports.mjs leaves in
// test-results/junit/<module>/TEST-*.xml into dashboard reports (see README.md):
//   test-results/java/<module>/<class>.json   one per test class
//   test-results/spec/<spec>/<run>.json             for the classes that run a specification corpus
//
// Every report written here carries "producer": "surefire". Each import first deletes the previous
// import's reports, so a module cleaned leaves nothing stale, and never overwrites a report
// another producer (a Pure runner) wrote.

import { existsSync, mkdirSync, readFileSync, readdirSync, rmSync, statSync, writeFileSync } from "node:fs";
import { basename, dirname, join, relative, sep } from "node:path";

const PRODUCER = "surefire";

// JUnit classes that run a specification corpus. Their test names are corpus paths, the same ids the
// Pure runners report, so these runs line up with the others in the specification matrix.
const SPEC_RUNS = [
  { spec: "grammar", run: "java", classes: ["org.finos.legend.pure.next.parser.PureToJsonRoundtripTest", "org.finos.legend.pure.next.parser.GrammarErrorTest"] },
  { spec: "compiler", run: "java", classes: ["org.finos.legend.pure.m3.specification.CompilerCompiledGraphTest", "org.finos.legend.pure.m3.specification.CompilerErrorTest"] },
  { spec: "pdb", run: "java", classes: ["org.finos.legend.pure.m3.specification.CompilerCompiledGraphPdbRoundTripTest"] },
  // The PCT corpus as the bootstrap JUnit tests run it, in-process. It verifies the Java platform (the interpreter and
  // its natives), so it is filed with the Java implementation. Skipped ids arrive as
  // "<path> [skipped: <reason>]" and are normalised in caseOf, so rows line up with every other run.
  { spec: "pct", run: "java", classes: ["org.finos.legend.pure.runtime.TestPCT"] },
];

// The XML of each class, with the module it is from: the last directory of its path below test-results/junit.
const surefireFiles = resultsDir => filesBelow(join(resultsDir, "junit"))
  .filter(file => /^TEST-.+\.xml$/.test(basename(file)))
  .map(file => ({ module: basename(dirname(file)), file }))
  .sort((a, b) => a.file.localeCompare(b.file));

const ENTITIES = { lt: "<", gt: ">", amp: "&", quot: "\"", apos: "'" };
const decode = s => s.replace(/&(#x[0-9a-fA-F]+|#\d+|\w+);/g, (m, e) =>
  e[0] !== "#" ? ENTITIES[e] ?? m : String.fromCodePoint(e[1] === "x" ? parseInt(e.slice(2), 16) : parseInt(e.slice(1), 10)));
const attributes = s => Object.fromEntries([...s.matchAll(/([\w:.-]+)="([^"]*)"/g)].map(([, k, v]) => [k, decode(v)]));

// Element text: CDATA sections verbatim, everything else entity-decoded.
function textOf(s = "") {
  let out = "", last = 0;
  for (const m of s.matchAll(/<!\[CDATA\[([\s\S]*?)\]\]>/g)) {
    out += decode(s.slice(last, m.index)) + m[1];
    last = m.index + m[0].length;
  }
  return out + decode(s.slice(last));
}

// Surefire names a parameterized or dynamic test "<method>(<parameter types>) <display name>" when
// usePhrasedTestCaseMethodName is on, "<method>(<parameter types>)[<n>]" otherwise; a plain
// @Test method is just "<method>". Only generated tests are corpus tests.
const PHRASED = /^[\w$]+\([^)]*\) (?=\S)/;
const isGenerated = name => PHRASED.test(name) || /^[\w$]+\([^)]*\)\[\d+\]$/.test(name);

function caseOf(suiteName, attrs, inner) {
  // The display name is the id. TestPCT names the tests it skips "<path> [skipped: <reason>]".
  const name = (attrs.name ?? "").replace(PHRASED, "").replace(/ \[skipped: [^\]]*\]$/, "");
  const nested = attrs.classname && attrs.classname !== suiteName;
  const id = nested ? `${attrs.classname.slice(attrs.classname.lastIndexOf(".") + 1)}.${name}` : name;
  const durationMs = Math.round(Number(attrs.time || 0) * 1000);
  const failure = inner.match(/<(failure|error)\b([^>]*?)(?:\/>|>([\s\S]*?)<\/\1>)/);
  if (failure) {
    const fa = attributes(failure[2]);
    const lines = textOf(failure[3]).split("\n").map(l => l.trimEnd()).filter(Boolean);
    const message = fa.message || lines[0] || "Failed without a message";
    const stack = lines.filter(l => /^\s*at /.test(l)).map(l => l.trim().slice(3));
    return { id, status: "failed", durationMs, error: { message: fa.type && !message.startsWith(fa.type) ? `${fa.type}: ${message}` : message, stack } };
  }
  return { id, status: /<skipped\b/.test(inner) ? "skipped" : "passed", durationMs };
}

function readSuite({ module, file }, repoRoot) {
  const xml = readFileSync(file, "utf8");
  const suite = attributes(xml.match(/<testsuite\b([^>]*)>/)?.[1] ?? "");
  const className = suite.name || basename(file).replace(/^TEST-|\.xml$/g, "");
  const testcases = [...xml.matchAll(/<testcase\b([^>]*?)(?:\/>|>([\s\S]*?)<\/testcase>)/g)].map(m => ({ attrs: attributes(m[1]), inner: m[2] ?? "" }));
  const cases = testcases.map(t => caseOf(className, t.attrs, t.inner));
  const corpusCases = cases.filter((c, i) => isGenerated(testcases[i].attrs.name ?? ""));
  return {
    module,
    className,
    corpusCases,
    report: {
      schema: 1,
      producer: PRODUCER,
      suite: "junit",
      durationMs: Math.round(Number(suite.time || 0) * 1000),
      recordedAt: statSync(file).mtime.toISOString(),
      source: relative(repoRoot, file).split(sep).join("/"),
      targets: suite.targets ? [suite.targets] : [],
      cases
    }
  };
}

function filesBelow(dir) {
  if (!existsSync(dir)) return [];
  return readdirSync(dir, { withFileTypes: true }).flatMap(e => e.isDirectory() ? filesBelow(join(dir, e.name)) : [join(dir, e.name)]);
}

const jsonFiles = dir => filesBelow(dir).filter(file => file.endsWith(".json"));

const producerOf = file => {
  try {
    return JSON.parse(readFileSync(file, "utf8")).producer;
  } catch {
    return undefined;
  }
};

export function importSurefire(repoRoot, resultsDir) {
  for (const file of jsonFiles(resultsDir)) if (producerOf(file) === PRODUCER) rmSync(file);
  const kept = [];
  const write = (path, report) => {
    const file = join(resultsDir, `${path}.json`);
    if (existsSync(file)) {
      kept.push(path);
      return;
    }
    mkdirSync(dirname(file), { recursive: true });
    writeFileSync(file, JSON.stringify(report) + "\n");
  };

  const suites = surefireFiles(resultsDir).map(f => readSuite(f, repoRoot));
  for (const s of suites) write(`java/${s.module}/${s.className.replace(/^org\.finos\.legend\.pure\./, "")}`, s.report);

  const specs = [];
  for (const { spec, run, classes } of SPEC_RUNS) {
    const parts = suites.filter(s => classes.includes(s.className));
    if (!parts.length) continue;
    // Corpus tests only: a class's plain @Test methods (such as a discovery check) are not fixtures.
    const cases = parts.flatMap(s => s.corpusCases);
    if (!cases.length) continue;
    const recordedAt = parts.map(s => s.report.recordedAt).sort().at(-1);
    write(`spec/${spec}/${run}`, { schema: 1, producer: PRODUCER, suite: "junit", durationMs: parts.reduce((a, s) => a + s.report.durationMs, 0), recordedAt, source: parts.map(s => s.report.source).join(", "), targets: [...new Set(parts.flatMap(s => s.report.targets))], cases });
    specs.push(`spec/${spec}/${run}`);
  }
  return { classes: suites.length, specs, kept };
}
