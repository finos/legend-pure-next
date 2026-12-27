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

// ide-tests.js — the browser IDE, driven in a real browser.
//
// The only part of this platform a Node test cannot reach. index.html loads runtime-lib, the two
// bundles and Monaco as classic <script>s and the rest as ES modules, so what the page gets is not
// what any Node harness assembles: a module moved, renamed, or newly importing something the bundle
// also carries will pass every other suite and break only here. That has happened — the page quietly
// stopped compiling diagrams after a bundle move, and nothing noticed until someone drove it by hand.
//
// The browser and the server are browser.js.

import assert from "node:assert/strict";
import { TestReport } from "../../../core/tests/test-report.js";
import { LOAD_MS, attach, launchChrome, serveRepo, until } from "./browser.js";

const PAGE = "/platforms/javascript/src/interfaces/web/index.html";

const results = [];
const report = new TestReport("ide");
const queue = [];
const check = (name, fn) => queue.push([name, fn]);

// --- the page's own source, with a ###Diagram section -------------------------
// A diagram is the point: its grammar, section parser and compiler extension all come from the
// extension's generated code, and the grammar table that resolves `###Diagram` lives inside
// antlr-bundle.js. Compiling this proves the whole chain is wired in the browser.
const SOURCE = [
    "###Pure",
    "Class ide::Person",
    "{",
    "   name : String[1];",
    "}",
    "",
    "###Diagram",
    "Diagram ide::PersonDiagram",
    "{",
    "   TypeView tv(type=ide::Person, position=(10.0, 20.0), width=120.0, height=40.0)",
    "}",
    "",
].join("\n");

// --- the run -----------------------------------------------------------------
let server; let chrome; let page;

check("the IDE loads and reaches Ready", async () => {
    server = await serveRepo();
    const url = `http://127.0.0.1:${server.address().port}${PAGE}`;
    chrome = await launchChrome(url);
    page = await attach(chrome.port, PAGE);
    // The page reports its own readiness; it downloads 13.6 MB of archives to get there.
    let last = "";
    const status = await until(async () => {
        last = (await page.evaluate("document.getElementById('status')?.textContent ?? ''")).trim();
        return last === "Ready." ? last : undefined;
    }, "the IDE to report Ready.", LOAD_MS).catch((e) => {
        // What the page got to, and why: its status, what it logged, what was not served.
        throw new Error(`${e.message}\n  its status: '${last}'`
            + (page.pageErrors.length ? `\n  the page logged errors:\n    ${page.pageErrors.join("\n    ")}` : "")
            + (server.misses.length ? `\n  unserved requests: ${server.misses.join(", ")}` : ""));
    });
    assert.equal(status, "Ready.");
    assert.deepEqual(page.pageErrors, [],
        `the page logged errors while loading:\n  ${page.pageErrors.join("\n  ")}`
        + (server.misses.length ? `\n  unserved requests: ${server.misses.join(", ")}` : ""));
});

check("it compiles a source containing a ###Diagram section", async () => {
    // Through Monaco, so the page's own change handling runs — every edit writes through to the
    // in-memory module the compiler reads.
    await page.evaluate(`monaco.editor.getEditors()[0].getModel().setValue(${JSON.stringify(SOURCE)})`);
    await page.evaluate("document.getElementById('compile').click()");
    // compileOnly reports the graph size; an unregistered ###Diagram section fails the compile
    // instead ("No parser registered for section: ###Diagram"), so this message IS the assertion.
    const consoleText = await until(async () => {
        const text = await page.evaluate("document.getElementById('console')?.textContent ?? ''");
        return /element(s)? in the graph/.test(text) ? text : undefined;
    }, "the console to report a compiled graph");
    assert.match(consoleText, /element(s)? in the graph/);
    assert.doesNotMatch(consoleText, /No parser registered/);
    assert.deepEqual(page.pageErrors, [],
        `the page logged errors while compiling:\n  ${page.pageErrors.join("\n  ")}`
        + (server.misses.length ? `\n  unserved requests: ${server.misses.join(", ")}` : ""));
});

