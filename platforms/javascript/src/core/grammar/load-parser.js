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

// Standalone host for the Pure JavaScript parser — no JVM / GraalVM.
//
// Loads the self-contained parser bundle that translation/javascript builds:
//   - runtime-lib.js          shared runtime helpers (__ctorScope, __map, …)
//   - build/antlr-bundle.js   antlr4 + generated JS parsers + the ANTLR-bridge
//                             natives (parser half — no Pure/PDB dependency).
//   - generated/pure/grammar/parser.js
//                             the translated `parser-mappings` (parseDocument
//                             and the section parsers), an ES module like every
//                             generated file. The PureRuntime's parse drives
//                             both (runtime-lib's `__pureParseTop` forwards to it).
//
// The parser-mappings run `cast(@platform::pure::protocol::grammar::…)` checks while
// building the AST; those resolve through `__metadataSubtypeOf`. On the JVM the
// metamodel answers them — here we back the same metadata globals with the PDB
// reader (src/core/compiler/module), reading the protocol-grammar types from core.pdb. So JS
// parsing carries the same metadata dependency the Truffle host has, with no
// hand-maintained subtype table.
//
// The PDB decoding itself is done by the TRANSLATED SELF-HOSTED PURE READER
// (pdb/reader/reader.pure). The compiler host loads the same file;
// this parser-only host loads the small generated/pure/pdb/pdb.js instead
// (`bazel build //platforms/javascript:generated`), so it still doesn't depend on the
// whole generated compiler.

import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { dirname, join } from "node:path";
import vm from "node:vm";
import { ModuleRegistry, PdbModule } from "../compiler/module/ModuleRegistry.js";
import { PureRuntime } from "../runtime/PureRuntime.js";
import { NativeRegistry } from "../execution/natives/NativeRegistry.js";
import { antlrExtension } from "../execution/natives/AntlrExtension.js";

const HERE = dirname(fileURLToPath(import.meta.url));
const SHARED = join(HERE, "../../../../../shared");
// The two parser bundles are this platform's own artifacts. runtime-lib.js is not: it is the
// contract the TRANSLATOR emits against — the 170 `__` helpers its output calls — so it lives with
// the translator and is read from there.
const BUILD = join(HERE, "../../../build");
const ANTLR_BUNDLE = join(BUILD, "antlr-bundle.js");
const PARSER_MAPPINGS = join(HERE, "../../../generated/pure/grammar/parser.js");
const RUNTIME_LIB = join(HERE, "../../../../../pure/modules/translation/javascript/js/runtime-lib.js");
const PDB_READER = join(HERE, "../../../generated/pure/pdb/pdb.js");
// The CLASSES the translated parser constructs. A Pure class is emitted as a JavaScript class and
// `^X(...)` as `new X()._a(1)`, so the module that DEFINES a class has to be loaded in every host
// that runs code constructing it — this one builds 44 protocol classes plus Pair. Without them the
// parser dies on `platform$pure$protocol$grammar$Class is not defined`, which the parser bundle hid for
// a while by being stale (it predated class emission and still built plain object literals).
// ORDER MATTERS: metamodel.js defines the classes the other two build with at LOAD time —
// functions.js evaluates its enumeration consts immediately, and each member is an
// `platform::pure::metamodel::type::Enum` whose classifier is a GenericTypeValue. Loading functions.js
// first left every enum value and classifier as the plain-object fallback, and because a generated
// const only builds once (the `typeof globalThis.X === 'undefined'` guard), re-loading it later
// could not repair them.
const METAMODEL = join(HERE, "../../../generated/pure/compiler/metamodel.js");
const PROTOCOL = join(HERE, "../../../generated/pure/grammar/protocol.js");
const FUNCTIONS = join(HERE, "../../../generated/pure/runtime/functions.js");

function readBundleFile(path, buildHint = "bazel build //platforms/javascript:antlr_bundle") {
    try {
        return readFileSync(path, "utf8");
    } catch (e) {
        throw new Error(
            `Pure parser bundle not found at:\n  ${path}\n` +
            `Build it first:\n  ${buildHint}\n` +
            `(${e.message})`,
        );
    }
}

// A generated file is an ES module: it imports what it calls from the generated file giving it, and exports
// what it gives under its global names. Importing it and handing those to globalThis is how a host loads one:
// what has no imports (a native, code translated at run time) calls translated functions as globals.
async function importGenerated(path) {
    try {
        Object.assign(globalThis, await import(path));
    } catch (e) {
        if (e?.code !== "ERR_MODULE_NOT_FOUND") throw e;
        throw new Error(`Generated module not found at:\n  ${path}\nBuild it first:\n  bazel build //platforms/javascript:generated\n(${e.message})`);
    }
}

// Load runtime-lib, the ANTLR bundle and the generated modules the parser runs on into the current context
// (idempotent). Shared by loadParser, loadCompiler and the runtime: all need the same globals in scope.
// ASYNCHRONOUS, because a module is imported, and a generated file can only be a module: it has imports.
let bundleLoaded = null;
export function loadBundle() {
    bundleLoaded ??= (async () => {
        // runtime-lib first: it defines the global helpers every generated file calls by bare name.
        vm.runInThisContext(readBundleFile(RUNTIME_LIB), { filename: "runtime-lib.js" });
        // The CLASS modules next, in this order: a generated module builds values at LOAD time (an
        // enumeration's const, with each member an Enum and its classifier a GenericTypeValue) and those
        // builds have to find their classes, which metamodel.js declares.
        await importGenerated(METAMODEL);
        await importGenerated(PROTOCOL);
        await importGenerated(FUNCTIONS);
        vm.runInThisContext(readBundleFile(ANTLR_BUNDLE), { filename: "antlr-bundle.js" });
        // The translated parser-mappings: only in scope by the time a parse RUNS, which also reads
        // `__parseAntlr`, published by the ANTLR bundle.
        await importGenerated(PARSER_MAPPINGS);
        if (typeof globalThis.platform$pure$parser$mappings$interpreter$parseDocument_AntlrContext_1__String_1__Pair_MANY__PureFile_1_ !== "function") {
            throw new Error("parseDocument was not defined after loading the parser-mappings module");
        }
    })();
    return bundleLoaded;
}

// Load the translated Pure PDB reader (idempotent). Shared with the runtime (src/core/runtime/load-runtime.js),
// which needs the reader for its PDB-backed metadata access without the whole generated compiler.
let pdbReaderLoaded = null;
export function loadPdbReader() {
    pdbReaderLoaded ??= importGenerated(PDB_READER);
    return pdbReaderLoaded;
}

let parserRuntime = null;

/**
 * Load the Pure parser into the current context (idempotent) and resolve to a
 * `{ parse }` API. `parse(sourceId, content)` returns the PureFile AST.
 *
 * `pdbPaths` back the metadata globals; core.pdb carries the protocol-grammar
 * types the parser-mapping casts resolve against.
 */
export async function loadParser(pdbPaths = [join(SHARED, "core.pdb")]) {
    if (!parserRuntime) {
        const registry = new ModuleRegistry();
        for (const p of pdbPaths) registry.register(PdbModule.open(p));
        registry.validate();
        parserRuntime = PureRuntime.builder().withRegistry(registry).withNatives(NativeRegistry.createDefault([antlrExtension])).build();
        await loadBundle();
        await loadPdbReader();
    }
    return {
        parse: (sourceId, content) => parserRuntime.parse(sourceId, content),
    };
}
