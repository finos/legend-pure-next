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

// start-runtime.js — Pure, started in a page: the modules the languages declare, fetched, and the generated JavaScript,
// imported. The browser twin of core/runtime/load-runtime.js; what a page adds (the IDE its editor, the PCT page its
// tests) is its own. The page has loaded runtime-lib.js and antlr-bundle.js as classic <script>s first.

import { openZip } from "../../core/compiler/module/pdbModule/zip/zip.js";
import { ModuleRegistry, PdbModule, InMemoryModule } from "../../core/compiler/module/ModuleRegistry.js";
import { NativeRegistry } from "../../core/execution/natives/NativeRegistry.js";
import { EXTENSION_DESCRIPTORS, extensionLanguages } from "../../core/runtime/LanguageExtensions.js";
import { PureRuntime } from "../../core/runtime/PureRuntime.js";
import { downloadAll } from "./progress.js";

// From this file, wherever the page is.
const REPO = new URL("../../../../..", import.meta.url).href;
const GEN = "../../../generated";

// Generated JS loaded into the shared global scope: the core library the
// emitted code calls into, then the translator stack, then the compiler.
const GEN_MODULES = [
    "pure/compiler/metamodel.js", "pure/grammar/protocol.js", "pure/runtime/functions.js", "pure/grammar/parser.js", "ui.js",
    "test.js", "pure/runtime/translator/shared.js", "pure/runtime/translator/javascript.js", "pure/runtime/translator/translation.js",
    "pure/pdb/pdb.js",
    "pure/compiler/compiler.js",
    // Every extension's translated Pure, from its descriptor — no extension is named here.
    // One listed by several (`sharedPackages`) is loaded once.
    ...new Set(EXTENSION_DESCRIPTORS.flatMap((extension) => extension.jsPaths)),
];

// The registry's in-memory module: translated globals (including the ones
// __hostCompileSource evals at Run time) are its function store, so
// evaluate/eval on a compiled function dispatches via __metadataInvoke.
export const runtimeModule = new InMemoryModule("runtime");

/** Source text by the name a call site gives its script: what evalJs evaluated, and the generated modules read so far. */
const sources = new Map();

/**
 * The source of a script, which runtime-lib maps the call sites of an error back to Pure positions with, as
 * Execution.sourceText. A generated module is fetched the first time an error comes from it. The error is being made
 * then, so nothing can wait for the answer: the request is synchronous, and the browser has the module in its cache.
 */
function sourceText(fileName) {
    if (!sources.has(fileName)) {
        const generated = String(fileName).startsWith(new URL(GEN, import.meta.url).href);
        sources.set(fileName, generated ? fetchNow(fileName) : undefined);
    }
    return sources.get(fileName);
}

function fetchNow(url) {
    const request = new XMLHttpRequest();
    request.open("GET", url, false);
    request.send();
    return request.status === 200 ? request.responseText : undefined;
}

/**
 * Evaluate emitted JS into the shared global scope — the browser twin of the Node host's vm.runInThisContext (indirect
 * eval = non-strict global scope, so export-stripped function declarations become globals). Returns the completion value
 * of the script, as Execution.evalJs does.
 */
export function evalJs(source, filename = "translated.js") {
    const text = source.replace(/^export /gm, "");
    sources.set(filename, text);
    const result = (0, eval)(`${text}\n//# sourceURL=${filename}`);
    runtimeModule.invalidate();
    return result;
}

const SILENT = { determinate() {}, indeterminate() {}, done() {} };

/**
 * Start Pure and return `{ runtime, registry }`. `extraPdbs` (repo-relative) and `extraModules` (below generated/) are
 * what the page needs beside the languages: the tests, for the page that runs them.
 */
export async function startRuntime({ progress = SILENT, extraPdbs = [], extraModules = [] } = {}) {
    // ALL the paths in one call, so they download in parallel behind one bar. The archives are the
    // only part of start-up with a real denominator, so this is where it is determinate.
    // Opening them is deliberately NOT interleaved with the download: openZip reads the central
    // directory, which is cheap but not free, and interleaving would make the byte count stutter for
    // reasons the label cannot explain.
    const openAll = async (paths) => {
        const archives = await downloadAll(paths.map((f) => `${REPO}/${f}`), progress,
                                           { label: (url) => url.split("/").pop() });
        progress.indeterminate("opening archives…");
        return paths.map((f, i) => new PdbModule(openZip(archives[i]), f));
    };
    // No schema here: the runtime installs the named languages' (their descriptors carry the text, so
    // there is nothing to fetch), and the store parses it lazily with the translated Pure parser
    // (pdb/schema/parser.pure) once the generated compiler modules below have loaded.
    const registry = new ModuleRegistry();

    (await openAll(extraPdbs)).forEach((module) => registry.register(module));
    registry.register(runtimeModule); // __metadataInvoke routes here via the metadata globals
    // Metadata globals (globalThis.__metadata*, PDB-backed), the compileSource hook and
    // parsing through the runtime's language extensions — all on globalThis.__pureHost.
    //
    // WHICH modules are registered is the runtime's business, from the languages' own manifests; HOW
    // they are read is this page's, which is why the loader is passed in. The page fetched and
    // registered them itself until `buildAsync` existed, with its own copy of the two pdb lists.
    const runtime = await PureRuntime.builder()
        .withRegistry(registry)
        // A page offers every extension it was built with — said here, not assumed by the builder.
        .withLanguages(extensionLanguages)
        .withNatives(NativeRegistry.createDefault())
        .withEvalJs(evalJs)
        .withSourceText(sourceText)
        .withRuntimeModule(runtimeModule)
        .withModuleLoader(openAll)
        .withTranslatedCode(async () => {
            progress.indeterminate("loading the compiler and translator…");
            // SEQUENTIAL: the generated modules are order-dependent, an enum constant resolving its
            // Enumeration as it loads.
            await [...GEN_MODULES, ...extraModules].reduce(async (previous, m) => {
                await previous;
                Object.assign(globalThis, await import(`${GEN}/${m}`));
            }, Promise.resolve());
        })
        .buildAsync();
    return { runtime, registry };
}