check("the compiled diagram element is browsable in the concept tree", async () => {
    // Through the FILTER, not by reading the tree: a package renders as <details> whose children are
    // built the first time it opens, so an unopened `ide` package has no PersonDiagram in the DOM at
    // all. Filtering is also what a user would do, and it answers with a flat list of full paths.
    await page.evaluate(`
        const search = document.querySelector('#concepts .concept-filter');
        search.value = 'PersonDiagram';
        search.dispatchEvent(new Event('input'));
    `);
    const text = await until(async () => {
        const body = await page.evaluate("document.querySelector('#concepts .concept-body')?.textContent ?? ''");
        return body.includes("PersonDiagram") ? body : undefined;
    }, "the filtered concept list to show ide::PersonDiagram");
    assert.match(text, /ide::PersonDiagram/);
});

check("the modules panel lists modules foundation first", async () => {
    // One row per module, each after everything it uses: core on top, the editor's module last.
    // Read off the rendered rows, so it is the order a user sees, not the registry's.
    const rows = await page.evaluate(`[...document.querySelectorAll('#modules .mod-body > *')].map((row) => ({
        name: row.querySelector('.mod-name')?.textContent ?? '',
        uses: [...row.querySelectorAll('.mod-dep:not(.missing) .mod-name')].map((dep) => dep.textContent),
        editor: row.querySelector('.mod-kind') !== null,
    }))`);
    const names = rows.map((row) => row.name);
    assert.equal(names[0], "core", `core should be the first module, got ${names.join(", ")}`);
    assert.ok(rows.at(-1).editor, `the editor's module should be last, got ${names.join(", ")}`);
    assert.equal(new Set(names).size, names.length, `every module should be listed once, got ${names.join(", ")}`);
    assert.ok(rows.find((row) => row.name === "compiler")?.uses.includes("core"),
        "compiler's 'uses' list should name core");
    rows.forEach((row, i) => row.uses.forEach((dep) =>
        assert.ok(names.indexOf(dep) < i, `${row.name} is listed before ${dep}, which it uses`)));
});

check("a Binary the page compresses is read back", async () => {
    // By the compressor runtime-lib has for a page (the PCT, on Node, takes zlib): every length up to several blocks of
    // stored bytes, what repeats, near and at the largest distance, and what does not compress.
    const wrong = await page.evaluate(`import("/platforms/javascript/src/core/compiler/module/pdbModule/zip/inflate.js").then(({ inflateRaw }) => {
        const bytes = (length, at) => Uint8Array.from({ length }, (_, i) => at(i));
        const noise = (i) => (Math.imul(i ^ (i >>> 15), 0x2c1b3c6d) ^ Math.imul(i + 7, 0x297a2d39)) >>> 13 & 0xff;
        const cases = [
            ...Array.from({ length: 300 }, (_, n) => ["zeros of length " + n, bytes(n, () => 0)]),
            ["a period of 251", bytes(200001, (i) => (i * 7919) % 251)],
            ["the largest distance", bytes(70000, (i) => noise(i % 32768))],
            ["past the largest distance", bytes(70000, (i) => noise(i % 32769))],
            ["noise", bytes(200001, noise)],
        ];
        return cases.filter(([, b]) => {
            const compressed = __binaryCompress(b);
            return !__binaryEquals(inflateRaw(compressed), b) || compressed.length > b.length + 25;
        }).map(([name]) => name);
    })`);
    assert.deepEqual(wrong, []);
});

for (const [name, fn] of queue) {
    const started = Date.now();
    try { await fn(); results.push({ name }); report.pass(name, Date.now() - started); }
    catch (error) { results.push({ name, error }); report.fail(name, Date.now() - started, error); }
}
page?.close();
chrome?.close();
server?.close();

const failures = results.filter((r) => r.error);
for (const f of failures) console.log(`  FAIL ${f.name}\n    ${f.error.message}`);
console.log(`ide: ${results.length - failures.length}/${results.length} passed`);
report.write();
process.exit(failures.length ? 1 : 0);
